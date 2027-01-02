/*
 * SisruteService.java
 *
 * Helper service untuk endpoint Sisrute (Rujukan SATUSEHAT) BPJS Kesehatan.
 * Mengikuti pattern ApiBPJS / ApiSatuSehat existing di SIMRS Khanza.
 *
 * Endpoint yang di-handle:
 *   1. POST /Rujukan/GetKriteriaRujukan
 *   2. POST /Rujukan/GetFaskesRujukan
 *   3. POST /Rujukan/Insert        (Insert Rujukan)
 *   4. DELETE /Rujukan/Delete
 *
 * Header autentikasi (sama dengan VClaim):
 *   X-Cons-ID, X-Timestamp, X-Signature, user_key
 *
 * Catatan konfigurasi:
 *   - Cons-ID, Secret Key, dan user_key memakai konfigurasi BPJS/VClaim yang
 *     sudah tersedia di Khanza.
 *   - Base URL Sisrute diturunkan dari URLAPIBPJS dengan versi FKRTL /api/v1.0.
 *   - Organization ID memakai IDSATUSEHAT yang sudah tersedia.
 *   - Endpoint FKRTL/RS memakai /Rujukan/GetKriteriaRujukan, /Rujukan/GetFaskesRujukan,
 *     /Rujukan/Insert, dan /Rujukan/Delete.
 *
 * @author dibuat untuk SIMRS Khanza - Bridging Sisrute SATUSEHAT
 */

package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fungsi.koneksiDB;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import org.apache.http.client.methods.HttpEntityEnclosingRequestBase;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.conn.scheme.Scheme;
import org.apache.http.conn.ssl.SSLSocketFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

public class SisruteService {

    private static final String PATH_SISRUTE_FKRTL = "/vclaim-sisrute-rest";
    private static final String VERSI_SISRUTE_DEFAULT = "/api/v1.0";
    private static final Pattern PATH_LAYANAN_BPJS = Pattern.compile(
            "(/(?:vclaim-sisrute-rest|pcare-sisrute-rest|sisrute-rest|vclaim-rest|vclaim))"
            + "(/api/v[0-9]+(?:[.][0-9]+)?)?$");

    // ==== Konfigurasi (dari koneksiDB) ====
    private String baseUrl;
    private String userKey;       // reuse user_key BPJS/VClaim
    private String consId;        // reuse cons id BPJS/VClaim
    private String secretKey;     // reuse secret key BPJS/VClaim
    private String idSatuSehatOrg;

    // ==== Helper (reuse signature dari ApiBPJS) ====
    private final ApiBPJS api = new ApiBPJS();
    private final ObjectMapper mapper = new ObjectMapper();
    private final java.util.function.Consumer<ObjectNode> riwayatHttp;

    // ==== Workspace request ====
    private String utc;

    public SisruteService() {
        this(null);
    }

    SisruteService(java.util.function.Consumer<ObjectNode> riwayatHttp) {
        this.riwayatHttp = riwayatHttp;
        try {
            // Tidak memerlukan key khusus BPJS SISRUTE di setting/database.xml.
            // Gunakan konfigurasi BPJS/VClaim dan IDSATUSEHAT yang sudah ada.
            userKey = koneksiDB.USERKEYAPIBPJS();
            consId = koneksiDB.CONSIDAPIBPJS();
            secretKey = koneksiDB.SECRETKEYAPIBPJS();
            idSatuSehatOrg = koneksiDB.IDSATUSEHAT();
            baseUrl = deriveSisruteUrlFromBpjsUrl(koneksiDB.URLAPIBPJS());

            System.out.println("[SisruteService] Base URL  : " + baseUrl);
        } catch (Exception ex) {
            System.out.println("SisruteService init error : " + ex);
        }
    }

    /** Mengubah URL VClaim menjadi URL FKRTL sesuai base pada katalog BPJS. */
    static String deriveSisruteUrlFromBpjsUrl(String urlBpjs) {
        if (urlBpjs == null || urlBpjs.trim().isEmpty()) {
            return "https://apijkn.bpjs-kesehatan.go.id" + PATH_SISRUTE_FKRTL + VERSI_SISRUTE_DEFAULT;
        }

        URI url = URI.create(urlBpjs.trim());
        if (url.getHost() == null || url.getRawUserInfo() != null || url.getRawQuery() != null
                || url.getRawFragment() != null || !("https".equalsIgnoreCase(url.getScheme())
                || "http".equalsIgnoreCase(url.getScheme()))) {
            throw new IllegalArgumentException("Format URL VClaim tidak valid.");
        }

        String path = url.getRawPath().replaceFirst("/+$", "");
        String prefix = "";
        String versi = VERSI_SISRUTE_DEFAULT;
        Matcher layanan = PATH_LAYANAN_BPJS.matcher(path);
        if (layanan.find()) {
            prefix = path.substring(0, layanan.start());
            if (PATH_SISRUTE_FKRTL.equals(layanan.group(1)) && layanan.group(2) != null) {
                versi = layanan.group(2);
            }
        }
        return url.getScheme() + "://" + url.getRawAuthority() + prefix + PATH_SISRUTE_FKRTL + versi;
    }

    // =================================================================
    //  HEADER & HTTP CLIENT
    // =================================================================

    /** Bangun header standar Sisrute: Cons-ID, Timestamp, Signature, user_key. */
    private HttpHeaders buildHeaders() {
        utc = String.valueOf(api.GetUTCdatetimeAsString());
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.add("X-Cons-ID", consId);
        h.add("X-Timestamp", utc);
        h.add("X-Signature", getHmacSisrute(utc));
        h.add("user_key", userKey);
        return h;
    }

