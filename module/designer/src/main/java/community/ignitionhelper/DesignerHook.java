package community.ignitionhelper;

import java.awt.KeyboardFocusManager;
import java.awt.Window;

import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;

import com.inductiveautomation.ignition.common.licensing.LicenseState;
import com.inductiveautomation.ignition.designer.model.AbstractDesignerModuleHook;
import com.inductiveautomation.ignition.designer.model.DesignerContext;
import com.inductiveautomation.ignition.designer.model.menu.JMenuMerge;
import com.inductiveautomation.ignition.designer.model.menu.MenuBarMerge;
import com.inductiveautomation.ignition.designer.model.menu.WellKnownMenuConstants;

/**
 * Designer-scope entry point: reads the user's keyboard shortcuts and installs the keys when the
 * Designer starts, removes them on shutdown, and adds Tools > Master Ignition Helper (Keyboard
 * Shortcuts..., Snippets..., Guide).
 */
public class DesignerHook extends AbstractDesignerModuleHook {
    static final String MODULE_ID = "community.master-ignition-helper";

    private DesignerContext context;
    private Keys keys;

    @Override
    public void startup(DesignerContext context, LicenseState activationState) {
        this.context = context;
        ShortcutSettings.load();
        SnippetSettings.load();
        keys = new Keys(context);
        SwingUtilities.invokeLater(keys::install);
    }

    @Override
    public void shutdown() {
        Keys k = keys;
        keys = null;
        SwingUtilities.invokeLater(() -> {
            ShortcutsDialog.closeOpen();
            Guide.closeOpen();
            SnippetsDialog.closeOpen();
            if (k != null) k.uninstall();
        });
    }

    /**
     * Tools > Master Ignition Helper > Keyboard Shortcuts... / Snippets... / Guide. A JMenuMerge named "tools"
     * merges into the Designer's own Tools menu instead of adding a menu to the bar.
     */
    @Override
    public MenuBarMerge getModuleMenu() {
        MenuBarMerge bar = new MenuBarMerge(MODULE_ID);
        // Built exactly like the Designer's own Tools menu (IgnitionDesigner$Handler: name "tools",
        // label key "Menu.Tools", group TOOLS_MENU_LOCATION): a merge only joins an existing menu
        // when the name AND the group match. Without the group (1.0.15) it became a second menu
        // labelled "¿tools?".
        JMenuMerge tools = new JMenuMerge(WellKnownMenuConstants.TOOLS_MENU_NAME, "Menu.Tools");
        JMenu helper = new JMenu("Master Ignition Helper");
        JMenuItem shortcuts = new JMenuItem("Keyboard Shortcuts...");
        shortcuts.addActionListener(e -> ShortcutsDialog.show(owner()));
        JMenuItem snippets = new JMenuItem("Snippets...");
        snippets.addActionListener(e -> SnippetsDialog.show(owner()));
        JMenuItem guide = new JMenuItem("Guide");
        guide.addActionListener(e -> Guide.show(owner()));
        helper.add(shortcuts);
        helper.add(snippets);
        helper.add(guide);
        tools.add(helper);
        bar.add(WellKnownMenuConstants.TOOLS_MENU_LOCATION, tools);
        return bar;
    }

    private Window owner() {
        if (context != null && context.getFrame() != null) return context.getFrame();
        return KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
    }
}
