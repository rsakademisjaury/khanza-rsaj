package kepegawaian;

import fungsi.koneksiDB;
import java.awt.Component;
import java.awt.event.KeyEvent;
import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.swing.JOptionPane;
import net.sf.jasperreports.engine.JRResultSetDataSource;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;

/** Compatibility helpers kept within SKP to preserve RSAJ global utilities. */
final class SKPSupport {
    private SKPSupport() {
    }

    static void pindah(KeyEvent event, Component previous, Component next) {
        if (event.getKeyCode() == KeyEvent.VK_ENTER) {
            next.requestFocus();
        } else if (event.getKeyCode() == KeyEvent.VK_PAGE_UP) {
            previous.requestFocus();
        }
    }

    static void pindah2(KeyEvent event, Component previous, Component next) {
        if (event.getKeyCode() == KeyEvent.VK_TAB) {
            next.requestFocus();
        } else if (event.getKeyCode() == KeyEvent.VK_PAGE_UP) {
            previous.requestFocus();
        }
    }

    static long minutesOld(String path) {
        File cache = new File(path);
        if (!cache.isFile() || cache.lastModified() <= 0) {
            return Long.MAX_VALUE;
        }
        return TimeUnit.MILLISECONDS.toMinutes(
                Math.max(0L, System.currentTimeMillis() - cache.lastModified()));
    }

    static boolean exportPdfQuery(String reportName, String reportDirName,
            String title, String query, Map parameters) {
        File report = new File(reportDirName, reportName);
        File output = new File(reportDirName,
                reportName.replaceFirst("\\.jasper$", ".pdf"));
        try (PreparedStatement statement = koneksiDB.condb().prepareStatement(query);
                ResultSet rows = statement.executeQuery()) {
            JasperPrint print = JasperFillManager.fillReport(report.getPath(),
                    parameters, new JRResultSetDataSource(rows));
            JasperExportManager.exportReportToPdfFile(print, output.getPath());
            return true;
        } catch (Exception error) {
            JOptionPane.showMessageDialog(null,
                    "Gagal membuat PDF " + title + " : " + error.getMessage());
            return false;
        }
    }
}
