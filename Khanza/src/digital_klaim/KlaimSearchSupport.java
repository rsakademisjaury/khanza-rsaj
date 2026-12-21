package digital_klaim;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/** Satu query aktif dan satu permintaan terbaru; semua callback berada di EDT. */
final class KlaimSearchSupport<K, V> {
    interface Loader<V> {
        V load(BooleanSupplier usang) throws Exception;
    }

    private final Cache<K, V> cache;
    private final Consumer<Boolean> busy;
    private SwingWorker<V, Void> worker;
    private Request active;
    private Request pending;
    private volatile long generation;

    KlaimSearchSupport(ToIntFunction<V> weight, Consumer<Boolean> busy) {
        this.cache = new Cache<K, V>(6, 8 * 1024 * 1024, 30_000L, weight);
        this.busy = busy;
    }

    private final class Request {
        final long version;
        final K key;
        final Loader<V> loader;
        final Consumer<V> success;
        final Consumer<Exception> failure;

        Request(K key, Loader<V> loader, Consumer<V> success, Consumer<Exception> failure) {
            this.version = ++generation;
            this.key = key;
            this.loader = loader;
            this.success = success;
            this.failure = failure;
        }
    }

    void request(K key, Loader<V> loader, Consumer<V> success, Consumer<Exception> failure) {
        requireEdt();
        // Klik berulang dengan filter sama tidak mengulang query yang sedang aktif.
        if (active != null && active.version == generation && pending == null
                && active.key.equals(key)) return;
        Request request = new Request(key, loader, success, failure);
        V saved = cache.get(key);
        if (saved != null) {
            pending = null;
            busy.accept(false);
            success.accept(saved);
        } else {
            pending = request;
            busy.accept(true);
            if (worker == null) runBackground();
        }
    }

    private void runBackground() {
        final Request request = pending;
        pending = null;
        active = request;
        worker = new SwingWorker<V, Void>() {
            @Override protected V doInBackground() throws Exception {
                return request.loader.load(() -> generation != request.version);
            }

            @Override protected void done() {
                try {
                    V data = get();
                    if (generation == request.version) {
                        cache.put(request.key, data);
                        request.success.accept(data);
                    }
                } catch (CancellationException ignored) {
                    // Loader menutup resource sebelum hasil usang dibuang.
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    if (generation == request.version) {
                        Throwable cause = ex.getCause();
                        request.failure.accept(cause instanceof Exception
                                ? (Exception) cause : new Exception(cause));
                    }
                } finally {
                    worker = null;
                    active = null;
                    if (pending != null) runBackground();
                    else busy.accept(false);
                }
            }
        };
        // Tidak membuat executor/thread sendiri dan tidak cancel(true) saat JDBC
        // masih berjalan: query kedua baru dimulai setelah resource pertama ditutup.
        worker.execute();
    }

    void invalidate() {
        requireEdt();
        generation++;
        pending = null;
        cache.clear();
    }

    void invalidateCached(java.util.function.Predicate<V> affected) {
        requireEdt();
        cache.removeIf(affected);
    }

    void stop() {
        invalidate();
        busy.accept(false);
    }

    private static void requireEdt() {
        if (!SwingUtilities.isEventDispatchThread())
            throw new IllegalStateException("Pencarian klaim harus diminta melalui EDT");
    }

    /** Cache per form, berbatas jumlah, estimasi byte, dan TTL. Tanpa data JDBC. */
    static final class Cache<K, V> {
        private final int maxEntries, maxWeight;
        private final long ttlNanos;
        private final ToIntFunction<V> weigh;
        private final LinkedHashMap<K, Entry<V>> entries =
                new LinkedHashMap<K, Entry<V>>(8, 0.75f, true);
        private long weight;

        private static final class Entry<V> {
            final V value;
            final int weight;
            final long created;
            Entry(V value, int weight, long created) {
                this.value = value; this.weight = weight; this.created = created;
            }
        }

        Cache(int maxEntries, int maxWeight, long ttlMillis, ToIntFunction<V> weigh) {
            this.maxEntries = maxEntries;
            this.maxWeight = maxWeight;
            this.ttlNanos = ttlMillis * 1_000_000L;
            this.weigh = weigh;
        }

        synchronized V get(K key) {
            purgeExpired();
            Entry<V> entry = entries.get(key);
            return entry == null ? null : entry.value;
        }

        synchronized void put(K key, V value) {
            purgeExpired();
            Entry<V> old = entries.remove(key);
            if (old != null) weight -= old.weight;
            int cost = Math.max(1, weigh.applyAsInt(value));
            if (cost > maxWeight) return;
            entries.put(key, new Entry<V>(value, cost, System.nanoTime()));
            weight += cost;
            Iterator<Map.Entry<K, Entry<V>>> it = entries.entrySet().iterator();
            while ((entries.size() > maxEntries || weight > maxWeight) && it.hasNext()) {
                weight -= it.next().getValue().weight;
                it.remove();
            }
        }

        private void purgeExpired() {
            long now = System.nanoTime();
            Iterator<Entry<V>> it = entries.values().iterator();
            while (it.hasNext()) {
                Entry<V> entry = it.next();
                if (now - entry.created >= ttlNanos) {
                    weight -= entry.weight;
                    it.remove();
                }
            }
        }

        synchronized void removeIf(java.util.function.Predicate<V> affected) {
            Iterator<Entry<V>> it = entries.values().iterator();
            while (it.hasNext()) {
                Entry<V> entry = it.next();
                if (affected.test(entry.value)) { weight -= entry.weight; it.remove(); }
            }
        }

        synchronized void clear() { entries.clear(); weight = 0; }
    }
}
