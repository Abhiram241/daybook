package com.daybook.app.util.work

/** What a worker should do after a failed attempt. */
enum class RetryDecision { RETRY, GIVE_UP }

/**
 * F-055 — pure retry cap so a persistently failing worker stops backing off forever.
 * [attempt] is WorkManager's zero-based `runAttemptCount`; give up once it reaches [max].
 */
fun retryOrGiveUp(attempt: Int, max: Int): RetryDecision =
    if (attempt >= max) RetryDecision.GIVE_UP else RetryDecision.RETRY
