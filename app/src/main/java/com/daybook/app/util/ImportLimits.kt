package com.daybook.app.util

/** Largest backup file the app will import (a backup with workout photos can be tens of MB). */
const val BACKUP_IMPORT_MAX_BYTES: Long = 48L * 1024 * 1024

/**
 * True when a reported file [size] exceeds [cap]. An unknown size (`null`) is NOT over the cap
 * here: the bounded read ([StorageUtils.readTextCapped]) enforces the limit for that case.
 */
fun isOverImportCap(size: Long?, cap: Long = BACKUP_IMPORT_MAX_BYTES): Boolean =
    size != null && size > cap
