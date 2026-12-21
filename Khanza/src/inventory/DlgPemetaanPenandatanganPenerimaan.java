package inventory;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicTextFieldUI;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import inventory.PenerimaanPenandatanganStore.Loaded;
import inventory.PenerimaanPenandatanganStore.Mapping;
import inventory.PenerimaanPenandatanganStore.Pegawai;

/** Dialog modern terisolasi; tidak mengganti widget maupun LookAndFeel global Khanza. */
public final class DlgPemetaanPenandatanganPenerimaan extends JDialog {
    private final PenerimaanPenandatanganStore store;
    private final String user, defaultProfile;
    private final PemetaanPanel form;
    private SwingWorker<?, ?> worker;
    private Mapping result;
    private boolean saving;

    private DlgPemetaanPenandatanganPenerimaan(Window owner,
            PenerimaanPenandatanganStore store, String user, String report, String defaultProfile) {
        super(owner, "Pemetaan Penandatangan", ModalityType.APPLICATION_MODAL);
        this.store = store; this.user = user; this.defaultProfile = defaultProfile;
        setUndecorated(true);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        form = new PemetaanPanel(report, defaultProfile);
        form.onSave = this::save; form.onRetry = this::load; form.onClose = this::closeDialog;
        setContentPane(form);
        getRootPane().registerKeyboardAction(e -> {
            if (!form.hideSuggestions()) closeDialog();
        }, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { closeDialog(); }
        });
        MouseAdapter drag = new MouseAdapter() {
            private Point start;
            @Override public void mousePressed(MouseEvent e) { start = SwingUtilities.convertPoint(form.header, e.getPoint(), DlgPemetaanPenandatanganPenerimaan.this); }
            @Override public void mouseDragged(MouseEvent e) {
                if (start != null) setLocation(e.getXOnScreen() - start.x, e.getYOnScreen() - start.y);
            }
        };
        form.header.addMouseListener(drag); form.header.addMouseMotionListener(drag);
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1160, usable.width - 32), Math.min(580, usable.height - 32));
        setLocationRelativeTo(owner);
        load();
    }

    /** Null berarti batal/tutup; pemanggil tidak boleh melanjutkan cetak. Panggil di EDT. */
    public static Mapping pilih(Window owner, PenerimaanPenandatanganStore store,
            String user, String report, String defaultProfile) {
        if (!SwingUtilities.isEventDispatchThread())
            throw new IllegalStateException("Dialog pemetaan harus dibuka di event thread.");
        DlgPemetaanPenandatanganPenerimaan d =
                new DlgPemetaanPenandatanganPenerimaan(owner, store, user, report, defaultProfile);
        try { d.setVisible(true); return d.result; }
        finally { d.dispose(); }
    }

    private void load() {
        if (worker != null && !worker.isDone()) return;
        form.busy(true, "Memuat pemetaan dan daftar pejabat...");
        worker = new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception { return store.load(user, defaultProfile); }
            @Override protected void done() {
                if (!isDisplayable() || isCancelled()) return;
                try { form.loaded(get()); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); form.loadFailed(); }
                catch (ExecutionException e) { form.loadFailed(); showFailure(e.getCause()); }
                catch (CancellationException ignored) { }
            }
        };
        worker.execute();
    }

    private void save() {
        if (saving || !form.complete()) return;
        final Mapping input = form.mapping();
        form.hideSuggestions(); saving = true;
        form.busy(true, "Memeriksa pejabat dan menyimpan pemetaan...");
        form.cancel.setEnabled(false); form.close.setEnabled(false);
        worker = new SwingWorker<Mapping, Void>() {
            @Override protected Mapping doInBackground() throws Exception { return store.save(user, input); }
            @Override protected void done() {
                if (!isDisplayable()) return;
                saving = false; form.cancel.setEnabled(true); form.close.setEnabled(true);
                try { result = get(); dispose(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); form.busy(false, "Penyimpanan terhenti."); }
                catch (ExecutionException e) { form.busy(false, "Pemetaan belum tersimpan. Periksa pilihan atau muat ulang."); showFailure(e.getCause()); }
                catch (CancellationException e) { form.busy(false, "Penyimpanan dibatalkan."); }
            }
        };
        worker.execute();
    }

    private void showFailure(Throwable e) {
        String message = e == null ? "Proses database gagal." : e.getMessage();
        if (message == null) message = "Proses database gagal.";
        if (message.contains("rsaj_penerimaan_penandatangan") || message.contains("nama_manual_"))
            message = "Tabel pemetaan belum siap. Jalankan SQL upgrade rsaj_penerimaan_penandatangan_r2, lalu Muat Ulang.";
        JOptionPane.showMessageDialog(this, message, "Pemetaan belum dapat diproses", JOptionPane.WARNING_MESSAGE);
    }

    private void closeDialog() {
        if (saving) return; // Jangan menutup di tengah commit dan memberi kesan penyimpanan dibatalkan.
        if (worker != null) worker.cancel(true);
        result = null; dispose();
    }

    @Override public void dispose() {
        form.hideSuggestions(); form.stopTimers(); super.dispose();
    }
}

