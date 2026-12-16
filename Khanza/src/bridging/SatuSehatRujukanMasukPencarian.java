package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.util.HashSet;
import java.util.Set;

/** Pencarian tetap dibatasi owner RS; kode approval diperiksa lagi pada hasil. */
final class SatuSehatRujukanMasukPencarian {
    interface Pemuat { JsonNode get(String path) throws Exception; }
    static final class Hasil {
        final JsonNode bundle;
        final String ringkasan;
        Hasil(JsonNode bundle, String ringkasan) { this.bundle=bundle; this.ringkasan=ringkasan; }
    }
    private static String lingkup="";
    private static int pilihan;
    private static long cekAlternatif;
    private static final long JEDA_ALTERNATIF_MS=10*60*1000L;

    static Hasil cari(String base, String org, Pemuat pemuat) throws Exception {
        String key=base+"|"+org;
        int mulai;
        boolean alternatif;
        synchronized(SatuSehatRujukanMasukPencarian.class) {
            if(!key.equals(lingkup)){lingkup=key;pilihan=0;cekAlternatif=0;}
            mulai=pilihan;
            alternatif=System.currentTimeMillis()>=cekAlternatif;
        }
        String[] paths={
            "/Task?owner="+enc(org)+"&code=referral-approval-request&_include=Task:based-on&_count=100",
            "/Task?owner="+enc("Organization/"+org)+"&code=referral-approval-request&_count=100",
            "/Task?owner="+enc("Organization/"+org)+"&_count=100"
        };
        StringBuilder catatan=new StringBuilder("INBOX-R3 basis="+base+"; owner=Organization/"+org);
        JsonNode terbaik=null;
        for(int i=0;i<paths.length;i++) {
            int mode=(mulai+i)%paths.length;
            if(i>0&&!alternatif)break;
            Hasil hasil=halaman(base,paths[mode],pemuat);
            int tasks=0,owner=0,approval=0;
            for(JsonNode e:hasil.bundle.path("entry")) {
                JsonNode t=e.path("resource");
                if(!"Task".equals(t.path("resourceType").asText()))continue;
                tasks++;
                if(("Organization/"+org).equals(referensi(t.path("owner"))))owner++;
                if(rujukanUntuk(t,org))approval++;
            }
            catatan.append("\nMode ").append(mode+1).append(": ").append(hasil.ringkasan)
                    .append("; Task=").append(tasks).append("; owner cocok=").append(owner)
                    .append("; approval cocok=").append(approval);
            if(terbaik==null)terbaik=hasil.bundle;
            if(approval>0) {
                synchronized(SatuSehatRujukanMasukPencarian.class){if(key.equals(lingkup))pilihan=mode;}
                return new Hasil(hasil.bundle,catatan.toString());
            }
        }
        synchronized(SatuSehatRujukanMasukPencarian.class) {
            if(key.equals(lingkup)&&alternatif)cekAlternatif=System.currentTimeMillis()+JEDA_ALTERNATIF_MS;
        }
        return new Hasil(terbaik,catatan.toString());
    }

    private static Hasil halaman(String base, String path, Pemuat pemuat) throws Exception {
        ObjectNode bundle=new ObjectMapper().createObjectNode();
        bundle.put("resourceType","Bundle");bundle.put("type","searchset");
        ArrayNode entries=bundle.putArray("entry");
        Set<String> visited=new HashSet<>(),resources=new HashSet<>();
        int total=-1;
        while(!path.isEmpty()) {
            if(Thread.currentThread().isInterrupted())throw new InterruptedException("Pemuatan rujukan dihentikan.");
            if(visited.size()>=200||!visited.add(path))throw new IOException("Halaman rujukan belum lengkap: pagination berulang atau melewati batas 200 halaman.");
            JsonNode page=pemuat.get(path);
            if(page==null||!"Bundle".equals(page.path("resourceType").asText()))throw new IOException("Respons pencarian rujukan bukan Bundle.");
            if(page.has("total"))total=Math.max(total,page.path("total").asInt());
            JsonNode rows=page.path("entry");
            if(!rows.isMissingNode()&&!rows.isNull()&&!rows.isArray())throw new IOException("Entry Bundle pencarian tidak berbentuk daftar.");
            for(JsonNode entry:rows) {
                JsonNode r=entry.path("resource");
                if("OperationOutcome".equals(r.path("resourceType").asText())) {
                    for(JsonNode issue:r.path("issue")) {
                        String severity=issue.path("severity").asText();
                        if("error".equals(severity)||"fatal".equals(severity))throw new IOException("SATUSEHAT mengembalikan kegagalan pencarian rujukan.");
                    }
                }
                String resourceKey=r.path("resourceType").asText()+"/"+r.path("id").asText();
                if(resources.add(resourceKey))entries.add(entry);
            }
            String next="";
            for(JsonNode link:page.path("link"))if("next".equals(link.path("relation").asText()))next=link.path("url").asText();
            if(total>0&&entries.size()==0&&next.isEmpty())throw new IOException("SATUSEHAT melaporkan hasil pencarian tetapi entry Bundle kosong; daftar belum dapat dipastikan.");
            path=next.isEmpty()?"":pagePath(base,path,next);
        }
        return new Hasil(bundle,"halaman="+visited.size()+"; Bundle.total="+(total<0?"tidak tersedia":total));
    }

    static boolean rujukanUntuk(JsonNode task,String org) {
        if(task==null||!"Task".equals(task.path("resourceType").asText())||task.path("id").asText().isEmpty())return false;
        if(!("Organization/"+org).equals(referensi(task.path("owner"))))return false;
        for(JsonNode c:task.path("code").path("coding"))if("referral-approval-request".equals(c.path("code").asText()))return true;
        return false;
    }

    private static String referensi(JsonNode ref) {
        String s=ref.path("reference").asText().trim();
        if(s.startsWith("http://")||s.startsWith("https://"))try{s=new URI(s).getPath();}catch(Exception ex){return "";}
        String[] p=s.split("/");
        for(int i=0;i+1<p.length;i++)if("Organization".equals(p[i]))return "Organization/"+p[i+1];
        return s;
    }

    static String pagePath(String base,String current,String next)throws Exception {
        URI root=new URI(base),from=new URI(base+current);
        URI target=next.startsWith("?")?new URI(base+current.split("\\?",2)[0]+next):from.resolve(next).normalize();
        String prefix=root.getPath()==null?"":root.getPath();
        if(!root.getScheme().equalsIgnoreCase(target.getScheme())||!root.getAuthority().equals(target.getAuthority())
                ||target.getUserInfo()!=null||target.getFragment()!=null||target.getPath()==null||!target.getPath().startsWith(prefix+"/"))
            throw new IOException("Tautan halaman rujukan berada di luar basis FHIR yang dikonfigurasi.");
        return target.getRawPath().substring(root.getRawPath().length())+(target.getRawQuery()==null?"":"?"+target.getRawQuery());
    }
    private static String enc(String s)throws Exception{return URLEncoder.encode(s,"UTF-8");}
}
