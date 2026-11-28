# Jaga Orang Tua — Backend Cloud Functions (FCM & Guardian Scheduler)

Folder ini berisi kerangka siap-deploy **Firebase Cloud Functions v2** yang bekerja bersama `JagaFirebaseMessagingService` di aplikasi Android untuk mengirim push notification real-time (meskipun aplikasi ditutup total).

## Fungsi yang Tersedia
1. `onSosEventCreated` — Mengirim push prioritas tinggi ke **Anak Utama** dan **Anak Cadangan** saat `sos_events/{eventId}` baru dibuat.
2. `onFamilyUpdateCreated` — Mengirim notifikasi kabar sehat, makan, minum obat, atau sapaan ke anggota keluarga penerima.
3. `onInviteCreated` — Mengirim pemberitahuan saat undangan keluarga baru dibuat.
4. `evaluateGuardianEscalations` — Scheduler otomatis tiap 15 menit (WIB/WITA/WIT) untuk eskalasi 45 menit (Anak Utama) dan +15 menit (Anak Cadangan), tanpa pelacakan lokasi.

## Cara Deploy (oleh Owner di Firebase CLI)
1. Aktifkan paket **Blaze** pada proyek Firebase Anda (`gen-lang-client-0463331485`).
2. Masuk ke folder `backend/functions` lalu jalankan:
   ```bash
   npm install
   firebase deploy --only functions --project gen-lang-client-0463331485
   ```
3. (Opsional) Atur variabel lingkungan `FIRESTORE_DATABASE_ID` jika Anda memindahkan ke database Firestore lain.

## Verifikasi App Links (Domain HTTPS Owner)
Salin `.well-known/assetlinks.json.example` ke `https://jagaorangtua.app/.well-known/assetlinks.json` dan isi sidik jari **SHA-256** dari menu **Google Play Console → Setup → App signing**.
