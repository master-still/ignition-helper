package community.ignitionhelper;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.html.HTMLDocument;
import javax.swing.text.html.HTMLEditorKit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tools > Master Ignition Helper > Guide: how to use the module, in a window inside the Designer.
 * The page is guide/guide.html in the module's jar, with its pictures and animations next to it
 * (GuideText fills in this user's keys). Nothing is written to disk and nothing goes over the
 * network: only a link the user clicks opens in their own browser.
 */
final class Guide {
    private static final Logger LOG = LoggerFactory.getLogger("IgnitionHelper");
    private static final String PAGE = "guide/guide.html";

    private static Guide open;

    private final JDialog dialog;
    private final JEditorPane pane = new JEditorPane();
    private final JScrollPane scroll = new JScrollPane(pane);
    private final HTMLEditorKit kit = new HTMLEditorKit();
    private Shortcuts shown;
    private java.util.List<Snippets.Snippet> shownSnippets;

    private Guide(Window owner) {
        dialog = new JDialog(owner, "Master Ignition Helper: Guide", java.awt.Dialog.ModalityType.MODELESS);
        dialog.getRootPane().putClientProperty(Picker.MARK, Boolean.TRUE);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (open == Guide.this) open = null;
            }
        });
        // keys changed in Keyboard Shortcuts while the guide is open: show the new ones
        dialog.addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowGainedFocus(WindowEvent e) {
                if (shown != ShortcutSettings.current() || shownSnippets != SnippetSettings.current()) render(true);
            }
        });

        pane.setEditable(false);
        pane.setEditorKit(kit);
        pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        java.awt.Font f = UIManager.getFont("Label.font");
        if (f != null) pane.setFont(f.deriveFont(java.awt.Font.PLAIN));   // some looks make labels bold
        pane.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        pane.addHyperlinkListener(this::link);
        scroll.setPreferredSize(new Dimension(880, 720));
        scroll.getVerticalScrollBar().setUnitIncrement(24);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 6));
        JButton top = new JButton("Contents");
        top.addActionListener(e -> scrollTo("top"));
        JButton keys = new JButton("Keyboard Shortcuts...");
        keys.addActionListener(e -> ShortcutsDialog.show(dialog));
        JButton close = new JButton("Close");
        close.addActionListener(e -> dialog.dispose());
        buttons.add(top);
        buttons.add(keys);
        buttons.add(close);

        JPanel p = new JPanel(new BorderLayout());
        p.add(scroll, BorderLayout.CENTER);
        p.add(buttons, BorderLayout.SOUTH);
        dialog.setContentPane(p);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        render(false);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
    }

    static void show(Window owner) {
        if (open != null && open.dialog.isDisplayable()) {
            open.dialog.toFront();
            return;
        }
        open = new Guide(owner);
        open.dialog.setVisible(true);
    }

    static void closeOpen() {
        if (open != null) open.dialog.dispose();
        open = null;
    }

    private void render(boolean keepPlace) {
        Point at = scroll.getViewport().getViewPosition();
        shown = ShortcutSettings.current();
        shownSnippets = SnippetSettings.current();
        URL base = Guide.class.getResource(PAGE);
        String html;
        try (InputStream in = Guide.class.getResourceAsStream(PAGE)) {
            if (in == null) throw new IllegalStateException(PAGE + " is not in the module");
            html = GuideText.render(new String(in.readAllBytes(), StandardCharsets.UTF_8), shown, shownSnippets,
                    name -> Guide.class.getResource("guide/" + name) != null);
        } catch (Exception ex) {
            LOG.warn("Master Ignition Helper: can't show the guide", ex);
            html = "<html><body><h2>The guide couldn't be loaded</h2><p>" + GuideText.esc(String.valueOf(ex))
                    + "</p></body></html>";
        }
        HTMLDocument doc = (HTMLDocument) kit.createDefaultDocument();
        doc.setBase(base);
        doc.putProperty("IgnoreCharsetDirective", Boolean.TRUE);
        Color link = UIManager.getColor("Component.linkColor");
        if (link != null) doc.getStyleSheet().addRule(String.format("a { color: #%06x; }", link.getRGB() & 0xffffff));
        try {
            kit.read(new StringReader(html), doc, 0);
        } catch (Exception ex) {
            LOG.warn("Master Ignition Helper: can't show the guide", ex);
        }
        pane.setDocument(doc);
        pane.setCaretPosition(0);
        if (keepPlace) SwingUtilities.invokeLater(() -> scroll.getViewport().setViewPosition(at));
        else SwingUtilities.invokeLater(() -> scroll.getViewport().setViewPosition(new Point(0, 0)));
    }

    private void scrollTo(String anchor) {
        if ("top".equals(anchor)) scroll.getViewport().setViewPosition(new Point(0, 0));
        else pane.scrollToReference(anchor);
    }

    /** #section: jump there; action:shortcuts: the shortcuts window; http(s): the user's browser. */
    private void link(HyperlinkEvent e) {
        if (e.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
        String d = e.getDescription() == null ? "" : e.getDescription().trim();
        if (d.startsWith("#")) {
            scrollTo(d.substring(1));
        } else if (d.equals("action:shortcuts")) {
            ShortcutsDialog.show(dialog);
        } else if (d.equals("action:snippets")) {
            SnippetsDialog.show(dialog);
        } else if (d.startsWith("http://") || d.startsWith("https://")) {
            try {
                Desktop.getDesktop().browse(new java.net.URI(d));
            } catch (Exception ex) {
                LOG.info("Master Ignition Helper: can't open {} in the browser", d, ex);
                Toast.show(dialog, "Couldn't open the browser. The link is: " + d);
            }
        }
    }
}
