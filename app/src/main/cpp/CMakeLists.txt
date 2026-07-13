cmake_minimum_required(VERSION 3.22.1)

project("slmserver")

# Configure build directory for llama.cpp targets
set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)

# Explicitly force building the common utils library from llama.cpp
set(LLAMA_BUILD_COMMON ON CACHE BOOL "Force build common utils library" FORCE)
set(GGML_VULKAN ON CACHE BOOL "Build with Vulkan support" FORCE)
if(NOT Vulkan_GLSLC_EXECUTABLE OR NOT EXISTS "${Vulkan_GLSLC_EXECUTABLE}")
    if(DEFINED CMAKE_ANDROID_NDK AND EXISTS "${CMAKE_ANDROID_NDK}/shader-tools/linux-x86_64/glslc")
        set(Vulkan_GLSLC_EXECUTABLE "${CMAKE_ANDROID_NDK}/shader-tools/linux-x86_64/glslc" CACHE FILEPATH "Path to Vulkan shader compiler" FORCE)
    elseif(DEFINED ENV{ANDROID_NDK_ROOT} AND EXISTS "$ENV{ANDROID_NDK_ROOT}/shader-tools/linux-x86_64/glslc")
        set(Vulkan_GLSLC_EXECUTABLE "$ENV{ANDROID_NDK_ROOT}/shader-tools/linux-x86_64/glslc" CACHE FILEPATH "Path to Vulkan shader compiler" FORCE)
    else()
        set(Vulkan_GLSLC_EXECUTABLE "/home/utpal/Android/Sdk/ndk/28.2.13676358/shader-tools/linux-x86_64/glslc" CACHE FILEPATH "Path to Vulkan shader compiler" FORCE)
    endif()
endif()
set(SPIRV-Headers_DIR "${CMAKE_CURRENT_SOURCE_DIR}/spirv-headers" CACHE PATH "Path to SPIRV-Headers" FORCE)
include_directories(SYSTEM "${CMAKE_CURRENT_SOURCE_DIR}/vulkan-headers/include")
include_directories(SYSTEM "${CMAKE_CURRENT_SOURCE_DIR}/spirv-headers/include")

# Add llama.cpp project subdirectory
# This builds 'llama' and 'llama-common' targets natively for Android ABIs
add_subdirectory(llama.cpp build-llama)

if(TARGET ggml-vulkan)
    target_compile_options(ggml-vulkan PRIVATE "-g0" "-O1")
endif()

# Add our shared JNI library
add_library(
    llama-jni
    SHARED
    llama-jni.cpp
)

# Set include search paths
target_include_directories(
    llama-jni PRIVATE
    llama.cpp
    llama.cpp/common
    llama.cpp/include
    llama.cpp/ggml/include
)

# Link JNI library with llama, llama-common, and Android system libraries
find_library(
    log-lib
    log
)

target_link_libraries(
    llama-jni
    llama
    llama-common
    ${log-lib}
    android
    vulkan
)
