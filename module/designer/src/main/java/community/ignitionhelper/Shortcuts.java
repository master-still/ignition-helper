package community.ignitionhelper;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import javax.swing.KeyStroke;

/**
 * Every action the module has, its default keys, and the keys in use (defaults plus the user's
 * changes). Pure: no Designer classes, so the self-tests cover parsing, lookup, saving and the
 * checks the shortcuts window makes. Instances are immutable; a change makes a new one.
 *
 * <p>Saved form (one line per action that differs from its defaults; empty = turned off):
 * <pre>occ.next=ctrl D, ctrl shift D
 * line.delete=</pre>
 */
final class Shortcuts {
    static final int MODS = InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK
            | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK | InputEvent.ALT_GRAPH_DOWN_MASK;

    // action ids (also the keys in the saved file: never rename one)
    static final String TAB_NEXT = "tab.next", TAB_PREV = "tab.prev", TAB_LAST = "tab.last";
    static final String TAB_CLOSE = "tab.close", TAB_REOPEN = "tab.reopen", QUICK_OPEN = "quickOpen";
    static final String FN_NEXT = "fn.next", FN_PREV = "fn.prev", FN_LIST = "fn.list";
    static final String DEF_GOTO = "def.goto", DEF_PEEK = "def.peek";
    static final String OCC_NEXT = "occ.next", OCC_ALL = "occ.all";
    static final String LINE_COPY_DOWN = "line.copyDown", LINE_COPY_UP = "line.copyUp", LINE_DELETE = "line.delete";
    static final String SAVE_GUARD = "save.guard";

    /** "tab.3" for the 3rd tab (1..8). */
    static String tab(int n) {
        return "tab." + n;
    }

    /** The tab number of a tab.N action, or -1. */
    static int tabNumber(String id) {
        if (id == null || !id.matches("tab\\.[1-8]")) return -1;
        return id.charAt(4) - '0';
    }

    static final class Action {
        final String id;
        final String group;
        final String label;
        /** Where it acts, for the shortcuts window. */
        final String where;
        final List<KeyStroke> defaults;

        Action(String id, String group, String label, String where, String... defaults) {
            this.id = id;
            this.group = group;
            this.label = label;
            this.where = where;
            List<KeyStroke> ks = new ArrayList<>();
            for (String d : defaults) ks.add(parse(d));
            this.defaults = Collections.unmodifiableList(ks);
        }
    }

    static final String IN_CODE = "In a script";
    static final String IN_DESIGNER = "Designer window";

    static final List<Action> ACTIONS;

    static {
        List<Action> a = new ArrayList<>();
        a.add(new Action(TAB_NEXT, "Tabs", "Next tab", IN_DESIGNER, "ctrl TAB", "ctrl PAGE_DOWN"));
        a.add(new Action(TAB_PREV, "Tabs", "Previous tab", IN_DESIGNER, "ctrl shift TAB", "ctrl PAGE_UP"));
        for (int i = 1; i <= 8; i++)
            a.add(new Action(tab(i), "Tabs", "Go to tab " + i + (i == 2 ? " (Vision's Customizer 2 keeps it on windows and views)" : ""),
                    IN_DESIGNER, "ctrl " + i));
        a.add(new Action(TAB_LAST, "Tabs", "Go to the last tab", IN_DESIGNER, "ctrl 9"));
        a.add(new Action(TAB_CLOSE, "Tabs", "Close tab", IN_DESIGNER, "ctrl W"));
        a.add(new Action(TAB_REOPEN, "Tabs", "Reopen closed tab", IN_DESIGNER, "ctrl shift T"));
        a.add(new Action(QUICK_OPEN, "Tabs", "Quick open by name (type > for this script's functions)", IN_DESIGNER, "ctrl T"));
        a.add(new Action(FN_NEXT, "Navigate", "Next def / class", IN_CODE, "ctrl shift DOWN"));
        a.add(new Action(FN_PREV, "Navigate", "Previous def / class", IN_CODE, "ctrl shift UP"));
        a.add(new Action(FN_LIST, "Navigate", "Go to function (list)", IN_CODE, "ctrl shift O", "ctrl F12"));
        a.add(new Action(DEF_GOTO, "Navigate", "Go to definition", IN_CODE, "F12"));
        a.add(new Action(DEF_PEEK, "Navigate", "Peek definition", IN_CODE, "alt F12"));
        a.add(new Action(OCC_NEXT, "Edit", "Add next occurrence (several cursors)", IN_CODE, "ctrl D", "ctrl shift D"));
        a.add(new Action(OCC_ALL, "Edit", "Select all occurrences (several cursors)", IN_CODE, "ctrl F2", "ctrl shift L"));
        a.add(new Action(LINE_COPY_DOWN, "Edit", "Copy line down", IN_CODE, "alt shift DOWN"));
        a.add(new Action(LINE_COPY_UP, "Edit", "Copy line up", IN_CODE, "alt shift UP"));
        a.add(new Action(LINE_DELETE, "Edit", "Delete line", IN_CODE, "ctrl shift DELETE"));
        a.add(new Action(SAVE_GUARD, "Save", "Save with the tabs/spaces check (then the Designer's Ctrl+S)", IN_DESIGNER, "ctrl S"));
        ACTIONS = Collections.unmodifiableList(a);
    }

