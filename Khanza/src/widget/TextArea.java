package widget;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.HierarchyEvent;
import java.awt.geom.RoundRectangle2D;
import java.beans.PropertyChangeListener;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;

/** TextArea RSAJJP: sudut melengkung dan outline fokus biru satu piksel. */
public class TextArea extends JTextArea {
    private static final long serialVersionUID = 2L;
    private static final Color GARIS = new Color(180, 180, 180);
    private static final Color FOKUS = new Color(0, 156, 215);
    private static final String PEMILIK = "widget.TextArea.bingkaiPemilik";
    private static final int ARC = 12;

    private JScrollPane scrollPane;
    private JViewport viewportTerpasang;
    private Border borderSebelum;
    private Border viewportBorderSebelum;
    private boolean opaqueSebelum;
    private boolean viewportOpaqueSebelum;
    private Color viewportWarnaSebelum;
    private boolean mengganti;
    private boolean siap;
    private final Border borderSendiri = new BorderBulat(false);
    private final Border borderScroll = new BorderBulat(true);
    private final Border padding = BorderFactory.createEmptyBorder(4, 5, 4, 5);
    private final Border viewportKosong = BorderFactory.createEmptyBorder();
    private final PropertyChangeListener perubahanScroll = e -> {
        if (mengganti || scrollPane == null) return;
        if ("border".equals(e.getPropertyName()) && e.getNewValue() != borderScroll) {
            borderSebelum = (Border) e.getNewValue();
            aturBingkai();
        } else if ("viewportBorder".equals(e.getPropertyName()) && e.getNewValue() != viewportKosong) {
            viewportBorderSebelum = (Border) e.getNewValue();
            aturBingkai();
        } else if ("viewport".equals(e.getPropertyName())) {
            hubungkan(indukScroll());
        }
    };

