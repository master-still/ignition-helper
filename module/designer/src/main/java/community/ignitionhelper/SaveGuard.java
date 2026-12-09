package community.ignitionhelper;

import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.KeyStroke;
import javax.swing.MenuElement;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;

import com.inductiveautomation.ignition.designer.tabbedworkspace.ResourceEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Ctrl+S: tabs/spaces guard, then the Designer's own save. Ported from the AHK SaveGuard(). */
final class SaveGuard {
    private static final Logger LOG = LoggerFactory.getLogger("IgnitionHelper");
    private static final KeyStroke CTRL_S = KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK);

    private static final class Found {
        final String name;
        final Code code;
        final IndentGuard.Result result;

        Found(String name, Code code, IndentGuard.Result result) {
            this.name = name;
            this.code = code;
            this.result = result;
        }
    }

    private SaveGuard() {
    }

    /**
     * Returns false when every open script is clean: the Ctrl+S then goes on to the Designer
     * untouched. Otherwise the key is kept, the question is asked, and the save is redone after.
     */
    static boolean onCtrlS(Window frame) {
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        List<Found> found = new ArrayList<>();
        for (Found f : collect(frame, focusOwner))
            if (f.result.hasIssues()) found.add(f);
        if (found.isEmpty()) return false;
        SwingUtilities.invokeLater(() -> ask(frame, focusOwner, found));
        return true;
    }

    /** Every open script tab (also the ones in the background), plus the code editor being typed in. */
    private static List<Found> collect(Window frame, Component focusOwner) {
        List<Found> out = new ArrayList<>();
        for (Code c : Code.all(frame)) {
            if (!c.editable() || !c.python()) continue;
            ResourceEditor ed = (ResourceEditor) SwingUtilities.getAncestorOfClass(ResourceEditor.class, c.comp);
            if (ed == null) continue;   // e.g. the Script Console: not a project resource
            String name;
            try {
                name = ed.getTabTitle();
            } catch (RuntimeException ex) {
                name = null;
            }
            if (name == null || name.isBlank()) name = String.valueOf(ed.getResourcePath());
            out.add(new Found(name, c, IndentGuard.check(c.text())));
        }
        Code f = Code.of(focusOwner);
        if (f != null) {
            boolean dup = out.stream().anyMatch(x -> x.code.comp == f.comp);
            if (!dup && f.editable() && f.python())
                out.add(new Found("the script you're in", f, IndentGuard.check(f.text())));
        }
        return out;
    }

    private static void ask(Window frame, Component focusOwner, List<Found> found) {
        List<Found> safe = new ArrayList<>(), unsafe = new ArrayList<>();
        for (Found f : found) (f.result.safe() ? safe : unsafe).add(f);

        StringBuilder msg = new StringBuilder("Some lines are indented with spaces (tabs only here):\n\n");
        list(msg, found, false);
        int left = 0;
        for (Found f : safe) left += f.result.leftover.size();
        if (left > 0)
            msg.append("\n").append(left)
               .append(" line(s) have spaces that don't make a whole tab; those keep the extra spaces.\n");
        if (!unsafe.isEmpty()) {
            msg.append("\nNot converted, because converting would move a line into another block (these\n")
               .append("scripts mix tabs and spaces, and Jython counts a tab as 8 spaces). Fix by hand:\n");
            list(msg, unsafe, true);
        }

        Object[] options = safe.isEmpty()
                ? new Object[] {"Save as it is", "Cancel"}
                : new Object[] {"Convert to tabs and save", "Save as it is", "Cancel"};
        // "Save as it is" is the default button: Enter never converts by reflex
        int idx = JOptionPane.showOptionDialog(frame, msg.toString(), "Master Ignition Helper: tabs/spaces",
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, "Save as it is");
        Object choice = idx < 0 ? "Cancel" : options[idx];   // -1: closed with Esc or the X
        if (focusOwner != null) focusOwner.requestFocusInWindow();
        if ("Cancel".equals(choice)) return;
        if ("Convert to tabs and save".equals(choice)) {
            List<String> failed = new ArrayList<>();
            for (Found f : safe) {
                String problem;
                try {
                    problem = convert(f.code);
                } catch (RuntimeException ex) {
                    LOG.warn("Indent conversion failed", ex);
                    problem = "error: " + ex;
                }
                if (problem != null) failed.add(f.name + ": " + problem);
            }
            if (!failed.isEmpty()) {
                // never save after a conversion that didn't come out exactly as checked
                JOptionPane.showMessageDialog(frame, "Couldn't convert, so nothing was saved:\n\n  "
                        + String.join("\n  ", failed)
                        + "\n\nFix the indentation by hand, then save.",
                        "Master Ignition Helper: tabs/spaces", JOptionPane.ERROR_MESSAGE);
                if (focusOwner != null) focusOwner.requestFocusInWindow();
                return;
            }
        }
        SwingUtilities.invokeLater(() -> save(frame, focusOwner));
    }

    private static void list(StringBuilder msg, List<Found> found, boolean moved) {
        for (int k = 0; k < found.size(); k++) {
            if (k >= 8) {
                msg.append("  ... and ").append(found.size() - 8).append(" more script(s)\n");
                break;
            }
            Found f = found.get(k);
            msg.append("  ").append(f.name).append(": ")
               .append(IndentGuard.lineList(moved ? f.result.moved : f.result.bad)).append('\n');
        }
    }

    /**
     * Replace only the changed indents, bottom to top, inside one atomic edit: one undo step, and
     * the cursor stays on its spot. Checked again on the current text in case it changed.
     * Checked before (only the indents differ, line for line) and after (the editor now holds
     * exactly the converted text); if the result differs, the original text is put back.
     * Returns null when done (or nothing to do), else what went wrong.
     */
    static String convert(Code code) {
        String text = code.text();
        IndentGuard.Result r = IndentGuard.check(text);
        if (!r.hasIssues() || !r.safe()) return null;
        if (!IndentGuard.onlyIndentChanged(r.oldLines, r.newLines))
            return "the converted lines didn't match the originals (nothing changed)";
        String expected = r.convertedText();
        String error = null;
        code.beginEdit();
        try {
            // bottom to top, so the offsets of the lines above stay valid
            for (int k = r.bad.size() - 1; k >= 0; k--) {
                int line = r.bad.get(k) - 1;
                String oldLead = IndentGuard.lead(r.oldLines[line]);
                String newLead = IndentGuard.lead(r.newLines[line]);
                code.replace(Code.lineStart(text, line), oldLead.length(), newLead);
            }
        } catch (BadLocationException | RuntimeException ex) {
            LOG.warn("Indent conversion failed", ex);
            error = "error: " + ex;
        } finally {
            code.endEdit();
        }
        if (error == null && expected.equals(code.text())) return null;
        if (error == null) error = "the script didn't come out as expected";
        return error + (restore(code, text) ? "; the original text is back"
                : "; the original text couldn't be put back, press Ctrl+Z");
    }

    /** Put text back as the whole content of the editor; true if it then holds exactly that. */
    private static boolean restore(Code code, String text) {
        code.beginEdit();
        try {
            javax.swing.text.Document doc = code.document();
            doc.remove(0, doc.getLength());
            doc.insertString(0, text, null);
        } catch (BadLocationException | RuntimeException ex) {
            LOG.warn("Restoring the script failed", ex);
        } finally {
            code.endEdit();
        }
        return text.equals(code.text());
    }

    /** The Designer's own save: the menu item with the Ctrl+S shortcut, else the key itself again. */
    private static void save(Window frame, Component focusOwner) {
        JMenuItem item = frame instanceof JFrame ? findMenuItem(((JFrame) frame).getJMenuBar()) : null;
        if (item != null && item.isEnabled()) {
            item.doClick(0);
            return;
        }
        Component target = focusOwner != null ? focusOwner : frame;
        KeyEvent e = new KeyEvent(target, KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_S, KeyEvent.CHAR_UNDEFINED);
        // redispatchEvent skips the key dispatchers, so this doesn't come back to the guard
        KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(target, e);
    }

    private static JMenuItem findMenuItem(MenuElement el) {
        if (el == null) return null;
        if (el instanceof JMenuItem && !(el instanceof JMenu) && CTRL_S.equals(((JMenuItem) el).getAccelerator()))
            return (JMenuItem) el;
        if (el instanceof JMenu) {
            for (Component c : ((JMenu) el).getMenuComponents())
                if (c instanceof MenuElement) {
                    JMenuItem m = findMenuItem((MenuElement) c);
                    if (m != null) return m;
                }
            return null;
        }
        if (el instanceof JMenuBar) {
            for (MenuElement sub : el.getSubElements()) {
                JMenuItem m = findMenuItem(sub);
                if (m != null) return m;
            }
        }
        return null;
    }
}
