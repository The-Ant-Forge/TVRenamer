package org.tvrenamer.view;

import java.util.function.Predicate;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Text;
import org.tvrenamer.controller.omdb.OmdbClient;
import org.tvrenamer.controller.tmdb.TmdbClient;
import org.tvrenamer.model.UserPreferences;

/**
 * The "Movies" tab of the Preferences dialog: movie detection, TMDB/OMDb
 * keys, movie destination folder, rename format and tagging options.
 *
 * <p>Kept separate from {@link PreferencesDialog} so movie settings do not
 * grow that class further. The dialog creates it, then calls
 * {@link #save(UserPreferences)} when the user presses Save.
 */
final class MoviesPreferencesTab {

    private static final String TAB_LABEL = "Movies";
    private static final int LABEL_WIDTH = 120;

    private final Shell shell;
    private final ThemePalette palette;
    private Font headerFont;

    private Button detectCheckbox;
    private Text tmdbKeyText;
    private Text omdbKeyText;
    private Label validateStatus;
    private Text movieDirText;
    private Text maskText;
    private Button plexEditionsCheckbox;
    private Button coverArtCheckbox;
    private Text countryText;

    MoviesPreferencesTab(Shell shell, ThemePalette palette) {
        this.shell = shell;
        this.palette = palette;
    }

