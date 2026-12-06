package community.ignitionhelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Filtering for the pickers. Case-insensitive, like the AHK version. Pure logic. */
final class Fuzzy {
    private Fuzzy() {
    }

    static boolean contains(String s, String q) {
        return s.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT));
    }

    static boolean startsWith(String s, String q) {
        return s.toLowerCase(Locale.ROOT).startsWith(q.toLowerCase(Locale.ROOT));
    }

    /** Every character of q appears in s, in order. */
    static boolean subsequence(String s, String q) {
        String a = s.toLowerCase(Locale.ROOT), b = q.toLowerCase(Locale.ROOT);
        int j = 0;
        for (int i = 0; i < a.length() && j < b.length(); i++)
            if (a.charAt(i) == b.charAt(j)) j++;
        return j == b.length();
    }

    /**
     * Matches first, then the fuzzy (letters in order) ones; each group keeps the input order.
     * prefixFirst: put names starting with the query before the other contains-matches.
     */
    static <T> List<T> filter(List<T> items, String query, Function<T, String> key, boolean prefixFirst) {
        if (query.isEmpty()) return new ArrayList<>(items);
        List<T> prefix = new ArrayList<>(), contains = new ArrayList<>(), fuzzy = new ArrayList<>();
        for (T it : items) {
            String k = key.apply(it);
            if (prefixFirst && startsWith(k, query)) prefix.add(it);
            else if (contains(k, query)) contains.add(it);
            else if (subsequence(k, query)) fuzzy.add(it);
        }
        prefix.addAll(contains);
        prefix.addAll(fuzzy);
        return prefix;
    }
}
