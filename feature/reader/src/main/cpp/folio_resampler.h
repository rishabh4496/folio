#pragma once

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace folio::superres {

enum class Filter : int {
    kBicubic = 0,
    kLanczos3 = 1,
};

struct ResizeResult {
    std::vector<std::uint8_t> rgba;
    int tile_height = 0;
    std::uint64_t estimated_peak_bytes = 0;
};

// Returns a tile height derived from the working set and caller supplied budget.
// Returns 0 when dimensions are invalid or even one row cannot fit.
int ChooseTileHeight(int output_width, int output_height, int bytes_per_pixel,
                     std::uint64_t peak_memory_budget_bytes,
                     std::uint64_t fixed_memory_bytes = 0);

// Performs dimensions and conservative peak-memory checks without allocating
// or touching the pixel buffer. JNI callers use this before pinning/copying it.
bool EstimatePeakMemory(int source_width, int source_height,
                        int output_width, int output_height,
                        std::size_t input_size,
                        std::uint64_t peak_memory_budget_bytes,
                        int* tile_height, std::uint64_t* estimated_peak_bytes,
                        std::string* error);

// Resizes packed RGBA input. The input remains owned by the caller. Output is
// only assigned after a successful complete resize. Cancellation is checked
// between output rows, so cancellation and release do not expose partial data.
bool ResizeRgba(const std::uint8_t* input, std::size_t input_size,
                int source_width, int source_height,
                int output_width, int output_height, Filter filter,
                std::uint64_t peak_memory_budget_bytes,
                const std::atomic_bool* cancelled, ResizeResult* result,
                std::string* error);

bool IsAdrenoDevice(const std::string& renderer);

}  // namespace folio::superres
