package bridging;

import java.awt.Component;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import javax.swing.JDialog;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;

/** Places the outpatient referral dialog inside the calling form's area. */
final class BPJSRujukanJendelaRalan {
    private static final int LEBAR_TANPA_PEMANGGIL = 1320;
    private static final int MAX_HEIGHT = 880;
    private static final int MARGIN_VERTIKAL = 12;

    private final JDialog dialog;
    private Component anchor;
    private Window parentWindow;
    private final ComponentAdapter listener = new ComponentAdapter() {
        @Override public void componentMoved(ComponentEvent event) { pasangUkuran(); }
        @Override public void componentResized(ComponentEvent event) { pasangUkuran(); }
        @Override public void componentShown(ComponentEvent event) { pasangUkuran(); }
    };

    BPJSRujukanJendelaRalan(JDialog dialog) {
        this.dialog = dialog;
    }

    void ikuti(Component parent) {
        lepas();
        if (parent == null) return;
        anchor = parent instanceof RootPaneContainer
                ? ((RootPaneContainer) parent).getContentPane() : parent;
        parentWindow = parent instanceof Window ? (Window) parent : SwingUtilities.getWindowAncestor(parent);
        anchor.addComponentListener(listener);
        if (parentWindow != null && parentWindow != anchor) parentWindow.addComponentListener(listener);
        pasangUkuran();
    }

    void pasangUkuran() {
        GraphicsConfiguration monitor = anchor == null ? dialog.getGraphicsConfiguration()
                : anchor.getGraphicsConfiguration();
        if (monitor == null) monitor = dialog.getGraphicsConfiguration();
        if (monitor == null) return;
        Rectangle bounds = monitor.getBounds();
        Insets taskbar = Toolkit.getDefaultToolkit().getScreenInsets(monitor);
        Rectangle area = new Rectangle(bounds.x + taskbar.left, bounds.y + taskbar.top,
                bounds.width - taskbar.left - taskbar.right, bounds.height - taskbar.top - taskbar.bottom);
        Rectangle lokasi = null;
        if (anchor != null && anchor.isShowing() && anchor.getWidth() > 0 && anchor.getHeight() > 0) {
            Point layar = anchor.getLocationOnScreen();
            lokasi = new Rectangle(layar.x, layar.y, anchor.getWidth(), anchor.getHeight());
        }
        dialog.setBounds(ukuran(lokasi, area));
    }

    static Rectangle ukuran(Rectangle induk, Rectangle layar) {
        Rectangle bagianPemanggil = induk == null ? null : induk.intersection(layar);
        boolean adaPemanggil = bagianPemanggil != null && !bagianPemanggil.isEmpty();
        Rectangle area = adaPemanggil ? bagianPemanggil : layar;
        int lebar = adaPemanggil ? area.width
                : Math.min(LEBAR_TANPA_PEMANGGIL, Math.max(1, area.width - 24));
        int tinggi = Math.min(MAX_HEIGHT, Math.max(1, area.height - 2 * MARGIN_VERTIKAL));
        return new Rectangle(area.x + (area.width - lebar) / 2,
                area.y + (area.height - tinggi) / 2, lebar, tinggi);
    }

    void lepas() {
        if (anchor != null) anchor.removeComponentListener(listener);
        if (parentWindow != null && parentWindow != anchor) parentWindow.removeComponentListener(listener);
        anchor = null;
        parentWindow = null;
    }
}
