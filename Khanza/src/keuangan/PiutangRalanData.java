package keuangan;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

/** Data laporan saja; tidak mengubah billing, piutang, maupun pembayaran. */
final class PiutangRalanData {
    static final String O2_CODE = "B000003106";
    static final String[] COLUMNS = {"Tanggal", "No.Nota", "No.SEP", "No.RM", "Nama Pasien",
        "Registrasi", "Obat+Emb+Tsl", "O2", "Konsul", "Tindakan", "Operasi", "Laborat",
        "Radiologi", "Tambahan", "Potongan", "Total", "Ekses", "Sudah Dibayar", "Tgl. Bayar", "Sisa", "Dokter"};
    private static final String[] BILLING_STATUS = {"Registrasi", "Obat", "Ralan Dokter",
        "Ralan Dokter Paramedis", "Ralan Paramedis", "Operasi", "Laborat", "Radiologi", "Tambahan", "Potongan"};
    private static final int BATCH_SIZE = 200;
    static boolean isMoney(int modelColumn) {
        return modelColumn >= 5 && modelColumn <= 19 && modelColumn != 18;
    }

    static final class Filter {
        final String from, to, payer, clinic, user;
        final boolean paymentDate;
        final int status;
        final long session;
        Filter(String from, String to, String payer, String clinic, boolean paymentDate,
                int status, String user, long session) {
            this.from=from; this.to=to; this.payer=payer; this.clinic=clinic;
            this.paymentDate=paymentDate; this.status=status; this.user=user; this.session=session;
        }
        @Override public boolean equals(Object other) {
            if (!(other instanceof Filter)) return false;
            Filter f=(Filter)other;
            return paymentDate==f.paymentDate && status==f.status && session==f.session
                && from.equals(f.from) && to.equals(f.to) && payer.equals(f.payer)
                && clinic.equals(f.clinic) && user.equals(f.user);
        }
        @Override public int hashCode() {
            return java.util.Objects.hash(from,to,payer,clinic,paymentDate,status,user,session);
        }
    }

    static final class Row {
        final String noRawat;
        final Object[] cells = new Object[COLUMNS.length];
        Row(String noRawat) {
            this.noRawat=noRawat;
            Arrays.fill(cells, "");
            for (int c=5;c<=19;c++) if(isMoney(c)) cells[c]=BigDecimal.ZERO;
        }
        BigDecimal money(int column) { return (BigDecimal)cells[column]; }
        void add(int column, BigDecimal value) { cells[column]=money(column).add(value); }
    }

    static final class Snapshot {
        final List<Row> rows;
        final Row totals;
        final long created = System.nanoTime();
        int queries;
        Snapshot(List<Row> rows) { this.rows=rows; totals=new Row(""); totals.cells[0]=">> Total"; }
        void total() {
            for(Row row:rows) {
                row.cells[15]=BigDecimal.ZERO;
                for(int c=5;c<=14;c++) row.add(15,row.money(c));
                for(int c=5;c<=19;c++) if(isMoney(c)) totals.add(c,row.money(c));
            }
        }
    }

    /** Satu instance per dialog. Maksimal 3 filter, 10.000 baris, umur 60 detik. */
    static final class Cache {
        private final LinkedHashMap<Filter, Snapshot> entries = new LinkedHashMap<>(4,0.75f,true);
        private int rowCount;
        synchronized Snapshot get(Filter key) {
            Snapshot s=entries.get(key);
            if(s!=null && System.nanoTime()-s.created < 60_000_000_000L) return s;
            if(s!=null) { rowCount-=s.rows.size(); entries.remove(key); }
            return null;
        }
        synchronized void put(Filter key, Snapshot value) {
            Snapshot previous=entries.remove(key);
            if(previous!=null) rowCount-=previous.rows.size();
            if(value.rows.size()>10_000) return;
            entries.put(key,value); rowCount+=value.rows.size();
            while(entries.size()>3 || rowCount>10_000) {
                Filter eldest=entries.keySet().iterator().next();
                rowCount-=entries.remove(eldest).rows.size();
            }
        }
        synchronized void clear() { entries.clear(); rowCount=0; }
    }

