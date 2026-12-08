package com.gopinath.medreminder.sync

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.FamilyInvitationEntity
import com.gopinath.medreminder.data.db.FamilyRole
import com.gopinath.medreminder.data.db.InvitationStatus
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.domain.ConflictResolver
import com.gopinath.medreminder.reminder.ReminderEngine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

data class RemoteInvitation(val id: String, val ownerUid: String, val ownerName: String, val memberId: String?, val memberName: String, val role: FamilyRole)

/**
 * Offline-first sync. Room is the source of truth on the device; changes made since the last
 * successful sync are pushed, remote changes are pulled and merged with [ConflictResolver].
 *
 * Firestore layout (all private, see firestore.rules):
 *   users/{uid}                                  profile + fcmTokens
 *   users/{uid}/members/{memberId}               family profile
 *   users/{uid}/members/{memberId}/access/{cid}  caregiver/viewer grants (created from an accepted invitation)
 *   users/{uid}/members/{memberId}/{medicines|schedules|doses|inventory}/{id}
 *   users/{uid}/sharedWithMe/{ownerUid_memberId} profiles other people shared with this user
 *   invitations/{id}                             pending invitations, readable by owner and invitee only
 */
@Singleton
class SyncManager @Inject constructor(
    private val firebase: FirebaseGateway,
    private val db: MedDatabase,
    private val settings: SettingsRepository,
    private val session: UserSession,
    private val time: TimeProvider,
    private val engine: ReminderEngine,
) {
    sealed interface Outcome {
        data class Skipped(val reason: String) : Outcome
        data class Success(val pushed: Int, val pulled: Int) : Outcome
        data class Failed(val message: String) : Outcome
    }

    private val mutex = Mutex()

    suspend fun syncNow(): Outcome = mutex.withLock {
        val fs = firebase.firestore() ?: return Outcome.Skipped(FirebaseGateway.NOT_CONFIGURED)
        val uid = firebase.uid ?: return Outcome.Skipped("Sign in to back up and sync.")
        val s = settings.current()
        if (!s.isPremium) return Outcome.Skipped("Cloud backup and sync are part of Premium.")
        val startedAt = time.now()
        try {
            val pushed = push(fs, uid, s.lastSyncAt)
            val pulled = pullOwn(fs, uid, s.lastSyncAt) + pullShared(fs, uid)
            settings.setSyncResult(startedAt, null)
            if (pulled > 0) engine.reconcile("sync")
            Outcome.Success(pushed, pulled)
        } catch (e: Exception) {
            val msg = e.message ?: "Sync failed"
            settings.setSyncResult(startedAt, msg)
            Outcome.Failed(msg)
        }
    }

    private suspend fun push(fs: FirebaseFirestore, uid: String, since: Long): Int {
        val members = db.familyDao().getAll().associateBy { it.id } + db.familyDao().changedSince(since).associateBy { it.id }
        val medicines = db.medicineDao().getAllIncludingDeleted().associateBy { it.id }
        val ops = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any?>>>()

        fun memberRoot(memberId: String) = members[memberId]?.let { m ->
            val owner = if (m.isShared) m.ownerUserId else uid
            fs.collection("users").document(owner).collection("members").document(memberId)
        }

        db.familyDao().changedSince(since).filter { !it.isShared }.forEach { m -> memberRoot(m.id)?.let { ops += it to Mappers.member(m) } }
        db.medicineDao().changedSince(since).forEach { med ->
            if (members[med.familyMemberId]?.isShared == true) return@forEach // only owners edit medicines
            memberRoot(med.familyMemberId)?.let { ops += it.collection("medicines").document(med.id) to Mappers.medicine(med) }
        }
        db.scheduleDao().changedSince(since).forEach { sch ->
            val med = medicines[sch.medicineId] ?: return@forEach
            if (members[med.familyMemberId]?.isShared == true) return@forEach
            memberRoot(med.familyMemberId)?.let { ops += it.collection("schedules").document(sch.id) to Mappers.schedule(sch) }
        }
        // Doses are pushed for owned and shared profiles: caregivers may record doses (rules restrict the fields).
        db.doseDao().changedSince(since).filter { !it.status.isOpen }.forEach { d ->
            memberRoot(d.familyMemberId)?.let { ops += it.collection("doses").document(d.id) to Mappers.dose(d) }
        }
        db.inventoryDao().changedSince(since).forEach { inv ->
            val med = medicines[inv.medicineId] ?: return@forEach
            memberRoot(med.familyMemberId)?.let { ops += it.collection("inventory").document(inv.medicineId) to Mappers.inventory(inv) }
        }
        ops.chunked(400).forEach { chunk ->
            val batch = fs.batch()
            chunk.forEach { (ref, data) -> batch.set(ref, data, SetOptions.merge()) }
            batch.commit().await()
        }
        fs.collection("users").document(uid).set(mapOf("name" to session.current().name, "updatedAt" to time.now()), SetOptions.merge()).await()
        return ops.size
    }

    private suspend fun pullOwn(fs: FirebaseFirestore, uid: String, since: Long): Int {
        var count = 0
        val membersSnap = fs.collection("users").document(uid).collection("members").get().await()
        for (doc in membersSnap.documents) {
            val remote = Mappers.member(doc.data ?: continue, shared = false, role = FamilyRole.OWNER)
            val local = db.familyDao().get(remote.id)
            if (ConflictResolver.pick(local, remote) { it.updatedAt }) { db.familyDao().upsert(remote.copy(profileImage = local?.profileImage, contact = local?.contact)); count++ }
            count += pullMemberData(doc.reference, since)
        }
        return count
    }

    private suspend fun pullShared(fs: FirebaseFirestore, uid: String): Int {
        if (!settings.current().familySharingEnabled) return 0
        var count = 0
        val shares = fs.collection("users").document(uid).collection("sharedWithMe").get().await()
        for (share in shares.documents) {
            val owner = share.getString("ownerUid") ?: continue
            val memberId = share.getString("memberId") ?: continue
            val role = runCatching { FamilyRole.valueOf(share.getString("role") ?: "VIEWER") }.getOrDefault(FamilyRole.VIEWER)
            val ref = fs.collection("users").document(owner).collection("members").document(memberId)
            val memberDoc = runCatching { ref.get().await() }.getOrNull() ?: continue // access revoked
            val data = memberDoc.data ?: continue
            db.familyDao().upsert(Mappers.member(data, shared = true, role = role))
            count++
            if (role != FamilyRole.VIEWER) count += pullMemberData(ref, 0)
        }
        return count
    }

    private suspend fun pullMemberData(ref: com.google.firebase.firestore.DocumentReference, since: Long): Int {
        var count = 0
        for (d in ref.collection("medicines").whereGreaterThan("updatedAt", since).get().await().documents) {
            val remote = Mappers.medicine(d.data ?: continue)
            val local = db.medicineDao().get(remote.id)
            if (ConflictResolver.pick(local, remote) { it.updatedAt }) { db.medicineDao().upsert(remote.copy(photoPath = local?.photoPath)); count++ }
        }
        for (d in ref.collection("schedules").whereGreaterThan("updatedAt", since).get().await().documents) {
            val remote = Mappers.schedule(d.data ?: continue)
            if (db.medicineDao().get(remote.medicineId) == null) continue
            val local = db.scheduleDao().get(remote.id)
            if (ConflictResolver.pick(local, remote) { it.updatedAt }) { db.scheduleDao().upsert(remote); count++ }
        }
        for (d in ref.collection("inventory").whereGreaterThan("updatedAt", since).get().await().documents) {
            val remote = Mappers.inventory(d.data ?: continue)
            if (db.medicineDao().get(remote.medicineId) == null) continue
            val local = db.inventoryDao().forMedicine(remote.medicineId)
            if (ConflictResolver.pick(local, remote) { it.updatedAt }) { db.inventoryDao().upsert(remote.copy(id = local?.id ?: remote.id)); count++ }
        }
        for (d in ref.collection("doses").whereGreaterThan("updatedAt", since).get().await().documents) {
            val remote = Mappers.dose(d.data ?: continue)
            if (db.medicineDao().get(remote.medicineId) == null) continue
            val local = db.doseDao().get(remote.id)
            if (ConflictResolver.pickDose(local, remote)) { db.doseDao().upsert(remote.copy(notifiedAt = local?.notifiedAt)); count++ }
        }
        return count
    }

    // ---- Family invitations -------------------------------------------------------------

    suspend fun publishInvitation(inv: FamilyInvitationEntity, memberName: String) {
        val fs = firebase.firestore() ?: throw IllegalStateException(FirebaseGateway.NOT_CONFIGURED)
        val uid = firebase.uid ?: throw IllegalStateException("Sign in to invite family members.")
        fs.collection("invitations").document(inv.id).set(
            mapOf(
                "ownerUid" to uid, "ownerName" to session.current().name, "memberId" to inv.familyMemberId, "memberName" to memberName,
                "invitedEmail" to inv.invitedEmail, "role" to inv.role.name, "status" to InvitationStatus.PENDING.name, "createdAt" to inv.createdAt,
            ),
        ).await()
    }

    suspend fun revokeInvitation(inv: FamilyInvitationEntity, acceptedUid: String? = null) {
        val fs = firebase.firestore() ?: return
        fs.collection("invitations").document(inv.id).update("status", InvitationStatus.REVOKED.name).await()
        val uid = firebase.uid ?: return
        if (acceptedUid != null && inv.familyMemberId != null) {
            fs.collection("users").document(uid).collection("members").document(inv.familyMemberId).collection("access").document(acceptedUid).delete().await()
        }
    }

    suspend fun fetchMyInvitations(): List<RemoteInvitation> {
        val fs = firebase.firestore() ?: return emptyList()
        val email = firebase.email?.lowercase() ?: return emptyList()
        return fs.collection("invitations").whereEqualTo("invitedEmail", email).whereEqualTo("status", InvitationStatus.PENDING.name).get().await()
            .documents.mapNotNull { d ->
                RemoteInvitation(
                    id = d.id, ownerUid = d.getString("ownerUid") ?: return@mapNotNull null, ownerName = d.getString("ownerName") ?: "Someone",
                    memberId = d.getString("memberId"), memberName = d.getString("memberName") ?: "", role = runCatching { FamilyRole.valueOf(d.getString("role") ?: "") }.getOrDefault(FamilyRole.VIEWER),
                )
            }
    }

    /** Explicit consent step on the invitee's side: only after this does any shared data flow. */
    suspend fun respondToInvitation(inv: RemoteInvitation, accept: Boolean) {
        val fs = firebase.firestore() ?: throw IllegalStateException(FirebaseGateway.NOT_CONFIGURED)
        val uid = firebase.uid ?: throw IllegalStateException("Sign in first.")
        val invRef = fs.collection("invitations").document(inv.id)
        if (!accept) { invRef.update(mapOf("status" to InvitationStatus.DECLINED.name)).await(); return }
        invRef.update(mapOf("status" to InvitationStatus.ACCEPTED.name, "acceptedUid" to uid, "acceptedAt" to FieldValue.serverTimestamp())).await()
        val memberId = inv.memberId ?: return
        fs.collection("users").document(inv.ownerUid).collection("members").document(memberId).collection("access").document(uid)
            .set(mapOf("role" to inv.role.name, "invitationId" to inv.id)).await()
        fs.collection("users").document(uid).collection("sharedWithMe").document("${inv.ownerUid}_$memberId")
            .set(mapOf("ownerUid" to inv.ownerUid, "memberId" to memberId, "role" to inv.role.name, "invitationId" to inv.id)).await()
        settings.setFamilySharing(true)
    }

    suspend fun registerFcmToken(token: String) {
        val fs = firebase.firestore() ?: return
        val uid = firebase.uid ?: return
        fs.collection("users").document(uid).set(mapOf("fcmTokens" to FieldValue.arrayUnion(token)), SetOptions.merge()).await()
    }

    /** Deletes everything this user owns in Firestore (used by "Delete account"). */
    suspend fun deleteCloudData() {
        val fs = firebase.firestore() ?: return
        val uid = firebase.uid ?: return
        val userRef = fs.collection("users").document(uid)
        for (m in userRef.collection("members").get().await().documents) {
            for (sub in listOf("medicines", "schedules", "doses", "inventory", "access")) {
                m.reference.collection(sub).get().await().documents.chunked(400).forEach { chunk ->
                    val b = fs.batch(); chunk.forEach { b.delete(it.reference) }; b.commit().await()
                }
            }
            m.reference.delete().await()
        }
        userRef.collection("sharedWithMe").get().await().documents.forEach { it.reference.delete().await() }
        fs.collection("invitations").whereEqualTo("ownerUid", uid).get().await().documents.forEach { it.reference.delete().await() }
        userRef.delete().await()
    }
}
