package community.ignitionhelper;

/**
 * Copy line down / up (Alt+Shift+Down / Alt+Shift+Up, the usual editor keys), as pure text logic: the lines
 * the caret or selection touches are inserted again below (or above) them, and the caret or
 * selection moves onto the copy below (or stays on the copy above). A selection that ends at the
 * very start of a line doesn't take that line, as in other code editors.
 */
final class LineCopy {
    private LineCopy() {}

    /** Insert {@code text} at {@code at}, then select [selStart, selEnd] (equal: just the caret). */
    static final class Edit {
        final int at;
        final String text;
        final int selStart;
        final int selEnd;

        Edit(int at, String text, int selStart, int selEnd) {
            this.at = at;
            this.text = text;
            this.selStart = selStart;
            this.selEnd = selEnd;
        }

        @Override
        public String toString() {
            return at + ":" + text + "|" + selStart + "-" + selEnd;
        }
    }

    /** Remove [start, start+length), then put the caret at {@code caret} (in the new text). */
    static final class Delete {
        final int start;
        final int length;
        final int caret;

        Delete(int start, int length, int caret) {
            this.start = start;
            this.length = length;
            this.caret = caret;
        }

        @Override
        public String toString() {
            return start + "+" + length + "|" + caret;
        }
    }

    /**
     * Delete line (Ctrl+Shift+Delete): the whole lines the caret or
     * selection touches, with their line break. The caret goes to the line that moves up, in the
     * same column where that line is long enough. On the last line, the line break before it
     * goes instead, and the caret goes to the line above.
     */
    static Delete delete(String text, int selStart, int selEnd) {
        int n = text.length();
        int s = Math.max(0, Math.min(Math.min(selStart, selEnd), n));
        int e = Math.max(0, Math.min(Math.max(selStart, selEnd), n));
        int first = text.lastIndexOf('\n', s - 1) + 1;
        int column = s - first;
        int last = e;
        if (e > s && text.charAt(e - 1) == '\n') last = e - 1;
        int end = text.indexOf('\n', last);
        int from, to;
        if (end >= 0) {
            from = first;
            to = end + 1;
        } else {
            from = first > 0 ? first - 1 : 0;   // last line: take the break before it
            to = n;
        }
        String after = text.substring(0, from) + text.substring(to);
        int lineStart = end >= 0 ? first : after.lastIndexOf('\n', Math.max(0, from - 1)) + 1;
        if (end < 0 && from == 0) lineStart = 0;
        int lineEnd = after.indexOf('\n', lineStart);
        if (lineEnd < 0) lineEnd = after.length();
        return new Delete(from, to - from, Math.min(lineStart + column, lineEnd));
    }

    static Edit copy(String text, int selStart, int selEnd, boolean down) {
        int n = text.length();
        int s = Math.max(0, Math.min(Math.min(selStart, selEnd), n));
        int e = Math.max(0, Math.min(Math.max(selStart, selEnd), n));
        int first = text.lastIndexOf('\n', s - 1) + 1;
        int last = e;
        if (e > s && text.charAt(e - 1) == '\n') last = e - 1;   // ends at a line start: not that line
        int end = text.indexOf('\n', last);
        if (end < 0) end = n;
        String block = text.substring(first, end);
        if (down) {
            int shift = block.length() + 1;
            return new Edit(end, "\n" + block, s + shift, e + shift);
        }
        return new Edit(first, block + "\n", s, e);
    }
}
