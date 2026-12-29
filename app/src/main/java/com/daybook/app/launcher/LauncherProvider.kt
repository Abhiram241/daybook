package com.daybook.app.launcher

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import com.daybook.app.data.hydration.HydrationRepository
import com.daybook.app.data.local.AppDatabase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlin.math.roundToInt

/**
 * Today's water, food and habits for the Webline home-screen launcher, plus "add water".
 * Guarded by the signature-level permission LAUNCHER_DATA: only apps signed with Daybook's key can call it.
 */
class LauncherProvider : ContentProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun database(): AppDatabase
        fun hydration(): HydrationRepository
    }

    private val lock = Any()

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        val deps = EntryPointAccessors.fromApplication(ctx.applicationContext, Deps::class.java)
        val token = Binder.clearCallingIdentity()
        try {
            return synchronized(lock) {
                runBlocking {
                    val today = LocalDate.now()
                    when (method) {
                        "summary" -> Unit
                        "add_water" -> {
                            val delta = extras?.getInt("ml") ?: 0
                            require(delta in -5000..5000) { "ml out of range" }
                            val current = deps.hydration().getDay(today)?.amountMl ?: 0
                            deps.hydration().setDay(today, (current + delta).coerceIn(0, 20_000))
                        }
                        else -> return@runBlocking null
                    }
                    summary(deps, today)
                }
            }
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private suspend fun summary(deps: Deps, today: LocalDate): Bundle = Bundle().apply {
        putInt("water_ml", deps.hydration().getDay(today)?.amountMl ?: 0)
        val db = deps.database().openHelper.readableDatabase
        val date = arrayOf<Any?>(today.toString())
        db.query("SELECT nutrition_calories, nutrition_protein_grams FROM health_days WHERE local_date = ?", date).use { c ->
            if (c.moveToFirst()) {
                if (!c.isNull(0)) putInt("kcal", c.getFloat(0).roundToInt())
                if (!c.isNull(1)) putInt("protein", c.getFloat(1).roundToInt())
            }
        }
        val names = ArrayList<String>()
        val done = ArrayList<Boolean>()
        db.query(
            "SELECT h.title, MIN(o.status IN ('COMPLETED','LOGGED')) FROM habit_occurrences o " +
                "JOIN habits h ON h.id = o.habit_id WHERE o.local_date = ? AND h.is_archived = 0 " +
                "GROUP BY h.id ORDER BY MIN(o.scheduled_for)", date,
        ).use { c ->
            while (c.moveToNext()) {
                names += c.getString(0)
                done += c.getInt(1) == 1
            }
        }
        putStringArrayList("habit_names", names)
        putBooleanArray("habit_done", done.toBooleanArray())
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
