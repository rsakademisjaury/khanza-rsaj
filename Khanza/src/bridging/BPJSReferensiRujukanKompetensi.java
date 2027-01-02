package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;

final class BPJSReferensiRujukanKompetensi {
    private BPJSReferensiRujukanKompetensi() { }

    static List<Referensi> kelompok(SisruteService layanan, String diagnosis) throws Exception {
        Map<String, Referensi> sesuaiDiagnosa = referensi(layanan.getKelompokLayanan(diagnosis),
                "kelompokLayanan", new String[]{"idKelompokLayanan", "id"},
                new String[]{"namaKelompokLayanan", "kelompokLayanan", "nama", "name"});
        Map<String, Referensi> master = Collections.emptyMap();
        if (sesuaiDiagnosa.values().stream().anyMatch(item -> item.nama.isEmpty())) {
            master = referensi(layanan.getDaftarKelompokLayanan(), "kelompokLayanan",
                    new String[]{"idKelompokLayanan", "id"},
                    new String[]{"namaKelompokLayanan", "kelompokLayanan", "nama", "name"});
        }
        List<Referensi> pilihan = new ArrayList<>();
        for (Referensi item : sesuaiDiagnosa.values()) {
            if (!item.kode.matches("[1-9][0-9]{0,8}")) continue;
            Referensi label = item.nama.isEmpty() ? master.get(item.kode) : item;
            if (label != null && !label.nama.isEmpty()) pilihan.add(label);
        }
        return pilihan;
    }

    static Map<String, Referensi> prosedur(SisruteService layanan, int kelompok) throws Exception {
        Map<String, Referensi> pilihan = new LinkedHashMap<>();
        Map<String, Referensi> data = referensi(layanan.getProsedurKelompokLayanan(kelompok), "prosedur",
                new String[]{"kode", "kodeProsedur"}, new String[]{"nama", "namaProsedur"});
        for (Referensi item : data.values()) {
            if (!item.nama.isEmpty()) pilihan.putIfAbsent(normalisasiProsedur(item.kode), item);
        }
        return Collections.unmodifiableMap(pilihan);
    }

    static String normalisasiProsedur(String kode) {
        return kode.trim().replace(".", "").toUpperCase(Locale.ROOT);
    }

    static List<Referensi> subspesialis(SisruteService layanan, int idKelompok,
            String idStrata, String idSpesialis) throws Exception {
        List<Referensi> hasil = new ArrayList<>();
        JsonNode response = layanan.getSubspesialisKompetensi(idKelompok, idStrata, idSpesialis);
        for (JsonNode item : daftar(data(response), "list", "subspesialis")) {
            String id = field(item, "idSubspesialis", "id");
            String nama = field(item, "namaSubspesialis", "nama");
            String poli = field(item, "kodepolirujuk");
            if (!id.isEmpty() && !nama.isEmpty() && !poli.isEmpty()) hasil.add(new Referensi(id, nama, poli));
        }
        return hasil;
    }

    private static Map<String, Referensi> referensi(JsonNode response, String jenis, String[] kode, String[] nama) {
        Map<String, Referensi> hasil = new LinkedHashMap<>();
        for (JsonNode item : daftar(data(response), "list", jenis)) {
            String id = field(item, kode);
            if (!id.isEmpty()) hasil.putIfAbsent(id, new Referensi(id, field(item, nama)));
        }
        return hasil;
    }

    static Hasil ambil(SisruteService layanan, String diagnosis, int id, List<String> prosedur) throws Exception {
        Referensi strata = strataUntukRalan(layanan, diagnosis, id, prosedur);
        Hasil hasil = new Hasil(id, strata);
        try {
            hasil.daftarSpesialis = spesialis(layanan.getSpesialisKompetensi(id, strata.kode));
        } catch (Exception ex) {
            hasil.kendalaSpesialis = ex;
        }
        return hasil;
    }

    static Referensi strataUntukRalan(SisruteService layanan, String diagnosis, int id,
            List<String> prosedur) throws Exception {
        Referensi strata = null;
        for (String kode : prosedur.isEmpty() ? java.util.Collections.singletonList("") : prosedur) {
            JsonNode responseStrata = layanan.getStrataLayanan(diagnosis, kode, id);
            Referensi kandidat = strata(layanan, responseStrata);
            if (strata != null && !strata.kode.equals(kandidat.kode)) {
                throw new IllegalStateException("Tindakan yang dipilih menghasilkan strata berbeda. Tinjau pilihan tindakan.");
            }
            strata = kandidat;
        }

        return strata;
    }

    static List<Referensi> spesialisTujuan(SisruteService layanan) throws Exception {
        JsonNode daftar = data(layanan.getSpesialisTujuanRalan());
        if (!daftar.isArray()) throw new IllegalStateException("Daftar Spesialis Tujuan BPJS tidak valid.");
        Map<String, Referensi> unik = new java.util.LinkedHashMap<>();
        for (JsonNode item : daftar) {
            String kode = field(item, "kodeSpesialis");
            String nama = field(item, "namaSpesialis");
            if (!kode.isEmpty() && !nama.isEmpty())
                unik.putIfAbsent(kode.toUpperCase(Locale.ROOT), new Referensi(kode, nama));
        }
        if (unik.isEmpty()) throw new IllegalStateException("BPJS belum mengembalikan Spesialis Tujuan.");
        return new java.util.ArrayList<>(unik.values());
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
        List<Referensi> daftarSpesialis = java.util.Collections.emptyList();
        Exception kendalaSpesialis;

        Hasil(int idKelompok, Referensi strata) {
            this.idKelompok = idKelompok;
            this.strata = strata;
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

    private static Referensi strata(SisruteService layanan, JsonNode response) throws Exception {
        String[] kode = {"idStrata", "id", "kodeStrata", "kode"};
        String[] nama = {"namaStrata", "strata", "nama", "name"};
        Map<String, Referensi> hasil = referensi(response, "strata", kode, nama);
        if (hasil.size() != 1) {
            throw new IllegalStateException(hasil.isEmpty()
                    ? "BPJS belum mengembalikan strata untuk kriteria ini."
                    : "BPJS mengembalikan beberapa strata untuk kriteria yang dipilih.");
        }
        Referensi strata = hasil.values().iterator().next();
        if (!strata.nama.isEmpty()) return strata;
        Referensi label = referensi(layanan.getDaftarStrata(), "strata", kode, nama).get(strata.kode);
        if (label == null || label.nama.isEmpty()) {
            throw new IllegalStateException("Nama strata belum tersedia pada referensi BPJS.");
        }
        return label;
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

    static final class Referensi {
        final String kode;
        final String nama;
        final String kodePoli;

        Referensi(String kode, String nama) {
            this(kode, nama, "");
        }

        Referensi(String kode, String nama, String kodePoli) {
            this.kode = kode;
            this.nama = nama;
            this.kodePoli = kodePoli;
        }

        int idKelompok() {
            return Integer.parseInt(kode);
        }

        @Override public String toString() {
            return nama;
        }
    }
}

