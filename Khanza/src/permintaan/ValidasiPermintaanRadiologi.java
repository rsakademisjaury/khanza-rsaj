package permintaan;

import fungsi.akses;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Window;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import permintaan.DialogValidasiPermintaanRadiologi.Kartu;
import permintaan.DialogValidasiPermintaanRadiologi.Rincian;
import rekammedis.RMRiwayatRadiologi;

public final class ValidasiPermintaanRadiologi {
    private static final String PEMERIKSAAN_TERAKHIR =
            "select date_format(timestamp(p.tgl_periksa,p.jam),'%d-%m-%Y %H:%i'), "
            + "coalesce(nullif(d.nm_dokter,''),nullif(p.kd_dokter,'-'),''), "
            + "p.no_rawat,riwayat.no_rkm_medis,pasien.nm_pasien "
            + "from reg_periksa aktif join reg_periksa riwayat on riwayat.no_rkm_medis=aktif.no_rkm_medis "
            + "join periksa_radiologi p on p.no_rawat=riwayat.no_rawat "
            + "left join dokter d on d.kd_dokter=p.kd_dokter "
            + "left join pasien on pasien.no_rkm_medis=riwayat.no_rkm_medis "
            + "where aktif.no_rawat=? and p.kd_jenis_prw=? "
            + "and p.tgl_periksa between date(current_timestamp - interval 7 day) and current_date "
            + "and timestamp(p.tgl_periksa,p.jam)>current_timestamp - interval 7 day "
            + "and timestamp(p.tgl_periksa,p.jam)<=current_timestamp "
            + "order by p.tgl_periksa desc,p.jam desc,p.no_rawat desc limit 1";
    private static final String PERMINTAAN_MENUNGGU =
            "select o.noorder,date_format(timestamp(o.tgl_permintaan,o.jam_permintaan),'%d-%m-%Y %H:%i'), "
            + "o.tgl_permintaan,o.status "
            + "from reg_periksa aktif join reg_periksa riwayat on riwayat.no_rkm_medis=aktif.no_rkm_medis "
            + "join permintaan_radiologi o on o.no_rawat=riwayat.no_rawat "
            + "join permintaan_pemeriksaan_radiologi detail on detail.noorder=o.noorder "
            + "where aktif.no_rawat=? and detail.kd_jenis_prw=? "
            + "and not (riwayat.stts <=> 'Batal') "
            + "and (o.tgl_hasil is null or o.tgl_hasil<'1000-01-01') "
            + "order by o.tgl_permintaan desc,o.jam_permintaan desc,o.noorder desc limit 1";
    private static final DateTimeFormatter WAKTU_SQL = DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm");
    private static final DateTimeFormatter WAKTU_KARTU =
            DateTimeFormatter.ofPattern("dd MMM uuuu '·' HH.mm 'WITA'", Locale.forLanguageTag("id-ID"));

    static final class Hasil {
        final Set<String> diizinkan;
        final List<Kartu> pemeriksaan;
        final List<Kartu> menunggu;

        Hasil(Set<String> diizinkan, List<Kartu> pemeriksaan, List<Kartu> menunggu) {
            this.diizinkan = diizinkan;
            this.pemeriksaan = pemeriksaan;
            this.menunggu = menunggu;
        }
    }

    private ValidasiPermintaanRadiologi() {
    }

    public static Optional<Set<String>> konfirmasi(Component induk, Connection koneksi, String noRawat,
            Map<String, String> tindakan, boolean bolehLanjutTanpaRadiologi) {
        if (tindakan.isEmpty()) {
            return Optional.of(Set.of());
        }
        Hasil hasil;
        try {
            hasil = periksa(koneksi, noRawat, tindakan);
        } catch (SQLException e) {
            System.out.println("Validasi permintaan radiologi: " + e.getSQLState() + " / " + e.getErrorCode());
            DialogValidasiPermintaanRadiologi.tampil(induk, "Pengecekan gagal", "Riwayat belum dapat diperiksa",
                    "Silakan tutup pesan ini, lalu coba simpan permintaan kembali.", List.of(), "", "", "", null);
            return Optional.empty();
        }
        if (hasil.pemeriksaan.isEmpty() && hasil.menunggu.isEmpty()) {
            return Optional.of(hasil.diizinkan);
        }

        boolean diblokir = !hasil.pemeriksaan.isEmpty();
        boolean campuran = diblokir && !hasil.diizinkan.isEmpty();
        List<Kartu> kartu = new ArrayList<>(hasil.pemeriksaan);
        kartu.addAll(hasil.menunggu);
        String status = diblokir ? "Diblokir 7 hari" : "Menunggu pemeriksaan";
        String judul = diblokir ? (campuran ? "Sebagian tindakan diblokir" : "Pemeriksaan sudah dilakukan")
                : "Permintaan sudah ada";
        String keterangan = diblokir ? "Masa blokir dihitung sejak tanggal dan jam pemeriksaan."
                : "Jika dilanjutkan, SIMRS akan mencatat permintaan tambahan.";
        String catatan = diblokir ? "Hasil baca dan foto dapat dilihat di Riwayat Radiologi." : "";
        String lanjut = "";
        String yangLolos = "";
        if (campuran) {
            lanjut = "Lanjutkan yang Lolos";
            List<String> nama = new ArrayList<>();
            for (String kode : hasil.diizinkan) {
                nama.add(tindakan.get(kode));
            }
            yangLolos = "Bisa dilanjutkan · " + String.join(", ", nama);
        } else if (!diblokir) {
            lanjut = "Tetap Lanjutkan";
        } else if (bolehLanjutTanpaRadiologi) {
            lanjut = "Lanjutkan Tanpa Radiologi";
        }
        Kartu riwayatUtama = null;
        if (lanjut.isEmpty() && hasil.pemeriksaan.size() == 1 && hasil.pemeriksaan.get(0).buka != null) {
            riwayatUtama = hasil.pemeriksaan.get(0);
        }
        boolean diterima = DialogValidasiPermintaanRadiologi.tampil(induk, status, judul, keterangan, kartu,
                yangLolos, catatan, lanjut, riwayatUtama);
        return diterima ? Optional.of(hasil.diizinkan) : Optional.empty();
    }

