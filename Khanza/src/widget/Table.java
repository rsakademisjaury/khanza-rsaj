package widget;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JViewport;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.event.ChangeListener;
import javax.swing.event.TableColumnModelEvent;
import javax.swing.event.TableColumnModelListener;
import javax.swing.plaf.UIResource;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;

/** Tampilan netral tabel RSAJJP, mengacu tabel utama DlgKasirRalan. */
public class Table extends JTable {
    private static final long serialVersionUID = 1L;

    public static final Color ROW_NORMAL = Color.WHITE;
    public static final Color ROW_ALTERNATE = new Color(249, 250, 252);
    public static final Color TEXT = new Color(45, 52, 60);
    public static final Color SELECTION = new Color(226, 240, 254);
    public static final Color GRID = new Color(235, 237, 240);
    private static final Color HEADER_LINE = new Color(203, 213, 225);
    private static final Color HEADER_BACKGROUND = new Color(243, 244, 246);
    private static final Color HEADER_TEXT = new Color(17, 24, 39);
    private static final Color HEADER_HOVER = new Color(37, 99, 235);
    private static final Font HEADER_FONT = semiboldFont();
    private static final Border CELL_PADDING = BorderFactory.createEmptyBorder(0, 8, 0, 8);
    private static final Border CELL_CHECKBOX = BorderFactory.createEmptyBorder();
    private static final Border CELL_OUTLINE = BorderFactory.createLineBorder(new Color(96, 165, 250));
    private static final Border CELL_FOCUS = BorderFactory.createCompoundBorder(
            CELL_OUTLINE, BorderFactory.createEmptyBorder(0, 7, 0, 7));
    private TableColumn hoveredColumn;
    private TableColumnAutoSizer contentSizer;
    private TableColumnLayout columnLayout;
    private Component hoverSource;
    private Component hoverReference;
    private Point hoverPoint;
    private JViewport hoverViewport;
    private final ChangeListener viewportChanged = e -> refreshHover();
    private final MouseAdapter hoverListener = new MouseAdapter() {
        @Override public void mouseEntered(MouseEvent e) { trackHover(e); }
        @Override public void mouseMoved(MouseEvent e) { trackHover(e); }
        @Override public void mouseDragged(MouseEvent e) { trackHover(e); }
        @Override public void mouseExited(MouseEvent e) {
            if (e.getComponent() == hoverSource) clearHover();
        }
    };
    private final TableColumnModelListener columnsChanged = new TableColumnModelListener() {
        @Override public void columnAdded(TableColumnModelEvent e) { refreshHover(); }
        @Override public void columnRemoved(TableColumnModelEvent e) { refreshHover(); }
        @Override public void columnMoved(TableColumnModelEvent e) { refreshHover(); }
        @Override public void columnMarginChanged(javax.swing.event.ChangeEvent e) { refreshHover(); }
        @Override public void columnSelectionChanged(javax.swing.event.ListSelectionEvent e) { }
    };

    public Table() {
        super();
        setBackground(ROW_NORMAL);
        setForeground(TEXT);
        setFont(new Font("Segoe UI", Font.PLAIN, 11));
        setRowHeight(30);
        setGridColor(GRID);
        setShowHorizontalLines(true);
        setShowVerticalLines(true);
        setIntercellSpacing(new Dimension(1, 1));
        setSelectionBackground(SELECTION);
        setSelectionForeground(TEXT);

        JTableHeader header = getTableHeader();
        if (header != null) {
            header.setForeground(HEADER_TEXT);
            header.setBackground(HEADER_BACKGROUND);
            header.setFont(HEADER_FONT);
            header.setBorder(BorderFactory.createEmptyBorder());
            header.setPreferredSize(new Dimension(header.getPreferredSize().width, 36));
        }
        addMouseListener(hoverListener);
        addMouseMotionListener(hoverListener);
        hookHeader(header, true);
        getColumnModel().addColumnModelListener(columnsChanged);
        addPropertyChangeListener("tableHeader", e -> {
            clearHover();
            hookHeader((JTableHeader) e.getOldValue(), false);
            hookHeader((JTableHeader) e.getNewValue(), true);
        });
        addPropertyChangeListener("columnModel", e -> {
            ((TableColumnModel) e.getOldValue()).removeColumnModelListener(columnsChanged);
            ((TableColumnModel) e.getNewValue()).addColumnModelListener(columnsChanged);
            clearHover();
        });
        contentSizer = new TableColumnAutoSizer(this);
        columnLayout = new TableColumnLayout(this);
    }

    static Font headerTextFont() { return HEADER_FONT; }

