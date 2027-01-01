package bridging;

import bridging.SatuSehatRujukanIGDRanapApi.BedDetail;
import bridging.SatuSehatRujukanIGDRanapApi.Candidate;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;

/** Tampilan hasil pencarian. Sumber pilihan tetap model kandidat pada panel rujukan. */
final class SatuSehatRujukanIgdFaskes extends JPanel {
    private static final Color BIRU = SatuSehatRujukanIgdLayout.BIRU;
    private static final Color LATAR = new Color(245, 248, 252);
    private static final Color GARIS = new Color(213, 224, 239);
    private static final Color TEKS = new Color(25, 46, 75), PUDAR = new Color(66, 86, 114);
    private static final Color BIRU_MUDA = new Color(226, 238, 255);
    private static final Color HIJAU_MUDA = new Color(224, 245, 235), HIJAU = new Color(20, 98, 70);
    private static final Color JINGGA_MUDA = new Color(255, 238, 218), JINGGA = new Color(130, 65, 15);
    private static final Font ISI = new Font("Segoe UI", Font.PLAIN, 13);
    private final JLabel jumlah = label("", Font.BOLD, PUDAR);
    private final Daftar daftar = new Daftar();
    private final JScrollPane scroll = new JScrollPane(daftar);
    private final List<Kartu> kartu = new ArrayList<>();
    private final Set<String> rincianTerbuka = new LinkedHashSet<>();
    private final Consumer<String> pemilih, pemuatAlamat;
    private List<String> signature = List.of();

