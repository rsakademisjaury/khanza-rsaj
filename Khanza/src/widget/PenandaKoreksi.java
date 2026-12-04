package widget;

import fungsi.KoreksiRme.Riwayat;
import fungsi.KoreksiRme.Soap.Entri;
import fungsi.KoreksiRme.Soap.Kolom;
import fungsi.KoreksiRme.Soap.Layanan;
import fungsi.KoreksiRme.VersiPenanda;
import fungsi.KoreksiRme;
import fungsi.WarnaTable;
import fungsi.akses;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import javax.swing.Icon;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.TableColumn;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.JTextComponent;
import javax.swing.text.View;
import widget.DialogRiwayatKoreksi.PerbandinganTeks;

import static fungsi.KoreksiRme.Soap.Kolom.*;

/** Penanda pada input yang sudah ada dan pemuat dialog riwayat bagi catatan terpilih. */
public final class PenandaKoreksi<E, K> {
    private static final Color BIRU = new Color(23, 94, 174);
    private static final String PETUNJUK = "Klik bagian bertanda untuk melihat riwayat koreksi";
    private static final String PETUNJUK_DAFTAR = "Catatan ini pernah dikoreksi";
    private static final Icon IKON_KOREKSI = new IkonKoreksi();

    @FunctionalInterface
    public interface Pemuatan<E, K> {
        Map<K, VersiPenanda> baca(E entri) throws SQLException;
    }

    @FunctionalInterface
    public interface Pembacaan<E, K> {
        List<Riwayat> baca(E entri, K kolom) throws SQLException;
    }

    @FunctionalInterface
    public interface PemuatanDaftar<E> {
        Set<E> baca(List<E> daftarEntri) throws SQLException;
    }

    private final Component induk;
    private final JTable tabel;
    private final Supplier<E> entriTerpilih;
    private final Pemuatan<E, K> bacaPenanda;
    private final Pembacaan<E, K> bacaRiwayat;
    private final Map<K, Editor> editor = new HashMap<>();
    private SwingWorker<Map<K, List<Rentang>>, Void> pemuatan;
    private SwingWorker<List<Riwayat>, Void> pembacaan;

    public PenandaKoreksi(Component induk, JTable tabel, String namaMenu, Supplier<E> entriTerpilih,
            Map<K, JTextComponent> masukan, Pemuatan<E, K> bacaPenanda, Pembacaan<E, K> bacaRiwayat) {
        this.induk = induk;
        this.tabel = tabel;
        this.entriTerpilih = entriTerpilih;
        this.bacaPenanda = bacaPenanda;
        this.bacaRiwayat = bacaRiwayat;
        masukan.forEach((kolom, komponen) -> editor.put(kolom, new Editor(kolom, komponen)));
        tabel.getSelectionModel().addListSelectionListener(e -> bersihkan());

        JPopupMenu menu = tabel.getComponentPopupMenu();
        if (menu == null) {
            menu = new JPopupMenu();
            tabel.setComponentPopupMenu(menu);
        } else {
            menu.addSeparator();
        }
        JMenuItem item = new JMenuItem(namaMenu);
        item.addActionListener(e -> bukaRiwayat(null));
        menu.add(item);
        tabel.addMouseListener(new MouseAdapter() {
            private void pilihBarisMenu(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int baris = tabel.rowAtPoint(e.getPoint());
                item.setEnabled(baris >= 0 && baris == tabel.getSelectedRow());
            }

            @Override public void mousePressed(MouseEvent e) { pilihBarisMenu(e); }
            @Override public void mouseReleased(MouseEvent e) { pilihBarisMenu(e); }
        });
    }

    /** Pasang ikon riwayat pada kolom identitas tanpa mengubah nilai tabel. */
    public void pasangPenandaDaftar(int indeksKolomModel, IntFunction<E> entriDariBarisModel,
            PemuatanDaftar<E> pemuat) {
        int kolomTampilan = tabel.convertColumnIndexToView(indeksKolomModel);
        TableColumn kolom = tabel.getColumnModel().getColumn(kolomTampilan);
        kolom.setPreferredWidth(kolom.getPreferredWidth() + IKON_KOREKSI.getIconWidth() + 6);
        kolom.setCellRenderer(new PenandaDaftar(entriDariBarisModel, pemuat));
    }

