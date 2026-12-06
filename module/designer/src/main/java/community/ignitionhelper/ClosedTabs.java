package community.ignitionhelper;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.ContainerEvent;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;

import javax.swing.SwingUtilities;

import com.inductiveautomation.ignition.common.resourcecollection.ResourcePath;
import com.inductiveautomation.ignition.designer.model.DesignerContext;
import com.inductiveautomation.ignition.designer.tabbedworkspace.ResourceEditor;
import com.inductiveautomation.ignition.designer.tabbedworkspace.TabbedResourceWorkspace;

/**
 * Ctrl+Shift+T: reopen the most recently closed editor tab, with the cursor where it was.
 *
 * Closing a tab removes its component from the workspace's tabbed pane; an AWT container
 * listener sees that for every workspace (also ones created later). A removal only counts once
 * the resource is open nowhere any more (dragging or reordering a tab removes and re-adds it).
 */
final class ClosedTabs implements AWTEventListener {
    private static final int MAX = 20;

    private static final class Closed {
        final ResourcePath path;
        final String name;
        final int caret;

        Closed(ResourcePath path, String name, int caret) {
            this.path = path;
            this.name = name;
            this.caret = caret;
        }
    }

    /** Newest first. */
    private final Deque<Closed> closed = new ArrayDeque<>();
    private final DesignerContext context;

    ClosedTabs(DesignerContext context) {
        this.context = context;
    }

    void install() {
        Toolkit.getDefaultToolkit().addAWTEventListener(this, AWTEvent.CONTAINER_EVENT_MASK);
    }

    void uninstall() {
        Toolkit.getDefaultToolkit().removeAWTEventListener(this);
        closed.clear();
    }

    @Override
    public void eventDispatched(AWTEvent event) {
        if (event.getID() != ContainerEvent.COMPONENT_REMOVED) return;
        ContainerEvent e = (ContainerEvent) event;
        Container parent = e.getContainer();
        TabbedResourceWorkspace ws = parent instanceof TabbedResourceWorkspace
                ? (TabbedResourceWorkspace) parent
                : (TabbedResourceWorkspace) SwingUtilities.getAncestorOfClass(TabbedResourceWorkspace.class, parent);
        if (ws == null) return;
        ResourceEditor<?> ed = editorIn(e.getChild());
        if (ed == null) return;
        ResourcePath path;
        String name;
        int caret;
        try {
            path = ed.getResourcePath();
            name = ed.getTabTitle();
            Code code = Code.find(ed, false);
            caret = code == null ? -1 : code.caret();
        } catch (RuntimeException ex) {
            return;
        }
        if (path == null) return;
        String shown = name == null || name.isBlank() ? path.getName() : name;
        // decide after the event: a tab that's only being moved is open again by then
        SwingUtilities.invokeLater(() -> {
            if (isOpen(path)) return;
            remove(path);
            closed.addFirst(new Closed(path, shown, caret));
            while (closed.size() > MAX) closed.removeLast();
        });
    }

    /** Reopen the newest closed tab that isn't open again already. */
    void reopen(Window frame) {
        while (!closed.isEmpty()) {
            Closed c = closed.removeFirst();
            if (isOpen(c.path)) continue;
            if (!QuickOpen.open(context, frame, c.path, c.name, c.caret))
                continue;   // gone from the project (deleted or renamed): try the one before
            return;
        }
        Toast.show(frame, "No closed tab to reopen");
    }

    private void remove(ResourcePath path) {
        for (Iterator<Closed> it = closed.iterator(); it.hasNext(); )
            if (it.next().path.equals(path)) it.remove();
    }

    private boolean isOpen(ResourcePath path) {
        for (TabbedResourceWorkspace ws : Ui.workspaces(context.getFrame())) {
            try {
                if (ws.isOpen(path)) return true;
            } catch (RuntimeException ignored) {
            }
        }
        return false;
    }

    /** The resource editor that a removed tab component is, or holds. */
    private static ResourceEditor<?> editorIn(Component c) {
        if (c instanceof ResourceEditor) return (ResourceEditor<?>) c;
        ResourceEditor<?>[] found = {null};
        Ui.walk(c, false, 4, x -> {
            if (x instanceof ResourceEditor) {
                found[0] = (ResourceEditor<?>) x;
                return true;
            }
            return false;
        });
        return found[0];
    }
}
