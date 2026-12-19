package fungsi;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableColumnModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;

/**
 * Status frozen kanan dan penanda kiri Registrasi Awal. Tidak menggeser indeks
 * kolom lama: 26 adalah jam jadwal dari query daftar, hanya untuk keperluan UI.
 * Semua render memakai data model; tidak mengakses database atau mengubahnya.
 */
public final class RegFrozenColumns extends JPanel {
    private static final long serialVersionUID = 1L;
    public static final int KOLOM_JADWAL = 26;
    private static final Color NORMAL = Color.WHITE;
    private static final Color SELANG = new Color(249, 250, 252);
    private static final Color PILIH = new Color(226, 240, 254);
    private static final Color TEKS = new Color(45, 52, 60);
    private static final Color GRID = new Color(235, 237, 240);
    private static final Color HIJAU = new Color(218, 243, 222);
    private static final Color TEKS_HIJAU = new Color(37, 109, 61);
    private static final Color ABU = new Color(234, 238, 243);
    private static final Color TEKS_ABU = new Color(75, 86, 99);
    private static final Color KUNING = new Color(255, 239, 173);
    private static final Color COKLAT = new Color(126, 88, 7);

    private final JTable utama;
    private final JTable frozen;
    private final JScrollPane scrollFrozen;
    private final JComponent gutter;
    private final TableColumn kolomStatus;
    private final JPanel sisiKanan;
    private final Timer timerJadwal;
    private boolean sedangCentang;
    private boolean modelBerubah;
    private boolean sinkronTerjadwal;
    private boolean ukuranTerjadwal;

