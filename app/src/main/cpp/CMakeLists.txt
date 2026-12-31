cmake_minimum_required(VERSION 3.22)
project(garden LANGUAGES CXX)
find_program(GLSLC glslc HINTS "${ANDROID_NDK}/shader-tools/${ANDROID_HOST_TAG}" "${ANDROID_NDK}/shader-tools/linux-x86_64" NO_CMAKE_FIND_ROOT_PATH REQUIRED)
add_library(garden SHARED garden.cpp)
target_compile_features(garden PRIVATE cxx_std_17)
target_compile_definitions(garden PRIVATE VK_USE_PLATFORM_ANDROID_KHR)
target_include_directories(garden PRIVATE "${CMAKE_CURRENT_BINARY_DIR}")
foreach(stage vert frag)
  add_custom_command(OUTPUT "${stage}.inc"
    COMMAND "${GLSLC}" -mfmt=c "${CMAKE_CURRENT_SOURCE_DIR}/sprite.${stage}" -o "${stage}.inc"
    DEPENDS "sprite.${stage}" VERBATIM)
  target_sources(garden PRIVATE "${stage}.inc")
endforeach()
target_link_libraries(garden PRIVATE android vulkan log)
