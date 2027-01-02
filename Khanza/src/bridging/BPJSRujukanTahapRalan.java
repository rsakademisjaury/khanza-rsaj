package bridging;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.BasicStroke;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.function.IntConsumer;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;

/** Displays the same bound inputs in either stage or scroll mode. */
final class BPJSRujukanTahapRalan {
    static final int PASIEN = 0;
    static final int KLINIS = 1;
    static final int RUJUKAN = 2;
    static final int REVIEW = 3;
    private static final String[] NAMA_TAHAP = {"Pasien", "Data Klinis", "Rujukan", "Review"};
    private static final Color HIJAU = new Color(5, 119, 91);
    private static final Color ABU = new Color(71, 85, 105);

    final JPanel pembuka = new JPanel(new BorderLayout(12, 16));
    final JButton kembali = new JButton("Kembali");
    final JButton lanjut = new JButton();
    private final JPanel[] isi;
    private final JToggleButton[] langkah = new JToggleButton[NAMA_TAHAP.length];
    private final IntConsumer onChange;
    private final IntConsumer scrollTo;
    private int aktif;
    private boolean scroll;

    BPJSRujukanTahapRalan(JPanel[] isi, IntConsumer onChange, IntConsumer scrollTo) {
        this.isi = isi;
        this.onChange = onChange;
        this.scrollTo = scrollTo;
        pembuka.setOpaque(false);
        pembuka.add(header(), BorderLayout.NORTH);
        pembuka.add(stepper(), BorderLayout.CENTER);
        kembali.addActionListener(e -> tampil(aktif - 1, true));
        lanjut.addActionListener(e -> tampil(aktif + 1, true));
        tampil(PASIEN, false);
    }

    int aktif() { return aktif; }

    void tampil(int index, boolean gulir) {
        if (index < PASIEN || index > REVIEW) return;
        aktif = index;
        for (int i = PASIEN; i <= REVIEW; i++) {
            isi[i].setVisible(scroll || i == aktif);
            langkah[i].setSelected(i == aktif);
            langkah[i].setForeground(i <= aktif ? HIJAU : ABU);
        }
        kembali.setEnabled(aktif > PASIEN);
        lanjut.setVisible(aktif < REVIEW);
        if (aktif < REVIEW) lanjut.setText("Lanjut ke " + NAMA_TAHAP[aktif + 1]);
        onChange.accept(aktif);
        if (gulir) scrollTo.accept(scroll ? aktif : -1);
    }

    static JPanel stack(Component... cards) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        GridBagConstraints posisi = new GridBagConstraints();
        posisi.gridx = 0;
        posisi.weightx = 1;
        posisi.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < cards.length; i++) {
            posisi.gridy = i;
            posisi.insets = new Insets(0, 0, i == cards.length - 1 ? 0 : 10, 0);
            panel.add(cards[i], posisi);
        }
        return panel;
    }

    private JPanel header() {
        JLabel judul = new JLabel("Buat Rujukan Rawat Jalan");
        judul.setFont(new Font("Segoe UI", Font.BOLD, 24));
        judul.setForeground(new Color(15, 23, 42));
        JLabel subjudul = new JLabel("Integrasi BPJS VClaim dan SATUSEHAT");
        subjudul.setForeground(ABU);
        JPanel heading = stack(judul, subjudul);
        JPanel mode = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 4));
        mode.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        JToggleButton tab = new JToggleButton("Tabs", true);
        JToggleButton gulir = new JToggleButton("Scroll");
        group.add(tab);
        group.add(gulir);
        tab.addActionListener(e -> { scroll = false; tampil(aktif, true); });
        gulir.addActionListener(e -> { scroll = true; tampil(aktif, true); });
        mode.add(tab);
        mode.add(gulir);
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(heading, BorderLayout.CENTER);
        header.add(mode, BorderLayout.EAST);
        return header;
    }

    private JPanel stepper() {
        JPanel baris = new JPanel(new GridLayout(1, 4, 12, 0));
        baris.setBackground(Color.WHITE);
        baris.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240)),
                BorderFactory.createEmptyBorder(13, 14, 13, 14)));
        ButtonGroup group = new ButtonGroup();
        for (int i = PASIEN; i <= REVIEW; i++) {
            final int index = i;
            JToggleButton step = new JToggleButton(NAMA_TAHAP[i]);
            step.setFont(new Font("Segoe UI", Font.BOLD, 13));
            step.setIcon(new IkonTahap(i));
            step.setIconTextGap(7);
            step.setFocusPainted(true);
            step.setPreferredSize(new Dimension(90, 42));
            step.addActionListener(e -> tampil(index, true));
            langkah[i] = step;
            group.add(step);
            baris.add(step);
        }
        return baris;
    }

    void gulirKe(int index, JPanel[] panel) {
        SwingUtilities.invokeLater(() -> {
            if (index < 0) {
                pembuka.scrollRectToVisible(new Rectangle(0, 0, 1, 1));
            } else {
                panel[index].scrollRectToVisible(new Rectangle(0, 0, 1, 1));
            }
        });
    }
    private static final class IkonTahap implements Icon {
        private final int tahap;

        IkonTahap(int tahap) { this.tahap = tahap; }

        @Override public int getIconWidth() { return 24; }
        @Override public int getIconHeight() { return 24; }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D garis = (Graphics2D) g.create();
            try {
                garis.translate(x, y);
                garis.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean dipilih = ((JToggleButton) c).isSelected();
                garis.setColor(dipilih ? new Color(212, 247, 235) : new Color(241, 245, 249));
                garis.fillRoundRect(0, 0, 24, 24, 9, 9);
                garis.setColor(dipilih ? HIJAU : ABU);
                garis.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D jalur = new Path2D.Double();
                switch (tahap) {
                    case PASIEN:
                        garis.drawOval(10, 5, 5, 5);
                        garis.drawArc(7, 12, 11, 8, 0, 180);
                        break;
                    case KLINIS:
                        jalur.moveTo(12, 6); jalur.lineTo(12, 18);
                        jalur.moveTo(6, 12); jalur.lineTo(18, 12);
                        break;
                    case RUJUKAN:
                        jalur.moveTo(6, 7); jalur.lineTo(15, 7); jalur.lineTo(19, 12);
                        jalur.lineTo(19, 16); jalur.lineTo(6, 16); jalur.closePath();
                        garis.drawOval(7, 14, 4, 4);
                        garis.drawOval(14, 14, 4, 4);
                        break;
                    default:
                        jalur.moveTo(7, 12); jalur.lineTo(11, 16); jalur.lineTo(18, 8);
                        break;
                }
                garis.draw(jalur);
            } finally {
                garis.dispose();
            }
        }
    }

}
