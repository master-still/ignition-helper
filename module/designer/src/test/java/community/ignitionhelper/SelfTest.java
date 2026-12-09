package community.ignitionhelper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Self-tests of the pure logic, no test library: `java ... SelfTest [indent-sample.py]`.
 * Exit code 1 if anything fails.
 */
public final class SelfTest {
    private static int failures;

    /** The cases of ../tests/indent-sample.py (kept here so the test runs without the repo). */
    private static final String SAMPLE = String.join("\n",
            "def ok():",
            "\treturn 1",
            "",
            "def spaces():",
            "    x = 1",
            "    if x:",
            "        return x",
            "",
            "def mixed():",
            "\tif True:",
            "\t    y = 2",
            "\t\treturn y",
            "",
            "def continuation():",
            "\tz = foo(1,",
            "\t        2)",
            "\tw = 1 + \\",
            "          2",
            "\ts = \"\"\"doc",
            "    keep these spaces",
            "\t\"\"\"",
            "\treturn z",
            "",
            "def comments():",
            "\t# fine",
            "    # comment-only line: ignored",
            "\treturn 0",
            "",
            "def leftover():",
            "\t   x = 3",
            "\treturn x",
            "");

    public static void main(String[] args) throws Exception {
        indentSample("embedded sample", SAMPLE);
        if (args.length > 0) {
            String file = new String(Files.readAllBytes(Path.of(args[0])), StandardCharsets.UTF_8)
                    .replace("\r\n", "\n");
            indentSample(args[0], file);
        }
        indentUnits();
        functions();
        fuzzy();
        definitions();
        lineCopy();
        deleteLine();
        shortcuts();
        multiCursor();
        guideText();
        snippets();
        System.out.println(failures == 0 ? "SELFTEST PASS" : "SELFTEST FAIL: " + failures + " check(s)");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void indentSample(String name, String text) {
        IndentGuard.Result r = IndentGuard.check(text);
        eq(name + ": flagged lines", List.of(5, 6, 7, 11, 30), r.bad);
        eq(name + ": leftover lines", List.of(30), List.copyOf(r.leftover));
        eq(name + ": unit", 4, r.unit);
        String[] out = r.convertedText().split("\n", -1);
        eq(name + ": line 5", "\tx = 1", out[4]);
        eq(name + ": line 7", "\t\treturn x", out[6]);
        eq(name + ": line 11", "\t\ty = 2", out[10]);
        eq(name + ": line 16 (bracket continuation) untouched", "\t        2)", out[15]);
        eq(name + ": line 18 (backslash continuation) untouched", "          2", out[17]);
        eq(name + ": line 20 (inside string) untouched", "    keep these spaces", out[19]);
        eq(name + ": line 26 (comment) untouched", "    # comment-only line: ignored", out[25]);
        eq(name + ": line 30 keeps its 3 spaces", "\t   x = 3", out[29]);
        // the sample already fails in Jython (leftover(): tab + 3 spaces, then a tab), so converting is allowed
        eq(name + ": safe to convert", true, r.safe());
        // converted again: only the leftover line is left
        eq(name + ": converted text re-check", List.of(30), IndentGuard.check(r.convertedText()).bad);
    }

    private static void indentUnits() {
        IndentGuard.Result r = IndentGuard.check("def f():\n  a = 1\n  if a:\n    b = 2\n");
        eq("2-space file: unit", 2, r.unit);
        eq("2-space file: converted", "def f():\n\ta = 1\n\tif a:\n\t\tb = 2\n", r.convertedText());
        r = IndentGuard.check("def f():\n\treturn '''\n    text\n'''\n");
        eq("triple-quoted string body ignored", List.of(), r.bad);
        r = IndentGuard.check("x = {'a': 1,\n     'b': 2}\ny = 3\n");
        eq("dict continuation ignored", List.of(), r.bad);
        r = IndentGuard.check("s = 'it''s'  # (\n    z = 1\n");
        eq("bracket in a comment doesn't open a continuation", List.of(2), r.bad);
        eq("lineList", "lines 1, 2, 3, 4, 5, 6, ... (8 lines)", IndentGuard.lineList(List.of(1, 2, 3, 4, 5, 6, 7, 8)));

        // Block safety. Checked in Ignition's own Jython 2.7.4: a tab reaches column 8, so the
        // 8-space line below is OUTSIDE "if x:" ("z ran" prints); 1 tab = 4 spaces would move it
        // inside, silently. Such a script must not be converted.
        r = IndentGuard.check("x = False\nif True:\n\tif x:\n\t\tprint 'inside'\n        print 'z ran'\n");
        eq("mixed tab/8 spaces: flagged", List.of(5), r.bad);
        eq("mixed tab/8 spaces: would move line 5", List.of(5), r.moved);
        eq("mixed tab/8 spaces: not safe", false, r.safe());
        r = IndentGuard.check("if a:\n\tb = 1\n        c = 2\n");
        eq("tab line then 8 spaces, same block today: would move", List.of(3), r.moved);
        r = IndentGuard.check("def f():\n    a = 1\n    if a:\n        b = 2\n      # c\n    return a\n");
        eq("spaces only: safe", true, r.safe());
        r = IndentGuard.check("def f():\n  a = 1\n  if a:\n     b = 2\n  return a\n");
        eq("spaces only, leftover: safe", true, r.safe());
        r = IndentGuard.check("def f():\n\t   y = 1\n\tz = 2\n");
        eq("already an IndentationError: flagged", List.of(2), r.bad);
        eq("already an IndentationError: converting allowed", true, r.safe());
        eq("pyColumn", List.of(0, 8, 8, 12, 16, 9), List.of(IndentGuard.pyColumn(""), IndentGuard.pyColumn("\t"),
                IndentGuard.pyColumn("    \t"), IndentGuard.pyColumn("\t    "), IndentGuard.pyColumn("\t\t"),
                IndentGuard.pyColumn("\t ")));

        // The check before writing: same lines, only the indents differ.
        r = IndentGuard.check("def f():\n    a = 1\n    return a\n");
        eq("only indents changed: a normal conversion passes", true,
                IndentGuard.onlyIndentChanged(r.oldLines, r.newLines));
        eq("only indents changed: a cut-off result fails", false,
                IndentGuard.onlyIndentChanged(r.oldLines, java.util.Arrays.copyOf(r.newLines, 2)));
        eq("only indents changed: a changed line fails", false,
                IndentGuard.onlyIndentChanged(new String[] {"def f():", "    a = 1"}, new String[] {"def f():", "\ta = 2"}));
        eq("only indents changed: a moved line fails", false,
                IndentGuard.onlyIndentChanged(new String[] {"a", "b"}, new String[] {"b", "a"}));
    }

    private static void functions() {
        String text = String.join("\n",
                "import system",
                "class Outer:",
                "\tdef inner(self):",
                "\t\tpass",
                "\tclass Deep:",
                "\t\tdef deeper(self): pass",
                "def top():",
                "\treturn 1",
                "");
        List<Functions.Fn> fns = Functions.parse(text);
        eq("function names", List.of("Outer", "Outer.inner", "Outer.Deep", "Outer.Deep.deeper", "top"),
                fns.stream().map(f -> f.name).collect(Collectors.toList()));
        eq("function lines", List.of(2, 3, 5, 6, 7), fns.stream().map(f -> f.line).collect(Collectors.toList()));
        eq("offset of the def keyword", text.indexOf("def inner"), fns.get(1).offset);
        eq("next from line 1", 0, Functions.neighbour(fns, 1, 1));
        eq("next from line 3", 2, Functions.neighbour(fns, 3, 1));
        eq("prev from line 3", 0, Functions.neighbour(fns, 3, -1));
        eq("no next after the last", -1, Functions.neighbour(fns, 7, 1));
        eq("no prev before the first", -1, Functions.neighbour(fns, 2, -1));
        eq("enclosing at line 4", 1, Functions.enclosing(fns, 4));
        eq("lineOf", 3, Functions.lineOf(text, text.indexOf("def inner")));
    }

    private static void definitions() {
        String a = "x = folder.script_b.some_function(1, 2.5)";
        eq("name at caret (on the function)", "folder.script_b.some_function",
                Definitions.dottedNameAt(a, a.indexOf("some_function") + 3));
        eq("name at caret (on the script)", "folder.script_b", Definitions.dottedNameAt(a, a.indexOf("script_b") + 1));
        eq("name at caret (just after the name)", "folder.script_b.some_function",
                Definitions.dottedNameAt(a, a.indexOf("(")));
        eq("number isn't a name", null, Definitions.dottedNameAt(a, a.indexOf("2.5") + 1));
        eq("no name at caret", null, Definitions.dottedNameAt(a, a.indexOf(",") + 1));
        String b = "foo().bar";
        eq("call result.attr stops at ')'", "bar", Definitions.dottedNameAt(b, b.length()));

        eq("splits, longest script first", "[a/b/c|, a/b|c, a|b.c]", Definitions.splits("a.b.c").toString());

        String imp = String.join("\n",
                "import folder.script_b as sb",
                "from folder import script_c",
                "from folder.script_d import (helper, other as o)  # comment",
                "import system");
        java.util.Map<String, String> al = Definitions.imports(imp);
        eq("import x as y", "folder.script_b.fn", Definitions.expandImports("sb.fn", al));
        eq("from x import y", "folder.script_c.fn", Definitions.expandImports("script_c.fn", al));
        eq("from x import (y, z as w)", "folder.script_d.other", Definitions.expandImports("o", al));
        eq("from x import y (function)", "folder.script_d.helper", Definitions.expandImports("helper", al));
        eq("plain import unchanged", "system.tag.readBlocking", Definitions.expandImports("system.tag.readBlocking", al));

        String lib = String.join("\n",
                "LIMIT = 10",
                "def some_function(a,",
                "\t\tb):",
                "\tif a:",
                "",
                "\t\treturn b",
                "\t# trailing comment",
                "",
                "class Outer:",
                "\tdef inner(self):",
                "\t\treturn self.helper()",
                "\tdef helper(self):",
                "\t\treturn 1",
                "x = [1,",
                "     2]",
                "");
        eq("find def", lib.indexOf("def some_function"), Definitions.find(lib, "some_function"));
        eq("find nested def", lib.indexOf("def inner"), Definitions.find(lib, "Outer.inner"));
        eq("find assignment", 0, Definitions.find(lib, "LIMIT"));
        eq("'==' isn't an assignment", -1, Definitions.find("LIMIT == 3\n", "LIMIT"));
        eq("find script itself", 0, Definitions.find(lib, ""));
        eq("find missing", -1, Definitions.find(lib, "nope"));
        eq("local self.method", lib.indexOf("def helper"), Definitions.findLocal(lib, "self.helper"));
        eq("local bare method name", lib.indexOf("def inner"), Definitions.findLocal(lib, "inner"));
        eq("extent of a def (signature over 2 lines, blank line inside)", "[1, 5]",
                java.util.Arrays.toString(Definitions.extent(lib, Definitions.find(lib, "some_function"))));
        eq("extent of a class", "[8, 12]", java.util.Arrays.toString(Definitions.extent(lib, Definitions.find(lib, "Outer"))));
        eq("extent of a multi-line assignment", "[13, 14]",
                java.util.Arrays.toString(Definitions.extent(lib, Definitions.find(lib, "x"))));
    }

    private static void lineCopy() {
        String t = "a = 1\nb = 2\nc = 3";
        // caret in "b = 2" (offset 7): copy down puts the copy under it, caret on the copy
        eq("copy down, caret", "11:\nb = 2|13-13", LineCopy.copy(t, 7, 7, true).toString());
        eq("copy up, caret stays", "6:b = 2\n|7-7", LineCopy.copy(t, 7, 7, false).toString());
        eq("copy down, last line without newline", "17:\nc = 3|20-20", LineCopy.copy(t, 14, 14, true).toString());
        eq("copy up, first line", "0:a = 1\n|0-0", LineCopy.copy(t, 0, 0, false).toString());
        eq("copy down, selection over 2 lines", "11:\na = 1\nb = 2|14-21", LineCopy.copy(t, 2, 9, true).toString());
        eq("selection ending at a line start skips that line", "5:\na = 1|6-12", LineCopy.copy(t, 0, 6, true).toString());
        eq("caret at end of a line", "5:\na = 1|11-11", LineCopy.copy(t, 5, 5, true).toString());
        eq("empty text", "0:\n|1-1", LineCopy.copy("", 0, 0, true).toString());
        eq("reversed selection", "11:\na = 1\nb = 2|14-21", LineCopy.copy(t, 9, 2, true).toString());
    }

    private static void shortcuts() {
        int ctrl = java.awt.event.InputEvent.CTRL_DOWN_MASK, shift = java.awt.event.InputEvent.SHIFT_DOWN_MASK,
                alt = java.awt.event.InputEvent.ALT_DOWN_MASK;
        int vkD = java.awt.event.KeyEvent.VK_D, f12 = java.awt.event.KeyEvent.VK_F12;
        Shortcuts d = Shortcuts.defaults();
        eq("default Ctrl+D", Shortcuts.OCC_NEXT, d.actionFor(vkD, ctrl));
        eq("default Ctrl+Shift+D", Shortcuts.OCC_NEXT, d.actionFor(vkD, ctrl | shift));
        eq("default F12", Shortcuts.DEF_GOTO, d.actionFor(f12, 0));
        eq("default Alt+F12", Shortcuts.DEF_PEEK, d.actionFor(f12, alt));
        eq("default Ctrl+F12", Shortcuts.FN_LIST, d.actionFor(f12, ctrl));
        eq("default Ctrl+3", "tab.3", d.actionFor(java.awt.event.KeyEvent.VK_3, ctrl));
        eq("unbound key", null, d.actionFor(java.awt.event.KeyEvent.VK_Q, ctrl));
        eq("no default key used twice", true, java.util.stream.Stream.of(Shortcuts.ACTIONS.toArray(new Shortcuts.Action[0]))
                .mapToLong(a -> a.defaults.size()).sum() == Shortcuts.ACTIONS.stream().flatMap(a -> a.defaults.stream()).distinct().count());
        eq("every default parses", true, Shortcuts.ACTIONS.stream().allMatch(a -> a.defaults.stream().allMatch(java.util.Objects::nonNull)));
        eq("tab number", 3, Shortcuts.tabNumber("tab.3"));
        eq("not a tab number", -1, Shortcuts.tabNumber("tab.next"));

        javax.swing.KeyStroke csDel = Shortcuts.parse("ctrl shift DELETE");
        eq("store form", "shift ctrl DELETE", Shortcuts.store(csDel));
        eq("store round trip", csDel, Shortcuts.parse(Shortcuts.store(csDel)));
        eq("text form", "Ctrl+Shift+Delete", Shortcuts.text(csDel));
        eq("defaults save nothing", "{}", d.toProperties().toString());

        java.util.Properties p = new java.util.Properties();
        p.setProperty(Shortcuts.OCC_NEXT, "alt N");
        p.setProperty(Shortcuts.LINE_DELETE, "");
        p.setProperty("no.such", "ctrl Q");
        p.setProperty(Shortcuts.FN_LIST, "ctrl F12, Q, nonsense key");
        List<String> problems = new java.util.ArrayList<>();
        Shortcuts s = Shortcuts.load(p, problems);
        eq("changed key works", Shortcuts.OCC_NEXT, s.actionFor(java.awt.event.KeyEvent.VK_N, alt));
        eq("old default gone", null, s.actionFor(vkD, ctrl));
        eq("empty = off", "(off)", Shortcuts.text(s.keys(Shortcuts.LINE_DELETE)));
        eq("bad keys skipped, good one kept", Shortcuts.FN_LIST, s.actionFor(f12, ctrl));
        eq("problems reported", 3, problems.size());
        Shortcuts back = Shortcuts.load(s.toProperties(), null);
        eq("save and load give the same keys", s, back);

        Shortcuts moved = d.withAdded(Shortcuts.LINE_DELETE, Shortcuts.parse("ctrl D"));
        eq("added key works", Shortcuts.LINE_DELETE, moved.actionFor(vkD, ctrl));
        eq("taken from the other action", "Ctrl+Shift+D", Shortcuts.text(moved.keys(Shortcuts.OCC_NEXT)));
        eq("is default", true, d.isDefault(Shortcuts.OCC_NEXT));
        eq("not default after a change", false, moved.isDefault(Shortcuts.OCC_NEXT));

        eq("plain letter refused", true, Shortcuts.problem(Shortcuts.parse("D")) != null);
        eq("shift+letter refused", true, Shortcuts.problem(Shortcuts.parse("shift D")) != null);
        eq("modifier alone refused", true, Shortcuts.problem(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_CONTROL, ctrl)) != null);
        eq("function key alone allowed", null, Shortcuts.problem(Shortcuts.parse("F5")));
        eq("ctrl+letter allowed", null, Shortcuts.problem(Shortcuts.parse("ctrl Q")));
        eq("Ctrl+C warned", "Ctrl+C is normally Copy.", Shortcuts.commonUse(Shortcuts.parse("ctrl C")));
        eq("Alt+letter warned", true, Shortcuts.commonUse(Shortcuts.parse("alt N")) != null);
        eq("Ctrl+Q not warned", null, Shortcuts.commonUse(Shortcuts.parse("ctrl Q")));
    }

