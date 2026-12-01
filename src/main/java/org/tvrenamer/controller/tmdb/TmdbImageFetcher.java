package org.tvrenamer.controller.tmdb;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Fetches JPEG images from the TMDB image CDN.
 *
 * <p>Image paths come from provider responses, so they are validated against
 * TMDB's "/name.jpg" shape before use; the response is size-capped and must
 * start with a JPEG signature.
 */
public final class TmdbImageFetcher {

    /** Width used when embedding cover art. */
    public static final String COVER_SIZE = "w780";
    /** Width used for chooser thumbnails. */
    public static final String THUMB_SIZE = "w185";

    private static final String IMAGE_BASE = "https://image.tmdb.org/t/p/";
    private static final Pattern VALID_PATH = Pattern.compile("/[A-Za-z0-9_-]+\\.jpg");
    private static final Pattern VALID_SIZE = Pattern.compile("w\\d{2,4}|original");
    private static final long MAX_BYTES = 10L * 1024 * 1024;

    private static final HttpClient CLIENT = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private TmdbImageFetcher() {}

    /** @return true if the path has TMDB's image-path shape */
    public static boolean isValidPath(String path) {
        return path != null && VALID_PATH.matcher(path).matches();
    }

    /**
     * @param path TMDB image path such as "/abc.jpg"
     * @param size TMDB size such as "w185" or "w780"
     * @return the JPEG bytes
     * @throws IOException on invalid input, HTTP failure, oversize or non-JPEG data
     */
    public static byte[] fetch(String path, String size) throws IOException {
        if (!isValidPath(path) || size == null || !VALID_SIZE.matcher(size).matches()) {
            throw new IOException("invalid image path or size");
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(IMAGE_BASE + size + path))
            .timeout(Duration.ofSeconds(60))
            .GET()
            .build();
        HttpResponse<InputStream> resp;
        try {
            resp = CLIENT.send(req, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
        try (InputStream in = resp.body()) {
            if (resp.statusCode() != 200) {
                throw new IOException("image HTTP " + resp.statusCode());
            }
            byte[] bytes = readCapped(in);
            if (!isJpeg(bytes)) {
                throw new IOException("image is not a JPEG");
            }
            return bytes;
        }
    }

    static byte[] readCapped(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > MAX_BYTES) {
                throw new IOException("image larger than limit");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    static boolean isJpeg(byte[] b) {
        return b.length >= 4
            && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }
}
