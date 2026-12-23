package com.folio.core.hardware

enum class HardwareTier {
    TIER_1_ENTRY,
    TIER_2_MIDRANGE,
    TIER_3_FLAGSHIP,
}

data class HardwareTierInput(
    val totalRamBytes: Long,
    val gpuVendor: String? = null,
    val gpuRenderer: String? = null,
    val vulkanSupported: Boolean = false,
    val vulkanApiVersion: VulkanApiVersion? = null,
    val sdkInt: Int,
)

fun classifyHardwareTier(input: HardwareTierInput): HardwareTier {
    val totalRamBytes = input.totalRamBytes.coerceAtLeast(0L)
    val gpuClass = classifyGpu(input.gpuRenderer, input.gpuVendor)
    val vulkan = input.vulkanApiVersion

    return when {
        input.sdkInt < 33 || totalRamBytes < SIX_GIBIBYTES -> HardwareTier.TIER_1_ENTRY
        totalRamBytes >= EIGHT_GIBIBYTES && gpuClass == GpuClass.HIGH &&
            input.vulkanSupported && vulkan?.isAtLeast(1, 1) == true ->
            HardwareTier.TIER_3_FLAGSHIP
        totalRamBytes >= SIX_GIBIBYTES && gpuClass == GpuClass.MID -> HardwareTier.TIER_2_MIDRANGE
        else -> HardwareTier.TIER_1_ENTRY
    }
}

private enum class GpuClass { LOW, MID, HIGH }

private val highTierAdreno = Regex("adreno\\s+[78](?:[0-9]{2}|xx)\\b")
private val highTierXclipse = Regex("xclipse\\s+9(?:[0-9]{2}|xx)\\b")
private val midTierAdreno = Regex("adreno\\s+6(?:[0-9]{2}|xx)\\b")

private fun classifyGpu(renderer: String?, vendor: String?): GpuClass {
    val normalized = "${renderer.orEmpty()} ${vendor.orEmpty()}"
        .lowercase()
        .replace("(tm)", "")
        .replace("®", "")
        .replace(Regex("\\s+"), " ")
    return when {
        highTierAdreno.containsMatchIn(normalized) ||
            listOf("mali-g715", "mali-g720", "immortalis", "mali-g2").any { normalized.contains(it) } ||
            highTierXclipse.containsMatchIn(normalized) -> GpuClass.HIGH
        midTierAdreno.containsMatchIn(normalized) ||
            listOf("mali-g5", "mali-g6", "xclipse 5", "xclipse 6", "xclipse 7", "xclipse 8")
            .any { normalized.contains(it) } -> GpuClass.MID
        else -> GpuClass.LOW
    }
}

private const val GIBIBYTE = 1024L * 1024L * 1024L
private const val SIX_GIBIBYTES = 6L * GIBIBYTE
private const val EIGHT_GIBIBYTES = 8L * GIBIBYTE
