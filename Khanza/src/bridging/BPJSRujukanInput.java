package bridging;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JComboBox;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.border.AbstractBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.ComboPopup;
import javax.swing.text.BadLocationException;
import javax.swing.text.View;

final class BPJSRujukanInput {
    private static final int ARC = 11;
    private static final Color LINE = new Color(203, 213, 225);
    private static final Color FOCUS = new Color(96, 165, 250);
    private static final Color DISABLED = new Color(248, 250, 252);

    private BPJSRujukanInput() {}

    static void dropdown(JComboBox<?> input) {
        dropdown(input, ARC, LINE, FOCUS, DISABLED);
    }

    static void dropdown(JComboBox<?> input, int arc, Color border, Color focus, Color disabled) {
        input.setUI(new RoundedComboUI(arc, border, focus, disabled));
        input.setOpaque(false);
        input.setBorder(BorderFactory.createEmptyBorder(1, 8, 1, 4));
    }

    static void bingkai(JComponent control, int top, int left, int bottom, int right) {
        control.setOpaque(false);
        control.setBorder(new RoundedBorder(top, left, bottom, right));
    }

    static JScrollPane catatan(JTextArea area) {
        area.setOpaque(false);
        JScrollPane scroll = new JScrollPane(area, JScrollPane.VERTICAL_SCROLLBAR_NEVER,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER) {
            @Override public Dimension getPreferredSize() {
                return new Dimension(160, tinggiCatatan(area, getWidth()));
            }
        };
        scroll.setOpaque(false);
        scroll.setWheelScrollingEnabled(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBackground(area.getBackground());
        scroll.setBorder(new RoundedBorder(1, 1, 1, 1));
        area.getDocument().addDocumentListener(onChange(() -> {
            scroll.revalidate();
            if (area.isFocusOwner()) {
                SwingUtilities.invokeLater(() -> tampilkanKursor(scroll, area));
            }
        }));
        scroll.addComponentListener(new ComponentAdapter() {
            private int lebar;

            @Override public void componentResized(ComponentEvent event) {
                if (lebar != scroll.getWidth()) {
                    lebar = scroll.getWidth();
                    scroll.revalidate();
                }
            }
        });
        area.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { scroll.repaint(); }
            @Override public void focusLost(FocusEvent event) { scroll.repaint(); }
        });
        return scroll;
    }

    static int tinggiCatatan(JTextArea area, int lebarScroll) {
        Insets dalam = area.getInsets();
        int tinggi = area.getFontMetrics(area.getFont()).getHeight() * area.getLineCount();
        int lebar = lebarScroll - 2 - dalam.left - dalam.right;
        if (lebar > 0) {
            View root = area.getUI().getRootView(area);
            root.setSize(lebar, Integer.MAX_VALUE);
            tinggi = (int) Math.ceil(root.getPreferredSpan(View.Y_AXIS));
        }
        return tinggi + 2 + dalam.top + dalam.bottom;
    }

    private static void tampilkanKursor(JScrollPane scroll, JTextArea area) {
        if (!area.isShowing() || !area.isFocusOwner()) return;
        try {
            java.awt.geom.Rectangle2D posisi = area.modelToView2D(area.getCaretPosition());
            if (posisi != null) {
                Rectangle target = SwingUtilities.convertRectangle(area, posisi.getBounds(), scroll);
                scroll.scrollRectToVisible(target);
            }
        } catch (BadLocationException ignored) {
            // Satu perubahan dokumen lain mungkin sudah memindahkan kursor.
        }
    }

    static DocumentListener onChange(Runnable action) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { action.run(); }
            @Override public void removeUpdate(DocumentEvent event) { action.run(); }
            @Override public void changedUpdate(DocumentEvent event) { action.run(); }
        };
    }

    private static void paintFrame(Graphics graphics, JComponent control, int x, int y,
            int width, int height, int arc, Color border, Color disabled) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D shape = new RoundRectangle2D.Float(x + .5f, y + .5f,
                    width - 1f, height - 1f, arc, arc);
            g.setColor(control.isEnabled() ? control.getBackground() : disabled);
            g.fill(shape);
            g.setColor(border);
            g.draw(shape);
        } finally {
            g.dispose();
        }
    }

    // Swing paints the border before the children of an input composite.
    private static final class RoundedBorder extends AbstractBorder {
        private final Insets padding;

        RoundedBorder(int top, int left, int bottom, int right) {
            padding = new Insets(top, left, bottom, right);
        }

        @Override public Insets getBorderInsets(Component c, Insets insets) {
            insets.set(padding.top, padding.left, padding.bottom, padding.right);
            return insets;
        }

        @Override public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Component fokus = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            boolean fokusDiDalam = fokus != null && (fokus == c || SwingUtilities.isDescendingFrom(fokus, c));
            paintFrame(g, (JComponent) c, x, y, width, height, ARC, fokusDiDalam ? FOCUS : LINE, DISABLED);
        }
    }

    private static final class RoundedComboUI extends BasicComboBoxUI {
        private final int arc;
        private final Color border, focus, disabled;

        RoundedComboUI(int arc, Color border, Color focus, Color disabled) {
            this.arc = arc;
            this.border = border;
            this.focus = focus;
            this.disabled = disabled;
        }

        @Override protected JButton createArrowButton() {
            JButton arrow = new JButton() {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    try {
                        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(isEnabled() ? new Color(71, 85, 105) : new Color(148, 163, 184));
                        int x = getWidth() / 2;
                        int y = getHeight() / 2;
                        g.drawLine(x - 4, y - 2, x, y + 2);
                        g.drawLine(x, y + 2, x + 4, y - 2);
                    } finally {
                        g.dispose();
                    }
                }
            };
            arrow.setBorderPainted(false);
            arrow.setContentAreaFilled(false);
            arrow.setFocusable(false);
            arrow.setOpaque(false);
            arrow.setPreferredSize(new Dimension(20, 20));
            return arrow;
        }

        @Override public void paint(Graphics graphics, JComponent control) {
            paintFrame(graphics, control, 0, 0, control.getWidth(), control.getHeight(), arc,
                    comboBox.hasFocus() || isPopupVisible(comboBox) ? focus : border, disabled);
            super.paint(graphics, control);
        }

        @Override public void paintCurrentValueBackground(Graphics graphics, Rectangle bounds, boolean focus) {
            // The combo frame already paints the background for the selected row.
        }

        @Override public void paintCurrentValue(Graphics graphics, Rectangle bounds, boolean focus) {
            Component value = comboBox.getRenderer().getListCellRendererComponent(listBox,
                    comboBox.getSelectedItem(), -1, false, false);
            value.setFont(comboBox.getFont());
            value.setForeground(comboBox.isEnabled() ? comboBox.getForeground() : new Color(100, 116, 139));
            value.setBackground(comboBox.isEnabled() ? comboBox.getBackground() : disabled);
            currentValuePane.paintComponent(graphics, value, comboBox,
                    bounds.x, bounds.y, bounds.width, bounds.height, true);
        }

        @Override protected ComboPopup createPopup() {
            return new BasicComboPopup(comboBox) {
                {
                    setOpaque(false);
                    setBorder(new RoundedBorder(3, 3, 3, 3));
                    setBackground(Color.WHITE);
                    scroller.setOpaque(false);
                    scroller.getViewport().setOpaque(false);
                }
            };
        }
    }
}
