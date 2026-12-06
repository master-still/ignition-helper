package community.ignitionhelper;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.JTextComponent;

import community.ignitionhelper.Snippets.Snippet;

/**
 * Tools > Master Ignition Helper > Snippets...: the user's snippets, a list and the selected one
 * (name, trigger, description, code). New, Duplicate, Delete, Import/Export (the common JSON snippet format),
 * Restore starters; Save checks them and keeps them for this user on this PC (SnippetSettings).
 */
final class SnippetsDialog {
    private static JDialog open;

    private final JDialog dialog;
    private final List<Snippet> saved;
    private final List<Snippet> work;
    private final DefaultListModel<Snippet> listModel = new DefaultListModel<>();
    private final JList<Snippet> list = new JList<>(listModel);
    private final JTextField name = new JTextField();
    private final JTextField trigger = new JTextField();
    private final JTextField description = new JTextField();
    private final JTextArea body = new JTextArea();
    private boolean loading;
    private int shown = -1;

    private SnippetsDialog(Window owner) {
        saved = new ArrayList<>(SnippetSettings.current());
        work = new ArrayList<>(saved);
        dialog = new JDialog(owner, "Master Ignition Helper: Snippets", java.awt.Dialog.ModalityType.MODELESS);
        dialog.getRootPane().putClientProperty(Picker.MARK, Boolean.TRUE);
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                cancel();
            }

            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                if (open == dialog) open = null;
            }
        });

        JLabel help = new JLabel("<html>In a script, type a snippet's <b>trigger</b> and press <b>Tab</b>. "
                + "Then <b>Tab</b> / <b>Shift+Tab</b> move between the places to fill in, Esc stops.</html>");
        help.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));

        // --- the list, left ---
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) showSelected();
        });
        JScrollPane listScroll = new JScrollPane(list);
        listScroll.setPreferredSize(new Dimension(250, 380));
        JPanel listButtons = new JPanel(new GridLayout(1, 0, 4, 0));
        listButtons.add(button("New", this::addNew));
        listButtons.add(button("Duplicate", this::duplicate));
        listButtons.add(button("Delete", this::delete));
        JPanel left = new JPanel(new BorderLayout(0, 4));
        left.add(listScroll, BorderLayout.CENTER);
        left.add(listButtons, BorderLayout.SOUTH);

        // --- the selected snippet, right ---
        body.setFont(new Font(Font.MONOSPACED, Font.PLAIN, UIManager.getFont("Label.font") != null
                ? UIManager.getFont("Label.font").getSize() + 1 : 13));
        body.setTabSize(4);
        JScrollPane bodyScroll = new JScrollPane(body);
        bodyScroll.setPreferredSize(new Dimension(560, 300));
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 4, 2, 4);
        c.anchor = GridBagConstraints.WEST;
        row(form, c, 0, "Name", name);
        row(form, c, 1, "Trigger", trigger);
        row(form, c, 2, "Description", description);
        c.gridx = 0;
        c.gridy = 3;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.NORTHWEST;
        form.add(new JLabel("Code"), c);
        c.gridx = 1;
        c.weightx = 1;
        c.weighty = 1;
        c.fill = GridBagConstraints.BOTH;
        form.add(bodyScroll, c);
        JLabel syntax = new JLabel("<html><div style='width:480px'><code>${1:text}</code> a place to fill in (1, 2, 3 ... in Tab order), "
                + "<code>$0</code> where the cursor ends, the same number twice is typed in both at once, "
                + "<code>\\$</code> a plain $. Indent with tabs: lines after the first get the indent of the line "
                + "you type the trigger on.</div></html>");
        syntax.setFont(syntax.getFont().deriveFont(syntax.getFont().getSize2D() - 1f));
        c.gridy = 4;
        c.weighty = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.WEST;
        form.add(syntax, c);
        for (JTextComponent t : new JTextComponent[] {name, trigger, description, body})
            t.getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent e) { edited(); }
                @Override public void removeUpdate(DocumentEvent e) { edited(); }
                @Override public void changedUpdate(DocumentEvent e) { }
            });

        // --- bottom ---
        JPanel files = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        files.add(button("Import...", this::importFile));
        files.add(button("Export...", this::exportFile));
        files.add(button("Restore starters", this::restoreStarters));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton save = button("Save", this::save);
        buttons.add(save);
        buttons.add(button("Cancel", this::cancel));
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(files, BorderLayout.WEST);
        bottom.add(buttons, BorderLayout.EAST);
        String problem = SnippetSettings.loadProblem();
        JLabel where = new JLabel(problem == null ? "Saved in " + SnippetSettings.file()
                : "<html><b>Your snippets file couldn't be read</b> (" + GuideText.esc(problem)
                + "): the starters are shown, and Save replaces that file.</html>");
        where.setFont(where.getFont().deriveFont(where.getFont().getSize2D() - 1f));
        where.setBorder(BorderFactory.createEmptyBorder(6, 4, 0, 0));
        bottom.add(where, BorderLayout.SOUTH);
        bottom.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));

        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        p.add(help, BorderLayout.NORTH);
        p.add(left, BorderLayout.WEST);
        p.add(form, BorderLayout.CENTER);
        p.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(p);
        dialog.getRootPane().registerKeyboardAction(e -> cancel(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        refill(0);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
    }

    static void show(Window owner) {
        if (open != null && open.isDisplayable()) {
            open.toFront();
            return;
        }
        SnippetsDialog d = new SnippetsDialog(owner);
        open = d.dialog;
        d.dialog.setVisible(true);
    }

    static void closeOpen() {
        if (open != null) open.dispose();
        open = null;
    }

    private static void row(JPanel form, GridBagConstraints c, int y, String label, JComponent field) {
        c.gridx = 0;
        c.gridy = y;
        c.weightx = 0;
        c.weighty = 0;
        c.fill = GridBagConstraints.NONE;
        form.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, c);
    }

    private static JButton button(String text, Runnable r) {
        JButton b = new JButton(text);
        b.addActionListener(e -> r.run());
        return b;
    }

    /** The list again from work, with row select selected. */
    private void refill(int select) {
        loading = true;
        listModel.clear();
        for (Snippet s : work) listModel.addElement(s);
        loading = false;
        shown = -1;
        if (work.isEmpty()) {
            showSelected();
            return;
        }
        int i = Math.max(0, Math.min(select, work.size() - 1));
        list.setSelectedIndex(i);
        list.ensureIndexIsVisible(i);
        showSelected();
    }

    private void showSelected() {
        if (loading) return;
        int i = list.getSelectedIndex();
        if (i == shown) return;
        shown = i;
        loading = true;
        Snippet s = i >= 0 && i < work.size() ? work.get(i) : null;
        name.setText(s == null ? "" : s.name);
        trigger.setText(s == null ? "" : s.trigger);
        description.setText(s == null ? "" : s.description);
        body.setText(s == null ? "" : s.body);
        body.setCaretPosition(0);
        for (JTextComponent t : new JTextComponent[] {name, trigger, description, body}) t.setEnabled(s != null);
        loading = false;
    }

    /** A field changed: the selected snippet takes it at once. */
    private void edited() {
        if (loading || shown < 0 || shown >= work.size()) return;
        Snippet s = new Snippet(name.getText(), trigger.getText().trim(), description.getText(), body.getText());
        work.set(shown, s);
        loading = true;
        listModel.set(shown, s);
        loading = false;
    }

    private String freeTrigger(String base) {
        String t = base;
        for (int n = 2; triggerUsed(t); n++) t = base + n;
        return t;
    }

    private boolean triggerUsed(String t) {
        for (Snippet s : work) if (s.trigger.equals(t)) return true;
        return false;
    }

    private String freeName(String base) {
        String n = base;
        for (int k = 2; nameUsed(n); k++) n = base + " (" + k + ")";
        return n;
    }

    private boolean nameUsed(String n) {
        for (Snippet s : work) if (s.name.equals(n)) return true;
        return false;
    }

    private void addNew() {
        work.add(new Snippet(freeName("New snippet"), freeTrigger("snip"), "", "${1:code}$0"));
        refill(work.size() - 1);
        name.requestFocusInWindow();
        name.selectAll();
    }

    private void duplicate() {
        int i = list.getSelectedIndex();
        if (i < 0) return;
        Snippet s = work.get(i);
        work.add(i + 1, new Snippet(freeName(s.name), freeTrigger(s.trigger), s.description, s.body));
        refill(i + 1);
    }

    private void delete() {
        int i = list.getSelectedIndex();
        if (i < 0) return;
        work.remove(i);
        refill(i);
    }

    /** The starters back as they ship: replaces ones with the same name, adds missing ones. */
    private void restoreStarters() {
        int r = JOptionPane.showConfirmDialog(dialog, "Put the starter snippets back as they ship?\n"
                + "Starters you changed or deleted come back; your own snippets stay.",
                "Restore starters", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (r != JOptionPane.OK_OPTION) return;
        List<String> skipped = new ArrayList<>();
        for (Snippet d : Snippets.defaults()) {
            int same = indexOfName(d.name);
            if (same >= 0) {
                work.set(same, d);
                continue;
            }
            if (triggerUsed(d.trigger)) {
                skipped.add(d.name + " (your snippet has its trigger \"" + d.trigger + "\")");
                continue;
            }
            work.add(d);
        }
        refill(list.getSelectedIndex());
        if (!skipped.isEmpty())
            JOptionPane.showMessageDialog(dialog, "Not put back:\n" + String.join("\n", skipped),
                    "Restore starters", JOptionPane.INFORMATION_MESSAGE);
    }

    private int indexOfName(String n) {
        for (int i = 0; i < work.size(); i++) if (work.get(i).name.equals(n)) return i;
        return -1;
    }

    private static JFileChooser chooser() {
        JFileChooser fc = new JFileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("Snippet files (*.json, *.code-snippets)", "json", "code-snippets"));
        return fc;
    }

    /** The common JSON snippet format (an editor's python.json or a .code-snippets file). Added to the list, kept on Save. */
    private void importFile() {
        JFileChooser fc = chooser();
        if (fc.showOpenDialog(dialog) != JFileChooser.APPROVE_OPTION) return;
        Path f = fc.getSelectedFile().toPath();
        List<String> problems = new ArrayList<>();
        List<Snippet> in;
        try {
            in = SnippetSettings.read(f, problems);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(dialog, "Couldn't read " + f + ":\n" + ex, "Import", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (in.isEmpty()) {
            JOptionPane.showMessageDialog(dialog, "No snippets found in " + f.getFileName()
                    + (problems.isEmpty() ? "." : ":\n" + list(problems)), "Import", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int clashes = 0;
        for (Snippet s : in) if (indexOfName(s.name) >= 0 || triggerUsed(s.trigger)) clashes++;
        boolean replace = false;
        if (clashes > 0) {
            int r = JOptionPane.showConfirmDialog(dialog, clashes + " of the " + in.size()
                    + " snippets have the same name or trigger as one of yours.\n\n"
                    + "Yes: replace yours with the imported ones.\nNo: keep yours, skip those.",
                    "Import", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (r != JOptionPane.YES_OPTION && r != JOptionPane.NO_OPTION) return;
            replace = r == JOptionPane.YES_OPTION;
        }
        int added = 0, replaced = 0, skipped = 0;
        for (Snippet s : in) {
            boolean clash = indexOfName(s.name) >= 0 || triggerUsed(s.trigger);
            if (clash && !replace) {
                skipped++;
                continue;
            }
            if (clash) {
                work.removeIf(w -> w.name.equals(s.name) || w.trigger.equals(s.trigger));
                replaced++;
            } else added++;
            work.add(s);
        }
        refill(work.size() - 1);
        StringBuilder msg = new StringBuilder(added + " added, " + replaced + " replaced, " + skipped + " skipped.");
        if (!problems.isEmpty()) msg.append("\n\nNot imported:\n").append(list(problems));
        msg.append("\n\nClick Save to keep them.");
        JOptionPane.showMessageDialog(dialog, msg.toString(), "Import", JOptionPane.INFORMATION_MESSAGE);
    }

    private void exportFile() {
        List<String> problems = Snippets.problems(work);
        if (!problems.isEmpty()) {
            JOptionPane.showMessageDialog(dialog, "Fix these first:\n" + list(problems), "Export", JOptionPane.WARNING_MESSAGE);
            return;
        }
        JFileChooser fc = chooser();
        fc.setSelectedFile(new File("ignition-snippets.json"));
        if (fc.showSaveDialog(dialog) != JFileChooser.APPROVE_OPTION) return;
        Path f = fc.getSelectedFile().toPath();
        if (!f.getFileName().toString().contains(".")) f = f.resolveSibling(f.getFileName() + ".json");
        if (Files.exists(f) && JOptionPane.showConfirmDialog(dialog, f.getFileName() + " exists. Replace it?", "Export",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        try {
            SnippetSettings.write(work, f);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(dialog, "Couldn't write " + f + ":\n" + ex, "Export", JOptionPane.ERROR_MESSAGE);
            return;
        }
        JOptionPane.showMessageDialog(dialog, work.size() + " snippets exported to\n" + f
                + "\n\n(The JSON snippet format popular code editors use, so it works there too.)", "Export", JOptionPane.INFORMATION_MESSAGE);
    }

    private static String list(List<String> items) {
        List<String> some = items.size() > 12 ? new ArrayList<>(items.subList(0, 12)) : items;
        String s = "- " + String.join("\n- ", some);
        return items.size() > 12 ? s + "\n(and " + (items.size() - 12) + " more)" : s;
    }

    private void save() {
        List<String> problems = Snippets.problems(work);
        if (!problems.isEmpty()) {
            JOptionPane.showMessageDialog(dialog, "Fix these first:\n" + list(problems), "Snippets", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            SnippetSettings.save(work);
        } catch (IOException | RuntimeException ex) {
            JOptionPane.showMessageDialog(dialog, "Couldn't save the snippets:\n" + ex, "Snippets", JOptionPane.ERROR_MESSAGE);
            return;
        }
        dialog.dispose();
    }

    private void cancel() {
        if (!work.equals(saved) && JOptionPane.showConfirmDialog(dialog, "Throw away your changes to the snippets?",
                "Snippets", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) != JOptionPane.OK_OPTION) return;
        dialog.dispose();
    }
}
