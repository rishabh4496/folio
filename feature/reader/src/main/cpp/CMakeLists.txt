cmake_minimum_required(VERSION 3.22.1)
project(folio_super_res LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(folio_super_res_core STATIC folio_resampler.cpp)
target_include_directories(folio_super_res_core PUBLIC ${CMAKE_CURRENT_SOURCE_DIR})
set_target_properties(folio_super_res_core PROPERTIES POSITION_INDEPENDENT_CODE ON)
if(MSVC)
    target_compile_options(folio_super_res_core PRIVATE /W4 /permissive-)
else()
    target_compile_options(folio_super_res_core PRIVATE -Wall -Wextra -Wpedantic)
endif()

if(ANDROID)
    include(FetchContent)
    FetchContent_Declare(ncnn
        URL https://github.com/Tencent/ncnn/releases/download/20261020/ncnn-20261020-android-vulkan.zip
        URL_HASH SHA256=6e0c5f9b397faf32b923de2ef6210af9bf375851869dceff06a8005331981086
    )
    if(DEFINED FETCHCONTENT_SOURCE_DIR_NCNN AND
       EXISTS "${FETCHCONTENT_SOURCE_DIR_NCNN}/${ANDROID_ABI}/lib/cmake/ncnn/ncnnConfig.cmake")
        set(ncnn_SOURCE_DIR "${FETCHCONTENT_SOURCE_DIR_NCNN}")
    else()
        FetchContent_GetProperties(ncnn)
        if(NOT ncnn_POPULATED)
            FetchContent_Populate(ncnn)
        endif()
    endif()
    set(ncnn_DIR "${ncnn_SOURCE_DIR}/${ANDROID_ABI}/lib/cmake/ncnn")
    find_package(ncnn CONFIG REQUIRED NO_DEFAULT_PATH)

    # ncnn does not need exceptions in its callers, but the JNI boundary uses
    # them to turn allocation and model-load failures into safe Kotlin errors.
    get_target_property(ncnn_compile_options ncnn INTERFACE_COMPILE_OPTIONS)
    if(ncnn_compile_options)
        list(REMOVE_ITEM ncnn_compile_options "-fno-exceptions")
        set_property(TARGET ncnn PROPERTY INTERFACE_COMPILE_OPTIONS "${ncnn_compile_options}")
    endif()

    add_library(folio_super_res SHARED folio_super_res_engine.cpp)
    target_include_directories(folio_super_res PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
    target_link_libraries(folio_super_res PRIVATE folio_super_res_core ncnn log)
    target_compile_definitions(folio_super_res PRIVATE FOLIO_USE_NCNN=1)
    if(MSVC)
        target_compile_options(folio_super_res PRIVATE /W4 /permissive-)
    else()
        target_compile_options(folio_super_res PRIVATE -Wall -Wextra -Wpedantic -fexceptions)
    endif()

    # Android 15 devices with 16 KB pages require every ELF LOAD segment to be
    # aligned accordingly. Keep the armeabi-v7a fallback aligned as well.
    if(ANDROID_ABI STREQUAL "arm64-v8a" OR
       ANDROID_ABI STREQUAL "x86_64" OR
       ANDROID_ABI STREQUAL "armeabi-v7a")
        target_link_options(folio_super_res PRIVATE
            "-Wl,-z,max-page-size=16384"
            "-Wl,-z,common-page-size=16384")
    endif()
else()
    option(FOLIO_BUILD_SELF_TESTS "Build portable native resampler self-checks" ON)
    if(FOLIO_BUILD_SELF_TESTS)
        enable_testing()
        add_executable(folio_super_res_self_test folio_resampler_self_test.cpp)
        target_link_libraries(folio_super_res_self_test PRIVATE folio_super_res_core)
        if(MSVC)
            target_compile_options(folio_super_res_self_test PRIVATE /W4 /permissive-)
        else()
            target_compile_options(folio_super_res_self_test PRIVATE -Wall -Wextra -Wpedantic)
        endif()
        add_test(NAME folio_super_res_self_test COMMAND folio_super_res_self_test)

        # When a JDK is available, compile the JNI translation unit on the host
        # as an additional syntax/API check. The Android shared library remains
        # the only shipped target.
        find_package(JNI QUIET)
        if(JNI_FOUND)
            add_library(folio_super_res_jni_compile_check OBJECT folio_super_res_engine.cpp)
            target_include_directories(folio_super_res_jni_compile_check PRIVATE
                ${CMAKE_CURRENT_SOURCE_DIR} ${JNI_INCLUDE_DIRS})
            if(MSVC)
                target_compile_options(folio_super_res_jni_compile_check PRIVATE /W4 /permissive-)
            else()
                target_compile_options(folio_super_res_jni_compile_check PRIVATE -Wall -Wextra -Wpedantic)
            endif()
        endif()
    endif()
endif()
