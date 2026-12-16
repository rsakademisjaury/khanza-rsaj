package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fungsi.koneksiDB;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.Enumeration;
import java.util.Locale;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/** Klien Rujukan Masuk dengan token dan jeda HTTP yang dipakai bersama di satu proses SIMRS. */
final class SatuSehatRujukanMasukHttp {
    private static final Duration BATAS_WAKTU = Duration.ofSeconds(15);
    private static final long JEDA_BAWAAN_MS = 60_000L;
    // DigiCert public root, SHA-256 verified against the publisher and the RS certificate chain.
    // https://knowledge.digicert.com/general-information/digicert-trusted-root-authority-certificates
    private static final String ROOT_G2_SHA256 =
            "CB3CCBB76031E5E0138F8DD39A23F9DE47FFC35E43C1144CEA27D46A5AB1CB5F";
    private static final String ROOT_G2_PEM =
            "-----BEGIN CERTIFICATE-----\n" +
            "MIIDjjCCAnagAwIBAgIQAzrx5qcRqaC7KGSxHQn65TANBgkqhkiG9w0BAQsFADBh\n" +
            "MQswCQYDVQQGEwJVUzEVMBMGA1UEChMMRGlnaUNlcnQgSW5jMRkwFwYDVQQLExB3\n" +
            "d3cuZGlnaWNlcnQuY29tMSAwHgYDVQQDExdEaWdpQ2VydCBHbG9iYWwgUm9vdCBH\n" +
            "MjAeFw0xMzA4MDExMjAwMDBaFw0zODAxMTUxMjAwMDBaMGExCzAJBgNVBAYTAlVT\n" +
            "MRUwEwYDVQQKEwxEaWdpQ2VydCBJbmMxGTAXBgNVBAsTEHd3dy5kaWdpY2VydC5j\n" +
            "b20xIDAeBgNVBAMTF0RpZ2lDZXJ0IEdsb2JhbCBSb290IEcyMIIBIjANBgkqhkiG\n" +
            "9w0BAQEFAAOCAQ8AMIIBCgKCAQEAuzfNNNx7a8myaJCtSnX/RrohCgiN9RlUyfuI\n" +
            "2/Ou8jqJkTx65qsGGmvPrC3oXgkkRLpimn7Wo6h+4FR1IAWsULecYxpsMNzaHxmx\n" +
            "1x7e/dfgy5SDN67sH0NO3Xss0r0upS/kqbitOtSZpLYl6ZtrAGCSYP9PIUkY92eQ\n" +
            "q2EGnI/yuum06ZIya7XzV+hdG82MHauVBJVJ8zUtluNJbd134/tJS7SsVQepj5Wz\n" +
            "tCO7TG1F8PapspUwtP1MVYwnSlcUfIKdzXOS0xZKBgyMUNGPHgm+F6HmIcr9g+UQ\n" +
            "vIOlCsRnKPZzFBQ9RnbDhxSJITRNrw9FDKZJobq7nMWxM4MphQIDAQABo0IwQDAP\n" +
            "BgNVHRMBAf8EBTADAQH/MA4GA1UdDwEB/wQEAwIBhjAdBgNVHQ4EFgQUTiJUIBiV\n" +
            "5uNu5g/6+rkS7QYXjzkwDQYJKoZIhvcNAQELBQADggEBAGBnKJRvDkhj6zHd6mcY\n" +
            "1Yl9PMWLSn/pvtsrF9+wX3N3KjITOYFnQoQj8kVnNeyIv/iPsGEMNKSuIEyExtv4\n" +
            "NeF22d+mQrvHRAiGfzZ0JFrabA0UWTW98kndth/Jsw1HKj2ZL7tcu7XUIOGZX1NG\n" +
            "Fdtom/DzMNU+MeKNhJ7jitralj41E6Vf8PlwUHBHQRFXGU7Aj64GxJUTFy8bJZ91\n" +
            "8rGOmaFvE7FBcf6IKshPECBV1/MUReXgRPTqh5Uykw7+U0b6LJ3/iyK5S9kJRaTe\n" +
            "pLiaWN0bfVKfjllDiIGknibVb63dDcY3fe0Dkhvld1927jyNxF1WW6LZZm6zNTfl\n" +
            "MrY=\n" +
            "-----END CERTIFICATE-----\n";
    private static HttpClient client;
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

    /** TLS 1.2/HTTP 1.1 kompatibel dengan gateway; validasi sertifikat dan hostname tetap aktif. */
    private static synchronized HttpClient client() throws Exception {
        if (client == null) {
            SSLParameters tls = new SSLParameters();
            tls.setProtocols(new String[]{"TLSv1.2"});
            tls.setEndpointIdentificationAlgorithm("HTTPS");
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .version(HttpClient.Version.HTTP_1_1)
                    .sslContext(konteksTLS()).sslParameters(tls).build();
        }
        return client;
    }

