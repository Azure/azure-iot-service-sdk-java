// Copyright (c) Microsoft Corporation. All rights reserved.
// Licensed under the MIT License.

package com.microsoft.azure.sdk.iot.service.query;

import org.junit.Test;

import java.util.NoSuchElementException;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class JobQueryResponseTest
{
    @Test
    public void hasNextIsFalseForEmptyResultWithDefaultContinuationToken()
    {
        JobQueryResponse response = new JobQueryResponse("[]", null, "select * from devices.jobs");

        assertFalse(response.hasNext());
    }

    @Test
    public void hasNextIsFalseWhenContinuationTokenIsEmpty()
    {
        JobQueryResponse response = new JobQueryResponse("[]", null, "select * from devices.jobs");
        response.setContinuationToken("");

        assertFalse(response.hasNext());
    }

    @Test
    public void hasNextIsTrueWhileContinuationTokenIsPresent()
    {
        JobQueryResponse response = new JobQueryResponse("[]", null, "select * from devices.jobs");
        response.setContinuationToken("next-page-token");

        assertTrue(response.hasNext());
    }

    @Test(expected = NoSuchElementException.class)
    public void nextThrowsNoSuchElementExceptionForEmptyResultWithDefaultToken() throws Exception
    {
        JobQueryResponse response = new JobQueryResponse("[]", null, "select * from devices.jobs");

        response.next();
    }
}
