const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const PARENT_UID = "parent_ibu_01";
const CHILD_UID = "child_anak_01";
const BACKUP_UID = "child_cadangan_02";
const STRANGER_UID = "stranger_999";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("1. Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(PARENT_UID).get());
  await assertFails(unauth.collection("relations").get());
  await assertFails(unauth.collection("sos_events").get());
  await assertFails(
    unauth.collection("users").doc(PARENT_UID).set({
      userId: PARENT_UID,
      nickname: "Ibu Sari",
      mode: "parent",
      accountCode: "JOT-IBU-1001",
      createdAt: pastTime(),
      updatedAt: pastTime(),
    })
  );
});

test("2. User profile isolation: owner CRUD succeeds, cross-user & ghost fields & list denied", async () => {
  const parentDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const ts = pastTime(10000);

  await assertSucceeds(
    parentDb.collection("users").doc(PARENT_UID).set({
      userId: PARENT_UID,
      nickname: "Ibu Sari",
      mode: "parent",
      accountCode: "JOT-IBU-1001",
      emergencyPhone: "081234567890",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial update allowed fields
  await assertSucceeds(
    parentDb.collection("users").doc(PARENT_UID).update({
      nickname: "Ibu Sari Rahayu",
      mode: "both",
      updatedAt: pastTime(1000),
    })
  );

  // Reject immutable accountCode change
  await assertFails(
    parentDb.collection("users").doc(PARENT_UID).update({
      accountCode: "JOT-HACK-9999",
      updatedAt: pastTime(500),
    })
  );

  // Reject ghost field shadow update
  await assertFails(
    parentDb.collection("users").doc(PARENT_UID).update({
      isAdmin: true,
      updatedAt: pastTime(500),
    })
  );

  // Reject future tampered timestamp
  await assertFails(
    parentDb.collection("users").doc(PARENT_UID).update({
      nickname: "Tampered",
      updatedAt: new Date(Date.now() + 120000),
    })
  );

  // Cross-user get and collection list must fail (PII isolation)
  await assertFails(strangerDb.collection("users").doc(PARENT_UID).get());
  await assertFails(parentDb.collection("users").get());
});

test("3. Account code lookup: single get allowed, list denied, owner-only writes", async () => {
  const parentDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const childDb = testEnv.authenticatedContext(CHILD_UID).firestore();
  const ts = pastTime();

  await assertSucceeds(
    parentDb.collection("account_codes").doc("JOT-IBU-1001").set({
      ownerUid: PARENT_UID,
      nickname: "Ibu Sari",
      mode: "parent",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Family member can look up single code directly
  await assertSucceeds(childDb.collection("account_codes").doc("JOT-IBU-1001").get());
  // Directory scraping via list is denied
  await assertFails(childDb.collection("account_codes").get());
  // Non-owner cannot overwrite code
  await assertFails(
    childDb.collection("account_codes").doc("JOT-IBU-1001").update({
      nickname: "Hijacked",
      updatedAt: pastTime(1000),
    })
  );
});

test("4. Family invite & relation lifecycle: single-use state lock and participant isolation", async () => {
  const childDb = testEnv.authenticatedContext(CHILD_UID).firestore();
  const parentDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const ts = pastTime(10000);

  await assertSucceeds(
    childDb.collection("invites").doc("inv_001").set({
      inviterUid: CHILD_UID,
      inviterName: "Budi",
      inviterRole: "child",
      recipientUid: PARENT_UID,
      recipientCode: "JOT-IBU-1001",
      recipientName: "Ibu Sari",
      participantUids: [CHILD_UID, PARENT_UID],
      status: "pending",
      expiresAtMillis: Date.now() + 86400000,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Inviter cannot self-accept
  await assertFails(
    childDb.collection("invites").doc("inv_001").update({
      status: "accepted",
      updatedAt: pastTime(2000),
    })
  );

  // Stranger cannot read or query
  await assertFails(strangerDb.collection("invites").doc("inv_001").get());
  await assertFails(childDb.collection("invites").get());

  // Filtered participant list query matches Kotlin repository
  await assertSucceeds(
    parentDb.collection("invites").where("participantUids", "array-contains", PARENT_UID).get()
  );

  // Recipient accepts invite
  await assertSucceeds(
    parentDb.collection("invites").doc("inv_001").update({
      status: "accepted",
      updatedAt: pastTime(1000),
    })
  );

  // Terminal state lock: accepted invite cannot be modified again
  await assertFails(
    childDb.collection("invites").doc("inv_001").update({
      status: "cancelled",
      updatedAt: pastTime(500),
    })
  );

  // Create confirmed relation
  await assertSucceeds(
    parentDb.collection("relations").doc("rel_001").set({
      parentUid: PARENT_UID,
      parentName: "Ibu Sari",
      childUid: CHILD_UID,
      childName: "Budi",
      participantUids: [PARENT_UID, CHILD_UID],
      status: "active",
      createdFromInviteId: "inv_001",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Create family check-in update linked to existing relation
  await assertSucceeds(
    parentDb.collection("family_updates").doc("upd_001").set({
      relationId: "rel_001",
      senderUid: PARENT_UID,
      senderName: "Ibu Sari",
      participantUids: [PARENT_UID, CHILD_UID],
      kind: "checkin_ok",
      message: "Ibu sehat dan sudah sarapan pagi ini.",
      dueAtMillis: 0,
      clientEventId: "evt_local_001",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Stranger cannot inject update into relation
  await assertFails(
    strangerDb.collection("family_updates").doc("upd_bad").set({
      relationId: "rel_001",
      senderUid: STRANGER_UID,
      senderName: "Hacker",
      participantUids: [STRANGER_UID, PARENT_UID],
      kind: "checkin_ok",
      message: "Spoof",
      dueAtMillis: 0,
      clientEventId: "evt_bad",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Filtered family updates query succeeds
  await assertSucceeds(
    childDb.collection("family_updates").where("participantUids", "array-contains", CHILD_UID).get()
  );
});

test("5. Guardian config & SOS events: tiered updates and terminal resolution lock", async () => {
  const parentDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const childDb = testEnv.authenticatedContext(CHILD_UID).firestore();
  const backupDb = testEnv.authenticatedContext(BACKUP_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const ts = pastTime(10000);

  // Parent creates Guardian config with explicit consent
  await assertSucceeds(
    parentDb.collection("guardian_configs").doc(PARENT_UID).set({
      parentUid: PARENT_UID,
      parentName: "Ibu Sari",
      primaryChildUid: CHILD_UID,
      primaryChildName: "Budi",
      backupChildUid: BACKUP_UID,
      backupChildName: "Ani",
      participantUids: [PARENT_UID, CHILD_UID, BACKUP_UID],
      timezoneId: "Asia/Jakarta",
      enabled: true,
      primaryEscalationMinutes: 45,
      backupEscalationMinutes: 15,
      escalationState: "normal",
      lastCheckInMillis: Date.now() - 60000,
      lastSyncMillis: Date.now() - 30000,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Child can acknowledge escalationState only
  await assertSucceeds(
    childDb.collection("guardian_configs").doc(PARENT_UID).update({
      escalationState: "acknowledged",
      updatedAt: pastTime(1000),
    })
  );

  // Child CANNOT disable parent's Guardian or change timezone
  await assertFails(
    childDb.collection("guardian_configs").doc(PARENT_UID).update({
      enabled: false,
      updatedAt: pastTime(500),
    })
  );

  // Parent triggers 2-step confirmed SOS
  await assertSucceeds(
    parentDb.collection("sos_events").doc("sos_001").set({
      parentUid: PARENT_UID,
      parentName: "Ibu Sari",
      primaryChildUid: CHILD_UID,
      backupChildUid: BACKUP_UID,
      participantUids: [PARENT_UID, CHILD_UID, BACKUP_UID],
      status: "active",
      note: "Mohon telepon Ibu sekarang.",
      handledByUid: "",
      handledByName: "",
      clientEventId: "sos_evt_001",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Backup child can read and resolve SOS
  await assertSucceeds(
    backupDb.collection("sos_events").where("participantUids", "array-contains", BACKUP_UID).get()
  );
  await assertSucceeds(
    backupDb.collection("sos_events").doc("sos_001").update({
      status: "resolved",
      handledByUid: BACKUP_UID,
      handledByName: "Ani",
      updatedAt: pastTime(1000),
    })
  );

  // Terminal state lock: resolved SOS cannot be reopened
  await assertFails(
    childDb.collection("sos_events").doc("sos_001").update({
      status: "active",
      handledByUid: CHILD_UID,
      handledByName: "Budi",
      updatedAt: pastTime(500),
    })
  );

  // Stranger denied
  await assertFails(strangerDb.collection("sos_events").doc("sos_001").get());
});

test("6. Owner-scoped reminders subcollection enforces ownership and HH:mm format", async () => {
  const parentDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const ts = pastTime(10000);

  await assertSucceeds(
    parentDb.collection("users").doc(PARENT_UID).collection("reminders").doc("default").set({
      userId: PARENT_UID,
      morningEveningEnabled: true,
      mealReminderEnabled: true,
      medicationTime: "08:30",
      lastMorningConfirmDate: "2026-11-27",
      lastMealConfirmDate: "",
      lastMedConfirmDate: "",
      lastEveningConfirmDate: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner list succeeds even on subcollection
  await assertSucceeds(
    parentDb.collection("users").doc(PARENT_UID).collection("reminders").get()
  );

  // Invalid medication time rejected
  await assertFails(
    parentDb.collection("users").doc(PARENT_UID).collection("reminders").doc("default").update({
      medicationTime: "99:99",
      updatedAt: pastTime(1000),
    })
  );

  // Cross-user read denied
  await assertFails(
    strangerDb.collection("users").doc(PARENT_UID).collection("reminders").get()
  );
});

test("7. Security hardening: severed relation blocks updates, participant spoofing & child guardian forgery denied", async () => {
  const parentDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const childDb = testEnv.authenticatedContext(CHILD_UID).firestore();
  const ts = pastTime(10000);

  // Create active relation first
  await assertSucceeds(
    parentDb.collection("relations").doc("rel_sec_01").set({
      parentUid: PARENT_UID,
      parentName: "Ibu Sari",
      childUid: CHILD_UID,
      childName: "Budi",
      participantUids: [PARENT_UID, CHILD_UID],
      status: "active",
      createdFromInviteId: "inv_sec_01",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Participant spoofing: valid relationId but forged third-party UID in participantUids MUST FAIL
  await assertFails(
    childDb.collection("family_updates").doc("upd_spoof_01").set({
      relationId: "rel_sec_01",
      senderUid: CHILD_UID,
      senderName: "Budi",
      participantUids: [CHILD_UID, STRANGER_UID],
      kind: "greeting",
      message: "Forged participant list",
      dueAtMillis: 0,
      clientEventId: "evt_spoof_01",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Parent severs the relation
  await assertSucceeds(
    parentDb.collection("relations").doc("rel_sec_01").update({
      status: "severed",
      updatedAt: pastTime(2000),
    })
  );

  // Severed party can NO LONGER send family_updates on severed relation
  await assertFails(
    childDb.collection("family_updates").doc("upd_after_sever").set({
      relationId: "rel_sec_01",
      senderUid: CHILD_UID,
      senderName: "Budi",
      participantUids: [PARENT_UID, CHILD_UID],
      kind: "greeting",
      message: "Pesan setelah putus hubungan",
      dueAtMillis: 0,
      clientEventId: "evt_after_sever",
      createdAt: pastTime(1000),
      updatedAt: pastTime(1000),
    })
  );

  // Guardian config: child CANNOT forge escalationState to escalated_backup or normal
  await assertSucceeds(
    parentDb.collection("guardian_configs").doc(PARENT_UID).set({
      parentUid: PARENT_UID,
      parentName: "Ibu Sari",
      primaryChildUid: CHILD_UID,
      primaryChildName: "Budi",
      backupChildUid: BACKUP_UID,
      backupChildName: "Ani",
      participantUids: [PARENT_UID, CHILD_UID, BACKUP_UID],
      timezoneId: "Asia/Jakarta",
      enabled: true,
      primaryEscalationMinutes: 45,
      backupEscalationMinutes: 15,
      escalationState: "awaiting_primary",
      lastCheckInMillis: Date.now() - 3600000,
      lastSyncMillis: Date.now() - 30000,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(
    childDb.collection("guardian_configs").doc(PARENT_UID).update({
      escalationState: "escalated_backup",
      updatedAt: pastTime(1000),
    })
  );
  await assertSucceeds(
    childDb.collection("guardian_configs").doc(PARENT_UID).update({
      escalationState: "acknowledged",
      updatedAt: pastTime(500),
    })
  );
});

test("8. Owner-scoped FCM device tokens enforce owner isolation and schema validation", async () => {
  const parentDb = testEnv.authenticatedContext(PARENT_UID).firestore();
  const strangerDb = testEnv.authenticatedContext(STRANGER_UID).firestore();
  const ts = pastTime(5000);

  await assertSucceeds(
    parentDb.collection("users").doc(PARENT_UID).collection("devices").doc("dev_android_01").set({
      fcmToken: "fcm_valid_sample_token_1234567890",
      platform: "android",
      appVersion: "0.9.0-qa",
      updatedAt: ts,
    })
  );

  // Owner can list and delete own device token
  await assertSucceeds(parentDb.collection("users").doc(PARENT_UID).collection("devices").get());

  // Stranger cannot read or overwrite parent's FCM token
  await assertFails(strangerDb.collection("users").doc(PARENT_UID).collection("devices").doc("dev_android_01").get());
  await assertFails(
    strangerDb.collection("users").doc(PARENT_UID).collection("devices").doc("dev_android_01").set({
      fcmToken: "hijacked_token_9999999999",
      platform: "android",
      updatedAt: pastTime(1000),
    })
  );

  // Invalid short token or ghost field rejected
  await assertFails(
    parentDb.collection("users").doc(PARENT_UID).collection("devices").doc("dev_bad").set({
      fcmToken: "short",
      platform: "android",
      updatedAt: pastTime(1000),
    })
  );
  await assertSucceeds(parentDb.collection("users").doc(PARENT_UID).collection("devices").doc("dev_android_01").delete());
});


