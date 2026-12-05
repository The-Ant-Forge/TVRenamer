package org.tvrenamer.controller.tvmaze;

import static org.junit.jupiter.api.Assertions.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.tvrenamer.controller.net.HttpTransport;
import org.tvrenamer.controller.net.HttpTransport.TransportResponse;
import org.tvrenamer.model.TVRenamerIOException;
import org.tvrenamer.model.TransientIOException;

public class TvMazeClientTest {

    static final class FakeTransport implements HttpTransport {
        final List<String> calls = new ArrayList<>();
        final List<TransportResponse> getQueue = new ArrayList<>();
        public TransportResponse post(String u, String b, Map<String,String> h) {
            return new TransportResponse(405, "");
        }
        public TransportResponse get(String u, Map<String,String> h) {
            calls.add("GET " + u);
            return getQueue.remove(0);
        }
    }

    @Test
    public void searchUrlEncodesQuery() throws Exception {
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(200, "[]"));
        new TvMazeClient(t).searchShowsJson("solar drift");
        assertTrue(t.calls.stream().anyMatch(
            s -> s.contains("https://api.tvmaze.com/search/shows?q=solar%20drift")
              || s.contains("/search/shows?q=solar+drift")),
            "calls=" + t.calls);
    }

    @Test
    public void episodesUrlIsCorrect() throws Exception {
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(200, "[]"));
        new TvMazeClient(t).episodesJson(38052);
        assertTrue(t.calls.stream().anyMatch(s -> s.contains("/shows/38052/episodes")),
            "calls=" + t.calls);
    }

    @Test
    public void rateLimitAndServerErrorsAreTransient() {
        // Retrying is the shared transport's job (see RetryingTransportTest);
        // the client reports what is left as a transient failure, which the
        // lookups do not cache for the session.
        for (int status : new int[] {429, 503}) {
            FakeTransport t = new FakeTransport();
            t.getQueue.add(new TransportResponse(status, ""));
            TVRenamerIOException e = assertThrows(TVRenamerIOException.class,
                () -> new TvMazeClient(t).searchShowsJson("x"));
            assertTrue(TransientIOException.isTransient(e), "HTTP " + status);
        }
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(404, ""));
        TVRenamerIOException e = assertThrows(TVRenamerIOException.class,
            () -> new TvMazeClient(t).showJson(5));
        assertFalse(TransientIOException.isTransient(e), "404 is an answer");
    }

    @Test
    public void non200Throws() {
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(500, ""));
        assertThrows(TVRenamerIOException.class, () -> new TvMazeClient(t).episodesJson(1));
    }
}
