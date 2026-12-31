package bridging;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Referensi cadangan IGD dari workbook Rujukan Kompetensi revisi 20-06-2026. */
final class SatuSehatRujukanReferensiDiagnosis {
    private static final String BERKAS = "rujukan-igd-icd10.tsv";
    private static List<Diagnosis> katalog;

    private SatuSehatRujukanReferensiDiagnosis() {}

    static List<String[]> cari(String teks, int limit) throws IOException {
        String kata = teks.trim().toLowerCase(Locale.ROOT);
        String kodeTanpaTitik = kata.replace(".", "");
        List<Diagnosis> cocok = new ArrayList<>();
        for (Diagnosis item : katalog()) {
            if (item.kodeCari.contains(kata) || item.namaCari.contains(kata)
                    || (!kodeTanpaTitik.isEmpty() && item.kodeTanpaTitik.startsWith(kodeTanpaTitik))) {
                cocok.add(item);
            }
        }
        cocok.sort(Comparator.comparingInt(item -> item.urutan(kata, kodeTanpaTitik)));
        List<String[]> hasil = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, cocok.size()); i++) {
            Diagnosis item = cocok.get(i);
            hasil.add(new String[]{item.kode, item.nama});
        }
        return hasil;
    }

    private static synchronized List<Diagnosis> katalog() throws IOException {
        if (katalog != null) return katalog;
        InputStream sumber = SatuSehatRujukanReferensiDiagnosis.class.getResourceAsStream(BERKAS);
        if (sumber == null) throw new IOException("Berkas referensi ICD-10 IGD belum terpasang.");
        List<Diagnosis> daftar = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(sumber, StandardCharsets.UTF_8))) {
            String baris;
            while ((baris = reader.readLine()) != null) {
                int batas = baris.indexOf('\t');
                if (batas <= 0 || batas == baris.length() - 1) {
                    throw new IOException("Berkas referensi ICD-10 IGD tidak valid.");
                }
                daftar.add(new Diagnosis(baris.substring(0, batas), baris.substring(batas + 1)));
            }
        }
        if (daftar.isEmpty()) throw new IOException("Berkas referensi ICD-10 IGD kosong.");
        katalog = daftar;
        return katalog;
    }

    private static final class Diagnosis {
        private final String kode;
        private final String nama;
        private final String kodeCari;
        private final String kodeTanpaTitik;
        private final String namaCari;

        Diagnosis(String kode, String nama) {
            this.kode = kode;
            this.nama = nama;
            kodeCari = kode.toLowerCase(Locale.ROOT);
            kodeTanpaTitik = kodeCari.replace(".", "");
            namaCari = nama.toLowerCase(Locale.ROOT);
        }

        int urutan(String kata, String tanpaTitik) {
            if (kodeCari.equals(kata) || kodeTanpaTitik.equals(tanpaTitik)) return 0;
            if (kodeCari.startsWith(kata) || kodeTanpaTitik.startsWith(tanpaTitik)) return 1;
            return namaCari.startsWith(kata) ? 2 : 3;
        }
    }
}
