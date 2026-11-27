package org.tvrenamer.view;

import java.util.ArrayList;
import java.util.List;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.tvrenamer.controller.MovieLookup;
import org.tvrenamer.model.MovieCandidate;

/**
 * Modal dialog listing movie candidates (title, year, overview) for one
 * file, with a search box to look for something else. Returns the chosen
 * candidate, or null if cancelled.
 */
final class MovieChooserDialog {

    private static final int MAX_OVERVIEW = 160;

    private final Shell parent;
    private final ThemePalette palette;
    private final String fileName;
    private final String initialQuery;
    private final Integer year;
    private final List<MovieCandidate> candidates = new ArrayList<>();

    private Shell shell;
    private Table table;
    private Label status;
    private MovieCandidate result;

    MovieChooserDialog(Shell parent, ThemePalette palette, String fileName,
                       String initialQuery, Integer year, List<MovieCandidate> initial) {
        this.parent = parent;
        this.palette = palette;
        this.fileName = fileName;
        this.initialQuery = initialQuery;
        this.year = year;
        this.candidates.addAll(initial);
    }

    /** Open modally; blocks until closed. */
    MovieCandidate open() {
        shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("Choose Movie");
        shell.setLayout(new GridLayout(1, false));

        Label file = new Label(shell, SWT.WRAP);
        file.setText("File: " + fileName);
        file.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Composite searchRow = new Composite(shell, SWT.NONE);
        searchRow.setLayout(new GridLayout(2, false));
        searchRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Text query = new Text(searchRow, SWT.BORDER | SWT.SEARCH);
        query.setText(initialQuery == null ? "" : initialQuery);
        query.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Button search = new Button(searchRow, SWT.PUSH);
        search.setText("Search");

        table = new Table(shell, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        table.setHeaderVisible(true);
        GridData td = new GridData(SWT.FILL, SWT.FILL, true, true);
        td.widthHint = 720;
        td.heightHint = 260;
        table.setLayoutData(td);
        column("Title", 220);
        column("Year", 60);
        column("Overview", 420);

        status = new Label(shell, SWT.NONE);
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Composite buttons = new Composite(shell, SWT.NONE);
        buttons.setLayout(new GridLayout(2, true));
        buttons.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));
        Button ok = new Button(buttons, SWT.PUSH);
        ok.setText("Choose");
        Button cancel = new Button(buttons, SWT.PUSH);
        cancel.setText("Cancel");
        shell.setDefaultButton(search);

        fillTable();

        search.addListener(SWT.Selection, e -> runSearch(query.getText().trim()));
        query.addListener(SWT.DefaultSelection, e -> runSearch(query.getText().trim()));
        ok.addListener(SWT.Selection, e -> choose());
        table.addListener(SWT.DefaultSelection, e -> choose());
        cancel.addListener(SWT.Selection, e -> shell.close());

        if (palette != null) {
            ThemeManager.applyPalette(shell, palette);
        }
        shell.pack();
        shell.setLocation(
            parent.getBounds().x + (parent.getBounds().width - shell.getSize().x) / 2,
            parent.getBounds().y + (parent.getBounds().height - shell.getSize().y) / 3);
        shell.open();
        Display display = shell.getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
        return result;
    }

    private void column(String name, int width) {
        TableColumn c = new TableColumn(table, SWT.LEFT);
        c.setText(name);
        c.setWidth(width);
    }

    private void fillTable() {
        table.removeAll();
        for (MovieCandidate c : candidates) {
            TableItem it = new TableItem(table, SWT.NONE);
            String overview = c.overview().replaceAll("\\s+", " ");
            if (overview.length() > MAX_OVERVIEW) {
                overview = overview.substring(0, MAX_OVERVIEW - 3) + "...";
            }
            it.setText(new String[] {
                c.title(), c.year() == null ? "" : String.valueOf(c.year()), overview
            });
            it.setData(c);
        }
        if (table.getItemCount() > 0) {
            table.select(0);
        }
        status.setText(candidates.isEmpty() ? "No results." : candidates.size() + " result(s)");
    }

    private void runSearch(String q) {
        if (q.isEmpty()) {
            return;
        }
        status.setText("Searching...");
        Display display = shell.getDisplay();
        Thread th = new Thread(() -> {
            List<MovieCandidate> found;
            String error = null;
            try {
                found = MovieLookup.search(q, year);
            } catch (Exception ex) {
                found = List.of();
                error = ex.getMessage();
            }
            final List<MovieCandidate> f = found;
            final String err = error;
            display.asyncExec(() -> {
                if (shell.isDisposed()) {
                    return;
                }
                candidates.clear();
                candidates.addAll(f);
                fillTable();
                if (err != null) {
                    status.setText("Search failed: " + err);
                }
            });
        }, "tvrenamer-movie-search");
        th.setDaemon(true);
        th.start();
    }

    private void choose() {
        TableItem[] sel = table.getSelection();
        if (sel.length == 1 && sel[0].getData() instanceof MovieCandidate c) {
            result = c;
            shell.close();
        }
    }
}
