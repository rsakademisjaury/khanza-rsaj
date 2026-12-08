package laporan;

import fungsi.akses;
import fungsi.koneksiDB;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

final class HaisSurveilans {
    static final ZoneId WITA = ZoneId.of("Asia/Makassar");
    static final DateTimeFormatter WAKTU = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");
    static final String[] STATUS = {"MENUNGGU", "TERKONFIRMASI", "DITOLAK", "DIBATALKAN"};
    static final String MASUK = "kamar_inap.tgl_masuk";
    static final String KELUAR = "(kamar_inap.stts_pulang='-' OR kamar_inap.tgl_keluar>=?)";
    static final String RUANG_RAWAT = " FROM kamar_inap JOIN kamar ON kamar.kd_kamar=kamar_inap.kd_kamar"
            + " JOIN bangsal ON bangsal.kd_bangsal=kamar.kd_bangsal";
    static final String OPERASI = " FROM operasi o LEFT JOIN paket_operasi p ON p.kode_paket=o.kode_paket"
            + " LEFT JOIN rsaj_hais_operasi x ON x.no_rawat=o.no_rawat AND x.tgl_operasi=o.tgl_operasi"
            + " AND x.kode_paket=o.kode_paket";
    static final String KASUS = " FROM rsaj_hais_kasus c"
            + " JOIN reg_periksa r ON r.no_rawat=c.no_rawat JOIN pasien p ON p.no_rkm_medis=r.no_rkm_medis"
            + " LEFT JOIN bangsal b ON b.kd_bangsal=c.kd_bangsal";
    static final String KASUS_KOLOM = "SELECT c.*,p.nm_pasien,COALESCE(b.nm_bangsal,c.kd_bangsal,'') nama_ruang";

    enum Indikator {
        CAUTI("CAUTI", "Hari kateter urin menetap"),
        VAP("VAP", "Hari ventilator invasif"),
        CLABSI("CLABSI", "Hari kateter vena sentral"),
        SSI("SSI / IDO", "Tindakan operasi dipantau"),
        HAP("HAP", "Hari tirah baring"),
        FLEBITIS("Flebitis", "Hari infus perifer"),
        LAINNYA("Infeksi lainnya", "");

        final String label;
        final String penyebut;

        Indikator(String label, String penyebut) {
            this.label = label;
            this.penyebut = penyebut;
        }

        boolean terkaitAlat() {
            return this == CAUTI || this == VAP || this == CLABSI || this == FLEBITIS;
        }

        @Override public String toString() { return label; }
    }

    enum KelompokRuang {
        ICU("ICU"), HCU("HCU"), NICU_PERINATOLOGI("NICU / Perinatologi"), PICU("PICU");

