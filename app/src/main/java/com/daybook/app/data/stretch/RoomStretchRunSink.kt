package com.daybook.app.data.stretch

import com.daybook.app.data.StretchRepository
import com.daybook.app.data.model.StretchRun
import com.daybook.app.stretch.android.StretchRunSink
import com.daybook.app.stretch.engine.RunResult
import com.daybook.app.util.recordUnhandledException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * S6: persists a finished or partial stretch run to `stretch_runs`. [record] is called on the
 * engine thread, so it only filters + enqueues; the Room write happens on [scope]. Idempotent per
 * run id twice over: an in-process guard drops repeat calls, and the DAO upsert is REPLACE-by-id.
 * No Health Connect write (owner decision).
 */
@Singleton
class RoomStretchRunSink(
    private val write: suspend (StretchRun) -> Unit,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val zone: () -> ZoneId
) : StretchRunSink {

    @Inject
    constructor(repository: StretchRepository) : this(
        write = { repository.recordRun(it) },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        now = System::currentTimeMillis,
        zone = { ZoneId.systemDefault() }
    )

    private val seen = ConcurrentHashMap.newKeySet<String>()

    override fun record(result: RunResult) {
        if (!result.shouldRecord()) return
        if (!seen.add(result.runId)) return
        val row = result.toStretchRun(now(), zone())
        scope.launch {
            try {
                write(row)
            } catch (t: Throwable) {
                // Allow a retry from a later record() call for the same run.
                seen.remove(result.runId)
                if (t is kotlinx.coroutines.CancellationException) throw t
                recordUnhandledException(t)
            }
        }
    }
}
