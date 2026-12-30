package fungsi;

import java.sql.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

/** Koreksi hasil satu kelompok pemeriksaan PA pada kunjungan dan waktu yang sama. */
public final class LabPAUbahNilai {
    private LabPAUbahNilai() {}
    private static final String KEY="no_rawat=? and kd_jenis_prw=? and tgl_periksa=? and jam=?";
    public static final String[] KOLOM={"diagnosa_klinik","keterangan_klinik","makroskopik","mikroskopik","kesimpulan","kesan"};
    public static final String[] LABEL={"Diagnosa Klinis","Keterangan Klinis","Makroskopik","Mikroskopik","Kesimpulan","Kesan / Catatan"};

    public static final class Dokter {
        public final String kode,nama;
        public Dokter(String kode,String nama){this.kode=kode;this.nama=nama;}
        @Override public String toString(){return nama+(kode==null?"":" ["+kode+"]");}
    }
    public static List<Dokter> dokterAktif(Connection c)throws SQLException{
        List<Dokter> dokter=new ArrayList<>();
        for(Map<String,Object> row:semua(c,"select kd_dokter,nm_dokter from dokter where status='1' and kd_dokter<>'-' order by nm_dokter,kd_dokter")){
            dokter.add(new Dokter(row.get("kd_dokter").toString(),LabPAData.text(row.get("nm_dokter"))));
        }
        return dokter;
    }
    public static final class Hasil {
        public final String kode,nama;
        public final String dokterPerujuk,namaPerujuk;
        private final String[] nilai;
        private final boolean tersedia;
        private Hasil(String kode,String nama,String[] nilai,boolean tersedia,String dokterPerujuk,String namaPerujuk){
            this.kode=kode;
            this.nama=nama;
            this.nilai=nilai;
            this.tersedia=tersedia;
            this.dokterPerujuk=LabPAData.text(dokterPerujuk);
            this.namaPerujuk=LabPAData.text(namaPerujuk);
        }
        public String nilai(int indeks){return nilai[indeks]==null?"":nilai[indeks];}
    }
    public static final class Data {
        public final LabPAData.Kunci kunci;
        public final List<Hasil> hasil;
        private Data(LabPAData.Kunci kunci,List<Hasil> hasil){
            this.kunci=kunci;
            this.hasil=Collections.unmodifiableList(hasil);
        }
    }
    public static Data muat(Connection c,LabPAData.Kunci kunci)throws SQLException{
        return muat(c,kunci,false);
    }
    private static Data muat(Connection c,LabPAData.Kunci kunci,boolean kunciBaris)throws SQLException{
        List<Hasil> hasil=new ArrayList<>();
        String sql="select p.kd_jenis_prw,j.nm_perawatan,p.dokter_perujuk,d.nm_dokter as nama_perujuk from periksa_lab p "
                +"inner join jns_perawatan_lab j on j.kd_jenis_prw=p.kd_jenis_prw "
                +"left join dokter d on d.kd_dokter=p.dokter_perujuk "
                +"where p.no_rawat=? and p.tgl_periksa=? and p.jam=? and p.kategori='PA' "
                +"order by p.kd_jenis_prw"+(kunciBaris?" for update":"");
        try(PreparedStatement p=c.prepareStatement(sql)){
            p.setString(1,kunci.noRawat);p.setString(2,kunci.tanggal);p.setString(3,kunci.jam);
            try(ResultSet r=p.executeQuery()){
                while(r.next()){
                    String kode=r.getString(1);
                    Map<String,Object> detail=satu(c,"select * from detail_periksa_labpa where "+KEY
                            +(kunciBaris?" for update":""),kunci.noRawat,kode,kunci.tanggal,kunci.jam);
                    String[] nilai=new String[KOLOM.length];
                    for(int i=0;i<nilai.length;i++){
                        Object isi=detail==null?null:detail.get(KOLOM[i]);
                        nilai[i]=isi==null?null:isi.toString();
                    }
                    hasil.add(new Hasil(kode,r.getString(2),nilai,detail!=null,r.getString(3),r.getString(4)));
                }
            }
        }
        if(hasil.stream().noneMatch(h->h.kode.equals(kunci.kode))){
            throw new SQLException("Pemeriksaan PA sudah berubah atau tidak ditemukan. Muat ulang daftar.");
        }
        return new Data(kunci,hasil);
    }