    private static SSLContext konteksTLS() throws Exception {
        TrustManagerFactory verifikasi = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        KeyStore tepercaya = truststoreRujukanMasuk();
        verifikasi.init(tepercaya);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, verifikasi.getTrustManagers(), null);
        System.out.println("[Rujukan Masuk SATUSEHAT] SSL-CA-G2-R2: CA DigiCert Global Root G2 aktif; "
                + "Java " + System.getProperty("java.version", "") + "; java.home="
                + System.getProperty("java.home", ""));
        return context;
    }

    /** Hanya memori klien rujukan masuk; tidak mengubah cacerts atau SSL default aplikasi. */
    static KeyStore truststoreRujukanMasuk() throws Exception {
        TrustManagerFactory bawaan = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        // Tetap membaca CA dari truststore Java yang dikonfigurasi pengelola.
        bawaan.init((KeyStore) null);
        KeyStore gabungan = KeyStore.getInstance(KeyStore.getDefaultType());
        gabungan.load(null, null);
        int jumlah = 0;
        for (TrustManager manager : bawaan.getTrustManagers()) {
            if (manager instanceof X509TrustManager) {
                for (X509Certificate sertifikat : ((X509TrustManager) manager).getAcceptedIssuers()) {
                    gabungan.setCertificateEntry("jvm-" + jumlah++, sertifikat);
                }
            }
        }
        if (System.getProperty("javax.net.ssl.trustStore") == null
                && System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            try {
                KeyStore windows = KeyStore.getInstance("Windows-ROOT");
                windows.load(null, null);
                Enumeration<String> aliases = windows.aliases();
                while (aliases.hasMoreElements()) {
                    java.security.cert.Certificate sertifikat = windows.getCertificate(aliases.nextElement());
                    if (sertifikat instanceof X509Certificate) {
                        gabungan.setCertificateEntry("windows-" + jumlah++, sertifikat);
                    }
                }
            } catch (Exception ex) {
                System.out.println("[Rujukan Masuk SATUSEHAT] Akar CA Windows tidak tersedia ("
                        + ex.getClass().getSimpleName() + "); memakai CA Java dan CA DigiCert bawaan modul.");
            }
        }
        X509Certificate root = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(ROOT_G2_PEM.getBytes(StandardCharsets.US_ASCII)));
        StringBuilder sidikJari = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(root.getEncoded())) {
            sidikJari.append(String.format(Locale.ROOT, "%02X", b & 0xff));
        }
        if (!ROOT_G2_SHA256.equals(sidikJari.toString()) || root.getBasicConstraints() < 0) {
            throw new java.security.cert.CertificateException("CA DigiCert bawaan modul tidak sesuai sidik jari resmi.");
        }
        root.checkValidity();
        root.verify(root.getPublicKey());
        gabungan.setCertificateEntry("rsaj-digicert-global-root-g2", root);
        return gabungan;
    }

    static String pesanKegagalan(Throwable ex) {
        Throwable sebab = ex;
        boolean ssl = false, sertifikat = false;
        for (int i = 0; sebab != null && i < 12; i++, sebab = sebab.getCause()) {
            ssl |= sebab instanceof javax.net.ssl.SSLException;
            sertifikat |= sebab instanceof java.security.cert.CertificateException
                    || sebab instanceof java.security.cert.CertPathBuilderException
                    || sebab instanceof java.security.cert.CertPathValidatorException;
        }
        if (ssl) return sertifikat
                ? "Sertifikat SSL SATUSEHAT belum dapat diverifikasi. Periksa tanggal/jam PC dan sertifikat CA pada Java/Windows."
                : "Koneksi SSL SATUSEHAT gagal. Lihat rincian penyebab SSL di konsol; periksa Java dan koneksi jaringan.";
        return "Pemeriksaan rujukan belum berhasil. Daftar terakhir tetap ditampilkan; coba Perbarui.";
    }

    private static void catatSSL(Throwable ex) {
        Throwable sebab = ex;
        for (int i = 0; sebab != null && i < 12; i++, sebab = sebab.getCause()) {
            // Rantai SSL tidak memuat body OAuth, kredensial, atau data pasien.
            String pesan = sebab.getMessage();
            if (pesan != null) pesan = pesan.replaceAll("[\\r\\n\\t]+", " ");
            if (pesan != null && pesan.length() > 350) pesan = pesan.substring(0, 350);
            System.out.println("[Rujukan Masuk SATUSEHAT] Penyebab SSL: "
                    + sebab.getClass().getSimpleName() + (pesan == null ? "" : ": " + pesan));
        }
    }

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
            throws Exception {
        try {
            return client().send(permintaan, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (SSLHandshakeException ex) {
            System.out.println("[Rujukan Masuk SATUSEHAT] " + permintaan.method() + " " + endpoint
                    + " gagal pada SSL (TLS 1.2 / HTTP 1.1).");
            catatSSL(ex);
            throw ex;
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
