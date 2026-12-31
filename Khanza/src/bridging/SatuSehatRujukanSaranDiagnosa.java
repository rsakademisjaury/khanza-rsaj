package bridging;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.HierarchyBoundsAdapter;
import java.awt.event.HierarchyEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.border.Border;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;

/** Daftar diagnosis untuk formulir rujukan IGD dan Rawat Inap. */
final class SatuSehatRujukanSaranDiagnosa {
    private final JTextField input;
    private final BPJSRujukanSaranDiagnosa.Pencarian referensi;
    private final BiConsumer<String, String> pilih;
    private final BooleanSupplier modeIgd;
    private final String namaReferensi;
    private final DefaultTableModel model;
    private final JTable tabel;
    private final JScrollPane daftar;
    private final JLabel pesan = new JLabel();
    private final Border bingkaiDaftar;
    private final Border bingkaiPesan;
    private final TableCellRenderer rendererTabel;
    private final TableCellRenderer rendererJudul;
    private final TableColumn kolomKode;
    private final int lebarKodeMinimum;
    private final Dimension jarakSel;
    private final boolean garisHorizontal, garisVertikal;
    private final Timer jeda = new Timer(220, e -> cari());
    private SwingWorker<List<String[]>, Void> pencarian;
    private JComponent isiPopup, terlihat;
    private String namaTerpilih = "";
    private boolean mengisi, gayaIgd;

    SatuSehatRujukanSaranDiagnosa(JTextField input, BPJSRujukanSaranDiagnosa.Pencarian referensi,
            BiConsumer<String, String> pilih, BooleanSupplier modeIgd) {
        this(input, referensi, pilih, modeIgd, false);
    }

    static SatuSehatRujukanSaranDiagnosa untukTindakan(JTextField input,
            BPJSRujukanSaranDiagnosa.Pencarian referensi, BiConsumer<String, String> pilih) {
        return new SatuSehatRujukanSaranDiagnosa(input, referensi, pilih, () -> true, true);
    }

