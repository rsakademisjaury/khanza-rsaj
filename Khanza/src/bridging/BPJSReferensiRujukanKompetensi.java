package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class BPJSReferensiRujukanKompetensi {
    private BPJSReferensiRujukanKompetensi() { }

    static Hasil ambil(SisruteService layanan, String diagnosis,
            SatuSehatRujukanKompetensiData.Kelompok pilihan, List<String> prosedur) throws Exception {
        for (String kode : prosedur) {
            if (!RujukanKompetensiIcd9.memuat(pilihan.nomorWorkbook, kode)) {
                throw new IllegalArgumentException("Tindakan ICD-9 " + kode
                        + " tidak tercantum pada kelompok yang dipilih.");
            }
        }
        JsonNode kelompok = layanan.getKelompokLayanan(diagnosis);
        int id = idKelompok(kelompok, pilihan);
        JsonNode responseStrata = null;
        Referensi strata = null;
        for (String kode : prosedur.isEmpty() ? java.util.Collections.singletonList("") : prosedur) {
            responseStrata = layanan.getStrataLayanan(diagnosis, kode, id);
            Referensi kandidat = strata(responseStrata);
            if (strata != null && !strata.kode.equals(kandidat.kode)) {
                throw new IllegalStateException("Tindakan yang dipilih menghasilkan strata berbeda. Tinjau pilihan tindakan.");
            }
            strata = kandidat;
        }

        Hasil hasil = new Hasil(id, strata, kelompok, responseStrata);
        try {
            hasil.responseSpesialis = layanan.getSpesialisKompetensi(id, strata.kode);
            hasil.daftarSpesialis = spesialis(hasil.responseSpesialis);
        } catch (Exception ex) {
            hasil.kendalaSpesialis = ex;
        }
        return hasil;
    }

    static Referensi pilihanSpesialis(List<Referensi> daftar, String kodePoli, String namaPoli) {
        if (daftar.size() == 1) return daftar.get(0);
        for (Referensi item : daftar) {
            if (item.kode.equalsIgnoreCase(kodePoli)) return item;
        }
        Referensi cocokNama = null;
        String nama = namaPoli(namaPoli);
        for (Referensi item : daftar) {
            if (!nama.isEmpty() && nama.equals(namaPoli(item.nama))) {
                if (cocokNama != null && !cocokNama.kode.equals(item.kode)) return null;
                cocokNama = item;
            }
        }
        return cocokNama;
    }

    private static String namaPoli(String nama) {
        return Normalizer.normalize(nama, Normalizer.Form.NFKC).trim().toLowerCase(Locale.ROOT)
                .replaceFirst("^(poli(?:klinik)?|spesialis)\\s+", "")
                .replaceAll("\\s+", " ");
    }

    static final class Hasil {
        final int idKelompok;
        final Referensi strata;
        final JsonNode responseKelompok, responseStrata;
        JsonNode responseSpesialis;
        List<Referensi> daftarSpesialis = java.util.Collections.emptyList();
        Exception kendalaSpesialis;

        Hasil(int idKelompok, Referensi strata, JsonNode responseKelompok, JsonNode responseStrata) {
            this.idKelompok = idKelompok;
            this.strata = strata;
            this.responseKelompok = responseKelompok;
            this.responseStrata = responseStrata;
        }
    }

    static JsonNode data(JsonNode response) {
        if (response == null || response.isNull()) {
            throw new IllegalStateException("BPJS belum mengembalikan data referensi.");
        }
        JsonNode metadata = response.has("metaData") ? response.path("metaData") : response.path("metadata");
        if (!metadata.isMissingNode() && !"200".equals(metadata.path("code").asText())) {
            String pesan = metadata.path("message").asText().trim();
            throw new IllegalStateException(pesan.isEmpty() ? "Referensi ditolak BPJS." : pesan);
        }
        return response.has("response") ? response.path("response") : response;
    }

    static int idKelompok(JsonNode response, SatuSehatRujukanKompetensiData.Kelompok pilihan) {
        String nama = namaKelompok(pilihan.nama);
        int id = 0;
        for (JsonNode baris : daftar(data(response), "kelompokLayanan", "list")) {
            if (!nama.equals(namaKelompok(field(baris, "namaKelompokLayanan", "kelompokLayanan", "nama", "name")))) {
                continue;
            }
            String nilai = field(baris, "idKelompokLayanan", "id");
            if (!nilai.matches("[1-9][0-9]{0,8}")) continue;
            int kandidat = Integer.parseInt(nilai);
            if (id != 0 && id != kandidat) {
                throw new IllegalStateException("Referensi BPJS mengembalikan beberapa ID untuk " + pilihan.nama + ".");
            }
            id = kandidat;
        }
        if (id == 0) throw new IllegalStateException("ID BPJS belum ditemukan untuk " + pilihan.nama + ".");
        return id;
    }

    static Referensi strata(JsonNode response) {
        Referensi hasil = null;
        for (JsonNode baris : daftar(data(response), "strata", "list")) {
            String kode = field(baris, "idStrata", "id", "kodeStrata", "kode");
            String nama = field(baris, "namaStrata", "strata", "nama", "name");
            if (kode.isEmpty() || nama.isEmpty()) continue;
            Referensi kandidat = new Referensi(kode, nama);
            if (hasil != null && !hasil.kode.equals(kandidat.kode)) {
                throw new IllegalStateException("BPJS mengembalikan beberapa strata untuk kriteria yang dipilih.");
            }
            hasil = kandidat;
        }
        if (hasil == null) throw new IllegalStateException("Referensi BPJS belum mengembalikan kode dan nama strata.");
        return hasil;
    }

    static List<Referensi> spesialis(JsonNode response) {
        java.util.LinkedHashMap<String, Referensi> hasil = new java.util.LinkedHashMap<>();
        tambahSpesialis(data(response), hasil);
        if (hasil.isEmpty()) throw new IllegalStateException("BPJS belum mengembalikan daftar spesialis untuk kelompok dan strata ini.");
        return new ArrayList<>(hasil.values());
    }

    private static void tambahSpesialis(JsonNode node, Map<String, Referensi> hasil) {
        if (node.isArray()) {
            for (JsonNode baris : node) tambahSpesialis(baris, hasil);
            return;
        }
        if (!node.isObject()) return;
        String kode = field(node, "kodeSpesialis", "kdSpesialis", "kode", "code", "idSpesialis", "id");
        String nama = field(node, "namaSpesialis", "nmSpesialis", "spesialis", "nama", "name", "display");
        if (!kode.isEmpty() && !nama.isEmpty()) {
            hasil.putIfAbsent(kode.toUpperCase(Locale.ROOT), new Referensi(kode, nama));
            return;
        }
        java.util.Iterator<Map.Entry<String, JsonNode>> properti = node.fields();
        while (properti.hasNext()) {
            Map.Entry<String, JsonNode> item = properti.next();
            switch (item.getKey().toLowerCase(Locale.ROOT)) {
                case "respons": case "response": case "data": case "items": case "list":
                case "spesialis": case "listspesialis": case "daftarspesialis": case "spesialistik":
                    tambahSpesialis(item.getValue(), hasil);
                    break;
                default:
                    break;
            }
        }
    }

    static String field(JsonNode node, String... keys) {
        for (String key : keys) {
            java.util.Iterator<Map.Entry<String, JsonNode>> entries = node.fields();
            while (entries.hasNext()) {
                Map.Entry<String, JsonNode> entry = entries.next();
                JsonNode value = entry.getValue();
                if (key.equalsIgnoreCase(entry.getKey()) && (value.isTextual() || value.isIntegralNumber())) {
                    String text = value.asText().trim();
                    if (!text.isEmpty()) return text;
                }
            }
        }
        return "";
    }

    private static Iterable<JsonNode> daftar(JsonNode data, String... keys) {
        if (data.isArray()) return data;
        for (String key : keys) {
            JsonNode value = data.path(key);
            if (value.isArray()) return value;
            if (value.isObject()) return java.util.Collections.singletonList(value);
        }
        return java.util.Collections.singletonList(data);
    }

    private static String namaKelompok(String nama) {
        return Normalizer.normalize(nama, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceFirst("^kelompok\\s+layanan\\s+", "")
                .replace(" dan ", " ").replace(" and ", " ")
                .replace("pernafasan", "pernapasan")
                .replace("hepatobiliar", "hepatobilier")
                .replace("rekontruksi", "rekonstruksi")
                .replace("rhematologi", "rheumatologi")
                .replace("syaraf", "saraf")
                .replace("neurosain", "neuroscience")
                .replace("endocrine", "endokrin")
                .replace("nutrition", "nutrisi")
                .replace("metabolic", "metabolik")
                .replaceAll("[^a-z0-9]", "");
    }

    static final class Referensi {
        final String kode;
        final String nama;

        Referensi(String kode, String nama) {
            this.kode = kode;
            this.nama = nama;
        }

        @Override public String toString() {
            return nama;
        }
    }
}
