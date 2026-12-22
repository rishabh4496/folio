package com.folio.core.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkInterceptorsTest {
    @Test
    fun redactsSensitiveRequestAndResponseHeaders() {
        val server = MockWebServer()
        server.enqueue(MockResponse().addHeader("Set-Cookie", "session=private; Path=/").setBody("ok"))
        server.start()
        val lines = mutableListOf<String>()
        try {
            val client = OkHttpClient.Builder()
                .addInterceptor(SensitiveHeaderRedactingLogger(sink = lines::add))
                .build()
            client.newCall(
                okhttp3.Request.Builder()
                    .url(server.url("/"))
                    .header("Authorization", "Bearer private")
                    .header("Cookie", "session=private")
                    .header("X-Api-Key", "private-key")
                    .build(),
            ).execute().use { assertEquals("ok", it.body.string()) }
            assertTrue(lines.any { it.startsWith("Authorization: ██") })
            assertTrue(lines.any { it.startsWith("Cookie: ██") })
            assertTrue(lines.any { it.startsWith("X-Api-Key: ██") })
            assertTrue(lines.any { it.startsWith("Set-Cookie: ██") })
            assertTrue(lines.none { "private" in it })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun concurrentChallengesForOneHostShareOneSolverRun() = runBlocking {
        val server = MockWebServer()
        repeat(2) { server.enqueue(MockResponse().setResponseCode(503).addHeader("cf-mitigated", "challenge").setBody("challenge")) }
        repeat(2) { server.enqueue(MockResponse().setBody("ok")) }
        server.start()
        val jar = TestCookieJar()
        val solves = AtomicInteger()
        val solver = WebViewChallengeSolver { url ->
            solves.incrementAndGet()
            kotlinx.coroutines.withTimeout(5_000) {
                while (server.requestCount < 2) kotlinx.coroutines.delay(10)
            }
            listOf(requireNotNull(Cookie.parse(url, "cf_clearance=solved; Path=/")))
        }
        val client = OkHttpClient.Builder()
            .cookieJar(jar)
            .addInterceptor(CloudflareBypassInterceptor(jar, solver))
            .build()
        try {
            val first = async(Dispatchers.IO) { client.newCall(okhttp3.Request.Builder().url(server.url("/one")).build()).execute().use { it.body.string() } }
            val second = async(Dispatchers.IO) { client.newCall(okhttp3.Request.Builder().url(server.url("/two")).build()).execute().use { it.body.string() } }
            assertEquals("ok", first.await())
            assertEquals("ok", second.await())
            assertEquals(1, solves.get())
            assertTrue(jar.loadForRequest(server.url("/")).any { it.name == "cf_clearance" })
            assertTrue(List(4) { server.takeRequest() }.any { "cf_clearance=solved" in it.getHeader("Cookie").orEmpty() })
        } finally {
            server.shutdown()
        }
    }

    private class TestCookieJar : CookieJar {
        private val cookies = mutableListOf<Cookie>()

        @Synchronized
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            this.cookies.removeAll { old -> cookies.any { it.name == old.name && it.domain == old.domain } }
            this.cookies += cookies
        }

        @Synchronized
        override fun loadForRequest(url: HttpUrl): List<Cookie> = cookies.filter { it.matches(url) }
    }
}
