# Spesifikasi Teknis Motion Fluid

23 Desember 2026

## 1. Overlay Engine & Memori (Prioritas: High)

Kotlin, Compose, minSdk 29, targetSdk 36 (syarat [Google Play](https://support.google.com/googleplay/android-developer/answer/11926878)).

```mermaid
flowchart TD
    A[Notifikasi dan media] --> B["Antrean prioritas (16)"]
    B --> C[StateFlow IslandState]
    C --> D[Renderer overlay]
    E[DeviceProfile] --> D
    F[ThemeSpec] --> D
```

- **Spesifikasi:** `AccessibilityService` + `TYPE_ACCESSIBILITY_OVERLAY`, karena `TYPE_APPLICATION_OVERLAY` berada di bawah status bar. Flag: `NOT_FOCUSABLE`, `NOT_TOUCH_MODAL`, `LAYOUT_IN_SCREEN`, `LAYOUT_NO_LIMITS`; cutout mode `ALWAYS` (API 30+). Satu `ComposeView` dengan `LifecycleOwner` dan `SavedStateRegistryOwner` buatan sendiri.
- **Memori:** satu `StateFlow<IslandState>` immutable; antrean maksimal 16; jangan simpan objek `Notification`; `LruCache` ikon 4 MB; album art maksimal 256 px; bersihkan saat `onTrimMemory`; tanpa alokasi di jalur draw.
- **UX & animasi:** `Idle → Compact → Expanded → Split`. Ukuran window diubah sekali ke gabungan bounds awal dan akhir, bentuk dianimasikan di dalamnya, lalu window dikecilkan. Jangan `updateViewLayout` tiap frame.
- **Mitigasi:** pandu *Restricted settings* (Android 13+). Android 17 dengan Advanced Protection [mencabut akses](https://thehackernews.com/2026/10/android-17-advanced-protection-locks.html) aplikasi non-aksesibilitas, jadi sediakan fallback `TYPE_APPLICATION_OVERLAY` terbatas. Tampilkan disclosure; jangan mengaku `isAccessibilityTool`.

## 2. Hardware Scan & Punch-hole (Prioritas: High)

- **Spesifikasi:** `DeviceProfile` berisi `displayId`, resolusi, density, `DisplayCutout.boundingRects`, `cutoutPath` (API 31+), `supportedModes`, `isLowRamDevice`, `isCrossWindowBlurEnabled` dan status termal. Scan ulang bila salah satunya berubah.
- **UX & animasi:** jangkar = pusat lubang; lebar compact = maks(lubang + 16 dp, 96 dp). Tier A (120 Hz, API 33+): semua efek. Tier B: tanpa shader. Tier C (low-RAM, hemat daya, termal `SEVERE`): tween sederhana.
- **Mitigasi:** kalibrasi manual X, Y, diameter disimpan sebagai rasio layar dan selalu menimpa hasil scan.

| Edge-case | Deteksi | Penanganan |
| --- | --- | --- |
| Tengah | pusat di sepertiga tengah | ekspansi simetris |
| Pojok kiri/kanan | pusat di sepertiga tepi | tumbuh ke arah tengah |
| Dual-hole / pil | lebar ÷ tinggi > 1,6 | satu blok, konten di kedua sisi |
| Notch / waterdrop | menempel tepi atas | pil menyatu, konten turun ke bawah |
| Tanpa lubang / kamera bawah layar | cutout null | pil virtual di bawah status bar |
| Rect OEM tidak akurat | tinggi > status bar atau lebar > 50% | pakai `cutoutPath`, lalu kalibrasi |
| Cutout disembunyikan OEM | null padahal ada lubang | wizard kalibrasi |
| Lebih dari satu rect | jumlah rect > 1 | pilih yang di tepi atas rotasi aktif |
| Lipat / ganti resolusi | display atau ukuran berubah | profil per layar |

## 3. Motion Engine (Prioritas: High)

- **Spesifikasi:** minta 120 Hz lewat `preferredDisplayModeId`; anggaran frame 8,33 ms. Gunakan `Animatable`, gambar di `graphicsLayer`/`Canvas`.
- **UX & animasi:** expand `spring(damping 0.8, stiffness 380)`; collapse damping 1.0; fade 90 ms `CubicBezier(0.2, 0, 0, 1)`. Animasi bisa diinterupsi tanpa kehilangan velocity.
- **Mitigasi:** `JankStats`; jank > 5% menurunkan tier. Watchdog memaksa state akhir bila animasi macet > 1 detik. OEM boleh menolak 120 Hz.

## 4. Landscape ↔ Portrait (Prioritas: Medium)

- **Spesifikasi:** `DisplayListener.onDisplayChanged` + `onConfigurationChanged`, debounce 100 ms; baca rotasi dan inset status bar.
- **UX & animasi:** fade-out 80 ms → hitung ulang jangkar → `updateViewLayout` → spring masuk 250 ms. Rotasi 90°/270°: kapsul vertikal di sisi lubang kiri/kanan. Video fullscreen: titik mini. Rotasi 180°: pil virtual di atas.
- **Mitigasi:** pengguna bisa memilih sembunyikan per aplikasi; uji deteksi immersive per OEM.

## 5. Notification Manager (Prioritas: High)

- **Spesifikasi:** `NotificationListenerService`; dedupe `sbn.key`; buang group summary dan `VISIBILITY_SECRET`. Media dari `MediaSessionManager.getActiveSessions`. Prioritas: panggilan > timer > navigasi > media > progres > pesan.
- **UX & animasi:** transient menutup dalam 4 detik; ongoing bertahan sampai selesai. Geser memanggil `cancelNotification` hanya bila `isClearable`; ketuk menjalankan `contentIntent`.
- **Mitigasi:** `requestRebind` saat terputus; isi disembunyikan di lockscreen; OTP yang disensor Android 15+ tampil sebagai “Konten sensitif”.

## 6. Tema Liquid Glass (Prioritas: Medium)

- **Spesifikasi:** `ThemeSpec` JSON di DataStore: tint, alpha, stroke, radius, highlight, preset motion. AGSL `RuntimeShader` untuk API 33+.
- **UX & animasi:** transisi tema 200 ms; highlight hanya bergerak saat island bergerak.
- **Mitigasi:** overlay tidak bisa mengambil piksel aplikasi lain untuk refraksi asli tanpa screen capture. Simulasikan kaca dengan tint, gradien, dan specular; uji blur sistem per perangkat.

## 7. Fitur 100+ & Baterai (Prioritas: Low untuk variasi)

- **Spesifikasi:** registry `IslandFeature(id, permissions, minSdk, costTier, events)`. Fitur nonaktif tidak mendaftarkan listener. Kelompok: media, sistem, produktivitas, gestur, tema, animasi.
- **UX & animasi:** fitur yang tidak didukung tampil nonaktif beserta alasannya.
- **Mitigasi:** event-driven, tanpa polling atau wake lock; animasi berhenti saat `ACTION_SCREEN_OFF`; panduan autostart untuk HiOS, MIUI/HyperOS, ColorOS.

## Roadmap & kriteria lulus

1. **High:** overlay, scan, motion, notifikasi.
2. **Medium:** landscape, tema.
3. **Low:** perluasan hingga 100+ fitur.

Target yang harus diuji: frame p95 ≤ 8,33 ms (Tier A), notifikasi ke animasi p95 ≤ 100 ms, PSS ≤ 80 MB, CPU idle mendekati 0%. Build APK lewat GitHub Actions; ukur lewat panel debug di aplikasi.