    void create(TabFolder tabFolder, UserPreferences prefs) {
        TabItem item = new TabItem(tabFolder, SWT.NULL);
        item.setText(TAB_LABEL);

        Composite root = new Composite(tabFolder, SWT.NONE);
        root.setLayout(new GridLayout(1, false));
        root.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, true));
        root.addDisposeListener(e -> {
            if (headerFont != null && !headerFont.isDisposed()) {
                headerFont.dispose();
            }
        });

        // --- Detection ---
        header(root, "Movie Files");
        detectCheckbox = new Button(root, SWT.CHECK);
        detectCheckbox.setText(
            "Treat .mkv/.mp4 files with no episode number (e.g. S01E02) as movies");
        detectCheckbox.setSelection(prefs.isMovieDetection());

        // --- Data sources ---
        header(root, "Data Sources");
        Composite keys = grid(root, 3);
        tmdbKeyText = keyRow(keys, "TMDB key:",
            "TMDB v3 API key or v4 read access token (free from your TMDB account settings).",
            prefs.getTmdbApiKey(), this::validateTmdb);
        omdbKeyText = keyRow(keys, "OMDb key:",
            "Optional. Used for the age rating when TMDB has none.",
            prefs.getOmdbApiKey(), this::validateOmdb);
        validateStatus = new Label(root, SWT.NONE);
        validateStatus.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // --- Naming and destination ---
        header(root, "Naming and Destination");
        Composite naming = grid(root, 3);
        label(naming, "Movie folder:");
        movieDirText = new Text(naming, SWT.BORDER);
        movieDirText.setText(prefs.getMovieDestinationDirectoryName());
        movieDirText.setMessage("Same as TV destination");
        movieDirText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Button browse = new Button(naming, SWT.PUSH);
        browse.setText("Browse...");
        browse.addListener(SWT.Selection, e -> {
            DirectoryDialog dd = new DirectoryDialog(shell);
            dd.setFilterPath(movieDirText.getText());
            dd.setText("Choose the movies folder");
            String dir = dd.open();
            if (dir != null) {
                movieDirText.setText(dir);
            }
        });

        label(naming, "File name format:");
        maskText = new Text(naming, SWT.BORDER);
        maskText.setText(prefs.getMovieReplacementMask());
        maskText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        label(naming, "");
        Label tokens = new Label(naming, SWT.NONE);
        tokens.setText("%T title    %Y year    %r resolution");
        tokens.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        plexEditionsCheckbox = new Button(root, SWT.CHECK);
        plexEditionsCheckbox.setText(
            "Support Plex editions: add {edition-Director's Cut} etc. from the file name");
        plexEditionsCheckbox.setToolTipText(
            "Recognises Criterion, Director's Cut, Unrated, Ultimate, Uncut, Extended, IMAX,\n"
            + "Special Edition, Colorized and Remastered after the year in the original name.\n"
            + "Existing {edition-...} tags are always kept (and misspelled ones repaired).");
        plexEditionsCheckbox.setSelection(prefs.isMoviePlexEditions());

        // --- Tagging ---
        header(root, "Tagging");
        Label taggingNote = new Label(root, SWT.WRAP);
        taggingNote.setText(
            "Movies are tagged when \"Tag video files with metadata\" is on (General tab).");
        Composite tagging = grid(root, 2);
        coverArtCheckbox = new Button(tagging, SWT.CHECK);
        coverArtCheckbox.setText("Embed poster as cover art (overwrites previous)");
        coverArtCheckbox.setSelection(prefs.isMovieCoverArt());
        coverArtCheckbox.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false, 2, 1));
        label(tagging, "Rating country:");
        countryText = new Text(tagging, SWT.BORDER);
        countryText.setText(prefs.getMovieCertificationCountry());
        countryText.setTextLimit(2);
        countryText.setToolTipText("Two-letter country code for the age rating, e.g. US or GB");
        GridData cd = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        cd.widthHint = 40;
        countryText.setLayoutData(cd);

        ThemeManager.applyPalette(root, palette);
        item.setControl(root);
    }

    void save(UserPreferences prefs) {
        prefs.setMovieDetection(detectCheckbox.getSelection());
        prefs.setTmdbApiKey(tmdbKeyText.getText());
        prefs.setOmdbApiKey(omdbKeyText.getText());
        prefs.setMovieDestinationDirectory(movieDirText.getText());
        prefs.setMovieReplacementMask(maskText.getText());
        prefs.setMoviePlexEditions(plexEditionsCheckbox.getSelection());
        prefs.setMovieCoverArt(coverArtCheckbox.getSelection());
        prefs.setMovieCertificationCountry(countryText.getText());
    }

    // ---- validation ----

    private void validateTmdb() {
        validate(tmdbKeyText, "TMDB", key -> new TmdbClient(key).validateCredential());
    }

    private void validateOmdb() {
        validate(omdbKeyText, "OMDb", key -> new OmdbClient(key).validateKey());
    }

    private void validate(Text field, String name, Predicate<String> check) {
        final String key = field.getText().trim();
        field.setBackground(palette == null ? null : palette.getControlBackground());
        if (key.isEmpty()) {
            setStatus("Enter a " + name + " key first.");
            return;
        }
        setStatus("Validating " + name + " key...");
        Thread th = new Thread(() -> {
            final boolean ok = check.test(key);
            Display display = shell.isDisposed() ? null : shell.getDisplay();
            if (display == null || display.isDisposed()) {
                return;
            }
            display.asyncExec(() -> {
                if (field.isDisposed()) {
                    return;
                }
                setStatus(ok ? "✓ " + name + " key is valid."
                             : "✗ " + name + " rejected the key.");
                if (palette != null) {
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

    private Text keyRow(Composite parent, String label, String tooltip,
                        String value, Runnable onValidate) {
        Label l = label(parent, label);
        l.setToolTipText(tooltip);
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

    private static Label label(Composite parent, String text) {
        Label l = new Label(parent, SWT.NONE);
        l.setText(text);
        GridData gd = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        gd.widthHint = LABEL_WIDTH;
        l.setLayoutData(gd);
        return l;
    }

    private static Composite grid(Composite parent, int columns) {
        Composite c = new Composite(parent, SWT.NONE);
        GridLayout gl = new GridLayout(columns, false);
        gl.marginWidth = 0;
        c.setLayout(gl);
        c.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        return c;
    }

    private void header(Composite parent, String text) {
        Label h = new Label(parent, SWT.NONE);
        h.setText(text);
        if (headerFont == null) {
            FontData[] fd = parent.getFont().getFontData();
            for (FontData d : fd) {
                d.setStyle(d.getStyle() | SWT.BOLD);
                d.setHeight(d.getHeight() + 1);
            }
            headerFont = new Font(parent.getDisplay(), fd);
        }
        h.setFont(headerFont);
        GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        gd.verticalIndent = 12;
        h.setLayoutData(gd);
    }
}
