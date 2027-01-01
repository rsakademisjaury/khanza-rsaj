package bridging;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.SwingWorker;
import javax.swing.Timer;

/** Peta kandidat yang hanya memberi penanda pada koordinat dari SATUSEHAT. */
final class SatuSehatRujukanIgdPosisi extends JComponent {
    private static final Color BIRU = SatuSehatRujukanIgdLayout.BIRU;
    private static final int TILE = 256;
    private static final double MAX_LAT = 85.05112878;
    private final Timer tundaTile = new Timer(180, e -> muatTileTampak());
    private final Map<String, BufferedImage> cache = new LinkedHashMap<String, BufferedImage>(96, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> oldest) { return size() > 96; }
    };
    private final Consumer<String> pemilih;
    private Map<String, Point2D.Double> lokasi = Collections.emptyMap();
    private Map<String, String> nama = Collections.emptyMap();
    private Point2D.Double asal;
    private String dipilih = "";
    private SatuSehatRujukanIgdRute rute;
    private double tengahX, tengahY;
    private int zoom = 12;
    private Point awalDrag;
    private boolean terseret, aktif, bolehPilih, tileGagal;
    private SwingWorker<Void, TileHasil> pemuat;
    private Point2D.Double pusatFaskes;
    private Point2D.Double pusatWilayah;
    private boolean pasangUlang;

    SatuSehatRujukanIgdPosisi(Consumer<String> pemilih) {
        this.pemilih = pemilih;
        setName("posisi_faskes_igd");
        setPreferredSize(new Dimension(650, 430));
        setMinimumSize(new Dimension(280, 230));
        tundaTile.setRepeats(false);
        setToolTipText("");
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1) { awalDrag = e.getPoint(); terseret = false; }
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (awalDrag != null && !terseret && bolehPilih) {
                    String id = penandaPada(e.getPoint());
                    if (!id.isEmpty()) pemilih.accept(id);
                }
                awalDrag = null;
            }
            @Override public void mouseDragged(MouseEvent e) {
                if (awalDrag == null || pusatFaskes == null) return;
                int dx = e.getX() - awalDrag.x, dy = e.getY() - awalDrag.y;
                if (!terseret && Math.abs(dx) + Math.abs(dy) < 4) return;
                terseret = true;
                tengahX -= dx;
                tengahY = Math.max(0, Math.min(TILE << zoom, tengahY - dy));
                awalDrag = e.getPoint();
                ubahViewport();
            }

        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (isShowing()) ubahViewport();
                else { tundaTile.stop(); batalkanTile(); }
            }
        });
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                if (pasangUlang && getWidth() > 0 && getHeight() > 0) pusatkan();
                else ubahViewport();
            }
        });
    }

    void bukaPeta(boolean terlihat) {
        if (aktif == terlihat) return;
        aktif = terlihat;
        if (aktif) ubahViewport();
        else {
            tundaTile.stop();
            batalkanTile();
        }
    }

    void aturWilayah(String kodeKota) {
        // Titik kota hanya membingkai peta, tidak ditampilkan sebagai posisi faskes.
        // Sumber: UNGEGN, Makassar (city id 2836).
        Point2D.Double pusat = "7371".equals(kodeKota) ? new Point2D.Double(119.4125, -5.1305) : null;
        if (java.util.Objects.equals(pusatWilayah, pusat)) return;
        pusatWilayah = pusat;
        if (asal == null && lokasi.isEmpty()) pusatkan();
    }

    @Override public void removeNotify() {
        bukaPeta(false);
        super.removeNotify();
    }

    void tampilkan(Point2D.Double posisiAsal, Map<String, Point2D.Double> posisi,
            Map<String, String> namaFaskes, boolean aturTengah) {
        asal = posisiAsal;
        lokasi = new LinkedHashMap<>(posisi);
        nama = new LinkedHashMap<>(namaFaskes);
        if (aturTengah || pusatFaskes == null || (asal == null && lokasi.isEmpty())) pusatkan();
        else repaint();
    }

    void pilih(String id, boolean bisaPilih) {
        if (!dipilih.equals(id)) rute = null;
        dipilih = id;
        bolehPilih = bisaPilih;
        repaint();
    }

    void sorot(String id) {
        Point2D.Double p = lokasi.get(id);
        if (p != null) {
            Point2D.Double world = proyeksi(p, zoom);
            tengahX = world.x;
            tengahY = world.y;
            ubahViewport();
        }
    }

    void aturRute(SatuSehatRujukanIgdRute hasil) {
        rute = hasil;
        if (hasil == null) repaint();
        else pusatkan();
    }

    void pusatkan() {
        List<Point2D.Double> semua = new ArrayList<>();
        if (rute == null) semua.addAll(lokasi.values());
        else {
            semua.addAll(rute.jalur);
            if (lokasi.get(dipilih) != null) semua.add(lokasi.get(dipilih));
        }
        if (asal != null) semua.add(asal);
        if (semua.isEmpty()) {
            pusatFaskes = pusatWilayah;
            if (pusatFaskes != null) {
                zoom = 11;
                Point2D.Double koordinat = proyeksi(pusatFaskes, zoom);
                tengahX = koordinat.x;
                tengahY = koordinat.y;
            }
            ubahViewport();
            return;
        }
        double minX = 1, maxX = 0, minY = 1, maxY = 0;
        for (Point2D.Double p : semua) {
            Point2D.Double world = proyeksi(p, 0);
            double x = world.x / TILE, y = world.y / TILE;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
        pasangUlang = getWidth() == 0 || getHeight() == 0;
        zoom = rute != null || !dipilih.isEmpty() ? 17 : 13;
        while (zoom > 3 && ((maxX-minX)*(TILE << zoom) > Math.max(180,getWidth()-86)
                || (maxY-minY)*(TILE << zoom) > Math.max(150,getHeight()-95))) zoom--;
        double skala = TILE << zoom;
        tengahX = (minX+maxX)*skala/2;
        tengahY = (minY+maxY)*skala/2;
        pusatFaskes = semua.get(0);
        ubahViewport();
    }

    void ubahZoom(int tingkat) {
        if (pusatFaskes == null) return;
        int zoomBaru = Math.max(3, Math.min(18, zoom+tingkat));
        double skala = Math.scalb(1.0, zoomBaru-zoom);
        tengahX *= skala;
        tengahY *= skala;
        zoom = zoomBaru;
        ubahViewport();
    }

    static Point2D.Double proyeksi(Point2D.Double koordinat, int zoom) {
        double latitude = Math.toRadians(Math.max(-MAX_LAT, Math.min(MAX_LAT, koordinat.y)));
        double world = TILE << zoom;
        double x = (koordinat.x+180)/360*world;
        double y = (1-Math.log(Math.tan(latitude)+1/Math.cos(latitude))/Math.PI)*world/2;
        return new Point2D.Double(x, y);
    }

    private void ubahViewport() {
        repaint();
        if (aktif && isShowing() && pusatFaskes != null) tundaTile.restart();
    }

    private static final class Tile {
        final int zoom, x, y, layarX, layarY;
        Tile(int zoom, int x, int y, int layarX, int layarY) {
            this.zoom = zoom;
            this.x = x;
            this.y = y;
            this.layarX = layarX;
            this.layarY = layarY;
        }
        String key() { return zoom + "/" + x + "/" + y; }
    }

    private static final class TileHasil {
        final Tile tile;
        final BufferedImage gambar;
        TileHasil(Tile tile, BufferedImage gambar) { this.tile = tile; this.gambar = gambar; }
    }

    private void batalkanTile() {
        if (pemuat != null) pemuat.cancel(true);
        pemuat = null;
    }

    private List<Tile> tileTampak() {
        List<Tile> hasil = new ArrayList<>();
        double left = tengahX-getWidth()/2.0, top = tengahY-getHeight()/2.0;
        int banyak = 1 << zoom;
        for (int y = (int)Math.floor(top/TILE); y*TILE < top+getHeight(); y++) {
            if (y < 0 || y >= banyak) continue;
            for (int x = (int)Math.floor(left/TILE); x*TILE < left+getWidth(); x++)
                hasil.add(new Tile(zoom, Math.floorMod(x,banyak), y,
                        (int)Math.round(x*TILE-left), (int)Math.round(y*TILE-top)));
        }
        return hasil;
    }

    private void muatTileTampak() {
        if (!aktif || !isShowing() || pusatFaskes == null) return;
        List<Tile> perlu = tileTampak();
        perlu.removeIf(tile -> cache.containsKey(tile.key()));
        if (perlu.isEmpty()) return;
        batalkanTile();
        tileGagal = false;
        pemuat = new SwingWorker<Void, TileHasil>() {
            @Override protected Void doInBackground() {
                for (Tile tile : perlu) {
                    if (isCancelled()) break;
                    try {
                        publish(new TileHasil(tile, SatuSehatRujukanIgdTile.muat(tile.zoom, tile.x, tile.y)));
                    } catch (Exception ex) {
                        publish(new TileHasil(tile, null));
                        break;
                    }
                }
                return null;
            }
            @Override protected void process(List<TileHasil> hasil) {
                if (this != pemuat) return;
                for (TileHasil item : hasil) {
                    if (item.gambar == null) tileGagal = true;
                    else cache.put(item.tile.key(), item.gambar);
                }
                repaint();
            }
        };
        pemuat.execute();
    }

    private Point posisiLayar(Point2D.Double lokasi) {
        Point2D.Double w = proyeksi(lokasi, zoom);
        return new Point((int)Math.round(w.x-tengahX+getWidth()/2.0),
                (int)Math.round(w.y-tengahY+getHeight()/2.0));
    }

    private String penandaPada(Point click) {
        String ketemu = "";
        double jarak = 15;
        for (Map.Entry<String, Point2D.Double> entry : lokasi.entrySet()) {
            Point p = posisiLayar(entry.getValue());
            double dekat = Point.distance(p.x, p.y-10, click.x, click.y);
            if (dekat < jarak) {
                ketemu = entry.getKey();
                jarak = dekat;
            }
        }
        return ketemu;
    }

    @Override public String getToolTipText(MouseEvent e) {
        String id = penandaPada(e.getPoint());
        return id.isEmpty() ? null : nama.get(id);
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            int w = getWidth(), h = getHeight();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.clip(new java.awt.geom.RoundRectangle2D.Double(0,0,w,h,17,17));
            g.setColor(new Color(231, 240, 251));
            g.fillRect(0, 0, w, h);
            if (pusatFaskes != null) {
                for (Tile tile : tileTampak()) {
                    BufferedImage png = cache.get(tile.key());
                    if (png != null) g.drawImage(png, tile.layarX, tile.layarY, null);
                }
                if (rute != null) gambarRute(g);
                if (asal != null) penanda(g, posisiLayar(asal), new Color(12,122,94));
                for (Map.Entry<String, Point2D.Double> p : lokasi.entrySet()) {
                    if (!p.getKey().equals(dipilih)) penanda(g, posisiLayar(p.getValue()), BIRU);
                }
                if (lokasi.get(dipilih) != null) {
                    Point tujuan = posisiLayar(lokasi.get(dipilih));
                    penanda(g, tujuan, new Color(173, 42, 64));
                    beriLabel(g, tujuan, nama.get(dipilih), w, h);
                }
            }
            if (pusatFaskes == null || tileGagal) {
                String pesan = pusatFaskes == null ? "Peta tersedia setelah koordinat faskes ditemukan." : "Peta dasar belum tersedia";
                g.setColor(new Color(248,251,255,237));
                int width = g.getFontMetrics().stringWidth(pesan);
                int bawah = tileGagal ? h - 36 : h / 2 - 4;
                g.fillRoundRect(Math.max(10,(w-width)/2)-7, bawah-18, width+14, 28, 9, 9);
                g.setColor(new Color(39, 69, 108));
                g.drawString(pesan, Math.max(10,(w-width)/2), bawah);
            }
            String atribusi = "© OpenStreetMap contributors";
            int lebar = g.getFontMetrics().stringWidth(atribusi);
            g.setColor(new Color(255, 255, 255, 234));
            g.fillRect(Math.max(0,w-lebar-14), h-22, lebar+14, 22);
            g.setColor(new Color(38, 63, 92));
            g.drawString(atribusi, Math.max(4,w-lebar-7), h-7);
        } finally {
            g.dispose();
        }
    }

    private void gambarRute(Graphics2D g) {
        Path2D jalur = new Path2D.Double();
        boolean awal = true;
        for (Point2D.Double koordinat : rute.jalur) {
            Point p = posisiLayar(koordinat);
            if (awal) { jalur.moveTo(p.x,p.y); awal = false; }
            else jalur.lineTo(p.x,p.y);
        }
        g.setStroke(new BasicStroke(8,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(Color.WHITE);
        g.draw(jalur);
        g.setStroke(new BasicStroke(5,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(new Color(8,115,101));
        g.draw(jalur);
        String metrik = String.format(new java.util.Locale("id","ID"), "Rute jalan  %.1f km  ·  ±%d menit",
                rute.meter/1000, Math.max(1,Math.round(rute.detik/60)));
        int lebar = g.getFontMetrics().stringWidth(metrik)+26;
        int x = Math.max(8,getWidth()-lebar-12);
        g.setColor(Color.WHITE);
        g.fillRoundRect(x,10,lebar,34,12,12);
        g.setColor(new Color(13,75,82));
        g.drawString(metrik,x+13,32);
    }

    private void beriLabel(Graphics2D g, Point p, String namaTujuan, int w, int h) {
        if (namaTujuan == null || p.x < 0 || p.x >= w || p.y < 0 || p.y >= h) return;
        String teks = namaTujuan.length()>34 ? namaTujuan.substring(0,33)+"…" : namaTujuan;
        int lebar = g.getFontMetrics().stringWidth(teks)+22;
        int x = Math.max(5,Math.min(w-lebar-5,p.x-lebar/2));
        int y = p.y>83 ? p.y-74 : p.y+8;
        g.setColor(Color.WHITE);
        g.fillRoundRect(x,y,lebar,36,9,9);
        g.setColor(new Color(24,50,72));
        g.drawString(teks,x+11,y+15);
        g.setColor(new Color(89,105,122));
        g.drawString("Tujuan",x+11,y+29);
    }

    private void penanda(Graphics2D g, Point p, Color warna) {
        Path2D pin = new Path2D.Double();
        pin.moveTo(p.x, p.y);
        pin.curveTo(p.x-21,p.y-14,p.x-11,p.y-31,p.x,p.y-31);
        pin.curveTo(p.x+11,p.y-31,p.x+21,p.y-14,p.x,p.y);
        g.setColor(warna);
        g.fill(pin);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1.7f));
        g.draw(pin);
        g.fillOval(p.x-4,p.y-24,8,8);
    }
}
