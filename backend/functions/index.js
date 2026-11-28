const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const admin = require("firebase-admin");
const { getFirestore } = require("firebase-admin/firestore");

admin.initializeApp();

// Set FIRESTORE_DATABASE_ID in Cloud Functions environment variables to match your provisioned named DB.
const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-jagaoran-6cbbb404-38c2-479a-baf7-149cf51f81b1";

const db = getFirestore(DATABASE_ID);

async function sendPushToUser(uid, payload, highPriority = false) {
  if (!uid) return;
  const devicesSnap = await db.collection("users").doc(uid).collection("devices").get();
  if (devicesSnap.empty) return;

  const tokens = [];
  const tokenToRef = new Map();
  devicesSnap.forEach((doc) => {
    const token = doc.get("fcmToken");
    if (typeof token === "string" && token.length >= 10) {
      tokens.push(token);
      tokenToRef.set(token, doc.ref);
    }
  });
  if (tokens.length === 0) return;

  const response = await admin.messaging().sendEachForMulticast({
    tokens,
    data: payload,
    android: {
      priority: highPriority ? "high" : "normal",
    },
  });

  // Automatically remove expired or unregistered FCM tokens
  const staleDeletes = [];
  response.responses.forEach((res, idx) => {
    if (!res.success && res.error) {
      const code = res.error.code;
      if (
        code === "messaging/registration-token-not-registered" ||
        code === "messaging/invalid-registration-token"
      ) {
        const ref = tokenToRef.get(tokens[idx]);
        if (ref) staleDeletes.push(ref.delete());
      }
    }
  });
  if (staleDeletes.length > 0) {
    await Promise.allSettled(staleDeletes);
  }
}

// 1. Real-time high-priority SOS push to Primary & Backup Children
exports.onSosEventCreated = onDocumentCreated(
  {
    document: "sos_events/{eventId}",
    database: DATABASE_ID,
    region: "asia-southeast1",
  },
  async (event) => {
    const data = event.data && event.data.data();
    if (!data || data.status !== "active") return;

    const parentName = String(data.parentName || "Orang Tua").slice(0, 80);
    const note = String(data.note || "Membutuhkan bantuan keluarga sekarang.").slice(0, 200);
    const targets = [data.primaryChildUid, data.backupChildUid].filter(
      (uid) => typeof uid === "string" && uid.length > 0 && uid !== data.parentUid
    );

    const payload = {
      type: "sos",
      title: `SOS Bantuan Keluarga: ${parentName}`,
      body: note,
      eventId: event.params.eventId,
    };

    await Promise.allSettled(targets.map((uid) => sendPushToUser(uid, payload, true)));
  }
);

// 2. Real-time Family Update push (Kabar Sehat, Makan, Obat, Sapaan)
exports.onFamilyUpdateCreated = onDocumentCreated(
  {
    document: "family_updates/{updateId}",
    database: DATABASE_ID,
    region: "asia-southeast1",
  },
  async (event) => {
    const data = event.data && event.data.data();
    if (!data || !Array.isArray(data.participantUids)) return;

    const senderName = String(data.senderName || "Keluarga").slice(0, 80);
    const message = String(data.message || "Mengirim kabar terbaru.").slice(0, 200);
    const recipients = data.participantUids.filter(
      (uid) => typeof uid === "string" && uid.length > 0 && uid !== data.senderUid
    );

    const payload = {
      type: "family_update",
      title: `Kabar Baru dari ${senderName}`,
      body: message,
      updateId: event.params.updateId,
    };

    await Promise.allSettled(recipients.map((uid) => sendPushToUser(uid, payload, false)));
  }
);

// 3. Real-time Invite push when family member creates an invite
exports.onInviteCreated = onDocumentCreated(
  {
    document: "invites/{inviteId}",
    database: DATABASE_ID,
    region: "asia-southeast1",
  },
  async (event) => {
    const data = event.data && event.data.data();
    if (!data || !data.recipientUid) return;

    const inviterName = String(data.inviterName || "Keluarga").slice(0, 80);
    const payload = {
      type: "invite",
      title: "Undangan Keluarga Baru",
      body: `${inviterName} mengundang Anda terhubung di Jaga Orang Tua.`,
      inviteId: event.params.inviteId,
    };

    await sendPushToUser(data.recipientUid, payload, false);
  }
);

function evaluateGuardianWindow(timezoneId, nowMs, lastCheckInMs) {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: timezoneId || "Asia/Jakarta",
    hour12: false,
    hour: "2-digit",
    minute: "2-digit",
  }).formatToParts(new Date(nowMs));

  const hour = Number(parts.find((p) => p.type === "hour")?.value || 0);
  const minute = Number(parts.find((p) => p.type === "minute")?.value || 0);
  const minutesOfDay = hour * 60 + minute;

  let elapsedMinutes = -1;
  if (minutesOfDay >= 7 * 60 && minutesOfDay <= 10 * 60) {
    elapsedMinutes = minutesOfDay - 7 * 60;
  } else if (minutesOfDay >= 20 * 60 && minutesOfDay <= 23 * 60) {
    elapsedMinutes = minutesOfDay - 20 * 60;
  } else {
    return "normal";
  }

  const windowStartMs = nowMs - elapsedMinutes * 60 * 1000;
  if (lastCheckInMs >= windowStartMs) return "normal";
  if (elapsedMinutes >= 60) return "escalated_backup";
  if (elapsedMinutes >= 45) return "awaiting_primary";
  return "normal";
}

// 4. Server-side Guardian Escalation Scheduler (every 15 minutes across WIB/WITA/WIT)
exports.evaluateGuardianEscalations = onSchedule(
  {
    schedule: "every 15 minutes",
    region: "asia-southeast1",
  },
  async () => {
    const nowMs = Date.now();
    const snap = await db.collection("guardian_configs").where("enabled", "==", true).get();

    for (const doc of snap.docs) {
      const g = doc.data();
      if (g.escalationState === "acknowledged") continue;

      const nextState = evaluateGuardianWindow(
        g.timezoneId,
        nowMs,
        Number(g.lastCheckInMillis || 0)
      );
      if (nextState === "normal" || nextState === g.escalationState) continue;

      await doc.ref.update({
        escalationState: nextState,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });

      const parentName = String(g.parentName || "Orang Tua").slice(0, 80);
      if (nextState === "awaiting_primary") {
        await sendPushToUser(
          g.primaryChildUid,
          {
            type: "guardian",
            title: `Perhatian Keluarga: ${parentName}`,
            body: `Belum ada kabar setelah 45 menit. Silakan hubungi ${parentName} untuk memastikan keadaan.`,
          },
          true
        );
      } else if (nextState === "escalated_backup") {
        const targets = [g.backupChildUid, g.primaryChildUid].filter(Boolean);
        await Promise.allSettled(
          targets.map((uid) =>
            sendPushToUser(
              uid,
              {
                type: "guardian",
                title: `Eskalasi Cadangan Guardian: ${parentName}`,
                body: `Belum ditangani setelah 60 menit sejak jadwal kabar. Mohon segera hubungi ${parentName}.`,
              },
              true
            )
          )
        );
      }
    }
  }
);
