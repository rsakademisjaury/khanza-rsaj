package widget;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Menyelaraskan kata, spasi, dan tanda baca di dua versi catatan. */
final class PerbandinganTeksKoreksi {
    enum Jenis { SAMA, DIHAPUS, DITAMBAH }

    static final class Potongan {
        final Jenis jenis;
        final String teks;
        final int mulai;

        Potongan(Jenis jenis, String teks, int mulai) {
            this.jenis = jenis;
            this.teks = teks;
            this.mulai = mulai;
        }
    }

    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+|\\s+|.", Pattern.DOTALL);

    private PerbandinganTeksKoreksi() {}

    static List<Potongan> bandingkan(String sebelum, String sesudah) {
        List<Potongan> lama = token(sebelum, Jenis.DIHAPUS);
        List<Potongan> baru = token(sesudah, Jenis.DITAMBAH);
        List<Potongan> hasil = new ArrayList<>();
        int depan = 0;
        int akhirLama = lama.size();
        int akhirBaru = baru.size();
        while (depan < akhirLama && depan < akhirBaru && sama(lama.get(depan), baru.get(depan))) {
            hasil.add(tetap(baru.get(depan++)));
        }
        while (akhirLama > depan && akhirBaru > depan && sama(lama.get(akhirLama - 1), baru.get(akhirBaru - 1))) {
            akhirLama--;
            akhirBaru--;
        }

        List<Potongan> lamaTengah = lama.subList(depan, akhirLama);
        List<Potongan> baruTengah = baru.subList(depan, akhirBaru);
        int tinggi = lamaTengah.size() + 1;
        int lebar = baruTengah.size() + 1;
        if ((long) tinggi * lebar > 1_000_000) {
            hasil.addAll(lamaTengah);
            hasil.addAll(baruTengah);
        } else {
            selaraskan(lamaTengah, baruTengah, tinggi, lebar, hasil);
        }

        for (int i = akhirBaru; i < baru.size(); i++) hasil.add(tetap(baru.get(i)));
        return hasil;
    }

    private static void selaraskan(List<Potongan> lama, List<Potongan> baru, int tinggi, int lebar,
            List<Potongan> hasil) {
        int[] cocok = new int[tinggi * lebar];
        for (int i = tinggi - 2; i >= 0; i--) {
            for (int j = lebar - 2; j >= 0; j--) {
                int posisi = i * lebar + j;
                cocok[posisi] = sama(lama.get(i), baru.get(j))
                        ? 1 + cocok[posisi + lebar + 1]
                        : Math.max(cocok[posisi + lebar], cocok[posisi + 1]);
            }
        }

        List<Potongan> dihapus = new ArrayList<>();
        List<Potongan> ditambah = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < lama.size() || j < baru.size()) {
            int posisi = i * lebar + j;
            if (i < lama.size() && j < baru.size() && sama(lama.get(i), baru.get(j))) {
                hasil.addAll(dihapus);
                hasil.addAll(ditambah);
                dihapus.clear();
                ditambah.clear();
                hasil.add(tetap(baru.get(j++)));
                i++;
            } else if (j == baru.size() || (i < lama.size() && cocok[posisi + lebar] >= cocok[posisi + 1])) {
                dihapus.add(lama.get(i++));
            } else {
                ditambah.add(baru.get(j++));
            }
        }
        hasil.addAll(dihapus);
        hasil.addAll(ditambah);
    }

    private static List<Potongan> token(String teks, Jenis jenis) {
        List<Potongan> hasil = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(teks == null ? "" : teks);
        while (matcher.find()) hasil.add(new Potongan(jenis, matcher.group(), matcher.start()));
        return hasil;
    }

    private static boolean sama(Potongan kiri, Potongan kanan) {
        return kiri.teks.equals(kanan.teks);
    }

    private static Potongan tetap(Potongan token) {
        return new Potongan(Jenis.SAMA, token.teks, token.mulai);
    }
}
