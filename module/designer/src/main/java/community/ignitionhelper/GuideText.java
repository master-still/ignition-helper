package community.ignitionhelper;

import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.KeyStroke;

/**
 * Turns the guide page (guide/guide.html in the jar) into what the Guide window shows. Pure, so the
 * self-test covers it. The page uses three markers:
 * <ul>
 *   <li>{@code {{quickOpen}}}: the keys this user has for that action now ("Ctrl+T"), so the guide
 *   stays right after someone changes a key;</li>
 *   <li>{@code <!--gif:tabs.gif-->}: a picture or animation from the guide folder, left out while
 *   that file isn't there yet;</li>
 *   <li>{@code <!--KEYS-->}: a table of every action and its keys;</li>
 *   <li>{@code <!--SNIPPETS-->}: a table of this user's snippets.</li>
 * </ul>
 */
final class GuideText {
    private static final Pattern KEY = Pattern.compile("\\{\\{([A-Za-z0-9.]+)\\}\\}");
    private static final Pattern GIF = Pattern.compile("<!--gif:([A-Za-z0-9._-]+)-->");

    private GuideText() {}

    static String render(String page, Shortcuts keys, Predicate<String> hasFile) {
        return render(page, keys, Snippets.defaults(), hasFile);
    }

    static String render(String page, Shortcuts keys, List<Snippets.Snippet> snippets, Predicate<String> hasFile) {
        String out = page.replace("<!--KEYS-->", table(keys)).replace("<!--SNIPPETS-->", snippetTable(snippets));

        Matcher g = GIF.matcher(out);
        StringBuffer b = new StringBuffer();
        while (g.find()) {
            String name = g.group(1);
            String img = hasFile.test(name) ? "<p class=\"shot\"><img src=\"" + name + "\"></p>" : "";
            g.appendReplacement(b, Matcher.quoteReplacement(img));
        }
        g.appendTail(b);
        out = b.toString();

        Matcher k = KEY.matcher(out);
        b = new StringBuffer();
        while (k.find()) {
            String id = k.group(1);
            String text = Shortcuts.action(id) == null ? k.group() : keys(keys.keys(id));
            k.appendReplacement(b, Matcher.quoteReplacement(text));
        }
        k.appendTail(b);
        return b.toString();
    }

    /** "<b>Ctrl+Shift+O</b> or <b>Ctrl+F12</b>"; an action that's turned off says so. */
    static String keys(List<KeyStroke> ks) {
        if (ks.isEmpty()) return "<i>(no key: turned off in Keyboard Shortcuts)</i>";
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < ks.size(); i++) {
            if (i > 0) s.append(i == ks.size() - 1 ? " or " : ", ");
            s.append("<b>").append(esc(Shortcuts.text(ks.get(i)))).append("</b>");
        }
        return s.toString();
    }

    static String table(Shortcuts keys) {
        StringBuilder s = new StringBuilder("<table class=\"keys\" cellspacing=\"0\" cellpadding=\"4\">\n"
                + "<tr><th align=\"left\">Group</th><th align=\"left\">Action</th><th align=\"left\">Keys</th>"
                + "<th align=\"left\">Where</th></tr>\n");
        for (Shortcuts.Action a : Shortcuts.ACTIONS) {
            s.append("<tr><td>").append(esc(a.group)).append("</td><td>").append(esc(a.label))
                    .append("</td><td>").append(keys(keys.keys(a.id))).append("</td><td>").append(esc(a.where))
                    .append("</td></tr>\n");
        }
        return s.append("</table>").toString();
    }

    static String snippetTable(List<Snippets.Snippet> snippets) {
        if (snippets.isEmpty()) return "<p><i>(none yet)</i></p>";
        StringBuilder s = new StringBuilder("<table class=\"keys\" cellspacing=\"0\" cellpadding=\"4\">\n"
                + "<tr><th align=\"left\">Trigger</th><th align=\"left\">Snippet</th><th align=\"left\">What it puts in</th></tr>\n");
        for (Snippets.Snippet n : snippets) {
            s.append("<tr><td><b>").append(esc(n.trigger)).append("</b></td><td>").append(esc(n.name))
                    .append("</td><td>").append(esc(n.description)).append("</td></tr>\n");
        }
        return s.append("</table>").toString();
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
