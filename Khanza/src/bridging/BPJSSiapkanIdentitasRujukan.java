package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fungsi.koneksiDB;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;


final class BPJSSiapkanIdentitasRujukan {
    private static final String NIK_SYSTEM = "https://fhir.kemkes.go.id/id/nik";
    private static final String PROFILE = "https://fhir.kemkes.go.id/r4/StructureDefinition/";
    private static final String ENCOUNTER_SYSTEM = "http://sys-ids.kemkes.go.id/encounter/";
    private static final String WAKTU_FORMAT = "uuuu-MM-dd'T'HH:mm:ssxxx";
    private static final ZoneId WITA = ZoneId.of("Asia/Makassar");

    private static final String IHS_PASIEN =
            "select ihs_pasien from satu_sehat_pasien where no_ktp=?";
    private static final String IHS_DOKTER =
            "select ihs_praktisi from satu_sehat_praktisi where no_ktp=?";
    private static final String ID_ENCOUNTER =
            "select id_encounter from satu_sehat_encounter where no_rawat=?";

    private final ObjectMapper mapper = new ObjectMapper();
    private final ApiSatuSehat api = new ApiSatuSehat();

    static final class Hasil {
        String pasien = "";
        String dokter = "";
        String encounter = "";
        final List<String> catatan = new ArrayList<>();

        boolean lengkap() {
            return !pasien.isEmpty() && !dokter.isEmpty() && !encounter.isEmpty();
        }
    }

    Hasil siapkan(String noSep, String noRawat, String noRm, String kdDokter) throws SQLException {
        Hasil hasil = new Hasil();
        try (Connection db = koneksiDB.condbTransaksi()) {
            DataKunjungan data = bacaKunjungan(db, noSep, noRawat, noRm, kdDokter);
            // Satu pasien dapat memiliki dua form kunjungan yang terbuka bersamaan.
            String kunci = "rbkp-ihs-" + UUID.nameUUIDFromBytes(
                    (nikValid(data.nikPasien) ? data.nikPasien : noRm).getBytes(StandardCharsets.UTF_8));
            if (!"1".equals(nilai(db, "select get_lock(?, 8)", kunci))) {
                hasil.catatan.add("Identitas kunjungan sedang diproses di sesi lain. Coba lagi.");
                return hasil;
            }
            try {
                hasil.encounter = idLokal(nilai(db, ID_ENCOUNTER, noRawat), "Encounter");
                siapkanPasien(db, data, hasil);
                siapkanDokter(db, data, hasil);
                if (hasil.encounter.isEmpty() && !hasil.pasien.isEmpty() && !hasil.dokter.isEmpty()) {
                    siapkanEncounter(db, data, hasil);
                }
            } finally {
                nilai(db, "select release_lock(?)", kunci);
            }
        }
        return hasil;
    }

    private void siapkanPasien(Connection db, DataKunjungan data, Hasil hasil) {
        try {
            periksaNik(data.nikPasien);
            hasil.pasien = bacaCacheIhs(db, IHS_PASIEN, data.nikPasien, "Patient");
            if (!hasil.pasien.isEmpty()) return;
            String ihs = cari("Patient", NIK_SYSTEM, data.nikPasien, "");
            if (ihs.isEmpty()) {
                ihs = buat("Patient", payloadPasien(data), NIK_SYSTEM, data.nikPasien, "");
            }
            hasil.pasien = simpanCacheIhs(db, IHS_PASIEN,
                    "insert into satu_sehat_pasien (no_ktp,no_rkm_medis,ihs_pasien) values (?,?,?) "
                    + "on duplicate key update ihs_pasien=coalesce(nullif(ihs_pasien,''),values(ihs_pasien))",
                    data.nikPasien, data.noRm, ihs, "Patient");
            catatIhs(db, "PASIEN", data.noRm, data.nikPasien, hasil.pasien, "Sinkron SATUSEHAT dari rujukan");
        } catch (Exception ex) {
            String sebab = pesan(ex);
            hasil.catatan.add("IHS pasien: " + sebab);
            if (nikValid(data.nikPasien)) catatIhs(db, "PASIEN", data.noRm, data.nikPasien, "", sebab);
        }
    }

