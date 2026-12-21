package widget;

import java.awt.*;
import java.awt.font.*;
import java.awt.geom.*;
import java.beans.PropertyChangeListener;
import java.io.IOException;
import java.io.StringReader;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.ToolTipUI;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.html.*;
import javax.swing.text.html.parser.ParserDelegator;

/** Tooltip ringkas RSAJJP: hanya keterangan, Segoe UI normal, dan pembungkusan teks. */
public final class ToolTipInformasiUI extends ToolTipUI {
    public static final String TITLE = "rsajjp.tooltip.title";
    public static final String DESCRIPTION = "rsajjp.tooltip.description";
    private static final String ARROW_TOP = "rsajjp.tooltip.arrowTop";
    private static final String ARROW_X = "rsajjp.tooltip.arrowX";
    private static final String ARROW_SIDE = "rsajjp.tooltip.arrowSide";
    private static final int POPUP_GAP = 4;
    private enum Side { TOP, BOTTOM, LEFT, RIGHT }
    private static final int SHADOW = 3, ARROW = 4, PAD_X = 8, PAD_Y = 5;
    private static final int MAX_WIDTH = 246;
    private static final Color INK = new Color(0x374151);
    private static final Color SURFACE = new Color(0xE0F4FF);
    private static final Font NORMAL = new Font("Segoe UI", Font.PLAIN, 11);
    private static boolean installed;
    private Layout cached;
    private String cacheKey;
    private final PropertyChangeListener changed = e -> {
        if ("tiptext".equals(e.getPropertyName()) || "component".equals(e.getPropertyName())
                || "font".equals(e.getPropertyName())) {
            cached = null;
            if (e.getSource() instanceof JToolTip) {
                JToolTip tip = (JToolTip) e.getSource();
                if (layout(tip).body.isEmpty()) hideEmptyPopup(tip);
            }
            ((JComponent) e.getSource()).revalidate();
            ((JComponent) e.getSource()).repaint();
        }
    };

    /** Dipanggil sekali pada entry point, sebelum window aplikasi dibuat. */
    public static synchronized void install() {
        defaults();
        if (!installed) {
            UIManager.addPropertyChangeListener(e -> {
                if ("lookAndFeel".equals(e.getPropertyName())) defaults();
            });
            installed = true;
        }
    }

    private static void defaults() {
        UIManager.put("ToolTipUI", ToolTipInformasiUI.class.getName());
        UIManager.put("ToolTip.font", NORMAL);
        UIManager.put("ToolTip.background", SURFACE);
        UIManager.put("ToolTip.foreground", INK);
        UIManager.put("ToolTip.border", BorderFactory.createEmptyBorder());
        PopupFactory factory = PopupFactory.getSharedInstance();
        if (!(factory instanceof InfoPopupFactory)) {
            PopupFactory.setSharedInstance(new InfoPopupFactory(factory));
        }
    }

    /** API lama tetap tersedia; tampilkan keterangan saja jika diisi. */
    public static void setInformationTip(JComponent component, String title, String description) {
        component.putClientProperty(TITLE, title);
        component.putClientProperty(DESCRIPTION, description);
        String t = title == null ? "" : title;
        String d = description == null ? "" : description;
        String text = d.trim().isEmpty() ? t : d;
        component.setToolTipText(hasVisibleText(parse(text)) ? text : null);
    }

    public static ComponentUI createUI(JComponent c) { return new ToolTipInformasiUI(); }

    @Override public void installUI(JComponent c) {
        c.setOpaque(false); c.setBorder(BorderFactory.createEmptyBorder());
        c.setFont(NORMAL); c.setBackground(SURFACE); c.setForeground(INK);
        c.addPropertyChangeListener(changed);
    }
    @Override public void uninstallUI(JComponent c) {
        c.removePropertyChangeListener(changed); cached = null; cacheKey = null;
    }
    @Override public Dimension getPreferredSize(JComponent c) {
        Layout l = layout((JToolTip) c);
        if (l.body.isEmpty()) return new Dimension(0, 0);
        return popupSize(new Dimension(l.width, l.height), side((JToolTip) c));
    }

    private static Side side(JToolTip tip) {
        Object edge = tip.getClientProperty(ARROW_SIDE);
        if (edge instanceof Side) return (Side) edge;
        return Boolean.FALSE.equals(tip.getClientProperty(ARROW_TOP)) ? Side.BOTTOM : Side.TOP;
    }

