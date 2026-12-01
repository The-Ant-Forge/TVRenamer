TVRenamer now handles movies as well as TV episodes. It finds each movie on TMDB, renames it to `Title (Year)`, moves it to a movie folder, and tags MKV and MP4 files with full movie metadata and a poster as cover art.

## New features and improvements

### Movie support

Drop movies and TV episodes together in one batch. Each file is classified on its own row: an `.mkv` or `.mp4` with no episode marker (such as `S01E02`, `1x03` or a date like `2024.03.15`) is treated as a movie. For example, `Solar.Drift.2019.1080p.mkv` becomes `Solar Drift (2019).mkv`.

To get started:

1. Get a free API key from TMDB (account settings, then API). Either the v3 API key or the v4 read access token works.
2. Open **Preferences > Movies**, paste the key into **TMDB key** and click **Validate**.
3. Optionally choose a **Movie folder**. Left blank, movies go to the TV destination folder.

The new **Movies** page in Help has the full details.

### Matching

The title and year from the filename are searched on TMDB. When one result clearly matches (same title, year within one), it is used automatically. Otherwise the row shows **Select Movie...**: click it to pick from the results, or search for a different title. A choice also applies to other pending rows with the same title and year.

Right-click a row for:

- **Choose Movie...** to change the match on a row that is already matched.
- **Treat as Movie** / **Treat as TV Episode** to correct a wrong guess. The row is looked up again straight away.

Movie detection can be turned off with the checkbox at the top of the Movies tab.

### Naming

The default format `%T (%Y)` gives `Title (Year).ext`. `%r` adds the resolution from the filename (for example `%T (%Y) %r`). Movies are moved flat into the movie folder, with no subfolders, and empty brackets left by a missing year or resolution are removed. Titles are cleaned of characters Windows does not allow in file names.

### Tagging

With **Tag video files with metadata** on (General tab), movies are tagged with title, cast, director, producer, studio, genre, release date, tagline, synopsis, age rating and IMDb id, plus the poster as cover art.

- **MKV** files are tagged with mkvpropedit (MKVToolNix). The poster is stored as a `cover.jpg` attachment.
- **MP4** files are tagged with AtomicParsley. With only ffmpeg installed, the text tags are written without a cover.
- Re-tagging replaces existing tags and cover art. In MKV files, any existing cover attachment (such as a `cover.png` added by another tool) is removed before the poster is added, so a file never ends up with two covers. Other attachments, such as subtitle fonts, are left alone.
- The IMDb id (for example `tt9000001`) is written to every tagged movie, so other tools and media servers can identify the film exactly.
- **Rating country** (Movies tab, default US) picks which country's age rating is written. An optional OMDb key fills in the US rating when TMDB has none.
- **Embed poster as cover art (overwrites previous)** turns the cover off if you prefer to keep your own.

### Installing the tagging tools

Tagging uses two free tools. TVRenamer does not include them, so install the ones you need:

| Tool | Needed for | winget (Windows) | Manual download |
|---|---|---|---|
| MKVToolNix | MKV files | `winget install MoritzBunkus.MKVToolNix` | [mkvtoolnix.download](https://mkvtoolnix.download/) |
| AtomicParsley | MP4 files (and MP4 cover art) | `winget install wez.atomicparsley` | `AtomicParsleyWindows.zip` from [github.com/wez/atomicparsley/releases](https://github.com/wez/atomicparsley/releases) |

Run the winget commands in a Command Prompt or PowerShell window. With winget, or with the default install folders below, no PATH change is needed:

- MKVToolNix installer: keep the default folder, `C:\Program Files\MKVToolNix`.
- AtomicParsley download: extract `AtomicParsley.exe` into `C:\Program Files\AtomicParsley\`.

If you put a tool anywhere else, add its folder to your PATH:

1. Press the Windows key, type **environment variables** and choose **Edit environment variables for your account**.
2. Select **Path**, click **Edit...**, then **New**, and paste the folder that contains the tool.
3. Click **OK** on both windows.

TVRenamer checks for tools when it starts, so close and reopen it after installing. To confirm a tool is found, open a new Command Prompt and run `mkvpropedit --version` or `AtomicParsley --version`. The Movies and Metadata Tagging help pages have the same steps.

### Choose Poster

Right-click a matched movie row and pick **Choose Poster...** to choose from all of TMDB's posters for that film. The current poster is shown first, then English posters, then posters without text, then other languages. Click one and press **Use Poster** (or double-click it); it is used when the row is tagged.

### Rows show when a file was not fully tagged

Tagging used to fail quietly, so a file could be renamed and moved without its tags and look like a full success. Now a row whose file was moved but not fully tagged keeps a note in front of the new name, for example:

- *Not tagged: tagging is off (Preferences > General)* (movie rows only)
- *Not tagged: mkvpropedit (MKVToolNix) not found*
- *Tagged without cover art (poster unavailable)*
- *Tagging failed (run with debug logging for details)*

Rows with a note are not cleared automatically, so you can see them after the batch finishes. This applies to TV episodes too.

### Other changes

- The **Tag video files with episode metadata** checkbox is now **Tag video files with metadata**, since it also covers movies.

## Bug fixes

### Subtitle merge help link works in the packaged app

The help page for subtitle merging was not included when the app unpacked its help files, so its link from the help index led nowhere. It is now included.
