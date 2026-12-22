package eu.kanade.tachiyomi.source

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import rx.Observable
import rx.subscriptions.SerialSubscription

internal suspend fun <T : Any> Observable<T>.awaitOne(): T = suspendCancellableCoroutine { continuation ->
    val subscription = SerialSubscription()
    continuation.invokeOnCancellation { subscription.unsubscribe() }
    subscription.set(subscribe(
        { value ->
            if (continuation.isActive) {
                continuation.resume(value)
                subscription.unsubscribe()
            }
        },
        { error -> if (continuation.isActive) continuation.resumeWithException(error) },
        { if (continuation.isActive) continuation.resumeWithException(NoSuchElementException("Observable completed without a value")) },
    ))
}
