package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fungsi.koneksiDB;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.HierarchyBoundsAdapter;
import java.awt.event.HierarchyEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.Popup;
import javax.swing.PopupFactory;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumn;

final class BPJSRujukanSaranDiagnosa {
    private static final int MIN_KARAKTER = 2;
    private final JTextField field;
    private final BiConsumer<String, String> pilih;
    private final Runnable ubah;
    private final DefaultTableModel model;
    private final JTable tabel;
    private final JScrollPane daftar;
    private final Timer timer;
    private final Pencarian pencarian;
    private final String namaReferensi;
    private final boolean pakaiBatasTerlihat;
    private final JLabel pesanDalamForm;
    private JComponent isiDalamForm;

    @FunctionalInterface
    interface Pencarian {
        List<String[]> cari(String kata) throws Exception;
    }
    private String namaTerpilih = "";
    private boolean mengisi;
    private Popup popup;
    private SwingWorker<List<String[]>, Void> pekerja;

    BPJSRujukanSaranDiagnosa(JTextField field, BiConsumer<String, String> pilih, Runnable ubah) {
        this(field, pilih, ubah, "Kode", "Nama Diagnosis", "diagnosis", 240,
                BPJSRujukanSaranDiagnosa::cariMaster);
    }

    static BPJSRujukanSaranDiagnosa untukDiagnosaRawatJalan(JTextField field,
            BiConsumer<String, String> pilih, Runnable ubah) {
        return new BPJSRujukanSaranDiagnosa(field, pilih, ubah, "Kode ICD-10",
                "Nama Diagnosis", "diagnosis", 240, BPJSRujukanSaranDiagnosa::cariDiagnosaRawatJalan, true);
    }

    static BPJSRujukanSaranDiagnosa untukPoli(JTextField field, BiConsumer<String, String> pilih, Runnable ubah) {
        return new BPJSRujukanSaranDiagnosa(field, pilih, ubah, "Kode", "Nama Poli", "poli", 420,
                BPJSRujukanSaranDiagnosa::cariPoli);
    }

    BPJSRujukanSaranDiagnosa(JTextField field, BiConsumer<String, String> pilih, Runnable ubah,
            String kodeHeader, String namaHeader, String namaReferensi, int delay, Pencarian pencarian) {
        this(field, pilih, ubah, kodeHeader, namaHeader, namaReferensi, delay, pencarian, false);
    }

    BPJSRujukanSaranDiagnosa(JTextField field, BiConsumer<String, String> pilih, Runnable ubah,
            String kodeHeader, String namaHeader, String namaReferensi, int delay,
            Pencarian pencarian, boolean pakaiBatasTerlihat) {
        this(field, pilih, ubah, kodeHeader, namaHeader, namaReferensi, delay, pencarian,
                pakaiBatasTerlihat, false);
    }

    static BPJSRujukanSaranDiagnosa untukRujukanIgdRanap(JTextField field, BiConsumer<String, String> pilih,
            Runnable ubah, String kodeHeader, String namaHeader, String namaReferensi, Pencarian pencarian) {
        return new BPJSRujukanSaranDiagnosa(field, pilih, ubah, kodeHeader, namaHeader, namaReferensi,
                240, pencarian, true, true);
    }