    static Hasil periksa(Connection koneksi, String noRawat, Map<String, String> tindakan) throws SQLException {
        if (koneksi == null) {
            throw new SQLException("Koneksi database tidak tersedia");
        }
        Set<String> diizinkan = new LinkedHashSet<>(tindakan.keySet());
        List<Kartu> pemeriksaan = new ArrayList<>();
        List<Kartu> menunggu = new ArrayList<>();
        boolean aksesRiwayat = akses.getjml1() >= 1 || akses.gettindakan_ralan();
        boolean aksesStatus = akses.getjml1() >= 1 || akses.getpermintaan_radiologi() || akses.getperiksa_radiologi();
        try (PreparedStatement periksa = koneksi.prepareStatement(PEMERIKSAAN_TERAKHIR);
                PreparedStatement cariOrder = koneksi.prepareStatement(PERMINTAAN_MENUNGGU)) {
            periksa.setString(1, noRawat);
            cariOrder.setString(1, noRawat);
            for (Map.Entry<String, String> item : tindakan.entrySet()) {
                String kode = item.getKey();
                String nama = item.getValue();
                periksa.setString(2, kode);
                try (ResultSet hasil = periksa.executeQuery()) {
                    if (hasil.next()) {
                        diizinkan.remove(kode);
                        String dokter = hasil.getString(2);
                        String rawatPemeriksaan = hasil.getString(3);
                        String noRm = hasil.getString(4);
                        String pasien = hasil.getString(5);
                        Consumer<Window> buka = aksesRiwayat && pasien != null && !pasien.isBlank()
                                ? induk -> bukaRiwayat(induk, noRm, pasien, rawatPemeriksaan) : null;
                        pemeriksaan.add(new Kartu("Diblokir 7 hari", List.of(
                                new Rincian("Tindakan", nama),
                                new Rincian("Pemeriksaan", waktuKartu(hasil.getString(1))),
                                new Rincian("Dokter", dokter.isBlank() ? "Belum tercatat" : dokter)),
                                "Lihat Riwayat", buka));
                    }
                }
                cariOrder.setString(2, kode);
                try (ResultSet order = cariOrder.executeQuery()) {
                    if (order.next()) {
                        String nomor = order.getString(1);
                        Date tanggal = order.getDate(3);
                        boolean ranap = "ranap".equals(order.getString(4));
                        Consumer<Window> buka = aksesStatus && tanggal != null
                                ? induk -> bukaStatus(induk, nomor, tanggal, ranap) : null;
                        menunggu.add(new Kartu("Menunggu pemeriksaan", List.of(
                                new Rincian("Tindakan", nama),
                                new Rincian("Diajukan", waktuKartu(order.getString(2))),
                                new Rincian("No. permintaan", nomor)), "Cek Status", buka));
                    }
                }
            }
        }
        return new Hasil(diizinkan, pemeriksaan, menunggu);
    }

    private static String waktuKartu(String waktu) {
        if (waktu == null || waktu.isBlank()) {
            return "Belum tercatat";
        }
        try {
            return LocalDateTime.parse(waktu, WAKTU_SQL).format(WAKTU_KARTU);
        } catch (DateTimeParseException e) {
            return waktu;
        }
    }

    private static void bukaRiwayat(Window induk, String noRm, String nama, String noRawat) {
        RMRiwayatRadiologi riwayat = new RMRiwayatRadiologi(induk, java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        riwayat.setNoRm(noRm, nama, noRawat);
        riwayat.setSize(ukuranRiwayat(induk));
        riwayat.setLocationRelativeTo(induk);
        riwayat.setVisible(true);
    }

    private static void bukaStatus(Window induk, String nomor, Date tanggal, boolean ranap) {
        DlgCariPermintaanRadiologi status = new DlgCariPermintaanRadiologi(
                induk, java.awt.Dialog.ModalityType.APPLICATION_MODAL, false);
        status.isCek();
        status.tampilkanPermintaan(nomor, tanggal, ranap);
        status.setSize(ukuranRiwayat(induk));
        status.setLocationRelativeTo(induk);
        status.setVisible(true);
    }

    private static Dimension ukuranRiwayat(Window induk) {
        var layar = induk.getGraphicsConfiguration().getBounds();
        return new Dimension(Math.min(1120, layar.width - 44), Math.min(750, layar.height - 80));
    }
}
