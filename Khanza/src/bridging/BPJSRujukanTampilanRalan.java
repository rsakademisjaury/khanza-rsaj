package bridging;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.Arrays;
import javax.swing.*;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicGraphicsUtils;
import javax.swing.text.JTextComponent;

/** Local Swing styling for the RSAJJP outpatient referral form. */
final class BPJSRujukanTampilanRalan {
    static final Color PAGE = new Color(242,246,250);
    static final Color FIELD = SatuSehatRujukanIGDRanapPanel.FIELD;
    static final Color LINE = new Color(224,232,241);
    static final Color INK = new Color(26,43,59);
    static final Color MUTED = new Color(78,97,115);
    static final Color BLUE = SatuSehatRujukanIgdLayout.BIRU;
    static final Color DEEP = BLUE;
    static final Color PALE = new Color(234,242,251);
    static final Color GREEN = new Color(26,111,79);
    static final Color GREEN_PALE = new Color(236,248,242);

    enum Ikon {
        PASIEN("user"), KLINIS("stetho"), RUJUKAN("truck"), REVIEW("clipboard"),
        LINK("hospital"), RS("hospital"), DOKUMEN("scroll"), TABS("tabs"),
        TABEL("tabs"), DAFTAR("inbox"), CEK("check"), KIRI("left"), KANAN("right"),
        CARI("search"), KODE("code"), RIWAYAT("history"), TUTUP("left"),
        FILTER("tabs"), TURUN("chevron-down"), KIRIM("send"), SALIN("copy"), DOMISILI("pin");

        final String key;
        Ikon(String key) { this.key = key; }
    }

    private BPJSRujukanTampilanRalan() { }

    static Font font(int size, boolean bold) {
        return bold ? SatuSehatRujukanIGDRanapPanel.fontSemibold(size)
                : new Font(SatuSehatRujukanIGDRanapPanel.UI_FONT, Font.PLAIN, size);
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
        JLabel heading = label(title, 13, false, MUTED);
        heading.setLabelFor(input);
        input.getAccessibleContext().setAccessibleName(title);
        JPanel row = bening(new BorderLayout(0, 5));
        row.add(heading, BorderLayout.NORTH);
        row.add(input instanceof JTextComponent ? bingkaiIsian(input) : input, BorderLayout.CENTER);
        return row;
    }

