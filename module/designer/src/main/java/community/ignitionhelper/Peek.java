package community.ignitionhelper;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsConfiguration;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Deque;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.text.BadLocationException;

import com.inductiveautomation.ignition.common.resourcecollection.ResourcePath;
import com.inductiveautomation.ignition.designer.model.DesignerContext;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.Theme;
import org.fife.ui.rtextarea.RTextScrollPane;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Alt+F12: the definition in a small read-only editor right under the line, like code editors'
 * Peek Definition. The whole script is shown (scrollable), its definition highlighted.
 * Enter opens it there, F12 goes to the name under the peek's cursor, Alt+F12 peeks that name
 * in place (Backspace or Alt+Left goes back), Esc closes.
 */
final class Peek {
    private static final Logger LOG = LoggerFactory.getLogger("IgnitionHelper");
    private static final int ROWS = 16;
    private static Peek open;

    private final DesignerContext context;
    private final Code source;
    private final ResourcePath sourcePath;
    private final JDialog dialog;
    private final RSyntaxTextArea area = new RSyntaxTextArea();
    private final RTextScrollPane scroll;
    private final JLabel title = new JLabel();
    private final JLabel detail = new JLabel();
    private final Deque<Target> back = new ArrayDeque<>();
    private Target target;
    private long shownAt;
    private boolean closed;

    /** What's shown: a target and where the peek's cursor was in it (to come back to it). */
    private static final class Target {
        final Goto.Target t;
        int caret;

        Target(Goto.Target t) {
            this.t = t;
            this.caret = t.offset;
        }
    }

