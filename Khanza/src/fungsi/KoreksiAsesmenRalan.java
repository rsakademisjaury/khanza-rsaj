package fungsi;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

/** Pemetaan asesmen rawat jalan ke penyimpanan koreksi bersama. */
public final class KoreksiAsesmenRalan {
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

    private KoreksiAsesmenRalan() {}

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
