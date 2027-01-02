package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashSet;
import java.util.Set;

/** Reads FHIR evidence using the sending organization's credentials. */
final class BPJSRujukanResumeRalan {
    private BPJSRujukanResumeRalan() { }

    interface Get {
        JsonNode baca(String path) throws Exception;
    }

    enum Sinkron {
        IDENTITAS_BELUM_SIAP, TIDAK_DITEMUKAN, TERVERIFIKASI, BELUM_TERVERIFIKASI
    }

    enum Lampiran {
        TUJUAN_BELUM_DIPILIH, RUJUKAN_BELUM_TERBIT, RUJUKAN_DIBATALKAN,
        TUJUAN_BERBEDA, BELUM_TERVERIFIKASI, TIDAK_DITEMUKAN, REFERENSI_DITEMUKAN
    }

    private static final String NOMOR_RUJUKAN = "http://sys-ids.kemkes.go.id/referral-number-satusehat";

    static final class Hasil {
        final Sinkron sinkron;
        final Lampiran lampiran;

        Hasil(Sinkron sinkron, Lampiran lampiran) {
            this.sinkron = sinkron;
            this.lampiran = lampiran;
        }
    }

    static Hasil periksa(Get get, String pasien, String encounterReference,
            String serviceRequestReference, String nomorNasional, String tujuan, boolean rujukanTerbit) {
        String encounter = id(encounterReference, "Encounter");
        String tujuanId = id(tujuan, "Organization");
        Lampiran lampiran = tujuanId.isEmpty() ? Lampiran.TUJUAN_BELUM_DIPILIH
                : rujukanTerbit ? Lampiran.BELUM_TERVERIFIKASI : Lampiran.RUJUKAN_BELUM_TERBIT;
        if (!idFhir(pasien) || encounter.isEmpty()) {
            return new Hasil(Sinkron.IDENTITAS_BELUM_SIAP, lampiran);
        }

        Set<String> resume = new LinkedHashSet<>();
        boolean hasilLengkap = false;
        try {
            JsonNode bundle = get.baca("/Composition?subject=" + pasien + "&encounter=" + encounter);
            if (jenis(bundle, "Bundle") && "searchset".equals(bundle.path("type").asText())) {
                hasilLengkap = hasilPencarianLengkap(bundle);
                for (JsonNode item : bundle.path("entry")) {
                    JsonNode resource = item.path("resource");
                    if (resumeSesuai(resource, pasien, encounter)) resume.add(resource.path("id").asText());
                }
            }
        } catch (Exception ex) {
            // Pemeriksaan lampiran masih dapat berhasil lewat rujukan terkait.
        }

        if (rujukanTerbit && !tujuanId.isEmpty()) {
            try {
                JsonNode request = cariRujukan(get, serviceRequestReference, nomorNasional, pasien, encounter);
                if (request != null) lampiran = cekLampiran(get, request, pasien, encounter, tujuanId, resume);
            } catch (Exception ex) {
                lampiran = Lampiran.BELUM_TERVERIFIKASI;
            }
        }
        Sinkron sinkron = resume.isEmpty()
                ? (hasilLengkap ? Sinkron.TIDAK_DITEMUKAN : Sinkron.BELUM_TERVERIFIKASI)
                : Sinkron.TERVERIFIKASI;
        return new Hasil(sinkron, lampiran);
    }

