package community.ignitionhelper;

import java.awt.Component;
import java.awt.Window;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.Icon;

import com.inductiveautomation.ignition.common.resourcecollection.Resource;
import com.inductiveautomation.ignition.common.resourcecollection.ResourcePath;
import com.inductiveautomation.ignition.common.resourcecollection.ResourceType;
import com.inductiveautomation.ignition.designer.model.DesignerContext;
import com.inductiveautomation.ignition.designer.model.DesignerModuleHook;
import com.inductiveautomation.ignition.designer.navtree.model.AbstractNavTreeNode;
import com.inductiveautomation.ignition.designer.navtree.model.AbstractResourceNavTreeNode;
import com.inductiveautomation.ignition.designer.tabbedworkspace.ResourceEditor;
import com.inductiveautomation.ignition.designer.tabbedworkspace.TabbedResourceWorkspace;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Ctrl+T: every project resource by name (scripts first), type to filter, Enter opens it the same
 * way a double-click in the Project Browser does, then the cursor goes into the code. Typing ">"
 * (or "@", the other common key for it) first lists the functions of the current script instead, like
 * Ctrl+Shift+O, for PCs where Ctrl+Shift+O never reaches the Designer.
 */
final class QuickOpen {
    private static final Logger LOG = LoggerFactory.getLogger("IgnitionHelper");

    /** Readable names for common resource types; others show their type id. */
    private static final Map<String, String> TYPE_LABELS = new HashMap<>();

    static {
        TYPE_LABELS.put("ignition/script-python", "Script");
        TYPE_LABELS.put("ignition/named-query", "Named Query");
        TYPE_LABELS.put("com.inductiveautomation.perspective/views", "View");
        TYPE_LABELS.put("com.inductiveautomation.perspective/style-classes", "Style Class");
        TYPE_LABELS.put("com.inductiveautomation.vision/windows", "Window");
        TYPE_LABELS.put("com.inductiveautomation.vision/templates", "Template");
        TYPE_LABELS.put("com.inductiveautomation.reporting/reports", "Report");
        TYPE_LABELS.put("com.inductiveautomation.webdev/resources", "WebDev");
        TYPE_LABELS.put("com.inductiveautomation.sfc/charts", "SFC Chart");
        TYPE_LABELS.put("com.inductiveautomation.sqlbridge/transaction-groups", "Transaction Group");
    }

    private static final class Entry {
        final ResourcePath path;
        final String name;
        final String folder;
        final String category;
        final boolean script;
        final boolean singleton;
        Icon icon;

        Entry(ResourcePath path, String name, String folder, String category, boolean script, boolean singleton) {
            this.path = path;
            this.name = name;
            this.folder = folder;
            this.category = category;
            this.script = script;
            this.singleton = singleton;
        }
    }

    private QuickOpen() {
    }

    /** code: the script in the current tab (for ">"), or null. */
    static void show(DesignerContext context, Window frame, Code code) {
        List<Entry> entries = collect(context);
        if (entries.isEmpty() && code == null) {
            Toast.show(frame, "No project resources found");
            return;
        }
        List<Picker.Item<Object>> items = new ArrayList<>();
        for (Entry e : entries) {
            String where = e.folder.isEmpty() ? e.category : e.folder + "   " + e.category;
            items.add(new Picker.Item<>(e.name, where, e.icon, e));
        }
        // ">" or "@": the functions of the script in the current tab
        List<Picker.Item<Object>> fnItems = new ArrayList<>();
        int pre = -1;
        String empty = "Functions: there's no script in the current tab";
        if (code != null) {
            String text = code.text();
            List<Functions.Fn> fns = Functions.parse(text);
            for (Functions.Fn f : fns)
                fnItems.add(new Picker.Item<>(f.name, f.kind + "  :" + f.line, null, f));
            pre = Functions.enclosing(fns, Functions.lineOf(text, code.caret()));
            empty = "Functions: no def or class in this script";
        }
        Picker.Alt<Object> alt = new Picker.Alt<>(">@", "Go to function in this script", empty, fnItems, pre, false);
        Picker.show(frame, "Open resource  (" + context.getProject().getName() + ")      > functions in this script",
                items, 0, true, alt,
                v -> {
                    if (v instanceof Entry) {
                        Entry e = (Entry) v;
                        open(context, frame, e.path, e.name, -1);
                    } else if (v instanceof Functions.Fn && code != null) {
                        code.focus();
                        code.caret(((Functions.Fn) v).offset);
                    }
                }, null);
    }

