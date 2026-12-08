// Sends the profile owner a "family activity" push when a caregiver records a dose.
// The payload never contains medicine names: the app fetches details through authenticated sync.
const { onDocumentWritten } = require("firebase-functions/v2/firestore");
const admin = require("firebase-admin");
admin.initializeApp();

exports.familyDoseActivity = onDocumentWritten("users/{ownerUid}/members/{memberId}/doses/{doseId}", async (event) => {
  const before = event.data.before.exists ? event.data.before.data() : null;
  const after = event.data.after.exists ? event.data.after.data() : null;
  if (!after || (before && before.status === after.status)) return;
  if (!["TAKEN", "SKIPPED"].includes(after.status)) return;

  const { ownerUid, memberId } = event.params;
  const db = admin.firestore();
  const owner = await db.doc(`users/${ownerUid}`).get();
  // Only notify when someone other than the owner recorded it.
  if (!after.recordedBy || after.recordedBy === owner.get("name")) return;

  const member = await db.doc(`users/${ownerUid}/members/${memberId}`).get();
  const tokens = owner.get("fcmTokens") || [];
  if (tokens.length === 0) return;

  const verb = after.status === "TAKEN" ? "recorded a dose as taken" : "marked a dose as skipped";
  await admin.messaging().sendEachForMulticast({
    tokens,
    data: { title: "Family activity", body: `${after.recordedBy} ${verb} for ${member.get("name") || "a family member"}.` },
    android: { priority: "normal" },
  });
});
