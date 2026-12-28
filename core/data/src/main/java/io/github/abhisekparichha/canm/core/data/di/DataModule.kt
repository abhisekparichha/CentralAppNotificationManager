package io.github.abhisekparichha.canm.core.data.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.CategoryEntity
import io.github.abhisekparichha.canm.core.data.db.DatabaseKeyProvider
import io.github.abhisekparichha.canm.core.model.AppClassifier
import io.github.abhisekparichha.canm.core.model.CuratedAppMetadata
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import io.github.abhisekparichha.canm.core.model.DoomScrollDetector
import io.github.abhisekparichha.canm.core.model.NoiseEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Provider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    private val json = Json { ignoreUnknownKeys = true }

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        dbProvider: Provider<CanmDatabase>
    ): CanmDatabase {
        System.loadLibrary("sqlcipher")
        val passphrase = DatabaseKeyProvider.getOrCreatePassphrase(context)
        val factory = SupportOpenHelperFactory(passphrase)

        return Room.databaseBuilder(context, CanmDatabase::class.java, "canm_encrypted.db")
            .openHelperFactory(factory)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        dbProvider.get().categoryDao().upsertAll(
                            DefaultCategories.all.map(CategoryEntity::fromDomain)
                        )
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
