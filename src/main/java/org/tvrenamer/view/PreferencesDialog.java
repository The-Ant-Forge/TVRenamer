package org.tvrenamer.view;

import static org.tvrenamer.model.ReplacementToken.*;
import static org.tvrenamer.model.util.Constants.*;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DragSource;
import org.eclipse.swt.dnd.DragSourceEvent;
import org.eclipse.swt.dnd.DragSourceListener;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.DropTargetListener;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.VerifyEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.tvrenamer.controller.TvdbProviders;
import org.tvrenamer.controller.subtitle.SubtitleLanguages;
import org.tvrenamer.controller.subtitle.SubtitleLanguages.Language;
import org.tvrenamer.controller.subtitle.SubtitleMergeController;
import org.tvrenamer.controller.tvdb.JdkHttpTransport;
import org.tvrenamer.controller.tvdb.TvdbV4Client;
import org.tvrenamer.controller.util.FileUtilities;
import org.tvrenamer.controller.util.StringUtils;
import org.tvrenamer.model.EpisodeDataProviderType;
import org.tvrenamer.model.ReplacementToken;
import org.tvrenamer.model.ShowName;
import org.tvrenamer.model.ShowOption;
import org.tvrenamer.model.ShowSelectionEvaluator;
import org.tvrenamer.model.ThemeMode;
import org.tvrenamer.model.TitleLanguage;
import org.tvrenamer.model.UserPreferences;

class PreferencesDialog extends Dialog {

    private static final Logger logger = Logger.getLogger(
        PreferencesDialog.class.getName()
    );
    private static final UserPreferences prefs = UserPreferences.getInstance();

    private static final int DND_OPERATIONS = DND.DROP_MOVE;
    private static final char DOUBLE_QUOTE = '"';

    private static class PreferencesDropTargetListener
        implements DropTargetListener
    {

        private final Text targetText;

        public PreferencesDropTargetListener(Text targetText) {
            this.targetText = targetText;
        }

        @Override
        public void drop(DropTargetEvent event) {
            String data = (String) event.data;
            if (data == null) {
                return;
            }

            // Insert at caret/selection position (not just append).
            // This makes drag/drop behave like a normal text editor insertion.
            int selectionStart;
            int selectionEnd;
            try {
                org.eclipse.swt.graphics.Point sel = targetText.getSelection();
                selectionStart = sel.x;
                selectionEnd = sel.y;
            } catch (Exception ignored) {
                // Best-effort fallback: append if we can't read selection.
                targetText.append(data);
                return;
            }

            String current = targetText.getText();
            if (current == null) {
                current = "";
            }

            // Clamp defensively
            if (selectionStart < 0) {
                selectionStart = 0;
            }
            if (selectionEnd < selectionStart) {
                selectionEnd = selectionStart;
            }
            if (selectionStart > current.length()) {
                selectionStart = current.length();
            }
            if (selectionEnd > current.length()) {
                selectionEnd = current.length();
            }

            String before = current.substring(0, selectionStart);
            String after = current.substring(selectionEnd);

            String newValue = before + data + after;
            targetText.setText(newValue);

            // Move caret to just after inserted text
            int newCaret = selectionStart + data.length();
            targetText.setSelection(newCaret);
        }

        @Override
        public void dragEnter(DropTargetEvent event) {
            // no-op
        }

        @Override
        public void dragLeave(DropTargetEvent event) {
            // no-op
        }

        @Override
        public void dragOperationChanged(DropTargetEvent event) {
            // no-op
        }

        @Override
        public void dragOver(DropTargetEvent event) {
            // Move caret to track mouse position during drag, showing where drop will occur.
            // Convert display coordinates to widget-relative coordinates.
            org.eclipse.swt.graphics.Point displayPoint =
                new org.eclipse.swt.graphics.Point(event.x, event.y);
            org.eclipse.swt.graphics.Point widgetPoint =
                targetText.toControl(displayPoint);

            // Use getCaretOffsetAtLocation to find text position under mouse.
            // If the point is outside the text bounds, this may throw or return -1.
            try {
                int offset = getTextOffsetAtLocation(targetText, widgetPoint);
                if (offset >= 0) {
                    targetText.setFocus();
                    targetText.setSelection(offset);
                }
            } catch (Exception ignored) {
                // Best-effort: if we can't determine position, don't update caret
            }
        }

        /**
         * Calculate text offset at a given widget-relative point.
         * SWT Text doesn't have getCaretOffsetAtLocation, so we approximate.
         */
        private int getTextOffsetAtLocation(Text text, org.eclipse.swt.graphics.Point point) {
            String content = text.getText();
            if (content == null || content.isEmpty()) {
                return 0;
            }

            // Use text extent to estimate character position.
            // This is an approximation assuming monospace-ish font.
            org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(text);
            try {
                int avgCharWidth = (int) gc.getFontMetrics().getAverageCharacterWidth();
                if (avgCharWidth <= 0) {
                    avgCharWidth = 8; // fallback
                }

                // Account for text widget internal padding (approximately 4 pixels on each side)
                int adjustedX = point.x - 4;
                if (adjustedX < 0) {
                    adjustedX = 0;
                }

                int estimatedOffset = adjustedX / avgCharWidth;
                // Clamp to valid range
                if (estimatedOffset < 0) {
                    estimatedOffset = 0;
                }
                if (estimatedOffset > content.length()) {
                    estimatedOffset = content.length();
                }
                return estimatedOffset;
            } finally {
                gc.dispose();
            }
        }

        @Override
        public void dropAccept(DropTargetEvent event) {
            // no-op
        }
    }

    // Preview label for rename format
    private Label renameFormatPreviewLabel;

    // The controls to save
    private Button moveSelectedCheckbox;
    private Button renameSelectedCheckbox;
    private Text destDirText;
    private Button destDirButton;
    private Text seasonPrefixText;
    private Button seasonPrefixLeadingZeroCheckbox;
    private Text replacementStringText;
    private Text ignoreWordsText;
    private Button checkForUpdatesCheckbox;
    private Button recurseFoldersCheckbox;
    private Button rmdirEmptyCheckbox;
    private Button deleteRowsCheckbox;
    private Button overwriteDestinationCheckbox;
    private Button cleanupDuplicatesCheckbox;
    private Button tagVideoMetadataCheckbox;

    // Subtitle merge controls (see "Subtitles" section in the General tab).
    private Button mergeSubtitlesCheckbox;
    private Combo subtitleLanguageCombo;
    private Button deleteSubtitlesAfterMergeCheckbox;

    // One-shot session flag: only show the "no merge tools detected" warning
    // dialog once per Preferences-dialog instance, no matter how many times
    // the user toggles the merge-subtitles checkbox.
    private boolean subtitleNoToolWarningShown = false;

    // If checked, set moved/renamed files' modification time to "now".
    // If unchecked (default), preserve original modification time.
    private Button setMtimeToNowCheckbox;
    private Combo themeModeCombo;
    private Button preferDvdOrderCheckbox;
    private ThemePalette themePalette;
    private MoviesPreferencesTab moviesTab;

    // TV data provider selection (v1 vs. v4) + v4 API key validation.
    private Combo providerCombo;
    private Text tvdbV4KeyText;
    private Button tvdbV4ValidateButton;
    private Label tvdbV4ValidateStatus;
    private Combo titleLanguageCombo;

    // Matching (Overrides + Disambiguations)
    // Overrides (Extracted show -> replacement show text)
    private Text overridesFromText;
    private Text overridesToText;
    private Table overridesTable;

    // Disambiguations (query string -> series id)
    private Text disambiguationsQueryText;
    private Text disambiguationsIdText;
    private Table disambiguationsTable;

    // Matching hover "tooltip" labels (SWT TableItem has no setToolTipText()).
    // We show validation messages near the relevant table so users don't miss them.
    private Label overridesHoverTipLabel;
    private Label disambiguationsHoverTipLabel;

    // Matching validation / dirty tracking
    private static final String MATCHING_STATUS_INCOMPLETE = "Incomplete";
    private static final String MATCHING_DIRTY_KEY = "tvrenamer.matching.dirty";
    private static final String MATCHING_VALIDATION_MESSAGE_KEY =
        "tvrenamer.matching.validationMessage";

    // Status icons (reuse the same assets as the main results table).
    private static final org.eclipse.swt.graphics.Image MATCHING_ICON_OK =
        ItemState.SUCCESS.getIcon();
    private static final org.eclipse.swt.graphics.Image MATCHING_ICON_ERROR =
        ItemState.FAIL.getIcon();
    private static final org.eclipse.swt.graphics.Image MATCHING_ICON_VALIDATING =
        ItemState.DOWNLOADING.getIcon();

    // Save gating: disable Save when any dirty row is invalid/incomplete/validating
    private Button saveButton;

    // Matching async validation
    private static final String MATCHING_VALIDATE_TOKEN_KEY =
        "tvrenamer.matching.validateToken";
    private volatile long matchingValidationSeq = 0L;

    private TabFolder tabFolder;
    private Shell preferencesShell;

    // The Matching tab, kept so it can be selected directly. Selecting by
    // index broke when the Movies tab was inserted before it.
    private TabItem matchingTabItem;

    // Optional initial state applied when opening on the Matching tab with pre-filled text.
    private boolean openOnMatchingTab = false;
    private String initialOverrideFromText = null;
    private String initialOverrideToText = null;
    private String initialDisambiguationQueryText = null;

    private final Shell parent;
    private final StatusLabel statusLabel;

    private String seasonPrefixString;

    private void createContents() {
        GridLayout shellGridLayout = new GridLayout(4, false);
        preferencesShell.setLayout(shellGridLayout);

        tabFolder = new TabFolder(preferencesShell, getStyle());

        tabFolder.setLayoutData(
            new GridData(
                SWT.END,
                SWT.CENTER,
                true,
                true,
                shellGridLayout.numColumns,
                1
            )
        );

        // TabFolder and its TabItems can remain OS/native themed on some platforms,
        // but we should still ensure the contained controls inherit our palette.
        ThemeManager.applyPalette(tabFolder, themePalette);

        createGeneralTab();
        createRenameTab();
        moviesTab = new MoviesPreferencesTab(preferencesShell, themePalette);
        moviesTab.create(tabFolder, prefs);
        createOverridesTab();

        // Best-effort: re-apply after tab creation so children created inside tab composites
        // are definitely themed (checkbox text, text fields, combos, lists, etc).
        ThemeManager.applyPalette(tabFolder, themePalette);

        statusLabel.open(preferencesShell, shellGridLayout.numColumns);

        createActionButtonGroup();
    }

    /**
     * Toggle whether the or not the listed {@link Control}s are enabled, based off the of
     * the given state value.
     *
     * @param state the boolean to set the other controls to
     * @param controls the list of controls to update
     */
    private void toggleEnableControls(boolean state, Control... controls) {
        for (Control control : controls) {
            control.setEnabled(state);
        }
        preferencesShell.redraw();
    }

    private Text createText(
        final String text,
        final Composite group,
        boolean setSize
    ) {
        final Text textObj = new Text(group, SWT.BORDER);
        textObj.setText(text);
        textObj.setTextLimit(99);
        GridData layout;
        if (setSize) {
            layout = new GridData(
                GridData.FILL,
                GridData.CENTER,
                true,
                true,
                2,
                1
            );
        } else {
            layout = new GridData(GridData.FILL, GridData.CENTER, true, true);
        }
        textObj.setLayoutData(layout);

        return textObj;
    }

    /** Bold font for section headers on the General tab; disposed with the dialog. */
    private org.eclipse.swt.graphics.Font sectionHeaderFont;

    /**
     * Add a bold, slightly-larger section header spanning the full width of the
     * single-column General tab. Groups related controls without a heavy
     * titled-border box. Extra space is reserved above the header so consecutive
     * sections are visually separated.
     */
    private void createSectionHeader(final String text, final Composite parent) {
        final Label header = new Label(parent, SWT.NONE);
        header.setText(text);
        if (sectionHeaderFont == null) {
            org.eclipse.swt.graphics.FontData[] fd = parent.getFont().getFontData();
            for (org.eclipse.swt.graphics.FontData d : fd) {
                d.setStyle(d.getStyle() | SWT.BOLD);
                d.setHeight(d.getHeight() + 1); // section headers stand out
            }
            sectionHeaderFont = new org.eclipse.swt.graphics.Font(parent.getDisplay(), fd);
            parent.addDisposeListener(e -> {
                if (sectionHeaderFont != null && !sectionHeaderFont.isDisposed()) {
                    sectionHeaderFont.dispose();
                    sectionHeaderFont = null;
                }
            });
        }
        header.setFont(sectionHeaderFont);
        GridData headerData = new GridData(SWT.FILL, SWT.CENTER, true, false, 1, 1);
        headerData.verticalIndent = 12; // gap above the header (separates sections)
        header.setLayoutData(headerData);
    }

    /**
     * Like {@link #createSubForm} but reserves a small vertical gap above the
     * returned composite, used for the first content block after a section header
     * so the header does not sit flush against its controls.
     */
    private Composite createSectionContent(final Composite parent, final int cols,
                                           final boolean equalWidth) {
        final Composite form = createSubForm(parent, cols, equalWidth);
        if (form.getLayoutData() instanceof GridData gd) {
            gd.verticalIndent = 6; // breathing room between header and content
        }
        return form;
    }