    private Peek(DesignerContext context, Code source, ResourcePath sourcePath) {
        this.context = context;
        this.source = source;
        this.sourcePath = sourcePath;
        Window owner = SwingUtilities.getWindowAncestor(source.comp);
        dialog = new JDialog(owner, "Peek definition", java.awt.Dialog.ModalityType.MODELESS);
        dialog.setUndecorated(true);
        dialog.getRootPane().putClientProperty(Picker.MARK, Boolean.TRUE);   // the key dispatcher leaves it alone

        area.setSyntaxEditingStyle(SyntaxConstants.SYNTAX_STYLE_PYTHON);
        area.setEditable(false);
        area.setCodeFoldingEnabled(false);
        area.setHighlightCurrentLine(false);
        area.setTabSize(4);
        applyTheme();
        area.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                area.getCaret().setVisible(true);   // read-only areas hide it by default
            }
        });
        scroll = new RTextScrollPane(area, true);

        title.setFont(title.getFont().deriveFont(Font.BOLD));
        Color dim = UIManager.getColor("Label.disabledForeground");
        if (dim != null) detail.setForeground(dim);
        JLabel hint = new JLabel("Enter open   F12 go to   Alt+F12 peek   Backspace back   Esc close");
        hint.setFont(hint.getFont().deriveFont(hint.getFont().getSize2D() - 1f));
        if (dim != null) hint.setForeground(dim);
        JPanel names = new JPanel(new BorderLayout(10, 0));
        names.setOpaque(false);
        names.add(title, BorderLayout.WEST);
        names.add(detail, BorderLayout.CENTER);
        JPanel head = new JPanel(new BorderLayout(16, 0));
        head.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        head.add(names, BorderLayout.CENTER);
        head.add(hint, BorderLayout.EAST);

        JPanel p = new JPanel(new BorderLayout());
        Color line = UIManager.getColor("Separator.foreground");
        p.setBorder(BorderFactory.createLineBorder(line != null ? line : Color.GRAY));
        p.add(head, BorderLayout.NORTH);
        p.add(scroll, BorderLayout.CENTER);
        dialog.setContentPane(p);

        bind("ESCAPE", this::cancel);
        bind("ENTER", this::openShown);
        // follow a name from inside the peek with the go to / peek definition keys in use
        for (KeyStroke ks : ShortcutSettings.current().keys(Shortcuts.DEF_GOTO)) bind(ks, () -> follow(false));
        for (KeyStroke ks : ShortcutSettings.current().keys(Shortcuts.DEF_PEEK)) bind(ks, () -> follow(true));
        bind("BACK_SPACE", this::goBack);
        bind("alt LEFT", this::goBack);

        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowDeactivated(WindowEvent e) {
                if (closed) return;
                // Right after opening, the editor the key came from can take the focus back for a
                // moment: take it back instead of closing (the same as the lists do).
                if (System.currentTimeMillis() - shownAt < 500) {
                    SwingUtilities.invokeLater(() -> {
                        if (closed) return;
                        dialog.toFront();
                        area.requestFocusInWindow();
                    });
                    return;
                }
                close();   // clicked somewhere else
            }
        });
    }

    static void show(DesignerContext context, Code source, ResourcePath sourcePath, Goto.Target t) {
        closeOpen();
        Picker.closeOpen();
        Peek p = new Peek(context, source, sourcePath);
        open = p;
        p.display(new Target(t));
        p.place();
        p.shownAt = System.currentTimeMillis();
        p.dialog.setVisible(true);
        p.area.requestFocusInWindow();
        SwingUtilities.invokeLater(p::scrollToTarget);
    }

    static void closeOpen() {
        if (open != null) open.close();
        open = null;
    }

    /** The colours of the Designer's theme: a dark editor gets RSyntaxTextArea's dark theme. */
    private void applyTheme() {
        Color bg = source.comp.getBackground();
        boolean dark = bg != null && (bg.getRed() * 299 + bg.getGreen() * 587 + bg.getBlue() * 114) / 1000 < 128;
        String file = dark ? "/org/fife/ui/rsyntaxtextarea/themes/dark.xml" : "/org/fife/ui/rsyntaxtextarea/themes/idea.xml";
        try (InputStream in = RSyntaxTextArea.class.getResourceAsStream(file)) {
            if (in != null) Theme.load(in).apply(area);
        } catch (Exception ex) {
            LOG.debug("Peek theme {} not applied", file, ex);
        }
        Font f = source.comp.getFont();
        if (f != null) area.setFont(f);
    }

    private void display(Target shown) {
        target = shown;
        Goto.Target t = shown.t;
        title.setText(t.label);
        int[] lines = t.lines();
        detail.setText(t.where + ", line " + (lines[0] + 1));
        area.setText(t.text);
        area.removeAllLineHighlights();
        Color sel = area.getSelectionColor();
        Color mark = sel == null ? new Color(255, 230, 120, 90) : new Color(sel.getRed(), sel.getGreen(), sel.getBlue(), 90);
        for (int l = lines[0]; l <= lines[1]; l++) {   // none for a whole script (lines {0, -1})
            try {
                area.addLineHighlight(l, mark);
            } catch (BadLocationException ignored) {
            }
        }
        area.setCaretPosition(Math.min(shown.caret, area.getDocument().getLength()));
    }

    /** The definition's first line near the top of the peek. */
    private void scrollToTarget() {
        try {
            int first = target.t.lines()[0];
            Rectangle r = area.modelToView2D(area.getLineStartOffset(first)).getBounds();
            scroll.getViewport().setViewPosition(new Point(0, Math.max(0, r.y - area.getLineHeight())));
        } catch (BadLocationException | RuntimeException ignored) {
        }
    }

    /** Under the caret's line, as wide as the editor; above the line if there's no room below. */
    private void place() {
        int h = area.getLineHeight() * ROWS + 40;
        Rectangle vis = source.comp.getVisibleRect();
        int w = Math.max(560, Math.min(vis.width, 1100));
        Point below = source.belowCaretOnScreen();
        Point origin = source.comp.isShowing() ? source.comp.getLocationOnScreen() : new Point(100, 100);
        int x = origin.x + vis.x;
        int y = below != null ? below.y + 2 : origin.y + vis.y + 40;
        GraphicsConfiguration gc = source.comp.getGraphicsConfiguration();
        Rectangle screen = gc != null ? gc.getBounds() : new Rectangle(0, 0, 1920, 1080);
        if (y + h > screen.y + screen.height && below != null)
            y = Math.max(screen.y, below.y - area.getLineHeight() - h - 4);
        x = Math.max(screen.x, Math.min(x, screen.x + screen.width - w));
        dialog.setBounds(x, y, w, h);
        dialog.validate();
    }

    private void bind(String key, Runnable r) {
        bind(KeyStroke.getKeyStroke(key), r);
    }

    private void bind(KeyStroke ks, Runnable r) {
        String id = "peek." + ks;
        area.getInputMap(JComponent.WHEN_FOCUSED).put(ks, id);
        area.getActionMap().put(id, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    /** Enter: open the shown script at the peek's cursor (or the definition, if it wasn't moved). */
    private void openShown() {
        Goto.Target t = target.t;
        int caret = area.getCaretPosition();
        close();
        Goto.go(context, source, sourcePath,
                new Goto.Target(t.path, t.where, t.label, t.text, caret, t.local));
    }

    /** F12 / Alt+F12 on a name inside the peek. */
    private void follow(boolean peek) {
        Goto.Target t = target.t;
        StringBuilder why = new StringBuilder();
        Goto.Target next = Goto.resolve(context, context.getFrame(), area.getText(), area.getCaretPosition(),
                t.local ? sourcePath : t.path, why);
        if (next == null) {
            Toast.show(dialog, why.toString());
            return;
        }
        // "local" to the peeked script means in that script, not in the one being edited
        if (next.local && !t.local)
            next = new Goto.Target(t.path, t.where, next.label, next.text, next.offset, false);
        if (!peek) {
            close();
            Goto.go(context, source, sourcePath, next);
            return;
        }
        target.caret = area.getCaretPosition();
        back.push(target);
        display(new Target(next));
        SwingUtilities.invokeLater(this::scrollToTarget);
    }

    private void goBack() {
        if (back.isEmpty()) return;
        Target prev = back.pop();
        display(prev);
        SwingUtilities.invokeLater(() -> {
            try {
                area.scrollRectToVisible(area.modelToView2D(prev.caret).getBounds());
            } catch (BadLocationException ignored) {
            }
        });
    }

    private void cancel() {
        close();
        source.focus();
    }

    private void close() {
        if (closed) return;
        closed = true;
        if (open == this) open = null;
        dialog.dispose();
    }
}
