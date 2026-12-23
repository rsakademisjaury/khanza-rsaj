/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

/*
 * DlgRujuk.java
 *
 * Created on 31 Mei 10, 20:19:56
 */

package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fungsi.WarnaTable;
import fungsi.batasInput;
import fungsi.koneksiDB;
import fungsi.sekuel;
import fungsi.validasi;
import fungsi.akses;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.WindowEvent;
import java.awt.event.WindowListener;
import java.net.URI;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import javax.net.ssl.SSLContext;
import javax.net.ssl.X509TrustManager;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.event.DocumentEvent;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;
import org.apache.http.client.methods.HttpEntityEnclosingRequestBase;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.conn.scheme.Scheme;
import org.apache.http.conn.ssl.SSLSocketFactory;
import org.junit.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import fungsi.ToastMessage;
import java.awt.Color;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingConstants;


/**
 *
 * @author perpustakaan
 */
public final class BPJSRujukanKeluarSatuSehat extends javax.swing.JDialog {
    private final DefaultTableModel tabMode;
    private Connection koneksi=koneksiDB.condb();
    private sekuel Sequel=new sekuel();
    private validasi Valid=new validasi();
    private PreparedStatement ps;
    private ResultSet rs;
    private int i=0;
    private ApiBPJS api=new ApiBPJS();
    private Date date = new Date();
    private BPJSCekReferensiFaskes faskes=new BPJSCekReferensiFaskes(null,false);
    private BPJSCekReferensiPenyakit penyakit=new BPJSCekReferensiPenyakit(null,false);
    private BPJSCekReferensiPoli poli=new BPJSCekReferensiPoli(null,false);
    private String URL="",requestJson,user="",link="",utc="";
    private HttpHeaders headers;
    private HttpEntity requestEntity;
    private ObjectMapper mapper = new ObjectMapper();
    private JsonNode root;
    private JsonNode nameNode;
    private JsonNode response;
    private final SisruteService sisrute = new SisruteService();
    private static final Color UI_PAGE = new Color(248, 250, 252);
    private static final Color UI_LINE = new Color(226, 232, 240);
    private static final Color UI_TEXT = new Color(30, 41, 59);
    private static final Color UI_MUTED = new Color(100, 116, 139);
    private static final Color UI_BLUE = new Color(37, 99, 235);
    private final widget.TextBox pasienUi = new widget.TextBox();
    private final widget.TextBox noRawatUi = new widget.TextBox();
    private final widget.TextBox noRmUi = new widget.TextBox();
    private final widget.TextBox encounterUi = new widget.TextBox();
    private final widget.TextBox ihsPasienUi = new widget.TextBox();
    private final widget.TextBox ihsDokterUi = new widget.TextBox();
    private final widget.TextBox kelompokUi = new widget.TextBox();
    private final widget.TextBox strataUi = new widget.TextBox();
    private final widget.TextBox spesialisUi = new widget.TextBox();
    private final widget.TextBox provinsiUi = new widget.TextBox();
    private final widget.TextArea keteranganUi = new widget.TextArea();
    private final widget.Button bukaDetailUi = new widget.Button();
    private final widget.Button cetakSepUi = new widget.Button();
    private final JLabel statusRujukanUi = new JLabel("Belum dipilih");
    /** Creates new form DlgRujuk
     * @param parent
     * @param modal */
    public BPJSRujukanKeluarSatuSehat(java.awt.Frame parent, boolean modal) {
        super(parent, modal);
        initComponents();
        this.setLocation(8,1);
        setSize(1240,780);


        Object[] row={
            "No.SEP","No.Rawat","No.RM","Nama Pasien","Tgl.Rujukan", 
            "No.Rujukan","Kode PPK","Nama PPK Rujukan","Jenis Pelayanan","Tipe Rujukan","Catatan",
            "Kode Diagnosa","Nama Diagnosa", "Kode Poli", "Nama Poli","R.Kunjungan",
                // Kolom dari bridging_rujukan_satusehat
            "No.Rujukan SatuSehat", "Kode PPK Tujuan SatuSehat", "ServiceRequest ID",
            "Encounter Reference", "Patient Instruction", "Keterangan Rujukan","Status"
        };
        tabMode=new DefaultTableModel(null,row){
              @Override public boolean isCellEditable(int rowIndex, int colIndex){return false;}
        };
        tbObat.setModel(tabMode);

        //tbObat.setDefaultRenderer(Object.class, new WarnaTable(panelJudul.getBackground(),tbObat.getBackground()));
        tbObat.setPreferredScrollableViewportSize(new Dimension(500,500));
        tbObat.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);

        for (i = 0; i < 23; i++) {
            TableColumn column = tbObat.getColumnModel().getColumn(i);
            if(i==0){
                column.setPreferredWidth(120);
            }else if(i==1){
                column.setPreferredWidth(110);
            }else if(i==2){
                column.setPreferredWidth(70);
            }else if(i==3){
                column.setPreferredWidth(180);
            }else if(i==4){
                column.setPreferredWidth(70);
            }else if(i==5){
                column.setPreferredWidth(120);
            }else if(i==6){
                column.setPreferredWidth(70);
            }else if(i==7){
                column.setPreferredWidth(180);
            }else if(i==8){
                column.setPreferredWidth(130);
            }else if(i==9){
                column.setPreferredWidth(130);
            }else if(i==10){
                column.setPreferredWidth(150);
            }else if(i==11){
                column.setPreferredWidth(100);
            }else if(i==12){
                column.setPreferredWidth(180);
            }else if(i==13){
                column.setPreferredWidth(80);
            }else if(i==14){
                column.setPreferredWidth(150);
            }else if(i==15){
                column.setPreferredWidth(70);
            }else{
                column.setPreferredWidth(150);
            }
        }
        tbObat.setDefaultRenderer(Object.class, new WarnaTable());

        TCari.setDocument(new batasInput((byte)100).getKata(TCari));
        if(koneksiDB.CARICEPAT().equals("aktif")){
            TCari.getDocument().addDocumentListener(new javax.swing.event.DocumentListener(){
                @Override
                public void insertUpdate(DocumentEvent e) {
                    if(TCari.getText().length()>2){
                        tampil();
                    }
                }
                @Override
                public void removeUpdate(DocumentEvent e) {
                    if(TCari.getText().length()>2){
                        tampil();
                    }
                }
                @Override
                public void changedUpdate(DocumentEvent e) {
                    if(TCari.getText().length()>2){
                        tampil();
                    }
                }
            });
        }
        
        faskes.addWindowListener(new WindowListener() {
            @Override
            public void windowOpened(WindowEvent e) {}
            @Override
            public void windowClosing(WindowEvent e) {}
            @Override
            public void windowClosed(WindowEvent e) {
                if(faskes.getTable().getSelectedRow()!= -1){  
                    KdPpkRujukan1.setText(faskes.getTable().getValueAt(faskes.getTable().getSelectedRow(),1).toString());
                    NmPpkRujukan1.setText(faskes.getTable().getValueAt(faskes.getTable().getSelectedRow(),2).toString());
                    KdPpkRujukan1.requestFocus();
                }                      
            }
            @Override
            public void windowIconified(WindowEvent e) {}
            @Override
            public void windowDeiconified(WindowEvent e) {}
            @Override
            public void windowActivated(WindowEvent e) {}
            @Override
            public void windowDeactivated(WindowEvent e) {}
        });
        
        faskes.getTable().addKeyListener(new KeyListener() {
            @Override
            public void keyTyped(KeyEvent e) {}
            @Override
            public void keyPressed(KeyEvent e) {
                if(e.getKeyCode()==KeyEvent.VK_SPACE){
                    faskes.dispose();
                }
            }
            @Override
            public void keyReleased(KeyEvent e) {}
        });  
        
        penyakit.addWindowListener(new WindowListener() {
            @Override
            public void windowOpened(WindowEvent e) {}
            @Override
            public void windowClosing(WindowEvent e) {}
            @Override
            public void windowClosed(WindowEvent e) {
                if(penyakit.getTable().getSelectedRow()!= -1){   
                    KdPenyakit1.setText(penyakit.getTable().getValueAt(penyakit.getTable().getSelectedRow(),1).toString());
                    NmPenyakit1.setText(penyakit.getTable().getValueAt(penyakit.getTable().getSelectedRow(),2).toString());
                    KdPenyakit1.requestFocus();
                }                      
            }
            @Override
            public void windowIconified(WindowEvent e) {}
            @Override
            public void windowDeiconified(WindowEvent e) {}
            @Override
            public void windowActivated(WindowEvent e) {}
            @Override
            public void windowDeactivated(WindowEvent e) {}
        });
        
        penyakit.getTable().addKeyListener(new KeyListener() {
            @Override
            public void keyTyped(KeyEvent e) {}
            @Override
            public void keyPressed(KeyEvent e) {
                if(e.getKeyCode()==KeyEvent.VK_SPACE){
                    penyakit.dispose();
                }
            }
            @Override
            public void keyReleased(KeyEvent e) {}
        });  
        
        poli.addWindowListener(new WindowListener() {
            @Override
            public void windowOpened(WindowEvent e) {}
            @Override
            public void windowClosing(WindowEvent e) {}
            @Override
            public void windowClosed(WindowEvent e) {
                if(poli.getTable().getSelectedRow()!= -1){  
                    KdPoli1.setText(poli.getTable().getValueAt(poli.getTable().getSelectedRow(),1).toString());
                    NmPoli1.setText(poli.getTable().getValueAt(poli.getTable().getSelectedRow(),2).toString());
                    KdPoli1.requestFocus();
                }  
            }
            @Override
            public void windowIconified(WindowEvent e) {}
            @Override
            public void windowDeiconified(WindowEvent e) {}
            @Override
            public void windowActivated(WindowEvent e) {}
            @Override
            public void windowDeactivated(WindowEvent e) {}
        });
        
        poli.getTable().addKeyListener(new KeyListener() {
            @Override
            public void keyTyped(KeyEvent e) {}
            @Override
            public void keyPressed(KeyEvent e) {
                if(e.getKeyCode()==KeyEvent.VK_SPACE){
                    poli.dispose();
                }
            }
            @Override
            public void keyReleased(KeyEvent e) {}
        }); 
        
        try {
            link=koneksiDB.URLAPIBPJS();
        } catch (Exception e) {
            System.out.println("E : "+e);
        }
        
