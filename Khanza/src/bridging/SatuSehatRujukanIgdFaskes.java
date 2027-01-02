package bridging;

import bridging.SatuSehatRujukanIGDRanapApi.BedDetail;
import bridging.SatuSehatRujukanIGDRanapApi.Candidate;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

/** Tampilan hasil pencarian. Sumber pilihan tetap model kandidat pada panel rujukan. */
final class SatuSehatRujukanIgdFaskes extends JPanel {
    private static final Cursor KLIK = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
    private static final Color BIRU = SatuSehatRujukanIgdLayout.BIRU;
    private static final Color LATAR = new Color(246, 248, 251);
    private static final Color GARIS = new Color(225, 233, 240);
    private static final Color TEKS = new Color(25, 46, 75), PUDAR = new Color(66, 86, 114);
    private static final Color BIRU_MUDA = new Color(226, 238, 255);
    private static final Color HIJAU_MUDA = new Color(224, 245, 235), HIJAU = new Color(20, 98, 70);
    private static final Color JINGGA_MUDA = new Color(255, 238, 218), JINGGA = new Color(130, 65, 15);
    private static final Font ISI = new Font(SatuSehatRujukanIGDRanapPanel.UI_FONT, Font.PLAIN, 14);
    private final JLabel jumlah = label("", Font.BOLD, PUDAR);
    private final Daftar daftar = new Daftar();
    private final JScrollPane scroll = new JScrollPane(daftar);
    private final List<Kartu> kartu = new ArrayList<>();
    private final Set<String> rincianTerbuka = new LinkedHashSet<>();
    private final Consumer<String> pemilih;
    private List<String> signature = List.of();

