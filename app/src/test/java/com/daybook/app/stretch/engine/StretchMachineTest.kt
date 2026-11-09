package com.daybook.app.stretch.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fake-clock driver: feeds events at explicit times, fires Ticks exactly at machine deadlines. */
private class Driver(plan: RoutinePlan, ttsUnavailable: Boolean = false, startAt: Long = 0) {
    var state: StretchState = StretchState.Idle
    val log = mutableListOf<Pair<Long, Effect>>()
    var now = startAt

    init { send(StretchEvent.Start(plan, ttsUnavailable), startAt) }

    fun send(e: StretchEvent, at: Long = now): Transition {
        now = at
        val t = StretchMachine.reduce(state, e, at)
        state = t.state
        t.effects.forEach { log += at to it }
        return t
    }

    /** Fire deadline Ticks up to and including [t]; leaves the clock at [t]. */
    fun advanceTo(t: Long) {
        while (true) {
            val d = StretchMachine.nextDeadlineMs(state) ?: break
            if (d > t) break
            send(StretchEvent.Tick, d)
        }
        now = t
    }

    val active get() = state as StretchState.Active
    fun token() = active.speechToken
    fun beeps() = log.filter { it.second is Effect.Beep }.map { it.first to (it.second as Effect.Beep).kind }
    fun speaks() = log.filter { it.second is Effect.Speak }.map { it.first to (it.second as Effect.Speak).text }
    fun count(pred: (Effect) -> Boolean) = log.count { pred(it.second) }
    fun clearLog() = log.clear()
}

private fun step(name: String, dur: Int, prep: Int = 5) = StretchStep("id-$name", name, dur, prep)
private fun plan(vararg s: StretchStep) = RoutinePlan("run1", "r1", "Routine", s.toList())

class StretchMachineTest {

    @Test fun fullSequenceExactTimes() {
        val d = Driver(plan(step("A", 10), step("B", 10), step("C", 10)))
        assertEquals(listOf(0L to "A"), d.speaks())
        d.send(StretchEvent.SpeechDone(d.token()), 1200)
        // prep 5s -> start beep at 6200, timer ends 16200
        d.advanceTo(6199)
        assertTrue(d.beeps().isEmpty())
        d.advanceTo(6200)
        assertEquals(listOf(6200L to BeepKind.START), d.beeps())
        d.advanceTo(16199)
        assertEquals(
            listOf(
                6200L to BeepKind.START,
                12200L to BeepKind.COUNT, 13200L to BeepKind.COUNT, 14200L to BeepKind.COUNT,
                15200L to BeepKind.LAST,
            ),
            d.beeps(),
        )
        d.advanceTo(16200)
        assertEquals(1, d.active.index)
        assertEquals(listOf(0L to "A", 16200L to "B"), d.speaks())
    }

    @Test fun lastStepEndsWithCompletionAndNoExtraSpeech() {
        val d = Driver(plan(step("A", 5, 1)))
        d.send(StretchEvent.SpeechDone(d.token()), 100)
        d.advanceTo(100 + 1000 + 5000)
        val fin = d.state as StretchState.Finished
        assertEquals(RunStatus.COMPLETED, fin.status)
        assertEquals(1, fin.completed)
        assertEquals(1, d.speaks().size)
        assertEquals(1, d.count { it is Effect.Persist })
        assertEquals(1, d.count { it is Effect.Stop })
        assertEquals(1, d.count { it is Effect.ReleaseWakeLock })
        assertNull(StretchMachine.nextDeadlineMs(d.state))
    }

    private fun beepsForDuration(sec: Int): List<Pair<Long, BeepKind>> {
        val d = Driver(plan(step("A", sec, 0)), ttsUnavailable = true)
        d.advanceTo(sec * 1000L + 1)
        return d.beeps()
    }

