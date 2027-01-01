/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package bridging;

import fungsi.akses;
import fungsi.koneksiDB;
import java.sql.Connection;
import java.sql.PreparedStatement;

/**
 *
 * @author perpustakaan
 */
public class BridgingLogAPI {
    public static void catat(String sistem,String method,String url,String kode,boolean berhasil,long mulai,String request,String response) {
        try (Connection koneksi = koneksiDB.condbTransaksi();
             PreparedStatement ps = koneksi.prepareStatement(
                    "insert into elkhanza_log_api(waktu,sistem,method,url,kode,status,durasi,request,response,nip) values(?,?,?,?,?,?,?,?,?,?)")) {
                ps.setQueryTimeout(5);
                ps.setString(1, java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Makassar"))
                        .format(java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")));
                ps.setString(2,sistem);
                ps.setString(3,method);
                ps.setString(4,teks(url,700));
                ps.setString(5,teks(kode,10));
                ps.setString(6,(berhasil==true?"Berhasil":"Gagal"));
                ps.setString(7,String.valueOf(System.currentTimeMillis()-mulai));
                ps.setString(8,teks(request,16000000));
                ps.setString(9,teks(response,16000000));
                ps.setString(10,akses.getkode());
                ps.executeUpdate();
        } catch (Exception e) {
            System.out.println("Gagal menyimpan log API rujukan: " + e.getClass().getSimpleName());
        }
    }

    public static String teks(String isi,int panjang) {
        if(isi==null){
            return "";
        }
        isi=isi.replace("\u2265",">=").replace("\u2264","<=").replaceAll("[^\\x09\\x0A\\x0D\\x20-\\x7E\\xA0-\\xFF\\u2013\\u2014\\u2018\\u2019\\u201C\\u201D\\u2022\\u2026]"," ");
        return (isi.length()>panjang?isi.substring(0,panjang):isi);
    }
}