/** Komponen Swing standar dengan painting lokal; tinggi input tepat 30 logical pixel. */
final class PemetaanPanel extends JPanel {
    static final Color INK = new Color(15, 23, 42), MUTED = new Color(100, 116, 139),
            LINE = new Color(203, 213, 225), BLUE = new Color(37, 99, 235),
            PALE_BLUE = new Color(239, 246, 255), BACK = new Color(248, 250, 252);
    static final Font BODY = new Font(fontFamily(), Font.PLAIN, 13),
            BOLD = new Font(fontFamily(), Font.BOLD, 13), SMALL = new Font(fontFamily(), Font.PLAIN, 11);
    Runnable onSave = () -> {}, onRetry = () -> {}, onClose = () -> {};
    final JPanel header = new JPanel(new BorderLayout(12, 0));
    final ModernButton save = new ModernButton("Simpan & Cetak", true),
            cancel = new ModernButton("Batal", false), close = new ModernButton("\u00d7", false),
            retry = new ModernButton("Muat Ulang", false);
    final JComboBox<String> profile = new JComboBox<>(new String[]{PenerimaanPenandatanganStore.LAB, PenerimaanPenandatanganStore.FARMASI});
    final OfficerRow[] rows = new OfficerRow[3];
    final JLabel status = label("Memuat pemetaan...", MUTED);
    private final Map<String, Mapping> drafts = new LinkedHashMap<>();
    private boolean ready, changing, loading;
    private String currentProfile;