        final String label;
        KelompokRuang(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    enum KelompokOperasi {
        ORIF_THR("Bedah ortopedi (ORIF / Total Hip Replacement)"), SEKSIO("Seksio sesarea"),
        APENDEKTOMI("Apendektomi"), HERNIOTOMI("Herniotomi"), KATARAK("Katarak"),
        CABG("CABG"), TUMOR_PAYUDARA("Tumor jinak payudara");

        final String label;
        KelompokOperasi(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    static final class Pasien {
        final String rawat;
        final String rm;
        final String nama;
        final LocalDate masuk;
        final LocalDate hariRawatTerakhir;

        Pasien(String rawat, String rm, String nama, LocalDate masuk,
                LocalDate hariRawatTerakhir) {
            this.rawat = rawat;
            this.rm = rm;
            this.nama = nama;
            this.masuk = masuk;
            this.hariRawatTerakhir = hariRawatTerakhir;
        }
    }
    static final class Ruang {
        final String kode;
        final String nama;
        final String kelompok;

        Ruang(String kode, String nama, String kelompok) {
            this.kode = kode;
            this.nama = nama;
            this.kelompok = kelompok;
        }

        @Override public String toString() { return nama + " (" + kode + ")"; }
    }
    static final class Sensus {
        final LocalDate tanggal;
        final String ruang;
        final boolean vent;
        final boolean cvc;
        final boolean urin;
        final boolean ivl;
        final boolean tirahBaring;
        final String pengubah;
        final int revisi;

        Sensus(LocalDate tanggal, String ruang, boolean vent, boolean cvc,
                boolean urin, boolean ivl, boolean tirahBaring, String pengubah,
                int revisi) {
            this.tanggal = tanggal;
            this.ruang = ruang;
            this.vent = vent;
            this.cvc = cvc;
            this.urin = urin;
            this.ivl = ivl;
            this.tirahBaring = tirahBaring;
            this.pengubah = pengubah;
            this.revisi = revisi;
        }
    }
    static final class Operasi {
        final String rawat;
        final LocalDateTime waktu;
        final String kode;
        final String nama;
        final String status;
        final String kelompok;
        final String alasan;

        Operasi(String rawat, LocalDateTime waktu, String kode, String nama,
                String status, String kelompok, String alasan) {
            this.rawat = rawat;
            this.waktu = waktu;
            this.kode = kode;
            this.nama = nama;
            this.status = status;
            this.kelompok = kelompok;
            this.alasan = alasan;
        }

        @Override public String toString() { return waktu.format(WAKTU) + " | " + nama + " (" + kode + ")"; }
    }
    static final class Dugaan {
        final Indikator indikator;
        final LocalDateTime onset;
        final String ruang;
        final boolean pascaPulang;
        final String ssi;
        final Operasi operasi;
        final LocalDateTime pasang;
        final LocalDateTime lepas;
        final String gejala;
        final String bukti;
        final String antibiotik;

        Dugaan(Indikator indikator, LocalDateTime onset, String ruang, boolean pascaPulang,
                String ssi, Operasi operasi, LocalDateTime pasang, LocalDateTime lepas,
                String gejala, String bukti, String antibiotik) {
            this.indikator = indikator;
            this.onset = onset;
            this.ruang = ruang;
            this.pascaPulang = pascaPulang;
            this.ssi = ssi;
            this.operasi = operasi;
            this.pasang = pasang;
            this.lepas = lepas;
            this.gejala = gejala;
            this.bukti = bukti;
            this.antibiotik = antibiotik;
        }

        String kunciEpisode() {
            if (operasi != null) return "O:" + operasi.waktu.format(WAKTU) + ":" + operasi.kode;
            return "D:" + onset.toLocalDate();
        }
    }
    static final class Kasus {
        final long id;
        final String rawat;
        final String pasien;
        final Indikator indikator;
        final LocalDateTime onset;
        final String ruang;
        final boolean pascaPulang;
        final String status;
        final String ssi;
        final LocalDateTime operasi;
        final String kodePaket;
        final LocalDateTime pasang;
        final LocalDateTime lepas;
        final String gejala;
        final String bukti;
        final String antibiotik;
        final String penginput;
        final String verifikator;
        final String verifikasi;
        final String pembatal;
        final String alasanBatal;

        Kasus(long id, String rawat, String pasien, Indikator indikator,
                LocalDateTime onset, String ruang, boolean pascaPulang, String status,
                String ssi, LocalDateTime operasi, String kodePaket, LocalDateTime pasang,
                LocalDateTime lepas, String gejala, String bukti, String antibiotik,
                String penginput, String verifikator, String verifikasi, String pembatal,
                String alasanBatal) {
            this.id = id;
            this.rawat = rawat;
            this.pasien = pasien;
            this.indikator = indikator;
            this.onset = onset;
            this.ruang = ruang;
            this.pascaPulang = pascaPulang;
            this.status = status;
            this.ssi = ssi;
            this.operasi = operasi;
            this.kodePaket = kodePaket;
            this.pasang = pasang;
            this.lepas = lepas;
            this.gejala = gejala;
            this.bukti = bukti;
            this.antibiotik = antibiotik;
            this.penginput = penginput;
            this.verifikator = verifikator;
            this.verifikasi = verifikasi;
            this.pembatal = pembatal;
            this.alasanBatal = alasanBatal;
        }
    }
    static final class Angka {
        final String kelompok;
        final Indikator indikator;
        final int kasus;
        final Integer hariAtauOperasi;
        final String catatan;

        Angka(String kelompok, Indikator indikator, int kasus, Integer hariAtauOperasi,
                String catatan) {
            this.kelompok = kelompok;
            this.indikator = indikator;
            this.kasus = kasus;
            this.hariAtauOperasi = hariAtauOperasi;
            this.catatan = catatan;
        }

        Double insiden() {
            return hariAtauOperasi == null || hariAtauOperasi == 0 ? null
                    : kasus * (indikator == Indikator.SSI ? 100.0 : 1000.0) / hariAtauOperasi;
        }
    }
    static final class Cakupan {
        final int pasien;
        final int episode;
        final int hari;

        Cakupan(int pasien, int episode, int hari) {
            this.pasien = pasien;
            this.episode = episode;
            this.hari = hari;
        }
    }
    static final class Arsip {
        final LocalDate tanggal;
        final String ruang;
        final int ett;
        final int cvl;
        final int ivl;
        final int uc;
        final int vap;
        final int iad;
        final int isk;
        final int ilo;
        final int hap;
        final int flebitis;

        Arsip(LocalDate tanggal, String ruang, int ett, int cvl,
                int ivl, int uc, int vap, int iad,
                int isk, int ilo, int hap, int flebitis) {
            this.tanggal = tanggal;
            this.ruang = ruang;
            this.ett = ett;
            this.cvl = cvl;
            this.ivl = ivl;
            this.uc = uc;
            this.vap = vap;
            this.iad = iad;
            this.isk = isk;
            this.ilo = ilo;
            this.hap = hap;
            this.flebitis = flebitis;
        }
    }
    static final class Rekap {
        final List<Angka> simar;
        final List<Angka> internal;
        final Cakupan cakupan;
        final int hariBelumSensus;
        final int bangsalBelumDipetakan;
        final int menunggu;
        final int operasiBelumDinilai;
        final int ssiBelumDinilai;

        Rekap(List<Angka> simar, List<Angka> internal, Cakupan cakupan, int hariBelumSensus,
                int bangsalBelumDipetakan, int menunggu, int operasiBelumDinilai, int ssiBelumDinilai) {
            this.simar = simar;
            this.internal = internal;
            this.cakupan = cakupan;
            this.hariBelumSensus = hariBelumSensus;
            this.bangsalBelumDipetakan = bangsalBelumDipetakan;
            this.menunggu = menunggu;
            this.operasiBelumDinilai = operasiBelumDinilai;
            this.ssiBelumDinilai = ssiBelumDinilai;
        }
    }
    private static final class Total {
        final int ventilator;
        final int cvc;
        final int urin;
        final int ivl;
        final int tirahBaring;

        Total(int ventilator, int cvc, int urin,
                int ivl, int tirahBaring) {
            this.ventilator = ventilator;
            this.cvc = cvc;
            this.urin = urin;
            this.ivl = ivl;
            this.tirahBaring = tirahBaring;
        }

        int penyebut(Indikator jenis) {
            return switch (jenis) {
                case CAUTI -> urin;
                case VAP -> ventilator;
                case CLABSI -> cvc;
                case HAP -> tirahBaring;
                case FLEBITIS -> ivl;
                default -> 0;
            };
        }
    }
    private static final class RekapKasus {
        final String ruang;
        final Indikator jenis;
        final int jumlah;

        RekapKasus(String ruang, Indikator jenis, int jumlah) {
            this.ruang = ruang;
            this.jenis = jenis;
            this.jumlah = jumlah;
        }
    }
    @FunctionalInterface private interface Baca<T> { T baca(ResultSet rs) throws SQLException; }

    private static <T> List<T> baca(Connection c, String sql, Baca<T> map, Object... nilai) throws SQLException {
        try (PreparedStatement ps = statement(c, sql, nilai); ResultSet rs = ps.executeQuery()) {
            List<T> hasil = new ArrayList<>();
            while (rs.next()) hasil.add(map.baca(rs));
            return hasil;
        }
    }

    private static PreparedStatement statement(Connection c, String sql, Object... nilai) throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);
        try {
            ps.setQueryTimeout(25);
            for (int i = 0; i < nilai.length; i++) {
                Object v = nilai[i];
                if (v instanceof LocalDateTime) ps.setString(i + 1, ((LocalDateTime) v).format(WAKTU));
                else if (v instanceof LocalDate) ps.setString(i + 1, v.toString());
                else ps.setObject(i + 1, v);
            }
            return ps;
        } catch (SQLException | RuntimeException e) {
            ps.close();
            throw e;
        }
    }

    private static int ubah(Connection c, String sql, Object... nilai) throws SQLException {
        try (PreparedStatement ps = statement(c, sql, nilai)) {
            return ps.executeUpdate();
        }
    }

    private static LocalDateTime waktu(ResultSet rs, String kolom) throws SQLException {
        java.sql.Timestamp ts = rs.getTimestamp(kolom);
        return ts == null ? null : ts.toLocalDateTime();
    }

    private static LocalDate hari(ResultSet rs, String kolom) throws SQLException {
        java.sql.Date dt = rs.getDate(kolom);
        return dt == null ? null : dt.toLocalDate();
    }

    static LocalDate hariIni() { return LocalDate.now(WITA); }
    static boolean bolehInput() { return akses.getdata_HAIs(); }
    static boolean bolehRekap() { return akses.getbulanan_HAIs(); }
    static boolean bolehKonfigurasi(boolean ipcn) { return ipcn || akses.getadmin(); }

    private static String petugas() throws SQLException {
        String kode = akses.getkode();
        if (kode == null || kode.isBlank()) throw new SQLException("Identitas akun petugas tidak ditemukan.");
        return kode;
    }

    private static boolean ipcn(Connection c) throws SQLException {
        return !baca(c, "SELECT 1 FROM rsaj_hais_ipcn WHERE kode_petugas=?", rs -> true, petugas()).isEmpty();
    }

    static boolean ipcn() throws SQLException {
        try (Connection c = koneksiDB.condbTransaksi()) { return ipcn(c); }
    }

    private static void wajib(boolean kondisi, String pesan) {
        if (!kondisi) throw new IllegalArgumentException(pesan);
    }

    private static void wajibTanggal(LocalDate tanggal) {
        wajib(tanggal != null && !tanggal.isAfter(hariIni()), "Tanggal tidak boleh melampaui hari ini.");
    }

    private static void wajibIPCN(Connection c) throws SQLException {
        wajib(ipcn(c), "Akun ini belum terdaftar sebagai IPCN untuk Data HAIs.");
    }

    static String pasienGabung(String rawat) throws SQLException {
        try (Connection c = koneksiDB.condbTransaksi()) {
            List<String> list = baca(c, "SELECT no_rawat2 FROM ranap_gabung WHERE no_rawat=?",
                    rs -> rs.getString(1), rawat);
            wajib(list.size() == 1, "Kunjungan pasien gabung tidak dapat ditentukan.");
            return list.get(0);
        }
    }

    static Pasien pasien(String rawat) throws SQLException {
        try (Connection c = koneksiDB.condbTransaksi()) {
            List<Pasien> list = baca(c, "SELECT r.no_rawat,r.no_rkm_medis,p.nm_pasien,"
                    + " COALESCE(MIN(NULLIF(k.tgl_masuk,'0000-00-00')),r.tgl_registrasi) masuk,"
                    + " CASE WHEN SUM(CASE WHEN k.stts_pulang='-' THEN 1 ELSE 0 END)>0"
                    + " THEN NULL ELSE MAX(NULLIF(k.tgl_keluar,'0000-00-00')) END rawat_terakhir"
                    + " FROM reg_periksa r JOIN pasien p ON p.no_rkm_medis=r.no_rkm_medis"
                    + " LEFT JOIN kamar_inap k ON k.no_rawat=r.no_rawat"
                    + " WHERE r.no_rawat=? GROUP BY r.no_rawat,r.no_rkm_medis,p.nm_pasien,r.tgl_registrasi",
                    rs -> new Pasien(rs.getString(1), rs.getString(2), rs.getString(3),
                            hari(rs, "masuk"), hari(rs, "rawat_terakhir")), rawat);
            wajib(!list.isEmpty(), "Kunjungan pasien tidak ditemukan.");
            return list.get(0);
        }
    }

    private static List<Ruang> ruangPasien(Connection c, String rawat, LocalDate hari, boolean riwayat)
            throws SQLException {
        String kolom = "SELECT DISTINCT bangsal.kd_bangsal,bangsal.nm_bangsal";
        String syarat = " WHERE kamar_inap.no_rawat=? AND " + MASUK + ">'0000-00-00'";
        Baca<Ruang> map = rs -> new Ruang(rs.getString(1), rs.getString(2), null);
        if (riwayat) return baca(c, kolom + RUANG_RAWAT + syarat + " ORDER BY 2", map, rawat);
        return baca(c, kolom + RUANG_RAWAT + syarat + " AND " + MASUK + "<=? AND " + KELUAR + " ORDER BY 2",
                map, rawat, hari, hari);
    }

    static List<Ruang> ruangPasien(String rawat, LocalDate hari, boolean riwayat) throws SQLException {
        try (Connection c = koneksiDB.condbTransaksi()) { return ruangPasien(c, rawat, hari, riwayat); }
    }

    static List<Ruang> ruang() throws SQLException {
        try (Connection c = koneksiDB.condbTransaksi()) { return ruang(c); }
    }

    private static List<Ruang> ruang(Connection c) throws SQLException {
        return baca(c, "SELECT b.kd_bangsal,b.nm_bangsal,m.kelompok FROM bangsal b"
                + " LEFT JOIN rsaj_hais_ruang_simar m ON m.kd_bangsal=b.kd_bangsal ORDER BY b.nm_bangsal",
                rs -> new Ruang(rs.getString(1), rs.getString(2), rs.getString(3)));
    }

    static void petaRuang(Ruang ruang, KelompokRuang kelompok) throws SQLException {
        try (Connection c = koneksiDB.condbTransaksi()) {
            wajib(bolehKonfigurasi(ipcn(c)), "Akses pemetaan ruangan tidak tersedia.");
            if (kelompok == null) {
                ubah(c, "DELETE FROM rsaj_hais_ruang_simar WHERE kd_bangsal=?", ruang.kode);
            } else {
                ubah(c, "INSERT INTO rsaj_hais_ruang_simar (kd_bangsal,kelompok,dicatat_oleh)"
                        + " VALUES (?,?,?) ON DUPLICATE KEY UPDATE kelompok=VALUES(kelompok),"
                        + " dicatat_oleh=VALUES(dicatat_oleh)", ruang.kode, kelompok.name(), petugas());
            }
        }
    }

    static List<Sensus> sensus(String rawat) throws SQLException {
        try (Connection c = koneksiDB.condbTransaksi()) {
            return baca(c, "SELECT * FROM rsaj_hais_sensus WHERE no_rawat=? ORDER BY tanggal DESC",
                    rs -> new Sensus(hari(rs, "tanggal"), rs.getString("kd_bangsal"),
                            rs.getBoolean("ventilator"), rs.getBoolean("cvc"), rs.getBoolean("kateter_urin"),
                            rs.getBoolean("infus_perifer"), rs.getBoolean("tirah_baring"),
                            rs.getString("diubah_oleh"), rs.getInt("revisi")), rawat);
        }
    }

    static void simpanSensus(Pasien pasien, Sensus data) throws SQLException {
        wajib(bolehInput(), "Anda tidak memiliki akses input HAIs.");
        wajibTanggal(data.tanggal);
        try (Connection c = koneksiDB.condbTransaksi()) {
            wajib(ruangPasien(c, pasien.rawat, data.tanggal, false).stream()
                    .anyMatch(ruang -> ruang.kode.equals(data.ruang)), "Ruangan tidak sesuai riwayat rawat pada tanggal sensus.");
            if (data.revisi == 0) {
                try {
                    ubah(c, "INSERT INTO rsaj_hais_sensus (no_rawat,tanggal,kd_bangsal,ventilator,cvc,"
                            + "kateter_urin,infus_perifer,tirah_baring,dicatat_oleh,diubah_oleh) VALUES (?,?,?,?,?,?,?,?,?,?)",
                            pasien.rawat, data.tanggal, data.ruang, data.vent, data.cvc, data.urin, data.ivl,
                            data.tirahBaring, petugas(), petugas());
                } catch (SQLException e) {
                    if (e.getErrorCode() == 1062) throw new IllegalArgumentException(
                            "Sensus tanggal ini sudah disimpan petugas lain. Muat ulang sensusnya.", e);
                    throw e;
                }
            } else {
                int berubah = ubah(c, "UPDATE rsaj_hais_sensus SET kd_bangsal=?,ventilator=?,cvc=?,kateter_urin=?,"
                        + "infus_perifer=?,tirah_baring=?,diubah_oleh=?,diubah_pada=NOW(),revisi=revisi+1"
                        + " WHERE no_rawat=? AND tanggal=? AND revisi=?", data.ruang, data.vent, data.cvc,
                        data.urin, data.ivl, data.tirahBaring, petugas(), pasien.rawat, data.tanggal, data.revisi);
                wajib(berubah == 1, "Sensus berubah di komputer lain. Muat ulang sebelum menyimpan.");
            }
        }
    }

    static List<Operasi> operasi(String rawat) throws SQLException {
        try (Connection c = koneksiDB.condbTransaksi()) {
            return daftarOperasi(c, " WHERE o.no_rawat=?", rawat);
        }
    }

    static List<Operasi> operasiPeriode(LocalDate awal, LocalDate akhir) throws SQLException {
        wajib(bolehRekap(), "Anda tidak memiliki akses laporan bulanan HAIs.");
        try (Connection c = koneksiDB.condbTransaksi()) {
            return daftarOperasi(c, " WHERE o.tgl_operasi>=? AND o.tgl_operasi<?",
                    awal.atStartOfDay(), akhir.plusDays(1).atStartOfDay());
        }
    }

    private static List<Operasi> daftarOperasi(Connection c, String syarat, Object... nilai) throws SQLException {
        return baca(c, "SELECT o.no_rawat,o.tgl_operasi,o.kode_paket,COALESCE(p.nm_perawatan,o.kode_paket) nama,"
                + " x.status,x.kelompok,x.alasan" + OPERASI + syarat + " ORDER BY o.tgl_operasi DESC,o.kode_paket",
                rs -> new Operasi(rs.getString(1), waktu(rs, "tgl_operasi"), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7)), nilai);
    }