    public static LabPAData.Kunci simpan(Connection c,Data awal,List<String[]> nilai,String tanggal,String jam)throws SQLException{
        return simpan(c,awal,nilai,tanggal,jam,null);
    }
    public static LabPAData.Kunci simpan(Connection c,Data awal,List<String[]> nilai,String tanggal,String jam,String dokterPerujuk)throws SQLException{
        try{
            tanggal=LocalDate.parse(tanggal).toString();
            jam=LocalTime.parse(jam).withNano(0).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"));
        }catch(RuntimeException ex){
            throw new SQLException("Tanggal atau jam hasil tidak valid.",ex);
        }
        if(nilai==null||nilai.size()!=awal.hasil.size())throw new SQLException("Jumlah hasil PA berubah. Buka kembali dialog.");
        synchronized(c){
            if(!c.getAutoCommit())throw new SQLException("Selesaikan transaksi aktif sebelum mengubah nilai hasil PA.");
            c.setAutoCommit(false);
            try{
                LabPAData.Kunci lama=awal.kunci;
                if(satu(c,"select no_rawat from reg_periksa where no_rawat=? for update",lama.noRawat)==null){
                    throw new SQLException("Kunjungan tidak ditemukan.");
                }
                Data sekarang=muat(c,lama,true);
                if(sekarang.hasil.size()!=awal.hasil.size())throw berubah();
                for(int i=0;i<awal.hasil.size();i++){
                    Hasil a=awal.hasil.get(i),b=sekarang.hasil.get(i);
                    if(!a.kode.equals(b.kode)||a.tersedia!=b.tersedia||!Arrays.equals(a.nilai,b.nilai)
                            ||!a.dokterPerujuk.equals(b.dokterPerujuk))throw berubah();
                }
                Map<String,Tabel> tabel=metadata(c);
                transaksional(tabel.get("periksa_lab"));
                transaksional(tabel.get("detail_periksa_labpa"));
                Tabel detail=tabel.get("detail_periksa_labpa");
                for(String[] baris:nilai){
                    if(baris==null||baris.length!=KOLOM.length)throw new SQLException("Isi hasil PA tidak lengkap.");
                    for(int i=0;i<KOLOM.length;i++){
                        Long batas=detail.panjang.get(KOLOM[i]);
                        if(baris[i]==null||batas==null)throw new SQLException("Kolom hasil PA belum tersedia: "+LABEL[i]+".");
                        if(batas>0&&baris[i].codePointCount(0,baris[i].length())>batas){
                            throw new SQLException(LABEL[i]+" melebihi kapasitas database ("+batas+" karakter).");
                        }
                    }
                }
                if(!lama.tanggal.equals(tanggal)||!lama.jam.equals(jam)){
                    pindahWaktu(c,awal,tanggal,jam,tabel);
                }
                if(dokterPerujuk!=null){
                    String kodePerujuk=LabPAData.text(dokterPerujuk);
                    if(awal.hasil.stream().anyMatch(h->!h.dokterPerujuk.equals(kodePerujuk))){
                        ubahPerujuk(c,awal,tanggal,jam,kodePerujuk,tabel);
                    }
                }
                for(int i=0;i<awal.hasil.size();i++){
                    Hasil hasil=awal.hasil.get(i);
                    List<Object> args=new ArrayList<>(Arrays.asList(nilai.get(i)));
                    if(hasil.tersedia){
                        args.addAll(Arrays.asList(lama.noRawat,hasil.kode,tanggal,jam));
                        StringJoiner set=new StringJoiner(",");
                        for(String kolom:KOLOM)set.add(kolom+"=?");
                        jalankan(c,"update detail_periksa_labpa set "+set+" where "+KEY,args.toArray());
                    }else{
                        args.addAll(0,Arrays.asList(lama.noRawat,hasil.kode,tanggal,jam));
                        jalankan(c,"insert into detail_periksa_labpa (no_rawat,kd_jenis_prw,tgl_periksa,jam,"
                                +String.join(",",KOLOM)+") values (?,?,?,?,?,?,?,?,?,?)",args.toArray());
                    }
                }
                c.commit();
                return new LabPAData.Kunci(lama.noRawat,lama.kode,tanggal,jam);
            }catch(SQLException|RuntimeException ex){
                c.rollback();
                throw ex;
            }finally{
                c.setAutoCommit(true);
            }
        }
    }
    private static SQLException berubah(){
        return new SQLException("Hasil PA telah diubah petugas lain. Buka kembali dialog sebelum menyimpan.");
    }

