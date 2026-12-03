package bridging;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;

final class BPJSRujukanKolom {
    private static final String PREFERENSI = "/rsajjp/khanza/rujukan-rawat-jalan";
    private static final Logger LOG = Logger.getLogger(BPJSRujukanKolom.class.getName());

    private final JTable table;
    private final List<TableColumn> columns;
    private final List<JCheckBox> checks = new ArrayList<>();
    private final String kunci;
    private final Runnable refresh;

    BPJSRujukanKolom(JTable table, String kunci, Runnable refresh) {
        this.table = table;
        this.kunci = kunci;
        this.refresh = refresh;
        columns = Collections.list(table.getColumnModel().getColumns());
        pulihkanPilihan();
    }

    JComponent tombol() {
        JButton button = new JButton(new IkonLainnya());
        button.setToolTipText("Pilih kolom yang ditampilkan");
        button.getAccessibleContext().setAccessibleName(button.getToolTipText());
        button.setPreferredSize(new Dimension(28, 26));
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPopupMenu popup = new JPopupMenu();
        popup.setBackground(Color.WHITE);
        BPJSRujukanInput.bingkai(popup, 7, 10, 7, 10);
        JPanel content = new JPanel(new BorderLayout(0, 5));
        content.setOpaque(false);
        JPanel items = new JPanel();
        items.setLayout(new BoxLayout(items, BoxLayout.Y_AXIS));
        items.setOpaque(false);
        for (TableColumn column : columns) {
            JCheckBox box = new JCheckBox(String.valueOf(column.getHeaderValue()), true);
            box.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            box.setForeground(new Color(30, 41, 59));
            box.setOpaque(false);
            box.addActionListener(e -> terapkan());
            checks.add(box);
            items.add(box);
        }

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        actions.setOpaque(false);
        actions.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(226, 232, 240)));
        actions.add(tombolSet("Semua", true));
        actions.add(tombolSet("Kosongkan", false));
        content.add(items, BorderLayout.CENTER);
        content.add(actions, BorderLayout.SOUTH);
        popup.add(content);
        button.addActionListener(e -> {
            if (!selesaikanEdit()) return;
            bacaPilihan();
            popup.show(button, button.getWidth() - popup.getPreferredSize().width, button.getHeight() + 3);
        });
        return button;
    }

    private JButton tombolSet(String text, boolean select) {
        JButton button = new JButton(text);
        button.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
        button.setContentAreaFilled(false);
        button.addActionListener(e -> {
            checks.forEach(box -> box.setSelected(select));
            terapkan();
        });
        return button;
    }

    private boolean selesaikanEdit() {
        return !table.isEditing() || table.getCellEditor().stopCellEditing();
    }

    private void bacaPilihan() {
        for (int i = 0; i < columns.size(); i++) {
            int modelIndex = columns.get(i).getModelIndex();
            checks.get(i).setSelected(table.convertColumnIndexToView(modelIndex) >= 0);
        }
    }

    private void terapkan() {
        if (!selesaikanEdit()) {
            bacaPilihan();
            return;
        }
        Set<TableColumn> terlihat = new HashSet<>();
        for (int i = 0; i < columns.size(); i++) {
            if (checks.get(i).isSelected()) terlihat.add(columns.get(i));
        }
        tampilkanKolom(terlihat::contains);
        simpanPilihan();
        refresh.run();
    }

    private void pulihkanPilihan() {
        try {
            String tersimpan = Preferences.userRoot().node(PREFERENSI).get(kunci, "");
            if (!tersimpan.isEmpty()) {
                Set<String> tersembunyi = new HashSet<>(Arrays.asList(tersimpan.split("\\n")));
                tampilkanKolom(column -> !tersembunyi.contains(namaKolom(column)));
            }
        } catch (SecurityException ex) {
            LOG.log(Level.WARNING, "Preferensi kolom rujukan tidak dapat dibaca.", ex);
        }
    }

    private void simpanPilihan() {
        List<String> tersembunyi = new ArrayList<>();
        for (TableColumn column : columns) {
            if (table.convertColumnIndexToView(column.getModelIndex()) < 0) {
                tersembunyi.add(namaKolom(column));
            }
        }
        try {
            Preferences prefs = Preferences.userRoot().node(PREFERENSI);
            prefs.put(kunci, String.join("\n", tersembunyi));
            prefs.flush();
        } catch (BackingStoreException | SecurityException ex) {
            LOG.log(Level.WARNING, "Preferensi kolom rujukan tidak dapat disimpan.", ex);
        }
    }

    private String namaKolom(TableColumn column) {
        return table.getModel().getColumnName(column.getModelIndex());
    }

    private void tampilkanKolom(Predicate<TableColumn> terlihat) {
        TableColumnModel model = table.getColumnModel();
        int next = 0;
        for (TableColumn column : columns) {
            int current = table.convertColumnIndexToView(column.getModelIndex());
            if (terlihat.test(column)) {
                if (current < 0) {
                    table.addColumn(column);
                    current = model.getColumnCount() - 1;
                }
                if (current != next) model.moveColumn(current, next);
                next++;
            } else if (current >= 0) {
                table.removeColumn(column);
            }
        }
    }

    static TableColumn kolomTerlihat(JTable table, int modelIndex) {
        int viewIndex = table.convertColumnIndexToView(modelIndex);
        return viewIndex >= 0 ? table.getColumnModel().getColumn(viewIndex) : null;
    }

    private static final class IkonLainnya implements Icon {
        @Override public int getIconWidth() { return 16; }
        @Override public int getIconHeight() { return 16; }

        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(71, 85, 105));
                for (int i = 0; i < 3; i++) g.fillOval(x + 6, y + 1 + i * 5, 3, 3);
            } finally {
                g.dispose();
            }
        }
    }
}
