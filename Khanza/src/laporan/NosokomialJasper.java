package laporan;

import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JOptionPane;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.view.JasperViewer;

final class NosokomialJasper {
    private static final Path TEMPLATE = Path.of("report", "rptLaporanNosokomialRSAJJP.jasper");
    private static final String JENDELA = "Laporan Nosokomial";

    private NosokomialJasper() {}

    static void buka(Component induk, Date tanggal, String filterBangsal) {
        if (tanggal == null) {
            JOptionPane.showMessageDialog(induk, "Pilih bulan laporan pada tanggal awal pencarian.", JENDELA,
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (!Files.isRegularFile(TEMPLATE)) {
            JOptionPane.showMessageDialog(induk, "File " + TEMPLATE + " belum ada di folder aplikasi.", JENDELA,
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        YearMonth bulan = YearMonth.from(Instant.ofEpochMilli(tanggal.getTime())
                .atZone(ZoneId.systemDefault()).toLocalDate());
        Cursor awal = induk.getCursor();
        induk.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        try {
            JasperPrint hasil = isi(TEMPLATE, bulan, HaisLaporanPpi.rekap(bulan, filterBangsal));
            JasperViewer viewer = new JasperViewer(hasil, false);
            viewer.setTitle(HaisLaporanPpi.judul(bulan));
            viewer.setModalExclusionType(Dialog.ModalExclusionType.TOOLKIT_EXCLUDE);
            viewer.setLocationRelativeTo(induk);
            viewer.setVisible(true);
        } catch (SQLException e) {
            System.out.println("Laporan Nosokomial: " + e.getMessage());
            JOptionPane.showMessageDialog(induk, HaisLaporanPpi.pesanGagal(e), JENDELA, JOptionPane.WARNING_MESSAGE);
        } catch (JRException e) {
            System.out.println("Jasper Laporan Nosokomial: " + e.getMessage());
            JOptionPane.showMessageDialog(induk, "Jasper gagal membuka laporan. Periksa file template dan versi JasperReports.",
                    JENDELA, JOptionPane.WARNING_MESSAGE);
        } finally {
            induk.setCursor(awal);
        }
    }

    static JasperPrint isi(Path template, YearMonth bulan, List<HaisLaporanPpi.Baris> data) throws JRException {
        List<Map<String, ?>> barisJasper = new ArrayList<>();
        Map<String, Object> parameter = new HashMap<>();
        parameter.put("JUDUL", HaisLaporanPpi.judul(bulan));
        long hari = 0;
        long[] jumlah = new long[17];
        long[] terisi = new long[17];
        int nomor = 0;
        for (HaisLaporanPpi.Baris b : data) {
            Map<String, Object> row = new HashMap<>();
            row.put("no", Integer.toString(++nomor));
            row.put("ruang", b.nama);
            hari += b.hari;
            for (int i = 0; i < jumlah.length; i++) {
                row.put("angka" + i, HaisLaporanPpi.teksAngka(i, b.jumlah[i], b.terisi[i], b.hari));
                jumlah[i] += b.jumlah[i];
                terisi[i] += b.terisi[i];
            }
            barisJasper.add(row);
        }
        if (data.isEmpty()) {
            Map<String, Object> kosong = new HashMap<>();
            kosong.put("no", "");
            kosong.put("ruang", "Belum ada data");
            for (int i = 0; i < jumlah.length; i++) kosong.put("angka" + i, i == 0 ? "0" : "–");
            barisJasper.add(kosong);
        }
        for (int i = 0; i < jumlah.length; i++) {
            parameter.put("TOTAL_" + i, HaisLaporanPpi.teksAngka(i, jumlah[i], terisi[i], hari));
        }
        return JasperFillManager.fillReport(template.toString(), parameter, new JRMapCollectionDataSource(barisJasper));
    }
}
