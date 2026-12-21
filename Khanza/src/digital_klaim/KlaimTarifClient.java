package digital_klaim;

import bridging.ApiINACBG;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.apache.http.params.CoreConnectionPNames;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read-only adapter: reuse credentials, endpoint and transport of ApiINACBG. */
final class KlaimTarifClient {
    interface Client { BigDecimal get(String sep) throws Exception; }

    static boolean validSep(String sep) {
        return sep != null && sep.matches("[A-Za-z0-9]{8,40}");
    }

    static BigDecimal request(String sep) throws Exception {
        if (!validSep(sep)) throw new Exception("SEP tidak valid");
        // No new credentials, encryption implementation, endpoint or grouping call.
        ApiINACBG client = new ApiINACBG() {
            @Override public RestTemplate getRest() throws java.security.NoSuchAlgorithmException, java.security.KeyManagementException {
                RestTemplate rest = super.getRest();
                HttpComponentsClientHttpRequestFactory factory = (HttpComponentsClientHttpRequestFactory) rest.getRequestFactory();
                factory.getHttpClient().getParams().setIntParameter(CoreConnectionPNames.CONNECTION_TIMEOUT, 4000);
                factory.setReadTimeout(8000);
                return rest;
            }
        };
        String body = "{\"metadata\":{\"method\":\"get_claim_data\"},\"data\":{\"nomor_sep\":\"" + sep + "\"}}";
        Object response;
        try { response = client.request(body); }
        catch (Exception ex) { throw new Exception("Koneksi E-Klaim gagal; nilai terakhir dipertahankan"); }
        // Project only the pricing fields: do not clone clinical/patient JSON.
        Object data = opt(opt(response, "response"), "data");
        Object grouper = opt(data, "grouper");
        Object ina = opt(grouper, "response_inacbg");
        String version = "response_inacbg";
        if (ina == null || !"org.json.JSONObject".equals(ina.getClass().getName())) {
            ina = opt(grouper, "response"); version = "response";
        }
        Map<String, Object> selected = fields(ina, "tariff");
        selected.put("cbg", fields(opt(ina, "cbg"), "code", "tariff"));
        Object total = selected.get("tariff");
        if (total == null || "null".equals(String.valueOf(total))) {
            Object cmgs = opt(ina, "special_cmg");
            if (cmgs != null && "org.json.JSONArray".equals(cmgs.getClass().getName()))
                selected.put("special_cmg", convert(cmgs, 0));
            else if (cmgs != null && !"null".equals(cmgs.toString()))
                throw new Exception("Format special CMG belum dikenali");
        }
        Map<String, Object> grouped = new LinkedHashMap<String, Object>(); grouped.put(version, selected);
        Map<String, Object> projectedData = fields(data, "nomor_sep"); projectedData.put("grouper", grouped);
        Map<String, Object> projectedResponse = new LinkedHashMap<String, Object>(); projectedResponse.put("data", projectedData);
        Map<String, Object> projected = new LinkedHashMap<String, Object>();
        projected.put("metadata", fields(opt(response, "metadata"), "code"));
        projected.put("response", projectedResponse);
        return parse(projected, sep);
    }

    private static Object opt(Object value, String key) throws Exception {
        if (value == null || !"org.json.JSONObject".equals(value.getClass().getName())) return null;
        return value.getClass().getMethod("opt", String.class).invoke(value, key);
    }
    private static Map<String, Object> fields(Object value, String... keys) throws Exception {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        for (String key : keys) result.put(key, opt(value, key));
        return result;
    }