    public TextArea() {
        super();
        setLineWrap(true);
        setWrapStyleWord(true);
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        setFont(os.contains("win") ? new Font("Segoe UI", Font.PLAIN, 12)
                : os.contains("mac") ? new Font("San Francisco", Font.PLAIN, 13)
                : new Font("Tahoma", Font.PLAIN, 11));
        // Warna seleksi lama tetap dipertahankan; revisi berfokus pada bingkai.
        setSelectionColor(Color.WHITE);
        setSelectedTextColor(Color.RED);
        setForeground(new Color(50, 50, 50));
        setBackground(Color.WHITE);
        setOpaque(false);
        setBorder(borderSendiri);
        siap = true;
        addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { segarkanBingkai(); }
            @Override public void focusLost(FocusEvent e) { segarkanBingkai(); }
        });
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & (HierarchyEvent.PARENT_CHANGED
                    | HierarchyEvent.DISPLAYABILITY_CHANGED | HierarchyEvent.SHOWING_CHANGED)) != 0) {
                hubungkan(indukScroll());
            }
        });
        addPropertyChangeListener(e -> {
            if ("background".equals(e.getPropertyName())) {
                if (viewportTerpasang != null) viewportTerpasang.setBackground(getBackground());
                segarkanBingkai();
            } else if ("enabled".equals(e.getPropertyName())) {
                segarkanBingkai();
            }
        });
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (siap) {
            setBorder(scrollPane == null ? borderSendiri : padding);
            aturBingkai();
        }
    }

    // Hanya viewport yang menampilkan TextArea ini secara langsung. ScrollPane
    // yang membungkus seluruh halaman/form tidak ikut berubah.
    private JScrollPane indukScroll() {
        if (!(getParent() instanceof JViewport)) return null;
        JViewport vp = (JViewport) getParent();
        if (vp.getView() != this || !(vp.getParent() instanceof JScrollPane)) return null;
        JScrollPane sp = (JScrollPane) vp.getParent();
        return sp.getViewport() == vp ? sp : null;
    }

    private void hubungkan(JScrollPane pane) {
        if (pane == scrollPane && (pane == null || pane.getViewport() == viewportTerpasang)) return;
        lepaskan();
        if (pane == null) return;
        scrollPane = pane;
        viewportTerpasang = pane.getViewport();
        borderSebelum = pane.getBorder();
        viewportBorderSebelum = pane.getViewportBorder();
        opaqueSebelum = pane.isOpaque();
        if (viewportTerpasang != null) {
            viewportOpaqueSebelum = viewportTerpasang.isOpaque();
            viewportWarnaSebelum = viewportTerpasang.getBackground();
            viewportTerpasang.setOpaque(true);
            viewportTerpasang.setBackground(getBackground());
        }
        pane.putClientProperty(PEMILIK, this);
        pane.addPropertyChangeListener(perubahanScroll);
        setOpaque(true);
        setBorder(padding);
        aturBingkai();
    }

    private void aturBingkai() {
        if (scrollPane == null || mengganti) return;
        mengganti = true;
        try {
            scrollPane.setOpaque(false);
            scrollPane.setBorder(borderScroll);
            scrollPane.setViewportBorder(viewportKosong);
            scrollPane.revalidate();
            scrollPane.repaint();
        } finally { mengganti = false; }
    }

    private void lepaskan() {
        if (scrollPane == null) return;
        JScrollPane lama = scrollPane;
        lama.removePropertyChangeListener(perubahanScroll);
        if (lama.getClientProperty(PEMILIK) == this) {
            lama.putClientProperty(PEMILIK, null);
            if (lama.getBorder() == borderScroll) lama.setBorder(borderSebelum);
            if (lama.getViewportBorder() == viewportKosong) lama.setViewportBorder(viewportBorderSebelum);
            lama.setOpaque(opaqueSebelum);
            if (viewportTerpasang != null) {
                viewportTerpasang.setOpaque(viewportOpaqueSebelum);
                viewportTerpasang.setBackground(viewportWarnaSebelum);
            }
            lama.revalidate();
            lama.repaint();
        }
        scrollPane = null;
        viewportTerpasang = null;
        setBorder(borderSendiri);
        setOpaque(false);
    }

    private void segarkanBingkai() {
        repaint();
        if (scrollPane != null) scrollPane.repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (scrollPane != null) {
            // Native TextUI membersihkan area teks, termasuk repaint parsial
            // saat mengetik, menghapus teks, memilih teks, dan menggulir.
            super.paintComponent(g);
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D shape = new RoundRectangle2D.Float(.5f, .5f, getWidth() - 1, getHeight() - 1, ARC, ARC);
            g2.setColor(getBackground());
            g2.fill(shape);
            g2.clip(shape);
            super.paintComponent(g2);
        } finally { g2.dispose(); }
    }

    /** API lama: membuat pembungkus dengan scrollbar vertikal sesuai kebutuhan. */
    public JScrollPane createVerticalScrollPane() {
        JScrollPane pane = new JScrollPane(this);
        pane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        pane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        setScrollPane(pane);
        return pane;
    }

    /** API lama tetap tersedia; form biasa juga terdeteksi otomatis. */
    public void setScrollPane(JScrollPane pane) {
        hubungkan(pane);
    }

    private final class BorderBulat extends AbstractBorder {
        private static final long serialVersionUID = 1L;
        private final boolean pembungkus;
        BorderBulat(boolean pembungkus) { this.pembungkus = pembungkus; }
        @Override
        public Insets getBorderInsets(Component c) {
            return pembungkus ? new Insets(4, 4, 4, 4) : new Insets(5, 6, 5, 6);
        }
        @Override
        public Insets getBorderInsets(Component c, Insets insets) {
            Insets pad = getBorderInsets(c);
            insets.set(pad.top, pad.left, pad.bottom, pad.right);
            return insets;
        }
        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D r = new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, ARC, ARC);
                if (pembungkus) {
                    g2.setColor(getBackground());
                    g2.fill(r);
                }
                g2.setColor(!isEnabled() ? new Color(0xD0D0D0) : isFocusOwner() ? FOKUS : GARIS);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(r);
            } finally { g2.dispose(); }
        }
    }
}