    private final class PenandaDaftar extends WarnaTable {
        private static final long serialVersionUID = 1L;
        private final IntFunction<E> entriDariBarisModel;
        private final PemuatanDaftar<E> pemuat;
        private final Timer tunda;
        private Set<E> terkoreksi = Set.of();
        private SwingWorker<Set<E>, Void> pemuatanDaftar;

        PenandaDaftar(IntFunction<E> entriDariBarisModel, PemuatanDaftar<E> pemuat) {
            this.entriDariBarisModel = entriDariBarisModel;
            this.pemuat = pemuat;
            setHorizontalTextPosition(SwingConstants.LEFT);
            setIconTextGap(5);

            tunda = new Timer(120, e -> muatDaftar());
            tunda.setRepeats(false);
            tabel.getModel().addTableModelListener(e -> jadwalkan());
            tabel.addHierarchyListener(e -> {
                if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) jadwalkan();
            });
            jadwalkan();
        }

        private void jadwalkan() {
            if (pemuatanDaftar != null) {
                pemuatanDaftar.cancel(true);
                pemuatanDaftar = null;
            }
            if (tabel.isShowing()) {
                tunda.restart();
            } else {
                tunda.stop();
                terkoreksi = Set.of();
            }
        }

        private void muatDaftar() {
            List<E> daftar = new ArrayList<>();
            for (int i = 0; i < tabel.getModel().getRowCount(); i++) {
                E entri = entriDariBarisModel.apply(i);
                if (entri != null) daftar.add(entri);
            }
            if (daftar.isEmpty()) {
                terkoreksi = Set.of();
                tabel.repaint();
                return;
            }

            String akun = akses.getkode();
            pemuatanDaftar = new SwingWorker<>() {
                @Override
                protected Set<E> doInBackground() throws SQLException {
                    return pemuat.baca(daftar);
                }

                @Override
                protected void done() {
                    if (this != pemuatanDaftar || !Objects.equals(akun, akses.getkode()) || !tabel.isShowing()) return;
                    try {
                        terkoreksi = get();
                    } catch (CancellationException ignored) {
                        return;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch (ExecutionException e) {
                        terkoreksi = Set.of();
                        catatKesalahan("memuat penanda daftar", e.getCause());
                    }
                    tabel.repaint();
                }
            };
            pemuatanDaftar.execute();
        }

        @Override
        public Component getTableCellRendererComponent(JTable tabel, Object nilai, boolean dipilih,
                boolean fokus, int baris, int kolom) {
            super.getTableCellRendererComponent(tabel, nilai, dipilih, fokus, baris, kolom);
            E entri = entriDariBarisModel.apply(tabel.convertRowIndexToModel(baris));
            boolean adaRiwayat = entri != null && terkoreksi.contains(entri);
            setIcon(adaRiwayat ? IKON_KOREKSI : null);
            setToolTipText(adaRiwayat ? PETUNJUK_DAFTAR : null);
            return this;
        }
    }

    private static final class IkonKoreksi implements Icon {
        @Override public int getIconWidth() { return 14; }
        @Override public int getIconHeight() { return 14; }

        @Override
        public void paintIcon(Component komponen, Graphics grafik, int x, int y) {
            Graphics2D g = (Graphics2D) grafik.create();
            try {
                g.translate(x, y);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(226, 239, 253));
                g.fillOval(0, 0, 14, 14);
                g.setColor(BIRU);
                g.setStroke(new BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawPolygon(new int[]{4, 4, 9, 11, 6}, new int[]{10, 8, 3, 5, 10}, 5);
                g.drawLine(8, 4, 10, 6);
            } finally {
                g.dispose();
            }
        }
    }

