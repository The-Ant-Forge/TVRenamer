package org.tvrenamer.controller;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.tvrenamer.model.TVRenamerIOException;

public class HttpConnectionHandlerTest {

    @Test
    public void failureIsThrownNotLoggedLoudly() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            ex.sendResponseHeaders(404, -1);
            ex.close();
        });
        server.start();
        Logger log = Logger.getLogger(HttpConnectionHandler.class.getName());
        List<LogRecord> loud = new ArrayList<>();
        Handler h = new Handler() {
            @Override public void publish(LogRecord r) {
                if (r.getLevel().intValue() >= Level.WARNING.intValue()) {
                    loud.add(r);
                }
            }
            @Override public void flush() {}
            @Override public void close() {}
        };
        log.addHandler(h);
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/x";
            TVRenamerIOException e = assertThrows(TVRenamerIOException.class,
                () -> new HttpConnectionHandler().downloadUrl(url));
            assertTrue(e.getMessage().contains("404"), e.getMessage() + " / " + e.getCause());
            assertTrue(loud.isEmpty(),
                "the caller reports the failure; the handler must not log it as well");
        } finally {
            log.removeHandler(h);
            server.stop(0);
        }
    }
}