    /** Membuat signature BPJS memakai consId & secretKey BPJS/VClaim existing. */
    private String getHmacSisrute(String timestamp) {
        try {
            String data = consId + "&" + timestamp;
            Mac sha256_HMAC = Mac.getInstance("HmacSHA256");
            SecretKeySpec secret_key = new SecretKeySpec(secretKey.getBytes("UTF-8"), "HmacSHA256");
            sha256_HMAC.init(secret_key);
            return Base64.getEncoder().encodeToString(sha256_HMAC.doFinal(data.getBytes("UTF-8")));
        } catch (Exception e) {
            System.out.println("[SisruteService] Gagal membuat signature: " + e);
            return "";
        }
    }

    /**
     * RestTemplate yang support DELETE dengan body
     * (DELETE standar Spring tidak boleh punya body, padahal Sisrute butuh).
     */
    private RestTemplate getRestWithDeleteBody() throws Exception {
        SSLContext sslContext = SSLContext.getInstance("SSL");
        TrustManager[] trustManagers = {
            new X509TrustManager() {
                @Override public X509Certificate[] getAcceptedIssuers() { return null; }
                @Override public void checkServerTrusted(X509Certificate[] a, String b) throws CertificateException {}
                @Override public void checkClientTrusted(X509Certificate[] a, String b) throws CertificateException {}
            }
        };
        sslContext.init(null, trustManagers, new SecureRandom());
        SSLSocketFactory sslFactory = new SSLSocketFactory(sslContext, SSLSocketFactory.ALLOW_ALL_HOSTNAME_VERIFIER);
        Scheme scheme = new Scheme("https", 443, sslFactory);

        HttpComponentsClientHttpRequestFactory factory = new HttpComponentsClientHttpRequestFactory() {
            @Override
            protected HttpUriRequest createHttpUriRequest(HttpMethod httpMethod, URI uri) {
                if (HttpMethod.DELETE == httpMethod) {
                    return new HttpEntityEnclosingDeleteRequest(uri);
                }
                return super.createHttpUriRequest(httpMethod, uri);
            }
        };
        factory.getHttpClient().getConnectionManager().getSchemeRegistry().register(scheme);
        RestTemplate rt = new RestTemplate();
        rt.setRequestFactory(factory);
        return rt;
    }

    /** Custom request class untuk DELETE-with-body. */
    public static class HttpEntityEnclosingDeleteRequest extends HttpEntityEnclosingRequestBase {
        public HttpEntityEnclosingDeleteRequest(final URI uri) {
            super();
            setURI(uri);
        }
        @Override
        public String getMethod() {
            return "DELETE";
        }
    }

    JsonNode getDaftarStrata() throws Exception {
        return getReferensi("/Referensi/strata");
    }

    JsonNode getDaftarKelompokLayanan() throws Exception {
        return getReferensi("/Referensi/kelompoklayanan");
    }

    JsonNode getProsedurKelompokLayanan(int idKelompok) throws Exception {
        return getReferensi("/Referensi/prosedur/kelompoklayanan/" + idKelompok);
    }

    JsonNode getKelompokLayanan(String diagnosis) throws Exception {
        return getReferensi("/Referensi/kelompoklayanan/diagnosa/" + segmenReferensi(diagnosis));
    }

    JsonNode getStrataLayanan(String diagnosis, String prosedur, int idKelompok) throws Exception {
        String dasar = prosedur.isEmpty() ? "diagnosa/" + segmenReferensi(diagnosis)
                : "prosedur/" + segmenReferensi(prosedur);
        return getReferensi("/Referensi/strata/" + dasar + "/kelompoklayanan/" + idKelompok);
    }

    JsonNode getSpesialisTujuanRalan() throws Exception {
        return getReferensi("/Rujukan/GetSpesialistik");
    }

    JsonNode getSpesialisKompetensi(int idKelompok, String strata) throws Exception {
        return getReferensi("/Referensi/spesialis/kelompoklayanan/" + idKelompok
                + "/strata/" + segmenReferensi(strata));
    }

    JsonNode getSubspesialisKompetensi(int idKelompok, String strata, String spesialis) throws Exception {
        return getReferensi("/Referensi/subspesialis/kelompoklayanan/" + idKelompok
                + "/strata/" + segmenReferensi(strata) + "/spesialis/" + segmenReferensi(spesialis));
    }

    private String segmenReferensi(String nilai) {
        if (!nilai.matches("[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*")) {
            throw new IllegalArgumentException("Format kode referensi BPJS tidak valid.");
        }
        return nilai;
    }

    private void tambahAuthorization(HttpHeaders requestHeaders) {
        // AUTH pada koleksi FKRTL terpisah dari user_key VClaim.
        String authorization = System.getenv("BPJS_SISRUTE_X_AUTHORIZATION");
        if (!isBlank(authorization)) requestHeaders.set("X-Authorization", authorization.trim());
    }

