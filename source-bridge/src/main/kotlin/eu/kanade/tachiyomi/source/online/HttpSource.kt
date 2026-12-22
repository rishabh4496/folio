package eu.kanade.tachiyomi.source.online

import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.CatalogueSource
import okhttp3.Headers

abstract class HttpSource : CatalogueSource {
    abstract val baseUrl: String
    open val versionId: Int = 1
    open val headers: Headers = Headers.Builder().build()
    override val id: Long get() = generateId(name, language, versionId)
    override val supportsLatest: Boolean get() = true
    protected val network: NetworkHelper by lazy { NetworkHelper() }

    companion object {
        @JvmStatic
        fun generateId(name: String, language: String, versionId: Int = 1): Long {
            val bytes = java.security.MessageDigest.getInstance("MD5")
                .digest("${name.lowercase(java.util.Locale.ROOT)}/$language/$versionId".toByteArray())
            return java.nio.ByteBuffer.wrap(bytes, 0, Long.SIZE_BYTES).long
        }
    }
}
