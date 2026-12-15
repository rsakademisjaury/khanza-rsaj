package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fungsi.koneksiDB;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.concurrent.atomic.AtomicReference;

/** Klien Rujukan Masuk dengan token dan jeda HTTP yang dipakai bersama di satu proses SIMRS. */
final class SatuSehatRujukanMasukHttp {
    private static final Duration BATAS_WAKTU = Duration.ofSeconds(15);
    private static final long JEDA_BAWAAN_MS = 60_000L;
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicReference<Jeda> JEDA = new AtomicReference<>();
    private static String token;
    private static long kedaluwarsa;
    private static String endpointTokenAktif;
    private static String clientIdAktif;

    static final class JedaPermintaan extends IOException {
        private static final long serialVersionUID = 1L;
        JedaPermintaan(String endpoint, long sampai, long sekarang) {
            super("SATUSEHAT meminta jeda (HTTP 429) pada " + endpoint + ". Coba lagi dalam "
                    + detikTersisa(sampai, sekarang) + " detik.");
        }
    }

    private static final class Jeda {
        final String endpoint;
        final long sampai;

        Jeda(String endpoint, long sampai) {
            this.endpoint = endpoint;
            this.sampai = sampai;
        }
    }

    private SatuSehatRujukanMasukHttp() {}

    static HttpResponse<String> kirim(String metode, String url, String isi, String tipe, String ifNoneExist)
            throws Exception {
        URI uri = URI.create(url);
        String endpoint = endpointFhir(uri);
        pastikanBolehMengirim();
        String bearer = tokenBerlaku();
        HttpRequest.Builder permintaan = HttpRequest.newBuilder(uri).timeout(BATAS_WAKTU)
                .header("Accept", "application/fhir+json, application/json")
                .header("Authorization", "Bearer " + bearer)
                .header("Content-Type", tipe);
        if (!ifNoneExist.isEmpty()) permintaan.header("If-None-Exist", ifNoneExist);
        HttpRequest.BodyPublisher body = isi == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(isi, StandardCharsets.UTF_8);
        pastikanBolehMengirim();
        HttpResponse<String> respons = kirimHttp(permintaan.method(metode, body).build(), endpoint);
        jikaDibatasi(respons, endpoint);
        if (respons.statusCode() == 401) batalkanToken(bearer);
        if (respons.statusCode() < 200 || respons.statusCode() >= 300) {
            System.out.println("[Rujukan Masuk SATUSEHAT] " + metode + " " + endpoint + " HTTP " + respons.statusCode());
        }
        return respons;
    }

