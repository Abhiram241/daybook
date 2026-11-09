package com.daybook.app.stretch.android

import com.daybook.app.stretch.engine.BeepKind
import com.daybook.app.stretch.engine.PauseReason
import com.daybook.app.stretch.engine.Phase
import com.daybook.app.stretch.engine.RoutinePlan
import com.daybook.app.stretch.engine.StretchEvent
import com.daybook.app.stretch.engine.StretchState
import com.daybook.app.stretch.engine.StretchStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StretchAndroidLogicTest {
    private val plan = RoutinePlan(
        "run1", "r1", "Quick",
        listOf(StretchStep("a", "Neck", 30, 5), StretchStep("b", "Hamstrings", 30, 5)),
    )

    private fun active(phase: Phase, index: Int = 1) =
        StretchState.Active(plan, index, phase, startedAtMs = 0, lastActiveAtMs = 0, activeMs = 0)

    // --- notification model / action mapping ---
    @Test fun idleAndFinished_haveNoNotification() {
        assertNull(StretchNotificationModel.from(StretchState.Idle, 0))
        assertNull(StretchNotificationModel.from(StretchState.Finished(plan, com.daybook.app.stretch.engine.RunStatus.COMPLETED, 0, 2, 2), 0))
    }

    @Test fun runningModel_hasPauseAndCountdown() {
        val m = StretchNotificationModel.from(active(Phase.Timer(endsAtMs = 31_000, lastBeepRemaining = Int.MAX_VALUE)), nowMs = 1_000)!!
        assertEquals("Quick", m.title)
        assertEquals("Stretch 2/2: Hamstrings", m.text)
        assertEquals(30_000L, m.countdownRemainingMs)
        assertEquals(listOf(NotifAction.PAUSE, NotifAction.PREV, NotifAction.NEXT, NotifAction.STOP), m.actions)
    }

    @Test fun pausedModel_hasResumeAndNoCountdown() {
        val m = StretchNotificationModel.from(
            active(Phase.Paused(com.daybook.app.stretch.engine.PausedKind.TIMER, 5_000, Int.MAX_VALUE, PauseReason.CALL)), 0,
        )!!
        assertNull(m.countdownRemainingMs)
        assertEquals(NotifAction.RESUME, m.actions.first())
        assertEquals("Paused (call)", m.subText)
    }

    @Test fun speakingHasNoChronometer() {
        assertNull(StretchNotificationModel.from(active(Phase.Speaking(0, 1)), 0)!!.countdownRemainingMs)
    }

    @Test fun intentActionsMapToEngineEvents() {
        assertEquals(StretchEvent.Pause(PauseReason.USER), StretchNotificationModel.eventFor(NotifAction.PAUSE.intentAction))
        assertEquals(StretchEvent.Resume, StretchNotificationModel.eventFor(NotifAction.RESUME.intentAction))
        assertEquals(StretchEvent.Prev, StretchNotificationModel.eventFor(NotifAction.PREV.intentAction))
        assertEquals(StretchEvent.Next, StretchNotificationModel.eventFor(NotifAction.NEXT.intentAction))
        assertEquals(StretchEvent.Stop, StretchNotificationModel.eventFor(NotifAction.STOP.intentAction))
        assertNull(StretchNotificationModel.eventFor(StretchNotificationModel.ACTION_START))
        assertNull(StretchNotificationModel.eventFor(null))
        assertEquals(5, NotifAction.values().map { it.intentAction }.toSet().size)
    }

    // --- focus / audio events ---
    @Test fun focusChangesMap() {
        assertEquals(StretchEvent.AudioFocusGained, AudioEventMapping.forFocusChange(1))
        assertEquals(StretchEvent.Pause(PauseReason.AUDIO_TRANSIENT), AudioEventMapping.forFocusChange(-2))
        assertEquals(StretchEvent.Pause(PauseReason.AUDIO_LOST), AudioEventMapping.forFocusChange(-1))
        assertNull(AudioEventMapping.forFocusChange(-3))
        assertNull(AudioEventMapping.forFocusChange(0))
    }

    @Test fun callModes() {
        assertTrue(AudioEventMapping.isCallMode(2))
        assertTrue(AudioEventMapping.isCallMode(3))
        assertTrue(AudioEventMapping.isCallMode(1))
        assertTrue(!AudioEventMapping.isCallMode(0))
        assertEquals(StretchEvent.Pause(PauseReason.CALL), AudioEventMapping.forCall())
        assertEquals(StretchEvent.Pause(PauseReason.NOISY), AudioEventMapping.forBecomingNoisy())
    }

    // --- tones ---
    @Test fun lastBeepIsLongest() {
        val s = Tones.specFor(BeepKind.START).durationMs
        val c = Tones.specFor(BeepKind.COUNT).durationMs
        val l = Tones.specFor(BeepKind.LAST).durationMs
        assertTrue(l > s && l > c)
    }

    @Test fun synthesizedToneHasExpectedLengthAndFades() {
        val spec = Tones.specFor(BeepKind.LAST)
        val pcm = Tones.synthesize(spec)
        assertEquals(Tones.SAMPLE_RATE * spec.durationMs / 1000, pcm.size)
        assertEquals(0, pcm.first().toInt())
        assertTrue(Math.abs(pcm.last().toInt()) < 500)
        assertTrue(pcm.maxOf { it.toInt() } > 10_000)
    }

    // --- settings ---
    @Test fun settingsDefaultsAndClamp() {
        val d = StretchSettings()
        assertNull(d.voiceName); assertNull(d.languageTag)
        assertEquals(1.0f, d.speechRate, 0f)
        assertEquals(StretchSettings.MAX_RATE, StretchSettings(speechRate = 9f).coerced().speechRate, 0f)
        assertEquals(StretchSettings.MIN_RATE, StretchSettings(speechRate = -1f).coerced().speechRate, 0f)
        assertEquals(1.0f, StretchSettings(speechRate = Float.NaN).coerced().speechRate, 0f)
        assertNull(StretchSettings(voiceName = " ", languageTag = "").coerced().voiceName)
    }

    // --- utterance token echo ---
    @Test fun utteranceTokenRoundTrip() {
        assertEquals(42, UtteranceIds.tokenOf(UtteranceIds.forToken(42)))
        assertNull(UtteranceIds.tokenOf("garbage"))
        assertNull(UtteranceIds.tokenOf(null))
        assertNotNull(UtteranceIds.forToken(0))
    }

    // --- run sink ---
    @Test fun inMemorySinkIsIdempotentByRunId() {
        val sink = InMemoryStretchRunSink()
        val r = com.daybook.app.stretch.engine.RunResult("x", null, "n", com.daybook.app.stretch.engine.RunStatus.PARTIAL, 12_000, 1, 2, 60)
        sink.record(r); sink.record(r)
        assertEquals(1, sink.recorded.size)
    }

    // --- pending plan handoff (double-tap start) ---
    @Test fun pendingSlot_secondOfferRefusedUntilTaken() {
        var t = 0L
        val slot = PendingPlanSlot { t }
        assertTrue(slot.offer(plan))
        assertTrue(!slot.offer(plan.copy(runId = "other")))
        assertEquals("run1", slot.take()!!.runId)
        assertNull(slot.take())
        assertTrue(slot.offer(plan))
    }

    @Test fun pendingSlot_staleEntryExpires() {
        var t = 0L
        val slot = PendingPlanSlot { t }
        assertTrue(slot.offer(plan))
        t = PendingPlanSlot.TTL_MS
        assertTrue(slot.offer(plan.copy(runId = "fresh")))
        assertEquals("fresh", slot.take()!!.runId)
    }
}
