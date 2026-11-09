package com.daybook.app.data.ai

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** CONC-2 — [await] must propagate failures and cancel the underlying Call on coroutine cancel. */
class OkHttpAwaitTest {

    private val request = Request.Builder().url("http://localhost/").build()

    @Test
    fun failureIsPropagatedAsIOException() = runBlocking {
        val client = OkHttpClient.Builder()
            .addInterceptor { throw IOException("boom") }
            .build()
        try {
            client.newCall(request).await()
            fail("expected IOException")
        } catch (e: IOException) {
            assertEquals("boom", e.message)
        }
    }

    @Test
    fun cancellingTheCoroutineCancelsTheCall() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val callRef = AtomicReference<okhttp3.Call>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                callRef.set(chain.call())
                started.complete(Unit)
                Thread.sleep(3_000) // simulates a stalled server
                throw IOException("never reached in time")
            }
            .build()
        val job = async(Dispatchers.IO) { client.newCall(request).await() }
        withTimeout(2_000) { started.await() }
        job.cancelAndJoin()
        assertTrue("Call should be cancelled", callRef.get().isCanceled())
    }

    @Test
    fun callTimeoutIsConfiguredOnDefaultClient() {
        val ms = OpenAiCompatibleProvider.defaultClient.callTimeoutMillis
        assertTrue("callTimeout must be a finite cap", ms in 1..TimeUnit.MINUTES.toMillis(5))
    }
}
