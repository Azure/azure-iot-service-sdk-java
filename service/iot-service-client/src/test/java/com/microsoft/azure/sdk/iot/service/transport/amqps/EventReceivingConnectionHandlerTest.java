/*
 * Copyright (c) Microsoft. All rights reserved.
 * Licensed under the MIT license. See LICENSE file in the project root for full license information.
 */

package com.microsoft.azure.sdk.iot.service.transport.amqps;

import com.azure.core.credential.TokenCredential;
import com.microsoft.azure.proton.transport.proxy.impl.ProxyHandlerImpl;
import com.microsoft.azure.proton.transport.proxy.impl.ProxyImpl;
import com.microsoft.azure.proton.transport.ws.impl.WebSocketImpl;
import com.microsoft.azure.sdk.iot.service.ProxyOptions;
import com.microsoft.azure.sdk.iot.service.auth.IotHubConnectionStringBuilder;
import com.microsoft.azure.sdk.iot.service.exceptions.IotHubException;
import com.microsoft.azure.sdk.iot.service.messaging.AcknowledgementType;
import com.microsoft.azure.sdk.iot.service.messaging.FileUploadNotification;
import com.microsoft.azure.sdk.iot.service.messaging.IotHubServiceClientProtocol;
import mockit.Deencapsulation;
import mockit.Expectations;
import mockit.Mocked;
import mockit.integration.junit4.JMockit;
import org.apache.qpid.proton.Proton;
import org.apache.qpid.proton.amqp.messaging.Source;
import org.apache.qpid.proton.amqp.messaging.Target;
import org.apache.qpid.proton.codec.ReadableBuffer;
import org.apache.qpid.proton.engine.Connection;
import org.apache.qpid.proton.engine.Delivery;
import org.apache.qpid.proton.engine.Event;
import org.apache.qpid.proton.engine.Link;
import org.apache.qpid.proton.engine.Receiver;
import org.apache.qpid.proton.engine.Sasl;
import org.apache.qpid.proton.engine.Sender;
import org.apache.qpid.proton.engine.Session;
import org.apache.qpid.proton.engine.SslDomain;
import org.apache.qpid.proton.engine.SslPeerDetails;
import org.apache.qpid.proton.engine.Transport;
import org.apache.qpid.proton.engine.impl.TransportInternal;
import org.apache.qpid.proton.message.Message;
import org.apache.qpid.proton.reactor.FlowController;
import org.apache.qpid.proton.reactor.Handshaker;
import org.junit.Test;
import org.junit.runner.RunWith;

import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.util.Map;
import java.util.function.Function;

/** Unit tests for EventReceivingConnectionHandler */
@RunWith(JMockit.class)
public class EventReceivingConnectionHandlerTest
{
    private static final String HOST_NAME = "hub.example.com";

    @Mocked TokenCredential credential;
    @Mocked Handshaker handshaker;
    @Mocked FlowController flowcontroller;
    @Mocked Proton proton;
    @Mocked Message message;
    @Mocked Connection connection;
    @Mocked Session session;
    @Mocked Transport transport;
    @Mocked TransportInternal transportInternal;
    @Mocked WebSocketImpl webSocket;
    @Mocked Sasl sasl;
    @Mocked SslDomain sslDomain;
    @Mocked SslPeerDetails sslPeerDetails;
    @Mocked Event event;
    @Mocked Receiver receiver;
    @Mocked Delivery delivery;
    @Mocked Sender sender;
    @Mocked Target target;
    @Mocked Link link;
    @Mocked Source source;
    @Mocked ReadableBuffer readBuf;
    @Mocked ProxyOptions mockedProxyOptions;
    @Mocked ProxyImpl mockedProxyImpl;
    @Mocked ProxyHandlerImpl mockedProxyHandlerImpl;
    @Mocked SSLContext mockedSslContext;
    @Mocked IotHubConnectionStringBuilder mockIotHubConnectionStringBuilder;

    Function<FileUploadNotification, AcknowledgementType> fileUploadNotificationReceivedCallback = notification -> AcknowledgementType.COMPLETE;

    // Tests_SRS_SERVICE_SDK_JAVA_AMQPFILEUPLOADNOTIFICATIONRECEIVEDHANDLER_25_021: [** The constructor shall throw IllegalArgumentException if any of the parameters are null or empty **]
    @Test (expected = IllegalArgumentException.class)
    public void amqpReceiveHandlerNullHostNameThrows()
    {
        // Arrange
        final String hostName = null;
        final String userName = "bbb";
        final String sasToken = "ccc";
        IotHubServiceClientProtocol iotHubServiceClientProtocol = IotHubServiceClientProtocol.AMQPS;

        // Act
        Object amqpReceiveHandler = Deencapsulation.newInstance(EventReceivingConnectionHandler.class, String.class, userName, sasToken, iotHubServiceClientProtocol, fileUploadNotificationReceivedCallback, mockedProxyOptions, mockedSslContext, 230);
    }

