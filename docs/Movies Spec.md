# Movies Spec

Status: implemented on branch `feature/movies` (not yet merged).

## Goal

Name and tag movie files in TVRenamer, the way an external movie tagger does today, reusing the existing results table, rename/move runner and tagging tools.

## Decisions

- **Mixed batches, auto-classified.** TV episodes and movies can be dropped together. Each file is classified on its own row, and the user can override any row (treat as movie / treat as TV).
- **Provider: TMDB.** Uses the user's own TMDB API key (v3 key or v4 read token), entered in Preferences > Movies. Unofficial keyless proxies are not used. An optional OMDb key supplies the US age rating when TMDB has none (only when the rating country is US).
- **Settings live on their own Movies tab** in Preferences.
- **Destination: flat.** `<Movies folder>\Title (Year).ext`, with no per-movie folder.
- **Re-tagging overwrites.** Existing tags and cover art are replaced.

## Classification

A file is a movie when all of these hold:

1. The extension is `.mkv` or `.mp4`.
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
4. Poster from `https://image.tmdb.org/t/p/w780<poster_path>`.

The certification comes from the US entry in `release_dates`: the first non-empty certification.

## Rename

- The movie mask defaults to `%T (%Y)`. Tokens: `%T` title, `%Y` year, `%r` resolution.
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

## Out of scope for the first version

- Per-movie folders
- Poster thumbnails in the chooser
- Collections
- A configurable certification country
- Other providers
