package bridging;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;

/** Menyajikan daftar kandidat IGD sebagai kartu. Model pilihan tetap di panel rujukan. */
final class SatuSehatRujukanIgdFaskes extends JPanel {
    private static final Color BIRU = SatuSehatRujukanIgdLayout.BIRU;
    private static final Color GARIS = new Color(210, 224, 242);
    private static final Color PUDAR = new Color(67, 92, 124);
    private final JLabel jumlah = teks("", 12, PUDAR);
    private final JList<SatuSehatRujukanIGDRanapApi.Candidate> daftar = new JList<>();
    private final Consumer<String> pemilih;
    private List<SatuSehatRujukanIGDRanapApi.Candidate> terlihat = Collections.emptyList();
    private String signature = "";
    private boolean dapatPilih;

    SatuSehatRujukanIgdFaskes(SatuSehatRujukanIgdPosisi peta, JButton refresh, Consumer<String> pemilih) {
        super(new BorderLayout(12, 0));
        this.pemilih = pemilih;
        setOpaque(false);
        setPreferredSize(new Dimension(1050, 430));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 430));

        JPanel sisiPeta = new JPanel(new BorderLayout(0, 4));
        sisiPeta.setOpaque(false);
        JPanel tombol = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        tombol.setOpaque(false);
        tombol.add(tombolPeta("+", "Perbesar peta", () -> peta.ubahZoom(1)));
        tombol.add(tombolPeta("−", "Perkecil peta", () -> peta.ubahZoom(-1)));
        tombol.add(tombolPeta("Pusatkan", "Tampilkan semua penanda", peta::pusatkan));
        tombol.add(tombolPeta("Lisensi peta", "Buka lisensi OpenStreetMap", this::bukaLisensi));
        sisiPeta.add(tombol, BorderLayout.NORTH);
        sisiPeta.add(peta, BorderLayout.CENTER);
        add(sisiPeta, BorderLayout.CENTER);

        JPanel sisiDaftar = new JPanel(new BorderLayout(0, 7));
        sisiDaftar.setOpaque(false);
        sisiDaftar.setPreferredSize(new Dimension(365, 430));
        JPanel atas = new JPanel(new BorderLayout(4, 0));
        atas.setOpaque(false);
        atas.add(jumlah, BorderLayout.CENTER);
        atas.add(refresh, BorderLayout.EAST);
        sisiDaftar.add(atas, BorderLayout.NORTH);
        daftar.setName("kartu_kandidat_igd");
        daftar.getAccessibleContext().setAccessibleName("Daftar kartu faskes tujuan");
        daftar.setFixedCellHeight(88);
        daftar.setBackground(Color.WHITE);
        daftar.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        daftar.setCellRenderer((list, c, index, selected, focus) -> kartu(c, selected && daftar.hasFocus()));
        daftar.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int i = daftar.locationToIndex(e.getPoint());
                if (i >= 0 && daftar.getCellBounds(i, i).contains(e.getPoint())) pilih(i);
            }
        });
        daftar.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "pilihFaskes");
        daftar.getActionMap().put("pilihFaskes", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { pilih(daftar.getSelectedIndex()); }
        });
        JScrollPane scroll = new JScrollPane(daftar);
        scroll.setBorder(BorderFactory.createLineBorder(GARIS));
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        sisiDaftar.add(scroll, BorderLayout.CENTER);
        add(sisiDaftar, BorderLayout.EAST);
    }

    void isi(List<SatuSehatRujukanIGDRanapApi.Candidate> rows, String pencarian, boolean dapatPilih) {
        this.dapatPilih = dapatPilih;
        String needle = pencarian.trim().toLowerCase(Locale.ROOT);
        List<SatuSehatRujukanIGDRanapApi.Candidate> hasil = new ArrayList<>();
        StringBuilder kunci = new StringBuilder();
        for (SatuSehatRujukanIGDRanapApi.Candidate c : rows) {
            String teks = String.join(" ", c.name, c.orgId, c.bpjsCode, c.strata, c.distance, c.eta, c.bed, c.schedule, c.roomNames);
            if (!teks.toLowerCase(Locale.ROOT).contains(needle)) continue;
            hasil.add(c);
            kunci.append(c.selected).append('|').append(teks).append('\n');
        }
        jumlah.setText(rows.isEmpty() ? "Belum ada kandidat faskes"
                : hasil.isEmpty() ? "Faskes tidak ditemukan" : hasil.size() + " kandidat faskes");
        if (signature.equals(kunci.toString())) return;
        signature = kunci.toString();
        terlihat = hasil;
        String fokus = daftar.getSelectedValue() == null ? "" : daftar.getSelectedValue().orgId;
        daftar.setListData(hasil.toArray(new SatuSehatRujukanIGDRanapApi.Candidate[0]));
        for (int i = 0; i < hasil.size(); i++)
            if (fokus.equals(hasil.get(i).orgId)) daftar.setSelectedIndex(i);
    }

    List<SatuSehatRujukanIGDRanapApi.Candidate> terlihat() { return terlihat; }

    void tampilkan(String id) {
        for (int i = 0; i < terlihat.size(); i++) {
            if (!id.equals(terlihat.get(i).orgId)) continue;
            daftar.setSelectedIndex(i);
            daftar.ensureIndexIsVisible(i);
            break;
        }
    }

    private void pilih(int index) {
        if (dapatPilih && index >= 0 && index < terlihat.size()) pemilih.accept(terlihat.get(index).orgId);
    }

    private void bukaLisensi() {
        String url = "https://www.openstreetmap.org/copyright";
        try {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
                return;
            }
        } catch (java.io.IOException | SecurityException ignored) { }
        javax.swing.JOptionPane.showMessageDialog(this, url, "Lisensi OpenStreetMap", javax.swing.JOptionPane.INFORMATION_MESSAGE);
    }

    private static JButton tombolPeta(String nama, String aksesibel, Runnable listener) {
        JButton tombol = new JButton(nama);
        tombol.setFont(new Font("Segoe UI", Font.BOLD, 12));
        tombol.setForeground(BIRU);
        tombol.setBackground(Color.WHITE);
        tombol.getAccessibleContext().setAccessibleName(aksesibel);
        tombol.addActionListener(e -> listener.run());
        return tombol;
    }

    private static JPanel kartu(SatuSehatRujukanIGDRanapApi.Candidate c, boolean fokus) {
        String nama = (c.selected ? "✓  " : "") + or(c.name, c.orgId);
        String rujukan = gabung(c.strata, c.bpjsCode.isEmpty() ? "" : "BPJS " + c.bpjsCode,
                c.eta.isEmpty() ? "" : "Estimasi " + c.eta);
        String operasi = gabung(c.bed.isEmpty() ? "" : "Bed " + c.bed,
                "—".equals(c.roomNames) ? "" : c.roomNames,
                "—".equals(c.schedule) ? "" : c.schedule);
        JPanel kartu = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int lebar = getWidth();
                    g.setColor(c.selected ? new Color(232, 241, 255) : Color.WHITE);
                    g.fillRoundRect(5, 3, lebar-11, getHeight()-7, 14, 14);
                    g.setColor(c.selected || fokus ? BIRU : GARIS);
                    g.drawRoundRect(5, 3, lebar-11, getHeight()-7, 14, 14);
                    int sisa = lebar - 32;
                    if (!c.distance.isEmpty()) {
                        g.setFont(new Font("Segoe UI", Font.BOLD, 11));
                        int pill = g.getFontMetrics().stringWidth(c.distance) + 14;
                        g.setColor(new Color(222, 237, 255));
                        g.fillRoundRect(lebar-pill-15, 12, pill, 21, 10, 10);
                        g.setColor(BIRU);
                        g.drawString(c.distance, lebar-pill-8, 27);
                        sisa -= pill + 7;
                    }
                    g.setColor(new Color(19, 47, 82));
                    g.setFont(new Font("Segoe UI", Font.BOLD, 13));
                    g.drawString(potong(g, nama, sisa), 16, 27);
                    g.setColor(PUDAR);
                    g.setFont(new Font("Segoe UI", Font.PLAIN, 11));
                    g.drawString(potong(g, rujukan, lebar-32), 16, 47);
                    g.drawString(potong(g, operasi, lebar-32), 16, 65);
                } finally {
                    g.dispose();
                }
            }
        };
        kartu.setOpaque(false);
        kartu.setPreferredSize(new Dimension(300, 88));
        kartu.getAccessibleContext().setAccessibleName(gabung(nama, c.distance, rujukan, operasi));
        return kartu;
    }

    private static String potong(Graphics2D g, String teks, int lebar) {
        if (g.getFontMetrics().stringWidth(teks) <= lebar) return teks;
        int akhir = teks.length();
        while (akhir > 0 && g.getFontMetrics().stringWidth(teks.substring(0, akhir) + "…") > lebar) akhir--;
        return akhir == 0 ? "" : teks.substring(0, akhir) + "…";
    }

    private static String gabung(String... bagian) {
        List<String> teks = new ArrayList<>();
        for (String s : bagian) if (!s.isEmpty()) teks.add(s);
        return String.join("  ·  ", teks);
    }

    private static String or(String s, String fallback) { return s.isEmpty() ? fallback : s; }

    private static JLabel teks(String isi, int ukuran, Color warna) {
        JLabel teks = new JLabel(isi);
        teks.putClientProperty("html.disable", Boolean.TRUE);
        teks.setFont(new Font("Segoe UI", Font.PLAIN, ukuran));
        teks.setForeground(warna);
        return teks;
    }
}
