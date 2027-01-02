package bridging;

import static bridging.BPJSRujukanTampilanRalan.*;
import java.awt.*;
import java.util.function.IntConsumer;
import javax.swing.*;

final class BPJSRujukanTahapRalan {
    static final int PASIEN = 0;
    static final int KLINIS = 1;
    static final int RUJUKAN = 2;
    static final int REVIEW = 3;
    private static final String[] NAMA = {"Pasien", "Data Klinis", "Rujukan", "Review"};
    private static final Ikon[] IKON = {Ikon.PASIEN, Ikon.KLINIS, Ikon.RUJUKAN, Ikon.REVIEW};
    final JButton kembali = tombol("Kembali", Ikon.KIRI, false, false, 38);
    final JButton lanjut = tombol("", Ikon.KANAN, true, false, 38);
    final JToggleButton tabs = new JToggleButton("Tabs", true);
    final JToggleButton gulir = new JToggleButton("Scroll");
    final JScrollPane viewport;
    private final JToggleButton[] langkah = new JToggleButton[NAMA.length];
    private final JComponent[] tahap;
    private final JPanel alur;
    private final IntConsumer onChange;
    private int aktif;
    private boolean scroll;

    BPJSRujukanTahapRalan(JComponent[] tahap, IntConsumer onChange) {
        this.tahap = tahap;
        this.onChange = onChange;
        gayaTombol(tabs, Ikon.TABS, false, true, 31);
        gayaTombol(gulir, Ikon.DOKUMEN, false, true, 31);
        tabs.addActionListener(e -> { scroll = false; tampil(aktif, true); });
        gulir.addActionListener(e -> { scroll = true; tampil(aktif, true); });
        lanjut.setHorizontalTextPosition(SwingConstants.LEFT);
        kembali.addActionListener(e -> tampil(aktif - 1, true));
        lanjut.addActionListener(e -> tampil(aktif + 1, true));
        alur = bening(new GridBagLayout());
        GridBagConstraints p = new GridBagConstraints();
        p.gridx = 0;
        p.weightx = 1;
        p.fill = GridBagConstraints.HORIZONTAL;
        p.insets = new Insets(0, 0, 24, 0);
        alur.add(kepala(), p);
        p.gridy = 1;
        alur.add(stepper(), p);
        for (int i = 0; i < tahap.length; i++) {
            p.gridy++;
            alur.add(tahap[i], p);
        }

        Shell content = new Shell(alur, 25, 0);
        content.setBackground(PAGE);
        content.setOpaque(true);
        viewport = new JScrollPane(content, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        viewport.setBorder(null);
        viewport.getViewport().setBackground(PAGE);
        scrollRalan(viewport);
        tampil(PASIEN, false);
    }

    JPanel bilahAtas() {
        JLabel mark = label("SIMRS RSAJJP", 13, true, INK);
        mark.setIcon(lencanaIkon(Ikon.RS, 30, PALE, BLUE));
        mark.setIconTextGap(9);
        JPanel brand = bening(new BorderLayout());
        brand.add(mark, BorderLayout.WEST);
        brand.add(alur(FlowLayout.RIGHT, 0, badge("BPJS VClaim  ·  SATUSEHAT", FIELD, MUTED)), BorderLayout.EAST);
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Color.WHITE);
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, LINE));
        bar.add(new Shell(brand, 12, 12), BorderLayout.CENTER);
        return bar;
    }

    JPanel kaki(JComponent monitoring, JPanel kiri, JPanel kanan) {
        JPanel baris = bening(new BorderLayout(12, 0));
        baris.add(kiri, BorderLayout.WEST);
        baris.add(kanan, BorderLayout.EAST);
        JPanel base = bening(new BorderLayout(0, 3));
        base.add(monitoring, BorderLayout.NORTH);
        base.add(baris, BorderLayout.CENTER);
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Color.WHITE);
        bar.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, LINE));
        bar.add(new Shell(base, 7, 9), BorderLayout.CENTER);
        return bar;
    }

    int aktif() { return aktif; }

    void tampil(int index, boolean pindah) {
        if (index < PASIEN || index > REVIEW) return;
        aktif = index;
        for (int i = PASIEN; i <= REVIEW; i++) {
            tahap[i].setVisible(scroll || i == aktif);
            langkah[i].setSelected(i == aktif);
            langkah[i].setForeground(i <= aktif ? DEEP : MUTED);
            langkah[i].setIcon(lencanaIkon(i < aktif ? Ikon.CEK : IKON[i], 39,
                    i == aktif ? BLUE : i < aktif ? PALE : FIELD, i == aktif ? Color.WHITE : BLUE));
        }
        kembali.setVisible(aktif > PASIEN);
        lanjut.setVisible(aktif < REVIEW);
        if (aktif < REVIEW) lanjut.setText("Lanjut ke " + NAMA[aktif + 1]);
        alur.revalidate();
        alur.repaint();
        onChange.accept(aktif);
        if (pindah) SwingUtilities.invokeLater(() -> {
            if (!scroll) viewport.getVerticalScrollBar().setValue(0);
            else sorot(tahap[aktif]);
        });
    }

    void sorot(JComponent bagian) {
        bagian.scrollRectToVisible(new Rectangle(0, 0, Math.max(1, bagian.getWidth()), 1));
    }

    private JPanel kepala() {
        JLabel title = label("Buat Rujukan Rawat Jalan", 34, true, INK);
        JLabel sub = label("Integrasi BPJS VClaim dan SATUSEHAT", 13, false, MUTED);
        JPanel heading = bening(new BorderLayout(12, 0));
        heading.add(susun(5, title, sub), BorderLayout.CENTER);
        JPanel mode = bening(new BorderLayout());
        mode.add(segmen(tabs, gulir), BorderLayout.SOUTH);
        heading.add(mode, BorderLayout.EAST);
        return heading;
    }

    private JPanel stepper() {
        JPanel track = kotak(Color.WHITE, LINE, 17, 0);
        JPanel steps = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D pen = halus(g);
                try {
                    for (int i = 0; i < langkah.length - 1; i++) {
                        JToggleButton kiri = langkah[i];
                        JToggleButton kanan = langkah[i + 1];
                        int x0 = kiri.getX() + kiri.getWidth()/2 + 55;
                        int x1 = kanan.getX() + kanan.getWidth()/2 - 55;
                        int y = kiri.getY() + 25;
                        if (x0 < x1) {
                            pen.setColor(i < aktif ? Color.decode("#adcce5") : LINE);
                            pen.drawLine(x0, y, x1, y);
                        }
                    }
                } finally {
                    pen.dispose();
                }
            }
        };
        steps.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.weightx = 1;
        ButtonGroup group = new ButtonGroup();
        for (int i = 0; i < NAMA.length; i++) {
            int index = i;
            JToggleButton e = new JToggleButton(NAMA[i]);
            gayaTombol(e, null, false, true, 66);
            e.putClientProperty("ralan.step", Boolean.TRUE);
            e.setVerticalTextPosition(SwingConstants.BOTTOM);
            e.setHorizontalTextPosition(SwingConstants.CENTER);
            e.setIconTextGap(5);
            e.setPreferredSize(new Dimension(91, 66));
            e.addActionListener(ev -> tampil(index, true));
            langkah[i] = e;
            group.add(e);
            steps.add(e, c);
        }
        JPanel center = new Shell(steps, 13, 13, 790);
        track.add(center, BorderLayout.CENTER);
        return track;
    }

    private static final class Shell extends JPanel implements Scrollable {
        private final JComponent content;
        private final int top;
        private final int bottom;
        private final int maxWidth;

        Shell(JComponent content, int top, int bottom) { this(content, top, bottom, 1160); }

        Shell(JComponent content, int top, int bottom, int maxWidth) {
            super(null);
            this.content = content;
            this.top = top;
            this.bottom = bottom;
            this.maxWidth = maxWidth;
            setOpaque(false);
            add(content);
        }

        @Override public Dimension getPreferredSize() {
            Dimension requested = content.getPreferredSize();
            return new Dimension(Math.min(maxWidth + 40, requested.width + 40), top + requested.height + bottom);
        }

        @Override public void doLayout() {
            int width = Math.max(0, Math.min(maxWidth, getWidth() - (getWidth() < 760 ? 28 : 70)));
            content.setBounds((getWidth() - width)/2, top, width, Math.max(0, getHeight() - top - bottom));
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(18, visible.height - 40);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
