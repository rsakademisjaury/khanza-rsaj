package bridging;

import fungsi.akses;
import fungsi.koneksiDB;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Window;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Objects;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.TableModel;

public final class MenuRujukanElkhanza {
    private static final String KELUAR = "Rujukan Keluar Berbasis Kompetensi (Elkhanza)";
    private static final String BALIK = "Rujuk Balik Satu Sehat (Elkhanza)";

    private MenuRujukanElkhanza() { }

    public static void pasangMenuPasien(Component parent, JComponent menu, JMenuItem gaya,
            Supplier<String> ambilNoRawat, String jenis, boolean rujukBalik) {
        boolean terpasang = false;
        Component[] isi = menu instanceof javax.swing.JMenu
                ? ((javax.swing.JMenu) menu).getMenuComponents() : menu.getComponents();
        for (Component komponen : isi) {
            if (komponen instanceof JMenuItem && KELUAR.equals(((JMenuItem) komponen).getText())) {
                terpasang = true;
                break;
            }
        }
        if (terpasang) return;
        tambahItem(menu, gaya, KELUAR, () -> dariKunjungan(parent, ambilNoRawat.get(), jenis));
        if (rujukBalik) tambahItem(menu, gaya, BALIK, () -> balik(parent, ambilNoRawat.get(), jenis));
    }

    private static void tambahItem(JComponent menu, JMenuItem gaya, String teks, Runnable aksi) {
        JMenuItem item = new JMenuItem(teks);
        if (gaya != null) {
            item.setIcon(gaya.getIcon());
            item.setFont(gaya.getFont());
        }
        item.addActionListener(e -> aksi.run());
        menu.add(item);
    }

    public static String rawatTerpilih(JTable tabel, int kolomModel) {
        if (tabel.getSelectedRow() < 0) return "";
        return Objects.toString(tabel.getModel().getValueAt(
                tabel.convertRowIndexToModel(tabel.getSelectedRow()), kolomModel), "").trim();
    }

    public static String rawatInap(JTable tabel) {
        if (tabel.getSelectedRow() < 0) return "";
        TableModel model = tabel.getModel();
        int baris = tabel.convertRowIndexToModel(tabel.getSelectedRow());
        String rawat = Objects.toString(model.getValueAt(baris, 0), "").trim();
        if (!rawat.isEmpty()) return rawat;
        String rm = Objects.toString(model.getValueAt(baris, 1), "").trim();
        String induk = "";
        for (int i = baris - 1; i >= 0 && induk.isEmpty(); i--) {
            induk = Objects.toString(model.getValueAt(i, 0), "").trim();
        }
        if (induk.isEmpty() || rm.isEmpty()) return "";
        try (Connection db = koneksiDB.condbTransaksi();
             PreparedStatement query = db.prepareStatement(
                     "select distinct g.no_rawat2 from ranap_gabung g join reg_periksa r "
                     + "on r.no_rawat=g.no_rawat2 where g.no_rawat=? and r.no_rkm_medis=? limit 2")) {
            query.setString(1, induk);
            query.setString(2, rm);
            try (ResultSet rows = query.executeQuery()) {
                if (!rows.next()) return "";
                String bayi = rows.getString(1);
                return rows.next() ? "" : bayi;
            }
        } catch (Exception ex) {
            return "";
        }
    }

    public static void dariSEP(Component parent, String noSep) {
        if (!bolehKeluar(parent) || !tabelSiap(parent)) return;
        try (Connection db = koneksiDB.condbTransaksi();
             PreparedStatement cek = db.prepareStatement("select 1 from bridging_sep b "
                     + "join reg_periksa r on r.no_rawat=b.no_rawat where b.no_sep=? and b.jnspelayanan='2' "
                     + "and b.kdpolitujuan<>'IGD' and r.stts<>'Batal'")) {
            cek.setString(1, noSep);
            try (ResultSet data = cek.executeQuery()) {
                if (!data.next()) {
                    JOptionPane.showMessageDialog(parent, "Pilih SEP rawat jalan aktif untuk membuat rujukan BPJS Elkhanza.");
                    return;
                }
            }
            BPJSRujukanKompetensi form = new BPJSRujukanKompetensi(null, false);
            form.isCek();
            form.setNoSEP(noSep);
            tampil(parent, form);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(parent, "Data SEP rawat jalan belum dapat dimuat.");
        }
    }

    private static void dariKunjungan(Component parent, String noRawat, String jenis) {
        if (!bolehKeluar(parent) || !adaKunjungan(parent, noRawat) || !tabelSiap(parent)) return;
        if ("Ralan".equals(jenis)) {
            try (Connection db = koneksiDB.condbTransaksi();
                 PreparedStatement cek = db.prepareStatement("select no_sep from bridging_sep "
                         + "where no_rawat=? and jnspelayanan='2' and kdpolitujuan<>'IGD' order by tglsep desc limit 2")) {
                cek.setString(1, noRawat);
                String sep;
                try (ResultSet data = cek.executeQuery()) {
                    sep = data.next() ? data.getString(1) : "";
                    if (data.next()) {
                        JOptionPane.showMessageDialog(parent, "Kunjungan memiliki beberapa SEP. Pilih SEP dari Data Bridging SEP.");
                        return;
                    }
                }
                if (sep.isEmpty()) {
                    JOptionPane.showMessageDialog(parent, "SEP rawat jalan belum tersedia untuk kunjungan ini.");
                    return;
                }
                BPJSRujukanKompetensi form = new BPJSRujukanKompetensi(null, false);
                form.isCek();
                form.setNoSEP(sep);
                tampil(parent, form);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(parent, "Data SEP rawat jalan belum dapat dimuat.");
            }
        } else {
            SatuSehatRujukanKeluar form = new SatuSehatRujukanKeluar(null, false);
            form.isCek();
            form.setNoRm(noRawat, jenis);
            tampil(parent, form);
        }
    }

