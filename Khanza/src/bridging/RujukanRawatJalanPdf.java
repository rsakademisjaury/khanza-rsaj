package bridging;

import com.lowagie.text.Document;
import com.lowagie.text.Image;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Renderer khusus surat rujukan rawat jalan; tidak menjalankan query atau API. */
final class RujukanRawatJalanPdf {
    private static final float W = 210f * 72f / 25.4f, H = 330f * 72f / 25.4f;
    private static final float M = 10f * 72f / 25.4f, CW = W - 2*M;
    private static final Color INK = Color.BLACK, MUTED = Color.BLACK, LABEL = new Color(102,102,102),
            BORDER = new Color(193,193,193), SOFT = new Color(242,242,242),
            ICON = new Color(90,90,90), WHITE = Color.WHITE;
    private final Map<String,String> d;
    private final BaseFont normal, semi;
    private final Image kop;
    private final float kopH;
    private float scale = 1, font = 9, leading = 11f, pad = 8, gap = 5.5f, head = 17, rowPad = 2.5f;
    private float y;
    private Document doc;
    private PdfContentByte cb;
    private int page;
    private boolean resume, pageHasCards;
    private String title;
    private final String printedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"));

    private RujukanRawatJalanPdf(Map<String,String> data) throws Exception {
        d = data;
        normal = loadFont("segoeui.ttf");
        semi = loadFont("seguisb.ttf");
        Path logo = Path.of(System.getProperty("user.dir"), "setting", "logo2.png");
        if (!Files.isRegularFile(logo)) throw new IOException("Kop surat tidak ditemukan: " + logo);
        kop = Image.getInstance(logo.toAbsolutePath().toString());
        kopH = Math.min(100f, CW * kop.getHeight() / kop.getWidth());
    }

