package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.zip.GZIPInputStream;
import javax.crypto.BadPaddingException;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.Mac;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.crypto.codec.Base64;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;

public class ApiBPJSRujukanElkhanza {
    private String Key,Consid;
    private String salt;
    private String generateHmacSHA256Signature;
    private byte[] hmacData;
    private Mac mac;
    private long millis;
    private SecretKeySpec secretKey;
    private ApiBPJSAesKeySpec mykey;
    private final ObjectMapper mapper=new ObjectMapper();
    private static final String SISTEM = "BPJS";

    public ApiBPJSRujukanElkhanza(){
        Key = fungsi.koneksiDB.SECRETKEYAPIBPJSRUJUKANSISRUTE();
        Consid = fungsi.koneksiDB.CONSIDAPIBPJSRUJUKANSISRUTE();
    }

    public String getHmac(String utc) {
        salt = Consid +"&"+utc;
	generateHmacSHA256Signature = null;
	try {
	    generateHmacSHA256Signature = generateHmacSHA256Signature(salt,Key);
	} catch (GeneralSecurityException e) {
	    // TODO Auto-generated catch block
            System.out.println("Error Signature : "+e);
	    e.printStackTrace();
	}
	return generateHmacSHA256Signature;
    }

    public String generateHmacSHA256Signature(String data, String key)throws GeneralSecurityException {
        hmacData = null;
	try {
            secretKey = new SecretKeySpec(key.getBytes("UTF-8"),"HmacSHA256");
	    mac = Mac.getInstance("HmacSHA256");
	    mac.init(secretKey);
	    hmacData = mac.doFinal(data.getBytes("UTF-8"));
	    return new String(Base64.encode(hmacData), "UTF-8");
	} catch (UnsupportedEncodingException e) {
            System.out.println("Error Generate HMac: e");
	    throw new GeneralSecurityException(e);
	}
    }

    public long GetUTCdatetimeAsString(){
        millis = System.currentTimeMillis();
        return millis/1000;
    }

    public String Decrypt(String data,String utc)throws NoSuchPaddingException, NoSuchAlgorithmException, InvalidAlgorithmParameterException, InvalidKeyException, BadPaddingException, IllegalBlockSizeException {
        mykey = ApiBPJSEnc.generateKey(Consid+Key+utc);
        data=ApiBPJSEnc.decrypt(data, mykey.getKey(), mykey.getIv());
        data=ApiBPJSLZString.decompressFromEncodedURIComponent(data);
        return data;
    }

    private static RestTemplate getRest() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String method) throws IOException {
                super.prepareConnection(connection, method);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(20000);
            }
        };
        return new RestTemplate(factory);
    }

    public JsonNode kirim(HttpMethod method,String url,HttpEntity permintaan,String utc) throws Exception {
        long mulai=System.currentTimeMillis();
        String request=(permintaan.getBody()==null?"":permintaan.getBody().toString()),isi="",kode="0";
        boolean berhasil=false;
        try {
            byte[] respon;
            try {
                respon=bacaRespon(getRest().exchange(new URI(url),method,permintaan,byte[].class).getBody());
            } catch (HttpClientErrorException | HttpServerErrorException e) {
                respon=bacaRespon(e.getResponseBodyAsByteArray());
            }
            isi=new String(respon,"UTF-8");
            JsonNode root=mapper.readTree(respon);
            isi=root.toString();
            kode=root.path("metaData").path("code").asText();
            berhasil=kode.equals("200")||(kode.equals("201")&&(root.path("response").isTextual()||root.path("response").isObject()));
            if(root.path("response").isTextual()){
                try {
                    isi="{\"metaData\":"+root.path("metaData").toString()+",\"response\":"+Decrypt(root.path("response").asText(),utc)+"}";
                } catch (Exception e) {
                    System.out.println("Notifikasi : "+e);
                }
            }
            return root;
        } catch (Exception e) {
            if(isi.equals("")){
                isi=e.toString();
            }
            throw e;
        } finally {
            BridgingLogAPI.catat(SISTEM,method.name(),url,kode,berhasil,mulai,request,isi);
        }
    }

    public byte[] bacaRespon(byte[] data) throws IOException {
        if(data==null){
            return new byte[0];
        }
        if((data.length>2)&&(data[0]==(byte)0x1f)&&(data[1]==(byte)0x8b)){
            try (
                GZIPInputStream gzip=new GZIPInputStream(new ByteArrayInputStream(data));
                ByteArrayOutputStream hasil=new ByteArrayOutputStream()
                ){
                byte[] buffer=new byte[4096];
                int panjang;
                while((panjang=gzip.read(buffer))>0){
                    hasil.write(buffer,0,panjang);
                }
                return hasil.toByteArray();
            }
        }
        return data;
    }
}
