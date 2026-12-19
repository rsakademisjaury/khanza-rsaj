/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

/*
 * DlgLhtBiaya.java
 *
 * Created on 12 Jul 10, 16:21:34
 */

package keuangan;

import fungsi.WarnaTable;
import fungsi.batasInput;
import fungsi.koneksiDB;
import fungsi.validasi;
import fungsi.akses;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.WindowEvent;
import java.awt.event.WindowListener;
import java.io.BufferedWriter;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.math.BigDecimal;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import javax.swing.SwingUtilities;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.util.JRLoader;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.view.JasperViewer;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;
import simrskhanza.DlgCariCaraBayar;
import simrskhanza.DlgCariPoli;

/**
 *
 * @author perpustakaan
 */
public final class DlgPiutangRalan extends javax.swing.JDialog {
    private final DefaultTableModel tabMode;
    private final validasi Valid=new validasi();
    private final DlgCariCaraBayar penjab=new DlgCariCaraBayar(null,false);
    private final DlgCariPoli poli=new DlgCariPoli(null,false);
    private final PiutangRalanData.Cache dataCache=new PiutangRalanData.Cache();
    private final AtomicLong loadVersion=new AtomicLong();
    private ExecutorService executor;
    private volatile boolean closed;
    private boolean loading;
    private PiutangRalanData.Filter displayedFilter;
    private String cacheUser="";
    private long cacheSession=-1;
    private final List<String> displayedIds=new ArrayList<>();
    private volatile JasperReport reportTemplate;

    /** Creates new form DlgLhtBiaya
     * @param parent
     * @param modal */
    public DlgPiutangRalan(java.awt.Frame parent, boolean modal) {
        super(parent, modal);
        initComponents();
        this.setLocation(8,1);
        setSize(885,674);

        Object[] rowRwJlDr=PiutangRalanData.COLUMNS;

        tabMode=new DefaultTableModel(null,rowRwJlDr){
              @Override public boolean isCellEditable(int rowIndex, int colIndex){return false;}
        };
        tbBangsal.setModel(tabMode);
        //tbBangsal.setDefaultRenderer(Object.class, new WarnaTable(jPanel2.getBackground(),tbBangsal.getBackground()));
        tbBangsal.setPreferredScrollableViewportSize(new Dimension(500,500));
        tbBangsal.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);

        for (int i = 0; i < tabMode.getColumnCount(); i++) {
            TableColumn column = tbBangsal.getColumnModel().getColumn(i);
            if(i==0){
                column.setPreferredWidth(85);
            }else if(i==1){
                column.setPreferredWidth(115);
            }else if(i==2){
                column.setPreferredWidth(145);
            }else if(i==3){
                column.setPreferredWidth(65);
            }else if(i==4){
                column.setPreferredWidth(180);
            }else if(i==5){
                column.setPreferredWidth(90);
            }else if(i==20){
                column.setPreferredWidth(170);
            }else{
                column.setPreferredWidth(100);
            }
        }
        tbBangsal.setDefaultRenderer(Object.class, new WarnaTable() {
            @Override public java.awt.Component getTableCellRendererComponent(JTable table,
                    Object value, boolean selected, boolean focus, int row, int column) {
                java.awt.Component cell=super.getTableCellRendererComponent(table,value,selected,focus,row,column);
                int modelColumn=table.convertColumnIndexToModel(column);
                setHorizontalAlignment(PiutangRalanData.isMoney(modelColumn)
                    ? javax.swing.SwingConstants.RIGHT : javax.swing.SwingConstants.LEFT);
                return cell;
            }
        });
        BtnCari1.setToolTipText("Cari (cache 60 detik); Shift+klik untuk segarkan dari database");
        BtnAll.setToolTipText("Reset filter dan segarkan dari database");
        StatusLunas.addActionListener(e -> tampil());
        R1.addActionListener(e -> tampil());
        R2.addActionListener(e -> tampil());

        TKd.setDocument(new batasInput((byte)20).getKata(TKd));
        
        penjab.addWindowListener(new WindowListener() {
            @Override
            public void windowOpened(WindowEvent e) {}
            @Override
            public void windowClosing(WindowEvent e) {}
            @Override
            public void windowClosed(WindowEvent e) {
                if(penjab.getTable().getSelectedRow()!= -1){
                    kdpenjab.setText(penjab.getTable().getValueAt(penjab.getTable().getSelectedRow(),1).toString());
                    nmpenjab.setText(penjab.getTable().getValueAt(penjab.getTable().getSelectedRow(),2).toString());
                    tampil();
                }      
                kdpenjab.requestFocus();
            }
            @Override
            public void windowIconified(WindowEvent e) {}
            @Override
            public void windowDeiconified(WindowEvent e) {}
            @Override
            public void windowActivated(WindowEvent e) {penjab.emptTeks();}
            @Override
            public void windowDeactivated(WindowEvent e) {}
        });
        
