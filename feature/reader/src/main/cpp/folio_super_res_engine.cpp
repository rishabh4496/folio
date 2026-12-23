#include "folio_resampler.h"

#include <jni.h>

#include <atomic>
#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <cstdlib>
#include <cmath>
#include <limits>
#include <memory>
#include <mutex>
#include <new>
#include <string>
#include <unordered_map>
#include <utility>

#ifdef FOLIO_USE_NCNN
#include <allocator.h>
#include <gpu.h>
#include <net.h>
#endif

namespace {

struct Engine final {
    explicit Engine(std::uint64_t budget, std::string renderer_name)
        : peak_memory_budget_bytes(budget), renderer(std::move(renderer_name)),
          fp16_preference(!folio::superres::IsAdrenoDevice(renderer)) {}

    const std::uint64_t peak_memory_budget_bytes;
    const std::string renderer;
    const bool fp16_preference;
    std::mutex operation_mutex;
    std::atomic_bool cancelled{false};
    std::atomic_bool released{false};
#ifdef FOLIO_USE_NCNN
    std::shared_ptr<ncnn::Net> network;
    std::shared_ptr<class BoundedNcnnAllocator> model_allocator;
    int model_input_index = -1;
    int model_output_index = -1;
    bool uses_vulkan = false;
#endif
};

#ifdef FOLIO_USE_NCNN
class BoundedNcnnAllocator final : public ncnn::Allocator {
public:
    explicit BoundedNcnnAllocator(std::uint64_t limit_bytes) : limit_bytes_(limit_bytes) {}

    void* fastMalloc(std::size_t size) override {
        std::lock_guard<std::mutex> lock(mutex_);
        if (static_cast<std::uint64_t>(size) > limit_bytes_ - used_bytes_) return nullptr;
        void* allocation = ncnn::fastMalloc(size);
        if (allocation == nullptr) return nullptr;
        try {
            allocations_.emplace(allocation, size);
        } catch (...) {
            ncnn::fastFree(allocation);
            return nullptr;
        }
        used_bytes_ += static_cast<std::uint64_t>(size);
        return allocation;
    }

    void fastFree(void* allocation) override {
        if (allocation == nullptr) return;
        std::size_t size = 0;
        {
            std::lock_guard<std::mutex> lock(mutex_);
            const auto found = allocations_.find(allocation);
            if (found == allocations_.end()) return;
            size = found->second;
            used_bytes_ -= static_cast<std::uint64_t>(size);
            allocations_.erase(found);
        }
        ncnn::fastFree(allocation);
    }

    std::uint64_t usedBytes() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return used_bytes_;
    }

private:
    const std::uint64_t limit_bytes_;
    mutable std::mutex mutex_;
    std::unordered_map<void*, std::size_t> allocations_;
    std::uint64_t used_bytes_ = 0;
};

