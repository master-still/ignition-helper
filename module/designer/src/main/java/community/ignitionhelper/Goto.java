package community.ignitionhelper;

import java.awt.Component;
import java.awt.Window;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import javax.swing.SwingUtilities;

import com.inductiveautomation.ignition.common.ImmutableBytes;
import com.inductiveautomation.ignition.common.resourcecollection.Resource;
import com.inductiveautomation.ignition.common.resourcecollection.ResourcePath;
import com.inductiveautomation.ignition.common.resourcecollection.ResourceType;
import com.inductiveautomation.ignition.designer.model.DesignerContext;
import com.inductiveautomation.ignition.designer.tabbedworkspace.ResourceEditor;
import com.inductiveautomation.ignition.designer.tabbedworkspace.TabbedResourceWorkspace;

/**
 * F12 (go to definition) and Alt+F12 (peek definition), the usual code-editor keys. Finds the Project Library
 * script and the def/class/assignment a name refers to ({@link Definitions} does the parsing),
 * reading an open script's editor (unsaved edits included) or else the script's saved code.
 */
final class Goto {
    /** Project Library scripts: resource type ignition/script-python, code in the "code.py" data. */
    static final ResourceType SCRIPT = new ResourceType("ignition", "script-python");
    private static final String CODE_KEY = "code.py";

    /** Where a name is defined. path is null for a script that isn't a library resource (an event script). */
    static final class Target {
        final ResourcePath path;
        final String where;     // "folder.script_b" or "this script"
        final String label;     // the name as written, e.g. folder.script_b.some_function
        final String text;      // the whole script
        final int offset;       // of the def/class keyword, or the assignment
        final boolean local;    // in the script it was asked from
        final boolean whole;    // the name is the script itself (nothing to highlight)

        Target(ResourcePath path, String where, String label, String text, int offset, boolean local) {
            this(path, where, label, text, offset, local, false);
        }

        Target(ResourcePath path, String where, String label, String text, int offset, boolean local, boolean whole) {
            this.path = path;
            this.where = where;
            this.label = label;
            this.text = text;
            this.offset = offset;
            this.local = local;
            this.whole = whole;
        }

        int[] lines() {
            return whole ? new int[] {0, -1} : Definitions.extent(text, offset);
        }
    }

    private Goto() {
    }

    /** F12 / Alt+F12 in a code editor. */
    static void run(DesignerContext context, Code code, boolean peek) {
        Window frame = context.getFrame();
        Window window = SwingUtilities.getWindowAncestor(code.comp);
        ResourcePath current = resourceOf(code.comp);
        StringBuilder why = new StringBuilder();
        Target t = resolve(context, frame, code.text(), code.caret(), current, why);
        if (t == null) {
            Toast.show(window, why.toString());
            return;
        }
        if (peek) Peek.show(context, code, current, t);
        else go(context, code, current, t);
    }

    /** Jump: in the same script move the caret, else open the script there (like Ctrl+T does). */
    static void go(DesignerContext context, Code source, ResourcePath sourcePath, Target t) {
        if (t.local || (t.path != null && t.path.equals(sourcePath))) {
            source.focus();
            source.caret(t.offset);
            return;
        }
        QuickOpen.open(context, context.getFrame(), t.path, t.where, t.offset);
    }

    /**
     * The definition of the name at caret in text (the script at current, or null if it isn't a
     * library script). Null with the reason in why if there's none to go to.
     */
    static Target resolve(DesignerContext context, Window frame, String text, int caret, ResourcePath current,
                          StringBuilder why) {
        String dotted = Definitions.dottedNameAt(text, caret);
        if (dotted == null) {
            why.append("Put the cursor on a name first");
            return null;
        }
        String name = Definitions.expandImports(dotted, Definitions.imports(text));
        boolean qualified = name.indexOf('.') >= 0;

        // a plain name: this script first (code editors look in the local scope first too)
        if (!qualified) {
            int off = Definitions.findLocal(text, name);
            if (off >= 0) return new Target(current, "this script", dotted, text, off, true);
        }
        String missing = null;
        for (Definitions.Split s : Definitions.splits(name)) {
            ResourcePath path = new ResourcePath(SCRIPT, s.script);
            String src = path.equals(current) ? text : scriptText(context, frame, path);
            if (src == null) continue;   // no library script by that name
            int off = Definitions.find(src, s.symbol);
            if (off >= 0) return new Target(path, s.script.replace('/', '.'), dotted, src, off, false, s.symbol.isEmpty());
            if (missing == null)
                missing = s.symbol + " isn't defined at the top level of " + s.script.replace('/', '.');
        }
        // a.b where a isn't a library script: self.method, Class.method in this script
        if (qualified) {
            int off = Definitions.findLocal(text, name);
            if (off >= 0) return new Target(current, "this script", dotted, text, off, true);
        }
        why.append(missing != null ? missing
                : "No definition of " + dotted + " in the project library or this script");
        return null;
    }

    /** A library script's code: from its open editor if it's open (unsaved edits too), else as saved. */
    static String scriptText(DesignerContext context, Window frame, ResourcePath path) {
        if (frame != null) {
            for (TabbedResourceWorkspace w : Ui.workspaces(frame)) {
                if (!w.isOpen(path)) continue;
                Object ed = w.findEditor(path).orElse(null);
                Code c = ed instanceof Component ? Code.find((Component) ed, false) : null;
                if (c != null) return c.text();
            }
        }
        Optional<?> r = context.getProject().getResource(path);
        if (r.isEmpty()) return null;
        Resource res = (Resource) r.get();
        if (res.isFolder()) return null;
        Optional<?> data = res.getData(CODE_KEY);
        if (data.isEmpty()) return null;
        return ((ImmutableBytes) data.get()).getBytesAsString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    /** The resource of the editor tab c is in, or null (an event script, the script console, ...). */
    static ResourcePath resourceOf(Component c) {
        ResourceEditor<?> ed = (ResourceEditor<?>) SwingUtilities.getAncestorOfClass(ResourceEditor.class, c);
        try {
            return ed == null ? null : ed.getResourcePath();
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
