# Preferences dialog reorganisation (short design)

## Why

The dialog mixes two ways of grouping settings. "Movies" and "Matching" are
per content type; "Renaming" is per task; "General" holds app-wide settings
next to TV-only ones (TV folder, season prefix, TVDB provider, DVD order).
Movie users read past TV settings, and the TV and movie data sources live on
different tabs. The user wants rename templates for TV and movies side by side,
which commits the dialog to grouping by task. This applies that everywhere.

## Goals

- Group by task: each tab answers one question (how are files named, where
  do they go, where does data come from, what gets written into the file).
- Movie rename template sits under the TV one, with clickable/draggable token
  pills and a live preview, like TV has today.
- One "Enable renaming" checkbox at the top of the Renaming tab, covering TV
  and movies (moved off General). Same for "Enable moving" on Moving.
- New movie token `%D` (director).

## Non-goals

- No change to how settings are stored (prefs keys unchanged, so no migration).
- No per-type rename switch (rejected: the main window's Rename/Full/Dry Run
  button could no longer describe a mixed batch).
- Matching tab unchanged.

## Approaches considered

1. **Group by task (chosen).** Six tabs. Matches the Renaming decision.
2. Group by content type (General / TV / Movies / Matching). Fewer tabs, but
   contradicts putting both templates on one tab, and duplicates shared
   settings (tagging, subtitles, file handling) or leaves them on General.
3. Only move the movie template (no reorg). Least risk, but leaves General
   overloaded and the TV/movie data sources split.

## Layout

| Tab | Contents |
|---|---|
| General | Adding files (recurse folders, ignore keywords); File handling (overwrite, cleanup duplicates, delete rows after move, set mtime to now); Application (theme, updates) |
| Renaming | Enable renaming; TV: token pills (wrapping), template, preview; Movies: token pills, template, preview, Plex editions |
| Moving | Enable moving; TV: TV folder, season prefix + leading zero; Movies: movie folder; remove emptied directories |
| Data Sources | TV: provider, v4 key + Validate, title language, DVD order; Movies: detection checkbox, TMDB key, OMDb key, Validate |
| Tagging | Tag video files; Movies: embed poster, rating country; Subtitles: merge, default language, delete after merge, tool status |
| Matching | Unchanged |

## Behaviour details

- Unchecking "Enable renaming" disables both template fields and the editions
  checkbox; unchecking "Enable moving" disables the folder fields, browse
  buttons and season prefix controls (today it disables the TV ones only).
- Movie tokens: `%T` title, `%Y` year, `%D` director (first listed), `%r`
  resolution. A missing value removes the token and any empty brackets
  around it, as `%Y` and `%r` already do. Default stays `%T (%Y)`.
- Movie preview uses `MovieReplacementFormatter` on a fictional sample movie,
  so the preview matches real output exactly.
- Token pills wrap across the tab width instead of stacking one per line, so
  both sections fit.

## Builder's calls (mine, correctable)

- Token pill code moves out of `PreferencesDialog` into a small reusable
  helper that takes its target text field, so TV and movie pills share it.
- `MoviesPreferencesTab` becomes a set of movie sections the dialog places on
  the shared tabs, instead of building a tab of its own.
- Help pages and tooltips that name tabs are updated to the new names.
