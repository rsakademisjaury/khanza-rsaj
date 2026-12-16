package fungsi;

import java.awt.Color;
import java.awt.Component;
import java.sql.Connection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;

/** Renderer IGD: gaya global, dengan penanda riwayat dan SO dari kolom model. */
public class WarnaTableIGD extends DefaultTableCellRenderer {
    private static final long serialVersionUID = 1L;
    private static final Pattern DAYS = Pattern.compile("(\\d+)");
    public WarnaTableIGD(Connection koneksi) { setOpaque(true); }

    private static String value(JTable table, int row, String name) {
        for (int col = 0; col < table.getModel().getColumnCount(); col++) {
            if (!name.equalsIgnoreCase(table.getModel().getColumnName(col).trim())) continue;
            Object value = table.getModel().getValueAt(table.convertRowIndexToModel(row), col);
            return value == null ? "" : value.toString().trim();
        }
        return "";
    }

    @Override public Component getTableCellRendererComponent(JTable table, Object value,
            boolean selected, boolean focus, int row, int column) {
        Component cell = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
        widget.Table.styleNeutralCell(cell, table, selected, focus, row);
        // Selection tetap jelas; penanda riwayat/SO terlihat saat baris tidak dipilih.
        if (!selected) {
            String riwayat = value(table, row, "Riwayat Terakhir").toLowerCase(java.util.Locale.ROOT);
            boolean within7 = false;
            if (riwayat.contains("hari")) {
                Matcher match = DAYS.matcher(riwayat);
                if (match.find()) {
                    try { within7 = Integer.parseInt(match.group(1)) <= 7; }
                    catch (NumberFormatException ignored) { }
                }
            }
            if (within7) cell.setBackground(new Color(204, 236, 255));
            else if (table.convertColumnIndexToModel(column) == 1
                    && "TIDAK ADA SO".equalsIgnoreCase(value(table, row, "SO"))) {
                cell.setBackground(new Color(204, 169, 221));
            }
        }
        return cell;
    }
}