        try {
            user=akses.getkode().replace(" ","").substring(0,9);
        } catch (Exception e) {
            user=akses.getkode();
        }
        setupModernUi();
    }

    // Reuse the generated fields and their listeners; only rebuild their containers.
    private void setupModernUi() {
        setTitle("Data Rujukan Keluar BPJS + SATUSEHAT");
        setResizable(true);
        setMinimumSize(new Dimension(640, 520));
        for (JTextField field : new JTextField[]{pasienUi, noRawatUi, noRmUi, encounterUi,
                ihsPasienUi, ihsDokterUi, kelompokUi, strataUi, spesialisUi, provinsiUi}) {
            field.setEditable(false);
        }
        for (JComponent field : new JComponent[]{pasienUi, noRawatUi, noRmUi, encounterUi,
                ihsPasienUi, ihsDokterUi, kelompokUi, strataUi, spesialisUi, provinsiUi,
                NoSep, NoRujukanBPJS, NoRujukanSatuSehat, KdPpkRujukan1, NmPpkRujukan1,
                KdPenyakit1, NmPenyakit1, KdPoli1, NmPoli1, JenisPelayanan1, TipeRujukan,
                TanggalRujukKeluar, TanggalKunjungRujukan, Catatan1, tAlasan,
                TCari, DTPCari1, DTPCari2, cmbStatus}) {
            styleInputUi(field);
        }
        jLabel13.setText("No. RJK BPJS");
        jLabel14.setText("No. RJK SATUSEHAT");
        jLabel15.setText("No. SEP");
        jLabel12.setText("PPK Tujuan");
        jLabel32.setText("Diagnosa Rujuk");
        LabelPoli1.setText("Poli Tujuan");
        jLabel31.setText("Jenis Pelayanan");
        jLabel33.setText("Tipe Rujukan");
        jLabel30.setText("Tanggal Rujukan");
        jLabel50.setText("Rencana Kunjungan");
        jLabel34.setText("Catatan");
        for (javax.swing.AbstractButton picker : new javax.swing.AbstractButton[]{
                btnPPKRujukan1, btnDiagnosa1, btnPoli1}) {
            styleButtonUi(picker, Color.WHITE, UI_BLUE);
            picker.setPreferredSize(new Dimension(30, 28));
            picker.setMinimumSize(new Dimension(30, 28));
        }
        btnPPKRujukan1.setToolTipText("Pilih fasilitas kesehatan tujuan");
        btnDiagnosa1.setToolTipText("Pilih diagnosa rujukan");
        btnPoli1.setToolTipText("Pilih poli tujuan");

        JPanel identity = rowsUi(
                formRowUi(new JLabel("Nama Pasien"), pasienUi),
                pairedRowUi(new JLabel("No. Rawat"), noRawatUi, new JLabel("No. RM"), noRmUi),
                pairedRowUi(jLabel15, NoSep, jLabel13, copyFieldUi(NoRujukanBPJS)),
                formRowUi(jLabel14, copyFieldUi(NoRujukanSatuSehat)),
                formRowUi(new JLabel("Encounter"), encounterUi),
                pairedRowUi(new JLabel("IHS Pasien"), ihsPasienUi, new JLabel("IHS Dokter"), ihsDokterUi));
        JPanel identityCard = cardUi("Identitas Pasien",
                "Data kunjungan dan identitas integrasi SATUSEHAT", identity);
        styleBadgeUi(statusRujukanUi, new Color(239, 246, 255), UI_BLUE);
        ((JPanel) identityCard.getComponent(0)).add(statusRujukanUi, BorderLayout.EAST);

        JPanel detail = rowsUi(
                formRowUi(jLabel32, pickerUi(KdPenyakit1, NmPenyakit1, btnDiagnosa1)),
                formRowUi(new JLabel("Kelompok Layanan"), kelompokUi),
                formRowUi(new JLabel("Strata Layanan"), strataUi),
                formRowUi(new JLabel("Spesialis RBKP"), spesialisUi),
                formRowUi(LabelPoli1, pickerUi(KdPoli1, NmPoli1, btnPoli1)),
                pairedRowUi(jLabel31, JenisPelayanan1, jLabel33, TipeRujukan),
                pairedRowUi(jLabel30, TanggalRujukKeluar, jLabel50, TanggalKunjungRujukan),
                formRowUi(new JLabel("Provinsi"), provinsiUi),
                formRowUi(jLabel12, pickerUi(KdPpkRujukan1, NmPpkRujukan1, btnPPKRujukan1)));

        tStatus.setEditable(false);
        tStatus.setLineWrap(true);
        tStatus.setWrapStyleWord(true);
        tStatus.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        tStatus.setForeground(UI_MUTED);
        tStatus.setBackground(UI_PAGE);
        tStatus.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        tStatus.setText("Pilih data pada tabel untuk melihat detail rujukan.");
        JScrollPane statusScroll = new JScrollPane(tStatus);
        styleScrollUi(statusScroll);
        statusScroll.setPreferredSize(new Dimension(100, 52));
        statusScroll.setBorder(BorderFactory.createLineBorder(UI_LINE));
        tAlasan.setToolTipText("Isi alasan sebelum menghapus atau membatalkan rujukan");
        keteranganUi.setEditable(false);
        keteranganUi.setLineWrap(true);
        keteranganUi.setWrapStyleWord(true);
        keteranganUi.setFont(Catatan1.getFont());
        JPanel notes = rowsUi(formRowUi(jLabel34, Catatan1),
                formRowUi(new JLabel("Keterangan"), BPJSRujukanInput.catatan(keteranganUi)),
                formRowUi(new JLabel("Alasan Pembatalan"), tAlasan),
                formRowUi(new JLabel("Status Proses"), statusScroll));

        JPanel cards = new JPanel(new GridBagLayout());
        cards.setBackground(UI_PAGE);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.insets = new Insets(0, 0, 8, 0);
        cards.add(identityCard, gbc);
        gbc.gridy = 1;
        cards.add(cardUi("Detail Rujukan", "Tujuan, diagnosa, jenis layanan, dan jadwal rujukan", detail), gbc);
        gbc.gridy = 2;
        gbc.insets = new Insets(0, 0, 0, 0);
        cards.add(cardUi("Catatan Tambahan", "Catatan klinis dan keterangan pendukung rujukan", notes), gbc);
        JPanel formTop = new ReferralFormPanelUi();
        formTop.setBackground(UI_PAGE);
        formTop.add(cards, BorderLayout.NORTH);
        JScrollPane formScroll = new JScrollPane(formTop);
        styleScrollUi(formScroll);
        formScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        formScroll.setMinimumSize(new Dimension(540, 180));
        formScroll.setPreferredSize(new Dimension(590, 650));

        JPanel listCard = createReferralListUi();
        listCard.setMinimumSize(new Dimension(380, 200));
        javax.swing.JSplitPane split = new javax.swing.JSplitPane(
                javax.swing.JSplitPane.HORIZONTAL_SPLIT, formScroll, listCard);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setBackground(UI_PAGE);
        split.setContinuousLayout(true);
        split.setDividerSize(8);
        split.setResizeWeight(0);

        JPanel scrollBody = new ReferralFormPanelUi();
        scrollBody.setBackground(UI_PAGE);
        scrollBody.add(split, BorderLayout.CENTER);
        JScrollPane contentScroll = new JScrollPane(scrollBody);
        styleScrollUi(contentScroll);
        contentScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(UI_PAGE);
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        content.add(contentScroll, BorderLayout.CENTER);
        JPanel actions = createActionBarUi();
        internalFrame1.removeAll();
        internalFrame1.setBorder(BorderFactory.createLineBorder(UI_LINE));
        internalFrame1.setLayout(new BorderLayout());
        internalFrame1.setWarnaAtas(UI_PAGE);
        internalFrame1.setWarnaBawah(UI_PAGE);
        internalFrame1.add(createHeaderUi(), BorderLayout.NORTH);
        internalFrame1.add(content, BorderLayout.CENTER);
        internalFrame1.add(actions, BorderLayout.SOUTH);

        Runnable resize = () -> {
            boolean compact = content.getWidth() < 1120;
            int orientation = compact ? javax.swing.JSplitPane.VERTICAL_SPLIT
                    : javax.swing.JSplitPane.HORIZONTAL_SPLIT;
            if (split.getOrientation() != orientation || split.getDividerLocation() < 0) {
                split.setOrientation(orientation);
                split.setResizeWeight(compact ? 0.55 : 0);
                scrollBody.putClientProperty("ui.fill.viewport", !compact);
                split.setPreferredSize(new Dimension(100,
                        compact ? cards.getPreferredSize().height + 428 : 650));
                contentScroll.getVerticalScrollBar().setValue(0);
                scrollBody.revalidate();
                javax.swing.SwingUtilities.invokeLater(() -> split.setDividerLocation(
                        compact ? cards.getPreferredSize().height : 590));
            }
            java.awt.GridLayout layout = (java.awt.GridLayout) actions.getLayout();
            int width = internalFrame1.getWidth();
            int columns = width < 760 ? 3 : width < 1080 ? 4 : 7;
            if (layout.getColumns() != columns) {
                layout.setColumns(columns);
                actions.revalidate();
            }
        };
        content.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                resize.run();
            }
        });
        tbObat.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                if (tbObat.getSelectedRow() >= 0) getData();
                updatePatientIdentityUi();
            }
        });
        updatePatientIdentityUi();
        javax.swing.SwingUtilities.invokeLater(resize);
        internalFrame1.revalidate();
        internalFrame1.repaint();
    }

    private JPanel createHeaderUi() {
        JPanel header = sectionHeaderUi("Data Rujukan Keluar",
                "Rujukan keluar terintegrasi BPJS VClaim dan SATUSEHAT");
        JPanel accent = new JPanel();
        accent.setBackground(UI_BLUE);
        accent.setPreferredSize(new Dimension(4, 32));
        header.add(accent, BorderLayout.WEST);
        JLabel badge = new JLabel("BPJS  /  SATUSEHAT");
        styleBadgeUi(badge, new Color(239, 246, 255), new Color(30, 64, 175));
        header.add(badge, BorderLayout.EAST);
        return header;
    }

    private static final class ReferralFormPanelUi extends JPanel implements javax.swing.Scrollable {
        ReferralFormPanelUi() {
            super(new BorderLayout());
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return 24;
        }
        @Override public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return Math.max(24, (orientation == SwingConstants.VERTICAL ? visible.height : visible.width) - 24);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return Boolean.TRUE.equals(getClientProperty("ui.fill.viewport"))
                    || getParent() != null && getPreferredSize().height < getParent().getHeight();
        }
    }

    private JPanel createReferralListUi() {
        styleTableUi(tbObat);
        styleScrollUi(Scroll);
        Scroll.setColumnHeaderView(tbObat.getTableHeader());
        JPanel range = new JPanel(new GridBagLayout());
        range.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;
        range.add(DTPCari1, gbc);
        gbc.weightx = 0;
        gbc.gridx = 1;
        gbc.insets = new Insets(0, 6, 0, 6);
        range.add(new JLabel("s.d."), gbc);
        gbc.gridx = 2;
        gbc.weightx = 1;
        gbc.insets = new Insets(0, 0, 0, 0);
        range.add(DTPCari2, gbc);

        JPanel search = new JPanel(new BorderLayout(6, 0));
        search.setOpaque(false);
        search.add(TCari, BorderLayout.CENTER);
        JPanel searchButtons = new JPanel(new java.awt.GridLayout(1, 2, 6, 0));
        searchButtons.setOpaque(false);
        BtnCari.setText("Cari");
        BtnAll.setText("Semua");
        styleButtonUi(BtnCari, new Color(239, 246, 255), UI_BLUE);
        styleButtonUi(BtnAll, Color.WHITE, UI_TEXT);
        BtnCari.setPreferredSize(new Dimension(76, 28));
        BtnAll.setPreferredSize(new Dimension(88, 28));
        searchButtons.add(BtnCari);
        searchButtons.add(BtnAll);
        search.add(searchButtons, BorderLayout.EAST);
        TCari.setToolTipText("Cari nomor SEP, nomor rawat, nomor RM, nama pasien, atau nomor rujukan");
        JPanel filters = rowsUi(formRowUi(new JLabel("Tanggal Rujukan"), range),
                formRowUi(new JLabel("Status Rujukan"), cmbStatus),
                formRowUi(new JLabel("Kata Kunci"), search));
        filters.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JPanel body = new JPanel(new BorderLayout());
        body.setBackground(Color.WHITE);
        body.add(filters, BorderLayout.NORTH);
        body.add(Scroll, BorderLayout.CENTER);
        JLabel hint = new JLabel("Klik baris untuk detail  |  Klik kanan untuk surat rujukan");
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        hint.setForeground(UI_MUTED);
        hint.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        body.add(hint, BorderLayout.SOUTH);
        JPanel card = cardUi("Daftar Rujukan", "Riwayat rujukan aktif dan batal", body);
        JPanel count = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 5, 0));
        count.setOpaque(false);
        JLabel countLabel = new JLabel("Total data");
        countLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        countLabel.setForeground(UI_MUTED);
        LCount.setPreferredSize(null);
        styleBadgeUi(LCount, new Color(239, 246, 255), UI_BLUE);
        count.add(countLabel);
        count.add(LCount);
        ((JPanel) card.getComponent(0)).add(count, BorderLayout.EAST);
        return card;
    }

    private JPanel createActionBarUi() {
        JPanel actions = new JPanel(new java.awt.GridLayout(0, 7, 8, 8));
        actions.setBackground(Color.WHITE);
        actions.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UI_LINE),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));
        for (javax.swing.AbstractButton button : new javax.swing.AbstractButton[]{
                btnKirim, bukaDetailUi, BtnEdit, cetakSepUi, BtnPrint, BtnHapus, BtnKeluar}) {
            styleButtonUi(button, Color.WHITE, UI_TEXT);
            actions.add(button);
        }
        btnKirim.setText("Input Rujukan");
        BtnEdit.setText("Ganti Data");
        BtnPrint.setText("Cetak Daftar");
        bukaDetailUi.setText("Buka Detail");
        bukaDetailUi.addActionListener(e -> bukaSnapshotTerpilih());
        cetakSepUi.setText("Cetak SEP Rujukan");
        cetakSepUi.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/b_print.png")));
        cetakSepUi.addActionListener(e -> cetakRujukanTerpilih());
        BtnHapus.setText("Hapus Rujukan");
        btnKirim.putClientProperty("ui.button.background", UI_BLUE);
        btnKirim.setBackground(UI_BLUE);
        btnKirim.setForeground(Color.WHITE);
        BtnHapus.putClientProperty("ui.button.background", new Color(254, 242, 242));
        BtnHapus.setBackground(new Color(254, 242, 242));
        BtnHapus.setForeground(new Color(185, 28, 28));
        return actions;
    }

    private JPanel sectionHeaderUi(String title, String subtitle) {
        JPanel header = new JPanel(new BorderLayout(10, 0));
        header.setBackground(Color.WHITE);
        header.setPreferredSize(new Dimension(10, 44));
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UI_LINE),
                BorderFactory.createEmptyBorder(7, 12, 7, 12)));
        JPanel heading = new JPanel(new java.awt.GridLayout(2, 1, 0, 2));
        heading.setOpaque(false);
        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 13));
        titleLabel.setForeground(UI_TEXT);
        JLabel subtitleLabel = new JLabel(subtitle);
        subtitleLabel.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        subtitleLabel.setForeground(UI_MUTED);
        heading.add(titleLabel);
        heading.add(subtitleLabel);
        header.add(heading, BorderLayout.CENTER);
        return header;
    }

    private JPanel cardUi(String title, String subtitle, JPanel body) {
        JPanel card = new JPanel(new BorderLayout());
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createLineBorder(UI_LINE));
        card.add(sectionHeaderUi(title, subtitle), BorderLayout.NORTH);
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel rowsUi(JPanel... rows) {
        JPanel body = new JPanel(new GridBagLayout());
        body.setBackground(Color.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        for (int row = 0; row < rows.length; row++) {
            gbc.gridy = row;
            gbc.insets = new Insets(row == 0 ? 0 : 6, 0, 0, 0);
            body.add(rows[row], gbc);
        }
        return body;
    }

    private JPanel formRowUi(JLabel label, JComponent field) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        label.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        label.setForeground(new Color(71, 85, 105));
        label.setHorizontalAlignment(SwingConstants.LEFT);
        label.setPreferredSize(new Dimension(112, 28));
        row.add(label, BorderLayout.WEST);
        row.add(field, BorderLayout.CENTER);
        return row;
    }

    private JPanel pairedRowUi(JLabel leftLabel, JComponent left, JLabel rightLabel, JComponent right) {
        JPanel row = new JPanel(new java.awt.GridLayout(1, 2, 14, 0));
        row.setOpaque(false);
        row.add(formRowUi(leftLabel, left));
        row.add(formRowUi(rightLabel, right));
        return row;
    }

    private JPanel pickerUi(JTextField code, JTextField name, javax.swing.AbstractButton picker) {
        JPanel fields = new JPanel(new BorderLayout(6, 0));
        fields.setOpaque(false);
        JPanel codeCell = new JPanel(new BorderLayout());
        codeCell.setOpaque(false);
        codeCell.setPreferredSize(new Dimension(70, 28));
        codeCell.add(code, BorderLayout.CENTER);
        fields.add(codeCell, BorderLayout.WEST);
        fields.add(name, BorderLayout.CENTER);
        fields.add(picker, BorderLayout.EAST);
        return fields;
    }

    private JPanel copyFieldUi(JTextField field) {
        JPanel wrapper = new JPanel(new BorderLayout(6, 0));
        wrapper.setOpaque(false);
        javax.swing.JButton copy = new javax.swing.JButton(new javax.swing.ImageIcon(
                getClass().getResource("/picture/copy.png")));
        styleButtonUi(copy, new Color(239, 246, 255), UI_BLUE);
        copy.setPreferredSize(new Dimension(32, 28));
        copy.setMinimumSize(new Dimension(32, 28));
        copy.setToolTipText("Salin " + (field == NoRujukanBPJS ? "nomor rujukan BPJS" : "nomor rujukan SATUSEHAT"));
        copy.getAccessibleContext().setAccessibleName(copy.getToolTipText());
        copy.addActionListener(e -> {
            if (field.getText().trim().isEmpty()) return;
            try {
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                        new java.awt.datatransfer.StringSelection(field.getText()), null);
                setStatus("Nomor rujukan berhasil disalin.", false);
            } catch (IllegalStateException | SecurityException ex) {
                setStatus("Nomor rujukan belum dapat disalin. Silakan coba lagi.", true);
            }
        });
        wrapper.add(field, BorderLayout.CENTER);
        wrapper.add(copy, BorderLayout.EAST);
        return wrapper;
    }

    private void styleInputUi(JComponent field) {
        field.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        field.setForeground(UI_TEXT);
        field.setBackground(field instanceof JTextField && !((JTextField) field).isEditable()
                ? UI_PAGE : Color.WHITE);
        field.setPreferredSize(new Dimension(120, 28));
        field.setMinimumSize(new Dimension(40, 28));
        // TextBox, ComboBox, dan Tanggal melukis bingkai dari widget Khanza.
    }

    private void styleBadgeUi(JLabel label, Color background, Color foreground) {
        label.setOpaque(true);
        label.setBackground(background);
        label.setForeground(foreground);
        label.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 10));
        label.setHorizontalAlignment(SwingConstants.CENTER);
        label.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
    }

    private void styleButtonUi(javax.swing.AbstractButton button, Color background, Color foreground) {
        button.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
        button.setBackground(background);
        button.setForeground(foreground);
        button.setPreferredSize(new Dimension(130, 34));
        button.setMinimumSize(new Dimension(110, 34));
        button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UI_LINE),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        button.setBorderPainted(true);
        button.setFocusPainted(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("ui.button.background", background);
        // Restore the chosen palette after widget.Button's built-in mouse effects.
        button.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                Color base = (Color) button.getClientProperty("ui.button.background");
                button.setBackground(!button.isEnabled() ? base
                        : Color.WHITE.equals(base) ? new Color(239, 246, 255) : base.darker());
            }
            @Override public void mouseExited(java.awt.event.MouseEvent e) {
                button.setBackground((Color) button.getClientProperty("ui.button.background"));
            }
        });
    }

    private void styleScrollUi(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(UI_PAGE);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        for (javax.swing.JScrollBar bar : new javax.swing.JScrollBar[]{
                scroll.getVerticalScrollBar(), scroll.getHorizontalScrollBar()}) {
            bar.setUI(new javax.swing.plaf.basic.BasicScrollBarUI() {
                @Override protected void configureScrollBarColors() {
                    thumbColor = new Color(203, 213, 225);
                    trackColor = UI_PAGE;
                }
                @Override protected javax.swing.JButton createDecreaseButton(int orientation) {
                    return emptyButton();
                }
                @Override protected javax.swing.JButton createIncreaseButton(int orientation) {
                    return emptyButton();
                }
                private javax.swing.JButton emptyButton() {
                    javax.swing.JButton button = new javax.swing.JButton();
                    button.setPreferredSize(new Dimension(0, 0));
                    button.setMinimumSize(new Dimension(0, 0));
                    button.setMaximumSize(new Dimension(0, 0));
                    return button;
                }
            });
            bar.setPreferredSize(bar.getOrientation() == SwingConstants.VERTICAL
                    ? new Dimension(10, 0) : new Dimension(0, 10));
        }
    }

    private void styleTableUi(JTable table) {
        table.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        table.setRowHeight(30);
        table.setBackground(Color.WHITE);
        table.setForeground(UI_TEXT);
        table.setSelectionBackground(new Color(219, 234, 254));
        table.setSelectionForeground(new Color(30, 64, 175));
        table.setGridColor(new Color(241, 245, 249));
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.getTableHeader().setPreferredSize(new Dimension(0, 32));
        table.getTableHeader().setReorderingAllowed(false);
        final javax.swing.table.TableCellRenderer baseHeader = table.getTableHeader().getDefaultRenderer();
        table.getTableHeader().setDefaultRenderer((t, value, selected, focus, row, column) -> {
            java.awt.Component rendered = baseHeader.getTableCellRendererComponent(t, value, selected, focus, row, column);
            rendered.setFont(new Font("Segoe UI Semibold", Font.PLAIN, 11));
            rendered.setBackground(new Color(241, 245, 249));
            rendered.setForeground(new Color(51, 65, 85));
            if (rendered instanceof JLabel) {
                ((JLabel) rendered).setHorizontalAlignment(SwingConstants.LEFT);
                ((JLabel) rendered).setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            }
            return rendered;
        });
        table.setDefaultRenderer(Object.class, new javax.swing.table.DefaultTableCellRenderer() {
            @Override public java.awt.Component getTableCellRendererComponent(JTable t, Object value,
                    boolean selected, boolean focus, int row, int column) {
                super.getTableCellRendererComponent(t, value, selected, focus, row, column);
                setBackground(selected ? t.getSelectionBackground() : row % 2 == 0 ? Color.WHITE : UI_PAGE);
                setForeground(selected ? t.getSelectionForeground() : UI_TEXT);
                setBorder(BorderFactory.createCompoundBorder(focus
                        ? BorderFactory.createLineBorder(UI_BLUE) : BorderFactory.createEmptyBorder(1, 1, 1, 1),
                        BorderFactory.createEmptyBorder(0, 9, 0, 9)));
                if (t.convertColumnIndexToModel(column) == 22 && !selected) {
                    boolean active = "Aktif".equals(value);
                    setBackground(active ? new Color(240, 253, 244) : new Color(255, 247, 237));
                    setForeground(active ? new Color(22, 101, 52) : new Color(154, 52, 18));
                }
                setToolTipText(value == null ? null : value.toString());
                return this;
            }
        });
    }

    private String selectedValueUi(int column) {
        int row = tbObat.getSelectedRow();
        Object value = row < 0 ? null : tbObat.getValueAt(row, column);
        return value == null ? "" : value.toString();
    }

    private void updatePatientIdentityUi() {
        NoSep.setText(selectedValueUi(0));
        NoRujukanBPJS.setText(selectedValueUi(5));
        NoRujukanSatuSehat.setText(selectedValueUi(16));
        pasienUi.setText(selectedValueUi(3));
        noRawatUi.setText(selectedValueUi(1));
        noRmUi.setText(selectedValueUi(2));
        encounterUi.setText(selectedValueUi(19));
        for (JTextField field : new JTextField[]{pasienUi, noRawatUi, noRmUi, encounterUi}) {
            field.setCaretPosition(0);
            field.setToolTipText(field.getText());
        }
        String status = selectedValueUi(22);
        statusRujukanUi.setText(status.isEmpty() ? "Belum dipilih" : status);
        boolean active = "Aktif".equals(status);
        boolean bisaCetak = active && !NoRujukanBPJS.getText().trim().isEmpty();
        cetakSepUi.setEnabled(bisaCetak);
        MnSuratRujukan.setEnabled(bisaCetak);
        muatDetailTersimpan(NoRujukanBPJS.getText().trim(), active);
        styleBadgeUi(statusRujukanUi, status.isEmpty() ? UI_PAGE
                : active ? new Color(240, 253, 244) : new Color(255, 247, 237),
                status.isEmpty() ? UI_MUTED : active ? new Color(22, 101, 52) : new Color(154, 52, 18));
    }


    private void muatDetailTersimpan(String nomor, boolean aktif) {
        for (JTextField field : new JTextField[]{ihsPasienUi, ihsDokterUi,
                kelompokUi, strataUi, spesialisUi, provinsiUi}) {
            isiDetailUi(field, "");
        }
        keteranganUi.setText(selectedValueUi(21));
        keteranganUi.setCaretPosition(0);
        bukaDetailUi.setEnabled(false);
        if (nomor.isEmpty()) return;

        String tabel = aktif ? "bridging_rujukan_satusehat" : "bridging_rujukan_satusehat_batal";
        String sql = "SELECT id_pasien_satusehat,kd_dokter_satusehat,kode_propinsi,nama_propinsi"
                + " FROM " + tabel + " WHERE no_rujukan=?";
        try (PreparedStatement ps = koneksi.prepareStatement(sql)) {
            ps.setString(1, nomor);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    isiDetailUi(ihsPasienUi, safe(rs.getString("id_pasien_satusehat")));
                    isiDetailUi(ihsDokterUi, safe(rs.getString("kd_dokter_satusehat")));
                    String kode = safe(rs.getString("kode_propinsi"));
                    String nama = safe(rs.getString("nama_propinsi"));
                    isiDetailUi(provinsiUi, kode.isEmpty() ? nama : kode + (nama.isEmpty() ? "" : " - " + nama));
                }
            }
        } catch (SQLException ex) {
            System.err.println("Identitas SATUSEHAT Data Rujukan gagal dimuat: " + ex.getSQLState());
        }

        try (PreparedStatement ps = koneksi.prepareStatement(
                "SELECT form_json FROM bridging_rujukan_satusehat_form WHERE no_rujukan_bpjs=? AND no_rawat=?")) {
            ps.setString(1, nomor);
            ps.setString(2, selectedValueUi(1));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return;
                JsonNode snapshot = mapper.readTree(safe(rs.getString("form_json")));
                if (snapshot == null || !snapshot.isObject()) return;
                isiDetailUi(kelompokUi, SatuSehatRujukanKompetensiData.display(
                        snapshot.path("kelompokWorkbook").asInt(0)));
                isiDetailUi(strataUi, snapshot.path("strataLayanan").asText());
                String spesialis = snapshot.path("namaSpesialisKompetensi").asText();
                isiDetailUi(spesialisUi, spesialis.isEmpty()
                        ? snapshot.path("kodeSpesialisKompetensi").asText() : spesialis);
                bukaDetailUi.setEnabled(aktif);
            }
        } catch (SQLException ex) {
            if (!"42S02".equals(ex.getSQLState())) {
                System.err.println("Snapshot Data Rujukan gagal dimuat: " + ex.getSQLState());
            }
        } catch (java.io.IOException ex) {
            System.err.println("Format snapshot Data Rujukan tidak valid.");
        }
    }

    private void isiDetailUi(JTextField field, String nilai) {
        field.setText(nilai);
        field.setCaretPosition(0);
        field.setToolTipText(nilai.isEmpty() ? null : nilai);
    }

    void tampilkanRujukanAktif(String nomor, String tanggal) {
        if (!nomor.isEmpty() && !tanggal.isEmpty()) {
            Valid.SetTgl(DTPCari1, tanggal);
            Valid.SetTgl(DTPCari2, tanggal);
        }
        tampil();
        if (nomor.isEmpty()) return;
        for (int row = 0; row < tbObat.getRowCount(); row++) {
            if (nomor.equals(tbObat.getValueAt(row, 5))) {
                tbObat.setRowSelectionInterval(row, row);
                tbObat.scrollRectToVisible(tbObat.getCellRect(row, 5, true));
                break;
            }
        }
    }

    private void bukaSnapshotTerpilih() {
        if (!"Aktif".equals(selectedValueUi(22)) || selectedValueUi(5).isEmpty()) return;
        String nomor = selectedValueUi(5);
        BPJSRujukanSatuSehat detail = new BPJSRujukanSatuSehat(
                getOwner() instanceof java.awt.Frame ? (java.awt.Frame) getOwner() : null, true);
        try {
            if (detail.bukaSnapshotRujukan(selectedValueUi(1), nomor)) {
                detail.setVisible(true);
                tampil();
            } else {
                JOptionPane.showMessageDialog(this, "Rincian lengkap rujukan ini belum tersimpan.",
                        "Data Rujukan", JOptionPane.INFORMATION_MESSAGE);
            }
        } finally {
            detail.dispose();
        }
    }

    private void cetakRujukanTerpilih() {
        String nomor = selectedValueUi(5);
        if (!"Aktif".equals(selectedValueUi(22)) || nomor.isEmpty()) return;
        final net.sf.jasperreports.engine.JasperPrint hasil;
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        try {
            hasil = BPJSRujukanSatuSehat.siapkanCetakanRujukan(koneksi, Sequel, nomor);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Cetakan belum bisa ditampilkan. " + safe(ex.getMessage()),
                    "Cetak SEP Rujukan", JOptionPane.ERROR_MESSAGE);
            return;
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
        javax.swing.JDialog preview = new javax.swing.JDialog(this, "Cetak SEP Rujukan " + nomor, true);
        preview.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        preview.add(new net.sf.jasperreports.swing.JRViewer(hasil));
        preview.setSize(Math.min(1000, getWidth()), Math.min(760, getHeight()));
        preview.setLocationRelativeTo(this);
        preview.setVisible(true);
    }

    /** This method is called from within the constructor to
     * initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is
     * always regenerated by the Form Editor.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jPopupMenu1 = new javax.swing.JPopupMenu();
        MnSuratRujukan = new javax.swing.JMenuItem();
        internalFrame1 = new widget.InternalFrame();
        Scroll = new widget.ScrollPane();
        tbObat = new widget.Table();
        jPanel3 = new javax.swing.JPanel();
        panelGlass8 = new widget.panelisi();
        jLabel19 = new widget.Label();
        DTPCari1 = new widget.Tanggal();
        jLabel21 = new widget.Label();
        DTPCari2 = new widget.Tanggal();
        cmbStatus = new widget.ComboBox();
        BtnHapus = new widget.Button();
        BtnEdit = new widget.Button();
        BtnPrint = new widget.Button();
        BtnKeluar = new widget.Button();
        btnKirim = new widget.Button();
        jLabel22 = new widget.Label();
        panelGlass9 = new widget.panelisi();
        jLabel6 = new widget.Label();
        TCari = new widget.TextBox();
        BtnCari = new widget.Button();
        BtnAll = new widget.Button();
        jLabel7 = new widget.Label();
        LCount = new widget.Label();
        tStatus = new widget.TextArea();
        tAlasan = new widget.TextBox();
        internalFrame6 = new widget.InternalFrame();
        jLabel30 = new widget.Label();
        TanggalRujukKeluar = new widget.Tanggal();
        jLabel12 = new widget.Label();
        KdPpkRujukan1 = new widget.TextBox();
        NmPpkRujukan1 = new widget.TextBox();
        btnPPKRujukan1 = new widget.Button();
        jLabel31 = new widget.Label();
        JenisPelayanan1 = new widget.ComboBox();
        jLabel32 = new widget.Label();
        KdPenyakit1 = new widget.TextBox();
        NmPenyakit1 = new widget.TextBox();
        btnDiagnosa1 = new widget.Button();
        LabelPoli1 = new widget.Label();
        KdPoli1 = new widget.TextBox();
        NmPoli1 = new widget.TextBox();
        btnPoli1 = new widget.Button();
        jLabel33 = new widget.Label();
        TipeRujukan = new widget.ComboBox();
        jLabel34 = new widget.Label();
        Catatan1 = new widget.TextBox();
        jLabel50 = new widget.Label();
        TanggalKunjungRujukan = new widget.Tanggal();
        jLabel13 = new widget.Label();
        NoRujukanBPJS = new widget.TextBox();
        jLabel14 = new widget.Label();
        NoRujukanSatuSehat = new widget.TextBox();
        jLabel15 = new widget.Label();
        NoSep = new widget.TextBox();

        jPopupMenu1.setName("jPopupMenu1"); // NOI18N

        MnSuratRujukan.setBackground(new java.awt.Color(255, 255, 254));
        MnSuratRujukan.setFont(new java.awt.Font("Tahoma", 0, 11)); // NOI18N
        MnSuratRujukan.setForeground(java.awt.Color.darkGray);
        MnSuratRujukan.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/category.png"))); // NOI18N
        MnSuratRujukan.setText("Surat Rujukan");
        MnSuratRujukan.setName("MnSuratRujukan"); // NOI18N
        MnSuratRujukan.setPreferredSize(new java.awt.Dimension(170, 28));
        MnSuratRujukan.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                MnSuratRujukanActionPerformed(evt);
            }
        });
        jPopupMenu1.add(MnSuratRujukan);

        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        setUndecorated(true);
        setResizable(false);

        internalFrame1.setBorder(javax.swing.BorderFactory.createTitledBorder(javax.swing.BorderFactory.createLineBorder(new java.awt.Color(240, 245, 235)), "::[ Data Rujukan Keluar VClaim Satu Sehat ]::", javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION, javax.swing.border.TitledBorder.DEFAULT_POSITION, new java.awt.Font("Tahoma", 0, 11), new java.awt.Color(50, 50, 50))); // NOI18N
        internalFrame1.setFont(new java.awt.Font("Tahoma", 2, 12)); // NOI18N
        internalFrame1.setName("internalFrame1"); // NOI18N
        internalFrame1.setLayout(new java.awt.BorderLayout(1, 1));

        Scroll.setName("Scroll"); // NOI18N
        Scroll.setOpaque(true);
        Scroll.setPreferredSize(new java.awt.Dimension(452, 200));

        tbObat.setAutoCreateRowSorter(true);
        tbObat.setToolTipText("Silahkan klik untuk memilih data yang mau diedit ataupun dihapus");
        tbObat.setComponentPopupMenu(jPopupMenu1);
        tbObat.setName("tbObat"); // NOI18N
        tbObat.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                tbObatMouseClicked(evt);
            }
        });
        tbObat.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyReleased(java.awt.event.KeyEvent evt) {
                tbObatKeyReleased(evt);
            }
        });
        Scroll.setViewportView(tbObat);

        internalFrame1.add(Scroll, java.awt.BorderLayout.CENTER);

        jPanel3.setName("jPanel3"); // NOI18N
        jPanel3.setOpaque(false);
        jPanel3.setPreferredSize(new java.awt.Dimension(44, 100));
        jPanel3.setLayout(new java.awt.BorderLayout(1, 1));

        panelGlass8.setName("panelGlass8"); // NOI18N
        panelGlass8.setPreferredSize(new java.awt.Dimension(44, 44));
        panelGlass8.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 5, 9));

        jLabel19.setText("Tgl.Rujuk :");
        jLabel19.setName("jLabel19"); // NOI18N
        jLabel19.setPreferredSize(new java.awt.Dimension(67, 23));
        panelGlass8.add(jLabel19);

        DTPCari1.setForeground(new java.awt.Color(50, 70, 50));
        DTPCari1.setModel(new javax.swing.DefaultComboBoxModel(new String[] { "14-06-2026" }));
        DTPCari1.setDisplayFormat("dd-MM-yyyy");
        DTPCari1.setName("DTPCari1"); // NOI18N
        DTPCari1.setOpaque(false);
        DTPCari1.setPreferredSize(new java.awt.Dimension(95, 23));
        panelGlass8.add(DTPCari1);

        jLabel21.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        jLabel21.setText("s.d.");
        jLabel21.setName("jLabel21"); // NOI18N
        jLabel21.setPreferredSize(new java.awt.Dimension(23, 23));
        panelGlass8.add(jLabel21);

        DTPCari2.setForeground(new java.awt.Color(50, 70, 50));
        DTPCari2.setModel(new javax.swing.DefaultComboBoxModel(new String[] { "14-06-2026" }));
        DTPCari2.setDisplayFormat("dd-MM-yyyy");
        DTPCari2.setName("DTPCari2"); // NOI18N
        DTPCari2.setOpaque(false);
        DTPCari2.setPreferredSize(new java.awt.Dimension(95, 23));
        panelGlass8.add(DTPCari2);

        cmbStatus.setModel(new javax.swing.DefaultComboBoxModel(new String[] { "Aktif", "Batal" }));
        cmbStatus.setName("cmbStatus"); // NOI18N
        cmbStatus.setPreferredSize(new java.awt.Dimension(100, 23));
        cmbStatus.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                cmbStatusActionPerformed(evt);
            }
        });
        panelGlass8.add(cmbStatus);

        BtnHapus.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/stop_f2.png"))); // NOI18N
        BtnHapus.setMnemonic('H');
        BtnHapus.setText("Hapus");
        BtnHapus.setToolTipText("Alt+H");
        BtnHapus.setName("BtnHapus"); // NOI18N
        BtnHapus.setPreferredSize(new java.awt.Dimension(100, 30));
        BtnHapus.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnHapusActionPerformed(evt);
            }
        });
        BtnHapus.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                BtnHapusKeyPressed(evt);
            }
        });
        panelGlass8.add(BtnHapus);

        BtnEdit.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/inventaris.png"))); // NOI18N
        BtnEdit.setMnemonic('G');
        BtnEdit.setText("Ganti");
        BtnEdit.setToolTipText("Alt+G");
        BtnEdit.setName("BtnEdit"); // NOI18N
        BtnEdit.setPreferredSize(new java.awt.Dimension(100, 30));
        BtnEdit.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnEditActionPerformed(evt);
            }
        });
        BtnEdit.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                BtnEditKeyPressed(evt);
            }
        });
        panelGlass8.add(BtnEdit);

        BtnPrint.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/b_print.png"))); // NOI18N
        BtnPrint.setMnemonic('T');
        BtnPrint.setText("Cetak");
        BtnPrint.setToolTipText("Alt+T");
        BtnPrint.setName("BtnPrint"); // NOI18N
        BtnPrint.setPreferredSize(new java.awt.Dimension(100, 30));
        BtnPrint.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnPrintActionPerformed(evt);
            }
        });
        BtnPrint.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                BtnPrintKeyPressed(evt);
            }
        });
        panelGlass8.add(BtnPrint);

        BtnKeluar.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/exit.png"))); // NOI18N
        BtnKeluar.setMnemonic('K');
        BtnKeluar.setText("Keluar");
        BtnKeluar.setToolTipText("Alt+K");
        BtnKeluar.setName("BtnKeluar"); // NOI18N
        BtnKeluar.setPreferredSize(new java.awt.Dimension(100, 30));
        BtnKeluar.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnKeluarActionPerformed(evt);
            }
        });
        BtnKeluar.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                BtnKeluarKeyPressed(evt);
            }
        });
        panelGlass8.add(BtnKeluar);

        btnKirim.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/34.png"))); // NOI18N
        btnKirim.setText("Input Rujukan");
        btnKirim.setName("btnKirim"); // NOI18N
        btnKirim.setPreferredSize(new java.awt.Dimension(120, 30));
        btnKirim.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnKirimActionPerformed(evt);
            }
        });
        panelGlass8.add(btnKirim);

        jLabel22.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        jLabel22.setName("jLabel22"); // NOI18N
        jLabel22.setPreferredSize(new java.awt.Dimension(73, 23));
        panelGlass8.add(jLabel22);

        jPanel3.add(panelGlass8, java.awt.BorderLayout.CENTER);

        panelGlass9.setName("panelGlass9"); // NOI18N
        panelGlass9.setPreferredSize(new java.awt.Dimension(44, 44));
        panelGlass9.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 5, 9));

        jLabel6.setText("Key Word :");
        jLabel6.setName("jLabel6"); // NOI18N
        jLabel6.setPreferredSize(new java.awt.Dimension(70, 23));
        panelGlass9.add(jLabel6);

        TCari.setName("TCari"); // NOI18N
        TCari.setPreferredSize(new java.awt.Dimension(250, 23));
        TCari.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                TCariKeyPressed(evt);
            }
        });
        panelGlass9.add(TCari);

        BtnCari.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/accept.png"))); // NOI18N
        BtnCari.setMnemonic('3');
        BtnCari.setToolTipText("Alt+3");
        BtnCari.setName("BtnCari"); // NOI18N
        BtnCari.setPreferredSize(new java.awt.Dimension(28, 23));
        BtnCari.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnCariActionPerformed(evt);
            }
        });
        BtnCari.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                BtnCariKeyPressed(evt);
            }
        });
        panelGlass9.add(BtnCari);

        BtnAll.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/Search-16x16.png"))); // NOI18N
        BtnAll.setMnemonic('M');
        BtnAll.setToolTipText("Alt+M");
        BtnAll.setName("BtnAll"); // NOI18N
        BtnAll.setPreferredSize(new java.awt.Dimension(28, 23));
        BtnAll.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnAllActionPerformed(evt);
            }
        });
        BtnAll.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                BtnAllKeyPressed(evt);
            }
        });
        panelGlass9.add(BtnAll);

        jLabel7.setText("Record :");
        jLabel7.setName("jLabel7"); // NOI18N
        jLabel7.setPreferredSize(new java.awt.Dimension(65, 23));
        panelGlass9.add(jLabel7);

        LCount.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        LCount.setText("0");
        LCount.setName("LCount"); // NOI18N
        LCount.setPreferredSize(new java.awt.Dimension(50, 23));
        panelGlass9.add(LCount);

        tStatus.setName("tStatus"); // NOI18N
        panelGlass9.add(tStatus);

        tAlasan.setName("tAlasan"); // NOI18N
        tAlasan.setPreferredSize(new java.awt.Dimension(300, 23));
        tAlasan.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                tAlasanKeyPressed(evt);
            }
        });
        panelGlass9.add(tAlasan);

        jPanel3.add(panelGlass9, java.awt.BorderLayout.PAGE_START);

        internalFrame1.add(jPanel3, java.awt.BorderLayout.PAGE_END);

        internalFrame6.setName("internalFrame6"); // NOI18N
        internalFrame6.setPreferredSize(new java.awt.Dimension(0, 165));
        internalFrame6.setLayout(null);

        jLabel30.setText("Tanggal Rujukan :");
        jLabel30.setName("jLabel30"); // NOI18N
        internalFrame6.add(jLabel30);
        jLabel30.setBounds(460, 40, 120, 23);

        TanggalRujukKeluar.setForeground(new java.awt.Color(50, 70, 50));
        TanggalRujukKeluar.setModel(new javax.swing.DefaultComboBoxModel(new String[] { "14-06-2026" }));
        TanggalRujukKeluar.setDisplayFormat("dd-MM-yyyy");
        TanggalRujukKeluar.setName("TanggalRujukKeluar"); // NOI18N
        TanggalRujukKeluar.setOpaque(false);
        TanggalRujukKeluar.setPreferredSize(new java.awt.Dimension(95, 23));
        TanggalRujukKeluar.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                TanggalRujukKeluarActionPerformed(evt);
            }
        });
        internalFrame6.add(TanggalRujukKeluar);
        TanggalRujukKeluar.setBounds(590, 40, 90, 23);

        jLabel12.setText("PPK Rujukan :");
        jLabel12.setName("jLabel12"); // NOI18N
        internalFrame6.add(jLabel12);
        jLabel12.setBounds(10, 70, 102, 23);

        KdPpkRujukan1.setEditable(false);
        KdPpkRujukan1.setBackground(new java.awt.Color(245, 250, 240));
        KdPpkRujukan1.setHighlighter(null);
        KdPpkRujukan1.setName("KdPpkRujukan1"); // NOI18N
        KdPpkRujukan1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                KdPpkRujukan1ActionPerformed(evt);
            }
        });
        internalFrame6.add(KdPpkRujukan1);
        KdPpkRujukan1.setBounds(120, 70, 75, 23);

        NmPpkRujukan1.setEditable(false);
        NmPpkRujukan1.setBackground(new java.awt.Color(245, 250, 240));
        NmPpkRujukan1.setHighlighter(null);
        NmPpkRujukan1.setName("NmPpkRujukan1"); // NOI18N
        internalFrame6.add(NmPpkRujukan1);
        NmPpkRujukan1.setBounds(200, 70, 220, 23);

        btnPPKRujukan1.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/190.png"))); // NOI18N
        btnPPKRujukan1.setMnemonic('X');
        btnPPKRujukan1.setToolTipText("Alt+X");
        btnPPKRujukan1.setName("btnPPKRujukan1"); // NOI18N
        btnPPKRujukan1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnPPKRujukan1ActionPerformed(evt);
            }
        });
        btnPPKRujukan1.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                btnPPKRujukan1KeyPressed(evt);
            }
        });
        internalFrame6.add(btnPPKRujukan1);
        btnPPKRujukan1.setBounds(420, 70, 28, 23);

        jLabel31.setText("Jns.Pelayanan :");
        jLabel31.setName("jLabel31"); // NOI18N
        internalFrame6.add(jLabel31);
        jLabel31.setBounds(460, 70, 120, 23);

        JenisPelayanan1.setModel(new javax.swing.DefaultComboBoxModel(new String[] { "1. Rawat Inap", "2. Rawat Jalan" }));
        JenisPelayanan1.setSelectedIndex(1);
        JenisPelayanan1.setName("JenisPelayanan1"); // NOI18N
        JenisPelayanan1.addItemListener(new java.awt.event.ItemListener() {
            public void itemStateChanged(java.awt.event.ItemEvent evt) {
                JenisPelayanan1ItemStateChanged(evt);
            }
        });
        JenisPelayanan1.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                JenisPelayanan1KeyPressed(evt);
            }
        });
        internalFrame6.add(JenisPelayanan1);
        JenisPelayanan1.setBounds(590, 70, 123, 23);

        jLabel32.setText("Diagnosa Rujuk :");
        jLabel32.setName("jLabel32"); // NOI18N
        internalFrame6.add(jLabel32);
        jLabel32.setBounds(10, 100, 102, 23);

        KdPenyakit1.setEditable(false);
        KdPenyakit1.setBackground(new java.awt.Color(245, 250, 240));
        KdPenyakit1.setHighlighter(null);
        KdPenyakit1.setName("KdPenyakit1"); // NOI18N
        internalFrame6.add(KdPenyakit1);
        KdPenyakit1.setBounds(120, 100, 75, 23);

        NmPenyakit1.setEditable(false);
        NmPenyakit1.setBackground(new java.awt.Color(245, 250, 240));
        NmPenyakit1.setHighlighter(null);
        NmPenyakit1.setName("NmPenyakit1"); // NOI18N
        internalFrame6.add(NmPenyakit1);
        NmPenyakit1.setBounds(200, 100, 220, 23);

        btnDiagnosa1.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/190.png"))); // NOI18N
        btnDiagnosa1.setMnemonic('X');
        btnDiagnosa1.setToolTipText("Alt+X");
        btnDiagnosa1.setName("btnDiagnosa1"); // NOI18N
        btnDiagnosa1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnDiagnosa1ActionPerformed(evt);
            }
        });
        btnDiagnosa1.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                btnDiagnosa1KeyPressed(evt);
            }
        });
        internalFrame6.add(btnDiagnosa1);
        btnDiagnosa1.setBounds(420, 100, 28, 23);

        LabelPoli1.setText("Poli Tujuan :");
        LabelPoli1.setName("LabelPoli1"); // NOI18N
        internalFrame6.add(LabelPoli1);
        LabelPoli1.setBounds(10, 130, 102, 23);

        KdPoli1.setEditable(false);
        KdPoli1.setBackground(new java.awt.Color(245, 250, 240));
        KdPoli1.setHighlighter(null);
        KdPoli1.setName("KdPoli1"); // NOI18N
        internalFrame6.add(KdPoli1);
        KdPoli1.setBounds(120, 130, 75, 23);

        NmPoli1.setEditable(false);
        NmPoli1.setBackground(new java.awt.Color(245, 250, 240));
        NmPoli1.setHighlighter(null);
        NmPoli1.setName("NmPoli1"); // NOI18N
        internalFrame6.add(NmPoli1);
        NmPoli1.setBounds(200, 130, 220, 23);

        btnPoli1.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/190.png"))); // NOI18N
        btnPoli1.setMnemonic('X');
        btnPoli1.setToolTipText("Alt+X");
        btnPoli1.setName("btnPoli1"); // NOI18N
        btnPoli1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnPoli1ActionPerformed(evt);
            }
        });
        btnPoli1.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                btnPoli1KeyPressed(evt);
            }
        });
        internalFrame6.add(btnPoli1);
        btnPoli1.setBounds(420, 130, 28, 23);

        jLabel33.setText("Tipe Rujukan :");
        jLabel33.setName("jLabel33"); // NOI18N
        internalFrame6.add(jLabel33);
        jLabel33.setBounds(460, 100, 120, 23);

        TipeRujukan.setModel(new javax.swing.DefaultComboBoxModel(new String[] { "0. Penuh", "1. Partial", "2. Rujuk Balik" }));
        TipeRujukan.setName("TipeRujukan"); // NOI18N
        TipeRujukan.addItemListener(new java.awt.event.ItemListener() {
            public void itemStateChanged(java.awt.event.ItemEvent evt) {
                TipeRujukanItemStateChanged(evt);
            }
        });
        TipeRujukan.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                TipeRujukanActionPerformed(evt);
            }
        });
        TipeRujukan.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                TipeRujukanKeyPressed(evt);
            }
        });
        internalFrame6.add(TipeRujukan);
        TipeRujukan.setBounds(590, 100, 123, 23);

        jLabel34.setText("Catatan :");
        jLabel34.setName("jLabel34"); // NOI18N
        internalFrame6.add(jLabel34);
        jLabel34.setBounds(460, 130, 120, 23);

        Catatan1.setHighlighter(null);
        Catatan1.setName("Catatan1"); // NOI18N
        Catatan1.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                Catatan1KeyPressed(evt);
            }
        });
        internalFrame6.add(Catatan1);
        Catatan1.setBounds(590, 130, 298, 23);

        jLabel50.setText("R.Kunjungan :");
        jLabel50.setName("jLabel50"); // NOI18N
        internalFrame6.add(jLabel50);
        jLabel50.setBounds(710, 70, 80, 23);

        TanggalKunjungRujukan.setForeground(new java.awt.Color(50, 70, 50));
        TanggalKunjungRujukan.setModel(new javax.swing.DefaultComboBoxModel(new String[] { "14-06-2026" }));
        TanggalKunjungRujukan.setDisplayFormat("dd-MM-yyyy");
        TanggalKunjungRujukan.setName("TanggalKunjungRujukan"); // NOI18N
        TanggalKunjungRujukan.setOpaque(false);
        TanggalKunjungRujukan.setPreferredSize(new java.awt.Dimension(95, 23));
        internalFrame6.add(TanggalKunjungRujukan);
        TanggalKunjungRujukan.setBounds(800, 70, 90, 23);

        jLabel13.setText("No Rujukan BPJS :");
        jLabel13.setName("jLabel13"); // NOI18N
        internalFrame6.add(jLabel13);
        jLabel13.setBounds(10, 10, 102, 23);

        NoRujukanBPJS.setEditable(false);
        NoRujukanBPJS.setBackground(new java.awt.Color(245, 250, 240));
        NoRujukanBPJS.setFont(new java.awt.Font("Tahoma", 1, 11)); // NOI18N
        NoRujukanBPJS.setHighlighter(null);
        NoRujukanBPJS.setName("NoRujukanBPJS"); // NOI18N
        internalFrame6.add(NoRujukanBPJS);
        NoRujukanBPJS.setBounds(120, 10, 300, 23);

        jLabel14.setText("No Rujukan Satu Sehat :");
        jLabel14.setName("jLabel14"); // NOI18N
        internalFrame6.add(jLabel14);
        jLabel14.setBounds(460, 10, 120, 23);

        NoRujukanSatuSehat.setEditable(false);
        NoRujukanSatuSehat.setBackground(new java.awt.Color(245, 250, 240));
        NoRujukanSatuSehat.setFont(new java.awt.Font("Tahoma", 1, 11)); // NOI18N
        NoRujukanSatuSehat.setHighlighter(null);
        NoRujukanSatuSehat.setName("NoRujukanSatuSehat"); // NOI18N
        internalFrame6.add(NoRujukanSatuSehat);
        NoRujukanSatuSehat.setBounds(590, 10, 270, 23);

        jLabel15.setText("No SEP BPJS :");
        jLabel15.setName("jLabel15"); // NOI18N
        internalFrame6.add(jLabel15);
        jLabel15.setBounds(10, 40, 102, 23);

        NoSep.setEditable(false);
        NoSep.setBackground(new java.awt.Color(245, 250, 240));
        NoSep.setFont(new java.awt.Font("Tahoma", 1, 11)); // NOI18N
        NoSep.setHighlighter(null);
        NoSep.setName("NoSep"); // NOI18N
        internalFrame6.add(NoSep);
        NoSep.setBounds(120, 40, 300, 23);

        internalFrame1.add(internalFrame6, java.awt.BorderLayout.PAGE_START);

        getContentPane().add(internalFrame1, java.awt.BorderLayout.CENTER);

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void BtnHapusActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnHapusActionPerformed
        if(tbObat.getSelectedRow()!= -1){
//            try {
//                bodyWithDeleteRequest();
//            }catch (Exception ex) {
//                System.out.println("Notifikasi Bridging : "+ex);
//                if(ex.toString().contains("UnknownHostException")){
//                    JOptionPane.showMessageDialog(null,"Koneksi ke server BPJS terputus...!");
//                }
//            }
            doHapusRujukan();
        }else{
            JOptionPane.showMessageDialog(null,"Silahkan pilih dulu data yang mau dihapus..!!");
        }  
}//GEN-LAST:event_BtnHapusActionPerformed

    private void BtnHapusKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnHapusKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            BtnHapusActionPerformed(null);
        }else{
            //Valid.pindah(evt, BtnBatal, BtnEdit);
        }
}//GEN-LAST:event_BtnHapusKeyPressed

    private void BtnEditActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnEditActionPerformed
        if ("Aktif".equals(selectedValueUi(22))) {
            if (TipeRujukan.getSelectedIndex() < 0) {
                JOptionPane.showMessageDialog(this, "Pilih tipe rujukan terlebih dahulu.");
                return;
            }
            if (KdPpkRujukan1.getText().trim().equals("")||NmPpkRujukan1.getText().trim().equals("")) {
                Valid.textKosong(KdPpkRujukan1, "PPK Rujukan");
            }else if (KdPenyakit1.getText().trim().equals("")||NmPenyakit1.getText().trim().equals("")) {
                Valid.textKosong(KdPenyakit1, "Diagnosa");
            }else if (Catatan1.getText().trim().equals("")) {
                Valid.textKosong(Catatan1, "Catatan");
            }else if(KdPoli1.getText().trim().equals("")||NmPoli1.getText().trim().equals("")){
                Valid.textKosong(KdPoli1, "Poli Tujuan");        
            }else{  
                try {
                    URL = link+"/Rujukan/2.0/Update";	
                    headers = new HttpHeaders();
                    headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
                    headers.add("X-Cons-ID",koneksiDB.CONSIDAPIBPJS());
                    utc=String.valueOf(api.GetUTCdatetimeAsString());
                    headers.add("X-Timestamp",utc);
                    headers.add("X-Signature",api.getHmac(utc));
                    headers.add("user_key",koneksiDB.USERKEYAPIBPJS());
                    requestJson ="{" +
                                    "\"request\": {" +
                                        "\"t_rujukan\": {" +
                                            "\"noRujukan\": \""+tbObat.getValueAt(tbObat.getSelectedRow(),5).toString()+"\"," +
                                            "\"tglRujukan\": \""+Valid.SetTgl(TanggalRujukKeluar.getSelectedItem()+"")+"\"," +
                                            "\"tglRencanaKunjungan\": \""+Valid.SetTgl(TanggalKunjungRujukan.getSelectedItem()+"")+"\"," +
                                            "\"ppkDirujuk\": \""+KdPpkRujukan1.getText()+"\"," +
                                            "\"jnsPelayanan\": \""+JenisPelayanan1.getSelectedItem().toString().substring(0,1)+"\"," +
                                            "\"catatan\": \""+Catatan1.getText()+"\"," +
                                            "\"diagRujukan\": \""+KdPenyakit1.getText()+"\"," +
                                            "\"tipeRujukan\": \""+TipeRujukan.getSelectedItem().toString().substring(0,1)+"\"," +
                                            "\"poliRujukan\": \""+KdPoli1.getText()+"\"," +
                                            "\"user\": \""+user+"\"" +
                                        "}" +
                                    "}" +
                                  "}";
                    requestEntity = new HttpEntity(requestJson,headers);
                    root = BPJSRujukanAudit.kirim(HttpMethod.PUT, URL, requestJson,
                            () -> api.getRest().exchange(URL, HttpMethod.PUT, requestEntity, String.class),
                            mapper::readTree);
                    nameNode = root.path("metaData");
                    System.out.println("code : "+nameNode.path("code").asText());
                    System.out.println("message : "+nameNode.path("message").asText());
                    if(nameNode.path("code").asText().equals("200")){
                        response = mapper.readTree(api.Decrypt(root.path("response").asText(),utc));
                        //response = root.path("response");
                    
                        Sequel.mengedit3("bridging_rujukan_bpjs","no_rujukan=?","ppkDirujuk=?,tipeRujukan=?,jnsPelayanan=?,catatan=?,diagRujukan=?,poliRujukan=?,nm_ppkDirujuk=?,nama_diagRujukan=?,nama_poliRujukan=?,tglRencanaKunjungan=?",11,new String[]{
                            KdPpkRujukan1.getText(),TipeRujukan.getSelectedItem().toString().substring(0,1),JenisPelayanan1.getSelectedItem().toString().substring(0,1),Catatan1.getText(),KdPenyakit1.getText(),KdPoli1.getText(),NmPpkRujukan1.getText(),
                            NmPenyakit1.getText(),NmPoli1.getText(),Valid.SetTgl(TanggalKunjungRujukan.getSelectedItem()+""),tbObat.getValueAt(tbObat.getSelectedRow(),5).toString()
                        });
                        Sequel.mengedit3("rujuk","no_rujuk=?","keterangan_diagnosa=?,keterangan=?",3,new String[]{
                            NmPenyakit1.getText(),Catatan1.getText(),tbObat.getValueAt(tbObat.getSelectedRow(),5).toString()
                        });
                        tampil();
                        emptTeks();
                    }else{
                        JOptionPane.showMessageDialog(null,nameNode.path("message").asText());
                    }
                }catch (Exception ex) {
                    System.out.println("Notifikasi Bridging : "+ex);
                    if(ex.toString().contains("UnknownHostException")){
                        JOptionPane.showMessageDialog(null,"Koneksi ke server BPJS terputus...!");
                    }
                }
            }
        }     
}//GEN-LAST:event_BtnEditActionPerformed

    private void BtnEditKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnEditKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            BtnEditActionPerformed(null);
        }else{
            Valid.pindah(evt, BtnHapus, BtnPrint);
        }
}//GEN-LAST:event_BtnEditKeyPressed

    private void BtnKeluarActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnKeluarActionPerformed
        dispose();
}//GEN-LAST:event_BtnKeluarActionPerformed

    private void BtnKeluarKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnKeluarKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            dispose();
        }else{Valid.pindah(evt,BtnEdit,TCari);}
}//GEN-LAST:event_BtnKeluarKeyPressed

    private void BtnPrintActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnPrintActionPerformed
        this.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        BtnCariActionPerformed(evt);
        if(tabMode.getRowCount()==0){
            JOptionPane.showMessageDialog(null,"Maaf, data sudah habis. Tidak ada data yang bisa anda print...!!!!");
            TCari.requestFocus();
        }else if(tabMode.getRowCount()!=0){            
            Map<String, Object> param = new HashMap<>(); 
                param.put("namars",akses.getnamars());
                param.put("alamatrs",akses.getalamatrs());
                param.put("kotars",akses.getkabupatenrs());
                param.put("propinsirs",akses.getpropinsirs());
                param.put("kontakrs",akses.getkontakrs());
                param.put("emailrs",akses.getemailrs());   
                param.put("logo",Sequel.cariGambar("select setting.logo from setting")); 
                param.put("tanggal1",Valid.SetTgl(DTPCari1.getSelectedItem()+"")); 
                param.put("tanggal2",Valid.SetTgl(DTPCari2.getSelectedItem()+"")); 
                param.put("parameter","%"+TCari.getText().trim()+"%"); 
            Valid.MyReport("rptBridgingDaftarRujukan.jasper","report","::[ Data Bridging Rujukan VClaim ]::",param);
        }
        this.setCursor(Cursor.getDefaultCursor());
}//GEN-LAST:event_BtnPrintActionPerformed

    private void BtnPrintKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnPrintKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            BtnPrintActionPerformed(null);
        }else{
            Valid.pindah(evt, BtnEdit, BtnKeluar);
        }
}//GEN-LAST:event_BtnPrintKeyPressed

    private void TCariKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_TCariKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_ENTER){
            BtnCariActionPerformed(null);
        }else if(evt.getKeyCode()==KeyEvent.VK_PAGE_DOWN){
            BtnCari.requestFocus();
        }else if(evt.getKeyCode()==KeyEvent.VK_PAGE_UP){
            BtnKeluar.requestFocus();
        }
}//GEN-LAST:event_TCariKeyPressed

    private void BtnCariActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnCariActionPerformed
        tampil();
}//GEN-LAST:event_BtnCariActionPerformed

    private void BtnCariKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnCariKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            BtnCariActionPerformed(null);
        }else{
            Valid.pindah(evt, TCari, BtnAll);
        }
}//GEN-LAST:event_BtnCariKeyPressed

    private void BtnAllActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnAllActionPerformed
        TCari.setText("");
        tampil();
}//GEN-LAST:event_BtnAllActionPerformed

    private void BtnAllKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnAllKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            tampil();
            TCari.setText("");
        }else{
            //Valid.pindah(evt, BtnCari, TPasien);
        }
}//GEN-LAST:event_BtnAllKeyPressed

    private void tbObatMouseClicked(java.awt.event.MouseEvent evt) {//GEN-FIRST:event_tbObatMouseClicked
        if(tabMode.getRowCount()!=0){
            try {
                getData();
            } catch (java.lang.NullPointerException e) {
            }
        }
}//GEN-LAST:event_tbObatMouseClicked

    private void MnSuratRujukanActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_MnSuratRujukanActionPerformed
        cetakRujukanTerpilih();
    }//GEN-LAST:event_MnSuratRujukanActionPerformed

    private void btnPPKRujukan1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnPPKRujukan1ActionPerformed
        faskes.setSize(internalFrame1.getWidth()-20,internalFrame1.getHeight()-20);
        faskes.setLocationRelativeTo(internalFrame1);
        faskes.setVisible(true);
    }//GEN-LAST:event_btnPPKRujukan1ActionPerformed

    private void btnPPKRujukan1KeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_btnPPKRujukan1KeyPressed
        // TODO add your handling code here:
    }//GEN-LAST:event_btnPPKRujukan1KeyPressed

    private void JenisPelayanan1ItemStateChanged(java.awt.event.ItemEvent evt) {//GEN-FIRST:event_JenisPelayanan1ItemStateChanged
        // TODO add your handling code here:
    }//GEN-LAST:event_JenisPelayanan1ItemStateChanged

    private void JenisPelayanan1KeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_JenisPelayanan1KeyPressed
        // TODO add your handling code here:
    }//GEN-LAST:event_JenisPelayanan1KeyPressed

    private void btnDiagnosa1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnDiagnosa1ActionPerformed
        penyakit.setSize(internalFrame1.getWidth()-20,internalFrame1.getHeight()-20);
        penyakit.setLocationRelativeTo(internalFrame1);
        penyakit.setVisible(true);
    }//GEN-LAST:event_btnDiagnosa1ActionPerformed

    private void btnDiagnosa1KeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_btnDiagnosa1KeyPressed
        // TODO add your handling code here:
    }//GEN-LAST:event_btnDiagnosa1KeyPressed

    private void btnPoli1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnPoli1ActionPerformed
        poli.setSize(internalFrame1.getWidth()-20,internalFrame1.getHeight()-20);
        poli.setLocationRelativeTo(internalFrame1);
        poli.setVisible(true);
    }//GEN-LAST:event_btnPoli1ActionPerformed

    private void btnPoli1KeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_btnPoli1KeyPressed
        // TODO add your handling code here:
    }//GEN-LAST:event_btnPoli1KeyPressed

    private void TipeRujukanItemStateChanged(java.awt.event.ItemEvent evt) {//GEN-FIRST:event_TipeRujukanItemStateChanged
        // TODO add your handling code here:
    }//GEN-LAST:event_TipeRujukanItemStateChanged

    private void TipeRujukanActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_TipeRujukanActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_TipeRujukanActionPerformed

    private void TipeRujukanKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_TipeRujukanKeyPressed
        // TODO add your handling code here:
    }//GEN-LAST:event_TipeRujukanKeyPressed

    private void Catatan1KeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_Catatan1KeyPressed
        // TODO add your handling code here:
    }//GEN-LAST:event_Catatan1KeyPressed

    private void tbObatKeyReleased(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_tbObatKeyReleased
        if(tabMode.getRowCount()!=0){
            if((evt.getKeyCode()==KeyEvent.VK_ENTER)||(evt.getKeyCode()==KeyEvent.VK_UP)||(evt.getKeyCode()==KeyEvent.VK_DOWN)){
                try {
                    getData();
                } catch (java.lang.NullPointerException e) {
                }
            }
        }
    }//GEN-LAST:event_tbObatKeyReleased

    private void TanggalRujukKeluarActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_TanggalRujukKeluarActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_TanggalRujukKeluarActionPerformed

    private void KdPpkRujukan1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_KdPpkRujukan1ActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_KdPpkRujukan1ActionPerformed

    private void tAlasanKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_tAlasanKeyPressed
        // TODO add your handling code here:
    }//GEN-LAST:event_tAlasanKeyPressed

    private void cmbStatusActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_cmbStatusActionPerformed
        // TODO add your handling code here:
    }//GEN-LAST:event_cmbStatusActionPerformed

    private void btnKirimActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnKirimActionPerformed
        // TODO add your handling code here:
        
        
         this.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            BPJSRujukanSatuSehat aplikasi=new BPJSRujukanSatuSehat(null,false);
            aplikasi.setNoRawat("");
            aplikasi.loadData();
            aplikasi.setSize(internalFrame1.getWidth(),internalFrame1.getHeight());
            aplikasi.setLocationRelativeTo(internalFrame1);
            aplikasi.setVisible(true);
            this.setCursor(Cursor.getDefaultCursor());
    }//GEN-LAST:event_btnKirimActionPerformed

    /**
    * @param args the command line arguments
    */
    public static void main(String args[]) {
        java.awt.EventQueue.invokeLater(() -> {
            BPJSRujukanKeluarSatuSehat dialog = new BPJSRujukanKeluarSatuSehat(new javax.swing.JFrame(), true);
            dialog.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowClosing(java.awt.event.WindowEvent e) {
                    System.exit(0);
                }
            });
            dialog.setVisible(true);
        });
    }

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private widget.Button BtnAll;
    private widget.Button BtnCari;
    private widget.Button BtnEdit;
    private widget.Button BtnHapus;
    private widget.Button BtnKeluar;
    private widget.Button BtnPrint;
    private widget.TextBox Catatan1;
    private widget.Tanggal DTPCari1;
    private widget.Tanggal DTPCari2;
    private widget.ComboBox JenisPelayanan1;
    private widget.TextBox KdPenyakit1;
    private widget.TextBox KdPoli1;
    private widget.TextBox KdPpkRujukan1;
    private widget.Label LCount;
    private widget.Label LabelPoli1;
    private javax.swing.JMenuItem MnSuratRujukan;
    private widget.TextBox NmPenyakit1;
    private widget.TextBox NmPoli1;
    private widget.TextBox NmPpkRujukan1;
    private widget.TextBox NoRujukanBPJS;
    private widget.TextBox NoRujukanSatuSehat;
    private widget.TextBox NoSep;
    private widget.ScrollPane Scroll;
    private widget.TextBox TCari;
    private widget.Tanggal TanggalKunjungRujukan;
    private widget.Tanggal TanggalRujukKeluar;
    private widget.ComboBox TipeRujukan;
    private widget.Button btnDiagnosa1;
    private widget.Button btnKirim;
    private widget.Button btnPPKRujukan1;
    private widget.Button btnPoli1;
    private widget.ComboBox cmbStatus;
    private widget.InternalFrame internalFrame1;
    private widget.InternalFrame internalFrame6;
    private widget.Label jLabel12;
    private widget.Label jLabel13;
    private widget.Label jLabel14;
    private widget.Label jLabel15;
    private widget.Label jLabel19;
    private widget.Label jLabel21;
    private widget.Label jLabel22;
    private widget.Label jLabel30;
    private widget.Label jLabel31;
    private widget.Label jLabel32;
    private widget.Label jLabel33;
    private widget.Label jLabel34;
    private widget.Label jLabel50;
    private widget.Label jLabel6;
    private widget.Label jLabel7;
    private javax.swing.JPanel jPanel3;
    private javax.swing.JPopupMenu jPopupMenu1;
    private widget.panelisi panelGlass8;
    private widget.panelisi panelGlass9;
    private widget.TextBox tAlasan;
    private widget.TextArea tStatus;
    private widget.Table tbObat;
    // End of variables declaration//GEN-END:variables

    public void tampil() {
    Valid.tabelKosong(tabMode);

    String status = cmbStatus.getSelectedItem().toString();

    String tBpjs;
    String tSatusehat;
    String keterangan;
    String aktif ;

   if (status.equals("Batal")) {
        tBpjs = "bridging_rujukan_bpjs_batal";
        tSatusehat = "bridging_rujukan_satusehat_batal";
        keterangan = "b.alasan_batal";
         aktif = "'Batal'";
    } else {
        // Aktif
        tBpjs = "bridging_rujukan_bpjs";
        tSatusehat = "bridging_rujukan_satusehat";
        keterangan = "b.catatan";
         aktif = "'Aktif'";
    }

    String sql =
        "select " +
        "b.no_sep, s.no_rawat, s.nomr, s.nama_pasien, b.tglRujukan, " +
        "b.no_rujukan, b.ppkDirujuk, b.nm_ppkDirujuk, " +
        "if(b.jnsPelayanan='1','1. Rawat Inap','2. Rawat Jalan') as jnsPelayanan, " +
        "b.tipeRujukan, " +
        keterangan + " as catatan, b.diagRujukan, b.nama_diagRujukan, " +
        "b.poliRujukan, b.nama_poliRujukan, b.tglRencanaKunjungan, " +
        "ss.no_rujukan_satusehat, ss.kdppk_satusehat_tujuan, " +
        "ss.service_request_id, ss.encounter_reference, " +
        "ss.patient_instruction, ss.keterangan_rujukan, " +
        aktif + " as status "+
        "from bridging_sep s " +
        "inner join " + tBpjs + " b on b.no_sep = s.no_sep " +
        "inner join " + tSatusehat + " ss on b.no_rujukan = ss.no_rujukan " +
        "where b.tglRujukan between ? and ? " +
        "order by b.tglRujukan";

    try {

        ps = koneksi.prepareStatement(sql);
        ps.setString(1, Valid.SetTgl(DTPCari1.getSelectedItem() + ""));
        ps.setString(2, Valid.SetTgl(DTPCari2.getSelectedItem() + ""));

        rs = ps.executeQuery();

        // =========================
        // 1. MAPPING DULU (LIST)
        // =========================
        java.util.List<Object[]> data = new java.util.ArrayList<>();

        while (rs.next()) {
            data.add(new Object[]{
                rs.getString("no_sep"),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getString(8),
                rs.getString(9),
                rs.getString(10),
                rs.getString(11),
                rs.getString(12),
                rs.getString(13),
                rs.getString(14),
                rs.getString(15),
                rs.getString(16),
                rs.getString(17),
                rs.getString(18),
                rs.getString(19),
                rs.getString(20),
                rs.getString(21),
                rs.getString(22),
                rs.getString(23)
            });
        }

        // =========================
        // 2. SEARCH FILTER (MEMORY)
        // =========================
        String cari = TCari.getText().trim().toLowerCase();

        if (!cari.equals("")) {
            java.util.List<Object[]> filtered = new java.util.ArrayList<>();

            for (Object[] row : data) {

                boolean match =
                    (row[0] + "").toLowerCase().contains(cari) ||
                    (row[1] + "").toLowerCase().contains(cari) ||
                    (row[2] + "").toLowerCase().contains(cari) ||
                    (row[3] + "").toLowerCase().contains(cari) ||
                    (row[5] + "").toLowerCase().contains(cari);

                if (match) {
                    filtered.add(row);
                }
            }

            data = filtered;
        }

        // =========================
        // 3. RENDER KE TABLE (1x LOOP SAJA)
        // =========================
        for (Object[] row : data) {
            tabMode.addRow(row);
        }

        LCount.setText("" + data.size());

    } catch (Exception e) {
        System.out.println("Notif : " + e);
    } finally {
        try {
            if (rs != null) rs.close();
            if (ps != null) ps.close();
        } catch (Exception e) {
            System.out.println(e);
        }
    }
}
    
    public void tampila() {
        Valid.tabelKosong(tabMode);
        
        
        String baseQueryAktif =
            "select bridging_rujukan_bpjs.no_sep, bridging_sep.no_rawat,bridging_sep.nomr,bridging_sep.nama_pasien,bridging_rujukan_bpjs.tglRujukan,"+
            "bridging_rujukan_bpjs.no_rujukan,bridging_rujukan_bpjs.ppkDirujuk,bridging_rujukan_bpjs.nm_ppkDirujuk,"+
            "if(bridging_rujukan_bpjs.jnsPelayanan='1','1. Rawat Inap','2. Rawat Jalan'),bridging_rujukan_bpjs.tipeRujukan,bridging_rujukan_bpjs.catatan,"+
            "bridging_rujukan_bpjs.diagRujukan,bridging_rujukan_bpjs.nama_diagRujukan,bridging_rujukan_bpjs.poliRujukan,"+
            "bridging_rujukan_bpjs.nama_poliRujukan,bridging_rujukan_bpjs.tglRencanaKunjungan,"+
            "bridging_rujukan_satusehat.no_rujukan_satusehat,bridging_rujukan_satusehat.kdppk_satusehat_tujuan,"+
            "bridging_rujukan_satusehat.service_request_id,bridging_rujukan_satusehat.encounter_reference,"+
            "bridging_rujukan_satusehat.patient_instruction,bridging_rujukan_satusehat.keterangan_rujukan "+
            "from bridging_sep "+
            "inner join bridging_rujukan_bpjs on bridging_rujukan_bpjs.no_sep=bridging_sep.no_sep "+
            "inner join bridging_rujukan_satusehat on bridging_rujukan_bpjs.no_rujukan=bridging_rujukan_satusehat.no_rujukan ";

        String baseQueryBatal =
            "select bridging_rujukan_bpjs_batal.no_sep, bridging_sep.no_rawat,bridging_sep.nomr,bridging_sep.nama_pasien,bridging_rujukan_bpjs_batal.tglRujukan,"+
            "bridging_rujukan_bpjs_batal.no_rujukan,bridging_rujukan_bpjs_batal.ppkDirujuk,bridging_rujukan_bpjs_batal.nm_ppkDirujuk,"+
            "if(bridging_rujukan_bpjs_batal.jnsPelayanan='1','1. Rawat Inap','2. Rawat Jalan'),bridging_rujukan_bpjs_batal.tipeRujukan,bridging_rujukan_bpjs_batal.catatan,"+
            "bridging_rujukan_bpjs_batal.diagRujukan,bridging_rujukan_bpjs_batal.nama_diagRujukan,bridging_rujukan_bpjs_batal.poliRujukan,"+
            "bridging_rujukan_bpjs_batal.nama_poliRujukan,bridging_rujukan_bpjs_batal.tglRencanaKunjungan,"+
            "bridging_rujukan_satusehat.no_rujukan_satusehat,bridging_rujukan_satusehat.kdppk_satusehat_tujuan,"+
            "bridging_rujukan_satusehat.service_request_id,bridging_rujukan_satusehat.encounter_reference,"+
            "bridging_rujukan_satusehat.patient_instruction,bridging_rujukan_satusehat.keterangan_rujukan "+
            "from bridging_sep "+
            "inner join bridging_rujukan_bpjs_batal on bridging_rujukan_bpjs_batal.no_sep=bridging_sep.no_sep "+
            "inner join bridging_rujukan_satusehat on bridging_rujukan_bpjs_batal.no_rujukan=bridging_rujukan_satusehat.no_rujukan ";
        
        
        String status = cmbStatus.getSelectedItem().toString();

        String sql = "";

        if (status.equals("Semua")) {
            sql = baseQueryAktif + " UNION ALL " + baseQueryBatal;
        } else if (status.equals("Aktif")) {
            sql = baseQueryAktif;
        } else {
            sql = baseQueryBatal;
        }
        
        //
        sql = "select * from (" + sql + ") as data where tglRujukan between ? and ? "
        + (TCari.getText().trim().equals("") ? "" :
        "and (no_sep like ? or no_rawat like ? or nomr like ? or nama_pasien like ? or no_rujukan like ?)");
        
       
//          String querylama ="    select bridging_rujukan_bpjs.no_sep, bridging_sep.no_rawat,bridging_sep.nomr,bridging_sep.nama_pasien,bridging_rujukan_bpjs.tglRujukan,"+
//                    "bridging_rujukan_bpjs.no_rujukan,bridging_rujukan_bpjs.ppkDirujuk,bridging_rujukan_bpjs.nm_ppkDirujuk,"+
//                    "if(bridging_rujukan_bpjs.jnsPelayanan='1','1. Rawat Inap','2. Rawat Jalan'),bridging_rujukan_bpjs.tipeRujukan,bridging_rujukan_bpjs.catatan,"+
//                    "bridging_rujukan_bpjs.diagRujukan,bridging_rujukan_bpjs.nama_diagRujukan,bridging_rujukan_bpjs.poliRujukan,"+
//                    "bridging_rujukan_bpjs.nama_poliRujukan,bridging_rujukan_bpjs.tglRencanaKunjungan,  "+
//                     //tambnahn dari satu sehat       
//                    "bridging_rujukan_satusehat.no_rujukan_satusehat,bridging_rujukan_satusehat.kdppk_satusehat_tujuan,bridging_rujukan_satusehat.service_request_id,"+
//                     "bridging_rujukan_satusehat.encounter_reference,bridging_rujukan_satusehat.patient_instruction,bridging_rujukan_satusehat.keterangan_rujukan "+   
//                    "from bridging_sep inner join bridging_rujukan_bpjs on bridging_rujukan_bpjs.no_sep=bridging_sep.no_sep " + 
//                    "inner join bridging_rujukan_satusehat on bridging_rujukan_bpjs.no_rujukan=bridging_rujukan_satusehat.no_rujukan "+        
//                    "where "+
//                    "bridging_rujukan_bpjs.tglRujukan between ? and ? "+(TCari.getText().trim().equals("")?"":
//                    "and (bridging_rujukan_bpjs.no_sep like ? or bridging_sep.no_rawat like ? or bridging_sep.nomr like ? or "+
//                    "bridging_sep.nama_pasien like ? or bridging_rujukan_bpjs.no_rujukan like ? or bridging_rujukan_bpjs.ppkDirujuk like ? or "+
//                    "bridging_rujukan_bpjs.nm_ppkDirujuk like ? or bridging_rujukan_bpjs.diagRujukan like ? or bridging_rujukan_bpjs.nama_diagRujukan like ? or "+
//                    "bridging_rujukan_bpjs.poliRujukan like ? or bridging_rujukan_bpjs.nama_poliRujukan like ? or bridging_rujukan_bpjs.catatan like ? or bridging_rujukan_satusehat.no_rujukan_satusehat like ?)")+
//                    " order by bridging_rujukan_bpjs.tglRujukan";
        try{
            ps=koneksi.prepareStatement(sql);
            try {
                ps.setString(1,Valid.SetTgl(DTPCari1.getSelectedItem()+""));
                ps.setString(2,Valid.SetTgl(DTPCari2.getSelectedItem()+""));
                if(!TCari.getText().trim().equals("")){
                    ps.setString(3,"%"+TCari.getText().trim()+"%");
                    ps.setString(4,"%"+TCari.getText().trim()+"%");
                    ps.setString(5,"%"+TCari.getText().trim()+"%");
                    ps.setString(6,"%"+TCari.getText().trim()+"%");
                    ps.setString(7,"%"+TCari.getText().trim()+"%");
//                    ps.setString(8,"%"+TCari.getText().trim()+"%");
//                    ps.setString(9,"%"+TCari.getText().trim()+"%");
//                    ps.setString(10,"%"+TCari.getText().trim()+"%");
//                    ps.setString(11,"%"+TCari.getText().trim()+"%");
//                    ps.setString(12,"%"+TCari.getText().trim()+"%");
//                    ps.setString(13,"%"+TCari.getText().trim()+"%");
//                    ps.setString(14,"%"+TCari.getText().trim()+"%");
//                    ps.setString(15,"%"+TCari.getText().trim()+"%");
                }
                rs=ps.executeQuery();
                while(rs.next()){
                    tabMode.addRow(new Object[]{
                        rs.getString(1),rs.getString(2),rs.getString(3),
                        rs.getString(4),rs.getString(5),rs.getString(6),
                        rs.getString(7),rs.getString(8),rs.getString(9),
                        rs.getString(10),rs.getString(11),rs.getString(12),
                        rs.getString(13),rs.getString(14),rs.getString(15),
                        rs.getString(16),
                        // rujukan satu sehat
                        rs.getString(17),rs.getString(18),rs.getString(19),rs.getString(20),rs.getString(21),rs.getString(22)
                    });
                }
            } catch (Exception e) {
                System.out.println("Notif : "+e);
            } finally{
                if(rs!=null){
                    rs.close();
                }
                if(ps!=null){
                    ps.close();
                }
            }
        }catch(SQLException e){
            System.out.println("Notifikasi : "+e);
        }
        int b=tabMode.getRowCount();
        LCount.setText(""+b);
    }

    public void emptTeks() {
        KdPpkRujukan1.setText("");
        NmPpkRujukan1.setText("");
        KdPoli1.setText("");
        NmPoli1.setText("");
        KdPenyakit1.setText("");
        NmPenyakit1.setText("");
        Catatan1.setText("");
    }

    

    private void getData() {
        if(tbObat.getSelectedRow()!= -1){
            String tipe = selectedValueUi(9);
            TipeRujukan.setSelectedIndex(-1);
            if (!tipe.isEmpty()) {
                for (int index = 0; index < TipeRujukan.getItemCount(); index++) {
                    if (TipeRujukan.getItemAt(index).toString().startsWith(tipe.substring(0, 1) + ".")) {
                        TipeRujukan.setSelectedIndex(index);
                        break;
                    }
                }
            }
            KdPpkRujukan1.setText(tbObat.getValueAt(tbObat.getSelectedRow(),6).toString());
            NmPpkRujukan1.setText(tbObat.getValueAt(tbObat.getSelectedRow(),7).toString());
            KdPenyakit1.setText(tbObat.getValueAt(tbObat.getSelectedRow(),11).toString());
            NmPenyakit1.setText(tbObat.getValueAt(tbObat.getSelectedRow(),12).toString());
            KdPoli1.setText(tbObat.getValueAt(tbObat.getSelectedRow(),13).toString());
            NmPoli1.setText(tbObat.getValueAt(tbObat.getSelectedRow(),14).toString());
            JenisPelayanan1.setSelectedItem(tbObat.getValueAt(tbObat.getSelectedRow(),8).toString());
            Catatan1.setText(tbObat.getValueAt(tbObat.getSelectedRow(),10).toString());
            Valid.SetTgl(TanggalRujukKeluar,tbObat.getValueAt(tbObat.getSelectedRow(),4).toString());
            Valid.SetTgl(TanggalKunjungRujukan,tbObat.getValueAt(tbObat.getSelectedRow(),15).toString());
            NoSep.setText(tbObat.getValueAt(tbObat.getSelectedRow(),0).toString());
            NoRujukanBPJS.setText(tbObat.getValueAt(tbObat.getSelectedRow(),5).toString());
            NoRujukanSatuSehat.setText(tbObat.getValueAt(tbObat.getSelectedRow(),16).toString());
            String Status =(tbObat.getValueAt(tbObat.getSelectedRow(),22).toString());
            if(Status.equals("Aktif")){
                jLabel34.setText("Catatan");
                BtnHapus.setEnabled(true);
                BtnEdit.setEnabled(true);
                NoRujukanBPJS.setBackground(new Color(240, 253, 244));
                NoRujukanSatuSehat.setBackground(new Color(240, 253, 244));
                NoSep.setBackground(new Color(240, 253, 244));
            }else{    
                jLabel34.setText("Alasan batal");
                BtnHapus.setEnabled(false);
                BtnEdit.setEnabled(false);
                NoRujukanBPJS.setBackground(new Color(255, 247, 237));
                NoRujukanSatuSehat.setBackground(new Color(255, 247, 237));
                NoSep.setBackground(new Color(255, 247, 237));
            }
        }
    }

    
    
    public void isCek(){
        BtnHapus.setEnabled(akses.getbpjs_rujukan_keluar());
        BtnEdit.setEnabled(akses.getbpjs_rujukan_keluar());
        BtnPrint.setEnabled(akses.getbpjs_rujukan_keluar());
    }
    
    public static class HttpEntityEnclosingDeleteRequest extends HttpEntityEnclosingRequestBase {
        public HttpEntityEnclosingDeleteRequest(final URI uri) {
            super();
            setURI(uri);
        }

        @Override
        public String getMethod() {
            return "DELETE";
        }
    }

    @Test
    public void bodyWithDeleteRequest() throws Exception {
        RestTemplate restTemplate = new RestTemplate();
        SSLContext sslContext = SSLContext.getInstance("SSL");
        javax.net.ssl.TrustManager[] trustManagers= {
            new X509TrustManager() {
                public X509Certificate[] getAcceptedIssuers() {return null;}
                public void checkServerTrusted(X509Certificate[] arg0, String arg1)throws CertificateException {}
                public void checkClientTrusted(X509Certificate[] arg0, String arg1)throws CertificateException {}
            }
        };
        sslContext.init(null,trustManagers , new SecureRandom());
        SSLSocketFactory sslFactory=new SSLSocketFactory(sslContext,SSLSocketFactory.ALLOW_ALL_HOSTNAME_VERIFIER);
        Scheme scheme=new Scheme("https",443,sslFactory);
    
        HttpComponentsClientHttpRequestFactory factory=new HttpComponentsClientHttpRequestFactory(){
            @Override
            protected HttpUriRequest createHttpUriRequest(HttpMethod httpMethod, URI uri) {
                if (HttpMethod.DELETE == httpMethod) {
                    return new BPJSRujukanKeluarSatuSehat.HttpEntityEnclosingDeleteRequest(uri);
                }
                return super.createHttpUriRequest(httpMethod, uri);
            }
        };
        factory.getHttpClient().getConnectionManager().getSchemeRegistry().register(scheme);
        restTemplate.setRequestFactory(factory);
        
        try {
            URL = link+"/Rujukan/delete";	

            headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            headers.add("X-Cons-ID",koneksiDB.CONSIDAPIBPJS());
            utc=String.valueOf(api.GetUTCdatetimeAsString());
	    headers.add("X-Timestamp",utc);
	    headers.add("X-Signature",api.getHmac(utc));
            headers.add("user_key",koneksiDB.USERKEYAPIBPJS());
            requestJson ="{" +
                            "\"request\": {" +
                                "\"t_rujukan\": {" +
                                    "\"noRujukan\": \""+tbObat.getValueAt(tbObat.getSelectedRow(),5).toString()+"\"," +
                                    "\"user\": \""+user+"\"" +
                                "}" +
                            "}" +
                         "}";            
            root = mapper.readTree(restTemplate.exchange(URL, HttpMethod.DELETE,new HttpEntity<String>(requestJson,headers), String.class).getBody());
            nameNode = root.path("metaData");
            System.out.println("code : "+nameNode.path("code").asText());
            System.out.println("message : "+nameNode.path("message").asText());
            if(nameNode.path("code").asText().equals("200")){
                Sequel.meghapus("bridging_rujukan_bpjs","no_rujukan",tbObat.getValueAt(tbObat.getSelectedRow(),5).toString());
                Sequel.meghapus("rujuk","no_rujuk",tbObat.getValueAt(tbObat.getSelectedRow(),5).toString());
                tampil();
                emptTeks();
            }else{
                JOptionPane.showMessageDialog(null,nameNode.path("message").asText());
            }
        } catch (Exception e) {            
        }
    }
    
    
    private void doHapusRujukan() {
        // Cari rujukan terakhir untuk no_sep ini
        if (tAlasan.getText().trim().equals("")) {
            ToastMessage.showToast(
                    null,
                    "ISI DULU ALASAN BATAL RUJUKAN PASIEN !!!!",
                    ToastMessage.WARNING,
                    0
            );

            tAlasan.requestFocusInWindow();
            return;
        }
        String noRujukan = NoRujukanBPJS.getText().trim();
         String noRujukanSatuSehat = NoRujukanSatuSehat.getText().trim();

        if (noRujukan == null || noRujukan.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "Tidak ada rujukan tersimpan untuk SEP " + NoSep.getText().trim(),
                    "Info", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        String pasien =tbObat.getValueAt(tbObat.getSelectedRow(),3).toString();
        String tgl =tbObat.getValueAt(tbObat.getSelectedRow(),4).toString();
        String pesanhapus =
        "<html>" +
        "<div style='width:500px;padding:12px;font-family:Segoe UI,Arial,sans-serif;'>" +

        "<div style='text-align:center;'>" +
        "<h2 style='color:#0d6efd;margin-bottom:5px;'>🩺 Konfirmasi Hapus Data Rujukan BPJS SATUSEHAT</h2>" +
        "<p style='color:#666666;margin-top:0;'>Silakan periksa kembali data sebelum dihapus.</p>" +
        "</div>" +

        "<hr style='border:1px solid #0d6efd;'/>" +

        "<table style='width:100%;border-collapse:collapse;margin-top:10px;'>" +

        "<tr style='background:#f8f9fa;'>" +
        "<td style='padding:8px;font-weight:bold;width:35%;'>👤 Nama Pasien</td>" +
        "<td style='padding:8px;'>" + pasien + "</td>" +
        "</tr>" +

        "<tr>" +
        "<td style='padding:8px;font-weight:bold;'>🆔 No. Rujukan BPJS</td>" +
        "<td style='padding:8px;'>" + NoRujukanBPJS.getText() + "</td>" +
        "</tr>" +

        "<tr style='background:#f8f9fa;'>" +
        "<td style='padding:8px;font-weight:bold;'>🆔️ No. Rujukan Satu Sehat</td>" +
        "<td style='padding:8px;'>" +NoRujukanSatuSehat.getText() + "</td>" +
        "</tr>" +

        "<tr>" +
        "<td style='padding:8px;font-weight:bold;'>📋 No. SEP</td>" +
        "<td style='padding:8px;'>" + NoSep.getText() + "</td>" +
        "</tr>" +

//        "<tr style='background:#f8f9fa;'>" +
//        "<td style='padding:8px;font-weight:bold;'>🏥 Organisasi</td>" +
//        "<td style='padding:8px;'>" + orgId + "</td>" +
//        "</tr>" +

        "<tr>" +
        "<td style='padding:8px;font-weight:bold;'>📅 Tanggal Surat</td>" +
        "<td style='padding:8px;'>" + tgl + "</td>" +
        "</tr>" +

        "</table>" +

        "<div style='margin-top:15px;padding:10px;background:#fff3cd;border:1px solid #ffe69c;border-radius:4px;'>" +
        "<b>⚠ Perhatian</b><br>" +
        "Data Rujukan yang sudah dihapus tidak bisa diaktifkan kembali. " +
        "Pastikan data no rujukan yang akan dihapus sudah sesuai." +
        "</div>" +

        "<div style='margin-top:12px;padding:10px;background:#e8f5e9;border:1px solid #c8e6c9;border-radius:4px;'>" +
        "<b>✓ Perhatikan lebih lanjut  :</b><br>" +
        "• Data Nomor Rujukan akan dihapus<br>" +
        "• Data Nomor Rujukan tidak akan bisa di cari di Faskes Tujuan Rujukan <br>" +
        "• Segera Buatkan Nomor Rujukan yang baru untuk Pasien" +
        "</div>" +

        "<p style='font-size:11px;color:#888888;margin-top:15px;text-align:center;'>" +
        "Klik <b>Yes</b> untuk melanjutkan atau <b>No</b> untuk membatalkan proses." +
        "</p>" +

        "</div>" +
        "</html>";

    int conf = JOptionPane.showConfirmDialog(
            this,
            pesanhapus,
            "Konfirmasi Rujukan BPJS SATUSEHAT",
            JOptionPane.YES_NO_OPTION,
            JOptionPane.QUESTION_MESSAGE
    );

    if (conf != JOptionPane.YES_OPTION) {
        return;
    }
        

        // Ambil data tambahan dari bridging_rujukan_satusehat
        String kdppkTujuan = "", patientInstr = "", keteranganRujuk = "",kodeFaskesSatuSehat="",idPasienSatuSehat="",kdDokterSatuSehat="",encounterRef="",serviceRequestId="";
        try (PreparedStatement ps = koneksi.prepareStatement(
                "select kode_faskes_satusehat,id_pasien_satusehat,kdppk_satusehat_tujuan,kd_dokter_satusehat,encounter_reference,patient_instruction, keterangan_rujukan ,service_request_id "
                + "from bridging_rujukan_satusehat where no_rujukan=?")) {
            ps.setString(1, noRujukan);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    kodeFaskesSatuSehat = safe(rs.getString(1));
                    idPasienSatuSehat = safe(rs.getString(2));
                    kdppkTujuan = safe(rs.getString(3));
                    kdDokterSatuSehat = safe(rs.getString(4));
                    encounterRef = safe(rs.getString(5));
                    patientInstr = safe(rs.getString(6));
                    keteranganRujuk = safe(rs.getString(7));
                    serviceRequestId = safe(rs.getString(8));
                }
            }
        } catch (Exception e) {
            System.out.println("Gagal ambil data rujukan satusehat: " + e);
        }

        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        setStatus("Menghapus rujukan...", false);
        try {
            JsonNode resp = sisrute.deleteRujukan(
                    noRujukan, user,
                    kodeFaskesSatuSehat, idPasienSatuSehat,
                    kdppkTujuan, kdDokterSatuSehat,
                    encounterRef, patientInstr, keteranganRujuk);

            if (!SisruteService.isOk(resp)) {
                JOptionPane.showMessageDialog(this,
                        "Gagal hapus: " + SisruteService.getMessage(resp),
                        "Sisrute", JOptionPane.ERROR_MESSAGE);
                setStatus("Gagal: " + SisruteService.getMessage(resp), true);
                return;
            }

            // JIka Sukses Hapus dari DB lokal
            try {

                koneksiDB.condb().setAutoCommit(false);

                // Simpan BPJS ke tabel batal
                if (!Sequel.SimpanDariSelect(
                        "bridging_rujukan_bpjs_batal",
                        "no_sep,tglRujukan,tglRencanaKunjungan,"
                        + "ppkDirujuk,nm_ppkDirujuk,jnsPelayanan,"
                        + "catatan,diagRujukan,nama_diagRujukan,"
                        + "tipeRujukan,poliRujukan,nama_poliRujukan,"
                        + "no_rujukan,user,user_batal,alasan_batal,ip_komputer",
                        "SELECT f.*,?,?,? "
                        + "FROM bridging_rujukan_bpjs f "
                        + "WHERE f.no_rujukan=?",
                        new String[]{
                            akses.getkode() + " " + akses.getnamauser(),
                            tAlasan.getText().trim(),
                            akses.getalamatip(),
                            noRujukan
                        })) {

                    throw new Exception("Gagal backup bridging_rujukan_bpjs");
                }

                // Simpan SATUSEHAT ke tabel batal
                if (!Sequel.SimpanDariSelect(
                        "bridging_rujukan_satusehat_batal",
                        "no_rujukan,no_rujukan_satusehat,service_request_id,"
                        + "kode_faskes_satusehat,id_pasien_satusehat,kdppk_satusehat_tujuan,"
                        + "nama_faskes_tujuan,kd_dokter_satusehat,encounter_reference,"
                        + "patient_instruction,keterangan_rujukan,kode_propinsi,"
                        + "nama_propinsi,kode_kabupaten,nama_kabupaten,kode_poli_rujuk,"
                        + "created_at,update_at",
                        "SELECT f.* "
                        + "FROM bridging_rujukan_satusehat f "
                        + "WHERE f.no_rujukan=?",
                        new String[]{
                            noRujukan
                        })) {

                    throw new Exception("Gagal backup bridging_rujukan_satusehat");
                }

                // Simpan Kriteria ke tabel batal
                if (!Sequel.SimpanDariSelect(
                        "bridging_kriteria_rujukan_satusehat_batal",
                        "no_rujukan,link_id,pertanyaan,"
                        + "tipe,jawaban_boolean,jawaban_text",
                        "SELECT f.* "
                        + "FROM bridging_kriteria_rujukan_satusehat f "
                        + "WHERE f.no_rujukan=?",
                        new String[]{
                            noRujukan
                        })) {

                    throw new Exception("Gagal backup bridging_kriteria_rujukan_satusehat");
                }

                // Hapus detail
                if (!Sequel.queryu2tf(
                        "delete from bridging_kriteria_rujukan_satusehat where no_rujukan=?",
                        1,
                        new String[]{noRujukan})) {

                    throw new Exception("Gagal hapus bridging_kriteria_rujukan_satusehat");
                }

                // Hapus header SATUSEHAT
                if (!Sequel.queryu2tf(
                        "delete from bridging_rujukan_satusehat where no_rujukan=?",
                        1,
                        new String[]{noRujukan})) {

                    throw new Exception("Gagal hapus bridging_rujukan_satusehat");
                }

                // Hapus BPJS
                if (!Sequel.meghapustf(
                        "bridging_rujukan_bpjs",
                        "no_rujukan",
                        noRujukan)) {

                    throw new Exception("Gagal hapus bridging_rujukan_bpjs");
                }

                koneksiDB.condb().commit();

                JOptionPane.showMessageDialog(
                        null,
                        "Pembatalan rujukan berhasil disimpan"
                );

            } catch (Exception e) {

                try {
                    koneksiDB.condb().rollback();
                } catch (Exception ex) {
                    System.out.println("Rollback gagal : " + ex);
                }

                JOptionPane.showMessageDialog(
                        null,
                        "Pembatalan rujukan gagal : " + e.getMessage()
                );

            } finally {

                try {
                    koneksiDB.condb().setAutoCommit(true);
                } catch (Exception e) {
                }

            }
            
            
             String pesanHtml = "<html>" +
                "<div style='width: 400px; padding: 10px; font-family: Arial, sans-serif;'>" +
                "<h3 style='color: #2c7da0; text-align: center;'>✅ Rujukan Berhasil Dihapus</h3>" +
                "<hr style='border: 1px solid #2c7da0;' />" +
                "<table style='width: 100%; border-collapse: collapse; margin-top: 10px;'>" +
                "  <tr style='background-color: #e9f5f9;'>" +
                "    <td style='padding: 8px; font-weight: bold; width: 40%;'>No Rujukan</td>" +
                "    <td style='padding: 8px;'>" + noRujukan + "</td>" +
                "  </tr>" +
                "  <tr>" +
                "    <td style='padding: 8px; font-weight: bold;'>No Rujukan SatuSehat</td>" +
                "    <td style='padding: 8px;'>" + noRujukanSatuSehat + "</td>" +
                "  </tr>" +
                "  <tr style='background-color: #e9f5f9;'>" +
                "    <td style='padding: 8px; font-weight: bold;'>Service Request ID</td>" +
                "    <td style='padding: 8px;'>" + serviceRequestId + "</td>" +
                "  </tr>" +
                "</table>" +
                "<p style='font-size: 12px; color: gray; margin-top: 15px;'>* Data Tersimpan di Rujukan Batal</p>" +
                "</div>" +
                "</html>";
            
            
              ToastMessage.showToast(
                null,
                pesanHtml,
                ToastMessage.SUCCESS,
                0   
                );
            

            JOptionPane.showMessageDialog(this,
                    "Rujukan " + noRujukan + " berhasil dihapus.",
                    "Sukses", JOptionPane.INFORMATION_MESSAGE);
            setStatus("Berhasil hapus rujukan " + noRujukan, false);

        } catch (Exception ex) {
            handleApiError(ex);
        } finally {
            setCursor(Cursor.getDefaultCursor());
        }
    }
   
     private String safe(String s) {
        return s == null ? "" : s.trim();
    }

    private String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", " ")
                .replace("\r", " ");
    }
    
     private void setStatus(String msg, boolean error) {
    tStatus.setLineWrap(true);
    tStatus.setWrapStyleWord(true);
    tStatus.setForeground(
            error
            ? new java.awt.Color(180, 0, 0)
            : new java.awt.Color(0, 100, 0)
    );

    tStatus.setText(
            "Status : " + safe(msg)
    );

    System.out.println(
            "[BPJSRujukanSatuSehat] " + msg
    );
}
     private void handleApiError(Exception ex) {
        System.out.println("API error: " + ex);
        ex.printStackTrace();
        String msg = ex.toString();
        if (msg.contains("UnknownHostException")) {
            JOptionPane.showMessageDialog(this,
                    "Koneksi ke server BPJS Sisrute terputus.",
                    "Koneksi", JOptionPane.ERROR_MESSAGE);
        } else {
            JOptionPane.showMessageDialog(this,
                    "Error: " + msg, "Error", JOptionPane.ERROR_MESSAGE);
        }
        setStatus("Error: " + msg, true);
    }
}
