package bridging;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import javax.swing.AbstractAction;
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
    private static final Color TEXT = new Color(30, 41, 59);
    private static final Color MUTED = new Color(71, 85, 105);
    private static final Color BORDER = new Color(226, 232, 240);
    private static final Color SELECTED = new Color(235, 250, 245);
    private final JTable tabel;
    private final BooleanSupplier dapatMemilih;
    private final IntFunction<String> alamat;
    private final DefaultListModel<Integer> baris = new DefaultListModel<>();
    private final JList<Integer> daftar = new JList<>(baris);
    private final Set<Integer> kolom = new HashSet<>();
    private final JLabel pilihan = new JLabel();
    final JScrollPane scroller = new JScrollPane(daftar);

    BPJSRujukanFaskesRalan(JTable tabel, BooleanSupplier dapatMemilih, IntFunction<String> alamat) {
        this.tabel = tabel;
        this.dapatMemilih = dapatMemilih;
        this.alamat = alamat;
        daftar.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        daftar.setFixedCellHeight(109);
        daftar.setBackground(new Color(248, 250, 252));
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
        scroller.setPreferredSize(new Dimension(500, 385));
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
        pilihan.setText("Belum ada faskes dipilih");
        for (int i = 0; i < tabel.getModel().getRowCount(); i++) {
            if (dipilih(i)) {
                pilihan.setText("Faskes dipilih   " + teks(i, 3));
                break;
            }
        }
    }

    JPanel ringkasan() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        pilihan.setForeground(new Color(5, 119, 91));
        javax.swing.JButton lepas = new javax.swing.JButton("Lepas pilihan");
        lepas.addActionListener(e -> {
            if (!dapatMemilih.getAsBoolean()) return;
            tabel.clearSelection();
            for (int row = 0; row < tabel.getModel().getRowCount(); row++) {
                if (dipilih(row)) tabel.getModel().setValueAt(Boolean.FALSE, row, 0);
            }
        });
        panel.setOpaque(false);
        panel.add(pilihan, BorderLayout.CENTER);
        panel.add(lepas, BorderLayout.EAST);
        return panel;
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
        JPanel kartu = new JPanel(new BorderLayout());
        kartu.setBackground(terpilih ? SELECTED : Color.WHITE);
        kartu.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(terpilih || (fokus && keyboard) ? new Color(52, 152, 125) : BORDER),
                BorderFactory.createEmptyBorder(5, 11, 5, 11)));
        JPanel utama = new JPanel(new BorderLayout(8, 0));
        utama.setOpaque(false);
        JLabel nama = new JLabel();
        nama.putClientProperty("html.disable", Boolean.TRUE);
        nama.setText(teks(row, 3));
        nama.setFont(new Font("Segoe UI", Font.BOLD, 13));
        nama.setForeground(TEXT);
        utama.add(nama, BorderLayout.CENTER);
        JPanel aksi = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        aksi.setOpaque(false);
        if (kolom.contains(7)) tambahBadge(aksi, teks(row, 7), SELECTED, new Color(5, 105, 80));
        tambahBadge(aksi, terpilih ? "Dipilih" : "Pilih faskes", new Color(241, 245, 249), TEXT);
        utama.add(aksi, BorderLayout.EAST);
        String alamatFaskes = alamat.apply(row);
        JLabel lokasi = new JLabel();
        lokasi.putClientProperty("html.disable", Boolean.TRUE);
        lokasi.setText(alamatFaskes.isEmpty() ? teks(row, 6) : alamatFaskes);
        lokasi.setToolTipText(lokasi.getText());
        lokasi.setForeground(MUTED);
        lokasi.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        JPanel judul = new JPanel(new BorderLayout(0, 3));
        judul.setOpaque(false);
        judul.add(utama, BorderLayout.NORTH);
        judul.add(lokasi, BorderLayout.CENTER);
        kartu.add(judul, BorderLayout.NORTH);

        JPanel detail = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 4));
        detail.setOpaque(false);
        if (kolom.contains(6)) tambahBadge(detail, teks(row, 6), new Color(241, 245, 249), MUTED);
        if (kolom.contains(4)) tambahBadge(detail, berlabel("Kelas ", teks(row, 4)), new Color(245, 239, 254), new Color(99, 54, 161));
        if (kolom.contains(5)) tambahBadge(detail, teks(row, 5), new Color(235, 231, 255), new Color(69, 52, 172));
        if (!teks(row, 1).isEmpty()) tambahBadge(detail, "SATUSEHAT", new Color(225, 242, 250), new Color(7, 100, 132));
        if (kolom.contains(2)) tambahBadge(detail, berlabel("BPJS ", teks(row, 2)), new Color(254, 240, 221), new Color(143, 81, 18));
        if (kolom.contains(8)) tambahBadge(detail, berlabel("Kapasitas ", teks(row, 8)), SELECTED, new Color(5, 105, 80));
        if (kolom.contains(9)) tambahBadge(detail, berlabel("Beban ", persen(teks(row, 9))), new Color(255, 238, 234), new Color(168, 57, 43));
        kartu.add(detail, BorderLayout.CENTER);
        if (kolom.contains(10)) {
            JLabel jadwal = new JLabel(berlabel("Jadwal  ", teks(row, 10)));
            jadwal.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            jadwal.setForeground(MUTED);
            kartu.add(jadwal, BorderLayout.SOUTH);
        }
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
        if (text.isEmpty()) return;
        JLabel badge = new JLabel();
        badge.putClientProperty("html.disable", Boolean.TRUE);
        badge.setText(text);
        badge.setOpaque(true);
        badge.setBackground(background);
        badge.setForeground(foreground);
        badge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        badge.setBorder(BorderFactory.createEmptyBorder(3, 7, 3, 7));
        panel.add(badge);
    }
}
