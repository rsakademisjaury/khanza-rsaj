package fungsi;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import fungsi.KoreksiRme.Riwayat;
import fungsi.KoreksiRme.VersiPenanda;

import static fungsi.KoreksiRme.UKURAN_KELOMPOK_DAFTAR;
import static fungsi.KoreksiRme.siap;

/** Penyimpanan riwayat koreksi untuk tabel pemeriksaan SOAP reguler. */
public final class KoreksiSoap {
    public enum Layanan {
        RALAN("ralan"), RANAP("ranap");

        private final String kode;
        private final String tabel;
        private final String kolomReferensi;

        Layanan(String kode) {
            this.kode = kode;
            tabel = "pemeriksaan_" + kode;
            kolomReferensi = "no_rawat_" + kode + ",tgl_" + kode + ",jam_" + kode;
        }

        private String kondisiReferensi() {
            return "no_rawat_" + kode + "=? and tgl_" + kode + "=? and jam_" + kode + "=?";
        }
    }

    public enum Kolom {
        NO_RAWAT("no_rawat", "Nomor rawat"),
        TANGGAL("tgl_perawatan", "Tanggal pemeriksaan"),
        JAM("jam_rawat", "Jam pemeriksaan"),
        SUHU("suhu_tubuh", "Suhu"),
        TENSI("tensi", "Tekanan darah"),
        NADI("nadi", "Nadi"),
        RESPIRASI("respirasi", "Frekuensi napas"),
        TINGGI("tinggi", "Tinggi badan"),
        BERAT("berat", "Berat badan"),
        SPO2("spo2", "SpO₂"),
        GCS("gcs", "GCS"),
        KESADARAN("kesadaran", "Kesadaran"),
        KELUHAN("keluhan", "Subjektif"),
        PEMERIKSAAN("pemeriksaan", "Objektif"),
        ALERGI("alergi", "Alergi"),
        LINGKAR_PERUT("lingkar_perut", "Lingkar perut"),
        RTL("rtl", "Rencana tindak lanjut"),
        PENILAIAN("penilaian", "Penilaian"),
        INSTRUKSI("instruksi", "Instruksi"),
        EVALUASI("evaluasi", "Evaluasi"),
        PETUGAS("nip", "Petugas pemeriksa");

        private final String nama;
        public final String label;

        Kolom(String nama, String label) {
            this.nama = nama;
            this.label = label;
        }

        private boolean narasi() {
            return switch (this) {
                case KELUHAN, PEMERIKSAAN, PENILAIAN, RTL, INSTRUKSI, EVALUASI -> true;
                default -> false;
            };
        }

        private static Kolom dariNama(String nama) {
            for (Kolom kolom : values()) {
                if (kolom.nama.equals(nama)) return kolom;
            }
            throw new IllegalArgumentException("Kolom koreksi SOAP tidak dikenali.");
        }
    }

    public static final class Entri {
        private final Layanan layanan;
        public final String noRawat;
        public final String tanggal;
        public final String jam;

        public Entri(Layanan layanan, String noRawat, String tanggal, String jam) {
            this.layanan = layanan;
            this.noRawat = noRawat;
            this.tanggal = tanggal;
            this.jam = jam;
        }

        @Override
        public boolean equals(Object objek) {
            if (!(objek instanceof Entri)) return false;
            Entri lain = (Entri) objek;
            return layanan == lain.layanan && Objects.equals(noRawat, lain.noRawat)
                    && Objects.equals(tanggal, lain.tanggal) && Objects.equals(jam, lain.jam);
        }

        @Override
        public int hashCode() {
            return Objects.hash(layanan, noRawat, tanggal, jam);
        }

        private int ikat(PreparedStatement ps, int posisi) throws SQLException {
            ps.setString(posisi++, noRawat);
            ps.setString(posisi++, tanggal);
            ps.setString(posisi++, jam);
            return posisi;
        }

        private Entri setelah(Map<Kolom, String> perubahan) {
            return new Entri(layanan, perubahan.getOrDefault(Kolom.NO_RAWAT, noRawat),
                    perubahan.getOrDefault(Kolom.TANGGAL, tanggal), perubahan.getOrDefault(Kolom.JAM, jam));
        }

        private String kondisiLog() {
            return "no_rawat=" + literal(noRawat) + " and tgl_perawatan=" + literal(tanggal)
                    + " and jam_rawat=" + literal(jam);
        }
    }

    public static final class CatatanBerubah extends SQLException {
        private static final long serialVersionUID = 1L;

        private CatatanBerubah() {
            super("Catatan SOAP sudah berubah. Cari ulang entri sebelum mengoreksi.");
        }
    }

    private static final String KONDISI_ENTRI = "no_rawat=? and tgl_perawatan=? and jam_rawat=?";

