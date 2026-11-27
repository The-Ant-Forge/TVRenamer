package org.tvrenamer.model;

/**
 * What kind of media a dropped file is believed to be.
 *
 * <p>Files whose names carry a season/episode marker are {@link #EPISODE}s.
 * Movie-container files (.mkv/.mp4) without such a marker are classified as
 * {@link #MOVIE}s and follow the movie lookup, rename and tagging path.
 */
public enum MediaKind {
    EPISODE,
    MOVIE,
}
