package laporan;

import fungsi.koneksiDB;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.StringJoiner;

final class HaisLaporanPpi {
    private static final String RINCIAN = "rsaj_ppi_hais_rincian";
    private static final String KOLOM_LAMA = "tanggal,kd_ruangan,nm_ruangan,ETT,CVL,IVL,UC,VAP,IAD,PLEB,ISK,ILO,"
            + "HAP,Tinea,Scabies,DEKU,SPUTUM,DARAH,URINE,ANTIBIOTIK,TirahBaring,PsOperasi";
    private static final String KUNCI = " WHERE tanggal=? AND kd_ruangan=?";
    private static final DateTimeFormatter BULAN = DateTimeFormatter.ofPattern("MMMM uuuu", Locale.forLanguageTag("id-ID"));
    private static final String[] KELOMPOK = {"ISK", "Inf. Luka Operasi", "Pneumonia", "Sepsis", "Dekubitus",
            "Plebitis", "Transfusi", "Lain-lain"};
    private static final String[] PENYEBUT = {"Pasien Kateter", "Pasien Operasi", "Semua Pasien", "Semua Pasien",
            "Semua Pasien", "Pasien Infus & Injeksi", "Pemasangan Transfusi", "Pasien Berisiko"};

    enum Isian {
        KATETER("pasien_kateter", "ISK · Pasien kateter"),
        PNEUMONIA("kasus_pneumonia", "Pneumonia · Kasus infeksi"),
        PNEUMONIA_PASIEN("pasien_pneumonia", "Pneumonia · Semua pasien"),
        SEPSIS("kasus_sepsis", "Sepsis · Kasus infeksi"),
        SEPSIS_PASIEN("pasien_sepsis", "Sepsis · Semua pasien"),
        DEKUBITUS("kasus_dekubitus", "Dekubitus · Kasus infeksi"),
        DEKUBITUS_PASIEN("pasien_dekubitus", "Dekubitus · Semua pasien"),
        INFUS("pasien_infus_injeksi", "Plebitis · Pasien infus & injeksi"),
        TRANSFUSI("kasus_transfusi", "Transfusi · Kasus infeksi"),
        TRANSFUSI_PASANG("pemasangan_transfusi", "Transfusi · Pemasangan"),
        LAIN("kasus_lain", "Lain-lain · Kasus infeksi"),
        BERISIKO("pasien_berisiko", "Lain-lain · Pasien berisiko");

        final String kolom;
        final String label;

        Isian(String kolom, String label) {
            this.kolom = kolom;
            this.label = label;
        }
    }

    private static String rincian(Isian isian) { return "r." + isian.kolom; }
    private static final String[] SUMBER = {"h.ISK", rincian(Isian.KATETER), "h.ILO", "h.PsOperasi",
            rincian(Isian.PNEUMONIA), rincian(Isian.PNEUMONIA_PASIEN), rincian(Isian.SEPSIS), rincian(Isian.SEPSIS_PASIEN),
            rincian(Isian.DEKUBITUS), rincian(Isian.DEKUBITUS_PASIEN), "h.PLEB", rincian(Isian.INFUS),
            rincian(Isian.TRANSFUSI), rincian(Isian.TRANSFUSI_PASANG), rincian(Isian.LAIN), rincian(Isian.BERISIKO)};

    private HaisLaporanPpi() {}

    static Integer[] kosong() { return new Integer[Isian.values().length]; }