    private KoreksiSoap() {}

    public static boolean adaPerubahan(Map<Kolom, String> sebelum, Map<Kolom, String> masukan) {
        return masukan.entrySet().stream()
                .anyMatch(item -> !nilaiFormSama(sebelum.get(item.getKey()), item.getValue()));
    }

    public static void simpan(Entri entri, Map<Kolom, String> sebelum, Map<Kolom, String> masukan,
            String akun, String alamatIp, String alasan) throws SQLException {
        KoreksiRme.simpan(akun, alasan, koneksi -> {
            Map<Kolom, String> tersimpan = bacaEntri(koneksi, entri, sebelum, true);
            for (Kolom kolom : sebelum.keySet()) {
                if (!nilaiFormSama(sebelum.get(kolom), tersimpan.get(kolom))) {
                    throw new CatatanBerubah();
                }
            }

            Map<Kolom, String> perubahan = new EnumMap<>(Kolom.class);
            for (Map.Entry<Kolom, String> item : masukan.entrySet()) {
                if (!nilaiFormSama(tersimpan.get(item.getKey()), item.getValue())) {
                    perubahan.put(item.getKey(), item.getValue());
                }
            }
            if (!perubahan.isEmpty()) {
                long idEntri = pastikanReferensi(koneksi, entri);
                ubahEntri(koneksi, entri, perubahan);
                Map<Kolom, String> hasil = bacaEntri(koneksi, entri.setelah(perubahan), perubahan, false);
                if (!perubahan.equals(hasil)) {
                    throw new SQLException("Nilai yang disimpan berbeda dari input koreksi.");
                }
                simpanRiwayat(koneksi, entri, idEntri, tersimpan, hasil, akun, alasan);
                simpanTracking(koneksi, entri, hasil, akun, alamatIp);
            }
            return null;
        });
    }

