package org.tvrenamer.model;

import java.util.List;

/**
 * Full movie details from the movie data provider, used for renaming and
 * tagging.
 *
 * @param tmdbId provider id
 * @param imdbId IMDb id ("tt..."), or "" if unknown
 * @param title display title
 * @param year release year, or null if unknown
 * @param releaseDate release date as YYYY-MM-DD, or ""
 * @param tagline short tagline, or ""
 * @param overview plot synopsis, or ""
 * @param genres genre names
 * @param cast top-billed cast names, in billing order
 * @param directors director names
 * @param producers producer names
 * @param studio first production company, or ""
 * @param certification age rating such as "R" or "PG-13", or ""
 * @param posterPath provider poster path ("/abc.jpg"), or ""
 */
public record Movie(
    int tmdbId,
    String imdbId,
    String title,
    Integer year,
    String releaseDate,
    String tagline,
    String overview,
    List<String> genres,
    List<String> cast,
    List<String> directors,
    List<String> producers,
    String studio,
    String certification,
    String posterPath
) {
    public Movie {
        genres = List.copyOf(genres);
        cast = List.copyOf(cast);
        directors = List.copyOf(directors);
        producers = List.copyOf(producers);
    }

    /** @return a copy with the given certification */
    public Movie withCertification(String cert) {
        return new Movie(tmdbId, imdbId, title, year, releaseDate, tagline, overview,
            genres, cast, directors, producers, studio, cert, posterPath);
    }

    /** @return a copy with the given poster path */
    public Movie withPosterPath(String path) {
        return new Movie(tmdbId, imdbId, title, year, releaseDate, tagline, overview,
            genres, cast, directors, producers, studio, certification, path);
    }

    /** @return "Title (Year)", or just the title if the year is unknown */
    public String displayName() {
        return (year == null) ? title : title + " (" + year + ")";
    }
}
