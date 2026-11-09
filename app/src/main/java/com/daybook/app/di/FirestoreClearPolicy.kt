package com.daybook.app.di

/** Name of the no-backup flag file the sign-out wipe writes (see CloudSyncRepository). */
const val FIRESTORE_CLEAR_FLAG_FILE = "firestore_clear_pending"

/** Clear Firestore's on-disk cache at cold start only when the sign-out wipe left the flag. */
fun shouldClearFirestorePersistence(flagExists: Boolean): Boolean = flagExists

/** Delete the flag only after the clear succeeded, so a failed clear is retried next cold start. */
fun shouldDeleteClearFlag(clearSucceeded: Boolean): Boolean = clearSucceeded

/** L-1: what to do with the clear-pending flag at cold start. */
enum class ClearFlagAction { NONE, CLEAR_CACHE, DISCARD_FLAG }

/**
 * L-1: the flag belongs to a sign-out. If a user is signed in again, the cache holds that user's
 * queued offline writes: drop the stale flag instead of clearing.
 */
fun clearFlagAction(flagExists: Boolean, userSignedIn: Boolean): ClearFlagAction = when {
    !flagExists -> ClearFlagAction.NONE
    userSignedIn -> ClearFlagAction.DISCARD_FLAG
    else -> ClearFlagAction.CLEAR_CACHE
}
