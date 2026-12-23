package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import fungsi.koneksiDB;
import java.io.IOException;
import java.net.URI;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpStatusCodeException;

/** Mencatat transaksi HTTP rujukan tanpa menyertakan header autentikasi. */
final class BPJSRujukanAudit {
    private static final Logger LOG = Logger.getLogger(BPJSRujukanAudit.class.getName());
    private static final String TABEL = "bridging_rujukan_bpjs_log";
    private static final ZoneId WITA = ZoneId.of("Asia/Makassar");
    private static final DateTimeFormatter FORMAT_WAKTU = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> HEADER_TERBUKA = Set.of(
            "accept", "content-type", "content-length", "content-encoding",
            "date", "x-timestamp", "x-request-id", "x-correlation-id", "retry-after");
    private static final Set<String> KUNCI_RAHASIA = Set.of(
            "authorization", "xauthorization", "xconsid", "consid", "xsignature", "signature",
            "userkey", "apikey", "xapikey", "secretkey", "clientsecret", "secret",
            "accesstoken", "refreshtoken", "idtoken", "token", "password", "cookie", "setcookie");

    @FunctionalInterface
    interface Panggilan {
        ResponseEntity<String> jalankan() throws Exception;
    }

    @FunctionalInterface
    interface Pembaca {
        JsonNode baca(String body) throws Exception;
    }

    private BPJSRujukanAudit() {}

    static JsonNode kirim(HttpMethod metode, String url, String request,
            Panggilan panggilan, Pembaca pembaca) throws Exception {
        return kirim(metode, url, request, null, panggilan, pembaca, null);
    }

