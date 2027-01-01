package bridging;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

/** Pembaca tile yang dipanggil di luar EDT. URL hanya berisi indeks tile publik. */
final class SatuSehatRujukanIgdTile {
    private static final long TTL = TimeUnit.DAYS.toMillis(7);

    private SatuSehatRujukanIgdTile() {}

    static BufferedImage muat(int zoom, int x, int y) throws IOException {
        Path folder = Paths.get(System.getProperty("user.home"), ".khanza", "peta-osm");
        String key = zoom + "-" + x + "-" + y;
        Path file = folder.resolve(key + ".png");
        Path metadata = folder.resolve(key + ".properties");
        Properties http = bacaMetadata(metadata);
        BufferedImage lama = bacaGambar(file);
        long sekarang = System.currentTimeMillis();
        if (lama != null && Long.parseLong(http.getProperty("expires", "0")) > sekarang) return lama;

        URL url = java.net.URI.create("https://tile.openstreetmap.org/" + zoom + "/" + x + "/" + y + ".png").toURL();
        HttpURLConnection request = (HttpURLConnection) url.openConnection();
        request.setInstanceFollowRedirects(false);
        request.setConnectTimeout(4500);
        request.setReadTimeout(4500);
        request.setRequestProperty("User-Agent", "SIMRS-Khanza-RSAJJP-Rujukan/1.0");
        request.setRequestProperty("Accept", "image/png");
        if (lama != null) {
            header(request, "If-None-Match", http.getProperty("etag"));
            header(request, "If-Modified-Since", http.getProperty("modified"));
        }
        try {
            int status = request.getResponseCode();
            long expires = waktuKedaluwarsa(request, sekarang);
            if (status == HttpURLConnection.HTTP_NOT_MODIFIED && lama != null) {
                simpanMetadata(metadata, http, request, expires);
                return lama;
            }
            if (status != HttpURLConnection.HTTP_OK) throw new IOException("HTTP tile " + status);
            BufferedImage baru;
            try (InputStream body = request.getInputStream()) {
                byte[] bytes = new byte[512 * 1024 + 1];
                int size = 0;
                int count;
                while (size < bytes.length && (count = body.read(bytes, size, bytes.length - size)) > 0) size += count;
                if (size == bytes.length) throw new IOException("Ukuran tile melebihi batas.");
                baru = ImageIO.read(new java.io.ByteArrayInputStream(bytes, 0, size));
            }
            if (baru == null || baru.getWidth() != 256 || baru.getHeight() != 256)
                throw new IOException("Format tile tidak dikenali.");
            if (expires >= 0) {
                try {
                    Files.createDirectories(folder);
                    Path temp = Files.createTempFile(folder, "tile", ".png");
                    try {
                        ImageIO.write(baru, "png", temp.toFile());
                        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                        simpanMetadata(metadata, new Properties(), request, expires);
                    } finally {
                        Files.deleteIfExists(temp);
                    }
                } catch (IOException | SecurityException ignored) {
                    // Tile tetap dapat ditampilkan jika folder pengguna tidak bisa ditulis.
                }
            }
            return baru;
        } catch (IOException error) {
            if (lama != null) return lama;
            throw error;
        } finally {
            request.disconnect();
        }
    }

    private static BufferedImage bacaGambar(Path file) {
        if (!Files.isRegularFile(file)) return null;
        try { return ImageIO.read(file.toFile()); }
        catch (IOException | SecurityException ignored) { return null; }
    }

    private static Properties bacaMetadata(Path file) {
        Properties meta = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            meta.load(in);
            Long.parseLong(meta.getProperty("expires", "0"));
        } catch (IOException | IllegalArgumentException | SecurityException ignored) {
            meta.clear();
        }
        return meta;
    }

    private static void header(HttpURLConnection request, String nama, String nilai) {
        if (nilai != null && !nilai.isEmpty()) request.setRequestProperty(nama, nilai);
    }

    private static long waktuKedaluwarsa(HttpURLConnection request, long sekarang) {
        String cache = request.getHeaderField("Cache-Control");
        if (cache != null) {
            String[] aturan = cache.toLowerCase(java.util.Locale.ROOT).split(",");
            for (String rule : aturan) if (rule.trim().equals("no-store")) return -1;
            for (String rule : aturan) if (rule.trim().equals("no-cache")) return sekarang;
            for (String rule : aturan) {
                String trimmed = rule.trim();
                if (trimmed.startsWith("max-age=")) {
                    try {
                        long umur = Math.max(0L, request.getHeaderFieldInt("Age", 0));
                        long ttl = Math.max(0L, Long.parseLong(trimmed.substring(8)) - umur);
                        return sekarang + TimeUnit.SECONDS.toMillis(Math.min(ttl, 31536000L));
                    } catch (NumberFormatException ignored) { break; }
                }
            }
        }
        return request.getHeaderFieldDate("Expires", sekarang + TTL);
    }

    private static void simpanMetadata(Path file, Properties meta, HttpURLConnection request, long waktu) {
        if (waktu < 0) return;
        meta.setProperty("expires", Long.toString(waktu));
        String etag = request.getHeaderField("ETag"), modified = request.getHeaderField("Last-Modified");
        if (etag != null) meta.setProperty("etag", etag);
        if (modified != null) meta.setProperty("modified", modified);
        try (OutputStream out = Files.newOutputStream(file)) { meta.store(out, null); }
        catch (IOException | SecurityException ignored) { }
    }
}
