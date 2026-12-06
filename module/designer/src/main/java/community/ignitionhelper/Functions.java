package community.ignitionhelper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** def/class lines of a script, ported from the AHK version's ParseFunctions(). Pure logic. */
final class Functions {
    private static final Pattern DEF = Pattern.compile("^([ \\t]*)(def|class)[ \\t]+(\\w+)");

    /** name: Outer.inner; line: 1-based; offset: of the def/class keyword in the text. */
    static final class Fn {
        final String name;
        final String kind;
        final int line;
        final int offset;

        Fn(String name, String kind, int line, int offset) {
            this.name = name;
            this.kind = kind;
            this.line = line;
            this.offset = offset;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private Functions() {
    }

    static List<Fn> parse(String text) {
        List<Fn> fns = new ArrayList<>();
        Deque<Integer> indents = new ArrayDeque<>();   // parallel stacks: indent, name
        Deque<String> names = new ArrayDeque<>();
        int offset = 0, lineNo = 0;
        for (String line : text.split("\n", -1)) {
            lineNo++;
            Matcher m = DEF.matcher(line);
            if (m.find()) {
                int indent = m.group(1).length();
                while (!indents.isEmpty() && indents.peekLast() >= indent) {
                    indents.pollLast();
                    names.pollLast();
                }
                StringBuilder prefix = new StringBuilder();
                for (String s : names) prefix.append(s).append('.');
                fns.add(new Fn(prefix + m.group(3), m.group(2), lineNo, offset + indent));
                indents.addLast(indent);
                names.addLast(m.group(3));
            }
            offset += line.length() + 1;
        }
        return fns;
    }

    /** 1-based line of a character offset. */
    static int lineOf(String text, int index) {
        int n = 1, end = Math.min(index, text.length());
        for (int i = 0; i < end; i++)
            if (text.charAt(i) == '\n') n++;
        return n;
    }

    /** Index of the next (dir > 0) or previous def/class relative to the caret line, or -1. */
    static int neighbour(List<Fn> fns, int caretLine, int dir) {
        if (dir > 0) {
            for (int i = 0; i < fns.size(); i++)
                if (fns.get(i).line > caretLine) return i;
        } else {
            for (int i = fns.size() - 1; i >= 0; i--)
                if (fns.get(i).line < caretLine) return i;
        }
        return -1;
    }

    /** Index of the function the caret is in (the last def/class at or above the caret line), or 0. */
    static int enclosing(List<Fn> fns, int caretLine) {
        int pre = 0;
        for (int i = 0; i < fns.size(); i++)
            if (fns.get(i).line <= caretLine) pre = i;
        return pre;
    }
}
