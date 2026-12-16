package widget;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.PropertyChangeListener;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.event.TableColumnModelEvent;
import javax.swing.event.TableColumnModelListener;
import javax.swing.event.TableModelListener;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableModel;

/** Menyimpan hanya perubahan lebar yang berasal dari drag batas kolom oleh user. */
final class TableColumnLayout {
    private final Table table;
    private final Map<String, Integer> manual = new LinkedHashMap<>(), defaults = new LinkedHashMap<>();
    private final Timer restore;
    private boolean attached, ready = true;
    private String profile, defaultsProfile;
    private long generation;
    private JTableHeader header;
    private TableColumnModel columns;
    private TableModel model;
    private TableColumn dragged;
    private int dragStart;
    private Integer originalResizeMode;
    private JPopupMenu resetMenu;
    private final MouseAdapter resize = new MouseAdapter() {
        @Override public void mousePressed(MouseEvent event) {
            if (!SwingUtilities.isLeftMouseButton(event)) return;
            dragged = boundary(event);
            if (dragged != null) { dragStart = dragged.getWidth(); table.fitContentColumns(); }
        }
        @Override public void mouseReleased(MouseEvent event) {
            if (SwingUtilities.isLeftMouseButton(event)) finishDrag();
        }
    };
    private final TableColumnModelListener structure = new TableColumnModelListener() {
        @Override public void columnAdded(TableColumnModelEvent e) { restore.restart(); }
        @Override public void columnRemoved(TableColumnModelEvent e) { restore.restart(); }
        @Override public void columnMoved(TableColumnModelEvent e) { }
        @Override public void columnMarginChanged(javax.swing.event.ChangeEvent e) { }
        @Override public void columnSelectionChanged(javax.swing.event.ListSelectionEvent e) { }
    };
    private final TableModelListener schema = e -> {
        if (e.getFirstRow() == javax.swing.event.TableModelEvent.HEADER_ROW) scheduleRestore();
    };
    private final PropertyChangeListener changed = e -> {
        String name = e.getPropertyName();
        if ("model".equals(name) || "columnModel".equals(name) || "tableHeader".equals(name)) bind();
        else if ("name".equals(name) || "rsajjp.table.layoutKey".equals(name)) context();
    };

    TableColumnLayout(Table table) {
        this.table = table;
        restore = new Timer(30, event -> apply()); restore.setRepeats(false);
        attach();
    }

    void attach() {
        if (attached) { context(); return; }
        attached = true; table.addPropertyChangeListener(changed); bind(); context();
    }

    void detach() {
        if (!attached) return;
        finishDrag(); attached = false; generation++; restore.stop(); unbind();
        table.removePropertyChangeListener(changed); profile = null; ready = true;
        manual.clear();
    }

    private void unbind() {
        if (resetMenu != null) {
            resetMenu.setVisible(false); resetMenu.setInvoker(null);
            if (header != null && header.getComponentPopupMenu() == resetMenu) header.setComponentPopupMenu(null);
            resetMenu = null;
        }
        if (header != null) header.removeMouseListener(resize);
        if (columns != null) columns.removeColumnModelListener(structure);
        if (model != null) model.removeTableModelListener(schema);
    }

    private void bind() {
        unbind(); dragged = null;
        header = table.getTableHeader(); columns = table.getColumnModel(); model = table.getModel();
        if (header != null) {
            header.addMouseListener(resize);
            if (header.getComponentPopupMenu() == null) {
                resetMenu = new JPopupMenu(); JMenuItem resetItem = new JMenuItem("Pulihkan lebar bawaan");
                WeakReference<Table> weak = new WeakReference<>(table);
                resetItem.addActionListener(event -> {
                    Table target = weak.get(); if (target != null) target.resetColumnWidths();
                });
                resetMenu.add(resetItem); header.setComponentPopupMenu(resetMenu);
            }
        }
        columns.addColumnModelListener(structure); model.addTableModelListener(schema);
        restore.restart();
    }

    private void scheduleRestore() { if (attached) restore.restart(); }
    void refresh() { scheduleRestore(); }

    private String identity() {
        Object explicit = table.getClientProperty("rsajjp.table.layoutKey");
        if (explicit != null && !explicit.toString().trim().isEmpty()) return explicit.toString();
        Window window = SwingUtilities.getWindowAncestor(table);
        if (window == null) return null;
        String name = table.getName();
        if (name == null || name.trim().isEmpty()) {
            StringBuilder path = new StringBuilder();
            Component child = table;
            for (Container parent = child.getParent(); parent != null && parent != window; parent = child.getParent()) {
                int index = 0;
                while (index < parent.getComponentCount() && parent.getComponent(index) != child) index++;
                path.append('/').append(parent.getClass().getName()).append(':').append(index); child = parent;
            }
            name = path.toString();
        }
        return window.getClass().getName() + "|" + name;
    }

