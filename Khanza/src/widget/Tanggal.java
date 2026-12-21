package widget;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.geom.Path2D;
import java.text.DateFormat;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import javax.swing.plaf.ActionMapUIResource;
import javax.swing.plaf.InputMapUIResource;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.ComboPopup;
import javax.swing.plaf.basic.BasicSpinnerUI;
import javax.swing.plaf.basic.BasicFormattedTextFieldUI;
import uz.ncipro.calendar.JDateTimePicker;

/** Widget tanggal RSAJJP: editor solid, garis abu-abu, dan kalender Indonesia. */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class Tanggal extends JDateTimePicker {
    private static final long serialVersionUID = 3L;
    private static final Locale INDONESIA = Locale.forLanguageTag("id-ID");
    private static final Font FONT_KALENDER = new Font("Segoe UI", Font.PLAIN, 12);
    private static final Font FONT_PERIODE = FONT_KALENDER.deriveFont(11f);
    private static final Font FONT_JUDUL = fontJudul();

    private static Font fontJudul() {
        Font font = new Font("Segoe UI Semibold", Font.PLAIN, 12);
        return "Dialog".equalsIgnoreCase(font.getFamily()) ? new Font("Segoe UI", Font.BOLD, 12) : font;
    }
    // State lokal: tidak bergantung pada field internal calendar.jar yang
    // berbeda antara versi lama dan baru. Field ini diisi secara lazy karena
    // updateUI dipanggil sebelum constructor superclass selesai.
    private Date nilaiTanggal;
    private String pola;
    private SimpleDateFormat formatter;
    private Locale localeTanggal;
    private boolean memperbarui;
    private DateFormat dateFormat = DateFormat.getDateInstance(DateFormat.SHORT, Locale.getDefault());

    public Tanggal() {
        super();
        setFont(new Font("Segoe UI", Font.PLAIN, 11));
        setForeground(ComboBox.TEKS);
        setBackground(Color.WHITE);
        setOpaque(false);
        setBorder(new BorderTanggal());
    }

    private void siapkan() {
        if (nilaiTanggal == null) nilaiTanggal = new Date();
        if (formatter == null) {
            pola = "dd-MM-yyyy";
            formatter = new SimpleDateFormat(pola, getLocale());
        }
    }

    @Override
    public void updateUI() {
        siapkan();
        // Jangan memanggil UI library/native; gambar hanya memakai delegate ini.
        setUI(new TanggalUI());
        setOpaque(false);
        setBorder(new BorderTanggal());
    }

    @Override
    public Date getDate() {
        siapkan();
        return new Date(nilaiTanggal.getTime());
    }

    @Override
    public void setDate(Date date) {
        if (date == null) throw new IllegalArgumentException("Tanggal tidak boleh null");
        siapkan();
        Date old = nilaiTanggal;
        nilaiTanggal = new Date(date.getTime());
        tampilkanNilai();
        firePropertyChange("date", old, nilaiTanggal);
    }

    private void tampilkanNilai() {
        if (getModel() == null) return;
        memperbarui = true;
        try {
            String text = formatter.format(nilaiTanggal);
            // setSelectedItem pada model menjaga listener form tetap bekerja,
            // termasuk ketika widget dibuat noneditable oleh form.
            getModel().setSelectedItem(text);
            if (getEditor() != null) getEditor().setItem(text);
        } finally { memperbarui = false; }
        repaint();
    }

    @Override
    public String getDisplayFormat() { siapkan(); return pola; }

    @Override
    public void setDisplayFormat(String pattern) {
        siapkan();
        SimpleDateFormat next = new SimpleDateFormat(pattern, getLocale());
        String old = pola;
        pola = pattern;
        formatter = next;
        tampilkanNilai();
        firePropertyChange("displayFormat", old, pattern);
    }

    @Override
    public Locale getLocale() {
        return localeTanggal == null ? Locale.getDefault() : localeTanggal;
    }

    @Override
    public void setLocale(Locale locale) {
        // Implementasi superclass lama mengakses popupEditor internal; gunakan
        // locale milik widget sendiri agar kompatibel dengan kedua calendar.jar.
        Locale old = getLocale();
        localeTanggal = locale;
        if (formatter != null) {
            formatter = new SimpleDateFormat(pola, getLocale());
            tampilkanNilai();
        }
        firePropertyChange("locale", old, getLocale());
    }

    @Override
    public void setSelectedItem(Object item) {
        if (!memperbarui && formatter != null && item != null) {
            ParsePosition pos = new ParsePosition(0);
            String text = item.toString();
            Date date = formatter.parse(text, pos);
            if (date != null && pos.getIndex() == text.length()) nilaiTanggal = date;
        }
        super.setSelectedItem(item);
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        if (!isEnabled() || memperbarui) return;
        if (isPopupVisible() && getUI() instanceof TanggalUI) {
            ((PopupKalender) getUI().getAccessibleChild(this, 0)).kalender.terapkan();
            return;
        }
        siapkan();
        Object input = isEditable() && getEditor() != null ? getEditor().getItem() : getSelectedItem();
        if (input == null) return;
        String text = input.toString().trim();
        ParsePosition pos = new ParsePosition(0);
        Date date = formatter.parse(text, pos);
        if (date == null || pos.getIndex() != text.length()) return;
        Object oldItem = getSelectedItem();
        String command = getActionCommand();
        setActionCommand("comboBoxEdited");
        try {
            setDate(date);
            if (java.util.Objects.equals(oldItem, getSelectedItem())) fireActionEvent();
            setPopupVisible(false);
        } finally { setActionCommand(command); }
    }

    public String getFormattedDate() {
        return getDate() == null ? "" : dateFormat.format(getDate());
    }

    public void setFormats(DateFormat format) {
        this.dateFormat = format;
    }

    public Object getDateEditor() {
        throw new UnsupportedOperationException("Not supported yet.");
    }

    // Bingkai milik widget tidak boleh diganti lagi oleh LAF atau border
    // persegi yang tersimpan pada kode form NetBeans.
    @Override
    public void setBorder(Border border) {
        super.setBorder(border instanceof BorderTanggal ? border : new BorderTanggal());
    }

    @Override
    public void setOpaque(boolean opaque) {
        // Parent melukis latar di luar lengkungan, termasuk panel bergaris/gradient.
        super.setOpaque(false);
    }

    @Override
    protected boolean isPaintingOrigin() { return true; }

    @Override
    public boolean isOptimizedDrawingEnabled() { return false; }

    @Override
    protected void paintComponent(Graphics g) {
        ComboBox.lukisLatar(this, g);
        if (getUI() != null) getUI().paint(g, this);
    }

    @Override
    protected void paintChildren(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.clip(ComboBox.bentukIsi(getWidth(), getHeight()));
            super.paintChildren(g2);
        } finally { g2.dispose(); }
    }

    @Override
    protected void paintBorder(Graphics g) {
        // Digambar sekali pada lapisan paling akhir dalam paint().
    }

    @Override
    public void paint(Graphics g) {
        super.paint(g);
        super.paintBorder(g);
    }

    private static class BorderTanggal extends AbstractBorder {
        private static final long serialVersionUID = 1L;
        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            Tanggal t = (Tanggal) c;
            boolean focus = t.isFocusOwner() || t.isPopupVisible()
                    || (t.isEditable() && t.getEditor().getEditorComponent().isFocusOwner());
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(!t.isEnabled() ? new Color(0xD4D4D4)
                        : focus ? ComboBox.AKSEN : ComboBox.BORDER);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, 12, 12));
            } finally { g2.dispose(); }
        }
        @Override
        public Insets getBorderInsets(Component c) { return new Insets(2, 3, 2, 3); }
        @Override
        public Insets getBorderInsets(Component c, Insets insets) {
            insets.set(2, 3, 2, 3);
            return insets;
        }
    }

    private static class TanggalUI extends ComboBox.ModernComboUI {
        private ComboBoxEditor pengeditTerpasang;
        private final java.awt.event.ActionListener pilihDariEditor = e -> {
            if (comboBox.isPopupVisible()) ((PopupKalender) popup).kalender.terapkan();
        };

        @Override
        protected ComboPopup createPopup() { return new PopupKalender(comboBox); }

        @Override
        protected JButton createArrowButton() {
            JButton button = new TombolKalender();
            button.setName("ComboBox.arrowButton");
            return button;
        }

        @Override
        protected void configureEditor() {
            super.configureEditor();
            // Handler Basic biasa menutup dropdown sebelum editor memproses
            // Enter. Terapkan pilihan kalender dahulu agar tidak kembali ke
            // teks tanggal sebelumnya.
            pengeditTerpasang = comboBox.getEditor();
            pengeditTerpasang.addActionListener(pilihDariEditor);
            for (java.awt.event.FocusListener l : editor.getFocusListeners()) {
                if (l.getClass().getName().equals("javax.swing.plaf.basic.BasicComboBoxUI$Handler")) {
                    editor.removeFocusListener(l);
                }
            }
        }

        @Override
        protected void unconfigureEditor() {
            if (pengeditTerpasang != null) {
                pengeditTerpasang.removeActionListener(pilihDariEditor);
                pengeditTerpasang = null;
            }
            super.unconfigureEditor();
        }

        @Override
        protected java.awt.event.FocusListener createFocusListener() {
            final java.awt.event.FocusListener bawaan = super.createFocusListener();
            return new java.awt.event.FocusAdapter() {
                @Override
                public void focusGained(java.awt.event.FocusEvent e) { bawaan.focusGained(e); }
                @Override
                public void focusLost(java.awt.event.FocusEvent e) {
                    Component tujuan = e.getOppositeComponent();
                    // Field tahun/jam berada di popup dan boleh menerima fokus.
                    if (tujuan != null && popup instanceof Component
                            && SwingUtilities.isDescendingFrom(tujuan, (Component) popup)) return;
                    bawaan.focusLost(e);
                }
            };
        }

        @Override
        protected void installKeyboardActions() {
            super.installKeyboardActions();
            InputMap keys = new InputMapUIResource();
            keys.setParent(SwingUtilities.getUIInputMap(comboBox, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT));
            ActionMap actions = new ActionMapUIResource();
            actions.setParent(SwingUtilities.getUIActionMap(comboBox));
            langkah(keys, actions, KeyEvent.VK_LEFT, "tanggalKiri", Calendar.DAY_OF_MONTH, -1);
            langkah(keys, actions, KeyEvent.VK_RIGHT, "tanggalKanan", Calendar.DAY_OF_MONTH, 1);
            langkah(keys, actions, KeyEvent.VK_UP, "tanggalAtas", Calendar.DAY_OF_MONTH, -7);
            langkah(keys, actions, KeyEvent.VK_DOWN, "tanggalBawah", Calendar.DAY_OF_MONTH, 7);
            langkah(keys, actions, KeyEvent.VK_PAGE_UP, "bulanSebelum", Calendar.MONTH, -1);
            langkah(keys, actions, KeyEvent.VK_PAGE_DOWN, "bulanSesudah", Calendar.MONTH, 1);
            keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "pilihTanggal");
            final Action enterBawaan = actions.get("enterPressed");
            actions.put("pilihTanggal", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    if (comboBox.isPopupVisible()) ((PopupKalender) popup).kalender.terapkan();
                    else if (enterBawaan != null) enterBawaan.actionPerformed(e);
                }
            });
            SwingUtilities.replaceUIInputMap(comboBox, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, keys);
            SwingUtilities.replaceUIActionMap(comboBox, actions);
        }

        private void langkah(InputMap keys, ActionMap actions, int key, String name, final int field, final int amount) {
            keys.put(KeyStroke.getKeyStroke(key, 0), name);
            actions.put(name, new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    if (!comboBox.isEnabled()) return;
                    if (!comboBox.isPopupVisible()) {
                        if (field == Calendar.DAY_OF_MONTH && Math.abs(amount) == 7) comboBox.setPopupVisible(true);
                        return;
                    }
                    ((PopupKalender) popup).kalender.geser(field, amount);
                }
            });
        }
    }

    /** Ikon vektor kalender: tetap tajam tanpa bergantung pada font ikon. */
    private static class TombolKalender extends ComboBox.TombolPanah {
        private static final long serialVersionUID = 1L;

        TombolKalender() {
            setToolTipText("Buka kalender");
            getAccessibleContext().setAccessibleName("Buka kalender");
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth(), h = getHeight();
                Component parent = getParent();
                boolean aktif = isEnabled() && (parent == null || parent.isEnabled());
                g.setColor(aktif && parent != null ? parent.getBackground() : new Color(0xF7F7F7));
                g.fillRect(0, 0, w, h);
                if (aktif && (getModel().isRollover() || getModel().isPressed())) {
                    g.setColor(ComboBox.TINT);
                    g.fill(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 9, 9));
                }
                double scale = Math.min(1d, Math.min((w - 4d) / 16d, (h - 2d) / 16d));
                if (scale <= 0) return;
                g.translate((w - 16 * scale) / 2d, (h - 16 * scale) / 2d);
                g.scale(scale, scale);
                g.setColor(aktif ? new Color(0x666666) : new Color(0xB8B8B8));
                g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new RoundRectangle2D.Float(1, 3, 14, 12, 3, 3));
                g.draw(new java.awt.geom.Line2D.Float(5, 1, 5, 5));
                g.draw(new java.awt.geom.Line2D.Float(11, 1, 11, 5));
                g.draw(new java.awt.geom.Line2D.Float(1, 7, 15, 7));
                g.fill(new RoundRectangle2D.Float(9, 10, 3, 3, 1, 1));
            } finally { g.dispose(); }
        }
    }

    private static class PopupKalender extends BasicComboPopup {
        private static final long serialVersionUID = 1L;
        private final PanelKalender kalender;
        PopupKalender(JComboBox owner) {
            super(owner);
            removeAll();
            setLayout(new BorderLayout());
            setBackground(Color.WHITE);
            setOpaque(true);
            setFocusable(true);
            setRequestFocusEnabled(true);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(ComboBox.BORDER),
                    BorderFactory.createEmptyBorder(12, 12, 12, 12)));
            kalender = new PanelKalender((Tanggal) owner);
            add(kalender, BorderLayout.CENTER);
        }
        @Override
        @SuppressWarnings("deprecation")
        public boolean isFocusTraversable() { return true; }
        @Override
        public void show() {
            if (!comboBox.isEnabled()) return;
            kalender.sinkronkan();
            setLightWeightPopupEnabled(comboBox.isLightWeightPopupEnabled());
            Dimension size = getPreferredSize();
            Rectangle bounds = computePopupBounds(0, comboBox.getHeight(), size.width, size.height);
            show(comboBox, bounds.x, bounds.y);
        }

    }

    /** Navigasi bulan/tahun langsung memperbarui tanggal tanpa menutup kalender. */
    private static class PanelKalender extends JPanel {
        private static final long serialVersionUID = 1L;
        private static final String[] BULAN = {"Januari", "Februari", "Maret", "April", "Mei", "Juni",
                "Juli", "Agustus", "September", "Oktober", "November", "Desember"};
        private final Tanggal owner;
        private final Calendar pilihan = Calendar.getInstance();
        private final Calendar halaman = Calendar.getInstance();
        private final JLabel bulan = new JLabel();
        private final JFormattedTextField tahun = new FieldTahun();
        private final TombolPeriode bulanNaik = new TombolPeriode(true);
        private final TombolPeriode bulanTurun = new TombolPeriode(false);
        private final TombolPeriode tahunNaik = new TombolPeriode(true);
        private final TombolPeriode tahunTurun = new TombolPeriode(false);
        private final TombolPeriode bulanSebelumnya = new TombolPeriode(false, true);
        private final TombolPeriode bulanBerikutnya = new TombolPeriode(true, true);
        private final TombolHari[] hari = new TombolHari[42];
        private final JPanel gridHari = panel(new GridLayout(6, 7, 2, 2));
        private final JPanel barisJam = new JPanel(new BorderLayout(8, 0));
        private final JSpinner jam = new SpinnerWaktu();
        private boolean sinkron;
        private boolean denganJam;

        PanelKalender(Tanggal owner) {
            this.owner = owner;
            setLayout(new BorderLayout(0, 10));
            setOpaque(true);
            setBackground(Color.WHITE);
            bulan.setName("bulanKalender"); bulan.setFont(FONT_PERIODE); bulan.setForeground(ComboBox.TEKS);
            tahun.setName("tahunKalender"); tahun.setFont(FONT_PERIODE); tahun.setForeground(ComboBox.TEKS);
            bulanNaik.setName("bulanNaik"); bulanTurun.setName("bulanTurun");
            tahunNaik.setName("tahunNaik"); tahunTurun.setName("tahunTurun");
            bulanSebelumnya.setName("bulanSebelumnya"); bulanBerikutnya.setName("bulanBerikutnya");
            bulanSebelumnya.setToolTipText("Bulan sebelumnya"); bulanBerikutnya.setToolTipText("Bulan berikutnya");
            bulanNaik.setToolTipText("Bulan berikutnya"); bulanTurun.setToolTipText("Bulan sebelumnya");
            tahunNaik.setToolTipText("Tahun berikutnya"); tahunTurun.setToolTipText("Tahun sebelumnya");
            bulanNaik.addActionListener(e -> ubahPeriode(Calendar.MONTH, 1));
            bulanTurun.addActionListener(e -> ubahPeriode(Calendar.MONTH, -1));
            tahunNaik.addActionListener(e -> ubahPeriode(Calendar.YEAR, 1));
            tahunTurun.addActionListener(e -> ubahPeriode(Calendar.YEAR, -1));
            bulanSebelumnya.addActionListener(e -> ubahPeriode(Calendar.MONTH, -1));
            bulanBerikutnya.addActionListener(e -> ubahPeriode(Calendar.MONTH, 1));
            tahun.addPropertyChangeListener("value", e -> {
                if (!sinkron && owner.isEnabled() && tahun.getValue() instanceof Number)
                    pilihTahun(((Number) tahun.getValue()).intValue());
            });
            tahun.addActionListener(e -> validasiTahun());
            for (JComponent control : new JComponent[]{tahun, bulanNaik, bulanTurun, tahunNaik, tahunTurun,
                    bulanSebelumnya, bulanBerikutnya}) {
                control.getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "batalKalender");
                control.getActionMap().put("batalKalender", new AbstractAction() {
                    @Override public void actionPerformed(ActionEvent e) { owner.setPopupVisible(false); }
                });
            }
            JPanel header = panel(new BorderLayout(4, 0));
            header.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0xE5E7EB)),
                    BorderFactory.createEmptyBorder(0, 0, 10, 0)));
            GridBagConstraints c = new GridBagConstraints();
            JPanel periode = panel(new GridBagLayout());
            c.fill = GridBagConstraints.HORIZONTAL; c.weightx = 1; c.gridx = 0;
            c.insets = new Insets(0, 0, 0, 8);
            periode.add(kontrol("Bulan", bulan, bulanNaik, bulanTurun, 112), c);
            c.gridx = 1; c.weightx = 0; c.insets = new Insets(0, 0, 0, 0);
            periode.add(kontrol("Tahun", tahun, tahunNaik, tahunTurun, 82), c);
            header.add(bulanSebelumnya, BorderLayout.WEST);
            header.add(periode, BorderLayout.CENTER);
            header.add(bulanBerikutnya, BorderLayout.EAST);
            add(header, BorderLayout.NORTH);
            JPanel kalender = panel(new BorderLayout(0, 4));
            JPanel namaHari = panel(new GridLayout(1, 7, 2, 0));
            for (String nama : new String[]{"Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min"}) {
                JLabel label = new JLabel(nama, SwingConstants.CENTER);
                label.setFont(FONT_JUDUL); label.setForeground(new Color(0x888888));
                label.setPreferredSize(new Dimension(34, 22)); namaHari.add(label);
            }
            for (int i = 0; i < hari.length; i++) {
                final TombolHari day = new TombolHari();
                day.setPreferredSize(new Dimension(34, 34));
                day.addActionListener(e -> {
                    if (!owner.isEnabled() || !validasiTahun() || day.luarBulan) return;
                    pilihan.set(Calendar.DAY_OF_MONTH, 1);
                    pilihan.set(Calendar.YEAR, day.tanggal.get(Calendar.YEAR));
                    pilihan.set(Calendar.MONTH, day.tanggal.get(Calendar.MONTH));
                    pilihan.set(Calendar.DAY_OF_MONTH, day.tanggal.get(Calendar.DAY_OF_MONTH));
                    halaman.setTime(pilihan.getTime()); halaman.set(Calendar.DAY_OF_MONTH, 1); gambarHari();
                    terapkan();
                });
                hari[i] = day; gridHari.add(day);
            }
            kalender.add(namaHari, BorderLayout.NORTH);
            kalender.add(gridHari, BorderLayout.CENTER);
            add(kalender, BorderLayout.CENTER);
            barisJam.setOpaque(false);
            JLabel labelJam = new JLabel("Waktu");
            labelJam.setFont(FONT_KALENDER); labelJam.setForeground(ComboBox.TEKS);
            barisJam.add(labelJam, BorderLayout.WEST);
            jam.setName("jamKalender"); jam.setPreferredSize(new Dimension(108, 28)); gayaSpinner(jam);
            barisJam.add(jam, BorderLayout.EAST);
            // Tanpa tombol konfirmasi: perubahan waktu diterapkan langsung,
            // sedangkan klik tanggal menerapkan tanggal dan menutup kalender.
            jam.addChangeListener(e -> {
                if (!sinkron && denganJam && owner.isEnabled()) {
                    Calendar value = gabungkanJam();
                    pilihan.setTime(value.getTime());
                    owner.setDate(value.getTime());
                }
            });
            add(barisJam, BorderLayout.SOUTH);
            sinkronkan();
        }

        private static JPanel panel(LayoutManager layout) {
            JPanel p = new JPanel(layout); p.setOpaque(false); return p;
        }

        private static JPanel kontrol(String title, JComponent value, JButton up, JButton down, int width) {
            JLabel label = new JLabel(title); label.setFont(FONT_PERIODE); label.setForeground(new Color(0x6B7280));
            label.setLabelFor(value);
            JPanel buttons = panel(new GridLayout(1, 2, 4, 0)); buttons.add(up); buttons.add(down);
            JPanel field = panel(new BorderLayout(6, 0));
            // Area klik tetap lega meskipun teks dan panah tidak memakai kotak.
            field.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
            field.add(value, BorderLayout.CENTER); field.add(buttons, BorderLayout.EAST);
            field.setPreferredSize(new Dimension(width, 30));
            JPanel group = panel(new BorderLayout(0, 5)); group.add(label, BorderLayout.NORTH);
            group.add(field, BorderLayout.CENTER); return group;
        }

        private static void gayaSpinner(JSpinner spinner) {
            spinner.setFont(FONT_KALENDER);
            spinner.setBackground(Color.WHITE);
            if (spinner.getEditor() instanceof JSpinner.DefaultEditor) {
                JFormattedTextField field = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
                field.setFont(spinner.getFont()); field.setForeground(ComboBox.TEKS); field.setBackground(Color.WHITE);
                field.setSelectionColor(ComboBox.PILIH_BG); field.setSelectedTextColor(ComboBox.PILIH_FG);
                field.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
            }
        }

        void sinkronkan() {
            Date value = owner.getDate();
            String pattern = owner.getDisplayFormat();
            // Hormati input manual/model form, tanpa mengubah nilai hanya karena popup dibuka.
            if (pattern != null) {
                SimpleDateFormat parser = new SimpleDateFormat(pattern);
                Object input = owner.isEditable() && owner.getEditor() != null
                        ? owner.getEditor().getItem() : owner.getSelectedItem();
                String text = input == null ? "" : input.toString().trim();
                if (!text.isEmpty() && !parser.format(value).equals(text)) {
                    parser.setLenient(false);
                    ParsePosition pos = new ParsePosition(0);
                    Date parsed = parser.parse(text, pos);
                    if (parsed != null && pos.getIndex() == text.length()) value = parsed;
                }
            }
            sinkron = true;
            try {
                pilihan.setTime(value); halaman.setTime(value); halaman.set(Calendar.DAY_OF_MONTH, 1);
                denganJam = adaToken(pattern, "HhKkmsS");
                jam.setEditor(new JSpinner.DateEditor(jam, adaToken(pattern, "sS") ? "HH:mm:ss" : "HH:mm"));
                gayaSpinner(jam); jam.setValue(value); barisJam.setVisible(denganJam);
            } finally { sinkron = false; }
            gambarHari(); revalidate();
        }

        private static boolean adaToken(String pattern, String tokens) {
            boolean quoted = false;
            if (pattern == null) return false;
            for (int i = 0; i < pattern.length(); i++) {
                char ch = pattern.charAt(i);
                if (ch == '\'') {
                    if (i + 1 < pattern.length() && pattern.charAt(i + 1) == '\'') i++;
                    else quoted = !quoted;
                } else if (!quoted && tokens.indexOf(ch) >= 0) return true;
            }
            return false;
        }

        private void ubahPeriode(int field, int amount) {
            if (owner.isEnabled() && validasiTahun()) geser(field, amount);
        }

        private boolean validasiTahun() {
            try { tahun.commitEdit(); return true; }
            catch (java.text.ParseException ex) {
                tahun.requestFocusInWindow(); tahun.selectAll(); return false;
            }
        }

        private void pilihTahun(int year) {
            if (!owner.isEnabled() || year < 1 || year > 9999 || year == halaman.get(Calendar.YEAR)) return;
            Calendar changed = (Calendar) pilihan.clone();
            changed.set(Calendar.DAY_OF_MONTH, 1);
            changed.set(Calendar.YEAR, year); changed.set(Calendar.MONTH, halaman.get(Calendar.MONTH));
            terapkanPeriode(changed);
        }

        void geser(int field, int amount) {
            if (!owner.isEnabled()) return;
            Calendar changed = (Calendar) pilihan.clone(); changed.add(field, amount);
            if (changed.get(Calendar.ERA) != 1 || changed.get(Calendar.YEAR) > 9999) return;
            if (field == Calendar.MONTH || field == Calendar.YEAR) {
                terapkanPeriode(changed); return;
            }
            pilihan.setTime(changed.getTime()); halaman.setTime(pilihan.getTime());
            halaman.set(Calendar.DAY_OF_MONTH, 1); gambarHari();
        }

        private static void aturHariPeriode(Calendar target, int hari) {
            target.set(Calendar.DAY_OF_MONTH, 1);
            target.set(Calendar.DAY_OF_MONTH, Math.min(hari, target.getActualMaximum(Calendar.DAY_OF_MONTH)));
        }

        private void terapkanPeriode(Calendar changed) {
            // Tanpa memilih hari, gunakan nomor hari ini pada bulan/tahun tujuan.
            aturHariPeriode(changed, Calendar.getInstance().get(Calendar.DAY_OF_MONTH));
            pilihan.setTime(changed.getTime()); halaman.setTime(changed.getTime());
            halaman.set(Calendar.DAY_OF_MONTH, 1); gambarHari();
            // setDate menyelaraskan nilai, teks editor, model, dan event milik form.
            owner.setDate(gabungkanJam().getTime()); owner.repaint();
        }

        private void gambarHari() {
            bulan.setText(BULAN[halaman.get(Calendar.MONTH)]);
            boolean old = sinkron; sinkron = true;
            try { tahun.setValue(halaman.get(Calendar.YEAR)); }
            finally { sinkron = old; }
            int year = halaman.get(Calendar.YEAR), month = halaman.get(Calendar.MONTH);
            bulanNaik.setEnabled(owner.isEnabled() && (year < 9999 || month < Calendar.DECEMBER));
            bulanTurun.setEnabled(owner.isEnabled() && (year > 1 || month > Calendar.JANUARY));
            tahunNaik.setEnabled(owner.isEnabled() && year < 9999);
            tahunTurun.setEnabled(owner.isEnabled() && year > 1);
            bulanSebelumnya.setEnabled(bulanTurun.isEnabled());
            bulanBerikutnya.setEnabled(bulanNaik.isEnabled());
            Calendar first = (Calendar) halaman.clone(); first.set(Calendar.DAY_OF_MONTH, 1);
            int offset = Math.floorMod(first.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY, 7);
            // Enam baris selalu tersedia agar ukuran dan posisi popup tidak berubah.
            first.add(Calendar.DAY_OF_MONTH, -offset);
            Calendar today = Calendar.getInstance();
            for (TombolHari b : hari) {
                b.tanggal = (Calendar) first.clone(); b.setText(Integer.toString(first.get(Calendar.DAY_OF_MONTH)));
                b.setName(String.format(Locale.ROOT, "hari-%04d-%02d-%02d", first.get(Calendar.YEAR),
                        first.get(Calendar.MONTH) + 1, first.get(Calendar.DAY_OF_MONTH)));
                b.luarBulan = first.get(Calendar.MONTH) != halaman.get(Calendar.MONTH);
                b.terpilih = !b.luarBulan && samaHari(first, pilihan);
                b.hariIni = !b.luarBulan && samaHari(first, today);
                if (b.luarBulan) b.setText("");
                b.setEnabled(!b.luarBulan && owner.isEnabled() && first.get(Calendar.ERA) == 1 && first.get(Calendar.YEAR) <= 9999);
                b.setToolTipText(new SimpleDateFormat("EEEE, d MMMM yyyy", INDONESIA).format(first.getTime()));
                b.repaint(); first.add(Calendar.DAY_OF_MONTH, 1);
            }
            getAccessibleContext().setAccessibleDescription(
                    new SimpleDateFormat("EEEE, d MMMM yyyy", INDONESIA).format(pilihan.getTime()));
        }

        private static boolean samaHari(Calendar a, Calendar b) {
            return a.get(Calendar.ERA) == b.get(Calendar.ERA) && a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                    && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
        }

        private Calendar gabungkanJam() {
            Calendar result = (Calendar) pilihan.clone();
            if (denganJam) {
                Calendar clock = Calendar.getInstance(); clock.setTime((Date) jam.getValue());
                result.set(Calendar.HOUR_OF_DAY, clock.get(Calendar.HOUR_OF_DAY)); result.set(Calendar.MINUTE, clock.get(Calendar.MINUTE));
                result.set(Calendar.SECOND, clock.get(Calendar.SECOND)); result.set(Calendar.MILLISECOND, clock.get(Calendar.MILLISECOND));
            }
            return result;
        }

        void terapkan() {
            if (!owner.isEnabled() || !validasiTahun()) return;
            if (denganJam) {
                sinkron = true;
                try { jam.commitEdit(); }
                catch (java.text.ParseException ex) { jam.requestFocusInWindow(); return; }
                finally { sinkron = false; }
            }
            owner.setDate(gabungkanJam().getTime()); owner.setPopupVisible(false); owner.repaint();
        }
    }

    /** Tahun boleh diketik langsung; border native dihilangkan agar tidak bertumpuk. */
    private static class FieldTahun extends JFormattedTextField {
        private static final long serialVersionUID = 1L;
        FieldTahun() {
            java.text.DecimalFormat format = new java.text.DecimalFormat("0");
            format.setGroupingUsed(false);
            javax.swing.text.NumberFormatter number = new javax.swing.text.NumberFormatter(format);
            number.setValueClass(Integer.class); number.setMinimum(1); number.setMaximum(9999);
            number.setAllowsInvalid(true);
            setFormatterFactory(new javax.swing.text.DefaultFormatterFactory(number));
            setFocusLostBehavior(JFormattedTextField.COMMIT_OR_REVERT);
            setHorizontalAlignment(SwingConstants.LEFT); setColumns(4);
            setBackground(Color.WHITE); setForeground(ComboBox.TEKS);
            setOpaque(false);
            setSelectionColor(ComboBox.PILIH_BG); setSelectedTextColor(ComboBox.PILIH_FG);
            getAccessibleContext().setAccessibleName("Tahun kalender");
        }
        @Override public void updateUI() {
            setUI(new BasicFormattedTextFieldUI()); setBorder(BorderFactory.createEmptyBorder()); setOpaque(false);
        }
    }

    /** Panah vertikal ditata berdampingan; tanpa timer atau thread tambahan. */
    private static class TombolPeriode extends JButton {
        private static final long serialVersionUID = 1L;
        private final boolean naik;
        private final boolean mendatar;
        TombolPeriode(boolean naik) { this(naik, false); }
        TombolPeriode(boolean naik, boolean mendatar) {
            this.naik = naik; this.mendatar = mendatar;
            setPreferredSize(new Dimension(20, 26)); setMinimumSize(new Dimension(20, 26));
            setBorder(BorderFactory.createEmptyBorder()); setBorderPainted(false); setContentAreaFilled(false);
            setFocusPainted(false); setOpaque(false); setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "tekanPeriode");
            getActionMap().put("tekanPeriode", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent e) { doClick(); }
            });
        }
        @Override public void setToolTipText(String text) {
            super.setToolTipText(text); getAccessibleContext().setAccessibleName(text);
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                // Hover/fokus cukup mengubah warna panah, tanpa kotak atau latar.
                g.setColor(!isEnabled() ? new Color(0xB8B8B8) : isFocusOwner()
                        ? new Color(0x2563EB) : getModel().isRollover() || getModel().isPressed()
                        ? new Color(0x374151) : new Color(0x6B7280));
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                float x = getWidth() / 2f, y = getHeight() / 2f + (getModel().isPressed() ? 1 : 0), sign = naik ? -1 : 1;
                Path2D arrow = new Path2D.Float();
                if (mendatar) {
                    arrow.moveTo(x + sign * 2, y - 4); arrow.lineTo(x - sign * 2, y);
                    arrow.lineTo(x + sign * 2, y + 4);
                } else {
                    arrow.moveTo(x - 4, y - sign * 2); arrow.lineTo(x, y + sign * 2);
                    arrow.lineTo(x + 4, y - sign * 2);
                }
                g.draw(arrow);
            } finally { g.dispose(); }
        }
    }

    /** Spinner waktu memakai satu outline bulat, sama dengan entry tanggal. */
    private static class SpinnerWaktu extends JSpinner {
        private static final long serialVersionUID = 1L;
        private static final String EDITOR_STYLE = "rsajjp.spinner.editor";

        SpinnerWaktu() { super(new SpinnerDateModel()); setBackground(Color.WHITE); }

        @Override
        public void updateUI() {
            setUI(new SpinnerWaktuUI());
            setBorder(new BorderSpinner());
            setOpaque(false);
            rapikanEditor(this, getEditor());
        }

        @Override
        public void setEditor(JComponent editor) {
            super.setEditor(editor);
            rapikanEditor(this, editor);
        }

        @Override
        public void setBorder(Border border) {
            super.setBorder(border instanceof BorderSpinner ? border : new BorderSpinner());
        }
        @Override public void setOpaque(boolean opaque) { super.setOpaque(false); }
        @Override protected boolean isPaintingOrigin() { return true; }
        @Override public boolean isOptimizedDrawingEnabled() { return false; }
        @Override protected void paintBorder(Graphics g) { }
        @Override public void paint(Graphics g) { super.paint(g); super.paintBorder(g); }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(isEnabled() ? getBackground() : new Color(0xF7F7F7));
                g2.fill(new RoundRectangle2D.Float(.5f, .5f, getWidth() - 1, getHeight() - 1, 12, 12));
            } finally { g2.dispose(); }
        }

        @Override
        protected void paintChildren(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try { g2.clip(ComboBox.bentukIsi(getWidth(), getHeight())); super.paintChildren(g2); }
            finally { g2.dispose(); }
        }

        private static void rapikanEditor(final JSpinner owner, JComponent editor) {
            if (!(editor instanceof JSpinner.DefaultEditor)) return;
            editor.setOpaque(false);
            editor.setBorder(BorderFactory.createEmptyBorder());
            final JFormattedTextField field = ((JSpinner.DefaultEditor) editor).getTextField();
            if (!Boolean.TRUE.equals(field.getClientProperty(EDITOR_STYLE))) {
                field.putClientProperty(EDITOR_STYLE, Boolean.TRUE);
                field.addFocusListener(new java.awt.event.FocusAdapter() {
                    @Override public void focusGained(java.awt.event.FocusEvent e) { owner.repaint(); }
                    @Override public void focusLost(java.awt.event.FocusEvent e) { owner.repaint(); }
                });
                field.addPropertyChangeListener("UI", e -> {
                    if (field.getUI().getClass() != BasicFormattedTextFieldUI.class) {
                        field.setUI(new BasicFormattedTextFieldUI());
                    }
                    field.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 3));
                });
            }
            if (field.getUI().getClass() != BasicFormattedTextFieldUI.class) {
                field.setUI(new BasicFormattedTextFieldUI());
            }
            field.setOpaque(true);
            field.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 3));
            field.setBackground(Color.WHITE);
            field.setForeground(ComboBox.TEKS);
            field.setSelectionColor(ComboBox.PILIH_BG);
            field.setSelectedTextColor(ComboBox.PILIH_FG);
            field.setCaretColor(ComboBox.TEKS);
            field.setDisabledTextColor(ComboBox.TEKS_OFF);
        }
    }

    private static class BorderSpinner extends AbstractBorder {
        private static final long serialVersionUID = 1L;
        @Override public Insets getBorderInsets(Component c) { return new Insets(2, 3, 2, 3); }
        @Override public Insets getBorderInsets(Component c, Insets insets) { insets.set(2, 3, 2, 3); return insets; }
        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            JSpinner spinner = (JSpinner) c;
            Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            boolean aktif = focus != null && SwingUtilities.isDescendingFrom(focus, spinner);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(!spinner.isEnabled() ? new Color(0xD4D4D4) : aktif ? ComboBox.AKSEN : ComboBox.BORDER);
                g2.setStroke(new BasicStroke(1));
                g2.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, 12, 12));
            } finally { g2.dispose(); }
        }
    }

    private static class SpinnerWaktuUI extends BasicSpinnerUI {
        @Override protected Component createNextButton() { JButton b = new TombolSpinner(true); installNextButtonListeners(b); return b; }
        @Override protected Component createPreviousButton() { JButton b = new TombolSpinner(false); installPreviousButtonListeners(b); return b; }
        @Override protected JComponent createEditor() { JComponent ed = super.createEditor(); SpinnerWaktu.rapikanEditor(spinner, ed); return ed; }
    }

    private static class TombolSpinner extends JButton {
        private static final long serialVersionUID = 1L;
        private final boolean naik;
        TombolSpinner(boolean naik) {
            this.naik = naik;
            setName(naik ? "spinnerNaik" : "spinnerTurun");
            setPreferredSize(new Dimension(17, 10));
            setBorder(BorderFactory.createEmptyBorder());
            setContentAreaFilled(false); setBorderPainted(false); setFocusPainted(false);
            setFocusable(false); setOpaque(false); setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(naik ? "Naikkan waktu" : "Turunkan waktu");
        }
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(!isEnabled() ? new Color(0xF7F7F7) : getModel().isRollover() ? new Color(0xEEEEEE) : Color.WHITE);
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(ComboBox.PEMISAH); g2.drawLine(0, 0, 0, getHeight());
                if (!naik) g2.drawLine(0, 0, getWidth(), 0);
                g2.setColor(isEnabled() ? new Color(0x666666) : new Color(0xB8B8B8));
                g2.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                float x = getWidth() / 2f, y = getHeight() / 2f, sign = naik ? -1 : 1;
                Path2D path = new Path2D.Float(); path.moveTo(x - 2.5f, y - sign * 1.5f);
                path.lineTo(x, y + sign * 1.5f); path.lineTo(x + 2.5f, y - sign * 1.5f); g2.draw(path);
            } finally { g2.dispose(); }
        }
    }

    private static class TombolDatar extends JButton {
        private static final long serialVersionUID = 1L;
        boolean utama;
        protected Color warnaUtama() { return new Color(0x555555); }
        TombolDatar(String text) {
            super(text); setFont(FONT_KALENDER); setForeground(ComboBox.TEKS);
            setBorder(BorderFactory.createEmptyBorder(6, 9, 6, 9)); setContentAreaFilled(false);
            setFocusPainted(false); setRolloverEnabled(true); setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(utama ? warnaUtama()
                        : getModel().isRollover() || getModel().isPressed() ? new Color(0xEEEEEE) : Color.WHITE);
                int sisi = Math.min(getWidth(), getHeight());
                g2.fillRoundRect((getWidth() - sisi) / 2, (getHeight() - sisi) / 2, sisi, sisi, 8, 8);
            } finally { g2.dispose(); }
            setForeground(utama ? Color.WHITE : ComboBox.TEKS);
            super.paintComponent(g);

        }
    }

    private static class TombolHari extends TombolDatar {
        private static final long serialVersionUID = 1L;
        Calendar tanggal;
        boolean terpilih, hariIni, luarBulan;
        TombolHari() { super(""); setBorder(BorderFactory.createEmptyBorder(4, 1, 4, 1)); }
        @Override
        protected Color warnaUtama() { return new Color(0x2563EB); }
        @Override
        protected void paintComponent(Graphics g) {
            utama = terpilih; super.paintComponent(g);
            if (hariIni && !terpilih) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int sisi = Math.min(getWidth(), getHeight());
                    g2.setColor(new Color(0xAAAAAA));
                    g2.drawRoundRect((getWidth() - sisi) / 2 + 1, (getHeight() - sisi) / 2 + 1,
                            sisi - 3, sisi - 3, 8, 8);
                } finally { g2.dispose(); }
            }
        }
        @Override
        public void setForeground(Color fg) {
            super.setForeground(terpilih ? Color.WHITE : luarBulan ? new Color(0xB0B0B0) : fg);
        }
    }
}