    /** Opsional untuk form yang memperbarui format tampilan setelah data dimuat. */
    public void fitContentColumns() { if (contentSizer != null) contentSizer.request(); }

    /** Pulihkan lebar default; nomor/tanggal kembali diukur otomatis. */
    public void resetColumnWidths() { if (columnLayout != null) columnLayout.reset(); }

    boolean contentSizingBlocked() { return columnLayout != null && columnLayout.blocked(); }
    boolean hasManualWidth(TableColumn column) { return columnLayout != null && columnLayout.manual(column); }
    void restoreManualWidths() { if (columnLayout != null) columnLayout.refresh(); }

    @Override public void addNotify() {
        super.addNotify();
        if (columnLayout != null) columnLayout.attach();
        if (contentSizer != null) contentSizer.attach();
    }

    private static Font semiboldFont() {
        Font font = new Font("Segoe UI Semibold", Font.PLAIN, 11);
        return "Dialog".equalsIgnoreCase(font.getFamily())
                ? new Font("Segoe UI", Font.BOLD, 11) : font;
    }

    @Override protected JTableHeader createDefaultTableHeader() {
        return new ModernHeader(getColumnModel());
    }

    private void hookHeader(JTableHeader header, boolean add) {
        if (header == null) return;
        if (add) { header.addMouseListener(hoverListener); header.addMouseMotionListener(hoverListener); }
        else { header.removeMouseListener(hoverListener); header.removeMouseMotionListener(hoverListener); }
    }

