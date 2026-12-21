package widget;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.KeyEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.HierarchyBoundsAdapter;
import java.beans.PropertyChangeListener;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.InputMap;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.plaf.ActionMapUIResource;
import javax.swing.plaf.InputMapUIResource;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JScrollBar;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.ListCellRenderer;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import javax.swing.plaf.basic.BasicTextFieldUI;
import javax.swing.JTextField;
import javax.swing.plaf.basic.BasicComboBoxEditor;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.ComboPopup;
import javax.swing.event.ListDataEvent;
import javax.swing.event.ListDataListener;

@SuppressWarnings({"rawtypes", "unchecked"})
public final class ComboBox extends JComboBox {
    private static final long serialVersionUID = 2L;
    static final Color AKSEN     = new Color(0x858585);
    static final Color BORDER    = new Color(0xB4B4B4);
    static final Color HOVER     = new Color(0x8C8C8C);
    static final Color PEMISAH   = new Color(0xE2E2E2);
    static final Color TINT      = new Color(0xEFEFEF);
    static final Color TEKS      = new Color(50, 50, 50);
    static final Color TEKS_OFF  = new Color(0x8A8A8A);
    static final Color PILIH_BG  = new Color(0xE9E9E9);
    static final Color PILIH_FG  = new Color(0x333333);
    static final int   RADIUS    = 6;

    private boolean hover;
    private boolean lebarTerjadwal;
    private int lebarForm = -1;

    public ComboBox() {
        super();
        setFont(new Font("Tahoma", Font.PLAIN, 11));
        setBackground(Color.WHITE);
        setForeground(TEKS);
        setOpaque(false);
        setBorder(new BorderModern());
        setRenderer(new RendererItem());
        setMaximumRowCount(12);

        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) { hover = true; repaint(); }