    static List<Arsip> arsip(LocalDate awal, LocalDate akhir) throws SQLException {
        wajib(bolehRekap(), "Anda tidak memiliki akses laporan bulanan HAIs.");
        try (Connection c = koneksiDB.condbTransaksi();
             PreparedStatement ps = statement(c, "SELECT * FROM data_HAIs WHERE 1=0");
             ResultSet rs = ps.executeQuery()) {
            boolean perRuangan = false;
            for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                if ("kd_ruangan".equalsIgnoreCase(rs.getMetaData().getColumnLabel(i))) perRuangan = true;
            }
            String ruang = perRuangan ? "COALESCE(b.nm_bangsal,h.kd_ruangan,'')"
                    : "COALESCE(b.nm_bangsal,h.kd_kamar,'')";
            String gabung = perRuangan ? " LEFT JOIN bangsal b ON b.kd_bangsal=h.kd_ruangan"
                    : " LEFT JOIN kamar k ON k.kd_kamar=h.kd_kamar LEFT JOIN bangsal b ON b.kd_bangsal=k.kd_bangsal";
            return baca(c, "SELECT h.tanggal," + ruang + ",SUM(h.ETT),SUM(h.CVL),SUM(h.IVL),SUM(h.UC),"
                    + "SUM(h.VAP),SUM(h.IAD),SUM(h.ISK),SUM(h.ILO),SUM(h.HAP),SUM(h.PLEB) FROM data_HAIs h"
                    + gabung + " WHERE h.tanggal BETWEEN ? AND ? GROUP BY h.tanggal," + ruang + " ORDER BY h.tanggal,2",
                    r -> new Arsip(hari(r, "tanggal"), r.getString(2), r.getInt(3), r.getInt(4), r.getInt(5),
                            r.getInt(6), r.getInt(7), r.getInt(8), r.getInt(9), r.getInt(10),r.getInt(11),r.getInt(12)),
                    awal, akhir);
        }
    }

