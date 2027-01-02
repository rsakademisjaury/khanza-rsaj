package bridging;

import static bridging.BPJSRujukanTampilanRalan.*;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.CardLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JToggleButton;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.TableColumnModelEvent;
import javax.swing.event.TableColumnModelListener;

final class BPJSRujukanFaskesRalan {
    private static final Color SELECTED = new Color(246, 248, 251);
    private static final Color SELECTED_LINE = BLUE;
    private static final Color VIOLET = new Color(74,57,136);
    private static final Color VIOLET_PALE = new Color(236,230,252);
    private static final Color GOLD = Color.decode("#835218");
    private static final Color GOLD_PALE = Color.decode("#fcf2df");
    private final JTable tabel;
    private final BooleanSupplier dapatMemilih;
    private final IntFunction<String> alamat;
    private final DefaultListModel<Integer> baris = new DefaultListModel<>();
    private final JList<Integer> daftar = new JList<>(baris);
    private final Set<Integer> kolom = new HashSet<>();
    private final JLabel pilihan = label("", 14, true, INK);
    private final JPanel panelPilihan = kotak(Color.decode("#f0f7fd"), LINE, 10, 8);
    private final JLabel kosong = label("", 13, false, MUTED);
    private final JPanel hasil = bening(new CardLayout());
    final JScrollPane scroller = new JScrollPane(daftar);