    /**
     * Create a full-width sub-form composite (child of the single-column General
     * tab) with its own {@code cols}-column GridLayout and no outer margins, so
     * its controls align flush with the section headers.
     */
    private Composite createSubForm(final Composite parent, final int cols, final boolean equalWidth) {
        final Composite form = new Composite(parent, SWT.NONE);
        final GridLayout gl = new GridLayout(cols, equalWidth);
        gl.marginWidth = 0;
        gl.marginHeight = 0;
        form.setLayout(gl);
        form.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 1, 1));
        return form;
    }

    private Button createCheckbox(
        final String text,
        final String tooltip,
        final boolean isChecked,
        final Composite group,
        final int alignment,
        final int span
    ) {
        final Button box = new Button(group, SWT.CHECK);
        box.setText(text);
        box.setSelection(isChecked);
        box.setLayoutData(
            new GridData(alignment, GridData.CENTER, true, true, span, 1)
        );
        box.setToolTipText(tooltip);

        return box;
    }

    private Button createDestDirButton(Composite group) {
        final Button button = new Button(group, SWT.PUSH);
        button.setText(DEST_DIR_BUTTON_TEXT);
        button.addListener(SWT.Selection, event -> {
            DirectoryDialog directoryDialog = new DirectoryDialog(
                preferencesShell
            );

            directoryDialog.setFilterPath(prefs.getDestinationDirectoryName());
            directoryDialog.setText(DIR_DIALOG_TEXT);

            String dir = directoryDialog.open();
            if (dir != null) {
                destDirText.setText(dir);
            }
        });

        return button;
    }

    /*
     * Return true if the parameters indicate a double-quote character
     * is being inserted as the first or last character of the text.
     *
     * The purpose of this method is that the double-quote is an illegal
     * character in file paths, but it is allowed in the text box where
     * the user enters the prefix -- but only as surrounding characters,
     * to show the limits of the text being entered (i.e., to help display
     * whitespace).
     *
     * Note this test is not sufficient on its own.  If the text is quoted
     * already, and then the user tries to add a double-quote in front of
     * the existing quote, that should not be allowed.  It's assumed that
     * situation is caught by other code; this method just detects if it's
     * the first or last character.
     */
    private boolean quoteAtBeginningOrEnd(
        final char c,
        final int pos,
        final int start,
        final int end,
        final int originalLength,
        final int insertLength
    ) {
        // The user has entered a character that is not a double quote.
        if (c != DOUBLE_QUOTE) {
            return false;
        }
        // If start is 0, that means we're inserting at the beginning of the text box;
        // but this may be the result of a paste, so we may be inserting multiple
        // characters.  Checking (pos == 0) makes sure we're looking at the first
        // character of the text that's being inserted.
        if ((start == 0) && (pos == 0)) {
            return true;
        }
        // This is the same idea.  "end == originalLength" means we're inserting at
        // the end of the text box, but we only want to allow the double quote if
        // it's the LAST character of the text being inserted.
        if ((end == originalLength) && (pos == (insertLength - 1))) {
            return true;
        }
        // The user has tried to insert a double quote somewhere other than the first
        // or last character.
        return false;
    }

    /*
     * A sub-method to be called once it's been determined that the user has tried to insert
     * text into the "season prefix" text box, in a legal position (i.e., not before the
     * opening quote, and not after the closing quote.)  Not all edits are insertions; some
     * just delete text.
     *
     * Constructs a string with any illegal characters removed.  If the text is the same
     * length as what we got from the event, then all characters were legal.  If the new text
     * is zero length, then all characters were illegal, and we reject the insertion.  If the
     * length is neither zero, nor the full length of the inserted text, then the user has
     * pasted in some mix of legal and illegal characters.  We strip away the illegal ones,
     * and insert the legal ones, with a warning given to the user.
     */
    private void filterEnteredSeasonPrefixText(
        VerifyEvent e,
        final int previousTextLength
    ) {
        String textToInsert = e.text;
        int insertLength = textToInsert.length();
        StringBuilder acceptedText = new StringBuilder(insertLength);
        for (int i = 0; i < insertLength; i++) {
            char c = textToInsert.charAt(i);
            boolean isLegal =
                StringUtils.isLegalFilenameCharacter(c) ||
                quoteAtBeginningOrEnd(
                    c,
                    i,
                    e.start,
                    e.end,
                    previousTextLength,
                    insertLength
                );
            if (isLegal) {
                acceptedText.append(c);
            }
        }
        if (acceptedText.length() == insertLength) {
            statusLabel.clear(ILLEGAL_CHARACTERS_WARNING);
        } else {
            statusLabel.add(ILLEGAL_CHARACTERS_WARNING);
            if (acceptedText.length() == 0) {
                e.doit = false;
            } else {
                e.text = acceptedText.toString();
            }
        }
    }

    /*
     * The main verifier method for the "season prefix" text box.  The basic idea is
     * that we want to prohibit characters that are illegal in filenames.  But we
     * added a complication by deciding to display (and accept) the text with or without
     * surrounding double quotes.
     *
     * Double quotes are, of course, illegal in filenames (on the filesystems we care
     * about, anyway).  So they are generally prohibited.  And we put the surrounding
     * quotes up by default, so the user never needs to type them.  But it's very possible
     * they might delete the quotes, and then try to re-enter them, and that should be
     * supported.  And we also support them deleting the quotes and NOT reinstating them.
     *
     * A really stringent application might insist the quotes be either absent or balanced.
     * But that makes it impossible to delete a quote, unless you delete the entire text.
     * That's very annoying.  So we allow them to be unbalanced.  The StringUtils method
     * unquoteString will remove the quote from the front and from the back, whether they
     * are balanced or not.
     *
     * In order to avoid having the illegal quote character in the middle of the text, we
     * cannot allow the user to insert any text before the opening quote, or any text after
     * the closing quote.  Doing so would change them from delimiters to part of the text.
     *
     * Edits might not be inserting text at all.  They could be deleting text.  This method
     * checks that the user is trying to insert text, and that it's not before the opening
     * quote or after the closing quote.  If that's the case, it calls the next method,
     * filterEnteredSeasonPrefixText, to ensure no illegal characters are being entered.
     */
    private void verifySeasonPrefixText(VerifyEvent e) {
        if (e.text.length() > 0) {
            String previousText = seasonPrefixText.getText();
            int originalLength = previousText.length();

            if (
                (e.end < (originalLength - 1)) &&
                (previousText.charAt(e.end) == DOUBLE_QUOTE)
            ) {
                statusLabel.add(NO_TEXT_BEFORE_OPENING_QUOTE);
                e.doit = false;
            } else if (
                (e.start > 1) &&
                (previousText.charAt(e.start - 1) == DOUBLE_QUOTE)
            ) {
                statusLabel.add(NO_TEXT_AFTER_CLOSING_QUOTE);
                e.doit = false;
            } else {
                filterEnteredSeasonPrefixText(e, originalLength);
            }
        }
    }

    /*
     * Makes sure the text entered as season prefix is valid in a pathname.
     */
    private void ensureValidPrefixText() {
        String prefixText = seasonPrefixText.getText();

        // Remove the surrounding double quotes, if present;
        // any other double quotes should not be removed.
        String unquoted = StringUtils.unquoteString(prefixText);
        // The verifier should have prevented any illegal characters from
        // being entered.  This is just to check.
        seasonPrefixString = StringUtils.replaceIllegalCharacters(unquoted);

        if (!seasonPrefixString.equals(unquoted)) {
            // Somehow, illegal characters got through.
            logger.severe("Illegal characters recognized in season prefix");
            logger.severe(
                "Instead of \"" +
                    unquoted +
                    "\", will use \"" +
                    seasonPrefixString +
                    "\""
            );
        }
    }

    /*
     * Create the controls that regard the naming of the season prefix folder.
     * The text box gets both a verify listener and a modify listener.
     */
    /**
     * Build the season-prefix controls into a two-column-equal row: the label and
     * (narrow) prefix field occupy a nested cell in the left column, and the
     * leading-zero checkbox takes the right column so it aligns with the other
     * right-side checkboxes on the General tab.
     *
     * @param seasonRow a two-column-equal composite
     * @param labelW    shared label width so the prefix field lines up with the
     *                  combos elsewhere on the tab
     */
    private void createSeasonPrefixControls(final Composite seasonRow, final int labelW) {
        final Composite seasonCell = createSubForm(seasonRow, 2, false);
        Label seasonLabel = new Label(seasonCell, SWT.NONE);
        seasonLabel.setText(SEASON_PREFIX_TEXT);
        seasonLabel.setToolTipText(PREFIX_TOOLTIP);
        GridData seasonLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        seasonLabelData.widthHint = labelW;
        seasonLabel.setLayoutData(seasonLabelData);

        seasonPrefixString = prefs.getSeasonPrefix();
        // The prefix is only a character or two; keep the field narrow.
        seasonPrefixText = new Text(seasonCell, SWT.BORDER);
        seasonPrefixText.setText(StringUtils.makeQuotedString(seasonPrefixString));
        seasonPrefixText.setTextLimit(99);
        GridData seasonPrefixData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false, 1, 1);
        seasonPrefixData.widthHint = 70;
        seasonPrefixText.setLayoutData(seasonPrefixData);
        seasonPrefixText.addVerifyListener(e -> {
            statusLabel.clear(NO_TEXT_BEFORE_OPENING_QUOTE);
            statusLabel.clear(NO_TEXT_AFTER_CLOSING_QUOTE);
            verifySeasonPrefixText(e);
        });
        seasonPrefixText.addModifyListener(e -> ensureValidPrefixText());
        seasonPrefixLeadingZeroCheckbox = createCheckbox(
            SEASON_PREFIX_ZERO_TEXT,
            SEASON_PREFIX_ZERO_TOOLTIP,
            prefs.isSeasonPrefixLeadingZero(),
            seasonRow,
            GridData.BEGINNING,
            1
        );
    }

    private void populateGeneralTab(final Composite generalGroup) {
        // The General tab is a single column of full-width sections (see
        // createGeneralTab). Each section is either a form sub-grid (label +
        // control rows) or a two-column block of related checkboxes.

        // Shared label column width. Every label-bearing row (destination, season,
        // ignore, provider, title language, default subtitle language, theme) gives
        // its leading label this exact width so the fields and combos line up in a
        // single vertical column, even though each row lives in a separate
        // composite. GridLayout only aligns columns within one grid, so equal label
        // widths are what make the controls share a left edge across sections.
        //
        // The width is measured from the actual label strings (plus a little
        // padding) rather than hard-coded, so it never clips the longest label and
        // never over-pads the short ones regardless of font or DPI.
        int labelW;
        final org.eclipse.swt.graphics.GC labelGc = new org.eclipse.swt.graphics.GC(generalGroup);
        try {
            final String[] generalLabels = {
                DEST_DIR_TEXT, SEASON_PREFIX_TEXT, IGNORE_LABEL_TEXT,
                PROVIDER_LABEL_TEXT, TITLE_LANGUAGE_LABEL_TEXT, "Default language",
                THEME_MODE_TEXT
            };
            int widest = 0;
            for (final String s : generalLabels) {
                widest = Math.max(widest, labelGc.textExtent(s).x);
            }
            labelW = widest + 8; // small trailing pad before the control
        } finally {
            labelGc.dispose();
        }

        // --- General ---
        createSectionHeader("General", generalGroup);

        // Move/rename as a two-column row so "Rename Enabled" lines up with the
        // right-hand column of the File handling section below.
        final Composite moveRenameRow = createSectionContent(generalGroup, 2, true);
        moveSelectedCheckbox = createCheckbox(
            MOVE_SELECTED_TEXT, MOVE_SELECTED_TOOLTIP, true, moveRenameRow, GridData.BEGINNING, 1);
        renameSelectedCheckbox = createCheckbox(
            RENAME_SELECTED_TEXT, RENAME_SELECTED_TOOLTIP, true, moveRenameRow, GridData.BEGINNING, 1);

        // Destination row (label + field + browse button).
        final Composite destForm = createSubForm(generalGroup, 3, false);
        Label destLabel = new Label(destForm, SWT.NONE);
        destLabel.setText(DEST_DIR_TEXT);
        destLabel.setToolTipText(DEST_DIR_TOOLTIP);
        GridData destLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        destLabelData.widthHint = labelW;
        destLabel.setLayoutData(destLabelData);
        destDirText = createText(prefs.getDestinationDirectoryName(), destForm, false);
        destDirButton = createDestDirButton(destForm);

        // Season prefix as a two-column row so the leading-zero checkbox lands in
        // the right-hand column (aligned with the other right-side checkboxes).
        final Composite seasonRow = createSubForm(generalGroup, 2, true);
        createSeasonPrefixControls(seasonRow, labelW);

        // Ignore-keywords row.
        final Composite ignoreForm = createSubForm(generalGroup, 2, false);
        Label ignoreLabel = new Label(ignoreForm, SWT.NONE);
        ignoreLabel.setText(IGNORE_LABEL_TEXT);
        ignoreLabel.setToolTipText(IGNORE_LABEL_TOOLTIP);
        GridData ignoreLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        ignoreLabelData.widthHint = labelW;
        ignoreLabel.setLayoutData(ignoreLabelData);
        ignoreWordsText = createText(prefs.getIgnoredKeywordsString(), ignoreForm, false);

        // --- File handling (two-column checkboxes) ---
        createSectionHeader("File Handling", generalGroup);
        final Composite fileChecks = createSectionContent(generalGroup, 2, true);
        recurseFoldersCheckbox = createCheckbox(
            RECURSE_FOLDERS_TEXT, RECURSE_FOLDERS_TOOLTIP,
            prefs.isRecursivelyAddFolders(), fileChecks, GridData.BEGINNING, 1);
        rmdirEmptyCheckbox = createCheckbox(
            REMOVE_EMPTIED_TEXT, REMOVE_EMPTIED_TOOLTIP,
            prefs.isRemoveEmptiedDirectories(), fileChecks, GridData.BEGINNING, 1);
        deleteRowsCheckbox = createCheckbox(
            DELETE_ROWS_TEXT, DELETE_ROWS_TOOLTIP,
            prefs.isDeleteRowAfterMove(), fileChecks, GridData.BEGINNING, 1);
        overwriteDestinationCheckbox = createCheckbox(
            OVERWRITE_DEST_TEXT, OVERWRITE_DEST_TOOLTIP,
            prefs.isAlwaysOverwriteDestination(), fileChecks, GridData.BEGINNING, 1);
        cleanupDuplicatesCheckbox = createCheckbox(
            CLEANUP_DUPLICATES_TEXT, CLEANUP_DUPLICATES_TOOLTIP,
            prefs.isCleanupDuplicateVideoFiles(), fileChecks, GridData.BEGINNING, 1);
        setMtimeToNowCheckbox = createCheckbox(
            "Set file modification time to now after move/rename",
            "If checked, TVRenamer will set the destination file's modification time to the current time after moving/renaming.\nIf unchecked (default), TVRenamer will preserve the original modification time.",
            !prefs.isPreserveFileModificationTime(), fileChecks, GridData.BEGINNING, 1);

        // --- Metadata & subtitles ---
        createSectionHeader("Metadata and Subtitles", generalGroup);
        // Single-column container: full-width master checkboxes, then a
        // two-column row for the language combo + delete-after checkbox, then the
        // tool-status line.
        final Composite metaForm = createSectionContent(generalGroup, 1, false);
        tagVideoMetadataCheckbox = createCheckbox(
            TAG_VIDEO_METADATA_TEXT, TAG_VIDEO_METADATA_TOOLTIP,
            prefs.isTagVideoMetadata(), metaForm, GridData.BEGINNING, 1);

        mergeSubtitlesCheckbox = createCheckbox(
            "Merge sibling subtitle files into renamed media",
            "When renaming/moving a media file, locate any sibling subtitle file with the matching base name and merge it into the media container as a soft subtitle track. Requires MP4Box (GPAC) for MP4/M4V and mkvmerge (MKVToolNix) for MKV.",
            prefs.isMergeSubtitles(), metaForm, GridData.BEGINNING, 1);

        // Language label + combo in the left cell, delete-after checkbox in the
        // right cell, so the checkbox aligns with the File-handling right column.
        final Composite subtitleRow = createSubForm(metaForm, 2, true);
        final Composite subtitleLangCell = createSubForm(subtitleRow, 2, false);
        Label subtitleLanguageLabel = new Label(subtitleLangCell, SWT.NONE);
        subtitleLanguageLabel.setText("Default language");
        subtitleLanguageLabel.setToolTipText(
            "Language used for subtitle files whose filename has no language tag.");
        GridData subtitleLanguageLabelData =
            new GridData(SWT.BEGINNING, SWT.CENTER, false, false, 1, 1);
        subtitleLanguageLabelData.widthHint = labelW;
        subtitleLanguageLabel.setLayoutData(subtitleLanguageLabelData);

        subtitleLanguageCombo = new Combo(subtitleLangCell, SWT.DROP_DOWN | SWT.READ_ONLY);
        GridData subtitleLangComboData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false, 1, 1);
        subtitleLangComboData.widthHint = 140;
        subtitleLanguageCombo.setLayoutData(subtitleLangComboData);
        subtitleLanguageCombo.setToolTipText(
            "Language used for subtitle files whose filename has no language tag.");
        for (Language lang : SubtitleLanguages.ALL) {
            subtitleLanguageCombo.add(lang.displayName());
        }

        deleteSubtitlesAfterMergeCheckbox = createCheckbox(
            "Delete subtitle files after successful merge",
            "Once a subtitle file has been merged into the media container and the rename has succeeded, delete the original sibling subtitle file.",
            prefs.isDeleteSubtitlesAfterMerge(), subtitleRow, GridData.BEGINNING, 1);

        Label subtitleToolStatusLabel = new Label(metaForm, SWT.NONE);
        subtitleToolStatusLabel.setLayoutData(
            new GridData(SWT.BEGINNING, SWT.CENTER, true, false, 1, 1));
        subtitleToolStatusLabel.setText(new SubtitleMergeController().getToolSummary());

        // --- Data provider ---
        createSectionHeader("Data Provider", generalGroup);

        // Provider dropdown + API key + Validate button all on one line, each
        // sized to its content rather than stretched across the whole row.
        final Composite providerRow = createSectionContent(generalGroup, 5, false);
        Label providerLabel = new Label(providerRow, SWT.NONE);
        providerLabel.setText(PROVIDER_LABEL_TEXT);
        providerLabel.setToolTipText(PROVIDER_TOOLTIP);
        GridData providerLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        providerLabelData.widthHint = labelW;
        providerLabel.setLayoutData(providerLabelData);
        providerCombo = new Combo(providerRow, SWT.DROP_DOWN | SWT.READ_ONLY);
        GridData providerComboData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        providerComboData.widthHint = 140;
        providerCombo.setLayoutData(providerComboData);
        providerCombo.setToolTipText(PROVIDER_TOOLTIP);
        for (EpisodeDataProviderType t : EpisodeDataProviderType.values()) {
            providerCombo.add(t.toString());
        }

        Label v4KeyLabel = new Label(providerRow, SWT.NONE);
        v4KeyLabel.setText("v4 API key:");
        v4KeyLabel.setToolTipText(TVDB_V4_KEY_TOOLTIP);
        GridData v4KeyLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        v4KeyLabelData.horizontalIndent = 12;
        v4KeyLabel.setLayoutData(v4KeyLabelData);

        tvdbV4KeyText = new Text(providerRow, SWT.BORDER);
        tvdbV4KeyText.setText(prefs.getTvdbV4ApiKey());
        tvdbV4KeyText.setTextLimit(99);
        GridData v4KeyData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        v4KeyData.widthHint = 210; // fits a UUID key without stretching the row
        tvdbV4KeyText.setLayoutData(v4KeyData);

        tvdbV4ValidateButton = new Button(providerRow, SWT.PUSH);
        tvdbV4ValidateButton.setText(TVDB_V4_VALIDATE_BUTTON_TEXT);

        // Validation status on its own full-width line beneath the provider row.
        // FILL (not BEGINNING) so the label occupies the row width even though it is
        // created empty; otherwise GridLayout sizes it to its ~0-width empty preferred
        // size at open time and a message set later by setText(...) is clipped to nothing.
        tvdbV4ValidateStatus = new Label(generalGroup, SWT.NONE);
        GridData validateStatusData = new GridData(SWT.FILL, SWT.CENTER, true, false, 1, 1);
        // Excluded from layout while empty so it reserves no vertical gap; set
        // visible again by setTvdbV4ValidateStatus(...) when a result is shown.
        validateStatusData.exclude = true;
        tvdbV4ValidateStatus.setLayoutData(validateStatusData);
        ThemeManager.applyPalette(tvdbV4ValidateStatus, themePalette);

        tvdbV4ValidateButton.addListener(SWT.Selection, e -> validateTvdbV4KeyOnline());
        // The user editing the key invalidates any prior green/red validation tint.
        tvdbV4KeyText.addListener(SWT.Modify, e -> resetTvdbV4KeyValidationTint());
        providerCombo.addListener(SWT.Selection, e -> updateProviderControlsEnabled());

        // Remaining v4-only settings: title-language label + combo in the left
        // cell, Prefer-DVD checkbox in the right cell (aligned with the other
        // right-column checkboxes; combo aligned with the provider combo above).
        final Composite titleRow = createSubForm(generalGroup, 2, true);
        final Composite titleLangCell = createSubForm(titleRow, 2, false);
        Label titleLanguageLabel = new Label(titleLangCell, SWT.NONE);
        titleLanguageLabel.setText(TITLE_LANGUAGE_LABEL_TEXT);
        titleLanguageLabel.setToolTipText(TITLE_LANGUAGE_TOOLTIP);
        GridData titleLanguageLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        titleLanguageLabelData.widthHint = labelW;
        titleLanguageLabel.setLayoutData(titleLanguageLabelData);
        titleLanguageCombo = new Combo(titleLangCell, SWT.DROP_DOWN | SWT.READ_ONLY);
        GridData titleComboData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        titleComboData.widthHint = 140;
        titleLanguageCombo.setLayoutData(titleComboData);
        titleLanguageCombo.setToolTipText(TITLE_LANGUAGE_TOOLTIP);
        for (TitleLanguage t : TitleLanguage.values()) {
            titleLanguageCombo.add(t.toString());
        }
        ThemeManager.applyPalette(titleLanguageCombo, themePalette);

        preferDvdOrderCheckbox = createCheckbox(
            PREFER_DVD_ORDER_TEXT, PREFER_DVD_ORDER_TOOLTIP,
            prefs.isPreferDvdOrderIfPresent(), titleRow, GridData.BEGINNING, 1);

        // --- Application ---
        createSectionHeader("Application", generalGroup);
        final Composite appForm = createSectionContent(generalGroup, 3, false);
        Label themeLabel = new Label(appForm, SWT.NONE);
        themeLabel.setText(THEME_MODE_TEXT);
        themeLabel.setToolTipText(THEME_MODE_TOOLTIP);
        GridData themeLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        themeLabelData.widthHint = labelW;
        themeLabel.setLayoutData(themeLabelData);
        themeModeCombo = new Combo(appForm, SWT.DROP_DOWN | SWT.READ_ONLY);
        GridData themeComboData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false, 1, 1);
        themeComboData.widthHint = 140;
        themeModeCombo.setLayoutData(themeComboData);
        themeModeCombo.setToolTipText(THEME_MODE_TOOLTIP);
        for (ThemeMode mode : ThemeMode.values()) {
            themeModeCombo.add(mode.toString());
        }

        // Restart note shares the theme row (label + combo + note).
        Label themeRestartLabel = new Label(appForm, SWT.NONE);
        themeRestartLabel.setText(THEME_MODE_RESTART_NOTE);
        GridData themeRestartData = new GridData(SWT.BEGINNING, SWT.CENTER, true, false, 1, 1);
        themeRestartData.horizontalIndent = 12;
        themeRestartLabel.setLayoutData(themeRestartData);

        final Composite appChecks = createSubForm(generalGroup, 2, true);
        checkForUpdatesCheckbox = createCheckbox(
            CHECK_UPDATES_TEXT, CHECK_UPDATES_TOOLTIP,
            prefs.checkForUpdates(), appChecks, GridData.BEGINNING, 1);
    }

    private void initializeGeneralControls() {
        final boolean moveIsSelected = prefs.isMoveSelected();
        moveSelectedCheckbox.setSelection(moveIsSelected);
        toggleEnableControls(
            moveIsSelected,
            destDirText,
            destDirButton,
            seasonPrefixText,
            seasonPrefixLeadingZeroCheckbox
        );
        moveSelectedCheckbox.addSelectionListener(
            new SelectionAdapter() {
                @Override
                public void widgetSelected(SelectionEvent e) {
                    toggleEnableControls(
                        moveSelectedCheckbox.getSelection(),
                        destDirText,
                        destDirButton,
                        seasonPrefixText,
                        seasonPrefixLeadingZeroCheckbox
                    );
                }
            }
        );

        boolean renameIsSelected = prefs.isRenameSelected();
        renameSelectedCheckbox.setSelection(renameIsSelected);

        ThemeMode selectedTheme = prefs.getThemeMode();
        if (selectedTheme == null) {
            selectedTheme = ThemeMode.LIGHT;
        }
        int themeIndex = themeModeCombo.indexOf(selectedTheme.toString());
        if (themeIndex >= 0) {
            themeModeCombo.select(themeIndex);
        } else if (themeModeCombo.getItemCount() > 0) {
            themeModeCombo.select(0);
        }

        int provIdx = providerCombo.indexOf(prefs.getEpisodeDataProvider().toString());
        providerCombo.select(provIdx >= 0 ? provIdx : 0);

        int langIdx = titleLanguageCombo.indexOf(prefs.getTitleLanguage().toString());
        titleLanguageCombo.select(langIdx >= 0 ? langIdx : 0);

        updateProviderControlsEnabled();

        initializeSubtitleControls();
    }

    private void updateProviderControlsEnabled() {
        boolean v4 = EpisodeDataProviderType.TVDB_V4.toString()
            .equals(providerCombo.getText());
        tvdbV4KeyText.setEnabled(v4);
        tvdbV4ValidateButton.setEnabled(v4);
        // Ordering and title language only matter for a provider that honours
        // them; see EpisodeDataProviderType.supportsOrderingAndLanguage().
        EpisodeDataProviderType selected =
            EpisodeDataProviderType.fromString(providerCombo.getText());
        boolean orderingAndLanguage =
            selected != null && selected.supportsOrderingAndLanguage();
        titleLanguageCombo.setEnabled(orderingAndLanguage);
        preferDvdOrderCheckbox.setEnabled(orderingAndLanguage);
        // Switching providers makes any prior validation result stale.
        resetTvdbV4KeyValidationTint();
    }

    /**
     * Clears any green/red validation tint previously applied to the v4 API-key text
     * field, restoring it to the normal themed control background. Called when a new
     * validation starts, when the user edits the key text, and when the provider
     * selection changes -- any of which makes a prior validation result stale.
     *
     * <p>Only ever touches the widget's background; never allocates a new
     * {@link org.eclipse.swt.graphics.Color}. The two tint colours themselves are owned
     * and disposed by {@link #themePalette} (see {@link ThemePalette#dispose()}), the
     * same mechanism already used for every other themed colour in this dialog.
     */
    /**
     * Set the v4 validation status label's text and re-layout its row, so a message
     * set after the dialog was first laid out is not clipped (the label is created
     * empty). Mirrors the dynamic relayout in {@link #updateRenameFormatPreview()}.
     */
    /**
     * Update a Matching-tab hover-tip label, toggling its layout exclusion so an
     * empty label reserves no vertical space. Only relayouts on an empty/non-empty
     * transition, which is infrequent (most hovered rows have no message).
     */
    /**
     * Full per-row state of a Matching table row.
     *
     * Sorting moves row *contents* between the existing TableItems rather than
     * disposing and recreating them, because an in-flight validation callback
     * holds a direct TableItem reference; recreating rows would strand it and
     * leave the row showing the "validating" clock forever (which also blocks
     * Save). Every piece of per-row state therefore has to travel together.
     */
    private static final class MatchingRow {

        private final String[] cells;
        private final org.eclipse.swt.graphics.Image icon;
        private final Object dirty;
        private final Object message;
        private final Object token;

        private MatchingRow(final TableItem ti, final int columnCount) {
            cells = new String[columnCount];
            for (int i = 0; i < columnCount; i++) {
                cells[i] = ti.getText(i);
            }
            icon = ti.getImage(0);
            dirty = ti.getData(MATCHING_DIRTY_KEY);
            message = ti.getData(MATCHING_VALIDATION_MESSAGE_KEY);
            token = ti.getData(MATCHING_VALIDATE_TOKEN_KEY);
        }

        private void writeTo(final TableItem ti) {
            ti.setText(cells);
            ti.setImage(0, icon);
            ti.setData(MATCHING_DIRTY_KEY, dirty);
            ti.setData(MATCHING_VALIDATION_MESSAGE_KEY, message);
            ti.setData(MATCHING_VALIDATE_TOKEN_KEY, token);
        }
    }

    /**
     * @return true if any row of the given table is currently being validated
     */
    private boolean anyRowValidating(final Table table) {
        if (table == null || table.isDisposed()) {
            return false;
        }
        for (TableItem ti : table.getItems()) {
            if (ti.getImage(0) == MATCHING_ICON_VALIDATING) {
                return true;
            }
        }
        return false;
    }

    /**
     * Paint a Matching table's header to reflect whether sorting is currently
     * available. SWT colours the whole header row (there is no per-column
     * header colour), which suits us: sorting is disabled for the entire table
     * while any of its rows is validating.
     */
    private void updateMatchingHeaderState(final Table table) {
        if (table == null || table.isDisposed() || themePalette == null) {
            return;
        }
        final boolean disabled = anyRowValidating(table);
        table.setHeaderBackground(
            disabled
                ? themePalette.getTableHeaderDisabledBackground()
                : themePalette.getTableHeaderBackground()
        );
        table.setHeaderForeground(
            disabled
                ? themePalette.getTableHeaderDisabledForeground()
                : themePalette.getTableHeaderForeground()
        );
    }

    /** Refresh the sortable/disabled header styling of both Matching tables. */
    private void refreshMatchingHeaderStates() {
        updateMatchingHeaderState(overridesTable);
        updateMatchingHeaderState(disambiguationsTable);
    }

    /**
     * Make the given value columns sort their table when their header is
     * clicked. Clicks are ignored while the table has a row validating.
     */
    private void makeMatchingTableSortable(
        final Table table,
        final TableColumn... columns
    ) {
        for (final TableColumn column : columns) {
            column.addListener(SWT.Selection, e -> {
                if (anyRowValidating(table)) {
                    // Deliberately a no-op: the greyed header signals why.
                    return;
                }
                sortMatchingTable(table, column);
            });
        }
        updateMatchingHeaderState(table);
    }

    /**
     * Sort a Matching table by the given column, toggling direction when the
     * same column is clicked again.
     */
    private void sortMatchingTable(final Table table, final TableColumn column) {
        if (table == null || table.isDisposed()) {
            return;
        }
        final int columnIndex = table.indexOf(column);
        if (columnIndex < 0) {
            return;
        }

        boolean ascending = true;
        if (table.getSortColumn() == column) {
            ascending = table.getSortDirection() != SWT.UP;
        }

        final int columnCount = table.getColumnCount();
        final TableItem[] items = table.getItems();
        final List<MatchingRow> rows = new ArrayList<>(items.length);
        for (TableItem ti : items) {
            rows.add(new MatchingRow(ti, columnCount));
        }

        final Comparator<String[]> cellOrder = MatchingTableSorter.byColumn(
            columnIndex,
            ascending
        );
        rows.sort((a, b) -> cellOrder.compare(a.cells, b.cells));

        for (int i = 0; i < items.length; i++) {
            rows.get(i).writeTo(items[i]);
        }

        table.setSortColumn(column);
        table.setSortDirection(ascending ? SWT.UP : SWT.DOWN);
        // The selection index now refers to a different row; clearing it avoids
        // silently loading unrelated values into the edit fields.
        table.deselectAll();
    }

    /**
     * Fill a Matching table from saved preferences, ordered by key so the list
     * reads alphabetically when the dialog opens, and mark the key column as the
     * sorted one so the header shows the order that is actually on screen.
     *
     * Newly added entries still go to the top (see upsertMatchingRow), which
     * clears the sort indicator; they fall into alphabetical position the next
     * time the dialog is opened.
     *
     * @param table     the Matching table to fill
     * @param keyColumn the column holding the key, marked as the sort column
     * @param entries   saved key to value pairs
     */
    private void populateMatchingTable(
        final Table table,
        final TableColumn keyColumn,
        final Map<String, String> entries
    ) {
        if (table == null || entries == null) {
            return;
        }
        final List<String[]> rows = new ArrayList<>(entries.size());
        for (final Map.Entry<String, String> e : entries.entrySet()) {
            // Column 0 is the status icon column; values are columns 1 and 2.
            rows.add(new String[] { "", e.getKey(), e.getValue() });
        }
        // Exactly the ordering a header click produces, so opening the dialog and
        // clicking the heading agree with each other.
        rows.sort(
            MatchingTableSorter.byColumn(MatchingTableKeys.KEY_COLUMN, true)
        );

        for (final String[] cells : rows) {
            final TableItem ti = new TableItem(table, SWT.NONE);
            ti.setText(cells);
            ti.setImage(0, MATCHING_ICON_OK);
            ti.setData(MATCHING_DIRTY_KEY, Boolean.FALSE);
        }

        table.setSortColumn(keyColumn);
        table.setSortDirection(SWT.UP);
    }

    private void setMatchingHoverTip(final Label label, final String text) {
        if (label == null || label.isDisposed()) {
            return;
        }
        final String next = (text == null) ? "" : text;
        if (next.equals(label.getText())) {
            return;
        }
        label.setText(next);
        final boolean empty = next.isEmpty();
        if (label.getLayoutData() instanceof GridData gd && gd.exclude != empty) {
            gd.exclude = empty;
            label.setVisible(!empty);
            final Composite p = label.getParent();
            if (p != null && !p.isDisposed()) {
                p.layout(true, true);
            }
            // The labels are excluded from layout at pack() time, so the shell may
            // not have reserved room for a message. Grow (never shrink) so the
            // newly-shown tip is not clipped at the bottom.
            if (!empty && preferencesShell != null && !preferencesShell.isDisposed()) {
                final org.eclipse.swt.graphics.Point cur = preferencesShell.getSize();
                final org.eclipse.swt.graphics.Point need =
                    preferencesShell.computeSize(cur.x, SWT.DEFAULT);
                if (need.y > cur.y) {
                    preferencesShell.setSize(cur.x, need.y);
                }
            }
        }
    }

    private void setTvdbV4ValidateStatus(String text) {
        if (tvdbV4ValidateStatus == null || tvdbV4ValidateStatus.isDisposed()) {
            return;
        }
        tvdbV4ValidateStatus.setText(text);
        // The label is excluded from layout while empty (no reserved gap); include
        // it once there is a message to show.
        if (tvdbV4ValidateStatus.getLayoutData() instanceof GridData gd) {
            gd.exclude = (text == null || text.isEmpty());
        }
        Composite parent = tvdbV4ValidateStatus.getParent();
        if (parent != null && !parent.isDisposed()) {
            parent.layout(true);
        }
        // Grow the dialog height if the newly-shown status line would otherwise be
        // clipped; never shrink it.
        if (preferencesShell != null && !preferencesShell.isDisposed()) {
            org.eclipse.swt.graphics.Point cur = preferencesShell.getSize();
            org.eclipse.swt.graphics.Point need =
                preferencesShell.computeSize(cur.x, SWT.DEFAULT);
            if (need.y > cur.y) {
                preferencesShell.setSize(cur.x, need.y);
            }
        }
    }

    private void resetTvdbV4KeyValidationTint() {
        if (tvdbV4KeyText == null || tvdbV4KeyText.isDisposed()) {
            return;
        }
        if (themePalette != null) {
            tvdbV4KeyText.setBackground(themePalette.getControlBackground());
        } else {
            // Defensive fallback; themePalette is set before this dialog's controls
            // are created, so in practice this branch should not be reachable.
            tvdbV4KeyText.setBackground(null);
        }
    }

    /**
     * Wire the Subtitles section: pick the saved language in the combo, set
     * the initial enabled state of the indented children based on the master
     * checkbox, and install a live listener that toggles their enabled state
     * (and shows a one-shot warning when the user enables the merge feature
     * with no merge tools detected on PATH).
     */
    private void initializeSubtitleControls() {
        // Resolve the saved language code to a dropdown index. Falls back to
        // English (index 0) if the saved value isn't in the catalogue — this
        // is the spec's "forward compatibility" behaviour.
        String savedCode = prefs.getDefaultSubtitleLanguage();
        int initialIndex = 0;
        if (savedCode != null) {
            int idx = 0;
            for (Language lang : SubtitleLanguages.ALL) {
                if (lang.code3().equalsIgnoreCase(savedCode)) {
                    initialIndex = idx;
                    break;
                }
                idx++;
            }
        }
        if (subtitleLanguageCombo.getItemCount() > 0) {
            subtitleLanguageCombo.select(initialIndex);
        }

        final boolean mergeEnabled = mergeSubtitlesCheckbox.getSelection();
        subtitleLanguageCombo.setEnabled(mergeEnabled);
        deleteSubtitlesAfterMergeCheckbox.setEnabled(mergeEnabled);

        mergeSubtitlesCheckbox.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                final boolean nowOn = mergeSubtitlesCheckbox.getSelection();
                subtitleLanguageCombo.setEnabled(nowOn);
                deleteSubtitlesAfterMergeCheckbox.setEnabled(nowOn);

                // One-shot warning: only when the user is *enabling* the
                // feature AND no tool is available on PATH.
                if (nowOn && !subtitleNoToolWarningShown
                        && !new SubtitleMergeController().isAnyToolAvailable()) {
                    subtitleNoToolWarningShown = true;
                    MessageBox box = new MessageBox(
                        preferencesShell,
                        SWT.ICON_INFORMATION | SWT.OK
                    );
                    box.setText("Subtitle merge tools not found");
                    box.setMessage(
                        "Subtitle merging requires MP4Box (from GPAC, https://gpac.io) "
                            + "for MP4/M4V files and mkvmerge (from MKVToolNix, "
                            + "https://mkvtoolnix.org) for MKV files. Make sure at "
                            + "least one is on your PATH."
                            + System.lineSeparator()
                            + System.lineSeparator()
                            + "The setting is enabled regardless — files in "
                            + "unsupported formats will be skipped."
                    );
                    box.open();
                }
            }
        });
    }

    private void createGeneralTab() {
        final TabItem item = new TabItem(tabFolder, SWT.NULL);
        item.setText(GENERAL_LABEL);

        final Composite generalGroup = new Composite(tabFolder, SWT.NONE);

        // Single column of full-width sections; each section supplies its own
        // sub-grid (see populateGeneralTab / createSubForm / createSectionHeader).
        generalGroup.setLayout(new GridLayout(1, false));

        generalGroup.setLayoutData(
            new GridData(SWT.FILL, SWT.CENTER, true, true, 3, 1)
        );

        generalGroup.setToolTipText(GENERAL_TOOLTIP);
        ThemeManager.applyPalette(generalGroup, themePalette);

        populateGeneralTab(generalGroup);
        initializeGeneralControls();

        item.setControl(generalGroup);
    }

    // Light blue color for token pills (works in both light and dark modes)
    private static final int PILL_BG_RED = 200;
    private static final int PILL_BG_GREEN = 220;
    private static final int PILL_BG_BLUE = 255;

    // Darker blue for active/dragging border
    private static final int PILL_ACTIVE_RED = 100;
    private static final int PILL_ACTIVE_GREEN = 150;
    private static final int PILL_ACTIVE_BLUE = 220;

    private void createRenameTab() {
        TabItem item = new TabItem(tabFolder, SWT.NULL);
        item.setText(RENAMING_LABEL);

        Composite replacementGroup = new Composite(tabFolder, SWT.NONE);

        // Use 1-column layout so title is above tokens, format row below
        replacementGroup.setLayout(new GridLayout(1, false));

        replacementGroup.setLayoutData(
            new GridData(SWT.FILL, SWT.CENTER, true, true, 1, 1)
        );
        ThemeManager.applyPalette(replacementGroup, themePalette);

        // Title label above tokens
        Label renameTokensLabel = new Label(replacementGroup, SWT.NONE);
        renameTokensLabel.setText(RENAME_TOKEN_TEXT);
        renameTokensLabel.setToolTipText(RENAME_TOKEN_TOOLTIP);
        ThemeManager.applyPalette(renameTokensLabel, themePalette);

        // Container for pill-styled tokens (vertical stack, one per line)
        Composite tokensContainer = new Composite(replacementGroup, SWT.NONE);
        org.eclipse.swt.layout.RowLayout tokenLayout =
            new org.eclipse.swt.layout.RowLayout(SWT.VERTICAL);
        tokenLayout.spacing = 4;
        tokenLayout.marginTop = 4;
        tokenLayout.marginBottom = 8;
        tokensContainer.setLayout(tokenLayout);
        tokensContainer.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        ThemeManager.applyPalette(tokensContainer, themePalette);

        // Create pill-styled draggable token labels
        ReplacementToken[] tokens = {
            SHOW_NAME,
            SEASON_NUM,
            SEASON_NUM_LEADING_ZERO,
            EPISODE_NUM,
            EPISODE_NUM_LEADING_ZERO,
            EPISODE_TITLE,
            EPISODE_TITLE_NO_SPACES,
            EPISODE_RESOLUTION,
            DATE_DAY_NUM,
            DATE_DAY_NUMLZ,
            DATE_MONTH_NUM,
            DATE_MONTH_NUMLZ,
            DATE_YEAR_MIN,
            DATE_YEAR_FULL
        };

        for (ReplacementToken token : tokens) {
            createTokenPill(tokensContainer, token);
        }

        // Rename Format row (label + text field side by side)
        Composite formatRow = new Composite(replacementGroup, SWT.NONE);
        formatRow.setLayout(new GridLayout(2, false));
        formatRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        ThemeManager.applyPalette(formatRow, themePalette);

        Label episodeTitleLabel = new Label(formatRow, SWT.NONE);
        episodeTitleLabel.setText(RENAME_FORMAT_TEXT);
        episodeTitleLabel.setToolTipText(RENAME_FORMAT_TOOLTIP);
        ThemeManager.applyPalette(episodeTitleLabel, themePalette);

        replacementStringText = createText(
            prefs.getRenameReplacementString(),
            formatRow,
            true
        );

        createDropTarget(replacementStringText);

        // Preview row (label + preview text side by side)
        Composite previewRow = new Composite(replacementGroup, SWT.NONE);
        previewRow.setLayout(new GridLayout(2, false));
        previewRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        ThemeManager.applyPalette(previewRow, themePalette);

        Label previewLabel = new Label(previewRow, SWT.NONE);
        previewLabel.setText("Preview:");
        ThemeManager.applyPalette(previewLabel, themePalette);

        renameFormatPreviewLabel = new Label(previewRow, SWT.NONE);
        renameFormatPreviewLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        ThemeManager.applyPalette(renameFormatPreviewLabel, themePalette);

        // Update preview when format changes
        replacementStringText.addModifyListener(e -> updateRenameFormatPreview());

        // Initial preview
        updateRenameFormatPreview();

        item.setControl(replacementGroup);
    }

    // Rounded corner radius for token pills
    private static final int PILL_CORNER_RADIUS = 6; // 3px radius = 6px arc diameter
    private static final int PILL_PADDING_X = 8;
    private static final int PILL_PADDING_Y = 4;

    // Key for storing dragging state in widget data
    private static final String DRAGGING_KEY = "dragging";

    // Sample data for rename format preview
    private static final String PREVIEW_SHOW_NAME = "Rover";
    private static final int PREVIEW_SEASON = 2;
    private static final int PREVIEW_EPISODE = 5;
    private static final String PREVIEW_EPISODE_TITLE = "The Squirrels Episode";
    private static final String PREVIEW_RESOLUTION = "720p";
    private static final int PREVIEW_YEAR = 2009;
    private static final int PREVIEW_MONTH = 4;
    private static final int PREVIEW_DAY = 26;

    /**
     * Update the rename format preview label with sample data.
     */
    private void updateRenameFormatPreview() {
        if (renameFormatPreviewLabel == null || renameFormatPreviewLabel.isDisposed()) {
            return;
        }
        if (replacementStringText == null || replacementStringText.isDisposed()) {
            return;
        }

        String template = replacementStringText.getText();
        if (template == null) {
            template = "";
        }

        // Replace tokens with sample data (same order as EpisodeReplacementFormatter)
        String preview = template
            .replace(SEASON_NUM.getToken(), String.valueOf(PREVIEW_SEASON))
            .replace(SEASON_NUM_LEADING_ZERO.getToken(), String.format("%02d", PREVIEW_SEASON))
            .replace(EPISODE_NUM.getToken(), String.valueOf(PREVIEW_EPISODE))
            .replace(EPISODE_NUM_LEADING_ZERO.getToken(), String.format("%02d", PREVIEW_EPISODE))
            .replace(SHOW_NAME.getToken(), PREVIEW_SHOW_NAME)
            .replace(EPISODE_TITLE.getToken(), PREVIEW_EPISODE_TITLE)
            .replace(EPISODE_TITLE_NO_SPACES.getToken(), PREVIEW_EPISODE_TITLE.replace(' ', '.'))
            .replace(EPISODE_RESOLUTION.getToken(), PREVIEW_RESOLUTION)
            .replace(DATE_DAY_NUM.getToken(), String.valueOf(PREVIEW_DAY))
            .replace(DATE_DAY_NUMLZ.getToken(), String.format("%02d", PREVIEW_DAY))
            .replace(DATE_MONTH_NUM.getToken(), String.valueOf(PREVIEW_MONTH))
            .replace(DATE_MONTH_NUMLZ.getToken(), String.format("%02d", PREVIEW_MONTH))
            .replace(DATE_YEAR_FULL.getToken(), String.valueOf(PREVIEW_YEAR))
            .replace(DATE_YEAR_MIN.getToken(), String.valueOf(PREVIEW_YEAR % 100));

        // Sanitize for display (same as EpisodeReplacementFormatter does)
        preview = StringUtils.sanitiseTitle(preview);

        renameFormatPreviewLabel.setText(preview);

        // Request layout to accommodate changed text width
        Composite parent = renameFormatPreviewLabel.getParent();
        if (parent != null && !parent.isDisposed()) {
            parent.layout(true);
        }
    }

    /**
     * Create a pill-styled token label that can be dragged or clicked to insert.
     * Uses Canvas with custom painting for reliable background color on Windows.
     */
    private void createTokenPill(Composite parent, ReplacementToken token) {
        String text = token.toString();
        String tokenString = token.getToken();

        // Use Canvas for complete control over painting
        org.eclipse.swt.widgets.Canvas pill =
            new org.eclipse.swt.widgets.Canvas(parent, SWT.DOUBLE_BUFFERED);

        // Light blue color for background
        org.eclipse.swt.graphics.Color pillBg = new org.eclipse.swt.graphics.Color(
            parent.getDisplay(), PILL_BG_RED, PILL_BG_GREEN, PILL_BG_BLUE
        );
        // Darker blue for active/dragging border
        org.eclipse.swt.graphics.Color pillActive = new org.eclipse.swt.graphics.Color(
            parent.getDisplay(), PILL_ACTIVE_RED, PILL_ACTIVE_GREEN, PILL_ACTIVE_BLUE
        );
        pill.addDisposeListener(e -> {
            pillBg.dispose();
            pillActive.dispose();
        });

        // Initialize dragging state
        pill.setData(DRAGGING_KEY, Boolean.FALSE);

        // Calculate size based on text extent
        org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(pill);
        org.eclipse.swt.graphics.Point textSize = gc.textExtent(text);
        gc.dispose();

        int width = textSize.x + (PILL_PADDING_X * 2);
        int height = textSize.y + (PILL_PADDING_Y * 2);

        // Set size via RowData for RowLayout
        pill.setLayoutData(new org.eclipse.swt.layout.RowData(width, height));

        // Custom paint: rounded rectangle background + text
        pill.addPaintListener(e -> {
            org.eclipse.swt.graphics.Rectangle bounds = pill.getClientArea();
            e.gc.setAntialias(SWT.ON);

            boolean isDragging = Boolean.TRUE.equals(pill.getData(DRAGGING_KEY));

            // Fill rounded rectangle with light blue
            e.gc.setBackground(pillBg);
            e.gc.fillRoundRectangle(0, 0, bounds.width, bounds.height,
                PILL_CORNER_RADIUS, PILL_CORNER_RADIUS);

            // Draw border - darker blue when dragging, same as bg otherwise
            e.gc.setForeground(isDragging ? pillActive : pillBg);
            e.gc.drawRoundRectangle(0, 0, bounds.width - 1, bounds.height - 1,
                PILL_CORNER_RADIUS, PILL_CORNER_RADIUS);
            if (isDragging) {
                // Draw a second border for thickness
                e.gc.drawRoundRectangle(1, 1, bounds.width - 3, bounds.height - 3,
                    PILL_CORNER_RADIUS, PILL_CORNER_RADIUS);
            }

            // Draw text centered
            e.gc.setForeground(parent.getDisplay().getSystemColor(SWT.COLOR_BLACK));
            org.eclipse.swt.graphics.Point ts = e.gc.textExtent(text);
            int tx = (bounds.width - ts.x) / 2;
            int ty = (bounds.height - ts.y) / 2;
            e.gc.drawText(text, tx, ty, true);
        });

        pill.setCursor(parent.getDisplay().getSystemCursor(SWT.CURSOR_HAND));

        // Click to insert at caret position
        pill.addListener(SWT.MouseUp, event -> {
            if (replacementStringText != null && !replacementStringText.isDisposed()) {
                insertTokenAtCaret(tokenString);
            }
        });

        // Set up drag source for this pill with visual feedback
        createTokenDragSource(pill, tokenString);
    }

    /**
     * Insert token text at current caret position in replacementStringText.
     */
    private void insertTokenAtCaret(String tokenText) {
        replacementStringText.setFocus();
        org.eclipse.swt.graphics.Point sel = replacementStringText.getSelection();
        String current = replacementStringText.getText();
        if (current == null) {
            current = "";
        }

        int start = sel.x;
        int end = sel.y;
        if (start < 0) start = 0;
        if (end < start) end = start;
        if (start > current.length()) start = current.length();
        if (end > current.length()) end = current.length();

        String newValue = current.substring(0, start) + tokenText + current.substring(end);
        replacementStringText.setText(newValue);
        replacementStringText.setSelection(start + tokenText.length());
    }

    /**
     * Create a drag source for a single token pill/label with visual feedback.
     */
    private void createTokenDragSource(Control control, String tokenText) {
        Transfer[] types = new Transfer[] { TextTransfer.getInstance() };
        DragSource dragSource = new DragSource(control, DND_OPERATIONS);
        dragSource.setTransfer(types);
        dragSource.addDragListener(new DragSourceListener() {
            @Override
            public void dragStart(DragSourceEvent event) {
                event.doit = true;
                // Set dragging state and redraw for visual feedback
                control.setData(DRAGGING_KEY, Boolean.TRUE);
                control.redraw();
            }

            @Override
            public void dragSetData(DragSourceEvent event) {
                if (TextTransfer.getInstance().isSupportedType(event.dataType)) {
                    event.data = tokenText;
                }
            }

            @Override
            public void dragFinished(DragSourceEvent event) {
                // Clear dragging state and redraw
                control.setData(DRAGGING_KEY, Boolean.FALSE);
                control.redraw();
            }
        });
    }

    private void createOverridesTab() {
        TabItem item = new TabItem(tabFolder, SWT.NULL);
        item.setText("Matching");
        matchingTabItem = item;

        Composite overridesGroup = new Composite(tabFolder, SWT.NONE);
        overridesGroup.setLayout(new GridLayout(3, false));
        overridesGroup.setLayoutData(
            new GridData(SWT.FILL, SWT.CENTER, true, true, 3, 1)
        );
        ThemeManager.applyPalette(overridesGroup, themePalette);

        // --- Overrides section (Extracted show -> Replacement text) ---
        Label overridesHeader = new Label(overridesGroup, SWT.NONE);
        overridesHeader.setText(
            "Overrides (Extracted show \u2192 Replacement text)"
        );
        overridesHeader.setLayoutData(
            new GridData(SWT.BEGINNING, SWT.CENTER, true, false, 3, 1)
        );

        Label fromLabel = new Label(overridesGroup, SWT.NONE);
        fromLabel.setText("Extracted show");
        fromLabel.setToolTipText(
            "Case, dots, underscores and most punctuation are ignored. Example: stars"
        );

        overridesFromText = createText("", overridesGroup, false);
        new Label(overridesGroup, SWT.NONE); // spacer

        Label toLabel = new Label(overridesGroup, SWT.NONE);
        toLabel.setText("Replace with");
        toLabel.setToolTipText(
            "Replacement name used for TVDB search. Example: Stars (2024)"
        );

        overridesToText = createText("", overridesGroup, false);
        new Label(overridesGroup, SWT.NONE); // spacer

        // Force relayout/redraw when focus moves between fields; some SWT layouts
        // can temporarily miscompute sizes, causing the button row to appear hidden
        // until the next paint event (e.g., mouse hover).
        overridesFromText.addListener(SWT.FocusOut, e ->
            overridesGroup.layout(true, true)
        );
        overridesToText.addListener(SWT.FocusOut, e ->
            overridesGroup.layout(true, true)
        );

        Composite overrideButtons = new Composite(overridesGroup, SWT.NONE);
        overrideButtons.setLayout(new GridLayout(3, true));
        GridData overrideButtonsGridData = new GridData(
            SWT.FILL,
            SWT.CENTER,
            true,
            false,
            3,
            1
        );
        overrideButtonsGridData.minimumHeight = 35;
        overrideButtons.setLayoutData(overrideButtonsGridData);

        Button overrideAddButton = new Button(overrideButtons, SWT.PUSH);
        overrideAddButton.setText("Add / Update");
        GridData overrideAddGridData = new GridData(
            SWT.FILL,
            SWT.CENTER,
            true,
            false
        );
        overrideAddGridData.minimumWidth = 110;
        overrideAddGridData.heightHint = 30;
        overrideAddButton.setLayoutData(overrideAddGridData);
        overrideAddButton.addSelectionListener(
            new SelectionAdapter() {
                @Override
                public void widgetSelected(SelectionEvent event) {
                    String from = overridesFromText.getText().trim();
                    String to = overridesToText.getText().trim();
                    if (from.isEmpty() || to.isEmpty()) {
                        return;
                    }
                    int idx = upsertOverride(from, to);
                    overridesFromText.setText("");
                    overridesToText.setText("");

                    // Validate exactly the row that was added or updated: a new
                    // row goes to the top, so the old "last row" guess is wrong.
                    if (idx >= 0) {
                        validateMatchingRowOnline(
                            overridesTable,
                            idx,
                            MatchingRowType.OVERRIDE
                        );
                    }
                }
            }
        );

        Button overrideRemoveButton = new Button(overrideButtons, SWT.PUSH);
        overrideRemoveButton.setText("Remove");
        GridData overrideRemoveGridData = new GridData(
            SWT.FILL,
            SWT.CENTER,
            true,
            false
        );
        overrideRemoveGridData.minimumWidth = 90;
        overrideRemoveGridData.heightHint = 30;
        overrideRemoveButton.setLayoutData(overrideRemoveGridData);
        overrideRemoveButton.addSelectionListener(
            new SelectionAdapter() {
                @Override
                public void widgetSelected(SelectionEvent event) {
                    int idx = overridesTable.getSelectionIndex();
                    if (idx >= 0) {
                        overridesTable.remove(idx);
                        updateSaveEnabledFromMatchingValidation();
                    }
                }
            }
        );

        Button overrideClearButton = new Button(overrideButtons, SWT.PUSH);
        overrideClearButton.setText("Clear All");
        GridData overrideClearGridData = new GridData(
            SWT.FILL,
            SWT.CENTER,
            true,
            false
        );
        overrideClearGridData.minimumWidth = 90;
        overrideClearGridData.heightHint = 30;
        overrideClearButton.setLayoutData(overrideClearGridData);
        overrideClearButton.addSelectionListener(
            new SelectionAdapter() {
                @Override
                public void widgetSelected(SelectionEvent event) {
                    MessageBox box = new MessageBox(
                        preferencesShell,
                        SWT.ICON_WARNING | SWT.OK | SWT.CANCEL
                    );
                    box.setText("Clear All");
                    box.setMessage(
                        "Are you sure?\r\nThis will remove all entries."
                    );
                    if (box.open() == SWT.OK) {
                        overridesTable.removeAll();
                        updateSaveEnabledFromMatchingValidation();
                    }
                }
            }
        );

        overridesTable = new Table(
            overridesGroup,
            SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE
        );
        overridesTable.setHeaderVisible(true);
        overridesTable.setLinesVisible(false);
        GridData overridesTableData = new GridData(
            SWT.FILL,
            SWT.FILL,
            true,
            true,
            3,
            1
        );
        overridesTableData.minimumHeight = 110;
        overridesTableData.heightHint = 180;
        overridesTable.setLayoutData(overridesTableData);

        TableColumn oColStatus = new TableColumn(overridesTable, SWT.CENTER);
        oColStatus.setText("");

        TableColumn oColFrom = new TableColumn(overridesTable, SWT.LEFT);
        oColFrom.setText("Extracted show");
        TableColumn oColTo = new TableColumn(overridesTable, SWT.LEFT);
        oColTo.setText("Replace with");

        // Click either value header to sort; ignored while a row is validating.
        makeMatchingTableSortable(overridesTable, oColFrom, oColTo);

        // Populate from prefs, ordered by key so the list opens alphabetically.
        populateMatchingTable(
            overridesTable,
            oColFrom,
            prefs.getShowNameOverrides()
        );
        // Column sizing:
        // - Col 0 (status icon): fixed-ish width
        // - Cols 1 & 2: split the remaining width evenly so the table fills its bounds neatly
        final int statusColWidth = 28;
        oColStatus.setWidth(statusColWidth);

        overridesTable.addListener(SWT.Resize, e -> {
            if (overridesTable == null || overridesTable.isDisposed()) {
                return;
            }
            TableColumn[] cols = overridesTable.getColumns();
            if (cols == null || cols.length < 3) {
                return;
            }

            int clientWidth = overridesTable.getClientArea().width;
            if (clientWidth <= 0) {
                return;
            }

            cols[0].setWidth(statusColWidth);

            int remaining = clientWidth - cols[0].getWidth();
            if (remaining < 0) {
                remaining = 0;
            }

            int w = remaining / 2;
            cols[1].setWidth(w);
            cols[2].setWidth(remaining - w);
        });

        // Trigger an initial layout pass after population.
        overridesTable.notifyListeners(SWT.Resize, new Event());

        // Ensure the Save button enabled state is correct after initial table population.
        // (Matching validation can disable Save; we must recompute once the tables exist.)
        updateSaveEnabledFromMatchingValidation();

        // Validation message display for Overrides table (shown near this table).
        // Excluded from layout while empty (the common case) so it reserves no
        // vertical gap; setMatchingHoverTip re-includes it when a message appears.
        overridesHoverTipLabel = new Label(overridesGroup, SWT.WRAP);
        overridesHoverTipLabel.setText("");
        GridData overridesHoverTipData = new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1);
        overridesHoverTipData.exclude = true;
        overridesHoverTipLabel.setLayoutData(overridesHoverTipData);
        overridesHoverTipLabel.setVisible(false);

        // Clicking a row loads it into the edit fields for easy update
        // Note: column 0 is the status icon column; values are in columns 1 and 2.
        overridesTable.addListener(SWT.Selection, e -> {
            int idx = overridesTable.getSelectionIndex();
            if (idx >= 0) {
                TableItem ti = overridesTable.getItem(idx);
                overridesFromText.setText(ti.getText(1));
                overridesToText.setText(ti.getText(2));
            }
        });

        // Hover: show stored validation message near the Overrides table (best-effort).
        overridesTable.addListener(SWT.MouseMove, e -> {
            if (
                overridesHoverTipLabel == null ||
                overridesHoverTipLabel.isDisposed()
            ) {
                return;
            }
            // Hit-test the hovered row and show its validation message (best-effort).
            TableItem ti = overridesTable.getItem(
                new org.eclipse.swt.graphics.Point(e.x, e.y)
            );
            Object msgObj = (ti == null)
                ? null
                : ti.getData(MATCHING_VALIDATION_MESSAGE_KEY);
            String next = (msgObj == null) ? "" : msgObj.toString();

            // Only updates (and relayouts) when the message actually changes.
            setMatchingHoverTip(overridesHoverTipLabel, next);
        });

        // --- Disambiguations section (Query string -> Series ID) ---
        Label disambiguationsHeader = new Label(overridesGroup, SWT.NONE);
        disambiguationsHeader.setText(
            "Disambiguations (Query string \u2192 Series ID)"
        );
        disambiguationsHeader.setLayoutData(
            new GridData(SWT.BEGINNING, SWT.CENTER, true, false, 3, 1)
        );

        Label queryLabel = new Label(overridesGroup, SWT.NONE);
        queryLabel.setText("Query string");
        queryLabel.setToolTipText(
            "Provider query string (normalized). Example: solar drift"
        );

        disambiguationsQueryText = createText("", overridesGroup, false);
        new Label(overridesGroup, SWT.NONE); // spacer

        Label idLabel = new Label(overridesGroup, SWT.NONE);
        idLabel.setText("Series ID");
        idLabel.setToolTipText(
            "Provider series id (e.g., TVDB seriesid). Example: 361753"
        );

        disambiguationsIdText = createText("", overridesGroup, false);
        new Label(overridesGroup, SWT.NONE); // spacer

        disambiguationsQueryText.addListener(SWT.FocusOut, e ->
            overridesGroup.layout(true, true)
        );
        disambiguationsIdText.addListener(SWT.FocusOut, e ->
            overridesGroup.layout(true, true)
        );

        Composite disambiguationButtons = new Composite(
            overridesGroup,
            SWT.NONE
        );
        disambiguationButtons.setLayout(new GridLayout(3, true));
        GridData disambButtonsGridData = new GridData(
            SWT.FILL,
            SWT.CENTER,
            true,
            false,
            3,
            1
        );
        disambButtonsGridData.minimumHeight = 35;
        disambiguationButtons.setLayoutData(disambButtonsGridData);

        Button disambAddButton = new Button(disambiguationButtons, SWT.PUSH);
        disambAddButton.setText("Add / Update");
        GridData disambAddGridData = new GridData(
            SWT.FILL,
            SWT.CENTER,
            true,
            false
        );
        disambAddGridData.minimumWidth = 110;
        disambAddGridData.heightHint = 30;
        disambAddButton.setLayoutData(disambAddGridData);
        disambAddButton.addSelectionListener(
            new SelectionAdapter() {
                @Override
                public void widgetSelected(SelectionEvent event) {
                    String q = disambiguationsQueryText.getText().trim();
                    String id = disambiguationsIdText.getText().trim();
                    if (q.isEmpty() || id.isEmpty()) {
                        return;
                    }
                    int idx = upsertDisambiguation(q, id);
                    disambiguationsQueryText.setText("");
                    disambiguationsIdText.setText("");

                    // Validate exactly the row that was added or updated: a new
                    // row goes to the top, so the old "last row" guess is wrong.
                    if (idx >= 0) {
                        validateMatchingRowOnline(
                            disambiguationsTable,
                            idx,
                            MatchingRowType.DISAMBIGUATION
                        );
                    }
                }
            }
        );

        Button disambRemoveButton = new Button(disambiguationButtons, SWT.PUSH);
        disambRemoveButton.setText("Remove");
        GridData disambRemoveGridData = new GridData(
            SWT.FILL,
            SWT.CENTER,
            true,
            false
        );
        disambRemoveGridData.minimumWidth = 90;
        disambRemoveGridData.heightHint = 30;
        disambRemoveButton.setLayoutData(disambRemoveGridData);
        disambRemoveButton.addSelectionListener(
            new SelectionAdapter() {
                @Override
                public void widgetSelected(SelectionEvent event) {
                    int idx = disambiguationsTable.getSelectionIndex();
                    if (idx >= 0) {
                        disambiguationsTable.remove(idx);
                        updateSaveEnabledFromMatchingValidation();
                    }
                }
            }
        );

        Button disambClearButton = new Button(disambiguationButtons, SWT.PUSH);
        disambClearButton.setText("Clear All");
        GridData disambClearGridData = new GridData(
            SWT.FILL,
            SWT.CENTER,
            true,
            false
        );
        disambClearGridData.minimumWidth = 90;
        disambClearGridData.heightHint = 30;
        disambClearButton.setLayoutData(disambClearGridData);
        disambClearButton.addSelectionListener(
            new SelectionAdapter() {
                @Override
                public void widgetSelected(SelectionEvent event) {
                    MessageBox box = new MessageBox(
                        preferencesShell,
                        SWT.ICON_WARNING | SWT.OK | SWT.CANCEL
                    );
                    box.setText("Clear All");
                    box.setMessage(
                        "Are you sure?\r\nThis will remove all entries."
                    );
                    if (box.open() == SWT.OK) {
                        disambiguationsTable.removeAll();
                        updateSaveEnabledFromMatchingValidation();
                    }
                }
            }
        );

        disambiguationsTable = new Table(
            overridesGroup,
            SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE
        );
        disambiguationsTable.setHeaderVisible(true);
        disambiguationsTable.setLinesVisible(false);
        GridData disambiguationsTableData = new GridData(
            SWT.FILL,
            SWT.FILL,
            true,
            true,
            3,
            1
        );
        disambiguationsTableData.minimumHeight = 110;
        disambiguationsTableData.heightHint = 180;
        disambiguationsTable.setLayoutData(disambiguationsTableData);

        TableColumn dColStatus = new TableColumn(
            disambiguationsTable,
            SWT.CENTER
        );
        dColStatus.setText("");

        TableColumn dColQuery = new TableColumn(disambiguationsTable, SWT.LEFT);
        dColQuery.setText("Query string");
        TableColumn dColId = new TableColumn(disambiguationsTable, SWT.LEFT);
        dColId.setText("Series ID");

        // Click either value header to sort; ignored while a row is validating.
        makeMatchingTableSortable(disambiguationsTable, dColQuery, dColId);

        // Populate from prefs, ordered by key so the list opens alphabetically.
        populateMatchingTable(
            disambiguationsTable,
            dColQuery,
            prefs.getShowDisambiguationOverrides()
        );
        // Column sizing:
        // - Col 0 (status icon): fixed-ish width
        // - Cols 1 & 2: split the remaining width evenly so the table fills its bounds neatly
        final int statusColWidth2 = 28;
        dColStatus.setWidth(statusColWidth2);

        disambiguationsTable.addListener(SWT.Resize, e -> {
            if (
                disambiguationsTable == null ||
                disambiguationsTable.isDisposed()
            ) {
                return;
            }
            TableColumn[] cols = disambiguationsTable.getColumns();
            if (cols == null || cols.length < 3) {
                return;
            }

            int clientWidth = disambiguationsTable.getClientArea().width;
            if (clientWidth <= 0) {
                return;
            }

            cols[0].setWidth(statusColWidth2);

            int remaining = clientWidth - cols[0].getWidth();
            if (remaining < 0) {
                remaining = 0;
            }

            int w = remaining / 2;
            cols[1].setWidth(w);
            cols[2].setWidth(remaining - w);
        });

        // Trigger an initial layout pass after population.
        disambiguationsTable.notifyListeners(SWT.Resize, new Event());

        // Ensure the Save button enabled state is correct after initial table population.
        updateSaveEnabledFromMatchingValidation();

        // Validation message display for Disambiguations table (shown near this table).
        // Excluded from layout while empty so it reserves no vertical gap beneath
        // the section; setMatchingHoverTip re-includes it when a message appears.
        disambiguationsHoverTipLabel = new Label(overridesGroup, SWT.WRAP);
        disambiguationsHoverTipLabel.setText("");
        GridData disambiguationsHoverTipData = new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1);
        disambiguationsHoverTipData.exclude = true;
        disambiguationsHoverTipLabel.setLayoutData(disambiguationsHoverTipData);
        disambiguationsHoverTipLabel.setVisible(false);

        disambiguationsTable.addListener(SWT.Selection, e -> {
            int idx = disambiguationsTable.getSelectionIndex();
            if (idx >= 0) {
                TableItem ti = disambiguationsTable.getItem(idx);
                // Note: column 0 is the status icon column; values are in columns 1 and 2.
                disambiguationsQueryText.setText(ti.getText(1));
                disambiguationsIdText.setText(ti.getText(2));
            }
        });

        // Hover: show stored validation message near the Disambiguations table (best-effort).
        disambiguationsTable.addListener(SWT.MouseMove, e -> {
            if (
                disambiguationsHoverTipLabel == null ||
                disambiguationsHoverTipLabel.isDisposed()
            ) {
                return;
            }
            // Hit-test the hovered row and show its validation message (best-effort).
            TableItem ti = disambiguationsTable.getItem(
                new org.eclipse.swt.graphics.Point(e.x, e.y)
            );
            Object msgObj = (ti == null)
                ? null
                : ti.getData(MATCHING_VALIDATION_MESSAGE_KEY);
            String next = (msgObj == null) ? "" : msgObj.toString();

            // Only updates (and relayouts) when the message actually changes.
            setMatchingHoverTip(disambiguationsHoverTipLabel, next);
        });

        item.setControl(overridesGroup);
    }

    private int upsertOverride(String from, String to) {
        return upsertMatchingRow(overridesTable, from, to);
    }

    private int upsertDisambiguation(String queryString, String seriesId) {
        return upsertMatchingRow(disambiguationsTable, queryString, seriesId);
    }

    /**
     * Add or update a row in one of the Matching tables.
     *
     * A row the user has explicitly selected is the edit target, whatever its
     * key. Otherwise a row with the same key is updated in place, and a
     * genuinely new entry is inserted at the top, so the user can see what they
     * just added without scrolling a long list.
     *
     * @param table the Matching table to modify
     * @param key   the row's key (extracted show name, or provider query string)
     * @param value the replacement text, or series id
     * @return index of the row added or updated, or -1 if there is no table
     */
    private int upsertMatchingRow(
        final Table table,
        final String key,
        final String value
    ) {
        if (table == null || table.isDisposed()) {
            return -1;
        }
        // Column 0 is the status icon column; the values live in columns 1 and 2.
        final String[] cells = { "", key, value };

        final int selected = table.getSelectionIndex();
        if (selected >= 0) {
            table.getItem(selected).setText(cells);
            return selected;
        }

        final int existing = MatchingTableKeys.indexOfKey(rowCells(table), key);
        if (existing >= 0) {
            table.getItem(existing).setText(cells);
            return existing;
        }

        // New entries go to the top to be visible; a column sort would
        // contradict that order, so drop the sort along with it.
        table.setSortColumn(null);
        table.setSortDirection(SWT.NONE);
        new TableItem(table, SWT.NONE, 0).setText(cells);
        return 0;
    }

    /** Snapshot a Matching table's cell values, in table order. */
    private static List<String[]> rowCells(final Table table) {
        final int columns = table.getColumnCount();
        final List<String[]> rows = new ArrayList<>(table.getItemCount());
        for (final TableItem ti : table.getItems()) {
            final String[] cells = new String[columns];
            for (int c = 0; c < columns; c++) {
                cells[c] = ti.getText(c);
            }
            rows.add(cells);
        }
        return rows;
    }

    private void createDropTarget(final Text targetText) {
        Transfer[] types = new Transfer[] { TextTransfer.getInstance() };
        DropTarget dropTarget = new DropTarget(targetText, DND_OPERATIONS);
        dropTarget.setTransfer(types);
        dropTarget.addDropListener(
            new PreferencesDropTargetListener(targetText)
        );
    }

    private void createActionButtonGroup() {
        Composite bottomButtonsComposite = new Composite(
            preferencesShell,
            SWT.FILL
        );
        bottomButtonsComposite.setLayout(new GridLayout(2, false));
        ThemeManager.applyPalette(bottomButtonsComposite, themePalette);

        bottomButtonsComposite.setLayoutData(
            new GridData(SWT.FILL, SWT.CENTER, true, true, 2, 1)
        );

        Button cancelButton = new Button(bottomButtonsComposite, SWT.PUSH);
        GridData cancelButtonGridData = new GridData(
            GridData.BEGINNING,
            GridData.CENTER,
            false,
            false
        );
        cancelButtonGridData.minimumWidth = 150;
        cancelButtonGridData.widthHint = 150;
        cancelButton.setLayoutData(cancelButtonGridData);
        cancelButton.setText(CANCEL_LABEL);
        cancelButton.addSelectionListener(
            new SelectionAdapter() {
                @Override
                public void widgetSelected(SelectionEvent event) {
                    preferencesShell.close();
                }
            }
        );

        saveButton = new Button(bottomButtonsComposite, SWT.PUSH);
        GridData saveButtonGridData = new GridData(
            GridData.END,
            GridData.CENTER,
            false,
            false
        );
        saveButtonGridData.minimumWidth = 150;
        saveButtonGridData.widthHint = 150;
        saveButton.setLayoutData(saveButtonGridData);
        saveButton.setText(SAVE_LABEL);
        saveButton.setFocus();
        saveButton.addSelectionListener(
            new SelectionAdapter() {
                @Override
                public void widgetSelected(SelectionEvent event) {
                    boolean saved = savePreferences();
                    if (saved) {
                        preferencesShell.close();
                    }
                }
            }
        );

        // Set the OK button as the default, so
        // user can press Enter to save
        preferencesShell.setDefaultButton(saveButton);
    }

    /**
     * Save the preferences to the xml file
     */
    private boolean savePreferences() {
        // Block save if there are invalid/incomplete dirty matching rows.
        if (!matchingIsSaveable()) {
            return false;
        }
        // Validate the move destination BEFORE committing it into UserPreferences.
        // This prevents the main window (ResultsTable) from reacting to preference changes
        // and showing a second error popup while the Preferences dialog is still open.
        final boolean moveSelected = moveSelectedCheckbox.getSelection();
        final String destDirTextValue = destDirText.getText();

        if (moveSelected) {
            final Path destPath;
            try {
                destPath = Paths.get(destDirTextValue);
            } catch (RuntimeException ex) {
                MessageBox box = new MessageBox(
                    preferencesShell,
                    SWT.ICON_ERROR | SWT.OK
                );
                box.setText(ERROR_LABEL);
                box.setMessage(
                    CANT_CREATE_DEST +
                        ": '" +
                        destDirTextValue +
                        "'. " +
                        MOVE_NOT_POSSIBLE
                );
                box.open();

                if (destDirText != null && !destDirText.isDisposed()) {
                    destDirText.setFocus();
                    destDirText.selectAll();
                }
                return false;
            }

            if (!FileUtilities.checkForCreatableDirectory(destPath)) {
                MessageBox box = new MessageBox(
                    preferencesShell,
                    SWT.ICON_ERROR | SWT.OK
                );
                box.setText(ERROR_LABEL);
                box.setMessage(
                    CANT_CREATE_DEST +
                        ": '" +
                        destDirTextValue +
                        "'. " +
                        MOVE_NOT_POSSIBLE
                );
                box.open();

                if (destDirText != null && !destDirText.isDisposed()) {
                    destDirText.setFocus();
                    destDirText.selectAll();
                }
                return false;
            }
        }

        // Update the preferences object from the UI control values
        prefs.setSeasonPrefix(seasonPrefixString);
        prefs.setSeasonPrefixLeadingZero(
            seasonPrefixLeadingZeroCheckbox.getSelection()
        );
        prefs.setRenameReplacementString(replacementStringText.getText());
        prefs.setIgnoreKeywords(ignoreWordsText.getText());
        prefs.setCheckForUpdates(checkForUpdatesCheckbox.getSelection());
        prefs.setRecursivelyAddFolders(recurseFoldersCheckbox.getSelection());
        prefs.setRemoveEmptiedDirectories(rmdirEmptyCheckbox.getSelection());
        prefs.setDeleteRowAfterMove(deleteRowsCheckbox.getSelection());
        prefs.setAlwaysOverwriteDestination(
            overwriteDestinationCheckbox.getSelection()
        );
        prefs.setCleanupDuplicateVideoFiles(
            cleanupDuplicatesCheckbox.getSelection()
        );
        prefs.setTagVideoMetadata(
            tagVideoMetadataCheckbox.getSelection()
        );

        // Subtitle merge settings.
        prefs.setMergeSubtitles(mergeSubtitlesCheckbox.getSelection());
        int selectedLangIdx = subtitleLanguageCombo.getSelectionIndex();
        if (selectedLangIdx < 0 || selectedLangIdx >= SubtitleLanguages.ALL.size()) {
            selectedLangIdx = 0;
        }
        prefs.setDefaultSubtitleLanguage(
            SubtitleLanguages.ALL.get(selectedLangIdx).code3()
        );
        prefs.setDeleteSubtitlesAfterMerge(
            deleteSubtitlesAfterMergeCheckbox.getSelection()
        );

        // Default is preserve; checkbox is the inverse ("set to now").
        if (setMtimeToNowCheckbox != null) {
            prefs.setPreserveFileModificationTime(
                !setMtimeToNowCheckbox.getSelection()
            );
        }

        // Commit move settings only after validation succeeded
        prefs.setDestinationDirectory(destDirTextValue);
        prefs.setMoveSelected(moveSelected);

        prefs.setRenameSelected(renameSelectedCheckbox.getSelection());

        prefs.setPreferDvdOrderIfPresent(preferDvdOrderCheckbox.getSelection());

        ThemeMode selectedTheme = ThemeMode.fromString(
            themeModeCombo.getText()
        );
        if (selectedTheme == null) {
            selectedTheme = ThemeMode.LIGHT;
        }
        prefs.setThemeMode(selectedTheme);

        EpisodeDataProviderType provider =
            EpisodeDataProviderType.fromString(providerCombo.getText());
        prefs.setEpisodeDataProvider(
            provider == null ? EpisodeDataProviderType.TVMAZE : provider);
        prefs.setTvdbV4ApiKey(tvdbV4KeyText.getText());

        TitleLanguage titleLang = TitleLanguage.fromString(titleLanguageCombo.getText());
        prefs.setTitleLanguage(titleLang == null ? TitleLanguage.ENGLISH : titleLang);

        if (moviesTab != null) {
            moviesTab.save(prefs);
        }

        // Show name overrides (exact match, case-insensitive)
        // Note: column 0 is the status icon column; values are in columns 1 and 2.
        Map<String, String> overrides = new LinkedHashMap<>();
        if (overridesTable != null && !overridesTable.isDisposed()) {
            for (TableItem ti : overridesTable.getItems()) {
                String from = ti.getText(1).trim();
                String to = ti.getText(2).trim();
                if (!from.isEmpty() && !to.isEmpty()) {
                    overrides.put(from, to);
                }
            }
        }

        // Show disambiguations (query string -> series id)
        // Note: column 0 is the status icon column; values are in columns 1 and 2.
        Map<String, String> disambiguations = new LinkedHashMap<>();
        if (
            disambiguationsTable != null && !disambiguationsTable.isDisposed()
        ) {
            for (TableItem ti : disambiguationsTable.getItems()) {
                String from = ti.getText(1).trim();
                String to = ti.getText(2).trim();
                if (!from.isEmpty() && !to.isEmpty()) {
                    disambiguations.put(from, to);
                }
            }
        }
        // Apply both Matching maps together so a single preference-change event
        // fires after both are current (a per-map event would re-match against a
        // half-updated state), and only when something actually changed.
        prefs.setMatchingOverrides(overrides, disambiguations);

        UserPreferences.store(prefs);
        return true;
    }

    private boolean matchingIsSaveable() {
        // Save gating (Matching tab):
        // - Block save if any dirty row is invalid/incomplete/validating
        // - Otherwise allow save (even if there are zero dirty rows), so a user can still
        //   save other preference changes without being blocked by Matching validation.
        //
        // Note: The Save button's enabled state must be recomputed after each validation
        // transition and after add/remove operations.
        return !hasInvalidDirtyMatchingRows();
    }

    private void updateSaveEnabledFromMatchingValidation() {
        refreshMatchingHeaderStates();
        if (saveButton == null || saveButton.isDisposed()) {
            return;
        }

        saveButton.setEnabled(matchingIsSaveable());
    }

    private boolean hasInvalidDirtyMatchingRows() {
        return (
            hasInvalidDirtyMatchingRows(overridesTable) ||
            hasInvalidDirtyMatchingRows(disambiguationsTable)
        );
    }

    private boolean hasInvalidDirtyMatchingRows(final Table table) {
        if (table == null || table.isDisposed()) {
            return false;
        }
        for (TableItem ti : table.getItems()) {
            boolean dirty = Boolean.TRUE.equals(ti.getData(MATCHING_DIRTY_KEY));
            if (!dirty) {
                continue;
            }
            String status = safeCell(ti, 0).trim();
            org.eclipse.swt.graphics.Image img = ti.getImage(0);

            // Dirty rows must be validated; block save for blank/incomplete or if still validating/error.
            //
            // Column 0 text is intentionally kept blank for OK/ERROR states (we show an icon instead).
            // Therefore, empty status text is only a blocker if the row is not explicitly OK yet.
            if (MATCHING_STATUS_INCOMPLETE.equals(status)) {
                return true;
            }

            if (img == MATCHING_ICON_VALIDATING) {
                return true;
            }
            if (img == MATCHING_ICON_ERROR) {
                return true;
            }

            if (status.isEmpty() && img != MATCHING_ICON_OK) {
                return true;
            }
        }
        return false;
    }

    private enum MatchingRowType {
        OVERRIDE,
        DISAMBIGUATION,
    }

    private void validateMatchingRowOnline(
        final Table table,
        final int idx,
        final MatchingRowType type
    ) {
        if (table == null || table.isDisposed()) {
            return;
        }
        if (idx < 0 || idx >= table.getItemCount()) {
            return;
        }
        final TableItem ti = table.getItem(idx);

        // Mark dirty + assign token to ignore stale validation results.
        ti.setData(MATCHING_DIRTY_KEY, Boolean.TRUE);
        final long token = ++matchingValidationSeq;
        ti.setData(MATCHING_VALIDATE_TOKEN_KEY, Long.valueOf(token));

        // Column 0 is the status icon column; real key/value are columns 1 and 2.
        final String key = safeCell(ti, 1).trim();
        final String val = safeCell(ti, 2).trim();

        if (key.isEmpty() || val.isEmpty()) {
            ti.setText(0, MATCHING_STATUS_INCOMPLETE);
            ti.setImage(0, MATCHING_ICON_ERROR);
            updateSaveEnabledFromMatchingValidation();
            return;
        }

        // Show validating state immediately and start animation.
        setRowValidating(table, ti, token);
        updateSaveEnabledFromMatchingValidation();

        // Run provider checks off the UI thread (daemon so it won't block shutdown).
        Thread validateThread = new Thread(
            () -> {
                ValidationResult result;
                try {
                    result = validateViaProvider(type, key, val);
                } catch (Exception ex) {
                    logger.log(
                        Level.INFO,
                        "Matching validation failed (exception): type=" +
                            type +
                            ", key=" +
                            key,
                        ex
                    );
                    result = ValidationResult.invalid(
                        "Cannot validate (provider error)"
                    );
                }

                final ValidationResult finalResult = result;

                Display display = (preferencesShell != null)
                    ? preferencesShell.getDisplay()
                    : Display.getDefault();

                if (display == null || display.isDisposed()) {
                    return;
                }

                display.asyncExec(() -> {
                    if (table.isDisposed() || ti.isDisposed()) {
                        return;
                    }
                    Object tokObj = ti.getData(MATCHING_VALIDATE_TOKEN_KEY);
                    if (!(tokObj instanceof Long)) {
                        return;
                    }
                    long currentToken = ((Long) tokObj).longValue();
                    if (currentToken != token) {
                        // stale result; ignore
                        return;
                    }

                    if (finalResult.valid) {
                        ti.setText(0, "");
                        ti.setImage(0, MATCHING_ICON_OK);
                    } else {
                        ti.setText(0, "");
                        ti.setImage(0, MATCHING_ICON_ERROR);
                    }

                    // Store the validation message for tooltip rendering.
                    String msg = finalResult.message;
                    if (msg == null) {
                        msg = "";
                    }
                    ti.setData(MATCHING_VALIDATION_MESSAGE_KEY, msg);

                    // TableItem does not support tooltips; PreferencesDialog uses a shared tooltip label
                    // that is updated on hover (see Matching tab hover listener).
                    updateSaveEnabledFromMatchingValidation();
                });
            },
            "tvrenamer-matching-validate"
        );
        validateThread.setDaemon(true);
        validateThread.start();
    }

    private void validateTvdbV4KeyOnline() {
        // A new validation run makes any prior green/red tint stale.
        resetTvdbV4KeyValidationTint();
        final String key = tvdbV4KeyText.getText().trim();
        if (key.isEmpty()) {
            setTvdbV4ValidateStatus("Enter an API key first.");
            return;
        }
        setTvdbV4ValidateStatus("Validating…");
        Thread th = new Thread(() -> {
            boolean ok;
            String msg;
            try {
                TvdbV4Client c = new TvdbV4Client(new JdkHttpTransport(), () -> key);
                // A successful search implies login succeeded.
                c.searchSeriesJson("test");
                ok = true;
                msg = "API key is valid.";
            } catch (Exception ex) {
                ok = false;
                msg = "Validation failed: " + ex.getMessage();
            }
            final boolean fOk = ok;
            final String fMsg = msg;
            Display display = (preferencesShell != null)
                ? preferencesShell.getDisplay() : Display.getDefault();
            if (display == null || display.isDisposed()) {
                return;
            }
            display.asyncExec(() -> {
                if (tvdbV4ValidateStatus.isDisposed()) {
                    return;
                }
                setTvdbV4ValidateStatus((fOk ? "✓ " : "✗ ") + fMsg);
                // Additive at-a-glance cue: tint the key field itself. Only ever
                // reuses the pre-created, theme-appropriate Colors owned by
                // themePalette -- never allocates a new Color here.
                if (!tvdbV4KeyText.isDisposed() && themePalette != null) {
                    tvdbV4KeyText.setBackground(
                        fOk
                            ? themePalette.getValidationSuccessBackground()
                            : themePalette.getValidationErrorBackground()
                    );
                }
            });
        }, "tvrenamer-v4-validate");
        th.setDaemon(true);
        th.start();
    }

    private static final class ValidationResult {

        final boolean valid;
        final String message;

        private ValidationResult(boolean valid, String message) {
            this.valid = valid;
            this.message = (message == null) ? "" : message;
        }

        static ValidationResult ok(String msg) {
            return new ValidationResult(true, msg);
        }

        static ValidationResult invalid(String msg) {
            return new ValidationResult(false, msg);
        }
    }

    private ValidationResult validateViaProvider(
        final MatchingRowType type,
        final String key,
        final String val
    ) {
        if (type == MatchingRowType.DISAMBIGUATION) {
            // key=query string, val=series id
            String queryString = key;
            String seriesId = val;

            ShowName sn = ShowName.mapShowName(queryString);
            try {
                TvdbProviders.current().getShowOptions(sn, seriesId);
            } catch (Exception e) {
                return ValidationResult.invalid(
                    "Cannot validate (provider unavailable)"
                );
            }

            java.util.List<ShowOption> options = sn.getShowOptions();
            if (options == null || options.isEmpty()) {
                return ValidationResult.invalid("No matches");
            }

            for (ShowOption opt : options) {
                if (opt != null && seriesId.equals(opt.getIdString())) {
                    return ValidationResult.ok("Pinned match is valid");
                }
            }
            return ValidationResult.invalid("ID not found in results");
        }

        // OVERRIDE: key=extracted show, val=replacement text
        String replacementText = val;

        // Pragmatic semantics: treat replacementText as the "extracted name" input to selection.
        // Simulate pipeline: replacementText -> query string -> provider options -> selection decision.
        String queryString = StringUtils.makeQueryString(replacementText);

        ShowName sn = ShowName.mapShowName(replacementText);
        String pinnedId = prefs.resolveDisambiguatedSeriesId(queryString);
        try {
            TvdbProviders.current().getShowOptions(sn, pinnedId);
        } catch (Exception e) {
            return ValidationResult.invalid(
                "Cannot validate (provider unavailable)"
            );
        }

        java.util.List<ShowOption> options = sn.getShowOptions();
        if (options == null || options.isEmpty()) {
            return ValidationResult.invalid("No matches");
        }

        ShowSelectionEvaluator.Decision decision =
            ShowSelectionEvaluator.evaluate(replacementText, options, pinnedId);

        if (decision.isResolved()) {
            String msg = decision.getMessage();
            if (msg == null || msg.isBlank()) {
                msg = "Resolves";
            }
            return ValidationResult.ok(msg);
        }
        if (decision.isNotFound()) {
            return ValidationResult.invalid(decision.getMessage());
        }
        // Ambiguous: runtime would prompt.
        return ValidationResult.invalid(decision.getMessage());
    }

    private void setRowValidating(
        final Table table,
        final TableItem ti,
        final long token
    ) {
        if (table.isDisposed() || ti.isDisposed()) {
            return;
        }
        // initial label
        ti.setText(0, "");
        ti.setImage(0, MATCHING_ICON_VALIDATING);
        // This row is now validating, so sorting is unavailable: grey the header.
        updateMatchingHeaderState(table);

        Display display = table.getDisplay();
        display.timerExec(
            200,
            new Runnable() {
                @Override
                public void run() {
                    if (table.isDisposed() || ti.isDisposed()) {
                        return;
                    }
                    Object tokObj = ti.getData(MATCHING_VALIDATE_TOKEN_KEY);
                    if (!(tokObj instanceof Long)) {
                        return;
                    }
                    long currentToken = ((Long) tokObj).longValue();
                    if (currentToken != token) {
                        return; // replaced/stale
                    }

                    // Stop animating once validation completes (icon no longer "clock").
                    org.eclipse.swt.graphics.Image img = ti.getImage(0);
                    if (img != MATCHING_ICON_VALIDATING) {
                        return;
                    }

                    // Keep clock icon; re-schedule to continue while validating.
                    display.timerExec(200, this);
                }
            }
        );
    }

    private static String safeCell(final TableItem ti, final int col) {
        if (ti == null) {
            return "";
        }
        try {
            String s = ti.getText(col);
            return (s == null) ? "" : s;
        } catch (RuntimeException e) {
            return "";
        }
    }

    /**
     * Creates and opens the preferences dialog, and runs the event loop.
     *
     */
    public void open() {
        // Create the dialog window

        preferencesShell = new Shell(parent, getStyle());

        preferencesShell.setText(PREFERENCES_LABEL);

        themePalette = ThemeManager.createPalette(
            preferencesShell.getDisplay()
        );
        ThemeManager.applyPalette(preferencesShell, themePalette);

        // Add the contents of the dialog window

        createContents();

        // Apply initial state if the dialog was opened with pre-filled data.
        if (openOnMatchingTab && matchingTabItem != null) {
            tabFolder.setSelection(matchingTabItem);
        }
        if (initialOverrideFromText != null
                && !initialOverrideFromText.isEmpty()
                && overridesFromText != null) {
            overridesFromText.setText(initialOverrideFromText);
            if (overridesToText != null) {
                if (initialOverrideToText != null
                        && !initialOverrideToText.isEmpty()) {
                    // Selected, so typing replaces it; arrow keys edit it.
                    overridesToText.setText(initialOverrideToText);
                    overridesToText.selectAll();
                }
                overridesToText.setFocus();
            }
        }
        if (initialDisambiguationQueryText != null
                && !initialDisambiguationQueryText.isEmpty()
                && disambiguationsQueryText != null) {
            disambiguationsQueryText.setText(initialDisambiguationQueryText);
        }

        preferencesShell.pack();

        // Widen the dialog a little so the General tab's two-column sections have
        // room to sit side-by-side; only grow, never shrink below the packed size.
        final org.eclipse.swt.graphics.Point packed = preferencesShell.getSize();
        final int minWidth = 680;
        if (packed.x < minWidth) {
            preferencesShell.setSize(minWidth, packed.y);
        }

        // Center over the parent (main window) so it doesn't appear in an OS-random place.
        // Zero offset for exact centering; clamped to parent's monitor work area.
        DialogPositioning.positionDialog(preferencesShell, parent, 0, 0);

        preferencesShell.open();
        DialogHelper.runModalLoop(preferencesShell);
    }

    /**
     * Opens the preferences dialog on the Matching tab, optionally
     * pre-filling its two key fields, so the user sees what TVRenamer
     * extracted and searched for.  Focus goes to "Replace with", ready to
     * type an override.
     *
     * @param overrideFromText
     *     if non-empty, pre-fills the Overrides "Extracted show" field
     * @param overrideToText
     *     if non-empty, pre-fills (selected) the Overrides "Replace with" field
     * @param disambiguationQueryText
     *     if non-empty, pre-fills the Disambiguations "Query string" field
     */
    public void openMatchingTab(
        final String overrideFromText,
        final String overrideToText,
        final String disambiguationQueryText
    ) {
        this.openOnMatchingTab = true;
        this.initialOverrideFromText = overrideFromText;
        this.initialOverrideToText = overrideToText;
        this.initialDisambiguationQueryText = disambiguationQueryText;
        open();
    }

    /**
     * PreferencesDialog constructor
     *
     * @param parent
     *            the parent {@link Shell}
     */
    public PreferencesDialog(final Shell parent) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        this.parent = parent;
        statusLabel = new StatusLabel();
    }
}
