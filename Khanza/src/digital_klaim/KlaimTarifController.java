package digital_klaim;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Point;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.JButton;
import widget.Button;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;

/** One local worker and one serial API queue. Nothing runs in a renderer. */
final class KlaimTarifController {
    private final JTable table;
    private final JScrollPane scroll;
    private final TarifKlaimFrozenColumns frozen;
    private final KlaimTarifRepository repo;
    private final KlaimTarifClient.Client client;
    private final Supplier<String> identity;
    private final Consumer<String> invalidate;
    private final JButton sync = new Button();
    private final JLabel status = new JLabel("Tarif dari data lokal");
    private final Timer debounce;
    private final Timer next;
    private final Timer poll;
    private final Map<String, Job> queue = new LinkedHashMap<String, Job>();
    private Map<String, String> rows = Collections.emptyMap();
    private Map<String, TarifKlaimFrozenColumns.Tarif> values = Collections.emptyMap();
    private Map<String, KlaimTarifRepository.Entry> entries = Collections.emptyMap();
    private volatile long generation;
    private String owner;
    private boolean activeView, ready;
    private boolean localPending, fullRefresh;
    private final java.util.Set<String> refreshOnly = new java.util.LinkedHashSet<String>();
    private SwingWorker<?, ?> worker;
    private SwingWorker<?, ?> localWorker;
    private int consecutiveFailures;
    private long retryAfter;
    private Job active;
    private int succeeded, failed;

    private static final class Job {
        final String sep, rawat;
        final boolean force;
        Job(String sep, String rawat, boolean force) { this.sep = sep; this.rawat = rawat; this.force = force; }
    }

    KlaimTarifController(JTable table, JScrollPane scroll, TarifKlaimFrozenColumns frozen,
            KlaimTarifRepository.Connections db, Supplier<String> identity, Consumer<String> invalidate) {
        this(table, scroll, frozen, new KlaimTarifRepository(db), KlaimTarifClient::request, identity, invalidate);
    }

