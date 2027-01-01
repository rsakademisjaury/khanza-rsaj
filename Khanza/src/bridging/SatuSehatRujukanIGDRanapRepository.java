package bridging;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.sql.*;
import java.util.*;

/** JDBC lokal. Connection pinjaman: tidak close/commit/rollback/setAutoCommit koneksi induk. */
public final class SatuSehatRujukanIGDRanapRepository {
    public static final String TABLE = "satusehat_rujukan_igd_ranap_draft";
    public interface ConnectionProvider { Connection get() throws Exception; }
    private final ConnectionProvider provider;
    private final ConnectionProvider lockProvider;
    private static final Object LOCAL_IDENTITY_LOCK = new Object();
    private final BPJSSiapkanIdentitasRujukan referensi = new BPJSSiapkanIdentitasRujukan();
    public SatuSehatRujukanIGDRanapRepository(ConnectionProvider provider) {
        this(provider, null);
    }
    private SatuSehatRujukanIGDRanapRepository(ConnectionProvider provider, ConnectionProvider lockProvider) {
        if (provider == null) throw new IllegalArgumentException("ConnectionProvider wajib tersedia.");
        this.provider = provider;
        this.lockProvider = lockProvider;
    }
    /** API koneksi yang ditemukan dalam source lampiran; tanpa dependensi compile tambahan. */
    public static SatuSehatRujukanIGDRanapRepository forKhanza() {
        return new SatuSehatRujukanIGDRanapRepository(() -> {
            try { return (Connection) Class.forName("fungsi.koneksiDB").getMethod("condb").invoke(null); }
            catch (InvocationTargetException ex) { throw new SQLException("Koneksi database Khanza belum tersedia.", ex.getCause()); }
            catch (ReflectiveOperationException ex) { throw new SQLException("Jalankan form dari project Khanza atau gunakan main untuk pratinjau.", ex); }
        }, fungsi.koneksiDB::condbTransaksi);
    }
    public static final class Visit {
        public String noRawat = "", noRm = "", name = "", doctor = "", doctorCode = "", origin = "";
        public String patientNik = "", doctorNik = "", practitionerIhs = "";
        public String diagnosisCode = "", diagnosisName = "", secondaryDiagnosisCode = "", secondaryDiagnosisName = "";
        public String procedures = "", encounter = "", ihs = "", conditionId = "", secondaryConditionId = "";
        public String bloodPressure = "", pulse = "", respiratoryRate = "", spo2 = "", temperature = "", consciousness = "", measuredAt = "";
        public String clinicalSummary = "", allergies = "";
        public String sex = "", birthDate = "", birthPlace = "", phone = "", address = "", insurer = "";
        String clinicCode = "", province = "", city = "", district = "", village = "";
        String anamnesis = "", examination = "", gcs = "", consciousnessLevel = "";
        String painScore = "", ews = "", ewsMeasuredAt = "";
        PetugasIgd petugasIgd;
        public final List<String> sepNumbers = new ArrayList<String>(), warnings = new ArrayList<String>();
        public SatuSehatRujukanIGDRanapDraft draft;
        public boolean draftAvailable = true;
        SatuSehatRujukanIGDRanapDraft.Jenis asalPerawatan = SatuSehatRujukanIGDRanapDraft.Jenis.IGD;
        private boolean dokterTunggal;
        final List<String> identityIssues = new ArrayList<>();
    }
    static final class KunjunganIgd {
        final String noRawat, nama, rm;
        KunjunganIgd(String noRawat, String nama, String rm) {
            this.noRawat = noRawat;
            this.nama = nama;
            this.rm = rm;
        }
        @Override public String toString() { return noRawat + "  •  " + nama + "  •  RM " + rm; }
    }

