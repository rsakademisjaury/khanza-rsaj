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
import java.time.Instant;

final class TransportRujukanElkhanza {
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper mapper = new ObjectMapper();
    private String token = "";
    private String sumberToken = "";
    private Instant berlakuSampai = Instant.EPOCH;

    HttpResponse<String> kirim(String metode, String url, String isi, String media)
            throws IOException, InterruptedException {
        URI tujuan = https(url);
        String kredensial = token(false);
        HttpResponse<String> respon = kirimAutentik(tujuan, metode, isi, media, kredensial);
        if (respon.statusCode() == 401) {
            return kirimAutentik(tujuan, metode, isi, media, token(true));
        }
        return respon;
    }

    private HttpResponse<String> kirimAutentik(URI tujuan, String metode, String isi,
            String media, String kredensial) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(tujuan)
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/fhir+json, application/json")
                .header("Authorization", "Bearer " + kredensial);
        if (isi != null) request.header("Content-Type", media);
        request.method(metode, isi == null
                ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(isi));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private synchronized String token(boolean perbarui) throws IOException, InterruptedException {
        String url = koneksiDB.URLAUTHSATUSEHAT();
        String base = url == null ? "" : url.trim().replaceAll("/+$", "");
        String id = koneksiDB.CLIENTIDSATUSEHAT();
        String sumber = base + "\n" + id;
        if (!perbarui && !token.isEmpty() && sumber.equals(sumberToken)
                && Instant.now().isBefore(berlakuSampai)) return token;

        String form = "client_id=" + encode(id) + "&client_secret=" + encode(koneksiDB.SECRETKEYSATUSEHAT());
        HttpRequest request = HttpRequest.newBuilder(https(base + "/accesstoken?grant_type=client_credentials"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        HttpResponse<String> respon = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (respon.statusCode() < 200 || respon.statusCode() >= 300) {
            throw new IOException("Autentikasi SATUSEHAT mengembalikan HTTP " + respon.statusCode());
        }
        JsonNode hasil = mapper.readTree(respon.body());
        String baru = hasil == null ? "" : hasil.path("access_token").asText().trim();
        if (baru.isEmpty()) throw new IOException("Token SATUSEHAT belum tersedia.");
        token = baru;
        sumberToken = sumber;
        berlakuSampai = Instant.now().plusSeconds(Math.max(0, hasil.path("expires_in").asLong(0) - 60));
        return token;
    }

    private static URI https(String url) throws IOException {
        try {
            URI uri = URI.create(url);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null) return uri;
        } catch (IllegalArgumentException ex) {
            throw new IOException("Alamat SATUSEHAT tidak valid.");
        }
        throw new IOException("Alamat SATUSEHAT harus memakai HTTPS.");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
