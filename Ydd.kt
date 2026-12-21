package com.example.rpfeditor

import java.util.Locale

// ===== Konversi model .ydd PC -> Android (v0.9.8) =====
// v0.9.8: video Yudha hoodie ghost saja bidang putih
// polos di sisi pinggang, tanpa konversi tekstur
// berantakan. Bedah file: hanya 8 dari 6.137 vertex
// anomali Colour0+Colour1 putih penuh dan UV pojok
// tekstur, membentuk strip polos itu; tiap vertex
// anomali punya duplikat posisi persis berpola normal.
// Vertex anomali stride-72 kini menyalin ekor
// warna/UV/tangent (+32..+72) dari duplikat normalnya
// saat konversi; posisi, bobot, tulang, skeleton,
// boots, dan celana tidak disentuh. Belum terbukti di
// perangkat; ini APK uji.
// v0.9.7: uji perangkat v0.9.6 hoodie ghost masih
// bergaris hitam berkedip, jadi matriks bukan
// penyebabnya. Yang sama di v0.9.4/v0.9.6 tetapi
// tidak ada di pakaian asli Android: palet geometry
// 83 entri dengan indeks berbobot lengan kanan 64
// (MH_R_Elbow) dan 65 (RB_R_ArmRoll), melewati batas
// aman 64 matriks palet skinning, padahal tulang
// berbobot hanya 21. Palet geometry pakaian
// stride-72 di atas 64 kini dipadatkan ke tulang
// berbobot urut menaik (83 -> 21, indeks tertinggi
// 20) dan index blend di-remap; skeleton, matriks,
// hash, pasangan, boots, dan celana tidak disentuh.
// Belum terbukti di perangkat; ini APK uji.
// v0.9.6: uji perangkat v0.9.4 hoodie ghost tampil
// tetapi garis hitam tipis berkedip; pemangkasan
// tulang v0.9.5 membuat bug memburuk sehingga dicabut
// (basis kembali v0.9.4). Bedah matriks: hoodie ghost
// skeleton-nya kerangka ped penuh dengan
// SKEL_Spine_Root, dan matriks inverse-bind tulang
// turunan Spine_Root masih frame dunia PC (z naik),
// sedangkan file pakaian asli Android (uppr_012,
// ESSENTIAL, uppr_009) frame komponen. Transformasi
// baris (-baris2, baris1, baris0) + translasi
// t + 0,018706*(baris0'+baris2') terbukti offline
// menghasilkan matriks spine/lengan/clavicle persis
// file asli (selisih < 0,00002). Boots/celana ghost
// tidak punya Spine_Root dan matriksnya sudah persis
// pola asli, jadi tidak disentuh. Belum terbukti di
// perangkat; ini APK uji.
// v0.9.4: mod ghost kiriman Yudha, ketiga .ydd PC
// native dilewati saat konversi ON. Hoodie
// uppr_028_u dan boots feet_001_u ditolak pointer
// asing: array geometry satu pointer menumpang di
// shaderIndex+8; alias persis itu kini diizinkan
// sempit. Celana lowr_001_u ditolak pola shader:
// wrinkle PC native 0x83fb2c58 20 parameter kini
// dinormalkan seperti ped/ped_alpha. Belum terbukti
// di perangkat; ini APK uji.
// v0.7.86: dua file gagal kiriman Yudha. (1) uppr_009_u
// dilewati "hasil konversi tidak valid (page map)":
// layout page graphics hasil memilih page 1 MiB yang
// ditolak verifikasi sendiri, padahal layout asli PC
// (512 KiB x3 + 32 KiB) memuat tekstur tertanam hasil
// konversi dan lolos verifikasi. Pemilihan layout
// graphics kini hanya mempertimbangkan layout yang
// lolos verifikasi page map (sama dengan asli/template
// atau tiap page 8-256 KiB), dengan cadangan layout
// pecah <=256 KiB bila belum ada yang muat. (2)
// p_head_014 dilewati geometry besar layout tidak
// dikenal: satu geometry stride 36 byte (posisi,
// normal, Colour0, UV bergeser -16), satu bahan
// 0xe4df46d5, tanpa skeleton. Permintaan Yudha: pola
// itu terdeteksi otomatis aman tanpa konversi dan
// dipasang apa adanya seperti Shark, tidak terlewati,
// harus berhasil replace. Belum terbukti di perangkat;
// ini APK uji.
// v0.7.84: uji perangkat Yudha, helm Shark PC native
// dipasang TANPA konversi sama sekali ternyata tampil
// dan tidak crash, sedangkan hasil konversi v0.7.81-
// v0.7.83 tidak tampil. Kesimpulan sementara mod Nexx
// yang bermasalah. Permintaan Yudha: aplikasi otomatis
// mendeteksi file seperti helm Shark yang tidak butuh
// konversi dan memasangnya apa adanya. Deteksi sempit
// pola terbukti Shark saja: root dictionary vtable
// 0x100000000 + layout PC native sah, satu drawable/
// satu model tanpa skeleton, dua geometry declaration
// prop PC 52 byte persis, dua bahan ped + ped_alpha.
// File seperti itu dipasang byte-per-byte apa adanya
// walau konversi .ydd ON, sama seperti ped utuh;
// .ytd tetap mengikuti pilihannya sendiri. Nexx
// (ekspor Sollumz), pakaian, dan rambut tidak masuk
// pola ini dan tetap dikonversi seperti sebelumnya.
// Belum terbukti di perangkat; ini APK uji.
// v0.7.83: uji perangkat v0.7.82, helm Shark tetap
// tidak tampil dan tidak crash. Format titik 52->64
// byte kemarin bukan penyebabnya atau belum cukup:
// data titik/indeks/bahan/tekstur hasil sudah benar.
// Bedah file: angka ukuran kelompok bahan +0x30 hasil
// konversi Shark masih pola PC tertulis 4, sedangkan
// semua 340 contoh asli streamedpedprops mengikuti
// jumlah bahannya (satu bahan 8, dua bahan 11),
// helm Nexx yang terbukti tampil 11, pakaian terbukti
// 8. Satu variabel sesuai rencana yang disetujui
// Yudha: angka itu ditulis mengikuti pola asli
// Android berdasarkan jumlah bahan (Shark 4->11);
// mod yang angkanya sudah benar tidak berubah.
// Format titik, bahan, tekstur, pop up, background,
// warna aksen serta jalur pakaian/rambut tidak
// disentuh; regresi ESSENTIAL dan hasil Nexx aman
// wajib byte-identik. Belum terbukti di perangkat;
// ini APK uji.
// v0.7.82: uji perangkat v0.7.81, helm Shark aman
// tidak crash tetapi mod tidak tampil sama sekali.
// Bedah file: Shark PC native tiap titik modelnya
// 52 byte/5 unsur (posisi, normal, Colour0, UV0,
// tangent), sedangkan semua 191 bagian model p_head
// asli Android 64 byte/7 unsur dan helm Nexx yang
// terbukti tampil juga 64 byte. Konverter v0.7.81
// baru mengubah bahan/tekstur Shark, data titiknya
// masih format PC sehingga game tidak menggambarnya.
// Satu variabel sesuai rencana yang disetujui Yudha:
// khusus geometry tanpa tulang dengan declaration
// persis pola prop PC 52 byte itu, tiap titik
// diperluas ke 64 byte pola asli Android: posisi/
// normal/Colour0/UV0/tangent dipertahankan persis,
// Colour1 yang kurang diisi nol dan UV1 diisi
// (1,0), nilai mayoritas contoh asli p_head dan
// template slot 16. Declaration hasil persis pola
// asli Android, data baru di blok ekor sejajar 64,
// data lama dinolkan. Bahan/tekstur/pop up/
// background/warna aksen serta jalur pakaian/rambut
// tidak disentuh; regresi ESSENTIAL dan hasil Nexx
// aman wajib byte-identik. Belum terbukti di
// perangkat; ini APK uji.
// v0.7.81: pindah jalur dari Nexx (v0.7.80 tetap crash
// di perangkat) ke perilaku aman v0.7.71 (helm tampil
// tidak crash, lapisan kaca hitam kadang berkedip)
// ditambah perbaikan konversi helm Shark yang terlewati:
// file PC native vtable-nya alamat 0x140xxxxx basis PC,
// root dictionary + tekstur tertanam vtable-nya
// 0x100000000, dan tipe parameter shader bergeser
// (diffuse tidak ada, vektor 0xa701..0xa001). Layout
// yang sah dinormalkan menurut peran struct dan pola
// tipe dua hash bahan yang dikenal, urutan bahan
// kebalik (tembus pandang dulu, pekat kedua) disamakan
// jenisnya ke template seperti Nexx agar tidak crash.
// Pakaian/rambut tidak disentuh; regresi ESSENTIAL
// wajib byte-identik. Belum terbukti di perangkat.
// v0.7.71: uji perangkat v0.7.70, helm Nexx tidak
// crash lagi dan tampil, tetapi hitam kadang berkedip:
// lapisan bahan kedua aslinya tembus pandang
// (ped_alpha 0x44789aa6) digambar pekat sesudah
// jenisnya disamakan ke ped template di v0.7.70.
// Bedah offline membuktikan jumlah tekstur bahan
// kedua sudah 5 sejak v0.7.64 (byte +0x27 hasil
// v0.7.69 yang crash pun 5), jadi mengembalikan
// seluruh jenis bahan ke ped_alpha akan menghasilkan
// byte persis hasil v0.7.69 yang crash. Satu variabel
// pembeda sesuai maksud rencana yang disetujui Yudha
// (tembus pandang kembali, jumlah tekstur 5 tetap):
// struct bahan kedua tetap persis template v0.7.70
// yang terbukti tidak crash, hanya byte bucket alpha
// mod asli +0x11/+0x20 (1/2, pola bucket/mask:
// ped 0/1, ped_alpha 1/2, rambut 3/8) dikembalikan.
// Hash/pasangan hash/jumlah parameter 13/jumlah
// tekstur 5/ukuran/isi parameter tidak berubah.
// Pakaian/rambut di luar gerbang sempit v0.7.70 tidak
// disentuh; regresi ESSENTIAL wajib byte-identik.
// Belum terbukti di perangkat; ini APK uji.
// v0.7.70: uji perangkat v0.7.69, helm Nexx masih
// crash persis sama dengan v0.7.68 (titik dan alamat
// kosong tidak berubah), jadi pasangan bahan kedua
// v0.7.69 bukan penyebabnya. Alamat crash terbaca
// angka 25,25, persis isi parameter vektor bahan
// helm: game membaca isi parameter sebagai penunjuk.
// Bedah file: helm asli satu bahan 13 parameter hash
// 0x34d90761, bahan pertama mod sama persis, bahan
// kedua mod jenis lain (hash 0x44789aa6, 12 parameter
// tanpa slot 0x300, field struct +0x11/+0x20 beda).
// Konverter menyamakan jumlah/slot bahan kedua ke
// bahan pertama (sisipan 0x300 v0.7.64) tetapi
// jenisnya tetap jenis kedua, jadi game membaca
// bahan kedua menurut jenisnya sendiri lalu parameter
// vektor terbaca penunjuk dan crash. Satu variabel
// sesuai rencana yang disetujui Yudha: khusus prop
// satu drawable/satu model tanpa skeleton dua
// geometry/dua bahan sedangkan file asli satu bahan,
// bahan kedua disamakan jenisnya mengikuti bahan
// file asli (field struct shader +0x08..+0x2f persis
// template: hash, pasangan hash, jumlah, ukuran,
// byte jenis), sedangkan isi parameter tetap dari
// mod (diffuse/normal/spec/vektor mod, slot 0x300
// givemechecker sisipan). Gerbang sempit: bahan
// pertama hash-nya sama template dan susunan tipe
// bahan kedua sesudah sisipan sama persis template.
// Pakaian/rambut punya skeleton, tidak disentuh;
// regresi ESSENTIAL wajib byte-identik. Catatan:
// bila bahan kedua kaca tembus pandang, jenis
// template bisa membuatnya tidak tembus pandang.
// Belum terbukti di perangkat; ini APK uji.
// v0.7.69: uji perangkat v0.7.68, helm Nexx masih
// crash di titik yang sama; nama tekstur tertanam
// v0.7.68 belum menyelesaikan. Bedah file membuktikan
// cacat berikutnya: mod Nexx dua geometry dan dua
// shader, shader-index PC-nya [0,1] (geometry kedua
// memakai bahan kedua), tetapi blok model hasil selalu
// menolkan area shader-index sehingga kedua geometry
// memakai bahan pertama. Di file Android asli area itu
// satu slot 8 byte per geometry (stripper asli LOD1
// satu geometry nilainya 1 di slot pertama). Satu
// variabel sesuai rencana yang disetujui Yudha: khusus
// prop satu drawable/satu model tanpa skeleton dengan
// dua geometry dan dua shader, shader-index PC ditulis
// ke slot 8 byte tiap geometry hasil mengikuti mod
// aslinya. Pakaian/rambut punya skeleton, tidak
// disentuh; regresi ESSENTIAL wajib byte-identik.
// Belum terbukti di perangkat; ini APK uji.
// v0.7.68: uji perangkat v0.7.67, helm Nexx langsung
// crash saat slot 17 dipilih, mundur dari v0.7.66 yang
// sempat tampil. Bedah ulang membuktikan isian
// group+0x40 v0.7.67 salah baca: di file asli daftar
// shader kebetulan terletak sesudah group, sedangkan
// di helm Nexx daftarnya di tempat lain dan sudah
// benar; yang diisi kemarin ruang kosong sesudah
// group. Isian itu dibatalkan, kembali persis
// v0.7.66. Satu perubahan baru sesuai rencana yang
// disetujui Yudha: nama dua tekstur tertanam prop
// pola orderedTemplateTex (normal/spec helm Nexx,
// nama ekspor terpotong "ormal"/"Specolor") diganti
// mengikuti file asli (p_head_normal_017/
// p_head_spec_017) termasuk hash texture dictionary,
// string baru di slack ekor karena lebih panjang.
// Pakaian/rambut di luar pola sempit itu tidak
// disentuh. Belum terbukti di perangkat; APK uji.
// v0.7.66: uji perangkat v0.7.65, helm Nexx crash lagi
// tetapi berubah bentuk: tidak ada penolakan file dan
// tidak ada salinan dari alamat kosong yang sama,
// game berhenti sedikit sesudahnya membaca bagian
// kosong lain (fault 0xb0). Nama tekstur utama sudah
// benar; yang masih beda jelas nama model di dalam
// file: mod p_headahh_000 (nama versi MP, hash
// dictionary JOAAT nama itu) sedangkan file asli
// p_head_017.#dd (hash JOAAT p_head_017). Satu
// variabel sesuai rencana yang disetujui Yudha:
// prop satu drawable/satu model tanpa skeleton yang
// nama modelnya beda dari file asli diganti nama
// (drawable+0xa8) dan hash dictionary-nya mengikuti
// file asli. Pakaian/rambut punya skeleton dan
// terbukti jalan walau nama modelnya beda nomor,
// jadi tidak disentuh; regresi ESSENTIAL
// byte-identik. Belum terbukti di perangkat; ini
// APK uji.
// v0.7.65: uji perangkat v0.7.64, helm Nexx tidak lagi
// ditolak saat dimuat (slot kosong kedua bagian beres),
// tetapi crash sesudahnya menyalin dari alamat kosong.
// Nama placeholder diffuse mod terpotong jadi "1" di
// kedua shader, sedangkan file asli p_head_017 namanya
// p_head_diff_017_a sama dengan tekstur di .ytd warna,
// jadi game tidak menemukan pasangannya. Satu variabel
// sesuai rencana yang disetujui Yudha: nama diffuse
// yang terpotong sangat pendek (<= 3 huruf, tidak
// mungkin cocok tekstur .ytd mana pun) diganti mengikuti
// file asli di kedua bagian helm; struct placeholder
// mod dipertahankan, hanya namanya berubah. Nama
// diffuse pakaian yang wajar (panjang) tidak disentuh,
// regresi ESSENTIAL byte-identik. Belum terbukti di
// perangkat; ini APK uji.
// v0.7.62: uji perangkat v0.7.61, helm Nexx masih
// crash Invalid fixup ptr=0x30000 saat slot topi 17
// dipilih; angka hash v0.7.61 sudah hilang, jadi
// perbaikan kemarin bekerja. Bedah tiga file: slot
// tekstur 0x300 mod kosong (nilai 0), sedangkan file
// asli p_head_017 slot yang sama terisi placeholder
// givemechecker, dan slot 0x200 kosong di kedua file
// tetap kosong. Satu variabel sesuai rencana yang
// disetujui Yudha: slot tekstur mod yang kosong
// padahal template aslinya terisi placeholder diisi
// placeholder yang sama persis mengikuti template
// (nama + struct), array parameter ditulis ulang.
// Slot yang kosong di kedua file dan slot berisi
// tekstur tertanam tidak disentuh. Belum terbukti di
// perangkat; ini APK uji.
// v0.7.61: uji perangkat v0.7.60, helm Nexx hasil
// konversi crash Invalid fixup ptr=0x34d90761 saat slot
// topi 17 dipilih. File sesudah replace identik hasil
// offline; bedah melawan template asli p_head_017 dan
// mod aslinya: hash shader ditulis ke placeholder
// tekstur pertama +0x08, padahal di kedua file itu
// field tersebut nol dan game membacanya sebagai
// pointer. Sebabnya hash shader dibaca/ditulis di
// group+0x58, yang hanya kebetulan benar bila shader
// inline di group+0x50 (hash di shader+0x08). Pada
// helm ini shader tidak inline (2 shader, placeholder
// diffuse menempati group+0x50), jadi hash template
// menimpa placeholder+0x08. Satu variabel: hash shader
// selalu dibaca/ditulis di shader+0x08; verifikasi
// hasil menolak field +0x08 struct tekstur parameter
// shader yang bukan nol dan bukan pointer sah.
// Pakaian/rambut shader inline hasilnya byte-identik.
// Belum terbukti di perangkat; ini APK uji.
// v0.7.59: prop helm Nexx p_head_017 hasil ekspor Sollumz
// ditolak tidak terbaca: vtable-nya alamat PC asli
// 0x7ff... (bukan placeholder hash file PC lama), root
// dictionary-nya bukan vtable, slot parameter shader
// kosong (tipe tekstur 0 / vektor 1), dan tekstur
// tertanam normal/spec 4096x2048 DXT5 namanya terpotong
// sehingga tidak cocok template dan graphics hasil
// raksasa gagal verifikasi page map. Perbaikan: pola
// Sollumz dikenali dari layout dictionary/drawable/
// shader group/model/geometry yang sah, vtable-nya
// dinormalkan ke placeholder PC menurut peran struct,
// slot shader diisi menurut urutan parameter (tekstur
// tertanam pertama normal 0x400, kedua spec 0x500,
// vektor bb01 turun), dan prop satu drawable dengan
// dua tekstur tertanam DXT5 besar dicocokkan berurutan
// ke dua tekstur tertanam ASTC template tujuan agar
// dikonversi mengikuti ukuran/format asli. Pakaian/
// rambut pola lama tidak disentuh. Belum terbukti di
// perangkat; ini APK uji.
// v0.7.58: uji perangkat v0.7.57, stripper_01/02 model
// lain (Honoka/Mai, masing-masing 2 drawable, skeleton
// tubuh lengkap 104 tulang, dua field jumlah tulang
// sama) masih dilewati konverter. Bedah file masuk
// membuktikan deteksi isi lolos; satu-satunya cabang
// penolak yang tersisa adalah syarat file tujuan:
// tujuan tidak terbaca (inspect null, mis. header
// tersamar/versi beda) dihitung 0 drawable lalu deteksi
// dibatalkan, sama seperti tujuan satu drawable.
// Perbaikan: tujuan tidak terbaca tidak lagi membatalkan
// deteksi ped utuh yang kuat. Tujuan satu drawable
// tetap diblokir kecuali file aslinya sendiri punya
// skeleton tubuh lengkap (slot ped satu drawable);
// slot pakaian skeletonnya tidak lengkap tetap
// mengikuti ON/OFF lama. Belum terbukti di perangkat;
// ini APK uji.
// v0.7.57: ped utuh Mai Shiranui (a_f_y_topless_01 diganti
// nama jadi s_f_y_stripper_02) dilewati konverter: geometry
// besar vertex/index 65532 layout tidak dikenal. Bedah file:
// ped utuh PC hanya 2 drawable (syarat lama >= 4 tidak
// terpenuhi), tetapi skeleton tubuh lengkap 104 tulang,
// dua field jumlah tulang sama (104/104), semua nama wajib
// pelvis/spine/head/upperarm/hand/thigh/foot ada. Pakaian/
// rambut PC pembanding selalu 1 drawable dan skeletonnya
// tidak lengkap (maksimal 6/7 nama wajib, Kappa 83 tulang
// tanpa head); aksesori _p 3 drawable tanpa skeleton.
// Perbaikan: syarat drawable ped utuh diturunkan >= 2,
// skeleton tubuh lengkap tetap wajib, tujuan satu drawable
// tetap membuat deteksi meragukan. Belum terbukti di
// perangkat; ini APK uji.
// v0.7.54: uji perangkat membuktikan file ped utuh PC
// (s_f_y_stripper 7 drawable, skeleton 128 tulang) jalan
// apa adanya dengan konversi .ydd OFF dan tampil utuh,
// sedangkan hasil konversi crash Invalid fixup di
// crSkeletonData walau tulang dipangkas <=127 (v0.7.53).
// Dugaan batas tulang gugur; yang bermasalah
// restrukturisasi besar konverter pada ped utuh.
// Perbaikan: ped utuh terdeteksi kuat dari isi (drawable
// >=4, skeleton tubuh lengkap pelvis/spine/head/arms/
// hands/legs/feet, tulang besar, dua field jumlah
// tulang sama, template tujuan multi-drawable bila ada)
// dipasang byte-per-byte apa adanya walaupun konversi
// .ydd ON; .ytd tetap mengikuti pilihannya sendiri.
// Struktur meragukan mengikuti ON/OFF lama.
// v0.7.53: basis layout v0.7.50 (relokasi skeleton
// v0.7.51/v0.7.52 dibatalkan; pemindahan tulang ke ekor
// file terbukti memicu penunjuk rusak baru ptr=0x150400
// walau data tulang utuh 128). Bedah offline hasil
// v0.7.50 melawan file asli patchday: semua bagian
// bersih kecuali skeleton mod 128 tulang/191 bucket
// hash/148 pasang, sedangkan asli Android 104/107/120
// dan pakaian/rambut terbukti jalan 8-24 tulang; crash
// selalu di konstruktor crSkeletonData. Calon penyebab:
// jumlah tulang/bucket melewati batas 127. Perbaikan
// khusus pola ped utuh (template ada, jumlah drawable
// beda, drawable >1) bila tulang atau bucket >127:
// tulang tanpa bobot vertex sama sekali di semua
// geometry dibuang (stripper_02: 20 tulang, tersisa
// 108 berbobot; stripper_01: 16 tulang, tersisa 112
// karena 20/21/100/101 berbobot di file itu), palet
// bone geometry, index blend vertex, field model
// 256+palet, data tulang 0x50/tulang, dua matriks,
// array induk (induk terdekat yang dipertahankan),
// pasangan tulang, dan tabel hash nama (bucket prima
// <=127) di-remap di tempat sebelum konversi biasa.
// Nama/induk/pasangan/matriks tulang terpakai
// diverifikasi tidak berubah; hasil akhir diverifikasi
// tulang/bucket <=127. Pakaian/rambut dan tanpa
// template tidak disentuh.
// v0.7.50: uji perangkat v0.7.49 masih crash Invalid fixup
// yang sama persis (ptr sama), padahal isi file hasil
// replace terbukti berubah dari v0.7.47 (241 qword vtable
// di stripper_01): jalur template patchday sudah terpicu,
// jadi vtable bukan penyebabnya. Bedah ulang shader:
// parse() hanya membaca shader pertama tiap drawable
// (sg+0x40), padahal drawable ped utuh punya 2 shader
// (array di sg+0x10, jumlah di sg+0x18). Shader kedua
// stripper_02 drawable 1 dan 5 tertinggal persis PC:
// tanpa slot 0x200 yang selalu ada di semua shader file
// Android asli backup (13 parameter, hash 0x34d90761
// tetap, +0x14=336, +0x16=432), sedangkan shader pertama
// hasil konversi lama malah 14 parameter dengan slot
// 0x600 ENVEFF dan hash varian 0xdb41829e yang tidak ada
// di ped Android asli. Perbaikan satu pola shader ped
// utuh (template ada, jumlah drawable beda, drawable >1):
// semua shader tiap drawable dibaca dan dikonversi,
// sisipan hanya slot 0x200 kosong seperti aslinya, hash
// shader/group dipertahankan, field ukuran mengikuti
// aslinya (shader ped 0x34d90761: +0x14 +16, +0x16 +32).
// Pakaian/rambut satu drawable tidak berubah: shader
// tunggalnya tetap jalur template/keepSimple lama.
// v0.7.49: uji perangkat v0.7.48 crash Invalid fixup yang
// sama persis, dan file hasil replace yang dikirim Yudha
// identik byte-per-byte dengan hasil v0.7.47. Bedah file
// backup asli patchday4ng: 16 byte pertama
// s_f_y_stripper_01/02.ydd tersamar (magic RSC7 tidak ada),
// payload deflate mulai di offset +16 dan inflate-nya
// memberi dictionary vtable build patchday 0x140571048.
// Di aplikasi, template diambil lewat extractEntryBytes
// yang menyalin byte tersimpan apa adanya, jadi
// templateOf() gagal di Rsc7.parse (magic tidak cocok),
// template selalu null, dan perbaikan vtable v0.7.48 tidak
// pernah terpicu di perangkat; uji konverter v0.7.48 lolos
// karena header template direkonstruksi manual di harness.
// Bukti harness: template tersamar menghasilkan output
// identik v0.7.47, template berheader rekonstruksi
// menghasilkan vtable patchday (dictionary 0x140571048,
// skeleton 0x140613d68, dst). Perbaikan: extractResource
// membangun ulang header RSC7 dari flags TOC bila magic
// tersimpan tidak cocok (seperti resource besar), dan
// templateOf() menerima header tersamar langsung sebagai
// cadangan (inflate payload, seluruhnya system segment).
// v0.7.48: uji perangkat v0.7.47, mod ped utuh
// s_f_y_stripper_01/02 berhasil di-import ke patchday4ng
// tetapi game crash Invalid fixup di crSkeletonData.
// Bedah file sesudah replace vs backup asli patchday4ng:
// file asli patchday memakai vtable build lain (dictionary
// 0x140571048, skeleton 0x140613d68, dst), sedangkan
// parse() hanya menerima vtable dictionary Android lama
// 0x140571578, sehingga templateOf() mengembalikan null
// dan hasil konversi memakai vtable lama untuk semua
// struct, termasuk skeleton. File hasil replace terbukti
// identik byte-per-byte dengan konversi tanpa template.
// Perbaikan: parse menerima vtable dictionary Android
// build lain (rentang 0x140000000..0x141000000) dan versi
// resource template berapa pun; templateOf mengambil
// vtable per peran dari template (skeleton dicari di semua
// drawable, bukan hanya drawable pertama yang pada ped
// utuh tidak punya skeleton; placeholder dari parameter
// shader; tekstur tertanam dari struct-nya, atau diturunkan
// dari placeholder bila template tidak punya tekstur
// tertanam; texture dictionary dicari di semua shader
// group). Bila jumlah drawable template beda dengan mod
// (ped utuh 7 vs asli 16/20), shader/bounds/nama drawable
// pertama template tidak diterapkan ke semua komponen,
// hanya vtable-nya yang diikuti. Pakaian/rambut satu
// drawable tidak berubah.
// v0.7.47: mod ped utuh s_f_y_stripper_01/02 (7 drawable)
// ditolak "struktur shader tidak dikenal". Bedah file asli:
// satu komponen shader-nya 10 parameter (diffuse/spec/
// ENVEFF + 7 vektor, hash 0x44789aa6) dengan field ukuran
// shader+0x14 = 272. Rumus validasi lama menganggap
// +0x14 >= 128 + 16*parameter (288), padahal pola semua
// shader yang dikenal adalah +0x14 = 16*(parameter +
// parameter vektor): pakaian 12/8=320, sederhana 14/8=352,
// wrinkle 20/8=448, rambut 18/14=512, komponen ini
// 10/7=272. Validasi dilonggarkan ke rumus itu. Selain
// itu template shader sekarang dicocokkan per drawable
// (indeks sama bila jumlah shader template sama), bukan
// shader pertama untuk semua komponen, agar hash/ukuran
// tiap komponen mengikuti komponen aslinya; file satu
// drawable (pakaian/rambut) tidak berubah. Sesudah itu
// masih ada tiga penghalang file ped utuh: blok struct
// hasil pecah melewati slack ekor (system diperbesar
// kelipatan 256 KiB), alokasi shader-index lama ternyata
// array u16 (gc*8 menolak pointer LOD sah), dan decl
// 16 byte yang langsung diikuti data vertex.
// v0.7.46: uji perangkat v0.7.45 bagian atas tudung hoodie
// ESSENTIAL sudah aman, hanya bagian dalam tudung masih
// putih/tembus. Bedah spec tertanam hair_spec_002 (pinjaman
// tekstur rambut): format DXT5 256x256 sama seperti spec
// Kappa dan pasangan teruji uppr_012, RGB konstan (24,29,57)
// mirip daerah uppr_012 (21,29,57), jadi warna/format spec
// bukan bedanya. Satu-satunya kanal yang beda: alpha spec
// ESSENTIAL konstan 255, sedangkan spec template uppr_012
// alpha 56 dan jeans ped_enveff alpha 89; Kappa alpha 255
// tetapi shader-nya wrinkle, bukan ped_enveff sederhana.
// Satu variabel: pada jalur keepSimpleShader pakaian
// stride-72, spec slot 0x500 DXT5 yang alpha-nya konstan
// 255 dan namanya tidak cocok template dinormalkan alpha-nya
// ke alpha spec template; RGB, format, ukuran, nama, normal,
// diffuse, shader, geometry, Colour0 tidak disentuh. Jeans
// alpha spec-nya bukan 255, Nike/Kappa jalur wrinkle, dan
// rambut stride-64 tidak berubah.
// v0.7.45: uji perangkat v0.7.44 bagian dalam tudung hoodie
// ESSENTIAL masih putih/bolong; dugaan ENVEFF_Gray juga bukan
// penyebabnya (slot 0x600 kosong pun sama). ENVEFF ternyata
// efek kotoran/salju (SnowSampler), bukan refleksi. Bedah
// pencahayaan vs Kappa (tudung benar) dan pasangan teruji
// uppr_012: spec ESSENTIAL konstan (24,29,57,255) mirip
// Kappa, normal daerah tudung moderat, diffuse tudung gelap,
// winding/tangent konsisten. Satu-satunya nilai shader yang
// unik nol: vektor 0xbb01 (umGlobalParams) z,w = 0,0,
// sedangkan Kappa 0,379, uppr_012/feet/jeans/Nike 7,7 atau
// 5,5. Satu variabel: pada jalur keepSimpleShader, bila
// 0xbb01 z,w PC nol dan template tidak nol, z,w diisi dari
// template (xy PC dipertahankan); spec, normal, diffuse,
// shader hash, geometry, Colour0 tidak disentuh. Jeans
// z,w-nya sudah 7,7 sehingga tidak berubah; Nike/Kappa
// jalur wrinkle dan rambut tidak berubah.
// v0.7.44: uji perangkat v0.7.43 lengan hoodie ESSENTIAL
// sudah benar dan samping benar, hanya bagian dalam tudung
// masih putih seperti bolong. Bedah geometry: tudung punya
// lapisan dalam lengkap (2056 segitiga menghadap ke dalam,
// normal ke dalam, UV diffuse gelap opak, bone/tangent sama
// dengan lapisan luar) dan hasil konversi mempertahankan
// semua 27278 segitiga + winding persis aslinya, jadi bukan
// permukaan hilang. Yang ditambah konversi terhadap mod PC
// aslinya hanya slot 0x600 ENVEFF: shader PC ped
// (0x34d90761) tidak punya ENVEFF sama sekali, sisipan
// placeholder ENVEFF_Gray diduga membuat refleksi lingkungan
// putih di permukaan dalam tudung yang menghadap kamera dari
// bawah. Kappa yang tampil benar slot 0x600-nya kosong.
// Satu variabel: pada jalur keepSimpleShader untuk hash PC
// yang aslinya tanpa ENVEFF, slot 0x600 sisipan dikosongkan
// (null) seperti Kappa; hash/parameter lain, diffuse, spec,
// normal, geometry, Colour0 tidak disentuh. Jeans yang hash
// PC-nya sudah ped+ENVEFF tetap memakai ENVEFF_Gray.
// v0.7.43: uji perangkat v0.7.42 hoodie ESSENTIAL masih
// bolong di lengan/tudung; dugaan Colour0 juga bukan
// penyebabnya. Bedah file hasil replace Yudha vs pasangan
// teruji uppr_012: diffuse/geometry/blend bersih, tetapi
// tekstur normal tertanam slot 0x400 (hair_normal_002)
// tertinggal DXT5 PC karena namanya tidak cocok template,
// sedangkan normal template pakaian ATI2. Rencana satu
// variabel yang disetujui Yudha: hanya normal tertanam
// slot 0x400 pakaian stride-72 beralpha opak yang namanya
// tidak cocok template dikonversi DXT5 -> ATI2 mengikuti
// format/ukuran/mip normal template; nama, spec, diffuse,
// shader, geometry, blend, Colour0 tidak disentuh. Rambut
// stride-64 tetap jalur lama slotless.
// v0.7.42: uji perangkat v0.7.41 hoodie ESSENTIAL masih
// bolong seperti renda di lengan/tudung, dugaan wrinkle
// v0.7.41 terbukti bukan penyebabnya. Perbandingan dengan
// pasangan teruji uppr_012_u.ydd + uppr_diff_012_a_uni.ytd
// (dan Nike/jeans/feet/lowr): diffuse ESSENTIAL opak dan
// bersih, normal/spec tertanam polos, segitiga hasil
// konversi identik aslinya. Satu-satunya data vertex yang
// menyimpang dari semua pembanding adalah Colour0 putih
// penuh (255,255,255,255) di semua vertex; pakaian vanilla
// dan mod yang tampil utuh memakai Colour0 oranye sekitar
// (255,128,0,255) karena Colour0 adalah data pencahayaan
// ped, bukan warna kain. Hijau/biru penuh diduga dibaca
// shader Android sebagai mask efek lingkungan/salju
// sehingga lengan dan tudung berbintik putih. Perbaikan
// satu variabel: Colour0 putih penuh pada geometry pakaian
// stride-72 dinormalkan ke oranye vanilla (255,128,0,255).
// Rambut stride-64 tidak disentuh (biru 255 sah di sana),
// Colour0 lain yang sudah berpola oranye tidak berubah.
// v0.7.41: uji perangkat v0.7.40 hoodie ESSENTIAL tampil
// tanpa crash tetapi lengan dan tudung kepala bolong seperti
// renda. Penyebab: mod PC shader ped sederhana (12 parameter,
// tanpa slot wrinkle ma/mb/wa/wb) dinaikkan ke shader template
// ped_wrinkle_enveff (20 parameter) dengan mask wrinkle
// placeholder givemechecker; kekuatan wrinkle adalah dot
// bobot animasi dengan isi mask, jadi checker membuat normal
// ekstrem bintik-bintik di area wrinkle aktif (lengan/tudung),
// badan depan yang bobotnya nol tampil utuh. Perbaikan: bila
// PC tidak punya slot wrinkle tetapi template punya dan varian
// Android shader PC dikenal (0x34d90761 -> ped+ENVEFF seperti
// feet asli Android, 14 parameter), shader PC dipertahankan
// apa adanya hanya disisipi slot 0x200 kosong + 0x600 ENVEFF,
// hash mengikuti varian, bukan template wrinkle. Jalur
// placeholder givemechecker v0.7.40 hanya tersisa untuk varian
// tidak dikenal.
// v0.7.40: slot tekstur detail template (ma/mb/wa/wb) yang
// hilang di mod PC shader sederhana (uppr_030 ESSENTIAL,
// lowr_020) diisi placeholder givemechecker mengikuti pola
// file Android asli, bukan lagi ditolak.
// v0.7.39: batas jumlah bone geometry dilonggarkan 1..64
// menjadi 0..256 (uppr_007_r.ydd ditolak di v0.7.37);
// pointer bone id dan tiap id tetap divalidasi.
// v0.7.29: screenshot Yudha sesudah rilis v0.7.28: tekstur
// celana tidak termuat full dan ada model memanjang di antara
// sepatu, padahal pakaian normal di v0.7.20. Bedah fixture:
// segitiga/record vertex/tekstur tertanam/shader/bounds/bone
// hasil v0.7.28 identik v0.7.20; yang berubah untuk pakaian
// hanya jalur baru sesudah v0.7.20 (dedup vertex per byte
// identik, blok decl 0x20, pemotongan halaman nol ekor yang
// mengubah jumlah page lowr 8->5 dan feet 16->15). Satu
// variabel: geometry duplikasi rendah (pakaian) kembali ke
// chunking/layout terbukti v0.7.20 (dedup per id vertex asli,
// decl 16 byte, tanpa pemotongan halaman); geometry duplikasi
// sangat tinggi (rambut, unik < separuh) tetap jalur v0.7.28
// (dedup per byte + BFS + pemadatan) yang terbukti tampil.=
// v0.7.28: rencana pengecilan hasil yang disetujui Yudha sesudah
// rambut tetap botak di v0.7.27 (system hasil 16 page vs asli
// 2 page). Triangle geometry duplikasi vertex tinggi diurutkan
// BFS agar chunk tidak menduplikasi vertex bersama (rambut
// 9 chunk/30.503 vertex -> 4 chunk/11.672 vertex), lalu rentang
// nol kelipatan 256 KiB di tengah system segment dipotong dan
// ekor struktur digeser dengan pointer diperbarui. Satu
// perubahan: ukuran hasil; isi triangle/tekstur/shader sama.
// Bukti perangkat: uppr_012_u.ydd bergaya Android aman, lowr/feet PC
// crash ganti karakter, dan hasil konversi v0.7.12-v0.7.16 tetap
// crash walau struktur sudah Android. Analisis biner v0.7.16 vs
// file Android asli + uppr menunjuk skala geometry PC (vertex
// 17.424, index 65.532, data vertex 0,75-1,25 MB; contoh aman
// maks vertex 3.637/index 16.362/data 262 KB), shader-index feet
// geometry ke-3 sampah 07..cdcd, shader+0x16 feet 432 vs template
// 448, urutan slot blend PC (terbesar slot0; Android selalu slot2),
// dan graphics segment raksasa berekor kosong (feet 4 MB padahal
// terpakai 138 KB). v0.7.17: feet aman tapi stretched, lowr FC
// PageMap overflow pm=1+1 < map=1+2 karena PagesInfo di dalam
// file (root+0x08, byte+8/+9) tidak diperbarui mengikuti layout
// graphics baru. v0.7.18 menulis ulang PagesInfo dari layout
// final dan memverifikasinya; selain itu:
//   - Area shader-index model dinolkan (byte PC tidak disalin),
//     index tiap geometry hasil 0. Bila template shader dipakai,
//     shader+0x14/+0x16 disalin dari template.
//   - Graphics segment disusutkan ke kebutuhan tekstur terpakai
//     dengan layout page template Android bila muat (feet 256 KiB
//     satu page, lowr 512+256 KiB), tekstur tidak melintasi page,
//     urutan penempatan mengikuti template.
//   - Blend vertex stride-72 layout dikenal dipermutasi ke
//     peringkat Android (slot2 terbesar, slot1 kedua, slot0
//     ketiga, slot3 keempat; index bobot-nol = 0, jumlah 255).
//   - Qword sentinel 0xcdcd... di luar data vertex/index hasil
//     dinolkan; isi blok model/geometry/array-parameter lama
//     dinolkan seluruhnya, bukan hanya vtable.
//   - Geometry besar dipecah per triangle: tiap geometry hasil
//     vertex <= 3.600 dan index <= 16.384, index di-remap, vertex
//     diduplikasi seperlunya. Geometry/VB/IB baru per chunk
//     mengikuti struct asli; bounds keseluruhan + per-chunk
//     dihitung dari posisi vertex (w = min.x/max.x). Data chunk
//     ditulis first-fit memakai alokasi vertex/index lama + slack
//     ekor (align 16) tanpa memperbesar system segment asli;
//     tidak muat = tolak dwibahasa. Layout vertex tidak dikenal
//     pada geometry besar juga ditolak dwibahasa.
//   - Layout model/geometry/shader/tekstur template v0.7.16
//     dipertahankan: model header 0x30 + shader-index gc*8 +
//     array geometry + bounds (1 bila gc=1, gc+1 bila gc>1),
//     geometry 0xa0 + bone id inline, parameter shader dan
//     tekstur tertanam mengikuti template Android asli tujuan,
//     delta bounds drawable + akhiran ".#dd" template.
//   - Hasil diverifikasi: parse ulang Android, tiap geometry
//     dalam batas, shader-index nol, tanpa 0xcdcd di luar data,
//     blend slot2 terbesar, page map valid, idempoten.
// v0.7.19: tidak FC lagi, tetapi feet tampil segitiga raksasa
// memanjang saat ganti tampilan sepatu. Data segitiga/blend/
// posisi hasil terbukti identik PC, jadi tersangka tersisa
// layout segment: system feet warisan PC 2 page x 2 MiB,
// sedangkan semua contoh Android aman (feet/lowr/uppr asli)
// page system-nya maks 256 KiB. v0.7.20 me-repack deklarasi
// page system menjadi page <= 256 KiB (offset tidak berubah),
// alokasi data chunk dan blok struct baru tidak melintasi
// batas 256 KiB, PagesInfo mengikuti jumlah page baru. Bila
// data hidup lama melintasi batas itu atau alokasi tidak
// muat, layout page asli dipertahankan apa adanya.

