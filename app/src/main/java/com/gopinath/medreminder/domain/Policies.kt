package com.gopinath.medreminder.domain

import com.gopinath.medreminder.data.db.FamilyRole

/** What a family role may do with a member's records. Enforced in the UI and mirrored in firestore.rules. */
object FamilyPermissions {
    fun canViewMedicineDetails(role: FamilyRole) = role == FamilyRole.OWNER || role == FamilyRole.CAREGIVER
    fun canRecordDoses(role: FamilyRole) = role == FamilyRole.OWNER || role == FamilyRole.CAREGIVER
    fun canEditMedicines(role: FamilyRole) = role == FamilyRole.OWNER
    fun canManageSharing(role: FamilyRole) = role == FamilyRole.OWNER
    fun canSeeCompletionSummary(role: FamilyRole) = true
}

object PlanLimits {
    const val FREE_ACTIVE_MEDICINES = 5
    const val FREE_PROFILES = 1
    const val PREMIUM_PROFILES = 10
    const val FREE_HISTORY_DAYS = 30L

    fun canAddActiveMedicine(isPremium: Boolean, activeCount: Int) = isPremium || activeCount < FREE_ACTIVE_MEDICINES
    fun canAddProfile(isPremium: Boolean, ownedProfiles: Int) = if (isPremium) ownedProfiles < PREMIUM_PROFILES else ownedProfiles < FREE_PROFILES
}

/**
 * Last-write-wins on updatedAt, except that a resolved dose (taken / skipped / missed) is never
 * reverted to an open state by an older or concurrent "pending" copy from another device.
 */
object ConflictResolver {
    fun <T> pick(local: T?, remote: T, localUpdatedAt: (T) -> Long): Boolean {
        if (local == null) return true
        return localUpdatedAt(remote) > localUpdatedAt(local)
    }

    fun pickDose(
        local: com.gopinath.medreminder.data.db.DoseRecordEntity?,
        remote: com.gopinath.medreminder.data.db.DoseRecordEntity,
    ): Boolean {
        if (local == null) return true
        val localResolved = !local.status.isOpen
        val remoteResolved = !remote.status.isOpen
        if (localResolved && !remoteResolved) return false
        if (!localResolved && remoteResolved) return true
        return remote.updatedAt > local.updatedAt
    }
}
