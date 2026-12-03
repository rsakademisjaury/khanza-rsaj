package bridging;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Prosedur dengan kode bertitik dari workbook kompetensi revisi 20-06-2026. */
final class RujukanKompetensiIcd9 {
    private static final String RESOURCE = "rujukan-kompetensi-icd9-200626.tsv";
    private static Map<Integer, Map<String, String>> kelompok;

    private RujukanKompetensiIcd9() { }

    private static synchronized Map<String, String> untukKelompok(int nomor) throws IOException {
        if (kelompok == null) {
            Map<Integer, Map<String, String>> data = new LinkedHashMap<>();
            InputStream stream = RujukanKompetensiIcd9.class.getResourceAsStream(RESOURCE);
            if (stream == null) throw new IOException("Referensi ICD-9 kompetensi tidak tersedia.");
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] kolom = line.split("\t", 3);
                    data.computeIfAbsent(Integer.parseInt(kolom[0]), n -> new LinkedHashMap<>())
                            .put(kolom[1], kolom[2]);
                }
            }
            kelompok = data;
        }
        return kelompok.getOrDefault(nomor, Collections.emptyMap());
    }

    static List<Map.Entry<String, String>> cari(int nomor, String kataKunci) throws IOException {
        String kata = kataKunci.trim().toLowerCase(Locale.ROOT);
        List<Map.Entry<String, String>> hasil = new ArrayList<>();
        for (Map.Entry<String, String> tindakan : untukKelompok(nomor).entrySet()) {
            if (tindakan.getKey().contains(kata)
                    || tindakan.getValue().toLowerCase(Locale.ROOT).contains(kata)) {
                hasil.add(tindakan);
            }
        }
        return hasil;
    }

    static boolean memuat(int nomor, String kode) throws IOException {
        return untukKelompok(nomor).containsKey(kode);
    }
}
