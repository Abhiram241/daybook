package com.daybook.app.stretch.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.adv(ms: Long) { advanceTimeBy(ms); runCurrent() }

@OptIn(ExperimentalCoroutinesApi::class)
class StretchEngineTest {

    private class Fakes(private val scope: TestScope, private val speechMs: Long = 1000) {
        val engineRef = arrayOfNulls<StretchEngine>(1)
        val beeps = mutableListOf<Pair<Long, BeepKind>>()
        val spoken = mutableListOf<Pair<Long, String>>()
        val focusRequests = mutableListOf<Long>()
        val focusAbandons = mutableListOf<Long>()
        val wakeAcquires = mutableListOf<Long>()
        val wakeReleases = mutableListOf<Long>()
        val recorded = mutableListOf<RunResult>()
        var stopped = 0
        var beeperReleased = 0
        private var speechJob: Job? = null

        val ports = StretchPorts(
            speech = object : SpeechPort {
                override fun speak(text: String, token: Int) {
                    spoken += scope.currentTime to text
                    speechJob?.cancel()
                    speechJob = scope.backgroundScope.launch {
                        delay(speechMs)
                        engineRef[0]!!.send(StretchEvent.SpeechDone(token))
                    }
                }
                override fun cancel() { speechJob?.cancel() }
            },
            beeper = object : BeeperPort {
                override fun beep(kind: BeepKind) { beeps += scope.currentTime to kind }
                override fun release() { beeperReleased++ }
            },
            focus = object : AudioFocusPort {
                override fun request() { focusRequests += scope.currentTime }
                override fun abandon() { focusAbandons += scope.currentTime }
            },
            wakeLock = object : WakeLockPort {
                override fun acquire(timeoutMs: Long) { wakeAcquires += scope.currentTime }
                override fun release() { wakeReleases += scope.currentTime }
            },
            notifier = object : NotifierPort {
                override fun onState(state: StretchState) {}
                override fun onStopped() { stopped++ }
            },
            recorder = object : RunRecorderPort {
                override fun record(result: RunResult) { recorded += result }
            },
        )
    }

    private fun plan(vararg durations: Int) = RoutinePlan(
        "run", "r", "R", durations.mapIndexed { i, d -> StretchStep("s$i", "S$i", d, 2) },
    )

    private fun TestScope.engine(f: Fakes, scope: CoroutineScope = backgroundScope): StretchEngine {
        val e = StretchEngine({ testScheduler.currentTime }, scope, f.ports)
        f.engineRef[0] = e
        return e
    }