    @Test fun durationBeepSets() {
        assertEquals(listOf(0L to BeepKind.START), beepsForDuration(1))
        assertEquals(listOf(0L to BeepKind.START, 1000L to BeepKind.LAST), beepsForDuration(2))
        assertEquals(
            listOf(0L to BeepKind.START, 1000L to BeepKind.COUNT, 2000L to BeepKind.LAST), beepsForDuration(3),
        )
        assertEquals(
            listOf(0L to BeepKind.START, 1000L to BeepKind.COUNT, 2000L to BeepKind.COUNT, 3000L to BeepKind.LAST),
            beepsForDuration(4),
        )
        assertEquals(
            listOf(
                0L to BeepKind.START, 1000L to BeepKind.COUNT, 2000L to BeepKind.COUNT,
                3000L to BeepKind.COUNT, 4000L to BeepKind.LAST,
            ),
            beepsForDuration(5),
        )
    }

    @Test fun durationIsClamped() {
        val d = Driver(plan(step("A", 0, 0), step("B", 99999, 9999)), ttsUnavailable = true)
        assertEquals(1, d.active.step.durationSec)
        d.advanceTo(1000)
        assertEquals(3600, d.active.step.durationSec)
        assertEquals(600, d.active.step.prepSec)
    }

    @Test fun prepRoutineDefaultAndOverride() {
        assertEquals(5, resolvePrepSec(5, null))
        assertEquals(2, resolvePrepSec(5, 2))
        val d = Driver(plan(step("A", 6, resolvePrepSec(5, null)), step("B", 6, resolvePrepSec(5, 2))))
        d.send(StretchEvent.SpeechDone(d.token()), 0)
        d.advanceTo(5000)
        assertEquals(5000L, d.beeps().first().first)
        d.advanceTo(11000) // A ends, B speaks at 11000
        d.send(StretchEvent.SpeechDone(d.token()), 11500)
        d.advanceTo(13500)
        assertEquals(13500L, d.beeps().first { it.first > 11000 }.first)
    }

    @Test fun zeroPrepBeepsRightAfterSpeech() {
        val d = Driver(plan(step("A", 10, 0)))
        d.send(StretchEvent.SpeechDone(d.token()), 700)
        assertEquals(listOf(700L to BeepKind.START), d.beeps())
    }

    @Test fun lateTickDropsMissedBeeps() {
        val d = Driver(plan(step("A", 10, 0)), ttsUnavailable = true)
        d.advanceTo(0)
        d.clearLog()
        // jump to remaining 2500 ms: only the "3" beep is due, 4 is dropped
        d.send(StretchEvent.Tick, 7500)
        assertEquals(listOf(7500L to BeepKind.COUNT), d.beeps())
        assertEquals(3, (d.active.phase as Phase.Timer).lastBeepRemaining)
        d.send(StretchEvent.Tick, 7600)
        assertEquals(1, d.beeps().size)
        d.advanceTo(10000)
        assertEquals(listOf(7500L to BeepKind.COUNT, 8000L to BeepKind.COUNT, 9000L to BeepKind.LAST), d.beeps())
    }

    @Test fun pauseInSpeakingCancelsAndResumeRespeaks() {
        val d = Driver(plan(step("A", 10)))
        val oldToken = d.token()
        d.send(StretchEvent.Pause(PauseReason.USER), 300)
        assertEquals(1, d.count { it is Effect.CancelSpeech })
        assertNull(StretchMachine.nextDeadlineMs(d.state))
        d.send(StretchEvent.SpeechDone(oldToken), 400) // stale/cancel callback ignored
        assertTrue(d.active.phase is Phase.Paused)
        d.send(StretchEvent.Resume, 5000)
        assertEquals(listOf(0L to "A", 5000L to "A"), d.speaks())
        d.send(StretchEvent.SpeechDone(oldToken), 5100) // still stale
        assertTrue(d.active.phase is Phase.Speaking)
        d.send(StretchEvent.SpeechDone(d.token()), 5200)
        assertTrue(d.active.phase is Phase.Prep)
    }

