package bridging;

import java.awt.*;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.io.File;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.awt.image.BufferedImage;
import java.util.Base64;
import java.util.prefs.Preferences;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Tombol inbox tanpa judul, badge dan toast. Tidak mengubah notifier konsul/ranap yang lain. */
public final class SatuSehatRujukanMasukNotifier {
    private final Window owner;private final Component anchor;private final BooleanSupplier allowed,admin;
    private final BiConsumer<String,Runnable> toast;private final InboxButton button=new InboxButton();
    private final SatuSehatRujukanMasukService service=new SatuSehatRujukanMasukService();
    private SatuSehatRujukanMasuk dialog;private boolean active;
    public SatuSehatRujukanMasukNotifier(Window owner,Component anchor,BooleanSupplier allowed,BooleanSupplier admin,BiConsumer<String,Runnable> toast){
        this.owner=owner;this.anchor=anchor;this.allowed=allowed;this.admin=admin;this.toast=toast;
        button.setName("BtnRujukanMasukSatuSehat");button.setText("");button.setToolTipText("Rujukan masuk IGD / Rawat Inap");button.getAccessibleContext().setAccessibleName("Rujukan masuk IGD dan rawat inap");
        button.setEnabled(false);button.addActionListener(e->open());service.addListener((snapshot,error,fresh,first)->changed(snapshot,error,fresh,first));
    }
    public JButton button(){return button;}
    public void start(String operator,String login){
        stop();
        if(!allowed.getAsBoolean())return;
        active=true;
        button.setEnabled(true);
        button.setToolTipText("Buka Rujukan Masuk");
        button.reloadIcon();
        JPopupMenu menu=new JPopupMenu();
        if(admin.getAsBoolean()){
            JMenuItem pengaturan=new JMenuItem("Pengaturan Penerima");
            pengaturan.addActionListener(e->bukaPengaturan());
            menu.add(pengaturan);
            menu.addSeparator();
        }
        JMenuItem icon=new JMenuItem("Ganti Ikon...");icon.addActionListener(e->gantiIkon());menu.add(icon);
        JMenuItem reset=new JMenuItem("Gunakan Ikon Bawaan");reset.addActionListener(e->resetIkon());menu.add(reset);
        button.setComponentPopupMenu(menu);
        service.start(operator,login,admin.getAsBoolean());
    }
    public void stop(){active=false;service.stop();button.setComponentPopupMenu(null);button.count=0;button.repaint();button.setEnabled(false);button.setToolTipText("Rujukan masuk IGD / Rawat Inap");if(dialog!=null){dialog.dispose();dialog=null;}}
    private void changed(SatuSehatRujukanMasukService.Snapshot snapshot,String error,List<SatuSehatRujukanMasukService.Row> fresh,boolean first){
        if(!active||!allowed.getAsBoolean())return;
        if(!service.penerimaAktif()){
            button.count=0;
            button.repaint();
            button.getAccessibleContext().setAccessibleDescription("Daftar Rujukan Masuk untuk diperiksa manual");
            button.setToolTipText("Buka Rujukan Masuk");
            return;
        }
        if(snapshot!=null){button.count=snapshot.pending;button.repaint();button.getAccessibleContext().setAccessibleDescription(snapshot.pending+" rujukan menunggu keputusan");}
        if(error!=null&&!error.isEmpty()){button.setToolTipText(error);return;}
        button.setToolTipText(button.count+" rujukan menunggu keputusan • pemeriksaan setiap "+SatuSehatRujukanMasukService.pollSeconds()+" detik");
        if(fresh.isEmpty())return;
        Map<String,Integer> groups=new LinkedHashMap<String,Integer>();
        for(SatuSehatRujukanMasukService.Row r:fresh){String key=("Belum diketahui".equals(r.kind)?"Rujukan masuk":"Rujukan "+("RANAP".equals(r.kind)?"Ranap":r.kind))+" dari "+r.referrer;groups.put(key,groups.containsKey(key)?groups.get(key)+1:1);}
        StringBuilder text=new StringBuilder();int i=0;for(Map.Entry<String,Integer> g:groups.entrySet()){if(i++==4){text.append("\nDan rujukan baru lainnya. Buka daftar untuk melihat semuanya.");break;}if(text.length()>0)text.append('\n');text.append("Ada ").append(g.getValue()).append(' ').append(g.getKey());}
        toast.accept(text.toString(),()->open());
    }
    public void open(){
        if(!active||!allowed.getAsBoolean())return;
        if(dialog!=null&&dialog.isDisplayable()){dialog.refreshIncoming();dialog.toFront();dialog.requestFocus();return;}
        Runnable pengaturan=admin.getAsBoolean()?this::bukaPengaturan:null;
        SatuSehatRujukanMasuk opened=new SatuSehatRujukanMasuk(owner,anchor,service,pengaturan);dialog=opened;
        opened.addWindowListener(new java.awt.event.WindowAdapter(){@Override public void windowClosed(java.awt.event.WindowEvent e){if(dialog==opened)dialog=null;}});
        opened.setVisible(true);
    }
    private void bukaPengaturan(){
        if(!active||!allowed.getAsBoolean()||!admin.getAsBoolean())return;
        DlgPenerimaRujukanMasuk pengaturan=new DlgPenerimaRujukanMasuk(
                dialog==null?owner:dialog,this::pengaturanDiizinkan,service::perbaruiAturan);
        pengaturan.setVisible(true);
    }

