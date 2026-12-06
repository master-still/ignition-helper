package community.ignitionhelper;

import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;

/**
 * A code editor in the Designer, whichever kind it is. Ignition 8.3 uses two:
 * - JIDE's {@code com.jidesoft.editor.CodeEditor} for Script Library scripts
 *   (Ignition's {@code CodeEditorFactory$DisposableCodeEditor}), a JComponent, not a text component;
 * - RSyntaxTextArea for other script editors (event scripts, the script console, ...).
 * Everything else in the module works through this class, so both behave the same.
 */
abstract class Code {
    final JComponent comp;

    private Code(JComponent comp) {
        this.comp = comp;
    }

    abstract String text();

    abstract int caret();

    /** Move the caret (and scroll it into view). */
    abstract void caret(int offset);

    abstract int selectionStart();

    abstract int selectionEnd();

    /** Select [start, end] with the caret at end (start == end: just move the caret). */
    abstract void select(int start, int end);

    abstract boolean editable();

    /** Python/Jython code (the only kind the function list and the tabs/spaces guard apply to). */
    abstract boolean python();

    abstract Document document();

    /** Group the edits between these two into one undo step. */
    abstract void beginEdit();

    abstract void endEdit();

    /** Screen point at the left of the caret, just below its line (where a peek goes), or null. */
    abstract java.awt.Point belowCaretOnScreen();

    /**
     * Paint something of our own whenever the editor paints its highlights (under the text), in
     * the editor's coordinates: a highlight whose painter ignores its range. Returns a handle for
     * removeOverlay, or null if the editor has no highlighter.
     */
    abstract Object addOverlay(java.util.function.Consumer<java.awt.Graphics> painter);

    abstract void removeOverlay(Object handle);

    /** The caret rectangle at offset, in the same coordinates as the overlay, or null. */
    abstract java.awt.Rectangle rectAt(int offset);

    abstract java.awt.Color selectionColor();

    abstract java.awt.Color caretColor();

    void focus() {
        comp.requestFocusInWindow();
    }

    /** The code editor c is, or is inside (the focus can sit on a child of the JIDE editor). */
    static Code of(Component c) {
        if (c == null) return null;
        if (c instanceof RSyntaxTextArea) return new Rsta((RSyntaxTextArea) c);
        if (c instanceof com.jidesoft.editor.CodeEditor) return new Jide((com.jidesoft.editor.CodeEditor) c);
        Component j = SwingUtilities.getAncestorOfClass(com.jidesoft.editor.CodeEditor.class, c);
        if (j != null) return new Jide((com.jidesoft.editor.CodeEditor) j);
        Component r = SwingUtilities.getAncestorOfClass(RSyntaxTextArea.class, c);
        return r != null ? new Rsta((RSyntaxTextArea) r) : null;
    }

    /** The code editor with the keyboard focus, or null. */
    static Code focused() {
        return of(KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner());
    }

    static boolean isCode(Component c) {
        return c instanceof RSyntaxTextArea || c instanceof com.jidesoft.editor.CodeEditor;
    }

    /** The first editable code editor under c (showingOnly: skip what isn't on screen). */
    static Code find(Component c, boolean showingOnly) {
        Code[] found = {null};
        Ui.walk(c, showingOnly, 40, x -> {
            if (!isCode(x)) return false;
            Code code = of(x);
            if (!code.editable()) return false;
            found[0] = code;
            return true;
        });
        return found[0];
    }

    /** Every code editor under c, also inside tabs that aren't showing. */
    static List<Code> all(Component c) {
        List<Code> out = new ArrayList<>();
        Ui.walk(c, false, 60, x -> {
            if (isCode(x)) out.add(of(x));
            return false;
        });
        return out;
    }

    /** Offset of the first character of line (0-based) in text. */
    static int lineStart(String text, int line) {
        int off = 0;
        for (int i = 0; i < line; i++) {
            int nl = text.indexOf('\n', off);
            if (nl < 0) return text.length();
            off = nl + 1;
        }
        return off;
    }

    /** Replace [start, start+length) with s in the document. */
    void replace(int start, int length, String s) throws BadLocationException {
        Document doc = document();
        doc.remove(start, length);
        doc.insertString(start, s, null);
    }

    private static boolean pythonName(String s) {
        if (s == null) return false;
        s = s.toLowerCase(Locale.ROOT);
        return s.contains("python") || s.contains("jython");
    }

    private static final class Rsta extends Code {
        private final RSyntaxTextArea a;

        Rsta(RSyntaxTextArea a) {
            super(a);
            this.a = a;
        }

        @Override String text() { return a.getText(); }
        @Override int caret() { return a.getCaretPosition(); }
        @Override void caret(int offset) { a.setCaretPosition(Math.max(0, Math.min(offset, a.getDocument().getLength()))); }
        @Override int selectionStart() { return a.getSelectionStart(); }
        @Override int selectionEnd() { return a.getSelectionEnd(); }

