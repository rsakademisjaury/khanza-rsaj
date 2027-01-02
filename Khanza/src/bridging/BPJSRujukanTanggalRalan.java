package bridging;

import static bridging.BPJSRujukanTampilanRalan.*;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.KeyEvent;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import javax.swing.*;

/** Kalender dan editor tanggal khusus form Rujukan Rawat Jalan. */
final class BPJSRujukanTanggalRalan extends JPanel {
    private static final Locale INDONESIA = Locale.forLanguageTag("id-ID");
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter BULAN = DateTimeFormatter.ofPattern("MMMM uuuu", INDONESIA);
    private static final String[] HARI = {"Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min"};

    private final JTextField editor = new JTextField();
    private final JButton panah = new JButton(ikon(Ikon.TURUN, Color.decode("#475569"), 14));
    private final JPopupMenu popup = new JPopupMenu();
    private LocalDate tanggal;

    BPJSRujukanTanggalRalan() {
        super(new BorderLayout());
        setBackground(Color.WHITE);
        BPJSRujukanInput.bingkai(this, 1, 1, 1, 4);
        inputRalan(editor, 38);
        panah.setPreferredSize(new Dimension(20, 20));
        panah.setBorderPainted(false);
        panah.setContentAreaFilled(false);
        panah.setToolTipText("Buka kalender");
        panah.getAccessibleContext().setAccessibleName("Buka kalender");
        panah.addActionListener(e -> bukaKalender());
        add(editor, BorderLayout.CENTER);
        add(panah, BorderLayout.EAST);
        setTanggal(LocalDate.now(ZoneId.of("Asia/Makassar")));
        editor.addActionListener(e -> {
            if (!commit()) java.awt.Toolkit.getDefaultToolkit().beep();
        });
        editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, KeyEvent.ALT_DOWN_MASK), "kalender");
        editor.getActionMap().put("kalender", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { bukaKalender(); }
        });
    }

    LocalDate tanggal() { return tanggal; }

    void setTanggal(LocalDate nilai) {
        LocalDate lama = tanggal;
        tanggal = nilai;
        editor.setText(tanggal.format(FORMAT));
        firePropertyChange("date", lama, tanggal);
    }

    boolean commit() {
        try {
            LocalDate nilai = LocalDate.parse(editor.getText().trim(), FORMAT);
            if (nilai.getYear() < 1 || nilai.getYear() > 9999) return false;
            setTanggal(nilai);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    void fokusTanggal() { editor.requestFocusInWindow(); }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        editor.setEnabled(enabled);
        panah.setEnabled(enabled);
        if (!enabled) popup.setVisible(false);
    }

    private void bukaKalender() {
        if (!isEnabled() || !isShowing()) return;
        if (popup.isVisible()) {
            popup.setVisible(false);
            return;
        }
        commit();
        tampilkanBulan(YearMonth.from(tanggal));
        popup.show(this, 0, getHeight());
    }

    private void tampilkanBulan(YearMonth bulan) {
        JButton sebelumnya = tombol("", Ikon.KIRI, false, true, 30);
        JButton berikutnya = tombol("", Ikon.KANAN, false, true, 30);
        sebelumnya.getAccessibleContext().setAccessibleName("Bulan sebelumnya");
        berikutnya.getAccessibleContext().setAccessibleName("Bulan berikutnya");
        sebelumnya.setEnabled(bulan.getYear() > 1 || bulan.getMonthValue() > 1);
        berikutnya.setEnabled(bulan.getYear() < 9999 || bulan.getMonthValue() < 12);
        sebelumnya.addActionListener(e -> tampilkanBulan(bulan.minusMonths(1)));
        berikutnya.addActionListener(e -> tampilkanBulan(bulan.plusMonths(1)));
        JLabel judul = label(bulan.format(BULAN), 13, true, INK);
        judul.setHorizontalAlignment(SwingConstants.CENTER);
        JPanel navigasi = bening(new BorderLayout());
        navigasi.add(sebelumnya, BorderLayout.WEST);
        navigasi.add(judul, BorderLayout.CENTER);
        navigasi.add(berikutnya, BorderLayout.EAST);
        JPanel hari = bening(new GridLayout(7, 7, 2, 2));
        for (String nama : HARI) {
            JLabel labelHari = label(nama, 11, true, MUTED);
            labelHari.setHorizontalAlignment(SwingConstants.CENTER);
            hari.add(labelHari);
        }
        int awal = bulan.atDay(1).getDayOfWeek().getValue() - 1;
        for (int sel = 0; sel < 42; sel++) {
            int hariBulan = sel - awal + 1;
            if (hariBulan < 1 || hariBulan > bulan.lengthOfMonth()) {
                hari.add(new JLabel());
                continue;
            }
            LocalDate dipilih = bulan.atDay(hariBulan);
            JButton angka = tombol(Integer.toString(hariBulan), null, dipilih.equals(tanggal), true, 28);
            angka.setBorder(BorderFactory.createEmptyBorder(1, 4, 1, 4));
            angka.getAccessibleContext().setAccessibleName(dipilih.format(FORMAT));
            angka.addActionListener(e -> {
                setTanggal(dipilih);
                popup.setVisible(false);
                fokusTanggal();
            });
            hari.add(angka);
        }
        JPanel isi = new JPanel(new BorderLayout(0, 5));
        isi.setBackground(Color.WHITE);
        isi.setBorder(BorderFactory.createEmptyBorder(5, 6, 6, 6));
        isi.add(navigasi, BorderLayout.NORTH);
        isi.add(hari, BorderLayout.CENTER);
        popup.removeAll();
        popup.add(isi);
        popup.pack();
    }
}
