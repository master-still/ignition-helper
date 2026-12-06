package community.ignitionhelper;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.beans.PropertyChangeListener;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;

import community.ignitionhelper.MultiCursor.Sel;

/**
 * Snippets in a code editor: a trigger word and Tab puts the snippet in (one undo step) and
 * selects its first place to fill in. While it's on, Tab / Shift+Tab move between the places
 * (a place used twice gets a cursor on each, through MultiEdit), the others have a thin outline,
 * and reaching the end ($0) finishes. Esc, leaving the editor, or moving the cursor out of the
 * snippet finishes too (Tab is then the editor's Tab again).
 */
final class SnippetEdit {
    private static SnippetEdit current;

    private final Code code;
    private final Snippets.Stops stops;
    private Object overlay;
    private final DocumentListener docListener;
    private final PropertyChangeListener focusListener;

    private SnippetEdit(Code code, Snippets.Stops stops) {
        this.code = code;
        this.stops = stops;
        docListener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                stops.inserted(e.getOffset(), e.getLength());
                code.comp.repaint();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                stops.removed(e.getOffset(), e.getLength());
                if (stops.whole[1] <= stops.whole[0]) SwingUtilities.invokeLater(() -> {
                    if (current == SnippetEdit.this) stop();   // the snippet is gone (undone)
                });
                code.comp.repaint();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        };
        focusListener = ev -> {
            Object f = ev.getNewValue();
            if (f instanceof Component && !(f == code.comp || SwingUtilities.isDescendingFrom((Component) f, code.comp))) stop();
        };
    }

    static boolean active() {
        return current != null;
    }

    static void stop() {
        SnippetEdit s = current;
        if (s == null) return;
        current = null;
        s.code.document().removeDocumentListener(s.docListener);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener("focusOwner", s.focusListener);
        s.code.removeOverlay(s.overlay);
    }

    /**
     * Tab (or Shift+Tab) in an editable code editor. True if it was for a snippet (consume it);
     * false leaves it to the editor (indent as usual).
     */
    static boolean tab(Code code, boolean shift) {
        SnippetEdit s = current;
        if (s != null && (s.code.comp != code.comp || !s.stops.inside(code.caret()))) {
            stop();
            s = null;
        }
        if (s != null) {
            s.move(shift ? -1 : 1);
            return true;
        }
        if (shift || !code.python()) return false;
        if (code.selectionStart() != code.selectionEnd()) return false;   // Tab indents the selection
        String text = code.text();
        int caret = code.caret();
        Snippets.Snippet sn = Snippets.triggerAt(SnippetSettings.current(), text, caret);
        if (sn == null) return false;
        insert(code, sn, text, caret);
        return true;
    }

    private static void insert(Code code, Snippets.Snippet sn, String text, int caret) {
        MultiEdit.stop();
        stop();
        int start = caret - sn.trigger.length();
        Snippets.Expansion x = Snippets.expand(sn.body, Snippets.indentAt(text, start), Snippets.dateVariables(LocalDateTime.now()));
        code.beginEdit();
        try {
            code.replace(start, sn.trigger.length(), x.text);
        } catch (BadLocationException ex) {
            throw new IllegalStateException("snippet: " + ex.getMessage(), ex);
        } finally {
            code.endEdit();
        }
        Snippets.Stops stops = new Snippets.Stops(x, start);
        if (stops.stops.size() == 1) {   // nothing to fill in: just the end
            int[] end = stops.now().get(0);
            code.select(end[0], end[1]);
            return;
        }
        SnippetEdit s = new SnippetEdit(code, stops);
        current = s;
        s.overlay = code.addOverlay(s::paint);
        code.document().addDocumentListener(s.docListener);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("focusOwner", s.focusListener);
        s.show();
    }

    private void move(int dir) {
        MultiEdit.stop();
        stops.current = Math.max(0, Math.min(stops.stops.size() - 1, stops.current + dir));
        show();
        if (stops.last()) stop();   // at the end ($0): done, as code editors do
    }

    /** Select the current place (a cursor on each, if it's used more than once). */
    private void show() {
        List<int[]> r = stops.now();
        if (r.size() == 1) {
            code.select(r.get(0)[0], r.get(0)[1]);
        } else {
            List<Sel> sels = new ArrayList<>();
            for (int[] a : r) sels.add(new Sel(a[0], a[1]));
            MultiEdit.select(code, sels);
        }
        code.comp.repaint();
    }

    /** A thin outline around the places still to come (and the ones before), not the current one. */
    private void paint(Graphics g) {
        if (current != this) return;
        Color c = code.caretColor();
        if (c == null) c = Color.GRAY;
        g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 110));
        for (int i = 0; i < stops.stops.size(); i++) {
            if (i == stops.current) continue;
            for (int[] r : stops.stops.get(i)) {
                Rectangle a = code.rectAt(r[0]), b = code.rectAt(r[1]);
                if (a == null || b == null || a.y != b.y) continue;   // one line only
                g.drawRect(a.x - 1, a.y, Math.max(2, b.x - a.x + 1), a.height - 1);
            }
        }
    }
}