    public void tampilkan() {
        bersihkan();
        E entri = entriTerpilih.get();
        if (entri == null) return;
        String akun = akses.getkode();
        Map<K, String> terlihat = new HashMap<>();
        editor.forEach((kolom, bagian) -> terlihat.put(kolom, bagian.komponen.getText()));
        pemuatan = new SwingWorker<>() {
            @Override
            protected Map<K, List<Rentang>> doInBackground() throws SQLException {
                Map<K, List<Rentang>> hasil = new HashMap<>();
                for (Map.Entry<K, VersiPenanda> item : bacaPenanda.baca(entri).entrySet()) {
                    K kolom = item.getKey();
                    VersiPenanda versi = item.getValue();
                    String sekarang = terlihat.get(kolom);
                    if (sekarang != null && sekarang.equals(teks(versi.terkini))) {
                        Map<Integer, Rentang> rentang = new TreeMap<>();
                        tandai(teks(versi.awal), sekarang).forEach(r -> rentang.put(r.mulai, r));
                        if (!Objects.equals(versi.awal, versi.sebelumnya)) {
                            tandai(teks(versi.sebelumnya), sekarang).forEach(r -> rentang.put(r.mulai, r));
                        }
                        hasil.put(kolom, new ArrayList<>(rentang.values()));
                    }
                }
                return hasil;
            }

            @Override
            protected void done() {
                if (this != pemuatan || !masihDipilih(entri, akun)) return;
                try {
                    get().forEach((kolom, rentang) -> {
                        Editor bagian = editor.get(kolom);
                        if (terlihat.get(kolom).equals(bagian.komponen.getText())) bagian.pasang(rentang);
                    });
                } catch (CancellationException ignored) {
                    // Pengguna sudah memilih entri lain.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    catatKesalahan("memuat penanda", e.getCause());
                }
            }
        };
        pemuatan.execute();
    }

    public void bersihkan() {
        if (pemuatan != null) pemuatan.cancel(true);
        if (pembacaan != null) pembacaan.cancel(true);
        editor.values().forEach(Editor::hapus);
    }