    private static boolean operasiTersedia(Connection c, Operasi operasi) throws SQLException {
        return !baca(c, "SELECT 1 FROM operasi WHERE no_rawat=? AND tgl_operasi=? AND kode_paket=?",
                rs -> true, operasi.rawat, operasi.waktu, operasi.kode).isEmpty();
    }

    static void nilaiOperasi(Operasi operasi, KelompokOperasi kelompok, String alasan) throws SQLException {
        wajib(operasi != null, "Pilih tindakan operasi.");
        wajib(!alasan.isBlank() && alasan.length() <= 500, "Isi dasar penilaian operasi, maksimal 500 karakter.");
        try (Connection c = koneksiDB.condbTransaksi()) {
            wajibIPCN(c);
            wajib(operasiTersedia(c, operasi), "Tindakan operasi sudah tidak tersedia. Muat ulang.");
            ubah(c, "INSERT INTO rsaj_hais_operasi"
                    + " (no_rawat,tgl_operasi,kode_paket,kelompok,status,alasan,dinilai_oleh) VALUES (?,?,?,?,?,?,?)"
                    + " ON DUPLICATE KEY UPDATE kelompok=VALUES(kelompok),status=VALUES(status),alasan=VALUES(alasan),"
                    + " dinilai_oleh=VALUES(dinilai_oleh),dinilai_pada=NOW()",
                    operasi.rawat, operasi.waktu, operasi.kode, kelompok == null ? null : kelompok.name(),
                    kelompok == null ? "DIKECUALIKAN" : "PANTAU", alasan, petugas());
        }
    }

