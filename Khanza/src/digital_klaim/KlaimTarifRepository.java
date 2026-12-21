package digital_klaim;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** No network while JDBC resources are open. No writes to a finalisation snapshot. */
final class KlaimTarifRepository {
    interface Connections { Connection open() throws SQLException; }
    static final int BATCH = 200;
    static final long FRESH_MILLIS = 300_000L;
    private final Connections connections;
    KlaimTarifRepository(Connections connections) { this.connections = connections; }

    static final class Entry {
        final TarifKlaimFrozenColumns.Tarif value;
        final long success;
        final long attempt;
        final String error;
        Entry(TarifKlaimFrozenColumns.Tarif value, long success, long attempt, String error) {
            this.value = value; this.success = success; this.attempt = attempt; this.error = error;
        }
        boolean due(long now) { return now - success >= FRESH_MILLIS && now - attempt >= 60_000L; }
    }
    static final class Local {
        final Map<String, Entry> entries = new LinkedHashMap<String, Entry>();
        boolean ready = true;
        String warning = "";
    }

    Local load(Map<String, String> sepRawat, Map<String, TarifKlaimFrozenColumns.Tarif> fallback,
            BooleanSupplier stale) throws SQLException {
        Local result = new Local();
        for (String sep : sepRawat.keySet()) {
            TarifKlaimFrozenColumns.Tarif old = fallback.get(sep);
            if (old == null) old = new TarifKlaimFrozenColumns.Tarif(null, null);
            result.entries.put(sep, new Entry(old.with(null, null,
                    note(old.rsInfo, "billing terkini belum ditemukan"),
                    note(old.inacbgInfo, "sinkron E-Klaim belum terverifikasi")), 0L, 0L, ""));
        }
        if (sepRawat.isEmpty()) return result;
        try (Connection db = connections.open()) {
            List<String> seps = new ArrayList<String>(sepRawat.keySet());
            for (int offset = 0; offset < seps.size(); offset += BATCH) {
                check(stale);
                List<String> batch = seps.subList(offset, Math.min(seps.size(), offset + BATCH));
                try (PreparedStatement ps = prepare(db,
                        "SELECT no_sep,tarif_inacbg,synced_at,attempted_at,last_error FROM rsaj_klaim_tarif_terkini WHERE no_sep IN (" + marks(batch.size()) + ")", batch)) {
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            check(stale);
                            String sep = rs.getString("no_sep");
                            Entry old = result.entries.get(sep);
                            if (old == null) continue;
                            BigDecimal ina = rs.getBigDecimal("tarif_inacbg");
                            Timestamp success = rs.getTimestamp("synced_at"), attempt = rs.getTimestamp("attempted_at");
                            String error = rs.getString("last_error");
                            String info = success == null ? "Belum pernah sinkron E-Klaim" : "E-Klaim; sinkron berhasil " + success;
                            if (error != null && !error.isEmpty()) info += "; percobaan terakhir gagal: " + KlaimTarifClient.safeReason(new Exception(error)) + "; nilai terakhir dipertahankan";
                            result.entries.put(sep, new Entry(old.value.with(null, ina, old.value.rsInfo, info),
                                    success == null ? 0L : success.getTime(), attempt == null ? 0L : attempt.getTime(), error));
                        }
                    }
                } catch (SQLException ex) {
                    // Missing migration/permission is visible, never empties the patient table.
                    result.ready = false;
                    result.warning = "Penyimpanan sinkron belum tersedia; periksa migrasi/izin tabel tarif";
                    break;
                }
            }
            List<String> rawats = new ArrayList<String>(new java.util.LinkedHashSet<String>(sepRawat.values()));
            Map<String, BigDecimal> amounts = new LinkedHashMap<String, BigDecimal>();
            Map<String, String> sources = new LinkedHashMap<String, String>();
            for (int offset = 0; offset < rawats.size(); offset += BATCH) {
                check(stale);
                List<String> batch = rawats.subList(offset, Math.min(rawats.size(), offset + BATCH));
                // Latest saved invoice first: never SUM rows with subtotals/deposit.
                readBilling(db, batch, amounts, sources, stale);
                List<String> missing = new ArrayList<String>();
                for (String rawat : batch) if (!amounts.containsKey(rawat)) missing.add(rawat);
                if (!missing.isEmpty()) {
                    try {
                        readPiutang(db, missing, true, amounts, sources, stale);
                    } catch (SQLException ex) {
                        if (ex.getErrorCode() == 1054 || "42S22".equals(ex.getSQLState()))
                            readPiutang(db, missing, false, amounts, sources, stale);
                        else throw ex;
                    }
                }
            }
            for (Map.Entry<String, String> pair : sepRawat.entrySet()) {
                Entry old = result.entries.get(pair.getKey());
                BigDecimal rs = amounts.get(pair.getValue());
                result.entries.put(pair.getKey(), new Entry(old.value.with(rs, null,
                        rs == null ? old.value.rsInfo : sources.get(pair.getValue()), old.value.inacbgInfo),
                        old.success, old.attempt, old.error));
            }
        }
        return result;
    }

    private void readPiutang(Connection db, List<String> rawats, boolean ppn,
            Map<String, BigDecimal> amounts, Map<String, String> sources, BooleanSupplier stale) throws SQLException {
        String sql = "SELECT no_rawat,totalpiutang" + (ppn ? ",COALESCE(ppn,0) AS ppn" : "")
                + ",tgl_piutang FROM piutang_pasien WHERE no_rawat IN (" + marks(rawats.size()) + ") ORDER BY tgl_piutang DESC";
        try (PreparedStatement ps = prepare(db, sql, rawats); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                check(stale);
                String rawat = rs.getString("no_rawat");
                BigDecimal n = rs.getBigDecimal("totalpiutang");
                if (n == null || amounts.containsKey(rawat)) continue;
                BigDecimal tax = ppn ? rs.getBigDecimal("ppn") : null;
                amounts.put(rawat, n.add(tax == null ? BigDecimal.ZERO : tax));
                sources.put(rawat, "Billing SIMRS: piutang_pasien.totalpiutang" + (ppn ? " + PPN" : " (kolom PPN tidak tersedia)")
                        + "; tanggal " + rs.getString("tgl_piutang"));
            }
        }
    }

    private void readBilling(Connection db, List<String> rawats,
            Map<String, BigDecimal> amounts, Map<String, String> sources, BooleanSupplier stale) throws SQLException {
        String sql = "SELECT b.no_rawat,b.no,b.totalbiaya,b.tgl_byr FROM billing b JOIN "
                + "(SELECT no_rawat,MAX(tgl_byr) AS terakhir FROM billing WHERE no_rawat IN (" + marks(rawats.size())
                + ") GROUP BY no_rawat) x ON x.no_rawat=b.no_rawat AND x.terakhir=b.tgl_byr "
                + "WHERE UPPER(TRIM(b.no)) IN ('TAGIHAN + PPN','TOTAL TAGIHAN') "
                + "ORDER BY CASE WHEN UPPER(TRIM(b.no))='TAGIHAN + PPN' THEN 0 ELSE 1 END,b.noindex DESC";
        try (PreparedStatement ps = prepare(db, sql, rawats); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                check(stale);
                String rawat = rs.getString("no_rawat");
                BigDecimal n = rs.getBigDecimal("totalbiaya");
                if (n == null || amounts.containsKey(rawat)) continue;
                amounts.put(rawat, n);
                sources.put(rawat, "Billing SIMRS: " + rs.getString("no") + "; tanggal " + rs.getString("tgl_byr"));
            }
        }
    }

    void save(String sep, String rawat, BigDecimal value) throws SQLException {
        String sql = "INSERT INTO rsaj_klaim_tarif_terkini (no_sep,no_rawat,tarif_inacbg,synced_at,attempted_at,last_error) "
                + "VALUES (?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,'') ON DUPLICATE KEY UPDATE "
                + "no_rawat=VALUES(no_rawat),tarif_inacbg=VALUES(tarif_inacbg),synced_at=VALUES(synced_at),attempted_at=VALUES(attempted_at),last_error=''";
        try (Connection db = connections.open(); PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setQueryTimeout(15);
            ps.setString(1, sep); ps.setString(2, rawat); ps.setBigDecimal(3, value); ps.executeUpdate();
        }
    }

    void failed(String sep, String rawat) throws SQLException { failed(sep, rawat, "Sinkron E-Klaim gagal"); }

    void failed(String sep, String rawat, String reason) throws SQLException {
        // No raw API response, exception body, credential or patient name in DB/log.
        String sql = "INSERT INTO rsaj_klaim_tarif_terkini (no_sep,no_rawat,attempted_at,last_error) "
                + "VALUES (?,?,CURRENT_TIMESTAMP,?) ON DUPLICATE KEY UPDATE "
                + "attempted_at=VALUES(attempted_at),last_error=VALUES(last_error)";
        try (Connection db = connections.open(); PreparedStatement ps = db.prepareStatement(sql)) {
            ps.setQueryTimeout(15); ps.setString(1, sep); ps.setString(2, rawat); ps.setString(3, KlaimTarifClient.safeReason(new Exception(reason))); ps.executeUpdate();
        }
    }

    static String note(String source, String message) {
        return source.contains(message) ? source : source + "; " + message;
    }
    private static String marks(int n) { return String.join(",", Collections.nCopies(n, "?")); }
    private static PreparedStatement prepare(Connection db, String sql, List<String> keys) throws SQLException {
        PreparedStatement ps = db.prepareStatement(sql);
        try {
            ps.setFetchSize(BATCH); ps.setQueryTimeout(15);
            for (int i = 0; i < keys.size(); i++) ps.setString(i + 1, keys.get(i));
            return ps;
        } catch (SQLException ex) { ps.close(); throw ex; }
    }
    private static void check(BooleanSupplier stale) {
        if (stale.getAsBoolean()) throw new java.util.concurrent.CancellationException();
    }
}
