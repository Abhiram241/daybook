package com.daybook.app.di

import android.content.Context
import androidx.credentials.CredentialManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.ktx.storage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Firebase singletons for the v0.5 sync layer (FIREBASE_0.5_PLAN.md §2).
 *
 * Mirrors [DatabaseModule]: `@Module @InstallIn(SingletonComponent) object` with
 * `@Provides @Singleton` factories. `FirebaseApp` itself is initialised by the
 * `google-services` plugin's generated ContentProvider, so [com.daybook.app.DaybookApplication]
 * needs no change; Firebase's provider is separate from the `androidx.startup`
 * InitializationProvider that the manifest strips WorkManager's initializer from.
 */
@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = Firebase.auth

    @Provides
    @Singleton
    fun provideFirestore(@ApplicationContext ctx: Context): FirebaseFirestore = Firebase.firestore.apply {
        // Offline persistence is on by default on Android; set it explicitly so a future SDK
        // default flip can't silently break offline launch (R9).
        firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
            .build()
        // F-068: the sign-out wipe flags a pending cache clear; clearPersistence() only works
        // before the client's first use, which is right here. Delete the flag only on success.
        runCatching {
            val flag = java.io.File(ctx.noBackupFilesDir, FIRESTORE_CLEAR_FLAG_FILE)
            // L-1: never clear the cache of a signed-in user; discard the stale flag instead.
            when (clearFlagAction(flag.exists(), Firebase.auth.currentUser != null)) {
                ClearFlagAction.CLEAR_CACHE -> clearPersistence()
                    .addOnSuccessListener { if (shouldDeleteClearFlag(true)) runCatching { flag.delete() } }
                ClearFlagAction.DISCARD_FLAG -> runCatching { flag.delete() }
                ClearFlagAction.NONE -> Unit
            }
        }
    }

    @Provides
    @Singleton
    fun provideCredentialManager(@ApplicationContext ctx: Context): CredentialManager =
        CredentialManager.create(ctx)

    // Workout session photos → Firebase Storage backup round (2026-09-20).
    @Provides
    @Singleton
    fun provideFirebaseStorage(): FirebaseStorage = Firebase.storage
}