    private BPJSRujukanSaranDiagnosa(JTextField field, BiConsumer<String, String> pilih, Runnable ubah,
            String kodeHeader, String namaHeader, String namaReferensi, int delay,
            Pencarian pencarian, boolean pakaiBatasTerlihat, boolean dalamForm) {
        this.field = field;
        this.pakaiBatasTerlihat = pakaiBatasTerlihat;
        this.pilih = pilih;
        this.ubah = ubah;
        this.pencarian = pencarian;
        this.namaReferensi = namaReferensi;
        pesanDalamForm = dalamForm ? buatPesanDalamForm(field) : null;
        model = new DefaultTableModel(new String[]{kodeHeader, namaHeader}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        tabel = new JTable(model);
        daftar = new JScrollPane(tabel);
        timer = new Timer(delay, e -> cari());
        field.setToolTipText(petunjuk());
        tataDaftar();
        tabel.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event)) pilihBaris(tabel.rowAtPoint(event.getPoint()));
            }
        });
        timer.setRepeats(false);
        field.getDocument().addDocumentListener(BPJSRujukanInput.onChange(() -> {
            if (!mengisi) {
                tutup();
                ubah.run();
                jadwalkan();
            }
        }));
        field.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { jadwalkan(); }
            @Override public void focusLost(FocusEvent event) { tutup(); }
        });
        field.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !field.isShowing()) tutup();
        });
        field.addHierarchyBoundsListener(new HierarchyBoundsAdapter() {
            @Override public void ancestorMoved(HierarchyEvent event) {
                perbaruiLetakDaftar();
            }

            @Override public void ancestorResized(HierarchyEvent event) {
                perbaruiLetakDaftar();
            }
        });
        field.addPropertyChangeListener("editable", event -> {
            if (!field.isEditable()) tutup();
        });
        if (dalamForm) {
            field.addPropertyChangeListener("enabled", event -> {
                if (!field.isEnabled()) tutup();
            });
        }
        ikatTombol(KeyEvent.VK_DOWN, "diagnosa-berikutnya", () -> pindah(1));
        ikatTombol(KeyEvent.VK_UP, "diagnosa-sebelumnya", () -> pindah(-1));
        ikatTombol(KeyEvent.VK_ENTER, "diagnosa-pilih", () -> {
            if (daftarTerbuka()) pilihBaris(tabel.getSelectedRow());
        });
        ikatTombol(KeyEvent.VK_ESCAPE, "diagnosa-batal", this::batalkanInput);
    }

    private void tataDaftar() {
        tabel.setFocusable(false);
        tabel.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        tabel.setRowHeight(26);
        tabel.setIntercellSpacing(new Dimension(0, 1));
        tabel.setShowVerticalLines(false);
        tabel.setShowHorizontalLines(true);
        tabel.setGridColor(new Color(237, 242, 247));
        tabel.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabel.setBackground(Color.WHITE);
        tabel.setForeground(new Color(30, 41, 59));
        tabel.setFont(field.getFont());
        tabel.setSelectionBackground(new Color(219, 234, 254));
        tabel.setSelectionForeground(new Color(30, 64, 175));
        tabel.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            {
                putClientProperty("html.disable", Boolean.TRUE);
            }

            @Override public Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, false, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 7, 0, 7));
                setToolTipText(column == 1 ? getText() : null);
                return this;
            }
        });

        JTableHeader header = tabel.getTableHeader();
        header.setFocusable(false);
        header.setReorderingAllowed(false);
        header.setResizingAllowed(false);
        header.setPreferredSize(new Dimension(0, 25));
        header.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(table, value, false, false, row, column);
                setFont(new Font("Segoe UI Semibold", Font.PLAIN, table.getFont().getSize()));
                setBackground(new Color(241, 245, 249));
                setForeground(new Color(51, 65, 85));
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(226, 232, 240)),
                        BorderFactory.createEmptyBorder(0, 7, 0, 7)));
                return this;
            }
        });

        daftar.setFocusable(false);
        daftar.setBackground(Color.WHITE);
        daftar.getViewport().setOpaque(false);
        daftar.getVerticalScrollBar().setFocusable(false);
        daftar.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        BPJSRujukanInput.bingkai(daftar, 4, 4, 4, 4);
    }

    private int sesuaikanLebarKode() {
        TableColumn kode = tabel.getColumnModel().getColumn(0);
        JTableHeader header = tabel.getTableHeader();
        Component judul = header.getDefaultRenderer().getTableCellRendererComponent(
                tabel, kode.getHeaderValue(), false, false, -1, 0);
        int lebar = judul.getPreferredSize().width;
        for (int row = 0; row < tabel.getRowCount(); row++) {
            Component sel = tabel.prepareRenderer(tabel.getCellRenderer(row, 0), row, 0);
            lebar = Math.max(lebar, sel.getPreferredSize().width);
        }
        kode.setMinWidth(0);
        kode.setMaxWidth(lebar);
        kode.setMinWidth(lebar);
        kode.setPreferredWidth(lebar);
        return lebar;
    }

    private void ikatTombol(int key, String action, Runnable callback) {
        KeyStroke tombol = KeyStroke.getKeyStroke(key, 0);
        Object sebelumnya = field.getInputMap().get(tombol);
        field.getInputMap().put(tombol, action);
        field.getActionMap().put(action, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                if (sedangDiketik() || daftarTerbuka()) {
                    callback.run();
                } else if (sebelumnya != null && field.getActionMap().get(sebelumnya) != null) {
                    field.getActionMap().get(sebelumnya).actionPerformed(event);
                }
            }
        });
    }

    boolean sedangDiketik() {
        return !namaTerpilih.equals(field.getText());
    }

    void batalkanInput() {
        if (sedangDiketik()) {
            tampilkanPilihan(namaTerpilih);
            ubah.run();
        }
    }

    void tampilkanPilihan(String nama) {
        tutup();
        namaTerpilih = nama == null ? "" : nama;
        mengisi = true;
        try {
            field.setText(namaTerpilih);
        } finally {
            mengisi = false;
        }
    }

    private void jadwalkan() {
        if (field.isEnabled() && field.isEditable() && field.isFocusOwner() && sedangDiketik()
                && field.getText().trim().length() >= MIN_KARAKTER) timer.restart();
    }

    private void cari() {
        String kata = field.getText().trim();
        if (pesanDalamForm != null) tampilkanPesan("Mencari " + namaReferensi + "…");
        pekerja = new SwingWorker<List<String[]>, Void>() {
            @Override protected List<String[]> doInBackground() throws Exception {
                return pencarian.cari(kata);
            }

            @Override protected void done() {
                if (pekerja != this || isCancelled()) return;
                pekerja = null;
                if (!field.isShowing() || !field.isFocusOwner() || !field.isEnabled() || !field.isEditable()
                        || !kata.equals(field.getText().trim())) return;
                try {
                    for (String[] row : get()) model.addRow(row);
                    if (model.getRowCount() == 0) {
                        String pesan = "Tidak ada " + namaReferensi + " yang sesuai.";
                        field.setToolTipText(pesan);
                        tampilkanPesan(pesan);
                    } else {
                        field.setToolTipText(petunjuk());
                        tabel.setRowSelectionInterval(0, 0);
                        tampilkan();
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    String pesan = "Referensi " + namaReferensi + " belum dapat dibaca.";
                    field.setToolTipText(pesan + (pesanDalamForm == null
                            ? " Coba lagi atau gunakan tombol pencarian." : " Coba ketik ulang."));
                    tampilkanPesan(pesan);
                }
            }
        };
        pekerja.execute();
    }

    private String petunjuk() {
        return "Ketik minimal dua karakter kode atau nama " + namaReferensi + ", lalu pilih dari daftar.";
    }

    private static List<String[]> cariDiagnosaRawatJalan(String kata) throws Exception {
        SQLException kendalaMaster = null;
        try {
            List<String[]> lokal = cariMaster(kata);
            if (!lokal.isEmpty()) return lokal;
        } catch (SQLException ex) {
            kendalaMaster = ex;
        }

        // Form referensi diagnosis menggunakan katalog VClaim yang sama.
        try {
            return cariReferensiVClaim(kata, "diagnosa", "diagnosis");
        } catch (Exception ex) {
            if (kendalaMaster != null) ex.addSuppressed(kendalaMaster);
            throw ex;
        }
    }

    private static List<String[]> cariPoli(String kata) throws Exception {
        return cariReferensiVClaim(kata, "poli", "poli");
    }

    private static List<String[]> cariReferensiVClaim(String kata, String jenis, String namaReferensi)
            throws Exception {
        String base = koneksiDB.URLAPIBPJS().trim().replaceFirst("/+$", "");
        String path = URLEncoder.encode(kata, StandardCharsets.UTF_8).replace("+", "%20");
        HttpURLConnection connection = (HttpURLConnection)
                URI.create(base + "/referensi/" + jenis + "/" + path).toURL().openConnection();
        try {
            ApiBPJS api = new ApiBPJS();
            String utc = String.valueOf(api.GetUTCdatetimeAsString());
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("X-Cons-ID", koneksiDB.CONSIDAPIBPJS());
            connection.setRequestProperty("X-Timestamp", utc);
            connection.setRequestProperty("X-Signature", api.getHmac(utc));
            connection.setRequestProperty("user_key", koneksiDB.USERKEYAPIBPJS());
            try (InputStream response = connection.getInputStream()) {
                ObjectMapper mapper = new ObjectMapper();
                JsonNode result = mapper.readTree(response.readNBytes(256 * 1024));
                if (result == null) throw new IOException("Referensi " + namaReferensi + " kosong.");
                JsonNode meta = result.path("metaData");
                if (!"200".equals(meta.path("code").asText())) {
                    String message = meta.path("message").asText().toLowerCase(java.util.Locale.ROOT);
                    if (message.contains("tidak ditemukan") || message.contains("tidak ada data")) return List.of();
                    throw new IOException("Referensi " + namaReferensi + " BPJS menolak pencarian.");
                }
                JsonNode data = result.path("response");
                if (data.isTextual()) data = mapper.readTree(api.Decrypt(data.asText(), utc));
                return bacaReferensi(data, jenis, namaReferensi);
            }
        } finally {
            connection.disconnect();
        }
    }

    static List<String[]> bacaPoli(JsonNode data) throws IOException {
        return bacaReferensi(data, "poli", "poli");
    }

    private static List<String[]> bacaReferensi(JsonNode data, String jenis, String namaReferensi) throws IOException {
        if (data == null || !data.path(jenis).isArray()) {
            throw new IOException("Format referensi " + namaReferensi + " BPJS tidak valid.");
        }
        List<String[]> hasil = new ArrayList<>();
        java.util.Set<String> kodeTerlihat = new java.util.HashSet<>();
        for (JsonNode item : data.path(jenis)) {
            String kode = item.path("kode").asText().trim();
            String nama = item.path("nama").asText().trim();
            if (!kode.isEmpty() && !nama.isEmpty() && kodeTerlihat.add(kode)) {
                hasil.add(new String[]{kode, nama});
                if (hasil.size() >= 24) break;
            }
        }
        return hasil;
    }

    private static List<String[]> cariMaster(String kata) throws SQLException {
        String awalan = kata.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        String sql = "select kd_penyakit,nm_penyakit from penyakit "
                + "where (kd_penyakit like ? escape '!' or nm_penyakit like ? escape '!') "
                + "and nm_penyakit is not null and nm_penyakit <> '' "
                + "order by case when kd_penyakit like ? escape '!' then 0 "
                + "when nm_penyakit like ? escape '!' then 1 else 2 end, kd_penyakit limit 24";
        List<String[]> hasil = new ArrayList<>();
        try (Connection db = koneksiDB.condbTransaksi();
                PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setString(1, awalan);
            ps.setString(2, "%" + awalan);
            ps.setString(3, awalan);
            ps.setString(4, awalan);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) hasil.add(new String[]{rs.getString(1), rs.getString(2)});
            }
        }
        return hasil;
    }

    private static JLabel buatPesanDalamForm(JTextField field) {
        JLabel label = new JLabel();
        label.setFont(field.getFont());
        label.setForeground(new Color(51, 65, 85));
        label.setBackground(Color.WHITE);
        label.setOpaque(true);
        BPJSRujukanInput.bingkai(label, 6, 8, 6, 8);
        return label;
    }

    private boolean daftarTerbuka() {
        return popup != null || isiDalamForm == daftar;
    }

    private void perbaruiLetakDaftar() {
        if (daftarTerbuka()) {
            sembunyikan();
            tampilkan();
        } else if (isiDalamForm != null && isiDalamForm == pesanDalamForm) {
            tampilkanPesan(pesanDalamForm.getText());
        }
    }

    private void tampilkanPesan(String pesan) {
        if (pesanDalamForm == null) return;
        pesanDalamForm.setText(pesan);
        Dimension ukuran = pesanDalamForm.getPreferredSize();
        tampilkanDalamForm(pesanDalamForm, ukuran.width, ukuran.height, ukuran.height);
    }

    private void tampilkanDalamForm(JComponent isi, int lebar, int tinggi, int minimum) {
        sembunyikan();
        if (!field.isShowing() || !field.isFocusOwner()) return;
        JRootPane root = SwingUtilities.getRootPane(field);
        Rectangle terlihat = field.getVisibleRect();
        if (root == null || terlihat.isEmpty()) return;
        JLayeredPane layer = root.getLayeredPane();
        Rectangle input = SwingUtilities.convertRectangle(field, terlihat, layer);
        Rectangle target = posisiDalamForm(input, layer.getSize(), Math.max(field.getWidth(), lebar), tinggi, minimum);
        if (target.isEmpty()) return;
        isi.setBounds(target);
        layer.add(isi, JLayeredPane.POPUP_LAYER, 0);
        isiDalamForm = isi;
        isi.revalidate();
        layer.repaint(target);
    }

    static Rectangle posisiDalamForm(Rectangle input, Dimension lapisan, int lebar, int tinggi, int minimum) {
        int bawahInput = input.y + input.height;
        int ruangBawah = lapisan.height - bawahInput;
        boolean diBawah = ruangBawah >= minimum;
        int tinggiTampil = Math.min(tinggi, diBawah ? ruangBawah : input.y);
        if (tinggiTampil < minimum || lapisan.width <= 0) return new Rectangle();
        int lebarTampil = Math.min(lebar, lapisan.width);
        int x = Math.max(0, Math.min(input.x, lapisan.width - lebarTampil));
        int y = diBawah ? bawahInput : input.y - tinggiTampil;
        return new Rectangle(x, y, lebarTampil, tinggiTampil);
    }

    private void tampilkan() {
        if (!field.isShowing() || !field.isFocusOwner()) return;
        Rectangle terlihat = field.getVisibleRect();
        if (terlihat.isEmpty()) return;
        int tinggi = field.getHeight();
        if (!pakaiBatasTerlihat && !terlihat.contains(0, tinggi - 1)) return;

        int barisTerlihat = Math.min(7, model.getRowCount());
        int lebarKode = sesuaikanLebarKode();
        Insets insets = daftar.getInsets();
        int lebarMinimum = lebarKode + 90 + insets.left + insets.right;
        if (model.getRowCount() > barisTerlihat) {
            lebarMinimum += daftar.getVerticalScrollBar().getPreferredSize().width;
        }
        int tinggiJudul = tabel.getTableHeader().getPreferredSize().height + insets.top + insets.bottom;
        if (pesanDalamForm != null) {
            tampilkanDalamForm(daftar, Math.max(320, lebarMinimum),
                    tinggiJudul + barisTerlihat * tabel.getRowHeight(),
                    tinggiJudul + tabel.getRowHeight());
            return;
        }
        Point lokasi = field.getLocationOnScreen();
        int bawahInput = pakaiBatasTerlihat ? terlihat.y + terlihat.height : tinggi;
        Rectangle target = new Rectangle(lokasi.x, lokasi.y + bawahInput, Math.max(field.getWidth(), lebarMinimum),
                tinggiJudul + barisTerlihat * tabel.getRowHeight());
        if (pakaiBatasTerlihat && field.getGraphicsConfiguration() != null) {
            java.awt.GraphicsConfiguration monitor = field.getGraphicsConfiguration();
            Rectangle area = monitor.getBounds();
            Insets panelSistem = field.getToolkit().getScreenInsets(monitor);
            area = new Rectangle(area.x + panelSistem.left, area.y + panelSistem.top,
                    area.width - panelSistem.left - panelSistem.right,
                    area.height - panelSistem.top - panelSistem.bottom);
            terlihat.translate(lokasi.x, lokasi.y);
            target = posisiPopup(terlihat, area, target.width, target.height,
                    tinggiJudul + tabel.getRowHeight());
            if (target.isEmpty()) return;
        }
        daftar.setPreferredSize(target.getSize());
        popup = PopupFactory.getSharedInstance().getPopup(field, daftar, target.x, target.y);
        popup.show();
    }

    static Rectangle posisiPopup(Rectangle inputTerlihat, Rectangle monitor,
            int lebar, int tinggi, int tinggiMinimum) {
        int bawahInput = inputTerlihat.y + inputTerlihat.height;
        int ruangBawah = monitor.y + monitor.height - bawahInput;
        int ruangAtas = inputTerlihat.y - monitor.y;
        boolean diBawah = ruangBawah >= tinggi || ruangBawah >= ruangAtas;
        int tinggiTampil = Math.min(tinggi, diBawah ? ruangBawah : ruangAtas);
        if (tinggiTampil < tinggiMinimum) return new Rectangle();
        int lebarTampil = Math.min(lebar, monitor.width);
        int x = Math.max(monitor.x, Math.min(inputTerlihat.x, monitor.x + monitor.width - lebarTampil));
        int y = diBawah ? bawahInput : inputTerlihat.y - tinggiTampil;
        return new Rectangle(x, y, lebarTampil, tinggiTampil);
    }

    private void pindah(int arah) {
        if (!daftarTerbuka()) return;
        int posisi = Math.max(0, Math.min(model.getRowCount() - 1, tabel.getSelectedRow() + arah));
        tabel.setRowSelectionInterval(posisi, posisi);
        tabel.scrollRectToVisible(tabel.getCellRect(posisi, 0, true));
    }

    private void pilihBaris(int row) {
        if (row >= 0 && row < model.getRowCount()) {
            pilih.accept(model.getValueAt(row, 0).toString(), model.getValueAt(row, 1).toString());
        }
    }

    private void sembunyikan() {
        if (isiDalamForm != null) {
            JComponent isi = isiDalamForm;
            isiDalamForm = null;
            if (isi.getParent() instanceof JLayeredPane) {
                JLayeredPane lapisan = (JLayeredPane) isi.getParent();
                Rectangle daerah = isi.getBounds();
                lapisan.remove(isi);
                lapisan.repaint(daerah);
            }
        }
        if (popup != null) {
            popup.hide();
            popup = null;
        }
    }

    private void tutup() {
        timer.stop();
        if (pekerja != null) {
            pekerja.cancel(true);
            pekerja = null;
        }
        sembunyikan();
        model.setRowCount(0);
    }
}
