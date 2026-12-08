package com.gopinath.medreminder.data.repo

import com.gopinath.medreminder.core.util.Ids
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.Relationship
import com.gopinath.medreminder.data.db.UserEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** The person using this device: a local guest or a signed-in account. Always has a "Self" profile. */
@Singleton
class UserSession @Inject constructor(private val db: MedDatabase, private val time: TimeProvider) {
    val user: Flow<UserEntity?> = db.userDao().observe()

    suspend fun current(): UserEntity = db.userDao().get() ?: createLocal("You", null)

    suspend fun actorName(): String = current().name

    suspend fun createLocal(name: String, email: String?, id: String = "local-" + Ids.new()): UserEntity {
        val now = time.now()
        val user = UserEntity(id = id, name = name.ifBlank { "You" }, email = email, profileImage = null, createdAt = now)
        db.userDao().upsert(user)
        ensureSelfProfile(user)
        return user
    }

    suspend fun updateProfile(name: String, email: String?, image: String?) {
        val u = current()
        val updated = u.copy(name = name.ifBlank { u.name }, email = email ?: u.email, profileImage = image ?: u.profileImage)
        db.userDao().upsert(updated)
        db.familyDao().getSelf()?.let { self ->
            db.familyDao().upsert(self.copy(name = updated.name, profileImage = updated.profileImage, updatedAt = time.now()))
        }
    }

    /** Re-keys the local user to a signed-in account id while keeping all local data. */
    suspend fun adoptAccount(uid: String, name: String?, email: String?) {
        val existing = db.userDao().get()
        val now = time.now()
        db.userDao().clear()
        val user = UserEntity(uid, name?.takeIf { it.isNotBlank() } ?: existing?.name ?: "You", email, existing?.profileImage, existing?.createdAt ?: now)
        db.userDao().upsert(user)
        db.familyDao().getAll().filter { !it.isShared }.forEach { db.familyDao().upsert(it.copy(ownerUserId = uid, updatedAt = now)) }
        ensureSelfProfile(user)
    }

    suspend fun ensureSelfProfile(user: UserEntity): FamilyMemberEntity {
        db.familyDao().getSelf()?.let { return it }
        val now = time.now()
        val self = FamilyMemberEntity(
            id = "self-" + user.id, ownerUserId = user.id, name = user.name, relationship = Relationship.SELF,
            colorIndex = 0, createdAt = now, updatedAt = now,
        )
        db.familyDao().upsert(self)
        return self
    }
}
