package org.tvrenamer.view;

import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DragSource;
import org.eclipse.swt.dnd.DragSourceEvent;
import org.eclipse.swt.dnd.DragSourceListener;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.dnd.DropTargetAdapter;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;

/**
 * Pill-styled rename tokens for the Preferences dialog. Clicking a pill
 * inserts its token at the caret of a target text field; dragging it drops
 * the token where the mouse is. Used for both the TV and the movie rename
 * formats, each bound to its own field.
 */
final class TokenPills {

    private static final int DND_OPERATIONS = DND.DROP_MOVE;

    // Light blue background (readable in both light and dark themes) and a
    // darker blue border while dragging.
    private static final int[] PILL_BG = { 200, 220, 255 };
    private static final int[] PILL_ACTIVE = { 100, 150, 220 };
    private static final int PILL_CORNER_RADIUS = 6;
    private static final int PILL_PADDING_X = 8;
    private static final int PILL_PADDING_Y = 4;

    // Widget data key for the "being dragged" state of a pill.
    private static final String DRAGGING_KEY = "tvrenamer.pill.dragging";

    private TokenPills() {}

    /**
     * Create a container whose pills flow left to right and wrap.
     *
     * @param parent a composite with a GridLayout
     * @param wrapWidth width at which pills wrap to the next line; this is
     *     also the container's preferred width, so the dialog is not sized to
     *     fit every pill on one line
     */
    static Composite createContainer(Composite parent, int wrapWidth) {
        Composite c = new Composite(parent, SWT.NONE);
        RowLayout layout = new RowLayout(SWT.HORIZONTAL);
        layout.wrap = true;
        layout.spacing = 4;
        layout.marginLeft = 0;
        layout.marginTop = 4;
        layout.marginBottom = 4;
        c.setLayout(layout);
        GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        gd.widthHint = wrapWidth;
        c.setLayoutData(gd);
        return c;
    }

    /**
     * Add one pill to a container made by {@link #createContainer}.
     *
     * @param label text shown on the pill
     * @param token text inserted into {@code target}
     * @param target the format field the token goes into
     */
    static void add(Composite container, String label, String token, Text target) {
        Canvas pill = new Canvas(container, SWT.DOUBLE_BUFFERED);
        Color bg = new Color(container.getDisplay(), PILL_BG[0], PILL_BG[1], PILL_BG[2]);
        Color active = new Color(container.getDisplay(),
            PILL_ACTIVE[0], PILL_ACTIVE[1], PILL_ACTIVE[2]);
        pill.addDisposeListener(e -> {
            bg.dispose();
            active.dispose();
        });
        pill.setData(DRAGGING_KEY, Boolean.FALSE);
        pill.setToolTipText("Click or drag to insert " + token);

        GC gc = new GC(pill);
        Point textSize = gc.textExtent(label);
        gc.dispose();
        pill.setLayoutData(new RowData(
            textSize.x + PILL_PADDING_X * 2, textSize.y + PILL_PADDING_Y * 2));

        pill.addPaintListener(e -> {
            Rectangle b = pill.getClientArea();
            e.gc.setAntialias(SWT.ON);
            boolean dragging = Boolean.TRUE.equals(pill.getData(DRAGGING_KEY));
            e.gc.setBackground(bg);
            e.gc.fillRoundRectangle(0, 0, b.width, b.height,
                PILL_CORNER_RADIUS, PILL_CORNER_RADIUS);
            e.gc.setForeground(dragging ? active : bg);
            e.gc.drawRoundRectangle(0, 0, b.width - 1, b.height - 1,
                PILL_CORNER_RADIUS, PILL_CORNER_RADIUS);
            if (dragging) {
                e.gc.drawRoundRectangle(1, 1, b.width - 3, b.height - 3,
                    PILL_CORNER_RADIUS, PILL_CORNER_RADIUS);
            }
            e.gc.setForeground(pill.getDisplay().getSystemColor(SWT.COLOR_BLACK));
            Point ts = e.gc.textExtent(label);
            e.gc.drawText(label, (b.width - ts.x) / 2, (b.height - ts.y) / 2, true);
        });

        pill.setCursor(pill.getDisplay().getSystemCursor(SWT.CURSOR_HAND));
        pill.addListener(SWT.MouseUp, e -> {
            if (!target.isDisposed() && target.isEnabled()) {
                insertAtCaret(target, token);
            }
        });
        addDragSource(pill, token);
    }

    /** Let tokens dragged from any pill be dropped into {@code target}. */
    static void makeDropTarget(Text target) {
        DropTarget dropTarget = new DropTarget(target, DND_OPERATIONS);
        dropTarget.setTransfer(new Transfer[] { TextTransfer.getInstance() });
        dropTarget.addDropListener(new DropTargetAdapter() {
            @Override
            public void dragOver(DropTargetEvent event) {
                // Move the caret under the mouse so the user sees where the
                // token will land.
                Point p = target.toControl(new Point(event.x, event.y));
                target.setFocus();
                target.setSelection(offsetAt(target, p.x));
            }

            @Override
            public void drop(DropTargetEvent event) {
                if (event.data instanceof String data) {
                    insertAtCaret(target, data);
                }
            }
        });
    }

    /** Replace the selection (or insert at the caret) with {@code text}. */
    static void insertAtCaret(Text target, String text) {
        target.setFocus();
        String current = target.getText();
        Point sel = target.getSelection();
        int start = Math.max(0, Math.min(sel.x, current.length()));
        int end = Math.max(start, Math.min(sel.y, current.length()));
        target.setText(current.substring(0, start) + text + current.substring(end));
        target.setSelection(start + text.length());
    }

    /**
     * Estimate the character offset under x. SWT Text has no hit test, so
     * this divides by the average character width.
     */
    private static int offsetAt(Text text, int x) {
        String content = text.getText();
        if (content.isEmpty()) {
            return 0;
        }
        GC gc = new GC(text);
        try {
            int avg = (int) gc.getFontMetrics().getAverageCharacterWidth();
            if (avg <= 0) {
                avg = 8;
            }
            // About 4px of internal padding on the left of the field.
            int offset = Math.max(0, x - 4) / avg;
            return Math.min(offset, content.length());
        } finally {
            gc.dispose();
        }
    }

    private static void addDragSource(Canvas pill, String token) {
        DragSource source = new DragSource(pill, DND_OPERATIONS);
        source.setTransfer(new Transfer[] { TextTransfer.getInstance() });
        source.addDragListener(new DragSourceListener() {
            @Override
            public void dragStart(DragSourceEvent event) {
                pill.setData(DRAGGING_KEY, Boolean.TRUE);
                pill.redraw();
            }

            @Override
            public void dragSetData(DragSourceEvent event) {
                if (TextTransfer.getInstance().isSupportedType(event.dataType)) {
                    event.data = token;
                }
            }

            @Override
            public void dragFinished(DragSourceEvent event) {
                pill.setData(DRAGGING_KEY, Boolean.FALSE);
                pill.redraw();
            }
        });
    }
}