bool RunNcnnModel(const std::shared_ptr<Engine>& engine, const std::uint8_t* rgba,
                  int source_width, int source_height, int output_width, int output_height,
                  std::uint64_t available_inference_bytes, std::vector<std::uint8_t>* output,
                  std::string* error) {
    if (engine->network == nullptr || engine->model_input_index < 0 ||
        engine->model_output_index < 0 || output == nullptr ||
        engine->cancelled.load(std::memory_order_relaxed)) {
        return false;
    }

    try {
    BoundedNcnnAllocator inference_allocator(available_inference_bytes);
    ncnn::Mat input(source_width, source_height, 3, 4U, &inference_allocator);
    if (input.empty()) return false;
    float* red = static_cast<float*>(input.data);
    float* green = red + input.cstep;
    float* blue = green + input.cstep;
    const std::size_t pixel_count = static_cast<std::size_t>(source_width) * source_height;
    for (std::size_t pixel = 0; pixel < pixel_count; ++pixel) {
        red[pixel] = rgba[pixel * 4U];
        green[pixel] = rgba[pixel * 4U + 1U];
        blue[pixel] = rgba[pixel * 4U + 2U];
    }

    ncnn::Extractor extractor = engine->network->create_extractor();
    extractor.set_blob_allocator(&inference_allocator);
    extractor.set_workspace_allocator(&inference_allocator);
    if (extractor.input(engine->model_input_index, input) != 0) return false;
    ncnn::Mat model_output;
    if (extractor.extract(engine->model_output_index, model_output) != 0 ||
        engine->cancelled.load(std::memory_order_relaxed)) {
        return false;
    }
    // The current model catalog contains single-input/single-output RGB image
    // models. Preserve the CPU resampler path for unsupported tensor layouts or
    // model scales instead of returning malformed pixels.
    if (model_output.dims != 3 || model_output.c < 3 || model_output.elempack != 1 ||
        model_output.w != output_width || model_output.h != output_height) {
        return false;
    }

    const std::uint64_t pixel_count_out =
        static_cast<std::uint64_t>(output_width) * static_cast<std::uint64_t>(output_height);
    if (pixel_count_out > static_cast<std::uint64_t>(std::numeric_limits<std::size_t>::max()) / 4U) {
        if (error != nullptr) *error = "ncnn output dimensions overflow the address space";
        return false;
    }
    try {
        output->resize(static_cast<std::size_t>(pixel_count_out * 4U));
    } catch (const std::bad_alloc&) {
        if (error != nullptr) *error = "Unable to allocate ncnn output pixels";
        return false;
    }

    const float* output_red = static_cast<const float*>(model_output.data);
    const float* output_green = output_red + model_output.cstep;
    const float* output_blue = output_green + model_output.cstep;
    for (std::size_t pixel = 0; pixel < static_cast<std::size_t>(pixel_count_out); ++pixel) {
        const std::size_t offset = pixel * 4U;
        (*output)[offset] = static_cast<std::uint8_t>(
            std::max(0L, std::min(255L, std::lround(output_red[pixel]))));
        (*output)[offset + 1U] = static_cast<std::uint8_t>(
            std::max(0L, std::min(255L, std::lround(output_green[pixel]))));
        (*output)[offset + 2U] = static_cast<std::uint8_t>(
            std::max(0L, std::min(255L, std::lround(output_blue[pixel]))));
        (*output)[offset + 3U] = 255U;
    }
    return true;
    } catch (...) {
        if (error != nullptr) *error = "ncnn inference failed; use CPU resampler fallback";
        return false;
    }
}
#endif

std::mutex g_engine_mutex;
std::unordered_map<jlong, std::shared_ptr<Engine>> g_engines;
jlong g_next_handle = 1;
#ifdef FOLIO_USE_NCNN
bool g_ncnn_gpu_initialized = false;
std::size_t g_active_vulkan_networks = 0;

void DestroyNcnnGpuInstanceIfUnusedLocked() {
    if (g_active_vulkan_networks == 0U && g_ncnn_gpu_initialized) {
        ncnn::destroy_gpu_instance();
        g_ncnn_gpu_initialized = false;
    }
}
#endif

std::shared_ptr<Engine> FindEngine(jlong handle) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    const auto found = g_engines.find(handle);
    return found == g_engines.end() ? nullptr : found->second;
}

void Throw(JNIEnv* env, const char* class_name, const std::string& message) {
    jclass exception_class = env->FindClass(class_name);
    if (exception_class != nullptr) {
        env->ThrowNew(exception_class, message.c_str());
        env->DeleteLocalRef(exception_class);
    }
}

