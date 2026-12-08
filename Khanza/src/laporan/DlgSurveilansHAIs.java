package laporan;

import static laporan.HaisSurveilans.*;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.print.PrinterException;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

public final class DlgSurveilansHAIs extends JDialog {
    private static final long serialVersionUID = 1L;
    private static final Color BIRU = new Color(24, 72, 109);
    private static final DateTimeFormatter INPUT_WAKTU =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT);
    private final boolean reviewer;
    private final Pasien pasien;
    private final JTabbedPane tab = new JTabbedPane();
    private final JTextField tanggalSensus = new JTextField(12);
    private final JComboBox<Ruang> ruangSensus = new JComboBox<>();
    private final JCheckBox ventilator = new JCheckBox("Ventilator invasif");
    private final JCheckBox cvc = new JCheckBox("Kateter vena sentral");
    private final JCheckBox urin = new JCheckBox("Kateter urin menetap");
    private final JCheckBox ivl = new JCheckBox("Infus perifer");
    private final JCheckBox tirahBaring = new JCheckBox("Tirah baring");
    private final JTable tabelSensus = tabel("Tanggal", "Bangsal", "Ventilator", "CVC", "Kateter urin",
            "Infus perifer", "Tirah baring", "Terakhir diubah oleh");

    private final JComboBox<Indikator> indikator = new JComboBox<>(Indikator.values());
    private final JTextField onset = new JTextField(17);
    private final JComboBox<Ruang> ruangKasus = new JComboBox<>();
    private final JCheckBox pascaPulang = new JCheckBox("Ditemukan setelah pulang");
    private final JComboBox<String> jenisSSI = new JComboBox<>(new String[]{"Pilih klasifikasi", "Superfisial", "Profunda", "Organ / rongga"});
    private final JComboBox<Operasi> operasi = new JComboBox<>();
    private final JTextField waktuPasang = new JTextField(17);
    private final JTextField waktuLepas = new JTextField(17);
    private final JTextArea gejala = area("", 3);
    private final JTextArea bukti = area("", 3);
    private final JTextArea antibiotik = area("", 2);
    private final JTable tabelKasus = tabel("Onset", "Indikator", "Bangsal", "Status", "No. rawat", "Pasien");
    private final JTextArea detailKasus = area("", 9);
    private final JButton konfirmasi = tombol("Konfirmasi kasus");
    private final JButton tolak = tombol("Tolak dugaan");
    private final JButton batalkan = tombol("Batalkan konfirmasi");
    private final JTable tabelOperasi = tabel("Tanggal operasi", "No. rawat", "Tindakan", "Cakupan SIMAR", "Alasan");
    private final JTable tabelSimar = tabel("Bangsal / jenis operasi", "Indikator", "Kasus", "Penyebut", "Satuan penyebut", "Insiden", "Catatan");
    private final JTable tabelInternal = tabel("Bangsal", "Indikator", "Kasus", "Penyebut", "Satuan penyebut", "Insiden", "Catatan");
    private final JTextArea ringkasan = area("", 4);
    private final JTextField tanggalAwal = new JTextField(10);
    private final JTextField tanggalAkhir = new JTextField(10);
    private final JComboBox<String> filterStatus = new JComboBox<>();
    private final JButton muatRekap = tombol("Tampilkan");
    private final JButton ekspor = tombol("Ekspor CSV SIMAR");
    private final JButton cetak = tombol("Cetak rekap");
    private final JButton aturRuang = tombol("Pemetaan SIMAR");
    private List<Sensus> sensus = List.of();
    private List<Kasus> kasus = List.of();
    private List<Operasi> tindakan = List.of();
    private Rekap hasil;
    private LocalDate periodeAwal;
    private LocalDate periodeAkhir;
    private int revisiSensus;
    private boolean sedangMemuatForm;

    public static void bukaPasien(Window owner, String noRawat, boolean pasienGabung) {
        try {
            if (!bolehInput()) throw new IllegalArgumentException("Anda tidak memiliki akses input Data HAIs.");
            if (noRawat == null || noRawat.isBlank()) {
                throw new IllegalArgumentException("Pilih pasien rawat inap terlebih dahulu.");
            }
            String nomor = noRawat.strip();
            if (pasienGabung) nomor = pasienGabung(nomor);
            DlgSurveilansHAIs dialog = new DlgSurveilansHAIs(owner, pasien(nomor), ipcn());
            try {
                dialog.muatPasien(true);
                dialog.setVisible(true);
            } finally {
                dialog.dispose();
            }
        } catch (SQLException | IllegalArgumentException ex) {
            pesanKesalahan(owner, ex);
        }
    }

    public static void bukaRekap(Window owner) {
        try {
            if (!bolehRekap()) throw new IllegalArgumentException("Anda tidak memiliki akses laporan bulanan HAIs.");
            DlgSurveilansHAIs dialog = new DlgSurveilansHAIs(owner, null, ipcn());
            try {
                dialog.muatLaporan();
                dialog.setVisible(true);
            } finally {
                dialog.dispose();
            }
        } catch (SQLException | IllegalArgumentException ex) {
            pesanKesalahan(owner, ex);
        }
    }

    private DlgSurveilansHAIs(Window owner, Pasien pasien, boolean reviewer) {
        super(owner, pasien == null ? "Rekap Surveilans HAIs" : "Data HAIs Pasien", ModalityType.APPLICATION_MODAL);
        this.pasien = pasien;
        this.reviewer = reviewer;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel isi = new JPanel(new BorderLayout(0, 10));
        isi.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        setContentPane(isi);
        isi.add(kepala(), BorderLayout.NORTH);
        isi.add(tab, BorderLayout.CENTER);
        JButton tutup = tombol("Tutup");
        tutup.addActionListener(e -> dispose());
        isi.add(baris(FlowLayout.RIGHT, tutup), BorderLayout.SOUTH);
        if (pasien == null) siapkanLaporan();
        else siapkanPasien();
        setSize(owner == null ? 1100 : Math.min(1220, Math.max(820, owner.getWidth() - 22)),
                owner == null ? 730 : Math.min(850, Math.max(610, owner.getHeight() - 32)));
        setLocationRelativeTo(owner);
    }

    private JPanel kepala() {
        JLabel judul = new JLabel(getTitle());
        judul.setFont(new Font("Segoe UI", Font.BOLD, 21));
        judul.setForeground(BIRU);
        JPanel panel = new JPanel(new GridBagLayout());
        tambah(panel, 0, 0, judul, 1);
        if (pasien == null) {
            tambah(panel, 0, 1, new JLabel("Pencegahan dan Pengendalian Infeksi  |  RS Akademis Jaury Jusuf Putera"), 1);
        } else {
            JLabel identitas = new JLabel(pasien.nama + "  |  No. RM " + pasien.rm
                    + "  |  Masuk " + nilai(pasien.masuk)
                    + (pasien.hariRawatTerakhir == null ? "" : "  |  Pulang " + pasien.hariRawatTerakhir));
            tambah(panel, 0, 1, identitas, 1);
            JLabel labelNoRawat = new JLabel("No. Rawat");
            JTextField noRawat = new JTextField(pasien.rawat, 17);
            noRawat.setEditable(false);
            labelNoRawat.setLabelFor(noRawat);
            tambah(panel, 0, 2, baris(FlowLayout.LEFT, labelNoRawat, noRawat), 1);
        }
        return panel;
    }

    private void siapkanPasien() {
        tab.addTab("Sensus harian", panelSensus());
        tab.addTab("Dugaan infeksi", panelDugaan());
        tab.addTab("Register kasus", panelRegister());
        tab.addTab("Cakupan operasi", panelOperasi());
    }

    private JPanel panelSensus() {
        JPanel atas = formulir();
        tambah(atas, 0, 0, new JLabel("Tanggal sensus (YYYY-MM-DD)"), 1);
        tambah(atas, 1, 0, baris(FlowLayout.LEFT, tanggalSensus), 1);
        JButton muatHari = tombol("Muat tanggal");
        muatHari.addActionListener(e -> jalankan(() -> muatSensusTanggal(tanggal(tanggalSensus))));
        tambah(atas, 2, 0, muatHari, 1);
        tambah(atas, 0, 1, new JLabel("Bangsal sensus"), 1);
        tambah(atas, 1, 1, ruangSensus, 2);
        tambah(atas, 0, 2, new JLabel("Pemakaian alat dan tirah baring"), 1);
        tambah(atas, 1, 2, baris(FlowLayout.LEFT, ventilator, cvc, urin, ivl, tirahBaring), 2);
        tambah(atas, 0, 3, new JLabel("Ikuti jam sensus PPI. Untuk pasien pindah kamar, pilih satu bangsal pada tanggal ini."), 3);
        JButton simpan = tombol("Simpan sensus");
        simpan.addActionListener(e -> jalankan(() -> {
            LocalDate hari = tanggal(tanggalSensus);
            if (!hari.equals(hariSensusDimuat)) throw new IllegalArgumentException("Klik Muat tanggal sebelum menyimpan.");
            Ruang r = pilihan(ruangSensus);
            if (r == null) throw new IllegalArgumentException("Pilih bangsal pasien yang sesuai tanggal sensus.");
            simpanSensus(pasien, new Sensus(hari, r.kode, ventilator.isSelected(), cvc.isSelected(),
                    urin.isSelected(), ivl.isSelected(), tirahBaring.isSelected(), "", revisiSensus));
            refreshSensus();
            muatSensusTanggal(hari);
            JOptionPane.showMessageDialog(this, "Sensus " + hari + " tersimpan.");
        }));
        tambah(atas, 1, 4, baris(FlowLayout.LEFT, simpan), 2);
        tabelSensus.getSelectionModel().addListSelectionListener(e -> {
            if (!sedangMemuatForm && !e.getValueIsAdjusting() && tabelSensus.getSelectedRow() >= 0) {
                int baris = tabelSensus.convertRowIndexToModel(tabelSensus.getSelectedRow());
                jalankan(() -> muatSensusTanggal(sensus.get(baris).tanggal));
            }
        });
        JPanel panel = bingkai();
        panel.add(atas, BorderLayout.NORTH);
        panel.add(new JScrollPane(tabelSensus), BorderLayout.CENTER);
        return panel;
    }

    private LocalDate hariSensusDimuat;

    private void refreshSensus() throws SQLException {
        sensus = sensus(pasien.rawat);
        sedangMemuatForm = true;
        try {
            DefaultTableModel m = model(tabelSensus);
            m.setRowCount(0);
            for (Sensus s : sensus) m.addRow(new Object[]{s.tanggal, s.ruang, ya(s.vent), ya(s.cvc),
                    ya(s.urin), ya(s.ivl), ya(s.tirahBaring), s.pengubah});
        } finally {
            sedangMemuatForm = false;
        }
    }

    private void muatSensusTanggal(LocalDate hari) throws SQLException {
        List<Ruang> tersedia = ruangPasien(pasien.rawat, hari, false);
        Sensus ada = sensus.stream().filter(s -> s.tanggal.equals(hari)).findFirst().orElse(null);
        isiRuang(ruangSensus, tersedia, ada == null ? null : ada.ruang, false);
        tanggalSensus.setText(hari.toString());
        hariSensusDimuat = hari;
        revisiSensus = ada == null ? 0 : ada.revisi;
        ventilator.setSelected(ada != null && ada.vent);
        cvc.setSelected(ada != null && ada.cvc);
        urin.setSelected(ada != null && ada.urin);
        ivl.setSelected(ada != null && ada.ivl);
        tirahBaring.setSelected(ada != null && ada.tirahBaring);
    }

    private JPanel panelDugaan() {
        JPanel f = formulir();
        kolom(f, 0, "Indikator", indikator);
        JButton muatBangsal = tombol("Muat bangsal dari riwayat");
        muatBangsal.addActionListener(e -> jalankan(this::muatRuangKasus));
        kolom(f, 1, "Onset (YYYY-MM-DD HH:mm)", baris(FlowLayout.LEFT, onset, muatBangsal));
        kolom(f, 2, "Bangsal", ruangKasus);
        kolom(f, 3, "Temuan", pascaPulang);
        kolom(f, 4, "Waktu pasang alat", waktuPasang);
        kolom(f, 5, "Waktu lepas alat (jika sudah lepas)", waktuLepas);
        kolom(f, 6, "Operasi asal", operasi);
        kolom(f, 7, "Klasifikasi IDO", jenisSSI);
        kolom(f, 8, "Gejala dan temuan klinis", new JScrollPane(gejala));
        kolom(f, 9, "Bukti (kultur, lab, atau radiologi)", new JScrollPane(bukti));
        kolom(f, 10, "Antimikroba yang diberikan", new JScrollPane(antibiotik));
        JButton simpan = tombol("Ajukan ke IPCN");
        kolom(f, 11, "", baris(FlowLayout.LEFT, simpan));
        indikator.addActionListener(e -> aturanDugaan());
        pascaPulang.addActionListener(e -> jalankan(this::muatRuangKasus));
        simpan.addActionListener(e -> jalankan(() -> {
            Indikator jenis = pilihan(indikator);
            LocalDateTime waktu = LocalDateTime.parse(onset.getText().strip(), INPUT_WAKTU);
            Ruang pilihanAwal = pilihan(ruangKasus);
            if (!waktu.toLocalDate().equals(hariKasusDimuat) || pascaPulang.isSelected() != pascaPulangDimuat) {
                throw new IllegalArgumentException("Klik Muat bangsal dari riwayat setelah mengubah tanggal onset.");
            }
            String klasifikasi = switch (jenisSSI.getSelectedIndex()) {
                case 1 -> "SUPERFISIAL";
                case 2 -> "PROFUNDA";
                case 3 -> "ORGAN_RONGGA";
                default -> null;
            };
            Dugaan data = new Dugaan(jenis, waktu, pilihanAwal == null ? null : pilihanAwal.kode,
                    pascaPulang.isSelected(), jenis == Indikator.SSI ? klasifikasi : null,
                    jenis == Indikator.SSI ? pilihan(operasi) : null,
                    jenis.terkaitAlat() ? opsionalWaktu(waktuPasang) : null,
                    jenis.terkaitAlat() ? opsionalWaktu(waktuLepas) : null,
                    gejala.getText().strip(), bukti.getText().strip(), antibiotik.getText().strip());
            simpanDugaan(pasien, data);
            gejala.setText("");
            bukti.setText("");
            antibiotik.setText("");
            waktuPasang.setText("");
            waktuLepas.setText("");
            jenisSSI.setSelectedIndex(0);
            muatRegisterPasien();
            tab.setSelectedIndex(2);
            JOptionPane.showMessageDialog(this, "Dugaan tersimpan dan menunggu verifikasi IPCN.");
        }));
        aturanDugaan();
        JPanel panel = bingkai();
        panel.add(new JScrollPane(f), BorderLayout.CENTER);
        return panel;
    }

    private LocalDate hariKasusDimuat;
    private boolean pascaPulangDimuat;

    private void aturanDugaan() {
        Indikator jenis = pilihan(indikator);
        boolean ssi = jenis == Indikator.SSI;
        jenisSSI.setEnabled(ssi);
        operasi.setEnabled(ssi);
        waktuPasang.setEnabled(jenis.terkaitAlat());
        waktuLepas.setEnabled(jenis.terkaitAlat());
    }

    private void muatRuangKasus() throws SQLException {
        LocalDate hari = LocalDateTime.parse(onset.getText().strip(), INPUT_WAKTU).toLocalDate();
        boolean riwayat = pascaPulang.isSelected();
        Ruang pilih = pilihan(ruangKasus);
        isiRuang(ruangKasus, ruangPasien(pasien.rawat, hari, riwayat), pilih == null ? null : pilih.kode, true);
        hariKasusDimuat = hari;
        pascaPulangDimuat = riwayat;
    }

    private JPanel panelRegister() {
        detailKasus.setEditable(false);
        detailKasus.setLineWrap(true);
        detailKasus.setWrapStyleWord(true);
        tabelKasus.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) tampilKasusTerpilih();
        });
        konfirmasi.addActionListener(e -> prosesKasus("Konfirmasi kasus", true, false));
        tolak.addActionListener(e -> prosesKasus("Tolak dugaan", false, false));
        batalkan.addActionListener(e -> prosesKasus("Batalkan konfirmasi", false, true));
        konfirmasi.setEnabled(false);
        tolak.setEnabled(false);
        batalkan.setEnabled(false);
        JPanel panel = bingkai();
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(tabelKasus), new JScrollPane(detailKasus));
        split.setResizeWeight(0.55);
        panel.add(split, BorderLayout.CENTER);
        if (reviewer) panel.add(baris(FlowLayout.RIGHT, konfirmasi, tolak, batalkan), BorderLayout.SOUTH);
        return panel;
    }

    private void muatRegisterPasien() throws SQLException { isiRegister(kasusPasien(pasien.rawat)); }

    private void isiRegister(List<Kasus> hasilKasus) {
        kasus = hasilKasus;
        DefaultTableModel m = model(tabelKasus);
        m.setRowCount(0);
        for (Kasus k : kasus) m.addRow(new Object[]{k.onset.format(WAKTU), k.indikator, k.ruang,
                k.status, k.rawat, k.pasien});
        tampilKasusTerpilih();
    }

    private Kasus ambilKasus() {
        int urut = tabelKasus.getSelectedRow();
        return urut < 0 ? null : kasus.get(tabelKasus.convertRowIndexToModel(urut));
    }

    private void tampilKasusTerpilih() {
        Kasus k = ambilKasus();
        konfirmasi.setEnabled(reviewer && k != null && "MENUNGGU".equals(k.status));
        tolak.setEnabled(konfirmasi.isEnabled());
        batalkan.setEnabled(reviewer && k != null && "TERKONFIRMASI".equals(k.status));
        if (k == null) {
            detailKasus.setText("");
            return;
        }
        detailKasus.setText(k.pasien + " | " + k.rawat + " | " + k.indikator + " | " + k.status
                + "\nOnset: " + nilai(k.onset) + " | Bangsal: " + k.ruang + " | Pasca pulang: " + ya(k.pascaPulang)
                + "\nOperasi: " + nilai(k.operasi) + " " + nilai(k.kodePaket) + " | Jenis IDO: " + nilai(k.ssi)
                + "\nAlat dipasang: " + nilai(k.pasang) + " | Dilepas: " + nilai(k.lepas)
                + "\nTemuan: " + k.gejala + "\nBukti: " + k.bukti + "\nAntimikroba: " + k.antibiotik
                + "\nPenginput: " + k.penginput + "\nIPCN: " + nilai(k.verifikator) + " | " + nilai(k.verifikasi)
                + "\nPembatalan: " + nilai(k.pembatal) + " | " + nilai(k.alasanBatal));
        detailKasus.setCaretPosition(0);
    }

    private void prosesKasus(String judul, boolean setuju, boolean batal) {
        jalankan(() -> {
            Kasus k = ambilKasus();
            if (k == null) return;
            String pesan = setuju ? "Catat kriteria definisi kasus yang terpenuhi dan bukti verifikasi."
                    : "Catat alasan " + (batal ? "pembatalan." : "penolakan.");
            JTextArea alasan = area("", 5);
            JPanel panel = bingkai();
            panel.add(new JLabel(pesan), BorderLayout.NORTH);
            panel.add(new JScrollPane(alasan), BorderLayout.CENTER);
            if (JOptionPane.showConfirmDialog(this, panel, judul, JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
            if (batal) batalkan(k, alasan.getText().strip());
            else verifikasi(k, setuju, alasan.getText().strip());
            if (pasien == null) muatLaporan();
            else muatRegisterPasien();
        });
    }

    private JPanel panelOperasi() {
        JPanel panel = bingkai();
        panel.add(new JScrollPane(tabelOperasi), BorderLayout.CENTER);
        if (reviewer) {
            JButton nilai = tombol("Nilai cakupan operasi");
            nilai.addActionListener(e -> jalankan(this::nilaiTindakanTerpilih));
            panel.add(baris(FlowLayout.RIGHT, nilai), BorderLayout.SOUTH);
        }
        return panel;
    }

    private void isiOperasi(List<Operasi> data) {
        tindakan = data;
        DefaultTableModel m = model(tabelOperasi);
        m.setRowCount(0);
        for (Operasi o : tindakan) {
            String cakupan = o.kelompok != null ? KelompokOperasi.valueOf(o.kelompok).label
                    : o.status == null ? "Belum dinilai" : "Di luar cakupan";
            m.addRow(new Object[]{o.waktu.format(WAKTU), o.rawat, o.nama, cakupan, o.alasan});
        }
        if (pasien != null) {
            Operasi lama = pilihan(operasi);
            operasi.removeAllItems();
            operasi.addItem(null);
            for (Operasi o : tindakan) {
                operasi.addItem(o);
                if (lama != null && lama.waktu.equals(o.waktu) && lama.kode.equals(o.kode)) operasi.setSelectedItem(o);
            }
        }
    }

    private void nilaiTindakanTerpilih() throws SQLException {
        int row = tabelOperasi.getSelectedRow();
        if (row < 0) throw new IllegalArgumentException("Pilih tindakan operasi yang dinilai.");
        Operasi o = tindakan.get(tabelOperasi.convertRowIndexToModel(row));
        JComboBox<Object> kategori = new JComboBox<>();
        kategori.addItem("Pilih cakupan");
        kategori.addItem("Di luar cakupan SIMAR");
        for (KelompokOperasi k : KelompokOperasi.values()) kategori.addItem(k);
        if (o.kelompok != null) kategori.setSelectedItem(KelompokOperasi.valueOf(o.kelompok));
        else if (o.status != null) kategori.setSelectedIndex(1);
        JTextArea alasan = area(nilai(o.alasan), 4);
        JPanel f = formulir();
        tambah(f, 0, 0, new JLabel(o.toString()), 2);
        kolom(f, 1, "Cakupan menurut definisi SIMAR", kategori);
        kolom(f, 2, "Dasar penilaian", new JScrollPane(alasan));
        if (JOptionPane.showConfirmDialog(this, f, "Cakupan operasi untuk surveilans IDO",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        if (kategori.getSelectedIndex() == 0) throw new IllegalArgumentException("Pilih cakupan tindakan operasi.");
        Object pilihan = kategori.getSelectedItem();
        nilaiOperasi(o, pilihan instanceof KelompokOperasi ? (KelompokOperasi) pilihan : null, alasan.getText().strip());
        if (pasien == null) muatLaporan();
        else isiOperasi(operasi(pasien.rawat));
    }

    private void muatPasien(boolean awal) throws SQLException {
        refreshSensus();
        LocalDate tanggal = pasien.hariRawatTerakhir == null ? hariIni() : pasien.hariRawatTerakhir;
        if (awal) {
            muatSensusTanggal(tanggal);
            onset.setText(tanggal.atTime(LocalDateTime.now(WITA).toLocalTime()).format(INPUT_WAKTU));
            muatRuangKasus();
        }
        isiOperasi(operasi(pasien.rawat));
        muatRegisterPasien();
    }

    private void siapkanLaporan() {
        LocalDate hari = hariIni();
        tanggalAwal.setText(hari.withDayOfMonth(1).toString());
        tanggalAkhir.setText(hari.toString());
        filterStatus.addItem("Semua status");
        for (String s : STATUS) filterStatus.addItem(s);
        JButton bulanLalu = tombol("Bulan lalu");
        bulanLalu.addActionListener(e -> {
            LocalDate awal = hariIni().withDayOfMonth(1).minusMonths(1);
            tanggalAwal.setText(awal.toString());
            tanggalAkhir.setText(awal.plusMonths(1).minusDays(1).toString());
            muatLaporan();
        });
        muatRekap.addActionListener(e -> muatLaporan());
        filterStatus.addActionListener(e -> {
            if (periodeAwal != null && muatRekap.isEnabled()) muatLaporan();
        });
        ekspor.addActionListener(e -> jalankan(this::eksporSimar));
        cetak.addActionListener(e -> jalankan(this::cetakRekap));
        aturRuang.setVisible(bolehKonfigurasi(reviewer));
        aturRuang.addActionListener(e -> jalankan(this::pemetaan));
        JPanel bilah = baris(FlowLayout.LEFT, new JLabel("Periode"), tanggalAwal, new JLabel("s.d."), tanggalAkhir,
                bulanLalu, muatRekap, ekspor, cetak, aturRuang);
        getContentPane().add(bilah, BorderLayout.SOUTH);
        JButton tutup = tombol("Tutup");
        tutup.addActionListener(e -> dispose());
        bilah.add(tutup);
        ringkasan.setEditable(false);
        ringkasan.setLineWrap(true);
        ringkasan.setWrapStyleWord(true);
        JPanel simar = bingkai();
        simar.add(new JScrollPane(ringkasan), BorderLayout.NORTH);
        simar.add(new JScrollPane(tabelSimar), BorderLayout.CENTER);
        tab.addTab("Rekap SIMAR", simar);
        JPanel internal = bingkai();
        internal.add(new JScrollPane(tabelInternal), BorderLayout.CENTER);
        tab.addTab("Rekap per bangsal", internal);
        JPanel register = panelRegister();
        register.add(baris(FlowLayout.LEFT, new JLabel("Status"), filterStatus), BorderLayout.NORTH);
        tab.addTab("Register dan verifikasi", register);
        tab.addTab("Cakupan operasi", panelOperasi());
        tab.addTab("Arsip sebelum migrasi", panelArsip());
    }

    private JPanel panelArsip() {
        JTable tabel = tabel("Tanggal", "Bangsal", "ETT", "CVL", "IVL", "UC", "VAP", "IAD", "ISK", "ILO", "HAP", "Flebitis");
        JButton muat = tombol("Muat arsip periode");
        muat.addActionListener(e -> jalankan(() -> {
            LocalDate awal = tanggal(tanggalAwal), akhir = tanggal(tanggalAkhir);
            if (akhir.isBefore(awal) || !akhir.isBefore(awal.plusYears(1))) {
                throw new IllegalArgumentException("Pilih periode arsip hingga satu tahun.");
            }
            List<Arsip> hasil = arsip(awal, akhir);
            DefaultTableModel m = model(tabel);
            m.setRowCount(0);
            for (Arsip a : hasil) m.addRow(new Object[]{a.tanggal, a.ruang, a.ett, a.cvl, a.ivl, a.uc, a.vap,
                    a.iad, a.isk, a.ilo, a.hap, a.flebitis});
        }));
        JPanel panel = bingkai();
        panel.add(baris(FlowLayout.LEFT, muat, new JLabel("Jumlah historis dari tabel Data HAIs lama")), BorderLayout.NORTH);
        panel.add(new JScrollPane(tabel), BorderLayout.CENTER);
        return panel;
    }

    private void muatLaporan() {
        if (!muatRekap.isEnabled()) return;
        jalankan(() -> {
            LocalDate awal = tanggal(tanggalAwal), akhir = tanggal(tanggalAkhir);
            if (akhir.isAfter(hariIni()) || akhir.isBefore(awal) || !akhir.isBefore(awal.plusYears(1))) {
                throw new IllegalArgumentException("Periode maksimum satu tahun dan berakhir paling lambat hari ini.");
            }
            String status = filterStatus.getSelectedIndex() == 0 ? "" : pilihan(filterStatus);
            hasil = null;
            muatRekap.setEnabled(false);
            ekspor.setEnabled(false);
            cetak.setEnabled(false);
            aturRuang.setEnabled(false);
            filterStatus.setEnabled(false);
            konfirmasi.setEnabled(false);
            tolak.setEnabled(false);
            batalkan.setEnabled(false);
            ringkasan.setText("Menghitung rekap surveilans...");
            setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            new SwingWorker<Laporan, Void>() {
                @Override protected Laporan doInBackground() throws SQLException {
                    return new Laporan(rekap(awal, akhir), register(awal, akhir, status), operasiPeriode(awal, akhir));
                }

                @Override protected void done() {
                    try {
                        Laporan l = get();
                        hasil = l.rekap;
                        periodeAwal = awal;
                        periodeAkhir = akhir;
                        isiAngka(tabelSimar, hasil.simar);
                        isiAngka(tabelInternal, hasil.internal);
                        isiRegister(l.kasus);
                        isiOperasi(l.operasi);
                        Cakupan c = hasil.cakupan;
                        ringkasan.setText("Periode " + awal + " s.d. " + akhir
                                + "\nPasien unik: " + c.pasien + "  |  Episode rawat: " + c.episode
                                + "  |  Hari pasien tercatat: " + c.hari + "  |  Hari rawat di unit SIMAR tanpa sensus: " + hasil.hariBelumSensus
                                + "\nKasus menunggu IPCN: " + hasil.menunggu + "  |  Bangsal terkait belum dipetakan: " + hasil.bangsalBelumDipetakan
                                + "\nOperasi belum dinilai: " + hasil.operasiBelumDinilai + "  |  IDO terkonfirmasi dengan operasi belum dinilai: "
                                + hasil.ssiBelumDinilai + "\nPeriksa kelengkapan sebelum menyalin angka ke SIMAR.");
                        ringkasan.setCaretPosition(0);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException ex) {
                        ringkasan.setText("Rekap tidak berhasil dimuat.");
                        isiAngka(tabelSimar, List.of());
                        isiAngka(tabelInternal, List.of());
                        isiRegister(List.of());
                        isiOperasi(List.of());
                        pesanKesalahan(DlgSurveilansHAIs.this, ex.getCause());
                    } finally {
                        setCursor(Cursor.getDefaultCursor());
                        muatRekap.setEnabled(true);
                        ekspor.setEnabled(hasil != null);
                        cetak.setEnabled(hasil != null);
                        aturRuang.setEnabled(true);
                        filterStatus.setEnabled(true);
                    }
                }
            }.execute();
        });
    }

    private static final class Laporan {
        final Rekap rekap;
        final List<Kasus> kasus;
        final List<Operasi> operasi;

        Laporan(Rekap rekap, List<Kasus> kasus, List<Operasi> operasi) {
            this.rekap = rekap;
            this.kasus = kasus;
            this.operasi = operasi;
        }
    }

    private void pemetaan() throws SQLException {
        JComboBox<Ruang> bangsal = new JComboBox<>(ruang().toArray(new Ruang[0]));
        JComboBox<Object> kelompok = new JComboBox<>();
        kelompok.addItem("Di luar pemetaan SIMAR");
        for (KelompokRuang k : KelompokRuang.values()) kelompok.addItem(k);
        Runnable pilih = () -> {
            Ruang r = pilihan(bangsal);
            kelompok.setSelectedItem(r == null || r.kelompok == null ? kelompok.getItemAt(0)
                    : KelompokRuang.valueOf(r.kelompok));
        };
        bangsal.addActionListener(e -> pilih.run());
        pilih.run();
        JPanel f = formulir();
        kolom(f, 0, "Bangsal Khanza", bangsal);
        kolom(f, 1, "Kelompok SIMAR", kelompok);
        if (JOptionPane.showConfirmDialog(this, f, "Pemetaan bangsal ke SIMAR", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION || pilihan(bangsal) == null) return;
        Object k = kelompok.getSelectedItem();
        petaRuang(pilihan(bangsal), k instanceof KelompokRuang ? (KelompokRuang) k : null);
        muatLaporan();
    }

    private static void isiAngka(JTable t, List<Angka> data) {
        DefaultTableModel m = model(t);
        m.setRowCount(0);
        for (Angka a : data) m.addRow(new Object[]{a.kelompok, a.indikator, a.kasus, a.hariAtauOperasi,
                a.indikator.penyebut, formatInsiden(a), a.catatan});
    }

    private static String formatInsiden(Angka a) {
        if (a.insiden() == null) return "—";
        DecimalFormat format = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("id-ID")));
        return format.format(a.insiden()) + (a.indikator == Indikator.SSI ? " %" : " ‰");
    }

    private void eksporSimar() throws IOException {
        if (hasil == null) return;
        JFileChooser file = new JFileChooser();
        file.setSelectedFile(new java.io.File("HAIs_SIMAR_" + periodeAwal + "_" + periodeAkhir + ".csv"));
        if (file.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path path = file.getSelectedFile().toPath();
        if (Files.exists(path) && JOptionPane.showConfirmDialog(this, "Timpa file CSV yang ada?",
                "Ekspor CSV SIMAR", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try (BufferedWriter out = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            out.write('\ufeff');
            csv(out, "Mulai", "Selesai", "Bangsal atau jenis operasi", "Indikator", "Kasus", "Penyebut", "Satuan penyebut", "Insiden", "Catatan");
            for (Angka a : hasil.simar) csv(out, periodeAwal, periodeAkhir, a.kelompok, a.indikator,
                    a.kasus, a.hariAtauOperasi, a.indikator.penyebut, formatInsiden(a), a.catatan);
            csv(out, periodeAwal, periodeAkhir, "Kelengkapan periode", "", "", "", "", "",
                    "Hari rawat tanpa sensus " + hasil.hariBelumSensus + ", pending IPCN " + hasil.menunggu
                    + ", bangsal terkait belum dipetakan " + hasil.bangsalBelumDipetakan
                    + ", operasi belum dinilai " + hasil.operasiBelumDinilai
                    + ", kasus IDO dengan operasi belum dinilai " + hasil.ssiBelumDinilai);
        }
        JOptionPane.showMessageDialog(this, "CSV agregat tersimpan.");
    }

    private static void csv(BufferedWriter out, Object... nilai) throws IOException {
        for (int i = 0; i < nilai.length; i++) {
            if (i > 0) out.write(';');
            out.write("\"" + nilai(nilai[i]).replace("\"", "\"\"") + "\"");
        }
        out.newLine();
    }

    private void cetakRekap() throws PrinterException {
        if (hasil == null) return;
        JTable t = tab.getSelectedIndex() == 1 ? tabelInternal : tabelSimar;
        t.print(JTable.PrintMode.FIT_WIDTH,
                new MessageFormat("Rekap HAIs RS AJJP | " + periodeAwal + " s.d. " + periodeAkhir), new MessageFormat("{0}"));
    }

    @FunctionalInterface private interface Aksi { void jalankan() throws SQLException, IOException, PrinterException; }

    private void jalankan(Aksi aksi) {
        try {
            aksi.jalankan();
        } catch (SQLException | IOException | PrinterException | IllegalArgumentException ex) {
            pesanKesalahan(this, ex);
        } catch (java.time.format.DateTimeParseException ex) {
            pesanKesalahan(this, new IllegalArgumentException("Periksa format tanggal YYYY-MM-DD dan waktu HH:mm."));
        }
    }

    private static void pesanKesalahan(Component parent, Throwable ex) {
        String pesan = ex.getMessage();
        if (ex instanceof SQLException) {
            SQLException e = (SQLException) ex;
            if (e.getErrorCode() == 1146) pesan = "Tabel surveilans HAIs belum tersedia. Jalankan migrasi HAIs pada database SIMRS.";
            else pesan = "Data HAIs tidak dapat diproses (kode database " + e.getErrorCode() + "). Periksa koneksi dan pemasangan modul.";
        }
        JOptionPane.showMessageDialog(parent, pesan, "Data HAIs", JOptionPane.WARNING_MESSAGE);
    }

    private static LocalDate tanggal(JTextField field) { return LocalDate.parse(field.getText().strip()); }

    private static LocalDateTime opsionalWaktu(JTextField field) {
        return field.getText().isBlank() ? null : LocalDateTime.parse(field.getText().strip(), INPUT_WAKTU);
    }

    private static void isiRuang(JComboBox<Ruang> combo, List<Ruang> ruang, String kode, boolean kosong) {
        combo.removeAllItems();
        if (kosong || ruang.size() != 1) combo.addItem(null);
        for (Ruang r : ruang) {
            combo.addItem(r);
            if (Objects.equals(r.kode, kode) || (kode == null && ruang.size() == 1)) combo.setSelectedItem(r);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T pilihan(JComboBox<T> combo) { return (T) combo.getSelectedItem(); }

    private static String ya(boolean b) { return b ? "Ya" : "Tidak"; }
    private static String nilai(Object v) { return v == null ? "" : v.toString(); }

    private static JButton tombol(String teks) { return new JButton(teks); }

    private static JTextArea area(String teks, int baris) {
        JTextArea area = new JTextArea(teks, baris, 38);
        area.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return area;
    }

    private static JTable tabel(String... judul) {
        DefaultTableModel model = new DefaultTableModel(judul, 0) {
            private static final long serialVersionUID = 1L;
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable t = new JTable(model);
        t.setAutoCreateRowSorter(true);
        t.setRowHeight(24);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.getTableHeader().setReorderingAllowed(false);
        return t;
    }

    private static DefaultTableModel model(JTable t) { return (DefaultTableModel) t.getModel(); }
    private static JPanel bingkai() { return new JPanel(new BorderLayout(8, 8)); }
    private static JPanel formulir() { return new JPanel(new GridBagLayout()); }

    private static JPanel baris(int arah, Component... komponen) {
        JPanel p = new JPanel(new FlowLayout(arah, 6, 2));
        for (Component c : komponen) p.add(c);
        return p;
    }

    private static void kolom(JPanel p, int y, String label, Component c) {
        tambah(p, 0, y, new JLabel(label), 1);
        tambah(p, 1, y, c, 1);
    }

    private static void tambah(JPanel p, int x, int y, Component c, int lebar) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = x;
        g.gridy = y;
        g.gridwidth = lebar;
        g.insets = new Insets(3, 5, 3, 5);
        g.anchor = GridBagConstraints.WEST;
        g.fill = x == 0 ? GridBagConstraints.NONE : GridBagConstraints.HORIZONTAL;
        g.weightx = x == 0 ? 0 : 1;
        p.add(c, g);
    }
}
