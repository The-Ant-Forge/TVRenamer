package org.tvrenamer.model;

/**
 * One poster image available for a movie.
 *
 * @param filePath provider image path, e.g. "/abc.jpg"
 * @param language ISO 639-1 language of any text on the poster, or "" for
 *                 a textless poster
 * @param width full-size width in pixels
 * @param height full-size height in pixels
 * @param voteAverage provider vote average (higher is more popular)
 */
public record PosterOption(
    String filePath,
    String language,
    int width,
    int height,
    double voteAverage
) {
    /** @return a short label such as "en", "No text" */
    public String languageLabel() {
        return language.isEmpty() ? "No text" : language;
    }
}