    SatuSehatRujukanIgdFaskes(Consumer<String> pemilih, Consumer<String> pemuatAlamat) {
        super(new BorderLayout(0, 8));
        this.pemilih = pemilih;
        this.pemuatAlamat = pemuatAlamat;
        setOpaque(false);
        setPreferredSize(new Dimension(650, 465));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 465));
        jumlah.setName("jumlah_faskes");
        jumlah.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 3));
        add(jumlah, BorderLayout.NORTH);
        daftar.setName("kartu_kandidat_igd");
        daftar.getAccessibleContext().setAccessibleName("Daftar kartu faskes tujuan");
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(LATAR);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, BorderLayout.CENTER);
    }

    void isi(List<Candidate> rows, String pencarian, boolean ranap, boolean dapatPilih, boolean dapatMuatAlamat) {
        String[] kata = pencarian.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<Candidate> hasil = new ArrayList<>();
        List<String> kunci = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (Candidate c : rows) {
            ids.add(c.orgId);
            String indeks = String.join(" ", c.name, c.orgId, c.address, c.kemkesCode, c.bpjsCode, c.strata,
                    c.distance, c.eta, c.bed, c.schedule, c.roomNames);
            String isiPencarian = indeks.toLowerCase(Locale.ROOT);
            boolean cocok = true;
            for (String token : kata) {
                if (!isiPencarian.contains(token)) {
                    cocok = false;
                    break;
                }
            }
            if (!cocok) continue;
            hasil.add(c);
            kunci.add(String.join("\u001f", c.orgId, indeks, String.join("\u001e", rincian(c))));
        }
        String kategori = ranap ? "Faskes Mampu" : "Faskes Kandidat";
        jumlah.setText(kategori + " (" + hasil.size() + (hasil.size() == rows.size() ? "" : " dari " + rows.size()) + ")");
        rincianTerbuka.retainAll(ids);

        if (!kunci.equals(signature) || daftar.getComponentCount() == 0) {
            signature = kunci;
            daftar.removeAll();
            kartu.clear();
            for (Candidate c : hasil) {
                Kartu item = new Kartu(c);
                kartu.add(item);
                daftar.add(item);
                daftar.add(Box.createVerticalStrut(8));
            }
            if (hasil.isEmpty()) {
                JLabel kosong = label(rows.isEmpty() ? "Belum ada kandidat dari pencarian." : "Faskes tidak ditemukan.", Font.PLAIN, PUDAR);
                kosong.setBorder(BorderFactory.createEmptyBorder(14, 12, 14, 12));
                kosong.setAlignmentX(Component.LEFT_ALIGNMENT);
                daftar.add(kosong);
            }
            daftar.revalidate();
            daftar.repaint();
        }
        for (int i = 0; i < hasil.size(); i++) kartu.get(i).status(hasil.get(i), dapatPilih, dapatMuatAlamat);
    }

    void kosongkanRincian() {
        rincianTerbuka.clear();
        signature = List.of();
        daftar.removeAll();
        kartu.clear();
        scroll.getViewport().setViewPosition(new java.awt.Point());
        daftar.revalidate();
        daftar.repaint();
    }

    private final class Kartu extends JPanel {
        private final JButton pilih = new JButton();
        private final JButton alamat = new JButton("Muat alamat");
        private boolean terpilih;

        Kartu(Candidate c) {
            super();
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
            setName("kandidat_" + c.orgId);

            String nama = c.name.isEmpty() ? c.orgId : c.name;
            JLabel judul = label(nama, Font.BOLD, TEKS);
            judul.setToolTipText(nama);
            JPanel atas = panel(new BorderLayout(8, 0));
            atas.add(judul, BorderLayout.CENTER);
            JPanel kanan = baris(FlowLayout.RIGHT);
            if (!c.distance.isEmpty()) kanan.add(badge(c.distance, BIRU, BIRU_MUDA));
            pilih.setName("pilih_faskes_" + c.orgId);
            pilih.getAccessibleContext().setAccessibleDescription(nama);
            gayaPilihan(pilih);
            pilih.addActionListener(e -> pemilih.accept(c.orgId));
            kanan.add(pilih);
            atas.add(kanan, BorderLayout.EAST);
            add(atas);
            add(Box.createVerticalStrut(5));

            if (c.address.isEmpty() && !c.orgId.isEmpty()) {
                gayaAksi(alamat);
                alamat.setName("muat_alamat_" + c.orgId);
                alamat.getAccessibleContext().setAccessibleDescription(nama);
                alamat.addActionListener(e -> pemuatAlamat.accept(c.orgId));
                JPanel aksiAlamat = panel(new BorderLayout());
                aksiAlamat.add(alamat, BorderLayout.WEST);
                add(aksiAlamat);
            } else if (!c.address.isEmpty()) {
                JLabel info = label(c.address, Font.PLAIN, PUDAR);
                info.setToolTipText(c.address);
                JPanel alamatBaris = panel(new BorderLayout());
                alamatBaris.add(info);
                add(alamatBaris);
            }

            JPanel metadata = baris(FlowLayout.LEFT);
            if (!c.strata.isEmpty()) metadata.add(badge(c.strata, new Color(74, 57, 136), new Color(236, 230, 252)));
            if (!c.orgId.isEmpty()) {
                JLabel sumber = badge("SATUSEHAT", BIRU, BIRU_MUDA);
                sumber.setToolTipText("Referensi Organization/" + c.orgId);
                metadata.add(sumber);
            }
            if (!c.bpjsCode.isEmpty()) metadata.add(badge("BPJS " + c.bpjsCode, PUDAR, LATAR));
            if (!c.kemkesCode.isEmpty()) metadata.add(badge("Kemkes " + c.kemkesCode, PUDAR, LATAR));
            if (metadata.getComponentCount() > 0) add(metadata);

            JPanel layanan = baris(FlowLayout.LEFT);
            if (!c.bed.isEmpty()) {
                boolean tanpaBed = c.bed.startsWith("Tersedia 0 /");
                layanan.add(badge(ringkasanBed(c.bed), tanpaBed ? JINGGA : HIJAU, tanpaBed ? JINGGA_MUDA : HIJAU_MUDA));
            }
            if (!c.eta.isEmpty()) layanan.add(badge("Estimasi " + c.eta, BIRU, BIRU_MUDA));
            if (!c.schedule.isEmpty()) {
                JLabel jadwal = label("Jadwal  " + c.schedule, Font.PLAIN, PUDAR);
                jadwal.setToolTipText(c.schedule);
                layanan.add(jadwal);
            }
            if (layanan.getComponentCount() > 0) add(layanan);

            List<String> isiRincian = rincian(c);
            if (!isiRincian.isEmpty()) {
                JPanel detail = new JPanel();
                detail.setLayout(new BoxLayout(detail, BoxLayout.Y_AXIS));
                detail.setBackground(LATAR);
                detail.setAlignmentX(Component.LEFT_ALIGNMENT);
                detail.setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 10));
                for (String ruang : isiRincian) {
                    JLabel baris = label(ruang, Font.PLAIN, TEKS);
                    baris.setToolTipText(ruang);
                    baris.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
                    detail.add(baris);
                }
                JButton buka = new JButton();
                gayaAksi(buka);
                buka.setName("rincian_bed_" + c.orgId);
                detail.setName("panel_bed_" + c.orgId);
                detail.setVisible(rincianTerbuka.contains(c.orgId));
                judulRincian(buka, c, isiRincian, detail.isVisible());
                buka.addActionListener(e -> {
                    boolean tampil = !detail.isVisible();
                    if (tampil) rincianTerbuka.add(c.orgId);
                    else rincianTerbuka.remove(c.orgId);
                    detail.setVisible(tampil);
                    judulRincian(buka, c, isiRincian, tampil);
                    revalidate();
                    repaint();
                });
                JPanel aksi = panel(new BorderLayout());
                aksi.add(buka, BorderLayout.WEST);
                add(aksi);
                add(detail);
            }
        }

        void status(Candidate c, boolean dapatPilih, boolean dapatMuatAlamat) {
            terpilih = c.selected;
            pilih.setText(terpilih ? "✓ Dipilih" : "Pilih faskes");
            pilih.setEnabled(dapatPilih && !c.orgId.isEmpty());
            pilih.setForeground(terpilih ? BIRU : TEKS);
            pilih.setBackground(terpilih ? BIRU_MUDA : Color.WHITE);
            alamat.setEnabled(dapatMuatAlamat);
            repaint();
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(terpilih ? new Color(237, 245, 255) : Color.WHITE);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            g.setColor(terpilih ? BIRU : GARIS);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            g.dispose();
            super.paintComponent(graphics);
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }

    private static List<String> rincian(Candidate c) {
        if (c.bedDetails.isEmpty()) {
            return c.roomNames.isBlank() ? List.of() : List.of(c.roomNames.split(" · "));
        }
        List<String> rows = new ArrayList<>();
        for (BedDetail ruang : c.bedDetails) {
            String nama = ruang.name.isEmpty() ? ruang.category : ruang.name;
            if (nama.isEmpty()) nama = "Tempat tidur";
            else if (!ruang.name.isEmpty() && !ruang.category.isEmpty() && !ruang.category.equalsIgnoreCase(ruang.name))
                nama += " (" + ruang.category + ")";
            List<String> angka = new ArrayList<>();
            if (ruang.available != null) angka.add(ruang.available + " kosong");
            if (ruang.occupied != null) angka.add(ruang.occupied + " terpakai");
            if (ruang.total != null) angka.add(ruang.total + " total");
            rows.add(angka.isEmpty() ? nama : nama + "  •  " + String.join("  ·  ", angka));
        }
        return rows;
    }

    private static String ringkasanBed(String nilai) {
        if (nilai.startsWith("Tersedia ")) {
            String[] jumlah = nilai.substring("Tersedia ".length()).split(" / ", 2);
            if (!"—".equals(jumlah[0])) {
                return "TT kosong " + jumlah[0]
                        + (jumlah.length == 2 && !"—".equals(jumlah[1]) ? " dari " + jumlah[1] : "");
            }
            if (jumlah.length == 2 && !"—".equals(jumlah[1])) return "TT total " + jumlah[1];
        }
        return "TT " + nilai;
    }

    private static void judulRincian(JButton tombol, Candidate c, List<String> detail, boolean tampil) {
        Set<String> kategori = new LinkedHashSet<>();
        for (BedDetail ruang : c.bedDetails) if (!ruang.category.isEmpty()) kategori.add(ruang.category);
        String jumlah = kategori.isEmpty() ? detail.size() + " rincian" : kategori.size() + " kategori";
        tombol.setText((tampil ? "▴  Tutup" : "▾  Lihat") + " rincian tempat tidur (" + jumlah + ")");
    }

    private static void gayaPilihan(JButton tombol) {
        tombol.setFont(ISI.deriveFont(Font.BOLD, 12f));
        tombol.setOpaque(false);
        tombol.setContentAreaFilled(false);
        tombol.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        tombol.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        tombol.setUI(new javax.swing.plaf.basic.BasicButtonUI() {
            @Override public void paint(Graphics graphics, javax.swing.JComponent c) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(c.isEnabled() ? c.getBackground() : LATAR);
                g.fillRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 13, 13);
                g.setColor(c.hasFocus() ? BIRU : GARIS);
                g.drawRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 13, 13);
                g.dispose();
                super.paint(graphics, c);
            }
        });
    }

    private static void gayaAksi(JButton tombol) {
        tombol.setFont(ISI);
        tombol.setForeground(BIRU);
        tombol.setContentAreaFilled(false);
        tombol.setBorder(BorderFactory.createEmptyBorder(5, 1, 5, 4));
        tombol.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
    }

    private static JPanel panel(java.awt.LayoutManager tata) {
        JPanel p = new JPanel(tata);
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    private static JPanel baris(int arah) {
        JPanel p = panel(new FlowLayout(arah, 6, 3));
        p.setBorder(BorderFactory.createEmptyBorder(0, -6, 0, 0));
        return p;
    }

    private static JLabel label(String teks, int gaya, Color warna) {
        JLabel l = new JLabel();
        l.putClientProperty("html.disable", Boolean.TRUE);
        l.setText(teks);
        l.setFont(ISI.deriveFont(gaya));
        l.setForeground(warna);
        return l;
    }

    private static JLabel badge(String teks, Color warna, Color latar) {
        JLabel l = new JLabel() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(latar);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 13, 13);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        l.putClientProperty("html.disable", Boolean.TRUE);
        l.setText(teks);
        l.setFont(ISI.deriveFont(Font.BOLD, 12f));
        l.setForeground(warna);
        l.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        return l;
    }

    private static final class Daftar extends JPanel implements Scrollable {
        Daftar() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createEmptyBorder(5, 5, 0, 5));
            setBackground(LATAR);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return new Dimension(650, 420); }
        @Override public int getScrollableUnitIncrement(Rectangle area, int arah, int selisih) { return 24; }
        @Override public int getScrollableBlockIncrement(Rectangle area, int arah, int selisih) { return Math.max(24, area.height - 24); }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