    static void inputRalan(JComponent input, int height) {
        input.setFont(font(14, false));
        input.setForeground(INK);
        input.setPreferredSize(new Dimension(112, height));
        input.setMinimumSize(new Dimension(40, height));
        if (input instanceof JTextComponent) {
            JTextComponent editor = (JTextComponent) input;
            editor.setOpaque(false);
            editor.setCaretColor(BLUE);
            editor.setDisabledTextColor(MUTED);
            editor.setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 10));
        }
    }

    static JTextField tampilanBaca(String value) {
        JTextField field = new JTextField(value);
        field.setEditable(false);
        inputRalan(field, SatuSehatRujukanIGDRanapPanel.TINGGI_INPUT);
        return field;
    }

    static JPanel kotakBaca(JTextField field) {
        return bingkaiIsian(field);
    }

    static JPanel bingkaiIsian(JComponent value) {
        Component editor = value instanceof JLayer ? ((JLayer<?>) value).getView() : value;
        JPanel panel = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                boolean editable = !(editor instanceof JTextComponent) || ((JTextComponent) editor).isEditable();
                Graphics2D pen = halus(g);
                try {
                    bundar(pen, 0, 0, getWidth(), getHeight(), 20,
                            editor.isEnabled() && editable ? FIELD : new Color(241,245,249),
                            editor.isFocusOwner() ? BLUE : SatuSehatRujukanIGDRanapPanel.FIELD_LINE);
                } finally {
                    pen.dispose();
                }
            }
            @Override protected void paintChildren(Graphics g) {
                Graphics2D pen = halus(g);
                try {
                    pen.clip(new RoundRectangle2D.Double(2, 2, getWidth()-4, getHeight()-4, 16, 16));
                    super.paintChildren(pen);
                } finally {
                    pen.dispose();
                }
            }
        };
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
        panel.setPreferredSize(new Dimension(120, SatuSehatRujukanIGDRanapPanel.TINGGI_INPUT));
        editor.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { panel.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { panel.repaint(); }
        });
        editor.addPropertyChangeListener("enabled", e -> panel.repaint());
        panel.add(value, BorderLayout.CENTER);
        return panel;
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
        JPanel panel = kotak(Color.WHITE, LINE, 28, 0);
        panel.setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));
        panel.add(kepala(title, subtitle, icon, action), BorderLayout.NORTH);
        JPanel content = bening(new BorderLayout());
        content.setBorder(BorderFactory.createEmptyBorder(15, 0, 0, 0));
        content.add(body, BorderLayout.CENTER);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    static JPanel kepala(String title, String subtitle, Ikon icon, Component action) {
        JPanel head = bening(new BorderLayout(10, 0));
        JLabel heading = SatuSehatRujukanIgdLayout.judul(icon.key, title);
        head.add(subtitle.isEmpty() ? heading : susun(2, heading, label(subtitle, 13, false, MUTED)),
                BorderLayout.CENTER);
        if (action != null) head.add(alur(FlowLayout.RIGHT, 0, action), BorderLayout.EAST);
        return head;
    }

    static JPanel panelDalam(String title, Component action, Component body) {
        JPanel head = bening(new BorderLayout(8,0));
        head.add(label(title, 15, true, DEEP), BorderLayout.CENTER);
        if (action != null) head.add(action, BorderLayout.EAST);
        JPanel panel = kotak(new Color(247, 250, 254), LINE, 15, 15);
        panel.add(susun(8, head, body), BorderLayout.NORTH);
        return panel;
    }

    static JPanel lipat(String title, JComponent body) {
        return lipat(title, body, false);
    }

    static JPanel lipat(String title, JComponent body, boolean terbuka) {
        JToggleButton toggle = new JToggleButton(title, terbuka);
        gayaTombol(toggle, Ikon.TURUN, false, true, 31);
        toggle.setHorizontalAlignment(SwingConstants.LEFT);
        body.setVisible(terbuka);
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
                JLabel key = label(nilai[i], 13, false, MUTED);
                add(key, c);
                c.gridx = 1;
                c.weightx = 1;
                c.insets = new Insets(2, 0, 2, 0);
                String value = nilai[i + 1];
                JLabel data = label(value == null || value.isEmpty() ? "—" : value, 14, false, INK);
                data.setHorizontalAlignment(SwingConstants.RIGHT);
                data.setMinimumSize(new Dimension(45, 18));
                data.setToolTipText(value);
                add(data, c);
            }
            revalidate();
            repaint();
        }
    }

    static final class Narasi extends JPanel {
        private String[][] nilai;

        Narasi() {
            super(new BorderLayout());
            setOpaque(false);
        }

        void isi(String[]... baris) {
            if (Arrays.deepEquals(nilai, baris)) return;
            nilai = baris;
            removeAll();
            java.util.List<JComponent> rows = new java.util.ArrayList<>();
            for (String[] pairs : baris) {
                if (pairs.length == 0) continue;
                JComponent[] fields = new JComponent[pairs.length / 2];
                for (int i = 0; i < pairs.length; i += 2) {
                    String value = pairs[i + 1];
                    JTextArea teks = new JTextArea(value == null || value.isEmpty() ? "—" : value, 1, 1);
                    teks.setEditable(false);
                    teks.setOpaque(false);
                    teks.setLineWrap(true);
                    teks.setWrapStyleWord(true);
                    teks.setRows(Math.min(4, Math.max(1, teks.getLineCount())));
                    teks.setBorder(BorderFactory.createEmptyBorder());
                    teks.setFont(font(14, false));
                    teks.setForeground(INK);
                    teks.setToolTipText(value);
                    fields[i / 2] = susun(4, label(pairs[i], 12, true, MUTED), teks);
                }
                rows.add(kisi(fields.length, fields));
            }
            add(susun(9, rows.toArray(new JComponent[0])), BorderLayout.CENTER);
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
        button.setFont(font(13, true));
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
        button.setBorder(BorderFactory.createEmptyBorder(2, 12, 2, 12));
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
        SatuSehatRujukanIGDRanapPanel.gayaGulir(scroll);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
    }

    static Icon ikon(Ikon icon, Color ink, int size) {
        return new SatuSehatRujukanIGDRanapPanel.LineIcon(icon.key, ink, size);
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
            pen.fillRoundRect(x, y, w, h, r, r);
        }
        if (border != null) {
            pen.setColor(border);
            pen.drawRoundRect(x, y, w - 1, h - 1, r, r);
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
                    fill = !m.isEnabled() ? new Color(237,242,247) : m.isRollover() ? DEEP : BLUE;
                    border = fill;
                } else if (m.isRollover() || (m.isSelected() && !Boolean.TRUE.equals(b.getClientProperty("ralan.step")))) {
                    fill = PALE;
                } else if (!ghost) {
                    fill = Color.WHITE;
                }
                if (b.isFocusOwner()) border = Color.decode("#72a9d3");
                bundar(pen, 0, 0, c.getWidth(), c.getHeight(), 15, fill, border);
                super.paint(pen, c);
            } finally {
                pen.dispose();
            }
        }
        @Override protected void paintFocus(Graphics g, AbstractButton b, Rectangle view, Rectangle text, Rectangle icon) { }
        @Override protected void paintText(Graphics g, AbstractButton b, Rectangle bounds, String text) {
            g.setColor(b.isEnabled() ? b.getForeground() : MUTED);
            BasicGraphicsUtils.drawStringUnderlineCharAt(g, text, b.getDisplayedMnemonicIndex(),
                    bounds.x, bounds.y + g.getFontMetrics().getAscent());
        }
    }

}
