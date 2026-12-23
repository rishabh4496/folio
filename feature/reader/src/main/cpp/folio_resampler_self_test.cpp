#include "folio_resampler.h"

#include <array>
#include <atomic>
#include <cstdint>
#include <initializer_list>
#include <iostream>
#include <string>

namespace {

bool Check(bool condition, const char* message) {
    if (!condition) std::cerr << "FAILED: " << message << '\n';
    return condition;
}

}  // namespace

int main() {
    using folio::superres::Filter;
    using folio::superres::ResizeResult;
    using folio::superres::ResizeRgba;
    bool passed = true;

    // A constant image must remain constant through both deterministic filters.
    const std::array<std::uint8_t, 16> input = {
        23, 71, 109, 255, 23, 71, 109, 255,
        23, 71, 109, 255, 23, 71, 109, 255,
    };
    for (Filter filter : {Filter::kBicubic, Filter::kLanczos3}) {
        ResizeResult result;
        std::string error;
        const bool ok = ResizeRgba(input.data(), input.size(), 2, 2, 5, 3,
                                   filter, 1024U * 1024U, nullptr, &result, &error);
        passed &= Check(ok, "constant resize succeeds");
        if (ok) {
            passed &= Check(result.rgba.size() == 5U * 3U * 4U,
                            "resized output uses requested dimensions");
            for (std::size_t offset = 0; offset < result.rgba.size(); offset += 4U) {
                passed &= Check(result.rgba[offset] == 23U &&
                                    result.rgba[offset + 1U] == 71U &&
                                    result.rgba[offset + 2U] == 109U &&
                                    result.rgba[offset + 3U] == 255U,
                                "constant color remains stable");
            }
        }
    }

    ResizeResult rejected;
    std::string error;
    const bool over_budget = ResizeRgba(input.data(), input.size(), 2, 2, 5, 3,
                                        Filter::kBicubic, 1U, nullptr,
                                        &rejected, &error);
    passed &= Check(!over_budget, "peak-memory guard rejects insufficient budget");

    std::atomic_bool cancelled{true};
    error.clear();
    const bool cancelled_result = ResizeRgba(input.data(), input.size(), 2, 2, 5, 3,
                                             Filter::kBicubic, 1024U * 1024U,
                                             &cancelled, &rejected, &error);
    passed &= Check(!cancelled_result && error == "Resize cancelled",
                    "cancellation is observed before publishing output");

    passed &= Check(folio::superres::IsAdrenoDevice("QUALCOMM Adreno 740"),
                    "Adreno renderer is detected case-insensitively");
    passed &= Check(!folio::superres::IsAdrenoDevice("Mali-G715"),
                    "non-Adreno renderer is not classified as Adreno");

    const int small_tile = folio::superres::ChooseTileHeight(100, 100, 4, 100000U);
    const int larger_tile = folio::superres::ChooseTileHeight(100, 100, 4, 1000000U);
    passed &= Check(small_tile > 0 && larger_tile >= small_tile,
                    "tile sizing grows with the memory budget");

    int estimated_tile_height = 0;
    std::uint64_t estimated_peak_bytes = 0;
    error.clear();
    const bool preflight_ok = folio::superres::EstimatePeakMemory(
        2, 2, 5, 3, input.size(), 1024U * 1024U,
        &estimated_tile_height, &estimated_peak_bytes, &error);
    passed &= Check(preflight_ok && estimated_tile_height > 0 &&
                        estimated_peak_bytes <= 1024U * 1024U,
                    "preflight estimates a bounded tiled working set");
    error.clear();
    const bool mismatch_rejected = folio::superres::EstimatePeakMemory(
        2, 2, 5, 3, input.size() - 1U, 1024U * 1024U,
        &estimated_tile_height, &estimated_peak_bytes, &error);
    passed &= Check(!mismatch_rejected, "preflight rejects mismatched RGBA byte counts");

    if (passed) std::cout << "Folio native resampler self-checks passed\n";
    return passed ? 0 : 1;
}
