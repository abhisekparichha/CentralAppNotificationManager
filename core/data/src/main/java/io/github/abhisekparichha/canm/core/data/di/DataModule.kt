package io.github.abhisekparichha.canm.core.data.di

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.DatabaseKeyProvider
import io.github.abhisekparichha.canm.core.model.AppClassifier
import io.github.abhisekparichha.canm.core.model.CuratedAppMetadata
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import io.github.abhisekparichha.canm.core.model.DoomScrollDetector
import io.github.abhisekparichha.canm.core.model.NoiseEngine
import kotlinx.serialization.json.Json
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    private const val TAG = "DataModule"
    private const val DB_NAME = "canm_encrypted.db"
    private val json = Json { ignoreUnknownKeys = true }

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): CanmDatabase {
        System.loadLibrary("sqlcipher")
        val passphrase = DatabaseKeyProvider.getOrCreatePassphrase(
            context = context,
            onKeyReset = { context.deleteDatabase(DB_NAME) }
        )
        val factory = SupportOpenHelperFactory(passphrase)

        return Room.databaseBuilder(context, CanmDatabase::class.java, DB_NAME)
            .openHelperFactory(factory)
            .addMigrations(CanmDatabase.MIGRATION_1_2)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    // Insert synchronously inside onCreate transaction to eliminate race with first queries.
                    for (cat in DefaultCategories.all) {
                        val values = ContentValues().apply {
                            put("id", cat.id)
                            put("name", cat.name)
                            put("colorHex", cat.colorHex)
                            put("notifMode", cat.notifMode.name)
                            put("sortOrder", cat.sortOrder)
                            put("isFeed", if (cat.isFeed) 1 else 0)
                            put("isProtected", if (cat.isProtected) 1 else 0)
                            put("isSmart", if (cat.isSmart) 1 else 0)
                        }
                        db.insert("categories", SQLiteDatabase.CONFLICT_REPLACE, values)
                    }
                }
            })
            .build()
    }

    @Provides
    @Singleton
    fun provideAppClassifier(@ApplicationContext context: Context): AppClassifier {
        val curated = runCatching {
            val raw = context.assets.open("curated_apps.json").bufferedReader().use { it.readText() }
            json.decodeFromString<List<CuratedAppMetadata>>(raw)
        }.onFailure { err ->
            Log.e(TAG, "Failed to load curated_apps.json; falling back to empty curated map", err)
        }.getOrDefault(emptyList())
        return AppClassifier(curated)
    }

    @Provides
    @Singleton
    fun provideNoiseEngine(): NoiseEngine = NoiseEngine()

    @Provides
    @Singleton
    fun provideDoomScrollDetector(): DoomScrollDetector = DoomScrollDetector()
}