    BPJSRujukanFaskesRalan(JTable tabel, BooleanSupplier dapatMemilih, IntFunction<String> alamat) {
        this.tabel = tabel;
        this.dapatMemilih = dapatMemilih;
        this.alamat = alamat;
        daftar.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        daftar.setFixedCellHeight(119);
        daftar.setBackground(Color.WHITE);
        daftar.setCellRenderer(this::buatKartu);
        daftar.getAccessibleContext().setAccessibleName("Daftar kartu faskes tujuan");
        daftar.setToolTipText("Klik kartu atau tekan Enter untuk memilih faskes tujuan.");
        daftar.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int index = daftar.locationToIndex(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && index >= 0
                        && daftar.getCellBounds(index, index).contains(e.getPoint())) pilih(index);
            }
        });
        daftar.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "pilih");
        daftar.getActionMap().put("pilih", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                pilih(daftar.getSelectedIndex());
            }
        });
        scroller.setPreferredSize(new Dimension(500, 400));
        scroller.setBorder(null);
        scroller.getViewport().setBackground(Color.WHITE);
        scrollRalan(scroller);
        tabel.getModel().addTableModelListener(e -> SwingUtilities.invokeLater(this::perbarui));
        tabel.getRowSorter().addRowSorterListener(e -> SwingUtilities.invokeLater(this::perbarui));
        tabel.getColumnModel().addColumnModelListener(new TableColumnModelListener() {
            @Override public void columnAdded(TableColumnModelEvent e) { bacaKolom(); }
            @Override public void columnRemoved(TableColumnModelEvent e) { bacaKolom(); }
            @Override public void columnMoved(TableColumnModelEvent e) { }
            @Override public void columnMarginChanged(javax.swing.event.ChangeEvent e) { }
            @Override public void columnSelectionChanged(javax.swing.event.ListSelectionEvent e) { }
        });
        bacaKolom();
        perbarui();
    }

    private void bacaKolom() {
        kolom.clear();
        Collections.list(tabel.getColumnModel().getColumns()).forEach(c -> kolom.add(c.getModelIndex()));
        daftar.repaint();
    }

    void perbarui() {
        Integer fokus = daftar.getSelectedValue();
        int posisi = scroller.getVerticalScrollBar().getValue();
        boolean berubah = tabel.getRowCount() != baris.size();
        for (int i = 0; i < tabel.getRowCount() && !berubah; i++) {
            berubah = baris.get(i) != tabel.convertRowIndexToModel(i);
        }
        if (berubah) {
            baris.clear();
            for (int i = 0; i < tabel.getRowCount(); i++) baris.addElement(tabel.convertRowIndexToModel(i));
            if (fokus != null) daftar.setSelectedValue(fokus, false);
            scroller.getVerticalScrollBar().setValue(posisi);
        }
        daftar.repaint();
        pilihan.setText("");
        panelPilihan.setVisible(false);
        kosong.setText(tabel.getModel().getRowCount() > 0
                ? "Tidak ada faskes yang cocok dengan pencarian."
                : "Klik Cari Faskes untuk memuat kandidat dari BPJS.");
        kosong.setVisible(baris.isEmpty());
        hasil.setVisible(!baris.isEmpty());
        for (int i = 0; i < tabel.getModel().getRowCount(); i++) {
            if (dipilih(i)) {
                pilihan.setText(teks(i, 3));
                panelPilihan.setVisible(true);
                break;
            }
        }
    }

    JPanel panel(JComponent search, JComponent aturKolom, JLabel jumlah,
            JButton cari, JScrollPane table) {
        JToggleButton card = new JToggleButton("Kartu", true);
        JToggleButton rows = new JToggleButton("Tabel");
        gayaTombol(card, Ikon.DAFTAR, false, true, 31);
        gayaTombol(rows, Ikon.TABEL, false, true, 31);
        if (aturKolom instanceof javax.swing.AbstractButton) {
            javax.swing.AbstractButton b = (javax.swing.AbstractButton) aturKolom;
            gayaTombol(b, Ikon.FILTER, false, false, 40);
            b.setText("");
            b.getAccessibleContext().setAccessibleName("Atur kolom faskes");
        }
        JPanel tools = bening(new BorderLayout(8, 0));
        tools.add(search, BorderLayout.CENTER);
        tools.add(alur(FlowLayout.RIGHT, 6, segmen(card, rows), aturKolom), BorderLayout.EAST);
        CardLayout mode = (CardLayout) hasil.getLayout();
        hasil.add(scroller, "kartu");
        hasil.add(table, "tabel");
        card.addActionListener(e -> mode.show(hasil, "kartu"));
        rows.addActionListener(e -> mode.show(hasil, "tabel"));
        kosong.setBorder(BorderFactory.createEmptyBorder(12, 10, 12, 10));
        kosong.setHorizontalAlignment(JLabel.CENTER);
        gayaTombol(cari, Ikon.CARI, true, false, 38);
        return kartu("Faskes Tujuan", "Pilih satu fasilitas kesehatan tujuan.", Ikon.RS,
                alur(FlowLayout.RIGHT, 8, jumlah, cari), susun(10, ringkasan(), tools, kosong, hasil));
    }

    JPanel ringkasan() {
        JButton lepas = tombol("Lepas pilihan", Ikon.TUTUP, false, false, 32);
        lepas.addActionListener(e -> {
            if (!dapatMemilih.getAsBoolean()) return;
            tabel.clearSelection();
            for (int row = 0; row < tabel.getModel().getRowCount(); row++) {
                if (dipilih(row)) tabel.getModel().setValueAt(Boolean.FALSE, row, 0);
            }
        });
        JPanel content = bening(new BorderLayout(8, 0));
        content.add(alur(FlowLayout.LEFT, 8, badge("Faskes dipilih", PALE, DEEP), pilihan), BorderLayout.CENTER);
        content.add(lepas, BorderLayout.EAST);
        panelPilihan.add(content, BorderLayout.CENTER);
        return panelPilihan;
    }

    private void pilih(int index) {
        if (!dapatMemilih.getAsBoolean() || index < 0 || index >= baris.size()) return;
        int row = baris.get(index);
        if (row >= tabel.getModel().getRowCount()) return;
        tabel.clearSelection();
        tabel.getModel().setValueAt(Boolean.TRUE, row, 0);
    }

    private boolean dipilih(int row) { return Boolean.TRUE.equals(tabel.getModel().getValueAt(row, 0)); }

    private Component buatKartu(JList<? extends Integer> list, Integer row, int index, boolean fokus, boolean keyboard) {
        JPanel luar = new JPanel(new BorderLayout());
        luar.setOpaque(false);
        luar.setBorder(BorderFactory.createEmptyBorder(3, 1, 3, 1));
        if (row == null || row >= tabel.getModel().getRowCount()) return luar;

        boolean terpilih = dipilih(row);
        JPanel kartu = kotak(terpilih ? SELECTED : Color.WHITE,
                terpilih || (fokus && keyboard) ? SELECTED_LINE : LINE, 12, 0);
        kartu.setBorder(BorderFactory.createEmptyBorder(9, 16, 9, 16));
        JPanel utama = bening(new BorderLayout(8, 0));
        JLabel nama = label(teks(row, 3), 15, true, INK);
        utama.add(nama, BorderLayout.CENTER);
        JPanel aksi = alur(FlowLayout.RIGHT, 7);
        if (kolom.contains(7)) tambahBadge(aksi, teks(row, 7), GREEN_PALE, GREEN);
        tambahBadge(aksi, terpilih ? "Dipilih" : "Pilih faskes", terpilih ? PALE : FIELD, DEEP);
        utama.add(aksi, BorderLayout.EAST);
        JPanel metadata = alur(FlowLayout.LEFT, 5);
        String alamatFaskes = alamat.apply(row);
        JLabel lokasi = label(alamatFaskes.isEmpty() ? teks(row, 6) : alamatFaskes, 12, false, MUTED);
        lokasi.setIcon(ikon(Ikon.RS, MUTED, 13));
        lokasi.setIconTextGap(5);
        if (kolom.contains(4)) tambahBadge(metadata, berlabel("Kelas ", teks(row, 4)), FIELD, MUTED);
        if (kolom.contains(5)) tambahBadge(metadata, berlabel("Strata ", teks(row, 5)), VIOLET_PALE, VIOLET);
        if (!teks(row, 1).isEmpty()) tambahBadge(metadata, "SATUSEHAT", new Color(221,244,250), new Color(13,91,117));
        if (kolom.contains(2)) tambahBadge(metadata, berlabel("BPJS ", teks(row, 2)), new Color(255,237,222), new Color(135,67,38));
        if (kolom.contains(8)) tambahBadge(metadata, berlabel("Kapasitas ", teks(row, 8)), GREEN_PALE, GREEN);
        if (kolom.contains(9)) tambahBadge(metadata, berlabel("Beban ", persen(teks(row, 9))), GOLD_PALE, GOLD);
        JLabel jadwal = label(kolom.contains(10) ? berlabel("Jadwal  ", teks(row, 10)) : "", 12, false, MUTED);
        if (!jadwal.getText().isEmpty()) jadwal.setIcon(ikon(Ikon.DOKUMEN, BLUE, 13));
        kartu.add(susun(3, utama, lokasi, metadata, jadwal), BorderLayout.CENTER);
        luar.add(kartu, BorderLayout.CENTER);
        return luar;
    }

    private String teks(int row, int col) {
        Object value = tabel.getModel().getValueAt(row, col);
        String s = value == null ? "" : value.toString().trim();
        return "null".equalsIgnoreCase(s) || "—".equals(s) ? "" : s;
    }

    private static String persen(String s) {
        return s.isEmpty() || s.endsWith("%") ? s : s + "%";
    }

    private static String berlabel(String label, String nilai) {
        return nilai.isEmpty() ? "" : label + nilai;
    }

    private static void tambahBadge(JPanel panel, String text, Color background, Color foreground) {
        if (!text.isEmpty()) panel.add(badge(text, background, foreground));
    }
}
