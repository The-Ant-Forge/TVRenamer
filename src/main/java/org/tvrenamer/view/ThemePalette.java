package org.tvrenamer.view;

import java.util.ArrayList;
import java.util.List;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;
import org.tvrenamer.model.ThemeMode;

/**
 * Encapsulates SWT colours that represent the active UI theme. The palette owns the colour
 * resources and must be disposed when the UI shuts down.
 */
final class ThemePalette {

    private final Display display;
    private final ThemeMode mode;
    private final List<Color> ownedColours = new ArrayList<>();
    private boolean disposed;

    private final Color shellBackground;
    private final Color shellForeground;
    private final Color controlBackground;
    private final Color controlForeground;
    private final Color borderColor;
    private final Color tableHeaderBackground;
    private final Color tableHeaderForeground;
    private final Color tableHeaderDisabledBackground;
    private final Color tableHeaderDisabledForeground;
    private final Color tableRowAlternate;
    private final Color validationSuccessBackground;
    private final Color validationErrorBackground;

    ThemePalette(Display display, ThemeMode mode) {
        this.display = display;
        this.mode = mode;
        if (mode == ThemeMode.DARK) {
            shellBackground = createColor(new RGB(32, 32, 32));
            shellForeground = createColor(new RGB(235, 235, 235));
            controlBackground = createColor(new RGB(45, 45, 45));
            controlForeground = createColor(new RGB(240, 240, 240));
            borderColor = createColor(new RGB(70, 70, 70));
            tableHeaderBackground = createColor(new RGB(55, 55, 55));
            tableHeaderForeground = controlForeground;

            // Sorting is disabled while a row is validating; the header is painted
            // in a flatter, dimmer grey to show the column headers are not clickable.
            tableHeaderDisabledBackground = createColor(new RGB(42, 42, 42));
            tableHeaderDisabledForeground = createColor(new RGB(125, 125, 125));

            // Increase zebra striping contrast in dark mode: alternate rows should be
            // noticeably different from the base table background, but still subtle.
            tableRowAlternate = createColor(new RGB(58, 58, 58));

            // Subtle validation tints. In dark mode these stay dark (just hue-shifted
            // toward green/red) so the existing near-white controlForeground text
            // remains readable on top of them -- a pale tint here would put light
            // text on a light background.
            validationSuccessBackground = createColor(new RGB(30, 60, 30));
            validationErrorBackground = createColor(new RGB(70, 32, 32));
        } else {
            shellBackground = createColor(new RGB(245, 245, 245));
            shellForeground = createColor(new RGB(32, 32, 32));
            controlBackground = createColor(new RGB(255, 255, 255));
            controlForeground = createColor(new RGB(24, 24, 24));
            borderColor = createColor(new RGB(200, 200, 200));
            tableHeaderBackground = createColor(new RGB(232, 232, 232));
            tableHeaderForeground = controlForeground;

            // See dark-mode note above: a flatter, dimmer grey for the disabled state.
            tableHeaderDisabledBackground = createColor(new RGB(212, 212, 212));
            tableHeaderDisabledForeground = createColor(new RGB(140, 140, 140));
            tableRowAlternate = createColor(new RGB(248, 248, 248));

            // Subtle validation tints. In light mode these stay pale so the existing
            // near-black controlForeground text remains readable on top of them.
            validationSuccessBackground = createColor(new RGB(226, 246, 226));
            validationErrorBackground = createColor(new RGB(250, 227, 227));
        }
    }

    /**
     * Also dispose this palette when the display is disposed. Only for
     * app-lifetime palettes: a palette owned by a dialog is disposed with the
     * dialog's shell, and registering it here as well would keep one closure
     * per dialog open alive until the display goes away.
     */
    void disposeWithDisplay() {
        display.disposeExec(this::dispose);
    }

    ThemeMode getMode() {
        return mode;
    }

    boolean isDark() {
        return mode == ThemeMode.DARK;
    }

    Color getShellBackground() {
        return shellBackground;
    }

    Color getShellForeground() {
        return shellForeground;
    }

    Color getControlBackground() {
        return controlBackground;
    }

    Color getControlForeground() {
        return controlForeground;
    }

    Color getBorderColor() {
        return borderColor;
    }

    Color getTableHeaderBackground() {
        return tableHeaderBackground;
    }

    Color getTableHeaderForeground() {
        return tableHeaderForeground;
    }

    Color getTableHeaderDisabledBackground() {
        return tableHeaderDisabledBackground;
    }

    Color getTableHeaderDisabledForeground() {
        return tableHeaderDisabledForeground;
    }

    Color getTableRowAlternate() {
        return tableRowAlternate;
    }

    /**
     * Subtle "success" background tint (green-leaning) used for at-a-glance validation
     * feedback (e.g. the TheTVDB v4 API key field after it validates successfully).
     * Chosen per-theme so the existing {@link #getControlForeground()} text stays readable.
     */
    Color getValidationSuccessBackground() {
        return validationSuccessBackground;
    }

    /**
     * Subtle "error" background tint (red-leaning) used for at-a-glance validation
     * feedback (e.g. the TheTVDB v4 API key field after validation fails).
     * Chosen per-theme so the existing {@link #getControlForeground()} text stays readable.
     */
    Color getValidationErrorBackground() {
        return validationErrorBackground;
    }

    /**
     * Dispose of colours owned by this palette.
     */
    void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        for (Color color : ownedColours) {
            if (color != null && !color.isDisposed()) {
                color.dispose();
            }
        }
        ownedColours.clear();
    }

    private Color createColor(RGB rgb) {
        Color color = new Color(display, rgb);
        ownedColours.add(color);
        return color;
    }
}
