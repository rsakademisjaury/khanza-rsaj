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

/** Tooltip kartu informasi RSAJJP: Segoe UI, Semibold, dan pembungkusan teks. */
public final class ToolTipInformasiUI extends ToolTipUI {
    public static final String TITLE = "rsajjp.tooltip.title";
    public static final String DESCRIPTION = "rsajjp.tooltip.description";
    private static final String ARROW_TOP = "rsajjp.tooltip.arrowTop";
    private static final String ARROW_X = "rsajjp.tooltip.arrowX";
    private static final String ARROW_SIDE = "rsajjp.tooltip.arrowSide";
    private static final int POPUP_GAP = 6;
    private enum Side { TOP, BOTTOM, LEFT, RIGHT }
    private static final int SHADOW = 6, ARROW = 7, PAD = 13, ICON = 30, GAP = 11;
    private static final int MIN_WIDTH = 156, MAX_WIDTH = 360;
    private static final Color INK = new Color(0x1F2937), MUTED = new Color(0x64748B);
    private static final Font NORMAL = new Font("Segoe UI", Font.PLAIN, 12);
    private static final Font SEMIBOLD = semibold(12);
    private static final Font HEADING = semibold(13);
    private static boolean installed;
    private Layout cached;
    private String cacheKey;
    private final PropertyChangeListener changed = e -> {
        if ("tiptext".equals(e.getPropertyName()) || "component".equals(e.getPropertyName())
                || "font".equals(e.getPropertyName())) {
            cached = null;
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
        UIManager.put("ToolTip.background", Color.WHITE);
        UIManager.put("ToolTip.foreground", INK);
        UIManager.put("ToolTip.border", BorderFactory.createEmptyBorder());
        PopupFactory factory = PopupFactory.getSharedInstance();
        if (!(factory instanceof InfoPopupFactory)) {
            PopupFactory.setSharedInstance(new InfoPopupFactory(factory));
        }
    }

    /** Opsional: judul dan keterangan eksplisit tanpa perlu merangkai HTML. */
    public static void setInformationTip(JComponent component, String title, String description) {
        component.putClientProperty(TITLE, title);
        component.putClientProperty(DESCRIPTION, description);
        String t = title == null ? "" : title;
        String d = description == null ? "" : description;
        component.setToolTipText(d.isEmpty() ? t : t.isEmpty() ? d : t + "\n" + d);
    }

    public static ComponentUI createUI(JComponent c) { return new ToolTipInformasiUI(); }

    private static Font semibold(float size) {
        Font f = new Font("Segoe UI Semibold", Font.PLAIN, Math.round(size));
        return "Dialog".equalsIgnoreCase(f.getFamily()) ? NORMAL_FALLBACK(size) : f;
    }
    private static Font NORMAL_FALLBACK(float size) {
        return new Font("Segoe UI", Font.BOLD, Math.round(size));
    }

    @Override public void installUI(JComponent c) {
        c.setOpaque(false); c.setBorder(BorderFactory.createEmptyBorder());
        c.setFont(NORMAL); c.setBackground(Color.WHITE); c.setForeground(INK);
        c.addPropertyChangeListener(changed);
    }
    @Override public void uninstallUI(JComponent c) {
        c.removePropertyChangeListener(changed); cached = null; cacheKey = null;
    }
    @Override public Dimension getPreferredSize(JComponent c) {
        Layout l = layout((JToolTip) c);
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
        Object title = owner == null ? null : owner.getClientProperty(TITLE);
        Object description = owner == null ? null : owner.getClientProperty(DESCRIPTION);
        String caption = caption(owner);
        int maxWidth = MAX_WIDTH;
        GraphicsConfiguration gc = owner == null ? tip.getGraphicsConfiguration() : owner.getGraphicsConfiguration();
        if (gc != null) maxWidth = Math.min(maxWidth, Math.max(120, gc.getBounds().width - 32));
        String key = tip.getTipText() + "\0" + title + "\0" + description + "\0" + caption + "\0" + maxWidth;
        if (cached != null && key.equals(cacheKey)) return cached;
        Styled all = parse(tip.getTipText());
        Styled heading, body;
        if (title != null || description != null) {
            heading = parse(title == null ? "Informasi" : title.toString());
            body = parse(description == null ? "" : description.toString());
        } else {
            int newline = all.text.indexOf('\n');
            if (newline > 0 && newline <= 80) {
                heading = all.slice(0, newline); body = all.slice(newline + 1, all.text.length());
            } else if (!caption.isEmpty() && !caption.equalsIgnoreCase(all.text)) {
                heading = parse(caption); body = all;
            } else if (all.text.length() <= 70 && newline < 0) {
                heading = all; body = parse("");
            } else {
                heading = parse(caption.isEmpty() ? "Informasi" : caption); body = all;
            }
        }
        FontRenderContext frc = new FontRenderContext(null, true, true);
        float natural = Math.max(heading.natural(HEADING, frc), body.natural(NORMAL, frc));
        int columnOffset = PAD + ICON + GAP;
        int width = Math.min(maxWidth, Math.max(Math.min(MIN_WIDTH, maxWidth), (int) Math.ceil(natural) + columnOffset + PAD));
        int textWidth = Math.max(24, width - columnOffset - PAD);
        List<Line> h = lines(heading, HEADING, textWidth, frc, true);
        List<Line> b = lines(body, NORMAL, textWidth, frc, false);
        float hh = height(h), bh = height(b), between = h.isEmpty() || b.isEmpty() ? 0 : 5;
        int height = (int) Math.ceil(Math.max(ICON, hh + between + bh)) + PAD * 2;
        cached = new Layout(width, height, columnOffset, h, b, hh + between);
        cacheKey = key;
        return cached;
    }

    private static String caption(JComponent c) {
        String s = c instanceof AbstractButton ? ((AbstractButton) c).getText()
                : c instanceof JLabel ? ((JLabel) c).getText() : "";
        return parse(s).text;
    }

    private static List<Line> lines(Styled styled, Font font, int width, FontRenderContext frc, boolean heading) {
        List<Line> result = new ArrayList<>();
        if (styled.text.isEmpty()) return result;
        AttributedString attributed = new AttributedString(styled.text);
        attributed.addAttribute(TextAttribute.FONT, font);
        if (!heading) for (Span span : styled.bold) {
            if (span.end > span.start) attributed.addAttribute(TextAttribute.FONT, SEMIBOLD, span.start, span.end);
        }
        int from = 0;
        while (from <= styled.text.length()) {
            int end = styled.text.indexOf('\n', from);
            if (end < 0) end = styled.text.length();
            if (end == from) result.add(new Line(null, font.getLineMetrics("Ag", frc).getHeight() + 2));
            else {
                LineBreakMeasurer measurer = new LineBreakMeasurer(attributed.getIterator(null, from, end), frc);
                while (measurer.getPosition() < end) {
                    TextLayout text = measurer.nextLayout(width);
                    if (text == null) break;
                    result.add(new Line(text, (float) Math.ceil(text.getAscent() + text.getDescent() + text.getLeading()) + 2));
                }
            }
            if (end == styled.text.length()) break;
            from = end + 1;
        }
        return result;
    }
    private static float height(List<Line> lines) { float h = 0; for (Line l : lines) h += l.height; return h; }

    @Override public void paint(Graphics g, JComponent c) {
        JToolTip tip = (JToolTip) c;
        Layout l = layout(tip);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Side edge = side(tip);
            Area card = silhouette(tip, l);
            for (int stroke : new int[]{10, 7, 4}) {
                Graphics2D shadow = (Graphics2D) g2.create();
                shadow.translate(0, 2); shadow.setStroke(new BasicStroke(stroke));
                shadow.setColor(new Color(0, 0, 0, 5)); shadow.draw(card); shadow.dispose();
            }
            g2.setColor(Color.WHITE); g2.fill(card);
            g2.setColor(new Color(0xD6DDE5)); g2.setStroke(new BasicStroke(1)); g2.draw(card);
            float left = SHADOW + (edge == Side.LEFT ? ARROW : 0);
            float top = SHADOW + (edge == Side.TOP ? ARROW : 0);
            float x = left + PAD, y = top + PAD;
            g2.setColor(new Color(0xEFF6FF)); g2.fill(new Ellipse2D.Float(x, y, ICON, ICON));
            // Ikon outline: lingkaran dan huruf i tanpa serif, seluruhnya vektor.
            g2.setColor(new Color(0x2563EB));
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Ellipse2D.Float(x + 6, y + 6, 18, 18));
            g2.fill(new Ellipse2D.Float(x + 14, y + 10, 2, 2));
            g2.draw(new Line2D.Float(x + 15, y + 15, x + 15, y + 20));
            float textX = left + l.textX;
            paintLines(g2, l.heading, textX, y, INK);
            paintLines(g2, l.body, textX, y + l.bodyOffset, MUTED);
        } finally { g2.dispose(); }
    }

    private static void paintLines(Graphics2D g, List<Line> lines, float x, float y, Color color) {
        g.setColor(color);
        for (Line line : lines) {
            if (line.text != null) line.text.draw(g, x, y + line.text.getAscent());
            y += line.height;
        }
    }

    private Area silhouette(JToolTip tip, Layout l) {
        Side edge = side(tip);
        float x = SHADOW + (edge == Side.LEFT ? ARROW : 0);
        float y = SHADOW + (edge == Side.TOP ? ARROW : 0);
        float anchor = tip.getClientProperty(ARROW_X) instanceof Number
                ? ((Number) tip.getClientProperty(ARROW_X)).floatValue() : SHADOW + 30;
        boolean horizontal = edge == Side.LEFT || edge == Side.RIGHT;
        // Ujung mengarah tepat ke target; hanya pangkal segitiga dijauhkan dari sudut.
        float base = horizontal ? clamp(anchor, y + 18, y + l.height - 18)
                : clamp(anchor, x + 18, x + l.width - 18);
        Area a = new Area(new RoundRectangle2D.Float(x + .5f, y + .5f, l.width - 1, l.height - 1, 12, 12));
        Path2D arrow = new Path2D.Float();
        switch (edge) {
            case TOP: arrow.moveTo(base - 7, y + 1); arrow.lineTo(anchor, y - ARROW); arrow.lineTo(base + 7, y + 1); break;
            case BOTTOM: arrow.moveTo(base - 7, y + l.height - 1); arrow.lineTo(anchor, y + l.height + ARROW); arrow.lineTo(base + 7, y + l.height - 1); break;
            case LEFT: arrow.moveTo(x + 1, base - 7); arrow.lineTo(x - ARROW, anchor); arrow.lineTo(x + 1, base + 7); break;
            case RIGHT: arrow.moveTo(x + l.width - 1, base - 7); arrow.lineTo(x + l.width + ARROW, anchor); arrow.lineTo(x + l.width - 1, base + 7); break;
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

    /** Tempatkan kartu terhadap batas target, bukan arah dari posisi popup bawaan. */
    private static Placement place(Rectangle target, Rectangle usable, Dimension card, int fallbackX, int fallbackY) {
        Rectangle safe = new Rectangle(usable); safe.grow(-4, -4);
        if (target == null) {
            Dimension size = popupSize(card, Side.TOP);
            return new Placement(new Rectangle(clamp(fallbackX, safe.x, safe.x + safe.width - size.width),
                    clamp(fallbackY, safe.y, safe.y + safe.height - size.height), size.width, size.height), Side.TOP, SHADOW + 30);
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

    private static Styled parse(String input) {
        String source = input == null ? "" : input.replace("\r\n", "\n").replace('\r', '\n');
        if (!source.trim().toLowerCase(Locale.ROOT).startsWith("<html")) return new Styled(source.trim(), new ArrayList<Span>());
        final StringBuilder text = new StringBuilder(); final List<Span> bold = new ArrayList<>();
        try {
            new ParserDelegator().parse(new StringReader(source), new HTMLEditorKit.ParserCallback() {
                int weight;
                private void newline() { if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') text.append('\n'); }
                @Override public void handleStartTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                    if (tag == HTML.Tag.B || tag == HTML.Tag.STRONG || tag == HTML.Tag.H1 || tag == HTML.Tag.H2 || tag == HTML.Tag.H3) weight++;
                    if (tag == HTML.Tag.P || tag == HTML.Tag.TR || tag == HTML.Tag.LI || tag == HTML.Tag.DIV) newline();
                    if (tag == HTML.Tag.LI) text.append("\u2022 ");
                    if ((tag == HTML.Tag.TD || tag == HTML.Tag.TH) && text.length() > 0 && text.charAt(text.length() - 1) != '\n') text.append("  ");
                }
                @Override public void handleEndTag(HTML.Tag tag, int pos) {
                    if (tag == HTML.Tag.B || tag == HTML.Tag.STRONG || tag == HTML.Tag.H1 || tag == HTML.Tag.H2 || tag == HTML.Tag.H3) weight = Math.max(0, weight - 1);
                    if (tag == HTML.Tag.P || tag == HTML.Tag.TR || tag == HTML.Tag.LI || tag == HTML.Tag.DIV) newline();
                }
                @Override public void handleSimpleTag(HTML.Tag tag, MutableAttributeSet attrs, int pos) {
                    if (tag == HTML.Tag.BR) text.append('\n');
                    if (tag == HTML.Tag.IMG) { Object alt = attrs.getAttribute(HTML.Attribute.ALT); if (alt != null) text.append(alt); }
                }
                @Override public void handleText(char[] data, int pos) {
                    int start = text.length(); text.append(data); if (weight > 0) bold.add(new Span(start, text.length()));
                }
            }, true);
        } catch (IOException ex) { return new Styled(source, new ArrayList<Span>()); }
        Styled parsed = new Styled(text.toString(), bold);
        int start = 0, end = parsed.text.length();
        while (start < end && Character.isWhitespace(parsed.text.charAt(start))) start++;
        while (end > start && Character.isWhitespace(parsed.text.charAt(end - 1))) end--;
        return parsed.slice(start, end);
    }

    private static final class Span { final int start, end; Span(int s, int e) { start = s; end = e; } }
    private static final class Styled {
        final String text; final List<Span> bold;
        Styled(String text, List<Span> bold) { this.text = text; this.bold = bold; }
        Styled slice(int start, int end) {
            List<Span> spans = new ArrayList<>();
            for (Span s : bold) { int a = Math.max(start, s.start), b = Math.min(end, s.end); if (b > a) spans.add(new Span(a - start, b - start)); }
            return new Styled(text.substring(start, end).trim(), trimSpans(text.substring(start, end), spans));
        }
        private static List<Span> trimSpans(String text, List<Span> spans) {
            int offset = 0; while (offset < text.length() && Character.isWhitespace(text.charAt(offset))) offset++;
            int length = text.trim().length(); List<Span> result = new ArrayList<>();
            for (Span s : spans) { int a = Math.max(0, s.start - offset), b = Math.min(length, s.end - offset); if (b > a) result.add(new Span(a, b)); }
            return result;
        }
        float natural(Font font, FontRenderContext frc) {
            float max = 0; for (String p : text.split("\n", -1)) if (!p.isEmpty()) max = Math.max(max, new TextLayout(p, font, frc).getAdvance()); return max;
        }
    }
    private static final class Line { final TextLayout text; final float height; Line(TextLayout t, float h) { text = t; height = h; } }
    private static final class Layout {
        final int width, height, textX; final List<Line> heading, body; final float bodyOffset;
        Layout(int w, int h, int x, List<Line> title, List<Line> body, float offset) { width = w; height = h; textX = x; heading = title; this.body = body; bodyOffset = offset; }
    }

    /** Hanya tooltip kartu ini yang memakai window transparan; menu tetap memakai factory asli. */
    private static final class InfoPopupFactory extends PopupFactory {
        final PopupFactory original;
        InfoPopupFactory(PopupFactory original) { this.original = original; }
        @Override public Popup getPopup(Component owner, Component contents, int x, int y) {
            if (contents instanceof JToolTip && ((JToolTip) contents).getUI() instanceof ToolTipInformasiUI && !GraphicsEnvironment.isHeadless()) {
                return new InfoPopup(owner, (JToolTip) contents, x, y);
            }
            return original.getPopup(owner, contents, x, y);
        }
    }

    private static final class InfoPopup extends Popup {
        private final JWindow window;
        InfoPopup(Component owner, JToolTip tip, int x, int y) {
            Component trigger = tip.getComponent() == null ? owner : tip.getComponent();
            Window parent = trigger == null ? null : SwingUtilities.getWindowAncestor(trigger);
            window = new JWindow(parent);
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
                window.setBackground(Color.WHITE);
            }
            window.getContentPane().add(tip); window.pack(); window.setLocation(placement.bounds.x, placement.bounds.y);
            if (!alpha && gc.getDevice().isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)) {
                window.setShape(ui.silhouette(tip, ui.layout(tip)));
            }
        }
        @Override public void show() { window.setVisible(true); }
        @Override public void hide() { window.setVisible(false); window.getContentPane().removeAll(); window.dispose(); }
    }
}
