package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.Map;

/** The VClaim referral questionnaire uses Kemenkes administrative-area codes. */
final class BPJSRujukanJejaringRalan {
    private BPJSRujukanJejaringRalan() { }

    static Map<String, Wilayah> pilihan(JsonNode data, int panjangKode) {
        Map<String, Wilayah> hasil = new LinkedHashMap<>();
        tambah(data.path("JejaringWilayah"), panjangKode, hasil);
        return hasil;
    }

    private static void tambah(JsonNode items, int panjangKode, Map<String, Wilayah> hasil) {
        for (JsonNode item : items) {
            for (JsonNode jawaban : item.path("answerOption")) {
                JsonNode coding = jawaban.path("valueCoding");
                String kode = coding.path("code").asText().trim();
                String nama = coding.path("display").asText().trim();
                if (kode.length() == panjangKode && kode.matches("[0-9]+") && !nama.isEmpty()
                        && "http://sys-ids.kemkes.go.id/administrative-area".equals(coding.path("system").asText())) {
                    hasil.putIfAbsent(kode, new Wilayah(kode, nama));
                }
            }
            tambah(item.path("item"), panjangKode, hasil);
        }
    }

    static final class Wilayah {
        final String kode;
        final String nama;

        Wilayah(String kode, String nama) {
            this.kode = kode;
            this.nama = nama;
        }

        @Override public String toString() {
            return nama.isEmpty() ? kode : kode + " - " + nama;
        }
    }
}
