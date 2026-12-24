package com.folio.feature.reader.graphics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderCasShaderContractTest {
    @Test
    fun declaresTheUniformsUsedByTheSinglePassShader() {
        val expectedUniforms = setOf("content", "resolution", "sharpness", "inkBoost", "deband")

        assertEquals(expectedUniforms, ReaderCasShaderContract.uniformNames)
        expectedUniforms.forEach { uniformName ->
            assertTrue(READER_CAS_SHADER_SOURCE.contains(uniformName))
        }
        assertTrue(READER_CAS_SHADER_SOURCE.contains("return half4(outputColor, center.a);"))
    }

    @Test
    fun edgeBoostDoesNotInvertDarkInkSharpeningSign() {
        assertFalse(READER_CAS_SHADER_SOURCE.contains("(centerLuma - averageLuma) * adaptiveGain"))
        assertTrue(READER_CAS_SHADER_SOURCE.contains("float edgeBoost = adaptiveGain * (1.0 + inkBoost * 1.8);"))
    }

    @Test
    fun runtimeShaderIsGatedAtApi33() {
        assertFalse(ReaderCasShaderContract.isSupported(32))
        assertTrue(ReaderCasShaderContract.isSupported(33))
        assertTrue(ReaderCasShaderContract.isSupported(37))
    }
}