std::string ReadString(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

bool ValidJavaArraySize(std::uint64_t size) {
    return size <= static_cast<std::uint64_t>(std::numeric_limits<jsize>::max());
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_folio_feature_reader_FolioSuperResEngine_nativeInitialize(
    JNIEnv* env, jobject /* receiver */, jlong peak_memory_budget_bytes, jstring gpu_name) {
    if (peak_memory_budget_bytes <= 0) {
        Throw(env, "java/lang/IllegalArgumentException", "Peak memory budget must be positive");
        return 0;
    }
    try {
        auto engine = std::make_shared<Engine>(
            static_cast<std::uint64_t>(peak_memory_budget_bytes), ReadString(env, gpu_name));
        std::lock_guard<std::mutex> lock(g_engine_mutex);
        if (g_next_handle <= 0 || g_next_handle == std::numeric_limits<jlong>::max()) {
            Throw(env, "java/lang/IllegalStateException", "Native engine handle space exhausted");
            return 0;
        }
        const jlong handle = g_next_handle++;
        g_engines.emplace(handle, std::move(engine));
        return handle;
    } catch (const std::bad_alloc&) {
        Throw(env, "java/lang/OutOfMemoryError", "Unable to initialize native resampler");
        return 0;
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_folio_feature_reader_FolioSuperResEngine_nativeUpscale(
    JNIEnv* env, jobject /* receiver */, jlong handle, jbyteArray input,
    jint source_width, jint source_height, jint output_width, jint output_height,
    jint filter_value) {
    const std::shared_ptr<Engine> engine = FindEngine(handle);
    if (engine == nullptr) {
        Throw(env, "java/lang/IllegalStateException", "Native engine is not initialized");
        return nullptr;
    }
    if (input == nullptr) {
        Throw(env, "java/lang/IllegalArgumentException", "RGBA input must not be null");
        return nullptr;
    }
    std::lock_guard<std::mutex> operation_lock(engine->operation_mutex);
    if (engine->released.load(std::memory_order_relaxed)) {
        Throw(env, "java/lang/IllegalStateException", "Native engine has been released");
        return nullptr;
    }
    // A cancellation applies to the currently active request. A later request
    // can reuse the same initialized engine.
    engine->cancelled.store(false, std::memory_order_relaxed);
    if (filter_value != static_cast<jint>(folio::superres::Filter::kBicubic) &&
        filter_value != static_cast<jint>(folio::superres::Filter::kLanczos3)) {
        Throw(env, "java/lang/IllegalArgumentException", "Filter must be bicubic or Lanczos3");
        return nullptr;
    }

    const jsize input_size = env->GetArrayLength(input);
    const std::uint64_t output_bytes =
        static_cast<std::uint64_t>(output_width > 0 ? output_width : 0) *
        static_cast<std::uint64_t>(output_height > 0 ? output_height : 0) * 4U;
    if (!ValidJavaArraySize(output_bytes)) {
        Throw(env, "java/lang/OutOfMemoryError", "Output image exceeds the Java array limit");
        return nullptr;
    }
    std::uint64_t memory_budget = engine->peak_memory_budget_bytes;
#ifdef FOLIO_USE_NCNN
    if (engine->model_allocator != nullptr) {
        std::uint64_t model_memory = engine->model_allocator->usedBytes();
        // Vulkan keeps a device-side copy of loaded weights in addition to the
        // CPU-side ncnn model buffers; reserve for both copies when estimating.
        if (engine->uses_vulkan) {
            model_memory = model_memory > std::numeric_limits<std::uint64_t>::max() / 2U
                               ? std::numeric_limits<std::uint64_t>::max()
                               : model_memory * 2U;
        }
        memory_budget = model_memory < memory_budget ? memory_budget - model_memory : 0U;
    }
#endif
    int preflight_tile_height = 0;
    std::uint64_t preflight_peak_bytes = 0;
    std::string preflight_error;
    if (!folio::superres::EstimatePeakMemory(
            source_width, source_height, output_width, output_height,
            static_cast<std::size_t>(input_size), memory_budget,
            &preflight_tile_height, &preflight_peak_bytes, &preflight_error)) {
        const char* exception = preflight_error.find("memory") != std::string::npos ||
                                        preflight_error.find("large") != std::string::npos
                                    ? "java/lang/OutOfMemoryError"
                                    : "java/lang/IllegalArgumentException";
        Throw(env, exception, preflight_error);
        return nullptr;
    }
    (void)preflight_tile_height;
    (void)preflight_peak_bytes;

    jboolean is_copy = JNI_FALSE;
    jbyte* input_bytes = env->GetByteArrayElements(input, &is_copy);
    if (input_bytes == nullptr) return nullptr;

#ifdef FOLIO_USE_NCNN
    std::vector<std::uint8_t> ncnn_pixels;
    std::string ncnn_error;
    const std::uint64_t ncnn_reserved_bytes = preflight_peak_bytes;
    if (engine->network != nullptr && memory_budget > ncnn_reserved_bytes &&
        RunNcnnModel(engine,
                     reinterpret_cast<const std::uint8_t*>(input_bytes),
                     source_width, source_height, output_width, output_height,
                     memory_budget - ncnn_reserved_bytes, &ncnn_pixels, &ncnn_error)) {
        env->ReleaseByteArrayElements(input, input_bytes, JNI_ABORT);
        if (!ValidJavaArraySize(ncnn_pixels.size())) {
            Throw(env, "java/lang/OutOfMemoryError", "ncnn output exceeds the Java array limit");
            return nullptr;
        }
        jbyteArray output = env->NewByteArray(static_cast<jsize>(ncnn_pixels.size()));
        if (output == nullptr) return nullptr;
        env->SetByteArrayRegion(output, 0, static_cast<jsize>(ncnn_pixels.size()),
                                reinterpret_cast<const jbyte*>(ncnn_pixels.data()));
        return output;
    }
#endif

    folio::superres::ResizeResult resized;
    std::string error;
    const bool success = folio::superres::ResizeRgba(
        reinterpret_cast<const std::uint8_t*>(input_bytes), static_cast<std::size_t>(input_size),
        source_width, source_height, output_width, output_height,
        static_cast<folio::superres::Filter>(filter_value),
        memory_budget, &engine->cancelled, &resized, &error);
    env->ReleaseByteArrayElements(input, input_bytes, JNI_ABORT);
    if (!success) {
        const char* exception = error == "Resize cancelled"
                                    ? "java/lang/InterruptedException"
                                    : error.find("memory") != std::string::npos ||
                                              error.find("allocate") != std::string::npos
                                          ? "java/lang/OutOfMemoryError"
                                          : "java/lang/IllegalArgumentException";
        Throw(env, exception, error);
        return nullptr;
    }
    if (!ValidJavaArraySize(resized.rgba.size())) {
        Throw(env, "java/lang/OutOfMemoryError", "Output image exceeds the Java array limit");
        return nullptr;
    }

    jbyteArray output = env->NewByteArray(static_cast<jsize>(resized.rgba.size()));
    if (output == nullptr) return nullptr;
    env->SetByteArrayRegion(output, 0, static_cast<jsize>(resized.rgba.size()),
                            reinterpret_cast<const jbyte*>(resized.rgba.data()));
    return output;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_folio_feature_reader_FolioSuperResEngine_nativeLoadModel(
    JNIEnv* env, jobject /* receiver */, jlong handle, jstring param_path, jstring bin_path) {
    const std::shared_ptr<Engine> engine = FindEngine(handle);
    if (engine == nullptr) {
        Throw(env, "java/lang/IllegalStateException", "Native engine is not initialized");
        return JNI_FALSE;
    }
    if (param_path == nullptr || bin_path == nullptr) {
        Throw(env, "java/lang/IllegalArgumentException", "Both ncnn model files are required");
        return JNI_FALSE;
    }
    std::lock_guard<std::mutex> operation_lock(engine->operation_mutex);
    if (engine->released.load(std::memory_order_relaxed)) {
        Throw(env, "java/lang/IllegalStateException", "Native engine has been released");
        return JNI_FALSE;
    }
    engine->cancelled.store(false, std::memory_order_relaxed);
#ifdef FOLIO_USE_NCNN
    {
        // Re-loading a handle replaces the old pair without leaking the global
        // Vulkan network count or destroying pipelines outside the lifecycle lock.
        std::lock_guard<std::mutex> lifecycle_lock(g_engine_mutex);
        if (engine->network != nullptr) {
            engine->network->clear();
            engine->network.reset();
        }
        engine->model_allocator.reset();
        engine->model_input_index = -1;
        engine->model_output_index = -1;
        if (engine->uses_vulkan && g_active_vulkan_networks > 0U) {
            --g_active_vulkan_networks;
            engine->uses_vulkan = false;
        }
        DestroyNcnnGpuInstanceIfUnusedLocked();
    }
    const std::string param_file = ReadString(env, param_path);
    const std::string bin_file = ReadString(env, bin_path);
    if (param_file.empty() || bin_file.empty()) return JNI_FALSE;

    try {
        // Reserve half of the caller budget for parameters/weights, leaving a
        // bounded remainder for input, activations, and output tensors.
        auto model_allocator = std::make_shared<BoundedNcnnAllocator>(
            engine->peak_memory_budget_bytes / 2U);
        auto network = std::make_shared<ncnn::Net>();
        network->opt.blob_allocator = model_allocator.get();
        network->opt.workspace_allocator = model_allocator.get();
        network->opt.use_packing_layout = false;
        bool loaded = false;
        {
            // ncnn's GPU instance and Vulkan pipelines are process-global. Keep
            // creation, Net loading, and release serialized with the handle map.
            std::lock_guard<std::mutex> lifecycle_lock(g_engine_mutex);
            try {
                if (!g_ncnn_gpu_initialized) {
                    ncnn::create_gpu_instance();
                    g_ncnn_gpu_initialized = true;
                }
                if (ncnn::get_gpu_count() > 0 &&
                    !engine->released.load(std::memory_order_relaxed) &&
                    !engine->cancelled.load(std::memory_order_relaxed)) {
                    network->opt.use_vulkan_compute = true;
                    network->opt.use_fp16_storage = engine->fp16_preference;
                    network->opt.use_fp16_packed = engine->fp16_preference;
                    network->opt.use_fp16_arithmetic = engine->fp16_preference;
                    const bool model_loaded = network->load_param(param_file.c_str()) == 0 &&
                                              network->load_model(bin_file.c_str()) == 0 &&
                                              network->input_indexes().size() == 1U &&
                                              network->output_indexes().size() == 1U;
                    if (model_loaded && !engine->released.load(std::memory_order_relaxed) &&
                        !engine->cancelled.load(std::memory_order_relaxed)) {
                        engine->network = network;
                        engine->model_allocator = std::move(model_allocator);
                        engine->model_input_index = network->input_indexes().front();
                        engine->model_output_index = network->output_indexes().front();
                        engine->uses_vulkan = true;
                        ++g_active_vulkan_networks;
                        loaded = true;
                    } else {
                        network->clear();
                        network.reset();
                    }
                } else {
                    network->clear();
                    network.reset();
                }
                if (!loaded) DestroyNcnnGpuInstanceIfUnusedLocked();
            } catch (...) {
                if (network != nullptr) {
                    network->clear();
                    network.reset();
                }
                DestroyNcnnGpuInstanceIfUnusedLocked();
                throw;
            }
        }
        return loaded ? JNI_TRUE : JNI_FALSE;
    } catch (const std::bad_alloc&) {
        Throw(env, "java/lang/OutOfMemoryError", "Unable to load ncnn model pair");
        return JNI_FALSE;
    } catch (...) {
        Throw(env, "java/lang/IllegalStateException", "Unable to load ncnn model pair");
        return JNI_FALSE;
    }
#else
    return JNI_FALSE;
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_folio_feature_reader_FolioSuperResEngine_nativeCancel(
    JNIEnv* /* env */, jobject /* receiver */, jlong handle) {
    const std::shared_ptr<Engine> engine = FindEngine(handle);
    if (engine != nullptr) engine->cancelled.store(true, std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_com_folio_feature_reader_FolioSuperResEngine_nativeRelease(
    JNIEnv* /* env */, jobject /* receiver */, jlong handle) {
    std::shared_ptr<Engine> engine;
    {
        // Initialization and release are serialized. In-flight resize calls
        // keep a shared reference and observe cancellation before touching data.
        std::lock_guard<std::mutex> lock(g_engine_mutex);
        const auto found = g_engines.find(handle);
        if (found == g_engines.end()) return;
        engine = std::move(found->second);
        g_engines.erase(found);
        engine->released.store(true, std::memory_order_relaxed);
        engine->cancelled.store(true, std::memory_order_relaxed);
    }
    // Wait for any current extraction to observe cancellation before tearing
    // down its Net. GPU instance and Vulkan pipeline release use the same
    // lifecycle lock as model initialization.
    std::lock_guard<std::mutex> operation_lock(engine->operation_mutex);
#ifdef FOLIO_USE_NCNN
    std::lock_guard<std::mutex> lifecycle_lock(g_engine_mutex);
    if (engine->network != nullptr) {
        engine->network->clear();
        engine->network.reset();
    }
    engine->model_allocator.reset();
    engine->model_input_index = -1;
    engine->model_output_index = -1;
    if (engine->uses_vulkan && g_active_vulkan_networks > 0U) {
        --g_active_vulkan_networks;
        engine->uses_vulkan = false;
    }
    DestroyNcnnGpuInstanceIfUnusedLocked();
#endif
}

extern "C" JNIEXPORT jint JNICALL
Java_com_folio_feature_reader_FolioSuperResEngine_nativeTileSize(
    JNIEnv* /* env */, jobject /* receiver */, jint width, jint height,
    jlong peak_memory_budget_bytes) {
    if (peak_memory_budget_bytes <= 0) return 0;
    return folio::superres::ChooseTileHeight(
        width, height, 4, static_cast<std::uint64_t>(peak_memory_budget_bytes));
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_folio_feature_reader_FolioSuperResEngine_nativeUsesFp16(
    JNIEnv* env, jobject /* receiver */, jstring gpu_name) {
    return folio::superres::IsAdrenoDevice(ReadString(env, gpu_name)) ? JNI_FALSE : JNI_TRUE;
}