    private void siapkanDokter(Connection db, DataKunjungan data, Hasil hasil) {
        try {
            periksaNik(data.nikDokter);
            hasil.dokter = bacaCacheIhs(db, IHS_DOKTER, data.nikDokter, "Practitioner");
            if (!hasil.dokter.isEmpty()) return;
            String ihs = cari("Practitioner", NIK_SYSTEM, data.nikDokter, "");
            if (ihs.isEmpty()) {
                throw new IllegalStateException("Tidak ditemukan di Master Nakes SATUSEHAT. Periksa NIK dan SISDMK.");
            }
            hasil.dokter = simpanCacheIhs(db, IHS_DOKTER,
                    "insert into satu_sehat_praktisi (no_ktp,kd_dokter,ihs_praktisi) values (?,?,?) "
                    + "on duplicate key update ihs_praktisi=coalesce(nullif(ihs_praktisi,''),values(ihs_praktisi))",
                    data.nikDokter, data.kdDokter, ihs, "Practitioner");
            catatIhs(db, "PRAKTISI", data.kdDokter, data.nikDokter, hasil.dokter, "Sinkron SATUSEHAT dari rujukan");
        } catch (Exception ex) {
            String sebab = pesan(ex);
            hasil.catatan.add("IHS dokter: " + sebab);
            if (nikValid(data.nikDokter)) catatIhs(db, "PRAKTISI", data.kdDokter, data.nikDokter, "", sebab);
        }
    }

    private void siapkanEncounter(Connection db, DataKunjungan data, Hasil hasil) {
        try {
            String org = idLokal(api.getOrgIdPerujuk(), "Organization");
            if (org.isEmpty()) throw new IllegalStateException("Org ID SATUSEHAT belum dikonfigurasi.");
            String system = ENCOUNTER_SYSTEM + org;
            String id = cari("Encounter", system, data.noRawat, hasil.pasien);
            if (id.isEmpty()) {
                String lokal = idLokal(nilai(db, ID_ENCOUNTER, data.noRawat), "Encounter");
                id = lokal.isEmpty() ? buat("Encounter", payloadEncounter(data, hasil, org),
                        system, data.noRawat, hasil.pasien) : lokal;
            }
            simpan(db, "insert into satu_sehat_encounter (no_rawat,id_encounter) values (?,?) "
                    + "on duplicate key update id_encounter=coalesce(nullif(id_encounter,''),values(id_encounter))",
                    data.noRawat, id);
            hasil.encounter = cacheSesuai(db, ID_ENCOUNTER, data.noRawat, id, "Encounter");
        } catch (Exception ex) {
            hasil.catatan.add("Encounter: " + pesan(ex));
        }
    }

    String cariIhsPasien(String nik) throws IOException {
        periksaNik(nik);
        return cari("Patient", NIK_SYSTEM, nik, "");
    }

    String cariIhsDokter(String nik) throws IOException {
        periksaNik(nik);
        return cari("Practitioner", NIK_SYSTEM, nik, "");
    }

