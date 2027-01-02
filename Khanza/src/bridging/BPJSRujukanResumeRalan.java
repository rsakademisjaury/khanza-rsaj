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
        RUJUKAN_BELUM_TERBIT, BELUM_TERVERIFIKASI, TIDAK_DITEMUKAN, REFERENSI_DITEMUKAN
    }

    static final class Hasil {
        final Sinkron sinkron;
        final Lampiran lampiran;

        Hasil(Sinkron sinkron, Lampiran lampiran) {
            this.sinkron = sinkron;
            this.lampiran = lampiran;
        }
    }

    static Hasil periksa(Get get, String pasien, String encounterReference,
            String serviceRequestReference, String tujuan, boolean rujukanTerbit) {
        String encounter = id(encounterReference, "Encounter");
        Lampiran lampiran = rujukanTerbit ? Lampiran.BELUM_TERVERIFIKASI : Lampiran.RUJUKAN_BELUM_TERBIT;
        if (!idFhir(pasien) || encounter.isEmpty()) {
            return new Hasil(Sinkron.IDENTITAS_BELUM_SIAP, lampiran);
        }

        Set<String> resume = new LinkedHashSet<>();
        boolean hasilLengkap;
        try {
            JsonNode bundle = get.baca("/Composition?subject=" + pasien + "&encounter=" + encounter);
            if (!(jenis(bundle, "Bundle") && "searchset".equals(bundle.path("type").asText()))) {
                return new Hasil(Sinkron.BELUM_TERVERIFIKASI, lampiran);
            }
            hasilLengkap = hasilPencarianLengkap(bundle);
            for (JsonNode item : bundle.path("entry")) {
                JsonNode resource = item.path("resource");
                if (jenis(resource, "Composition") && cocok(resource.path("subject"), "Patient", pasien)
                        && cocok(resource.path("encounter"), "Encounter", encounter)
                        && resumeFinal(resource) && idFhir(resource.path("id").asText())) {
                    resume.add(resource.path("id").asText());
                }
            }
        } catch (Exception ex) {
            return new Hasil(Sinkron.BELUM_TERVERIFIKASI, lampiran);
        }

        Sinkron sinkron = resume.isEmpty()
                ? (hasilLengkap ? Sinkron.TIDAK_DITEMUKAN : Sinkron.BELUM_TERVERIFIKASI)
                : Sinkron.TERVERIFIKASI;
        String requestId = id(serviceRequestReference, "ServiceRequest");
        String tujuanId = id(tujuan, "Organization");
        if (rujukanTerbit && !requestId.isEmpty() && !tujuanId.isEmpty() && !resume.isEmpty()) {
            try {
                lampiran = cekLampiran(get, requestId, pasien, encounter, tujuanId, resume);
                if (!hasilLengkap && lampiran == Lampiran.TIDAK_DITEMUKAN) {
                    lampiran = Lampiran.BELUM_TERVERIFIKASI;
                }
            } catch (Exception ex) {
                lampiran = Lampiran.BELUM_TERVERIFIKASI;
            }
        }
        return new Hasil(sinkron, lampiran);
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

    private static Lampiran cekLampiran(Get get, String requestId, String pasien, String encounter,
            String tujuan, Set<String> resume) throws Exception {
        JsonNode request = get.baca("/ServiceRequest/" + requestId);
        if (!jenis(request, "ServiceRequest") || !requestId.equals(request.path("id").asText())
                || !cocok(request.path("subject"), "Patient", pasien)
                || !cocok(request.path("encounter"), "Encounter", encounter)) return Lampiran.BELUM_TERVERIFIKASI;
        boolean penerimaSesuai = false;
        for (JsonNode performer : request.path("performer")) {
            if (cocok(performer, "Organization", tujuan)) penerimaSesuai = true;
        }
        if (!penerimaSesuai) return Lampiran.BELUM_TERVERIFIKASI;
        if (adaReferensi(request, resume)) return Lampiran.REFERENSI_DITEMUKAN;
        boolean tautanTidakTerbaca = false;
        for (JsonNode reference : request.path("basedOn")) {
            String ref = reference.path("reference").asText();
            if (!ref.startsWith("CarePlan/")) continue;
            String planId = id(ref, "CarePlan");
            if (planId.isEmpty()) {
                tautanTidakTerbaca = true;
                continue;
            }
            JsonNode plan = get.baca("/CarePlan/" + planId);
            if (!jenis(plan, "CarePlan") || !planId.equals(plan.path("id").asText())
                    || !cocok(plan.path("subject"), "Patient", pasien)) {
                tautanTidakTerbaca = true;
                continue;
            }
            if (adaReferensi(plan, resume)) return Lampiran.REFERENSI_DITEMUKAN;
        }
        return tautanTidakTerbaca ? Lampiran.BELUM_TERVERIFIKASI : Lampiran.TIDAK_DITEMUKAN;
    }

    private static boolean adaReferensi(JsonNode resource, Set<String> resume) {
        for (JsonNode ref : resource.path("supportingInfo")) {
            String reference = ref.path("reference").asText();
            if (reference.startsWith("Composition/") && resume.contains(id(reference, "Composition"))) return true;
        }
        return false;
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
