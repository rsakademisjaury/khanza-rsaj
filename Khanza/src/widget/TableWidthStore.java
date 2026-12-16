package widget;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.prefs.Preferences;
import javax.swing.SwingUtilities;

/** I/O preferensi lokal; antrean terbatas, worker idle berhenti, tanpa referensi UI. */
final class TableWidthStore {
    private static final AtomicBoolean WARNED = new AtomicBoolean();
    private static final ThreadPoolExecutor IO = new ThreadPoolExecutor(0, 1, 20, TimeUnit.SECONDS,
            new ArrayBlockingQueue<Runnable>(128), runnable -> {
                Thread worker = new Thread(runnable, "RSAJJP-table-width-io");
                worker.setDaemon(true); return worker;
            });
    static {
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                IO.shutdown();
                try { IO.awaitTermination(2, TimeUnit.SECONDS); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            }, "RSAJJP-table-width-shutdown"));
        } catch (SecurityException error) { warn(error); }
    }
    private static Preferences preferences() { return Preferences.userRoot().node("rsajjp/simrs/table-widths-v1"); }

    static String hash(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder text = new StringBuilder(64);
            for (byte b : bytes) text.append(Character.forDigit((b >>> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            return text.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static void warn(Exception error) {
        if (WARNED.compareAndSet(false, true)) {
            System.err.println("[TABLE WIDTH] Preferensi lebar kolom tidak dapat diproses: " + error);
        }
    }

    private static Map<String, Integer> decode(String value) {
        Map<String, Integer> widths = new LinkedHashMap<>();
        if (value == null || !value.startsWith("v1;")) return widths;
        for (String item : value.substring(3).split(";")) {
            int split = item.indexOf(':');
            if (split != 24 || widths.size() >= 256) continue;
            String key = item.substring(0, split);
            if (!key.matches("[a-f0-9]{24}")) continue;
            try {
                int width = Integer.parseInt(item.substring(split + 1));
                if (width > 0 && width <= 16384) widths.put(key, width);
            } catch (NumberFormatException ignored) { }
        }
        return widths;
    }

    private static String encode(Map<String, Integer> widths) {
        StringBuilder text = new StringBuilder("v1;");
        for (Map.Entry<String, Integer> entry : widths.entrySet()) {
            text.append(entry.getKey()).append(':').append(entry.getValue()).append(';');
        }
        return text.toString();
    }

    static void load(String profile, Consumer<Map<String, Integer>> result) {
        try {
            IO.execute(() -> {
                Map<String, Integer> widths;
                try { widths = decode(preferences().get(profile, null)); }
                catch (Exception error) { warn(error); widths = new LinkedHashMap<>(); }
                Map<String, Integer> snapshot = widths;
                SwingUtilities.invokeLater(() -> result.accept(snapshot));
            });
        } catch (RejectedExecutionException error) {
            warn(error); SwingUtilities.invokeLater(() -> result.accept(new LinkedHashMap<>()));
        }
    }

    static void save(String profile, String column, int width) {
        try {
            IO.execute(() -> {
                try {
                    Preferences prefs = preferences(); Map<String, Integer> widths = decode(prefs.get(profile, null));
                    if (width <= 0) widths.remove(column);
                    else if (width <= 16384 && (widths.containsKey(column) || widths.size() < 256)) widths.put(column, width);
                    String value = encode(widths);
                    if (!value.equals(prefs.get(profile, null))) { prefs.put(profile, value); prefs.flush(); }
                } catch (Exception error) { warn(error); }
            });
        } catch (RejectedExecutionException error) { warn(error); }
    }

    static void reset(String profile) {
        try {
            IO.execute(() -> {
                try { Preferences prefs = preferences(); prefs.remove(profile); prefs.flush(); }
                catch (Exception error) { warn(error); }
            });
        } catch (RejectedExecutionException error) { warn(error); }
    }
}