    /** Dipanggil setelah MPI mengonfirmasi belum ada pasien untuk NIK yang sama. */
    String daftarkanPasienRujukan(Connection db, String rawat, String rm, String nik) throws Exception {
        periksaNik(nik);
        DataKunjungan data = new DataKunjungan();
        String sql = "select p.nm_pasien,p.tmp_lahir,p.tgl_lahir,p.jk,p.alamat,p.no_tlp,"
                + "pr.nm_prop,kb.nm_kab,kc.nm_kec,kl.nm_kel from reg_periksa r "
                + "join pasien p on p.no_rkm_medis=r.no_rkm_medis "
                + "left join propinsi pr on pr.kd_prop=p.kd_prop "
                + "left join kabupaten kb on kb.kd_kab=p.kd_kab "
                + "left join kecamatan kc on kc.kd_kec=p.kd_kec "
                + "left join kelurahan kl on kl.kd_kel=p.kd_kel "
                + "where r.no_rawat=? and r.no_rkm_medis=? and trim(p.no_ktp)=?";
        synchronized (db) {
            try (PreparedStatement ps = db.prepareStatement(sql)) {
                ps.setQueryTimeout(15);
                ps.setString(1, rawat);
                ps.setString(2, rm);
                ps.setString(3, nik);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new IllegalStateException("Identitas kunjungan berubah. Muat ulang data pasien.");
                    data.nikPasien = nik;
                    data.namaPasien = bersih(rs.getString("nm_pasien"));
                    data.tempatLahir = bersih(rs.getString("tmp_lahir"));
                    data.jk = bersih(rs.getString("jk"));
                    data.alamat = bersih(rs.getString("alamat"));
                    data.telepon = bersih(rs.getString("no_tlp"));
                    data.provinsi = bersih(rs.getString("nm_prop"));
                    data.kabupaten = bersih(rs.getString("nm_kab"));
                    data.kecamatan = bersih(rs.getString("nm_kec"));
                    data.kelurahan = bersih(rs.getString("nm_kel"));
                    java.sql.Date tanggal = rs.getDate("tgl_lahir");
                    data.lahir = tanggal == null ? null : tanggal.toLocalDate();
                    if (rs.next()) throw new IllegalStateException("Master demografi pasien ganda.");
                }
            }
        }
        return buat("Patient", payloadPasien(data), NIK_SYSTEM, nik, "");
    }

    String cariEncounterKunjungan(String noRawat, String ihsPasien) throws IOException {
        String pasien = idLokal(ihsPasien, "Patient");
        if (pasien.isEmpty() || bersih(noRawat).isEmpty()) return "";
        String org = idLokal(api.getOrgIdPerujuk(), "Organization");
        if (org.isEmpty()) throw new IllegalStateException("Org ID SATUSEHAT belum dikonfigurasi.");
        return cari("Encounter", ENCOUNTER_SYSTEM + org, noRawat, pasien);
    }

    String cariConditionKunjungan(String ihsPasien, String idEncounter, String kodeIcd10) throws IOException {
        String pasien = idLokal(ihsPasien, "Patient");
        String encounter = idLokal(idEncounter, "Encounter");
        if (pasien.isEmpty() || encounter.isEmpty() || bersih(kodeIcd10).isEmpty()) return "";
        JsonNode bundle = request("GET", "Condition?subject=" + pasien + "&encounter=" + encounter, null, "");
        return idConditionSesuai(bundle, pasien, encounter, kodeIcd10);
    }

    static String idConditionSesuai(JsonNode bundle, String pasien, String encounter, String kodeIcd10) {
        if (bundle == null || !"Bundle".equals(bundle.path("resourceType").asText())
                || !"searchset".equals(bundle.path("type").asText())) {
            throw new IllegalStateException("Respons pencarian Condition SATUSEHAT tidak valid.");
        }
        JsonNode entries = bundle.path("entry");
        for (JsonNode link : bundle.path("link")) {
            if ("next".equals(link.path("relation").asText())) {
                throw new IllegalStateException("Hasil Condition SATUSEHAT belum lengkap untuk memastikan diagnosis.");
            }
        }
        int total = bundle.path("total").asInt(-1);
        if (total > entries.size() || (!entries.isArray() && total != 0)) {
            throw new IllegalStateException("Hasil Condition SATUSEHAT belum lengkap untuk memastikan diagnosis.");
        }
        String hasil = "";
        for (JsonNode entry : entries) {
            String mode = entry.path("search").path("mode").asText();
            if (!mode.isEmpty() && !"match".equals(mode)) continue;
            JsonNode condition = entry.path("resource");
            if (!"Condition".equals(condition.path("resourceType").asText())
                    || !("Patient/" + pasien).equals(condition.path("subject").path("reference").asText())
                    || !("Encounter/" + encounter).equals(condition.path("encounter").path("reference").asText())
                    || !kodeConditionAktif(condition, kodeIcd10)) continue;
            String id = idLokal(condition.path("id").asText(), "Condition");
            if (id.isEmpty()) throw new IllegalStateException("Hasil diagnosis belum memiliki ID Condition.");
            if (!hasil.isEmpty() && !hasil.equals(id)) {
                throw new IllegalStateException("Lebih dari satu Condition sesuai diagnosis. Pilih ID yang sudah diverifikasi.");
            }
            hasil = id;
        }
        return hasil;
    }

    private static boolean kodeConditionAktif(JsonNode condition, String kodeIcd10) {
        for (JsonNode verification : condition.path("verificationStatus").path("coding")) {
            String kode = verification.path("code").asText();
            if ("entered-in-error".equals(kode) || "refuted".equals(kode)) return false;
        }
        for (JsonNode coding : condition.path("code").path("coding")) {
            if ("http://hl7.org/fhir/sid/icd-10".equals(coding.path("system").asText())
                    && kodeIcd10.equalsIgnoreCase(coding.path("code").asText())) return true;
        }
        return false;
    }

    private String cari(String tipe, String system, String kode, String pasien) throws IOException {
        JsonNode bundle = request("GET", tipe + "?" + queryIdentifier(system, kode), null, "");
        return idPencarian(bundle, tipe, system, kode, pasien);
    }

    private String buat(String tipe, ObjectNode body, String system, String kode, String pasien) throws IOException {
        // MPI Patient memakai POST biasa setelah GET memastikan NIK belum ada.
        String query = "Encounter".equals(tipe) ? queryIdentifier(system, kode) : "";
        try {
            JsonNode resource = request("POST", tipe, body, query);
            if ("Patient".equals(tipe) && nikDisamarkan(resource, system, kode)) {
                String id = cari(tipe, system, kode, pasien);
                if (!id.isEmpty()) return id;
            }
            return idResource(resource, tipe, system, kode, pasien, false);
        } catch (PenolakanFhir ex) {
            if (ex.status != 409 && ex.status != 412 && !ex.duplikat) throw ex;
            String existing = cari(tipe, system, kode, pasien);
            if (existing.isEmpty()) throw ex;
            return existing;
        }
    }

    private JsonNode request(String method, String path, ObjectNode body, String ifNoneExist)
            throws IOException {
        String base = bersih(api.getBaseUrl()).replaceFirst("/+$", "");
        if (base.isEmpty()) throw new IllegalStateException("URL FHIR SATUSEHAT belum dikonfigurasi.");
        String token = bersih(api.getValidToken());
        if (token.isEmpty()) throw new IllegalStateException("Token SATUSEHAT tidak tersedia.");

        String tahap = method + " " + path.split("\\?", 2)[0];
        // Klien ini tidak mencatat URL pencarian yang memuat NIK.
        HttpURLConnection connection = (HttpURLConnection) URI.create(base + "/" + path).toURL().openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Accept", "application/fhir+json, application/json");
            if (!ifNoneExist.isEmpty()) connection.setRequestProperty("If-None-Exist", ifNoneExist);
            if (body != null) {
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setDoOutput(true);
                byte[] json = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(json.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(json);
                }
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new PenolakanFhir(tahap, status, bacaOutcome(connection.getErrorStream()));
            }
            try (InputStream response = connection.getInputStream()) {
                JsonNode result = mapper.readTree(response);
                if (result == null || result.isMissingNode() || result.isNull()) {
                    throw new IllegalStateException(tahap + " mengembalikan respons kosong.");
                }
                return result;
            }
        } finally {
            connection.disconnect();
        }
    }

    private JsonNode bacaOutcome(InputStream response) {
        if (response == null) return null;
        try (InputStream body = response) {
            return mapper.readTree(body.readNBytes(64 * 1024));
        } catch (IOException invalidBody) {
            // HTTP status dan tahap tetap tersedia jika gateway tidak mengirim FHIR.
            return null;
        }
    }

    static String idPencarian(JsonNode bundle, String tipe, String system, String kode, String pasien) {
        if (bundle == null || !"Bundle".equals(bundle.path("resourceType").asText())
                || !"searchset".equals(bundle.path("type").asText())) {
            throw new IllegalStateException("Respons pencarian SATUSEHAT tidak valid.");
        }
        JsonNode entries = bundle.path("entry");
        int total = bundle.path("total").asInt(-1);
        for (JsonNode link : bundle.path("link")) {
            if ("next".equals(link.path("relation").asText())) {
                throw new IllegalStateException("Hasil SATUSEHAT lebih dari satu. Periksa identitas.");
            }
        }
        if (total > 1 || entries.size() > 1) {
            throw new IllegalStateException("Hasil SATUSEHAT lebih dari satu. Periksa identitas.");
        }
        if (entries.isArray() && entries.size() == 1 && total != 0) {
            boolean hasilNikTunggal = total == 1 && NIK_SYSTEM.equals(system)
                    && pencarianNikSesuai(bundle, tipe, kode);
            return idResource(entries.get(0).path("resource"), tipe, system, kode, pasien, hasilNikTunggal);
        }
        if ((total == 0 && (entries.isMissingNode() || entries.isArray() && entries.size() == 0))
                || (total == -1 && entries.isArray() && entries.size() == 0)) return "";
        throw new IllegalStateException("SATUSEHAT belum mengonfirmasi hasil pencarian.");
    }

    private static boolean pencarianNikSesuai(JsonNode bundle, String tipe, String nik) {
        for (JsonNode link : bundle.path("link")) {
            String rel = link.path("relation").asText();
            if (!"self".equals(rel) && !"search".equals(rel)) continue;
            try {
                URI url = URI.create(link.path("url").asText());
                String path = url.getPath();
                String query = url.getRawQuery();
                if (path == null || query == null || !(path.endsWith("/" + tipe)
                        || path.endsWith("/" + tipe + "/") || path.equals(tipe))) continue;
                int tokenJumlah = 0;
                boolean cocok = false;
                for (String parameter : query.split("&")) {
                    String[] bagian = parameter.split("=", 2);
                    String nama = URLDecoder.decode(bagian[0], StandardCharsets.UTF_8);
                    if (!nama.equals("identifier") && !nama.startsWith("identifier:")) continue;
                    tokenJumlah++;
                    cocok = nama.equals("identifier") && bagian.length == 2
                            && (NIK_SYSTEM + "|" + nik).equals(URLDecoder.decode(bagian[1], StandardCharsets.UTF_8));
                }
                if (tokenJumlah == 1 && cocok) return true;
            } catch (IllegalArgumentException malformedLink) {
                // URL pada Bundle dipakai untuk memeriksa parameter dan tidak diakses.
            }
        }
        return false;
    }

    private static boolean nikDisamarkan(JsonNode resource, String system, String nik) {
        if (!NIK_SYSTEM.equals(system) || !nikValid(nik)) return false;
        boolean adaMasker = false;
        for (JsonNode identifier : resource.path("identifier")) {
            if (!system.equals(bersih(identifier.path("system").asText()))) continue;
            String value = bersih(identifier.path("value").asText());
            if (nik.equals(value)) continue;
            if (!value.matches("[0-9#*]{16}") || value.matches("[0-9]{16}")) return false;
            for (int i = 0; i < nik.length(); i++) {
                char karakter = value.charAt(i);
                if (karakter != '#' && karakter != '*' && karakter != nik.charAt(i)) return false;
            }
            adaMasker = true;
        }
        return adaMasker;
    }

    private static String idResource(JsonNode resource, String tipe, String system, String kode,
            String pasien, boolean hasilNikTunggal) {
        if (resource == null || !tipe.equals(resource.path("resourceType").asText())) {
            throw new IllegalStateException("Jenis data hasil SATUSEHAT tidak sesuai.");
        }
        JsonNode identifiers = resource.path("identifier");
        boolean match = false;
        boolean systemFound = false;
        for (JsonNode identifier : identifiers) {
            if (!system.equals(bersih(identifier.path("system").asText()))) continue;
            systemFound = true;
            if (kode.equals(bersih(identifier.path("value").asText()))) match = true;
        }
        if (!match && !("Patient".equals(tipe) || "Practitioner".equals(tipe))) {
            throw new IllegalStateException("Identifier Encounter tidak sesuai dengan kunjungan.");
        }
        if (!match && !(hasilNikTunggal && (!systemFound || nikDisamarkan(resource, system, kode)))) {
            throw new IllegalStateException("NIK hasil SATUSEHAT belum dapat diverifikasi. Periksa NIK pada master data.");
        }
        if (!pasien.isEmpty() && !("Patient/" + pasien).equals(resource.path("subject").path("reference").asText())) {
            throw new IllegalStateException("Encounter SATUSEHAT merujuk ke pasien lain atau pasien belum terverifikasi.");
        }
        if ("false".equals(resource.path("active").asText())) {
            throw new IllegalStateException("Identitas SATUSEHAT ditemukan dalam kondisi tidak aktif.");
        }
        String id = idLokal(resource.path("id").asText(), tipe);
        if (id.isEmpty()) throw new IllegalStateException("ID SATUSEHAT belum dikembalikan.");
        return id;
    }

    static String queryIdentifier(String system, String kode) {
        return "identifier=" + URLEncoder.encode(system + "|" + kode, StandardCharsets.UTF_8);
    }

    ObjectNode payloadPasien(DataKunjungan data) throws IOException {
        String gender = "L".equals(data.jk) ? "male" : "P".equals(data.jk) ? "female" : "";
        String telepon = data.telepon.replaceAll("[ .()\\-]", "");
        if (telepon.startsWith("0")) telepon = "+62" + telepon.substring(1);
        if (data.namaPasien.isEmpty() || data.tempatLahir.isEmpty()
                || data.lahir == null || data.lahir.isAfter(LocalDate.now(WITA))
                || gender.isEmpty() || !telepon.matches("\\+?[1-9][0-9]{7,14}")) {
            throw new IllegalStateException("Lengkapi nama, tanggal/tempat lahir, jenis kelamin dan telepon pasien.");
        }

        String prov = kodeWilayah("propinsi", data.provinsi, "", "", 2);
        String kab = kodeWilayah("kabupaten", data.kabupaten, "id_propinsi", prov, 4);
        String kec = kodeWilayah("kecamatan", data.kecamatan, "id_kabupaten", kab, 7);
        String kel = kodeWilayah("kelurahan", data.kelurahan, "id_kecamatan", kec, 10);
        ObjectNode patient = mapper.createObjectNode();
        patient.put("resourceType", "Patient");
        patient.putObject("meta").putArray("profile").add(PROFILE + "Patient");
        patient.putArray("identifier").addObject().put("use", "official")
                .put("system", NIK_SYSTEM).put("value", data.nikPasien);
        patient.put("active", true).put("gender", gender).put("birthDate", data.lahir.toString())
                .put("deceasedBoolean", false);
        patient.putArray("name").addObject().put("use", "official").put("text", data.namaPasien);
        patient.putArray("telecom").addObject().put("system", "phone").put("value", telepon);
        patient.putArray("extension").addObject()
                .put("url", PROFILE + "birthPlace")
                .putObject("valueAddress").put("city", data.tempatLahir).put("country", "ID");
        ObjectNode bahasa = patient.putArray("communication").addObject();
        bahasa.put("preferred", true);
        bahasa.putObject("language").putArray("coding").addObject()
                .put("system", "urn:ietf:bcp:47").put("code", "id-ID").put("display", "Indonesian");
        ObjectNode alamat = patient.putArray("address").addObject().put("use", "home")
                .put("city", data.kabupaten).put("country", "ID");
        if (!data.alamat.isEmpty() && !"-".equals(data.alamat)) alamat.putArray("line").add(data.alamat);
        ArrayNode kode = alamat.putArray("extension").addObject().put("url", PROFILE + "administrativeCode")
                .putArray("extension");
        kode.addObject().put("url", "province").put("valueCode", prov);
        kode.addObject().put("url", "city").put("valueCode", kab);
        kode.addObject().put("url", "district").put("valueCode", kec);
        kode.addObject().put("url", "village").put("valueCode", kel);
        return patient;
    }

    private String kodeWilayah(String tipe, String nama, String parentKey, String parent, int panjang)
            throws IOException {
        Path cache = Path.of("cache", tipe + ".iyem");
        JsonNode rows;
        try {
            rows = mapper.readTree(cache.toFile()).path(tipe);
        } catch (IOException ex) {
            throw new IllegalStateException("Referensi wilayah " + tipe + " tidak dapat dibaca.");
        }
        String expected = namaWilayah(nama, tipe);
        boolean isKabKota = "kabupaten".equals(tipe)
                && !expected.startsWith("KABUPATEN ") && !expected.startsWith("KOTA ");
        String kode = "";
        for (JsonNode row : rows) {
            String kandidat = namaWilayah(row.path("nama").asText(), tipe);
            if (isKabKota) kandidat = kandidat.replaceFirst("^(KABUPATEN|KOTA) +", "");
            if (expected.isEmpty() || !expected.equals(kandidat)
                    || (!parentKey.isEmpty() && !parent.equals(row.path(parentKey).asText()))) continue;
            String current = row.path("id").asText();
            if (!current.matches("[0-9]{" + panjang + "}") || (!kode.isEmpty() && !current.equals(kode))) {
                throw new IllegalStateException("Wilayah " + tipe + " pasien ambigu. Periksa master data.");
            }
            kode = current;
        }
        if (kode.isEmpty()) throw new IllegalStateException("Wilayah " + tipe + " sesuai KTP belum ditemukan.");
        return kode;
    }

    private static String namaWilayah(String nama, String tipe) {
        String clean = bersih(nama).toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
        if ("kabupaten".equals(tipe)) {
            // Nama tanpa prefiks tetap bisa dipakai jika hanya ada satu kecocokan dalam provinsi.
            return clean.replaceFirst("^KAB\\.? +", "KABUPATEN ");
        }
        return clean.replaceFirst("^(PROVINSI|PROPINSI|KECAMATAN|KELURAHAN|DESA) +", "");
    }

    ObjectNode payloadEncounter(DataKunjungan data, Hasil hasil, String org) {
        String lokasi = idLokal(data.lokasi, "Location");
        if (lokasi.isEmpty()) throw new IllegalStateException("Mapping Location SATUSEHAT untuk poli belum tersedia.");
        if (data.tglDaftar == null || data.jamDaftar == null) {
            throw new IllegalStateException("Tanggal atau jam registrasi belum tersedia.");
        }
        String mulai = data.tglDaftar.atTime(data.jamDaftar).atZone(WITA)
                .withZoneSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern(WAKTU_FORMAT));
        ObjectNode encounter = mapper.createObjectNode();
        encounter.put("resourceType", "Encounter").put("status", "arrived");
        encounter.putArray("identifier").addObject().put("use", "official")
                .put("system", ENCOUNTER_SYSTEM + org).put("value", data.noRawat);
        encounter.putObject("class").put("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode")
                .put("code", "AMB").put("display", "ambulatory");
        encounter.putObject("subject").put("reference", "Patient/" + hasil.pasien)
                .put("display", data.namaPasien);
        ObjectNode peserta = encounter.putArray("participant").addObject();
        peserta.putArray("type").addObject().putArray("coding").addObject()
                .put("system", "http://terminology.hl7.org/CodeSystem/v3-ParticipationType")
                .put("code", "ATND").put("display", "attender");
        peserta.putObject("individual").put("reference", "Practitioner/" + hasil.dokter)
                .put("display", data.namaDokter);
        encounter.putObject("period").put("start", mulai);
        encounter.putArray("statusHistory").addObject().put("status", "arrived")
                .putObject("period").put("start", mulai);
        encounter.putArray("location").addObject().putObject("location")
                .put("reference", "Location/" + lokasi).put("display", data.namaPoli);
        encounter.putObject("serviceProvider").put("reference", "Organization/" + org);
        return encounter;
    }

    static final class DataKunjungan {
        String noRawat, noRm, kdDokter, nikPasien, nikDokter, namaPasien, namaDokter;
        String tempatLahir, jk, alamat, telepon, provinsi, kabupaten, kecamatan, kelurahan, lokasi, namaPoli;
        LocalDate lahir, tglDaftar;
        LocalTime jamDaftar;
    }

    private static DataKunjungan bacaKunjungan(Connection db, String sep, String rawat, String rm, String dokter)
            throws SQLException {
        String sql = "select p.no_ktp as nik_pasien, p.nm_pasien, p.tmp_lahir, p.tgl_lahir, p.jk, "
                + "p.alamat, p.no_tlp, pr.nm_prop, kb.nm_kab, kc.nm_kec, kl.nm_kel, "
                + "pg.no_ktp as nik_dokter, pg.nama as nama_dokter, pol.nm_poli, m.id_lokasi_satusehat, "
                + "r.tgl_registrasi, r.jam_reg from reg_periksa r "
                + "join pasien p on p.no_rkm_medis=r.no_rkm_medis "
                + "left join pegawai pg on pg.nik=r.kd_dokter "
                + "left join poliklinik pol on pol.kd_poli=r.kd_poli "
                + "left join satu_sehat_mapping_lokasi_ralan m on m.kd_poli=r.kd_poli "
                + "left join propinsi pr on pr.kd_prop=p.kd_prop "
                + "left join kabupaten kb on kb.kd_kab=p.kd_kab "
                + "left join kecamatan kc on kc.kd_kec=p.kd_kec "
                + "left join kelurahan kl on kl.kd_kel=p.kd_kel "
                + "where r.no_rawat=? and r.no_rkm_medis=? "
                + "and r.kd_dokter=? and r.status_lanjut='Ralan' and r.stts not in ('Batal','Meninggal') "
                + "and exists (select 1 from bridging_sep s where s.no_rawat=r.no_rawat and s.no_sep=?)";
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setString(1, rawat);
            ps.setString(2, rm);
            ps.setString(3, dokter);
            ps.setString(4, sep);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalStateException("Kunjungan Rawat Jalan aktif dan SEP yang sesuai tidak ditemukan.");
                }
                DataKunjungan data = new DataKunjungan();
                data.noRawat = rawat;
                data.noRm = rm;
                data.kdDokter = dokter;
                data.nikPasien = bersih(rs.getString("nik_pasien"));
                data.nikDokter = bersih(rs.getString("nik_dokter"));
                data.namaPasien = bersih(rs.getString("nm_pasien"));
                data.namaDokter = bersih(rs.getString("nama_dokter"));
                data.tempatLahir = bersih(rs.getString("tmp_lahir"));
                data.jk = bersih(rs.getString("jk"));
                data.alamat = bersih(rs.getString("alamat"));
                data.telepon = bersih(rs.getString("no_tlp"));
                data.provinsi = bersih(rs.getString("nm_prop"));
                data.kabupaten = bersih(rs.getString("nm_kab"));
                data.kecamatan = bersih(rs.getString("nm_kec"));
                data.kelurahan = bersih(rs.getString("nm_kel"));
                data.lokasi = bersih(rs.getString("id_lokasi_satusehat"));
                data.namaPoli = bersih(rs.getString("nm_poli"));
                java.sql.Date lahir = rs.getDate("tgl_lahir");
                java.sql.Date tanggal = rs.getDate("tgl_registrasi");
                java.sql.Time jam = rs.getTime("jam_reg");
                data.lahir = lahir == null ? null : lahir.toLocalDate();
                data.tglDaftar = tanggal == null ? null : tanggal.toLocalDate();
                data.jamDaftar = jam == null ? null : jam.toLocalTime();
                if (rs.next()) throw new IllegalStateException("Mapping lokasi poli lebih dari satu.");
                return data;
            }
        }
    }

    private static void catatIhs(Connection db, String jenis, String referensi, String nik, String id, String detail) {
        try {
            if (id.isEmpty()) {
                simpan(db, "insert into satu_sehat_ihs_log (jenis,referensi,no_ktp,status_sync,keterangan) "
                        + "values (?,?,?,?,?)", jenis, referensi, nik, "GAGAL", detail);
            } else {
                simpan(db, "insert into satu_sehat_ihs_log (jenis,referensi,no_ktp,ihs_number,status_sync,keterangan) "
                        + "values (?,?,?,?,?,?)", jenis, referensi, nik, id, "SUKSES", detail);
            }
        } catch (SQLException ex) {
            if (!"42S02".equals(ex.getSQLState())) {
                System.err.println("Log sinkron IHS rujukan belum tersimpan.");
            }
        }
    }

    private static String bacaCacheIhs(Connection db, String query, String nik, String tipe) throws SQLException {
        try {
            return idLokal(nilai(db, query, nik), tipe);
        } catch (SQLException ex) {
            if (!"42S02".equals(ex.getSQLState())) throw ex;
            return "";
        }
    }

    private static String simpanCacheIhs(Connection db, String query, String insert,
            String nik, String referensi, String id, String tipe) throws SQLException {
        try {
            simpan(db, insert, nik, referensi, id);
            return cacheSesuai(db, query, nik, id, tipe);
        } catch (SQLException ex) {
            if (!"42S02".equals(ex.getSQLState())) throw ex;
            // Cache IHS is optional in older Khanza schemas.
            return id;
        }
    }

    private static String cacheSesuai(Connection db, String query, String key, String id, String tipe)
            throws SQLException {
        String cached = idLokal(nilai(db, query, key), tipe);
        if (!id.equals(cached)) throw new IllegalStateException("Data SATUSEHAT belum tersimpan sesuai cache lokal.");
        return cached;
    }

    private static String nilai(Connection db, String sql, String key) throws SQLException {
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return "";
                String value = bersih(rs.getString(1));
                while (rs.next()) {
                    if (!value.equals(bersih(rs.getString(1)))) {
                        throw new IllegalStateException("Ada lebih dari satu ID pada cache lokal. Periksa data.");
                    }
                }
                return value;
            }
        }
    }

    private static void simpan(Connection db, String sql, String... param) throws SQLException {
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            for (int i = 0; i < param.length; i++) ps.setString(i + 1, param[i]);
            ps.executeUpdate();
        }
    }

    private static boolean nikValid(String nik) {
        return nik.matches("[0-9]{16}") && !nik.matches("([0-9])\\1{15}");
    }

    private static void periksaNik(String nik) {
        if (!nikValid(nik)) throw new IllegalStateException("NIK belum valid. Periksa master data.");
    }

    private static String idLokal(String value, String tipe) {
        String id = bersih(value);
        if (id.startsWith(tipe + "/")) id = id.substring(tipe.length() + 1);
        if (!id.isEmpty() && !id.matches("[A-Za-z0-9.\\-]{1,64}")) {
            throw new IllegalStateException("Format ID SATUSEHAT tidak valid.");
        }
        return id;
    }

    private static final class PenolakanFhir extends IllegalStateException {
        final int status;
        final boolean duplikat;

        PenolakanFhir(String tahap, int status, JsonNode outcome) {
            super(tahap + " ditolak SATUSEHAT (HTTP " + status + "). " + ringkasOutcome(tahap, outcome));
            this.status = status;
            this.duplikat = status == 400 && outcome != null && "OperationOutcome".equals(outcome.path("resourceType").asText())
                    && "duplicate".equals(outcome.path("issue").path(0).path("code").asText());
        }
    }

    private static String ringkasOutcome(String tahap, JsonNode outcome) {
        if (outcome != null && "OperationOutcome".equals(outcome.path("resourceType").asText())) {
            for (JsonNode issue : outcome.path("issue")) {
                String code = issue.path("code").asText();
                String diagnostics = issue.path("diagnostics").asText() + " " + issue.path("details").path("text").asText();
                java.util.regex.Matcher rule = java.util.regex.Pattern
                        .compile("RuleNumber:\\s*([0-9]{1,5})\\b", java.util.regex.Pattern.CASE_INSENSITIVE)
                        .matcher(diagnostics);
                String nomor = rule.find() ? " Aturan FHIR " + rule.group(1) + "." : "";
                for (String lokasi : new String[]{"expression", "location"}) {
                    for (JsonNode path : issue.path(lokasi)) {
                        java.util.regex.Matcher field = java.util.regex.Pattern.compile(
                                "(?:[A-Za-z]+\\.)?(identifier|birthDate|gender|name|address|telecom|extension|"
                                + "communication|subject|participant|period|serviceProvider|location)(?:[.\\[].*)?")
                                .matcher(path.asText());
                        if (field.matches()) return "Periksa elemen " + field.group(1) + "." + nomor;
                    }
                }
                if (diagnostics.toLowerCase(Locale.ROOT).contains("dukcapil")) {
                    return "Periksa kesesuaian data pasien dengan Dukcapil." + nomor;
                }
                if (code.matches("invalid|required|value|structure|not-found|duplicate|conflict|forbidden|login|processing|business-rule|exception")) {
                    return "Kode FHIR " + code + "." + nomor + " " + petunjukTahap(tahap);
                }
                if (!nomor.isEmpty()) return nomor.trim() + " " + petunjukTahap(tahap);
            }
        }
        return petunjukTahap(tahap);
    }

    private static String petunjukTahap(String tahap) {
        if ("POST Patient".equals(tahap)) return "Periksa data KTP dan kelengkapan biodata pasien.";
        if ("GET Patient".equals(tahap) || "GET Practitioner".equals(tahap)) {
            return "Periksa NIK, URL FHIR, dan akses API SATUSEHAT.";
        }
        return "Periksa konfigurasi SATUSEHAT dan mapping lokasi poli.";
    }

    static String pesan(Throwable ex) {
        if (ex instanceof SQLException) return "Database SIMRS belum dapat membaca atau menyimpan identitas.";
        if (ex instanceof IllegalStateException) return ex.getMessage();
        return "Komunikasi dengan SATUSEHAT belum berhasil. Coba lagi.";
    }

    private static String bersih(String value) {
        return value == null ? "" : value.trim();
    }
}
