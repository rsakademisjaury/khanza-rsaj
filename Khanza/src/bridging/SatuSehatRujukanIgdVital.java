package bridging;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.Map;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** Isian rujukan IGD. Perubahan disimpan pada draf, terpisah dari pemeriksaan sumber. */
final class SatuSehatRujukanIgdVital extends JPanel {
    private static final String[] NILAI = {"kesadaran","eye","verbal","motor","sistolik","diastolik","nadi","suhu","napas","nyeri","alergi_detail"};
    private static final Color TINTA = new Color(78, 97, 115), GARIS = SatuSehatRujukanIGDRanapPanel.FIELD_LINE;
    private final Map<String, JTextField> input = new LinkedHashMap<>();
    private final JComboBox<String> alergi = new JComboBox<>(new String[]{"Tidak Ada", "Ada"});
    private final JLabel total = new JLabel("—", JLabel.CENTER) {
        @Override protected void paintComponent(java.awt.Graphics graphics) {
            catLatar(graphics, getWidth(), getHeight(), new Color(232, 241, 251), GARIS);
            super.paintComponent(graphics);
        }
    };
    private final Runnable perubahan;
    private JPanel detailAlergi;
    private String gcsTercatat = "";
    private boolean memuat;

    SatuSehatRujukanIgdVital(Runnable perubahan) {
        this.perubahan = perubahan;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        JPanel baris = baris(5);
        baris.add(kolom("Kesadaran", "kesadaran"));
        baris.add(kolom("GCS Eye (1–4)", "eye"));
        baris.add(kolom("GCS Verbal (1–5)", "verbal"));
        baris.add(kolom("GCS Motor (1–6)", "motor"));
        total.setOpaque(false);
        total.setForeground(new Color(23, 91, 153));
        total.setFont(new Font(SatuSehatRujukanIGDRanapPanel.UI_FONT, Font.BOLD, 15));
        total.setName("vital_igd_total");
        baris.add(bingkai("GCS Total", total));
        add(baris);
        add(Box.createVerticalStrut(12));
        baris = baris(4);
        baris.add(kolom("Sistolik (mmHg)", "sistolik"));
        baris.add(kolom("Diastolik (mmHg)", "diastolik"));
        baris.add(kolom("Nadi (x/menit)", "nadi"));
        baris.add(kolom("Suhu (°C)", "suhu"));
        add(baris);
        add(Box.createVerticalStrut(12));
        baris = baris(4);
        baris.add(kolom("Pernapasan (x/menit)", "napas"));
        baris.add(kolom("Skala nyeri (0–10)", "nyeri"));
        alergi.setName("vital_igd_alergi");
        alergi.setBackground(SatuSehatRujukanIGDRanapPanel.FIELD);
        alergi.setFont(new Font(SatuSehatRujukanIGDRanapPanel.UI_FONT, Font.PLAIN, 14));
        alergi.setSelectedIndex(-1);
        BPJSRujukanInput.dropdown(alergi, 16, GARIS, SatuSehatRujukanIgdLayout.BIRU, new Color(247,249,251));
        baris.add(bingkai("Alergi", alergi));
        add(baris);
        detailAlergi = kolom("Keterangan alergi", "alergi_detail");
        detailAlergi.setVisible(false);
        detailAlergi.setBorder(BorderFactory.createEmptyBorder(12,0,0,0));
        add(detailAlergi);
        alergi.addActionListener(e -> ubah());
    }