    static JsonNode kirim(HttpMethod metode, String url, String request, HttpHeaders headerRequest,
            Panggilan panggilan, Pembaca pembaca, Consumer<ObjectNode> riwayat) throws Exception {
        String id = UUID.randomUUID().toString();
        String waktuMulai = waktuSekarang();
        String environment = idEnvironment(url, System.getenv("BPJS_RUJUKAN_ID_ENVIRONMENT"));
        ObjectNode penyimpanan = MAPPER.createObjectNode();
        penyimpanan.put("tabel", TABEL);
        penyimpanan.put("status", "GAGAL_AWAL");
        boolean siapKirim = false;
        long mulaiHttp = System.nanoTime();
        long durasiHttp = -1;
        String respon = null;
        HttpHeaders headerRespon = null;
        JsonNode terbaca = null;
        Exception kendala = null;
        String waktuSelesai = null;
        Integer http = null;
        String kodeBpjs = "";
        String status = "GAGAL";
        String keterangan = null;
        try {
            catatAwal(id, environment, metode, url, request, waktuMulai, penyimpanan);
            siapKirim = true;
            mulaiHttp = System.nanoTime();
            ResponseEntity<String> hasil = panggilan.jalankan();
            durasiHttp = System.nanoTime() - mulaiHttp;
            waktuSelesai = waktuSekarang();
            http = hasil.getStatusCode().value();
            headerRespon = hasil.getHeaders();
            respon = hasil.getBody();
            kodeBpjs = kodeResponMentah(respon);
            if (http >= 400 && http < 600) {
                try {
                    terbaca = pembaca.baca(respon);
                    String kode = kodeMetadata(terbaca);
                    if (!kode.isEmpty()) kodeBpjs = kode;
                } catch (Exception ignored) {
                    // Simpan isi HTTP mentah jika BPJS mengembalikan body non-JSON.
                }
                byte[] isi = respon == null ? new byte[0] : respon.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                String alasan = hasil.getStatusCode().getReasonPhrase();
                if (http < 500) {
                    throw new org.springframework.web.client.HttpClientErrorException(hasil.getStatusCode(),
                            alasan, isi, java.nio.charset.StandardCharsets.UTF_8);
                }
                throw new org.springframework.web.client.HttpServerErrorException(hasil.getStatusCode(),
                        alasan, isi, java.nio.charset.StandardCharsets.UTF_8);
            }
            JsonNode json = pembaca.baca(respon);
            if (json == null || json.isNull() || !(json.isObject() || json.isArray())) {
                throw new IllegalStateException("Respons BPJS kosong atau tidak valid.");
            }
            terbaca = json;
            String kodeTerbaca = kodeMetadata(json);
            if (!kodeTerbaca.isEmpty()) kodeBpjs = kodeTerbaca;
            boolean diterima = (http >= 200 && http < 300)
                    && (kodeBpjs.isEmpty() ? metode == HttpMethod.GET : "200".equals(kodeBpjs));
            status = diterima ? "SUKSES" : "GAGAL";
            if (!diterima) keterangan = "Respons ditolak atau metadata BPJS belum lengkap.";
            return json;
        } catch (HttpStatusCodeException ex) {
            if (http == null) {
                durasiHttp = System.nanoTime() - mulaiHttp;
                waktuSelesai = waktuSekarang();
                http = ex.getStatusCode().value();
                headerRespon = headerDariException(ex);
                respon = ex.getResponseBodyAsString();
                kodeBpjs = kodeResponMentah(respon);
            }
            kendala = ex;
            keterangan = "HTTP " + http;
            throw ex;
        } catch (Exception ex) {
            kendala = ex;
            keterangan = ex.getClass().getSimpleName();
            throw ex;
        } finally {
            String waktuAkhir = waktuSelesai == null ? waktuSekarang() : waktuSelesai;
            if (durasiHttp < 0) durasiHttp = siapKirim ? System.nanoTime() - mulaiHttp : 0;
            if (siapKirim) catatAkhir(id, respon, waktuAkhir, status, http, kodeBpjs, keterangan, penyimpanan);
            if (riwayat != null) {
                try {
                    ObjectNode detail = MAPPER.createObjectNode();
                    detail.put("idLog", id);
                    detail.put("idEnvironment", environment);
                    detail.put("status", status);
                    detail.put("statusPengiriman", siapKirim ? "DICOBA" : "BELUM_DIKIRIM");
                    detail.set("logDatabase", penyimpanan);
                    detail.put("method", metode.name());
                    detail.put("url", url);
                    detail.put("createAtWITA", waktuMulai);
                    detail.put("waktuRequestWITA", waktuMulai);
                    detail.put("waktuResponseWITA", waktuAkhir);
                    detail.put("durasiMs", TimeUnit.NANOSECONDS.toMillis(durasiHttp));
                    ObjectNode dataRequest = detail.putObject("request");
                    dataRequest.set("headers", headerUntukRiwayat(headerRequest));
                    dataRequest.set("body", bodyUntukRiwayat(request));
                    ObjectNode dataResponse = detail.putObject("response");
                    if (http == null) dataResponse.putNull("httpStatus");
                    else dataResponse.put("httpStatus", http);
                    if (!kodeBpjs.isEmpty()) dataResponse.put("kodeBpjs", kodeBpjs);
                    dataResponse.set("headers", headerUntukRiwayat(headerRespon));
                    dataResponse.put("headersTersedia", headerRespon != null);
                    JsonNode bodyRespon = bodyUntukRiwayat(respon);
                    dataResponse.set("body", bodyRespon);
                    if (terbaca != null) {
                        JsonNode hasilUrai = samarkanKredensial(terbaca);
                        if (!hasilUrai.equals(bodyRespon)) dataResponse.set("bodyTerurai", hasilUrai);
                    }
                    if (keterangan != null) detail.put("keterangan", keterangan);
                    if (kendala != null) {
                        detail.put("exception", kendala.getClass().getSimpleName());
                        detail.put("message", kendala instanceof HttpStatusCodeException
                                ? ((HttpStatusCodeException) kendala).getStatusText() : kendala.getMessage());
                    }
                    if (Integer.valueOf(401).equals(http) && (url.contains("/Referensi/")
                            || url.endsWith("/Rujukan/Insert") || url.endsWith("/Rujukan/Update"))
                            && (headerRequest == null || !headerRequest.containsKey("X-Authorization"))) {
                        detail.put("petunjuk", "Header X-Authorization tidak dikirim. "
                                + "Periksa BPJS_SISRUTE_X_AUTHORIZATION pada proses SIMRS.");
                    }
                    riwayat.accept(detail);
                } catch (RuntimeException ex) {
                    LOG.log(Level.WARNING, "Tidak dapat menampilkan detail HTTP untuk id_log={0}", id);
                }
            }
        }
    }

