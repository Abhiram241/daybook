package com.daybook.app.stretch.android

import com.daybook.app.data.stretch.RoomStretchRunSink
import com.daybook.app.stretch.engine.RunRecorderPort
import com.daybook.app.stretch.engine.RunResult
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Seam for S6: persists a finished/partial run to History. [record] must not block (S6 launches
 * its own app-scoped write; the insert is REPLACE-by-runId so duplicate calls are harmless).
 * To plug in the real implementation, change the @Binds in [StretchRunSinkModule].
 */
fun interface StretchRunSink {
    fun record(result: RunResult)
}

/** Default until S6: keeps runs in memory only (lost on process death). */
@Singleton
class InMemoryStretchRunSink @Inject constructor() : StretchRunSink {
    private val items = CopyOnWriteArrayList<RunResult>()
    val recorded: List<RunResult> get() = items.toList()
    override fun record(result: RunResult) {
        if (items.none { it.runId == result.runId }) items.add(result)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StretchRunSinkModule {
    @Binds
    abstract fun bindSink(impl: RoomStretchRunSink): StretchRunSink
}

class SinkRunRecorder(private val sink: StretchRunSink) : RunRecorderPort {
    override fun record(result: RunResult) = sink.record(result)
}
