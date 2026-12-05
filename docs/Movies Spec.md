# Movies Spec

Status: shipped (merged to `master`). Later changes: Plex edition tags (Completed #78), preferences regrouped by task with a movie rename format beside the TV one and the `%D` token (Completed #79, #81), configurable rating country.

## Goal

Name and tag movie files in TVRenamer, the way an external movie tagger does today, reusing the existing results table, rename/move runner and tagging tools.

## Decisions

- **Mixed batches, auto-classified.** TV episodes and movies can be dropped together. Each file is classified on its own row, and the user can override any row (treat as movie / treat as TV).
- **Provider: TMDB.** Uses the user's own TMDB API key (v3 key or v4 read token), entered in Preferences > Data Sources. Unofficial keyless proxies are not used. An optional OMDb key supplies the US age rating when TMDB has none (only when the rating country is US, because OMDb's rating is the US one).
- **Settings live in a Movies section of three tabs**, beside the TV settings they mirror: Rename & Move (movie rename format and movie directory), Data Sources (movie detection on/off, TMDB key, OMDb key) and Tagging (rating country, embed poster as cover art, Plex editions). There is no Movies tab.
- **Destination: flat.** `<Movie directory>\Title (Year).ext`, with no per-movie folder. A blank movie directory means the TV directory.
- **Re-tagging overwrites.** Existing tags and cover art are replaced.

## Classification

A file is a movie when all of these hold:

0. Movie detection is switched on (Preferences > Data Sources). When it is off, every file is parsed as TV.
1. The extension is `.mkv` or `.mp4`, or it is a subtitle sidecar (`.srt`, `.ass`, `.ssa`, `.vtt`) that pairs with a movie.
2. The name has no strong episode marker. Strong markers are:
   - `S01E02` and `s01.e02`
   - `1x03`
   - `Season 1 Episode 2`
   - `_Series_1_-_02`
   - `S0102`
   - daily dates (`2024.03.15`)
3. Either of these is true:
   - It has a release year (19xx/20xx, with some title text before it) and no bare 2-4 digit number after that year. `Solar Drift 2019 1080p` is a movie; `Westmark Academy 2019 103` stays TV.
   - None of the TV filename patterns match at all (`Solar Drift.mkv`).

A name that only matches a loose TV pattern and has no year (`westmark.407.720p.mkv`) stays TV, so existing behaviour is unchanged.

Title extraction:
- The title is the text before the last qualifying year.
- Dot- and underscore-separated names become spaced. Names that already contain spaces keep their dots (`Mr. Ember`).
- Without a year, the title is cut at the first unambiguous release token (resolution, `bluray`, `web-dl`, `x264`, and so on). Ambiguous words such as "web" or "extended" are not used, because they occur in real titles.

Code: `controller/MovieFilenameParser`, and `FilenameParser.classifyAsMovie`. The row menu (Treat as Movie / Treat as TV Episode) forces a kind and re-parses.

## Lookup (TMDB)

1. `GET /3/search/movie?query=<title>&year=<year>`. If that returns nothing, retry without the year.
2. Rank the candidates by normalized title similarity, then year distance (±1 tolerated), then popularity. A clear winner is auto-selected. Otherwise the row shows "Select Movie..." and the chooser dialog lists title, year and an overview snippet.
3. `GET /3/movie/<id>?append_to_response=credits,release_dates,external_ids` for full details.
4. Poster from `https://image.tmdb.org/t/p/w780<poster_path>`. Right-click **Choose Poster...** on a matched row opens a chooser of the movie's TMDB posters (current first, then English, textless, other languages); the pick is used as cover art when the row is tagged.

The certification comes from the `release_dates` entry for the configured rating country (default US): the first non-empty certification, preferring a theatrical release (type 3) over other release types. OMDb is a fallback only for US.

## Rename

- The movie mask defaults to `%T (%Y)`. Tokens: `%T` title, `%Y` year, `%D` director (first one listed), `%r` resolution. A missing value also removes a dangling or doubled ` - ` separator, not just empty brackets.
- Editions: an existing `{edition-X}` tag is always kept on rename. With **Support Plex editions** on, edition keywords after the year (such as Extended or Remastered) become a tag. See Completed #78.
- The existing filename sanitizing applies (illegal characters, Windows reserved names).

## Tags written

**MKV, global tags with target type 50:**

| Tag | Source |
|-----|--------|
| TITLE | `Title (Year)` |
| ACTOR, ARTIST | top-billed cast, comma-separated |
| DIRECTOR | directors |
| PRODUCER | producers |
| PRODUCTION_STUDIO | first production company |
| GENRE | genres, comma-separated |
| DATE_RELEASED, DATE_RELEASE, DATE_RECORDED | release date (YYYY-MM-DD) |
| CONTENT_TYPE | `Movie` |
| DESCRIPTION, SUMMARY | tagline |
| SYNOPSIS | overview |
| LAW_RATING, RATING | certification |
| IMDB | IMDb id |

MKV also gets:
- the segment title `Title (Year)`
- a `cover.jpg` attachment. Any existing cover attachment (`cover.*`, `small_cover.*`, `cover_land.*`, `small_cover_land.*`, found with `mkvmerge -J`) is deleted first. If the poster download fails, the existing cover is kept.

**MP4 (AtomicParsley):**
- title, artist (cast), genre, date, description (tagline), long description (overview)
- IMDb id as the freeform atom `----:com.apple.iTunes:IMDB`
- `stik` = Movie
- iTunes content rating (`mpaa|<cert>|<code>|`)
- cover artwork, which replaces existing artwork

The ffmpeg fallback writes the text tags only, with no cover.

## Still out of scope

Tracked in `docs/TODO.md` (Movies follow-ups):

- Per-movie folders
- Poster thumbnails in the movie chooser (the poster chooser exists and shows thumbnails of posters of the chosen movie)
- Collections
- Other providers
- Persisting chosen movies across sessions

Built since the first version and no longer out of scope: a configurable rating country, poster choice, Plex editions, the `%D` token.
