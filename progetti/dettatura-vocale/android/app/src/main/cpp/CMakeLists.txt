cmake_minimum_required(VERSION 3.22)
project(dettami_native C CXX)

# whisper.cpp (MIT) come sottomodulo git, versione fissata v1.9.6
set(WHISPER_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/whisper.cpp)

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(WHISPER_CURL OFF CACHE BOOL "" FORCE)
set(WHISPER_SDL2 OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
# Snapdragon 8 Elite (S25 Ultra) e 8 Gen 1 (Tab S8 Ultra, core Armv9) supportano dotprod, fp16 e i8mm
set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16+i8mm" CACHE STRING "" FORCE)
# ottimizzazione massima anche nella build "RelWithDebInfo" usata da Gradle
set(CMAKE_C_FLAGS_RELWITHDEBINFO "-O3 -DNDEBUG" CACHE STRING "" FORCE)
set(CMAKE_CXX_FLAGS_RELWITHDEBINFO "-O3 -DNDEBUG" CACHE STRING "" FORCE)

add_subdirectory(${WHISPER_DIR} whisper_build EXCLUDE_FROM_ALL)

add_library(dettami SHARED dettami_jni.cpp)
target_link_libraries(dettami PRIVATE whisper log android)
target_compile_options(dettami PRIVATE -O3)
target_link_options(dettami PRIVATE -Wl,-z,max-page-size=16384)
