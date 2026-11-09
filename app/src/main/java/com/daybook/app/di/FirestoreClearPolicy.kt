package com.daybook.app.di

/** Name of the no-backup flag file the sign-out wipe writes (see CloudSyncRepository). */
const val FIRESTORE_CLEAR_FLAG_FILE = "firestore_clear_pending"

/** Clear Firestore's on-disk cache at cold start only when the sign-out wipe left the flag. */
fun shouldClearFirestorePersistence(flagExists: Boolean): Boolean = flagExists

/** Delete the flag only after the clear succeeded, so a failed clear is retried next cold start. */
fun shouldDeleteClearFlag(clearSucceeded: Boolean): Boolean = clearSucceeded
