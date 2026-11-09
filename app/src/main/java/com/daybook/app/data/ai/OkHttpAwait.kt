package com.daybook.app.data.ai

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * CONC-2 — `Call.execute()` blocks an IO thread and ignores coroutine cancellation, so a cancelled
 * AI request kept its socket open until the read timeout. This bridges `enqueue` to a cancellable
 * suspend call: cancelling the coroutine cancels the underlying [Call].
 */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            // Resumed after cancellation → nobody will read it; close to avoid leaking the connection.
            cont.resume(response) { response.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
}
