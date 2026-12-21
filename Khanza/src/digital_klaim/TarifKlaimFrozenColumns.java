package digital_klaim;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.event.RowSorterListener;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableColumnModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;

/** Kolom tarif tetap di kanan, tanpa menyisipkan/menggeser indeks model asli. */
final class TarifKlaimFrozenColumns extends JPanel {
    static final int KOLOM_SEP = 6;
    private final JTable utama;
    private final JTable frozen;
    private final JScrollPane scrollFrozen;
    private final JPanel sisi;
    private final TableColumn column;
    private final Font badgeFont;
    private Map<String, Tarif> tarif = Collections.emptyMap();
    private javax.swing.RowSorter<?> observedSorter;
    private final RowSorterListener sorterListener = e -> refresh();

    static final class Tarif {
        final String rs;
        final String inacbg;
        final String selisih;
        final int arah;
        final BigDecimal rsAmount, inacbgAmount;
        final String rsInfo, inacbgInfo;
        Tarif(String rs, String inacbg) {
            this(parseAmount(rs), parseAmount(inacbg), "Snapshot finalisasi", "Snapshot finalisasi");
        }
        private Tarif(BigDecimal a, BigDecimal b, String rsInfo, String inacbgInfo) {
            this.rsAmount = a; this.inacbgAmount = b;
            this.rsInfo = rsInfo; this.inacbgInfo = inacbgInfo;
            this.rs = formatAmount(a);
            this.inacbg = formatAmount(b);
            BigDecimal delta = a == null || b == null ? null : b.subtract(a);
            this.arah = delta == null ? 0 : delta.signum();
            this.selisih = delta == null ? "—" : (arah > 0 ? "+" : "") + nominal(formatAmount(delta));
        }
        Tarif with(BigDecimal rs, BigDecimal ina, String rsInfo, String inaInfo) {
            return new Tarif(rs == null ? rsAmount : rs, ina == null ? inacbgAmount : ina, rsInfo, inaInfo);
        }
    }

