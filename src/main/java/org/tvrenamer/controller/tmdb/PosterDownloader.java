package org.tvrenamer.controller.tmdb;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Downloads a TMDB poster to a temporary JPEG file for embedding as cover art.
 *
 * <p>Implementations return null on any failure; tagging then continues
 * without a cover. The caller deletes the returned file.
 */
@FunctionalInterface
public interface PosterDownloader {

    /**
     * @param posterPath TMDB poster path such as "/abc.jpg" (may be blank)
     * @return a temp file holding the JPEG, or null if unavailable
     */
    Path download(String posterPath);

    /** Real downloader against the TMDB image CDN. */
    PosterDownloader TMDB = new PosterDownloader() {
        private static final String IMAGE_BASE = "https://image.tmdb.org/t/p/w780";
        private static final long MAX_BYTES = 10L * 1024 * 1024;
        private final Logger logger = Logger.getLogger(PosterDownloader.class.getName());
        private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

        @Override
        public Path download(String posterPath) {
            // Poster paths are "/<name>.jpg"; refuse anything else so a hostile
            // response cannot steer the request elsewhere.
            if (posterPath == null || !posterPath.matches("/[A-Za-z0-9_-]+\\.jpg")) {
                return null;
            }
            Path tmp = null;
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(IMAGE_BASE + posterPath))
                    .timeout(Duration.ofSeconds(60))
                    .GET()
                    .build();
                HttpResponse<InputStream> resp =
                    client.send(req, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream in = resp.body()) {
                    if (resp.statusCode() != 200) {
                        logger.fine("poster download HTTP " + resp.statusCode());
                        return null;
                    }
                    tmp = Files.createTempFile("tvr-cover-", ".jpg");
                    Files.copy(limited(in), tmp, StandardCopyOption.REPLACE_EXISTING);
                }
                if (!isJpeg(tmp)) {
                    Files.deleteIfExists(tmp);
                    return null;
                }
                return tmp;
            } catch (IOException e) {
                logger.log(Level.FINE, "poster download failed", e);
                deleteQuietly(tmp);
                return null;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                deleteQuietly(tmp);
                return null;
            }
        }

        private InputStream limited(InputStream in) {
            return new InputStream() {
                private long count;

                @Override
                public int read() throws IOException {
                    int b = in.read();
                    if (b >= 0 && ++count > MAX_BYTES) {
                        throw new IOException("poster larger than limit");
                    }
                    return b;
                }

                @Override
                public int read(byte[] buf, int off, int len) throws IOException {
                    int n = in.read(buf, off, len);
                    if (n > 0) {
                        count += n;
                        if (count > MAX_BYTES) {
                            throw new IOException("poster larger than limit");
                        }
                    }
                    return n;
                }
            };
        }

        private boolean isJpeg(Path file) throws IOException {
            if (Files.size(file) < 4) {
                return false;
            }
            byte[] head = new byte[3];
            try (InputStream in = Files.newInputStream(file)) {
                if (in.read(head) != 3) {
                    return false;
                }
            }
            return (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF;
        }

        private void deleteQuietly(Path p) {
            if (p != null) {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // best effort
                }
            }
        }
    };
}
