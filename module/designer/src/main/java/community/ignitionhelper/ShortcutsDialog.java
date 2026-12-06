package community.ignitionhelper;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;

/**
 * Master Ignition Helper > Keyboard Shortcuts: every action with its keys. Add a key (press it),
 * remove one, turn an action off, reset; Save applies the keys at once and keeps them for this
 * user on this PC (ShortcutSettings). The window is marked like the module's lists, so the key
 * dispatcher leaves the keys pressed in it alone.
 */
final class ShortcutsDialog {
    private static JDialog open;

    private final JDialog dialog;
    private final JTable table;
    private final Model model = new Model();
    private Shortcuts edited;

    private ShortcutsDialog(Window owner) {
        edited = ShortcutSettings.current();
        dialog = new JDialog(owner, "Master Ignition Helper: Keyboard Shortcuts", java.awt.Dialog.ModalityType.MODELESS);
        dialog.getRootPane().putClientProperty(Picker.MARK, Boolean.TRUE);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                if (open == dialog) open = null;
            }
        });

        table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(table.getRowHeight() + 4);
        table.getColumnModel().getColumn(0).setPreferredWidth(70);
        table.getColumnModel().getColumn(1).setPreferredWidth(330);
        table.getColumnModel().getColumn(2).setPreferredWidth(220);
        table.getColumnModel().getColumn(3).setPreferredWidth(110);
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) addKey();
            }
        });
        JScrollPane sp = new JScrollPane(table);
        sp.setPreferredSize(new Dimension(780, 470));

        JLabel help = new JLabel("<html>Pick an action, then <b>Add key</b> and press the keys. Keys in <b>bold</b> "
                + "are changed from the defaults. <b>Save</b> applies them right away and keeps them for you on this PC.<br>"
                + "Fixed keys: Enter/Esc/arrows in the lists and the peek; typing, Backspace, Delete, Left/Right, "
                + "Ctrl+V and Esc while there are several cursors.</html>");
        help.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));

        JPanel side = new JPanel(new GridLayout(0, 1, 0, 6));
        side.add(button("Add key...", this::addKey));
        side.add(button("Remove key", this::removeKey));
        side.add(button("Turn off", this::turnOff));
        side.add(button("Default keys", this::resetOne));
        JPanel sideWrap = new JPanel(new BorderLayout());
        sideWrap.add(side, BorderLayout.NORTH);
        sideWrap.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 0));

        JPanel bottom = new JPanel(new BorderLayout());
        JLabel where = new JLabel("Saved in " + ShortcutSettings.file());
        where.setFont(where.getFont().deriveFont(where.getFont().getSize2D() - 1f));
        bottom.add(where, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.add(button("All defaults", this::resetAll));
        JButton save = button("Save", this::save);
        buttons.add(save);
        buttons.add(button("Cancel", dialog::dispose));
        bottom.add(buttons, BorderLayout.EAST);
        bottom.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        p.add(help, BorderLayout.NORTH);
        p.add(sp, BorderLayout.CENTER);
        p.add(sideWrap, BorderLayout.EAST);
        p.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(p);
        dialog.getRootPane().setDefaultButton(save);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        if (table.getRowCount() > 0) table.setRowSelectionInterval(0, 0);
    }

    static void show(Window owner) {
        if (open != null && open.isDisplayable()) {
            open.toFront();
            return;
        }
        ShortcutsDialog d = new ShortcutsDialog(owner);
        open = d.dialog;
        d.dialog.setVisible(true);
    }

    static void closeOpen() {
        if (open != null) open.dispose();
        open = null;
    }

    private static JButton button(String text, Runnable r) {
        JButton b = new JButton(text);
        b.addActionListener(e -> r.run());
        return b;
    }

    private Shortcuts.Action selected() {
        int row = table.getSelectedRow();
        return row < 0 ? null : Shortcuts.ACTIONS.get(table.convertRowIndexToModel(row));
    }

    private void changed() {
        int row = table.getSelectedRow();
        model.fireTableDataChanged();
        if (row >= 0) table.setRowSelectionInterval(row, row);
    }

    private void addKey() {
        Shortcuts.Action a = selected();
        if (a == null) return;
        KeyStroke ks = KeyCapture.ask(dialog, a.label);
        if (ks == null) return;
        String problem = Shortcuts.problem(ks);
        if (problem != null) {
            JOptionPane.showMessageDialog(dialog, problem, "Can't use that key", JOptionPane.WARNING_MESSAGE);
            return;
        }
        List<String> notes = new ArrayList<>();
        String other = edited.actionFor(ks);
        if (other != null && other.equals(a.id)) return;   // already this action's
        if (other != null) notes.add(Shortcuts.text(ks) + " is now \"" + Shortcuts.action(other).label + "\". It will move here.");
        String common = Shortcuts.commonUse(ks);
        if (common != null && !(Shortcuts.SAVE_GUARD.equals(a.id) && ks.equals(Shortcuts.parse("ctrl S"))))
            notes.add(common + " " + a.label + " will take it over" + (Shortcuts.IN_CODE.equals(a.where) ? " in scripts." : "."));
        if (!notes.isEmpty()) {
            int r = JOptionPane.showConfirmDialog(dialog, String.join("\n", notes) + "\n\nUse " + Shortcuts.text(ks) + " anyway?",
                    "Use " + Shortcuts.text(ks) + "?", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (r != JOptionPane.OK_OPTION) return;
        }
        edited = edited.withAdded(a.id, ks);
        changed();
    }

    private void removeKey() {
        Shortcuts.Action a = selected();
        if (a == null) return;
        List<KeyStroke> ks = new ArrayList<>(edited.keys(a.id));
        if (ks.isEmpty()) return;
        KeyStroke gone = ks.get(0);
        if (ks.size() > 1) {
            String[] names = ks.stream().map(Shortcuts::text).toArray(String[]::new);
            Object pick = JOptionPane.showInputDialog(dialog, "Remove which key from \"" + a.label + "\"?", "Remove key",
                    JOptionPane.QUESTION_MESSAGE, null, names, names[0]);
            if (pick == null) return;
            gone = ks.get(java.util.Arrays.asList(names).indexOf(pick));
        }
        ks.remove(gone);
        edited = edited.with(a.id, ks);
        changed();
    }

    private void turnOff() {
        Shortcuts.Action a = selected();
        if (a == null) return;
        edited = edited.with(a.id, new ArrayList<>());
        changed();
    }

    /** This action back to its default keys (taking them from any action that has them now). */
    private void resetOne() {
        Shortcuts.Action a = selected();
        if (a == null) return;
        Shortcuts s = edited.with(a.id, new ArrayList<>());
        for (KeyStroke ks : a.defaults) s = s.withAdded(a.id, ks);
        edited = s;
        changed();
    }

    private void resetAll() {
        edited = Shortcuts.defaults();
        changed();
    }

    private void save() {
        try {
            ShortcutSettings.save(edited);
        } catch (IOException | RuntimeException ex) {
            JOptionPane.showMessageDialog(dialog, "Couldn't save the shortcuts:\n" + ex, "Keyboard Shortcuts",
                    JOptionPane.ERROR_MESSAGE);
            return;
        }
        dialog.dispose();
    }

    private final class Model extends AbstractTableModel {
        private final String[] cols = {"Group", "Action", "Keys", "Where"};

        @Override public int getRowCount() { return Shortcuts.ACTIONS.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }

        @Override
        public Object getValueAt(int row, int col) {
            Shortcuts.Action a = Shortcuts.ACTIONS.get(row);
            switch (col) {
                case 0: return a.group;
                case 1: return a.label;
                case 2: {
                    String t = Shortcuts.text(edited.keys(a.id));
                    return edited.isDefault(a.id) ? t : "<html><b>" + t + "</b></html>";
                }
                default: return a.where;
            }
        }
    }

    /** A small modal window that waits for one key press (with its modifiers). */
    private static final class KeyCapture {
        static KeyStroke ask(Window owner, String what) {
            JDialog d = new JDialog(owner, "Add key", java.awt.Dialog.ModalityType.APPLICATION_MODAL);
            d.getRootPane().putClientProperty(Picker.MARK, Boolean.TRUE);
            KeyStroke[] got = {null};
            JLabel l = new JLabel("<html><div style='text-align:center'>Press the keys for<br><b>" + what
                    + "</b><br><br><span style='font-size:smaller'>Esc cancels</span></div></html>", SwingConstants.CENTER);
            l.setFont(l.getFont().deriveFont(Font.PLAIN, l.getFont().getSize2D() + 1f));
            l.setBorder(BorderFactory.createEmptyBorder(18, 24, 18, 24));
            l.setFocusable(true);
            l.setFocusTraversalKeysEnabled(false);   // so Ctrl+Tab and Tab arrive as keys
            l.addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    int code = e.getKeyCode();
                    int mods = e.getModifiersEx() & Shortcuts.MODS;
                    e.consume();
                    if (Shortcuts.isModifierKey(code)) return;   // wait for the real key
                    if (code == KeyEvent.VK_ESCAPE && mods == 0) {
                        d.dispose();
                        return;
                    }
                    got[0] = KeyStroke.getKeyStroke(code, mods);
                    d.dispose();
                }
            });
            d.setContentPane(l);
            d.pack();
            d.setSize(Math.max(d.getWidth(), 360), d.getHeight());
            d.setLocationRelativeTo(owner);
            d.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowOpened(java.awt.event.WindowEvent e) {
                    l.requestFocusInWindow();
                }
            });
            d.setVisible(true);   // blocks until a key or Esc
            return got[0];
        }
    }
}
