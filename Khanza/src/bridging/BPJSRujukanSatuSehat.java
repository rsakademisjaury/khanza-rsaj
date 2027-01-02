/*
 * BPJSRujukanSatuSehat.java
 *
 * Form Rujukan Keluar terintegrasi BPJS + Satu Sehat (Sisrute).
 * Dipanggil dari BPJSDataSEP setelah user memilih SEP rawat jalan.
 *
 * PATCH CETAK SEP V12 - 09 September 2026
 * - transaksi atomik untuk snapshot dan tiga tabel bridging
 * - composite key no_rujukan + link_id untuk banyak kriteria
 * - preview modern serta tombol Cetak SEP Rujukan
 * - tabel penyimpanan lokal dibuat/dimigrasikan otomatis sebelum kirim
 * - PATCH ALUR KRITERIA V13 - 09 September 2026
 * - sinkronisasi satu-dari-tiga kriteria dapat dinonaktifkan oleh user
 * - pendekatan rujukan > kriteria otomatis > Cari Faskes > Kirim Rujukan
 *
 * Flow:
 *   1. setDataSEP(...) dipanggil parent → form auto-isi data
 *   2. Kriteria BPJS dimuat ketika pendekatan dan data rujukan siap
 *      → POST /Rujukan/GetKriteriaRujukan
 *      → Tabel kriteria muncul, user isi jawaban (boolean/text)
 *   3. User klik [Cari Faskes] → POST /Sisrute/GetFaskesRujukan
 *      → Tabel faskes muncul, user pilih satu RS tujuan
 *   4. User klik [Kirim Rujukan] → POST /Sisrute/postKunjungan
 *      → Simpan ke tabel bridging lama + snapshot lengkap form:
 *         - bridging_rujukan_bpjs       (existing)
 *         - bridging_rujukan_satusehat  (BARU)
 *         - bridging_kriteria_rujukan_satusehat (BARU)
 *         - bridging_rujukan_satusehat_form (snapshot pemulihan form)
 *
 * @author SIMRS Khanza Bridging Sisrute
 */

package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fungsi.WarnaTable;
import fungsi.akses;
import fungsi.koneksiDB;
import fungsi.sekuel;
import fungsi.validasi;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.WindowEvent;
import java.awt.event.WindowListener;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Date;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;
import fungsi.ToastMessage;

import javax.swing.*;
import javax.swing.ListSelectionModel;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.util.Set;
import java.util.LinkedHashSet;


 import java.awt.Frame;


public final class BPJSRujukanSatuSehat extends javax.swing.JDialog {

    // ===== Helper Khanza =====
    private final sekuel Sequel = new sekuel();
    private final validasi Valid = new validasi();
    private final Connection koneksi = koneksiDB.condb();
    private final ObjectMapper mapper = new ObjectMapper();
    private PreparedStatement ps;
    private ResultSet rs;   
    // ===== Service =====
    private final SisruteService sisrute = new SisruteService(this::catatTransaksiRujukan);

    // ===== State data dari parent (BPJSDataSEP) =====
    private String noSep = "";
    private String noRawat = "";
    private String noRm = "";
    private String namaPasien = "";
    private String kdPenyakit = "";        // ICD-10 (mis. I10)
    private String nmPenyakit = "";
    private String kdPoliBpjs = "";        // kode poli/spesialis BPJS (mis. INT)
    private String nmPoli = "";
    private String kdDokterRs = "";        // kd_dokter Khanza
    private String user = "";

    // ===== State data Satu Sehat =====
    private String kodeFaskesSatuSehat = "";  // dari koneksiDB.IDSATUSEHAT()
    private String idPasienSatuSehat = "";    // IHS pasien
    private String kdDokterSatuSehat = "";    // IHS dokter (dari mapping)
    private String encounterRef = "";         // dari satu_sehat_encounter
    private String kodeSpesialis = "";        // dari maping_poli_bpjs

    // ===== State faskes tujuan terpilih =====
    private String selectedKdppkTujuan = "";
    private String selectedNmppkTujuan = "";
    private String selectedKdppkSatuSehatTujuan = "";

    // ===== State rujukan aktif yang sudah diterbitkan =====
    // Snapshot disimpan terpisah dari tabel bridging lama agar seluruh isi form
    // dapat dipulihkan tanpa mengubah kontrak tabel/modul Khanza yang sudah ada.
    private static final String SNAPSHOT_TABLE =
            "bridging_rujukan_satusehat_form";
    private String activeServiceRequestId = "";
    private boolean referralPersisted = false;
    private String lastLocalSaveError = "";
    private boolean restoringReferralSnapshot = false;
    private boolean snapshotTableWarningShown = false;

    // ===== State diagnosa & poli RUJUKAN (boleh beda dari diagnosa kunjungan) =====
    private String kdPenyakitRujuk = "";   // ICD-10 untuk rujukan (default = kdPenyakit kunjungan)
    private String nmPenyakitRujuk = "";
    private BPJSRujukanSaranDiagnosa saranDiagnosa;
    private BPJSRujukanSaranDiagnosa saranPoli;
    private String kdPoliRujuk = "";       // kode poli BPJS untuk rujukan (default = kdPoliBpjs kunjungan)
    private String nmPoliRujuk = "";

    private enum PendekatanRujukan {
        PILIH("Pilih pendekatan…"), TERAPI("Terapi/Pengobatan"),
        TINDAKAN("Tindakan Medis"), DIAGNOSIS("Upaya Diagnosis");

        private final String nama;

        PendekatanRujukan(String nama) {
            this.nama = nama;
        }

        @Override public String toString() {
            return nama;
        }
    }

    private final widget.ComboBox pendekatanRujukan = new widget.ComboBox();
    private final widget.TextBox kodeTindakanRujuk = new widget.TextBox();
    private BPJSRujukanSaranDiagnosa saranTindakanRujuk;
    private String kodeTindakanTerkonfirmasi = "";
    private volatile Map<String, BPJSReferensiRujukanKompetensi.Referensi> prosedurKompetensi = Collections.emptyMap();
    private boolean prosedurDariBpjs;
    private boolean memuatProsedur;
    private int versiProsedur;
    private int versiKelompok;
    private int versiSubspesialis;
    private String kodeStrataKompetensi = "";
    private boolean memuatPilihanSpesialis;
    private final widget.Button kosongkanTindakanRujuk = new widget.Button();
    private JPanel barisTindakanRujuk;
    private final widget.ComboBox kelompokLayanan = new widget.ComboBox();
    private final widget.ComboBox spesialisKompetensi = new widget.ComboBox();
    private final widget.ComboBox subspesialisKompetensi = new widget.ComboBox();
    private final widget.TextBox strataLayanan = new widget.TextBox();
    private final widget.Button cekStrataLayanan = new widget.Button();
    private final javax.swing.Timer jadwalCekStrata = new javax.swing.Timer(350, e -> {
        if (this.tblKriteria != null && !this.tblKriteria.isEditing()) doCekStrataLayanan(false);
    });
    private int versiReferensiKompetensi;
    private final java.util.Map<String, String> idFaskesRujukan = new java.util.HashMap<>();
    private final java.util.Map<String, JsonNode> detailFaskesRujukan = new java.util.HashMap<>();
    private int idKelompokLayanan;
    private String idKriteriaRujukan = "";
    private final javax.swing.Timer jadwalKriteria = new javax.swing.Timer(250, e -> muatKriteria(false));
    private List<String> permintaanKriteriaTerakhir = java.util.Collections.emptyList();
    private int versiKriteria;
    private boolean memuatKriteria;
    private String nomorRujukanDiubah = "";
    private List<String> pencarianKompetensi = java.util.Collections.emptyList();
    private boolean memuatKelompok;
    private boolean memuatStrata;

    // ===== Popup picker BPJS (reuse existing popup) =====
    private final BPJSCekReferensiPenyakit popupPenyakit = new BPJSCekReferensiPenyakit(null, true);
    private final BPJSCekReferensiPoli     popupPoli     = new BPJSCekReferensiPoli(null, true);

    private boolean menyiapkanIdentitas;

    // ===== Tabel models =====
    private final DefaultTableModel modelKriteria;
    private final DefaultTableModel modelFaskes;

    private Map<String, BPJSRujukanJejaringRalan.Wilayah> provinsiJejaring = Collections.emptyMap();
    private Map<String, BPJSRujukanJejaringRalan.Wilayah> kabupatenJejaring = Collections.emptyMap();
    private String kodeProvinsiPilihan = "";
    private final JComboBox<BPJSRujukanJejaringRalan.Wilayah> cbKabupatenUi = new JComboBox<>();
    private boolean memasangWilayah;
    private BPJSRujukanTahapRalan tahapRalan;
    private final JLabel ringkasJenis = new JLabel();
    private final JLabel ringkasWilayah = new JLabel();
    private final JLabel ringkasTanggal = new JLabel();
    private final JTextArea reviewPasien = bidangRingkasan();
    private final JTextArea reviewRujukan = bidangRingkasan();
    private final JTextArea reviewKlinis = bidangRingkasan();
    private final JTextArea reviewCatatan = bidangRingkasan();
    private final JLabel statusResume = new JLabel("Belum diperiksa");
    private final JLabel statusLampiran = new JLabel("Belum diperiksa");
    private final JButton periksaResume = new JButton("Periksa Status Resume");
    private List<String> konteksResume = Collections.emptyList();
    private int versiResume;

     public static int posisiTinggi = 0;
    
     // ===== State data dari parent (BPJSDataSEP) =====
    private String noRujukanBPJS = "";
    private String noRujukanSatusehat = "";

    // ===== Riwayat respons API selama form masih dibuka (read-only) =====
    private static final class ApiResponseEntry {
        private final String source;
        private final String time;
        private final String json;
        private final boolean error;

        ApiResponseEntry(String source, String time, String json, boolean error) {
            this.source = source;
            this.time = time;
            this.json = json;
            this.error = error;
        }
    }

    private final java.util.List<ApiResponseEntry> apiResponseHistory =
            new java.util.ArrayList<>();
    private String lastApiResponseJson = "";
    private String lastApiResponseSource = "Belum ada respon API";
    private String lastApiResponseTime = "";
    private boolean lastApiResponseError = false;
    private String lastProcessStatusMessage = "Form siap digunakan.";
    private boolean lastProcessStatusError = false;

    // Label ringkas pada header panel tabel (UI saja, tidak ikut payload/API).
    private javax.swing.JLabel lblJumlahKriteriaUi;
    private javax.swing.JLabel lblJumlahFaskesUi;
    private javax.swing.JTextField txtCariFaskesUi;
    private javax.swing.table.TableRowSorter<DefaultTableModel> sorterFaskesUi;
    private KartuRujukan kartuKriteria;
    private KartuRujukan kartuFaskes;
    private javax.swing.JButton btnCopyNoRujukanBpjsUi;
    private javax.swing.JButton btnCopyNoRujukanSatuSehatUi;
    private final widget.Button btnPulihkanRujukanUi = new widget.Button();
    private final widget.Button btnCetakSuratRujukanUi = new widget.Button();
    private final widget.Button btnCetakSepRujukanUi = new widget.Button();
    private static final int TOAST_INFO = Integer.MIN_VALUE;
    private boolean syncingCriteriaAnswers = false;

    /** Satu catatan panggilan API selama proses pemulihan rujukan lama. */
    private static final class RecoveryApiLog {
        private final String source;
        private final String time;
        private final JsonNode response;

        RecoveryApiLog(String source, JsonNode response) {
            this.source = source;
            this.time = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss")
                    .format(new java.util.Date());
            this.response = response;
        }
    }

    /** Kandidat rujukan BPJS yang ditemukan melalui riwayat peserta. */
    private static final class RecoveryReferralCandidate {
        private String noRujukan = "";
        private String tglRujukan = "";
        private String kodeDiagnosa = "";
        private String namaDiagnosa = "";
        private String kodePoli = "";
        private String namaPoli = "";
        private String kodePerujuk = "";
        private String namaPerujuk = "";
    }

    /**
     * Hasil gabungan data lokal, BPJS VClaim, dan SATUSEHAT. Tidak ada data
     * yang langsung diterapkan ke form sebelum pengguna menekan Simpan.
     */
    private static final class ReferralRecoveryResult {
        private String noSep = "";
        private String noRujukanBpjs = "";
        private String noRujukanSatuSehat = "";
        private String serviceRequestId = "";
        private String noKartuPeserta = "";
        private String namaPasienBpjs = "";
        private String kodeFaskesAsalSatuSehat = "";
        private String idPasienSatuSehat = "";
        private String kdppkSatuSehatTujuan = "";
        private String kodePpkTujuan = "";
        private String namaFaskesTujuan = "";
        private String kdDokterSatuSehat = "";
        private String encounterReference = "";
        private String patientInstruction = "";
        private String keteranganRujukan = "";
        private String tglRujukan = "";
        private String tglRencanaKunjungan = "";
        private String jenisPelayanan = "";
        private String tipeRujukan = "";
        private String catatan = "";
        private String kodeDiagnosa = "";
        private String namaDiagnosa = "";
        private String kodePoli = "";
        private String namaPoli = "";
        private boolean foundFromLocal;
        private boolean foundFromBpjs;
        private boolean foundFromSatuSehat;
        private boolean verifiedBpjsNumber;
        private boolean verifiedSatuSehatNumber;
        private final java.util.List<String> notices =
                new java.util.ArrayList<>();
        private final java.util.List<RecoveryApiLog> apiLogs =
                new java.util.ArrayList<>();
        private final java.util.List<Object[]> criteriaRows =
                new java.util.ArrayList<>();
    }

    // Toast dibuat lokal agar perubahan tampilan tidak memengaruhi form Khanza lain.
    private static final java.util.List<javax.swing.JWindow> ACTIVE_RUJUKAN_TOASTS =
            new java.util.ArrayList<>();

    // Backdrop blur khusus form ini. Glass pane lama selalu dikembalikan saat
    // popup ditutup agar tidak memengaruhi komponen maupun form Khanza lain.
    private java.awt.Component previousMainGlassPane;
    private boolean previousMainGlassPaneVisible;
    private boolean mainFormBlurActive;
    private static final int POPUP_CORNER_RADIUS = 20;
    
    public BPJSRujukanSatuSehat(java.awt.Frame parent, boolean modal) {
        super(parent, modal);

        // Init table models
        modelKriteria = new DefaultTableModel(null, new Object[]{
                "linkId", "Pertanyaan Kriteria", "Tipe", "Jawaban (YA/TIDAK atau teks)"
        }) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return c == 3 && pendekatanKriteria(tableValue(this, r, 1),
                        tableValue(this, r, 2)) == PendekatanRujukan.PILIH;
            }
        };

        modelFaskes = new DefaultTableModel(null, new Object[]{
                "Pilih", "Kode SatuSehat", "Kode PPK", "Nama RS", "Kelas","Strata",
                "Kab/Kota", "Jarak (m)","Kapasitas", "% Beban", "Jadwal"
        }) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return c == 0;
            }

            @Override
            public Class<?> getColumnClass(int col) {
                return col == 0 ? Boolean.class : String.class;
            }
        };

        initComponents();
        setupKomponenTambahan();
       
     
        setSize(1100, 720);
        setLocationRelativeTo(parent);

        // Ambil user yang login
        try {
            user = akses.getkode().replace(" ", "").substring(0, 9);
        } catch (Exception e) {
            user = akses.getkode();
        }

        // Ambil kode faskes Satu Sehat
        try {
            kodeFaskesSatuSehat = koneksiDB.IDSATUSEHAT();
        } catch (Exception e) {
            System.out.println("Gagal ambil IDSATUSEHAT : " + e);
        }

        // Setup window listener popup picker - copy data ke field saat dialog ditutup
        setupPopupListeners();
    }

    @Override public void setVisible(boolean visible) {
        if (visible && !isVisible()) {
            isiAreaMonitor();
            SwingUtilities.invokeLater(() -> {
                jadwalkanCekStrata();
                jadwalkanKriteria();
                siapkanIdentitasRujukan(false);
                if (tahapRalan.aktif() == BPJSRujukanTahapRalan.PASIEN) {
                    tPasien.requestFocusInWindow();
                }
            });
        }
        super.setVisible(visible);
    }

    private void isiAreaMonitor() {
        Window asal = getOwner();
        if (asal == null || !asal.isShowing()) {
            asal = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        }
        GraphicsConfiguration monitor = asal == null
                ? getGraphicsConfiguration() : asal.getGraphicsConfiguration();
        if (monitor == null) return;
        setBounds(areaKerjaMonitor(monitor.getBounds(), Toolkit.getDefaultToolkit().getScreenInsets(monitor)));
    }

    private static Rectangle areaKerjaMonitor(Rectangle bounds, Insets insets) {
        return new Rectangle(bounds.x + insets.left, bounds.y + insets.top,
                bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom);
    }

    /**
     * Setup callback saat user pilih item di popup BPJSCekReferensiPenyakit & Poli.
     * Pattern reuse dari BPJSRujukanKeluar existing.
     */
    private void setupPopupListeners() {
        popupPenyakit.addWindowListener(new WindowListener() {
            @Override public void windowOpened(WindowEvent e) {}
            @Override public void windowClosing(WindowEvent e) {}
            @Override public void windowClosed(WindowEvent e) {
                pilihDiagnosaDariPopup();
            }
            @Override public void windowIconified(WindowEvent e) {}
            @Override public void windowDeiconified(WindowEvent e) {}
            @Override public void windowActivated(WindowEvent e) {}
            @Override public void windowDeactivated(WindowEvent e) {}
        });

        popupPoli.addWindowListener(new WindowListener() {
            @Override public void windowOpened(WindowEvent e) {}
            @Override public void windowClosing(WindowEvent e) {}
            @Override public void windowClosed(WindowEvent e) {
                pilihPoliDariPopup();
            }
            @Override public void windowIconified(WindowEvent e) {}
            @Override public void windowDeiconified(WindowEvent e) {}
            @Override public void windowActivated(WindowEvent e) {}
            @Override public void windowDeactivated(WindowEvent e) {}
        });

        setupPopupAutoCloseListeners();
    }

    /**
     * Mempermudah user memilih data dari popup referensi:
     * - klik baris lalu tekan SPACE = popup menutup dan data terisi
     * - double click baris = popup menutup dan data terisi
     *
     * Data tetap diambil oleh method pilihDiagnosaDariPopup()/pilihPoliDariPopup(),
     * sehingga tidak mengubah flow lama yang sebelumnya memakai windowClosed.
     */
    private void setupPopupAutoCloseListeners() {
        try {
            popupPenyakit.getTable().addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (e.getClickCount() == 2 && popupPenyakit.getTable().getSelectedRow() != -1) {
                        pilihDiagnosaDariPopup();
                        javax.swing.SwingUtilities.invokeLater(() -> popupPenyakit.dispose());
                    }
                }
            });

            popupPenyakit.getTable().addKeyListener(new java.awt.event.KeyAdapter() {
                @Override
                public void keyPressed(java.awt.event.KeyEvent e) {
                    if (e.getKeyCode() == java.awt.event.KeyEvent.VK_SPACE
                            && popupPenyakit.getTable().getSelectedRow() != -1) {
                        e.consume();
                        pilihDiagnosaDariPopup();
                        javax.swing.SwingUtilities.invokeLater(() -> popupPenyakit.dispose());
                    }
                }
            });
        } catch (Exception e) {
            System.out.println("Gagal setup auto close popup diagnosa: " + e.getMessage());
        }

        try {
            popupPoli.getTable().addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (e.getClickCount() == 2 && popupPoli.getTable().getSelectedRow() != -1) {
                        pilihPoliDariPopup();
                        javax.swing.SwingUtilities.invokeLater(() -> popupPoli.dispose());
                    }
                }
            });

            popupPoli.getTable().addKeyListener(new java.awt.event.KeyAdapter() {
                @Override
                public void keyPressed(java.awt.event.KeyEvent e) {
                    if (e.getKeyCode() == java.awt.event.KeyEvent.VK_SPACE
                            && popupPoli.getTable().getSelectedRow() != -1) {
                        e.consume();
                        pilihPoliDariPopup();
                        javax.swing.SwingUtilities.invokeLater(() -> popupPoli.dispose());
                    }
                }
            });
        } catch (Exception e) {
            System.out.println("Gagal setup auto close popup poli: " + e.getMessage());
        }
    }

    private void pilihDiagnosaDariPopup() {
        JTable hasil = popupPenyakit.getTable();
        int row = hasil.getSelectedRow();
        if (row >= 0) {
            terapkanDiagnosaRujuk(hasil.getValueAt(row, 1).toString(), hasil.getValueAt(row, 2).toString());
        }
    }

    private void terapkanDiagnosaRujuk(String kode, String nama) {
        boolean berubah = !kdPenyakitRujuk.equals(kode);
        kdPenyakitRujuk = kode;
        nmPenyakitRujuk = nama;
        tampilkanDiagnosaRujuk();
        if (berubah) {
            kosongkanKriteriaRujukan();
            isiKelompokLayanan(0);
        } else {
            updateReferralActionState();
        }
    }

    private void tampilkanDiagnosaRujuk() {
        tKdDiagnosaRujuk.setText(kdPenyakitRujuk);
        saranDiagnosa.tampilkanPilihan(nmPenyakitRujuk);
    }

    private void statusInputDiagnosa() {
        tKdDiagnosaRujuk.setText(saranDiagnosa.sedangDiketik() ? "" : kdPenyakitRujuk);
        updateReferralActionState();
        jadwalkanCekStrata();
    }

    private boolean diagnosaRujukDipilih() {
        return saranDiagnosa != null && !kdPenyakitRujuk.isEmpty()
                && !nmPenyakitRujuk.isEmpty() && !saranDiagnosa.sedangDiketik();
    }

    private void pilihPoliDariPopup() {
        JTable hasil = popupPoli.getTable();
        int row = hasil.getSelectedRow();
        if (row >= 0) {
            terapkanPoliRujuk(hasil.getValueAt(row, 1).toString(), hasil.getValueAt(row, 2).toString());
        }
    }

    private void terapkanPoliRujuk(String kode, String nama) {
        boolean berubah = !kdPoliRujuk.equals(kode);
        kdPoliRujuk = kode;
        nmPoliRujuk = nama;
        tampilkanPoliRujuk();
        if (berubah) {
            BPJSReferensiRujukanKompetensi.Referensi subspesialis =
                    (BPJSReferensiRujukanKompetensi.Referensi) subspesialisKompetensi.getSelectedItem();
            if (subspesialis == null || !subspesialis.kodePoli.equalsIgnoreCase(kode)) {
                pilihSpesialisUntukPoli();
            }
            clearFaskesResultsAfterCriteriaChange();
        }
        updateReferralActionState();
    }

    private void tampilkanPoliRujuk() {
        tKdPoliRujuk.setText(kdPoliRujuk);
        saranPoli.tampilkanPilihan(nmPoliRujuk);
    }

    private void statusInputPoli() {
        tKdPoliRujuk.setText(saranPoli.sedangDiketik() ? "" : kdPoliRujuk);
        updateReferralActionState();
    }

    private boolean poliRujukDipilih() {
        return saranPoli != null && !kdPoliRujuk.isEmpty()
                && !nmPoliRujuk.isEmpty() && !saranPoli.sedangDiketik();
    }

    // =================================================================
    //  initComponents - dibangun manual (tidak pakai NetBeans Form Editor)
    //  supaya gampang di-port dan tidak butuh .form file.
    // =================================================================
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        frameMain = new widget.InternalFrame();
        panelData = new widget.PanelBiasa();
        lblNoSep = new widget.Label();
        tNoSep = new widget.TextBox();
        lblNoRawat = new widget.Label();
        tNoRawat = new widget.TextBox();
        lblPasien = new widget.Label();
        tPasien = new widget.TextBox();
        lblDiag = new widget.Label();
        tKdDiagnosaRujuk = new widget.TextBox();
        tNmDiagnosaRujuk = new widget.TextBox();
        btnPilihDiagnosa = new widget.Button();
        lblTglRujukan = new widget.Label();
        dtTglRujukan = buatTanggalRujukan();
        lblTglRencana = new widget.Label();
        dtTglRencana = buatTanggalRujukan();
        lblTipeRujukan = new widget.Label();
        cbTipeRujukan = new widget.ComboBox();
        lblProvinsi = new widget.Label();
        cbProvinsi = new widget.ComboBox();
        lblEncounter = new widget.Label();
        tEncounter = new widget.TextBox();
        btnBuatEncounter = new widget.Button();
        lblIhsPasien = new widget.Label();
        tIdPasienIhs = new widget.TextBox();
        lblIhsDokter = new widget.Label();
        tIdDokterIhs = new widget.TextBox();
        lblPoli = new widget.Label();
        tKdPoliRujuk = new widget.TextBox();
        tNmPoliRujuk = new widget.TextBox();
        btnPilihPoli = new widget.Button();
        lblJnsPelayanan = new widget.Label();
        cbJnsPelayanan = new widget.ComboBox();
        lblCatatan = new widget.Label();
        scrollCatatan = new widget.ScrollPane();
        taCatatan = new widget.TextArea();
        lblKet = new widget.Label();
        scrollKeterangan = new widget.ScrollPane();
        taKeterangan = new widget.TextArea();
        lblStatus = new widget.Label();
        scrollKeterangan1 = new widget.ScrollPane();
        tStatus = new widget.TextArea();
        lblKet1 = new widget.Label();
        lblNoSep1 = new widget.Label();
        tNoRujukanBpjs = new widget.TextBox();
        tNoRujukanSatuSehat = new widget.TextBox();
        lblNoSep2 = new widget.Label();
        panelTengah = new widget.PanelBiasa();
        frameKriteria = new widget.InternalFrame();
        scrollKriteria = new widget.ScrollPane();
        tblKriteria = new widget.Table();
        frameFaskes = new widget.InternalFrame();
        scrollFaskes = new widget.ScrollPane();
        tblFaskes = new widget.Table();
        panelTombol = new widget.PanelBiasa();
        btnCariFaskes = new widget.Button();
        btnKirim = new widget.Button();
        btnHapus = new widget.Button();
        BtnPrint = new widget.Button();
        btnTutup = new widget.Button();
        btnResponApi = new widget.Button();

        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        setTitle("Rujukan Keluar Sisrute BPJS + SATUSEHAT");
        setUndecorated(true);
        setResizable(false);

        frameMain.setLayout(new java.awt.BorderLayout());

        panelData.setPreferredSize(new java.awt.Dimension(550, 250));
        panelData.setLayout(new org.netbeans.lib.awtextra.AbsoluteLayout());

        lblNoSep.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblNoSep.setText("No. SEP");
        panelData.add(lblNoSep, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 20, 80, 26));

        tNoSep.setEditable(false);
        panelData.add(tNoSep, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 20, 140, 26));

        lblNoRawat.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblNoRawat.setText("No. Rawat");
        panelData.add(lblNoRawat, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 50, 80, 26));
        panelData.add(tNoRawat, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 50, 140, 26));

        lblPasien.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblPasien.setText("Nama Pasien");
        panelData.add(lblPasien, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 80, 80, 26));

        tPasien.setEditable(false);
        panelData.add(tPasien, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 80, 390, 26));

        lblDiag.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblDiag.setText("Diagnosa Rujuk");
        panelData.add(lblDiag, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 200, 95, 26));

        tKdDiagnosaRujuk.setEditable(false);
        panelData.add(tKdDiagnosaRujuk, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 200, 60, 26));
        panelData.add(tNmDiagnosaRujuk, new org.netbeans.lib.awtextra.AbsoluteConstraints(195, 200, 260, 26));

        btnPilihDiagnosa.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/190.png"))); // NOI18N
        btnPilihDiagnosa.setIconTextGap(10);
        btnPilihDiagnosa.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnPilihDiagnosaActionPerformed(evt);
            }
        });
        panelData.add(btnPilihDiagnosa, new org.netbeans.lib.awtextra.AbsoluteConstraints(460, 200, 30, 26));

        lblTglRujukan.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblTglRujukan.setText("Tgl. Rujukan");
        panelData.add(lblTglRujukan, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 290, 95, 26));

        panelData.add(dtTglRujukan, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 290, 140, 26));

        lblTglRencana.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblTglRencana.setText("Tgl. Rencana");
        panelData.add(lblTglRencana, new org.netbeans.lib.awtextra.AbsoluteConstraints(295, 290, 80, 26));

        panelData.add(dtTglRencana, new org.netbeans.lib.awtextra.AbsoluteConstraints(380, 290, 110, 26));

        lblTipeRujukan.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblTipeRujukan.setText("Tipe Rujukan");
        panelData.add(lblTipeRujukan, new org.netbeans.lib.awtextra.AbsoluteConstraints(295, 260, 80, 26));
        panelData.add(cbTipeRujukan, new org.netbeans.lib.awtextra.AbsoluteConstraints(380, 260, 110, 26));

        lblProvinsi.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblProvinsi.setText("Provinsi");
        panelData.add(lblProvinsi, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 320, 75, 26));
        panelData.add(cbProvinsi, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 320, 360, 26));

        lblEncounter.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblEncounter.setText("Encounter");
        panelData.add(lblEncounter, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 110, 80, 26));

        tEncounter.setEditable(false);
        panelData.add(tEncounter, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 110, 240, 26));

        btnBuatEncounter.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/add.png"))); // NOI18N
        btnBuatEncounter.setText("Buat Encounter");
        btnBuatEncounter.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        btnBuatEncounter.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnBuatEncounterActionPerformed(evt);
            }
        });
        panelData.add(btnBuatEncounter, new org.netbeans.lib.awtextra.AbsoluteConstraints(380, 110, 130, 26));

        lblIhsPasien.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblIhsPasien.setText("IHS Pasien");
        panelData.add(lblIhsPasien, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 140, 80, 26));

        tIdPasienIhs.setEditable(false);
        tIdPasienIhs.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                tIdPasienIhsActionPerformed(evt);
            }
        });
        panelData.add(tIdPasienIhs, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 140, 140, 26));

        lblIhsDokter.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblIhsDokter.setText("IHS Dokter");
        panelData.add(lblIhsDokter, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 170, 80, 26));

        tIdDokterIhs.setEditable(false);
        panelData.add(tIdDokterIhs, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 170, 140, 26));

        lblPoli.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblPoli.setText("Poli Rujuk");
        panelData.add(lblPoli, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 230, 95, 26));

        tKdPoliRujuk.setEditable(false);
        panelData.add(tKdPoliRujuk, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 230, 60, 26));

        tNmPoliRujuk.setEditable(false);
        panelData.add(tNmPoliRujuk, new org.netbeans.lib.awtextra.AbsoluteConstraints(195, 230, 260, 26));

        btnPilihPoli.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/190.png"))); // NOI18N
        btnPilihPoli.setIconTextGap(10);
        panelData.add(btnPilihPoli, new org.netbeans.lib.awtextra.AbsoluteConstraints(460, 230, 30, 26));

        lblJnsPelayanan.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblJnsPelayanan.setText("Jenis Pelayanan");
        panelData.add(lblJnsPelayanan, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 260, 95, 26));
        panelData.add(cbJnsPelayanan, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 260, 140, 26));

        lblCatatan.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblCatatan.setText("Catatan");
        panelData.add(lblCatatan, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 350, 95, 26));

        scrollCatatan.setBorder(javax.swing.BorderFactory.createLineBorder(new java.awt.Color(204, 204, 204)));
        scrollCatatan.setVerticalScrollBarPolicy(javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);
        scrollCatatan.setViewportView(taCatatan);

        panelData.add(scrollCatatan, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 353, 360, 60));

        lblKet.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblKet.setText("Keterangan");
        panelData.add(lblKet, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 420, 95, 26));

        scrollKeterangan.setBorder(javax.swing.BorderFactory.createLineBorder(new java.awt.Color(204, 204, 204)));
        scrollKeterangan.setVerticalScrollBarPolicy(javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);
        scrollKeterangan.setViewportView(taKeterangan);

        panelData.add(scrollKeterangan, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 420, 360, 60));

        lblStatus.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblStatus.setText("Status: siap.");
        lblStatus.setVerticalAlignment(javax.swing.SwingConstants.TOP);
        panelData.add(lblStatus, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 580, 440, 40));

        scrollKeterangan1.setBorder(javax.swing.BorderFactory.createLineBorder(new java.awt.Color(204, 204, 204)));
        scrollKeterangan1.setVerticalScrollBarPolicy(javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);
        tStatus.setEditable(false);
        tStatus.setFont(new java.awt.Font("Segoe UI", 0, 11));
        scrollKeterangan1.setViewportView(tStatus);

        panelData.add(scrollKeterangan1, new org.netbeans.lib.awtextra.AbsoluteConstraints(130, 490, 360, 80));

        lblKet1.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblKet1.setText("Status Proses");
        panelData.add(lblKet1, new org.netbeans.lib.awtextra.AbsoluteConstraints(30, 490, 95, 20));

        lblNoSep1.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblNoSep1.setText("No. RJK BPJS");
        panelData.add(lblNoSep1, new org.netbeans.lib.awtextra.AbsoluteConstraints(280, 20, 80, 26));

        tNoRujukanBpjs.setEditable(false);
        tNoRujukanBpjs.setBackground(new java.awt.Color(255, 255, 204));
        panelData.add(tNoRujukanBpjs, new org.netbeans.lib.awtextra.AbsoluteConstraints(380, 20, 140, 26));

        tNoRujukanSatuSehat.setEditable(false);
        tNoRujukanSatuSehat.setBackground(new java.awt.Color(255, 255, 204));
        panelData.add(tNoRujukanSatuSehat, new org.netbeans.lib.awtextra.AbsoluteConstraints(380, 50, 140, 26));

        lblNoSep2.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        lblNoSep2.setText("No. RJK Satu Sehat");
        panelData.add(lblNoSep2, new org.netbeans.lib.awtextra.AbsoluteConstraints(280, 50, -1, 26));

        frameMain.add(panelData, java.awt.BorderLayout.WEST);
        panelData.getAccessibleContext().setAccessibleName("Rujukan");

        panelTengah.setBorder(javax.swing.BorderFactory.createEmptyBorder(1, 1, 1, 1));
        panelTengah.setLayout(new java.awt.GridLayout(2, 1, 5, 10));

        frameKriteria.setBorder(javax.swing.BorderFactory.createEmptyBorder(1, 1, 1, 1));
        frameKriteria.setPreferredSize(new java.awt.Dimension(454, 300));
        frameKriteria.setLayout(new java.awt.BorderLayout());

        scrollKriteria.setBorder(javax.swing.BorderFactory.createEmptyBorder(1, 1, 1, 1));
        scrollKriteria.setPreferredSize(new java.awt.Dimension(452, 350));
        scrollKriteria.setViewportView(tblKriteria);

        frameKriteria.add(scrollKriteria, java.awt.BorderLayout.CENTER);

        panelTengah.add(frameKriteria);

        frameFaskes.setBorder(javax.swing.BorderFactory.createEmptyBorder(1, 1, 1, 1));
        frameFaskes.setLayout(new java.awt.BorderLayout());

        scrollFaskes.setViewportView(tblFaskes);

        frameFaskes.add(scrollFaskes, java.awt.BorderLayout.CENTER);

        panelTengah.add(frameFaskes);

        frameMain.add(panelTengah, java.awt.BorderLayout.CENTER);

        panelTombol.setPreferredSize(new java.awt.Dimension(1100, 55));
        panelTombol.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 5, 9));

        btnCariFaskes.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/Search-16x16.png"))); // NOI18N
        btnCariFaskes.setText("Cari Faskes");
        btnCariFaskes.setPreferredSize(new java.awt.Dimension(120, 30));
        panelTombol.add(btnCariFaskes);

        btnKirim.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/email.png"))); // NOI18N
        btnKirim.setText("Kirim Rujukan");
        btnKirim.setPreferredSize(new java.awt.Dimension(120, 30));
        btnKirim.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnKirimActionPerformed(evt);
            }
        });
        panelTombol.add(btnKirim);

        btnHapus.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/Cancel-2-16x16.png"))); // NOI18N
        btnHapus.setText("Hapus Rujukan");
        btnHapus.setEnabled(false);
        btnHapus.setPreferredSize(new java.awt.Dimension(150, 30));
        panelTombol.add(btnHapus);

        BtnPrint.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/inventaris.png"))); // NOI18N
        BtnPrint.setMnemonic('T');
        BtnPrint.setText("Data Rujukan");
        BtnPrint.setToolTipText("Alt+T");
        BtnPrint.setPreferredSize(new java.awt.Dimension(150, 30));
        BtnPrint.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnPrintActionPerformed(evt);
            }
        });
        panelTombol.add(BtnPrint);

        btnTutup.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/101.png"))); // NOI18N
        btnTutup.setText("Tutup");
        btnTutup.setPreferredSize(new java.awt.Dimension(120, 30));
        panelTombol.add(btnTutup);

        btnResponApi.setText("Respon API");
        btnResponApi.setPreferredSize(new java.awt.Dimension(130, 30));
        panelTombol.add(btnResponApi);

        frameMain.add(panelTombol, java.awt.BorderLayout.PAGE_END);

        getContentPane().add(frameMain, java.awt.BorderLayout.CENTER);
        frameMain.getAccessibleContext().setAccessibleName("Rujukan");

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void tIdPasienIhsActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_tIdPasienIhsActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_tIdPasienIhsActionPerformed

    private void btnPilihDiagnosaActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnPilihDiagnosaActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_btnPilihDiagnosaActionPerformed

    private void btnBuatEncounterActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnBuatEncounterActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_btnBuatEncounterActionPerformed

    private void btnKirimActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnKirimActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_btnKirimActionPerformed

    private void BtnPrintActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnPrintActionPerformed
        this.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            BPJSRujukanKeluarSatuSehat aplikasi=new BPJSRujukanKeluarSatuSehat(null,false);
            aplikasi.setSize(frameMain.getWidth(),frameMain.getHeight());
            aplikasi.tampilkanRujukanAktif(safe(tNoRujukanBpjs.getText()), tanggalIso(dtTglRujukan));
            aplikasi.setLocationRelativeTo(frameMain);
            aplikasi.setVisible(true);
            this.setCursor(Cursor.getDefaultCursor());
    }//GEN-LAST:event_BtnPrintActionPerformed

    /**
     * Inisialisasi lanjutan di luar blok NetBeans GUI Builder.
     * Sengaja dipisahkan agar file .form tetap bisa diedit/drag-drop di NetBeans,
     * sementara model tabel, editor YA/TIDAK, combo, dan event tombol tetap aman.
     */
    private void setupKomponenTambahan() {
       
        setupComboDefaults();
        setupTabelTengah();
        setupActionTombol();
        setupPanelTombolModern();
        setupModernPatientForm();
        setupModernDiagnosisPopup();
        setupModernPoliPopup();
        setupPopupBlurEffect();
        tNoRujukanBpjs.setText("");
        tNoRujukanSatuSehat.setText("");
        updateReferralActionState();
    }

    private void setupComboDefaults() {
        try {
            cbJnsPelayanan.removeAllItems();
            cbJnsPelayanan.addItem("2. Rawat Jalan");

            cbTipeRujukan.removeAllItems();
            cbTipeRujukan.addItem("0. Penuh");
            cbTipeRujukan.addItem("1. Partial");
            cbTipeRujukan.addItem("2. Rujuk Balik");

            cbProvinsi.setToolTipText("Pilihan provinsi dimuat dari jejaring BPJS setelah kriteria siap.");
        } catch (Exception e) {
            System.out.println("Gagal setup combo rujukan: " + e.getMessage());
        }
    }

    private void setupTabelTengah() {
        try {
            tblKriteria.setModel(modelKriteria);
            tblKriteria.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            if (tblKriteria.getColumnModel().getColumnCount() >= 4) {
                TableColumn[] colsKriteria = {
                    tblKriteria.getColumnModel().getColumn(0),
                    tblKriteria.getColumnModel().getColumn(1),
                    tblKriteria.getColumnModel().getColumn(2),
                    tblKriteria.getColumnModel().getColumn(3)
                };
                colsKriteria[0].setPreferredWidth(70);
                colsKriteria[1].setPreferredWidth(400);
                colsKriteria[2].setPreferredWidth(80);
                colsKriteria[3].setPreferredWidth(400);
            }
            tblKriteria.setDefaultRenderer(Object.class, new WarnaTable());
            setupJawabanKriteriaEditor();
            styleModernDataTable(tblKriteria);
            setupLinkIdCellPadding();

            tblFaskes.setModel(modelFaskes);
            tblFaskes.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            int[] widthsFaskes = {50, 130, 90, 320, 60, 150, 200, 90, 90, 80, 160};
            for (int i = 0; i < widthsFaskes.length && i < tblFaskes.getColumnModel().getColumnCount(); i++) {
                tblFaskes.getColumnModel().getColumn(i).setPreferredWidth(widthsFaskes[i]);
            }
            tblFaskes.setDefaultRenderer(Object.class, new WarnaTable());
            styleModernDataTable(tblFaskes);

            styleModernScrollPane(scrollKriteria);
            styleModernScrollPane(scrollFaskes);
            rebuildModernTableSections();
            setupFaskesRowAutoSelection();
            scrollKriteria.getViewport().addComponentListener(
                    new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent e) {
                    javax.swing.SwingUtilities.invokeLater(
                            BPJSRujukanSatuSehat.this::adjustKriteriaAnswerColumnWidth);
                }
            });

            modelFaskes.addTableModelListener(e -> {
                if (e.getColumn() == 0 && e.getType() == javax.swing.event.TableModelEvent.UPDATE) {
                    int row = e.getFirstRow();
                    Object val = modelFaskes.getValueAt(row, 0);
                    if (Boolean.TRUE.equals(val)) {
                        for (int i = 0; i < modelFaskes.getRowCount(); i++) {
                            if (i != row && Boolean.TRUE.equals(
                                    modelFaskes.getValueAt(i, 0))) {
                                modelFaskes.setValueAt(Boolean.FALSE, i, 0);
                            }
                        }
                        
                        selectedKdppkSatuSehatTujuan = String.valueOf(modelFaskes.getValueAt(row, 1));
                        selectedKdppkTujuan = String.valueOf(modelFaskes.getValueAt(row, 2));
                        selectedNmppkTujuan = String.valueOf(modelFaskes.getValueAt(row, 3));
                        
                        setStatus("Faskes tujuan dipilih: " + selectedNmppkTujuan, false);
                    } else {
                        selectedKdppkSatuSehatTujuan = "";
                        selectedKdppkTujuan = "";
                        selectedNmppkTujuan = "";
                         
                    }
                    updateReferralActionState();
                }
            });

            // Tinggi kedua panel selalu dihitung ulang setelah isi model berubah.
            modelKriteria.addTableModelListener(e -> {
                if (e.getType() == javax.swing.event.TableModelEvent.UPDATE
                        && e.getColumn() == 3
                        && !syncingCriteriaAnswers
                        && !restoringReferralSnapshot) {
                    clearFaskesResultsAfterCriteriaChange();
                }
                javax.swing.SwingUtilities.invokeLater(() -> {
                        adjustKriteriaQuestionColumnWidth();
                        adjustKriteriaAnswerColumnWidth();
                        updateDynamicTableHeights();
                        updateReferralActionState();
                    });
            });
            modelFaskes.addTableModelListener(e ->
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        adjustFaskesColumnWidths();
                        updateDynamicTableHeights();
                        updateReferralActionState();
                    }));
            javax.swing.SwingUtilities.invokeLater(() -> {
                adjustKriteriaQuestionColumnWidth();
                adjustKriteriaAnswerColumnWidth();
                adjustFaskesColumnWidths();
                updateDynamicTableHeights();
            });
        } catch (Exception e) {
            System.out.println("Gagal setup tabel tengah: " + e.getMessage());
        }
    }

    private void rebuildModernTableSections() {
        lblJumlahKriteriaUi = createTableCountBadge("0 item");
        lblJumlahFaskesUi = createTableCountBadge("0 faskes");

        JPanel isiKriteria = new JPanel(new BorderLayout());
        isiKriteria.setOpaque(false);
        isiKriteria.add(scrollKriteria, BorderLayout.CENTER);

        JPanel isiFaskes = new JPanel(new BorderLayout());
        isiFaskes.setOpaque(false);
        JPanel pencarianFaskes = createFaskesSearchBar();
        setupFaskesSearch();
        BPJSRujukanFaskesRalan kartuKandidat = new BPJSRujukanFaskesRalan(tblFaskes,
                () -> !rujukanTerkunci() && !restoringReferralSnapshot, this::alamatFaskesKandidat);
        styleModernScrollPane(kartuKandidat.scroller);
        JPanel modeFaskes = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        modeFaskes.setOpaque(false);
        JToggleButton modeKartu = new JToggleButton("Kartu", true);
        JToggleButton modeTabel = new JToggleButton("Tabel");
        ButtonGroup pilihanMode = new ButtonGroup();
        pilihanMode.add(modeKartu);
        pilihanMode.add(modeTabel);
        modeFaskes.add(modeKartu);
        modeFaskes.add(modeTabel);
        JPanel barisCari = new JPanel(new BorderLayout(6, 0));
        barisCari.setOpaque(false);
        barisCari.add(pencarianFaskes, BorderLayout.CENTER);
        barisCari.add(modeFaskes, BorderLayout.EAST);
        isiFaskes.add(BPJSRujukanTahapRalan.stack(kartuKandidat.ringkasan(), barisCari), BorderLayout.NORTH);
        CardLayout layoutKandidat = new CardLayout();
        JPanel daftarKandidat = new JPanel(layoutKandidat);
        daftarKandidat.add(kartuKandidat.scroller, "kartu");
        daftarKandidat.add(scrollFaskes, "tabel");
        modeKartu.addActionListener(e -> layoutKandidat.show(daftarKandidat, "kartu"));
        modeTabel.addActionListener(e -> layoutKandidat.show(daftarKandidat, "tabel"));
        isiFaskes.add(daftarKandidat, BorderLayout.CENTER);

        kartuKriteria = new KartuRujukan(frameKriteria, "Kriteria Rujukan",
                "Jawaban mengikuti pendekatan rujukan yang dipilih.", isiKriteria,
                headerTabel(lblJumlahKriteriaUi, new BPJSRujukanKolom(tblKriteria, "kriteria", () -> {
                    adjustKriteriaQuestionColumnWidth();
                    adjustKriteriaAnswerColumnWidth();
                }).tombol()), true, this::commitCriteriaCellEditing);
        kartuFaskes = new KartuRujukan(frameFaskes, "Faskes Tujuan",
                "Pilih satu fasilitas kesehatan tujuan.", isiFaskes,
                headerTabel(lblJumlahFaskesUi, new BPJSRujukanKolom(tblFaskes, "faskes",
                        this::adjustFaskesColumnWidths).tombol()),
                true, () -> true);

        panelTengah.removeAll();
        panelTengah.setLayout(new BorderLayout());
        panelTengah.setOpaque(true);
        panelTengah.setBackground(new Color(248, 250, 252));
        panelTengah.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 8));
        panelTengah.add(frameFaskes, BorderLayout.CENTER);
    }

    private JComponent headerTabel(JLabel jumlah, JComponent pilihanKolom) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        panel.setOpaque(false);
        panel.add(jumlah);
        panel.add(pilihanKolom);
        return panel;
    }

    private javax.swing.JPanel createFaskesSearchBar() {
        txtCariFaskesUi = new widget.TextBox() {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D field = (java.awt.Graphics2D) g.create();
                try {
                    super.paintComponent(field);
                } finally {
                    field.dispose();
                }
                if (getText().isEmpty()) {
                    java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                    g2.setRenderingHint(
                            java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                            java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setFont(getFont());
                    g2.setColor(new java.awt.Color(148, 163, 184));
                    java.awt.FontMetrics metrics = g2.getFontMetrics();
                    int y = (getHeight() - metrics.getHeight()) / 2
                            + metrics.getAscent();
                    g2.drawString(
                            "Cari kode, RS, alamat, kelas/strata, atau kota...",
                            getInsets().left, y);
                    g2.dispose();
                }
            }

        };
        txtCariFaskesUi.setOpaque(false);
        txtCariFaskesUi.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 11));
        txtCariFaskesUi.setForeground(new java.awt.Color(30, 41, 59));
        txtCariFaskesUi.setBackground(java.awt.Color.WHITE);
        txtCariFaskesUi.setCaretColor(new java.awt.Color(30, 41, 59));
        txtCariFaskesUi.setPreferredSize(new java.awt.Dimension(300, 29));
        txtCariFaskesUi.setToolTipText(
                "Cari berdasarkan Kode SatuSehat, Kode PPK, Nama RS, "
                + "alamat, kelas, strata, atau kabupaten/kota");
        txtCariFaskesUi.setBorder(javax.swing.BorderFactory.createEmptyBorder(
                4, 10, 4, 10));
        txtCariFaskesUi.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                txtCariFaskesUi.repaint();
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                txtCariFaskesUi.repaint();
            }
        });

        JPanel searchBox = new JPanel(new BorderLayout());
        searchBox.setOpaque(false);
        searchBox.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        searchBox.add(txtCariFaskesUi, BorderLayout.CENTER);
        return searchBox;
    }

    private void setupFaskesSearch() {
        sorterFaskesUi = new javax.swing.table.TableRowSorter<>(modelFaskes);
        tblFaskes.setRowSorter(sorterFaskesUi);
        if (txtCariFaskesUi == null) return;

        txtCariFaskesUi.getDocument().addDocumentListener(
                new javax.swing.event.DocumentListener() {
            private void changed() {
                applyFaskesSearchFilter();
            }

            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }
        });
    }

    private void applyFaskesSearchFilter() {
        if (sorterFaskesUi == null || txtCariFaskesUi == null) return;

        String keyword = txtCariFaskesUi.getText().trim().toLowerCase(
                java.util.Locale.ROOT);
        if (keyword.isEmpty()) {
            sorterFaskesUi.setRowFilter(null);
        } else {
            final String[] tokens = keyword.split("\\s+");
            sorterFaskesUi.setRowFilter(
                    new javax.swing.RowFilter<DefaultTableModel, Integer>() {
                @Override
                public boolean include(Entry<? extends DefaultTableModel,
                        ? extends Integer> entry) {
                    StringBuilder searchable = new StringBuilder();
                    // Kode SatuSehat, Kode PPK, Nama RS, Kelas, Strata, Kab/Kota.
                    for (int column = 1; column <= 6; column++) {
                        searchable.append(' ')
                                .append(entry.getStringValue(column));
                    }
                    searchable.append(' ').append(alamatFaskesKandidat(entry.getIdentifier()));
                    String value = searchable.toString().toLowerCase(
                            java.util.Locale.ROOT);
                    for (String token : tokens) {
                        if (!value.contains(token)) return false;
                    }
                    return true;
                }
            });
        }
        updateDynamicTableHeights();
    }

    private javax.swing.JLabel createTableCountBadge(String text) {
        javax.swing.JLabel badge = new javax.swing.JLabel(text);
        badge.setOpaque(true);
        badge.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        badge.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 10));
        badge.setForeground(new java.awt.Color(30, 64, 175));
        badge.setBackground(new java.awt.Color(219, 234, 254));
        badge.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 9, 3, 9));
        return badge;
    }

    private void styleModernDataTable(javax.swing.JTable table) {
        table.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        table.setRowHeight(30);
        table.setBackground(java.awt.Color.WHITE);
        table.setForeground(new java.awt.Color(30, 41, 59));
        table.setSelectionBackground(new java.awt.Color(219, 234, 254));
        table.setSelectionForeground(new java.awt.Color(30, 64, 175));
        table.setGridColor(new java.awt.Color(241, 245, 249));
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setIntercellSpacing(new java.awt.Dimension(0, 1));
        table.setFillsViewportHeight(false);

        if (table.getTableHeader() != null) {
            table.getTableHeader().setFont(
                    new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
            table.getTableHeader().setBackground(new java.awt.Color(241, 245, 249));
            table.getTableHeader().setForeground(new java.awt.Color(51, 65, 85));
            table.getTableHeader().setPreferredSize(new java.awt.Dimension(0, 32));
            table.getTableHeader().setReorderingAllowed(false);

            javax.swing.table.DefaultTableCellRenderer headerRenderer =
                    new javax.swing.table.DefaultTableCellRenderer() {
                @Override
                public java.awt.Component getTableCellRendererComponent(
                        javax.swing.JTable headerTable, Object value,
                        boolean isSelected, boolean hasFocus, int row, int column) {
                    java.awt.Component rendered = super.getTableCellRendererComponent(
                            headerTable, value, isSelected, hasFocus, row, column);
                    setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 10, 0, 10));
                    return rendered;
                }
            };
            headerRenderer.setOpaque(true);
            headerRenderer.setFont(
                    new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
            headerRenderer.setBackground(new java.awt.Color(241, 245, 249));
            headerRenderer.setForeground(new java.awt.Color(51, 65, 85));
            headerRenderer.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
            for (int i = 0; i < table.getColumnModel().getColumnCount(); i++) {
                table.getColumnModel().getColumn(i).setHeaderRenderer(headerRenderer);
            }
        }
    }

    /** Menyamakan titik awal nilai linkId dengan padding judul kolomnya. */
    private void setupLinkIdCellPadding() {
        if (tblKriteria == null
                || tblKriteria.getColumnModel().getColumnCount() == 0) return;

        final javax.swing.table.TableCellRenderer baseRenderer =
                tblKriteria.getDefaultRenderer(Object.class);
        javax.swing.table.DefaultTableCellRenderer paddedRenderer =
                new javax.swing.table.DefaultTableCellRenderer() {
            @Override
            public java.awt.Component getTableCellRendererComponent(
                    javax.swing.JTable table, Object value, boolean isSelected,
                    boolean hasFocus, int row, int column) {
                java.awt.Component styled = baseRenderer
                        .getTableCellRendererComponent(table, value, isSelected,
                                hasFocus, row, column);
                super.getTableCellRendererComponent(table, value, isSelected,
                        hasFocus, row, column);

                setBackground(styled.getBackground());
                setForeground(styled.getForeground());
                setFont(styled.getFont());
                setEnabled(styled.isEnabled());
                setOpaque(!(styled instanceof javax.swing.JComponent)
                        || ((javax.swing.JComponent) styled).isOpaque());
                if (styled instanceof javax.swing.JLabel) {
                    setHorizontalAlignment(((javax.swing.JLabel) styled)
                            .getHorizontalAlignment());
                    setVerticalAlignment(((javax.swing.JLabel) styled)
                            .getVerticalAlignment());
                }
                setBorder(javax.swing.BorderFactory.createEmptyBorder(
                        0, 10, 0, 4));
                return this;
            }
        };
        tblKriteria.getColumnModel().getColumn(0)
                .setCellRenderer(paddedRenderer);
    }

    /**
     * Klik di bagian mana pun pada baris Faskes langsung menetapkan checkbox
     * Pilih. Perubahan baris melalui keyboard mendapat perilaku yang sama.
     */
    private void setupFaskesRowAutoSelection() {
        tblFaskes.setRowSelectionAllowed(true);
        tblFaskes.setColumnSelectionAllowed(false);
        tblFaskes.setSelectionMode(
                javax.swing.ListSelectionModel.SINGLE_SELECTION);

        tblFaskes.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                javax.swing.SwingUtilities.invokeLater(
                        this::checkSelectedFaskesRow);
            }
        });
        tblFaskes.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseReleased(java.awt.event.MouseEvent e) {
                if (javax.swing.SwingUtilities.isLeftMouseButton(e)
                        && tblFaskes.rowAtPoint(e.getPoint()) >= 0) {
                    javax.swing.SwingUtilities.invokeLater(
                            BPJSRujukanSatuSehat.this::checkSelectedFaskesRow);
                }
            }
        });
    }

    private void checkSelectedFaskesRow() {
        if (restoringReferralSnapshot || rujukanTerkunci()) return;
        int viewRow = tblFaskes.getSelectedRow();
        if (viewRow < 0) return;

        int modelRow = tblFaskes.convertRowIndexToModel(viewRow);
        if (modelRow < 0 || modelRow >= modelFaskes.getRowCount()) return;
        if (!Boolean.TRUE.equals(modelFaskes.getValueAt(modelRow, 0))) {
            modelFaskes.setValueAt(Boolean.TRUE, modelRow, 0);
        }
    }

    private void styleModernScrollPane(javax.swing.JScrollPane scroll) {
        scroll.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        scroll.getViewport().setBackground(java.awt.Color.WHITE);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.getHorizontalScrollBar().setUnitIncrement(16);
        scroll.getVerticalScrollBar().setUI(new ModernScrollBarUI());
        scroll.getHorizontalScrollBar().setUI(new ModernScrollBarUI());
        scroll.getVerticalScrollBar().setPreferredSize(new java.awt.Dimension(9, 0));
        scroll.getHorizontalScrollBar().setPreferredSize(new java.awt.Dimension(0, 9));
    }

    /**
     * Lebar kolom pertanyaan mengikuti teks terpanjang yang benar-benar tampil.
     * Min/max dibuat sama agar AUTO_RESIZE_OFF tidak melebarkan kolom kembali.
     */
    private void adjustKriteriaQuestionColumnWidth() {
        if (tblKriteria == null) return;
        TableColumn questionColumn = BPJSRujukanKolom.kolomTerlihat(tblKriteria, 1);
        if (questionColumn == null) return;
        String headerText = questionColumn.getHeaderValue() == null
                ? "Pertanyaan Kriteria"
                : questionColumn.getHeaderValue().toString();
        java.awt.Font headerFont = tblKriteria.getTableHeader() == null
                ? tblKriteria.getFont()
                : tblKriteria.getTableHeader().getFont();
        java.awt.FontMetrics headerMetrics = tblKriteria.getFontMetrics(headerFont);
        int contentWidth = headerMetrics.stringWidth(headerText) + 24;
        java.awt.FontMetrics metrics = tblKriteria.getFontMetrics(tblKriteria.getFont());
        for (int row = 0; row < modelKriteria.getRowCount(); row++) {
            Object value = modelKriteria.getValueAt(row, 1);
            String text = value == null ? "" : value.toString();
            for (String line : text.split("\\r?\\n", -1)) {
                contentWidth = Math.max(contentWidth, metrics.stringWidth(line) + 24);
            }
        }

        questionColumn.setMaxWidth(Integer.MAX_VALUE);
        questionColumn.setMinWidth(15);
        questionColumn.setPreferredWidth(contentWidth);
        questionColumn.setWidth(contentWidth);
        questionColumn.setMinWidth(contentWidth);
        questionColumn.setMaxWidth(contentWidth);
    }

    /**
     * Setiap kolom Faskes mengikuti teks terpanjang pada hasil API, dengan
     * lebar judul kolom sebagai batas minimum.
     */
    private void adjustFaskesColumnWidths() {
        if (tblFaskes == null || tblFaskes.getColumnModel() == null) return;

        java.awt.Font headerFont = tblFaskes.getTableHeader() == null
                ? tblFaskes.getFont()
                : tblFaskes.getTableHeader().getFont();
        java.awt.FontMetrics headerMetrics =
                tblFaskes.getFontMetrics(headerFont);
        java.awt.FontMetrics valueMetrics =
                tblFaskes.getFontMetrics(tblFaskes.getFont());

        for (int viewColumn = 0;
                viewColumn < tblFaskes.getColumnModel().getColumnCount();
                viewColumn++) {
            TableColumn column = tblFaskes.getColumnModel()
                    .getColumn(viewColumn);
            int modelColumn = column.getModelIndex();
            String headerText = column.getHeaderValue() == null
                    ? "" : column.getHeaderValue().toString();
            int contentWidth = headerMetrics.stringWidth(headerText) + 24;

            for (int row = 0; row < modelFaskes.getRowCount(); row++) {
                Object value = modelFaskes.getValueAt(row, modelColumn);
                String text = value == null ? "" : value.toString();
                for (String line : text.split("\\r?\\n", -1)) {
                    contentWidth = Math.max(contentWidth,
                            valueMetrics.stringWidth(line) + 24);
                }
            }

            contentWidth = Math.max(40, contentWidth);
            column.setMaxWidth(Integer.MAX_VALUE);
            column.setMinWidth(contentWidth);
            column.setPreferredWidth(contentWidth);
            column.setWidth(contentWidth);
        }
    }

    /**
     * Kolom jawaban mengisi sisa lebar viewport agar tombol Cari ICD-9 pada
     * baris Tindakan Medis selalu berada di sisi kanan card Kriteria Rujukan.
     */
    private void adjustKriteriaAnswerColumnWidth() {
        if (tblKriteria == null || scrollKriteria == null) return;
        TableColumn answerColumn = BPJSRujukanKolom.kolomTerlihat(tblKriteria, 3);
        if (answerColumn == null) return;

        int viewportWidth = scrollKriteria.getViewport().getExtentSize().width;
        if (viewportWidth <= 0) viewportWidth = scrollKriteria.getWidth();
        if (viewportWidth <= 0) return;

        int occupiedWidth = tblKriteria.getColumnModel().getTotalColumnWidth() - answerColumn.getWidth();
        String headerText = answerColumn.getHeaderValue() == null
                ? "Jawaban"
                : answerColumn.getHeaderValue().toString();
        java.awt.Font headerFont = tblKriteria.getTableHeader() == null
                ? tblKriteria.getFont()
                : tblKriteria.getTableHeader().getFont();
        int minimumWidth = tblKriteria.getFontMetrics(headerFont)
                .stringWidth(headerText) + 24;
        int targetWidth = Math.max(minimumWidth, viewportWidth - occupiedWidth);

        answerColumn.setMaxWidth(Integer.MAX_VALUE);
        answerColumn.setMinWidth(minimumWidth);
        answerColumn.setPreferredWidth(targetWidth);
        answerColumn.setWidth(targetWidth);
    }

    private void updateDynamicTableHeights() {
        updateTableSectionHeight(scrollKriteria, tblKriteria);
        if (lblJumlahKriteriaUi != null) {
            lblJumlahKriteriaUi.setText(modelKriteria.getRowCount() + " item");
        }
        updateFaskesCountBadge();
        panelTengah.revalidate();
        panelTengah.repaint();
    }

    private void bukaKartuHasilTersimpan() {
        if (kartuFaskes != null && modelFaskes.getRowCount() > 0) {
            kartuFaskes.setExpanded(true, false);
        }
    }

    private void updateFaskesCountBadge() {
        if (lblJumlahFaskesUi == null) return;

        int total = modelFaskes.getRowCount();
        int visible = tblFaskes.getRowCount();
        boolean filtered = sorterFaskesUi != null
                && sorterFaskesUi.getRowFilter() != null;
        lblJumlahFaskesUi.setText(filtered
                ? visible + " / " + total + " faskes"
                : total + " faskes");
    }

    private void updateTableSectionHeight(javax.swing.JScrollPane scroll,
            javax.swing.JTable table) {
        int visibleRows = Math.max(1, Math.min(table.getRowCount(), 6));
        int headerHeight = table.getTableHeader() == null
                ? 32 : Math.max(32, table.getTableHeader().getPreferredSize().height);
        int rowsHeight = 0;
        for (int row = 0; row < visibleRows; row++) {
            rowsHeight += row < table.getRowCount()
                    ? table.getRowHeight(row) : table.getRowHeight();
        }
        int horizontalBarHeight = Math.max(9,
                scroll.getHorizontalScrollBar().getPreferredSize().height);
        int scrollHeight = headerHeight + rowsHeight + horizontalBarHeight + 3;
        scroll.setPreferredSize(new java.awt.Dimension(100, scrollHeight));
    }

    private static final class ModernScrollBarUI
            extends javax.swing.plaf.basic.BasicScrollBarUI {
        @Override
        protected void configureScrollBarColors() {
            trackColor = new java.awt.Color(248, 250, 252);
            thumbColor = new java.awt.Color(203, 213, 225);
            thumbDarkShadowColor = thumbColor;
            thumbHighlightColor = thumbColor;
            thumbLightShadowColor = thumbColor;
        }

        @Override
        protected javax.swing.JButton createDecreaseButton(int orientation) {
            return createZeroButton();
        }

        @Override
        protected javax.swing.JButton createIncreaseButton(int orientation) {
            return createZeroButton();
        }

        private javax.swing.JButton createZeroButton() {
            javax.swing.JButton button = new javax.swing.JButton();
            java.awt.Dimension zero = new java.awt.Dimension(0, 0);
            button.setPreferredSize(zero);
            button.setMinimumSize(zero);
            button.setMaximumSize(zero);
            return button;
        }

        @Override
        protected void paintThumb(java.awt.Graphics g, javax.swing.JComponent c,
                java.awt.Rectangle thumbBounds) {
            if (thumbBounds.isEmpty() || !scrollbar.isEnabled()) return;
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(isThumbRollover()
                    ? new java.awt.Color(148, 163, 184) : thumbColor);
            g2.fillRoundRect(thumbBounds.x + 2, thumbBounds.y + 2,
                    Math.max(3, thumbBounds.width - 4),
                    Math.max(3, thumbBounds.height - 4), 8, 8);
            g2.dispose();
        }
    }

    private void setupActionTombol() {
        btnPilihDiagnosa.addActionListener(e -> doPilihDiagnosa());
        btnPilihPoli.addActionListener(e -> doPilihPoli());
        btnBuatEncounter.addActionListener(e -> doBuatEncounter());
        pendekatanRujukan.addActionListener(e -> {
            if (restoringReferralSnapshot) return;
            kosongkanKriteriaRujukan();
            isiAwalKodeTindakanRujuk();
            resetStrataLayanan();
        });
        kosongkanTindakanRujuk.addActionListener(e -> isiKodeTindakanRujuk(""));
        kelompokLayanan.addActionListener(e -> {
            if (memuatKelompok || restoringReferralSnapshot) return;
            kosongkanKriteriaRujukan();
            tampilkanKodeTindakanRujuk("");
            muatProsedurKompetensi(false);
            resetStrataLayanan();
        });
        spesialisKompetensi.addActionListener(e -> {
            if (!memuatPilihanSpesialis && !restoringReferralSnapshot) muatSubspesialis();
        });
        subspesialisKompetensi.addActionListener(e -> {
            if (memuatPilihanSpesialis || restoringReferralSnapshot) return;
            BPJSReferensiRujukanKompetensi.Referensi pilihan =
                    (BPJSReferensiRujukanKompetensi.Referensi) subspesialisKompetensi.getSelectedItem();
            if (pilihan != null) terapkanPoliRujuk(pilihan.kodePoli, pilihan.nama);
        });
        cbProvinsi.addActionListener(e -> {
            if (memasangWilayah || restoringReferralSnapshot) return;
            kodeProvinsiPilihan = wilayahTerpilih().kode;
            pasangKabupaten("");
            clearFaskesResultsAfterCriteriaChange();
        });
        cbKabupatenUi.addActionListener(e -> {
            if (!memasangWilayah && !restoringReferralSnapshot) clearFaskesResultsAfterCriteriaChange();
        });
        jadwalCekStrata.setRepeats(false);
        tblKriteria.addPropertyChangeListener("tableCellEditor", e -> {
            if (e.getNewValue() == null) jadwalkanCekStrata();
        });
        cekStrataLayanan.setText("Cek Strata");
        cekStrataLayanan.addActionListener(e -> {
            if (!commitCriteriaCellEditing()) return;
            if (kelompokLayanan.getItemCount() == 0) {
                isiKelompokLayanan(0);
            } else if (nomorKelompokLayanan() > 0 && prosedurKompetensi.isEmpty() && !memuatProsedur) {
                muatProsedurKompetensi(true);
                if (pendekatanTerpilih() != PendekatanRujukan.TINDAKAN) {
                    resetStrataLayanan();
                    doCekStrataLayanan(true);
                }
            } else {
                resetStrataLayanan();
                doCekStrataLayanan(true);
            }
        });
        jadwalKriteria.setRepeats(false);
        btnCariFaskes.addActionListener(e -> doCariFaskes());
        btnKirim.addActionListener(e -> doKirimRujukan());
        btnCetakSepRujukanUi.addActionListener(
                e -> showSepReferralReportPreview());
        btnCetakSuratRujukanUi.addActionListener(e -> bukaSuratDanResumeRujukan());
        btnHapus.addActionListener(e -> doHapusRujukan());
        btnPulihkanRujukanUi.addActionListener(e -> showRecoverReferralDialog());
        btnResponApi.addActionListener(e -> showApiResponseDialog());
        btnTutup.addActionListener(e -> dispose());
    }

    private void addLabel(String text, int x, int y, int w, int h) {
        widget.Label l = new widget.Label();
        l.setText(text);
        l.setBounds(x, y, w, h);
        panelData.add(l);
    }

    private widget.TextBox roField(int x, int y, int w, int h) {
        widget.TextBox t = new widget.TextBox();
        t.setEditable(false);
        t.setBackground(new java.awt.Color(245, 250, 240));
        t.setBounds(x, y, w, h);
        panelData.add(t);
        return t;
    }

    private widget.Button mkBtn(String text, String icon) {
        widget.Button b = new widget.Button();
        b.setText(text);
        try {
            b.setIcon(new javax.swing.ImageIcon(getClass().getResource(icon)));
        } catch (Exception ignore) {}
        b.setPreferredSize(new Dimension(140, 30));
//        b.setGlassColor(new java.awt.Color(255, 255, 255));
        return b;
    }

    /**
     * Menjaga urutan tombol proses di kiri. Pulihkan dan Respon API ditempatkan
     * berdampingan di sisi kanan agar tidak memutus alur utama rujukan.
     */
    private void setupPanelTombolModern() {
        javax.swing.JPanel panelKiri = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 5, 9));
        javax.swing.JPanel panelKanan = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 9));

        panelKiri.setOpaque(false);
        panelKanan.setOpaque(false);

        panelTombol.removeAll();
        panelTombol.setLayout(new java.awt.BorderLayout());
        panelTombol.setBorder(javax.swing.BorderFactory.createMatteBorder(
                1, 0, 0, 0, new java.awt.Color(226, 232, 240)));

        panelKiri.add(btnCariFaskes);
        panelKiri.add(btnKirim);

        btnCetakSepRujukanUi.setText("Cetak SEP Rujukan");
        try {
            btnCetakSepRujukanUi.setIcon(new javax.swing.ImageIcon(
                    getClass().getResource("/picture/b_print.png")));
        } catch (Exception ignore) {
        }
        btnCetakSepRujukanUi.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 11));
        btnCetakSepRujukanUi.setPreferredSize(
                new java.awt.Dimension(155, 30));
        btnCetakSepRujukanUi.setVisible(false);
        panelKiri.add(btnCetakSepRujukanUi);
        btnCetakSuratRujukanUi.setText("Surat & Resume");
        btnCetakSuratRujukanUi.setFont(btnCetakSepRujukanUi.getFont());
        btnCetakSuratRujukanUi.setIcon(btnCetakSepRujukanUi.getIcon());
        btnCetakSuratRujukanUi.setVisible(false);
        panelKiri.add(btnCetakSuratRujukanUi);

        btnHapus.setVisible(false);
        panelKiri.add(btnHapus);

        btnPulihkanRujukanUi.setText("");
        java.net.URL redoIcon = getClass().getResource("/picture/redo.png");
        btnPulihkanRujukanUi.setIcon(redoIcon == null
                ? new RecoveryButtonIcon(new java.awt.Color(37, 99, 235))
                : new javax.swing.ImageIcon(redoIcon));
        btnPulihkanRujukanUi.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 11));
        btnPulihkanRujukanUi.setPreferredSize(
                new java.awt.Dimension(120, 30));
        btnPulihkanRujukanUi.setToolTipText(
                "Tarik kembali rujukan lama dari BPJS/SATUSEHAT tanpa mengirim ulang");

        panelKiri.add(BtnPrint);
        panelKiri.add(btnTutup);

        btnResponApi.setIcon(new JsonButtonIcon());
        btnResponApi.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        btnResponApi.setToolTipText("Lihat seluruh riwayat respon API dalam format JSON");
        panelKanan.add(btnPulihkanRujukanUi);
        panelKanan.add(btnResponApi);

        panelTombol.add(panelKiri, java.awt.BorderLayout.CENTER);
        panelTombol.add(panelKanan, java.awt.BorderLayout.EAST);
        panelTombol.revalidate();
        panelTombol.repaint();
    }

    private void setupModernPatientForm() {
        if (Boolean.TRUE.equals(panelData.getClientProperty("bpjs.patient.form.modernized"))) {
            return;
        }
        panelData.putClientProperty("bpjs.patient.form.modernized", Boolean.TRUE);

        styleModernPatientComponents();
        tNmDiagnosaRujuk.setEditable(true);
        tNmDiagnosaRujuk.setFocusable(true);
        saranDiagnosa = BPJSRujukanSaranDiagnosa.untukDiagnosaRawatJalan(tNmDiagnosaRujuk,
                this::terapkanDiagnosaRujuk, this::statusInputDiagnosa);
        saranPoli = BPJSRujukanSaranDiagnosa.untukPoli(tNmPoliRujuk,
                this::terapkanPoliRujuk, this::statusInputPoli);
        tNmPoliRujuk.setEditable(true);

        javax.swing.JComponent noRujukanBpjsField = createCopyableReferralField(
                tNoRujukanBpjs, true);
        javax.swing.JComponent noRujukanSatuSehatField = createCopyableReferralField(
                tNoRujukanSatuSehat, false);

        JPanel identityBody = createFormRowsPanel(
                createSingleFormRow(lblPasien, tPasien),
                createSingleFormRow(lblNoRawat, tNoRawat),
                createSingleFormRow(lblNoSep, tNoSep),
                createSingleFormRow(new JLabel("Faskes Perujuk"), new JLabel(akses.getnamars())));
        JPanel identitySatuSehat = createFormRowsPanel(
                createEncounterFormRow(),
                createSingleFormRow(lblIhsPasien, tIdPasienIhs),
                createSingleFormRow(lblIhsDokter, tIdDokterIhs));

        pendekatanRujukan.setModel(new DefaultComboBoxModel<>(PendekatanRujukan.values()));
        pendekatanRujukan.setToolTipText("Pilih alasan rujukan sebelum mengambil referensi BPJS.");
        saranTindakanRujuk = new BPJSRujukanSaranDiagnosa(kodeTindakanRujuk, (kode, nama) -> {
            java.util.Set<String> tindakan = new java.util.LinkedHashSet<>(kodeTindakanTerpilih());
            tindakan.add(kode);
            isiKodeTindakanRujuk(String.join(", ", tindakan));
        }, () -> {
            updateReferralActionState();
            jadwalkanCekStrata();
        }, "Kode ICD-9", "Nama Tindakan", "tindakan ICD-9", 240,
                kata -> cariSaranTindakan(prosedurKompetensi, kata), true);
        kosongkanTindakanRujuk.setText("Kosongkan");
        JPanel panelTindakan = new JPanel(new BorderLayout(4, 0));
        panelTindakan.setOpaque(false);
        panelTindakan.add(denganPlaceholder(kodeTindakanRujuk, "Ketik kode ICD-9 atau nama tindakan"), BorderLayout.CENTER);
        panelTindakan.add(kosongkanTindakanRujuk, BorderLayout.EAST);
        barisTindakanRujuk = createSingleFormRow(new JLabel("Tindakan Medis"), panelTindakan);
        barisTindakanRujuk.setVisible(false);

        strataLayanan.setEditable(false);
        JPanel panelStrata = new JPanel(new BorderLayout(6, 0));
        panelStrata.setOpaque(false);
        panelStrata.add(strataLayanan, BorderLayout.CENTER);
        panelStrata.add(cekStrataLayanan, BorderLayout.EAST);

        styleModernFormInput(cbKabupatenUi, Color.WHITE, new Color(203, 213, 225));
        cbKabupatenUi.setToolTipText("Kabupaten atau kota dari provinsi tujuan, jika tersedia dari BPJS.");
        JPanel jenisBody = createFormRowsPanel(
                createSingleFormRow(lblJnsPelayanan, cbJnsPelayanan),
                createSingleFormRow(lblTipeRujukan, cbTipeRujukan),
                createSingleFormRow(new JLabel("Provinsi Tujuan"), cbProvinsi),
                createSingleFormRow(new JLabel("Kabupaten / Kota Jejaring"), cbKabupatenUi),
                createSingleFormRow(lblTglRujukan, dtTglRujukan),
                createSingleFormRow(lblTglRencana, dtTglRencana));
        JPanel diagnosisBody = createFormRowsPanel(
                createPickerFormRow(lblDiag, tKdDiagnosaRujuk,
                        denganPlaceholder(tNmDiagnosaRujuk, "Ketik kode ICD-10 atau nama diagnosis"),
                        btnPilihDiagnosa),
                createSingleFormRow(new JLabel("Kelompok Layanan"), kelompokLayanan),
                createSingleFormRow(new JLabel("Kriteria Rujukan"), pendekatanRujukan),
                barisTindakanRujuk,
                createPickerFormRow(lblPoli, tKdPoliRujuk,
                        denganPlaceholder(tNmPoliRujuk, "Ketik kode atau nama poli"), btnPilihPoli));
        JPanel kompetensiBody = createFormRowsPanel(
                createSingleFormRow(new JLabel("Strata Layanan"), panelStrata),
                createSingleFormRow(new JLabel("Spesialis RBKP"),
                        denganPlaceholder(spesialisKompetensi, "Pilih spesialis RBKP")),
                createSingleFormRow(new JLabel("Subspesialis RBKP"),
                        denganPlaceholder(subspesialisKompetensi, "Pilih subspesialis RBKP")));

        JPanel ringkasBody = createFormRowsPanel(
                createSingleFormRow(new JLabel("Pelayanan / tipe"), ringkasJenis),
                createSingleFormRow(new JLabel("Wilayah tujuan"), ringkasWilayah),
                createSingleFormRow(new JLabel("Rujukan / rencana"), ringkasTanggal));
        JButton ubahDetail = new JButton("Ubah di Data Klinis");
        ubahDetail.addActionListener(e -> tahapRalan.tampil(BPJSRujukanTahapRalan.KLINIS, true));
        ringkasBody = BPJSRujukanTahapRalan.stack(ringkasBody, createFormRowsPanel(
                createSingleFormRow(new JLabel("Pengaturan"), ubahDetail)));
        periksaResume.addActionListener(e -> periksaStatusResume(true));
        JPanel resumeBody = createFormRowsPanel(
                createSingleFormRow(new JLabel("Sinkronisasi ke SATUSEHAT"), statusResume),
                createSingleFormRow(new JLabel("Lampiran untuk RS tujuan"), statusLampiran),
                createSingleFormRow(new JLabel("Status terkini"), periksaResume));
        JPanel nomorBody = createFormRowsPanel(
                createSingleFormRow(lblNoSep1, noRujukanBpjsField),
                createSingleFormRow(lblNoSep2, noRujukanSatuSehatField));
        JPanel[] bagian = {
            BPJSRujukanTahapRalan.stack(
                    createModernFormCard("Identitas Pasien", "Data dari kunjungan dan SEP", identityBody, true),
                    createModernFormCard("Referensi SATUSEHAT", "Encounter dan identitas IHS", identitySatuSehat, true)),
            BPJSRujukanTahapRalan.stack(
                    createModernFormCard("Jenis Rujukan",
                            "Wilayah tujuan tersedia setelah kriteria BPJS dimuat.", jenisBody, true),
                    createModernFormCard("Diagnosis & Kriteria Rujukan",
                            "Pilih diagnosis, kelompok layanan, lalu kriteria rujukan.", diagnosisBody, true),
                    createModernFormCard("Referensi Kompetensi", "Data dari BPJS", kompetensiBody, true),
                    createModernFormCard("Catatan & Keterangan Rujukan",
                            "Catatan untuk BPJS dan keterangan rujukan untuk SATUSEHAT", createNotesBody(), true)),
            BPJSRujukanTahapRalan.stack(
                    createModernFormCard("Detail Rujukan", "Data dari tahap Data Klinis", ringkasBody, true),
                    frameFaskes),
            BPJSRujukanTahapRalan.stack(
                    createModernFormCard("Status Resume Medis", "Verifikasi berdasarkan respons SATUSEHAT", resumeBody, true),
                    createModernFormCard("Review Rujukan", "Periksa data sebelum mengirim.",
                            BPJSRujukanTahapRalan.stack(ringkasBagian("Pasien", reviewPasien),
                                    ringkasBagian("Rujukan", reviewRujukan), ringkasBagian("Kriteria", reviewKlinis),
                                    ringkasBagian("Catatan", reviewCatatan), nomorBody), true))
        };

        tahapRalan = new BPJSRujukanTahapRalan(bagian, this::ubahTahapRalan,
                indeks -> tahapRalan.gulirKe(indeks, bagian));
        scrollFaskes.setPreferredSize(new Dimension(500, 385));
        frameMain.remove(panelData);
        frameMain.remove(panelTengah);
        panelData.removeAll();
        panelData.setLayout(new BorderLayout());
        panelData.setBackground(new Color(248, 250, 252));
        panelData.setBorder(BorderFactory.createEmptyBorder(14, 16, 12, 16));
        panelData.add(createCardColumn(tahapRalan.pembuka, bagian[0], bagian[1], bagian[2], bagian[3]),
                BorderLayout.CENTER);
        frameMain.add(panelData, BorderLayout.CENTER);
        JPanel navigasi = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 9));
        navigasi.setOpaque(false);
        navigasi.add(tahapRalan.kembali);
        navigasi.add(tahapRalan.lanjut);
        panelTombol.add(navigasi, BorderLayout.WEST);
        JPanel aksi = new JPanel(new BorderLayout());
        aksi.setBackground(new Color(248, 250, 252));
        scrollKeterangan1.setPreferredSize(new Dimension(240, 35));
        aksi.add(scrollKeterangan1, BorderLayout.NORTH);
        aksi.add(panelTombol, BorderLayout.CENTER);
        frameMain.add(aksi, BorderLayout.SOUTH);
        updateStatusProcessStyle(tStatus.getText(), false);
        updateReferralActionState();
    }

    private void ubahTahapRalan(int tahap) {
        btnCariFaskes.setVisible(tahap == BPJSRujukanTahapRalan.RUJUKAN);
        btnKirim.setVisible(tahap == BPJSRujukanTahapRalan.REVIEW);
        if (tahap >= BPJSRujukanTahapRalan.RUJUKAN) isiRingkasanRalan();
        if (tahap == BPJSRujukanTahapRalan.REVIEW) periksaStatusResume(false);
    }

    private static JTextArea bidangRingkasan() {
        JTextArea field = new JTextArea();
        field.setEditable(false);
        field.setOpaque(false);
        field.setLineWrap(true);
        field.setWrapStyleWord(true);
        field.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        field.setForeground(new Color(30, 41, 59));
        field.setBorder(BorderFactory.createEmptyBorder(4, 0, 5, 0));
        return field;
    }

    private JPanel ringkasBagian(String judul, JTextArea data) {
        JLabel label = new JLabel(judul);
        label.setFont(new Font("Segoe UI", Font.BOLD, 13));
        JPanel bagian = new JPanel(new BorderLayout());
        bagian.setBackground(new Color(248, 250, 252));
        bagian.setBorder(BorderFactory.createEmptyBorder(7, 13, 7, 13));
        bagian.add(label, BorderLayout.NORTH);
        bagian.add(data, BorderLayout.CENTER);
        return bagian;
    }

    private void isiRingkasanRalan() {
        String jenis = selectedComboText(cbJnsPelayanan) + " / " + selectedComboText(cbTipeRujukan);
        String wilayah = selectedComboText(cbProvinsi);
        BPJSRujukanJejaringRalan.Wilayah kabupaten = (BPJSRujukanJejaringRalan.Wilayah) cbKabupatenUi.getSelectedItem();
        if (kabupaten != null && !kabupaten.kode.isEmpty()) wilayah += " / " + kabupaten.nama;
        String tanggal = tanggalIso(dtTglRujukan) + " / " + tanggalIso(dtTglRencana);
        ringkasJenis.setText(jenis);
        ringkasWilayah.setText(wilayah.isEmpty() ? "Belum dipilih" : wilayah);
        ringkasTanggal.setText(tanggal);
        reviewPasien.setText("Pasien  " + tPasien.getText() + "\nNo. SEP  " + noSep
                + "\nEncounter  " + encounterRef + "\nIHS pasien  " + idPasienSatuSehat
                + "\nIHS dokter  " + kdDokterSatuSehat);
        int terpilih = getSelectedFaskesModelRow();
        String tujuan = selectedNmppkTujuan.isEmpty() ? "Belum dipilih" : selectedNmppkTujuan;
        String alamat = terpilih < 0 ? "" : alamatFaskesKandidat(terpilih);
        String jadwal = tableValue(modelFaskes, terpilih, 10);
        reviewRujukan.setText(jenis + "\n" + tanggal + "\n" + wilayah + "\nFaskes  " + tujuan
                + (alamat.isEmpty() ? "" : "\nAlamat  " + alamat)
                + (jadwal.isEmpty() || "—".equals(jadwal) ? "" : "\nJadwal  " + jadwal));
        String diagnosis = (kdPenyakitRujuk + " " + nmPenyakitRujuk).trim();
        String kodeTindakan = pendekatanTerpilih() == PendekatanRujukan.TINDAKAN
                ? "\nProsedur  " + kodeTindakanTerkonfirmasi : "";
        reviewKlinis.setText(diagnosis + "\nKelompok  " + selectedComboText(kelompokLayanan)
                + "\nKriteria  " + selectedComboText(pendekatanRujukan) + kodeTindakan
                + "\nPoli  " + kdPoliRujuk + " " + nmPoliRujuk);
        reviewCatatan.setText("BPJS  " + taCatatan.getText()
                + "\nSATUSEHAT  " + firstRecoveryValue(taKeterangan.getText(),
                        selectedNmppkTujuan.isEmpty() ? "" : "Rujukan ke " + selectedNmppkTujuan));
    }

    private List<String> konteksResume() {
        return java.util.Arrays.asList(noRawat, idPasienSatuSehat, encounterRef, activeServiceRequestId,
                selectedKdppkSatuSehatTujuan, noRujukanBPJS, nomorRujukanDiubah);
    }

    private void periksaStatusResume(boolean ulangi) {
        List<String> konteks = konteksResume();
        if (!ulangi && konteks.equals(konteksResume)) return;
        konteksResume = konteks;
        int versi = ++versiResume;
        String pasien = idPasienSatuSehat;
        String encounter = encounterRef;
        String requestId = activeServiceRequestId;
        String tujuan = selectedKdppkSatuSehatTujuan;
        boolean terbit = !noRujukanBPJS.isEmpty() && nomorRujukanDiubah.isEmpty();
        statusResume.setText("Memeriksa resume…");
        statusLampiran.setText(terbit ? "Memeriksa data pendukung…" : "Rujukan belum terbit");
        statusResume.setForeground(new Color(71, 85, 105));
        statusLampiran.setForeground(new Color(71, 85, 105));
        periksaResume.setEnabled(false);
        new SwingWorker<BPJSRujukanResumeRalan.Hasil, Void>() {
            @Override protected BPJSRujukanResumeRalan.Hasil doInBackground() {
                return BPJSRujukanResumeRalan.periksa(BPJSRujukanSatuSehat.this::callSatuSehatRecoveryGet,
                        pasien, encounter, requestId, tujuan, terbit);
            }

            @Override protected void done() {
                if (versi != versiResume) return;
                periksaResume.setEnabled(true);
                if (!konteks.equals(konteksResume())) {
                    konteksResume = Collections.emptyList();
                    if (tahapRalan.aktif() == BPJSRujukanTahapRalan.REVIEW) periksaStatusResume(false);
                    else {
                        statusResume.setText("Belum diperiksa");
                        statusLampiran.setText("Belum diperiksa");
                    }
                    return;
                }
                try {
                    BPJSRujukanResumeRalan.Hasil hasil = get();
                    switch (hasil.sinkron) {
                        case TERVERIFIKASI:
                            statusResume.setText("Resume tersinkron ke SATUSEHAT");
                            statusResume.setForeground(new Color(5, 119, 91));
                            break;
                        case TIDAK_DITEMUKAN:
                            statusResume.setText("Resume final belum ditemukan di SATUSEHAT");
                            break;
                        case IDENTITAS_BELUM_SIAP:
                            statusResume.setText("IHS pasien atau Encounter belum siap");
                            break;
                        default:
                            statusResume.setText("Sinkronisasi belum dapat diverifikasi");
                    }
                    switch (hasil.lampiran) {
                        case REFERENSI_DITEMUKAN:
                            statusLampiran.setText("Referensi ditemukan, akses RS tujuan belum terverifikasi.");
                            break;
                        case TIDAK_DITEMUKAN:
                            statusLampiran.setText("Referensi resume belum ditemukan pada rujukan");
                            break;
                        case RUJUKAN_BELUM_TERBIT:
                            statusLampiran.setText("Rujukan belum terbit");
                            break;
                        default:
                            statusLampiran.setText("Lampiran belum dapat diverifikasi");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ex) {
                    statusResume.setText("Sinkronisasi belum dapat diverifikasi");
                    statusLampiran.setText("Lampiran belum dapat diverifikasi");
                }
            }
        }.execute();
    }

    /**
     * Membungkus field nomor rujukan dengan tombol copy yang tetap berada di
     * dalam garis field. Field asli tetap dipakai sehingga binding lama aman.
     */
    private javax.swing.JComponent createCopyableReferralField(
            final javax.swing.JTextField field, final boolean bpjsNumber) {
        final java.awt.Color background = new java.awt.Color(239, 246, 255);
        final java.awt.Color border = new java.awt.Color(191, 219, 254);

        javax.swing.JPanel wrapper = new javax.swing.JPanel(
                new java.awt.BorderLayout(0, 0)) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                try {
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                            java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(background);
                    g2.fillRoundRect(0, 0, Math.max(0, getWidth() - 1),
                            Math.max(0, getHeight() - 1), 10, 10);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }

            @Override
            protected void paintBorder(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                try {
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                            java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(border);
                    g2.drawRoundRect(0, 0, Math.max(0, getWidth() - 1),
                            Math.max(0, getHeight() - 1), 10, 10);
                } finally {
                    g2.dispose();
                }
            }
        };
        wrapper.setOpaque(false);
        wrapper.setBorder(javax.swing.BorderFactory.createEmptyBorder(1, 1, 1, 1));
        wrapper.setMinimumSize(new java.awt.Dimension(40, 28));
        wrapper.setPreferredSize(new java.awt.Dimension(140, 28));

        field.setOpaque(false);
        field.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 8, 0, 3));
        field.setBackground(background);

        javax.swing.JButton copy = new javax.swing.JButton(
                new javax.swing.ImageIcon(getClass().getResource("/picture/copy_.png")));
        copy.setPreferredSize(new java.awt.Dimension(32, 26));
        copy.setMinimumSize(new java.awt.Dimension(32, 26));
        copy.setMaximumSize(new java.awt.Dimension(32, 26));
        copy.setBackground(background);
        copy.setForeground(new java.awt.Color(37, 99, 235));
        copy.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 4, 0, 5));
        copy.setContentAreaFilled(false);
        copy.setBorderPainted(false);
        copy.setFocusPainted(false);
        copy.setOpaque(false);
        copy.setCursor(java.awt.Cursor.getPredefinedCursor(
                java.awt.Cursor.HAND_CURSOR));
        copy.setToolTipText(bpjsNumber
                ? "Salin No. RJK BPJS" : "Salin No. RJK SatuSehat");
        copy.getAccessibleContext().setAccessibleName(copy.getToolTipText());
        copy.addActionListener(e -> copyReferralNumber(field, copy.getToolTipText()));

        if (bpjsNumber) {
            btnCopyNoRujukanBpjsUi = copy;
        } else {
            btnCopyNoRujukanSatuSehatUi = copy;
        }

        wrapper.add(field, java.awt.BorderLayout.CENTER);
        wrapper.add(copy, java.awt.BorderLayout.EAST);
        return wrapper;
    }

    private void copyReferralNumber(javax.swing.JTextField field, String description) {
        String value = safe(field == null ? "" : field.getText());
        if (value.isEmpty()) {
            showModernToast(this, "Nomor rujukan belum tersedia.",
                    ToastMessage.WARNING, 0);
            return;
        }

        try {
            java.awt.datatransfer.StringSelection selection =
                    new java.awt.datatransfer.StringSelection(value);
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(selection, null);
            showModernToast(this, description + " berhasil: " + value,
                    ToastMessage.SUCCESS, 0);
        } catch (Exception e) {
            showModernToast(this, "Gagal menyalin nomor rujukan: "
                    + safe(e.getMessage()), ToastMessage.ERROR, 0);
        }
    }

    private JPanel createModernFormCard(String title, String subtitle,
            JPanel body, boolean expanded) {
        JPanel card = new EncounterRoundedPanel(new BorderLayout(), Color.WHITE, new Color(226, 232, 240), 17);
        new KartuRujukan(card, title, subtitle, body, null, expanded, () -> true);
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(5, 6, 7, 6));
        body.setOpaque(false);
        return card;
    }

    private JScrollPane createCardColumn(JComponent... cards) {
        JPanel column = new TumpukanKartu();
        column.setBackground(new Color(248, 250, 252));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        for (int i = 0; i < cards.length; i++) {
            JPanel row = new JPanel(new BorderLayout()) {
                @Override public Dimension getMinimumSize() {
                    // GridBag can use minimum sizes when the viewport is narrow.
                    return new Dimension(1, getPreferredSize().height);
                }
            };
            row.setOpaque(false);
            JComponent card = cards[i];
            row.add(card, BorderLayout.CENTER);
            row.setVisible(card.isVisible());
            card.addComponentListener(new ComponentAdapter() {
                @Override public void componentShown(ComponentEvent e) { row.setVisible(true); }
                @Override public void componentHidden(ComponentEvent e) { row.setVisible(false); }
            });
            gbc.gridy = i;
            gbc.insets = new Insets(0, 0, i == cards.length - 1 ? 0 : 8, 0);
            column.add(row, gbc);
        }

        gbc.gridy = cards.length;
        gbc.weighty = 1;
        JPanel spacer = new JPanel();
        spacer.setOpaque(false);
        column.add(spacer, gbc);

        JScrollPane scroll = new JScrollPane(column,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        styleModernScrollPane(scroll);
        scroll.getViewport().setBackground(column.getBackground());
        return scroll;
    }

    private static final class TumpukanKartu extends JPanel implements Scrollable {
        TumpukanKartu() {
            super(new GridBagLayout());
        }

        @Override public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 18;
        }

        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(18, visible.height - 40);
        }

        @Override public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport
                    && getPreferredSize().height <= getParent().getHeight();
        }
    }

    private static final class IkonSegitigaKartu implements Icon {
        private final boolean terbuka;

        IkonSegitigaKartu(boolean terbuka) {
            this.terbuka = terbuka;
        }

        @Override public int getIconWidth() { return 12; }
        @Override public int getIconHeight() { return 12; }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D pensil = (Graphics2D) g.create();
            try {
                pensil.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                pensil.setColor(new Color(30, 64, 175));
                pensil.translate(x, y);
                Polygon bentuk = terbuka
                        ? new Polygon(new int[]{2, 10, 6}, new int[]{4, 4, 9}, 3)
                        : new Polygon(new int[]{4, 4, 9}, new int[]{2, 10, 6}, 3);
                pensil.fillPolygon(bentuk);
            } finally {
                pensil.dispose();
            }
        }
    }

    private static final class KartuRujukan {
        private final JComponent card;
        private final JComponent body;
        private final JLabel subtitle;
        private final JToggleButton toggle;
        private final String title;

        KartuRujukan(JComponent card, String title, String description,
                JComponent body, JComponent badge, boolean expanded,
                java.util.function.BooleanSupplier beforeClose) {
            this.card = card;
            this.body = body;
            this.title = title;

            toggle = new JToggleButton(title);
            toggle.setIcon(new IkonSegitigaKartu(false));
            toggle.setSelectedIcon(new IkonSegitigaKartu(true));
            toggle.setIconTextGap(8);
            toggle.setHorizontalAlignment(SwingConstants.LEFT);
            toggle.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 13));
            toggle.setForeground(new Color(30, 41, 59));
            toggle.setContentAreaFilled(false);
            toggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            toggle.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 6));
            toggle.getAccessibleContext().setAccessibleName(title);
            toggle.addActionListener(e -> {
                boolean open = toggle.isSelected();
                if (!open && !beforeClose.getAsBoolean()) {
                    toggle.setSelected(true);
                    return;
                }
                setExpanded(open, true);
            });

            subtitle = new JLabel(description);
            subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 10));
            subtitle.setForeground(new Color(100, 116, 139));
            subtitle.setBorder(BorderFactory.createEmptyBorder(0, 27, 6, 8));

            JPanel heading = new JPanel(new BorderLayout());
            heading.setOpaque(false);
            heading.add(toggle, BorderLayout.CENTER);
            heading.add(subtitle, BorderLayout.SOUTH);
            if (badge != null) {
                JPanel badgeBox = new JPanel(new GridBagLayout());
                badgeBox.setOpaque(false);
                badgeBox.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 10));
                badgeBox.add(badge);
                heading.add(badgeBox, BorderLayout.EAST);
            }

            card.removeAll();
            card.setLayout(new BorderLayout());
            card.setOpaque(true);
            card.setBackground(Color.WHITE);
            card.setBorder(BorderFactory.createLineBorder(new Color(226, 232, 240)));
            card.setPreferredSize(null);
            card.setMinimumSize(null);
            card.add(heading, BorderLayout.NORTH);
            card.add(body, BorderLayout.CENTER);
            setExpanded(expanded, false);
        }

        void setExpanded(boolean expanded, boolean reveal) {
            toggle.setSelected(expanded);
            toggle.setToolTipText((expanded ? "Tutup " : "Buka ") + title);
            subtitle.setVisible(expanded);
            body.setVisible(expanded);
            card.revalidate();
            card.repaint();
            if (expanded && reveal) {
                SwingUtilities.invokeLater(() -> {
                    if (!body.isVisible()) return;
                    JViewport viewport = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, card);
                    if (viewport == null) return;
                    int height = Math.min(card.getHeight(), viewport.getExtentSize().height);
                    card.scrollRectToVisible(new Rectangle(0, 0, card.getWidth(), height));
                });
            }
        }
    }

    private javax.swing.JPanel createFormRowsPanel(javax.swing.JPanel... rows) {
        javax.swing.JPanel body = new javax.swing.JPanel();
        body.setOpaque(true);
        body.setBackground(java.awt.Color.WHITE);
        body.setLayout(new javax.swing.BoxLayout(body, javax.swing.BoxLayout.Y_AXIS));
        body.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 12, 6, 12));
        for (int i = 0; i < rows.length; i++) {
            body.add(rows[i]);
            if (i < rows.length - 1) {
                body.add(javax.swing.Box.createVerticalStrut(5));
            }
        }
        return body;
    }

    private javax.swing.JPanel createSingleFormRow(javax.swing.JLabel label,
            javax.swing.JComponent component) {
        javax.swing.JPanel row = createBaseFormRow();
        java.awt.GridBagConstraints gbc = baseFormConstraints();
        gbc.gridx = 0;
        gbc.weightx = 0;
        gbc.insets = new java.awt.Insets(0, 0, 0, 8);
        row.add(createFormLabelCell(label), gbc);

        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.gridwidth = 3;
        gbc.fill = java.awt.GridBagConstraints.BOTH;
        gbc.insets = new java.awt.Insets(0, 0, 0, 0);
        row.add(component, gbc);
        return row;
    }

    private javax.swing.JPanel createEncounterFormRow() {
        javax.swing.JPanel row = createBaseFormRow();
        java.awt.GridBagConstraints gbc = baseFormConstraints();
        gbc.gridx = 0;
        gbc.weightx = 0;
        gbc.insets = new java.awt.Insets(0, 0, 0, 8);
        row.add(createFormLabelCell(lblEncounter), gbc);

        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.fill = java.awt.GridBagConstraints.BOTH;
        gbc.insets = new java.awt.Insets(0, 0, 0, 10);
        row.add(tEncounter, gbc);

        gbc.gridx = 2;
        gbc.weightx = 0;
        gbc.gridwidth = 2;
        gbc.insets = new java.awt.Insets(0, 0, 0, 0);
        row.add(btnBuatEncounter, gbc);
        return row;
    }

    private javax.swing.JPanel createPickerFormRow(javax.swing.JLabel label,
            javax.swing.JComponent codeField, javax.swing.JComponent nameField,
            javax.swing.AbstractButton pickerButton) {
        javax.swing.JPanel row = createBaseFormRow();
        java.awt.GridBagConstraints gbc = baseFormConstraints();
        gbc.gridx = 0;
        gbc.weightx = 0;
        gbc.insets = new java.awt.Insets(0, 0, 0, 8);
        row.add(createFormLabelCell(label), gbc);

        gbc.gridx = 1;
        gbc.weightx = 0;
        gbc.fill = java.awt.GridBagConstraints.BOTH;
        gbc.insets = new java.awt.Insets(0, 0, 0, 8);
        codeField.setPreferredSize(new java.awt.Dimension(68, 28));
        codeField.setMinimumSize(new java.awt.Dimension(68, 28));
        codeField.setMaximumSize(new java.awt.Dimension(68, 28));
        row.add(codeField, gbc);

        gbc.gridx = 2;
        gbc.weightx = 1;
        gbc.fill = java.awt.GridBagConstraints.BOTH;
        gbc.insets = new java.awt.Insets(0, 0, 0, 6);
        row.add(nameField, gbc);

        gbc.gridx = 3;
        gbc.weightx = 0;
        gbc.insets = new java.awt.Insets(0, 0, 0, 0);
        row.add(pickerButton, gbc);
        return row;
    }

    private javax.swing.JPanel createBaseFormRow() {
        javax.swing.JPanel row = new javax.swing.JPanel(new java.awt.GridBagLayout());
        row.setOpaque(false);
        row.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        row.setMinimumSize(new java.awt.Dimension(100, 28));
        row.setPreferredSize(new java.awt.Dimension(100, 28));
        row.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 28));
        return row;
    }

    /**
     * Wrapper ini membuat titik awal seluruh textbox/combobox konsisten.
     * JLabel custom Khanza memiliki preferred-size berbeda sesuai panjang teks,
     * sehingga tanpa wrapper setiap baris terlihat bergeser.
     */
    private javax.swing.JPanel createFormLabelCell(javax.swing.JLabel label) {
        javax.swing.JPanel cell = new javax.swing.JPanel(new java.awt.BorderLayout());
        cell.setOpaque(false);
        label.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        label.setForeground(new Color(71, 85, 105));
        label.setHorizontalAlignment(SwingConstants.LEFT);
        label.setVerticalAlignment(SwingConstants.CENTER);
        int width = Math.max(108, label.getFontMetrics(label.getFont()).stringWidth(label.getText()) + 4);
        Dimension size = new Dimension(width, 28);
        cell.setPreferredSize(size);
        cell.setMinimumSize(size);
        cell.setMaximumSize(size);
        cell.add(label, java.awt.BorderLayout.CENTER);
        return cell;
    }

    private java.awt.GridBagConstraints baseFormConstraints() {
        java.awt.GridBagConstraints gbc = new java.awt.GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = java.awt.GridBagConstraints.CENTER;
        gbc.fill = java.awt.GridBagConstraints.HORIZONTAL;
        return gbc;
    }

    private static final int JARAK_CATATAN = 6;
    private static final int JARAK_LABEL_CATATAN = 4;
    private static final int TINGGI_LABEL_CATATAN = 18;

    private javax.swing.JPanel createNotesBody() {
        javax.swing.JPanel body = new javax.swing.JPanel(new java.awt.GridBagLayout());
        body.setBackground(java.awt.Color.WHITE);
        body.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 12, 8, 12));

        javax.swing.JPanel catatanBlock = createTextAreaBlock(lblCatatan, BPJSRujukanInput.catatan(taCatatan));
        javax.swing.JPanel keteranganBlock = createTextAreaBlock(lblKet, BPJSRujukanInput.catatan(taKeterangan));

        java.awt.GridBagConstraints gbc = new java.awt.GridBagConstraints();
        gbc.gridy = 0;
        gbc.weightx = 1;
        gbc.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gbc.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gbc.gridx = 0;
        gbc.insets = new java.awt.Insets(0, 0, JARAK_CATATAN, 0);
        body.add(catatanBlock, gbc);

        gbc.gridy = 1;
        gbc.insets = new java.awt.Insets(0, 0, 0, 0);
        body.add(keteranganBlock, gbc);
        return body;
    }

    private javax.swing.JPanel createTextAreaBlock(javax.swing.JLabel label,
            javax.swing.JScrollPane scroll) {
        javax.swing.JPanel block = new javax.swing.JPanel(new java.awt.BorderLayout(0, JARAK_LABEL_CATATAN));
        block.setOpaque(false);
        label.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        label.setForeground(new java.awt.Color(71, 85, 105));
        label.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        label.setPreferredSize(new java.awt.Dimension(10, TINGGI_LABEL_CATATAN));
        block.add(label, java.awt.BorderLayout.NORTH);
        block.add(scroll, java.awt.BorderLayout.CENTER);
        return block;
    }

    private void styleModernPatientComponents() {
        java.awt.Color white = java.awt.Color.WHITE;
        java.awt.Color readOnly = new java.awt.Color(248, 250, 252);
        java.awt.Color line = new java.awt.Color(203, 213, 225);
        java.awt.Color result = new java.awt.Color(239, 246, 255);
        java.awt.Color resultLine = new java.awt.Color(191, 219, 254);

        styleModernFormInput(tNoRawat, white, line);
        styleModernFormInput(tNmDiagnosaRujuk, white, line);
        styleModernFormInput(cbJnsPelayanan, white, line);
        styleModernFormInput(cbTipeRujukan, white, line);
        styleModernFormInput(pendekatanRujukan, white, line);
        styleModernFormInput(kodeTindakanRujuk, white, line);
        styleModernFormInput(kelompokLayanan, white, line);
        styleModernFormInput(spesialisKompetensi, white, line);
        styleModernFormInput(subspesialisKompetensi, white, line);
        styleModernFormInput(strataLayanan, readOnly, line);
        cekStrataLayanan.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
        styleModernFormInput(cbProvinsi, white, line);

        styleModernFormInput(tNoSep, readOnly, line);
        styleModernFormInput(tPasien, readOnly, line);
        styleModernFormInput(tEncounter, readOnly, line);
        styleModernFormInput(tIdPasienIhs, readOnly, line);
        styleModernFormInput(tIdDokterIhs, readOnly, line);
        styleModernFormInput(tKdDiagnosaRujuk, readOnly, line);
        styleModernFormInput(tKdPoliRujuk, readOnly, line);
        styleModernFormInput(tNmPoliRujuk, white, line);
        styleModernFormInput(tNoRujukanBpjs, result, resultLine);
        styleModernFormInput(tNoRujukanSatuSehat, result, resultLine);

        stylePickerButton(btnPilihDiagnosa);
        stylePickerButton(btnPilihPoli);
        styleEncounterButton();

        styleModernTextArea(taCatatan, scrollCatatan);
        styleModernTextArea(taKeterangan, scrollKeterangan);
        styleModernTextArea(tStatus, scrollKeterangan1);
    }

    private static JComponent denganPlaceholder(JTextField input, String petunjuk) {
        JComponent lapisan = denganPlaceholder(input, petunjuk,
                () -> input.getDocument().getLength() == 0, 0);
        input.getDocument().addDocumentListener(BPJSRujukanInput.onChange(lapisan::repaint));
        return lapisan;
    }

    private static JComponent denganPlaceholder(JComboBox<?> input, String petunjuk) {
        JComponent lapisan = denganPlaceholder(input, petunjuk,
                () -> input.getSelectedItem() == null, 24);
        input.addActionListener(e -> lapisan.repaint());
        input.addPropertyChangeListener("model", e -> lapisan.repaint());
        return lapisan;
    }

    private static JComponent denganPlaceholder(JComponent input, String petunjuk,
            java.util.function.BooleanSupplier kosong, int ruangPanah) {
        input.getAccessibleContext().setAccessibleDescription(petunjuk);
        return new JLayer<>(input, new javax.swing.plaf.LayerUI<JComponent>() {
            @Override public void paint(Graphics graphics, JComponent lapisan) {
                super.paint(graphics, lapisan);
                if (!kosong.getAsBoolean()) return;

                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    Insets insets = input.getInsets();
                    int x = input.getX() + Math.max(8, insets.left);
                    int kanan = input.getX() + input.getWidth() - Math.max(8, insets.right + ruangPanah);
                    g.clipRect(x, input.getY(), Math.max(0, kanan - x), input.getHeight());
                    g.setFont(input.getFont());
                    g.setColor(new Color(100, 116, 139));
                    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    FontMetrics font = g.getFontMetrics();
                    int baseline = input.getY() + (input.getHeight() - font.getHeight()) / 2 + font.getAscent();
                    g.drawString(petunjuk, x, baseline);
                } finally {
                    g.dispose();
                }
            }
        });
    }

    private void styleModernFormInput(javax.swing.JComponent component,
            java.awt.Color background, java.awt.Color borderColor) {
        component.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        component.setForeground(new java.awt.Color(30, 41, 59));
        component.setBackground(background);
        javax.swing.border.Border lineBorder =
                javax.swing.BorderFactory.createLineBorder(borderColor);

        if (component instanceof widget.TextBox) {
            ((widget.TextBox) component).setHorizontalAlignment(SwingConstants.LEFT);
        } else if (component instanceof widget.ComboBox) {
            // Delegate widget menangani bingkai, fokus, dan daftar pilihan.
        } else if (component instanceof javax.swing.text.JTextComponent) {
            component.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    lineBorder,
                    javax.swing.BorderFactory.createEmptyBorder(0, 8, 0, 8)));
            javax.swing.text.JTextComponent textComponent =
                    (javax.swing.text.JTextComponent) component;
            textComponent.setMargin(new java.awt.Insets(0, 0, 0, 0));

            if (textComponent instanceof javax.swing.JTextField) {
                ((javax.swing.JTextField) textComponent).setHorizontalAlignment(
                        javax.swing.SwingConstants.LEFT);
            }
        } else {
            component.setBorder(lineBorder);
        }

        java.awt.Dimension preferred = component.getPreferredSize();
        component.setPreferredSize(new java.awt.Dimension(
                Math.max(40, preferred.width), 28));
        component.setMinimumSize(new java.awt.Dimension(40, 28));
    }

    private void stylePickerButton(javax.swing.AbstractButton button) {
        button.setPreferredSize(new java.awt.Dimension(30, 28));
        button.setMinimumSize(new java.awt.Dimension(30, 28));
        button.setMaximumSize(new java.awt.Dimension(30, 28));
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.setToolTipText("Buka pencarian referensi");
    }

    private void styleEncounterButton() {
        btnBuatEncounter.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        btnBuatEncounter.setForeground(new java.awt.Color(30, 64, 175));
        btnBuatEncounter.setBackground(new java.awt.Color(239, 246, 255));
        btnBuatEncounter.setBorder(javax.swing.BorderFactory.createLineBorder(
                new java.awt.Color(191, 219, 254)));
        btnBuatEncounter.setPreferredSize(new java.awt.Dimension(132, 28));
        btnBuatEncounter.setMinimumSize(new java.awt.Dimension(132, 28));
        btnBuatEncounter.setFocusPainted(false);
        btnBuatEncounter.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        btnBuatEncounter.setCursor(
                java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        btnBuatEncounter.setOpaque(true);
        btnBuatEncounter.setContentAreaFilled(true);
    }

    private void styleModernTextArea(javax.swing.JTextArea textArea,
            javax.swing.JScrollPane scroll) {
        textArea.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        textArea.setForeground(new java.awt.Color(51, 65, 85));
        textArea.setBackground(java.awt.Color.WHITE);
        textArea.setLineWrap(true);
        textArea.setWrapStyleWord(true);
        textArea.setBorder(javax.swing.BorderFactory.createEmptyBorder(5, 7, 5, 7));
        scroll.setVerticalScrollBarPolicy(
                javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.setHorizontalScrollBarPolicy(
                javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        styleModernScrollPane(scroll);
        scroll.setBorder(javax.swing.BorderFactory.createLineBorder(
                new java.awt.Color(203, 213, 225)));
    }

    private void updateStatusProcessStyle(String message, boolean error) {
        java.awt.Color[] colors = resolveProcessStatusColors(message, error);
        java.awt.Color background = colors[0];
        java.awt.Color foreground = colors[1];
        java.awt.Color line = colors[2];

        tStatus.setBackground(background);
        tStatus.setForeground(foreground);
        scrollKeterangan1.getViewport().setBackground(background);
        scrollKeterangan1.setBorder(javax.swing.BorderFactory.createLineBorder(line));
    }

    private boolean isProcessingStatus(String message) {
        String normalized = safe(message).toLowerCase();
        return normalized.contains("memanggil")
                || normalized.contains("mengirim")
                || normalized.contains("menyiapkan")
                || normalized.contains("mencari")
                || normalized.contains("memproses");
    }

    private java.awt.Color[] resolveProcessStatusColors(String message, boolean error) {
        if (error) {
            return new java.awt.Color[]{
                new java.awt.Color(254, 242, 242),
                new java.awt.Color(185, 28, 28),
                new java.awt.Color(254, 202, 202)
            };
        }
        if (isProcessingStatus(message)) {
            return new java.awt.Color[]{
                new java.awt.Color(239, 246, 255),
                new java.awt.Color(30, 64, 175),
                new java.awt.Color(191, 219, 254)
            };
        }
        return new java.awt.Color[]{
            new java.awt.Color(240, 253, 244),
            new java.awt.Color(21, 128, 61),
            new java.awt.Color(187, 247, 208)
        };
    }

    /**
     * Memberi shell visual baru pada popup BPJSCekReferensiPenyakit. Isi,
     * pencarian, tombol, tabel, dan callback popup lama tetap digunakan.
     */
    private void setupModernDiagnosisPopup() {
        try {
            java.awt.Container originalContent = popupPenyakit.getContentPane();
            if (originalContent == null
                    || Boolean.TRUE.equals(popupPenyakit.getRootPane()
                            .getClientProperty("bpjs.diagnosis.modernized"))) {
                return;
            }

            popupPenyakit.getRootPane().putClientProperty("bpjs.diagnosis.modernized", Boolean.TRUE);
            popupPenyakit.setTitle("Referensi Diagnosa VClaim");
            configureRoundedPopupWindow(popupPenyakit, true);
            popupPenyakit.getRootPane().setBorder(
                    javax.swing.BorderFactory.createEmptyBorder());

            javax.swing.JPanel shell = new javax.swing.JPanel(new java.awt.BorderLayout());
            shell.setBackground(java.awt.Color.WHITE);
            shell.setBorder(new RoundedPopupBorder(
                    new java.awt.Color(203, 213, 225)));

            javax.swing.JPanel header = new javax.swing.JPanel(new java.awt.BorderLayout(12, 0));
            header.setBackground(new java.awt.Color(248, 250, 252));
            header.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createMatteBorder(
                            0, 0, 1, 0, new java.awt.Color(226, 232, 240)),
                    javax.swing.BorderFactory.createEmptyBorder(14, 18, 13, 12)));

            javax.swing.JPanel titleBox = new javax.swing.JPanel();
            titleBox.setOpaque(false);
            titleBox.setLayout(new javax.swing.BoxLayout(titleBox, javax.swing.BoxLayout.Y_AXIS));

            javax.swing.JLabel title = new javax.swing.JLabel("Referensi Diagnosa VClaim");
            title.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 15));
            title.setForeground(new java.awt.Color(30, 41, 59));

            javax.swing.JLabel subtitle = new javax.swing.JLabel(
                    "Cari berdasarkan kode ICD-10 atau nama penyakit, lalu pilih diagnosa rujukan.");
            subtitle.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
            subtitle.setForeground(new java.awt.Color(100, 116, 139));
            subtitle.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 0, 0, 0));

            titleBox.add(title);
            titleBox.add(subtitle);

            javax.swing.JButton close = createFlatCloseButton();
            close.setToolTipText("Tutup pencarian diagnosa");
            close.addActionListener(e -> popupPenyakit.dispose());

            header.add(titleBox, java.awt.BorderLayout.CENTER);
            header.add(close, java.awt.BorderLayout.EAST);

            if (originalContent instanceof javax.swing.JComponent) {
                ((javax.swing.JComponent) originalContent).setBorder(
                        javax.swing.BorderFactory.createEmptyBorder(10, 14, 14, 14));
            }

            popupPenyakit.setContentPane(shell);
            shell.add(header, java.awt.BorderLayout.NORTH);
            shell.add(originalContent, java.awt.BorderLayout.CENTER);

            modernizeDiagnosisTree(originalContent);
            styleDiagnosisTable(popupPenyakit.getTable());
            installDialogDragSupport(header, popupPenyakit);
        } catch (Exception e) {
            System.out.println("Gagal memperbarui tampilan popup diagnosa: " + e.getMessage());
        }
    }

    /**
     * Memberi shell visual yang sama pada popup BPJSCekReferensiPoli. Isi,
     * proses pencarian, pemilihan, dan callback popup asli tetap dipakai.
     */
    private void setupModernPoliPopup() {
        try {
            java.awt.Container originalContent = popupPoli.getContentPane();
            if (originalContent == null
                    || Boolean.TRUE.equals(popupPoli.getRootPane()
                            .getClientProperty("bpjs.poli.modernized"))) {
                return;
            }

            popupPoli.getRootPane().putClientProperty("bpjs.poli.modernized", Boolean.TRUE);
            popupPoli.setTitle("Referensi Poli/Unit VClaim");
            configureRoundedPopupWindow(popupPoli, true);
            popupPoli.getRootPane().setBorder(
                    javax.swing.BorderFactory.createEmptyBorder());

            javax.swing.JPanel shell = new javax.swing.JPanel(new java.awt.BorderLayout());
            shell.setBackground(java.awt.Color.WHITE);
            shell.setBorder(new RoundedPopupBorder(
                    new java.awt.Color(203, 213, 225)));

            javax.swing.JPanel header = new javax.swing.JPanel(new java.awt.BorderLayout(12, 0));
            header.setBackground(new java.awt.Color(248, 250, 252));
            header.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createMatteBorder(
                            0, 0, 1, 0, new java.awt.Color(226, 232, 240)),
                    javax.swing.BorderFactory.createEmptyBorder(14, 18, 13, 12)));

            javax.swing.JPanel titleBox = new javax.swing.JPanel();
            titleBox.setOpaque(false);
            titleBox.setLayout(new javax.swing.BoxLayout(titleBox, javax.swing.BoxLayout.Y_AXIS));

            javax.swing.JLabel title = new javax.swing.JLabel("Referensi Poli/Unit VClaim");
            title.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 15));
            title.setForeground(new java.awt.Color(30, 41, 59));

            javax.swing.JLabel subtitle = new javax.swing.JLabel(
                    "Cari berdasarkan kode atau nama poli/unit, lalu pilih tujuan rujukan.");
            subtitle.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
            subtitle.setForeground(new java.awt.Color(100, 116, 139));
            subtitle.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 0, 0, 0));

            titleBox.add(title);
            titleBox.add(subtitle);

            javax.swing.JButton close = createFlatCloseButton();
            close.setToolTipText("Tutup pencarian poli/unit");
            close.addActionListener(e -> popupPoli.dispose());

            header.add(titleBox, java.awt.BorderLayout.CENTER);
            header.add(close, java.awt.BorderLayout.EAST);

            if (originalContent instanceof javax.swing.JComponent) {
                ((javax.swing.JComponent) originalContent).setBorder(
                        javax.swing.BorderFactory.createEmptyBorder(10, 14, 14, 14));
            }

            popupPoli.setContentPane(shell);
            shell.add(header, java.awt.BorderLayout.NORTH);
            shell.add(originalContent, java.awt.BorderLayout.CENTER);

            modernizeDiagnosisTree(originalContent);
            styleDiagnosisTable(popupPoli.getTable());
            installDialogDragSupport(header, popupPoli);
        } catch (Exception e) {
            System.out.println("Gagal memperbarui tampilan popup poli: " + e.getMessage());
        }
    }

    private void modernizeDiagnosisTree(java.awt.Component component) {
        if (component == null) return;

        if (component instanceof javax.swing.JComponent) {
            javax.swing.JComponent jc = (javax.swing.JComponent) component;
            javax.swing.border.Border border = jc.getBorder();
            if (border instanceof javax.swing.border.TitledBorder) {
                String borderTitle = ((javax.swing.border.TitledBorder) border).getTitle();
                if (borderTitle != null) {
                    String normalizedTitle = borderTitle.toLowerCase();
                    if (normalizedTitle.contains("pencarian data referensi diagnosa")
                            || normalizedTitle.contains("pencarian data referensi poli")
                            || normalizedTitle.contains("pencarian data referensi unit")) {
                        jc.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 0, 0));
                    }
                }
            }
        }

        if (component instanceof javax.swing.JLabel) {
            component.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
            component.setForeground(new java.awt.Color(51, 65, 85));
        } else if (component instanceof javax.swing.AbstractButton) {
            component.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        } else if (component instanceof javax.swing.text.JTextComponent) {
            component.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        } else if (component instanceof javax.swing.JComboBox) {
            component.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        }

        if (component instanceof javax.swing.JPanel) {
            ((javax.swing.JPanel) component).setBackground(java.awt.Color.WHITE);
        }

        if (component instanceof java.awt.Container) {
            for (java.awt.Component child : ((java.awt.Container) component).getComponents()) {
                modernizeDiagnosisTree(child);
            }
        }
    }

    private void styleDiagnosisTable(javax.swing.JTable table) {
        if (table == null) return;

        table.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
        table.setRowHeight(28);
        table.setBackground(java.awt.Color.WHITE);
        table.setForeground(new java.awt.Color(30, 41, 59));
        table.setSelectionBackground(new java.awt.Color(219, 234, 254));
        table.setSelectionForeground(new java.awt.Color(30, 64, 175));
        table.setGridColor(new java.awt.Color(241, 245, 249));
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setIntercellSpacing(new java.awt.Dimension(0, 1));

        if (table.getTableHeader() != null) {
            table.getTableHeader().setFont(
                    new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
            table.getTableHeader().setBackground(new java.awt.Color(241, 245, 249));
            table.getTableHeader().setForeground(new java.awt.Color(51, 65, 85));
            table.getTableHeader().setPreferredSize(new java.awt.Dimension(0, 30));
            table.getTableHeader().setReorderingAllowed(false);
        }

        java.awt.Container parent = table.getParent();
        while (parent != null && !(parent instanceof javax.swing.JScrollPane)) {
            parent = parent.getParent();
        }
        if (parent instanceof javax.swing.JScrollPane) {
            ((javax.swing.JScrollPane) parent).setBorder(
                    javax.swing.BorderFactory.createLineBorder(new java.awt.Color(226, 232, 240)));
        }
    }

    private javax.swing.JButton createFlatCloseButton() {
        javax.swing.JButton close = new javax.swing.JButton("\u00d7");
        close.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 18));
        close.setForeground(new java.awt.Color(100, 116, 139));
        close.setPreferredSize(new java.awt.Dimension(32, 28));
        close.setMargin(new java.awt.Insets(0, 0, 2, 0));
        close.setFocusPainted(false);
        close.setBorderPainted(false);
        close.setContentAreaFilled(false);
        close.setOpaque(false);
        close.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return close;
    }

    private void installDialogDragSupport(javax.swing.JComponent handle, final java.awt.Window window) {
        final java.awt.Point[] pressedAt = {null};
        handle.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent e) {
                pressedAt[0] = e.getPoint();
            }
        });
        handle.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
            @Override
            public void mouseDragged(java.awt.event.MouseEvent e) {
                if (pressedAt[0] != null) {
                    java.awt.Point screen = e.getLocationOnScreen();
                    window.setLocation(screen.x - pressedAt[0].x, screen.y - pressedAt[0].y);
                }
            }
        });
    }

    // =================================================================
    //  MODAL BACKDROP BLUR
    // =================================================================

    /**
     * Menangani dialog standar (termasuk JOptionPane) yang dibuka dari form ini.
     * JWindow milik toast sengaja tidak diproses supaya toast tetap ringan dan
     * tidak membuat form utama ikut blur.
     */
    private void setupPopupBlurEffect() {
        addWindowFocusListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowLostFocus(java.awt.event.WindowEvent e) {
                java.awt.Window popup = e.getOppositeWindow();
                if (popup instanceof java.awt.Dialog
                        && popup != BPJSRujukanSatuSehat.this) {
                    if (popup instanceof javax.swing.JDialog) {
                        configureRoundedPopupWindow(
                                (javax.swing.JDialog) popup, false);
                    }
                    setMainFormBlurred(true);
                }
            }

            @Override
            public void windowGainedFocus(java.awt.event.WindowEvent e) {
                setMainFormBlurred(false);
            }
        });
    }

    /**
     * Menampilkan dialog modal dengan backdrop yang sudah blur sebelum dialog
     * terlihat. Pemulihan di finally menjamin glass pane tidak tertinggal.
     */
    private void showModalDialogWithBlur(javax.swing.JDialog dialog) {
        if (dialog == null) return;

        setMainFormBlurred(true);
        try {
            dialog.setVisible(true);
        } finally {
            setMainFormBlurred(false);
        }
    }

    private void setMainFormBlurred(boolean blurred) {
        javax.swing.JRootPane root = getRootPane();
        if (root == null) return;

        if (blurred) {
            if (mainFormBlurActive) return;

            java.awt.image.BufferedImage snapshot = createBlurredMainSnapshot(root);
            if (snapshot == null) return;

            previousMainGlassPane = root.getGlassPane();
            previousMainGlassPaneVisible = previousMainGlassPane != null
                    && previousMainGlassPane.isVisible();

            MainFormBlurPane blurPane = new MainFormBlurPane(snapshot);
            root.setGlassPane(blurPane);
            mainFormBlurActive = true;
            blurPane.setVisible(true);
            root.repaint();
            return;
        }

        if (!mainFormBlurActive) return;

        java.awt.Component activeGlassPane = root.getGlassPane();
        if (activeGlassPane != null) {
            activeGlassPane.setVisible(false);
        }

        if (previousMainGlassPane != null) {
            root.setGlassPane(previousMainGlassPane);
            previousMainGlassPane.setVisible(previousMainGlassPaneVisible);
        }

        mainFormBlurActive = false;
        previousMainGlassPane = null;
        previousMainGlassPaneVisible = false;
        root.repaint();
    }

    /**
     * Membuat snapshot lalu menerapkan Gaussian blur separable pada resolusi
     * asli. Tidak ada lagi pembesaran gambar kecil yang membuat teks terlihat
     * pecah atau seperti kotak-kotak.
     */
    private java.awt.image.BufferedImage createBlurredMainSnapshot(
            javax.swing.JRootPane root) {
        int width = root.getWidth();
        int height = root.getHeight();
        if (width <= 0 || height <= 0) return null;

        java.awt.image.BufferedImage source = new java.awt.image.BufferedImage(
                width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D sourceGraphics = source.createGraphics();
        try {
            sourceGraphics.setRenderingHint(
                    java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            root.paintAll(sourceGraphics);
        } finally {
            sourceGraphics.dispose();
        }
        return applyGaussianBlur(source, 6, 3.25d);
    }

    /**
     * Gaussian blur dua tahap (horizontal lalu vertikal). Sampling pada tepi
     * memakai koordinat terdekat agar tidak meninggalkan garis tajam di pinggir.
     */
    private java.awt.image.BufferedImage applyGaussianBlur(
            java.awt.image.BufferedImage source, int radius, double sigma) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] input = source.getRGB(0, 0, width, height, null, 0, width);
        int[] horizontal = new int[input.length];
        int[] output = new int[input.length];
        double[] kernel = createGaussianKernel(radius, sigma);

        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                double alpha = 0d;
                double red = 0d;
                double green = 0d;
                double blue = 0d;

                for (int k = -radius; k <= radius; k++) {
                    int sampleX = Math.max(0, Math.min(width - 1, x + k));
                    int argb = input[rowOffset + sampleX];
                    double weight = kernel[k + radius];
                    alpha += ((argb >>> 24) & 0xff) * weight;
                    red += ((argb >>> 16) & 0xff) * weight;
                    green += ((argb >>> 8) & 0xff) * weight;
                    blue += (argb & 0xff) * weight;
                }

                horizontal[rowOffset + x] =
                        (clampColor(alpha) << 24)
                        | (clampColor(red) << 16)
                        | (clampColor(green) << 8)
                        | clampColor(blue);
            }
        }

        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                double alpha = 0d;
                double red = 0d;
                double green = 0d;
                double blue = 0d;

                for (int k = -radius; k <= radius; k++) {
                    int sampleY = Math.max(0, Math.min(height - 1, y + k));
                    int argb = horizontal[(sampleY * width) + x];
                    double weight = kernel[k + radius];
                    alpha += ((argb >>> 24) & 0xff) * weight;
                    red += ((argb >>> 16) & 0xff) * weight;
                    green += ((argb >>> 8) & 0xff) * weight;
                    blue += (argb & 0xff) * weight;
                }

                output[rowOffset + x] =
                        (clampColor(alpha) << 24)
                        | (clampColor(red) << 16)
                        | (clampColor(green) << 8)
                        | clampColor(blue);
            }
        }

        java.awt.image.BufferedImage blurred = new java.awt.image.BufferedImage(
                width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        blurred.setRGB(0, 0, width, height, output, 0, width);
        return blurred;
    }

    private double[] createGaussianKernel(int radius, double sigma) {
        double[] kernel = new double[(radius * 2) + 1];
        double total = 0d;
        double sigmaFactor = 2d * sigma * sigma;

        for (int i = -radius; i <= radius; i++) {
            double value = Math.exp(-(i * i) / sigmaFactor);
            kernel[i + radius] = value;
            total += value;
        }

        for (int i = 0; i < kernel.length; i++) {
            kernel[i] /= total;
        }
        return kernel;
    }

    private int clampColor(double value) {
        return Math.max(0, Math.min(255, (int) Math.round(value)));
    }

    /**
     * Membulatkan bentuk window popup tanpa menyentuh isi ataupun event di
     * dalamnya. Dialog standar yang sudah displayable tetap diperlakukan aman:
     * bentuk dibulatkan bila platform mendukung, tanpa memaksa dekorasinya.
     */
    private static void configureRoundedPopupWindow(
            final javax.swing.JDialog dialog, boolean forceUndecorated) {
        if (dialog == null) return;

        if (forceUndecorated && !dialog.isUndecorated()
                && !dialog.isDisplayable()) {
            dialog.setUndecorated(true);
        }

        if (dialog.isUndecorated()) {
            try {
                dialog.setBackground(new java.awt.Color(0, 0, 0, 0));
            } catch (Exception ignored) {
                // Beberapa remote desktop tidak mendukung transparansi window.
            }
        }

        if (!Boolean.TRUE.equals(dialog.getRootPane()
                .getClientProperty("bpjs.popup.rounded-shape"))) {
            dialog.getRootPane().putClientProperty(
                    "bpjs.popup.rounded-shape", Boolean.TRUE);
            dialog.addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentShown(java.awt.event.ComponentEvent e) {
                    applyRoundedPopupShape(dialog);
                }

                @Override
                public void componentResized(java.awt.event.ComponentEvent e) {
                    applyRoundedPopupShape(dialog);
                }
            });
        }
        applyRoundedPopupShape(dialog);
    }

    private static void applyRoundedPopupShape(java.awt.Window popup) {
        if (popup == null || popup.getWidth() <= 0 || popup.getHeight() <= 0) {
            return;
        }
        try {
            popup.setShape(new java.awt.geom.RoundRectangle2D.Double(
                    0, 0, popup.getWidth(), popup.getHeight(),
                    POPUP_CORNER_RADIUS, POPUP_CORNER_RADIUS));
        } catch (Exception ignored) {
            // Fallback aman: popup tetap tampil normal pada platform lama.
        }
    }

    /** Border anti-aliased yang mengikuti bentuk keempat sudut popup. */
    private static final class RoundedPopupBorder
            extends javax.swing.border.AbstractBorder {
        private final java.awt.Color color;

        RoundedPopupBorder(java.awt.Color color) {
            this.color = color;
        }

        @Override
        public java.awt.Insets getBorderInsets(java.awt.Component c) {
            return new java.awt.Insets(1, 1, 1, 1);
        }

        @Override
        public java.awt.Insets getBorderInsets(
                java.awt.Component c, java.awt.Insets insets) {
            insets.top = 1;
            insets.left = 1;
            insets.bottom = 1;
            insets.right = 1;
            return insets;
        }

        @Override
        public void paintBorder(java.awt.Component c, java.awt.Graphics g,
                int x, int y, int width, int height) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            try {
                g2.setRenderingHint(
                        java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(color);
                g2.drawRoundRect(x, y, width - 1, height - 1,
                        POPUP_CORNER_RADIUS, POPUP_CORNER_RADIUS);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public boolean isBorderOpaque() {
            return false;
        }
    }

    private static final class MainFormBlurPane extends javax.swing.JComponent {
        private final java.awt.image.BufferedImage snapshot;

        MainFormBlurPane(java.awt.image.BufferedImage snapshot) {
            this.snapshot = snapshot;
            setOpaque(false);

            // Glass pane juga menahan interaksi bila suatu saat dialog dipakai
            // secara modeless, tanpa mengubah enabled-state komponen utama.
            addMouseListener(new java.awt.event.MouseAdapter() {});
            addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {});
            addMouseWheelListener(e -> e.consume());
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            super.paintComponent(g);
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            try {
                g2.setRenderingHint(
                        java.awt.RenderingHints.KEY_INTERPOLATION,
                        java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g2.drawImage(snapshot, 0, 0, getWidth(), getHeight(), null);

                // Tint tipis membantu popup putih tetap menonjol tanpa membuat
                // form utama terlihat gelap berlebihan.
                g2.setColor(new java.awt.Color(15, 23, 42, 30));
                g2.fillRect(0, 0, getWidth(), getHeight());
            } finally {
                g2.dispose();
            }
        }
    }

    // =================================================================
    //  DIALOG RESPON API (riwayat lengkap selama sesi form, read-only)
    // =================================================================
    private void catatTransaksiRujukan(com.fasterxml.jackson.databind.node.ObjectNode detail) {
        catatTransaksiRujukan(noRawat, detail);
    }

    private void catatTransaksiRujukan(String rawat, com.fasterxml.jackson.databind.node.ObjectNode detail) {
        Runnable tampilkan = () -> {
            if (!java.util.Objects.equals(rawat, noRawat)) return;
            String url = detail.path("url").asText();
            String sumber = "BPJS/SISRUTE - " + url.substring(url.lastIndexOf('/') + 1);
            if (url.contains("/Referensi/kelompoklayanan")) sumber = "BPJS - Referensi Kelompok Layanan";
            else if (url.contains("/Referensi/strata")) sumber = "BPJS - Referensi Strata Layanan";
            else if (url.contains("/Referensi/prosedur/")) sumber = "BPJS - Referensi Prosedur";
            else if (url.contains("/Referensi/spesialis/")) sumber = "BPJS - Referensi Spesialis";
            else if (url.contains("/Referensi/subspesialis/")) sumber = "BPJS - Referensi Subspesialis";
            try {
                storeApiResponse(sumber, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(detail),
                        !"SUKSES".equals(detail.path("status").asText()), detail.path("waktuResponseWITA").asText());
            } catch (java.io.IOException ex) {
                storeApiResponse(sumber, detail.toString(), !"SUKSES".equals(detail.path("status").asText()));
            }
        };
        if (SwingUtilities.isEventDispatchThread()) tampilkan.run();
        else SwingUtilities.invokeLater(tampilkan);
    }

    private void rememberApiException(String source, Exception exception) {
        String responseBody = extractApiErrorBody(exception);
        if (!responseBody.isEmpty()) {
            String formatted = responseBody;
            try {
                formatted = mapper.writerWithDefaultPrettyPrinter()
                        .writeValueAsString(mapper.readTree(responseBody));
            } catch (Exception ignored) {
                // Body non-JSON tetap ditampilkan apa adanya di riwayat.
            }
            storeApiResponse(source, formatted, true);
            return;
        }

        String formatted;
        try {
            com.fasterxml.jackson.databind.node.ObjectNode error = mapper.createObjectNode();
            error.put("status", "ERROR");
            error.put("exception", exception == null
                    ? "Exception"
                    : exception.getClass().getSimpleName());
            error.put("message", exception == null ? "" : safe(exception.getMessage()));
            formatted = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(error);
        } catch (Exception ignored) {
            formatted = "{\n  \"status\" : \"ERROR\"\n}";
        }
        storeApiResponse(source, formatted, true);
    }

    private void storeApiResponse(String source, String json, boolean error) {
        storeApiResponse(source, json, error, "");
    }

    private void storeApiResponse(String source, String json, boolean error,
            String responseTime) {
        lastApiResponseSource = safe(source);
        lastApiResponseTime = safe(responseTime).isEmpty()
                ? new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss")
                        .format(new java.util.Date())
                : safe(responseTime);
        lastApiResponseJson = json == null ? "" : json.trim();
        lastApiResponseError = error;
        apiResponseHistory.add(new ApiResponseEntry(
                lastApiResponseSource,
                lastApiResponseTime,
                lastApiResponseJson,
                lastApiResponseError));
        persistActiveResponseHistoryQuietly();
    }

    /** Memperbarui riwayat jika rujukan aktif sudah memiliki snapshot. */
    private void persistActiveResponseHistoryQuietly() {
        if (tNoRujukanBpjs == null
                || safe(tNoRujukanBpjs.getText()).isEmpty()
                || safe(noRawat).isEmpty()) {
            return;
        }
        String sql = "UPDATE " + SNAPSHOT_TABLE
                + " SET response_api_json=?,updated_at=? WHERE no_rawat=?";
        try (PreparedStatement statement = koneksi.prepareStatement(sql)) {
            statement.setString(1, buildApiResponseHistoryJson());
            statement.setTimestamp(2, new java.sql.Timestamp(
                    System.currentTimeMillis()));
            statement.setString(3, noRawat);
            statement.executeUpdate();
        } catch (Exception ex) {
            // Respons API tetap tersedia di memori sesi. Kegagalan update kecil
            // ini tidak boleh menutupi hasil utama panggilan API.
            System.out.println("Gagal memperbarui riwayat API snapshot: " + ex);
        }
    }

    private String apiResponsePositionLabel(int index) {
        int size = apiResponseHistory.size();
        if (size == 1) return "AWAL & TERAKHIR";
        if (index == 0) return "AWAL";
        if (index == size - 1) return "TERAKHIR";
        return "";
    }

    private String buildApiResponseHistoryJson() {
        if (apiResponseHistory.isEmpty()) {
            return "{\n  \"message\" : \"Belum ada respon API pada sesi ini\"\n}";
        }

        try {
            com.fasterxml.jackson.databind.node.ObjectNode root = mapper.createObjectNode();
            root.put("jumlahRespon", apiResponseHistory.size());
            com.fasterxml.jackson.databind.node.ArrayNode history = root.putArray("riwayat");

            // Urutan kronologis memudahkan melihat respons awal sampai terakhir.
            for (int i = 0; i < apiResponseHistory.size(); i++) {
                ApiResponseEntry entry = apiResponseHistory.get(i);
                com.fasterxml.jackson.databind.node.ObjectNode item = history.addObject();
                item.put("urutan", i + 1);
                item.put("penanda", apiResponsePositionLabel(i));
                item.put("waktu", entry.time);
                item.put("sumber", entry.source);
                item.put("status", entry.error ? "GAGAL" : "BERHASIL");
                try {
                    item.set("response", mapper.readTree(entry.json));
                } catch (Exception ignored) {
                    item.put("response", entry.json);
                }
            }
            return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
        } catch (Exception e) {
            return lastApiResponseJson;
        }
    }

    private String extractApiErrorBody(Exception exception) {
        if (exception == null) return "";
        try {
            java.lang.reflect.Method method = exception.getClass()
                    .getMethod("getResponseBodyAsString");
            Object value = method.invoke(exception);
            return value == null ? "" : value.toString().trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    private boolean responseLooksError(JsonNode response) {
        if (response == null || response.isNull() || response.isMissingNode()) return true;
        if (response.has("fault") || response.has("error") || response.has("errors")) return true;

        String resourceType = response.path("resourceType").asText();
        if ("OperationOutcome".equalsIgnoreCase(resourceType)) {
            JsonNode issues = response.path("issue");
            if (issues.isArray()) {
                for (JsonNode issue : issues) {
                    String severity = issue.path("severity").asText();
                    if ("error".equalsIgnoreCase(severity)
                            || "fatal".equalsIgnoreCase(severity)) {
                        return true;
                    }
                }
            }
        }

        String code = response.path("metaData").path("code").asText().trim();
        if (!code.isEmpty()
                && !("200".equals(code) || "201".equals(code) || "1".equals(code))) {
            return true;
        }
        return false;
    }

    private void showApiResponseDialog() {
        showApiResponseDialog(null);
    }

    private void showApiResponseDialog(ApiResponseEntry pilihan) {
        final java.awt.Color primaryBlue = new java.awt.Color(37, 99, 235);
        final java.awt.Color pageColor = new java.awt.Color(248, 250, 252);
        final java.awt.Color lineColor = new java.awt.Color(226, 232, 240);
        final java.awt.Color textColor = new java.awt.Color(30, 41, 59);
        final java.awt.Color mutedColor = new java.awt.Color(100, 116, 139);

        final javax.swing.JDialog dialog = new javax.swing.JDialog(this, true);
        dialog.setUndecorated(true);
        configureRoundedPopupWindow(dialog, true);
        dialog.setTitle("Respon API BPJS & SATUSEHAT");
        dialog.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);

        javax.swing.JPanel root = new javax.swing.JPanel(new java.awt.BorderLayout());
        root.setBackground(pageColor);
        root.setBorder(new RoundedPopupBorder(new java.awt.Color(203, 213, 225)));

        javax.swing.JPanel header = new javax.swing.JPanel(new java.awt.BorderLayout(12, 0));
        header.setBackground(java.awt.Color.WHITE);
        header.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(
                        0, 0, 3, 0, primaryBlue),
                javax.swing.BorderFactory.createEmptyBorder(13, 18, 12, 12)));

        javax.swing.JPanel heading = new javax.swing.JPanel();
        heading.setOpaque(false);
        heading.setLayout(new javax.swing.BoxLayout(heading, javax.swing.BoxLayout.Y_AXIS));

        javax.swing.JPanel titleRow = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        titleRow.setOpaque(false);

        javax.swing.JLabel title = new javax.swing.JLabel(
                "Riwayat Request & Respons API");
        title.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 16));
        title.setForeground(textColor);

        javax.swing.JLabel badge = new javax.swing.JLabel(
                apiResponseHistory.size() + " RESPONSE");
        badge.setOpaque(true);
        badge.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 10));
        badge.setForeground(java.awt.Color.WHITE);
        badge.setBackground(primaryBlue);
        badge.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 8, 3, 8));

        titleRow.add(title);
        titleRow.add(badge);

        javax.swing.JLabel subtitle = new javax.swing.JLabel(
                "BPJS / SATUSEHAT  \u2022  urutan waktu dari respons awal sampai terakhir");
        subtitle.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        subtitle.setForeground(mutedColor);
        subtitle.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 0, 0, 0));

        heading.add(titleRow);
        heading.add(subtitle);

        javax.swing.JButton closeHeader = createFlatCloseButton();
        closeHeader.setToolTipText("Tutup");
        closeHeader.setForeground(mutedColor);
        closeHeader.addActionListener(e -> dialog.dispose());

        header.add(heading, java.awt.BorderLayout.CENTER);
        header.add(closeHeader, java.awt.BorderLayout.EAST);

        javax.swing.JTabbedPane tabsHttp = new javax.swing.JTabbedPane();
        javax.swing.JScrollPane bodyScroll = buatPanelJsonApi(lineColor);
        javax.swing.JScrollPane headersScroll = buatPanelJsonApi(lineColor);
        javax.swing.JScrollPane requestScroll = buatPanelJsonApi(lineColor);
        javax.swing.JScrollPane detailScroll = buatPanelJsonApi(lineColor);
        javax.swing.JScrollPane logDatabaseScroll = buatPanelJsonApi(lineColor);
        tabsHttp.addTab("Body", bodyScroll);
        tabsHttp.addTab("Headers", headersScroll);
        tabsHttp.addTab("Request", requestScroll);
        tabsHttp.addTab("Detail HTTP", detailScroll);
        tabsHttp.addTab("Log Database", logDatabaseScroll);
        tabsHttp.setEnabledAt(1, false);
        tabsHttp.setEnabledAt(2, false);

        javax.swing.JLabel responseSource = new javax.swing.JLabel("Belum ada respons API");
        responseSource.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 12));
        responseSource.setForeground(textColor);

        javax.swing.JLabel responseTime = new javax.swing.JLabel("-");
        responseTime.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 10));
        responseTime.setForeground(mutedColor);

        javax.swing.JLabel responseStatus = new javax.swing.JLabel("BELUM ADA");
        responseStatus.setOpaque(true);
        responseStatus.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        responseStatus.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 10));
        responseStatus.setForeground(new java.awt.Color(90, 90, 90));
        responseStatus.setBackground(new java.awt.Color(232, 232, 232));
        responseStatus.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 9, 4, 9));

        javax.swing.JPanel responseIdentity = new javax.swing.JPanel();
        responseIdentity.setOpaque(false);
        responseIdentity.setLayout(new javax.swing.BoxLayout(
                responseIdentity, javax.swing.BoxLayout.Y_AXIS));
        responseIdentity.add(responseSource);
        responseIdentity.add(responseTime);

        javax.swing.JTextField responseEndpoint = new javax.swing.JTextField();
        responseEndpoint.setEditable(false);
        responseEndpoint.setBackground(java.awt.Color.WHITE);
        responseEndpoint.setForeground(textColor);
        responseEndpoint.setBorder(javax.swing.BorderFactory.createEmptyBorder(5, 10, 5, 10));

        javax.swing.JPanel responseToolbar = new javax.swing.JPanel(
                new java.awt.BorderLayout(14, 0));
        responseToolbar.setBackground(java.awt.Color.WHITE);
        responseToolbar.setBorder(javax.swing.BorderFactory.createMatteBorder(
                0, 0, 1, 0, lineColor));
        responseIdentity.setBorder(javax.swing.BorderFactory.createEmptyBorder(5, 10, 5, 0));
        responseToolbar.add(responseEndpoint, java.awt.BorderLayout.SOUTH);
        responseToolbar.add(responseIdentity, java.awt.BorderLayout.CENTER);

        javax.swing.JPanel statusBox = new javax.swing.JPanel(new java.awt.GridBagLayout());
        statusBox.setOpaque(false);
        statusBox.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 0, 10));
        statusBox.add(responseStatus);
        responseToolbar.add(statusBox, java.awt.BorderLayout.EAST);

        javax.swing.DefaultListModel<ApiResponseEntry> historyModel =
                new javax.swing.DefaultListModel<>();
        for (ApiResponseEntry entry : apiResponseHistory) {
            historyModel.addElement(entry);
        }

        javax.swing.JList<ApiResponseEntry> historyList =
                new javax.swing.JList<>(historyModel);
        historyList.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        historyList.setBackground(java.awt.Color.WHITE);
        historyList.setForeground(textColor);
        historyList.setFixedCellHeight(74);
        historyList.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 0, 4, 0));
        historyList.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(
                    javax.swing.JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                javax.swing.JLabel label = (javax.swing.JLabel) super
                        .getListCellRendererComponent(
                                list, value, index, isSelected, cellHasFocus);
                ApiResponseEntry entry = (ApiResponseEntry) value;
                String marker = apiResponsePositionLabel(index);
                String markerText = marker.isEmpty() ? "" : "  \u2022  " + marker;
                String statusText = entry.error ? "GAGAL" : "BERHASIL";
                String statusColor = entry.error ? "#b91c1c" : "#15803d";
                label.setText("<html><b><font color='#2563eb'>#"
                        + String.format("%02d", index + 1) + markerText
                        + "</font></b><br><font color='#1e293b'>"
                        + escapeHtml(entry.source)
                        + "</font><br><font color='#64748b'>"
                        + entry.time + "  \u2022  </font><font color='"
                        + statusColor + "'>" + statusText + "</font></html>");
                label.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
                label.setBackground(isSelected
                        ? new java.awt.Color(219, 234, 254)
                        : java.awt.Color.WHITE);
                label.setForeground(textColor);
                label.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                        javax.swing.BorderFactory.createMatteBorder(
                                0, isSelected ? 4 : 0, 1, 0,
                                isSelected ? primaryBlue : lineColor),
                        javax.swing.BorderFactory.createEmptyBorder(
                                7, isSelected ? 8 : 12, 7, 8)));
                return label;
            }
        });

        javax.swing.JLabel historyTitle = new javax.swing.JLabel(
                "HISTORY  (" + apiResponseHistory.size() + ")");
        historyTitle.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        historyTitle.setForeground(textColor);
        historyTitle.setBorder(javax.swing.BorderFactory.createEmptyBorder(10, 12, 9, 8));

        javax.swing.JScrollPane historyScroll = new javax.swing.JScrollPane(historyList);
        historyScroll.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        historyScroll.getViewport().setBackground(java.awt.Color.WHITE);
        historyScroll.getVerticalScrollBar().setUnitIncrement(16);

        javax.swing.JPanel historyPanel = new javax.swing.JPanel(new java.awt.BorderLayout());
        historyPanel.setBackground(java.awt.Color.WHITE);
        historyPanel.setBorder(javax.swing.BorderFactory.createMatteBorder(
                0, 0, 0, 1, lineColor));
        historyPanel.setMinimumSize(new java.awt.Dimension(245, 100));
        historyPanel.setPreferredSize(new java.awt.Dimension(275, 100));
        historyPanel.add(historyTitle, java.awt.BorderLayout.NORTH);
        historyPanel.add(historyScroll, java.awt.BorderLayout.CENTER);

        javax.swing.JPanel responsePanel = new javax.swing.JPanel(new java.awt.BorderLayout());
        responsePanel.setBackground(java.awt.Color.WHITE);
        responsePanel.add(responseToolbar, java.awt.BorderLayout.NORTH);
        responsePanel.add(tabsHttp, java.awt.BorderLayout.CENTER);

        javax.swing.JSplitPane responseSplit = new javax.swing.JSplitPane(
                javax.swing.JSplitPane.HORIZONTAL_SPLIT, historyPanel, responsePanel);
        responseSplit.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        responseSplit.setDividerSize(5);
        responseSplit.setDividerLocation(275);
        responseSplit.setResizeWeight(0.27);
        responseSplit.setContinuousLayout(true);

        javax.swing.JPanel body = new javax.swing.JPanel(new java.awt.BorderLayout(0, 10));
        body.setBackground(pageColor);
        body.setBorder(javax.swing.BorderFactory.createEmptyBorder(10, 12, 10, 12));
        body.add(createApiProcessStatusPanel(), java.awt.BorderLayout.NORTH);
        body.add(responseSplit, java.awt.BorderLayout.CENTER);

        javax.swing.JPanel footer = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 10));
        footer.setBackground(java.awt.Color.WHITE);
        footer.setBorder(javax.swing.BorderFactory.createMatteBorder(
                1, 0, 0, 0, lineColor));

        final String[] selectedJson = {""};
        javax.swing.JButton copySelected = new javax.swing.JButton("Salin Detail");
        styleDialogButton(copySelected, true);
        copySelected.setEnabled(false);
        copySelected.addActionListener(e -> {
            java.awt.datatransfer.StringSelection selection =
                    new java.awt.datatransfer.StringSelection(selectedJson[0]);
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(selection, selection);
            showModernToast(dialog, "Detail riwayat disalin.", ToastMessage.SUCCESS, 1);
        });

        javax.swing.JButton copyAll = new javax.swing.JButton("Salin Semua");
        styleDialogButton(copyAll, false);
        copyAll.setEnabled(!apiResponseHistory.isEmpty());
        copyAll.addActionListener(e -> {
            String allJson = buildApiResponseHistoryJson();
            java.awt.datatransfer.StringSelection selection =
                    new java.awt.datatransfer.StringSelection(allJson);
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(selection, selection);
            showModernToast(dialog, "Semua riwayat respon berhasil disalin.", ToastMessage.SUCCESS, 1);
        });

        javax.swing.JButton closeFooter = new javax.swing.JButton("Tutup");
        styleDialogButton(closeFooter, false);
        closeFooter.addActionListener(e -> dialog.dispose());

        JButton cekLogDatabase = new JButton("Cek Log DB");
        styleDialogButton(cekLogDatabase, false);
        cekLogDatabase.setEnabled(false);
        cekLogDatabase.addActionListener(e -> {
            ApiResponseEntry entry = historyList.getSelectedValue();
            if (entry == null) return;
            JsonNode rekaman = bacaRekamanHttp(entry.json);
            if (rekaman == null || rekaman.path("idLog").asText().isBlank()) return;
            String id = rekaman.path("idLog").asText();
            cekLogDatabase.setEnabled(false);
            tampilkanJsonApi(logDatabaseScroll, "Memeriksa ID log pada database yang sedang dipakai SIMRS…");
            tabsHttp.setSelectedComponent(logDatabaseScroll);
            new SwingWorker<JsonNode, Void>() {
                @Override protected JsonNode doInBackground() {
                    return BPJSRujukanAudit.periksaLogDatabase(id);
                }

                @Override protected void done() {
                    if (!dialog.isDisplayable() || historyList.getSelectedValue() != entry) return;
                    cekLogDatabase.setEnabled(true);
                    try {
                        tampilkanJsonApi(logDatabaseScroll, formatJsonApi(get()));
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        tampilkanJsonApi(logDatabaseScroll, "Pemeriksaan log dihentikan.");
                    } catch (java.util.concurrent.ExecutionException ex) {
                        tampilkanJsonApi(logDatabaseScroll, "Log database belum dapat diperiksa.");
                    }
                }
            }.execute();
        });

        if (adaKriteriaTambahan()) {
            JButton tambahan = new JButton("Kriteria Tambahan");
            styleDialogButton(tambahan, false);
            tambahan.addActionListener(e -> {
                kartuKriteria.setExpanded(true, false);
                JOptionPane.showMessageDialog(dialog, frameKriteria, "Kriteria Tambahan BPJS",
                        JOptionPane.PLAIN_MESSAGE);
                commitCriteriaCellEditing();
            });
            footer.add(tambahan);
        }
        footer.add(cekLogDatabase);
        footer.add(copySelected);
        footer.add(copyAll);
        footer.add(closeFooter);

        historyList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            ApiResponseEntry entry = historyList.getSelectedValue();
            if (entry == null) return;

            int selectedIndex = historyList.getSelectedIndex();
            String marker = apiResponsePositionLabel(selectedIndex);
            responseSource.setText(entry.source);
            responseTime.setText(entry.time
                    + (marker.isEmpty() ? "" : "  \u2022  " + marker));
            responseStatus.setText(entry.error ? "GAGAL" : "BERHASIL");
            responseStatus.setForeground(entry.error
                    ? new java.awt.Color(181, 45, 45)
                    : new java.awt.Color(28, 126, 69));
            responseStatus.setBackground(entry.error
                    ? new java.awt.Color(255, 232, 232)
                    : new java.awt.Color(224, 246, 233));

            JsonNode rekaman = bacaRekamanHttp(entry.json);
            cekLogDatabase.setEnabled(rekaman != null && !rekaman.path("idLog").asText().isBlank());
            tampilkanJsonApi(logDatabaseScroll, "Klik Cek Log DB untuk memeriksa transaksi yang dipilih.");
            tabsHttp.setEnabledAt(1, rekaman != null);
            tabsHttp.setEnabledAt(2, rekaman != null);
            if (rekaman != null) {
                String endpoint = rekaman.path("method").asText() + "  " + rekaman.path("url").asText();
                responseEndpoint.setText(endpoint);
                responseEndpoint.setToolTipText(endpoint);
                JsonNode respons = rekaman.path("response");
                String http = respons.path("httpStatus").asText();
                if (!http.isEmpty() && !"null".equals(http)) {
                    responseStatus.setText("HTTP " + http + "  ·  " + (entry.error ? "GAGAL" : "BERHASIL"));
                }
                if (rekaman.has("durasiMs")) {
                    responseTime.setText(responseTime.getText() + "  ·  " + rekaman.path("durasiMs").asLong() + " ms");
                }
                JsonNode isiRespons = respons.has("bodyTerurai") ? respons.path("bodyTerurai") : respons.path("body");
                tampilkanJsonApi(bodyScroll, isiRespons.isTextual() ? isiRespons.asText() : formatJsonApi(isiRespons));
                tampilkanJsonApi(headersScroll, respons.has("headersTersedia") && !respons.path("headersTersedia").asBoolean()
                        ? "Header respons tidak tersedia pada transaksi ini." : formatJsonApi(respons.path("headers")));
                tampilkanJsonApi(requestScroll, formatJsonApi(rekaman.path("request")));
                tampilkanJsonApi(detailScroll, entry.json);
            } else {
                String info = "Entri ini hanya menyimpan isi respons. Detail HTTP belum tercatat.";
                responseEndpoint.setText(info);
                responseEndpoint.setToolTipText(info);
                tampilkanJsonApi(bodyScroll, entry.json);
                tampilkanJsonApi(headersScroll, "");
                tampilkanJsonApi(requestScroll, "");
                tampilkanJsonApi(detailScroll, formatJsonApi(mapper.createObjectNode().put("informasi", info)));
            }
            tabsHttp.setSelectedIndex(rekaman == null ? 0 : 3);
            responseEndpoint.setCaretPosition(0);
            selectedJson[0] = entry.json;
            copySelected.setEnabled(true);
        });

        if (!apiResponseHistory.isEmpty()) {
            int index = apiResponseHistory.indexOf(pilihan);
            if (index < 0) index = apiResponseHistory.size() - 1;
            historyList.setSelectedIndex(index);
            historyList.ensureIndexIsVisible(index);
        } else {
            String emptyJson = "{\n  \"message\" : \"Belum ada respon API pada sesi ini\"\n}";
            tampilkanJsonApi(bodyScroll, emptyJson);
        }

        root.add(header, java.awt.BorderLayout.NORTH);
        root.add(body, java.awt.BorderLayout.CENTER);
        root.add(footer, java.awt.BorderLayout.SOUTH);
        dialog.setContentPane(root);

        dialog.getRootPane().getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                        "close-api-response");
        dialog.getRootPane().getActionMap().put("close-api-response",
                new javax.swing.AbstractAction() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent e) {
                        dialog.dispose();
                    }
                });

        installDialogDragSupport(header, dialog);
        dialog.setSize(1040, 680);
        dialog.setLocationRelativeTo(this);
        showModalDialogWithBlur(dialog);
    }

    private javax.swing.JScrollPane buatPanelJsonApi(java.awt.Color garis) {
        javax.swing.JTextPane panel = new javax.swing.JTextPane();
        panel.setEditable(false);
        panel.setBackground(java.awt.Color.WHITE);
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 14, 12, 14));
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(panel);
        scroll.setBorder(javax.swing.BorderFactory.createLineBorder(garis));
        scroll.getViewport().setBackground(java.awt.Color.WHITE);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    private void tampilkanJsonApi(javax.swing.JScrollPane scroll, String isi) {
        javax.swing.JTextPane panel = (javax.swing.JTextPane) scroll.getViewport().getView();
        setJsonDocument(panel, isi);
        panel.setCaretPosition(0);
        scroll.setRowHeaderView(createJsonLineNumbers(isi));
    }

    private String formatJsonApi(JsonNode nilai) {
        try {
            return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(nilai);
        } catch (java.io.IOException ex) {
            return nilai.toString();
        }
    }

    private JsonNode bacaRekamanHttp(String isi) {
        try {
            JsonNode nilai = mapper.readTree(isi);
            return nilai != null && nilai.has("method") && nilai.has("url")
                    && nilai.path("request").isObject() && nilai.path("response").isObject() ? nilai : null;
        } catch (java.io.IOException ex) {
            return null;
        }
    }

    /**
     * Status proses dipusatkan di dialog Respon API agar form utama tetap
     * ringkas, tetapi user masih dapat melihat kondisi proses terakhir.
     */
    private javax.swing.JPanel createApiProcessStatusPanel() {
        String message = safe(lastProcessStatusMessage);
        boolean processing = !lastProcessStatusError && isProcessingStatus(message);
        java.awt.Color accent = lastProcessStatusError
                ? new java.awt.Color(211, 47, 47)
                : (processing
                        ? new java.awt.Color(37, 99, 235)
                        : new java.awt.Color(38, 166, 91));
        java.awt.Color background = lastProcessStatusError
                ? new java.awt.Color(255, 242, 242)
                : (processing
                        ? new java.awt.Color(239, 246, 255)
                        : new java.awt.Color(240, 253, 244));

        javax.swing.JPanel status = new javax.swing.JPanel(new java.awt.BorderLayout());
        status.setBackground(background);
        status.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(0, 4, 0, 0, accent),
                javax.swing.BorderFactory.createEmptyBorder(7, 10, 7, 10)));
        status.setPreferredSize(new java.awt.Dimension(10, 58));

        javax.swing.JPanel content = new javax.swing.JPanel();
        content.setOpaque(false);
        content.setLayout(new javax.swing.BoxLayout(content, javax.swing.BoxLayout.Y_AXIS));

        javax.swing.JPanel titleRow = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        titleRow.setOpaque(false);

        javax.swing.JLabel title = new javax.swing.JLabel("Status Proses");
        title.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 12));
        title.setForeground(new java.awt.Color(30, 41, 59));

        javax.swing.JLabel badge = new javax.swing.JLabel(lastProcessStatusError
                ? "PERINGATAN" : (processing ? "DIPROSES" : "SIAP"));
        badge.setOpaque(true);
        badge.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 9));
        badge.setForeground(java.awt.Color.WHITE);
        badge.setBackground(accent);
        badge.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 7, 2, 7));

        titleRow.add(title);
        titleRow.add(badge);

        javax.swing.JTextArea statusText = new javax.swing.JTextArea(message);
        statusText.setEditable(false);
        statusText.setFocusable(false);
        statusText.setOpaque(false);
        statusText.setLineWrap(true);
        statusText.setWrapStyleWord(true);
        statusText.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        statusText.setForeground(new java.awt.Color(71, 85, 105));
        statusText.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 1, 0, 0));

        content.add(titleRow);
        content.add(statusText);
        status.add(content, java.awt.BorderLayout.CENTER);
        return status;
    }

    private void styleDialogButton(javax.swing.JButton button, boolean primary) {
        // Tampilan terang mengikuti palet form utama.
        button.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        button.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        int width = Math.max(100,
                button.getFontMetrics(button.getFont()).stringWidth(button.getText()) + 30);
        button.setPreferredSize(new java.awt.Dimension(width, 31));
        button.setFocusPainted(false);
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.setForeground(primary
                ? java.awt.Color.WHITE
                : new java.awt.Color(51, 65, 85));
        button.setBackground(primary
                ? new java.awt.Color(37, 99, 235)
                : java.awt.Color.WHITE);
        button.setBorder(primary
                ? javax.swing.BorderFactory.createEmptyBorder(5, 13, 5, 13)
                : javax.swing.BorderFactory.createCompoundBorder(
                        javax.swing.BorderFactory.createLineBorder(
                                new java.awt.Color(203, 213, 225)),
                        javax.swing.BorderFactory.createEmptyBorder(4, 12, 4, 12)));
        button.setBorderPainted(true);
        button.setContentAreaFilled(true);
        button.setOpaque(true);
    }

    private javax.swing.JTextArea createJsonLineNumbers(String json) {
        int lineCount = Math.max(1, json.split("\\r?\\n", -1).length);
        StringBuilder numbers = new StringBuilder();
        for (int i = 1; i <= lineCount; i++) {
            numbers.append(i);
            if (i < lineCount) numbers.append('\n');
        }

        javax.swing.JTextArea lines = new javax.swing.JTextArea(numbers.toString());
        lines.setEditable(false);
        lines.setFocusable(false);
        lines.setFont(new java.awt.Font(getJsonMonospaceFont(), java.awt.Font.PLAIN, 12));
        lines.setForeground(new java.awt.Color(148, 163, 184));
        lines.setBackground(new java.awt.Color(241, 245, 249));
        lines.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 8, 12, 8));
        return lines;
    }

    private void setJsonDocument(javax.swing.JTextPane pane, String json) {
        javax.swing.text.StyledDocument document = pane.getStyledDocument();
        String mono = getJsonMonospaceFont();

        try {
            document.remove(0, document.getLength());
        } catch (javax.swing.text.BadLocationException ignored) {
            pane.setText("");
        }

        javax.swing.text.Style normal = document.addStyle("json-normal", null);
        javax.swing.text.StyleConstants.setFontFamily(normal, mono);
        javax.swing.text.StyleConstants.setFontSize(normal, 12);
        javax.swing.text.StyleConstants.setForeground(normal, new java.awt.Color(51, 65, 85));

        javax.swing.text.Style key = document.addStyle("json-key", normal);
        javax.swing.text.StyleConstants.setForeground(key, new java.awt.Color(37, 99, 235));
        javax.swing.text.StyleConstants.setBold(key, true);

        javax.swing.text.Style string = document.addStyle("json-string", normal);
        javax.swing.text.StyleConstants.setForeground(string, new java.awt.Color(22, 101, 52));

        javax.swing.text.Style number = document.addStyle("json-number", normal);
        javax.swing.text.StyleConstants.setForeground(number, new java.awt.Color(109, 40, 217));

        javax.swing.text.Style literal = document.addStyle("json-literal", normal);
        javax.swing.text.StyleConstants.setForeground(literal, new java.awt.Color(194, 65, 12));
        javax.swing.text.StyleConstants.setBold(literal, true);

        try {
            document.insertString(0, json, normal);
            applyJsonStyle(document, json,
                    java.util.regex.Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"(?=\\s*:)") , key);
            applyJsonStyle(document, json,
                    java.util.regex.Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"(?!\\s*:)") , string);
            applyJsonStyle(document, json,
                    java.util.regex.Pattern.compile("(?<![\\w\"])-?\\b\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?\\b"), number);
            applyJsonStyle(document, json,
                    java.util.regex.Pattern.compile("\\b(?:true|false|null)\\b"), literal);
        } catch (javax.swing.text.BadLocationException e) {
            pane.setText(json);
        }
    }

    private void applyJsonStyle(javax.swing.text.StyledDocument document, String json,
            java.util.regex.Pattern pattern, javax.swing.text.Style style) {
        java.util.regex.Matcher matcher = pattern.matcher(json);
        while (matcher.find()) {
            document.setCharacterAttributes(
                    matcher.start(), matcher.end() - matcher.start(), style, true);
        }
    }

    private String getJsonMonospaceFont() {
        String[] fonts = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getAvailableFontFamilyNames();
        for (String font : fonts) {
            if ("Consolas".equalsIgnoreCase(font)) return font;
        }
        return java.awt.Font.MONOSPACED;
    }

    private static class JsonButtonIcon implements javax.swing.Icon {
        @Override public int getIconWidth() { return 18; }
        @Override public int getIconHeight() { return 16; }
        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(new java.awt.Color(37, 99, 235));
            g2.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
            g2.drawString("{ }", x, y + 12);
            g2.dispose();
        }
    }

    /** Ikon unduh/pemulihan yang digambar lokal agar tidak menambah asset JAR. */
    private static final class RecoveryButtonIcon implements javax.swing.Icon {
        private final java.awt.Color color;

        RecoveryButtonIcon(java.awt.Color color) {
            this.color = color;
        }

        @Override public int getIconWidth() { return 16; }
        @Override public int getIconHeight() { return 16; }

        @Override
        public void paintIcon(java.awt.Component component, java.awt.Graphics graphics,
                int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) graphics.create();
            try {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(color);
                g2.setStroke(new java.awt.BasicStroke(1.7f,
                        java.awt.BasicStroke.CAP_ROUND,
                        java.awt.BasicStroke.JOIN_ROUND));
                g2.drawArc(x + 2, y + 2, 11, 11, 35, 285);
                g2.drawLine(x + 2, y + 3, x + 2, y + 8);
                g2.drawLine(x + 2, y + 3, x + 7, y + 3);
                g2.drawLine(x + 8, y + 7, x + 8, y + 14);
                g2.drawLine(x + 5, y + 11, x + 8, y + 14);
                g2.drawLine(x + 11, y + 11, x + 8, y + 14);
            } finally {
                g2.dispose();
            }
        }
    }

    // =================================================================
    //  TOAST MODERN KHUSUS BPJSRujukanSatuSehat
    // =================================================================
    private static void showModernToast(Component context, String message, int type, int autoHide) {
        showDetailToast(context, toastTitle(type), message, "", type, autoHide, null, null);
    }

    private static void showDetailToast(Component context, String title, String message, String detail,
            int type, int autoHide, String actionLabel, Runnable action) {
        Runnable showTask = () -> {
            Window owner = resolveToastOwner(context);
            Rectangle area = areaPesanRujukan(owner);
            JWindow toast = new JWindow(owner);
            toast.setFocusableWindowState(action != null);
            toast.setAutoRequestFocus(false);
            try {
                toast.setBackground(new Color(0, 0, 0, 0));
            } catch (UnsupportedOperationException ignored) {
                toast.setBackground(Color.WHITE);
            }

            String closeLabel = type == ToastMessage.WARNING && action == null ? "Kembali ke Form" : "Tutup";
            PanelDetailRujukan card = new PanelDetailRujukan(area, type, title, message,
                    detail, actionLabel, closeLabel);
            toast.setContentPane(card);
            pasangTombolPesan(toast, card, action);
            toast.pack();
            toast.getRootPane().putClientProperty("rujukan.toast.area", area);
            ACTIVE_RUJUKAN_TOASTS.removeIf(active -> !active.isDisplayable());
            ACTIVE_RUJUKAN_TOASTS.add(toast);
            positionToasts(area);

            javax.swing.Timer timer = new javax.swing.Timer(
                    action == null ? toastDuration(autoHide) : 15000, e -> toast.dispose());
            timer.setRepeats(false);
            toast.addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent e) {
                    timer.stop();
                    ACTIVE_RUJUKAN_TOASTS.remove(toast);
                    positionToasts(area);
                }
            });
            toast.setVisible(true);
            timer.start();
        };
        if (SwingUtilities.isEventDispatchThread()) showTask.run();
        else SwingUtilities.invokeLater(showTask);
    }

    private static Rectangle areaPesanRujukan(Window owner) {
        GraphicsConfiguration monitor = owner == null ? null : owner.getGraphicsConfiguration();
        return monitor == null
                ? GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds()
                : areaKerjaMonitor(monitor.getBounds(), Toolkit.getDefaultToolkit().getScreenInsets(monitor));
    }

    private static void pasangTombolPesan(Window window, PanelDetailRujukan card, Runnable action) {
        card.closeButton.addActionListener(e -> window.dispose());
        if (card.actionButton != null) {
            card.actionButton.addActionListener(e -> {
                window.dispose();
                action.run();
            });
        }
        card.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "tutup-pesan-rujukan");
        card.getActionMap().put("tutup-pesan-rujukan", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                window.dispose();
            }
        });
    }

    private static int toastDuration(int autoHide) {
        if (autoHide == 1) return 4000;
        if (autoHide == 2) return 5000;
        return 6500;
    }

    private static java.awt.Window resolveToastOwner(java.awt.Component context) {
        java.awt.Window owner = context instanceof java.awt.Window
                ? (java.awt.Window) context
                : (context == null
                        ? null
                        : javax.swing.SwingUtilities.getWindowAncestor(context));
        if (owner == null) {
            owner = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager()
                    .getActiveWindow();
        }
        return owner;
    }

    private static void positionToasts(Rectangle area) {
        List<JWindow> notices = new ArrayList<>();
        int height = 0;
        for (JWindow toast : ACTIVE_RUJUKAN_TOASTS) {
            if (area.equals(toast.getRootPane().getClientProperty("rujukan.toast.area"))) {
                notices.add(toast);
                if (height > 0) height += 8;
                height += toast.getHeight();
            }
        }
        int y = area.y + Math.max(0, (area.height - height) / 2);
        for (JWindow toast : notices) {
            toast.setLocation(area.x + (area.width - toast.getWidth()) / 2, y);
            y += toast.getHeight() + 8;
        }
    }

    private static String normalizeToastMessage(String message) {
        if (message == null) return "";
        return message
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?s)<[^>]*>", "")
                .trim();
    }

    private static String toastTitle(int type) {
        if (type == ToastMessage.SUCCESS) return "Berhasil";
        if (type == ToastMessage.ERROR) return "Kesalahan";
        if (type == ToastMessage.WARNING) return "Peringatan";
        return "Informasi";
    }

    private static final class PanelDetailRujukan extends JPanel {
        private final JButton actionButton;
        private final JButton closeButton;

        PanelDetailRujukan(Rectangle area, int type, String title, String message,
                String detail, String actionLabel, String closeLabel) {
            super(new BorderLayout());
            setOpaque(false);
            setBorder(new RoundedPopupBorder(new Color(203, 213, 225)));
            int width = Math.min(438, area.width - 24);

            Color accent = new Color(30, 64, 175);
            Color tint = new Color(239, 246, 255);
            if (type == ToastMessage.SUCCESS) {
                accent = new Color(22, 101, 74);
                tint = new Color(226, 246, 237);
            } else if (type == ToastMessage.WARNING) {
                accent = new Color(128, 80, 13);
                tint = new Color(255, 239, 203);
            } else if (type == ToastMessage.ERROR) {
                accent = new Color(167, 39, 61);
                tint = new Color(251, 232, 238);
            }
            JPanel header = new JPanel(new BorderLayout(9, 0));
            header.setBackground(tint);
            header.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
            header.add(new ToastTypeIcon(type, accent), BorderLayout.WEST);
            JLabel titleLabel = new JLabel(title);
            titleLabel.setFont(new Font("Segoe UI", Font.BOLD, 14));
            titleLabel.setForeground(accent);
            header.add(titleLabel, BorderLayout.CENTER);
            add(header, BorderLayout.NORTH);

            String summary = normalizeToastMessage(message);
            String extra = detail == null ? "" : detail.strip();
            JTextArea body = new JTextArea(extra.isEmpty() ? summary : summary + "\n\n" + extra);
            body.setFont(new Font("Segoe UI", Font.PLAIN, 13));
            body.setForeground(new Color(51, 65, 85));
            body.setBorder(BorderFactory.createEmptyBorder(12, 15, 4, 15));
            body.setBackground(Color.WHITE);
            body.setEditable(false);
            body.setLineWrap(true);
            body.setWrapStyleWord(true);
            body.setFocusable(false);

            JScrollPane scroll = new JScrollPane(body,
                    ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                    ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            body.setSize(width - 2, Short.MAX_VALUE);
            int height = Math.min(body.getPreferredSize().height, Math.min(230, area.height / 2));
            scroll.setPreferredSize(new Dimension(width - 2, height));
            add(scroll, BorderLayout.CENTER);

            JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 9));
            footer.setOpaque(false);
            actionButton = actionLabel == null ? null : new EncounterActionButton(actionLabel, true);
            if (actionButton != null) {
                styleEncounterDialogButton(actionButton, true);
                footer.add(actionButton);
            }
            closeButton = new EncounterActionButton(closeLabel, actionButton == null);
            styleEncounterDialogButton(closeButton, actionButton == null);
            footer.add(closeButton);
            add(footer, BorderLayout.SOUTH);
        }

        private Shape outline() {
            return new java.awt.geom.RoundRectangle2D.Double(0, 0, getWidth(), getHeight(),
                    POPUP_CORNER_RADIUS, POPUP_CORNER_RADIUS);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(Color.WHITE);
                g.fill(outline());
            } finally {
                g.dispose();
            }
        }

        @Override protected void paintChildren(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.clip(outline());
                super.paintChildren(g);
            } finally {
                g.dispose();
            }
        }
    }

    private static final class ToastTypeIcon extends JComponent {
        private final int type;
        private final Color color;

        ToastTypeIcon(int type, Color color) {
            this.type = type;
            this.color = color;
            setPreferredSize(new Dimension(22, 22));
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.translate(0, (getHeight() - 22) / 2);
            g2.scale(22.0 / 34, 22.0 / 34);
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(java.awt.Color.WHITE);
            g2.fillOval(0, 0, 34, 34);
            g2.setColor(color);
            g2.setStroke(new java.awt.BasicStroke(2.8f,
                    java.awt.BasicStroke.CAP_ROUND,
                    java.awt.BasicStroke.JOIN_ROUND));

            if (type == ToastMessage.SUCCESS) {
                g2.drawLine(9, 17, 14, 22);
                g2.drawLine(14, 22, 25, 11);
            } else if (type == ToastMessage.ERROR) {
                g2.drawLine(11, 11, 23, 23);
                g2.drawLine(23, 11, 11, 23);
            } else if (type == ToastMessage.WARNING) {
                g2.drawLine(17, 13, 17, 20);
                g2.fillOval(15, 23, 4, 4);
            } else {
                g2.drawLine(17, 15, 17, 25);
                g2.fillOval(15, 8, 4, 4);
            }
            g2.dispose();
        }
    }



    private void setupJawabanKriteriaEditor() {
        try {
            if (tblKriteria != null && tblKriteria.getColumnModel().getColumnCount() > 3) {
                tblKriteria.getColumnModel().getColumn(3).setCellEditor(new KriteriaJawabanCellEditor(tblKriteria, () -> prosedurKompetensi));
                tblKriteria.getColumnModel().getColumn(3).setCellRenderer(new KriteriaJawabanRenderer());
                tblKriteria.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
                tblKriteria.setRowHeight(24);
            }
        } catch (Exception e) {
            System.out.println("Gagal setup editor jawaban kriteria: " + e.getMessage());
        }
    }

    private String defaultJawabanUntukTipe(String tipe) {
        return "boolean".equalsIgnoreCase(safe(tipe)) ? "TIDAK" : "";
    }

    private String normalisasiBooleanKriteria(String jawaban) {
        String v = safe(jawaban).trim().toLowerCase();
        if (v.equals("ya") || v.equals("y") || v.equals("true") || v.equals("1")) return "true";
        if (v.equals("tidak") || v.equals("tdk") || v.equals("t") || v.equals("false") || v.equals("0")) return "false";
        return null;
    }

    private PendekatanRujukan pendekatanTerpilih() {
        Object item = pendekatanRujukan.getSelectedItem();
        return item instanceof PendekatanRujukan ? (PendekatanRujukan) item : PendekatanRujukan.PILIH;
    }

    private static PendekatanRujukan pendekatanKriteria(String pertanyaan, String tipe) {
        String nama = pertanyaan.toLowerCase(java.util.Locale.ROOT);
        if ("text".equalsIgnoreCase(tipe) && isKriteriaTindakanMedis(pertanyaan)) {
            return PendekatanRujukan.TINDAKAN;
        }
        if ("boolean".equalsIgnoreCase(tipe)) {
            if (nama.contains("terap") || nama.contains("pengobatan")) return PendekatanRujukan.TERAPI;
            if (nama.contains("diagnos")) return PendekatanRujukan.DIAGNOSIS;
        }
        return PendekatanRujukan.PILIH;
    }

    private void kosongkanPendekatanRujukan() {
        boolean sedangMemuat = restoringReferralSnapshot;
        restoringReferralSnapshot = true;
        try {
            pendekatanRujukan.setSelectedItem(PendekatanRujukan.PILIH);
            tampilkanKodeTindakanRujuk("");
        } finally {
            restoringReferralSnapshot = sedangMemuat;
        }
    }

    private void kosongkanKriteriaRujukan() {
        if (tblKriteria.isEditing()) tblKriteria.getCellEditor().cancelCellEditing();
        versiKriteria++;
        jadwalKriteria.stop();
        permintaanKriteriaTerakhir = java.util.Collections.emptyList();
        statusKriteria("Kriteria BPJS dimuat otomatis sesuai pendekatan rujukan.", "");
        idKriteriaRujukan = "";
        pasangJejaring(null);
        modelKriteria.setRowCount(0);
    }

    private void isiAwalKodeTindakanRujuk() {
        tampilkanKodeTindakanRujuk(pendekatanTerpilih() == PendekatanRujukan.TINDAKAN
                && pilihanKelompokLayanan() != null ? loadKodeTindakanPasien() : "");
    }

    private void tampilkanKodeTindakanRujuk(String kode) {
        kodeTindakanTerkonfirmasi = safe(kode);
        String tampilan = formatTindakanRujuk(prosedurKompetensi, kodeTindakanTerkonfirmasi);
        saranTindakanRujuk.tampilkanPilihan(tampilan);
        kodeTindakanRujuk.setCaretPosition(0);
        kodeTindakanRujuk.setToolTipText(tampilan.isEmpty()
                ? "Ketik kode ICD-9 atau nama tindakan, lalu pilih dari daftar." : tampilan);
    }

    private static String formatTindakanRujuk(Map<String, BPJSReferensiRujukanKompetensi.Referensi> katalog,
            String kode) {
        if (kode.isEmpty() || katalog.isEmpty()) return kode;
        List<String> tampilan = new ArrayList<>();
        for (String item : kode.split("\\s*,\\s*")) {
            BPJSReferensiRujukanKompetensi.Referensi tindakan =
                    katalog.get(BPJSReferensiRujukanKompetensi.normalisasiProsedur(item));
            tampilan.add(tindakan == null ? item : tindakan.kode + " — " + tindakan.nama);
        }
        return String.join("; ", tampilan);
    }

    private void isiKodeTindakanRujuk(String kode) {
        tampilkanKodeTindakanRujuk(kode);
        terapkanJawabanPendekatan();
        resetStrataLayanan();
    }

    private List<String> kodeTindakanTerpilih() {
        String kode = kodeTindakanTerkonfirmasi;
        if (pendekatanTerpilih() != PendekatanRujukan.TINDAKAN || kode.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        return java.util.Arrays.asList(kode.split("\\s*,\\s*"));
    }

    private static List<String[]> cariSaranTindakan(
            Map<String, BPJSReferensiRujukanKompetensi.Referensi> katalog, String input) {
        String kata = input.substring(Math.max(input.lastIndexOf(','), input.lastIndexOf(';')) + 1).trim();
        List<String[]> hasil = new ArrayList<>();
        if (kata.length() < 2) return hasil;
        String kode = BPJSReferensiRujukanKompetensi.normalisasiProsedur(kata);
        if (kode.length() >= 2 && katalog.containsKey(kode)) {
            BPJSReferensiRujukanKompetensi.Referensi cocok = katalog.get(kode);
            hasil.add(new String[]{cocok.kode, cocok.nama});
        }
        String nama = kata.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, BPJSReferensiRujukanKompetensi.Referensi> item : katalog.entrySet()) {
            if (hasil.size() == 40) break;
            if (kode.equals(item.getKey())) continue;
            BPJSReferensiRujukanKompetensi.Referensi prosedur = item.getValue();
            if (item.getKey().startsWith(kode) || prosedur.nama.toLowerCase(Locale.ROOT).contains(nama)) {
                hasil.add(new String[]{prosedur.kode, prosedur.nama});
            }
        }
        return hasil;
    }

    private boolean pendekatanSiap() {
        PendekatanRujukan pilihan = pendekatanTerpilih();
        return pilihan != PendekatanRujukan.PILIH
                && (pilihan != PendekatanRujukan.TINDAKAN || (saranTindakanRujuk != null
                && prosedurDariBpjs && !saranTindakanRujuk.sedangDiketik() && !kodeTindakanTerpilih().isEmpty()
                && kodeTindakanTerpilih().stream().allMatch(kode ->
                    prosedurKompetensi.containsKey(BPJSReferensiRujukanKompetensi.normalisasiProsedur(kode)))));
    }

    private boolean terapkanJawabanPendekatan() {
        PendekatanRujukan pilihan = pendekatanTerpilih();
        int ditemukan = 0;
        syncingCriteriaAnswers = true;
        try {
            for (int row = 0; row < modelKriteria.getRowCount(); row++) {
                PendekatanRujukan jenis = pendekatanKriteria(tableValue(modelKriteria, row, 1),
                        tableValue(modelKriteria, row, 2));
                if (jenis == PendekatanRujukan.PILIH) continue;
                boolean dipilih = jenis == pilihan;
                if (dipilih) ditemukan++;
                String nilai = jenis == PendekatanRujukan.TINDAKAN
                        ? (dipilih ? kodeTindakanTerkonfirmasi : "")
                        : (dipilih ? "YA" : "TIDAK");
                if (!nilai.equals(tableValue(modelKriteria, row, 3))) {
                    modelKriteria.setValueAt(nilai, row, 3);
                }
            }
        } finally {
            syncingCriteriaAnswers = false;
        }
        return ditemukan == 1;
    }

    private boolean adaKriteriaTambahan() {
        if (rujukanTerkunci()) return false;
        for (int row = 0; row < modelKriteria.getRowCount(); row++) {
            if (modelKriteria.isCellEditable(row, 3)) return true;
        }
        return false;
    }

    private boolean commitCriteriaCellEditing() {
        if (tblKriteria == null || !tblKriteria.isEditing()) return true;
        javax.swing.table.TableCellEditor editor = tblKriteria.getCellEditor();
        if (editor == null || editor.stopCellEditing()) return true;
        showModernToast(this,
                "Selesaikan dahulu pengisian jawaban kriteria yang sedang aktif.",
                ToastMessage.WARNING, 0);
        return false;
    }

    private boolean isCriteriaReadyForFaskes() {
        if (!pendekatanSiap()) return false;
        int ditemukan = 0;
        for (int row = 0; row < modelKriteria.getRowCount(); row++) {
            String tipe = tableValue(modelKriteria, row, 2);
            if ("boolean".equalsIgnoreCase(tipe)
                    && normalisasiBooleanKriteria(tableValue(modelKriteria, row, 3)) == null) {
                return false;
            }
            if (pendekatanKriteria(tableValue(modelKriteria, row, 1), tipe) == pendekatanTerpilih()) {
                ditemukan++;
            }
        }
        return ditemukan == 1;
    }

    private BPJSReferensiRujukanKompetensi.Referensi pilihanKelompokLayanan() {
        return (BPJSReferensiRujukanKompetensi.Referensi) kelompokLayanan.getSelectedItem();
    }

    private int nomorKelompokLayanan() {
        BPJSReferensiRujukanKompetensi.Referensi pilihan = pilihanKelompokLayanan();
        return pilihan == null ? 0 : pilihan.idKelompok();
    }

    private void isiKelompokLayanan(int tersimpan) {
        int versi = ++versiKelompok;
        ++versiProsedur;
        memuatProsedur = false;
        prosedurDariBpjs = false;
        prosedurKompetensi = Collections.emptyMap();
        pasangKelompokLayanan(Collections.emptyList(), 0);
        if (tersimpan == 0) tampilkanKodeTindakanRujuk("");
        resetStrataLayanan();
        if (!diagnosaRujukDipilih()) return;

        String diagnosis = kdPenyakitRujuk;
        String rawat = noRawat;
        memuatKelompok = true;
        kelompokLayanan.setToolTipText("Mengambil kelompok layanan dari BPJS…");
        updateReferralActionState();
        new SwingWorker<List<BPJSReferensiRujukanKompetensi.Referensi>, Void>() {
            @Override protected List<BPJSReferensiRujukanKompetensi.Referensi> doInBackground() throws Exception {
                return BPJSReferensiRujukanKompetensi.kelompok(
                        new SisruteService(detail -> catatTransaksiRujukan(rawat, detail)), diagnosis);
            }

            @Override protected void done() {
                if (versi != versiKelompok || !rawat.equals(noRawat) || rujukanTerkunci()) return;
                try {
                    List<BPJSReferensiRujukanKompetensi.Referensi> daftar = get();
                    pasangKelompokLayanan(daftar, tersimpan);
                    kelompokLayanan.setToolTipText(daftar.isEmpty()
                            ? "BPJS belum mengembalikan kelompok untuk diagnosis ini."
                            : "Kelompok layanan sesuai diagnosis dari BPJS.");
                    if (daftar.isEmpty()) setStatus(kelompokLayanan.getToolTipText(), true);
                    else if (tersimpan > 0 && nomorKelompokLayanan() == 0) {
                        setStatus("Kelompok yang tersimpan tidak ada pada referensi BPJS untuk diagnosis ini. Pilih ulang.", true);
                    }
                    muatProsedurKompetensi(tersimpan > 0);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ex) {
                    kelompokLayanan.setToolTipText("Kelompok layanan BPJS gagal dimuat. Klik Cek Strata untuk mencoba lagi.");
                    setStatus("Kelompok layanan BPJS: " + safe(ex.getCause().getMessage()), true);
                } finally {
                    memuatKelompok = false;
                    updateReferralActionState();
                    jadwalkanCekStrata();
                }
            }
        }.execute();
    }

    private void pasangKelompokLayanan(List<BPJSReferensiRujukanKompetensi.Referensi> daftar, int tersimpan) {
        memuatKelompok = true;
        try {
            kelompokLayanan.setModel(new DefaultComboBoxModel<>(
                    daftar.toArray(new BPJSReferensiRujukanKompetensi.Referensi[0])));
            kelompokLayanan.setSelectedIndex(tersimpan == 0 && daftar.size() == 1 ? 0 : -1);
            for (BPJSReferensiRujukanKompetensi.Referensi kelompok : daftar) {
                if (kelompok.idKelompok() == tersimpan) {
                    kelompokLayanan.setSelectedItem(kelompok);
                    break;
                }
            }
        } finally {
            memuatKelompok = false;
        }
    }

    private void muatProsedurKompetensi(boolean pertahankanTindakan) {
        int versi = ++versiProsedur;
        int kelompok = nomorKelompokLayanan();
        String rawat = noRawat;
        prosedurKompetensi = Collections.emptyMap();
        prosedurDariBpjs = false;
        memuatProsedur = kelompok > 0;
        updateReferralActionState();
        if (!memuatProsedur) return;
        kodeTindakanRujuk.setToolTipText("Mengambil prosedur kelompok layanan dari BPJS…");
        new SwingWorker<Map<String, BPJSReferensiRujukanKompetensi.Referensi>, Void>() {
            @Override protected Map<String, BPJSReferensiRujukanKompetensi.Referensi> doInBackground() throws Exception {
                return BPJSReferensiRujukanKompetensi.prosedur(
                        new SisruteService(detail -> catatTransaksiRujukan(rawat, detail)), kelompok);
            }

            @Override protected void done() {
                if (versi != versiProsedur || !rawat.equals(noRawat) || rujukanTerkunci()) return;
                try {
                    prosedurKompetensi = get();
                    prosedurDariBpjs = true;
                    if (pertahankanTindakan && !kodeTindakanTerkonfirmasi.isEmpty()) {
                        tampilkanKodeTindakanRujuk(kodeTindakanTerkonfirmasi);
                    } else {
                        isiAwalKodeTindakanRujuk();
                    }
                    if (prosedurKompetensi.isEmpty()) kodeTindakanRujuk.setToolTipText(
                            "BPJS belum mengembalikan prosedur untuk kelompok ini.");
                    terapkanJawabanPendekatan();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ex) {
                    kodeTindakanRujuk.setToolTipText("Prosedur BPJS gagal dimuat. Klik Cek Strata untuk mencoba lagi.");
                    if (pendekatanTerpilih() == PendekatanRujukan.TINDAKAN) {
                        setStatus("Prosedur BPJS: " + safe(ex.getCause().getMessage()), true);
                    }
                } finally {
                    memuatProsedur = false;
                    updateReferralActionState();
                    jadwalkanCekStrata();
                }
            }
        }.execute();
    }

    private BPJSRujukanJejaringRalan.Wilayah wilayahTerpilih() {
        int index = cbProvinsi.getSelectedIndex();
        if (index >= 0) {
            String label = selectedComboText(cbProvinsi);
            for (BPJSRujukanJejaringRalan.Wilayah wilayah : provinsiJejaring.values()) {
                if (wilayah.toString().equals(label)) return wilayah;
            }
        }
        return new BPJSRujukanJejaringRalan.Wilayah("", "");
    }

    private String kodeKabupatenRujukan() {
        BPJSRujukanJejaringRalan.Wilayah pilihan = (BPJSRujukanJejaringRalan.Wilayah) cbKabupatenUi.getSelectedItem();
        return pilihan == null ? "" : pilihan.kode;
    }

    private String namaKabupatenRujukan() {
        BPJSRujukanJejaringRalan.Wilayah pilihan = (BPJSRujukanJejaringRalan.Wilayah) cbKabupatenUi.getSelectedItem();
        return pilihan == null ? "" : pilihan.nama;
    }

    private void pasangKabupaten(String pertahankan) {
        boolean sedangMemasang = memasangWilayah;
        memasangWilayah = true;
        try {
            String kode = wilayahTerpilih().kode;
            cbKabupatenUi.removeAllItems();
            cbKabupatenUi.addItem(new BPJSRujukanJejaringRalan.Wilayah("", "Semua kabupaten / kota"));
            if (kode.isEmpty()) return;
            for (BPJSRujukanJejaringRalan.Wilayah wilayah : kabupatenJejaring.values()) {
                if (wilayah.kode.startsWith(kode)) {
                    cbKabupatenUi.addItem(wilayah);
                    if (wilayah.kode.equals(pertahankan)) cbKabupatenUi.setSelectedItem(wilayah);
                }
            }
        } finally {
            memasangWilayah = sedangMemasang;
            cbKabupatenUi.setEnabled(!rujukanTerkunci() && cbKabupatenUi.getItemCount() > 1);
        }
    }

    private void pasangJejaring(JsonNode data) {
        String kabupaten = kodeKabupatenRujukan();
        if (data == null) {
            provinsiJejaring = Collections.emptyMap();
            kabupatenJejaring = Collections.emptyMap();
        } else {
            provinsiJejaring = BPJSRujukanJejaringRalan.pilihan(data, 2);
            kabupatenJejaring = BPJSRujukanJejaringRalan.pilihan(data, 4);
        }
        memasangWilayah = true;
        try {
            cbProvinsi.removeAllItems();
            for (BPJSRujukanJejaringRalan.Wilayah wilayah : provinsiJejaring.values()) {
                cbProvinsi.addItem(wilayah.toString());
            }
            BPJSRujukanJejaringRalan.Wilayah pilihan = provinsiJejaring.get(kodeProvinsiPilihan);
            if (pilihan != null) cbProvinsi.setSelectedItem(pilihan.toString());
            else if (provinsiJejaring.size() != 1) cbProvinsi.setSelectedIndex(-1);
            pasangKabupaten(kabupaten);
        } finally {
            memasangWilayah = false;
        }
        cbProvinsi.setToolTipText(provinsiJejaring.isEmpty()
                ? "BPJS belum mengembalikan pilihan provinsi jejaring."
                : "Pilih provinsi tujuan dari respons BPJS.");
    }

    private void resetStrataLayanan() {
        versiReferensiKompetensi++;
        jadwalCekStrata.stop();
        cekStrataLayanan.setToolTipText("Cek strata dan spesialis dari referensi BPJS.");
        idKelompokLayanan = 0;
        strataLayanan.setText("");
        kodeStrataKompetensi = "";
        spesialisKompetensi.removeAllItems();
        kosongkanSubspesialis();
        spesialisKompetensi.setToolTipText("Pilih pendekatan, diagnosis, dan kelompok layanan untuk memuat spesialis.");
        clearFaskesResultsAfterCriteriaChange();
        updateReferralActionState();
        jadwalkanCekStrata();
    }

    private boolean bisaCekStrata() {
        return !restoringReferralSnapshot && !rujukanTerkunci()
                && diagnosaRujukDipilih() && pilihanKelompokLayanan() != null && pendekatanSiap();
    }

    private void jadwalkanCekStrata() {
        if (isShowing() && bisaCekStrata() && idKelompokLayanan == 0) {
            jadwalCekStrata.restart();
        }
    }

    private void clearFaskesResultsAfterCriteriaChange() {
        if (rujukanTerkunci()) return;

        pencarianKompetensi = java.util.Collections.emptyList();
        idFaskesRujukan.clear();
        detailFaskesRujukan.clear();
        boolean hadFaskesData = modelFaskes.getRowCount() > 0
                || !safe(selectedKdppkTujuan).isEmpty();
        if (!hadFaskesData) return;

        restoringReferralSnapshot = true;
        try {
            if (txtCariFaskesUi != null) txtCariFaskesUi.setText("");
            if (sorterFaskesUi != null) sorterFaskesUi.setRowFilter(null);
            modelFaskes.setRowCount(0);
        } finally {
            restoringReferralSnapshot = false;
        }
        selectedKdppkSatuSehatTujuan = "";
        selectedKdppkTujuan = "";
        selectedNmppkTujuan = "";
        if (tblFaskes != null) tblFaskes.clearSelection();
        setStatus("Kriteria berubah. Klik [Cari Faskes] kembali.", false);
        updateReferralActionState();
    }

    static boolean isKriteriaTindakanMedis(String kriteriaText) {
        if (kriteriaText == null) return false;
        String lower = kriteriaText.toLowerCase();
        return lower.contains("tindakan")
                || lower.contains("icd9")
                || lower.contains("icd-9");
    }

    private static class KriteriaJawabanCellEditor1 extends javax.swing.AbstractCellEditor implements javax.swing.table.TableCellEditor {
        private final javax.swing.JComboBox<String> cmbBoolean = new javax.swing.JComboBox<>(new String[]{"YA", "TIDAK"});
        private final javax.swing.JTextField txtText = new javax.swing.JTextField();
        private java.awt.Component active;
        KriteriaJawabanCellEditor1(javax.swing.JTable table) {}
        @Override
        public java.awt.Component getTableCellEditorComponent(javax.swing.JTable table, Object value, boolean isSelected, int row, int column) {
            int modelRow = table.convertRowIndexToModel(row);
            String tipe = String.valueOf(table.getModel().getValueAt(modelRow, 2));
            if ("boolean".equalsIgnoreCase(tipe)) {
                String val = value == null ? "YA" : value.toString().trim();
                if ("true".equalsIgnoreCase(val) || "1".equals(val) || "Y".equalsIgnoreCase(val)) val = "YA";
                if ("false".equalsIgnoreCase(val) || "0".equals(val) || "T".equalsIgnoreCase(val) || "TDK".equalsIgnoreCase(val)) val = "TIDAK";
                if (!"YA".equalsIgnoreCase(val) && !"TIDAK".equalsIgnoreCase(val)) val = "YA";
                cmbBoolean.setSelectedItem(val.toUpperCase());
                active = cmbBoolean;
                return cmbBoolean;
            }
            txtText.setText(value == null ? "" : value.toString());
            active = txtText;
            return txtText;
        }
        @Override public Object getCellEditorValue() {
            return active == cmbBoolean ? cmbBoolean.getSelectedItem() : txtText.getText();
        }
    }
private static class KriteriaJawabanCellEditor extends javax.swing.AbstractCellEditor implements javax.swing.table.TableCellEditor {
    private final widget.ComboBox cmbBoolean = new widget.ComboBox();
    private final widget.TextBox txtText = new widget.TextBox();
    private final JPanel pnlBoolean = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
    private final JPanel pnlIcd9 = new JPanel(new BorderLayout(6, 0));
    private final widget.TextBox txtIcd9 = new widget.TextBox();
    private final JButton btnCariIcd9 = new JButton("Cari ICD-9");
    private java.awt.Component active;
    private JTable ownerTable;
    private int editingRow, editingCol;
    private boolean loadingEditorValue;

    KriteriaJawabanCellEditor(JTable table,
            java.util.function.Supplier<Map<String, BPJSReferensiRujukanKompetensi.Referensi>> katalog) {
        this.ownerTable = table;

        // Combo boolean hanya selebar teks terpanjang, yaitu "TIDAK".
        cmbBoolean.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        cmbBoolean.setModel(new DefaultComboBoxModel<>(new String[]{"YA", "TIDAK"}));
        cmbBoolean.setPrototypeDisplayValue("TIDAK");
        int booleanWidth = cmbBoolean.getFontMetrics(cmbBoolean.getFont())
                .stringWidth("TIDAK") + 34;
        Dimension booleanSize = new Dimension(booleanWidth, 26);
        cmbBoolean.setPreferredSize(booleanSize);
        cmbBoolean.setMinimumSize(booleanSize);
        cmbBoolean.setMaximumSize(booleanSize);
        pnlBoolean.setOpaque(false);
        pnlBoolean.add(cmbBoolean);
        cmbBoolean.addActionListener(e -> {
            if (!loadingEditorValue && ownerTable != null
                    && ownerTable.isEditing()
                    && ownerTable.getCellEditor() == this) {
                stopCellEditing();
            }
        });

        // Textbox prosedur memenuhi ruang jawaban; tombol selalu menempel kanan.
        txtIcd9.setEditable(true); // tetap dapat dikoreksi/dihapus manual
        txtIcd9.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        txtIcd9.setPreferredSize(new Dimension(240, 26));
        txtIcd9.setMinimumSize(new Dimension(120, 26));
        txtIcd9.getDocument().addDocumentListener(
                new javax.swing.event.DocumentListener() {
            private void changed() {
                updateIcd9ValueInModel();
            }

            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }
        });
        txtIcd9.addActionListener(e -> stopCellEditing());

        btnCariIcd9.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        btnCariIcd9.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 10));
        btnCariIcd9.setForeground(Color.WHITE);
        btnCariIcd9.setBackground(new Color(37, 99, 235));
        btnCariIcd9.setFocusPainted(false);
        btnCariIcd9.setBorderPainted(false);
        btnCariIcd9.setContentAreaFilled(true);
        btnCariIcd9.setOpaque(true);
        btnCariIcd9.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        int searchButtonWidth = btnCariIcd9.getFontMetrics(btnCariIcd9.getFont())
                .stringWidth(btnCariIcd9.getText()) + 24;
        Dimension searchButtonSize = new Dimension(searchButtonWidth, 26);
        btnCariIcd9.setPreferredSize(searchButtonSize);
        btnCariIcd9.setMinimumSize(searchButtonSize);
        btnCariIcd9.setMaximumSize(searchButtonSize);

        pnlIcd9.setOpaque(false);
        // Beri jarak dari garis kanan card agar tombol tidak terlihat menempel.
        pnlIcd9.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 10));
        pnlIcd9.add(txtIcd9, BorderLayout.CENTER);
        pnlIcd9.add(btnCariIcd9, BorderLayout.EAST);
        
        btnCariIcd9.addActionListener(e -> {
            showIcd9SearchPopup(txtIcd9, kata -> daftarIcd9(katalog.get(), kata), this::applyIcd9Selection);
        });
    }

    private void applyIcd9Selection(String selectedCode) {
        String combined = appendIcd9Code(txtIcd9.getText(), selectedCode);
        txtIcd9.setText(combined);

        boolean committedByEditor = ownerTable != null
                && ownerTable.isEditing()
                && ownerTable.getCellEditor() == this
                && stopCellEditing();
        if (!committedByEditor && ownerTable != null
                && editingRow >= 0 && editingRow < ownerTable.getRowCount()
                && editingCol >= 0 && editingCol < ownerTable.getColumnCount()) {
            int modelRow = ownerTable.convertRowIndexToModel(editingRow);
            int modelColumn = ownerTable.convertColumnIndexToModel(editingCol);
            ownerTable.getModel().setValueAt(combined, modelRow, modelColumn);
        }
    }

    private void updateIcd9ValueInModel() {
        if (loadingEditorValue || ownerTable == null
                || !ownerTable.isEditing()
                || ownerTable.getCellEditor() != this
                || editingRow < 0 || editingRow >= ownerTable.getRowCount()
                || editingCol < 0 || editingCol >= ownerTable.getColumnCount()) {
            return;
        }
        int modelRow = ownerTable.convertRowIndexToModel(editingRow);
        int modelColumn = ownerTable.convertColumnIndexToModel(editingCol);
        String value = txtIcd9.getText();
        Object current = ownerTable.getModel().getValueAt(modelRow, modelColumn);
        if (current == null || !value.equals(current.toString())) {
            ownerTable.getModel().setValueAt(value, modelRow, modelColumn);
        }
    }
    
    // Menjaga urutan kode, menghapus duplikat, dan memakai pemisah koma.
    private String appendIcd9Code(String existing, String selectedCode) {
        java.util.LinkedHashSet<String> codes = new java.util.LinkedHashSet<>();
        if (existing != null && !existing.trim().isEmpty()) {
            for (String code : existing.split("[,;]")) {
                String trimmed = code.trim();
                if (!trimmed.isEmpty()) codes.add(trimmed);
            }
        }
        if (selectedCode != null && !selectedCode.trim().isEmpty()) {
            codes.add(selectedCode.trim());
        }
        return String.join(", ", codes);
    }

    @Override
    public java.awt.Component getTableCellEditorComponent(javax.swing.JTable table, Object value, boolean isSelected, int row, int column) {
        editingRow = row;
        editingCol = column;
        int modelRow = table.convertRowIndexToModel(row);
        String tipe = String.valueOf(table.getModel().getValueAt(modelRow, 2));
        String kriteriaText = String.valueOf(table.getModel().getValueAt(modelRow, 1)); // kolom "text"

        // --- Khusus untuk tipe boolean
        if ("boolean".equalsIgnoreCase(tipe)) {
            String val = value == null ? "TIDAK" : value.toString().trim();
            if ("true".equalsIgnoreCase(val) || "1".equals(val) || "Y".equalsIgnoreCase(val)) val = "YA";
            if ("false".equalsIgnoreCase(val) || "0".equals(val) || "T".equalsIgnoreCase(val) || "TDK".equalsIgnoreCase(val)) val = "TIDAK";
            if (!"YA".equalsIgnoreCase(val) && !"TIDAK".equalsIgnoreCase(val)) val = "TIDAK";
            loadingEditorValue = true;
            try {
                cmbBoolean.setSelectedItem(val.toUpperCase());
            } finally {
                loadingEditorValue = false;
            }
            active = pnlBoolean;
            return pnlBoolean;
        }

        // --- Untuk tipe text, cek apakah kriteria ini mengharuskan ICD-9
        if (isKriteriaTindakanMedis(kriteriaText)) {
            String currentValue = (value == null) ? "" : value.toString();
            loadingEditorValue = true;
            try {
                txtIcd9.setText(currentValue);
            } finally {
                loadingEditorValue = false;
            }
            active = pnlIcd9;
            return pnlIcd9;
        }

        // --- Text biasa (tanpa lookup)
        txtText.setText(value == null ? "" : value.toString());
        active = txtText;
        return txtText;
    }

    @Override
    public Object getCellEditorValue() {
        if (active == pnlBoolean) return cmbBoolean.getSelectedItem();
        if (active == pnlIcd9) return txtIcd9.getText();
        return txtText.getText();
    }

}
    private static class KriteriaJawabanRenderer extends javax.swing.table.DefaultTableCellRenderer {
        @Override
        public java.awt.Component getTableCellRendererComponent(javax.swing.JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            java.awt.Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            try {
                int modelRow = table.convertRowIndexToModel(row);
                String tipe = String.valueOf(table.getModel().getValueAt(modelRow, 2));
                if ("boolean".equalsIgnoreCase(tipe)) {
                    String val = value == null ? "" : value.toString().trim();
                    if ("true".equalsIgnoreCase(val) || "1".equals(val) || "Y".equalsIgnoreCase(val)) val = "YA";
                    if ("false".equalsIgnoreCase(val) || "0".equals(val) || "T".equalsIgnoreCase(val) || "TDK".equalsIgnoreCase(val)) val = "TIDAK";
                    setText(val.isEmpty() ? "Pilih YA/TIDAK" : val);
                }
            } catch (Exception ignore) {}
            return c;
        }
    }
    
    private void setStatus(String msg, boolean error) {
        lastProcessStatusMessage = safe(msg);
        lastProcessStatusError = error;
        tStatus.setLineWrap(true);
        tStatus.setWrapStyleWord(true);
        tStatus.setText("Status : " + lastProcessStatusMessage);
        updateStatusProcessStyle(msg, error);
        System.out.println("[BPJSRujukanSatuSehat] " + msg);
    }
    private void setStatus1(String msg, boolean error) {
    lblStatus.setForeground(error ? new java.awt.Color(180, 0, 0) : new java.awt.Color(0, 100, 0));
    lblStatus.setVerticalAlignment(javax.swing.SwingConstants.TOP);

    String text = "Status: " + safe(msg);

    lblStatus.setText(
        "<html>"
        + "<body style='width:460px; font-family:Segoe UI; font-size:11px;'>"
        + escapeHtml(text).replace("\n", "<br>")
        + "</body>"
        + "</html>"
    );

    System.out.println("[BPJSRujukanSatuSehat] " + msg);
}

private String escapeHtml(String s) {
    if (s == null) {
        return "";
    }
    return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
}

    // =================================================================
    //  PUBLIC API - dipanggil oleh BPJSDataSEP setelah pilih SEP
    // =================================================================

    /**
     * Set data SEP dan terkait dari row tbDataSEP yang dipilih.
     * Kolom yang dipakai (sesuai struktur tbDataSEP di BPJSDataSEP.java):
     *   0 No.SEP, 1 No.Rawat, 2 No.RM, 3 Nama Pasien,
     *   13 Kode Diagnosa (ICD-10), 14 Nama Diagnosa,
     *   15 Kode Poli BPJS, 16 Nama Poli, 44 Kd DPJP
     */
    public void setDataSEP(String noSep, String noRawat, String noRm, String namaPasien,
                           String kdPenyakit, String nmPenyakit,
                           String kdPoli, String nmPoli, String kdDokterRs) {
        this.noSep = safe(noSep);
        this.noRawat = safe(noRawat);
        this.noRm = safe(noRm);
        this.namaPasien = safe(namaPasien);
        this.kdPenyakit = safe(kdPenyakit);
        this.nmPenyakit = safe(nmPenyakit);
        this.kdPoliBpjs = safe(kdPoli);
        this.nmPoli = safe(nmPoli);
        this.kdDokterRs = safe(kdDokterRs);

        // Tampilkan ke field
        tNoSep.setText(this.noSep);
        tNoRawat.setText(this.noRawat);
        tPasien.setText(this.noRm + " - " + this.namaPasien);

        // Default: diagnosa & poli rujukan = diagnosa & poli kunjungan (user bisa ganti)
        this.kdPenyakitRujuk = this.kdPenyakit;
        this.nmPenyakitRujuk = this.nmPenyakit;
        this.kdPoliRujuk = this.kdPoliBpjs;
        this.nmPoliRujuk = this.nmPoli;
        tampilkanDiagnosaRujuk();
        tampilkanPoliRujuk();

        kosongkanPendekatanRujukan();
        kosongkanKriteriaRujukan();
        isiKelompokLayanan(0);
        kosongkanIdentitasRujukan();
        pulihkanDanSiapkanIdentitas();
    }

    public void setNoRawat(String NoRawat){
         this.noRawat = safe(NoRawat);     
    }
            
    public void loadData() {

    String SQL =
            "SELECT " +
            "    bs.no_sep, " +
            "    rp.no_rkm_medis AS norm, " +
            "    rp.no_rawat, " +
            "    ps.nm_pasien, " +
            "    sse.id_encounter, " +
            "    dp.kd_penyakit, " +
            "    py.nm_penyakit, " +
            "    rp.kd_poli AS kdpoli, " +
            "    mp.kd_poli_bpjs AS kdpolibpjs, " +
            "    mp.nm_poli_bpjs AS nmpolibpjs, " +
            "    rp.kd_dokter " +
            "FROM reg_periksa rp " +
            "LEFT JOIN pasien ps " +
            "    ON ps.no_rkm_medis = rp.no_rkm_medis " +
            "LEFT JOIN bridging_sep bs " +
            "    ON bs.no_rawat = rp.no_rawat " +
            "LEFT JOIN diagnosa_pasien dp " +
            "    ON dp.no_rawat = rp.no_rawat " +
            "    AND dp.prioritas = '1' " +
            "LEFT JOIN penyakit py " +
            "    ON py.kd_penyakit = dp.kd_penyakit " +
            "LEFT JOIN maping_poli_bpjs mp " +
            "    ON mp.kd_poli_rs = rp.kd_poli " +
            "LEFT JOIN satu_sehat_encounter sse " +
            "    ON sse.no_rawat = rp.no_rawat " +
            "WHERE rp.no_rawat = ? " +
            "LIMIT 1";

    try {

        ps = koneksi.prepareStatement(SQL);
        ps.setString(1, noRawat);

        rs = ps.executeQuery();

        if (rs.next()) {

            // =========================
            // DATA PASIEN
            // =========================
            this.noSep =
                    safe(rs.getString("no_sep"));

            this.noRm =
                    safe(rs.getString("norm"));

            this.namaPasien =
                    safe(rs.getString("nm_pasien"));

            this.kdPenyakit =
                    safe(rs.getString("kd_penyakit"));

            this.nmPenyakit =
                    safe(rs.getString("nm_penyakit"));

            this.kdPoliBpjs =
                    safe(rs.getString("kdpolibpjs"));

            this.nmPoli =
                    safe(rs.getString("nmpolibpjs"));

            this.kdDokterRs =
                    safe(rs.getString("kd_dokter"));

            // =========================
            // SATUSEHAT
            // =========================
            encounterRef =
                    safe(rs.getString("id_encounter"));

            // =========================
            // TAMPIL FIELD
            // =========================
            tNoSep.setText(this.noSep);

            tNoRawat.setText(this.noRawat);

            tPasien.setText(
                    this.noRm + " - " + this.namaPasien
            );

            tEncounter.setText(encounterRef);

            // =========================
            // DEFAULT RUJUKAN
            // =========================
            this.kdPenyakitRujuk =
                    this.kdPenyakit;

            this.nmPenyakitRujuk =
                    this.nmPenyakit;

            this.kdPoliRujuk =
                    this.kdPoliBpjs;

            this.nmPoliRujuk =
                    this.nmPoli;

            tampilkanDiagnosaRujuk();
            kosongkanPendekatanRujukan();
            kosongkanKriteriaRujukan();
            isiKelompokLayanan(0);

            tampilkanPoliRujuk();

            idPasienSatuSehat = "";
            kdDokterSatuSehat = "";
            tampilkanIdentitasRujukan();

        } else {

            showModernToast(
                    this,
                    "Data pasien tidak ditemukan.",
                    ToastMessage.WARNING,
                    0
            );

        }

    } catch (Exception e) {

        System.out.println(
                "Gagal load data rujukan : " + e);

    } finally {

        try {

            if (rs != null) {
                rs.close();
            }

            if (ps != null) {
                ps.close();
            }

        } catch (Exception e) {
            System.out.println(e);
        }

    }

    pulihkanDanSiapkanIdentitas();
}

    private void kosongkanIdentitasRujukan() {
        encounterRef = "";
        idPasienSatuSehat = "";
        kdDokterSatuSehat = "";
        tampilkanIdentitasRujukan();
    }

    private void tampilkanIdentitasRujukan() {
        tEncounter.setText(encounterRef);
        tIdPasienIhs.setText(idPasienSatuSehat);
        tIdDokterIhs.setText(kdDokterSatuSehat);
    }

    private boolean identitasRujukanLengkap() {
        return !encounterRef.isEmpty() && !idPasienSatuSehat.isEmpty() && !kdDokterSatuSehat.isEmpty();
    }

    private void pulihkanDanSiapkanIdentitas() {
        kodeSpesialis = kdPoliBpjs;
        loadSavedReferralSnapshot();
        updateReferralActionState();
        if (isShowing()) SwingUtilities.invokeLater(() -> siapkanIdentitasRujukan(false));
    }

    private void siapkanIdentitasRujukan(boolean manual) {
        if (menyiapkanIdentitas || !isShowing() || identitasRujukanLengkap()
                || !safe(tNoRujukanBpjs.getText()).isEmpty()) return;
        if (noSep.isEmpty() || noRawat.isEmpty() || noRm.isEmpty() || kdDokterRs.isEmpty()) {
            if (manual) showModernToast(this, "Buka kunjungan Rawat Jalan dengan SEP dan dokter yang sesuai.",
                    ToastMessage.WARNING, 0);
            return;
        }

        final String sep = noSep;
        final String rawat = noRawat;
        final String rm = noRm;
        final String dokter = kdDokterRs;
        menyiapkanIdentitas = true;
        updateReferralActionState();
        setStatus("Menyiapkan Encounter dan IHS SATUSEHAT...", false);

        new SwingWorker<BPJSSiapkanIdentitasRujukan.Hasil, Void>() {
            @Override protected BPJSSiapkanIdentitasRujukan.Hasil doInBackground() throws Exception {
                return new BPJSSiapkanIdentitasRujukan().siapkan(sep, rawat, rm, dokter);
            }

            @Override protected void done() {
                menyiapkanIdentitas = false;
                if (!isDisplayable()) return;
                if (!sep.equals(noSep) || !rawat.equals(noRawat) || !rm.equals(noRm)
                        || !dokter.equals(kdDokterRs)) {
                    updateReferralActionState();
                    siapkanIdentitasRujukan(false);
                    return;
                }
                try {
                    BPJSSiapkanIdentitasRujukan.Hasil hasil = get();
                    if (!safe(tNoRujukanBpjs.getText()).isEmpty()) return;
                    if (!hasil.encounter.isEmpty()) encounterRef = hasil.encounter;
                    if (!hasil.pasien.isEmpty()) idPasienSatuSehat = hasil.pasien;
                    if (!hasil.dokter.isEmpty()) kdDokterSatuSehat = hasil.dokter;
                    tampilkanIdentitasRujukan();
                    if (identitasRujukanLengkap()) {
                        setStatus("Encounter dan IHS siap. Pilih pendekatan rujukan untuk memuat kriteria BPJS.", false);
                    } else {
                        laporkanIdentitasBelumSiap(hasil.catatan.isEmpty()
                                ? "Encounter atau IHS SATUSEHAT belum tersedia. Klik [Coba Lagi]."
                                : String.join("\n", hasil.catatan));
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    laporkanIdentitasBelumSiap("Persiapan identitas terhenti. Klik [Coba Lagi].");
                } catch (java.util.concurrent.ExecutionException ex) {
                    laporkanIdentitasBelumSiap(BPJSSiapkanIdentitasRujukan.pesan(ex.getCause()));
                } finally {
                    updateReferralActionState();
                }
            }
        }.execute();
    }

    private void laporkanIdentitasBelumSiap(String pesan) {
        setStatus(pesan, true);
        if (isShowing()) showModernToast(this, pesan, ToastMessage.WARNING, 0);
    }

    // =================================================================
    //  ACTION: PILIH DIAGNOSA RUJUKAN (popup BPJSCekReferensiPenyakit)
    // =================================================================
    private void doPilihDiagnosa() {
        popupPenyakit.setSize(920, 560);
        popupPenyakit.getTable().clearSelection();
        popupPenyakit.setLocationRelativeTo(this);
        showModalDialogWithBlur(popupPenyakit);
        // hasil dipilih -> handler windowClosed di setupPopupListeners()
    }

    // =================================================================
    //  ACTION: PILIH POLI RUJUKAN (popup BPJSCekReferensiPoli)
    // =================================================================
    private void doPilihPoli() {
        popupPoli.setSize(920, 560);
        popupPoli.getTable().clearSelection();
        popupPoli.setLocationRelativeTo(this);
        showModalDialogWithBlur(popupPoli);
        // hasil dipilih -> handler windowClosed di setupPopupListeners()
    }

    // =================================================================
    //  DIALOG KONFIRMASI ENCOUNTER SATUSEHAT
    //  Hanya mengganti tampilan konfirmasi; proses POST tetap di method lama.
    // =================================================================
    private boolean showEncounterConfirmationDialog() {
        final javax.swing.JDialog dialog = new javax.swing.JDialog(this, true);
        final boolean[] confirmed = {false};

        dialog.setUndecorated(true);
        configureRoundedPopupWindow(dialog, true);
        dialog.setResizable(false);
        dialog.setTitle("Konfirmasi Encounter SATUSEHAT");
        dialog.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);

        java.awt.Color pageColor = new java.awt.Color(248, 250, 252);
        java.awt.Color lineColor = new java.awt.Color(226, 232, 240);
        java.awt.Color primaryColor = new java.awt.Color(37, 99, 235);

        javax.swing.JPanel root = new javax.swing.JPanel(new java.awt.BorderLayout());
        root.setBackground(pageColor);
        root.setBorder(new RoundedPopupBorder(
                new java.awt.Color(203, 213, 225)));

        javax.swing.JPanel header = new javax.swing.JPanel(new java.awt.BorderLayout(14, 0));
        header.setBackground(java.awt.Color.WHITE);
        header.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, lineColor),
                javax.swing.BorderFactory.createEmptyBorder(16, 28, 14, 12)));
        header.setPreferredSize(new java.awt.Dimension(10, 84));

        javax.swing.JPanel titleArea = new javax.swing.JPanel(new java.awt.BorderLayout(12, 0));
        titleArea.setOpaque(false);

        javax.swing.JPanel accent = new javax.swing.JPanel();
        accent.setBackground(primaryColor);
        accent.setPreferredSize(new java.awt.Dimension(5, 48));

        javax.swing.JPanel accentBox = new javax.swing.JPanel(new java.awt.GridBagLayout());
        accentBox.setOpaque(false);
        accentBox.add(accent);

        javax.swing.JPanel heading = new javax.swing.JPanel();
        heading.setOpaque(false);
        heading.setLayout(new javax.swing.BoxLayout(heading, javax.swing.BoxLayout.Y_AXIS));

        javax.swing.JLabel title = new javax.swing.JLabel("Konfirmasi Encounter SATUSEHAT");
        title.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 17));
        title.setForeground(new java.awt.Color(30, 41, 59));

        javax.swing.JLabel subtitle = new javax.swing.JLabel(
                "Periksa kembali data berikut sebelum dikirim.");
        subtitle.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        subtitle.setForeground(new java.awt.Color(100, 116, 139));
        subtitle.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 0, 0, 0));

        heading.add(title);
        heading.add(subtitle);
        titleArea.add(accentBox, java.awt.BorderLayout.WEST);
        titleArea.add(heading, java.awt.BorderLayout.CENTER);

        javax.swing.JPanel headerActions = new javax.swing.JPanel();
        headerActions.setOpaque(false);
        headerActions.setLayout(new javax.swing.BoxLayout(
                headerActions, javax.swing.BoxLayout.X_AXIS));

        javax.swing.JLabel satuSehatBadge = new EncounterPillLabel(
                "SATUSEHAT", new java.awt.Color(239, 246, 255), 8);
        satuSehatBadge.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        satuSehatBadge.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 10));
        satuSehatBadge.setForeground(new java.awt.Color(30, 64, 175));
        satuSehatBadge.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 13, 6, 13));
        satuSehatBadge.setPreferredSize(new java.awt.Dimension(100, 30));

        javax.swing.JButton close = createFlatCloseButton();
        close.setToolTipText("Tutup");
        close.addActionListener(e -> dialog.dispose());

        headerActions.add(satuSehatBadge);
        headerActions.add(javax.swing.Box.createHorizontalStrut(12));
        headerActions.add(close);

        header.add(titleArea, java.awt.BorderLayout.CENTER);
        header.add(headerActions, java.awt.BorderLayout.EAST);

        javax.swing.JPanel body = new javax.swing.JPanel();
        body.setBackground(pageColor);
        body.setLayout(new javax.swing.BoxLayout(body, javax.swing.BoxLayout.Y_AXIS));
        body.setBorder(javax.swing.BorderFactory.createEmptyBorder(16, 28, 26, 28));

        javax.swing.JPanel dataCard = createEncounterDataCard();
        dataCard.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        body.add(dataCard);
        body.add(javax.swing.Box.createVerticalStrut(12));

        javax.swing.JPanel warningCard = createEncounterMessageCard(
                true,
                "Perhatian",
                "Encounter yang telah dikirim tidak dapat diubah secara bebas. "
                + "Pastikan pasien, dokter, dan nomor rawat sudah sesuai.");
        warningCard.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        body.add(warningCard);
        body.add(javax.swing.Box.createVerticalStrut(12));

        javax.swing.JPanel processCard = createEncounterProcessCard();
        processCard.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        body.add(processCard);

        javax.swing.JPanel footer = new javax.swing.JPanel(new java.awt.BorderLayout(12, 0));
        footer.setBackground(java.awt.Color.WHITE);
        footer.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(1, 0, 0, 0, lineColor),
                javax.swing.BorderFactory.createEmptyBorder(12, 28, 12, 28)));
        footer.setPreferredSize(new java.awt.Dimension(10, 62));

        javax.swing.JLabel reminder = new javax.swing.JLabel(
                "Pastikan seluruh data telah sesuai sebelum melanjutkan.");
        reminder.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        reminder.setForeground(new java.awt.Color(100, 116, 139));

        javax.swing.JPanel actions = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);

        javax.swing.JButton cancelButton = new EncounterActionButton("Batal", false);
        styleEncounterDialogButton(cancelButton, false);
        cancelButton.setPreferredSize(new java.awt.Dimension(100, 34));
        cancelButton.addActionListener(e -> dialog.dispose());

        javax.swing.JButton confirmButton = new EncounterActionButton(
                "Buat Encounter", true);
        styleEncounterDialogButton(confirmButton, true);
        confirmButton.setIcon(new EncounterCheckIcon(java.awt.Color.WHITE, 14));
        confirmButton.setIconTextGap(7);
        confirmButton.setPreferredSize(new java.awt.Dimension(146, 34));
        confirmButton.addActionListener(e -> {
            confirmed[0] = true;
            dialog.dispose();
        });

        actions.add(cancelButton);
        actions.add(confirmButton);
        footer.add(reminder, java.awt.BorderLayout.CENTER);
        footer.add(actions, java.awt.BorderLayout.EAST);

        root.add(header, java.awt.BorderLayout.NORTH);
        root.add(body, java.awt.BorderLayout.CENTER);
        root.add(footer, java.awt.BorderLayout.SOUTH);
        dialog.setContentPane(root);

        dialog.getRootPane().setDefaultButton(confirmButton);
        dialog.getRootPane().getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(javax.swing.KeyStroke.getKeyStroke(
                        java.awt.event.KeyEvent.VK_ESCAPE, 0), "cancel-encounter");
        dialog.getRootPane().getActionMap().put("cancel-encounter",
                new javax.swing.AbstractAction() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent e) {
                        dialog.dispose();
                    }
                });

        installDialogDragSupport(header, dialog);
        dialog.setSize(760, 630);
        dialog.setLocationRelativeTo(this);
        showModalDialogWithBlur(dialog);
        return confirmed[0];
    }

    private javax.swing.JPanel createEncounterDataCard() {
        java.awt.Color lineColor = new java.awt.Color(226, 232, 240);

        javax.swing.JPanel card = new EncounterRoundedPanel(
                new java.awt.BorderLayout(), java.awt.Color.WHITE, lineColor, 10);
        card.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 240));
        card.setPreferredSize(new java.awt.Dimension(100, 240));

        javax.swing.JPanel cardHeader = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 14, 10));
        cardHeader.setOpaque(false);
        cardHeader.setBorder(javax.swing.BorderFactory.createMatteBorder(
                0, 0, 1, 0, lineColor));
        cardHeader.setPreferredSize(new java.awt.Dimension(10, 42));

        javax.swing.JLabel cardTitle = new javax.swing.JLabel("Data Encounter");
        cardTitle.setIcon(new EncounterDocumentIcon());
        cardTitle.setIconTextGap(8);
        cardTitle.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 13));
        cardTitle.setForeground(new java.awt.Color(30, 64, 175));
        cardHeader.add(cardTitle);

        javax.swing.JPanel rows = new javax.swing.JPanel();
        rows.setOpaque(false);
        rows.setLayout(new javax.swing.BoxLayout(rows, javax.swing.BoxLayout.Y_AXIS));

        rows.add(createEncounterDataRow(
                EncounterDataIcon.PATIENT,
                "Nama Pasien", namaPasien, false, false));
        rows.add(createEncounterDataRow(
                EncounterDataIcon.CLIPBOARD,
                "No. Rawat", noRawat, false, false));
        rows.add(createEncounterDataRow(
                EncounterDataIcon.ID_CARD,
                "IHS Pasien", idPasienSatuSehat, false, false));
        rows.add(createEncounterDataRow(
                EncounterDataIcon.DOCTOR,
                "IHS Dokter", kdDokterSatuSehat, false, false));
        rows.add(createEncounterDataRow(
                EncounterDataIcon.CALENDAR,
                "Tanggal Encounter",
                new java.text.SimpleDateFormat("dd MMMM yyyy",
                        new java.util.Locale("id", "ID")).format(new java.util.Date()),
                false, false));
        rows.add(createEncounterDataRow(
                EncounterDataIcon.FLAG,
                "Status Encounter", "ARRIVED", true, true));

        card.add(cardHeader, java.awt.BorderLayout.NORTH);
        card.add(rows, java.awt.BorderLayout.CENTER);
        return card;
    }

    private javax.swing.JPanel createEncounterDataRow(int iconType, String labelText,
            String valueText, boolean badgeValue, boolean lastRow) {
        javax.swing.JPanel row = new javax.swing.JPanel(new java.awt.BorderLayout(14, 0));
        row.setOpaque(false);
        row.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 33));
        row.setPreferredSize(new java.awt.Dimension(100, 33));

        javax.swing.border.Border padding = javax.swing.BorderFactory.createEmptyBorder(
                0, 14, 0, 14);
        if (lastRow) {
            row.setBorder(padding);
        } else {
            row.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createMatteBorder(
                            0, 0, 1, 0, new java.awt.Color(241, 245, 249)),
                    padding));
        }

        javax.swing.JPanel labelBox = new javax.swing.JPanel(
                new java.awt.BorderLayout(7, 0));
        labelBox.setOpaque(false);
        labelBox.setPreferredSize(new java.awt.Dimension(230, 30));

        javax.swing.JLabel icon = new javax.swing.JLabel(new EncounterDataIcon(iconType));
        icon.setPreferredSize(new java.awt.Dimension(22, 30));

        javax.swing.JLabel label = new javax.swing.JLabel(labelText);
        label.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        label.setForeground(new java.awt.Color(71, 85, 105));
        labelBox.add(icon, java.awt.BorderLayout.WEST);
        labelBox.add(label, java.awt.BorderLayout.CENTER);
        row.add(labelBox, java.awt.BorderLayout.WEST);

        if (badgeValue) {
            javax.swing.JPanel badgeBox = new javax.swing.JPanel(
                    new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 7));
            badgeBox.setOpaque(false);

            javax.swing.JLabel badge = new EncounterPillLabel(
                    safe(valueText), new java.awt.Color(37, 99, 235), 8);
            badge.setFont(new java.awt.Font(
                    "Segoe UI Semibold", java.awt.Font.PLAIN, 10));
            badge.setForeground(java.awt.Color.WHITE);
            badge.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 9, 3, 9));
            badgeBox.add(badge);
            row.add(badgeBox, java.awt.BorderLayout.CENTER);
        } else {
            javax.swing.JLabel value = new javax.swing.JLabel(safe(valueText));
            value.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12));
            value.setForeground(new java.awt.Color(30, 41, 59));
            row.add(value, java.awt.BorderLayout.CENTER);
        }
        return row;
    }

    private javax.swing.JPanel createEncounterMessageCard(boolean warning,
            String titleText, String messageText) {
        java.awt.Color background = warning
                ? new java.awt.Color(255, 251, 235)
                : new java.awt.Color(239, 246, 255);
        java.awt.Color foreground = warning
                ? new java.awt.Color(180, 83, 9)
                : new java.awt.Color(29, 78, 216);
        java.awt.Color border = warning
                ? new java.awt.Color(253, 230, 138)
                : new java.awt.Color(191, 219, 254);

        javax.swing.JPanel card = new EncounterRoundedPanel(
                new java.awt.BorderLayout(10, 0), background, border, 10);
        card.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 12, 8, 12));
        card.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 64));
        card.setPreferredSize(new java.awt.Dimension(100, 64));

        card.add(new EncounterCalloutIcon(warning), java.awt.BorderLayout.WEST);

        javax.swing.JPanel content = new javax.swing.JPanel();
        content.setOpaque(false);
        content.setLayout(new javax.swing.BoxLayout(content, javax.swing.BoxLayout.Y_AXIS));

        javax.swing.JLabel title = new javax.swing.JLabel(titleText);
        title.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 12));
        title.setForeground(foreground);
        title.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);

        javax.swing.JTextArea message = new javax.swing.JTextArea(messageText);
        message.setEditable(false);
        message.setFocusable(false);
        message.setOpaque(false);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        message.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        message.setForeground(new java.awt.Color(71, 85, 105));
        message.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 0, 0, 0));
        message.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);

        content.add(title);
        content.add(message);
        card.add(content, java.awt.BorderLayout.CENTER);
        return card;
    }

    private javax.swing.JPanel createEncounterProcessCard() {
        javax.swing.JPanel card = new EncounterRoundedPanel(
                new java.awt.BorderLayout(10, 0),
                new java.awt.Color(239, 246, 255),
                new java.awt.Color(191, 219, 254), 10);
        card.setBorder(javax.swing.BorderFactory.createEmptyBorder(9, 12, 9, 12));
        card.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 112));
        card.setPreferredSize(new java.awt.Dimension(100, 112));
        card.add(new EncounterCalloutIcon(false), java.awt.BorderLayout.WEST);

        javax.swing.JPanel content = new javax.swing.JPanel();
        content.setOpaque(false);
        content.setLayout(new javax.swing.BoxLayout(content, javax.swing.BoxLayout.Y_AXIS));

        javax.swing.JLabel title = new javax.swing.JLabel("Proses yang akan dilakukan");
        title.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 12));
        title.setForeground(new java.awt.Color(29, 78, 216));
        title.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 3, 0));
        title.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);

        content.add(title);
        content.add(createEncounterChecklistRow(
                "Membuat Encounter baru di SATUSEHAT"));
        content.add(createEncounterChecklistRow(
                "Menghubungkan pasien dengan dokter yang dipilih"));
        content.add(createEncounterChecklistRow(
                "Menyiapkan referensi Encounter untuk proses rujukan berikutnya"));
        card.add(content, java.awt.BorderLayout.CENTER);
        return card;
    }

    private javax.swing.JPanel createEncounterChecklistRow(String text) {
        javax.swing.JPanel row = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 1));
        row.setOpaque(false);
        row.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 22));
        row.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);

        javax.swing.JLabel label = new javax.swing.JLabel(text);
        label.setIcon(new EncounterCheckIcon(new java.awt.Color(37, 99, 235), 14));
        label.setIconTextGap(7);
        label.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        label.setForeground(new java.awt.Color(51, 65, 85));
        row.add(label);
        return row;
    }

    private static void styleEncounterDialogButton(javax.swing.JButton button, boolean primary) {
        button.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        button.setFont(new java.awt.Font("Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        button.setFocusPainted(false);
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setBorderPainted(false);

        if (primary) {
            button.setForeground(java.awt.Color.WHITE);
            button.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 12, 6, 12));
        } else {
            button.setForeground(new java.awt.Color(51, 65, 85));
            button.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 12, 6, 12));
        }
    }

    private static final class EncounterRoundedPanel extends javax.swing.JPanel {
        private final java.awt.Color fillColor;
        private final java.awt.Color outlineColor;
        private final int arc;

        EncounterRoundedPanel(java.awt.LayoutManager layout,
                java.awt.Color fillColor, java.awt.Color outlineColor, int arc) {
            super(layout);
            this.fillColor = fillColor;
            this.outlineColor = outlineColor;
            this.arc = arc;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            super.paintComponent(g);
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fillColor);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g2.setColor(outlineColor);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g2.dispose();
        }
    }

    private static final class EncounterPillLabel extends javax.swing.JLabel {
        private final java.awt.Color fillColor;
        private final int arc;

        EncounterPillLabel(String text, java.awt.Color fillColor, int arc) {
            super(text);
            this.fillColor = fillColor;
            this.arc = arc;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fillColor);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static final class EncounterActionButton extends javax.swing.JButton {
        private final boolean primary;

        EncounterActionButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setRolloverEnabled(true);
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);

            boolean pressed = getModel().isArmed() && getModel().isPressed();
            boolean rollover = getModel().isRollover();
            java.awt.Color fill;
            if (primary) {
                fill = pressed
                        ? new java.awt.Color(29, 78, 216)
                        : (rollover
                                ? new java.awt.Color(30, 64, 175)
                                : new java.awt.Color(37, 99, 235));
            } else {
                fill = pressed
                        ? new java.awt.Color(241, 245, 249)
                        : (rollover
                                ? new java.awt.Color(248, 250, 252)
                                : java.awt.Color.WHITE);
            }

            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 7, 7);
            if (!primary) {
                g2.setColor(new java.awt.Color(203, 213, 225));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 7, 7);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static final class DangerActionButton extends javax.swing.JButton {
        DangerActionButton(String text) {
            super(text);
            setRolloverEnabled(true);
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            try {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                java.awt.Color fill;
                if (!isEnabled()) {
                    fill = new java.awt.Color(203, 213, 225);
                } else if (getModel().isArmed() && getModel().isPressed()) {
                    fill = new java.awt.Color(153, 27, 27);
                } else if (getModel().isRollover()) {
                    fill = new java.awt.Color(185, 28, 28);
                } else {
                    fill = new java.awt.Color(220, 38, 38);
                }
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1,
                        getHeight() - 1, 7, 7);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    private static final class ReferralCopyIcon implements javax.swing.Icon {
        private final java.awt.Color color;

        ReferralCopyIcon(java.awt.Color color) {
            this.color = color;
        }

        @Override public int getIconWidth() { return 15; }
        @Override public int getIconHeight() { return 15; }

        @Override
        public void paintIcon(java.awt.Component component,
                java.awt.Graphics graphics, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) graphics.create();
            try {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(component.isEnabled()
                        ? color : new java.awt.Color(148, 163, 184));
                g2.setStroke(new java.awt.BasicStroke(1.3f));
                g2.drawRoundRect(x + 1, y + 1, 9, 10, 2, 2);
                g2.drawRoundRect(x + 5, y + 4, 9, 10, 2, 2);
            } finally {
                g2.dispose();
            }
        }
    }

    private static final class EncounterDataIcon implements javax.swing.Icon {
        static final int PATIENT = 0;
        static final int CLIPBOARD = 1;
        static final int ID_CARD = 2;
        static final int DOCTOR = 3;
        static final int CALENDAR = 4;
        static final int FLAG = 5;

        private final int type;

        EncounterDataIcon(int type) {
            this.type = type;
        }

        @Override public int getIconWidth() { return 18; }
        @Override public int getIconHeight() { return 18; }

        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new java.awt.Color(37, 99, 235));
            g2.setStroke(new java.awt.BasicStroke(1.5f,
                    java.awt.BasicStroke.CAP_ROUND,
                    java.awt.BasicStroke.JOIN_ROUND));

            if (type == PATIENT) {
                g2.drawOval(x + 6, y + 2, 6, 6);
                g2.drawArc(x + 3, y + 9, 12, 8, 0, 180);
            } else if (type == CLIPBOARD) {
                g2.drawRoundRect(x + 3, y + 3, 12, 13, 2, 2);
                g2.drawRoundRect(x + 6, y + 1, 6, 4, 2, 2);
                g2.drawLine(x + 6, y + 8, x + 12, y + 8);
                g2.drawLine(x + 6, y + 12, x + 12, y + 12);
            } else if (type == ID_CARD) {
                g2.drawRoundRect(x + 1, y + 3, 16, 12, 2, 2);
                g2.drawOval(x + 4, y + 6, 4, 4);
                g2.drawArc(x + 3, y + 10, 6, 3, 0, 180);
                g2.drawLine(x + 11, y + 7, x + 15, y + 7);
                g2.drawLine(x + 11, y + 11, x + 15, y + 11);
            } else if (type == DOCTOR) {
                g2.drawOval(x + 4, y + 2, 6, 6);
                g2.drawArc(x + 1, y + 9, 12, 8, 0, 180);
                g2.drawLine(x + 14, y + 10, x + 14, y + 16);
                g2.drawLine(x + 11, y + 13, x + 17, y + 13);
            } else if (type == CALENDAR) {
                g2.drawRoundRect(x + 2, y + 3, 14, 13, 2, 2);
                g2.drawLine(x + 2, y + 7, x + 16, y + 7);
                g2.drawLine(x + 6, y + 1, x + 6, y + 5);
                g2.drawLine(x + 12, y + 1, x + 12, y + 5);
                g2.fillRect(x + 5, y + 10, 2, 2);
                g2.fillRect(x + 10, y + 10, 2, 2);
            } else {
                g2.drawLine(x + 3, y + 2, x + 3, y + 17);
                java.awt.Polygon flag = new java.awt.Polygon(
                        new int[]{x + 4, x + 15, x + 12, x + 4},
                        new int[]{y + 3, y + 3, y + 9, y + 9}, 4);
                g2.drawPolygon(flag);
            }
            g2.dispose();
        }
    }

    private static final class EncounterDocumentIcon implements javax.swing.Icon {
        @Override public int getIconWidth() { return 18; }
        @Override public int getIconHeight() { return 18; }

        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new java.awt.Color(37, 99, 235));
            g2.setStroke(new java.awt.BasicStroke(1.7f,
                    java.awt.BasicStroke.CAP_ROUND,
                    java.awt.BasicStroke.JOIN_ROUND));
            g2.drawRoundRect(x + 2, y + 1, 13, 16, 2, 2);
            g2.drawLine(x + 5, y + 6, x + 12, y + 6);
            g2.drawLine(x + 5, y + 10, x + 12, y + 10);
            g2.drawLine(x + 5, y + 14, x + 10, y + 14);
            g2.dispose();
        }
    }

    private static final class EncounterCalloutIcon extends javax.swing.JComponent {
        private final boolean warning;

        EncounterCalloutIcon(boolean warning) {
            this.warning = warning;
            setPreferredSize(new java.awt.Dimension(26, 26));
            setMinimumSize(new java.awt.Dimension(26, 26));
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setStroke(new java.awt.BasicStroke(1.8f,
                    java.awt.BasicStroke.CAP_ROUND,
                    java.awt.BasicStroke.JOIN_ROUND));

            if (warning) {
                g2.setColor(new java.awt.Color(245, 158, 11));
                java.awt.Polygon triangle = new java.awt.Polygon(
                        new int[]{13, 3, 23}, new int[]{3, 22, 22}, 3);
                g2.drawPolygon(triangle);
                g2.drawLine(13, 9, 13, 15);
                g2.fillOval(12, 18, 2, 2);
            } else {
                g2.setColor(new java.awt.Color(37, 99, 235));
                g2.drawOval(3, 3, 20, 20);
                g2.drawLine(13, 11, 13, 18);
                g2.fillOval(12, 7, 2, 2);
            }
            g2.dispose();
        }
    }

    private static final class EncounterCheckIcon implements javax.swing.Icon {
        private final java.awt.Color color;
        private final int size;

        EncounterCheckIcon(java.awt.Color color, int size) {
            this.color = color;
            this.size = size;
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }

        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.setStroke(new java.awt.BasicStroke(1.7f,
                    java.awt.BasicStroke.CAP_ROUND,
                    java.awt.BasicStroke.JOIN_ROUND));
            g2.drawOval(x + 1, y + 1, size - 3, size - 3);
            g2.drawLine(x + 4, y + size / 2, x + 6, y + size - 5);
            g2.drawLine(x + 6, y + size - 5, x + size - 4, y + 4);
            g2.dispose();
        }
    }

    private void doBuatEncounter() {
        if (menyiapkanIdentitas) return;
        if (identitasRujukanLengkap()) {
            showModernToast(this, "Encounter dan IHS SATUSEHAT sudah tersedia.", TOAST_INFO, 0);
            return;
        }
        if (encounterRef.isEmpty() && !idPasienSatuSehat.isEmpty() && !kdDokterSatuSehat.isEmpty()
                && !showEncounterConfirmationDialog()) return;
        siapkanIdentitasRujukan(true);
    }

    /**
     * Mengambil seluruh kode tindakan ICD-9 yang sudah tercatat untuk no_rawat
     * aktif. Kode digabung dengan koma agar konsisten dengan tampilan textbox
     * tindakan medis dan tetap dikirim sebagai satu jawaban kriteria.
     */
    private String loadKodeTindakanPasien() {
        String rawat = safe(noRawat);
        if (rawat.isEmpty() && tNoRawat != null) {
            rawat = safe(tNoRawat.getText());
        }
        if (rawat.isEmpty()) return "";

        java.util.LinkedHashSet<String> kodeTindakan =
                new java.util.LinkedHashSet<>();
        String sql = "select kode from prosedur_pasien "
                + "where no_rawat=? order by kode";

        try (PreparedStatement statement = koneksi.prepareStatement(sql)) {
            statement.setString(1, rawat);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    String kode = safe(result.getString("kode"));
                    BPJSReferensiRujukanKompetensi.Referensi tindakan =
                            prosedurKompetensi.get(BPJSReferensiRujukanKompetensi.normalisasiProsedur(kode));
                    if (tindakan != null) kodeTindakan.add(tindakan.kode);
                }
            }
        } catch (Exception e) {
            System.out.println("Gagal mengambil tindakan medis untuk no_rawat "
                    + rawat + " : " + e.getMessage());
        }

        return String.join(", ", kodeTindakan);
    }

    // =================================================================
    //  Ambil kriteria BPJS otomatis saat pilihan pendekatan siap.
    // =================================================================
    private boolean bisaMuatKriteria() {
        return isShowing() && !restoringReferralSnapshot && !rujukanTerkunci()
                && diagnosaRujukDipilih() && pendekatanSiap()
                && pilihanKelompokLayanan() != null && identitasRujukanLengkap();
    }

    private List<String> kunciKriteria() {
        return java.util.Arrays.asList(noRawat, noSep, kdPenyakitRujuk, encounterRef, kodeFaskesSatuSehat,
                Integer.toString(versiKriteria));
    }

    private void jadwalkanKriteria() {
        if (!memuatKriteria && !jadwalKriteria.isRunning() && modelKriteria != null
                && modelKriteria.getRowCount() == 0 && bisaMuatKriteria()
                && !permintaanKriteriaTerakhir.equals(kunciKriteria())) {
            jadwalKriteria.start();
        }
    }

    private void muatKriteria(boolean lanjutCariFaskes) {
        if (memuatKriteria || !bisaMuatKriteria()) return;
        List<String> permintaan = kunciKriteria();
        if (!lanjutCariFaskes && permintaanKriteriaTerakhir.equals(permintaan)) return;
        jadwalKriteria.stop();
        permintaanKriteriaTerakhir = permintaan;
        memuatKriteria = true;
        String rawat = noRawat;
        String faskesAsal = kodeFaskesSatuSehat;
        String diagnosis = kdPenyakitRujuk;
        String encounter = encounterRef;
        statusKriteria("Sedang memuat kriteria BPJS.", "");
        setStatus("Mengambil kriteria BPJS sesuai pendekatan rujukan…", false);
        updateReferralActionState();

        new SwingWorker<JsonNode, Void>() {
            @Override protected JsonNode doInBackground() throws Exception {
                return new SisruteService(detail -> catatTransaksiRujukan(rawat, detail))
                        .getKriteriaRujukan(faskesAsal, diagnosis, encounter);
            }

            @Override protected void done() {
                boolean jalankanPencarian = false;
                try {
                    if (!permintaan.equals(kunciKriteria())) return;
                    if (!bisaMuatKriteria()) {
                        permintaanKriteriaTerakhir = java.util.Collections.emptyList();
                        return;
                    }
                    tampilkanKriteriaBpjs(get());
                    jalankanPencarian = lanjutCariFaskes && isCriteriaReadyForFaskes();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ex) {
                    Throwable sebab = ex.getCause();
                    String pesan = safe(sebab == null ? ex.getMessage() : sebab.getMessage());
                    statusKriteria("Kriteria BPJS gagal dimuat. Gunakan Cari Faskes untuk mencoba lagi.", pesan);
                    setStatus("Kriteria BPJS gagal dimuat. " + pesan, true);
                } catch (IllegalStateException ex) {
                    statusKriteria("Periksa kriteria BPJS pada Respon API.", safe(ex.getMessage()));
                    setStatus(safe(ex.getMessage()), true);
                } finally {
                    memuatKriteria = false;
                    updateReferralActionState();
                }
                if (jalankanPencarian) doCariFaskes();
            }
        }.execute();
    }

    private void statusKriteria(String keterangan, String detail) {
        if (kartuKriteria == null) return;
        kartuKriteria.subtitle.setText(keterangan);
        kartuKriteria.subtitle.setToolTipText(detail.isEmpty() ? null : detail);
    }

    private void tampilkanKriteriaBpjs(JsonNode resp) {
        JsonNode data = BPJSReferensiRujukanKompetensi.data(resp);
        JsonNode arr = data.path("kriteriaRujukan");
        if (!arr.isArray() || arr.size() == 0) {
            throw new IllegalStateException("BPJS belum mengembalikan daftar Kriteria Rujukan.");
        }
        idKriteriaRujukan = idRujukanBpjs(resp, data, "idKriteriaRujukan");
        pasangJejaring(data);
        for (JsonNode k : arr) {
            String tipe = k.path("type").asText();
            modelKriteria.addRow(new Object[]{
                k.path("linkId").asText(), k.path("text").asText(),
                tipe, defaultJawabanUntukTipe(tipe)
            });
        }
        boolean pendekatanDitemukan = terapkanJawabanPendekatan();
        if (!pendekatanDitemukan) {
            throw new IllegalStateException("Tidak ditemukan satu kriteria BPJS untuk pendekatan " + pendekatanTerpilih() + ".");
        }
        statusKriteria("Jawaban mengikuti pendekatan rujukan yang dipilih.", "");
        if (idKriteriaRujukan.isEmpty()) {
            setStatus("Kriteria siap. BPJS belum mengembalikan idKriteriaRujukan untuk pengiriman.", true);
        } else {
            setStatus("Kriteria BPJS siap sesuai pendekatan rujukan.", false);
        }
    }

    // =================================================================
    //  REFERENSI KELOMPOK LAYANAN, STRATA DAN SPESIALIS RBKP
    // =================================================================
    private void doCekStrataLayanan(boolean manual) {
        if (memuatStrata || !isShowing() || !bisaCekStrata()) return;
        jadwalCekStrata.stop();
        int versi = versiReferensiKompetensi;
        String rawat = noRawat;
        String diagnosis = kdPenyakitRujuk;
        int kelompok = nomorKelompokLayanan();
        List<String> kodeProsedur = kodeTindakanTerpilih();

        memuatStrata = true;
        cekStrataLayanan.setToolTipText("Mengambil strata dan spesialis dari BPJS…");
        spesialisKompetensi.setToolTipText("Sedang memuat referensi BPJS.");
        updateReferralActionState();

        new SwingWorker<BPJSReferensiRujukanKompetensi.Hasil, Void>() {
            @Override protected BPJSReferensiRujukanKompetensi.Hasil doInBackground() throws Exception {
                return BPJSReferensiRujukanKompetensi.ambil(
                        new SisruteService(detail -> catatTransaksiRujukan(rawat, detail)),
                        diagnosis, kelompok, kodeProsedur);
            }

            @Override protected void done() {
                try {
                    if (versi != versiReferensiKompetensi || !isShowing() || !bisaCekStrata()) return;
                    BPJSReferensiRujukanKompetensi.Hasil hasil = get();
                    idKelompokLayanan = hasil.idKelompok;
                    strataLayanan.setText(hasil.strata.nama);
                    kodeStrataKompetensi = hasil.strata.kode;
                    memuatPilihanSpesialis = true;
                    try {
                        spesialisKompetensi.setModel(new DefaultComboBoxModel<>(
                                hasil.daftarSpesialis.toArray(new BPJSReferensiRujukanKompetensi.Referensi[0])));
                        pilihSpesialisUntukPoli();
                    } finally {
                        memuatPilihanSpesialis = false;
                    }
                    muatSubspesialis();
                    cekStrataLayanan.setToolTipText("Perbarui referensi strata dan spesialis BPJS.");
                    if (hasil.kendalaSpesialis != null) {
                        laporkanKendalaKompetensi("Referensi spesialis RBKP", hasil.kendalaSpesialis, manual);
                    } else if (manual) {
                        setStatus(spesialisKompetensi.getSelectedItem() == null
                                ? "Pilih Spesialis RBKP sesuai poli tujuan."
                                : "Strata Layanan dan Spesialis RBKP telah diperbarui.", false);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ex) {
                    laporkanKendalaKompetensi("Referensi Strata Layanan",
                            ex.getCause() instanceof Exception ? (Exception) ex.getCause() : ex, manual);
                } finally {
                    memuatStrata = false;
                    updateReferralActionState();
                    if (versi != versiReferensiKompetensi) jadwalkanCekStrata();
                }
            }
        }.execute();
    }

    private void pilihSpesialisUntukPoli() {
        List<BPJSReferensiRujukanKompetensi.Referensi> daftar = new java.util.ArrayList<>();
        for (int i = 0; i < spesialisKompetensi.getItemCount(); i++) {
            daftar.add((BPJSReferensiRujukanKompetensi.Referensi) spesialisKompetensi.getItemAt(i));
        }
        BPJSReferensiRujukanKompetensi.Referensi spesialis =
                BPJSReferensiRujukanKompetensi.pilihanSpesialis(daftar, kdPoliRujuk, nmPoliRujuk);
        if (spesialis != null || memuatPilihanSpesialis) spesialisKompetensi.setSelectedItem(spesialis);
        pilihSubspesialisSesuaiPoli();
        spesialisKompetensi.setToolTipText(daftar.isEmpty() ? null
                : "Spesialis BPJS sesuai kelompok dan strata. Cari Faskes memakai Poli Rujuk.");
    }

    private void kosongkanSubspesialis() {
        versiSubspesialis++;
        subspesialisKompetensi.removeAllItems();
        subspesialisKompetensi.setToolTipText("Pilih spesialis RBKP untuk memuat subspesialis.");
    }

    private void pilihSubspesialisSesuaiPoli() {
        boolean sebelumnya = memuatPilihanSpesialis;
        memuatPilihanSpesialis = true;
        try {
            subspesialisKompetensi.setSelectedIndex(-1);
            for (int i = 0; i < subspesialisKompetensi.getItemCount(); i++) {
                BPJSReferensiRujukanKompetensi.Referensi kandidat =
                        (BPJSReferensiRujukanKompetensi.Referensi) subspesialisKompetensi.getItemAt(i);
                if (kandidat.kodePoli.equalsIgnoreCase(kdPoliRujuk)) {
                    subspesialisKompetensi.setSelectedIndex(i);
                    break;
                }
            }
        } finally {
            memuatPilihanSpesialis = sebelumnya;
        }
    }

    private void muatSubspesialis() {
        kosongkanSubspesialis();
        int versi = versiSubspesialis;
        int kelompok = idKelompokLayanan;
        String strata = kodeStrataKompetensi;
        BPJSReferensiRujukanKompetensi.Referensi spesialis =
                (BPJSReferensiRujukanKompetensi.Referensi) spesialisKompetensi.getSelectedItem();
        if (spesialis == null || kelompok <= 0 || strata.isEmpty() || rujukanTerkunci()) return;

        String rawat = noRawat;
        subspesialisKompetensi.setToolTipText("Mengambil subspesialis dari BPJS…");
        updateReferralActionState();
        new SwingWorker<List<BPJSReferensiRujukanKompetensi.Referensi>, Void>() {
            @Override protected List<BPJSReferensiRujukanKompetensi.Referensi> doInBackground() throws Exception {
                return BPJSReferensiRujukanKompetensi.subspesialis(
                        new SisruteService(detail -> catatTransaksiRujukan(rawat, detail)),
                        kelompok, strata, spesialis.kode);
            }

            @Override protected void done() {
                if (versi != versiSubspesialis || !rawat.equals(noRawat) || rujukanTerkunci()) return;
                memuatPilihanSpesialis = true;
                try {
                    List<BPJSReferensiRujukanKompetensi.Referensi> daftar = get();
                    subspesialisKompetensi.setModel(new DefaultComboBoxModel<>(
                            daftar.toArray(new BPJSReferensiRujukanKompetensi.Referensi[0])));
                    pilihSubspesialisSesuaiPoli();
                    subspesialisKompetensi.setToolTipText(daftar.isEmpty()
                            ? "BPJS belum mengembalikan subspesialis untuk pilihan ini."
                            : "Subspesialis dari BPJS. Pilihan ini mengisi Poli Rujuk.");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ex) {
                    String pesan = "Subspesialis BPJS: " + safe(ex.getCause().getMessage());
                    subspesialisKompetensi.setToolTipText(pesan);
                    setStatus(pesan, true);
                } finally {
                    memuatPilihanSpesialis = false;
                    updateReferralActionState();
                }
            }
        }.execute();
    }

    private void laporkanKendalaKompetensi(String label, Exception ex, boolean manual) {
        String pesan = label + ": " + safe(ex.getMessage());
        cekStrataLayanan.setToolTipText(pesan);
        spesialisKompetensi.setToolTipText(pesan);
        setStatus(pesan, true);
        if (manual) showModernToast(this, pesan, ToastMessage.ERROR, 0);
    }

    private String idRujukanBpjs(JsonNode response, JsonNode data, String nama) {
        String id = BPJSReferensiRujukanKompetensi.field(data, nama);
        return id.isEmpty() ? BPJSReferensiRujukanKompetensi.field(response, nama) : id;
    }

    private String kunciFaskes(String kodeSatuSehat, String kodePpk) {
        return safe(kodeSatuSehat) + "|" + safe(kodePpk);
    }

    private String alamatFaskesKandidat(int row) {
        JsonNode detail = detailFaskesRujukan.get(kunciFaskes(
                tableValue(modelFaskes, row, 1), tableValue(modelFaskes, row, 2)));
        return detail == null ? "" : BPJSReferensiRujukanKompetensi.field(detail, "alamatPpk");
    }

    private String idFaskesTerpilih() {
        return safe(idFaskesRujukan.get(kunciFaskes(selectedKdppkSatuSehatTujuan, selectedKdppkTujuan)));
    }

    private List<String> kunciPencarianKompetensi(String kriteriaJson) {
        return java.util.Arrays.asList(pendekatanTerpilih().name(), kdPenyakitRujuk,
                Integer.toString(idKelompokLayanan), idKriteriaRujukan,
                kdPoliRujuk,
                wilayahTerpilih().kode, kodeKabupatenRujukan(), tanggalIso(dtTglRencana),
                encounterRef, kriteriaJson);
    }

    // ACTION 2: POST /Sisrute/GetFaskesRujukan
    private void doCariFaskes() {
        if (!validateBeforeApi()) return;

        if (modelKriteria.getRowCount() == 0) {
            muatKriteria(true);
            return;
        }

        // Build JSON kriteria item
        String kriteriaJson = buildKriteriaJsonItem();
        if (kriteriaJson == null) return;  // user error sudah ditampilkan

        if (idKelompokLayanan == 0 || memuatStrata) {
            setStatus("Tunggu referensi strata dan kelompok layanan BPJS siap.", true);
            return;
        }
        clearFaskesResultsAfterCriteriaChange();

        BPJSRujukanJejaringRalan.Wilayah provinsi = wilayahTerpilih();
        if (provinsi.kode.isEmpty()) {
            setStatus("Pilih provinsi tujuan dari jejaring BPJS di Data Klinis.", true);
            tahapRalan.tampil(BPJSRujukanTahapRalan.KLINIS, true);
            return;
        }
        String kdProv = provinsi.kode;
        String nmProv = provinsi.nama;
        String kdKab = kodeKabupatenRujukan();
        String nmKab = namaKabupatenRujukan();

        // Tanggal rencana
        String tglRencana = tanggalIso(dtTglRencana);

        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        setStatus("Memanggil GetFaskesRujukan...", false);
        try {
            JsonNode resp = sisrute.getFaskesRujukan(
                    kodeFaskesSatuSehat, kdPenyakitRujuk, idKelompokLayanan, kdPoliRujuk,
                    tglRencana, kriteriaJson,
                    kdProv, nmProv, kdKab, nmKab,
                    encounterRef);

            JsonNode data = BPJSReferensiRujukanKompetensi.data(resp);

            if (txtCariFaskesUi != null) {
                txtCariFaskesUi.setText("");
            }
            modelFaskes.setRowCount(0);
            selectedKdppkTujuan = "";
            selectedNmppkTujuan = "";

            JsonNode list = data.path("list");
            if (!list.isArray()) throw new IllegalStateException("Daftar faskes belum dikembalikan BPJS.");
            int count = data.path("count").asInt(list.size());
            String idPencarian = idRujukanBpjs(resp, data, "idFaskesRujukan");

            if (list.isArray()) {
                for (JsonNode f : list) {
                    //antisipasi kalau ganto kode dari organization menjadi lainnya 
                    String kodeFaskesSatuSehat = f.path("kodeFaskesSatuSehat").asText();

                    if (kodeFaskesSatuSehat.contains("/")) {
                        kodeFaskesSatuSehat =
                            kodeFaskesSatuSehat.substring(
                                kodeFaskesSatuSehat.lastIndexOf("/") + 1
                            );
                    }

                    String id = BPJSReferensiRujukanKompetensi.field(f, "idFaskesRujukan");
                    String kunci = kunciFaskes(kodeFaskesSatuSehat, f.path("kdppk").asText());
                    idFaskesRujukan.put(kunci, id.isEmpty() ? idPencarian : id);
                    detailFaskesRujukan.put(kunci, f);
                    modelFaskes.addRow(new Object[]{
                        Boolean.FALSE,
                        kodeFaskesSatuSehat,
                        f.path("kdppk").asText(),
                        f.path("nmppk").asText(),
                        f.path("kelas").asText(),
                        BPJSReferensiRujukanKompetensi.field(f, "strataSatuSehat"),                        
                        f.path("nmkc").asText(),
                        f.path("distance").asText(),
                        f.path("kapasitas").asText(),
                        f.path("persentase").asText(),
                        tampilkanJadwalFaskes(f.path("jadwal"))
                    });
                }
            }

            pencarianKompetensi = kunciPencarianKompetensi(kriteriaJson);
            if (kartuFaskes != null) kartuFaskes.setExpanded(true, true);
            boolean idFaskesTersedia = idFaskesRujukan.values().stream().anyMatch(id -> !id.isEmpty());
            if (!idFaskesTersedia && list.size() > 0) {
                String pesan = "Faskes ditemukan, tetapi BPJS belum mengembalikan idFaskesRujukan.";
                setStatus(pesan, true);
                showModernToast(this, pesan, ToastMessage.WARNING, 0);
            } else {
                setStatus("Ditemukan " + count + " faskes. Pilih satu faskes tujuan.", false);
            }
            if (modelFaskes.getRowCount() > 0 && txtCariFaskesUi != null) {
                javax.swing.SwingUtilities.invokeLater(() -> {
                    txtCariFaskesUi.requestFocusInWindow();
                    txtCariFaskesUi.setCaretPosition(
                            txtCariFaskesUi.getDocument().getLength());
                    txtCariFaskesUi.repaint();
                });
            }

        } catch (Exception ex) {
            handleApiError(ex);
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
    }

    /** Build kriteriaRujukan.item JSON dari isi tabel. */
    private String buildKriteriaJsonItem() {
        if (!commitCriteriaCellEditing()) return null;
        if (!isCriteriaReadyForFaskes()) {
            if (pendekatanTerpilih() == PendekatanRujukan.TINDAKAN && !pendekatanSiap()) {
                showDetailToast(this, "Data rujukan belum lengkap", "Pilih tindakan medis dari daftar.",
                        "Kolom · Tindakan Medis", ToastMessage.WARNING, 0, null, null);
                kodeTindakanRujuk.requestFocusInWindow();
            } else {
                showModernToast(this, "Lengkapi pendekatan dan cek kembali jawaban kriteria rujukan.",
                        ToastMessage.WARNING, 0);
            }
            return null;
        }

        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < modelKriteria.getRowCount(); i++) {
            String linkId = String.valueOf(modelKriteria.getValueAt(i, 0));
            String text = String.valueOf(modelKriteria.getValueAt(i, 1));
            String type = String.valueOf(modelKriteria.getValueAt(i, 2));
            String jwb = String.valueOf(modelKriteria.getValueAt(i, 3)).trim();

            if (isKriteriaTindakanMedis(text) && !jwb.isEmpty()) {
                for (String kode : jwb.split("[,;]", -1)) {
                    if (!prosedurKompetensi.containsKey(BPJSReferensiRujukanKompetensi.normalisasiProsedur(kode))) {
                        setStatus("Tindakan ICD-9 " + kode.trim()
                                + " belum terverifikasi untuk kelompok yang dipilih di BPJS.", true);
                        return null;
                    }
                }
            }

            if (i > 0) sb.append(",");
            sb.append("{")
              .append("\"linkId\":\"").append(linkId).append("\",")
              .append("\"text\":\"").append(escape(text)).append("\",")
              .append("\"answer\":[{");

            if ("boolean".equalsIgnoreCase(type)) {
                String bool = normalisasiBooleanKriteria(jwb);
                if (bool == null) {
                    showModernToast(this,
                            "Baris " + (i + 1)
                                    + ": jawaban tipe boolean harus dipilih YA atau TIDAK.",
                            ToastMessage.WARNING, 0);
                    return null;
                }
                sb.append("\"valueBoolean\":").append(bool);
            } else {
                sb.append("\"valueString\":\"").append(escape(jwb)).append("\"");
            }

            sb.append("}]}");
        }
        sb.append("]");
        return sb.toString();
    }

    // =================================================================
    //  ACTION 3: KIRIM RUJUKAN
    //  POST /Sisrute/postKunjungan
    // =================================================================
    private boolean rujukanTerkunci() {
        return tNoRujukanBpjs != null && !safe(tNoRujukanBpjs.getText()).isEmpty()
                && nomorRujukanDiubah.isEmpty();
    }

    private boolean konfirmasiKirimRujukan(String nomorUbah) {
        boolean ubah = !nomorUbah.isEmpty();
        String judul = ubah ? "Simpan perubahan rujukan?" : "Kirim rujukan?";
        String detail = "Pasien · " + namaPasien + "\nFaskes tujuan · " + selectedNmppkTujuan;
        if (ubah) detail += "\nNo. rujukan · " + nomorUbah;
        JDialog dialog = new JDialog(this, judul, true);
        configureRoundedPopupWindow(dialog, true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        PanelDetailRujukan card = new PanelDetailRujukan(areaPesanRujukan(this), TOAST_INFO, judul,
                ubah ? "Perubahan akan dikirim ke BPJS." : "Rujukan akan dikirim ke BPJS.",
                detail, ubah ? "Simpan Perubahan" : "Kirim Rujukan", "Batal");
        boolean[] dikonfirmasi = {false};
        pasangTombolPesan(dialog, card, () -> dikonfirmasi[0] = true);
        dialog.setContentPane(card);
        dialog.getRootPane().setDefaultButton(card.closeButton);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        showModalDialogWithBlur(dialog);
        return dikonfirmasi[0];
    }

    private void doKirimRujukan() {
        final String nomorUbah = nomorRujukanDiubah;
        final boolean ubah = !nomorUbah.isEmpty();
        if (rujukanTerkunci()) {
            showModernToast(this,
                    "Rujukan aktif sudah terbit. Hapus rujukan tersebut terlebih "
                            + "dahulu sebelum mengirim ke faskes lain.",
                    ToastMessage.WARNING, 0);
            return;
        }

        if (!validateBeforeApi()) return;
        if (!commitCriteriaCellEditing()) return;

        if (selectedKdppkTujuan.isEmpty()) {
            showModernToast(this,
                    "Pilih satu faskes tujuan.",
                    ToastMessage.WARNING, 0);
            return;
        }

        if (modelKriteria.getRowCount() == 0) {
            showModernToast(this,
                    "Kriteria otomatis BPJS belum tersedia.",
                    ToastMessage.WARNING, 0);
            return;
        }

        String kriteriaJson = buildKriteriaJsonItem();
        if (kriteriaJson == null) return;

        if (!pencarianKompetensi.equals(kunciPencarianKompetensi(kriteriaJson))) {
            clearFaskesResultsAfterCriteriaChange();
            setStatus("Data rujukan berubah. Cari ulang faskes sebelum mengirim.", true);
            return;
        }
        String idFaskes = idFaskesTerpilih();
        if (!detailFaskesRujukan.containsKey(kunciFaskes(selectedKdppkSatuSehatTujuan, selectedKdppkTujuan))) {
            showModernToast(this, "Detail faskes tujuan belum tersedia. Ulangi Cari Faskes.",
                    ToastMessage.WARNING, 0);
            return;
        }
        if (idKriteriaRujukan.isEmpty() || idFaskes.isEmpty()) {
            showModernToast(this, idKriteriaRujukan.isEmpty()
                    ? "BPJS belum mengembalikan idKriteriaRujukan."
                    : "BPJS belum mengembalikan idFaskesRujukan untuk faskes terpilih.", ToastMessage.WARNING, 0);
            return;
        }
        if (!validateLocalReferralStorage()) return;

        if (!konfirmasiKirimRujukan(nomorUbah)) return;

        SisruteService.InsertRujukanRequest req = new SisruteService.InsertRujukanRequest();
        req.noSep = noSep;
        req.tglRujukan = tanggalIso(dtTglRujukan);
        req.tglRencanaKunjungan = tanggalIso(dtTglRencana);
        req.ppkDirujuk = selectedKdppkTujuan;  // pakai kode dari hasil GetFaskesRujukan
        req.jnsPelayanan = cbJnsPelayanan.getSelectedItem().toString().substring(0, 1);
        req.catatan = taCatatan.getText();
        req.diagRujukan = kdPenyakitRujuk;
        req.tipeRujukan = cbTipeRujukan.getSelectedItem().toString().substring(0, 1);
        req.poliRujukan = kdPoliRujuk;
        req.user = user;

        req.kodeFaskesSatuSehat = kodeFaskesSatuSehat;
        req.idPasienSatuSehat = idPasienSatuSehat;
        req.kdppkSatuSehatTujuanRujukan = selectedKdppkSatuSehatTujuan;
        req.kdDokterSatuSehat = kdDokterSatuSehat;
        req.encounterReference = encounterRef;
        req.patientInstruction = "Rujukan ke " + selectedNmppkTujuan;
        req.kriteriaJsonItem = kriteriaJson;
        req.keteranganRujukan = taKeterangan.getText().isEmpty()
                ? "Rujukan ke " + selectedNmppkTujuan
                : taKeterangan.getText();

        BPJSRujukanJejaringRalan.Wilayah provinsi = wilayahTerpilih();
        req.kodePropinsi = provinsi.kode;
        req.namaPropinsi = provinsi.nama;
        req.kodeKabupaten = kodeKabupatenRujukan();
        req.namaKabupaten = namaKabupatenRujukan();
        req.idKelompokLayanan = idKelompokLayanan;
        req.idKriteriaRujukan = idKriteriaRujukan;
        req.idFaskesRujukan = idFaskes;
        req.kodeFaskesPerujukBPJS = akses.getkodeppkbpjs();

        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        setStatus(ubah ? "Mengubah rujukan..." : "Mengirim rujukan...", false);
        String judulGagal = ubah ? "Perubahan rujukan gagal disimpan" : "Rujukan gagal dikirim";
        int riwayatAwal = apiResponseHistory.size();
        try {
            JsonNode resp = ubah ? sisrute.updateRujukan(nomorUbah, req) : sisrute.insertRujukan(req);

            if (!SisruteService.isOk(resp)) {
                String pesan = SisruteService.getMessage(resp);
                String kode = resp == null ? "" : resp.path("metaData").path("code").asText();
                tampilkanGagalKirim(judulGagal, pesan, kode.isBlank() ? "" : "Kode BPJS · " + kode,
                        apiResponseHistory.size() > riwayatAwal);
                setStatus("Gagal: " + pesan, true);
                return;
            }

            // Ambil noRujukan dari response
            JsonNode rujuk = resp.path("response").path("rujukan");
            String noRujukan = rujuk.path("noRujukan").asText();
            String noRujukanSatuSehat = rujuk.path("noRujukanSatuSehat").asText();
            String serviceRequestId = rujuk.path("serviceRequestId").asText();
            if (ubah) {
                nomorRujukanDiubah = "";
                updateReferralActionState();
                if (!safe(noRujukan).isEmpty() && !nomorUbah.equals(noRujukan.trim())) {
                    throw new IllegalStateException("BPJS mengembalikan nomor rujukan berbeda. Periksa status di VClaim sebelum mengulang.");
                }
                noRujukan = nomorUbah;
                if (safe(noRujukanSatuSehat).isEmpty()) noRujukanSatuSehat = noRujukanSatusehat;
                if (safe(serviceRequestId).isEmpty()) serviceRequestId = activeServiceRequestId;
            }

            tNoRujukanBpjs.setText(noRujukan.trim());
            tNoRujukanSatuSehat.setText(noRujukanSatuSehat.trim());
            noRujukanBPJS = noRujukan.trim();
            noRujukanSatusehat = noRujukanSatuSehat.trim();
            activeServiceRequestId = safe(serviceRequestId);
            periksaStatusResume(false);
            referralPersisted = false;
            updateReferralActionState();

            // Snapshot lengkap adalah penyimpanan utama untuk memulihkan form.
            // Tiga tabel bridging lama tetap diisi untuk kompatibilitas modul lain.
            boolean tersimpanLokal = saveToDb(
                    req, noRujukan, noRujukanSatuSehat, serviceRequestId, ubah);
            if (!tersimpanLokal) {
                showDetailToast(this, "Rujukan terbit, penyimpanan lokal gagal",
                        "Rujukan sudah diterbitkan oleh BPJS/SATUSEHAT, tetapi "
                                + "data lokal gagal disimpan. Jangan tutup form. "
                                + "Nomor rujukan masih dapat disalin atau dihapus.",
                        "No. rujukan · " + noRujukan + "\n" + safe(lastLocalSaveError),
                        ToastMessage.ERROR, 0, null, null);
                setStatus("Rujukan terbit, tetapi penyimpanan lokal gagal. No Rujukan: "
                        + noRujukan, true);
                return;
            }

            referralPersisted = true;
            updateReferralActionState();
            String nomorTerbit = noRujukanBPJS;
            String detail = "No. rujukan · " + nomorTerbit;
            if (!noRujukanSatusehat.isEmpty()) detail += "\nNo. rujukan SATUSEHAT · " + noRujukanSatusehat;
            if (!activeServiceRequestId.isEmpty()) detail += "\nService Request · " + activeServiceRequestId;
            showDetailToast(this, ubah ? "Rujukan berhasil diperbarui" : "Rujukan berhasil dikirim",
                    "Surat dan resume rujukan siap dibuka.", detail, ToastMessage.SUCCESS, 0,
                    "Lihat Surat", () -> {
                        if (nomorTerbit.equals(safe(tNoRujukanBpjs.getText()))) bukaSuratDanResumeRujukan();
                    });
            setStatus("Berhasil. No Rujukan: " + noRujukan, false);

            // Preview hanya dibuka sesudah API sukses dan seluruh transaksi DB
            // selesai. invokeLater memastikan cursor WAIT sudah dipulihkan dulu.
            javax.swing.SwingUtilities.invokeLater(
                    this::bukaSuratDanResumeRujukan);

        } catch (Exception ex) {
            handleApiError(ex, judulGagal, apiResponseHistory.size() > riwayatAwal);
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
    }

    private void tampilkanGagalKirim(String judul, String pesan, String detail, boolean adaRespon) {
        ApiResponseEntry rekaman = adaRespon ? apiResponseHistory.get(apiResponseHistory.size() - 1) : null;
        showDetailToast(this, judul, pesan.isBlank() ? "Rujukan belum mendapat respons sukses." : pesan,
                detail, ToastMessage.ERROR, 0,
                rekaman == null ? null : "Lihat Respon API", rekaman == null ? null : () -> {
                    if (apiResponseHistory.contains(rekaman)) showApiResponseDialog(rekaman);
                });
    }

    /**
     * Menyiapkan tabel milik fitur ini sebelum API menerbitkan rujukan. V11
     * hanya memeriksa tabel dan langsung menghentikan proses ketika tabel
     * snapshot belum pernah dibuat. V12 membuat tiga tabel khusus fitur ini
     * secara otomatis dan memperbarui key tabel kriteria tanpa menyentuh isi
     * tabel bridging BPJS bawaan Khanza.
     */
    private boolean validateLocalReferralStorage() {
        try {
            ensureLocalReferralStorage();
        } catch (Exception ex) {
            String detail = friendlyLocalDatabaseError(ex);
            showModernToast(this,
                    "Penyimpanan rujukan belum dapat disiapkan otomatis. "
                            + "Pastikan user database memiliki izin CREATE/ALTER.\n"
                            + "Detail: " + detail,
                    ToastMessage.ERROR, 0);
            setStatus("Penyimpanan lokal gagal disiapkan; API belum dipanggil.",
                    true);
            System.out.println("Gagal menyiapkan tabel rujukan SatuSehat: " + ex);
            return false;
        }

        java.util.LinkedHashSet<String> requiredTables =
                new java.util.LinkedHashSet<>();
        requiredTables.add(SNAPSHOT_TABLE);
        requiredTables.add("bridging_kriteria_rujukan_satusehat");
        requiredTables.add("bridging_rujukan_satusehat");
        requiredTables.add("bridging_rujukan_bpjs");

        requiredTables.add("master_faskes_rujukan");

        String tableSql = "select table_name from information_schema.tables "
                + "where table_schema=database() and table_name in (?,?,?,?,?)";
        try (PreparedStatement statement = koneksi.prepareStatement(tableSql)) {
            statement.setString(1, SNAPSHOT_TABLE);
            statement.setString(2, "bridging_kriteria_rujukan_satusehat");
            statement.setString(3, "bridging_rujukan_satusehat");
            statement.setString(4, "bridging_rujukan_bpjs");
            statement.setString(5, "master_faskes_rujukan");
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    String found = safe(result.getString(1));
                    java.util.Iterator<String> iterator =
                            requiredTables.iterator();
                    while (iterator.hasNext()) {
                        if (iterator.next().equalsIgnoreCase(found)) {
                            iterator.remove();
                            break;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            showModernToast(this,
                    "Tidak dapat memeriksa tabel penyimpanan lokal: "
                            + safe(ex.getMessage()),
                    ToastMessage.ERROR, 0);
            setStatus("Pemeriksaan database gagal; API belum dipanggil.", true);
            return false;
        }

        if (!requiredTables.isEmpty()) {
            showModernToast(this,
                    "Tabel penyimpanan yang belum tersedia: "
                            + String.join(", ", requiredTables) + "."
                            + (requiredTables.contains("master_faskes_rujukan")
                                    ? " Jalankan 02_master_faskes_rujukan.sql." : "")
                            + " Rujukan belum dikirim.",
                    ToastMessage.ERROR, 0);
            setStatus("Penyimpanan lokal belum lengkap; API belum dipanggil.",
                    true);
            return false;
        }

        return hasCompositeCriteriaKey();
    }

    private void ensureLocalReferralStorage() throws Exception {
        if (!databaseTableExists(SNAPSHOT_TABLE)) {
            executeStorageDdl("create table if not exists `"
                + SNAPSHOT_TABLE + "` ("
                + "`no_rawat` varchar(17) not null,"
                + "`no_sep` varchar(40) not null default '',"
                + "`no_rujukan_bpjs` varchar(50) not null,"
                + "`no_rujukan_satusehat` varchar(100) not null default '',"
                + "`service_request_id` varchar(100) not null default '',"
                + "`no_rkm_medis` varchar(20) not null default '',"
                + "`nama_pasien` varchar(100) not null default '',"
                + "`kode_faskes_satusehat` varchar(100) not null default '',"
                + "`id_pasien_satusehat` varchar(100) not null default '',"
                + "`kdppk_satusehat_tujuan` varchar(100) not null default '',"
                + "`kode_ppk_tujuan` varchar(50) not null default '',"
                + "`nama_faskes_tujuan` varchar(255) not null default '',"
                + "`kd_dokter_rs` varchar(20) not null default '',"
                + "`kd_dokter_satusehat` varchar(100) not null default '',"
                + "`encounter_reference` varchar(100) not null default '',"
                + "`patient_instruction` text not null,"
                + "`keterangan_rujukan` text not null,"
                + "`user` varchar(50) not null default '',"
                + "`form_json` longtext not null,"
                + "`kriteria_json` longtext not null,"
                + "`faskes_json` longtext not null,"
                + "`response_api_json` longtext not null,"
                + "`created_at` datetime not null,"
                + "`updated_at` datetime not null,"
                + "primary key (`no_rawat`),"
                + "unique key `uk_brsf_no_rujukan_bpjs` "
                + "(`no_rujukan_bpjs`),"
                + "key `idx_brsf_no_sep` (`no_sep`),"
                + "key `idx_brsf_no_rujukan_satusehat` "
                + "(`no_rujukan_satusehat`)"
                + ") engine=InnoDB default charset=utf8mb4");
        }

        if (!databaseTableExists("bridging_rujukan_satusehat")) {
            executeStorageDdl("create table if not exists "
                + "`bridging_rujukan_satusehat` ("
                + "`no_rujukan` varchar(50) not null,"
                + "`no_rujukan_satusehat` varchar(100) not null default '',"
                + "`service_request_id` varchar(100) not null default '',"
                + "`kode_faskes_satusehat` varchar(100) not null default '',"
                + "`id_pasien_satusehat` varchar(100) not null default '',"
                + "`kdppk_satusehat_tujuan` varchar(100) not null default '',"
                + "`nama_faskes_tujuan` varchar(255) not null default '',"
                + "`kd_dokter_satusehat` varchar(100) not null default '',"
                + "`encounter_reference` varchar(100) not null default '',"
                + "`patient_instruction` text not null,"
                + "`keterangan_rujukan` text not null,"
                + "`kode_propinsi` varchar(10) not null default '',"
                + "`nama_propinsi` varchar(100) not null default '',"
                + "`kode_kabupaten` varchar(10) not null default '',"
                + "`nama_kabupaten` varchar(100) not null default '',"
                + "`kode_poli_rujuk` varchar(20) not null default '',"
                + "`created_at` datetime not null default current_timestamp,"
                + "`update_at` datetime not null default current_timestamp "
                + "on update current_timestamp,"
                + "primary key (`no_rujukan`),"
                + "key `idx_brss_no_rujukan_satusehat` "
                + "(`no_rujukan_satusehat`),"
                + "key `idx_brss_service_request_id` (`service_request_id`)"
                + ") engine=InnoDB default charset=utf8mb4");
        }

        if (!databaseTableExists("bridging_kriteria_rujukan_satusehat")) {
            executeStorageDdl("create table if not exists "
                + "`bridging_kriteria_rujukan_satusehat` ("
                + "`no_rujukan` varchar(50) not null,"
                + "`link_id` varchar(50) not null,"
                + "`pertanyaan` varchar(500) not null default '',"
                + "`tipe` varchar(20) not null default '',"
                + "`jawaban_boolean` varchar(5) not null default '',"
                + "`jawaban_text` text not null,"
                + "primary key (`no_rujukan`,`link_id`),"
                + "key `idx_bkrss_link_id` (`link_id`)"
                + ") engine=InnoDB default charset=utf8mb4");
        }

        migrateCriteriaCompositeKey();
    }

    private boolean databaseTableExists(String tableName) throws Exception {
        String sql = "select count(*) from information_schema.tables "
                + "where table_schema=database() and table_name=?";
        try (PreparedStatement statement = koneksi.prepareStatement(sql)) {
            statement.setString(1, tableName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getInt(1) > 0;
            }
        }
    }

    private void executeStorageDdl(String sql) throws Exception {
        try (java.sql.Statement statement = koneksi.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private void migrateCriteriaCompositeKey() throws Exception {
        String indexSql = "select index_name,"
                + "group_concat(column_name order by seq_in_index separator ',') "
                + "from information_schema.statistics "
                + "where table_schema=database() "
                + "and table_name='bridging_kriteria_rujukan_satusehat' "
                + "and non_unique=0 group by index_name";
        String primaryColumns = "";
        java.util.ArrayList<String> obsoleteUniqueIndexes =
                new java.util.ArrayList<>();

        try (PreparedStatement statement = koneksi.prepareStatement(indexSql);
                ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                String indexName = safe(result.getString(1));
                String columns = safe(result.getString(2));
                if ("PRIMARY".equalsIgnoreCase(indexName)) {
                    primaryColumns = columns;
                } else if ("no_rujukan".equalsIgnoreCase(columns)) {
                    obsoleteUniqueIndexes.add(indexName);
                }
            }
        }

        for (String indexName : obsoleteUniqueIndexes) {
            String quotedName = indexName.replace("`", "``");
            executeStorageDdl("alter table "
                    + "`bridging_kriteria_rujukan_satusehat` drop index `"
                    + quotedName + "`");
        }

        if (!"no_rujukan,link_id".equalsIgnoreCase(primaryColumns)) {
            String alterSql = "alter table "
                    + "`bridging_kriteria_rujukan_satusehat` ";
            if (!primaryColumns.isEmpty()) {
                alterSql += "drop primary key, ";
            }
            alterSql += "add primary key (`no_rujukan`,`link_id`)";
            executeStorageDdl(alterSql);
        }
    }

    private boolean hasCompositeCriteriaKey() {
        String indexSql = "select "
                + "group_concat(column_name order by seq_in_index separator ',') "
                + "from information_schema.statistics "
                + "where table_schema=database() "
                + "and table_name='bridging_kriteria_rujukan_satusehat' "
                + "and index_name='PRIMARY' group by index_name";
        try (PreparedStatement statement = koneksi.prepareStatement(indexSql);
                ResultSet result = statement.executeQuery()) {
            if (result.next() && "no_rujukan,link_id".equalsIgnoreCase(
                    safe(result.getString(1)))) {
                return true;
            }
        } catch (Exception ex) {
            showModernToast(this,
                    "Tidak dapat memeriksa key tabel kriteria: "
                            + safe(ex.getMessage()),
                    ToastMessage.ERROR, 0);
            setStatus("Pemeriksaan key database gagal; API belum dipanggil.", true);
            return false;
        }

        showModernToast(this,
                "Key tabel kriteria belum berhasil diubah menjadi "
                        + "no_rujukan + link_id. Rujukan belum dikirim.",
                ToastMessage.ERROR, 0);
        setStatus("Migrasi key kriteria belum berhasil; API belum dipanggil.",
                true);
        return false;
    }

    private boolean saveToDb(SisruteService.InsertRujukanRequest req,
                          String noRujukan,
                          String noRujukanSatuSehat,
                          String serviceRequestId, boolean ubah) {
        boolean originalAutoCommit = true;
        java.sql.Savepoint savepoint = null;
        lastLocalSaveError = "";

        try {
            originalAutoCommit = koneksi.getAutoCommit();
            if (originalAutoCommit) {
                koneksi.setAutoCommit(false);
            } else {
                savepoint = koneksi.setSavepoint(
                        "save_rujukan_satusehat_form");
            }

            // Rujukan, snapshot, kriteria, dan faskes tujuan memakai transaksi yang sama.
            saveFormSnapshot(req, noRujukan, noRujukanSatuSehat,
                    serviceRequestId);
            upsertLegacyBpjsReferral(req, noRujukan);
            upsertLegacySatuSehatReferral(req, noRujukan,
                    noRujukanSatuSehat, serviceRequestId);
            replaceLegacyReferralCriteria(noRujukan);
            upsertMasterFaskesRujukan(req);
            if (ubah) {
                try (PreparedStatement edit = koneksi.prepareStatement(
                        "update rujuk set keterangan_diagnosa=?, keterangan=? where no_rujuk=?")) {
                    edit.setString(1, nmPenyakitRujuk);
                    edit.setString(2, req.catatan);
                    edit.setString(3, noRujukan);
                    edit.executeUpdate();
                }
            }

            if (originalAutoCommit) koneksi.commit();
            return true;
        } catch (Exception ex) {
            try {
                if (originalAutoCommit) {
                    koneksi.rollback();
                } else if (savepoint != null) {
                    koneksi.rollback(savepoint);
                }
            } catch (Exception rollbackException) {
                System.out.println("Rollback penyimpanan rujukan gagal: "
                        + rollbackException);
            }

            lastLocalSaveError = friendlyLocalDatabaseError(ex);
            System.out.println("Gagal simpan seluruh data rujukan: " + ex);
            return false;
        } finally {
            if (originalAutoCommit) {
                try {
                    koneksi.setAutoCommit(true);
                } catch (Exception ex) {
                    System.out.println("Gagal mengembalikan auto-commit: " + ex);
                }
            }
        }
    }

    private void upsertMasterFaskesRujukan(SisruteService.InsertRujukanRequest req)
            throws java.sql.SQLException {
        String kodeSatuSehat = safe(req.kdppkSatuSehatTujuanRujukan);
        String kodePpk = safe(req.ppkDirujuk);
        JsonNode detail = detailFaskesRujukan.get(kunciFaskes(kodeSatuSehat, kodePpk));
        if (kodeSatuSehat.isEmpty() || kodePpk.isEmpty() || detail == null) {
            throw new java.sql.SQLException("Detail faskes tujuan dari hasil pencarian BPJS belum tersedia.");
        }

        String sql = "insert into master_faskes_rujukan "
                + "(kode_faskes_satusehat,kd_ppk,nm_ppk,alamat_ppk,telp_ppk,kelas,nm_kc) "
                + "values (?,?,nullif(?,''),nullif(?,''),nullif(?,''),nullif(?,''),nullif(?,'')) "
                + "on duplicate key update kd_ppk=values(kd_ppk),"
                + "nm_ppk=coalesce(values(nm_ppk),nm_ppk),"
                + "alamat_ppk=coalesce(values(alamat_ppk),alamat_ppk),"
                + "telp_ppk=coalesce(values(telp_ppk),telp_ppk),"
                + "kelas=coalesce(values(kelas),kelas),nm_kc=coalesce(values(nm_kc),nm_kc)";
        try (PreparedStatement statement = koneksi.prepareStatement(sql)) {
            statement.setString(1, kodeSatuSehat);
            statement.setString(2, kodePpk);
            statement.setString(3, BPJSReferensiRujukanKompetensi.field(detail, "nmppk"));
            statement.setString(4, BPJSReferensiRujukanKompetensi.field(detail, "alamatPpk"));
            statement.setString(5, BPJSReferensiRujukanKompetensi.field(detail, "telpPpk"));
            statement.setString(6, BPJSReferensiRujukanKompetensi.field(detail, "kelas"));
            statement.setString(7, BPJSReferensiRujukanKompetensi.field(detail, "nmkc"));
            statement.executeUpdate();
        }
    }

    private void upsertLegacyBpjsReferral(
            SisruteService.InsertRujukanRequest req,
            String noRujukan) throws Exception {
        String sql = "insert into bridging_rujukan_bpjs "
                + "(no_sep,tglRujukan,tglRencanaKunjungan,ppkDirujuk,"
                + "nm_ppkDirujuk,jnsPelayanan,catatan,diagRujukan,"
                + "nama_diagRujukan,tipeRujukan,poliRujukan,"
                + "nama_poliRujukan,no_rujukan,`user`) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "on duplicate key update no_sep=values(no_sep),"
                + "tglRujukan=values(tglRujukan),"
                + "tglRencanaKunjungan=values(tglRencanaKunjungan),"
                + "ppkDirujuk=values(ppkDirujuk),"
                + "nm_ppkDirujuk=values(nm_ppkDirujuk),"
                + "jnsPelayanan=values(jnsPelayanan),"
                + "catatan=values(catatan),diagRujukan=values(diagRujukan),"
                + "nama_diagRujukan=values(nama_diagRujukan),"
                + "tipeRujukan=values(tipeRujukan),"
                + "poliRujukan=values(poliRujukan),"
                + "nama_poliRujukan=values(nama_poliRujukan),"
                + "`user`=values(`user`)";
        try (PreparedStatement statement = koneksi.prepareStatement(sql)) {
            int index = 1;
            statement.setString(index++, req.noSep);
            statement.setString(index++, req.tglRujukan);
            statement.setString(index++, req.tglRencanaKunjungan);
            statement.setString(index++, req.ppkDirujuk);
            statement.setString(index++, selectedNmppkTujuan);
            statement.setString(index++, req.jnsPelayanan);
            statement.setString(index++, req.catatan);
            statement.setString(index++, req.diagRujukan);
            statement.setString(index++, nmPenyakitRujuk);
            statement.setString(index++, selectedComboText(cbTipeRujukan));
            statement.setString(index++, req.poliRujukan);
            statement.setString(index++, tNmPoliRujuk.getText().trim());
            statement.setString(index++, noRujukan);
            statement.setString(index, user);
            statement.executeUpdate();
        }
    }

    private void upsertLegacySatuSehatReferral(
            SisruteService.InsertRujukanRequest req,
            String noRujukan, String noRujukanSatuSehat,
            String serviceRequestId) throws Exception {
        String sql = "insert into bridging_rujukan_satusehat "
                + "(no_rujukan,no_rujukan_satusehat,service_request_id,"
                + "kode_faskes_satusehat,id_pasien_satusehat,"
                + "kdppk_satusehat_tujuan,nama_faskes_tujuan,"
                + "kd_dokter_satusehat,encounter_reference,"
                + "patient_instruction,keterangan_rujukan,kode_propinsi,"
                + "nama_propinsi,kode_kabupaten,nama_kabupaten,"
                + "kode_poli_rujuk) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "on duplicate key update "
                + "no_rujukan_satusehat=values(no_rujukan_satusehat),"
                + "service_request_id=values(service_request_id),"
                + "kode_faskes_satusehat=values(kode_faskes_satusehat),"
                + "id_pasien_satusehat=values(id_pasien_satusehat),"
                + "kdppk_satusehat_tujuan=values(kdppk_satusehat_tujuan),"
                + "nama_faskes_tujuan=values(nama_faskes_tujuan),"
                + "kd_dokter_satusehat=values(kd_dokter_satusehat),"
                + "encounter_reference=values(encounter_reference),"
                + "patient_instruction=values(patient_instruction),"
                + "keterangan_rujukan=values(keterangan_rujukan),"
                + "kode_propinsi=values(kode_propinsi),"
                + "nama_propinsi=values(nama_propinsi),"
                + "kode_kabupaten=values(kode_kabupaten),"
                + "nama_kabupaten=values(nama_kabupaten),"
                + "kode_poli_rujuk=values(kode_poli_rujuk)";
        try (PreparedStatement statement = koneksi.prepareStatement(sql)) {
            int index = 1;
            statement.setString(index++, noRujukan);
            statement.setString(index++, noRujukanSatuSehat);
            statement.setString(index++, serviceRequestId);
            statement.setString(index++, req.kodeFaskesSatuSehat);
            statement.setString(index++, req.idPasienSatuSehat);
            statement.setString(index++, req.kdppkSatuSehatTujuanRujukan);
            statement.setString(index++, selectedNmppkTujuan);
            statement.setString(index++, req.kdDokterSatuSehat);
            statement.setString(index++, req.encounterReference);
            statement.setString(index++, req.patientInstruction);
            statement.setString(index++, req.keteranganRujukan);
            statement.setString(index++, req.kodePropinsi);
            statement.setString(index++, req.namaPropinsi);
            statement.setString(index++, req.kodeKabupaten);
            statement.setString(index++, req.namaKabupaten);
            statement.setString(index, kdPoliRujuk);
            statement.executeUpdate();
        }
    }

    private void replaceLegacyReferralCriteria(String noRujukan)
            throws Exception {
        java.util.LinkedHashMap<String, String[]> uniqueCriteria =
                new java.util.LinkedHashMap<>();
        for (int row = 0; row < modelKriteria.getRowCount(); row++) {
            String linkId = tableValue(modelKriteria, row, 0);
            String question = tableValue(modelKriteria, row, 1);
            String type = tableValue(modelKriteria, row, 2);
            String answer = tableValue(modelKriteria, row, 3);
            if (linkId.isEmpty()) {
                throw new java.sql.SQLException(
                        "Link ID kriteria pada baris " + (row + 1) + " kosong.");
            }

            String booleanValue = "";
            String textValue = "";
            if ("boolean".equalsIgnoreCase(type)) {
                String normalized = normalisasiBooleanKriteria(answer);
                booleanValue = "true".equalsIgnoreCase(normalized) ? "1" : "0";
            } else {
                textValue = answer;
            }
            uniqueCriteria.put(linkId, new String[]{
                question, type, booleanValue, textValue
            });
        }

        try (PreparedStatement delete = koneksi.prepareStatement(
                "delete from bridging_kriteria_rujukan_satusehat "
                        + "where no_rujukan=?")) {
            delete.setString(1, noRujukan);
            delete.executeUpdate();
        }

        String sql = "insert into bridging_kriteria_rujukan_satusehat "
                + "(no_rujukan,link_id,pertanyaan,tipe,"
                + "jawaban_boolean,jawaban_text) values (?,?,?,?,?,?)";
        try (PreparedStatement statement = koneksi.prepareStatement(sql)) {
            for (java.util.Map.Entry<String, String[]> entry
                    : uniqueCriteria.entrySet()) {
                String[] values = entry.getValue();
                statement.setString(1, noRujukan);
                statement.setString(2, entry.getKey());
                statement.setString(3, values[0]);
                statement.setString(4, values[1]);
                statement.setString(5, values[2]);
                statement.setString(6, values[3]);
                statement.addBatch();
            }
            int[] results = statement.executeBatch();
            for (int result : results) {
                if (result == java.sql.Statement.EXECUTE_FAILED) {
                    throw new java.sql.SQLException(
                            "Salah satu baris kriteria gagal disimpan.");
                }
            }
        }
    }

    private String friendlyLocalDatabaseError(Exception exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof java.sql.SQLException) {
                java.sql.SQLException sqlException =
                        (java.sql.SQLException) current;
                String message = safe(sqlException.getMessage());
                if (sqlException.getErrorCode() == 1062
                        || message.toLowerCase(java.util.Locale.ROOT)
                                .contains("duplicate")) {
                    return "Key data masih bertabrakan. Pastikan SQL migrasi key "
                            + "kriteria sudah dijalankan.";
                }
                if (!message.isEmpty()) {
                    return message.length() > 240
                            ? message.substring(0, 240) + "..." : message;
                }
            }
            current = current.getCause();
        }
        String message = safe(exception == null ? "" : exception.getMessage());
        return message.isEmpty() ? "Kesalahan database tidak diketahui." : message;
    }

    // =================================================================
    //  SNAPSHOT FORM RUJUKAN
    //  Satu row per no_rawat, berisi seluruh state yang perlu dipulihkan.
    // =================================================================
    private void saveFormSnapshot(SisruteService.InsertRujukanRequest req,
            String noRujukan, String noRujukanSatuSehat,
            String serviceRequestId) throws Exception {
        String sql = "INSERT INTO " + SNAPSHOT_TABLE + " ("
                + "no_rawat,no_sep,no_rujukan_bpjs,no_rujukan_satusehat,"
                + "service_request_id,no_rkm_medis,nama_pasien,"
                + "kode_faskes_satusehat,id_pasien_satusehat,"
                + "kdppk_satusehat_tujuan,kode_ppk_tujuan,nama_faskes_tujuan,"
                + "kd_dokter_rs,kd_dokter_satusehat,encounter_reference,"
                + "patient_instruction,keterangan_rujukan,`user`,form_json,"
                + "kriteria_json,faskes_json,response_api_json,created_at,updated_at"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE "
                + "no_sep=VALUES(no_sep),no_rujukan_bpjs=VALUES(no_rujukan_bpjs),"
                + "no_rujukan_satusehat=VALUES(no_rujukan_satusehat),"
                + "service_request_id=VALUES(service_request_id),"
                + "no_rkm_medis=VALUES(no_rkm_medis),nama_pasien=VALUES(nama_pasien),"
                + "kode_faskes_satusehat=VALUES(kode_faskes_satusehat),"
                + "id_pasien_satusehat=VALUES(id_pasien_satusehat),"
                + "kdppk_satusehat_tujuan=VALUES(kdppk_satusehat_tujuan),"
                + "kode_ppk_tujuan=VALUES(kode_ppk_tujuan),"
                + "nama_faskes_tujuan=VALUES(nama_faskes_tujuan),"
                + "kd_dokter_rs=VALUES(kd_dokter_rs),"
                + "kd_dokter_satusehat=VALUES(kd_dokter_satusehat),"
                + "encounter_reference=VALUES(encounter_reference),"
                + "patient_instruction=VALUES(patient_instruction),"
                + "keterangan_rujukan=VALUES(keterangan_rujukan),"
                + "`user`=VALUES(`user`),form_json=VALUES(form_json),"
                + "kriteria_json=VALUES(kriteria_json),"
                + "faskes_json=VALUES(faskes_json),"
                + "response_api_json=VALUES(response_api_json),"
                + "updated_at=VALUES(updated_at)";

        String formJson = buildFormSnapshotJson(
                req, noRujukan, noRujukanSatuSehat, serviceRequestId);
        String kriteriaJson = buildKriteriaSnapshotJson();
        String faskesJson = buildFaskesSnapshotJson();
        String responseJson = buildApiResponseHistoryJson();
        java.sql.Timestamp now = new java.sql.Timestamp(
                System.currentTimeMillis());

        try (PreparedStatement statement = koneksi.prepareStatement(sql)) {
            int index = 1;
            statement.setString(index++, noRawat);
            statement.setString(index++, req.noSep);
            statement.setString(index++, noRujukan);
            statement.setString(index++, noRujukanSatuSehat);
            statement.setString(index++, serviceRequestId);
            statement.setString(index++, noRm);
            statement.setString(index++, namaPasien);
            statement.setString(index++, req.kodeFaskesSatuSehat);
            statement.setString(index++, req.idPasienSatuSehat);
            statement.setString(index++, req.kdppkSatuSehatTujuanRujukan);
            statement.setString(index++, selectedKdppkTujuan);
            statement.setString(index++, selectedNmppkTujuan);
            statement.setString(index++, kdDokterRs);
            statement.setString(index++, req.kdDokterSatuSehat);
            statement.setString(index++, req.encounterReference);
            statement.setString(index++, req.patientInstruction);
            statement.setString(index++, req.keteranganRujukan);
            statement.setString(index++, req.user);
            statement.setString(index++, formJson);
            statement.setString(index++, kriteriaJson);
            statement.setString(index++, faskesJson);
            statement.setString(index++, responseJson);
            statement.setTimestamp(index++, now);
            statement.setTimestamp(index, now);
            statement.executeUpdate();
        }
    }

    private String buildFormSnapshotJson(
            SisruteService.InsertRujukanRequest req,
            String noRujukan, String noRujukanSatuSehat,
            String serviceRequestId) throws Exception {
        com.fasterxml.jackson.databind.node.ObjectNode root =
                mapper.createObjectNode();
        root.put("schemaVersion", 1);
        root.put("noSep", noSep);
        root.put("noRawat", noRawat);
        root.put("noRm", noRm);
        root.put("namaPasien", namaPasien);
        root.put("noRujukanBpjs", noRujukan);
        root.put("noRujukanSatuSehat", noRujukanSatuSehat);
        root.put("serviceRequestId", serviceRequestId);
        root.put("encounterReference", encounterRef);
        root.put("idPasienSatuSehat", idPasienSatuSehat);
        root.put("kdDokterRs", kdDokterRs);
        root.put("kdDokterSatuSehat", kdDokterSatuSehat);
        root.put("kodeFaskesSatuSehat", kodeFaskesSatuSehat);
        root.put("kodeSpesialis", kodeSpesialis);
        root.put("kdPenyakit", kdPenyakit);
        root.put("nmPenyakit", nmPenyakit);
        root.put("kdPoliBpjs", kdPoliBpjs);
        root.put("nmPoli", nmPoli);
        root.put("kdPenyakitRujuk", kdPenyakitRujuk);
        root.put("nmPenyakitRujuk", nmPenyakitRujuk);
        root.put("kdPoliRujuk", kdPoliRujuk);
        root.put("nmPoliRujuk", nmPoliRujuk);
        BPJSReferensiRujukanKompetensi.Referensi kelompok = pilihanKelompokLayanan();
        root.put("namaKelompokLayanan", kelompok == null ? "" : kelompok.nama);
        root.put("kelompokWorkbook", nomorKelompokLayanan());
        root.put("pendekatanRujukan", pendekatanTerpilih().name());
        root.put("kodeTindakanRujuk", kodeTindakanTerkonfirmasi);
        root.put("idKelompokLayanan", idKelompokLayanan);
        root.put("strataLayanan", strataLayanan.getText());
        BPJSReferensiRujukanKompetensi.Referensi spesialisPilihan =
                (BPJSReferensiRujukanKompetensi.Referensi) spesialisKompetensi.getSelectedItem();
        root.put("kodeSpesialisKompetensi", spesialisPilihan == null ? "" : spesialisPilihan.kode);
        root.put("namaSpesialisKompetensi", spesialisPilihan == null ? "" : spesialisPilihan.nama);
        root.put("idKriteriaRujukan", req.idKriteriaRujukan);
        root.put("idFaskesRujukan", req.idFaskesRujukan);
        root.put("jenisPelayanan", selectedComboText(cbJnsPelayanan));
        root.put("tipeRujukan", selectedComboText(cbTipeRujukan));
        root.put("tglRujukan", req.tglRujukan);
        root.put("tglRencana", req.tglRencanaKunjungan);
        root.put("kodeProvinsi", req.kodePropinsi);
        root.put("namaProvinsi", req.namaPropinsi);
        root.put("kodeKabupaten", req.kodeKabupaten);
        root.put("namaKabupaten", req.namaKabupaten);
        root.put("catatan", taCatatan.getText());
        root.put("keterangan", taKeterangan.getText());
        root.put("patientInstruction", req.patientInstruction);
        root.put("user", user);

        com.fasterxml.jackson.databind.node.ObjectNode faskes =
                root.putObject("faskesTerpilih");
        int selectedRow = getSelectedFaskesModelRow();
        faskes.put("kodeSatuSehat", selectedKdppkSatuSehatTujuan);
        faskes.put("kodePpk", selectedKdppkTujuan);
        faskes.put("namaRs", selectedNmppkTujuan);
        faskes.put("kelas", tableValue(modelFaskes, selectedRow, 4));
        faskes.put("strata", tableValue(modelFaskes, selectedRow, 5));
        faskes.put("kabKota", tableValue(modelFaskes, selectedRow, 6));
        faskes.put("jarak", tableValue(modelFaskes, selectedRow, 7));
        faskes.put("kapasitas", tableValue(modelFaskes, selectedRow, 8));
        faskes.put("persentaseBeban", tableValue(modelFaskes, selectedRow, 9));
        faskes.put("jadwal", tableValue(modelFaskes, selectedRow, 10));

        return mapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(root);
    }

    private String buildKriteriaSnapshotJson() throws Exception {
        com.fasterxml.jackson.databind.node.ArrayNode rows =
                mapper.createArrayNode();
        for (int row = 0; row < modelKriteria.getRowCount(); row++) {
            com.fasterxml.jackson.databind.node.ObjectNode item = rows.addObject();
            item.put("linkId", tableValue(modelKriteria, row, 0));
            item.put("pertanyaan", tableValue(modelKriteria, row, 1));
            item.put("tipe", tableValue(modelKriteria, row, 2));
            item.put("jawaban", tableValue(modelKriteria, row, 3));
        }
        return mapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(rows);
    }

    private static String tampilkanJadwalFaskes(JsonNode jadwal) {
        String nilai = jadwal.isTextual() ? jadwal.asText().trim() : "";
        return nilai.isEmpty() ? "—" : nilai;
    }

    private String buildFaskesSnapshotJson() throws Exception {
        com.fasterxml.jackson.databind.node.ArrayNode rows =
                mapper.createArrayNode();
        for (int row = 0; row < modelFaskes.getRowCount(); row++) {
            com.fasterxml.jackson.databind.node.ObjectNode item = rows.addObject();
            item.put("dipilih", Boolean.TRUE.equals(
                    modelFaskes.getValueAt(row, 0)));
            item.put("kodeSatuSehat", tableValue(modelFaskes, row, 1));
            item.put("kodePpk", tableValue(modelFaskes, row, 2));
            item.put("namaRs", tableValue(modelFaskes, row, 3));
            item.put("kelas", tableValue(modelFaskes, row, 4));
            item.put("strata", tableValue(modelFaskes, row, 5));
            item.put("kabKota", tableValue(modelFaskes, row, 6));
            item.put("jarak", tableValue(modelFaskes, row, 7));
            item.put("kapasitas", tableValue(modelFaskes, row, 8));
            item.put("persentaseBeban", tableValue(modelFaskes, row, 9));
            item.put("jadwal", tableValue(modelFaskes, row, 10));
        }
        return mapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(rows);
    }

    private int getSelectedFaskesModelRow() {
        for (int row = 0; row < modelFaskes.getRowCount(); row++) {
            if (Boolean.TRUE.equals(modelFaskes.getValueAt(row, 0))) {
                return row;
            }
        }
        return -1;
    }

    private String tableValue(DefaultTableModel model, int row, int column) {
        if (model == null || row < 0 || row >= model.getRowCount()
                || column < 0 || column >= model.getColumnCount()) {
            return "";
        }
        Object value = model.getValueAt(row, column);
        return value == null ? "" : value.toString().trim();
    }

    private String selectedComboText(javax.swing.JComboBox combo) {
        Object value = combo == null ? null : combo.getSelectedItem();
        return value == null ? "" : value.toString().trim();
    }

    boolean bukaSnapshotRujukan(String rawat, String nomorRujukan) {
        noRawat = safe(rawat);
        return !safe(nomorRujukan).isEmpty() && loadSavedReferralSnapshot(safe(nomorRujukan));
    }

    boolean bukaUbahRujukan(String rawat, String nomor) {
        if (!bukaSnapshotRujukan(rawat, nomor)) return false;
        nomorRujukanDiubah = nomor.trim();
        kosongkanKriteriaRujukan();
        isiKelompokLayanan(nomorKelompokLayanan());
        tahapRalan.tampil(BPJSRujukanTahapRalan.KLINIS, true);
        setTitle("Ubah Rujukan " + nomorRujukanDiubah);
        setStatus("Perbarui data, tunggu kriteria otomatis, lalu jalankan Cari Faskes sebelum menyimpan.", false);
        updateReferralActionState();
        return true;
    }

    private boolean loadSavedReferralSnapshot() {
        return loadSavedReferralSnapshot("");
    }

    private boolean loadSavedReferralSnapshot(String nomorRujukan) {
        referralPersisted = false;
        if (safe(noRawat).isEmpty()) {
            updateReferralActionState();
            return false;
        }

        String sql = "SELECT no_sep,no_rujukan_bpjs,no_rujukan_satusehat,"
                + "service_request_id,no_rkm_medis,nama_pasien,"
                + "kode_faskes_satusehat,id_pasien_satusehat,"
                + "kdppk_satusehat_tujuan,kode_ppk_tujuan,nama_faskes_tujuan,"
                + "kd_dokter_rs,kd_dokter_satusehat,encounter_reference,"
                + "patient_instruction,keterangan_rujukan,form_json,"
                + "kriteria_json,faskes_json,response_api_json "
                + "FROM " + SNAPSHOT_TABLE + " WHERE no_rawat=?"
                + (nomorRujukan.isEmpty() ? "" : " AND no_rujukan_bpjs=?") + " LIMIT 1";

        try (PreparedStatement statement = koneksi.prepareStatement(sql)) {
            statement.setString(1, noRawat);
            if (!nomorRujukan.isEmpty()) statement.setString(2, nomorRujukan);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    tNoRujukanBpjs.setText("");
                    tNoRujukanSatuSehat.setText("");
                    noRujukanBPJS = "";
                    noRujukanSatusehat = "";
                    activeServiceRequestId = "";
                    updateReferralActionState();
                    return false;
                }

                restoringReferralSnapshot = true;
                noSep = safe(result.getString("no_sep"));
                noRm = safe(result.getString("no_rkm_medis"));
                namaPasien = safe(result.getString("nama_pasien"));
                noRujukanBPJS = safe(result.getString("no_rujukan_bpjs"));
                noRujukanSatusehat = safe(
                        result.getString("no_rujukan_satusehat"));
                activeServiceRequestId = safe(
                        result.getString("service_request_id"));
                kodeFaskesSatuSehat = safe(
                        result.getString("kode_faskes_satusehat"));
                idPasienSatuSehat = safe(
                        result.getString("id_pasien_satusehat"));
                selectedKdppkSatuSehatTujuan = safe(
                        result.getString("kdppk_satusehat_tujuan"));
                selectedKdppkTujuan = safe(
                        result.getString("kode_ppk_tujuan"));
                selectedNmppkTujuan = safe(
                        result.getString("nama_faskes_tujuan"));
                kdDokterRs = safe(result.getString("kd_dokter_rs"));
                kdDokterSatuSehat = safe(
                        result.getString("kd_dokter_satusehat"));
                encounterRef = safe(result.getString("encounter_reference"));

                String formJson = result.getString("form_json");
                String criteriaJson = result.getString("kriteria_json");
                String facilitiesJson = result.getString("faskes_json");
                String responsesJson = result.getString("response_api_json");
                try {
                    restoreFormSnapshotJson(formJson);
                } catch (Exception ex) {
                    System.out.println("Gagal pulihkan detail form snapshot: " + ex);
                }
                try {
                    restoreKriteriaSnapshotJson(criteriaJson);
                    pulihkanPendekatanLama();
                } catch (Exception ex) {
                    System.out.println("Gagal pulihkan kriteria snapshot: " + ex);
                }
                try {
                    restoreFaskesSnapshotJson(facilitiesJson);
                } catch (Exception ex) {
                    System.out.println("Gagal pulihkan faskes snapshot: " + ex);
                }
                try {
                    restoreApiResponseHistoryJson(responsesJson);
                } catch (Exception ex) {
                    System.out.println("Gagal pulihkan riwayat API snapshot: " + ex);
                }

                tNoSep.setText(noSep);
                tNoRawat.setText(noRawat);
                tPasien.setText(noRm + " - " + namaPasien);
                tNoRujukanBpjs.setText(noRujukanBPJS);
                tNoRujukanSatuSehat.setText(noRujukanSatusehat);
                tEncounter.setText(encounterRef);
                tIdPasienIhs.setText(idPasienSatuSehat);
                tIdDokterIhs.setText(kdDokterSatuSehat);
                referralPersisted = !noRujukanBPJS.isEmpty();
            }

            bukaKartuHasilTersimpan();
            setStatus("Rujukan aktif dimuat. No Rujukan: "
                    + noRujukanBPJS, false);
            showModernToast(this,
                    "Data rujukan tersimpan berhasil dipulihkan untuk No. Rawat "
                            + noRawat + ".",
                    TOAST_INFO, 0);
            return true;
        } catch (Exception ex) {
            System.out.println("Gagal memuat snapshot rujukan: " + ex);
            if (!snapshotTableWarningShown) {
                snapshotTableWarningShown = true;
                String message = isMissingSnapshotTable(ex)
                        ? "Tabel penyimpanan rujukan belum tersedia. Jalankan file "
                                + "SQL migrasi bridging_rujukan_satusehat_form."
                        : "Gagal memuat data rujukan tersimpan: "
                                + safe(ex.getMessage());
                showModernToast(this, message, ToastMessage.WARNING, 0);
            }
            return false;
        } finally {
            restoringReferralSnapshot = false;
            updateReferralActionState();
            javax.swing.SwingUtilities.invokeLater(() -> {
                adjustKriteriaQuestionColumnWidth();
                adjustKriteriaAnswerColumnWidth();
                adjustFaskesColumnWidths();
                updateDynamicTableHeights();
            });
        }
    }

    private void restoreFormSnapshotJson(String json) throws Exception {
        if (safe(json).isEmpty()) return;
        JsonNode root = mapper.readTree(json);

        noSep = snapshotText(root, "noSep", noSep);
        noRawat = snapshotText(root, "noRawat", noRawat);
        noRm = snapshotText(root, "noRm", noRm);
        namaPasien = snapshotText(root, "namaPasien", namaPasien);
        encounterRef = snapshotText(
                root, "encounterReference", encounterRef);
        idPasienSatuSehat = snapshotText(
                root, "idPasienSatuSehat", idPasienSatuSehat);
        kdDokterRs = snapshotText(root, "kdDokterRs", kdDokterRs);
        kdDokterSatuSehat = snapshotText(
                root, "kdDokterSatuSehat", kdDokterSatuSehat);
        kodeFaskesSatuSehat = snapshotText(
                root, "kodeFaskesSatuSehat", kodeFaskesSatuSehat);
        kodeSpesialis = snapshotText(root, "kodeSpesialis", kodeSpesialis);
        kdPenyakit = snapshotText(root, "kdPenyakit", kdPenyakit);
        nmPenyakit = snapshotText(root, "nmPenyakit", nmPenyakit);
        kdPoliBpjs = snapshotText(root, "kdPoliBpjs", kdPoliBpjs);
        nmPoli = snapshotText(root, "nmPoli", nmPoli);
        kdPenyakitRujuk = snapshotText(
                root, "kdPenyakitRujuk", kdPenyakitRujuk);
        nmPenyakitRujuk = snapshotText(
                root, "nmPenyakitRujuk", nmPenyakitRujuk);
        kdPoliRujuk = snapshotText(root, "kdPoliRujuk", kdPoliRujuk);
        nmPoliRujuk = snapshotText(root, "nmPoliRujuk", nmPoliRujuk);

        tampilkanDiagnosaRujuk();
        tampilkanPoliRujuk();
        ++versiKelompok;
        ++versiProsedur;
        memuatProsedur = false;
        prosedurKompetensi = Collections.emptyMap();
        prosedurDariBpjs = false;
        kodeStrataKompetensi = "";
        kosongkanSubspesialis();
        int kelompokTersimpan = root.path("idKelompokLayanan").asInt(0);
        if (kelompokTersimpan <= 0) kelompokTersimpan = root.path("kelompokWorkbook").asInt(0);
        String labelTersimpan = snapshotText(root, "namaKelompokLayanan", "Kelompok #" + kelompokTersimpan);
        pasangKelompokLayanan(kelompokTersimpan <= 0 ? Collections.emptyList() : Collections.singletonList(
                new BPJSReferensiRujukanKompetensi.Referensi(Integer.toString(kelompokTersimpan), labelTersimpan)),
                kelompokTersimpan);
        kosongkanPendekatanRujukan();
        String namaPendekatan = snapshotText(root, "pendekatanRujukan", "");
        for (PendekatanRujukan pendekatan : PendekatanRujukan.values()) {
            if (pendekatan.name().equals(namaPendekatan)) pendekatanRujukan.setSelectedItem(pendekatan);
        }
        tampilkanKodeTindakanRujuk(snapshotText(root, "kodeTindakanRujuk", ""));
        idKelompokLayanan = root.path("idKelompokLayanan").asInt(0);
        strataLayanan.setText(snapshotText(root, "strataLayanan", ""));
        spesialisKompetensi.removeAllItems();
        String kodeSpesialisTersimpan = snapshotText(root, "kodeSpesialisKompetensi", "");
        if (!kodeSpesialisTersimpan.isEmpty()) {
            spesialisKompetensi.addItem(new BPJSReferensiRujukanKompetensi.Referensi(
                    kodeSpesialisTersimpan, snapshotText(root, "namaSpesialisKompetensi", kodeSpesialisTersimpan)));
        }
        idKriteriaRujukan = snapshotText(root, "idKriteriaRujukan", "");
        taCatatan.setText(snapshotText(root, "catatan", ""));
        taKeterangan.setText(snapshotText(root, "keterangan", ""));

        selectComboValue(cbJnsPelayanan,
                snapshotText(root, "jenisPelayanan", ""));
        selectComboValue(cbTipeRujukan,
                snapshotText(root, "tipeRujukan", ""));
        pulihkanWilayahSnapshot(root);
        restoreSnapshotDate(dtTglRujukan,
                snapshotText(root, "tglRujukan", ""));
        restoreSnapshotDate(dtTglRencana,
                snapshotText(root, "tglRencana", ""));

        JsonNode selected = root.path("faskesTerpilih");
        if (selected.isObject()) {
            selectedKdppkSatuSehatTujuan = snapshotText(
                    selected, "kodeSatuSehat", selectedKdppkSatuSehatTujuan);
            selectedKdppkTujuan = snapshotText(
                    selected, "kodePpk", selectedKdppkTujuan);
            selectedNmppkTujuan = snapshotText(
                    selected, "namaRs", selectedNmppkTujuan);
        }
    }

    private void restoreKriteriaSnapshotJson(String json) throws Exception {
        modelKriteria.setRowCount(0);
        if (safe(json).isEmpty()) return;
        JsonNode rows = mapper.readTree(json);
        if (!rows.isArray()) return;
        for (JsonNode item : rows) {
            modelKriteria.addRow(new Object[]{
                snapshotText(item, "linkId", ""),
                snapshotText(item, "pertanyaan", ""),
                snapshotText(item, "tipe", ""),
                snapshotText(item, "jawaban", "")
            });
        }
    }

    private void pulihkanPendekatanLama() {
        if (pendekatanTerpilih() != PendekatanRujukan.PILIH) return;
        PendekatanRujukan pilihan = PendekatanRujukan.PILIH;
        String tindakan = "";
        for (int row = 0; row < modelKriteria.getRowCount(); row++) {
            PendekatanRujukan jenis = pendekatanKriteria(tableValue(modelKriteria, row, 1),
                    tableValue(modelKriteria, row, 2));
            String jawaban = tableValue(modelKriteria, row, 3);
            if (jenis == PendekatanRujukan.PILIH || (jenis == PendekatanRujukan.TINDAKAN
                    ? jawaban.isEmpty() : !"true".equals(normalisasiBooleanKriteria(jawaban)))) continue;
            if (pilihan != PendekatanRujukan.PILIH) return;
            pilihan = jenis;
            if (jenis == PendekatanRujukan.TINDAKAN) tindakan = jawaban;
        }
        pendekatanRujukan.setSelectedItem(pilihan);
        tampilkanKodeTindakanRujuk(tindakan);
    }

    private void restoreFaskesSnapshotJson(String json) throws Exception {
        if (txtCariFaskesUi != null) txtCariFaskesUi.setText("");
        modelFaskes.setRowCount(0);
        if (safe(json).isEmpty()) return;
        JsonNode rows = mapper.readTree(json);
        if (!rows.isArray()) return;

        int selectedRow = -1;
        int rowIndex = 0;
        for (JsonNode item : rows) {
            boolean selected = item.path("dipilih").asBoolean(false);
            modelFaskes.addRow(new Object[]{
                selected,
                snapshotText(item, "kodeSatuSehat", ""),
                snapshotText(item, "kodePpk", ""),
                snapshotText(item, "namaRs", ""),
                snapshotText(item, "kelas", ""),
                snapshotText(item, "strata", ""),
                snapshotText(item, "kabKota", ""),
                snapshotText(item, "jarak", ""),
                snapshotText(item, "kapasitas", ""),
                snapshotText(item, "persentaseBeban", ""),
                tampilkanJadwalFaskes(item.path("jadwal"))
            });
            if (selected) selectedRow = rowIndex;
            rowIndex++;
        }

        if (selectedRow >= 0) {
            final int modelRow = selectedRow;
            javax.swing.SwingUtilities.invokeLater(() -> {
                int viewRow = tblFaskes.convertRowIndexToView(modelRow);
                if (viewRow >= 0) {
                    tblFaskes.setRowSelectionInterval(viewRow, viewRow);
                    tblFaskes.scrollRectToVisible(
                            tblFaskes.getCellRect(viewRow, 0, true));
                }
            });
        }
    }

    private void restoreApiResponseHistoryJson(String json) throws Exception {
        apiResponseHistory.clear();
        lastApiResponseJson = "";
        lastApiResponseSource = "Belum ada respon API";
        lastApiResponseTime = "";
        lastApiResponseError = false;
        if (safe(json).isEmpty()) return;

        JsonNode root = mapper.readTree(json);
        JsonNode history = root.path("riwayat");
        if (!history.isArray()) return;
        for (JsonNode item : history) {
            JsonNode response = item.path("response");
            String responseJson = response.isTextual()
                    ? response.asText()
                    : mapper.writerWithDefaultPrettyPrinter()
                            .writeValueAsString(response);
            ApiResponseEntry entry = new ApiResponseEntry(
                    snapshotText(item, "sumber", "API BPJS/SATUSEHAT"),
                    snapshotText(item, "waktu", ""),
                    responseJson,
                    "GAGAL".equalsIgnoreCase(
                            snapshotText(item, "status", "")));
            apiResponseHistory.add(entry);
            lastApiResponseSource = entry.source;
            lastApiResponseTime = entry.time;
            lastApiResponseJson = entry.json;
            lastApiResponseError = entry.error;
        }
    }

    private String snapshotText(JsonNode node, String field, String fallback) {
        if (node == null) return safe(fallback);
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) return safe(fallback);
        return safe(value.asText());
    }

    private void selectComboValue(javax.swing.JComboBox combo, String value) {
        if (combo == null || safe(value).isEmpty()) return;
        for (int index = 0; index < combo.getItemCount(); index++) {
            Object item = combo.getItemAt(index);
            if (item != null && value.equalsIgnoreCase(item.toString().trim())) {
                combo.setSelectedIndex(index);
                return;
            }
        }
    }

    private void pulihkanWilayahSnapshot(JsonNode snapshot) {
        kodeProvinsiPilihan = snapshotText(snapshot, "kodeProvinsi", "");
        String namaProvinsi = snapshotText(snapshot, "namaProvinsi", "");
        String kodeKabupaten = snapshotText(snapshot, "kodeKabupaten", "");
        String namaKabupaten = snapshotText(snapshot, "namaKabupaten", "");
        BPJSRujukanJejaringRalan.Wilayah provinsi = new BPJSRujukanJejaringRalan.Wilayah(kodeProvinsiPilihan, namaProvinsi);
        provinsiJejaring = kodeProvinsiPilihan.isEmpty() ? Collections.emptyMap()
                : Collections.singletonMap(kodeProvinsiPilihan, provinsi);
        kabupatenJejaring = kodeKabupaten.isEmpty() ? Collections.emptyMap()
                : Collections.singletonMap(kodeKabupaten, new BPJSRujukanJejaringRalan.Wilayah(kodeKabupaten, namaKabupaten));
        cbProvinsi.removeAllItems();
        if (!kodeProvinsiPilihan.isEmpty()) cbProvinsi.addItem(provinsi.toString());
        pasangKabupaten(kodeKabupaten);
    }

    private void restoreSnapshotDate(widget.Tanggal component, String isoDate) {
        if (component == null || safe(isoDate).isEmpty()) return;
        try {
            terapkanTanggal(component, java.time.LocalDate.parse(isoDate));
        } catch (Exception ex) {
            System.out.println("Tanggal snapshot tidak valid (" + isoDate + "): " + ex);
        }
    }

    private boolean isMissingSnapshotTable(Exception exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof java.sql.SQLException) {
                java.sql.SQLException sqlException =
                        (java.sql.SQLException) current;
                if (sqlException.getErrorCode() == 1146
                        || "42S02".equals(sqlException.getSQLState())) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private void bukaSuratDanResumeRujukan() {
        String nomor = safe(tNoRujukanBpjs.getText());
        if (nomor.isEmpty() || !referralPersisted || !nomorRujukanDiubah.isEmpty()) return;
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                CetakSuratRujukanRawatJalan.bukaBpjs(nomor);
                return null;
            }
            @Override protected void done() {
                try { get(); }
                catch (Exception ex) {
                    Throwable sebab = ex.getCause() == null ? ex : ex.getCause();
                    showModernToast(BPJSRujukanSatuSehat.this, "Surat rujukan: " + safe(sebab.getMessage()),
                            ToastMessage.ERROR, 0);
                }
            }
        }.execute();
    }

    private void showSepReferralReportPreview() {
        final String referralNumber = safe(tNoRujukanBpjs.getText());
        if (!referralPersisted || referralNumber.isEmpty()) {
            showModernToast(this,
                    "Cetakan belum tersedia. Pastikan rujukan sudah berhasil "
                            + "dikirim dan tersimpan ke database.",
                    ToastMessage.WARNING, 0);
            return;
        }

        setCursor(java.awt.Cursor.getPredefinedCursor(
                java.awt.Cursor.WAIT_CURSOR));
        final net.sf.jasperreports.engine.JasperPrint jasperPrint;
        try {
            jasperPrint = siapkanCetakanRujukan(koneksi, Sequel, referralNumber);
        } catch (Exception ex) {
            System.out.println("Gagal menyiapkan cetakan SEP rujukan: " + ex);
            showModernToast(this,
                    "Gagal menampilkan cetakan SEP rujukan: "
                            + safe(ex.getMessage()),
                    ToastMessage.ERROR, 0);
            setStatus("Cetakan SEP rujukan gagal ditampilkan.", true);
            return;
        } finally {
            setCursor(java.awt.Cursor.getDefaultCursor());
        }

        showModernSepReferralViewer(jasperPrint, referralNumber);
    }

    static net.sf.jasperreports.engine.JasperPrint siapkanCetakanRujukan(
            Connection koneksi, sekuel sequel, String nomorRujukan) throws Exception {
        java.util.Map<String, Object> parameter = new java.util.HashMap<>();
        parameter.put("namars", akses.getnamars());
        parameter.put("alamatrs", akses.getalamatrs());
        parameter.put("kotars", akses.getkabupatenrs());
        parameter.put("propinsirs", akses.getpropinsirs());
        parameter.put("kontakrs", akses.getkontakrs());
        parameter.put("emailrs", akses.getemailrs());
        parameter.put("norujuk", nomorRujukan);
        parameter.put("logo", sequel.cariGambar("select gambar.bpjs from gambar"));
        net.sf.jasperreports.engine.JasperPrint hasil = fillSepReferralReport(parameter, koneksi);
        if (hasil.getPages() == null || hasil.getPages().isEmpty()) {
            throw new net.sf.jasperreports.engine.JRException(
                    "Data cetakan untuk No. Rujukan " + nomorRujukan + " tidak ditemukan.");
        }
        return hasil;
    }

    static net.sf.jasperreports.engine.JasperPrint fillSepReferralReport(
            java.util.Map<String, Object> parameters, Connection koneksi) throws Exception {
        final String exactReportName =
                "rptBridgingRujukanBPJSSatuSehat.jasper";
        java.io.InputStream bundled = BPJSRujukanSatuSehat.class.getResourceAsStream(
                "/report/" + exactReportName);
        if (bundled != null) {
            try (java.io.InputStream input = bundled) {
                return net.sf.jasperreports.engine.JasperFillManager.fillReport(
                        input, parameters, koneksi);
            }
        }

        java.io.File exactFile = new java.io.File(
                System.getProperty("user.dir"), "report"
                        + java.io.File.separator + exactReportName);
        if (!exactFile.isFile()) {
            // Kompatibilitas nama lama yang berbeda kapitalisasi. Nama exact
            // tetap menjadi prioritas agar aman juga pada Linux.
            java.io.File legacyFile = new java.io.File(
                    System.getProperty("user.dir"), "report"
                            + java.io.File.separator
                            + "rptBridgingRujukanBPJSsatuSehat.jasper");
            if (legacyFile.isFile()) exactFile = legacyFile;
        }
        if (!exactFile.isFile()) {
            throw new java.io.FileNotFoundException(
                    "Report " + exactReportName + " tidak ditemukan di folder report.");
        }
        return net.sf.jasperreports.engine.JasperFillManager.fillReport(
                exactFile.getAbsolutePath(), parameters, koneksi);
    }

    private void showModernSepReferralViewer(
            final net.sf.jasperreports.engine.JasperPrint jasperPrint,
            final String referralNumber) {
        final javax.swing.JDialog dialog = new javax.swing.JDialog(this, true);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        configureRoundedPopupWindow(dialog, true);

        javax.swing.JPanel root = new javax.swing.JPanel(
                new java.awt.BorderLayout(0, 0));
        root.setBackground(java.awt.Color.WHITE);
        root.setBorder(new RoundedPopupBorder(
                new java.awt.Color(203, 213, 225)));
        dialog.setContentPane(root);

        javax.swing.JPanel header = new javax.swing.JPanel(
                new java.awt.BorderLayout(12, 0));
        header.setBackground(new java.awt.Color(248, 250, 252));
        header.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(
                        0, 0, 1, 0, new java.awt.Color(226, 232, 240)),
                javax.swing.BorderFactory.createEmptyBorder(12, 18, 12, 12)));

        javax.swing.JLabel title = new javax.swing.JLabel(
                "<html><b>Preview SEP Rujukan</b><br>"
                        + "<span style='font-size:9px;color:#64748B'>"
                        + "No. RJK BPJS: " + escapeHtml(referralNumber)
                        + " &nbsp;&nbsp; No. RJK SatuSehat: "
                        + escapeHtml(safe(tNoRujukanSatuSehat.getText()))
                        + "</span></html>");
        title.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 14));
        title.setForeground(new java.awt.Color(15, 23, 42));
        header.add(title, java.awt.BorderLayout.CENTER);

        javax.swing.JButton closeHeader = createFlatCloseButton();
        closeHeader.setToolTipText("Tutup preview");
        closeHeader.addActionListener(e -> dialog.dispose());
        header.add(closeHeader, java.awt.BorderLayout.EAST);
        installDialogDragSupport(header, dialog);
        root.add(header, java.awt.BorderLayout.NORTH);

        net.sf.jasperreports.swing.JRViewer viewer =
                new net.sf.jasperreports.swing.JRViewer(jasperPrint);
        viewer.setBorder(javax.swing.BorderFactory.createEmptyBorder(
                8, 8, 2, 8));
        viewer.setBackground(new java.awt.Color(241, 245, 249));
        root.add(viewer, java.awt.BorderLayout.CENTER);

        javax.swing.JPanel footer = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 10, 10));
        footer.setBackground(java.awt.Color.WHITE);
        footer.setBorder(javax.swing.BorderFactory.createMatteBorder(
                1, 0, 0, 0, new java.awt.Color(226, 232, 240)));

        javax.swing.JButton print = new EncounterActionButton("Cetak", true);
        try {
            print.setIcon(new javax.swing.ImageIcon(
                    getClass().getResource("/picture/b_print.png")));
        } catch (Exception ignore) {
        }
        styleEncounterDialogButton(print, true);
        print.setPreferredSize(new java.awt.Dimension(112, 34));
        print.addActionListener(e -> {
            try {
                boolean printed = net.sf.jasperreports.engine.JasperPrintManager
                        .printReport(jasperPrint, true);
                if (printed) {
                    showModernToast(dialog,
                            "Dokumen SEP rujukan telah dikirim ke printer.",
                            ToastMessage.SUCCESS, 0);
                }
            } catch (Exception ex) {
                System.out.println("Gagal mencetak SEP rujukan: " + ex);
                showModernToast(dialog,
                        "Gagal mencetak SEP rujukan: "
                                + safe(ex.getMessage()),
                        ToastMessage.ERROR, 0);
            }
        });

        javax.swing.JButton close = new EncounterActionButton("Tutup", false);
        styleEncounterDialogButton(close, false);
        close.setPreferredSize(new java.awt.Dimension(100, 34));
        close.addActionListener(e -> dialog.dispose());
        footer.add(print);
        footer.add(close);
        root.add(footer, java.awt.BorderLayout.SOUTH);

        java.awt.Rectangle bounds = java.awt.GraphicsEnvironment
                .getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int width = Math.min(1120, Math.max(760, bounds.width - 100));
        int height = Math.min(780, Math.max(560, bounds.height - 90));
        dialog.setSize(width, height);
        dialog.setMinimumSize(new java.awt.Dimension(760, 560));
        dialog.setLocationRelativeTo(this);
        showModalDialogWithBlur(dialog);
    }

    private void updateReferralActionState() {
        boolean active = tNoRujukanBpjs != null
                && !safe(tNoRujukanBpjs.getText()).isEmpty();
        boolean criteriaAvailable = modelKriteria != null
                && modelKriteria.getRowCount() > 0;
        boolean criteriaReady = criteriaAvailable
                && isCriteriaReadyForFaskes();
        boolean facilitySelected = !safe(selectedKdppkTujuan).isEmpty()
                && !safe(selectedKdppkSatuSehatTujuan).isEmpty();
        boolean ubah = !nomorRujukanDiubah.isEmpty();
        boolean printable = active && !ubah && referralPersisted;

        boolean bisaEdit = !active || ubah;
        boolean bisaProses = bisaEdit && diagnosaRujukDipilih();
        boolean siapPoli = poliRujukDipilih();
        boolean adaKelompok = pilihanKelompokLayanan() != null;
        boolean tindakan = pendekatanTerpilih() == PendekatanRujukan.TINDAKAN;
        pendekatanRujukan.setEnabled(bisaEdit);
        if (barisTindakanRujuk != null) barisTindakanRujuk.setVisible(tindakan);
        boolean tindakanBisaDiisi = bisaProses && adaKelompok && tindakan && prosedurDariBpjs
                && !prosedurKompetensi.isEmpty();
        kodeTindakanRujuk.setEditable(tindakanBisaDiisi);
        kosongkanTindakanRujuk.setEnabled(tindakanBisaDiisi && !kodeTindakanRujuk.getText().isEmpty());
        if (tNmDiagnosaRujuk != null) tNmDiagnosaRujuk.setEditable(bisaEdit);
        if (tNmPoliRujuk != null) tNmPoliRujuk.setEditable(bisaEdit);
        if (btnPilihPoli != null) btnPilihPoli.setEnabled(bisaEdit);
        boolean siapIdentitas = identitasRujukanLengkap();
        if (btnBuatEncounter != null) {
            btnBuatEncounter.setEnabled(!active && !menyiapkanIdentitas && !siapIdentitas);
            btnBuatEncounter.setText(menyiapkanIdentitas ? "Menyiapkan..." : siapIdentitas ? "Sudah Siap" : "Coba Lagi");
            btnBuatEncounter.setToolTipText(lastProcessStatusError
                    ? lastProcessStatusMessage : "Siapkan Encounter dan IHS SATUSEHAT.");
        }
        boolean siapKompetensi = idKelompokLayanan > 0 && !memuatStrata;
        boolean bisaCariFaskes = bisaProses && siapPoli && siapIdentitas && !memuatKriteria
                && (criteriaReady || (!criteriaAvailable && pendekatanSiap())) && siapKompetensi;
        kelompokLayanan.setEnabled(bisaProses && kelompokLayanan.getItemCount() > 0);
        spesialisKompetensi.setEnabled(bisaProses && spesialisKompetensi.getItemCount() > 0);
        subspesialisKompetensi.setEnabled(bisaProses && subspesialisKompetensi.getItemCount() > 0);
        boolean bisaMuatReferensi = bisaProses && !memuatKelompok
                && (kelompokLayanan.getItemCount() == 0 || (adaKelompok && prosedurKompetensi.isEmpty() && !memuatProsedur));
        cekStrataLayanan.setEnabled(bisaMuatReferensi || (!memuatStrata && bisaCekStrata()));
        cbProvinsi.setEnabled(bisaEdit && !provinsiJejaring.isEmpty());
        cbKabupatenUi.setEnabled(bisaEdit && cbKabupatenUi.getItemCount() > 1);
        if (tahapRalan != null && tahapRalan.aktif() >= BPJSRujukanTahapRalan.RUJUKAN) {
            isiRingkasanRalan();
            if (tahapRalan.aktif() == BPJSRujukanTahapRalan.REVIEW && !restoringReferralSnapshot) {
                periksaStatusResume(false);
            }
        }
        if (tblKriteria != null) tblKriteria.setEnabled(bisaEdit);
        if (tblFaskes != null) tblFaskes.setEnabled(bisaEdit);
        if (btnPilihDiagnosa != null) btnPilihDiagnosa.setEnabled(bisaEdit);
        jadwalkanKriteria();
        if (btnCariFaskes != null) {
            btnCariFaskes.setEnabled(bisaCariFaskes);
            btnCariFaskes.setToolTipText(alasanCariFaskes(active && !ubah, bisaProses && siapPoli, siapIdentitas,
                    criteriaAvailable, criteriaReady, siapKompetensi));
        }
        if (btnHapus != null) {
            btnHapus.setEnabled(active && !ubah);
            btnHapus.setVisible(active && !ubah);
            btnHapus.setToolTipText(active
                    ? "Hapus rujukan aktif agar dapat memilih faskes lain"
                    : "Belum ada rujukan aktif yang dapat dihapus");
        }
        if (btnKirim != null) {
            btnKirim.setEnabled(bisaCariFaskes && criteriaReady && facilitySelected
                    && !idKriteriaRujukan.isEmpty() && !idFaskesTerpilih().isEmpty());
            btnKirim.setText(ubah ? "Simpan Perubahan" : "Kirim Rujukan");
            btnKirim.setToolTipText(alasanKirimRujukan(active && !ubah, criteriaReady, facilitySelected));
        }
        btnCetakSuratRujukanUi.setVisible(printable);
        btnCetakSuratRujukanUi.setEnabled(printable);
        if (btnCetakSepRujukanUi != null) {
            btnCetakSepRujukanUi.setVisible(printable);
            btnCetakSepRujukanUi.setEnabled(printable);
            btnCetakSepRujukanUi.setToolTipText(printable
                    ? "Tampilkan kembali cetakan SEP rujukan"
                    : "Cetakan tersedia setelah rujukan berhasil disimpan");
        }
        if (btnCopyNoRujukanBpjsUi != null) {
            btnCopyNoRujukanBpjsUi.setEnabled(active);
        }
        if (btnCopyNoRujukanSatuSehatUi != null) {
            btnCopyNoRujukanSatuSehatUi.setEnabled(
                    tNoRujukanSatuSehat != null
                            && !safe(tNoRujukanSatuSehat.getText()).isEmpty());
        }
        if (panelTombol != null) {
            panelTombol.revalidate();
            panelTombol.repaint();
        }
    }

    private String alasanCariFaskes(boolean aktif, boolean tujuanSiap, boolean identitasSiap,
            boolean kriteriaAda, boolean kriteriaSiap, boolean kompetensiSiap) {
        if (aktif) return "Rujukan sudah terbit.";
        if (!pendekatanSiap()) return "Pilih pendekatan dan ICD-9 bila diperlukan.";
        if (!tujuanSiap) return "Pilih diagnosis dan poli rujuk.";
        if (!identitasSiap) return "Lengkapi Encounter dan IHS.";
        if (memuatStrata) return "Sedang memuat strata dan spesialis BPJS.";
        if (memuatKriteria) return "Sedang memuat kriteria BPJS.";
        if (!kriteriaAda) return "Cari faskes dan coba muat kembali kriteria BPJS.";
        if (!kriteriaSiap) return "Periksa jawaban kriteria untuk pendekatan yang dipilih.";
        if (!kompetensiSiap) return cekStrataLayanan.getToolTipText();
        return "Cari faskes tujuan.";
    }

    private String alasanKirimRujukan(boolean aktif, boolean kriteriaSiap, boolean faskesDipilih) {
        if (aktif) return "Rujukan sudah terbit.";
        if (!kriteriaSiap) return "Lengkapi kriteria dan cari faskes tujuan.";
        if (idKriteriaRujukan.isEmpty()) return "BPJS belum mengembalikan idKriteriaRujukan.";
        if (!faskesDipilih) return "Pilih satu faskes tujuan.";
        if (idFaskesTerpilih().isEmpty()) return "BPJS belum mengembalikan idFaskesRujukan untuk faskes ini.";
        return "Kirim rujukan ke faskes terpilih.";
    }

    // =================================================================
    //  PEMULIHAN RUJUKAN LAMA
    //  Hanya melakukan GET dan menyimpan ulang hasil; tidak pernah INSERT API.
    // =================================================================
    private void showRecoverReferralDialog() {
        if (safe(noRawat).isEmpty()) {
            showModernToast(this,
                    "No. Rawat belum tersedia. Buka pemulihan dari data SEP pasien.",
                    ToastMessage.WARNING, 0);
            return;
        }

        final javax.swing.JDialog dialog = new javax.swing.JDialog(this, true);
        final ReferralRecoveryResult[] recovered = {null};
        final boolean[] updatingInputs = {false};

        dialog.setUndecorated(true);
        configureRoundedPopupWindow(dialog, true);
        dialog.setResizable(false);
        dialog.setTitle("Pulihkan Rujukan Lama");
        dialog.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);

        final java.awt.Color pageColor = new java.awt.Color(248, 250, 252);
        final java.awt.Color lineColor = new java.awt.Color(226, 232, 240);
        final java.awt.Color primaryColor = new java.awt.Color(37, 99, 235);

        javax.swing.JPanel root = new javax.swing.JPanel(new java.awt.BorderLayout());
        root.setBackground(pageColor);
        root.setBorder(new RoundedPopupBorder(new java.awt.Color(203, 213, 225)));

        javax.swing.JPanel header = new javax.swing.JPanel(
                new java.awt.BorderLayout(14, 0));
        header.setBackground(java.awt.Color.WHITE);
        header.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(
                        0, 0, 1, 0, lineColor),
                javax.swing.BorderFactory.createEmptyBorder(14, 24, 13, 12)));
        header.setPreferredSize(new java.awt.Dimension(10, 78));

        javax.swing.JPanel titleArea = new javax.swing.JPanel(
                new java.awt.BorderLayout(12, 0));
        titleArea.setOpaque(false);
        javax.swing.JPanel accent = new javax.swing.JPanel();
        accent.setBackground(primaryColor);
        accent.setPreferredSize(new java.awt.Dimension(5, 44));

        javax.swing.JPanel heading = new javax.swing.JPanel();
        heading.setOpaque(false);
        heading.setLayout(new javax.swing.BoxLayout(
                heading, javax.swing.BoxLayout.Y_AXIS));
        javax.swing.JLabel title = new javax.swing.JLabel(
                "Pulihkan Rujukan Lama");
        title.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 17));
        title.setForeground(new java.awt.Color(30, 41, 59));
        javax.swing.JLabel subtitle = new javax.swing.JLabel(
                "Tarik data yang sudah terbit tanpa mengirim rujukan baru.");
        subtitle.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 11));
        subtitle.setForeground(new java.awt.Color(100, 116, 139));
        subtitle.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 0, 0, 0));
        heading.add(title);
        heading.add(subtitle);
        titleArea.add(accent, java.awt.BorderLayout.WEST);
        titleArea.add(heading, java.awt.BorderLayout.CENTER);

        javax.swing.JButton close = createFlatCloseButton();
        close.setToolTipText("Tutup");
        close.addActionListener(e -> dialog.dispose());
        header.add(titleArea, java.awt.BorderLayout.CENTER);
        header.add(close, java.awt.BorderLayout.EAST);

        javax.swing.JTextField inputBpjs = createRecoveryInputField(
                safe(tNoRujukanBpjs.getText()));
        javax.swing.JTextField inputSatuSehat = createRecoveryInputField(
                safe(tNoRujukanSatuSehat.getText()));
        javax.swing.JTextField inputSep = createRecoveryInputField(noSep);

        javax.swing.JPanel formCard = new EncounterRoundedPanel(
                new java.awt.GridBagLayout(), java.awt.Color.WHITE,
                lineColor, 10);
        formCard.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        formCard.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 142));
        formCard.setPreferredSize(new java.awt.Dimension(100, 142));
        addRecoveryInputRow(formCard, 0, "No. RJK BPJS", inputBpjs,
                "Pilihan utama untuk mengambil detail VClaim.");
        addRecoveryInputRow(formCard, 1, "No. RJK SatuSehat", inputSatuSehat,
                "Dipakai untuk menemukan ServiceRequest SATUSEHAT.");
        addRecoveryInputRow(formCard, 2, "No. SEP", inputSep,
                "Fallback melalui SEP dan riwayat rujukan peserta.");

        javax.swing.JTextArea preview = new javax.swing.JTextArea();
        preview.setEditable(false);
        preview.setLineWrap(true);
        preview.setWrapStyleWord(true);
        preview.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 11));
        preview.setForeground(new java.awt.Color(71, 85, 105));
        preview.setBackground(java.awt.Color.WHITE);
        preview.setBorder(javax.swing.BorderFactory.createEmptyBorder(10, 12, 10, 12));
        preview.setText("Masukkan minimal satu nomor, lalu klik Cari Data.\n"
                + "No. RJK BPJS + No. RJK SatuSehat akan memberi hasil paling lengkap.");

        javax.swing.JScrollPane previewScroll = new javax.swing.JScrollPane(preview);
        previewScroll.setBorder(javax.swing.BorderFactory.createLineBorder(lineColor));
        previewScroll.getViewport().setBackground(java.awt.Color.WHITE);
        previewScroll.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        previewScroll.setPreferredSize(new java.awt.Dimension(100, 190));
        previewScroll.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 190));

        javax.swing.JLabel progress = new javax.swing.JLabel("Siap mencari data.");
        progress.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        progress.setForeground(new java.awt.Color(100, 116, 139));
        progress.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);

        javax.swing.JPanel body = new javax.swing.JPanel();
        body.setBackground(pageColor);
        body.setLayout(new javax.swing.BoxLayout(body, javax.swing.BoxLayout.Y_AXIS));
        body.setBorder(javax.swing.BorderFactory.createEmptyBorder(16, 24, 16, 24));
        body.add(createRecoveryInfoCard());
        body.add(javax.swing.Box.createVerticalStrut(10));
        body.add(formCard);
        body.add(javax.swing.Box.createVerticalStrut(10));
        body.add(previewScroll);
        body.add(javax.swing.Box.createVerticalStrut(8));
        body.add(progress);

        javax.swing.JButton searchButton = new EncounterActionButton(
                "Cari Data", true);
        styleEncounterDialogButton(searchButton, true);
        searchButton.setPreferredSize(new java.awt.Dimension(118, 34));

        javax.swing.JButton saveButton = new EncounterActionButton(
                "Simpan Pemulihan", true);
        styleEncounterDialogButton(saveButton, true);
        saveButton.setPreferredSize(new java.awt.Dimension(150, 34));
        saveButton.setEnabled(false);

        javax.swing.JButton cancelButton = new EncounterActionButton(
                "Batal", false);
        styleEncounterDialogButton(cancelButton, false);
        cancelButton.setPreferredSize(new java.awt.Dimension(90, 34));
        cancelButton.addActionListener(e -> dialog.dispose());

        javax.swing.JPanel actions = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(cancelButton);
        actions.add(searchButton);
        actions.add(saveButton);

        javax.swing.JPanel footer = new javax.swing.JPanel(
                new java.awt.BorderLayout(12, 0));
        footer.setBackground(java.awt.Color.WHITE);
        footer.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(
                        1, 0, 0, 0, lineColor),
                javax.swing.BorderFactory.createEmptyBorder(11, 24, 11, 24)));
        footer.setPreferredSize(new java.awt.Dimension(10, 58));
        javax.swing.JLabel safety = new javax.swing.JLabel(
                "Sistem hanya membaca API; endpoint Insert tidak dipanggil.");
        safety.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 10));
        safety.setForeground(new java.awt.Color(100, 116, 139));
        footer.add(safety, java.awt.BorderLayout.CENTER);
        footer.add(actions, java.awt.BorderLayout.EAST);

        javax.swing.event.DocumentListener invalidateResult =
                new javax.swing.event.DocumentListener() {
            private void changed() {
                if (updatingInputs[0]) return;
                recovered[0] = null;
                saveButton.setEnabled(false);
                progress.setText("Nomor berubah. Klik Cari Data kembali.");
                progress.setForeground(new java.awt.Color(100, 116, 139));
            }

            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }
        };
        inputBpjs.getDocument().addDocumentListener(invalidateResult);
        inputSatuSehat.getDocument().addDocumentListener(invalidateResult);
        inputSep.getDocument().addDocumentListener(invalidateResult);

        searchButton.addActionListener(e -> {
            final String searchBpjs = safe(inputBpjs.getText());
            final String searchSatuSehat = safe(inputSatuSehat.getText());
            final String searchSep = safe(inputSep.getText());
            if (searchBpjs.isEmpty() && searchSatuSehat.isEmpty()
                    && searchSep.isEmpty()) {
                showModernToast(dialog,
                        "Isi minimal No. RJK BPJS, No. RJK SatuSehat, atau No. SEP.",
                        ToastMessage.WARNING, 0);
                return;
            }

            searchButton.setEnabled(false);
            saveButton.setEnabled(false);
            inputBpjs.setEnabled(false);
            inputSatuSehat.setEnabled(false);
            inputSep.setEnabled(false);
            progress.setText("Sedang menarik data dari BPJS dan SATUSEHAT...");
            progress.setForeground(primaryColor);
            preview.setText("Mohon tunggu. Sistem sedang melakukan pencarian read-only...");
            setCursor(java.awt.Cursor.getPredefinedCursor(
                    java.awt.Cursor.WAIT_CURSOR));

            new javax.swing.SwingWorker<ReferralRecoveryResult, Void>() {
                @Override
                protected ReferralRecoveryResult doInBackground() {
                    return lookupReferralForRecovery(
                            searchBpjs, searchSatuSehat, searchSep);
                }

                @Override
                protected void done() {
                    try {
                        ReferralRecoveryResult result = get();
                        appendRecoveryApiLogs(result);
                        enrichRecoveryFromLoadedFaskes(result);
                        String identityError = validateRecoveredIdentity(result);
                        if (!identityError.isEmpty()) {
                            recovered[0] = null;
                            preview.setText(buildRecoveryPreview(result)
                                    + "\n\nPEMULIHAN DIBLOKIR:\n" + identityError);
                            progress.setText("Data ditemukan, tetapi identitas pasien tidak cocok.");
                            progress.setForeground(new java.awt.Color(220, 38, 38));
                            showModernToast(dialog, identityError,
                                    ToastMessage.ERROR, 0);
                            return;
                        }

                        updatingInputs[0] = true;
                        try {
                            if (!safe(result.noRujukanBpjs).isEmpty()) {
                                inputBpjs.setText(result.noRujukanBpjs);
                            }
                            if (!safe(result.noRujukanSatuSehat).isEmpty()) {
                                inputSatuSehat.setText(result.noRujukanSatuSehat);
                            }
                            if (!safe(result.noSep).isEmpty()) {
                                inputSep.setText(result.noSep);
                            }
                        } finally {
                            updatingInputs[0] = false;
                        }

                        recovered[0] = result;
                        preview.setText(buildRecoveryPreview(result));
                        preview.setCaretPosition(0);
                        boolean canSave = result.verifiedBpjsNumber
                                && !safe(result.noRujukanBpjs).isEmpty();
                        saveButton.setEnabled(canSave);
                        if (canSave) {
                            progress.setText("Data ditemukan. Periksa hasil lalu klik Simpan Pemulihan.");
                            progress.setForeground(new java.awt.Color(22, 163, 74));
                            showModernToast(dialog,
                                    "Data rujukan ditemukan. Silakan periksa pratinjau.",
                                    ToastMessage.SUCCESS, 0);
                        } else {
                            progress.setText("No. RJK BPJS belum dapat diverifikasi. Periksa nomor lalu cari kembali.");
                            progress.setForeground(new java.awt.Color(245, 158, 11));
                            showModernToast(dialog,
                                    "ServiceRequest/SEP ditemukan, tetapi No. RJK BPJS belum dapat dipastikan.",
                                    ToastMessage.WARNING, 0);
                        }
                    } catch (Exception ex) {
                        Exception cause = unwrapRecoveryException(ex);
                        rememberApiException("Pemulihan Rujukan", cause);
                        recovered[0] = null;
                        preview.setText("Pemulihan gagal:\n" + safe(cause.getMessage()));
                        progress.setText("Pencarian gagal. Periksa Respon API.");
                        progress.setForeground(new java.awt.Color(220, 38, 38));
                        showModernToast(dialog,
                                "Gagal menarik data rujukan: "
                                        + safe(cause.getMessage()),
                                ToastMessage.ERROR, 0);
                    } finally {
                        searchButton.setEnabled(true);
                        inputBpjs.setEnabled(true);
                        inputSatuSehat.setEnabled(true);
                        inputSep.setEnabled(true);
                        setCursor(java.awt.Cursor.getDefaultCursor());
                    }
                }
            }.execute();
        });

        saveButton.addActionListener(e -> {
            ReferralRecoveryResult result = recovered[0];
            if (result == null) {
                showModernToast(dialog, "Cari dan periksa data terlebih dahulu.",
                        ToastMessage.WARNING, 0);
                return;
            }
            String activeNumber = safe(tNoRujukanBpjs.getText());
            if (!activeNumber.isEmpty()
                    && !activeNumber.equals(result.noRujukanBpjs)) {
                showModernToast(dialog,
                        "Form sudah memiliki rujukan aktif " + activeNumber
                                + ". Hapus rujukan tersebut sebelum memulihkan nomor lain.",
                        ToastMessage.ERROR, 0);
                return;
            }

            if (saveRecoveredReferral(result)) {
                dialog.dispose();
                showModernToast(BPJSRujukanSatuSehat.this,
                        "Rujukan lama berhasil dipulihkan dan disimpan.",
                        ToastMessage.SUCCESS, 0);
            }
        });

        root.add(header, java.awt.BorderLayout.NORTH);
        root.add(body, java.awt.BorderLayout.CENTER);
        root.add(footer, java.awt.BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(searchButton);
        dialog.getRootPane().getInputMap(
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                javax.swing.KeyStroke.getKeyStroke(
                        java.awt.event.KeyEvent.VK_ESCAPE, 0), "close-recovery");
        dialog.getRootPane().getActionMap().put("close-recovery",
                new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dialog.dispose();
            }
        });
        installDialogDragSupport(header, dialog);
        dialog.setSize(760, 610);
        dialog.setLocationRelativeTo(this);
        javax.swing.SwingUtilities.invokeLater(() -> {
            if (safe(inputBpjs.getText()).isEmpty()) inputBpjs.requestFocusInWindow();
            else inputBpjs.selectAll();
        });
        showModalDialogWithBlur(dialog);
    }

    private javax.swing.JTextField createRecoveryInputField(String value) {
        javax.swing.JTextField field = new javax.swing.JTextField(safe(value));
        styleModernFormInput(field, java.awt.Color.WHITE,
                new java.awt.Color(203, 213, 225));
        field.setPreferredSize(new java.awt.Dimension(310, 30));
        field.setMinimumSize(new java.awt.Dimension(180, 30));
        return field;
    }

    private void addRecoveryInputRow(javax.swing.JPanel parent, int row,
            String labelText, javax.swing.JTextField field, String helpText) {
        java.awt.GridBagConstraints gbc = new java.awt.GridBagConstraints();
        gbc.gridy = row;
        gbc.anchor = java.awt.GridBagConstraints.WEST;
        gbc.insets = new java.awt.Insets(row == 0 ? 12 : 5, 16,
                row == 2 ? 12 : 5, 8);

        javax.swing.JLabel label = new javax.swing.JLabel(labelText);
        label.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        label.setForeground(new java.awt.Color(71, 85, 105));
        label.setPreferredSize(new java.awt.Dimension(135, 30));
        gbc.gridx = 0;
        gbc.weightx = 0;
        gbc.fill = java.awt.GridBagConstraints.NONE;
        parent.add(label, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.62;
        gbc.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gbc.insets = new java.awt.Insets(row == 0 ? 12 : 5, 0,
                row == 2 ? 12 : 5, 12);
        parent.add(field, gbc);

        javax.swing.JLabel help = new javax.swing.JLabel(helpText);
        help.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 10));
        help.setForeground(new java.awt.Color(100, 116, 139));
        gbc.gridx = 2;
        gbc.weightx = 0.38;
        gbc.insets = new java.awt.Insets(row == 0 ? 12 : 5, 0,
                row == 2 ? 12 : 5, 16);
        parent.add(help, gbc);
    }

    private javax.swing.JPanel createRecoveryInfoCard() {
        javax.swing.JPanel card = new EncounterRoundedPanel(
                new java.awt.BorderLayout(10, 0),
                new java.awt.Color(239, 246, 255),
                new java.awt.Color(191, 219, 254), 10);
        card.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 54));
        card.setPreferredSize(new java.awt.Dimension(100, 54));
        javax.swing.JLabel icon = new javax.swing.JLabel(
                new RecoveryButtonIcon(new java.awt.Color(37, 99, 235)));
        icon.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 14, 0, 0));
        javax.swing.JLabel message = new javax.swing.JLabel(
                "<html>Gunakan nomor yang masih tersedia. Jika hanya ada SEP, "
                + "sistem mencari rujukan terbaru milik pasien dari faskes ini.</html>");
        message.setFont(new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 11));
        message.setForeground(new java.awt.Color(30, 64, 175));
        message.setBorder(javax.swing.BorderFactory.createEmptyBorder(7, 0, 7, 14));
        card.add(icon, java.awt.BorderLayout.WEST);
        card.add(message, java.awt.BorderLayout.CENTER);
        return card;
    }

    private Exception unwrapRecoveryException(Exception exception) {
        Throwable current = exception;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current instanceof Exception
                ? (Exception) current : new Exception(current.toString());
    }

    private ReferralRecoveryResult lookupReferralForRecovery(
            String inputBpjs, String inputSatuSehat, String inputSep) {
        ReferralRecoveryResult result = new ReferralRecoveryResult();
        // Jangan langsung menganggap SEP pada form sebagai hasil API. Nilai
        // form baru menjadi fallback setelah seluruh sumber selesai diperiksa,
        // sehingga SEP berbeda dari data lokal masih dapat diblokir validasi.
        result.noSep = safe(inputSep);
        result.noRujukanBpjs = safe(inputBpjs);
        result.noRujukanSatuSehat = safe(inputSatuSehat);
        result.kodeFaskesAsalSatuSehat = safe(kodeFaskesSatuSehat);
        result.idPasienSatuSehat = safe(idPasienSatuSehat);
        result.kdDokterSatuSehat = safe(kdDokterSatuSehat);
        result.encounterReference = safe(encounterRef);
        result.kodeDiagnosa = safe(kdPenyakitRujuk);
        result.namaDiagnosa = safe(nmPenyakitRujuk);
        result.kodePoli = safe(kdPoliRujuk);
        result.namaPoli = safe(nmPoliRujuk);

        loadLegacyRecoveryData(result, inputBpjs, inputSatuSehat, inputSep);

        String referralFromSep = "";
        if (!safe(inputSep).isEmpty()) {
            try {
                JsonNode sepResponse = callBpjsRecoveryGet(
                        "/SEP/" + encodeRecoveryPath(inputSep));
                result.apiLogs.add(new RecoveryApiLog(
                        "Pemulihan - BPJS Detail SEP", sepResponse));
                if (isBpjsRecoverySuccess(sepResponse)) {
                    referralFromSep = mergeSepRecoveryResult(result, sepResponse);
                } else {
                    result.notices.add("Detail SEP: "
                            + bpjsRecoveryMessage(sepResponse));
                }
            } catch (Exception ex) {
                addRecoveryFailure(result, "Pemulihan - BPJS Detail SEP", ex);
            }
        }

        // Nomor SATUSEHAT sering membawa identifier BPJS di resource yang sama.
        if (!safe(inputSatuSehat).isEmpty()) {
            findAndMergeServiceRequest(result,
                    "http://sys-ids.kemkes.go.id/referral-number-satusehat",
                    inputSatuSehat,
                    "Pemulihan - SATUSEHAT via No. RJK SatuSehat");
        }

        // Jika hanya ada SEP, cari kandidat rujukan keluar pada riwayat peserta.
        if (safe(result.noRujukanBpjs).isEmpty()
                && !safe(result.noKartuPeserta).isEmpty()) {
            try {
                JsonNode history = callBpjsRecoveryGet(
                        "/Rujukan/RS/List/Peserta/"
                                + encodeRecoveryPath(result.noKartuPeserta));
                result.apiLogs.add(new RecoveryApiLog(
                        "Pemulihan - BPJS Riwayat Rujukan Peserta", history));
                if (isBpjsRecoverySuccess(history)) {
                    RecoveryReferralCandidate candidate =
                            chooseRecoveryCandidate(history, result,
                                    referralFromSep);
                    if (candidate != null) {
                        result.noRujukanBpjs = candidate.noRujukan;
                        mergeRecoveryCandidate(result, candidate);
                    }
                } else {
                    result.notices.add("Riwayat rujukan BPJS: "
                            + bpjsRecoveryMessage(history));
                }
            } catch (Exception ex) {
                addRecoveryFailure(result,
                        "Pemulihan - BPJS Riwayat Rujukan Peserta", ex);
            }
        }

        // Verifikasi serta lengkapi data inti melalui endpoint detail rujukan.
        if (!safe(result.noRujukanBpjs).isEmpty()) {
            try {
                JsonNode bpjsResponse = callBpjsRecoveryGet(
                        "/Rujukan/RS/"
                                + encodeRecoveryPath(result.noRujukanBpjs));
                result.apiLogs.add(new RecoveryApiLog(
                        "Pemulihan - BPJS Detail Rujukan", bpjsResponse));
                if (isBpjsRecoverySuccess(bpjsResponse)) {
                    mergeBpjsRecoveryResult(result, bpjsResponse);
                } else {
                    result.notices.add("Detail rujukan BPJS: "
                            + bpjsRecoveryMessage(bpjsResponse));
                }
            } catch (Exception ex) {
                addRecoveryFailure(result,
                        "Pemulihan - BPJS Detail Rujukan", ex);
            }
        }

        // Bila ServiceRequest belum didapat, cari memakai identifier BPJS.
        if (!result.foundFromSatuSehat
                && !safe(result.noRujukanBpjs).isEmpty()) {
            findAndMergeServiceRequest(result,
                    "http://sys-ids.kemkes.go.id/referral-number-pcare",
                    result.noRujukanBpjs,
                    "Pemulihan - SATUSEHAT via No. RJK BPJS");
        }

        // Beberapa implementasi lama menaruh No. SEP sebagai value identifier
        // referral-number-pcare. Jalur ini hanya fallback dan tetap tidak boleh
        // menggantikan No. RJK BPJS yang sudah diverifikasi VClaim.
        if (!result.foundFromSatuSehat && !safe(result.noSep).isEmpty()) {
            findAndMergeServiceRequest(result,
                    "http://sys-ids.kemkes.go.id/referral-number-pcare",
                    result.noSep,
                    "Pemulihan - SATUSEHAT via No. SEP");
        }

        // Resource yang ditemukan via BPJS dapat mengungkap nomor nasional;
        // sebaliknya nomor nasional dapat mengungkap nomor BPJS.
        if (!result.foundFromSatuSehat
                && !safe(result.noRujukanSatuSehat).isEmpty()) {
            findAndMergeServiceRequest(result,
                    "http://sys-ids.kemkes.go.id/referral-number-satusehat",
                    result.noRujukanSatuSehat,
                    "Pemulihan - SATUSEHAT verifikasi akhir");
        }

        // _include tidak selalu didukung seluruh server FHIR. Jika performer
        // hanya berisi reference, lengkapi nama dan kode PPK melalui detail
        // Organization tanpa mengubah resource apa pun.
        enrichRecoveredDestinationOrganization(result);

        normalizeRecoveryResult(result);
        return result;
    }

    private JsonNode callBpjsRecoveryGet(String endpoint) throws Exception {
        ApiBPJS api = new ApiBPJS();
        org.springframework.http.HttpHeaders headers =
                new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        headers.add("X-Cons-ID", koneksiDB.CONSIDAPIBPJS());
        String utc = String.valueOf(api.GetUTCdatetimeAsString());
        headers.add("X-Timestamp", utc);
        headers.add("X-Signature", api.getHmac(utc));
        headers.add("user_key", koneksiDB.USERKEYAPIBPJS());

        org.springframework.http.HttpEntity<String> entity =
                new org.springframework.http.HttpEntity<>(headers);
        String url = koneksiDB.URLAPIBPJS() + endpoint;
        return BPJSRujukanAudit.kirim(org.springframework.http.HttpMethod.GET,
                url, null, () -> api.getRest().exchange(
                        url, org.springframework.http.HttpMethod.GET, entity, String.class),
                raw -> bacaResponsPemulihanBpjs(api, utc, raw));
    }

    private JsonNode bacaResponsPemulihanBpjs(ApiBPJS api, String utc, String raw) throws Exception {
        JsonNode root = mapper.readTree(raw == null ? "" : raw);
        if (root == null) return null;
        if (isBpjsRecoverySuccess(root) && root.has("response")) {
            JsonNode responseNode = root.path("response");
            JsonNode decoded = responseNode;
            if (!responseNode.isContainerNode()) {
                String encrypted = responseNode.asText();
                if (!safe(encrypted).isEmpty()) {
                    try {
                        decoded = mapper.readTree(api.Decrypt(encrypted, utc));
                    } catch (Exception decryptError) {
                        // Beberapa server development mengembalikan JSON tanpa
                        // enkripsi. Coba parse langsung sebelum menyatakan gagal.
                        decoded = mapper.readTree(encrypted);
                    }
                }
            }
            if (root instanceof com.fasterxml.jackson.databind.node.ObjectNode) {
                ((com.fasterxml.jackson.databind.node.ObjectNode) root)
                        .set("response", decoded);
            }
        }
        return root;
    }

    private JsonNode callSatuSehatRecoveryGet(String endpoint) throws Exception {
        ApiSatuSehat ihs = new ApiSatuSehat();
        org.springframework.http.HttpHeaders headers = ihs.buildAuthHeaders();
        org.springframework.http.HttpEntity<String> entity =
                new org.springframework.http.HttpEntity<>(headers);
        String url = ihs.getBaseUrl() + endpoint;
        try {
            String raw = ihs.getRest().exchange(url,
                    org.springframework.http.HttpMethod.GET,
                    entity, String.class).getBody();
            return mapper.readTree(raw == null ? "{}" : raw);
        } catch (org.springframework.web.client.HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == 401) {
                ihs.forceRefreshToken();
                headers = ihs.buildAuthHeaders();
                entity = new org.springframework.http.HttpEntity<>(headers);
                String raw = ihs.getRest().exchange(url,
                        org.springframework.http.HttpMethod.GET,
                        entity, String.class).getBody();
                return mapper.readTree(raw == null ? "{}" : raw);
            }
            throw ex;
        }
    }

    private void findAndMergeServiceRequest(ReferralRecoveryResult result,
            String identifierSystem, String identifierValue, String source) {
        if (safe(identifierValue).isEmpty()) return;

        try {
            JsonNode response = queryServiceRequestForRecovery(
                    identifierSystem, identifierValue, true);
            result.apiLogs.add(new RecoveryApiLog(source, response));
            boolean found = mergeSatuSehatRecoveryResult(
                    result, response, identifierValue);

            // Fallback tanpa system membantu bila implementasi BPJS memakai
            // system identifier berbeda tetapi value nomornya tetap sama.
            if (!found) {
                JsonNode generic = queryServiceRequestForRecovery(
                        "", identifierValue, true);
                result.apiLogs.add(new RecoveryApiLog(
                        source + " (fallback identifier)", generic));
                found = mergeSatuSehatRecoveryResult(
                        result, generic, identifierValue);
            }
            if (!found) {
                result.notices.add("ServiceRequest SATUSEHAT tidak ditemukan untuk "
                        + identifierValue + ".");
            }
        } catch (Exception firstError) {
            // Sebagian FHIR server tidak mengizinkan _include pada pencarian.
            try {
                JsonNode simple = queryServiceRequestForRecovery(
                        identifierSystem, identifierValue, false);
                result.apiLogs.add(new RecoveryApiLog(
                        source + " (tanpa include)", simple));
                boolean found = mergeSatuSehatRecoveryResult(
                        result, simple, identifierValue);
                if (!found && !safe(identifierSystem).isEmpty()) {
                    JsonNode genericSimple = queryServiceRequestForRecovery(
                            "", identifierValue, false);
                    result.apiLogs.add(new RecoveryApiLog(
                            source + " (fallback tanpa include)", genericSimple));
                    found = mergeSatuSehatRecoveryResult(
                            result, genericSimple, identifierValue);
                }
                if (!found) {
                    result.notices.add("ServiceRequest SATUSEHAT tidak ditemukan untuk "
                            + identifierValue + ".");
                }
            } catch (Exception secondError) {
                // Jika filter system ditolak gateway, coba value identifier
                // saja sebagai upaya terakhir (tetap diverifikasi dari resource).
                try {
                    JsonNode genericSimple = queryServiceRequestForRecovery(
                            "", identifierValue, false);
                    result.apiLogs.add(new RecoveryApiLog(
                            source + " (identifier saja)", genericSimple));
                    if (!mergeSatuSehatRecoveryResult(
                            result, genericSimple, identifierValue)) {
                        result.notices.add("ServiceRequest SATUSEHAT tidak ditemukan untuk "
                                + identifierValue + ".");
                    }
                } catch (Exception finalError) {
                    addRecoveryFailure(result, source, finalError);
                }
            }
        }
    }

    private JsonNode queryServiceRequestForRecovery(String identifierSystem,
            String identifierValue, boolean includeResources) throws Exception {
        String token = safe(identifierSystem).isEmpty()
                ? safe(identifierValue)
                : safe(identifierSystem) + "|" + safe(identifierValue);
        String encoded = java.net.URLEncoder.encode(token, "UTF-8")
                .replace("+", "%20");
        String endpoint = "/ServiceRequest?identifier=" + encoded;
        if (includeResources) {
            endpoint += "&_include=ServiceRequest:performer"
                    + "&_include=ServiceRequest:supporting-info";
        }
        return callSatuSehatRecoveryGet(endpoint);
    }

    private void loadLegacyRecoveryData(ReferralRecoveryResult result,
            String inputBpjs, String inputSatuSehat, String inputSep) {
        String referralNumber = safe(inputBpjs);

        if (referralNumber.isEmpty() && !safe(inputSatuSehat).isEmpty()) {
            try (PreparedStatement statement = koneksi.prepareStatement(
                    "select no_rujukan,no_rujukan_satusehat,service_request_id,"
                    + "kode_faskes_satusehat,id_pasien_satusehat,"
                    + "kdppk_satusehat_tujuan,nama_faskes_tujuan,"
                    + "kd_dokter_satusehat,encounter_reference,"
                    + "patient_instruction,keterangan_rujukan "
                    + "from bridging_rujukan_satusehat "
                    + "where no_rujukan_satusehat=? limit 1")) {
                statement.setString(1, safe(inputSatuSehat));
                try (ResultSet data = statement.executeQuery()) {
                    if (data.next()) {
                        referralNumber = safe(data.getString(1));
                        mergeLegacySatuSehatData(result, data);
                    }
                }
            } catch (Exception ex) {
                System.out.println("Pemulihan: data SATUSEHAT lokal tidak tersedia: " + ex);
            }
        }

        if (referralNumber.isEmpty() && !safe(inputSep).isEmpty()) {
            try (PreparedStatement statement = koneksi.prepareStatement(
                    "select no_rujukan from bridging_rujukan_bpjs "
                    + "where no_sep=? order by tglRujukan desc limit 1")) {
                statement.setString(1, safe(inputSep));
                try (ResultSet data = statement.executeQuery()) {
                    if (data.next()) referralNumber = safe(data.getString(1));
                }
            } catch (Exception ex) {
                System.out.println("Pemulihan: data BPJS lokal tidak tersedia: " + ex);
            }
        }

        if (!referralNumber.isEmpty()) {
            try (PreparedStatement statement = koneksi.prepareStatement(
                    "select no_sep,tglRujukan,tglRencanaKunjungan,ppkDirujuk,"
                    + "nm_ppkDirujuk,jnsPelayanan,catatan,diagRujukan,"
                    + "nama_diagRujukan,tipeRujukan,poliRujukan,"
                    + "nama_poliRujukan,no_rujukan "
                    + "from bridging_rujukan_bpjs where no_rujukan=? limit 1")) {
                statement.setString(1, referralNumber);
                try (ResultSet data = statement.executeQuery()) {
                    if (data.next()) {
                        result.foundFromLocal = true;
                        result.verifiedBpjsNumber = true;
                        result.noSep = firstRecoveryValue(
                                result.noSep, data.getString(1));
                        result.tglRujukan = safe(data.getString(2));
                        result.tglRencanaKunjungan = safe(data.getString(3));
                        result.kodePpkTujuan = safe(data.getString(4));
                        result.namaFaskesTujuan = safe(data.getString(5));
                        result.jenisPelayanan = safe(data.getString(6));
                        result.catatan = safe(data.getString(7));
                        result.kodeDiagnosa = firstRecoveryValue(
                                data.getString(8), result.kodeDiagnosa);
                        result.namaDiagnosa = firstRecoveryValue(
                                data.getString(9), result.namaDiagnosa);
                        result.tipeRujukan = safe(data.getString(10));
                        result.kodePoli = firstRecoveryValue(
                                data.getString(11), result.kodePoli);
                        result.namaPoli = firstRecoveryValue(
                                data.getString(12), result.namaPoli);
                        result.noRujukanBpjs = firstRecoveryValue(
                                result.noRujukanBpjs, data.getString(13));
                    }
                }
            } catch (Exception ex) {
                System.out.println("Pemulihan: detail BPJS lokal tidak tersedia: " + ex);
            }

            try (PreparedStatement statement = koneksi.prepareStatement(
                    "select no_rujukan,no_rujukan_satusehat,service_request_id,"
                    + "kode_faskes_satusehat,id_pasien_satusehat,"
                    + "kdppk_satusehat_tujuan,nama_faskes_tujuan,"
                    + "kd_dokter_satusehat,encounter_reference,"
                    + "patient_instruction,keterangan_rujukan "
                    + "from bridging_rujukan_satusehat "
                    + "where no_rujukan=? limit 1")) {
                statement.setString(1, referralNumber);
                try (ResultSet data = statement.executeQuery()) {
                    if (data.next()) mergeLegacySatuSehatData(result, data);
                }
            } catch (Exception ex) {
                System.out.println("Pemulihan: pelengkap SATUSEHAT lokal tidak tersedia: " + ex);
            }
        }
    }

    private void mergeLegacySatuSehatData(ReferralRecoveryResult result,
            ResultSet data) throws Exception {
        result.foundFromLocal = true;
        String localBpjsNumber = safe(data.getString(1));
        result.noRujukanBpjs = firstRecoveryValue(
                localBpjsNumber, result.noRujukanBpjs);
        if (!localBpjsNumber.isEmpty()) {
            result.verifiedBpjsNumber = true;
        }
        result.noRujukanSatuSehat = firstRecoveryValue(
                data.getString(2), result.noRujukanSatuSehat);
        if (!safe(data.getString(2)).isEmpty()) {
            result.verifiedSatuSehatNumber = true;
        }
        result.serviceRequestId = safe(data.getString(3));
        result.kodeFaskesAsalSatuSehat = firstRecoveryValue(
                data.getString(4), result.kodeFaskesAsalSatuSehat);
        result.idPasienSatuSehat = firstRecoveryValue(
                data.getString(5), result.idPasienSatuSehat);
        result.kdppkSatuSehatTujuan = safe(data.getString(6));
        result.namaFaskesTujuan = firstRecoveryValue(
                data.getString(7), result.namaFaskesTujuan);
        result.kdDokterSatuSehat = firstRecoveryValue(
                data.getString(8), result.kdDokterSatuSehat);
        result.encounterReference = firstRecoveryValue(
                data.getString(9), result.encounterReference);
        result.patientInstruction = safe(data.getString(10));
        result.keteranganRujukan = safe(data.getString(11));
    }

    private void addRecoveryFailure(ReferralRecoveryResult result,
            String source, Exception exception) {
        String message = safe(exception == null ? "" : exception.getMessage());
        if (message.isEmpty() && exception != null) {
            message = exception.getClass().getSimpleName();
        }
        result.notices.add(source + " gagal: " + message);
        com.fasterxml.jackson.databind.node.ObjectNode error =
                mapper.createObjectNode();
        error.put("status", "ERROR");
        error.put("sumber", source);
        error.put("exception", exception == null
                ? "Exception" : exception.getClass().getSimpleName());
        error.put("message", message);
        String responseBody = extractApiErrorBody(exception);
        if (!responseBody.isEmpty()) error.put("responseBody", responseBody);
        result.apiLogs.add(new RecoveryApiLog(source, error));
    }

    private boolean isBpjsRecoverySuccess(JsonNode root) {
        return root != null && "200".equals(
                root.path("metaData").path("code").asText());
    }

    private String bpjsRecoveryMessage(JsonNode root) {
        String message = root == null ? "" : root.path("metaData")
                .path("message").asText();
        return safe(message).isEmpty() ? "Data tidak ditemukan" : message;
    }

    private String encodeRecoveryPath(String value) throws Exception {
        return java.net.URLEncoder.encode(safe(value), "UTF-8")
                .replace("+", "%20");
    }

    private String firstRecoveryValue(String... values) {
        if (values == null) return "";
        for (String value : values) {
            if (!safe(value).isEmpty()) return safe(value);
        }
        return "";
    }

    private String mergeSepRecoveryResult(ReferralRecoveryResult result,
            JsonNode root) {
        JsonNode sep = root.path("response");
        result.noKartuPeserta = firstRecoveryValue(
                sep.path("peserta").path("noKartu").asText(),
                result.noKartuPeserta);
        result.namaPasienBpjs = firstRecoveryValue(
                sep.path("peserta").path("nama").asText(),
                result.namaPasienBpjs);
        result.namaDiagnosa = firstRecoveryValue(
                result.namaDiagnosa, sep.path("diagnosa").asText());
        result.namaPoli = firstRecoveryValue(
                result.namaPoli, sep.path("poli").asText());
        result.jenisPelayanan = firstRecoveryValue(
                result.jenisPelayanan,
                normalizeJenisPelayananRecovery(
                        sep.path("jnsPelayanan").asText()));
        result.tglRujukan = firstRecoveryValue(
                result.tglRujukan, dateOnlyRecovery(
                        sep.path("tglSep").asText()));
        return safe(sep.path("noRujukan").asText());
    }

    private void mergeBpjsRecoveryResult(ReferralRecoveryResult result,
            JsonNode root) {
        JsonNode response = root.path("response");
        JsonNode referral = response.has("rujukan")
                ? response.path("rujukan") : response;
        if (referral == null || referral.isMissingNode()
                || referral.isNull()) return;

        String apiNumber = safe(referral.path("noKunjungan").asText());
        if (apiNumber.isEmpty() && referral.size() == 0) return;
        result.foundFromBpjs = true;
        result.noRujukanBpjs = firstRecoveryValue(
                apiNumber, result.noRujukanBpjs);
        result.verifiedBpjsNumber = !safe(result.noRujukanBpjs).isEmpty();
        result.noKartuPeserta = firstRecoveryValue(
                referral.path("peserta").path("noKartu").asText(),
                result.noKartuPeserta);
        result.namaPasienBpjs = firstRecoveryValue(
                referral.path("peserta").path("nama").asText(),
                result.namaPasienBpjs);
        result.kodeDiagnosa = firstRecoveryValue(
                referral.path("diagnosa").path("kode").asText(),
                result.kodeDiagnosa);
        result.namaDiagnosa = firstRecoveryValue(
                referral.path("diagnosa").path("nama").asText(),
                result.namaDiagnosa);
        result.kodePoli = firstRecoveryValue(
                referral.path("poliRujukan").path("kode").asText(),
                result.kodePoli);
        result.namaPoli = firstRecoveryValue(
                referral.path("poliRujukan").path("nama").asText(),
                result.namaPoli);
        result.jenisPelayanan = firstRecoveryValue(
                normalizeJenisPelayananRecovery(
                        referral.path("pelayanan").path("kode").asText()),
                result.jenisPelayanan);
        result.catatan = firstRecoveryValue(
                referral.path("keluhan").asText(), result.catatan);
        result.tglRujukan = firstRecoveryValue(
                dateOnlyRecovery(referral.path("tglKunjungan").asText()),
                result.tglRujukan);
    }

    private RecoveryReferralCandidate chooseRecoveryCandidate(JsonNode root,
            ReferralRecoveryResult result, String referralFromSep) {
        JsonNode referrals = root.path("response").path("rujukan");
        if (!referrals.isArray()) return null;

        String currentPpk = currentRecoveryPpk();
        String minDate = safe(result.tglRujukan);
        java.util.List<RecoveryReferralCandidate> all =
                new java.util.ArrayList<>();
        java.util.List<RecoveryReferralCandidate> fromCurrentHospital =
                new java.util.ArrayList<>();

        for (JsonNode item : referrals) {
            RecoveryReferralCandidate candidate =
                    new RecoveryReferralCandidate();
            candidate.noRujukan = safe(item.path("noKunjungan").asText());
            candidate.tglRujukan = dateOnlyRecovery(
                    item.path("tglKunjungan").asText());
            candidate.kodeDiagnosa = safe(
                    item.path("diagnosa").path("kode").asText());
            candidate.namaDiagnosa = safe(
                    item.path("diagnosa").path("nama").asText());
            candidate.kodePoli = safe(
                    item.path("poliRujukan").path("kode").asText());
            candidate.namaPoli = safe(
                    item.path("poliRujukan").path("nama").asText());
            candidate.kodePerujuk = safe(
                    item.path("provPerujuk").path("kode").asText());
            candidate.namaPerujuk = safe(
                    item.path("provPerujuk").path("nama").asText());

            if (candidate.noRujukan.isEmpty()
                    || candidate.noRujukan.equals(safe(referralFromSep))) {
                continue;
            }
            if (!minDate.isEmpty() && !candidate.tglRujukan.isEmpty()
                    && candidate.tglRujukan.compareTo(minDate) < 0) {
                continue;
            }
            all.add(candidate);
            if (!currentPpk.isEmpty()
                    && (candidate.kodePerujuk.equalsIgnoreCase(currentPpk)
                    || candidate.noRujukan.toUpperCase(
                            java.util.Locale.ROOT).startsWith(
                                    currentPpk.toUpperCase(
                                            java.util.Locale.ROOT)))) {
                fromCurrentHospital.add(candidate);
            }
        }

        java.util.List<RecoveryReferralCandidate> candidates;
        if (!currentPpk.isEmpty()) {
            candidates = fromCurrentHospital;
            if (candidates.isEmpty()) {
                result.notices.add("Riwayat peserta ditemukan, tetapi tidak ada "
                        + "rujukan keluar yang berasal dari PPK RS ini. Masukkan "
                        + "No. RJK BPJS agar pencarian tetap pasti.");
                return null;
            }
        } else {
            candidates = all;
            if (candidates.size() > 1) {
                result.notices.add("Kode PPK RS belum tersedia dan terdapat "
                        + candidates.size() + " kandidat. Sistem tidak memilih "
                        + "otomatis; masukkan No. RJK BPJS yang tepat.");
                return null;
            }
        }
        if (candidates.isEmpty()) {
            result.notices.add("Tidak ada kandidat rujukan keluar yang dapat "
                    + "dipastikan dari riwayat peserta.");
            return null;
        }

        java.util.Collections.sort(candidates,
                new java.util.Comparator<RecoveryReferralCandidate>() {
            @Override
            public int compare(RecoveryReferralCandidate left,
                    RecoveryReferralCandidate right) {
                String leftKey = safe(left.tglRujukan) + safe(left.noRujukan);
                String rightKey = safe(right.tglRujukan) + safe(right.noRujukan);
                return rightKey.compareTo(leftKey);
            }
        });
        if (candidates.size() > 1) {
            result.notices.add("Ditemukan " + candidates.size()
                    + " kandidat berdasarkan SEP; sistem memilih rujukan terbaru "
                    + candidates.get(0).noRujukan
                    + ". Pastikan nomor pada pratinjau sudah benar.");
        } else {
            result.notices.add("No. RJK BPJS ditemukan melalui riwayat peserta SEP.");
        }
        return candidates.get(0);
    }

    private String currentRecoveryPpk() {
        try {
            java.lang.reflect.Method getter = koneksiDB.class.getMethod(
                    "KODEPPKBPJSSISRUTE");
            Object value = getter.invoke(null);
            if (value != null && !safe(value.toString()).isEmpty()) {
                return safe(value.toString());
            }
        } catch (Exception ignored) {
            // Instalasi lama dapat belum memiliki getter khusus SISRUTE.
        }
        try {
            return safe(akses.getkodeppkbpjs());
        } catch (Exception ignored) {
            return "";
        }
    }

    private void mergeRecoveryCandidate(ReferralRecoveryResult result,
            RecoveryReferralCandidate candidate) {
        if (candidate == null) return;
        result.noRujukanBpjs = firstRecoveryValue(
                candidate.noRujukan, result.noRujukanBpjs);
        result.verifiedBpjsNumber = !safe(candidate.noRujukan).isEmpty();
        result.tglRujukan = firstRecoveryValue(
                candidate.tglRujukan, result.tglRujukan);
        result.kodeDiagnosa = firstRecoveryValue(
                candidate.kodeDiagnosa, result.kodeDiagnosa);
        result.namaDiagnosa = firstRecoveryValue(
                candidate.namaDiagnosa, result.namaDiagnosa);
        result.kodePoli = firstRecoveryValue(
                candidate.kodePoli, result.kodePoli);
        result.namaPoli = firstRecoveryValue(
                candidate.namaPoli, result.namaPoli);
    }

    private boolean mergeSatuSehatRecoveryResult(
            ReferralRecoveryResult result, JsonNode response,
            String expectedIdentifier) {
        JsonNode serviceRequest = findServiceRequestRecoveryResource(
                response, expectedIdentifier);
        if (serviceRequest == null) return false;

        result.foundFromSatuSehat = true;
        result.serviceRequestId = firstRecoveryValue(
                serviceRequest.path("id").asText(),
                result.serviceRequestId);

        JsonNode identifiers = serviceRequest.path("identifier");
        if (identifiers.isArray()) {
            for (JsonNode identifier : identifiers) {
                String system = safe(identifier.path("system").asText())
                        .toLowerCase(java.util.Locale.ROOT);
                String value = safe(identifier.path("value").asText());
                if (system.contains("referral-number-satusehat")) {
                    result.noRujukanSatuSehat = firstRecoveryValue(
                            value, result.noRujukanSatuSehat);
                    if (!value.isEmpty()) {
                        result.verifiedSatuSehatNumber = true;
                    }
                } else if (system.contains("referral-number-pcare")
                        || system.contains("referral-number-bpjs")
                        || system.contains("referral-number-vclaim")) {
                    boolean valueIsSep = !value.isEmpty()
                            && (value.equalsIgnoreCase(safe(result.noSep))
                            || value.equalsIgnoreCase(safe(noSep)));
                    if (valueIsSep) {
                        result.noSep = firstRecoveryValue(
                                result.noSep, value);
                    } else if (!value.isEmpty()) {
                        if (!result.verifiedBpjsNumber) {
                            result.noRujukanBpjs = value;
                        } else if (!value.equalsIgnoreCase(
                                safe(result.noRujukanBpjs))) {
                            result.notices.add("Identifier BPJS pada ServiceRequest ("
                                    + value + ") berbeda dari hasil VClaim ("
                                    + result.noRujukanBpjs
                                    + "); nomor VClaim dipertahankan.");
                        }
                        result.verifiedBpjsNumber = true;
                    }
                } else if (system.contains("sep")) {
                    result.noSep = firstRecoveryValue(result.noSep, value);
                }
            }
        }

        result.idPasienSatuSehat = firstRecoveryValue(
                referenceIdRecovery(serviceRequest.path("subject")
                        .path("reference").asText(), "Patient"),
                result.idPasienSatuSehat);
        result.encounterReference = firstRecoveryValue(
                referenceIdRecovery(serviceRequest.path("encounter")
                        .path("reference").asText(), "Encounter"),
                result.encounterReference);

        JsonNode performer = serviceRequest.path("performer");
        if (performer.isArray() && performer.size() > 0) {
            JsonNode destination = performer.get(0);
            result.kdppkSatuSehatTujuan = firstRecoveryValue(
                    referenceIdRecovery(destination.path("reference").asText(),
                            "Organization"),
                    destination.path("identifier").path("value").asText(),
                    result.kdppkSatuSehatTujuan);
            result.namaFaskesTujuan = firstRecoveryValue(
                    destination.path("display").asText(),
                    result.namaFaskesTujuan);
        }

        JsonNode requester = serviceRequest.path("requester");
        String requesterReference = requester.path("reference").asText();
        String practitioner = referenceIdRecovery(
                requesterReference, "Practitioner");
        if (!practitioner.isEmpty()) {
            result.kdDokterSatuSehat = firstRecoveryValue(
                    practitioner, result.kdDokterSatuSehat);
        } else {
            result.kodeFaskesAsalSatuSehat = firstRecoveryValue(
                    referenceIdRecovery(requesterReference, "Organization"),
                    result.kodeFaskesAsalSatuSehat);
        }

        result.patientInstruction = firstRecoveryValue(
                serviceRequest.path("patientInstruction").asText(),
                result.patientInstruction);
        result.keteranganRujukan = firstRecoveryValue(
                firstArrayTextRecovery(serviceRequest.path("note"), "text"),
                serviceRequest.path("reasonCode").path(0).path("text").asText(),
                result.keteranganRujukan);
        result.tglRujukan = firstRecoveryValue(
                dateOnlyRecovery(serviceRequest.path("authoredOn").asText()),
                result.tglRujukan);
        result.tglRencanaKunjungan = firstRecoveryValue(
                dateOnlyRecovery(serviceRequest.path("occurrenceDateTime").asText()),
                dateOnlyRecovery(serviceRequest.path("occurrencePeriod")
                        .path("start").asText()),
                result.tglRencanaKunjungan);

        mergeDiagnosisFromServiceRequest(result, serviceRequest);
        mergeIncludedRecoveryResources(result, response);
        return true;
    }

    private JsonNode findServiceRequestRecoveryResource(JsonNode response,
            String expectedIdentifier) {
        if (response == null) return null;
        if ("ServiceRequest".equalsIgnoreCase(
                response.path("resourceType").asText())) {
            return safe(expectedIdentifier).isEmpty()
                    || serviceRequestHasIdentifier(response, expectedIdentifier)
                            ? response : null;
        }
        JsonNode entries = response.path("entry");
        if (!entries.isArray()) return null;

        for (JsonNode entry : entries) {
            JsonNode resource = entry.path("resource");
            if (!"ServiceRequest".equalsIgnoreCase(
                    resource.path("resourceType").asText())) continue;
            if (serviceRequestHasIdentifier(resource, expectedIdentifier)) {
                return resource;
            }
        }
        return null;
    }

    private boolean serviceRequestHasIdentifier(JsonNode resource,
            String expectedIdentifier) {
        if (safe(expectedIdentifier).isEmpty()) return true;
        for (JsonNode identifier : resource.path("identifier")) {
            if (safe(expectedIdentifier).equalsIgnoreCase(
                    safe(identifier.path("value").asText()))) return true;
        }
        return false;
    }

    private void mergeDiagnosisFromServiceRequest(
            ReferralRecoveryResult result, JsonNode serviceRequest) {
        JsonNode reasonCodes = serviceRequest.path("reasonCode");
        if (!reasonCodes.isArray()) return;
        for (JsonNode reason : reasonCodes) {
            for (JsonNode coding : reason.path("coding")) {
                String system = safe(coding.path("system").asText())
                        .toLowerCase(java.util.Locale.ROOT);
                if (system.contains("icd-10") || system.contains("icd10")) {
                    result.kodeDiagnosa = firstRecoveryValue(
                            coding.path("code").asText(),
                            result.kodeDiagnosa);
                    result.namaDiagnosa = firstRecoveryValue(
                            coding.path("display").asText(),
                            reason.path("text").asText(),
                            result.namaDiagnosa);
                    return;
                }
            }
        }
    }

    private void mergeIncludedRecoveryResources(
            ReferralRecoveryResult result, JsonNode response) {
        JsonNode entries = response.path("entry");
        if (!entries.isArray()) return;

        for (JsonNode entry : entries) {
            JsonNode resource = entry.path("resource");
            String resourceType = safe(resource.path("resourceType").asText());
            if ("Organization".equalsIgnoreCase(resourceType)) {
                mergeRecoveryOrganization(result, resource);
            } else if ("QuestionnaireResponse".equalsIgnoreCase(resourceType)) {
                collectRecoveryCriteriaRows(
                        resource.path("item"), result.criteriaRows);
            }
        }
    }

    private void enrichRecoveredDestinationOrganization(
            ReferralRecoveryResult result) {
        if (result == null || !result.foundFromSatuSehat
                || safe(result.kdppkSatuSehatTujuan).isEmpty()
                || (!safe(result.kodePpkTujuan).isEmpty()
                && !safe(result.namaFaskesTujuan).isEmpty())) {
            return;
        }
        try {
            JsonNode organization = callSatuSehatRecoveryGet(
                    "/Organization/" + encodeRecoveryPath(
                            result.kdppkSatuSehatTujuan));
            result.apiLogs.add(new RecoveryApiLog(
                    "Pemulihan - SATUSEHAT Detail Faskes Tujuan",
                    organization));
            mergeRecoveryOrganization(result, organization);
        } catch (Exception ex) {
            addRecoveryFailure(result,
                    "Pemulihan - SATUSEHAT Detail Faskes Tujuan", ex);
        }
    }

    private void mergeRecoveryOrganization(ReferralRecoveryResult result,
            JsonNode organization) {
        if (result == null || organization == null
                || !"Organization".equalsIgnoreCase(
                        organization.path("resourceType").asText())) {
            return;
        }
        String id = safe(organization.path("id").asText());
        if (!id.equalsIgnoreCase(
                safe(result.kdppkSatuSehatTujuan))) return;
        result.namaFaskesTujuan = firstRecoveryValue(
                organization.path("name").asText(),
                result.namaFaskesTujuan);
        result.kodePpkTujuan = firstRecoveryValue(
                findOrganizationPpkRecovery(organization),
                result.kodePpkTujuan);
    }

    private String findOrganizationPpkRecovery(JsonNode organization) {
        for (JsonNode identifier : organization.path("identifier")) {
            String system = safe(identifier.path("system").asText())
                    .toLowerCase(java.util.Locale.ROOT);
            String value = safe(identifier.path("value").asText());
            if (value.isEmpty()) continue;
            if (system.contains("bpjs") || system.contains("ppk")) {
                return value;
            }
        }
        // Jangan menebak kode PPK dari identifier organisasi umum karena
        // nilainya dapat berupa Organization ID SATUSEHAT.
        return "";
    }

    private void collectRecoveryCriteriaRows(JsonNode items,
            java.util.List<Object[]> output) {
        if (!items.isArray()) return;
        for (JsonNode item : items) {
            JsonNode answers = item.path("answer");
            if (answers.isArray() && answers.size() > 0) {
                JsonNode answer = answers.get(0);
                String type;
                String value;
                if (answer.has("valueBoolean")) {
                    type = "boolean";
                    value = answer.path("valueBoolean").asBoolean()
                            ? "YA" : "TIDAK";
                } else {
                    type = "text";
                    value = firstRecoveryValue(
                            answer.path("valueString").asText(),
                            answer.path("valueCoding").path("code").asText(),
                            answer.path("valueInteger").asText());
                }
                output.add(new Object[]{
                    safe(item.path("linkId").asText()),
                    safe(item.path("text").asText()),
                    type,
                    value
                });
            }
            collectRecoveryCriteriaRows(item.path("item"), output);
            for (JsonNode answer : answers) {
                collectRecoveryCriteriaRows(answer.path("item"), output);
            }
        }
    }

    private String referenceIdRecovery(String reference, String resourceType) {
        String value = safe(reference);
        String marker = safe(resourceType) + "/";
        int position = value.indexOf(marker);
        if (position < 0) return "";
        value = value.substring(position + marker.length());
        int slash = value.indexOf('/');
        int query = value.indexOf('?');
        int hash = value.indexOf('#');
        int end = value.length();
        if (slash >= 0) end = Math.min(end, slash);
        if (query >= 0) end = Math.min(end, query);
        if (hash >= 0) end = Math.min(end, hash);
        return safe(value.substring(0, end));
    }

    private String firstArrayTextRecovery(JsonNode array, String fieldName) {
        if (!array.isArray()) return "";
        for (JsonNode item : array) {
            String value = safe(item.path(fieldName).asText());
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private String dateOnlyRecovery(String dateTime) {
        String value = safe(dateTime);
        if (value.length() >= 10
                && value.charAt(4) == '-' && value.charAt(7) == '-') {
            return value.substring(0, 10);
        }
        return value;
    }

    private String normalizeJenisPelayananRecovery(String value) {
        String normalized = safe(value).toLowerCase(java.util.Locale.ROOT);
        if (normalized.startsWith("1") || normalized.contains("inap")) return "1";
        if (normalized.startsWith("2") || normalized.contains("jalan")) return "2";
        return safe(value);
    }

    private void normalizeRecoveryResult(ReferralRecoveryResult result) {
        if (!result.verifiedSatuSehatNumber
                && !safe(result.noRujukanSatuSehat).isEmpty()) {
            result.notices.add("No. RJK SatuSehat yang dimasukkan belum "
                    + "terverifikasi dan tidak akan disimpan.");
            result.noRujukanSatuSehat = "";
        }
        result.noSep = firstRecoveryValue(result.noSep, noSep);
        result.kodeFaskesAsalSatuSehat = firstRecoveryValue(
                result.kodeFaskesAsalSatuSehat, kodeFaskesSatuSehat);
        result.idPasienSatuSehat = firstRecoveryValue(
                result.idPasienSatuSehat, idPasienSatuSehat);
        result.kdDokterSatuSehat = firstRecoveryValue(
                result.kdDokterSatuSehat, kdDokterSatuSehat);
        result.encounterReference = firstRecoveryValue(
                result.encounterReference, encounterRef);
        result.kodeDiagnosa = firstRecoveryValue(
                result.kodeDiagnosa, kdPenyakitRujuk, kdPenyakit);
        result.namaDiagnosa = firstRecoveryValue(
                result.namaDiagnosa, nmPenyakitRujuk, nmPenyakit);
        result.kodePoli = firstRecoveryValue(
                result.kodePoli, kdPoliRujuk, kdPoliBpjs);
        result.namaPoli = firstRecoveryValue(
                result.namaPoli, nmPoliRujuk, nmPoli);
        result.jenisPelayanan = firstRecoveryValue(
                normalizeJenisPelayananRecovery(result.jenisPelayanan), "2");
        result.tipeRujukan = normalizeTipeRujukanRecovery(
                result.tipeRujukan);
        result.tglRencanaKunjungan = firstRecoveryValue(
                result.tglRencanaKunjungan, result.tglRujukan);
        result.patientInstruction = firstRecoveryValue(
                result.patientInstruction,
                safe(result.namaFaskesTujuan).isEmpty() ? ""
                        : "Rujukan ke " + result.namaFaskesTujuan);
        result.keteranganRujukan = firstRecoveryValue(
                result.keteranganRujukan, result.patientInstruction);
    }

    private String normalizeTipeRujukanRecovery(String value) {
        String normalized = safe(value).toLowerCase(java.util.Locale.ROOT);
        if (normalized.startsWith("1") || normalized.contains("partial")) {
            return "1. Partial";
        }
        if (normalized.startsWith("2") || normalized.contains("balik")) {
            return "2. Rujuk Balik";
        }
        return "0. Penuh";
    }

    private void appendRecoveryApiLogs(ReferralRecoveryResult result) {
        if (result == null) return;
        for (RecoveryApiLog log : result.apiLogs) {
            String formatted;
            try {
                formatted = log.response == null ? "{}"
                        : mapper.writerWithDefaultPrettyPrinter()
                                .writeValueAsString(log.response);
            } catch (Exception ex) {
                formatted = log.response == null
                        ? "{}" : log.response.toString();
            }
            storeApiResponse(log.source, formatted,
                    responseLooksError(log.response), log.time);
        }
    }

    private String validateRecoveredIdentity(ReferralRecoveryResult result) {
        if (result == null) return "Hasil pemulihan kosong.";
        if (!safe(noSep).isEmpty() && !safe(result.noSep).isEmpty()
                && !safe(noSep).equalsIgnoreCase(safe(result.noSep))) {
            return "No. SEP hasil pencarian (" + result.noSep
                    + ") tidak sama dengan SEP pada form (" + noSep + ").";
        }
        if (!safe(idPasienSatuSehat).isEmpty()
                && !safe(result.idPasienSatuSehat).isEmpty()
                && !safe(idPasienSatuSehat).equalsIgnoreCase(
                        safe(result.idPasienSatuSehat))) {
            return "IHS pasien pada ServiceRequest tidak sama dengan pasien "
                    + "yang sedang dibuka.";
        }

        if (!safe(result.noKartuPeserta).isEmpty() && !safe(noRm).isEmpty()) {
            String localCard = safe(Sequel.cariIsi(
                    "select no_peserta from pasien where no_rkm_medis=?",
                    noRm));
            if (!localCard.isEmpty()
                    && !localCard.equalsIgnoreCase(result.noKartuPeserta)) {
                return "Nomor kartu peserta BPJS hasil pencarian tidak sama "
                        + "dengan pasien yang sedang dibuka.";
            }
        }
        return "";
    }

    private String buildRecoveryPreview(ReferralRecoveryResult result) {
        if (result == null) return "Tidak ada data.";
        StringBuilder preview = new StringBuilder();
        preview.append("HASIL PEMULIHAN\n")
                .append("No. Rawat              : ").append(safe(noRawat)).append('\n')
                .append("No. SEP                : ").append(displayRecoveryValue(result.noSep)).append('\n')
                .append("No. RJK BPJS           : ").append(displayRecoveryValue(result.noRujukanBpjs)).append('\n')
                .append("Verifikasi RJK BPJS    : ")
                .append(result.verifiedBpjsNumber
                        ? "TERVERIFIKASI" : "BELUM TERVERIFIKASI").append('\n')
                .append("No. RJK SatuSehat      : ").append(displayRecoveryValue(result.noRujukanSatuSehat)).append('\n')
                .append("ServiceRequest ID      : ").append(displayRecoveryValue(result.serviceRequestId)).append('\n')
                .append("Pasien BPJS            : ").append(displayRecoveryValue(result.namaPasienBpjs)).append('\n')
                .append("Diagnosa               : ").append(displayRecoveryPair(result.kodeDiagnosa, result.namaDiagnosa)).append('\n')
                .append("Poli tujuan            : ").append(displayRecoveryPair(result.kodePoli, result.namaPoli)).append('\n')
                .append("Faskes tujuan          : ").append(displayRecoveryPair(result.kodePpkTujuan, result.namaFaskesTujuan)).append('\n')
                .append("Kode SS faskes tujuan  : ").append(displayRecoveryValue(result.kdppkSatuSehatTujuan)).append('\n')
                .append("Tanggal rujukan        : ").append(displayRecoveryValue(result.tglRujukan)).append('\n')
                .append("Tanggal rencana        : ").append(displayRecoveryValue(result.tglRencanaKunjungan)).append('\n')
                .append("Sumber                  : ")
                .append(recoverySourceSummary(result));

        java.util.List<String> missing = new java.util.ArrayList<>();
        if (safe(result.noRujukanSatuSehat).isEmpty()) missing.add("No. RJK SatuSehat");
        if (safe(result.serviceRequestId).isEmpty()) missing.add("ServiceRequest ID");
        if (safe(result.kdppkSatuSehatTujuan).isEmpty()) {
            missing.add("Kode SS faskes tujuan");
        }
        if (!missing.isEmpty()) {
            preview.append("\n\nDATA BELUM DITEMUKAN\n- ")
                    .append(String.join("\n- ", missing));
        }
        if (!result.notices.isEmpty()) {
            preview.append("\n\nCATATAN\n- ")
                    .append(String.join("\n- ", result.notices));
        }
        return preview.toString();
    }

    private String displayRecoveryValue(String value) {
        return safe(value).isEmpty() ? "(belum ditemukan)" : safe(value);
    }

    private String displayRecoveryPair(String code, String name) {
        String value = (safe(code) + " " + safe(name)).trim();
        return value.isEmpty() ? "(belum ditemukan)" : value;
    }

    private String recoverySourceSummary(ReferralRecoveryResult result) {
        java.util.List<String> sources = new java.util.ArrayList<>();
        if (result.foundFromLocal) sources.add("database lokal");
        if (result.foundFromBpjs) sources.add("BPJS VClaim");
        if (result.foundFromSatuSehat) sources.add("FHIR SATUSEHAT");
        return sources.isEmpty() ? "tidak ada data terverifikasi"
                : String.join(" + ", sources);
    }

    private boolean saveRecoveredReferral(ReferralRecoveryResult result) {
        if (result == null || safe(result.noRujukanBpjs).isEmpty()
                || !result.verifiedBpjsNumber) {
            showModernToast(this,
                    "No. RJK BPJS belum terverifikasi sehingga data belum dapat disimpan.",
                    ToastMessage.WARNING, 0);
            return false;
        }
        if (safe(noRawat).isEmpty() || safe(result.noSep).isEmpty()) {
            showModernToast(this,
                    "No. Rawat atau No. SEP belum lengkap.",
                    ToastMessage.ERROR, 0);
            return false;
        }

        setCursor(java.awt.Cursor.getPredefinedCursor(
                java.awt.Cursor.WAIT_CURSOR));
        setStatus("Menyimpan hasil pemulihan rujukan...", false);
        try {
            applyRecoveredReferralToForm(result);
            SisruteService.InsertRujukanRequest request =
                    buildRecoveredSnapshotRequest(result);
            saveFormSnapshot(request, result.noRujukanBpjs,
                    result.noRujukanSatuSehat, result.serviceRequestId);

            boolean legacySaved = upsertRecoveredLegacyData(request, result);
            noRujukanBPJS = safe(result.noRujukanBpjs);
            noRujukanSatusehat = safe(result.noRujukanSatuSehat);
            activeServiceRequestId = safe(result.serviceRequestId);
            referralPersisted = legacySaved;
            updateReferralActionState();

            if (legacySaved) {
                setStatus("Rujukan lama berhasil dipulihkan: "
                        + result.noRujukanBpjs, false);
            } else {
                setStatus("Snapshot rujukan pulih, tetapi tabel bridging lama "
                        + "perlu diperiksa.", true);
                showModernToast(this,
                        "Snapshot berhasil disimpan, tetapi sebagian tabel bridging "
                                + "lama belum dapat diperbarui. Periksa log database.",
                        ToastMessage.WARNING, 0);
            }
            return true;
        } catch (Exception ex) {
            System.out.println("Gagal menyimpan hasil pemulihan rujukan: " + ex);
            rememberApiException("Pemulihan - Simpan Lokal", ex);
            showModernToast(this,
                    "Data ditemukan tetapi gagal disimpan: "
                            + safe(ex.getMessage()),
                    ToastMessage.ERROR, 0);
            setStatus("Gagal menyimpan pemulihan: "
                    + safe(ex.getMessage()), true);
            return false;
        } finally {
            setCursor(java.awt.Cursor.getDefaultCursor());
        }
    }

    private void applyRecoveredReferralToForm(
            ReferralRecoveryResult result) {
        noSep = firstRecoveryValue(result.noSep, noSep);
        kodeFaskesSatuSehat = firstRecoveryValue(
                result.kodeFaskesAsalSatuSehat, kodeFaskesSatuSehat);
        idPasienSatuSehat = firstRecoveryValue(
                result.idPasienSatuSehat, idPasienSatuSehat);
        kdDokterSatuSehat = firstRecoveryValue(
                result.kdDokterSatuSehat, kdDokterSatuSehat);
        encounterRef = firstRecoveryValue(
                result.encounterReference, encounterRef);

        kdPenyakitRujuk = firstRecoveryValue(
                result.kodeDiagnosa, kdPenyakitRujuk);
        nmPenyakitRujuk = firstRecoveryValue(
                result.namaDiagnosa, nmPenyakitRujuk);
        kdPoliRujuk = firstRecoveryValue(result.kodePoli, kdPoliRujuk);
        nmPoliRujuk = firstRecoveryValue(result.namaPoli, nmPoliRujuk);

        selectedKdppkSatuSehatTujuan = safe(
                result.kdppkSatuSehatTujuan);
        selectedKdppkTujuan = safe(result.kodePpkTujuan);
        selectedNmppkTujuan = safe(result.namaFaskesTujuan);

        tNoSep.setText(noSep);
        tNoRujukanBpjs.setText(result.noRujukanBpjs);
        tNoRujukanSatuSehat.setText(result.noRujukanSatuSehat);
        tEncounter.setText(encounterRef);
        tIdPasienIhs.setText(idPasienSatuSehat);
        tIdDokterIhs.setText(kdDokterSatuSehat);
        tampilkanDiagnosaRujuk();
        tampilkanPoliRujuk();

        selectComboRecoveryValue(cbJnsPelayanan,
                normalizeJenisPelayananRecovery(result.jenisPelayanan));
        selectComboRecoveryValue(cbTipeRujukan,
                normalizeTipeRujukanRecovery(result.tipeRujukan));
        restoreSnapshotDate(dtTglRujukan, result.tglRujukan);
        restoreSnapshotDate(dtTglRencana, result.tglRencanaKunjungan);

        if (!safe(result.catatan).isEmpty()) {
            taCatatan.setText(result.catatan);
        }
        if (!safe(result.keteranganRujukan).isEmpty()) {
            taKeterangan.setText(result.keteranganRujukan);
        }

        if (!result.criteriaRows.isEmpty()) {
            modelKriteria.setRowCount(0);
            for (Object[] row : result.criteriaRows) {
                modelKriteria.addRow(row);
            }
        }
        applyRecoveredFacilityRow(result);
        bukaKartuHasilTersimpan();
        updateReferralActionState();
        javax.swing.SwingUtilities.invokeLater(() -> {
            adjustKriteriaQuestionColumnWidth();
            adjustKriteriaAnswerColumnWidth();
            adjustFaskesColumnWidths();
            updateDynamicTableHeights();
        });
    }

    private void selectComboRecoveryValue(javax.swing.JComboBox combo,
            String desiredValue) {
        if (combo == null || safe(desiredValue).isEmpty()) return;
        String desired = safe(desiredValue).toLowerCase(java.util.Locale.ROOT);
        for (int index = 0; index < combo.getItemCount(); index++) {
            Object item = combo.getItemAt(index);
            String text = item == null ? "" : item.toString().trim();
            if (text.toLowerCase(java.util.Locale.ROOT).equals(desired)
                    || text.startsWith(desired.substring(0, 1))) {
                combo.setSelectedIndex(index);
                return;
            }
        }
    }

    private void applyRecoveredFacilityRow(ReferralRecoveryResult result) {
        if (safe(result.kdppkSatuSehatTujuan).isEmpty()
                && safe(result.kodePpkTujuan).isEmpty()
                && safe(result.namaFaskesTujuan).isEmpty()) return;

        int selectedRow = -1;
        for (int row = 0; row < modelFaskes.getRowCount(); row++) {
            boolean sameSatuSehat = !safe(result.kdppkSatuSehatTujuan).isEmpty()
                    && safe(result.kdppkSatuSehatTujuan).equalsIgnoreCase(
                            tableValue(modelFaskes, row, 1));
            boolean samePpk = !safe(result.kodePpkTujuan).isEmpty()
                    && safe(result.kodePpkTujuan).equalsIgnoreCase(
                            tableValue(modelFaskes, row, 2));
            if (sameSatuSehat || samePpk) selectedRow = row;
            if (Boolean.TRUE.equals(modelFaskes.getValueAt(row, 0))) {
                modelFaskes.setValueAt(Boolean.FALSE, row, 0);
            }
        }

        if (selectedRow < 0) {
            modelFaskes.addRow(new Object[]{
                Boolean.FALSE,
                safe(result.kdppkSatuSehatTujuan),
                safe(result.kodePpkTujuan),
                safe(result.namaFaskesTujuan),
                "", "", "", "", "", "", "—"
            });
            selectedRow = modelFaskes.getRowCount() - 1;
        } else {
            if (!safe(result.kdppkSatuSehatTujuan).isEmpty()) {
                modelFaskes.setValueAt(result.kdppkSatuSehatTujuan,
                        selectedRow, 1);
            }
            if (!safe(result.kodePpkTujuan).isEmpty()) {
                modelFaskes.setValueAt(result.kodePpkTujuan, selectedRow, 2);
            }
            if (!safe(result.namaFaskesTujuan).isEmpty()) {
                modelFaskes.setValueAt(result.namaFaskesTujuan, selectedRow, 3);
            }
        }
        modelFaskes.setValueAt(Boolean.TRUE, selectedRow, 0);
        result.kdppkSatuSehatTujuan = firstRecoveryValue(
                result.kdppkSatuSehatTujuan,
                tableValue(modelFaskes, selectedRow, 1));
        result.kodePpkTujuan = firstRecoveryValue(
                result.kodePpkTujuan,
                tableValue(modelFaskes, selectedRow, 2));
        result.namaFaskesTujuan = firstRecoveryValue(
                result.namaFaskesTujuan,
                tableValue(modelFaskes, selectedRow, 3));
        selectedKdppkSatuSehatTujuan = result.kdppkSatuSehatTujuan;
        selectedKdppkTujuan = result.kodePpkTujuan;
        selectedNmppkTujuan = result.namaFaskesTujuan;
        int viewRow = tblFaskes.convertRowIndexToView(selectedRow);
        if (viewRow >= 0) tblFaskes.setRowSelectionInterval(viewRow, viewRow);
    }

    /** Melengkapi kode/nama tujuan dari daftar faskes yang sudah ada di form. */
    private void enrichRecoveryFromLoadedFaskes(
            ReferralRecoveryResult result) {
        if (result == null) return;
        for (int row = 0; row < modelFaskes.getRowCount(); row++) {
            boolean sameSatuSehat = !safe(result.kdppkSatuSehatTujuan).isEmpty()
                    && safe(result.kdppkSatuSehatTujuan).equalsIgnoreCase(
                            tableValue(modelFaskes, row, 1));
            boolean samePpk = !safe(result.kodePpkTujuan).isEmpty()
                    && safe(result.kodePpkTujuan).equalsIgnoreCase(
                            tableValue(modelFaskes, row, 2));
            if (!sameSatuSehat && !samePpk) continue;
            result.kdppkSatuSehatTujuan = firstRecoveryValue(
                    result.kdppkSatuSehatTujuan,
                    tableValue(modelFaskes, row, 1));
            result.kodePpkTujuan = firstRecoveryValue(
                    result.kodePpkTujuan,
                    tableValue(modelFaskes, row, 2));
            result.namaFaskesTujuan = firstRecoveryValue(
                    result.namaFaskesTujuan,
                    tableValue(modelFaskes, row, 3));
            return;
        }
    }

    private SisruteService.InsertRujukanRequest buildRecoveredSnapshotRequest(
            ReferralRecoveryResult result) {
        SisruteService.InsertRujukanRequest request =
                new SisruteService.InsertRujukanRequest();
        request.noSep = safe(result.noSep);
        request.tglRujukan = firstRecoveryValue(
                result.tglRujukan,
                tanggalIso(dtTglRujukan));
        request.tglRencanaKunjungan = firstRecoveryValue(
                result.tglRencanaKunjungan,
                tanggalIso(dtTglRencana),
                request.tglRujukan);
        request.ppkDirujuk = safe(result.kodePpkTujuan);
        request.jnsPelayanan = firstRecoveryValue(
                normalizeJenisPelayananRecovery(result.jenisPelayanan), "2");
        request.catatan = firstRecoveryValue(
                result.catatan, taCatatan.getText());
        request.diagRujukan = firstRecoveryValue(
                result.kodeDiagnosa, kdPenyakitRujuk);
        request.tipeRujukan = normalizeTipeRujukanRecovery(
                result.tipeRujukan).substring(0, 1);
        request.poliRujukan = firstRecoveryValue(
                result.kodePoli, kdPoliRujuk);
        request.user = user;
        request.kodeFaskesSatuSehat = firstRecoveryValue(
                result.kodeFaskesAsalSatuSehat, kodeFaskesSatuSehat);
        request.idPasienSatuSehat = firstRecoveryValue(
                result.idPasienSatuSehat, idPasienSatuSehat);
        request.kdppkSatuSehatTujuanRujukan =
                safe(result.kdppkSatuSehatTujuan);
        request.kdDokterSatuSehat = firstRecoveryValue(
                result.kdDokterSatuSehat, kdDokterSatuSehat);
        request.encounterReference = firstRecoveryValue(
                result.encounterReference, encounterRef);
        request.patientInstruction = firstRecoveryValue(
                result.patientInstruction,
                safe(result.namaFaskesTujuan).isEmpty() ? ""
                        : "Rujukan ke " + result.namaFaskesTujuan);
        request.kriteriaJsonItem = "[]";
        request.keteranganRujukan = firstRecoveryValue(
                result.keteranganRujukan, taKeterangan.getText(),
                request.patientInstruction);
        BPJSRujukanJejaringRalan.Wilayah provinsi = wilayahTerpilih();
        request.kodePropinsi = provinsi.kode;
        request.namaPropinsi = provinsi.nama;
        request.kodeKabupaten = kodeKabupatenRujukan();
        request.namaKabupaten = namaKabupatenRujukan();
        return request;
    }

    private boolean upsertRecoveredLegacyData(
            SisruteService.InsertRujukanRequest request,
            ReferralRecoveryResult result) {
        boolean success = true;
        String bpjsSql = "insert into bridging_rujukan_bpjs "
                + "(no_sep,tglRujukan,tglRencanaKunjungan,ppkDirujuk,"
                + "nm_ppkDirujuk,jnsPelayanan,catatan,diagRujukan,"
                + "nama_diagRujukan,tipeRujukan,poliRujukan,"
                + "nama_poliRujukan,no_rujukan,`user`) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "on duplicate key update no_sep=values(no_sep),"
                + "tglRujukan=values(tglRujukan),"
                + "tglRencanaKunjungan=values(tglRencanaKunjungan),"
                + "ppkDirujuk=values(ppkDirujuk),"
                + "nm_ppkDirujuk=values(nm_ppkDirujuk),"
                + "jnsPelayanan=values(jnsPelayanan),catatan=values(catatan),"
                + "diagRujukan=values(diagRujukan),"
                + "nama_diagRujukan=values(nama_diagRujukan),"
                + "tipeRujukan=values(tipeRujukan),"
                + "poliRujukan=values(poliRujukan),"
                + "nama_poliRujukan=values(nama_poliRujukan),"
                + "`user`=values(`user`)";
        try (PreparedStatement statement = koneksi.prepareStatement(bpjsSql)) {
            int index = 1;
            statement.setString(index++, request.noSep);
            statement.setString(index++, request.tglRujukan);
            statement.setString(index++, request.tglRencanaKunjungan);
            statement.setString(index++, request.ppkDirujuk);
            statement.setString(index++, safe(result.namaFaskesTujuan));
            statement.setString(index++, request.jnsPelayanan);
            statement.setString(index++, request.catatan);
            statement.setString(index++, request.diagRujukan);
            statement.setString(index++, firstRecoveryValue(
                    result.namaDiagnosa, nmPenyakitRujuk));
            statement.setString(index++, normalizeTipeRujukanRecovery(
                    result.tipeRujukan));
            statement.setString(index++, request.poliRujukan);
            statement.setString(index++, firstRecoveryValue(
                    result.namaPoli, nmPoliRujuk));
            statement.setString(index++, result.noRujukanBpjs);
            statement.setString(index, user);
            statement.executeUpdate();
        } catch (Exception ex) {
            success = false;
            System.out.println("Gagal upsert rujukan BPJS hasil pemulihan: " + ex);
        }

        if (!safe(result.noRujukanSatuSehat).isEmpty()) {
            String satuSehatSql = "insert into bridging_rujukan_satusehat "
                    + "(no_rujukan,no_rujukan_satusehat,service_request_id,"
                    + "kode_faskes_satusehat,id_pasien_satusehat,"
                    + "kdppk_satusehat_tujuan,nama_faskes_tujuan,"
                    + "kd_dokter_satusehat,encounter_reference,"
                    + "patient_instruction,keterangan_rujukan,kode_propinsi,"
                    + "nama_propinsi,kode_kabupaten,nama_kabupaten,"
                    + "kode_poli_rujuk) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                    + "on duplicate key update "
                    + "no_rujukan_satusehat=values(no_rujukan_satusehat),"
                    + "service_request_id=values(service_request_id),"
                    + "kode_faskes_satusehat=values(kode_faskes_satusehat),"
                    + "id_pasien_satusehat=values(id_pasien_satusehat),"
                    + "kdppk_satusehat_tujuan=values(kdppk_satusehat_tujuan),"
                    + "nama_faskes_tujuan=values(nama_faskes_tujuan),"
                    + "kd_dokter_satusehat=values(kd_dokter_satusehat),"
                    + "encounter_reference=values(encounter_reference),"
                    + "patient_instruction=values(patient_instruction),"
                    + "keterangan_rujukan=values(keterangan_rujukan),"
                    + "kode_propinsi=values(kode_propinsi),"
                    + "nama_propinsi=values(nama_propinsi),"
                    + "kode_kabupaten=values(kode_kabupaten),"
                    + "nama_kabupaten=values(nama_kabupaten),"
                    + "kode_poli_rujuk=values(kode_poli_rujuk)";
            try (PreparedStatement statement =
                    koneksi.prepareStatement(satuSehatSql)) {
                int index = 1;
                statement.setString(index++, result.noRujukanBpjs);
                statement.setString(index++, result.noRujukanSatuSehat);
                statement.setString(index++, result.serviceRequestId);
                statement.setString(index++, request.kodeFaskesSatuSehat);
                statement.setString(index++, request.idPasienSatuSehat);
                statement.setString(index++, request.kdppkSatuSehatTujuanRujukan);
                statement.setString(index++, safe(result.namaFaskesTujuan));
                statement.setString(index++, request.kdDokterSatuSehat);
                statement.setString(index++, request.encounterReference);
                statement.setString(index++, request.patientInstruction);
                statement.setString(index++, request.keteranganRujukan);
                statement.setString(index++, request.kodePropinsi);
                statement.setString(index++, request.namaPropinsi);
                statement.setString(index++, request.kodeKabupaten);
                statement.setString(index++, request.namaKabupaten);
                statement.setString(index, request.poliRujukan);
                statement.executeUpdate();
            } catch (Exception ex) {
                success = false;
                System.out.println("Gagal upsert rujukan SATUSEHAT hasil pemulihan: " + ex);
            }
        }
        return success;
    }

    // =================================================================
    //  ACTION 4: HAPUS RUJUKAN
    //  DELETE /Rujukan/Delete
    // =================================================================
    private void doHapusRujukan() {
        String noRujukan = findActiveReferralNumber();
        if (safe(noRujukan).isEmpty()) {
            showModernToast(this,
                    "Tidak ada rujukan tersimpan untuk SEP " + noSep + ".",
                    TOAST_INFO, 0);
            return;
        }

        SisruteService.InsertRujukanRequest deletePayload;
        try {
            deletePayload = BPJSDataRujukanTersimpan.untukHapus(koneksi, noRujukan, user);
        } catch (java.sql.SQLException ex) {
            showModernToast(this, safe(ex.getMessage()), ToastMessage.WARNING, 0);
            return;
        }
        if (!showDeleteReferralConfirmation(noRujukan)) return;

        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        setStatus("Menghapus rujukan...", false);
        try {
            JsonNode resp = sisrute.deleteRujukan(noRujukan, deletePayload);

            if (!SisruteService.isOk(resp)) {
                showModernToast(this,
                        "Gagal menghapus rujukan:\n"
                                + safe(SisruteService.getMessage(resp)),
                        ToastMessage.ERROR, 0);
                setStatus("Gagal: " + SisruteService.getMessage(resp), true);
                return;
            }

            // Data lokal baru dibersihkan setelah API memastikan penghapusan sukses.
            boolean localDeleted = deleteLocalReferralData(noRujukan);
            resetReferralAfterDelete();

            if (localDeleted) {
                showModernToast(this,
                        "Rujukan " + noRujukan + " berhasil dihapus. "
                                + "Silakan pilih faskes tujuan lain.",
                        ToastMessage.SUCCESS, 0);
                setStatus("Berhasil hapus rujukan " + noRujukan
                        + ". Pilih faskes lain untuk mengirim ulang.", false);
            } else {
                showModernToast(this,
                        "Rujukan berhasil dihapus dari BPJS/SATUSEHAT, tetapi "
                                + "sebagian pembersihan data lokal gagal. Periksa log DB.",
                        ToastMessage.WARNING, 0);
                setStatus("Rujukan terhapus dari API; pembersihan lokal perlu diperiksa.",
                        true);
            }

        } catch (Exception ex) {
            handleApiError(ex);
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
    }

    private String findActiveReferralNumber() {
        String number = safe(tNoRujukanBpjs.getText());
        if (!number.isEmpty()) return number;

        try (PreparedStatement statement = koneksi.prepareStatement(
                "SELECT no_rujukan_bpjs FROM " + SNAPSHOT_TABLE
                        + " WHERE no_rawat=? LIMIT 1")) {
            statement.setString(1, noRawat);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) number = safe(result.getString(1));
            }
        } catch (Exception ex) {
            System.out.println("Nomor rujukan tidak ditemukan di snapshot: " + ex);
        }

        if (number.isEmpty()) {
            number = safe(Sequel.cariIsi(
                    "select b.no_rujukan from bridging_rujukan_bpjs b "
                            + "where b.no_sep=? order by b.tglRujukan desc limit 1",
                    noSep));
        }
        return number;
    }

    private boolean deleteLocalReferralData(String noRujukan) {
        try (Connection database = koneksiDB.condbTransaksi()) {
            BPJSDataRujukanTersimpan.batalLokal(database, noRujukan, user, null, "");
            return true;
        } catch (java.sql.SQLException ex) {
            System.out.println("Gagal membersihkan data rujukan lokal: " + ex);
            return false;
        }
    }

    private void resetReferralAfterDelete() {
        if (tblKriteria != null && tblKriteria.isEditing()
                && tblKriteria.getCellEditor() != null) {
            tblKriteria.getCellEditor().cancelCellEditing();
        }
        if (tblFaskes != null && tblFaskes.isEditing()
                && tblFaskes.getCellEditor() != null) {
            tblFaskes.getCellEditor().cancelCellEditing();
        }

        tNoRujukanBpjs.setText("");
        tNoRujukanSatuSehat.setText("");
        noRujukanBPJS = "";
        noRujukanSatusehat = "";
        activeServiceRequestId = "";
        referralPersisted = false;

        restoringReferralSnapshot = true;
        syncingCriteriaAnswers = true;
        try {
            modelKriteria.setRowCount(0);
            modelFaskes.setRowCount(0);
            if (txtCariFaskesUi != null) txtCariFaskesUi.setText("");
            if (sorterFaskesUi != null) sorterFaskesUi.setRowFilter(null);
        } finally {
            syncingCriteriaAnswers = false;
            restoringReferralSnapshot = false;
        }
        kosongkanPendekatanRujukan();
        selectedKdppkSatuSehatTujuan = "";
        selectedKdppkTujuan = "";
        selectedNmppkTujuan = "";
        tblKriteria.clearSelection();
        tblFaskes.clearSelection();
        bukaKartuHasilTersimpan();
        idKriteriaRujukan = "";
        isiKelompokLayanan(0);
        updateDynamicTableHeights();
        updateReferralActionState();
    }

    /**
     * Dialog konfirmasi berlapis: tombol hapus baru aktif setelah pengguna
     * mengetik tepat empat karakter terakhir nomor rujukan.
     */
    private boolean showDeleteReferralConfirmation(final String noRujukan) {
        final javax.swing.JDialog dialog = new javax.swing.JDialog(this, true);
        final boolean[] confirmed = {false};
        final String token = noRujukan.length() <= 4
                ? noRujukan : noRujukan.substring(noRujukan.length() - 4);

        dialog.setUndecorated(true);
        dialog.setResizable(false);
        dialog.setTitle("Konfirmasi Hapus Rujukan");
        dialog.setDefaultCloseOperation(
                javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        configureRoundedPopupWindow(dialog, true);

        java.awt.Color page = new java.awt.Color(248, 250, 252);
        java.awt.Color line = new java.awt.Color(226, 232, 240);
        java.awt.Color danger = new java.awt.Color(220, 38, 38);

        javax.swing.JPanel root = new javax.swing.JPanel(
                new java.awt.BorderLayout());
        root.setBackground(page);
        root.setBorder(new RoundedPopupBorder(
                new java.awt.Color(203, 213, 225)));

        javax.swing.JPanel header = new javax.swing.JPanel(
                new java.awt.BorderLayout(12, 0));
        header.setBackground(java.awt.Color.WHITE);
        header.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, line),
                javax.swing.BorderFactory.createEmptyBorder(12, 20, 12, 12)));

        javax.swing.JPanel titleBox = new javax.swing.JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new javax.swing.BoxLayout(
                titleBox, javax.swing.BoxLayout.Y_AXIS));
        javax.swing.JLabel title = new javax.swing.JLabel("Hapus Rujukan Aktif");
        title.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 16));
        title.setForeground(new java.awt.Color(30, 41, 59));
        javax.swing.JLabel subtitle = new javax.swing.JLabel(
                "Tindakan ini juga menghapus seluruh snapshot form lokal.");
        subtitle.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 11));
        subtitle.setForeground(new java.awt.Color(100, 116, 139));
        titleBox.add(title);
        titleBox.add(javax.swing.Box.createVerticalStrut(3));
        titleBox.add(subtitle);

        javax.swing.JButton close = createFlatCloseButton();
        close.addActionListener(e -> dialog.dispose());
        header.add(titleBox, java.awt.BorderLayout.CENTER);
        header.add(close, java.awt.BorderLayout.EAST);

        javax.swing.JPanel body = new javax.swing.JPanel();
        body.setBackground(page);
        body.setLayout(new javax.swing.BoxLayout(body, javax.swing.BoxLayout.Y_AXIS));
        body.setBorder(javax.swing.BorderFactory.createEmptyBorder(18, 20, 18, 20));

        javax.swing.JPanel warning = new EncounterRoundedPanel(
                new java.awt.BorderLayout(12, 0),
                new java.awt.Color(254, 242, 242),
                new java.awt.Color(254, 202, 202), 10);
        warning.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        warning.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 82));
        warning.setPreferredSize(new java.awt.Dimension(100, 82));
        warning.setBorder(javax.swing.BorderFactory.createEmptyBorder(
                12, 14, 12, 14));
        javax.swing.JLabel warningIcon = new javax.swing.JLabel("!");
        warningIcon.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        warningIcon.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.BOLD, 18));
        warningIcon.setForeground(danger);
        warningIcon.setPreferredSize(new java.awt.Dimension(28, 28));
        javax.swing.JLabel warningText = new javax.swing.JLabel(
                "<html><b>Pastikan RS tujuan memang menolak rujukan.</b><br>"
                        + "Penghapusan API tidak dapat dibatalkan dari form ini.</html>");
        warningText.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 11));
        warningText.setForeground(new java.awt.Color(127, 29, 29));
        warning.add(warningIcon, java.awt.BorderLayout.WEST);
        warning.add(warningText, java.awt.BorderLayout.CENTER);
        body.add(warning);
        body.add(javax.swing.Box.createVerticalStrut(14));

        javax.swing.JLabel numberLabel = new javax.swing.JLabel(
                "No. RJK BPJS:  " + noRujukan);
        numberLabel.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 12));
        numberLabel.setForeground(new java.awt.Color(30, 41, 59));
        numberLabel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        body.add(numberLabel);
        body.add(javax.swing.Box.createVerticalStrut(5));

        javax.swing.JLabel destinationLabel = new javax.swing.JLabel(
                "Faskes tujuan:  " + (safe(selectedNmppkTujuan).isEmpty()
                        ? "-" : selectedNmppkTujuan));
        destinationLabel.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 11));
        destinationLabel.setForeground(new java.awt.Color(71, 85, 105));
        destinationLabel.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        body.add(destinationLabel);
        body.add(javax.swing.Box.createVerticalStrut(16));

        javax.swing.JLabel instruction = new javax.swing.JLabel(
                "Ketik 4 karakter terakhir nomor rujukan (" + token
                        + ") untuk mengaktifkan tombol hapus:");
        instruction.setFont(new java.awt.Font(
                "Segoe UI", java.awt.Font.PLAIN, 11));
        instruction.setForeground(new java.awt.Color(51, 65, 85));
        instruction.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        body.add(instruction);
        body.add(javax.swing.Box.createVerticalStrut(6));

        javax.swing.JTextField confirmation = new javax.swing.JTextField();
        confirmation.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 13));
        confirmation.setForeground(new java.awt.Color(30, 41, 59));
        confirmation.setBackground(java.awt.Color.WHITE);
        confirmation.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(
                        new java.awt.Color(203, 213, 225)),
                javax.swing.BorderFactory.createEmptyBorder(5, 9, 5, 9)));
        confirmation.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 32));
        confirmation.setPreferredSize(new java.awt.Dimension(100, 32));
        confirmation.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        body.add(confirmation);

        javax.swing.JPanel footer = new javax.swing.JPanel(
                new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 11));
        footer.setBackground(java.awt.Color.WHITE);
        footer.setBorder(javax.swing.BorderFactory.createMatteBorder(
                1, 0, 0, 0, line));

        javax.swing.JButton cancel = new EncounterActionButton("Batal", false);
        styleEncounterDialogButton(cancel, false);
        cancel.setPreferredSize(new java.awt.Dimension(96, 34));
        cancel.addActionListener(e -> dialog.dispose());

        javax.swing.JButton delete = new DangerActionButton("Hapus Rujukan");
        delete.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        delete.setFont(new java.awt.Font(
                "Segoe UI Semibold", java.awt.Font.PLAIN, 11));
        delete.setForeground(java.awt.Color.WHITE);
        delete.setBorder(javax.swing.BorderFactory.createEmptyBorder(
                6, 14, 6, 14));
        delete.setBorderPainted(false);
        delete.setContentAreaFilled(false);
        delete.setFocusPainted(false);
        delete.setOpaque(false);
        delete.setCursor(java.awt.Cursor.getPredefinedCursor(
                java.awt.Cursor.HAND_CURSOR));
        delete.setPreferredSize(new java.awt.Dimension(132, 34));
        delete.setEnabled(false);
        delete.addActionListener(e -> {
            confirmed[0] = true;
            dialog.dispose();
        });

        confirmation.getDocument().addDocumentListener(
                new javax.swing.event.DocumentListener() {
            private void validateToken() {
                delete.setEnabled(token.equalsIgnoreCase(
                        confirmation.getText().trim()));
            }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) {
                validateToken();
            }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) {
                validateToken();
            }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) {
                validateToken();
            }
        });

        footer.add(cancel);
        footer.add(delete);
        root.add(header, java.awt.BorderLayout.NORTH);
        root.add(body, java.awt.BorderLayout.CENTER);
        root.add(footer, java.awt.BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(delete);
        dialog.getRootPane().getInputMap(
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                        javax.swing.KeyStroke.getKeyStroke(
                                java.awt.event.KeyEvent.VK_ESCAPE, 0),
                        "cancel-delete-referral");
        dialog.getRootPane().getActionMap().put(
                "cancel-delete-referral", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dialog.dispose();
            }
        });

        installDialogDragSupport(header, dialog);
        dialog.setSize(570, 410);
        dialog.setLocationRelativeTo(this);
        javax.swing.SwingUtilities.invokeLater(
                confirmation::requestFocusInWindow);
        showModalDialogWithBlur(dialog);
        return confirmed[0];
    }

    // =================================================================
    //  HELPERS
    // =================================================================

    private boolean validateBeforeApi() {
        if (kosong(tNoSep,
        "Belum ada data SEP ")) return false;

        if (kosong(tNoRawat,
                "PILIH DULU DATA PASIEN.")) return false;

        if (kosong(tEncounter,
                "Encounter Satu Sehat belum ada untuk no_rawat ini. Silakan kirim Encounter dulu.")) return false;

        if (kosong(tIdPasienIhs,
                "IHS Pasien tidak ditemukan. Pastikan pasien sudah punya IHS di Satu Sehat.")) return false;

        if (kosong(tIdDokterIhs,
                "IHS Dokter tidak ditemukan. Pastikan dokter sudah punya IHS di Satu Sehat.")) return false;

        if (!diagnosaRujukDipilih()) {
            showDetailToast(this, "Data rujukan belum lengkap", "Pilih diagnosis dari daftar di bawah kolom nama.",
                    "Kolom · Diagnosis Rujuk", ToastMessage.WARNING, 0, null, null);
            tNmDiagnosaRujuk.requestFocusInWindow();
            return false;
        }

        if (!poliRujukDipilih()) {
            showDetailToast(this, "Data rujukan belum lengkap", "Pilih poli dari daftar di bawah kolom nama.",
                    "Kolom · Poli Rujuk", ToastMessage.WARNING, 0, null, null);
            tNmPoliRujuk.requestFocusInWindow();
            return false;
        }
        return validasiTanggal(dtTglRujukan, "Tanggal rujukan")
                && validasiTanggal(dtTglRencana, "Tanggal rencana");
    }
    private static final java.time.format.DateTimeFormatter FORMAT_TANGGAL_RUJUKAN =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    private static widget.Tanggal buatTanggalRujukan() {
        widget.Tanggal input = new widget.Tanggal();
        input.setLocale(java.util.Locale.forLanguageTag("id-ID"));
        input.setDisplayFormat("dd/MM/yyyy");
        input.setEditable(true);
        terapkanTanggal(input, java.time.LocalDate.now(java.time.ZoneId.of("Asia/Makassar")));
        javax.swing.JComponent editor = (javax.swing.JComponent) input.getEditor().getEditorComponent();
        editor.getInputMap().put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0), "tanggalRujukan");
        editor.getActionMap().put("tanggalRujukan", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                if (input.isPopupVisible()) input.actionPerformed(event);
                else if (!commitTanggal(input)) Toolkit.getDefaultToolkit().beep();
            }
        });
        return input;
    }

    private static String tanggalIso(widget.Tanggal input) {
        return input.getDate().toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();
    }

    private static void terapkanTanggal(widget.Tanggal input, java.time.LocalDate tanggal) {
        input.setDate(java.util.Date.from(tanggal.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
    }

    private static boolean commitTanggal(widget.Tanggal input) {
        try {
            java.time.LocalDate tanggal = java.time.LocalDate.parse(
                    String.valueOf(input.getEditor().getItem()).trim(), FORMAT_TANGGAL_RUJUKAN);
            if (tanggal.getYear() < 1 || tanggal.getYear() > 9999) return false;
            terapkanTanggal(input, tanggal);
            return true;
        } catch (java.time.format.DateTimeParseException ex) {
            return false;
        }
    }

    private boolean validasiTanggal(widget.Tanggal input, String label) {
        if (commitTanggal(input)) return true;
        showModernToast(this, label + " harus berupa tanggal yang valid (dd/MM/yyyy).",
                ToastMessage.WARNING, 0);
        input.getEditor().getEditorComponent().requestFocusInWindow();
        return false;
    }

// ganti validasi 
    
    private boolean kosong(JTextField field, String pesan) {
    if (field.getText().trim().isEmpty()) {
        showModernToast(
                this,
                pesan,
                ToastMessage.WARNING,
                0
        );
        field.requestFocus();
        return true;
    }
    return false;
}
    
    private void handleApiError(Exception ex) {
        handleApiError(ex, null, false);
    }

    private void handleApiError(Exception ex, String judul, boolean adaRespon) {
        System.out.println("API error: " + ex);
        ex.printStackTrace();
        String msg = ex.toString();
        String pesan = msg.contains("UnknownHostException")
                ? "Koneksi ke server BPJS Sisrute terputus." : "Error: " + msg;
        if (judul == null) {
            showModernToast(this, pesan, ToastMessage.ERROR, 0);
        } else {
            String detail = ex instanceof org.springframework.web.client.HttpStatusCodeException
                    ? "Status HTTP · " + ((org.springframework.web.client.HttpStatusCodeException) ex).getStatusCode().value()
                    : "";
            tampilkanGagalKirim(judul, pesan, detail, adaRespon);
        }
        setStatus("Error: " + msg, true);
    }

    private String safe(String s) {
        return s == null ? "" : s.trim();
    }

    private String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", " ")
                .replace("\r", " ");
    }

    /** Untuk standalone test. */
    public static void main(String[] args) {
        java.awt.EventQueue.invokeLater(() -> {
            BPJSRujukanSatuSehat dlg = new BPJSRujukanSatuSehat(new javax.swing.JFrame(), true);
            // Contoh data dummy untuk tes UI
            dlg.setDataSEP(
                    "1001R0120126V000010", "2026/03/03/000123", "000123", "Budi Santoso",
                    "I10", "Essential (primary) hypertension",
                    "INT", "Penyakit Dalam",
                    "DR001"
            );
            dlg.setVisible(true);
        });
    }
    
static void showIcd9SearchPopup(java.awt.Component anchor, int nomorKelompok,
        java.util.function.Consumer<String> onSelected) {
    showIcd9SearchPopup(anchor, kata -> fetchIcd9Kompetensi(nomorKelompok, kata), onSelected);
}

private static void showIcd9SearchPopup(java.awt.Component anchor,
        java.util.function.Function<String, List<Icd9Item>> cari, java.util.function.Consumer<String> onSelected) {
    List<Icd9Item> initialItems = cari.apply("");
    if (initialItems.isEmpty()) {
        showModernToast(anchor,
                "Tidak ada tindakan ICD-9 pada kelompok yang dipilih.",
                ToastMessage.WARNING, 0);
        return;
    }

    final Color lineColor = new Color(203, 213, 225);
    final Color textColor = new Color(30, 41, 59);

    JPopupMenu popup = new JPopupMenu();
    popup.setLightWeightPopupEnabled(false);
    popup.setBorder(BorderFactory.createLineBorder(lineColor));
    popup.setFocusable(true);

    JPanel content = new JPanel(new BorderLayout());
    content.setBackground(Color.WHITE);

    JTextField searchField = new JTextField();
    searchField.setFont(new Font("Segoe UI", Font.PLAIN, 11));
    searchField.setForeground(textColor);
    searchField.setBackground(Color.WHITE);
    searchField.setCaretColor(textColor);
    searchField.setToolTipText("Ketik kode atau nama tindakan ICD-9");
    searchField.setPreferredSize(new Dimension(10, 30));
    searchField.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(147, 197, 253)),
            BorderFactory.createEmptyBorder(4, 8, 4, 8)));

    JPanel searchPanel = new JPanel(new BorderLayout());
    searchPanel.setBackground(Color.WHITE);
    searchPanel.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
    searchPanel.add(searchField, BorderLayout.CENTER);
    content.add(searchPanel, BorderLayout.NORTH);

    DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Kode", "Tindakan Medis"}, 0) {
        @Override public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    JTable table = new JTable(model);
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
    table.setFont(new Font("Segoe UI", Font.PLAIN, 11));
    table.setRowHeight(28);
    table.setBackground(Color.WHITE);
    table.setForeground(textColor);
    table.setSelectionBackground(new Color(14, 116, 190));
    table.setSelectionForeground(Color.WHITE);
    table.setGridColor(new Color(226, 232, 240));
    table.setShowVerticalLines(false);
    table.setShowHorizontalLines(true);
    table.setIntercellSpacing(new Dimension(0, 1));
    table.setFillsViewportHeight(true);

    JTableHeader header = table.getTableHeader();
    header.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
    header.setBackground(new Color(239, 246, 255));
    header.setForeground(new Color(30, 64, 175));
    header.setPreferredSize(new Dimension(10, 28));
    header.setReorderingAllowed(false);

    DefaultTableCellRenderer headerRenderer = new DefaultTableCellRenderer();
    headerRenderer.setOpaque(true);
    headerRenderer.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
    headerRenderer.setBackground(new Color(239, 246, 255));
    headerRenderer.setForeground(new Color(30, 64, 175));
    headerRenderer.setHorizontalAlignment(SwingConstants.LEFT);
    headerRenderer.setBorder(BorderFactory.createEmptyBorder(0, 9, 0, 9));
    table.getColumnModel().getColumn(0).setHeaderRenderer(headerRenderer);
    table.getColumnModel().getColumn(1).setHeaderRenderer(headerRenderer);

    int codeWidth = table.getFontMetrics(table.getFont())
            .stringWidth("00000000") + 20;
    TableColumn codeColumn = table.getColumnModel().getColumn(0);
    codeColumn.setMinWidth(codeWidth);
    codeColumn.setPreferredWidth(codeWidth);
    codeColumn.setMaxWidth(codeWidth);

    JScrollPane scroll = new JScrollPane(table);
    scroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, lineColor));
    scroll.getViewport().setBackground(Color.WHITE);
    scroll.getVerticalScrollBar().setUnitIncrement(table.getRowHeight());
    content.add(scroll, BorderLayout.CENTER);

    List<Icd9Item> displayedItems = new ArrayList<>();
    java.util.function.Consumer<List<Icd9Item>> showItems = items -> {
        displayedItems.clear();
        displayedItems.addAll(items);
        model.setRowCount(0);
        for (Icd9Item item : displayedItems) {
            model.addRow(new Object[]{item.getCode(), item.getName()});
        }
        if (model.getRowCount() > 0) {
            table.setRowSelectionInterval(0, 0);
            table.scrollRectToVisible(table.getCellRect(0, 0, true));
        }
    };
    showItems.accept(initialItems);

    java.util.function.IntConsumer chooseRow = viewRow -> {
        if (viewRow < 0 || viewRow >= table.getRowCount()) return;
        int modelRow = table.convertRowIndexToModel(viewRow);
        String selectedCode = String.valueOf(model.getValueAt(modelRow, 0)).trim();
        if (selectedCode.isEmpty()) return;

        popup.setVisible(false);
        if (onSelected != null) onSelected.accept(selectedCode);
    };

    table.addMouseListener(new MouseAdapter() {
        @Override public void mouseClicked(MouseEvent e) {
            if (!SwingUtilities.isLeftMouseButton(e)) return;
            int viewRow = table.rowAtPoint(e.getPoint());
            if (viewRow < 0) return;
            table.setRowSelectionInterval(viewRow, viewRow);
            chooseRow.accept(viewRow);
        }
    });

    javax.swing.Action moveDown = new AbstractAction() {
        @Override public void actionPerformed(ActionEvent e) {
            int last = table.getRowCount() - 1;
            if (last < 0) return;
            int current = table.getSelectedRow();
            int target = current < 0 ? 0 : Math.min(last, current + 1);
            table.setRowSelectionInterval(target, target);
            table.scrollRectToVisible(table.getCellRect(target, 0, true));
        }
    };
    javax.swing.Action moveUp = new AbstractAction() {
        @Override public void actionPerformed(ActionEvent e) {
            if (table.getRowCount() == 0) return;
            int current = table.getSelectedRow();
            int target = current <= 0 ? 0 : current - 1;
            table.setRowSelectionInterval(target, target);
            table.scrollRectToVisible(table.getCellRect(target, 0, true));
        }
    };
    javax.swing.Action chooseCurrent = new AbstractAction() {
        @Override public void actionPerformed(ActionEvent e) {
            chooseRow.accept(table.getSelectedRow());
        }
    };
    javax.swing.Action closePopup = new AbstractAction() {
        @Override public void actionPerformed(ActionEvent e) {
            popup.setVisible(false);
        }
    };

    searchField.getInputMap(JComponent.WHEN_FOCUSED)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "icd9-next");
    searchField.getActionMap().put("icd9-next", moveDown);
    searchField.getInputMap(JComponent.WHEN_FOCUSED)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "icd9-previous");
    searchField.getActionMap().put("icd9-previous", moveUp);
    searchField.getInputMap(JComponent.WHEN_FOCUSED)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "icd9-choose");
    searchField.getActionMap().put("icd9-choose", chooseCurrent);
    searchField.getInputMap(JComponent.WHEN_FOCUSED)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "icd9-close");
    searchField.getActionMap().put("icd9-close", closePopup);

    table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "icd9-choose");
    table.getActionMap().put("icd9-choose", chooseCurrent);
    table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "icd9-close");
    table.getActionMap().put("icd9-close", closePopup);

    javax.swing.Timer searchTimer = new javax.swing.Timer(300, e -> {
        String keyword = searchField.getText().trim();
        List<Icd9Item> results = keyword.isEmpty()
                ? initialItems : cari.apply(keyword);
        showItems.accept(results);
    });
    searchTimer.setRepeats(false);
    searchField.getDocument().addDocumentListener(
            new javax.swing.event.DocumentListener() {
        private void changed() { searchTimer.restart(); }
        @Override public void insertUpdate(javax.swing.event.DocumentEvent e) {
            changed();
        }
        @Override public void removeUpdate(javax.swing.event.DocumentEvent e) {
            changed();
        }
        @Override public void changedUpdate(javax.swing.event.DocumentEvent e) {
            changed();
        }
    });
    popup.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
        @Override public void popupMenuWillBecomeVisible(
                javax.swing.event.PopupMenuEvent e) {}
        @Override public void popupMenuWillBecomeInvisible(
                javax.swing.event.PopupMenuEvent e) {
            searchTimer.stop();
        }
        @Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) {
            searchTimer.stop();
        }
    });

    int visibleRows = Math.max(4, Math.min(7, initialItems.size()));
    int popupHeight = 39 + header.getPreferredSize().height
            + (visibleRows * table.getRowHeight()) + 2;
    content.setPreferredSize(new Dimension(
            calculateIcd9PopupWidth(anchor), popupHeight));
    popup.add(content);
    popup.show(anchor, 0, anchor.getHeight() + 2);

    SwingUtilities.invokeLater(() -> {
        searchField.requestFocusInWindow();
        searchField.selectAll();
    });
}

private static int calculateIcd9PopupWidth(Component anchor) {
    int fallbackWidth = 520;
    if (anchor == null || !anchor.isShowing()) return fallbackWidth;

    try {
        Point anchorPoint = anchor.getLocationOnScreen();
        int rightEdge = anchorPoint.x + fallbackWidth;
        Window ownerWindow = SwingUtilities.getWindowAncestor(anchor);
        if (ownerWindow instanceof BPJSRujukanSatuSehat) {
            widget.InternalFrame criteriaCard =
                    ((BPJSRujukanSatuSehat) ownerWindow).frameKriteria;
            if (criteriaCard != null && criteriaCard.isShowing()) {
                Point cardPoint = criteriaCard.getLocationOnScreen();
                rightEdge = cardPoint.x + criteriaCard.getWidth() - 2;
            }
        }

        GraphicsConfiguration configuration = anchor.getGraphicsConfiguration();
        if (configuration != null) {
            Rectangle screenBounds = configuration.getBounds();
            Insets screenInsets = Toolkit.getDefaultToolkit()
                    .getScreenInsets(configuration);
            int screenRight = screenBounds.x + screenBounds.width
                    - screenInsets.right - 4;
            rightEdge = Math.min(rightEdge, screenRight);
        }
        return Math.max(340, rightEdge - anchorPoint.x);
    } catch (Exception ignored) {
        return fallbackWidth;
    }
}

  private static String showIcd9SearchDialog(java.awt.Component parent, String existingCodes) {
    List<Icd9Item> listFull = fetchIcd9List(null);
    if (listFull.isEmpty()) {
        showModernToast(parent,
                "Data ICD-9 kosong atau koneksi gagal.",
                ToastMessage.WARNING, 0);
        return null;
    }

    final Color pageColor = new Color(248, 250, 252);
    final Color lineColor = new Color(226, 232, 240);
    final Color textColor = new Color(30, 41, 59);
    final Color mutedColor = new Color(100, 116, 139);

    List<Icd9Item> listDisplay = new ArrayList<>(listFull);
    Set<String> existingSet = new LinkedHashSet<>();
    if (existingCodes != null && !existingCodes.trim().isEmpty()) {
        for (String code : existingCodes.split(";")) {
            String trimmed = code.trim();
            if (!trimmed.isEmpty()) existingSet.add(trimmed);
        }
    }

    JDialog dialog = new JDialog((Frame) null,
            "Pilih Tindakan Medis (ICD-9)", true);
    dialog.setUndecorated(true);
    configureRoundedPopupWindow(dialog, true);
    dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);

    JPanel root = new JPanel(new BorderLayout());
    root.setBackground(pageColor);
    root.setBorder(new RoundedPopupBorder(new Color(203, 213, 225)));
    dialog.setContentPane(root);

    JPanel popupHeader = new JPanel(new BorderLayout(12, 0));
    popupHeader.setBackground(Color.WHITE);
    popupHeader.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, lineColor),
            BorderFactory.createEmptyBorder(13, 17, 12, 10)));

    JPanel heading = new JPanel();
    heading.setOpaque(false);
    heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));

    JLabel popupTitle = new JLabel("Pilih Tindakan Medis (ICD-9)");
    popupTitle.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 15));
    popupTitle.setForeground(textColor);

    JLabel popupSubtitle = new JLabel(
            "Cari kode atau deskripsi, lalu pilih satu atau beberapa tindakan.");
    popupSubtitle.setFont(new Font("Segoe UI", Font.PLAIN, 11));
    popupSubtitle.setForeground(mutedColor);
    popupSubtitle.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
    heading.add(popupTitle);
    heading.add(popupSubtitle);

    JButton popupClose = new JButton("\u00d7");
    popupClose.setUI(new javax.swing.plaf.basic.BasicButtonUI());
    popupClose.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 18));
    popupClose.setForeground(mutedColor);
    popupClose.setBackground(Color.WHITE);
    popupClose.setPreferredSize(new Dimension(34, 30));
    popupClose.setMargin(new Insets(0, 0, 2, 0));
    popupClose.setFocusPainted(false);
    popupClose.setBorderPainted(false);
    popupClose.setContentAreaFilled(true);
    popupClose.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    popupClose.addActionListener(e -> dialog.dispose());

    popupHeader.add(heading, BorderLayout.CENTER);
    popupHeader.add(popupClose, BorderLayout.EAST);

    final Point[] popupPressedAt = {null};
    popupHeader.addMouseListener(new MouseAdapter() {
        @Override public void mousePressed(MouseEvent e) {
            popupPressedAt[0] = e.getPoint();
        }
    });
    popupHeader.addMouseMotionListener(new MouseMotionAdapter() {
        @Override public void mouseDragged(MouseEvent e) {
            if (popupPressedAt[0] != null) {
                Point screen = e.getLocationOnScreen();
                dialog.setLocation(
                        screen.x - popupPressedAt[0].x,
                        screen.y - popupPressedAt[0].y);
            }
        }
    });

    JLabel searchLabel = new JLabel("Cari kode atau deskripsi");
    searchLabel.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
    searchLabel.setForeground(new Color(51, 65, 85));

    JTextField txtCari = new JTextField();
    txtCari.setFont(new Font("Segoe UI", Font.PLAIN, 12));
    txtCari.setForeground(textColor);
    txtCari.setBackground(Color.WHITE);
    txtCari.setCaretColor(textColor);
    txtCari.setPreferredSize(new Dimension(10, 34));
    txtCari.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(203, 213, 225)),
            BorderFactory.createEmptyBorder(5, 10, 5, 10)));
    txtCari.setToolTipText("Masukkan kode atau nama tindakan ICD-9");

    JLabel resultCount = new JLabel(listFull.size() + " data");
    resultCount.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 10));
    resultCount.setForeground(new Color(30, 64, 175));
    resultCount.setOpaque(true);
    resultCount.setBackground(new Color(219, 234, 254));
    resultCount.setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));

    JPanel searchTitleRow = new JPanel(new BorderLayout());
    searchTitleRow.setOpaque(false);
    searchTitleRow.add(searchLabel, BorderLayout.WEST);
    searchTitleRow.add(resultCount, BorderLayout.EAST);

    JPanel searchPanel = new JPanel(new BorderLayout(0, 6));
    searchPanel.setBackground(pageColor);
    searchPanel.setBorder(BorderFactory.createEmptyBorder(11, 14, 10, 14));
    searchPanel.add(searchTitleRow, BorderLayout.NORTH);
    searchPanel.add(txtCari, BorderLayout.CENTER);

    JPanel northPanel = new JPanel(new BorderLayout());
    northPanel.setBackground(pageColor);
    northPanel.add(popupHeader, BorderLayout.NORTH);
    northPanel.add(searchPanel, BorderLayout.CENTER);
    root.add(northPanel, BorderLayout.NORTH);

    String[] columnNames = {"Kode", "Deskripsi Tindakan"};
    DefaultTableModel model = new DefaultTableModel(columnNames, 0) {
        @Override public boolean isCellEditable(int row, int col) { return false; }
    };
    JTable tableIcd9 = new JTable(model);
    tableIcd9.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
    tableIcd9.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
    tableIcd9.setFont(new Font("Segoe UI", Font.PLAIN, 11));
    tableIcd9.setRowHeight(30);
    tableIcd9.setBackground(Color.WHITE);
    tableIcd9.setForeground(textColor);
    tableIcd9.setSelectionBackground(new Color(219, 234, 254));
    tableIcd9.setSelectionForeground(new Color(30, 64, 175));
    tableIcd9.setGridColor(new Color(241, 245, 249));
    tableIcd9.setShowVerticalLines(false);
    tableIcd9.setShowHorizontalLines(true);
    tableIcd9.setIntercellSpacing(new Dimension(0, 1));

    JTableHeader tableHeader = tableIcd9.getTableHeader();
    tableHeader.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
    tableHeader.setBackground(new Color(241, 245, 249));
    tableHeader.setForeground(new Color(51, 65, 85));
    tableHeader.setPreferredSize(new Dimension(0, 32));
    tableHeader.setReorderingAllowed(false);

    DefaultTableCellRenderer headerRenderer = new DefaultTableCellRenderer();
    headerRenderer.setOpaque(true);
    headerRenderer.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
    headerRenderer.setBackground(new Color(241, 245, 249));
    headerRenderer.setForeground(new Color(51, 65, 85));
    headerRenderer.setHorizontalAlignment(SwingConstants.LEFT);
    headerRenderer.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
    for (int i = 0; i < tableIcd9.getColumnModel().getColumnCount(); i++) {
        tableIcd9.getColumnModel().getColumn(i).setHeaderRenderer(headerRenderer);
    }

    // Kolom kode tepat selebar textbox prosedur (fallback: delapan karakter).
    int codeWidth = parent != null && parent.getWidth() > 0
            ? parent.getWidth()
            : tableIcd9.getFontMetrics(tableIcd9.getFont())
                    .stringWidth("00000000") + 20;
    TableColumn codeColumn = tableIcd9.getColumnModel().getColumn(0);
    codeColumn.setMinWidth(codeWidth);
    codeColumn.setPreferredWidth(codeWidth);
    codeColumn.setMaxWidth(codeWidth);
    tableIcd9.getColumnModel().getColumn(1).setPreferredWidth(680);

    JScrollPane scroll = new JScrollPane(tableIcd9);
    scroll.setBorder(BorderFactory.createLineBorder(lineColor));
    scroll.getViewport().setBackground(Color.WHITE);
    scroll.getVerticalScrollBar().setUnitIncrement(16);

    JPanel tableCard = new JPanel(new BorderLayout());
    tableCard.setBackground(pageColor);
    // Tanpa padding horizontal: deskripsi mengisi sampai sisi kanan popup/card.
    tableCard.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
    tableCard.add(scroll, BorderLayout.CENTER);
    root.add(tableCard, BorderLayout.CENTER);

    JLabel selectedLabel = new JLabel("Kode tindakan terpilih");
    selectedLabel.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
    selectedLabel.setForeground(new Color(51, 65, 85));

    JLabel selectedHint = new JLabel("Pisahkan beberapa kode dengan tanda titik koma (;)");
    selectedHint.setFont(new Font("Segoe UI", Font.PLAIN, 10));
    selectedHint.setForeground(mutedColor);

    JPanel selectedTitle = new JPanel(new BorderLayout());
    selectedTitle.setOpaque(false);
    selectedTitle.add(selectedLabel, BorderLayout.WEST);
    selectedTitle.add(selectedHint, BorderLayout.EAST);

    JTextArea txtSelected = new JTextArea(2, 30);
    txtSelected.setText(existingCodes == null ? "" : existingCodes);
    txtSelected.setEditable(true);
    txtSelected.setLineWrap(true);
    txtSelected.setWrapStyleWord(true);
    txtSelected.setFont(new Font("Segoe UI", Font.PLAIN, 12));
    txtSelected.setForeground(textColor);
    txtSelected.setBackground(Color.WHITE);
    txtSelected.setCaretColor(textColor);
    txtSelected.setBorder(BorderFactory.createEmptyBorder(7, 9, 7, 9));

    JScrollPane selectedScroll = new JScrollPane(txtSelected);
    selectedScroll.setPreferredSize(new Dimension(10, 58));
    selectedScroll.setBorder(BorderFactory.createLineBorder(new Color(203, 213, 225)));

    JPanel selectedPanel = new JPanel(new BorderLayout(0, 6));
    selectedPanel.setBackground(pageColor);
    selectedPanel.add(selectedTitle, BorderLayout.NORTH);
    selectedPanel.add(selectedScroll, BorderLayout.CENTER);

    JButton btnPilih = new JButton("Gunakan Pilihan");
    JButton btnBatal = new JButton("Batal");
    styleIcd9PopupButton(btnPilih, true);
    styleIcd9PopupButton(btnBatal, false);

    JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
    btnPanel.setOpaque(false);
    btnPanel.add(btnBatal);
    btnPanel.add(btnPilih);

    JPanel bottomPanel = new JPanel(new BorderLayout(0, 10));
    bottomPanel.setBackground(pageColor);
    bottomPanel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, lineColor),
            BorderFactory.createEmptyBorder(10, 14, 12, 14)));
    bottomPanel.add(selectedPanel, BorderLayout.CENTER);
    bottomPanel.add(btnPanel, BorderLayout.SOUTH);
    root.add(bottomPanel, BorderLayout.SOUTH);

    tableIcd9.addMouseListener(new MouseAdapter() {
        @Override public void mouseClicked(MouseEvent e) {
            int viewRow = tableIcd9.rowAtPoint(e.getPoint());
            if (viewRow < 0) return;
            int row = tableIcd9.convertRowIndexToModel(viewRow);

            Icd9Item item = listDisplay.get(row);
            LinkedHashSet<String> selectedCodes = new LinkedHashSet<>();
            String current = txtSelected.getText().trim();
            if (!current.isEmpty()) {
                for (String code : current.split(";")) {
                    String trimmed = code.trim();
                    if (!trimmed.isEmpty()) selectedCodes.add(trimmed);
                }
            }
            selectedCodes.add(item.getCode());
            existingSet.clear();
            existingSet.addAll(selectedCodes);
            txtSelected.setText(String.join(";", selectedCodes));
        }
    });

    javax.swing.Timer searchTimer = new javax.swing.Timer(500, ev -> {
        String keyword = txtCari.getText().trim();
        List<Icd9Item> newList = fetchIcd9List(keyword.isEmpty() ? null : keyword);
        listDisplay.clear();
        listDisplay.addAll(newList);
        model.setRowCount(0);
        for (Icd9Item item : listDisplay) {
            model.addRow(new Object[]{item.getCode(), item.getName()});
        }
        resultCount.setText(listDisplay.size() + " data");
        tableIcd9.clearSelection();
        for (int i = 0; i < listDisplay.size(); i++) {
            if (existingSet.contains(listDisplay.get(i).getCode())) {
                tableIcd9.addRowSelectionInterval(i, i);
            }
        }
    });
    searchTimer.setRepeats(false);
    txtCari.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
        void onChange() { searchTimer.restart(); }
        @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { onChange(); }
        @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { onChange(); }
        @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { onChange(); }
    });

    final String[] result = {null};
    btnPilih.addActionListener(e -> {
        String hasil = txtSelected.getText().trim();
        if (hasil.isEmpty()) {
            showModernToast(parent, "Pilih minimal satu tindakan",
                    ToastMessage.WARNING, 0);
            return;
        }
        result[0] = hasil;
        dialog.dispose();
    });
    btnBatal.addActionListener(e -> dialog.dispose());

    for (Icd9Item item : listDisplay) {
        model.addRow(new Object[]{item.getCode(), item.getName()});
    }
    for (int i = 0; i < listDisplay.size(); i++) {
        if (existingSet.contains(listDisplay.get(i).getCode())) {
            tableIcd9.addRowSelectionInterval(i, i);
        }
    }

    dialog.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close-icd9-popup");
    dialog.getRootPane().getActionMap().put("close-icd9-popup",
            new AbstractAction() {
                @Override public void actionPerformed(ActionEvent e) {
                    dialog.dispose();
                }
            });

    java.awt.Window ownerWindow = parent == null
            ? null : SwingUtilities.getWindowAncestor(parent);
    dialog.setSize(880, 500);
    positionIcd9PopupBelowInput(dialog, parent, ownerWindow);
    SwingUtilities.invokeLater(() -> txtCari.requestFocusInWindow());

    if (ownerWindow instanceof BPJSRujukanSatuSehat) {
        ((BPJSRujukanSatuSehat) ownerWindow).showModalDialogWithBlur(dialog);
    } else {
        dialog.setVisible(true);
    }
    return result[0];
}

/**
 * Menambatkan popup ICD-9 tepat di bawah textbox prosedur. Lebar popup dimulai
 * dari sisi kiri textbox dan berakhir pada sisi kanan card Kriteria Rujukan.
 */
private static void positionIcd9PopupBelowInput(JDialog dialog,
        Component anchor, Window ownerWindow) {
    if (dialog == null) return;
    if (anchor == null || !anchor.isShowing()) {
        dialog.setLocationRelativeTo(ownerWindow);
        return;
    }

    Point anchorPoint;
    try {
        anchorPoint = anchor.getLocationOnScreen();
    } catch (IllegalComponentStateException ex) {
        dialog.setLocationRelativeTo(ownerWindow);
        return;
    }

    GraphicsConfiguration configuration = anchor.getGraphicsConfiguration();
    Rectangle usableBounds = configuration == null
            ? new Rectangle(Toolkit.getDefaultToolkit().getScreenSize())
            : new Rectangle(configuration.getBounds());
    if (configuration != null) {
        try {
            Insets screenInsets = Toolkit.getDefaultToolkit()
                    .getScreenInsets(configuration);
            usableBounds.x += screenInsets.left;
            usableBounds.y += screenInsets.top;
            usableBounds.width -= screenInsets.left + screenInsets.right;
            usableBounds.height -= screenInsets.top + screenInsets.bottom;
        } catch (Exception ignored) {
            // Bounds monitor tetap cukup aman bila desktop tidak memberi inset.
        }
    }

    int cardRight = anchorPoint.x + dialog.getWidth();
    if (ownerWindow instanceof BPJSRujukanSatuSehat) {
        widget.InternalFrame criteriaCard =
                ((BPJSRujukanSatuSehat) ownerWindow).frameKriteria;
        if (criteriaCard != null && criteriaCard.isShowing()) {
            try {
                Point cardPoint = criteriaCard.getLocationOnScreen();
                cardRight = cardPoint.x + criteriaCard.getWidth();
            } catch (IllegalComponentStateException ignored) {
                // Gunakan lebar default dialog bila posisi card belum tersedia.
            }
        }
    }

    int screenRight = usableBounds.x + usableBounds.width - 4;
    int screenBottom = usableBounds.y + usableBounds.height - 4;
    int x = Math.max(usableBounds.x + 4, anchorPoint.x);
    int popupRight = Math.min(screenRight, cardRight);
    int width = popupRight - x;
    if (width < 320) {
        width = Math.min(440, screenRight - x);
    }
    width = Math.max(260, width);

    int y = anchorPoint.y + anchor.getHeight() + 3;
    int availableBelow = screenBottom - y;
    int height;
    if (availableBelow >= 280) {
        height = Math.min(500, availableBelow);
    } else {
        // Fallback hanya saat ruang di bawah benar-benar tidak mencukupi.
        height = Math.min(500, Math.max(280,
                anchorPoint.y - usableBounds.y - 7));
        y = Math.max(usableBounds.y + 4, anchorPoint.y - height - 3);
    }

    dialog.setSize(width, height);
    dialog.setLocation(x, y);
}

private static void styleIcd9PopupButton(JButton button, boolean primary) {
    button.setUI(new javax.swing.plaf.basic.BasicButtonUI());
    button.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
    int width = Math.max(92,
            button.getFontMetrics(button.getFont()).stringWidth(button.getText()) + 30);
    button.setPreferredSize(new Dimension(width, 31));
    button.setFocusPainted(false);
    button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    button.setForeground(primary ? Color.WHITE : new Color(51, 65, 85));
    button.setBackground(primary ? new Color(37, 99, 235) : Color.WHITE);
    button.setBorder(primary
            ? BorderFactory.createEmptyBorder(5, 13, 5, 13)
            : BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(203, 213, 225)),
                    BorderFactory.createEmptyBorder(4, 12, 4, 12)));
    button.setBorderPainted(true);
    button.setContentAreaFilled(true);
    button.setOpaque(true);
}

// Contoh class sederhana
private static class Icd9Item {
    private String code;
    private String name;

    public Icd9Item() {}
    // getter & setter
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}


  
       

private static List<Icd9Item> daftarIcd9(Map<String, BPJSReferensiRujukanKompetensi.Referensi> katalog,
        String kata) {
    List<Icd9Item> hasil = new ArrayList<>();
    String kode = BPJSReferensiRujukanKompetensi.normalisasiProsedur(kata);
    String nama = kata.toLowerCase(Locale.ROOT);
    for (Map.Entry<String, BPJSReferensiRujukanKompetensi.Referensi> item : katalog.entrySet()) {
        BPJSReferensiRujukanKompetensi.Referensi tindakan = item.getValue();
        if (!item.getKey().startsWith(kode) && !tindakan.nama.toLowerCase(Locale.ROOT).contains(nama)) continue;
        Icd9Item baris = new Icd9Item();
        baris.setCode(tindakan.kode);
        baris.setName(tindakan.nama);
        hasil.add(baris);
    }
    return hasil;
}

private static List<Icd9Item> fetchIcd9Kompetensi(int nomorKelompok, String keyword) {
    List<Icd9Item> hasil = new ArrayList<>();
    try {
        for (java.util.Map.Entry<String, String> tindakan : RujukanKompetensiIcd9.cari(nomorKelompok, keyword)) {
            Icd9Item item = new Icd9Item();
            item.setCode(tindakan.getKey());
            item.setName(tindakan.getValue());
            hasil.add(item);
        }
    } catch (java.io.IOException ex) {
        showModernToast(null, ex.getMessage(), ToastMessage.ERROR, 0);
    }
    return hasil;
}

private static List<Icd9Item> fetchIcd9List(String keyword) {
    List<Icd9Item> result = new ArrayList<>();
    String sql;
    if (keyword == null || keyword.trim().isEmpty()) {
        sql = "SELECT kode, deskripsi_panjang, deskripsi_pendek "
                + "FROM icd9 ORDER BY kode LIMIT 200";
    } else {
        // Pencarian dengan LIKE (case-insensitive, cari di kode atau deskripsi)
        sql = "SELECT kode, deskripsi_panjang, deskripsi_pendek FROM icd9 " +
              "WHERE kode LIKE ? OR deskripsi_panjang LIKE ? OR deskripsi_pendek LIKE ? " +
              "ORDER BY kode LIMIT 200";
    }

    Connection koneksi = null;
    PreparedStatement ps = null;
    ResultSet rs = null;

    try {
        koneksi = koneksiDB.condb();
        ps = koneksi.prepareStatement(sql);
        if (keyword != null && !keyword.trim().isEmpty()) {
            String like = "%" + keyword.trim() + "%";
            ps.setString(1, like);
            ps.setString(2, like);
            ps.setString(3, like);
        }
        rs = ps.executeQuery();

        while (rs.next()) {
            Icd9Item item = new Icd9Item();
            item.setCode(rs.getString("kode"));
            String name = rs.getString("deskripsi_panjang");
            if (name == null || name.trim().isEmpty()) {
                name = rs.getString("deskripsi_pendek");
            }
            item.setName(name != null ? name : "");
            result.add(item);
        }
    } catch (Exception e) {
        System.out.println("Gagal load data ICD-9: " + e);
        e.printStackTrace();        
        
        
        showModernToast(null,
                "Gagal mengambil data ICD-9: "
                        + (e.getMessage() == null ? "" : e.getMessage().trim()),
                ToastMessage.ERROR, 0);
    } finally {
        try { if (rs != null) rs.close(); } catch (Exception e) {}
        try { if (ps != null) ps.close(); } catch (Exception e) {}
        //try { if (koneksi != null) koneksi.close(); } catch (Exception e) {}
    }
    return result;
}
    
    // Variables declaration - do not modify//GEN-BEGIN:variables
    private widget.Button BtnPrint;
    private widget.Button btnBuatEncounter;
    private widget.Button btnCariFaskes;
    private widget.Button btnHapus;
    private widget.Button btnKirim;
    private widget.Button btnPilihDiagnosa;
    private widget.Button btnPilihPoli;
    private widget.Button btnResponApi;
    private widget.Button btnTutup;
    private widget.ComboBox cbJnsPelayanan;
    private widget.ComboBox cbProvinsi;
    private widget.ComboBox cbTipeRujukan;
    private widget.Tanggal dtTglRencana;
    private widget.Tanggal dtTglRujukan;
    private widget.InternalFrame frameFaskes;
    private widget.InternalFrame frameKriteria;
    private widget.InternalFrame frameMain;
    private widget.Label lblCatatan;
    private widget.Label lblDiag;
    private widget.Label lblEncounter;
    private widget.Label lblIhsDokter;
    private widget.Label lblIhsPasien;
    private widget.Label lblJnsPelayanan;
    private widget.Label lblKet;
    private widget.Label lblKet1;
    private widget.Label lblNoRawat;
    private widget.Label lblNoSep;
    private widget.Label lblNoSep1;
    private widget.Label lblNoSep2;
    private widget.Label lblPasien;
    private widget.Label lblPoli;
    private widget.Label lblProvinsi;
    private widget.Label lblStatus;
    private widget.Label lblTglRencana;
    private widget.Label lblTglRujukan;
    private widget.Label lblTipeRujukan;
    private widget.PanelBiasa panelData;
    private widget.PanelBiasa panelTengah;
    private widget.PanelBiasa panelTombol;
    private widget.ScrollPane scrollCatatan;
    private widget.ScrollPane scrollFaskes;
    private widget.ScrollPane scrollKeterangan;
    private widget.ScrollPane scrollKeterangan1;
    private widget.ScrollPane scrollKriteria;
    private widget.TextBox tEncounter;
    private widget.TextBox tIdDokterIhs;
    private widget.TextBox tIdPasienIhs;
    private widget.TextBox tKdDiagnosaRujuk;
    private widget.TextBox tKdPoliRujuk;
    private widget.TextBox tNmDiagnosaRujuk;
    private widget.TextBox tNmPoliRujuk;
    private widget.TextBox tNoRawat;
    private widget.TextBox tNoRujukanBpjs;
    private widget.TextBox tNoRujukanSatuSehat;
    private widget.TextBox tNoSep;
    private widget.TextBox tPasien;
    private widget.TextArea tStatus;
    private widget.TextArea taCatatan;
    private widget.TextArea taKeterangan;
    private widget.Table tblFaskes;
    private widget.Table tblKriteria;
    // End of variables declaration//GEN-END:variables

}

