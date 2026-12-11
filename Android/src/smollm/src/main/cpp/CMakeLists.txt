cmake_minimum_required(VERSION 3.22.1)
project("smollm")

# llama.cpp must be cloned at the project root as a submodule
# git submodule add https://github.com/ggerganov/llama.cpp.git
# Dynamic ggml backends + Vulkan GPU offload on arm64-v8a
set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
if (ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
    set(GGML_VULKAN ON CACHE BOOL "" FORCE)
    # NDK has no vulkan.hpp; point VULKAN_HEADERS_DIR at a Khronos Vulkan-Headers checkout.
    if (DEFINED ENV{VULKAN_HEADERS_DIR})
        set(Vulkan_INCLUDE_DIR "$ENV{VULKAN_HEADERS_DIR}/include" CACHE PATH "" FORCE)
    endif()
    if (DEFINED ENV{SPIRV_HEADERS_DIR})
        include_directories(SYSTEM "$ENV{SPIRV_HEADERS_DIR}/include")
        list(APPEND CMAKE_FIND_ROOT_PATH "$ENV{SPIRV_HEADERS_DIR}")
        list(APPEND CMAKE_PREFIX_PATH "$ENV{SPIRV_HEADERS_DIR}")
        set(SPIRV-Headers_DIR "$ENV{SPIRV_HEADERS_DIR}/share/cmake/SPIRV-Headers" CACHE PATH "" FORCE)
    endif()
    file(GLOB NDK_GLSLC "${ANDROID_NDK}/shader-tools/*/glslc")
    if (NDK_GLSLC)
        list(GET NDK_GLSLC 0 NDK_GLSLC_PATH)
        # The original APK's libggml-vulkan has no int-dot (MMQ/MMVQ q8_1), coopmat, bf16 or fp4 shaders:
        # it was built with a glslc lacking those extensions. NDK glslc has them, and on Adreno's
        # proprietary driver those pipelines crash / time out. Fail ggml's glslc feature probes so the
        # shader set matches the original; every real shader compile passes through untouched.
        set(GLSLC_WRAPPER "${CMAKE_BINARY_DIR}/glslc-no-ext")
        file(WRITE "${GLSLC_WRAPPER}" "#!/bin/sh
case \"$*\" in
  *feature-tests/*)
    for e in GL_KHR_cooperative_matrix GL_NV_cooperative_matrix2 GL_NV_cooperative_matrix_decode_vector \\
             GL_EXT_integer_dot_product GL_EXT_bfloat16 GL_EXT_float_e2m1 GL_EXT_float_e4m3; do
      echo \"error: extension not supported: $e\" >&2
    done
    exit 1;;
esac
exec \"${NDK_GLSLC_PATH}\" \"$@\"
")
        file(CHMOD "${GLSLC_WRAPPER}" PERMISSIONS OWNER_READ OWNER_WRITE OWNER_EXECUTE GROUP_READ GROUP_EXECUTE WORLD_READ WORLD_EXECUTE)
        set(Vulkan_GLSLC_EXECUTABLE "${GLSLC_WRAPPER}" CACHE FILEPATH "" FORCE)
    endif()
endif()

add_subdirectory(../../../../llama.cpp llama.cpp)
set(LLAMA_DIR_RELATIVE "../../../../llama.cpp")
get_filename_component(LLAMA_DIR ${LLAMA_DIR_RELATIVE} ABSOLUTE)

set(GGML_DIR ${LLAMA_DIR}/ggml)
set(COMMON_DIR ${LLAMA_DIR}/common)
set(VENDOR_DIR ${LLAMA_DIR}/vendor)

target_compile_options(
        llama
        PUBLIC
        -fvisibility=hidden -fvisibility-inlines-hidden
)
target_compile_options(
        llama
        PUBLIC
        -ffunction-sections -fdata-sections
)
target_link_options(
        llama
        PRIVATE
        -Wl,--gc-sections -flto
        -Wl,--exclude-libs,ALL
)

function(build_library target_name)
    add_library(
            ${target_name}
            SHARED
            LLMInference.cpp
            smollm.cpp
    )
    target_include_directories(
            ${target_name}
            PUBLIC
            ${COMMON_DIR}
            ${GGML_DIR}/include
            ${GGML_DIR}/src
            ${GGML_DIR}/src/ggml-cpu
            ${LLAMA_DIR}/include
            ${VENDOR_DIR}
    )
    target_compile_options(
            ${target_name}
            PUBLIC
            -fvisibility=hidden -fvisibility-inlines-hidden
    )
    target_compile_options(
            ${target_name}
            PUBLIC
            -ffunction-sections -fdata-sections
    )
    target_link_libraries(
            ${target_name}
            android log llama common
    )
    target_link_options(
            ${target_name}
            PRIVATE
            -Wl,--gc-sections -flto
            -Wl,--exclude-libs,ALL
    )
endfunction()

function(build_library_arm64 target_name cpu_flags)
    build_library(${target_name})
    target_compile_options(
            ${target_name}
            PUBLIC
            -DGGML_USE_CPU -DGGML_USE_CPU_AARCH64 ${cpu_flags} -O3
    )
endfunction()

function(build_library_universal target_name)
    build_library(${target_name})
    target_compile_options(
            ${target_name}
            PUBLIC
            -DGGML_USE_CPU -O3
    )
endfunction()

if (${ANDROID_ABI} STREQUAL "arm64-v8a")
    build_library_arm64("smollm" "-march=armv8-a")
else()
    build_library_universal("smollm")
endif()

# GGUFReader library
set(TARGET_NAME_GGUF_READER ggufreader)
add_library(${TARGET_NAME_GGUF_READER} SHARED GGUFReader.cpp)
target_include_directories(
        ${TARGET_NAME_GGUF_READER}
        PUBLIC
        ${GGML_DIR}/include
)
target_compile_options(
        ${TARGET_NAME_GGUF_READER}
        PUBLIC
        -fvisibility=hidden -fvisibility-inlines-hidden -ffunction-sections -fdata-sections
)
target_link_libraries(
        ${TARGET_NAME_GGUF_READER}
        ggml
)
target_link_options(
        ${TARGET_NAME_GGUF_READER}
        PRIVATE
        -Wl,--gc-sections -flto
        -Wl,--exclude-libs,ALL
)