internal object YddConvert {
    // Vtable PC -> Android (dari fixture uppr + asli lowr/feet).
    private val VTABLE_MAP = mapOf(
        0x02caef8eL to 0x140571578L, // dictionary
        0xb8aaf60dL to 0x140571168L, // drawable
        0x8bdef787L to 0x14060ea98L, // model
        0xefe7d461L to 0x140616798L, // geometry
        0xb6f0ee97L to 0x140617568L, // tekstur tertanam
        0x939cc343L to 0x1406117f0L, // shader group
        0x1200585fL to 0x140611ca0L, // skeleton
        0x34e6bdbcL to 0x14061b3f8L, // vertex buffer
        0xe745d530L to 0x14061b158L, // index buffer
        0x650890b2L to 0x140577598L, // texture dictionary
        0x096fba15L to 0x1406187f8L  // placeholder tekstur shader
    )
    private const val PC_DICT_VTABLE = 0x02caef8eL
    private const val ANDROID_DICT_VTABLE = 0x140571578L
    private const val PC_MODEL_VTABLE = 0x8bdef787L
    private const val PC_GEOMETRY_VTABLE = 0xefe7d461L
    private const val PC_VERTEX_BUFFER_VTABLE = 0x34e6bdbcL
    private const val PC_SHADER_GROUP_VTABLE = 0x939cc343L
    private const val PC_TEXTURE_VTABLE = 0xb6f0ee97L
    private const val PC_PLACEHOLDER_VTABLE = 0x096fba15L
    private const val PC_DRAWABLE_VTABLE = 0xb8aaf60dL
    private const val PC_TEXDICT_VTABLE = 0x650890b2L
    private const val PC_SKELETON_VTABLE = 0x1200585fL

    // Varian shader PC -> Android yang dikenal dari template asli
    // (hash shader group + hash nama shader): feet PC memakai
    // shader tanpa ENVEFF, Android memakai varian dengan ENVEFF.
    private val SHADER_VARIANT_MAP = mapOf(
        0x34d90761L to (0xdb41829eL to 0xa0cafedfL)
    )

    private fun reject(id: String, en: String): Nothing =
        throw IllegalArgumentException("$id / $en")

    class Info(val isPc: Boolean, val drawableCount: Int, val modelCount: Int)

    private fun sysPtr(reader: BinReader, off: Int, sysSize: Int): Int {
        val v = reader.u64(off)
        require(v >= Rsc7.SYSTEM_BASE && v < Rsc7.SYSTEM_BASE + sysSize) {
            "Pointer .ydd di luar system segment (offset $off)."
        }
        return (v - Rsc7.SYSTEM_BASE).toInt()
    }

    private fun optSysPtr(reader: BinReader, off: Int, sysSize: Int): Int? {
        val v = reader.u64(off)
        if (v == 0L) return null
        require(v >= Rsc7.SYSTEM_BASE && v < Rsc7.SYSTEM_BASE + sysSize) {
            "Pointer .ydd di luar system segment (offset $off)."
        }
        return (v - Rsc7.SYSTEM_BASE).toInt()
    }

    private class ModelRef(
        val offset: Int,
        val geometryOffsets: List<Int>,
        val drawableOffset: Int,
        val boundsOffset: Int,
        val shaderIndexOffset: Int
    )

    private class EmbeddedTex(
        val offset: Int,
        val name: String,
        val formatCode: Int,
        val width: Int,
        val height: Int,
        val stride: Int,
        val levels: Int,
        val dataOffset: Int
    )

    private class ShaderRef(
        val groupOffset: Int,
        val shaderOffset: Int,
        val types: List<Long>,
        val values: List<Long>,
        // v0.7.50: posisi shader di dalam group-nya dan
        // drawable pemiliknya (ped utuh 2 shader/drawable).
        val indexInGroup: Int = 0,
        val drawableIndex: Int = 0
    )

    private class Parsed(
        val parts: Rsc7.Parts,
        val isPc: Boolean,
        // v0.7.84: file PC native pola Shark (root
        // dictionary vtable 0x100000000, layout sah).
        val nativePc: Boolean = false,
        val drawableCount: Int,
        val drawableOffsets: List<Int>,
        val models: List<ModelRef>,
        val embeddedTextures: List<EmbeddedTex>,
        val shaders: List<ShaderRef>
    )

    private fun parse(
        bytes: ByteArray,
        allowAnyVersion: Boolean = false
    ): Parsed = parseParts(Rsc7.parse(bytes), allowAnyVersion)


    /**
     * v0.7.59: file ekspor Sollumz (prop helm Nexx
     * p_head_017) vtable-nya alamat PC asli 0x7ff...,
     * root dictionary bukan vtable, dan slot parameter
     * shader kosong. Kenali dari layout yang sah lalu
     * normalkan vtable menurut peran struct dan slot
     * shader menurut urutan parameter, di salinan system
     * segment hasil inflate, agar jalur konversi lama
     * yang terbukti bisa bekerja. False bila layout
     * tidak meyakinkan; penolakan lama tetap berlaku.
     */
    private fun normalizeSollumz(parts: Rsc7.Parts): Boolean {
        val sys = parts.system
        val r = BinReader(sys)
        val w = BinWriter(sys)
        fun vtLike(off: Int): Boolean =
            off + 8 <= sys.size &&
                r.u64(off) in 0x7F0000000000L until 0x800000000000L
        fun ptr(off: Int): Int? = try {
            optSysPtr(r, off, sys.size)
        } catch (_: Throwable) {
            null
        }
        val arrayOff = ptr(0x30) ?: return false
        val count = r.u16(0x38)
        if (count !in 1..256 || arrayOff + count * 8 > sys.size) {
            return false
        }
        val drawables = mutableListOf<Int>()
        for (i in 0 until count) {
            val dr = ptr(arrayOff + i * 8) ?: return false
            if (dr + 0xd0 > sys.size || !vtLike(dr)) return false
            val sg = ptr(dr + 0x10) ?: return false
            if (sg + 0x60 > sys.size || !vtLike(sg)) return false
            drawables.add(dr)
        }
        // Layout meyakinkan: normalkan menurut peran.
        w.u64(0, PC_DICT_VTABLE)
        val embedded = mutableListOf<Int>()
        for (dr in drawables) {
            w.u64(dr, PC_DRAWABLE_VTABLE)
            val sg = ptr(dr + 0x10)!!
            w.u64(sg, PC_SHADER_GROUP_VTABLE)
            ptr(sg + 0x08)?.let { td ->
                if (vtLike(td)) w.u64(td, PC_TEXDICT_VTABLE)
            }
            ptr(dr + 0x18)?.let { sk ->
                if (vtLike(sk)) w.u64(sk, PC_SKELETON_VTABLE)
            }
            for (lod in 0 until 4) {
                val lodArray = ptr(dr + 0x50 + lod * 8) ?: continue
                val dataOff = ptr(lodArray) ?: continue
                val modelCount = r.u16(lodArray + 8)
                if (modelCount !in 1..64) continue
                for (m in 0 until modelCount) {
                    val mo = ptr(dataOff + m * 8) ?: continue
                    if (mo + 0x30 > sys.size || !vtLike(mo)) continue
                    w.u64(mo, PC_MODEL_VTABLE)
                    val geomCount = r.u16(mo + 0x10)
                    val geomArray = ptr(mo + 0x08) ?: continue
                    if (geomCount !in 1..64 ||
                        geomArray + geomCount * 8 > sys.size
                    ) continue
                    for (g in 0 until geomCount) {
                        val go = ptr(geomArray + g * 8) ?: continue
                        if (go + 0xa0 > sys.size || !vtLike(go)) continue
                        w.u64(go, PC_GEOMETRY_VTABLE)
                        ptr(go + 0x18)?.let { vb ->
                            if (vtLike(vb)) {
                                w.u64(vb, PC_VERTEX_BUFFER_VTABLE)
                            }
                        }
                        ptr(go + 0x38)?.let { ib ->
                            if (vtLike(ib)) {
                                w.u64(ib, PC_INDEX_BUFFER_VTABLE)
                            }
                        }
                    }
                }
            }
        }
        // Sisa vtable 0x7ff...: tekstur tertanam bila
        // pointer graphics dan dimensi masuk akal, selain
        // itu placeholder parameter shader.
        var o = 0
        while (o + 8 <= sys.size) {
            if (vtLike(o)) {
                val gp = if (o + 0x78 <= sys.size) r.u64(o + 0x70) else 0L
                val isTex = o + 0x90 <= sys.size &&
                    gp >= Rsc7.GRAPHICS_BASE &&
                    gp < Rsc7.GRAPHICS_BASE + parts.graphics.size &&
                    r.u16(o + 0x50) in 1..8192 &&
                    r.u16(o + 0x52) in 1..8192 &&
                    r.u8(o + 0x5D) in 1..13
                if (isTex) {
                    w.u64(o, PC_TEXTURE_VTABLE)
                    embedded.add(o)
                } else {
                    w.u64(o, PC_PLACEHOLDER_VTABLE)
                }
            }
            o += 8
        }
        // Slot parameter shader kosong Sollumz: tipe
        // tekstur semua 0, vektor semua 1. Isi menurut
        // urutan: tekstur tertanam pertama (offset data
        // terkecil) normal 0x400, kedua spec 0x500,
        // placeholder/kosong 0,0x200,0x300,0x600,...,
        // vektor 0xbb01 turun 0x100.
        val embeddedByData = embedded.sortedBy {
            (r.u64(it + 0x70) - Rsc7.GRAPHICS_BASE).toInt()
        }
        for (dr in drawables) {
            val sg = ptr(dr + 0x10) ?: continue
            val shaderArray = ptr(sg + 0x10)
            val shaderCount = r.u16(sg + 0x18)
            val offsets = mutableListOf<Int>()
            if (shaderArray != null && shaderCount in 1..8 &&
                shaderArray + shaderCount * 8 <= sys.size
            ) {
                for (si in 0 until shaderCount) {
                    ptr(shaderArray + si * 8)?.let { offsets.add(it) }
                }
            }
            if (offsets.isEmpty()) ptr(sg + 0x40)?.let { offsets.add(it) }
            for (shaderOff in offsets) {
                if (shaderOff + 0x30 > sys.size) continue
                val paramCount = r.u8(shaderOff + 0x10)
                val paramArray = ptr(shaderOff) ?: continue
                if (paramCount !in 1..64 ||
                    paramArray + paramCount * 0x10 > sys.size
                ) continue
                val types = (0 until paramCount).map {
                    r.u64(paramArray + it * 0x10)
                }
                if (!types.all { it == 0L || it == 1L } ||
                    types.none { it == 1L }
                ) continue
                val freeSlots = mutableListOf(
                    0L, 0x200L, 0x300L, 0x600L, 0x700L, 0x800L,
                    0x900L, 0xa00L, 0xb00L, 0xc00L
                )
                var vectorIndex = 0
                for (i in 0 until paramCount) {
                    val value = r.u64(paramArray + i * 0x10 + 8)
                    val target = if (value >= Rsc7.SYSTEM_BASE &&
                        value < Rsc7.SYSTEM_BASE + sys.size
                    ) {
                        (value - Rsc7.SYSTEM_BASE).toInt()
                    } else {
                        -1
                    }
                    val slot = when {
                        types[i] == 1L ->
                            0xbb01L - vectorIndex++ * 0x100L
                        target == embeddedByData.getOrNull(0) -> 0x400L
                        target == embeddedByData.getOrNull(1) -> 0x500L
                        freeSlots.isNotEmpty() -> freeSlots.removeAt(0)
                        else -> 0L
                    }
                    w.u64(paramArray + i * 0x10, slot)
                }
            }
        }
        return true
    }

    /**
     * v0.7.81: file PC native (helm Shark p_head_016)
     * vtable struct-nya alamat PC 0x140xxxxx (basis beda
     * dari Android), root dictionary dan tekstur
     * tertanam vtable-nya 0x100000000, dan tipe parameter
     * shader bergeser dari pola Android: slot diffuse
     * tidak ada, tekstur normal/spec satu tingkat lebih
     * tinggi, vektor 0xa701..0xa001 (Android
     * 0xbb01..0xb401). Kenali dari layout yang sah lalu
     * normalkan vtable menurut peran struct dan tipe
     * parameter menurut pola persis hash bahan yang
     * dikenal (ped 0x34d90761 13 parameter, ped_alpha
     * 0x44789aa6 12 parameter, wrinkle 0x83fb2c58
     * 20 parameter sejak v0.9.4), di salinan system segment
     * hasil inflate, agar jalur konversi lama yang
     * terbukti bisa bekerja. False bila layout tidak
     * meyakinkan; penolakan lama tetap berlaku.
     */
    private fun normalizeNativePc(parts: Rsc7.Parts): Boolean {
        val sys = parts.system
        val r = BinReader(sys)
        val w = BinWriter(sys)
        fun vtNative(off: Int): Boolean =
            off + 8 <= sys.size &&
                r.u64(off) in 0x140000000L until 0x141000000L
        fun ptr(off: Int): Int? = try {
            optSysPtr(r, off, sys.size)
        } catch (_: Throwable) {
            null
        }
        val vectorTypes = (0 until 8).map { 0xbb01L - it * 0x100L }
        val nativeVectors = (0 until 8).map { 0xa701L - it * 0x100L }
        // Pola tipe native -> pola Android per hash bahan.
        val typePatterns = mapOf(
            0x34d90761L to (
                listOf(0x200L, 0x300L, 0x400L, 0x500L, 0x600L) +
                    nativeVectors to
                    listOf(0L, 0x200L, 0x300L, 0x400L, 0x500L) +
                    vectorTypes
                ),
            0x44789aa6L to (
                listOf(0x200L, 0x300L, 0x400L, 0x500L) +
                    nativeVectors to
                    listOf(0L, 0x200L, 0x500L, 0x600L) +
                    vectorTypes
                ),
            // v0.9.4: wrinkle PC native (celana ghost
            // lowr_001) 20 parameter: tekstur
            // 0x200..0xd00 tanpa slot diffuse 0, vektor
            // native; dinormalkan ke susunan Android
            // 0,0x200..0xc00 + vektor Android, sama
            // seperti pola ped/ped_alpha di atas.
            0x83fb2c58L to (
                (0x200L..0xd00L step 0x100).toList() +
                    nativeVectors to
                    listOf(0L) +
                    (0x200L..0xc00L step 0x100).toList() +
                    vectorTypes
                )
        )
        val arrayOff = ptr(0x30) ?: return false
        val count = r.u16(0x38)
        if (count !in 1..256 || arrayOff + count * 8 > sys.size) {
            return false
        }
        // Validasi dulu seluruh layout; jangan mengubah
        // apa pun bila ada bagian yang tidak meyakinkan.
        val drawables = mutableListOf<Int>()
        val shaderGroups = mutableListOf<Int>()
        val texDicts = mutableListOf<Int>()
        val skeletons = mutableListOf<Int>()
        val models = mutableListOf<Int>()
        val geometries = mutableListOf<Int>()
        val vertexBuffers = mutableListOf<Int>()
        val indexBuffers = mutableListOf<Int>()
        val shaderTypeRewrites = mutableListOf<Pair<Int, List<Long>>>()
        for (i in 0 until count) {
            val dr = ptr(arrayOff + i * 8) ?: return false
            if (dr + 0xd0 > sys.size || !vtNative(dr)) return false
            val sg = ptr(dr + 0x10) ?: return false
            if (sg + 0x60 > sys.size || !vtNative(sg)) return false
            drawables.add(dr)
            shaderGroups.add(sg)
            ptr(sg + 0x08)?.let { td ->
                if (td + 0x40 > sys.size ||
                    (r.u64(td) != 0x100000000L && !vtNative(td))
                ) return false
                texDicts.add(td)
            }
            ptr(dr + 0x18)?.let { sk ->
                if (!vtNative(sk)) return false
                skeletons.add(sk)
            }
            val shaderArray = ptr(sg + 0x10)
            val shaderCount = r.u16(sg + 0x18)
            if (shaderArray != null && shaderCount in 1..8 &&
                shaderArray + shaderCount * 8 <= sys.size
            ) {
                for (si in 0 until shaderCount) {
                    val so = ptr(shaderArray + si * 8) ?: continue
                    if (so + 0x30 > sys.size) continue
                    val paramCount = r.u8(so + 0x10)
                    val paramArray = ptr(so) ?: continue
                    if (paramCount !in 1..64 ||
                        paramArray + paramCount * 0x10 > sys.size
                    ) continue
                    val types = (0 until paramCount).map {
                        r.u64(paramArray + it * 0x10)
                    }
                    val pattern = typePatterns[r.u64(so + 0x08)]
                    if (pattern != null && types == pattern.first) {
                        shaderTypeRewrites.add(
                            paramArray to pattern.second
                        )
                    }
                }
            }
            for (lod in 0 until 4) {
                val lodArray = ptr(dr + 0x50 + lod * 8) ?: continue
                val dataOff = ptr(lodArray) ?: return false
                val modelCount = r.u16(lodArray + 8)
                if (modelCount !in 1..64 ||
                    dataOff + modelCount * 8 > sys.size
                ) return false
                for (m in 0 until modelCount) {
                    val mo = ptr(dataOff + m * 8) ?: return false
                    if (mo + 0x30 > sys.size || !vtNative(mo)) {
                        return false
                    }
                    models.add(mo)
                    val geomCount = r.u16(mo + 0x10)
                    val geomArray = ptr(mo + 0x08) ?: return false
                    if (geomCount !in 1..64 ||
                        geomArray + geomCount * 8 > sys.size
                    ) return false
                    for (g in 0 until geomCount) {
                        val go = ptr(geomArray + g * 8) ?: return false
                        if (go + 0xa0 > sys.size || !vtNative(go)) {
                            return false
                        }
                        geometries.add(go)
                        ptr(go + 0x18)?.let { vb ->
                            if (!vtNative(vb)) return false
                            vertexBuffers.add(vb)
                        }
                        ptr(go + 0x38)?.let { ib ->
                            if (!vtNative(ib)) return false
                            indexBuffers.add(ib)
                        }
                    }
                }
            }
        }
        if (models.isEmpty() || geometries.isEmpty()) return false
        // Layout meyakinkan: normalkan menurut peran.
        w.u64(0, PC_DICT_VTABLE)
        drawables.forEach { w.u64(it, PC_DRAWABLE_VTABLE) }
        shaderGroups.forEach { w.u64(it, PC_SHADER_GROUP_VTABLE) }
        texDicts.forEach { w.u64(it, PC_TEXDICT_VTABLE) }
        skeletons.forEach { w.u64(it, PC_SKELETON_VTABLE) }
        models.forEach { w.u64(it, PC_MODEL_VTABLE) }
        geometries.forEach { w.u64(it, PC_GEOMETRY_VTABLE) }
        vertexBuffers.forEach { w.u64(it, PC_VERTEX_BUFFER_VTABLE) }
        indexBuffers.forEach { w.u64(it, PC_INDEX_BUFFER_VTABLE) }
        // Sisa vtable 0x100000000: tekstur tertanam bila
        // pointer graphics dan dimensi masuk akal, selain
        // itu placeholder parameter shader.
        var o = 0
        while (o + 8 <= sys.size) {
            if (r.u64(o) == 0x100000000L) {
                val gp = if (o + 0x78 <= sys.size) r.u64(o + 0x70) else 0L
                val isTex = o + 0x90 <= sys.size &&
                    gp >= Rsc7.GRAPHICS_BASE &&
                    gp < Rsc7.GRAPHICS_BASE + parts.graphics.size &&
                    r.u16(o + 0x50) in 1..8192 &&
                    r.u16(o + 0x52) in 1..8192 &&
                    r.u8(o + 0x5D) in 1..13
                w.u64(
                    o,
                    if (isTex) PC_TEXTURE_VTABLE
                    else PC_PLACEHOLDER_VTABLE
                )
            }
            o += 8
        }
        for ((paramArray, types) in shaderTypeRewrites) {
            types.forEachIndexed { i, type ->
                w.u64(paramArray + i * 0x10, type)
            }
        }
        // v0.9.6: matriks inverse-bind turunan
        // SKEL_Spine_Root (hoodie ghost) masih frame
        // dunia PC; normalkan ke frame komponen pola
        // file pakaian asli. Skeleton tanpa pola persis
        // itu (boots/celana ghost, helm Shark) tidak
        // disentuh sama sekali.
        skeletons.distinct().forEach {
            normalizeSpineRootMatrices(sys, it)
        }
        return true
    }

    /**
     * v0.9.6: normalkan matriks inverse-bind (array di
     * skeleton+0x28) tulang SKEL_Spine_Root beserta
     * turunannya dari frame dunia PC ke frame komponen
     * Android, hanya bila polanya persis hoodie ghost:
     * Spine_Root berinduk SKEL_ROOT dan rotasi matriksnya
     * [[0,0,1],[0,-1,0],[1,0,0]] dengan translasi
     * sekitar [0,0187, 0,0071, 0]. Baris rotasi baru
     * (-baris2, baris1, baris0) dan translasi baru
     * t + offset*(baris0'+baris2') dengan offset dari
     * translasi x Spine_Root; terbukti offline cocok
     * dengan matriks spine/lengan file asli uppr_012
     * sampai < 0,00002. Matriks lokal (skeleton+0x30)
     * sudah pola asli dan tidak disentuh. Bila ada
     * bagian tidak meyakinkan, tidak mengubah apa pun.
     */
    private fun normalizeSpineRootMatrices(
        sys: ByteArray,
        sk: Int
    ) {
        val r = BinReader(sys)
        val w = BinWriter(sys)
        fun ptr(off: Int): Int? = try {
            optSysPtr(r, off, sys.size)
        } catch (_: Throwable) {
            null
        }
        if (sk + 0x70 > sys.size) return
        val bones = r.u8(sk + 0x1a)
        if (bones !in 1..128) return
        val boneArr = ptr(sk + 0x20) ?: return
        val mat1 = ptr(sk + 0x28) ?: return
        val parentArr = ptr(sk + 0x38) ?: return
        if (boneArr + bones * 0x50 > sys.size ||
            mat1 + bones * 64 > sys.size ||
            parentArr + bones * 2 > sys.size
        ) return
        val names = mutableListOf<String>()
        val parents = mutableListOf<Int>()
        for (b in 0 until bones) {
            val rec = boneArr + b * 0x50
            val nameOff = ptr(rec + 0x38) ?: return
            val name = try {
                r.cString(nameOff, sys.size)
            } catch (_: Throwable) {
                return
            }
            names.add(name)
            parents.add(r.u16(parentArr + b * 2))
        }
        if (parents.any { it != 0xFFFF && it >= bones }) return
        val spineRoot = names.indexOf("SKEL_Spine_Root")
        if (spineRoot < 0) return
        val rootParent = parents[spineRoot]
        if (rootParent >= bones ||
            names[rootParent] != "SKEL_ROOT"
        ) return
        fun mat(b: Int): FloatArray = FloatArray(16) {
            f32(r, mat1 + b * 64 + it * 4)
        }
        val sr = mat(spineRoot)
        val expected = floatArrayOf(
            0f, 0f, 1f, 0f,
            0f, -1f, 0f, 0f,
            1f, 0f, 0f, 0f
        )
        for (i in 0 until 12) {
            if (kotlin.math.abs(sr[i] - expected[i]) > 0.01f) {
                return
            }
        }
        val offset = sr[12]
        if (offset !in 0.01f..0.03f ||
            kotlin.math.abs(sr[13] - 0.0071f) > 0.01f ||
            kotlin.math.abs(sr[14]) > 0.01f
        ) return
        // Turunan Spine_Root termasuk dirinya; rantai
        // induk dijaga dari siklus.
        val targets = mutableListOf<Int>()
        for (b in 0 until bones) {
            var cur = b
            var steps = 0
            while (cur != 0xFFFF && steps <= bones) {
                if (cur == spineRoot) {
                    targets.add(b)
                    break
                }
                cur = parents[cur]
                steps++
            }
        }
        if (targets.isEmpty()) return
        // Validasi semua matriks sasaran dulu; jangan
        // mengubah sebagian bila ada yang tidak wajar.
        val mats = targets.map { mat(it) }
        for (m in mats) {
            if (m.any { !it.isFinite() }) return
            for (row in 0 until 3) {
                val norm = kotlin.math.sqrt(
                    m[row * 4] * m[row * 4] +
                        m[row * 4 + 1] * m[row * 4 + 1] +
                        m[row * 4 + 2] * m[row * 4 + 2]
                )
                if (norm !in 0.9f..1.1f ||
                    kotlin.math.abs(m[row * 4 + 3]) > 0.01f
                ) return
            }
            if (kotlin.math.abs(m[15]) > 0.01f) return
        }
        for ((index, b) in targets.withIndex()) {
            val m = mats[index]
            val newRows = arrayOf(
                floatArrayOf(-m[8], -m[9], -m[10]),
                floatArrayOf(m[4], m[5], m[6]),
                floatArrayOf(m[0], m[1], m[2])
            )
            val base = mat1 + b * 64
            for (row in 0 until 3) {
                for (col in 0 until 3) {
                    w.u32(
                        base + row * 16 + col * 4,
                        newRows[row][col].toBits()
                    )
                }
            }
            for (col in 0 until 3) {
                val t = m[12 + col] +
                    offset * (newRows[0][col] + newRows[2][col])
                w.u32(base + 48 + col * 4, t.toBits())
            }
        }
    }

    private fun parseParts(
        parts: Rsc7.Parts,
        allowAnyVersion: Boolean = false
    ): Parsed {
        require(allowAnyVersion || parts.version == 165) {
            "Versi resource .ydd ${parts.version} belum didukung konversi (hanya 165)."
        }
        val sys = parts.system
        require(sys.size >= 64) { "System segment .ydd terlalu kecil." }
        val r = BinReader(sys)
        val dictVtable = r.u64(0)
        // v0.7.48: file Android asli dari build lain (mis.
        // patchday4ng) vtable dictionary-nya beda dari pola
        // lama 0x140571578 tetapi tetap alamat vtable Android
        // 0x140xxxxxx; terima sebagai Android agar template
        // tidak gugur dan vtable-nya bisa diikuti hasil.
        var nativePc = false
        val isPc = when {
            dictVtable == PC_DICT_VTABLE -> true
            dictVtable in 0x140000000L until 0x141000000L -> false
            // v0.7.59: ekspor Sollumz vtable-nya alamat PC
            // asli; normalkan bila layout-nya sah.
            normalizeSollumz(parts) -> true
            // v0.7.81: file PC native (helm Shark) root
            // dictionary vtable-nya 0x100000000; normalkan
            // bila layout-nya sah.
            dictVtable == 0x100000000L &&
                normalizeNativePc(parts).also { nativePc = it } -> true
            else -> throw IllegalArgumentException(
                "Struktur .ydd tidak dikenal (vtable dictionary " +
                    "0x${dictVtable.toString(16)}), konversi ditolak."
            )
        }
        val arrayOff = sysPtr(r, 0x30, sys.size)
        val count = r.u16(0x38)
        require(count in 1..256) { "Jumlah drawable .ydd tidak masuk akal: $count." }
        val models = mutableListOf<ModelRef>()
        val drawableOffsets = mutableListOf<Int>()
        val shaders = mutableListOf<ShaderRef>()
        for (i in 0 until count) {
            val drawableOff = sysPtr(r, arrayOff + i * 8, sys.size)
            drawableOffsets.add(drawableOff)
            require(drawableOff + 0xd0 <= sys.size) { "Drawable .ydd terpotong." }
            // Shader group di drawable+0x10. Array pointer
            // shader di group+0x10, jumlahnya di group+0x18;
            // shader inline sesudah array itu (+0x50 untuk
            // 1-2 shader, +0x60 untuk 3 shader), array
            // parameter ditunjuk shader+0x00. v0.7.50: baca
            // semua shader, bukan hanya yang pertama; shader
            // kedua ped utuh dulu tertinggal persis PC.
            optSysPtr(r, drawableOff + 0x10, sys.size)?.let { sgOff ->
                if (sgOff + 0x60 <= sys.size) {
                    val shaderArray = optSysPtr(r, sgOff + 0x10, sys.size)
                    val shaderCount = r.u16(sgOff + 0x18)
                    val offsets = mutableListOf<Int>()
                    if (shaderArray != null && shaderCount in 1..8 &&
                        shaderArray + shaderCount * 8 <= sys.size
                    ) {
                        for (si in 0 until shaderCount) {
                            optSysPtr(r, shaderArray + si * 8, sys.size)
                                ?.let { offsets.add(it) }
                        }
                    }
                    if (offsets.isEmpty()) {
                        optSysPtr(r, sgOff + 0x40, sys.size)
                            ?.let { offsets.add(it) }
                    }
                    for ((si, shaderOff) in offsets.withIndex()) {
                        if (shaderOff + 0x30 <= sys.size) {
                            val paramCount = r.u8(shaderOff + 0x10)
                            val paramArray = optSysPtr(r, shaderOff, sys.size)
                            if (paramCount in 1..64 && paramArray != null &&
                                paramArray + paramCount * 0x10 <= sys.size &&
                                shaders.none { it.shaderOffset == shaderOff }
                            ) {
                                shaders.add(
                                    ShaderRef(
                                        sgOff, shaderOff,
                                        (0 until paramCount).map {
                                            r.u64(paramArray + it * 0x10)
                                        },
                                        (0 until paramCount).map {
                                            r.u64(paramArray + it * 0x10 + 8)
                                        },
                                        si, i
                                    )
                                )
                            }
                        }
                    }
                }
            }
            for (lod in 0 until 4) {
                val lodArray = optSysPtr(r, drawableOff + 0x50 + lod * 8, sys.size)
                    ?: continue
                val dataOff = sysPtr(r, lodArray, sys.size)
                val modelCount = r.u16(lodArray + 8)
                require(modelCount in 1..64) {
                    "Jumlah model .ydd tidak masuk akal: $modelCount."
                }
                for (m in 0 until modelCount) {
                    val modelOff = sysPtr(r, dataOff + m * 8, sys.size)
                    if (models.any { it.offset == modelOff }) continue
                    require(modelOff + 0x30 <= sys.size) { "Model .ydd terpotong." }
                    val geomCount = r.u16(modelOff + 0x10)
                    require(geomCount in 1..64) {
                        "Jumlah geometry .ydd tidak masuk akal: $geomCount."
                    }
                    // Array pointer geometry ditunjuk model+0x08
                    // (PC: +0x30; Android: +0x30+gc*8). Jangan
                    // mengasumsikan offset tetap.
                    val geomArrayOff = sysPtr(r, modelOff + 0x08, sys.size)
                    require(geomArrayOff + geomCount * 8 <= sys.size) {
                        "Array geometry .ydd terpotong."
                    }
                    val geoms = (0 until geomCount).map { g ->
                        sysPtr(r, geomArrayOff + g * 8, sys.size)
                    }
                    val boundsOff = optSysPtr(r, modelOff + 0x18, sys.size) ?: -1
                    val shaderIdxOff = optSysPtr(r, modelOff + 0x20, sys.size) ?: -1
                    models.add(
                        ModelRef(modelOff, geoms, drawableOff, boundsOff, shaderIdxOff)
                    )
                }
            }
        }
        require(models.isNotEmpty()) { ".ydd tidak punya model yang dapat dibaca." }
        // Tekstur tertanam: scan vtable tekstur PC persis;
        // Android vtable-nya beda per build, jadi kenali dari
        // pola struct-nya (nama di +0x28, data graphics di
        // +0x70, dimensi/mip masuk akal).
        val textures = mutableListOf<EmbeddedTex>()
        var o = 0
        while (o + 8 <= sys.size) {
            val vt = r.u64(o)
            val looksTexture = if (isPc) {
                vt == PC_TEXTURE_VTABLE
            } else {
                vt in 0x140000000L until 0x141000000L &&
                    o + 0x90 <= sys.size &&
                    r.u64(o + 0x70) >= Rsc7.GRAPHICS_BASE &&
                    r.u64(o + 0x70) < Rsc7.GRAPHICS_BASE +
                    parts.graphics.size &&
                    r.u16(o + 0x50) in 1..8192 &&
                    r.u16(o + 0x52) in 1..8192 &&
                    r.u8(o + 0x5D) in 1..13 &&
                    optSysPtr(r, o + 0x28, sys.size) != null
            }
            if (looksTexture && o + 0x90 <= sys.size) {
                val nameOff = optSysPtr(r, o + 0x28, sys.size)
                val name = if (nameOff != null) {
                    try { r.cString(nameOff, sys.size) } catch (_: Throwable) { "" }
                } else ""
                val dataPtr = r.u64(o + 0x70)
                val dataOff = (dataPtr - Rsc7.GRAPHICS_BASE).toInt()
                textures.add(
                    EmbeddedTex(
                        o, name, r.u32(o + 0x58), r.u16(o + 0x50),
                        r.u16(o + 0x52), r.u16(o + 0x56), r.u8(o + 0x5D),
                        dataOff
                    )
                )
            }
            o += 8
        }
        return Parsed(
            parts, isPc, nativePc, count, drawableOffsets, models,
            textures, shaders
        )
    }

    /** Info ringkas untuk pratinjau; null bila tidak dapat dibaca. */
    fun inspect(bytes: ByteArray): Info? = try {
        val parsed = parse(bytes)
        Info(parsed.isPc, parsed.drawableCount, parsed.models.size)
    } catch (_: Throwable) {
        null
    }

    fun isPcYdd(bytes: ByteArray): Boolean = inspect(bytes)?.isPc == true

    /**
     * v0.7.54: deteksi ped utuh dari isi file, bukan nama.
     * v0.7.57: drawable >= 2 (ped utuh Mai Shiranui hanya
     * 2 drawable); pakaian/rambut 1 drawable tetap di luar.
     * Kuat bila .ydd PC terbaca, drawable >= 2, ada skeleton
     * tubuh lengkap (pelvis, spine, head, arms, hands, legs,
     * feet), jumlah tulang besar, dan dua field jumlah
     * tulang skeleton (+0x1a dan +0x5e) sama. v0.7.58:
     * file asli tujuan multi-drawable atau tidak terbaca
     * tidak membatalkan deteksi; tujuan satu drawable
     * hanya boleh bila aslinya berskeleton tubuh lengkap,
     * slot pakaian (skeleton tidak lengkap) membuat
     * deteksi meragukan dan perilaku ON/OFF lama yang
     * dipakai. Pakaian/rambut satu drawable tidak pernah
     * masuk deteksi ini.
     */
    fun isFullPed(
        incomingBytes: ByteArray,
        originalBytes: ByteArray?
    ): Boolean = try {
        val parsed = parse(incomingBytes)
        if (!parsed.isPc || parsed.drawableCount < 2 ||
            !fullBodySkeleton(parsed)
        ) {
            false
        } else if (originalBytes == null) {
            true
        } else {
            // v0.7.58: tujuan yang tidak terbaca (inspect
            // null) bukan bukti slot pakaian, jadi tidak
            // membatalkan deteksi kuat di atas. Tujuan
            // multi-drawable jelas slot ped. Tujuan satu
            // drawable hanya boleh bila file aslinya
            // sendiri berskeleton tubuh lengkap (slot ped
            // satu drawable); slot pakaian skeletonnya
            // tidak lengkap dan tetap diblokir.
            val originalInfo = inspect(originalBytes)
            when {
                originalInfo == null -> true
                originalInfo.drawableCount > 1 -> true
                else -> try {
                    fullBodySkeleton(parse(originalBytes))
                } catch (_: Throwable) {
                    false
                }
            }
        }
    } catch (_: Throwable) {
        false
    }


