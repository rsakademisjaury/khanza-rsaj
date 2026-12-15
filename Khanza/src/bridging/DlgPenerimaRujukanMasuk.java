package bridging;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

final class DlgPenerimaRujukanMasuk extends JDialog {
    private static final long serialVersionUID = 1L;
    private final BooleanSupplier admin;
    private final Runnable setelahSimpan;
    private final List<PenerimaNotifikasiRujukanMasuk.Akun> akun = new ArrayList<>();
    private final DefaultTableModel model = new DefaultTableModel(new String[]{"ID Login", "Jenis Akun", "Izin Inbox", "Terima Notifikasi"}, 0) {
        private static final long serialVersionUID = 1L;
        @Override public boolean isCellEditable(int row, int column) { return false; }
        @Override public Class<?> getColumnClass(int column) { return column >= 2 ? Boolean.class : String.class; }
    };
    private final JTable tabel = new JTable(model);
    private final TableRowSorter<DefaultTableModel> sortir = new TableRowSorter<>(model);
    private final JButton ubah = new JButton("Aktifkan Notifikasi");
    private final JButton muatUlang = new JButton("Perbarui");
    private final JLabel status = new JLabel(" ");
    private boolean sibuk;

    DlgPenerimaRujukanMasuk(Window owner, BooleanSupplier admin, Runnable setelahSimpan) {
        super(owner, "Penerima Notifikasi Rujukan Masuk", Dialog.ModalityType.DOCUMENT_MODAL);
        this.admin = admin;
        this.setelahSimpan = setelahSimpan;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        JTextField cari = new JTextField();
        JLabel labelCari = new JLabel("Cari akun");
        labelCari.setLabelFor(cari);
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.add(labelCari, BorderLayout.WEST);
        header.add(cari, BorderLayout.CENTER);
        header.add(muatUlang, BorderLayout.EAST);
        panel.add(header, BorderLayout.NORTH);

        tabel.setRowHeight(27);
        tabel.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        tabel.setRowSorter(sortir);
        tabel.getSelectionModel().addListSelectionListener(e -> aturTombol());
        panel.add(new JScrollPane(tabel), BorderLayout.CENTER);
        cari.getDocument().addDocumentListener(new DocumentListener() {
            private void filter() {
                sortir.setRowFilter(RowFilter.regexFilter("(?iu)" + Pattern.quote(cari.getText()), 0, 1));
            }
            @Override public void insertUpdate(DocumentEvent e) { filter(); }
            @Override public void removeUpdate(DocumentEvent e) { filter(); }
            @Override public void changedUpdate(DocumentEvent e) { filter(); }
        });

        JButton tutup = new JButton("Tutup");
        tutup.addActionListener(e -> dispose());
        ubah.addActionListener(e -> {
            PenerimaNotifikasiRujukanMasuk.Akun pilihan = terpilih();
            if (pilihan != null) muat(pilihan);
        });
        muatUlang.addActionListener(e -> muat(null));
        JPanel tombol = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        tombol.add(ubah);
        tombol.add(tutup);
        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.add(status, BorderLayout.NORTH);
        footer.add(tombol, BorderLayout.SOUTH);
        panel.add(footer, BorderLayout.SOUTH);
        setContentPane(panel);
        setPreferredSize(new Dimension(625, 450));
        pack();
        setLocationRelativeTo(owner);
        muat(null);
    }

    private PenerimaNotifikasiRujukanMasuk.Akun terpilih() {
        int baris = tabel.getSelectedRow();
        return baris < 0 ? null : akun.get(tabel.convertRowIndexToModel(baris));
    }

    private void aturTombol() {
        PenerimaNotifikasiRujukanMasuk.Akun pilihan = terpilih();
        ubah.setText(pilihan != null && pilihan.aktif ? "Nonaktifkan Notifikasi" : "Aktifkan Notifikasi");
        ubah.setEnabled(!sibuk && pilihan != null && (pilihan.izinInbox || pilihan.aktif) && admin.getAsBoolean());
        muatUlang.setEnabled(!sibuk && admin.getAsBoolean());
    }

    private void muat(PenerimaNotifikasiRujukanMasuk.Akun pilihan) {
        if (sibuk || !admin.getAsBoolean()) return;
        sibuk = true;
        aturTombol();
        status.setForeground(Color.DARK_GRAY);
        status.setText(pilihan == null ? "Memuat daftar akun..." : "Menyimpan pengaturan...");
        new SwingWorker<List<PenerimaNotifikasiRujukanMasuk.Akun>, Void>() {
            private boolean penyimpananSelesai;
            @Override protected List<PenerimaNotifikasiRujukanMasuk.Akun> doInBackground() throws SQLException {
                if (pilihan != null) {
                    PenerimaNotifikasiRujukanMasuk.simpan(pilihan, !pilihan.aktif);
                    penyimpananSelesai = true;
                }
                return PenerimaNotifikasiRujukanMasuk.daftar();
            }
            @Override protected void done() {
                try {
                    List<PenerimaNotifikasiRujukanMasuk.Akun> hasil = get();
                    if (!isDisplayable()) return;
                    tabel.clearSelection();
                    model.setRowCount(0);
                    akun.clear();
                    for (PenerimaNotifikasiRujukanMasuk.Akun baris : hasil) {
                        akun.add(baris);
                        model.addRow(new Object[]{baris.login, baris.jenis, baris.izinInbox, baris.aktif});
                    }
                    boolean sesuai = pilihan != null && hasil.stream().anyMatch(baris ->
                            baris.jenis.equals(pilihan.jenis) && baris.login.equals(pilihan.login)
                            && baris.aktif != pilihan.aktif);
                    status.setText(pilihan == null ? akun.size() + " akun"
                            : sesuai ? "Pengaturan tersimpan."
                            : "Status belum berubah. Periksa apakah akun dan izin Inbox masih tersedia.");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    if (!isDisplayable()) return;
                    status.setForeground(new Color(163, 47, 54));
                    Throwable sebab = ex.getCause();
                    status.setText(sebab instanceof SQLException && PenerimaNotifikasiRujukanMasuk.tabelBelumAda((SQLException) sebab)
                            ? "Jalankan migrasi rsaj_akun_notifikasi_rujukan_masuk.sql terlebih dahulu."
                            : penyimpananSelesai ? "Daftar gagal dimuat ulang. Perbarui untuk memeriksa status."
                            : "Pengaturan penerima tidak dapat diakses. Periksa database.");
                } finally {
                    if (penyimpananSelesai && admin.getAsBoolean()) setelahSimpan.run();
                    sibuk = false;
                    if (isDisplayable()) aturTombol();
                }
            }
        }.execute();
    }
}
