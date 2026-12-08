package permintaan;

import java.awt.BorderLayout;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

final class DialogValidasiPermintaanRadiologi extends JDialog {
    static final class Rincian {
        final String label;
        final String nilai;

        Rincian(String label, String nilai) {
            this.label = label;
            this.nilai = nilai;
        }
    }

    static final class Kartu {
        final String status;
        final List<Rincian> rincian;
        final String tautan;
        final Consumer<Window> buka;

        Kartu(String status, List<Rincian> rincian, String tautan, Consumer<Window> buka) {
            this.status = status;
            this.rincian = rincian;
            this.tautan = tautan;
            this.buka = buka;
        }
    }

    private static final Color PUTIH = Color.WHITE;
    private static final Color TEKS = new Color(0x182D42);
    private static final Color REDUP = new Color(0x465B70);
    private static final Color GARIS = new Color(0xD7E3ED);
    private static final Color LATAR_KARTU = new Color(0xF3F7FB);
    private static final Color BIRU = new Color(0x115784);
    private static final Color FOKUS = new Color(0x397FCC);
    private static final Color AMBER = new Color(0x784707);
    private static final Color LATAR_AMBER = new Color(0xFFF0D4);
    private static final Color GARIS_AMBER = new Color(0xEED5A4);
    private static final Font FONT = new Font("Segoe UI", Font.PLAIN, 14);
    private final int lebar;
    private boolean dilanjutkan;

    private DialogValidasiPermintaanRadiologi(Window pemilik, String status, String judul, String keterangan,
            List<Kartu> kartu, String yangLolos, String catatan, String lanjut, Kartu riwayatUtama) {
        super(pemilik, "Permintaan Radiologi", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        var layar = getGraphicsConfiguration();
        var batas = layar.getBounds();
        boolean membulat = layar.isTranslucencyCapable()
                && layar.getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        boolean bentukBulat = !membulat && layar.getDevice().isWindowTranslucencySupported(
                GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT);
        lebar = Math.min(516, batas.width - 48);
        setUndecorated(true);
        if (membulat) {
            setBackground(new Color(0, 0, 0, 0));
        }

        JPanel bingkai = panelBulat(PUTIH, GARIS, membulat || bentukBulat ? 22 : 0);
        bingkai.setLayout(new BorderLayout());
        bingkai.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        setContentPane(bingkai);

        JPanel kepala = new JPanel(new BorderLayout(11, 0));
        kepala.setOpaque(false);
        JLabel ikon = new JLabel(ikonStatus(status));
        ikon.setHorizontalAlignment(JLabel.CENTER);
        JPanel ikonPanel = panelBulat(LATAR_AMBER, GARIS_AMBER, 12);
        ikonPanel.setLayout(new BorderLayout());
        ikonPanel.setPreferredSize(new Dimension(44, 44));
        ikonPanel.add(ikon);
        JPanel posisiIkon = new JPanel(new BorderLayout());
        posisiIkon.setOpaque(false);
        posisiIkon.add(ikonPanel, BorderLayout.NORTH);
        kepala.add(posisiIkon, BorderLayout.WEST);

        JPanel ringkasan = vertikal();
        JLabel labelStatus = label(status, 12, true, AMBER);
        labelStatus.setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));
        JPanel pil = panelBulat(LATAR_AMBER, GARIS_AMBER, 18);
        pil.setLayout(new BorderLayout());
        pil.add(labelStatus);
        pil.setAlignmentX(Component.LEFT_ALIGNMENT);
        pil.setMaximumSize(pil.getPreferredSize());
        ringkasan.add(pil);
        ringkasan.add(Box.createVerticalStrut(5));
        ringkasan.add(teks(judul, 20, true, TEKS, lebar - 127));
        ringkasan.add(Box.createVerticalStrut(5));
        ringkasan.add(teks(keterangan, 13, false, REDUP, lebar - 127));
        kepala.add(ringkasan, BorderLayout.CENTER);
        JButton silang = tombol("×", false, () -> dispose());
        silang.setFont(FONT.deriveFont(Font.PLAIN, 20f));
        silang.setBorder(BorderFactory.createEmptyBorder());
        silang.getAccessibleContext().setAccessibleName("Tutup dialog");
        silang.setPreferredSize(new Dimension(33, 32));
        JPanel posisiSilang = new JPanel(new BorderLayout());
        posisiSilang.setOpaque(false);
        posisiSilang.add(silang, BorderLayout.NORTH);
        kepala.add(posisiSilang, BorderLayout.EAST);
        kepala.setBorder(BorderFactory.createEmptyBorder(0, 0, 14, 0));
        bingkai.add(kepala, BorderLayout.NORTH);