    private static Dimension popupSize(Dimension card, Side side) {
        boolean horizontal = side == Side.LEFT || side == Side.RIGHT;
        return new Dimension(card.width + SHADOW * 2 + (horizontal ? ARROW : 0),
                card.height + SHADOW * 2 + (horizontal ? 0 : ARROW));
    }

    private Layout layout(JToolTip tip) {
        JComponent owner = tip.getComponent();
        Object description = owner == null ? null : owner.getClientProperty(DESCRIPTION);
        String rawDescription = description == null ? "" : description.toString();
        String rawText = tip.getTipText() == null ? "" : tip.getTipText();
        int maxWidth = MAX_WIDTH;
        GraphicsConfiguration gc = owner == null ? tip.getGraphicsConfiguration() : owner.getGraphicsConfiguration();
        if (gc != null) {
            Insets screen = Toolkit.getDefaultToolkit().getScreenInsets(gc);
            maxWidth = Math.min(maxWidth, Math.max(20, gc.getBounds().width - screen.left - screen.right - 32));
        }
        String key = rawDescription + "\0" + rawText + "\0" + maxWidth;
        if (cached != null && key.equals(cacheKey)) return cached;
        String body = parse(rawDescription);
        if (!hasVisibleText(body)) body = parse(rawText);
        if (!hasVisibleText(body)) {
            cached = new Layout(0, 0, java.util.Collections.emptyList());
            cacheKey = key;
            return cached;
        }
        FontRenderContext frc = new FontRenderContext(null, true, true);
        float natural = 0;
        for (String paragraph : body.split("\n", -1))
            if (!paragraph.isEmpty()) natural = Math.max(natural, new TextLayout(paragraph, NORMAL, frc).getAdvance());
        int width = Math.min(maxWidth, Math.max(20, (int) Math.ceil(natural) + PAD_X * 2));
        List<Line> content = lines(body, Math.max(1, width - PAD_X * 2), frc);
        cached = new Layout(width, (int) Math.ceil(height(content)) + PAD_Y * 2, content);
        cacheKey = key;
        return cached;
    }

    private static List<Line> lines(String text, int width, FontRenderContext frc) {
        List<Line> result = new ArrayList<>();
        if (text.isEmpty()) return result;
        AttributedString attributed = new AttributedString(text);
        // HTML bold/headings are rendered as normal description text too.
        attributed.addAttribute(TextAttribute.FONT, NORMAL);
        int from = 0;
        while (from <= text.length()) {
            int end = text.indexOf('\n', from);
            if (end < 0) end = text.length();
            if (end == from) result.add(new Line(null, NORMAL.getSize2D() + 3, NORMAL.getSize2D()));
            else {
                LineBreakMeasurer measurer = new LineBreakMeasurer(attributed.getIterator(null, from, end), frc);
                while (measurer.getPosition() < end) {
                    TextLayout line = measurer.nextLayout(width);
                    if (line == null) break;
                    // Font pengganti kadang menyisakan leading besar. Ukur tinta
                    // glyph agar padding tipis tetap konsisten tanpa memotong aksen.
                    Rectangle2D ink = line.getBounds();
                    float baseline = (float) Math.ceil(Math.max(NORMAL.getSize2D(), -ink.getMinY()));
                    float descent = (float) Math.ceil(Math.max(2, ink.getMaxY()));
                    result.add(new Line(line, baseline + descent + 1, baseline));
                }
            }
            if (end == text.length()) break;
            from = end + 1;
        }
        return result;
    }
    private static float height(List<Line> lines) { float h = 0; for (Line l : lines) h += l.height; return h; }

