package org.tvrenamer.view;

import java.nio.file.InvalidPathException;
import java.nio.file.Paths;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.tvrenamer.controller.net.KeyCheck;
import org.tvrenamer.controller.omdb.OmdbClient;
import org.tvrenamer.controller.tmdb.TmdbClient;
import org.tvrenamer.controller.util.FileUtilities;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.MovieReplacementFormatter;
import org.tvrenamer.model.UserPreferences;
import org.tvrenamer.model.util.Constants;

/**
 * The movie parts of the Preferences dialog. The dialog groups settings by
 * task (Rename &amp; Move, Data Sources, Tagging), and each of those tabs has
 * a Movies section below its TV one; this class builds those sections into
 * the page the dialog hands it, under a header the dialog has already added.
 *
 * <p>Kept separate from {@link PreferencesDialog} so movie settings do not
 * grow that class further. The dialog calls {@link #save(UserPreferences)}
 * when the user presses Save.
 */
final class MoviePreferenceSections {

    static final String MOVIE_FOLDER_TEXT = "Movie Directory";
    static final String TMDB_KEY_TEXT = "TMDB key:";
    static final String OMDB_KEY_TEXT = "OMDb key:";
    static final String RATING_COUNTRY_TEXT = "Rating country:";
    static final String RESULT_TEXT = "Result";

    // Fictional sample for the format preview, run through the real formatter
    // so the preview matches what a rename produces.
    private static final Movie PREVIEW_MOVIE = new Movie(0, "", "Solar Drift", 2019,
        "", "", "", List.of(), List.of(), List.of("Ada Marsh"), List.of(), "", "", "");
    private static final String PREVIEW_RESOLUTION = "1080p";
    // What the sample file is called before renaming, shown when renaming is off.
    private static final String PREVIEW_ORIGINAL_NAME = "Solar.Drift.2019.1080p.mkv";

    private static final String[][] TOKENS = {
        { MovieReplacementFormatter.TITLE_TOKEN, "Title" },
        { MovieReplacementFormatter.YEAR_TOKEN, "Year" },
        { MovieReplacementFormatter.DIRECTOR_TOKEN, "Director" },
        { MovieReplacementFormatter.RESOLUTION_TOKEN, "Resolution" },
    };

    private final Shell shell;
    private final ThemePalette palette;
    private final UserPreferences prefs;

    // Rename & Move
    private Text maskText;
    private Label previewLabel;
    private Button plexEditionsCheckbox;
    private Text movieDirText;
    private Button movieDirButton;
    private Supplier<String> tvDir = () -> "";
    private boolean renameOn = true;
    private boolean moveOn = true;
    // Data sources
    private Button detectCheckbox;
    private Text tmdbKeyText;
    private Text omdbKeyText;
    private Label validateStatus;
    // Tagging
    private Button coverArtCheckbox;
    private Text countryText;

    MoviePreferenceSections(Shell shell, ThemePalette palette, UserPreferences prefs) {
        this.shell = shell;
        this.palette = palette;
        this.prefs = prefs;
    }

    // ---- sections ----

    /**
     * Token pills, format field, movie folder, the full-path result line and
     * the Plex editions option.
     *
     * @param tvDirectory the TV directory as currently typed, used for the
     *                    result line when the movie folder is blank
     */
    void createOutput(Composite page, int labelWidth, int wrapWidth,
                      Supplier<String> tvDirectory) {
        this.tvDir = tvDirectory;
        Composite pills = TokenPills.createContainer(page, wrapWidth);

        Composite formatRow = grid(page, 2, 0);
        label(formatRow, Constants.RENAME_FORMAT_TEXT, labelWidth)
            .setToolTipText("Default: " + Constants.DEFAULT_MOVIE_REPLACEMENT_MASK);
        maskText = new Text(formatRow, SWT.BORDER);
        maskText.setText(prefs.getMovieReplacementMask());
        maskText.setMessage(Constants.DEFAULT_MOVIE_REPLACEMENT_MASK);
        maskText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        TokenPills.makeDropTarget(maskText);
        for (String[] t : TOKENS) {
            TokenPills.add(pills, t[0] + " : " + t[1], t[0], maskText);
        }

        Composite dirRow = grid(page, 3, 0);
        label(dirRow, MOVIE_FOLDER_TEXT, labelWidth)
            .setToolTipText("Movies are moved flat into this folder, with no subfolders.");
        movieDirText = new Text(dirRow, SWT.BORDER);
        movieDirText.setText(prefs.getMovieDestinationDirectoryName());
        movieDirText.setMessage("Same as TV directory");
        movieDirText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        movieDirButton = new Button(dirRow, SWT.PUSH);
        movieDirButton.setText(Constants.DEST_DIR_BUTTON_TEXT);
        movieDirButton.addListener(SWT.Selection, e -> {
            DirectoryDialog dd = new DirectoryDialog(shell);
            dd.setFilterPath(movieDirText.getText());
            dd.setText("Choose the movies folder");
            String dir = dd.open();
            if (dir != null) {
                movieDirText.setText(dir);
            }
        });

        Composite previewRow = grid(page, 2, 0);
        label(previewRow, RESULT_TEXT, labelWidth);
        previewLabel = new Label(previewRow, SWT.NONE);
        previewLabel.setLayoutData(resultLayoutData());
        maskText.addModifyListener(e -> refreshPreview());
        movieDirText.addModifyListener(e -> refreshPreview());
        refreshPreview();

        plexEditionsCheckbox = new Button(page, SWT.CHECK);
        plexEditionsCheckbox.setText(
            "Support Plex editions: add {edition-Director's Cut} etc. from the file name");
        plexEditionsCheckbox.setToolTipText(
            "Recognises common edition keywords (cuts, extended or unrated versions, special\n"
            + "editions, large-format releases, colorized and remastered) after the year in the original name.\n"
            + "Existing {edition-...} tags are always kept (and misspelled ones repaired).");
        plexEditionsCheckbox.setSelection(prefs.isMoviePlexEditions());
        ThemeManager.applyPalette(page, palette);
    }

