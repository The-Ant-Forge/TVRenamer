package org.tvrenamer.view;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.tvrenamer.controller.MovieLookup;
import org.tvrenamer.controller.tmdb.TmdbImageFetcher;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.PosterOption;

/**
 * Modal grid of a movie's posters. The current poster is listed first and
 * pre-selected; English, then textless, then other languages follow.
 * Returns the chosen poster path, or null if cancelled.
 *
 * <p>Thumbnails load in the background; every SWT Image created here is
 * disposed when the dialog closes.
 */
final class PosterChooserDialog {

    private static final Logger logger = Logger.getLogger(PosterChooserDialog.class.getName());

    private static final int COLUMNS = 5;
    private static final int THUMB_W = 185;
    private static final int THUMB_H = 278;
    private static final int MAX_POSTERS = 60;
    private static final int LOADER_THREADS = 4;

    private final Shell parent;
    private final ThemePalette palette;
    private final Movie movie;
    private final List<Image> images = new ArrayList<>();
    private final List<Composite> cells = new ArrayList<>();

    private Shell shell;
    private Composite grid;
    private ScrolledComposite scroller;
    private Label status;
    private Button chooseButton;
    private String selectedPath;
    private String result;
    private ExecutorService loader;

    PosterChooserDialog(Shell parent, ThemePalette palette, Movie movie) {
        this.parent = parent;
        this.palette = palette;
        this.movie = movie;
    }