    private static void deleteLine() {
        String t = "a = 1\nb = 2\nc = 3";
        eq("delete a middle line, caret keeps its column", "6+6|8", LineCopy.delete(t, 8, 8).toString());
        eq("delete the first line", "0+6|3", LineCopy.delete(t, 3, 3).toString());
        eq("delete the last line takes the break before it", "11+6|8", LineCopy.delete(t, 14, 14).toString());
        eq("delete the only line", "0+3|0", LineCopy.delete("abc", 1, 1).toString());
        eq("delete every line a selection touches", "0+12|2", LineCopy.delete(t, 2, 9).toString());
        eq("selection ending at a line start keeps that line", "0+6|0", LineCopy.delete(t, 0, 6).toString());
        eq("column clamped to a shorter next line", "0+7|1", LineCopy.delete("abcdef\nx\ny", 5, 5).toString());
    }

    private static void multiCursor() {
        String t = "foo = 1\nfood = foo + foo_x\nprint(foo)";
        eq("word at caret", "[0, 3]", java.util.Arrays.toString(MultiCursor.wordAt(t, 1)));
        eq("word just before the caret", "[0, 3]", java.util.Arrays.toString(MultiCursor.wordAt(t, 3)));
        eq("no word at caret", null, MultiCursor.wordAt(t, 5));
        eq("whole-word matches skip food/foo_x", List.of(0, 15, 33), MultiCursor.all(t, "foo", true));
        eq("substring matches", List.of(0, 8, 15, 21, 33), MultiCursor.all(t, "foo", false));
        eq("no overlapping matches", List.of(0, 2), MultiCursor.all("aaaa", "aa", false));
        List<MultiCursor.Sel> one = List.of(new MultiCursor.Sel(0, 3));
        eq("next after the first", 15, MultiCursor.next(t, "foo", 3, true, one));
        List<MultiCursor.Sel> three = List.of(new MultiCursor.Sel(15, 18), new MultiCursor.Sel(33, 36));
        eq("next wraps to the top", 0, MultiCursor.next(t, "foo", 36, true, three));
        List<MultiCursor.Sel> all3 = List.of(new MultiCursor.Sel(0, 3), new MultiCursor.Sel(15, 18), new MultiCursor.Sel(33, 36));
        eq("none left", -1, MultiCursor.next(t, "foo", 36, true, all3));

        MultiCursor.Result r = MultiCursor.type(t, all3, "b");
        eq("type replaces every selection", "b = 1\nfood = b + foo_x\nprint(b)", r.apply(t));
        eq("carets after typing", "[1, 14, 30]", r.sels.toString());
        String t2 = r.apply(t);
        MultiCursor.Result r2 = MultiCursor.type(t2, r.sels, "ar");
        eq("type at every caret", "bar = 1\nfood = bar + foo_x\nprint(bar)", r2.apply(t2));
        String t3 = r2.apply(t2);
        MultiCursor.Result r3 = MultiCursor.backspace(t3, r2.sels);
        eq("backspace at every caret", "ba = 1\nfood = ba + foo_x\nprint(ba)", r3.apply(t3));
        eq("carets after backspace", "[2, 16, 33]", r3.sels.toString());
        MultiCursor.Result left = MultiCursor.move(t3, r2.sels, -1);
        eq("left moves every caret", "[2, 17, 35]", left.sels.toString());
        MultiCursor.Result del = MultiCursor.delete(t3, left.sels);
        eq("delete at every caret", "ba = 1\nfood = ba + foo_x\nprint(ba)", del.apply(t3));
        eq("cursors keep their order (the last is the main one)", "[7, 3]",
                MultiCursor.type("x foo y foo", List.of(new MultiCursor.Sel(8, 11), new MultiCursor.Sel(2, 5)), "a").sels.toString());
        eq("cursors that would merge give up", null,
                MultiCursor.backspace("ab", List.of(new MultiCursor.Sel(1, 1), new MultiCursor.Sel(2, 2))));
    }

