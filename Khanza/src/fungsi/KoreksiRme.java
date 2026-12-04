package fungsi;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

/** Transaksi dan riwayat bersama untuk koreksi catatan klinis. */
public final class KoreksiRme {
    static final int UKURAN_KELOMPOK_DAFTAR = 250;

    private KoreksiRme() {}

    @FunctionalInterface
    public interface Pekerjaan<T> {
        T jalankan(Connection koneksi) throws SQLException;
    }

    public static class CatatanBerubah extends SQLException {
        private static final long serialVersionUID = 1L;

        public CatatanBerubah(String pesan) {
            super(pesan);
        }
    }

    public static final class Riwayat {
        public final String label, lama, baru, akun, alasan;
        public final boolean narasi;
        public final Timestamp waktu;

        public Riwayat(String label, boolean narasi, String lama, String baru, Timestamp waktu,
                String akun, String alasan) {
            this.label = label;
            this.narasi = narasi;
            this.lama = lama;
            this.baru = baru;
            this.waktu = waktu;
            this.akun = akun;
            this.alasan = alasan;
        }
    }

    public static final class VersiPenanda {
        public final String awal, sebelumnya, terkini;

        public VersiPenanda(String awal, String sebelumnya, String terkini) {
            this.awal = awal;
            this.sebelumnya = sebelumnya;
            this.terkini = terkini;
        }
    }

    public static final class Perubahan {
        public final String kolom, label, lama, baru;
        public final boolean narasi;

        public Perubahan(String kolom, String label, boolean narasi, String lama, String baru) {
            this.kolom = kolom;
            this.label = label;
            this.narasi = narasi;
            this.lama = lama;
            this.baru = baru;
        }
    }

    public static <T> T simpan(String akun, String alasan, Pekerjaan<T> pekerjaan) throws SQLException {
        if (alasan == null || alasan.isBlank() || alasan.length() > 500 || akun == null || akun.isBlank()) {
            throw new IllegalArgumentException("Identitas dan alasan koreksi diperlukan.");
        }
        return transaksi(pekerjaan);
    }

    private static <T> T transaksi(Pekerjaan<T> pekerjaan) throws SQLException {
        try (Connection koneksi = koneksiDB.condbTransaksi()) {
            koneksi.setAutoCommit(false);
            try {
                T hasil = pekerjaan.jalankan(koneksi);
                koneksi.commit();
                return hasil;
            } catch (SQLException | RuntimeException e) {
                try {
                    koneksi.rollback();
                } catch (SQLException gagalRollback) {
                    e.addSuppressed(gagalRollback);
                }
                throw e;
            }
        }
    }

    static void simpanRiwayat(Connection koneksi, String jenis, String kunci, List<Perubahan> perubahan,
            String akun, String alamatIp, String alasan) throws SQLException {
        simpanRiwayat(koneksi, jenis, "no_rawat", kunci, perubahan, akun, alamatIp, alasan);
    }

    private static void simpanRiwayat(Connection koneksi, String jenis, String kolomKunci, String kunci,
            List<Perubahan> perubahan, String akun, String alamatIp, String alasan) throws SQLException {
        String idAksi = UUID.randomUUID().toString();
        long id;
        String sql = "insert into rme_koreksi_aksi (id_aksi,jenis,kunci,akun,alasan) values (?,?,?,?,?)";
        try (PreparedStatement ps = siap(koneksi, sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, idAksi);
            ps.setString(2, jenis);
            ps.setString(3, kunci);
            ps.setString(4, akun);
            ps.setString(5, alasan);
            ps.executeUpdate();
            try (ResultSet kunciBaru = ps.getGeneratedKeys()) {
                if (!kunciBaru.next()) throw new SQLException("Identitas koreksi gagal dibuat.");
                id = kunciBaru.getLong(1);
            }
        }
        try (PreparedStatement ps = siap(koneksi, "insert into rme_koreksi_detail "
                + "(id_aksi,kolom,label,narasi,nilai_lama,nilai_baru) values (?,?,?,?,?,?)")) {
            for (Perubahan item : perubahan) {
                ps.setLong(1, id);
                ps.setString(2, item.kolom);
                ps.setString(3, item.label);
                ps.setBoolean(4, item.narasi);
                ps.setString(5, item.lama);
                ps.setString(6, item.baru);
                ps.addBatch();
            }
            ps.executeBatch();
        }
        simpanTracking(koneksi, akun, alamatIp, "koreksi " + jenis + " " + kolomKunci + "=" + kunci + " id_aksi=" + idAksi);
    }

    public enum JenisKlinis {
        RESUME_RALAN("resume_pasien", "no_rawat"),
        RESUME_RANAP("resume_pasien_ranap", "no_rawat"),
        TRIASE("data_triase_igd", "no_rawat"),
        KONSULTASI("konsultasi_medik", "no_permintaan");

        public final String tabel, kolomKunci;

        JenisKlinis(String tabel, String kolomKunci) {
            this.tabel = tabel;
            this.kolomKunci = kolomKunci;
        }
    }

    /** Nilai yang dilihat saat membuka entri dan nilai yang hendak disimpan. */
    public static final class IsianKlinis {
        public final String kolom, label, sebelum, sesudah;
        public final boolean narasi;

        public IsianKlinis(String kolom, String label, boolean narasi, String sebelum, String sesudah) {
            if (!kolom.matches("[a-z][a-z0-9_]*")) throw new IllegalArgumentException("Nama kolom tidak valid.");
            this.kolom = kolom;
            this.label = label;
            this.narasi = narasi;
            this.sebelum = sebelum;
            this.sesudah = sesudah;
        }
    }

    private static final String PESAN_DATA_BERUBAH =
            "Data sudah berubah atau tidak tersedia. Muat ulang dan pilih kembali catatan sebelum mengoreksi.";

    public static boolean adaPerubahanKlinis(List<IsianKlinis> isian) {
        return isian.stream().anyMatch(n -> !nilaiKlinisSama(n.kolom, n.sebelum, n.sesudah));
    }

