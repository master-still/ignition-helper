package community.ignitionhelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tabs-only check, ported from the AHK version's IndentIssues(). Only lines that start a logical
 * line count: not continuation lines inside brackets or after a backslash, not lines inside
 * strings, not blank or comment-only lines (Python ignores the indentation of those).
 * Pure logic, no Swing or Ignition classes, so the self-test can run it anywhere.
 */
final class IndentGuard {
    static final int INDENT_UNIT = 4;

    private static final Pattern SPACE_INDENT = Pattern.compile("^( +)[^ \\t#]");
    private static final Pattern LEAD = Pattern.compile("^([ \\t]*)([^ \\t])");

    /** The outcome for one script. Line numbers are 1-based. */
    static final class Result {
        final List<Integer> bad;
        final Set<Integer> leftover;
        final int unit;
        final String[] oldLines;
        final String[] newLines;
        /** Lines converting would move into another block (Jython's reading); empty = safe to convert. */
        final List<Integer> moved;

        Result(List<Integer> bad, Set<Integer> leftover, int unit, String[] oldLines, String[] newLines,
               List<Integer> moved) {
            this.bad = Collections.unmodifiableList(bad);
            this.leftover = Collections.unmodifiableSet(leftover);
            this.unit = unit;
            this.oldLines = oldLines;
            this.newLines = newLines;
            this.moved = Collections.unmodifiableList(moved);
        }

        boolean hasIssues() {
            return !bad.isEmpty();
        }

        /** Converting keeps every line in the block Jython puts it in today. */
        boolean safe() {
            return moved.isEmpty();
        }

        String convertedText() {
            return String.join("\n", newLines);
        }
    }

    /**
     * The check before writing anything: the converted lines are the same lines, in the same
     * number and order, and only the tabs and spaces at their start differ.
     */
    static boolean onlyIndentChanged(String[] oldLines, String[] newLines) {
        if (oldLines.length != newLines.length) return false;
        for (int i = 0; i < oldLines.length; i++) {
            String a = oldLines[i].substring(lead(oldLines[i]).length());
            String b = newLines[i].substring(lead(newLines[i]).length());
            if (!a.equals(b)) return false;
        }
        return true;
    }

    private IndentGuard() {
    }

    static Result check(String text) {
        String[] lines = text.split("\n", -1);
        boolean[] starts = logicalLineStarts(lines);

        // spaces per tab: 2 if every space-only indent is a multiple of 2 but not all of 4
        int unit = INDENT_UNIT;
        boolean all4 = true, all2 = true, any = false;
        for (int i = 0; i < lines.length; i++) {
            if (!starts[i]) continue;
            Matcher m = SPACE_INDENT.matcher(lines[i]);
            if (m.find()) {
                int n = m.group(1).length();
                any = true;
                all4 &= n % 4 == 0;
                all2 &= n % 2 == 0;
            }
        }
        if (any && !all4 && all2) unit = 2;

        List<Integer> bad = new ArrayList<>();
        Set<Integer> leftover = new TreeSet<>();
        String[] newLines = lines.clone();
        for (int i = 0; i < lines.length; i++) {
            if (!starts[i]) continue;
            Matcher m = LEAD.matcher(lines[i]);
            if (!m.find()) continue;  // blank line
            String lead = m.group(1);
            if (m.group(2).equals("#") || lead.indexOf(' ') < 0) continue;
            int tabs = 0;
            for (int k = 0; k < lead.length(); k++)
                if (lead.charAt(k) == '\t') tabs++;
            int spaces = lead.length() - tabs;
            newLines[i] = "\t".repeat(tabs + spaces / unit) + " ".repeat(spaces % unit)
                    + lines[i].substring(lead.length());
            bad.add(i + 1);
            if (spaces % unit != 0) leftover.add(i + 1);
        }
        return new Result(bad, leftover, unit, lines, newLines, moved(lines, newLines, starts, bad));
    }