    static JsonNode cariRujukan(Get get, String referensi, String nasional, String pasien, String encounterRef)
            throws Exception {
        String encounter = id(encounterRef, "Encounter");
        if (!idFhir(pasien) || encounter.isEmpty()) return null;
        String requestId = id(referensi, "ServiceRequest");
        if (!requestId.isEmpty()) {
            try {
                JsonNode request = get.baca("/ServiceRequest/" + requestId);
                if (request != null && requestId.equals(request.path("id").asText())
                        && rujukanSesuai(request, pasien, encounter)
                        && (nasional.isBlank() || nomorSesuai(request, nasional))) {
                    return request;
                }
            } catch (Exception ex) {
                if (nasional.isBlank()) throw ex;
            }
        }
        if (nasional.isBlank()) return null;
        String identifier = java.net.URLEncoder.encode(NOMOR_RUJUKAN + "|" + nasional,
                java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
        JsonNode bundle = get.baca("/ServiceRequest?identifier=" + identifier);
        if (!jenis(bundle, "Bundle") || !"searchset".equals(bundle.path("type").asText())
                || !hasilPencarianLengkap(bundle)) return null;
        JsonNode hasil = null;
        for (JsonNode item : bundle.path("entry")) {
            JsonNode request = item.path("resource");
            if (rujukanSesuai(request, pasien, encounter) && nomorSesuai(request, nasional)) {
                if (hasil != null && !hasil.path("id").asText().equals(request.path("id").asText())) return null;
                hasil = request;
            }
        }
        return hasil;
    }

    private static boolean rujukanSesuai(JsonNode request, String pasien, String encounter) {
        return jenis(request, "ServiceRequest") && cocok(request.path("subject"), "Patient", pasien)
                && cocok(request.path("encounter"), "Encounter", encounter);
    }

    private static boolean nomorSesuai(JsonNode request, String nasional) {
        for (JsonNode identifier : request.path("identifier")) {
            String system = identifier.path("system").asText();
            if (NOMOR_RUJUKAN.equals(system.replaceFirst("^https://", "http://"))
                    && nasional.equals(identifier.path("value").asText())) return true;
        }
        return false;
    }

    private static boolean resumeSesuai(JsonNode resource, String pasien, String encounter) {
        return jenis(resource, "Composition") && cocok(resource.path("subject"), "Patient", pasien)
                && cocok(resource.path("encounter"), "Encounter", encounter)
                && resumeFinal(resource) && idFhir(resource.path("id").asText());
    }

    private static boolean hasilPencarianLengkap(JsonNode bundle) {
        for (JsonNode link : bundle.path("link")) {
            if ("next".equals(link.path("relation").asText())) return false;
        }
        for (JsonNode item : bundle.path("entry")) {
            if (jenis(item.path("resource"), "OperationOutcome")) return false;
        }
        JsonNode total = bundle.path("total");
        return !total.isNumber() || total.asInt() <= bundle.path("entry").size();
    }

    private static boolean resumeFinal(JsonNode resource) {
        String status = resource.path("status").asText();
        if (!"final".equals(status) && !"amended".equals(status)) return false;
        for (JsonNode coding : resource.path("type").path("coding")) {
            if ("http://loinc.org".equals(coding.path("system").asText())
                    && "88645-7".equals(coding.path("code").asText())) return true;
        }
        return false;
    }

    private static Lampiran cekLampiran(Get get, JsonNode request, String pasien, String encounter,
            String tujuan, Set<String> resume) throws Exception {
        String status = request.path("status").asText();
        if (dibatalkan(status)) return Lampiran.RUJUKAN_DIBATALKAN;
        boolean penerimaSesuai = false;
        for (JsonNode performer : request.path("performer")) {
            if (cocok(performer, "Organization", tujuan)) penerimaSesuai = true;
        }
        if (!penerimaSesuai) return Lampiran.TUJUAN_BERBEDA;
        Lampiran bukti = periksaReferensi(get, request, pasien, encounter, resume);
        if (bukti == Lampiran.REFERENSI_DITEMUKAN) return bukti;
        for (JsonNode reference : request.path("basedOn")) {
            String ref = reference.path("reference").asText();
            if (!ref.startsWith("CarePlan/")) continue;
            String planId = id(ref, "CarePlan");
            if (planId.isEmpty()) {
                bukti = Lampiran.BELUM_TERVERIFIKASI;
                continue;
            }
            JsonNode plan = get.baca("/CarePlan/" + planId);
            if (!jenis(plan, "CarePlan") || !planId.equals(plan.path("id").asText())
                    || !cocok(plan.path("subject"), "Patient", pasien)
                    || (plan.has("encounter") && !cocok(plan.path("encounter"), "Encounter", encounter))) {
                bukti = Lampiran.BELUM_TERVERIFIKASI;
                continue;
            }
            if (dibatalkan(plan.path("status").asText())) continue;
            Lampiran lampiranCarePlan = periksaReferensi(get, plan, pasien, encounter, resume);
            if (lampiranCarePlan == Lampiran.REFERENSI_DITEMUKAN) return lampiranCarePlan;
            if (lampiranCarePlan == Lampiran.BELUM_TERVERIFIKASI) bukti = lampiranCarePlan;
        }
        return bukti;
    }

    private static Lampiran periksaReferensi(Get get, JsonNode resource, String pasien, String encounter,
            Set<String> resume) {
        Lampiran hasil = Lampiran.TIDAK_DITEMUKAN;
        for (JsonNode ref : resource.path("supportingInfo")) {
            String referensi = ref.path("reference").asText();
            String composition = idBertipe(referensi, "Composition");
            String document = idBertipe(referensi, "DocumentReference");
            try {
                if (!composition.isEmpty()) {
                    if (resume.contains(composition)) return Lampiran.REFERENSI_DITEMUKAN;
                    JsonNode data = get.baca("/Composition/" + composition);
                    if (resumeSesuai(data, pasien, encounter) && composition.equals(data.path("id").asText())) {
                        resume.add(composition);
                        return Lampiran.REFERENSI_DITEMUKAN;
                    }
                } else if (!document.isEmpty()) {
                    JsonNode data = get.baca("/DocumentReference/" + document);
                    if (dokumenSesuai(data, document, pasien, encounter)) return Lampiran.REFERENSI_DITEMUKAN;
                }
            } catch (Exception ex) {
                hasil = Lampiran.BELUM_TERVERIFIKASI;
            }
        }
        return hasil;
    }

    private static boolean dokumenSesuai(JsonNode data, String id, String pasien, String encounter) {
        if (!jenis(data, "DocumentReference") || !id.equals(data.path("id").asText())
                || !"current".equals(data.path("status").asText())
                || !cocok(data.path("subject"), "Patient", pasien)) return false;
        boolean encounterSesuai = false;
        for (JsonNode referensi : data.path("context").path("encounter")) {
            if (cocok(referensi, "Encounter", encounter)) encounterSesuai = true;
        }
        if (!encounterSesuai) return false;
        for (JsonNode isi : data.path("content")) {
            JsonNode lampiran = isi.path("attachment");
            if (!lampiran.path("url").asText().isBlank() || !lampiran.path("data").asText().isBlank()) return true;
        }
        return false;
    }

    static boolean dibatalkan(String status) {
        return "revoked".equals(status) || "entered-in-error".equals(status) || "cancelled".equals(status);
    }

    private static String idBertipe(String referensi, String tipe) {
        return referensi.startsWith(tipe + "/") ? id(referensi, tipe) : "";
    }

    private static boolean jenis(JsonNode resource, String type) {
        return resource != null && type.equals(resource.path("resourceType").asText());
    }

    private static boolean cocok(JsonNode reference, String type, String id) {
        return (type + "/" + id).equals(reference.path("reference").asText());
    }

    private static String id(String reference, String type) {
        String prefix = type + "/";
        String value = reference.startsWith(prefix) ? reference.substring(prefix.length()) : reference;
        return idFhir(value) ? value : "";
    }

    private static boolean idFhir(String value) {
        return value.matches("[A-Za-z0-9.-]{1,64}");
    }
}
