package bridging;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;

final class BPJSRujukanTanggal extends JPanel {
    private static final DateTimeFormatter TANGGAL = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter BULAN = DateTimeFormatter.ofPattern("MMMM uuuu", Locale.forLanguageTag("id-ID"));
    private static final Color TEXT = new Color(30, 41, 59);
    private static final Color BLUE = new Color(30, 64, 175);
    private static final Color SELECTED = new Color(219, 234, 254);

    private final JTextField input = new JTextField();
    private final JButton panah = new JButton(new Panah(0));
    private LocalDate tanggal = LocalDate.now(ZoneId.of("Asia/Makassar"));
    private JPopupMenu kalender;

    BPJSRujukanTanggal() {
        super(new BorderLayout());
        setBackground(Color.WHITE);
        BPJSRujukanInput.bingkai(this, 1, 8, 1, 3);
        input.setOpaque(false);
        input.setBorder(BorderFactory.createEmptyBorder());
        input.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        input.setForeground(TEXT);
        input.setToolTipText("Ketik tanggal dalam format dd/MM/yyyy");
        input.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { repaint(); }
            @Override public void focusLost(FocusEvent event) { repaint(); }
        });
        input.addActionListener(e -> commit());
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, KeyEvent.ALT_DOWN_MASK), "kalender");
        input.getActionMap().put("kalender", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { bukaKalender(); }
        });

        panah.setPreferredSize(new Dimension(24, 24));
        panah.setBorder(BorderFactory.createEmptyBorder());
        panah.setContentAreaFilled(false);
        panah.setOpaque(false);
        panah.setToolTipText("Buka kalender");
        panah.getAccessibleContext().setAccessibleName("Buka kalender");
        panah.addActionListener(e -> bukaKalender());
        add(input, BorderLayout.CENTER);
        add(panah, BorderLayout.EAST);
        setDate(tanggal);
    }

    boolean commit() {
        try {
            LocalDate parsed = LocalDate.parse(input.getText().trim(), TANGGAL);
            if (parsed.getYear() < 1 || parsed.getYear() > 9999) return false;
            setDate(parsed);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    void setDate(LocalDate value) {
        tanggal = value;
        input.setText(TANGGAL.format(value));
    }

    String tanggalIso() {
        return tanggal.toString();
    }

    @Override public boolean requestFocusInWindow() {
        return input.requestFocusInWindow();
    }

    private void bukaKalender() {
        if (kalender != null && kalender.isVisible()) {
            kalender.setVisible(false);
            return;
        }
        commit();
        Kalender body = new Kalender(tanggal);
        kalender = new JPopupMenu();
        kalender.setBackground(Color.WHITE);
        BPJSRujukanInput.bingkai(kalender, 8, 8, 8, 8);
        kalender.add(body);
        kalender.show(this, 0, getHeight() + 4);
    }

    private final class Kalender extends JPanel {
        private final JLabel judulBulan = new JLabel("", SwingConstants.CENTER);
        private final JPanel hari = new JPanel(new GridLayout(7, 7, 2, 2));
        private YearMonth bulan;

        Kalender(LocalDate pilihan) {
            super(new BorderLayout(0, 6));
            setOpaque(false);
            setPreferredSize(new Dimension(251, 230));
            bulan = YearMonth.from(pilihan);
            JPanel judul = new JPanel(new BorderLayout());
            judul.setOpaque(false);
            judulBulan.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 13));
            judulBulan.setForeground(TEXT);
            judul.add(judulBulan, BorderLayout.CENTER);
            judul.add(tombolBulan(-1, "Bulan sebelumnya"), BorderLayout.WEST);
            judul.add(tombolBulan(1, "Bulan berikutnya"), BorderLayout.EAST);
            hari.setOpaque(false);
            add(judul, BorderLayout.NORTH);
            add(hari, BorderLayout.CENTER);
            isiHari();
        }

        private JButton tombolBulan(int langkah, String nama) {
            JButton button = new JButton(new Panah(langkah));
            button.setToolTipText(nama);
            button.getAccessibleContext().setAccessibleName(nama);
            button.setPreferredSize(new Dimension(29, 26));
            button.setContentAreaFilled(false);
            button.setBorder(BorderFactory.createEmptyBorder());
            button.addActionListener(e -> {
                YearMonth tujuan = bulan.plusMonths(langkah);
                if (tujuan.getYear() < 1 || tujuan.getYear() > 9999) return;
                bulan = tujuan;
                isiHari();
            });
            return button;
        }

        private void isiHari() {
            judulBulan.setText(bulan.format(BULAN));
            hari.removeAll();
            for (String nama : new String[]{"Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min"}) {
                JLabel header = new JLabel(nama, SwingConstants.CENTER);
                header.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
                header.setForeground(new Color(71, 85, 105));
                hari.add(header);
            }
            int awal = bulan.atDay(1).getDayOfWeek().getValue() - 1;
            for (int slot = 0; slot < 42; slot++) {
                int angka = slot - awal + 1;
                hari.add(angka < 1 || angka > bulan.lengthOfMonth() ? new JLabel() : tombolHari(bulan.atDay(angka)));
            }
            hari.revalidate();
            hari.repaint();
        }

        private JButton tombolHari(LocalDate nilai) {
            boolean terpilih = nilai.equals(tanggal);
            JButton button = new JButton(Integer.toString(nilai.getDayOfMonth())) {
                @Override protected void paintComponent(Graphics graphics) {
                    if (terpilih || getModel().isRollover() || hasFocus()) {
                        graphics.setColor(terpilih ? SELECTED : new Color(241, 245, 249));
                        graphics.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 7, 7);
                    }
                    super.paintComponent(graphics);
                }
            };
            button.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            button.setForeground(terpilih ? BLUE : TEXT);
            button.setContentAreaFilled(false);
            button.setRolloverEnabled(true);
            button.setOpaque(false);
            button.setBorder(BorderFactory.createEmptyBorder());
            button.getAccessibleContext().setAccessibleName(TANGGAL.format(nilai));
            button.addActionListener(e -> {
                setDate(nilai);
                kalender.setVisible(false);
                input.requestFocusInWindow();
            });
            return button;
        }
    }

    private static final class Panah implements Icon {
        private final int arah;

        Panah(int arah) { this.arah = arah; }

        @Override public int getIconWidth() { return 12; }
        @Override public int getIconHeight() { return 12; }

        @Override public void paintIcon(Component control, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(BLUE);
                g.translate(x + 6, y + 6);
                if (arah != 0) g.rotate(-arah * Math.PI / 2);
                g.drawLine(-4, -2, 0, 2);
                g.drawLine(0, 2, 4, -2);
            } finally {
                g.dispose();
            }
        }
    }
}