    private static List<Entry> collect(DesignerContext context) {
        List<Entry> out = new ArrayList<>();
        for (Object o : context.getProject().getResources()) {
            Resource r = (Resource) o;
            if (r.isFolder() || r.isModuleFolder() || r.isResourceTypeFolder()) continue;
            ResourcePath p = r.getResourcePath();
            ResourceType t = p.getResourceType();
            boolean singleton = r.isSingletonResource();
            String key = t.moduleId() + "/" + t.typeId();
            String category = TYPE_LABELS.getOrDefault(key, t.typeId());
            String full = String.valueOf(p.getPath());
            String name = p.getName();
            String folder = full.contains("/") ? full.substring(0, full.lastIndexOf('/')) : "";

            DesignerModuleHook hook = null;
            try {
                hook = context.getModule(t.moduleId());
            } catch (RuntimeException ignored) {
                // the platform's own types have no module hook
            }
            if (hook != null) {
                try {
                    String dn = hook.getResourceDisplayName(p);
                    if (dn != null && !dn.isBlank() && singleton) name = dn;
                } catch (RuntimeException ignored) {
                }
            }
            if (name == null || name.isBlank() || singleton) {
                if (name == null || name.isBlank()) name = category;
                folder = "";
            }
            Entry e = new Entry(p, name, folder, category, key.equals("ignition/script-python"), singleton);
            if (hook != null) {
                try {
                    e.icon = hook.getResourceIcon(p);
                } catch (RuntimeException ignored) {
                }
            }
            out.add(e);
        }
        // Singletons (project properties, event scripts, ...) only when the Project Browser has a node to open.
        // (Only the cheap, pruned search here: no full tree walk per singleton.)
        AbstractNavTreeNode root = context.getProjectBrowserRoot();
        out.removeIf(e -> e.singleton && (root == null || find(root, e.path, 0, true) == null));
        // Scripts first, then by type, then by path.
        out.sort(Comparator.comparing((Entry e) -> !e.script)
                .thenComparing(e -> e.category, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(e -> e.folder, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(e -> e.name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /**
     * Open a resource the way a double-click in the Project Browser does, bring its tab to the
     * front and put the cursor in its code (at caret, if caret >= 0). Used by Ctrl+T and by
     * Ctrl+Shift+T. False if the resource isn't in the Project Browser (any more).
     */
    static boolean open(DesignerContext context, Window frame, ResourcePath path, String name, int caret) {
        AbstractResourceNavTreeNode node = findNode(context.getProjectBrowserRoot(), path);
        if (node == null) {
            Toast.show(frame, "Not in the project any more: " + name);
            return false;
        }
        try {
            node.onDoubleClick();
        } catch (RuntimeException ex) {
            LOG.warn("Opening {} failed", path, ex);
            Toast.show(frame, "Couldn't open " + name + ": " + ex.getMessage());
            return true;   // it exists; don't go on to another one
        }
        // The double-click opens a resource that isn't open yet, but doesn't bring an already-open
        // one to the front: select its tab ourselves, then put the cursor in its code. (Retried:
        // a new editor or a workspace switch takes a moment.)
        Ui.retry(60, () -> showEditor(frame, path, caret));
        return true;
    }

    /**
     * Select the editor tab of path (in whichever workspace has it open) and focus its code.
     * True when done: tab selected and code focused, or tab selected and it has no code (a view).
     */
    private static boolean showEditor(Window frame, ResourcePath path, int caret) {
        TabbedResourceWorkspace ws = null;
        for (TabbedResourceWorkspace w : Ui.workspaces(frame))
            if (w.isOpen(path)) {
                ws = w;
                break;
            }
        if (ws == null) return false;   // not open yet
        ResourceEditor<?> ed = (ResourceEditor<?>) ws.findEditor(path).orElse(null);
        if (ed == null) return false;
        // the tab's component is the editor, or one of its ancestors below the tabbed pane
        Component tab = ed;
        while (tab != null && tab.getParent() != ws) tab = tab.getParent();
        int i = tab == null ? -1 : ws.indexOfComponent(tab);
        if (i >= 0 && ws.getSelectedIndex() != i) ws.setSelectedIndex(i);
        if (!ed.isShowing()) return false;   // workspace switch or tab change still on its way
        Code code = Code.find(ed, true);
        if (code == null) return Code.find(ed, false) == null;   // no code at all: done
        code.focus();
        if (caret >= 0) code.caret(caret);
        return true;
    }

    /**
     * The Project Browser node of a resource. First only into branches whose resource path leads to
     * the target; if that finds nothing, a full search (depth-limited).
     */
    static AbstractResourceNavTreeNode findNode(AbstractNavTreeNode root, ResourcePath target) {
        if (root == null) return null;
        AbstractResourceNavTreeNode n = find(root, target, 0, true);
        return n != null ? n : find(root, target, 0, false);
    }

    private static AbstractResourceNavTreeNode find(AbstractNavTreeNode n, ResourcePath target, int depth,
                                                    boolean prune) {
        if (depth > 16) return null;
        if (n instanceof AbstractResourceNavTreeNode) {
            ResourcePath p = ((AbstractResourceNavTreeNode) n).getResourcePath();
            if (target.equals(p)) return (AbstractResourceNavTreeNode) n;
            if (prune && p != null && !p.isAncestorOf(target)) return null;
        }
        int count;
        try {
            count = n.getChildCount();
        } catch (RuntimeException ex) {
            return null;
        }
        for (int i = 0; i < count; i++) {
            AbstractResourceNavTreeNode found = find(n.getChildAt(i), target, depth + 1, prune);
            if (found != null) return found;
        }
        return null;
    }
}
