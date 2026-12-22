package com.folio.core.network

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okhttp3.CompressionInterceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.brotli.Brotli
import okhttp3.zstd.Zstd

@Module
@InstallIn(SingletonComponent::class)
abstract class NetworkBindings {
    @Binds
    @Singleton
    abstract fun challengeSolver(implementation: AndroidWebViewChallengeSolver): WebViewChallengeSolver
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun cookieJar(jar: PersistentCookieJar): okhttp3.CookieJar = jar

    @Provides
    @Singleton
    fun rateLimiter(): RateLimitInterceptor = RateLimitInterceptor()

    @Provides
    @Singleton
    fun logger(): SensitiveHeaderRedactingLogger = SensitiveHeaderRedactingLogger(enabled = true)

    @Provides
    @Singleton
    fun cloudflare(cookieJar: okhttp3.CookieJar, solver: WebViewChallengeSolver): CloudflareBypassInterceptor =
        CloudflareBypassInterceptor(cookieJar, solver)

    @Provides
    @Singleton
    fun okHttpClient(
        cookieJar: okhttp3.CookieJar,
        config: FolioNetworkConfig,
        rateLimiter: RateLimitInterceptor,
        cloudflare: CloudflareBypassInterceptor,
        logger: SensitiveHeaderRedactingLogger,
    ): OkHttpClient = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .cookieJar(cookieJar)
        .addInterceptor(UserAgentInterceptor(config))
        .addInterceptor(rateLimiter)
        .addInterceptor(cloudflare)
        .addInterceptor(logger)
        .addInterceptor(CompressionInterceptor(Brotli, Zstd, okhttp3.Gzip))
        .build()
}