    /**
     * v0.7.84: deteksi prop PC native pola helm Shark
     * yang terbukti di perangkat Yudha tampil dan tidak
     * crash dipasang tanpa konversi sama sekali,
     * sedangkan hasil konversinya tidak tampil. Kuat
     * hanya untuk pola persis itu: root dictionary
     * vtable 0x100000000 dengan layout PC native sah,
     * satu drawable/satu model tanpa skeleton, dua
     * geometry declaration prop PC 52 byte persis, dan
     * dua bahan ped + ped_alpha (urutan bebas).
     * v0.7.86: pola kedua atas permintaan Yudha, dari
     * file gagal p_head_014 kirimannya yang dilewati
     * geometry besar layout tidak dikenal: satu
     * drawable/satu model/satu geometry tanpa skeleton
     * dan tanpa tulang, stride 36 byte declaration
     * persis (posisi, normal satuan, Colour0, UV
     * bergeser -16), satu bahan 0xe4df46d5, index sah.
     * Pola itu dipasang apa adanya tanpa konversi
     * seperti Shark agar tidak terlewati dan replace
     * berhasil. Tujuan asli bila tersedia wajib slot
     * prop yang sama: satu drawable tanpa skeleton;
     * tujuan tidak terbaca atau berskeleton membuat
     * deteksi meragukan dan perilaku ON/OFF lama yang
     * dipakai. Nexx ekspor Sollumz, pakaian, dan
     * rambut tidak pernah masuk pola ini.
     */
    fun isNativePcPropAsIs(
        incomingBytes: ByteArray,
        originalBytes: ByteArray?
    ): Boolean = try {
        val parsed = parse(incomingBytes)
        val sys = parsed.parts.system
        val r = BinReader(sys)
        fun declMatches(go: Int, declBytes: ByteArray): Boolean {
            val vb = optSysPtr(r, go + 0x18, sys.size)
            val decl = vb?.let { optSysPtr(r, it + 0x30, sys.size) }
            return decl != null &&
                decl + declBytes.size <= sys.size &&
                declBytes.indices.all { sys[decl + it] == declBytes[it] }
        }
        val sharkPattern = parsed.nativePc &&
            parsed.models[0].geometryOffsets.size == 2 &&
            parsed.shaders.size == 2 &&
            parsed.shaders.map {
                r.u64(it.shaderOffset + 0x08)
            }.toSet() == setOf(0x34d90761L, 0x44789aa6L) &&
            parsed.models[0].geometryOffsets.all { go ->
                r.u16(go + 0x70) == 52 &&
                    declMatches(go, PROP_DECLARATION_52)
            }
        val compactPattern = run {
            if (parsed.models[0].geometryOffsets.size != 1 ||
                parsed.shaders.size != 1 ||
                r.u64(parsed.shaders[0].shaderOffset + 0x08) !=
                0xe4df46d5L
            ) {
                false
            } else {
                val go = parsed.models[0].geometryOffsets[0]
                val vb = optSysPtr(r, go + 0x18, sys.size)
                val ib = optSysPtr(r, go + 0x38, sys.size)
                val vertexCount = r.u16(go + 0x60)
                val indexCount =
                    r.u32(go + 0x58).toLong() and 0xFFFFFFFFL
                if (r.u16(go + 0x70) != 36 ||
                    r.u16(go + 0x72) != 0 ||
                    !declMatches(go, PROP_DECLARATION_36) ||
                    vb == null || ib == null ||
                    vb + 0x80 > sys.size || ib + 0x60 > sys.size ||
                    vertexCount < 1 || indexCount < 3 ||
                    indexCount % 3L != 0L ||
                    r.u64(vb + 0x08) != 36L ||
                    r.u64(vb + 0x18) != vertexCount.toLong() ||
                    r.u64(ib + 0x08) != indexCount
                ) {
                    false
                } else {
                    val vData = optSysPtr(r, vb + 0x20, sys.size)
                    val iData = optSysPtr(r, ib + 0x10, sys.size)
                    vData != null && iData != null &&
                        vData + vertexCount * 36 <= sys.size &&
                        iData + indexCount * 2 <= sys.size &&
                        (0 until vertexCount).all { v ->
                            val off = vData + v * 36
                            val nx = f32(r, off + 12)
                            val ny = f32(r, off + 16)
                            val nz = f32(r, off + 20)
                            val nLen = kotlin.math.sqrt(
                                nx * nx + ny * ny + nz * nz
                            )
                            (0 until 3).all { axis ->
                                f32(r, off + axis * 4).isFinite()
                            } && nLen in 0.99f..1.01f &&
                                f32(r, off + 28) in -17f..-15f &&
                                f32(r, off + 32) in -17f..-15f
                        } &&
                        (0 until indexCount.toInt()).all { i ->
                            r.u16(iData + i * 2) < vertexCount
                        }
                }
            }
        }
        if (!parsed.isPc ||
            parsed.drawableCount != 1 ||
            parsed.models.size != 1 ||
            optSysPtr(
                r, parsed.drawableOffsets[0] + 0x18, sys.size
            ) != null ||
            !(sharkPattern || compactPattern)
        ) {
            false
        } else if (originalBytes == null) {
            true
        } else {
            val original = try {
                parse(originalBytes)
            } catch (_: Throwable) {
                null
            }
            original != null && original.drawableCount == 1 &&
                optSysPtr(
                    BinReader(original.parts.system),
                    original.drawableOffsets[0] + 0x18,
                    original.parts.system.size
                ) == null
        }
    } catch (_: Throwable) {
        false
    }

    private fun fullBodySkeleton(parsed: Parsed): Boolean {
        val sys = parsed.parts.system
        val r = BinReader(sys)
        val required = listOf(
            "pelvis", "spine", "head", "upperarm",
            "hand", "thigh", "foot"
        )
        for (drawableOff in parsed.drawableOffsets) {
            val sk = try {
                optSysPtr(r, drawableOff + 0x18, sys.size)
            } catch (_: Throwable) { null } ?: continue
            if (sk + 0x70 > sys.size) continue
            // Skeleton PC vtable-nya 0x1200585f; skeleton
            // Android asli vtable-nya alamat 0x140xxxxxx
            // (beda per build). Keduanya diterima agar
            // file tujuan asli bisa dinilai skeletonnya.
            val skVtable = r.u64(sk)
            if (skVtable != 0x1200585fL &&
                skVtable !in 0x140000000L until 0x141000000L
            ) continue
            val bones = r.u8(sk + 0x1a)
            if (bones < 64) continue
            if (r.u16(sk + 0x5e) != bones) continue
            val boneArrOff = try {
                optSysPtr(r, sk + 0x20, sys.size)
            } catch (_: Throwable) { null } ?: continue
            if (boneArrOff + bones * 0x50 > sys.size) continue
            val names = try {
                (0 until bones).map { b ->
                    val nameOff = optSysPtr(
                        r, boneArrOff + b * 0x50 + 0x38, sys.size
                    ) ?: return@map ""
                    r.cString(nameOff, sys.size)
                        .lowercase(Locale.US)
                }
            } catch (_: Throwable) { continue }
            if (names.any { it.isEmpty() }) continue
            if (required.all { need ->
                    names.any { it.contains(need) }
                }
            ) return true
        }
        return false
    }

    // ---- Page layout RSC7 ----
    private val PAGE_MULTS = intArrayOf(256, 128, 64, 32, 16, 8, 4, 2, 1)
    private val PAGE_CAPS = intArrayOf(1, 3, 15, 63, 127, 1, 1, 1, 1)
    private val PAGE_FLAG_SHIFTS = intArrayOf(4, 5, 7, 11, 17, 24, 25, 26, 27)
    private val PAGE_FLAG_WIDTHS = intArrayOf(1, 2, 4, 6, 7, 1, 1, 1, 1)

    internal fun pageSizesFromFlags(flags: Int): List<Int> {
        val base = 0x200 shl (flags and 0xF)
        val sizes = mutableListOf<Int>()
        for (i in PAGE_MULTS.indices) {
            val count = (flags ushr PAGE_FLAG_SHIFTS[i]) and
                ((1 shl PAGE_FLAG_WIDTHS[i]) - 1)
            repeat(count) { sizes.add(base * PAGE_MULTS[i]) }
        }
        return sizes
    }

    private class PageLayout(
        val size: Int,
        val flagsNoVersion: Int,
        val pageSizes: List<Int>
    )

    private fun choosePageLayout(need: Int, originalFlags: Int): PageLayout? {
        if (need <= 0) return PageLayout(0, 0, emptyList())
        val originalPages = pageSizesFromFlags(originalFlags).size
        val maxPages = minOf(
            maxOf(originalPages, (need + 262143) / 262144 + 4), 64
        )
        var best: PageLayout? = null
        val combos = mutableListOf<IntArray>()
        fun gen(index: Int, left: Int, current: IntArray) {
            if (index == PAGE_MULTS.size) {
                if (current.sum() > 0) combos.add(current.copyOf())
                return
            }
            val cap = minOf(PAGE_CAPS[index], left)
            for (c in 0..cap) {
                current[index] = c
                gen(index + 1, left - c, current)
            }
            current[index] = 0
        }
        gen(0, maxPages, IntArray(PAGE_MULTS.size))
        for (shift in 0..15) {
            val base = 0x200 shl shift
            for (counts in combos) {
                var units = 0L
                var pages = 0
                var smallestOk = true
                for (i in PAGE_MULTS.indices) {
                    if (counts[i] == 0) continue
                    if (base.toLong() * PAGE_MULTS[i] < 8192L ||
                        base.toLong() * PAGE_MULTS[i] > 262144L
                    ) {
                        smallestOk = false
                        break
                    }
                    units += counts[i].toLong() * PAGE_MULTS[i]
                    pages += counts[i]
                }
                if (!smallestOk) continue
                val size = base.toLong() * units
                if (size < need || size > Int.MAX_VALUE) continue
                val current = best
                if (current != null &&
                    (size > current.size ||
                        (size.toInt() == current.size &&
                            pages >= current.pageSizes.size))
                ) continue
                var flags = shift
                val sizes = mutableListOf<Int>()
                for (i in PAGE_MULTS.indices) {
                    flags = flags or (counts[i] shl PAGE_FLAG_SHIFTS[i])
                    repeat(counts[i]) { sizes.add(base * PAGE_MULTS[i]) }
                }
                if (Rsc7.sizeFromFlags(flags) != size) continue
                best = PageLayout(size.toInt(), flags, sizes)
            }
        }
        return best
    }

    /**
     * Ujung data terpakai segment: ekor padding seragam 0xcd/0x00
     * sepanjang >= 4 KiB boleh dipotong asal tidak ada pointer
     * sejajar 8 byte di system segment yang menunjuk ke sana.
     */
    private fun usedExtent(
        segment: ByteArray,
        system: ByteArray,
        base: Long
    ): Int? {
        if (segment.size < 8192) return null
        val pad = segment[segment.size - 1]
        if (pad != 0.toByte() && pad != 0xCD.toByte()) return null
        var extent = segment.size
        while (extent > 0 && segment[extent - 1] == pad) extent--
        if (segment.size - extent < 4096 || extent < 64) return null
        val r = BinReader(system)
        var o = 0
        while (o + 8 <= system.size) {
            val v = r.u64(o)
            if (v >= base + extent && v < base + segment.size) return null
            o += 8
        }
        return extent
    }

    private fun f32(reader: BinReader, off: Int): Float =
        Float.fromBits(reader.u32(off))

    private fun validBounds(values: FloatArray): Boolean {
        if (values.size != 8) return false
        for (axis in 0 until 3) {
            val lo = values[axis]
            val hi = values[4 + axis]
            if (!lo.isFinite() || !hi.isFinite()) return false
            if (lo > hi || lo < -1000f || hi > 1000f) return false
        }
        return true
    }

    private fun boundsCount(geomCount: Int): Int =
        if (geomCount == 1) 1 else geomCount + 1

    // v0.7.47: alokasi shader-index lama di file PC adalah
    // array u16 per geometry, minimum 16 byte, dibulatkan
    // 16: gc3/gc5 = 16 byte (alokasi berikutnya langsung
    // sesudahnya, mis. array LOD drawable s_f_y_stripper),
    // gc11 = 32 byte. Menganggapnya gc*8 membuat guard
    // menolak pointer LOD yang sah dan penolakan rentang
    // tumpang tindih, serta penolan lama bisa menghapus
    // struktur hidup sesudahnya.
    private fun shaderIndexAllocSize(geomCount: Int): Int =
        align16(maxOf(16, geomCount * 2))

    // ---- Template file Android asli tujuan ----

    private class Template(
        val parsed: Parsed,
        val vtables: Map<Long, Long>,
        val texturesByName: Map<String, EmbeddedTex>,
        val shader: ShaderRef?,
        val shaderGroupHash: Long,
        val drawableName: String?,
        // Selisih bounds drawable - bounds model template (x,y,z).
        val drawableBoundsDelta: FloatArray?,
        // Field drawable+0x9a template (feet stok 19 vs PC 49).
        val drawableField9a: Int?,
        // Vertex declaration template utuh 0x20 byte. Blok decl
        // hasil hanya 16 byte sebelumnya, byte +0x10.. terisi
        // struct berikutnya (rambut v0.7.23 botak).
        val declBytes: ByteArray?,
        // v0.7.47: semua shader template per drawable, untuk
        // file ped utuh multi-drawable.
        val shaders: List<ShaderRef> = emptyList()
    )

    private fun templateOf(
        originalBytes: ByteArray?,
        incomingDrawableCount: Int = -1
    ): Template? {
        if (originalBytes == null) return null
        return try {
            // v0.7.48: template dari build lain (patchday4ng)
            // versi resource dan vtable-nya beda; terima dan
            // ikuti vtable per peran dari template itu.
            // v0.7.49: header template patchday tersamar
            // (magic RSC7 tidak ada, deflate mulai +16).
            // extractResource sekarang membangun ulang header
            // dari TOC, tetapi terima juga bentuk tersamar di
            // sini sebagai cadangan: inflate payload dan
            // perlakukan seluruhnya sebagai system segment
            // (template hanya dibaca system-nya; tekstur
            // tertanam tanpa graphics tidak dikenali, vtable
            // tekstur diturunkan dari placeholder seperti
            // jalur template tanpa tekstur tertanam).
            val parsed = if (Rsc7.isRsc7(originalBytes)) {
                parse(originalBytes, allowAnyVersion = true)
            } else {
                val inflater = java.util.zip.Inflater(true)
                inflater.setInput(
                    originalBytes, 16, originalBytes.size - 16
                )
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                while (!inflater.finished()) {
                    val n = inflater.inflate(buf)
                    if (n == 0) break
                    out.write(buf, 0, n)
                    require(out.size() <= 256 * 1024 * 1024) {
                        "Template .ydd terlalu besar."
                    }
                }
                require(inflater.finished()) {
                    "Payload template .ydd tidak dapat di-inflate."
                }
                parseParts(
                    Rsc7.Parts(165, 0, 0, out.toByteArray(), ByteArray(0)),
                    allowAnyVersion = true
                )
            }
            if (parsed.isPc) return null
            val sys = parsed.parts.system
            val r = BinReader(sys)
            val map = HashMap(VTABLE_MAP)
            fun androidVtable(off: Int): Long? {
                if (off + 8 > sys.size) return null
                val v = r.u64(off)
                return if (v in 0x140000000L until 0x141000000L) {
                    v
                } else {
                    null
                }
            }
            map[PC_DICT_VTABLE] = r.u64(0)
            val drawableOff = parsed.drawableOffsets.first()
            androidVtable(drawableOff)?.let { map[0xb8aaf60dL] = it }
            // Shader group + texture dictionary: cari di semua
            // drawable (drawable pertama ped utuh bisa tidak
            // punya texture dictionary).
            for (off in parsed.drawableOffsets) {
                val sg = optSysPtr(r, off + 0x10, sys.size) ?: continue
                if (map[PC_SHADER_GROUP_VTABLE] ==
                    VTABLE_MAP[PC_SHADER_GROUP_VTABLE]
                ) {
                    androidVtable(sg)?.let {
                        map[PC_SHADER_GROUP_VTABLE] = it
                    }
                }
                val td = optSysPtr(r, sg + 0x08, sys.size)
                if (td != null && map[0x650890b2L] ==
                    VTABLE_MAP[0x650890b2L]
                ) {
                    androidVtable(td)?.let { map[0x650890b2L] = it }
                }
            }
            // Skeleton: cari di semua drawable. Pada ped utuh
            // hanya sebagian drawable yang punya skeleton;
            // drawable pertama kosong (penyebab vtable skeleton
            // lama tertinggal di hasil v0.7.47).
            for (off in parsed.drawableOffsets) {
                val sk = optSysPtr(r, off + 0x18, sys.size) ?: continue
                val vt = androidVtable(sk)
                if (vt != null) {
                    map[0x1200585fL] = vt
                    break
                }
            }
            val model = parsed.models.first()
            androidVtable(model.offset)?.let { map[PC_MODEL_VTABLE] = it }
            val geomOff = model.geometryOffsets.first()
            androidVtable(geomOff)?.let { map[PC_GEOMETRY_VTABLE] = it }
            optSysPtr(r, geomOff + 0x18, sys.size)?.let {
                androidVtable(it)?.let { vt ->
                    map[PC_VERTEX_BUFFER_VTABLE] = vt
                }
            }
            optSysPtr(r, geomOff + 0x38, sys.size)?.let {
                androidVtable(it)?.let { vt -> map[0xe745d530L] = vt }
            }
            // Placeholder: struct parameter shader bernama di
            // +0x28 yang bukan tekstur tertanam; ambil vtable
            // terbanyak dari parameter semua shader template.
            val textureOffsets = parsed.embeddedTextures
                .map { it.offset }.toSet()
            val placeholderCounts = HashMap<Long, Int>()
            for (shaderRef in parsed.shaders) {
                for ((ti, type) in shaderRef.types.withIndex()) {
                    if (type and 0xFFL != 0L) continue
                    val v = shaderRef.values[ti]
                    if (v < Rsc7.SYSTEM_BASE ||
                        v >= Rsc7.SYSTEM_BASE + sys.size
                    ) continue
                    val off = (v - Rsc7.SYSTEM_BASE).toInt()
                    if (off in textureOffsets) continue
                    val vt = androidVtable(off) ?: continue
                    if (off + 0x30 > sys.size) continue
                    val nameOff = optSysPtr(r, off + 0x28, sys.size)
                        ?: continue
                    val name = try {
                        r.cString(nameOff, sys.size)
                    } catch (_: Throwable) {
                        ""
                    }
                    if (name.isNotEmpty()) {
                        placeholderCounts[vt] =
                            (placeholderCounts[vt] ?: 0) + 1
                    }
                }
            }
            placeholderCounts.maxByOrNull { it.value }?.let {
                map[PC_PLACEHOLDER_VTABLE] = it.key
            }
            // Tekstur tertanam dari struct template sendiri;
            // bila template tidak punya (ped patchday tekstur
            // terpisah di .ytd), turunkan dari placeholder:
            // selisih placeholder-tekstur sama pada pola lama
            // dan patchday (0x1290).
            val firstTex = parsed.embeddedTextures.firstOrNull()
            if (firstTex != null) {
                androidVtable(firstTex.offset)?.let {
                    map[PC_TEXTURE_VTABLE] = it
                }
            } else if (map[PC_PLACEHOLDER_VTABLE] !=
                VTABLE_MAP[PC_PLACEHOLDER_VTABLE]
            ) {
                map[PC_TEXTURE_VTABLE] =
                    map.getValue(PC_PLACEHOLDER_VTABLE) - 0x1290L
            }
            // Texture dictionary tidak ditemukan di template
            // build lain: turunkan dari dictionary dengan
            // selisih pola lama (0x6020), bukan vtable lama.
            if (map[0x650890b2L] == VTABLE_MAP[0x650890b2L] &&
                map.getValue(PC_DICT_VTABLE) != ANDROID_DICT_VTABLE
            ) {
                map[0x650890b2L] =
                    map.getValue(PC_DICT_VTABLE) + 0x6020L
            }
            if (map.values.any { it < 0x140000000L }) return null
            // Jumlah drawable beda (ped utuh mod 7 vs asli
            // 16/20): shader/bounds/nama drawable pertama
            // template jangan diterapkan ke semua komponen;
            // hanya vtable template yang diikuti.
            val sameDrawableCount = incomingDrawableCount < 0 ||
                incomingDrawableCount == parsed.drawableCount
            val shader = if (sameDrawableCount) {
                parsed.shaders.firstOrNull()
            } else {
                null
            }
            // v0.7.61: hash shader di shader+0x08, bukan
            // group+0x58 (hanya sama bila shader inline
            // di group+0x50).
            val sgHash = if (shader != null) {
                r.u64(shader.shaderOffset + 0x08)
            } else 0L
            val drawableName = if (sameDrawableCount) {
                optSysPtr(r, drawableOff + 0xa8, sys.size)?.let {
                    try {
                        r.cString(it, sys.size)
                    } catch (_: Throwable) {
                        null
                    }
                }
            } else {
                null
            }
            // Delta bounds drawable terhadap bounds model template.
            var delta: FloatArray? = null
            if (sameDrawableCount && model.boundsOffset >= 0 &&
                model.boundsOffset + 0x20 <= sys.size &&
                drawableOff + 0x50 <= sys.size
            ) {
                val dMin = FloatArray(3) { f32(r, drawableOff + 0x30 + it * 4) }
                val mMin = FloatArray(3) { f32(r, model.boundsOffset + it * 4) }
                if (dMin.all { it.isFinite() } && mMin.all { it.isFinite() }) {
                    delta = FloatArray(3) { dMin[it] - mMin[it] }
                }
            }
            Template(
                parsed, map,
                parsed.embeddedTextures.associateBy {
                    it.name.lowercase(Locale.US)
                },
                shader, sgHash, drawableName, delta,
                if (sameDrawableCount &&
                    drawableOff + 0x9c <= sys.size
                ) {
                    r.u16(drawableOff + 0x9a)
                } else null,
                optSysPtr(r, geomOff + 0x18, sys.size)?.let { vb ->
                    optSysPtr(r, vb + 0x30, sys.size)?.let { decl ->
                        if (decl + 0x20 <= sys.size) {
                            sys.copyOfRange(decl, decl + 0x20)
                        } else null
                    }
                },
                if (sameDrawableCount) parsed.shaders else emptyList()
            )
        } catch (_: Throwable) {
            null
        }
    }

    // ---- Pecah geometry besar + permutasi blend (v0.7.18) ----
    // Contoh Android aman terbesar: vertex 3.637 / index 16.362
    // (uppr). Geometry PC jauh di atas itu (vertex 17.424, index
    // 65.532) dipecah per triangle agar tiap geometry hasil
    // vertex <= 3.600 dan index <= 16.384.
    private const val MAX_CHUNK_VERTICES = 3600
    private const val MAX_CHUNK_INDICES = 16384
    private const val PC_INDEX_BUFFER_VTABLE = 0xe745d530L

    // Vertex declaration stride-72 yang dikenal (identik di uppr,
    // lowr/feet asli Android, dan lowr/feet PC): posisi 3x f32,
    // blend weight 4x u8 di +12, blend index 4x u8 di +16,
    // normal 3x f32 di +20, lalu warna/UV/tangent sampai 72.
    private val KNOWN_DECLARATION = byteArrayOf(
        0xFF.toByte(), 0x40, 0x00, 0x00, 0x48, 0x00, 0x00, 0x09,
        0x96.toByte(), 0x69, 0x99.toByte(), 0x55,
        0x55, 0x55, 0x55, 0x77
    )

    // Vertex declaration stride-64 mod rambut PC (hair_003_u):
    // posisi/blend/normal di offset yang sama dengan stride-72,
    // tanpa satu elemen ekor. Geometry-nya besar (vertex/index
    // 57.393) dan field triCount +0x5c nol, geometry+0x78 bukan
    // pointer data melainkan nilai kecil (checksum). v0.7.20
    // menolaknya sebagai tidak konsisten/tidak dikenal, sehingga
    // model rambut PC tidak terkonversi (rambut tidak tampil
    // penuh), sedangkan apa adanya crash ganti karakter.
    private val KNOWN_DECLARATION_64 = byteArrayOf(
        0x7F, 0x40, 0x00, 0x00, 0x40, 0x00, 0x00, 0x08,
        0x96.toByte(), 0x69, 0x99.toByte(), 0x55,
        0x55, 0x55, 0x55, 0x77
    )

    // v0.7.82: declaration prop PC native stride-52
    // (helm Shark): posisi 3x f32, normal 3x f32 di
    // +12, Colour0 di +24, UV0 2x f32 di +28, tangent
    // 4x f32 di +36. Declaration prop Android asli
    // stride-64 (191/191 bagian model p_head asli dan
    // helm Nexx yang terbukti tampil): unsur yang sama
    // ditambah Colour1 di +28 dan UV1 di +40, UV0
    // bergeser ke +32 dan tangent ke +48.
    private val PROP_DECLARATION_52 = byteArrayOf(
        0x59, 0x40, 0x00, 0x00, 0x34, 0x00, 0x00, 0x05,
        0x96.toByte(), 0x69, 0x99.toByte(), 0x55,
        0x55, 0x55, 0x55, 0x77
    )
    private val PROP_DECLARATION_64 = byteArrayOf(
        0xF9.toByte(), 0x40, 0x00, 0x00, 0x40, 0x00, 0x00, 0x07,
        0x96.toByte(), 0x69, 0x99.toByte(), 0x55,
        0x55, 0x55, 0x55, 0x77
    )

    // v0.7.86: declaration prop ringkas stride-36
    // (p_head_014 kiriman Yudha): posisi 3x f32, normal
    // 3x f32 di +12, Colour0 di +24, UV 2x f32 di +28
    // bergeser -16. Satu geometry besar tanpa tulang,
    // satu bahan 0xe4df46d5; terdeteksi dipasang apa
    // adanya seperti Shark atas permintaan Yudha.
    private val PROP_DECLARATION_36 = byteArrayOf(
        0x59, 0x00, 0x00, 0x00, 0x24, 0x00, 0x00, 0x04,
        0x96.toByte(), 0x69, 0x99.toByte(), 0x55,
        0x55, 0x55, 0x55, 0x77
    )

    private class ChunkPlan(
        val vertexBytes: ByteArray,
        val indexBytes: ByteArray,
        val vertexCount: Int,
        val indexCount: Int,
        val bounds: FloatArray
    ) {
        var vertexDataOff: Int = -1
        var indexDataOff: Int = -1
        var geometryOff: Int = -1
        var vbOff: Int = -1
        var ibOff: Int = -1
    }

    private class GeomPlan(
        val offset: Int,
        val vbOffset: Int,
        val ibOffset: Int,
        val stride: Int,
        val boneCount: Int,
        val boneIdsOffset: Int,
        val vertexCount: Int,
        val indexCount: Int,
        val vertexDataOff: Int,
        val vertexDataSize: Int,
        val indexDataOff: Int,
        val indexDataSize: Int,
        val declOffset: Int,
        val knownLayout: Boolean,
        val chunks: List<ChunkPlan>,
        // Bounds hasil tunggal (tanpa pecah) bila layout dikenal;
        // null bila bounds asli dipertahankan.
        val singleBounds: FloatArray?,
        // Duplikasi vertex sangat tinggi (rambut): jalur
        // dedup-per-byte + BFS + pemadatan v0.7.28. Selain itu
        // jalur terbukti v0.7.20 (v0.7.29).
        val highDuplication: Boolean = false,
        // v0.7.82: titik prop PC 52 byte diperluas ke
        // 64 byte pola Android (helm Shark).
        val expandProp52: Boolean = false
    ) {
        var expandedDataOff: Int = -1
        val resultStride: Int get() = if (expandProp52) 64 else stride
        val resultVertexDataOff: Int
            get() = if (expandProp52) expandedDataOff else vertexDataOff
        val chunked: Boolean get() = chunks.isNotEmpty()
        // Ukuran struct geometry lama: bone id inline sesudah
        // 0xa0 hanya bila memang di sana; mod rambut bone id di
        // tempat lain dan +0xa0 adalah tekstur tertanam.
        val oldStructSize: Int get() =
            if (boneIdsOffset == offset + 0xa0) align16(0xa0 + boneCount * 2) else 0xa0
        val resultCount: Int get() = if (chunked) chunks.size else 1
        var newGeometryOff: Int = -1
    }

    /**
     * Permutasi blend satu vertex stride-72 ke peringkat Android:
     * slot2 bobot terbesar, slot1 kedua, slot0 ketiga, slot3
     * keempat. Pasangan weight/index ikut berpindah, index slot
     * berbobot nol dinolkan, jumlah bobot dinormalkan tepat 255
     * (skala proporsional largest-remainder, urutan bobot terjaga).
     */
    /**
     * Normalkan Colour0 putih penuh geometry pakaian stride-72
     * ke oranye vanilla (255,128,0,255). Colour0 ped adalah
     * data pencahayaan, bukan warna kain: vanilla dan mod yang
     * tampil utuh memakai hijau sekitar 128 dan biru sekitar 0,
     * sedangkan hoodie ESSENTIAL putih penuh di semua vertex
     * dan tampil berbintik putih di lengan/tudung sesudah
     * konversi. Hanya nilai persis putih penuh yang diubah;
     * Colour0 berpola lain dan rambut stride-64 tidak disentuh.
     */
    private fun normalizeWhiteColour0(
        bytes: ByteArray, off: Int, stride: Int
    ) {
        if (stride != 72) return
        if (bytes[off + 32] == 0xFF.toByte() &&
            bytes[off + 33] == 0xFF.toByte() &&
            bytes[off + 34] == 0xFF.toByte() &&
            bytes[off + 35] == 0xFF.toByte()
        ) {
            bytes[off + 33] = 128.toByte()
            bytes[off + 34] = 0
        }
    }

    /**
     * v0.9.8: peta perbaikan vertex putih-pojok stride-72.
     * Vertex anomali: Colour0 (+32) dan Colour1 (+36)
     * putih penuh serta UV0 (+40) di pojok tekstur
     * (u~0, v~1), pola strip polos hoodie ghost. Nilai
     * pengganti adalah ekor +32..+72 (warna/UV/tangent)
     * vertex duplikat berposisi persis yang berpola
     * normal. Tanpa duplikat normal vertex dibiarkan.
     */
    private fun whiteCornerVertexFixes(
        bytes: ByteArray, dataOff: Int,
        vertexCount: Int, stride: Int
    ): Map<Int, ByteArray> {
        if (stride != 72) return emptyMap()
        fun f32At(off: Int): Float =
            java.lang.Float.intBitsToFloat(
                (bytes[off].toInt() and 0xFF) or
                    ((bytes[off + 1].toInt() and 0xFF) shl 8) or
                    ((bytes[off + 2].toInt() and 0xFF) shl 16) or
                    ((bytes[off + 3].toInt() and 0xFF) shl 24)
            )
        fun anomalous(off: Int): Boolean {
            for (i in 32 until 40) {
                if (bytes[off + i] != 0xFF.toByte()) return false
            }
            val u = f32At(off + 40)
            val v = f32At(off + 44)
            return u.isFinite() && v.isFinite() &&
                kotlin.math.abs(u) < 0.01f &&
                kotlin.math.abs(v - 1f) < 0.01f
        }
        fun posKey(off: Int): String {
            val sb = StringBuilder(24)
            for (i in 0 until 12) {
                sb.append(
                    "%02x".format(bytes[off + i].toInt() and 0xFF)
                )
            }
            return sb.toString()
        }
        val normalByPos = HashMap<String, Int>()
        var anyAnomalous = false
        for (v in 0 until vertexCount) {
            val off = dataOff + v * stride
            if (off + stride > bytes.size) return emptyMap()
            if (anomalous(off)) {
                anyAnomalous = true
            } else {
                normalByPos.putIfAbsent(posKey(off), v)
            }
        }
        if (!anyAnomalous) return emptyMap()
        val fixes = HashMap<Int, ByteArray>()
        for (v in 0 until vertexCount) {
            val off = dataOff + v * stride
            if (!anomalous(off)) continue
            val dup = normalByPos[posKey(off)] ?: continue
            val dupOff = dataOff + dup * stride
            fixes[v] = bytes.copyOfRange(dupOff + 32, dupOff + 72)
        }
        return fixes
    }

    private fun permuteBlendVertex(
        src: ByteArray, srcOff: Int, dst: ByteArray, dstOff: Int
    ) {
        val weights = IntArray(4) { src[srcOff + 12 + it].toInt() and 0xFF }
        val indices = IntArray(4) { src[srcOff + 16 + it].toInt() and 0xFF }
        val sum = weights.sum()
        val scaled = IntArray(4)
        if (sum <= 0) {
            scaled[2] = 255
            val keep = indices[weights.indices.maxByOrNull { weights[it] } ?: 0]
            for (i in 0 until 4) {
                dst[dstOff + 12 + i] = scaled[i].toByte()
                dst[dstOff + 16 + i] = (if (i == 2) keep else 0).toByte()
            }
            return
        }
        var assigned = 0
        val remainders = IntArray(4)
        for (i in 0 until 4) {
            val exact = weights[i] * 255
            scaled[i] = exact / sum
            remainders[i] = exact % sum
            assigned += scaled[i]
        }
        var left = 255 - assigned
        val byRemainder = (0 until 4).sortedWith(
            compareByDescending<Int> { remainders[it] }
                .thenByDescending { weights[it] }.thenBy { it }
        )
        var k = 0
        while (left > 0) {
            scaled[byRemainder[k % 4]]++
            left--
            k++
        }
        // Peringkat menurun, stabil untuk bobot sama.
        val ranked = (0 until 4).sortedWith(
            compareByDescending<Int> { scaled[it] }.thenBy { it }
        )
        // ranked[0] -> slot2, ranked[1] -> slot1,
        // ranked[2] -> slot0, ranked[3] -> slot3.
        val slotOfRank = intArrayOf(2, 1, 0, 3)
        for (rank in 0 until 4) {
            val from = ranked[rank]
            val slot = slotOfRank[rank]
            dst[dstOff + 12 + slot] = scaled[from].toByte()
            dst[dstOff + 16 + slot] =
                (if (scaled[from] == 0) 0 else indices[from]).toByte()
        }
    }

    private fun vertexBounds(
        sys: ByteArray, vertexDataOff: Int, stride: Int,
        vertexIds: IntArray?
    ): FloatArray {
        val r = BinReader(sys)
        val mins = floatArrayOf(
            Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
            Float.POSITIVE_INFINITY
        )
        val maxs = floatArrayOf(
            Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY,
            Float.NEGATIVE_INFINITY
        )
        val count = vertexIds?.size ?: 0
        for (n in 0 until count) {
            val off = vertexDataOff + vertexIds!![n] * stride
            for (axis in 0 until 3) {
                val v = f32(r, off + axis * 4)
                if (v < mins[axis]) mins[axis] = v
                if (v > maxs[axis]) maxs[axis] = v
            }
        }
        return floatArrayOf(
            mins[0], mins[1], mins[2], mins[0],
            maxs[0], maxs[1], maxs[2], maxs[0]
        )
    }

    /** Layout page dari flags RSC7 apa adanya (template/asli). */
    private fun layoutFromFlags(flags: Int): PageLayout = PageLayout(
        Rsc7.sizeFromFlags(flags).toInt(),
        flags and 0x0FFFFFFF,
        pageSizesFromFlags(flags)
    )

    /**
     * Layout page untuk segment sebesar [size] dengan tiap page
     * <= 256 KiB (pola page system Android asli), urutan page
     * menurun, total persis [size] agar offset tidak berubah.
     * Null bila ukuran tidak dapat dinyatakan (bukan kelipatan
     * 8 KiB atau page terlalu banyak).
     */
    private fun splitPageLayout(size: Int): PageLayout? {
        if (size <= 0 || size % 8192 != 0) return null
        val sizes = mutableListOf<Int>()
        var rest = size
        while (rest >= 262144) {
            sizes.add(262144)
            rest -= 262144
        }
        for (page in intArrayOf(131072, 65536, 32768, 16384, 8192)) {
            if (rest >= page) {
                sizes.add(page)
                rest -= page
            }
        }
        if (rest != 0 || sizes.isEmpty() || sizes.size > 64) return null
        // Flags basis 8 KiB (shift 4): mult 32=256 KiB (maks 63),
        // 16=128 KiB (maks 127), 8/4/2/1 untuk sisa biner.
        val counts = IntArray(PAGE_MULTS.size)
        for (page in sizes) {
            val mult = page / 8192
            val idx = PAGE_MULTS.indexOf(mult)
            if (idx < 0) return null
            counts[idx]++
            if (counts[idx] > PAGE_CAPS[idx]) return null
        }
        var flags = 4
        for (i in PAGE_MULTS.indices) {
            flags = flags or (counts[i] shl PAGE_FLAG_SHIFTS[i])
        }
        if (Rsc7.sizeFromFlags(flags) != size.toLong()) return null
        if (pageSizesFromFlags(flags) != sizes) return null
        return PageLayout(size, flags, sizes)
    }

    /**
     * Semua layout page <= [maxPages] page, tiap page >= 8 KiB,
     * ukuran total <= [maxSize]. Untuk penyusutan graphics.
     */
    private fun allPageLayouts(maxPages: Int, maxSize: Int): List<PageLayout> {
        val combos = mutableListOf<IntArray>()
        fun gen(index: Int, left: Int, current: IntArray) {
            if (index == PAGE_MULTS.size) {
                if (current.sum() > 0) combos.add(current.copyOf())
                return
            }
            val cap = minOf(PAGE_CAPS[index], left)
            for (c in 0..cap) {
                current[index] = c
                gen(index + 1, left - c, current)
            }
            current[index] = 0
        }
        gen(0, maxPages, IntArray(PAGE_MULTS.size))
        val layouts = mutableListOf<PageLayout>()
        val seen = HashSet<Int>()
        for (shift in 0..15) {
            val base = 0x200 shl shift
            for (counts in combos) {
                var units = 0L
                var pages = 0
                var smallestOk = true
                for (i in PAGE_MULTS.indices) {
                    if (counts[i] == 0) continue
                    if (base.toLong() * PAGE_MULTS[i] < 8192L) {
                        smallestOk = false
                        break
                    }
                    units += counts[i].toLong() * PAGE_MULTS[i]
                    pages += counts[i]
                }
                if (!smallestOk || pages == 0) continue
                val size = base.toLong() * units
                if (size > maxSize || size > Int.MAX_VALUE) continue
                var flags = shift
                val sizes = mutableListOf<Int>()
                for (i in PAGE_MULTS.indices) {
                    flags = flags or (counts[i] shl PAGE_FLAG_SHIFTS[i])
                    repeat(counts[i]) { sizes.add(base * PAGE_MULTS[i]) }
                }
                if (Rsc7.sizeFromFlags(flags) != size) continue
                if (!seen.add(flags)) continue
                layouts.add(PageLayout(size.toInt(), flags, sizes))
            }
        }
        return layouts
    }

