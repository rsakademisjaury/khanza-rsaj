package fungsi;

import java.awt.Component;
import java.awt.Font;
import java.sql.Connection;
import java.util.Locale;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;

/** Sel registrasi netral; informasi jadwal/BPJS ditangani RegFrozenColumns. */
public class WarnaTableReg extends DefaultTableCellRenderer {
    private static final long serialVersionUID = 1L;

    // Signature lama dipertahankan untuk pemanggil yang sudah ada.
    public WarnaTableReg(Connection koneksi) { }

    @Override public Component getTableCellRendererComponent(JTable table, Object value,
            boolean selected, boolean focus, int row, int column) {
        super.getTableCellRendererComponent(table, value, selected, focus, row, column);
        setFont(table.getFont());
        setIcon(null);
        setToolTipText(null);
        widget.Table.styleNeutralCell(this, table, selected, focus, row);
        if (table.convertColumnIndexToModel(column) == 10 && lansia(value)) {
            int modelRow = table.convertRowIndexToModel(row);
            String jk = String.valueOf(table.getModel().getValueAt(modelRow, 9));
            if ("L".equalsIgnoreCase(jk) || "P".equalsIgnoreCase(jk)) {
                setFont(new Font("Segoe UI Emoji", Font.PLAIN, table.getFont().getSize()));
                setText(value + ("L".equalsIgnoreCase(jk) ? " \uD83D\uDC74" : " \uD83D\uDC75"));
                setToolTipText("Pasien geriatri - " + ("L".equalsIgnoreCase(jk) ? "laki-laki" : "perempuan"));
            }
        }
        return this;
    }

    private static boolean lansia(Object value) {
        if (value == null) return false;
        String umur = value.toString().trim().toLowerCase(Locale.ROOT);
        // Umurdaftar dapat berunit hari/bulan; 60 hari bukan pasien geriatri.
        if (!umur.matches("\\d+\\s*(th|thn|tahun)\\.?")) return false;
        try { return Integer.parseInt(umur.replaceAll("[^\\d]", "")) >= 60; }
        catch (NumberFormatException ignored) { return false; }
    }
}