    static void simpanDugaan(Pasien pasien, Dugaan data) throws SQLException {
        wajib(bolehInput(), "Anda tidak memiliki akses input HAIs.");
        wajibTanggal(data.onset.toLocalDate());
        wajib(!data.onset.isAfter(LocalDateTime.now(WITA)), "Waktu onset tidak boleh melampaui waktu sekarang.");
        wajib(pasien.masuk == null || !data.onset.toLocalDate().isBefore(pasien.masuk),
                "Tanggal onset lebih awal dari kunjungan yang dipilih.");
        wajib(!data.gejala.isBlank() && data.gejala.length() <= 1000, "Isi temuan klinis, maksimal 1.000 karakter.");
        wajib(data.bukti.length() <= 1000 && data.antibiotik.length() <= 500, "Bukti atau terapi melampaui batas karakter.");
        if (data.pascaPulang) wajib(pasien.hariRawatTerakhir != null
                && !data.onset.toLocalDate().isBefore(pasien.hariRawatTerakhir),
                "Temuan pasca pulang memerlukan kunjungan yang sudah pulang dan tanggal yang sesuai.");
        if (data.indikator.terkaitAlat()) {
            wajib(data.pasang != null && !data.pasang.isAfter(data.onset), "Catat waktu pemasangan alat paling lambat saat onset.");
            wajib(data.lepas == null || (!data.lepas.isBefore(data.pasang) && !data.lepas.isAfter(LocalDateTime.now(WITA))),
                    "Waktu pelepasan alat harus sesudah pemasangan dan paling lambat sekarang.");
        }
        try (Connection c = koneksiDB.condbTransaksi()) {
            if (data.indikator == Indikator.SSI) {
                wajib(data.operasi != null && pasien.rawat.equals(data.operasi.rawat)
                        && !data.operasi.waktu.isAfter(data.onset) && operasiTersedia(c, data.operasi),
                        "Pilih tindakan operasi pasien yang dilakukan sebelum onset.");
                wajib(data.ssi != null, "Pilih klasifikasi infeksi daerah operasi.");
            }
            if (data.ruang != null) {
                wajib(ruangPasien(c, pasien.rawat, data.onset.toLocalDate(), data.pascaPulang)
                        .stream().anyMatch(r -> r.kode.equals(data.ruang)), "Ruangan tidak sesuai riwayat rawat pasien.");
            } else {
                wajib(data.indikator == Indikator.SSI, "Pilih bangsal untuk kasus ini.");
            }
            try {
                ubah(c, "INSERT INTO rsaj_hais_kasus (no_rawat,kd_bangsal,jenis,onset,pasca_pulang,klasifikasi_ssi,"
                        + "tgl_operasi,kode_paket,alat_pasang,alat_lepas,gejala,bukti,antimikroba,episode_aktif,dicatat_oleh)"
                        + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", pasien.rawat, data.ruang, data.indikator.name(),
                        data.onset, data.pascaPulang, data.ssi, data.operasi == null ? null : data.operasi.waktu,
                        data.operasi == null ? null : data.operasi.kode, data.pasang, data.lepas, data.gejala, data.bukti,
                        data.antibiotik, data.kunciEpisode(), petugas());
            } catch (SQLException e) {
                if (e.getErrorCode() == 1062) throw new IllegalArgumentException(
                        "Sudah ada kasus aktif dengan indikator dan episode yang sama. Lihat riwayat kasus.", e);
                throw e;
            }
        }
    }

