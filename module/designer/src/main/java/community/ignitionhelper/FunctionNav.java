package community.ignitionhelper;

import java.awt.Window;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

/** Ctrl+Shift+Down/Up and Ctrl+Shift+O (go to function), for the focused code editor. */
final class FunctionNav {
    private FunctionNav() {
    }

    /** Move the caret to the next (dir > 0) or previous def/class line. */
    static void jump(Code code, int dir) {
        String text = code.text();
        List<Functions.Fn> fns = Functions.parse(text);
        int i = Functions.neighbour(fns, Functions.lineOf(text, code.caret()), dir);
        if (i >= 0) code.caret(fns.get(i).offset);
    }

    /** The go-to-function list: contains-matches first, then fuzzy; preselects the current function. */
    static void picker(Code code) {
        String text = code.text();
        List<Functions.Fn> fns = Functions.parse(text);
        Window w = SwingUtilities.getWindowAncestor(code.comp);
        if (fns.isEmpty()) {
            Toast.show(w, "No def or class in this script");
            return;
        }
        List<Picker.Item<Functions.Fn>> items = new ArrayList<>();
        for (Functions.Fn f : fns)
            items.add(new Picker.Item<>(f.name, f.kind + "  :" + f.line, null, f));
        int pre = Functions.enclosing(fns, Functions.lineOf(text, code.caret()));
        Picker.show(w, "Go to function", items, pre, false,
                f -> {
                    code.focus();
                    code.caret(f.offset);
                },
                code::focus);
    }
}