    private static void balik(Component parent, String noRawat, String jenis) {
        if (!bolehKeluar(parent) || !adaKunjungan(parent, noRawat) || !tabelSiap(parent)) return;
        SatuSehatRujukBalik form = new SatuSehatRujukBalik(null, false);
        form.isCek();
        form.setNoRm(noRawat, jenis);
        tampil(parent, form);
    }

    private static boolean bolehKeluar(Component parent) {
        if (akses.getsisrute_rujukan_keluar()) return true;
        JOptionPane.showMessageDialog(parent, "Akun ini belum memiliki hak rujukan keluar.");
        return false;
    }

    private static boolean adaKunjungan(Component parent, String noRawat) {
        if (noRawat != null && !noRawat.trim().isEmpty()) return true;
        JOptionPane.showMessageDialog(parent, "Pilih baris kunjungan pasien terlebih dahulu.");
        return false;
    }

    private static boolean tabelSiap(Component parent) {
        try (Connection db = koneksiDB.condbTransaksi();
             PreparedStatement cek = db.prepareStatement("select id from elkhanza_log_api where 1=0")) {
            cek.executeQuery().close();
            return true;
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(parent, "Tabel rujukan Elkhanza belum tersedia. Hubungi pengelola SIMRS.");
            return false;
        }
    }

    public static boolean bolehMonitoring() {
        return akses.getjml1() >= 1;
    }

    public static boolean bolehBukaMenu(int halaman) {
        if (halaman == 2) return akses.getsisrute_rujukan_masuk();
        if (halaman == 4) return bolehMonitoring();
        return akses.getsisrute_rujukan_keluar();
    }

    public static widget.ButtonBig[] tombolMenu(Component parent, widget.ButtonBig gaya) {
        String[] judul = {"Rujukan Berbasis Kompetensi (Elkhanza)", "Rujukan IGD & Ranap Satu Sehat (Elkhanza)",
            "Rujukan Masuk Satu Sehat (Elkhanza)", BALIK, "Monitoring API BPJS & Satu Sehat (Elkhanza)"};
        widget.ButtonBig[] tombol = new widget.ButtonBig[judul.length];
        for (int i = 0; i < judul.length; i++) {
            final int halaman = i;
            tombol[i] = new widget.ButtonBig();
            tombol[i].setText(judul[i]);
            tombol[i].setIcon(gaya.getIcon());
            tombol[i].setPreferredSize(new Dimension(Math.max(gaya.getPreferredSize().width, 236),
                    gaya.getPreferredSize().height));
            tombol[i].addActionListener(e -> bukaData(parent, halaman));
        }
        return tombol;
    }

    private static void bukaData(Component parent, int halaman) {
        if (!bolehBukaMenu(halaman) || !tabelSiap(parent)) return;
        switch (halaman) {
            case 0:
                BPJSRujukanKompetensi bpjs = new BPJSRujukanKompetensi(null, false);
                bpjs.isCek();
                tampil(parent, bpjs);
                bpjs.tutupInput();
                break;
            case 1:
                SatuSehatRujukanKeluar keluar = new SatuSehatRujukanKeluar(null, false);
                keluar.isCek();
                tampil(parent, keluar);
                keluar.tutupInput();
                break;
            case 2:
                SatuSehatRujukanMasukElkhanza masuk = new SatuSehatRujukanMasukElkhanza(null, false);
                masuk.isCek();
                tampil(parent, masuk);
                break;
            case 3:
                SatuSehatRujukBalik balik = new SatuSehatRujukBalik(null, false);
                balik.isCek();
                tampil(parent, balik);
                balik.tutupInput();
                break;
            case 4:
                BridgingMonitoringAPI monitor = new BridgingMonitoringAPI(null, false);
                monitor.isCek();
                tampil(parent, monitor);
                monitor.tutupInput();
                break;
            default:
                break;
        }
    }

    private static void tampil(Component parent, JDialog form) {
        Window window = parent instanceof Window ? (Window) parent : SwingUtilities.getWindowAncestor(parent);
        Dimension ukuran = window == null ? parent.getSize() : window.getSize();
        form.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        form.setTitle(form.getTitle().isEmpty() ? "Rujukan Elkhanza" : form.getTitle() + " (Elkhanza)");
        form.setSize(Math.max(680, ukuran.width - 35), Math.max(480, ukuran.height - 55));
        form.setLocationRelativeTo(parent);
        form.setVisible(true);
    }
}
