package keuangan;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Hak kelas SEP berdasarkan penanda kelas pada nama tarif, khusus jalur dokter yang diaktifkan pemanggil. */
public final class FilterVisiteBpjs {
    // Batas token mencegah Kelas I terbaca sebagai Kelas II/III, dan Kelas 1 sebagai Kelas 10.
    private static final Pattern KELAS = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(?:(?:kelas|kls)[\\s\\p{Z}._-]*([123]|III|II|I)|(VVIP|VIP))(?![\\p{L}\\p{N}])",
            Pattern.CASE_INSENSITIVE);
    // POSIX REGEXP (MySQL/MariaDB): perluas kandidat kelas kamar, lalu periksa hak di Java.
    private static final String POLA_SQL =
            "(^|[^[:alnum:]])((kelas|kls)[[:space:]._-]*([123]|iii|ii|i)|vvip|vip)([^[:alnum:]]|$)";

    private static String kelasAngka(String token) {
        if ("I".equalsIgnoreCase(token)) return "1";
        if ("II".equalsIgnoreCase(token)) return "2";
        if ("III".equalsIgnoreCase(token)) return "3";
        return token;
    }
    private final boolean aktif;
    private final String hak;

    private FilterVisiteBpjs(boolean aktif, String hak) {
        this.aktif = aktif;
        this.hak = hak == null ? "" : hak.trim();
    }

    public static FilterVisiteBpjs nonaktif() {
        return new FilterVisiteBpjs(false, "");
    }

    static FilterVisiteBpjs dariHak(String hak) {
        return new FilterVisiteBpjs(true, hak);
    }

    public static FilterVisiteBpjs ambil(Connection db, String noRawat, String kdPj) {
        if (!"BPJ".equalsIgnoreCase(kdPj == null ? "" : kdPj.trim())) {
            return nonaktif();
        }
        // Jangan memilih SEP secara arbitrer bila hak kelas pada beberapa SEP berbeda.
        try (PreparedStatement ps = db.prepareStatement(
                "select distinct trim(klsrawat) from bridging_sep where no_rawat=? and jnspelayanan='1'")) {
            ps.setString(1, noRawat);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return dariHak("");
                String hak = rs.getString(1);
                if (rs.next()) return dariHak("");
                return dariHak(hak);
            }
        } catch (SQLException e) {
            System.out.println("Filter hak kelas BPJS: " + e);
            return dariHak("");
        }
    }

    public boolean aktif() { return aktif; }
    public boolean hakValid() { return "1".equals(hak) || "2".equals(hak) || "3".equals(hak); }

    public boolean boleh(String nama) {
        if (!aktif || nama == null) return true;
        Matcher m = KELAS.matcher(nama);
        // Nama tanpa penanda kelas yang dikenali tetap mengikuti mekanisme lama.
        if (!m.find()) return true;
        if (!hakValid()) return false;
        do {
            // VIP/VVIP tidak termasuk hak kelas SEP 1-3. Jika beberapa penanda berbeda, tolak.
            if (m.group(2) != null || !hak.equals(kelasAngka(m.group(1)))) return false;
        } while (m.find());
        return true;
    }

    /** Buka kandidat bernama kelas lintas kelas kamar; nama tanpa penanda tetap memakai filter lama. */
    public String perluasFilterKelas(String sql) {
        if (!aktif) return sql;
        return sql.replace("jns_perawatan_inap.kelas='-')",
                "jns_perawatan_inap.kelas='-' or lower(jns_perawatan_inap.nm_perawatan) regexp "
                + "'" + POLA_SQL + "')");
    }

    /** Validasi khusus simpan baru dari kolom kode dokter. Tidak mengubah riwayat. */
    public static boolean bolehSimpanKode(Connection db, String noRawat, String kode) {
        try (PreparedStatement ps = db.prepareStatement(
                "select kd_pj from reg_periksa where no_rawat=?")) {
            ps.setString(1, noRawat);
            String kdPj;
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return true; // pertahankan validasi kunjungan yang sudah ada
                kdPj = rs.getString(1);
            }
            if (!"BPJ".equalsIgnoreCase(kdPj == null ? "" : kdPj.trim())) return true;
            try (PreparedStatement tarif = db.prepareStatement(
                    "select nm_perawatan from jns_perawatan_inap where kd_jenis_prw=?")) {
                tarif.setString(1, kode);
                try (ResultSet rs = tarif.executeQuery()) {
                    if (!rs.next()) return false;
                    String nama = rs.getString(1);
                    if (nama == null || !KELAS.matcher(nama).find()) return true;
                    return ambil(db, noRawat, kdPj).boleh(nama);
                }
            }
        } catch (SQLException e) {
            System.out.println("Validasi hak kelas BPJS: " + e);
            return false;
        }
    }
}
