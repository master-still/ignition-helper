package community.ignitionhelper;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * A small type-to-filter list over the Designer (quick open, go to function). The keyboard
 * stays in the text field: Up/Down/PgUp/PgDn move, Enter picks, Esc or clicking away closes.
 * Optionally a second list (Alt) shown while the query starts with one of its prefix characters,
 * as in code editors' quick open: Ctrl+T then ">" lists the current script's functions.
 */
final class Picker<T> {
    /** The second list: shown while the query starts with one of {@code prefixes}. */
    static final class Alt<T> {
        final String prefixes;
        final String title;
        final String emptyTitle;
        final List<Item<T>> items;
        final int preselect;
        final boolean prefixFirst;

        Alt(String prefixes, String title, String emptyTitle, List<Item<T>> items, int preselect, boolean prefixFirst) {
            this.prefixes = prefixes;
            this.title = title;
            this.emptyTitle = emptyTitle;
            this.items = items;
            this.preselect = preselect;
            this.prefixFirst = prefixFirst;
        }
    }

    static final class Item<T> {
        final String label;
        final String detail;
        final Icon icon;
        final T value;

        Item(String label, String detail, Icon icon, T value) {
            this.label = label;
            this.detail = detail;
            this.icon = icon;
            this.value = value;
        }
    }

    /** Marks the helper's own windows, so the key dispatcher leaves them alone. */
    static final String MARK = "ignitionhelper.picker";

    private static Picker<?> open;

    private final JDialog dialog;
    private final JTextField query = new JTextField();
    private final DefaultListModel<Item<T>> model = new DefaultListModel<>();
    private final JList<Item<T>> list = new JList<>(model);
    private final List<Item<T>> items;
    private final boolean prefixFirst;
    private final String title;
    private final JLabel heading;
    private Alt<T> alt;
    private final Consumer<T> onAccept;
    private final Runnable onCancel;
    private boolean closed;
    private long shownAt;

