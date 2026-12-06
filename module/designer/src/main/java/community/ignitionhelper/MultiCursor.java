package community.ignitionhelper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Ctrl+D (add next occurrence, as in popular code editors) and the edits made at all those places at once, as pure
 * text logic. Neither Designer editor has more than one caret, so the module keeps the extra
 * cursors itself: a list of selections, and for each key the edits to make and the selections
 * after them. Selections never overlap (matches are taken whole and don't overlap); an edit that
 * would make two of them overlap returns null, and the caller stops the multi-cursor mode.
 */
final class MultiCursor {
    private MultiCursor() {}

    /** One cursor: anchor (where the selection started) and caret; equal = no selection. */
    static final class Sel {
        final int anchor;
        final int caret;

        Sel(int anchor, int caret) {
            this.anchor = anchor;
            this.caret = caret;
        }

        int start() { return Math.min(anchor, caret); }
        int end() { return Math.max(anchor, caret); }
        boolean empty() { return anchor == caret; }

        @Override
        public String toString() {
            return anchor == caret ? String.valueOf(caret) : anchor + "-" + caret;
        }
    }

    /** Replace [offset, offset+remove) with insert. */
    static final class Edit {
        final int offset;
        final int remove;
        final String insert;

        Edit(int offset, int remove, String insert) {
            this.offset = offset;
            this.remove = remove;
            this.insert = insert;
        }
    }

    /** Edits (in ascending order, not overlapping) and the cursors after them. */
    static final class Result {
        final List<Edit> edits;
        final List<Sel> sels;

        Result(List<Edit> edits, List<Sel> sels) {
            this.edits = edits;
            this.sels = sels;
        }

        /** The text with the edits applied (for the self-tests; the editor applies them itself). */
        String apply(String text) {
            StringBuilder b = new StringBuilder(text);
            for (int i = edits.size() - 1; i >= 0; i--) {
                Edit e = edits.get(i);
                b.replace(e.offset, e.offset + e.remove, e.insert);
            }
            return b.toString();
        }
    }

    static boolean wordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    /** {start, end} of the word under or just before the caret, or null. */
    static int[] wordAt(String text, int caret) {
        caret = Math.max(0, Math.min(caret, text.length()));
        int s = caret, e = caret;
        while (s > 0 && wordChar(text.charAt(s - 1))) s--;
        while (e < text.length() && wordChar(text.charAt(e))) e++;
        return s < e ? new int[] {s, e} : null;
    }

    private static boolean matchAt(String text, String needle, int at, boolean wholeWord) {
        if (!text.startsWith(needle, at)) return false;
        if (!wholeWord) return true;
        int end = at + needle.length();
        return (at == 0 || !wordChar(text.charAt(at - 1))) && (end == text.length() || !wordChar(text.charAt(end)));
    }

    /** Every match of needle, in order, not overlapping (case-sensitive, as code editors' Ctrl+D). */
    static List<Integer> all(String text, String needle, boolean wholeWord) {
        List<Integer> out = new ArrayList<>();
        if (needle.isEmpty()) return out;
        for (int i = text.indexOf(needle); i >= 0; ) {
            if (matchAt(text, needle, i, wholeWord)) {
                out.add(i);
                i = text.indexOf(needle, i + needle.length());
            } else {
                i = text.indexOf(needle, i + 1);
            }
        }
        return out;
    }

    /**
     * Start of the first match at or after {@code from}, wrapping round to the top, that isn't
     * already one of the cursors ({@code taken}: their starts) and doesn't overlap one; -1 if
     * there's none left.
     */
    static int next(String text, String needle, int from, boolean wholeWord, Collection<Sel> taken) {
        List<Integer> matches = all(text, needle, wholeWord);
        int n = needle.length();
        int best = -1;
        for (int pass = 0; pass < 2 && best < 0; pass++) {
            for (int m : matches) {
                if (pass == 0 ? m < from : m >= from) continue;
                boolean clash = false;
                for (Sel s : taken)
                    if (m < s.end() && s.start() < m + n || m == s.start()) { clash = true; break; }
                if (!clash) { best = m; break; }
            }
        }
        return best;
    }

    /** Type s at every cursor (replacing its selection). Also paste. */
    static Result type(String text, List<Sel> sels, String s) {
        List<Edit> edits = new ArrayList<>();
        for (Sel c : sels) edits.add(new Edit(c.start(), c.end() - c.start(), s));
        return finish(text, sels, edits, true);
    }

    /** Backspace at every cursor: the selection, else the character before the caret. */
    static Result backspace(String text, List<Sel> sels) {
        List<Edit> edits = new ArrayList<>();
        for (Sel c : sels) {
            if (!c.empty()) edits.add(new Edit(c.start(), c.end() - c.start(), ""));
            else if (c.caret > 0) edits.add(new Edit(c.caret - 1, 1, ""));
            else edits.add(new Edit(0, 0, ""));
        }
        return finish(text, sels, edits, true);
    }

    /** Delete at every cursor: the selection, else the character after the caret. */
    static Result delete(String text, List<Sel> sels) {
        List<Edit> edits = new ArrayList<>();
        for (Sel c : sels) {
            if (!c.empty()) edits.add(new Edit(c.start(), c.end() - c.start(), ""));
            else if (c.caret < text.length()) edits.add(new Edit(c.caret, 1, ""));
            else edits.add(new Edit(c.caret, 0, ""));
        }
        return finish(text, sels, edits, true);
    }

    /** Left (dir -1) / Right (+1) at every cursor: a selection collapses to its start / end. */
    static Result move(String text, List<Sel> sels, int dir) {
        List<Sel> out = new ArrayList<>();
        for (Sel c : sels) {
            int to = !c.empty() ? (dir < 0 ? c.start() : c.end())
                    : Math.max(0, Math.min(text.length(), c.caret + dir));
            out.add(new Sel(to, to));
        }
        for (int i = 1; i < out.size(); i++)
            if (out.get(i).caret == out.get(i - 1).caret) return null;   // two cursors met
        return new Result(new ArrayList<>(), out);
    }

    /**
     * Sort by position, check that no two edits overlap, and place each caret at the end of its
     * own edit, shifted by what the edits before it added or removed. The cursors come back in
     * the order they were given (the last is the main one).
     */
    private static Result finish(String text, List<Sel> sels, List<Edit> edits, boolean caretAfter) {
        int n = sels.size();
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Integer.compare(edits.get(a).offset, edits.get(b).offset));
        List<Edit> sorted = new ArrayList<>();
        Sel[] after = new Sel[n];
        int shift = 0, prevEnd = -1;
        for (int k = 0; k < n; k++) {
            int i = order[k];
            Edit e = edits.get(i);
            if (e.offset < prevEnd) return null;   // overlapping edits: give up
            prevEnd = e.offset + e.remove;
            sorted.add(e);
            int caret = e.offset + shift + (caretAfter ? e.insert.length() : 0);
            after[i] = new Sel(caret, caret);
            if (k > 0 && after[order[k - 1]].caret == caret) return null;   // two cursors would merge
            shift += e.insert.length() - e.remove;
        }
        return new Result(sorted, java.util.Arrays.asList(after));
    }
}
