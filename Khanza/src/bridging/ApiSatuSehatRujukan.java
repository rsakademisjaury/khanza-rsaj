package bridging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fungsi.koneksiDB;

final class ApiSatuSehatRujukan {
    private static final TransportRujukanElkhanza transport = new TransportRujukanElkhanza();
    private final ObjectMapper mapper = new ObjectMapper();
    String pesan = "";
    boolean terputus;
    boolean catatlog = true;

    JsonNode kirim(String method, String alamat, String json) {
        pesan = "";
        terputus = false;
        long mulai = System.currentTimeMillis();
        String url = koneksiDB.URLFHIRSATUSEHAT();
        url = (url == null ? "" : url.trim().replaceAll("/+$", "")) + alamat;
        String body = "";
        int status = 0;
        boolean berhasil = false;
        try {
            java.net.http.HttpResponse<String> respons = transport.kirim(
                    method, url, "GET".equals(method) || json == null || json.isEmpty() ? null : json,
                    "PATCH".equals(method) ? "application/json-patch+json" : "application/json");
            status = respons.statusCode();
            body = respons.body();
            JsonNode root = body == null || body.isEmpty() ? mapper.createObjectNode() : mapper.readTree(body);
            for (JsonNode issue : root.path("issue")) {
                String severity = issue.path("severity").asText();
                if ("error".equals(severity) || "fatal".equals(severity)) {
                    pesan += pesanIssue(issue, severity) + " ";
                }
            }
            berhasil = status >= 200 && status < 300 && pesan.trim().isEmpty();
            if (berhasil) return root;
            if (pesan.trim().isEmpty()) pesan = "SATUSEHAT mengembalikan HTTP " + status + ".";
        } catch (Exception ex) {
            terputus = true;
            pesan = "Hasil permintaan SATUSEHAT belum dapat dikonfirmasi.";
            if (body == null || body.isEmpty()) body = ex.getClass().getSimpleName();
        } finally {
            if (catatlog || !berhasil) {
                BridgingLogAPI.catat("Satu Sehat", method, url, String.valueOf(status), berhasil, mulai, json, body);
            }
        }
        return null;
    }

    private static String pesanIssue(JsonNode issue, String severity) {
        String rincian = issue.path("details").path("text").textValue();
        if (rincian == null || rincian.trim().isEmpty()) {
            rincian = issue.path("diagnostics").textValue();
        }
        if (rincian == null || rincian.trim().isEmpty()) {
            return "SATUSEHAT mengembalikan OperationOutcome dengan tingkat " + severity + ".";
        }
        return rincian.trim();
    }
}
