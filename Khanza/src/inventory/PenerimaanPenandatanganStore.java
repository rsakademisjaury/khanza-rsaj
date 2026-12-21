package inventory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Penyimpanan khusus tanda tangan Laporan 3/4; seluruh koneksi milik caller factory. */
public final class PenerimaanPenandatanganStore {
    public static final String LAB = "Laboratorium";
    public static final String FARMASI = "Farmasi";
    private static final String TABLE = "rsaj_penerimaan_penandatangan";
    private static final String OFFICERS = "select nik,nama,jnj_jabatan,jbtn from pegawai "
            + "where upper(trim(jnj_jabatan)) in ('WADIR','KABID','KASI','PJ') "
            + "and stts_aktif in ('AKTIF','CUTI') ";

    @FunctionalInterface
    public interface ConnectionFactory { Connection open() throws SQLException; }

    public static final class Pegawai {
        public final String nik, nama, jenjang, jabatan;
        public Pegawai(String nik, String nama, String jenjang, String jabatan) {
            this.nik = clean(nik); this.nama = clean(nama);
            this.jenjang = clean(jenjang); this.jabatan = clean(jabatan);
        }
        @Override public String toString() { return nama; }
    }

    public static final class Mapping {
        public final String profil;
        private final String[] jabatan;
        private final Pegawai[] pegawai;
        private final String[] namaManual;
        public Mapping(String profil, String[] jabatan, Pegawai[] pegawai) {
            this(profil, jabatan, pegawai, new String[3]);
        }
        public Mapping(String profil, String[] jabatan, Pegawai[] pegawai, String[] namaManual) {
            checkProfile(profil);
            if (jabatan == null || pegawai == null || namaManual == null
                    || jabatan.length != 3 || pegawai.length != 3 || namaManual.length != 3)
                throw new IllegalArgumentException("Pemetaan harus berisi tiga pejabat.");
            this.profil = profil;
            this.jabatan = jabatan.clone(); this.pegawai = pegawai.clone();
            this.namaManual = namaManual.clone();
            for (int i = 0; i < 3; i++)
                if (pegawai[i] != null && !manual(i).isEmpty())
                    throw new IllegalArgumentException("Pilih pegawai atau nama manual, bukan keduanya.");
        }
        public String jabatan(int i) { return clean(jabatan[i]); }
        public Pegawai pegawai(int i) { return pegawai[i]; }
        public String manual(int i) { return clean(namaManual[i]); }
        public String nama(int i) { return pegawai[i] == null ? manual(i) : pegawai[i].nama; }
        public Map<String, Object> reportParameters() {
            Map<String, Object> out = new LinkedHashMap<>();
            for (int i = 0; i < 3; i++) {
                if (nama(i).isEmpty() || jabatan(i).isEmpty())
                    throw new IllegalStateException("Pemetaan penandatangan belum lengkap.");
                out.put("ttd_jabatan_" + (i + 1), jabatan(i));
                out.put("ttd_nama_" + (i + 1), nama(i));
            }
            return out;
        }
    }

    public static final class Loaded {
        public final List<Pegawai> pegawai;
        public final Map<String, Mapping> mappings;
        public final String profilTerakhir;
        private Loaded(List<Pegawai> pegawai, Map<String, Mapping> mappings, String profilTerakhir) {
            this.pegawai = Collections.unmodifiableList(pegawai);
            this.mappings = Collections.unmodifiableMap(mappings);
            this.profilTerakhir = profilTerakhir;
        }
    }

    private final ConnectionFactory connections;
    public PenerimaanPenandatanganStore(ConnectionFactory connections) {
        if (connections == null) throw new IllegalArgumentException("Factory koneksi wajib diisi.");
        this.connections = connections;
    }