    /** Movie detection and the TMDB / OMDb keys. */
    void createDataSources(Composite page, int labelWidth) {
        Composite detectRow = grid(page, 1, 6);
        detectCheckbox = new Button(detectRow, SWT.CHECK);
        detectCheckbox.setText(
            "Treat .mkv/.mp4 files with no episode number (e.g. S01E02) as movies");
        detectCheckbox.setSelection(prefs.isMovieDetection());

        Composite keys = grid(page, 3, 0);
        tmdbKeyText = keyRow(keys, TMDB_KEY_TEXT, labelWidth,
            "TMDB v3 API key or v4 read access token (free from your TMDB account settings).",
            prefs.getTmdbApiKey(), this::validateTmdb);
        omdbKeyText = keyRow(keys, OMDB_KEY_TEXT, labelWidth,
            "Optional. Used for the age rating when TMDB has none.",
            prefs.getOmdbApiKey(), this::validateOmdb);
        validateStatus = new Label(page, SWT.NONE);
        validateStatus.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        ThemeManager.applyPalette(page, palette);
    }

    /** Poster cover art and the age-rating country. */
    void createTagging(Composite page, int labelWidth) {
        Composite checks = grid(page, 1, 6);
        coverArtCheckbox = new Button(checks, SWT.CHECK);
        coverArtCheckbox.setText("Embed poster as cover art (overwrites previous)");
        coverArtCheckbox.setSelection(prefs.isMovieCoverArt());

        Composite countryRow = grid(page, 2, 0);
        label(countryRow, RATING_COUNTRY_TEXT, labelWidth);
        countryText = new Text(countryRow, SWT.BORDER);
        countryText.setText(prefs.getMovieCertificationCountry());
        countryText.setTextLimit(2);
        countryText.setToolTipText("Two-letter country code for the age rating, e.g. US or GB");
        GridData cd = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        cd.widthHint = 40;
        countryText.setLayoutData(cd);
        ThemeManager.applyPalette(page, palette);
    }

    // ---- enablement (driven by the dialog's master checkboxes) ----

    void setRenameEnabled(boolean on) {
        renameOn = on;
        maskText.setEnabled(on);
        plexEditionsCheckbox.setEnabled(on);
        refreshPreview();
    }

    void setMoveEnabled(boolean on) {
        moveOn = on;
        movieDirText.setEnabled(on);
        movieDirButton.setEnabled(on);
        refreshPreview();
    }

    void setTaggingEnabled(boolean on) {
        coverArtCheckbox.setEnabled(on);
        countryText.setEnabled(on);
    }

    /**
     * Check the movie folder as typed, before anything is saved. Surrounding
     * quotes are removed from the field first. A blank folder (same as TV)
     * is always fine, as is anything while moving is off.
     *
     * @param moveSelected whether moving will be on after Save
     * @return null if the folder can be used, otherwise the folder text that
     *         cannot (for the error message); the field is focused
     */
    String validateMovieFolder(boolean moveSelected) {
        String dir = UserPreferences.cleanFolderText(movieDirText.getText());
        if (!dir.equals(movieDirText.getText())) {
            movieDirText.setText(dir);
        }
        if (!moveSelected || dir.isEmpty()) {
            return null;
        }
        boolean ok;
        try {
            ok = FileUtilities.checkForCreatableDirectory(Paths.get(dir));
        } catch (InvalidPathException e) {
            ok = false;
        }
        if (ok) {
            return null;
        }
        movieDirText.setFocus();
        movieDirText.selectAll();
        return dir;
    }