    private JPanel kolom(String caption, String key) {
        JTextField field = new JTextField() {
            @Override protected void paintComponent(java.awt.Graphics graphics) {
                catLatar(graphics, getWidth(), getHeight(), SatuSehatRujukanIGDRanapPanel.FIELD,
                        hasFocus() ? SatuSehatRujukanIgdLayout.BIRU : GARIS);
                super.paintComponent(graphics);
            }
        };
        field.setName("vital_igd_"+key);
        field.setFont(new Font(SatuSehatRujukanIGDRanapPanel.UI_FONT, Font.PLAIN, 14));
        field.setOpaque(false);
        field.setBorder(BorderFactory.createEmptyBorder(5,10,5,10));
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { field.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { field.repaint(); }
        });
        input.put(key, field);
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { ubah(); }
            @Override public void removeUpdate(DocumentEvent e) { ubah(); }
            @Override public void changedUpdate(DocumentEvent e) { ubah(); }
        });
        return bingkai(caption, field);
    }

    private static void catLatar(java.awt.Graphics graphics, int w, int h, Color latar, Color garis) {
        java.awt.Graphics2D g = (java.awt.Graphics2D)graphics.create();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(latar);
        g.fillRoundRect(0,0,w-1,h-1,20,20);
        g.setColor(garis);
        g.drawRoundRect(0,0,w-1,h-1,20,20);
        g.dispose();
    }

    private static JPanel baris(int n) {
        JPanel grid = new JPanel(new GridLayout(1,n,12,0));
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        return grid;
    }

    private static JPanel bingkai(String caption, javax.swing.JComponent field) {
        JPanel item = new JPanel();
        item.setOpaque(false);
        item.setAlignmentX(Component.LEFT_ALIGNMENT);
        item.setLayout(new BoxLayout(item,BoxLayout.Y_AXIS));
        JLabel judul = new JLabel(caption);
        judul.setForeground(TINTA);
        judul.setFont(new Font(SatuSehatRujukanIGDRanapPanel.UI_FONT, Font.PLAIN, 13));
        judul.setLabelFor(field);
        judul.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setMinimumSize(new Dimension(0,SatuSehatRujukanIGDRanapPanel.TINGGI_INPUT));
        field.setPreferredSize(new Dimension(75,SatuSehatRujukanIGDRanapPanel.TINGGI_INPUT));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE,SatuSehatRujukanIGDRanapPanel.TINGGI_INPUT));
        item.add(judul);
        item.add(Box.createVerticalStrut(5));
        item.add(field);
        return item;
    }

    private void ubah() {
        if (memuat || detailAlergi == null) return;
        perbarui();
        perubahan.run();
    }

    private void perbarui() {
        int sum = totalGcs(baca("eye"), baca("verbal"), baca("motor"));
        boolean kosong = baca("eye").isEmpty() && baca("verbal").isEmpty() && baca("motor").isEmpty();
        total.setText(sum > 0 ? Integer.toString(sum) : kosong && !gcsTercatat.isEmpty() ? gcsTercatat : "—");
        total.setToolTipText(sum > 0 ? "Hasil penjumlahan E + V + M"
                : kosong && !gcsTercatat.isEmpty() ? "Total dari hasil pemeriksaan" : "Total muncul jika E, V, dan M lengkap");
        detailAlergi.setVisible(alergi.getSelectedIndex() == 1);
        revalidate();
    }

    void muat(SatuSehatRujukanIGDRanapDraft d, SatuSehatRujukanIGDRanapRepository.Visit v) {
        memuat = true;
        try {
            Map<String,String> sumber = sumber(v);
            gcsTercatat = v.gcs.matches("(?:[3-9]|1[0-5])") ? v.gcs : "";
            boolean drafManual = "true".equals(d.get("igd_vital_tersimpan"));
            for (String key : NILAI)
                input.get(key).setText(drafManual ? d.get("igd_vital_"+key) : sumber.get(key));
            String pilihan = drafManual ? d.get("igd_vital_alergi") : sumber.get("alergi");
            alergi.setSelectedIndex("Tidak Ada".equals(pilihan) ? 0 : "Ada".equals(pilihan) ? 1 : -1);
        } finally {
            memuat = false;
        }
        perbarui();
    }

    void simpan(SatuSehatRujukanIGDRanapDraft d, SatuSehatRujukanIGDRanapRepository.Visit v) {
        Map<String,String> asal = sumber(v);
        String pilihan = alergi.getSelectedIndex()<0 ? "" : (String) alergi.getSelectedItem();
        boolean dikoreksi = !pilihan.equals(asal.get("alergi"));
        for (String key : NILAI) {
            String nilai = baca(key);
            d.set("igd_vital_"+key,nilai);
            dikoreksi |= !nilai.equals(asal.get(key));
        }
        d.set("igd_vital_alergi",pilihan);
        d.set("igd_vital_tersimpan", dikoreksi ? "true" : "");
    }

    void bolehUbah(boolean boleh) {
        input.values().forEach(field -> field.setEnabled(boleh));
        alergi.setEnabled(boleh);
    }

    private String baca(String key) { return input.get(key).getText().trim(); }

    static int totalGcs(String eye, String verbal, String motor) {
        if (!eye.matches("[1-4]") || !verbal.matches("[1-5]") || !motor.matches("[1-6]")) return 0;
        return Integer.parseInt(eye) + Integer.parseInt(verbal) + Integer.parseInt(motor);
    }

    String validasi() {
        if (!(baca("eye").isEmpty() && baca("verbal").isEmpty() && baca("motor").isEmpty())
                && totalGcs(baca("eye"),baca("verbal"),baca("motor")) == 0) return "Periksa isian GCS E, V, dan M.";
        for (String key : Arrays.asList("sistolik","diastolik","nadi","napas")) {
            if (!baca(key).isEmpty() && !baca(key).matches("[0-9]{1,3}")) return "Periksa format angka pada tanda vital.";
        }
        if (baca("sistolik").isEmpty() != baca("diastolik").isEmpty()) return "Lengkapi sistolik dan diastolik.";
        if (!baca("suhu").isEmpty() && !baca("suhu").matches("[0-9]{1,2}([.,][0-9]{1,2})?")) return "Periksa format suhu.";
        if (!baca("nyeri").isEmpty() && !baca("nyeri").matches("[0-9]|10")) return "Skala nyeri harus 0–10.";
        return "";
    }

    boolean bolehTautkan(SatuSehatRujukanIGDRanapRepository.Visit v, String waktuDraf) {
        if (v.measuredAt.isEmpty() || !v.measuredAt.equals(waktuDraf)) return false;
        Map<String,String> sumber = sumber(v);
        for (String key : Arrays.asList("kesadaran","eye","verbal","motor","sistolik","diastolik","nadi","suhu","napas"))
            if (!baca(key).replace(',','.').equals(sumber.get(key).replace(',','.'))) return false;
        return true;
    }

    Map<String,String> nilaiRingkas() {
        Map<String,String> info = new LinkedHashMap<>();
        info.put("Kesadaran", baca("kesadaran"));
        if (!"—".equals(total.getText())) {
            String komponen = totalGcs(baca("eye"),baca("verbal"),baca("motor")) == 0 ? ""
                    : " (E" + baca("eye") + " V" + baca("verbal") + " M" + baca("motor") + ")";
            info.put("GCS",total.getText()+komponen);
        }
        if (!baca("sistolik").isEmpty() && !baca("diastolik").isEmpty())
            info.put("Tekanan darah",baca("sistolik")+"/"+baca("diastolik")+" mmHg");
        if (!baca("nadi").isEmpty()) info.put("Nadi",baca("nadi")+" x/menit");
        if (!baca("napas").isEmpty()) info.put("Pernapasan",baca("napas")+" x/menit");
        if (!baca("suhu").isEmpty()) info.put("Suhu",baca("suhu")+" °C");
        if (!baca("nyeri").isEmpty()) info.put("Skala nyeri",baca("nyeri")+"/10");
        if (alergi.getSelectedIndex() == 0) info.put("Alergi","Tidak ada");
        if (alergi.getSelectedIndex() == 1) info.put("Alergi",baca("alergi_detail").isEmpty()?"Ada":baca("alergi_detail"));
        return info;
    }

    String ringkasan() {
        java.util.StringJoiner daftar = new java.util.StringJoiner(" · ");
        nilaiRingkas().forEach((k,val) -> { if (!val.isEmpty()) daftar.add(k+" "+val); });
        return daftar.toString();
    }

    private static Map<String,String> sumber(SatuSehatRujukanIGDRanapRepository.Visit v) {
        Map<String,String> hasil = new LinkedHashMap<>();
        String[] gcs = SatuSehatRujukanIGDRanapPanel.komponenGcsIgd(v.gcs);
        hasil.put("kesadaran",v.consciousnessLevel);
        hasil.put("eye",gcs[0]); hasil.put("verbal",gcs[1]); hasil.put("motor",gcs[2]);
        String[] tekanan = v.bloodPressure.split("\\s*/\\s*",2);
        hasil.put("sistolik",tekanan.length==2 ? tekanan[0] : "");
        hasil.put("diastolik",tekanan.length==2 ? tekanan[1] : "");
        hasil.put("nadi",v.pulse); hasil.put("suhu",v.temperature);
        hasil.put("napas",v.respiratoryRate); hasil.put("nyeri",v.painScore);
        String fakta = v.allergies.trim();
        String nilai = fakta.toLowerCase(Locale.ROOT);
        String alergi = nilai.matches("tidak ada( alergi)?|tidak alergi|nihil") ? "Tidak Ada"
                : nilai.matches("[-–—0]*|belum diketahui|tidak diketahui|unknown|n/a") ? "" : "Ada";
        hasil.put("alergi",alergi);
        hasil.put("alergi_detail","Ada".equals(alergi) && !"ada".equals(nilai) ? fakta : "");
        return hasil;
    }
}
