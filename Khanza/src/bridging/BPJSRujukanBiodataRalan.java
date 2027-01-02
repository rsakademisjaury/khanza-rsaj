package bridging;

import fungsi.koneksiDB;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Penjamin untuk kartu Identitas Pasien Rawat Jalan. */
final class BPJSRujukanBiodataRalan {
    private BPJSRujukanBiodataRalan() { }

    static String ambilPenjamin(String rawat, String rm) throws SQLException {
        String sql = "select pj.png_jawab from reg_periksa r "
                + "left join penjab pj on pj.kd_pj=r.kd_pj "
                + "where r.no_rawat=? and r.no_rkm_medis=?";
        try (Connection db = koneksiDB.condbTransaksi(); PreparedStatement baca = db.prepareStatement(sql)) {
            baca.setQueryTimeout(10);
            baca.setString(1, rawat);
            baca.setString(2, rm);
            try (ResultSet row = baca.executeQuery()) {
                return row.next() ? row.getString("png_jawab") : "";
            }
        }
    }
}
