package org.tvrenamer.controller.net;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import org.junit.jupiter.api.Test;
import org.tvrenamer.controller.net.HttpTransport.TransportResponse;

public class JdkHttpTransportTest {
    @Test
    public void constructs() {
        assertNotNull(new JdkHttpTransport());
    }

    @Test
    public void responseRecordHoldsValues() {
        TransportResponse r = new TransportResponse(200, "body");
        org.junit.jupiter.api.Assertions.assertEquals(200, r.status());
        org.junit.jupiter.api.Assertions.assertEquals("body", r.body());
    }
}
