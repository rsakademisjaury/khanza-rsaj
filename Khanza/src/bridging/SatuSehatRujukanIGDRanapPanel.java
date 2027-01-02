package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import fungsi.akses;
import fungsi.sekuel;
import fungsi.validasi;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.JTextComponent;
import net.sf.jasperreports.engine.JasperCompileManager;

/** UI Tahap II: draf lokal + workflow SATUSEHAT Rujukan IGD/Rawat Inap.
 *  Pengiriman workflow melalui SatuSehatRujukanIGDRanapApi. */
public final class SatuSehatRujukanIGDRanapPanel extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final Color INK = new Color(26,43,59), MUTED = new Color(78,97,115);
    private static final Color BLUE = new Color(23,91,153), BG = new Color(242,246,250);
    private static final Color LINE = new Color(224,232,241), LIGHT = new Color(234,242,251);
    private static final Color GREEN = new Color(26,111,79), AMBER = new Color(142,86,16);
    private static final Color INPUT_DISABLED = new Color(241,245,249);
    private static final int INPUT_ARC = 20;
    static final int TINGGI_INPUT = 42;
    static final Color FIELD = new Color(248,250,252), FIELD_LINE = new Color(216,226,235);
    static final String UI_FONT = "Segoe UI";
    private static final String UI_FONT_SEMIBOLD = "Segoe UI Semibold";
    private static final Font SEGOE_SEMIBOLD = new Font(UI_FONT_SEMIBOLD, Font.PLAIN, 15);
    private static final boolean SEMIBOLD_TERSEDIA =
            UI_FONT_SEMIBOLD.equalsIgnoreCase(SEGOE_SEMIBOLD.getFontName(Locale.ROOT))
            || UI_FONT_SEMIBOLD.equalsIgnoreCase(SEGOE_SEMIBOLD.getFamily(Locale.ROOT))
            || "SegoeUI-Semibold".equalsIgnoreCase(SEGOE_SEMIBOLD.getPSName());
    private static final Font BODY = new Font(UI_FONT,Font.PLAIN,14), SMALL = new Font(UI_FONT,Font.PLAIN,13);
    private static final Font STRONG = fontSemibold(15f);

    static Font fontSemibold(float ukuran) {
        if (SEMIBOLD_TERSEDIA) return SEGOE_SEMIBOLD.deriveFont(ukuran);
        return new Font(UI_FONT, Font.BOLD, 15).deriveFont(ukuran);
    }

    private static final String DEFAULT_PROVINCE_CODE = "73";
    private static final String DEFAULT_PROVINCE_DISPLAY = "Sulawesi Selatan";
    private static final String DEFAULT_CITY_CODE = "7371";
    private static final String DEFAULT_CITY_DISPLAY = "Kota Makassar";
    private static final String ADMIN_AREA_SYSTEM = "http://sys-ids.kemkes.go.id/administrative-area";
    private static final String DEFAULT_SERVICE_GROUP_SYSTEM = "http://terminology.kemkes.go.id";
    private static final String[][] TRANSPORT_OPTIONS = {
        {"", "(tidak ada)"}, {"49122002", "Ambulance (umum)"}, {"1285128001", "Ambulans Gawat Darurat"},
        {"465341007", "Ambulance Transport (PSC)"}, {"71783008", "Mobil"}, {"90748009", "Motor"}, {"74964007", "Lain-lain"}
    };
    private final SatuSehatRujukanIGDRanapRepository repository;
    private final boolean preview;
    private final Map<String,JTextComponent> fields = new LinkedHashMap<String,JTextComponent>();
    private final Map<String,JLabel> clinicalValues = new LinkedHashMap<String,JLabel>();
    private final Map<String,String> clinicalCaptions = new LinkedHashMap<String,String>();
    private final Map<String,String> criteriaGroupId = new LinkedHashMap<String,String>();
    private final Map<String,String> criteriaGroupText = new LinkedHashMap<String,String>();
    private final JButton[] stages = new JButton[4];
    private final List<JButton> copies = new ArrayList<JButton>();
    private final JLabel name = label("Pilih kunjungan pasien",STRONG,INK);
    private final JLabel rm = label("No. RM  -",BODY,MUTED), rawat = label("No. Rawat  -",BODY,MUTED);
    private final JLabel sep = label("No. SEP  -",SMALL,MUTED);
    private final JLabel title = label("Rujukan Keluar",fontSemibold(32f),INK);
    private final JLabel badge = pill("IGD",LIGHT,BLUE);
    private final JButton saveStatus = tombolStatusDraf();
    private final Timer simpanDrafJeda = new Timer(1100, e -> simpanDrafOtomatis());
    private SatuSehatRujukanIGDRanapDraft baselineDraf;
    private final Map<SatuSehatRujukanIGDRanapDraft.Jenis,SatuSehatRujukanIGDRanapDraft> drafDalamSesi =
            new java.util.EnumMap<>(SatuSehatRujukanIGDRanapDraft.Jenis.class);
    private boolean menyimpanDraf, drafGagalSimpan;
    private long revisiDraf;
    private Runnable simpanSetelahAktif;
    private final JLabel footerStatus = label("Muat kunjungan untuk mulai mengisi draf.",SMALL,MUTED);
    private final JLabel doctorLabel = label("Dokter pengirim",SMALL,MUTED);
    private final JLabel practitionerIhsLabel = label("IHS Dokter IGD",SMALL,MUTED);
    private final JTextArea sources = readOnly(5);
    private final JLabel ihsValue = label("IHS pasien: —",SMALL,MUTED);
    private final JLabel encounterValue = label("Encounter: —",SMALL,MUTED);
    private final JLabel clinicalSource = label("Pilih kunjungan untuk melihat data yang tersedia.",SMALL,MUTED);
    private final JLabel diagnosisMappingInfo = label("Mapping diagnosis: —",SMALL,MUTED);
    private final JLabel loadingNote = label("",SMALL,AMBER);
    private final JPanel loadingNotes = new JPanel(new BorderLayout(8,0));
    private final JButton clinicalDetails = button("Lihat data klinis",Color.WHITE,BLUE);
    private final JButton refreshData = button("Refresh Data",Color.WHITE,BLUE);
    private final JButton chooseDiagnosis = button("",Color.WHITE,BLUE);
    private final JButton chooseSpeciality = button("",Color.WHITE,BLUE);
    private final JButton openEncounter = button("Buat Encounter",Color.WHITE,BLUE);
    private final JButton createCondition = button("Cari Condition",Color.WHITE,BLUE);
    private final JButton findCandidate = button("Cari Rumah Sakit",Color.WHITE,BLUE);
    private final PlaceholderTextField candidateSearchField = new PlaceholderTextField("Cari rs kandidat disini");
    private javax.swing.table.TableRowSorter<DefaultTableModel> candidateSorter;
    private final JComboBox<SatuSehatRujukanKompetensiData.Kelompok> kelompokLayanan = new JComboBox<>();
    private JPanel kelompokPilihan, kelompokManual;
    private boolean memuatKelompokLayanan;
    private enum Pendekatan {
        PILIH("Pilih kriteria…"), DIAGNOSIS("Upaya Diagnosis"),
        TINDAKAN("Tindakan Medis"), TERAPI("Terapi");

        private final String label;

        Pendekatan(String label) { this.label = label; }

        @Override public String toString() { return label; }

        static Pendekatan dariDraf(String nilai) {
            for (Pendekatan pilihan : values()) {
                if (pilihan.name().equals(nilai)) return pilihan;
            }
            return PILIH;
        }
    }
    private final JComboBox<Pendekatan> pendekatanRujukan = new JComboBox<>(Pendekatan.values());
    private static final int KOLOM_NAMA_KAMAR = 9, KOLOM_METADATA_KANDIDAT = 10;
    private final JPanel aksiKandidat = new JPanel(new BorderLayout(6, 0));
    private JComponent pengaturKolomKandidat;
    private boolean tampilkanKolomKamar;
    private final JComboBox<String> transportCombo = new JComboBox<String>();
    private final JButton exit = button("Keluar",Color.WHITE,MUTED);
    private final JButton buatDrafKondisi = button("Buatkan draf otomatis", new Color(232, 235, 252), new Color(72, 56, 146));
    private final JPanel toastPanel = new JPanel(new BorderLayout(12,0));
    private final JTextArea toastText = readOnly(1);
    private final Timer toastTimer = new Timer(5000,e -> hideToast());
    private final JPanel pages = new JPanel(new CardLayout());
    private final JPanel layouts = new JPanel(new CardLayout());
    private final JPanel[] halamanLama = new JPanel[4];
    private final JScrollPane[] gulirLama = new JScrollPane[4];
    private final JComboBox<String> jenisRujukanIgd = new JComboBox<>(
            new String[]{"Rujukan Gawat Darurat", "Rujukan Rawat Inap"});
    private boolean memilihJenisIgd, sinkronJenisIgd;
    private JPanel identitasSatusehat, kartuDiagnosis, kartuKebutuhan, aksiKlinis, gridDiagnosis;
    private JPanel alasanIgd, keluhanIgd;
    private JPanel kolomDokterKlinis, kolomAsalKlinis, kolomKodeKelompok, kartuRingkasHeader;
    private final JComboBox<String> jaminanIgd = new JComboBox<>(new String[]{"Umum", "JKN", "Asuransi Lain"});
    private final JComboBox<String> modaIgd = new JComboBox<>(new String[]{"Non Ambulans", "Ambulans"});
    private String modaLamaIgd = "";
    private final SatuSehatRujukanIgdVital vitalIgd = new SatuSehatRujukanIgdVital(this::perubahanIsianIgd);
    private final JTextArea alamatPasienIgd = readOnly(2);
    private SatuSehatRujukanIgdLayout igdLayout;
    private boolean susunanIgdTerpasang;
    private final Map<String,JTextField> identitasIgd = new LinkedHashMap<>(), ikhtisarReviewIgd = new LinkedHashMap<>();
    private final Map<String,JTextField> rincianIgd = new LinkedHashMap<>();
    private final Map<String,JTextComponent> isianIgd = new LinkedHashMap<>();
    private final Map<String,JPanel> kolomIsianIgd = new LinkedHashMap<>();
    private final PlaceholderTextField pencarianPasienIgd = new PlaceholderTextField("Masukkan nomor RM atau NIK");
    private final JButton cariPasienIgd = button("Cari Pasien",SatuSehatRujukanIgdLayout.BIRU,Color.WHITE);
    private final JButton pilihLaporanIgd = button("Pilih laporan SATUSEHAT",Color.WHITE,BLUE);
    private final JButton perbaruiFaskesIgd = button("Perbarui kandidat",BLUE,Color.WHITE);
    private final JButton lepasFaskesIgd = button("Lepas pilihan",Color.WHITE,BLUE);
    private final PlaceholderTextField pencarianFaskesIgd = new PlaceholderTextField("Cari nama RS, alamat, atau kode faskes…");
    private final JLabel metrikFaskesIgd = label("—",SMALL,MUTED);
    private final JLabel catatanLampiranIgd = label("", SMALL, MUTED);
    private final JLabel statusLaporanIgd = label("—",SMALL,MUTED);
    private final JLabel statusIdentitasIgd = label("—",SMALL,MUTED);
    private final JLabel ihsDokterIgd = label("IHS dokter belum tersedia",SMALL,MUTED);
    private final JLabel ihsPetugasIgd = label("16 digit NIK • IHS dicek otomatis",SMALL,MUTED);
    private final Timer tundaIhsPetugasIgd = new Timer(500, e -> cekIhsPetugasIgd());
    private int verifikasiPetugasIgd;
    private final Timer alamatFaskesJeda = new Timer(420, e -> muatAlamatTerlihat());
    private final SatuSehatRujukanIgdFaskes kartuDaftarIgd = new SatuSehatRujukanIgdFaskes(this::pilihFaskesIgd, this::jadwalkanAlamatFaskes);
    private final Map<String, String> cacheAlamatFaskes = new LinkedHashMap<>();
    private final Set<String> sudahMuatAlamat = new java.util.HashSet<>();
    private SwingWorker<Map<String, String>, Void> pemuatanAlamatFaskes;
    private JPanel kartuPencarianPasien, kartuIdentitasPasien;
    private JPanel kartuFaskesTujuanIgd, kartuCariRanap, kartuKonfirmasiRanap, mdcRanap;
    private final JLabel diagnosisCariRanap = label("—", STRONG, INK);
    private final JLabel rincianCariRanap = label("—", SMALL, MUTED);
    private final JLabel diagnosisKonfirmasiRanap = label("—", STRONG, INK);
    private final JLabel tindakanKonfirmasiRanap = label("", BODY, INK);
    private final JComboBox<WilayahRanap> wilayahRanap = new JComboBox<>();
    private JPanel kartuWilayahRanap;
    private boolean memuatWilayahRanap;
    // Kode Kemendagri Sulawesi Selatan, dalam format 4 digit Administrative Area SATUSEHAT.
    private static final String[][] KAB_KOTA_SULSEL = {
        {"7371", "Kota Makassar"}, {"7372", "Kota Parepare"}, {"7373", "Kota Palopo"},
        {"7301", "Kabupaten Kepulauan Selayar"}, {"7302", "Kabupaten Bulukumba"}, {"7303", "Kabupaten Bantaeng"},
        {"7304", "Kabupaten Jeneponto"}, {"7305", "Kabupaten Takalar"}, {"7306", "Kabupaten Gowa"},
        {"7307", "Kabupaten Sinjai"}, {"7308", "Kabupaten Bone"}, {"7309", "Kabupaten Maros"},
        {"7310", "Kabupaten Pangkajene dan Kepulauan"}, {"7311", "Kabupaten Barru"}, {"7312", "Kabupaten Soppeng"},
        {"7313", "Kabupaten Wajo"}, {"7314", "Kabupaten Sidenreng Rappang"}, {"7315", "Kabupaten Pinrang"},
        {"7316", "Kabupaten Enrekang"}, {"7317", "Kabupaten Luwu"}, {"7318", "Kabupaten Tana Toraja"},
        {"7322", "Kabupaten Luwu Utara"}, {"7324", "Kabupaten Luwu Timur"}, {"7326", "Kabupaten Toraja Utara"}
    };
    private static final class WilayahRanap {
        final String kabupaten, nama, provinsi, namaProvinsi;

        WilayahRanap(String kabupaten, String nama, String provinsi, String namaProvinsi) {
            this.kabupaten = kabupaten;
            this.nama = nama;
            this.provinsi = provinsi;
            this.namaProvinsi = namaProvinsi;
        }

        @Override public String toString() { return nama + " · " + namaProvinsi; }
    }
    private final JLabel konteksHasilRanap = label("—", SMALL, MUTED);
    private final JButton rincianKamarRanap = button("Data Kandidat", Color.WHITE, BLUE);
    private JPanel infoHasilRanap, lampiranIgd;
    private final JButton cariFaskesRanap = button("Cari Faskes Tujuan", BLUE, Color.WHITE);
    private final JButton cariFaskesMampuRanap = button("Cari Faskes Mampu", BLUE, Color.WHITE);
    private final JButton gantiKriteriaRanap = button("Ganti Kriteria", Color.WHITE, BLUE);
    private final JToggleButton pilihBanyakRanap = new JToggleButton("Pilih Banyak");
    private final Map<Pendekatan,JRadioButton> konfirmasiPilihanRanap = new LinkedHashMap<>();
    private enum LangkahFaskes { RINGKASAN, KONFIRMASI, HASIL }
    private LangkahFaskes langkahFaskesRanap = LangkahFaskes.RINGKASAN;
    private String sorotanRanap = "";
    private volatile int mdcDiagnosisRanap;
    private String namaRsAsalIgd = "";
    private final JLabel ringkasanAlurIgd = label("—", SMALL, MUTED);
    private final JLabel ringkasanKandidatIgd = label("Belum dipilih", BODY, INK);
    private final JLabel jumlahKriteriaIgd = label("0 dipilih", SMALL, MUTED);
    private final JTextArea reviewIgd = readOnly(4);
    private final Map<String,JTextArea> narasiReview = new LinkedHashMap<>();
    private final Map<String,JLabel> vitalReview = new LinkedHashMap<>();
    private final JPanel stageStrip = new JPanel(new GridLayout(1,4,8,0));
    private final JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT,6,0));
    private final JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT,6,0));
    private final DefaultTableModel criteriaModel = new DefaultTableModel(new String[]{"linkId","Pertanyaan kriteria","Tipe","Jawaban"},0){
        @Override public boolean isCellEditable(int r, int c) {
            if (c != 3 || "display".equalsIgnoreCase(str(getValueAt(r, 2)))) return false;
            Pendekatan jenisJawaban = jenisKriteriaPendekatan(r);
            Pendekatan terpilih = pendekatanTerpilih();
            return jenisJawaban == Pendekatan.PILIH || !kriteriaMendukungPendekatan(terpilih)
                    || (jenisJawaban == Pendekatan.TINDAKAN && terpilih == Pendekatan.TINDAKAN);
        }
    };
    private final DefaultTableModel candidateModel = new DefaultTableModel(new String[]{"Pilih","Org ID","Nama RS","Kode BPJS","Strata","Jarak","Estimasi","Bed","Jadwal","Nama Kamar","Metadata"},0){
        @Override public boolean isCellEditable(int r,int c){return c==0;}
        @Override public Class<?> getColumnClass(int c){return c==0?Boolean.class:String.class;}
    };
    private final DefaultTableModel approvalModel = new DefaultTableModel(new String[]{"Final","Org ID","Nama RS","Task ID","Status","Keputusan"},0){
        @Override public boolean isCellEditable(int r,int c){return c==0 && "accepted".equalsIgnoreCase(String.valueOf(getValueAt(r,5)));}
        @Override public Class<?> getColumnClass(int c){return c==0?Boolean.class:String.class;}
    };
    private JTable criteriaTable, candidateTable, approvalTable;
    private SatuSehatRujukanSaranDiagnosa saranDiagnosa;
    private JPanel criteriaCard, candidateCard, barisTindakanRanap, kriteriaTambahanRanap;
    private final JTextArea petunjukKandidat = readOnly(1);
    private JPanel kebutuhanIgd, kebutuhanRanap;
    private JTextComponent kebutuhanTeksIgd, kebutuhanTeksRanap;
    private final JTextField tindakanRanap = new PlaceholderTextField("Ketik kode atau nama tindakan ICD-9");
    private final JLabel statusTindakanRanap = label("", SMALL, MUTED);
    private SatuSehatRujukanSaranDiagnosa saranTindakanRanap;
    private String kodeTindakanDitampilkan = "";
    private volatile int nomorKelompokTindakanRanap;
    private JPanel kartuKriteriaIgd;
    private final JPanel barisKriteriaIgd = vertical();
    private final JLabel taskKriteriaIgd = label("", SMALL, MUTED);
    private final List<JComponent> jawabanIgd = new ArrayList<>();
    private final List<Runnable> ukurTeksKlinis = new ArrayList<>();
    private boolean tampilModeIgd;
    private JScrollPane criteriaScrollPane, candidateScrollPane;
    private final JLabel finalStatusLabel = label("Belum difinalisasi.", SMALL, MUTED);
    private final JLabel finalResultTitle = label("Rujukan belum difinalisasi", STRONG, MUTED);
    private final JLabel finalNationalNumber = label("—", fontSemibold(22f), INK);
    private final JLabel finalTargetLabel = label("RS tujuan: —", SMALL, MUTED);
    private final JLabel finalServiceRequestLabel = label("ServiceRequest: —", SMALL, MUTED);
    private final JButton copyNationalReferral = button("Salin Nomor",Color.WHITE,BLUE);
    private final JButton printReferral = button("Cetak Rujukan",BLUE,Color.WHITE);
    private JPanel finalResultCard;
    private final JLabel workflowIdsLabel = label("Task/CarePlan: —", SMALL, MUTED);
    private final JLabel criteriaTaskIdLabel = label("Task Pra-Permintaan: —", SMALL, MUTED);
    private final JLabel candidateTaskIdLabel = label("Task Pencarian Kandidat: —", SMALL, MUTED);
    private SatuSehatRujukanIGDRanapApi apiClient;
    private String lastApiAction="", lastApiRequest="", lastApiResponse="";
    private final JTextField ihsPatientField = new JTextField();
    private final JTextField encounterField = new JTextField();
    private final List<ApiTraceGroup> apiTraceGroups = new ArrayList<ApiTraceGroup>();
    private int apiGroupedTraceCount;
    private static final class ApiTraceGroup {
        String action=""; int start,end; boolean error; long timeMillis; String errorMessage="";
    }
    private SatuSehatRujukanIGDRanapDraft.Jenis jenis = SatuSehatRujukanIGDRanapDraft.Jenis.IGD;
    private SatuSehatRujukanIGDRanapRepository.Visit visit;
    private SatuSehatRujukanIGDRanapDraft draft;
    private String operator = "";
    private SatuSehatRujukanIGDRanapDraft.Jenis requestedJenis;
    private boolean busy, dirty, restoring, draftAvailable, candidateSelectionAdjusting;
    private int selectedStage, selectedPage;
    private Runnable onClose;

    public SatuSehatRujukanIGDRanapPanel(SatuSehatRujukanIGDRanapRepository repository, boolean preview) {
        if (!preview && repository == null) throw new IllegalArgumentException("Repository wajib tersedia.");
        this.repository = repository; this.preview = preview;
        this.apiClient = preview ? null : new SatuSehatRujukanIGDRanapApi();
        setLayout(new BorderLayout()); setBackground(BG); setFont(BODY);
        JPanel main = new JPanel(new BorderLayout(0,12)); main.setBackground(BG);
        main.setBorder(BorderFactory.createEmptyBorder(20,28,16,28));
        JPanel overview = new JPanel(new BorderLayout(0,10)); overview.setOpaque(false);
        buildNotice(); overview.add(toastPanel,BorderLayout.SOUTH);
        main.add(overview,BorderLayout.NORTH);
        JPanel center = new JPanel(new BorderLayout(0,12)); center.setOpaque(false);
        buildStages(); center.add(stageStrip,BorderLayout.NORTH); pages.setOpaque(false);
        halamanLama[0]=clinical(); halamanLama[1]=candidates();
        halamanLama[2]=approvals(); halamanLama[3]=finalPage();
        for(int i=0;i<halamanLama.length;i++){
            gulirLama[i]=scroll(halamanLama[i]);
            pages.add(gulirLama[i],"stage"+i);
        }
        igdLayout=new SatuSehatRujukanIgdLayout(this::bukaTahapIgd, tahap -> refresh());
        layouts.setOpaque(false);
        layouts.add(igdLayout,"igd");
        overview.add(identity(), BorderLayout.NORTH);
        center.add(layouts,BorderLayout.CENTER); main.add(center,BorderLayout.CENTER); main.add(footer(),BorderLayout.SOUTH);
        add(main,BorderLayout.CENTER);
        DocumentListener changes = listener(() -> { if (!restoring && !busy && draft != null && !preview) { tandaiDrafBerubah(); refreshStatus(); } });
        for (JTextComponent f : fields.values()) f.getDocument().addDocumentListener(changes);
        kebutuhanTeksRanap.getDocument().addDocumentListener(changes);
        tindakanRanap.getDocument().addDocumentListener(listener(() -> SwingUtilities.invokeLater(() -> {
            if (!modeIgd() && tindakanRanap.isShowing()) refresh();
        })));
        kelompokLayanan.addActionListener(e -> pilihKelompokLayanan());
        pendekatanRujukan.addActionListener(e -> pilihPendekatanRujukan());
        criteriaModel.addTableModelListener(e -> {
            if (modeIgd() && e.getType() != javax.swing.event.TableModelEvent.UPDATE && !restoring) tampilkanBarisKriteriaIgd();
            handleCriteriaAnswerChange(e);
        });
        candidateModel.addTableModelListener(e -> handleCandidateSelectionChange(e));
        approvalModel.addTableModelListener(e -> {
            if(restoring||busy||draft==null||preview)return;
            if(e.getColumn()==0 && e.getFirstRow()>=0 && e.getFirstRow()<approvalModel.getRowCount()
                    && Boolean.TRUE.equals(approvalModel.getValueAt(e.getFirstRow(),0))){
                restoring=true;
                try{for(int i=0;i<approvalModel.getRowCount();i++)if(i!=e.getFirstRow())approvalModel.setValueAt(Boolean.FALSE,i,0);}
                finally{restoring=false;}
            }
            tandaiDrafBerubah();refreshStatus();
        });
        initTransportCombo();
        simpanDrafJeda.setRepeats(false);
        saveStatus.addActionListener(e -> saveDraft(null));
        siapkanAksiRincianIgd();
        setEditing(false); refresh();
    }
    private void buildNotice() {
        toastPanel.setName("pesan_status");
        toastPanel.setBackground(new Color(236,248,242)); toastPanel.setBorder(BorderFactory.createEmptyBorder(7,12,7,8));
        toastPanel.add(toastText,BorderLayout.CENTER); toastTimer.setRepeats(false);
        toastPanel.setVisible(false);
    }
    private JPanel identity() {
        JPanel area=new JPanel(new BorderLayout(14,0)); area.setOpaque(false); area.setName("baris_judul_pasien");
        JPanel heading = new JPanel(new GridLayout(2, 1, 0, 2));
        heading.setOpaque(false);
        heading.setName("judul_rujukan");
        heading.setPreferredSize(new Dimension(390, 64));
        title.setName("judul_halaman");
        heading.add(title);
        JLabel subjudul = label("Data pasien, klinis, dan tujuan rujukan", BODY, MUTED);
        subjudul.setVerticalAlignment(SwingConstants.TOP);
        heading.add(subjudul);
        area.add(heading, BorderLayout.WEST);
        JPanel kendali = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        kendali.setOpaque(false);
        kendali.add(igdLayout.kontrolMode());
        kendali.add(saveStatus);
        area.add(kendali, BorderLayout.EAST);

        RoundPanel patient=new RoundPanel(Color.WHITE,LINE,18); patient.setName("kartu_pasien");
        kartuRingkasHeader = patient;
        patient.setLayout(new BorderLayout(10,0)); patient.setBorder(BorderFactory.createEmptyBorder(6,12,6,10));
        patient.setPreferredSize(new Dimension(800,64)); patient.setMinimumSize(new Dimension(0,64));
        patient.add(new JLabel(new LineIcon("user",BLUE,26)),BorderLayout.WEST);
        JPanel details=new JPanel(); details.setLayout(new BoxLayout(details,BoxLayout.X_AXIS)); details.setOpaque(false); details.setName("identitas_sebaris");
        name.setName("identitas_nama"); rm.setName("identitas_rm"); rawat.setName("identitas_rawat"); sep.setName("identitas_sep");
        identityCell(details,name,null); identitySeparator(details);
        identityCell(details,rm,copy("No. RM","rm")); identitySeparator(details);
        identityCell(details,rawat,copy("No. Rawat","rawat")); identitySeparator(details);
        identityCell(details,sep,copy("Nomor SEP yang tercatat","sep")); details.add(Box.createHorizontalGlue());
        patient.add(details,BorderLayout.CENTER);

        JPanel tag=new JPanel(new GridBagLayout()); tag.setOpaque(false);
        badge.setName("jenis_kunjungan"); badge.setHorizontalAlignment(SwingConstants.CENTER);
        badge.setBorder(BorderFactory.createEmptyBorder(3,8,3,8));
        badge.setToolTipText("Jenis layanan mengikuti kunjungan yang dibuka dari daftar pasien."); tag.add(badge);
        patient.add(tag,BorderLayout.EAST); area.add(patient,BorderLayout.CENTER); return area;
    }
    private static void identityCell(JPanel row,JLabel value,JButton copy) {
        JPanel cell=new JPanel(new BorderLayout(4,0)){
            @Override public Dimension getMaximumSize(){return new Dimension(getPreferredSize().width,30);}
        };cell.setOpaque(false);cell.setAlignmentY(.5f);cell.setMinimumSize(new Dimension(copy==null?0:24,30));
        value.setMinimumSize(new Dimension(0,20));cell.add(value,BorderLayout.CENTER);
        if(copy!=null){copy.setBorder(BorderFactory.createEmptyBorder(2,2,2,2));cell.add(copy,BorderLayout.EAST);}
        row.add(cell);
    }
    private static void identitySeparator(JPanel row){
        int height=row.getFontMetrics(BODY).getAscent();JPanel line=new JPanel();line.setName("separator_identitas");line.setBackground(new Color(179,196,210));line.setAlignmentY(.5f);
        Dimension size=new Dimension(1,height);line.setPreferredSize(size);line.setMinimumSize(size);line.setMaximumSize(size);
        row.add(Box.createHorizontalStrut(10));row.add(line);row.add(Box.createHorizontalStrut(10));
    }
    private static Icon copyIcon(){
        java.net.URL resource=SatuSehatRujukanIGDRanapPanel.class.getResource("/picture/copy_biru.png");
        if(resource==null)return null;
        ImageIcon original=new ImageIcon(resource);
        if(original.getIconWidth()<=0||original.getIconHeight()<=0)return null;
        return new ImageIcon(original.getImage().getScaledInstance(16,16,Image.SCALE_SMOOTH));
    }
    private JButton copy(String title,String key) {
        Icon icon=copyIcon();JButton b=icon==null?new JButton("Salin"):new JButton(icon);b.setName("salin_"+key);b.setFont(SMALL);
        b.setToolTipText("Salin "+title); b.getAccessibleContext().setAccessibleName("Salin "+title);
        b.setContentAreaFilled(false); b.setBorder(BorderFactory.createEmptyBorder(2,7,2,5));
        b.addActionListener(e -> {
            if (visit==null) return;
            String text="rm".equals(key)?visit.noRm:"rawat".equals(key)?visit.noRawat:
                "ihs".equals(key)?SatuSehatRujukanIGDRanapDraft.safe(visit.ihs):
                "encounter".equals(key)?SatuSehatRujukanIGDRanapDraft.safe(visit.encounter):String.join(", ",visit.sepNumbers);
            if (text.isEmpty()) { toast("Belum ada nomor yang dapat disalin.",true); return; }
            try { Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text),null); toast(title+" berhasil disalin.",false); }
            catch (RuntimeException ex) { toast("Clipboard sedang tidak tersedia.",true); }
        }); copies.add(b); return b;
    }
    private void buildStages() {
        stageStrip.setOpaque(false); String[] names={"Klinis & kriteria","Kandidat RS","Persetujuan RS","Finalisasi & transfer"};
        for (int i=0;i<4;i++) { final int n=i; JButton b=new JButton(names[i]); b.setName("tahap_"+(i+1)); b.setIconTextGap(9); b.setUI(new BasicButtonUI()); b.setFont(BODY); b.setHorizontalAlignment(JLabel.LEFT);
            b.setOpaque(true); b.addActionListener(e -> {selectedStage=n;showPage(0);}); stages[i]=b; stageStrip.add(b); }
    }

    private JPanel kartuIgd(String ikon,String judul,JComponent isi) {
        JPanel kartu=card(null,null);
        kartu.add(SatuSehatRujukanIgdLayout.judul(ikon,judul));
        kartu.add(Box.createVerticalStrut(15));
        isi.setAlignmentX(Component.LEFT_ALIGNMENT);
        kartu.add(isi);
        return kartu;
    }

    private void judulKartuKlinisIgd(JPanel kartu,String judul,boolean igd,String ikon){
        JLabel label=(JLabel)kartu.getComponent(0);
        label.setText(judul);
        label.setIcon(igd?SatuSehatRujukanIgdLayout.lencana(ikon,new Color(226,239,255),SatuSehatRujukanIgdLayout.BIRU):null);
        label.setIconTextGap(10);
    }

    private JPanel pencarianIgd() {
        styleInput(pencarianPasienIgd);
        pencarianPasienIgd.setName("cari_pasien_igd");
        pencarianPasienIgd.getAccessibleContext().setAccessibleName("Nomor RM atau NIK");
        InputFrame frame = new InputFrame(pencarianPasienIgd);
        frame.add(pencarianPasienIgd, BorderLayout.CENTER);
        frame.setPreferredSize(new Dimension(240, TINGGI_INPUT));
        JPanel baris = new JPanel(new BorderLayout(10, 0));
        baris.setOpaque(false);
        baris.add(frame, BorderLayout.CENTER);
        baris.add(cariPasienIgd, BorderLayout.EAST);
        kartuPencarianPasien = kartuIgd("search", "Pencarian Pasien", baris);
        return kartuPencarianPasien;
    }

    private JPanel gridIgd(int kolom) {
        JPanel isi = new JPanel(new GridLayout(0, kolom, 16, 14));
        isi.setOpaque(false);
        isi.setAlignmentX(Component.LEFT_ALIGNMENT);
        return isi;
    }

    private JPanel kelompokBacaIgd(int kolom, Map<String,JTextField> tujuan, String... pasangan) {
        JPanel panel = gridIgd(kolom);
        for (int i = 0; i < pasangan.length; i += 2)
            panel.add(kolomBacaIgd(tujuan, pasangan[i], pasangan[i + 1]));
        return panel;
    }

    private JPanel biodataIgd(JPanel wilayah) {
        JPanel isi = vertical();
        JPanel awal = gridIgd(2);
        awal.add(kolomBacaIgd(identitasIgd, "rm", "Nomor RM"));
        JPanel nik = kolomBacaIgd(identitasIgd, "nik", "NIK");
        nik.add(statusIdentitasIgd);
        awal.add(nik);
        isi.add(awal);
        isi.add(Box.createVerticalStrut(12));
        JPanel jaminan = grid();
        comboField(jaminan,"Jenis jaminan",jaminanIgd,0,0,1);
        JPanel barisJaminan = gridIgd(2);
        barisJaminan.add(jaminan);
        barisJaminan.add(new JLabel());
        isi.add(barisJaminan);
        isi.add(Box.createVerticalStrut(8));
        isi.add(kelompokBacaIgd(2, identitasIgd, "nama", "Nama lengkap", "jk", "Jenis kelamin",
                "lahir", "Tanggal lahir", "tempat", "Tempat lahir", "hp", "No. kontak"));
        isi.add(Box.createVerticalStrut(12));
        isi.add(label("Alamat",SMALL,MUTED));
        alamatPasienIgd.setBorder(BorderFactory.createEmptyBorder(8,10,8,10));
        if (alamatPasienIgd.getCaret() instanceof javax.swing.text.DefaultCaret) {
            ((javax.swing.text.DefaultCaret) alamatPasienIgd.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        }
        alamatPasienIgd.setBackground(Color.WHITE);
        alamatPasienIgd.setForeground(INK);
        InputFrame bingkaiAlamat = new InputFrame(alamatPasienIgd);
        bingkaiAlamat.setAlignmentX(Component.LEFT_ALIGNMENT);
        bingkaiAlamat.add(alamatPasienIgd);
        bingkaiAlamat.setMaximumSize(new Dimension(Integer.MAX_VALUE, bingkaiAlamat.getPreferredSize().height));
        isi.add(bingkaiAlamat);
        isi.add(Box.createVerticalStrut(14));
        isi.add(kartuIgd("pin", "Wilayah Domisili SATUSEHAT", wilayah));
        kartuIdentitasPasien = kartuIgd("user", "Identitas Pasien", isi);
        kartuIdentitasPasien.setName("kartu_identitas_pasien");
        kartuIdentitasPasien.getAccessibleContext().setAccessibleName("Identitas Pasien");
        kartuIdentitasPasien.setFocusable(true);
        kartuIdentitasPasien.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0
                    && kartuIdentitasPasien.isShowing()) fokusIdentitasPasien();
        });
        return kartuIdentitasPasien;
    }

    private JPanel referensiIgd() {
        JPanel isi = vertical();
        JToggleButton buka = new JToggleButton("Referensi SATUSEHAT");
        styleToggle(buka,false);
        buka.setAlignmentX(Component.LEFT_ALIGNMENT);
        buka.setHorizontalAlignment(SwingConstants.LEFT);
        buka.addActionListener(e -> {
            identitasSatusehat.setVisible(buka.isSelected());
            isi.revalidate();
        });
        isi.add(buka);
        isi.add(identitasSatusehat);
        identitasSatusehat.setVisible(false);
        return isi;
    }

    static String kategoriJaminanIgd(String nama) {
        String nilai = nama.trim().toLowerCase(Locale.ROOT);
        if (nilai.isEmpty() || "-".equals(nilai)) return "";
        if (nilai.matches(".*(ketenagakerjaan|jamsostek|bpjs[ -]?tk).*")) return "Asuransi Lain";
        if (nilai.matches(".*(bpjs|jkn|askes|kis).*")) return "JKN";
        return nilai.matches(".*(umum|tunai|pribadi|mandiri).*") ? "Umum" : "Asuransi Lain";
    }

    private JPanel isianKartuIgd(String key, String title, boolean panjang) {
        return kolomIsianIgd.computeIfAbsent(key, k -> {
            JPanel kolom = vertical();
            JLabel caption = label(title, SMALL, MUTED);
            JTextComponent input;
            if (panjang) {
                JTextArea area = new JTextArea(2, 12);
                area.setLineWrap(true);
                area.setWrapStyleWord(true);
                input = area;
            } else {
                input = new JTextField(12);
            }
            styleInput(input);
            input.setName(k);
            caption.setLabelFor(input);
            input.getAccessibleContext().setAccessibleName(title);
            InputFrame frame = new InputFrame(input);
            frame.setAlignmentX(Component.LEFT_ALIGNMENT);
            frame.setMaximumSize(new Dimension(Integer.MAX_VALUE, panjang ? Integer.MAX_VALUE : TINGGI_INPUT));
            frame.setPreferredSize(new Dimension(150, panjang ? 78 : TINGGI_INPUT));
            if (panjang) {
                JScrollPane scroller = scroll(input);
                scroller.setOpaque(false);
                scroller.getViewport().setOpaque(false);
                frame.add(scroller, BorderLayout.CENTER);
            } else {
                frame.add(input, BorderLayout.CENTER);
            }
            kolom.add(caption);
            kolom.add(Box.createVerticalStrut(5));
            kolom.add(frame);
            input.setText(draft == null ? "" : draft.get(k));
            input.getDocument().addDocumentListener(listener(this::perubahanIsianIgd));
            isianIgd.put(k, input);
            return kolom;
        });
    }

    private void perubahanIsianIgd() {
        if (restoring || busy || preview || draft == null || tugasRujukanDikirim()) return;
        tandaiDrafBerubah();
        refreshStatus();
    }

    private String isiIgd(String key) {
        JTextComponent input = isianIgd.get(key);
        return input == null ? draft.get(key) : str(input.getText());
    }

    private JPanel kartuJenisIgd() {
        JPanel isi = vertical();
        isi.add(jenisRujukanIgd);
        return kartuIgd("stetho", "Jenis Rujukan", isi);
    }

    private JPanel kartuAnamnesisIgd() {
        return kartuIgd("stetho", "Keluhan & Anamnesis", isianKartuIgd("igd_anamnesis", "Keluhan / anamnesis", true));
    }

    private JPanel kartuVitalIgd() {
        return kartuIgd("pulse", "Tanda Vital", vitalIgd);
    }

    private JPanel kartuKondisiIgd() {
        JPanel kartu = card(null, null);
        JPanel kepala = new JPanel(new BorderLayout(10, 0));
        kepala.setOpaque(false);
        kepala.setAlignmentX(Component.LEFT_ALIGNMENT);
        kepala.add(SatuSehatRujukanIgdLayout.judul("clipboard", "Kondisi Umum / Keterangan"), BorderLayout.CENTER);
        buatDrafKondisi.setName("buat_draf_kondisi");
        buatDrafKondisi.addActionListener(e -> isiDrafKondisiIgd());
        kepala.add(buatDrafKondisi, BorderLayout.EAST);
        kartu.add(kepala);
        kartu.add(Box.createVerticalStrut(8));
        kartu.add(keluhanIgd);
        kartu.add(Box.createVerticalStrut(7));
        kartu.add(label("Draf merangkum data klinis yang sudah diisi. Tinjau hasilnya sebelum mengirim.", SMALL, MUTED));
        kartu.add(Box.createVerticalStrut(12));
        kartu.add(alasanIgd);
        kartu.add(kartuKebutuhan);
        return kartu;
    }

    private String susunDrafKondisiIgd() {
        List<String> bagian = new ArrayList<>();
        tambahNarasiIgd(bagian, "Anamnesis", isiIgd("igd_anamnesis"));
        tambahNarasiIgd(bagian, "Tanda vital", vitalIgd.ringkasan());
        if (!saranDiagnosa.sedangDiketik() && !value("diagnosis_code").isEmpty()) {
            tambahNarasiIgd(bagian, "Diagnosis", (value("diagnosis_code") + " " + value("diagnosis_name")).trim());
        }
        tambahNarasiIgd(bagian, "Terapi / obat", isiIgd("therapy"));
        return String.join("\n", bagian);
    }

    private void isiDrafKondisiIgd() {
        if (busy || preview || draft == null || tugasRujukanDikirim()) return;
        String teks = susunDrafKondisiIgd();
        if (teks.isEmpty()) {
            toast("Isi data klinis yang tersedia untuk membuat draf kondisi umum.", true);
            return;
        }
        JTextComponent input = fields.get("clinical");
        if (teks.equals(input.getText())) return;
        if (!input.getText().trim().isEmpty() && JOptionPane.showConfirmDialog(this,
                "Ganti isi Kondisi Umum / Keterangan dengan draf dari isian klinis saat ini?",
                "Buat draf kondisi umum", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE)
                != JOptionPane.YES_OPTION) return;
        input.setText(teks);
        input.setCaretPosition(0);
        input.requestFocusInWindow();
    }

    private JPanel kartuLampiranIgd() {
        JPanel isi = vertical();
        JPanel hasil = gridIgd(2);
        hasil.add(isianKartuIgd("hasil_lab", "Hasil Lab", true));
        hasil.add(isianKartuIgd("hasil_radiologi", "Hasil Radiologi", true));
        isi.add(hasil);
        isi.add(Box.createVerticalStrut(9));
        isi.add(catatanLampiranIgd);
        isi.add(Box.createVerticalStrut(12));
        JPanel panelLaporan = vertical();
        lampiranIgd = panelLaporan;
        JLabel judul = label("Lampiran laporan SATUSEHAT (opsional)", STRONG, INK);
        panelLaporan.add(judul);
        panelLaporan.add(Box.createVerticalStrut(6));
        JPanel lampiran = new RoundPanel(new Color(245, 248, 253), LINE, 15);
        lampiran.setLayout(new BorderLayout(10, 0));
        lampiran.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        lampiran.setOpaque(false);
        lampiran.setAlignmentX(Component.LEFT_ALIGNMENT);
        lampiran.add(statusLaporanIgd, BorderLayout.CENTER);
        lampiran.add(pilihLaporanIgd, BorderLayout.EAST);
        panelLaporan.add(lampiran);
        panelLaporan.add(Box.createVerticalStrut(6));
        panelLaporan.add(label("Pilih laporan final dari kunjungan ini. Rujukan membawa referensi laporannya.", SMALL, MUTED));
        isi.add(panelLaporan);
        isi.add(Box.createVerticalStrut(10));
        isi.add(aksiKlinis);
        return kartuIgd("clipboard", "Hasil Pemeriksaan Penunjang", isi);
    }

    private JPanel kartuTerapiIgd() {
        JPanel isi = vertical();
        JPanel narasi = gridIgd(2);
        narasi.add(isianKartuIgd("therapy", "Terapi / obat yang telah diberikan", true));
        narasi.add(isianKartuIgd("igd_tindakan_ringkas", "Tindakan yang telah dilakukan", true));
        isi.add(narasi);
        isi.add(Box.createVerticalStrut(10));
        isi.add(kelompokBacaIgd(1, rincianIgd, "prosedur", "Kode tindakan ICD-9-CM dari kunjungan"));
        return kartuIgd("stetho", "Terapi/Obat dan Tindakan yang Telah Dilakukan", isi);
    }

    private JPanel kartuFaskesIgd() {
        JPanel isi = vertical();
        JPanel info = new JPanel(new BorderLayout(10, 0));
        info.setOpaque(false);
        info.setAlignmentX(Component.LEFT_ALIGNMENT);
        info.add(ringkasanKandidatIgd, BorderLayout.CENTER);
        JPanel aksi = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        aksi.setOpaque(false);
        aksi.add(metrikFaskesIgd);
        aksi.add(lepasFaskesIgd);
        info.add(aksi, BorderLayout.EAST);
        ringkasanKandidatIgd.putClientProperty("html.disable", Boolean.TRUE);
        metrikFaskesIgd.putClientProperty("html.disable", Boolean.TRUE);
        isi.add(info);
        isi.add(Box.createVerticalStrut(8));
        JPanel cari = new JPanel(new BorderLayout(8, 0));
        cari.setOpaque(false);
        cari.setAlignmentX(Component.LEFT_ALIGNMENT);
        styleInput(pencarianFaskesIgd);
        InputFrame bingkai = new InputFrame(pencarianFaskesIgd);
        bingkai.setPreferredSize(new Dimension(250, TINGGI_INPUT));
        bingkai.add(pencarianFaskesIgd, BorderLayout.CENTER);
        cari.add(bingkai, BorderLayout.CENTER);
        JPanel aksiDaftar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        aksiDaftar.setOpaque(false);
        aksiDaftar.add(pilihBanyakRanap);
        aksiDaftar.add(rincianKamarRanap);
        aksiDaftar.add(perbaruiFaskesIgd);
        cari.add(aksiDaftar, BorderLayout.EAST);
        infoHasilRanap = new RoundPanel(new Color(245, 249, 255), LINE, 15);
        infoHasilRanap.setLayout(new BoxLayout(infoHasilRanap, BoxLayout.Y_AXIS));
        infoHasilRanap.setAlignmentX(Component.LEFT_ALIGNMENT);
        infoHasilRanap.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        infoHasilRanap.add(konteksHasilRanap);
        infoHasilRanap.setMaximumSize(new Dimension(Integer.MAX_VALUE, infoHasilRanap.getPreferredSize().height));
        isi.add(infoHasilRanap);
        isi.add(cari);
        isi.add(Box.createVerticalStrut(8));
        kartuDaftarIgd.setAlignmentX(Component.LEFT_ALIGNMENT);
        isi.add(kartuDaftarIgd);
        return kartuIgd("hospital", "Faskes Tujuan", isi);
    }

    private JPanel buatKartuCariRanap() {
        JPanel isi = vertical();
        diagnosisCariRanap.setAlignmentX(Component.LEFT_ALIGNMENT);
        rincianCariRanap.setAlignmentX(Component.LEFT_ALIGNMENT);
        isi.add(diagnosisCariRanap);
        isi.add(Box.createVerticalStrut(7));
        isi.add(rincianCariRanap);
        JPanel baris = new JPanel(new BorderLayout(16, 0));
        baris.setOpaque(false);
        baris.add(isi, BorderLayout.CENTER);
        cariFaskesRanap.setName("cari_faskes_tujuan_ranap");
        cariFaskesRanap.setIcon(new LineIcon("search", Color.WHITE, 16));
        baris.add(cariFaskesRanap, BorderLayout.EAST);
        return kartuIgd("hospital", "Faskes Kompeten / Kemampuan Layanan", baris);
    }

    private JPanel buatKartuKonfirmasiRanap() {
        JPanel isi = vertical();
        diagnosisKonfirmasiRanap.setAlignmentX(Component.LEFT_ALIGNMENT);
        isi.add(diagnosisKonfirmasiRanap);
        isi.add(Box.createVerticalStrut(14));
        JPanel pilihan = new RoundPanel(new Color(245, 249, 255), LINE, 15);
        pilihan.setLayout(new BoxLayout(pilihan, BoxLayout.Y_AXIS));
        pilihan.setBorder(BorderFactory.createEmptyBorder(12, 14, 9, 14));
        pilihan.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel judul = new JPanel(new BorderLayout(12, 0));
        judul.setOpaque(false);
        judul.setAlignmentX(Component.LEFT_ALIGNMENT);
        judul.add(label("Kriteria dipilih di tahap Klinis", STRONG, INK), BorderLayout.WEST);
        judul.add(gantiKriteriaRanap, BorderLayout.EAST);
        pilihan.add(judul);
        for (Pendekatan kriteria : Pendekatan.values()) {
            if (kriteria == Pendekatan.PILIH) continue;
            JRadioButton opsi = new JRadioButton(kriteria.toString());
            opsi.setFont(BODY);
            opsi.setOpaque(false);
            opsi.setEnabled(false);
            opsi.setAlignmentX(Component.LEFT_ALIGNMENT);
            opsi.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
            konfirmasiPilihanRanap.put(kriteria, opsi);
            pilihan.add(opsi);
        }
        isi.add(pilihan);
        isi.add(Box.createVerticalStrut(10));
        tindakanKonfirmasiRanap.setAlignmentX(Component.LEFT_ALIGNMENT);
        isi.add(tindakanKonfirmasiRanap);
        JPanel aksi = new JPanel(new BorderLayout(8, 0));
        aksi.setOpaque(false);
        aksi.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton kembali = button("Kembali", Color.WHITE, BLUE);
        kembali.addActionListener(e -> bukaPencarianRanap(LangkahFaskes.RINGKASAN, kartuCariRanap));
        cariFaskesMampuRanap.setName("cari_faskes_mampu_ranap");
        aksi.add(kembali, BorderLayout.WEST);
        aksi.add(cariFaskesMampuRanap, BorderLayout.EAST);
        isi.add(Box.createVerticalStrut(14));
        isi.add(aksi);
        return kartuIgd("stetho", "Konfirmasi Tata Laksana Penyakit", isi);
    }

    private void bukaPencarianRanap(LangkahFaskes tahap, JPanel kartu) {
        if (busy || modeIgd() || draft == null || tugasRujukanDikirim()) return;
        langkahFaskesRanap = tahap;
        refresh();
        SwingUtilities.invokeLater(() -> {
            if (kartu.isShowing()) kartu.scrollRectToVisible(new Rectangle(0, 0, 1, Math.min(240, kartu.getHeight())));
        });
    }

    private void perbaruiPencarianRanap() {
        String diagnosis = or((value("diagnosis_code") + "  " + value("diagnosis_name")).trim(), "Diagnosis belum dipilih");
        diagnosisCariRanap.setText(diagnosis);
        diagnosisKonfirmasiRanap.setText(diagnosis);
        String kelompok = or(value("service_group_display"), "Kelompok Layanan belum dipilih");
        Pendekatan pendekatan = pendekatanTerpilih();
        rincianCariRanap.setText(kelompok + "   ·   " + (pendekatan == Pendekatan.PILIH ? "Kriteria belum dipilih" : pendekatan));
        konfirmasiPilihanRanap.forEach((pilihan, opsi) -> opsi.setSelected(pendekatan == pilihan));
        tindakanKonfirmasiRanap.setVisible(pendekatan == Pendekatan.TINDAKAN);
        tindakanKonfirmasiRanap.setText("ICD-9-CM   " + or(str(tindakanRanap.getText()), "Tindakan belum dipilih"));
        konteksHasilRanap.setText(diagnosis + "   ·   " + kelompok
                + (pendekatan == Pendekatan.TINDAKAN && !str(tindakanRanap.getText()).isEmpty()
                    ? "   ·   " + tindakanRanap.getText() : ""));
        konteksHasilRanap.setToolTipText(konteksHasilRanap.getText());
        rincianKamarRanap.setEnabled(!busy && candidateModel.getRowCount() > 0);
        boolean ubah = !busy && !tugasRujukanDikirim();
        cariFaskesRanap.setEnabled(ubah);
        gantiKriteriaRanap.setEnabled(ubah);
        cariFaskesMampuRanap.setText(criteriaModel.getRowCount() == 0 ? "Muat Kriteria SATUSEHAT" : "Cari Faskes Mampu");
        cariFaskesMampuRanap.setEnabled(ubah && !preview && draftAvailable
                && (criteriaModel.getRowCount() > 0 || siapMuatKriteria()));
        pilihBanyakRanap.setEnabled(ubah && candidateModel.getRowCount() > 0);
        wilayahRanap.setEnabled(ubah && !preview);
    }

    private JPanel buatKartuWilayahRanap() {
        JPanel isi = grid();
        wilayahRanap.setName("wilayah_faskes_ranap");
        wilayahRanap.setMaximumRowCount(12);
        BPJSRujukanInput.dropdown(wilayahRanap, INPUT_ARC, FIELD_LINE, BLUE, INPUT_DISABLED);
        comboField(isi, "Kabupaten / Kota Tujuan", wilayahRanap, 0, 0, 1);
        wilayahRanap.addActionListener(e -> ubahWilayahRanap());
        return kartuIgd("pin", "Wilayah Pencarian Kompetensi", isi);
    }

    private void muatWilayahRanap() {
        memuatWilayahRanap = true;
        try {
            DefaultComboBoxModel<WilayahRanap> model = new DefaultComboBoxModel<>();
            WilayahRanap dipilih = null;
            for (String[] kota : KAB_KOTA_SULSEL) {
                WilayahRanap pilihan = new WilayahRanap(kota[0], kota[1], DEFAULT_PROVINCE_CODE, DEFAULT_PROVINCE_DISPLAY);
                model.addElement(pilihan);
                if (pilihan.kabupaten.equals(draft.get("city_code"))
                        && pilihan.provinsi.equals(draft.get("province_code"))) dipilih = pilihan;
            }
            if (dipilih == null) {
                dipilih = new WilayahRanap(draft.get("city_code"), draft.get("city_display"),
                        draft.get("province_code"), draft.get("province_display"));
                model.addElement(dipilih);
            }
            wilayahRanap.setModel(model);
            wilayahRanap.setSelectedItem(dipilih);
        } finally {
            memuatWilayahRanap = false;
        }
    }

    private void ubahWilayahRanap() {
        if (memuatWilayahRanap || restoring || busy || modeIgd() || draft == null || tugasRujukanDikirim()) return;
        WilayahRanap baru = (WilayahRanap)wilayahRanap.getSelectedItem();
        if (baru == null || baru.kabupaten.equals(draft.get("city_code")) && baru.provinsi.equals(draft.get("province_code"))) return;
        draft.set("province_code", baru.provinsi);
        draft.set("province_display", baru.namaProvinsi);
        draft.set("city_code", baru.kabupaten);
        draft.set("city_display", baru.nama);
        restoring = true;
        try { applyDefaultAreaToCriteria(); }
        finally { restoring = false; }
        kosongkanKandidatRanap();
        tandaiDrafBerubah();
        updateWorkflowLabels();
        bukaPencarianRanap(LangkahFaskes.KONFIRMASI, kartuWilayahRanap);
    }

    private void kosongkanKandidatRanap() {
        for (String key : new String[]{"task_candidate_id", "task_candidate_response_id", "candidate_query_signature",
                "candidate_state_json", "selected_org_id", "selected_org_name"}) {
            draft.set(key, "");
        }
        sorotanRanap = "";
        pencarianFaskesIgd.setText("");
        populateCandidates(null);
    }

    private void bukaRincianKandidatRanap() {
        if (busy || candidateModel.getRowCount() == 0) return;
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Data Kandidat dan Kamar",
                Dialog.ModalityType.APPLICATION_MODAL);
        JPanel isi = new JPanel(new BorderLayout(0, 10));
        isi.setBackground(BG);
        isi.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        isi.add(candidateCard, BorderLayout.CENTER);
        JButton tutup = button("Tutup", BLUE, Color.WHITE);
        tutup.addActionListener(e -> dialog.dispose());
        isi.add(tutup, BorderLayout.SOUTH);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setContentPane(isi);
        dialog.setSize(Math.min(1040, Math.max(620, getWidth() - 40)), 460);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private JPanel kartuTransportIgd() {
        JPanel isi = vertical();
        JPanel baris = gridIgd(2);
        JPanel namaDokter = kolomBacaIgd(rincianIgd, "dokter", "Nama dokter pengirim");
        namaDokter.add(Box.createVerticalStrut(4));
        JPanel nikDokter = kolomBacaIgd(rincianIgd, "nik_dokter", "NIK dokter");
        nikDokter.add(ihsDokterIgd);
        baris.add(namaDokter);
        baris.add(nikDokter);
        baris.add(kolomBacaIgd(rincianIgd,"petugas_nama","Nama petugas"));
        JPanel nik = kolomBacaIgd(rincianIgd,"petugas_nik","NIK petugas");
        nik.add(ihsPetugasIgd);
        baris.add(nik);
        baris.add(kolomBacaIgd(rincianIgd,"petugas_kontak","No. kontak petugas"));
        JPanel moda = grid();
        comboField(moda, "Transportasi", modaIgd, 0, 0, 1);
        baris.add(moda);
        isi.add(baris);
        isi.add(isianKartuIgd("ambulance_registration", "Nomor registrasi ambulans", false));
        return kartuIgd("truck", "Dokter & Transportasi", isi);
    }

    private void cekIhsPetugasIgd() {
        if (!modeIgd() || preview || visit == null || !ihsPetugasIgd.isShowing()) return;
        final String nik = petugasTampilIgd().nik;
        if (!nik.matches("[0-9]{16}")) {
            ihsPetugasIgd.setText(nik.isEmpty() ? "NIK belum tersedia di data pegawai." : "Periksa NIK pada data pegawai.");
            return;
        }
        final SatuSehatRujukanIGDRanapRepository.Visit kunjungan = visit;
        final int nomor = ++verifikasiPetugasIgd;
        ihsPetugasIgd.setText("Mencari IHS petugas…");
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                return new BPJSSiapkanIdentitasRujukan().cariIhsDokter(nik);
            }
            @Override protected void done() {
                if (visit != kunjungan || !modeIgd() || nomor != verifikasiPetugasIgd || !nik.equals(petugasTampilIgd().nik)) return;
                try {
                    String ihs = str(get());
                    ihsPetugasIgd.setText(ihs.isEmpty() ? "IHS petugas belum ditemukan." : "IHS petugas  •  " + ihs);
                } catch (Exception ex) {
                    ihsPetugasIgd.setText("IHS petugas belum dapat diperiksa.");
                }
            }
        }.execute();
    }

    private JPanel kolomBacaIgd(Map<String,JTextField> nilai,String key,String title){
        JPanel kolom=vertical();JLabel label=label(title,SMALL,MUTED);
        JTextField teks=new JTextField("—");styleInput(teks);teks.setEditable(false);
        teks.setName("baca_igd_" + key);
        label.setLabelFor(teks);kolom.add(label);kolom.add(Box.createVerticalStrut(5));
        InputFrame frame=new InputFrame(teks);frame.setAlignmentX(0);frame.add(teks,BorderLayout.CENTER);
        frame.setPreferredSize(new Dimension(120,TINGGI_INPUT));
        frame.setMaximumSize(new Dimension(Integer.MAX_VALUE,TINGGI_INPUT));
        kolom.add(frame);
        nilai.put(key,teks);return kolom;
    }

    private JPanel ikhtisarIgd(){
        JPanel isi=vertical();JPanel grid=new JPanel(new GridLayout(0,2,14,10));grid.setOpaque(false);grid.setAlignmentX(0);
        grid.add(blokReview("Pasien", "nama", "Nama", "nik", "NIK", "rm", "No. RM",
                "jk", "Jenis Kelamin", "lahir", "Tanggal Lahir", "jaminan", "Jenis Jaminan"));
        grid.add(blokReview("Rujukan", "jenis", "Jenis", "diagnosa", "Diagnosis", "tujuan", "Faskes Tujuan",
                "jarak", "Jarak", "dokter", "Dokter Pengirim", "petugas", "Petugas", "transport", "Transportasi"));
        isi.add(grid);
        isi.add(Box.createVerticalStrut(12));
        JPanel klinis = blokReview("Klinis");
        JPanel tandaVital = gridIgd(4);
        for (String key : new String[]{"Kesadaran", "GCS", "Tekanan darah", "Nadi", "Suhu", "Pernapasan", "Skala nyeri", "Alergi"}) {
            JLabel nilai = label(key + "   —", BODY, INK);
            vitalReview.put(key, nilai);
            tandaVital.add(nilai);
        }
        klinis.add(tandaVital);
        tambahNarasiReview(klinis, "anamnesis", "Anamnesis");
        JPanel terapi = gridIgd(2);
        JPanel obat = vertical();
        JPanel tindakan = vertical();
        tambahNarasiReview(obat, "obat", "Terapi / Obat");
        tambahNarasiReview(tindakan, "tindakan", "Tindakan yang Telah Dilakukan");
        terapi.add(obat);
        terapi.add(tindakan);
        klinis.add(terapi);
        tambahNarasiReview(klinis, "kondisi", "Kondisi Umum / Keterangan");
        tambahNarasiReview(klinis, "hasil_lab", "Hasil Lab");
        tambahNarasiReview(klinis, "hasil_radiologi", "Hasil Radiologi");
        isi.add(klinis);
        isi.add(Box.createVerticalStrut(12));
        JPanel alasan = blokReview("Alasan Merujuk");
        alasan.add(reviewIgd);
        isi.add(alasan);
        return kartuIgd("clipboard","Review Rujukan",isi);
    }

    private JPanel blokReview(String judul, String... kolom) {
        RoundPanel blok = new RoundPanel(new Color(247, 250, 254), LINE, 15);
        blok.setLayout(new BoxLayout(blok, BoxLayout.Y_AXIS));
        blok.setAlignmentX(Component.LEFT_ALIGNMENT);
        blok.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        blok.add(label(judul, STRONG, BLUE));
        blok.add(Box.createVerticalStrut(9));
        for (int i = 0; i < kolom.length; i += 2) {
            JPanel baris = new JPanel(new BorderLayout(10, 0));
            baris.setOpaque(false);
            baris.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel judulKolom = label(kolom[i + 1], SMALL, MUTED);
            JTextField nilai = new JTextField("—");
            nilai.setEditable(false);
            nilai.setOpaque(false);
            nilai.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
            nilai.setFont(BODY);
            nilai.setForeground(INK);
            nilai.setHorizontalAlignment(SwingConstants.RIGHT);
            judulKolom.setLabelFor(nilai);
            ikhtisarReviewIgd.put(kolom[i], nilai);
            baris.add(judulKolom, BorderLayout.WEST);
            baris.add(nilai, BorderLayout.CENTER);
            blok.add(baris);
        }
        return blok;
    }

    private void tambahNarasiReview(JPanel blok, String key, String judul) {
        JTextArea nilai = readOnly(1);
        JLabel caption = label(judul, SMALL, MUTED);
        caption.setLabelFor(nilai);
        blok.add(Box.createVerticalStrut(10));
        blok.add(caption);
        blok.add(nilai);
        narasiReview.put(key, nilai);
    }

    private static void bacaNarasiReview(JTextArea area, String isi) {
        if (isi.equals(area.getText())) return;
        area.setText(isi);
        area.setCaretPosition(0);
        area.setRows(Math.max(1, area.getLineCount()));
    }

    private JPanel riwayatIgd() {
        RoundPanel panel = new RoundPanel(new Color(235, 246, 253), new Color(193, 222, 242), 16);
        panel.setLayout(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(9, 14, 9, 14));
        JPanel judul = new JPanel(new BorderLayout(10, 0));
        judul.setOpaque(false);
        JLabel histori = label("Histori Sinkronisasi SATUSEHAT", STRONG, BLUE);
        histori.setIcon(new LineIcon("history", BLUE, 17));
        histori.setIconTextGap(8);
        JToggleButton buka = new JToggleButton("Buka");
        styleToggle(buka, false);
        buka.setBorder(BorderFactory.createEmptyBorder(5, 13, 5, 13));
        buka.setName("riwayat_sinkronisasi_igd");
        buka.getAccessibleContext().setAccessibleName("Buka atau tutup histori sinkronisasi SATUSEHAT");
        judul.add(histori, BorderLayout.CENTER);
        judul.add(buka, BorderLayout.EAST);

        JPanel isi = new JPanel(new BorderLayout(12, 0));
        isi.setOpaque(false);
        isi.add(ringkasanAlurIgd, BorderLayout.CENTER);
        JButton detail = button("Buka Respon API", Color.WHITE, BLUE);
        detail.addActionListener(e -> showApi());
        isi.add(detail, BorderLayout.EAST);
        isi.setVisible(false);
        buka.addActionListener(e -> {
            isi.setVisible(buka.isSelected());
            buka.setText(buka.isSelected() ? "Tutup" : "Buka");
            panel.revalidate();
        });
        panel.add(judul, BorderLayout.NORTH);
        panel.add(isi, BorderLayout.CENTER);
        return panel;
    }

    private void siapkanTampilanIgd(){
        rincianIgd.clear();
        identitasIgd.clear();
        ikhtisarReviewIgd.clear();
        JPanel domisili = kelompokBacaIgd(2, identitasIgd, "provinsi", "Provinsi", "kota", "Kabupaten / kota",
                "kecamatan", "Kecamatan", "kelurahan", "Kelurahan / desa");
        kolomDokterKlinis.setVisible(false);
        kolomAsalKlinis.setVisible(false);
        keluhanIgd.remove(1);
        keluhanIgd.remove(0);
        keluhanIgd.setPreferredSize(new Dimension(320, 101));
        keluhanIgd.setMinimumSize(new Dimension(160, 101));
        kolomKodeKelompok.setVisible(false);
        kelompokPilihan.setVisible(false);
        kelompokManual.setVisible(false);
        JPanel detail = vertical();
        JPanel awal = gridIgd(2);
        awal.add(kolomBacaIgd(rincianIgd,"jenis_rujukan","Jenis rujukan"));
        awal.add(kelompokBacaIgd(2,rincianIgd,"tanggal_rujukan","Tanggal rujukan","jam_rujukan","Jam (WITA)"));
        detail.add(awal);
        detail.add(Box.createVerticalStrut(10));
        JPanel asal = gridIgd(2);
        asal.add(kolomBacaIgd(rincianIgd,"asal_rs","Faskes asal"));
        asal.add(new JLabel());
        detail.add(asal);

        kartuFaskesTujuanIgd = kartuFaskesIgd();
        igdLayout.isi(SatuSehatRujukanIgdLayout.PASIEN, biodataIgd(domisili), pencarianIgd(), referensiIgd());
        igdLayout.isi(SatuSehatRujukanIgdLayout.KLINIS, kartuJenisIgd(), kartuAnamnesisIgd(), kartuVitalIgd(),
                kartuKondisiIgd(), kartuLampiranIgd(), kartuTerapiIgd(), kartuDiagnosis);
        kartuCariRanap = buatKartuCariRanap();
        kartuKonfirmasiRanap = buatKartuKonfirmasiRanap();
        kartuWilayahRanap = buatKartuWilayahRanap();
        igdLayout.isi(SatuSehatRujukanIgdLayout.RUJUKAN, kartuIgd("truck", "Detail Rujukan", detail), kartuKriteriaIgd,
                kartuCariRanap, kartuWilayahRanap, kartuKonfirmasiRanap, kartuFaskesTujuanIgd, kartuTransportIgd());
        igdLayout.isi(SatuSehatRujukanIgdLayout.REVIEW, ikhtisarIgd(), halamanLama[2], halamanLama[3]);
        if(ringkasanAlurIgd.getParent()==null)igdLayout.pasangRiwayat(riwayatIgd());
        judulKartuKlinisIgd(identitasSatusehat,"Identitas SATUSEHAT",true,"hospital");
        judulKartuKlinisIgd(kartuDiagnosis,"Diagnosis & Kriteria Rujukan",true,"stetho");
    }

    private void pasangSusunanRujukan(boolean igd){
        if (!susunanIgdTerpasang) {
            siapkanTampilanIgd();
            susunanIgdTerpasang = true;
        }
        kartuRingkasHeader.setVisible(false);
        kartuPencarianPasien.setVisible(igd);
        mdcRanap.setVisible(!igd);
        diagnosisMappingInfo.setVisible(!igd && !diagnosisMappingInfo.getText().isEmpty());
        pilihBanyakRanap.setVisible(!igd);
        fields.get("diagnosis_name").setEnabled(visit != null && !busy && !tugasRujukanDikirim() && (igd || mdcDiagnosisRanap > 0));
        chooseDiagnosis.setEnabled(fields.get("diagnosis_name").isEnabled() && !preview);
        infoHasilRanap.setVisible(!igd);
        rincianKamarRanap.setVisible(!igd);
        boolean selesai = tugasRujukanDikirim();
        kartuCariRanap.setVisible(!igd && !selesai && langkahFaskesRanap == LangkahFaskes.RINGKASAN);
        kartuWilayahRanap.setVisible(!igd && !selesai && langkahFaskesRanap != LangkahFaskes.RINGKASAN);
        kartuKonfirmasiRanap.setVisible(!igd && !selesai && langkahFaskesRanap == LangkahFaskes.KONFIRMASI);
        kartuFaskesTujuanIgd.setVisible(igd || selesai || langkahFaskesRanap == LangkahFaskes.HASIL);
        sinkronJenisIgd = true;
        try {
            jenisRujukanIgd.setSelectedIndex(igd ? 0 : 1);
            jenisRujukanIgd.setEnabled(visit != null && !busy && !tugasRujukanDikirim());
        } finally {
            sinkronJenisIgd = false;
        }
    }

    private void fokusIdentitasPasien() {
        SwingUtilities.invokeLater(() -> {
            if (visit != null && igdLayout.tahap() == SatuSehatRujukanIgdLayout.PASIEN
                    && kartuIdentitasPasien.isShowing()) {
                kartuIdentitasPasien.requestFocusInWindow();
            }
        });
    }

    private void bukaTahapIgd(int tahap){
        if (visit == null || busy) return;
        if (criteriaTable != null && criteriaTable.isEditing() && !criteriaTable.getCellEditor().stopCellEditing()) return;
        igdLayout.buka(tahap);
        refresh();
    }

    private void perbaruiIsiIgd(){
        if(!susunanIgdTerpasang||visit==null||draft==null)return;
        String[] kunci={"nama","rm","nik","jk","lahir","tempat","hp"};
        String[] nilai={visit.name,visit.noRm,visit.patientNik,visit.sex,visit.birthDate,visit.birthPlace,visit.phone};
        for(int i=0;i<kunci.length;i++) isiKolomBacaIgd(identitasIgd,kunci[i],nilai[i]);
        if (!alamatPasienIgd.getText().equals(visit.address)) {
            alamatPasienIgd.setText(visit.address);
            alamatPasienIgd.setCaretPosition(0);
        }
        ringkasanAlurIgd.setText(or(lastApiAction,"Belum ada sinkronisasi pada sesi ini."));
        List<String> kriteria=new ArrayList<>();
        for(int i=0;i<criteriaModel.getRowCount();i++){
            if(isAreaCriterionForRow(i)||!"boolean".equalsIgnoreCase(str(criteriaModel.getValueAt(i,2))))continue;
            if("Ya".equals(normalizeBooleanAnswer(str(criteriaModel.getValueAt(i,3)))))kriteria.add(str(criteriaModel.getValueAt(i,1)));
        }
        jumlahKriteriaIgd.setText(kriteria.size()+" dipilih");
        String tujuan="";
        for(int i=0;i<candidateModel.getRowCount();i++)if(Boolean.TRUE.equals(candidateModel.getValueAt(i,0))){
            tujuan=str(candidateModel.getValueAt(i,2));
            break;
        }
        tujuan=or(draft.get("selected_org_name"),tujuan);
        ringkasanKandidatIgd.setText(or(tujuan,"Belum dipilih"));
        perbaruiRincianIgd();
        if (!modeIgd()) perbaruiPencarianRanap();
        String tujuanFinal = draft.get("selected_org_name");
        List<String> tujuanPilihan = new ArrayList<>();
        List<String> jarakPilihan = new ArrayList<>();
        for (SatuSehatRujukanIGDRanapApi.Candidate kandidat : collectCandidates()) {
            if (tujuanFinal.isEmpty() ? kandidat.selected : kandidat.orgId.equals(draft.get("selected_org_id"))) {
                tujuanPilihan.add(kandidat.name);
                if (!kandidat.distance.isEmpty()) jarakPilihan.add(kandidat.distance);
            }
        }
        isiKolomBacaIgd(ikhtisarReviewIgd, "nama", visit.name);
        isiKolomBacaIgd(ikhtisarReviewIgd, "nik", visit.patientNik);
        isiKolomBacaIgd(ikhtisarReviewIgd, "rm", visit.noRm);
        isiKolomBacaIgd(ikhtisarReviewIgd, "jk", visit.sex);
        isiKolomBacaIgd(ikhtisarReviewIgd, "lahir", visit.birthDate);
        isiKolomBacaIgd(ikhtisarReviewIgd, "jaminan", str(jaminanIgd.getSelectedItem()));
        isiKolomBacaIgd(ikhtisarReviewIgd, "jenis", labelJenisRujukan());
        isiKolomBacaIgd(ikhtisarReviewIgd, "diagnosa", (value("diagnosis_code") + "  " + value("diagnosis_name")).trim());
        isiKolomBacaIgd(ikhtisarReviewIgd, "dokter", value("doctor"));
        isiKolomBacaIgd(ikhtisarReviewIgd, "petugas", petugasTampilIgd().nama);
        isiKolomBacaIgd(ikhtisarReviewIgd, "tujuan", or(tujuanFinal, String.join(" · ", tujuanPilihan)));
        isiKolomBacaIgd(ikhtisarReviewIgd, "jarak", String.join(" · ", jarakPilihan));
        isiKolomBacaIgd(ikhtisarReviewIgd, "transport", labelTransportIgd());
        Map<String,String> vital = vitalIgd.nilaiRingkas();
        vitalReview.forEach((key, label) -> label.setText(key + "   " + or(str(vital.get(key)), "—")));
        bacaNarasiReview(narasiReview.get("anamnesis"), or(isiIgd("igd_anamnesis"), "—"));
        bacaNarasiReview(narasiReview.get("obat"), or(isiIgd("therapy"), "—"));
        bacaNarasiReview(narasiReview.get("tindakan"), or(isiIgd("igd_tindakan_ringkas"), or(draft.get("procedures"), "—")));
        bacaNarasiReview(narasiReview.get("kondisi"), or(value("clinical"), "—"));
        bacaNarasiReview(narasiReview.get("hasil_lab"), or(isiIgd("hasil_lab"), "—"));
        bacaNarasiReview(narasiReview.get("hasil_radiologi"), or(isiIgd("hasil_radiologi"), "—"));
        Pendekatan pendekatan = pendekatanTerpilih();
        String keteranganKriteria = modeIgd() ? String.join("\n", kriteria)
                : pendekatan == Pendekatan.PILIH ? "" : pendekatan.toString();
        if (!modeIgd() && pendekatan == Pendekatan.TINDAKAN && !str(tindakanRanap.getText()).isEmpty()) {
            keteranganKriteria += "\nICD-9-CM  " + tindakanRanap.getText();
        }
        String catatan = keteranganKriteria.isEmpty() ? value("reason")
                : keteranganKriteria + (value("reason").isEmpty() ? "" : "\n" + value("reason"));
        if (SatuSehatRujukanIGDRanapApi.transportAmbulans(selectedTransportValue()) && !isiIgd("ambulance_registration").isEmpty())
            catatan += "\nNomor registrasi ambulans: " + isiIgd("ambulance_registration");
        if (modeIgd() && !laporanPilihanIgd().isEmpty())
            catatan += "\nLaporan SATUSEHAT: " + laporanPilihanIgd().size();
        bacaNarasiReview(reviewIgd, or(catatan.trim(), "—"));
        halamanLama[2].setVisible(tugasRujukanDikirim());
        halamanLama[3].setVisible(tugasRujukanDikirim()&&tahapSelesai()[2]);
    }

    private void siapkanAksiRincianIgd() {
        cariPasienIgd.setIcon(new LineIcon("search", Color.WHITE, 16));
        cariPasienIgd.addActionListener(e -> cariPasienDariIgd());
        pencarianPasienIgd.addActionListener(e -> cariPasienDariIgd());
        pilihLaporanIgd.addActionListener(e -> bukaPilihanLaporanIgd());
        cariFaskesRanap.addActionListener(e -> bukaPencarianRanap(LangkahFaskes.KONFIRMASI, kartuKonfirmasiRanap));
        gantiKriteriaRanap.addActionListener(e -> {
            bukaTahapIgd(SatuSehatRujukanIgdLayout.KLINIS);
            focusCriteriaCard();
        });
        cariFaskesMampuRanap.addActionListener(e -> {
            if (criteriaModel.getRowCount() == 0 && siapMuatKriteria()) {
                doCekKriteria();
                return;
            }
            doCariKandidat();
        });
        alamatFaskesJeda.setRepeats(false);
        kartuDaftarIgd.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) jadwalkanAlamatFaskes();
        });
        styleToggle(pilihBanyakRanap, false);
        pilihBanyakRanap.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        rincianKamarRanap.addActionListener(e -> bukaRincianKandidatRanap());
        pilihBanyakRanap.addActionListener(e -> {
            if (pilihBanyakRanap.isSelected()) return;
            SatuSehatRujukanIGDRanapApi.Candidate utama = tujuanSaatIniIgd();
            if (utama == null) return;
            for (int i = 0; i < candidateModel.getRowCount(); i++) {
                if (!utama.orgId.equals(str(candidateModel.getValueAt(i, 1)))) continue;
                batasiSatuKandidat(i);
                tandaiDrafBerubah();
                refresh();
                break;
            }
        });
        jaminanIgd.setName("jaminan_igd");
        modaIgd.setName("transport_igd");
        for (JComboBox<String> pilihan : java.util.Arrays.asList(jaminanIgd,modaIgd)) {
            pilihan.setBackground(Color.WHITE);
            pilihan.setFont(BODY);
            BPJSRujukanInput.dropdown(pilihan, INPUT_ARC, FIELD_LINE, BLUE, INPUT_DISABLED);
        }
        jaminanIgd.addActionListener(e -> perubahanIsianIgd());
        modaIgd.addActionListener(e -> {
            if (!restoring) modaLamaIgd = "";
            perubahanIsianIgd();
        });
        tundaIhsPetugasIgd.setRepeats(false);
        ihsPetugasIgd.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && ihsPetugasIgd.isShowing())
                tundaIhsPetugasIgd.restart();
        });
        pencarianFaskesIgd.setName("cari_faskes_igd");
        pencarianFaskesIgd.getAccessibleContext().setAccessibleName("Cari kandidat faskes");
        pencarianFaskesIgd.getDocument().addDocumentListener(listener(this::saringFaskesIgd));
        lepasFaskesIgd.addActionListener(e -> {
            if (busy || tugasRujukanDikirim()) return;
            for (int i = 0; i < candidateModel.getRowCount(); i++) {
                if (Boolean.TRUE.equals(candidateModel.getValueAt(i, 0))) {
                    candidateModel.setValueAt(Boolean.FALSE, i, 0);
                    break;
                }
            }
        });
        perbaruiFaskesIgd.addActionListener(e -> {
            if (modeIgd()) doCariKandidat();
            else bukaPencarianRanap(LangkahFaskes.KONFIRMASI, kartuKonfirmasiRanap);
        });
        jenisRujukanIgd.setName("jenis_rujukan_igd");
        jenisRujukanIgd.setFont(BODY);
        jenisRujukanIgd.setBackground(Color.WHITE);
        jenisRujukanIgd.setAlignmentX(Component.LEFT_ALIGNMENT);
        jenisRujukanIgd.setPreferredSize(new Dimension(220, TINGGI_INPUT));
        jenisRujukanIgd.setMaximumSize(new Dimension(Integer.MAX_VALUE, TINGGI_INPUT));
        BPJSRujukanInput.dropdown(jenisRujukanIgd, INPUT_ARC, FIELD_LINE, BLUE, INPUT_DISABLED);
        jenisRujukanIgd.addActionListener(e -> {
            if (sinkronJenisIgd || busy || visit == null || tugasRujukanDikirim()) return;
            SatuSehatRujukanIGDRanapDraft.Jenis tujuan = jenisRujukanIgd.getSelectedIndex() == 1
                    ? SatuSehatRujukanIGDRanapDraft.Jenis.RANAP : SatuSehatRujukanIGDRanapDraft.Jenis.IGD;
            memilihJenisIgd = true;
            try {
                setJenis(tujuan);
            } finally {
                memilihJenisIgd = false;
            }
        });
    }

    private void cariPasienDariIgd() {
        if (!modeIgd() || visit == null || busy || preview || visit.clinicCode.isEmpty()) return;
        String identitas = pencarianPasienIgd.getText().trim();
        if (!SatuSehatRujukanIGDRanapRepository.kataKunciPasienIgd(identitas)) {
            toast("Isi nomor RM atau NIK yang lengkap.", true);
            return;
        }
        String poli = visit.clinicCode;
        setBusy(true, "Mencari kunjungan pasien pada poli IGD ini...");
        new SwingWorker<List<SatuSehatRujukanIGDRanapRepository.KunjunganIgd>, Void>() {
            @Override protected List<SatuSehatRujukanIGDRanapRepository.KunjunganIgd> doInBackground() throws Exception {
                return repository.cariKunjunganIgd(poli, identitas);
            }

            @Override protected void done() {
                try {
                    List<SatuSehatRujukanIGDRanapRepository.KunjunganIgd> hasil = get();
                    setBusy(false, "Pencarian kunjungan selesai.");
                    if (hasil.isEmpty()) {
                        toast("Kunjungan dengan RM atau NIK tersebut tidak ditemukan pada poli IGD ini.", true);
                        return;
                    }
                    Object pilih = JOptionPane.showInputDialog(SatuSehatRujukanIGDRanapPanel.this,
                            "Pilih kunjungan pasien yang akan dirujuk.", "Kunjungan IGD",
                            JOptionPane.PLAIN_MESSAGE, null, hasil.toArray(), hasil.get(0));
                    if (pilih instanceof SatuSehatRujukanIGDRanapRepository.KunjunganIgd) {
                        String noRawat = ((SatuSehatRujukanIGDRanapRepository.KunjunganIgd) pilih).noRawat;
                        if (!noRawat.equals(visit.noRawat)) loadVisit(noRawat, SatuSehatRujukanIGDRanapDraft.Jenis.IGD);
                    }
                } catch (Exception ex) {
                    setBusy(false, "Pencarian kunjungan gagal.");
                    failure("Cari pasien IGD", ex);
                }
            }
        }.execute();
    }

    private List<String> laporanPilihanIgd() {
        String refs = draft.get("igd_laporan");
        return refs.isEmpty() ? java.util.Collections.emptyList() : java.util.Arrays.asList(refs.split("\\R"));
    }

    private void bukaPilihanLaporanIgd() {
        if (busy || preview || !modeIgd() || visit == null || tugasRujukanDikirim()
                || visit.ihs.isEmpty() || visit.encounter.isEmpty()) return;
        String pasien = visit.ihs, encounter = visit.encounter;
        setBusy(true, "Memuat laporan final dari SATUSEHAT...");
        new SwingWorker<Map<String, String>, Void>() {
            @Override protected Map<String, String> doInBackground() throws Exception {
                return apiClient.cariLaporanIgd(pasien, encounter);
            }

            @Override protected void done() {
                try {
                    Map<String, String> laporan = get();
                    rememberApi("Lampiran IGD / DiagnosticReport");
                    setBusy(false, "Pencarian laporan selesai.");
                    List<String> dipilih = laporanPilihanIgd();
                    if (laporan.isEmpty() && dipilih.isEmpty()) {
                        toast("Belum ada laporan final yang cocok dengan kunjungan ini.", true);
                        return;
                    }
                    Map<String, JCheckBox> opsi = new LinkedHashMap<>();
                    JPanel daftar = vertical();
                    for (String ref : dipilih) {
                        if (!laporan.containsKey(ref))
                            laporan.put(ref, "Laporan sebelumnya belum dapat diverifikasi • " + ref);
                    }
                    for (Map.Entry<String, String> item : laporan.entrySet()) {
                        JCheckBox box = new JCheckBox(item.getValue(), dipilih.contains(item.getKey()));
                        box.putClientProperty("html.disable", Boolean.TRUE);
                        box.setOpaque(false);
                        box.setFont(BODY);
                        opsi.put(item.getKey(), box);
                        daftar.add(box);
                    }
                    JScrollPane layar = scroll(daftar);
                    layar.setPreferredSize(new Dimension(590, Math.min(310, 45 + 30 * laporan.size())));
                    int aksi = JOptionPane.showConfirmDialog(SatuSehatRujukanIGDRanapPanel.this,
                            layar, "Pilih laporan pendukung", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
                    if (aksi == JOptionPane.OK_OPTION) {
                        List<String> pilihan = new ArrayList<>();
                        for (Map.Entry<String, JCheckBox> item : opsi.entrySet())
                            if (item.getValue().isSelected()) pilihan.add(item.getKey());
                        if (!dipilih.equals(pilihan)) {
                            draft.set("igd_laporan", String.join("\n", pilihan));
                            perubahanIsianIgd();
                        }
                    }
                } catch (Exception ex) {
                    rememberApi("Lampiran IGD / DiagnosticReport", true);
                    setBusy(false, "Pencarian laporan gagal.");
                    failure("Muat laporan IGD", ex);
                }
            }
        }.execute();
    }

    private SatuSehatRujukanIGDRanapApi.Candidate tujuanSaatIniIgd() {
        if (draft == null) return null;
        SatuSehatRujukanIGDRanapApi.Candidate pertama = null;
        for (SatuSehatRujukanIGDRanapApi.Candidate c : collectCandidates()) {
            if (c.orgId.isEmpty()) continue;
            if (c.orgId.equals(draft.get("selected_org_id"))) return c;
            if (c.selected && pertama == null) pertama = c;
        }
        if (!modeIgd() && !sorotanRanap.isEmpty() && draft.get("selected_org_id").isEmpty()) {
            for (SatuSehatRujukanIGDRanapApi.Candidate c : collectCandidates()) {
                if (c.selected && c.orgId.equals(sorotanRanap)) return c;
            }
        }
        return pertama;
    }

    private void pilihFaskesIgd(String id) {
        if (id.isEmpty() || busy || draft == null || tugasRujukanDikirim()) return;
        for (int i = 0; i < candidateModel.getRowCount(); i++) {
            if (!id.equals(str(candidateModel.getValueAt(i, 1)))) continue;
            boolean pilih = modeIgd() || !pilihBanyakRanap.isSelected() || !Boolean.TRUE.equals(candidateModel.getValueAt(i, 0));
            sorotanRanap = pilih ? id : "";
            candidateModel.setValueAt(pilih, i, 0);
            return;
        }
    }

    private void saringFaskesIgd() {
        if (draft == null) return;
        kartuDaftarIgd.isi(collectCandidates(), pencarianFaskesIgd.getText(), !modeIgd(), !busy && !tugasRujukanDikirim());
        jadwalkanAlamatFaskes();
    }

    private void jadwalkanAlamatFaskes() {
        if (!preview && !busy && draft != null && pemuatanAlamatFaskes == null
                && kartuDaftarIgd != null && kartuDaftarIgd.isShowing()) alamatFaskesJeda.restart();
    }

    private void muatAlamatTerlihat() {
        if (preview || busy || draft == null || pemuatanAlamatFaskes != null || !kartuDaftarIgd.isShowing()) return;
        Set<String> urutan = new java.util.LinkedHashSet<>();
        SatuSehatRujukanIGDRanapApi.Candidate tujuan = tujuanSaatIniIgd();
        if (tujuan != null) urutan.add(tujuan.orgId);
        urutan.addAll(kartuDaftarIgd.kandidatDalamLayar());

        Map<String, SatuSehatRujukanIGDRanapApi.Candidate> antrian = new LinkedHashMap<>();
        for (String id : urutan) {
            SatuSehatRujukanIGDRanapApi.Candidate kandidat = metadataKandidat(id);
            if (kandidat == null || !kandidat.address.isEmpty() || !id.matches("[A-Za-z0-9.-]{1,64}")
                    || !sudahMuatAlamat.add(id)) continue;
            antrian.put(id, kandidat);
            if (antrian.size() == 4) break;
        }
        if (antrian.isEmpty()) return;

        pemuatanAlamatFaskes = new SwingWorker<Map<String, String>, Void>() {
            @Override protected Map<String, String> doInBackground() {
                Map<String, String> hasil = new LinkedHashMap<>();
                SatuSehatRujukanIGDRanapApi apiAlamat = new SatuSehatRujukanIGDRanapApi();
                for (String id : antrian.keySet()) {
                    if (isCancelled()) break;
                    try {
                        String alamat = apiAlamat.muatAlamatKandidat(id);
                        if (!alamat.isEmpty()) hasil.put(id, alamat);
                    } catch (Exception ex) {
                        if (ex instanceof InterruptedException || Thread.currentThread().isInterrupted()) break;
                        // Daftar dapat dipakai saat satu Organization gagal dibaca.
                    }
                }
                return hasil;
            }

            @Override protected void done() {
                if (pemuatanAlamatFaskes != this) return;
                pemuatanAlamatFaskes = null;
                try {
                    get().forEach((id, alamat) -> {
                        SatuSehatRujukanIGDRanapApi.Candidate kandidat = antrian.get(id);
                        if (kandidat != metadataKandidat(id)) return;
                        kandidat.address = alamat;
                        cacheAlamatFaskes.put(id, alamat);
                    });
                } catch (Exception ex) {
                    // Nama dan data kandidat tetap berasal dari hasil pencarian aktif.
                }
                saringFaskesIgd();
            }
        };
        pemuatanAlamatFaskes.execute();
    }

    private SatuSehatRujukanIGDRanapApi.Candidate metadataKandidat(String id) {
        for (int i = 0; i < candidateModel.getRowCount(); i++) {
            if (id.equals(str(candidateModel.getValueAt(i, 1)))) {
                return (SatuSehatRujukanIGDRanapApi.Candidate)candidateModel.getValueAt(i, KOLOM_METADATA_KANDIDAT);
            }
        }
        return null;
    }

    private void hentikanPemuatanAlamat() {
        alamatFaskesJeda.stop();
        if (pemuatanAlamatFaskes != null) pemuatanAlamatFaskes.cancel(true);
        pemuatanAlamatFaskes = null;
        sudahMuatAlamat.clear();
    }

    private void perbaruiRincianIgd() {
        isiKolomBacaIgd(identitasIgd, "provinsi", visit.province);
        isiKolomBacaIgd(identitasIgd, "kota", visit.city);
        isiKolomBacaIgd(identitasIgd, "kecamatan", visit.district);
        isiKolomBacaIgd(identitasIgd, "kelurahan", visit.village);
        statusIdentitasIgd.setText(visit.ihs.isEmpty() ? "IHS pasien belum tersedia." : "IHS pasien  •  " + visit.ihs);
        String jenisRujukan = labelJenisRujukan();
        isiKolomBacaIgd(rincianIgd, "jenis_rujukan", jenisRujukan);
        isiKolomBacaIgd(rincianIgd, "asal_rs", or(namaRsAsalIgd, value("origin")));
        String waktu = waktuRujukanIgd();
        String[] bagian = waktu.split(" ",2);
        isiKolomBacaIgd(rincianIgd, "tanggal_rujukan", bagian[0]);
        isiKolomBacaIgd(rincianIgd, "jam_rujukan", bagian.length==2?bagian[1]:"");
        isiKolomBacaIgd(rincianIgd, "prosedur", draft.get("procedures"));
        isiKolomBacaIgd(rincianIgd, "dokter", value("doctor"));
        isiKolomBacaIgd(rincianIgd, "nik_dokter", visit.doctorNik);
        SatuSehatRujukanIGDRanapRepository.PetugasIgd petugas = petugasTampilIgd();
        isiKolomBacaIgd(rincianIgd,"petugas_nama",petugas.nama);
        isiKolomBacaIgd(rincianIgd,"petugas_nik",petugas.nik);
        isiKolomBacaIgd(rincianIgd,"petugas_kontak",petugas.kontak);
        String ihsDokter = value("practitioner_ihs");
        ihsDokterIgd.setText(ihsDokter.isEmpty() ? "IHS dokter belum tersedia" : "IHS dokter  •  " + ihsDokter);
        boolean bolehUbah = !busy && !preview && !tugasRujukanDikirim();
        for (JTextComponent f : isianIgd.values()) f.setEnabled(bolehUbah);
        vitalIgd.bolehUbah(bolehUbah);
        jaminanIgd.setEnabled(bolehUbah);
        modaIgd.setEnabled(bolehUbah);
        kolomIsianIgd.get("ambulance_registration").setVisible(modeIgd()
                && SatuSehatRujukanIGDRanapApi.transportAmbulans(selectedTransportValue()));
        pencarianPasienIgd.setEnabled(modeIgd() && !preview && !busy && !visit.clinicCode.isEmpty());
        cariPasienIgd.setEnabled(pencarianPasienIgd.isEnabled());
        lampiranIgd.setVisible(modeIgd());
        catatanLampiranIgd.setText(modeIgd()
                ? "Teks hasil masuk ke ringkasan CarePlan IGD."
                : "Teks hasil tersimpan di draf SIMRS pada alur Rawat Inap ini.");
        buatDrafKondisi.setEnabled(bolehUbah);
        pilihLaporanIgd.setEnabled(bolehUbah && !visit.ihs.isEmpty() && !visit.encounter.isEmpty());
        int jumlah = laporanPilihanIgd().size();
        statusLaporanIgd.setText(jumlah == 0 ? "Belum ada laporan dipilih" : jumlah + " laporan dipilih");
        SatuSehatRujukanIGDRanapApi.Candidate tujuan = tujuanSaatIniIgd();
        saringFaskesIgd();
        pencarianFaskesIgd.setEnabled(!busy && candidateModel.getRowCount() > 0);
        perbaruiFaskesIgd.setEnabled(bolehUbah && draftAvailable && allCriteriaAnswered());
        lepasFaskesIgd.setEnabled(bolehUbah && adaKandidatDipilih());
        if (tujuan != null) {
            ringkasanKandidatIgd.setText(tujuan.name);
            metrikFaskesIgd.setText(or(tujuan.distance, "Jarak belum tersedia") + "  ·  "
                    + or(tujuan.eta, "Estimasi belum tersedia"));
        } else {
            metrikFaskesIgd.setText("—");
        }
    }

    private static final java.util.regex.Pattern GCS_IGD = java.util.regex.Pattern.compile(
            "(?i)(?:E\\s*([1-4])\\s*V\\s*([1-5])\\s*M\\s*([1-6])|([1-4])\\s*/\\s*([1-5])\\s*/\\s*([1-6]))");

    static String[] komponenGcsIgd(String nilai) {
        java.util.regex.Matcher m = GCS_IGD.matcher(nilai);
        if (!m.matches()) return new String[]{"", "", ""};
        int awal = m.group(1) != null ? 1 : 4;
        return new String[]{m.group(awal), m.group(awal + 1), m.group(awal + 2)};
    }

    private String waktuRujukanIgd() {
        java.time.ZoneId wita = java.time.ZoneId.of("Asia/Makassar");
        String authored = draft.get("referral_authored_on");
        java.time.format.DateTimeFormatter format = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        if (authored.isEmpty()) return java.time.ZonedDateTime.now(wita).format(format);
        try {
            return java.time.OffsetDateTime.parse(authored).atZoneSameInstant(wita).format(format);
        } catch (java.time.format.DateTimeParseException ignored) {
            return authored;
        }
    }

    private String labelTransportIgd() {
        return str(modaIgd.getSelectedItem());
    }

    private String ringkasanKirimIgd(String alasan) {
        List<String> bagian = new ArrayList<>();
        if (!alasan.isEmpty()) bagian.add("Alasan rujukan: " + alasan);
        tambahNarasiIgd(bagian, "Anamnesis", isiIgd("igd_anamnesis"));
        String kondisi = value("clinical");
        if (!kondisi.equals(alasan)) tambahNarasiIgd(bagian, "Ringkasan klinis", kondisi);
        tambahNarasiIgd(bagian, "Terapi / obat yang telah diberikan", isiIgd("therapy"));
        tambahNarasiIgd(bagian, "Tindakan yang telah dilakukan", isiIgd("igd_tindakan_ringkas"));
        tambahNarasiIgd(bagian, "Hasil lab", isiIgd("hasil_lab"));
        tambahNarasiIgd(bagian, "Hasil radiologi", isiIgd("hasil_radiologi"));
        tambahNarasiIgd(bagian, "Pelayanan yang dibutuhkan", value("care"));
        tambahNarasiIgd(bagian, "Tanda vital rujukan", vitalIgd.ringkasan());
        tambahNarasiIgd(bagian, "Petugas pendamping", petugasTampilIgd().nama);
        tambahNarasiIgd(bagian, "Kontak petugas pendamping", petugasTampilIgd().kontak);
        return String.join("\n", bagian);
    }

    private static void tambahNarasiIgd(List<String> bagian, String judul, String isi) {
        if (!isi.isEmpty()) bagian.add(judul + ": " + isi);
    }

    private static void isiKolomBacaIgd(Map<String,JTextField> baris,String kunci,String nilai){
        JTextField field=baris.get(kunci);String teks=or(nilai,"—");
        if(!teks.equals(field.getText())){field.setText(teks);field.setCaretPosition(0);field.setToolTipText(teks);}
    }
    private void initTransportCombo(){
        String[] items=new String[TRANSPORT_OPTIONS.length];
        for(int i=0;i<TRANSPORT_OPTIONS.length;i++)items[i]=i == 0 ? "Pilih transportasi" : TRANSPORT_OPTIONS[i][1];
        transportCombo.setModel(new DefaultComboBoxModel<String>(items));transportCombo.setFont(BODY);transportCombo.setForeground(INK);transportCombo.setBackground(Color.WHITE);
        transportCombo.setMaximumRowCount(10);transportCombo.setName("transport");
        BPJSRujukanInput.dropdown(transportCombo, INPUT_ARC, FIELD_LINE, BLUE, INPUT_DISABLED);
        transportCombo.addActionListener(e->{if(!restoring&&!busy&&draft!=null&&!preview){tandaiDrafBerubah();refreshStatus();}});
    }
    private String selectedTransportValue(){
        return !modaLamaIgd.isEmpty() ? modaLamaIgd : modaIgd.getSelectedIndex() == 1
                ? "49122002|Ambulans" : "74964007|Non Ambulans";
    }
    private void setTransportFromDraft(String value){
        String v=value==null?"":value.trim();
        String code = v.split("\\|",2)[0];
        modaLamaIgd = code.matches("49122002|1285128001|465341007|71783008|90748009|74964007") ? v : "";
        modaIgd.setSelectedIndex(SatuSehatRujukanIGDRanapApi.transportAmbulans(modaLamaIgd) ? 1 : 0);
    }
    private String labelJenisRujukan() {
        return modeIgd() ? "Rujukan Gawat Darurat" : "Rujukan Rawat Inap";
    }

    private boolean modeIgd() {
        return jenis == SatuSehatRujukanIGDRanapDraft.Jenis.IGD;
    }

    private Pendekatan pendekatanTerpilih() {
        return (Pendekatan) pendekatanRujukan.getSelectedItem();
    }

    private Pendekatan jenisKriteriaPendekatan(int row) {
        String teks = str(criteriaModel.getValueAt(row, 1));
        if (isAreaCriterionForRow(row)) return Pendekatan.PILIH;
        String tipe = str(criteriaModel.getValueAt(row, 2));
        String nama = teks.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
        if (isTextCriterion(tipe) && ("tindakan medis".equals(nama) || "tindakan".equals(nama)
                || "icd 9".equals(nama) || "icd 9 cm".equals(nama) || "icd9".equals(nama)
                || "icd9cm".equals(nama) || "kode icd 9 cm".equals(nama)
                || "kode tindakan medis".equals(nama) || "tindakan medis icd 9 cm".equals(nama))) {
            return Pendekatan.TINDAKAN;
        }
        if ("boolean".equalsIgnoreCase(tipe)) {
            if ("terapi".equals(nama) || "pengobatan".equals(nama) || "terapi pengobatan".equals(nama)) {
                return Pendekatan.TERAPI;
            }
            if ("upaya diagnosis".equals(nama) || "upaya diagnosa".equals(nama)
                    || "diagnosis".equals(nama) || "diagnosa".equals(nama)) return Pendekatan.DIAGNOSIS;
        }
        return Pendekatan.PILIH;
    }

    private boolean kriteriaMendukungPendekatan(Pendekatan pilihan) {
        if (pilihan == Pendekatan.PILIH) return false;
        EnumSet<Pendekatan> ditemukan = EnumSet.noneOf(Pendekatan.class);
        for (int i = 0; i < criteriaModel.getRowCount(); i++) {
            Pendekatan jenis = jenisKriteriaPendekatan(i);
            if (jenis != Pendekatan.PILIH && !ditemukan.add(jenis)) return false;
        }
        return ditemukan.contains(pilihan);
    }

    private int barisTindakanRanap() {
        if (!kriteriaMendukungPendekatan(Pendekatan.TINDAKAN)) return -1;
        for (int i = 0; i < criteriaModel.getRowCount(); i++) {
            if (jenisKriteriaPendekatan(i) == Pendekatan.TINDAKAN) return i;
        }
        return -1;
    }

    private List<String[]> cariTindakanRanap(String kata) throws IOException {
        int nomorKelompok = nomorKelompokTindakanRanap;
        List<String[]> hasil = new ArrayList<>();
        if (nomorKelompok <= 0) return hasil;
        String pencarian = kata.matches("\\d{3,4}") ? kata.substring(0, 2) + "." + kata.substring(2) : kata;
        for (Map.Entry<String, String> item : RujukanKompetensiIcd9.cari(nomorKelompok, pencarian)) {
            hasil.add(new String[]{item.getKey(), item.getValue()});
            if (hasil.size() == 24) break;
        }
        return hasil;
    }

    private void pilihTindakanRanap(String kode, String nama) {
        int baris = barisTindakanRanap();
        if (!tindakanRanap.isEnabled() || baris < 0 || pendekatanTerpilih() != Pendekatan.TINDAKAN) return;
        kodeTindakanDitampilkan = kode;
        saranTindakanRanap.tampilkanPilihan(kode + " - " + nama);
        criteriaModel.setValueAt(kode, baris, 3);
    }

    private void aturKriteriaRanap(boolean dapatUbah) {
        Pendekatan pilihan = pendekatanTerpilih();
        boolean tindakan = !modeIgd() && pilihan == Pendekatan.TINDAKAN;
        int baris = tindakan ? barisTindakanRanap() : -1;
        SatuSehatRujukanKompetensiData.Kelompok kelompok = kelompokTerpilih();
        nomorKelompokTindakanRanap = tindakan && kelompok != null ? kelompok.nomorWorkbook : 0;
        boolean adaKelompok = nomorKelompokTindakanRanap > 0;
        barisTindakanRanap.setVisible(tindakan);
        tindakanRanap.setEnabled(dapatUbah && tindakan && baris >= 0 && adaKelompok);
        String kode = baris < 0 ? "" : str(criteriaModel.getValueAt(baris, 3));
        if (!kode.equals(kodeTindakanDitampilkan)
                || ((baris < 0 || !adaKelompok) && saranTindakanRanap.sedangDiketik())) {
            kodeTindakanDitampilkan = kode;
            saranTindakanRanap.tampilkanPilihan(kode);
        }
        String pesan = "";
        if (!modeIgd() && pilihan != Pendekatan.PILIH && criteriaModel.getRowCount() > 0
                && !kriteriaMendukungPendekatan(pilihan)) {
            pesan = "Kriteria ini belum tersedia pada respons SATUSEHAT.";
        } else if (tindakan && !adaKelompok && !tugasRujukanDikirim()) {
            pesan = "Pilih Kelompok Layanan untuk mencari tindakan medis.";
        }
        statusTindakanRanap.setText(pesan);
        statusTindakanRanap.setVisible(!pesan.isEmpty());
        kriteriaTambahanRanap.setVisible(criteriaTable.getRowCount() > 0);
    }

    private void isiJawabanPendekatan(Pendekatan sebelumnya) {
        Pendekatan pilihan = pendekatanTerpilih();
        boolean otomatis = kriteriaMendukungPendekatan(pilihan);
        boolean ubahJawabanLama = kriteriaMendukungPendekatan(sebelumnya);
        if (!otomatis && !ubahJawabanLama) return;
        boolean awal = restoring;
        restoring = true;
        try {
            for (int i = 0; i < criteriaModel.getRowCount(); i++) {
                Pendekatan jawaban = jenisKriteriaPendekatan(i);
                if (jawaban == Pendekatan.PILIH) continue;
                if (jawaban == Pendekatan.TINDAKAN) {
                    if ((otomatis && pilihan != Pendekatan.TINDAKAN) || (!otomatis && sebelumnya == Pendekatan.TINDAKAN)) {
                        criteriaModel.setValueAt("", i, 3);
                    }
                } else {
                    criteriaModel.setValueAt(otomatis ? (jawaban == pilihan ? "Ya" : "Tidak") : "", i, 3);
                }
            }
        } finally {
            restoring = awal;
        }
    }

    private void pilihPendekatanRujukan() {
        if (modeIgd() || restoring || busy || preview || draft == null || tugasRujukanDikirim()) return;
        Pendekatan pilihan = pendekatanTerpilih();
        Pendekatan sebelumnya = Pendekatan.dariDraf(draft.get("referral_approach"));
        if (pilihan == sebelumnya) return;
        if (pilihan == Pendekatan.PILIH) {
            restoring = true;
            try {
                pendekatanRujukan.setSelectedItem(sebelumnya);
            } finally {
                restoring = false;
            }
            return;
        }
        if (criteriaTable.isEditing()) criteriaTable.getCellEditor().cancelCellEditing();
        draft.set("referral_approach", pilihan.name());
        kosongkanKandidatRanap();
        isiJawabanPendekatan(sebelumnya);
        tandaiDrafBerubah();
        updateWorkflowLabels();
        selectedStage = 0;
        langkahFaskesRanap = LangkahFaskes.RINGKASAN;
        refresh();
        muatKriteriaOtomatis();
    }

    private boolean siapMuatKriteria() {
        return !restoring && !busy && !preview && draftAvailable && draft != null && visit != null
                && !tugasRujukanDikirim() && (modeIgd() || pendekatanTerpilih() != Pendekatan.PILIH)
                && !str(visit.ihs).isEmpty() && !str(visit.encounter).isEmpty()
                && !value("diagnosis_code").isEmpty() && !saranDiagnosa.sedangDiketik();
    }

    private void muatKriteriaOtomatis() {
        if (!siapMuatKriteria() || criteriaModel.getRowCount() > 0
                || !draft.get("task_candidate_id").isEmpty()) return;
        doCekKriteria();
    }

    private void handleCriteriaAnswerChange(javax.swing.event.TableModelEvent e){
        if(restoring||busy||draft==null||preview)return;
        tandaiDrafBerubah();refreshStatus();
        if(e.getColumn()!=javax.swing.event.TableModelEvent.ALL_COLUMNS&&e.getColumn()!=3)return;
        SwingUtilities.invokeLater(this::refresh);
    }

    private boolean allCriteriaAnswered(){
        if(criteriaModel.getRowCount()==0)return false;
        Pendekatan pilihan = pendekatanTerpilih();
        boolean igd = modeIgd();
        if (!igd && (!kriteriaMendukungPendekatan(pilihan)
                || (pilihan == Pendekatan.TINDAKAN && saranTindakanRanap.sedangDiketik()))) return false;
        boolean prosedurTidakDipakai = !igd && pilihan != Pendekatan.TINDAKAN;
        boolean adaPertanyaan = false, adaCheckbox = false, kriteriaDipilih = false;
        for(int i=0;i<criteriaModel.getRowCount();i++){
            if (igd && isAreaCriterionForRow(i)) continue;
            if (prosedurTidakDipakai && jenisKriteriaPendekatan(i) == Pendekatan.TINDAKAN) continue;
            String type=str(criteriaModel.getValueAt(i,2));
            if ("display".equalsIgnoreCase(type)) continue;
            adaPertanyaan = true;
            String answer=str(criteriaModel.getValueAt(i,3)).trim();
            if("boolean".equalsIgnoreCase(type)){
                String normalized=normalizeBooleanAnswer(answer);
                if(igd){
                    adaCheckbox=true;
                    kriteriaDipilih|="Ya".equals(normalized);
                }else if(!"Ya".equalsIgnoreCase(normalized)&&!"Tidak".equalsIgnoreCase(normalized))return false;
            }else if(answer.isEmpty())return false;
        }
        return !igd || (adaPertanyaan && (!adaCheckbox || kriteriaDipilih));
    }
    private void applyCandidateFilter(){
        if(candidateSorter==null)return;
        String q=candidateSearchField.getText()==null?"":candidateSearchField.getText().trim();
        if(q.isEmpty()){candidateSorter.setRowFilter(null);return;}
        final String needle=q.toLowerCase(java.util.Locale.ENGLISH);
        candidateSorter.setRowFilter(new javax.swing.RowFilter<DefaultTableModel,Integer>(){
            @Override public boolean include(javax.swing.RowFilter.Entry<? extends DefaultTableModel,? extends Integer> entry){
                for (int c = 1; c < KOLOM_METADATA_KANDIDAT; c++) {
                    if (c == KOLOM_NAMA_KAMAR && !tampilkanKolomKamar) continue;
                    Object v=entry.getValue(c);
                    if(v!=null&&String.valueOf(v).toLowerCase(java.util.Locale.ENGLISH).contains(needle))return true;
                }
                return false;
            }
        });
    }
    private void focusCandidateSearch(){
        SwingUtilities.invokeLater(new Runnable(){@Override public void run(){
            JTextField cari = pencarianFaskesIgd;
            if(cari.isShowing()&&cari.isEnabled()){
                cari.requestFocusInWindow();cari.selectAll();
            }
        }});
    }
    private void handleCandidateSelectionChange(javax.swing.event.TableModelEvent e) {
        if (restoring || candidateSelectionAdjusting || busy || draft == null || preview || tugasRujukanDikirim()) return;
        int row = e.getFirstRow();
        if (e.getColumn() == 0 && row >= 0 && row < candidateModel.getRowCount()
                && Boolean.TRUE.equals(candidateModel.getValueAt(row, 0))
                && (modeIgd() || !pilihBanyakRanap.isSelected())) {
            batasiSatuKandidat(row);
        }
        tandaiDrafBerubah();
        refresh();
    }

    private void batasiSatuKandidat(int pertahankan) {
        candidateSelectionAdjusting = true;
        try {
            for (int i = 0; i < candidateModel.getRowCount(); i++) {
                if (i != pertahankan && Boolean.TRUE.equals(candidateModel.getValueAt(i, 0))) {
                    candidateModel.setValueAt(Boolean.FALSE, i, 0);
                }
            }
        } finally {
            candidateSelectionAdjusting = false;
        }
    }

    private JPanel clinical() {
        // Aksi klinis ditempatkan menempel pada field yang relevan agar alurnya jelas.
        chooseDiagnosis.setText("");
        chooseDiagnosis.setIcon(new LineIcon("search",BLUE,16));
        chooseDiagnosis.setToolTipText("Cari diagnosis ICD-10 dari master penyakit Khanza.");
        chooseDiagnosis.getAccessibleContext().setAccessibleName("Cari Diagnosa");
        chooseSpeciality.setIcon(new LineIcon("search",BLUE,16));
        chooseSpeciality.setToolTipText("Pilih kode dan nama dari referensi Clinical Speciality SATUSEHAT.");
        chooseSpeciality.getAccessibleContext().setAccessibleName("Cari Clinical Speciality");
        openEncounter.setIcon(new LineIcon("plus",BLUE,15));
        createCondition.setIcon(new LineIcon("search",BLUE,15));
        openEncounter.setToolTipText("Coba ulang pengisian IHS pasien, IHS dokter/DPJP, Encounter dan ID Condition.");
        createCondition.setToolTipText("Cari Condition diagnosis yang sudah ada; bila belum ada, buat Condition SATUSEHAT.");
        chooseDiagnosis.addActionListener(e -> showDiseasePicker());
        chooseSpeciality.addActionListener(e -> showSpecialityPicker());
        openEncounter.addActionListener(e -> doOpenEncounter());
        createCondition.addActionListener(e -> doOpenEncounter());
        refreshData.setIcon(new LineIcon("reload",BLUE,16));
        refreshData.setToolTipText("Ambil ulang diagnosis, dokter/DPJP, poli/bangsal, Encounter, IHS, Condition, prosedur dan tanda vital terbaru dari database.");
        refreshData.addActionListener(e -> doRefreshData());

        Vertical all=new Vertical();

        JPanel identitas = card("Identitas SATUSEHAT", null);
        identitasSatusehat=identitas;
        identitas.setName("kartu_identitas_satusehat");
        JPanel ids = grid();
        referenceInput(ids,"IHS Pasien",ihsPatientField,null,0,0,2);
        field(ids,practitionerIhsLabel,"practitioner_ihs",2,0,2,false);
        referenceInput(ids,"Encounter",encounterField,openEncounter,0,1,2);
        fieldWithButton(ids,"ID Condition", "condition_id",createCondition,2,1,2);
        identitas.add(ids);
        identitas.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        all.add(identitas);
        all.add(Box.createVerticalStrut(12));

        JPanel summary=card("Ringkasan klinis","Tinjau data kunjungan sebelum digunakan."); summary.setName("kartu_ringkasan"); JPanel grid=grid();
        kartuDiagnosis=summary;gridDiagnosis=grid;
        fieldFixed(grid,"ICD-10","diagnosis_code",0,0,190,9);
        fields.get("diagnosis_code").setEditable(false);
        fieldWithButton(grid,"Dugaan Diagnosis","diagnosis_name",chooseDiagnosis,1,0,3);
        saranDiagnosa = pasangSaranDiagnosa("diagnosis_name");

        JPanel layanan = grid();
        mdcRanap = layanan;
        kolomKodeKelompok = fieldFixed(layanan,"Kode Kelompok Layanan","service_group_code",0,1,160,9);
        fields.get("service_group_code").setEditable(false);
        BPJSRujukanInput.dropdown(kelompokLayanan, INPUT_ARC, FIELD_LINE, BLUE, INPUT_DISABLED);
        kelompokLayanan.setBackground(Color.WHITE);
        kelompokLayanan.setForeground(INK);
        kelompokLayanan.setFont(BODY);
        kelompokLayanan.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focused) {
                if (value instanceof SatuSehatRujukanKompetensiData.Kelompok) {
                    value = ((SatuSehatRujukanKompetensiData.Kelompok) value).nama;
                }
                super.getListCellRendererComponent(list, value, index, selected, focused);
                setFont(BODY);
                return this;
            }
        });
        kelompokPilihan = comboField(layanan,"Kelompok Layanan (MDC)",kelompokLayanan,0,0,4);
        kelompokManual = field(layanan,"Nama Kelompok Layanan","service_group_display",1,1,3,false);
        kelompokManual.setVisible(false);
        JPanel spesialis = grid();
        fieldWithIconButtonFixed(spesialis,"Kode Clinical Speciality","clinical_speciality_code",chooseSpeciality,0,0,174,8);
        field(spesialis,"Nama Clinical Speciality","clinical_speciality_display",1,0,3,false);
        identitas.add(spesialis);

        kolomDokterKlinis = field(grid,doctorLabel,"doctor",0,2,2,false);
        kolomAsalKlinis = field(grid,"Lokasi asal / bangsal","origin",2,2,2,false);
        alasanIgd = field(grid, "Alasan rujukan", "reason", 0, 3, 2, true);
        keluhanIgd = field(grid, "Kondisi umum / keterangan", "clinical", 2, 3, 2, true);
        summary.add(layanan);
        summary.add(grid);
        diagnosisMappingInfo.setAlignmentX(0);
        summary.add(diagnosisMappingInfo);
        summary.setMaximumSize(new Dimension(Integer.MAX_VALUE,Integer.MAX_VALUE));
        all.add(summary);
        all.add(Box.createVerticalStrut(12));

        JPanel need = grid();
        kartuKebutuhan = need;
        kebutuhanIgd = field(need,"Pelayanan / perawatan yang dibutuhkan","care",0,0,4,false);
        kebutuhanTeksIgd = fields.get("care");
        kebutuhanRanap = field(need,"Pelayanan / perawatan yang dibutuhkan (draf SIMRS)","care",0,0,4,true);
        kebutuhanTeksRanap = fields.get("care");
        aturIsianKebutuhan();
        aksiKlinis=clinicalReferences();
        all.add(aksiKlinis);
        all.add(Box.createVerticalStrut(12));
        criteriaCard=createCriteriaCard();
        criteriaCard.setMaximumSize(new Dimension(Integer.MAX_VALUE,Integer.MAX_VALUE));
        summary.add(criteriaCard);
        kartuKriteriaIgd = new RoundPanel(new Color(255, 242, 245), new Color(241, 202, 213), 17);
        kartuKriteriaIgd.setLayout(new BoxLayout(kartuKriteriaIgd, BoxLayout.Y_AXIS));
        kartuKriteriaIgd.setAlignmentX(Component.LEFT_ALIGNMENT);
        kartuKriteriaIgd.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        kartuKriteriaIgd.setName("kartu_kriteria_igd");
        JPanel judulKriteriaIgd=new JPanel(new BorderLayout(10,0));
        judulKriteriaIgd.setOpaque(false);judulKriteriaIgd.setAlignmentX(0);
        JLabel kriteriaJudul = label("Kriteria Kondisi Gawat Darurat SATUSEHAT", STRONG, new Color(145, 38, 68));
        kriteriaJudul.setIcon(SatuSehatRujukanIgdLayout.lencana("pulse", new Color(253, 223, 231), new Color(160, 41, 76)));
        kriteriaJudul.setIconTextGap(10);
        judulKriteriaIgd.add(kriteriaJudul,BorderLayout.CENTER);
        judulKriteriaIgd.add(jumlahKriteriaIgd,BorderLayout.EAST);
        kartuKriteriaIgd.add(judulKriteriaIgd);
        kartuKriteriaIgd.add(Box.createVerticalStrut(7));
        JLabel petunjukKriteriaIgd = label("Centang semua kriteria yang sesuai dengan kondisi pasien.", SMALL, MUTED);
        petunjukKriteriaIgd.setMaximumSize(new Dimension(Integer.MAX_VALUE, petunjukKriteriaIgd.getPreferredSize().height));
        kartuKriteriaIgd.add(petunjukKriteriaIgd);
        kartuKriteriaIgd.add(Box.createVerticalStrut(6));
        kartuKriteriaIgd.add(taskKriteriaIgd);
        kartuKriteriaIgd.add(Box.createVerticalStrut(8));
        kartuKriteriaIgd.add(barisKriteriaIgd);
        all.add(kartuKriteriaIgd);
        return all;
    }
    private JPanel clinicalReferences(){
        // Detail klinis sengaja disembunyikan dari halaman utama agar form tetap ringkas.
        // Metadata tetap disiapkan supaya dialog "Lihat data klinis" dapat menampilkan detail lengkap.
        if(clinicalCaptions.isEmpty()){
            clinicalValue("blood_pressure","TD");clinicalValue("pulse","Nadi");clinicalValue("respiratory_rate","Napas");
            clinicalValue("spo2","SpO2");clinicalValue("temperature","Suhu");clinicalValue("consciousness","Kesadaran");
            clinicalValue("measured_at","Waktu pengukuran");clinicalValue("therapy","Terapi");clinicalValue("procedures","Prosedur / ICD-9-CM");
            clinicalValue("allergies","Alergi");clinicalValue("supporting_documents","Dokumen pendukung");
        }
        JPanel p=flow();p.setName("aksi_lihat_data_klinis");
        clinicalDetails.setName("detail_klinis");clinicalDetails.setIcon(new LineIcon("eye",BLUE,16));
        clinicalDetails.setBorder(BorderFactory.createEmptyBorder(7,10,7,10));
        clinicalDetails.addActionListener(e -> showClinicalDetails());p.add(clinicalDetails);
        refreshData.setName("refresh_data");refreshData.setBorder(BorderFactory.createEmptyBorder(7,10,7,10));p.add(refreshData);
        return p;
    }
    private void aturIsianKebutuhan() {
        boolean igd = modeIgd();
        kebutuhanIgd.setVisible(igd);
        kebutuhanRanap.setVisible(!igd);
        fields.put("care", igd ? kebutuhanTeksIgd : kebutuhanTeksRanap);
    }
    private void referenceInput(JPanel grid,String text,JTextField value,JButton action,int x,int y,int span){
        JPanel box=vertical();JLabel l=label(text,SMALL,MUTED);box.add(l);box.add(Box.createVerticalStrut(6));
        styleInput(value);value.setEditable(false);value.setFocusable(true);value.setName("ref_"+text.toLowerCase().replace(' ','_'));
        InputFrame frame=new InputFrame(value);frame.setAlignmentX(0);frame.add(value,BorderLayout.CENTER);
        if(action!=null){JPanel east=new JPanel(new BorderLayout());east.setOpaque(false);action.setPreferredSize(new Dimension(action.getText()==null||action.getText().trim().isEmpty()?36:Math.max(118,action.getPreferredSize().width),TINGGI_INPUT-2));east.add(action,BorderLayout.CENTER);frame.add(east,BorderLayout.EAST);}
        frame.setPreferredSize(new Dimension(100,TINGGI_INPUT));frame.setMaximumSize(new Dimension(Integer.MAX_VALUE,TINGGI_INPUT));box.add(frame);
        int h=box.getPreferredSize().height;box.setPreferredSize(new Dimension(100*span,h));box.setMinimumSize(new Dimension(70*span,h));
        GridBagConstraints c=new GridBagConstraints();c.gridx=x;c.gridy=y;c.gridwidth=span;c.weightx=span;c.fill=GridBagConstraints.HORIZONTAL;c.anchor=GridBagConstraints.NORTHWEST;c.insets=new Insets(9,0,4,10);grid.add(box,c);
    }
    private JLabel clinicalValue(String key,String caption){
        JLabel l=label(caption+": —",SMALL,MUTED);l.setName("label_"+key);l.setMinimumSize(new Dimension(0,21));
        l.setPreferredSize(new Dimension(120,21));l.setMaximumSize(new Dimension(Integer.MAX_VALUE,21));
        clinicalValues.put(key,l);clinicalCaptions.put(key,caption);return l;
    }
    private void updateClinicalLabels(){
        ihsValue.setText("IHS pasien: "+or(visit.ihs,"belum tersedia"));ihsValue.setToolTipText(ihsValue.getText());
        encounterValue.setText("Encounter: "+or(visit.encounter,"belum tersedia"));encounterValue.setToolTipText(encounterValue.getText());
        ihsPatientField.setText(or(visit.ihs,"belum tersedia"));ihsPatientField.setToolTipText(ihsPatientField.getText());
        encounterField.setText(or(visit.encounter,"belum tersedia"));encounterField.setToolTipText(encounterField.getText());
        for(Map.Entry<String,JLabel> entry:clinicalValues.entrySet()){
            String key=entry.getKey(),value=draft.get(key),unit="";
            if("blood_pressure".equals(key)&&value.matches("[0-9]+\\s*/\\s*[0-9]+"))unit=" mmHg";
            else if(value.matches("[0-9]+([.,][0-9]+)?")){
                if("pulse".equals(key)||"respiratory_rate".equals(key))unit=" /menit";
                else if("spo2".equals(key))unit=" %";else if("temperature".equals(key))unit=" °C";
            }
            String text=clinicalCaptions.get(key)+": "+or(value,"—")+unit;
            JLabel l=entry.getValue();l.putClientProperty("html.disable",Boolean.TRUE);l.setText(text.replaceAll("\\s+"," "));
            l.setToolTipText(text);l.getAccessibleContext().setAccessibleDescription(text);
        }
        clinicalSource.setText(preview?"Data fiktif untuk pratinjau.":"Sumber klinis: draf/database lokal. Workflow API aktif pada Tahap II; data klinis pendukung tidak otomatis dibuat ulang.");
        clinicalSource.setToolTipText("Nilai kosong berarti belum tersedia pada sumber lokal yang dimuat. Buka Lihat detail untuk sumber dan catatan lengkap.");
        loadingNotes.setVisible(!visit.warnings.isEmpty());
        loadingNote.setText(visit.warnings.size()+" catatan pemuatan data — buka Lihat detail.");loadingNote.setToolTipText(String.join("; ",visit.warnings));
    }
    private void showClinicalDetails(){
        if(visit==null||draft==null)return;
        StringBuilder text=new StringBuilder("IHS pasien: ").append(or(visit.ihs,"belum tersedia")).append("\nEncounter: ").append(or(visit.encounter,"belum tersedia")).append("\n\n");
        for(Map.Entry<String,String> entry:clinicalCaptions.entrySet())text.append(entry.getValue()).append(":\n").append(or(draft.get(entry.getKey()),"Belum tersedia pada data yang dimuat.")).append("\n\n");
        text.append("CATATAN PEMUATAN DATA\n").append(sources.getText());
        JTextArea detail=readOnly(16);detail.setText(text.toString());detail.setCaretPosition(0);
        JDialog dialog=new JDialog(SwingUtilities.getWindowAncestor(this),"Detail data klinis",Dialog.ModalityType.APPLICATION_MODAL);
        JPanel content=new JPanel(new BorderLayout(0,12));content.setBackground(Color.WHITE);content.setBorder(BorderFactory.createEmptyBorder(18,18,18,18));
        content.add(scroll(detail),BorderLayout.CENTER);JButton close=button("Tutup",BLUE,Color.WHITE);close.addActionListener(e -> dialog.dispose());content.add(close,BorderLayout.SOUTH);
        dialog.setContentPane(content);dialog.setSize(Math.min(760,Math.max(420,getWidth()-40)),Math.min(580,Math.max(320,getHeight()-40)));dialog.setLocationRelativeTo(this);dialog.setVisible(true);
    }
    /**
     * Refresh sumber data tanpa memakai isi payload draf lama. Data yang berasal dari
     * rekam medis/registrasi ditarik ulang, sedangkan catatan manual rujukan tetap
     * dipertahankan. Workflow lokal direset supaya Task lama tidak dipakai dengan
     * diagnosis/Encounter yang sudah berubah.
     */
    private void doRefreshData(){
        if(preview||busy||visit==null||draft==null)return;
        if(workflowStarted()){
            int ok=JOptionPane.showConfirmDialog(this,
                    "Refresh Data akan mengambil ulang data klinis/registrasi terbaru dan mereset state workflow lokal (Task/Kriteria/Kandidat/CarePlan) agar tidak memakai data lama.\n\nResource yang sudah pernah terkirim ke SATUSEHAT tidak dihapus. Lanjutkan?",
                    "Refresh Data",JOptionPane.YES_NO_OPTION,JOptionPane.WARNING_MESSAGE);
            if(ok!=JOptionPane.YES_OPTION)return;
        }
        final String rawat=visit.noRawat;final SatuSehatRujukanIGDRanapDraft.Jenis kind=jenis;
        final SatuSehatRujukanIGDRanapRepository.PetugasIgd login = visit.petugasIgd;
        setBusy(true,"Mengambil ulang diagnosis, dokter, lokasi, Encounter dan tanda vital...");
        new SwingWorker<SatuSehatRujukanIGDRanapRepository.Visit,Void>(){
            @Override protected SatuSehatRujukanIGDRanapRepository.Visit doInBackground() throws Exception {
                SatuSehatRujukanIGDRanapRepository.Visit terbaru = repository.siapkanIdentitas(repository.loadVisitLokal(rawat, kind, false), apiClient);
                terbaru.petugasIgd = login;
                return terbaru;
            }
            @Override protected void done(){try{SatuSehatRujukanIGDRanapRepository.Visit fresh = get();applyRefreshedVisit(fresh);setBusy(false,"Data sumber terbaru berhasil dimuat.");
                toast("Refresh Data berhasil. Diagnosis, dokter/DPJP, poli/bangsal, Encounter, IHS, Condition, prosedur dan tanda vital dimuat ulang. Kriteria akan dimuat kembali sesuai data terbaru jika pendekatan sudah dipilih.",false);
                tampilkanHasilIdentitas(fresh, false);
                if(!preview&&draftAvailable&&!operator.isEmpty())saveDraft(() -> muatKriteriaOtomatis(),false);
                else muatKriteriaOtomatis();
            }catch(Exception ex){setBusy(false,"Refresh Data gagal. Data sebelumnya tetap tersedia.");failure("Refresh Data",ex);}}
        }.execute();
    }
    private void applyRefreshedVisit(SatuSehatRujukanIGDRanapRepository.Visit fresh){
        if(fresh==null||fresh.draft==null||draft==null)return;
        restoring=true;
        try{
            SatuSehatRujukanIGDRanapDraft keep=draft.copy();
            String[] sourceKeys={"diagnosis_code","diagnosis_name","secondary_diagnosis_code","secondary_diagnosis_name","doctor","origin","procedures","condition_id","secondary_condition_id","practitioner_ihs","blood_pressure","pulse","respiratory_rate","spo2","temperature","consciousness","measured_at","clinical","allergies"};
            for(String k:sourceKeys)keep.set(k,fresh.draft.get(k));
            // Mapping diagnosis harus dihitung ulang dari diagnosis terbaru, bukan diwarisi dari draf.
            keep.set("service_group_system",DEFAULT_SERVICE_GROUP_SYSTEM);keep.set("service_group_code","");keep.set("service_group_display","");
            keep.set("clinical_speciality_code","");keep.set("clinical_speciality_display","");
            // State workflow lokal selalu dikosongkan pada refresh eksplisit.
            String[] workflowKeys={"criteria_state_json","candidate_state_json","approval_state_json","pre_request_signature","candidate_query_signature","task_pre_id","task_candidate_id","task_candidate_response_id","careplan_id","service_request_id","national_referral_number","referral_authored_on","selected_org_id","selected_org_name","selected_approval_task_id"};
            for(String k:workflowKeys)keep.set(k,"");
            {
                for (String key : isianIgd.keySet()) keep.set(key, isiIgd(key));
                if (isiIgd("igd_anamnesis").equals(visit.anamnesis)) {
                    keep.set("igd_anamnesis", fresh.draft.get("igd_anamnesis"));
                }
                String kondisi = value("clinical");
                if (!kondisi.isEmpty() && !kondisi.equals(visit.examination) && !kondisi.equals(visit.clinicalSummary))
                    keep.set("clinical", kondisi);
                keep.set("reason", value("reason"));
                keep.set("care", value("care"));
                keep.set("transport", selectedTransportValue());
                keep.set("igd_jaminan",str(jaminanIgd.getSelectedItem()));
                vitalIgd.simpan(keep,visit);
                if (!fresh.encounter.equals(visit.encounter) || !fresh.ihs.equals(visit.ihs)) keep.set("igd_laporan", "");
            }
            visit=fresh;draft=keep;visit.draft=keep.copy();draftAvailable=fresh.draftAvailable;
            name.setText(fresh.name);rm.setText("No. RM  "+fresh.noRm);rawat.setText("No. Rawat  "+fresh.noRawat);
            String sepText=String.join(", ",fresh.sepNumbers);sep.setText(fresh.sepNumbers.isEmpty()?"SEP belum tercatat":fresh.sepNumbers.size()>1?"SEP: "+fresh.sepNumbers.size()+" nomor tercatat":"SEP  "+sepText);
            muatFieldDraf();
            setTransportFromDraft(draft.get("transport"));applyDefaultReferralArea();applyDiagnosisMapping(true,false);
            restoreWorkflowState();langkahFaskesRanap=LangkahFaskes.RINGKASAN;selectedStage=0;showPage(0);updateClinicalLabels();updateWorkflowLabels();
            String note="Data sumber direfresh langsung dari database, bukan dari payload draf lama. Diagnosis/dokter/lokasi/Encounter/IHS/Condition/prosedur/tanda vital memakai nilai terbaru yang tersedia. Workflow lokal direset pada refresh agar Task lama tidak dipakai untuk data baru.";
            if(!fresh.warnings.isEmpty())note+="\n\n"+String.join("\n",fresh.warnings);sources.setText(note);sources.setCaretPosition(0);
            tandaiDrafBerubah();refreshStatus();refresh();
        }finally{restoring=false;}
    }

    private boolean workflowStarted(){
        if(draft==null)return false;
        return !draft.get("task_pre_id").isEmpty()||!draft.get("task_candidate_id").isEmpty()||!draft.get("careplan_id").isEmpty()||!draft.get("service_request_id").isEmpty();
    }
    private void resetWorkflowForClinicalChange(String reason){
        if(draft==null)return;
        String[] keys={"criteria_state_json","candidate_state_json","approval_state_json","pre_request_signature","candidate_query_signature","task_pre_id","task_candidate_id","task_candidate_response_id","careplan_id","service_request_id","national_referral_number","referral_authored_on","selected_org_id","selected_org_name","selected_approval_task_id"};
        for(String k:keys)draft.set(k,"");
        restoring=true;try{criteriaModel.setRowCount(0);candidateModel.setRowCount(0);approvalModel.setRowCount(0);criteriaGroupId.clear();criteriaGroupText.clear();}finally{restoring=false;}
        if (modeIgd()) tampilkanBarisKriteriaIgd();
        if (!modeIgd()) langkahFaskesRanap = LangkahFaskes.RINGKASAN;
        selectedStage=0;tandaiDrafBerubah();updateWorkflowLabels();refresh();toast(reason+" Workflow rujukan lokal direset agar Task lama tidak dipakai untuk data klinis baru.",true);
    }
    private SatuSehatRujukanSaranDiagnosa pasangSaranDiagnosa(String fieldKey) {
        return new SatuSehatRujukanSaranDiagnosa((JTextField) fields.get(fieldKey),
                kata -> cariDiagnosa(kata, 24, modeIgd()), (kode, nama) -> pilihDiagnosa(kode, nama, this),
                this::modeIgd);
    }

    private List<String[]> cariDiagnosa(String kata, int limit, boolean igd) throws Exception {
        if (!igd) {
            int kelompok = mdcDiagnosisRanap;
            if (kelompok == 0) return java.util.Collections.emptyList();
            List<String[]> hasil = new ArrayList<>();
            for (SatuSehatRujukanIGDRanapRepository.DiseaseItem item : repository.searchDiseases(kata, limit,
                    code -> diagnosisSesuaiMdcRanap(code, kelompok))) {
                hasil.add(new String[]{item.code, item.name});
            }
            return hasil;
        }

        SQLException kendalaMaster = null;
        try {
            List<String[]> hasil = cariDiagnosaMaster(kata, limit, true);
            if (!hasil.isEmpty()) return hasil;
        } catch (SQLException ex) {
            kendalaMaster = ex;
        }
        try {
            return SatuSehatRujukanReferensiDiagnosis.cari(kata, limit);
        } catch (IOException ex) {
            if (kendalaMaster != null) ex.addSuppressed(kendalaMaster);
            throw ex;
        }
    }

    private static boolean diagnosisSesuaiMdcRanap(String diagnosis, int kelompok) {
        return kelompok > 0 && SatuSehatRujukanKompetensiData.contains(
                SatuSehatRujukanKompetensiData.groupsFor(diagnosis), kelompok);
    }

    private List<String[]> cariDiagnosaMaster(String kata, int limit, boolean igd) throws Exception {
        List<String[]> hasil = new ArrayList<>();
        for (SatuSehatRujukanIGDRanapRepository.DiseaseItem item : repository.searchDiseases(kata, limit)) {
            if (!igd || (!item.code.isEmpty() && !item.name.isEmpty())) {
                hasil.add(new String[]{item.code, item.name});
            }
        }
        return hasil;
    }

    private static List<String[]> cariClinicalSpeciality(String kata) throws IOException {
        List<String[]> hasil = new ArrayList<>();
        String dicari = kata.toLowerCase(Locale.ROOT);
        InputStream sumber = SatuSehatRujukanIGDRanapPanel.class
                .getResourceAsStream("rujukan-clinical-speciality.tsv");
        if (sumber == null) throw new IOException("Referensi Clinical Speciality belum terpasang.");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(sumber, StandardCharsets.UTF_8))) {
            String baris;
            while ((baris = reader.readLine()) != null) {
                if (baris.toLowerCase(Locale.ROOT).contains(dicari)) hasil.add(baris.split("\t", 2));
            }
        }
        return hasil;
    }

    private void showDiseasePicker() {
        boolean igd = modeIgd();
        String kataAwal = igd && saranDiagnosa.sedangDiketik() ? value("diagnosis_name") : "";
        showCodePicker("Pilih Diagnosis ICD-10", "Kode ICD-10", "Nama Penyakit", "diagnosis",
                kataAwal, kata -> cariDiagnosa(kata, 200, igd), this::pilihDiagnosa);
    }

    private void showSpecialityPicker() {
        showCodePicker("Pilih Clinical Speciality", "Kode LY", "Clinical Speciality", "spesialisasi",
                "", SatuSehatRujukanIGDRanapPanel::cariClinicalSpeciality, (kode, nama, dialog) -> {
                    fields.get("clinical_speciality_code").setText(kode);
                    fields.get("clinical_speciality_display").setText(nama);
                    tampilkanStatusPemetaan();
                    return true;
                });
    }

    @FunctionalInterface
    private interface PilihKode {
        boolean pilih(String kode, String nama, Component dialog);
    }

    private void showCodePicker(String title, String codeHeader, String nameHeader, String referenceName,
            String kataAwal, BPJSRujukanSaranDiagnosa.Pencarian pencarian, PilihKode pilih) {
        if(preview||busy||visit==null||draft==null)return;
        final JDialog d=new JDialog(SwingUtilities.getWindowAncestor(this),title,Dialog.ModalityType.APPLICATION_MODAL);
        d.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        final DefaultTableModel m=model(new String[]{codeHeader,nameHeader});
        final JTable table=workflowTable(m);table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        final JTextField q=new JTextField();styleInput(q);InputFrame qFrame=new InputFrame(q);qFrame.add(q,BorderLayout.CENTER);qFrame.setPreferredSize(new Dimension(360,36));
        q.setText(kataAwal);
        final JButton search=button("Cari",BLUE,Color.WHITE);final JButton choose=button("Pilih",BLUE,Color.WHITE);final JLabel info=label("Ketik kode atau nama "+referenceName+".",SMALL,MUTED);
        JPanel top=new JPanel(new BorderLayout(8,0));top.setOpaque(false);top.add(qFrame,BorderLayout.CENTER);top.add(search,BorderLayout.EAST);
        JPanel bottom=new JPanel(new BorderLayout(8,0));bottom.setOpaque(false);bottom.add(info,BorderLayout.CENTER);JPanel ba=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,0));ba.setOpaque(false);JButton close=button("Batal",Color.WHITE,MUTED);ba.add(close);ba.add(choose);bottom.add(ba,BorderLayout.EAST);
        JPanel content=new JPanel(new BorderLayout(0,10));content.setBackground(Color.WHITE);content.setBorder(BorderFactory.createEmptyBorder(14,14,14,14));content.add(top,BorderLayout.NORTH);content.add(scroll(table),BorderLayout.CENTER);content.add(bottom,BorderLayout.SOUTH);d.setContentPane(content);d.setSize(760,500);d.setLocationRelativeTo(this);
        final Runnable load=new Runnable(){@Override public void run(){
            search.setEnabled(false);info.setText("Mencari...");final String key=q.getText().trim();
            new SwingWorker<List<String[]>,Void>(){
                @Override protected List<String[]> doInBackground()throws Exception{return pencarian.cari(key);}
                @Override protected void done(){try{List<String[]> rows=get();m.setRowCount(0);for(String[] row:rows)m.addRow(row);fitTableColumns(table,18,0);info.setText(rows.size()+" "+referenceName+" ditemukan.");}
                    catch(Exception ex){info.setText("Pencarian gagal: "+or(ex.getMessage(),"database tidak tersedia"));}finally{search.setEnabled(true);}}
            }.execute();
        }};
        search.addActionListener(e->load.run());q.addActionListener(e->load.run());close.addActionListener(e->d.dispose());
        choose.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) { info.setText("Pilih satu "+referenceName+" terlebih dahulu."); return; }
            row = table.convertRowIndexToModel(row);
            if (pilih.pilih(str(m.getValueAt(row, 0)), str(m.getValueAt(row, 1)), d)) d.dispose();
        });
        table.addMouseListener(new java.awt.event.MouseAdapter(){@Override public void mouseClicked(java.awt.event.MouseEvent e){if(e.getClickCount()==2)choose.doClick();}});
        load.run();d.setVisible(true);
    }
    private boolean pilihDiagnosa(String kode, String nama, Component parent) {
        if (preview || busy || visit == null || draft == null || kode.isEmpty()) return false;
        if (!modeIgd() && !diagnosisSesuaiMdcRanap(kode, mdcDiagnosisRanap)) {
            toast("Pilih diagnosis yang sesuai dengan Kelompok Layanan (MDC).", true);
            return false;
        }
        boolean berubah = !draft.get("diagnosis_code").equalsIgnoreCase(kode);
        boolean reset = berubah && workflowStarted();
        if (reset && JOptionPane.showConfirmDialog(parent,
                "Diagnosis rujukan berubah. Task/CarePlan lokal akan direset. Lanjutkan?",
                "Ganti diagnosis", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) {
            saranDiagnosa.batalkanInput();
            return false;
        }

        fields.get("diagnosis_code").setText(kode);
        saranDiagnosa.tampilkanPilihan(nama);
        draft.set("diagnosis_code", kode);
        draft.set("diagnosis_name", nama);
        if (!modeIgd() && berubah) langkahFaskesRanap = LangkahFaskes.RINGKASAN;
        visit.diagnosisCode = kode;
        visit.diagnosisName = nama;
        if (berubah) {
            fields.get("condition_id").setText("");
            visit.conditionId = "";
        }
        if (reset) resetWorkflowForClinicalChange("Diagnosis diubah.");
        applyDiagnosisMapping(berubah, true);
        tandaiDrafBerubah();
        refreshStatus();
        if (value("condition_id").isEmpty()) doOpenEncounter();
        else muatKriteriaOtomatis();
        return true;
    }

    private void doOpenEncounter() {
        if (preview || busy || visit == null || draft == null || !validasiPilihanDiagnosa()) return;
        final SatuSehatRujukanIGDRanapRepository.Visit current = visit;
        final SatuSehatRujukanIGDRanapDraft input = draft.copy();
        input.set("condition_id", value("condition_id"));
        input.set("practitioner_ihs", value("practitioner_ihs"));
        setBusy(true, "Menyiapkan identitas SATUSEHAT...");
        new SwingWorker<SatuSehatRujukanIGDRanapRepository.Visit, Void>() {
            @Override protected SatuSehatRujukanIGDRanapRepository.Visit doInBackground() throws Exception {
                SatuSehatRujukanIGDRanapRepository.Visit latest =
                        repository.loadVisitLokal(current.noRawat, input.jenis, false);
                if (!current.noRm.equals(latest.noRm)
                        || !current.ihs.isEmpty() && !current.patientNik.equals(latest.patientNik)) {
                    throw new IllegalStateException("Identitas pasien berubah. Muat ulang kunjungan sebelum melanjutkan.");
                }
                if (!current.doctorCode.equals(latest.doctorCode) || !current.doctorNik.equals(latest.doctorNik)) {
                    input.set("practitioner_ihs", "");
                }
                if (latest.ihs.isEmpty() && current.patientNik.equals(latest.patientNik)) latest.ihs = current.ihs;
                if (latest.encounter.isEmpty()) latest.encounter = current.encounter;
                if (!current.encounter.isEmpty() && !current.encounter.equals(latest.encounter)) {
                    input.set("condition_id", "");
                    input.set("secondary_condition_id", "");
                }
                latest.draft = input;
                return repository.siapkanIdentitas(latest, apiClient);
            }

            @Override protected void done() {
                try {
                    SatuSehatRujukanIGDRanapRepository.Visit result = get();
                    if (!current.encounter.isEmpty() && !current.encounter.equals(result.encounter)
                            && workflowStarted()) {
                        resetWorkflowForClinicalChange("Encounter berubah.");
                    }
                    if (!current.doctorCode.equals(result.doctorCode)) {
                        fields.get("doctor").setText(result.doctor);
                        draft.set("doctor", result.doctor);
                    }
                    current.doctor = result.doctor;
                    current.patientNik = result.patientNik;
                    current.doctorCode = result.doctorCode;
                    current.doctorNik = result.doctorNik;
                    current.ihs = result.ihs;
                    current.practitionerIhs = result.practitionerIhs;
                    current.encounter = result.encounter;
                    current.asalPerawatan = result.asalPerawatan;
                    for (String key : new String[]{"practitioner_ihs", "condition_id", "secondary_condition_id"}) {
                        JTextComponent field = fields.get(key);
                        String id = result.draft.get(key);
                        if (field != null && !id.equals(value(key))) {
                            field.setText(id);
                            tandaiDrafBerubah();
                        }
                        draft.set(key, id);
                    }
                    current.conditionId = draft.get("condition_id");
                    current.secondaryConditionId = draft.get("secondary_condition_id");
                    updateClinicalLabels();
                    setBusy(false, "Pemeriksaan identitas SATUSEHAT selesai.");
                    tampilkanHasilIdentitas(result, true);
                    muatKriteriaOtomatis();
                } catch (Exception ex) {
                    setBusy(false, "Identitas SATUSEHAT belum lengkap.");
                    failure("Siapkan identitas SATUSEHAT", ex);
                }
            }
        }.execute();
    }

    private void tampilkanHasilIdentitas(SatuSehatRujukanIGDRanapRepository.Visit hasil, boolean manual) {
        List<String> catatan = new ArrayList<>(hasil.identityIssues);
        boolean lengkap = !hasil.ihs.isEmpty() && !hasil.encounter.isEmpty()
                && !hasil.draft.get("practitioner_ihs").isEmpty()
                && (hasil.draft.get("diagnosis_code").isEmpty() || !hasil.draft.get("condition_id").isEmpty());
        if (apiClient.getTraceHistory().size() > apiGroupedTraceCount) {
            rememberApi("Siapkan identitas SATUSEHAT", !catatan.isEmpty());
        }
        if (!lengkap && catatan.isEmpty()) {
            catatan.add("Periksa NIK pasien, data dokter/DPJP dan diagnosis dalam data kunjungan.");
        }
        if (!catatan.isEmpty()) {
            String detail = String.join("\n", catatan);
            sources.append("\n\nIdentitas SATUSEHAT\n" + detail);
            toast(detail, true);
        } else if (manual) {
            String pesan = hasil.draft.get("diagnosis_code").isEmpty()
                    ? "Identitas SATUSEHAT siap. Pilih diagnosis agar ID Condition dapat diisi."
                    : "IHS pasien, IHS dokter/DPJP, Encounter dan ID Condition siap.";
            toast(pesan, false);
        }
    }
    private JPanel candidates() {
        Vertical p=new Vertical();
        RoundPanel candidatePanel=new RoundPanel(Color.WHITE,LINE,18);candidatePanel.setLayout(new BoxLayout(candidatePanel,BoxLayout.Y_AXIS));candidatePanel.setAlignmentX(Component.LEFT_ALIGNMENT);candidatePanel.setBorder(BorderFactory.createEmptyBorder(18,18,18,18));
        candidateCard=candidatePanel;
        candidateCard.setMaximumSize(new Dimension(Integer.MAX_VALUE,Integer.MAX_VALUE));

        JPanel candidateHeader=new JPanel(new BorderLayout(12,0));candidateHeader.setOpaque(false);candidateHeader.setAlignmentX(Component.LEFT_ALIGNMENT);
        candidateHeader.add(label("Kandidat Rumah Sakit",STRONG,INK),BorderLayout.WEST);
        styleInput(candidateSearchField);candidateSearchField.setName("cari_kandidat_rs");candidateSearchField.setToolTipText("Ketik nama RS, kode faskes, nama kamar (Rawat Inap), atau informasi lainnya untuk memfilter kandidat.");
        candidateSearchField.getAccessibleContext().setAccessibleName("Cari RS kandidat");
        InputFrame searchFrame=new InputFrame(candidateSearchField);searchFrame.add(candidateSearchField,BorderLayout.CENTER);searchFrame.setPreferredSize(new Dimension(360,34));searchFrame.setMinimumSize(new Dimension(260,34));searchFrame.setMaximumSize(new Dimension(420,34));
        aksiKandidat.setOpaque(false);
        aksiKandidat.add(searchFrame, BorderLayout.CENTER);
        candidateHeader.add(aksiKandidat, BorderLayout.EAST);
        candidateCard.add(candidateHeader);candidateCard.add(Box.createVerticalStrut(7));
        candidateCard.add(petunjukKandidat);candidateCard.add(Box.createVerticalStrut(8));

        JPanel candidateTop=new JPanel(new BorderLayout(10,0));candidateTop.setOpaque(false);candidateTop.setAlignmentX(Component.LEFT_ALIGNMENT);
        candidateTaskIdLabel.setAlignmentX(Component.LEFT_ALIGNMENT);candidateTop.add(candidateTaskIdLabel,BorderLayout.CENTER);
        candidateCard.add(candidateTop);candidateCard.add(Box.createVerticalStrut(8));

        candidateTable=workflowTable(candidateModel); candidateTable.setName("tabel_kandidat");
        candidateSorter=new javax.swing.table.TableRowSorter<DefaultTableModel>(candidateModel);candidateTable.setRowSorter(candidateSorter);
        aturKolomKandidat(false);
        candidateSearchField.getDocument().addDocumentListener(listener(() -> applyCandidateFilter()));
        candidateTable.addMouseListener(new java.awt.event.MouseAdapter(){@Override public void mouseClicked(java.awt.event.MouseEvent e){
            int viewRow=candidateTable.rowAtPoint(e.getPoint()),viewCol=candidateTable.columnAtPoint(e.getPoint());
            if (!candidateTable.isEnabled() || viewRow < 0 || viewCol < 0 || candidateTable.convertColumnIndexToModel(viewCol) == 0) return;
            int modelRow=candidateTable.convertRowIndexToModel(viewRow);
            if(modelRow>=0&&modelRow<candidateModel.getRowCount()&&!Boolean.TRUE.equals(candidateModel.getValueAt(modelRow,0))){
                candidateModel.setValueAt(Boolean.TRUE,modelRow,0);
            }
        }});
        candidateScrollPane=scroll(candidateTable);candidateScrollPane.setPreferredSize(new Dimension(980,250));candidateScrollPane.setAlignmentX(Component.LEFT_ALIGNMENT);candidateCard.add(candidateScrollPane);
        candidateCard.add(Box.createVerticalStrut(10));candidateCard.add(note("Ketik beberapa karakter pada kotak pencarian untuk memfilter kandidat secara langsung. Klik baris rumah sakit untuk otomatis mencentang kolom Pilih. Bed, jarak, strata, estimasi, dan jadwal mengikuti respons SATUSEHAT. Khusus Rawat Inap, Nama Kamar dapat memuat jumlah bed tersedia/total per kamar.",LIGHT,BLUE));
        p.add(candidateCard);
        SwingUtilities.invokeLater(this::sesuaikanKolomKandidat);
        return p;
    }
    private void aturKolomKandidat(boolean ranap) {
        if (pengaturKolomKandidat != null && tampilkanKolomKamar == ranap) return;
        tampilkanKolomKamar = ranap;
        if (pengaturKolomKandidat != null) {
            aksiKandidat.remove(pengaturKolomKandidat);
            candidateTable.createDefaultColumnsFromModel();
        }
        candidateTable.removeColumn(candidateTable.getColumnModel().getColumn(KOLOM_METADATA_KANDIDAT));
        if (!ranap) {
            candidateTable.removeColumn(candidateTable.getColumnModel().getColumn(KOLOM_NAMA_KAMAR));
        }
        petunjukKandidat.setText("Jarak, estimasi, strata dan ketersediaan kamar mengikuti hasil pencarian SATUSEHAT.");
        pengaturKolomKandidat = new BPJSRujukanKolom(candidateTable, "igd-ranap-kandidat",
                this::sesuaikanKolomKandidat).tombol();
        aksiKandidat.add(pengaturKolomKandidat, BorderLayout.EAST);
        aksiKandidat.revalidate();
        aksiKandidat.repaint();
    }

    private void sesuaikanKolomKandidat() {
        if (modeIgd()) {
            fitTableColumns(candidateTable, 18, 0);
            return;
        }
        int padding = 12;
        for (int kolom = 0; kolom < candidateTable.getColumnCount(); kolom++) {
            javax.swing.table.TableColumn kolomTabel = candidateTable.getColumnModel().getColumn(kolom);
            int indeksModel = kolomTabel.getModelIndex();
            int lebar = lebarJudulKolom(candidateTable, kolom);
            javax.swing.table.TableCellRenderer renderer = kolomTabel.getCellRenderer();
            if (renderer == null) renderer = candidateTable.getDefaultRenderer(candidateModel.getColumnClass(indeksModel));
            for (int baris = 0; baris < candidateModel.getRowCount(); baris++) {
                Component sel = renderer.getTableCellRendererComponent(candidateTable,
                        candidateModel.getValueAt(baris, indeksModel), false, false, baris, kolom);
                lebar = Math.max(lebar, sel.getPreferredSize().width);
            }
            lebar += padding;
            kolomTabel.setMinWidth(lebar);
            kolomTabel.setPreferredWidth(lebar);
            kolomTabel.setWidth(lebar);
        }
    }

    private JPanel createCriteriaCard(){
        JPanel criteria = vertical();
        criteria.setName("kartu_kriteria_ranap");
        JPanel pilihan = grid();
        BPJSRujukanInput.dropdown(pendekatanRujukan, INPUT_ARC, FIELD_LINE, BLUE, INPUT_DISABLED);
        pendekatanRujukan.setFont(BODY);
        pendekatanRujukan.setForeground(INK);
        pendekatanRujukan.setBackground(Color.WHITE);
        pendekatanRujukan.setName("kriteria_ranap");
        comboField(pilihan, "Pilih kriteria rujukan", pendekatanRujukan, 0, 0, 1);
        criteria.add(pilihan);

        barisTindakanRanap = vertical();
        barisTindakanRanap.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 10));
        JLabel labelTindakan = label("Tindakan / Prosedur (ICD-9-CM)", SMALL, MUTED);
        labelTindakan.setLabelFor(tindakanRanap);
        styleInput(tindakanRanap);
        tindakanRanap.setName("tindakan_kriteria_ranap");
        InputFrame frame = new InputFrame(tindakanRanap);
        frame.setAlignmentX(0);
        frame.setPreferredSize(new Dimension(100, TINGGI_INPUT));
        frame.setMaximumSize(new Dimension(Integer.MAX_VALUE, TINGGI_INPUT));
        frame.add(tindakanRanap, BorderLayout.CENTER);
        barisTindakanRanap.add(labelTindakan);
        barisTindakanRanap.add(Box.createVerticalStrut(6));
        barisTindakanRanap.add(frame);
        criteria.add(barisTindakanRanap);
        criteria.add(statusTindakanRanap);
        criteria.add(Box.createVerticalStrut(8));

        saranTindakanRanap = SatuSehatRujukanSaranDiagnosa.untukTindakan(tindakanRanap,
                this::cariTindakanRanap, this::pilihTindakanRanap);

        criteriaTable=workflowTable(criteriaModel);criteriaTable.setName("tabel_kriteria");criteriaTable.setFillsViewportHeight(false);
        javax.swing.table.TableRowSorter<DefaultTableModel> tambahan = new javax.swing.table.TableRowSorter<>(criteriaModel);
        tambahan.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
            @Override public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                int baris = entry.getIdentifier();
                return jenisKriteriaPendekatan(baris) == Pendekatan.PILIH && !isAreaCriterionForRow(baris)
                        && !"display".equalsIgnoreCase(str(entry.getStringValue(2)));
            }
        });
        criteriaTable.setRowSorter(tambahan);
        installCriteriaAnswerEditor(criteriaTable);
        criteriaTable.removeColumn(criteriaTable.getColumnModel().getColumn(2));
        kriteriaTambahanRanap = workflowCard("Kriteria tambahan", null,
                criteriaTable, "igd-ranap-kriteria", () -> {
                    fitTableColumns(criteriaTable, 18, 560);
                    resizeCriteriaCard();
                });
        criteriaScrollPane=scroll(criteriaTable);criteriaScrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);criteriaScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        criteriaScrollPane.setPreferredSize(new Dimension(980,80));criteriaScrollPane.setAlignmentX(Component.LEFT_ALIGNMENT);kriteriaTambahanRanap.add(criteriaScrollPane);
        criteria.add(kriteriaTambahanRanap);
        SwingUtilities.invokeLater(new Runnable(){@Override public void run(){fitTableColumns(criteriaTable,18,560);resizeCriteriaCard();}});
        return criteria;
    }
    private JPanel approvals() {
        Vertical p = new Vertical();
        approvalTable=workflowTable(approvalModel);approvalTable.setName("tabel_persetujuan");
        JPanel c = workflowCard("Persetujuan rumah sakit tujuan",
                "Task referral-approval-request dibuat per kandidat. Status keputusan dibaca dari Task.output response-referral-task.",
                approvalTable, "igd-ranap-persetujuan", () -> fitTableColumns(approvalTable, 18, 360));
        JScrollPane sp=scroll(approvalTable);sp.setPreferredSize(new Dimension(900,250));c.add(sp);
        c.add(Box.createVerticalStrut(10));c.add(note("Setelah RS tujuan mengembalikan accepted, bila hanya satu RS yang menerima maka sistem otomatis menjadikannya tujuan final. Jika lebih dari satu RS accepted, pilih tepat satu pada kolom Final.",LIGHT,BLUE));
        p.add(c); return p;
    }
    private JPanel workflowCard(String title, String description, JTable table, String key, Runnable refresh) {
        JPanel card = card(null, description);
        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setOpaque(false);
        header.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(label(title, STRONG, INK), BorderLayout.WEST);
        header.add(new BPJSRujukanKolom(table, key, refresh).tombol(), BorderLayout.EAST);
        card.add(header, 0);
        card.add(Box.createVerticalStrut(7), 1);
        return card;
    }

    private JPanel finalPage() {
        Vertical p=new Vertical();
        JPanel c=card("Finalisasi rujukan","Setelah satu RS tujuan menerima rujukan, tahap ini langsung mengirim ServiceRequest ke SATUSEHAT.");
        workflowIdsLabel.setAlignmentX(0);finalStatusLabel.setAlignmentX(0);
        c.add(workflowIdsLabel);c.add(Box.createVerticalStrut(5));c.add(finalStatusLabel);c.add(Box.createVerticalStrut(12));
        c.add(note("Tidak ada isian tambahan pada tahap ini. Jika hanya satu RS berstatus accepted, sistem otomatis menjadikannya tujuan final. Klik Finalisasi Rujukan untuk mengirim ServiceRequest ke SATUSEHAT.",LIGHT,BLUE));
        p.add(c);p.add(Box.createVerticalStrut(12));

        finalResultCard=new RoundPanel(Color.WHITE,LINE,18);
        finalResultCard.setLayout(new BoxLayout(finalResultCard,BoxLayout.Y_AXIS));
        finalResultCard.setBorder(BorderFactory.createEmptyBorder(18,18,18,18));
        finalResultCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        finalResultCard.setMaximumSize(new Dimension(Integer.MAX_VALUE,Integer.MAX_VALUE));
        finalResultCard.setVisible(false);
        finalResultTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        finalNationalNumber.setAlignmentX(Component.LEFT_ALIGNMENT);
        finalTargetLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        finalServiceRequestLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        finalResultCard.add(finalResultTitle);finalResultCard.add(Box.createVerticalStrut(8));
        finalResultCard.add(label("Nomor Rujukan Nasional",SMALL,MUTED));finalResultCard.add(Box.createVerticalStrut(3));
        finalResultCard.add(finalNationalNumber);finalResultCard.add(Box.createVerticalStrut(9));
        finalResultCard.add(finalTargetLabel);finalResultCard.add(Box.createVerticalStrut(4));
        finalResultCard.add(finalServiceRequestLabel);finalResultCard.add(Box.createVerticalStrut(12));
        JPanel actions=flow();
        copyNationalReferral.setIcon(new LineIcon("copy",BLUE,15));
        copyNationalReferral.setToolTipText("Salin Nomor Rujukan Nasional ke clipboard.");
        copyNationalReferral.addActionListener(e -> copyNationalReferralNumber());
        printReferral.setIcon(new LineIcon("print",Color.WHITE,15));
        printReferral.setToolTipText("Buka report Surat Rujukan SATUSEHAT.");
        printReferral.addActionListener(e -> doCetakRujukan());
        JButton suratResume = button("Surat & Resume", Color.WHITE, BLUE);
        suratResume.setIcon(new LineIcon("print", BLUE, 15));
        suratResume.addActionListener(e -> doCetakSuratDanResume());
        actions.add(copyNationalReferral);actions.add(Box.createHorizontalStrut(8));actions.add(printReferral);
        actions.add(suratResume);
        finalResultCard.add(actions);
        p.add(finalResultCard);
        return p;
    }

    private JPanel footer() {
        JPanel p=new JPanel(new BorderLayout(12,0));p.setName("tombol_bawah");p.setOpaque(false);
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1,0,0,0,LINE),BorderFactory.createEmptyBorder(10,0,0,0)));
        leftActions.setName("aksi_kiri");leftActions.setOpaque(false);p.add(leftActions,BorderLayout.WEST);
        exit.setToolTipText("Keluar ke daftar pasien (Esc)");exit.addActionListener(e -> {if(onClose!=null)requestClose(onClose);});
        footerAction(exit);
        p.add(footerStatus, BorderLayout.CENTER);
        JButton api=button("Respon API",Color.WHITE,BLUE);api.setName("respon_api");api.setIcon(new LineIcon("code",BLUE,16));api.addActionListener(e -> showApi());
        JPanel akhir=new JPanel(new BorderLayout(6,0));akhir.setOpaque(false);rightActions.setOpaque(false);
        akhir.add(footerAction(api),BorderLayout.WEST);akhir.add(rightActions,BorderLayout.CENTER);
        p.add(akhir,BorderLayout.EAST);return p;
    }
    private static JButton footerAction(JButton b){
        Dimension size=new Dimension(b.getPreferredSize().width,40);b.setPreferredSize(size);b.setMinimumSize(size);b.setMaximumSize(size);return b;
    }
    private boolean matchesLoaded() { return draft!=null && visit!=null && draft.noRawat.equals(visit.noRawat) && draft.noRm.equals(visit.noRm) && draft.jenis==jenis; }
    private void refreshStatus() {
        perbaruiPenandaTahap();
        perbaruiIsiIgd();
        perbaruiStatusDraf();
    }
    private static JButton tombolStatusDraf() {
        JButton tombol = new JButton("Belum ada draf");
        tombol.setName("status_simpan_draf");
        tombol.setFont(fontSemibold(13f));
        tombol.setOpaque(false);
        tombol.setContentAreaFilled(false);
        tombol.setBorder(BorderFactory.createEmptyBorder(7, 13, 7, 13));
        tombol.setUI(new BasicButtonUI() {
            @Override public void paint(Graphics g, JComponent c) {
                Graphics2D p = (Graphics2D)g.create();
                p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                p.setColor(c.getBackground());
                p.fillRoundRect(0, 0, c.getWidth()-1, c.getHeight()-1, 24, 24);
                p.setColor(c.hasFocus() ? c.getForeground() : LINE);
                p.drawRoundRect(0, 0, c.getWidth()-1, c.getHeight()-1, 24, 24);
                p.dispose();
                super.paint(g, c);
            }

            @Override protected void paintText(Graphics g, AbstractButton c, Rectangle r, String teks) {
                g.setColor(c.getForeground());
                g.drawString(teks, r.x, r.y + g.getFontMetrics().getAscent());
            }
        });
        return tombol;
    }

    private void perbaruiStatusDraf() {
        String teks, petunjuk = "";
        Color warna = BLUE, latar = LIGHT;
        Icon tanda = new LineIcon("clipboard", BLUE, 13);
        if (menyimpanDraf) {
            teks = "Menyimpan draf…";
        } else if (preview) {
            teks = "Pratinjau";
        } else if (!matchesLoaded()) {
            teks = "Belum ada draf";
        } else if (drafGagalSimpan) {
            teks = "Draf gagal disimpan";
            petunjuk = "Klik untuk mencoba menyimpan lagi.";
            warna = AMBER;
            latar = new Color(255, 244, 222);
        } else if (dirty) {
            teks = draftAvailable && !operator.isEmpty() ? "Draf belum tersimpan" : "Draf hanya di sesi ini";
            petunjuk = dapatSimpanDraf() ? "Klik untuk menyimpan sekarang."
                    : "Penyimpanan database memerlukan tabel draf dan sesi operator.";
        } else if (draft.version > 0) {
            String jam = jamDrafWita(draft.updatedAt);
            teks = "Draf tersimpan" + (jam.isEmpty() ? "" : " · " + jam);
            tanda = new LineIcon("check", GREEN, 13);
            petunjuk = jam.isEmpty() ? "Draf tersimpan di database" : "Terakhir disimpan pukul " + jam + " WITA";
            warna = GREEN;
            latar = new Color(232, 248, 241);
        } else {
            teks = "Draf baru";
        }
        saveStatus.setText(teks);
        saveStatus.setIcon(tanda);
        saveStatus.setIconTextGap(6);
        saveStatus.setForeground(warna);
        saveStatus.setBackground(latar);
        saveStatus.setToolTipText(petunjuk.isEmpty() ? teks : petunjuk);
        saveStatus.setEnabled(dirty && !busy && !menyimpanDraf && dapatSimpanDraf());
    }

    private static String jamDrafWita(String waktu) {
        try {
            return java.sql.Timestamp.valueOf(waktu).toInstant().atZone(java.time.ZoneId.of("Asia/Makassar"))
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH.mm.ss"));
        } catch (IllegalArgumentException ex) {
            return "";
        }
    }

    private void perbaruiPenandaTahap() {
        boolean[] selesai = tahapSelesai();
        igdLayout.tampilkanStatus(new boolean[]{visit!=null,visit!=null&&!value("diagnosis_code").isEmpty()
                && (modeIgd() || selesai[0]), selesai[1],selesai[3]},visit!=null&&!busy);
    }

    private boolean[] tahapSelesai() {
        if (visit == null || draft == null) return new boolean[stages.length];
        boolean finalisasi = !draft.get("national_referral_number").isEmpty();
        boolean serviceRequest = finalisasi || !draft.get("service_request_id").isEmpty();
        boolean terkirim = serviceRequest || tugasRujukanDikirim();
        boolean kriteria = terkirim || (!saranDiagnosa.sedangDiketik()
                && !draft.get("task_pre_id").isEmpty() && allCriteriaAnswered());

        String signature = draft.get("candidate_query_signature");
        boolean kandidat = terkirim || (kriteria && adaKandidatDipilih() && !draft.get("task_candidate_id").isEmpty()
                && (signature.isEmpty() || signature.equals(candidateQuerySignature(collectReferralCriteria(),
                        value("diagnosis_code"), draft.get("secondary_diagnosis_code"),
                        draft.get("province_code"), draft.get("city_code"),
                        or(value("service_group_system"), DEFAULT_SERVICE_GROUP_SYSTEM),
                        value("service_group_code"), value("service_group_display")))));

        int diterima = 0;
        boolean tujuanDipilih = false;
        for (int i = 0; i < approvalModel.getRowCount(); i++) {
            if ("accepted".equalsIgnoreCase(str(approvalModel.getValueAt(i, 5)))) {
                diterima++;
                tujuanDipilih |= Boolean.TRUE.equals(approvalModel.getValueAt(i, 0));
            }
        }
        return new boolean[]{kriteria, kandidat, serviceRequest || diterima == 1 || tujuanDipilih, finalisasi};
    }

    private boolean adaKandidatDipilih() {
        for (int i = 0; i < candidateModel.getRowCount(); i++) {
            if (Boolean.TRUE.equals(candidateModel.getValueAt(i, 0))) return true;
        }
        return false;
    }

    private void refresh() {
        SatuSehatRujukanIGDRanapDraft.Jenis shownKind=visit==null&&requestedJenis!=null?requestedJenis:jenis;
        badge.setText(shownKind.label);badge.setVisible(visit!=null||requestedJenis!=null);
        boolean dapatUbahKelompok = visit != null && !busy && !preview && !tugasRujukanDikirim();
        boolean igd = modeIgd();
        pasangSusunanRujukan(igd);
        title.setText("Buat Rujukan Baru");
        pendekatanRujukan.setEnabled(dapatUbahKelompok && !igd);
        criteriaCard.setVisible(!igd);
        kartuKriteriaIgd.setVisible(igd);
        aturIsianKebutuhan();
        aturKriteriaRanap(dapatUbahKelompok && !igd);
        if (tampilModeIgd != igd) {
            tampilModeIgd = igd;
            tampilkanBarisKriteriaIgd();
            ukurTeksKlinis.forEach(Runnable::run);
        }
        jawabanIgd.forEach(input -> input.setEnabled(igd&&visit!=null&&!busy&&!tugasRujukanDikirim()));
        kelompokLayanan.setEnabled(dapatUbahKelompok && kelompokLayanan.getItemCount() > 0);
        SatuSehatRujukanKompetensiData.Kelompok kelompok = kelompokTerpilih();
        kelompokLayanan.setToolTipText(kelompok == null ? null : kelompok.nama);
        fields.get("service_group_code").setEnabled(dapatUbahKelompok);
        fields.get("service_group_display").setEnabled(dapatUbahKelompok);
        chooseSpeciality.setEnabled(dapatUbahKelompok);
        boolean asalRanap = visit != null && visit.asalPerawatan == SatuSehatRujukanIGDRanapDraft.Jenis.RANAP;
        doctorLabel.setText(asalRanap ? "DPJP pengirim (verifikasi)" : "Dokter pengirim");
        practitionerIhsLabel.setText(asalRanap ? "IHS DPJP" : "IHS dokter pengirim");
        stageStrip.setVisible(false);
        leftActions.removeAll();
        rightActions.removeAll();
        tampilkanAksiIgd();
        if (candidateTable != null) candidateTable.setEnabled(visit != null && !busy && !tugasRujukanDikirim());
        leftActions.add(exit);
        refreshStatus();revalidate();repaint();
    }

    private void tampilkanAksiIgd(){
        int tahap=igdLayout.tahap();
        boolean tampil=visit!=null&&!busy;
        boolean bolehKirim=tampil&&!preview&&draftAvailable;
        boolean terkirim=tugasRujukanDikirim();
        if(tahap>SatuSehatRujukanIgdLayout.PASIEN){
            aksiIgd("Kembali","left",false,tampil,()->bukaTahapIgd(tahap-1));
        }
        switch(tahap){
            case SatuSehatRujukanIgdLayout.PASIEN:
                aksiIgd("Lanjut Klinis","right",true,tampil,()->bukaTahapIgd(SatuSehatRujukanIgdLayout.KLINIS));
                break;
            case SatuSehatRujukanIgdLayout.KLINIS:
                aksiIgd("Lanjut Rujukan","right",true,tampil,()->{
                    if(validasiPilihanDiagnosa())bukaTahapIgd(SatuSehatRujukanIgdLayout.RUJUKAN);
                });
                break;
            case SatuSehatRujukanIgdLayout.RUJUKAN:
                if(!terkirim && modeIgd()){
                    if(criteriaModel.getRowCount()==0){
                        aksiIgd("Muat Kriteria","reload",true,bolehKirim&&siapMuatKriteria(),this::doCekKriteria);
                    }else{
                        aksiIgd("Cari Faskes","search",!adaKandidatDipilih(),bolehKirim&&allCriteriaAnswered(),()->{
                            selectedStage=0;doCariKandidat();
                        });
                    }
                }
                aksiIgd("Lanjut Review","right",true,tampil&&(terkirim||tahapSelesai()[1]),
                        ()->bukaTahapIgd(SatuSehatRujukanIgdLayout.REVIEW));
                break;
            default:
                if(!terkirim){
                    aksiIgd("Kirim Tugas","send",true,bolehKirim&&tahapSelesai()[1],()->{
                        selectedStage=2;doApproval();
                    });
                }else if(draft != null && draft.get("national_referral_number").isEmpty()){
                    boolean siapFinal=tahapSelesai()[2];
                    aksiIgd("Cek Status RS","reload",!siapFinal,bolehKirim&&approvalModel.getRowCount()>0,this::doApproval);
                    if(siapFinal)aksiIgd("Finalisasi Rujukan","check",true,bolehKirim,this::doFinalisasi);
                }
        }
    }

    private void aksiIgd(String teks,String ikon,boolean utama,boolean siap,Runnable aksi){
        Color warna=SatuSehatRujukanIgdLayout.BIRU;
        JButton tombol=button(teks,utama?warna:Color.WHITE,utama?Color.WHITE:warna);
        tombol.setIcon(new LineIcon(ikon,utama?Color.WHITE:warna,16));
        tombol.setEnabled(siap);
        tombol.addActionListener(e->aksi.run());
        ("left".equals(ikon) ? leftActions : rightActions).add(footerAction(tombol));
    }

    private void setEditing(boolean enabled) {
        boolean bolehUbah=enabled&&!tugasRujukanDikirim();
        for(JTextComponent f:fields.values())f.setEnabled(bolehUbah);transportCombo.setEnabled(bolehUbah);
        if(criteriaTable!=null)criteriaTable.setEnabled(enabled);if(candidateTable!=null)candidateTable.setEnabled(enabled);if(approvalTable!=null)approvalTable.setEnabled(enabled);
        clinicalDetails.setEnabled(visit!=null&&!busy);chooseDiagnosis.setEnabled(bolehUbah&&visit!=null&&!busy&&!preview);openEncounter.setEnabled(visit!=null&&!busy&&!preview);createCondition.setEnabled(bolehUbah&&visit!=null&&!busy&&!preview);findCandidate.setEnabled(visit!=null&&!busy&&!preview&&candidateModel.getRowCount()>0);candidateSearchField.setEnabled(visit!=null&&!busy&&candidateModel.getRowCount()>0);
        for(JButton b:copies)b.setEnabled(visit!=null&&!busy);refreshStatus();
    }
    private void setBusy(boolean value, String message) {
        busy = value;
        footerStatus.setText(message);
        footerStatus.setToolTipText(message);
        setEditing(visit != null && !busy);
        refresh();
        if (!busy) jadwalkanSimpanDraf();
    }
    public boolean isBusy(){return busy;}
    public boolean isDirty(){return dirty;}
    public SatuSehatRujukanIGDRanapDraft.Jenis getJenis(){return jenis;}
    public void setOperator(String code) {
        operator = SatuSehatRujukanIGDRanapDraft.safe(code);
        jadwalkanSimpanDraf();
    }
    public void setOnClose(Runnable close){onClose=close;}
    public void setJenis(final SatuSehatRujukanIGDRanapDraft.Jenis kind) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> setJenis(kind));
            return;
        }
        if (kind == null) throw new IllegalArgumentException("Jenis wajib tersedia.");
        if (busy || kind == jenis || (visit != null && tugasRujukanDikirim())) {
            refresh();
            return;
        }
        if (preview) {
            showPreview(kind);
            if (memilihJenisIgd) bukaTahapIgd(SatuSehatRujukanIgdLayout.KLINIS);
            return;
        }
        if (visit == null) {
            jenis = kind;
            refresh();
            return;
        }
        if (!validasiPilihanDiagnosa() || !selesaikanEditDraf()) {
            refresh();
            return;
        }
        final String noRawat = visit.noRawat;
        final SatuSehatRujukanIGDRanapDraft sebelumnya = capture();
        Runnable pindah = () -> loadInternal(noRawat, kind, sebelumnya);
        if (dirty && dapatSimpanDraf()) {
            saveDraft(pindah, false);
            return;
        }
        if (dirty) drafDalamSesi.put(jenis, sebelumnya);
        pindah.run();
    }

    public void loadVisit(final String noRawat, final SatuSehatRujukanIGDRanapDraft.Jenis kind) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> loadVisit(noRawat, kind));
            return;
        }
        if (preview || busy) return;
        if (menyimpanDraf) {
            toast("Tunggu draf selesai disimpan sebelum membuka kunjungan lain.", true);
            return;
        }
        if ((dirty || !drafDalamSesi.isEmpty()) && !confirmDiscard()) return;
        loadInternal(noRawat, kind, null);
    }

    private void loadInternal(String input, SatuSehatRujukanIGDRanapDraft.Jenis kind,
            SatuSehatRujukanIGDRanapDraft sebelumnya) {
        final String id = SatuSehatRujukanIGDRanapDraft.safe(input);
        if (id.isEmpty()) {
            toast("Pilih kunjungan dari daftar pasien terlebih dahulu.", true);
            return;
        }
        final boolean gantiJenis = sebelumnya != null;
        final SatuSehatRujukanIGDRanapDraft tersimpanDiSesi = gantiJenis ? drafDalamSesi.get(kind) : null;
        final String login = operator;
        final String namaLogin = login.equals(str(akses.getkode())) ? str(akses.getnamauser()) : "";
        requestedJenis = kind;
        setBusy(true, "Memuat kunjungan dan draf...");
        new SwingWorker<SatuSehatRujukanIGDRanapRepository.Visit,Void>() {
            private boolean adaSalinanLokal;

            @Override protected SatuSehatRujukanIGDRanapRepository.Visit doInBackground() throws Exception {
                SatuSehatRujukanIGDRanapRepository.Visit kunjungan = repository.loadVisitLokal(id, kind, true);
                if (gantiJenis && (!kunjungan.noRawat.equals(sebelumnya.noRawat) || !kunjungan.noRm.equals(sebelumnya.noRm))) {
                    throw new IllegalStateException("Identitas pasien berubah. Muat ulang kunjungan sebelum melanjutkan.");
                }
                if (tersimpanDiSesi != null) {
                    kunjungan.draft = tersimpanDiSesi.copy();
                    adaSalinanLokal = true;
                } else if (gantiJenis && kunjungan.draft.version == 0) {
                    adaSalinanLokal = warisiIsianRujukan(kunjungan.draft, sebelumnya);
                }
                repository.siapkanIdentitas(kunjungan, apiClient);
                try {
                    kunjungan.petugasIgd = repository.petugasLoginIgd(login, namaLogin);
                } catch (Exception ex) {
                    kunjungan.petugasIgd = new SatuSehatRujukanIGDRanapRepository.PetugasIgd(namaLogin, "", "");
                    kunjungan.warnings.add("NIK atau kontak petugas belum dapat dibaca dari data pegawai.");
                }
                return kunjungan;
            }

            @Override protected void done() {
                try {
                    SatuSehatRujukanIGDRanapRepository.Visit dimuat = get();
                    if (!gantiJenis) drafDalamSesi.clear();
                    else drafDalamSesi.remove(kind);
                    applyVisit(dimuat);
                    if (gantiJenis) igdLayout.buka(SatuSehatRujukanIgdLayout.KLINIS);
                    if (adaSalinanLokal) {
                        baselineDraf = null;
                        tandaiDrafBerubah();
                    }
                    setBusy(false, draft.version > 0 ? "Draf dipulihkan dari database." : "Data kunjungan dimuat.");
                    if (!gantiJenis) fokusIdentitasPasien();
                    if (!visit.warnings.isEmpty()) toast("Data kunjungan dimuat dengan catatan. Periksa Lihat detail.", true);
                    tampilkanHasilIdentitas(visit, false);
                    muatKriteriaOtomatis();
                } catch (Exception ex) {
                    setBusy(false, "Pemuatan belum berhasil. Data sebelumnya tetap tersedia.");
                    failure("Memuat kunjungan", ex);
                }
            }
        }.execute();
    }

    private static boolean warisiIsianRujukan(SatuSehatRujukanIGDRanapDraft tujuan,
            SatuSehatRujukanIGDRanapDraft asal) {
        java.util.Set<String> isianBersama = java.util.Set.of(
                "igd_anamnesis", "igd_tindakan_ringkas", "igd_jaminan", "therapy", "clinical",
                "reason", "care", "transport", "diagnosis_code", "diagnosis_name", "hasil_lab", "hasil_radiologi");
        boolean berubah = false;
        for (String key : SatuSehatRujukanIGDRanapDraft.FIELDS) {
            if (!key.startsWith("igd_vital_") && !isianBersama.contains(key)) continue;
            String nilai = asal.get(key);
            if (!nilai.isEmpty() && !nilai.equals(tujuan.get(key))) {
                tujuan.set(key, nilai);
                berubah = true;
            }
        }
        return berubah;
    }

    private void applyVisit(SatuSehatRujukanIGDRanapRepository.Visit loaded){
        restoring=true;
        try{visit=loaded;draft=loaded.draft.copy();jenis=draft.jenis;draftAvailable=loaded.draftAvailable;
            pendekatanRujukan.setSelectedItem(Pendekatan.dariDraf(draft.get("referral_approach")));
            kodeTindakanDitampilkan = "";
            saranTindakanRanap.tampilkanPilihan("");
            aturIsianKebutuhan();
            aturKolomKandidat(jenis == SatuSehatRujukanIGDRanapDraft.Jenis.RANAP);
            name.setText(loaded.name);rm.setText("No. RM  "+loaded.noRm);rawat.setText("No. Rawat  "+loaded.noRawat);
            name.setToolTipText(loaded.name);rm.setToolTipText("No. RM: "+loaded.noRm);rawat.setToolTipText("No. Rawat: "+loaded.noRawat);
            String sepText=String.join(", ",loaded.sepNumbers);sep.setText(loaded.sepNumbers.isEmpty()?"SEP belum tercatat":loaded.sepNumbers.size()>1?"SEP: "+loaded.sepNumbers.size()+" nomor tercatat":"SEP  "+sepText);
            sep.setToolTipText("Referensi lokal: "+sepText+". Bukan validasi eligibilitas atau SEP aktif.");
            {
                pencarianPasienIgd.setText("");
                namaRsAsalIgd = str(akses.getnamars());
                hentikanPemuatanAlamat();
                cacheAlamatFaskes.clear();
                kartuDaftarIgd.kosongkanRincian();
                verifikasiPetugasIgd++;
                ihsPetugasIgd.setText("IHS petugas diperiksa saat kartu dibuka.");
            }
            muatFieldDraf();
            setTransportFromDraft(draft.get("transport"));
            applyDefaultReferralArea();
            if (!modeIgd()) muatWilayahRanap();
            applyDiagnosisMapping(false,false);
            restoreWorkflowState();
            pulihkanPilihanKriteriaRanap();
            langkahFaskesRanap = LangkahFaskes.RINGKASAN;
            sorotanRanap = "";
            pilihBanyakRanap.setSelected(collectCandidates().stream().filter(c -> c.selected).count() > 1);
            pencarianFaskesIgd.setText("");
            updateClinicalLabels();
            updateWorkflowLabels();
            String note="Identitas SATUSEHAT diperiksa otomatis saat kunjungan dimuat. Gunakan Buat Encounter untuk menjalankan ulang pengisian empat referensi. Sumber nilai klinis: draf yang dimuat; prosedur awal berasal dari prosedur_pasien sesuai jenis kunjungan.\nNilai kosong berarti belum tersedia pada sumber yang dimuat, bukan hasil pemeriksaan normal atau tidak ada alergi.\nKelompok Layanan dan Clinical Speciality dicoba dipetakan dari diagnosis. Status IGD/kegawatdaruratan tetap mengikuti konteks pelayanan dan Questionnaire Q100, bukan Kelompok Layanan. Kode terminologi yang belum tervalidasi tidak dibuat-buat dan harus dipilih manual.\nTahap II mengirim workflow rujukan (Task/Bundle/ServiceRequest). ID Condition mengikuti diagnosis yang dipilih.";
            if(!loaded.warnings.isEmpty())note+="\n\n"+String.join("\n",loaded.warnings);
            if(draft.version>0)note+="\n\nDraf v"+draft.version+" / "+draft.updatedAt+" / "+draft.updatedBy;
            sources.setText(note);
            sources.setCaretPosition(0);
            simpanDrafJeda.stop();
            dirty = false;
            drafGagalSimpan = false;
            baselineDraf = capture();
            selectedStage = 0;
            igdLayout.buka(SatuSehatRujukanIgdLayout.PASIEN);
            showPage(0);
            fokusIdentitasPasien();
        }finally{restoring=false;}
    }
    private void muatFieldDraf() {
        for (Map.Entry<String, JTextComponent> f : fields.entrySet()) {
            String key = f.getKey();
            if ("diagnosis_name".equals(key)) saranDiagnosa.tampilkanPilihan(draft.get(key));
            else f.getValue().setText(draft.get(key));
            f.getValue().setCaretPosition(0);
        }
        {
            for (Map.Entry<String,JTextComponent> f : isianIgd.entrySet()) {
                f.getValue().setText(draft.get(f.getKey()));
                f.getValue().setCaretPosition(0);
            }
            vitalIgd.muat(draft,visit);
            String pilihan = or(draft.get("igd_jaminan"),kategoriJaminanIgd(visit.insurer));
            if (pilihan.isEmpty()) jaminanIgd.setSelectedIndex(-1);
            else jaminanIgd.setSelectedItem(pilihan);
        }
    }

    private SatuSehatRujukanIGDRanapRepository.PetugasIgd petugasTampilIgd() {
        if (tugasRujukanDikirim()) return new SatuSehatRujukanIGDRanapRepository.PetugasIgd(
                draft.get("escort"), draft.get("igd_nik_petugas"), draft.get("igd_telepon_petugas"));
        return visit == null || visit.petugasIgd == null
                ? new SatuSehatRujukanIGDRanapRepository.PetugasIgd("","","") : visit.petugasIgd;
    }

    private boolean validasiVitalIgd() {
        if (!modeIgd()) return true;
        String pesan = vitalIgd.validasi();
        if (pesan.isEmpty()) return true;
        bukaTahapIgd(SatuSehatRujukanIgdLayout.KLINIS);
        toast(pesan,true);
        return false;
    }

    private boolean validasiPilihanDiagnosa() {
        if (!saranDiagnosa.sedangDiketik()) return true;
        toast("Pilih satu diagnosis dari daftar atau tekan Esc untuk kembali ke diagnosis sebelumnya.", true);
        bukaTahapIgd(SatuSehatRujukanIgdLayout.KLINIS);
        SwingUtilities.invokeLater(saranDiagnosa::fokuskan);
        return false;
    }

    private SatuSehatRujukanIGDRanapDraft capture(){
        SatuSehatRujukanIGDRanapDraft d=draft.copy();
        for(Map.Entry<String,JTextComponent> f:fields.entrySet())d.set(f.getKey(),f.getValue().getText());
        {
            for (String key : isianIgd.keySet()) d.set(key, isiIgd(key));
            d.set("igd_jaminan",str(jaminanIgd.getSelectedItem()));
            vitalIgd.simpan(d,visit);
            SatuSehatRujukanIGDRanapRepository.PetugasIgd petugas = petugasTampilIgd();
            d.set("escort",petugas.nama);
            d.set("igd_nik_petugas",petugas.nik);
            d.set("igd_telepon_petugas",petugas.kontak);
        }
        d.set("transport",selectedTransportValue());
        if(apiClient!=null){
            try{
                d.set("criteria_state_json",apiClient.questionsJson(collectCriteria()));
                d.set("candidate_state_json",apiClient.compactCandidates(collectCandidates()));
                d.set("approval_state_json",apiClient.compactApprovals(collectApprovals()));
            }catch(Exception ex){throw new IllegalStateException("State workflow tidak dapat diserialisasi: "+ex.getMessage(),ex);}
        }
        d.set("last_api_action",lastApiAction);d.set("last_api_request",lastApiRequest);d.set("last_api_response",lastApiResponse);
        return d;
    }
    private void tandaiDrafBerubah() {
        dirty = true;
        drafGagalSimpan = false;
        revisiDraf++;
        jadwalkanSimpanDraf();
    }

    private boolean dapatSimpanDraf() {
        return !preview && draftAvailable && !operator.isEmpty() && matchesLoaded();
    }

    private void jadwalkanSimpanDraf() {
        if (dirty && !restoring && !busy && !menyimpanDraf && !drafGagalSimpan && dapatSimpanDraf()) {
            simpanDrafJeda.restart();
        }
    }

    private void simpanDrafOtomatis() {
        if (!dirty || busy || menyimpanDraf || !dapatSimpanDraf() || saranDiagnosa.sedangDiketik()
                || (criteriaTable != null && criteriaTable.isEditing())) return;
        SatuSehatRujukanIGDRanapDraft snapshot = capture();
        if (baselineDraf != null && SatuSehatRujukanIGDRanapDraft.FIELDS.stream()
                .allMatch(key -> snapshot.get(key).equals(baselineDraf.get(key)))) {
            dirty = false;
            refreshStatus();
            return;
        }
        mulaiSimpanDraf(snapshot, false, null, false);
    }

    private boolean selesaikanEditDraf() {
        if (criteriaTable != null && criteriaTable.isEditing() && !criteriaTable.getCellEditor().stopCellEditing()) return false;
        return approvalTable == null || !approvalTable.isEditing() || approvalTable.getCellEditor().stopCellEditing();
    }

    private void saveDraft(Runnable after) { saveDraft(after, true); }

    private void saveDraft(Runnable after, boolean showSuccessToast) {
        if (preview || busy || draft == null || !draftAvailable || !validasiPilihanDiagnosa() || !selesaikanEditDraf()) return;
        if (!matchesLoaded()) {
            toast("Identitas draf tidak sesuai kunjungan. Buka kembali pasien dari daftar.", true);
            return;
        }
        if (operator.isEmpty()) {
            toast("Sesi operator belum dikenali. Buka form melalui akun Khanza yang aktif.", true);
            return;
        }
        simpanDrafJeda.stop();
        setBusy(true, "Menyimpan draf ke database...");
        // Satu penulisan per waktu agar penyimpanan otomatis dan manual memakai versi yang sama.
        Runnable simpan = () -> mulaiSimpanDraf(capture(), true, after, showSuccessToast);
        if (menyimpanDraf) simpanSetelahAktif = simpan;
        else simpan.run();
    }

    private void mulaiSimpanDraf(SatuSehatRujukanIGDRanapDraft snapshot, boolean eksplisit,
            Runnable after, boolean showSuccessToast) {
        final String siapa = operator;
        final long revisi = revisiDraf;
        menyimpanDraf = true;
        perbaruiStatusDraf();
        new SwingWorker<SatuSehatRujukanIGDRanapDraft,Void>() {
            @Override protected SatuSehatRujukanIGDRanapDraft doInBackground() throws Exception {
                return repository.save(snapshot, siapa);
            }

            @Override protected void done() {
                menyimpanDraf = false;
                boolean berhasil = false;
                try {
                    SatuSehatRujukanIGDRanapDraft simpan = get();
                    if (revisiDraf == revisi && (!busy || eksplisit)) {
                        draft = simpan;
                        dirty = false;
                    } else {
                        draft.version = simpan.version;
                        draft.updatedAt = simpan.updatedAt;
                        draft.updatedBy = simpan.updatedBy;
                    }
                    visit.draft = simpan.copy();
                    baselineDraf = simpan;
                    drafGagalSimpan = false;
                    drafDalamSesi.remove(simpan.jenis);
                    berhasil = true;
                } catch (Exception ex) {
                    dirty = true;
                    drafGagalSimpan = true;
                    if (simpanSetelahAktif == null) failure("Menyimpan draf", ex);
                }
                if (simpanSetelahAktif != null) {
                    Runnable tertunda = simpanSetelahAktif;
                    simpanSetelahAktif = null;
                    tertunda.run();
                    return;
                }
                if (eksplisit) setBusy(false, berhasil ? "Draf tersimpan di database." : "Draf belum tersimpan. Isian tetap tersedia.");
                else refreshStatus();
                if (berhasil) {
                    if (showSuccessToast) toast("Draf " + jenis.label + " berhasil disimpan.", false);
                    if (after != null) after.run();
                    else jadwalkanSimpanDraf();
                }
            }
        }.execute();
    }

    private void restoreWorkflowState(){
        criteriaModel.setRowCount(0);candidateModel.setRowCount(0);approvalModel.setRowCount(0);criteriaGroupId.clear();criteriaGroupText.clear();
        lastApiAction=draft.get("last_api_action");lastApiRequest=draft.get("last_api_request");lastApiResponse=draft.get("last_api_response");
        if (modeIgd()) tampilkanBarisKriteriaIgd();
        if(apiClient==null)return;
        try{populateCriteria(apiClient.parseQuestionsJson(draft.get("criteria_state_json")));}catch(Exception ex){/* state lama/kosong diabaikan */}
        try{populateCandidates(apiClient.parseCompactCandidates(draft.get("candidate_state_json")));}catch(Exception ex){/* state lama/kosong diabaikan */}
        try{populateApprovals(apiClient.parseCompactApprovals(draft.get("approval_state_json")));}catch(Exception ex){/* state lama/kosong diabaikan */}
    }

    private void pulihkanPilihanKriteriaRanap() {
        if (modeIgd() || pendekatanTerpilih() != Pendekatan.PILIH) return;
        Pendekatan pilihan = Pendekatan.PILIH;
        for (int i = 0; i < criteriaModel.getRowCount(); i++) {
            Pendekatan jenisKriteria = jenisKriteriaPendekatan(i);
            String jawaban = str(criteriaModel.getValueAt(i, 3));
            boolean dipilih = jenisKriteria == Pendekatan.TINDAKAN ? !jawaban.isEmpty()
                    : jenisKriteria != Pendekatan.PILIH && "Ya".equals(normalizeBooleanAnswer(jawaban));
            if (dipilih) {
                if (pilihan != Pendekatan.PILIH) return;
                pilihan = jenisKriteria;
            }
        }
        if (kriteriaMendukungPendekatan(pilihan)) {
            pendekatanRujukan.setSelectedItem(pilihan);
            draft.set("referral_approach", pilihan.name());
        }
    }
    private boolean tugasRujukanDikirim() {
        return draft != null && (!draft.get("careplan_id").isEmpty()
                || !draft.get("approval_state_json").isEmpty() && approvalModel.getRowCount() > 0
                || !draft.get("service_request_id").isEmpty());
    }

    private SatuSehatRujukanKompetensiData.Kelompok kelompokTerpilih() {
        return (SatuSehatRujukanKompetensiData.Kelompok) kelompokLayanan.getSelectedItem();
    }

    private void pilihKelompokLayanan() {
        if (memuatKelompokLayanan || restoring || draft == null || tugasRujukanDikirim()) return;
        SatuSehatRujukanKompetensiData.Kelompok kelompok = kelompokTerpilih();
        if (kelompok == null) return;
        int sebelumnya = mdcDiagnosisRanap;
        boolean diagnosisBerubah = !modeIgd() && !value("diagnosis_code").isEmpty()
                && !diagnosisSesuaiMdcRanap(value("diagnosis_code"), kelompok.nomorWorkbook);
        if (diagnosisBerubah && workflowStarted() && JOptionPane.showConfirmDialog(this,
                "Pilihan MDC mengubah diagnosis rujukan dan memerlukan pencarian baru. Lanjutkan?",
                "Ganti Kelompok Layanan", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            memuatKelompokLayanan = true;
            for (int i = 0; i < kelompokLayanan.getItemCount(); i++) {
                if (kelompokLayanan.getItemAt(i).nomorWorkbook == sebelumnya) {
                    kelompokLayanan.setSelectedIndex(i);
                    break;
                }
            }
            if (sebelumnya == 0) kelompokLayanan.setSelectedItem(null);
            memuatKelompokLayanan = false;
            return;
        }
        mdcDiagnosisRanap = kelompok.nomorWorkbook;
        if (!modeIgd()) langkahFaskesRanap = LangkahFaskes.RINGKASAN;

        if (criteriaTable != null && criteriaTable.isEditing()) criteriaTable.getCellEditor().cancelCellEditing();
        restoring = true;
        try {
            for (int i = 0; i < criteriaModel.getRowCount(); i++) {
                String pertanyaan = str(criteriaModel.getValueAt(i, 1));
                if ((!modeIgd() && jenisKriteriaPendekatan(i) == Pendekatan.TINDAKAN)
                        || (BPJSRujukanSatuSehat.isKriteriaTindakanMedis(pertanyaan)
                        && isTextCriterion(str(criteriaModel.getValueAt(i, 2))))) {
                    criteriaModel.setValueAt("", i, 3);
                }
            }
            String[] kunci = {"task_candidate_id", "task_candidate_response_id", "candidate_query_signature",
                    "candidate_state_json", "selected_org_id", "selected_org_name"};
            for (String key : kunci) draft.set(key, "");
            candidateModel.setRowCount(0);
            candidateSearchField.setText("");
            if (diagnosisBerubah) {
                for (String key : new String[]{"diagnosis_code", "diagnosis_name", "condition_id"}) {
                    fields.get(key).setText("");
                    draft.set(key, "");
                }
                visit.diagnosisCode = "";
                visit.diagnosisName = "";
                visit.conditionId = "";
                saranDiagnosa.tampilkanPilihan("");
            }
            terapkanKelompok(kelompok, true);
            if (!modeIgd()) saranTindakanRanap.tampilkanPilihan("");
        } finally {
            restoring = false;
        }
        if (diagnosisBerubah) resetWorkflowForClinicalChange("Diagnosis tidak sesuai dengan MDC baru. Pilih diagnosis.");
        tandaiDrafBerubah();
        updateWorkflowLabels();
        refresh();
    }

    private void applyDiagnosisMapping(boolean force, boolean notify) {
        if (draft == null) return;
        String diagnosis = draft.get("diagnosis_code");
        boolean igd = modeIgd();
        String namaTersimpan = force && igd ? "" : value("service_group_display");
        SatuSehatRujukanKompetensiData.Kelompok[] cocok = SatuSehatRujukanKompetensiData.pilihan(diagnosis);
        SatuSehatRujukanKompetensiData.Kelompok terpilih = null;
        SatuSehatRujukanKompetensiData.Kelompok[] pilihan = igd ? cocok : daftarMdcRanap();
        for (SatuSehatRujukanKompetensiData.Kelompok kelompok : pilihan) {
            if (kelompok.nama.equalsIgnoreCase(namaTersimpan)
                    && (igd || diagnosis.isEmpty() || diagnosisSesuaiMdcRanap(diagnosis, kelompok.nomorWorkbook))) {
                terpilih = kelompok;
                break;
            }
        }
        if (terpilih == null && cocok.length == 1 && (namaTersimpan.isEmpty() || !igd)) terpilih = cocok[0];
        mdcDiagnosisRanap = !igd && terpilih != null ? terpilih.nomorWorkbook : 0;

        memuatKelompokLayanan = true;
        try {
            kelompokLayanan.setModel(new DefaultComboBoxModel<>(pilihan));
            kelompokLayanan.setSelectedItem(terpilih);
        } finally {
            memuatKelompokLayanan = false;
        }
        boolean manual = !diagnosis.isEmpty() && (igd ? pilihan.length == 0 : terpilih != null && terpilih.kodeSatuSehat.isEmpty());
        kelompokPilihan.setVisible(!igd);
        kelompokManual.setVisible(!igd && manual);
        kolomKodeKelompok.setVisible(!igd && manual);
        fields.get("service_group_code").setEditable(manual);
        fields.get("service_group_display").setEditable(manual);
        if (force && terpilih == null) {
            for (String key : new String[]{"service_group_code", "service_group_display",
                    "clinical_speciality_code", "clinical_speciality_display"}) {
                fields.get(key).setText("");
                draft.set(key, "");
            }
        }
        if (terpilih != null) {
            terapkanKelompok(terpilih, force);
        } else {
            diagnosisMappingInfo.setText(diagnosis.isEmpty() ? ""
                    : manual ? "ICD-10 belum tercantum pada referensi kompetensi."
                    : modeIgd() ? "Pilih Clinical Speciality sesuai tujuan rujukan."
                    : "Pilih Kelompok Layanan sesuai kebutuhan rujukan.");
            diagnosisMappingInfo.setForeground(AMBER);
            diagnosisMappingInfo.setVisible(!diagnosis.isEmpty());
        }
        if (notify && terpilih == null && !diagnosis.isEmpty()) toast(diagnosisMappingInfo.getText(), true);
    }

    private static SatuSehatRujukanKompetensiData.Kelompok[] daftarMdcRanap() {
        List<SatuSehatRujukanKompetensiData.Kelompok> daftar = new ArrayList<>();
        for (int nomor = 1; !SatuSehatRujukanKompetensiData.display(nomor).isEmpty(); nomor++) {
            daftar.add(new SatuSehatRujukanKompetensiData.Kelompok(nomor));
        }
        return daftar.toArray(new SatuSehatRujukanKompetensiData.Kelompok[0]);
    }

    private void terapkanKelompok(SatuSehatRujukanKompetensiData.Kelompok kelompok, boolean ganti) {
        SatuSehatRujukanDiagnosisMapping.Result hasil = SatuSehatRujukanDiagnosisMapping.untukKelompok(
                draft.get("diagnosis_code"), draft.get("diagnosis_name"), kelompok.nomorWorkbook);
        boolean namaBerubah = !kelompok.nama.equalsIgnoreCase(value("service_group_display"));
        JTextComponent nama = fields.get("service_group_display");
        nama.setText(kelompok.nama);
        nama.setEditable(false);
        if (ganti || namaBerubah || (!kelompok.kodeSatuSehat.isEmpty() && !tugasRujukanDikirim())
                || value("service_group_code").isEmpty() || "TK000562".equalsIgnoreCase(value("service_group_code"))) {
            fields.get("service_group_code").setText(kelompok.kodeSatuSehat);
        }
        String spesialis = value("clinical_speciality_code");
        if (ganti || namaBerubah || spesialis.isEmpty() || isLegacyClinicalSpecialityCode(spesialis)) {
            fields.get("clinical_speciality_code").setText(hasil.clinicalSpecialityCode);
            fields.get("clinical_speciality_display").setText(hasil.clinicalSpecialityDisplay);
        }
        draft.set("service_group_system", DEFAULT_SERVICE_GROUP_SYSTEM);
        for (String key : new String[]{"service_group_code", "service_group_display",
                "clinical_speciality_code", "clinical_speciality_display"}) {
            draft.set(key, value(key));
        }
        tampilkanStatusPemetaan();
    }

    private void tampilkanStatusPemetaan() {
        if (value("service_group_display").isEmpty()) return;
        boolean kodeKelompokKosong = value("service_group_code").isEmpty();
        boolean spesialisKosong = value("clinical_speciality_code").isEmpty()
                || value("clinical_speciality_display").isEmpty();
        String pesan = kodeKelompokKosong && !modeIgd() ? "Lengkapi kode Kelompok Layanan. " : "";
        if (spesialisKosong) pesan += "Pilih Clinical Speciality sesuai tujuan rujukan.";
        diagnosisMappingInfo.setText(pesan);
        diagnosisMappingInfo.setForeground(AMBER);
        diagnosisMappingInfo.setVisible(!pesan.isEmpty());
    }

    private void applyDefaultReferralArea(){
        applyDefaultField("province_code",DEFAULT_PROVINCE_CODE);
        applyDefaultField("province_display",DEFAULT_PROVINCE_DISPLAY);
        applyDefaultField("city_code",DEFAULT_CITY_CODE);
        applyDefaultField("city_display",DEFAULT_CITY_DISPLAY);
        // Collection resmi menggunakan system terminologi ini untuk Kelompok Layanan.
        applyDefaultField("service_group_system",DEFAULT_SERVICE_GROUP_SYSTEM);
    }
    private void applyDefaultField(String key,String value){
        if(draft!=null&&draft.get(key).isEmpty())draft.set(key,value);
    }
    private void applyDefaultAreaToCriteria(){
        String provinceCode=or(draft.get("province_code"),DEFAULT_PROVINCE_CODE);
        String provinceDisplay=or(draft.get("province_display"),DEFAULT_PROVINCE_DISPLAY);
        String cityCode=or(draft.get("city_code"),DEFAULT_CITY_CODE);
        String cityDisplay=or(draft.get("city_display"),DEFAULT_CITY_DISPLAY);
        for(int i=0;i<criteriaModel.getRowCount();i++){
            String linkId=str(criteriaModel.getValueAt(i,0));
            String question=str(criteriaModel.getValueAt(i,1));
            if (!isAreaCriterionForRow(i)) continue;
            if(isProvinceCriterion(linkId,question))criteriaModel.setValueAt(ADMIN_AREA_SYSTEM+"|"+provinceCode+"|"+provinceDisplay,i,3);
            else if(isCityCriterion(linkId,question))criteriaModel.setValueAt(ADMIN_AREA_SYSTEM+"|"+cityCode+"|"+cityDisplay,i,3);
        }
    }
    private boolean isAreaCriterionForRow(int row) {
        String tipe = str(criteriaModel.getValueAt(row, 2)).toLowerCase(Locale.ROOT);
        if ("boolean".equals(tipe)) return false;
        String teks = str(criteriaModel.getValueAt(row, 1));
        if (isAreaCriterion("", teks)) return true;
        return ("coding".equals(tipe) || "choice".equals(tipe) || "open-choice".equals(tipe))
                && isAreaCriterion(str(criteriaModel.getValueAt(row, 0)), teks);
    }

    private static boolean isAreaCriterion(String linkId,String text){return isProvinceCriterion(linkId,text)||isCityCriterion(linkId,text);}
    private static boolean isProvinceCriterion(String linkId,String text){
        String q=text==null?"":text.toLowerCase();
        return "1.1".equals(linkId)||q.contains("provinsi")||q.contains("propinsi");
    }
    private static boolean isCityCriterion(String linkId,String text){
        String q=text==null?"":text.toLowerCase().trim();
        return "1.2".equals(linkId)||q.contains("kabupaten/kota")||q.contains("kab/kota")||q.startsWith("kode kabupaten")||"kabupaten".equals(q)||"kota".equals(q);
    }
    private List<SatuSehatRujukanIGDRanapApi.Question> collectCriteria(){
        List<SatuSehatRujukanIGDRanapApi.Question> out=new ArrayList<SatuSehatRujukanIGDRanapApi.Question>();
        for(int i=0;i<criteriaModel.getRowCount();i++){
            SatuSehatRujukanIGDRanapApi.Question q=new SatuSehatRujukanIGDRanapApi.Question();
            q.linkId=str(criteriaModel.getValueAt(i,0));q.text=str(criteriaModel.getValueAt(i,1));q.type=str(criteriaModel.getValueAt(i,2));q.answer=str(criteriaModel.getValueAt(i,3));
            q.groupLinkId=criteriaGroupId.containsKey(q.linkId)?criteriaGroupId.get(q.linkId):"";
            q.group=criteriaGroupText.containsKey(q.linkId)?criteriaGroupText.get(q.linkId):"";out.add(q);
        }return out;
    }
    private List<SatuSehatRujukanIGDRanapApi.Question> collectReferralCriteria(){
        List<SatuSehatRujukanIGDRanapApi.Question> out=new ArrayList<SatuSehatRujukanIGDRanapApi.Question>();
        List<SatuSehatRujukanIGDRanapApi.Question> criteria = collectCriteria();
        for (int row = 0; row < criteria.size(); row++) {
            if (isAreaCriterionForRow(row)) continue;
            SatuSehatRujukanIGDRanapApi.Question pertanyaan=criteria.get(row);
            if(modeIgd()&&"boolean".equalsIgnoreCase(pertanyaan.type))
                pertanyaan.answer="Ya".equals(normalizeBooleanAnswer(pertanyaan.answer))?"Ya":"Tidak";
            out.add(pertanyaan);
        }
        return out;
    }
    private List<SatuSehatRujukanIGDRanapApi.Candidate> collectCandidates(){
        List<SatuSehatRujukanIGDRanapApi.Candidate> out=new ArrayList<SatuSehatRujukanIGDRanapApi.Candidate>();
        for(int i=0;i<candidateModel.getRowCount();i++){
            SatuSehatRujukanIGDRanapApi.Candidate c=new SatuSehatRujukanIGDRanapApi.Candidate();
            c.selected=Boolean.TRUE.equals(candidateModel.getValueAt(i,0));c.orgId=str(candidateModel.getValueAt(i,1));c.name=str(candidateModel.getValueAt(i,2));
            c.bpjsCode=str(candidateModel.getValueAt(i,3));c.strata=str(candidateModel.getValueAt(i,4));c.distance=str(candidateModel.getValueAt(i,5));
            c.eta=str(candidateModel.getValueAt(i,6));c.bed=str(candidateModel.getValueAt(i,7));c.schedule=str(candidateModel.getValueAt(i,8));if ("—".equals(c.schedule)) c.schedule="";
            c.roomNames = str(candidateModel.getValueAt(i, KOLOM_NAMA_KAMAR));
            if ("—".equals(c.roomNames)) c.roomNames = "";
            SatuSehatRujukanIGDRanapApi.Candidate metadata =
                    (SatuSehatRujukanIGDRanapApi.Candidate)candidateModel.getValueAt(i, KOLOM_METADATA_KANDIDAT);
            if (metadata != null) {
                c.kemkesCode = metadata.kemkesCode;
                c.address = metadata.address;
                c.bedDetails.addAll(metadata.bedDetails);
            }
            out.add(c);
        }return out;
    }
    private List<SatuSehatRujukanIGDRanapApi.Approval> collectApprovals(){
        List<SatuSehatRujukanIGDRanapApi.Approval> out=new ArrayList<SatuSehatRujukanIGDRanapApi.Approval>();
        for(int i=0;i<approvalModel.getRowCount();i++){
            SatuSehatRujukanIGDRanapApi.Approval a=new SatuSehatRujukanIGDRanapApi.Approval();
            a.finalChoice=Boolean.TRUE.equals(approvalModel.getValueAt(i,0));a.orgId=str(approvalModel.getValueAt(i,1));a.name=str(approvalModel.getValueAt(i,2));
            a.taskId=str(approvalModel.getValueAt(i,3));a.status=str(approvalModel.getValueAt(i,4));a.decision=str(approvalModel.getValueAt(i,5));out.add(a);
        }return out;
    }
    private void populateCriteria(List<SatuSehatRujukanIGDRanapApi.Question> rows){
        boolean before=restoring;restoring=true;
        try{
            criteriaModel.setRowCount(0);criteriaGroupId.clear();criteriaGroupText.clear();
            if(rows!=null)for(SatuSehatRujukanIGDRanapApi.Question q:rows){
                criteriaModel.addRow(new Object[]{q.linkId,q.text,q.type,q.answer});
                if(q.linkId!=null){criteriaGroupId.put(q.linkId,q.groupLinkId==null?"":q.groupLinkId);criteriaGroupText.put(q.linkId,q.group==null?"":q.group);}
            }
            applyDefaultAreaToCriteria();
        }finally{restoring=before;}
        if (modeIgd()) tampilkanBarisKriteriaIgd();
        if(criteriaTable!=null)SwingUtilities.invokeLater(new Runnable(){@Override public void run(){fitTableColumns(criteriaTable,18,560);resizeCriteriaCard();}});
    }
    private void populateCandidates(List<SatuSehatRujukanIGDRanapApi.Candidate> rows){
        boolean before = restoring;
        restoring = true;
        try {
            hentikanPemuatanAlamat();
            candidateSearchField.setText("");
            candidateModel.setRowCount(0);
            if (rows != null) for (SatuSehatRujukanIGDRanapApi.Candidate c : rows) {
                if (c.address.isEmpty()) c.address = cacheAlamatFaskes.getOrDefault(c.orgId, "");
                candidateModel.addRow(new Object[]{c.selected,c.orgId,c.name,c.bpjsCode,c.strata,c.distance,c.eta,
                        c.bed,or(c.schedule,"—"),or(c.roomNames,"—"),c});
            }
        } finally {
            restoring = before;
        }
        if(candidateTable!=null)SwingUtilities.invokeLater(new Runnable(){@Override public void run(){sesuaikanKolomKandidat();applyCandidateFilter();saringFaskesIgd();if(candidateModel.getRowCount()>0)focusCandidateSearch();}});
    }
    private void populateApprovals(List<SatuSehatRujukanIGDRanapApi.Approval> rows){
        boolean before=restoring;restoring=true;try{approvalModel.setRowCount(0);if(rows!=null)for(SatuSehatRujukanIGDRanapApi.Approval a:rows)approvalModel.addRow(new Object[]{a.finalChoice,a.orgId,a.name,a.taskId,a.status,a.decision});}finally{restoring=before;}
        if(approvalTable!=null)SwingUtilities.invokeLater(new Runnable(){@Override public void run(){fitTableColumns(approvalTable, 18, 360);}});
    }
    private void tampilkanBarisKriteriaIgd() {
        barisKriteriaIgd.removeAll();
        jawabanIgd.clear();
        for (int i = 0; i < criteriaModel.getRowCount(); i++) {
            if (isAreaCriterionForRow(i)) continue;
            final int row = i;
            String id = str(criteriaModel.getValueAt(row, 0));
            String pertanyaan = str(criteriaModel.getValueAt(row, 1));
            String tipe = str(criteriaModel.getValueAt(row, 2));
            String jawaban = str(criteriaModel.getValueAt(row, 3));
            JPanel baris = new RoundPanel(Color.WHITE, new Color(240, 212, 221), 12);
            baris.setLayout(new BoxLayout(baris, BoxLayout.Y_AXIS));
            baris.setAlignmentX(Component.LEFT_ALIGNMENT);
            if ("boolean".equalsIgnoreCase(tipe)) {
                JCheckBox centang = new JCheckBox(pertanyaan);
                centang.setName("kriteria_igd_"+id);
                centang.setSelected("Ya".equals(normalizeBooleanAnswer(jawaban)));
                centang.setFont(BODY);
                centang.setForeground(new Color(129,45,70));
                centang.setIcon(new IkonCentangIgd(false));
                centang.setSelectedIcon(new IkonCentangIgd(true));
                centang.setOpaque(false);
                centang.setAlignmentX(0);
                centang.setBorder(BorderFactory.createEmptyBorder(7,8,7,8));
                centang.setMaximumSize(new Dimension(Integer.MAX_VALUE,centang.getPreferredSize().height));
                centang.addActionListener(e -> criteriaModel.setValueAt(centang.isSelected()?"Ya":"Tidak",row,3));
                jawabanIgd.add(centang);
                baris.add(centang);
            } else {
                JTextArea judul=readOnly(1);
                judul.setText(pertanyaan);
                baris.add(judul);
                if (!"display".equalsIgnoreCase(tipe)) {
                    JTextField nilai = new JTextField(jawaban, 16);
                    nilai.getAccessibleContext().setAccessibleName(pertanyaan);
                    nilai.getDocument().addDocumentListener(listener(() -> criteriaModel.setValueAt(nilai.getText(), row, 3)));
                    jawabanIgd.add(nilai);
                    JPanel input=flow();input.add(nilai);baris.add(input);
                }
            }
            barisKriteriaIgd.add(baris);
            barisKriteriaIgd.add(Box.createVerticalStrut(6));
        }
        if (barisKriteriaIgd.getComponentCount() == 0) {
            barisKriteriaIgd.add(label("Kriteria dimuat setelah diagnosis dan identitas SATUSEHAT tersedia.", SMALL, MUTED));
        }
        int tinggi=0;
        for(Component baris:barisKriteriaIgd.getComponents())tinggi+=baris.getPreferredSize().height;
        barisKriteriaIgd.setMinimumSize(new Dimension(0,tinggi));
        barisKriteriaIgd.setPreferredSize(new Dimension(1,tinggi));
        barisKriteriaIgd.setMaximumSize(new Dimension(Integer.MAX_VALUE,tinggi));
        boolean bisaMenjawab = modeIgd() && visit != null && !busy && !tugasRujukanDikirim();
        jawabanIgd.forEach(input -> input.setEnabled(bisaMenjawab));
        barisKriteriaIgd.revalidate();
        kartuKriteriaIgd.revalidate();
        barisKriteriaIgd.repaint();
    }

    private void resizeCriteriaCard(){
        if(criteriaTable==null||criteriaScrollPane==null)return;
        int headerHeight=criteriaTable.getTableHeader()==null?24:criteriaTable.getTableHeader().getPreferredSize().height;
        int rows=Math.max(1,criteriaTable.getRowCount());
        int height=headerHeight+(rows*criteriaTable.getRowHeight())+4;
        Dimension size=new Dimension(980,height);
        criteriaScrollPane.setPreferredSize(size);
        criteriaScrollPane.setMinimumSize(new Dimension(100,height));
        criteriaScrollPane.setMaximumSize(new Dimension(Integer.MAX_VALUE,height));
        criteriaScrollPane.revalidate();
        if(criteriaCard!=null){criteriaCard.revalidate();criteriaCard.repaint();}
    }
    private static final class IkonCentangIgd implements Icon {
        private final boolean dipilih;
        IkonCentangIgd(boolean dipilih) { this.dipilih = dipilih; }
        @Override public int getIconWidth() { return 16; }
        @Override public int getIconHeight() { return 16; }
        @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color aksen = c.isEnabled() ? new Color(181,45,80) : new Color(160,125,135);
                g.setColor(dipilih ? aksen : Color.WHITE);
                g.fillRoundRect(x+1,y+1,13,13,4,4);
                g.setColor(aksen);
                g.drawRoundRect(x+1,y+1,13,13,4,4);
                if (dipilih) {
                    g.setColor(Color.WHITE);
                    g.setStroke(new BasicStroke(1.6f));
                    g.drawPolyline(new int[]{x+4,x+7,x+12},new int[]{y+8,y+11,y+5},3);
                }
            } finally { g.dispose(); }
        }
    }

    private void focusCriteriaCard(){
        if (modeIgd()) {
            SwingUtilities.invokeLater(() -> {
                if (selectedStage == 0 && kartuKriteriaIgd.isShowing()) {
                    kartuKriteriaIgd.scrollRectToVisible(new Rectangle(0, 0, kartuKriteriaIgd.getWidth(), 104));
                }
            });
            return;
        }
        SwingUtilities.invokeLater(new Runnable(){@Override public void run(){
            SwingUtilities.invokeLater(new Runnable(){@Override public void run(){
                if (!criteriaCard.isShowing()) return;
                Component target = tindakanRanap.isEnabled() ? tindakanRanap : pendekatanRujukan;
                Rectangle batas = SwingUtilities.convertRectangle(target,
                        new Rectangle(0, 0, target.getWidth(), target.getHeight()), criteriaCard);
                criteriaCard.scrollRectToVisible(new Rectangle(0, 0, 1, batas.y + batas.height + 8));
                if (target.isEnabled()) target.requestFocusInWindow();
            }});
        }});
    }
    private void focusCandidateCard(){
        SwingUtilities.invokeLater(new Runnable(){@Override public void run(){
            JPanel tujuan = kartuFaskesTujuanIgd;
            if(tujuan==null)return;
            tujuan.scrollRectToVisible(new Rectangle(0,0,Math.max(1,tujuan.getWidth()),Math.min(110,Math.max(1,tujuan.getHeight()))));
            saringFaskesIgd();
            focusCandidateSearch();
        }});
    }
    private void updateWorkflowLabels(){
        if(draft==null)return;
        String preId=or(draft.get("task_pre_id"),"—"),candidateId=or(draft.get("task_candidate_id"),"—");
        String ids="Pra "+preId+"  •  Kandidat "+candidateId+"  •  CarePlan "+or(draft.get("careplan_id"),"—");
        workflowIdsLabel.setText(ids);workflowIdsLabel.setToolTipText(ids);
        String preText="Task Pra-Permintaan: "+preId;criteriaTaskIdLabel.setText(preText);criteriaTaskIdLabel.setToolTipText(preText);
        taskKriteriaIgd.setText(preText);
        String candidateText="Task Pencarian Kandidat: "+candidateId;candidateTaskIdLabel.setText(candidateText);candidateTaskIdLabel.setToolTipText(candidateText);
        String sr=draft.get("service_request_id"),nr=draft.get("national_referral_number");
        String status=!nr.isEmpty()?"No. Rujukan Nasional: "+nr:!sr.isEmpty()?"ServiceRequest: "+sr+" / nomor nasional belum dikembalikan":"Belum difinalisasi.";
        finalStatusLabel.setText(status);finalStatusLabel.setToolTipText(status);
        boolean completed=!nr.isEmpty();
        finalResultTitle.setText(completed?"RUJUKAN BERHASIL":"Menunggu Nomor Rujukan Nasional");
        finalResultTitle.setIcon(completed ? new LineIcon("check", GREEN, 16) : null);
        finalResultTitle.setForeground(completed?GREEN:AMBER);
        finalNationalNumber.setText(completed?nr:"—");finalNationalNumber.setToolTipText(completed?nr:null);
        finalTargetLabel.setText("RS tujuan: "+or(draft.get("selected_org_name"),"—")+(draft.get("selected_org_id").isEmpty()?"":"  •  Org ID "+draft.get("selected_org_id")));
        finalServiceRequestLabel.setText("ServiceRequest: "+or(sr,"—"));
        copyNationalReferral.setEnabled(completed&&!busy);printReferral.setEnabled(completed&&!busy);
        if(finalResultCard!=null)finalResultCard.setVisible(!sr.isEmpty()||completed);
    }
    private void copyNationalReferralNumber(){
        if(draft==null)return;
        String nr=draft.get("national_referral_number");
        if(nr.isEmpty()){toast("Nomor Rujukan Nasional belum tersedia.",true);return;}
        try{Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(nr),null);toast("Nomor Rujukan Nasional berhasil disalin.",false);}
        catch(RuntimeException ex){toast("Clipboard sedang tidak tersedia.",true);}
    }

    private java.awt.image.BufferedImage referralQrImage(String text){
        try{
            BitMatrix matrix=new MultiFormatWriter().encode(text,BarcodeFormat.QR_CODE,180,180);
            return MatrixToImageWriter.toBufferedImage(matrix);
        }catch(Exception ex){return null;}
    }

    private static String sqlQuote(String value){return value==null?"":value.replace("'","''");}

    private void ensureReferralReportCompiled() throws Exception{
        File jrxml=new File("./report/rptSatuSehatRujukanIGDRanap.jrxml");
        File jasper=new File("./report/rptSatuSehatRujukanIGDRanap.jasper");
        if(!jrxml.isFile())throw new IllegalStateException("Template report tidak ditemukan: "+jrxml.getPath());
        if(!jasper.isFile()||jasper.lastModified()<jrxml.lastModified())JasperCompileManager.compileReportToFile(jrxml.getPath(),jasper.getPath());
    }

    private void doCetakSuratDanResume() {
        if (preview || visit == null || draft == null || draft.get("national_referral_number").isEmpty()) {
            toast("Surat tersedia setelah Nomor Rujukan Nasional terbit.", true);
            return;
        }
        final String rawat = visit.noRawat;
        final String dokter = value("doctor");
        final String sepTepat = visit.sepNumbers.size() == 1 ? visit.sepNumbers.get(0) : "";
        final SatuSehatRujukanIGDRanapDraft data = draft.copy();
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                CetakSuratRujukan.bukaSatusehat(rawat, data, dokter, sepTepat);
                return null;
            }
            @Override protected void done() {
                try { get(); }
                catch (Exception ex) {
                    Throwable sebab = ex.getCause() == null ? ex : ex.getCause();
                    toast("Cetak Surat dan Resume: " + or(sebab.getMessage(), sebab.getClass().getSimpleName()), true);
                }
            }
        }.execute();
    }

    private void doCetakRujukan(){
        if(preview){toast("Mode pratinjau tidak mencetak report.",true);return;}
        if(visit==null||draft==null){toast("Muat kunjungan pasien terlebih dahulu.",true);return;}
        if (!validasiPilihanDiagnosa()) return;
        final String nr=draft.get("national_referral_number");
        if(nr.isEmpty()){toast("Report hanya dapat dicetak setelah Nomor Rujukan Nasional terbit.",true);return;}
        try{
            ensureReferralReportCompiled();
            Map<String,Object> param=new HashMap<String,Object>();
            param.put("namars",akses.getnamars());param.put("alamatrs",akses.getalamatrs());param.put("kotars",akses.getkabupatenrs());
            param.put("propinsirs",akses.getpropinsirs());param.put("kontakrs",akses.getkontakrs());param.put("emailrs",akses.getemailrs());
            sekuel reportSequel=new sekuel();
            validasi reportValid=new validasi();
            param.put("logo",reportSequel.cariGambar("select setting.logo from setting"));
            param.put("nomor_rujukan_nasional",nr);param.put("jenis_rujukan",jenis.label);
            param.put("ihs_pasien",or(visit.ihs,"-"));param.put("no_sep",visit.sepNumbers.isEmpty()?"-":String.join(", ",visit.sepNumbers));
            param.put("diagnosis",value("diagnosis_code")+(value("diagnosis_name").isEmpty()?"":" - "+value("diagnosis_name")));
            param.put("alasan_rujukan",or(value("reason"),"-"));param.put("dokter_pengirim",or(value("doctor"),"-"));
            param.put("rs_tujuan",or(draft.get("selected_org_name"),"-"));param.put("org_tujuan",or(draft.get("selected_org_id"),"-"));
            param.put("service_request_id",or(draft.get("service_request_id"),"-"));param.put("encounter_id",or(visit.encounter,"-"));
            java.text.SimpleDateFormat df=new java.text.SimpleDateFormat("dd-MM-yyyy HH:mm:ss 'WITA'");df.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Makassar"));
            param.put("tanggal_cetak",df.format(new java.util.Date()));param.put("status_rujukan","DITERIMA / FINAL");
            param.put("qr_image",referralQrImage(nr));
            String rawat=sqlQuote(visit.noRawat);
            String qry="select reg_periksa.no_rawat,reg_periksa.no_rkm_medis,pasien.nm_pasien,pasien.no_ktp,pasien.tgl_lahir,pasien.jk "+
                "from reg_periksa inner join pasien on reg_periksa.no_rkm_medis=pasien.no_rkm_medis where reg_periksa.no_rawat='"+rawat+"' limit 1";
            setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            reportValid.MyReportqry("rptSatuSehatRujukanIGDRanap.jasper","report","[ Surat Rujukan SATUSEHAT ]",qry,param);
        }catch(Exception ex){toast("Cetak Rujukan: "+or(ex.getMessage(),ex.getClass().getSimpleName()),true);}
        finally{setCursor(Cursor.getDefaultCursor());}
    }

    private void rememberApi(String action){rememberApi(action,false);}
    private void rememberApi(String action,boolean error){
        lastApiAction=action;
        if(apiClient!=null){
            lastApiRequest=limitLog((apiClient.getLastMethod()+" "+apiClient.getLastUrl()+"\n\n"+apiClient.getLastRequest()).trim(),32768);
            lastApiResponse=limitLog(apiClient.getLastResponse(),65536);
            List<SatuSehatRujukanIGDRanapApi.ApiTrace> traces=apiClient.getTraceHistory();
            int end=traces.size();
            if(end>apiGroupedTraceCount){
                ApiTraceGroup g=new ApiTraceGroup();g.action=apiCategory(action);g.start=apiGroupedTraceCount;g.end=end;g.error=error;
                if(error)g.errorMessage=defaultApiErrorMessage(g.action,lastApiResponse);
                g.timeMillis=end>0?traces.get(end-1).timeMillis:System.currentTimeMillis();apiTraceGroups.add(g);apiGroupedTraceCount=end;
                while(apiTraceGroups.size()>40)apiTraceGroups.remove(0);
            }else if(error&&!apiTraceGroups.isEmpty()){
                ApiTraceGroup g=apiTraceGroups.get(apiTraceGroups.size()-1);if(g.action.equals(apiCategory(action))){g.error=true;if(g.errorMessage.isEmpty())g.errorMessage=defaultApiErrorMessage(g.action,lastApiResponse);}
            }
        }
        if(draft!=null){draft.set("last_api_action",lastApiAction);draft.set("last_api_request",lastApiRequest);draft.set("last_api_response",lastApiResponse);}
    }
    private void markLatestApiIssue(String action,String message){
        String category=apiCategory(action);String detail=SatuSehatRujukanIGDRanapDraft.safe(message);
        for(int i=apiTraceGroups.size()-1;i>=0;i--){ApiTraceGroup g=apiTraceGroups.get(i);if(g.action.equals(category)){g.error=true;g.errorMessage=detail.isEmpty()?defaultApiErrorMessage(category,lastApiResponse):detail;return;}}
    }
    private static String defaultApiErrorMessage(String action,String response){
        String r=SatuSehatRujukanIGDRanapDraft.safe(response);
        String lower=r.toLowerCase(java.util.Locale.ENGLISH);
        if(lower.contains("code not found")&&lower.contains("clinical-speciality")){
            return "Clinical Speciality ditolak SATUSEHAT. Kode pada CarePlan.activity.detail.code tidak ditemukan pada CodeSystem clinical-speciality yang aktif. "
                +"Kode lama seperti S001.09 tidak boleh dikirim ulang; gunakan kode clinical-speciality aktif yang tervalidasi (contoh format pada collection koordinasi: LYxxx). "
                +"Periksa field Kode Clinical Speciality, lalu kirim ulang Task. Respon asli tetap tersedia pada tab Response.";
        }
        if(r.length()>1200)r=r.substring(0,1200)+" ...";
        return "Proses "+or(action,"API")+" ditandai bermasalah."+(r.isEmpty()?" Periksa Request dan Response untuk detail.":" Respon terakhir: "+r);
    }
    private static String apiCategory(String action){
        String a=action==null?"API":action.trim();int slash=a.indexOf(" /");if(slash>0)a=a.substring(0,slash).trim();
        if(a.startsWith("Cek Status"))return "Cek Status";if(a.startsWith("Finalisasi"))return "Finalisasi";
        if(a.startsWith("Rujukan Masuk"))return "Rujukan Masuk";if(a.startsWith("Buat Condition"))return "Cari Condition";
        return a.isEmpty()?"API":a;
    }
    private void persistApiSuccess(String message){
        tandaiDrafBerubah();updateWorkflowLabels();toast(message,false);refresh();
        if(!preview&&draftAvailable&&!operator.isEmpty())saveDraft(null,false);
        else if(!preview)toast(message+" State API belum tersimpan karena operator/tabel draf belum tersedia.",true);
    }
    private boolean validateApiBase(){
        if(preview||apiClient==null){toast("Mode pratinjau tidak mengirim API.",true);return false;}
        if(visit==null||draft==null){toast("Muat kunjungan pasien terlebih dahulu.",true);return false;}
        if(visit.ihs==null||visit.ihs.trim().isEmpty()){toast("IHS pasien belum ditemukan dari cache lokal maupun lookup SATUSEHAT.",true);return false;}
        if(visit.encounter==null||visit.encounter.trim().isEmpty()){toast("Encounter SATUSEHAT belum tersedia untuk kunjungan ini.",true);return false;}
        if (!validasiPilihanDiagnosa()) return false;
        if(value("diagnosis_code").isEmpty()){toast("Diagnosis utama / ICD-10 wajib diisi.",true);return false;}
        return true;
    }
    private String value(String key){JTextComponent t=fields.get(key);return t==null?"":SatuSehatRujukanIGDRanapDraft.safe(t.getText());}
    private static String str(Object o){return o==null?"":String.valueOf(o).trim();}
    private static String limitLog(String text,int max){if(text==null)return "";return text.length()<=max?text:text.substring(0,max)+"\n...[dipotong untuk menjaga ukuran draf]";}
    private static String jsonText(JsonNode node,String fallback){
        if(node==null||node.isNull()||node.isMissingNode())return fallback==null?"":fallback;
        String value=node.asText();
        return value==null||value.trim().isEmpty()?(fallback==null?"":fallback):value;
    }
    private static String responseId(JsonNode node){return jsonText(node==null?null:node.path("id"),"");}
    private static String responseTaskId(JsonNode node,String wantedCode){
        if(node==null)return "";
        String rootId=responseId(node);
        if("Task".equals(jsonText(node.path("resourceType"),""))&&!rootId.isEmpty())return rootId;
        JsonNode entries=node.path("entry");
        if(entries.isArray())for(JsonNode entry:entries){
            JsonNode resource=entry.path("resource");
            if("Task".equals(jsonText(resource.path("resourceType"),""))){
                String code="";JsonNode coding=resource.path("code").path("coding");
                if(coding.isArray())for(JsonNode c:coding){String x=jsonText(c.path("code"),"");if(!x.isEmpty()){code=x;break;}}
                String id=responseId(resource);
                if(!id.isEmpty()&&(wantedCode==null||wantedCode.isEmpty()||wantedCode.equals(code)))return id;
            }
            String location=jsonText(entry.path("response").path("location"),"");
            String id=taskIdFromLocation(location);if(!id.isEmpty())return id;
        }
        // Beberapa gateway menambahkan id hasil Location ke root object tanpa resourceType.
        return rootId;
    }
    private static String responseTaskStatus(JsonNode node,String wantedCode){
        if(node==null)return "";
        if("Task".equals(jsonText(node.path("resourceType"),""))){
            String code="";JsonNode coding=node.path("code").path("coding");
            if(coding.isArray())for(JsonNode c:coding){String x=jsonText(c.path("code"),"");if(!x.isEmpty()){code=x;break;}}
            if(wantedCode==null||wantedCode.isEmpty()||wantedCode.equals(code))return jsonText(node.path("status"),"");
        }
        JsonNode entries=node.path("entry");
        if(entries.isArray())for(JsonNode entry:entries){
            JsonNode resource=entry.path("resource");
            if(!"Task".equals(jsonText(resource.path("resourceType"),"")))continue;
            String code="";JsonNode coding=resource.path("code").path("coding");
            if(coding.isArray())for(JsonNode c:coding){String x=jsonText(c.path("code"),"");if(!x.isEmpty()){code=x;break;}}
            if(wantedCode==null||wantedCode.isEmpty()||wantedCode.equals(code))return jsonText(resource.path("status"),"");
        }
        return "";
    }
    private static String responseTaskBusinessIdentifier(JsonNode node,String wantedCode){
        JsonNode task=responseTaskNode(node,wantedCode);if(task==null)return "";JsonNode ids=task.path("identifier");
        if(ids.isArray())for(JsonNode id:ids){String value=jsonText(id.path("value"),"");if(!value.isEmpty())return value;}
        return "";
    }
    private static JsonNode responseTaskNode(JsonNode node,String wantedCode){
        if(node==null)return null;
        if("Task".equals(jsonText(node.path("resourceType"),""))){
            String code="";JsonNode coding=node.path("code").path("coding");if(coding.isArray())for(JsonNode c:coding){String x=jsonText(c.path("code"),"");if(!x.isEmpty()){code=x;break;}}
            if(wantedCode==null||wantedCode.isEmpty()||wantedCode.equals(code))return node;
        }
        JsonNode entries=node.path("entry");if(entries.isArray())for(JsonNode entry:entries){JsonNode resource=entry.path("resource");if(!"Task".equals(jsonText(resource.path("resourceType"),"")))continue;
            String code="";JsonNode coding=resource.path("code").path("coding");if(coding.isArray())for(JsonNode c:coding){String x=jsonText(c.path("code"),"");if(!x.isEmpty()){code=x;break;}}
            if(wantedCode==null||wantedCode.isEmpty()||wantedCode.equals(code))return resource;
        }return null;
    }
    private static boolean legacyTaskBusinessIdentifier(String value){return value==null||!value.matches("\\d{13}");}
    private static String taskIdFromLocation(String location){
        String s=SatuSehatRujukanIGDRanapDraft.safe(location);if(s.isEmpty())return "";
        int q=s.indexOf('?');if(q>=0)s=s.substring(0,q);int h=s.indexOf('#');if(h>=0)s=s.substring(0,h);
        int hist=s.indexOf("/_history/");if(hist>=0)s=s.substring(0,hist);
        while(s.endsWith("/"))s=s.substring(0,s.length()-1);
        int marker=s.lastIndexOf("/Task/");
        if(marker>=0){String id=s.substring(marker+6);int slash=id.indexOf('/');return slash>=0?id.substring(0,slash):id;}
        if(s.startsWith("Task/")){String id=s.substring(5);int slash=id.indexOf('/');return slash>=0?id.substring(0,slash):id;}
        return "";
    }
    private static final class CandidateSearchResult{String taskId="";JsonNode response;}

    private String currentPreRequestSignature(){
        if(visit==null)return "";
        return jenis.name()+"|"+or(visit.noRawat,"")+"|"+or(visit.encounter,"")+"|"+value("diagnosis_code").toUpperCase();
    }
    private void doCekKriteria(){
        if (busy || tugasRujukanDikirim() || (!modeIgd() && pendekatanTerpilih() == Pendekatan.PILIH)
                || !validateApiBase()) return;
        applyDiagnosisMapping(false,false);
        final String signature=currentPreRequestSignature();
        final String storedSignature=draft.get("pre_request_signature");
        final String oldTask=draft.get("task_pre_id");
        final boolean reuse=!oldTask.isEmpty()&&!signature.isEmpty()&&signature.equals(storedSignature);
        if(!oldTask.isEmpty()&&!reuse){
            resetWorkflowForClinicalChange(storedSignature.isEmpty()?"Task pra-permintaan berasal dari draf versi lama/tanpa signature.":"Diagnosis atau Encounter berubah.");
        }
        final String existing=reuse?oldTask:"";
        final String reg=visit.noRawat;final String encounter=visit.encounter;
        final String dx=value("diagnosis_code"),dxName=value("diagnosis_name");
        setBusy(true,existing.isEmpty()?"Mengirim Task pra-permintaan baru...":"Memuat ulang Task pra-permintaan...");

        new SwingWorker<JsonNode,Void>(){
            @Override protected JsonNode doInBackground()throws Exception{
                JsonNode r=existing.isEmpty()?apiClient.kirimPraPermintaan(jenis,reg,encounter,dx,dxName):apiClient.cekTaskPraPermintaan(existing);
                String id=responseTaskId(r,"referral-pre-request");if(id.isEmpty())id=existing;
                // Draf lama dapat menunjuk Task yang dibuat saat identifier masih memakai no_rawat.
                // Task legacy seperti itu tidak dipakai ulang karena collection koordinasi memakai identifier unik YYYYMMDD+5 digit.
                if(!existing.isEmpty()&&apiClient.parseQuestions(r).isEmpty()&&legacyTaskBusinessIdentifier(responseTaskBusinessIdentifier(r,"referral-pre-request"))){
                    r=apiClient.kirimPraPermintaan(jenis,reg,encounter,dx,dxName);
                    id=responseTaskId(r,"referral-pre-request");
                }
                // Backend dapat mengembalikan Task requested lebih dulu; tunggu enrichment Questionnaire.
                for(int attempt=1;attempt<=20&&apiClient.parseQuestions(r).isEmpty()&&!id.isEmpty();attempt++){
                    try{Thread.sleep(1500L);}catch(InterruptedException ie){Thread.currentThread().interrupt();break;}
                    r=apiClient.cekTaskPraPermintaan(id);
                }
                return r;
            }
            @Override protected void done(){try{
                JsonNode r=get();rememberApi("Cek Kriteria / referral-pre-request");String id=responseTaskId(r,"referral-pre-request");if(id.isEmpty())id=existing;
                if(id.isEmpty())throw new IllegalStateException("SATUSEHAT tidak mengembalikan ID Task pra-permintaan.");
                draft.set("task_pre_id",id);draft.set("pre_request_signature",signature);
                List<SatuSehatRujukanIGDRanapApi.Question> qs=apiClient.parseQuestions(r);populateCriteria(qs);
                if (!modeIgd()) isiJawabanPendekatan(Pendekatan.PILIH);
                if (!modeIgd()) selectedStage = 0;
                setBusy(false,"Task pra-permintaan: "+id);
                String diagnosisLabel=dx+(dxName.isEmpty()?"":" - "+dxName);
                if(qs.isEmpty()){
                    String taskStatus=responseTaskStatus(r,"referral-pre-request");
                    String msg="Task pra-permintaan berhasil dibuat/dibaca. Task ID: "+id+". ";
                    if(taskStatus.isEmpty()||"requested".equalsIgnoreCase(taskStatus)){
                        msg+="SATUSEHAT belum mengembalikan Questionnaire kriteria setelah proses polling. Diagnosis: "+diagnosisLabel+". "
                           +"Klik Muat Ulang Kriteria untuk mengecek Task yang sama. Jika diagnosis/Encounter di database baru saja berubah, gunakan Refresh Data agar Task lama tidak dipakai.";
                    }else{
                        msg+="Status Task: "+taskStatus.toUpperCase()+", tetapi Questionnaire kriteria kosong/tidak dikembalikan. Periksa Respon API.";
                    }
                    markLatestApiIssue("Cek Kriteria",msg);
                    tandaiDrafBerubah();updateWorkflowLabels();refresh();if(!preview&&draftAvailable&&!operator.isEmpty())saveDraft(null,false);toast(msg,true);
                }else{
                    persistApiSuccess("Cek Kriteria berhasil. Task ID: "+id+". Kriteria SATUSEHAT dimuat: "+qs.size()+" pertanyaan.");
                }
            }catch(Exception ex){rememberApi("Cek Kriteria / referral-pre-request",true);setBusy(false,"Cek kriteria gagal.");failure("Cek Kriteria",ex);}}
        }.execute();
    }
    private void doCariKandidat(){
        if(!validateApiBase()||busy)return;
        applyDiagnosisMapping(false,false);
        if (!allCriteriaAnswered()) {
            selectedStage = 0;
            showPage(0);
            if (criteriaModel.getRowCount() == 0) {
                toast(modeIgd() ? "Tunggu kriteria kegawatdaruratan SATUSEHAT dimuat."
                        : "Pilih Kriteria SATUSEHAT dan tunggu pertanyaan dimuat.", true);
            } else {
                toast(modeIgd()?"Centang kriteria yang sesuai sebelum Cari Faskes."
                        :"Lengkapi jawaban kriteria SATUSEHAT sebelum Cari Faskes.", true);
                if (!modeIgd()) bukaTahapIgd(SatuSehatRujukanIgdLayout.KLINIS);
                focusCriteriaCard();
            }
            return;
        }
        if (!modeIgd() && kelompokLayanan.getItemCount() > 0 && kelompokTerpilih() == null) {
            toast("Pilih Kelompok Layanan sesuai diagnosis sebelum Cari Faskes.", true);
            return;
        }
        if(draft.get("province_code").isEmpty()||draft.get("city_code").isEmpty()){toast("Kode Provinsi dan Kabupaten/Kota wajib diisi.",true);return;}
        if(!modeIgd()&&(value("service_group_code").isEmpty()||value("service_group_display").isEmpty())){
            toast("Kelompok Layanan sudah dicoba dipetakan dari diagnosis, tetapi kode resminya belum tersedia/terverifikasi. Lengkapi Kode dan Nama Kelompok Layanan sebelum Cari Faskes.",true);return;
        }
        // TK000562 adalah kode TYPE input "Kelompok Layanan" pada collection,
        // bukan kode VALUE kelompok layanan. Mengirim TK000562 sebagai valueCoding
        // dapat menghasilkan Task requested tanpa kandidat/output.
        if(!modeIgd()&&"TK000562".equalsIgnoreCase(value("service_group_code"))){
            draft.set("task_candidate_id","");draft.set("candidate_state_json","");draft.set("candidate_query_signature","");
            candidateModel.setRowCount(0);
            toast("Kode TK000562 adalah kode TYPE 'Kelompok Layanan', bukan kode NILAI kelompok layanan. Pilih kode terminologi kelompok layanan yang benar lalu Cari Faskes kembali.",true);
            return;
        }

        final List<SatuSehatRujukanIGDRanapApi.Question> qs=collectReferralCriteria();
        final String dx=value("diagnosis_code"),dxName=value("diagnosis_name"),secondaryDx=draft.get("secondary_diagnosis_code"),secondaryDxName=draft.get("secondary_diagnosis_name"),
            prov=draft.get("province_code"),provName=draft.get("province_display"),city=draft.get("city_code"),cityName=draft.get("city_display"),
            sgSystem=or(value("service_group_system"),DEFAULT_SERVICE_GROUP_SYSTEM),sgCode=value("service_group_code"),sgName=value("service_group_display");
        final String reg=visit.noRawat,patient=visit.ihs,encounter=visit.encounter;
        final String signature=candidateQuerySignature(qs,dx,secondaryDx,prov,city,sgSystem,sgCode,sgName);
        final String savedSignature=draft.get("candidate_query_signature");
        final String existing=signature.equals(savedSignature)?draft.get("task_candidate_id"):"";

        if(existing.isEmpty()&&!draft.get("task_candidate_id").isEmpty()){
            draft.set("task_candidate_id","");draft.set("candidate_state_json","");candidateModel.setRowCount(0);
        }

        setBusy(true,existing.isEmpty()?"Mencari kandidat fasyankes...":"Memuat ulang hasil kandidat fasyankes...");
        new SwingWorker<CandidateSearchResult,Void>(){
            @Override protected CandidateSearchResult doInBackground()throws Exception{
                CandidateSearchResult out=new CandidateSearchResult();
                JsonNode r;
                String id=existing;
                if(existing.isEmpty()){
                    r=apiClient.cariKandidat(jenis,reg,patient,encounter,
                        dx,dxName,secondaryDx,secondaryDxName,qs,prov,provName,city,cityName,sgSystem,sgCode,sgName);
                    id=responseTaskId(r,"request-referral-candidate");
                }else{
                    r=apiClient.cekTaskPencarianKandidat(existing);
                }
                out.taskId=id;out.response=r;

                // Collection koordinasi memakai GET /Task?_id={id}. SATUSEHAT dapat
                // mengembalikan POST awal berstatus requested tanpa output kandidat,
                // jadi polling search dilakukan terbatas di background (UI tetap responsif).
                for(int attempt=1;attempt<=10&&apiClient.parseCandidates(r).isEmpty()&&!id.isEmpty();attempt++){
                    try{Thread.sleep(1500L);}catch(InterruptedException ie){Thread.currentThread().interrupt();break;}
                    r=apiClient.cekTaskPencarianKandidat(id);out.response=r;
                    String status=apiClient.candidateTaskStatus(r);
                    if("failed".equalsIgnoreCase(status)||"cancelled".equalsIgnoreCase(status))break;
                }
                return out;
            }
            @Override protected void done(){try{
                CandidateSearchResult result=get();rememberApi("Cari Faskes / request-referral-candidate");
                JsonNode r=result.response;String id=or(result.taskId,responseTaskId(r,"request-referral-candidate"));
                if(id.isEmpty())throw new IllegalStateException("ID Task pencarian kandidat tidak ditemukan pada respons SATUSEHAT.");
                draft.set("task_candidate_id",id);draft.set("candidate_query_signature",signature);
                List<SatuSehatRujukanIGDRanapApi.Candidate> cs=apiClient.parseCandidates(r);populateCandidates(cs);
                if (!modeIgd()) langkahFaskesRanap = LangkahFaskes.HASIL;
                selectedStage=1;setBusy(false,"Task kandidat: "+id);showPage(0);focusCandidateCard();
                String taskStatus=apiClient.candidateTaskStatus(r);
                if(cs.isEmpty()){
                    tandaiDrafBerubah();updateWorkflowLabels();refresh();
                    if(!preview&&draftAvailable&&!operator.isEmpty())saveDraft(null,false);
                    if("requested".equalsIgnoreCase(taskStatus)||taskStatus.isEmpty())
                        toast("Task kandidat tersimpan ("+id+"), tetapi masih REQUESTED dan belum memiliki output kandidat. Klik Cari Faskes lagi untuk cek ulang setelah beberapa saat.",true);
                    else
                        toast("Task kandidat status "+or(taskStatus,"tidak diketahui")+" tetapi tidak berisi kandidat. Periksa Kelompok Layanan, kriteria, wilayah, dan Respon API.",true);
                }else{
                    persistApiSuccess("Cari Faskes berhasil. Task ID: "+id+". Kandidat fasyankes dimuat: "+cs.size()+" RS.");
                }
            }catch(Exception ex){rememberApi("Cari Faskes / request-referral-candidate",true);setBusy(false,"Pencarian kandidat gagal.");failure("Cari Faskes",ex);}}
        }.execute();
    }

    private String candidateQuerySignature(List<SatuSehatRujukanIGDRanapApi.Question> qs,String dx,String secondaryDx,
                                           String prov,String city,String sgSystem,String sgCode,String sgName){
        StringBuilder b=new StringBuilder();
        b.append(jenis==null?"":jenis.name()).append('|').append(dx).append('|').append(secondaryDx)
         .append('|').append(prov).append('|').append(city).append('|').append(sgSystem)
         .append('|').append(sgCode).append('|').append(sgName);
        if(qs!=null)for(SatuSehatRujukanIGDRanapApi.Question q:qs){
            b.append('|').append(q==null?"":q.groupLinkId).append(':').append(q==null?"":q.linkId)
             .append(':').append(q==null?"":q.type).append('=').append(q==null?"":q.answer);
        }
        String raw=b.toString();
        return Integer.toHexString(raw.hashCode())+"-"+raw.length();
    }

    private void doApproval(){
        if(!validateApiBase()||busy)return;
        applyDiagnosisMapping(false,false);
        if(approvalModel.getRowCount()==0){
            if (!validasiVitalIgd()) return;
            String signature = draft.get("candidate_query_signature");
            if (!signature.isEmpty() && !signature.equals(candidateQuerySignature(collectReferralCriteria(),
                    value("diagnosis_code"), draft.get("secondary_diagnosis_code"), draft.get("province_code"),
                    draft.get("city_code"), or(value("service_group_system"), DEFAULT_SERVICE_GROUP_SYSTEM),
                    value("service_group_code"), value("service_group_display")))) {
                toast(modeIgd() ? "Data pencarian berubah. Cari ulang faskes sebelum Kirim Tugas."
                        : "Data kriteria atau kelompok berubah. Cari ulang faskes sebelum Kirim Tugas.", true);
                return;
            }
            String clinicalCode=value("clinical_speciality_code");
            if(isLegacyClinicalSpecialityCode(clinicalCode)){
                // Pertahanan terakhir bila draf lama belum sempat dibersihkan oleh mapping.
                JTextComponent f=fields.get("clinical_speciality_code");if(f!=null)f.setText("");
                draft.set("clinical_speciality_code","");tandaiDrafBerubah();refreshStatus();
                toast("Kode Clinical Speciality "+clinicalCode+" adalah kode lama dan ditolak SATUSEHAT STG. Kode sudah dikosongkan. Isi kode clinical-speciality aktif yang tervalidasi (format pada collection terbaru menggunakan LYxxx), lalu Kirim Tugas kembali.",true);return;
            }
            if(value("clinical_speciality_code").isEmpty()||value("clinical_speciality_display").isEmpty()){
                toast("Pilih Clinical Speciality di Referensi SATUSEHAT pada tahap Pasien sebelum Kirim Tugas.",true);return;
            }
            final List<SatuSehatRujukanIGDRanapApi.Candidate> allCandidates=collectCandidates();
            final List<SatuSehatRujukanIGDRanapApi.Candidate> selected=new ArrayList<SatuSehatRujukanIGDRanapApi.Candidate>();
            for(SatuSehatRujukanIGDRanapApi.Candidate c:allCandidates)if(c.selected)selected.add(c);
            if(selected.isEmpty()){toast("Centang minimal satu kandidat RS pada tahap Kandidat RS.",true);return;}
            if(jenis==SatuSehatRujukanIGDRanapDraft.Jenis.IGD&&selected.size()!=1){toast("Rujukan IGD hanya boleh memilih satu kandidat RS. Lepas pilihan lain lalu kirim kembali.",true);return;}
            final List<SatuSehatRujukanIGDRanapApi.Question> criteria=collectReferralCriteria();
            final String reg=visit.noRawat,patient=visit.ihs,patientName=visit.name,encounter=visit.encounter,practitioner=value("practitioner_ihs"),doctor=value("doctor"),
                condition=value("condition_id"),secondaryCondition=draft.get("secondary_condition_id"),reason=value("reason"),clinicalSpecCode=value("clinical_speciality_code"),clinicalSpecName=value("clinical_speciality_display"),
                candidateTask=draft.get("task_candidate_id"),prov=draft.get("province_code"),provName=draft.get("province_display"),city=draft.get("city_code"),cityName=draft.get("city_display"),
                sgSystem=or(value("service_group_system"),DEFAULT_SERVICE_GROUP_SYSTEM),sgCode=value("service_group_code"),sgName=value("service_group_display"),
                dx=value("diagnosis_code"),dxName=value("diagnosis_name"),secondaryDx=draft.get("secondary_diagnosis_code"),secondaryDxName=draft.get("secondary_diagnosis_name");
            final boolean kirimKlinisIgd=modeIgd();
            final SatuSehatRujukanIGDRanapRepository.PetugasIgd pengirim = kirimKlinisIgd ? petugasTampilIgd() : null;
            final boolean tautkanTtv = kirimKlinisIgd && visit.asalPerawatan == SatuSehatRujukanIGDRanapDraft.Jenis.IGD
                    && vitalIgd.bolehTautkan(visit,draft.get("measured_at"));
            final String waktuTtv = tautkanTtv ? draft.get("measured_at") : "";
            final List<String> laporan = kirimKlinisIgd ? laporanPilihanIgd() : java.util.Collections.emptyList();
            final String deskripsi = kirimKlinisIgd ? ringkasanKirimIgd(reason) : reason;
            setBusy(true,kirimKlinisIgd ? "Menyiapkan data klinis dan mengirim tugas rujukan..."
                    : "Mengirim tugas rujukan ke "+selected.size()+" kandidat...");
            new SwingWorker<SatuSehatRujukanIGDRanapApi.ApprovalBundleResult,Void>(){
                @Override protected SatuSehatRujukanIGDRanapApi.ApprovalBundleResult doInBackground()throws Exception{
                    List<String> observationIds=java.util.Collections.emptyList();
                    boolean ttvLokalGagal=false;
                    if(tautkanTtv){
                        try{
                            observationIds=repository.cariObservationTtvIgd(reg,waktuTtv);
                        }catch(java.sql.SQLException | java.time.format.DateTimeParseException ex){
                            ttvLokalGagal=true;
                        }
                    }
                    SatuSehatRujukanIGDRanapApi.ApprovalBundleResult hasil=apiClient.kirimTugasRujukan(jenis,reg,patient,patientName,encounter,practitioner,doctor,
                        condition,secondaryCondition,deskripsi,clinicalSpecCode,clinicalSpecName,candidateTask,criteria,
                        prov,provName,city,cityName,sgSystem,sgCode,sgName,dx,dxName,secondaryDx,secondaryDxName,allCandidates,selected,observationIds,laporan);
                    if(ttvLokalGagal)hasil.catatanTtvIgd="Referensi TTV dari database belum dapat dibaca. Tugas dikirim tanpa referensi TTV.";
                    return hasil;
                }
                @Override protected void done(){try{
                    SatuSehatRujukanIGDRanapApi.ApprovalBundleResult r=get();rememberApi("Kirim Tugas / Bundle referral-approval");
                    if(r.carePlanId==null||r.carePlanId.trim().isEmpty())throw new IllegalStateException("Bundle sukses tetapi ID CarePlan tidak terbaca.");
                    if(r.approvals.size()!=selected.size())throw new IllegalStateException("Jumlah Task approval pada respons tidak sesuai jumlah kandidat.");
                    if (pengirim != null) {
                        draft.set("escort",pengirim.nama);
                        draft.set("igd_nik_petugas",pengirim.nik);
                        draft.set("igd_telepon_petugas",pengirim.kontak);
                    }
                    draft.set("careplan_id",r.carePlanId);draft.set("task_candidate_response_id",r.candidateRecommendationTaskId==null?"":r.candidateRecommendationTaskId);
                    populateApprovals(r.approvals);setBusy(false,"CarePlan: "+r.carePlanId);
                    String pesan="Tugas rujukan berhasil dikirim ke "+r.approvals.size()+" kandidat. "
                            + (r.catatanTtvIgd.isEmpty()?"":r.catatanTtvIgd+" ")
                            + "Gunakan Cek Status untuk membaca jawaban RS.";
                    persistApiSuccess(pesan);
                }catch(Exception ex){rememberApi("Kirim Tugas / Bundle referral-approval",true);setBusy(false,"Pengiriman tugas gagal.");failure("Kirim Tugas",ex);}}
            }.execute();
        }else{
            final List<SatuSehatRujukanIGDRanapApi.Approval> rows=collectApprovals();setBusy(true,"Memeriksa status persetujuan RS...");
            new SwingWorker<List<SatuSehatRujukanIGDRanapApi.Approval>,Void>(){
                @Override protected List<SatuSehatRujukanIGDRanapApi.Approval> doInBackground()throws Exception{
                    for(SatuSehatRujukanIGDRanapApi.Approval a:rows){
                        if(a.taskId==null||a.taskId.trim().isEmpty())continue;JsonNode task=apiClient.cekTask(a.taskId);
                        a.status=jsonText(task.path("status"),a.status);a.decision=apiClient.parseDecision(task);
                    }return rows;
                }
                @Override protected void done(){try{
                    List<SatuSehatRujukanIGDRanapApi.Approval> r=get();rememberApi("Cek Status Task approval");populateApprovals(r);
                    int accepted=autoSelectSingleAcceptedApproval();
                    if(accepted>0)selectedStage=3;setBusy(false,"Status "+r.size()+" Task diperbarui.");
                    persistApiSuccess(accepted==1?"RS tujuan menerima rujukan. Lanjutkan dengan Finalisasi Rujukan.":accepted>1?accepted+" RS menerima. Pilih satu tujuan final pada kolom Final.":"Belum ada RS yang berstatus accepted.");
                }catch(Exception ex){rememberApi("Cek Status Task approval",true);setBusy(false,"Cek status gagal.");failure("Cek Status",ex);}}
            }.execute();
        }
    }
    private int autoSelectSingleAcceptedApproval(){
        int accepted=0,acceptedRow=-1;
        for(int i=0;i<approvalModel.getRowCount();i++){
            if("accepted".equalsIgnoreCase(str(approvalModel.getValueAt(i,5)))){accepted++;acceptedRow=i;}
        }
        if(accepted==1&&acceptedRow>=0){
            boolean before=restoring;restoring=true;
            try{
                for(int i=0;i<approvalModel.getRowCount();i++)approvalModel.setValueAt(Boolean.valueOf(i==acceptedRow),i,0);
            }finally{restoring=before;}
        }
        return accepted;
    }
    private void doFinalisasi(){
        if(!validateApiBase()||busy)return;
        List<SatuSehatRujukanIGDRanapApi.Approval> approvals=collectApprovals();
        SatuSehatRujukanIGDRanapApi.Approval chosen=null;int selected=0,accepted=0;
        for(SatuSehatRujukanIGDRanapApi.Approval a:approvals){
            if("accepted".equalsIgnoreCase(a.decision)){
                accepted++;
                if(chosen==null)chosen=a;
            }
            if(a.finalChoice){chosen=a;selected++;}
        }
        if(selected==0&&accepted==1){
            autoSelectSingleAcceptedApproval();
            approvals=collectApprovals();chosen=null;
            for(SatuSehatRujukanIGDRanapApi.Approval a:approvals)if(a.finalChoice){chosen=a;break;}
        }else if(selected!=1){
            if(accepted>1)toast("Lebih dari satu RS berstatus accepted. Pilih satu tujuan final pada Tahap 3 - Persetujuan RS.",true);
            else toast("Belum ada RS tujuan yang berstatus accepted.",true);
            return;
        }
        if(chosen==null||!"accepted".equalsIgnoreCase(chosen.decision)){toast("Tujuan final harus sudah berstatus accepted.",true);return;}
        final SatuSehatRujukanIGDRanapApi.Approval target=chosen;final String existing=draft.get("service_request_id"),carePlan=draft.get("careplan_id"),oldNational=draft.get("national_referral_number");
        final String reg=visit.noRawat,patient=visit.ihs,encounter=visit.encounter,condition=value("condition_id"),secondaryCondition=draft.get("secondary_condition_id");
        final String transport = modeIgd() ? selectedTransportValue() : "";
        final String nomorAmbulans = modeIgd() ? isiIgd("ambulance_registration") : "";
        setBusy(true,existing.isEmpty()?"Mengirim ServiceRequest rujukan...":"Memuat ServiceRequest final...");
        new SwingWorker<JsonNode,Void>(){
            @Override protected JsonNode doInBackground()throws Exception{
                if(!existing.isEmpty())return apiClient.getServiceRequest(existing);
                return apiClient.finalisasi(jenis,reg,patient,encounter,carePlan,condition,secondaryCondition,
                    target.orgId,target.name,target.taskId,"","","","",transport,nomorAmbulans);
            }
            @Override protected void done(){try{
                JsonNode r=get();rememberApi("Finalisasi / ServiceRequest");String id=existing.isEmpty()?responseId(r):existing;
                if(id.isEmpty())throw new IllegalStateException("SATUSEHAT tidak mengembalikan ID ServiceRequest.");
                String national=apiClient.getNomorRujukanNasional(r);
                draft.set("service_request_id",id);draft.set("national_referral_number",national);draft.set("selected_org_id",target.orgId);
                String waktuRujukan = r.path("authoredOn").asText();
                if (!waktuRujukan.isEmpty()) draft.set("referral_authored_on", waktuRujukan);
                draft.set("selected_org_name",target.name);draft.set("selected_approval_task_id",target.taskId);setBusy(false,"ServiceRequest: "+id);
                persistApiSuccess(national.isEmpty()?"ServiceRequest berhasil dibuat. Nomor rujukan nasional belum ada pada respons; klik Finalisasi Rujukan lagi untuk memuat ServiceRequest terbaru.":"Rujukan final berhasil. No. Rujukan Nasional: "+national);
                if(!national.isEmpty()&&oldNational.isEmpty())SwingUtilities.invokeLater(() -> doCetakSuratDanResume());
            }catch(Exception ex){rememberApi("Finalisasi / ServiceRequest",true);setBusy(false,"Finalisasi gagal.");failure("Finalisasi Rujukan",ex);}}
        }.execute();
    }
    // Form ini khusus rujukan KELUAR; halaman masuk dipindahkan ke SatuSehatRujukanMasukPanel.
    private void showPage(int page){
        selectedPage=0;
        refresh();
    }
    private void focusClinicalSummary() {
        SwingUtilities.invokeLater(() -> {
            if (selectedStage != 0) return;
            JScrollPane scroll = (JScrollPane) pages.getComponent(0);
            scroll.getViewport().setViewPosition(new Point(0, 0));
            stages[0].requestFocusInWindow();
        });
    }
    private boolean confirmDiscard(){return JOptionPane.showConfirmDialog(this,"Ada perubahan draf yang belum disimpan.\nLanjutkan dan abaikan perubahan ini?","Perubahan belum disimpan",JOptionPane.YES_NO_OPTION,JOptionPane.QUESTION_MESSAGE)==JOptionPane.YES_OPTION;}
    public void requestClose(Runnable close){
        if (busy || menyimpanDraf) {
            toast("Tunggu proses selesai sebelum menutup form.", true);
            return;
        }
        if (!dirty && drafDalamSesi.isEmpty()) {
            simpanDrafJeda.stop();
            close.run();
            return;
        }
        if (!dapatSimpanDraf() || !drafDalamSesi.isEmpty()) {
            Object[] opsi = {"Tutup tanpa menyimpan", "Kembali"};
            int pilihan = JOptionPane.showOptionDialog(this,
                    "Masih ada perubahan yang hanya tersimpan di sesi ini.", "Tutup rujukan",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opsi, opsi[1]);
            if (pilihan == 0) {
                simpanDrafJeda.stop();
                close.run();
            }
            return;
        }
        Object[] options={"Simpan & tutup","Abaikan perubahan","Kembali"};int result=JOptionPane.showOptionDialog(this,"Draf memiliki perubahan yang belum disimpan.","Tutup rujukan",JOptionPane.DEFAULT_OPTION,JOptionPane.QUESTION_MESSAGE,null,options,options[2]);
        if (result == 0) saveDraft(close);
        else if (result == 1) {
            simpanDrafJeda.stop();
            close.run();
        }
    }
    private void failure(String action,Exception error){
        Throwable cause=error instanceof ExecutionException&&error.getCause()!=null?error.getCause():error;String message;
        if(cause instanceof SQLException){String state=((SQLException)cause).getSQLState();
            if(state==null||"40001".equals(state)||"45000".equals(state)||"02000".equals(state))message=cause.getMessage();
            else if(state.startsWith("42"))message="Tabel/kolom belum sesuai atau akses database belum tersedia. Periksa SQL pemasangan.";
            else message="Database belum dapat memproses permintaan (SQLState "+state+").";
        }else if(cause instanceof IOException&&("Rujukan Masuk".equals(action)||"Respons Rujukan Masuk".equals(action)||"Detail Rujukan Masuk".equals(action))){
            // Alur ini memanggil HTTP/JSON SATUSEHAT, tidak membaca atau menyimpan XML draf.
            // Pertahankan HTTP status/body atau error koneksi asli, bukan pesan batas ukuran draf.
            message="Proses SATUSEHAT belum berhasil dikonfirmasi. Detail: "+or(cause.getMessage(),cause.getClass().getSimpleName())
                +" Lihat Request dan Response pada Respon API.";
            markLatestApiIssue(lastApiAction,message);
        }else if(cause instanceof IOException)message="Isi draf tidak dapat dibaca atau melebihi batas 256 KiB. Data tersimpan tidak ditimpa.";
        else if(cause instanceof IllegalArgumentException||cause instanceof IllegalStateException)message=cause.getMessage();
        else if(cause.getClass().getName().contains("Http")||cause.getClass().getName().contains("RestClient"))message=or(cause.getMessage(),"HTTP SATUSEHAT gagal.");
        else message=or(cause.getMessage(),"Proses belum selesai. Periksa koneksi dan catatan pemasangan.");
        toast(action+": "+message,true);
    }
    private void toast(String message,boolean warning){toastText.setText(message);toastText.setToolTipText(message);toastText.setCaretPosition(0);toastText.setForeground(warning?AMBER:GREEN);toastPanel.setBackground(warning?new Color(255,244,224):new Color(236,248,242));toastPanel.setVisible(true);toastTimer.restart();revalidate();repaint();}
    private void hideToast(){toastTimer.stop();toastPanel.setVisible(false);revalidate();repaint();}
    @Override public void removeNotify(){
        simpanDrafJeda.stop();
        hentikanPemuatanAlamat();
        toastTimer.stop();
        tundaIhsPetugasIgd.stop();
        toastPanel.setVisible(false);
        super.removeNotify();
    }
    private void showApi(){
        final JDialog d=new JDialog(SwingUtilities.getWindowAncestor(this),"Respon API",Dialog.ModalityType.APPLICATION_MODAL);
        JPanel p=new JPanel(new BorderLayout(0,12));p.setBackground(Color.WHITE);p.setBorder(BorderFactory.createEmptyBorder(16,16,16,16));
        JPanel header=new JPanel(new BorderLayout(10,0));header.setOpaque(false);
        JPanel titleBox=vertical();titleBox.add(label("Respon API",fontSemibold(20f),INK));
        final List<SatuSehatRujukanIGDRanapApi.ApiTrace> traces=apiClient==null?new ArrayList<SatuSehatRujukanIGDRanapApi.ApiTrace>():apiClient.getTraceHistory();
        JLabel actionInfo=label(apiTraceGroups.isEmpty()?"Aksi terakhir: "+or(lastApiAction,"belum ada"):"Dikelompokkan per proses agar error mudah dilacak.",SMALL,MUTED);titleBox.add(Box.createVerticalStrut(3));titleBox.add(actionInfo);header.add(titleBox,BorderLayout.WEST);
        JLabel safeInfo=pill("Authorization tidak disimpan",new Color(236,248,242),GREEN);header.add(safeInfo,BorderLayout.EAST);p.add(header,BorderLayout.NORTH);

        final JPanel center=new JPanel(new BorderLayout(0,8));center.setOpaque(false);
        final JComboBox<String> categoryPicker=new JComboBox<String>();categoryPicker.setFont(BODY);
        final JComboBox<String> responsePicker=new JComboBox<String>();responsePicker.setFont(BODY);
        final JPanel pickers=new JPanel(new GridLayout(1,2,8,0));pickers.setOpaque(false);
        final List<ApiTraceGroup> groups=new ArrayList<ApiTraceGroup>(apiTraceGroups);
        if(!groups.isEmpty()){
            String[] labels=new String[groups.size()];java.text.SimpleDateFormat tf=new java.text.SimpleDateFormat("HH:mm:ss");
            for(int i=0;i<groups.size();i++){ApiTraceGroup g=groups.get(groups.size()-1-i);labels[i]=(g.error?"ERROR • ":"OK • ")+g.action+" • "+Math.max(1,g.end-g.start)+" HTTP • "+tf.format(new java.util.Date(g.timeMillis));}
            categoryPicker.setModel(new DefaultComboBoxModel<String>(labels));pickers.add(categoryPicker);pickers.add(responsePicker);center.add(pickers,BorderLayout.NORTH);
        }
        final JPanel viewer=new JPanel(new BorderLayout());viewer.setOpaque(false);
        final Runnable renderResponse=new Runnable(){@Override public void run(){
            viewer.removeAll();
            if(groups.isEmpty()||traces.isEmpty()){
                JTabbedPane tabs=new JTabbedPane();tabs.setFont(BODY);tabs.addTab("Request",apiJsonPanel(or(lastApiRequest,"—"),"Request terakhir",false));tabs.addTab("Response / Error",apiJsonPanel(or(lastApiResponse,"—"),"Response terakhir",false));tabs.addTab("Keterangan Error",apiMessagePanel("Belum ada keterangan error terkelompok untuk respon ini.",false));viewer.add(tabs,BorderLayout.CENTER);
            }else{
                int gi=Math.max(0,categoryPicker.getSelectedIndex());ApiTraceGroup g=groups.get(groups.size()-1-gi);
                int count=Math.max(0,Math.min(g.end,traces.size())-Math.min(g.start,traces.size()));
                int ri=Math.max(0,responsePicker.getSelectedIndex());if(count==0)ri=0;else if(ri>=count)ri=count-1;
                int traceIndex=Math.min(g.start+ri,traces.size()-1);SatuSehatRujukanIGDRanapApi.ApiTrace tr=traces.get(traceIndex);
                String request=(tr.method+" "+tr.url+"\n\n"+or(tr.request,"—")).trim();String response=or(tr.response,"—");
                String marker=(g.error?"ERROR • ":"OK • ")+g.action+" • Respons "+(ri+1)+" dari "+Math.max(1,count);
                JTabbedPane tabs=new JTabbedPane();tabs.setFont(BODY);tabs.setBackground(Color.WHITE);
                tabs.addTab("Request",apiJsonPanel(request,marker+" • Request",false));
                tabs.addTab(g.error?"Response / ERROR":"Response",apiJsonPanel(response,marker+" • Response",g.error));
                tabs.addTab("Keterangan Error",apiMessagePanel(g.error?or(g.errorMessage,"Proses ini ditandai bermasalah. Periksa Request dan Response untuk detail."):"Tidak ada keterangan error pada proses ini.",g.error));
                viewer.add(tabs,BorderLayout.CENTER);
            }
            viewer.revalidate();viewer.repaint();
        }};
        final Runnable loadResponses=new Runnable(){@Override public void run(){
            if(groups.isEmpty()){renderResponse.run();return;}int gi=Math.max(0,categoryPicker.getSelectedIndex());ApiTraceGroup g=groups.get(groups.size()-1-gi);int start=Math.min(g.start,traces.size()),end=Math.min(g.end,traces.size());
            String[] labels=new String[Math.max(0,end-start)];for(int i=start;i<end;i++){SatuSehatRujukanIGDRanapApi.ApiTrace tr=traces.get(i);String u=tr.url==null?"":tr.url;int slash=u.indexOf("/fhir");if(slash>=0)u=u.substring(slash);labels[i-start]="Respons "+(i-start+1)+" • "+tr.method+" • "+u;}
            responsePicker.setModel(new DefaultComboBoxModel<String>(labels));if(labels.length>0)responsePicker.setSelectedIndex(labels.length-1);renderResponse.run();
        }};
        categoryPicker.addActionListener(e->loadResponses.run());responsePicker.addActionListener(e->renderResponse.run());loadResponses.run();
        center.add(viewer,BorderLayout.CENTER);p.add(center,BorderLayout.CENTER);
        JPanel bottom=new JPanel(new FlowLayout(FlowLayout.RIGHT,0,0));bottom.setOpaque(false);JButton close=button("Tutup",BLUE,Color.WHITE);close.addActionListener(e -> d.dispose());bottom.add(close);p.add(bottom,BorderLayout.SOUTH);
        d.setContentPane(p);d.setSize(1020,700);d.setLocationRelativeTo(this);d.setVisible(true);
    }
    private JPanel apiMessagePanel(String message,boolean error){
        JPanel panel=new JPanel(new BorderLayout());panel.setBackground(Color.WHITE);
        JTextArea text=readOnly(8);text.setFont(BODY);text.setForeground(error?new Color(160,45,45):INK);text.setText(SatuSehatRujukanIGDRanapDraft.safe(message));text.setCaretPosition(0);
        RoundPanel box=new RoundPanel(error?new Color(255,246,246):LIGHT,error?new Color(244,188,188):LINE,14);box.setLayout(new BorderLayout());box.setBorder(BorderFactory.createEmptyBorder(14,16,14,16));box.add(text,BorderLayout.CENTER);panel.add(box,BorderLayout.NORTH);return panel;
    }
    private JPanel apiJsonPanel(String raw,String marker,boolean error){
        JPanel panel=new JPanel(new BorderLayout(0,7));panel.setBackground(Color.WHITE);
        String formatted=formatApiText(raw);String[] lines=formatted.split("\n",-1);
        JPanel bar=new JPanel(new BorderLayout(8,0));bar.setOpaque(false);
        JLabel info=pill(marker+" • baris 1–"+Math.max(1,lines.length),error?new Color(255,240,240):LIGHT,error?new Color(180,45,45):BLUE);bar.add(info,BorderLayout.WEST);
        final String copyText=formatted;String copyCaption=marker.endsWith("Request")?"Salin Request":"Salin Respons";JButton copyAll=button(copyCaption,Color.WHITE,BLUE);copyAll.setIcon(new LineIcon("copy",BLUE,14));copyAll.addActionListener(e->{try{Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(copyText),null);toast("Satu respons API berhasil disalin.",false);}catch(RuntimeException ex){toast("Clipboard sedang tidak tersedia.",true);}});bar.add(copyAll,BorderLayout.EAST);panel.add(bar,BorderLayout.NORTH);
        final DefaultTableModel model=new DefaultTableModel(new String[]{"#","JSON / API"},0){@Override public boolean isCellEditable(int r,int c){return false;}};
        for(int i=0;i<lines.length;i++)model.addRow(new Object[]{Integer.valueOf(i+1),lines[i]});
        final JTable table=new JTable(model);table.setFont(new Font("Consolas",Font.PLAIN,12));table.setRowHeight(25);table.setGridColor(new Color(238,242,246));table.setShowVerticalLines(false);table.setSelectionBackground(error?new Color(254,226,226):new Color(219,234,254));table.setSelectionForeground(INK);table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        table.getTableHeader().setFont(fontSemibold(11f));table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setMinWidth(44);table.getColumnModel().getColumn(0).setMaxWidth(54);table.getColumnModel().getColumn(0).setPreferredWidth(48);
        table.getColumnModel().getColumn(1).setCellRenderer(new ApiJsonLineRenderer());
        JScrollPane sp=scroll(table);sp.getViewport().setBackground(Color.WHITE);panel.add(sp,BorderLayout.CENTER);return panel;
    }
    private static String formatApiText(String raw){
        String value=raw==null?"":raw.trim();if(value.isEmpty())return "—";
        int split=value.indexOf("\n\n");
        if(split>0){String head=value.substring(0,split).trim(),body=value.substring(split+2).trim();if(isJsonText(body))return head+"\n\n"+prettyJson(body);}
        return isJsonText(value)?prettyJson(value):value;
    }
    private static boolean isJsonText(String text){
        if(text==null)return false;String t=text.trim();return (t.startsWith("{")&&t.endsWith("}"))||(t.startsWith("[")&&t.endsWith("]"));
    }
    private static String prettyJson(String raw){
        StringBuilder out=new StringBuilder();int indent=0;boolean inString=false,escaped=false;
        for(int i=0;i<raw.length();i++){char ch=raw.charAt(i);
            if(inString){out.append(ch);if(escaped)escaped=false;else if(ch=='\\')escaped=true;else if(ch=='\"')inString=false;continue;}
            if(ch=='\"'){inString=true;out.append(ch);continue;}
            if(Character.isWhitespace(ch))continue;
            if(ch=='{'||ch=='['){out.append(ch).append('\n');indent++;appendIndent(out,indent);}
            else if(ch=='}'||ch==']'){out.append('\n');indent=Math.max(0,indent-1);appendIndent(out,indent);out.append(ch);}
            else if(ch==','){out.append(ch).append('\n');appendIndent(out,indent);}
            else if(ch==':'){out.append(": ");}
            else out.append(ch);
        }
        return out.toString();
    }
    private static void appendIndent(StringBuilder out,int level){for(int i=0;i<level;i++)out.append("  ");}
    private static String htmlEscape(String s){return s==null?"":s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");}
    private static String colorJsonLine(String line){
        StringBuilder out=new StringBuilder("<html><span style='font-family:Consolas;'>");int i=0;
        while(i<line.length()){char ch=line.charAt(i);
            if(ch==' '){out.append("&nbsp;");i++;continue;}
            if(ch=='\"'){int start=i++;boolean escaped=false;while(i<line.length()){char c=line.charAt(i++);if(escaped)escaped=false;else if(c=='\\')escaped=true;else if(c=='\"')break;}String token=line.substring(start,i);int j=i;while(j<line.length()&&Character.isWhitespace(line.charAt(j)))j++;boolean key=j<line.length()&&line.charAt(j)==':';out.append("<span style='color:").append(key?"#2563EB":"#15803D").append(";'>").append(htmlEscape(token)).append("</span>");continue;}
            if(Character.isDigit(ch)||ch=='-'){int start=i++;while(i<line.length()&&("0123456789+-.eE".indexOf(line.charAt(i))>=0))i++;out.append("<span style='color:#B45309;'>").append(htmlEscape(line.substring(start,i))).append("</span>");continue;}
            if(line.startsWith("true",i)||line.startsWith("false",i)||line.startsWith("null",i)){String token=line.startsWith("true",i)?"true":line.startsWith("false",i)?"false":"null";out.append("<span style='color:#7C3AED;'>").append(token).append("</span>");i+=token.length();continue;}
            if("{}[],:".indexOf(ch)>=0)out.append("<span style='color:#64748B;'>").append(ch).append("</span>");else out.append(htmlEscape(String.valueOf(ch)));i++;
        }
        return out.append("</span></html>").toString();
    }
    private static final class ApiJsonLineRenderer extends javax.swing.table.DefaultTableCellRenderer{
        @Override public Component getTableCellRendererComponent(JTable table,Object value,boolean selected,boolean focused,int row,int column){
            JLabel l=(JLabel)super.getTableCellRendererComponent(table,"",selected,focused,row,column);l.setText(colorJsonLine(value==null?"":String.valueOf(value)));l.setOpaque(true);l.setBackground(selected?new Color(219,234,254):Color.WHITE);l.setBorder(BorderFactory.createEmptyBorder(0,6,0,6));return l;
        }
    }
    private static final class ApiCopyRenderer extends JButton implements javax.swing.table.TableCellRenderer{
        ApiCopyRenderer(){super("Salin");setFont(new Font("Segoe UI",Font.PLAIN,11));setForeground(BLUE);setFocusPainted(false);setBorderPainted(false);setContentAreaFilled(false);}
        @Override public Component getTableCellRendererComponent(JTable table,Object value,boolean selected,boolean focused,int row,int column){setText("Salin");setBackground(selected?new Color(219,234,254):Color.WHITE);return this;}
    }
    /** Pratinjau eksplisit, tanpa akses database/API; seluruh identitas fiktif. */
    public void showPreview(SatuSehatRujukanIGDRanapDraft.Jenis kind){
        if(!preview)throw new IllegalStateException("Data pratinjau tidak boleh digunakan pada mode Khanza.");
        SatuSehatRujukanIGDRanapRepository.Visit v=new SatuSehatRujukanIGDRanapRepository.Visit();v.noRawat="DEMO/2026/001";v.noRm="DEMO-001";v.name="Pasien Demo A / Data fiktif";v.draftAvailable=false;
        v.draft=new SatuSehatRujukanIGDRanapDraft(v.noRawat,v.noRm,kind);v.draft.set("diagnosis_code","R06.0");v.draft.set("diagnosis_name","Dyspnoea");v.draft.set("doctor","dr. Dokter Demo");v.draft.set("origin",kind==SatuSehatRujukanIGDRanapDraft.Jenis.IGD?"IGD / Observasi":"Bangsal Demo");
        v.draft.set("reason","Memerlukan pelayanan lanjutan sesuai penilaian dokter.");v.draft.set("clinical","Contoh ringkasan pasien. Bukan data atau rekomendasi klinis.");v.draft.set("care",kind==SatuSehatRujukanIGDRanapDraft.Jenis.IGD?"Pelayanan gawat darurat":"Perawatan intensif");v.draft.set("region","Kota Makassar");
        v.draft.set("blood_pressure","110/70");v.draft.set("pulse","88");v.draft.set("respiratory_rate","24");v.draft.set("spo2","94");v.draft.set("temperature","36.8");v.draft.set("consciousness","Contoh / sadar");v.draft.set("measured_at","10/09/2026 14.10 WITA (contoh)");
        applyVisit(v);sources.setText("Semua data merupakan contoh fiktif. Pratinjau tidak mengakses database maupun API.");footerStatus.setText("Pratinjau Java / isian contoh tidak disimpan.");setEditing(true);refresh();
    }
    private void installCriteriaAnswerEditor(JTable table){
        if(table==null||table.getColumnModel().getColumnCount()<4)return;
        table.getColumnModel().getColumn(3).setCellEditor(new CriteriaAnswerEditor());
        table.getColumnModel().getColumn(3).setCellRenderer(new CriteriaAnswerRenderer());
    }
    private static String normalizeBooleanAnswer(String value){
        String v=value==null?"":value.trim().toLowerCase();
        if(v.isEmpty())return "";
        if("true".equals(v)||"ya".equals(v)||"yes".equals(v)||"y".equals(v)||"1".equals(v))return "Ya";
        if("false".equals(v)||"tidak".equals(v)||"no".equals(v)||"n".equals(v)||"0".equals(v))return "Tidak";
        return value==null?"":value.trim();
    }
    private static int lebarJudulKolom(JTable table, int col) {
        javax.swing.table.JTableHeader header=table.getTableHeader();
        javax.swing.table.TableColumn column=table.getColumnModel().getColumn(col);
        javax.swing.table.TableCellRenderer renderer=column.getHeaderRenderer();
        if (renderer == null && header != null) renderer = header.getDefaultRenderer();
        if (renderer == null) return 0;
        Component judul = renderer.getTableCellRendererComponent(table, column.getHeaderValue(), false, false, -1, col);
        return judul.getPreferredSize().width;
    }
    private static void fitTableColumns(JTable table,int padding,int maxWidth){
        if(table==null)return;
        for(int col=0;col<table.getColumnCount();col++){
            int lebarJudul = lebarJudulKolom(table,col);
            int width = lebarJudul > 0 ? lebarJudul + padding : 0;
            javax.swing.table.TableColumn column=table.getColumnModel().getColumn(col);
            for(int row=0;row<table.getRowCount();row++){
                javax.swing.table.TableCellRenderer renderer=table.getCellRenderer(row,col);
                Component cc=table.prepareRenderer(renderer,row,col);
                width=Math.max(width,cc.getPreferredSize().width+padding);
            }
            if(maxWidth>0)width=Math.min(width,maxWidth);
            column.setMinWidth(width);
            column.setPreferredWidth(width);
        }
    }
    private static final class CriteriaAnswerRenderer extends javax.swing.table.DefaultTableCellRenderer{
        @Override public Component getTableCellRendererComponent(JTable table,Object value,boolean selected,boolean focused,int row,int column){
            int modelRow=table.convertRowIndexToModel(row);String type=String.valueOf(table.getModel().getValueAt(modelRow,2));
            Object display=value;
            String linkId=String.valueOf(table.getModel().getValueAt(modelRow,0));
            String question=String.valueOf(table.getModel().getValueAt(modelRow,1));
            if("boolean".equalsIgnoreCase(type))display=normalizeBooleanAnswer(value==null?"":String.valueOf(value));
            else if(isAreaCriterion(linkId,question)){
                String raw=value==null?"":String.valueOf(value);String[] part=raw.split("\\|",-1);
                if(part.length>=3)display=part[1]+" - "+part[2];
            }
            super.getTableCellRendererComponent(table,display,selected,focused,row,column);
            setForeground(selected?Color.WHITE:INK);setBackground(selected?BLUE:Color.WHITE);setOpaque(true);
            return this;
        }
    }
    private static boolean isTextCriterion(String type) {
        return "text".equalsIgnoreCase(type) || "string".equalsIgnoreCase(type);
    }

    private final class CriteriaAnswerEditor extends AbstractCellEditor implements javax.swing.table.TableCellEditor{
        private final JComboBox combo=new JComboBox(new String[]{"","Ya","Tidak"});
        private final JTextField text=new JTextField();
        private final JPanel prosedur = new JPanel(new BorderLayout(6, 0));
        private JComponent active;
        CriteriaAnswerEditor(){
            combo.setFont(BODY);
            text.setFont(BODY);
            combo.putClientProperty("JComboBox.isTableCellEditor",Boolean.TRUE);
            JButton cari = new JButton("Cari ICD-9");
            prosedur.add(cari, BorderLayout.EAST);
            cari.addActionListener(e -> {
                SatuSehatRujukanKompetensiData.Kelompok kelompok = kelompokTerpilih();
                if (kelompok == null) {
                    toast("Pilih Kelompok Layanan sebelum mencari ICD-9.", true);
                    return;
                }
                BPJSRujukanSatuSehat.showIcd9SearchPopup(cari, kelompok.nomorWorkbook, kode -> {
                    text.setText(kode);
                    stopCellEditing();
                });
            });
        }
        @Override public Object getCellEditorValue(){return active==combo?String.valueOf(combo.getSelectedItem()):text.getText();}
        @Override public Component getTableCellEditorComponent(JTable table,Object value,boolean selected,int row,int column){
            int modelRow=table.convertRowIndexToModel(row);String type=String.valueOf(table.getModel().getValueAt(modelRow,2));
            if("boolean".equalsIgnoreCase(type)){active=combo;combo.setSelectedItem(normalizeBooleanAnswer(value==null?"":String.valueOf(value)));return combo;}
            text.setText(value == null ? "" : String.valueOf(value));
            String pertanyaan = str(table.getModel().getValueAt(modelRow, 1));
            if (isTextCriterion(type) && BPJSRujukanSatuSehat.isKriteriaTindakanMedis(pertanyaan)) {
                prosedur.add(text, BorderLayout.CENTER);
                active = prosedur;
                return prosedur;
            }
            active = text;
            return text;
        }
    }
    private static DocumentListener listener(final Runnable r){return new DocumentListener(){public void insertUpdate(DocumentEvent e){r.run();}public void removeUpdate(DocumentEvent e){r.run();}public void changedUpdate(DocumentEvent e){r.run();}};}
    private static boolean isLegacyClinicalSpecialityCode(String code){
        // S001.09 berasal dari contoh lama dan terbukti ditolak oleh SATUSEHAT STG saat ini.
        // Jangan memblokir seluruh pola Sxxx.xx tanpa bukti terminologi aktifnya.
        String c=SatuSehatRujukanIGDRanapDraft.safe(code).trim().toUpperCase(java.util.Locale.ENGLISH);
        return "S001.09".equals(c);
    }
    private static String or(String s,String fallback){return s==null||s.trim().isEmpty()?fallback:s;}
    private static JLabel label(String s,Font f,Color c){JLabel l=new JLabel(s);l.setFont(f);l.setForeground(c);l.setAlignmentX(0);return l;}
    private static JLabel pill(String s,final Color bg,Color fg){JLabel l=new JLabel(s){@Override protected void paintComponent(Graphics g){Graphics2D p=(Graphics2D)g.create();p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);p.setColor(bg);p.fillRoundRect(0,0,getWidth(),getHeight(),10,10);p.dispose();super.paintComponent(g);}};l.setFont(SMALL);l.setForeground(fg);l.setAlignmentX(0);l.setBorder(BorderFactory.createEmptyBorder(7,11,7,11));return l;}
    private static JPanel vertical(){JPanel p=new JPanel();p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));p.setOpaque(false);p.setAlignmentX(0);return p;}
    private static JPanel flow(){JPanel p=new JPanel(new FlowLayout(FlowLayout.LEFT,0,0));p.setOpaque(false);p.setAlignmentX(0);return p;}
    private static JPanel grid(){JPanel p=new JPanel(new GridBagLayout());p.setOpaque(false);p.setAlignmentX(0);return p;}
    private static JPanel card(String title,String sub){RoundPanel p=new RoundPanel(Color.WHITE,LINE,28);p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));p.setAlignmentX(0);p.setBorder(BorderFactory.createEmptyBorder(20,22,20,22));
        if(title!=null){p.add(label(title,STRONG,INK));p.add(Box.createVerticalStrut(7));}if(sub!=null){JTextArea t=readOnly(1);t.setText(sub);p.add(t);p.add(Box.createVerticalStrut(7));}return p;}
    private static JTextArea readOnly(int rows){JTextArea t=new JTextArea(rows,1){@Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);}};t.setEditable(false);t.setFont(SMALL);t.setForeground(MUTED);t.setOpaque(false);t.setLineWrap(true);t.setWrapStyleWord(true);t.setAlignmentX(0);return t;}
    private static JPanel note(String s,Color bg,Color fg){RoundPanel p=new RoundPanel(bg,bg,12);p.setLayout(new BorderLayout());p.setBorder(BorderFactory.createEmptyBorder(11,12,11,12));JTextArea t=readOnly(3);t.setText(s);t.setForeground(fg);p.add(t);p.setAlignmentX(0);return p;}
    private static JPanel empty(String icon,String title,String message){JPanel p=vertical();p.setBorder(BorderFactory.createEmptyBorder(28,20,28,20));JLabel i=new JLabel(new LineIcon(icon,BLUE,36));i.setAlignmentX(.5f);p.add(i);p.add(Box.createVerticalStrut(14));JLabel l=label(title,STRONG,INK);l.setAlignmentX(.5f);p.add(l);p.add(Box.createVerticalStrut(12));JTextArea t=readOnly(3);t.setText(message);p.add(t);return p;}
    private static JButton button(String text,final Color bg,Color fg){JButton b=new JButton(text);b.setFont(fontSemibold(13f));b.setForeground(fg);b.setBackground(bg);b.setOpaque(false);b.setContentAreaFilled(false);b.setAlignmentX(0);
        b.setBorder(BorderFactory.createEmptyBorder(10,14,10,14));b.setUI(new BasicButtonUI(){@Override public void paint(Graphics g,JComponent c){Graphics2D p=(Graphics2D)g.create();p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);Color fill = c.isEnabled() ? bg : new Color(237,242,247);
            AbstractButton control=(AbstractButton)c;
            if (control.isEnabled() && control.getModel().isRollover()) fill = Color.WHITE.equals(bg) ? LIGHT : bg.darker();
            p.setColor(fill);p.fillRoundRect(0,0,c.getWidth()-1,c.getHeight()-1,15,15);
            p.setColor(c.hasFocus() ? BLUE : Color.WHITE.equals(bg) ? FIELD_LINE : fill);p.drawRoundRect(0,0,c.getWidth()-1,c.getHeight()-1,15,15);p.dispose();super.paint(g,c);}
            @Override protected void paintText(Graphics g,AbstractButton b,Rectangle r,String text){if(b.isEnabled())super.paintText(g,b,r,text);else{g.setColor(MUTED);g.drawString(text,r.x,r.y+g.getFontMetrics().getAscent());}}
        });b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));return b;}
    private static void styleToggle(JToggleButton b,final boolean tab){
        b.setFont(BODY);b.setForeground(BLUE);b.setOpaque(false);b.setContentAreaFilled(false);b.setRolloverEnabled(true);b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setUI(new BasicButtonUI(){@Override public void paint(Graphics g,JComponent c){AbstractButton b=(AbstractButton)c;Graphics2D p=(Graphics2D)g.create();p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            p.setColor(b.isSelected()?LIGHT:b.getModel().isRollover()?BG:Color.WHITE);
            if(tab){p.fillRect(0,0,c.getWidth(),c.getHeight());if(b.isSelected()){p.setColor(BLUE);p.fillRoundRect(12,c.getHeight()-3,c.getWidth()-24,3,3,3);}}
            else{p.fillRoundRect(0,0,c.getWidth()-1,c.getHeight()-1,12,12);p.setColor(b.isSelected()?new Color(171,213,242):LINE);p.drawRoundRect(0,0,c.getWidth()-1,c.getHeight()-1,12,12);}
            if(b.hasFocus()){p.setColor(BLUE);p.drawRoundRect(3,3,c.getWidth()-7,c.getHeight()-7,8,8);}p.dispose();super.paint(g,c);}});
    }
    private static void styleInput(JTextComponent t){t.setAlignmentX(0);t.setFont(BODY);t.setForeground(INK);t.setBackground(Color.WHITE);t.setOpaque(false);t.setCaretColor(BLUE);t.setDisabledTextColor(MUTED);t.setBorder(BorderFactory.createEmptyBorder(7,10,7,10));}
    private JPanel comboField(JPanel grid,String text,JComboBox<?> combo,int x,int y,int span){
        JPanel box=vertical();JLabel l=label(text,SMALL,MUTED);box.add(l);box.add(Box.createVerticalStrut(6));
        combo.setAlignmentX(0);
        combo.setPreferredSize(new Dimension(100,TINGGI_INPUT));combo.setMaximumSize(new Dimension(Integer.MAX_VALUE,TINGGI_INPUT));l.setLabelFor(combo);box.add(combo);
        int h=box.getPreferredSize().height;box.setPreferredSize(new Dimension(100*span,h));box.setMinimumSize(new Dimension(70*span,h));
        GridBagConstraints c=new GridBagConstraints();c.gridx=x;c.gridy=y;c.gridwidth=span;c.weightx=span;c.fill=GridBagConstraints.HORIZONTAL;c.anchor=GridBagConstraints.NORTHWEST;c.insets=new Insets(9,0,4,10);grid.add(box,c);
        return box;
    }
    private JPanel fieldFixed(JPanel grid,String text,String key,int x,int y,int width,int chars){
        JPanel box=vertical();JLabel l=label(text,SMALL,MUTED);box.add(l);box.add(Box.createVerticalStrut(6));
        int fixedWidth=Math.max(width,l.getPreferredSize().width+18);
        JTextField t=new JTextField(chars);styleInput(t);t.setColumns(chars);t.setName(key);t.getAccessibleContext().setAccessibleName(text);l.setLabelFor(t);fields.put(key,t);
        InputFrame frame=new InputFrame(t);frame.setAlignmentX(0);frame.add(t,BorderLayout.CENTER);frame.setPreferredSize(new Dimension(fixedWidth,TINGGI_INPUT));frame.setMinimumSize(new Dimension(fixedWidth,TINGGI_INPUT));frame.setMaximumSize(new Dimension(fixedWidth,TINGGI_INPUT));box.add(frame);
        int h=box.getPreferredSize().height;box.setPreferredSize(new Dimension(fixedWidth,h));box.setMinimumSize(new Dimension(fixedWidth,h));box.setMaximumSize(new Dimension(fixedWidth,h));
        GridBagConstraints c=new GridBagConstraints();c.gridx=x;c.gridy=y;c.weightx=0;c.fill=GridBagConstraints.NONE;c.anchor=GridBagConstraints.NORTHWEST;c.insets=new Insets(9,0,4,10);grid.add(box,c);
        return box;
    }
    private void fieldWithIconButtonFixed(JPanel grid,String text,String key,JButton action,int x,int y,int width,int chars){
        JPanel box=vertical();JLabel l=label(text,SMALL,MUTED);box.add(l);box.add(Box.createVerticalStrut(6));
        JTextField t=new JTextField(chars);styleInput(t);t.setColumns(chars);t.setName(key);t.getAccessibleContext().setAccessibleName(text);l.setLabelFor(t);fields.put(key,t);
        InputFrame frame=new InputFrame(t);frame.setAlignmentX(0);frame.add(t,BorderLayout.CENTER);
        JPanel east=new JPanel(new BorderLayout());east.setOpaque(false);action.setPreferredSize(new Dimension(TINGGI_INPUT,TINGGI_INPUT-2));action.setMinimumSize(new Dimension(TINGGI_INPUT,TINGGI_INPUT-2));action.setMaximumSize(new Dimension(TINGGI_INPUT,TINGGI_INPUT-2));east.add(action,BorderLayout.CENTER);frame.add(east,BorderLayout.EAST);
        frame.setPreferredSize(new Dimension(width,TINGGI_INPUT));frame.setMinimumSize(new Dimension(width,TINGGI_INPUT));frame.setMaximumSize(new Dimension(width,TINGGI_INPUT));box.add(frame);
        int h=box.getPreferredSize().height;box.setPreferredSize(new Dimension(width,h));box.setMinimumSize(new Dimension(width,h));box.setMaximumSize(new Dimension(width,h));
        GridBagConstraints c=new GridBagConstraints();c.gridx=x;c.gridy=y;c.weightx=0;c.fill=GridBagConstraints.NONE;c.anchor=GridBagConstraints.NORTHWEST;c.insets=new Insets(9,0,4,10);grid.add(box,c);
    }
    private void fieldWithButton(JPanel grid,String text,String key,JButton action,int x,int y,int span){
        JPanel box=vertical();JLabel l=label(text,SMALL,MUTED);box.add(l);box.add(Box.createVerticalStrut(6));
        JTextField t=new JTextField(6);styleInput(t);t.setName(key);t.getAccessibleContext().setAccessibleName(text);l.setLabelFor(t);fields.put(key,t);
        InputFrame frame=new InputFrame(t);frame.setAlignmentX(0);frame.add(t,BorderLayout.CENTER);
        JPanel east=new JPanel(new BorderLayout());east.setOpaque(false);action.setPreferredSize(new Dimension(action.getText()==null||action.getText().trim().isEmpty()?36:Math.max(118,action.getPreferredSize().width),TINGGI_INPUT-2));east.add(action,BorderLayout.CENTER);frame.add(east,BorderLayout.EAST);
        frame.setPreferredSize(new Dimension(100,TINGGI_INPUT));frame.setMaximumSize(new Dimension(Integer.MAX_VALUE,TINGGI_INPUT));box.add(frame);
        int fieldHeight=box.getPreferredSize().height;box.setPreferredSize(new Dimension(100*span,fieldHeight));box.setMinimumSize(new Dimension(70*span,fieldHeight));
        GridBagConstraints c=new GridBagConstraints();c.gridx=x;c.gridy=y;c.gridwidth=span;c.weightx=span;c.fill=GridBagConstraints.HORIZONTAL;c.anchor=GridBagConstraints.NORTHWEST;c.insets=new Insets(9,0,4,10);grid.add(box,c);
    }
    private JPanel field(JPanel grid,String text,String key,int x,int y,int span,boolean multi){return field(grid,label(text,SMALL,MUTED),key,x,y,span,multi);}
    private JPanel field(JPanel grid,JLabel label,String key,int x,int y,int span,boolean multi){JPanel box=vertical();box.add(label);box.add(Box.createVerticalStrut(6));JTextComponent t;
        if(multi){JTextArea a=new JTextArea(3,5);a.setLineWrap(true);a.setWrapStyleWord(true);t=a;}else t=new JTextField(6);
        styleInput(t);t.setName(key);t.getAccessibleContext().setAccessibleName(label.getText());label.setLabelFor(t);fields.put(key,t);
        InputFrame frame=new InputFrame(t);frame.setAlignmentX(0);
        JScrollPane multiline = multi ? scroll(t) : null;
        if(multi){multiline.setOpaque(false);multiline.getViewport().setOpaque(false);frame.add(multiline,BorderLayout.CENTER);frame.setPreferredSize(new Dimension(100,86));}
        else{frame.add(t,BorderLayout.CENTER);frame.setPreferredSize(new Dimension(100,TINGGI_INPUT));frame.setMaximumSize(new Dimension(Integer.MAX_VALUE,TINGGI_INPUT));}
        box.add(frame);
        int fieldHeight=box.getPreferredSize().height;box.setPreferredSize(new Dimension(100*span,fieldHeight));box.setMinimumSize(new Dimension(70*span,fieldHeight));
        GridBagConstraints c=new GridBagConstraints();c.gridx=x;c.gridy=y;c.gridwidth=span;c.weightx=span;c.fill=GridBagConstraints.HORIZONTAL;c.anchor=GridBagConstraints.NORTHWEST;c.insets=new Insets(9,0,4,10);grid.add(box,c);
        if (multi && ("reason".equals(key) || "care".equals(key))) {
            pasangTinggiTeksKlinis((JTextArea) t, multiline, frame, box, span, fieldHeight - 86, "care".equals(key));
        }
        return box;
    }

    private void pasangTinggiTeksKlinis(JTextArea input, JScrollPane scroll, InputFrame frame,
            JPanel box, int span, int tinggiLabel, boolean khususRanap) {
        Runnable ukur = () -> {
            boolean igd = modeIgd();
            if (igd && khususRanap) return;
            scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
            if (!igd) scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            else scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
            if (input.getRows() != 1) input.setRows(1);
            int tinggi = igd ? Math.max(TINGGI_INPUT, input.getPreferredSize().height + 4)
                    : tinggiTeksRanap(input);
            if (frame.getPreferredSize().height == tinggi) return;
            frame.setPreferredSize(new Dimension(100, tinggi));
            box.setPreferredSize(new Dimension(100 * span, tinggiLabel + tinggi));
            box.setMinimumSize(new Dimension(70 * span, tinggiLabel + tinggi));
            box.revalidate();
        };
        ukurTeksKlinis.add(ukur);
        Runnable perbarui = () -> {
            if (!modeIgd() && !khususRanap) ukurTeksKlinis.forEach(Runnable::run);
            else ukur.run();
        };
        input.getDocument().addDocumentListener(listener(() -> SwingUtilities.invokeLater(perbarui)));
        scroll.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                SwingUtilities.invokeLater(perbarui);
            }
        });
    }
    private static int tinggiTeksRanap(JTextArea input) {
        Insets insets = input.getInsets();
        int satuBaris = input.getFontMetrics(input.getFont()).getHeight() + insets.top + insets.bottom;
        return TINGGI_INPUT + Math.max(0, input.getPreferredSize().height - satuBaris);
    }

    private static JTable workflowTable(DefaultTableModel model){
        JTable t=new JTable(model);t.setFont(BODY);t.setRowHeight(32);t.setGridColor(LINE);t.setShowVerticalLines(false);t.setFillsViewportHeight(true);
        t.setSelectionBackground(BLUE);t.setSelectionForeground(Color.WHITE);t.setForeground(INK);t.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        t.getTableHeader().setFont(SMALL);t.getTableHeader().setReorderingAllowed(false);t.setAutoCreateRowSorter(true);return t;
    }
    private static DefaultTableModel model(String[] headers){return new DefaultTableModel(headers,0){@Override public boolean isCellEditable(int r,int c){return false;}};}
    private static JScrollPane scroll(Component c){JScrollPane s=new JScrollPane(c);s.setBorder(BorderFactory.createEmptyBorder());s.getViewport().setBackground(c instanceof JTable?Color.WHITE:BG);s.getVerticalScrollBar().setUnitIncrement(18);s.getVerticalScrollBar().setPreferredSize(new Dimension(9,0));
        gayaGulir(s);s.setAlignmentX(0);return s;}
    private static final class PlaceholderTextField extends JTextField {
        private final String placeholder;
        PlaceholderTextField(String placeholder){this.placeholder=placeholder==null?"":placeholder;}
        @Override protected void paintComponent(Graphics g){
            super.paintComponent(g);
            if(getText()!=null&&!getText().isEmpty())return;
            Graphics2D p=(Graphics2D)g.create();
            p.setFont(getFont());p.setColor(MUTED);
            Insets in=getInsets();FontMetrics fm=p.getFontMetrics();
            int y=(getHeight()-fm.getHeight())/2+fm.getAscent();
            p.drawString(placeholder,Math.max(in.left,10),y);p.dispose();
        }
    }
    private static final class Vertical extends JPanel implements Scrollable {
        Vertical(){setLayout(new BoxLayout(this,BoxLayout.Y_AXIS));setOpaque(false);}
        public Dimension getPreferredScrollableViewportSize(){return new Dimension(1000,650);}
        public int getScrollableUnitIncrement(Rectangle r,int o,int d){return 18;}
        public int getScrollableBlockIncrement(Rectangle r,int o,int d){return Math.max(18,r.height-30);}
        public boolean getScrollableTracksViewportWidth(){return true;}public boolean getScrollableTracksViewportHeight(){return false;}
    }
    @Override public void paint(Graphics graphics) {
        Graphics2D g = (Graphics2D)graphics.create();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        super.paint(g);
        g.dispose();
    }

    static void gayaGulir(JScrollPane pane) {
        JScrollBar bar = pane.getVerticalScrollBar();
        bar.setPreferredSize(new Dimension(10, 0));
        bar.setUI(new BasicScrollBarUI() {
            @Override protected JButton createDecreaseButton(int orientation) { return tombolKosong(); }
            @Override protected JButton createIncreaseButton(int orientation) { return tombolKosong(); }
            private JButton tombolKosong() {
                JButton b = new JButton();
                b.setPreferredSize(new Dimension(0, 0));
                return b;
            }
            @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
                g.setColor(new Color(240,244,248));
                g.fillRect(r.x, r.y, r.width, r.height);
            }
            @Override protected void paintThumb(Graphics graphics, JComponent c, Rectangle r) {
                if (r.isEmpty() || !c.isEnabled()) return;
                Graphics2D g = (Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(177,195,210));
                g.fillRoundRect(r.x+2,r.y+2,Math.max(0,r.width-4),Math.max(0,r.height-4),7,7);
                g.dispose();
            }
        });
    }

    private static final class RoundPanel extends JPanel {
        final Color fill,stroke;final int radius;RoundPanel(Color fill,Color stroke,int radius){this.fill=fill;this.stroke=stroke;this.radius=radius;setOpaque(false);}
        @Override protected void paintComponent(Graphics g){Graphics2D p=(Graphics2D)g.create();p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);p.setColor(fill);p.fillRoundRect(0,0,getWidth()-1,getHeight()-1,radius,radius);p.setColor(stroke);p.drawRoundRect(0,0,getWidth()-1,getHeight()-1,radius,radius);p.dispose();super.paintComponent(g);}
    }
    /** Background and rounded edge belong to the container, including multiline fields. */
    private static final class InputFrame extends JPanel {
        private final JTextComponent editor;
        InputFrame(JTextComponent editor){super(new BorderLayout());this.editor=editor;setOpaque(false);setBorder(BorderFactory.createEmptyBorder(1,1,1,1));
            editor.addFocusListener(new java.awt.event.FocusAdapter(){@Override public void focusGained(java.awt.event.FocusEvent e){repaint();}@Override public void focusLost(java.awt.event.FocusEvent e){repaint();}});
            editor.addPropertyChangeListener("enabled",e -> repaint());
        }
        @Override protected void paintComponent(Graphics g){Graphics2D p=(Graphics2D)g.create();p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            p.setColor(editor.isEnabled()&&editor.isEditable()?FIELD:INPUT_DISABLED);p.fillRoundRect(0,0,getWidth()-1,getHeight()-1,INPUT_ARC,INPUT_ARC);
            p.setColor(editor.hasFocus()?BLUE:FIELD_LINE);
            p.draw(new java.awt.geom.RoundRectangle2D.Double(0.5,0.5,getWidth()-1.0,getHeight()-1.0,INPUT_ARC,INPUT_ARC));p.dispose();super.paintComponent(g);
        }
        @Override protected void paintChildren(Graphics g){Graphics2D p=(Graphics2D)g.create();p.clip(new java.awt.geom.RoundRectangle2D.Double(1,1,getWidth()-2,getHeight()-2,INPUT_ARC-2,INPUT_ARC-2));super.paintChildren(p);p.dispose();}
    }
    private static final class StageNumberIcon implements Icon {
        private final int number;
        private final Color color;
        private final boolean selesai;

        StageNumberIcon(int number, Color color, boolean selesai) {
            this.number = number;
            this.color = color;
            this.selesai = selesai;
        }

        @Override public int getIconWidth() { return 26; }
        @Override public int getIconHeight() { return 26; }
        @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(color);
            g.fillOval(x, y, 26, 26);
            g.setColor(Color.WHITE);
            if (selesai) {
                new LineIcon("check", Color.WHITE, 19).paintIcon(c, g, x + 4, y + 4);
            } else {
                g.setFont(STRONG);
                FontMetrics fm = g.getFontMetrics();
                String text = Integer.toString(number);
                g.drawString(text, x + (26 - fm.stringWidth(text)) / 2,
                        y + (26 - fm.getHeight()) / 2 + fm.getAscent());
            }
            g.dispose();
        }
    }
    static final class LineIcon implements Icon {
        private static final double GRID = 24;
        private static final BasicStroke STROKE = new BasicStroke(1.75f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

        private static final Map<String, Shape> ICONS = Map.ofEntries(
                Map.entry("hospital", join(box(5.1, 3.3, 13.8, 17.4, 3.2), line(12, 6.7, 12, 12.1),
                        line(9.3, 9.4, 14.7, 9.4), line(10, 20.7, 10, 16, 14, 16, 14, 20.7))),
                Map.entry("user", join(circle(12, 8, 3.35), userShoulders())),
                Map.entry("stetho", join(stethoscope(), circle(18.4, 10.1, 2.45))),
                Map.entry("truck", ambulance()),
                Map.entry("pulse", line(3, 12, 7.3, 12, 10, 5.8, 13.5, 18.3, 16.1, 10.3, 18.1, 12, 21, 12)),
                Map.entry("pin", join(pin(), circle(12, 9.25, 2.25))),
                Map.entry("clipboard", join(clipboard(), box(9, 3.2, 6, 3.8, 2.05),
                        line(9, 13.6, 11.15, 15.75, 15.2, 11.6))),
                Map.entry("tabs", join(box(3.6, 5.2, 16.8, 13.6, 3.1),
                        line(4, 9.4, 20, 9.4), line(10, 5.3, 10, 9.2))),
                Map.entry("scroll", join(box(6, 3.5, 12, 17, 3.2), line(9, 8.1, 15, 8.1),
                        line(9, 12, 15, 12), line(9, 15.9, 13.1, 15.9))),
                Map.entry("check", line(5.4, 12.1, 9.7, 16.4, 18.6, 7.6)),
                Map.entry("right", join(line(4.1, 12, 19.4, 12), line(13.1, 5.8, 19.4, 12, 13.1, 18.2))),
                Map.entry("left", join(line(4.6, 12, 19.9, 12), line(10.9, 5.8, 4.6, 12, 10.9, 18.2))),
                Map.entry("send", join(line(4.1, 4.8, 20.3, 12, 4.1, 19.2, 6.45, 12, 4.1, 4.8), line(6.45, 12, 20.3, 12))),
                Map.entry("inbox", join(box(4.1, 5.1, 15.8, 13.8, 3.4),
                        line(4.4, 12.7, 8.6, 12.7, 10.15, 15.2, 13.85, 15.2, 15.4, 12.7, 19.65, 12.7))),
                Map.entry("history", join(history(), line(3.5, 4.1, 3.5, 8.4, 7.8, 8.4),
                        line(12, 7.6, 12, 12.15, 15.1, 13.8))),
                Map.entry("search", join(circle(10.6, 10.6, 5.8), line(14.9, 14.9, 19.9, 19.9))),
                Map.entry("reload", join(reload(), line(19.7, 4.75, 19.7, 8.8, 15.65, 8.8))),
                Map.entry("copy", join(box(8, 8, 11.8, 12.3, 3.2), copyBack())),
                Map.entry("print", join(printerBody(), line(7.6, 8.8, 7.6, 4.1, 16.4, 4.1, 16.4, 8.8),
                        box(7.7, 14, 8.6, 6, 1.4), line(16.75, 11.5, 17.75, 11.5))),
                Map.entry("plus", join(circle(12, 12, 8), line(12, 8.5, 12, 15.5), line(8.5, 12, 15.5, 12))),
                Map.entry("eye", join(eye(), circle(12, 12, 2.7))),
                Map.entry("code", join(line(8.6, 7, 3.4, 12, 8.6, 17), line(15.4, 7, 20.6, 12, 15.4, 17))),
                Map.entry("chevron-up", line(6.3, 14.6, 12, 9, 17.7, 14.6)),
                Map.entry("chevron-down", line(6.3, 9.4, 12, 15, 17.7, 9.4))
        );

        private final Shape path;
        private final Color color;
        private final int size;

        LineIcon(String kind, Color color, int size) {
            this.path = ICONS.getOrDefault(kind, ICONS.get("code"));
            this.color = color;
            this.size = size;
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }

        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.translate(x, y);
                g.scale(size / GRID, size / GRID);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g.setColor(color);
                g.setStroke(STROKE);
                g.draw(path);
            } finally {
                g.dispose();
            }
        }

        private static Shape box(double x, double y, double width, double height, double arc) {
            return new java.awt.geom.RoundRectangle2D.Double(x, y, width, height, arc, arc);
        }

        private static Shape circle(double x, double y, double radius) {
            return new java.awt.geom.Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2);
        }

        private static java.awt.geom.Path2D.Double line(double... xy) {
            java.awt.geom.Path2D.Double path = new java.awt.geom.Path2D.Double();
            path.moveTo(xy[0], xy[1]);
            for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
            return path;
        }

        private static Shape join(Shape... shapes) {
            java.awt.geom.Path2D.Double path = new java.awt.geom.Path2D.Double();
            for (Shape shape : shapes) path.append(shape, false);
            return path;
        }

        private static Shape userShoulders() {
            java.awt.geom.Path2D.Double path = line(5.15, 20.3, 5.15, 19.25);
            path.curveTo(5.15, 16.65, 7.45, 14.8, 10, 14.8);
            path.lineTo(14, 14.8);
            path.curveTo(16.55, 14.8, 18.85, 16.65, 18.85, 19.25);
            path.lineTo(18.85, 20.3);
            return path;
        }

        private static Shape stethoscope() {
            java.awt.geom.Path2D.Double path = line(4.2, 4.6, 4.2, 9.15);
            path.curveTo(4.2, 12.1, 6.2, 14.2, 9.1, 14.2);
            path.curveTo(12, 14.2, 14, 12.1, 14, 9.15);
            path.lineTo(14, 4.6);
            path.moveTo(9.1, 14.2);
            path.lineTo(9.1, 15.35);
            path.curveTo(9.1, 18.3, 11, 20.3, 13.75, 20.3);
            path.curveTo(16.5, 20.3, 18.4, 18.3, 18.4, 15.35);
            path.lineTo(18.4, 12.55);
            return path;
        }

        private static Shape ambulance() {
            java.awt.geom.Path2D.Double path = line(4.1, 16.3, 3.6, 16.3);
            path.quadTo(2.9, 16.3, 2.9, 15.6);
            path.lineTo(2.9, 7.25);
            path.quadTo(2.9, 6.45, 3.7, 6.45);
            path.lineTo(13.2, 6.45);
            path.quadTo(14, 6.45, 14, 7.25);
            path.lineTo(14, 16.15);
            path.moveTo(14, 9.05);
            path.lineTo(17.7, 9.05);
            path.lineTo(20.65, 12.3);
            path.lineTo(20.65, 15.5);
            path.quadTo(20.65, 16.3, 19.85, 16.3);
            return join(path, line(8.4, 16.3, 15.65, 16.3), circle(6.2, 16.7, 2.05),
                    circle(17.75, 16.7, 2.05), line(6.6, 10.8, 10.5, 10.8), line(8.55, 8.85, 8.55, 12.75));
        }

        private static Shape pin() {
            java.awt.geom.Path2D.Double path = line(12, 21);
            path.curveTo(10.8, 20.1, 5.2, 14.15, 5.2, 9.5);
            path.curveTo(5.2, 5.95, 8.15, 3.15, 12, 3.15);
            path.curveTo(15.85, 3.15, 18.8, 5.95, 18.8, 9.5);
            path.curveTo(18.8, 14.15, 13.2, 20.1, 12, 21);
            path.closePath();
            return path;
        }

        private static Shape clipboard() {
            java.awt.geom.Path2D.Double path = line(8.9, 5.25, 7.1, 5.25);
            path.quadTo(5.1, 5.25, 5.1, 7.25);
            path.lineTo(5.1, 18.75);
            path.quadTo(5.1, 20.75, 7.1, 20.75);
            path.lineTo(16.9, 20.75);
            path.quadTo(18.9, 20.75, 18.9, 18.75);
            path.lineTo(18.9, 7.25);
            path.quadTo(18.9, 5.25, 16.9, 5.25);
            path.lineTo(15.1, 5.25);
            return path;
        }

        private static Shape history() {
            java.awt.geom.Path2D.Double path = line(4.1, 8);
            path.curveTo(5.5, 5.2, 8.5, 3.55, 12, 3.55);
            path.curveTo(16.7, 3.55, 20.45, 7.35, 20.45, 12);
            path.curveTo(20.45, 16.65, 16.7, 20.45, 12, 20.45);
            path.curveTo(8.35, 20.45, 5.4, 18.45, 4.05, 15.35);
            return path;
        }

        private static Shape reload() {
            java.awt.geom.Path2D.Double path = line(19, 8.65);
            path.curveTo(17.6, 5.85, 15.1, 4.3, 12, 4.3);
            path.curveTo(7.75, 4.3, 4.25, 7.8, 4.25, 12);
            path.curveTo(4.25, 16.2, 7.75, 19.7, 12, 19.7);
            path.curveTo(15.35, 19.7, 18.05, 17.7, 19.3, 14.55);
            return path;
        }

        private static Shape copyBack() {
            java.awt.geom.Path2D.Double path = line(4.15, 15.7, 4.15, 5.8);
            path.quadTo(4.15, 3.7, 6.25, 3.7);
            path.lineTo(15.4, 3.7);
            return path;
        }

        private static Shape printerBody() {
            java.awt.geom.Path2D.Double path = line(7.7, 17.25, 5.35, 17.25);
            path.quadTo(3.9, 17.25, 3.9, 15.8);
            path.lineTo(3.9, 10.2);
            path.quadTo(3.9, 8.75, 5.35, 8.75);
            path.lineTo(18.65, 8.75);
            path.quadTo(20.1, 8.75, 20.1, 10.2);
            path.lineTo(20.1, 15.8);
            path.quadTo(20.1, 17.25, 18.65, 17.25);
            path.lineTo(16.4, 17.25);
            return path;
        }

        private static Shape eye() {
            java.awt.geom.Path2D.Double path = line(3.4, 12);
            path.curveTo(5.2, 8.6, 8.4, 6.8, 12, 6.8);
            path.curveTo(15.6, 6.8, 18.8, 8.6, 20.6, 12);
            path.curveTo(18.8, 15.4, 15.6, 17.2, 12, 17.2);
            path.curveTo(8.4, 17.2, 5.2, 15.4, 3.4, 12);
            path.closePath();
            return path;
        }
    }
}
