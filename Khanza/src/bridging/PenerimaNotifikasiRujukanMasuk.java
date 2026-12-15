package bridging;

import fungsi.koneksiDB;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Pengaturan penerima mengacu pada ID autentikasi, termasuk bagi Admin Utama. */
final class PenerimaNotifikasiRujukanMasuk {
    static final String ADMIN = "Admin";
    static final String PENGGUNA = "Pengguna";
    private static final String IZIN_PENGGUNA = "(registrasi='true' OR kamar_inap='true' OR igd='true')";

    static final class Akun {
        final String jenis;
        final String login;
        final boolean aktif;
        final boolean izinInbox;

        Akun(String jenis, String login, boolean aktif, boolean izinInbox) {
            this.jenis = jenis;
            this.login = login;
            this.aktif = aktif;
            this.izinInbox = izinInbox;
        }
    }

    private PenerimaNotifikasiRujukanMasuk() {}

    static boolean aktif(String jenis, String login) throws SQLException {
        String master = ADMIN.equals(jenis)
                ? "SELECT 1 FROM admin WHERE usere=AES_ENCRYPT(?,'nur')"
                : "SELECT 1 FROM user WHERE id_user=AES_ENCRYPT(?,'nur') AND " + IZIN_PENGGUNA;
        String sql = "SELECT 1 FROM rsaj_akun_notifikasi_rujukan_masuk "
                + "WHERE jenis_akun=? AND id_login=? AND aktif=1 AND EXISTS (" + master + ")";
        try (Connection koneksi = koneksiDB.condbTransaksi();
             PreparedStatement ps = koneksi.prepareStatement(sql)) {
            ps.setString(1, jenis);
            ps.setString(2, login);
            ps.setString(3, login);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    static List<Akun> daftar() throws SQLException {
        String sql = "SELECT a.jenis,a.login,COALESCE(p.aktif,0) AS aktif,a.izin FROM ("
                + "SELECT 'Admin' AS jenis,CONVERT(AES_DECRYPT(usere,'nur') USING utf8mb4) COLLATE utf8mb4_bin AS login,1 AS izin FROM admin "
                + "UNION SELECT 'Pengguna',CONVERT(AES_DECRYPT(id_user,'nur') USING utf8mb4) COLLATE utf8mb4_bin," + IZIN_PENGGUNA + " FROM user"
                + ") a LEFT JOIN rsaj_akun_notifikasi_rujukan_masuk p ON p.jenis_akun=a.jenis "
                + "AND p.id_login=a.login COLLATE utf8mb4_bin "
                + "WHERE a.login IS NOT NULL AND a.login<>'' ORDER BY a.jenis,a.login";
        List<Akun> hasil = new ArrayList<>();
        try (Connection koneksi = koneksiDB.condbTransaksi();
             PreparedStatement ps = koneksi.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) hasil.add(new Akun(rs.getString("jenis"), rs.getString("login"), rs.getBoolean("aktif"), rs.getBoolean("izin")));
        }
        return hasil;
    }

    static void simpan(Akun akun, boolean aktif) throws SQLException {
        String verifikasi = ADMIN.equals(akun.jenis)
                ? "SELECT 1 FROM admin WHERE usere=AES_ENCRYPT(?,'nur')"
                : "SELECT 1 FROM user WHERE id_user=AES_ENCRYPT(?,'nur')";
        if (aktif && PENGGUNA.equals(akun.jenis)) verifikasi += " AND " + IZIN_PENGGUNA;
        String sql = "INSERT INTO rsaj_akun_notifikasi_rujukan_masuk(jenis_akun,id_login,aktif) "
                + "SELECT ?,?,? FROM DUAL WHERE EXISTS (" + verifikasi + ") "
                + "ON DUPLICATE KEY UPDATE aktif=VALUES(aktif)";
        try (Connection koneksi = koneksiDB.condbTransaksi();
             PreparedStatement ps = koneksi.prepareStatement(sql)) {
            ps.setString(1, akun.jenis);
            ps.setString(2, akun.login);
            ps.setBoolean(3, aktif);
            ps.setString(4, akun.login);
            ps.executeUpdate();
        }
    }

    static boolean tabelBelumAda(SQLException ex) {
        return ex.getErrorCode() == 1146 || "42S02".equals(ex.getSQLState());
    }
}