    /** Convert the org.json version already installed in SIMRS, without a new jar. */
    private static Object convert(Object value, int depth) throws Exception {
        if (depth > 24) throw new Exception("Respons E-Klaim terlalu dalam");
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) return value;
        if ("org.json.JSONObject".equals(value.getClass().getName())) {
            Map<String, Object> result = new LinkedHashMap<String, Object>();
            Iterator<?> keys = (Iterator<?>) value.getClass().getMethod("keys").invoke(value);
            while (keys.hasNext()) {
                if (result.size() >= 2000) throw new Exception("Respons E-Klaim terlalu besar");
                String key = String.valueOf(keys.next());
                result.put(key, convert(value.getClass().getMethod("opt", String.class).invoke(value, key), depth + 1));
            }
            return result;
        }
        if ("org.json.JSONArray".equals(value.getClass().getName())) {
            int length = ((Number) value.getClass().getMethod("length").invoke(value)).intValue();
            if (length > 5000) throw new Exception("Respons E-Klaim terlalu besar");
            List<Object> result = new ArrayList<Object>();
            for (int i = 0; i < length; i++) result.add(convert(
                    value.getClass().getMethod("opt", int.class).invoke(value, i), depth + 1));
            return result;
        }
        return null; // JSONObject.NULL
    }

    static BigDecimal parse(Object response, String sep) throws Exception {
        Map<?, ?> root = object(response);
        if (!"200".equals(String.valueOf(object(root.get("metadata")).get("code"))))
            throw new Exception("E-Klaim belum memberikan respons sukses");
        Map<?, ?> data = object(object(root.get("response")).get("data"));
        if (!sep.equals(String.valueOf(data.get("nomor_sep"))))
            throw new Exception("Nomor SEP respons E-Klaim tidak cocok");
        Map<?, ?> grouper = object(data.get("grouper"));
        Object node = grouper.get("response_inacbg"); // E-Klaim 5.10
        if (!(node instanceof Map)) node = grouper.get("response"); // 5.9
        Map<?, ?> ina = object(node);
        Map<?, ?> cbg = object(ina.get("cbg"));
        String code = String.valueOf(cbg.get("code"));
        if ("null".equals(code) || code.trim().isEmpty() || code.startsWith("X-"))
            throw new Exception("Hasil grouping INA-CBG belum valid");
        // Only the applied CBG and applied special CMG. Class alternatives,
        // special_cmg_option and response_idrg/NBR must never be added.
        // Tarif total resmi sudah mencakup special CMG; jangan ditambah lagi.
        if (ina.get("tariff") != null && !"null".equals(String.valueOf(ina.get("tariff"))))
            return amount(ina.get("tariff"));
        BigDecimal total = amount(cbg.get("tariff"));
        Object special = ina.get("special_cmg");
        if (special != null) {
            if (!(special instanceof List)) throw new Exception("Format special CMG belum dikenali");
            java.util.Set<String> seen = new java.util.HashSet<String>();
            for (Object item : (List<?>) special) {
                Map<?, ?> cmg = object(item);
                String key = String.valueOf(cmg.get("code"));
                if ("null".equals(key) || !seen.add(key)) throw new Exception("Special CMG tidak valid/duplikat");
                total = total.add(amount(cmg.get("tariff")));
            }
        }
        return amount(total);
    }

    static String safeReason(Throwable error) {
        String msg = error == null ? "" : error.getMessage();
        if (msg != null) for (String known : new String[]{"Koneksi E-Klaim gagal", "E-Klaim belum memberikan respons sukses", "Nomor SEP respons E-Klaim tidak cocok", "Hasil grouping INA-CBG belum valid", "Format respons E-Klaim belum dikenali", "Format special CMG belum dikenali", "Special CMG tidak valid/duplikat", "Tarif INA-CBG kosong/tidak valid"})
            if (msg.startsWith(known)) return known;
        return "Sinkron E-Klaim gagal";
    }

    private static Map<?, ?> object(Object value) throws Exception {
        if (!(value instanceof Map)) throw new Exception("Format respons E-Klaim belum dikenali");
        return (Map<?, ?>) value;
    }

    private static BigDecimal amount(Object value) throws Exception {
        try {
            if (value == null) throw new NumberFormatException();
            BigDecimal n = new BigDecimal(value.toString());
            if (n.signum() < 0 || n.stripTrailingZeros().scale() > 2 || n.precision() - n.scale() > 18)
                throw new NumberFormatException();
            return n;
        } catch (NumberFormatException ex) {
            throw new Exception("Tarif INA-CBG kosong/tidak valid; nilai terakhir dipertahankan");
        }
    }
}