        penjab.getTable().addKeyListener(new KeyListener() {
            @Override
            public void keyTyped(KeyEvent e) {}
            @Override
            public void keyPressed(KeyEvent e) {
                if(e.getKeyCode()==KeyEvent.VK_SPACE){
                    penjab.dispose();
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
                    KdPoli.setText(poli.getTable().getValueAt(poli.getTable().getSelectedRow(),0).toString());
                    NmPoli.setText(poli.getTable().getValueAt(poli.getTable().getSelectedRow(),1).toString());
                    tampil();
                }      
                BtnPoli.requestFocus();
            }
            @Override
            public void windowIconified(WindowEvent e) {}
            @Override
            public void windowDeiconified(WindowEvent e) {}
            @Override
            public void windowActivated(WindowEvent e) {poli.emptTeks();}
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
        
    }    
    
     

    /** This method is called from within the constructor to
     * initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is
     * always regenerated by the Form Editor.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        TKd = new widget.TextBox();
        jPopupMenu1 = new javax.swing.JPopupMenu();
        MnBilling = new javax.swing.JMenuItem();
        kdpenjab = new widget.TextBox();
        KdPoli = new widget.TextBox();
        buttonGroup = new javax.swing.ButtonGroup();
        internalFrame1 = new widget.InternalFrame();
        Scroll = new widget.ScrollPane();
        tbBangsal = new widget.Table();
        panelGlass5 = new widget.panelisi();
        R1 = new widget.RadioButton();
        R2 = new widget.RadioButton();
        Tgl1 = new widget.Tanggal();
        label18 = new widget.Label();
        Tgl2 = new widget.Tanggal();
        BtnCari1 = new widget.Button();
        BtnAll = new widget.Button();
        label10 = new widget.Label();
        LCount2 = new widget.Label();
        jLabel10 = new javax.swing.JLabel();
        LCount = new javax.swing.JLabel();
        BtnPrint = new widget.Button();
        BtnKeluar = new widget.Button();
        panelisi4 = new widget.panelisi();
        label19 = new widget.Label();
        StatusLunas = new widget.ComboBox();
        label17 = new widget.Label();
        nmpenjab = new widget.TextBox();
        BtnSeek2 = new widget.Button();
        label20 = new widget.Label();
        NmPoli = new widget.TextBox();
        BtnPoli = new widget.Button();

        TKd.setForeground(new java.awt.Color(255, 255, 255));
        TKd.setName("TKd"); // NOI18N

        jPopupMenu1.setName("jPopupMenu1"); // NOI18N

        MnBilling.setBackground(new java.awt.Color(255, 255, 254));
        MnBilling.setFont(new java.awt.Font("Tahoma", 0, 11)); // NOI18N
        MnBilling.setForeground(new java.awt.Color(50, 50, 50));
        MnBilling.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/category.png"))); // NOI18N
        MnBilling.setText("Billing/Pembayaran Pasien");
        MnBilling.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        MnBilling.setHorizontalTextPosition(javax.swing.SwingConstants.RIGHT);
        MnBilling.setName("MnBilling"); // NOI18N
        MnBilling.setPreferredSize(new java.awt.Dimension(250, 28));
        MnBilling.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                MnBillingActionPerformed(evt);
            }
        });
        jPopupMenu1.add(MnBilling);

        kdpenjab.setName("kdpenjab"); // NOI18N
        kdpenjab.setPreferredSize(new java.awt.Dimension(60, 23));
        kdpenjab.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                kdpenjabKeyPressed(evt);
            }
        });

        KdPoli.setEditable(false);
        KdPoli.setName("KdPoli"); // NOI18N
        KdPoli.setPreferredSize(new java.awt.Dimension(60, 23));

        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        setUndecorated(true);
        setResizable(false);
        addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowOpened(java.awt.event.WindowEvent evt) {
                formWindowOpened(evt);
            }
        });

        internalFrame1.setBorder(javax.swing.BorderFactory.createTitledBorder(javax.swing.BorderFactory.createLineBorder(new java.awt.Color(240, 245, 235)), "::[ Data Piutang Pasien Ralan ]::", javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION, javax.swing.border.TitledBorder.DEFAULT_POSITION, new java.awt.Font("Tahoma", 0, 11), new java.awt.Color(50, 50, 50))); // NOI18N
        internalFrame1.setName("internalFrame1"); // NOI18N
        internalFrame1.setLayout(new java.awt.BorderLayout(1, 1));

        Scroll.setName("Scroll"); // NOI18N
        Scroll.setOpaque(true);

        tbBangsal.setComponentPopupMenu(jPopupMenu1);
        tbBangsal.setName("tbBangsal"); // NOI18N
        tbBangsal.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                tbBangsalMouseClicked(evt);
            }
        });
        tbBangsal.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                tbBangsalKeyPressed(evt);
            }
        });
        Scroll.setViewportView(tbBangsal);

        internalFrame1.add(Scroll, java.awt.BorderLayout.CENTER);

        panelGlass5.setName("panelGlass5"); // NOI18N
        panelGlass5.setPreferredSize(new java.awt.Dimension(55, 55));
        panelGlass5.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 5, 9));

        R1.setBorder(javax.swing.BorderFactory.createLineBorder(java.awt.Color.pink));
        buttonGroup.add(R1);
        R1.setSelected(true);
        R1.setText("Tgl. Reg.");
        R1.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        R1.setHorizontalTextPosition(javax.swing.SwingConstants.RIGHT);
        R1.setName("R1"); // NOI18N
        R1.setPreferredSize(new java.awt.Dimension(80, 23));
        panelGlass5.add(R1);

        R2.setBorder(javax.swing.BorderFactory.createLineBorder(java.awt.Color.pink));
        buttonGroup.add(R2);
        R2.setText("Tgl. Bayar");
        R2.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        R2.setHorizontalTextPosition(javax.swing.SwingConstants.RIGHT);
        R2.setName("R2"); // NOI18N
        R2.setPreferredSize(new java.awt.Dimension(85, 23));
        panelGlass5.add(R2);

        Tgl1.setDisplayFormat("dd-MM-yyyy");
        Tgl1.setName("Tgl1"); // NOI18N
        Tgl1.setPreferredSize(new java.awt.Dimension(90, 23));
        panelGlass5.add(Tgl1);

        label18.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        label18.setText("s.d.");
        label18.setName("label18"); // NOI18N
        label18.setPreferredSize(new java.awt.Dimension(25, 23));
        panelGlass5.add(label18);

        Tgl2.setDisplayFormat("dd-MM-yyyy");
        Tgl2.setName("Tgl2"); // NOI18N
        Tgl2.setPreferredSize(new java.awt.Dimension(90, 23));
        panelGlass5.add(Tgl2);

        BtnCari1.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/accept.png"))); // NOI18N
        BtnCari1.setMnemonic('2');
        BtnCari1.setToolTipText("Alt+2");
        BtnCari1.setName("BtnCari1"); // NOI18N
        BtnCari1.setPreferredSize(new java.awt.Dimension(28, 23));
        BtnCari1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnCari1ActionPerformed(evt);
            }
        });
        BtnCari1.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                BtnCari1KeyPressed(evt);
            }
        });
        panelGlass5.add(BtnCari1);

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
        panelGlass5.add(BtnAll);

        label10.setText("Record :");
        label10.setName("label10"); // NOI18N
        label10.setPreferredSize(new java.awt.Dimension(50, 23));
        panelGlass5.add(label10);

        LCount2.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        LCount2.setText("0");
        LCount2.setName("LCount2"); // NOI18N
        LCount2.setPreferredSize(new java.awt.Dimension(40, 23));
        panelGlass5.add(LCount2);

        jLabel10.setFont(new java.awt.Font("Tahoma", 0, 11)); // NOI18N
        jLabel10.setForeground(new java.awt.Color(50, 50, 50));
        jLabel10.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
        jLabel10.setText("Piutang :");
        jLabel10.setName("jLabel10"); // NOI18N
        jLabel10.setPreferredSize(new java.awt.Dimension(50, 23));
        panelGlass5.add(jLabel10);

        LCount.setFont(new java.awt.Font("Tahoma", 0, 12)); // NOI18N
        LCount.setForeground(new java.awt.Color(50, 50, 50));
        LCount.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        LCount.setText("0");
        LCount.setName("LCount"); // NOI18N
        LCount.setPreferredSize(new java.awt.Dimension(115, 23));
        panelGlass5.add(LCount);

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
        panelGlass5.add(BtnPrint);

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
        panelGlass5.add(BtnKeluar);

        internalFrame1.add(panelGlass5, java.awt.BorderLayout.PAGE_END);

        panelisi4.setName("panelisi4"); // NOI18N
        panelisi4.setPreferredSize(new java.awt.Dimension(100, 44));
        panelisi4.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 5, 9));

        label19.setText("Status :");
        label19.setName("label19"); // NOI18N
        label19.setPreferredSize(new java.awt.Dimension(47, 23));
        panelisi4.add(label19);

        StatusLunas.setModel(new javax.swing.DefaultComboBoxModel(new String[] { "Semua", "Sudah Lunas", "Belum Lunas" }));
        StatusLunas.setName("StatusLunas"); // NOI18N
        StatusLunas.setPreferredSize(new java.awt.Dimension(119, 23));
        panelisi4.add(StatusLunas);

        label17.setText("Jenis Bayar :");
        label17.setName("label17"); // NOI18N
        label17.setPreferredSize(new java.awt.Dimension(90, 23));
        panelisi4.add(label17);

        nmpenjab.setEditable(false);
        nmpenjab.setName("nmpenjab"); // NOI18N
        nmpenjab.setPreferredSize(new java.awt.Dimension(195, 23));
        panelisi4.add(nmpenjab);

        BtnSeek2.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/190.png"))); // NOI18N
        BtnSeek2.setMnemonic('3');
        BtnSeek2.setToolTipText("Alt+3");
        BtnSeek2.setName("BtnSeek2"); // NOI18N
        BtnSeek2.setPreferredSize(new java.awt.Dimension(28, 23));
        BtnSeek2.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnSeek2ActionPerformed(evt);
            }
        });
        BtnSeek2.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent evt) {
                BtnSeek2KeyPressed(evt);
            }
        });
        panelisi4.add(BtnSeek2);

        label20.setText("Unit/Poli :");
        label20.setName("label20"); // NOI18N
        label20.setPreferredSize(new java.awt.Dimension(85, 23));
        panelisi4.add(label20);

        NmPoli.setEditable(false);
        NmPoli.setName("NmPoli"); // NOI18N
        NmPoli.setPreferredSize(new java.awt.Dimension(195, 23));
        panelisi4.add(NmPoli);

        BtnPoli.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/190.png"))); // NOI18N
        BtnPoli.setMnemonic('3');
        BtnPoli.setToolTipText("Alt+3");
        BtnPoli.setName("BtnPoli"); // NOI18N
        BtnPoli.setPreferredSize(new java.awt.Dimension(28, 23));
        BtnPoli.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                BtnPoliActionPerformed(evt);
            }
        });
        panelisi4.add(BtnPoli);

        internalFrame1.add(panelisi4, java.awt.BorderLayout.PAGE_START);

        getContentPane().add(internalFrame1, java.awt.BorderLayout.CENTER);

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void BtnPrintActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnPrintActionPerformed
        if(loading || tabMode.getRowCount()==0 || displayedFilter==null) return;
        String choice=(String)JOptionPane.showInputDialog(this,"Silahkan pilih laporan..!","Pilihan Cetak",
            JOptionPane.QUESTION_MESSAGE,null,
            new Object[]{"Laporan 1 (HTML)","Laporan 2 (WPS)","Laporan 3 (CSV)","Laporan 4 (Jasper)"},
            "Laporan 1 (HTML)");
        if(choice==null) return;
        List<Object[]> rows=new ArrayList<>();
        for(int r=0;r<tabMode.getRowCount();r++) {
            Object[] cells=new Object[tabMode.getColumnCount()];
            for(int c=0;c<cells.length;c++) cells[c]=tabMode.getValueAt(r,c);
            rows.add(cells);
        }
        PiutangRalanData.Filter reportFilter=displayedFilter;
        Map<String,Object> parameters=new HashMap<>();
        parameters.put("namars",akses.getnamars()); parameters.put("alamatrs",akses.getalamatrs());
        parameters.put("kotars",akses.getkabupatenrs()); parameters.put("propinsirs",akses.getpropinsirs());
        parameters.put("kontakrs",akses.getkontakrs()); parameters.put("emailrs",akses.getemailrs());
        parameters.put("periode",(reportFilter.paymentDate ? "Tanggal bayar terakhir" : "Tanggal registrasi")
            +" "+reportFilter.from+" s.d. "+reportFilter.to);
        parameters.put("filter", "Jenis bayar: "+(reportFilter.payer.isEmpty()?"Semua":reportFilter.payer)
            +" | Poli: "+(reportFilter.clinic.isEmpty()?"Semua":reportFilter.clinic)
            +" | Status: "+(reportFilter.status==0?"Semua":reportFilter.status==1?"Sudah Lunas":"Belum Lunas"));
        long version=loadVersion.incrementAndGet();
        setLoading(true);
        runBackground(() -> {
            try {
                if(!current(version,reportFilter)) return;
                if(choice.equals("Laporan 4 (Jasper)")) {
                    List<Map<String,?>> records=new ArrayList<>();
                    for(Object[] cells:rows) {
                        Map<String,Object> record=new HashMap<>();
                        for(int c=0;c<cells.length;c++) record.put("temp"+(c+1),String.valueOf(cells[c]));
                        records.add(record);
                    }
                    // Logo memakai koneksi khusus, bukan koneksi transaksi bersama.
                    try(java.sql.Connection db=koneksiDB.condbTransaksi();
                            java.sql.PreparedStatement ps=db.prepareStatement("SELECT logo FROM setting")) {
                        ps.setQueryTimeout(30);
                        try(java.sql.ResultSet rs=ps.executeQuery()) {
                            if(rs.next()) {
                                byte[] logo=rs.getBytes(1);
                                if(logo!=null) parameters.put("logo",new java.io.ByteArrayInputStream(logo));
                            }
                        }
                    }
                    JasperPrint print;
                    try(java.io.InputStream logo=(java.io.InputStream)parameters.get("logo")) {
                        print=JasperFillManager.fillReport(
                            reportTemplate(),
                            parameters,new JRMapCollectionDataSource(records));
                    }
                    SwingUtilities.invokeLater(() -> {
                        if(!current(version,reportFilter)) return;
                        JasperViewer viewer=new JasperViewer(print,false);
                        viewer.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
                        viewer.setTitle("Rekap Piutang Pasien Ralan");
                        viewer.setSize(Math.max(800,getWidth()),Math.max(500,getHeight()));
                        viewer.setLocationRelativeTo(this); viewer.setVisible(true);
                    });
                } else {
                    File file;
                    if(choice.equals("Laporan 3 (CSV)")) {
                        file=new File("PiutangRalan.csv");
                        try(BufferedWriter writer=new BufferedWriter(new java.io.OutputStreamWriter(
                                new java.io.FileOutputStream(file),java.nio.charset.StandardCharsets.UTF_8))) {
                            writer.write('\ufeff');
                            writeCsv(writer,PiutangRalanData.COLUMNS);
                            for(Object[] cells:rows) writeCsv(writer,cells);
                        }
                    } else {
                        file=new File(choice.equals("Laporan 2 (WPS)") ? "PiutangRalanWPS.html" : "PiutangRalan.html");
                        try(BufferedWriter writer=new BufferedWriter(new java.io.OutputStreamWriter(
                                new java.io.FileOutputStream(file),java.nio.charset.StandardCharsets.UTF_8))) {
                            writer.write("<html><head><meta charset='UTF-8'><style>body{font:11px Tahoma}"
                                +"table{border-collapse:collapse;width:100%}td,th{border:1px solid #bccbd7;padding:5px}"
                                +"th{background:#e8f1f8}.money{text-align:right;white-space:nowrap}</style></head><body><center>");
                            writer.write(escapeHtml(parameters.get("namars"))+"<br>"+escapeHtml(parameters.get("alamatrs"))
                                +"<br><b>REKAP PIUTANG PASIEN RAWAT JALAN</b><br>"+escapeHtml(parameters.get("periode"))
                                +"<br>"+escapeHtml(parameters.get("filter"))+"</center><br><table><tr>");
                            for(String column:PiutangRalanData.COLUMNS) writer.write("<th>"+escapeHtml(column)+"</th>");
                            writer.write("</tr>");
                            for(Object[] cells:rows) {
                                writer.write("<tr>");
                                for(int c=0;c<cells.length;c++) writer.write("<td"+(PiutangRalanData.isMoney(c)?" class='money'":"")
                                    +">"+escapeHtml(cells[c])+"</td>");
                                writer.write("</tr>");
                            }
                            writer.write("</table></body></html>");
                        }
                    }
                    if(current(version,reportFilter)) Desktop.getDesktop().browse(file.toURI());
                }
            } catch(Exception ex) {
                reportFailure(version,"Cetak",ex);
            } finally {
                SwingUtilities.invokeLater(() -> { if(version==loadVersion.get() && !closed) setLoading(false); });
            }
        });
    }//GEN-LAST:event_BtnPrintActionPerformed

    private static String escapeHtml(Object value) {
        return (value==null?"":value.toString()).replace("&","&amp;").replace("<","&lt;")
            .replace(">","&gt;").replace("\"","&quot;");
    }

    private synchronized JasperReport reportTemplate() throws Exception {
        JasperReport result=reportTemplate;
        if(result==null) {
            File compiled=new File("report/rptRPiutangRalanO2.jasper");
            if(compiled.isFile()) result=(JasperReport)JRLoader.loadObjectFromFile(compiled.getPath());
            else {
                try(java.io.InputStream input=new java.io.FileInputStream("report/rptRPiutangRalanO2.jrxml")) {
                    result=JasperCompileManager.compileReport(input);
                }
            }
            if(!closed) reportTemplate=result;
        }
        return result;
    }

    private static void writeCsv(BufferedWriter writer,Object[] cells) throws java.io.IOException {
        for(int c=0;c<cells.length;c++) {
            if(c>0) writer.write(';');
            writer.write('"');
            String value=cells[c]==null?"":cells[c].toString();
            if(!PiutangRalanData.isMoney(c) && value.matches("^[=+@-].*")) value="'"+value;
            writer.write(value.replace("\"","\"\"")); writer.write('"');
        }
        writer.write("\r\n");
    }

    private void BtnPrintKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnPrintKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            BtnPrintActionPerformed(null);
        }else{
            Valid.pindah(evt, Tgl2,BtnKeluar);
        }
}//GEN-LAST:event_BtnPrintKeyPressed

    private void BtnKeluarActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnKeluarActionPerformed
        dispose();
}//GEN-LAST:event_BtnKeluarActionPerformed

    private void BtnKeluarKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnKeluarKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            dispose();
        }else{Valid.pindah(evt,BtnKeluar,TKd);}
}//GEN-LAST:event_BtnKeluarKeyPressed

    private void tbBangsalMouseClicked(java.awt.event.MouseEvent evt) {//GEN-FIRST:event_tbBangsalMouseClicked
        if(tabMode.getRowCount()!=0){
            try {
                getData();
            } catch (java.lang.NullPointerException e) {
            }
        }
}//GEN-LAST:event_tbBangsalMouseClicked

    private void tbBangsalKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_tbBangsalKeyPressed
        if(tabMode.getRowCount()!=0){
            if((evt.getKeyCode()==KeyEvent.VK_ENTER)||(evt.getKeyCode()==KeyEvent.VK_UP)||(evt.getKeyCode()==KeyEvent.VK_DOWN)){
                try {
                    getData();
                } catch (java.lang.NullPointerException e) {
                }
            }
        }
}//GEN-LAST:event_tbBangsalKeyPressed

private void BtnCari1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnCari1ActionPerformed
        boolean force=evt!=null && (evt.getModifiers() & java.awt.event.ActionEvent.SHIFT_MASK)!=0;
        tampil(force);
}//GEN-LAST:event_BtnCari1ActionPerformed

private void BtnCari1KeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnCari1KeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            tampil(evt.isShiftDown());
        }else{
            Valid.pindah(evt, TKd, BtnPrint);
        }
}//GEN-LAST:event_BtnCari1KeyPressed

    private void formWindowOpened(java.awt.event.WindowEvent evt) {//GEN-FIRST:event_formWindowOpened
        tampil();
    }//GEN-LAST:event_formWindowOpened

    private void kdpenjabKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_kdpenjabKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_PAGE_DOWN){
            nmpenjab.requestFocus();
        }else if(evt.getKeyCode()==KeyEvent.VK_ENTER){
            BtnAll.requestFocus();
        }else if(evt.getKeyCode()==KeyEvent.VK_PAGE_UP){
            Tgl2.requestFocus();
        }else if(evt.getKeyCode()==KeyEvent.VK_UP){
            BtnSeek2ActionPerformed(null);
        }
    }//GEN-LAST:event_kdpenjabKeyPressed

    private void BtnSeek2ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnSeek2ActionPerformed
        penjab.isCek();
        penjab.setSize(internalFrame1.getWidth()-20,internalFrame1.getHeight()-20);
        penjab.setLocationRelativeTo(internalFrame1);
        penjab.setAlwaysOnTop(false);
        penjab.setVisible(true);
    }//GEN-LAST:event_BtnSeek2ActionPerformed

    private void BtnSeek2KeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnSeek2KeyPressed
        //Valid.pindah(evt,DTPCari2,TCari);
    }//GEN-LAST:event_BtnSeek2KeyPressed

    private void BtnAllActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnAllActionPerformed
        kdpenjab.setText("");
        nmpenjab.setText("");
        KdPoli.setText("");
        NmPoli.setText("");
        StatusLunas.setSelectedIndex(0);
        tampil(true);
    }//GEN-LAST:event_BtnAllActionPerformed

    private void BtnAllKeyPressed(java.awt.event.KeyEvent evt) {//GEN-FIRST:event_BtnAllKeyPressed
        if(evt.getKeyCode()==KeyEvent.VK_SPACE){
            BtnAllActionPerformed(null);
        }else{
            Valid.pindah(evt, kdpenjab, BtnPrint);
        }
    }//GEN-LAST:event_BtnAllKeyPressed

    private void MnBillingActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_MnBillingActionPerformed
        int row=tbBangsal.getSelectedRow();
        if(loading || row<0 || row>=displayedIds.size()) {
            JOptionPane.showMessageDialog(this,"Silahkan pilih baris pasien terlebih dahulu.");
            return;
        }
        dataCache.clear();
        DlgBilingRalan billing=new DlgBilingRalan(null,false);
        billing.TNoRw.setText(displayedIds.get(row));
        billing.isCek(); billing.isRawat(); billing.setPiutang();
        billing.addWindowListener(new BillingRefreshListener(this));
        billing.setSize(internalFrame1.getWidth()-20,internalFrame1.getHeight()-20);
        billing.setLocationRelativeTo(internalFrame1); billing.setVisible(true);
    }//GEN-LAST:event_MnBillingActionPerformed

    private void BtnPoliActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_BtnPoliActionPerformed
        poli.isCek();
        poli.setSize(internalFrame1.getWidth()-20,internalFrame1.getHeight()-20);
        poli.setLocationRelativeTo(internalFrame1);
        poli.setAlwaysOnTop(false);
        poli.setVisible(true);
    }//GEN-LAST:event_BtnPoliActionPerformed

    /**
    * @param args the command line arguments
    */
    public static void main(String args[]) {
        java.awt.EventQueue.invokeLater(() -> {
            DlgPiutangRalan dialog = new DlgPiutangRalan(new javax.swing.JFrame(), true);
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
    private widget.Button BtnCari1;
    private widget.Button BtnKeluar;
    private widget.Button BtnPoli;
    private widget.Button BtnPrint;
    private widget.Button BtnSeek2;
    private widget.TextBox KdPoli;
    private javax.swing.JLabel LCount;
    private widget.Label LCount2;
    private javax.swing.JMenuItem MnBilling;
    private widget.TextBox NmPoli;
    private widget.RadioButton R1;
    private widget.RadioButton R2;
    private widget.ScrollPane Scroll;
    private widget.ComboBox StatusLunas;
    private widget.TextBox TKd;
    private widget.Tanggal Tgl1;
    private widget.Tanggal Tgl2;
    private javax.swing.ButtonGroup buttonGroup;
    private widget.InternalFrame internalFrame1;
    private javax.swing.JLabel jLabel10;
    private javax.swing.JPopupMenu jPopupMenu1;
    private widget.TextBox kdpenjab;
    private widget.Label label10;
    private widget.Label label17;
    private widget.Label label18;
    private widget.Label label19;
    private widget.Label label20;
    private widget.TextBox nmpenjab;
    private widget.panelisi panelGlass5;
    private widget.panelisi panelisi4;
    private widget.Table tbBangsal;
    // End of variables declaration//GEN-END:variables

    /** Capture filter di EDT; query sinkron/serial dijalankan oleh runBackground. */
    public void tampil() { tampil(false); }

    private void tampil(boolean force) {
        if(!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> tampil(force)); return;
        }
        if(closed) return;
        PiutangRalanData.Filter filter=new PiutangRalanData.Filter(
            Valid.SetTgl(Tgl1.getSelectedItem()+""),Valid.SetTgl(Tgl2.getSelectedItem()+""),
            kdpenjab.getText().trim(),KdPoli.getText().trim(),R2.isSelected(),
            StatusLunas.getSelectedIndex(),akses.getkode(),koneksiDB.versiSesiDatabase());
        if(!cacheUser.equals(filter.user) || cacheSession!=filter.session) {
            dataCache.clear(); cacheUser=filter.user; cacheSession=filter.session;
        }
        if(filter.from.compareTo(filter.to)>0) {
            JOptionPane.showMessageDialog(this,"Tanggal awal harus sebelum atau sama dengan tanggal akhir."); return;
        }
        long version=loadVersion.incrementAndGet();
        if(force) dataCache.clear();
        setLoading(true);
        runBackground(() -> loadData(filter,version));
    }

    private synchronized void loadData(PiutangRalanData.Filter filter,long version) {
        if(!current(version,filter)) {
            SwingUtilities.invokeLater(() -> invalidateView(version)); return;
        }
        long start=System.nanoTime();
        try {
            PiutangRalanData.Snapshot data=dataCache.get(filter);
            boolean cached=data!=null;
            if(data==null) {
                try(java.sql.Connection db=koneksiDB.condbTransaksi()) {
                    db.setReadOnly(true);
                    db.setTransactionIsolation(java.sql.Connection.TRANSACTION_REPEATABLE_READ);
                    db.setAutoCommit(false);
                    try { data=PiutangRalanData.load(db,filter); db.commit(); }
                    catch(Exception ex) { try { db.rollback(); } catch(Exception ignored) {} throw ex; }
                }
                if(current(version,filter)) dataCache.put(filter,data);
            }
            PiutangRalanData.Snapshot result=data;
            SwingUtilities.invokeLater(() -> {
                if(!current(version,filter)) {
                    invalidateView(version);
                    return;
                }
                java.util.Vector<java.util.Vector<Object>> values=new java.util.Vector<>();
                displayedIds.clear();
                for(PiutangRalanData.Row row:result.rows) {
                    values.add(formatRow(row)); displayedIds.add(row.noRawat);
                }
                if(!result.rows.isEmpty()) values.add(formatRow(result.totals));
                // Satu notifikasi data; TableColumn dan preferensi lebar tidak dibuat ulang.
                tabMode.getDataVector().clear();
                tabMode.getDataVector().addAll(values);
                tabMode.fireTableDataChanged();
                displayedFilter=filter; TKd.setText("");
                LCount2.setText(String.valueOf(result.rows.size()));
                LCount.setText(Valid.SetAngka(result.totals.money(15).doubleValue()));
                setLoading(false);
                System.out.println("[Piutang Ralan] "+(cached?"cache":"database")+"; "+result.rows.size()
                    +" pasien; query="+(cached?0:result.queries)+"; "+((System.nanoTime()-start)/1_000_000)+" ms");
            });
        } catch(Exception ex) {
            reportFailure(version,"Muat data",ex);
            SwingUtilities.invokeLater(() -> {
                if(version==loadVersion.get() && !closed) {
                    tabMode.setRowCount(0); displayedIds.clear(); displayedFilter=null;
                    LCount.setText("0"); LCount2.setText("0"); setLoading(false);
                }
            });
        }
    }

    private java.util.Vector<Object> formatRow(PiutangRalanData.Row row) {
        java.util.Vector<Object> cells=new java.util.Vector<>();
        for(Object value:row.cells) cells.add(value instanceof BigDecimal
            ? Valid.SetAngka(((BigDecimal)value).doubleValue()) : value);
        return cells;
    }

    private void invalidateView(long version) {
        if(version==loadVersion.get() && !closed) {
            dataCache.clear(); tabMode.setRowCount(0); displayedIds.clear(); displayedFilter=null;
            LCount.setText("0"); LCount2.setText("0"); setLoading(false);
        }
    }

    private boolean current(long version,PiutangRalanData.Filter filter) {
        return !closed && version==loadVersion.get() && !koneksiDB.sesiDatabaseTerkunci()
            && filter.session==koneksiDB.versiSesiDatabase() && filter.user.equals(akses.getkode());
    }

    private void setLoading(boolean value) {
        loading=value;
        BtnPrint.setEnabled(!value && displayedFilter!=null);
        MnBilling.setEnabled(!value);
        setCursor(Cursor.getPredefinedCursor(value?Cursor.WAIT_CURSOR:Cursor.DEFAULT_CURSOR));
    }

    private void reportFailure(long version,String action,Exception ex) {
        System.out.println("[Piutang Ralan] "+action+": "+ex.getClass().getSimpleName());
        SwingUtilities.invokeLater(() -> {
            if(!closed && version==loadVersion.get())
                JOptionPane.showMessageDialog(this,action+" gagal: "+ex.getMessage(),
                    "Piutang Pasien Ralan",JOptionPane.ERROR_MESSAGE);
        });
    }

    private void runBackground(Runnable task) {
        if(closed) return;
        if(executor==null || executor.isShutdown()) {
            executor=new ThreadPoolExecutor(1,1,30,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(1),
                runnable -> { Thread thread=new Thread(runnable,"piutang-ralan"); thread.setDaemon(true); return thread; },
                new ThreadPoolExecutor.DiscardOldestPolicy());
            ((ThreadPoolExecutor)executor).allowCoreThreadTimeOut(true);
        }
        // Satu permintaan tertunda saja; hasil filter lama tidak boleh menimpa filter terbaru.
        ((ThreadPoolExecutor)executor).getQueue().clear();
        executor.execute(task);
    }

    /** Billing dapat tetap dibuka tanpa menahan dialog laporan yang sudah ditutup. */
    private static final class BillingRefreshListener extends java.awt.event.WindowAdapter {
        private final java.lang.ref.WeakReference<DlgPiutangRalan> owner;
        BillingRefreshListener(DlgPiutangRalan dialog) { owner=new java.lang.ref.WeakReference<>(dialog); }
        @Override public void windowClosed(WindowEvent event) {
            DlgPiutangRalan dialog=owner.get();
            if(dialog!=null) {
                dialog.dataCache.clear();
                if(!dialog.closed && dialog.isShowing()) dialog.tampil(true);
            }
            owner.clear();
        }
    }

    @Override public void dispose() {
        closed=true; loadVersion.incrementAndGet(); dataCache.clear();
        if(executor!=null) { executor.shutdownNow(); executor=null; }
        reportTemplate=null;
        displayedIds.clear(); displayedFilter=null; tabMode.setRowCount(0);
        penjab.dispose(); poli.dispose(); super.dispose();
    }

    @Override public void setVisible(boolean value) {
        if(value && closed) { closed=false; SwingUtilities.invokeLater(() -> tampil(true)); }
        super.setVisible(value);
    }

    private void getData() {
        int row=tbBangsal.getSelectedRow();
        if(row!= -1){
            TKd.setText(tabMode.getValueAt(row,1).toString());
        }
    }

}