    @Test fun pauseInPrepFreezesRemaining() {
        val d = Driver(plan(step("A", 10)))
        d.send(StretchEvent.SpeechDone(d.token()), 1000) // prep ends 6000
        d.send(StretchEvent.Pause(PauseReason.USER), 3000) // 3000 left
        assertEquals(3000L, (d.active.phase as Phase.Paused).remainingMs)
        d.advanceTo(100_000)
        assertTrue(d.beeps().isEmpty())
        d.send(StretchEvent.Resume, 100_000)
        assertEquals(103_000L, (d.active.phase as Phase.Prep).endsAtMs)
        d.advanceTo(103_000)
        assertEquals(listOf(103_000L to BeepKind.START), d.beeps())
    }

    @Test fun pauseInTimerNoDriftAndNoRepeatedBeep() {
        val d = Driver(plan(step("A", 10, 0)), ttsUnavailable = true) // timer 0..10000
        d.advanceTo(7000) // beep 3 fired at 7000 exactly
        d.send(StretchEvent.Pause(PauseReason.USER), 7000)
        assertEquals(3000L, (d.active.phase as Phase.Paused).remainingMs)
        d.advanceTo(50_000)
        d.send(StretchEvent.Resume, 50_000)
        d.send(StretchEvent.Tick, 50_000) // spurious tick: no repeat of the "3" beep
        assertEquals(listOf(0L, 6000L, 7000L), d.beeps().map { it.first })
        d.advanceTo(52_999)
        assertEquals(listOf(0L, 6000L, 7000L, 51_000L, 52_000L), d.beeps().map { it.first })
        assertEquals(BeepKind.LAST, d.beeps().last().second)
    }

    @Test fun activeTimeExcludesPause() {
        val d = Driver(plan(step("A", 10, 0)), ttsUnavailable = true)
        d.send(StretchEvent.Pause(PauseReason.USER), 2000)
        d.send(StretchEvent.Resume, 12_000)
        d.send(StretchEvent.Pause(PauseReason.USER), 13_000)
        d.send(StretchEvent.Stop, 20_000)
        val fin = d.state as StretchState.Finished
        assertEquals(3000L, fin.activeMs)
        assertEquals(RunStatus.DISCARDED, fin.status)
    }

    @Test fun resumeContinuesTimerThenFinishes() {
        val d = Driver(plan(step("A", 10, 0)), ttsUnavailable = true)
        d.send(StretchEvent.Pause(PauseReason.USER), 4000)
        d.send(StretchEvent.Resume, 9000) // 6000 left -> ends 15000
        d.advanceTo(15_000)
        assertEquals(RunStatus.COMPLETED, (d.state as StretchState.Finished).status)
        assertEquals(10_000L, (d.state as StretchState.Finished).activeMs)
    }

    @Test fun nextRestartsFullFlowForNextStretch() {
        val d = Driver(plan(step("A", 10), step("B", 10), step("C", 10)))
        d.send(StretchEvent.SpeechDone(d.token()), 100)
        d.advanceTo(6000) // in timer of A
        d.send(StretchEvent.Next, 7000)
        assertEquals(1, d.active.index)
        assertTrue(d.active.phase is Phase.Speaking)
        assertEquals(7000L to "B", d.speaks().last())
        assertEquals(0, d.active.completed) // skipped, not completed
    }

    @Test fun nextWhilePausedUnpausesAndReacquiresWakeLock() {
        val d = Driver(plan(step("A", 10), step("B", 10)))
        d.send(StretchEvent.Pause(PauseReason.USER), 100)
        val before = d.count { it is Effect.AcquireWakeLock }
        d.send(StretchEvent.Next, 200)
        assertEquals(before + 1, d.count { it is Effect.AcquireWakeLock })
        assertTrue(d.active.phase is Phase.Speaking)
        assertEquals(1, d.active.index)
    }

    @Test fun prevRestartsAndFirstRestartsItself() {
        val d = Driver(plan(step("A", 10), step("B", 10)))
        d.send(StretchEvent.Prev, 500)
        assertEquals(0, d.active.index)
        assertEquals(listOf(0L to "A", 500L to "A"), d.speaks())
        d.send(StretchEvent.SpeechDone(d.token()), 600)
        d.send(StretchEvent.Next, 700)
        d.send(StretchEvent.Prev, 800)
        assertEquals(0, d.active.index)
        assertTrue(d.active.phase is Phase.Speaking) // prep restarts too (speech + prep flow)
    }

