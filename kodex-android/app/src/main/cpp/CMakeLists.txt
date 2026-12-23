cmake_minimum_required(VERSION 3.22.1)
project(kodex_native C ASM)

if(NOT DEFINED WAMR_DIR)
  set(WAMR_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/wamr")
endif()
if(NOT EXISTS "${WAMR_DIR}/build-scripts/runtime_lib.cmake")
  message(FATAL_ERROR "WAMR not found at ${WAMR_DIR}. Run scripts/fetch_wamr.sh first.")
endif()

set(WAMR_BUILD_PLATFORM "android")
if(ANDROID_ABI STREQUAL "arm64-v8a")
  set(WAMR_BUILD_TARGET "AARCH64")
elseif(ANDROID_ABI STREQUAL "x86_64")
  set(WAMR_BUILD_TARGET "X86_64")
else()
  message(FATAL_ERROR "Unsupported ABI ${ANDROID_ABI}")
endif()

# Same interpreter configuration that passed 23/23 on iOS (software bounds checks, no JIT/AOT).
include("${CMAKE_CURRENT_SOURCE_DIR}/wamr_flags.cmake")

set(WAMR_ROOT_DIR "${WAMR_DIR}")
include("${WAMR_ROOT_DIR}/build-scripts/runtime_lib.cmake")

add_library(kodex_native SHARED kodex_jni.c WasmRunner.c ${WAMR_RUNTIME_LIB_SOURCE})
target_include_directories(kodex_native PRIVATE "${WAMR_ROOT_DIR}/core/iwasm/include" "${CMAKE_CURRENT_SOURCE_DIR}")
target_link_libraries(kodex_native log m dl)
# Devices with 16 KB memory pages (Android 15+) need 16 KB-aligned ELF segments.
target_link_options(kodex_native PRIVATE "-Wl,-z,max-page-size=16384")