    private static HttpHeaders headerDariException(HttpStatusCodeException exception) {
        // Sebagian versi Spring tidak menyediakan header pada exception HTTP.
        try {
            Object headers = HttpStatusCodeException.class.getMethod("getResponseHeaders").invoke(exception);
            return headers instanceof HttpHeaders ? (HttpHeaders) headers : null;
        } catch (ReflectiveOperationException | SecurityException ex) {
            return null;
        }
    }

    private static ObjectNode headerUntukRiwayat(HttpHeaders headers) {
        ObjectNode hasil = MAPPER.createObjectNode();
        if (headers == null) return hasil;
        headers.forEach((nama, values) -> {
            if (HEADER_TERBUKA.contains(nama.toLowerCase(Locale.ROOT))) {
                ArrayNode daftar = hasil.putArray(nama);
                values.forEach(value -> daftar.add(value));
            } else {
                hasil.put(nama, "[DISAMARKAN]");
            }
        });
        return hasil;
    }

    private static JsonNode bodyUntukRiwayat(String body) {
        if (body == null || body.trim().isEmpty()) return MAPPER.getNodeFactory().nullNode();
        try {
            return samarkanKredensial(MAPPER.readTree(body));
        } catch (IOException ex) {
            return MAPPER.getNodeFactory().textNode(body);
        }
    }

    private static JsonNode samarkanKredensial(JsonNode node) {
        if (node.isObject()) {
            ObjectNode hasil = MAPPER.createObjectNode();
            node.fields().forEachRemaining(field -> {
                String kunci = field.getKey().toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
                if (KUNCI_RAHASIA.contains(kunci)) hasil.put(field.getKey(), "[DISAMARKAN]");
                else hasil.set(field.getKey(), samarkanKredensial(field.getValue()));
            });
            return hasil;
        }
        if (node.isArray()) {
            ArrayNode hasil = MAPPER.createArrayNode();
            for (JsonNode item : node) hasil.add(samarkanKredensial(item));
            return hasil;
        }
        return node;
    }

    private static void catatAwal(String id, String environment, HttpMethod metode, String url,
            String request, String waktu, ObjectNode penyimpanan) throws SQLException {
        String sql = "INSERT INTO " + TABEL
                + " (id_log,id_environment,metode,url,request,waktu_request,create_at,status)"
                + " VALUES (?,?,?,?,?,?,?,'PROSES')";
        try (Connection db = koneksiDB.condbTransaksi()) {
            try {
                String schema = db.getCatalog();
                if (schema != null && !schema.isBlank()) penyimpanan.put("database", schema);
            } catch (SQLException ignored) {
                // Nama database membantu penelusuran jika tersedia pada driver.
            }
            if (!db.getAutoCommit()) db.setAutoCommit(true);
            try (PreparedStatement ps = db.prepareStatement(sql)) {
                ps.setQueryTimeout(5);
                ps.setString(1, id);
                ps.setString(2, environment);
                ps.setString(3, metode.name());
                ps.setString(4, url);
                ps.setString(5, request);
                ps.setString(6, waktu);
                ps.setString(7, waktu);
                if (ps.executeUpdate() != 1) throw new SQLException("Baris log awal tidak terbentuk.");
            }
        } catch (SQLException | RuntimeException ex) {
            rekamGalatLog(penyimpanan, ex);
            throw new SQLException("Log API rujukan gagal dibuka. Periksa tabel " + TABEL
                    + " dan koneksi database. Permintaan belum dikirim.", ex);
        }
    }