    private static boolean nilaiKlinisSama(String kolom, String a, String b) {
        if (a == null) return b == null || b.isEmpty();
        if (b == null) return a.isEmpty();
        if (a.equals(b)) return true;
        // Connector/J 5 dapat mengembalikan akhiran .0 untuk kolom DATETIME.
        if (List.of("tanggal", "kontrol", "tgl_kunjungan", "tanggaltriase").contains(kolom)
                && a.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}(?:\\.0+)?")
                && b.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}(?:\\.0+)?")) {
            return a.substring(0, 19).equals(b.substring(0, 19));
        }
        return false;
    }

    public static boolean simpanKlinis(JenisKlinis jenis, String kunci, List<IsianKlinis> isian, String akun,
            String ip, String alasan, boolean bolehUbahPermintaanTerjawab) throws SQLException {
        if (jenis == JenisKlinis.TRIASE || isian.stream().anyMatch(n -> n.kolom.equals(jenis.kolomKunci))) {
            throw new IllegalArgumentException("Identitas catatan tidak boleh diperbarui lewat koreksi ini.");
        }
        return simpan(akun, alasan, koneksi -> {
            List<Perubahan> perubahan = ubahCatatan(koneksi, jenis.tabel, jenis.kolomKunci, kunci, isian,
                    jenis == JenisKlinis.KONSULTASI && !bolehUbahPermintaanTerjawab);
            if (perubahan.isEmpty()) return false;
            simpanRiwayat(koneksi, jenis.tabel, jenis.kolomKunci, kunci, perubahan, akun, ip, alasan);
            return true;
        });
    }

    public static boolean simpanJawabanKonsultasi(String noPermintaan, boolean sudahAda, List<IsianKlinis> isian,
            String akun, String ip, String alasan) throws SQLException {
        Pekerjaan<Boolean> kerja = koneksi -> {
            Map<String, String> permintaan = bacaBaris(koneksi, "konsultasi_medik", "no_permintaan",
                    noPermintaan, List.of("kd_dokter_dikonsuli"), true);
            if (permintaan.isEmpty()) throw new CatatanBerubah(PESAN_DATA_BERUBAH);
            if (!"Admin Utama".equals(akun) && !Objects.equals(akun, permintaan.get("kd_dokter_dikonsuli"))) {
                throw new CatatanBerubah("Hanya dokter yang dikonsuli yang dapat menyimpan jawaban.");
            }
            String tabel = "jawaban_konsultasi_medik";
            if (!sudahAda) {
                if (!bacaBaris(koneksi, tabel, "no_permintaan", noPermintaan, List.of("tanggal"), true).isEmpty()) {
                    throw new CatatanBerubah(PESAN_DATA_BERUBAH);
                }
                Map<String, String> nilai = new LinkedHashMap<>();
                isian.forEach(n -> nilai.put(n.kolom, n.sesudah));
                sisipBaris(koneksi, tabel, "no_permintaan", noPermintaan, nilai);
                verifikasiNilai(nilai, bacaBaris(koneksi, tabel, "no_permintaan", noPermintaan, nilai.keySet(), true));
                return true;
            }
            List<Perubahan> perubahan = ubahCatatan(koneksi, tabel, "no_permintaan", noPermintaan, isian, false)
                    .stream().map(n -> new Perubahan("jawaban_" + n.kolom, n.label, n.narasi, n.lama, n.baru))
                    .collect(Collectors.toList());
            if (perubahan.isEmpty()) return false;
            simpanRiwayat(koneksi, JenisKlinis.KONSULTASI.tabel, "no_permintaan", noPermintaan,
                    perubahan, akun, ip, alasan);
            return true;
        };
        return sudahAda ? simpan(akun, alasan, kerja) : transaksi(kerja);
    }

    private static List<Perubahan> ubahCatatan(Connection koneksi, String tabel, String pk, String kunci,
            List<IsianKlinis> isian, boolean cekBelumDijawab) throws SQLException {
        List<String> kolom = isian.stream().map(n -> n.kolom).collect(Collectors.toList());
        Map<String, String> lama = bacaBaris(koneksi, tabel, pk, kunci, kolom, true);
        if (lama.isEmpty() || isian.stream().anyMatch(n -> !nilaiKlinisSama(n.kolom, lama.get(n.kolom), n.sebelum))) {
            throw new CatatanBerubah(PESAN_DATA_BERUBAH);
        }
        if (cekBelumDijawab && !bacaBaris(koneksi, "jawaban_konsultasi_medik", pk, kunci, List.of("tanggal"), true).isEmpty()) {
            throw new CatatanBerubah("Konsultasi sudah dijawab. Akun ini tidak dapat mengubah permintaannya.");
        }

        Map<String, String> baru = new LinkedHashMap<>();
        for (IsianKlinis n : isian) {
            if (!nilaiKlinisSama(n.kolom, lama.get(n.kolom), n.sesudah)) baru.put(n.kolom, n.sesudah);
        }
        if (baru.isEmpty()) return List.of();
        ubahBaris(koneksi, tabel, pk, kunci, baru);
        Map<String, String> hasil = bacaBaris(koneksi, tabel, pk, kunci, kolom, true);
        verifikasiNilai(baru, hasil);
        List<Perubahan> perubahan = new ArrayList<>();
        for (IsianKlinis n : isian) {
            if (!Objects.equals(lama.get(n.kolom), hasil.get(n.kolom))) {
                perubahan.add(new Perubahan(n.kolom, n.label, n.narasi, lama.get(n.kolom), hasil.get(n.kolom)));
            }
        }
        return perubahan;
    }

    private static Map<String, String> bacaBaris(Connection koneksi, String tabel, String pk, String kunci,
            Collection<String> kolom, boolean kunciBaris) throws SQLException {
        String sql = "select " + String.join(",", kolom) + " from " + tabel + " where " + pk + "=?"
                + (kunciBaris ? " for update" : "");
        try (PreparedStatement ps = siap(koneksi, sql)) {
            ps.setString(1, kunci);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Map.of();
                Map<String, String> nilai = new LinkedHashMap<>();
                for (String nama : kolom) nilai.put(nama, rs.getString(nama));
                return nilai;
            }
        }
    }

    private static void ubahBaris(Connection c, String tabel, String pk, String kunci, Map<String, String> nilai)
            throws SQLException {
        String pengisian = nilai.keySet().stream().map(n -> n + "=?").collect(Collectors.joining(","));
        try (PreparedStatement ps = siap(c, "update " + tabel + " set " + pengisian + " where " + pk + "=?")) {
            int indeks = 1;
            for (String isi : nilai.values()) ps.setString(indeks++, isi);
            ps.setString(indeks, kunci);
            ps.executeUpdate();
        }
    }

    private static void sisipBaris(Connection c, String tabel, String pk, String kunci, Map<String, String> nilai)
            throws SQLException {
        String sql = "insert into " + tabel + " (" + pk + "," + String.join(",", nilai.keySet()) + ") values ("
                + String.join(",", Collections.nCopies(nilai.size() + 1, "?")) + ")";
        try (PreparedStatement ps = siap(c, sql)) {
            ps.setString(1, kunci);
            int indeks = 2;
            for (String isi : nilai.values()) ps.setString(indeks++, isi);
            if (ps.executeUpdate() != 1) throw new SQLException("Entri gagal ditambahkan.");
        }
    }

    private static void verifikasiNilai(Map<String, String> usulan, Map<String, String> tersimpan) throws SQLException {
        if (tersimpan.isEmpty() || usulan.entrySet().stream()
                .anyMatch(n -> !nilaiKlinisSama(n.getKey(), n.getValue(), tersimpan.get(n.getKey())))) {
            throw new SQLException("Nilai yang disimpan berbeda dari input koreksi.");
        }
    }

    /** Triase menyimpan satu kepala, satu jenis pemeriksaan, dan rincian skala dalam satu transaksi. */
    public static final class Triase {
        public static final List<String> KOLOM_UMUM = List.of("tgl_kunjungan", "cara_masuk", "alat_transportasi",
                "alasan_kedatangan", "keterangan_kedatangan", "kode_kasus", "tekanan_darah", "nadi",
                "pernapasan", "suhu", "saturasi_o2", "nyeri");
        private static final List<String> KOLOM_PRIMER = List.of("keluhan_utama", "kebutuhan_khusus", "catatan",
                "plan", "tanggaltriase", "nik");
        private static final List<String> KOLOM_SEKUNDER = List.of("anamnesa_singkat", "catatan", "plan", "tanggaltriase", "nik");
        private static final String TABEL = "data_triase_igd";
        private static final String KUNCI = "no_rawat";

        private Triase() {}

        public static final class Data {
            public final String noRawat;
            public final Map<String, String> umum;
            public final Map<String, String> primer;
            public final Map<String, String> sekunder;
            private final List<List<String>> skala;

            private Data(String noRawat, Map<String, String> umum, Map<String, String> primer,
                    Map<String, String> sekunder, List<List<String>> skala) {
                this.noRawat = noRawat;
                this.umum = Collections.unmodifiableMap(new LinkedHashMap<>(umum));
                this.primer = Collections.unmodifiableMap(new LinkedHashMap<>(primer));
                this.sekunder = Collections.unmodifiableMap(new LinkedHashMap<>(sekunder));
                this.skala = List.copyOf(skala);
            }

            public String petugas() {
                return sekunder.isEmpty() ? primer.get("nik") : sekunder.get("nik");
            }
        }

        public static Data baca(String noRawat) throws SQLException {
            return transaksi(koneksi -> baca(koneksi, noRawat, false));
        }

        private static Data baca(Connection c, String id, boolean kunci) throws SQLException {
            Map<String, String> umum = bacaBaris(c, TABEL, KUNCI, id, KOLOM_UMUM, kunci);
            if (umum.isEmpty()) throw new CatatanBerubah(PESAN_DATA_BERUBAH);
            Map<String, String> primer = bacaBaris(c, TABEL + "primer", KUNCI, id, KOLOM_PRIMER, kunci);
            Map<String, String> sekunder = bacaBaris(c, TABEL + "sekunder", KUNCI, id, KOLOM_SEKUNDER, kunci);
            List<List<String>> skala = new ArrayList<>();
            for (int i = 1; i <= 5; i++) {
                String sql = "select kode_skala" + i + " from " + tabelSkala(i) + " where no_rawat=? order by kode_skala"
                        + i + (kunci ? " for update" : "");
                List<String> pilihan = new ArrayList<>();
                try (PreparedStatement ps = siap(c, sql)) {
                    ps.setString(1, id);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) pilihan.add(rs.getString(1));
                    }
                }
                // Urutan yang sama dipakai untuk data usulan dan data yang tersimpan.
                Collections.sort(pilihan);
                skala.add(List.copyOf(pilihan));
            }
            return new Data(id, umum, primer, sekunder, skala);
        }

        public static Data usulan(Data awal, String[] umum, boolean primer, String[] detail, int nomorSkala,
                List<String> pilihan) {
            if (nomorSkala < 1 || nomorSkala > 5 || (nomorSkala <= 2) != primer || pilihan.isEmpty()) {
                throw new IllegalArgumentException("Pilih pemeriksaan pada skala triase yang aktif.");
            }
            List<List<String>> skala = new ArrayList<>(Collections.nCopies(5, List.of()));
            skala.set(nomorSkala - 1, List.copyOf(new TreeSet<>(pilihan)));
            return new Data(awal.noRawat, isi(KOLOM_UMUM, umum),
                    primer ? isi(KOLOM_PRIMER, detail) : Map.of(),
                    primer ? Map.of() : isi(KOLOM_SEKUNDER, detail), skala);
        }

        private static Map<String, String> isi(List<String> kolom, String[] nilai) {
            if (kolom.size() != nilai.length) throw new IllegalArgumentException("Isian triase belum lengkap.");
            Map<String, String> hasil = new LinkedHashMap<>();
            for (int i = 0; i < nilai.length; i++) hasil.put(kolom.get(i), nilai[i]);
            return hasil;
        }

        public static boolean berbeda(Data awal, Data usulan) {
            return !perubahan(awal, usulan).isEmpty();
        }

        public static boolean simpan(Data awal, Data usulan, String akun, String ip, String alasan, boolean hakKhusus)
                throws SQLException {
            return KoreksiRme.simpan(akun, alasan, c -> {
                Data tersimpan = baca(c, awal.noRawat, true);
                if (!hakKhusus && !akun.equals(tersimpan.petugas())) {
                    throw new CatatanBerubah("Hanya petugas triase yang bersangkutan yang dapat mengoreksi.");
                }
                if (!awal.noRawat.equals(usulan.noRawat) || berbeda(awal, tersimpan)) {
                    throw new CatatanBerubah(PESAN_DATA_BERUBAH);
                }
                if (!berbeda(tersimpan, usulan)) return false;

                ubahBaris(c, TABEL, KUNCI, awal.noRawat, usulan.umum);
                ubahBagian(c, TABEL + "primer", awal.noRawat, tersimpan.primer, usulan.primer);
                ubahBagian(c, TABEL + "sekunder", awal.noRawat, tersimpan.sekunder, usulan.sekunder);
                for (int i = 1; i <= 5; i++) {
                    List<String> lama = tersimpan.skala.get(i - 1);
                    List<String> baru = usulan.skala.get(i - 1);
                    if (lama.equals(baru)) continue;
                    hapusBagian(c, tabelSkala(i), awal.noRawat);
                    for (String kode : baru) {
                        sisipBaris(c, tabelSkala(i), KUNCI, awal.noRawat, Map.of("kode_skala" + i, kode));
                    }
                }

                Data hasil = baca(c, awal.noRawat, true);
                if (berbeda(usulan, hasil)) throw new SQLException("Nilai triase yang disimpan berbeda dari input.");
                simpanRiwayat(c, TABEL, awal.noRawat, perubahan(tersimpan, hasil), akun, ip, alasan);
                return true;
            });
        }

        private static void ubahBagian(Connection c, String tabel, String id, Map<String, String> lama,
                Map<String, String> usulan) throws SQLException {
            if (lama.equals(usulan)) return;
            if (usulan.isEmpty()) hapusBagian(c, tabel, id);
            else if (lama.isEmpty()) sisipBaris(c, tabel, KUNCI, id, usulan);
            else ubahBaris(c, tabel, KUNCI, id, usulan);
        }

        private static void hapusBagian(Connection c, String tabel, String id) throws SQLException {
            try (PreparedStatement ps = siap(c, "delete from " + tabel + " where no_rawat=?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        }

        private static String tabelSkala(int nomor) {
            return "data_triase_igddetail_skala" + nomor;
        }

        private static List<Perubahan> perubahan(Data awal, Data hasil) {
            List<Perubahan> perubahan = new ArrayList<>();
            bandingkan(perubahan, "", "", KOLOM_UMUM, awal.umum, hasil.umum);
            bandingkan(perubahan, "primer_", "Primer · ", KOLOM_PRIMER, awal.primer, hasil.primer);
            bandingkan(perubahan, "sekunder_", "Sekunder · ", KOLOM_SEKUNDER, awal.sekunder, hasil.sekunder);
            for (int i = 1; i <= 5; i++) {
                String lama = String.join(", ", awal.skala.get(i - 1));
                String baru = String.join(", ", hasil.skala.get(i - 1));
                if (!lama.equals(baru)) perubahan.add(new Perubahan("skala" + i, "Pilihan skala " + i,
                        false, lama, baru));
            }
            return perubahan;
        }

        private static void bandingkan(List<Perubahan> hasil, String awalan, String judul, List<String> kolom,
                Map<String, String> lama, Map<String, String> baru) {
            for (String nama : kolom) {
                String sebelum = lama.get(nama), sesudah = baru.get(nama);
                if (!nilaiKlinisSama(nama, sebelum, sesudah)) {
                    String label = nama.replace('_', ' ');
                    boolean narasi = List.of("catatan", "keluhan_utama", "anamnesa_singkat",
                            "keterangan_kedatangan").contains(nama);
                    hasil.add(new Perubahan(awalan + nama, judul + Character.toUpperCase(label.charAt(0))
                            + label.substring(1), narasi, sebelum, sesudah));
                }
            }
        }
    }

    /** Mengambil kunci catatan yang punya riwayat tanpa memuat isi klinis dari audit. */
    public static Set<String> bacaDaftarTerkoreksi(String jenis, List<String> daftarKunci) throws SQLException {
        if (daftarKunci.isEmpty()) return Set.of();

        Set<String> hasil = new HashSet<>();
        try (Connection koneksi = koneksiDB.condbTransaksi()) {
            for (int awal = 0; awal < daftarKunci.size() && !Thread.currentThread().isInterrupted();
                    awal += UKURAN_KELOMPOK_DAFTAR) {
                List<String> kelompok = daftarKunci.subList(awal,
                        Math.min(awal + UKURAN_KELOMPOK_DAFTAR, daftarKunci.size()));
                String parameter = String.join(",", Collections.nCopies(kelompok.size(), "?"));
                String sql = "select distinct kunci from rme_koreksi_aksi where jenis=? and kunci in (" + parameter + ")";
                try (PreparedStatement ps = siap(koneksi, sql)) {
                    ps.setString(1, jenis);
                    for (int i = 0; i < kelompok.size(); i++) ps.setString(i + 2, kelompok.get(i));
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) hasil.add(rs.getString(1));
                    }
                }
            }
        }
        return hasil;
    }

    public static List<Riwayat> bacaRiwayat(String jenis, String kunci, String kolom) throws SQLException {
        String sql = "select d.label,d.narasi,d.nilai_lama,d.nilai_baru,a.waktu_koreksi,a.akun,a.alasan "
                + "from rme_koreksi_aksi a join rme_koreksi_detail d on d.id_aksi=a.id "
                + "where a.jenis=? and a.kunci=?" + (kolom == null ? "" : " and d.kolom=?")
                + " order by a.id desc,d.id";
        List<Riwayat> hasil = new ArrayList<>();
        try (Connection koneksi = koneksiDB.condbTransaksi(); PreparedStatement ps = siap(koneksi, sql)) {
            ps.setString(1, jenis);
            ps.setString(2, kunci);
            if (kolom != null) ps.setString(3, kolom);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    hasil.add(new Riwayat(rs.getString(1), rs.getBoolean(2), rs.getString(3), rs.getString(4),
                            rs.getTimestamp(5), rs.getString(6), rs.getString(7)));
                }
            }
        }
        return hasil;
    }

    public static Map<String, VersiPenanda> bacaPenanda(String jenis, String kunci) throws SQLException {
        String sql = "select akhir.kolom,awal.nilai_lama,akhir.nilai_lama,akhir.nilai_baru "
                + "from (select min(d.id) awal,max(d.id) akhir from rme_koreksi_aksi a "
                + "join rme_koreksi_detail d on d.id_aksi=a.id where a.jenis=? and a.kunci=? group by d.kolom) versi "
                + "join rme_koreksi_detail awal on awal.id=versi.awal "
                + "join rme_koreksi_detail akhir on akhir.id=versi.akhir";
        Map<String, VersiPenanda> hasil = new LinkedHashMap<>();
        try (Connection koneksi = koneksiDB.condbTransaksi(); PreparedStatement ps = siap(koneksi, sql)) {
            ps.setString(1, jenis);
            ps.setString(2, kunci);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    hasil.put(rs.getString(1), new VersiPenanda(rs.getString(2), rs.getString(3), rs.getString(4)));
                }
            }
        }
        return hasil;
    }

    static void simpanTracking(Connection koneksi, String akun, String alamatIp, String aktivitas) throws SQLException {
        if (!"yes".equals(koneksiDB.AKTIFKANTRACKSQL())) return;
        try (PreparedStatement ps = siap(koneksi, "insert into trackersql (tanggal,sqle,usere) values (now(),?,?)")) {
            ps.setString(1, alamatIp + " " + aktivitas);
            ps.setString(2, akun);
            ps.executeUpdate();
        }
    }

    static PreparedStatement siap(Connection koneksi, String sql) throws SQLException {
        return siap(koneksi, sql, Statement.NO_GENERATED_KEYS);
    }

    private static PreparedStatement siap(Connection koneksi, String sql, int kunci) throws SQLException {
        PreparedStatement ps = koneksi.prepareStatement(sql, kunci);
        try {
            ps.setQueryTimeout(8);
            return ps;
        } catch (SQLException e) {
            try {
                ps.close();
            } catch (SQLException tutup) {
                e.addSuppressed(tutup);
            }
            throw e;
        }
    }

    /**
     * Menyalin ringkasan resep ke RTL SOAP Rawat Jalan dan mencatat riwayatnya.
     * Bertanggung jawab hanya atas perubahan SOAP pada savepoint.
     * Mengembalikan false bila perubahan SOAP dibatalkan dan resep masih bisa disimpan.
     */
    public static boolean sinkronkanResepSoap(Connection koneksi, String noRawat, String dokter, String noResep,
            String akun, String alamatIp) throws SQLException {
        if (koneksi.getAutoCommit()) {
            throw new SQLException("Sinkronisasi SOAP harus memakai transaksi resep yang aktif.", "25000");
        }
        Savepoint sebelumSoap = koneksi.setSavepoint();
        try {
            String isi = ringkasanResep(koneksi, noResep);
            if (!isi.isEmpty()) {
                Soap.tambahRtlPeresepan(koneksi, noRawat, dokter, noResep, isi, akun, alamatIp);
            }
            koneksi.releaseSavepoint(sebelumSoap);
            return true;
        } catch (SQLException | RuntimeException gagalSoap) {
            try {
                koneksi.rollback(sebelumSoap);
            } catch (SQLException gagalBatal) {
                gagalSoap.addSuppressed(gagalBatal);
                if (gagalSoap instanceof SQLException) throw (SQLException) gagalSoap;
                throw new SQLException("Gagal membatalkan penambahan resep ke SOAP.",
                        gagalBatal.getSQLState(), gagalBatal.getErrorCode(), gagalSoap);
            }
            String kode = gagalSoap instanceof SQLException
                    ? ((SQLException) gagalSoap).getSQLState() : gagalSoap.getClass().getSimpleName();
            System.err.println("Sinkronisasi resep ke SOAP dibatalkan (" + kode + ").");
            return false;
        }
    }

    private static String ringkasanResep(Connection koneksi, String noResep) throws SQLException {
        StringBuilder isi = new StringBuilder();
        String obat = "select b.nama_brng,d.jml,d.aturan_pakai from resep_dokter d "
                + "join databarang b on b.kode_brng=d.kode_brng where d.no_resep=? "
                + "order by d.kode_brng,d.jml,d.aturan_pakai";
        try (PreparedStatement ps = KoreksiRme.siap(koneksi, obat)) {
            ps.setString(1, noResep);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    isi.append(rs.getString("nama_brng")).append(" Jumlah ").append(rs.getString("jml"))
                            .append(" Aturan Pakai ").append(rs.getString("aturan_pakai")).append('\n');
                }
            }
        }

        String racikan = "select r.no_racik,r.nama_racik,r.jml_dr,m.nm_racik as metode,r.aturan_pakai "
                + "from resep_dokter_racikan r join metode_racik m on m.kd_racik=r.kd_racik "
                + "where r.no_resep=? order by r.no_racik";
        String detail = "select b.nama_brng,d.jml from resep_dokter_racikan_detail d "
                + "join databarang b on b.kode_brng=d.kode_brng "
                + "where d.no_resep=? and d.no_racik=? order by d.kode_brng";
        try (PreparedStatement psRacikan = KoreksiRme.siap(koneksi, racikan);
                PreparedStatement psDetail = KoreksiRme.siap(koneksi, detail)) {
            psRacikan.setString(1, noResep);
            psDetail.setString(1, noResep);
            try (ResultSet rs = psRacikan.executeQuery()) {
                while (rs.next()) {
                    String noRacik = rs.getString("no_racik");
                    isi.append(noRacik).append(". ").append(rs.getString("nama_racik"))
                            .append(" Jumlah ").append(rs.getString("jml_dr")).append(' ')
                            .append(rs.getString("metode")).append(" Aturan Pakai ")
                            .append(rs.getString("aturan_pakai")).append('\n');
                    psDetail.setString(2, noRacik);
                    try (ResultSet rincian = psDetail.executeQuery()) {
                        while (rincian.next()) {
                            isi.append("-- ").append(rincian.getString("nama_brng"))
                                    .append(' ').append(rincian.getString("jml")).append('\n');
                        }
                    }
                }
            }
        }
        return isi.length() == 0 ? "" : "Resep : \n" + isi;
    }

    /** Penyimpanan riwayat koreksi untuk tabel pemeriksaan SOAP reguler. */
    public static final class Soap {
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

        private static final String PESAN_ENTRI_BERUBAH = "Catatan SOAP sudah berubah. Cari ulang entri sebelum mengoreksi.";
        private static final String KONDISI_ENTRI = "no_rawat=? and tgl_perawatan=? and jam_rawat=?";

        private Soap() {}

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
                        throw new CatatanBerubah(PESAN_ENTRI_BERUBAH);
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

        static void tambahRtlPeresepan(Connection koneksi, String noRawat, String dokter, String noResep,
                String ringkasan, String akun, String alamatIp) throws SQLException {
            if (akun == null || akun.isBlank()) throw new SQLException("Identitas akun koreksi tidak tersedia.");
            Entri entri;
            String sebelum;
            String sql = "select tgl_perawatan,jam_rawat,rtl from pemeriksaan_ralan "
                    + "where no_rawat=? and nip=? order by tgl_perawatan desc,jam_rawat desc limit 1 for update";
            try (PreparedStatement ps = siap(koneksi, sql)) {
                ps.setString(1, noRawat);
                ps.setString(2, dokter);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return;
                    entri = new Entri(Layanan.RALAN, noRawat, rs.getString(1), rs.getString(2));
                    sebelum = rs.getString(3);
                }
            }
            if (sebelum == null) throw new SQLException("Nilai RTL SOAP tidak tersedia.");

            String alasan = "Penambahan resep otomatis dari Peresepan Dokter (No. Resep " + noResep + ")";
            String tambahan = " " + ringkasan;
            long idEntri = pastikanReferensi(koneksi, entri);
            if (sebelum.contains(tambahan) && resepSudahDisalin(koneksi, idEntri, alasan, tambahan)) return;

            Map<Kolom, String> usulan = Map.of(Kolom.RTL, sebelum + tambahan);
            ubahEntri(koneksi, entri, usulan);
            Map<Kolom, String> hasil = bacaEntri(koneksi, entri, usulan, true);
            if (!usulan.equals(hasil)) throw new SQLException("Ringkasan resep tidak tersimpan utuh di RTL SOAP.", "22001");
            simpanRiwayat(koneksi, entri, idEntri, Map.of(Kolom.RTL, sebelum), hasil, akun, alasan);
            simpanTracking(koneksi, entri, hasil, akun, alamatIp);
        }

        private static boolean resepSudahDisalin(Connection koneksi, long idEntri, String alasan, String tambahan)
                throws SQLException {
            String sql = "select nilai_lama,nilai_baru from rme_koreksi where id_entri=? and kolom=? and alasan=? "
                    + "order by id desc limit 1 for update";
            try (PreparedStatement ps = siap(koneksi, sql)) {
                ps.setLong(1, idEntri);
                ps.setString(2, Kolom.RTL.nama);
                ps.setString(3, alasan);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return false;
                    String lama = rs.getString(1);
                    return lama != null && (lama + tambahan).equals(rs.getString(2));
                }
            }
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
                    if (!rs.next()) throw new CatatanBerubah(PESAN_ENTRI_BERUBAH);
                    Map<Kolom, String> hasil = new EnumMap<>(Kolom.class);
                    for (Kolom item : daftar.keySet()) hasil.put(item, rs.getString(item.nama));
                    return hasil;
                }
            }
        }

        private static long pastikanReferensi(Connection koneksi, Entri entri) throws SQLException {
            // Transaksi resep bisa sudah membaca snapshot sebelum catatan SOAP barusan dikunci.
            String sql = "insert into rme_koreksi_entri (" + entri.layanan.kolomReferensi + ") values (?,?,?) "
                    + "on duplicate key update id=id";
            try (PreparedStatement ps = siap(koneksi, sql)) {
                entri.ikat(ps, 1);
                ps.executeUpdate();
            }
            String cari = "select id from rme_koreksi_entri where " + entri.layanan.kondisiReferensi() + " for update";
            try (PreparedStatement ps = siap(koneksi, cari)) {
                entri.ikat(ps, 1);
                try (ResultSet rs = ps.executeQuery()) {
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
                if (ps.executeUpdate() != 1) throw new CatatanBerubah(PESAN_ENTRI_BERUBAH);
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

    /** Pemetaan asesmen rawat jalan ke penyimpanan koreksi bersama. */
    public static final class AsesmenRalan {
        public static final String JENIS = "penilaian_awal_keperawatan_ralan";

        public enum Kolom {
            TANGGAL("Tgl.Asuhan"),
            INFORMASI("Informasi"),
            TD("Tekanan darah"),
            NADI("Nadi"),
            RR("Frekuensi napas"),
            SUHU("Suhu"),
            GCS("GCS"),
            BB("Berat badan"),
            TB("Tinggi badan"),
            BMI("BMI"),
            KELUHAN_UTAMA("Keluhan Utama", true),
            RPD("Riwayat Penyakit Dahulu", true),
            RPK("Riwayat Penyakit Keluarga", true),
            RPO("Riwayat penggunaan obat", true),
            ALERGI("Alergi", true),
            ALAT_BANTU("Alat Bantu"),
            KET_BANTU("Ket. Alat Bantu", true),
            PROTHESA("Prothesa"),
            KET_PRO("Ket. Prothesa", true),
            ADL("ADL"),
            STATUS_PSIKO("Stts Psikologi"),
            KET_PSIKO("Ket. Psikologi", true),
            HUB_KELUARGA("Hubungan Keluarga"),
            TINGGAL_DENGAN("Tinggal Dengan"),
            KET_TINGGAL("Ket. Tinggal", true),
            EKONOMI("Ekonomi"),
            BUDAYA("Budaya"),
            KET_BUDAYA("Ket. Budaya", true),
            EDUKASI("Edukasi"),
            KET_EDUKASI("Ket. Edukasi", true),
            BERJALAN_A("Cara Berjalan A"),
            BERJALAN_B("Cara Berjalan B"),
            BERJALAN_C("Cara Berjalan C"),
            HASIL("Hasil Penilaian Resiko Jatuh"),
            LAPOR("Lapor Dokter"),
            KET_LAPOR("Keterangan lapor risiko jatuh"),
            SG1("Skrining Gizi 1"),
            NILAI1("Nilai 1"),
            SG2("Skrining Gizi 2"),
            NILAI2("Nilai 2"),
            TOTAL_HASIL("Total Skor"),
            NYERI("Tingkat Nyeri"),
            PROVOKES("Provokes"),
            KET_PROVOKES("Ket. Provokes", true),
            QUALITY("Kualitas"),
            KET_QUALITY("Ket. Kualitas", true),
            LOKASI("Lokasi"),
            MENYEBAR("Menyebar"),
            SKALA_NYERI("Skala Nyeri"),
            DURASI("Durasi"),
            NYERI_HILANG("Nyeri Hilang"),
            KET_NYERI("Ket. Hilang Nyeri", true),
            PADA_DOKTER("Lapor nyeri ke dokter"),
            KET_DOKTER("Jam lapor nyeri ke dokter"),
            RENCANA("Rencana keperawatan lainnya", true),
            NIP("Petugas asesmen");

            public final String nama;
            private final String label;
            private final boolean narasi;

            Kolom(String label) {
                this(label, false);
            }

            Kolom(String label, boolean narasi) {
                nama = name().toLowerCase(Locale.ROOT);
                this.label = label;
                this.narasi = narasi;
            }
        }

        private enum Daftar {
            MASALAH("masalah", "kode_masalah", "nama_masalah", "Masalah keperawatan"),
            RENCANA("rencana", "kode_rencana", "rencana_keperawatan", "Rencana keperawatan");

            final String tabel, master, kode, nama, label;

            Daftar(String jenis, String kode, String nama, String label) {
                tabel = JENIS + "_" + jenis;
                master = "master_" + jenis + "_keperawatan";
                this.kode = kode;
                this.nama = nama;
                this.label = label;
            }
        }

        public static final class Asesmen {
            private final Map<Kolom, String> data;
            private final Set<String> masalah, rencana;

            public Asesmen(Map<Kolom, String> data, Set<String> masalah, Set<String> rencana) {
                if (data.size() != Kolom.values().length) throw new IllegalArgumentException("Data asesmen belum lengkap.");
                this.data = Map.copyOf(data);
                this.masalah = Set.copyOf(masalah);
                this.rencana = Set.copyOf(rencana);
            }

            public Asesmen denganUsulan(Map<Kolom, String> awalForm, Map<Kolom, String> masukan,
                    Set<String> masalah, Set<String> rencana) {
                Map<Kolom, String> hasil = new EnumMap<>(Kolom.class);
                hasil.putAll(data);
                for (Kolom kolom : Kolom.values()) {
                    if (!awalForm.get(kolom).equals(masukan.get(kolom))) hasil.put(kolom, masukan.get(kolom));
                }
                return new Asesmen(hasil, masalah, rencana);
            }

            public boolean samaDengan(Asesmen lain) {
                return data.equals(lain.data) && masalah.equals(lain.masalah) && rencana.equals(lain.rencana);
            }
        }

        private static final String NAMA_KOLOM = Arrays.stream(Kolom.values())
                .map(kolom -> kolom.nama).collect(Collectors.joining(","));

        private AsesmenRalan() {}

        public static Map<Kolom, String> dataDariTabel(IntFunction<String> nilai) {
            Map<Kolom, String> hasil = new EnumMap<>(Kolom.class);
            for (Kolom kolom : Kolom.values()) hasil.put(kolom, nilaiAsesmen(kolom, nilai.apply(8 + kolom.ordinal())));
            return hasil;
        }

        public static Map<Kolom, String> dataDariForm(String... nilai) {
            Kolom[] daftar = Kolom.values();
            if (nilai.length != daftar.length) throw new IllegalArgumentException("Isian asesmen belum lengkap.");
            Map<Kolom, String> hasil = new EnumMap<>(Kolom.class);
            for (Kolom kolom : daftar) hasil.put(kolom, nilaiAsesmen(kolom, nilai[kolom.ordinal()]));
            hasil.compute(Kolom.TOTAL_HASIL, (kolom, angka) -> Integer.toString(Integer.parseInt(angka.trim())));
            return hasil;
        }

        private static String nilaiAsesmen(Kolom kolom, String nilai) {
            // Connector/J lama menambahkan pecahan detik nol pada pembacaan DATETIME.
            return kolom == Kolom.TANGGAL ? nilai.replaceFirst("\\.0+$", "") : nilai;
        }

        public static boolean simpan(String noRawat, Asesmen sebelum, Asesmen usulan, String akun, String ip,
                String alasan) throws SQLException {
            return KoreksiRme.simpan(akun, alasan, koneksi -> {
                Map<Kolom, String> dataLama = bacaData(koneksi, noRawat, true);
                if (!"Admin Utama".equals(akun) && (!akun.equals(dataLama.get(Kolom.NIP))
                        || !akun.equals(usulan.data.get(Kolom.NIP)))) {
                    throw new KoreksiRme.CatatanBerubah("Akun ini tidak berhak mengoreksi asesmen yang dipilih.");
                }
                Map<String, String> masalahLama = bacaDaftar(koneksi, Daftar.MASALAH, noRawat, true);
                Map<String, String> rencanaLama = bacaDaftar(koneksi, Daftar.RENCANA, noRawat, true);
                Asesmen tersimpan = new Asesmen(dataLama, masalahLama.keySet(), rencanaLama.keySet());
                if (!sebelum.samaDengan(tersimpan)) {
                    throw new KoreksiRme.CatatanBerubah("Asesmen sudah berubah. Cari dan buka ulang data sebelum mengoreksi.");
                }
                if (tersimpan.samaDengan(usulan)) return false;

                List<KoreksiRme.Perubahan> perubahan = new ArrayList<>();
                Map<Kolom, String> kolomTerubah = new EnumMap<>(Kolom.class);
                for (Kolom kolom : Kolom.values()) {
                    String lama = dataLama.get(kolom);
                    String baru = usulan.data.get(kolom);
                    if (!lama.equals(baru)) {
                        kolomTerubah.put(kolom, baru);
                        perubahan.add(new KoreksiRme.Perubahan(kolom.nama, kolom.label, kolom.narasi, lama, baru));
                    }
                }
                if (!kolomTerubah.isEmpty()) {
                    ubahData(koneksi, noRawat, kolomTerubah);
                    Map<Kolom, String> hasil = bacaData(koneksi, noRawat, false);
                    if (!usulan.data.equals(hasil)) {
                        throw new SQLException("Data asesmen tersimpan berbeda dari nilai koreksi.");
                    }
                }
                ubahDaftar(koneksi, noRawat, Daftar.MASALAH, masalahLama, usulan.masalah, perubahan);
                ubahDaftar(koneksi, noRawat, Daftar.RENCANA, rencanaLama, usulan.rencana, perubahan);
                KoreksiRme.simpanRiwayat(koneksi, JENIS, noRawat, perubahan, akun, ip, alasan);
                return true;
            });
        }

        private static Map<Kolom, String> bacaData(Connection koneksi, String noRawat, boolean kunci) throws SQLException {
            String sql = "select " + NAMA_KOLOM + " from " + JENIS + " where no_rawat=?" + (kunci ? " for update" : "");
            try (PreparedStatement ps = KoreksiRme.siap(koneksi, sql)) {
                ps.setString(1, noRawat);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new KoreksiRme.CatatanBerubah("Asesmen sudah tidak tersedia. Cari ulang data.");
                    Map<Kolom, String> hasil = new EnumMap<>(Kolom.class);
                    for (Kolom kolom : Kolom.values()) hasil.put(kolom, nilaiAsesmen(kolom, rs.getString(kolom.nama)));
                    return hasil;
                }
            }
        }

        private static void ubahData(Connection koneksi, String noRawat, Map<Kolom, String> perubahan) throws SQLException {
            StringJoiner set = new StringJoiner(",");
            perubahan.keySet().forEach(kolom -> set.add(kolom.nama + "=?"));
            try (PreparedStatement ps = KoreksiRme.siap(koneksi, "update " + JENIS + " set " + set + " where no_rawat=?")) {
                int posisi = 1;
                for (String nilai : perubahan.values()) ps.setString(posisi++, nilai);
                ps.setString(posisi, noRawat);
                if (ps.executeUpdate() != 1) throw new SQLException("Baris asesmen tidak berhasil diperbarui.");
            }
        }

        private static Map<String, String> bacaDaftar(Connection koneksi, Daftar daftar, String noRawat, boolean kunci)
                throws SQLException {
            String sql = "select d." + daftar.kode + ",(select m." + daftar.nama + " from " + daftar.master
                    + " m where m." + daftar.kode + "=d." + daftar.kode + ") from " + daftar.tabel
                    + " d where d.no_rawat=? order by d." + daftar.kode + (kunci ? " for update" : "");
            Map<String, String> hasil = new LinkedHashMap<>();
            try (PreparedStatement ps = KoreksiRme.siap(koneksi, sql)) {
                ps.setString(1, noRawat);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) hasil.put(rs.getString(1), rs.getString(2));
                }
            }
            return hasil;
        }

        private static void ubahDaftar(Connection koneksi, String noRawat, Daftar daftar, Map<String, String> lama,
                Set<String> usulan, List<KoreksiRme.Perubahan> perubahan) throws SQLException {
            if (lama.keySet().equals(usulan)) return;
            String hapus = "delete from " + daftar.tabel + " where no_rawat=? and " + daftar.kode + "=?";
            String tambah = "insert into " + daftar.tabel + "(no_rawat," + daftar.kode + ") values (?,?)";
            ubahPilihan(koneksi, noRawat, hapus, lama.keySet(), usulan);
            ubahPilihan(koneksi, noRawat, tambah, usulan, lama.keySet());
            Map<String, String> hasil = bacaDaftar(koneksi, daftar, noRawat, false);
            if (!hasil.keySet().equals(usulan)) throw new SQLException("Daftar keperawatan tersimpan berbeda dari usulan.");
            perubahan.add(new KoreksiRme.Perubahan(daftar.tabel, daftar.label, false, teksDaftar(lama), teksDaftar(hasil)));
        }

        private static void ubahPilihan(Connection koneksi, String noRawat, String sql, Set<String> asal, Set<String> tujuan)
                throws SQLException {
            Set<String> selisih = new TreeSet<>(asal);
            selisih.removeAll(tujuan);
            if (selisih.isEmpty()) return;
            try (PreparedStatement ps = KoreksiRme.siap(koneksi, sql)) {
                ps.setString(1, noRawat);
                for (String kode : selisih) {
                    ps.setString(2, kode);
                    if (ps.executeUpdate() != 1) throw new SQLException("Pilihan keperawatan gagal diperbarui.");
                }
            }
        }

        private static String teksDaftar(Map<String, String> daftar) {
            return daftar.entrySet().stream().map(item -> item.getValue() == null || item.getValue().isBlank()
                    ? item.getKey() : item.getKey() + " · " + item.getValue()).collect(Collectors.joining("\n"));
        }
    }
}