            @Override
            public void mouseExited(MouseEvent e) { hover = false; repaint(); }
        };
        addMouseListener(m);
        for (Component c : getComponents()) {
            c.addMouseListener(m);
        }
        FocusAdapter f = new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) { repaint(); }

            @Override
            public void focusLost(FocusEvent e) { repaint(); }
        };
        addFocusListener(f);
        getEditor().getEditorComponent().addFocusListener(f);
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & (HierarchyEvent.PARENT_CHANGED | HierarchyEvent.SHOWING_CHANGED)) != 0)
                jadwalkanLebar();
        });
        addHierarchyBoundsListener(new HierarchyBoundsAdapter() {
            @Override public void ancestorResized(HierarchyEvent e) { jadwalkanLebar(); }
        });
    }

    // Ukuran pilihan berasal dari renderer/model dan cache bawaan Swing,
    // bukan perkiraan jumlah karakter atau query tambahan.
    private int lebarIsi() {
        if (getUI() == null) return 0;
        int width = getUI().getMinimumSize(this).width;
        return getUI() instanceof ModernComboUI ? Math.max(width, ((ModernComboUI) getUI()).lebarPilihan()) : width;
    }

    @Override public Dimension getPreferredSize() {
        Dimension d = new Dimension(super.getPreferredSize());
        d.width = Math.max(d.width, lebarIsi());
        return d;
    }

    @Override public Dimension getMinimumSize() {
        Dimension d = new Dimension(super.getMinimumSize());
        d.width = Math.max(d.width, lebarIsi());
        return d;
    }

    private int lebarAman(int x, int y, int width, int height) {
        Container parent = getParent();
        if (parent == null || parent.getWidth() <= 0) return width;
        // Layout manager lain memakai preferred/minimum size. Jangan melawan
        // batas GridLayout/GroupLayout dengan menggeser komponen tetangga.
        if (parent.getLayout() != null && !parent.getLayout().getClass().getName()
                .equals("org.netbeans.lib.awtextra.AbsoluteLayout")) return width;
        int batas = parent.getWidth() - parent.getInsets().right - x;
        for (Component sibling : parent.getComponents()) {
            if (sibling == this || !sibling.isVisible()) continue;
            Rectangle b = sibling.getBounds();
            if (b.x > x && b.y < y + height && b.y + b.height > y)
                batas = Math.min(batas, b.x - x - 2);
        }
        return Math.max(width, Math.min(lebarIsi(), Math.max(0, batas)));
    }

    @Override public void setBounds(int x, int y, int width, int height) {
        lebarForm = width;
        super.setBounds(x, y, lebarAman(x, y, width, height), height);
    }

    private void jadwalkanLebar() {
        if (lebarTerjadwal) return;
        lebarTerjadwal = true;
        SwingUtilities.invokeLater(() -> {
            lebarTerjadwal = false;
            if (lebarForm >= 0 && getParent() != null) {
                int width = lebarAman(getX(), getY(), lebarForm, getHeight());
                if (width != getWidth()) super.setBounds(getX(), getY(), width, getHeight());
            }
            revalidate(); repaint();
        });
    }

    @Override
    public void updateUI() {
        setUI(new ModernComboUI());
        setOpaque(false);
        setBorder(new BorderModern());
    }

    private boolean fokus() {
        if (!isEnabled()) {
            return false;
        }
        return isFocusOwner() || (isEditable() && getEditor().getEditorComponent().isFocusOwner());
    }

    // Bingkai milik widget tidak boleh diganti lagi oleh LAF atau border
    // persegi yang tersimpan pada kode form NetBeans.
    @Override
    public void setBorder(Border border) {
        super.setBorder(border instanceof BorderModern ? border : new BorderModern());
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

    private class BorderModern extends AbstractBorder {
        private static final long serialVersionUID = 1L;

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                float arc = RADIUS * 2f;
                boolean f = fokus() || isPopupVisible();

                Color garis = !isEnabled() ? new Color(0xD4D4D4)
                        : f ? AKSEN
                        : hover ? HOVER
                        : BORDER;
                g2.setColor(garis);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new RoundRectangle2D.Float(x + .5f, y + .5f, w - 1, h - 1, arc, arc));
            } finally {
                g2.dispose();
            }
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(2, 3, 2, 3);
        }

        @Override
        public Insets getBorderInsets(Component c, Insets insets) {
            insets.set(2, 3, 2, 3);
            return insets;
        }
    }

    private static class RendererItem extends DefaultListCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList list, Object value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, false);
            // Pilihan tertutup perlu ringkas agar nilai dua digit muat di 40px.
            // Daftar dropdown tetap memakai padding yang lebih lega.
            int pad = index < 0 ? 3 : 6;
            setBorder(BorderFactory.createEmptyBorder(0, pad, 0, pad));
            if (index >= 0) {
                setOpaque(true);
                setBackground(isSelected ? PILIH_BG : Color.WHITE);
                setForeground(isSelected ? PILIH_FG : TEKS);
            }
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            d.height = Math.max(d.height, 22);
            return d;
        }
    }


    static class ModernComboUI extends BasicComboBoxUI {

        private int lebarPilihan() {
            if (comboBox == null || listBox == null || comboBox.getRenderer() == null) return 0;
            Component value = comboBox.getRenderer().getListCellRendererComponent(
                    listBox, comboBox.getSelectedItem(), -1, false, false);
            value.setFont(comboBox.getFont());
            Insets insets = comboBox.getInsets();
            return value.getPreferredSize().width + insets.left + insets.right
                    + (arrowButton == null ? 14 : arrowButton.getPreferredSize().width);
        }

        private void ukuranBerubah() {
            if (comboBox instanceof ComboBox) ((ComboBox) comboBox).jadwalkanLebar();
        }

        @Override protected ListDataListener createListDataListener() {
            final ListDataListener base = super.createListDataListener();
            return new ListDataListener() {
                @Override public void intervalAdded(ListDataEvent e) { base.intervalAdded(e); ukuranBerubah(); }
                @Override public void intervalRemoved(ListDataEvent e) { base.intervalRemoved(e); ukuranBerubah(); }
                @Override public void contentsChanged(ListDataEvent e) { base.contentsChanged(e); ukuranBerubah(); }
            };
        }

        @Override protected PropertyChangeListener createPropertyChangeListener() {
            final PropertyChangeListener base = super.createPropertyChangeListener();
            return e -> {
                base.propertyChange(e);
                String name = e.getPropertyName();
                if ("model".equals(name) || "font".equals(name) || "renderer".equals(name)
                        || "prototypeDisplayValue".equals(name) || "editable".equals(name)) ukuranBerubah();
            };
        }

        private static final String NEXT = "khanzaPilihBerikut";
        private static final String PREV = "khanzaPilihSebelum";

        private static final InputMap PETA_TOMBOL = buatPetaTombol();
        private static final Navigasi AKSI_NEXT = new Navigasi(1);
        private static final Navigasi AKSI_PREV = new Navigasi(-1);

        private static InputMap buatPetaTombol() {
            InputMap m = new InputMapUIResource();
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "hidePopup");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0), "pageUpPassThrough");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN, 0), "pageDownPassThrough");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_HOME, 0), "homePassThrough");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_END, 0), "endPassThrough");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), NEXT);
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_KP_DOWN, 0), NEXT);
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), PREV);
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_KP_UP, 0), PREV);
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, KeyEvent.ALT_DOWN_MASK), "togglePopup");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_KP_DOWN, KeyEvent.ALT_DOWN_MASK), "togglePopup");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, KeyEvent.ALT_DOWN_MASK), "togglePopup");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_KP_UP, KeyEvent.ALT_DOWN_MASK), "togglePopup");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "spacePopup");
            m.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "enterPressed");
            return m;
        }

        @Override
        protected void installKeyboardActions() {
            super.installKeyboardActions();
            SwingUtilities.replaceUIInputMap(comboBox, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, PETA_TOMBOL);
            ActionMap am = new ActionMapUIResource();
            am.put(NEXT, AKSI_NEXT);
            am.put(PREV, AKSI_PREV);
            am.setParent(SwingUtilities.getUIActionMap(comboBox));   // aksi bawaan Basic tetap ada
            SwingUtilities.replaceUIActionMap(comboBox, am);
        }

        private static final class Navigasi extends AbstractAction {

            private static final long serialVersionUID = 1L;
            private final int arah;

            Navigasi(int arah) {
                this.arah = arah;
            }

            @Override
            public void actionPerformed(ActionEvent e) {
                if (!(e.getSource() instanceof JComboBox)) {
                    return;
                }
                JComboBox c = (JComboBox) e.getSource();
                int n = c.getItemCount();
                if (n == 0 || !c.isEnabled()) {
                    return;
                }
                int awal = c.getSelectedIndex();
                if (c.isPopupVisible() && c.getUI() instanceof ModernComboUI) {
                    int sorot = ((ModernComboUI) c.getUI()).listBox.getSelectedIndex();
                    if (sorot >= 0) {
                        awal = sorot;
                    }
                }
                int baru = awal < 0 ? (arah > 0 ? 0 : n - 1) : Math.max(0, Math.min(n - 1, awal + arah));
                if (baru != c.getSelectedIndex()) {
                    c.setSelectedIndex(baru);
                }
                if (c.isPopupVisible() && c.getUI() instanceof ModernComboUI) {
                    JList l = ((ModernComboUI) c.getUI()).listBox;
                    l.setSelectedIndex(baru);
                    l.ensureIndexIsVisible(baru);
                }
            }
        }

        @Override
        protected JButton createArrowButton() {
            JButton b = new TombolPanah() {
                private static final long serialVersionUID = 1L;
                @Override public Dimension getPreferredSize() { return new Dimension(14, 20); }
            };
            b.setName("ComboBox.arrowButton");
            return b;
        }

        @Override
        public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
        }

        @Override
        public void paintCurrentValue(Graphics g, Rectangle bounds, boolean hasFocus) {
            ListCellRenderer r = comboBox.getRenderer();
            Component c = r.getListCellRendererComponent(listBox, comboBox.getSelectedItem(), -1, false, false);
            c.setFont(comboBox.getFont());
            c.setForeground(comboBox.isEnabled() ? comboBox.getForeground() : TEKS_OFF);
            c.setBackground(comboBox.getBackground());
            if (c instanceof JComponent) {
                ((JComponent) c).setOpaque(false);
            }
            currentValuePane.paintComponent(g, c, comboBox,
                    bounds.x, bounds.y, bounds.width, bounds.height, c instanceof JComponent);
        }

        @Override
        protected ComboPopup createPopup() {
            BasicComboPopup p = new BasicComboPopup(comboBox) {
                private static final long serialVersionUID = 1L;

                @Override protected Rectangle computePopupBounds(int x, int y, int w, int h) {
                    int isi = Math.max(ModernComboUI.this.getDisplaySize().width + 6 + 2,
                            ModernComboUI.this.lebarPilihan() + 2);
                    if (scroller.getVerticalScrollBar() != null)
                        isi += scroller.getVerticalScrollBar().getPreferredSize().width;
                    int width = Math.max(w, isi);
                    if (comboBox.getGraphicsConfiguration() != null) {
                        java.awt.GraphicsConfiguration config = comboBox.getGraphicsConfiguration();
                        Insets layar = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(config);
                        width = Math.min(width, config.getBounds().width - layar.left - layar.right);
                    }
                    return super.computePopupBounds(x, y, width, h);
                }

                @Override
                protected JScrollPane createScroller() {
                    JScrollPane sp = super.createScroller();
                    if (sp.getVerticalScrollBar() != null) {
                        sp.getVerticalScrollBar().setUI(new PopupScrollBarUI());
                    }
                    sp.setBorder(BorderFactory.createEmptyBorder());
                    return sp;
                }
            };
            p.setBorder(BorderFactory.createLineBorder(BORDER));
            return p;
        }

        @Override
        protected void installDefaults() {
            super.installDefaults();
            squareButton = false;
            padding = new Insets(0, 0, 0, 0);
        }

        @Override
        protected javax.swing.ComboBoxEditor createEditor() {
            return new EditorBulat();
        }
    }

    // Editor tetap memakai TextUI dasar: tema Windows/Nimbus tidak lagi
    // menambahkan skin/bingkai kotak di dalam bingkai widget yang bulat.
    private static class EditorBulat extends BasicComboBoxEditor implements javax.swing.plaf.UIResource {
        @Override
        protected JTextField createEditorComponent() {
            JTextField field = new FieldTanpaBingkai();
            field.setColumns(9);
            field.setOpaque(true);
            field.setBackground(Color.WHITE);
            field.setSelectionColor(PILIH_BG);
            field.setSelectedTextColor(PILIH_FG);
            field.setCaretColor(TEKS);
            field.setDisabledTextColor(TEKS_OFF);
            return field;
        }
    }

    private static class FieldTanpaBingkai extends JTextField {
        private static final long serialVersionUID = 1L;
        @Override
        public void updateUI() { setUI(new BasicTextFieldUI()); }
        @Override
        public void setBorder(Border border) {
            super.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 2));
        }
        @Override
        protected void paintBorder(Graphics g) { }
    }

    static RoundRectangle2D bentukIsi(int width, int height) {
        return new RoundRectangle2D.Float(1.5f, 1.5f,
                Math.max(0, width - 3), Math.max(0, height - 3), 10, 10);
    }

    static void lukisLatar(JComboBox c, Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(c.isEnabled() ? c.getBackground() : new Color(0xF7F7F7));
            g2.fill(new RoundRectangle2D.Float(.5f, .5f, c.getWidth() - 1, c.getHeight() - 1, 12, 12));
        } finally { g2.dispose(); }
    }

    static class TombolPanah extends JButton {
        private static final long serialVersionUID = 1L;

        TombolPanah() {
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFocusable(false);
            setOpaque(true);
            setRolloverEnabled(true);
            setBorder(BorderFactory.createEmptyBorder());
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(20, 20);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                Component parent = getParent();
                boolean aktif = parent == null || parent.isEnabled();
                g2.setColor(aktif && parent != null ? parent.getBackground() : new Color(0xF7F7F7));
                g2.fillRect(0, 0, w, h);

                if (aktif && getModel().isRollover()) {
                    g2.setColor(TINT);
                    g2.fill(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, RADIUS * 2f - 3, RADIUS * 2f - 3));
                }

                g2.setColor(PEMISAH);
                g2.drawLine(0, 3, 0, h - 4);

                float cx = w / 2f + 0.5f;
                float cy = h / 2f + 0.5f;
                Path2D chevron = new Path2D.Float();
                chevron.moveTo(cx - 4, cy - 2);
                chevron.lineTo(cx, cy + 2);
                chevron.lineTo(cx + 4, cy - 2);
                g2.setColor(aktif ? new Color(0x666666) : new Color(0xB8B8B8));
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(chevron);
            } finally {
                g2.dispose();
            }
        }
    }

    /** Scrollbar popup mandiri: tidak memerlukan perubahan widget.ScrollPane RSAJJP. */
    private static class PopupScrollBarUI extends BasicScrollBarUI {
        private static final Color TRACK = new Color(0xF6F6F6);

        @Override
        protected void configureScrollBarColors() {
            super.configureScrollBarColors();
            trackColor = TRACK;
            thumbColor = new Color(0xC5C5C5);
        }

        @Override
        public Dimension getPreferredSize(JComponent c) {
            return scrollbar.getOrientation() == JScrollBar.VERTICAL
                    ? new Dimension(11, 48) : new Dimension(48, 11);
        }

        @Override
        protected JButton createDecreaseButton(int orientation) {
            return tombolKosong();
        }

        @Override
        protected JButton createIncreaseButton(int orientation) {
            return tombolKosong();
        }

        private static JButton tombolKosong() {
            JButton b = new JButton();
            Dimension nol = new Dimension(0, 0);
            b.setPreferredSize(nol);
            b.setMinimumSize(nol);
            b.setMaximumSize(nol);
            b.setFocusable(false);
            b.setBorderPainted(false);
            b.setContentAreaFilled(false);
            return b;
        }

        @Override
        protected Dimension getMinimumThumbSize() {
            return new Dimension(24, 24);
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            g.setColor(trackColor);
            g.fillRect(r.x, r.y, r.width, r.height);
            g.setColor(new Color(0xE6E6E6));
            if (scrollbar.getOrientation() == JScrollBar.VERTICAL) {
                g.drawLine(r.x, r.y, r.x, r.y + r.height - 1);
            } else {
                g.drawLine(r.x, r.y, r.x + r.width - 1, r.y);
            }
        }

        @Override
        protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty() || !scrollbar.isEnabled()) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int tebal = isDragging || isThumbRollover() ? 8 : 6;
                g2.setColor(isDragging ? AKSEN : isThumbRollover() ? new Color(0xA8A8A8) : thumbColor);
                if (scrollbar.getOrientation() == JScrollBar.VERTICAL) {
                    int x = r.x + (r.width - tebal) / 2 + 1;
                    g2.fillRoundRect(x, r.y + 2, tebal, r.height - 4, tebal, tebal);
                } else {
                    int y = r.y + (r.height - tebal) / 2 + 1;
                    g2.fillRoundRect(r.x + 2, y, r.width - 4, tebal, tebal, tebal);
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        protected void setThumbRollover(boolean active) {
            boolean lama = isThumbRollover();
            super.setThumbRollover(active);
            if (lama != active) {
                scrollbar.repaint();
            }
        }
    }
}