        @Override
        void select(int start, int end) {
            int n = a.getDocument().getLength();
            a.setCaretPosition(Math.max(0, Math.min(start, n)));
            a.moveCaretPosition(Math.max(0, Math.min(end, n)));
        }

        @Override boolean editable() { return a.isEditable(); }
        @Override boolean python() { return pythonName(a.getSyntaxEditingStyle()); }
        @Override Document document() { return a.getDocument(); }

        @Override
        java.awt.Point belowCaretOnScreen() {
            try {
                java.awt.geom.Rectangle2D r = a.modelToView2D(a.getCaretPosition());
                if (r == null || !a.isShowing()) return null;
                java.awt.Point p = new java.awt.Point((int) r.getX(), (int) (r.getY() + r.getHeight()));
                SwingUtilities.convertPointToScreen(p, a);
                return p;
            } catch (BadLocationException ex) {
                return null;
            }
        }

        @Override
        Object addOverlay(java.util.function.Consumer<java.awt.Graphics> painter) {
            try {
                return a.getHighlighter().addHighlight(0, 0, (g, p0, p1, bounds, c) -> painter.accept(g));
            } catch (BadLocationException | RuntimeException ex) {
                return null;
            }
        }

        @Override
        void removeOverlay(Object handle) {
            if (handle != null) a.getHighlighter().removeHighlight(handle);
            a.repaint();
        }

        @Override
        java.awt.Rectangle rectAt(int offset) {
            try {
                java.awt.geom.Rectangle2D r = a.modelToView2D(offset);
                return r == null ? null : r.getBounds();
            } catch (BadLocationException ex) {
                return null;
            }
        }

        @Override java.awt.Color selectionColor() { return a.getSelectionColor(); }
        @Override java.awt.Color caretColor() { return a.getCaretColor(); }

        @Override void beginEdit() { a.beginAtomicEdit(); }
        @Override void endEdit() { a.endAtomicEdit(); }
    }

    private static final class Jide extends Code {
        private final com.jidesoft.editor.CodeEditor e;

        Jide(com.jidesoft.editor.CodeEditor e) {
            super(e);
            this.e = e;
        }

        @Override String text() { return e.getText(); }
        @Override int caret() { return e.getCaretPosition(); }

        @Override
        void caret(int offset) {
            e.setCaretPosition(Math.max(0, Math.min(offset, e.getDocument().getLength())));
            e.scrollToCaret();
        }

        @Override int selectionStart() { return e.getSelectionStart(); }
        @Override int selectionEnd() { return e.getSelectionEnd(); }

        @Override
        void select(int start, int end) {
            int n = e.getDocument().getLength();
            start = Math.max(0, Math.min(start, n));
            end = Math.max(0, Math.min(end, n));
            if (start == end) e.setCaretPosition(end);
            else e.select(start, end);
            e.scrollToCaret();
        }

        @Override boolean editable() { return e.isEditable(); }

        /**
         * JIDE names its syntax by token marker (PythonTokenMarker). If there is none, it's the
         * Script Library's editor all the same: treat it as Python.
         */
        @Override
        boolean python() {
            Object tm = e.getTokenMarker();
            return tm == null || pythonName(tm.getClass().getName());
        }

        @Override Document document() { return e.getDocument(); }

        @Override
        java.awt.Point belowCaretOnScreen() {
            if (!e.isShowing()) return null;
            java.awt.Point p = e.getCaretLocationOnScreen();   // top-left of the caret
            if (p == null) return null;
            return new java.awt.Point(p.x, p.y + e.getLineHeight());
        }

        @Override
        Object addOverlay(java.util.function.Consumer<java.awt.Graphics> painter) {
            com.jidesoft.editor.highlight.Highlighter h = e.getHighlighter();
            if (h == null) return null;
            try {
                return h.addHighlight(0, 0, (g, p0, p1, bounds, ed) -> painter.accept(g));
            } catch (BadLocationException | RuntimeException ex) {
                return null;
            }
        }

        @Override
        void removeOverlay(Object handle) {
            com.jidesoft.editor.highlight.Highlighter h = e.getHighlighter();
            if (handle != null && h != null) h.removeHighlight(handle);
            e.repaint();
        }

        @Override
        java.awt.Rectangle rectAt(int offset) {
            try {
                return e.modelToView(offset);
            } catch (BadLocationException | RuntimeException ex) {
                return null;
            }
        }

        @Override java.awt.Color selectionColor() { return e.getSelectionColor(); }
        @Override java.awt.Color caretColor() { return e.getCaretColor(); }

        @Override void beginEdit() { e.getDocument().beginCompoundEdit(); }
        @Override void endEdit() { e.getDocument().endCompoundEdit(); }
    }
}
