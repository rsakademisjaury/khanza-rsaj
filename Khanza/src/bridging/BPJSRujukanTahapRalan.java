package bridging;

import static bridging.BPJSRujukanTampilanRalan.*;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Point;
import java.util.function.IntConsumer;
import javax.swing.*;

/** Binds the existing IGD/Ranap stepper to the outpatient controls. */
final class BPJSRujukanTahapRalan {
    static final int PASIEN = SatuSehatRujukanIgdLayout.PASIEN;
    static final int KLINIS = SatuSehatRujukanIgdLayout.KLINIS;
    static final int RUJUKAN = SatuSehatRujukanIgdLayout.RUJUKAN;
    static final int REVIEW = SatuSehatRujukanIgdLayout.REVIEW;
    private static final String[] JUDUL = {"Pasien", "Data Klinis", "Rujukan", "Review"};

    final JButton kembali = tombol("Kembali", Ikon.KIRI, false, false, 40);
    final JButton lanjut = tombol("", Ikon.KANAN, true, false, 40);
    final SatuSehatRujukanIgdLayout layout;
    private final IntConsumer onChange;
    private boolean[] selesai = new boolean[4];

    BPJSRujukanTahapRalan(JComponent[][] tahap, IntConsumer onChange, Runnable lanjutRujukan) {
        this.onChange = onChange;
        layout = new SatuSehatRujukanIgdLayout(this::tampil, this::perbaruiNavigasi);
        for (int i = PASIEN; i <= REVIEW; i++) layout.isi(i, tahap[i]);
        lanjut.setHorizontalTextPosition(SwingConstants.LEFT);
        kembali.addActionListener(e -> tampil(aktif() - 1));
        lanjut.addActionListener(e -> {
            if (aktif() == KLINIS) lanjutRujukan.run();
            else tampil(aktif() + 1);
        });
        tampil(PASIEN);
    }

    JPanel kepala() {
        JPanel heading = bening(new BorderLayout(14, 0));
        JPanel title = bening(new GridLayout(2, 1, 0, 2));
        title.setPreferredSize(new Dimension(410, 64));
        title.add(label("Buat Rujukan Rawat Jalan", 28, true, INK));
        JLabel subtitle = label("Integrasi BPJS VClaim dan SATUSEHAT", 14, false, MUTED);
        subtitle.setVerticalAlignment(SwingConstants.TOP);
        title.add(subtitle);
        heading.add(title, BorderLayout.WEST);
        heading.add(alur(FlowLayout.RIGHT, 8, layout.kontrolMode()), BorderLayout.EAST);
        return heading;
    }

    JPanel kaki(JComponent monitoring, JPanel kiri, JPanel kanan) {
        JPanel baris = bening(new BorderLayout(12, 0));
        baris.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE),
                BorderFactory.createEmptyBorder(10, 0, 0, 0)));
        baris.add(kiri, BorderLayout.WEST);
        baris.add(monitoring, BorderLayout.CENTER);
        baris.add(kanan, BorderLayout.EAST);
        return baris;
    }

    int aktif() { return layout.tahap(); }

    void tampil(int tahap) {
        if (tahap < PASIEN || tahap > REVIEW) return;
        layout.buka(tahap);
        perbaruiNavigasi(tahap);
    }

    void tahapSelesai(boolean identitas, boolean klinis, boolean rujukan, boolean review) {
        selesai = new boolean[]{identitas, klinis, rujukan, review};
        layout.tampilkanStatus(selesai, true);
    }

    private void perbaruiNavigasi(int tahap) {
        layout.tampilkanStatus(selesai, true);
        kembali.setVisible(tahap > PASIEN);
        lanjut.setVisible(tahap < REVIEW);
        if (tahap < REVIEW) lanjut.setText("Lanjut ke " + JUDUL[tahap + 1]);
        onChange.accept(tahap);
    }

    void sorot(JComponent bagian) {
        SwingUtilities.invokeLater(() -> {
            if (!bagian.isShowing()) return;
            JViewport viewport = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, bagian);
            if (viewport == null || viewport.getView() == null) return;
            Point tujuan = SwingUtilities.convertPoint(bagian, 0, 0, viewport.getView());
            int maksimum = Math.max(0, viewport.getViewSize().height - viewport.getExtentSize().height);
            viewport.setViewPosition(new Point(0, Math.min(tujuan.y, maksimum)));
        });
    }
}