    void save(UserPreferences p) {
        p.setMovieDetection(detectCheckbox.getSelection());
        p.setTmdbApiKey(tmdbKeyText.getText());
        p.setOmdbApiKey(omdbKeyText.getText());
        p.setMovieDestinationDirectory(movieDirText.getText());
        p.setMovieReplacementMask(maskText.getText());
        p.setMoviePlexEditions(plexEditionsCheckbox.getSelection());
        p.setMovieCoverArt(coverArtCheckbox.getSelection());
        p.setMovieCertificationCountry(countryText.getText());
    }

    // ---- preview ----

    /**
     * Recompute the result line: where the sample movie would end up with the
     * settings as currently typed. Also called by the dialog when the TV
     * directory changes, since a blank movie folder falls back to it.
     */
    void refreshPreview() {
        if (previewLabel == null || previewLabel.isDisposed()) {
            return;
        }
        String name = PREVIEW_ORIGINAL_NAME;
        if (renameOn) {
            String mask = maskText.getText();
            if (mask.isBlank()) {
                mask = Constants.DEFAULT_MOVIE_REPLACEMENT_MASK;
            }
            name = MovieReplacementFormatter.format(mask, PREVIEW_MOVIE, PREVIEW_RESOLUTION)
                + ".mkv";
        }
        String path = OutputPreview.moviePath(name, moveOn,
            UserPreferences.cleanFolderText(movieDirText.getText()), tvDir.get());
        previewLabel.setText(path);
        previewLabel.setToolTipText(path);
        previewLabel.getParent().layout(true);
    }

    /**
     * Layout data for a result line. The tiny width hint keeps a long path from
     * widening the dialog: the label still fills the row, and anything past the
     * edge is clipped (the tooltip has the whole path).
     */
    static GridData resultLayoutData() {
        GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        gd.widthHint = 10;
        return gd;
    }

    // ---- validation ----

    private void validateTmdb() {
        validate(tmdbKeyText, "TMDB", key -> new TmdbClient(key).checkCredential());
    }

    private void validateOmdb() {
        validate(omdbKeyText, "OMDb", key -> new OmdbClient(key).checkKey());
    }

    private void validate(Text field, String name, Function<String, KeyCheck> check) {
        final String key = field.getText().trim();
        field.setBackground(palette == null ? null : palette.getControlBackground());
        if (key.isEmpty()) {
            setStatus("Enter a " + name + " key first.");
            return;
        }
        setStatus("Validating " + name + " key...");
        Thread th = new Thread(() -> {
            final KeyCheck result = check.apply(key);
            final boolean ok = result == KeyCheck.VALID;
            Display display = shell.isDisposed() ? null : shell.getDisplay();
            if (display == null || display.isDisposed()) {
                return;
            }
            display.asyncExec(() -> {
                if (field.isDisposed()) {
                    return;
                }
                // A timeout or server error says nothing about the key.
                setStatus(switch (result) {
                    case VALID -> "✓ " + name + " key is valid.";
                    case REJECTED -> "✗ " + name + " rejected the key.";
                    case UNREACHABLE -> "? Could not reach " + name + "; try again later.";
                });
                if (palette != null && result != KeyCheck.UNREACHABLE) {
                    field.setBackground(ok
                        ? palette.getValidationSuccessBackground()
                        : palette.getValidationErrorBackground());
                }
            });
        }, "tvrenamer-movie-key-validate");
        th.setDaemon(true);
        th.start();
    }

    private void setStatus(String text) {
        if (!validateStatus.isDisposed()) {
            validateStatus.setText(text);
            validateStatus.getParent().layout(true);
        }
    }

    // ---- layout helpers ----

    private Text keyRow(Composite parent, String label, int labelWidth, String tooltip,
                        String value, Runnable onValidate) {
        label(parent, label, labelWidth).setToolTipText(tooltip);
        Text t = new Text(parent, SWT.BORDER);
        t.setText(value);
        t.setToolTipText(tooltip);
        t.setTextLimit(400);
        GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        gd.widthHint = 300;
        t.setLayoutData(gd);
        Button b = new Button(parent, SWT.PUSH);
        b.setText("Validate");
        b.addListener(SWT.Selection, e -> onValidate.run());
        t.addListener(SWT.Modify, e -> t.setBackground(
            palette == null ? null : palette.getControlBackground()));
        return t;
    }

    private static Label label(Composite parent, String text, int width) {
        Label l = new Label(parent, SWT.NONE);
        l.setText(text);
        GridData gd = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        gd.widthHint = width;
        l.setLayoutData(gd);
        return l;
    }

    /**
     * A full-width row grid with no outer margins, so its controls line up
     * with the dialog's TV rows. {@code indent} adds space above it (used for
     * the first row under a section header).
     */
    private static Composite grid(Composite parent, int columns, int indent) {
        Composite c = new Composite(parent, SWT.NONE);
        GridLayout gl = new GridLayout(columns, false);
        gl.marginWidth = 0;
        gl.marginHeight = 0;
        c.setLayout(gl);
        GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        gd.verticalIndent = indent;
        c.setLayoutData(gd);
        return c;
    }
}
