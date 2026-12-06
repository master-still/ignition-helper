package community.ignitionhelper;

import java.awt.Component;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

import javax.swing.JTabbedPane;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;

import com.inductiveautomation.ignition.designer.model.DesignerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One KeyEventDispatcher for all the keys. It sees a key press before any component does (so
 * Ctrl+Tab isn't eaten by focus traversal) and consumes only what it handles; every other key,
 * and these keys where they don't apply, go on to the Designer untouched.
 */
final class Keys implements KeyEventDispatcher {
    private static final Logger LOG = LoggerFactory.getLogger("IgnitionHelper");
    private static final int MODS = Shortcuts.MODS;

    private final DesignerContext context;
    private final ClosedTabs closedTabs;
    /** Key code of a press we consumed: its KEY_RELEASED (and Ctrl+ KEY_TYPED) are consumed too. */
    private int swallow = -1;
    /** After a handled Alt+key: consume the Alt release, so Windows look-and-feels don't arm the menu bar. */
    private boolean swallowAlt;

    Keys(DesignerContext context) {
        this.context = context;
        this.closedTabs = new ClosedTabs(context);
    }

    void install() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(this);
        closedTabs.install();
        LOG.info("Master Ignition Helper keys installed");
    }

    void uninstall() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(this);
        closedTabs.uninstall();
        Picker.closeOpen();
        Peek.closeOpen();
        MultiEdit.stop();
        SnippetEdit.stop();
        Toast.hide();
        LOG.info("Master Ignition Helper keys removed");
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // Esc ends a snippet's fill-in (and still does whatever else it does)
        if (e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_ESCAPE && SnippetEdit.active())
            SnippetEdit.stop();
        // several cursors (add next / all occurrences) are on: typing etc. goes to every cursor
        if (MultiEdit.active() && (e.getID() == KeyEvent.KEY_PRESSED || e.getID() == KeyEvent.KEY_TYPED)) {
            boolean done;
            try {
                done = MultiEdit.key(e);
            } catch (RuntimeException ex) {
                LOG.warn("Master Ignition Helper: multi-cursor edit failed", ex);
                MultiEdit.stop();
                done = false;
            }
            if (done) {
                e.consume();
                return true;
            }
        }
        // Tab / Shift+Tab: a snippet's trigger, or its next / previous place to fill in. Fixed keys
        // (not in Keyboard Shortcuts): anywhere else Tab is the editor's own.
        if (e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_TAB) {
            int m = e.getModifiersEx() & MODS;
            if (m == 0 || m == InputEvent.SHIFT_DOWN_MASK) {
                boolean done = false;
                try {
                    Component src = e.getComponent();
                    Window window = src instanceof Window ? (Window) src : SwingUtilities.getWindowAncestor(src);
                    Code code = Code.of(KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner());
                    if (code != null && code.editable() && !isOwnPicker(window)) done = SnippetEdit.tab(code, m != 0);
                } catch (RuntimeException | LinkageError ex) {
                    LOG.warn("Master Ignition Helper: snippet failed", ex);
                    SnippetEdit.stop();
                }
                if (done) {
                    swallow = KeyEvent.VK_TAB;
                    e.consume();
                    return true;
                }
            }
        }
        if (e.getID() != KeyEvent.KEY_PRESSED) {
            if (swallow == KeyEvent.VK_TAB && e.getID() == KeyEvent.KEY_TYPED && e.getKeyChar() == '\t') {
                e.consume();   // the typed half of a Tab that was a snippet's
                return true;
            }
            if (swallowAlt && e.getID() == KeyEvent.KEY_RELEASED && e.getKeyCode() == KeyEvent.VK_ALT) {
                swallowAlt = false;
                e.consume();
                return true;
            }
            if (swallow < 0) return false;
            if (e.getID() == KeyEvent.KEY_RELEASED && e.getKeyCode() == swallow) {
                swallow = -1;
                e.consume();
                return true;
            }
            if (e.getID() == KeyEvent.KEY_TYPED && (e.isControlDown() || e.isAltDown())) {
                e.consume();
                return true;
            }
            return false;
        }
        boolean handled;
        try {
            handled = handle(e);
        } catch (RuntimeException | LinkageError ex) {
            // never break the Designer's keyboard: log it, show it, and let the key through
            String key = InputEvent.getModifiersExText(e.getModifiersEx()) + "+" + KeyEvent.getKeyText(e.getKeyCode());
            LOG.warn("Master Ignition Helper: {} failed", key, ex);
            Toast.show(context.getFrame(), "Master Ignition Helper: " + key + " failed: " + ex);
            handled = false;
        }
        if (handled) {
            swallow = e.getKeyCode();
            // Alt released after a consumed Alt+key would arm the menu bar: eat that release too
            if (e.isAltDown()) swallowAlt = true;
            e.consume();
        }
        return handled;
    }

    /**
     * True if the key was handled here (and must not reach the Designer). Which action a key
     * means comes from the shortcuts in use (defaults plus the user's changes, see Shortcuts);
     * where each action applies is decided here.
     */
    private boolean handle(KeyEvent e) {
        int mods = e.getModifiersEx() & MODS;
        String action = ShortcutSettings.current().actionFor(e.getKeyCode(), mods);
        if (action == null) return false;

        Component src = e.getComponent();
        Window window = src instanceof Window ? (Window) src : SwingUtilities.getWindowAncestor(src);
        if (isOwnPicker(window)) return false;
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();

        switch (action) {
            // --- go to / peek definition (F12, Alt+F12), in code -------------------------------------
            case Shortcuts.DEF_GOTO:
            case Shortcuts.DEF_PEEK: {
                Code code = Code.of(focus);
                if (code == null) code = codeInCurrentTab(focus);
                if (code == null) return false;   // not in code: the key stays the Designer's
                Goto.run(context, code, Shortcuts.DEF_PEEK.equals(action));
                return true;
            }
            // --- editing, in an editable code editor --------------------------------------------
            case Shortcuts.LINE_COPY_DOWN:
            case Shortcuts.LINE_COPY_UP:
            case Shortcuts.LINE_DELETE:
            case Shortcuts.OCC_NEXT:
            case Shortcuts.OCC_ALL: {
                // In code these replace the editors' own keys (Ctrl+D was JIDE's duplicate and
                // RSyntaxTextArea's delete line); everywhere else the key stays the Designer's.
                Code code = Code.of(focus);
                if (code == null || !code.editable()) return false;
                if (Shortcuts.LINE_DELETE.equals(action)) deleteLines(code);
                else if (Shortcuts.OCC_NEXT.equals(action)) MultiEdit.addNext(code);
                else if (Shortcuts.OCC_ALL.equals(action)) MultiEdit.selectAll(code);
                else copyLines(code, Shortcuts.LINE_COPY_DOWN.equals(action));
                return true;
            }
            // --- functions, in code (a code editor anywhere in the Designer) ----------------------
            // The list's second default key, Ctrl+F12, is for PCs where another program has taken
            // Ctrl+Shift+O as a Windows-wide hotkey, so it never reaches the Designer.
            case Shortcuts.FN_LIST:
            case Shortcuts.FN_NEXT:
            case Shortcuts.FN_PREV: {
                boolean list = Shortcuts.FN_LIST.equals(action);
                Code code = Code.of(focus);   // Script Library (JIDE) or RSyntaxTextArea editor
                if (code == null) code = codeInCurrentTab(focus);
                if (code == null) {
                    if (!list) return false;   // e.g. Vision's Ctrl+Shift+Up/Down
                    Toast.show(window, "Go to function: click into a script first (keyboard focus is on "
                            + (focus == null ? "nothing" : focus.getClass().getName()) + ")");
                    return true;
                }
                if (list) FunctionNav.picker(code);
                else FunctionNav.jump(code, Shortcuts.FN_NEXT.equals(action) ? 1 : -1);
                return true;
            }
            default:
        }

        // --- the main Designer window only ----------------------------------------------------
        Window frame = context.getFrame();
        if (frame == null || window != frame) return false;

        int how;
        switch (action) {
            case Shortcuts.TAB_NEXT: how = Tabs.NEXT; break;
            case Shortcuts.TAB_PREV: how = Tabs.PREV; break;
            case Shortcuts.TAB_LAST: how = Tabs.LAST; break;
            case Shortcuts.TAB_REOPEN:
                closedTabs.reopen(frame);
                return true;
            case Shortcuts.QUICK_OPEN: {
                Code code = Code.of(focus);
                if (code == null) {   // focus elsewhere (Project Browser, ...): the script in the current tab
                    JTabbedPane pane = Ui.editorTabs(frame);
                    Component page = pane == null ? null : pane.getSelectedComponent();
                    if (page != null) code = Code.find(page, true);
                }
                QuickOpen.show(context, frame, code);
                return true;
            }
            case Shortcuts.TAB_CLOSE: {
                String r = Tabs.closeCurrent(frame);
                if (Tabs.PASS.equals(r)) return false;
                if (r != null) Toast.show(frame, r);
                return true;
            }
            case Shortcuts.SAVE_GUARD:
                return SaveGuard.onCtrlS(frame);
            default:
                how = Shortcuts.tabNumber(action);
                if (how < 0) return false;
        }

        // "Go to tab 2" (Ctrl+2) is also Vision's "Customizer 2": leave it alone on a tab without
        // a code editor.
        String r = Tabs.switchTab(frame, how, how == 2);
        if (Tabs.PASS.equals(r)) return false;
        if (r != null) Toast.show(frame, r);
        return true;
    }

    /** Delete the lines the caret or selection touches, as one undo step. */
    private static void deleteLines(Code code) {
        LineCopy.Delete d = LineCopy.delete(code.text(), code.selectionStart(), code.selectionEnd());
        if (d.length == 0) return;
        code.beginEdit();
        try {
            code.document().remove(d.start, d.length);
        } catch (javax.swing.text.BadLocationException ex) {
            throw new IllegalStateException("delete line: " + ex.getMessage(), ex);
        } finally {
            code.endEdit();
        }
        code.caret(d.caret);
    }

    /** Insert the caret's or selection's lines again below (down) or above them, as one undo step. */
    private static void copyLines(Code code, boolean down) {
        LineCopy.Edit ed = LineCopy.copy(code.text(), code.selectionStart(), code.selectionEnd(), down);
        code.beginEdit();
        try {
            code.document().insertString(ed.at, ed.text, null);
        } catch (javax.swing.text.BadLocationException ex) {
            throw new IllegalStateException("copy line: " + ex.getMessage(), ex);
        } finally {
            code.endEdit();
        }
        code.select(ed.selStart, ed.selEnd);
    }

    /**
     * When the focused component isn't recognised as (part of) a code editor but it is inside
     * the selected editor tab, use the code editor shown in that tab.
     */
    private Code codeInCurrentTab(Component focus) {
        Window frame = context.getFrame();
        if (focus == null || frame == null) return null;
        JTabbedPane pane = Ui.editorTabs(frame);
        Component page = pane == null ? null : pane.getSelectedComponent();
        if (page == null || !SwingUtilities.isDescendingFrom(focus, page)) return null;
        return Code.find(page, true);
    }

    private static boolean isOwnPicker(Window w) {
        return w instanceof RootPaneContainer
                && ((RootPaneContainer) w).getRootPane().getClientProperty(Picker.MARK) != null;
    }
}