    private boolean pengaturanDiizinkan(){
        return active&&allowed.getAsBoolean()&&admin.getAsBoolean();
    }

    private static final String ICON_KEY="inbox.icon.png";
    private static Preferences iconPreferences(){return Preferences.userNodeForPackage(SatuSehatRujukanMasukNotifier.class).node("rujukan-masuk");}
    /** Pilihan visual disimpan per pengguna Windows/OS, terpisah dari pengaturan penerima. */
    private void gantiIkon(){
        if(!active||!allowed.getAsBoolean())return;
        JFileChooser chooser=new JFileChooser();chooser.setDialogTitle("Pilih Ikon Rujukan Masuk");chooser.setAcceptAllFileFilterUsed(false);
        chooser.setFileFilter(new FileNameExtensionFilter("Gambar ikon (PNG, JPG, GIF)","png","jpg","jpeg","gif"));
        if(chooser.showOpenDialog(anchor!=null?anchor:owner)!=JFileChooser.APPROVE_OPTION)return;
        try{
            byte[] png=iconPng(chooser.getSelectedFile());Preferences preferences=iconPreferences();preferences.put(ICON_KEY,Base64.getEncoder().encodeToString(png));preferences.flush();button.reloadIcon();
        }catch(Exception ex){JOptionPane.showMessageDialog(anchor!=null?anchor:owner,"Ikon belum dapat disimpan: "+ex.getMessage(),"Ikon Rujukan Masuk",JOptionPane.WARNING_MESSAGE);}
    }
    private void resetIkon(){
        if(!active||!allowed.getAsBoolean())return;
        try{Preferences preferences=iconPreferences();preferences.remove(ICON_KEY);preferences.flush();button.reloadIcon();}
        catch(Exception ex){JOptionPane.showMessageDialog(anchor!=null?anchor:owner,"Ikon bawaan belum dapat dipulihkan: "+ex.getMessage(),"Ikon Rujukan Masuk",JOptionPane.WARNING_MESSAGE);}
    }
    static byte[] iconPng(File file)throws IOException{
        if(file==null||!file.isFile()||file.length()>4*1024*1024)throw new IOException("Pilih file gambar ikon berukuran maksimal 4 MB.");
        BufferedImage source=ImageIO.read(file);if(source==null)throw new IOException("Format gambar tidak dapat dibaca. Gunakan PNG, JPG, atau GIF.");
        BufferedImage result=new BufferedImage(22,22,BufferedImage.TYPE_INT_ARGB);Graphics2D graphics=result.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        double ratio=Math.min(22.0/source.getWidth(),22.0/source.getHeight());int width=Math.max(1,(int)Math.round(source.getWidth()*ratio)),height=Math.max(1,(int)Math.round(source.getHeight()*ratio));
        graphics.drawImage(source,(22-width)/2,(22-height)/2,width,height,null);graphics.dispose();
        ByteArrayOutputStream output=new ByteArrayOutputStream();ImageIO.write(result,"png",output);return output.toByteArray();
    }
    private static Icon savedIcon(){
        try{
            String value=iconPreferences().get(ICON_KEY,"");if(value.isEmpty())return null;
            BufferedImage image=ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(value)));
            return image!=null&&image.getWidth()==22&&image.getHeight()==22?new ImageIcon(image):null;
        }catch(Exception ex){return null;}
    }

    private static final class InboxButton extends JButton {
        private int count;private Icon inbox;
        InboxButton(){
            reloadIcon();
            Dimension size=new Dimension(38,27);setPreferredSize(size);setMinimumSize(size);setMaximumSize(size);setMargin(new Insets(0,0,0,0));setFocusable(false);setFocusPainted(false);setBorderPainted(false);setContentAreaFilled(false);setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        void reloadIcon(){
            inbox=savedIcon();if(inbox==null){java.net.URL url=SatuSehatRujukanMasukNotifier.class.getResource("/picture/inbox.png");inbox=url==null?null:new ImageIcon(new ImageIcon(url).getImage().getScaledInstance(22,22,Image.SCALE_SMOOTH));}repaint();
        }
        @Override protected void paintComponent(Graphics graphics){
            super.paintComponent(graphics);Graphics2D g=(Graphics2D)graphics.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            if(!isEnabled())g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,.4f));
            if(inbox!=null)inbox.paintIcon(this,g,2,(getHeight()-22)/2);else{g.setColor(new Color(10,112,182));g.setStroke(new BasicStroke(1.6f));g.drawRoundRect(3,5,19,17,4,4);g.drawLine(3,15,8,15);g.drawLine(8,15,10,18);g.drawLine(10,18,15,18);g.drawLine(15,18,17,15);g.drawLine(17,15,22,15);}
            if(count>0){String text=count>99?"99+":String.valueOf(count);g.setFont(new Font("Segoe UI Semibold",Font.BOLD,10));FontMetrics fm=g.getFontMetrics();int w=Math.max(15,fm.stringWidth(text)+6),x=getWidth()-w;g.setColor(new Color(209,48,52));g.fillRoundRect(x,0,w,15,15,15);g.setColor(Color.WHITE);g.drawString(text,x+(w-fm.stringWidth(text))/2,11);}
            g.dispose();
        }
    }
}