    private static Kasus kasus(ResultSet rs) throws SQLException {
        return new Kasus(rs.getLong("id"), rs.getString("no_rawat"), rs.getString("nm_pasien"),
                Indikator.valueOf(rs.getString("jenis")), waktu(rs, "onset"), rs.getString("nama_ruang"),
                rs.getBoolean("pasca_pulang"), rs.getString("status"), rs.getString("klasifikasi_ssi"),
                waktu(rs, "tgl_operasi"), rs.getString("kode_paket"), waktu(rs, "alat_pasang"), waktu(rs, "alat_lepas"),
                rs.getString("gejala"), rs.getString("bukti"), rs.getString("antimikroba"), rs.getString("dicatat_oleh"),
                rs.getString("verifikator"), rs.getString("catatan_verifikasi"), rs.getString("dibatalkan_oleh"),
                rs.getString("alasan_batal"));
    }

    static List<Kasus> kasusPasien(String rawat) throws SQLException {
        try (Connection c = koneksiDB.condbTransaksi()) {
            return baca(c, KASUS_KOLOM + KASUS + " WHERE c.no_rawat=? ORDER BY c.onset DESC,c.id DESC",
                    HaisSurveilans::kasus, rawat);
        }
    }

    static List<Kasus> register(LocalDate awal, LocalDate akhir, String status) throws SQLException {
        wajib(bolehRekap(), "Anda tidak memiliki akses laporan bulanan HAIs.");
        try (Connection c = koneksiDB.condbTransaksi()) {
            return baca(c, KASUS_KOLOM + KASUS
                    + " WHERE c.onset>=? AND c.onset<? AND (?='' OR c.status=?) ORDER BY c.onset,c.id",
                    HaisSurveilans::kasus, awal.atStartOfDay(), akhir.plusDays(1).atStartOfDay(), status, status);
        }
    }

    static void verifikasi(Kasus kasus, boolean konfirmasi, String alasan) throws SQLException {
        wajib(!alasan.isBlank() && alasan.length() <= 1000, "Isi dasar verifikasi, maksimal 1.000 karakter.");
        try (Connection c = koneksiDB.condbTransaksi()) {
            wajibIPCN(c);
            String tujuan = konfirmasi ? "TERKONFIRMASI" : "DITOLAK";
            int berubah = ubah(c, "UPDATE rsaj_hais_kasus SET status=?,verifikator=?,verifikasi_pada=NOW(),"
                    + "catatan_verifikasi=?,episode_aktif=CASE WHEN ?='DITOLAK' THEN NULL ELSE episode_aktif END"
                    + " WHERE id=? AND status='MENUNGGU'", tujuan, petugas(), alasan, tujuan, kasus.id);
            wajib(berubah == 1, "Kasus sudah diproses petugas lain. Muat ulang daftar.");
        }
    }