    /**
     * Lines whose block would change. Jython (like Python 2) counts a tab as reaching the next
     * multiple of 8 columns, so where a script mixes tabs and spaces, "1 tab = 4 spaces" can put
     * a line into another block without any error. Compares the block depth of every logical line
     * before and after. A script that already fails with an IndentationError has no meaning to
     * keep, so converting it is allowed (it's usually the fix).
     */
    static List<Integer> moved(String[] oldLines, String[] newLines, boolean[] starts, List<Integer> bad) {
        int[] before = depths(oldLines, starts);
        if (before == null) return List.of();
        int[] after = depths(newLines, starts);
        if (after == null) return new ArrayList<>(bad);
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < before.length; i++)
            if (before[i] != after[i]) out.add(i + 1);
        return out;
    }

    /** Block depth of each logical line as Jython reads it (-1: not a code line); null on an IndentationError. */
    static int[] depths(String[] lines, boolean[] starts) {
        int[] d = new int[lines.length];
        List<Integer> stack = new ArrayList<>(List.of(0));
        for (int i = 0; i < lines.length; i++) {
            d[i] = -1;
            if (!starts[i]) continue;
            Matcher m = LEAD.matcher(lines[i]);
            if (!m.find() || m.group(2).equals("#") || m.group(2).equals("\r")) continue;
            int col = pyColumn(m.group(1));
            int top = stack.get(stack.size() - 1);
            if (col > top) stack.add(col);
            else {
                while (col < stack.get(stack.size() - 1)) stack.remove(stack.size() - 1);
                if (col != stack.get(stack.size() - 1)) return null;   // unindent matches no outer level
            }
            d[i] = stack.size() - 1;
        }
        return d;
    }

    /** Column of the first character after this indentation, a tab reaching the next multiple of 8. */
    static int pyColumn(String lead) {
        int col = 0;
        for (int k = 0; k < lead.length(); k++)
            col = lead.charAt(k) == '\t' ? (col / 8 + 1) * 8 : col + 1;
        return col;
    }

    /** starts[i]: line i begins a logical line (not inside brackets, a string or after a backslash). */
    static boolean[] logicalLineStarts(String[] lines) {
        boolean[] starts = new boolean[lines.length];
        String inStr = "";
        int depth = 0;
        boolean cont = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            starts[i] = inStr.isEmpty() && depth == 0 && !cont;
            cont = false;
            boolean comment = false;
            int n = line.length(), j = 0;
            while (j < n) {
                char c = line.charAt(j);
                if (!inStr.isEmpty()) {
                    if (c == '\\') {
                        j += 2;
                        continue;
                    }
                    if (inStr.length() == 3 && line.startsWith(inStr, j)) {
                        inStr = "";
                        j += 3;
                        continue;
                    }
                    if (inStr.length() == 1 && c == inStr.charAt(0)) inStr = "";
                    j++;
                    continue;
                }
                if (c == '#') {
                    comment = true;
                    break;
                }
                if (c == '"' || c == '\'') {
                    String triple = "" + c + c + c;
                    if (line.startsWith(triple, j)) {
                        inStr = triple;
                        j += 3;
                        continue;
                    }
                    inStr = String.valueOf(c);
                } else if ("([{".indexOf(c) >= 0) {
                    depth++;
                } else if (")]}".indexOf(c) >= 0 && depth > 0) {
                    depth--;
                }
                j++;
            }
            if (!comment && rtrim(line).endsWith("\\")) cont = true;
            if (inStr.length() == 1 && !cont) inStr = "";  // a '...' string can't run past the end of the line
        }
        return starts;
    }

    /** Leading spaces and tabs of a line. */
    static String lead(String line) {
        int k = 0;
        while (k < line.length() && (line.charAt(k) == ' ' || line.charAt(k) == '\t')) k++;
        return line.substring(0, k);
    }

    /** "line 4" / "lines 4, 9, 12, ... (15 lines)" */
    static String lineList(List<Integer> nums) {
        StringBuilder s = new StringBuilder(nums.size() == 1 ? "line " : "lines ");
        for (int j = 0; j < nums.size(); j++) {
            if (j >= 6) {
                s.append(", ... (").append(nums.size()).append(" lines)");
                break;
            }
            if (j > 0) s.append(", ");
            s.append(nums.get(j));
        }
        return s.toString();
    }

    private static String rtrim(String s) {
        int e = s.length();
        while (e > 0 && " \t\r".indexOf(s.charAt(e - 1)) >= 0) e--;
        return s.substring(0, e);
    }
}