    @Test fun nextOnLastWithRealTimeIsPartialNotCompleted() {
        val d = Driver(plan(step("A", 10)))
        d.send(StretchEvent.Next, 12_000)
        val fin = d.state as StretchState.Finished
        assertEquals(RunStatus.PARTIAL, fin.status)
        assertEquals(0, fin.completed)
        assertEquals(1, d.count { it is Effect.Persist })
    }

    @Test fun nextMashedThroughRoutineIsDiscardedNotCompleted() {
        val d = Driver(plan(step("A", 30), step("B", 30), step("C", 30)))
        d.send(StretchEvent.Next, 300)
        d.send(StretchEvent.Next, 600)
        d.send(StretchEvent.Next, 900)
        val fin = d.state as StretchState.Finished
        assertEquals(RunStatus.DISCARDED, fin.status)
        assertEquals(0, d.count { it is Effect.Persist })
    }

    @Test fun naturalFinishAfterSkipIsPartialNotCompleted() {
        val d = Driver(plan(step("A", 10, 0), step("B", 10, 0)), ttsUnavailable = true)
        d.send(StretchEvent.Next, 1000) // skip A
        d.advanceTo(11_000) // B runs fully
        val fin = d.state as StretchState.Finished
        assertEquals(RunStatus.PARTIAL, fin.status)
        assertEquals(1, fin.completed)
    }

    @Test fun naturalFullCompletionIsCompleted() {
        val d = Driver(plan(step("A", 10, 0), step("B", 10, 0)), ttsUnavailable = true)
        d.advanceTo(20_000)
        assertEquals(RunStatus.COMPLETED, (d.state as StretchState.Finished).status)
    }

    @Test fun transientPauseHoldsFocusAndFocusGainResumes() {
        val d = Driver(plan(step("A", 30, 0)), ttsUnavailable = true)
        d.clearLog()
        d.send(StretchEvent.Pause(PauseReason.AUDIO_TRANSIENT), 2000)
        assertEquals(1, d.count { it is Effect.HoldFocus })
        assertEquals(0, d.count { it is Effect.ReleaseFocusLater })
        d.send(StretchEvent.AudioFocusGained, 60_000)
        assertTrue(d.active.phase is Phase.Timer)
        assertEquals(1, d.count { it is Effect.ReleaseFocusLater }) // normal 1.5 s release after resume
    }

    @Test fun userPauseStillReleasesFocusLater() {
        val d = Driver(plan(step("A", 30, 0)), ttsUnavailable = true)
        d.clearLog()
        d.send(StretchEvent.Pause(PauseReason.USER), 2000)
        assertEquals(0, d.count { it is Effect.HoldFocus })
        assertEquals(1, d.count { it is Effect.ReleaseFocusLater })
    }

    @Test fun nextPrevWhilePausedByCallStaysPausedAndSilent() {
        val d = Driver(plan(step("A", 30), step("B", 30), step("C", 30)))
        d.send(StretchEvent.Pause(PauseReason.CALL), 100)
        d.clearLog()
        d.send(StretchEvent.Next, 200)
        assertEquals(1, d.active.index)
        assertEquals(PauseReason.CALL, d.active.pausedBy)
        d.send(StretchEvent.Prev, 300)
        assertEquals(0, d.active.index)
        assertEquals(PauseReason.CALL, d.active.pausedBy)
        assertEquals(0, d.count { it is Effect.Speak || it is Effect.Beep || it is Effect.AcquireWakeLock })
        d.send(StretchEvent.Resume, 400)
        assertTrue(d.active.phase is Phase.Speaking)
    }

