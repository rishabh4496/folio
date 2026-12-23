#include "folio_resampler.h"

#include <algorithm>
#include <cmath>
#include <limits>
#include <new>
#include <utility>

namespace folio::superres {
namespace {

constexpr int kRgbaBytesPerPixel = 4;
constexpr std::uint64_t kAccumulatorBytesPerChannel = 2U * sizeof(double);

bool CheckedMultiply(std::uint64_t left, std::uint64_t right, std::uint64_t* out) {
    if (right != 0U && left > std::numeric_limits<std::uint64_t>::max() / right) {
        return false;
    }
    *out = left * right;
    return true;
}

bool CheckedImageBytes(int width, int height, int bytes_per_pixel,
                       std::uint64_t* out) {
    if (width <= 0 || height <= 0 || bytes_per_pixel <= 0) return false;
    std::uint64_t pixels = 0;
    return CheckedMultiply(static_cast<std::uint64_t>(width),
                           static_cast<std::uint64_t>(height), &pixels) &&
           CheckedMultiply(pixels, static_cast<std::uint64_t>(bytes_per_pixel), out);
}

double Sinc(double value) {
    if (std::abs(value) < 1.0e-12) return 1.0;
    const double pi_value = std::acos(-1.0);
    const double scaled = pi_value * value;
    return std::sin(scaled) / scaled;
}

double Weight(double distance, Filter filter, double scale) {
    const double normalized_distance = std::abs(distance) / scale;
    if (filter == Filter::kBicubic) {
        // Catmull-Rom cubic convolution, with a fixed parameter for repeatable
        // output across all supported ABIs.
        constexpr double a = -0.5;
        if (normalized_distance >= 2.0) return 0.0;
        if (normalized_distance < 1.0) {
            const double x2 = normalized_distance * normalized_distance;
            const double x3 = x2 * normalized_distance;
            return (a + 2.0) * x3 - (a + 3.0) * x2 + 1.0;
        }
        const double x2 = normalized_distance * normalized_distance;
        const double x3 = x2 * normalized_distance;
        return a * x3 - 5.0 * a * x2 + 8.0 * a * normalized_distance - 4.0 * a;
    }
    if (normalized_distance >= 3.0) return 0.0;
    return Sinc(normalized_distance) * Sinc(normalized_distance / 3.0);
}

int ClampCoordinate(int coordinate, int limit) {
    return std::max(0, std::min(coordinate, limit - 1));
}

void SetError(std::string* error, const char* text) {
    if (error != nullptr) *error = text;
}

}  // namespace

int ChooseTileHeight(int output_width, int output_height, int bytes_per_pixel,
                     std::uint64_t peak_memory_budget_bytes,
                     std::uint64_t fixed_memory_bytes) {
    if (output_width <= 0 || output_height <= 0 || bytes_per_pixel <= 0) return 0;

    std::uint64_t row_bytes = 0;
    if (!CheckedMultiply(static_cast<std::uint64_t>(output_width),
                         static_cast<std::uint64_t>(bytes_per_pixel), &row_bytes) ||
        !CheckedMultiply(row_bytes, kAccumulatorBytesPerChannel, &row_bytes)) {
        return 0;
    }
    if (peak_memory_budget_bytes <= fixed_memory_bytes || row_bytes == 0U) return 0;

    const std::uint64_t rows = (peak_memory_budget_bytes - fixed_memory_bytes) / row_bytes;
    if (rows == 0U) return 0;
    return static_cast<int>(std::min<std::uint64_t>(rows,
                                                    static_cast<std::uint64_t>(output_height)));
}

bool EstimatePeakMemory(int source_width, int source_height,
                        int output_width, int output_height,
                        std::size_t input_size,
                        std::uint64_t peak_memory_budget_bytes,
                        int* tile_height, std::uint64_t* estimated_peak_bytes,
                        std::string* error) {
    if (tile_height == nullptr || estimated_peak_bytes == nullptr) {
        SetError(error, "Tile size and memory estimate outputs must be non-null");
        return false;
    }
    std::uint64_t source_bytes = 0;
    std::uint64_t output_bytes = 0;
    if (!CheckedImageBytes(source_width, source_height, kRgbaBytesPerPixel, &source_bytes) ||
        !CheckedImageBytes(output_width, output_height, kRgbaBytesPerPixel, &output_bytes)) {
        SetError(error, "Image dimensions are invalid or overflow the address space");
        return false;
    }
    if (source_bytes != static_cast<std::uint64_t>(input_size)) {
        SetError(error, "RGBA input size does not match source dimensions");
        return false;
    }
    if (output_bytes > static_cast<std::uint64_t>(std::numeric_limits<std::size_t>::max())) {
        SetError(error, "Output image is too large for this process");
        return false;
    }

    // Account conservatively for JNI input access that may copy, the native
    // output vector, and the returned Java byte array existing simultaneously.
    std::uint64_t fixed_memory = 0;
    std::uint64_t doubled_output = 0;
    if (!CheckedMultiply(source_bytes, 2U, &fixed_memory) ||
        !CheckedMultiply(output_bytes, 2U, &doubled_output) ||
        fixed_memory > std::numeric_limits<std::uint64_t>::max() - doubled_output) {
        SetError(error, "Estimated memory use overflowed");
        return false;
    }
    fixed_memory += doubled_output;
    const int rows = ChooseTileHeight(output_width, output_height,
                                      kRgbaBytesPerPixel,
                                      peak_memory_budget_bytes, fixed_memory);
    if (rows <= 0) {
        SetError(error, "Resize exceeds the configured peak-memory budget");
        return false;
    }
    std::uint64_t row_working_bytes = 0;
    std::uint64_t tiled_working_bytes = 0;
    if (!CheckedMultiply(static_cast<std::uint64_t>(output_width),
                         static_cast<std::uint64_t>(kRgbaBytesPerPixel), &row_working_bytes) ||
        !CheckedMultiply(row_working_bytes, kAccumulatorBytesPerChannel, &row_working_bytes) ||
        !CheckedMultiply(row_working_bytes, static_cast<std::uint64_t>(rows),
                         &tiled_working_bytes) ||
        fixed_memory > std::numeric_limits<std::uint64_t>::max() - tiled_working_bytes) {
        SetError(error, "Estimated working memory overflowed");
        return false;
    }

    *tile_height = rows;
    *estimated_peak_bytes = fixed_memory + tiled_working_bytes;
    return true;
}

bool ResizeRgba(const std::uint8_t* input, std::size_t input_size,
                int source_width, int source_height,
                int output_width, int output_height, Filter filter,
                std::uint64_t peak_memory_budget_bytes,
                const std::atomic_bool* cancelled, ResizeResult* result,
                std::string* error) {
    if (input == nullptr || result == nullptr) {
        SetError(error, "Input and result must be non-null");
        return false;
    }
    if (filter != Filter::kBicubic && filter != Filter::kLanczos3) {
        SetError(error, "Unknown resampling filter");
        return false;
    }

    std::uint64_t output_bytes = 0;
    int tile_height = 0;
    std::uint64_t estimated_peak_bytes = 0;
    if (!CheckedImageBytes(output_width, output_height, kRgbaBytesPerPixel, &output_bytes) ||
        !EstimatePeakMemory(source_width, source_height, output_width, output_height,
                            input_size, peak_memory_budget_bytes, &tile_height,
                            &estimated_peak_bytes, error)) {
        return false;
    }

    ResizeResult next;
    next.tile_height = tile_height;
    next.estimated_peak_bytes = estimated_peak_bytes;
    try {
        next.rgba.resize(static_cast<std::size_t>(output_bytes));
    } catch (const std::bad_alloc&) {
        SetError(error, "Unable to allocate output image within the memory budget");
        return false;
    }

    const double x_scale = static_cast<double>(source_width) / output_width;
    const double y_scale = static_cast<double>(source_height) / output_height;
    const double filter_scale_x = std::max(1.0, x_scale);
    const double filter_scale_y = std::max(1.0, y_scale);
    const double support = filter == Filter::kBicubic ? 2.0 : 3.0;

    for (int tile_start = 0; tile_start < output_height; tile_start += tile_height) {
        const int tile_end = std::min(output_height, tile_start + tile_height);
        for (int out_y = tile_start; out_y < tile_end; ++out_y) {
            if (cancelled != nullptr && cancelled->load(std::memory_order_relaxed)) {
                SetError(error, "Resize cancelled");
                return false;
            }
            const double source_y = (static_cast<double>(out_y) + 0.5) * y_scale - 0.5;
            const int y_radius = static_cast<int>(std::ceil(support * filter_scale_y));
            const int y_begin = static_cast<int>(std::floor(source_y)) - y_radius + 1;
            const int y_end = static_cast<int>(std::floor(source_y)) + y_radius;

            for (int out_x = 0; out_x < output_width; ++out_x) {
                const double source_x = (static_cast<double>(out_x) + 0.5) * x_scale - 0.5;
                const int x_radius = static_cast<int>(std::ceil(support * filter_scale_x));
                const int x_begin = static_cast<int>(std::floor(source_x)) - x_radius + 1;
                const int x_end = static_cast<int>(std::floor(source_x)) + x_radius;
                double sums[kRgbaBytesPerPixel] = {0.0, 0.0, 0.0, 0.0};
                double total_weight = 0.0;

                for (int sample_y = y_begin; sample_y <= y_end; ++sample_y) {
                    const double wy = Weight(source_y - sample_y, filter, filter_scale_y);
                    if (wy == 0.0) continue;
                    const int clamped_y = ClampCoordinate(sample_y, source_height);
                    for (int sample_x = x_begin; sample_x <= x_end; ++sample_x) {
                        const double wx = Weight(source_x - sample_x, filter, filter_scale_x);
                        const double weight = wx * wy;
                        if (weight == 0.0) continue;
                        const int clamped_x = ClampCoordinate(sample_x, source_width);
                        const std::size_t source_offset =
                            (static_cast<std::size_t>(clamped_y) * source_width + clamped_x) *
                            kRgbaBytesPerPixel;
                        for (int channel = 0; channel < kRgbaBytesPerPixel; ++channel) {
                            sums[channel] += input[source_offset + channel] * weight;
                        }
                        total_weight += weight;
                    }
                }

                const std::size_t output_offset =
                    (static_cast<std::size_t>(out_y) * output_width + out_x) *
                    kRgbaBytesPerPixel;
                for (int channel = 0; channel < kRgbaBytesPerPixel; ++channel) {
                    const double value = total_weight == 0.0 ? 0.0 : sums[channel] / total_weight;
                    next.rgba[output_offset + channel] = static_cast<std::uint8_t>(
                        std::max(0L, std::min(255L, std::lround(value))));
                }
            }
        }
    }

    *result = std::move(next);
    return true;
}

bool IsAdrenoDevice(const std::string& renderer) {
    constexpr char kAdreno[] = "adreno";
    if (renderer.size() < sizeof(kAdreno) - 1U) return false;
    for (std::size_t start = 0; start + sizeof(kAdreno) - 1U <= renderer.size(); ++start) {
        bool matches = true;
        for (std::size_t index = 0; index < sizeof(kAdreno) - 1U; ++index) {
            const char ch = renderer[start + index];
            const char lower = ch >= 'A' && ch <= 'Z' ? static_cast<char>(ch - 'A' + 'a') : ch;
            if (lower != kAdreno[index]) {
                matches = false;
                break;
            }
        }
        if (matches) return true;
    }
    return false;
}

}  // namespace folio::superres