    // v0.7.53: hasil pemangkasan skeleton ped utuh, untuk
    // verifikasi hasil akhir konversi.
    private class SkeletonPrune(
        val skeletonOffsets: List<Int>,
        val oldBones: Int,
        val newBones: Int,
        val newBuckets: Int,
        val keptNames: List<String>
    )

    /**
     * Pangkas tulang skeleton tanpa bobot vertex bila jumlah
     * tulang/bucket hash melewati 127 (stripper_02: 128/191,
     * asli Android 104/107). Mengubah [sys] di tempat sebelum
     * perencanaan geometry: palet bone, index blend, field
     * model, data tulang, matriks, induk, pasangan, dan tabel
     * hash nama di-remap; ekor alokasi lama dinolkan. Null
     * bila tidak ada skeleton yang melewati batas. Struktur
     * yang tidak terbukti dikenal ditolak jelas, bukan
     * dipasang apa adanya.
     */
    private fun pruneOversizedSkeleton(
        sys: ByteArray,
        parsed: Parsed
    ): SkeletonPrune? {
        val r = BinReader(sys)
        val w = BinWriter(sys)
        fun bad(): Nothing = reject(
            "Struktur skeleton ped .ydd bertulang besar tidak " +
                "dikenal, konversi ditolak.",
            "Unknown large-skeleton ped .ydd structure, " +
                "conversion refused."
        )
        val skeletonOffsets = parsed.drawableOffsets.mapNotNull {
            optSysPtr(r, it + 0x18, sys.size)
        }.distinct()
        val candidates = skeletonOffsets.filter { sk ->
            sk + 0x70 <= sys.size &&
                r.u64(sk) == 0x1200585fL &&
                (r.u8(sk + 0x1a) > 127 || r.u16(sk + 0x18) > 127)
        }
        if (candidates.isEmpty()) return null
        val bones = r.u8(candidates[0] + 0x1a)
        if (bones !in 1..255 ||
            candidates.any { r.u8(it + 0x1a) != bones }
        ) bad()

        // ---- Geometry: palet + tulang berbobot ----
        class GeomInfo(
            val offset: Int,
            val stride: Int,
            val vertexCount: Int,
            val palette: List<Int>,
            val paletteOff: Int,
            val vertexDataOff: Int
        )
        val geomOffsets = parsed.models
            .flatMap { it.geometryOffsets }.distinct()
        val geoms = geomOffsets.map { go ->
            if (go + 0xa0 > sys.size ||
                r.u64(go) != PC_GEOMETRY_VTABLE
            ) bad()
            val stride = r.u16(go + 0x70)
            val boneCount = r.u16(go + 0x72)
            val vertexCount = r.u16(go + 0x60)
            val paletteOff = optSysPtr(r, go + 0x68, sys.size) ?: -1
            val vbOff = optSysPtr(r, go + 0x18, sys.size) ?: -1
            if (stride !in intArrayOf(64, 72) ||
                boneCount !in 0..256 || vertexCount < 1 ||
                paletteOff < 0 ||
                paletteOff + boneCount * 2 > sys.size ||
                vbOff < 0 || vbOff + 0x80 > sys.size ||
                r.u64(vbOff) != PC_VERTEX_BUFFER_VTABLE
            ) bad()
            val vDataPtr = r.u64(vbOff + 0x20)
            val vDataOff = (vDataPtr - Rsc7.SYSTEM_BASE).toInt()
            if (vDataPtr < Rsc7.SYSTEM_BASE || vDataOff < 0 ||
                vDataOff + vertexCount.toLong() * stride > sys.size
            ) bad()
            val palette = (0 until boneCount).map {
                r.u16(paletteOff + it * 2)
            }
            if (palette.any { it >= bones }) bad()
            GeomInfo(go, stride, vertexCount, palette, paletteOff, vDataOff)
        }
        val weighted = sortedSetOf(0)
        for (geom in geoms) {
            for (v in 0 until geom.vertexCount) {
                val off = geom.vertexDataOff + v * geom.stride
                for (s in 0 until 4) {
                    val weight = sys[off + 12 + s].toInt() and 0xFF
                    val idx = sys[off + 16 + s].toInt() and 0xFF
                    if (weight > 0) {
                        if (idx >= geom.palette.size) bad()
                        weighted.add(geom.palette[idx])
                    }
                }
            }
        }
        val kept = weighted.toList()
        if (kept.size > 127) {
            reject(
                "Tulang ped .ydd yang terpakai saja ${kept.size} " +
                    "(melewati 127), konversi ditolak.",
                "Used ped .ydd bones alone exceed 127 " +
                    "(${kept.size}), conversion refused."
            )
        }
        val remap = IntArray(bones) { -1 }
        kept.forEachIndexed { newIdx, oldIdx -> remap[oldIdx] = newIdx }
        val newBuckets = intArrayOf(
            2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37, 41, 43,
            47, 53, 59, 61, 67, 71, 73, 79, 83, 89, 97, 101, 103,
            107, 109, 113, 127
        ).firstOrNull { it > kept.size } ?: 127

        // ---- Snapshot skeleton sebelum diubah ----
        class SkelInfo(
            val offset: Int,
            val buckets: Int,
            val hashOff: Int,
            val boneArrOff: Int,
            val matOffs: List<Int>,
            val parentOff: Int,
            val pairsOff: Int,
            val names: List<String>,
            val parents: List<Int>,
            val pairs: List<Pair<Int, Int>>,
            val entryOf: IntArray,
            val hash16: IntArray
        )
        val skels = candidates.map { sk ->
            val buckets = r.u16(sk + 0x18)
            val hashOff = optSysPtr(r, sk + 0x10, sys.size) ?: -1
            val boneArrOff = optSysPtr(r, sk + 0x20, sys.size) ?: -1
            val mat1Off = optSysPtr(r, sk + 0x28, sys.size) ?: -1
            val mat2Off = optSysPtr(r, sk + 0x30, sys.size) ?: -1
            val parentOff = optSysPtr(r, sk + 0x38, sys.size) ?: -1
            val pairsOff = optSysPtr(r, sk + 0x40, sys.size) ?: -1
            val pairField = r.u16(sk + 0x60)
            if (buckets !in 1..512 || hashOff < 0 ||
                hashOff + buckets * 8 > sys.size ||
                boneArrOff < 0 ||
                boneArrOff + bones * 0x50 > sys.size ||
                mat1Off < 0 || mat1Off + bones * 64 > sys.size ||
                mat2Off < 0 || mat2Off + bones * 64 > sys.size ||
                parentOff < 0 || parentOff + bones * 2 > sys.size ||
                pairsOff < 0 || pairField % 2 != 0 ||
                pairsOff + pairField * 2 > sys.size
            ) bad()
            val parents = (0 until bones).map {
                r.u16(parentOff + it * 2)
            }
            if (parents.any { it != 0xFFFF && it >= bones }) bad()
            val names = (0 until bones).map { b ->
                val rec = boneArrOff + b * 0x50
                // Record tulang: +0x30 saudara berikutnya,
                // +0x32 induk, +0x38 pointer nama, +0x42
                // indeks sendiri, +0x44 indeks<<16|hash nama.
                if (r.u16(rec + 0x32) != parents[b] ||
                    r.u16(rec + 0x42) != b ||
                    (r.u32(rec + 0x44) ushr 16) != b
                ) bad()
                val nameOff = optSysPtr(r, rec + 0x38, sys.size)
                    ?: bad()
                try {
                    r.cString(nameOff, sys.size)
                } catch (_: Throwable) {
                    bad()
                }
            }
            val pairs = (0 until pairField / 2).map { p ->
                val a = r.u16(pairsOff + p * 4)
                val b = r.u16(pairsOff + p * 4 + 2)
                if (a >= bones || b >= bones) bad()
                a to b
            }
            val entryOf = IntArray(bones) { -1 }
            val hash16 = IntArray(bones) { -1 }
            val seenEntries = HashSet<Int>()
            for (bucket in 0 until buckets) {
                var entry = optSysPtr(r, hashOff + bucket * 8, sys.size)
                while (entry != null) {
                    if (entry + 16 > sys.size ||
                        !seenEntries.add(entry)
                    ) bad()
                    val hash = r.u32(entry)
                    val idx = r.u16(entry + 4)
                    if (hash !in 0..0xFFFF || idx >= bones ||
                        entryOf[idx] >= 0 ||
                        hash % buckets != bucket ||
                        hash != (r.u32(
                            boneArrOff + idx * 0x50 + 0x44
                        ) and 0xFFFF)
                    ) bad()
                    entryOf[idx] = entry
                    hash16[idx] = hash
                    entry = optSysPtr(r, entry + 8, sys.size)
                }
            }
            if (entryOf.any { it < 0 }) bad()
            SkelInfo(
                sk, buckets, hashOff, boneArrOff,
                listOf(mat1Off, mat2Off), parentOff, pairsOff,
                names, parents, pairs, entryOf, hash16
            )
        }

        // ---- Geometry: palet, blend, field model ----
        val paletteDone = HashMap<Int, List<Int>>()
        val vertexDone = HashMap<Int, List<Int>>()
        val newPaletteSize = HashMap<Int, Int>()
        for (geom in geoms) {
            val newPalette = geom.palette
                .filter { remap[it] >= 0 }
                .map { remap[it] }
            newPaletteSize[geom.offset] = newPalette.size
            val mapping = geom.palette.map { oldBone ->
                if (remap[oldBone] < 0) -1
                else newPalette.indexOf(remap[oldBone])
            }
            val prevMapping = vertexDone[geom.vertexDataOff]
            if (prevMapping == null) {
                vertexDone[geom.vertexDataOff] = mapping
                for (v in 0 until geom.vertexCount) {
                    val off = geom.vertexDataOff + v * geom.stride
                    for (s in 0 until 4) {
                        val weight =
                            sys[off + 12 + s].toInt() and 0xFF
                        val idx =
                            sys[off + 16 + s].toInt() and 0xFF
                        when {
                            idx >= mapping.size -> {
                                if (weight > 0) bad()
                                sys[off + 16 + s] = 0
                            }
                            mapping[idx] < 0 -> {
                                if (weight > 0) bad()
                                sys[off + 16 + s] = 0
                            }
                            else -> sys[off + 16 + s] =
                                mapping[idx].toByte()
                        }
                    }
                }
            } else if (prevMapping != mapping) {
                bad()
            }
            val prevPalette = paletteDone[geom.paletteOff]
            if (prevPalette == null) {
                paletteDone[geom.paletteOff] = newPalette
                newPalette.forEachIndexed { i, boneId ->
                    w.u16(geom.paletteOff + i * 2, boneId)
                }
                sys.fill(
                    0,
                    geom.paletteOff + newPalette.size * 2,
                    geom.paletteOff + geom.palette.size * 2
                )
            } else if (prevPalette != newPalette) {
                bad()
            }
            w.u16(geom.offset + 0x72, newPalette.size)
        }
        for (model in parsed.models) {
            val oldMax = model.geometryOffsets.maxOfOrNull { go ->
                geoms.first { it.offset == go }.palette.size
            } ?: continue
            val newMax = model.geometryOffsets.maxOfOrNull { go ->
                newPaletteSize.getValue(go)
            } ?: continue
            if (r.u32(model.offset + 0x28) == 256 + oldMax) {
                w.u32(model.offset + 0x28, 256 + newMax)
            }
        }

        // ---- Skeleton: padatkan semua array di tempat ----
        for (skel in skels) {
            fun nearestKeptAncestor(oldIdx: Int): Int {
                var parent = skel.parents[oldIdx]
                var guard = 0
                while (parent != 0xFFFF && remap[parent] < 0) {
                    parent = skel.parents[parent]
                    if (++guard > bones) bad()
                }
                return if (parent == 0xFFFF) 0xFFFF
                else remap[parent]
            }
            val newParents = kept.map { nearestKeptAncestor(it) }
            val siblings = kept.indices.groupBy { newParents[it] }
            val nextSibling = IntArray(kept.size) { 0xFFFF }
            for (group in siblings.values) {
                for (i in 0 until group.size - 1) {
                    nextSibling[group[i]] = group[i + 1]
                }
            }
            val oldRecords = (0 until bones).map { b ->
                sys.copyOfRange(
                    skel.boneArrOff + b * 0x50,
                    skel.boneArrOff + (b + 1) * 0x50
                )
            }
            kept.forEachIndexed { newIdx, oldIdx ->
                val record = oldRecords[oldIdx]
                val rw = BinWriter(record)
                rw.u16(0x30, nextSibling[newIdx])
                rw.u16(0x32, newParents[newIdx])
                rw.u16(0x42, newIdx)
                rw.u32(
                    0x44,
                    (newIdx shl 16) or skel.hash16[oldIdx]
                )
                record.copyInto(
                    sys, skel.boneArrOff + newIdx * 0x50
                )
            }
            sys.fill(
                0,
                skel.boneArrOff + kept.size * 0x50,
                skel.boneArrOff + bones * 0x50
            )
            for (matOff in skel.matOffs) {
                val oldMats = (0 until bones).map { b ->
                    sys.copyOfRange(
                        matOff + b * 64, matOff + (b + 1) * 64
                    )
                }
                kept.forEachIndexed { newIdx, oldIdx ->
                    oldMats[oldIdx].copyInto(
                        sys, matOff + newIdx * 64
                    )
                }
                sys.fill(
                    0, matOff + kept.size * 64, matOff + bones * 64
                )
            }
            newParents.forEachIndexed { i, parent ->
                w.u16(skel.parentOff + i * 2, parent)
            }
            sys.fill(
                0,
                skel.parentOff + kept.size * 2,
                skel.parentOff + bones * 2
            )
            val newPairs = skel.pairs.mapNotNull { (a, b) ->
                if (remap[a] < 0) null
                else {
                    val newB = if (remap[b] >= 0) remap[b]
                    else newParents[remap[a]]
                    if (newB == 0xFFFF) null
                    else remap[a] to newB
                }
            }
            newPairs.forEachIndexed { i, (a, b) ->
                w.u16(skel.pairsOff + i * 4, a)
                w.u16(skel.pairsOff + i * 4 + 2, b)
            }
            sys.fill(
                0,
                skel.pairsOff + newPairs.size * 4,
                skel.pairsOff + skel.pairs.size * 4
            )
            w.u16(skel.offset + 0x60, newPairs.size * 2)
            // Tabel hash nama: bucket baru <=127, rantai
            // dibangun ulang dari hash16 tulang terpakai.
            sys.fill(
                0, skel.hashOff,
                skel.hashOff + skel.buckets * 8
            )
            val heads = IntArray(newBuckets) { -1 }
            val tails = IntArray(newBuckets) { -1 }
            kept.forEachIndexed { newIdx, oldIdx ->
                val entry = skel.entryOf[oldIdx]
                w.u16(entry + 4, newIdx)
                w.u64(entry + 8, 0L)
                val bucket = skel.hash16[oldIdx] % newBuckets
                if (heads[bucket] < 0) {
                    heads[bucket] = entry
                } else {
                    w.u64(
                        tails[bucket] + 8,
                        Rsc7.SYSTEM_BASE + entry
                    )
                }
                tails[bucket] = entry
            }
            heads.forEachIndexed { bucket, entry ->
                if (entry >= 0) {
                    w.u64(
                        skel.hashOff + bucket * 8,
                        Rsc7.SYSTEM_BASE + entry
                    )
                }
            }
            for (oldIdx in 0 until bones) {
                if (remap[oldIdx] < 0) {
                    val entry = skel.entryOf[oldIdx]
                    sys.fill(0, entry, entry + 16)
                }
            }
            w.u16(skel.offset + 0x18, newBuckets)
            w.u8(skel.offset + 0x1a, kept.size)

            // Verifikasi otomatis: nama, induk, pasangan,
            // dan tabel hash tulang terpakai tidak berubah
            // selain penomoran ulang.
            val checkNames = kept.indices.map { newIdx ->
                val rec = skel.boneArrOff + newIdx * 0x50
                val nameOff = optSysPtr(r, rec + 0x38, sys.size)
                    ?: bad()
                try {
                    r.cString(nameOff, sys.size)
                } catch (_: Throwable) {
                    bad()
                }
            }
            if (checkNames != kept.map { skel.names[it] }) bad()
            if ((0 until kept.size).map {
                    r.u16(skel.parentOff + it * 2)
                } != newParents
            ) bad()
            if ((0 until newPairs.size).map { p ->
                    r.u16(skel.pairsOff + p * 4) to
                        r.u16(skel.pairsOff + p * 4 + 2)
                } != newPairs
            ) bad()
            var hashCount = 0
            val hashIndices = sortedSetOf<Int>()
            for (bucket in 0 until newBuckets) {
                var entry = optSysPtr(
                    r, skel.hashOff + bucket * 8, sys.size
                )
                var guard = 0
                while (entry != null) {
                    if (++guard > kept.size) bad()
                    val hash = r.u32(entry)
                    if (hash % newBuckets != bucket) bad()
                    hashIndices.add(r.u16(entry + 4))
                    hashCount++
                    entry = optSysPtr(r, entry + 8, sys.size)
                }
            }
            if (hashCount != kept.size ||
                hashIndices != kept.indices.toSet()
            ) bad()
        }
        return SkeletonPrune(
            candidates, bones, kept.size, newBuckets,
            kept.map { skels[0].names[it] }
        )
    }

    /**
     * v0.9.7: padatkan palet bone geometry pakaian
     * stride-72 yang paletnya melewati 64 entri tetapi
     * tulang berbobotnya tidak lebih dari 64 (hoodie
     * ghost: palet 83, berbobot 21, indeks lengan kanan
     * 64/65 melewati batas aman 64 matriks palet
     * skinning Android, garis hitam tipis berkedip
     * sejak v0.9.4; pemangkasan skeleton v0.9.5 dan
     * normalisasi matriks v0.9.6 tidak menyembuhkannya).
     * Hanya palet geometry dan index blend vertex yang
     * diubah di tempat sebelum perencanaan geometry:
     * palet baru berisi bone id berbobot urut menaik,
     * index blend di-remap, field boneCount geometry
     * dan field model 256+palet mengikuti. Skeleton,
     * matriks, tabel hash, pasangan tulang, posisi,
     * bobot, normal, dan UV tidak disentuh, jadi
     * skinning efektif tiap vertex identik. Gerbang
     * sempit: satu drawable berskeleton, declaration
     * stride-72 dikenal persis, posisi finite, jumlah
     * bobot wajar, index berbobot sah. Geometry yang
     * data vertex/paletnya dipakai bersama geometry
     * lain dengan pemetaan berbeda dilewati (jalur
     * lama tetap berlaku), bukan ditolak. Mengembalikan
     * jumlah geometry yang dipadatkan.
     */
    private fun compactOversizedPalette(
        sys: ByteArray,
        parsed: Parsed
    ): Int {
        if (parsed.drawableCount != 1) return 0
        val r = BinReader(sys)
        val w = BinWriter(sys)
        fun ptr(off: Int): Int? = try {
            optSysPtr(r, off, sys.size)
        } catch (_: Throwable) {
            null
        }
        val drawable = parsed.drawableOffsets.firstOrNull()
            ?: return 0
        if (drawable + 0x20 > sys.size ||
            ptr(drawable + 0x18) == null
        ) return 0
        class GeomInfo(
            val offset: Int,
            val vertexCount: Int,
            val palette: List<Int>,
            val paletteOff: Int,
            val vertexDataOff: Int,
            val newPalette: List<Int>,
            val mapping: List<Int>
        )
        val geomOffsets = parsed.models
            .flatMap { it.geometryOffsets }.distinct()
        // Rentang data vertex/palet semua geometry untuk
        // cek pemakaian bersama; yang tidak terbaca
        // diabaikan di sini (jalur lama yang menolaknya).
        class RangeInfo(
            val offset: Int,
            val vertexStart: Int,
            val vertexEnd: Int,
            val paletteStart: Int,
            val paletteEnd: Int
        )
        val ranges = geomOffsets.mapNotNull { go ->
            if (go + 0xa0 > sys.size) return@mapNotNull null
            val stride = r.u16(go + 0x70)
            val boneCount = r.u16(go + 0x72)
            val vertexCount = r.u16(go + 0x60)
            val paletteOff = ptr(go + 0x68) ?: -1
            val vbOff = ptr(go + 0x18) ?: -1
            if (stride !in 1..256 || vertexCount < 1 ||
                vbOff < 0 || vbOff + 0x80 > sys.size
            ) return@mapNotNull null
            val vDataPtr = r.u64(vbOff + 0x20)
            val vDataOff = (vDataPtr - Rsc7.SYSTEM_BASE).toInt()
            if (vDataPtr < Rsc7.SYSTEM_BASE || vDataOff < 0 ||
                vDataOff + vertexCount.toLong() * stride > sys.size
            ) return@mapNotNull null
            RangeInfo(
                go, vDataOff, vDataOff + vertexCount * stride,
                paletteOff,
                if (paletteOff >= 0) {
                    paletteOff + boneCount * 2
                } else {
                    -1
                }
            )
        }
        val candidates = mutableListOf<GeomInfo>()
        for (go in geomOffsets) {
            if (go + 0xa0 > sys.size ||
                r.u64(go) != PC_GEOMETRY_VTABLE
            ) continue
            val stride = r.u16(go + 0x70)
            val boneCount = r.u16(go + 0x72)
            val vertexCount = r.u16(go + 0x60)
            if (stride != 72 || boneCount !in 65..256 ||
                vertexCount < 1
            ) continue
            val paletteOff = ptr(go + 0x68) ?: continue
            val vbOff = ptr(go + 0x18) ?: continue
            if (paletteOff + boneCount * 2 > sys.size ||
                vbOff + 0x80 > sys.size ||
                r.u64(vbOff) != PC_VERTEX_BUFFER_VTABLE
            ) continue
            val declOff = ptr(vbOff + 0x30) ?: continue
            if (declOff + KNOWN_DECLARATION.size > sys.size ||
                !KNOWN_DECLARATION.indices.all {
                    sys[declOff + it] == KNOWN_DECLARATION[it]
                }
            ) continue
            val vDataPtr = r.u64(vbOff + 0x20)
            val vDataOff = (vDataPtr - Rsc7.SYSTEM_BASE).toInt()
            if (vDataPtr < Rsc7.SYSTEM_BASE || vDataOff < 0 ||
                vDataOff + vertexCount.toLong() * stride > sys.size
            ) continue
            val palette = (0 until boneCount).map {
                r.u16(paletteOff + it * 2)
            }
            if (palette.any { it > 255 }) continue
            val weighted = sortedSetOf<Int>()
            var valid = true
            for (v in 0 until vertexCount) {
                val off = vDataOff + v * stride
                var sum = 0
                for (s in 0 until 4) {
                    val weight = sys[off + 12 + s].toInt() and 0xFF
                    val idx = sys[off + 16 + s].toInt() and 0xFF
                    sum += weight
                    if (weight > 0) {
                        if (idx >= boneCount) {
                            valid = false
                            break
                        }
                        weighted.add(palette[idx])
                    }
                }
                if (!valid || sum !in 240..270 ||
                    (0 until 3).any {
                        !f32(r, off + it * 4).isFinite()
                    }
                ) {
                    valid = false
                    break
                }
            }
            if (!valid || weighted.size !in 1..64) continue
            val newPalette = weighted.toList()
            val mapping = palette.map { newPalette.indexOf(it) }
            candidates.add(
                GeomInfo(
                    go, vertexCount, palette, paletteOff,
                    vDataOff, newPalette, mapping
                )
            )
        }
        if (candidates.isEmpty()) return 0
        // Konflik pemakaian bersama: data vertex atau
        // palet yang tumpang tindih geometry lain tanpa
        // pemetaan identik tidak boleh diubah sepihak.
        val conflicted = HashSet<Int>()
        for (cand in candidates) {
            val vStart = cand.vertexDataOff
            val vEnd = vStart + cand.vertexCount * 72
            val pStart = cand.paletteOff
            val pEnd = pStart + cand.palette.size * 2
            for (other in ranges) {
                if (other.offset == cand.offset) continue
                val otherCand = candidates.firstOrNull {
                    it.offset == other.offset
                }
                val sameVertex = other.vertexStart == vStart &&
                    other.vertexEnd == vEnd &&
                    otherCand != null &&
                    otherCand.mapping == cand.mapping
                val samePalette = other.paletteStart == pStart &&
                    other.paletteEnd == pEnd &&
                    otherCand != null &&
                    otherCand.newPalette == cand.newPalette
                val vertexOverlap = other.vertexStart < vEnd &&
                    vStart < other.vertexEnd
                val paletteOverlap = other.paletteStart >= 0 &&
                    other.paletteStart < pEnd &&
                    pStart < other.paletteEnd
                if ((vertexOverlap && !sameVertex) ||
                    (paletteOverlap && !samePalette)
                ) {
                    conflicted.add(cand.offset)
                    if (otherCand != null) {
                        conflicted.add(otherCand.offset)
                    }
                }
            }
        }
        val accepted = candidates.filter {
            it.offset !in conflicted
        }
        if (accepted.isEmpty()) return 0
        // Field model 256+palet: nilai lama/baru per model
        // dihitung sebelum palet diubah.
        val oldBoneCount = HashMap<Int, Int>()
        val newBoneCount = HashMap<Int, Int>()
        for (go in geomOffsets) {
            if (go + 0x74 <= sys.size) {
                oldBoneCount[go] = r.u16(go + 0x72)
                newBoneCount[go] = r.u16(go + 0x72)
            }
        }
        for (cand in accepted) {
            newBoneCount[cand.offset] = cand.newPalette.size
        }
        val vertexDone = HashSet<Int>()
        val paletteDone = HashSet<Int>()
        for (cand in accepted) {
            if (vertexDone.add(cand.vertexDataOff)) {
                for (v in 0 until cand.vertexCount) {
                    val off = cand.vertexDataOff + v * 72
                    for (s in 0 until 4) {
                        val weight =
                            sys[off + 12 + s].toInt() and 0xFF
                        val idx =
                            sys[off + 16 + s].toInt() and 0xFF
                        sys[off + 16 + s] = if (weight > 0) {
                            cand.mapping[idx].toByte()
                        } else {
                            0
                        }
                    }
                }
            }
            if (paletteDone.add(cand.paletteOff)) {
                cand.newPalette.forEachIndexed { i, boneId ->
                    w.u16(cand.paletteOff + i * 2, boneId)
                }
                sys.fill(
                    0,
                    cand.paletteOff + cand.newPalette.size * 2,
                    cand.paletteOff + cand.palette.size * 2
                )
            }
            w.u16(cand.offset + 0x72, cand.newPalette.size)
        }
        for (model in parsed.models) {
            val oldMax = model.geometryOffsets
                .mapNotNull { oldBoneCount[it] }.maxOrNull()
                ?: continue
            val newMax = model.geometryOffsets
                .mapNotNull { newBoneCount[it] }.maxOrNull()
                ?: continue
            if (newMax != oldMax &&
                model.offset + 0x2c <= sys.size &&
                r.u32(model.offset + 0x28) == 256 + oldMax
            ) {
                w.u32(model.offset + 0x28, 256 + newMax)
            }
        }
        return accepted.size
    }