    private SatuSehatRujukanSaranDiagnosa(JTextField input, BPJSRujukanSaranDiagnosa.Pencarian referensi,
            BiConsumer<String, String> pilih, BooleanSupplier modeIgd, boolean tindakan) {
        this.modeIgd = modeIgd;
        this.input = input;
        this.referensi = referensi;
        this.pilih = pilih;
        namaReferensi = tindakan ? "tindakan medis" : "diagnosis";
        String standar = tindakan ? "ICD-9" : "ICD-10";
        model = new DefaultTableModel(new String[]{"Kode " + standar, tindakan ? "Tindakan Medis" : "Nama Diagnosis"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        tabel = new JTable(model);
        daftar = new JScrollPane(tabel);
        kolomKode = tabel.getColumnModel().getColumn(0);
        lebarKodeMinimum = kolomKode.getMinWidth();
        jarakSel = tabel.getIntercellSpacing();
        garisHorizontal = tabel.getShowHorizontalLines();
        garisVertikal = tabel.getShowVerticalLines();
        jeda.setRepeats(false);
        input.setToolTipText("Ketik minimal dua karakter kode " + standar + " atau nama " + namaReferensi + ".");
        tabel.setName(tindakan ? "daftar_saran_tindakan" : "daftar_saran_diagnosa");
        tabel.setFont(input.getFont());
        tabel.setRowHeight(26);
        tabel.setFocusable(false);
        tabel.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabel.getTableHeader().setFocusable(false);
        tabel.getTableHeader().setReorderingAllowed(false);
        kolomKode.setMaxWidth(96);
        kolomKode.setPreferredWidth(96);
        daftar.setFocusable(false);
        daftar.getVerticalScrollBar().setFocusable(false);
        BPJSRujukanInput.bingkai(daftar, 2, 2, 2, 2);
        pesan.setName(tindakan ? "status_saran_tindakan" : "status_saran_diagnosa");
        pesan.setFont(input.getFont());
        pesan.setOpaque(true);
        pesan.setBackground(Color.WHITE);
        BPJSRujukanInput.bingkai(pesan, 5, 8, 5, 8);
        bingkaiDaftar = daftar.getBorder();
        bingkaiPesan = pesan.getBorder();
        rendererTabel = tabel.getDefaultRenderer(Object.class);
        rendererJudul = tabel.getTableHeader().getDefaultRenderer();

        input.getDocument().addDocumentListener(BPJSRujukanInput.onChange(() -> {
            if (!mengisi && input.isFocusOwner()) {
                pastikanInputTerlihat();
                jadwalkan();
            }
        }));
        input.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                pastikanInputTerlihat();
                jadwalkan();
            }
            @Override public void focusLost(FocusEvent e) { tutup(); }
        });
        input.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !input.isShowing()) tutup();
        });
        input.addHierarchyBoundsListener(new HierarchyBoundsAdapter() {
            @Override public void ancestorMoved(HierarchyEvent e) { tataUlang(); }
            @Override public void ancestorResized(HierarchyEvent e) { tataUlang(); }
        });
        input.addPropertyChangeListener("enabled", e -> {
            if (!input.isEnabled()) tutup();
        });
        input.addPropertyChangeListener("editable", e -> {
            if (!input.isEditable()) tutup();
        });
        tabel.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) pilihBaris(tabel.rowAtPoint(e.getPoint()));
            }
        });
        ikat(KeyEvent.VK_DOWN, "diagnosa-turun", () -> pindahPilihan(1));
        ikat(KeyEvent.VK_UP, "diagnosa-naik", () -> pindahPilihan(-1));
        ikat(KeyEvent.VK_ENTER, "diagnosa-pilih", () -> pilihBaris(tabel.getSelectedRow()));
        ikat(KeyEvent.VK_ESCAPE, "diagnosa-batal", this::batalkanInput);
    }

    boolean sedangDiketik() {
        return !input.getText().equals(namaTerpilih);
    }

    void batalkanInput() {
        tampilkanPilihan(namaTerpilih);
    }

    void tampilkanPilihan(String nama) {
        tutup();
        namaTerpilih = nama == null ? "" : nama;
        mengisi = true;
        try {
            input.setText(namaTerpilih);
        } finally {
            mengisi = false;
        }
    }

    void fokuskan() {
        gulirKeInput();
        input.requestFocusInWindow();
    }

    private void pastikanInputTerlihat() {
        if (input.isShowing() && input.getVisibleRect().isEmpty()) gulirKeInput();
    }

    private void gulirKeInput() {
        JViewport viewport = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, input);
        if (viewport == null || !(viewport.getView() instanceof JComponent)) return;
        JComponent isi = (JComponent) viewport.getView();
        Rectangle batas = SwingUtilities.convertRectangle(input,
                new Rectangle(0, 0, input.getWidth(), input.getHeight()), isi);
        isi.scrollRectToVisible(batas);
    }

    private boolean dapatMencari() {
        return input.isShowing() && input.isFocusOwner() && input.isEnabled() && input.isEditable()
                && sedangDiketik() && input.getText().trim().length() >= 2;
    }

    private void jadwalkan() {
        tutup();
        if (dapatMencari()) jeda.restart();
    }

    private void cari() {
        if (!dapatMencari()) return;
        String kata = input.getText().trim();
        tampilkanPesan("Mencari " + namaReferensi + "…");
        pencarian = new SwingWorker<List<String[]>, Void>() {
            @Override protected List<String[]> doInBackground() throws Exception {
                return referensi.cari(kata);
            }

            @Override protected void done() {
                if (pencarian != this || isCancelled()) return;
                pencarian = null;
                if (!dapatMencari() || !kata.equals(input.getText().trim())) return;
                try {
                    for (String[] hasil : get()) model.addRow(hasil);
                    if (model.getRowCount() == 0) {
                        tampilkanPesan("Tidak ada " + namaReferensi + " yang cocok.");
                    } else {
                        tabel.setRowSelectionInterval(0, 0);
                        tampilkanDaftar();
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    tampilkanPesan("Referensi " + namaReferensi + " tidak dapat dibaca.");
                }
            }
        };
        pencarian.execute();
    }

    private void tampilkanDaftar() {
        aturGayaPopup();
        if (gayaIgd) sesuaikanLebarKode();
        int kepala = tabel.getTableHeader().getPreferredSize().height + 6;
        int baris = tabel.getRowHeight();
        tampilkan(daftar, 320, kepala + Math.min(model.getRowCount(), 7) * baris, kepala + baris);
    }

    private void tampilkanPesan(String teks) {
        aturGayaPopup();
        pesan.setText(teks);
        Dimension ukuran = pesan.getPreferredSize();
        tampilkan(pesan, ukuran.width, ukuran.height, ukuran.height);
    }

    private void tataUlang() {
        if (isiPopup == daftar) tampilkanDaftar();
        else if (isiPopup == pesan) tampilkanPesan(pesan.getText());
    }

    private void tampilkan(JComponent isi, int lebar, int tinggi, int tinggiMinimum) {
        isiPopup = isi;
        JRootPane root = SwingUtilities.getRootPane(input);
        Rectangle potonganInput = input.getVisibleRect();
        if (root == null || potonganInput.isEmpty() || !input.isFocusOwner()) {
            sembunyikan();
            return;
        }

        JLayeredPane lapisan = root.getLayeredPane();
        Rectangle area = new Rectangle(lapisan.getSize());
        if (gayaIgd) {
            JViewport viewport = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, input);
            if (viewport != null) {
                area = area.intersection(SwingUtilities.convertRectangle(viewport, viewport.getVisibleRect(), lapisan));
            }
        }
        Rectangle posisi = SwingUtilities.convertRectangle(input, potonganInput, lapisan);
        int jarak = gayaIgd ? 2 : 0;
        int bawah = posisi.y + posisi.height + jarak;
        int atas = posisi.y - jarak;
        int ruangBawah = area.y + area.height - bawah;
        int ruangAtas = atas - area.y;
        int ruangNyaman = gayaIgd && isi == daftar
                ? Math.min(tinggi, tinggiMinimum + 2 * tabel.getRowHeight()) : tinggiMinimum;
        boolean diBawah = ruangBawah >= ruangNyaman || (gayaIgd && ruangBawah >= ruangAtas);
        int tinggiTampil = Math.min(tinggi, diBawah ? ruangBawah : ruangAtas);
        int lebarTampil = Math.min(area.width, Math.max(lebar, input.getWidth()));
        if (tinggiTampil < tinggiMinimum || lebarTampil <= 0) {
            sembunyikan();
            return;
        }

        int x = Math.max(area.x, Math.min(posisi.x, area.x + area.width - lebarTampil));
        int y = diBawah ? bawah : atas - tinggiTampil;
        Rectangle target = new Rectangle(x, y, lebarTampil, tinggiTampil);
        if (terlihat != isi || isi.getParent() != lapisan) {
            sembunyikan();
            isi.setBounds(target);
            lapisan.add(isi, JLayeredPane.POPUP_LAYER, 0);
        } else if (!target.equals(isi.getBounds())) {
            Rectangle bekas = isi.getBounds();
            isi.setBounds(target);
            lapisan.repaint(bekas);
        }
        terlihat = isi;
        isi.revalidate();
        lapisan.repaint(isi.getBounds());
    }

    private void aturGayaPopup() {
        boolean igd = modeIgd.getAsBoolean();
        if (gayaIgd == igd) return;
        gayaIgd = igd;
        tabel.setShowHorizontalLines(!igd && garisHorizontal);
        tabel.setShowVerticalLines(!igd && garisVertikal);
        tabel.setIntercellSpacing(igd ? new Dimension(0, 0) : jarakSel);
        tabel.setRowHeight(igd ? 29 : 26);
        tabel.setDefaultRenderer(Object.class, igd ? new BarisDiagnosis() : rendererTabel);
        tabel.getTableHeader().setDefaultRenderer(igd ? new JudulDiagnosis() : rendererJudul);
        Border garisPopup = BorderFactory.createLineBorder(new Color(199, 216, 230));
        daftar.setBorder(igd ? garisPopup : bingkaiDaftar);
        pesan.setBorder(igd ? BorderFactory.createCompoundBorder(garisPopup, bingkaiPesan) : bingkaiPesan);
        if (!igd) {
            kolomKode.setMinWidth(lebarKodeMinimum);
            kolomKode.setMaxWidth(96);
            kolomKode.setPreferredWidth(96);
        }
    }

    private void sesuaikanLebarKode() {
        FontMetrics judul = tabel.getFontMetrics(tabel.getFont().deriveFont(Font.BOLD));
        FontMetrics isi = tabel.getFontMetrics(tabel.getFont());
        int lebar = judul.stringWidth(model.getColumnName(0));
        for (int i = 0; i < model.getRowCount(); i++) {
            lebar = Math.max(lebar, isi.stringWidth(model.getValueAt(i, 0).toString()));
        }
        lebar += 24;
        kolomKode.setMaxWidth(lebar);
        kolomKode.setMinWidth(lebar);
        kolomKode.setPreferredWidth(lebar);
    }

    private static final class BarisDiagnosis extends DefaultTableCellRenderer {
        private static final Border PADDING = BorderFactory.createEmptyBorder(0, 10, 0, 10);

        @Override public Component getTableCellRendererComponent(JTable tabel, Object nilai,
                boolean dipilih, boolean fokus, int baris, int kolom) {
            super.getTableCellRendererComponent(tabel, nilai, dipilih, fokus, baris, kolom);
            setBorder(PADDING);
            setBackground(dipilih ? new Color(218, 236, 252) : baris % 2 == 0 ? Color.WHITE : new Color(246, 250, 253));
            setForeground(dipilih ? new Color(16, 73, 120) : new Color(35, 54, 72));
            return this;
        }
    }

    private static final class JudulDiagnosis extends DefaultTableCellRenderer {
        private static final Border PADDING = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(219, 230, 239)),
                BorderFactory.createEmptyBorder(5, 10, 5, 10));

        @Override public Component getTableCellRendererComponent(JTable tabel, Object nilai,
                boolean dipilih, boolean fokus, int baris, int kolom) {
            super.getTableCellRendererComponent(tabel, nilai, dipilih, fokus, baris, kolom);
            setFont(tabel.getFont().deriveFont(Font.BOLD));
            setBackground(new Color(237, 245, 251));
            setForeground(new Color(46, 70, 93));
            setBorder(PADDING);
            return this;
        }
    }

    private void pindahPilihan(int arah) {
        if (terlihat != daftar) return;
        int baris = Math.max(0, Math.min(model.getRowCount() - 1, tabel.getSelectedRow() + arah));
        tabel.setRowSelectionInterval(baris, baris);
        tabel.scrollRectToVisible(tabel.getCellRect(baris, 0, true));
    }

    private void pilihBaris(int baris) {
        if (terlihat == daftar && baris >= 0 && baris < model.getRowCount()) {
            pilih.accept(model.getValueAt(baris, 0).toString(), model.getValueAt(baris, 1).toString());
        }
    }

    private void ikat(int tombol, String aksi, Runnable jalankan) {
        KeyStroke key = KeyStroke.getKeyStroke(tombol, 0);
        Object aksiLama = input.getInputMap().get(key);
        input.getInputMap().put(key, aksi);
        input.getActionMap().put(aksi, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (terlihat == daftar || (tombol == KeyEvent.VK_ESCAPE && sedangDiketik())) {
                    jalankan.run();
                } else if (aksiLama != null && input.getActionMap().get(aksiLama) != null) {
                    input.getActionMap().get(aksiLama).actionPerformed(e);
                }
            }
        });
    }

    private void tutup() {
        jeda.stop();
        isiPopup = null;
        if (pencarian != null) {
            pencarian.cancel(true);
            pencarian = null;
        }
        sembunyikan();
        model.setRowCount(0);
    }

    private void sembunyikan() {
        if (terlihat == null) return;
        JComponent isi = terlihat;
        terlihat = null;
        if (isi.getParent() instanceof JLayeredPane) {
            JLayeredPane lapisan = (JLayeredPane) isi.getParent();
            Rectangle bekas = isi.getBounds();
            lapisan.remove(isi);
            lapisan.repaint(bekas);
        }
    }
}