    public RegFrozenColumns(JTable utama, JScrollPane scroll, Runnable saatDipilih) {
        super(new BorderLayout());
        this.utama = utama;
        setBackground(NORMAL);
        utama.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        utama.getTableHeader().setReorderingAllowed(false);
        utama.setSelectionBackground(PILIH);
        utama.setSelectionForeground(TEKS);
        utama.setRowHeight(Math.max(30, utama.getRowHeight()));
        int view = utama.convertColumnIndexToView(KOLOM_JADWAL);
        if (view >= 0) aturLebar(utama.getColumnModel().getColumn(view), 0);
        // Umur + ikon kanan tetap terbaca pada lebar awal; lebar manual user dihormati.
        TableColumn umur = utama.getColumnModel().getColumn(utama.convertColumnIndexToView(10));
        umur.setPreferredWidth(Math.max(90, umur.getPreferredWidth()));

        DefaultTableColumnModel columns = new DefaultTableColumnModel();
        kolomStatus = new TableColumn(KOLOM_JADWAL);
        kolomStatus.setHeaderValue("Status");
        kolomStatus.setCellRenderer(new BadgeRenderer());
        columns.addColumn(kolomStatus);
        frozen = new FrozenTable(utama, columns);
        frozen.setName("tbRegistrasiStatusRSAJ");
        frozen.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        frozen.setFont(utama.getFont());
        frozen.setRowHeight(utama.getRowHeight());
        frozen.setRowMargin(utama.getRowMargin());
        frozen.setBackground(NORMAL);
        frozen.setGridColor(GRID);
        frozen.setSelectionBackground(PILIH);
        frozen.setSelectionForeground(TEKS);
        frozen.setFocusable(false);
        frozen.setComponentPopupMenu(utama.getComponentPopupMenu());
        frozen.getTableHeader().setReorderingAllowed(false);
        frozen.getTableHeader().setResizingAllowed(false);
        frozen.getTableHeader().setFont(utama.getTableHeader().getFont());
        frozen.getTableHeader().setBackground(utama.getTableHeader().getBackground());
        frozen.getTableHeader().setForeground(utama.getTableHeader().getForeground());
        frozen.getTableHeader().setDefaultRenderer(utama.getTableHeader().getDefaultRenderer());

        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setColumnHeaderView(utama.getTableHeader());
        scroll.getViewport().setBackground(NORMAL);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_ALWAYS);
        scrollFrozen = new JScrollPane(frozen, JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollFrozen.setBorder(BorderFactory.createEmptyBorder());
        scrollFrozen.setColumnHeaderView(frozen.getTableHeader());
        scrollFrozen.getViewport().setBackground(NORMAL);
        scrollFrozen.getVerticalScrollBar().setModel(scroll.getVerticalScrollBar().getModel());
        scrollFrozen.getVerticalScrollBar().setUnitIncrement(utama.getRowHeight());
        scroll.setWheelScrollingEnabled(false);
        scroll.addMouseWheelListener(e -> {
            if (e.isShiftDown()) {
                JScrollBar bar = scroll.getHorizontalScrollBar();
                int direction = e.getPreciseWheelRotation() >= 0 ? 1 : -1;
                double delta = e.getPreciseWheelRotation() * (e.getScrollType() == MouseWheelEvent.WHEEL_UNIT_SCROLL
                        ? e.getScrollAmount() * bar.getUnitIncrement(direction) : bar.getBlockIncrement(direction));
                bar.setValue(bar.getValue() + (int) Math.round(delta));
            } else {
                Point p = SwingUtilities.convertPoint(scroll, e.getPoint(), scrollFrozen);
                scrollFrozen.dispatchEvent(new MouseWheelEvent(scrollFrozen, e.getID(), e.getWhen(),
                        e.getModifiersEx(), p.x, p.y, e.getXOnScreen(), e.getYOnScreen(),
                        e.getClickCount(), e.isPopupTrigger(), e.getScrollType(), e.getScrollAmount(),
                        e.getWheelRotation(), e.getPreciseWheelRotation()));
            }
            e.consume();
        });

        sisiKanan = new JPanel(new BorderLayout());
        sisiKanan.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, GRID));
        JPanel ruangScrollbar = new JPanel();
        ruangScrollbar.setBackground(new Color(245, 247, 250));
        ruangScrollbar.setPreferredSize(new Dimension(0, scroll.getHorizontalScrollBar().getPreferredSize().height));
        sisiKanan.add(scrollFrozen, BorderLayout.CENTER);
        sisiKanan.add(ruangScrollbar, BorderLayout.SOUTH);

        gutter = new StatusGutter();
        scroll.setRowHeaderView(gutter);
        JPanel sudut = new JPanel();
        sudut.setBackground(utama.getTableHeader().getBackground());
        scroll.setCorner(JScrollPane.UPPER_LEFT_CORNER, sudut);
        gutter.setComponentPopupMenu(utama.getComponentPopupMenu());
        gutter.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                pilih(utama.rowAtPoint(new Point(0, e.getY())), saatDipilih);
            }
        });
        frozen.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                pilih(frozen.rowAtPoint(e.getPoint()), saatDipilih);
            }
        });
        add(scroll, BorderLayout.CENTER);
        add(sisiKanan, BorderLayout.EAST);
        utama.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                if (modelBerubah) jadwalkanCentang(); else sinkronCentang();
            }
            frozen.repaint(); gutter.repaint();
        });
        utama.getModel().addTableModelListener(e -> {
            if (sedangCentang) return;
            // Tunda pada insert/delete: jangan mencentang pasien berikutnya di
            // tengah loop hapus/cetak lama yang sedang memproses kolom P.
            if (e.getType() != TableModelEvent.UPDATE || e.getFirstRow() == TableModelEvent.HEADER_ROW) {
                modelBerubah = true;
            }
            jadwalkanCentang();
            frozen.revalidate(); frozen.repaint(); gutter.revalidate(); gutter.repaint();
        });
        ikutiSorter();
        utama.addPropertyChangeListener("rowSorter", e -> ikutiSorter());
        utama.addPropertyChangeListener("rowHeight", e -> {
            frozen.setRowHeight(utama.getRowHeight());
            scrollFrozen.getVerticalScrollBar().setUnitIncrement(utama.getRowHeight());
            gutter.revalidate(); gutter.repaint();
        });
        utama.addPropertyChangeListener("font", e -> {
            frozen.setFont(utama.getFont()); jadwalkanUkuran(); gutter.revalidate();
        });
        utama.getTableHeader().addPropertyChangeListener("preferredSize", e -> jadwalkanUkuran());
        timerJadwal = new Timer(30000, e -> { frozen.repaint(); gutter.repaint(); });
        timerJadwal.setCoalesce(true);
        // Timer hanya hidup saat panel tampil, tidak menambah request ke server.
        addHierarchyListener(e -> {
            if (isShowing()) timerJadwal.start(); else timerJadwal.stop();
        });
        sesuaikanUkuran();
        jadwalkanCentang();
    }

    private javax.swing.RowSorter<?> sorter;
    private final javax.swing.event.RowSorterListener listenerSorter = e -> refreshUrutan();

    private void refreshUrutan() {
        jadwalkanCentang(); frozen.revalidate(); frozen.repaint(); gutter.revalidate(); gutter.repaint();
    }

    private void ikutiSorter() {
        if (sorter != null) sorter.removeRowSorterListener(listenerSorter);
        sorter = utama.getRowSorter();
        if (sorter != null) sorter.addRowSorterListener(listenerSorter);
        jadwalkanCentang();
    }

    private void pilih(int row, Runnable callback) {
        if (row < 0 || row >= utama.getRowCount()) return;
        utama.setRowSelectionInterval(row, row);
        sinkronCentang();
        utama.requestFocusInWindow();
        if (callback != null) callback.run();
    }

    private void jadwalkanCentang() {
        if (sinkronTerjadwal) return;
        sinkronTerjadwal = true;
        SwingUtilities.invokeLater(() -> {
            sinkronTerjadwal = false; modelBerubah = false; sinkronCentang();
        });
    }

    /** P adalah cerminan seleksi tunggal, termasuk setelah sort/filter/refresh. */
    public void sinkronCentang() {
        if (sedangCentang || modelBerubah) return;
        sedangCentang = true;
        try {
            int row = utama.getSelectedRow();
            int selected = row >= 0 && row < utama.getRowCount() ? utama.convertRowIndexToModel(row) : -1;
            for (int modelRow = 0; modelRow < utama.getModel().getRowCount(); modelRow++) {
                boolean checked = modelRow == selected;
                if (!Boolean.valueOf(checked).equals(utama.getModel().getValueAt(modelRow, 0))) {
                    utama.getModel().setValueAt(checked, modelRow, 0);
                }
            }
        } finally { sedangCentang = false; }
    }

    public JTable getFrozenTable() { return frozen; }
    public JScrollPane getFrozenScrollPane() { return scrollFrozen; }

    private void jadwalkanUkuran() {
        if (ukuranTerjadwal) return;
        ukuranTerjadwal = true;
        SwingUtilities.invokeLater(() -> { ukuranTerjadwal = false; sesuaikanUkuran(); });
    }

    private void sesuaikanUkuran() {
        FontMetrics fm = frozen.getFontMetrics(frozen.getFont());
        int width = 12 + 8;
        for (String text : new String[]{"Jadwal", "Finger", "SEP"}) width += fm.stringWidth(text) + 32;
        aturLebar(kolomStatus, width);
        frozen.getTableHeader().setPreferredSize(new Dimension(width, utama.getTableHeader().getPreferredSize().height));
        sisiKanan.setPreferredSize(new Dimension(width + 1 + scrollFrozen.getVerticalScrollBar().getPreferredSize().width, 0));
        revalidate(); repaint();
    }

    private static void aturLebar(TableColumn column, int width) {
        column.setMinWidth(width); column.setMaxWidth(width); column.setPreferredWidth(width); column.setWidth(width);
    }

    private static String nilai(JTable table, int row, int column) {
        if (row < 0 || row >= table.getRowCount() || column >= table.getModel().getColumnCount()) return "";
        Object value = table.getModel().getValueAt(table.convertRowIndexToModel(row), column);
        return value == null ? "" : value.toString().trim();
    }

    static boolean bpjs(JTable table, int row) { return "BPJ".equalsIgnoreCase(nilai(table, row, 22)); }
    static boolean sudahFinger(JTable table, int row) {
        String finger = nilai(table, row, 25);
        return !finger.isEmpty() && !finger.equals("-") && !finger.equalsIgnoreCase("Belum Sidik Jari");
    }
    static boolean sudahSep(JTable table, int row) {
        String sep = nilai(table, row, 24);
        return !sep.isEmpty() && !sep.equals("-") && !sep.equalsIgnoreCase("SEP Belum Terbit");
    }
    static boolean sudahJadwal(String tanggal, String jam, LocalDateTime now) {
        if (tanggal.isEmpty() || jam.isEmpty()) return false;
        try {
            LocalDateTime mulai = LocalDate.parse(tanggal).atTime(LocalTime.parse(jam));
            return !now.isBefore(mulai.minusMinutes(30));
        } catch (java.time.format.DateTimeParseException ignored) { return false; }
    }
    static Color warnaBulatan(JTable table, int row) {
        if (!bpjs(table, row)) return null;
        if (!sudahFinger(table, row)) return new Color(210, 255, 139);
        if (!sudahSep(table, row)) return new Color(219, 165, 7);
        return null;
    }
    private static Color latar(int row, boolean selected) { return selected ? PILIH : row % 2 == 0 ? NORMAL : SELANG; }

    private static final class FrozenTable extends JTable {
        private JTable sumber;
        FrozenTable(JTable sumber, DefaultTableColumnModel columns) {
            super(sumber.getModel(), columns);
            this.sumber = sumber;
            setAutoCreateColumnsFromModel(false);
            setSelectionModel(sumber.getSelectionModel());
        }
        @Override public boolean isCellEditable(int row, int col) { return false; }
        @Override public int getRowCount() { return sumber == null ? super.getRowCount() : sumber.getRowCount(); }
        @Override public int convertRowIndexToModel(int row) { return sumber == null ? super.convertRowIndexToModel(row) : sumber.convertRowIndexToModel(row); }
        @Override public int convertRowIndexToView(int row) { return sumber == null ? super.convertRowIndexToView(row) : sumber.convertRowIndexToView(row); }
        @Override public void tableChanged(TableModelEvent e) {
            if (sumber == null) super.tableChanged(e);
            else { revalidate(); repaint(); }
        }
    }

    private final class StatusGutter extends JComponent {
        private int diameter() { return Math.max(6, Math.round(utama.getFontMetrics(utama.getFont()).getAscent() * 0.8f)); }
        @Override public Dimension getPreferredSize() { return new Dimension(diameter() + 4, utama.getPreferredSize().height); }
        @Override public String getToolTipText(MouseEvent e) {
            int row = utama.rowAtPoint(new Point(0, e.getY()));
            if (row < 0 || warnaBulatan(utama, row) == null) return null;
            return !sudahFinger(utama, row) ? "Belum Finger / konfirmasi hadir" : "SEP belum terbit";
        }
        StatusGutter() { setToolTipText("Penanda kelengkapan BPJS"); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Rectangle clip = g.getClipBounds();
                g.setColor(NORMAL); g.fillRect(clip.x, clip.y, clip.width, clip.height);
                int first = utama.rowAtPoint(new Point(0, Math.max(0, clip.y)));
                if (first < 0) return;
                int last = utama.rowAtPoint(new Point(0, clip.y + clip.height - 1));
                if (last < 0) last = utama.getRowCount() - 1;
                for (int row = first; row <= last; row++) {
                    Rectangle r = utama.getCellRect(row, 0, true);
                    g.setColor(latar(row, utama.isRowSelected(row))); g.fillRect(0, r.y, getWidth(), r.height);
                    Color color = warnaBulatan(utama, row);
                    if (color != null) {
                        g.setColor(color);
                        int d = Math.min(diameter(), Math.max(1, r.height - 4));
                        g.fillOval((getWidth() - d) / 2, r.y + (r.height - d) / 2, d, d);
                    }
                    g.setColor(NORMAL); g.fillRect(0, r.y + r.height - 1, getWidth(), 1);
                }
            } finally { g.dispose(); }
        }
    }

    private static final class Badge {
        final String text;
        final boolean ready;
        final Color background, foreground;
        Badge(String text, boolean ready, boolean jadwal) {
            this.text = text; this.ready = ready;
            background = ready ? HIJAU : jadwal ? KUNING : ABU;
            foreground = ready ? TEKS_HIJAU : jadwal ? COKLAT : TEKS_ABU;
        }
    }

    private static final class BadgeRenderer extends JPanel implements TableCellRenderer {
        private Badge[] badges = new Badge[0];
        BadgeRenderer() { setOpaque(true); }
        @Override public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focus, int row, int column) {
            boolean jadwal = sudahJadwal(nilai(table, row, 3), nilai(table, row, KOLOM_JADWAL), LocalDateTime.now());
            badges = bpjs(table, row)
                    ? new Badge[]{new Badge("Jadwal", jadwal, true), new Badge("Finger", sudahFinger(table, row), false), new Badge("SEP", sudahSep(table, row), false)}
                    : new Badge[]{new Badge("Jadwal", jadwal, true)};
            setFont(table.getFont()); setBackground(latar(row, selected));
            String jam = nilai(table, row, KOLOM_JADWAL);
            String tooltip = jam.isEmpty() ? "Jadwal: tidak ada jadwal dokter/poli pada tanggal registrasi"
                    : "Jadwal " + nilai(table, row, 3) + " " + jam + (jadwal ? ": sudah masuk waktu pelayanan (mulai 30 menit sebelum praktik)" : ": belum masuk waktu pelayanan");
            if (bpjs(table, row)) {
                String finger = nilai(table, row, 25);
                tooltip += sudahFinger(table, row) ? "; Finger / konfirmasi hadir tercatat: " + finger + " (anak <17 tahun cukup konfirmasi hadir)" : "; Belum Finger / konfirmasi hadir";
                tooltip += sudahSep(table, row) ? "; SEP sudah terbit: " + nilai(table, row, 24) : "; SEP belum terbit";
            }
            setToolTipText(tooltip);
            getAccessibleContext().setAccessibleName(tooltip);
            return this;
        }
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setFont(getFont());
                FontMetrics fm = g.getFontMetrics();
                int height = Math.min(getHeight() - 4, Math.max(20, fm.getHeight() + 4));
                int y = (getHeight() - height) / 2, x = 6;
                for (Badge badge : badges) {
                    int width = fm.stringWidth(badge.text) + 32;
                    g.setColor(badge.background); g.fillRoundRect(x, y, width, height, height, height);
                    g.setColor(badge.foreground);
                    int ix = x + 8, iy = y + (height - 12) / 2;
                    g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    if (badge.ready) {
                        g.drawLine(ix, iy + 6, ix + 4, iy + 10); g.drawLine(ix + 4, iy + 10, ix + 11, iy + 2);
                    } else {
                        g.drawLine(ix + 2, iy + 2, ix + 10, iy + 10); g.drawLine(ix + 10, iy + 2, ix + 2, iy + 10);
                    }
                    g.drawString(badge.text, x + 25, y + (height - fm.getHeight()) / 2 + fm.getAscent());
                    x += width + 4;
                }
            } finally { g.dispose(); }
        }
    }
}
