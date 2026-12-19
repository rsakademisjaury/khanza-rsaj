package digital_klaim;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Insets;
import java.util.Objects;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.event.ListDataEvent;
import javax.swing.event.ListDataListener;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;

/** Penyesuaian tampilan lokal form klaim; tidak mengakses database. */
final class KlaimUiSupport {
    private KlaimUiSupport() {}

    static Color rowBackground(JTable table, int row, boolean selected) {
        return widget.Table.rowBackground(table, row, selected);
    }

    static void styleRows(JTable... tables) {
        for (JTable table : tables) {
            table.setBackground(widget.Table.ROW_NORMAL);
            table.setSelectionBackground(widget.Table.SELECTION);
            table.setGridColor(widget.Table.GRID);
            table.setDefaultRenderer(Object.class, wrap(table.getDefaultRenderer(Object.class)));
            table.setDefaultRenderer(Boolean.class, wrap(table.getDefaultRenderer(Boolean.class)));
            for (int i = 0; i < table.getColumnCount(); i++) {
                TableColumn column = table.getColumnModel().getColumn(i);
                if (column.getCellRenderer() != null)
                    column.setCellRenderer(wrap(column.getCellRenderer()));
            }
        }
    }

    private static TableCellRenderer wrap(TableCellRenderer original) {
        return original == null || original instanceof RowRenderer ? original : new RowRenderer(original);
    }

    private static final class RowRenderer implements TableCellRenderer {
        private final TableCellRenderer original;
        RowRenderer(TableCellRenderer original) { this.original = original; }
        @Override public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focus, int row, int column) {
            Component cell = original.getTableCellRendererComponent(table, value, selected, focus, row, column);
            // Warna TEKS, ikon, tooltip, dan isi renderer lama tetap dipertahankan.
            cell.setBackground(rowBackground(table, row, selected));
            if (cell instanceof JComponent) ((JComponent) cell).setOpaque(true);
            if (cell instanceof JCheckBox)
                widget.Table.styleNeutralCell(cell, table, selected, focus, row);
            return cell;
        }
    }

    static void fitCombo(JComboBox<?> combo, String sample) {
        Object previous = combo.getClientProperty("digital_klaim.comboSizer");
        if (previous instanceof ComboSizer) return;
        ComboSizer sizer = new ComboSizer(combo, sample);
        combo.putClientProperty("digital_klaim.comboSizer", sizer);
    }

    private static final class ComboSizer implements ListDataListener {
        private final JComboBox<?> combo;
        private final String sample;
        private javax.swing.ComboBoxModel<?> model;
        private boolean scheduled;

        ComboSizer(JComboBox<?> combo, String sample) {
            this.combo = combo;
            this.sample = sample;
            bind();
            combo.addPropertyChangeListener(e -> {
                String name = e.getPropertyName();
                if ("model".equals(name)) bind();
                if ("font".equals(name) || "renderer".equals(name) || "UI".equals(name)
                        || "editable".equals(name) || "model".equals(name)
                        || "displayFormat".equals(name)) request();
            });
            resize();
        }

        private void bind() {
            if (model != null) model.removeListDataListener(this);
            model = combo.getModel();
            if (model != null) model.addListDataListener(this);
        }

        @Override public void intervalAdded(ListDataEvent e) { request(); }
        @Override public void intervalRemoved(ListDataEvent e) { request(); }
        @Override public void contentsChanged(ListDataEvent e) { request(); }

        private void request() {
            if (scheduled) return;
            scheduled = true;
            SwingUtilities.invokeLater(() -> { scheduled = false; resize(); });
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        private int contentWidth(Object value) {
            if (value == null) return 0;
            int width = combo.getFontMetrics(combo.getFont()).stringWidth(value.toString());
            if (combo.getRenderer() != null) {
                JList list = new JList();
                list.setFont(combo.getFont());
                Component cell = ((javax.swing.ListCellRenderer) combo.getRenderer())
                        .getListCellRendererComponent(list, value, -1, false, false);
                cell.setFont(combo.getFont());
                width = Math.max(width, cell.getPreferredSize().width);
            }
            if (combo.isEditable() && combo.getEditor() != null) {
                Component editor = combo.getEditor().getEditorComponent();
                if (editor instanceof JComponent) {
                    Insets insets = ((JComponent) editor).getInsets();
                    width = Math.max(width, combo.getFontMetrics(combo.getFont())
                            .stringWidth(value.toString()) + insets.left + insets.right + 4);
                }
            }
            return width;
        }

        private void resize() {
            int content = Math.max(contentWidth(sample), contentWidth(combo.getSelectedItem()));
            for (int i = 0; i < combo.getItemCount(); i++)
                content = Math.max(content, contentWidth(combo.getItemAt(i)));
            Insets insets = combo.getInsets();
            int height = Math.max(26, Math.max(combo.getPreferredSize().height,
                    combo.getFontMetrics(combo.getFont()).getHeight() + insets.top + insets.bottom + 4));
            // BasicComboBoxUI memakai tombol persegi setinggi area isi; widget
            // modern juga memiliki preferred width sendiri untuk tombol panah.
            int arrow = Math.max(20, height - insets.top - insets.bottom);
            for (Component child : combo.getComponents())
                if (child instanceof JButton) arrow = Math.max(arrow, child.getPreferredSize().width);
            Dimension size = new Dimension(content + insets.left + insets.right + arrow + 8, height);
            if (!Objects.equals(combo.getPreferredSize(), size)) combo.setPreferredSize(size);
            if (!Objects.equals(combo.getMinimumSize(), size)) combo.setMinimumSize(size);
            if (!Objects.equals(combo.getMaximumSize(), size)) combo.setMaximumSize(size);
            combo.revalidate();
        }
    }
}
