package com.gopinath.medreminder.di

import android.content.Context
import androidx.room.Room
import com.gopinath.medreminder.core.util.DatabaseKeyProvider
import com.gopinath.medreminder.core.util.SystemTimeProvider
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.reminder.AlarmScheduler
import com.gopinath.medreminder.reminder.AndroidAlarmScheduler
import com.gopinath.medreminder.reminder.AndroidDoseNotifier
import com.gopinath.medreminder.reminder.DoseNotifier
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): MedDatabase {
        // SQLCipher-encrypted database; the key lives wrapped in the Android Keystore.
        System.loadLibrary("sqlcipher")
        val factory = SupportOpenHelperFactory(DatabaseKeyProvider(context).passphrase())
        return Room.databaseBuilder(context, MedDatabase::class.java, MedDatabase.NAME)
            .openHelperFactory(factory)
            .addMigrations(*MedDatabase.MIGRATIONS)
            .build()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds abstract fun time(impl: SystemTimeProvider): TimeProvider
    @Binds abstract fun alarms(impl: AndroidAlarmScheduler): AlarmScheduler
    @Binds abstract fun notifier(impl: AndroidDoseNotifier): DoseNotifier
}