    /** Sekali per dialog: katalog kecil pejabat dipakai autocomplete lokal, tanpa query tiap ketikan. */
    public Loaded load(String user, String defaultProfile) throws SQLException {
        checkUser(user); checkProfile(defaultProfile);
        List<Pegawai> employees = new ArrayList<>();
        Map<String, Pegawai> byNik = new LinkedHashMap<>();
        Map<String, Mapping> mappings = new LinkedHashMap<>();
        mappings.put(LAB, defaults(LAB)); mappings.put(FARMASI, defaults(FARMASI));
        String preferred = defaultProfile;
        try (Connection c = connections.open()) {
            try (PreparedStatement p = c.prepareStatement(OFFICERS + "order by nama,nik")) {
                p.setQueryTimeout(10);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        Pegawai e = employee(r);
                        if (!e.nik.isEmpty() && !e.nama.isEmpty()) {
                            employees.add(e); byNik.put(e.nik, e);
                        }
                    }
                }
            }
            try (PreparedStatement p = c.prepareStatement("select profil,jabatan_1,nik_1,nama_manual_1,"
                    + "jabatan_2,nik_2,nama_manual_2,jabatan_3,nik_3,nama_manual_3 from " + TABLE
                    + " where kode_user=? order by diubah_pada,profil")) {
                p.setQueryTimeout(10); p.setString(1, user);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        String profile = r.getString("profil");
                        if (!LAB.equals(profile) && !FARMASI.equals(profile)) continue;
                        String[] titles = new String[3], manual = new String[3]; Pegawai[] chosen = new Pegawai[3];
                        for (int i = 0; i < 3; i++) {
                            titles[i] = r.getString("jabatan_" + (i + 1));
                            String nik = clean(r.getString("nik_" + (i + 1)));
                            chosen[i] = byNik.get(nik);
                            // NIK lama yang tidak valid tetap harus dipetakan ulang, bukan dijadikan nama manual.
                            manual[i] = nik.isEmpty() ? r.getString("nama_manual_" + (i + 1)) : "";
                        }
                        mappings.put(profile, new Mapping(profile, titles, chosen, manual));
                        preferred = profile;
                    }
                }
            }
        }
        return new Loaded(employees, mappings, preferred);
    }

    /** Validasi pegawai terkini dan satu upsert atomik, memakai koneksi terpisah dari transaksi SIMRS. */
    public Mapping save(String user, Mapping input) throws SQLException {
        checkUser(user);
        boolean hasPegawai = false;
        for (int i = 0; i < 3; i++) {
            if (input.jabatan(i).isEmpty() || input.jabatan(i).length() > 150
                    || input.nama(i).isEmpty() || input.nama(i).length() > 150
                    || (input.pegawai(i) != null && input.pegawai(i).nik.isEmpty()))
                throw new SQLException("Lengkapi tiga jabatan dan nama pejabat, masing-masing maksimal 150 karakter.");
            hasPegawai |= input.pegawai(i) != null;
        }
        try (Connection c = connections.open()) {
            c.setAutoCommit(false);
            try {
                Map<String, Pegawai> current = new LinkedHashMap<>();
                if (hasPegawai) try (PreparedStatement p = c.prepareStatement(OFFICERS
                        + "and nik in (?,?,?) order by nik for update")) {
                    p.setQueryTimeout(10);
                    for (int i = 0; i < 3; i++) p.setString(i + 1,
                            input.pegawai(i) == null ? null : input.pegawai(i).nik);
                    try (ResultSet r = p.executeQuery()) {
                        while (r.next()) { Pegawai e = employee(r); current.put(e.nik, e); }
                    }
                }
                Pegawai[] verified = new Pegawai[3]; String[] titles = new String[3], manual = new String[3];
                for (int i = 0; i < 3; i++) {
                    titles[i] = input.jabatan(i);
                    if (input.pegawai(i) == null) { manual[i] = input.manual(i); continue; }
                    verified[i] = current.get(input.pegawai(i).nik);
                    if (verified[i] == null || verified[i].nama.isEmpty())
                        throw new SQLException("Pegawai pada posisi " + (i + 1)
                                + " sudah tidak tersedia pada jenjang WADIR/KABID/KASI/PJ. Muat ulang dan pilih kembali atau isi nama manual.");
                }
                try (PreparedStatement p = c.prepareStatement("insert into " + TABLE
                        + " (kode_user,profil,jabatan_1,nik_1,nama_manual_1,jabatan_2,nik_2,nama_manual_2,"
                        + "jabatan_3,nik_3,nama_manual_3,diubah_pada)"
                        + " values (?,?,?,?,?,?,?,?,?,?,?,current_timestamp(6)) on duplicate key update "
                        + "jabatan_1=values(jabatan_1),nik_1=values(nik_1),nama_manual_1=values(nama_manual_1),"
                        + "jabatan_2=values(jabatan_2),nik_2=values(nik_2),nama_manual_2=values(nama_manual_2),"
                        + "jabatan_3=values(jabatan_3),nik_3=values(nik_3),nama_manual_3=values(nama_manual_3),"
                        + "diubah_pada=current_timestamp(6)")) {
                    p.setQueryTimeout(10); p.setString(1, user); p.setString(2, input.profil);
                    for (int i = 0; i < 3; i++) {
                        p.setString(3 + 3 * i, titles[i]);
                        p.setString(4 + 3 * i, verified[i] == null ? "" : verified[i].nik);
                        p.setString(5 + 3 * i, clean(manual[i]));
                    }
                    p.executeUpdate();
                }
                c.commit();
                return new Mapping(input.profil, titles, verified, manual);
            } catch (SQLException | RuntimeException failure) {
                try { c.rollback(); } catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        }
    }

    public static Mapping defaults(String profile) {
        return new Mapping(profile, new String[]{"Kabid. Penunjang Medis",
            LAB.equals(profile) ? "Ka. Instalasi Laboratorium" : "Ka. Instalasi Farmasi",
            "Wadir. Medis & Keperawatan"}, new Pegawai[3]);
    }
    private static Pegawai employee(ResultSet r) throws SQLException {
        return new Pegawai(r.getString("nik"), r.getString("nama"),
                r.getString("jnj_jabatan"), r.getString("jbtn"));
    }
    private static String clean(String s) { return s == null ? "" : s.trim(); }
    private static void checkProfile(String s) {
        if (!LAB.equals(s) && !FARMASI.equals(s)) throw new IllegalArgumentException("Profil tidak dikenal.");
    }
    private static void checkUser(String s) {
        if (s == null || s.trim().isEmpty() || s.length() > 100)
            throw new IllegalArgumentException("Identitas pengguna tidak tersedia.");
    }
}
