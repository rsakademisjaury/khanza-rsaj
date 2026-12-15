package simrskhanza;

import fungsi.koneksiDB;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.IntConsumer;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

/** Pembacaan daftar pada koneksi tersendiri. Permintaan dan pembaruan model berjalan di EDT. */
final class PemuatanDaftarPasien {

    @FunctionalInterface
    interface PembacaBaris {
        Object[] baca(ResultSet hasil) throws SQLException;
    }

    private volatile long versi;
    private SwingWorker<Void, Object[]> worker;
    private Runnable permintaanTerbaru;

    void muat(String nama, DefaultTableModel model, String sql, List<String> parameter,
            PembacaBaris pembaca, IntConsumer jumlahBaris, Runnable selesai) {
        final long versiMuat = ++versi;
        final long sesi = koneksiDB.versiSesiDatabase();
        model.setRowCount(0);
        permintaanTerbaru = () -> {
            long mulai = System.nanoTime();
            worker = new SwingWorker<Void, Object[]>() {
                private boolean masihBerlaku() {
                    return versiMuat == versi && sesi == koneksiDB.versiSesiDatabase();
                }

                @Override
                protected Void doInBackground() throws SQLException {
                    if (!masihBerlaku()) return null;
                    try (Connection koneksi = koneksiDB.condbTransaksi();
                         PreparedStatement perintah = koneksi.prepareStatement(sql)) {
                        for (int i = 0; i < parameter.size(); i++) {
                            perintah.setString(i + 1, parameter.get(i));
                        }
                        if (!masihBerlaku()) return null;
                        try (ResultSet hasil = perintah.executeQuery()) {
                            while (masihBerlaku() && hasil.next()) {
                                Object[] baris = pembaca.baca(hasil);
                                if (baris != null) publish(baris);
                            }
                        }
                    }
                    return null;
                }

                @Override
                protected void process(List<Object[]> data) {
                    if (!masihBerlaku()) return;
                    for (Object[] baris : data) model.addRow(baris);
                    jumlahBaris.accept(model.getRowCount());
                }

                @Override
                protected void done() {
                    worker = null;
                    try {
                        if (masihBerlaku()) {
                            get();
                            jumlahBaris.accept(model.getRowCount());
                            selesai.run();
                            System.out.println("[PERFORMA MODUL] " + nama + " selesai dalam "
                                    + ((System.nanoTime() - mulai) / 1_000_000L)
                                    + " ms (" + model.getRowCount() + " baris)");
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        jumlahBaris.accept(model.getRowCount());
                        System.out.println("Notifikasi muat " + nama + ": " + e.getCause());
                    } finally {
                        jalankanPermintaanTerbaru();
                    }
                }
            };
            worker.execute();
        };
        jalankanPermintaanTerbaru();
    }

    boolean sedangMemuat() {
        return worker != null;
    }

    void batalkanHasil() {
        versi++;
        permintaanTerbaru = null;
    }

    private void jalankanPermintaanTerbaru() {
        if (worker != null || permintaanTerbaru == null) return;
        Runnable permintaan = permintaanTerbaru;
        permintaanTerbaru = null;
        permintaan.run();
    }
}
