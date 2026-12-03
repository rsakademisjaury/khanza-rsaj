package widget;

import fungsi.KoreksiSoap;
import fungsi.KoreksiSoap.Entri;
import fungsi.KoreksiSoap.Kolom;
import fungsi.KoreksiSoap.Layanan;
import fungsi.akses;
import java.awt.Component;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.text.JTextComponent;

import static fungsi.KoreksiSoap.Kolom.*;

/** Pemetaan input dan penyimpanan SOAP untuk penanda koreksi bersama. */
public final class PenandaKoreksiSoap {
    private static final Kolom[] KOLOM_AWAL = {
        SUHU, TENSI, NADI, RESPIRASI, TINGGI, BERAT, SPO2, GCS, KESADARAN, KELUHAN, PEMERIKSAAN, ALERGI
    };
    private static final Kolom[] AKHIR_RALAN = {LINGKAR_PERUT, RTL, PENILAIAN, INSTRUKSI, EVALUASI, PETUGAS};
    private static final Kolom[] AKHIR_RANAP = {PENILAIAN, RTL, INSTRUKSI, EVALUASI, PETUGAS};

    private final Component induk;
    private final JTable tabel;
    private final Layanan layanan;
    private final Map<Kolom, JTextComponent> editor;
    private final PenandaKoreksi<Entri, Kolom> penanda;

    public PenandaKoreksiSoap(Component induk, JTable tabel, Layanan layanan,
            Map<Kolom, JTextComponent> masukan) {
        this.induk = induk;
        this.tabel = tabel;
        this.layanan = layanan;
        this.editor = Map.copyOf(masukan);
        this.penanda = new PenandaKoreksi<>(induk, tabel, "Riwayat koreksi SOAP", this::entriTerpilih,
                editor, KoreksiSoap::bacaPenanda, KoreksiSoap::bacaRiwayat);
        this.penanda.pasangPenandaDaftar(1, this::entriDariBarisModel,
                daftar -> KoreksiSoap.bacaDaftarTerkoreksi(layanan, daftar));
    }

    public boolean simpan(String noRawat, String tanggal, String jam, String kesadaran, String petugas) {
        int baris = tabel.getSelectedRow();
        if (baris < 0) return false;

        Entri entri = entri(baris);
        Map<Kolom, String> sebelum = new EnumMap<>(Kolom.class);
        sebelum.put(NO_RAWAT, entri.noRawat);
        sebelum.put(TANGGAL, entri.tanggal);
        sebelum.put(JAM, entri.jam);
        salinTabel(sebelum, baris, 6, KOLOM_AWAL);
        salinTabel(sebelum, baris, 18, layanan == Layanan.RALAN ? AKHIR_RALAN : AKHIR_RANAP);

        Map<Kolom, String> masukan = new EnumMap<>(Kolom.class);
        editor.forEach((kolom, bagian) -> masukan.put(kolom, bagian.getText()));
        masukan.put(NO_RAWAT, noRawat);
        masukan.put(TANGGAL, tanggal);
        masukan.put(JAM, jam);
        masukan.put(KESADARAN, kesadaran);
        if (petugas != null) masukan.put(PETUGAS, petugas);

        if (!KoreksiSoap.adaPerubahan(sebelum, masukan)) {
            JOptionPane.showMessageDialog(induk, "Belum ada perubahan pada entri SOAP.");
            return false;
        }
        String akun = akses.getkode();
        String ip = akses.getalamatip();
        String alasan = DialogRiwayatKoreksiSoap.mintaAlasan(induk);
        if (alasan == null || !masihDipilih(entri, akun)) return false;
        try {
            KoreksiSoap.simpan(entri, sebelum, masukan, akun, ip, alasan);
            return true;
        } catch (KoreksiSoap.CatatanBerubah e) {
            JOptionPane.showMessageDialog(induk, e.getMessage(), "Koreksi SOAP", JOptionPane.WARNING_MESSAGE);
        } catch (SQLException | IllegalArgumentException e) {
            catatKesalahan("menyimpan", e);
            JOptionPane.showMessageDialog(induk, "Koreksi SOAP gagal disimpan. Periksa nilai, koneksi database, "
                    + "dan pemasangan tabel riwayat.", "Koreksi SOAP", JOptionPane.ERROR_MESSAGE);
        }
        return false;
    }

    public void tampilkan() {
        penanda.tampilkan();
    }

    private Entri entriTerpilih() {
        int baris = tabel.getSelectedRow();
        return baris < 0 ? null : entri(baris);
    }

    private boolean masihDipilih(Entri entri, String akun) {
        int baris = tabel.getSelectedRow();
        return baris >= 0 && entri.equals(entri(baris)) && Objects.equals(akun, akses.getkode())
                && tabel.isShowing();
    }

    private Entri entri(int baris) {
        return entriDariBarisModel(tabel.convertRowIndexToModel(baris));
    }

    private Entri entriDariBarisModel(int baris) {
        return new Entri(layanan, nilaiModel(baris, 1), nilaiModel(baris, 4), nilaiModel(baris, 5));
    }

    private String nilaiModel(int baris, int kolom) {
        return Objects.toString(tabel.getModel().getValueAt(baris, kolom), null);
    }

    private void salinTabel(Map<Kolom, String> hasil, int baris, int mulai, Kolom[] daftar) {
        for (int i = 0; i < daftar.length; i++) hasil.put(daftar[i], nilaiTabel(baris, mulai + i));
    }

    private String nilaiTabel(int baris, int kolom) {
        Object nilai = tabel.getValueAt(baris, kolom);
        return nilai == null ? null : nilai.toString();
    }

    private static void catatKesalahan(String aksi, Throwable e) {
        String rincian = e instanceof SQLException ? ((SQLException) e).getSQLState() : e.getClass().getSimpleName();
        System.err.println("Koreksi SOAP gagal " + aksi + " (" + rincian + ")");
    }

}