    @Test fun prevAndNextExtendWakeLockWhenRunning() {
        val d = Driver(plan(step("A", 30), step("B", 30)))
        d.clearLog()
        d.send(StretchEvent.Prev, 500)
        d.send(StretchEvent.Next, 600)
        assertEquals(2, d.count { it is Effect.ExtendWakeLock })
    }

    @Test fun stopThreshold() {
        val under = Driver(plan(step("A", 60, 0)), ttsUnavailable = true)
        under.send(StretchEvent.Stop, 9_999)
        assertEquals(RunStatus.DISCARDED, (under.state as StretchState.Finished).status)
        assertEquals(0, under.count { it is Effect.Persist })
        assertEquals(1, under.count { it is Effect.Stop })

        val over = Driver(plan(step("A", 60, 0)), ttsUnavailable = true)
        over.send(StretchEvent.Stop, 10_000)
        val fin = over.state as StretchState.Finished
        assertEquals(RunStatus.PARTIAL, fin.status)
        assertEquals(10_000L, fin.activeMs)
        val p = over.log.map { it.second }.filterIsInstance<Effect.Persist>().single().result
        assertEquals(RunStatus.PARTIAL, p.status)
        assertEquals(10_000L, p.activeMs)
        assertEquals(0, p.completed)
        assertEquals(1, p.total)
    }

    @Test fun stopTwiceIsIdempotentAndPersistOnce() {
        val d = Driver(plan(step("A", 60, 0)), ttsUnavailable = true)
        d.send(StretchEvent.Stop, 20_000)
        d.send(StretchEvent.Stop, 21_000)
        assertEquals(1, d.count { it is Effect.Persist })
        assertEquals(1, d.count { it is Effect.Stop })
        assertEquals(1, d.count { it is Effect.ReleaseWakeLock })
    }

    @Test fun stopWhileSpeakingCancelsSpeech() {
        val d = Driver(plan(step("A", 10)))
        d.send(StretchEvent.Stop, 50)
        assertEquals(1, d.count { it is Effect.CancelSpeech })
    }

    @Test fun ttsUnavailableSkipsSpeech() {
        val d = Driver(plan(step("A", 10), step("B", 10)), ttsUnavailable = true)
        assertTrue(d.speaks().isEmpty())
        assertTrue(d.active.phase is Phase.Prep)
        d.advanceTo(5000 + 10_000)
        assertTrue(d.speaks().isEmpty())
        assertEquals(1, d.active.index)
    }

    @Test fun ttsUnavailableEventWhileSpeakingActsAsDone() {
        val d = Driver(plan(step("A", 10)))
        d.send(StretchEvent.TtsUnavailable, 100)
        assertTrue(d.active.phase is Phase.Prep)
        assertEquals(5100L, (d.active.phase as Phase.Prep).endsAtMs)
    }

    @Test fun speechFailedActsAsDone() {
        val d = Driver(plan(step("A", 10)))
        d.send(StretchEvent.SpeechFailed(d.token()), 10)
        assertTrue(d.active.phase is Phase.Prep)
    }

    @Test fun speechWatchdogForcesDoneAt8s() {
        val d = Driver(plan(step("A", 10)))
        assertEquals(8000L, StretchMachine.nextDeadlineMs(d.state))
        d.send(StretchEvent.Tick, 7999)
        assertTrue(d.active.phase is Phase.Speaking)
        d.send(StretchEvent.Tick, 8000)
        assertEquals(13_000L, (d.active.phase as Phase.Prep).endsAtMs)
        assertEquals(1, d.count { it is Effect.CancelSpeech })
    }

    @Test fun transientFocusLossAutoPausesAndResumes() {
        val d = Driver(plan(step("A", 10, 0)), ttsUnavailable = true)
        d.send(StretchEvent.Pause(PauseReason.AUDIO_TRANSIENT), 3000)
        assertEquals(PauseReason.AUDIO_TRANSIENT, d.active.pausedBy)
        d.send(StretchEvent.AudioFocusGained, 8000)
        assertNull(d.active.pausedBy)
        assertEquals(15_000L, (d.active.phase as Phase.Timer).endsAtMs)
    }