    private static void ubahPerujuk(Connection c,Data data,String tanggal,String jam,String kode,Map<String,Tabel> tabel)throws SQLException{
        if(kode.isEmpty()||kode.equals("-")||satu(c,"select kd_dokter from dokter where kd_dokter=? and status='1' for update",kode)==null){
            throw new SQLException("Pilih dokter perujuk yang aktif pada master dokter.");
        }
        LabPAData.Kunci k=data.kunci;
        Set<String> orders=new LinkedHashSet<>();
        if(tabel.containsKey("permintaan_labpa")&&tabel.containsKey("permintaan_pemeriksaan_labpa")){
            for(Hasil h:data.hasil){
                for(Map<String,Object> row:semua(c,"select p.noorder from permintaan_labpa p "
                        +"inner join permintaan_pemeriksaan_labpa d on d.noorder=p.noorder "
                        +"where p.no_rawat=? and p.tgl_hasil=? and p.jam_hasil=? and d.kd_jenis_prw=? for update",k.noRawat,tanggal,jam,h.kode)){
                    orders.add(row.get("noorder").toString());
                }
            }
        }
        if(tabel.containsKey("rsaj_labpa_hasil")){
            for(Hasil h:data.hasil){
                Map<String,Object> row=satu(c,"select noorder from rsaj_labpa_hasil where "+KEY+" for update",k.noRawat,h.kode,tanggal,jam);
                if(row!=null&&!LabPAData.text(row.get("noorder")).isEmpty())orders.add(row.get("noorder").toString());
            }
        }
        for(String noorder:orders){
            transaksional(tabel.get("permintaan_labpa"));
            if(satu(c,"select noorder from permintaan_labpa where noorder=? and no_rawat=? and tgl_hasil=? and jam_hasil=? for update",noorder,k.noRawat,tanggal,jam)==null){
                throw new SQLException("Order "+noorder+" tidak cocok dengan kelompok hasil PA. Muat ulang pemeriksaan.");
            }
            if(tabel.containsKey("rsaj_labpa_hasil")){
                for(Map<String,Object> row:semua(c,"select no_rawat,kd_jenis_prw,tgl_periksa,jam from rsaj_labpa_hasil where noorder=? for update",noorder)){
                    boolean sesuai=k.noRawat.equals(row.get("no_rawat").toString())&&tanggal.equals(row.get("tgl_periksa").toString())
                            &&jam.equals(row.get("jam").toString())&&data.hasil.stream().anyMatch(h->h.kode.equals(row.get("kd_jenis_prw").toString()));
                    if(!sesuai)throw new SQLException("Order "+noorder+" dipakai hasil PA pada kelompok lain. Periksa relasi order.");
                }
            }
            jalankan(c,"update permintaan_labpa set dokter_perujuk=? where noorder=? and no_rawat=?",kode,noorder,k.noRawat);
        }
        for(Hasil h:data.hasil){
            jalankan(c,"update periksa_lab set dokter_perujuk=? where "+KEY+" and kategori='PA'",kode,k.noRawat,h.kode,tanggal,jam);
        }
    }