    /** SOAP menggunakan nomor rawat, tanggal, dan jam untuk mengenali satu entri. */
    public static Set<Entri> bacaDaftarTerkoreksi(Layanan layanan, List<Entri> daftarEntri) throws SQLException {
        if (daftarEntri.isEmpty()) return Set.of();

        Set<Entri> hasil = new HashSet<>();
        try (Connection koneksi = koneksiDB.condbTransaksi()) {
            for (int awal = 0; awal < daftarEntri.size() && !Thread.currentThread().isInterrupted();
                    awal += UKURAN_KELOMPOK_DAFTAR) {
                List<Entri> kelompok = daftarEntri.subList(awal,
                        Math.min(awal + UKURAN_KELOMPOK_DAFTAR, daftarEntri.size()));
                String parameter = String.join(",", Collections.nCopies(kelompok.size(), "(?,?,?)"));
                String sql = "select " + layanan.kolomReferensi + " from rme_koreksi_entri e where ("
                        + layanan.kolomReferensi + ") in (" + parameter
                        + ") and exists (select 1 from rme_koreksi r where r.id_entri=e.id)";
                try (PreparedStatement ps = siap(koneksi, sql)) {
                    int posisi = 1;
                    for (Entri entri : kelompok) posisi = entri.ikat(ps, posisi);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            hasil.add(new Entri(layanan, rs.getString(1), rs.getString(2), rs.getString(3)));
                        }
                    }
                }
            }
        }
        return hasil;
    }

    public static Map<Kolom, VersiPenanda> bacaPenanda(Entri entri) throws SQLException {
        Map<Kolom, VersiPenanda> hasil = new EnumMap<>(Kolom.class);
        String sql = "select akhir.kolom, awal.nilai_lama, akhir.nilai_lama, akhir.nilai_baru "
                + "from (select min(r.id) awal, max(r.id) akhir from rme_koreksi_entri e "
                + "join rme_koreksi r on r.id_entri=e.id where " + entri.layanan.kondisiReferensi()
                + " group by r.kolom) versi join rme_koreksi awal on awal.id=versi.awal "
                + "join rme_koreksi akhir on akhir.id=versi.akhir";
        try (Connection koneksi = koneksiDB.condbTransaksi();
                PreparedStatement ps = siap(koneksi, sql)) {
            entri.ikat(ps, 1);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    hasil.put(Kolom.dariNama(rs.getString(1)),
                            new VersiPenanda(rs.getString(2), rs.getString(3), rs.getString(4)));
                }
            }
        }
        return hasil;
    }

    /** Kolom null menampilkan riwayat seluruh entri, termasuk perubahan tanggal dan penghapusan teks. */
    public static List<Riwayat> bacaRiwayat(Entri entri, Kolom kolom) throws SQLException {
        List<Riwayat> hasil = new ArrayList<>();
        String sql = "select r.kolom,r.nilai_lama,r.nilai_baru,r.waktu_koreksi,r.akun,r.alasan "
                + "from rme_koreksi_entri e join rme_koreksi r on r.id_entri=e.id where "
                + entri.layanan.kondisiReferensi() + (kolom == null ? "" : " and r.kolom=?")
                + " order by r.id desc";
        try (Connection koneksi = koneksiDB.condbTransaksi();
                PreparedStatement ps = siap(koneksi, sql)) {
            int posisi = entri.ikat(ps, 1);
            if (kolom != null) ps.setString(posisi, kolom.nama);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Kolom bagian = Kolom.dariNama(rs.getString(1));
                    hasil.add(new Riwayat(bagian.label, bagian.narasi(), rs.getString(2), rs.getString(3),
                            rs.getTimestamp(4), rs.getString(5), rs.getString(6)));
                }
            }
        }
        return hasil;
    }

    private static Map<Kolom, String> bacaEntri(Connection koneksi, Entri entri,
            Map<Kolom, String> daftar, boolean kunci) throws SQLException {
        StringJoiner kolom = new StringJoiner(",");
        daftar.keySet().forEach(item -> kolom.add(item.nama));
        String sql = "select " + kolom + " from " + entri.layanan.tabel + " where "
                + KONDISI_ENTRI + (kunci ? " for update" : "");
        try (PreparedStatement ps = siap(koneksi, sql)) {
            entri.ikat(ps, 1);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new CatatanBerubah();
                Map<Kolom, String> hasil = new EnumMap<>(Kolom.class);
                for (Kolom item : daftar.keySet()) hasil.put(item, rs.getString(item.nama));
                return hasil;
            }
        }
    }

    private static long pastikanReferensi(Connection koneksi, Entri entri) throws SQLException {
        String cari = "select id from rme_koreksi_entri where " + entri.layanan.kondisiReferensi();
        try (PreparedStatement ps = siap(koneksi, cari)) {
            entri.ikat(ps, 1);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong(1);
            }
        }
        String sql = "insert into rme_koreksi_entri (" + entri.layanan.kolomReferensi + ") values (?,?,?)";
        try (PreparedStatement ps = koneksi.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setQueryTimeout(8);
            entri.ikat(ps, 1);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) return rs.getLong(1);
            }
        }
        throw new SQLException("Identitas riwayat koreksi belum terbentuk.");
    }

    private static void ubahEntri(Connection koneksi, Entri entri, Map<Kolom, String> perubahan)
            throws SQLException {
        StringJoiner set = new StringJoiner(",");
        perubahan.keySet().forEach(kolom -> set.add(kolom.nama + "=?"));
        String sql = "update " + entri.layanan.tabel + " set " + set + " where " + KONDISI_ENTRI;
        try (PreparedStatement ps = siap(koneksi, sql)) {
            int posisi = 1;
            for (String nilai : perubahan.values()) ps.setString(posisi++, nilai);
            entri.ikat(ps, posisi);
            if (ps.executeUpdate() != 1) throw new CatatanBerubah();
        }
    }

    private static void simpanRiwayat(Connection koneksi, Entri entri, long idEntri,
            Map<Kolom, String> sebelum, Map<Kolom, String> sesudah, String akun, String alasan) throws SQLException {
        String idAksi = UUID.randomUUID().toString();
        String sql = "insert into rme_koreksi (id_entri,id_aksi,layanan,no_rawat,tgl_perawatan,"
                + "jam_rawat,kolom,nilai_lama,nilai_baru,akun,alasan) values (?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = siap(koneksi, sql)) {
            for (Map.Entry<Kolom, String> item : sesudah.entrySet()) {
                ps.setLong(1, idEntri);
                ps.setString(2, idAksi);
                ps.setString(3, entri.layanan.kode);
                entri.ikat(ps, 4);
                ps.setString(7, item.getKey().nama);
                ps.setString(8, sebelum.get(item.getKey()));
                ps.setString(9, item.getValue());
                ps.setString(10, akun);
                ps.setString(11, alasan);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private static void simpanTracking(Connection koneksi, Entri entri, Map<Kolom, String> perubahan,
            String akun, String alamatIp) throws SQLException {
        StringJoiner set = new StringJoiner(",");
        perubahan.forEach((kolom, nilai) -> set.add(kolom.nama + "=" + literal(nilai)));
        KoreksiRme.simpanTracking(koneksi, akun, alamatIp,
                "update " + entri.layanan.tabel + " set " + set + " where " + entri.kondisiLog());
    }

    private static String literal(String nilai) {
        return nilai == null ? "NULL" : "'" + nilai.replace("\\", "\\\\").replace("'", "''") + "'";
    }

    private static boolean nilaiFormSama(String kiri, String kanan) {
        return Objects.equals(kiri == null ? "" : kiri, kanan == null ? "" : kanan);
    }
}
