// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See LICENSE file in the project root for full license information.

package com.microsoft.azure.sdk.iot.service.transport.amqps;

import com.microsoft.azure.sdk.iot.service.exceptions.IotHubException;
import com.microsoft.azure.sdk.iot.service.messaging.IotHubServiceClientProtocol;
import com.microsoft.azure.sdk.iot.service.messaging.MessagingClient;
import com.microsoft.azure.sdk.iot.service.messaging.MessagingClientOptions;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.Assume;
import org.junit.BeforeClass;
import org.junit.Test;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;
import java.io.DataInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class AmqpConnectionTlsTest
{
    private static final String HOST_NAME = "localhost";
    private static final int TIMEOUT_MILLISECONDS = 10000;
    private static final X500Name ISSUER = new X500Name("CN=Test CA");
    private static KeyPair issuerKeys;
    private static X509Certificate issuer;
    private static SSLContext trustedClientContext;

    @BeforeClass
    public static void createTestAuthority() throws Exception
    {
        issuerKeys = generateKeys();
        issuer = issueCertificate(issuerKeys, null);

        KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
        trustStore.load(null, null);
        trustStore.setCertificateEntry("issuer", issuer);
        TrustManagerFactory trustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trustManagers.init(trustStore);
        trustedClientContext = SSLContext.getInstance("TLSv1.2");
        trustedClientContext.init(null, trustManagers.getTrustManagers(), null);
    }

    @Test
    public void acceptsTrustedCertificateForHubName() throws Exception
    {
        assertTrue(handshake(HOST_NAME, trustedClientContext));
    }

    @Test
    public void rejectsTrustedCertificateForDifferentName() throws Exception
    {
        assertFalse(handshake("wrong.example", trustedClientContext));
    }

    @Test
    public void rejectsUntrustedCertificateForHubName() throws Exception
    {
        assertFalse(handshake(HOST_NAME, null));
    }

    private static boolean handshake(String dnsName, SSLContext clientContext) throws Exception
    {
        try (SSLServerSocket server = (SSLServerSocket) serverContext(dnsName).getServerSocketFactory().createServerSocket())
        {
            InetSocketAddress address = new InetSocketAddress(HOST_NAME, 5671);
            assertTrue(address.getAddress().isLoopbackAddress());
            server.setReuseAddress(true);
            server.setSoTimeout(TIMEOUT_MILLISECONDS);
            try
            {
                server.bind(address);
            }
            catch (BindException portInUse)
            {
                Assume.assumeNoException(portInUse);
            }

            MessagingClient client = new MessagingClient(HOST_NAME,
                request -> { throw new AssertionError("TLS does not require a token"); },
                IotHubServiceClientProtocol.AMQPS, MessagingClientOptions.builder().sslContext(clientContext).build());
            FutureTask<Boolean> handshake = new FutureTask<>(() -> acceptConnection(server));
            new Thread(handshake, "AMQPS test listener").start();
            Exception clientError = null;
            try
            {
                client.open(TIMEOUT_MILLISECONDS);
            }
            catch (IOException | IotHubException e)
            {
                clientError = e;
            }
            finally
            {
                client.close();
            }

            // The listener closes before AMQP opens, so a client error alone does not imply TLS rejection.
            boolean accepted = handshake.get(TIMEOUT_MILLISECONDS, TimeUnit.MILLISECONDS);
            if (!accepted)
            {
                assertNotNull("The client must report a failed TLS handshake", clientError);
            }
            return accepted;
        }
    }

    private static boolean acceptConnection(SSLServerSocket server) throws IOException
    {
        try (SSLSocket socket = (SSLSocket) server.accept())
        {
            socket.setSoTimeout(TIMEOUT_MILLISECONDS);
            try
            {
                socket.startHandshake();
            }
            catch (SSLHandshakeException rejected)
            {
                return false;
            }

            byte[] header = new byte[4];
            new DataInputStream(socket.getInputStream()).readFully(header);
            assertArrayEquals(new byte[] {'A', 'M', 'Q', 'P'}, header);
            return true;
        }
    }

    private static KeyPair generateKeys() throws Exception
    {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private static X509Certificate issueCertificate(KeyPair keys, String dnsName) throws Exception
    {
        boolean isAuthority = dnsName == null;
        long now = System.currentTimeMillis();
        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(
            ISSUER, BigInteger.valueOf(now), new Date(now - TimeUnit.MINUTES.toMillis(1)),
            new Date(now + TimeUnit.DAYS.toMillis(1)), isAuthority ? ISSUER : new X500Name("CN=Test server"), keys.getPublic());
        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(isAuthority));
        if (!isAuthority)
        {
            builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(new GeneralName(GeneralName.dNSName, dnsName)));
        }

        return new JcaX509CertificateConverter().getCertificate(
            builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(issuerKeys.getPrivate())));
    }

    private static SSLContext serverContext(String dnsName) throws Exception
    {
        KeyPair keys = generateKeys();
        X509Certificate certificate = issueCertificate(keys, dnsName);
        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        keyStore.load(null, null);
        char[] password = new char[0];
        keyStore.setKeyEntry("server", keys.getPrivate(), password, new X509Certificate[] {certificate, issuer});
        KeyManagerFactory keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagers.init(keyStore, password);
        SSLContext context = SSLContext.getInstance("TLSv1.2");
        context.init(keyManagers.getKeyManagers(), null, null);
        return context;
    }
}
