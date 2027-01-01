package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fungsi.akses;
import fungsi.koneksiDB;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

final class PengaitanRujukanElkhanza {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PengaitanRujukanElkhanza() { }

    static boolean pernahDilepas(String serviceRequest) {
        return !serviceRequest.isEmpty() && new fungsi.sekuel().cariInteger(
                "select count(*) from elkhanza_rujukan_masuk_lepas where id_servicerequest=?", serviceRequest) > 0;
    }

    static boolean simpan(String noRawat, String sr, String nomor, String task, String careplan,
            String faskes, String namaFaskes, boolean manual) {
        if (sr.isEmpty()) return false;
        try (Connection db = koneksiDB.condbTransaksi()) {
            db.setAutoCommit(false);
            try {
                try (PreparedStatement p = db.prepareStatement(
                        "select id_servicerequest from elkhanza_rujukan_masuk_lepas where id_servicerequest=? for update")) {
                    p.setString(1, sr);
                    try (ResultSet status = p.executeQuery()) {
                        if (status.next() && !manual) {
                            db.rollback();
                            return false;
                        }
                    }
                }
                try (PreparedStatement p = db.prepareStatement(
                        "insert into elkhanza_rujukan_masuk (no_rawat,id_servicerequest,no_rujukan_satusehat,"
                        + "id_task,id_careplan,id_faskes_perujuk,nm_faskes_perujuk,tanggal,nip) "
                        + "values (?,?,?,?,?,?,?,now(),?) on duplicate key update no_rawat=no_rawat")) {
                    String[] nilai = {noRawat, sr, nomor, task, careplan, faskes,
                        BridgingLogAPI.teks(namaFaskes, 150), akses.getkode()};
                    for (int i = 0; i < nilai.length; i++) p.setString(i + 1, nilai[i]);
                    p.executeUpdate();
                }
                try (PreparedStatement p = db.prepareStatement(
                        "select 1 from elkhanza_rujukan_masuk where no_rawat=? and id_servicerequest=?")) {
                    p.setString(1, noRawat);
                    p.setString(2, sr);
                    try (ResultSet row = p.executeQuery()) {
                        if (!row.next()) {
                            db.rollback();
                            return false;
                        }
                    }
                }
                if (manual) {
                    try (PreparedStatement p = db.prepareStatement(
                            "delete from elkhanza_rujukan_masuk_lepas where id_servicerequest=?")) {
                        p.setString(1, sr);
                        p.executeUpdate();
                    }
                }
                db.commit();
                return true;
            } catch (SQLException ex) {
                db.rollback();
                return false;
            }
        } catch (SQLException ex) {
            return false;
        }
    }

    static String sinkron(ApiSatuSehatRujukan api, String noRawat, String sr, String pasien, boolean tambah)
            throws SQLException, IOException {
        if (!sr.matches("[A-Za-z0-9.-]{1,64}") || pasien.isEmpty() || !terhubung(noRawat, sr)) {
            throw new IOException("Hubungan rujukan dan identitas pasien belum terverifikasi.");
        }
        String encounter = idEncounter(noRawat);
        if (encounter.isEmpty()) return "";
        if (!akses.getsatu_sehat_kirim_encounter()) throw new IOException("Gunakan akun dengan hak Kirim/Update Encounter.");
        if (!encounter.matches("[A-Za-z0-9.-]{1,64}")) throw new IOException("ID Encounter lokal tidak valid.");
        String jalur = "/Encounter/" + encounter;
        JsonNode data = api.kirim("GET", jalur, "");
        if (data == null) throw new IOException("Encounter belum dapat diperiksa: " + api.pesan);
        String subjek = data.path("subject").path("reference").asText();
        if (!"Encounter".equals(data.path("resourceType").asText()) || !sama(subjek, "Patient/" + pasien)) {
            throw new IOException("Encounter SATUSEHAT memiliki identitas pasien yang berbeda.");
        }
        JsonNode basedOn = data.path("basedOn");
        String rujukan = "ServiceRequest/" + sr;
        int posisi = -1;
        for (int i = 0; i < basedOn.size(); i++) {
            if (sama(basedOn.path(i).path("reference").asText(), rujukan)) {
                posisi = i;
                break;
            }
        }
        if ((tambah && posisi >= 0) || (!tambah && posisi < 0)) return encounter;

        ArrayNode patch = MAPPER.createArrayNode();
        uji(patch, "/subject/reference", subjek);
        String versi = data.path("meta").path("versionId").asText();
        if (!versi.isEmpty()) uji(patch, "/meta/versionId", versi);
        if (basedOn.isArray()) {
            patch.addObject().put("op", "test").put("path", "/basedOn").set("value", basedOn);
        }
        ObjectNode perubahan = patch.addObject();
        if (!tambah) {
            perubahan.put("op", "remove").put("path", "/basedOn/" + posisi);
        } else if (basedOn.isArray()) {
            perubahan.put("op", "add").put("path", "/basedOn/-").putObject("value").put("reference", rujukan);
        } else {
            perubahan.put("op", "add").put("path", "/basedOn").putArray("value").addObject().put("reference", rujukan);
        }
        if (api.kirim("PATCH", jalur, MAPPER.writeValueAsString(patch)) == null) {
            throw new IOException("Perubahan Encounter belum dapat dikonfirmasi: " + api.pesan);
        }
        return encounter;
    }

    static void lepas(ApiSatuSehatRujukan api, String noRawat, String sr, String pasien)
            throws SQLException, IOException {
        sinkron(api, noRawat, sr, pasien, false);
        try (Connection db = koneksiDB.condbTransaksi()) {
            db.setAutoCommit(false);
            try {
                try (PreparedStatement p = db.prepareStatement(
                        "insert into elkhanza_rujukan_masuk_lepas (id_servicerequest) values (?) "
                        + "on duplicate key update id_servicerequest=id_servicerequest")) {
                    p.setString(1, sr);
                    p.executeUpdate();
                }
                try (PreparedStatement p = db.prepareStatement(
                        "delete from elkhanza_rujukan_masuk where no_rawat=? and id_servicerequest=?")) {
                    p.setString(1, noRawat);
                    p.setString(2, sr);
                    if (p.executeUpdate() != 1) throw new SQLException("Hubungan rujukan sudah berubah.");
                }
                db.commit();
            } catch (SQLException ex) {
                db.rollback();
                throw ex;
            }
        }
    }

    private static boolean terhubung(String noRawat, String sr) throws SQLException {
        try (Connection db = koneksiDB.condbTransaksi();
             PreparedStatement p = db.prepareStatement(
                     "select 1 from elkhanza_rujukan_masuk where no_rawat=? and id_servicerequest=?")) {
            p.setString(1, noRawat);
            p.setString(2, sr);
            try (ResultSet row = p.executeQuery()) {
                return row.next();
            }
        }
    }

    private static String idEncounter(String noRawat) throws SQLException {
        try (Connection db = koneksiDB.condbTransaksi();
             PreparedStatement p = db.prepareStatement("select id_encounter from satu_sehat_encounter where no_rawat=?")) {
            p.setString(1, noRawat);
            try (ResultSet row = p.executeQuery()) {
                return row.next() ? java.util.Objects.toString(row.getString(1), "").trim() : "";
            }
        }
    }

    private static void uji(ArrayNode patch, String path, String nilai) {
        patch.addObject().put("op", "test").put("path", path).put("value", nilai);
    }

    private static boolean sama(String nilai, String target) {
        return nilai.equals(target) || nilai.endsWith("/" + target);
    }
}