    private Picker(Window owner, String title, List<Item<T>> items, boolean prefixFirst,
                   Consumer<T> onAccept, Runnable onCancel) {
        this.items = items;
        this.prefixFirst = prefixFirst;
        this.title = title;
        this.onAccept = onAccept;
        this.onCancel = onCancel;

        dialog = new JDialog(owner, title, java.awt.Dialog.ModalityType.MODELESS);
        dialog.setUndecorated(true);
        dialog.getRootPane().putClientProperty(MARK, Boolean.TRUE);

        heading = new JLabel(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD));
        heading.setBorder(BorderFactory.createEmptyBorder(0, 2, 4, 0));
        query.setFont(query.getFont().deriveFont(query.getFont().getSize2D() + 2f));

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFocusable(false);
        list.setCellRenderer(new Renderer<>());
        list.setVisibleRowCount(16);
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) accept();
            }
        });

        JPanel top = new JPanel(new BorderLayout());
        top.add(heading, BorderLayout.NORTH);
        top.add(query, BorderLayout.CENTER);
        JPanel p = new JPanel(new BorderLayout(0, 6));
        Color line = UIManager.getColor("Separator.foreground");
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(line != null ? line : Color.GRAY),
                BorderFactory.createEmptyBorder(8, 8, 8, 8)));
        p.add(top, BorderLayout.NORTH);
        JScrollPane sp = new JScrollPane(list);
        sp.setPreferredSize(new Dimension(640, 380));
        p.add(sp, BorderLayout.CENTER);
        dialog.setContentPane(p);

        bind("UP", () -> move(-1));
        bind("DOWN", () -> move(1));
        bind("PAGE_UP", () -> move(-10));
        bind("PAGE_DOWN", () -> move(10));
        bind("ENTER", this::accept);
        bind("ESCAPE", this::cancel);

        query.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { refill(-1); }
            @Override public void removeUpdate(DocumentEvent e) { refill(-1); }
            @Override public void changedUpdate(DocumentEvent e) { refill(-1); }
        });
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowDeactivated(WindowEvent e) {
                if (closed) return;
                // Right after opening, the component the key came from (a code editor) can take
                // the focus back for a moment: take it back instead of closing.
                if (System.currentTimeMillis() - shownAt < 500) {
                    SwingUtilities.invokeLater(() -> {
                        if (closed) return;
                        dialog.toFront();
                        query.requestFocusInWindow();
                    });
                    return;
                }
                // clicked somewhere else: close without taking the focus back
                close();
            }
        });
        dialog.pack();
        if (owner != null && owner.isShowing()) {
            Point o = owner.getLocationOnScreen();
            dialog.setLocation(o.x + (owner.getWidth() - dialog.getWidth()) / 2, o.y + 100);
        }
    }

    /** Show the list; preselect is an index into items, used while the query is empty. */
    static <T> void show(Window owner, String title, List<Item<T>> items, int preselect, boolean prefixFirst,
                         Consumer<T> onAccept, Runnable onCancel) {
        show(owner, title, items, preselect, prefixFirst, null, onAccept, onCancel);
    }

    /** Same, with a second list behind a prefix character (alt may be null). */
    static <T> void show(Window owner, String title, List<Item<T>> items, int preselect, boolean prefixFirst,
                         Alt<T> alt, Consumer<T> onAccept, Runnable onCancel) {
        closeOpen();
        Picker<T> p = new Picker<>(owner, title, items, prefixFirst, onAccept, onCancel);
        p.alt = alt;
        open = p;
        p.refill(preselect);
        p.shownAt = System.currentTimeMillis();
        p.dialog.setVisible(true);
        p.query.requestFocusInWindow();
    }

    static void closeOpen() {
        if (open != null) open.close();
        open = null;
    }

    private void bind(String key, Runnable r) {
        query.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key), key);
        query.getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                r.run();
            }
        });
    }

    private void refill(int preselect) {
        String q = query.getText().trim();
        List<Item<T>> source = items;
        boolean pf = prefixFirst;
        String head = title;
        if (alt != null && !q.isEmpty() && alt.prefixes.indexOf(q.charAt(0)) >= 0) {
            source = alt.items;
            pf = alt.prefixFirst;
            q = q.substring(1).trim();
            head = alt.items.isEmpty() ? alt.emptyTitle : alt.title;
            if (preselect < 0 && q.isEmpty()) preselect = alt.preselect;
        }
        heading.setText(head);
        List<Item<T>> shown = Fuzzy.filter(source, q, it -> it.label, pf);
        model.clear();
        for (Item<T> it : shown) model.addElement(it);
        if (!shown.isEmpty()) {
            int i = preselect >= 0 && preselect < shown.size() ? preselect : 0;
            list.setSelectedIndex(i);
            list.ensureIndexIsVisible(i);
        }
    }

    private void move(int d) {
        int n = model.getSize();
        if (n == 0) return;
        int i = Math.max(0, Math.min(n - 1, Math.max(0, list.getSelectedIndex()) + d));
        list.setSelectedIndex(i);
        list.ensureIndexIsVisible(i);
    }

    private void accept() {
        Item<T> it = list.getSelectedValue();
        if (it == null) return;
        close();
        // after the dialog is gone and the Designer window has the focus back
        SwingUtilities.invokeLater(() -> onAccept.accept(it.value));
    }

    private void cancel() {
        close();
        if (onCancel != null) SwingUtilities.invokeLater(onCancel);
    }

    private void close() {
        if (closed) return;
        closed = true;
        if (open == this) open = null;
        dialog.dispose();
    }

    private static final class Renderer<T> extends JPanel implements ListCellRenderer<Item<T>> {
        private final JLabel name = new JLabel();
        private final JLabel detail = new JLabel();

        Renderer() {
            super(new BorderLayout(12, 0));
            setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 6));
            name.setIconTextGap(6);
            add(name, BorderLayout.CENTER);
            add(detail, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Item<T>> list, Item<T> value, int index,
                                                      boolean selected, boolean focus) {
            name.setText(value.label);
            name.setIcon(value.icon);
            detail.setText(value.detail == null ? "" : value.detail);
            Color bg = selected ? list.getSelectionBackground() : list.getBackground();
            Color fg = selected ? list.getSelectionForeground() : list.getForeground();
            setBackground(bg);
            name.setForeground(fg);
            Color dim = UIManager.getColor("Label.disabledForeground");
            detail.setForeground(selected || dim == null ? fg : dim);
            name.setFont(list.getFont());
            detail.setFont(list.getFont().deriveFont(list.getFont().getSize2D() - 1f));
            return this;
        }
    }
}
