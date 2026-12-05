package org.tvrenamer.controller.tvdb;

import static org.junit.jupiter.api.Assertions.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.tvrenamer.controller.net.KeyCheck;
import org.tvrenamer.controller.net.HttpTransport;
import org.tvrenamer.controller.net.HttpTransport.TransportResponse;
import org.tvrenamer.model.TVRenamerIOException;

public class TvdbV4ClientTest {

    /** Scriptable transport: returns queued responses, records requests. */
    static final class FakeTransport implements HttpTransport {
        final List<String> calls = new ArrayList<>();
        final List<TransportResponse> getQueue = new ArrayList<>();
        int logins = 0;
        /** When set, returned as the login response body instead of the default success shape. */
        String loginBodyOverride;

        @Override
        public TransportResponse post(String url, String body, Map<String, String> h) {
            calls.add("POST " + url);
            if (url.endsWith("/login")) {
                logins++;
                if (loginBodyOverride != null) {
                    return new TransportResponse(200, loginBodyOverride);
                }
                return new TransportResponse(200, "{\"status\":\"success\",\"data\":{\"token\":\"tok" + logins + "\"}}");
            }
            return new TransportResponse(404, "");
        }

        @Override
        public TransportResponse get(String url, Map<String, String> h) {
            calls.add("GET " + url + " auth=" + h.get("Authorization"));
            return getQueue.remove(0);
        }
    }

    @Test
    public void loginOnceThenReuseToken() throws Exception {
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(200, "{\"ok\":1}"));
        t.getQueue.add(new TransportResponse(200, "{\"ok\":2}"));
        TvdbV4Client c = new TvdbV4Client(t, () -> "key");

        c.searchSeriesJson("solar drift");
        c.searchSeriesJson("westmark");

