package bridging;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.GridBagLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.function.IntConsumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JToggleButton;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicToggleButtonUI;

/** Susunan form IGD dan rawat inap. Tahap yang terlihat tidak dipakai sebagai pengganti status transaksi FHIR. */
final class SatuSehatRujukanIgdLayout extends JPanel {
    static final int PASIEN = 0, KLINIS = 1, RUJUKAN = 2, REVIEW = 3;
    static final Color BIRU = new Color(23, 91, 153);
    private static final Color BIRU_MUDA = new Color(231, 241, 250), PAPER = new Color(243, 246, 249);
    private static final Color MUTED = new Color(78, 97, 115), BORDER = new Color(226, 233, 240);
    private static final Font KECIL = new Font(SatuSehatRujukanIGDRanapPanel.UI_FONT, Font.PLAIN, 13);
    private static final Font TEBAL = new Font(SatuSehatRujukanIGDRanapPanel.UI_FONT, Font.BOLD, 15);
    private final String[] judul = {"Pasien", "Klinis", "Rujukan", "Review"};
    private final String[] ikon = {"user", "stetho", "truck", "clipboard"};
    private final JButton[] tombol = new JButton[judul.length];
    private final JPanel[] penghubung = new JPanel[judul.length - 1];
    private final JPanel[] bagian = new JPanel[judul.length];
    private final JPanel atas = kolom();
    private final Kanvas kanvas = new Kanvas();
    private final JScrollPane scroll = new JScrollPane(kanvas);
    private final JPanel mode = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 3));
    private final JToggleButton tabs = new JToggleButton("Tabs", true), gulir = new JToggleButton("Scroll");
    private final IntConsumer ketikaDipilih, ketikaTergulir;
    private int tahap;
    private boolean modeGulir, memindah, aktif;
    private int generasiPindah;

    SatuSehatRujukanIgdLayout(IntConsumer ketikaDipilih, IntConsumer ketikaTergulir) {
        super(new BorderLayout(0, 12));
        this.ketikaDipilih = ketikaDipilih;
        this.ketikaTergulir = ketikaTergulir;
        setOpaque(false);
        JPanel langkah = new JPanel(new GridLayout(1, tombol.length * 2 - 1, 4, 0));
        langkah.setOpaque(false);
        langkah.setPreferredSize(new Dimension(775, 86));
        for (int i = 0; i < tombol.length; i++) {
            final int indeks = i;
            JButton t = new JButton(i == KLINIS ? "Data Klinis" : judul[i]);
            t.setName("tahap_igd_" + judul[i].toLowerCase(java.util.Locale.ROOT));
            t.setFont(TEBAL);
            t.setVerticalTextPosition(SwingConstants.BOTTOM);
            t.setHorizontalTextPosition(SwingConstants.CENTER);
            t.setHorizontalAlignment(SwingConstants.CENTER);
            t.setIconTextGap(6);
            t.setOpaque(false);
            t.setContentAreaFilled(false);
            t.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
            t.setUI(new BasicButtonUI(){
                @Override public void paint(Graphics g,JComponent c){
                    Graphics2D p=(Graphics2D)g.create();
                    p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                    if (c.hasFocus() || t.getModel().isRollover()) {
                        p.setColor(c.hasFocus() ? BIRU : BORDER);
                        p.drawRoundRect(1,1,c.getWidth()-3,c.getHeight()-3,13,13);
                    }
                    p.dispose();super.paint(g,c);
                }
            });
            t.addActionListener(e -> this.ketikaDipilih.accept(indeks));
            tombol[i] = t;
            langkah.add(t);
            if (i < penghubung.length) {
                JPanel garis = new JPanel() {
                    @Override protected void paintComponent(Graphics g) {
                        g.setColor(getForeground());
                        g.fillRoundRect(4, getHeight() / 2 - 10, Math.max(0, getWidth() - 8), 2, 2, 2);
                    }
                };
                garis.setOpaque(false);
                penghubung[i] = garis;
                langkah.add(garis);
            }
            JPanel panel = kolom();
            panel.setName("bagian_igd_" + judul[i].toLowerCase(java.util.Locale.ROOT));
            bagian[i] = panel;
            kanvas.add(panel);
        }
        JPanel jalur = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D p = (Graphics2D) g.create();
                p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                p.setColor(Color.WHITE);
                p.fillRoundRect(0, 0, getWidth()-1, getHeight()-1, 28, 28);
                p.setColor(BORDER);
                p.drawRoundRect(0, 0, getWidth()-1, getHeight()-1, 28, 28);
                p.dispose();
            }
        };
        jalur.setOpaque(false);
        jalur.setBorder(BorderFactory.createEmptyBorder(5, 0, 5, 0));
        jalur.add(langkah);
        jalur.setName("kartu_tahap_rujukan");
        jalur.setAlignmentX(Component.LEFT_ALIGNMENT);
        jalur.setMaximumSize(new Dimension(Integer.MAX_VALUE, jalur.getPreferredSize().height));
        atas.add(jalur);
        atas.add(Box.createVerticalStrut(16));
        kanvas.add(atas, 0);
        mode.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        group.add(tabs);
        group.add(gulir);
        for (JToggleButton toggle : new JToggleButton[]{tabs, gulir}) {
            toggle.setFont(KECIL);
            toggle.setOpaque(false);
            toggle.setContentAreaFilled(false);
            toggle.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
            toggle.setPreferredSize(new Dimension(toggle == tabs ? 71 : 80, 34));
            toggle.setUI(new BasicToggleButtonUI() {
                @Override public void paint(Graphics g, JComponent c) {
                    Graphics2D p = (Graphics2D) g.create();
                    p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    p.setColor(toggle.isSelected() && toggle.isEnabled() ? BIRU : Color.WHITE);
                    p.fillRoundRect(0, 0, c.getWidth()-1, c.getHeight()-1, 12, 12);
                    p.setColor(c.hasFocus() ? BIRU : BORDER);
                    p.drawRoundRect(0, 0, c.getWidth()-1, c.getHeight()-1, 12, 12);
                    p.dispose();
                    super.paint(g, c);
                }
            });
            toggle.addChangeListener(e -> warnaiMode(toggle));
            toggle.setName(toggle == tabs ? "mode_igd_tabs" : "mode_igd_scroll");
            toggle.addActionListener(e -> {
                modeGulir = gulir.isSelected();
                buka(tahap);
            });
            mode.add(toggle);
        }
        scroll.setBorder(BorderFactory.createEmptyBorder());
        SatuSehatRujukanIGDRanapPanel.gayaGulir(scroll);
        scroll.getViewport().setBackground(PAPER);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getViewport().addChangeListener(e -> bacaPosisi());
        add(scroll, BorderLayout.CENTER);
        buka(PASIEN);
    }

    static JPanel kolom() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.setOpaque(false);
        return panel;
    }

    JPanel kontrolMode() { return mode; }
    JPanel bagian(int indeks) { return bagian[indeks]; }
    int tahap() { return tahap; }
    boolean modeGulir() { return modeGulir; }
    void pasangRiwayat(JComponent riwayat) {
        riwayat.setAlignmentX(Component.LEFT_ALIGNMENT);
        atas.add(riwayat);
        atas.add(Box.createVerticalStrut(16));
    }

    void isi(int indeks, Component... komponen) {
        JPanel section = bagian[indeks];
        section.removeAll();
        section.add(judul(ikon[indeks], indeks == KLINIS ? "Data Klinis" : judul[indeks]));
        section.add(Box.createVerticalStrut(9));
        section.getComponent(0).setVisible(modeGulir);
        section.getComponent(1).setVisible(modeGulir);
        for (Component item : komponen) {
            if (item instanceof JComponent) ((JComponent) item).setAlignmentX(Component.LEFT_ALIGNMENT);
            section.add(item);
            section.add(Box.createVerticalStrut(16));
        }
        section.revalidate();
    }

    void tampilkanStatus(boolean[] selesai, boolean bolehNavigasi) {
        aktif = bolehNavigasi;
        for (int i = 0; i < tombol.length; i++) {
            boolean terpilih = i == tahap;
            tombol[i].setEnabled(bolehNavigasi);
            tombol[i].setForeground(terpilih || selesai[i] ? BIRU : MUTED);
            tombol[i].setBackground(terpilih ? BIRU_MUDA : Color.WHITE);
            tombol[i].setIcon(lencana(selesai[i] && !terpilih ? "check" : ikon[i],
                    terpilih?BIRU:selesai[i]?BIRU_MUDA:PAPER,terpilih?Color.WHITE:selesai[i]?BIRU:MUTED, 42));
            tombol[i].getAccessibleContext().setAccessibleDescription(terpilih ? "Tahap aktif" : selesai[i] ? "Tahap selesai" : "Tahap rujukan");
            if (i < penghubung.length) {
                penghubung[i].setForeground(selesai[i] ? new Color(125, 166, 207) : BORDER);
                penghubung[i].repaint();
            }
        }
        tabs.setEnabled(bolehNavigasi);
        gulir.setEnabled(bolehNavigasi);
        warnaiMode(tabs);
        warnaiMode(gulir);
    }

    private void warnaiMode(JToggleButton toggle) {
        Color warna = toggle.isSelected() && toggle.isEnabled() ? Color.WHITE : BIRU;
        if (warna.equals(toggle.getForeground()) && toggle.getIcon() != null) return;
        toggle.setForeground(warna);
        toggle.setIcon(ikon(toggle == tabs ? "tabs" : "scroll", warna, 16));
    }

    void buka(int indeks) {
        tahap = indeks;
        memindah = true;
        int generasi = ++generasiPindah;
        for (int i = 0; i < bagian.length; i++) {
            bagian[i].setVisible(modeGulir || indeks == i);
            if (bagian[i].getComponentCount() > 1) {
                bagian[i].getComponent(0).setVisible(modeGulir);
                bagian[i].getComponent(1).setVisible(modeGulir);
            }
        }
        kanvas.revalidate();
        kanvas.repaint();
        SwingUtilities.invokeLater(() -> {
            if (generasi != generasiPindah) return;
            if (modeGulir && indeks != PASIEN) {
                Rectangle posisi = bagian[indeks].getBounds();
                int maksimum = Math.max(0, kanvas.getHeight() - scroll.getViewport().getHeight());
                scroll.getViewport().setViewPosition(new Point(0, Math.min(posisi.y, maksimum)));
            } else {
                scroll.getViewport().setViewPosition(new Point());
            }
            memindah = false;
        });
    }

    private void bacaPosisi() {
        if (!modeGulir || memindah || !aktif || !isShowing()) return;
        int y = scroll.getViewport().getViewPosition().y + 24;
        int terlihat = 0;
        for (int i = 1; i < bagian.length; i++) if (bagian[i].getY() <= y) terlihat = i;
        if (terlihat == tahap) return;
        tahap = terlihat;
        ketikaTergulir.accept(terlihat);
    }

    static JLabel judul(String namaIkon, String teks) {
        JLabel judul = new JLabel(teks, lencana(namaIkon,BIRU_MUDA,BIRU), SwingConstants.LEFT);
        judul.setIconTextGap(11);
        judul.setFont(TEBAL.deriveFont(17f));
        judul.setForeground(new Color(26,43,59));
        judul.setAlignmentX(Component.LEFT_ALIGNMENT);
        return judul;
    }

    private static Icon ikon(String nama, Color warna, int ukuran) {
        return new SatuSehatRujukanIGDRanapPanel.LineIcon(nama, warna, ukuran);
    }

    static Icon lencana(String nama,Color permukaan,Color tinta){
        return lencana(nama, permukaan, tinta, 36);
    }

    private static Icon lencana(String nama, Color permukaan, Color tinta, int ukuran) {
        Icon garis = ikon(nama, tinta, ukuran > 36 ? 22 : 20);
        int tengah = (ukuran - garis.getIconWidth()) / 2;
        return new Icon(){
            @Override public int getIconWidth(){return ukuran;}
            @Override public int getIconHeight(){return ukuran;}
            @Override public void paintIcon(Component c,Graphics g,int x,int y){
                Graphics2D p=(Graphics2D)g.create();
                p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                p.setColor(permukaan);
                p.fill(new java.awt.geom.RoundRectangle2D.Double(x,y,ukuran,ukuran,16,16));
                garis.paintIcon(c,p,x+tengah,y+tengah);p.dispose();
            }
        };
    }

    private static final class Kanvas extends JPanel implements Scrollable {
        Kanvas() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createEmptyBorder(3, 2, 4, 6));
            setBackground(PAPER);
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return new Dimension(1050, 620); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 20; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return Math.max(20, visible.height - 35); }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
