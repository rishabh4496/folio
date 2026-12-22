package eu.kanade.tachiyomi.animesource

abstract class AnimeHttpSource : AnimeCatalogueSource {
    abstract val baseUrl: String
    open val versionId: Int = 1
    override val id: Long get() = generateId(name, language, versionId)
    val network: eu.kanade.tachiyomi.network.NetworkHelper by lazy { eu.kanade.tachiyomi.network.NetworkHelper() }

    companion object {
        @JvmStatic
        fun generateId(name: String, language: String, versionId: Int = 1): Long {
            val bytes = java.security.MessageDigest.getInstance("MD5")
                .digest("${name.lowercase(java.util.Locale.ROOT)}/$language/$versionId".toByteArray())
            return java.nio.ByteBuffer.wrap(bytes, 0, Long.SIZE_BYTES).long
        }
    }
}
