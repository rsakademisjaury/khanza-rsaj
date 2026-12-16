package fungsi;

import java.awt.Color;
import java.awt.Component;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;

/** Renderer Rawat Inap mengikuti selection global dan mempertahankan status bayar. */
public class WarnaTableKamarInap extends DefaultTableCellRenderer {
    private static final long serialVersionUID = 1L;
    @Override public Component getTableCellRendererComponent(JTable table, Object value,
            boolean selected, boolean focus, int row, int column) {
        Component cell = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
        widget.Table.styleNeutralCell(cell, table, selected, focus, row);
        if (!selected && table.getModel().getColumnCount() > 20) {
            Object status = table.getModel().getValueAt(table.convertRowIndexToModel(row), 20);
            if (status != null && "Sudah Bayar".equals(status.toString())) {
                cell.setBackground(new Color(50, 50, 50)); cell.setForeground(Color.WHITE);
            }
        }
        return cell;
    }
}
