package digital_klaim;

import java.awt.Point;
import java.sql.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.*;
import javax.swing.*;
import javax.swing.table.TableModel;

/** Lightweight polling of already displayed encounters; never rebuilds the model. */
final class KlaimStatusRefresh {
    interface Connections { Connection open() throws SQLException; }
    private final Connections db;
    private final IntFunction<JTable> tables;
    private final Supplier<String> identity;
    private final BooleanSupplier visible;
    private final Runnable changed;
    private final javax.swing.Timer timer;
    private volatile long generation;
    private String owner;
    private int tab = -1;
    private SwingWorker<Map<Key,String[]>,Void> worker;
    private boolean pending;
    private int cursor;
    private static final int BATCH = 200;

    KlaimStatusRefresh(Connections db, IntFunction<JTable> tables, Supplier<String> identity,
            BooleanSupplier visible, Runnable changed) {
        this.db=db; this.tables=tables; this.identity=identity; this.visible=visible; this.changed=changed;
        timer=new javax.swing.Timer(15_000,e->refreshNow()); timer.setCoalesce(true);
    }
    void stop() { generation++; tab=-1; pending=false; cursor=0; timer.stop(); }
    void show(int tab) {
        stop();
        // Laporan is historical finalization records, not a live coding-status grid.
        if(tab==2) return;
        this.tab=tab; owner=identity.get(); timer.start(); refreshNow();
    }
    void refreshNow() {
        if(tab<0 || !visible.getAsBoolean() || !Objects.equals(owner,identity.get())) return;
        if(worker!=null) { pending=true; return; }
        JTable table=tables.apply(tab);
        if(table.isEditing() || table.getRowCount()==0) return;
        final int currentTab=tab; final long token=generation; final String user=owner;
        final TableModel model=table.getModel();
        // Selected/visible rows first, then rotate through other rows. Bound each poll.
        LinkedHashSet<Key> keys=new LinkedHashSet<Key>();
        JViewport vp=(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,table);
        int first=vp==null?0:Math.max(0,table.rowAtPoint(vp.getViewPosition()));
        int count=vp==null?20:Math.min(50,Math.max(1,vp.getHeight()/Math.max(1,table.getRowHeight())+2));
        for(int r:table.getSelectedRows()) if(keys.size()<50) keys.add(key(model,table.convertRowIndexToModel(r),currentTab));
        for(int r=first;r<Math.min(table.getRowCount(),first+count);r++) keys.add(key(model,table.convertRowIndexToModel(r),currentTab));
        int total=model.getRowCount(); int visited=0;
        while(keys.size()<BATCH && visited<total) { keys.add(key(model,(cursor+visited)%total,currentTab)); visited++; }
        cursor=(cursor+visited)%total; keys.removeIf(k->k.rawat.isEmpty());
        if(keys.isEmpty()) return;
        pending=false;
        worker=new SwingWorker<Map<Key,String[]>,Void>() {
            protected Map<Key,String[]> doInBackground() throws Exception { return load(db,keys,currentTab,()->generation!=token); }
            protected void done() {
                try {
                    Map<Key,String[]> result=get();
                    if(generation==token && tab==currentTab && Objects.equals(user,identity.get()) && visible.getAsBoolean() && table.getModel()==model && !table.isEditing()) {
                        if(apply(table,currentTab,result)) changed.run();
                    }
                } catch(Exception ex) {
                    if(generation==token) System.out.println("[Klaim status] refresh gagal; status sebelumnya dipertahankan");
                } finally { worker=null; if(pending) { pending=false; refreshNow(); } }
            }
        }; worker.execute();
    }
    static final class Key {
        final String rawat,sep;
        Key(String rawat,String sep){this.rawat=rawat;this.sep=sep;}
        public boolean equals(Object other){return other instanceof Key && rawat.equals(((Key)other).rawat)&&sep.equals(((Key)other).sep);}
        public int hashCode(){return Objects.hash(rawat,sep);}
    }
    private static String text(Object value){return value==null?"":value.toString().trim();}
    private static Key key(TableModel m,int row,int tab){return new Key(text(m.getValueAt(row,1)),text(m.getValueAt(row,tab==3?5:6)));}
    private static final String CODING="CASE WHEN EXISTS (SELECT 1 FROM inacbg_grouping_final gf WHERE gf.no_sep=bs.no_sep) THEN 'Final Klaim' "
            +"WHEN EXISTS (SELECT 1 FROM inacbg_final fin WHERE fin.no_sep=bs.no_sep) THEN 'Final INACBG' "
            +"WHEN EXISTS (SELECT 1 FROM inacbg_grouping_stage2 g2 WHERE g2.no_sep=bs.no_sep) OR EXISTS (SELECT 1 FROM inacbg_grouping_stage1 g1 WHERE g1.no_sep=bs.no_sep) THEN 'Grouping INACBG' "
            +"WHEN EXISTS (SELECT 1 FROM inacbg_idrg_final iif WHERE iif.no_sep=bs.no_sep) THEN 'Final IDRG' "
            +"WHEN EXISTS (SELECT 1 FROM idrg_grouper ig WHERE ig.no_sep=bs.no_sep) THEN 'Grouping IDRG' ELSE 'Belum Coding' END";
    static Map<Key,String[]> load(Connections db,Set<Key> keys,int tab,BooleanSupplier stale) throws SQLException {
        Map<Key,String[]> result=new HashMap<Key,String[]>(); Set<String> rawats=new LinkedHashSet<String>();
        for(Key k:keys) rawats.add(k.rawat);
        if(rawats.isEmpty()) return result;
        String coding=tab==3?"CASE WHEN EXISTS (SELECT 1 FROM inacbg_final_klaim idt WHERE idt.no_sep=bs.no_sep) THEN 'Sudah Coding' ELSE 'Belum Coding' END":CODING;
        String sql="SELECT rp.no_rawat,IFNULL(bs.no_sep,'SEP belum terbit/ditarik') AS no_sep,rp.status_bayar,"+coding+" AS coding"
            +(tab==3?"":",CASE WHEN EXISTS (SELECT 1 FROM inacbg_kirim_online ko WHERE ko.no_sep=bs.no_sep) THEN 'Terkirim' ELSE '-' END AS online,"
            +"CASE WHEN EXISTS (SELECT 1 FROM berkas_digital_perawatan bdp WHERE bdp.no_rawat=rp.no_rawat AND bdp.kode='009') THEN 'Terupload' ELSE '-' END AS individual,"
            +"CASE WHEN EXISTS (SELECT 1 FROM inacbg_gabung_berkas igb WHERE igb.no_rawat=rp.no_rawat) THEN 'OK' ELSE '-' END AS berkas")
            +" FROM reg_periksa rp LEFT JOIN bridging_sep bs ON bs.no_rawat=rp.no_rawat"+(tab==1?" AND bs.jnspelayanan='1'":"")
            +" WHERE rp.no_rawat IN ("+String.join(",",Collections.nCopies(rawats.size(),"?"))+")";
        if(stale.getAsBoolean()) throw new CancellationException();
        try(Connection c=db.open(); PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setQueryTimeout(10); ps.setFetchSize(BATCH); int i=1; for(String rawat:rawats) ps.setString(i++,rawat);
            try(ResultSet rs=ps.executeQuery()) {
                while(rs.next()) {
                    if(stale.getAsBoolean()) throw new CancellationException();
                    Key k=new Key(text(rs.getString("no_rawat")),text(rs.getString("no_sep")));
                    if(!keys.contains(k)) continue;
                    result.put(k,tab==3?new String[]{rs.getString("status_bayar"),rs.getString("coding")}:new String[]{rs.getString("status_bayar"),rs.getString("coding"),rs.getString("online"),rs.getString("individual"),rs.getString("berkas")});
                }
            }
        }
        return result;
    }
    static boolean apply(JTable table,int tab,Map<Key,String[]> result) {
        TableModel model=table.getModel(); int[] columns=tab==0?new int[]{8,10,11,12,13}:tab==1?new int[]{9,11,12,13,14}:new int[]{7,9};
        boolean changed=false; int[] selection=Arrays.stream(table.getSelectedRows()).map(table::convertRowIndexToModel).toArray();
        JViewport vp=(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,table); Point pos=vp==null?null:vp.getViewPosition();
        for(int row=0;row<model.getRowCount();row++) {
            String[] value=result.get(key(model,row,tab)); if(value==null) continue;
            for(int i=0;i<columns.length;i++) if(!Objects.equals(model.getValueAt(row,columns[i]),value[i])) {model.setValueAt(value[i],row,columns[i]);changed=true;}
        }
        if(changed){
            int[] now=Arrays.stream(table.getSelectedRows()).map(table::convertRowIndexToModel).toArray();
            int[] a=selection.clone(); Arrays.sort(a); Arrays.sort(now);
            if(!Arrays.equals(a,now)) {table.clearSelection();for(int row:selection){int v=table.convertRowIndexToView(row);if(v>=0)table.addRowSelectionInterval(v,v);}}
            if(vp!=null && pos!=null) vp.setViewPosition(pos);
            table.repaint();
        }
        return changed;
    }
    static void counts(JTable table,int tab,JLabel coding,JLabel berkas){
        if(tab==2)return; TableModel m=table.getModel(); int c=0,b=0;
        for(int row=0;row<m.getRowCount();row++) {if("Belum Coding".equals(m.getValueAt(row,tab==0?10:tab==1?11:9)))c++;
            if(tab!=3 && "-".equals(m.getValueAt(row,tab==0?13:14)))b++;}
        coding.setText(String.valueOf(c)); berkas.setText(String.valueOf(b));
    }
}