    private static final class Tabel {
        final String nama,mesin;
        final Map<String,Long> panjang=new LinkedHashMap<>();
        final Set<String> otomatis=new HashSet<>();
        final Set<String> induk=new HashSet<>();
        Tabel(String nama,String mesin){this.nama=nama;this.mesin=mesin;}
        boolean kunciLengkap(){return panjang.keySet().containsAll(Arrays.asList("no_rawat","kd_jenis_prw","tgl_periksa","jam"));}
    }
    private static Map<String,Tabel> metadata(Connection c)throws SQLException{
        Map<String,Tabel> tabel=new LinkedHashMap<>();
        String sql="select c.TABLE_NAME,c.COLUMN_NAME,c.CHARACTER_MAXIMUM_LENGTH,c.EXTRA,t.ENGINE "
                +"from information_schema.COLUMNS c inner join information_schema.TABLES t "
                +"on t.TABLE_SCHEMA=c.TABLE_SCHEMA and t.TABLE_NAME=c.TABLE_NAME "
                +"where c.TABLE_SCHEMA=database() and t.TABLE_TYPE='BASE TABLE' order by c.TABLE_NAME,c.ORDINAL_POSITION";
        try(PreparedStatement p=c.prepareStatement(sql);ResultSet r=p.executeQuery()){
            while(r.next()){
                String nama=r.getString(1);
                Tabel t=tabel.get(nama);
                if(t==null){t=new Tabel(nama,r.getString(5));tabel.put(nama,t);}
                long panjang=r.getLong(3);
                t.panjang.put(r.getString(2),panjang);
                String ekstra=LabPAData.text(r.getString(4)).toLowerCase(Locale.ROOT);
                if(ekstra.contains("auto_increment")||ekstra.contains("virtual generated")||ekstra.contains("stored generated")){
                    t.otomatis.add(r.getString(2));
                }
            }
        }
        try(PreparedStatement p=c.prepareStatement("select distinct TABLE_NAME,REFERENCED_TABLE_NAME "
                +"from information_schema.KEY_COLUMN_USAGE where CONSTRAINT_SCHEMA=database() and REFERENCED_TABLE_NAME is not null");
                ResultSet r=p.executeQuery()){
            while(r.next()){
                Tabel anak=tabel.get(r.getString(1));
                if(anak!=null)anak.induk.add(r.getString(2));
            }
        }
        return tabel;
    }
    private static void transaksional(Tabel t)throws SQLException{
        if(t==null||!"InnoDB".equalsIgnoreCase(t.mesin)){
            throw new SQLException("Tabel "+(t==null?"hasil PA":t.nama)+" harus tersedia dan menggunakan InnoDB.");
        }
    }
    private static void pindahWaktu(Connection c,Data data,String tanggal,String jam,Map<String,Tabel> tabel)throws SQLException{
        LabPAData.Kunci k=data.kunci;
        Map<String,List<Map<String,Object>>> baris=new LinkedHashMap<>();
        for(Tabel t:tabel.values()){
            // Audit perubahan kode adalah riwayat, memakai waktu saat tindakan tersebut terjadi.
            if(t.nama.equals("rsaj_labpa_ubah_log"))continue;
            boolean lab=t.nama.toLowerCase(Locale.ROOT).contains("lab");
            boolean anakPA=t.induk.stream().anyMatch(n->n.equals("periksa_lab")||n.equals("rsaj_labpa_hasil")||n.equals("detail_periksa_labpa"));
            if(!lab&&!anakPA)continue;
            if(!t.kunciLengkap()){
                if(t.panjang.keySet().containsAll(Arrays.asList("no_rawat","kd_jenis_prw"))){
                    for(Hasil h:data.hasil){
                        if(satu(c,"select kd_jenis_prw from "+q(t.nama)+" where no_rawat=? and kd_jenis_prw=? limit 1 for update",k.noRawat,h.kode)!=null){
                            throw new SQLException("Relasi waktu tabel "+t.nama+" perlu diperiksa sebelum mengubah tanggal/jam.");
                        }
                    }
                }
                continue;
            }
            List<Map<String,Object>> isi=new ArrayList<>();
            for(Hasil h:data.hasil){
                List<Map<String,Object>> lama=semua(c,"select * from "+q(t.nama)+" where "+KEY+" for update",k.noRawat,h.kode,k.tanggal,k.jam);
                if(satu(c,"select kd_jenis_prw from "+q(t.nama)+" where "+KEY+" limit 1 for update",k.noRawat,h.kode,tanggal,jam)!=null){
                    throw new SQLException("Tanggal/jam tujuan sudah memiliki data "+h.kode+" pada "+t.nama+".");
                }
                isi.addAll(lama);
            }
            if(isi.isEmpty())continue;
            transaksional(t);
            if(t.nama.startsWith("satu_sehat")||t.nama.contains("bridging")||t.nama.startsWith("bayar_")){
                throw new SQLException("Pemeriksaan mempunyai data terkait pada "+t.nama+". Tinjau hubungan tanggal/jam terlebih dahulu.");
            }
            baris.put(t.nama,isi);
        }
        List<Tabel> urut=new ArrayList<>();
        Set<String> sisa=new LinkedHashSet<>(baris.keySet());
        while(!sisa.isEmpty()){
            boolean maju=false;
            for(String nama:new ArrayList<>(sisa)){
                Tabel t=tabel.get(nama);
                if(t.induk.stream().anyMatch(sisa::contains))continue;
                urut.add(t);sisa.remove(nama);maju=true;
            }
            if(!maju)throw new SQLException("Relasi tabel PA melingkar. Tinjau struktur sebelum mengubah waktu.");
        }
        Set<String> induk=new HashSet<>();
        for(Tabel t:urut)for(String nama:t.induk)if(baris.containsKey(nama))induk.add(nama);
        for(Tabel t:urut){
            if(induk.contains(t.nama)){
                if(!t.otomatis.isEmpty()){
                    throw new SQLException("Tabel induk "+t.nama+" memiliki kolom otomatis. Tinjau struktur sebelum mengubah waktu.");
                }
                for(Map<String,Object> row:baris.get(t.nama)){
                    List<String> kolom=new ArrayList<>(row.keySet());
                    List<Object> args=new ArrayList<>();
                    for(String nama:kolom)args.add(nama.equals("tgl_periksa")?tanggal:nama.equals("jam")?jam:row.get(nama));
                    jalankan(c,"insert into "+q(t.nama)+" ("+kolom.stream().map(LabPAUbahNilai::q).collect(java.util.stream.Collectors.joining(","))
                            +") values ("+String.join(",",Collections.nCopies(kolom.size(),"?"))+")",args.toArray());
                }
            }else{
                for(Hasil h:data.hasil)jalankan(c,"update "+q(t.nama)+" set tgl_periksa=?,jam=? where "+KEY,tanggal,jam,k.noRawat,h.kode,k.tanggal,k.jam);
            }
        }
        Collections.reverse(urut);
        for(Tabel t:urut)if(induk.contains(t.nama)){
            for(Hasil h:data.hasil)jalankan(c,"delete from "+q(t.nama)+" where "+KEY,k.noRawat,h.kode,k.tanggal,k.jam);
        }
        Set<String> orders=new LinkedHashSet<>();
        if(tabel.containsKey("permintaan_labpa")&&tabel.containsKey("permintaan_pemeriksaan_labpa")){
            for(Hasil h:data.hasil){
                for(Map<String,Object> order:semua(c,"select p.noorder from permintaan_labpa p "
                        +"inner join permintaan_pemeriksaan_labpa d on d.noorder=p.noorder "
                        +"where p.no_rawat=? and p.tgl_hasil=? and p.jam_hasil=? and d.kd_jenis_prw=? for update",k.noRawat,k.tanggal,k.jam,h.kode)){
                    orders.add(order.get("noorder").toString());
                }
            }
        }
        if(tabel.containsKey("rsaj_labpa_hasil")){
            for(Hasil h:data.hasil){
                Map<String,Object> row=satu(c,"select noorder from rsaj_labpa_hasil where "+KEY,k.noRawat,h.kode,tanggal,jam);
                if(row!=null&&!LabPAData.text(row.get("noorder")).isEmpty())orders.add(row.get("noorder").toString());
            }
        }
        for(String noorder:orders){
            transaksional(tabel.get("permintaan_labpa"));
            if(tabel.containsKey("rsaj_labpa_hasil")){
                for(Map<String,Object> row:semua(c,"select no_rawat,kd_jenis_prw,tgl_periksa,jam from rsaj_labpa_hasil where noorder=? for update",noorder)){
                    boolean sesuai=k.noRawat.equals(row.get("no_rawat").toString())&&tanggal.equals(row.get("tgl_periksa").toString())
                            &&jam.equals(row.get("jam").toString())&&data.hasil.stream().anyMatch(h->h.kode.equals(row.get("kd_jenis_prw").toString()));
                    if(!sesuai)throw new SQLException("Order "+noorder+" dipakai hasil PA dengan waktu lain. Periksa relasi order.");
                }
            }
            if(jalankan(c,"update permintaan_labpa set tgl_hasil=?,jam_hasil=? where noorder=? and no_rawat=? and tgl_hasil=? and jam_hasil=?",
                    tanggal,jam,noorder,k.noRawat,k.tanggal,k.jam)!=1){
                throw new SQLException("Waktu hasil order "+noorder+" berubah. Muat ulang pemeriksaan.");
            }
        }
    }
    private static String q(String nama){return "`"+nama.replace("`","``")+"`";}
    private static List<Map<String,Object>> semua(Connection c,String sql,Object... args)throws SQLException{
        List<Map<String,Object>> list=new ArrayList<>();
        try(PreparedStatement p=c.prepareStatement(sql)){
            for(int i=0;i<args.length;i++)p.setObject(i+1,args[i]);
            try(ResultSet r=p.executeQuery()){
                ResultSetMetaData meta=r.getMetaData();
                while(r.next()){
                    Map<String,Object> row=new LinkedHashMap<>();
                    for(int i=1;i<=meta.getColumnCount();i++)row.put(meta.getColumnLabel(i).toLowerCase(Locale.ROOT),r.getObject(i));
                    list.add(row);
                }
            }
        }
        return list;
    }
    private static Map<String,Object> satu(Connection c,String sql,Object... args)throws SQLException{
        List<Map<String,Object>> list=semua(c,sql,args);
        return list.isEmpty()?null:list.get(0);
    }
    private static int jalankan(Connection c,String sql,Object... args)throws SQLException{
        try(PreparedStatement p=c.prepareStatement(sql)){
            for(int i=0;i<args.length;i++)p.setObject(i+1,args[i]);
            return p.executeUpdate();
        }
    }
}

