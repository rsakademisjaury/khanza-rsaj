package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Rute kendaraan dari OSRM yang disetujui rumah sakit. Input hanya koordinat kedua faskes. */
final class SatuSehatRujukanIgdRute {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int BATAS_RESPON = 2 * 1024 * 1024;
    final List<Point2D.Double> jalur;
    final double meter, detik;

    private SatuSehatRujukanIgdRute(List<Point2D.Double> jalur, double meter, double detik) {
        this.jalur = Collections.unmodifiableList(jalur);
        this.meter = meter;
        this.detik = detik;
    }

    static String server() {
        String env = System.getenv("RSAJJP_RUJUKAN_OSRM_URL");
        return System.getProperty("rsajjp.rujukan.osrm.url", env == null ? "" : env).trim();
    }

    static Point2D.Double titik(double lon, double lat) {
        return Math.abs(lon)<=180 && Math.abs(lat)<=85.05112878 && (lon!=0 || lat!=0)
                ? new Point2D.Double(lon, lat) : null;
    }

    static Point2D.Double posisiMaster(String organisasi) {
        String file = System.getProperty("rsajjp.rujukan.koordinat",
                java.nio.file.Paths.get(System.getProperty("user.home"), ".khanza", "rujukan-koordinat.properties").toString());
        java.util.Properties data = new java.util.Properties();
        try (InputStream in = java.nio.file.Files.newInputStream(java.nio.file.Paths.get(file))) {
            data.load(in);
            String[] nilai = data.getProperty(organisasi,"").split(",",2);
            if (nilai.length==2) return titik(Double.parseDouble(nilai[0].trim()),Double.parseDouble(nilai[1].trim()));
        } catch (IOException | IllegalArgumentException | SecurityException ignored) { }
        return null;
    }

    static URI alamat(String server, Point2D.Double asal, Point2D.Double tujuan) {
        URI basis = URI.create(server);
        if (!("https".equalsIgnoreCase(basis.getScheme()) || "http".equalsIgnoreCase(basis.getScheme()))
                || basis.getHost()==null || basis.getUserInfo()!=null || basis.getQuery()!=null || basis.getFragment()!=null)
            throw new IllegalArgumentException("Alamat server OSRM tidak valid.");
        return URI.create(server.replaceAll("/+$","") + "/route/v1/driving/"
                + pasangan(asal) + ";" + pasangan(tujuan)
                + "?overview=full&geometries=geojson&steps=false&alternatives=false");
    }

    private static String pasangan(Point2D.Double lokasi) {
        return String.format(Locale.ROOT, "%.6f,%.6f", lokasi.x, lokasi.y);
    }

    static URI arahBrowser(Point2D.Double asal, Point2D.Double tujuan) {
        return URI.create(String.format(Locale.ROOT,
                "https://www.openstreetmap.org/directions?engine=fossgis_osrm_car&route=%.6f%%2C%.6f%%3B%.6f%%2C%.6f",
                asal.y, asal.x, tujuan.y, tujuan.x));
    }

    static SatuSehatRujukanIgdRute muat(String server, Point2D.Double asal, Point2D.Double tujuan) throws IOException {
        HttpURLConnection koneksi = (HttpURLConnection) alamat(server, asal, tujuan).toURL().openConnection();
        koneksi.setInstanceFollowRedirects(false);
        koneksi.setConnectTimeout(5000);
        koneksi.setReadTimeout(6000);
        koneksi.setRequestProperty("Accept","application/json");
        koneksi.setRequestProperty("User-Agent","SIMRS-Khanza-RSAJJP-Rujukan/2.0");
        try {
            if (koneksi.getResponseCode()!=200) throw new IOException("Server rute belum tersedia.");
            try (InputStream in = koneksi.getInputStream()) {
                java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
                byte[] blok = new byte[8192];
                int n;
                while ((n=in.read(blok))!=-1) {
                    if (body.size()+n > BATAS_RESPON) throw new IOException("Respons rute melebihi batas.");
                    body.write(blok,0,n);
                }
                return urai(JSON.readTree(body.toByteArray()));
            }
        } finally {
            koneksi.disconnect();
        }
    }

    static SatuSehatRujukanIgdRute urai(JsonNode response) throws IOException {
        JsonNode route = response.path("routes").path(0);
        JsonNode geo = route.path("geometry");
        double meter = route.path("distance").asDouble(Double.NaN), detik = route.path("duration").asDouble(Double.NaN);
        if (!"Ok".equals(response.path("code").asText()) || !"LineString".equals(geo.path("type").asText())
                || !Double.isFinite(meter) || !Double.isFinite(detik) || meter<=0 || detik<=0)
            throw new IOException("Rute jalan tidak ditemukan.");
        List<Point2D.Double> posisi = new ArrayList<>();
        for (JsonNode point : geo.path("coordinates")) {
            Point2D.Double valid = titik(point.path(0).asDouble(Double.NaN),point.path(1).asDouble(Double.NaN));
            if (!point.isArray() || valid==null) throw new IOException("Koordinat rute tidak valid.");
            posisi.add(valid);
        }
        if (posisi.size()<2) throw new IOException("Rute jalan tidak lengkap.");
        return new SatuSehatRujukanIgdRute(posisi,meter,detik);
    }
}