    static void batalkan(Kasus kasus, String alasan) throws SQLException {
        wajib(!alasan.isBlank() && alasan.length() <= 1000, "Isi alasan pembatalan, maksimal 1.000 karakter.");
        try (Connection c = koneksiDB.condbTransaksi()) {
            wajibIPCN(c);
            int berubah = ubah(c, "UPDATE rsaj_hais_kasus SET status='DIBATALKAN',episode_aktif=NULL,"
                    + "dibatalkan_oleh=?,dibatalkan_pada=NOW(),alasan_batal=?"
                    + " WHERE id=? AND status='TERKONFIRMASI'", petugas(), alasan, kasus.id);
            wajib(berubah == 1, "Status kasus telah berubah. Muat ulang daftar.");
        }
    }

    private static Map<String, Total> totalSensus(Connection c, LocalDate awal, LocalDate akhir) throws SQLException {
        Map<String, Total> data = new LinkedHashMap<>();
        baca(c, "SELECT s.kd_bangsal,SUM(s.ventilator),SUM(s.cvc),SUM(s.kateter_urin),"
                + "SUM(s.infus_perifer),SUM(s.tirah_baring) FROM rsaj_hais_sensus s"
                + " JOIN reg_periksa r ON r.no_rawat=s.no_rawat WHERE s.tanggal BETWEEN ? AND ? GROUP BY s.kd_bangsal",
                rs -> data.put(rs.getString(1), new Total(rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                        rs.getInt(6))), awal, akhir);
        return data;
    }

    private static int jumlah(Connection c, String sql, Object... nilai) throws SQLException {
        return baca(c, sql, rs -> rs.getInt(1), nilai).get(0);
    }

    private static Map<String, Integer> jumlahKelompok(Connection c, String sql, Object... nilai) throws SQLException {
        Map<String, Integer> hasil = new HashMap<>();
        baca(c, sql, rs -> hasil.put(rs.getString(1), rs.getInt(2)), nilai);
        return hasil;
    }

    private static int jumlahKasus(List<RekapKasus> daftar, Indikator jenis, Predicate<RekapKasus> filter) {
        return daftar.stream().filter(k -> k.jenis == jenis && filter.test(k)).mapToInt(k -> k.jumlah).sum();
    }

    private static int hariTanpaSensus(Connection c, LocalDate awal, LocalDate akhir) throws SQLException {
        Map<String, BitSet> hariRawat = new HashMap<>();
        baca(c, "SELECT kamar_inap.no_rawat,kamar_inap.tgl_masuk,CASE WHEN kamar_inap.stts_pulang='-'"
                + " THEN ? ELSE kamar_inap.tgl_keluar END tgl_akhir" + RUANG_RAWAT
                + " JOIN rsaj_hais_ruang_simar m ON m.kd_bangsal=bangsal.kd_bangsal"
                + " WHERE " + MASUK + ">'0000-00-00' AND " + MASUK + "<=? AND " + KELUAR, rs -> {
                    LocalDate masuk = hari(rs, "tgl_masuk"), keluar = hari(rs, "tgl_akhir");
                    int dari = (int) Math.max(0, ChronoUnit.DAYS.between(awal, masuk));
                    int sampai = (int) ChronoUnit.DAYS.between(awal, keluar.isAfter(akhir) ? akhir : keluar);
                    if (sampai >= dari) hariRawat.computeIfAbsent(rs.getString(1), k -> new BitSet()).set(dari, sampai + 1);
                    return null;
                }, akhir, akhir, awal);
        baca(c, "SELECT no_rawat,tanggal FROM rsaj_hais_sensus WHERE tanggal BETWEEN ? AND ?", rs -> {
            BitSet hari = hariRawat.get(rs.getString(1));
            if (hari != null) hari.clear((int) ChronoUnit.DAYS.between(awal, hari(rs, "tanggal")));
            return null;
        }, awal, akhir);
        return hariRawat.values().stream().mapToInt(BitSet::cardinality).sum();
    }