    private static void catatAkhir(String id, String respon, String waktu, String status,
            Integer http, String kode, String keterangan, ObjectNode penyimpanan) {
        String sqlDasar = "UPDATE " + TABEL + " SET respon=?,waktu_respon=?,status=?";
        boolean pakaiKolomDasar = false;
        Exception penyebabKolomDasar = null;
        penyimpanan.put("status", "GAGAL_FINALISASI");
        int sisaPercobaan = 2;
        while (sisaPercobaan > 0) {
            String sql = sqlDasar + (pakaiKolomDasar ? "" : ",http_status=?,kode_bpjs=?,keterangan=?")
                    + " WHERE id_log=?";
            try (Connection db = koneksiDB.condbTransaksi();
                    PreparedStatement ps = db.prepareStatement(sql)) {
                if (!db.getAutoCommit()) db.setAutoCommit(true);
                ps.setQueryTimeout(5);
                ps.setString(1, respon);
                ps.setString(2, waktu);
                ps.setString(3, status);
                if (!pakaiKolomDasar) {
                    if (http == null) ps.setNull(4, Types.SMALLINT);
                    else ps.setInt(4, http);
                    ps.setString(5, kode.isEmpty() ? null : kode.substring(0, Math.min(24, kode.length())));
                    ps.setString(6, keterangan);
                }
                ps.setString(pakaiKolomDasar ? 4 : 7, id);
                if (ps.executeUpdate() != 1) throw new SQLException("ID log tidak ditemukan.");
                penyimpanan.put("status", pakaiKolomDasar ? "TERSIMPAN_KOLOM_DASAR" : "TERSIMPAN");
                if (pakaiKolomDasar) rekamGalatLog(penyimpanan, penyebabKolomDasar);
                return;
            } catch (SQLException | RuntimeException ex) {
                if (!pakaiKolomDasar && ex instanceof SQLException) {
                    SQLException sqlError = (SQLException) ex;
                    if ("42S22".equals(sqlError.getSQLState()) || sqlError.getErrorCode() == 1054) {
                        pakaiKolomDasar = true;
                        penyebabKolomDasar = ex;
                        continue;
                    }
                }
                if (--sisaPercobaan == 0) {
                    // Hasil API yang sudah diterima tetap dikembalikan ke form.
                    rekamGalatLog(penyimpanan, ex);
                    LOG.log(Level.SEVERE, "Penyelesaian log rujukan gagal, id_log={0}, logDatabase={1}",
                            new Object[]{id, penyimpanan});
                }
            }
        }
    }

    private static void rekamGalatLog(ObjectNode penyimpanan, Exception ex) {
        penyimpanan.put("jenisKesalahan", ex.getClass().getSimpleName());
        if (ex instanceof SQLException) {
            SQLException sqlError = (SQLException) ex;
            if (sqlError.getSQLState() != null) penyimpanan.put("sqlState", sqlError.getSQLState());
            penyimpanan.put("kodeSql", sqlError.getErrorCode());
        }
    }

    static String idEnvironment(String url, String konfigurasi) {
        if (konfigurasi != null && !konfigurasi.trim().isEmpty()) {
            String id = konfigurasi.trim();
            return id.substring(0, Math.min(id.length(), 100));
        }
        String host = URI.create(url).getHost();
        if ("apijkn.bpjs-kesehatan.go.id".equalsIgnoreCase(host)) return "PROD";
        if ("apijkn-dev.bpjs-kesehatan.go.id".equalsIgnoreCase(host)) return "DEV";
        return "CUSTOM";
    }

    private static String waktuSekarang() {
        return LocalDateTime.now(WITA).format(FORMAT_WAKTU);
    }

    private static String kodeMetadata(JsonNode json) {
        if (json == null) return "";
        JsonNode metadata = json.has("metaData") ? json.path("metaData") : json.path("metadata");
        return metadata.path("code").asText().trim();
    }

    private static String kodeResponMentah(String respon) {
        if (respon == null || respon.isEmpty()) return "";
        try {
            return kodeMetadata(MAPPER.readTree(respon));
        } catch (java.io.IOException ex) {
            return "";
        }
    }
}
