cmake_minimum_required(VERSION 3.22.1)
project(midisynth C)

# Prebuilt FluidSynth 2.6.3 (LGPL-2.1) from https://github.com/FluidSynth/fluidsynth/releases.
# The .so files and their dependencies live in ../jniLibs/<abi>/ and are packaged from there.
set(FLUIDSYNTH_DIR ${CMAKE_CURRENT_SOURCE_DIR}/fluidsynth)
set(FLUIDSYNTH_LIB ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libfluidsynth.so)

add_library(midisynth SHARED fluidsynth_jni.c)
target_include_directories(midisynth PRIVATE ${FLUIDSYNTH_DIR}/include)
target_link_libraries(midisynth ${FLUIDSYNTH_LIB} android log)