    @Override public void paint(Graphics g, JComponent c) {
        JToolTip tip = (JToolTip) c;
        Layout l = layout(tip);
        if (l.body.isEmpty()) return;
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Side edge = side(tip);
            Area card = silhouette(tip, l);
            for (int stroke : new int[]{4, 2}) {
                Graphics2D shadow = (Graphics2D) g2.create();
                shadow.translate(0, 1); shadow.setStroke(new BasicStroke(stroke));
                shadow.setColor(new Color(0, 0, 0, 8)); shadow.draw(card); shadow.dispose();
            }
            g2.setColor(SURFACE); g2.fill(card);
            g2.setColor(new Color(0xD1D5DB)); g2.setStroke(new BasicStroke(1)); g2.draw(card);
            float left = SHADOW + (edge == Side.LEFT ? ARROW : 0);
            float top = SHADOW + (edge == Side.TOP ? ARROW : 0);
            paintLines(g2, l.body, left + PAD_X, top + PAD_Y, INK);
        } finally { g2.dispose(); }
    }

    private static void paintLines(Graphics2D g, List<Line> lines, float x, float y, Color color) {
        g.setColor(color);
        for (Line line : lines) {
            if (line.text != null) line.text.draw(g, x, y + line.baseline);
            y += line.height;
        }
    }

    private Area silhouette(JToolTip tip, Layout l) {
        if (l.body.isEmpty()) return new Area();
        Side edge = side(tip);
        float x = SHADOW + (edge == Side.LEFT ? ARROW : 0);
        float y = SHADOW + (edge == Side.TOP ? ARROW : 0);
        boolean horizontal = edge == Side.LEFT || edge == Side.RIGHT;
        float anchor = tip.getClientProperty(ARROW_X) instanceof Number
                ? ((Number) tip.getClientProperty(ARROW_X)).floatValue()
                : horizontal ? y + l.height / 2f : x + l.width / 2f;
        // Ujung mengarah tepat ke target; hanya pangkal segitiga dijauhkan dari sudut.
        float margin = Math.min(9, (horizontal ? l.height : l.width) / 2f);
        float base = horizontal ? clamp(anchor, y + margin, y + l.height - margin)
                : clamp(anchor, x + margin, x + l.width - margin);
        Area a = new Area(new RoundRectangle2D.Float(x + .5f, y + .5f, l.width - 1, l.height - 1, 10, 10));
        Path2D arrow = new Path2D.Float();
        switch (edge) {
            case TOP: arrow.moveTo(base - 4, y + 1); arrow.lineTo(anchor, y - ARROW); arrow.lineTo(base + 4, y + 1); break;
            case BOTTOM: arrow.moveTo(base - 4, y + l.height - 1); arrow.lineTo(anchor, y + l.height + ARROW); arrow.lineTo(base + 4, y + l.height - 1); break;
            case LEFT: arrow.moveTo(x + 1, base - 4); arrow.lineTo(x - ARROW, anchor); arrow.lineTo(x + 1, base + 4); break;
            case RIGHT: arrow.moveTo(x + l.width - 1, base - 4); arrow.lineTo(x + l.width + ARROW, anchor); arrow.lineTo(x + l.width - 1, base + 4); break;
        }
        arrow.closePath(); a.add(new Area(arrow)); return a;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(value, max));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    private static final class Placement {
        final Rectangle bounds;
        final Side side;
        final int anchor;
        Placement(Rectangle bounds, Side side, int anchor) {
            this.bounds = bounds; this.side = side; this.anchor = anchor;
        }
    }

    /** Tempatkan tooltip terhadap batas target, bukan arah dari posisi popup bawaan. */
    private static Placement place(Rectangle target, Rectangle usable, Dimension card, int fallbackX, int fallbackY) {
        Rectangle safe = new Rectangle(usable); safe.grow(-4, -4);
        if (target == null) {
            Dimension size = popupSize(card, Side.TOP);
            return new Placement(new Rectangle(clamp(fallbackX, safe.x, safe.x + safe.width - size.width),
                    clamp(fallbackY, safe.y, safe.y + safe.height - size.height), size.width, size.height), Side.TOP, SHADOW + card.width / 2);
        }
        int cx = target.x + target.width / 2, cy = target.y + target.height / 2;
        Rectangle best = null; Side bestSide = Side.BOTTOM; long bestArea = -1;
        // Default di atas tombol; pindah ke bawah atau samping jika ruang tidak cukup.
        for (Side edge : new Side[]{Side.BOTTOM, Side.TOP, Side.LEFT, Side.RIGHT}) {
            Dimension size = popupSize(card, edge);
            int x, y;
            if (edge == Side.BOTTOM || edge == Side.TOP) {
                x = clamp(cx - size.width / 2, safe.x, safe.x + safe.width - size.width);
                y = edge == Side.BOTTOM ? target.y - POPUP_GAP - size.height + SHADOW
                        : target.y + target.height + POPUP_GAP - SHADOW;
            } else {
                x = edge == Side.LEFT ? target.x + target.width + POPUP_GAP - SHADOW
                        : target.x - POPUP_GAP - size.width + SHADOW;
                y = clamp(cy - size.height / 2, safe.y, safe.y + safe.height - size.height);
            }
            Rectangle candidate = new Rectangle(x, y, size.width, size.height);
            Rectangle visible = safe.intersection(candidate);
            long area = (long) Math.max(0, visible.width) * Math.max(0, visible.height);
            if (area > bestArea) { best = candidate; bestSide = edge; bestArea = area; }
            if (safe.contains(candidate)) { best = candidate; bestSide = edge; break; }
        }
        best.x = clamp(best.x, safe.x, safe.x + safe.width - best.width);
        best.y = clamp(best.y, safe.y, safe.y + safe.height - best.height);
        int anchor = bestSide == Side.LEFT || bestSide == Side.RIGHT ? cy - best.y : cx - best.x;
        return new Placement(best, bestSide, anchor);
    }

    private static Rectangle targetBounds(Component component) {
        if (component == null || !component.isShowing()) return null;
        try {
            Rectangle local = component instanceof JComponent ? ((JComponent) component).getVisibleRect()
                    : new Rectangle(0, 0, component.getWidth(), component.getHeight());
            PointerInfo pointer = MouseInfo.getPointerInfo();
            if (pointer != null) {
                Point p = pointer.getLocation(); SwingUtilities.convertPointFromScreen(p, component);
                if (local.contains(p)) {
                    Rectangle cell = null;
                    if (component instanceof JTable) {
                        JTable table = (JTable) component; int row = table.rowAtPoint(p), col = table.columnAtPoint(p);
                        if (row >= 0 && col >= 0) cell = table.getCellRect(row, col, true);
                    } else if (component instanceof JList) {
                        JList<?> list = (JList<?>) component; int row = list.locationToIndex(p);
                        if (row >= 0) cell = list.getCellBounds(row, row);
                    } else if (component instanceof JTree) {
                        JTree tree = (JTree) component; int row = tree.getRowForLocation(p.x, p.y);
                        if (row >= 0) cell = tree.getRowBounds(row);
                    }
                    if (cell != null && cell.contains(p)) local = local.intersection(cell);
                }
            }
            Point location = component.getLocationOnScreen(); local.translate(location.x, location.y);
            return local.isEmpty() ? null : local;
        } catch (IllegalComponentStateException | SecurityException ex) { return null; }
    }

    private static boolean hasVisibleText(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i); i += Character.charCount(cp);
            int type = Character.getType(cp);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)
                    && type != Character.FORMAT && type != Character.CONTROL
                    && !(cp >= 0xFE00 && cp <= 0xFE0F) && !(cp >= 0xE0100 && cp <= 0xE01EF)) return true;
        }
        return false;
    }

    private static void hideEmptyPopup(JToolTip tip) {
        Window ancestor = SwingUtilities.getWindowAncestor(tip);
        if (ancestor instanceof JWindow) {
            JWindow window = (JWindow) ancestor;
            if (Boolean.TRUE.equals(window.getRootPane().getClientProperty("rsajjp.tooltip.ownedPopup"))) {
                window.setVisible(false); window.getContentPane().removeAll(); window.dispose();
            }
        }
    }

    private static String parse(String input) {
        String source = input == null ? "" : input.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ');
        if (!source.trim().toLowerCase(Locale.ROOT).startsWith("<html")) return source.trim();
        final StringBuilder text = new StringBuilder();
        try {
            new ParserDelegator().parse(new StringReader(source), new HTMLEditorKit.ParserCallback() {
                int hiddenDepth;
                private boolean hidden(HTML.Tag tag) { return tag == HTML.Tag.HEAD || tag == HTML.Tag.STYLE || tag == HTML.Tag.SCRIPT; }
                private void newline() { if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') text.append('\n'); }
                @Override public void handleStartTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                    if (hidden(tag)) { hiddenDepth++; return; }
                    if (hiddenDepth > 0) return;
                    if (tag == HTML.Tag.P || tag == HTML.Tag.TR || tag == HTML.Tag.LI || tag == HTML.Tag.DIV) newline();
                    if ((tag == HTML.Tag.TD || tag == HTML.Tag.TH) && text.length() > 0 && text.charAt(text.length() - 1) != '\n') text.append("  ");
                }
                @Override public void handleEndTag(HTML.Tag tag, int pos) {
                    if (hidden(tag)) { hiddenDepth = Math.max(0, hiddenDepth - 1); return; }
                    if (hiddenDepth > 0) return;
                    if (tag == HTML.Tag.P || tag == HTML.Tag.TR || tag == HTML.Tag.LI || tag == HTML.Tag.DIV) newline();
                }
                @Override public void handleSimpleTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                    if (hiddenDepth > 0) return;
                    if (tag == HTML.Tag.BR) text.append('\n');
                    if (tag == HTML.Tag.IMG) { Object alt = attrs.getAttribute(HTML.Attribute.ALT); if (alt != null) text.append(alt); }
                }
                @Override public void handleText(char[] data, int pos) { if (hiddenDepth == 0) text.append(data); }
            }, true);
        } catch (IOException ex) { return source.trim(); }
        return text.toString().trim();
    }

    private static final class Line {
        final TextLayout text; final float height, baseline;
        Line(TextLayout t, float h, float baseline) { text = t; height = h; this.baseline = baseline; }
    }
    private static final class Layout {
        final int width, height; final List<Line> body;
        Layout(int w, int h, List<Line> body) { width = w; height = h; this.body = body; }
    }

    private static final Popup EMPTY_POPUP = new Popup() {
        @Override public void show() { }
        @Override public void hide() { }
    };

    /** Hanya tooltip ringkas ini yang memakai window transparan; menu tetap memakai factory asli. */
    private static final class InfoPopupFactory extends PopupFactory {
        final PopupFactory original;
        InfoPopupFactory(PopupFactory original) { this.original = original; }
        @Override public Popup getPopup(Component owner, Component contents, int x, int y) {
            if (contents instanceof JToolTip && ((JToolTip) contents).getUI() instanceof ToolTipInformasiUI) {
                JToolTip tip = (JToolTip) contents;
                if (((ToolTipInformasiUI) tip.getUI()).layout(tip).body.isEmpty()) return EMPTY_POPUP;
                if (!GraphicsEnvironment.isHeadless()) return new InfoPopup(owner, tip, x, y);
            }
            return original.getPopup(owner, contents, x, y);
        }
    }

    private static final class InfoPopup extends Popup {
        private final JWindow window;
        private final JToolTip tip;
        InfoPopup(Component owner, JToolTip tip, int x, int y) {
            this.tip = tip;
            Component trigger = tip.getComponent() == null ? owner : tip.getComponent();
            Window parent = trigger == null ? null : SwingUtilities.getWindowAncestor(trigger);
            window = new JWindow(parent);
            window.getRootPane().putClientProperty("rsajjp.tooltip.ownedPopup", Boolean.TRUE);
            window.setType(Window.Type.POPUP); window.setFocusableWindowState(false);
            GraphicsConfiguration gc = trigger == null ? null : trigger.getGraphicsConfiguration();
            if (gc == null) gc = window.getGraphicsConfiguration();
            Rectangle usable = new Rectangle(gc.getBounds());
            Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
            usable.x += insets.left; usable.y += insets.top;
            usable.width -= insets.left + insets.right; usable.height -= insets.top + insets.bottom;
            ToolTipInformasiUI ui = (ToolTipInformasiUI) tip.getUI(); Layout layout = ui.layout(tip);
            Placement placement = place(targetBounds(trigger), usable, new Dimension(layout.width, layout.height), x, y);
            tip.putClientProperty(ARROW_SIDE, placement.side);
            tip.putClientProperty(ARROW_X, placement.anchor);
            boolean alpha = gc.getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
            if (alpha) {
                window.setBackground(new Color(0, 0, 0, 0));
                window.getRootPane().setOpaque(false); window.getContentPane().setBackground(new Color(0, 0, 0, 0));
                if (window.getContentPane() instanceof JComponent) ((JComponent) window.getContentPane()).setOpaque(false);
            } else {
                window.setBackground(SURFACE);
            }
            window.getContentPane().add(tip); window.pack(); window.setLocation(placement.bounds.x, placement.bounds.y);
            if (!alpha && gc.getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)) {
                window.setShape(ui.silhouette(tip, ui.layout(tip)));
            }
        }
        @Override public void show() {
            if (!(tip.getUI() instanceof ToolTipInformasiUI)
                    || ((ToolTipInformasiUI) tip.getUI()).layout(tip).body.isEmpty()) { hide(); return; }
            window.setVisible(true);
        }
        @Override public void hide() { window.setVisible(false); window.getContentPane().removeAll(); window.dispose(); }
    }
}
