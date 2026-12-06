package community.ignitionhelper;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import javax.swing.JList;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTree;
import javax.swing.Timer;
import javax.swing.text.JTextComponent;

import com.inductiveautomation.ignition.designer.tabbedworkspace.TabbedResourceWorkspace;

/** Finding things in the Designer's Swing tree, by type, never by screen position. */
final class Ui {
    private Ui() {
    }

    /**
     * The editor workspace's tab list: the largest showing JTabbedPane in the window, the same rule
     * the AHK version uses (the Project and Tags panels' tab lists are much smaller).
     */
    static JTabbedPane editorTabs(Component root) {
        JTabbedPane[] best = {null};
        long[] bestArea = {0};
        walk(root, true, 60, c -> {
            if (c instanceof JTabbedPane) {
                long area = (long) c.getWidth() * c.getHeight();
                if (area > bestArea[0]) {
                    bestArea[0] = area;
                    best[0] = (JTabbedPane) c;
                }
            }
            return false;
        });
        return best[0];
    }

    /**
     * Every resource workspace (Scripting, Perspective, Vision, ...) in the window, showing or
     * not. Workspaces aren't entered, so this stays quick however many editors are open.
     */
    static List<TabbedResourceWorkspace> workspaces(Component root) {
        List<TabbedResourceWorkspace> out = new ArrayList<>();
        collectWorkspaces(root, 40, out);
        return out;
    }

    private static void collectWorkspaces(Component c, int depth, List<TabbedResourceWorkspace> out) {
        if (c instanceof TabbedResourceWorkspace) {
            out.add((TabbedResourceWorkspace) c);
            return;
        }
        if (depth <= 0 || !(c instanceof Container)
                || c instanceof JTree || c instanceof JTable || c instanceof JList || c instanceof JTextComponent
                || Code.isCode(c))
            return;
        for (Component k : ((Container) c).getComponents()) collectWorkspaces(k, depth - 1, out);
    }

    /** Only tabs with a title count: the workspace's home tab ("Scripting") has none. */
    static boolean isNamed(JTabbedPane pane, int i) {
        String t = pane.getTitleAt(i);
        return t != null && !t.isBlank();
    }

    /**
     * Depth-first walk; stops when visit returns true. Trees, tables, lists, text components and
     * code editors hold no tab lists or editors inside them, so they aren't entered.
     */
    static boolean walk(Component c, boolean showingOnly, int maxDepth, Predicate<Component> visit) {
        if (c == null || (showingOnly && !c.isShowing())) return false;
        if (visit.test(c)) return true;
        if (maxDepth <= 0 || !(c instanceof Container)
                || c instanceof JTree || c instanceof JTable || c instanceof JList || c instanceof JTextComponent
                || Code.isCode(c))
            return false;
        for (Component k : ((Container) c).getComponents())
            if (walk(k, showingOnly, maxDepth - 1, visit)) return true;
        return false;
    }

    /** Retry every 30 ms until attempt returns true or tries run out (new content appears a bit later). */
    static void retry(int tries, java.util.function.BooleanSupplier attempt) {
        if (attempt.getAsBoolean() || tries <= 1) return;
        int[] left = {tries - 1};
        Timer t = new Timer(30, null);
        t.addActionListener(e -> {
            if (attempt.getAsBoolean() || --left[0] <= 0) t.stop();
        });
        t.start();
    }
}