    TarifKlaimFrozenColumns(JTable utama, JScrollPane scrollUtama) {
        super(new BorderLayout());
        this.utama = utama;
        badgeFont = new Font("Segoe UI", Font.PLAIN, Math.max(11, utama.getFont().getSize()));
        utama.setRowHeight(Math.max(30, utama.getRowHeight()));
        DefaultTableColumnModel columns = new DefaultTableColumnModel();
        column = new TableColumn(KOLOM_SEP, 205);
        column.setHeaderValue("Tarif");
        column.setCellRenderer(new TarifRenderer());
        columns.addColumn(column);
        frozen = new FrozenTable(utama, columns);
        frozen.setName("tbTarifKlaimRanapFrozen");
        frozen.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        frozen.setFont(utama.getFont());
        frozen.setRowHeight(utama.getRowHeight());
        frozen.setRowMargin(utama.getRowMargin());
        frozen.setGridColor(utama.getGridColor());
        frozen.setSelectionBackground(utama.getSelectionBackground());
        frozen.setFocusable(false);
        frozen.setToolTipText("Biru: tarif RS; hijau: tarif INA-CBG; ketiga: selisih INA-CBG - tarif RS");
        frozen.setComponentPopupMenu(utama.getComponentPopupMenu());
        frozen.getTableHeader().setReorderingAllowed(false);
        frozen.getTableHeader().setResizingAllowed(false);
        frozen.getTableHeader().setFont(utama.getTableHeader().getFont());
        frozen.getTableHeader().setBackground(utama.getTableHeader().getBackground());
        frozen.getTableHeader().setForeground(utama.getTableHeader().getForeground());
        frozen.getTableHeader().setDefaultRenderer(utama.getTableHeader().getDefaultRenderer());
        frozen.getTableHeader().setToolTipText("Biru: tarif RS; hijau: tarif INA-CBG; ketiga: selisih INA-CBG - tarif RS");

        scrollUtama.setBorder(BorderFactory.createEmptyBorder());
        scrollUtama.setColumnHeaderView(utama.getTableHeader());
        scrollUtama.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        scrollUtama.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_ALWAYS);
        scrollFrozen = new JScrollPane(frozen, JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollFrozen.setBorder(BorderFactory.createEmptyBorder());
        scrollFrozen.setColumnHeaderView(frozen.getTableHeader());
        scrollFrozen.getVerticalScrollBar().setModel(scrollUtama.getVerticalScrollBar().getModel());
        scrollFrozen.getVerticalScrollBar().setUnitIncrement(utama.getRowHeight());
        scrollFrozen.getViewport().setBackground(utama.getBackground());
        // Samakan posisi header dan footer kedua viewport.
        int headerHeight = Math.max(utama.getTableHeader().getPreferredSize().height,
                frozen.getTableHeader().getPreferredSize().height);
        utama.getTableHeader().setPreferredSize(new Dimension(0, headerHeight));
        frozen.getTableHeader().setPreferredSize(new Dimension(0, headerHeight));
        sisi = new JPanel(new BorderLayout());
        sisi.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, new Color(203, 213, 225)));
        sisi.add(scrollFrozen, BorderLayout.CENTER);
        JPanel footer = new JPanel();
        footer.setPreferredSize(new Dimension(0,
                scrollUtama.getHorizontalScrollBar().getPreferredSize().height));
        sisi.add(footer, BorderLayout.SOUTH);
        add(scrollUtama, BorderLayout.CENTER);
        // JTabbedPane menyembunyikan komponen tab yang belum aktif. Saat Scroll1
        // dipindahkan ke panel ini, flag visible=false tetap terbawa. Pulihkan
        // komponen anak; yang mengikuti tab aktif selanjutnya hanya panel pembungkus.
        scrollUtama.setVisible(true);
        add(sisi, BorderLayout.EAST);

        scrollUtama.setWheelScrollingEnabled(false);
        scrollUtama.addMouseWheelListener(e -> {
            if (e.isShiftDown()) {
                javax.swing.JScrollBar bar = scrollUtama.getHorizontalScrollBar();
                int direction = e.getPreciseWheelRotation() >= 0 ? 1 : -1;
                double delta = e.getPreciseWheelRotation() *
                        (e.getScrollType() == MouseWheelEvent.WHEEL_UNIT_SCROLL
                        ? e.getScrollAmount() * bar.getUnitIncrement(direction)
                        : bar.getBlockIncrement(direction));
                bar.setValue(bar.getValue() + (int) Math.round(delta));
            } else {
                Point p = SwingUtilities.convertPoint(scrollUtama, e.getPoint(), scrollFrozen);
                scrollFrozen.dispatchEvent(new MouseWheelEvent(scrollFrozen, e.getID(), e.getWhen(),
                        e.getModifiersEx(), p.x, p.y, e.getXOnScreen(), e.getYOnScreen(),
                        e.getClickCount(), e.isPopupTrigger(), e.getScrollType(), e.getScrollAmount(),
                        e.getWheelRotation(), e.getPreciseWheelRotation()));
            }
            e.consume();
        });
        frozen.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                int row = frozen.rowAtPoint(e.getPoint());
                if (row < 0) return;
                utama.setRowSelectionInterval(row, row);
                utama.requestFocusInWindow();
            }
        });
        utama.getSelectionModel().addListSelectionListener(e -> frozen.repaint());
        utama.addPropertyChangeListener("selectionModel", e ->
                frozen.setSelectionModel(utama.getSelectionModel()));
        utama.addPropertyChangeListener("rowSorter", e -> followSorter());
        utama.addPropertyChangeListener("rowHeight", e -> {
            frozen.setRowHeight(utama.getRowHeight());
            scrollFrozen.getVerticalScrollBar().setUnitIncrement(utama.getRowHeight());
        });
        followSorter();
        setTarif(Collections.<String, Tarif>emptyMap());
    }

    void setTarif(Map<String, Tarif> data) {
        tarif = data == null ? Collections.<String, Tarif>emptyMap() : data;
        int longest = utama.getFontMetrics(badgeFont).stringWidth("—");
        java.awt.FontMetrics fm = utama.getFontMetrics(badgeFont);
        for (Tarif value : tarif.values()) {
            longest = Math.max(longest, fm.stringWidth(nominal(value.rs)));
            longest = Math.max(longest, fm.stringWidth(nominal(value.inacbg)));
            longest = Math.max(longest, fm.stringWidth(value.selisih));
        }
        // 14 px padding + 16 px ikon + 5 px jarak ikon per badge;
        // 10 px luar, 12 px antarbadge, 1 px margin kolom.
        int width = (longest + 35) * 3 + 23;
        column.setPreferredWidth(width);
        column.setWidth(width);
        sisi.setPreferredSize(new Dimension(width + 1
                + scrollFrozen.getVerticalScrollBar().getPreferredSize().width, 0));
        refresh();
    }

    private void followSorter() {
        if (observedSorter != null) observedSorter.removeRowSorterListener(sorterListener);
        observedSorter = utama.getRowSorter();
        if (observedSorter != null) observedSorter.addRowSorterListener(sorterListener);
        refresh();
    }

    private void refresh() {
        if (frozen != null) { frozen.revalidate(); frozen.repaint(); }
        revalidate(); repaint();
    }

    static String formatRupiah(String source) { return formatAmount(parseAmount(source)); }

    private static BigDecimal parseAmount(String source) {
        if (source == null || source.trim().isEmpty() || "-".equals(source.trim())) return null;
        String value = source.trim().replace("Rp", "").replace("\u00a0", "").replace(" ", "");
        // Nilai JDBC/E-Klaim memakai titik desimal. Jangan hilangkan titik tersebut.
        if (value.indexOf(',') >= 0) value = value.replace(".", "").replace(',', '.');
        else if (value.indexOf('.') != value.lastIndexOf('.')) value = value.replace(".", "");
        try { return new BigDecimal(value); }
        catch (NumberFormatException ex) { return null; }
    }

    private static String formatAmount(BigDecimal value) {
        if (value == null) return "—";
        DecimalFormat format = new DecimalFormat("#,##0.##",
                new DecimalFormatSymbols(new Locale("id", "ID")));
        return "Rp" + format.format(value);
    }

    private static String nominal(String rupiah) {
        return rupiah.startsWith("Rp") ? rupiah.substring(2) : rupiah;
    }

    private final class FrozenTable extends JTable {
        private JTable source;
        FrozenTable(JTable source, DefaultTableColumnModel columns) {
            super(source.getModel(), columns, source.getSelectionModel());
            this.source = source;
            setAutoCreateColumnsFromModel(false);
        }
        @Override public int getRowCount() {
            return source == null ? super.getRowCount() : source.getRowCount();
        }
        @Override public int convertRowIndexToModel(int row) {
            return source == null ? super.convertRowIndexToModel(row) : source.convertRowIndexToModel(row);
        }
        @Override public int convertRowIndexToView(int row) {
            return source == null ? super.convertRowIndexToView(row) : source.convertRowIndexToView(row);
        }
        @Override public boolean isCellEditable(int row, int col) { return false; }
        @Override public String getToolTipText(MouseEvent event) {
            int row = rowAtPoint(event.getPoint());
            int col = columnAtPoint(event.getPoint());
            if (row < 0 || col < 0) return null;
            // Label di renderer bukan komponen interaktif JTable. Terjemahkan
            // koordinat mouse agar setiap badge mendapat tooltip yang tepat.
            Component renderer = prepareRenderer(getCellRenderer(row, col), row, col);
            if (renderer instanceof TarifRenderer) {
                java.awt.Rectangle cell = getCellRect(row, col, false);
                Component badge = ((TarifRenderer) renderer).getComponentAt(
                        event.getX() - cell.x, event.getY() - cell.y);
                if (badge instanceof javax.swing.JComponent) {
                    String text = ((javax.swing.JComponent) badge).getToolTipText();
                    if (text != null) return text;
                }
                return ((TarifRenderer) renderer).getToolTipText();
            }
            return super.getToolTipText(event);
        }
        @Override public void tableChanged(TableModelEvent event) {
            if (source == null) super.tableChanged(event);
            else { revalidate(); repaint(); }
        }
    }

    private final class TarifRenderer extends JPanel implements TableCellRenderer {
        private final Badge rs = new Badge(new Color(219, 234, 254), new Color(30, 64, 175), 0);
        private final Badge inacbg = new Badge(new Color(220, 252, 231), new Color(22, 101, 52), 1);
        private final Badge delta = new Badge(new Color(229, 231, 235), new Color(75, 85, 99), 4);
        TarifRenderer() {
            setLayout(new java.awt.GridLayout(1, 3, 6, 0));
            setBorder(BorderFactory.createEmptyBorder(4, 5, 4, 5));
            add(rs); add(inacbg); add(delta);
            rs.setFont(badgeFont);
            inacbg.setFont(badgeFont);
            delta.setFont(badgeFont);
            rs.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
            inacbg.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
            delta.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
        }
        @Override public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focus, int row, int col) {
            Tarif values = tarif.get(value == null ? "" : value.toString().trim());
            rs.setText(values == null ? "—" : nominal(values.rs));
            inacbg.setText(values == null ? "—" : nominal(values.inacbg));
            rs.setToolTipText("Tarif RS (biru): " + (values == null ? "—" : values.rs)
                    + (values == null ? "" : "; " + values.rsInfo));
            inacbg.setToolTipText("Tarif INA-CBG (hijau): " + (values == null ? "—" : values.inacbg)
                    + (values == null ? "" : "; " + values.inacbgInfo));
            String selisih = values == null ? "—" : values.selisih;
            delta.setText(selisih);
            int arah = values == null ? 0 : values.arah;
            if ("—".equals(selisih)) delta.style(new Color(229, 231, 235), new Color(75, 85, 99), 5);
            else if (arah < 0) delta.style(new Color(254, 226, 226), new Color(185, 28, 28), 2);
            else if (arah > 0) delta.style(new Color(220, 252, 231), new Color(22, 101, 52), 3);
            else delta.style(new Color(229, 231, 235), new Color(75, 85, 99), 4);
            delta.setToolTipText("Selisih tarif (INA-CBG - tarif RS): " + selisih
                    + ("—".equals(selisih) ? " (tarif belum lengkap)" : arah < 0 ? " (minus)" : arah > 0 ? " (surplus)" : " (seimbang)"));
            setBackground(KlaimUiSupport.rowBackground(utama, row, selected));
            setToolTipText(rs.getToolTipText() + " | " + inacbg.getToolTipText() + " | " + delta.getToolTipText());
            // CellRendererPane dapat mengecat komponen sebelum validasi layout
            // (misalnya saat print/offscreen). Beri ukuran kedua badge secara eksplisit.
            setSize(Math.max(1, table.getColumnModel().getColumn(col).getWidth()
                    - table.getColumnModel().getColumnMargin()),
                    Math.max(1, table.getRowHeight(row) - table.getRowMargin()));
            doLayout();
            return this;
        }
    }

    private static final class Badge extends JLabel {
        private Color fill;
        private int symbol;
        Badge(Color fill, Color text, int symbol) {
            style(fill, text, symbol);
            setFont(new Font("Segoe UI", Font.PLAIN, 11));
            setBorder(BorderFactory.createEmptyBorder(0, 26, 0, 7));
        }
        void style(Color fill, Color text, int symbol) {
            this.fill = fill;
            this.symbol = symbol;
            setForeground(text);
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
            g.translate(8, (getHeight() - 14) / 2);
            g.setColor(getForeground());
            g.setStroke(new java.awt.BasicStroke(1.1f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            if (symbol == 0) {
                g.drawRect(1, 6, 14, 9); g.drawRect(5, 1, 6, 14);
                g.drawLine(8, 3, 8, 7); g.drawLine(6, 5, 10, 5);
                g.drawLine(3, 9, 3, 11); g.drawLine(13, 9, 13, 11);
            } else if (symbol == 1) {
                g.drawPolyline(new int[]{10, 6, 1, 1, 10}, new int[]{2, 1, 1, 15, 15}, 5);
                g.drawLine(6, 1, 6, 5); g.drawLine(6, 5, 10, 5); g.drawLine(10, 2, 10, 7);
                g.drawLine(3, 7, 6, 7); g.drawOval(7, 7, 8, 8);
                g.drawPolyline(new int[]{9, 11, 13}, new int[]{11, 13, 9}, 3);
            } else if (symbol == 2) {
                g.drawPolyline(new int[]{1, 6, 9, 15}, new int[]{3, 9, 6, 13}, 4);
                g.drawLine(10, 13, 15, 13); g.drawLine(15, 8, 15, 13);
            } else if (symbol == 3) {
                g.drawPolyline(new int[]{1, 6, 9, 15}, new int[]{13, 7, 10, 3}, 4);
                g.drawLine(10, 3, 15, 3); g.drawLine(15, 3, 15, 8);
            } else if (symbol == 4) {
                g.drawLine(2, 6, 14, 6); g.drawLine(2, 10, 14, 10);
            } else g.drawLine(3, 8, 13, 8);
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
