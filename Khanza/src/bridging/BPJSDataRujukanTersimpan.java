package bridging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Detail yang tersimpan bersama nomor rujukan BPJS. */
final class BPJSDataRujukanTersimpan {
    private BPJSDataRujukanTersimpan() { }

    static SisruteService.InsertRujukanRequest untukHapus(Connection koneksi, String nomor, String operator)
            throws SQLException {
        SisruteService.InsertRujukanRequest data = new SisruteService.InsertRujukanRequest();
        data.user = operator;
        String identitas = "kode_faskes_satusehat,id_pasien_satusehat,kdppk_satusehat_tujuan,"
                + "kd_dokter_satusehat,encounter_reference,patient_instruction,keterangan_rujukan";
        String sql = "select " + identitas + ",kode_propinsi,nama_propinsi,kode_kabupaten,nama_kabupaten "
                + "from bridging_rujukan_satusehat where no_rujukan=?";
        try (PreparedStatement ps = koneksi.prepareStatement(sql)) {
            ps.setString(1, nomor);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    isiIdentitas(data, rs);
                    data.kodePropinsi = teks(rs.getString(8));
                    data.namaPropinsi = teks(rs.getString(9));
                    data.kodeKabupaten = teks(rs.getString(10));
                    data.namaKabupaten = teks(rs.getString(11));
                }
            }
        }
        if (!lengkap(data)) {
            String snapshot = "select " + identitas + " from bridging_rujukan_satusehat_form where no_rujukan_bpjs=?";
            try (PreparedStatement ps = koneksi.prepareStatement(snapshot)) {
                ps.setString(1, nomor);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) isiIdentitas(data, rs);
                }
            }
        }
        if (!lengkap(data)) {
            throw new SQLException("Identitas SATUSEHAT rujukan tersimpan belum lengkap untuk pembatalan.");
        }
        ArrayNode item = new ObjectMapper().createArrayNode();
        for (Kriteria kriteria : kriteria(koneksi, nomor)) {
            ObjectNode baris = item.addObject();
            baris.put("linkId", kriteria.linkId);
            baris.put("text", kriteria.pertanyaan);
            ObjectNode jawaban = baris.putArray("answer").addObject();
            if (kriteria.booleanValue != null) jawaban.put("valueBoolean", kriteria.booleanValue.booleanValue());
            else jawaban.put("valueString", kriteria.jawaban);
        }
        data.kriteriaJsonItem = item.toString();
        return data;
    }

    private static void isiIdentitas(SisruteService.InsertRujukanRequest data, ResultSet rs) throws SQLException {
        data.kodeFaskesSatuSehat = isiPertama(data.kodeFaskesSatuSehat, rs.getString(1));
        data.idPasienSatuSehat = isiPertama(data.idPasienSatuSehat, rs.getString(2));
        data.kdppkSatuSehatTujuanRujukan = isiPertama(data.kdppkSatuSehatTujuanRujukan, rs.getString(3));
        data.kdDokterSatuSehat = isiPertama(data.kdDokterSatuSehat, rs.getString(4));
        data.encounterReference = isiPertama(data.encounterReference, rs.getString(5));
        data.patientInstruction = isiPertama(data.patientInstruction, rs.getString(6));
        data.keteranganRujukan = isiPertama(data.keteranganRujukan, rs.getString(7));
    }

    private static boolean lengkap(SisruteService.InsertRujukanRequest data) {
        return !teks(data.kodeFaskesSatuSehat).isEmpty() && !teks(data.idPasienSatuSehat).isEmpty()
                && !teks(data.kdppkSatuSehatTujuanRujukan).isEmpty()
                && !teks(data.kdDokterSatuSehat).isEmpty() && !teks(data.encounterReference).isEmpty();
    }

    private static String isiPertama(String utama, String cadangan) {
        return teks(utama).isEmpty() ? teks(cadangan) : utama;
    }

    static List<Kriteria> kriteria(Connection koneksi, String nomor) throws SQLException {
        List<Kriteria> daftar = new ArrayList<>();
        String sql = "select link_id,pertanyaan,tipe,jawaban_boolean,jawaban_text "
                + "from bridging_kriteria_rujukan_satusehat where no_rujukan=? order by link_id";
        try (PreparedStatement ps = koneksi.prepareStatement(sql)) {
            ps.setString(1, nomor);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String linkId = teks(rs.getString(1));
                    if (linkId.isEmpty()) continue;
                    String pertanyaan = teks(rs.getString(2));
                    String jawaban = teks(rs.getString(5));
                    Boolean nilai = null;
                    if ("boolean".equalsIgnoreCase(rs.getString(3))) {
                        String booleanValue = teks(rs.getString(4));
                        if ("1".equals(booleanValue) || "true".equalsIgnoreCase(booleanValue)) nilai = true;
                        else if ("0".equals(booleanValue) || "false".equalsIgnoreCase(booleanValue)) nilai = false;
                        else continue;
                        jawaban = nilai ? "Ya" : "Tidak";
                    }
                    daftar.add(new Kriteria(linkId, pertanyaan, jawaban, nilai));
                }
            }
        }
        return daftar;
    }

    static void batalLokal(Connection database, String nomor, String operator, String alasan, String ip)
            throws SQLException {
        batalLokal(database, nomor, operator, alasan, ip, false);
    }

    static void hapusLokalRalan(Connection database, String nomor) throws SQLException {
        batalLokal(database, nomor, "", null, "", true);
    }

    private static void batalLokal(Connection database, String nomor, String operator, String alasan, String ip,
            boolean hapusRujukRalan) throws SQLException {
        database.setAutoCommit(false);
        try {
            if (alasan != null) {
                String bpjs = "no_sep,tglRujukan,tglRencanaKunjungan,ppkDirujuk,nm_ppkDirujuk,jnsPelayanan,"
                        + "catatan,diagRujukan,nama_diagRujukan,tipeRujukan,poliRujukan,nama_poliRujukan,no_rujukan,`user`";
                int diarsipkan = ubah(database, "insert into bridging_rujukan_bpjs_batal (" + bpjs
                        + ",user_batal,alasan_batal,ip_komputer) select " + bpjs
                        + ",?,?,? from bridging_rujukan_bpjs where no_rujukan=?", operator, alasan, ip, nomor);
                if (diarsipkan != 1) throw new SQLException("Data BPJS aktif tidak ditemukan saat menyimpan pembatalan.");
                String satuSehat = "no_rujukan,no_rujukan_satusehat,service_request_id,kode_faskes_satusehat,"
                        + "id_pasien_satusehat,kdppk_satusehat_tujuan,nama_faskes_tujuan,kd_dokter_satusehat,"
                        + "encounter_reference,patient_instruction,keterangan_rujukan,kode_propinsi,nama_propinsi,"
                        + "kode_kabupaten,nama_kabupaten,kode_poli_rujuk,created_at,update_at";
                arsip(database, "bridging_rujukan_satusehat", satuSehat, nomor);
                arsip(database, "bridging_kriteria_rujukan_satusehat",
                        "no_rujukan,link_id,pertanyaan,tipe,jawaban_boolean,jawaban_text", nomor);
            }
            ubah(database, "delete from bridging_kriteria_rujukan_satusehat where no_rujukan=?", nomor);
            ubah(database, "delete from bridging_rujukan_satusehat where no_rujukan=?", nomor);
            ubah(database, "delete from bridging_rujukan_satusehat_form where no_rujukan_bpjs=?", nomor);
            if (hapusRujukRalan) ubah(database, "delete from rujuk where no_rujuk=?", nomor);
            ubah(database, "delete from bridging_rujukan_bpjs where no_rujukan=?", nomor);
            database.commit();
        } catch (SQLException ex) {
            try { database.rollback(); }
            catch (SQLException rollback) { ex.addSuppressed(rollback); }
            throw ex;
        }
    }

    private static void arsip(Connection database, String tabel, String kolom, String nomor) throws SQLException {
        ubah(database, "insert into " + tabel + "_batal (" + kolom + ") select "
                + kolom + " from " + tabel + " where no_rujukan=?", nomor);
    }

    private static int ubah(Connection db, String sql, String... parameter) throws SQLException {
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) ps.setString(i + 1, parameter[i]);
            return ps.executeUpdate();
        }
    }

    private static String teks(String nilai) {
        return nilai == null ? "" : nilai.trim();
    }

    static final class Kriteria {
        final String linkId;
        final String pertanyaan;
        final String jawaban;
        final Boolean booleanValue;

        Kriteria(String linkId, String pertanyaan, String jawaban, Boolean booleanValue) {
            this.linkId = linkId;
            this.pertanyaan = pertanyaan;
            this.jawaban = jawaban;
            this.booleanValue = booleanValue;
        }
    }
}
