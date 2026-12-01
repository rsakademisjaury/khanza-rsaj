package widget;

import fungsi.KoreksiSoap;
import fungsi.KoreksiSoap.Entri;
import fungsi.KoreksiSoap.Kolom;
import fungsi.KoreksiSoap.Layanan;
import fungsi.KoreksiSoap.Riwayat;
import fungsi.KoreksiSoap.VersiPenanda;
import fungsi.akses;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.JTextComponent;
import javax.swing.text.View;

import static fungsi.KoreksiSoap.Kolom.*;

/** Penanda pada editor SOAP dan pembuka riwayat untuk baris yang dipilih. */
public final class PenandaKoreksiSoap {
    private static final Color BIRU = new Color(23, 94, 174);
    private static final String PETUNJUK = "Klik bagian bertanda untuk melihat riwayat koreksi";
    private static final Kolom[] KOLOM_AWAL = {
        SUHU, TENSI, NADI, RESPIRASI, TINGGI, BERAT, SPO2, GCS, KESADARAN, KELUHAN, PEMERIKSAAN, ALERGI
    };
    private static final Kolom[] AKHIR_RALAN = {LINGKAR_PERUT, RTL, PENILAIAN, INSTRUKSI, EVALUASI, PETUGAS};
    private static final Kolom[] AKHIR_RANAP = {PENILAIAN, RTL, INSTRUKSI, EVALUASI, PETUGAS};

    private final Component induk;
    private final JTable tabel;
    private final Layanan layanan;
    private final Map<Kolom, Editor> editor = new EnumMap<>(Kolom.class);
    private SwingWorker<Map<Kolom, List<Rentang>>, Void> pemuatan;
    private SwingWorker<List<Riwayat>, Void> pembacaan;

    public PenandaKoreksiSoap(Component induk, JTable tabel, Layanan layanan,
            Map<Kolom, JTextComponent> masukan) {
        this.induk = induk;
        this.tabel = tabel;
        this.layanan = layanan;
        masukan.forEach((kolom, komponen) -> editor.put(kolom, new Editor(kolom, komponen)));
        tabel.getSelectionModel().addListSelectionListener(e -> bersihkan());

        JPopupMenu menu = tabel.getComponentPopupMenu();
        if (menu == null) {
            menu = new JPopupMenu();
            tabel.setComponentPopupMenu(menu);
        } else {
            menu.addSeparator();
        }
        JMenuItem item = new JMenuItem("Riwayat koreksi SOAP");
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
        editor.forEach((kolom, bagian) -> masukan.put(kolom, bagian.komponen.getText()));
        masukan.put(NO_RAWAT, noRawat);
        masukan.put(TANGGAL, tanggal);
        masukan.put(JAM, jam);
        masukan.put(KESADARAN, kesadaran);
        if (petugas != null) masukan.put(PETUGAS, petugas);

        if (!KoreksiSoap.adaPerubahan(sebelum, masukan)) {
            JOptionPane.showMessageDialog(induk, "Belum ada perubahan pada entri SOAP.");
            return false;
        }
        String akun = akses.getkode();
        String ip = akses.getalamatip();
        String alasan = DialogRiwayatKoreksiSoap.mintaAlasan(induk);
        if (alasan == null || !masihDipilih(entri, akun)) return false;
        try {
            KoreksiSoap.simpan(entri, sebelum, masukan, akun, ip, alasan);
            return true;
        } catch (KoreksiSoap.CatatanBerubah e) {
            JOptionPane.showMessageDialog(induk, e.getMessage(), "Koreksi SOAP", JOptionPane.WARNING_MESSAGE);
        } catch (SQLException | IllegalArgumentException e) {
            catatKesalahan("menyimpan", e);
            JOptionPane.showMessageDialog(induk, "Koreksi SOAP gagal disimpan. Periksa nilai, koneksi database, "
                    + "dan pemasangan tabel riwayat.", "Koreksi SOAP", JOptionPane.ERROR_MESSAGE);
        }
        return false;
    }

    public void tampilkan() {
        bersihkan();
        int baris = tabel.getSelectedRow();
        if (baris < 0) return;

        Entri entri = entri(baris);
        String akun = akses.getkode();
        Map<Kolom, String> terlihat = new EnumMap<>(Kolom.class);
        editor.forEach((kolom, bagian) -> terlihat.put(kolom, bagian.komponen.getText()));
        pemuatan = new SwingWorker<>() {
            @Override
            protected Map<Kolom, List<Rentang>> doInBackground() throws SQLException {
                Map<Kolom, List<Rentang>> hasil = new EnumMap<>(Kolom.class);
                for (Map.Entry<Kolom, VersiPenanda> item : KoreksiSoap.bacaPenanda(entri).entrySet()) {
                    Kolom kolom = item.getKey();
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

    private void bersihkan() {
        if (pemuatan != null) pemuatan.cancel(true);
        if (pembacaan != null) pembacaan.cancel(true);
        editor.values().forEach(Editor::hapus);
    }

    private void bukaRiwayat(Kolom kolom) {
        int baris = tabel.getSelectedRow();
        if (baris < 0 || (pembacaan != null && !pembacaan.isDone())) return;
        Entri entri = entri(baris);
        String akun = akses.getkode();
        pembacaan = new SwingWorker<>() {
            @Override
            protected List<Riwayat> doInBackground() throws SQLException {
                return KoreksiSoap.bacaRiwayat(entri, kolom);
            }

            @Override
            protected void done() {
                if (this != pembacaan || !masihDipilih(entri, akun)) return;
                try {
                    DialogRiwayatKoreksiSoap.buka(induk, get());
                } catch (CancellationException ignored) {
                    // Pengguna sudah memilih entri lain.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    catatKesalahan("membaca riwayat", e.getCause());
                    JOptionPane.showMessageDialog(induk, "Riwayat koreksi belum bisa dibuka.",
                            "Koreksi SOAP", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        pembacaan.execute();
    }

    private boolean masihDipilih(Entri entri, String akun) {
        int baris = tabel.getSelectedRow();
        return baris >= 0 && entri.equals(entri(baris)) && Objects.equals(akun, akses.getkode())
                && tabel.isShowing();
    }

    private Entri entri(int baris) {
        return new Entri(layanan, nilaiTabel(baris, 1), nilaiTabel(baris, 4), nilaiTabel(baris, 5));
    }

    private void salinTabel(Map<Kolom, String> hasil, int baris, int mulai, Kolom[] daftar) {
        for (int i = 0; i < daftar.length; i++) hasil.put(daftar[i], nilaiTabel(baris, mulai + i));
    }

    private String nilaiTabel(int baris, int kolom) {
        Object nilai = tabel.getValueAt(baris, kolom);
        return nilai == null ? null : nilai.toString();
    }

    private static String teks(String nilai) {
        return nilai == null ? "" : nilai;
    }

    private static void catatKesalahan(String aksi, Throwable e) {
        String rincian = e instanceof SQLException ? ((SQLException) e).getSQLState() : e.getClass().getSimpleName();
        System.err.println("Koreksi SOAP gagal " + aksi + " (" + rincian + ")");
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
        for (PerbandinganTeksKoreksi.Potongan bagian : PerbandinganTeksKoreksi.bandingkan(dulu, sekarang)) {
            if (bagian.jenis == PerbandinganTeksKoreksi.Jenis.DITAMBAH && !bagian.teks.isBlank()) {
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

        private Editor(Kolom kolom, JTextComponent komponen) {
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
}
