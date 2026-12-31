package bridging;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import javax.swing.JComponent;

/** Menampilkan posisi relatif dari dua koordinat yang tercatat di SATUSEHAT. */
final class SatuSehatRujukanIgdPosisi extends JComponent {
    private Point2D.Double asal, tujuan;

    SatuSehatRujukanIgdPosisi() {
        setPreferredSize(new Dimension(225, 154));
        setMinimumSize(new Dimension(160, 120));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 184));
        setAlignmentX(LEFT_ALIGNMENT);
        setName("posisi_faskes_igd");
    }

    void tampilkan(Point2D.Double asal, Point2D.Double tujuan) {
        this.asal = asal;
        this.tujuan = tujuan;
        setToolTipText(asal == null || tujuan == null ? null : String.format(
                java.util.Locale.ROOT, "Asal %.5f, %.5f • Tujuan %.5f, %.5f", asal.y, asal.x, tujuan.y, tujuan.x));
        repaint();
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            int w = getWidth(), h = getHeight();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(242, 248, 247));
            g.fillRoundRect(0, 0, w, h, 16, 16);
            g.setColor(new Color(219, 233, 230));
            for (int x = 20; x < w; x += 20) g.drawLine(x, 8, x, h - 8);
            for (int y = 20; y < h; y += 20) g.drawLine(8, y, w - 8, y);
            g.setColor(new Color(64, 100, 99));
            g.drawString("↑ U", w - 36, 20);
            if (asal == null || tujuan == null) return;
            double dx = (tujuan.x - asal.x) * Math.cos(Math.toRadians((asal.y + tujuan.y) / 2));
            double dy = asal.y - tujuan.y;
            double skala = Math.min(Math.max(0, w - 100) / Math.max(0.00001, Math.abs(dx)),
                    Math.max(0, h - 75) / Math.max(0.00001, Math.abs(dy)));
            int x = (int) Math.round(dx * skala / 2), y = (int) Math.round(dy * skala / 2);
            penanda(g, w / 2 - x, h / 2 - y, new Color(29, 123, 178));
            penanda(g, w / 2 + x, h / 2 + y, new Color(8, 126, 93));
            g.setColor(new Color(29, 123, 178));
            g.fillOval(12, h - 19, 8, 8);
            g.setColor(new Color(8, 126, 93));
            g.fillOval(64, h - 19, 8, 8);
            g.setColor(new Color(49, 79, 79));
            g.drawString("Asal", 24, h - 11);
            g.drawString("Tujuan", 76, h - 11);
        } finally {
            g.dispose();
        }
    }

    private void penanda(Graphics2D g, int x, int y, Color warna) {
        g.setColor(Color.WHITE);
        g.fillOval(x - 8, y - 8, 16, 16);
        g.setColor(warna);
        g.fillOval(x - 6, y - 6, 12, 12);
    }
}