    /** Open modally; blocks until closed. */
    String open() {
        shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("Choose Poster - " + movie.displayName());
        shell.setLayout(new GridLayout(1, false));

        status = new Label(shell, SWT.NONE);
        status.setText("Loading posters...");
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        scroller = new ScrolledComposite(shell, SWT.V_SCROLL | SWT.BORDER);
        GridData sd = new GridData(SWT.FILL, SWT.FILL, true, true);
        sd.widthHint = COLUMNS * (THUMB_W + 16) + 24;
        sd.heightHint = 2 * (THUMB_H + 40);
        scroller.setLayoutData(sd);
        scroller.setExpandHorizontal(true);
        scroller.setExpandVertical(true);
        grid = new Composite(scroller, SWT.NONE);
        grid.setLayout(new GridLayout(COLUMNS, true));
        scroller.setContent(grid);

        Composite buttons = new Composite(shell, SWT.NONE);
        buttons.setLayout(new GridLayout(2, true));
        buttons.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));
        chooseButton = new Button(buttons, SWT.PUSH);
        chooseButton.setText("Use Poster");
        chooseButton.setEnabled(false);
        Button cancel = new Button(buttons, SWT.PUSH);
        cancel.setText("Cancel");
        chooseButton.addListener(SWT.Selection, e -> choose());
        cancel.addListener(SWT.Selection, e -> shell.close());

        shell.addDisposeListener(e -> {
            if (loader != null) {
                loader.shutdownNow();
            }
            for (Image img : images) {
                if (!img.isDisposed()) {
                    img.dispose();
                }
            }
            images.clear();
        });

        if (palette != null) {
            ThemeManager.applyPalette(shell, palette);
        }
        shell.pack();
        shell.setLocation(
            parent.getBounds().x + (parent.getBounds().width - shell.getSize().x) / 2,
            parent.getBounds().y + (parent.getBounds().height - shell.getSize().y) / 4);
        shell.open();
        loadPosterList();

        Display display = shell.getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
        return result;
    }

    private void loadPosterList() {
        final Display display = shell.getDisplay();
        Thread th = new Thread(() -> {
            List<PosterOption> posters;
            String error = null;
            try {
                posters = MovieLookup.posters(movie.tmdbId(), movie.posterPath());
            } catch (Exception ex) {
                posters = List.of();
                error = ex.getMessage();
            }
            final List<PosterOption> found =
                posters.subList(0, Math.min(posters.size(), MAX_POSTERS));
            final int total = posters.size();
            final String err = error;
            display.asyncExec(() -> {
                if (shell.isDisposed()) {
                    return;
                }
                if (err != null) {
                    status.setText("Could not load posters: " + err);
                    return;
                }
                if (found.isEmpty()) {
                    status.setText("TMDB has no posters for this movie.");
                    return;
                }
                status.setText(total > found.size()
                    ? "Showing " + found.size() + " of " + total + " posters"
                    : total + " poster(s). Current poster is first.");
                buildCells(found);
            });
        }, "tvrenamer-poster-list");
        th.setDaemon(true);
        th.start();
    }

    private void buildCells(List<PosterOption> posters) {
        loader = Executors.newFixedThreadPool(LOADER_THREADS, r -> {
            Thread t = new Thread(r, "tvrenamer-poster-thumb");
            t.setDaemon(true);
            return t;
        });
        for (PosterOption p : posters) {
            Composite cell = new Composite(grid, SWT.NONE);
            GridLayout cl = new GridLayout(1, false);
            cl.marginWidth = 3;
            cl.marginHeight = 3;
            cell.setLayout(cl);
            cell.setLayoutData(new GridData(SWT.CENTER, SWT.TOP, false, false));
            cell.setData(p.filePath());

            Label picture = new Label(cell, SWT.CENTER);
            GridData pd = new GridData(SWT.CENTER, SWT.CENTER, false, false);
            pd.widthHint = THUMB_W;
            pd.heightHint = THUMB_H;
            picture.setLayoutData(pd);
            picture.setText("...");

            Label caption = new Label(cell, SWT.CENTER);
            caption.setText(p.languageLabel() + "  " + p.width() + "x" + p.height());
            caption.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, false));

            for (org.eclipse.swt.widgets.Control c : new org.eclipse.swt.widgets.Control[] {
                cell, picture, caption}) {
                c.addListener(SWT.MouseDown, e -> select(p.filePath()));
                c.addListener(SWT.MouseDoubleClick, e -> {
                    select(p.filePath());
                    choose();
                });
            }
            cells.add(cell);
            if (palette != null) {
                ThemeManager.applyPalette(cell, palette);
            }
            loadThumb(p.filePath(), picture);
        }
        select(posters.get(0).filePath());
        grid.layout(true, true);
        scroller.setMinSize(grid.computeSize(SWT.DEFAULT, SWT.DEFAULT));
    }

    private void loadThumb(String path, Label picture) {
        final Display display = shell.getDisplay();
        loader.execute(() -> {
            byte[] bytes;
            try {
                bytes = TmdbImageFetcher.fetch(path, TmdbImageFetcher.THUMB_SIZE);
            } catch (Exception e) {
                logger.log(Level.FINE, "thumbnail failed: " + path, e);
                display.asyncExec(() -> {
                    if (!picture.isDisposed()) {
                        picture.setText("(no preview)");
                    }
                });
                return;
            }
            final byte[] data = bytes;
            display.asyncExec(() -> {
                if (picture.isDisposed()) {
                    return;
                }
                try {
                    ImageData id = new ImageData(new ByteArrayInputStream(data));
                    if (id.width != THUMB_W) {
                        int h = Math.max(1, id.height * THUMB_W / Math.max(1, id.width));
                        id = id.scaledTo(THUMB_W, Math.min(h, THUMB_H));
                    }
                    Image img = new Image(display, id);
                    images.add(img);
                    picture.setText("");
                    picture.setImage(img);
                } catch (RuntimeException e) {
                    picture.setText("(no preview)");
                }
            });
        });
    }

    private void select(String path) {
        selectedPath = path;
        Color highlight = shell.getDisplay().getSystemColor(SWT.COLOR_LIST_SELECTION);
        for (Composite cell : cells) {
            boolean on = path.equals(cell.getData());
            Color bg = on ? highlight
                : (palette != null ? palette.getControlBackground() : null);
            cell.setBackground(bg);
            for (org.eclipse.swt.widgets.Control c : cell.getChildren()) {
                c.setBackground(bg);
            }
        }
        chooseButton.setEnabled(true);
    }

    private void choose() {
        if (selectedPath != null) {
            result = selectedPath;
            shell.close();
        }
    }
}