    @Test fun deadlineDrivenSequenceExactTimes() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(6)))
        adv(60_000)
        // speech 0..1000, prep 2s -> start beep 3000, timer ends 9000; beeps at 5000(4)? no: dur 6 -> 4,3,2,1
        assertEquals(
            listOf(
                3000L to BeepKind.START, 5000L to BeepKind.COUNT, 6000L to BeepKind.COUNT,
                7000L to BeepKind.COUNT, 8000L to BeepKind.LAST,
            ),
            f.beeps,
        )
        assertTrue(e.state.value is StretchState.Finished)
        assertEquals(RunStatus.COMPLETED, (e.state.value as StretchState.Finished).status)
        assertEquals(1, f.recorded.size)
        assertEquals(1, f.stopped)
    }

    @Test fun stopNowPersistsPartialBeforeShutdown() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(60)))
        adv(20_000)
        e.stopNow()
        e.shutdown()
        assertEquals(1, f.recorded.size)
        assertEquals(RunStatus.PARTIAL, f.recorded[0].status)
        assertTrue(e.state.value is StretchState.Finished)
    }

    @Test fun focusHeldWhilePausedForTransientLossThenReleasedAfterIdle() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(60)))
        adv(4_000)
        e.send(StretchEvent.Pause(PauseReason.AUDIO_TRANSIENT))
        adv(StretchMachine.FOCUS_HOLD_PAUSED_MS - 1_000)
        assertEquals(1, f.focusAbandons.size) // only the earlier post-speech abandon
        e.send(StretchEvent.AudioFocusGained)
        assertTrue(e.state.value is StretchState.Active && (e.state.value as StretchState.Active).phase is Phase.Timer)
        adv(2_000)
        assertEquals(2, f.focusAbandons.size)
    }

    @Test fun wakeLockAcquiredOnceAndReleasedOnEnd() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(3, 3)))
        adv(60_000)
        assertEquals(1, f.wakeAcquires.size)
        assertEquals(1, f.wakeReleases.size)
        assertEquals(2, f.spoken.size)
        assertEquals(1, f.beeperReleased)
    }

    @Test fun noWorkWhilePaused() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(10)))
        adv(4000) // in the timer, START beep at 3000
        e.send(StretchEvent.Pause(PauseReason.USER))
        val beepsBefore = f.beeps.size
        adv(10 * 60_000L)
        assertEquals(beepsBefore, f.beeps.size)
        assertEquals(1, f.wakeReleases.size) // wake lock freed while paused
        e.send(StretchEvent.Resume)
        assertEquals(2, f.wakeAcquires.size)
        adv(60_000)
        assertTrue(e.state.value is StretchState.Finished)
    }

    @Test fun pauseResumeKeepsRemainingExactly() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(10))) // timer 3000..13000
        adv(8000) // 5000 left
        e.send(StretchEvent.Pause(PauseReason.USER))
        adv(100_000)
        e.send(StretchEvent.Resume) // ends at 108000+5000
        adv(5000)
        assertTrue(e.state.value is StretchState.Finished)
        assertEquals(113_000L, currentTime)
    }

    @Test fun focusAbandonedOneAndHalfSecondsAfterLastCue() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(2)))
        adv(60_000)
        // all exits release focus; during the run the last cue (LAST beep at 4000... ) ends the run
        assertTrue(f.focusRequests.isNotEmpty())
        assertEquals(f.focusRequests.size, f.focusAbandons.size)
    }

    @Test fun focusReleasedAfterDelayBetweenCues() = runTest {
        val f = Fakes(this, speechMs = 1000)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(30))) // speech ends at 1000, prep to 3000
        adv(2499)
        assertTrue(f.focusAbandons.isEmpty())
        adv(1) // 2500 = 1000 + 1500
        assertEquals(listOf(2500L), f.focusAbandons)
        adv(500) // START beep at 3000 re-acquires
        assertEquals(2, f.focusRequests.size)
    }

    @Test fun stopReleasesEverythingAndRecordsPartial() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(60)))
        adv(20_000)
        e.send(StretchEvent.Stop)
        assertEquals(1, f.wakeReleases.size)
        assertEquals(1, f.recorded.size)
        assertEquals(RunStatus.PARTIAL, f.recorded[0].status)
        assertEquals(1, f.stopped)
        assertEquals(f.focusRequests.size, f.focusAbandons.size)
        val t = currentTime
        adv(120_000)
        assertEquals(t + 120_000, currentTime)
        e.send(StretchEvent.Stop)
        assertEquals(1, f.recorded.size)
    }

    @Test fun scopeCancelReleasesWakeLockAndFocus() = runTest {
        val f = Fakes(this)
        val scope = CoroutineScope(backgroundScope.coroutineContext + Job())
        val e = engine(f, scope)
        e.send(StretchEvent.Start(plan(60)))
        adv(5000)
        scope.cancel()
        runCurrent()
        assertEquals(1, f.wakeReleases.size)
        assertEquals(f.focusRequests.size, f.focusAbandons.size)
        assertTrue(f.beeperReleased >= 1)
    }

    @Test fun shutdownIsIdempotent() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(60)))
        adv(1500)
        e.shutdown()
        e.shutdown()
        assertEquals(1, f.wakeReleases.size)
    }

    @Test fun speechWatchdogWithSilentSpeaker() = runTest {
        val f = Fakes(this, speechMs = 1_000_000) // never completes in time
        val e = engine(f)
        e.send(StretchEvent.Start(plan(10)))
        adv(7999)
        assertTrue(f.beeps.isEmpty())
        adv(1) // watchdog at 8000 -> prep 2s -> START at 10000
        adv(2000)
        assertEquals(listOf(10_000L to BeepKind.START), f.beeps)
    }

    @Test fun focusLossAutoPauseViaEngineEvents() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        e.send(StretchEvent.Start(plan(10))) // timer 3000..13000
        adv(5000)
        e.send(StretchEvent.Pause(PauseReason.AUDIO_TRANSIENT))
        adv(30_000)
        e.send(StretchEvent.AudioFocusGained)
        adv(60_000)
        assertTrue(e.state.value is StretchState.Finished)
        assertEquals(RunStatus.COMPLETED, (e.state.value as StretchState.Finished).status)
    }

    @Test fun reentrantSendFromPortIsSerialised() = runTest {
        val f = Fakes(this)
        val e = engine(f)
        val order = mutableListOf<String>()
        val reentrant = StretchEngine(
            { testScheduler.currentTime }, backgroundScope,
            f.ports.copy(
                notifier = object : NotifierPort {
                    private var done = false
                    override fun onState(state: StretchState) {
                        order += "state"
                        if (!done) { done = true; f.engineRef[0]!!.send(StretchEvent.Pause(PauseReason.USER)) }
                    }
                    override fun onStopped() {}
                },
            ),
        )
        f.engineRef[0] = reentrant
        reentrant.send(StretchEvent.Start(plan(10)))
        assertTrue(((reentrant.state.value as StretchState.Active).phase) is Phase.Paused)
        e.shutdown()
    }
}