    static Action action(String id) {
        for (Action a : ACTIONS) if (a.id.equals(id)) return a;
        return null;
    }

    private final Map<String, List<KeyStroke>> keys;
    private final Map<KeyStroke, String> byStroke;

    private Shortcuts(Map<String, List<KeyStroke>> keys) {
        this.keys = keys;
        Map<KeyStroke, String> m = new HashMap<>();
        for (Action a : ACTIONS)
            for (KeyStroke ks : keys.get(a.id)) m.putIfAbsent(ks, a.id);
        this.byStroke = m;
    }

    static Shortcuts defaults() {
        Map<String, List<KeyStroke>> k = new LinkedHashMap<>();
        for (Action a : ACTIONS) k.put(a.id, a.defaults);
        return new Shortcuts(k);
    }

    /**
     * The defaults with the saved changes applied. Unknown action ids and keys that can't be
     * read are skipped, and described in {@code problems} (may be null).
     */
    static Shortcuts load(Properties saved, List<String> problems) {
        Map<String, List<KeyStroke>> k = new LinkedHashMap<>();
        for (Action a : ACTIONS) {
            String v = saved.getProperty(a.id);
            if (v == null) {
                k.put(a.id, a.defaults);
                continue;
            }
            List<KeyStroke> ks = new ArrayList<>();
            for (String part : v.split(",")) {
                String p = part.trim();
                if (p.isEmpty()) continue;
                KeyStroke s = parse(p);
                if (s == null || problem(s) != null) {
                    if (problems != null) problems.add(a.id + ": can't use \"" + p + "\"");
                    continue;
                }
                if (!ks.contains(s)) ks.add(s);
            }
            k.put(a.id, Collections.unmodifiableList(ks));
        }
        if (problems != null)
            for (String name : saved.stringPropertyNames())
                if (action(name) == null) problems.add("unknown action \"" + name + "\" ignored");
        return new Shortcuts(k);
    }

    /** Only the actions whose keys differ from the defaults. */
    Properties toProperties() {
        Properties p = new Properties();
        for (Action a : ACTIONS) {
            List<KeyStroke> ks = keys.get(a.id);
            if (ks.equals(a.defaults)) continue;
            List<String> parts = new ArrayList<>();
            for (KeyStroke s : ks) parts.add(store(s));
            p.setProperty(a.id, String.join(", ", parts));
        }
        return p;
    }

    /** The action bound to this key (extended modifiers), or null. */
    String actionFor(int keyCode, int modifiersEx) {
        return byStroke.get(KeyStroke.getKeyStroke(keyCode, modifiersEx & MODS));
    }

    String actionFor(KeyStroke ks) {
        return byStroke.get(normalize(ks));
    }

    List<KeyStroke> keys(String id) {
        List<KeyStroke> k = keys.get(id);
        return k == null ? Collections.emptyList() : k;
    }

    /** A copy with these keys for one action (an empty list turns it off). */
    Shortcuts with(String id, List<KeyStroke> ks) {
        Map<String, List<KeyStroke>> k = new LinkedHashMap<>(keys);
        List<KeyStroke> norm = new ArrayList<>();
        for (KeyStroke s : ks) {
            KeyStroke n = normalize(s);
            if (!norm.contains(n)) norm.add(n);
        }
        k.put(id, Collections.unmodifiableList(norm));
        return new Shortcuts(k);
    }

    /** A copy with this key added to the action and taken away from any other action. */
    Shortcuts withAdded(String id, KeyStroke ks) {
        KeyStroke n = normalize(ks);
        Shortcuts s = this;
        String other = actionFor(n);
        if (other != null && !other.equals(id)) {
            List<KeyStroke> rest = new ArrayList<>(keys(other));
            rest.remove(n);
            s = s.with(other, rest);
        }
        List<KeyStroke> mine = new ArrayList<>(s.keys(id));
        if (!mine.contains(n)) mine.add(n);
        return s.with(id, mine);
    }

