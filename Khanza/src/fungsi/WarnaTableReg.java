package fungsi;

import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;

/** Gaya tabel global dengan penanda jadwal, BPJS, dan geriatri Registrasi. */
public class WarnaTableReg extends DefaultTableCellRenderer {
    private static final long serialVersionUID = 1L;
    private final Connection koneksi;
    public WarnaTableReg(Connection koneksi) { this.koneksi = koneksi; }

    private static String value(JTable table, int viewRow, int modelColumn) {
        if (modelColumn >= table.getModel().getColumnCount()) return "";
        Object value = table.getModel().getValueAt(table.convertRowIndexToModel(viewRow), modelColumn);
        return value == null ? "" : value.toString();
    }

    @Override public Component getTableCellRendererComponent(JTable table, Object value,
            boolean selected, boolean focus, int row, int column) {
        Component cell = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
        widget.Table.styleNeutralCell(cell, table, selected, focus, row);
        int modelColumn = table.convertColumnIndexToModel(column);
        if ((modelColumn == 1 || modelColumn == 9) && koneksi != null) {
            String sql = "SELECT jam_mulai FROM jadwal WHERE kd_dokter = ? AND hari_kerja = ?";
            try (PreparedStatement ps = koneksi.prepareStatement(sql)) {
                ps.setString(1, value(table, row, 5));
                ps.setInt(2, LocalDate.now().getDayOfWeek().getValue());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        LocalTime mulai = LocalTime.parse(rs.getString("jam_mulai"));
                        if (Duration.between(LocalTime.now(), mulai).toMinutes() > 30) {
                            cell.setBackground(new Color(255, 250, 200));
                        }
                    }
                }
            } catch (Exception e) { e.printStackTrace(); }
        }
        if (modelColumn == 1 && "BPJS Kesehatan".equals(value(table, row, 12))) {
            if ("Belum Sidik Jari".equals(value(table, row, 25))) cell.setBackground(new Color(210, 255, 139));
            else if ("SEP Belum Terbit".equals(value(table, row, 24))) cell.setBackground(new Color(219, 165, 7));
        }
        if (modelColumn == 10) {
            try {
                int umur = Integer.parseInt(value(table, row, 10).replaceAll("[^\\d]", ""));
                if (umur >= 60) {
                    cell.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 12));
                    String jk = value(table, row, 9);
                    if ("L".equalsIgnoreCase(jk)) setText("\uD83D\uDC74 " + value(table, row, 10));
                    else if ("P".equalsIgnoreCase(jk)) setText("\uD83D\uDC75 " + value(table, row, 10));
                    cell.setBackground(new Color(255, 200, 200));
                }
            } catch (NumberFormatException ignored) { }
        }
        return cell;
    }
}
