package community.ignitionhelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Go to definition / peek: which name is under the caret, and where it's defined. Pure logic
 * (no Swing or Ignition classes) so the self-test can run it anywhere.
 *
 * In Ignition 8.3 a Project Library script at {@code folder/script_b} is called as
 * {@code folder.script_b.some_function()}, so a dotted name splits into a script path and a
 * name inside that script. Names brought in with {@code import x as y} or
 * {@code from x import y} are expanded first.
 */
final class Definitions {
    private static final Pattern IMPORT = Pattern.compile("^[ \\t]*import[ \\t]+(.+)$");
    private static final Pattern FROM_IMPORT = Pattern.compile("^[ \\t]*from[ \\t]+([\\w.]+)[ \\t]+import[ \\t]+(.+)$");
    private static final Pattern AS = Pattern.compile("^([\\w.]+)(?:[ \\t]+as[ \\t]+(\\w+))?$");

    /** A dotted name split into a script (path with '/') and a name inside it ("" = the script itself). */
    static final class Split {
        final String script;
        final String symbol;

        Split(String script, String symbol) {
            this.script = script;
            this.symbol = symbol;
        }

        @Override
        public String toString() {
            return script + "|" + symbol;
        }
    }

    private Definitions() {
    }

    static boolean isId(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    /**
     * The dotted name at the caret, ending with the word the caret is on (or just after):
     * caret on {@code some_function} in {@code a.script_b.some_function(1)} gives
     * {@code a.script_b.some_function}; caret on {@code script_b} gives {@code a.script_b}.
     * Null if the caret isn't on a name.
     */
    static String dottedNameAt(String text, int caret) {
        int n = text.length();
        int i = Math.max(0, Math.min(caret, n));
        if ((i == n || !isId(text.charAt(i))) && i > 0 && isId(text.charAt(i - 1))) i--;
        if (i >= n || !isId(text.charAt(i))) return null;
        int end = i;
        while (end < n && isId(text.charAt(end))) end++;
        int start = i;
        while (start > 0 && isId(text.charAt(start - 1))) start--;
        // further left over ".name" parts (no spaces, like Python itself is written)
        while (start > 1 && text.charAt(start - 1) == '.' && isId(text.charAt(start - 2))) {
            start--;
            while (start > 0 && isId(text.charAt(start - 1))) start--;
        }
        String s = text.substring(start, end);
        // a number (1.5) or a name starting with a digit isn't a name
        for (String part : s.split("\\.")) if (part.isEmpty() || Character.isDigit(part.charAt(0))) return null;
        return s;
    }

    /** alias -> what it stands for, from the script's import lines. */
    static Map<String, String> imports(String text) {
        Map<String, String> out = new HashMap<>();
        for (String raw : text.split("\n")) {
            String line = stripComment(raw).trim();
            Matcher m = FROM_IMPORT.matcher(line);
            if (m.find()) {
                String module = m.group(1);
                for (String item : names(m.group(2))) {
                    Matcher a = AS.matcher(item);
                    if (!a.find() || a.group(1).equals("*")) continue;
                    out.put(a.group(2) != null ? a.group(2) : a.group(1), module + "." + a.group(1));
                }
                continue;
            }
            m = IMPORT.matcher(line);
            if (m.find()) {
                for (String item : names(m.group(1))) {
                    Matcher a = AS.matcher(item);
                    if (a.find() && a.group(2) != null) out.put(a.group(2), a.group(1));
                    // plain "import a.b" binds "a": a.b.c is already written in full
                }
            }
        }
        return out;
    }

    /** Replace an imported alias at the front of the name with what it stands for. */
    static String expandImports(String dotted, Map<String, String> aliases) {
        int dot = dotted.indexOf('.');
        String first = dot < 0 ? dotted : dotted.substring(0, dot);
        String target = aliases.get(first);
        if (target == null || target.equals(first)) return dotted;
        return dot < 0 ? target : target + dotted.substring(dot);
    }

    /** Every way to split the name into script + name inside it, longest script first. */
    static List<Split> splits(String dotted) {
        String[] parts = dotted.split("\\.");
        List<Split> out = new ArrayList<>();
        for (int k = parts.length; k >= 1; k--) {
            String script = String.join("/", java.util.Arrays.copyOfRange(parts, 0, k));
            String symbol = String.join(".", java.util.Arrays.copyOfRange(parts, k, parts.length));
            out.add(new Split(script, symbol));
        }
        return out;
    }

    /**
     * Offset of the definition of symbol in a script's text: a def/class by its full name
     * (Outer.inner), or a top-level assignment (NAME = ...). "" is the script itself (offset 0).
     * -1 if not found.
     */
    static int find(String text, String symbol) {
        if (symbol.isEmpty()) return 0;
        for (Functions.Fn f : Functions.parse(text))
            if (f.name.equals(symbol)) return f.offset;
        if (symbol.indexOf('.') < 0) {
            Matcher m = Pattern.compile("^" + Pattern.quote(symbol) + "[ \\t]*=(?!=)", Pattern.MULTILINE).matcher(text);
            if (m.find()) return m.start();
        }
        return -1;
    }

    /**
     * A name in the script being edited: as written, then without self./cls. (a method of the
     * class), then any def/class whose last part matches (Outer.inner for inner). -1 if not found.
     */
    static int findLocal(String text, String dotted) {
        int off = find(text, dotted);
        if (off >= 0) return off;
        String last = dotted.substring(dotted.lastIndexOf('.') + 1);
        if (dotted.startsWith("self.") || dotted.startsWith("cls.") || dotted.indexOf('.') < 0) {
            for (Functions.Fn f : Functions.parse(text))
                if (f.name.endsWith("." + last)) return f.offset;
        }
        return -1;
    }

    /**
     * Lines (0-based, inclusive) of the def/class block or the assignment at offset: up to the
     * last line before the next logical line indented the same or less. Trailing blank and
     * comment lines aren't included.
     */
    static int[] extent(String text, int offset) {
        String[] lines = text.split("\n", -1);
        int first = Functions.lineOf(text, offset) - 1;
        if (first < 0 || first >= lines.length) return new int[] {0, 0};
        boolean[] starts = IndentGuard.logicalLineStarts(lines);
        int indent = IndentGuard.lead(lines[first]).length();
        boolean block = lines[first].trim().startsWith("def ") || lines[first].trim().startsWith("class ");
        int last = first;
        for (int i = first + 1; i < lines.length; i++) {
            String t = lines[i].trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            if (starts[i] && (!block || IndentGuard.lead(lines[i]).length() <= indent)) break;
            last = i;
        }
        return new int[] {first, last};
    }

    private static List<String> names(String list) {
        String s = list.replace("(", " ").replace(")", " ").replace("\\", " ");
        List<String> out = new ArrayList<>();
        for (String item : s.split(",")) {
            String t = item.trim().replaceAll("[ \\t]+", " ");
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    private static String stripComment(String line) {
        int h = line.indexOf('#');
        return h < 0 ? line : line.substring(0, h);
    }
}