    private static BigDecimal amount(ResultSet rs, String name) throws SQLException {
        BigDecimal value=rs.getBigDecimal(name);
        return value==null ? BigDecimal.ZERO : value;
    }
    private static String text(ResultSet rs,String name) throws SQLException {
        String value=rs.getString(name); return value==null ? "" : value;
    }
    private static PreparedStatement statement(Connection db, String sql) throws SQLException {
        PreparedStatement ps=db.prepareStatement(sql);
        try { ps.setQueryTimeout(60); return ps; }
        catch(SQLException e) { ps.close(); throw e; }
    }
    private static void checkCancelled() throws SQLException {
        if(Thread.currentThread().isInterrupted()) throw new SQLException("Pemuatan dibatalkan.");
    }

    /** Caller memiliki koneksi khusus dan menutupnya. Tidak memakai koneksi bersama UI. */
    static Snapshot load(Connection db, Filter filter) throws SQLException {
        LinkedHashMap<String,Row> selected=new LinkedHashMap<>();
        String date=filter.paymentDate
            ? "(SELECT MAX(bp.tgl_bayar) FROM bayar_piutang bp WHERE bp.no_rawat=rp.no_rawat)"
            : "rp.tgl_registrasi";
        String sql="SELECT rp.no_rawat,rp.no_rkm_medis,p.nm_pasien,rp.tgl_registrasi,"
            +"d.nm_dokter,pp.uangmuka,pp.totalpiutang FROM reg_periksa rp "
            +"INNER JOIN pasien p ON p.no_rkm_medis=rp.no_rkm_medis "
            +"INNER JOIN dokter d ON d.kd_dokter=rp.kd_dokter "
            +"INNER JOIN piutang_pasien pp ON pp.no_rawat=rp.no_rawat "
            +"WHERE rp.status_lanjut='Ralan' AND "+date+" BETWEEN ? AND ? "
            +(filter.status==0 ? "" : "AND pp.status=? ")
            +(filter.payer.isEmpty() ? "" : "AND rp.kd_pj=? ")
            +(filter.clinic.isEmpty() ? "" : "AND rp.kd_poli=? ")
            +"ORDER BY "+date+",rp.no_rawat";
        try(PreparedStatement ps=statement(db,sql)) {
            int p=1; ps.setString(p++,filter.from); ps.setString(p++,filter.to);
            if(filter.status!=0) ps.setString(p++,filter.status==1 ? "Lunas" : "Belum Lunas");
            if(!filter.payer.isEmpty()) ps.setString(p++,filter.payer);
            if(!filter.clinic.isEmpty()) ps.setString(p++,filter.clinic);
            try(ResultSet rs=ps.executeQuery()) {
                while(rs.next()) {
                    checkCancelled();
                    Row row=new Row(rs.getString("no_rawat"));
                    row.cells[0]=text(rs,"tgl_registrasi"); row.cells[3]=text(rs,"no_rkm_medis");
                    row.cells[4]=text(rs,"nm_pasien"); row.cells[20]=text(rs,"nm_dokter");
                    row.cells[16]=amount(rs,"uangmuka");
                    row.cells[19]=amount(rs,"totalpiutang").subtract(row.money(16));
                    selected.put(row.noRawat,row);
                }
            }
        }
        Snapshot result=new Snapshot(new ArrayList<>(selected.values())); result.queries=1;
        if(selected.isEmpty()) return result;
        List<String> ids=new ArrayList<>(selected.keySet());
        for(int offset=0;offset<ids.size();offset+=BATCH_SIZE) {
            checkCancelled();
            List<String> batch=ids.subList(offset,Math.min(offset+BATCH_SIZE,ids.size()));
            String marks=String.join(",",java.util.Collections.nCopies(batch.size(),"?"));
            StringBuilder bill=new StringBuilder("SELECT no_rawat");
            for(int i=0;i<BILLING_STATUS.length;i++) bill.append(",SUM(CASE WHEN status='")
                .append(BILLING_STATUS[i]).append("' THEN COALESCE(totalbiaya,0) ELSE 0 END) AS b").append(i);
            bill.append(" FROM billing WHERE no_rawat IN (").append(marks).append(") GROUP BY no_rawat");
            try(PreparedStatement ps=statement(db,bill.toString())) {
                bind(ps,batch,1);
                try(ResultSet rs=ps.executeQuery()) {
                    while(rs.next()) {
                        Row row=selected.get(rs.getString("no_rawat"));
                        int[] columns={5,6,8,9,9,10,11,12,13,14};
                        for(int i=0;i<columns.length;i++) row.add(columns[i],amount(rs,"b"+i));
                    }
                }
            }
            result.queries++;
            // Kode transaksi lebih stabil daripada nama historis pada billing.
            // Sama dengan query obat DlgBilingRalan: cakupan berdasarkan no_rawat,
            // tanpa membatasi status detail Ralan/Ranap. Embalase/tuslah tetap di Obat.
            try(PreparedStatement ps=statement(db,"SELECT no_rawat,"
                    +"SUM(COALESCE(total,0)-COALESCE(embalase,0)-COALESCE(tuslah,0)) oxygen "
                    +"FROM detail_pemberian_obat WHERE kode_brng=? AND no_rawat IN ("+marks+") GROUP BY no_rawat")) {
                ps.setString(1,O2_CODE); bind(ps,batch,2);
                try(ResultSet rs=ps.executeQuery()) {
                    while(rs.next()) {
                        Row row=selected.get(rs.getString("no_rawat"));
                        BigDecimal oxygen=amount(rs,"oxygen");
                        if(oxygen.compareTo(row.money(6))>0) throw new SQLException(
                            "Rincian O2 melebihi total billing obat untuk "+row.noRawat
                            +". Periksa dan perbarui billing pasien, lalu segarkan laporan.");
                        row.cells[7]=oxygen;
                        row.cells[6]=row.money(6).subtract(oxygen);
                    }
                }
            }
            result.queries++;
            try(PreparedStatement ps=statement(db,"SELECT no_rawat,SUM(besar_cicilan) paid,MAX(tgl_bayar) paid_date "
                    +"FROM bayar_piutang WHERE no_rawat IN ("+marks+") GROUP BY no_rawat")) {
                bind(ps,batch,1);
                try(ResultSet rs=ps.executeQuery()) {
                    while(rs.next()) {
                        Row row=selected.get(rs.getString("no_rawat"));
                        row.cells[17]=amount(rs,"paid"); row.cells[18]=text(rs,"paid_date");
                        row.cells[19]=row.money(19).subtract(row.money(17));
                    }
                }
            }
            result.queries++;
            try(PreparedStatement ps=statement(db,"SELECT rp.no_rawat,"
                    +"(SELECT MAX(n.no_nota) FROM nota_jalan n WHERE n.no_rawat=rp.no_rawat) no_nota,"
                    +"(SELECT MAX(s.no_sep) FROM bridging_sep s WHERE s.no_rawat=rp.no_rawat) no_sep "
                    +"FROM reg_periksa rp WHERE rp.no_rawat IN ("+marks+")")) {
                bind(ps,batch,1);
                try(ResultSet rs=ps.executeQuery()) {
                    while(rs.next()) {
                        Row row=selected.get(rs.getString("no_rawat"));
                        row.cells[1]=text(rs,"no_nota"); row.cells[2]=text(rs,"no_sep");
                    }
                }
            }
            result.queries++;
        }
        result.total(); return result;
    }
    private static void bind(PreparedStatement ps,List<String> ids,int start) throws SQLException {
        for(String id:ids) ps.setString(start++,id);
    }
}
