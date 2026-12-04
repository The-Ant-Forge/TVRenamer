package org.tvrenamer.model;

public enum UserPreference {
    REPLACEMENT_MASK,
    MOVE_SELECTED,
    RENAME_SELECTED,
    REMOVE_EMPTY,
    DELETE_ROWS,
    DEST_DIR,
    SEASON_PREFIX,
    LEADING_ZERO,
    ADD_SUBDIRS,
    IGNORE_REGEX,

    // File extensions accepted when adding files; others are never added.
    ALLOWED_EXTENSIONS,

    SHOW_NAME_OVERRIDES,
    PREFER_DVD_ORDER,
    THEME_MODE,
    EPISODE_DATA_PROVIDER,
    TVDB_V4_API_KEY,
    TITLE_LANGUAGE,

    // File timestamp policy (e.g., preserve original mtime vs set to now) for move/rename operations.
    FILE_MTIME_POLICY,

    // Overwrite destination files instead of creating versioned suffixes like (1), (2).
    OVERWRITE_DESTINATION,

    // After move, clean up duplicate video files (same base name, different extension).
    CLEANUP_DUPLICATES,

    // Tag video files with TV metadata (show, season, episode, title) after move.
    TAG_VIDEO_METADATA,

    // Merge sibling subtitle files into renamed media files.
    MERGE_SUBTITLES,

    // Default 3-letter ISO 639-2 B-form language code used when a subtitle filename has no tag.
    DEFAULT_SUBTITLE_LANGUAGE,

    // Delete sibling subtitle files after a successful merge + move.
    DELETE_SUBTITLES_AFTER_MERGE,

    // Movie destination, rename mask, cover art, detection on/off.
    MOVIE_SETTINGS,

    // TMDB/OMDb credentials or certification country: cached lookups must be dropped.
    MOVIE_API_KEYS,

    // Since this is only meaningful at startup, it probably should not be watched
    UPDATE_CHECK,
}
