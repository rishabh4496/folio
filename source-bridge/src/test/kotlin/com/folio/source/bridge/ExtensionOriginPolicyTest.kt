package com.folio.source.bridge

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionOriginPolicyTest {
    @Test
    fun onlySamePackageOriginAndCertificateCanUpdate() {
        val fingerprint = "ab".repeat(32)
        val installed = ExtensionOriginBinding("sample.extension", "https://store.example/index.pb", fingerprint)
        val update = candidate(installed.packageName, installed.repositoryUrl, fingerprint)

        assertTrue(ExtensionOriginPolicy.canUpdate(installed, update, fingerprint.uppercase()))
        assertFalse(ExtensionOriginPolicy.canUpdate(installed, update.copy(repositoryUrl = "https://other.example/index.pb"), fingerprint))
        assertFalse(ExtensionOriginPolicy.canUpdate(installed, update.copy(packageName = "other.extension"), fingerprint))
        assertFalse(ExtensionOriginPolicy.canUpdate(installed, update, "cd".repeat(32)))
    }

    private fun candidate(packageName: String, repositoryUrl: String, fingerprint: String) = ExtensionCandidate(
        packageName = packageName,
        name = "Sample",
        apkUrl = "$repositoryUrl/sample.apk",
        versionCode = 1,
        versionName = "1.0",
        contentRating = ContentRating.SAFE,
        language = "en",
        sources = emptyList(),
        signingKeyFingerprint = fingerprint,
        repositoryUrl = repositoryUrl,
    )
}