    private void trackHover(MouseEvent e) {
        hoverSource = e.getComponent();
        JViewport viewport = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, hoverSource);
        if (viewport != hoverViewport) {
            if (hoverViewport != null) hoverViewport.removeChangeListener(viewportChanged);
            hoverViewport = viewport;
            if (hoverViewport != null) hoverViewport.addChangeListener(viewportChanged);
        }
        hoverReference = viewport == null ? hoverSource : viewport;
        hoverPoint = SwingUtilities.convertPoint(hoverSource, e.getPoint(), hoverReference);
        refreshHover();
    }

    private void refreshHover() {
        if (hoverSource == null || hoverPoint == null) return;
        Point p = SwingUtilities.convertPoint(hoverReference, hoverPoint, hoverSource);
        JTableHeader header = getTableHeader();
        int column = hoverSource == this ? columnAtPoint(p)
                : header == null ? -1 : header.columnAtPoint(p);
        TableColumn next = column < 0 || column >= getColumnCount() ? null
                : getColumnModel().getColumn(column);
        if (next != hoveredColumn) {
            TableColumn old = hoveredColumn; hoveredColumn = next;
            repaintHeaderColumn(old); repaintHeaderColumn(next);
        }
    }

    private void clearHover() {
        TableColumn old = hoveredColumn; hoveredColumn = null;
        hoverSource = null; hoverReference = null; hoverPoint = null;
        if (hoverViewport != null) hoverViewport.removeChangeListener(viewportChanged);
        hoverViewport = null;
        repaintHeaderColumn(old);
    }

    private void repaintHeaderColumn(TableColumn column) {
        JTableHeader header = getTableHeader();
        if (header == null || column == null) return;
        for (int view = 0; view < getColumnCount(); view++) {
            if (getColumnModel().getColumn(view) == column) {
                Rectangle r = header.getHeaderRect(view);
                if (header.getDraggedColumn() == column) r.x += header.getDraggedDistance();
                header.repaint(r); return;
            }
        }
        header.repaint();
    }

    @Override public void removeNotify() {
        clearHover();
        if (columnLayout != null) columnLayout.detach();
        if (contentSizer != null) contentSizer.detach();
        super.removeNotify();
    }

    private final class ModernHeader extends JTableHeader {
        private static final long serialVersionUID = 1L;
        ModernHeader(TableColumnModel columns) { super(columns); }
        @Override protected TableCellRenderer createDefaultRenderer() { return new HeaderRenderer(); }
        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (hoveredColumn == null || isPaintingForPrint() || Table.this.isPaintingForPrint()) return;
            for (int view = 0; view < getColumnModel().getColumnCount(); view++) {
                if (getColumnModel().getColumn(view) != hoveredColumn) continue;
                Rectangle r = getHeaderRect(view);
                if (getDraggedColumn() == hoveredColumn) r.x += getDraggedDistance();
                g.setColor(HEADER_HOVER);
                g.fillRect(r.x, getHeight() - 2, r.width, 2);
                break;
            }
        }
    }

    private static final class HeaderRenderer extends DefaultTableCellRenderer implements UIResource {
        private static final long serialVersionUID = 1L;
        private static final Border BORDER = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, HEADER_LINE),
                BorderFactory.createEmptyBorder(0, 8, 0, 8));
        private static final Icon ASCENDING = new SortIcon(true), DESCENDING = new SortIcon(false);
        @Override public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focus, int row, int column) {
            super.getTableCellRendererComponent(table, value, false, false, row, column);
            setOpaque(true); setBackground(HEADER_BACKGROUND); setForeground(HEADER_TEXT);
            setFont(HEADER_FONT); setBorder(BORDER);
            setHorizontalAlignment(SwingConstants.LEADING);
            setHorizontalTextPosition(SwingConstants.LEADING); setIconTextGap(6);
            setIcon(null); setToolTipText(null);
            if (value instanceof Icon) { setText(""); setIcon((Icon) value); }
            else {
                setText(value == null ? "" : value.toString());
                RowSorter<?> sorter = table.getRowSorter();
                if (sorter != null && !sorter.getSortKeys().isEmpty() && column >= 0) {
                    RowSorter.SortKey key = sorter.getSortKeys().get(0);
                    if (key.getColumn() == table.convertColumnIndexToModel(column)) {
                        if (key.getSortOrder() == SortOrder.ASCENDING) setIcon(ASCENDING);
                        else if (key.getSortOrder() == SortOrder.DESCENDING) setIcon(DESCENDING);
                    }
                }
            }
            return this;
        }
    }

    private static final class SortIcon implements Icon {
        private final boolean ascending;
        SortIcon(boolean ascending) { this.ascending = ascending; }
        @Override public int getIconWidth() { return 10; }
        @Override public int getIconHeight() { return 10; }
        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D copy = (Graphics2D) g.create();
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            copy.setColor(new Color(100, 116, 139));
            Path2D triangle = new Path2D.Float();
            triangle.moveTo(x + 1, y + (ascending ? 7 : 3));
            triangle.lineTo(x + 5, y + (ascending ? 3 : 7));
            triangle.lineTo(x + 9, y + (ascending ? 7 : 3));
            triangle.closePath(); copy.fill(triangle); copy.dispose();
        }
    }

    /**
     * Renderer bawaan tetap menangani angka, tanggal, ikon, dan checkbox.
     * Renderer khusus milik form tidak ditimpa oleh styling tabel global.
     */
    @Override public Component prepareRenderer(TableCellRenderer renderer, int row, int column) {
        Component cell = super.prepareRenderer(renderer, row, column);
        boolean focus = !isPaintingForPrint() && isFocusOwner()
                && row == getSelectionModel().getLeadSelectionIndex()
                && column == getColumnModel().getSelectionModel().getLeadSelectionIndex();
        if (renderer instanceof UIResource && renderer.getClass().getName().startsWith("javax.swing.")) {
            boolean selected = !isPaintingForPrint() && isCellSelected(row, column);
            styleNeutralCell(cell, this, selected, focus, row);
        } else if (cell instanceof JLabel) {
            Border border = ((JLabel) cell).getBorder();
            if (border == null || border == CELL_FOCUS || border instanceof EmptyBorder || border instanceof UIResource) {
                // Spasi dan outline juga berlaku pada renderer khusus; warna/ikon status tetap.
                ((JLabel) cell).setBorder(focus ? CELL_FOCUS : CELL_PADDING);
            }
        }
        return cell;
    }

    /** Warna selang memakai indeks tampilan agar tetap teratur setelah sorting/filter. */
    public static Color rowBackground(JTable table, int row, boolean selected) {
        return selected ? table.getSelectionBackground()
                : row % 2 == 0 ? table.getBackground() : ROW_ALTERNATE;
    }

    /** Dipakai bersama oleh renderer bawaan dan fungsi.WarnaTable. */
    public static void styleNeutralCell(Component cell, JTable table, boolean selected,
            boolean focus, int row) {
        cell.setBackground(rowBackground(table, row, selected));
        cell.setForeground(selected ? table.getSelectionForeground() : table.getForeground());
        if (cell instanceof JLabel) {
            ((JLabel) cell).setBorder(focus && table.isFocusOwner() ? CELL_FOCUS : CELL_PADDING);
        } else if (cell instanceof JCheckBox) {
            // Checkbox tetap di tengah dan mengikuti warna baris, termasuk saat dipilih.
            ((JCheckBox) cell).setOpaque(true);
            ((JCheckBox) cell).setBorder(focus && table.isFocusOwner() ? CELL_OUTLINE : CELL_CHECKBOX);
        }
    }
}
