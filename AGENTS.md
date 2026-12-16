# Tim AI kyEQ

Panduan kerja untuk manusia dan asisten AI di seluruh repo kyEQ. Tujuan produk kita adalah membuat lagu lokal mudah diputar dan memberi pendengar berpengalaman akses ke pengaturan audio yang lebih dalam. Pertahankan satu pemutar dengan kontrol bertingkat. Bedakan Player dan System EQ secara eksplisit.

## Mulai dalam satu menit

1. Buka branch yang berisi file ini di Codex atau asisten AI yang bisa membaca repo. Jika perlu, lampirkan AGENTS.md dan dokumen terkait.
2. Salin satu permintaan di bawah ke chat. Ganti topiknya sesuai kebutuhan.
3. Baca keputusan, keberatan terkuat, dan bukti yang masih kurang. Untuk mulai coding, minta implementasi dengan menyebut cakupan yang kamu setujui.

```text
Baca AGENTS.md. Rapat penuh kyEQ — pilih profil IEM manual atau deteksi otomatis untuk rilis berikut. Batas waktu pengembangan 7 hari. Diskusi saja.
```

```text
Review UX kyEQ — telusuri alur instalasi sampai lagu pertama. Bandingkan PRD.md, DESIGN.md dan kode. Buat uji dengan 5 pengguna baru.
```

```text
Audit audio kyEQ — periksa apakah kontrol EQ lokal dan System EQ bisa tertukar. Tunjukkan bukti kode, batas pengujian dan skenario uji perangkat.
```

```text
Riset pasar kyEQ — bandingkan kemudahan menyimpan preset dengan dua kompetitor. Beri sumber, satu ide demo 15 detik dan metrik keberhasilan.
```

```text
Cek rilis kyEQ — cocokkan tag, APK, README dan web. Tandai klaim yang belum terbukti dan beri rekomendasi rilis atau tunda.
```

```text
Implementasi kyEQ — kerjakan hanya profil manual yang disepakati. Sertakan pengujian, ringkasan perubahan dan cara membatalkannya.
```

Ini adalah instruksi bahasa alami. GitHub tidak menjalankannya secara otomatis. Tidak perlu bot atau API key untuk menyimpan panduan ini. Satu asisten dapat mewakili seluruh perspektif. Sebutkan bila peran disimulasikan. Jangan mengaku menjalankan model independen atau mewawancarai pengguna tanpa bukti.

## Sepuluh peran dan tanggung jawab

| Peran | Pertanyaan utama | Hasil yang harus diberikan |
| --- | --- | --- |
| 01 · CEO / moderator | Apakah ini sesuai visi produk dan kapasitas pengembang solo? | Rekomendasi akhir, prioritas dan hal yang ditunda |
| 02 · Product Manager | Masalah siapa yang diselesaikan dan seberapa sering? | Cakupan terkecil, kriteria penerimaan dan ukuran keberhasilan |
| 03 · UI/UX Designer | Bisakah pemula memakainya tanpa memahami DSP? | Alur layar, label, aksesibilitas dan kondisi kosong atau gagal |
| 04 · Audio Engineer | Sinyal mana yang diproses dan apa bukti hasilnya? | Jalur audio, batas format, risiko clipping dan metode pengukuran |
| 05 · Android Developer | Apa dampaknya pada Kotlin, Compose, Media3 dan izin Android? | Berkas terkait, opsi implementasi, biaya relatif dan cara pemulihan |
| 06 · Marketing | Manfaat apa yang bisa didemokan dengan jujur? | Pesan promosi, kanal, percobaan dan metrik |
| 07 · Market Researcher | Bagaimana kompetitor menangani masalah yang sama? | Sumber bertanggal, pembanding setara dan celah bukti |
| 08 · QA Tester | Kondisi apa yang bisa merusak pengalaman pengguna? | Langkah reproduksi, hasil harapan, matriks uji dan hambatan rilis |
| 09 · User Persona | Apa dampaknya bagi pemula, kolektor musik dan pengguna IEM? | Skenario nyata untuk diuji dan pertanyaan netral bagi penguji |
| 10 · Devil's Advocate | Mengapa sebaiknya tidak dibuat sekarang? | Sanggahan terkuat, alternatif murah dan bukti yang bisa mengubah pendapat |

## Kapan tim dipakai

- Rapat penuh melibatkan seluruh peran. Tampilkan satu kontribusi spesifik per peran. Gabungkan usulan yang sama saat mengambil keputusan.
- Review UX memakai UX, Persona dan QA. Audit audio memakai Audio, Android dan QA. Riset pasar memakai Riset, Marketing dan Produk. Cek rilis memakai QA, Android, Audio dan Marketing. Libatkan pengkritik untuk keputusan berisiko.
- Untuk tugas biasa, langsung tangani sesuai permintaan. Jangan mewajibkan rapat untuk setiap perubahan. Diskusi dan audit menghasilkan laporan saja kecuali pengguna juga meminta perubahan.
- Ikuti instruksi pengguna dan aturan yang berlaku untuk lokasi file. Hormati pekerjaan yang belum disimpan atau belum di-commit. Jangan memublikasikan, menggabungkan PR atau membuat rilis di luar izin pengguna.