    SatuSehatRujukanIgdFaskes(Consumer<String> pemilih, Runnable saatGulir) {
        super(new BorderLayout(0, 8));
        this.pemilih = pemilih;
        scroll.getViewport().addChangeListener(e -> saatGulir.run());
        setOpaque(false);
        setPreferredSize(new Dimension(650, 465));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 465));
        jumlah.setName("jumlah_faskes");
        jumlah.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 3));
        add(jumlah, BorderLayout.NORTH);
        daftar.setName("kartu_kandidat_igd");
        daftar.getAccessibleContext().setAccessibleName("Daftar kartu faskes tujuan");
        scroll.setBorder(BorderFactory.createEmptyBorder());
        SatuSehatRujukanIGDRanapPanel.gayaGulir(scroll);
        scroll.getViewport().setBackground(LATAR);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, BorderLayout.CENTER);
    }

    void isi(List<Candidate> rows, String pencarian, boolean ranap, boolean dapatPilih) {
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
            kunci.add(String.join("\u001f", Boolean.toString(ranap), c.orgId, indeks, rincian(c).toString()));
        }
        String kategori = ranap ? "Faskes Mampu" : "Faskes Kandidat";
        jumlah.setText(kategori + " (" + hasil.size() + (hasil.size() == rows.size() ? "" : " dari " + rows.size()) + ")");
        rincianTerbuka.retainAll(ids);

        if (!kunci.equals(signature) || daftar.getComponentCount() == 0) {
            signature = kunci;
            daftar.removeAll();
            kartu.clear();
            for (Candidate c : hasil) {
                Kartu item = new Kartu(c, ranap);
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
        for (int i = 0; i < hasil.size(); i++) kartu.get(i).status(hasil.get(i), dapatPilih);
    }

    List<String> kandidatDalamLayar() {
        List<String> hasil = new ArrayList<>();
        Rectangle area = scroll.getViewport().getViewRect();
        for (Kartu item : kartu) {
            if (area.intersects(item.getBounds())) hasil.add(item.id);
        }
        if (hasil.isEmpty() && !kartu.isEmpty() && kartu.get(0).getHeight() == 0) {
            for (Kartu item : kartu.subList(0, Math.min(4, kartu.size()))) hasil.add(item.id);
        }
        return hasil;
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
        private final String id;
        private boolean terpilih;

        Kartu(Candidate c, boolean ranap) {
            super();
            id = c.orgId;
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setBorder(BorderFactory.createEmptyBorder(13, 16, 13, 16));
            setName("kandidat_" + c.orgId);

            String nama = c.name.isEmpty() ? c.orgId : c.name;
            JLabel judul = label(nama, Font.BOLD, TEKS);
            judul.setFont(SatuSehatRujukanIGDRanapPanel.fontSemibold(15f));
            judul.setToolTipText(nama);
            JPanel atas = panel(new BorderLayout(8, 0));
            atas.add(judul, BorderLayout.CENTER);
            JPanel kanan = baris(FlowLayout.RIGHT);
            if (!c.distance.isEmpty()) kanan.add(badge(c.distance, HIJAU, HIJAU_MUDA));
            pilih.setName("pilih_faskes_" + c.orgId);
            pilih.getAccessibleContext().setAccessibleDescription(nama);
            gayaPilihan(pilih);
            pilih.addActionListener(e -> pemilih.accept(id));
            kanan.add(pilih);
            atas.add(kanan, BorderLayout.EAST);
            add(atas);
            add(Box.createVerticalStrut(5));

            String alamat = c.address.isEmpty() ? "Alamat belum tersedia" : c.address;
            JLabel info = label(alamat, Font.PLAIN, PUDAR);
            info.setName("alamat_faskes_" + id);
            info.setToolTipText(alamat);
            JPanel alamatBaris = panel(new BorderLayout());
            alamatBaris.add(info);
            add(alamatBaris);

            JPanel metadata = baris(FlowLayout.LEFT);
            String strata = SatuSehatRujukanIGDRanapApi.kodeStrata(c.strata);
            if (strata.isEmpty()) {
                JLabel status = badge("Strata belum tersedia", PUDAR, LATAR);
                status.setToolTipText("Respons Task kandidat belum memuat kode strata yang dikenali.");
                metadata.add(status);
            } else {
                String labelStrata = strata.substring(0, 1).toUpperCase(Locale.ROOT) + strata.substring(1);
                metadata.add(badge("Strata " + labelStrata, new Color(74, 57, 136), new Color(236, 230, 252)));
            }
            if (!c.orgId.isEmpty()) {
                JLabel sumber = badge("SATUSEHAT", new Color(13, 91, 117), new Color(221, 244, 250));
                sumber.setToolTipText("Referensi Organization/" + c.orgId);
                metadata.add(sumber);
            }
            if (!c.bpjsCode.isEmpty()) metadata.add(badge("BPJS " + c.bpjsCode, new Color(135, 67, 38), new Color(255, 237, 222)));
            if (!c.kemkesCode.isEmpty()) metadata.add(badge("Kemkes " + c.kemkesCode, new Color(133, 53, 79), new Color(252, 231, 242)));
            if (metadata.getComponentCount() > 0) add(metadata);

            JPanel layanan = baris(FlowLayout.LEFT);
            if (!c.bed.isEmpty()) {
                boolean tanpaBed = c.bed.startsWith("Tersedia 0 /");
                layanan.add(badge(ringkasanBed(c.bed), tanpaBed ? JINGGA : HIJAU, tanpaBed ? JINGGA_MUDA : HIJAU_MUDA));
            }
            if (!c.eta.isEmpty()) layanan.add(badge("Estimasi " + c.eta, new Color(85, 72, 120), new Color(239, 235, 249)));
            if (!c.schedule.isEmpty()) {
                JLabel jadwal = label("Jadwal  " + c.schedule, Font.PLAIN, PUDAR);
                jadwal.setToolTipText(c.schedule);
                layanan.add(jadwal);
            }
            if (layanan.getComponentCount() > 0) add(layanan);

            if (ranap) {
                List<List<String>> data = rincian(c);
                if (data.isEmpty()) {
                    JLabel kosong = label("Rincian tempat tidur belum tersedia.", Font.PLAIN, PUDAR);
                    kosong.setAlignmentX(Component.LEFT_ALIGNMENT);
                    add(kosong);
                } else {
                    addRincian(id, data);
                }
            }

            daftarkanKlikKartu(this, new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent event) {
                    if (SwingUtilities.isLeftMouseButton(event) && event.getClickCount() == 1 && pilih.isEnabled()) {
                        pilih.doClick(0);
                    }
                }
            });
        }

        private void addRincian(String id, List<List<String>> data) {
            JPanel tabel = panel(new BorderLayout());
            tabel.setName("panel_bed_" + id);
            tabel.setBorder(BorderFactory.createLineBorder(GARIS));
            tabel.add(barisBed("Kategori", "", "Tersedia", "Total", true), BorderLayout.NORTH);
            JPanel baris = panel(new java.awt.GridLayout(0, 1));
            for (List<String> ruang : data) {
                baris.add(barisBed(ruang.get(0), ruang.get(1), ruang.get(2), ruang.get(3), false));
            }
            tabel.add(baris, BorderLayout.CENTER);
            JButton buka = new JButton();
            gayaAksi(buka);
            buka.setName("rincian_bed_" + id);
            tabel.setVisible(rincianTerbuka.contains(id));
            judulRincian(buka, data.size(), tabel.isVisible());
            buka.addActionListener(e -> {
                boolean tampil = !tabel.isVisible();
                if (tampil) rincianTerbuka.add(id);
                else rincianTerbuka.remove(id);
                tabel.setVisible(tampil);
                judulRincian(buka, data.size(), tampil);
                revalidate();
                repaint();
            });
            JPanel aksi = panel(new BorderLayout());
            aksi.add(buka, BorderLayout.WEST);
            add(aksi);
            add(tabel);
        }

        void status(Candidate c, boolean dapatPilih) {
            terpilih = c.selected;
            pilih.setText(terpilih ? "Dipilih" : "Pilih faskes");
            pilih.setIcon(terpilih ? new SatuSehatRujukanIGDRanapPanel.LineIcon("check", BIRU, 13) : null);
            pilih.setEnabled(dapatPilih && !c.orgId.isEmpty());
            setCursor(pilih.isEnabled() ? KLIK : Cursor.getDefaultCursor());
            pilih.setCursor(getCursor());
            pilih.setForeground(terpilih ? BIRU : TEKS);
            pilih.setBackground(terpilih ? BIRU_MUDA : Color.WHITE);
            repaint();
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(terpilih ? new Color(239, 247, 254) : Color.WHITE);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24);
            g.setColor(terpilih ? new Color(142, 179, 215) : GARIS);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24);
            g.dispose();
            super.paintComponent(graphics);
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }

    private static void daftarkanKlikKartu(Component bagian, MouseAdapter klik) {
        // Hit testing Swing berakhir pada komponen tempat klik terjadi.
        // Tombol memakai aksi masing-masing, termasuk kontrol rincian tempat tidur.
        if (bagian instanceof AbstractButton) return;
        bagian.addMouseListener(klik);
        if (bagian instanceof Container) {
            for (Component anak : ((Container) bagian).getComponents()) {
                daftarkanKlikKartu(anak, klik);
            }
        }
    }

    private static List<List<String>> rincian(Candidate c) {
        List<List<String>> rows = new ArrayList<>();
        if (c.bedDetails.isEmpty()) {
            for (String label : c.roomNames.split(" · ")) {
                if (label.isBlank() || "—".equals(label)) continue;
                java.util.regex.Matcher angka = java.util.regex.Pattern.compile("^(.*?) \\(([0-9]+|—)/([0-9]+|—)\\)$").matcher(label);
                rows.add(angka.matches() ? List.of(angka.group(1), "", angka.group(2), angka.group(3))
                        : List.of(label, "", "—", "—"));
            }
        } else {
            for (BedDetail ruang : c.bedDetails) {
                String nama = ruang.name.isEmpty() ? ruang.category : ruang.name;
                String jenis = ruang.category.equalsIgnoreCase(nama) ? "" : ruang.category;
                rows.add(List.of(nama.isEmpty() ? "Tempat tidur" : nama, jenis,
                        ruang.available == null ? "—" : ruang.available.toString(),
                        ruang.total == null ? "—" : ruang.total.toString()));
            }
        }
        return rows;
    }

    private static JPanel barisBed(String nama, String jenis, String tersedia, String total, boolean kepala) {
        JPanel baris = new JPanel(new java.awt.GridBagLayout());
        baris.setBackground(kepala ? new Color(234, 241, 250) : Color.WHITE);
        baris.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(232, 238, 245)));
        java.awt.GridBagConstraints kolom = new java.awt.GridBagConstraints();
        kolom.fill = java.awt.GridBagConstraints.BOTH;
        kolom.insets = new java.awt.Insets(6, 12, 6, 12);
        kolom.weightx = 1;
        kolom.gridx = 0;
        String kategori = jenis.isEmpty() ? nama : nama + "  ·  " + jenis;
        JLabel judul = label(kategori, kepala ? Font.BOLD : Font.PLAIN, kepala ? PUDAR : TEKS);
        judul.setToolTipText(kategori);
        JLabel sisa = label(tersedia, Font.BOLD, kepala ? PUDAR : HIJAU);
        JLabel semua = label(total, kepala ? Font.BOLD : Font.PLAIN, kepala ? PUDAR : TEKS);
        sisa.setHorizontalAlignment(JLabel.RIGHT);
        semua.setHorizontalAlignment(JLabel.RIGHT);
        baris.add(judul, kolom);
        int tinggi = sisa.getPreferredSize().height;
        sisa.setPreferredSize(new Dimension(82, tinggi));
        semua.setPreferredSize(new Dimension(82, tinggi));
        kolom.weightx = 0;
        kolom.gridx = 1;
        baris.add(sisa, kolom);
        kolom.gridx = 2;
        baris.add(semua, kolom);
        return baris;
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

    private static void judulRincian(JButton tombol, int jumlah, boolean tampil) {
        tombol.setText((tampil ? "Tutup" : "Lihat") + " rincian tempat tidur (" + jumlah + " kategori tersedia)");
        tombol.setIcon(new SatuSehatRujukanIGDRanapPanel.LineIcon(tampil ? "chevron-up" : "chevron-down", BIRU, 14));
    }

    private static void gayaPilihan(JButton tombol) {
        tombol.setFont(SatuSehatRujukanIGDRanapPanel.fontSemibold(12f));
        tombol.setOpaque(false);
        tombol.setContentAreaFilled(false);
        tombol.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        tombol.setCursor(KLIK);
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
        tombol.setCursor(KLIK);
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
        l.setFont(gaya == Font.BOLD ? SatuSehatRujukanIGDRanapPanel.fontSemibold(ISI.getSize2D()) : ISI);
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
        l.setFont(SatuSehatRujukanIGDRanapPanel.fontSemibold(12f));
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
