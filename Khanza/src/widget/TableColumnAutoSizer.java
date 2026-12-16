package widget;

import java.awt.FontMetrics;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.TableColumnModelEvent;
import javax.swing.event.TableColumnModelListener;
import javax.swing.event.TableModelListener;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableModel;

/** Ukur nomor/tanggal dari data model, tanpa memanggil renderer atau database. */
final class TableColumnAutoSizer {
    private final Table table;
    private final Timer delay;
    private TableModel model;
    private TableColumnModel columns;
    private boolean attached;
    private long revision;
    private final List<TableColumn> watched = new ArrayList<>();
    private final TableModelListener dataChanged = e -> request();
    private final PropertyChangeListener columnChanged = e -> {
        String name = e.getPropertyName();
        if ("headerValue".equals(name) || "maxWidth".equals(name) || "minWidth".equals(name)) {
            requestRestore();
        }
    };
    private final TableColumnModelListener structureChanged = new TableColumnModelListener() {
        @Override public void columnAdded(TableColumnModelEvent e) { watchColumns(); request(); }
        @Override public void columnRemoved(TableColumnModelEvent e) { watchColumns(); request(); }
        @Override public void columnMoved(TableColumnModelEvent e) { }
        @Override public void columnMarginChanged(javax.swing.event.ChangeEvent e) { }
        @Override public void columnSelectionChanged(javax.swing.event.ListSelectionEvent e) { }
    };
    private final PropertyChangeListener tableChanged = e -> {
        String name = e.getPropertyName();
        if ("model".equals(name) || "columnModel".equals(name)) rebind();
        else if ("font".equals(name) || "tableHeader".equals(name)) request();
    };

    TableColumnAutoSizer(Table table) {
        this.table = table;
        delay = new Timer(120, e -> begin()); delay.setRepeats(false);
        attach();
    }

    void attach() {
        if (attached) { request(); return; }
        attached = true; table.addPropertyChangeListener(tableChanged); rebind();
    }

    void detach() {
        if (!attached) return;
        attached = false; revision++; delay.stop();
        table.removePropertyChangeListener(tableChanged); unbind();
    }

    private void unbind() {
        if (model != null) model.removeTableModelListener(dataChanged);
        if (columns != null) columns.removeColumnModelListener(structureChanged);
        for (TableColumn column : watched) column.removePropertyChangeListener(columnChanged);
        watched.clear();
    }

    private void rebind() {
        unbind(); model = table.getModel(); columns = table.getColumnModel();
        model.addTableModelListener(dataChanged); columns.addColumnModelListener(structureChanged);
        watchColumns(); request();
    }

    private void watchColumns() {
        for (TableColumn column : watched) column.removePropertyChangeListener(columnChanged);
        watched.clear();
        for (int i = 0; i < columns.getColumnCount(); i++) {
            TableColumn column = columns.getColumn(i); watched.add(column);
            column.addPropertyChangeListener(columnChanged);
        }
    }

    void request() {
        if (!SwingUtilities.isEventDispatchThread()) { SwingUtilities.invokeLater(this::request); return; }
        if (!attached) return;
        revision++; delay.restart();
    }

    private void requestRestore() { request(); table.restoreManualWidths(); }

    private static boolean targeted(String name) {
        String key = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return key.contains("tanggal") || key.contains("tgl") || key.endsWith("date")
                || key.startsWith("date") || key.contains("datetime")
                || key.matches("(?:no|nomor|nomer)(?:rawat|permintaan|order).*?");
    }

    private boolean visible(TableColumn column) {
        return column.getMaxWidth() > 0 && column.getWidth() > 0
                && column.getPreferredWidth() > 0 && column.getModelIndex() >= 0
                && column.getModelIndex() < model.getColumnCount();
    }

    private void begin() {
        if (!attached || table.contentSizingBlocked()) return;
        List<TableColumn> targets = new ArrayList<>();
        for (TableColumn column : watched) {
            if (!visible(column) || table.hasManualWidth(column)) continue;
            String title = String.valueOf(column.getHeaderValue());
            if (targeted(title) || targeted(model.getColumnName(column.getModelIndex()))) targets.add(column);
        }
        if (!targets.isEmpty()) new Scan(revision, targets).step();
    }

    private final class Scan {
        final long version;
        final List<TableColumn> targets;
        final int[] widths;
        final FontMetrics body = table.getFontMetrics(table.getFont());
        final FontMetrics header = table.getFontMetrics(Table.headerTextFont());
        int row, column;
        Scan(long version, List<TableColumn> targets) {
            this.version = version; this.targets = targets; widths = new int[targets.size()];
            for (int i = 0; i < widths.length; i++) {
                // Padding 8+8, ruang ikon sorting, margin grid, dan toleransi raster.
                widths[i] = header.stringWidth(String.valueOf(targets.get(i).getHeaderValue())) + 34;
            }
        }
        void step() {
            if (!attached || version != revision || table.contentSizingBlocked()) return;
            int budget = 512;
            while (row < model.getRowCount() && budget-- > 0) {
                TableColumn target = targets.get(column);
                Object value = model.getValueAt(row, target.getModelIndex());
                if (value != null) {
                    String text = value.toString();
                    int width = 0;
                    for (String line : text.split("\\R", -1)) width = Math.max(width, body.stringWidth(line));
                    widths[column] = Math.max(widths[column], width + 19);
                }
                if (++column == targets.size()) { column = 0; row++; }
            }
            if (row < model.getRowCount()) { SwingUtilities.invokeLater(this::step); return; }
            for (int i = 0; i < widths.length; i++) {
                TableColumn target = targets.get(i);
                if (!visible(target) || table.hasManualWidth(target)) continue;
                int width = Math.max(target.getMinWidth(), Math.min(target.getMaxWidth(), widths[i]));
                target.setPreferredWidth(width); target.setWidth(width);
            }
            table.revalidate();
            if (table.getTableHeader() != null) table.getTableHeader().repaint();
        }
    }
}