        assertEquals(1, t.logins, "should log in once and reuse token");
        assertTrue(t.calls.stream().anyMatch(s -> s.contains("auth=Bearer tok1")));
    }

    @Test
    public void reloginAndRetryOn401() throws Exception {
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(401, ""));           // first GET: expired
        t.getQueue.add(new TransportResponse(200, "{\"ok\":1}")); // retry after re-login
        TvdbV4Client c = new TvdbV4Client(t, () -> "key");

        String body = c.searchSeriesJson("solar drift");
        assertEquals("{\"ok\":1}", body);
        assertEquals(2, t.logins, "expired token forces a second login");
    }

    @Test
    public void secondConsecutive401Throws() {
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(401, ""));
        t.getQueue.add(new TransportResponse(401, ""));
        TvdbV4Client c = new TvdbV4Client(t, () -> "key");
        assertThrows(TVRenamerIOException.class, () -> c.searchSeriesJson("x"));
    }

    @Test
    public void blankKeyFailsFastWithoutNetwork() {
        FakeTransport t = new FakeTransport();
        TvdbV4Client c = new TvdbV4Client(t, () -> "  ");
        assertThrows(TVRenamerIOException.class, () -> c.searchSeriesJson("x"));
        assertTrue(t.calls.isEmpty(), "must not touch the network with a blank key");
    }

    @Test
    public void emptyDataObjectInLoginBodyThrowsInsteadOfNpe() {
        FakeTransport t = new FakeTransport();
        t.loginBodyOverride = "{\"data\":{}}";
        TvdbV4Client c = new TvdbV4Client(t, () -> "key");
        assertThrows(TVRenamerIOException.class, () -> c.searchSeriesJson("x"));
    }

    @Test
    public void nullDataInLoginBodyThrowsInsteadOfClassCastException() {
        FakeTransport t = new FakeTransport();
        t.loginBodyOverride = "{\"data\":null}";
        TvdbV4Client c = new TvdbV4Client(t, () -> "key");
        assertThrows(TVRenamerIOException.class, () -> c.searchSeriesJson("x"));
    }

    @Test
    public void episodesUrlIncludesLanguageSegmentWhenProvided() throws Exception {
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(200, "{\"data\":{\"episodes\":[]}}"));
        TvdbV4Client c = new TvdbV4Client(t, () -> "key");
        c.episodesJson(555, "default", "eng", 0);
        assertTrue(t.calls.stream().anyMatch(
            s -> s.contains("/series/555/episodes/default/eng?page=0")),
            "expected language segment in episodes URL; calls=" + t.calls);
    }

    @Test
    public void episodesUrlOmitsLanguageSegmentWhenNull() throws Exception {
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(200, "{\"data\":{\"episodes\":[]}}"));
        TvdbV4Client c = new TvdbV4Client(t, () -> "key");
        c.episodesJson(555, "default", null, 0);
        assertTrue(t.calls.stream().anyMatch(
            s -> s.contains("/series/555/episodes/default?page=0")
              && !s.contains("/default/")),
            "expected no language segment; calls=" + t.calls);
    }

    @Test
    public void seriesTranslationUrlIsCorrect() throws Exception {
        FakeTransport t = new FakeTransport();
        t.getQueue.add(new TransportResponse(200, "{\"data\":{\"name\":\"Sun City\",\"language\":\"eng\"}}"));
        TvdbV4Client c = new TvdbV4Client(t, () -> "key");
        String json = c.seriesTranslationJson(555, "eng");
        assertTrue(t.calls.stream().anyMatch(s -> s.contains("/series/555/translations/eng")),
            "calls=" + t.calls);
        assertTrue(json.contains("Sun City"));
    }

    /** Transport whose login answers with the given status. */
    private static HttpTransport loginAnswering(int status) {
        return new HttpTransport() {
            public TransportResponse post(String url, String body, Map<String, String> h) {
                return new TransportResponse(status, "");
            }
            public TransportResponse get(String url, Map<String, String> h) {
                return new TransportResponse(200, "{\"data\":[]}");
            }
        };
    }

    @Test
    public void checkKeyTellsRejectedFromUnreachable() {
        assertEquals(KeyCheck.REJECTED,
            new TvdbV4Client(loginAnswering(401), () -> "bad").checkKey());
        assertEquals(KeyCheck.UNREACHABLE,
            new TvdbV4Client(loginAnswering(503), () -> "key").checkKey(),
            "a server error must not be reported as a rejected key");
        HttpTransport timeout = new HttpTransport() {
            public TransportResponse post(String url, String body, Map<String, String> h)
                throws java.io.IOException {
                throw new java.net.http.HttpTimeoutException("timed out");
            }
            public TransportResponse get(String url, Map<String, String> h) {
                throw new UnsupportedOperationException();
            }
        };
        assertEquals(KeyCheck.UNREACHABLE, new TvdbV4Client(timeout, () -> "key").checkKey());
        FakeTransport ok = new FakeTransport();
        ok.getQueue.add(new TransportResponse(200, "{\"data\":[]}"));
        assertEquals(KeyCheck.VALID, new TvdbV4Client(ok, () -> "key").checkKey());
    }

    /** Login answers 401 to every key except the one in {@code goodKey}. */
    static final class KeyedTransport implements HttpTransport {
        int logins = 0;
        String goodKey = "good";

        @Override
        public TransportResponse post(String url, String body, Map<String, String> h) {
            logins++;
            if (body.contains("\"" + goodKey + "\"")) {
                return new TransportResponse(200, "{\"data\":{\"token\":\"tok" + logins + "\"}}");
            }
            return new TransportResponse(401, "");
        }

        @Override
        public TransportResponse get(String url, Map<String, String> h) {
            return new TransportResponse(200, "{}");
        }
    }

    @Test
    public void rejectedKeyIsNotResentUntilItChanges() throws Exception {
        KeyedTransport t = new KeyedTransport();
        String[] key = {"bad"};
        TvdbV4Client c = new TvdbV4Client(t, () -> key[0]);

        for (int i = 0; i < 5; i++) {
            assertThrows(org.tvrenamer.model.AuthRejectedException.class,
                () -> c.searchSeriesJson("x"));
        }
        assertEquals(1, t.logins, "a rejected key must be sent only once");

        key[0] = "good";
        assertEquals("{}", c.searchSeriesJson("x"));
        assertEquals(2, t.logins, "a changed key is tried again");

        key[0] = "bad2";
        assertThrows(org.tvrenamer.model.AuthRejectedException.class,
            () -> c.searchSeriesJson("x"));
        assertEquals(3, t.logins, "changing the key invalidates the old token");
    }

    @Test
    public void checkKeyAlwaysAsksTheServer() {
        KeyedTransport t = new KeyedTransport();
        TvdbV4Client c = new TvdbV4Client(t, () -> "bad");
        assertEquals(KeyCheck.REJECTED, c.checkKey());
        assertEquals(KeyCheck.REJECTED, c.checkKey());
        assertEquals(2, t.logins);
    }
}