    private static void fuzzy() {
        List<String> names = List.of("Outer.inner", "readTag", "writeTags", "tagReader", "other");
        eq("contains first, then fuzzy", List.of("readTag", "tagReader", "writeTags"),
                Fuzzy.filter(names, "tag", s -> s, false).subList(0, 3).stream().sorted().collect(Collectors.toList()));
        eq("fuzzy letters in order", List.of("writeTags"), Fuzzy.filter(names, "wts", s -> s, false));
        eq("prefix first", List.of("tagReader", "readTag", "writeTags"), Fuzzy.filter(names, "tag", s -> s, true));
        eq("case-insensitive", List.of("Outer.inner"), Fuzzy.filter(names, "OUTER.", s -> s, false));
    }

    private static String ranges(java.util.List<int[]> rs) {
        StringBuilder b = new StringBuilder();
        for (int[] r : rs) b.append('[').append(r[0]).append(',').append(r[1]).append(']');
        return b.toString();
    }

    private static void snippets() {
        java.util.Map<String, String> none = new java.util.HashMap<>();
        // expansion: text, places, the end
        Snippets.Expansion x = Snippets.expand("a${1:x}b$0c", "", none);
        eq("snippet text", "axbc", x.text);
        eq("snippet stops", 2, x.stops.size());
        eq("snippet stop 1", "[1,2]", ranges(x.stops.get(0)));
        eq("snippet end", "[3,3]", ranges(x.stops.get(1)));
        x = Snippets.expand("x = ${2:b} + ${1:a}", "", none);
        eq("snippet Tab order is by number", "[8,9][4,5]", ranges(x.stops.get(0)) + ranges(x.stops.get(1)));
        eq("snippet no $0: end of text", "[9,9]", ranges(x.stops.get(2)));
        x = Snippets.expand("if ${1:x}:\n\t$0", "\t", none);
        eq("snippet indent", "if x:\n\t\t", x.text);
        eq("snippet end after indent", "[8,8]", ranges(x.stops.get(1)));
        x = Snippets.expand("def ${1:work}():\n\tpass\nrun(${1:work})", "", none);
        eq("snippet mirrored", "def work():\n\tpass\nrun(work)", x.text);
        eq("snippet mirrored ranges", "[4,8][22,26]", ranges(x.stops.get(0)));
        eq("snippet repeat without default", "a a", Snippets.expand("${1:a} $1", "", none).text);
        eq("snippet choice", "one!", Snippets.expand("${1|one,two|}!", "", none).text);
        x = Snippets.expand("${1:a${2:b}c}", "", none);
        eq("snippet nested", "abc [0,3] [1,2]", x.text + " " + ranges(x.stops.get(0)) + " " + ranges(x.stops.get(1)));
        eq("snippet escapes", "$1 } \\ $", Snippets.expand("\\$1 \\} \\\\ $", "", none).text);
        eq("snippet python backslash kept", "print \"a\\nb\"", Snippets.expand("print \"a\\nb\"", "", none).text);
        java.util.Map<String, String> vars = Snippets.dateVariables(java.time.LocalDateTime.of(2026, 12, 3, 14, 5, 9));
        eq("snippet date vars", "2026-12-03 14:05:09 Thursday Dec",
                Snippets.expand("$CURRENT_YEAR-${CURRENT_MONTH}-$CURRENT_DATE $CURRENT_HOUR:$CURRENT_MINUTE:$CURRENT_SECOND $CURRENT_DAY_NAME $CURRENT_MONTH_NAME_SHORT", "", vars).text);
        eq("snippet unknown variable", "FOO bar", Snippets.expand("$FOO ${BAR:bar}", "", none).text);
        for (Snippets.Snippet s : Snippets.defaults()) {
            Snippets.Expansion e = Snippets.expand(s.body, "\t", vars);
            eq("starter " + s.trigger + " expands without $ left", false, e.text.contains("${") || e.text.contains("$0"));
        }

        // the trigger before the cursor
        java.util.List<Snippets.Snippet> d = Snippets.defaults();
        eq("trigger found", "tread", String.valueOf(Snippets.triggerAt(d, "x = 1\ntread", 11) == null ? null : Snippets.triggerAt(d, "x = 1\ntread", 11).trigger));
        eq("trigger: member access isn't", null, Snippets.triggerAt(d, "system.tread", 12));
        eq("trigger: longer word isn't", null, Snippets.triggerAt(d, "mytread", 7));
        eq("trigger: inside a word isn't", null, Snippets.triggerAt(d, "treadX", 5));
        eq("trigger: nothing before", null, Snippets.triggerAt(d, "x = ", 4));
        eq("indent of the line", "\t\t", Snippets.indentAt("a\n\t\tfoo", 7));
        eq("indent at start", "", Snippets.indentAt("foo", 0));

        // checks
        eq("starters have no problems", "[]", Snippets.problems(d).toString());
        java.util.List<Snippets.Snippet> bad = new java.util.ArrayList<>();
        bad.add(new Snippets.Snippet("A", "same", "", "x"));
        bad.add(new Snippets.Snippet("B", "same", "", "x"));
        bad.add(new Snippets.Snippet("C", "my snip", "", "x"));
        bad.add(new Snippets.Snippet("D", "1abc", "", "x"));
        bad.add(new Snippets.Snippet("A", "ok", "", "  "));
        eq("snippet problems found", 5, Snippets.problems(bad).size());

        // files: our format round trip, and a code editor's file
        java.util.List<String> problems = new java.util.ArrayList<>();
        eq("snippets JSON round trip", d, Snippets.fromJson(Snippets.toJson(d), problems));
        eq("round trip no problems", "[]", problems.toString());
        String vs = "// an editor's python.json\n{\n"
                + "  /* comment */ \"Print\": { \"prefix\": [\"pr\", \"print\"], \"body\": \"print $1\", \"description\": \"caf\\u00e9\" },\n"
                + "  \"Loop\": { \"prefix\": \"forr\", \"body\": [\"for ${1:x} in ${2:y}:\", \"\\t$0\"], },\n"
                + "  \"Broken\": { \"prefix\": \"br\" },\n"
                + "  \"Spaced\": { \"prefix\": \"for loop\", \"body\": \"x\" },\n"
                + "}";
        problems.clear();
        java.util.List<Snippets.Snippet> in = Snippets.fromJson(vs, problems);
        eq("editor file import count", 2, in.size());
        eq("editor file import first prefix", "pr", in.get(0).trigger);
        eq("editor file import unicode", "caf\u00e9", in.get(0).description);
        eq("editor file import body lines", "for ${1:x} in ${2:y}:\n\t$0", in.get(1).body);
        eq("editor file import problems", 2, problems.size());
        problems.clear();
        eq("bad JSON", 0, Snippets.fromJson("{ \"a\": ", problems).size());
        eq("bad JSON said", 1, problems.size());

        // tab stops while typing
        Snippets.Stops st = new Snippets.Stops(Snippets.expand("a${1:x}b${2:y}c$0", "", none), 10);
        eq("stops placed", "[11,12] [13,14] [15,15]", ranges(st.stops.get(0)) + " " + ranges(st.stops.get(1)) + " " + ranges(st.stops.get(2)));
        st.removed(11, 1);
        st.inserted(11, 3);   // typed over stop 1
        eq("stops after typing", "[11,14] [15,16] [17,17]", ranges(st.stops.get(0)) + " " + ranges(st.stops.get(1)) + " " + ranges(st.stops.get(2)));
        eq("stops whole", "10-17 in:true out:false", st.whole[0] + "-" + st.whole[1] + " in:" + st.inside(17) + " out:" + st.inside(18));
        st = new Snippets.Stops(Snippets.expand("${1:a}${2:b}", "", none), 0);
        st.removed(0, 1);
        st.inserted(0, 2);
        eq("adjacent stops", "[0,2] [2,3]", ranges(st.stops.get(0)) + " " + ranges(st.stops.get(1)));
        st.inserted(2, 1);   // typing at the end of the current stop
        eq("typing at the end grows it", "[0,3] [3,4]", ranges(st.stops.get(0)) + " " + ranges(st.stops.get(1)));
        st = new Snippets.Stops(Snippets.expand("${1:a}", "", none), 10);
        st.inserted(0, 5);   // a line typed above the snippet
        eq("text before moves it", "[15,16] 15", ranges(st.stops.get(0)) + " " + st.whole[0]);

        // the guide's snippet table
        eq("guide: snippet table", true, GuideText.render("<!--SNIPPETS-->", Shortcuts.defaults(), d, n -> false).contains("<b>tread</b>"));
        eq("guide: no snippets", true, GuideText.render("<!--SNIPPETS-->", Shortcuts.defaults(), new java.util.ArrayList<>(), n -> false).contains("none yet"));
    }