    /**
     * Konversi .ydd PC ke Android. Null bila sudah Android.
     * IllegalArgumentException dwibahasa bila struktur tidak aman.
     * [originalBytes] file Android asli tujuan bila tersedia.
     */
    fun convertIfNeeded(
        incomingBytes: ByteArray,
        originalBytes: ByteArray?
    ): ByteArray? {
        val parsed = try {
            parse(incomingBytes)
        } catch (e: Throwable) {
            throw IllegalArgumentException(
                "File .ydd masuk tidak dapat dibaca untuk konversi " +
                    "PC→Android: ${e.message} / Incoming .ydd could not " +
                    "be read for PC→Android conversion."
            )
        }
        if (!parsed.isPc) return null
        // v0.7.54: ped utuh terdeteksi kuat dipasang apa
        // adanya (null = tidak dikonversi), terbukti jalan
        // di perangkat; hasil konversi ped utuh crash.
        if (isFullPed(incomingBytes, originalBytes)) return null
        // v0.7.84: prop PC native pola Shark dipasang apa
        // adanya (null = tidak dikonversi), terbukti
        // tampil tanpa konversi di perangkat Yudha.
        if (isNativePcPropAsIs(incomingBytes, originalBytes)) {
            return null
        }
        val parts = parsed.parts
        val sys = parts.system
        val r = BinReader(sys)
        val template = templateOf(originalBytes, parsed.drawableCount)
        val vtableMap = template?.vtables ?: VTABLE_MAP
        // v0.7.66: prop satu drawable/satu model tanpa
        // skeleton (helm Nexx) yang nama model di dalam
        // file-nya beda dari file asli (p_headahh_000 vs
        // p_head_017.#dd) diganti nama + hash dictionary
        // mengikuti file asli. Pakaian/rambut punya
        // skeleton, tidak disentuh.
        val propRenameName: String? = try { run {
            val tName = template?.drawableName
            if (template == null || tName.isNullOrEmpty() ||
                parsed.drawableCount != 1 ||
                template.parsed.drawableCount != 1 ||
                parsed.models.size != 1 ||
                template.parsed.models.size != 1
            ) return@run null
            val pcDrawable = parsed.drawableOffsets.first()
            val tDrawable = template.parsed.drawableOffsets.first()
            val tSys = template.parsed.parts.system
            val tReader = BinReader(tSys)
            if (optSysPtr(r, pcDrawable + 0x18, sys.size) != null ||
                optSysPtr(tReader, tDrawable + 0x18, tSys.size) != null
            ) return@run null
            val pcNameOff = optSysPtr(r, pcDrawable + 0xa8, sys.size)
                ?: return@run null
            val pcName = try {
                r.cString(pcNameOff, sys.size)
            } catch (_: Throwable) { return@run null }
            if (pcName.isEmpty() || pcName == tName) return@run null
            // Hash dictionary kedua file wajib satu entri
            // dan hash template wajib JOAAT nama template
            // (tanpa akhiran .#dd), agar pasangan nama/hash
            // hasil konsisten seperti file asli.
            val pcHashOff = optSysPtr(r, 0x20, sys.size)
                ?: return@run null
            val tHashOff = optSysPtr(tReader, 0x20, tSys.size)
                ?: return@run null
            if (r.u16(0x28) != 1 || tReader.u16(0x28) != 1 ||
                pcHashOff + 4 > sys.size ||
                tHashOff + 4 > tSys.size
            ) return@run null
            val baseName = tName.removeSuffix(".#dd")
            if (tReader.u32(tHashOff) != joaatHash(baseName) ||
                r.u32(pcHashOff) == tReader.u32(tHashOff)
            ) return@run null
            tName
        } } catch (_: Throwable) { null }
        val propRenameHash: Int? = if (propRenameName == null) {
            null
        } else {
            joaatHash(propRenameName.removeSuffix(".#dd"))
        }
        var propNameBlockOff = -1
        // v0.7.69: pasangan bahan prop dua geometry/dua
        // shader (helm Nexx). Shader-index PC adalah array
        // u16 per geometry di alokasi terpisah ([0,1]);
        // blok model hasil sebelumnya selalu menolkannya,
        // jadi geometry kedua ikut bahan pertama. Gerbang
        // sempit: satu drawable, satu model, tanpa
        // skeleton (pakaian/rambut punya skeleton dan
        // terbukti jalan, tidak disentuh), tepat dua
        // geometry dan dua shader, index sah dan tidak
        // semuanya nol. Alokasi inline model+0x30 layout
        // Android slotnya 8 byte, tetapi file PC native
        // (helm Shark) menulis index rapat u16 di inline
        // yang sama ([0,1] lalu nol); inline hanya dibaca
        // rapat bila empat byte sesudahnya nol dan index
        // kedua tidak nol, agar layout Android tidak
        // salah tafsir.
        val propShaderIndices: List<Int>? = try { run {
            if (parsed.drawableCount != 1 ||
                parsed.models.size != 1
            ) return@run null
            val drawable = parsed.drawableOffsets.first()
            if (optSysPtr(r, drawable + 0x18, sys.size) != null) {
                return@run null
            }
            val model = parsed.models.first()
            if (model.geometryOffsets.size != 2 ||
                parsed.shaders.size != 2 ||
                parsed.shaders.any { it.drawableIndex != 0 } ||
                model.shaderIndexOffset < 0 ||
                model.shaderIndexOffset + 4 > sys.size
            ) return@run null
            val indices = listOf(
                r.u16(model.shaderIndexOffset),
                r.u16(model.shaderIndexOffset + 2)
            )
            if (indices.any { it !in 0 until parsed.shaders.size } ||
                indices.all { it == 0 }
            ) return@run null
            if (model.shaderIndexOffset == model.offset + 0x30 &&
                (indices[1] == 0 ||
                    model.shaderIndexOffset + 8 > sys.size ||
                    r.u32(model.shaderIndexOffset + 4) != 0)
            ) return@run null
            indices
        } } catch (_: Throwable) { null }
        // v0.7.53: ped utuh bertulang/bucket >127 dipangkas
        // tulang tanpa bobotnya dulu (basis layout v0.7.50,
        // tanpa relokasi skeleton v0.7.51/v0.7.52).
        val skeletonPrune = if (
            template != null && template.shaders.isEmpty() &&
            parsed.drawableCount > 1
        ) {
            pruneOversizedSkeleton(sys, parsed)
        } else null
        // v0.9.7: palet geometry pakaian stride-72 yang
        // melewati 64 entri dipadatkan ke tulang
        // berbobotnya saja (hoodie ghost 83 -> 21),
        // skeleton/matriks tidak disentuh.
        compactOversizedPalette(sys, parsed)

        // ---- Rencana geometry: validasi, blend, pecah besar ----
        val vertexBuffers = mutableListOf<Int>()
        val shaderGroups = mutableListOf<Int>()
        var o = 0
        while (o + 8 <= sys.size) {
            when (r.u64(o)) {
                PC_VERTEX_BUFFER_VTABLE -> vertexBuffers.add(o)
                PC_SHADER_GROUP_VTABLE -> shaderGroups.add(o)
            }
            o += 8
        }
        val geomPlans = LinkedHashMap<Int, GeomPlan>()
        // Ada geometry besar yang akan dipecah? Bila ya, hasil
        // wajib page <= 256 KiB, jadi geometry kecil yang data
        // vertex/index-nya melintasi batas grid 256 KiB juga
        // harus ikut dipecah/dipindah (lowr_020 jeans: geometry
        // kedua 3.248 vertex datanya melintasi batas, repack
        // page gagal dan hasil ditolak verifikasi).
        val anyLargeGeometry = parsed.models.any { model ->
            model.geometryOffsets.any { go ->
                go + 0xa0 <= sys.size &&
                    (r.u16(go + 0x60) > MAX_CHUNK_VERTICES ||
                        (r.u32(go + 0x58).toLong() and 0xFFFFFFFFL) >
                        MAX_CHUNK_INDICES)
            }
        }
        fun planGeometry(geomOff: Int): GeomPlan {
            geomPlans[geomOff]?.let { return it }
            if (geomOff + 0xa0 > sys.size ||
                r.u64(geomOff) != PC_GEOMETRY_VTABLE
            ) {
                reject(
                    "Struktur geometry .ydd tidak dikenal, konversi ditolak.",
                    "Unknown .ydd geometry structure, conversion refused."
                )
            }
            // v0.7.39: laporan uppr_007_r.ydd (model raced,
            // lengan + tangan) ditolak batas lama 1..64. Palet
            // bone pakaian PC bisa lebih dari 64 (mis. 128),
            // dan geometry kaku bisa 0 bone tanpa pointer.
            // Index blend vertex hanya 1 byte, jadi batas aman
            // 256; pointer dan tiap bone id tetap diperiksa.
            val boneCount = r.u16(geomOff + 0x72)
            var boneIdsOff = optSysPtr(r, geomOff + 0x68, sys.size) ?: -1
            if (boneCount == 0 && boneIdsOff < 0) {
                // Geometry kaku: tidak ada daftar bone id.
                // Arahkan ke posisi inline kosong sesudah struct
                // agar penyalinan 0 byte dan guard tetap valid.
                boneIdsOff = geomOff + 0xa0
            }
            if (boneCount !in 0..256 || boneIdsOff < 0 ||
                boneIdsOff + boneCount * 2 > sys.size
            ) {
                reject(
                    "Jumlah bone geometry .ydd tidak masuk akal " +
                        "($boneCount), konversi ditolak.",
                    "Implausible .ydd geometry bone count " +
                        "($boneCount), conversion refused."
                )
            }
            for (b in 0 until boneCount) {
                if (r.u16(boneIdsOff + b * 2) > 255) {
                    reject(
                        "Bone id geometry .ydd tidak masuk akal, konversi ditolak.",
                        "Implausible .ydd geometry bone id, conversion refused."
                    )
                }
            }
            val vbOff = optSysPtr(r, geomOff + 0x18, sys.size) ?: -1
            val ibOff = optSysPtr(r, geomOff + 0x38, sys.size) ?: -1
            if (vbOff < 0 || vbOff + 0x80 > sys.size ||
                r.u64(vbOff) != PC_VERTEX_BUFFER_VTABLE ||
                ibOff < 0 || ibOff + 0x60 > sys.size ||
                r.u64(ibOff) != PC_INDEX_BUFFER_VTABLE
            ) {
                reject(
                    "Struktur vertex/index buffer .ydd tidak dikenal, konversi ditolak.",
                    "Unknown .ydd vertex/index buffer structure, conversion refused."
                )
            }
            val stride = r.u16(geomOff + 0x70)
            val vertexCount = r.u16(geomOff + 0x60)
            val indexCountL = r.u32(geomOff + 0x58).toLong() and 0xFFFFFFFFL
            val triCountL = r.u32(geomOff + 0x5c).toLong() and 0xFFFFFFFFL
            if (stride !in 1..256 || r.u64(vbOff + 0x08) != stride.toLong() ||
                vertexCount < 1 || r.u64(vbOff + 0x18) != vertexCount.toLong() ||
                indexCountL < 3 || indexCountL % 3L != 0L ||
                (triCountL != 0L && indexCountL != triCountL * 3) ||
                r.u64(ibOff + 0x08) != indexCountL
            ) {
                reject(
                    "Jumlah vertex/index geometry .ydd tidak konsisten, konversi ditolak.",
                    "Inconsistent .ydd geometry vertex/index counts, conversion refused."
                )
            }
            val indexCount = indexCountL.toInt()
            val vDataPtr = r.u64(vbOff + 0x20)
            val iDataPtr = r.u64(ibOff + 0x10)
            val geomDataPtr = r.u64(geomOff + 0x78)
            // geometry+0x78: pointer data vertex, nol, atau nilai
            // kecil non-pointer (checksum mod rambut PC). Hasil
            // konversi selalu menulis pointer data yang benar.
            if (geomDataPtr >= Rsc7.SYSTEM_BASE && geomDataPtr != vDataPtr) {
                reject(
                    "Pointer data vertex geometry .ydd tidak dikenal, konversi ditolak.",
                    "Unknown .ydd geometry vertex data pointer, conversion refused."
                )
            }
            val vDataOff = (vDataPtr - Rsc7.SYSTEM_BASE).toInt()
            val iDataOff = (iDataPtr - Rsc7.SYSTEM_BASE).toInt()
            val vDataSize = vertexCount.toLong() * stride
            val iDataSize = indexCountL * 2
            if (vDataPtr < Rsc7.SYSTEM_BASE || vDataOff < 0 ||
                vDataOff + vDataSize > sys.size ||
                iDataPtr < Rsc7.SYSTEM_BASE || iDataOff < 0 ||
                iDataOff + iDataSize > sys.size
            ) {
                reject(
                    "Data vertex/index .ydd di luar system segment, konversi ditolak.",
                    ".ydd vertex/index data outside system segment, conversion refused."
                )
            }
            val declOff = optSysPtr(r, vbOff + 0x30, sys.size) ?: -1
            // Layout dikenal: stride 72 + declaration persis +
            // posisi finite + bobot blend masuk akal.
            val knownDecl = when (stride) {
                72 -> KNOWN_DECLARATION
                64 -> KNOWN_DECLARATION_64
                else -> null
            }
            var knownLayout = knownDecl != null && declOff >= 0 &&
                declOff + knownDecl.size <= sys.size &&
                knownDecl.indices.all {
                    sys[declOff + it] == knownDecl[it]
                }
            if (knownLayout) {
                var v = 0
                while (knownLayout && v < vertexCount) {
                    val off = vDataOff + v * stride
                    var sum = 0
                    for (s in 0 until 4) {
                        val w = sys[off + 12 + s].toInt() and 0xFF
                        val idx = sys[off + 16 + s].toInt() and 0xFF
                        sum += w
                        if (w > 0 && idx >= boneCount) knownLayout = false
                    }
                    if (sum !in 240..270) knownLayout = false
                    for (axis in 0 until 3) {
                        if (!f32(r, off + axis * 4).isFinite()) {
                            knownLayout = false
                        }
                    }
                    v++
                }
            }
            // v0.7.82: gerbang sempit perluasan titik prop
            // PC 52 -> 64 byte: tanpa tulang, declaration
            // persis pola Shark, posisi finite. Geometry
            // besar tetap ditolak jalur lama di bawah
            // karena layout-nya tidak dikenal untuk pecah.
            val expandProp52 = stride == 52 && boneCount == 0 &&
                declOff >= 0 &&
                declOff + PROP_DECLARATION_52.size <= sys.size &&
                PROP_DECLARATION_52.indices.all {
                    sys[declOff + it] == PROP_DECLARATION_52[it]
                } && (0 until vertexCount).all { v ->
                    val off = vDataOff + v * stride
                    (0 until 3).all { axis ->
                        f32(r, off + axis * 4).isFinite()
                    }
                }
            fun crossesGrid(off: Int, size: Long): Boolean =
                size > 0 && off / 262144 !=
                    ((off + size - 1) / 262144).toInt()
            val large = vertexCount > MAX_CHUNK_VERTICES ||
                indexCount > MAX_CHUNK_INDICES ||
                (anyLargeGeometry && knownLayout &&
                    pageSizesFromFlags(parts.systemFlags)
                        .any { it > 262144 } &&
                    (crossesGrid(vDataOff, vDataSize) ||
                        crossesGrid(iDataOff, iDataSize)))
            if (large && !knownLayout) {
                reject(
                    "Geometry .ydd besar (vertex $vertexCount, index " +
                        "$indexCount) dengan layout vertex tidak dikenal " +
                        "tidak dapat dipecah aman, konversi ditolak.",
                    "Large .ydd geometry (vertex $vertexCount, index " +
                        "$indexCount) with unknown vertex layout cannot " +
                        "be split safely, conversion refused."
                )
            }
            val indices = IntArray(indexCount) { r.u16(iDataOff + it * 2) }
            if (indices.any { it >= vertexCount }) {
                reject(
                    "Index geometry .ydd menunjuk vertex di luar jumlahnya, konversi ditolak.",
                    ".ydd geometry index points outside its vertex count, conversion refused."
                )
            }
            val chunks = mutableListOf<ChunkPlan>()
            var singleBounds: FloatArray? = null
            var highDuplication = false
            if (large) {
                // Pecah per triangle berurutan: chunk ditutup bila
                // triangle berikutnya melampaui batas vertex/index.
                // Vertex identik sesudah permutasi blend
                // dideduplikasi: mod rambut PC punya 57.393 vertex
                // tetapi hanya 11.635 unik, tanpa deduplikasi
                // chunk data tidak muat dipacking ke page system
                // <= 256 KiB pola Android aman.
                class VertexKey(val bytes: ByteArray) {
                    override fun equals(other: Any?): Boolean =
                        other is VertexKey && bytes.contentEquals(other.bytes)
                    override fun hashCode(): Int = bytes.contentHashCode()
                }
                val whiteCornerFixes = whiteCornerVertexFixes(
                    sys, vDataOff, vertexCount, stride
                )
                fun canonicalVertex(orig: Int): ByteArray {
                    val srcOff = vDataOff + orig * stride
                    val bytes = sys.copyOfRange(srcOff, srcOff + stride)
                    permuteBlendVertex(sys, srcOff, bytes, 0)
                    whiteCornerFixes[orig]?.copyInto(bytes, 32)
                    normalizeWhiteColour0(bytes, 0, stride)
                    return bytes
                }
                // Peta vertex unik global lebih dulu. v0.7.28:
                // bila duplikasi vertex sangat tinggi (rambut PC
                // 57.393 vertex, 11.635 unik), urutan triangle
                // asli membuat tiap chunk menduplikasi vertex
                // bersama lagi (total 30.503 vertex, data 1,95 MB,
                // system hasil 16 page dan rambut botak).
                // Triangle diurutkan BFS mengikuti ketetanggaan
                // vertex bersama agar chunk berbagi vertex yang
                // sama: simulasi fixture rambut 4 chunk, total
                // 11.672 vertex. Himpunan triangle tidak berubah,
                // hanya urutannya. Geometry duplikasi rendah
                // (pakaian yang terbukti normal) urutannya tidak
                // diubah.
                val canonicalKeys = Array(vertexCount) {
                    VertexKey(canonicalVertex(it))
                }
                val uniqueKeys = mutableListOf<VertexKey>()
                val uniqueRepIds = mutableListOf<Int>()
                val uniqueIdOf = HashMap<VertexKey, Int>()
                var origUnique = IntArray(vertexCount)
                for (orig in 0 until vertexCount) {
                    val key = canonicalKeys[orig]
                    origUnique[orig] = uniqueIdOf.getOrPut(key) {
                        uniqueKeys.add(key)
                        uniqueRepIds.add(orig)
                        uniqueKeys.size - 1
                    }
                }
                highDuplication = uniqueKeys.size * 2 < vertexCount
                if (!highDuplication) {
                    // Jalur terbukti v0.7.20: dedup hanya per id
                    // vertex asli, vertex byte-identik tidak
                    // digabung, batas chunk seperti semula.
                    uniqueKeys.clear()
                    uniqueKeys.addAll(canonicalKeys)
                    uniqueRepIds.clear()
                    uniqueRepIds.addAll(0 until vertexCount)
                    origUnique = IntArray(vertexCount) { it }
                }
                val triCount = indexCount / 3
                val triUnique = Array(triCount) { t ->
                    intArrayOf(
                        origUnique[indices[t * 3]],
                        origUnique[indices[t * 3 + 1]],
                        origUnique[indices[t * 3 + 2]]
                    )
                }
                val triOrder: List<Int> =
                    if (highDuplication) {
                        val adjacency = Array(uniqueKeys.size) {
                            mutableListOf<Int>()
                        }
                        for (t in 0 until triCount) {
                            for (uid in triUnique[t].distinct()) {
                                adjacency[uid].add(t)
                            }
                        }
                        val seen = BooleanArray(triCount)
                        val order = mutableListOf<Int>()
                        val queue = ArrayDeque<Int>()
                        for (start in 0 until triCount) {
                            if (seen[start]) continue
                            seen[start] = true
                            queue.addLast(start)
                            while (queue.isNotEmpty()) {
                                val t = queue.removeFirst()
                                order.add(t)
                                for (uid in triUnique[t].distinct()) {
                                    for (next in adjacency[uid]) {
                                        if (!seen[next]) {
                                            seen[next] = true
                                            queue.addLast(next)
                                        }
                                    }
                                }
                            }
                        }
                        order
                    } else {
                        (0 until triCount).toList()
                    }
                val localOf = HashMap<Int, Int>()
                val chunkUniqueIds = mutableListOf<Int>()
                val chunkIndices = mutableListOf<Int>()
                fun flushChunk() {
                    if (chunkIndices.isEmpty()) return
                    val vertexIds = chunkUniqueIds
                        .map { uniqueRepIds[it] }.toIntArray()
                    val vertexBytes = ByteArray(vertexIds.size * stride)
                    chunkUniqueIds.forEachIndexed { local, uid ->
                        uniqueKeys[uid].bytes
                            .copyInto(vertexBytes, local * stride)
                    }
                    val indexBytes = ByteArray(chunkIndices.size * 2)
                    val iw = BinWriter(indexBytes)
                    chunkIndices.forEachIndexed { i, idx ->
                        iw.u16(i * 2, idx)
                    }
                    chunks.add(
                        ChunkPlan(
                            vertexBytes, indexBytes, vertexIds.size,
                            chunkIndices.size,
                            vertexBounds(sys, vDataOff, stride, vertexIds)
                        )
                    )
                    localOf.clear()
                    chunkUniqueIds.clear()
                    chunkIndices.clear()
                }
                for (t in triOrder) {
                    val tri = triUnique[t]
                    val fresh = tri.distinct().count { it !in localOf }
                    if (chunkIndices.isNotEmpty() &&
                        (localOf.size + fresh > MAX_CHUNK_VERTICES ||
                            chunkIndices.size + 3 > MAX_CHUNK_INDICES)
                    ) {
                        flushChunk()
                    }
                    for (uid in tri) {
                        val local = localOf.getOrPut(uid) {
                            chunkUniqueIds.add(uid)
                            chunkUniqueIds.size - 1
                        }
                        chunkIndices.add(local)
                    }
                }
                flushChunk()
            } else if (knownLayout) {
                singleBounds = vertexBounds(
                    sys, vDataOff, stride,
                    IntArray(vertexCount) { it }
                )
            }
            val plan = GeomPlan(
                geomOff, vbOff, ibOff, stride, boneCount, boneIdsOff,
                vertexCount, indexCount, vDataOff, vDataSize.toInt(),
                iDataOff, iDataSize.toInt(), declOff, knownLayout,
                chunks, singleBounds, highDuplication, expandProp52
            )
            geomPlans[geomOff] = plan
            return plan
        }
        // Rencana per model: geometry hasil sesudah pecah.
        class ModelPlan(
            val ref: ModelRef,
            val geoms: List<GeomPlan>,
            val resultCount: Int
        ) {
            var newModelOff: Int = -1
            var block: ByteArray? = null
        }
        val modelPlans = mutableListOf<ModelPlan>()
        for (model in parsed.models) {
            if (r.u64(model.offset) != PC_MODEL_VTABLE) {
                reject(
                    "Struktur model .ydd tidak dikenal, konversi ditolak.",
                    "Unknown .ydd model structure, conversion refused."
                )
            }
            if (model.boundsOffset < 0 || model.shaderIndexOffset < 0) {
                reject(
                    "Model .ydd tanpa bounds/shader-index, konversi ditolak.",
                    ".ydd model without bounds/shader-index, conversion refused."
                )
            }
            val gcOrig = model.geometryOffsets.size
            if (model.boundsOffset + boundsCount(gcOrig) * 0x20 > sys.size ||
                model.shaderIndexOffset + shaderIndexAllocSize(gcOrig) > sys.size
            ) {
                reject(
                    "Bounds/shader-index model .ydd terpotong, konversi ditolak.",
                    "Truncated .ydd model bounds/shader-index, conversion refused."
                )
            }
            val geoms = model.geometryOffsets.map { planGeometry(it) }
            modelPlans.add(
                ModelPlan(model, geoms, geoms.sumOf { it.resultCount })
            )
        }
        val anyChunked = geomPlans.values.any { it.chunked }

        // ---- Rencana parameter shader ----
        class ParamPlan(
            val type: Long,
            val oldValue: Long,
            val placeholderName: String? = null,
            val templateStruct: ByteArray? = null,
            val vectorBytes: ByteArray? = null,
            // v0.7.45: 8 byte z,w vektor lama yang ditimpa di
            // tempat (0xbb01 umGlobalParams), tanpa blok baru
            // agar layout hasil tidak bergeser.
            val patchZw: ByteArray? = null
        ) {
            var newValue: Long = oldValue
        }
        class ShaderPlan(
            val ref: ShaderRef,
            val params: List<ParamPlan>,
            val inserted: Int,
            val useTemplate: Boolean,
            val insertedEnveff: Boolean,
            // Shader PC sederhana dipertahankan (tidak dinaikkan
            // ke shader wrinkle template); hash mengikuti varian
            // Android yang dikenal, bukan hash template.
            val keepSimpleShader: Boolean = false,
            // v0.7.47: shader template komponen ini sendiri.
            val templateShader: ShaderRef? = null,
            val templateGroupHash: Long = 0L,
            // v0.7.50: pola shader ped utuh mengikuti file
            // Android asli (sisipan 0x200 saja, hash tetap);
            // tambahan field ukuran +0x16 di luar sisipan*16.
            val pedUtuh: Boolean = false,
            val size16Extra: Int = 0,
            // v0.7.62: ada slot kosong yang diisi placeholder
            // template; array parameter wajib ditulis ulang
            // walau tidak ada slot sisipan.
            val filledEmpty: Boolean = false,
            // v0.7.70: bahan kedua prop dua bahan yang file
            // aslinya satu bahan disamakan jenisnya
            // mengikuti bahan template (struct shader
            // +0x08..+0x2f persis template); isi parameter
            // tetap dari mod. templateShader menunjuk
            // bahan template yang jenisnya diikuti.
            val adoptTemplateKind: Boolean = false
        ) {
            var newArrayOff: Int = -1
        }
        // v0.7.50: ped utuh = template Android ada tetapi
        // jumlah drawable-nya beda (mod 7 vs asli 16/20),
        // sehingga shader template tidak dicocokkan per
        // komponen. Pola shader aslinya dari backup: slot
        // 0x200 kosong sesudah diffuse, tanpa 0x600, hash
        // 0x34d90761 tetap. Pakaian/rambut satu drawable
        // template-nya sama jumlah, tidak masuk pola ini.
        val pedUtuh = template != null &&
            template.shaders.isEmpty() && parsed.drawableCount > 1
        val shaderPlans = mutableListOf<ShaderPlan>()
        // v0.7.65: nama placeholder diffuse terpotong
        // sangat pendek ("1" helm Nexx) diganti mengikuti
        // file asli; nama wajar tidak disentuh.
        fun diffusePlaceholderRename(
            pcValue: Long,
            tShader: ShaderRef?
        ): Pair<String, ByteArray>? {
            if (template == null || tShader == null) return null
            val pcOff = (pcValue - Rsc7.SYSTEM_BASE).toInt()
            if (pcValue == 0L ||
                pcOff !in 0 until sys.size - 0x50 ||
                r.u64(pcOff) != PC_PLACEHOLDER_VTABLE
            ) return null
            val pcNameOff = optSysPtr(r, pcOff + 0x28, sys.size)
                ?: return null
            val pcName = try {
                r.cString(pcNameOff, sys.size)
            } catch (_: Throwable) { return null }
            if (pcName.length > 3) return null
            val tIdx = tShader.types.indexOf(0L)
            if (tIdx < 0) return null
            val tSys = template.parsed.parts.system
            val tReader = BinReader(tSys)
            val tValue = tShader.values[tIdx]
            val tOff = (tValue - Rsc7.SYSTEM_BASE).toInt()
            if (tValue == 0L ||
                tOff !in 0 until tSys.size - 0x50 ||
                tReader.u64(tOff) !=
                template.vtables[PC_PLACEHOLDER_VTABLE]
            ) return null
            val tNameOff = optSysPtr(tReader, tOff + 0x28, tSys.size)
                ?: return null
            val tName = try {
                tReader.cString(tNameOff, tSys.size)
            } catch (_: Throwable) { return null }
            if (tName.length <= 3 || tName == pcName) return null
            return tName to sys.copyOfRange(pcOff, pcOff + 0x50)
        }
        // v0.7.81: placeholder template untuk slot tekstur
        // kosong/sisipan prop urutan kebalik (helm Shark:
        // diffuse + slot 0x300 kedua bahannya kosong).
        fun templatePlaceholder(
            type: Long
        ): Pair<String, ByteArray>? {
            val tShader = template?.shader ?: return null
            val tIdx = tShader.types.indexOf(type)
            if (tIdx < 0) return null
            val tSys = template.parsed.parts.system
            val tReader = BinReader(tSys)
            val tValue = tShader.values[tIdx]
            val tOff = (tValue - Rsc7.SYSTEM_BASE).toInt()
            if (tValue == 0L ||
                tOff !in 0 until tSys.size - 0x50 ||
                tReader.u64(tOff) !=
                template.vtables[PC_PLACEHOLDER_VTABLE]
            ) return null
            val tNameOff = optSysPtr(tReader, tOff + 0x28, tSys.size)
                ?: return null
            val tName = try {
                tReader.cString(tNameOff, tSys.size)
            } catch (_: Throwable) { return null }
            if (tName.isEmpty()) return null
            return tName to tSys.copyOfRange(tOff, tOff + 0x50)
        }
        // v0.7.64: group yang shader pertamanya baru diisi
        // slot tekstur kosongnya (helm Nexx 0x300).
        var filledEmptyGroup = -1
        // v0.7.81: prop dua bahan urutan kebalik dari Nexx
        // (helm Shark: bahan tembus pandang pertama, bahan
        // pekat kedua) yang file aslinya satu bahan pekat.
        // Bahan tembus pandangnya disamakan jenisnya
        // mengikuti template seperti perilaku aman v0.7.71
        // (tampil tidak crash, kaca hitam kadang berkedip),
        // bukan dibiarkan tembus pandang yang crash pada
        // Nexx. Gerbang sempit: prop dua geometry/dua
        // bahan tanpa skeleton, bahan pertama ped_alpha
        // pola Android 12 parameter, bahan kedua hash-nya
        // sama persis template dan susunan tipenya sama
        // persis template.
        val reversedAlphaProp = propShaderIndices != null &&
            parsed.shaders.size == 2 &&
            template != null && template.shader != null &&
            template.parsed.drawableCount == 1 &&
            template.shaders.size == 1 &&
            parsed.shaders[0].groupOffset ==
            parsed.shaders[1].groupOffset &&
            r.u64(parsed.shaders[0].shaderOffset + 0x08) ==
            0x44789aa6L &&
            r.u64(parsed.shaders[1].shaderOffset + 0x08) ==
            BinReader(template.parsed.parts.system)
                .u64(template.shader.shaderOffset + 0x08) &&
            parsed.shaders[1].types == template.shader.types &&
            parsed.shaders[0].types ==
            listOf(0L, 0x200L, 0x500L, 0x600L) +
            (0 until 8).map { 0xbb01L - it * 0x100L } &&
            template.shader.types ==
            listOf(0L, 0x200L, 0x300L, 0x400L, 0x500L) +
            (0 until 8).map { 0xbb01L - it * 0x100L }
        for ((shaderIndex, ref) in parsed.shaders.withIndex()) {
            val sgOff = ref.groupOffset
            val shaderOff = ref.shaderOffset
            // shader+0x14 = 16*(parameter + parameter vektor)
            // pada semua pola yang dikenal: pakaian 12/8=320,
            // sederhana 14/8=352, wrinkle 20/8=448, rambut
            // 18/14=512, komponen ped s_f_y_stripper 10/7=272
            // (v0.7.47; rumus lama 128+16*parameter menolaknya).
            // Terima kelipatan 16 yang tidak lebih kecil; bila
            // template ada field disalin persis dari template,
            // tanpa template selisih dipertahankan.
            val shaderSizeField = r.u16(shaderOff + 0x14)
            val vectorCount = ref.types.count { it and 0xFFL != 0L }
            // Shader inline sesudah array pointer group:
            // +0x50/+0x80 (1-2 shader) atau +0x60/+0x90/+0xc0
            // (3 shader); struct shader 0x30 byte.
            if (shaderOff < sgOff + 0x40 ||
                shaderOff >= sgOff + 0x40 + 9 * 0x30 ||
                (shaderOff - sgOff) % 0x10 != 0 ||
                shaderSizeField < (ref.types.size + vectorCount) * 16 ||
                shaderSizeField % 16 != 0 ||
                r.u16(shaderOff + 0x16) <= shaderSizeField
            ) {
                reject(
                    "Struktur shader .ydd tidak dikenal, konversi ditolak.",
                    "Unknown .ydd shader structure, conversion refused."
                )
            }
            val textureTypes = ref.types.filter { it and 0xFFL == 0L }
            if (ref.types.firstOrNull() != 0L ||
                textureTypes != textureTypes.sorted() ||
                r.u8(shaderOff + 0x27) != textureTypes.size
            ) {
                reject(
                    "Pola parameter shader .ydd tidak dikenal, konversi ditolak.",
                    "Unknown .ydd shader parameter pattern, conversion refused."
                )
            }
            // v0.7.47: file ped utuh multi-drawable dicocokkan
            // per komponen (indeks drawable sama) bila jumlah
            // shader template sama; selain itu perilaku lama
            // shader pertama (pakaian/rambut satu drawable).
            val templateShader = if (template != null &&
                template.shaders.size == parsed.shaders.size &&
                template.shaders.isNotEmpty()
            ) {
                template.shaders[shaderIndex]
            } else if (shaderIndex == 0) {
                template?.shader
            } else {
                // Shader kedua tanpa pasangan template jangan
                // dipasangkan ke shader pertama template.
                null
            }
            val templateGroupHash = if (template != null &&
                templateShader != null
            ) {
                BinReader(template.parsed.parts.system)
                    .u64(templateShader.shaderOffset + 0x08)
            } else {
                0L
            }
            // v0.7.41: jangan naikkan shader PC sederhana ke
            // shader wrinkle template. Slot wrinkle sisipan yang
            // diisi givemechecker membuat lengan/tudung bolong
            // seperti renda di perangkat (ESSENTIAL uppr_030).
            // Bila varian Android shader PC dikenal, pertahankan
            // shader PC + sisipan 0x200/0x600 seperti feet asli.
            val pcHasWrinkle = ref.types.any { it in 0x700L..0xC00L }
            val templateHasWrinkle = templateShader?.types
                ?.any { it in 0x700L..0xC00L } == true
            // v0.7.61: hash di shader+0x08 (lihat kepala file).
            val pcGroupHash = r.u64(shaderOff + 0x08)
            val keepSimpleShader = templateHasWrinkle &&
                !pcHasWrinkle &&
                (SHADER_VARIANT_MAP.containsKey(pcGroupHash) ||
                    // lowr_020 jeans: hash PC sudah persis varian
                    // Android ped+ENVEFF (0xdb41829e).
                    SHADER_VARIANT_MAP.values.any {
                        it.first == pcGroupHash
                    })
            val useTemplate = !keepSimpleShader &&
                templateShader != null &&
                templateShader.types.containsAll(ref.types) &&
                templateShader.types.size >= ref.types.size
            val plans = mutableListOf<ParamPlan>()
            var inserted = 0
            var insertedEnveff = false
            var filledEmpty = false
            // v0.7.70: bahan kedua yang jenisnya disamakan
            // mengikuti bahan template (lihat kepala file).
            var adoptTemplateKind = false
            var adoptTemplateShader: ShaderRef? = null
            // v0.7.50: di luar pola ped utuh, shader kedua
            // dibiarkan persis seperti perilaku lama agar
            // regresi pakaian/rambut/ESSENTIAL byte-identik
            // (jeans lowr_020 ternyata punya shader kedua;
            // mengonversinya mengubah hasil teruji).
            val skipShader = ref.indexInGroup > 0 && !pedUtuh
            if (skipShader) {
                for ((i, type) in ref.types.withIndex()) {
                    // v0.7.65: diffuse shader kedua helm Nexx
                    // namanya juga "1"; ganti mengikuti file
                    // asli seperti shader pertama.
                    val rename = (if (type == 0L) {
                        diffusePlaceholderRename(
                            ref.values[i], template?.shader
                        )
                    } else null)
                        // v0.7.81: bahan pekat kedua prop
                        // urutan kebalik (helm Shark) slot
                        // diffuse/0x300-nya kosong; isi
                        // placeholder yang sama persis
                        // mengikuti template seperti bahan
                        // pertama Nexx, agar tidak crash
                        // membaca slot kosong.
                        ?: if (reversedAlphaProp &&
                            shaderIndex == 1 &&
                            ref.values[i] == 0L &&
                            (type == 0L || type == 0x300L)
                        ) {
                            templatePlaceholder(type)
                        } else null
                    if (rename != null) filledEmpty = true
                    plans.add(
                        ParamPlan(
                            type, ref.values[i],
                            placeholderName = rename?.first,
                            templateStruct = rename?.second
                        )
                    )
                }
                // v0.7.64: helm Nexx dua shader, file asli
                // satu shader. Shader pertama slot 0x300-nya
                // kosong lalu diisi givemechecker (v0.7.62,
                // terverifikasi di file ekstrak arsip crash
                // Yudha), tetapi shader kedua tidak punya
                // slot 0x300 sama sekali dan game tetap
                // crash Invalid fixup ptr=0x30000. Beri
                // shader kedua slot placeholder yang sama
                // persis mengikuti file asli, hanya bila
                // shader pertama group yang sama memang
                // baru diisi slot kosongnya dan tipe slot
                // itu hilang di shader ini. Pola lain
                // (jeans shader kedua) tidak berubah.
                val tFirst = template?.shader
                if (filledEmptyGroup == ref.groupOffset &&
                    template != null && tFirst != null
                ) {
                    val tSys = template.parsed.parts.system
                    val tReader = BinReader(tSys)
                    for ((ti, type) in tFirst.types.withIndex()) {
                        if (type and 0xFFL != 0L ||
                            type in ref.types
                        ) continue
                        val tValue = tFirst.values[ti]
                        val tOff = (tValue -
                            Rsc7.SYSTEM_BASE).toInt()
                        if (tValue == 0L ||
                            tOff !in 0 until tSys.size - 0x50 ||
                            tReader.u64(tOff) !=
                            template.vtables[PC_PLACEHOLDER_VTABLE]
                        ) continue
                        val tNameOff = optSysPtr(
                            tReader, tOff + 0x28, tSys.size
                        )
                        val tName = tNameOff?.let {
                            try {
                                tReader.cString(it, tSys.size)
                            } catch (_: Throwable) { null }
                        } ?: continue
                        val at = plans.indexOfFirst {
                            it.type and 0xFFL == 0L &&
                                it.type > type
                        }.let { if (it < 0) {
                            plans.indexOfFirst {
                                it.type and 0xFFL != 0L
                            }
                        } else it }
                        plans.add(
                            if (at < 0) plans.size else at,
                            ParamPlan(
                                type, 0L,
                                placeholderName = tName,
                                templateStruct = tSys.copyOfRange(
                                    tOff, tOff + 0x50
                                )
                            )
                        )
                        inserted++
                        filledEmpty = true
                    }
                }
                // v0.7.70: jenis bahan kedua mengikuti bahan
                // file asli (lihat kepala file). Gerbang
                // sempit: prop dua geometry/dua bahan tanpa
                // skeleton (propShaderIndices, geometry
                // kedua memakai bahan kedua), file asli satu
                // drawable/satu bahan, bahan pertama mod
                // hash-nya sama persis template, hash bahan
                // kedua beda jenis, dan susunan tipe bahan
                // kedua sesudah sisipan slot sama persis
                // template. Isi parameter tetap dari mod;
                // yang disamakan hanya field struct shader
                // +0x08..+0x2f saat penulisan hasil.
                val tOnly = template?.shader
                if (propShaderIndices != null &&
                    propShaderIndices.contains(1) &&
                    shaderIndex == 1 &&
                    ref.indexInGroup == 1 &&
                    template != null && tOnly != null &&
                    template.parsed.drawableCount == 1 &&
                    template.shaders.size == 1 &&
                    parsed.shaders[0].groupOffset ==
                    ref.groupOffset &&
                    r.u64(parsed.shaders[0].shaderOffset + 0x08) ==
                    BinReader(template.parsed.parts.system)
                        .u64(tOnly.shaderOffset + 0x08) &&
                    pcGroupHash != BinReader(
                        template.parsed.parts.system
                    ).u64(tOnly.shaderOffset + 0x08) &&
                    plans.map { it.type } == tOnly.types
                ) {
                    adoptTemplateKind = true
                    adoptTemplateShader = tOnly
                }
            } else if (reversedAlphaProp && shaderIndex == 0) {
                // v0.7.81: bahan tembus pandang pertama prop
                // urutan kebalik (helm Shark) ditulis dengan
                // susunan tipe template pekat: diffuse dan
                // slot 0x200 dari bahan itu sendiri (kosong
                // diisi placeholder template), slot 0x300
                // sisipan placeholder template, normal/spec
                // dari slot 0x500/0x600 bahan tembus
                // pandang dipindah ke 0x400/0x500, vektor
                // tetap dari mod. Jenis struct-nya lalu
                // disamakan ke template (adoptTemplateKind,
                // byte bucket alpha dikembalikan seperti
                // v0.7.71) agar tampil tidak crash walau
                // kacanya hitam kadang berkedip.
                val tOnly = template!!.shader!!
                for (type in tOnly.types) {
                    val sourceType = when (type) {
                        0x400L -> 0x500L
                        0x500L -> 0x600L
                        else -> type
                    }
                    val sourceIndex = ref.types.indexOf(sourceType)
                    if (sourceIndex < 0) {
                        // Slot 0x300 tidak ada di bahan tembus
                        // pandang: sisipkan placeholder
                        // template.
                        val fill = templatePlaceholder(type)
                            ?: reject(
                                "Placeholder shader template tidak terbaca, konversi ditolak.",
                                "Template shader placeholder unreadable, conversion refused."
                            )
                        plans.add(
                            ParamPlan(
                                type, 0L,
                                placeholderName = fill.first,
                                templateStruct = fill.second
                            )
                        )
                        inserted++
                        filledEmpty = true
                    } else {
                        val value = ref.values[sourceIndex]
                        val fill = if (value == 0L &&
                            (type == 0L || type == 0x300L)
                        ) {
                            templatePlaceholder(type)
                        } else null
                        if (fill != null) filledEmpty = true
                        plans.add(
                            ParamPlan(
                                type, value,
                                placeholderName = fill?.first,
                                templateStruct = fill?.second
                            )
                        )
                    }
                }
                adoptTemplateKind = true
                adoptTemplateShader = tOnly
            } else if (useTemplate) {
                val tSys = template!!.parsed.parts.system
                val tReader = BinReader(tSys)
                // Struct placeholder template (bila ada) untuk
                // mengisi slot tekstur detail yang hilang di PC.
                var tPlaceholderStruct: ByteArray? = null
                for ((ti2, type2) in templateShader!!.types.withIndex()) {
                    if (type2 and 0xFFL != 0L) continue
                    val v2 = templateShader.values[ti2]
                    val o2 = (v2 - Rsc7.SYSTEM_BASE).toInt()
                    if (v2 != 0L && o2 in 0 until tSys.size - 0x50 &&
                        tReader.u64(o2) ==
                        template.vtables[PC_PLACEHOLDER_VTABLE]
                    ) {
                        tPlaceholderStruct =
                            tSys.copyOfRange(o2, o2 + 0x50)
                        break
                    }
                }
                var pcIndex = 0
                for ((ti, type) in templateShader!!.types.withIndex()) {
                    if (pcIndex < ref.types.size && ref.types[pcIndex] == type) {
                        // Vektor shader PC yang seluruhnya nol
                        // (rambut 0xc001) diganti nilai template
                        // Android; juga komponen nol yang diisi
                        // template bila komponen lain sama persis
                        // (rambut 0xbe01 PC (0,25,0,0) vs asli
                        // (25,25,0,0)). Nilai mod lain dipertahankan.
                        var vector: ByteArray? = null
                        if (type and 0xFFL != 0L) {
                            val pcOff = (ref.values[pcIndex] -
                                Rsc7.SYSTEM_BASE).toInt()
                            val tValue = templateShader.values[ti]
                            val tOff = (tValue - Rsc7.SYSTEM_BASE).toInt()
                            if (pcOff in 0 until sys.size - 16 &&
                                tOff in 0 until tSys.size - 16
                            ) {
                                val pcVec = sys.copyOfRange(pcOff, pcOff + 16)
                                val tVec = tSys.copyOfRange(tOff, tOff + 16)
                                val allZero = pcVec.all { it == 0.toByte() }
                                val componentFill = (0 until 4).all { c ->
                                    val pcComp = pcVec.copyOfRange(c * 4, c * 4 + 4)
                                    val tComp = tVec.copyOfRange(c * 4, c * 4 + 4)
                                    pcComp.contentEquals(tComp) ||
                                        pcComp.all { it == 0.toByte() }
                                } && (0 until 4).any { c ->
                                    pcVec.copyOfRange(c * 4, c * 4 + 4)
                                        .all { it == 0.toByte() } &&
                                        tVec.copyOfRange(c * 4, c * 4 + 4)
                                            .any { it != 0.toByte() }
                                }
                                if ((allZero || componentFill) &&
                                    tVec.any { it != 0.toByte() }
                                ) {
                                    vector = tVec
                                }
                            }
                        }
                        // v0.7.62: slot tekstur mod kosong
                        // (nilai 0) padahal slot yang sama di
                        // file asli terisi placeholder (helm
                        // Nexx slot 0x300 vs givemechecker
                        // asli; crash Invalid fixup
                        // ptr=0x30000). Isi placeholder yang
                        // sama persis mengikuti template.
                        // Slot kosong di kedua file (0x200)
                        // dan slot berisi tekstur tertanam
                        // asli tidak disentuh.
                        var fillName: String? = null
                        var fillStruct: ByteArray? = null
                        if (type and 0xFFL == 0L &&
                            ref.values[pcIndex] == 0L
                        ) {
                            val tValue = templateShader.values[ti]
                            val tOff = (tValue -
                                Rsc7.SYSTEM_BASE).toInt()
                            if (tValue != 0L &&
                                tOff in 0 until tSys.size - 0x50 &&
                                tReader.u64(tOff) ==
                                template.vtables[PC_PLACEHOLDER_VTABLE]
                            ) {
                                val tNameOff = optSysPtr(
                                    tReader, tOff + 0x28, tSys.size
                                )
                                fillName = tNameOff?.let {
                                    try {
                                        tReader.cString(it, tSys.size)
                                    } catch (_: Throwable) { null }
                                }
                                if (fillName != null) {
                                    fillStruct = tSys.copyOfRange(
                                        tOff, tOff + 0x50
                                    )
                                    filledEmpty = true
                                }
                            }
                        }
                        // v0.7.65: diffuse terpotong "1" helm
                        // Nexx diganti nama file asli.
                        if (fillName == null && type == 0L) {
                            diffusePlaceholderRename(
                                ref.values[pcIndex], templateShader
                            )?.let {
                                fillName = it.first
                                fillStruct = it.second
                                filledEmpty = true
                            }
                        }
                        plans.add(
                            ParamPlan(
                                type, ref.values[pcIndex],
                                placeholderName = fillName,
                                templateStruct = fillStruct,
                                vectorBytes = vector
                            )
                        )
                        pcIndex++
                    } else {
                        inserted++
                        if (type == 0x600L) insertedEnveff = true
                        val tValue = templateShader.values[ti]
                        val tOff = (tValue - Rsc7.SYSTEM_BASE).toInt()
                        when {
                            tValue == 0L -> plans.add(ParamPlan(type, 0L))
                            type and 0xFFL != 0L -> {
                                if (tOff !in 0 until tSys.size - 16) {
                                    reject(
                                        "Parameter shader template tidak terbaca, konversi ditolak.",
                                        "Template shader parameter unreadable, conversion refused."
                                    )
                                }
                                plans.add(
                                    ParamPlan(
                                        type, 0L,
                                        vectorBytes = tSys.copyOfRange(tOff, tOff + 16)
                                    )
                                )
                            }
                            tOff in 0 until tSys.size - 0x50 &&
                                tReader.u64(tOff) ==
                                template.vtables[PC_PLACEHOLDER_VTABLE] -> {
                                val tNameOff = optSysPtr(tReader, tOff + 0x28, tSys.size)
                                val tName = tNameOff?.let {
                                    try {
                                        tReader.cString(it, tSys.size)
                                    } catch (_: Throwable) { null }
                                } ?: reject(
                                    "Placeholder shader template tidak terbaca, konversi ditolak.",
                                    "Template shader placeholder unreadable, conversion refused."
                                )
                                plans.add(
                                    ParamPlan(
                                        type, 0L, placeholderName = tName,
                                        templateStruct = tSys.copyOfRange(tOff, tOff + 0x50)
                                    )
                                )
                            }
                            // v0.7.40: slot tekstur detail template
                            // (0x700..0xc00 ma/mb/wa/wb) berisi
                            // tekstur tertanam asli, tetapi mod PC
                            // shader sederhana (uppr_030 ESSENTIAL,
                            // lowr_020) tidak punya slot itu sama
                            // sekali. Dulu ditolak. File Android
                            // asli sendiri mengisi slot detail yang
                            // tidak dipakai dengan placeholder
                            // givemechecker (lowr_013 slot
                            // 0x900/0xa00/0xc00), jadi slot sisipan
                            // diisi placeholder yang sama mengikuti
                            // struct template; jumlah/jenis
                            // parameter dan hash shader tetap persis
                            // template. Diffuse 0x0 selalu ada di PC
                            // (divalidasi di atas) sehingga tidak
                            // pernah masuk jalur ini.
                            tOff in 0 until tSys.size - 0x50 &&
                                tReader.u64(tOff) == 0x140617568L -> {
                                plans.add(
                                    ParamPlan(
                                        type, 0L,
                                        placeholderName =
                                            if (type == 0x600L) "ENVEFF_Gray"
                                            else "givemechecker",
                                        templateStruct = tPlaceholderStruct
                                    )
                                )
                            }
                            else -> reject(
                                "Parameter shader yang hilang tidak dapat dibuat, konversi ditolak.",
                                "Missing shader parameter cannot be created, conversion refused."
                            )
                        }
                    }
                }
                if (pcIndex != ref.types.size) {
                    reject(
                        "Parameter shader PC tidak cocok template, konversi ditolak.",
                        "PC shader parameters do not match template, conversion refused."
                    )
                }
            } else {
                // Tanpa template: sisipkan slot 0x200 kosong sesudah
                // diffuse dan 0x600 ENVEFF sesudah 0x500 bila hilang.
                for ((i, type) in ref.types.withIndex()) {
                    // v0.7.45: satu variabel untuk tudung dalam
                    // ESSENTIAL yang masih putih. Vektor 0xbb01
                    // (umGlobalParams) z,w PC-nya 0,0, unik nol
                    // dibanding Kappa 0,379 dan template Android
                    // 7,7; ENVEFF adalah efek kotoran/salju, jadi
                    // z,w nol diduga membuat lapisan salju putih
                    // di permukaan dalam tudung pada shader
                    // ped_enveff hasil konversi. Isi z,w dari
                    // template saja, xy PC dipertahankan. Jeans
                    // z,w-nya sudah tidak nol, tidak berubah.
                    var patchZw: ByteArray? = null
                    if (type == 0xbb01L && keepSimpleShader &&
                        templateShader != null
                    ) {
                        val pcOff = (ref.values[i] -
                            Rsc7.SYSTEM_BASE).toInt()
                        val tIdx = templateShader.types
                            .indexOf(0xbb01L)
                        if (tIdx >= 0 &&
                            pcOff in 0 until sys.size - 16
                        ) {
                            val tSys = template!!.parsed.parts.system
                            val tOff = (templateShader.values[tIdx] -
                                Rsc7.SYSTEM_BASE).toInt()
                            if (tOff in 0 until tSys.size - 16) {
                                val tReader = BinReader(tSys)
                                val pcZ = f32(r, pcOff + 8)
                                val pcW = f32(r, pcOff + 12)
                                val tZ = f32(tReader, tOff + 8)
                                val tW = f32(tReader, tOff + 12)
                                if (pcZ == 0f && pcW == 0f &&
                                    (tZ != 0f || tW != 0f)
                                ) {
                                    patchZw = tSys.copyOfRange(
                                        tOff + 8, tOff + 16
                                    )
                                }
                            }
                        }
                    }
                    plans.add(
                        ParamPlan(
                            type, ref.values[i], patchZw = patchZw
                        )
                    )
                    if (type == 0L && 0x200L !in ref.types) {
                        plans.add(ParamPlan(0x200L, 0L))
                        inserted++
                    }
                    if (type == 0x500L && 0x600L !in ref.types &&
                        !pedUtuh
                    ) {
                        // v0.7.44: shader PC yang aslinya tanpa
                        // ENVEFF (hash kunci SHADER_VARIANT_MAP,
                        // mis. ped 0x34d90761 ESSENTIAL) slot
                        // 0x600 sisipannya dikosongkan seperti
                        // Kappa yang tampil benar; placeholder
                        // ENVEFF_Gray diduga memantulkan refleksi
                        // lingkungan putih di bagian dalam
                        // tudung. Hash yang sudah ped+ENVEFF
                        // (jeans) dan jalur tanpa template tetap
                        // memakai placeholder seperti sebelumnya.
                        val emptyEnveff = keepSimpleShader &&
                            SHADER_VARIANT_MAP.containsKey(pcGroupHash)
                        plans.add(
                            ParamPlan(
                                0x600L, 0L,
                                placeholderName =
                                    if (emptyEnveff) null
                                    else "ENVEFF_Gray"
                            )
                        )
                        inserted++
                        insertedEnveff = true
                    }
                }
            }
            // Field +0x16 shader ped asli 0x34d90761 naik 32
            // saat slot 0x200 disisipkan (400 -> 432 backup),
            // shader lain naik 16 per sisipan (rambut
            // 624 -> 640); placeholder ENVEFF sisipan jalur
            // lama juga menambah 16 seperti sebelumnya.
            val size16Extra = when {
                // v0.7.64: sisipan placeholder shader kedua
                // helm Nexx membuat parameternya sama persis
                // template (13), field +0x16 ikut template
                // 400 -> 432, bukan hanya +16.
                skipShader && inserted > 0 -> 16
                insertedEnveff -> 16
                pedUtuh && inserted > 0 &&
                    r.u64(shaderOff + 0x08) == 0x34d90761L -> 16
                else -> 0
            }
            shaderPlans.add(
                ShaderPlan(
                    ref, plans, inserted,
                    useTemplate && !skipShader, insertedEnveff,
                    keepSimpleShader,
                    adoptTemplateShader ?: templateShader,
                    if (adoptTemplateShader != null) {
                        BinReader(template!!.parsed.parts.system)
                            .u64(
                                adoptTemplateShader.shaderOffset +
                                    0x08
                            )
                    } else {
                        templateGroupHash
                    },
                    pedUtuh, size16Extra,
                    filledEmpty, adoptTemplateKind
                )
            )
            if (filledEmpty && ref.indexInGroup == 0) {
                filledEmptyGroup = ref.groupOffset
            }
        }

        // ---- Rencana tekstur tertanam ----
        class TexPlan(
            val tex: EmbeddedTex,
            val data: ByteArray,
            val templateTex: EmbeddedTex?,
            // v0.7.43: normal tertanam slot 0x400 yang namanya
            // tidak cocok template tetapi datanya dikonversi
            // mengikuti format/ukuran/mip normal template.
            // Hanya field format/ukuran/mip struct yang
            // ditulis dari sini; nama dan field lain tetap
            // milik tekstur asli (bukan jalur templateTex).
            val normalOverride: EmbeddedTex? = null,
            // v0.7.68: tekstur tertanam prop pola
            // orderedTemplateTex yang namanya terpotong
            // diganti nama template asli (string baru di
            // slack ekor + hash dictionary mengikuti).
            val renameToTemplate: Boolean = false
        ) {
            var newDataOffset: Int = -1
            var renameNameBlockOff: Int = -1
        }
        val texPlans = mutableListOf<TexPlan>()
        // v0.7.59: prop satu drawable (helm Nexx) dua
        // tekstur tertanam DXT5 besar yang namanya
        // terpotong tidak cocok nama template, padahal
        // urutan datanya sama dengan normal/spec template
        // ASTC. Cocokkan berurutan hanya pola sempit ini;
        // pakaian/rambut nama beda tetap jalur lama.
        val orderedTemplateTex: Map<Int, EmbeddedTex> =
            if (template != null && parsed.drawableCount == 1 &&
                template.parsed.drawableCount == 1 &&
                parsed.embeddedTextures.size == 2 &&
                template.parsed.embeddedTextures.size == 2 &&
                parsed.embeddedTextures.all {
                    TexFormat.fromCode(it.formatCode) ==
                        TexFormat.DXT5 &&
                        it.width >= 1024 && it.height >= 1024
                } &&
                template.parsed.embeddedTextures.all {
                    TexFormat.fromCode(it.formatCode)?.isAstc == true
                }
            ) {
                // v0.7.81: nama yang jelas perannya (helm
                // Shark "Norm"/"Spec", urutan datanya spec
                // dulu) dicocokkan menurut peran, bukan
                // urutan data; nama terpotong Nexx tetap
                // urutan data seperti sebelumnya.
                fun texRole(name: String): String? {
                    val lower = name.lowercase(Locale.US)
                    return when {
                        "norm" in lower -> "normal"
                        "spec" in lower -> "spec"
                        else -> null
                    }
                }
                val incomingRoles = parsed.embeddedTextures
                    .map { texRole(it.name) }
                val targetByRole = template.parsed
                    .embeddedTextures
                    .mapNotNull { tex ->
                        texRole(tex.name)?.let { it to tex }
                    }.toMap()
                if (incomingRoles.all { it != null } &&
                    incomingRoles.toSet().size == 2 &&
                    targetByRole.keys == incomingRoles.toSet()
                ) {
                    parsed.embeddedTextures.associate {
                        it.offset to
                            targetByRole.getValue(texRole(it.name)!!)
                    }
                } else {
                    val incoming = parsed.embeddedTextures
                        .sortedBy { it.dataOffset }
                    val target = template.parsed.embeddedTextures
                        .sortedBy { it.dataOffset }
                    incoming.indices.associate {
                        incoming[it].offset to target[it]
                    }
                }
            } else {
                emptyMap()
            }
        for (tex in parsed.embeddedTextures) {
            val format = TexFormat.fromCode(tex.formatCode) ?: reject(
                "Format tekstur tertanam .ydd (0x${tex.formatCode.toString(16)}) " +
                    "belum bisa dikonversi aplikasi.",
                "Embedded .ydd texture format cannot be converted yet."
            )
            if (format == TexFormat.BC7 || tex.width <= 0 || tex.height <= 0 ||
                tex.levels !in 1..16 || tex.dataOffset < 0
            ) {
                reject(
                    "Tekstur tertanam .ydd '${tex.name}' tidak dapat dikonversi.",
                    "Embedded .ydd texture '${tex.name}' cannot be converted."
                )
            }
            val chainSize = format.chainSize(tex.width, tex.height, tex.levels)
            if (tex.dataOffset + chainSize > parts.graphics.size) {
                reject(
                    "Data tekstur tertanam .ydd '${tex.name}' di luar graphics segment.",
                    "Embedded .ydd texture '${tex.name}' data outside graphics segment."
                )
            }
            val pcData = parts.graphics.copyOfRange(
                tex.dataOffset, (tex.dataOffset + chainSize).toInt()
            )
            // v0.7.27: hanya nama persis yang memakai template.
            // Bukti perangkat rambut: v0.7.21 tampil sebagian saat
            // embedded slotless (hair_normal_004 vs asli _003)
            // tetap DXT; sejak v0.7.22 slotless dikonversi ASTC
            // mengikuti template, rambut botak total. Jadi nama
            // beda nomor slot dipertahankan apa adanya (jalur
            // templateTex == null di bawah, mip dibatasi), persis
            // perilaku v0.7.21. Pakaian yang namanya cocok persis
            // tidak berubah.
            val templateTex = template?.texturesByName?.get(
                tex.name.lowercase(Locale.US)
            ) ?: orderedTemplateTex[tex.offset]
            if (templateTex == null) {
                // v0.7.43: satu variabel untuk hoodie ESSENTIAL.
                // Normal tertanam slot 0x400 pakaian stride-72
                // yang namanya tidak cocok template (mis.
                // hair_normal_002 vs uppr_normal_012) selama ini
                // tertinggal DXT5 PC, sedangkan normal template
                // pakaian ATI2. Konversi hanya tekstur itu ke
                // ATI2 mengikuti ukuran/mip normal template,
                // dan hanya bila alpha-nya opak penuh (normal
                // rambut alpha cutout tidak disentuh; rambut
                // stride-64 juga tersaring gate stride).
                val templateNormal = template?.shader?.let { ts ->
                    ts.types.indices.firstOrNull {
                        ts.types[it] == 0x400L
                    }?.let { idx ->
                        template.parsed.embeddedTextures.firstOrNull {
                            Rsc7.SYSTEM_BASE + it.offset == ts.values[idx]
                        }
                    }
                }
                val isSlotNormal = parsed.shaders.any { ref ->
                    ref.types.indices.any { i ->
                        ref.types[i] == 0x400L &&
                            ref.values[i] ==
                            Rsc7.SYSTEM_BASE + tex.offset
                    }
                }
                if (format == TexFormat.DXT5 && isSlotNormal &&
                    templateNormal != null &&
                    TexFormat.fromCode(templateNormal.formatCode) ==
                    TexFormat.ATI2 &&
                    geomPlans.values.isNotEmpty() &&
                    geomPlans.values.all { it.stride == 72 }
                ) {
                    val decoded = try {
                        TexCodec.decodeMip0(
                            format, tex.width, tex.height, pcData
                        )
                    } catch (_: Throwable) {
                        null
                    }
                    if (decoded != null &&
                        decoded.all { (it ushr 24) == 0xFF }
                    ) {
                        val pixels = TexCodec.resize(
                            decoded, tex.width, tex.height,
                            templateNormal.width, templateNormal.height
                        )
                        val data = TexCodec.encodeChain(
                            TexFormat.ATI2,
                            templateNormal.width, templateNormal.height,
                            templateNormal.levels, pixels
                        )
                        val expected = TexFormat.ATI2.chainSize(
                            templateNormal.width, templateNormal.height,
                            templateNormal.levels
                        )
                        if (data.size.toLong() != expected) {
                            reject(
                                "Hasil konversi normal tertanam .ydd " +
                                    "'${tex.name}' tidak valid.",
                                "Converted embedded .ydd normal " +
                                    "'${tex.name}' is invalid."
                            )
                        }
                        texPlans.add(
                            TexPlan(tex, data, null, templateNormal)
                        )
                        continue
                    }
                }
                // v0.7.46: satu variabel untuk hoodie ESSENTIAL.
                // Spec tertanam slot 0x500 pakaian stride-72 jalur
                // shader sederhana yang namanya tidak cocok
                // template (hair_spec_002 vs uppr_spec_012) format
                // dan RGB-nya sama seperti spec template/Kappa,
                // tetapi alpha-nya konstan 255 sedangkan alpha
                // spec template 56. Normalkan hanya alpha ke
                // alpha spec template; RGB, format DXT5, ukuran,
                // dan nama dipertahankan. Jeans alpha spec-nya
                // bukan 255, Kappa/Nike jalur wrinkle, dan rambut
                // stride-64 tersaring gate di bawah.
                val templateSpec = template?.shader?.let { ts ->
                    ts.types.indices.firstOrNull {
                        ts.types[it] == 0x500L
                    }?.let { idx ->
                        template.parsed.embeddedTextures.firstOrNull {
                            Rsc7.SYSTEM_BASE + it.offset == ts.values[idx]
                        }
                    }
                }
                val isSlotSpecKeepSimple = shaderPlans.any { plan ->
                    plan.keepSimpleShader &&
                        plan.ref.types.indices.any { i ->
                            plan.ref.types[i] == 0x500L &&
                                plan.ref.values[i] ==
                                Rsc7.SYSTEM_BASE + tex.offset
                        }
                }
                if (format == TexFormat.DXT5 && isSlotSpecKeepSimple &&
                    templateSpec != null &&
                    geomPlans.values.isNotEmpty() &&
                    geomPlans.values.all { it.stride == 72 }
                ) {
                    val decoded = try {
                        TexCodec.decodeMip0(
                            format, tex.width, tex.height, pcData
                        )
                    } catch (_: Throwable) {
                        null
                    }
                    val templateFormat = TexFormat.fromCode(
                        templateSpec.formatCode
                    )
                    val templateAlpha = if (templateFormat != null &&
                        TexCodec.canDecode(templateFormat)
                    ) {
                        try {
                            val tData = template!!.parsed.parts.graphics
                            val tChain = templateFormat.chainSize(
                                templateSpec.width, templateSpec.height,
                                templateSpec.levels
                            )
                            if (templateSpec.dataOffset >= 0 &&
                                templateSpec.dataOffset + tChain <=
                                tData.size
                            ) {
                                val tPixels = TexCodec.decodeMip0(
                                    templateFormat,
                                    templateSpec.width,
                                    templateSpec.height,
                                    tData.copyOfRange(
                                        templateSpec.dataOffset,
                                        (templateSpec.dataOffset + tChain)
                                            .toInt()
                                    )
                                )
                                val alphas = tPixels
                                    .map { it ushr 24 }.sorted()
                                alphas[alphas.size / 2]
                            } else null
                        } catch (_: Throwable) {
                            null
                        }
                    } else null
                    if (decoded != null &&
                        decoded.all { (it ushr 24) == 0xFF } &&
                        templateAlpha != null &&
                        templateAlpha in 1..254
                    ) {
                        val full = TexFormat.fullMipCount(
                            tex.width, tex.height
                        )
                        val capped = minOf(
                            tex.levels, maxOf(1, full - 2)
                        )
                        // Timpa hanya byte alpha tiap blok DXT5
                        // (endpoint + indeks); byte warna blok
                        // dipertahankan persis dari file PC.
                        val data = pcData.copyOf(
                            TexFormat.DXT5.chainSize(
                                tex.width, tex.height, capped
                            ).toInt()
                        )
                        var block = 0
                        while (block + 16 <= data.size) {
                            data[block] = templateAlpha.toByte()
                            data[block + 1] = templateAlpha.toByte()
                            for (k in 2..7) data[block + k] = 0
                            block += 16
                        }
                        val expected = TexFormat.DXT5.chainSize(
                            tex.width, tex.height, capped
                        )
                        if (data.size.toLong() != expected) {
                            reject(
                                "Hasil normalisasi alpha spec tertanam " +
                                    ".ydd '${tex.name}' tidak valid.",
                                "Normalized embedded .ydd spec alpha " +
                                    "for '${tex.name}' is invalid."
                            )
                        }
                        texPlans.add(TexPlan(tex, data, null))
                        continue
                    }
                }
                val full = TexFormat.fullMipCount(tex.width, tex.height)
                val capped = minOf(tex.levels, maxOf(1, full - 2))
                val cappedSize = format.chainSize(tex.width, tex.height, capped)
                texPlans.add(
                    TexPlan(tex, pcData.copyOf(cappedSize.toInt()), null)
                )
                continue
            }
            val targetFormat = TexFormat.fromCode(templateTex.formatCode)
                ?: reject(
                    "Format tekstur template .ydd '${tex.name}' tidak dikenal.",
                    "Template .ydd texture format for '${tex.name}' is unknown."
                )
            if (targetFormat == format &&
                templateTex.width == tex.width &&
                templateTex.height == tex.height
            ) {
                val levels = minOf(tex.levels, templateTex.levels)
                val size = format.chainSize(tex.width, tex.height, levels)
                texPlans.add(
                    TexPlan(
                        tex, pcData.copyOf(size.toInt()), templateTex,
                        renameToTemplate =
                            orderedTemplateTex[tex.offset] === templateTex &&
                                templateTex.name != tex.name
                    )
                )
                continue
            }
            if (!TexCodec.canDecode(format) || !TexCodec.canEncode(targetFormat)) {
                reject(
                    "Tekstur tertanam .ydd '${tex.name}' belum bisa dikonversi " +
                        "ke format template.",
                    "Embedded .ydd texture '${tex.name}' cannot be converted " +
                        "to the template format yet."
                )
            }
            val decoded = try {
                TexCodec.decodeMip0(format, tex.width, tex.height, pcData)
            } catch (e: Throwable) {
                reject(
                    "Tekstur tertanam .ydd '${tex.name}' gagal di-decode: ${e.message}",
                    "Embedded .ydd texture '${tex.name}' failed to decode."
                )
            }
            var pixels = TexCodec.resize(
                decoded, tex.width, tex.height,
                templateTex.width, templateTex.height
            )
            if (templateTex.name != tex.name &&
                templateTex.name.lowercase(Locale.US).contains("normal")
            ) {
                // Normal rambut PC alpha-nya cutout 0/255,
                // normal Android asli alpha 255. Ribuan blok
                // ASTC void-transparan hasil encode alpha cutout
                // diduga membuat shader rambut meng-clip semua
                // fragmen (botak). Paksa alpha 255 seperti asli,
                // hanya jalur slotless agar pakaian tidak berubah.
                pixels = IntArray(pixels.size) { i ->
                    (0xFF shl 24) or (pixels[i] and 0xFFFFFF)
                }
            }
            if (targetFormat == TexFormat.A8) {
                pixels = IntArray(pixels.size) { i ->
                    val p = pixels[i]
                    (((p ushr 16) and 0xFF) shl 24) or (p and 0xFFFFFF)
                }
            }
            val data = TexCodec.encodeChain(
                targetFormat, templateTex.width, templateTex.height,
                templateTex.levels, pixels
            )
            val expected = targetFormat.chainSize(
                templateTex.width, templateTex.height, templateTex.levels
            )
            if (data.size.toLong() != expected) {
                reject(
                    "Hasil konversi tekstur tertanam .ydd '${tex.name}' tidak valid.",
                    "Converted embedded .ydd texture '${tex.name}' is invalid."
                )
            }
            texPlans.add(
                TexPlan(
                    tex, data, templateTex,
                    renameToTemplate =
                        orderedTemplateTex[tex.offset] === templateTex &&
                            templateTex.name != tex.name
                )
            )
        }

        // ---- Blok baru di slack ekor system segment ----
        val sysExtent = usedExtent(sys, sys, Rsc7.SYSTEM_BASE)
        val appendStart = align16(sysExtent ?: sys.size)
        class AppendBlock(val offset: Int, val bytes: ByteArray)
        val appended = mutableListOf<AppendBlock>()
        var appendBase = appendStart
        fun reserve(size: Int): AppendBlock {
            // Blok struct baru tidak melintasi batas page 256 KiB
            // agar deklarasi page hasil repack tetap valid.
            if (size in 1..262144 &&
                appendBase / 262144 != (appendBase + size - 1) / 262144
            ) {
                appendBase = (appendBase / 262144 + 1) * 262144
            }
            val block = AppendBlock(appendBase, ByteArray(size))
            appended.add(block)
            appendBase += align16(size)
            return block
        }
        val chunkGeomBlocks = HashMap<ChunkPlan, AppendBlock>()
        val chunkVbBlocks = HashMap<ChunkPlan, AppendBlock>()
        val chunkIbBlocks = HashMap<ChunkPlan, AppendBlock>()
        val chunkDeclBlocks = HashMap<ChunkPlan, AppendBlock>()
        val geomBlocks = HashMap<Int, AppendBlock>()
        for (plan in geomPlans.values) {
            val geomSize = align16(0xa0 + plan.boneCount * 2)
            if (plan.chunked) {
                for (chunk in plan.chunks) {
                    val gb = reserve(geomSize)
                    chunk.geometryOff = gb.offset
                    chunkGeomBlocks[chunk] = gb
                    val vbb = reserve(0x80)
                    chunk.vbOff = vbb.offset
                    chunkVbBlocks[chunk] = vbb
                    val ibb = reserve(0x60)
                    chunk.ibOff = ibb.offset
                    chunkIbBlocks[chunk] = ibb
                    // Decl sendiri per chunk seperti uppr aman,
                    // tidak dipakai bersama antar geometry.
                    chunkDeclBlocks[chunk] = reserve(
                        if (plan.highDuplication) 0x20 else 16
                    )
                }
            } else {
                val gb = reserve(geomSize)
                plan.newGeometryOff = gb.offset
                geomBlocks[plan.offset] = gb
                if (plan.expandProp52) {
                    // Data titik hasil sejajar 64 seperti
                    // contoh Android aman; blok reserve
                    // sendiri tidak melintasi page 256 KiB.
                    val pad = (64 - appendBase % 64) % 64
                    if (pad > 0) reserve(pad)
                    val dataBlock = reserve(plan.vertexCount * 64)
                    plan.expandedDataOff = dataBlock.offset
                    for (v in 0 until plan.vertexCount) {
                        val src = plan.vertexDataOff + v * 52
                        val dst = v * 64
                        // Posisi, normal, Colour0 persis.
                        sys.copyInto(
                            dataBlock.bytes, dst, src, src + 28
                        )
                        // Colour1 +28..+31 tetap nol.
                        // UV0 +28 PC -> +32 hasil.
                        sys.copyInto(
                            dataBlock.bytes, dst + 32,
                            src + 28, src + 36
                        )
                        // UV1 hasil (1,0), mayoritas asli.
                        dataBlock.bytes[dst + 42] = 0x80.toByte()
                        dataBlock.bytes[dst + 43] = 0x3F
                        // Tangent +36 PC -> +48 hasil.
                        sys.copyInto(
                            dataBlock.bytes, dst + 48,
                            src + 36, src + 52
                        )
                    }
                }
            }
        }
        for (mp in modelPlans) {
            val gcNew = mp.resultCount
            val size = 0x30 + gcNew * 8 + gcNew * 8 +
                boundsCount(gcNew) * 0x20
            val block = reserve(size)
            mp.newModelOff = block.offset
            mp.block = block.bytes
        }
        // Placeholder/vektor shader baru + array parameter baru.
        for (plan in shaderPlans) {
            for (param in plan.params) {
                when {
                    param.placeholderName != null -> {
                        val nameBytes = param.placeholderName
                            .toByteArray(Charsets.UTF_8) + byteArrayOf(0)
                        val nameBlock = reserve(nameBytes.size)
                        nameBytes.copyInto(nameBlock.bytes)
                        val structBlock = reserve(0x50)
                        param.templateStruct?.copyInto(structBlock.bytes)
                        val sw = BinWriter(structBlock.bytes)
                        sw.u64(
                            0, vtableMap[PC_PLACEHOLDER_VTABLE]
                                ?: 0x1406187f8L
                        )
                        sw.u64(0x28, Rsc7.SYSTEM_BASE + nameBlock.offset)
                        param.newValue =
                            Rsc7.SYSTEM_BASE + structBlock.offset
                    }
                    param.vectorBytes != null -> {
                        val vectorBlock = reserve(param.vectorBytes.size)
                        param.vectorBytes.copyInto(vectorBlock.bytes)
                        param.newValue =
                            Rsc7.SYSTEM_BASE + vectorBlock.offset
                    }
                }
            }
            if (plan.inserted > 0 || plan.filledEmpty ||
                plan.params.any { it.vectorBytes != null }
            ) {
                val arrayBlock = reserve(plan.params.size * 0x10)
                val aw = BinWriter(arrayBlock.bytes)
                plan.params.forEachIndexed { i, param ->
                    aw.u64(i * 0x10, param.type)
                    aw.u64(i * 0x10 + 8, param.newValue)
                }
                plan.newArrayOff = arrayBlock.offset
            }
        }
        // v0.7.66: string nama model prop mengikuti file
        // asli (nama lama tidak cukup ruang untuk ditimpa,
        // string berikutnya langsung sesudahnya).
        if (propRenameName != null) {
            val nameBytes = propRenameName
                .toByteArray(Charsets.UTF_8) + byteArrayOf(0)
            val nameBlock = reserve(nameBytes.size)
            nameBytes.copyInto(nameBlock.bytes)
            propNameBlockOff = nameBlock.offset
        }
        // v0.7.68: string nama tekstur tertanam prop
        // mengikuti file asli (nama terpotong mod lebih
        // pendek, tidak bisa ditimpa di tempat).
        for (plan in texPlans) {
            if (!plan.renameToTemplate) continue
            val nameBytes = plan.templateTex!!.name
                .toByteArray(Charsets.UTF_8) + byteArrayOf(0)
            val nameBlock = reserve(nameBytes.size)
            nameBytes.copyInto(nameBlock.bytes)
            plan.renameNameBlockOff = nameBlock.offset
        }
        // v0.7.47: blok struct hasil pecah boleh melewati slack
        // ekor (mod ped utuh s_f_y_stripper: banyak model/chunk,
        // slack tidak cukup). System segment diperbesar
        // kelipatan 256 KiB seperti jalur data chunk Kappa
        // v0.7.39, bukan ditolak.

        // ---- Rentang terlindung: tumpang tindih & pointer asing ----
        class Range(val start: Int, val end: Int) {
            fun overlaps(other: Range): Boolean =
                start < other.end && other.start < end
        }
        val appendRange = Range(appendStart, appendBase)
        val structRanges = mutableListOf<Range>()
        for (mp in modelPlans) {
            val model = mp.ref
            structRanges.add(Range(model.offset, model.offset + 0x30))
            val geomArrayOff = sysPtr(r, model.offset + 0x08, sys.size)
            structRanges.add(
                Range(geomArrayOff, geomArrayOff + model.geometryOffsets.size * 8)
            )
            structRanges.add(
                Range(
                    model.boundsOffset,
                    model.boundsOffset +
                        boundsCount(model.geometryOffsets.size) * 0x20
                )
            )
            structRanges.add(
                Range(
                    model.shaderIndexOffset,
                    model.shaderIndexOffset +
                        shaderIndexAllocSize(model.geometryOffsets.size)
                )
            )
        }
        for (plan in geomPlans.values) {
            structRanges.add(
                Range(plan.offset, plan.offset + plan.oldStructSize)
            )
            structRanges.add(Range(plan.vbOffset, plan.vbOffset + 0x80))
            structRanges.add(Range(plan.ibOffset, plan.ibOffset + 0x60))
            if (plan.declOffset >= 0) {
                // Decl dikenal hanya 16 byte; data vertex bisa
                // langsung sesudahnya (s_f_y_stripper_02).
                structRanges.add(Range(plan.declOffset, plan.declOffset + 0x10))
            }
        }
        for (off in parsed.drawableOffsets) {
            structRanges.add(Range(off, off + 0xd0))
        }
        for (tex in parsed.embeddedTextures) {
            structRanges.add(Range(tex.offset, tex.offset + 0x90))
        }
        for (plan in shaderPlans) {
            structRanges.add(
                Range(plan.ref.groupOffset, plan.ref.groupOffset + 0x60)
            )
            structRanges.add(
                Range(plan.ref.shaderOffset, plan.ref.shaderOffset + 0x30)
            )
            if (plan.inserted > 0 || plan.filledEmpty) {
                val arrayOff = sysPtr(r, plan.ref.shaderOffset, sys.size)
                structRanges.add(
                    Range(arrayOff, arrayOff + plan.ref.types.size * 0x10)
                )
            }
        }
        val chunkedDataRanges = mutableListOf<Range>()
        val liveDataRanges = mutableListOf<Range>()
        for (plan in geomPlans.values) {
            val vRange = Range(
                plan.vertexDataOff, plan.vertexDataOff + plan.vertexDataSize
            )
            val iRange = Range(
                plan.indexDataOff, plan.indexDataOff + plan.indexDataSize
            )
            if (plan.chunked) {
                chunkedDataRanges.add(vRange)
                chunkedDataRanges.add(iRange)
            } else {
                liveDataRanges.add(vRange)
                liveDataRanges.add(iRange)
            }
        }
        fun overlapReject(): Nothing = reject(
            "Rentang data/struktur .ydd tumpang tindih, konversi ditolak.",
            "Overlapping .ydd data/structure ranges, conversion refused."
        )
        if (structRanges.any { it.overlaps(appendRange) } ||
            liveDataRanges.any { it.overlaps(appendRange) } ||
            chunkedDataRanges.any { range ->
                range.overlaps(appendRange) ||
                    liveDataRanges.any { range.overlaps(it) } ||
                    structRanges.any { range.overlaps(it) }
            }
        ) {
            overlapReject()
        }
        // VB/IB lama yang tidak lagi dirujuk hasil (geometry pecah).
        val liveVb = geomPlans.values.filter { !it.chunked }
            .map { it.vbOffset }.toSet()
        val liveIb = geomPlans.values.filter { !it.chunked }
            .map { it.ibOffset }.toSet()
        val orphanVb = geomPlans.values.filter { it.chunked }
            .map { it.vbOffset }.filter { it !in liveVb }.toSet()
        val orphanIb = geomPlans.values.filter { it.chunked }
            .map { it.ibOffset }.filter { it !in liveIb }.toSet()
        // Pointer asing ke rentang yang dipindah/dinolkan ditolak.
        class Guard(
            val range: Range,
            val allowed: MutableSet<Int>,
            val exactStartOk: Boolean = false
        )
        val guards = mutableListOf<Guard>()
        fun addGuard(
            start: Int, end: Int, allowed: Set<Int>,
            exactStartOk: Boolean = false
        ) {
            val existing = guards.firstOrNull {
                it.range.start == start && it.range.end == end &&
                    it.exactStartOk == exactStartOk
            }
            if (existing != null) {
                existing.allowed.addAll(allowed)
            } else {
                guards.add(
                    Guard(Range(start, end), allowed.toMutableSet(), exactStartOk)
                )
            }
        }
        for (plan in geomPlans.values) {
            if (plan.expandProp52) {
                // Data titik lama dipindah ke blok hasil
                // 64 byte; pointer asing ke rentang lama
                // ditolak seperti data chunk.
                addGuard(
                    plan.vertexDataOff,
                    plan.vertexDataOff + plan.vertexDataSize,
                    setOf(
                        plan.offset + 0x78, plan.vbOffset + 0x10,
                        plan.vbOffset + 0x20
                    )
                )
            }
            if (!plan.chunked) continue
            addGuard(
                plan.vertexDataOff, plan.vertexDataOff + plan.vertexDataSize,
                setOf(plan.offset + 0x78, plan.vbOffset + 0x10, plan.vbOffset + 0x20)
            )
            addGuard(
                plan.indexDataOff, plan.indexDataOff + plan.indexDataSize,
                setOf(plan.ibOffset + 0x10)
            )
            if (plan.vbOffset in orphanVb) {
                addGuard(
                    plan.vbOffset, plan.vbOffset + 0x80,
                    setOf(plan.offset + 0x18)
                )
            }
            if (plan.ibOffset in orphanIb) {
                addGuard(
                    plan.ibOffset, plan.ibOffset + 0x60,
                    setOf(plan.offset + 0x38)
                )
            }
        }
        for (mp in modelPlans) {
            val model = mp.ref
            val gcOrig = model.geometryOffsets.size
            addGuard(model.offset, model.offset + 0x30, emptySet(), true)
            val geomArrayOff = sysPtr(r, model.offset + 0x08, sys.size)
            addGuard(
                geomArrayOff, geomArrayOff + gcOrig * 8,
                setOf(model.offset + 0x08)
            )
            addGuard(
                model.boundsOffset,
                model.boundsOffset + boundsCount(gcOrig) * 0x20,
                setOf(model.offset + 0x18)
            )
            // v0.9.4: hoodie/boots ghost PC native satu
            // geometry: array geometry (1 pointer)
            // menumpang di separuh kedua alokasi
            // shader-index 16 byte (model+0x08 menunjuk
            // shaderIndex+8). Blok model lama diganti
            // blok baru dan dinolkan di hasil, jadi
            // alias persis ini aman; pointer asing lain
            // tetap ditolak.
            val geomAliasInShaderIndex = gcOrig == 1 &&
                geomArrayOff == model.shaderIndexOffset + 8
            addGuard(
                model.shaderIndexOffset,
                model.shaderIndexOffset + shaderIndexAllocSize(gcOrig),
                if (geomAliasInShaderIndex) {
                    setOf(model.offset + 0x20, model.offset + 0x08)
                } else {
                    setOf(model.offset + 0x20)
                }
            )
        }
        for (plan in geomPlans.values) {
            addGuard(
                plan.offset,
                plan.offset + plan.oldStructSize,
                setOf(plan.offset + 0x68), true
            )
            if (plan.boneIdsOffset != plan.offset + 0xa0) {
                addGuard(
                    plan.boneIdsOffset,
                    plan.boneIdsOffset + plan.boneCount * 2,
                    setOf(plan.offset + 0x68)
                )
            }
        }
        for (plan in shaderPlans) {
            if (plan.inserted > 0 || plan.filledEmpty) {
                val arrayOff = sysPtr(r, plan.ref.shaderOffset, sys.size)
                addGuard(
                    arrayOff, arrayOff + plan.ref.types.size * 0x10,
                    setOf(plan.ref.shaderOffset)
                )
            }
        }
        val allDataRanges = chunkedDataRanges + liveDataRanges
        o = 0
        while (o + 8 <= sys.size) {
            if (allDataRanges.none { o >= it.start && o < it.end }) {
                val v = r.u64(o)
                if (v >= Rsc7.SYSTEM_BASE && v < Rsc7.SYSTEM_BASE + sys.size) {
                    val target = (v - Rsc7.SYSTEM_BASE).toInt()
                    for (guard in guards) {
                        if (target >= guard.range.start &&
                            target < guard.range.end &&
                            !(guard.exactStartOk &&
                                target == guard.range.start) &&
                            o !in guard.allowed
                        ) {
                            reject(
                                "Pointer .ydd asing ke struktur yang " +
                                    "dikonversi, konversi ditolak.",
                                "Foreign .ydd pointer into converted " +
                                    "structure, conversion refused."
                            )
                        }
                    }
                }
            }
            o += 8
        }

        // ---- Alokasi data chunk: first-fit ruang lama + slack ----
        var chunkDataWithin256k = !anyChunked
        // v0.7.39: uppr_007_r.ydd (Kappa) system PC 2 MiB satu
        // page dan hampir penuh data vertex; data chunk tidak
        // muat di grid page 256 KiB pola Android, sehingga
        // hasil mempertahankan page raksasa lalu ditolak
        // verifikasi. Bila perlu system segment diperbesar
        // seminimal mungkin (kelipatan 256 KiB) agar data
        // chunk muat tanpa melintasi batas page.
        var grownSysSize = if (appendBase > sys.size) {
            (appendBase + 262143) / 262144 * 262144
        } else {
            sys.size
        }
        if (anyChunked) {
            class DataBlock(
                val size: Int,
                val alignment: Int,
                val assign: (Int) -> Unit
            )
            val blocks = mutableListOf<DataBlock>()
            for (plan in geomPlans.values) {
                if (!plan.chunked) continue
                for (chunk in plan.chunks) {
                    // Vertex data align 64 seperti semua contoh
                    // Android aman (feet v0.7.17 ada 4 chunk
                    // %64=16 dan tampilannya stretched).
                    blocks.add(
                        DataBlock(chunk.vertexBytes.size, 64) {
                            chunk.vertexDataOff = it
                        }
                    )
                    blocks.add(
                        DataBlock(chunk.indexBytes.size, 16) {
                            chunk.indexDataOff = it
                        }
                    )
                }
            }
            // Ruang bebas: alokasi vertex/index lama geometry pecah
            // (digabung bila tumpang tindih/berimpit) + slack ekor
            // sesudah blok struct baru.
            val freeSeed = chunkedDataRanges
                .map { Range(it.start, it.end) }.toMutableList()
            if (appendBase < grownSysSize) {
                freeSeed.add(Range(appendBase, grownSysSize))
            }
            freeSeed.sortBy { it.start }
            var merged = mutableListOf<Range>()
            for (range in freeSeed) {
                val last = merged.lastOrNull()
                if (last != null && range.start <= last.end) {
                    if (range.end > last.end) {
                        merged[merged.lastIndex] = Range(last.start, range.end)
                    }
                } else {
                    merged.add(range)
                }
            }
            val originalBoundaries = mutableListOf<Int>()
            var acc = 0
            for (size in pageSizesFromFlags(parts.systemFlags)) {
                acc += size
                originalBoundaries.add(acc)
            }
            // Batas grid 256 KiB untuk repack page system pola
            // Android asli; data chunk tidak melintasinya.
            val gridBoundaries = mutableListOf<Int>()
            var grid = 262144
            while (grid < grownSysSize) {
                gridBoundaries.add(grid)
                grid += 262144
            }
            fun tryAllocate(
                avoidPageCrossing: Boolean,
                pageBoundaries: List<Int>
            ): Boolean {
                val regions = merged.map { Range(it.start, it.end) }
                    .toMutableList()
                val assignments = IntArray(blocks.size) { -1 }
                // Blok terbesar dulu agar first-fit tidak terfragmentasi.
                val order = blocks.indices.sortedByDescending {
                    blocks[it].size
                }
                for (bi in order) {
                    val size = blocks[bi].size
                    var placed = -1
                    var regionIndex = -1
                    val alignment = blocks[bi].alignment
                    fun alignTo(v: Int): Int =
                        (v + alignment - 1) / alignment * alignment
                    for ((ri, region) in regions.withIndex()) {
                        var candidate = alignTo(region.start)
                        while (candidate + size <= region.end) {
                            val boundary = pageBoundaries.firstOrNull {
                                it > candidate
                            }
                            if (avoidPageCrossing && boundary != null &&
                                candidate + size > boundary
                            ) {
                                candidate = alignTo(boundary)
                                continue
                            }
                            break
                        }
                        if (candidate + size <= region.end) {
                            placed = candidate
                            regionIndex = ri
                            break
                        }
                    }
                    if (placed < 0) return false
                    assignments[bi] = placed
                    val region = regions.removeAt(regionIndex)
                    if (placed > region.start) {
                        regions.add(regionIndex, Range(region.start, placed))
                    }
                    if (placed + size < region.end) {
                        regions.add(
                            if (placed > region.start) regionIndex + 1
                            else regionIndex,
                            Range(placed + size, region.end)
                        )
                    }
                }
                blocks.forEachIndexed { i, block ->
                    block.assign(assignments[i])
                }
                return true
            }
            if (tryAllocate(true, gridBoundaries)) {
                chunkDataWithin256k = true
            } else if ((pageSizesFromFlags(parts.systemFlags)
                    .any { it > 262144 } || appendBase > sys.size) &&
                run {
                    // Perbesar system segment seminimal mungkin
                    // sampai data chunk muat di grid 256 KiB.
                    val baseMerged = merged.map {
                        Range(it.start, it.end)
                    }
                    var extra = grownSysSize - sys.size + 262144
                    var fitted = false
                    while (!fitted && extra <= 262144 * 32) {
                        merged = baseMerged.map {
                            Range(it.start, it.end)
                        }.toMutableList()
                        val tail = merged.lastOrNull()
                        if (tail != null && tail.end >= grownSysSize) {
                            merged[merged.lastIndex] =
                                Range(tail.start, sys.size + extra)
                        } else {
                            merged.add(
                                Range(
                                    maxOf(appendBase, sys.size),
                                    sys.size + extra
                                )
                            )
                        }
                        val gridExt = mutableListOf<Int>()
                        var g = 262144
                        while (g < sys.size + extra) {
                            gridExt.add(g)
                            g += 262144
                        }
                        if (tryAllocate(true, gridExt) &&
                            splitPageLayout(sys.size + extra) != null
                        ) {
                            grownSysSize = sys.size + extra
                            fitted = true
                        }
                        extra += 262144
                    }
                    fitted
                }
            ) {
                chunkDataWithin256k = true
            } else if (!tryAllocate(true, originalBoundaries) &&
                !tryAllocate(false, originalBoundaries)
            ) {
                reject(
                    "Data vertex/index hasil pecah .ydd tidak muat di " +
                        "alokasi lama + slack system segment asli, " +
                        "konversi ditolak.",
                    "Split .ydd vertex/index data does not fit the old " +
                        "allocations plus original system segment slack, " +
                        "conversion refused."
                )
            }
        }

        // ---- Isi blok geometry/model baru ----
        for (plan in geomPlans.values) {
            if (plan.chunked) {
                for (chunk in plan.chunks) {
                    val geom = chunkGeomBlocks.getValue(chunk).bytes
                    sys.copyInto(geom, 0, plan.offset, plan.offset + 0xa0)
                    sys.copyInto(
                        geom, 0xa0, plan.boneIdsOffset,
                        plan.boneIdsOffset + plan.boneCount * 2
                    )
                    val gw = BinWriter(geom)
                    gw.u64(0x18, Rsc7.SYSTEM_BASE + chunk.vbOff)
                    gw.u64(0x38, Rsc7.SYSTEM_BASE + chunk.ibOff)
                    gw.u32(0x58, chunk.indexCount)
                    gw.u32(0x5c, chunk.indexCount / 3)
                    gw.u16(0x60, chunk.vertexCount)
                    gw.u64(0x68, Rsc7.SYSTEM_BASE + chunk.geometryOff + 0xa0)
                    gw.u64(0x78, Rsc7.SYSTEM_BASE + chunk.vertexDataOff)
                    val vb = chunkVbBlocks.getValue(chunk).bytes
                    sys.copyInto(vb, 0, plan.vbOffset, plan.vbOffset + 0x80)
                    val vw = BinWriter(vb)
                    vw.u64(0x10, Rsc7.SYSTEM_BASE + chunk.vertexDataOff)
                    vw.u64(0x18, chunk.vertexCount.toLong())
                    vw.u64(0x20, Rsc7.SYSTEM_BASE + chunk.vertexDataOff)
                    val declBlock = chunkDeclBlocks.getValue(chunk)
                    // Decl hanya 16 byte pertama (identik PC dan
                    // Android asli); byte +0x10.. bukan bagian decl
                    // melainkan apa pun yang kebetulan sesudahnya di
                    // file asli, jadi blok 0x20 diisi decl PC + nol,
                    // bukan salinan template (rambut v0.7.26).
                    if (plan.declOffset >= 0 &&
                        plan.declOffset + 16 <= sys.size
                    ) {
                        sys.copyInto(
                            declBlock.bytes, 0,
                            plan.declOffset, plan.declOffset + 16
                        )
                    }
                    vw.u64(0x30, Rsc7.SYSTEM_BASE + declBlock.offset)
                    val ib = chunkIbBlocks.getValue(chunk).bytes
                    sys.copyInto(ib, 0, plan.ibOffset, plan.ibOffset + 0x60)
                    val iw = BinWriter(ib)
                    iw.u64(0x08, chunk.indexCount.toLong())
                    iw.u64(0x10, Rsc7.SYSTEM_BASE + chunk.indexDataOff)
                }
            } else {
                val geom = geomBlocks.getValue(plan.offset).bytes
                sys.copyInto(geom, 0, plan.offset, plan.offset + 0xa0)
                sys.copyInto(
                    geom, 0xa0, plan.boneIdsOffset,
                    plan.boneIdsOffset + plan.boneCount * 2
                )
                val gw = BinWriter(geom)
                gw.u64(0x68, Rsc7.SYSTEM_BASE + plan.newGeometryOff + 0xa0)
                if (plan.expandProp52) {
                    gw.u16(0x70, 64)
                }
                gw.u64(
                    0x78,
                    Rsc7.SYSTEM_BASE + plan.resultVertexDataOff
                )
            }
        }
        for (mp in modelPlans) {
            val model = mp.ref
            val gcOrig = model.geometryOffsets.size
            val gcNew = mp.resultCount
            val geomArrayRel = 0x30 + gcNew * 8
            val boundsRel = geomArrayRel + gcNew * 8
            val bCount = boundsCount(gcNew)
            val block = mp.block!!
            val bw = BinWriter(block)
            sys.copyInto(block, 0, model.offset, model.offset + 0x30)
            // Area shader-index gcNew*8 byte di +0x30 tetap nol:
            // byte PC tidak disalin (feet geometry ke-3 sampah
            // 07..cdcd), index tiap geometry hasil = 0.
            // v0.7.69: pengecualian prop dua geometry/dua
            // shader tanpa skeleton (helm Nexx): index PC
            // ditulis per slot 8 byte geometry hasil seperti
            // file Android asli, chunk mewarisi index
            // geometry asalnya.
            var resultIndex = 0
            val perResultBounds = mutableListOf<FloatArray>()
            val origBounds = (0 until boundsCount(gcOrig)).map { b ->
                FloatArray(8) {
                    f32(r, model.boundsOffset + b * 0x20 + it * 4)
                }
            }
            mp.geoms.forEachIndexed { geomIndex, plan ->
                if (plan.chunked) {
                    for (chunk in plan.chunks) {
                        propShaderIndices?.getOrNull(geomIndex)?.let {
                            bw.u16(0x30 + resultIndex * 8, it)
                        }
                        bw.u64(
                            geomArrayRel + resultIndex * 8,
                            Rsc7.SYSTEM_BASE + chunk.geometryOff
                        )
                        perResultBounds.add(chunk.bounds)
                        resultIndex++
                    }
                } else {
                    propShaderIndices?.getOrNull(geomIndex)?.let {
                        bw.u16(0x30 + resultIndex * 8, it)
                    }
                    bw.u64(
                        geomArrayRel + resultIndex * 8,
                        Rsc7.SYSTEM_BASE + plan.newGeometryOff
                    )
                    val fallback = if (gcOrig > 1) {
                        origBounds[geomIndex + 1]
                    } else {
                        origBounds[0]
                    }
                    perResultBounds.add(
                        plan.singleBounds ?: floatArrayOf(
                            fallback[0], fallback[1], fallback[2], fallback[0],
                            fallback[4], fallback[5], fallback[6], fallback[4]
                        )
                    )
                    resultIndex++
                }
            }
            val preserveOriginalBounds =
                mp.geoms.none { it.chunked } &&
                    mp.geoms.any { it.singleBounds == null }
            if (preserveOriginalBounds) {
                if (origBounds.any { !validBounds(it) }) {
                    reject(
                        "Bounds model .ydd tidak masuk akal, konversi ditolak.",
                        "Implausible .ydd model bounds, conversion refused."
                    )
                }
                for (b in 0 until bCount) {
                    val src = model.boundsOffset + b * 0x20
                    sys.copyInto(
                        block, boundsRel + b * 0x20, src, src + 0x20
                    )
                    bw.u32(boundsRel + b * 0x20 + 0x0C, r.u32(src))
                    bw.u32(boundsRel + b * 0x20 + 0x1C, r.u32(src + 0x10))
                }
            } else {
                if (perResultBounds.any { !validBounds(it) }) {
                    reject(
                        "Bounds geometry .ydd hasil konversi tidak masuk akal, konversi ditolak.",
                        "Implausible converted .ydd geometry bounds, conversion refused."
                    )
                }
                val overall = floatArrayOf(
                    perResultBounds.minOf { it[0] },
                    perResultBounds.minOf { it[1] },
                    perResultBounds.minOf { it[2] },
                    perResultBounds.minOf { it[0] },
                    perResultBounds.maxOf { it[4] },
                    perResultBounds.maxOf { it[5] },
                    perResultBounds.maxOf { it[6] },
                    perResultBounds.maxOf { it[4] }
                )
                fun writeBounds(at: Int, values: FloatArray) {
                    for (i in 0 until 8) {
                        bw.u32(at + i * 4, values[i].toBits())
                    }
                }
                writeBounds(boundsRel, overall)
                if (gcNew > 1) {
                    perResultBounds.forEachIndexed { i, values ->
                        writeBounds(boundsRel + (i + 1) * 0x20, values)
                    }
                }
            }
            // Jumlah geometry di header: +0x10, dan +0x12/+0x2e
            // yang terbukti sama dengan jumlah geometry di fixture
            // (uppr 2, feet PC 3, lowr/feet asli 1).
            for (field in intArrayOf(0x10, 0x12, 0x2e)) {
                if (r.u16(model.offset + field) == gcOrig) {
                    bw.u16(field, gcNew)
                }
            }
            bw.u64(0x08, Rsc7.SYSTEM_BASE + mp.newModelOff + geomArrayRel)
            bw.u64(0x18, Rsc7.SYSTEM_BASE + mp.newModelOff + boundsRel)
            bw.u64(0x20, Rsc7.SYSTEM_BASE + mp.newModelOff + 0x30)
        }

        // ---- Segment system baru ----
        // Repack deklarasi page ke <= 256 KiB bila page asli ada
        // yang lebih besar, data chunk muat tanpa melintasi batas
        // 256 KiB, dan data/struktur hidup lama juga tidak
        // melintasinya. Offset tidak berubah; PagesInfo di bawah
        // mengikuti jumlah page baru.
        fun crosses256k(range: Range): Boolean =
            range.end > range.start &&
                range.start / 262144 != (range.end - 1) / 262144
        val splitLayout = if (chunkDataWithin256k &&
            // v0.7.81: system hasil perbesaran (helm Shark:
            // system asli 144 KiB hampir penuh, blok baru
            // melewati ekornya) juga memakai layout page
            // <= 256 KiB walau page aslinya tidak raksasa;
            // pemeriksaan lintasan di bawah tetap berlaku.
            (pageSizesFromFlags(parts.systemFlags)
                .any { it > 262144 } ||
                grownSysSize > sys.size) &&
            liveDataRanges.none { crosses256k(it) } &&
            structRanges.none { crosses256k(it) } &&
            appended.none {
                crosses256k(Range(it.offset, it.offset + it.bytes.size))
            }
        ) {
            splitPageLayout(grownSysSize)
        } else {
            null
        }
        val sysLayout = if (grownSysSize > sys.size) {
            splitLayout ?: reject(
                "Page layout system .ydd hasil perbesaran tidak " +
                    "dapat dibuat, konversi ditolak.",
                "Enlarged .ydd system page layout cannot be " +
                    "built, conversion refused."
            )
        } else if (appendBase <= sys.size) {
            splitLayout ?: layoutFromFlags(parts.systemFlags)
        } else choosePageLayout(appendBase, parts.systemFlags)
            ?: reject(
                "Page layout system .ydd tidak dapat dibuat setara file asli, konversi ditolak.",
                "Equivalent .ydd system page layout cannot be built, conversion refused."
            )
        val newSys = ByteArray(sysLayout.size)
        val sysCopy = minOf(sysExtent ?: sys.size, sysLayout.size)
        sys.copyInto(newSys, 0, 0, sysCopy)
        for (block in appended) {
            block.bytes.copyInto(newSys, block.offset)
        }
        // Data chunk ke alokasi hasil first-fit.
        for (plan in geomPlans.values) {
            if (!plan.chunked) continue
            for (chunk in plan.chunks) {
                chunk.vertexBytes.copyInto(newSys, chunk.vertexDataOff)
                chunk.indexBytes.copyInto(newSys, chunk.indexDataOff)
            }
        }
        // Nolkan sisa alokasi vertex/index lama yang tidak tertimpa
        // data hasil. Bukti rambut v0.7.22: deduplikasi membuat
        // data hasil jauh lebih kecil dari alokasi lama, sisa byte
        // vertex PC tertinggal di segment dan game crash Invalid
        // fixup ptr persis nilai qword sisa itu (0x43f4... di
        // offset tak sejajar dalam alokasi lama). v0.7.21 tanpa
        // deduplikasi menimpa hampir seluruh alokasi sehingga
        // tidak crash. Rentang hasil tidak disentuh.
        run {
            val keep = mutableListOf<Range>()
            for (plan in geomPlans.values) {
                if (!plan.chunked) continue
                for (chunk in plan.chunks) {
                    keep.add(
                        Range(
                            chunk.vertexDataOff,
                            chunk.vertexDataOff + chunk.vertexBytes.size
                        )
                    )
                    keep.add(
                        Range(
                            chunk.indexDataOff,
                            chunk.indexDataOff + chunk.indexBytes.size
                        )
                    )
                }
            }
            for (range in chunkedDataRanges) {
                var pos = range.start
                val sorted = keep.filter { it.overlaps(range) }
                    .sortedBy { it.start }
                for (k in sorted) {
                    if (k.start > pos) {
                        newSys.fill(0, pos, minOf(k.start, range.end))
                    }
                    pos = maxOf(pos, k.end)
                }
                if (pos < range.end) newSys.fill(0, pos, range.end)
            }
        }
        // Blend geometry kecil layout dikenal dipermutasi di tempat
        // (sekali per rentang data bila VB dipakai bersama).
        val permutedRanges = HashSet<Int>()
        for (plan in geomPlans.values) {
            if (plan.chunked || !plan.knownLayout) continue
            if (!permutedRanges.add(plan.vertexDataOff)) continue
            val whiteCornerFixes = whiteCornerVertexFixes(
                newSys, plan.vertexDataOff,
                plan.vertexCount, plan.stride
            )
            for (v in 0 until plan.vertexCount) {
                val off = plan.vertexDataOff + v * plan.stride
                permuteBlendVertex(newSys, off, newSys, off)
                whiteCornerFixes[v]?.copyInto(newSys, off + 32)
                normalizeWhiteColour0(newSys, off, plan.stride)
            }
        }
        // Rentang data hasil: dikecualikan dari scan vtable/
        // relokasi/0xcdcd agar byte vertex/index tidak diubah.
        val resultDataRanges = mutableListOf<Range>()
        for (plan in geomPlans.values) {
            if (plan.chunked) {
                for (chunk in plan.chunks) {
                    resultDataRanges.add(
                        Range(
                            chunk.vertexDataOff,
                            chunk.vertexDataOff + chunk.vertexBytes.size
                        )
                    )
                    resultDataRanges.add(
                        Range(
                            chunk.indexDataOff,
                            chunk.indexDataOff + chunk.indexBytes.size
                        )
                    )
                }
            } else {
                resultDataRanges.add(
                    Range(
                        plan.resultVertexDataOff,
                        plan.resultVertexDataOff +
                            plan.vertexCount * plan.resultStride
                    )
                )
                resultDataRanges.add(
                    Range(
                        plan.indexDataOff,
                        plan.indexDataOff + plan.indexDataSize
                    )
                )
            }
        }
        fun inResultData(off: Int): Boolean =
            resultDataRanges.any { off >= it.start && off < it.end }
        val nr = BinReader(newSys)
        val nw = BinWriter(newSys)
        // Vtable PC -> Android di seluruh segment (di luar data).
        o = 0
        while (o + 8 <= newSys.size) {
            if (!inResultData(o)) {
                val mapped = vtableMap[nr.u64(o)]
                if (mapped != null) nw.u64(o, mapped)
            }
            o += 8
        }
        // Vertex buffer Android mengisi pointer data +0x10.
        for (off in vertexBuffers) {
            if (off in orphanVb) continue
            if (nr.u64(off + 0x10) == 0L) {
                nw.u64(off + 0x10, nr.u64(off + 0x20))
            }
        }
        // v0.7.82: vertex buffer + declaration geometry
        // prop 52 byte yang diperluas mengikuti pola
        // asli Android 64 byte dan data hasil baru.
        for (plan in geomPlans.values) {
            if (!plan.expandProp52) continue
            val ptr = Rsc7.SYSTEM_BASE + plan.expandedDataOff
            nw.u64(plan.vbOffset + 0x08, 64L)
            nw.u64(plan.vbOffset + 0x10, ptr)
            nw.u64(plan.vbOffset + 0x20, ptr)
            PROP_DECLARATION_64.copyInto(newSys, plan.declOffset)
        }
        for (off in shaderGroups) {
            if (nr.u64(off + 0x48) == 0xcdcdcdcdcdcdcdcdUL.toLong()) {
                nw.u64(off + 0x48, 0L)
            }
            // v0.7.83: angka ukuran kelompok bahan +0x30
            // mengikuti pola asli Android berdasarkan
            // jumlah bahan (satu bahan 8, dua bahan 11;
            // 340/340 contoh asli, Nexx tampil 11,
            // pakaian terbukti 8). File PC native Shark
            // tertulis 4 sehingga modelnya tidak
            // digambar tanpa crash. Hanya kelompok
            // dengan jumlah/kapasitas bahan 1-2 dan
            // array bahan sah yang ditulis; yang sudah
            // benar tidak berubah byte-nya.
            if (off + 0x38 <= newSys.size) {
                val shaderCount = nr.u16(off + 0x18)
                val shaderArray = optSysPtr(nr, off + 0x10, newSys.size)
                if (shaderCount in 1..2 &&
                    nr.u16(off + 0x1a) == shaderCount &&
                    shaderArray != null &&
                    shaderArray + shaderCount * 8 <= newSys.size &&
                    (0 until shaderCount).all {
                        optSysPtr(
                            nr, shaderArray + it * 8, newSys.size
                        ) != null
                    }
                ) {
                    nw.u16(
                        off + 0x30,
                        if (shaderCount == 1) 8 else 11
                    )
                }
            }
        }
        // Pointer ke model/geometry lama -> blok Android baru.
        val relocations = HashMap<Long, Long>()
        for (mp in modelPlans) {
            relocations[Rsc7.SYSTEM_BASE + mp.ref.offset] =
                Rsc7.SYSTEM_BASE + mp.newModelOff
        }
        for (plan in geomPlans.values) {
            val target = if (plan.chunked) {
                plan.chunks.first().geometryOff
            } else {
                plan.newGeometryOff
            }
            relocations[Rsc7.SYSTEM_BASE + plan.offset] =
                Rsc7.SYSTEM_BASE + target
        }
        o = 0
        while (o + 8 <= newSys.size) {
            if (!inResultData(o)) {
                val target = relocations[nr.u64(o)]
                if (target != null) nw.u64(o, target)
            }
            o += 8
        }
        // Nolkan seluruh isi blok lama (bukan hanya vtable):
        // model + array geometry + bounds + shader-index lama,
        // geometry lama (+ bone id), VB/IB yatim, array parameter
        // shader lama yang diganti.
        val zeroRanges = mutableListOf<Range>()
        for (mp in modelPlans) {
            val model = mp.ref
            val gcOrig = model.geometryOffsets.size
            zeroRanges.add(Range(model.offset, model.offset + 0x30))
            val geomArrayOff = sysPtr(r, model.offset + 0x08, sys.size)
            zeroRanges.add(Range(geomArrayOff, geomArrayOff + gcOrig * 8))
            zeroRanges.add(
                Range(
                    model.boundsOffset,
                    model.boundsOffset + boundsCount(gcOrig) * 0x20
                )
            )
            zeroRanges.add(
                Range(
                    model.shaderIndexOffset,
                    model.shaderIndexOffset + shaderIndexAllocSize(gcOrig)
                )
            )
        }
        for (plan in geomPlans.values) {
            zeroRanges.add(
                Range(
                    plan.offset,
                    plan.offset + plan.oldStructSize
                )
            )
            if (plan.boneIdsOffset != plan.offset + 0xa0) {
                zeroRanges.add(
                    Range(
                        plan.boneIdsOffset,
                        plan.boneIdsOffset + plan.boneCount * 2
                    )
                )
            }
            if (plan.expandProp52) {
                // Sisa data titik PC 52 byte lama dinolkan
                // agar tidak ada byte mirip pointer
                // tertinggal di segment hasil.
                zeroRanges.add(
                    Range(
                        plan.vertexDataOff,
                        plan.vertexDataOff + plan.vertexDataSize
                    )
                )
            }
        }
        for (off in orphanVb) zeroRanges.add(Range(off, off + 0x80))
        for (off in orphanIb) zeroRanges.add(Range(off, off + 0x60))
        for (plan in shaderPlans) {
            if (plan.inserted > 0 || plan.filledEmpty) {
                val arrayOff = sysPtr(r, plan.ref.shaderOffset, sys.size)
                zeroRanges.add(
                    Range(arrayOff, arrayOff + plan.ref.types.size * 0x10)
                )
            }
        }
        for (range in zeroRanges) {
            newSys.fill(0, range.start, minOf(range.end, newSys.size))
        }

        // Shader: array baru, count, field ukuran template, hash.
        for (plan in shaderPlans) {
            // v0.7.45: timpa z,w vektor 0xbb01 di tempat.
            for (param in plan.params) {
                val zw = param.patchZw ?: continue
                val vecOff = (param.oldValue -
                    Rsc7.SYSTEM_BASE).toInt()
                if (vecOff in 0 until newSys.size - 16) {
                    zw.copyInto(newSys, vecOff + 8)
                }
            }
            val shaderOff = plan.ref.shaderOffset
            if (plan.newArrayOff >= 0) {
                nw.u64(shaderOff, Rsc7.SYSTEM_BASE + plan.newArrayOff)
                val textureCount = plan.params.count { it.type and 0xFFL == 0L }
                nw.u8(shaderOff + 0x10, plan.params.size)
                nw.u8(shaderOff + 0x27, textureCount)
                if (!plan.useTemplate) {
                    nw.u16(
                        shaderOff + 0x14,
                        nr.u16(shaderOff + 0x14) + plan.inserted * 16
                    )
                    // Sisipan placeholder ENVEFF menambah 16 lagi di
                    // +0x16 (feet 400 -> 448 template; lowr tanpa
                    // ENVEFF 544 -> 560 hanya dari slot 0x200).
                    // v0.7.50: shader ped asli juga +16 ekstra
                    // (400 -> 432); dihitung di rencana shader.
                    nw.u16(
                        shaderOff + 0x16,
                        nr.u16(shaderOff + 0x16) + plan.inserted * 16 +
                            plan.size16Extra
                    )
                }
            }
            if (plan.useTemplate && template != null &&
                plan.templateShader != null
            ) {
                // Field ukuran shader persis template Android
                // (feet +0x14=352, +0x16=448; bukan 432 hasil
                // penjumlahan per slot sisipan).
                val tReader = BinReader(template.parsed.parts.system)
                val tShaderOff = plan.templateShader.shaderOffset
                nw.u16(shaderOff + 0x14, tReader.u16(tShaderOff + 0x14))
                nw.u16(shaderOff + 0x16, tReader.u16(tShaderOff + 0x16))
            }
            // v0.7.70: bahan kedua prop dua bahan yang file
            // aslinya satu bahan: field struct shader
            // +0x08..+0x2f (hash jenis, pasangan hash,
            // jumlah parameter, field ukuran, byte jenis)
            // disalin persis bahan template; pointer array
            // parameter +0x00 dan isi parameter tetap
            // milik mod. Jumlah parameter/tekstur hasil
            // sama template karena susunan tipenya sama
            // persis (gerbang rencana shader).
            if (plan.adoptTemplateKind && template != null &&
                plan.templateShader != null
            ) {
                val tSys = template.parsed.parts.system
                val tShaderOff = plan.templateShader.shaderOffset
                // v0.7.71: byte bucket alpha mod asli
                // disimpan sebelum struct ditimpa template,
                // lalu dikembalikan (lihat kepala file).
                val alphaBucket = nr.u8(shaderOff + 0x11)
                val alphaBucketMask = nr.u8(shaderOff + 0x20)
                tSys.copyOfRange(tShaderOff + 0x08, tShaderOff + 0x30)
                    .copyInto(newSys, shaderOff + 0x08)
                nw.u8(shaderOff + 0x11, alphaBucket)
                nw.u8(shaderOff + 0x20, alphaBucketMask)
            }
            // v0.7.61: hash shader hanya di shader+0x08.
            // Menulis group+0x58 menimpa struct lain bila
            // shader tidak inline di group+0x50 (helm Nexx:
            // placeholder diffuse, crash Invalid fixup
            // ptr=hash). Bila inline, shader+0x08 memang
            // alamat yang sama, hasil lama tidak berubah.
            val pcGroupHash = nr.u64(shaderOff + 0x08)
            val variant = SHADER_VARIANT_MAP[pcGroupHash]
            if (!plan.keepSimpleShader && template != null &&
                plan.templateGroupHash != 0L &&
                plan.templateGroupHash != pcGroupHash
            ) {
                plan.templateShader?.let { tShader ->
                    val tReader = BinReader(template.parsed.parts.system)
                    nw.u64(shaderOff + 0x08, tReader.u64(tShader.shaderOffset + 0x08))
                    nw.u32(shaderOff + 0x18, tReader.u32(tShader.shaderOffset + 0x18))
                }
            } else if (variant != null && !plan.pedUtuh &&
                // v0.7.81: bahan yang jenisnya disamakan ke
                // template (helm Shark bahan pertama) hash-nya
                // wajib tetap persis template, bukan varian.
                !plan.adoptTemplateKind &&
                plan.ref.indexInGroup == 0 &&
                // v0.7.61: hash template yang sudah sama
                // dengan PC dipertahankan persis template
                // (helm Nexx: template 0x34d90761, parameter
                // template tanpa ENVEFF; varian ped+ENVEFF
                // hanya untuk keepSimple/tanpa template yang
                // parameternya memang disisipi 0x600).
                (plan.keepSimpleShader || !plan.useTemplate)
            ) {
                // Varian hash hanya shader pertama group;
                // shader kedua hash-nya sendiri, dan pola ped
                // utuh hash aslinya dipertahankan seperti
                // file Android backup.
                nw.u64(shaderOff + 0x08, variant.first)
                nw.u32(shaderOff + 0x18, variant.second.toInt())
            }
        }

        // Drawable: sentinel NaN Android, delta bounds template,
        // akhiran nama ".#dd" template.
        for (off in parsed.drawableOffsets) {
            // Drawable Android asli: +0xa0 menunjuk array LOD yang
            // sama dengan +0x50 (rambut/pakaian asli). Mod rambut
            // PC mengosongkannya; isi mengikuti pola Android.
            if (nr.u64(off + 0xa0) == 0L && nr.u64(off + 0x50) != 0L) {
                nw.u64(off + 0xa0, nr.u64(off + 0x50))
            }
            for (field in intArrayOf(0x3C, 0x4C)) {
                if (nr.u32(off + field) == 0xFFC00000.toInt()) {
                    nw.u32(off + field, 0x7F800001)
                }
            }
            val delta = template?.drawableBoundsDelta
            if (delta != null && delta.any { it != 0f }) {
                for (axis in 0 until 3) {
                    val center = f32(nr, off + 0x20 + axis * 4)
                    if (center.isFinite()) {
                        nw.u32(
                            off + 0x20 + axis * 4,
                            (center + delta[axis]).toBits()
                        )
                    }
                    for (base in intArrayOf(0x30, 0x40)) {
                        val v = f32(nr, off + base + axis * 4)
                        if (v.isFinite()) {
                            nw.u32(
                                off + base + axis * 4,
                                (v + delta[axis]).toBits()
                            )
                        }
                    }
                }
            }
            template?.drawableField9a?.let { field9a ->
                if (off + 0x9c <= newSys.size) nw.u16(off + 0x9a, field9a)
            }
            // v0.7.66: nama model prop + hash dictionary
            // mengikuti file asli (satu drawable saja,
            // gerbangnya di propRenameName).
            if (propRenameName != null && propRenameHash != null &&
                propNameBlockOff >= 0
            ) {
                nw.u64(off + 0xa8, Rsc7.SYSTEM_BASE + propNameBlockOff)
                optSysPtr(nr, 0x20, newSys.size)?.let { hashOff ->
                    if (hashOff + 4 <= newSys.size) {
                        nw.u32(hashOff, propRenameHash)
                    }
                }
            }
            if (template?.drawableName?.endsWith(".#dd") == true) {
                val nameOff = optSysPtr(nr, off + 0xa8, newSys.size)
                if (nameOff != null) {
                    val name = try {
                        nr.cString(nameOff, newSys.size)
                    } catch (_: Throwable) { null }
                    if (name != null && !name.endsWith(".#dd")) {
                        val end = nameOff + name.length
                        if (end + 5 <= newSys.size &&
                            (end + 1 until end + 5).all {
                                newSys[it] == 0xCD.toByte() ||
                                    newSys[it] == 0.toByte()
                            }
                        ) {
                            ".#dd".toByteArray(Charsets.UTF_8)
                                .copyInto(newSys, end)
                            newSys[end + 4] = 0
                        }
                    }
                }
            }
        }

        // ---- Graphics: susutkan ke kebutuhan tekstur terpakai ----
        // Urutan penempatan mengikuti template bila ada (offset
        // data template), selain itu urutan offset PC. Tekstur
        // tidak melintasi batas page.
        val placementOrder = if (template != null) {
            texPlans.sortedWith(
                compareBy<TexPlan> {
                    it.templateTex?.dataOffset ?: Int.MAX_VALUE
                }.thenBy { it.tex.dataOffset }
            )
        } else {
            texPlans.sortedBy { it.tex.dataOffset }
        }
        fun placeTextures(pageSizes: List<Int>): Pair<Int, Boolean> {
            val boundaries = mutableListOf<Int>()
            var acc = 0
            for (size in pageSizes) {
                acc += size
                boundaries.add(acc)
            }
            val largest = pageSizes.maxOrNull() ?: 0
            var pos = 0
            var crosses = false
            for (plan in placementOrder) {
                pos = (pos + 255) and 255.inv()
                while (true) {
                    val boundary = boundaries.firstOrNull { it > pos }
                        ?: break
                    if (pos + plan.data.size <= boundary) break
                    if (plan.data.size <= largest) {
                        // Lompat ke page berikutnya yang memuatnya;
                        // bila tidak ada, penempatan melampaui
                        // segment dan layout ditolak pemanggil.
                        val next = boundaries.firstOrNull {
                            it > boundary &&
                                boundary + plan.data.size <= it
                        }
                        if (next == null && boundary >= acc) break
                        pos = boundary
                        if (pos >= acc) break
                    } else {
                        crosses = true
                        break
                    }
                }
                val boundary = boundaries.firstOrNull { it > pos }
                if (boundary != null && pos + plan.data.size > boundary) {
                    crosses = true
                }
                plan.newDataOffset = pos
                pos += plan.data.size
            }
            return pos to crosses
        }
        val gfxLayout: PageLayout
        if (texPlans.isEmpty()) {
            gfxLayout = layoutFromFlags(parts.graphicsFlags)
            placeTextures(gfxLayout.pageSizes)
        } else {
            var chosen: PageLayout? = null
            // Layout graphics template Android asli didahulukan:
            // feet 256 KiB satu page, lowr 512+256 KiB, persis
            // file asli tujuan, bukan segment PC raksasa.
            if (template != null) {
                val candidate =
                    layoutFromFlags(template.parsed.parts.graphicsFlags)
                val (need, crosses) = placeTextures(candidate.pageSizes)
                if (need <= candidate.size && !crosses) {
                    chosen = candidate
                }
            }
            if (chosen == null) {
                val sumSizes = texPlans.sumOf { it.data.size }
                var singlePage = 8192
                while (singlePage < sumSizes + 256 * texPlans.size) {
                    singlePage = singlePage shl 1
                }
                val cap = maxOf(parts.graphics.size, singlePage)
                val candidates = allPageLayouts(4, cap).toMutableList()
                candidates.add(layoutFromFlags(parts.graphicsFlags))
                // v0.7.86: hanya layout yang lolos verifikasi
                // page map hasil yang boleh dipilih (sama
                // dengan layout asli PC/template, atau tiap
                // page 8-256 KiB). Sebelumnya layout page
                // 1 MiB terpilih karena totalnya sama dan
                // page-nya lebih sedikit, lalu hasil
                // ditolak verifikasi sendiri (uppr_009).
                val origGfxPages = pageSizesFromFlags(
                    parts.graphicsFlags
                )
                val templateGfxPages = template?.let {
                    pageSizesFromFlags(
                        it.parsed.parts.graphicsFlags
                    )
                }
                fun layoutAcceptable(candidate: PageLayout): Boolean =
                    candidate.pageSizes == origGfxPages ||
                        candidate.pageSizes == templateGfxPages ||
                        (candidate.pageSizes.size <= 64 &&
                            candidate.pageSizes.all {
                                it in 8192..262144
                            })
                val acceptable = candidates.filter {
                    layoutAcceptable(it)
                }.toMutableList()
                // Cadangan layout pecah <=256 KiB bila belum
                // ada layout yang dapat diterima yang muat
                // (tekstur tertanam banyak, total besar).
                if (acceptable.none { candidate ->
                        candidate.size >= sumSizes &&
                            placeTextures(candidate.pageSizes)
                                .let { (need, crosses) ->
                                    need <= candidate.size && !crosses
                                }
                    }
                ) {
                    var splitSize =
                        (sumSizes + 8191) / 8192 * 8192
                    while (splitSize <= cap) {
                        splitPageLayout(splitSize)?.let {
                            acceptable.add(it)
                        }
                        splitSize += 8192
                    }
                }
                var best: PageLayout? = null
                for (candidate in acceptable) {
                    if (candidate.size < sumSizes) continue
                    val (need, crosses) = placeTextures(candidate.pageSizes)
                    if (need > candidate.size || crosses) continue
                    val current = best
                    if (current == null ||
                        candidate.size < current.size ||
                        (candidate.size == current.size &&
                            candidate.pageSizes.size <
                            current.pageSizes.size)
                    ) {
                        best = candidate
                    }
                }
                chosen = best ?: reject(
                    "Page layout graphics .ydd setara Android tidak dapat dibuat, konversi ditolak.",
                    "Android-equivalent .ydd graphics page layout cannot be built, conversion refused."
                )
            }
            gfxLayout = chosen
            val (need, crosses) = placeTextures(gfxLayout.pageSizes)
            if (need > gfxLayout.size || crosses) {
                reject(
                    "Tekstur tertanam .ydd tidak muat tanpa melintasi page graphics.",
                    "Embedded .ydd textures do not fit without crossing a graphics page."
                )
            }
        }
        val newGfx = ByteArray(gfxLayout.size)
        for (plan in texPlans) {
            plan.data.copyInto(newGfx, plan.newDataOffset)
            val texOff = plan.tex.offset
            nw.u64(texOff + 0x70, Rsc7.GRAPHICS_BASE + plan.newDataOffset)
            val templateTex = plan.templateTex
            if (plan.renameToTemplate && templateTex != null &&
                plan.renameNameBlockOff >= 0
            ) {
                // v0.7.68: nama tertanam prop terpotong
                // diganti nama template asli di slack ekor.
                nw.u64(
                    texOff + 0x28,
                    Rsc7.SYSTEM_BASE + plan.renameNameBlockOff
                )
            } else if (templateTex != null &&
                templateTex.name.length == plan.tex.name.length &&
                templateTex.name != plan.tex.name
            ) {
                // Nama tertanam slotless (hair_normal_004) diganti
                // nama template asli (hair_normal_003) agar shader
                // menemukan teksturnya seperti file Android asli.
                val nameOff = optSysPtr(nr, texOff + 0x28, newSys.size)
                if (nameOff != null &&
                    nameOff + plan.tex.name.length <= newSys.size
                ) {
                    templateTex.name.toByteArray(Charsets.UTF_8)
                        .copyInto(newSys, nameOff)
                }
            }
            if (templateTex != null) {
                val tSys = template!!.parsed.parts.system
                tSys.copyInto(
                    newSys, texOff + 0x30,
                    templateTex.offset + 0x30, templateTex.offset + 0x70
                )
                tSys.copyInto(
                    newSys, texOff + 0x78,
                    templateTex.offset + 0x78, templateTex.offset + 0x90
                )
            } else if (plan.normalOverride != null) {
                // v0.7.43: hanya field format/ukuran/mip normal
                // hasil konversi yang ditulis mengikuti normal
                // template; nama dan field struct lain tetap
                // milik tekstur asli.
                val o = plan.normalOverride
                nw.u16(texOff + 0x50, o.width)
                nw.u16(texOff + 0x52, o.height)
                nw.u16(texOff + 0x56, o.stride)
                nw.u32(texOff + 0x58, o.formatCode)
                nw.u8(texOff + 0x5D, o.levels)
            } else {
                val format = TexFormat.fromCode(plan.tex.formatCode)!!
                val full = TexFormat.fullMipCount(plan.tex.width, plan.tex.height)
                val capped = minOf(plan.tex.levels, maxOf(1, full - 2))
                nw.u8(texOff + 0x5D, capped)
                if (format.isAstc) {
                    nw.u8(texOff + 0x5D, plan.tex.levels)
                }
            }
        }

        // Hash texture dictionary wajib mengikuti nama baru.
        // Bukti rambut v0.7.24: nama tertanam diganti
        // hair_normal_003/hair_spec_003 tetapi hash array masih
        // JOAAT nama lama _004, inkonsistensi yang tidak ada di
        // file asli dan diduga membuat lookup tekstur gagal
        // (rambut botak tanpa crash). Perbarui hash pasangan
        // pointer yang sama, lalu urutkan pasangan menaik.
        run {
            val renamed = texPlans.filter {
                it.templateTex != null &&
                    it.templateTex.name != it.tex.name &&
                    (it.renameToTemplate ||
                        it.templateTex.name.length == it.tex.name.length)
            }
            if (renamed.isNotEmpty()) {
                for (sgOff in shaderGroups) {
                    val dictOff = optSysPtr(nr, sgOff + 0x08, newSys.size)
                        ?: continue
                    if (dictOff + 0x40 > newSys.size) continue
                    val hashOff = optSysPtr(nr, dictOff + 0x20, newSys.size)
                        ?: continue
                    val ptrOff = optSysPtr(nr, dictOff + 0x30, newSys.size)
                        ?: continue
                    val count = nr.u16(dictOff + 0x28)
                    if (count !in 1..256 ||
                        hashOff + count * 4 > newSys.size ||
                        ptrOff + count * 8 > newSys.size
                    ) continue
                    val pairs = (0 until count).map { i ->
                        var hash = nr.u32(hashOff + i * 4)
                        val ptr = nr.u64(ptrOff + i * 8)
                        for (plan in renamed) {
                            if (ptr == Rsc7.SYSTEM_BASE + plan.tex.offset) {
                                hash = joaatHash(plan.templateTex!!.name)
                            }
                        }
                        hash to ptr
                    }.sortedWith { a, b ->
                        Integer.compareUnsigned(a.first, b.first)
                    }
                    pairs.forEachIndexed { i, pair ->
                        nw.u32(hashOff + i * 4, pair.first)
                        nw.u64(ptrOff + i * 8, pair.second)
                    }
                }
            }
        }

        // Nolkan qword sentinel 0xcdcd... di luar data vertex/index
        // hasil (padding PC, sisa struct, ekor segment).
        o = 0
        while (o + 8 <= newSys.size) {
            if (!inResultData(o) &&
                nr.u64(o) == 0xcdcdcdcdcdcdcdcdUL.toLong()
            ) {
                nw.u64(o, 0L)
            }
            o += 8
        }

        // ---- Pemadatan system segment (v0.7.28) ----
        // Rencana yang disetujui Yudha: kecilkan hasil konversi
        // rambut mengikuti ukuran file asli (asli 2 page system,
        // hasil v0.7.27 16 page dan rambut botak). Sesudah BFS
        // triangle di atas, sisa alokasi vertex lama yang sudah
        // dinolkan membentuk rentang nol raksasa di tengah
        // segment, sedangkan struktur hidup berada di ekornya.
        // Rentang nol sebesar kelipatan page 256 KiB dipotong,
        // ekor digeser turun, dan setiap pointer sejajar 8 byte
        // di luar data vertex/index hasil yang menunjuk ekor
        // dikurangi sebesar potongan. Kelipatan 256 KiB menjaga
        // posisi ekor terhadap batas page persis seperti semula.
        // Kandidat ditolak bila tumpang tindih struktur/data
        // hidup yang dikenal atau ada pointer yang menunjuk ke
        // dalam rentang yang dipotong.
        var compactSys = newSys
        var compactLayout = sysLayout
        val cuts = mutableListOf<Pair<Int, Int>>()
        var curResultRanges = resultDataRanges.toList()
        var curGuardRanges = structRanges +
            appended.map { Range(it.offset, it.offset + it.bytes.size) } +
            liveDataRanges + zeroRanges
        fun mapOffset(old: Int): Int {
            var mapped = old
            for ((cutStart, cutSize) in cuts) {
                if (mapped >= cutStart + cutSize) mapped -= cutSize
            }
            return mapped
        }
        fun mapRange(range: Range): Range =
            Range(mapOffset(range.start), mapOffset(range.end))
        // Pemadatan hanya bila layout system hasil memang
        // sudah page <= 256 KiB; memaksakan split layout dari
        // page raksasa membuat data hidup yang melintasi batas
        // grid tidak valid (lowr_020 jeans).
        if (anyChunked &&
            geomPlans.values.any { it.highDuplication } &&
            sysLayout.pageSizes.all { it <= 262144 }
        ) {
            var guard = 0
            while (guard++ < 16) {
                val cur = compactSys
                val cr2 = BinReader(cur)
                fun inCurData(off: Int): Boolean =
                    curResultRanges.any { off >= it.start && off < it.end }
                // Target pointer yang ada sekarang.
                val targets = HashSet<Int>()
                var scanPtr = 0
                while (scanPtr + 8 <= cur.size) {
                    if (!inCurData(scanPtr)) {
                        val v = cr2.u64(scanPtr)
                        if (v >= Rsc7.SYSTEM_BASE &&
                            v < Rsc7.SYSTEM_BASE + cur.size
                        ) {
                            targets.add((v - Rsc7.SYSTEM_BASE).toInt())
                        }
                    }
                    scanPtr += 8
                }
                var bestStart = -1
                var bestCut = 0
                var runStart = -1
                var i = 0
                while (i <= cur.size) {
                    val isZero = i < cur.size && cur[i] == 0.toByte()
                    if (isZero && runStart < 0) runStart = i
                    if (!isZero && runStart >= 0) {
                        val runLength = i - runStart
                        val cutSize = runLength / 262144 * 262144
                        if (cutSize > bestCut) {
                            val cutRange = Range(runStart, runStart + cutSize)
                            val overlapsGuard = curGuardRanges.any {
                                it.overlaps(cutRange)
                            } || curResultRanges.any {
                                it.overlaps(cutRange)
                            }
                            val targetInside = targets.any {
                                it >= cutRange.start && it < cutRange.end
                            }
                            if (!overlapsGuard && !targetInside &&
                                splitPageLayout(cur.size - cutSize) != null
                            ) {
                                bestStart = runStart
                                bestCut = cutSize
                            }
                        }
                        runStart = -1
                    }
                    i++
                }
                if (bestCut == 0) break
                val cutEnd = bestStart + bestCut
                val shrunk = ByteArray(cur.size - bestCut)
                cur.copyInto(shrunk, 0, 0, bestStart)
                cur.copyInto(shrunk, bestStart, cutEnd, cur.size)
                // Perbarui pointer ke ekor yang digeser.
                val sr = BinReader(shrunk)
                val sw = BinWriter(shrunk)
                val shiftedDataRanges = curResultRanges.map { range ->
                    if (range.start >= cutEnd) {
                        Range(range.start - bestCut, range.end - bestCut)
                    } else {
                        range
                    }
                }
                var scanFix = 0
                while (scanFix + 8 <= shrunk.size) {
                    if (shiftedDataRanges.none {
                            scanFix >= it.start && scanFix < it.end
                        }
                    ) {
                        val v = sr.u64(scanFix)
                        if (v >= Rsc7.SYSTEM_BASE + cutEnd &&
                            v < Rsc7.SYSTEM_BASE + cur.size
                        ) {
                            sw.u64(scanFix, v - bestCut)
                        }
                    }
                    scanFix += 8
                }
                cuts.add(bestStart to bestCut)
                curResultRanges = shiftedDataRanges
                curGuardRanges = curGuardRanges.map { range ->
                    if (range.start >= cutEnd) {
                        Range(range.start - bestCut, range.end - bestCut)
                    } else {
                        range
                    }
                }
                compactSys = shrunk
                compactLayout = splitPageLayout(shrunk.size)!!
            }
        }
        val mappedResultRanges = curResultRanges
        val mappedZeroRanges = zeroRanges.map { mapRange(it) }
        fun inMappedResultData(off: Int): Boolean =
            mappedResultRanges.any { off >= it.start && off < it.end }

        // PagesInfo di dalam system segment (pointer root dictionary
        // +0x08, byte +8 = page system, +9 = page graphics) harus
        // mengikuti layout final. Bukti v0.7.18: graphics lowr
        // disusutkan ke template 512+256 KiB (2 page) tetapi
        // PagesInfo warisan PC tetap 1/1, game crash PageMap
        // overflow pm=1+1 < map=1+2. Feet kebetulan tetap 2/1
        // sehingga aman. Tulis ulang dari layout final.
        val compactReader = BinReader(compactSys)
        val compactWriter = BinWriter(compactSys)
        val pagesInfoOff = optSysPtr(compactReader, 0x08, compactSys.size)
        if (pagesInfoOff == null || pagesInfoOff + 10 > compactSys.size ||
            compactLayout.pageSizes.size !in 1..255 ||
            gfxLayout.pageSizes.size !in 0..255
        ) {
            reject(
                "PagesInfo .ydd tidak dikenal, konversi ditolak.",
                "Unknown .ydd PagesInfo, conversion refused."
            )
        }
        compactWriter.u8(pagesInfoOff + 8, compactLayout.pageSizes.size)
        compactWriter.u8(pagesInfoOff + 9, gfxLayout.pageSizes.size)

        val result = Rsc7.buildFromSections(
            parts.version,
            Rsc7.PackedSection(
                compactSys, intArrayOf(0), compactLayout.flagsNoVersion
            ),
            Rsc7.PackedSection(newGfx, intArrayOf(0), gfxLayout.flagsNoVersion)
        )

        // ---- Verifikasi hasil ----
        fun invalid(id: String, en: String): Nothing = reject(id, en)
        val check = parse(result)
        val checkSysPages = pageSizesFromFlags(check.parts.systemFlags)
        val checkGfxPages = pageSizesFromFlags(check.parts.graphicsFlags)
        val origSysPages = pageSizesFromFlags(parts.systemFlags)
        val origGfxPages = pageSizesFromFlags(parts.graphicsFlags)
        val templateGfxPages = template?.let {
            pageSizesFromFlags(it.parsed.parts.graphicsFlags)
        }
        fun pagesOk(
            checkPages: List<Int>, size: Int, vararg proven: List<Int>?
        ): Boolean =
            checkPages.sum() == size &&
                (proven.any { it == checkPages } ||
                    (checkPages.size <= 64 &&
                        checkPages.all { it in 8192..262144 }))
        val cr = BinReader(check.parts.system)
        // v0.7.53: skeleton hasil pemangkasan wajib tetap
        // <=127 tulang/bucket dengan nama tulang terpakai
        // yang sama persis.
        if (skeletonPrune != null) {
            for (sk in skeletonPrune.skeletonOffsets) {
                if (sk + 0x70 > check.parts.system.size ||
                    cr.u8(sk + 0x1a) != skeletonPrune.newBones ||
                    cr.u16(sk + 0x18) != skeletonPrune.newBuckets ||
                    skeletonPrune.newBones > 127 ||
                    skeletonPrune.newBuckets > 127
                ) {
                    invalid(
                        "Skeleton .ydd hasil pemangkasan tulang " +
                            "tidak valid, replace dibatalkan.",
                        "Pruned .ydd skeleton is invalid, " +
                            "replace cancelled."
                    )
                }
                val boneArrOff = optSysPtr(
                    cr, sk + 0x20, check.parts.system.size
                )
                val resultNames = if (boneArrOff == null) {
                    null
                } else {
                    (0 until skeletonPrune.newBones).map { b ->
                        val nameOff = optSysPtr(
                            cr, boneArrOff + b * 0x50 + 0x38,
                            check.parts.system.size
                        )
                        if (nameOff == null) null else try {
                            cr.cString(
                                nameOff, check.parts.system.size
                            )
                        } catch (_: Throwable) {
                            null
                        }
                    }
                }
                if (resultNames != skeletonPrune.keptNames) {
                    invalid(
                        "Nama tulang .ydd hasil pemangkasan " +
                            "berubah, replace dibatalkan.",
                        "Pruned .ydd bone names changed, " +
                            "replace cancelled."
                    )
                }
            }
        }
        // v0.7.66: nama model prop hasil wajib persis nama
        // file asli dan hash dictionary-nya JOAAT nama itu.
        if (propRenameName != null && propRenameHash != null) {
            val checkDrawable = check.drawableOffsets.firstOrNull()
            val checkNameOff = checkDrawable?.let {
                optSysPtr(cr, it + 0xa8, check.parts.system.size)
            }
            val checkName = checkNameOff?.let {
                try {
                    cr.cString(it, check.parts.system.size)
                } catch (_: Throwable) { null }
            }
            val checkHashOff = optSysPtr(cr, 0x20, check.parts.system.size)
            if (check.drawableCount != 1 ||
                checkName != propRenameName ||
                checkHashOff == null ||
                checkHashOff + 4 > check.parts.system.size ||
                cr.u32(checkHashOff) != propRenameHash
            ) {
                invalid(
                    "Nama model prop .ydd hasil konversi tidak " +
                        "mengikuti file asli, replace dibatalkan.",
                    "Converted prop .ydd model name does not " +
                        "follow the original file, replace cancelled."
                )
            }
        }
        // v0.7.68: nama tekstur tertanam prop hasil wajib
        // persis nama template asli (normal/spec).
        run {
            val wantNames = texPlans.filter { it.renameToTemplate }
                .map { it.templateTex!!.name }
            if (wantNames.isNotEmpty()) {
                val gotNames = check.embeddedTextures.map { it.name }
                if (!gotNames.containsAll(wantNames)) {
                    invalid(
                        "Nama tekstur tertanam .ydd hasil konversi " +
                            "tidak mengikuti file asli, replace dibatalkan.",
                        "Converted embedded .ydd texture names do not " +
                            "follow the original file, replace cancelled."
                    )
                }
            }
        }
        val checkPagesInfoOff = optSysPtr(cr, 0x08, check.parts.system.size)
        if (check.isPc || check.models.size != parsed.models.size ||
            checkPagesInfoOff == null ||
            checkPagesInfoOff + 10 > check.parts.system.size ||
            (check.parts.system[checkPagesInfoOff + 8].toInt() and 0xFF) !=
                checkSysPages.size ||
            (check.parts.system[checkPagesInfoOff + 9].toInt() and 0xFF) !=
                checkGfxPages.size ||
            !pagesOk(checkSysPages, check.parts.system.size, origSysPages) ||
            !pagesOk(
                checkGfxPages, check.parts.graphics.size,
                origGfxPages, templateGfxPages
            ) ||
            // Hasil pecah tidak boleh diam-diam mempertahankan
            // page system raksasa warisan PC (rambut v0.7.21:
            // satu page 4 MiB, hanya sebagian tampil). Tolak
            // jelas agar pengguna tahu, bukan hasil setengah.
            (anyChunked && checkSysPages.any { it > 262144 })
        ) {
            invalid(
                "Hasil konversi .ydd tidak valid (page map " +
                    "${checkSysPages.size}+${checkGfxPages.size} page), replace dibatalkan.",
                "Converted .ydd is invalid (page map), replace cancelled."
            )
        }
        // Data vertex/index hasil tidak melintasi batas page
        // system hasil (repack 256 KiB maupun layout asli).
        val checkBoundaries = mutableListOf<Int>()
        var checkAcc = 0
        for (size in checkSysPages) {
            checkAcc += size
            checkBoundaries.add(checkAcc)
        }
        if (mappedResultRanges.any { range ->
                checkBoundaries.any { boundary ->
                    range.start < boundary && range.end > boundary
                }
            }
        ) {
            invalid(
                "Data vertex/index .ydd hasil konversi melintasi batas page, replace dibatalkan.",
                "Converted .ydd vertex/index data crosses a page boundary, replace cancelled."
            )
        }
        for ((mi, model) in check.models.withIndex()) {
            val mp = modelPlans[mi]
            val gcNew = mp.resultCount
            if (model.geometryOffsets.size != gcNew) {
                invalid(
                    "Jumlah geometry .ydd hasil konversi tidak valid, replace dibatalkan.",
                    "Converted .ydd geometry count is invalid, replace cancelled."
                )
            }
            val geomArrayRel = 0x30 + gcNew * 8
            val boundsRel = geomArrayRel + gcNew * 8
            if (cr.u64(model.offset + 0x08) !=
                Rsc7.SYSTEM_BASE + model.offset + geomArrayRel ||
                cr.u64(model.offset + 0x18) !=
                Rsc7.SYSTEM_BASE + model.offset + boundsRel ||
                cr.u64(model.offset + 0x20) !=
                Rsc7.SYSTEM_BASE + model.offset + 0x30
            ) {
                invalid(
                    "Layout model .ydd hasil konversi tidak valid, replace dibatalkan.",
                    "Converted .ydd model layout is invalid, replace cancelled."
                )
            }
            for (field in intArrayOf(0x10, 0x12, 0x2e)) {
                if (r.u16(mp.ref.offset + field) ==
                    mp.ref.geometryOffsets.size &&
                    cr.u16(model.offset + field) != gcNew
                ) {
                    invalid(
                        "Field jumlah geometry model .ydd hasil konversi tidak valid, replace dibatalkan.",
                        "Converted .ydd model geometry-count field is invalid, replace cancelled."
                    )
                }
            }
            // Shader-index per slot 8 byte: nol, kecuali prop
            // dua geometry/dua shader v0.7.69 yang wajib
            // mengikuti index PC mod aslinya (chunk mewarisi
            // index geometry asalnya).
            val expectedShaderIndices = mutableListOf<Int>()
            mp.geoms.forEachIndexed { geomIndex, plan ->
                val value = propShaderIndices?.getOrNull(geomIndex) ?: 0
                repeat(plan.resultCount) {
                    expectedShaderIndices.add(value)
                }
            }
            for (i in 0 until gcNew) {
                if (cr.u64(model.offset + 0x30 + i * 8) !=
                    expectedShaderIndices[i].toLong()
                ) {
                    invalid(
                        "Shader-index .ydd hasil konversi tidak " +
                            "mengikuti file mod aslinya, replace dibatalkan.",
                        "Converted .ydd shader index does not " +
                            "follow the original mod file, replace cancelled."
                    )
                }
            }
            // Bounds: w = min.x/max.x, keseluruhan = gabungan
            // per-geometry hasil (bila lebih dari satu geometry).
            val bCount = boundsCount(gcNew)
            val checkBounds = (0 until bCount).map { b ->
                FloatArray(8) {
                    f32(cr, model.offset + boundsRel + b * 0x20 + it * 4)
                }
            }
            if (checkBounds.any { !validBounds(it) } ||
                checkBounds.any { it[3] != it[0] || it[7] != it[4] }
            ) {
                invalid(
                    "Bounds .ydd hasil konversi tidak valid, replace dibatalkan.",
                    "Converted .ydd bounds are invalid, replace cancelled."
                )
            }
            if (gcNew > 1) {
                val per = checkBounds.drop(1)
                val overall = checkBounds[0]
                if (overall[0] != per.minOf { it[0] } ||
                    overall[1] != per.minOf { it[1] } ||
                    overall[2] != per.minOf { it[2] } ||
                    overall[4] != per.maxOf { it[4] } ||
                    overall[5] != per.maxOf { it[5] } ||
                    overall[6] != per.maxOf { it[6] }
                ) {
                    invalid(
                        "Bounds keseluruhan .ydd hasil konversi tidak sama gabungan per-geometry, replace dibatalkan.",
                        "Converted .ydd overall bounds do not match per-geometry union, replace cancelled."
                    )
                }
            }
            // Geometry hasil: batas ukuran, pointer, blend.
            val expectedGeoms = mutableListOf<Pair<GeomPlan, ChunkPlan?>>()
            for (plan in mp.geoms) {
                if (plan.chunked) {
                    for (chunk in plan.chunks) {
                        expectedGeoms.add(plan to chunk)
                    }
                } else {
                    expectedGeoms.add(plan to null)
                }
            }
            for ((gi, geomOff) in model.geometryOffsets.withIndex()) {
                val (plan, chunk) = expectedGeoms[gi]
                val vc = cr.u16(geomOff + 0x60)
                val ic = cr.u32(geomOff + 0x58)
                val tri = cr.u32(geomOff + 0x5c)
                if (vc > MAX_CHUNK_VERTICES || ic > MAX_CHUNK_INDICES ||
                    ic != tri * 3 || vc < 1 || ic < 3
                ) {
                    invalid(
                        "Geometry .ydd hasil konversi melebihi batas Android (vertex $vc, index $ic), replace dibatalkan.",
                        "Converted .ydd geometry exceeds Android limits (vertex $vc, index $ic), replace cancelled."
                    )
                }
                if (chunk != null &&
                    (vc != chunk.vertexCount || ic != chunk.indexCount)
                ) {
                    invalid(
                        "Jumlah vertex/index chunk .ydd tidak valid, replace dibatalkan.",
                        "Converted .ydd chunk vertex/index count is invalid, replace cancelled."
                    )
                }
                if (cr.u64(geomOff + 0x68) !=
                    Rsc7.SYSTEM_BASE + geomOff + 0xa0
                ) {
                    invalid(
                        "Pointer bone id geometry .ydd hasil konversi tidak valid, replace dibatalkan.",
                        "Converted .ydd geometry bone pointer is invalid, replace cancelled."
                    )
                }
                val vbOff = optSysPtr(cr, geomOff + 0x18, check.parts.system.size)
                val ibOff = optSysPtr(cr, geomOff + 0x38, check.parts.system.size)
                if (vbOff == null || ibOff == null ||
                    vbOff + 0x80 > check.parts.system.size ||
                    ibOff + 0x60 > check.parts.system.size ||
                    cr.u64(vbOff + 0x08) != plan.resultStride.toLong() ||
                    cr.u64(vbOff + 0x18) != vc.toLong() ||
                    cr.u64(ibOff + 0x08) != ic.toLong()
                ) {
                    invalid(
                        "Vertex/index buffer .ydd hasil konversi tidak valid, replace dibatalkan.",
                        "Converted .ydd vertex/index buffer is invalid, replace cancelled."
                    )
                }
                val vDataPtr = cr.u64(vbOff + 0x20)
                val iDataPtr = cr.u64(ibOff + 0x10)
                if (cr.u64(vbOff + 0x10) != vDataPtr ||
                    cr.u64(geomOff + 0x78) != vDataPtr ||
                    vDataPtr < Rsc7.SYSTEM_BASE ||
                    iDataPtr < Rsc7.SYSTEM_BASE
                ) {
                    invalid(
                        "Pointer data vertex/index .ydd hasil konversi tidak valid, replace dibatalkan.",
                        "Converted .ydd vertex/index data pointer is invalid, replace cancelled."
                    )
                }
                val vDataOff = (vDataPtr - Rsc7.SYSTEM_BASE).toInt()
                val iDataOff = (iDataPtr - Rsc7.SYSTEM_BASE).toInt()
                if (vDataOff + vc * plan.resultStride > check.parts.system.size ||
                    iDataOff + ic * 2 > check.parts.system.size
                ) {
                    invalid(
                        "Data vertex/index .ydd hasil konversi di luar segment, replace dibatalkan.",
                        "Converted .ydd vertex/index data outside segment, replace cancelled."
                    )
                }
                for (i in 0 until ic) {
                    if (cr.u16(iDataOff + i * 2) >= vc) {
                        invalid(
                            "Index .ydd hasil konversi di luar jumlah vertex, replace dibatalkan.",
                            "Converted .ydd index outside vertex count, replace cancelled."
                        )
                    }
                }
                if (plan.expandProp52) {
                    // Hasil wajib declaration asli Android
                    // 64 byte, stride geometry 64, dan tiap
                    // titik persis sumbernya ditambah
                    // Colour1 nol + UV1 (1,0).
                    val declOff = optSysPtr(
                        cr, vbOff + 0x30, check.parts.system.size
                    )
                    if (cr.u16(geomOff + 0x70) != 64 ||
                        declOff == null ||
                        declOff + PROP_DECLARATION_64.size >
                        check.parts.system.size ||
                        !PROP_DECLARATION_64.indices.all {
                            check.parts.system[declOff + it] ==
                                PROP_DECLARATION_64[it]
                        }
                    ) {
                        invalid(
                            "Declaration titik prop .ydd hasil konversi tidak valid, replace dibatalkan.",
                            "Converted .ydd prop vertex declaration is invalid, replace cancelled."
                        )
                    }
                    for (v in 0 until vc) {
                        val src = plan.vertexDataOff + v * 52
                        val dst = vDataOff + v * 64
                        val same = (0 until 28).all {
                            check.parts.system[dst + it] ==
                                sys[src + it]
                        } && (28 until 32).all {
                            check.parts.system[dst + it] ==
                                0.toByte()
                        } && (0 until 8).all {
                            check.parts.system[dst + 32 + it] ==
                                sys[src + 28 + it]
                        } && check.parts.system[dst + 40] ==
                            0.toByte() &&
                            check.parts.system[dst + 41] ==
                            0.toByte() &&
                            check.parts.system[dst + 42] ==
                            0x80.toByte() &&
                            check.parts.system[dst + 43] ==
                            0x3F.toByte() &&
                            (44 until 48).all {
                                check.parts.system[dst + it] ==
                                    0.toByte()
                            } && (0 until 16).all {
                            check.parts.system[dst + 48 + it] ==
                                sys[src + 36 + it]
                        }
                        if (!same) {
                            invalid(
                                "Titik prop .ydd hasil perluasan tidak sama sumbernya, replace dibatalkan.",
                                "Expanded .ydd prop vertex does not match its source, replace cancelled."
                            )
                        }
                    }
                }
                if (plan.knownLayout) {
                    // Blend peringkat Android: slot3 <= slot0 <=
                    // slot1 <= slot2, jumlah tepat 255, index slot
                    // berbobot nol = 0.
                    for (v in 0 until vc) {
                        val off = vDataOff + v * plan.stride
                        val w = IntArray(4) {
                            check.parts.system[off + 12 + it].toInt() and 0xFF
                        }
                        val idx = IntArray(4) {
                            check.parts.system[off + 16 + it].toInt() and 0xFF
                        }
                        if (w.sum() != 255 ||
                            !(w[3] <= w[0] && w[0] <= w[1] && w[1] <= w[2]) ||
                            (0 until 4).any { w[it] == 0 && idx[it] != 0 }
                        ) {
                            invalid(
                                "Blend weight .ydd hasil konversi tidak berperingkat Android, replace dibatalkan.",
                                "Converted .ydd blend weights are not in Android rank order, replace cancelled."
                            )
                        }
                    }
                }
                // Bounds per-chunk sama hitungan posisi chunk.
                if (chunk != null && gcNew > 1) {
                    val bound = checkBounds[gi + 1]
                    if (!bound.contentEquals(chunk.bounds)) {
                        invalid(
                            "Bounds chunk .ydd hasil konversi tidak valid, replace dibatalkan.",
                            "Converted .ydd chunk bounds are invalid, replace cancelled."
                        )
                    }
                }
            }
        }
        for ((i, plan) in shaderPlans.withIndex()) {
            val checkShader = check.shaders.getOrNull(i)
            if (checkShader == null ||
                checkShader.types != plan.params.map { it.type }
            ) {
                invalid(
                    "Parameter shader .ydd hasil konversi tidak valid, replace dibatalkan.",
                    "Converted .ydd shader parameters are invalid, replace cancelled."
                )
            }
            if (plan.useTemplate && template != null &&
                plan.templateShader != null
            ) {
                val tReader = BinReader(template.parsed.parts.system)
                val tShaderOff = plan.templateShader.shaderOffset
                if (cr.u16(mapOffset(plan.ref.shaderOffset) + 0x14) !=
                    tReader.u16(tShaderOff + 0x14) ||
                    cr.u16(mapOffset(plan.ref.shaderOffset) + 0x16) !=
                    tReader.u16(tShaderOff + 0x16)
                ) {
                    invalid(
                        "Field ukuran shader .ydd hasil konversi tidak sama template, replace dibatalkan.",
                        "Converted .ydd shader size fields do not match template, replace cancelled."
                    )
                }
            }
            // v0.7.70/v0.7.71: bahan kedua wajib persis
            // bahan template pada field struct +0x08..+0x2f
            // kecuali byte bucket alpha mod asli
            // +0x11/+0x20 yang dikembalikan, susunan tipe
            // parameternya sama template, dan jumlah
            // tekstur +0x27 sama template (helm Nexx 5);
            // kalau tidak, replace dibatalkan.
            if (plan.adoptTemplateKind && template != null &&
                plan.templateShader != null
            ) {
                val tSys = template.parsed.parts.system
                val tShaderOff = plan.templateShader.shaderOffset
                val resultOff = mapOffset(plan.ref.shaderOffset)
                val expectedStruct = tSys.copyOfRange(
                    tShaderOff + 0x08, tShaderOff + 0x30
                )
                expectedStruct[0x11 - 0x08] =
                    r.u8(plan.ref.shaderOffset + 0x11).toByte()
                expectedStruct[0x20 - 0x08] =
                    r.u8(plan.ref.shaderOffset + 0x20).toByte()
                if (checkShader.types != plan.templateShader.types ||
                    cr.u8(resultOff + 0x27) !=
                    BinReader(tSys).u8(tShaderOff + 0x27) ||
                    !check.parts.system.copyOfRange(
                        resultOff + 0x08, resultOff + 0x30
                    ).contentEquals(expectedStruct)
                ) {
                    invalid(
                        "Jenis bahan kedua .ydd hasil konversi tidak sama template, replace dibatalkan.",
                        "Converted .ydd second shader kind does not match template, replace cancelled."
                    )
                }
            }
            // v0.7.61: field +0x08 struct tekstur parameter
            // shader dibaca game sebagai pointer (nol di
            // file asli dan mod); hash shader yang tertulis
            // ke sana crash Invalid fixup ptr=hash.
            for ((pi, type) in checkShader.types.withIndex()) {
                if (type and 0xFFL != 0L) continue
                val value = checkShader.values[pi]
                // v0.7.62: slot kosong yang diisi placeholder
                // template wajib terisi di hasil.
                if (plan.params[pi].placeholderName != null &&
                    plan.params[pi].oldValue == 0L && value == 0L
                ) {
                    invalid(
                        "Slot tekstur shader .ydd hasil konversi masih kosong, replace dibatalkan.",
                        "Converted .ydd shader texture slot is still empty, replace cancelled."
                    )
                }
                if (value == 0L) continue
                val structOff = (value - Rsc7.SYSTEM_BASE).toInt()
                if (structOff !in 0 until check.parts.system.size - 0x10) {
                    invalid(
                        "Struct tekstur shader .ydd hasil konversi di luar segment, replace dibatalkan.",
                        "Converted .ydd shader texture struct outside segment, replace cancelled."
                    )
                }
                val field8 = cr.u64(structOff + 0x08)
                val field8Ok = field8 == 0L ||
                    (field8 >= Rsc7.SYSTEM_BASE &&
                        field8 < Rsc7.SYSTEM_BASE +
                        check.parts.system.size) ||
                    (field8 >= Rsc7.GRAPHICS_BASE &&
                        field8 < Rsc7.GRAPHICS_BASE +
                        check.parts.graphics.size)
                if (!field8Ok) {
                    invalid(
                        "Field pointer struct tekstur shader .ydd hasil konversi rusak, replace dibatalkan.",
                        "Converted .ydd shader texture struct pointer field is corrupt, replace cancelled."
                    )
                }
            }
        }
        val gfxBoundaries = mutableListOf<Int>()
        var gfxAcc = 0
        for (size in checkGfxPages) {
            gfxAcc += size
            gfxBoundaries.add(gfxAcc)
        }
        for (plan in texPlans) {
            val expectedFormat = plan.templateTex?.formatCode
                ?: plan.normalOverride?.formatCode
                ?: plan.tex.formatCode
            if (cr.u32(mapOffset(plan.tex.offset) + 0x58) != expectedFormat) {
                invalid(
                    "Format tekstur tertanam .ydd hasil konversi tidak valid, replace dibatalkan.",
                    "Converted embedded .ydd texture format is invalid, replace cancelled."
                )
            }
            val dataOff = (cr.u64(mapOffset(plan.tex.offset) + 0x70) -
                Rsc7.GRAPHICS_BASE).toInt()
            if (dataOff != plan.newDataOffset ||
                dataOff + plan.data.size > check.parts.graphics.size
            ) {
                invalid(
                    "Data tekstur tertanam .ydd hasil konversi tidak valid, replace dibatalkan.",
                    "Converted embedded .ydd texture data is invalid, replace cancelled."
                )
            }
            val boundary = gfxBoundaries.firstOrNull { it > dataOff }
            if (boundary != null && dataOff + plan.data.size > boundary) {
                invalid(
                    "Tekstur tertanam .ydd hasil konversi melintasi page graphics, replace dibatalkan.",
                    "Converted embedded .ydd texture crosses a graphics page, replace cancelled."
                )
            }
        }
        // Blok lama ternolkan, tidak ada vtable PC / sentinel
        // 0xcdcd di luar data hasil.
        for (range in mappedZeroRanges) {
            for (i in range.start until minOf(range.end, check.parts.system.size)) {
                if (check.parts.system[i] != 0.toByte()) {
                    invalid(
                        "Blok struktur lama .ydd belum ternolkan, replace dibatalkan.",
                        "Old .ydd structure block was not zeroed, replace cancelled."
                    )
                }
            }
        }
        var scan = 0
        while (scan + 8 <= check.parts.system.size) {
            if (!inMappedResultData(scan)) {
                val value = cr.u64(scan)
                if (value in VTABLE_MAP) {
                    invalid(
                        "Vtable PC .ydd masih tersisa, replace dibatalkan.",
                        "PC .ydd vtable remains, replace cancelled."
                    )
                }
                if (value == 0xcdcdcdcdcdcdcdcdUL.toLong()) {
                    invalid(
                        "Sentinel 0xcdcd .ydd masih tersisa di luar data, replace dibatalkan.",
                        "0xcdcd sentinel remains outside .ydd data, replace cancelled."
                    )
                }
            }
            scan += 8
        }
        // v0.7.83: angka ukuran kelompok bahan hasil
        // wajib pola asli Android (satu bahan 8, dua
        // bahan 11); kalau tidak, replace dibatalkan.
        for (off in shaderGroups) {
            val mapped = mapOffset(off)
            if (mapped + 0x38 > check.parts.system.size) continue
            val shaderCount = cr.u16(mapped + 0x18)
            val shaderArray = optSysPtr(
                cr, mapped + 0x10, check.parts.system.size
            )
            if (shaderCount in 1..2 &&
                cr.u16(mapped + 0x1a) == shaderCount &&
                shaderArray != null &&
                shaderArray + shaderCount * 8 <=
                check.parts.system.size &&
                (0 until shaderCount).all {
                    optSysPtr(
                        cr, shaderArray + it * 8,
                        check.parts.system.size
                    ) != null
                } &&
                cr.u16(mapped + 0x30) !=
                if (shaderCount == 1) 8 else 11
            ) {
                invalid(
                    "Angka ukuran kelompok bahan .ydd hasil konversi tidak valid, replace dibatalkan.",
                    "Converted .ydd shader group size value is invalid, replace cancelled."
                )
            }
        }
        // Idempoten: hasil sudah Android, konversi ulang = null.
        val again = try {
            convertIfNeeded(result, originalBytes)
        } catch (e: Throwable) {
            invalid(
                "Hasil konversi .ydd tidak idempoten: ${e.message}, replace dibatalkan.",
                "Converted .ydd is not idempotent, replace cancelled."
            )
        }
        if (again != null) {
            invalid(
                "Hasil konversi .ydd tidak idempoten, replace dibatalkan.",
                "Converted .ydd is not idempotent, replace cancelled."
            )
        }
        return result
    }
}

