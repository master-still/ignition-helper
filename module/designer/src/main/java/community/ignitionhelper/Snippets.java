package community.ignitionhelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Snippets: a trigger word that Tab turns into a piece of code, with places to fill in. Pure (no
 * Swing, no Ignition), so the self-test covers it.
 * <ul>
 *   <li>The model and the starter snippets the module ships with.</li>
 *   <li>Files in the common JSON snippet format (an object of name to prefix/body/description;
 *   comments allowed), so a code editor's Python snippets file imports as it is.</li>
 *   <li>Finding the trigger before the cursor, and expanding a body: the common snippet syntax
 *   {@code $1}, {@code ${1:default}}, {@code ${1|one,two|}}, {@code $0}, the CURRENT_* date
 *   variables, and {@code \$ \} \\} escapes. Every line after the first gets the indent of the
 *   line the trigger is on.</li>
 * </ul>
 */
final class Snippets {
    private Snippets() {}

    static final class Snippet {
        final String name;
        final String trigger;
        final String description;
        final String body;

        Snippet(String name, String trigger, String description, String body) {
            this.name = name == null ? "" : name;
            this.trigger = trigger == null ? "" : trigger;
            this.description = description == null ? "" : description;
            this.body = body == null ? "" : body.replace("\r\n", "\n").replace('\r', '\n');
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Snippet)) return false;
            Snippet s = (Snippet) o;
            return name.equals(s.name) && trigger.equals(s.trigger) && description.equals(s.description) && body.equals(s.body);
        }

        @Override
        public int hashCode() {
            return (name + "\u0000" + trigger + "\u0000" + body).hashCode();
        }

        @Override
        public String toString() {
            return trigger + "  -  " + name;
        }
    }

    // --- the starters -------------------------------------------------------------------------

    static List<Snippet> defaults() {
        List<Snippet> d = new ArrayList<>();
        d.add(new Snippet("Read tags", "tread", "system.tag.readBlocking and the first value",
                "qvs = system.tag.readBlocking([\"${1:[default]Folder/Tag}\"])\n${2:value} = qvs[0].value\n$0"));
        d.add(new Snippet("Write tags", "twrite", "system.tag.writeBlocking",
                "system.tag.writeBlocking([\"${1:[default]Folder/Tag}\"], [${2:value}])$0"));
        d.add(new Snippet("Logger", "logger", "A logger for this script",
                "logger = system.util.getLogger(\"${1:MyScript}\")$0"));
        // a plain "except Exception" doesn't catch Java exceptions in Jython: catch Throwable too
        d.add(new Snippet("Try / except that prints the error", "tryj", "try/except that also catches Java errors, and prints them",
                "import java.lang\ntry:\n\t${1:pass}\nexcept (Exception, java.lang.Throwable) as e:\n\tprint \"${2:Something failed}: %s\" % e$0"));
        // only these four ship (user's choice); users add the rest themselves
        return Collections.unmodifiableList(d);
    }

    // --- checks -------------------------------------------------------------------------------

    static boolean triggerChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '.' || c == '-';
    }

    /** Why this trigger can't be used, or null. */
    static String triggerProblem(String t) {
        if (t == null || t.isEmpty()) return "has no trigger";
        for (int i = 0; i < t.length(); i++)
            if (!triggerChar(t.charAt(i))) return "trigger \"" + t + "\": only letters, digits, _ . and - (no spaces)";
        if (!Character.isLetter(t.charAt(0)) && t.charAt(0) != '_') return "trigger \"" + t + "\" must start with a letter or _";
        return null;
    }

    /** Every problem in the list (empty: fine to save). */
    static List<String> problems(List<Snippet> list) {
        List<String> out = new ArrayList<>();
        Map<String, String> triggers = new LinkedHashMap<>();
        Map<String, Boolean> names = new LinkedHashMap<>();
        for (Snippet s : list) {
            String label = s.name.isEmpty() ? "(no name, trigger \"" + s.trigger + "\")" : "\"" + s.name + "\"";
            if (s.name.trim().isEmpty()) out.add(label + " has no name");
            else if (names.put(s.name, Boolean.TRUE) != null) out.add("Two snippets are called \"" + s.name + "\"");
            String tp = triggerProblem(s.trigger);
            if (tp != null) out.add(label + ": " + tp);
            else if (triggers.containsKey(s.trigger)) out.add(label + " and \"" + triggers.get(s.trigger) + "\" have the same trigger \"" + s.trigger + "\"");
            else triggers.put(s.trigger, s.name);
            if (s.body.trim().isEmpty()) out.add(label + " has no code");
        }
        return out;
    }

    // --- the trigger before the cursor ------------------------------------------------------------

    /** The snippet whose trigger is the whole word right before caret, or null. */
    static Snippet triggerAt(List<Snippet> list, String text, int caret) {
        int start = caret;
        while (start > 0 && triggerChar(text.charAt(start - 1))) start--;
        if (start == caret) return null;
        if (caret < text.length() && triggerChar(text.charAt(caret))) return null;   // in the middle of a word
        String word = text.substring(start, caret);
        for (Snippet s : list) if (s.trigger.equals(word)) return s;
        return null;
    }

    /** The leading spaces and tabs of the line offset is on. */
    static String indentAt(String text, int offset) {
        int ls = text.lastIndexOf('\n', offset - 1) + 1;
        int i = ls;
        while (i < text.length() && i < offset && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) i++;
        return text.substring(ls, i);
    }

    // --- expansion ----------------------------------------------------------------------------

    /** The text to insert and its tab stops: ranges relative to the start of text. */
    static final class Expansion {
        final String text;
        /** In Tab order: 1, 2, ... then 0 (the end; always there). Each: one or more ranges [start, end]. */
        final List<List<int[]>> stops;

        Expansion(String text, List<List<int[]>> stops) {
            this.text = text;
            this.stops = stops;
        }
    }

    static Expansion expand(String body, String indent, Map<String, String> vars) {
        Parser p = new Parser(body, indent, vars == null ? Collections.emptyMap() : vars);
        p.parse(false);
        StringBuilder out = p.out;
        List<List<int[]>> stops = new ArrayList<>();
        for (Map.Entry<Integer, List<int[]>> e : p.numbered.entrySet())
            if (e.getKey() != 0) stops.add(e.getValue());
        List<int[]> end = p.numbered.get(0);
        stops.add(end != null ? end : new ArrayList<>(List.of(new int[] {out.length(), out.length()})));
        return new Expansion(out.toString(), stops);
    }

    /** The common date and time variables ($CURRENT_YEAR, $CURRENT_DATE, ...), in English. */
    static Map<String, String> dateVariables(java.time.LocalDateTime t) {
        Map<String, String> v = new java.util.HashMap<>();
        java.util.Locale en = java.util.Locale.ENGLISH;
        v.put("CURRENT_YEAR", String.valueOf(t.getYear()));
        v.put("CURRENT_YEAR_SHORT", String.format("%02d", t.getYear() % 100));
        v.put("CURRENT_MONTH", String.format("%02d", t.getMonthValue()));
        v.put("CURRENT_MONTH_NAME", t.getMonth().getDisplayName(java.time.format.TextStyle.FULL, en));
        v.put("CURRENT_MONTH_NAME_SHORT", t.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, en));
        v.put("CURRENT_DATE", String.format("%02d", t.getDayOfMonth()));
        v.put("CURRENT_DAY_NAME", t.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, en));
        v.put("CURRENT_DAY_NAME_SHORT", t.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, en));
        v.put("CURRENT_HOUR", String.format("%02d", t.getHour()));
        v.put("CURRENT_MINUTE", String.format("%02d", t.getMinute()));
        v.put("CURRENT_SECOND", String.format("%02d", t.getSecond()));
        return v;
    }

    /** The common snippet syntax, the parts that matter in a script editor. */
    private static final class Parser {
        final String s;
        final String indent;
        final Map<String, String> vars;
        final StringBuilder out = new StringBuilder();
        final java.util.TreeMap<Integer, List<int[]>> numbered = new java.util.TreeMap<>();
        final Map<Integer, String> firstDefault = new java.util.HashMap<>();
        int i;

        Parser(String s, String indent, Map<String, String> vars) {
            this.s = s;
            this.indent = indent;
            this.vars = vars;
        }

        void emit(char c) {
            out.append(c);
            if (c == '\n') out.append(indent);
        }

        /** Up to the end, or (inside a placeholder) up to its closing brace, which it consumes. */
        void parse(boolean inside) {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == '\\' && i + 1 < s.length() && "$}\\".indexOf(s.charAt(i + 1)) >= 0) {
                    emit(s.charAt(i + 1));
                    i += 2;
                } else if (inside && c == '}') {
                    i++;
                    return;
                } else if (c == '$' && dollar()) {
                    // done in dollar()
                } else {
                    emit(c);
                    i++;
                }
            }
        }

        /** At a '$': a tab stop, placeholder, choice or variable. False: a plain '$'. */
        boolean dollar() {
            int j = i + 1;
            if (j >= s.length()) return false;
            char c = s.charAt(j);
            if (Character.isDigit(c)) {                       // $1
                int k = j;
                while (k < s.length() && Character.isDigit(s.charAt(k))) k++;
                int n = Integer.parseInt(s.substring(j, k));
                i = k;
                stop(n, null);
                return true;
            }
            if (Character.isLetter(c) || c == '_') {          // $NAME
                int k = j;
                while (k < s.length() && (Character.isLetterOrDigit(s.charAt(k)) || s.charAt(k) == '_')) k++;
                String name = s.substring(j, k);
                i = k;
                variable(name, null);
                return true;
            }
            if (c != '{') return false;
            int k = j + 1;
            if (k < s.length() && Character.isDigit(s.charAt(k))) {
                int m = k;
                while (m < s.length() && Character.isDigit(s.charAt(m))) m++;
                int n = Integer.parseInt(s.substring(k, m));
                if (m < s.length() && s.charAt(m) == '}') {   // ${1}
                    i = m + 1;
                    stop(n, null);
                    return true;
                }
                if (m < s.length() && s.charAt(m) == ':') {   // ${1:default}
                    i = m + 1;
                    stop(n, "");
                    return true;
                }
                if (m < s.length() && s.charAt(m) == '|') {   // ${1|a,b|}: the first choice
                    int close = s.indexOf("|}", m + 1);
                    if (close < 0) return false;
                    String first = s.substring(m + 1, close).split("(?<!\\\\),", -1)[0].replace("\\,", ",").replace("\\|", "|");
                    i = close + 2;
                    int start = out.length();
                    for (char ch : first.toCharArray()) emit(ch);
                    add(n, start, out.length());
                    return true;
                }
                return false;
            }
            if (k < s.length() && (Character.isLetter(s.charAt(k)) || s.charAt(k) == '_')) {
                int m = k;
                while (m < s.length() && (Character.isLetterOrDigit(s.charAt(m)) || s.charAt(m) == '_')) m++;
                String name = s.substring(k, m);
                if (m < s.length() && s.charAt(m) == '}') {
                    i = m + 1;
                    variable(name, null);
                    return true;
                }
                if (m < s.length() && s.charAt(m) == ':') {
                    i = m + 1;
                    variable(name, "");
                    return true;
                }
            }
            return false;
        }

        /** A tab stop: without a default (or a repeat of an earlier one) it takes that one's text. */
        void stop(int n, String hasDefault) {
            int start = out.length();
            if (hasDefault != null) {
                parse(true);                                   // the default, which may hold more stops
                if (!firstDefault.containsKey(n)) firstDefault.put(n, out.substring(start));
            } else if (firstDefault.containsKey(n)) {
                for (char ch : firstDefault.get(n).toCharArray()) out.append(ch);
            }
            add(n, start, out.length());
        }

        void add(int n, int start, int end) {
            numbered.computeIfAbsent(n, x -> new ArrayList<>()).add(new int[] {start, end});
        }

        /** A known variable's value; an unknown one: its default, or its name (as code editors do). */
        void variable(String name, String hasDefault) {
            String v = vars.get(name);
            if (hasDefault != null) {
                int start = out.length();
                parse(true);
                if (v != null) {
                    out.setLength(start);
                    for (char ch : v.toCharArray()) emit(ch);
                }
                return;
            }
            for (char ch : (v != null ? v : name).toCharArray()) emit(ch);
        }
    }

    // --- files (the common format) -------------------------------------------------------------

    static String toJson(List<Snippet> list) {
        StringBuilder b = new StringBuilder("{\n");
        for (int n = 0; n < list.size(); n++) {
            Snippet s = list.get(n);
            b.append("\t").append(Json.quote(s.name)).append(": {\n");
            b.append("\t\t\"prefix\": ").append(Json.quote(s.trigger)).append(",\n");
            b.append("\t\t\"body\": [");
            String[] lines = s.body.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                b.append(i == 0 ? "\n" : ",\n").append("\t\t\t").append(Json.quote(lines[i]));
            }
            b.append("\n\t\t]");
            if (!s.description.isEmpty()) b.append(",\n\t\t\"description\": ").append(Json.quote(s.description));
            b.append("\n\t}").append(n < list.size() - 1 ? ",\n" : "\n");
        }
        return b.append("}\n").toString();
    }

    /** Reads a snippets file; what can't be used is skipped and said in problems. */
    static List<Snippet> fromJson(String json, List<String> problems) {
        Object root;
        try {
            root = Json.parse(json);
        } catch (IllegalArgumentException ex) {
            problems.add("Not a snippets file: " + ex.getMessage());
            return new ArrayList<>();
        }
        List<Snippet> out = new ArrayList<>();
        if (!(root instanceof Map)) {
            problems.add("Not a snippets file: it should be a JSON object of snippets");
            return out;
        }
        for (Map.Entry<?, ?> e : ((Map<?, ?>) root).entrySet()) {
            String name = String.valueOf(e.getKey());
            if (!(e.getValue() instanceof Map)) {
                problems.add("\"" + name + "\" skipped: not a snippet");
                continue;
            }
            Map<?, ?> m = (Map<?, ?>) e.getValue();
            String prefix = firstString(m.get("prefix"));
            Object bodyV = m.get("body");
            String body;
            if (bodyV instanceof String) body = (String) bodyV;
            else if (bodyV instanceof List) {
                List<String> lines = new ArrayList<>();
                for (Object o : (List<?>) bodyV) lines.add(String.valueOf(o));
                body = String.join("\n", lines);
            } else body = null;
            if (prefix == null || body == null) {
                problems.add("\"" + name + "\" skipped: it needs a prefix and a body");
                continue;
            }
            String tp = triggerProblem(prefix);
            if (tp != null) {
                problems.add("\"" + name + "\" skipped: " + tp);
                continue;
            }
            Object d = m.get("description");
            out.add(new Snippet(name, prefix, d instanceof String ? (String) d : "", body));
        }
        return out;
    }

    private static String firstString(Object o) {
        if (o instanceof String) return (String) o;
        if (o instanceof List && !((List<?>) o).isEmpty() && ((List<?>) o).get(0) instanceof String)
            return (String) ((List<?>) o).get(0);
        return null;
    }

    /** Just enough JSON: objects (in order), arrays, strings, numbers, true/false/null, comments. */
    static final class Json {
        private final String s;
        private int i;

        private Json(String s) {
            this.s = s;
        }

        static Object parse(String s) {
            Json j = new Json(s.startsWith("\uFEFF") ? s.substring(1) : s);
            Object v = j.value();
            j.space();
            if (j.i < j.s.length()) throw j.fail("unexpected text after the end");
            return v;
        }

        static String quote(String v) {
            StringBuilder b = new StringBuilder("\"");
            for (char c : v.toCharArray()) {
                switch (c) {
                    case '"': b.append("\\\""); break;
                    case '\\': b.append("\\\\"); break;
                    case '\n': b.append("\\n"); break;
                    case '\r': b.append("\\r"); break;
                    case '\t': b.append("\\t"); break;
                    default:
                        if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                        else b.append(c);
                }
            }
            return b.append('"').toString();
        }

        private IllegalArgumentException fail(String what) {
            int line = 1;
            for (int k = 0; k < Math.min(i, s.length()); k++) if (s.charAt(k) == '\n') line++;
            return new IllegalArgumentException(what + " (line " + line + ")");
        }

        private void space() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (Character.isWhitespace(c)) i++;
                else if (s.startsWith("//", i)) {
                    int nl = s.indexOf('\n', i);
                    i = nl < 0 ? s.length() : nl + 1;
                } else if (s.startsWith("/*", i)) {
                    int end = s.indexOf("*/", i + 2);
                    if (end < 0) throw fail("unclosed comment");
                    i = end + 2;
                } else return;
            }
        }

        private Object value() {
            space();
            if (i >= s.length()) throw fail("unexpected end");
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            int k = i;
            while (k < s.length() && "+-0123456789.eE".indexOf(s.charAt(k)) >= 0) k++;
            if (k == i) throw fail("unexpected '" + c + "'");
            String num = s.substring(i, k);
            i = k;
            try {
                return Double.valueOf(num);
            } catch (NumberFormatException ex) {
                throw fail("bad number " + num);
            }
        }

        private Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            space();
            if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
            while (true) {
                space();
                if (i < s.length() && s.charAt(i) == '}') { i++; return m; }   // trailing comma
                if (i >= s.length() || s.charAt(i) != '"') throw fail("expected a name in quotes");
                String k = string();
                space();
                if (i >= s.length() || s.charAt(i) != ':') throw fail("expected ':' after \"" + k + "\"");
                i++;
                m.put(k, value());
                space();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
                throw fail("expected ',' or '}'");
            }
        }

        private List<Object> array() {
            List<Object> a = new ArrayList<>();
            i++;
            while (true) {
                space();
                if (i < s.length() && s.charAt(i) == ']') { i++; return a; }
                a.add(value());
                space();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == ']') { i++; return a; }
                throw fail("expected ',' or ']'");
            }
        }

        private String string() {
            StringBuilder b = new StringBuilder();
            i++;
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c != '\\') { b.append(c); continue; }
                if (i >= s.length()) break;
                char e = s.charAt(i++);
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'r': b.append('\r'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'u':
                        if (i + 4 > s.length()) throw fail("bad \\u escape");
                        b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                        break;
                    default: b.append(e);   // " \ /
                }
            }
            throw fail("unclosed string");
        }
    }

    // --- tab stops while you fill them in ---------------------------------------------------------

    /**
     * The tab stops of an expanded snippet, in document offsets, kept right while the user types.
     * Text typed at the start of the stop being filled in grows it; at another stop's start it
     * pushes that stop along.
     */
    static final class Stops {
        final List<List<int[]>> stops;
        int current;
        /** The whole snippet: Tab moves between stops only while the caret is inside it. */
        final int[] whole;

        Stops(Expansion x, int at) {
            stops = new ArrayList<>();
            for (List<int[]> s : x.stops) {
                List<int[]> r = new ArrayList<>();
                for (int[] a : s) r.add(new int[] {a[0] + at, a[1] + at});
                stops.add(r);
            }
            whole = new int[] {at, at + x.text.length()};
        }

        List<int[]> now() {
            return stops.get(current);
        }

        boolean last() {
            return current == stops.size() - 1;
        }

        void inserted(int off, int len) {
            for (int si = 0; si < stops.size(); si++)
                for (int[] r : stops.get(si)) {
                    boolean active = si == current;
                    if (off < r[0] || (off == r[0] && !active)) {
                        r[0] += len;   // before it (or at the start of a stop not being filled in)
                        r[1] += len;
                    } else if (off <= r[1]) {
                        r[1] += len;
                    }
                }
            if (off < whole[0]) whole[0] += len;
            if (off <= whole[1]) whole[1] += len;
        }

        void removed(int off, int len) {
            for (List<int[]> s : stops)
                for (int[] r : s) {
                    r[0] = shrink(r[0], off, len);
                    r[1] = shrink(r[1], off, len);
                }
            whole[0] = shrink(whole[0], off, len);
            whole[1] = shrink(whole[1], off, len);
        }

        private static int shrink(int p, int off, int len) {
            if (p >= off + len) return p - len;
            if (p > off) return off;
            return p;
        }

        boolean inside(int caret) {
            return caret >= whole[0] && caret <= whole[1];
        }
    }
}