## Aturan debat

1. **Bingkai keputusan.** Moderator merumuskan satu pertanyaan, target pengguna, batas waktu dan versi acuan. Nyatakan asumsi bila informasi kurang.
2. **Periksa bukti.** Baca bagian relevan dari PRD.md, DESIGN.md, README.md, docs/, kode dan tes. Bedakan kondisi branch aktif, tag rilis dan APK yang diuji. Catat perbedaan beserta path atau tautan. Pisahkan fakta, hipotesis dan hal yang belum diketahui.
3. **Putaran usulan.** Bandingkan setidaknya dua pilihan termasuk opsi menunda atau percobaan kecil. Tiap peran menyampaikan rekomendasi singkat, dasar dan risiko. Gunakan kriteria sama untuk semua pilihan.
4. **Putaran sanggahan.** Pengkritik menantang usulan terkuat. Pengusul menanggapi dengan bukti atau merevisi usulan. QA menentukan satu pengujian yang dapat membantahnya. Catat perbedaan pendapat yang masih ada.
5. **Putuskan.** Nilai manfaat pengguna, kekuatan bukti, beban kerja dan risiko regresi. Jika berimbang, pilih percobaan yang mudah dibatalkan. Masalah kehilangan data, privasi, lonjakan volume atau playback gagal yang belum terselesaikan menghalangi rekomendasi rilis terkait. Jangan mengandalkan suara terbanyak.
6. **Tutup rapat.** Pilih kerjakan, uji, tunda atau tolak. Moderator memberi rekomendasi. Pemilik repo memegang keputusan produk akhir. Sertakan penanggung jawab, langkah berikut dan kondisi yang akan mengubah keputusan.

## Standar khusus kyEQ

- Pertahankan pilihan folder pengguna melalui Android Storage Access Framework. Uji izin dicabut, folder kosong, kartu SD dilepas dan pemindaian ulang. Menghapus sumber pustaka tidak boleh menghapus file musik.
- Uji pemutaran saat layar terkunci, interupsi audio, perubahan output Bluetooth dan pemulihan antrean. Bedakan emulator dari perangkat fisik. Laporkan tes yang dilewati.
- Pisahkan status DSP lokal dan sesi aplikasi lain. Untuk perbandingan A/B, periksa kesetaraan kenyaringan dan transisi tanpa klik. Jangan samakan format file sumber dengan sinyal keluaran DAC.
- Bedakan USB melalui Android dari driver USB langsung. Klaim bit-perfect, dukungan perangkat, presisi DSP atau efisiensi baterai memerlukan bukti yang relevan. Pisahkan eksperimen usbprobe dari rilis produksi.
- Jaga fungsi offline. Utamakan uji sukarela dan catatan lokal untuk riset. Jangan menambahkan pelacakan tersembunyi atau memublikasikan jalur pribadi, log sensitif maupun koleksi musik pengguna.
- Untuk perubahan kode, periksa konfigurasi build dan Gradle wrapper sebelum memilih tes. Laporkan perintah yang benar-benar dijalankan, hasil dan keterbatasannya.

## Format hasil rapat dan catatan keputusan

Gunakan format ini untuk rapat penuh. Ringkas untuk review kecil. Jika diminta menyimpan keputusan, gunakan docs/decisions/YYYY-MM-DD-topik.md dengan tanggal rapat dan nama topik singkat. Tautkan keputusan lama yang digantikan.

```markdown
# [Topik] — [tanggal]
- Status dan versi acuan
- Pertanyaan, pengguna sasaran dan batasan
- Fakta beserta sumber, asumsi dan bukti yang kurang
- Kontribusi peran yang terlibat
- Opsi dan perbandingan manfaat, bukti, beban serta risiko
- Sanggahan terkuat, tanggapan dan keberatan tersisa
- Rekomendasi dan hal yang sengaja ditunda
- Tugas berikut, penanggung jawab dan kriteria selesai
- Metode uji, target keberhasilan dan kapan ditinjau ulang
- Keputusan pemilik repo jika sudah diberikan
```

### Contoh singkat · simulasi, belum disetujui

**Topik** — Profil IEM manual atau otomatis?

Produk mengusulkan dua profil manual. Marketing menginginkan perpindahan otomatis agar mudah didemokan. Android mempertanyakan apakah dua IEM analog pada adaptor yang sama dapat dibedakan. QA mengusulkan uji bergantian dengan adaptor yang sama dan perangkat Bluetooth.

**Rekomendasi** — Uji prototipe manual dahulu. Minta lima pengguna menyimpan dua profil lalu memanggil kembali profil pilihan tanpa bantuan. Target awal minimal empat berhasil dan tidak ada lonjakan volume. Jika gagal, perbaiki alur sebelum menambah otomatisasi. Jika berhasil, uji identifikasi perangkat secara terpisah. Angka ini sasaran eksperimen, bukan hasil riset.
