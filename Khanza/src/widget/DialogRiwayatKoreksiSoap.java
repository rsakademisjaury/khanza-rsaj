package widget;

import java.awt.Component;

/** Mempertahankan judul dialog alasan untuk pemanggil SOAP. */
final class DialogRiwayatKoreksiSoap {
    private DialogRiwayatKoreksiSoap() {}

    static String mintaAlasan(Component induk) {
        return DialogRiwayatKoreksi.mintaAlasan(induk, "SOAP");
    }
}
