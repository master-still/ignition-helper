package community.ignitionhelper;

import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.AWTEventListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;

import community.ignitionhelper.MultiCursor.Sel;

/**
 * Ctrl+D (the usual code-editor key; also Ctrl+Shift+D) and Ctrl+F2 / Ctrl+Shift+L: several cursors in one code editor. The
 * editor itself only has one caret, so that one is the main cursor (the newest), and the others
 * are kept here and painted as an overlay (selection and caret bar). While it's on, typing,
 * Backspace, Delete, Left/Right and Ctrl+V are done here at every cursor, as one undo step per
 * key. Esc, a click, leaving the editor, any other key or a change made some other way ends it
 * (that key then works as usual, on the main cursor only).
 */
final class MultiEdit {
    private static final int MODS = InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK
            | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK | InputEvent.ALT_GRAPH_DOWN_MASK;

    private static MultiEdit current;

    private final Code code;
    private final String needle;
    private final boolean wholeWord;
    private List<Sel> sels;
    private Object overlay;
    private boolean applying;
    private final DocumentListener docListener;
    private final AWTEventListener mouseListener;
    private final PropertyChangeListener focusListener;

    private MultiEdit(Code code, String needle, boolean wholeWord, List<Sel> sels) {
        this.code = code;
        this.needle = needle;
        this.wholeWord = wholeWord;
        this.sels = new ArrayList<>(sels);
        docListener = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { changed(); }
            @Override public void removeUpdate(DocumentEvent e) { changed(); }
            @Override public void changedUpdate(DocumentEvent e) { }
        };
        mouseListener = ev -> {
            if (ev.getID() == MouseEvent.MOUSE_PRESSED) stop();
        };
        focusListener = ev -> {
            Object f = ev.getNewValue();
            if (f instanceof Component && !inEditor((Component) f)) stop();
        };
    }

    static boolean active() {
        return current != null;
    }

    static void stop() {
        MultiEdit m = current;
        if (m == null) return;
        current = null;
        m.code.document().removeDocumentListener(m.docListener);
        Toolkit.getDefaultToolkit().removeAWTEventListener(m.mouseListener);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener("focusOwner", m.focusListener);
        m.code.removeOverlay(m.overlay);
    }

    private static MultiEdit start(Code code, String needle, boolean wholeWord, List<Sel> sels) {
        stop();
        MultiEdit m = new MultiEdit(code, needle, wholeWord, sels);
        current = m;
        m.overlay = code.addOverlay(m::paint);
        code.document().addDocumentListener(m.docListener);
        Toolkit.getDefaultToolkit().addAWTEventListener(m.mouseListener, AWTEvent.MOUSE_EVENT_MASK);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("focusOwner", m.focusListener);
        return m;
    }

    /** Ctrl+D: select the word, then add the next match of it as a cursor on each press. */
    static void addNext(Code code) {
        String text = code.text();
        MultiEdit m = current;
        if (m != null && !(m.code.comp == code.comp && m.unchanged(text))) {
            stop();
            m = null;
        }
        if (m == null) {
            int s = code.selectionStart(), e = code.selectionEnd();
            if (s == e) {
                // first press without a selection: just select the word, as code editors do
                int[] w = MultiCursor.wordAt(text, s);
                if (w == null) return;
                code.select(w[0], w[1]);
                start(code, text.substring(w[0], w[1]), true, List.of(new Sel(w[0], w[1])));
                return;
            }
            m = start(code, text.substring(s, e), false, List.of(new Sel(s, e)));
        }
        int at = MultiCursor.next(text, m.needle, m.main().end(), m.wholeWord, m.sels);
        if (at < 0) {
            Toast.show(SwingUtilities.getWindowAncestor(code.comp),
                    "All " + m.sels.size() + " occurrences of \"" + m.needle + "\" are selected");
            return;
        }
        m.sels.add(new Sel(at, at + m.needle.length()));
        m.showMain();
    }

    /** A snippet's place that's used more than once: a cursor on each (the last is the main one). */
    static void select(Code code, List<Sel> sels) {
        if (sels.isEmpty()) return;
        Sel main = sels.get(sels.size() - 1);
        MultiEdit m = start(code, code.text().substring(main.start(), main.end()), false, sels);
        m.showMain();
    }

    /** Ctrl+Shift+L or Ctrl+F2: a cursor on every match of the selection (or the word at the caret). */
    static void selectAll(Code code) {
        stop();
        String text = code.text();
        int s = code.selectionStart(), e = code.selectionEnd();
        boolean whole = s == e;
        if (whole) {
            int[] w = MultiCursor.wordAt(text, s);
            if (w == null) return;
            s = w[0];
            e = w[1];
        }
        String needle = text.substring(s, e);
        List<Sel> sels = new ArrayList<>();
        Sel mainSel = null;
        for (int at : MultiCursor.all(text, needle, whole)) {
            Sel sel = new Sel(at, at + needle.length());
            if (at == s) mainSel = sel;
            else sels.add(sel);
        }
        if (mainSel == null) mainSel = new Sel(s, e);
        sels.add(mainSel);   // the one at the caret stays the main cursor
        MultiEdit m = start(code, needle, whole, sels);
        m.showMain();
        Toast.show(SwingUtilities.getWindowAncestor(code.comp),
                sels.size() + " occurrences of \"" + needle + "\": type to change them all, Esc to stop");
    }

    /**
     * A key while it's on. True if done here (consume it). False lets it through: either it's
     * for the editor or Keys anyway (Shift, letters' KEY_PRESSED, the occurrence keys, Ctrl+C), or it
     * ended the mode first.
     */
    static boolean key(KeyEvent e) {
        MultiEdit m = current;
        if (m == null) return false;
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focus == null || !m.inEditor(focus)) {
            stop();
            return false;
        }
        int mods = e.getModifiersEx() & MODS;
        boolean ctrlAlt = (mods & (InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK))
                == (InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK);   // AltGr types characters
        boolean command = (mods & (InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0 && !ctrlAlt;

        if (e.getID() == KeyEvent.KEY_TYPED) {
            char c = e.getKeyChar();
            if (c < 32 || c == 127) return true;   // the typed half of Backspace, Ctrl+V, ... handled on press
            if (command) return false;
            return m.edit(MultiCursor.type(m.code.text(), m.sels, String.valueOf(c)));
        }

        int k = e.getKeyCode();
        switch (k) {
            case KeyEvent.VK_SHIFT: case KeyEvent.VK_CONTROL: case KeyEvent.VK_ALT: case KeyEvent.VK_META:
            case KeyEvent.VK_ALT_GRAPH: case KeyEvent.VK_CAPS_LOCK:
                return false;
            default:
        }
        if (!m.mainIsEditorSelection()) {   // the caret moved some other way
            stop();
            return false;
        }
        if (mods == 0) {
            switch (k) {
                case KeyEvent.VK_ESCAPE: stop(); return true;   // keeps the main cursor, as code editors do
                case KeyEvent.VK_BACK_SPACE: return m.edit(MultiCursor.backspace(m.code.text(), m.sels));
                case KeyEvent.VK_DELETE: return m.edit(MultiCursor.delete(m.code.text(), m.sels));
                case KeyEvent.VK_LEFT: return m.edit(MultiCursor.move(m.code.text(), m.sels, -1));
                case KeyEvent.VK_RIGHT: return m.edit(MultiCursor.move(m.code.text(), m.sels, 1));
                default:
            }
        }
        // the add next / all occurrences keys (whichever they are now): Keys does these
        String action = ShortcutSettings.current().actionFor(k, mods);
        if (Shortcuts.OCC_NEXT.equals(action) || Shortcuts.OCC_ALL.equals(action)) return false;
        if (mods == InputEvent.CTRL_DOWN_MASK && k == KeyEvent.VK_C) return false;          // copies the main one
        if (mods == InputEvent.CTRL_DOWN_MASK && k == KeyEvent.VK_V) return m.paste();
        char c = e.getKeyChar();
        if (!command && c != KeyEvent.CHAR_UNDEFINED && c >= 32 && c != 127) return false;  // its KEY_TYPED follows
        stop();
        return false;
    }

    private boolean paste() {
        String s;
        try {
            s = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
        } catch (Exception ex) {
            return true;   // nothing to paste
        }
        if (s == null || s.isEmpty()) return true;
        return edit(MultiCursor.type(code.text(), sels, s.replace("\r\n", "\n").replace('\r', '\n')));
    }

    /** Make the edits as one undo step and move the cursors; null (cursors would clash) ends it. */
    private boolean edit(MultiCursor.Result r) {
        if (r == null) {
            stop();
            return false;
        }
        Document doc = code.document();
        applying = true;
        code.beginEdit();
        try {
            for (int i = r.edits.size() - 1; i >= 0; i--) {
                MultiCursor.Edit ed = r.edits.get(i);
                if (ed.remove > 0) doc.remove(ed.offset, ed.remove);
                if (!ed.insert.isEmpty()) doc.insertString(ed.offset, ed.insert, null);
            }
        } catch (BadLocationException ex) {
            throw new IllegalStateException("multi-cursor edit: " + ex.getMessage(), ex);
        } finally {
            code.endEdit();
            applying = false;
        }
        sels = new ArrayList<>(r.sels);
        showMain();
        return true;
    }

    private void changed() {
        if (!applying) SwingUtilities.invokeLater(() -> {
            if (current == this && !applying) stop();
        });
    }

    private Sel main() {
        return sels.get(sels.size() - 1);
    }

    private void showMain() {
        Sel m = main();
        code.select(m.anchor, m.caret);
        code.comp.repaint();
    }

    private boolean mainIsEditorSelection() {
        Sel m = main();
        return code.selectionStart() == m.start() && code.selectionEnd() == m.end();
    }

    /** Every cursor still selects exactly the text it was made for, and the main one is the editor's. */
    private boolean unchanged(String text) {
        for (Sel s : sels)
            if (s.end() > text.length() || !text.substring(s.start(), s.end()).equals(needle)) return false;
        return mainIsEditorSelection();
    }

    private boolean inEditor(Component c) {
        return c == code.comp || SwingUtilities.isDescendingFrom(c, code.comp);
    }

    /** The other cursors: their selection, then a caret bar. The main one the editor paints. */
    private void paint(Graphics g) {
        if (current != this) return;
        Color selColor = code.selectionColor();
        Color caretColor = code.caretColor();
        for (int i = 0; i < sels.size() - 1; i++) {
            Sel s = sels.get(i);
            if (!s.empty() && selColor != null) {
                g.setColor(selColor);
                fillRange(g, s.start(), s.end());
            }
            Rectangle r = code.rectAt(s.caret);
            if (r != null) {
                g.setColor(caretColor != null ? caretColor : Color.BLACK);
                g.fillRect(r.x, r.y, 2, r.height);
            }
        }
    }

    private void fillRange(Graphics g, int start, int end) {
        Rectangle a = code.rectAt(start), b = code.rectAt(end);
        if (a == null || b == null) return;
        if (a.y == b.y) {
            g.fillRect(a.x, a.y, Math.max(1, b.x - a.x), a.height);
            return;
        }
        // across lines: to the right edge, full lines between, then up to the end
        String text = code.text();
        int lastLineStart = text.lastIndexOf('\n', Math.max(0, end - 1)) + 1;
        Rectangle left = code.rectAt(lastLineStart);
        int x0 = left != null ? left.x : 0;
        int w = code.comp.getWidth();
        g.fillRect(a.x, a.y, w - a.x, a.height);
        if (b.y > a.y + a.height) g.fillRect(x0, a.y + a.height, w - x0, b.y - a.y - a.height);
        g.fillRect(x0, b.y, Math.max(1, b.x - x0), b.height);
    }
}