    private void context() {
        String identity = identity();
        if (identity == null) return;
        String key = TableWidthStore.hash(identity);
        if (key.equals(profile)) { restore.restart(); return; }
        restoreResizeMode(); profile = key; manual.clear(); ready = false;
        if (!key.equals(defaultsProfile)) { defaults.clear(); defaultsProfile = key; }
        long stamp = ++generation; WeakReference<TableColumnLayout> weak = new WeakReference<>(this);
        TableWidthStore.load(key, widths -> TableColumnLayout.loaded(weak, key, stamp, widths));
    }

    private static void loaded(WeakReference<TableColumnLayout> weak, String key, long stamp, Map<String, Integer> widths) {
        TableColumnLayout target = weak.get();
        if (target == null || !target.attached || target.generation != stamp || !key.equals(target.profile)) return;
        // Drag yang lebih baru dari pembacaan preferensi selalu mendapat prioritas.
        Map<String, Integer> merged = new LinkedHashMap<>(target.manual);
        for (Map.Entry<String, Integer> entry : widths.entrySet()) {
            if (merged.size() >= 256) break;
            merged.putIfAbsent(entry.getKey(), entry.getValue());
        }
        target.manual.clear(); target.manual.putAll(merged);
        target.ready = true; target.apply(); target.table.fitContentColumns();
    }

    private String columnKey(TableColumn column) {
        int index = column.getModelIndex();
        if (index < 0 || index >= model.getColumnCount()) return null;
        String name = model.getColumnName(index); int ordinal = 0;
        for (int i = 0; i < index; i++) if (name.equals(model.getColumnName(i))) ordinal++;
        return TableWidthStore.hash(name + "|" + ordinal).substring(0, 24);
    }

    private boolean visible(TableColumn column) {
        return column != null && column.getMaxWidth() > 0 && column.getWidth() > 0 && column.getPreferredWidth() > 0;
    }

    boolean blocked() { return !ready || dragged != null; }
    boolean manual(TableColumn column) { String key = columnKey(column); return key != null && manual.containsKey(key); }

    private void apply() {
        if (!attached || !ready || dragged != null) return;
        boolean fixedWidth = false;
        for (int i = 0; i < columns.getColumnCount(); i++) {
            TableColumn column = columns.getColumn(i); String key = columnKey(column);
            if (key == null || !visible(column)) continue;
            if (defaults.containsKey(key) || defaults.size() < 256) defaults.putIfAbsent(key, column.getPreferredWidth());
            Integer width = manual.get(key);
            if (width != null) {
                fixedWidth = true;
                if (originalResizeMode == null) originalResizeMode = table.getAutoResizeMode();
                table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
                int value = Math.max(column.getMinWidth(), Math.min(column.getMaxWidth(), width));
                column.setPreferredWidth(value); column.setWidth(value);
            }
        }
        if (!fixedWidth) restoreResizeMode();
        table.revalidate();
        if (header != null) header.repaint();
    }

    private TableColumn boundary(MouseEvent event) {
        if (header == null || !header.getResizingAllowed()) return null;
        TableColumn active = header.getResizingColumn();
        if (visible(active) && active.getResizable()) return active;
        for (int i = 0; i < columns.getColumnCount(); i++) {
            TableColumn column = columns.getColumn(i); if (!visible(column) || !column.getResizable()) continue;
            Rectangle rect = header.getHeaderRect(i);
            int edge = header.getComponentOrientation().isLeftToRight() ? rect.x + rect.width : rect.x;
            if (Math.abs(event.getX() - edge) <= 3) return column;
        }
        return null;
    }

    private void finishDrag() {
        TableColumn column = dragged; dragged = null;
        if (column == null) return;
        if (visible(column) && column.getWidth() != dragStart) {
            String key = columnKey(column);
            if (key != null && (manual.containsKey(key) || manual.size() < 256)) {
                int width = column.getWidth(); manual.put(key, width);
                column.setPreferredWidth(width);
                if (profile != null) TableWidthStore.save(profile, key, width);
            }
        }
        apply(); table.fitContentColumns();
    }

    void reset() {
        manual.clear();
        restoreResizeMode();
        if (profile != null) TableWidthStore.reset(profile);
        for (int i = 0; i < columns.getColumnCount(); i++) {
            TableColumn column = columns.getColumn(i); String key = columnKey(column);
            Integer width = defaults.get(key);
            if (width != null && visible(column)) {
                int value = Math.max(column.getMinWidth(), Math.min(column.getMaxWidth(), width));
                column.setPreferredWidth(value); column.setWidth(value);
            }
        }
        table.fitContentColumns();
    }

    private void restoreResizeMode() {
        if (originalResizeMode != null) {
            int mode = originalResizeMode; originalResizeMode = null; table.setAutoResizeMode(mode);
        }
    }
}
