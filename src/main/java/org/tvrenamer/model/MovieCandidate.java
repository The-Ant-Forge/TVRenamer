package org.tvrenamer.model;

/**
 * One movie search result, before full details are fetched.
 *
 * @param tmdbId provider id
 * @param title localized title
 * @param originalTitle original-language title, or ""
 * @param year release year, or null
 * @param overview plot synopsis, or ""
 * @param popularity provider popularity score (higher is more popular)
 * @param posterPath provider poster path, or ""
 */
public record MovieCandidate(
    int tmdbId,
    String title,
    String originalTitle,
    Integer year,
    String overview,
    double popularity,
    String posterPath
) {
    /** @return "Title (Year)", or just the title if the year is unknown */
    public String displayName() {
        return (year == null) ? title : title + " (" + year + ")";
    }
}
