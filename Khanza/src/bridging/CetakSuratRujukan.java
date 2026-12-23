package bridging;

import fungsi.akses;
import fungsi.koneksiDB;
import java.awt.Desktop;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Surat pengantar dan resume untuk satu nomor rujukan atau satu draf SATUSEHAT final. */
public final class CetakSuratRujukan {
    private static final String TEMPLATE = "report/html/template_rujukan_satusehat.html";
    private static final Pattern TEMPAT_ISIAN = Pattern.compile("%([A-Z][A-Z_]+)%");
    private static final DateTimeFormatter TANGGAL = DateTimeFormatter.ofPattern("d MMMM uuuu",
            Locale.forLanguageTag("id-ID"));

    private CetakSuratRujukan() { }

    public static void bukaBpjs(String nomor) throws Exception {
        Map<String, String> isi;
        try (Connection db = koneksiDB.condbTransaksi()) {
            isi = bacaBpjs(db, nomor);
        }
        tampil(isi);
    }

    static Map<String, String> bacaBpjs(Connection db, String nomor) throws SQLException {
        Map<String, String> isi = isiAwal(false);
        String sql = "select s.no_rawat,b.no_rujukan,b.no_sep,b.tglRujukan,b.ppkDirujuk,b.nm_ppkDirujuk,"
                + "b.diagRujukan,b.nama_diagRujukan,b.catatan,b.tipeRujukan,"
                + "ss.no_rujukan_satusehat,ss.kdppk_satusehat_tujuan,ss.keterangan_rujukan,f.kd_dokter_rs "
                + "from bridging_rujukan_bpjs b join bridging_sep s on s.no_sep=b.no_sep "
                + "left join bridging_rujukan_satusehat ss on ss.no_rujukan=b.no_rujukan "
                + "left join bridging_rujukan_satusehat_form f on f.no_rujukan_bpjs=b.no_rujukan "
                + "where b.no_rujukan=?";
        String rawat, kodeOrganisasi, alasan, tanggal, dokter;
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setString(1, nomor);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("Data rujukan aktif tidak ditemukan.");
                aturJenis(isi, teks(rs.getString("tipeRujukan")).startsWith("2"));
                rawat = rs.getString("no_rawat");
                tanggal = rs.getString("tglRujukan");
                dokter = rs.getString("kd_dokter_rs");
                isi.put("SSR", rs.getString("no_rujukan_satusehat"));
                isi.put("RUJUKAN_BPJS", rs.getString("no_rujukan"));
                isi.put("SEP", rs.getString("no_sep"));
                isi.put("KODE_TUJUAN", rs.getString("ppkDirujuk"));
                isi.put("TUJUAN", rs.getString("nm_ppkDirujuk"));
                kodeOrganisasi = rs.getString("kdppk_satusehat_tujuan");
                isi.put("DIAGNOSIS", gabung(" - ", rs.getString("diagRujukan"), rs.getString("nama_diagRujukan")));
                alasan = isiPertama(rs.getString("keterangan_rujukan"), rs.getString("catatan"));
            }
        }
        StringBuilder kriteria = new StringBuilder();
        for (BPJSDataRujukanTersimpan.Kriteria k : BPJSDataRujukanTersimpan.kriteria(db, nomor)) {
            if (kriteria.length() > 0) kriteria.append('\n');
            kriteria.append(k.pertanyaan).append(": ").append(k.jawaban);
        }
        isi.put("KRITERIA", gabung("\n", alasan, kriteria.toString()));
        isi.put("TANGGAL", formatTanggal(tanggal));
        isiPasienDanKlinis(db, isi, rawat, tanggal, dokter, null);
        isiTujuan(db, isi, kodeOrganisasi);
        return isi;
    }

    public static void bukaSatusehat(String rawat, SatuSehatRujukanIGDRanapDraft draf, String dokter, String sep)
            throws Exception {
        String nomor = draf.get("national_referral_number");
        if (nomor.isEmpty()) throw new IllegalArgumentException("Nomor Rujukan Nasional belum terbit.");
        Map<String, String> isi = isiAwal(false);
        String tanggal = draf.get("referral_authored_on");
        try {
            tanggal = java.time.OffsetDateTime.parse(tanggal)
                    .atZoneSameInstant(java.time.ZoneId.of("Asia/Makassar")).toLocalDate().toString();
        } catch (java.time.format.DateTimeParseException ex) {
            // Draf lama dapat menyimpan tanggal tanpa jam atau zona.
        }
        isi.put("SSR", nomor);
        isi.put("SEP", sep);
        isi.put("TANGGAL", formatTanggal(tanggal));
        isi.put("KODE_TUJUAN", draf.get("selected_org_id"));
        isi.put("TUJUAN", draf.get("selected_org_name"));
        isi.put("DIAGNOSIS", gabung("\n",
                gabung(" - ", draf.get("diagnosis_code"), draf.get("diagnosis_name")),
                gabung(" - ", draf.get("secondary_diagnosis_code"), draf.get("secondary_diagnosis_name"))));
        StringBuilder kriteria = new StringBuilder(draf.get("reason"));
        String kriteriaJson = draf.get("criteria_state_json");
        if (!kriteriaJson.isEmpty()) {
            com.fasterxml.jackson.databind.JsonNode item = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(kriteriaJson);
            if (item != null && item.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode bagian : item) {
                    String jawaban = teks(bagian.path("answer").asText());
                    String pertanyaan = teks(bagian.path("text").asText());
                    if (jawaban.isEmpty() || pertanyaan.isEmpty()) continue;
                    if (kriteria.length() > 0) kriteria.append('\n');
                    kriteria.append(pertanyaan).append(": ").append(jawaban);
                }
            }
        }
        isi.put("KRITERIA", kriteria.toString());
        try (Connection db = koneksiDB.condbTransaksi()) {
            isiPasienDanKlinis(db, isi, rawat, tanggal, "", draf.jenis);
            isi.put("DOKTER", isiPertama(dokter, isi.get("DOKTER")));
            isi.put("JAMINAN", isiPertama(draf.get("bpjs_card_number"), isi.get("JAMINAN")));
            isi.put("ALERGI", isiPertama(draf.get("allergies"), isi.get("ALERGI")));
            isi.put("TD", isiPertama(draf.get("blood_pressure"), isi.get("TD")));
            isi.put("SUHU", isiPertama(draf.get("temperature"), isi.get("SUHU")));
            isi.put("NADI", isiPertama(draf.get("pulse"), isi.get("NADI")));
            isi.put("NAPAS", isiPertama(draf.get("respiratory_rate"), isi.get("NAPAS")));
            isi.put("KESADARAN", isiPertama(draf.get("consciousness"), isi.get("KESADARAN")));
            isi.put("TERAPI", isiPertama(draf.get("therapy"), isi.get("TERAPI")));
            isi.put("TINDAKAN", isiPertama(draf.get("procedures"), isi.get("TINDAKAN")));
            isi.put("KELUHAN", isiPertama(isi.get("KELUHAN"), draf.get("clinical")));
            isiTujuan(db, isi, draf.get("selected_org_id"));
            tampil(isi);
        }
    }

    public static void bukaFolio(String rawat, boolean balik, String nomorBpjs, String tanggal,
            String tujuan, String diagnosa, String terapi, String tindakLanjut, String kodeDokter)
            throws Exception {
        Map<String, String> isi = isiAwal(balik);
        isi.put("TANGGAL", formatTanggal(tanggal));
        isi.put("TUJUAN", tujuan);
        isi.put("DIAGNOSIS", diagnosa);
        isi.put("TINDAK_LANJUT", tindakLanjut);
        try (Connection db = koneksiDB.condbTransaksi()) {
            String organisasi = "";
            if (!teks(nomorBpjs).isEmpty()) {
                try (PreparedStatement ps = db.prepareStatement(
                        "select b.no_sep,b.ppkDirujuk,b.nm_ppkDirujuk,b.catatan,ss.no_rujukan_satusehat,"
                        + "ss.kdppk_satusehat_tujuan from bridging_rujukan_bpjs b "
                        + "join bridging_sep s on s.no_sep=b.no_sep "
                        + "left join bridging_rujukan_satusehat ss on ss.no_rujukan=b.no_rujukan "
                        + "where b.no_rujukan=? and s.no_rawat=?")) {
                    ps.setString(1, nomorBpjs);
                    ps.setString(2, rawat);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("Rujukan BPJS tidak cocok dengan kunjungan ini.");
                        isi.put("RUJUKAN_BPJS", nomorBpjs);
                        isi.put("SEP", rs.getString(1));
                        isi.put("KODE_TUJUAN", rs.getString(2));
                        isi.put("TUJUAN", isiPertama(rs.getString(3), tujuan));
                        isi.put("KRITERIA", rs.getString(4));
                        isi.put("SSR", rs.getString(5));
                        organisasi = rs.getString(6);
                    }
                }
            }
            isiPasienDanKlinis(db, isi, rawat, tanggal, kodeDokter, null);
            if (!teks(terapi).isEmpty()) isi.put("TERAPI", terapi);
            isiTujuan(db, isi, organisasi);
            tampil(isi);
        }
    }

    private static Map<String, String> isiAwal(boolean balik) {
        Map<String, String> isi = new LinkedHashMap<>();
        aturJenis(isi, balik);
        isi.put("ASAL", akses.getnamars());
        isi.put("KODE_ASAL", akses.getkodeppkbpjs());
        isi.put("ALAMAT_ASAL", akses.getalamatrs());
        isi.put("KOTA", akses.getkabupatenrs());
        return isi;
    }

    private static void aturJenis(Map<String, String> isi, boolean balik) {
        isi.put("JENIS", balik ? "Rujuk Balik" : "Rujukan");
        isi.put("JUDUL_SURAT", balik ? "SURAT PENGANTAR RUJUK BALIK" : "SURAT PENGANTAR RUJUKAN");
        isi.put("JUDUL_RESUME", balik ? "DATA MEDIS (RESUME KLINIS) PASIEN RUJUK BALIK"
                : "DATA MEDIS (RESUME KLINIS) PASIEN RUJUKAN");
    }

    private static void isiPasienDanKlinis(Connection db, Map<String, String> isi, String rawat,
            String tanggal, String kodeDokter, SatuSehatRujukanIGDRanapDraft.Jenis jenis) throws SQLException {
        String batas = tanggalIso(tanggal);
        String status;
        String sql = "select r.no_rkm_medis,r.umurdaftar,r.sttsumur,r.status_lanjut,"
                + "p.nm_pasien,p.jk,p.alamat,d.nm_dokter,coalesce(nullif(s.no_kartu,''),p.no_peserta) no_kartu from reg_periksa r "
                + "join pasien p on p.no_rkm_medis=r.no_rkm_medis "
                + "left join dokter d on d.kd_dokter=coalesce(nullif(?,''),r.kd_dokter) "
                + "left join bridging_sep s on s.no_rawat=r.no_rawat and s.no_sep=? where r.no_rawat=?";
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setString(1, teks(kodeDokter));
            ps.setString(2, teks(isi.get("SEP")));
            ps.setString(3, rawat);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("Kunjungan pasien tidak ditemukan.");
                status = teks(rs.getString("status_lanjut"));
                isi.put("RM", rs.getString("no_rkm_medis"));
                isi.put("UMUR", gabung(" ", rs.getString("umurdaftar"), rs.getString("sttsumur")));
                isi.put("PASIEN", rs.getString("nm_pasien"));
                String jk = rs.getString("jk");
                isi.put("JK", "L".equals(jk) ? "Laki-laki" : "P".equals(jk) ? "Perempuan" : "");
                isi.put("ALAMAT_PASIEN", rs.getString("alamat"));
                isi.put("DOKTER", rs.getString("nm_dokter"));
                isi.put("JAMINAN", rs.getString("no_kartu"));
            }
        }
        boolean ranap = jenis == null ? "Ranap".equalsIgnoreCase(status) : jenis == SatuSehatRujukanIGDRanapDraft.Jenis.RANAP;
        if (!isiPemeriksaan(db, isi, rawat, batas, ranap)) {
            isiPemeriksaan(db, isi, rawat, batas, !ranap);
        }
        String penilaian = jenis == SatuSehatRujukanIGDRanapDraft.Jenis.IGD ? "penilaian_medis_igd"
                : ranap ? "penilaian_medis_ranap" : "penilaian_medis_ralan";
        isiPenilaianAwal(db, isi, rawat, batas, penilaian);
        isi.put("PENUNJANG", gabung("\n",
                daftar(db, "select concat('Lab: ',t.Pemeriksaan,' — ',d.nilai,"
                        + "case when coalesce(t.satuan,'')='' then '' else concat(' ',t.satuan) end) "
                        + "from detail_periksa_lab d join template_laboratorium t on t.id_template=d.id_template "
                        + "where d.no_rawat=? and d.tgl_periksa<=? and ifnull(d.nilai,'')<>'' "
                        + "order by d.tgl_periksa,d.jam,d.id_template", rawat, batas),
                daftar(db, "select concat('Radiologi: ',hasil) from hasil_radiologi "
                        + "where no_rawat=? and tgl_periksa<=? and ifnull(hasil,'')<>'' order by tgl_periksa,jam",
                        rawat, batas)));
        isi.put("TERAPI", daftar(db, "select concat(b.nama_brng,' — ',sum(o.jml),' ',ifnull(s.satuan,'')) "
                + "from detail_pemberian_obat o join databarang b on b.kode_brng=o.kode_brng "
                + "left join kodesatuan s on s.kode_sat=b.kode_sat where o.no_rawat=? and o.tgl_perawatan<=? "
                + "group by b.kode_brng,b.nama_brng,s.satuan having sum(o.jml)>0 order by b.nama_brng,b.kode_brng",
                rawat, batas));
        isi.put("TINDAKAN", daftar(db, "select concat(p.kode,' — ',d.deskripsi_panjang) "
                + "from prosedur_pasien p join icd9 d on d.kode=p.kode "
                + "where p.no_rawat=? order by p.status,p.prioritas,p.kode", rawat));
    }

    private static boolean isiPemeriksaan(Connection db, Map<String, String> isi, String rawat,
            String batas, boolean ranap) throws SQLException {
        String sql = "select keluhan,pemeriksaan,alergi,tensi,nadi,suhu_tubuh,respirasi,gcs,kesadaran from "
                + (ranap ? "pemeriksaan_ranap" : "pemeriksaan_ralan")
                + " where no_rawat=? and tgl_perawatan<=? order by tgl_perawatan desc,jam_rawat desc,nip limit 1";
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setString(1, rawat);
            ps.setString(2, batas);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return false;
                isi.put("KELUHAN", rs.getString("keluhan"));
                isi.put("KELAINAN", rs.getString("pemeriksaan"));
                isi.put("ALERGI", rs.getString("alergi"));
                isi.put("TD", rs.getString("tensi"));
                isi.put("NADI", rs.getString("nadi"));
                isi.put("SUHU", rs.getString("suhu_tubuh"));
                isi.put("NAPAS", rs.getString("respirasi"));
                isi.put("GCS", rs.getString("gcs"));
                isi.put("KESADARAN", rs.getString("kesadaran"));
                return true;
            }
        }
    }

    private static void isiPenilaianAwal(Connection db, Map<String, String> isi, String rawat,
            String batas, String tabel) throws SQLException {
        try (PreparedStatement ps = db.prepareStatement("select keadaan,alergi,kesadaran from " + tabel
                + " where no_rawat=? and cast(tanggal as date)<=? order by tanggal desc limit 1")) {
            ps.setString(1, rawat);
            ps.setString(2, batas);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    isi.put("KEADAAN_UMUM", rs.getString(1));
                    isi.put("ALERGI", isiPertama(isi.get("ALERGI"), rs.getString(2)));
                    isi.put("KESADARAN", isiPertama(isi.get("KESADARAN"), rs.getString(3)));
                }
            }
        } catch (SQLException ex) {
            if (!"42S02".equals(ex.getSQLState())) throw ex;
        }
    }

    private static String daftar(Connection db, String sql, String... parameter) throws SQLException {
        Set<String> baris = new LinkedHashSet<>();
        try (PreparedStatement ps = db.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) ps.setString(i + 1, parameter[i]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String nilai = teks(rs.getString(1));
                    if (!nilai.isEmpty()) baris.add(nilai);
                }
            }
        }
        return String.join("\n", baris);
    }

    private static void isiTujuan(Connection db, Map<String, String> isi, String organisasi) throws SQLException {
        String kode = teks(isi.get("KODE_TUJUAN"));
        String org = teks(organisasi);
        if (org.startsWith("Organization/")) org = org.substring("Organization/".length());
        if (org.isEmpty() && kode.isEmpty()) return;
        // Tanpa Org ID, gunakan kode BPJS hanya bila cocok ke persis satu faskes.
        try (PreparedStatement ps = db.prepareStatement(
                "select nm_ppk,alamat_ppk from master_faskes_rujukan where "
                + (org.isEmpty() ? "kd_ppk=?" : "kode_faskes_satusehat=?") + " limit 2")) {
            ps.setString(1, org.isEmpty() ? kode : org);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return;
                String nama = rs.getString(1);
                String alamat = rs.getString(2);
                if (rs.next()) return;
                isi.put("TUJUAN", isiPertama(isi.get("TUJUAN"), nama));
                isi.put("ALAMAT_TUJUAN", alamat);
            }
        } catch (SQLException ex) {
            if (!"42S02".equals(ex.getSQLState())) throw ex;
        }
    }

    private static String tanggalIso(String nilai) {
        String teks = teks(nilai);
        return teks.length() >= 10 && teks.substring(0, 10).matches("\\d{4}-\\d{2}-\\d{2}")
                ? teks.substring(0, 10) : "9999-12-31";
    }

    private static String formatTanggal(String nilai) {
        String iso = tanggalIso(nilai);
        return "9999-12-31".equals(iso) ? "" : LocalDate.parse(iso).format(TANGGAL);
    }

    static String render(String template, Map<String, String> isi) {
        StringBuilder output = new StringBuilder();
        Matcher matcher = TEMPAT_ISIAN.matcher(template);
        while (matcher.find()) {
            String field = matcher.group(1);
            String text = "BAGIAN_TINDAK_LANJUT".equals(field)
                    ? ("Rujuk Balik".equals(isi.get("JENIS"))
                            ? "<tr class=\"judul-bagian\"><th>IX</th><th colspan=\"2\">Rencana Tindak Lanjut Pengobatan dan Perawatan</th></tr>"
                              + "<tr><td></td><td colspan=\"2\" class=\"isi-bagian\">" + html(isi.get("TINDAK_LANJUT")) + "</td></tr>"
                            : "")
                    : html(isi.get(field));
            matcher.appendReplacement(output, Matcher.quoteReplacement(text));
        }
        matcher.appendTail(output);
        return output.toString();
    }

    private static String html(String nilai) {
        String teks = teks(nilai);
        if (teks.isEmpty()) return "—";
        return teks.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;").replace("%", "&#37;");
    }

    private static void tampil(Map<String, String> isi) throws IOException {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            throw new IOException("Pembuka browser lokal tidak tersedia.");
        }
        String template;
        try (InputStream input = CetakSuratRujukan.class.getResourceAsStream("/" + TEMPLATE)) {
            template = input == null ? Files.readString(Path.of(TEMPLATE), StandardCharsets.UTF_8)
                    : new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        Path folder = Files.createTempDirectory("surat-rujukan-");
        Path file = folder.resolve("surat-rujukan.html");
        folder.toFile().deleteOnExit();
        file.toFile().deleteOnExit();
        try {
            Files.writeString(file, render(template, isi), StandardCharsets.UTF_8);
            Desktop.getDesktop().browse(file.toUri());
        } catch (IOException | RuntimeException ex) {
            try {
                Files.deleteIfExists(file);
                Files.deleteIfExists(folder);
            } catch (IOException bersih) {
                ex.addSuppressed(bersih);
            }
            throw ex;
        }
    }

    private static String gabung(String pemisah, String... nilai) {
        java.util.StringJoiner hasil = new java.util.StringJoiner(pemisah);
        for (String item : nilai) {
            String bersih = teks(item);
            if (!bersih.isEmpty()) hasil.add(bersih);
        }
        return hasil.toString();
    }

    private static String isiPertama(String utama, String cadangan) {
        return teks(utama).isEmpty() ? teks(cadangan) : teks(utama);
    }

    private static String teks(String nilai) {
        return nilai == null ? "" : nilai.trim();
    }
}