    @Test (expected = IllegalArgumentException.class)
    public void amqpReceiveHandlerNullSasTokenThrows()
    {
        // Arrange
        final String hostName = "abc";
        final String userName = "bbb";
        final String sasToken = null;
        IotHubServiceClientProtocol iotHubServiceClientProtocol = IotHubServiceClientProtocol.AMQPS;

        // Act
        Object amqpReceiveHandler = Deencapsulation.newInstance(EventReceivingConnectionHandler.class, hostName, userName, String.class, iotHubServiceClientProtocol, fileUploadNotificationReceivedCallback, mockedProxyOptions, mockedSslContext, 230);
    }

    @Test
    public void onConnectionBoundVerifiesHubNameForAmqps()
    {
        verifyConnectionBound(IotHubServiceClientProtocol.AMQPS, null, 5671);
    }

    @Test
    public void onConnectionBoundVerifiesHubNameForAmqpsWs()
    {
        verifyConnectionBound(IotHubServiceClientProtocol.AMQPS_WS, null, 443);
    }

    // Tests_SRS_SERVICE_SDK_JAVA_AMQPFILEUPLOADNOTIFICATIONRECEIVEDHANDLER_25_018: [The event handler shall initialize WebSocket if the protocol is AMQPS_WS]
    @Test
    public void onConnectionBoundVerifiesHubNameForAmqpsWsWithProxy()
    {
        new Expectations()
        {
            {
                new ProxyImpl();
                result = mockedProxyImpl;
                new ProxyHandlerImpl();
                result = mockedProxyHandlerImpl;
                mockedProxyImpl.configure(HOST_NAME + ":443", (Map<String, String>) any, mockedProxyHandlerImpl, transportInternal);
                transportInternal.addTransportLayer(mockedProxyImpl);
                new WebSocketImpl(anyInt);
                result = webSocket;
                webSocket.configure(HOST_NAME, anyString, anyString, 443, anyString, null, null);
                transportInternal.addTransportLayer(webSocket);
            }
        };

        verifyConnectionBound(IotHubServiceClientProtocol.AMQPS_WS, mockedProxyOptions, 443);
    }

    // Tests_SRS_SERVICE_SDK_JAVA_AMQPFILEUPLOADNOTIFICATIONRECEIVEDHANDLER_25_009: [The event handler shall set the SASL mechanism to ANONYMOUS]
    // Tests_SRS_SERVICE_SDK_JAVA_AMQPFILEUPLOADNOTIFICATIONRECEIVEDHANDLER_25_010: [The event handler shall use VERIFY_PEER_NAME with the IoT Hub host name and port]
    private void verifyConnectionBound(IotHubServiceClientProtocol protocol, ProxyOptions proxyOptions, int expectedPort)
    {
        EventReceivingConnectionHandler handler = new EventReceivingConnectionHandler(
            HOST_NAME, credential, protocol, fileUploadNotificationReceivedCallback, null, null, proxyOptions, mockedSslContext, 230);

        new Expectations()
        {
            {
                event.getConnection();
                result = connection;
                connection.getTransport();
                result = transportInternal;
                transportInternal.sasl().setMechanisms("ANONYMOUS");
                Proton.sslDomain();
                result = sslDomain;
                sslDomain.setSslContext(mockedSslContext);
                sslDomain.init(SslDomain.Mode.CLIENT);
                sslDomain.setPeerAuthentication(SslDomain.VerifyMode.VERIFY_PEER_NAME);
                Proton.sslPeerDetails(HOST_NAME, expectedPort);
                result = sslPeerDetails;
                transportInternal.ssl(sslDomain, sslPeerDetails);
            }
        };

        handler.onConnectionBound(event);
    }

    // Tests_SRS_SERVICE_SDK_JAVA_AMQPFILEUPLOADNOTIFICATIONRECEIVEDHANDLER_34_023: [if 'connectionWasOpened' is false, or 'isConnectionError' is true, this function shall throw an IOException]
    @Test (expected = IotHubException.class)
    public void verifyConnectionOpenedChecksThatConnectionWasOpened() throws IOException, IotHubException
    {
        // Arrange
        String connectionString = "aaa";
        IotHubServiceClientProtocol iotHubServiceClientProtocol = IotHubServiceClientProtocol.AMQPS_WS;
        EventReceivingConnectionHandler amqpReceiveHandler = new EventReceivingConnectionHandler(connectionString, iotHubServiceClientProtocol, fileUploadNotificationReceivedCallback, null, null, mockedProxyOptions, mockedSslContext, 230);

        Deencapsulation.setField(amqpReceiveHandler, "protonJExceptionParser", new ProtonJExceptionParser(new IotHubException()));

        // Act
        Deencapsulation.invoke(amqpReceiveHandler, "verifyConnectionWasOpened");
    }
}