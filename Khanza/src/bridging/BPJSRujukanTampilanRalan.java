package bridging;

import java.awt.*;
import java.awt.geom.Path2D;
import java.util.Arrays;
import javax.swing.*;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicGraphicsUtils;
import javax.swing.plaf.basic.BasicScrollBarUI;

/** Local Swing styling for the RSAJJP outpatient referral form. */
final class BPJSRujukanTampilanRalan {
    static final Color PAGE = Color.decode("#f2f6fa");
    static final Color FIELD = Color.decode("#f5f8fb");
    static final Color LINE = Color.decode("#d9e4ef");
    static final Color INK = Color.decode("#16273b");
    static final Color MUTED = Color.decode("#526780");
    static final Color BLUE = Color.decode("#165d95");
    static final Color DEEP = Color.decode("#114a79");
    static final Color PALE = Color.decode("#e8f2fb");
    static final Color GREEN = Color.decode("#0b6654");
    static final Color GREEN_PALE = Color.decode("#e5f6ef");

    enum Ikon {
        PASIEN, KLINIS, RUJUKAN, REVIEW, LINK, RS, DOKUMEN, TABS, TABEL, DAFTAR,
        CEK, KIRI, KANAN, CARI, KODE, RIWAYAT, TUTUP, FILTER, TURUN, KIRIM, SALIN
    }

    private static final String FONT = pilihFont();

    private BPJSRujukanTampilanRalan() { }

    private static String pilihFont() {
        java.util.List<String> available = Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        if (available.contains("Segoe UI")) return "Segoe UI";
        return available.contains("Inter") ? "Inter" : Font.SANS_SERIF;
    }

    static Font font(int size, boolean bold) {
        return new Font(FONT, bold ? Font.BOLD : Font.PLAIN, size);
    }

    static JLabel label(String text, int size, boolean bold, Color color) {
        JLabel label = new JLabel(text);
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setFont(font(size, bold));
        label.setForeground(color);
        return label;
    }

    static JPanel bening(LayoutManager layout) {
        JPanel p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }

    static JPanel alur(int alignment, int gap, Component... controls) {
        JPanel p = bening(new FlowLayout(alignment, gap, 0));
        for (Component control : controls) p.add(control);
        return p;
    }

    static JPanel susun(int gap, Component... controls) {
        JPanel p = bening(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < controls.length; i++) {
            c.gridy = i;
            c.insets = new Insets(0, 0, i == controls.length - 1 ? 0 : gap, 0);
            p.add(controls[i], c);
        }
        return p;
    }

    static JPanel kisi(int columns, Component... controls) {
        JPanel p = bening(new GridLayout(0, columns, 17, 14));
        for (Component control : controls) p.add(control);
        return p;
    }

    static JPanel bidang(String title, JComponent input) {
        JLabel heading = label(title, 12, true, MUTED);
        heading.setLabelFor(input);
        JPanel row = bening(new BorderLayout(0, 6));
        row.add(heading, BorderLayout.NORTH);
        row.add(input, BorderLayout.CENTER);
        return row;
    }

    static void inputRalan(JComponent input, int height) {
        input.setFont(font(13, false));
        input.setForeground(INK);
        input.setPreferredSize(new Dimension(112, height));
        input.setMinimumSize(new Dimension(40, height));
    }

    static JTextField tampilanBaca(String value) {
        JTextField field = new JTextField(value);
        field.setEditable(false);
        field.setOpaque(false);
        inputRalan(field, 40);
        field.setBorder(BorderFactory.createEmptyBorder(0, 11, 0, 11));
        return field;
    }

    static JPanel kotakBaca(JTextField field) {
        JPanel wrap = kotak(FIELD, LINE, 10, 0);
        wrap.add(field, BorderLayout.CENTER);
        return wrap;
    }

