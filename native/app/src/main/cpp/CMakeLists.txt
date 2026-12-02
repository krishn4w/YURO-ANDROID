cmake_minimum_required(VERSION 3.22.1)
project(yuro_image LANGUAGES CXX)
add_library(yuro_image SHARED image.cpp)
target_compile_features(yuro_image PRIVATE cxx_std_17)