    private static void guideText() {
        Shortcuts d = Shortcuts.defaults();
        String page = "<p>{{quickOpen}} | {{fn.list}} | {{nope}}</p><!--gif:a.gif--><!--gif:b.gif--><!--KEYS-->";
        String out = GuideText.render(page, d, n -> n.equals("a.gif"));
        eq("guide: one key", true, out.contains("<b>Ctrl+T</b> |"));
        eq("guide: two keys", true, out.contains("<b>Ctrl+Shift+O</b> or <b>Ctrl+F12</b>"));
        eq("guide: unknown id stays", true, out.contains("{{nope}}"));
        eq("guide: picture there", true, out.contains("<img src=\"a.gif\">"));
        eq("guide: missing picture left out", false, out.contains("b.gif"));
        eq("guide: table has every action", Shortcuts.ACTIONS.size() + 1, out.split("<tr>", -1).length - 1);
        Shortcuts off = d.with(Shortcuts.QUICK_OPEN, new java.util.ArrayList<>());
        eq("guide: turned off", true, GuideText.render("{{quickOpen}}", off, n -> false).contains("turned off"));
        Shortcuts moved = d.withAdded(Shortcuts.QUICK_OPEN, Shortcuts.parse("ctrl P"));
        eq("guide: changed key shows", "<b>Ctrl+T</b> or <b>Ctrl+P</b>", GuideText.render("{{quickOpen}}", moved, n -> false));
        eq("guide: escaped", "a &lt;b&gt; &amp; &quot;c&quot;", GuideText.esc("a <b> & \"c\""));

        // the real page: every {{id}} is an action, every marker is well formed
        String file = System.getProperty("guide");
        if (file == null) return;
        String real;
        try {
            real = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(file)), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException ex) {
            eq("guide.html readable", "", String.valueOf(ex));
            return;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\{\\{([^}]*)\\}\\}").matcher(real);
        while (m.find()) eq("guide.html: {{" + m.group(1) + "}} is an action", true, Shortcuts.action(m.group(1)) != null);
        String r = GuideText.render(real, d, n -> true);
        eq("guide.html: no marker left", false, r.contains("<!--gif") || r.contains("<!--KEYS") || r.contains("{{"));
        java.util.regex.Matcher a = java.util.regex.Pattern.compile("href=\"#([^\"]+)\"").matcher(real);
        while (a.find()) eq("guide.html: #" + a.group(1) + " exists", true, real.contains("<a name=\"" + a.group(1) + "\">"));
    }

    private static void eq(String what, Object expected, Object actual) {
        if (java.util.Objects.equals(expected, actual)) {
            System.out.println("ok   " + what);
        } else {
            failures++;
            System.out.println("FAIL " + what + "\n       expected: " + show(expected) + "\n       actual:   " + show(actual));
        }
    }

    private static String show(Object o) {
        return String.valueOf(o).replace("\t", "\\t").replace("\n", "\\n");
    }
}
