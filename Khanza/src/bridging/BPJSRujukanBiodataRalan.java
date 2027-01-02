package bridging;

import fungsi.koneksiDB;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Identitas yang ditampilkan di kartu pasien Rawat Jalan. */
final class BPJSRujukanBiodataRalan {
    private BPJSRujukanBiodataRalan() { }

    static final class Data {
        final String penjamin;
        final String nomorKartu;
        final String namaDokter;

        Data(String penjamin, String nomorKartu, String namaDokter) {
            this.penjamin = penjamin;
            this.nomorKartu = nomorKartu;
            this.namaDokter = namaDokter;
        }
    }

    static Data ambil(String rawat, String rm, String sep, String dokter) throws SQLException {
        String sql = "select pj.png_jawab,bs.no_kartu,d.nm_dokter from reg_periksa r "
                + "left join penjab pj on pj.kd_pj=r.kd_pj "
                + "left join bridging_sep bs on bs.no_rawat=r.no_rawat and bs.no_sep=? "
                + "left join dokter d on d.kd_dokter=? "
                + "where r.no_rawat=? and r.no_rkm_medis=?";
        try (Connection db = koneksiDB.condbTransaksi(); PreparedStatement baca = db.prepareStatement(sql)) {
            baca.setQueryTimeout(10);
            baca.setString(1, sep);
            baca.setString(2, dokter);
            baca.setString(3, rawat);
            baca.setString(4, rm);
            try (ResultSet row = baca.executeQuery()) {
                return row.next() ? new Data(row.getString(1), row.getString(2), row.getString(3))
                        : new Data("", "", "");
            }
        }
    }

    static String nikDokter(String dokter) throws SQLException {
        try (Connection db = koneksiDB.condbTransaksi();
                PreparedStatement baca = db.prepareStatement("select no_ktp from pegawai where nik=?")) {
            baca.setQueryTimeout(10);
            baca.setString(1, dokter);
            try (ResultSet row = baca.executeQuery()) {
                String nik = row.next() ? row.getString(1) : "";
                return nik == null ? "" : nik.trim();
            }
        }
    }
}