// ===== Pembersihan cache file sementara (v0.7.16) =====
// Logika murni agar bisa diuji sintetis di JVM: file sementara
// (ekstrak nested, staged, rebuild level) selalu dihapus begitu
// tidak aktif; file pemulihan rebuild hanya dipertahankan SATU
// yang terbaru dan berumur < 24 jam (bila diminta), sisanya
// dihapus. File aktif, crash-log, dan file tak dikenal tidak
// disentuh. Arsip asli/cadangan tidak pernah ada di cacheDir.

internal object CacheCleanup {
    const val RECOVERY_MAX_AGE_MS = 24L * 60 * 60 * 1000

    val TEMP_PREFIXES = listOf(
        "nested_", "nested_auto_", "nested_rebuilt_", "auto_rebuild_level",
        "staged_", "ytd_orig_", "ytd_open_", "ytd_edit_", "xml_edit_",
        "converted_", "extract_"
    )
    val RECOVERY_PREFIXES = listOf("auto_rebuilt_final_", "rpf_inplace_")

    class Entry(
        val path: String,
        val name: String,
        val size: Long,
        val lastModified: Long
    )

    /**
     * Daftar path yang boleh dihapus dari [entries]. [keepPaths]
     * file yang sedang aktif dipakai; [keepNewestRecovery] true
     * mempertahankan satu pemulihan terbaru < 24 jam.
     */
    fun plan(
        entries: List<Entry>,
        keepPaths: Set<String>,
        nowMs: Long,
        keepNewestRecovery: Boolean
    ): List<String> {
        val recovery = entries.filter { e ->
            RECOVERY_PREFIXES.any { e.name.startsWith(it) }
        }.sortedByDescending { it.lastModified }
        val keepRecovery = if (keepNewestRecovery) {
            recovery.firstOrNull {
                nowMs - it.lastModified in 0 until RECOVERY_MAX_AGE_MS
            }?.path
        } else null
        return entries.filter { e ->
            e.path !in keepPaths && e.path != keepRecovery &&
                (TEMP_PREFIXES.any { e.name.startsWith(it) } ||
                    RECOVERY_PREFIXES.any { e.name.startsWith(it) })
        }.map { it.path }
    }
}
