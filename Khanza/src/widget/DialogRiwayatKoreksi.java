package widget;

import fungsi.KoreksiRme.Riwayat;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.LineBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

/** Tampilan bersama untuk alasan dan riwayat koreksi. */
public final class DialogRiwayatKoreksi {
    private static final Color PUTIH = Color.WHITE;
    private static final Color KANVAS = new Color(240, 244, 248);
    private static final Color GARIS = new Color(211, 225, 239);
    private static final Color TEKS = new Color(24, 48, 73);
    private static final Color REDUP = new Color(69, 94, 119);
    private static final Color BIRU = new Color(50, 125, 201);
    private static final Color ABU_MUDA = new Color(245, 248, 251);
    private static final Color MERAH = new Color(149, 60, 60);
    private static final Color MERAH_MUDA = new Color(251, 238, 238);
    private static final Color HIJAU = new Color(21, 93, 72);
    private static final Color HIJAU_MUDA = new Color(229, 245, 237);
    private static final Icon TERTUTUP = new Segitiga(false);
    private static final Icon TERBUKA = new Segitiga(true);

    private static final Font NORMAL = new Font("Segoe UI", Font.PLAIN, 13);
    private static final Font SEMIBOLD = semibold();

    private static Font semibold() {
        Font segoe = new Font("Segoe UI Semibold", Font.PLAIN, 15);
        return segoe.getFamily().equals("Dialog") ? new Font("SansSerif", Font.BOLD, 15) : segoe;
    }
    private static final DateTimeFormatter WAKTU = DateTimeFormatter
            .ofPattern("dd MMM yyyy · HH.mm.ss 'WITA'", Locale.forLanguageTag("id-ID"))
            .withZone(ZoneId.of("Asia/Makassar"));

    private DialogRiwayatKoreksi() {}

    static void buka(Component induk, List<Riwayat> riwayat) {
        JDialog dialog = dialog(induk, "Riwayat koreksi", 518);
        dialog.setContentPane(panelRiwayat(riwayat, dialog::dispose));
        dialog.setVisible(true);
    }

