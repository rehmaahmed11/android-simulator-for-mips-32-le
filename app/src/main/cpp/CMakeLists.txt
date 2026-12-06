cmake_minimum_required(VERSION 3.22.1)
project(alisim_android LANGUAGES CXX)
add_library(alisim_android SHARED native_bridge.cpp machine.cpp
    alicore/alicore.cpp alicore/alicore_exec.cpp alicore/alicore_fpu.cpp)
target_compile_features(alisim_android PRIVATE cxx_std_17)
target_compile_options(alisim_android PRIVATE -O2 -fexceptions)