    private JsonNode getReferensi(String path) throws Exception {
        HttpHeaders requestHeaders = buildHeaders();
        tambahAuthorization(requestHeaders);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String httpMethod)
                    throws IOException {
                super.prepareConnection(connection, httpMethod);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(15000);
            }
        };
        String url = baseUrl + path;
        return BPJSRujukanAudit.kirim(HttpMethod.GET, url, null, requestHeaders,
                () -> responsHttpLengkap(new RestTemplate(factory)).exchange(url, HttpMethod.GET,
                        new HttpEntity<String>(requestHeaders), String.class),
                this::bacaRespons, riwayatHttp);
    }

    // =================================================================
    //  ENDPOINT 1 : GET KRITERIA RUJUKAN
    //  POST /Rujukan/GetKriteriaRujukan
    // =================================================================

    /**
     * Ambil daftar kriteria rujukan yang harus dijawab user.
     *
     * @param kodeFaskesSatuSehat kode faskes asal (Satu Sehat)
     * @param kodeDiagnosa        ICD-10 (contoh: "I10")
     * @param encounterReference  reference encounter aktif, contoh: "Encounter/9f476605-..."
     *                            Boleh kirim UUID saja, akan auto-prefix.
     * @return JsonNode response body. Cek metaData.code == 200 untuk sukses.
     *         Field response.kriteriaRujukan[] berisi pertanyaan untuk dialog.
     *         Field response.jejaringWilayahRujukan[] berisi daftar provinsi.
     * @throws Exception kalau gagal koneksi / parsing
     */
    public JsonNode getKriteriaRujukan(String kodeFaskesSatuSehat,
                                       String kodeDiagnosa,
                                       String encounterReference) throws Exception {
        String url = baseUrl + "/Rujukan/GetKriteriaRujukan";
        String encounterRef = normalizeEncounterRef(encounterReference);
        String kodeFaskes = pilihKodeFaskes(kodeFaskesSatuSehat);

        String body = "{"
                + "\"kodeFaskesSatuSehat\":\"" + kodeFaskes + "\","
                + "\"kodeDiagnosa\":\"" + safe(kodeDiagnosa) + "\","
                + "\"encounter\":{"
                +   "\"reference\":\"" + encounterRef + "\""
                + "}"
                + "}";

        return doPost(url, body);
    }

    // =================================================================
    //  ENDPOINT 2 : GET FASKES RUJUKAN
    //  POST /Rujukan/GetFaskesRujukan
    // =================================================================

    /**
     * Cari daftar faskes tujuan rujukan.
     *
     * @param kodeFaskesSatuSehat   kode faskes asal Satu Sehat
     * @param kodeDiagnosa          ICD-10
     * @param idKelompokLayanan     ID dari referensi FKRTL BPJS
     * @param kodePoliRujuk         kode poli tujuan VClaim (misalnya "INT"), dikirim sebagai kodeSpesialis
     * @param tglRencanaKunjungan   format: "yyyy-MM-dd" (atau "dd-MM-yyyy" sesuai docs)
     * @param kriteriaJsonItem      JSON string PERSIS sesuai format docs untuk
     *                              field "kriteriaRujukan.item"
     *                              Contoh:
     *                              [{"linkId":"3216","text":"Terapi/Pengobatan",
     *                                "answer":[{"valueBoolean":false}]}, ...]
     * @param kodePropinsi          kode provinsi jejaring tujuan (contoh: "31")
     * @param namaPropinsi          nama provinsi (contoh: "DKI Jakarta")
     * @param kodeKabupaten         kode kabupaten (boleh "")
     * @param namaKabupaten         nama kabupaten (boleh "")
     * @param encounterReference    reference encounter aktif
     */
    public JsonNode getFaskesRujukan(String kodeFaskesSatuSehat,
                                     String kodeDiagnosa,
                                     int idKelompokLayanan,
                                     String kodePoliRujuk,
                                     String tglRencanaKunjungan,
                                     String kriteriaJsonItem,
                                     String kodePropinsi,
                                     String namaPropinsi,
                                     String kodeKabupaten,
                                     String namaKabupaten,
                                     String encounterReference) throws Exception {
        String url = baseUrl + "/Rujukan/GetFaskesRujukan";
        if (idKelompokLayanan <= 0) throw new IllegalArgumentException("ID Kelompok Layanan BPJS wajib diisi.");
        String encounterRef = normalizeEncounterRef(encounterReference);
        String kodeFaskes = pilihKodeFaskes(kodeFaskesSatuSehat);

        String body = "{"
                + "\"kodeFaskesSatuSehat\":\"" + kodeFaskes + "\","
                + "\"kodeDiagnosa\":\"" + safe(kodeDiagnosa) + "\","
                + "\"IdKelompokLayanan\":" + idKelompokLayanan + ","
                + "\"kodeSpesialis\":\"" + escape(safe(kodePoliRujuk)) + "\","
                + "\"tglRencanaKunjungan\":\"" + safe(tglRencanaKunjungan) + "\","
                + "\"kriteriaRujukan\":{"
                +   "\"item\":" + (kriteriaJsonItem == null || kriteriaJsonItem.trim().isEmpty()
                                    ? "[]" : kriteriaJsonItem)
                + "},"
                + "\"codeJejaringWilayah\":{"
                +   "\"kodePropinsi\":\""  + safe(kodePropinsi)  + "\","
                +   "\"namaPropinsi\":\""  + safe(namaPropinsi)  + "\","
                +   "\"kodeKabupaten\":\"" + safe(kodeKabupaten) + "\","
                +   "\"namaKabupaten\":\"" + safe(namaKabupaten) + "\""
                + "},"
                + "\"encounter\":{"
                +   "\"reference\":\"" + encounterRef + "\""
                + "}"
                + "}";

        return doPost(url, body);
    }

    // =================================================================
    //  ENDPOINT 3 : INSERT RUJUKAN (POST KUNJUNGAN)
    //  POST /Rujukan/Insert
    // =================================================================

    /**
     * Kirim data rujukan lengkap ke Sisrute.
     * Payload penerbitan dan perubahan memakai struktur VClaim FKRTL.
     */
    public JsonNode insertRujukan(InsertRujukanRequest request) throws Exception {
        return doPost(baseUrl + "/Rujukan/Insert", payloadSimpan("", request));
    }

    public JsonNode updateRujukan(String noRujukan, InsertRujukanRequest request) throws Exception {
        if (isBlank(noRujukan) || isBlank(request.kodeFaskesPerujukBPJS) || isBlank(request.ppkDirujuk)) {
            throw new IllegalArgumentException("Nomor rujukan serta kode BPJS faskes asal dan tujuan wajib diisi.");
        }
        String url = baseUrl + "/Rujukan/Update";
        String body = payloadSimpan(noRujukan, request);
        HttpHeaders headers = buildHeaders();
        tambahAuthorization(headers);
        HttpEntity<String> entity = new HttpEntity<>(body, headers);
        return BPJSRujukanAudit.kirim(HttpMethod.PUT, url, body, headers,
                () -> responsHttpLengkap(api.getRest()).exchange(url, HttpMethod.PUT, entity, String.class),
                this::bacaRespons, riwayatHttp);
    }

    String payloadSimpan(String nomorUbah, InsertRujukanRequest r) throws Exception {
        if (isBlank(r.idKriteriaRujukan) || isBlank(r.idFaskesRujukan)) {
            throw new IllegalArgumentException("ID kriteria dan ID faskes dari BPJS wajib diisi sebelum simpan rujukan.");
        }
        ObjectNode root = mapper.createObjectNode();
        ObjectNode data = root.putObject("request").putObject("t_rujukan");
        if (!isBlank(nomorUbah)) data.put("noRujukan", safe(nomorUbah));
        data.put("noSep", safe(r.noSep));
        data.put("tglRujukan", safe(r.tglRujukan));
        data.put("tglRencanaKunjungan", safe(r.tglRencanaKunjungan));
        data.put("ppkDirujuk", safe(r.ppkDirujuk));
        data.put("jnsPelayanan", safe(r.jnsPelayanan));
        data.put("catatan", r.catatan == null ? "" : r.catatan);
        data.put("diagRujukan", safe(r.diagRujukan));
        data.put("tipeRujukan", safe(r.tipeRujukan));
        data.put("poliRujukan", safe(r.poliRujukan));
        data.put("user", safe(r.user));
        ObjectNode satuSehat = isiSatuSehat(data, r, idEncounterTanpaPrefix(r.encounterReference));
        if (!isBlank(nomorUbah)) {
            satuSehat.put("kodeFaskesPerujukBPJS", safe(r.kodeFaskesPerujukBPJS));
            satuSehat.put("kodeFaskesRujukanBPJS", safe(r.ppkDirujuk));
        } else if (r.idKelompokLayanan > 0 && "2".equals(r.jnsPelayanan)) {
            satuSehat.put("IdKelompokLayanan", r.idKelompokLayanan);
        }
        satuSehat.put("idKriteriaRujukan", safe(r.idKriteriaRujukan));
        satuSehat.put("idFaskesRujukan", safe(r.idFaskesRujukan));
        return mapper.writeValueAsString(root);
    }

    private ObjectNode isiSatuSehat(ObjectNode data, InsertRujukanRequest r,
            String encounterReference) throws Exception {
        ObjectNode satuSehat = data.putObject("satuSehatRujukan");
        satuSehat.put("kodeFaskesSatuSehat", pilihKodeFaskes(r.kodeFaskesSatuSehat));
        satuSehat.put("idPasienSatuSehat", safe(r.idPasienSatuSehat));
        satuSehat.put("kdppkSatuSehatTujuanRujukan", safe(r.kdppkSatuSehatTujuanRujukan));
        satuSehat.put("kdDokterSatuSehat", safe(r.kdDokterSatuSehat));
        satuSehat.putObject("encounter").put("reference", encounterReference);
        satuSehat.put("patientInstruction", r.patientInstruction == null ? "" : r.patientInstruction);
        satuSehat.put("keteranganRujukan", r.keteranganRujukan == null ? "" : r.keteranganRujukan);
        JsonNode item = isBlank(r.kriteriaJsonItem) ? mapper.createArrayNode() : mapper.readTree(r.kriteriaJsonItem);
        if (item == null || !item.isArray()) throw new IllegalArgumentException("Daftar kriteria rujukan harus berupa array.");
        satuSehat.putObject("kriteriaRujukan").set("item", item);
        ObjectNode wilayah = satuSehat.putObject("codeJejaringWilayah");
        wilayah.put("kodePropinsi", safe(r.kodePropinsi));
        wilayah.put("namaPropinsi", safe(r.namaPropinsi));
        wilayah.put("kodeKabupaten", safe(r.kodeKabupaten));
        wilayah.put("namaKabupaten", safe(r.namaKabupaten));
        return satuSehat;
    }

    /** Data untuk penerbitan rujukan FKRTL. */
    public static class InsertRujukanRequest {
        // Data rujukan utama (sudah ada di Khanza)
        public String noSep;
        public String tglRujukan;            // yyyy-MM-dd
        public String tglRencanaKunjungan;   // yyyy-MM-dd
        public String ppkDirujuk;            // kode faskes BPJS
        public String jnsPelayanan;          // 1=Ranap, 2=Ralan
        public String catatan;
        public String diagRujukan;           // ICD-10
        public String tipeRujukan;           // 0=Penuh, 1=Partial, 2=Rujuk Balik
        public String poliRujukan;           // kode poli BPJS
        public String user;

        // Data Satu Sehat
        public String kodeFaskesSatuSehat;
        public String kodeFaskesPerujukBPJS;
        public String idPasienSatuSehat;
        public String kdppkSatuSehatTujuanRujukan;
        public String kdDokterSatuSehat;
        public String encounterReference;
        public String patientInstruction;
        public int idKelompokLayanan;
        public String idKriteriaRujukan;
        public String idFaskesRujukan;
        public String kriteriaJsonItem;      // JSON array string
        public String keteranganRujukan;

        // Wilayah jejaring
        public String kodePropinsi;
        public String namaPropinsi;
        public String kodeKabupaten;
        public String namaKabupaten;
    }

    // =================================================================
    //  ENDPOINT 4 : DELETE RUJUKAN
    //  DELETE /Rujukan/Delete
    // =================================================================

    /**
     * Hapus rujukan yang sudah dikirim ke Sisrute.
     */
    public JsonNode deleteRujukan(String noRujukan,
                                  String user,
                                  String kodeFaskesSatuSehat,
                                  String idPasienSatuSehat,
                                  String kdppkSatuSehatTujuanRujukan,
                                  String kdDokterSatuSehat,
                                  String encounterReference,
                                  String patientInstruction,
                                  String keteranganRujukan) throws Exception {
        InsertRujukanRequest data = new InsertRujukanRequest();
        data.user = user;
        data.kodeFaskesSatuSehat = kodeFaskesSatuSehat;
        data.idPasienSatuSehat = idPasienSatuSehat;
        data.kdppkSatuSehatTujuanRujukan = kdppkSatuSehatTujuanRujukan;
        data.kdDokterSatuSehat = kdDokterSatuSehat;
        data.encounterReference = encounterReference;
        data.patientInstruction = patientInstruction;
        data.keteranganRujukan = keteranganRujukan;
        return deleteRujukan(noRujukan, data);
    }

    public JsonNode deleteRujukan(String noRujukan, InsertRujukanRequest r) throws Exception {
        return doDelete(baseUrl + "/Rujukan/Delete", payloadHapus(noRujukan, r));
    }

    String payloadHapus(String noRujukan, InsertRujukanRequest r) throws Exception {
        if (isBlank(noRujukan)) throw new IllegalArgumentException("Nomor rujukan wajib diisi.");
        ObjectNode root = mapper.createObjectNode();
        ObjectNode data = root.putObject("request").putObject("t_rujukan");
        data.put("noRujukan", safe(noRujukan));
        data.put("user", safe(r.user));
        isiSatuSehat(data, r, idEncounterTanpaPrefix(r.encounterReference));
        return mapper.writeValueAsString(root);
    }

    // =================================================================
    //  HTTP CALLERS
    // =================================================================

    private JsonNode doPost(String url, String body) throws Exception {
        HttpHeaders requestHeaders = buildHeaders();
        boolean penerbitan = url.endsWith("/Rujukan/Insert");
        if (penerbitan) tambahAuthorization(requestHeaders);
        HttpEntity<String> request = new HttpEntity<>(body, requestHeaders);
        return BPJSRujukanAudit.kirim(HttpMethod.POST, url, body, requestHeaders,
                () -> responsHttpLengkap(api.getRest()).exchange(url, HttpMethod.POST, request, String.class),
                raw -> {
                    JsonNode hasil = bacaRespons(raw);
                    if (penerbitan && isOk(hasil)
                            && isBlank(hasil.path("response").path("rujukan").path("noRujukan").asText())) {
                        throw new IllegalStateException("BPJS merespons sukses tanpa nomor rujukan. "
                                + "Periksa riwayat BPJS sebelum mengirim ulang.");
                    }
                    return hasil;
                }, riwayatHttp);
    }

    private JsonNode doDelete(String url, String body) throws Exception {
        HttpEntity<String> request = new HttpEntity<>(body, buildHeaders());
        return BPJSRujukanAudit.kirim(HttpMethod.DELETE, url, body, request.getHeaders(),
                () -> responsHttpLengkap(getRestWithDeleteBody()).exchange(url, HttpMethod.DELETE, request, String.class),
                this::bacaRespons, riwayatHttp);
    }

    private RestTemplate responsHttpLengkap(RestTemplate client) {
        // Simpan header dari ResponseEntity sebelum BPJSRujukanAudit meneruskan kegagalan HTTP.
        client.setErrorHandler(new org.springframework.web.client.DefaultResponseErrorHandler() {
            @Override public boolean hasError(org.springframework.http.client.ClientHttpResponse response) {
                return false;
            }
        });
        return client;
    }

    private JsonNode bacaRespons(String raw) throws Exception {
        if (isBlank(raw)) throw new IllegalStateException("Respons BPJS kosong.");
        return processBpjsResponse(normalizeResponseBody(raw));
    }

    // =================================================================
    //  RESPONSE NORMALIZER + DECRYPT BPJS
    // =================================================================

    /**
     * Beberapa response BPJS-Sisrute DEV kadang terbaca sebagai UTF-16 endian terbalik,
     * sehingga JSON muncul seperti: 笀∀洀攀琀愀䐀愀琀愀...
     * Method ini mengembalikan string JSON normal sebelum diparse Jackson.
     */
    private String normalizeResponseBody(String body) {
        if (body == null || body.length() == 0) {
            return body;
        }

        char first = body.charAt(0);
        if (first == 0x7B00 || first == 0x5B00 || body.startsWith("笀")) {
            try {
                byte[] raw = new byte[body.length() * 2];
                for (int i = 0; i < body.length(); i++) {
                    char c = body.charAt(i);
                    raw[i * 2] = (byte) ((c >> 8) & 0xFF);
                    raw[(i * 2) + 1] = (byte) (c & 0xFF);
                }
                return new String(raw, "UTF-16LE").trim();
            } catch (Exception e) {
                System.out.println("[SisruteService] Gagal normalisasi response UTF-16LE: " + e);
                return body;
            }
        }
        return body.trim();
    }

    /**
     * Parse response BPJS-Sisrute. Bila field response masih terenkripsi seperti VClaim,
     * otomatis decrypt + decompress, lalu mengganti field response menjadi JSON asli.
     */
    private JsonNode processBpjsResponse(String body) throws Exception {
        JsonNode parsed = mapper.readTree(body);

        if (parsed.has("response") && parsed.path("response").isTextual()) {
            String encrypted = parsed.path("response").asText();
            if (!isBlank(encrypted) && looksEncrypted(encrypted)) {
                try {
                    String decrypted = decryptBpjsResponse(encrypted);
                    if (!isBlank(decrypted)) {
                        if (!looksJsonText(decrypted)) {
                            throw new IllegalStateException("Response BPJS berhasil di-decrypt, tetapi hasil decompress belum berbentuk JSON. Prefix: " + shortLog(decrypted));
                        }
                        JsonNode decryptedNode = mapper.readTree(decrypted);
                        ObjectNode obj = (ObjectNode) parsed.deepCopy();
                        obj.set("response", decryptedNode);
                        return obj;
                    }
                } catch (Exception e) {
                    System.out.println("[SisruteService] Gagal decrypt response BPJS-Sisrute: " + e);
                    throw e;
                }
            }
        }

        return parsed;
    }

    private boolean looksEncrypted(String s) {
        if (s == null) return false;
        String v = s.trim();
        // Response terenkripsi BPJS biasanya base64 panjang dan bukan JSON langsung.
        return v.length() > 40 && !v.startsWith("{") && !v.startsWith("[");
    }

    private String shortLog(String s) {
        if (s == null) return "";
        String v = s.replace('\r', ' ').replace('\n', ' ').trim();
        return v.length() > 1200 ? v.substring(0, 1200) + " ...[dipotong]" : v;
    }

    /** Decrypt response BPJS VClaim/Sisrute: AES-CBC + LZString.
     *
     * Patch v9:
     * - Tidak lagi mengandalkan LZString lokal dulu.
     * - Memakai ApiBPJSEnc + ApiBPJSLZString bawaan Khanza yang sudah terbukti
     *   dipakai ApiBPJS.Decrypt() untuk response VClaim.
     * - Tetap memakai key SISRUTE: consId + secretKey + timestamp.
     */
    private String decryptBpjsResponse(String encryptedResponse) throws Exception {
        String key = safe(consId) + safe(secretKey) + safe(utc);

        // AES decrypt memakai helper bawaan Khanza agar sama persis dengan ApiBPJS.Decrypt().
        ApiBPJSAesKeySpec aesKey = ApiBPJSEnc.generateKey(key);
        String compressed = ApiBPJSEnc.decrypt(encryptedResponse, aesKey.getKey(), aesKey.getIv());
        if (compressed == null) {
            return "";
        }
        compressed = compressed.trim();

        // Mayoritas response BPJS memakai LZString.decompressFromEncodedURIComponent().
        String decompressed = tryDecompressKhanza(compressed);
        if (looksJsonText(decompressed)) {
            return decompressed.trim();
        }

        // Fallback: beberapa gateway kadang mengembalikan bentuk base64-compressed.
        String decompressedBase64 = tryDecompressKhanzaBase64(compressed);
        if (looksJsonText(decompressedBase64)) {
            return decompressedBase64.trim();
        }

        // Fallback terakhir ke LZString lokal dari patch sebelumnya.
        String decompressedLocal = null;
        try {
            decompressedLocal = LZString.decompressFromEncodedURIComponent(compressed);
        } catch (Exception e) {
            System.out.println("[SisruteService] LZString lokal gagal: " + e);
        }
        if (looksJsonText(decompressedLocal)) {
            return decompressedLocal.trim();
        }

        // Kembalikan compressed agar caller bisa menampilkan prefix error yang jelas.
        return compressed;
    }

    private String tryDecompressKhanza(String compressed) {
        try {
            String out = ApiBPJSLZString.decompressFromEncodedURIComponent(compressed);
            return out == null ? "" : out;
        } catch (Exception e) {
            System.out.println("[SisruteService] ApiBPJSLZString URI gagal: " + e);
            return "";
        }
    }

    private String tryDecompressKhanzaBase64(String compressed) {
        try {
            String out = ApiBPJSLZString.decompressFromBase64(compressed);
            return out == null ? "" : out;
        } catch (Exception e) {
            System.out.println("[SisruteService] ApiBPJSLZString Base64 gagal: " + e);
            return "";
        }
    }

    private boolean looksJsonText(String s) {
        if (s == null) return false;
        String v = s.trim();
        return v.startsWith("{") || v.startsWith("[");
    }

    /** Minimal LZ-String decompressFromEncodedURIComponent, dibuat lokal agar tidak tergantung library tambahan. */
    private static class LZString {
        private static final String KEY_STR_URI_SAFE = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+-$";
        private static final Map<Character, Integer> BASE_REVERSE_DIC = new HashMap<Character, Integer>();

        static {
            for (int i = 0; i < KEY_STR_URI_SAFE.length(); i++) {
                BASE_REVERSE_DIC.put(KEY_STR_URI_SAFE.charAt(i), i);
            }
        }

        private interface GetNextValue {
            int get(int index);
        }

        private static class Data {
            int val;
            int position;
            int index;
        }

        public static String decompressFromEncodedURIComponent(String input) {
            if (input == null) return null;
            if (input.length() == 0) return "";
            final String data = input.replace(' ', '+');
            return decompress(data.length(), 32, new GetNextValue() {
                @Override
                public int get(int index) {
                    Character c = data.charAt(index);
                    Integer val = BASE_REVERSE_DIC.get(c);
                    return val == null ? 0 : val;
                }
            });
        }

        private static String decompress(int length, int resetValue, GetNextValue getNextValue) {
            List<String> dictionary = new ArrayList<String>();
            int next;
            int enlargeIn = 4;
            int dictSize = 4;
            int numBits = 3;
            String entry;
            StringBuilder result = new StringBuilder();
            int i;
            String w;
            int bits, resb, maxpower, power;
            String c;
            Data data = new Data();
            data.val = getNextValue.get(0);
            data.position = resetValue;
            data.index = 1;

            for (i = 0; i < 3; i++) {
                dictionary.add(String.valueOf((char) i));
            }

            bits = 0;
            maxpower = 2;
            power = 1;
            while (power != maxpower) {
                resb = data.val & data.position;
                data.position >>= 1;
                if (data.position == 0) {
                    data.position = resetValue;
                    data.val = getNextValue.get(data.index++);
                }
                bits |= (resb > 0 ? 1 : 0) * power;
                power <<= 1;
            }

            next = bits;
            switch (next) {
                case 0:
                    bits = 0;
                    maxpower = 256;
                    power = 1;
                    while (power != maxpower) {
                        resb = data.val & data.position;
                        data.position >>= 1;
                        if (data.position == 0) {
                            data.position = resetValue;
                            data.val = getNextValue.get(data.index++);
                        }
                        bits |= (resb > 0 ? 1 : 0) * power;
                        power <<= 1;
                    }
                    c = String.valueOf((char) bits);
                    break;
                case 1:
                    bits = 0;
                    maxpower = 65536;
                    power = 1;
                    while (power != maxpower) {
                        resb = data.val & data.position;
                        data.position >>= 1;
                        if (data.position == 0) {
                            data.position = resetValue;
                            data.val = getNextValue.get(data.index++);
                        }
                        bits |= (resb > 0 ? 1 : 0) * power;
                        power <<= 1;
                    }
                    c = String.valueOf((char) bits);
                    break;
                case 2:
                    return "";
                default:
                    return null;
            }

            dictionary.add(c);
            w = c;
            result.append(c);

            while (true) {
                if (data.index > length) {
                    return "";
                }

                bits = 0;
                maxpower = 1 << numBits;
                power = 1;
                while (power != maxpower) {
                    resb = data.val & data.position;
                    data.position >>= 1;
                    if (data.position == 0) {
                        data.position = resetValue;
                        data.val = getNextValue.get(data.index++);
                    }
                    bits |= (resb > 0 ? 1 : 0) * power;
                    power <<= 1;
                }

                int cc = bits;
                switch (cc) {
                    case 0:
                        bits = 0;
                        maxpower = 256;
                        power = 1;
                        while (power != maxpower) {
                            resb = data.val & data.position;
                            data.position >>= 1;
                            if (data.position == 0) {
                                data.position = resetValue;
                                data.val = getNextValue.get(data.index++);
                            }
                            bits |= (resb > 0 ? 1 : 0) * power;
                            power <<= 1;
                        }
                        dictionary.add(String.valueOf((char) bits));
                        cc = dictSize++;
                        enlargeIn--;
                        break;
                    case 1:
                        bits = 0;
                        maxpower = 65536;
                        power = 1;
                        while (power != maxpower) {
                            resb = data.val & data.position;
                            data.position >>= 1;
                            if (data.position == 0) {
                                data.position = resetValue;
                                data.val = getNextValue.get(data.index++);
                            }
                            bits |= (resb > 0 ? 1 : 0) * power;
                            power <<= 1;
                        }
                        dictionary.add(String.valueOf((char) bits));
                        cc = dictSize++;
                        enlargeIn--;
                        break;
                    case 2:
                        return result.toString();
                }

                if (enlargeIn == 0) {
                    enlargeIn = 1 << numBits;
                    numBits++;
                }

                if (cc < dictionary.size() && dictionary.get(cc) != null) {
                    entry = dictionary.get(cc);
                } else {
                    if (cc == dictSize) {
                        entry = w + w.charAt(0);
                    } else {
                        return null;
                    }
                }
                result.append(entry);

                dictionary.add(w + entry.charAt(0));
                dictSize++;
                enlargeIn--;
                w = entry;

                if (enlargeIn == 0) {
                    enlargeIn = 1 << numBits;
                    numBits++;
                }
            }
        }
    }

    // =================================================================
    //  UTILITY
    // =================================================================

    /**
     * Pilih kode faskes Satu Sehat yang benar untuk dikirim ke BPJS-Sisrute.
     *
     * Catatan penting:
     * - Nilai ini dipakai BPJS untuk membuat reference FHIR: Organization/{kode}.
     * - Jadi isinya harus ID Organization Satu Sehat/IHS faskes, misalnya 100028359.
     * - Jangan isi dengan kode wilayah/kemkes pendek seperti 7371052, karena SATUSEHAT
     *   akan menolak dengan pesan: Wrong reference ID format: Organization/7371052.
     *
     * Urutan prioritas:
     * 1. kode dari form, biasanya sudah berasal dari IDSATUSEHAT().
     * 2. IDSATUSEHAT() sebagai fallback.
     * 3. Kalau formatnya belum ideal, tetap kirim nilai yang tersedia agar pesan
     *    validasi API tetap terlihat.
     */
    private String pilihKodeFaskes(String kodeDariForm) {
        String dariForm = safe(kodeDariForm);
        String dariIdSatusehat = safe(idSatuSehatOrg);

        if (!isBlank(dariForm) && isLikelySatuSehatOrgId(dariForm)) {
            return dariForm;
        }

        if (!isBlank(dariIdSatusehat) && isLikelySatuSehatOrgId(dariIdSatusehat)) {
            return dariIdSatusehat;
        }

        // Fallback terakhir: jangan kosong, agar response API tetap memberi pesan diagnostik.
        if (!isBlank(dariForm)) return dariForm;
        return dariIdSatusehat;
    }

    /**
     * Validasi ringan untuk menghindari kode wilayah/faskes pendek yang sering keliru.
     * Contoh valid dari Postman/playbook umumnya: 10000005, 100010939, 100028359.
     * Jika pola Organization ID berubah, validasi ringan ini dapat disesuaikan tanpa
     * menambah key konfigurasi baru.
     */
    private boolean isLikelySatuSehatOrgId(String s) {
        if (isBlank(s)) return false;
        String v = s.trim();
        if (v.startsWith("Organization/")) {
            v = v.substring("Organization/".length());
        }
        // UUID juga valid sebagai FHIR id, walau contoh rujukan BPJS umumnya numeric 100xxxxxx.
        if (v.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            return true;
        }
        // Hindari kode wilayah/kemkes pendek seperti 7371052.
        return v.matches("100[0-9]{5,12}");
    }

    private boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** Tambahkan prefix "Encounter/" jika user kirim UUID polos. */
    private String normalizeEncounterRef(String ref) {
        if (ref == null) return "";
        String t = ref.trim();
        if (t.isEmpty()) return "";
        if (t.toLowerCase().startsWith("encounter/")) return t;
        return "Encounter/" + t;
    }

    /** VClaim Insert, Update dan Delete menerima ID Encounter tanpa prefix FHIR. */
    private String idEncounterTanpaPrefix(String reference) {
        String id = safe(reference);
        String prefix = "Encounter/";
        while (id.regionMatches(true, 0, prefix, 0, prefix.length())) {
            id = id.substring(prefix.length()).trim();
        }
        return id;
    }

    /** Null-safe trim. */
    private String safe(String s) {
        return s == null ? "" : s.trim();
    }

    /** Escape karakter khusus JSON untuk konten teks bebas. */
    private String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", " ")
                .replace("\r", " ")
                .replace("\t", " ");
    }

    /** Helper cepat untuk cek code metadata. */
    public static boolean isOk(JsonNode response) {
        if (response == null) return false;
        JsonNode meta = response.path("metaData");
        return "200".equals(meta.path("code").asText());
    }

    /** Helper cepat untuk ambil pesan metadata. */
    public static String getMessage(JsonNode response) {
        if (response == null) return "Response kosong";
        return response.path("metaData").path("message").asText();
    }

    // =================================================================
    //  MAIN - untuk tes manual
    // =================================================================

    /**
     * Tes manual memakai konfigurasi BPJS/VClaim dan IDSATUSEHAT yang sudah ada.
     *
     * Cara pakai:
     *   1. Aktifkan blok tes yang diinginkan (uncomment).
     *   2. Run as Java Application.
     */
    public static void main(String[] args) {
        SisruteService svc = new SisruteService();

        try {
            // ===== TES 1: GET KRITERIA RUJUKAN =====
            System.out.println("\n>>> TES GetKriteriaRujukan");
            JsonNode r1 = svc.getKriteriaRujukan(
                    "100005239",                                       // kodeFaskesSatuSehat
                    "I10",                                             // kodeDiagnosa
                    "Encounter/9f476605-d133-4cc6-bcac-626e2ecacded"   // encounter ref
            );
            System.out.println("OK? " + isOk(r1) + " | Msg: " + getMessage(r1));

            // ===== TES 2: GET FASKES RUJUKAN =====
            // Aktifkan setelah TES 1 sukses dan punya kriteria yang bisa dijawab.
            /*
            System.out.println("\n>>> TES GetFaskesRujukan");
            String kriteriaItem =
                "[" +
                "  {\"linkId\":\"3216\",\"text\":\"Terapy/Pengobatan\",\"answer\":[{\"valueBoolean\":false}]}," +
                "  {\"linkId\":\"3215\",\"text\":\"Tindakan Medis\",   \"answer\":[{\"valueString\":\"01.24\"}]}," +
                "  {\"linkId\":\"3214\",\"text\":\"Upaya Diagnosis\",  \"answer\":[{\"valueBoolean\":false}]}" +
                "]";
            int idKelompok = BPJSReferensiRujukanKompetensi.kelompok(svc, "I10").get(0).idKelompok();
            JsonNode r2 = svc.getFaskesRujukan(
                    "100010951", "I10", idKelompok, "INT",
                    "2026-03-01",
                    kriteriaItem,
                    "31", "DKI Jakarta", "", "",
                    "Encounter/9f476605-d133-4cc6-bcac-626e2ecacded"
            );
            System.out.println("OK? " + isOk(r2) + " | Msg: " + getMessage(r2));
            System.out.println("Jumlah faskes: " + r2.path("response").path("count").asInt());
            */

            // ===== TES 3: INSERT RUJUKAN =====
            /*
            System.out.println("\n>>> TES insertRujukan");
            InsertRujukanRequest req = new InsertRujukanRequest();
            req.noSep = "1001R0120126V000010";
            req.tglRujukan = "2026-03-03";
            req.tglRencanaKunjungan = "2026-03-03";
            req.ppkDirujuk = "0903R004";
            req.jnsPelayanan = "2";
            req.catatan = "tolong untuk dirujuk";
            req.diagRujukan = "I10";
            req.tipeRujukan = "0";
            req.poliRujukan = "INT";
            req.user = "tester";
            req.kodeFaskesSatuSehat = "100010939";
            req.idPasienSatuSehat = "P20395452616";
            req.kdppkSatuSehatTujuanRujukan = "100025612";
            req.kdDokterSatuSehat = "10009880728";
            req.encounterReference = "897d7713-77cd-492e-bd1e-1fd8d7c2b33d";
            req.patientInstruction = "Rujukan ke RSUP HASAN SADIKIN";
            req.kriteriaJsonItem = kriteriaItem;
            req.idKriteriaRujukan = BPJSReferensiRujukanKompetensi.field(
                    BPJSReferensiRujukanKompetensi.data(r1), "idKriteriaRujukan");
            req.idFaskesRujukan = BPJSReferensiRujukanKompetensi.field(
                    BPJSReferensiRujukanKompetensi.data(r2), "idFaskesRujukan");
            req.keteranganRujukan = "Rujukan ke RSUP HASAN SADIKIN";
            req.kodePropinsi = "31";
            req.namaPropinsi = "DKI Jakarta";
            req.kodeKabupaten = "";
            req.namaKabupaten = "";
            JsonNode r3 = svc.insertRujukan(req);
            System.out.println("OK? " + isOk(r3) + " | Msg: " + getMessage(r3));
            System.out.println("noRujukan: " + r3.path("response").path("rujukan").path("noRujukan").asText());
            */

            // ===== TES 4: DELETE RUJUKAN =====
            /*
            System.out.println("\n>>> TES deleteRujukan");
            JsonNode r4 = svc.deleteRujukan(
                    "1001R0120326B000017", "tester",
                    "100010939", "P20395452616", "100025548", "10009880728",
                    "897d7713-77cd-492e-bd1e-1fd8d7c2b33d",
                    "Rujukan ke RSUP HASAN SADIKIN",
                    "Rujukan ke RSUP HASAN SADIKIN"
            );
            System.out.println("OK? " + isOk(r4) + " | Msg: " + getMessage(r4));
            */

        } catch (Exception ex) {
            System.out.println("Tes error: " + ex);
            ex.printStackTrace();
        }
    }
}