    static Integer[] rincianHarian(String tanggal, String ruang) throws SQLException {
        Integer[] angka = kosong();
        try (Connection db = koneksiDB.condbTransaksi();
             PreparedStatement ps = db.prepareStatement("SELECT " + kolomRincian() + " FROM " + RINCIAN + KUNCI)) {
            ps.setString(1, tanggal);
            ps.setString(2, ruang);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    for (int i = 0; i < angka.length; i++) {
                        int nilai = rs.getInt(i + 1);
                        angka[i] = rs.wasNull() ? null : nilai;
                    }
                }
            }
        }
        return angka;
    }

    static void simpan(String[] data, Integer[] rincian, String tanggalLama, String ruangLama) throws SQLException {
        try (Connection db = koneksiDB.condbTransaksi()) {
            db.setAutoCommit(false);
            try {
                if (tanggalLama == null) {
                    // Kunci rincian unik sebelum pemeriksaan agar dua klien tidak menambah hari dan ruang yang sama.
                    simpanRincian(db, data[0], data[1], rincian);
                    if (jumlahKunci(db, data[0], data[1]) != 0) {
                        throw new SQLException("Data pada tanggal dan ruangan ini sudah ada.", "23000", 1062);
                    }
                    try (PreparedStatement ps = db.prepareStatement("INSERT INTO data_HAIs (" + KOLOM_LAMA
                            + ") VALUES (" + slot(data.length) + ")")) {
                        atur(ps, data);
                        ps.executeUpdate();
                    }
                } else {
                    pastikanSatuBaris(db, tanggalLama, ruangLama);
                    if (!tanggalLama.equals(data[0]) || !ruangLama.equalsIgnoreCase(data[1])) {
                        simpanRincian(db, data[0], data[1], rincian);
                        if (jumlahKunci(db, data[0], data[1]) != 0) {
                            throw new SQLException("Data pada tanggal dan ruangan tujuan sudah ada.", "23000", 1062);
                        }
                        hapusRincian(db, tanggalLama, ruangLama);
                    } else {
                        simpanRincian(db, data[0], data[1], rincian);
                    }
                    StringJoiner set = new StringJoiner(",");
                    for (String kolom : KOLOM_LAMA.split(",")) set.add(kolom + "=?");
                    try (PreparedStatement ps = db.prepareStatement("UPDATE data_HAIs SET " + set + KUNCI)) {
                        atur(ps, data);
                        ps.setString(data.length + 1, tanggalLama);
                        ps.setString(data.length + 2, ruangLama);
                        ps.executeUpdate();
                    }
                }
                db.commit();
            } catch (SQLException | RuntimeException e) {
                db.rollback();
                throw e;
            }
        }
    }

    static void hapus(String tanggal, String ruang) throws SQLException {
        try (Connection db = koneksiDB.condbTransaksi()) {
            db.setAutoCommit(false);
            try {
                pastikanSatuBaris(db, tanggal, ruang);
                try (PreparedStatement ps = db.prepareStatement("DELETE FROM data_HAIs" + KUNCI)) {
                    ps.setString(1, tanggal);
                    ps.setString(2, ruang);
                    ps.executeUpdate();
                }
                hapusRincian(db, tanggal, ruang);
                db.commit();
            } catch (SQLException | RuntimeException e) {
                db.rollback();
                throw e;
            }
        }
    }

    private static void pastikanSatuBaris(Connection db, String tanggal, String ruang) throws SQLException {
        if (jumlahKunci(db, tanggal, ruang) != 1) {
            throw new SQLException("Data berubah atau kunci tanggal dan ruangan tercatat ganda. Muat ulang daftar.");
        }
    }

    private static int jumlahKunci(Connection db, String tanggal, String ruang) throws SQLException {
        try (PreparedStatement ps = db.prepareStatement("SELECT tanggal FROM data_HAIs" + KUNCI + " FOR UPDATE")) {
            ps.setString(1, tanggal);
            ps.setString(2, ruang);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return 0;
                return rs.next() ? 2 : 1;
            }
        }
    }

    private static void simpanRincian(Connection db, String tanggal, String ruang, Integer[] angka) throws SQLException {
        StringJoiner ubah = new StringJoiner(",");
        for (Isian isian : Isian.values()) ubah.add(isian.kolom + "=VALUES(" + isian.kolom + ")");
        try (PreparedStatement ps = db.prepareStatement("INSERT INTO " + RINCIAN + " (tanggal,kd_ruangan," + kolomRincian()
                + ") VALUES (" + slot(angka.length + 2) + ") ON DUPLICATE KEY UPDATE " + ubah)) {
            ps.setString(1, tanggal);
            ps.setString(2, ruang);
            for (int i = 0; i < angka.length; i++) {
                if (angka[i] == null) ps.setNull(i + 3, Types.INTEGER);
                else ps.setInt(i + 3, angka[i]);
            }
            ps.executeUpdate();
        }
    }

    private static void hapusRincian(Connection db, String tanggal, String ruang) throws SQLException {
        try (PreparedStatement ps = db.prepareStatement("DELETE FROM " + RINCIAN + KUNCI)) {
            ps.setString(1, tanggal);
            ps.setString(2, ruang);
            ps.executeUpdate();
        }
    }

    private static void atur(PreparedStatement ps, String[] data) throws SQLException {
        for (int i = 0; i < data.length; i++) ps.setString(i + 1, data[i]);
    }

    private static String kolomRincian() {
        StringJoiner kolom = new StringJoiner(",");
        for (Isian isian : Isian.values()) kolom.add(isian.kolom);
        return kolom.toString();
    }

    private static String slot(int jumlah) {
        return String.join(",", java.util.Collections.nCopies(jumlah, "?"));
    }

    static List<Baris> rekap(YearMonth bulan, String namaRuang) throws SQLException {
        return rekap(bulan, namaRuang, LocalDateTime.now(ZoneId.of("Asia/Makassar")));
    }

    static List<Baris> rekap(YearMonth bulan, String namaRuang, LocalDateTime sekarang) throws SQLException {
        try (Connection db = koneksiDB.condbTransaksi()) {
            db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            db.setReadOnly(true);
            db.setAutoCommit(false);
            Map<String, Baris> hasil = rekapHais(db, bulan, namaRuang);
            Map<String, Long> keluar = SensusHarianRanap.jumlahKeluarPerBangsal(db, bulan, sekarang);
            gabungPasienKeluar(db, hasil, keluar, namaRuang);
            db.commit();
            List<Baris> urut = new ArrayList<>(hasil.values());
            urut.sort(Comparator.comparing(b -> b.nama, String.CASE_INSENSITIVE_ORDER));
            return urut;
        }
    }

    private static Map<String, Baris> rekapHais(Connection db, YearMonth bulan, String namaRuang) throws SQLException {
        String kode = teksSql("h.kd_ruangan");
        String nama = "COALESCE(NULLIF(" + teksSql("b.nm_bangsal") + ",''),NULLIF("
                + teksSql("h.nm_ruangan") + ",'')," + kode + ")";
        StringJoiner kolom = new StringJoiner(",");
        kolom.add(kode).add("MAX(" + nama + ")").add("COUNT(*)").add("COUNT(DISTINCT h.tanggal)");
        for (String sumber : SUMBER) kolom.add("SUM(" + sumber + ")").add("COUNT(" + sumber + ")");
        String sql = "SELECT " + kolom + " FROM data_HAIs h LEFT JOIN bangsal b ON " + teksSql("b.kd_bangsal") + "=" + kode
                + " LEFT JOIN " + RINCIAN + " r ON r.tanggal=h.tanggal AND r.kd_ruangan=" + kode
                + " WHERE h.tanggal>=? AND h.tanggal<?"
                + (namaRuang.isBlank() ? "" : " AND " + nama + "=?")
                + " GROUP BY " + kode;
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setString(1, bulan.atDay(1).toString());
            ps.setString(2, bulan.plusMonths(1).atDay(1).toString());
            if (!namaRuang.isBlank()) ps.setString(3, namaRuang);
            try (ResultSet rs = ps.executeQuery()) {
                Map<String, Baris> hasil = new LinkedHashMap<>();
                while (rs.next()) {
                    Baris baris = new Baris(rs.getString(2), rs.getLong(3));
                    if (baris.hari != rs.getLong(4)) {
                        throw new SQLException("Ada input HAIs ganda untuk tanggal dan ruangan yang sama pada " + baris.nama + ".");
                    }
                    for (int i = 0; i < SUMBER.length; i++) {
                        baris.jumlah[i + 1] = rs.getLong(5 + i * 2);
                        baris.terisi[i + 1] = rs.getLong(6 + i * 2);
                    }
                    hasil.put(normalisasiKode(rs.getString(1)), baris);
                }
                return hasil;
            }
        }
    }

    private static void gabungPasienKeluar(Connection db, Map<String, Baris> hasil, Map<String, Long> keluar, String namaRuang)
            throws SQLException {
        String sql = "SELECT kd_bangsal,COALESCE(NULLIF(TRIM(nm_bangsal),''),kd_bangsal) FROM bangsal";
        Map<String, String> namaBangsal = new LinkedHashMap<>();
        try (PreparedStatement ps = db.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) namaBangsal.put(normalisasiKode(rs.getString(1)), rs.getString(2));
        }
        for (Map.Entry<String, Long> entry : keluar.entrySet()) {
            String kode = normalisasiKode(entry.getKey());
            String nama = namaBangsal.getOrDefault(kode, entry.getKey());
            if (hasil.containsKey(kode) || namaRuang.isBlank() || nama.equalsIgnoreCase(namaRuang)) {
                hasil.computeIfAbsent(kode, key -> new Baris(nama, 0)).jumlah[0] += entry.getValue();
            }
        }
    }

    private static String normalisasiKode(String kode) {
        return kode.strip().toUpperCase(Locale.ROOT);
    }

    private static String teksSql(String kolom) {
        return "CONVERT(" + kolom + " USING utf8mb4) COLLATE utf8mb4_unicode_ci";
    }

    static final class Baris {
        final String nama;
        final long hari;
        final long[] jumlah = new long[SUMBER.length + 1];
        final long[] terisi = new long[SUMBER.length + 1];

        Baris(String nama, long hari) {
            this.nama = nama;
            this.hari = hari;
        }
    }

    static String html(YearMonth periode, List<Baris> data) {
        String judul = judul(periode);
        StringBuilder html = new StringBuilder("<!doctype html><html lang='id'><head><meta charset='UTF-8'><title>")
                .append(judul).append("</title><style>")
                .append("@page{size:A4 landscape;margin:9mm}body{font:12px Arial,sans-serif;color:#182331;margin:12px}")
                .append("h2{text-align:center;margin:8px 0 20px;font-size:18px}table{border-collapse:collapse;width:100%}")
                .append("th,td{border:1px solid #59636d;padding:5px;text-align:center}th{background:#eef2f6}")
                .append(".ruang{text-align:left;min-width:86px}.nomor{width:22px}.angka{min-width:24px}.total td{font-weight:bold;background:#eef2f6}")
                .append("thead{display:table-header-group}tr{break-inside:avoid}.catatan{font-size:10px;margin-top:10px}")
                .append("@media print{body{margin:0}h2{font-size:14pt}table{font-size:8pt}th,td{padding:4px}}")
                .append("</style></head><body><h2>").append(judul).append("</h2><table><thead>")
                .append("<tr><th class='nomor' rowspan='3'>No</th><th rowspan='3'>Ruangan</th>")
                .append("<th rowspan='3'>Pasien<br>Keluar</th><th colspan='16'>JENIS INFEKSI NOSOKOMIAL</th></tr><tr>");
        for (String k : KELOMPOK) html.append("<th colspan='2'>").append(aman(k)).append("</th>");
        html.append("</tr><tr>");
        for (String p : PENYEBUT) html.append("<th>Infeksi</th><th>").append(aman(p)).append("</th>");
        html.append("</tr><tr>");
        for (int i = 1; i <= 19; i++) html.append("<th>").append(i).append("</th>");
        html.append("</tr></thead><tbody>");
        long hari = 0;
        long[] jumlah = new long[SUMBER.length + 1];
        long[] terisi = new long[SUMBER.length + 1];
        int nomor = 0;
        for (Baris row : data) {
            html.append("<tr><td>").append(++nomor).append("</td><td class='ruang'>").append(aman(row.nama)).append("</td>");
            tambahAngka(html, row.jumlah, row.terisi, row.hari);
            html.append("</tr>");
            hari += row.hari;
            for (int i = 0; i < jumlah.length; i++) {
                jumlah[i] += row.jumlah[i];
                terisi[i] += row.terisi[i];
            }
        }
        if (data.isEmpty()) html.append("<tr><td colspan='19'>Belum ada input Data HAIs pada periode ini.</td></tr>");
        html.append("<tr class='total'><td colspan='2'>Jumlah</td>");
        tambahAngka(html, jumlah, terisi, hari);
        return html.append("</tr></tbody></table><p class='catatan'>")
                .append("– = belum dicatat. * = jumlah dari isian yang tersedia, masih ada rincian harian kosong.")
                .append("</p></body></html>").toString();
    }

    static String judul(YearMonth periode) {
        return "LAPORAN INFEKSI NOSOKOMIAL BULAN " + periode.format(BULAN).toUpperCase(Locale.forLanguageTag("id-ID"));
    }

    static String teksAngka(int kolom, long jumlah, long terisi, long hari) {
        if (kolom == 0) return Long.toString(jumlah);
        if (terisi == 0) return "–";
        return jumlah + (terisi < hari ? "*" : "");
    }

    private static void tambahAngka(StringBuilder html, long[] angka, long[] terisi, long hari) {
        for (int i = 0; i < angka.length; i++) {
            html.append("<td class='angka'>");
            html.append(teksAngka(i, angka[i], terisi[i], hari));
            html.append("</td>");
        }
    }

    private static String aman(String string) {
        return string.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String pesanGagal(SQLException e) {
        if (e.getErrorCode() == 1146) return "Tabel rincian PPI belum tersedia. Jalankan migrasi SQL pada database SIMRS.";
        if (e.getErrorCode() == 1054) return "Struktur data HAIs tidak cocok. Periksa kolom Data HAIs versi per ruangan RS AJJP.";
        if (e.getErrorCode() == 1062) return e.getMessage();
        if (e.getErrorCode() == 0) return e.getMessage();
        return "Data HAIs tidak dapat diproses. Kode database " + e.getErrorCode() + ".";
    }
}