    KlaimTarifController(JTable table, JScrollPane scroll, TarifKlaimFrozenColumns frozen,
            KlaimTarifRepository repo, KlaimTarifClient.Client client,
            Supplier<String> identity, Consumer<String> invalidate) {
        this.table = table; this.scroll = scroll; this.frozen = frozen; this.repo = repo;
        this.client = client; this.identity = identity; this.invalidate = invalidate;
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 3));
        toolbar.setOpaque(false);
        sync.setFont(table.getFont()); status.setFont(table.getFont());
        sync.setText("Sinkron Tarif");
        sync.setToolTipText("Perbarui billing RS dan INA-CBG untuk pasien yang dicentang; jika tanpa centang, baris yang dipilih");
        sync.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        sync.setIcon(new javax.swing.ImageIcon(getClass().getResource("/picture/refresh1.png")));
        sync.setIconTextGap(8);
        sync.addActionListener(e -> manual());
        toolbar.add(sync); toolbar.add(status);
        frozen.add(toolbar, BorderLayout.NORTH);
        debounce = new Timer(350, e -> visible()); debounce.setRepeats(false);
        next = new Timer(750, e -> pump()); next.setRepeats(false);
        poll = new Timer(60_000, e -> {
            if (activeView && ready) {
                int first = table.rowAtPoint(scroll.getViewport().getViewPosition());
                if (first < 0) first = 0;
                int count = Math.min(40, Math.max(1, scroll.getViewport().getHeight() / table.getRowHeight() + 2));
                for (int row = first; row < Math.min(table.getRowCount(), first + count); row++)
                    refreshOnly.add(text(valueAt(row, 6)));
                localPending = !refreshOnly.isEmpty(); pump();
            }
        });
        scroll.getViewport().addChangeListener(e -> { if (activeView) debounce.restart(); });
        table.getSelectionModel().addListSelectionListener(e -> {
            if (activeView && !e.getValueIsAdjusting()) debounce.restart();
        });
        sync.setEnabled(false);
    }

    /** Move only the action into the existing filter footer, keeping the status line. */
    void placeBeforeExit(javax.swing.JComponent panel, JButton exit) {
        edt();
        javax.swing.GroupLayout layout = (javax.swing.GroupLayout) panel.getLayout();
        JPanel pair = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        pair.setOpaque(false);
        sync.setFont(exit.getFont());
        sync.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        sync.setIconTextGap(exit.getIconTextGap());
        sync.setToolTipText("Perbarui billing RS dan INA-CBG untuk pasien yang dicentang; jika tanpa centang, baris yang dipilih");
        sync.setPreferredSize(new java.awt.Dimension(Math.max(116,sync.getPreferredSize().width), exit.getPreferredSize().height));
        layout.replace(exit,pair);
        pair.add(sync); pair.add(exit);
        panel.revalidate(); panel.repaint();
    }

    /** Called before each search/tab change, so old local/API callbacks cannot paint it. */
    void viewChanging(boolean ranap) {
        edt(); generation++; owner = identity.get(); activeView = ranap;
        localPending = false; fullRefresh = false; refreshOnly.clear(); queue.clear(); ready = false;
        debounce.stop(); next.stop(); poll.stop(); sync.setEnabled(false);
        rows = Collections.emptyMap(); values = Collections.emptyMap(); entries = Collections.emptyMap();
        succeeded = 0; failed = 0;
        status.setText("Memuat data lokal...");
    }

    /** Always reread the cheap local totals, including when the patient list was cached. */
    void show(Map<String, TarifKlaimFrozenColumns.Tarif> fallback) {
        edt();
        if (!activeView) return;
        Map<String, String> current = new LinkedHashMap<String, String>();
        for (int r = 0; r < table.getModel().getRowCount(); r++) {
            String sep = text(table.getModel().getValueAt(r, 6));
            String rawat = text(table.getModel().getValueAt(r, 1));
            if (KlaimTarifClient.validSep(sep) && !rawat.isEmpty()) current.put(sep, rawat);
        }
        rows = current;
        values = new LinkedHashMap<String, TarifKlaimFrozenColumns.Tarif>(fallback);
        localPending = !rows.isEmpty(); fullRefresh = true; poll.start();
        if (rows.isEmpty()) status.setText("Tidak ada SEP untuk disinkronkan");
        pump();
    }

    void synchronizeSep(String rawat, String sep) {
        edt();
        if (!KlaimTarifClient.validSep(sep) || rawat == null || rawat.trim().isEmpty()) return;
        // Returning from the modal will be followed by show()/local refresh.
        queue.put(sep, new Job(sep, rawat, true));
        pump();
    }

    private boolean same(long token, String user) {
        return generation == token && java.util.Objects.equals(user, identity.get());
    }

    private void pump() {
        edt();
        if (!activeView) return;
        if (!java.util.Objects.equals(owner, identity.get())) { close(); return; }
        // Local billing refresh remains responsive even if a legacy API request is slow.
        if (localPending && localWorker == null) loadLocal();
        if (localWorker != null || worker != null || next.isRunning()) return;
        if (!ready || queue.isEmpty()) { summary(); return; }
        Job job = queue.values().iterator().next();
        if (!job.force && System.currentTimeMillis() < retryAfter) {
            queue.values().removeIf(item -> !item.force); summary(); return;
        }
        queue.remove(job.sep);
        if (!job.force) {
            KlaimTarifRepository.Entry value = entries.get(job.sep);
            if (value == null || !value.due(System.currentTimeMillis())) { pump(); return; }
        }
        runSync(job);
    }

    private void loadLocal() {
        final long token = generation; final String user = owner;
        final Map<String, String> requested = new LinkedHashMap<String, String>();
        if (fullRefresh) requested.putAll(rows);
        else for (String sep : refreshOnly) if (rows.containsKey(sep)) requested.put(sep, rows.get(sep));
        fullRefresh = false; refreshOnly.clear();
        final Map<String, TarifKlaimFrozenColumns.Tarif> fallback = new LinkedHashMap<String, TarifKlaimFrozenColumns.Tarif>(values);
        localPending = false;
        localWorker = new SwingWorker<KlaimTarifRepository.Local, Void>() {
            @Override protected KlaimTarifRepository.Local doInBackground() throws Exception {
                return repo.load(requested, fallback, () -> generation != token);
            }
            @Override protected void done() {
                try {
                    KlaimTarifRepository.Local local = get();
                    if (same(token, user)) {
                        entries = new LinkedHashMap<String, KlaimTarifRepository.Entry>(entries);
                        entries.putAll(local.entries); ready = local.ready;
                        for (Map.Entry<String, KlaimTarifRepository.Entry> item : local.entries.entrySet()) values.put(item.getKey(), item.getValue().value);
                        frozen.setTarif(new LinkedHashMap<String, TarifKlaimFrozenColumns.Tarif>(values));
                        sync.setEnabled(ready && !rows.isEmpty());
                        if (!ready) { queue.clear(); status.setText(local.warning); }
                        else debounce.restart();
                    }
                } catch (CancellationException ignored) {
                } catch (InterruptedException ex) { Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    if (same(token, user)) {
                        ready = false; queue.clear();
                        status.setText("Billing lokal gagal dibaca; nilai terakhir dipertahankan. Ulangi Cari.");
                    }
                } finally { localWorker = null; pump(); }
            }
        };
        localWorker.execute();
    }

    private void runSync(final Job job) {
        final long token = generation; final String user = owner;
        active = job;
        status.setText("Sinkron tarif: 1 berjalan; " + queue.size() + " menunggu");
        worker = new SwingWorker<BigDecimal, Void>() {
            @Override protected BigDecimal doInBackground() throws Exception {
                // Check persisted freshness again: other users may already have refreshed it.
                Map<String, String> one = Collections.singletonMap(job.sep, job.rawat);
                KlaimTarifRepository.Local local = repo.load(one, Collections.<String, TarifKlaimFrozenColumns.Tarif>emptyMap(), () -> generation != token);
                if (!local.ready) throw new Exception("Penyimpanan sinkron belum tersedia");
                KlaimTarifRepository.Entry old = local.entries.get(job.sep);
                if (!job.force && old != null && !old.due(System.currentTimeMillis())) return null;
                if (!same(token, user)) throw new CancellationException();
                // No JDBC connection is held across this request. Reuse existing API timeout.
                BigDecimal amount;
                try { amount = client.get(job.sep); }
                catch (Exception ex) {
                    if (same(token, user)) repo.failed(job.sep, job.rawat, KlaimTarifClient.safeReason(ex));
                    throw new Exception("Sinkron E-Klaim gagal; nilai terakhir dipertahankan", ex);
                }
                if (!same(token, user)) throw new CancellationException();
                repo.save(job.sep, job.rawat, amount);
                return amount;
            }
            @Override protected void done() {
                try {
                    BigDecimal amount = get();
                    if (same(token, user)) {
                        if (amount != null) { sync.setToolTipText("Sinkron ulang tarif pasien terpilih/centang"); succeeded++; consecutiveFailures = 0; retryAfter = 0L; invalidate.accept(job.sep); }
                        // Reread current RS together with persisted INA; no model reset.
                        if (rows.containsKey(job.sep)) { refreshOnly.add(job.sep); localPending = true; }
                    }
                } catch (CancellationException ignored) {
                } catch (InterruptedException ex) { Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    if (same(token, user)) {
                        failed++;
                        Throwable cause = ex.getCause();
                        Throwable detail = cause == null ? null : cause.getCause();
                        String reason = detail == null ? "Sinkron E-Klaim gagal" : KlaimTarifClient.safeReason(detail);
                        sync.setToolTipText(reason + "; nilai terakhir dipertahankan. Klik untuk ulangi sinkron.");
                        if (++consecutiveFailures >= 3) retryAfter = System.currentTimeMillis() + 60_000L;
                        KlaimTarifRepository.Entry old = entries.get(job.sep);
                        if (old != null) {
                            long now = System.currentTimeMillis();
                            TarifKlaimFrozenColumns.Tarif value = old.value.with(null, null, old.value.rsInfo,
                                    KlaimTarifRepository.note(old.value.inacbgInfo, reason + ", nilai dipertahankan"));
                            entries.put(job.sep, new KlaimTarifRepository.Entry(value, old.success, now, "Sinkron gagal"));
                            values.put(job.sep, value); frozen.setTarif(new LinkedHashMap<String, TarifKlaimFrozenColumns.Tarif>(values));
                        }
                    }
                } finally {
                    active = null; worker = null;
                    if (same(token, user)) { summary(); next.restart(); }
                    else pump();
                }
            }
        };
        worker.execute();
    }

    private void visible() {
        edt();
        if (!activeView || !ready || table.getRowCount() == 0) return;
        // Discard auto requests for rows no longer visible; retain explicit manual jobs.
        queue.values().removeIf(job -> !job.force);
        addViewRow(table.getSelectedRow());
        int first = table.rowAtPoint(scroll.getViewport().getViewPosition());
        if (first < 0) first = 0;
        int count = Math.min(40, Math.max(1, scroll.getViewport().getHeight() / table.getRowHeight() + 2));
        for (int row = first; row < Math.min(table.getRowCount(), first + count); row++) addViewRow(row);
        pump();
    }

    private void addViewRow(int row) {
        if (row < 0 || row >= table.getRowCount()) return;
        String sep = text(valueAt(row, 6));
        KlaimTarifRepository.Entry value = entries.get(sep);
        if (value != null && value.due(System.currentTimeMillis()) && (active == null || !sep.equals(active.sep))
                && !queue.containsKey(sep)) queue.put(sep, new Job(sep, rows.get(sep), false));
    }

    private void manual() {
        edt();
        if (!ready) return;
        Map<String, Job> selected = new LinkedHashMap<String, Job>();
        for (int r = 0; r < table.getRowCount(); r++) {
            if (Boolean.TRUE.equals(valueAt(r, 0))) selectedJob(selected, r);
        }
        if (selected.isEmpty()) selectedJob(selected, table.getSelectedRow());
        if (selected.isEmpty()) { JOptionPane.showMessageDialog(table, "Pilih atau centang pasien dengan SEP yang valid."); return; }
        if (selected.size() > 2000) { JOptionPane.showMessageDialog(table, "Sinkron maksimal 2.000 SEP per permintaan. Kurangi centang pasien."); return; }
        // Explicit requests first, keep at most the visible auto window behind them.
        Map<String, Job> autos = new LinkedHashMap<String, Job>(queue);
        queue.clear(); queue.putAll(selected);
        for (Job job : autos.values()) if (!queue.containsKey(job.sep)) queue.put(job.sep, job);
        localPending = true; fullRefresh = true; // read current SIMRS billing even if the network fails
        succeeded = 0; failed = 0;
        pump();
    }

    private void selectedJob(Map<String, Job> selected, int row) {
        if (row < 0 || row >= table.getRowCount()) return;
        String sep = text(valueAt(row, 6));
        if (rows.containsKey(sep)) selected.put(sep, new Job(sep, rows.get(sep), true));
    }

    private void summary() {
        if (!activeView || !ready) return;
        status.setText("Tarif lokal; sinkron berhasil " + succeeded + ", gagal " + failed
                + (queue.isEmpty() ? "" : "; antre " + queue.size())
                + (System.currentTimeMillis() < retryAfter ? "; sinkron otomatis dijeda 1 menit" : ""));
    }

    void close() {
        edt(); generation++; activeView = false; ready = false;
        localPending = false; fullRefresh = false; refreshOnly.clear(); queue.clear(); rows = Collections.emptyMap();
        entries = Collections.emptyMap(); values = Collections.emptyMap();
        debounce.stop(); next.stop(); poll.stop(); sync.setEnabled(false);
        // Do not cancel(true): a legacy blocking transport must finish before a second starts.
    }
    private Object valueAt(int viewRow, int modelColumn) {
        return table.getModel().getValueAt(table.convertRowIndexToModel(viewRow), modelColumn);
    }
    private static String text(Object value) { return value == null ? "" : value.toString().trim(); }
    private static void edt() {
        if (!SwingUtilities.isEventDispatchThread()) throw new IllegalStateException("Tarif UI harus di EDT");
    }
}
