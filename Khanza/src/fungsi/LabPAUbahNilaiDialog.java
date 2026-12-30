package fungsi;

import java.awt.*;
import java.awt.event.*;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicTextAreaUI;
import javax.swing.text.View;

/** Dialog nilai hasil PA, mengikuti kelompok kunjungan/tanggal/jam pada alur PK. */
public final class LabPAUbahNilaiDialog extends JDialog {
    private static final long serialVersionUID=1L;
    private static final Color BIRU=new Color(32,102,205);
    private final Connection koneksi;
    private final LabPAUbahNilai.Data data;
    private final BooleanSupplier bolehSimpan;
    private final List<JTextArea[]> kolom=new ArrayList<>();
    private final widget.Tanggal tanggal=new widget.Tanggal();
    private final widget.ComboBox jam=pilihanWaktu(24);
    private final widget.ComboBox menit=pilihanWaktu(60);
    private final widget.ComboBox detik=pilihanWaktu(60);
    private final widget.ComboBox dokterPenanggungJawab=new widget.ComboBox();
    private final JButton simpan;
    private LabPAData.Kunci tersimpan;

    public LabPAUbahNilaiDialog(Window owner,Connection koneksi,LabPAUbahNilai.Data data,String pasien,BooleanSupplier bolehSimpan)throws SQLException{
        super(owner,"Ubah Nilai Hasil Laboratorium PA",ModalityType.APPLICATION_MODAL);
        this.koneksi=koneksi;
        this.data=data;
        this.bolehSimpan=bolehSimpan;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel root=new JPanel(new BorderLayout(0,12));
        root.setBackground(Color.WHITE);
        root.setBorder(BorderFactory.createEmptyBorder(18,20,18,20));
        setContentPane(root);
        JPanel header=new JPanel(new GridLayout(0,1,0,7));
        header.setOpaque(false);
        header.add(label("Ubah Nilai Hasil Laboratorium PA",18,true));
        header.add(label(pasien+"  •  No. Rawat "+data.kunci.noRawat,12,true));
        header.add(label("Kelompok hasil PA "+data.kunci.tanggal+" "+data.kunci.jam+"  •  "+data.hasil.size()+" pemeriksaan",12,false));
        JPanel waktu=new JPanel(new FlowLayout(FlowLayout.LEFT,8,0));
        waktu.setOpaque(false);
        tanggal.setDisplayFormat("yyyy-MM-dd");
        tanggal.setDate(java.sql.Date.valueOf(data.kunci.tanggal));
        tanggal.setEditable(false);
        tanggal.setFont(font(13,false));
        tanggal.setPreferredSize(new Dimension(145,32));
        waktu.add(label("Tanggal hasil",12,true));
        waktu.add(tanggal);
        waktu.add(label("Jam hasil",12,true));
        LocalTime awal=LocalTime.parse(data.kunci.jam);
        jam.setSelectedIndex(awal.getHour());
        menit.setSelectedIndex(awal.getMinute());
        detik.setSelectedIndex(awal.getSecond());
        for(widget.ComboBox bagian:new widget.ComboBox[]{jam,menit,detik}){
            bagian.setPreferredSize(new Dimension(70,32));
            waktu.add(bagian);
        }
        header.add(waktu);
        JPanel penanggungJawab=new JPanel(new BorderLayout(8,0));
        penanggungJawab.setOpaque(false);
        penanggungJawab.add(label("Dokter Penanggung Jawab",12,true),BorderLayout.WEST);
        dokterPenanggungJawab.setFont(font(13,false));
        dokterPenanggungJawab.setPreferredSize(new Dimension(400,32));
        dokterPenanggungJawab.setToolTipText("Dokter penanggung jawab dengan gelar Sp.PA untuk kelompok pemeriksaan ini");
        dokterPenanggungJawab.addItem(new LabPAUbahNilai.Dokter(null,"Ikuti dokter penanggung jawab tiap pemeriksaan"));
        List<LabPAUbahNilai.Dokter> pilihan=LabPAUbahNilai.dokterAktif(koneksi);
        for(LabPAUbahNilai.Dokter dokter:pilihan)dokterPenanggungJawab.addItem(dokter);
        LabPAUbahNilai.Hasil pertama=data.hasil.get(0);
        if(data.hasil.stream().allMatch(h->h.dokterPenanggungJawab.equals(pertama.dokterPenanggungJawab))
                &&!pertama.dokterPenanggungJawab.isEmpty()&&LabPAUbahNilai.dokterPA(pertama.namaPenanggungJawab)){
            LabPAUbahNilai.Dokter penanggungJawabAwal=pilihan.stream().filter(d->d.kode.equals(pertama.dokterPenanggungJawab)).findFirst().orElse(null);
            if(penanggungJawabAwal==null){
                penanggungJawabAwal=new LabPAUbahNilai.Dokter(pertama.dokterPenanggungJawab,pertama.namaPenanggungJawab.isEmpty()?pertama.dokterPenanggungJawab:pertama.namaPenanggungJawab);
                dokterPenanggungJawab.addItem(penanggungJawabAwal);
            }
            dokterPenanggungJawab.setSelectedItem(penanggungJawabAwal);
        }
        penanggungJawab.add(dokterPenanggungJawab,BorderLayout.CENTER);
        header.add(penanggungJawab);
        root.add(header,BorderLayout.NORTH);
        JTabbedPane tabs=new JTabbedPane();
        tabs.setFont(font(12,true));
        for(LabPAUbahNilai.Hasil hasil:data.hasil){
            JPanel form=new JPanel(new GridBagLayout());
            form.setBackground(Color.WHITE);
            form.setBorder(BorderFactory.createEmptyBorder(12,12,12,12));
            GridBagConstraints g=new GridBagConstraints();
            g.gridx=0;g.weightx=1;g.fill=GridBagConstraints.HORIZONTAL;
            JTextArea[] inputs=new JTextArea[LabPAUbahNilai.KOLOM.length];
            for(int i=0;i<inputs.length;i++){
                g.gridy=i*2;g.insets=new Insets(0,0,5,0);
                form.add(label(LabPAUbahNilai.LABEL[i],12,true),g);
                JTextArea text=new IsianHasil(hasil.nilai(i));
                text.setName(LabPAUbahNilai.KOLOM[i]+"_"+hasil.kode);
                inputs[i]=text;
                g.gridy=i*2+1;g.insets=new Insets(0,0,12,0);
                form.add(text,g);
            }
            g.gridy=inputs.length*2;g.weighty=1;
            form.add(Box.createVerticalGlue(),g);
            kolom.add(inputs);
            JScrollPane halaman=new JScrollPane(form);
            halaman.setBorder(BorderFactory.createEmptyBorder());
            halaman.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            halaman.getVerticalScrollBar().setUnitIncrement(20);
            tabs.addTab(hasil.kode+" — "+hasil.nama,halaman);
        }
        root.add(tabs,BorderLayout.CENTER);
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.LEFT,0,0));
        actions.setOpaque(false);
        simpan=tombol("Simpan",BIRU);
        simpan.setMnemonic(KeyEvent.VK_S);
        simpan.setEnabled(bolehSimpan.getAsBoolean());
        simpan.addActionListener(e->simpan());
        JButton batal=tombol("Batal",new Color(190,45,58));
        batal.addActionListener(e->dispose());
        actions.add(simpan);
        actions.add(Box.createHorizontalStrut(8));
        actions.add(batal);
        root.add(actions,BorderLayout.SOUTH);
        getRootPane().registerKeyboardAction(e->dispose(),KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE,0),JComponent.WHEN_IN_FOCUSED_WINDOW);
        setMinimumSize(new Dimension(680,520));
        Rectangle layar=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(920,layar.width-30),Math.min(760,layar.height-40));
        setLocationRelativeTo(owner);
    }
    private void simpan(){
        if(!bolehSimpan.getAsBoolean()){
            JOptionPane.showMessageDialog(this,"Hak akses mengubah hasil laboratorium tidak tersedia.");
            return;
        }
        try{
            String tgl=new SimpleDateFormat("yyyy-MM-dd").format(tanggal.getDate());
            String waktu=jam.getSelectedItem()+":"+menit.getSelectedItem()+":"+detik.getSelectedItem();
            LabPAUbahNilai.Dokter penanggungJawab=(LabPAUbahNilai.Dokter)dokterPenanggungJawab.getSelectedItem();
            List<String[]> nilai=new ArrayList<>();
            for(JTextArea[] inputs:kolom){
                String[] isi=new String[inputs.length];
                for(int i=0;i<inputs.length;i++)isi[i]=inputs[i].getText();
                nilai.add(isi);
            }
            String pesan="Simpan nilai hasil "+data.hasil.size()+" pemeriksaan PA pada No. Rawat "+data.kunci.noRawat+"?";
            if(penanggungJawab.kode!=null&&data.hasil.stream().anyMatch(h->!h.dokterPenanggungJawab.equals(penanggungJawab.kode))){
                pesan+="\nDokter Penanggung Jawab akan menjadi "+penanggungJawab+".";
            }
            if(!data.kunci.tanggal.equals(tgl)||!data.kunci.jam.equals(waktu)){
                pesan+="\nWaktu hasil kelompok ini akan menjadi "+tgl+" "+waktu+".";
            }
            if(JOptionPane.showConfirmDialog(this,pesan,"Ubah Nilai Hasil PA",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
            simpan.setEnabled(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            tersimpan=LabPAUbahNilai.simpan(koneksi,data,nilai,tgl,waktu,penanggungJawab.kode);
            dispose();
        }catch(SQLException|RuntimeException ex){
            JOptionPane.showMessageDialog(this,"Nilai hasil PA belum dapat disimpan.\n"+ex.getMessage(),"Ubah Nilai Hasil PA",JOptionPane.WARNING_MESSAGE);
        }finally{
            setCursor(Cursor.getDefaultCursor());
            simpan.setEnabled(bolehSimpan.getAsBoolean());
        }
    }
    private static widget.ComboBox pilihanWaktu(int batas){
        widget.ComboBox pilihan=new widget.ComboBox();
        pilihan.setFont(font(13,false));
        for(int i=0;i<batas;i++)pilihan.addItem(String.format(java.util.Locale.ROOT,"%02d",i));
        return pilihan;
    }
    private static final class IsianHasil extends widget.TextArea {
        private static final long serialVersionUID=1L;
        IsianHasil(String nilai){
            setFont(font(13,false));
            setRows(1);
            setText(nilai);
            getDocument().addDocumentListener(new DocumentListener(){
                @Override public void insertUpdate(DocumentEvent e){revalidate();}
                @Override public void removeUpdate(DocumentEvent e){revalidate();}
                @Override public void changedUpdate(DocumentEvent e){revalidate();}
            });
            addComponentListener(new ComponentAdapter(){
                @Override public void componentResized(ComponentEvent e){revalidate();}
            });
        }
        @Override public void updateUI(){setUI(new BasicTextAreaUI());}
        @Override public Dimension getPreferredSize(){
            Insets padding=getInsets();
            int lebar=getWidth()>0?getWidth():400;
            View view=getUI().getRootView(this);
            view.setSize(Math.max(1,lebar-padding.left-padding.right),Integer.MAX_VALUE);
            int tinggi=(int)Math.ceil(view.getPreferredSpan(View.Y_AXIS))+padding.top+padding.bottom;
            return new Dimension(200,Math.max(30,tinggi));
        }
    }
    private static Font font(int size,boolean bold){
        return new Font(bold?"Segoe UI Semibold":"Segoe UI",bold?Font.BOLD:Font.PLAIN,size);
    }
    private static JLabel label(String text,int size,boolean bold){
        JLabel label=new JLabel(text);
        label.setFont(font(size,bold));
        label.setForeground(new Color(37,52,74));
        return label;
    }
    private static JButton tombol(String text,Color warna){
        JButton button=new JButton(text){
            private static final long serialVersionUID=1L;
            @Override protected void paintComponent(Graphics graphics){
                Graphics2D g=(Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(getModel().isPressed()?warna.darker():warna);
                g.fillRoundRect(0,0,getWidth(),getHeight(),10,10);
                if(isFocusOwner()){g.setColor(Color.WHITE);g.drawRoundRect(2,2,getWidth()-5,getHeight()-5,8,8);}
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        button.setUI(new BasicButtonUI());
        button.setFont(font(12,true));
        button.setForeground(Color.WHITE);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createEmptyBorder(9,18,9,18));
        return button;
    }
    public LabPAData.Kunci getTersimpan(){return tersimpan;}
}