    private static synchronized String tokenBerlaku() throws Exception {
        String url = koneksiDB.URLAUTHSATUSEHAT();
        String clientId = koneksiDB.CLIENTIDSATUSEHAT();
        long sekarang = System.currentTimeMillis();
        if (token != null && sekarang < kedaluwarsa && url.equals(endpointTokenAktif) && clientId.equals(clientIdAktif)) {
            return token;
        }
        String endpoint = "/oauth2/v1/accesstoken";
        pastikanBolehMengirim();
        String formulir = "client_id=" + encode(clientId) + "&client_secret=" + encode(koneksiDB.SECRETKEYSATUSEHAT());
        HttpRequest permintaan = HttpRequest.newBuilder(URI.create(url.replaceAll("/+$", "") + "/accesstoken?grant_type=client_credentials"))
                .timeout(BATAS_WAKTU).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(formulir, StandardCharsets.UTF_8)).build();
        HttpResponse<String> respons = kirimHttp(permintaan, endpoint);
        jikaDibatasi(respons, endpoint);
        if (respons.statusCode() < 200 || respons.statusCode() >= 300) {
            System.out.println("[Rujukan Masuk SATUSEHAT] POST " + endpoint + " HTTP " + respons.statusCode());
            throw new IOException("Autentikasi SATUSEHAT gagal (HTTP " + respons.statusCode() + ").");
        }
        JsonNode hasil = JSON.readTree(respons.body());
        String baru = hasil == null ? "" : hasil.path("access_token").asText().trim();
        if (baru.isEmpty()) throw new IOException("Respons autentikasi SATUSEHAT tanpa token.");
        long ttl = Math.min(86_400L, Math.max(0L, hasil.path("expires_in").asLong(0)));
        long buffer = Math.min(60L, ttl / 10);
        token = baru;
        endpointTokenAktif = url;
        clientIdAktif = clientId;
        kedaluwarsa = sekarang + (ttl - buffer) * 1000L;
        return baru;
    }

    private static synchronized void batalkanToken(String bearer) {
        if (bearer.equals(token)) {
            token = null;
            kedaluwarsa = 0;
        }
    }

    private static HttpResponse<String> kirimHttp(HttpRequest permintaan, String endpoint)
            throws IOException, InterruptedException {
        try {
            return CLIENT.send(permintaan, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            System.out.println("[Rujukan Masuk SATUSEHAT] " + permintaan.method() + " " + endpoint
                    + " gagal tanpa respons HTTP (" + ex.getClass().getSimpleName() + ").");
            throw ex;
        }
    }

    private static void pastikanBolehMengirim() throws JedaPermintaan {
        long sekarang = System.currentTimeMillis();
        Jeda jeda = JEDA.get();
        if (jeda != null && jeda.sampai > sekarang) {
            throw new JedaPermintaan(jeda.endpoint, jeda.sampai, sekarang);
        }
    }

    private static void jikaDibatasi(HttpResponse<String> respons, String endpoint) throws JedaPermintaan {
        if (respons.statusCode() != 429) return;
        long sekarang = System.currentTimeMillis();
        String header = respons.headers().firstValue("Retry-After").orElse("");
        long sampai = Math.max(sekarang + 1000L, batasDariRetryAfter(header, sekarang));
        Jeda baru = new Jeda(endpoint, sampai);
        Jeda sebelumnya = JEDA.getAndAccumulate(baru, (lama, terbaru) ->
                lama == null || terbaru.sampai > lama.sampai ? terbaru : lama);
        Jeda berlaku = sebelumnya != null && sebelumnya.sampai >= sampai ? sebelumnya : baru;
        JedaPermintaan pesan = new JedaPermintaan(berlaku.endpoint, berlaku.sampai, sekarang);
        if (sebelumnya == null || sebelumnya.sampai <= sekarang) {
            System.out.println("[Rujukan Masuk SATUSEHAT] " + pesan.getMessage());
        }
        throw pesan;
    }

    static long batasDariRetryAfter(String header, long sekarang) {
        String nilai = header.trim();
        if (!nilai.isEmpty() && nilai.matches("[0-9]+")) {
            try {
                return Math.addExact(sekarang, Math.multiplyExact(Long.parseLong(nilai), 1000L));
            } catch (ArithmeticException | NumberFormatException ex) {
                return Long.MAX_VALUE;
            }
        }
        if (!nilai.isEmpty()) {
            try {
                long tanggal = ZonedDateTime.parse(nilai, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();
                if (tanggal > sekarang) return tanggal;
            } catch (DateTimeParseException ex) {
                // Server kemungkinan tidak memberi tanggal yang dapat dibaca.
            }
        }
        return sekarang + JEDA_BAWAAN_MS;
    }

    private static long detikTersisa(long sampai, long sekarang) {
        long selisih = sampai - sekarang;
        return selisih / 1000L + (selisih % 1000L == 0 ? 0 : 1);
    }

    private static String endpointFhir(URI uri) {
        String path = uri.getPath();
        if (path != null) {
            for (String bagian : path.split("/")) {
                if (bagian.matches("Task|Patient|CarePlan|Organization|Encounter|Practitioner|ServiceRequest")) {
                    return "/FHIR/" + bagian;
                }
            }
        }
        return "/FHIR";
    }

    private static String encode(String nilai) {
        return URLEncoder.encode(nilai, StandardCharsets.UTF_8);
    }
}