    private void bukaRiwayat(K kolom) {
        E entri = entriTerpilih.get();
        if (entri == null || (pembacaan != null && !pembacaan.isDone())) return;
        String akun = akses.getkode();
        pembacaan = new SwingWorker<>() {
            @Override
            protected List<Riwayat> doInBackground() throws SQLException {
                return bacaRiwayat.baca(entri, kolom);
            }

            @Override
            protected void done() {
                if (this != pembacaan || !masihDipilih(entri, akun)) return;
                try {
                    DialogRiwayatKoreksi.buka(induk, get());
                } catch (CancellationException ignored) {
                    // Pengguna sudah memilih entri lain.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    catatKesalahan("membaca riwayat", e.getCause());
                    JOptionPane.showMessageDialog(induk, "Riwayat koreksi belum bisa dibuka.",
                            "Koreksi RME", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        pembacaan.execute();
    }

    private boolean masihDipilih(E entri, String akun) {
        return entri.equals(entriTerpilih.get()) && Objects.equals(akun, akses.getkode()) && induk.isShowing();
    }

    private static String teks(String nilai) {
        return nilai == null ? "" : nilai;
    }

    private static void catatKesalahan(String aksi, Throwable e) {
        String rincian = e instanceof SQLException ? ((SQLException) e).getSQLState() : e.getClass().getSimpleName();
        System.err.println("Koreksi gagal " + aksi + " (" + rincian + ")");
    }

    private static class Rentang {
        final int mulai;
        final int akhir;

        Rentang(int mulai, int akhir) {
            this.mulai = mulai;
            this.akhir = akhir;
        }
    }

    private static List<Rentang> tandai(String dulu, String sekarang) {
        List<Rentang> hasil = new ArrayList<>();
        for (PerbandinganTeks.Potongan bagian : PerbandinganTeks.bandingkan(dulu, sekarang)) {
            if (bagian.jenis == PerbandinganTeks.Jenis.DITAMBAH && !bagian.teks.isBlank()) {
                hasil.add(new Rentang(bagian.mulai, bagian.mulai + bagian.teks.length()));
            }
        }
        return hasil;
    }

    private final class Editor {
        private final JTextComponent komponen;
        private final String petunjukAwal;
        private final List<Object> penanda = new ArrayList<>();
        private List<Rentang> rentang = List.of();

        private Editor(K kolom, JTextComponent komponen) {
            this.komponen = komponen;
            petunjukAwal = komponen.getToolTipText();
            komponen.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getButton() != MouseEvent.BUTTON1 || e.getClickCount() != 1) return;
                    int posisi = komponen.viewToModel2D(e.getPoint());
                    if (rentang.stream().anyMatch(r -> posisi >= r.mulai && posisi < r.akhir)) bukaRiwayat(kolom);
                }
            });
            komponen.addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    if (rentang.isEmpty()) return;
                    int posisi = komponen.viewToModel2D(e.getPoint());
                    boolean ditunjuk = rentang.stream().anyMatch(r -> posisi >= r.mulai && posisi < r.akhir);
                    komponen.setToolTipText(ditunjuk ? PETUNJUK : petunjukAwal);
                }
            });
            komponen.getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent e) { hapus(); }
                @Override public void removeUpdate(DocumentEvent e) { hapus(); }
                @Override public void changedUpdate(DocumentEvent e) { hapus(); }
            });
        }

        private void pasang(List<Rentang> baru) {
            hapus();
            if (komponen.getHighlighter() == null) return;
            for (Rentang r : baru) {
                try {
                    penanda.add(komponen.getHighlighter().addHighlight(r.mulai, r.akhir, GARIS_BAWAH));
                } catch (BadLocationException e) {
                    hapus();
                    return;
                }
            }
            rentang = baru;
        }

        private void hapus() {
            penanda.forEach(p -> komponen.getHighlighter().removeHighlight(p));
            penanda.clear();
            rentang = List.of();
            if (PETUNJUK.equals(komponen.getToolTipText())) komponen.setToolTipText(petunjukAwal);
        }
    }

    private static final DefaultHighlighter.DefaultHighlightPainter GARIS_BAWAH =
            new DefaultHighlighter.DefaultHighlightPainter(new Color(226, 239, 253)) {
                @Override
                public Shape paintLayer(Graphics g, int mulai, int akhir, Shape bentuk,
                        JTextComponent editor, View view) {
                    Shape hasil = super.paintLayer(g, mulai, akhir, bentuk, editor, view);
                    if (hasil != null) {
                        Rectangle kotak = hasil.getBounds();
                        Color sebelum = g.getColor();
                        g.setColor(BIRU);
                        int y = kotak.y + kotak.height - 2;
                        g.drawLine(kotak.x, y, kotak.x + kotak.width - 1, y);
                        g.setColor(sebelum);
                    }
                    return hasil;
                }
            };

    /** Pemetaan daftar dan dialog yang dapat dipakai oleh form klinis. */
    public static final class Klinis {
        private final Component induk;
        private final JTable tabel;
        private final int kolomKunci;
        private final String judul;
        private final KoreksiRme.JenisKlinis jenis;
        private final PenandaKoreksi<String, String> penanda;

        public Klinis(Component induk, JTable tabel, int kolomKunci, int kolomNoRawat,
                KoreksiRme.JenisKlinis jenis, String judul, Map<String, JTextComponent> editor) {
            this.induk = induk;
            this.tabel = tabel;
            this.kolomKunci = kolomKunci;
            this.jenis = jenis;
            this.judul = judul;
            penanda = new PenandaKoreksi<>(induk, tabel, "Riwayat koreksi " + judul, this::kunci, editor,
                    id -> KoreksiRme.bacaPenanda(jenis.tabel, id),
                    (id, kolom) -> KoreksiRme.bacaRiwayat(jenis.tabel, id, kolom));
            penanda.pasangPenandaDaftar(kolomNoRawat,
                    baris -> Objects.toString(tabel.getModel().getValueAt(baris, kolomKunci), null),
                    daftar -> KoreksiRme.bacaDaftarTerkoreksi(jenis.tabel, daftar));
        }

        public String kunci() {
            String kunci = nilaiTabel(kolomKunci);
            return kunci.isEmpty() ? null : kunci;
        }

        public String nilaiTabel(int indeks) {
            int baris = tabel.getSelectedRow();
            return baris < 0 ? "" : Objects.toString(
                    tabel.getModel().getValueAt(tabel.convertRowIndexToModel(baris), indeks), "");
        }

        public KoreksiRme.IsianKlinis isian(String kolom, int indeks, JTextComponent editor) {
            return isian(kolom, indeks, editor instanceof javax.swing.JTextArea, editor.getText());
        }

        public KoreksiRme.IsianKlinis isian(String kolom, int indeks, boolean narasi, String teks) {
            return new KoreksiRme.IsianKlinis(kolom, tabel.getModel().getColumnName(indeks), narasi,
                    nilaiTabel(indeks), teks);
        }

        public boolean simpan(String id, List<KoreksiRme.IsianKlinis> isian, boolean bolehUbahPermintaanTerjawab) {
            return koreksi(induk, id, KoreksiRme.adaPerubahanKlinis(isian),
                    (akun, ip, alasan) -> KoreksiRme.simpanKlinis(jenis, id, isian, akun, ip, alasan,
                            bolehUbahPermintaanTerjawab));
        }

        public boolean simpanJawaban(Component indukDialog, String id, String tanggal, String diagnosa,
                String uraian) {
            if (id.isBlank() || !id.equals(kunci())) {
                JOptionPane.showMessageDialog(indukDialog, "Pilih kembali permintaan yang akan dijawab.");
                return false;
            }
            boolean sudahAda = !nilaiTabel(16).isBlank();
            List<KoreksiRme.IsianKlinis> isian = List.of(
                    isian("tanggal", 16, false, tanggal),
                    isian("diagnosa_kerja", 17, true, diagnosa),
                    isian("uraian_jawaban", 18, true, uraian));
            if (sudahAda) {
                return koreksi(indukDialog, id, KoreksiRme.adaPerubahanKlinis(isian),
                        (akun, ip, alasan) -> KoreksiRme.simpanJawabanKonsultasi(id, true, isian, akun, ip, alasan));
            }
            try {
                return KoreksiRme.simpanJawabanKonsultasi(id, false, isian, akses.getkode(), akses.getalamatip(), null);
            } catch (KoreksiRme.CatatanBerubah e) {
                JOptionPane.showMessageDialog(indukDialog, e.getMessage());
            } catch (SQLException e) {
                catatKesalahan("menyimpan jawaban konsultasi", e);
                JOptionPane.showMessageDialog(indukDialog, "Jawaban konsultasi gagal disimpan. Periksa data dan koneksi.");
            }
            return false;
        }

        @FunctionalInterface
        public interface SimpanKoreksi {
            boolean jalankan(String akun, String ip, String alasan) throws SQLException;
        }

        public boolean koreksi(Component indukDialog, String id, boolean berubah, SimpanKoreksi tindakan) {
            if (id == null || !Objects.equals(id, kunci())) return false;
            if (!berubah) {
                JOptionPane.showMessageDialog(indukDialog, "Belum ada perubahan pada catatan.");
                return false;
            }
            String akun = akses.getkode();
            String alasan = DialogRiwayatKoreksi.mintaAlasan(indukDialog, judul);
            if (alasan == null || !Objects.equals(id, kunci()) || !Objects.equals(akun, akses.getkode())) {
                return false;
            }
            try {
                boolean tersimpan = tindakan.jalankan(akun, akses.getalamatip(), alasan);
                return tersimpan;
            } catch (KoreksiRme.CatatanBerubah e) {
                JOptionPane.showMessageDialog(indukDialog, e.getMessage(), "Koreksi " + judul, JOptionPane.WARNING_MESSAGE);
            } catch (SQLException | IllegalArgumentException e) {
                catatKesalahan("menyimpan " + judul, e);
                JOptionPane.showMessageDialog(indukDialog, "Koreksi gagal disimpan. Periksa isian dan tabel riwayat.",
                        "Koreksi " + judul, JOptionPane.ERROR_MESSAGE);
            }
            return false;
        }

        public void tampilkan() {
            penanda.tampilkan();
        }
    }

    /** Pemetaan input dan penyimpanan SOAP untuk penanda koreksi bersama. */
    public static final class Soap {
        private static final Kolom[] KOLOM_AWAL = {
            SUHU, TENSI, NADI, RESPIRASI, TINGGI, BERAT, SPO2, GCS, KESADARAN, KELUHAN, PEMERIKSAAN, ALERGI
        };
        private static final Kolom[] AKHIR_RALAN = {LINGKAR_PERUT, RTL, PENILAIAN, INSTRUKSI, EVALUASI, PETUGAS};
        private static final Kolom[] AKHIR_RANAP = {PENILAIAN, RTL, INSTRUKSI, EVALUASI, PETUGAS};

        private final Component induk;
        private final JTable tabel;
        private final Layanan layanan;
        private final Map<Kolom, JTextComponent> editor;
        private final PenandaKoreksi<Entri, Kolom> penanda;

        public Soap(Component induk, JTable tabel, Layanan layanan,
                Map<Kolom, JTextComponent> masukan) {
            this.induk = induk;
            this.tabel = tabel;
            this.layanan = layanan;
            this.editor = Map.copyOf(masukan);
            this.penanda = new PenandaKoreksi<>(induk, tabel, "Riwayat koreksi SOAP", this::entriTerpilih,
                    editor, KoreksiRme.Soap::bacaPenanda, KoreksiRme.Soap::bacaRiwayat);
            this.penanda.pasangPenandaDaftar(1, this::entriDariBarisModel,
                    daftar -> KoreksiRme.Soap.bacaDaftarTerkoreksi(layanan, daftar));
        }

        public boolean simpan(String noRawat, String tanggal, String jam, String kesadaran, String petugas) {
            int baris = tabel.getSelectedRow();
            if (baris < 0) return false;

            Entri entri = entri(baris);
            Map<Kolom, String> sebelum = new EnumMap<>(Kolom.class);
            sebelum.put(NO_RAWAT, entri.noRawat);
            sebelum.put(TANGGAL, entri.tanggal);
            sebelum.put(JAM, entri.jam);
            salinTabel(sebelum, baris, 6, KOLOM_AWAL);
            salinTabel(sebelum, baris, 18, layanan == Layanan.RALAN ? AKHIR_RALAN : AKHIR_RANAP);

            Map<Kolom, String> masukan = new EnumMap<>(Kolom.class);
            editor.forEach((kolom, bagian) -> masukan.put(kolom, bagian.getText()));
            masukan.put(NO_RAWAT, noRawat);
            masukan.put(TANGGAL, tanggal);
            masukan.put(JAM, jam);
            masukan.put(KESADARAN, kesadaran);
            if (petugas != null) masukan.put(PETUGAS, petugas);

            if (!KoreksiRme.Soap.adaPerubahan(sebelum, masukan)) {
                JOptionPane.showMessageDialog(induk, "Belum ada perubahan pada entri SOAP.");
                return false;
            }
            String akun = akses.getkode();
            String ip = akses.getalamatip();
            String alasan = DialogRiwayatKoreksi.mintaAlasan(induk, "SOAP");
            if (alasan == null || !masihDipilih(entri, akun)) return false;
            try {
                KoreksiRme.Soap.simpan(entri, sebelum, masukan, akun, ip, alasan);
                return true;
            } catch (KoreksiRme.CatatanBerubah e) {
                JOptionPane.showMessageDialog(induk, e.getMessage(), "Koreksi SOAP", JOptionPane.WARNING_MESSAGE);
            } catch (SQLException | IllegalArgumentException e) {
                catatKesalahan("menyimpan", e);
                JOptionPane.showMessageDialog(induk, "Koreksi SOAP gagal disimpan. Periksa nilai, koneksi database, "
                        + "dan pemasangan tabel riwayat.", "Koreksi SOAP", JOptionPane.ERROR_MESSAGE);
            }
            return false;
        }

        public void tampilkan() {
            penanda.tampilkan();
        }

        private Entri entriTerpilih() {
            int baris = tabel.getSelectedRow();
            return baris < 0 ? null : entri(baris);
        }

        private boolean masihDipilih(Entri entri, String akun) {
            int baris = tabel.getSelectedRow();
            return baris >= 0 && entri.equals(entri(baris)) && Objects.equals(akun, akses.getkode())
                    && tabel.isShowing();
        }

        private Entri entri(int baris) {
            return entriDariBarisModel(tabel.convertRowIndexToModel(baris));
        }

        private Entri entriDariBarisModel(int baris) {
            return new Entri(layanan, nilaiModel(baris, 1), nilaiModel(baris, 4), nilaiModel(baris, 5));
        }

        private String nilaiModel(int baris, int kolom) {
            return Objects.toString(tabel.getModel().getValueAt(baris, kolom), null);
        }

        private void salinTabel(Map<Kolom, String> hasil, int baris, int mulai, Kolom[] daftar) {
            for (int i = 0; i < daftar.length; i++) hasil.put(daftar[i], nilaiTabel(baris, mulai + i));
        }

        private String nilaiTabel(int baris, int kolom) {
            Object nilai = tabel.getValueAt(baris, kolom);
            return nilai == null ? null : nilai.toString();
        }

        private static void catatKesalahan(String aksi, Throwable e) {
            String rincian = e instanceof SQLException ? ((SQLException) e).getSQLState() : e.getClass().getSimpleName();
            System.err.println("Koreksi SOAP gagal " + aksi + " (" + rincian + ")");
        }

    }
}