    private static BaseFont loadFont(String name) throws Exception {
        List<Path> candidates = new ArrayList<>();
        String explicit = System.getProperty("rsaj.rujukan.fontDir", "").trim();
        if (!explicit.isEmpty()) candidates.add(Path.of(explicit, name));
        candidates.add(Path.of(System.getProperty("user.dir"), "setting", "fonts", name));
        String win = System.getenv("WINDIR");
        if (win != null && !win.isBlank()) candidates.add(Path.of(win, "Fonts", name));
        for (Path p : candidates) if (Files.isRegularFile(p)) {
            return BaseFont.createFont(p.toAbsolutePath().toString(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        }
        throw new IOException("Font Segoe UI tidak ditemukan (" + name + "). Pasang font Windows atau tentukan -Drsaj.rujukan.fontDir.");
    }

    static void buat(Path output, Map<String,String> data) throws Exception {
        RujukanRawatJalanPdf r = new RujukanRawatJalanPdf(data);
        try (OutputStream stream = Files.newOutputStream(output)) {
            r.doc = new Document(new Rectangle(W,H), M,M,M,M);
            PdfWriter writer = PdfWriter.getInstance(r.doc, stream);
            r.doc.addTitle("Surat dan Resume Rujukan");
            r.doc.addCreator("SIMRS RSAJJP");
            r.doc.open();
            r.cb = writer.getDirectContent();
            try {
                r.printDocument(false);
                r.printDocument(true);
            } finally { r.doc.close(); }
        }
    }

    private String val(String key) { String s=d.get(key); return s==null||s.trim().isEmpty()?"—":s.trim(); }
    private String raw(String key) { String s=d.get(key); return s==null?"":s.trim(); }
    private String join(String a, String b) { return a.isEmpty()?b:b.isEmpty()?a:a+" / "+b; }
    private String vital(String key, String unit) { String s=raw(key); return s.isEmpty()?"—":s+(unit.isEmpty()?"":" "+unit); }
    private String diagnosisName() {
        String name=raw("NAMA_DIAG"), code=raw("KODE_DIAG");
        if(name.isEmpty()) name=raw("DIAGNOSIS");
        if(!code.isEmpty()) {
            String prefix="(?i)^"+java.util.regex.Pattern.quote(code)+"\\s*[-–—:]\\s*";
            while(name.matches(prefix+"(?s:.*)")) name=name.replaceFirst(prefix, "").trim();
        }
        return name.isEmpty()?"—":name;
    }
    private String diagnosis() {
        String name=diagnosisName(), code=raw("KODE_DIAG");
        return code.isEmpty()?name:"—".equals(name)?code:code+" - "+name;
    }
    private String jenis() { return "Rujuk Balik".equals(raw("JENIS"))?"Rujuk Balik":"Rujukan"; }
    private void size(float s) { scale=s; font=9*s; leading=11f*s; pad=8; gap=5.5f*s; head=17*s; rowPad=2.5f*s; }
    private String signatureDate() { return join(raw("KOTA"),raw("TANGGAL")).replace(" / ",", "); }
    private float sigHeight() {
        return 100*scale + leading*(wrap(signatureDate(),CW*.44f,font,false).size()-1
                + wrap(val("DOKTER"),CW*.44f,font,true).size()-1);
    }
    private float bottom() { return M+23; }
    private float startY() { return H-M-kopH-49; }

    private void printDocument(boolean clinical) throws Exception {
        resume=clinical;
        title=clinical?"Resume Klinis Pasien "+jenis():"Surat Pengantar "+jenis();
        List<Card> cards=null;
        // Coba layout normal dahulu. Kompakkan secara terbatas tanpa membuang data.
        for(float s:new float[]{1f,.96f,.92f,.88f}) {
            size(s); cards=clinical?resumeCards():letterCards();
            float total=sigHeight(); for(Card c:cards) total+=c.height()+gap;
            if(total<=startY()-bottom()) break;
        }
        newPage(false);
        for(int i=0;i<cards.size();i++) printCard(cards.get(i),i==cards.size()-1);
        signature();
        footer();
    }

    private void newPage(boolean next) throws Exception {
        if(page>0) doc.newPage();
        page++;
        pageHasCards=false;
        float kw=kop.getWidth()*kopH/kop.getHeight();
        cb.addImage(kop,kw,0,0,kopH,(W-kw)/2,H-M-kopH);
        text(title+(next?" (Lanjutan)":""), W/2,H-M-kopH-21,14.2f,true,INK,1);
        String sub=resume?"Ringkasan informasi klinis untuk kesinambungan pelayanan":"Dokumen pelayanan rujukan pasien · "+val("PELAYANAN");
        text(sub,W/2,H-M-kopH-35,8,false,MUTED,1);
        y=startY();
        if(next) {
            Card id=card("Identitas pasien · lanjutan", fields("Nama",val("PASIEN"),"No. RM",val("RM")), fields("No. rujukan",val("RUJUKAN_BPJS"),"No. SEP",val("SEP")));
            // Identitas lanjutan memakai baris yang sama seperti data utama.
            drawCard(id.title,id.rows,0,id.rows.size(),false);
        }
    }
    private void nextPage() throws Exception { footer(); newPage(true); }
    private void footer() {
        line(M,M+15,W-M,M+15,BORDER,.6f);
        text("No. rujukan: "+val("RUJUKAN_BPJS"),M,M+3,7.5f,false,MUTED,0);
        text("Dicetak "+printedAt+"  ·  Hal. "+page,W-M,M+3,7.5f,false,MUTED,2);
    }

    private List<Card> letterCards() {
        List<Card> a=new ArrayList<>();
        a.add(card("",numberTiles("Nomor Rujukan BPJS",val("RUJUKAN_BPJS"),"Nomor SATUSEHAT",val("SSR"),"Nomor SEP",val("SEP"),"Tanggal Rujukan",val("TANGGAL"))));
        a.add(card("",facilityTiles()));
        a.add(card("Identitas pasien",fields("Nama Pasien",val("PASIEN"),"Nomor RM",val("RM")),fields("NIK",val("NIK"),"Umur",val("UMUR")),fields("Jenis Kelamin",val("JK"),"No. Kartu BPJS",val("JAMINAN")),fields("Tanggal Lahir",val("LAHIR"),"Alamat",val("ALAMAT_PASIEN"))));
        a.add(card("Tujuan rujukan",fields("Diagnosis",diagnosisName(),"Kode Diagnosis",val("KODE_DIAG")),fields("Poli Tujuan",val("POLI"),"Jenis Pelayanan",val("PELAYANAN")),fields("Tipe Rujukan",val("TIPE"),"Rencana Kunjungan",val("TGL_RENCANA"))));
        // Jangan mencetak pernyataan persetujuan sebagai fakta tanpa rekaman persetujuan.
        a.add(card("",paragraph("Dengan hormat, mohon dilakukan pemeriksaan, perawatan dan pengobatan lanjutan sesuai kondisi klinis pasien. Atas perhatian dan kerja sama, kami ucapkan terima kasih."),paragraph("Persetujuan pasien/keluarga (lisan/tertulis)  ........................................................"),paragraph("Konfirmasi fasyankes penerima dan persetujuan DPJP  ..........................................")));
        return a;
    }
    private List<Card> resumeCards() {
        List<Card> a=new ArrayList<>();
        a.add(card("I · Identitas pasien",fields("Nama Pasien",val("PASIEN"),"Umur / JK",join(raw("UMUR"),raw("JK"))),fields("No. RM",val("RM"),"Nomor BPJS",val("JAMINAN")),fields("Alamat",val("ALAMAT_PASIEN"))));
        a.add(card("II · Keluhan utama pasien",paragraph(val("KELUHAN"))));
        a.add(card("III · Pemeriksaan fisik",fields("Keadaan Umum",val("KEADAAN_UMUM"),"Kesadaran",val("KESADARAN"),"Tanggal Periksa",val("TGL_PERIKSA"),"Alergi",val("ALERGI")),tiles("Tekanan Darah",vital("TD","mmHg"),"Nadi",vital("NADI","x/menit"),"Suhu",vital("SUHU","°C"),"Frekuensi Napas",vital("NAPAS","x/menit")),tiles("SpO₂",vital("SPO2","%"),"Tinggi Badan",vital("TINGGI","cm"),"Berat Badan",vital("BERAT","kg"),"GCS",val("GCS")),fields("Penilaian",val("PENILAIAN")),fields("Pemeriksaan",val("KELAINAN"))));
        a.add(card("IV · Diagnosis dan rencana",fields("Diagnosis",diagnosis(),"Poli Tujuan",val("POLI")),fields("Rencana / Instruksi",val("INSTRUKSI"),"Catatan Rujukan",val("CATATAN"))));
        a.add(new Card("V · Kriteria rujukan",criteriaRows()));
        a.add(card("VI · Tindakan dan terapi yang telah diberikan",fields("Pemeriksaan Penunjang dan Hasil",val("PENUNJANG")),fields("Terapi",val("TERAPI"),"Tindakan Medis",val("TINDAKAN"))));
        a.add(card("VII · Alasan merujuk",paragraph(val("ALASAN"))));
        if("Rujuk Balik".equals(jenis())) a.add(card("VIII · Rencana tindak lanjut",paragraph(val("TINDAK_LANJUT"))));
        return a;
    }

    private static final class Part {
        final float x,size; final String text; final boolean bold; final Color color;
        Part(float x,String t,float s,boolean b,Color c){this.x=x;text=t;size=s;bold=b;color=c;}
    }
    private final class Row {
        final List<List<Part>> lines=new ArrayList<>();
        final boolean tiled; final int cols; boolean standalone; int style; int minFirst=1; // 1 = nomor, 2 = fasilitas
        Row(boolean tiled,int cols){this.tiled=tiled;this.cols=cols;}
        void add(int index,Part p){while(lines.size()<=index)lines.add(new ArrayList<>());lines.get(index).add(p);}
        int count(){return lines.size();}
        float inset(){return tiled?(style==1?10*scale:style==2?8*scale:6*scale):rowPad;}
        float height(){return count()*leading+2*inset();}
        Row slice(int from,int to){Row r=new Row(tiled,cols);r.standalone=standalone;r.style=style;r.minFirst=from==0?minFirst:1;for(int i=from;i<to;i++)r.lines.add(lines.get(i));return r;}
    }
    private final class Card {
        final String title; final List<Row> rows;
        Card(String title,Row...rows){this.title=title;this.rows=new ArrayList<>(Arrays.asList(rows));}
        float height(){float h=title.isEmpty()?0:head;for(Row r:rows)h+=r.height();return h;}
    }
    private Card card(String t,Row...r){return new Card(t,r);}
    private Row paragraph(String t){Row r=new Row(false,1); addLines(r,0,pad,t,CW-2*pad,font,false,INK);return r;}
    private float labelFont(){return 8*scale;}
    /** Label di atas, nilai di bawah. Semua nilai pada baris yang sama memakai baseline seragam. */
    private Row fields(String...pairs){
        int n=pairs.length/2; Row r=new Row(false,n); float w=(CW-2*pad)/n;
        float avail=w-(n>1?9:0); int labelLines=1;
        for(int i=0;i<n;i++) labelLines=Math.max(labelLines,wrap(pairs[2*i],avail,labelFont(),false).size());
        for(int i=0;i<n;i++){
            float x=pad+i*w;
            if(pairs[2*i].isEmpty() && pairs[2*i+1].isEmpty()) continue;
            addLines(r,0,x,pairs[2*i],avail,labelFont(),false,LABEL);
            addLines(r,labelLines,x,pairs[2*i+1],avail,font,true,INK);
        }
        r.minFirst=labelLines+1;
        return r;
    }
    private Row facilityTiles(){
        Row r=new Row(true,2);r.standalone=true;r.style=2;
        float w=(CW-5)/2, inner=8, avail=w-2*inner;
        String[][] v={{"FASYANKES PERUJUK",val("ASAL"),val("KODE_ASAL"),val("RAWAT"),val("ALAMAT_ASAL")},
                      {"FASYANKES TUJUAN",val("TUJUAN"),val("KODE_TUJUAN"),"",val("ALAMAT_TUJUAN")}};
        int nameLines=1;
        for(int i=0;i<2;i++){
            float x=i*(w+5)+inner;
            addLines(r,0,x+15,v[i][0],avail-15,font*.94f,true,INK);
            addLines(r,1,x,"Nama Fasilitas Kesehatan",avail,labelFont(),false,LABEL);
            nameLines=Math.max(nameLines,addLines(r,2,x,v[i][1],avail,font,true,INK));
        }
        int row=2+nameLines, valueLines=1;
        // Kode PPK dan nomor registrasi sejajar dalam kartu perujuk; alamat rata di kedua kartu.
        float codeW=avail*.39f, regX=codeW+6;
        for(int i=0;i<2;i++){
            float x=i*(w+5)+inner;
            addLines(r,row,x,"Kode PPK",codeW,labelFont(),false,LABEL);
            valueLines=Math.max(valueLines,addLines(r,row+1,x,v[i][2],codeW,font,true,INK));
            if(!v[i][3].isEmpty()){
                addLines(r,row,x+regX,"No. Registrasi",avail-regX,labelFont(),false,LABEL);
                valueLines=Math.max(valueLines,addLines(r,row+1,x+regX,v[i][3],avail-regX,font,true,INK));
            }
        }
        row+=1+valueLines;
        for(int i=0;i<2;i++){
            float x=i*(w+5)+inner;
            addLines(r,row,x,"Alamat",avail,labelFont(),false,LABEL);
            addLines(r,row+1,x,v[i][4],avail,font,true,INK);
        }
        r.minFirst=3;
        return r;
    }
    private Row[] criteriaRows(){
        // Format sumber tetap: pertanyaan: jawaban. Pertahankan baris lanjutan jawaban.
        List<String[]> items=new ArrayList<>();
        for(String line:val("KRITERIA_DETAIL").split("\\R",-1)){
            int sep=line.indexOf(":");
            if(sep>0) items.add(new String[]{line.substring(0,sep).trim(),line.substring(sep+1).trim()});
            else if(!items.isEmpty()) {String[] last=items.get(items.size()-1);last[1]+="\n"+line;}
            else items.add(new String[]{"",line});
        }
        List<Row> result=new ArrayList<>();float w=(CW-2*pad)/3;
        for(int i=0;i<items.size();i+=3){
            Row r=new Row(false,3);int labelLines=1;
            for(int j=0;j<3&&i+j<items.size();j++){
                String label=items.get(i+j)[0];
                if(!label.isEmpty())labelLines=Math.max(labelLines,wrap(label,w-8,labelFont(),false).size());
            }
            for(int j=0;j<3&&i+j<items.size();j++){
                String[] item=items.get(i+j);float x=pad+j*w, max=w-8;
                if(!item[0].isEmpty())addLines(r,0,x,item[0],max,labelFont(),false,LABEL);
                addLines(r,labelLines,x,item[1],max,font,true,INK);
            }
            r.minFirst=labelLines+1;
            result.add(r);
        }
        return result.toArray(new Row[0]);
    }
    private Row tiles(String...pairs){return tiles(true,pairs);}
    private Row numberTiles(String...pairs){return tileRow(true,true,pairs);}
    private Row tiles(boolean tiled,String...pairs){return tileRow(tiled,false,pairs);}
    private Row tileRow(boolean tiled,boolean standalone,String...pairs){
        int n=pairs.length/2; Row r=new Row(tiled,n); r.standalone=standalone;r.style=standalone?1:0;
        float outer=standalone?0:pad, spacing=tiled?5:0;
        float w=(CW-2*outer-(n-1)*spacing)/n;
        float inner=tiled?7:0, avail=w-2*inner-3;
        float labelAvail=standalone?avail-13:avail;
        int labelLines=1;
        for(int i=0;i<n;i++) labelLines=Math.max(labelLines,wrap(pairs[2*i],labelAvail,labelFont(),false).size());
        for(int i=0;i<n;i++){
            float x=outer+i*(w+spacing)+inner;
            addLines(r,0,x,pairs[2*i],labelAvail,labelFont(),false,LABEL);
            float valueFont=font;
            // Nomor identitas tidak perlu terbelah jika masih bisa dibaca pada 8.5 pt.
            if(standalone && semi.getWidthPoint(pairs[2*i+1],font)>avail)
                valueFont=Math.max(7.5f*scale,Math.min(font,font*avail/semi.getWidthPoint(pairs[2*i+1],font)));
            addLines(r,labelLines,x,pairs[2*i+1],avail,valueFont,true,INK);
        }
        r.minFirst=labelLines+1;
        return r;
    }
    private int addLines(Row r,int start,float x,String s,float width,float fs,boolean bold,Color color){
        List<String> ls=wrap(s,width,fs,bold);int i=0;for(String l:ls)r.add(start+i++,new Part(x,l,fs,bold,color));return i;
    }
    private List<String> wrap(String input,float width,float fs,boolean bold){
        BaseFont f=bold?semi:normal; List<String> out=new ArrayList<>();
        String v=input==null||input.trim().isEmpty()?"—":input.replace("\r\n","\n").replace('\r','\n').replace('\t',' ');
        for(String paragraph:v.split("\n",-1)){
            if(paragraph.isEmpty()){out.add("");continue;}
            String line="";
            for(String word:paragraph.split(" +")){
                if(word.isEmpty())continue;
                String joined=line.isEmpty()?word:line+" "+word;
                if(f.getWidthPoint(joined,fs)<=width){line=joined;continue;}
                if(!line.isEmpty()){out.add(line);line="";}
                // Nomor/teks tanpa spasi yang sangat panjang tetap dipertahankan.
                String chunk="";
                for(int i=0;i<word.length();){int cp=word.codePointAt(i);i+=Character.charCount(cp);String ch=new String(Character.toChars(cp));
                    if(!chunk.isEmpty()&&f.getWidthPoint(chunk+ch,fs)>width){out.add(chunk);chunk="";}chunk+=ch;
                }
                line=chunk;
            }
            if(!line.isEmpty())out.add(line); else if(paragraph.trim().isEmpty())out.add("");
        }
        if(out.isEmpty())out.add("—");return out;
    }

    private void printCard(Card c,boolean last) throws Exception {
        List<Row> remain=new ArrayList<>(c.rows); boolean continued=false;
        while(!remain.isEmpty()){
            float header=c.title.isEmpty()?0:head;
            float total=header;for(Row r:remain)total+=r.height();
            float avail=y-bottom()-gap;
            float reserve=last?sigHeight():0;
            if(total+reserve<=avail){drawCard(c.title,remain,0,remain.size(),continued);pageHasCards=true;return;}
            // Jangan mulai kartu kecil di akhir halaman jika seluruh kartu bisa muat pada lembar berikut.
            float nextCapacity=startY()-bottom()-90*scale-gap;
            if(total+reserve<=nextCapacity && pageHasCards){nextPage();continue;}
            List<Row> chunk=new ArrayList<>(); float space=avail-header;
            // Sisakan isi klinis pada halaman yang memuat tanda tangan.
            while(!remain.isEmpty()){
                Row r=remain.get(0); boolean finalRow=last&&remain.size()==1;
                if(r.height()+(finalRow?reserve:0)<=space){chunk.add(r);remain.remove(0);space-=r.height();continue;}
                int max=(int)Math.floor((space-2*r.inset())/leading);
                if(finalRow) max=Math.min(max,r.count()-1);
                if(max>=r.minFirst&&max<r.count()) {chunk.add(r.slice(0,max));remain.set(0,r.slice(max,r.count()));}
                break;
            }
            if(chunk.isEmpty()){
                if(!pageHasCards) throw new IOException("Isi cetakan terlalu besar untuk satu blok pada halaman folio.");
                nextPage();continue;
            }
            drawCard(c.title,chunk,0,chunk.size(),continued);pageHasCards=true;
            if(!remain.isEmpty()){nextPage();continued=true;}
        }
    }
    private void drawCard(String t,List<Row> rows,int from,int to,boolean continued){
        float h=t.isEmpty()?0:head;for(int i=from;i<to;i++)h+=rows.get(i).height();
        float top=y;
        boolean standalone=rows.size()==1 && rows.get(0).standalone;
        if(!standalone) round(M,top-h,CW,h,5,WHITE,BORDER);
        if(!t.isEmpty()){
            // rounded heading with squared lower edge inside the outer border.
            round(M+.45f,top-head,CW-.9f,head-.45f,4.3f,SOFT,null);
            rect(M+.45f,top-head,CW-.9f,head/2,SOFT);
            text(t+(continued?" (lanjutan)":""),M+pad+1,top-head*.68f,font*.99f,true,INK,0);
            top-=head;
        }
        for(int i=from;i<to;i++){
            Row r=rows.get(i); float rh=r.height();
            if(r.tiled){
                float outer=r.standalone?0:pad, spacing=5;
                float w=(CW-2*outer-(r.cols-1)*spacing)/r.cols;
                float vertical=r.standalone?0:1.5f;
                for(int j=0;j<r.cols;j++) {
                    float left=M+outer+j*(w+spacing);
                    round(left,top-rh+vertical,w,rh-2*vertical,4,r.style==2?WHITE:SOFT,BORDER);
                    if(r.style==1) icon(j,left+w-14,top-r.inset()-font+1,8);
                    if(r.style==2) icon(4,left+8,top-r.inset()-font+1,9);
                }
            }
            for(int j=0;j<r.count();j++)for(Part p:r.lines.get(j))text(p.text,M+p.x,top-r.inset()-font-j*leading,p.size,p.bold,p.color,0);
            top-=rh;
        }
        y-=h+gap;
    }
    /** Ikon garis vektor monokrom: tidak memakai font/icon library tambahan. */
    private void icon(int type,float x,float y,float z){
        cb.saveState();cb.setColorStroke(ICON);cb.setLineWidth(.7f);cb.setLineCap(1);cb.setLineJoin(1);
        if(type==3){ // kalender
            cb.roundRectangle(x,y,z,z*.85f,1);cb.moveTo(x,y+z*.6f);cb.lineTo(x+z,y+z*.6f);
            cb.moveTo(x+z*.26f,y+z*.72f);cb.lineTo(x+z*.26f,y+z);cb.moveTo(x+z*.74f,y+z*.72f);cb.lineTo(x+z*.74f,y+z);
        }else if(type==1){ // jejaring SATUSEHAT
            cb.moveTo(x+z*.18f,y+z*.2f);cb.lineTo(x+z*.5f,y+z*.78f);cb.lineTo(x+z*.82f,y+z*.2f);cb.lineTo(x+z*.18f,y+z*.2f);
            cb.circle(x+z*.18f,y+z*.2f,z*.11f);cb.circle(x+z*.5f,y+z*.78f,z*.11f);cb.circle(x+z*.82f,y+z*.2f,z*.11f);
        }else if(type==4){ // gedung rumah sakit
            cb.rectangle(x+z*.14f,y,z*.72f,z*.9f);cb.moveTo(x+z*.5f,y+z*.46f);cb.lineTo(x+z*.5f,y+z*.78f);cb.moveTo(x+z*.34f,y+z*.62f);cb.lineTo(x+z*.66f,y+z*.62f);
            cb.rectangle(x+z*.39f,y,z*.22f,z*.26f);
        }else{ // dokumen / kartu SEP
            cb.roundRectangle(x,y,z*.85f,z,1);
            cb.moveTo(x+z*.2f,y+z*.7f);cb.lineTo(x+z*.65f,y+z*.7f);
            if(type==2){cb.moveTo(x+z*.19f,y+z*.35f);cb.lineTo(x+z*.33f,y+z*.2f);cb.lineTo(x+z*.65f,y+z*.52f);}
            else{cb.moveTo(x+z*.2f,y+z*.45f);cb.lineTo(x+z*.65f,y+z*.45f);cb.moveTo(x+z*.2f,y+z*.22f);cb.lineTo(x+z*.5f,y+z*.22f);}
        }
        cb.stroke();cb.restoreState();
    }
    private void signature() {
        float top=y-9*scale, xRight=M+CW*.75f, xLeft=M+CW*.25f;
        List<String> dates=wrap(signatureDate(),CW*.44f,font,false);
        for(int i=0;i<dates.size();i++)text(dates.get(i),xRight,top-i*leading,font,false,INK,1);
        top-=(dates.size()-1)*leading;
        text("Dokter penanggung jawab pasien",xRight,top-15*scale,font,false,INK,1);
        if(!resume) text("Tenaga kesehatan penerima rujukan",xLeft,top-15*scale,font,false,INK,1);
        float base=top-63*scale;
        line(xRight-CW*.19f,base,xRight+CW*.19f,base,MUTED,.6f);
        List<String> name=wrap(val("DOKTER"),CW*.44f,font,true);
        for(int i=0;i<name.size();i++)text(name.get(i),xRight,base-12*scale-i*leading,font,true,INK,1);
        if(!resume){line(xLeft-CW*.19f,base,xLeft+CW*.19f,base,MUTED,.6f);text("Nama, tanda tangan, dan stempel",xLeft,base-12*scale,font*.92f,false,INK,1);}
        y-=sigHeight();
    }
    private void text(String s,float x,float base,float fs,boolean bold,Color color,int align){
        if(s==null||s.isEmpty())return;cb.beginText();cb.setFontAndSize(bold?semi:normal,fs);cb.setColorFill(color);cb.showTextAligned(align,s,x,base,0);cb.endText();
    }
    private void rect(float x,float y,float w,float h,Color color){cb.setColorFill(color);cb.rectangle(x,y,w,h);cb.fill();}
    private void round(float x,float y,float w,float h,float radius,Color fill,Color stroke){
        cb.setColorFill(fill);cb.roundRectangle(x,y,w,h,radius);if(stroke!=null){cb.setColorStroke(stroke);cb.setLineWidth(.6f);cb.fillStroke();}else cb.fill();
    }
    private void line(float x,float y,float x2,float y2,Color color,float width){cb.setColorStroke(color);cb.setLineWidth(width);cb.moveTo(x,y);cb.lineTo(x2,y2);cb.stroke();}
}