    @Test fun focusGainDoesNotResumeOtherReasons() {
        for (r in listOf(PauseReason.USER, PauseReason.AUDIO_LOST, PauseReason.CALL, PauseReason.NOISY)) {
            val d = Driver(plan(step("A", 10, 0)), ttsUnavailable = true)
            d.send(StretchEvent.Pause(r), 1000)
            d.send(StretchEvent.AudioFocusGained, 2000)
            assertEquals(r, d.active.pausedBy)
            d.send(StretchEvent.Resume, 3000)
            assertNull(d.active.pausedBy)
        }
    }

    @Test fun strongerPauseReasonBeatsTransientAudio() {
        val d = Driver(plan(step("A", 10, 0)), ttsUnavailable = true)
        d.send(StretchEvent.Pause(PauseReason.AUDIO_TRANSIENT), 1000)
        d.send(StretchEvent.Pause(PauseReason.CALL), 1500)
        d.send(StretchEvent.AudioFocusGained, 2000)
        assertEquals(PauseReason.CALL, d.active.pausedBy)
        // pausing again with a transient reason does not downgrade
        d.send(StretchEvent.Pause(PauseReason.AUDIO_TRANSIENT), 2100)
        assertEquals(PauseReason.CALL, d.active.pausedBy)
        assertEquals(1, d.count { it is Effect.ReleaseWakeLock })
    }

    @Test fun pauseReleasesWakeLockResumeReacquires() {
        val d = Driver(plan(step("A", 10, 0)), ttsUnavailable = true)
        d.send(StretchEvent.Pause(PauseReason.USER), 1000)
        assertEquals(1, d.count { it is Effect.ReleaseWakeLock })
        d.send(StretchEvent.Resume, 2000)
        assertEquals(2, d.count { it is Effect.AcquireWakeLock })
    }

    @Test fun finishedDismissAndIdleBehaviour() {
        val d = Driver(plan(step("A", 10, 0)), ttsUnavailable = true)
        d.send(StretchEvent.Stop, 12_000)
        d.send(StretchEvent.Dismiss, 13_000)
        assertEquals(StretchState.Idle, d.state)
        val t = StretchMachine.reduce(StretchState.Idle, StretchEvent.Stop, 0)
        assertEquals(StretchState.Idle, t.state)
        assertTrue(t.effects.isEmpty())
        // a fresh run can start again after Finished
        val again = StretchMachine.reduce(d.state, StretchEvent.Start(plan(step("A", 5))), 0)
        assertTrue(again.state is StretchState.Active)
    }

    @Test fun startWhileActiveIsIgnored() {
        val d = Driver(plan(step("A", 10)))
        val before = d.state
        val t = d.send(StretchEvent.Start(plan(step("Z", 5))), 100)
        assertEquals(before, d.state)
        assertTrue(t.effects.isEmpty())
    }

    @Test fun emptyRoutineDiscarded() {
        val t = StretchMachine.reduce(StretchState.Idle, StretchEvent.Start(plan()), 0)
        assertEquals(RunStatus.DISCARDED, (t.state as StretchState.Finished).status)
        assertFalse(t.effects.any { it is Effect.Persist })
    }

    @Test fun startEffectsOrder() {
        val d = Driver(plan(step("A", 10)))
        val kinds = d.log.map { it.second }
        assertTrue(kinds[0] is Effect.AcquireWakeLock)
        assertEquals(Effect.AcquireFocus, kinds[1])
        assertEquals(Effect.Speak("A", 1), kinds[2])
        assertEquals(1, d.count { it is Effect.AcquireWakeLock })
    }

    @Test fun completedCountsNotDoubledAfterPrev() {
        val d = Driver(plan(step("A", 1, 0), step("B", 1, 0)), ttsUnavailable = true)
        d.advanceTo(1000) // A done, B running
        assertEquals(1, d.active.completed)
        d.send(StretchEvent.Prev, 1200) // back to A
        d.advanceTo(2200) // A done again
        assertEquals(1, d.active.completed)
    }
}
