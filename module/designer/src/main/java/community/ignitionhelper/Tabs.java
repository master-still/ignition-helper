package community.ignitionhelper;

import java.awt.Component;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JTabbedPane;

import com.inductiveautomation.ignition.common.resourcecollection.ResourcePath;
import com.inductiveautomation.ignition.designer.tabbedworkspace.ResourceEditor;
import com.inductiveautomation.ignition.designer.tabbedworkspace.TabbedResourceWorkspace;

/** Ctrl+Tab, Ctrl+PgUp/PgDn, Ctrl+1..9: ported from the AHK version's SwitchTab(). */
final class Tabs {
    static final int NEXT = -1, PREV = -2, LAST = -3;

    /** Returned when the key should go to the Designer instead (Ctrl+2 on a Vision window). */
    static final String PASS = "PASS";

    private Tabs() {
    }

    /**
     * Select a named tab in the editor workspace, then put the keyboard focus in its code editor.
     * how: NEXT, PREV, LAST or a 1-based position among the named tabs. passOnNonScript: return
     * PASS (and do nothing) if the current tab is named but has no code editor.
     * Returns null when done, PASS, or a message for the user.
     */
    static String switchTab(Window frame, int how, boolean passOnNonScript) {
        JTabbedPane pane = Ui.editorTabs(frame);
        if (pane == null) return "Editor tabs not found";
        int sel = pane.getSelectedIndex(), count = pane.getTabCount();

        if (passOnNonScript && sel >= 0 && Ui.isNamed(pane, sel)
                && Code.find(pane.getComponentAt(sel), true) == null)
            return PASS;

        List<Integer> named = new ArrayList<>();
        for (int i = 0; i < count; i++)
            if (Ui.isNamed(pane, i)) named.add(i);
        if (named.isEmpty()) return "No tabs open";

        int target = -1;
        if (how == NEXT || how == PREV) {
            // Step from the selected tab in that direction, skipping unnamed tabs, wrapping around.
            int dir = how == NEXT ? 1 : -1, i = Math.max(sel, 0);
            for (int k = 0; k < count; k++) {
                i = Math.floorMod(i + dir, count);
                if (Ui.isNamed(pane, i)) {
                    target = i;
                    break;
                }
            }
        } else if (how == LAST) {
            target = named.get(named.size() - 1);
        } else if (how >= 1 && how <= named.size()) {
            target = named.get(how - 1);
        } else {
            return "No tab #" + how + " (" + named.size() + " open)";
        }

        if (target != sel) pane.setSelectedIndex(target);
        focusEditorIn(pane, target);
        return null;
    }

    /**
     * Ctrl+W: close the selected tab of the editor workspace in front, the way Ignition closes
     * a tab (TabbedResourceWorkspace.close commits the editor's changes into the project first),
     * then put the cursor in the code of the tab that's current afterwards. Returns null when
     * done (or nothing to close: the "Scripting" home tab), PASS when there is no resource
     * workspace in front, or a message for the user.
     */
    static String closeCurrent(Window frame) {
        JTabbedPane pane = Ui.editorTabs(frame);
        if (!(pane instanceof TabbedResourceWorkspace)) return PASS;
        TabbedResourceWorkspace ws = (TabbedResourceWorkspace) pane;
        ResourceEditor<?> ed = ws.getSelectedEditor();
        if (ed == null) return null;   // the unnamed home tab: nothing to close
        ResourcePath path = ed.getResourcePath();
        if (path == null) return "Can't tell which resource this tab is";
        ws.close(path);
        focusCurrentEditor(frame, 10);
        return null;
    }

    /** Focus the code editor of tab index once its content is on screen (if it has one). */
    static void focusEditorIn(JTabbedPane pane, int index) {
        Ui.retry(10, () -> {
            if (index >= pane.getTabCount()) return true;
            Component page = pane.getComponentAt(index);
            Code ed = page == null ? null : Code.find(page, true);
            if (ed == null) return false;
            ed.focus();
            return true;
        });
    }

    /** Focus the code editor of whatever tab is selected now (after opening a resource). */
    static void focusCurrentEditor(Window frame, int tries) {
        Ui.retry(tries, () -> {
            JTabbedPane pane = Ui.editorTabs(frame);
            if (pane == null || pane.getSelectedIndex() < 0) return false;
            Code ed = Code.find(pane.getSelectedComponent(), true);
            if (ed == null) return false;
            ed.focus();
            return true;
        });
    }
}
