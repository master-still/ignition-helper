package community.ignitionhelper;

import java.awt.Point;
import java.awt.Window;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JWindow;
import javax.swing.Timer;
import javax.swing.UIManager;

/** A short message over the Designer that never takes the keyboard focus (the AHK tooltip). */
final class Toast {
    private static JWindow current;
    private static Timer timer;

    private Toast() {
    }

    static void show(Window owner, String msg) {
        if (owner == null || !owner.isShowing()) return;
        hide();
        JWindow w = new JWindow(owner);
        w.setFocusableWindowState(false);
        JLabel l = new JLabel(msg);
        l.setOpaque(true);
        l.setBackground(UIManager.getColor("ToolTip.background"));
        l.setForeground(UIManager.getColor("ToolTip.foreground"));
        l.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("ToolTip.foreground")),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        w.add(l);
        w.pack();
        Point p = owner.getLocationOnScreen();
        w.setLocation(p.x + (owner.getWidth() - w.getWidth()) / 2, p.y + 80);
        w.setVisible(true);
        current = w;
        timer = new Timer(2500, e -> hide());
        timer.setRepeats(false);
        timer.start();
    }

    static void hide() {
        if (timer != null) timer.stop();
        if (current != null) current.dispose();
        current = null;
        timer = null;
    }
}