    List<KunjunganIgd> cariKunjunganIgd(String kodePoli, String identitas) throws Exception {
        identitas = safe(identitas);
        if (safe(kodePoli).isEmpty() || !kataKunciPasienIgd(identitas))
            throw new IllegalArgumentException("Masukkan nomor RM atau NIK yang lengkap.");
        String nik = identitas.matches("[0-9]{16}") ? identitas : "";
        Connection c = connection();
        List<KunjunganIgd> hasil = new ArrayList<>();
        synchronized (c) {
            try (PreparedStatement p = prepare(c, "SELECT r.no_rawat,p.nm_pasien,p.no_rkm_medis "
                    + "FROM reg_periksa r JOIN pasien p ON p.no_rkm_medis=r.no_rkm_medis "
                    + "WHERE r.kd_poli=? AND r.stts<>'Batal' "
                    + "AND (p.no_rkm_medis=? OR (LENGTH(?)=16 AND p.no_ktp=?)) "
                    + "ORDER BY r.tgl_registrasi DESC,r.jam_reg DESC,r.no_rawat DESC LIMIT 20")) {
                p.setString(1, kodePoli);
                p.setString(2, identitas);
                p.setString(3, nik);
                p.setString(4, nik);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) hasil.add(new KunjunganIgd(r.getString(1), r.getString(2), r.getString(3)));
                }
            }
        }
        return hasil;
    }

    static final class PetugasIgd {
        final String nama, nik, kontak;
        PetugasIgd(String nama, String nik, String kontak) {
            this.nama = safe(nama);
            this.nik = safe(nik);
            this.kontak = safe(kontak);
        }
    }

    PetugasIgd petugasLoginIgd(String kode, String namaLogin) throws Exception {
        if (safe(kode).isEmpty()) return new PetugasIgd("", "", "");
        Connection c = connection();
        synchronized (c) {
            try (PreparedStatement p = prepare(c, "SELECT nama,no_ktp,telepon_wa FROM pegawai WHERE nik=?")) {
                p.setString(1, kode);
                try (ResultSet r = p.executeQuery()) {
                    if (r.next()) return new PetugasIgd(r.getString("nama"), r.getString("no_ktp"), r.getString("telepon_wa"));
                }
            }
        }
        return new PetugasIgd(namaLogin, "", "");
    }

    static boolean kataKunciPasienIgd(String identitas) {
        return identitas.matches("[A-Za-z0-9-]{1,16}");
    }
    public static final class HistoryItem {
        public final String rawat, rm, jenis, updatedBy, updatedAt;
        public final long version;
        HistoryItem(ResultSet r) throws SQLException {
            rawat = r.getString("no_rawat"); rm = r.getString("no_rm"); jenis = r.getString("jenis_rujukan");
            updatedBy = r.getString("updated_by"); updatedAt = String.valueOf(r.getTimestamp("updated_at")); version = r.getLong("version");
        }
    }
    public static final class DiseaseItem {
        public final String code, name;
        DiseaseItem(String code, String name) { this.code = safe(code); this.name = safe(name); }
        @Override public String toString() { return code + " - " + name; }
    }
    private Connection connection() throws Exception {
        Connection c = provider.get();
        if (c == null || c.isClosed()) throw new SQLException("Koneksi database tidak tersedia.");
        return c;
    }
    private static PreparedStatement prepare(Connection c, String sql) throws SQLException {
        PreparedStatement p = c.prepareStatement(sql);
        try { p.setQueryTimeout(15); } catch (SQLException unsupported) { /* Driver lama. */ }
        return p;
    }

    /** Gunakan ID yang dicatat modul pengiriman TTV untuk pemeriksaan IGD yang ditinjau. */
    List<String> cariObservationTtvIgd(String noRawat, String waktuPemeriksaan) throws Exception {
        if (safe(noRawat).isEmpty() || safe(waktuPemeriksaan).isEmpty()) return Collections.emptyList();
        java.time.LocalDateTime waktu = java.time.LocalDateTime.parse(safe(waktuPemeriksaan).replace(' ', 'T'));
        Set<String> ids = new LinkedHashSet<>();
        Connection c = connection();
        synchronized (c) {
            for (String jenis : Arrays.asList("tensi", "nadi", "respirasi", "suhu", "spo2", "gcs", "kesadaran")) {
                String sql = "SELECT id_observation FROM satu_sehat_observationttv" + jenis
                        + " WHERE no_rawat=? AND tgl_perawatan=? AND jam_rawat=? AND status='Ralan'";
                try (PreparedStatement p = prepare(c, sql)) {
                    p.setString(1, noRawat);
                    p.setDate(2, java.sql.Date.valueOf(waktu.toLocalDate()));
                    p.setTime(3, java.sql.Time.valueOf(waktu.toLocalTime()));
                    try (ResultSet rows = p.executeQuery()) {
                        while (rows.next()) {
                            String id = safe(rows.getString("id_observation"));
                            if (id.matches("[A-Za-z0-9.-]{1,64}")) ids.add(id);
                        }
                    }
                } catch (SQLException ex) {
                    if (!schemaMissing(ex)) throw ex;
                }
            }
        }
        return new ArrayList<>(ids);
    }

    /** Cari ICD-10 dari master penyakit lokal untuk picker diagnosis rujukan. */
    public List<DiseaseItem> searchDiseases(String keyword, int limit) throws Exception {
        return searchDiseases(keyword, limit, null);
    }

    List<DiseaseItem> searchDiseases(String keyword, int limit, java.util.function.Predicate<String> filter) throws Exception {
        String key = safe(keyword); int max = Math.max(10, Math.min(limit, 300));
        Connection c = connection(); synchronized (c) {
            List<DiseaseItem> out = new ArrayList<DiseaseItem>();
            String like = "%" + key.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            try (PreparedStatement p = prepare(c, "SELECT kd_penyakit,nm_penyakit FROM penyakit "
                    + "WHERE LOWER(kd_penyakit) LIKE ? ESCAPE '!' OR LOWER(nm_penyakit) LIKE ? ESCAPE '!' "
                    + "ORDER BY kd_penyakit" + (filter == null ? " LIMIT " + max : ""))) {
                p.setString(1, like); p.setString(2, like);
                try (ResultSet r = p.executeQuery()) {
                    while (out.size() < max && r.next()) {
                        String kode = safe(r.getString(1));
                        if (filter == null || filter.test(kode)) out.add(new DiseaseItem(kode, r.getString(2)));
                    }
                }
            }
            return out;
        }
    }

    /** Ambil Encounter yang sudah tersimpan untuk no.rawat tanpa memuat ulang seluruh draf. */
    public String findEncounterId(String noRawat) throws Exception {
        String rawat = safe(noRawat); if (rawat.isEmpty()) return "";
        Connection c = connection(); synchronized (c) {
            try (PreparedStatement p = prepare(c, "SELECT DISTINCT id_encounter FROM satu_sehat_encounter WHERE no_rawat=? "
                    + "AND TRIM(IFNULL(id_encounter,''))<>''")) {
                p.setString(1, rawat);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) return "";
                    String id = safe(r.getString(1));
                    if (r.next()) throw new IllegalStateException("Encounter lokal lebih dari satu untuk kunjungan ini.");
                    return id;
                }
            }
        }
    }

    public static final class IgdEncounterSource {
        public String locationId="", startedAt="";
        String locationStart="";
    }

    /** Hanya mapping lokasi IGD yang terhubung ke poli kunjungan; tidak memilih lokasi RS sembarang. */
    public IgdEncounterSource loadIgdEncounterSource(String noRawat) throws Exception {
        Connection c=connection();
        synchronized(c) {
            String poli, date, time;
            try(PreparedStatement p=prepare(c,"SELECT kd_poli,tgl_registrasi,jam_reg FROM reg_periksa WHERE no_rawat=?")) {
                p.setString(1,safe(noRawat));
                try(ResultSet r=p.executeQuery()) {
                    if(!r.next())throw new SQLException("Kunjungan IGD tidak ditemukan.");
                    poli=safe(r.getString(1));date=safe(r.getString(2));time=safe(r.getString(3));
                }
            }
            if(poli.isEmpty()||date.isEmpty()||time.isEmpty())
                throw new IllegalStateException("Poli atau waktu registrasi IGD belum tersedia.");
            IgdEncounterSource source=new IgdEncounterSource();
            source.startedAt=java.time.LocalDateTime.parse(date+"T"+time)
                    .atZone(java.time.ZoneId.of("Asia/Makassar"))
                    .withZoneSameInstant(java.time.ZoneOffset.UTC)
                    .format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            source.locationStart=source.startedAt;
            DatabaseMetaData meta=c.getMetaData();
            // Variasi nama tabel mapping Khanza; hanya pakai pasangan kd_poli -> ID Location yang tegas.
            String[] tables={"satu_sehat_mapping_lokasi_ralan","satu_sehat_mapping_lokasi","satu_sehat_lokasi","mapping_lokasi_satusehat"};
            for(String table:tables){
                Set<String> columns=new HashSet<String>();
                try(ResultSet r=meta.getColumns(c.getCatalog(),null,table,"%")) {
                    while(r.next())columns.add(r.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
                }
                String location="";
                for(String candidate:new String[]{"id_lokasi","id_lokasi_satu_sehat","id_lokasi_satusehat","id_location"})
                    if(columns.contains(candidate)){location=candidate;break;}
                if(!columns.contains("kd_poli")||location.isEmpty())continue;
                // Nama tabel/kolom di atas berasal dari daftar tetap dan diverifikasi lewat metadata.
                String sql="SELECT DISTINCT "+location+" FROM "+table
                        +" WHERE kd_poli=? AND TRIM(IFNULL("+location+",''))<>''";
                try(PreparedStatement p=prepare(c,sql)){
                    p.setString(1,poli);
                    try(ResultSet r=p.executeQuery()){
                        while(r.next()){
                            String id=safe(r.getString(1));
                            if(id.startsWith("Location/"))id=id.substring("Location/".length());
                            if(!source.locationId.isEmpty()&&!source.locationId.equals(id))
                                throw new IllegalStateException("Mapping Location IGD untuk poli "+poli+" lebih dari satu.");
                            source.locationId=id;
                        }
                    }
                }
            }
            if(source.locationId.isEmpty())
                throw new IllegalStateException("Location SATUSEHAT poli "+poli
                        +" belum ditemukan pada mapping lokasi. Periksa mapping lokasi IGD.");
            return source;
        }
    }

    private IgdEncounterSource loadRanapEncounterSource(String rawat) throws Exception {
        Connection c = connection();
        synchronized (c) {
            IgdEncounterSource source = new IgdEncounterSource();
            String first = "SELECT tgl_masuk,jam_masuk FROM kamar_inap WHERE no_rawat=? "
                    + "ORDER BY tgl_masuk,jam_masuk LIMIT 1";
            try (PreparedStatement p = prepare(c, first)) {
                p.setString(1, rawat);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) throw new IllegalStateException("Data masuk kamar rawat inap belum tercatat.");
                    source.startedAt = waktuMasukRanap(r);
                }
            }
            String latest = "SELECT ki.tgl_masuk,ki.jam_masuk,ki.kd_kamar,m.id_lokasi_satusehat "
                    + "FROM kamar_inap ki LEFT JOIN satu_sehat_mapping_lokasi_ranap m ON m.kd_kamar=ki.kd_kamar "
                    + "WHERE ki.no_rawat=? ORDER BY ki.tgl_masuk DESC,ki.jam_masuk DESC LIMIT 2";
            try (PreparedStatement p = prepare(c, latest)) {
                p.setString(1, rawat);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) throw new IllegalStateException("Kamar rawat inap belum tercatat.");
                    String kamar = safe(r.getString("kd_kamar"));
                    source.locationId = safe(r.getString("id_lokasi_satusehat"));
                    source.locationStart = waktuMasukRanap(r);
                    if (r.next() && source.locationStart.equals(waktuMasukRanap(r))
                            && (!kamar.equals(safe(r.getString("kd_kamar")))
                            || !source.locationId.equals(safe(r.getString("id_lokasi_satusehat"))))) {
                        throw new IllegalStateException("Kamar terakhir atau mapping Location Rawat Inap ambigu.");
                    }
                    if (source.locationId.isEmpty()) {
                        throw new IllegalStateException("Mapping Location SATUSEHAT untuk kamar " + kamar + " belum tersedia.");
                    }
                }
            }
            return source;
        }
    }

    private static String waktuMasukRanap(ResultSet r) throws SQLException {
        java.sql.Date tanggal = r.getDate("tgl_masuk");
        java.sql.Time jam = r.getTime("jam_masuk");
        if (tanggal == null || jam == null) throw new IllegalStateException("Waktu masuk kamar belum lengkap.");
        return tanggal.toLocalDate().atTime(jam.toLocalTime()).atZone(java.time.ZoneId.of("Asia/Makassar"))
                .withZoneSameInstant(java.time.ZoneOffset.UTC)
                .format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    /** Simpan hasil POST agar modul bridging lain menemukan Encounter kunjungan yang sama. */
    public void cacheEncounterId(String noRawat,String encounterId) throws Exception {
        String rawat=safe(noRawat),id=safe(encounterId);
        if(rawat.isEmpty()||id.isEmpty())throw new IllegalArgumentException("No. rawat/ID Encounter kosong.");
        Connection c=connection();synchronized(c){
            try(PreparedStatement p=prepare(c,"SELECT id_encounter FROM satu_sehat_encounter WHERE no_rawat=?")){
                p.setString(1,rawat);
                try(ResultSet r=p.executeQuery()){
                    while(r.next()){
                        String existing=safe(r.getString(1));
                        if(!existing.isEmpty()&&!existing.equals(id))
                            throw new IllegalStateException("Encounter lokal berbeda untuk no. rawat ini: "+existing);
                        if(existing.equals(id))return;
                    }
                }
            }
            try(PreparedStatement p=prepare(c,"UPDATE satu_sehat_encounter SET id_encounter=? "
                    +"WHERE no_rawat=? AND TRIM(IFNULL(id_encounter,''))=''")){
                p.setString(1,id);p.setString(2,rawat);
                if(p.executeUpdate()>0)return;
            }
            try(PreparedStatement p=prepare(c,"INSERT INTO satu_sehat_encounter(no_rawat,id_encounter) VALUES(?,?)")){
                p.setString(1,rawat);p.setString(2,id);p.executeUpdate();
            }
        }
    }

    /** Ambil Condition existing untuk diagnosis/no.rawat tertentu. */
    public String findConditionId(String noRawat, String diagnosisCode) throws Exception {
        return findConditionId(noRawat, diagnosisCode, null);
    }

    private String findConditionId(String noRawat, String diagnosisCode,
            SatuSehatRujukanIGDRanapDraft.Jenis jenis) throws Exception {
        String rawat = safe(noRawat), code = safe(diagnosisCode); if (rawat.isEmpty() || code.isEmpty()) return "";
        Connection c = connection(); synchronized (c) {
            try (PreparedStatement p = prepare(c, "SELECT DISTINCT id_condition FROM satu_sehat_condition WHERE no_rawat=? "
                    + "AND kd_penyakit=? AND TRIM(IFNULL(id_condition,''))<>''"
                    + (jenis == null ? "" : " AND status=?"))) {
                p.setString(1, rawat); p.setString(2, code);
                if (jenis != null) p.setString(3, jenis.statusDiagnosis);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) return "";
                    String id = safe(r.getString(1));
                    if (r.next()) throw new IllegalStateException("Condition lokal lebih dari satu untuk diagnosis ini.");
                    return id;
                }
            }
        }
    }

    String findEncounterForVisit(String noRawat, String patientIhs) throws Exception {
        String id;
        try {
            id = findEncounterId(noRawat);
        } catch (SQLException ex) {
            if (!schemaMissing(ex)) throw ex;
            id = "";
        }
        return id.isEmpty() ? referensi.cariEncounterKunjungan(noRawat, patientIhs) : id;
    }

    String findConditionForVisit(String noRawat, String diagnosisCode, String patientIhs, String encounter)
            throws Exception {
        return findConditionForVisit(noRawat, diagnosisCode, patientIhs, encounter, null);
    }

    private String findConditionForVisit(String noRawat, String diagnosisCode, String patientIhs, String encounter,
            SatuSehatRujukanIGDRanapDraft.Jenis jenis) throws Exception {
        if (safe(diagnosisCode).isEmpty()) return "";
        String id;
        try {
            id = findConditionId(noRawat, diagnosisCode, jenis);
        } catch (SQLException ex) {
            if (!schemaMissing(ex)) throw ex;
            id = "";
        }
        return id.isEmpty() ? referensi.cariConditionKunjungan(patientIhs, encounter, diagnosisCode) : id;
    }

    /** Simpan ID Condition hasil POST ke cache existing Khanza. Tidak mengubah diagnosis rekam medis. */
    public void cacheConditionId(String noRawat, String diagnosisCode, SatuSehatRujukanIGDRanapDraft.Jenis jenis, String conditionId) throws Exception {
        String rawat=safe(noRawat), code=safe(diagnosisCode), id=safe(conditionId);
        if(rawat.isEmpty()||code.isEmpty()||id.isEmpty()||jenis==null)throw new IllegalArgumentException("Identitas Condition belum lengkap.");
        Connection c=connection(); synchronized(c){
            try(PreparedStatement u=prepare(c,"UPDATE satu_sehat_condition SET id_condition=? WHERE no_rawat=? AND kd_penyakit=? AND status=?")){
                u.setString(1,id);u.setString(2,rawat);u.setString(3,code);u.setString(4,jenis.statusDiagnosis);
                if(u.executeUpdate()>0)return;
            }
            try(PreparedStatement i=prepare(c,"INSERT INTO satu_sehat_condition(no_rawat,kd_penyakit,status,id_condition) VALUES(?,?,?,?)")){
                i.setString(1,rawat);i.setString(2,code);i.setString(3,jenis.statusDiagnosis);i.setString(4,id);i.executeUpdate();
            }
        }
    }
    public Visit loadVisit(String rawat, SatuSehatRujukanIGDRanapDraft.Jenis jenis) throws Exception {
        return loadVisitInternal(rawat, jenis, true, true);
    }
    /** Ambil ulang sumber data klinis/registrasi TANPA memuat payload draf lama. */
    public Visit loadVisitFresh(String rawat, SatuSehatRujukanIGDRanapDraft.Jenis jenis) throws Exception {
        return loadVisitInternal(rawat, jenis, false, true);
    }
    Visit loadVisitLokal(String rawat, SatuSehatRujukanIGDRanapDraft.Jenis jenis, boolean includeDraft) throws Exception {
        return loadVisitInternal(rawat, jenis, includeDraft, false);
    }
    private Visit loadVisitInternal(String rawat, SatuSehatRujukanIGDRanapDraft.Jenis jenis,
            boolean includeDraft, boolean lookup) throws Exception {
        rawat = SatuSehatRujukanIGDRanapDraft.safe(rawat);
        if (rawat.isEmpty() || rawat.length() > 32 || jenis == null) throw new IllegalArgumentException("No. rawat atau jenis tidak valid.");
        Connection c = connection();
        Visit v = new Visit();
        boolean dokterTunggal;
        synchronized (c) {
            try (PreparedStatement p = prepare(c, "SELECT rp.no_rawat,rp.no_rkm_medis,ps.nm_pasien,ps.no_ktp AS no_ktp_pasien,"
                    + "dk.nm_dokter,rp.kd_dokter,pg.no_ktp AS no_ktp_dokter,rp.kd_poli,pl.nm_poli,"
                    + "EXISTS(SELECT 1 FROM kamar_inap ki WHERE ki.no_rawat=rp.no_rawat) AS ada_kamar_rawat "
                    + "FROM reg_periksa rp JOIN pasien ps ON ps.no_rkm_medis=rp.no_rkm_medis "
                    + "LEFT JOIN dokter dk ON dk.kd_dokter=rp.kd_dokter "
                    + "LEFT JOIN pegawai pg ON pg.nik=dk.kd_dokter "
                    + "LEFT JOIN poliklinik pl ON pl.kd_poli=rp.kd_poli WHERE rp.no_rawat=?")) {
                p.setString(1, rawat);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) throw new SQLException("Kunjungan tidak ditemukan. Periksa no. rawat.", "02000");
                    v.noRawat = r.getString("no_rawat"); v.noRm = r.getString("no_rkm_medis");
                    v.name = r.getString("nm_pasien"); v.patientNik = safe(r.getString("no_ktp_pasien"));
                    v.doctor = r.getString("nm_dokter"); v.doctorCode = safe(r.getString("kd_dokter"));
                    v.doctorNik = safe(r.getString("no_ktp_dokter"));
                    String poliName=safe(r.getString("nm_poli")), poliCode=safe(r.getString("kd_poli"));
                    if (r.getBoolean("ada_kamar_rawat")) v.asalPerawatan = SatuSehatRujukanIGDRanapDraft.Jenis.RANAP;
                    v.clinicCode = poliCode;
                    v.origin = poliName.isEmpty() ? (poliCode.isEmpty()?"":"Poli asal: "+poliCode) : "Poli asal: "+poliName+(poliCode.isEmpty()?"":" ["+poliCode+"]");
                }
            }
            {
                try (PreparedStatement p = prepare(c, "SELECT ps.jk,ps.tgl_lahir,ps.tmp_lahir,ps.no_tlp,ps.alamat,pj.png_jawab "
                        + "FROM reg_periksa rp JOIN pasien ps ON ps.no_rkm_medis=rp.no_rkm_medis "
                        + "LEFT JOIN penjab pj ON pj.kd_pj=rp.kd_pj WHERE rp.no_rawat=?")) {
                    p.setString(1, rawat);
                    try (ResultSet r = p.executeQuery()) {
                        if (r.next()) {
                            String kode = safe(r.getString("jk"));
                            v.sex = "L".equals(kode) ? "Laki-laki" : "P".equals(kode) ? "Perempuan" : kode;
                            java.sql.Date lahir = r.getDate("tgl_lahir");
                            if (lahir != null) v.birthDate = lahir.toLocalDate().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
                            v.birthPlace = safe(r.getString("tmp_lahir"));
                            v.phone = safe(r.getString("no_tlp"));
                            v.address = safe(r.getString("alamat"));
                            v.insurer = safe(r.getString("png_jawab"));
                        }
                    }
                } catch (SQLException ex) { optionalFailure(v, "Demografi pasien", ex); }
                try (PreparedStatement p = prepare(c, "SELECT pr.nm_prop,kb.nm_kab,kc.nm_kec,kl.nm_kel "
                        + "FROM pasien ps LEFT JOIN propinsi pr ON pr.kd_prop=ps.kd_prop "
                        + "LEFT JOIN kabupaten kb ON kb.kd_kab=ps.kd_kab "
                        + "LEFT JOIN kecamatan kc ON kc.kd_kec=ps.kd_kec "
                        + "LEFT JOIN kelurahan kl ON kl.kd_kel=ps.kd_kel WHERE ps.no_rkm_medis=?")) {
                    p.setString(1, v.noRm);
                    try (ResultSet r = p.executeQuery()) {
                        if (r.next()) {
                            v.province = safe(r.getString(1));
                            v.city = safe(r.getString(2));
                            v.district = safe(r.getString(3));
                            v.village = safe(r.getString(4));
                        }
                    }
                } catch (SQLException ex) { optionalFailure(v, "Wilayah domisili IGD", ex); }
            }
            // Jenis rujukan tidak menentukan kelas Encounter atau sumber rekam medis.
            boolean asalRanap = v.asalPerawatan == SatuSehatRujukanIGDRanapDraft.Jenis.RANAP;
            dokterTunggal = !asalRanap;
            try (PreparedStatement p = prepare(c, "SELECT dp.kd_penyakit,py.nm_penyakit FROM diagnosa_pasien dp "
                    + "LEFT JOIN penyakit py ON py.kd_penyakit=dp.kd_penyakit "
                    + "WHERE dp.no_rawat=? AND dp.prioritas='1' AND dp.status=? ORDER BY dp.kd_penyakit")) {
                p.setString(1, rawat); p.setString(2, v.asalPerawatan.statusDiagnosis);
                try (ResultSet r = p.executeQuery()) {
                    if (r.next()) { v.diagnosisCode = r.getString(1); v.diagnosisName = r.getString(2); }
                    if (r.next()) { v.diagnosisCode = ""; v.diagnosisName = ""; v.warnings.add("Lebih dari satu diagnosis prioritas 1; isi diagnosis rujukan setelah ditinjau."); }
                }
            } catch (SQLException ex) { optionalFailure(v, "Diagnosis", ex); }
            // Postman Rujukan Pasien 30-06-2026 mengirim secondary-diagnosis pada
            // Task pencarian kandidat bila diagnosis sekunder tersedia. Ambil
            // hanya prioritas 2 yang tunggal; jika ambigu jangan mengarang data.
            try (PreparedStatement p = prepare(c, "SELECT dp.kd_penyakit,py.nm_penyakit FROM diagnosa_pasien dp "
                    + "LEFT JOIN penyakit py ON py.kd_penyakit=dp.kd_penyakit "
                    + "WHERE dp.no_rawat=? AND dp.prioritas='2' AND dp.status=? ORDER BY dp.kd_penyakit")) {
                p.setString(1, rawat); p.setString(2, v.asalPerawatan.statusDiagnosis);
                try (ResultSet r = p.executeQuery()) {
                    if (r.next()) { v.secondaryDiagnosisCode = safe(r.getString(1)); v.secondaryDiagnosisName = safe(r.getString(2)); }
                    if (r.next()) { v.secondaryDiagnosisCode = ""; v.secondaryDiagnosisName = ""; v.warnings.add("Lebih dari satu diagnosis prioritas 2; secondary-diagnosis tidak diisi otomatis."); }
                }
            } catch (SQLException ex) { optionalFailure(v, "Diagnosis sekunder", ex); }
            if (asalRanap) {
                // Rawat inap: prioritaskan DPJP dan bangsal terbaru, bukan dokter/poli registrasi awal.
                try (PreparedStatement p = prepare(c, "SELECT d.kd_dokter,d.nm_dokter,pg.no_ktp FROM dpjp_ranap dr "
                        + "JOIN dokter d ON d.kd_dokter=dr.kd_dokter LEFT JOIN pegawai pg ON pg.nik=d.kd_dokter "
                        + "WHERE dr.no_rawat=? ORDER BY dr.kd_dokter")) {
                    p.setString(1, rawat); try (ResultSet r=p.executeQuery()) {
                        if (r.next()) {
                            v.doctorCode = safe(r.getString(1));
                            v.doctor = safe(r.getString(2));
                            v.doctorNik = safe(r.getString(3));
                            dokterTunggal = !r.next();
                            if (!dokterTunggal) v.warnings.add("DPJP lebih dari satu. Verifikasi DPJP tujuan pengiriman sebelum mengisi IHS.");
                        } else {
                            v.warnings.add("DPJP rawat inap belum tercatat.");
                        }
                    }
                } catch(SQLException ex){optionalFailure(v,"DPJP rawat inap",ex);}
                try (PreparedStatement p = prepare(c, "SELECT ki.kd_kamar,b.nm_bangsal FROM kamar_inap ki "
                        + "LEFT JOIN kamar k ON k.kd_kamar=ki.kd_kamar LEFT JOIN bangsal b ON b.kd_bangsal=k.kd_bangsal "
                        + "WHERE ki.no_rawat=? ORDER BY ki.tgl_masuk DESC,ki.jam_masuk DESC LIMIT 1")) {
                    p.setString(1,rawat);try(ResultSet r=p.executeQuery()){
                        if(r.next()){String kamar=safe(r.getString(1)),bangsal=safe(r.getString(2));v.origin=bangsal.isEmpty()?kamar:(bangsal+(kamar.isEmpty()?"":" / "+kamar));}
                    }
                } catch(SQLException ex){optionalFailure(v,"Bangsal rawat inap",ex);}
            }
            try (PreparedStatement p = prepare(c, "SELECT DISTINCT kode FROM prosedur_pasien WHERE no_rawat=? AND status=? ORDER BY kode")) {
                p.setString(1, rawat); p.setString(2, v.asalPerawatan.statusDiagnosis);
                Set<String> codes = new LinkedHashSet<String>();
                try (ResultSet r = p.executeQuery()) { while (r.next()) codes.add(r.getString(1)); }
                v.procedures = String.join(", ", codes);
            } catch (SQLException ex) { optionalFailure(v, "Prosedur", ex); }
            try (PreparedStatement p = prepare(c, "SELECT DISTINCT no_sep FROM bridging_sep WHERE no_rawat=? ORDER BY no_sep")) {
                p.setString(1, rawat);
                try (ResultSet r = p.executeQuery()) { while (r.next()) { String sep = r.getString(1); if (sep != null && !sep.trim().isEmpty()) v.sepNumbers.add(sep); } }
            } catch (SQLException ex) { optionalFailure(v, "SEP", ex); }
            try {
                v.encounter = findEncounterId(rawat);
            } catch (SQLException | IllegalStateException ex) {
                v.warnings.add("Encounter lokal: " + BPJSSiapkanIdentitasRujukan.pesan(ex));
            }
            if (!v.patientNik.isEmpty()) {
                try (PreparedStatement p = prepare(c, "SELECT DISTINCT ihs_pasien FROM satu_sehat_pasien "
                        + "WHERE no_ktp=? AND TRIM(IFNULL(ihs_pasien,''))<>''")) {
                    p.setString(1, v.patientNik);
                    try (ResultSet r = p.executeQuery()) {
                        if (r.next()) v.ihs = safe(r.getString(1));
                        if (r.next()) {
                            v.ihs = "";
                            v.warnings.add("IHS pasien lokal lebih dari satu; gunakan hasil verifikasi SATUSEHAT.");
                        }
                    }
                } catch (SQLException ex) { optionalFailure(v, "IHS pasien lokal", ex); }
            } else {
                v.warnings.add("NIK pasien kosong; IHS pasien tidak dapat dicari ke SATUSEHAT.");
            }

            if (dokterTunggal && !v.doctorNik.isEmpty()) {
                try (PreparedStatement p = prepare(c, "SELECT DISTINCT ihs_praktisi FROM satu_sehat_praktisi "
                        + "WHERE no_ktp=? AND TRIM(IFNULL(ihs_praktisi,''))<>''")) {
                    p.setString(1, v.doctorNik);
                    try (ResultSet r = p.executeQuery()) {
                        if (r.next()) v.practitionerIhs = safe(r.getString(1));
                        if (r.next()) {
                            v.practitionerIhs = "";
                            v.warnings.add("IHS dokter lokal lebih dari satu; gunakan hasil verifikasi SATUSEHAT.");
                        }
                    }
                } catch (SQLException ex) { optionalFailure(v, "IHS dokter lokal", ex); }
            } else if (dokterTunggal) {
                v.warnings.add("NIK dokter/DPJP kosong; IHS dokter tidak dapat dicari ke SATUSEHAT.");
            }
            // Tanda vital/pemeriksaan terbaru. IGD memakai pemeriksaan_ralan, rawat inap pemeriksaan_ranap.
            String pemeriksaanTable = asalRanap ? "pemeriksaan_ranap" : "pemeriksaan_ralan";
            try (PreparedStatement p = prepare(c, "SELECT suhu_tubuh,tensi,nadi,respirasi,spo2,gcs,kesadaran,keluhan,pemeriksaan,alergi,tgl_perawatan,jam_rawat "
                    + "FROM "+pemeriksaanTable+" WHERE no_rawat=? ORDER BY tgl_perawatan DESC,jam_rawat DESC LIMIT 1")) {
                p.setString(1,rawat);try(ResultSet r=p.executeQuery()){
                    if(r.next()){
                        v.temperature=safe(r.getString("suhu_tubuh"));v.bloodPressure=safe(r.getString("tensi"));v.pulse=safe(r.getString("nadi"));
                        v.respiratoryRate=safe(r.getString("respirasi"));v.spo2=safe(r.getString("spo2"));
                        String kes=safe(r.getString("kesadaran")),gcs=safe(r.getString("gcs"));v.consciousness=kes.isEmpty()?gcs:(kes+(gcs.isEmpty()?"":" / GCS "+gcs));
                        String kel=safe(r.getString("keluhan")),per=safe(r.getString("pemeriksaan"));
                        v.anamnesis=kel;v.examination=per;v.gcs=gcs;v.consciousnessLevel=kes;
                        v.clinicalSummary=kel.isEmpty()?per:(per.isEmpty()?kel:(kel+" | Pemeriksaan: "+per));v.allergies=safe(r.getString("alergi"));
                        String tgl=String.valueOf(r.getDate("tgl_perawatan")),jam=safe(r.getString("jam_rawat"));
                        v.measuredAt=("null".equalsIgnoreCase(tgl)?"":tgl)+(jam.isEmpty()?"":" "+jam);
                    }
                }
            } catch(SQLException ex){optionalFailure(v,"Tanda vital/pemeriksaan terbaru",ex);}
            if (!asalRanap) {
                try (PreparedStatement p = prepare(c, "SELECT skala_nyeri,total_score,klasifikasi,tanggal,jam "
                        + "FROM ews_rajal WHERE no_rawat=? ORDER BY tanggal DESC,jam DESC LIMIT 1")) {
                    p.setString(1, rawat);
                    try (ResultSet r = p.executeQuery()) {
                        if (r.next()) {
                            String nyeri = safe(r.getString("skala_nyeri"));
                            if (nyeri.matches("(?:[0-9]|10)")) v.painScore = nyeri;
                            String skor = safe(r.getString("total_score"));
                            String kelas = safe(r.getString("klasifikasi"));
                            v.ews = kelas.isEmpty() ? skor : (skor.isEmpty() ? kelas : skor + " · " + kelas);
                            v.ewsMeasuredAt = (safe(r.getString("tanggal")) + " " + safe(r.getString("jam"))).trim();
                        }
                    }
                } catch (SQLException ex) { optionalFailure(v, "EWS kunjungan IGD", ex); }
            }

            v.draft = new SatuSehatRujukanIGDRanapDraft(v.noRawat, v.noRm, jenis);
            v.draft.set("diagnosis_code", v.diagnosisCode); v.draft.set("diagnosis_name", v.diagnosisName);
            v.draft.set("doctor", v.doctor); v.draft.set("origin", v.origin); v.draft.set("procedures", v.procedures);
            v.draft.set("blood_pressure",v.bloodPressure);v.draft.set("pulse",v.pulse);v.draft.set("respiratory_rate",v.respiratoryRate);
            v.draft.set("spo2",v.spo2);v.draft.set("temperature",v.temperature);v.draft.set("consciousness",v.consciousness);v.draft.set("measured_at",v.measuredAt);
            v.draft.set("clinical",v.clinicalSummary);v.draft.set("allergies",v.allergies);
            v.draft.set("igd_anamnesis", v.anamnesis);
            if (jenis == SatuSehatRujukanIGDRanapDraft.Jenis.IGD) {
                v.draft.set("clinical", v.examination);
            }
            if(includeDraft) try { loadDraft(c, v); }
            catch (SQLException ex) {
                if (!schemaMissing(ex)) throw ex;
                v.draftAvailable = false; v.warnings.add("Tabel/kolom draf belum tersedia. Periksa SQL pemasangan sebelum menyimpan.");
            }
        }

        v.dokterTunggal = dokterTunggal;
        isiDiagnosisSekunder(v);
        if (lookup) lengkapiReferensi(c, v);
        return v;
    }

    private void lengkapiIhs(Connection c, Visit v, boolean buatPasien, List<String> catatan) {
        if (v.ihs.isEmpty() && !v.patientNik.isEmpty()) {
            try {
                v.ihs = referensi.cariIhsPasien(v.patientNik);
                if (v.ihs.isEmpty() && buatPasien) {
                    v.ihs = referensi.daftarkanPasienRujukan(c, v.noRawat, v.noRm, v.patientNik);
                }
                if (!v.ihs.isEmpty()) {
                    synchronized (c) { upsertPasienIhs(c, v.patientNik, v.noRm, v.ihs); }
                } else {
                    catatan.add("IHS pasien tidak ditemukan di SATUSEHAT untuk NIK terdaftar.");
                }
            } catch (Exception ex) {
                catatan.add("IHS pasien: " + BPJSSiapkanIdentitasRujukan.pesan(ex));
            }
        }
        if (v.dokterTunggal && v.practitionerIhs.isEmpty() && !v.doctorNik.isEmpty()) {
            try {
                v.practitionerIhs = referensi.cariIhsDokter(v.doctorNik);
                if (!v.practitionerIhs.isEmpty()) {
                    synchronized (c) { upsertPraktisiIhs(c, v.doctorNik, v.doctorCode, v.practitionerIhs); }
                } else {
                    catatan.add("IHS dokter/DPJP belum ditemukan. Periksa NIK pada Master Nakes/SISDMK.");
                }
            } catch (Exception ex) {
                catatan.add("IHS dokter/DPJP: " + BPJSSiapkanIdentitasRujukan.pesan(ex));
            }
        }
        if (v.draft.get("practitioner_ihs").isEmpty()) v.draft.set("practitioner_ihs", v.practitionerIhs);
    }

    private void lengkapiReferensi(Connection c, Visit v) {
        lengkapiIhs(c, v, false, v.warnings);
        if (v.encounter.isEmpty() && !v.ihs.isEmpty()) {
            try {
                v.encounter = findEncounterForVisit(v.noRawat, v.ihs);
                if (v.encounter.isEmpty()) v.warnings.add("Encounter belum ditemukan. Buka Kirim Encounter bila perlu.");
            } catch (Exception ex) {
                v.warnings.add("Encounter: " + BPJSSiapkanIdentitasRujukan.pesan(ex));
            }
        }
        v.conditionId = lengkapiCondition(v, "diagnosis_code", "condition_id", "Condition diagnosis");
        v.secondaryConditionId = lengkapiCondition(v, "secondary_diagnosis_code", "secondary_condition_id", "Condition diagnosis sekunder");
    }

    private void isiDiagnosisSekunder(Visit v) {
        if (v.draft.get("secondary_diagnosis_code").isEmpty()) v.draft.set("secondary_diagnosis_code", v.secondaryDiagnosisCode);
        if (v.draft.get("secondary_diagnosis_code").equalsIgnoreCase(v.secondaryDiagnosisCode)
                && v.draft.get("secondary_diagnosis_name").isEmpty()) {
            v.draft.set("secondary_diagnosis_name", v.secondaryDiagnosisName);
        }
    }

    /** Satu alur untuk pembukaan form dan percobaan ulang. ID parsial tetap dikembalikan. */
    Visit siapkanIdentitas(Visit v, SatuSehatRujukanIGDRanapApi api) {
        if (lockProvider == null) {
            synchronized (LOCAL_IDENTITY_LOCK) {
                lengkapiIdentitas(v, api);
            }
            return v;
        }
        String identity = v.patientNik.matches("[0-9]{16}") ? v.patientNik : v.noRm;
        String key = "rbkp-ihs-" + UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        // Pakai koneksi khusus agar operasi HTTP tidak menahan koneksi utama Khanza.
        try (Connection lock = lockProvider.get();
                PreparedStatement p = prepare(lock, "SELECT GET_LOCK(?, 8)")) {
            p.setString(1, key);
            try (ResultSet rs = p.executeQuery()) {
                if (!rs.next() || rs.getInt(1) != 1) {
                    v.identityIssues.add("Identitas pasien sedang diproses di sesi lain. Klik Buat Encounter untuk mencoba lagi.");
                    return v;
                }
            }
            try {
                lengkapiIdentitas(v, api);
            } finally {
                try (PreparedStatement unlock = prepare(lock, "SELECT RELEASE_LOCK(?)")) {
                    unlock.setString(1, key);
                    unlock.execute();
                }
            }
        } catch (Exception ex) {
            v.identityIssues.add("Sinkronisasi identitas: " + BPJSSiapkanIdentitasRujukan.pesan(ex));
        }
        return v;
    }

    private void lengkapiIdentitas(Visit v, SatuSehatRujukanIGDRanapApi api) {
        boolean bolehBuat = v.draft.get("careplan_id").isEmpty() && v.draft.get("service_request_id").isEmpty();
        try {
            lengkapiIhs(connection(), v, bolehBuat, v.identityIssues);
        } catch (Exception ex) {
            v.identityIssues.add("IHS: " + BPJSSiapkanIdentitasRujukan.pesan(ex));
        }
        if (v.ihs.isEmpty()) return;

        boolean encounterBaru = false;
        if (v.encounter.isEmpty()) {
            try {
                v.encounter = findEncounterForVisit(v.noRawat, v.ihs);
                if (v.encounter.isEmpty() && bolehBuat && v.draft.get("task_pre_id").isEmpty()) {
                    if (v.practitionerIhs.isEmpty()) {
                        throw new IllegalStateException("IHS dokter/DPJP terverifikasi diperlukan untuk membuat Encounter.");
                    }
                    IgdEncounterSource sumber = v.asalPerawatan == SatuSehatRujukanIGDRanapDraft.Jenis.IGD
                            ? loadIgdEncounterSource(v.noRawat) : loadRanapEncounterSource(v.noRawat);
                    v.encounter = idRespons(api.buatEncounter(v.asalPerawatan, v.noRawat, v.ihs, v.name,
                            v.practitionerIhs, sumber.locationId, sumber.startedAt, sumber.locationStart), "Encounter");
                    encounterBaru = true;
                }
                if (v.encounter.isEmpty()) {
                    v.identityIssues.add("Encounter untuk Task rujukan yang tersimpan belum ditemukan.");
                    return;
                }
                try {
                    cacheEncounterId(v.noRawat, v.encounter);
                } catch (Exception ex) {
                    v.identityIssues.add("Encounter diperoleh, tetapi cache lokal gagal disimpan.");
                }
            } catch (Exception ex) {
                v.identityIssues.add("Encounter: " + BPJSSiapkanIdentitasRujukan.pesan(ex));
                return;
            }
        }
        if (encounterBaru) {
            v.draft.set("condition_id", "");
            v.draft.set("secondary_condition_id", "");
        }
        v.conditionId = siapkanCondition(v, api, bolehBuat, encounterBaru);
        if (encounterBaru) {
            try {
                String kode = v.draft.get("secondary_diagnosis_code");
                v.secondaryConditionId = referensi.cariConditionKunjungan(v.ihs, v.encounter, kode);
                v.draft.set("secondary_condition_id", v.secondaryConditionId);
            } catch (Exception ex) {
                v.identityIssues.add("Condition sekunder: " + BPJSSiapkanIdentitasRujukan.pesan(ex));
            }
        } else if (!v.draft.get("secondary_diagnosis_code").isEmpty()) {
            v.secondaryConditionId = lengkapiCondition(v, "secondary_diagnosis_code", "secondary_condition_id",
                    "Condition diagnosis sekunder");
        }
    }

    private String siapkanCondition(Visit v, SatuSehatRujukanIGDRanapApi api,
            boolean bolehBuat, boolean encounterBaru) {
        String kode = v.draft.get("diagnosis_code");
        String id = v.draft.get("condition_id");
        if (!id.isEmpty() || kode.isEmpty()) return id;
        try {
            id = encounterBaru ? referensi.cariConditionKunjungan(v.ihs, v.encounter, kode)
                    : findConditionForVisit(v.noRawat, kode, v.ihs, v.encounter, v.asalPerawatan);
            if (id.isEmpty() && bolehBuat) {
                id = idRespons(api.kirimCondition(v.ihs, v.encounter, v.name, kode,
                        v.draft.get("diagnosis_name")), "Condition");
            }
            if (!id.isEmpty()) {
                v.draft.set("condition_id", id);
                try {
                    cacheConditionId(v.noRawat, kode, v.asalPerawatan, id);
                } catch (Exception ex) {
                    v.identityIssues.add("Condition diperoleh, tetapi cache lokal gagal disimpan.");
                }
            }
        } catch (Exception ex) {
            v.identityIssues.add("Condition: " + BPJSSiapkanIdentitasRujukan.pesan(ex));
        }
        return id;
    }

    private static String idRespons(com.fasterxml.jackson.databind.JsonNode response, String type) {
        String id = response.path("id").asText().trim();
        String resource = response.path("resourceType").asText();
        if ((!resource.isEmpty() && !type.equals(resource)) || !id.matches("[A-Za-z0-9.\\-]{1,64}")) {
            throw new IllegalStateException("SATUSEHAT belum mengembalikan ID " + type + ".");
        }
        return id;
    }

    private String lengkapiCondition(Visit v, String kodeKey, String idKey, String label) {
        String id = v.draft.get(idKey);
        if (!id.isEmpty()) return id;
        String kode = v.draft.get(kodeKey);
        if (kode.isEmpty()) return "";
        try {
            id = findConditionForVisit(v.noRawat, kode, v.ihs, v.encounter, v.asalPerawatan);
            v.draft.set(idKey, id);
            if (id.isEmpty() && !v.encounter.isEmpty() && !v.ihs.isEmpty()) {
                v.warnings.add(label + " belum ditemukan.");
            }
            return id;
        } catch (Exception ex) {
            v.warnings.add(label + ": " + BPJSSiapkanIdentitasRujukan.pesan(ex));
            return "";
        }
    }

    private static String safe(String value) { return value == null ? "" : value.trim(); }

    private static void upsertPasienIhs(Connection c, String nik, String noRm, String ihs) {
        if (c == null || nik.isEmpty() || ihs.isEmpty()) return;
        try (PreparedStatement u = prepare(c, "UPDATE satu_sehat_pasien SET no_rkm_medis=?,ihs_pasien=? WHERE no_ktp=?")) {
            u.setString(1, noRm); u.setString(2, ihs); u.setString(3, nik);
            if (u.executeUpdate() > 0) return;
        } catch (SQLException ignored) { return; }
        try (PreparedStatement i = prepare(c, "INSERT INTO satu_sehat_pasien(no_ktp,no_rkm_medis,ihs_pasien) VALUES(?,?,?)")) {
            i.setString(1, nik); i.setString(2, noRm); i.setString(3, ihs); i.executeUpdate();
        } catch (SQLException ignored) { /* Lookup tetap boleh dipakai walau cache gagal disimpan. */ }
    }

    private static void upsertPraktisiIhs(Connection c, String nik, String kdDokter, String ihs) {
        if (c == null || nik.isEmpty() || ihs.isEmpty()) return;
        try (PreparedStatement u = prepare(c, "UPDATE satu_sehat_praktisi SET kd_dokter=?,ihs_praktisi=? WHERE no_ktp=?")) {
            u.setString(1, kdDokter); u.setString(2, ihs); u.setString(3, nik);
            if (u.executeUpdate() > 0) return;
        } catch (SQLException ignored) { return; }
        try (PreparedStatement i = prepare(c, "INSERT INTO satu_sehat_praktisi(no_ktp,kd_dokter,ihs_praktisi) VALUES(?,?,?)")) {
            i.setString(1, nik); i.setString(2, kdDokter); i.setString(3, ihs); i.executeUpdate();
        } catch (SQLException ignored) { /* Lookup tetap boleh dipakai walau cache gagal disimpan. */ }
    }

    private void loadDraft(Connection c, Visit v) throws SQLException, IOException {
        try (PreparedStatement p = prepare(c, "SELECT no_rm,payload_xml,version,updated_by,updated_at FROM " + TABLE + " WHERE no_rawat=? AND jenis_rujukan=?")) {
            p.setString(1, v.noRawat); p.setString(2, v.draft.jenis.name());
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) return;
                if (!v.noRm.equals(r.getString("no_rm"))) throw new SQLException("Identitas draf tidak sama dengan kunjungan; draf tidak dimuat.", "45000");
                v.draft.loadXml(r.getString("payload_xml")); v.draft.version = r.getLong("version");
                if (v.draft.version < 1) throw new SQLException("Versi draf tidak valid; periksa data tersimpan.", "45000");
                v.draft.updatedBy = r.getString("updated_by"); v.draft.updatedAt = String.valueOf(r.getTimestamp("updated_at"));
            }
        }
    }
    /** Pemeriksaan versi mencegah perubahan operator lain tertimpa tanpa diketahui. */
    public SatuSehatRujukanIGDRanapDraft save(SatuSehatRujukanIGDRanapDraft input, String operator) throws Exception {
        final SatuSehatRujukanIGDRanapDraft d = input.copy(); operator = SatuSehatRujukanIGDRanapDraft.safe(operator);
        if (d.noRawat.isEmpty() || d.noRm.isEmpty() || d.noRawat.length() > 32 || d.noRm.length() > 32 || d.version < 0)
            throw new IllegalArgumentException("Identitas atau versi draf tidak valid. Muat ulang kunjungan.");
        if (operator.isEmpty() || operator.length() > 100) throw new IllegalArgumentException("Identitas operator belum tersedia atau terlalu panjang.");
        final String xml = d.toXml(); Connection c = connection();
        synchronized (c) {
            if (!c.getAutoCommit()) throw new SQLException("Koneksi sedang dalam transaksi lain. Selesaikan transaksi itu sebelum menyimpan draf.");
            try (PreparedStatement p = prepare(c, "SELECT no_rkm_medis FROM reg_periksa WHERE no_rawat=?")) {
                p.setString(1, d.noRawat);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next() || !d.noRm.equals(r.getString(1))) throw new SQLException("Identitas kunjungan berubah; muat ulang sebelum menyimpan.", "45000");
                }
            }
            Timestamp now = new Timestamp(System.currentTimeMillis());
            if (d.version == 0) {
                try (PreparedStatement p = prepare(c, "INSERT INTO " + TABLE + " (no_rawat,jenis_rujukan,no_rm,payload_xml,version,updated_by,updated_at) VALUES (?,?,?,?,1,?,?)")) {
                    p.setString(1, d.noRawat); p.setString(2, d.jenis.name()); p.setString(3, d.noRm); p.setString(4, xml);
                    p.setString(5, operator); p.setTimestamp(6, now); p.executeUpdate();
                } catch (SQLException ex) {
                    if (ex.getErrorCode() == 1062 || "23505".equals(ex.getSQLState())) throw conflict();
                    throw ex;
                }
            } else {
                try (PreparedStatement p = prepare(c, "UPDATE " + TABLE + " SET payload_xml=?,version=version+1,updated_by=?,updated_at=? "
                        + "WHERE no_rawat=? AND jenis_rujukan=? AND no_rm=? AND version=?")) {
                    p.setString(1, xml); p.setString(2, operator); p.setTimestamp(3, now); p.setString(4, d.noRawat);
                    p.setString(5, d.jenis.name()); p.setString(6, d.noRm); p.setLong(7, d.version);
                    if (p.executeUpdate() != 1) throw conflict();
                }
            }
            d.version++; d.updatedBy = operator; d.updatedAt = now.toString(); return d;
        }
    }
    private static SQLException conflict() {
        return new SQLException("Draf sudah diubah operator lain. Salin isian penting, muat ulang, lalu tinjau sebelum menyimpan kembali.", "40001");
    }
    public List<HistoryItem> history(String rawat) throws Exception {
        List<HistoryItem> list = new ArrayList<HistoryItem>(); Connection c = connection();
        synchronized (c) {
            try (PreparedStatement p = prepare(c, "SELECT no_rawat,no_rm,jenis_rujukan,version,updated_by,updated_at FROM " + TABLE + " WHERE no_rawat=? ORDER BY updated_at DESC")) {
                p.setString(1, rawat);
                try (ResultSet r = p.executeQuery()) { while (r.next()) list.add(new HistoryItem(r)); }
            }
        }
        return list;
    }
    private static boolean schemaMissing(SQLException ex) {
        return "42S02".equals(ex.getSQLState()) || "42S22".equals(ex.getSQLState()) || ex.getErrorCode() == 1146
            || ex.getErrorCode() == 1054 || ex.getErrorCode() == 42102 || ex.getErrorCode() == 42122 || ex.getErrorCode() == 42104;
    }
    private static void optionalFailure(Visit v, String field, SQLException ex) throws SQLException {
        if (!schemaMissing(ex)) throw ex;
        v.warnings.add(field + " belum dimuat: tabel/kolom perlu dicocokkan dengan database RS.");
    }
}
