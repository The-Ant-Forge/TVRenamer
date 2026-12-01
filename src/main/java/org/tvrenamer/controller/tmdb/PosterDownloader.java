package org.tvrenamer.controller.tmdb;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
    PosterDownloader TMDB = posterPath -> {
        if (!TmdbImageFetcher.isValidPath(posterPath)) {
            return null;
        }
        Path tmp = null;
        try {
            byte[] bytes = TmdbImageFetcher.fetch(posterPath, TmdbImageFetcher.COVER_SIZE);
            tmp = Files.createTempFile("tvr-cover-", ".jpg");
            Files.write(tmp, bytes);
            return tmp;
        } catch (IOException e) {
            Logger.getLogger(PosterDownloader.class.getName())
                .log(Level.FINE, "poster download failed", e);
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // best effort
                }
            }
            return null;
        }
    };
}
