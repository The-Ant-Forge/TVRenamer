# TVRenamer
[![Windows Build](https://github.com/The-Ant-Forge/TVRenamer/actions/workflows/windows-build.yml/badge.svg?branch=master)](https://github.com/The-Ant-Forge/TVRenamer/actions/workflows/windows-build.yml?query=branch%3Amaster)
![Windows x64](https://img.shields.io/badge/Windows-x64-blue)
![Java](https://img.shields.io/badge/Java-21%2B-blue)

## About
TVRenamer is a Java GUI utility for Windows that renames, moves and tags TV episodes and movies using online listings.
It will take an ugly filename like **Solar.Drift.[3x08].DD51.720p.WEB-DL.AVC.mkv** and rename it to **Solar Drift [3x08] Into the Rings.mkv** (or any other format you choose).

![TVRenamer main window: a mixed batch of episodes, a subtitle and a movie, each with its proposed new path](docs/images/screenshot.png)

*The shows, movie and files pictured are fictional.*

## Fork / provenance
This repository was originally forked from the abandoned yet incredibly useful https://github.com/tvrenamer/tvrenamer

It was then intentionally disconnected from the upstream fork relationship while experimenting with coding agents, to avoid any risk of accidentally pushing changes to the wrong repository and making a mess. This fork has been modernised and updated with current libs and many new features (see below).

## Features
### Core
 * Rename many different shows at once using information from an online TV database ([TVMaze](https://www.tvmaze.com/) by default, or [TheTVDB](https://thetvdb.com/) v4)
 * Customise the format and content of the resulting filename
 * Native look & feel for your operating system (SWT)
 * Drag & Drop or standard 'add file' interface
 * Optionally move renamed files, e.g. a NAS or external HDD

### New / improved in this fork
 * **DVD/BluRay ordering** options in addition to Aired Order
 * **Overrides** to map "show name → show name" when matching is incorrect
 * **Batch show disambiguation**: when the TV data provider returns multiple candidates for a show, TVRenamer prompts you to select the correct one (shows name/year/id/aliases). Right-click any row and pick **Choose Show...** to change a match yourself.
 * **Remembered show selections**: your disambiguation choice is persisted and reused for future lookups of the same show query.
 * **Multi-Episode Files**: Handles multi-episode files (S02E01-02, S02E01-E02, S02E01E02)
 * **SMB/network renaming**: supported for SMB renaming on network shares like NASs (report edge cases)
 * **File filters**: only add the file types you list, and ignore files whose name contains a keyword (such as `sample`)
 * **Theme support**: Light, Dark, and Auto (OS-detected). Requires restart.
 * **Metadata tagging**: Embed TV metadata (show, season, episode, title, air date) directly into video files:
   - **MP4/M4V/MOV**: Requires [AtomicParsley](https://github.com/wez/atomicparsley) (preferred, edits in place) or ffmpeg (fallback, rewrites the file keeping every track); writes iTunes-style atoms (works with Plex, Kodi, Jellyfin, iTunes, VLC)
   - **MKV/WebM**: Requires [MKVToolNix](https://mkvtoolnix.download/) installed (uses mkvpropedit)
   - Tagging runs **on the source disk before the move** — fast local I/O, no network round-trip during tag.
 * **Subtitle merging**: Auto-mux sibling subtitle files (`.srt`, `.ass`, `.ssa`, `.vtt`) into the renamed media as soft tracks:
   - **MP4/M4V**: Requires [MP4Box](https://gpac.io) (from GPAC) — `.srt` and `.vtt` only
   - **MKV**: Requires [mkvmerge](https://mkvtoolnix.download/) (from MKVToolNix) — all four subtitle formats
   - Merges **on the source disk before the move** so MP4Box/mkvmerge run locally; only the merged result traverses the network.
   - **Idempotent** — re-running rename never adds duplicate language tracks (containers are inspected first).
   - Pairs subtitles to media by canonical destination name, so a `.srt` with a scrambled source filename still pairs with the right episode after rename.
   - Optional **delete-after-merge** removes the original `.srt` once embedded.
   - Live per-row percentage during the merge; bottom progress bar advances continuously across rename → tag → move → merge.
 * **Movies**: `.mkv`/`.mp4` files with no episode marker are treated as movies (right-click to override), matched on [TMDB](https://www.themoviedb.org/) (free API key, Preferences → Data Sources), renamed to `Title (Year)` in a movie folder, and tagged with cast, director, genre, rating, synopsis and the poster as cover art. You can pick a different poster, and Plex `{edition-...}` tags are kept and can be added from the file name. An optional OMDb key fills in missing US ratings.
 * **Always overwrite**: Option to overwrite existing destination files instead of keeping both (by default the new file is numbered, such as `(2)`, and moved to a `versions` folder)
 * **Duplicate cleanup**: After moving, optionally delete other video files representing the same episode (same base name or season/episode). Nothing is removed until you tick it and confirm; files go to the Recycle Bin where possible.
 * **Fuzzy episode matching**: Detects files like "S01E02" vs "1x02" as the same episode for conflict detection and duplicate cleanup
 * **Parse failure diagnostics**: When files can't be parsed, shows specific reasons (no show name, no season/episode pattern, etc.) with a summary dialog after batch processing

### Data providers
TVRenamer looks up shows and episodes via a selectable provider (Preferences → Data Sources → **TV data provider**):
 * **TVMaze** - the default. Keyless, no setup required.
 * **TheTVDB (v4)** - an alternative provider. Requires a personal API key (free, from [thetvdb.com](https://thetvdb.com/)) pasted into Preferences, with a **Validate** button to confirm it works before saving.
 * **Title language** (v4 only): a selectable language for the output show name and episode titles (`%S`/`%t`), default English. Falls back to the show's original language when a translation isn't available.

If a show you know exists consistently returns "No info", the active provider's search may be temporarily degraded — try switching providers in Preferences rather than assuming the show is missing.

## Usage & Download

> ## Please Note (Windows EXE)
> Your virus software may display a false positive on the Windows executable. This has been reported historically upstream:
> [#238](https://github.com/tvrenamer/tvrenamer/issues/238)
>
> This software is open source and contains no viruses. You can inspect the source and build it yourself if you're interested.
> If you get a warning from your virus software, please report it to the vendor as a false positive.

### Downloads
This fork builds Windows artifacts via GitHub Actions. You can use:
- **[GitHub Releases](https://github.com/The-Ant-Forge/TVRenamer/releases)** (recommended: the EXE and JAR for each tagged version), or
- **GitHub Actions artifacts** from the latest successful run on `master`:
  - `TVRenamer-Windows-Exe` (Windows x64)
  - `TVRenamer-JAR` (fat jar)

### Running on Windows
**Windows x64 only:** this fork builds against SWT `win32.win32.x86_64` and requires a 64-bit Java 21+ runtime.

1. Download the Windows artifact (EXE) or the JAR.
2. Ensure **64-bit Java 21+** is installed (see “Common Problems → Java version issues” below).
3. Run:
   - `TVRenamer.exe` (Windows executable), or
   - `java -jar <jar-file>.jar` (if you downloaded the jar artifact)

> Note: This fork’s build configuration targets Windows x64 SWT (`win32.win32.x86_64`). macOS/Linux packaging instructions from upstream may not apply here.

## Common Problems
### Connectivity Issues
If you receive errors about being unable to connect to the internet, ensure:
- your network allows outbound HTTPS connections, and
- you are running a recent build of this fork.

### Java version issues
**Java 21 or later** is required. Type `java -version` into your terminal and ensure that the output indicates Java 21+, for example:

    $ java -version
    openjdk version "21.0.x" 202x-xx-xx
    OpenJDK Runtime Environment (...)
    OpenJDK 64-Bit Server VM (...)

### x86/ 64 bit architecture version
Ensure that you are running the same architecture of TVRenamer as Java. `java -version` displays the version on the last line, as above. If you don't have it right, you get an unhelpful error message on startup (when running on the terminal), like below:
    Exception in thread "main" java.lang.UnsatisfiedLinkError: Cannot load 32-bit SWT libraries on 64-bit JVM

## Running in debug mode (logging)
If the application crashes, it helps greatly if you can provide logs and a stacktrace.

This fork supports file logging via a system property:

- Enable debug logging: `-Dtvrenamer.debug=true`
- Log file name: `tvrenamer.log`
- Log location: next to the executable/jar if possible, otherwise `%TEMP%`
- The log is overwritten each run
- Fatal errors will attempt to write an environment summary + stacktrace to the log

### Windows (PowerShell or Command Prompt)
If you are running the JAR:
- `java "-Dtvrenamer.debug=true" -jar <TVRenamer-jar>.jar` (PowerShell needs the quotes)

If you are running the EXE:
- Launch4j-wrapped EXEs may still be launched normally; for JVM flags you may prefer running the JAR build for debugging.

When reporting issues, attach `tvrenamer.log` if it exists.

## Development (this fork)

### Requirements
- Windows environment recommended (CI builds on Windows)
- JDK 21 to build (the Gradle toolchain enforces it; the produced app
  also needs Java 21+ to run)
- Git

### Build from source
From the repository root:

- `./gradlew test`
- `./gradlew build`
- `./gradlew shadowJar`
- `./gradlew createExe`

CI (GitHub Actions) runs a Windows build and uploads artifacts:
- `TVRenamer-Windows-Exe` (`build/launch4j/TVRenamer.exe`)
- `TVRenamer-JAR` (`build/libs/*.jar`)

### Libraries and tooling
Dependency versions are managed via the Gradle version catalog —
**see [`gradle/libs.versions.toml`](gradle/libs.versions.toml) for current
versions** (and `gradle/wrapper/gradle-wrapper.properties` for the Gradle
version). Exact versions are deliberately not duplicated here.

Runtime dependencies:
- SWT (Windows x64) — native UI toolkit
- Gson - JSON parsing (metadata providers, movie tagging)
- JDK built-in XML (javax.xml) and HTTP (java.net.http) APIs

Optional external tools (only used when the matching feature is enabled in Preferences):
- AtomicParsley or ffmpeg — MP4 metadata tagging
- mkvpropedit (from MKVToolNix) — MKV metadata tagging
- MP4Box (from GPAC, gpac.io) — MP4 subtitle merging
- mkvmerge (from MKVToolNix, mkvtoolnix.org) — MKV subtitle merging

Test dependencies:
- JUnit (Jupiter)

Build tooling:
- Gradle (wrapper-pinned) with the Shadow (fat JAR), Launch4j (Windows EXE),
  and SpotBugs plugins

## Contributions
If you'd like to contribute, open a pull request against the `master` branch.

For feature requests and bug reports, please open an issue in this repository (and attach `tvrenamer.log` if you ran with `-Dtvrenamer.debug=true`).