    static JPanel kotak(Color fill, Color border, int radius, int pad) {
        JPanel p = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D pen = halus(g);
                try {
                    bundar(pen, 0, 0, getWidth(), getHeight(), radius, fill, border);
                } finally {
                    pen.dispose();
                }
            }
        };
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        return p;
    }

    static JPanel kartu(String title, String subtitle, Ikon icon, Component action, JComponent body) {
        JPanel panel = kotak(Color.WHITE, LINE, 17, 0);
        panel.setBorder(BorderFactory.createEmptyBorder(20, 23, 23, 23));
        panel.add(kepala(title, subtitle, icon, action), BorderLayout.NORTH);
        JPanel content = bening(new BorderLayout());
        content.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 0));
        content.add(body, BorderLayout.CENTER);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    static JPanel kepala(String title, String subtitle, Ikon icon, Component action) {
        JPanel head = bening(new BorderLayout(11, 0));
        JLabel tile = new JLabel(lencanaIkon(icon, 37, PALE, BLUE));
        head.add(tile, BorderLayout.WEST);
        JLabel heading = label(title, 16, true, INK);
        JPanel left = bening(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        left.add(subtitle.isEmpty() ? heading : susun(3, heading, label(subtitle, 12, false, MUTED)), c);
        head.add(left, BorderLayout.CENTER);
        if (action != null) head.add(alur(FlowLayout.RIGHT, 0, action), BorderLayout.EAST);
        return head;
    }

    static JPanel panelDalam(String title, Component action, Component body) {
        JPanel head = bening(new BorderLayout(8,0));
        head.add(label(title, 13, true, DEEP), BorderLayout.CENTER);
        if (action != null) head.add(action, BorderLayout.EAST);
        JPanel panel = kotak(FIELD, LINE, 13, 15);
        panel.add(susun(8, head, body), BorderLayout.NORTH);
        return panel;
    }

    static JPanel lipat(String title, JComponent body) {
        JToggleButton toggle = new JToggleButton(title, false);
        gayaTombol(toggle, Ikon.TURUN, false, true, 31);
        toggle.setHorizontalAlignment(SwingConstants.LEFT);
        body.setVisible(false);
        toggle.addActionListener(e -> body.setVisible(toggle.isSelected()));
        JPanel p = bening(new BorderLayout(0, 8));
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE),
                BorderFactory.createEmptyBorder(7, 0, 0, 0)));
        p.add(toggle, BorderLayout.NORTH);
        p.add(body, BorderLayout.CENTER);
        return p;
    }

    static JLabel badge(String text, Color fill, Color ink) {
        JLabel badge = new JLabel(text) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D pen = halus(g);
                try {
                    bundar(pen, 0, 0, getWidth(), getHeight(), 8, getBackground(), null);
                    super.paintComponent(pen);
                } finally {
                    pen.dispose();
                }
            }
        };
        badge.putClientProperty("html.disable", Boolean.TRUE);
        badge.setFont(font(12, true));
        badge.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        badge.setBackground(fill);
        badge.setForeground(ink);
        return badge;
    }

    static JPanel statusResume(JLabel sinkron, JLabel lampiran, JButton action) {
        JPanel panel = kotak(Color.decode("#eff6fc"), Color.decode("#cfe2f3"), 13, 13);
        gayaTombol(action, Ikon.RIWAYAT, false, false, 33);
        JPanel head = kepala("Status Resume Medis", "", Ikon.DOKUMEN, action);
        panel.add(susun(9, head, kisi(2,
                statusDalam("Sinkronisasi ke SATUSEHAT", Ikon.LINK, sinkron),
                statusDalam("Lampiran untuk RS Tujuan", Ikon.RS, lampiran))), BorderLayout.CENTER);
        return panel;
    }

    private static JPanel statusDalam(String title, Ikon icon, JLabel status) {
        JLabel heading = label(title, 13, true, INK);
        heading.setIcon(ikon(icon, BLUE, 15));
        heading.setIconTextGap(7);
        JPanel panel = kotak(Color.WHITE, LINE, 11, 12);
        panel.setPreferredSize(new Dimension(240, 100));
        JPanel body = bening(new BorderLayout(0, 10));
        body.add(heading, BorderLayout.NORTH);
        body.add(alur(FlowLayout.LEFT, 0, status), BorderLayout.CENTER);
        panel.add(body, BorderLayout.CENTER);
        return panel;
    }

    static final class Ringkasan extends JPanel {
        private String[] nilai;
        Ringkasan() {
            super(new GridBagLayout());
            setOpaque(false);
        }

        void isi(String... labelsAndValues) {
            if (Arrays.equals(nilai, labelsAndValues)) return;
            nilai = labelsAndValues;
            removeAll();
            GridBagConstraints c = new GridBagConstraints();
            c.fill = GridBagConstraints.HORIZONTAL;
            c.anchor = GridBagConstraints.NORTHWEST;
            for (int i = 0; i < nilai.length; i += 2) {
                c.gridy = i / 2;
                c.insets = new Insets(3, 0, 3, 10);
                c.gridx = 0;
                c.weightx = 0;
                JLabel key = label(nilai[i], 12, false, MUTED);
                add(key, c);
                c.gridx = 1;
                c.weightx = 1;
                c.insets = new Insets(2, 0, 2, 0);
                String value = nilai[i + 1];
                JLabel data = label(value == null || value.isEmpty() ? "—" : value, 13, true, INK);
                data.setHorizontalAlignment(SwingConstants.RIGHT);
                data.setMinimumSize(new Dimension(45, 18));
                data.setToolTipText(value);
                add(data, c);
            }
            revalidate();
            repaint();
        }
    }

    static JButton tombol(String text, Ikon icon, boolean primary, boolean ghost, int h) {
        JButton button = new JButton(text);
        gayaTombol(button, icon, primary, ghost, h);
        return button;
    }

    static void gayaTombol(AbstractButton button, Ikon icon, boolean primary, boolean ghost, int h) {
        button.setUI(new TombolUI(primary, ghost));
        button.setFont(font(12, true));
        button.setForeground(primary ? Color.WHITE : DEEP);
        button.setBackground(new Color(0, 0, 0, 0));
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setBorderPainted(false);
        button.setRolloverEnabled(true);
        button.setFocusPainted(true);
        button.setIcon(icon == null ? null : ikon(icon, primary ? Color.WHITE : DEEP, 16));
        button.setIconTextGap(7);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));
        button.setPreferredSize(null);
        button.setMinimumSize(null);
        button.setMaximumSize(null);
        button.putClientProperty("ralan.button.height", h);
    }

    static JPanel segmen(AbstractButton first, AbstractButton second) {
        ButtonGroup group = new ButtonGroup();
        group.add(first);
        group.add(second);
        JPanel panel = kotak(Color.WHITE, LINE, 10, 4);
        panel.add(alur(FlowLayout.LEFT, 3, first, second), BorderLayout.CENTER);
        return panel;
    }

    static void scrollRalan(JScrollPane scroll) {
        JScrollBar bar = scroll.getVerticalScrollBar();
        bar.setUI(new BasicScrollBarUI() {
            @Override protected JButton createIncreaseButton(int orientation) { return panahKosong(); }
            @Override protected JButton createDecreaseButton(int orientation) { return panahKosong(); }
            private JButton panahKosong() {
                JButton button = new JButton();
                button.setPreferredSize(new Dimension());
                button.setMinimumSize(new Dimension());
                button.setMaximumSize(new Dimension());
                return button;
            }
            @Override protected void paintTrack(Graphics g, JComponent c, Rectangle bounds) { }
            @Override protected void paintThumb(Graphics g, JComponent c, Rectangle bounds) {
                if (bounds.isEmpty() || !scrollbar.isEnabled()) return;
                Graphics2D pen = halus(g);
                try {
                    pen.setColor(isThumbRollover() ? Color.decode("#91aac0") : Color.decode("#b1c4d6"));
                    pen.fillRoundRect(bounds.x + 2, bounds.y + 1, bounds.width - 4, bounds.height - 2, 7, 7);
                } finally {
                    pen.dispose();
                }
            }
        });
        bar.setOpaque(false);
        bar.setPreferredSize(new Dimension(9, 0));
        bar.setUnitIncrement(18);
    }

    static Icon ikon(Ikon icon, Color ink, int size) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D pen = halus(g);
                try {
                    pen.translate(x, y);
                    pen.scale(size / 24.0, size / 24.0);
                    pen.setColor(ink);
                    pen.setStroke(new BasicStroke(1.65f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    glyph(pen, icon);
                } finally {
                    pen.dispose();
                }
            }
        };
    }

    static Icon lencanaIkon(Ikon icon, int size, Color fill, Color ink) {
        Icon line = ikon(icon, ink, size < 33 ? 15 : 19);
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D pen = halus(g);
                try {
                    bundar(pen, x, y, size, size, 12, fill, null);
                    int offset = (size - line.getIconWidth()) / 2;
                    line.paintIcon(c, pen, x + offset, y + offset);
                } finally {
                    pen.dispose();
                }
            }
        };
    }

    static Graphics2D halus(Graphics g) {
        Graphics2D pen = (Graphics2D) g.create();
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        pen.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return pen;
    }

    private static void bundar(Graphics2D pen, int x, int y, int w, int h, int r, Color fill, Color border) {
        if (fill != null) {
            pen.setColor(fill);
            pen.fillRoundRect(x, y, w, h, 2 * r, 2 * r);
        }
        if (border != null) {
            pen.setColor(border);
            pen.drawRoundRect(x, y, w - 1, h - 1, 2 * r, 2 * r);
        }
    }

    private static final class TombolUI extends BasicButtonUI {
        private final boolean primary;
        private final boolean ghost;
        TombolUI(boolean primary, boolean ghost) {
            this.primary = primary;
            this.ghost = ghost;
        }
        @Override public Dimension getPreferredSize(JComponent c) {
            Dimension size = super.getPreferredSize(c);
            Object height = c.getClientProperty("ralan.button.height");
            if (size == null) size = new Dimension(0, 0);
            if (height instanceof Integer) size.height = (Integer) height;
            return size;
        }
        @Override public void paint(Graphics g, JComponent c) {
            AbstractButton b = (AbstractButton)c;
            Graphics2D pen = halus(g);
            try {
                ButtonModel m = b.getModel();
                Color fill = null;
                Color border = ghost ? null : LINE;
                if (primary) {
                    fill = !m.isEnabled() ? Color.decode("#9ab5cb") : m.isRollover() ? DEEP : BLUE;
                    border = fill;
                } else if (m.isRollover() || (m.isSelected() && !Boolean.TRUE.equals(b.getClientProperty("ralan.step")))) {
                    fill = PALE;
                } else if (!ghost) {
                    fill = Color.WHITE;
                }
                if (b.isFocusOwner()) border = Color.decode("#72a9d3");
                bundar(pen, 0, 0, c.getWidth(), c.getHeight(), 10, fill, border);
                super.paint(pen, c);
            } finally {
                pen.dispose();
            }
        }
        @Override protected void paintFocus(Graphics g, AbstractButton b, Rectangle view, Rectangle text, Rectangle icon) { }
        @Override protected void paintText(Graphics g, AbstractButton b, Rectangle bounds, String text) {
            g.setColor(b.isEnabled() || primary ? b.getForeground() : MUTED);
            BasicGraphicsUtils.drawStringUnderlineCharAt(g, text, b.getDisplayedMnemonicIndex(),
                    bounds.x, bounds.y + g.getFontMetrics().getAscent());
        }
    }

    private static void garis(Graphics2D p, double... xy) {
        Path2D path = new Path2D.Double();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i+1]);
        p.draw(path);
    }

    private static void glyph(Graphics2D p, Ikon i) {
        switch (i) {
            case PASIEN:
                p.drawOval(9, 4, 6, 6);
                p.drawArc(5, 13, 14, 11, 0, 180);
                break;
            case KLINIS:
                garis(p, 4, 4, 4, 10); garis(p, 13, 4, 13, 10);
                p.drawArc(4, 5, 9, 10, 180, 180); p.drawArc(8, 12, 10, 8, 180, 180);
                p.drawOval(16, 10, 5, 5);
                break;
            case RUJUKAN:
                garis(p, 5, 7, 19, 7); garis(p, 15, 3, 19, 7, 15, 11);
                garis(p, 19, 17, 5, 17); garis(p, 9, 13, 5, 17, 9, 21); break;
            case REVIEW:
                p.drawRoundRect(5, 5, 14, 16, 4, 4); p.drawRoundRect(9, 3, 6, 4, 2, 2);
                garis(p, 8, 14, 11, 17, 16, 11); break;
            case LINK:
                p.rotate(-Math.PI / 4, 12, 12);
                p.drawRoundRect(2, 8, 11, 8, 7, 7); p.drawRoundRect(11, 8, 11, 8, 7, 7); break;
            case RS:
                p.drawRoundRect(6, 3, 12, 18, 3, 3); garis(p, 3, 21, 21, 21);
                garis(p, 10, 9, 14, 9); garis(p, 12, 7, 12, 11); garis(p, 10, 21, 10, 16, 14, 16, 14, 21); break;
            case DOKUMEN:
                p.drawRoundRect(5, 3, 14, 18, 4, 4);
                garis(p, 9, 8, 15, 8); garis(p, 9, 12, 15, 12); garis(p, 9, 16, 13, 16); break;
            case TABS:
            case TABEL:
                p.drawRoundRect(3, 5, 18, 14, 4, 4);
                garis(p, 3, 10, 21, 10); garis(p, 9, 5, 9, i == Ikon.TABEL ? 19 : 10); break;
            case DAFTAR:
                for (int y = 6; y <= 18; y += 6) { garis(p, 4, y, 4.1, y); garis(p, 8, y, 20, y); }
                break;
            case CEK: garis(p, 5, 12, 9, 16, 19, 6); break;
            case KIRI: garis(p, 20, 12, 4, 12); garis(p, 10, 6, 4, 12, 10, 18); break;
            case KANAN: garis(p, 4, 12, 20, 12); garis(p, 14, 6, 20, 12, 14, 18); break;
            case CARI: p.drawOval(4, 4, 12, 12); garis(p, 14, 14, 20, 20); break;
            case KODE: garis(p, 8, 7, 3, 12, 8, 17); garis(p, 16, 7, 21, 12, 16, 17); garis(p, 14, 4, 10, 20); break;
            case RIWAYAT:
                p.drawArc(3, 3, 18, 18, -140, 310);
                garis(p, 3, 7, 3, 12, 8, 12); garis(p, 12, 7, 12, 12, 16, 14); break;
            case TUTUP: garis(p, 6, 6, 18, 18); garis(p, 18, 6, 6, 18); break;
            case FILTER:
                garis(p, 4, 7, 10, 7); p.drawOval(10, 5, 4, 4); garis(p, 14, 7, 20, 7);
                garis(p, 4, 17, 14, 17); p.drawOval(14, 15, 4, 4); garis(p, 18, 17, 20, 17); break;
            case TURUN: garis(p, 6, 9, 12, 15, 18, 9); break;
            case KIRIM: garis(p, 21, 3, 16, 21, 11, 13, 3, 9, 21, 3, 11, 13); break;
            case SALIN:
                p.drawRoundRect(8, 8, 12, 12, 4, 4); garis(p, 16, 8, 16, 4, 4, 4, 4, 16, 8, 16); break;
        }
    }
}