    public static String mintaAlasan(Component induk, String jenisCatatan) {
        JDialog dialog = dialog(induk, "Alasan koreksi", 335);
        String[] hasil = new String[1];
        JPanel panel = panelAlasan(jenisCatatan, teks -> {
            hasil[0] = teks;
            dialog.dispose();
        }, dialog::dispose);
        dialog.setContentPane(panel);
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent event) {
                panel.getFocusTraversalPolicy().getDefaultComponent(panel).requestFocusInWindow();
            }
        });
        dialog.setVisible(true);
        return hasil[0];
    }

    private static JDialog dialog(Component induk, String judul, int tinggi) {
        Window pemilik = induk instanceof Window ? (Window) induk : SwingUtilities.getWindowAncestor(induk);
        JDialog dialog = new JDialog(pemilik, judul, Dialog.ModalityType.DOCUMENT_MODAL);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        Rectangle layar = dialog.getGraphicsConfiguration().getBounds();
        dialog.setSize(Math.min(556, layar.width - 16), Math.min(tinggi, layar.height - 72));
        dialog.setLocationRelativeTo(induk);
        return dialog;
    }

    static JPanel panelRiwayat(List<Riwayat> riwayat, Runnable tutup) {
        DaftarKartu daftar = new DaftarKartu();
        daftar.setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));
        if (riwayat.isEmpty()) {
            daftar.add(label("Belum ada riwayat koreksi pada entri ini.", NORMAL, REDUP));
        }
        for (int i = 0; i < riwayat.size(); i++) {
            if (i > 0) daftar.add(Box.createVerticalStrut(10));
            daftar.add(kartu(riwayat.get(i), i == 0));
        }
        JScrollPane gulir = gulir(daftar);
        gulir.getViewport().setBackground(PUTIH);

        JPanel kaki = new JPanel(new BorderLayout());
        kaki.setOpaque(false);
        kaki.add(label("Riwayat tersimpan di RME", NORMAL.deriveFont(12f), REDUP), BorderLayout.WEST);
        return panelDialog("Riwayat koreksi", riwayat.size() + " perubahan", gulir, kaki, tutup);
    }

    static JPanel panelAlasan(String jenisCatatan, Consumer<String> simpan, Runnable batal) {
        JPanel isi = new JPanel(new BorderLayout(0, 8));
        isi.setOpaque(false);
        isi.setBorder(BorderFactory.createEmptyBorder(18, 22, 14, 22));

        JTextArea alasan = new JTextArea(0, 36);
        alasan.setFont(NORMAL);
        alasan.setForeground(TEKS);
        alasan.setCaretColor(TEKS);
        alasan.setBackground(ABU_MUDA);
        alasan.setLineWrap(true);
        alasan.setWrapStyleWord(true);
        alasan.setMargin(new Insets(7, 7, 7, 7));

        JLabel namaInput = label("Alasan koreksi " + jenisCatatan, SEMIBOLD.deriveFont(13f), TEKS);
        namaInput.setLabelFor(alasan);
        isi.add(namaInput, BorderLayout.NORTH);
        JScrollPane kolomInput = gulir(alasan);
        kolomInput.setBackground(ABU_MUDA);
        kolomInput.getViewport().setBackground(ABU_MUDA);
        kolomInput.setBorder(new LineBorder(GARIS, 1, true));
        alasan.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) {
                kolomInput.setBorder(new LineBorder(BIRU, 1, true));
            }
            @Override public void focusLost(FocusEvent event) {
                kolomInput.setBorder(new LineBorder(GARIS, 1, true));
            }
        });
        isi.add(kolomInput, BorderLayout.CENTER);

        JPanel keterangan = new JPanel(new BorderLayout(8, 0));
        keterangan.setOpaque(false);
        JLabel pesan = label("Alasan akan tampil di riwayat koreksi.", NORMAL.deriveFont(12f), REDUP);
        JLabel jumlah = label("0 / 500", NORMAL.deriveFont(12f), REDUP);
        jumlah.setHorizontalAlignment(SwingConstants.RIGHT);
        keterangan.add(pesan, BorderLayout.CENTER);
        keterangan.add(jumlah, BorderLayout.EAST);
        isi.add(keterangan, BorderLayout.SOUTH);

        alasan.getDocument().addDocumentListener(new DocumentListener() {
            private void perbarui() {
                int panjang = alasan.getText().strip().length();
                jumlah.setText(panjang + " / 500");
                jumlah.setForeground(panjang > 500 ? MERAH : REDUP);
                pesan.setText(panjang > 500 ? "Alasan maksimal 500 karakter." :
                        "Alasan akan tampil di riwayat koreksi.");
                pesan.setForeground(panjang > 500 ? MERAH : REDUP);
            }

            @Override public void insertUpdate(DocumentEvent event) { perbarui(); }
            @Override public void removeUpdate(DocumentEvent event) { perbarui(); }
            @Override public void changedUpdate(DocumentEvent event) { perbarui(); }
        });

        JPanel aksi = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        aksi.setOpaque(false);
        JButton tombolBatal = tombolAksi("Batal", false);
        JButton tombolSimpan = tombolAksi("Simpan koreksi", true);
        tombolBatal.addActionListener(event -> batal.run());
        tombolSimpan.addActionListener(event -> {
            String teks = alasan.getText().strip();
            if (teks.isEmpty() || teks.length() > 500) {
                pesan.setText(teks.isEmpty() ? "Isi alasan koreksi sebelum menyimpan." : "Alasan maksimal 500 karakter.");
                pesan.setForeground(MERAH);
                alasan.requestFocusInWindow();
                return;
            }
            simpan.accept(teks);
        });
        aksi.add(tombolBatal);
        aksi.add(tombolSimpan);

        JPanel panel = panelDialog("Alasan koreksi", null, isi, aksi, batal);
        panel.setFocusTraversalPolicyProvider(true);
        panel.setFocusTraversalPolicy(new javax.swing.LayoutFocusTraversalPolicy() {
            @Override public Component getDefaultComponent(Container container) {
                return alasan;
            }
        });
        return panel;
    }

    private static JPanel panelDialog(String judul, String ringkasan, JComponent isi, JComponent isiKaki,
            Runnable tutup) {
        JPanel luar = new JPanel(new BorderLayout());
        luar.setBackground(KANVAS);
        luar.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        JPanel permukaan = new PanelBulat(PUTIH, GARIS, 12);
        permukaan.setLayout(new BorderLayout());
        permukaan.setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
        luar.add(permukaan);

        JPanel kepala = new JPanel(new BorderLayout(8, 0));
        kepala.setOpaque(false);
        kepala.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, GARIS),
                BorderFactory.createEmptyBorder(15, 22, 15, 12)));
        kepala.add(label(judul, SEMIBOLD.deriveFont(17f), TEKS), BorderLayout.WEST);
        JPanel kanan = new JPanel(new FlowLayout(FlowLayout.RIGHT, 7, 0));
        kanan.setOpaque(false);
        if (ringkasan != null) kanan.add(label(ringkasan, NORMAL.deriveFont(12f), REDUP));
        JButton keluar = tombol("×", NORMAL.deriveFont(20f), 23);
        keluar.setToolTipText("Tutup dialog (Esc)");
        keluar.getAccessibleContext().setAccessibleName("Tutup " + judul.toLowerCase(Locale.ROOT));
        keluar.addActionListener(event -> tutup.run());
        kanan.add(keluar);
        kepala.add(kanan, BorderLayout.EAST);
        permukaan.add(kepala, BorderLayout.NORTH);
        permukaan.add(isi, BorderLayout.CENTER);

        JPanel kaki = new JPanel(new BorderLayout());
        kaki.setOpaque(false);
        kaki.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, GARIS),
                BorderFactory.createEmptyBorder(12, 22, 12, 22)));
        kaki.add(isiKaki);
        permukaan.add(kaki, BorderLayout.SOUTH);
        return luar;
    }

    private static JScrollPane gulir(Component isi) {
        JScrollPane gulir = new JScrollPane(isi,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        gulir.setBorder(BorderFactory.createEmptyBorder());
        var batang = gulir.getVerticalScrollBar();
        batang.setUnitIncrement(18);
        batang.setPreferredSize(new Dimension(9, 0));
        batang.setUI(new BatangGulir());
        return gulir;
    }

    private static JButton tombolAksi(String teks, boolean utama) {
        Color latar = utama ? new Color(23, 94, 174) : PUTIH;
        Color garis = utama ? latar : GARIS;
        JButton tombol = new JButton(teks) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D bentuk = (Graphics2D) g.create();
                bentuk.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                bentuk.setColor(latar);
                bentuk.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                bentuk.setColor(isFocusOwner() ? BIRU : garis);
                bentuk.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                bentuk.dispose();
                super.paintComponent(g);
            }
        };
        tombol.setFont(SEMIBOLD.deriveFont(13f));
        tombol.setForeground(utama ? PUTIH : TEKS);
        tombol.setContentAreaFilled(false);
        tombol.setFocusPainted(false);
        tombol.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        tombol.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return tombol;
    }

    private static JPanel kartu(Riwayat revisi, boolean buka) {
        JPanel kartu = new PanelBulat(PUTIH, GARIS, 8);
        kartu.setLayout(new BoxLayout(kartu, BoxLayout.Y_AXIS));
        kartu.setAlignmentX(Component.LEFT_ALIGNMENT);
        kartu.setBorder(BorderFactory.createEmptyBorder(8, 12, 10, 12));

        String bagian = revisi.label + (revisi.narasi ? " · narasi" : "");
        JButton kepala = tombolRincian(bagian, SEMIBOLD, 21);
        kepala.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel waktu = label(WAKTU.format(revisi.waktu.toInstant()), NORMAL.deriveFont(12f), REDUP);
        waktu.setBorder(BorderFactory.createEmptyBorder(0, 15, 0, 0));
        JPanel isi = lajur();
        isi.setBorder(BorderFactory.createEmptyBorder(9, 0, 0, 0));
        isi.setVisible(false);
        kartu.add(kepala);
        kartu.add(waktu);
        kartu.add(isi);

        Runnable ubahBuka = () -> {
            boolean tampil = !isi.isVisible();
            if (tampil && isi.getComponentCount() == 0) isiKartu(isi, revisi);
            isi.setVisible(tampil);
            kepala.setIcon(tampil ? TERBUKA : TERTUTUP);
            perbaruiTataLetak(kartu);
        };
        kepala.addActionListener(event -> ubahBuka.run());
        if (buka) ubahBuka.run();
        return kartu;
    }

    private static void isiKartu(JPanel isi, Riwayat revisi) {
        JPanel legenda = new JPanel(new BorderLayout());
        legenda.setOpaque(false);
        legenda.setAlignmentX(Component.LEFT_ALIGNMENT);
        Box warna = Box.createHorizontalBox();
        warna.add(labelPerubahan("Teks lama", true));
        warna.add(Box.createHorizontalStrut(10));
        warna.add(labelPerubahan("Teks baru", false));
        legenda.add(warna, BorderLayout.WEST);
        isi.add(legenda);
        isi.add(Box.createVerticalStrut(6));

        Paragraf perbandingan = new Paragraf(ABU_MUDA, 9);
        PerbandinganTeks.Jenis sebelumnya = PerbandinganTeks.Jenis.SAMA;
        String teksSebelumnya = "";
        for (PerbandinganTeks.Potongan p : PerbandinganTeks.bandingkan(revisi.lama, revisi.baru)) {
            if (sebelumnya == PerbandinganTeks.Jenis.DIHAPUS && p.jenis == PerbandinganTeks.Jenis.DITAMBAH
                    && !teksSebelumnya.isBlank() && !p.teks.isBlank()) {
                perbandingan.tulis(" ", atribut(PerbandinganTeks.Jenis.SAMA));
            }
            perbandingan.tulis(p.teks, atribut(p.jenis));
            sebelumnya = p.jenis;
            teksSebelumnya = p.teks;
        }
        isi.add(perbandingan);
        isi.add(Box.createVerticalStrut(6));

        String teksTombol = "Lihat teks lengkap sebelum dan sesudah";
        JButton lengkap = tombolRincian(teksTombol, SEMIBOLD.deriveFont(12f), 22);
        lengkap.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel versi = lajur();
        versi.setVisible(false);
        lengkap.addActionListener(event -> {
            boolean tampil = !versi.isVisible();
            if (tampil && versi.getComponentCount() == 0) {
                versi.add(versiLengkap("Sebelum", revisi.lama, ABU_MUDA));
                versi.add(Box.createVerticalStrut(7));
                versi.add(versiLengkap("Sesudah", revisi.baru, new Color(237, 248, 245)));
            }
            versi.setVisible(tampil);
            lengkap.setIcon(tampil ? TERBUKA : TERTUTUP);
            perbaruiTataLetak(isi);
        });
        isi.add(lengkap);
        isi.add(versi);
        isi.add(Box.createVerticalStrut(5));
        isi.add(metadata("Alasan", revisi.alasan));
        isi.add(Box.createVerticalStrut(2));
        isi.add(metadata("Petugas", revisi.akun));
    }

    private static JComponent versiLengkap(String judul, String teks, Color latar) {
        Paragraf bagian = new Paragraf(latar, 8);
        bagian.tulis(judul + "\n", atributLabel());
        bagian.tulis(teks == null || teks.isEmpty() ? "(kosong)" : teks, atribut(PerbandinganTeks.Jenis.SAMA));
        return bagian;
    }

    private static JComponent metadata(String nama, String teks) {
        Paragraf bagian = new Paragraf(PUTIH, 0);
        bagian.tulis(nama, atributLabel());
        SimpleAttributeSet gaya = atribut(PerbandinganTeks.Jenis.SAMA);
        StyleConstants.setForeground(gaya, REDUP);
        bagian.tulis(" · " + (teks == null ? "" : teks), gaya);
        return bagian;
    }

    private static JLabel label(String teks, Font font, Color warna) {
        JLabel label = new JLabel(teks);
        label.setFont(font);
        label.setForeground(warna);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private static JLabel labelPerubahan(String teks, boolean lama) {
        String isi = lama ? "<s>Teks lama</s>" : "<u>Teks baru</u>";
        JLabel label = label("<html>" + isi + "</html>", NORMAL.deriveFont(11f), lama ? MERAH : HIJAU);
        label.getAccessibleContext().setAccessibleName(teks);
        label.setOpaque(true);
        label.setBackground(lama ? MERAH_MUDA : HIJAU_MUDA);
        label.setBorder(BorderFactory.createEmptyBorder(1, 2, 1, 2));
        return label;
    }

    private static JButton tombolRincian(String teks, Font font, int tinggi) {
        JButton hasil = tombol(teks, font, tinggi);
        hasil.setIcon(TERTUTUP);
        hasil.setIconTextGap(7);
        return hasil;
    }

    private static JButton tombol(String teks, Font font, int tinggi) {
        JButton hasil = new JButton(teks) {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, tinggi);
            }

            @Override
            protected void paintBorder(Graphics g) {
                if (isFocusOwner()) {
                    g.setColor(BIRU);
                    g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
                }
            }
        };
        hasil.setFont(font);
        hasil.setForeground(TEKS);
        hasil.setHorizontalAlignment(SwingConstants.LEFT);
        hasil.setContentAreaFilled(false);
        hasil.setFocusPainted(false);
        hasil.setBorder(BorderFactory.createEmptyBorder(2, 1, 2, 1));
        hasil.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return hasil;
    }

    private static SimpleAttributeSet atribut(PerbandinganTeks.Jenis jenis) {
        SimpleAttributeSet gaya = new SimpleAttributeSet();
        StyleConstants.setFontFamily(gaya, NORMAL.getName());
        StyleConstants.setFontSize(gaya, NORMAL.getSize());
        StyleConstants.setForeground(gaya, TEKS);
        if (jenis == PerbandinganTeks.Jenis.DIHAPUS) {
            StyleConstants.setForeground(gaya, MERAH);
            StyleConstants.setBackground(gaya, MERAH_MUDA);
            StyleConstants.setStrikeThrough(gaya, true);
        } else if (jenis == PerbandinganTeks.Jenis.DITAMBAH) {
            StyleConstants.setForeground(gaya, HIJAU);
            StyleConstants.setBackground(gaya, HIJAU_MUDA);
            StyleConstants.setUnderline(gaya, true);
        }
        return gaya;
    }

    private static SimpleAttributeSet atributLabel() {
        SimpleAttributeSet gaya = atribut(PerbandinganTeks.Jenis.SAMA);
        StyleConstants.setFontFamily(gaya, SEMIBOLD.getName());
        StyleConstants.setBold(gaya, SEMIBOLD.isBold());
        return gaya;
    }

    private static JPanel lajur() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.setOpaque(false);
        return panel;
    }

    private static void perbaruiTataLetak(JPanel panel) {
        for (Container bagian = panel; bagian != null; bagian = bagian.getParent()) {
            bagian.invalidate();
            if (bagian instanceof JScrollPane) {
                bagian.revalidate();
                bagian.repaint();
                return;
            }
        }
        panel.revalidate();
        panel.repaint();
    }

    private static final class Segitiga implements Icon {
        private final boolean terbuka;

        Segitiga(boolean terbuka) {
            this.terbuka = terbuka;
        }

        @Override public int getIconWidth() { return 9; }
        @Override public int getIconHeight() { return 9; }

        @Override
        public void paintIcon(Component induk, Graphics g, int x, int y) {
            Graphics2D bentuk = (Graphics2D) g.create();
            bentuk.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            bentuk.setColor(TEKS);
            if (terbuka) {
                bentuk.fillPolygon(new int[]{x, x + 9, x + 4}, new int[]{y + 2, y + 2, y + 8}, 3);
            } else {
                bentuk.fillPolygon(new int[]{x + 1, x + 8, x + 1}, new int[]{y, y + 4, y + 9}, 3);
            }
            bentuk.dispose();
        }
    }

    private static final class BatangGulir extends BasicScrollBarUI {
        @Override protected JButton createDecreaseButton(int arah) { return kosong(); }
        @Override protected JButton createIncreaseButton(int arah) { return kosong(); }

        private JButton kosong() {
            JButton tombol = new JButton();
            tombol.setPreferredSize(new Dimension(0, 0));
            tombol.setFocusable(false);
            return tombol;
        }

        @Override
        protected void paintTrack(Graphics g, JComponent komponen, Rectangle batas) {
            g.setColor(PUTIH);
            g.fillRect(batas.x, batas.y, batas.width, batas.height);
        }

        @Override
        protected void paintThumb(Graphics g, JComponent komponen, Rectangle batas) {
            if (batas.isEmpty()) return;
            Graphics2D bentuk = (Graphics2D) g.create();
            bentuk.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            bentuk.setColor(new Color(194, 211, 226));
            bentuk.fillRoundRect(batas.x, batas.y + 1, batas.width - 2, batas.height - 2, 7, 7);
            bentuk.dispose();
        }
    }

    private static final class Paragraf extends JTextPane {
        private static final long serialVersionUID = 1L;

        Paragraf(Color latar, int jarak) {
            setEditable(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setBackground(latar);
            setFont(NORMAL);
            setBorder(BorderFactory.createEmptyBorder(jarak, jarak, jarak, jarak));
        }

        void tulis(String teks, SimpleAttributeSet atribut) {
            StyledDocument dokumen = getStyledDocument();
            try {
                dokumen.insertString(dokumen.getLength(), teks, atribut);
            } catch (BadLocationException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public Dimension getPreferredSize() {
            Insets jarak = getInsets();
            int lebar = 556;
            for (Container induk = getParent(); induk != null; induk = induk.getParent()) {
                if (induk instanceof DaftarKartu) {
                    if (induk.getWidth() > 0) lebar = induk.getWidth();
                    Insets tepi = induk.getInsets();
                    lebar -= tepi.left + tepi.right;
                    break;
                }
                Insets tepi = induk.getInsets();
                lebar -= tepi.left + tepi.right;
            }
            var view = getUI().getRootView(this);
            view.setSize(Math.max(1, lebar - jarak.left - jarak.right), Integer.MAX_VALUE);
            return new Dimension(1, (int) Math.ceil(view.getPreferredSpan(javax.swing.text.View.Y_AXIS))
                    + jarak.top + jarak.bottom);
        }

        @Override public Dimension getMinimumSize() { return getPreferredSize(); }
        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D bentuk = (Graphics2D) g.create();
            bentuk.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            bentuk.setColor(getBackground());
            bentuk.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            bentuk.dispose();
            super.paintComponent(g);
        }

        @Override public boolean isOpaque() { return false; }
    }

    private static final class PanelBulat extends JPanel {
        private static final long serialVersionUID = 1L;
        private final Color warna;
        private final Color garis;
        private final int radius;

        PanelBulat(Color warna, Color garis, int radius) {
            this.warna = warna;
            this.garis = garis;
            this.radius = radius;
            setOpaque(false);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D bentuk = (Graphics2D) g.create();
            bentuk.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            bentuk.setColor(warna);
            bentuk.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            bentuk.setColor(garis);
            bentuk.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            bentuk.dispose();
        }
    }

    private static final class DaftarKartu extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;

        DaftarKartu() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(PUTIH);
        }

        @Override
        public void setBounds(int x, int y, int width, int height) {
            boolean berubah = width != getWidth();
            super.setBounds(x, y, width, height);
            if (berubah) {
                invalidateDescendants(this);
                revalidate();
            }
        }

        private static void invalidateDescendants(Container parent) {
            parent.invalidate();
            for (Component child : parent.getComponents()) {
                if (child instanceof Container) invalidateDescendants((Container) child);
            }
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
        @Override public int getScrollableUnitIncrement(Rectangle terlihat, int arah, int gerak) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle terlihat, int arah, int gerak) {
            return Math.max(18, terlihat.height - 18);
        }
    }

    /** Menyelaraskan kata, spasi, dan tanda baca di dua versi catatan. */
    static final class PerbandinganTeks {
        enum Jenis { SAMA, DIHAPUS, DITAMBAH }

        static final class Potongan {
            final Jenis jenis;
            final String teks;
            final int mulai;

            Potongan(Jenis jenis, String teks, int mulai) {
                this.jenis = jenis;
                this.teks = teks;
                this.mulai = mulai;
            }
        }

        private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+|\\s+|.", Pattern.DOTALL);

        private PerbandinganTeks() {}

        static List<Potongan> bandingkan(String sebelum, String sesudah) {
            List<Potongan> lama = token(sebelum, Jenis.DIHAPUS);
            List<Potongan> baru = token(sesudah, Jenis.DITAMBAH);
            List<Potongan> hasil = new ArrayList<>();
            int depan = 0;
            int akhirLama = lama.size();
            int akhirBaru = baru.size();
            while (depan < akhirLama && depan < akhirBaru && sama(lama.get(depan), baru.get(depan))) {
                hasil.add(tetap(baru.get(depan++)));
            }
            while (akhirLama > depan && akhirBaru > depan && sama(lama.get(akhirLama - 1), baru.get(akhirBaru - 1))) {
                akhirLama--;
                akhirBaru--;
            }

            List<Potongan> lamaTengah = lama.subList(depan, akhirLama);
            List<Potongan> baruTengah = baru.subList(depan, akhirBaru);
            int tinggi = lamaTengah.size() + 1;
            int lebar = baruTengah.size() + 1;
            if ((long) tinggi * lebar > 1_000_000) {
                hasil.addAll(lamaTengah);
                hasil.addAll(baruTengah);
            } else {
                selaraskan(lamaTengah, baruTengah, tinggi, lebar, hasil);
            }

            for (int i = akhirBaru; i < baru.size(); i++) hasil.add(tetap(baru.get(i)));
            return hasil;
        }

        private static void selaraskan(List<Potongan> lama, List<Potongan> baru, int tinggi, int lebar,
                List<Potongan> hasil) {
            int[] cocok = new int[tinggi * lebar];
            for (int i = tinggi - 2; i >= 0; i--) {
                for (int j = lebar - 2; j >= 0; j--) {
                    int posisi = i * lebar + j;
                    cocok[posisi] = sama(lama.get(i), baru.get(j))
                            ? 1 + cocok[posisi + lebar + 1]
                            : Math.max(cocok[posisi + lebar], cocok[posisi + 1]);
                }
            }

            List<Potongan> dihapus = new ArrayList<>();
            List<Potongan> ditambah = new ArrayList<>();
            int i = 0;
            int j = 0;
            while (i < lama.size() || j < baru.size()) {
                int posisi = i * lebar + j;
                if (i < lama.size() && j < baru.size() && sama(lama.get(i), baru.get(j))) {
                    hasil.addAll(dihapus);
                    hasil.addAll(ditambah);
                    dihapus.clear();
                    ditambah.clear();
                    hasil.add(tetap(baru.get(j++)));
                    i++;
                } else if (j == baru.size() || (i < lama.size() && cocok[posisi + lebar] >= cocok[posisi + 1])) {
                    dihapus.add(lama.get(i++));
                } else {
                    ditambah.add(baru.get(j++));
                }
            }
            hasil.addAll(dihapus);
            hasil.addAll(ditambah);
        }

        private static List<Potongan> token(String teks, Jenis jenis) {
            List<Potongan> hasil = new ArrayList<>();
            Matcher matcher = TOKEN.matcher(teks == null ? "" : teks);
            while (matcher.find()) hasil.add(new Potongan(jenis, matcher.group(), matcher.start()));
            return hasil;
        }

        private static boolean sama(Potongan kiri, Potongan kanan) {
            return kiri.teks.equals(kanan.teks);
        }

        private static Potongan tetap(Potongan token) {
            return new Potongan(Jenis.SAMA, token.teks, token.mulai);
        }
    }
}