    static Rekap rekap(LocalDate awal, LocalDate akhir) throws SQLException {
        wajib(bolehRekap(), "Anda tidak memiliki akses laporan bulanan HAIs.");
        wajib(!akhir.isBefore(awal) && !akhir.isAfter(awal.plusYears(1).minusDays(1)), "Pilih periode hingga satu tahun.");
        LocalDateTime dari = awal.atStartOfDay(), sampai = akhir.plusDays(1).atStartOfDay();
        try (Connection c = koneksiDB.condbTransaksi()) {
            c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            c.setReadOnly(true);
            c.setAutoCommit(false);
            try {
                List<Ruang> ruang = ruang(c);
                Map<String, Total> sensus = totalSensus(c, awal, akhir);
                List<RekapKasus> kasus = baca(c, "SELECT c.kd_bangsal,c.jenis,COUNT(*)" + KASUS
                        + " WHERE c.onset>=? AND c.onset<? AND c.status='TERKONFIRMASI' GROUP BY c.kd_bangsal,c.jenis",
                        rs -> new RekapKasus(rs.getString(1), Indikator.valueOf(rs.getString(2)), rs.getInt(3)), dari, sampai);
                List<Angka> simar = new ArrayList<>();
                List<Angka> internal = new ArrayList<>();
                for (KelompokRuang kelompok : KelompokRuang.values()) {
                    List<String> anggota = ruang.stream().filter(r -> kelompok.name().equals(r.kelompok)).map(r -> r.kode).collect(java.util.stream.Collectors.toList());
                    for (Indikator jenis : List.of(Indikator.CAUTI, Indikator.VAP, Indikator.CLABSI)) {
                        boolean adaSensus = anggota.stream().anyMatch(sensus::containsKey);
                        int n = jumlahKasus(kasus, jenis, k -> k.ruang != null && anggota.contains(k.ruang));
                        Integer d = adaSensus ? anggota.stream().filter(sensus::containsKey)
                                .mapToInt(kode -> sensus.get(kode).penyebut(jenis)).sum() : null;
                        String catatan = anggota.isEmpty() ? "Belum dipetakan" : !adaSensus ? "Belum ada sensus" : "";
                        simar.add(new Angka(kelompok.label, jenis, n, d, catatan));
                    }
                }
                for (Ruang r : ruang) {
                    if (!sensus.containsKey(r.kode) && kasus.stream().noneMatch(k -> r.kode.equals(k.ruang))) continue;
                    for (Indikator jenis : Indikator.values()) {
                        int n = jumlahKasus(kasus, jenis, k -> r.kode.equals(k.ruang));
                        Total t = sensus.get(r.kode);
                        Integer d = t == null || jenis.penyebut.isEmpty() || jenis == Indikator.SSI ? null : t.penyebut(jenis);
                        internal.add(new Angka(r.nama, jenis, n, d, jenis == Indikator.SSI ? "Lihat rekap per operasi" : ""));
                    }
                }
                int ssiTanpaRuang = jumlahKasus(kasus, Indikator.SSI, k -> k.ruang == null);
                if (ssiTanpaRuang > 0) internal.add(new Angka("Tanpa bangsal", Indikator.SSI, ssiTanpaRuang, null, "Lihat rekap per operasi"));
                String tautOperasi = " LEFT JOIN rsaj_hais_operasi x ON x.no_rawat=c.no_rawat"
                        + " AND x.tgl_operasi=c.tgl_operasi AND x.kode_paket=c.kode_paket";
                Map<String, Integer> kasusSSI = jumlahKelompok(c, "SELECT x.kelompok,COUNT(*) FROM ("
                        + " SELECT DISTINCT x.kelompok,c.no_rawat,c.tgl_operasi FROM rsaj_hais_kasus c" + tautOperasi
                        + " WHERE c.jenis='SSI' AND c.status='TERKONFIRMASI' AND x.status='PANTAU'"
                        + " AND c.onset>=? AND c.onset<?) x GROUP BY x.kelompok", dari, sampai);
                Map<String, Integer> totalOperasi = jumlahKelompok(c, "SELECT x.kelompok,COUNT(*) FROM ("
                        + " SELECT DISTINCT x.kelompok,o.no_rawat,o.tgl_operasi" + OPERASI
                        + " WHERE x.status='PANTAU' AND o.tgl_operasi>=? AND o.tgl_operasi<?) x GROUP BY x.kelompok", dari, sampai);
                for (KelompokOperasi kategori : KelompokOperasi.values()) {
                    int n = kasusSSI.getOrDefault(kategori.name(), 0);
                    int d = totalOperasi.getOrDefault(kategori.name(), 0);
                    simar.add(new Angka(kategori.label, Indikator.SSI, n, d, d == 0 ? "Belum ada operasi yang masuk cakupan" : ""));
                }
                int tanpaSensus = hariTanpaSensus(c, awal, akhir);
                Cakupan cakupan = baca(c, "SELECT COUNT(DISTINCT r.no_rkm_medis),COUNT(DISTINCT s.no_rawat),COUNT(*)"
                        + " FROM rsaj_hais_sensus s JOIN reg_periksa r ON r.no_rawat=s.no_rawat WHERE s.tanggal BETWEEN ? AND ?",
                        rs -> new Cakupan(rs.getInt(1), rs.getInt(2), rs.getInt(3)), awal, akhir).get(0);
                int tanpaPeta = (int) ruang.stream().filter(r -> r.kelompok == null && (sensus.containsKey(r.kode)
                        || kasus.stream().anyMatch(k -> r.kode.equals(k.ruang) && k.jenis != Indikator.SSI))).count();
                int menunggu = jumlah(c, "SELECT COUNT(*) FROM rsaj_hais_kasus WHERE status='MENUNGGU' AND onset>=? AND onset<?", dari, sampai);
                int belumDinilai = jumlah(c, "SELECT COUNT(*)" + OPERASI + " WHERE o.tgl_operasi>=? AND o.tgl_operasi<? AND x.status IS NULL", dari, sampai);
                int ssiTakDinilai = jumlah(c, "SELECT COUNT(*) FROM rsaj_hais_kasus c" + tautOperasi
                        + " WHERE c.jenis='SSI' AND c.status='TERKONFIRMASI' AND c.onset>=? AND c.onset<? AND x.status IS NULL", dari, sampai);
                c.commit();
                return new Rekap(simar, internal, cakupan, tanpaSensus, tanpaPeta, menunggu, belumDinilai, ssiTakDinilai);
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    private HaisSurveilans() {}
}