        JPanel isi = vertikal();
        boolean judulKartu = kartu.size() > 1;
        for (Kartu item : kartu) {
            isi.add(kartu(item, judulKartu, item != riwayatUtama));
            isi.add(Box.createVerticalStrut(8));
        }
        if (!yangLolos.isBlank()) {
            JComponent lolos = teks(yangLolos, 13, true, new Color(0x215B43), lebar - 67);
            JPanel kotakLolos = panelBulat(new Color(0xEEF7F1), new Color(0xCCE2D5), 10);
            kotakLolos.setLayout(new BorderLayout());
            kotakLolos.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            kotakLolos.add(lolos);
            tambahPenuh(isi, kotakLolos);
            isi.add(Box.createVerticalStrut(8));
        }
        if (!catatan.isBlank()) {
            isi.add(teks(catatan, 13, false, REDUP, lebar - 62));
            isi.add(Box.createVerticalStrut(8));
        }
        JScrollPane gulir = new JScrollPane(isi, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        gulir.setBorder(BorderFactory.createEmptyBorder());
        gulir.setOpaque(false);
        gulir.getViewport().setOpaque(false);
        gulir.setWheelScrollingEnabled(true);
        gulir.getVerticalScrollBar().setUnitIncrement(18);
        int tinggiKonten = isi.getPreferredSize().height;
        int tinggiIsi = Math.min(tinggiKonten + 3,
                Math.max(90, Math.min(352, batas.height - kepala.getPreferredSize().height - 174)));
        gulir.setPreferredSize(new Dimension(lebar - 36, tinggiIsi));
        bingkai.add(gulir, BorderLayout.CENTER);

        JPanel kaki = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        kaki.setBackground(PUTIH);
        kaki.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, GARIS),
                BorderFactory.createEmptyBorder(12, 0, 0, 0)));
        JButton tutup = tombol(lanjut.isEmpty() ? "Tutup" : "Batal",
                lanjut.isEmpty() && riwayatUtama == null, () -> dispose());
        kaki.add(tutup);
        if (!lanjut.isEmpty()) {
            kaki.add(tombol(lanjut, true, () -> {
                dilanjutkan = true;
                dispose();
            }));
        } else if (riwayatUtama != null) {
            kaki.add(tombol(riwayatUtama.tautan, true, () -> riwayatUtama.buka.accept(this)));
        }
        bingkai.add(kaki, BorderLayout.SOUTH);

        getRootPane().registerKeyboardAction(event -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(tutup);
        addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent e) {
                tutup.requestFocusInWindow();
            }
        });
        getAccessibleContext().setAccessibleName(judul);
        pack();
        if (bentukBulat) {
            setShape(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 22, 22));
        }
        setLocationRelativeTo(pemilik);
    }

    static boolean tampil(Component induk, String status, String judul, String keterangan, List<Kartu> kartu,
            String yangLolos, String catatan, String lanjut, Kartu riwayatUtama) {
        Window pemilik = induk instanceof Window ? (Window) induk
                : (induk == null ? null : SwingUtilities.getWindowAncestor(induk));
        DialogValidasiPermintaanRadiologi dialog = new DialogValidasiPermintaanRadiologi(
                pemilik, status, judul, keterangan, kartu, yangLolos, catatan, lanjut, riwayatUtama);
        dialog.setVisible(true);
        return dialog.dilanjutkan;
    }

    private JPanel kartu(Kartu item, boolean tampilStatus, boolean tampilTautan) {
        JPanel card = panelBulat(LATAR_KARTU, GARIS, 11);
        card.setLayout(new BorderLayout());
        card.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JPanel baris = vertikal();
        if (tampilStatus) {
            JLabel subjudul = label(item.status, 12, true, AMBER);
            subjudul.setBorder(BorderFactory.createEmptyBorder(3, 0, 5, 0));
            subjudul.setAlignmentX(Component.LEFT_ALIGNMENT);
            baris.add(subjudul);
        }
        for (int i = 0; i < item.rincian.size(); i++) {
            Rincian data = item.rincian.get(i);
            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.setOpaque(false);
            row.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(i == 0 ? 0 : 1, 0, 0, 0, GARIS),
                    BorderFactory.createEmptyBorder(7, 0, 7, 0)));
            JLabel field = label(data.label, 12, false, REDUP);
            field.setVerticalAlignment(JLabel.TOP);
            field.setPreferredSize(new Dimension(108, 17));
            row.add(field, BorderLayout.WEST);
            row.add(teks(data.nilai, 14, true, TEKS, lebar - 204), BorderLayout.CENTER);
            tambahPenuh(baris, row);
        }
        if (tampilTautan && item.buka != null) {
            JButton buka = tombol(item.tautan, false, () -> item.buka.accept(this));
            buka.setAlignmentX(Component.LEFT_ALIGNMENT);
            baris.add(buka);
        }
        card.add(baris);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        return card;
    }

    private static JPanel vertikal() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    private static void tambahPenuh(JPanel wadah, JComponent komponen) {
        komponen.setMaximumSize(new Dimension(Integer.MAX_VALUE, komponen.getPreferredSize().height));
        komponen.setAlignmentX(Component.LEFT_ALIGNMENT);
        wadah.add(komponen);
    }

    private static JLabel label(String nilai, int ukuran, boolean tebal, Color warna) {
        JLabel label = new JLabel(nilai);
        label.setFont(FONT.deriveFont(tebal ? Font.BOLD : Font.PLAIN, (float) ukuran));
        label.setForeground(warna);
        return label;
    }

    private static Icon ikonStatus(String status) {
        return new Icon() {
            @Override public int getIconWidth() { return 24; }
            @Override public int getIconHeight() { return 24; }

            @Override public void paintIcon(Component komponen, Graphics grafik, int x, int y) {
                Graphics2D g = antialias(grafik);
                g.translate(x, y);
                g.setColor(AMBER);
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if (status.startsWith("Diblokir")) {
                    g.draw(new Arc2D.Double(6, 2, 12, 13, 0, 180, Arc2D.OPEN));
                    g.drawLine(6, 9, 6, 11);
                    g.drawLine(18, 9, 18, 11);
                    g.drawRoundRect(3, 11, 18, 11, 5, 5);
                } else {
                    g.drawOval(2, 2, 20, 20);
                    if (status.startsWith("Menunggu")) {
                        g.drawLine(12, 6, 12, 12);
                        g.drawLine(12, 12, 16, 14);
                    } else {
                        g.drawLine(12, 6, 12, 13);
                        g.fillOval(11, 16, 2, 2);
                    }
                }
                g.dispose();
            }
        };
    }

    private static JComponent teks(String nilai, int ukuran, boolean tebal, Color warna, int lebar) {
        JTextArea label = new JTextArea(nilai);
        label.setEditable(false);
        label.setFocusable(false);
        label.setOpaque(false);
        label.setLineWrap(true);
        label.setWrapStyleWord(true);
        label.setFont(FONT.deriveFont(tebal ? Font.BOLD : Font.PLAIN, (float) ukuran));
        label.setForeground(warna);
        label.setBorder(BorderFactory.createEmptyBorder());
        label.setSize(Math.max(80, lebar), Short.MAX_VALUE);
        Dimension ukuranTeks = new Dimension(Math.max(80, lebar), label.getPreferredSize().height);
        label.setPreferredSize(ukuranTeks);
        label.setMaximumSize(new Dimension(Integer.MAX_VALUE, ukuranTeks.height));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private static JButton tombol(String teks, boolean utama, Runnable aksi) {
        JButton tombol = new JButton(teks) {
            @Override protected void paintComponent(Graphics grafik) {
                Graphics2D g = antialias(grafik);
                Color isi = utama ? (getModel().isRollover() ? new Color(0x0A456B) : BIRU)
                        : (getModel().isRollover() ? LATAR_KARTU : PUTIH);
                g.setColor(isi);
                g.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 10, 10);
                g.setColor(isFocusOwner() ? FOKUS : (utama ? BIRU : GARIS));
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 10, 10);
                g.dispose();
                super.paintComponent(grafik);
            }
        };
        tombol.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        tombol.setFont(FONT.deriveFont(Font.BOLD, 13f));
        tombol.setForeground(utama ? PUTIH : TEKS);
        tombol.setRolloverEnabled(true);
        tombol.setContentAreaFilled(false);
        tombol.setBorderPainted(false);
        tombol.setFocusPainted(false);
        tombol.setOpaque(false);
        tombol.setBorder(BorderFactory.createEmptyBorder(9, 13, 9, 13));
        tombol.addActionListener(event -> aksi.run());
        return tombol;
    }

    private static JPanel panelBulat(Color warna, Color tepi, int radius) {
        JPanel panel = new JPanel() {
            @Override protected void paintComponent(Graphics grafik) {
                Graphics2D g = antialias(grafik);
                g.setColor(warna);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
                g.setColor(tepi);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
                g.dispose();
            }
        };
        panel.setOpaque(false);
        return panel;
    }

    private static Graphics2D antialias(Graphics grafik) {
        Graphics2D salinan = (Graphics2D) grafik.create();
        salinan.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return salinan;
    }
}