    boolean isDefault(String id) {
        Action a = action(id);
        return a != null && keys(id).equals(a.defaults);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Shortcuts && ((Shortcuts) o).keys.equals(keys);
    }

    @Override
    public int hashCode() {
        return keys.hashCode();
    }

    // --- key strokes ------------------------------------------------------------------------

    private static KeyStroke normalize(KeyStroke ks) {
        return KeyStroke.getKeyStroke(ks.getKeyCode(), ks.getModifiers() & MODS);
    }

    /** "ctrl shift D" → key stroke (the KeyStroke.getKeyStroke text form), or null. */
    static KeyStroke parse(String s) {
        if (s == null || s.isBlank()) return null;
        KeyStroke ks = KeyStroke.getKeyStroke(s.trim());
        return ks == null ? null : normalize(ks);
    }

    /** The saved form: "ctrl shift D". */
    static String store(KeyStroke ks) {
        return ks.toString().replace("pressed ", "").trim();
    }

    /** For people: "Ctrl+Shift+D". */
    static String text(KeyStroke ks) {
        StringBuilder b = new StringBuilder();
        int m = ks.getModifiers();
        if ((m & InputEvent.CTRL_DOWN_MASK) != 0) b.append("Ctrl+");
        if ((m & InputEvent.ALT_DOWN_MASK) != 0) b.append("Alt+");
        if ((m & InputEvent.ALT_GRAPH_DOWN_MASK) != 0) b.append("AltGr+");
        if ((m & InputEvent.SHIFT_DOWN_MASK) != 0) b.append("Shift+");
        if ((m & InputEvent.META_DOWN_MASK) != 0) b.append("Meta+");
        return b.append(KeyEvent.getKeyText(ks.getKeyCode())).toString();
    }

    static String text(List<KeyStroke> ks) {
        if (ks.isEmpty()) return "(off)";
        List<String> t = new ArrayList<>();
        for (KeyStroke s : ks) t.add(text(s));
        return String.join(",  ", t);
    }

    static boolean isModifierKey(int code) {
        return code == KeyEvent.VK_SHIFT || code == KeyEvent.VK_CONTROL || code == KeyEvent.VK_ALT
                || code == KeyEvent.VK_META || code == KeyEvent.VK_ALT_GRAPH || code == KeyEvent.VK_CAPS_LOCK
                || code == KeyEvent.VK_WINDOWS || code == KeyEvent.VK_CONTEXT_MENU || code == KeyEvent.VK_UNDEFINED;
    }

    /** Why this key can't be a shortcut, or null if it can. */
    static String problem(KeyStroke ks) {
        int code = ks.getKeyCode();
        if (isModifierKey(code)) return "That's only a modifier. Hold Ctrl, Alt or Shift and press another key.";
        boolean fkey = code >= KeyEvent.VK_F1 && code <= KeyEvent.VK_F12 || code >= KeyEvent.VK_F13 && code <= KeyEvent.VK_F24;
        int m = ks.getModifiers();
        boolean command = (m & (InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0;
        if (!command && !fkey)
            return text(ks) + " needs Ctrl or Alt: without them it's a key you type or edit with.";
        return null;
    }

    private static final Map<KeyStroke, String> COMMON = new HashMap<>();

    static {
        String[][] common = {
                {"ctrl C", "Copy"}, {"ctrl V", "Paste"}, {"ctrl X", "Cut"}, {"ctrl Z", "Undo"},
                {"ctrl Y", "Redo"}, {"ctrl shift Z", "Redo"}, {"ctrl A", "Select all"}, {"ctrl F", "Find"},
                {"ctrl G", "Go to line"}, {"ctrl N", "New"}, {"ctrl SLASH", "Toggle comment"},
                {"ctrl S", "Save"}, {"ctrl shift S", "Save all"}, {"F1", "Help"}, {"alt F4", "Close the window"},
        };
        for (String[] c : common) COMMON.put(parse(c[0]), c[1]);
    }

    /** A warning for keys people expect to do something else (null if none). */
    static String commonUse(KeyStroke ks) {
        String what = COMMON.get(normalize(ks));
        if (what != null) return text(ks) + " is normally " + what + ".";
        int m = ks.getModifiers() & MODS;
        int code = ks.getKeyCode();
        if (m == InputEvent.ALT_DOWN_MASK && code >= KeyEvent.VK_A && code <= KeyEvent.VK_Z)
            return text(ks) + " can open a Designer menu (Alt+letter).";
        return null;
    }
}