    PemetaanPanel(String report, String initialProfile) {
        super(new BorderLayout(0, 12));
        setBackground(Color.WHITE); setBorder(BorderFactory.createCompoundBorder(new SoftBorder(12, LINE), new EmptyBorder(16, 20, 16, 20)));
        currentProfile = initialProfile;
        drafts.put(PenerimaanPenandatanganStore.LAB, PenerimaanPenandatanganStore.defaults(PenerimaanPenandatanganStore.LAB));
        drafts.put(PenerimaanPenandatanganStore.FARMASI, PenerimaanPenandatanganStore.defaults(PenerimaanPenandatanganStore.FARMASI));
        JPanel top = transparent(new BorderLayout(0, 12));
        header.setOpaque(false);
        JPanel headings = transparent(new GridLayout(2, 1, 0, 3));
        JLabel title = label("Pemetaan Penandatangan", INK); title.setFont(BODY.deriveFont(Font.BOLD, 21f));
        headings.add(title); headings.add(label("Laporan penerimaan obat, alkes & BHP medis", MUTED));
        header.add(headings, BorderLayout.CENTER);
        close.setPreferredSize(new Dimension(30, 30)); close.setBorder(new EmptyBorder(0, 0, 0, 0)); close.setFont(BODY.deriveFont(22f)); close.setToolTipText("Tutup");
        JPanel closeBox = transparent(new FlowLayout(FlowLayout.RIGHT, 0, 0)); closeBox.add(close);
        header.add(closeBox, BorderLayout.EAST); top.add(header, BorderLayout.NORTH);
        JPanel meta = transparent(new GridBagLayout());
        styleCombo(profile); profile.setSelectedItem(initialProfile);
        profile.setPreferredSize(new Dimension(260, 30));
        GridBagConstraints mg = new GridBagConstraints(); mg.gridx = 0; mg.anchor = GridBagConstraints.WEST;
        mg.fill = GridBagConstraints.HORIZONTAL; meta.add(fieldBlock("Profil", profile), mg);
        ModernField reportField = new ModernField(50); reportField.setText(report); reportField.setEditable(false); reportField.setBackground(BACK);
        reportField.setPreferredSize(new Dimension(180, 30));
        mg.gridx = 1; mg.insets = new Insets(0, 20, 0, 0); meta.add(fieldBlock("Cetakan", reportField), mg);
        mg.gridx = 2; mg.weightx = 1; meta.add(Box.createHorizontalGlue(), mg);
        top.add(meta, BorderLayout.CENTER);
        JLabel info = label("Pemetaan terakhir dimuat sesuai pengguna dan profil.", new Color(30, 64, 175));
        info.setOpaque(true); info.setBackground(PALE_BLUE); info.setBorder(new EmptyBorder(8, 12, 8, 12));
        top.add(info, BorderLayout.SOUTH); add(top, BorderLayout.NORTH);

        JPanel body = transparent(new BorderLayout(0, 12));
        JPanel cards = transparent(new GridLayout(1, 3, 16, 0));
        String[] titles = {"Kabid Penunjang Medis", "Kepala Instalasi", "Wadir Medis & Keperawatan"};
        String[] positions = {"Kiri atas", "Kanan atas", "Tengah bawah"};
        for (int i = 0; i < 3; i++) {
            rows[i] = new OfficerRow(i + 1, titles[i], positions[i], this::changed);
            cards.add(rows[i]);
        }
        body.add(cards, BorderLayout.NORTH);
        JPanel helpers = transparent(new GridLayout(2, 1, 0, 4));
        JLabel hint = label("Ketik minimal 2 karakter untuk saran nama/NIK; nama yang tidak ada dapat diketik manual.", MUTED); hint.setFont(SMALL);
        JLabel hint2 = label("Jabatan dapat disesuaikan untuk Laboratorium atau Farmasi.", MUTED); hint2.setFont(SMALL);
        helpers.add(hint); helpers.add(hint2); body.add(helpers, BorderLayout.SOUTH);
        add(body, BorderLayout.CENTER);

        JPanel footer = transparent(new BorderLayout(0, 10));
        footer.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(12, 0, 0, 0)));
        status.setFont(SMALL); footer.add(status, BorderLayout.NORTH);
        JPanel actions = transparent(new BorderLayout());
        retry.setFont(SMALL); retry.setPreferredSize(new Dimension(100, 32)); retry.setToolTipText("Ambil ulang daftar pejabat dan pemetaan tersimpan");
        actions.add(retry, BorderLayout.WEST);
        JPanel right = transparent(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        cancel.setPreferredSize(new Dimension(86, 32)); save.setPreferredSize(new Dimension(164, 32));
        right.add(cancel); right.add(save); actions.add(right, BorderLayout.EAST); footer.add(actions, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);
        save.addActionListener(e -> onSave.run()); retry.addActionListener(e -> onRetry.run());
        cancel.addActionListener(e -> onClose.run()); close.addActionListener(e -> onClose.run());
        profile.addActionListener(e -> {
            if (changing || !ready || loading) return;
            drafts.put(currentProfile, mapping()); hideSuggestions();
            currentProfile = (String) profile.getSelectedItem(); showMapping(drafts.get(currentProfile));
        });
        showMapping(drafts.get(initialProfile)); busy(true, "Memuat pemetaan dan daftar pejabat...");
    }

    void loaded(Loaded loaded) {
        drafts.clear(); drafts.putAll(loaded.mappings);
        for (OfficerRow row : rows) row.name.catalog = loaded.pegawai;
        ready = true; changing = true; profile.setSelectedItem(loaded.profilTerakhir); changing = false;
        currentProfile = loaded.profilTerakhir; showMapping(drafts.get(currentProfile)); busy(false, null);
    }
    void loadFailed() { ready = false; busy(false, "Gagal memuat pemetaan. Periksa SQL instalasi dan koneksi, lalu Muat Ulang."); }
    void busy(boolean value, String message) {
        loading = value; profile.setEnabled(ready && !value); retry.setEnabled(!value);
        for (OfficerRow row : rows) { row.title.setEnabled(ready && !value); row.name.setEnabled(ready && !value); }
        if (message != null) status.setText(message); else changed();
        save.setEnabled(!value && complete());
    }
    boolean complete() {
        if (!ready || loading) return false;
        for (OfficerRow row : rows) if (row.title.getText().trim().isEmpty() || row.name.getText().trim().isEmpty()) return false;
        return true;
    }
    Mapping mapping() {
        String[] titles = new String[3], manual = new String[3]; Pegawai[] chosen = new Pegawai[3];
        for (int i = 0; i < 3; i++) {
            titles[i] = rows[i].title.getText().trim(); chosen[i] = rows[i].name.chosen;
            manual[i] = chosen[i] == null ? rows[i].name.getText().trim() : "";
        }
        return new Mapping(currentProfile, titles, chosen, manual);
    }
    private void showMapping(Mapping m) {
        changing = true;
        for (int i = 0; i < 3; i++) { rows[i].title.setText(m.jabatan(i)); rows[i].name.restore(m.pegawai(i), m.manual(i)); }
        changing = false; changed();
    }
    private void changed() {
        if (changing || loading) return;
        save.setEnabled(complete());
        if (ready) status.setText(complete() ? "Pemetaan lengkap. Simpan & Cetak untuk melanjutkan."
                : "Lengkapi 3 jabatan dan nama pejabat (dari daftar atau manual).");
    }
    boolean hideSuggestions() {
        boolean visible = false;
        for (OfficerRow row : rows) { visible |= row.name.popup.isVisible(); row.name.popup.setVisible(false); }
        return visible;
    }
    void stopTimers() { for (OfficerRow row : rows) row.name.timer.stop(); }

    private static String fontFamily() {
        String[] installed = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        for (String wanted : new String[]{"Segoe UI", "DejaVu Sans", "Arial"})
            for (String family : installed) if (wanted.equalsIgnoreCase(family)) return family;
        return Font.SANS_SERIF;
    }
    @Override public void paint(Graphics g) {
        Graphics2D p = (Graphics2D) g.create();
        p.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        super.paint(p); p.dispose();
    }

    static JLabel label(String text, Color color) {
        JLabel l = new JLabel(text); l.setForeground(color); l.setFont(BODY); return l;
    }
    static JPanel transparent(LayoutManager layout) { JPanel p = new JPanel(layout); p.setOpaque(false); return p; }
    private static JPanel fieldBlock(String title, JComponent input) {
        JPanel p = transparent(new BorderLayout(0, 6)); JLabel l = label(title, INK); l.setLabelFor(input);
        p.add(l, BorderLayout.NORTH); p.add(input, BorderLayout.CENTER); return p;
    }
    private static void styleCombo(JComboBox<String> combo) {
        combo.setFont(BODY); combo.setForeground(INK); combo.setBackground(Color.WHITE);
        combo.setBorder(new SoftBorder(8, LINE)); combo.setPreferredSize(new Dimension(200, 30));
        combo.setUI(new BasicComboBoxUI() {
            @Override public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean focus) {
                g.setColor(Color.WHITE); g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }
            @Override protected JButton createArrowButton() {
                JButton b = new ModernButton("\u2304", false); b.setBorder(new EmptyBorder(0, 0, 0, 0)); b.setPreferredSize(new Dimension(26, 26)); return b;
            }
        });
        combo.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean selected, boolean focus) {
                JLabel c = (JLabel) super.getListCellRendererComponent(l, v, i, selected, false);
                c.setBorder(new EmptyBorder(i < 0 ? 0 : 3, 10, i < 0 ? 0 : 3, 6)); c.setFont(BODY);
                c.setBackground(selected ? PALE_BLUE : Color.WHITE); c.setForeground(INK); return c;
            }
        });
    }

    private static void styleScroll(JScrollPane scroll) {
        JScrollBar bar = scroll.getVerticalScrollBar();
        bar.setPreferredSize(new Dimension(10, 0));
        bar.setUI(new BasicScrollBarUI() {
            @Override protected void configureScrollBarColors() { thumbColor = LINE; trackColor = BACK; }
            @Override protected JButton createDecreaseButton(int orientation) { return noArrow(); }
            @Override protected JButton createIncreaseButton(int orientation) { return noArrow(); }
            private JButton noArrow() {
                JButton b = new JButton(); b.setPreferredSize(new Dimension(0, 0));
                b.setMinimumSize(new Dimension(0, 0)); b.setMaximumSize(new Dimension(0, 0)); return b;
            }
            @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
                Graphics2D p = (Graphics2D) g.create();
                p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                p.setColor(LINE); p.fillRoundRect(r.x + 2, r.y + 2, Math.max(2, r.width - 4), Math.max(2, r.height - 4), 6, 6); p.dispose();
            }
        });
    }

    static final class OfficerRow extends JPanel {
        final ModernField title = new ModernField(150);
        final JLabel identity = label("Pilih saran atau ketik nama manual.", MUTED);
        final AutoField name;
        OfficerRow(int index, String heading, String position, Runnable changed) {
            super(new GridBagLayout()); setBackground(Color.WHITE);
            setBorder(BorderFactory.createCompoundBorder(new SoftBorder(10, LINE), new EmptyBorder(12, 12, 12, 12)));
            JPanel h = transparent(new BorderLayout(10, 0));
            JLabel number = label(String.format("%02d", index), BLUE); number.setFont(BOLD);
            h.add(number, BorderLayout.WEST);
            JLabel titleLabel = label(heading, INK); titleLabel.setFont(BOLD); titleLabel.setToolTipText(heading);
            JLabel pos = label("Posisi cetak: " + position.toLowerCase(Locale.ROOT), MUTED); pos.setFont(SMALL);
            JPanel captions = transparent(new GridLayout(2, 1, 0, 3)); captions.add(titleLabel); captions.add(pos);
            h.add(captions, BorderLayout.CENTER);
            identity.setFont(SMALL);
            name = new AutoField(identity, changed);
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0; g.weightx = 1; g.fill = GridBagConstraints.HORIZONTAL;
            g.gridy = 0; add(h, g);
            g.gridy = 1; g.insets = new Insets(12, 0, 0, 0); add(label("Jabatan pada cetakan", INK), g);
            g.gridy = 2; g.insets = new Insets(6, 0, 0, 0); add(title, g);
            g.gridy = 3; g.insets = new Insets(12, 0, 0, 0); add(label("Nama pejabat", INK), g);
            g.gridy = 4; g.insets = new Insets(6, 0, 0, 0); add(name, g);
            g.gridy = 5; add(identity, g);
            title.getDocument().addDocumentListener(listener(changed));
        }
    }

    /** Popup tetap menempel pada JTextField; edit setelah memilih membatalkan NIK lama. */
    static final class AutoField extends ModernField {
        List<Pegawai> catalog = Collections.emptyList();
        Pegawai chosen;
        final JPopupMenu popup = new JPopupMenu();
        final DefaultListModel<Pegawai> model = new DefaultListModel<>();
        final JList<Pegawai> list = new JList<>(model);
        final Timer timer;
        private final JScrollPane scroll;
        private final JLabel feedback = label("", MUTED), identity;
        private final Runnable changed;
        private boolean setting;

        AutoField(JLabel identity, Runnable changed) {
            super(150); this.identity = identity; this.changed = changed;
            setToolTipText("Ketik nama manual atau pilih saran nama/NIK dengan klik/panah lalu Enter.");
            popup.setLayout(new BorderLayout()); popup.setBorder(new SoftBorder(8, LINE));
            popup.setBackground(Color.WHITE); popup.setFocusable(false);
            feedback.setFont(SMALL); feedback.setBorder(new EmptyBorder(7, 10, 6, 10)); popup.add(feedback, BorderLayout.NORTH);
            list.setFocusable(false); list.setFont(BODY); list.setFixedCellHeight(42);
            list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION); list.setBackground(Color.WHITE);
            list.setCellRenderer(new OfficerRenderer());
            scroll = new JScrollPane(list); scroll.setBorder(null); scroll.setFocusable(false); styleScroll(scroll);
            scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            popup.add(scroll, BorderLayout.CENTER);
            JLabel keys = label("\u2191 \u2193 Navigasi     Enter Pilih     Esc Tutup", MUTED);
            keys.setFont(SMALL); keys.setBorder(new EmptyBorder(7, 10, 7, 10)); popup.add(keys, BorderLayout.SOUTH);
            timer = new Timer(160, e -> suggest()); timer.setRepeats(false);
            getDocument().addDocumentListener(listener(() -> {
                if (setting) return;
                chosen = null; manualHint(); changed.run();
                popup.setVisible(false);
                if (getText().trim().length() >= 2 && isEnabled()) timer.restart(); else timer.stop();
            }));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) {
                    // Ketiga input selalu terlihat dalam satu baris; tidak perlu scroll dialog.
                }
                @Override public void focusLost(FocusEvent e) { timer.stop(); popup.setVisible(false); }
            });
            addComponentListener(new ComponentAdapter() {
                @Override public void componentHidden(ComponentEvent e) { timer.stop(); popup.setVisible(false); }
            });
            list.addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    int index = list.locationToIndex(e.getPoint());
                    if (SwingUtilities.isLeftMouseButton(e) && index >= 0
                            && list.getCellBounds(index, index).contains(e.getPoint())) choose(model.get(index));
                }
            });
            bind(KeyEvent.VK_DOWN, () -> move(1)); bind(KeyEvent.VK_UP, () -> move(-1));
            bind(KeyEvent.VK_ENTER, () -> {
                if (popup.isVisible() && !model.isEmpty()) choose(list.getSelectedValue());
                else if (popup.isVisible()) { popup.setVisible(false); transferFocus(); }
                else suggest();
            });
            bind(KeyEvent.VK_ESCAPE, () -> popup.setVisible(false));
        }
        static List<Pegawai> matches(List<Pegawai> catalog, String query) {
            String key = query.trim().toLowerCase(Locale.ROOT);
            if (key.length() < 2) return Collections.emptyList();
            List<Pegawai> out = new ArrayList<>();
            for (Pegawai e : catalog) {
                if (e.nama.toLowerCase(Locale.ROOT).contains(key) || e.nik.toLowerCase(Locale.ROOT).contains(key)) {
                    out.add(e); if (out.size() == 20) break;
                }
            }
            return out;
        }
        void choose(Pegawai employee) {
            timer.stop(); popup.setVisible(false); setting = true; chosen = employee;
            setText(employee == null ? "" : employee.nama); setting = false;
            identity.setForeground(employee == null ? MUTED : new Color(21, 128, 61));
            identity.setText(employee == null ? "Pilih saran atau ketik nama manual."
                    : employee.nik + "  \u00b7  " + employee.jenjang + "  \u00b7  " + employee.jabatan);
            identity.setToolTipText(employee == null ? null : identity.getText()); changed.run();
        }
        void restore(Pegawai employee, String manual) {
            choose(employee);
            if (employee == null && manual != null && !manual.trim().isEmpty()) {
                setting = true; setText(manual.trim()); setting = false;
                manualHint(); changed.run();
            }
        }
        private void manualHint() {
            identity.setForeground(MUTED);
            identity.setText(getText().trim().isEmpty() ? "Pilih saran atau ketik nama manual."
                    : "Nama manual (tanpa NIK pegawai)");
            identity.setToolTipText(identity.getText());
        }
        private void suggest() {
            if (!isShowing() || !isFocusOwner() || !isEnabled() || getText().trim().length() < 2) return;
            model.clear(); for (Pegawai p : matches(catalog, getText())) model.addElement(p);
            feedback.setText(model.isEmpty() ? "Tidak ditemukan; nama ini dapat digunakan manual."
                    : "Pilih pejabat \u00b7 maksimal 20 saran");
            if (!model.isEmpty()) list.setSelectedIndex(0);
            Point screen = getLocationOnScreen();
            Rectangle bounds = getGraphicsConfiguration().getBounds();
            Insets inset = Toolkit.getDefaultToolkit().getScreenInsets(getGraphicsConfiguration());
            int bottom = bounds.y + bounds.height - inset.bottom - 6;
            PemetaanPanel owner = (PemetaanPanel) SwingUtilities.getAncestorOfClass(PemetaanPanel.class, this);
            // Sisakan tombol Batal/Simpan agar tetap dapat dijangkau saat popup terbuka.
            if (owner != null && owner.save.isShowing()) bottom = Math.min(bottom, owner.save.getLocationOnScreen().y - 6);
            int chrome = feedback.getPreferredSize().height + popup.getComponent(2).getPreferredSize().height
                    + popup.getInsets().top + popup.getInsets().bottom;
            int room = bottom - screen.y - getHeight();
            int visibleRows = Math.min(3, model.size());
            boolean above = room < chrome + (model.isEmpty() ? 0 : 42);
            if (!above && !model.isEmpty()) visibleRows = Math.min(visibleRows, Math.max(1, (room - chrome) / 42));
            int popupHeight = chrome + visibleRows * 42;
            scroll.setPreferredSize(new Dimension(Math.max(180, getWidth() - 4), visibleRows * 42));
            popup.setPopupSize(getWidth(), popupHeight);
            popup.show(this, 0, above ? -popupHeight : getHeight());
        }
        private void move(int delta) {
            if (!popup.isVisible()) { suggest(); return; }
            if (model.isEmpty()) return;
            int index = Math.max(0, Math.min(model.size() - 1, list.getSelectedIndex() + delta));
            list.setSelectedIndex(index); list.ensureIndexIsVisible(index);
        }
        private void bind(int key, Runnable action) {
            String name = "pemetaan." + key;
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key, 0), name);
            getActionMap().put(name, new AbstractAction() {
                @Override public void actionPerformed(ActionEvent e) { action.run(); }
            });
        }
    }

    private static final class OfficerRenderer extends JPanel implements ListCellRenderer<Pegawai> {
        final JLabel name = label("", INK), detail = label("", MUTED), role = label("", BLUE);
        OfficerRenderer() {
            super(new BorderLayout(8, 0)); setBorder(new EmptyBorder(4, 10, 4, 10));
            name.setFont(BOLD); detail.setFont(SMALL); role.setFont(SMALL);
            JPanel text = transparent(new GridLayout(2, 1)); text.add(name); text.add(detail);
            add(text, BorderLayout.CENTER); add(role, BorderLayout.EAST);
        }
        @Override public Component getListCellRendererComponent(JList<? extends Pegawai> list,
                Pegawai e, int index, boolean selected, boolean focus) {
            name.setText(e.nama); detail.setText(e.nik + " \u00b7 " + e.jabatan); role.setText(e.jenjang);
            setBackground(selected ? new Color(219, 234, 254) : Color.WHITE); return this;
        }
    }

    static class ModernField extends JTextField {
        ModernField(int max) {
            setUI(new BasicTextFieldUI()); setFont(BODY); setForeground(INK); setBackground(Color.WHITE);
            setOpaque(false); setBorder(new SoftBorder(8, LINE)); setSelectionColor(new Color(191, 219, 254));
            setCaretColor(BLUE); setPreferredSize(new Dimension(240, 30)); setMinimumSize(new Dimension(80, 30));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            ((AbstractDocument) getDocument()).setDocumentFilter(new DocumentFilter() {
                @Override public void insertString(FilterBypass fb, int offset, String s, AttributeSet a) throws BadLocationException {
                    replace(fb, offset, 0, s, a);
                }
                @Override public void replace(FilterBypass fb, int offset, int length, String s, AttributeSet a) throws BadLocationException {
                    String text = s == null ? "" : s.replace('\n', ' ').replace('\r', ' ');
                    if (fb.getDocument().getLength() - length + text.length() <= max) fb.replace(offset, length, text, a);
                }
            });
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D p = (Graphics2D) g.create(); p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            p.setColor(isEnabled() ? getBackground() : BACK); p.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8); p.dispose(); super.paintComponent(g);
        }
    }

    static final class ModernButton extends JButton {
        private final boolean primary;
        ModernButton(String text, boolean primary) {
            super(text); this.primary = primary; setUI(new BasicButtonUI()); setFont(BODY);
            setOpaque(false); setContentAreaFilled(false); setBorder(new EmptyBorder(5, 10, 5, 10)); setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); setRolloverEnabled(true);
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D p = (Graphics2D) g.create(); p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color bg = primary ? (isEnabled() ? BLUE : new Color(219, 234, 254)) : (getModel().isRollover() ? BACK : Color.WHITE);
            p.setColor(bg); p.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
            if (!primary || hasFocus()) { p.setColor(hasFocus() ? BLUE : LINE); p.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8); }
            p.dispose(); setForeground(primary && isEnabled() ? Color.WHITE : (isEnabled() ? INK : MUTED)); super.paintComponent(g);
        }
    }

    static final class SoftBorder extends AbstractBorder {
        private final int radius; private final Color color;
        SoftBorder(int radius, Color color) { this.radius = radius; this.color = color; }
        @Override public Insets getBorderInsets(Component c) { return new Insets(4, 10, 4, 10); }
        @Override public Insets getBorderInsets(Component c, Insets i) { i.set(4, 10, 4, 10); return i; }
        @Override public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D p = (Graphics2D) g.create(); p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            p.setColor(c.hasFocus() ? BLUE : color); p.setStroke(new BasicStroke(c.hasFocus() ? 1.5f : 1f));
            p.draw(new RoundRectangle2D.Float(x + 0.75f, y + 0.75f, width - 1.5f, height - 1.5f, radius, radius)); p.dispose();
        }
    }
    static DocumentListener listener(Runnable action) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { action.run(); }
            @Override public void removeUpdate(DocumentEvent e) { action.run(); }
            @Override public void changedUpdate(DocumentEvent e) { action.run(); }
        };
    }
}
