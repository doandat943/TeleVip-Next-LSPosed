cmake_minimum_required(VERSION 3.28)
project(televipnext LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_STANDARD 11)

if (NOT DEFINED LSPLANT_DIR)
    message(FATAL_ERROR "LSPLANT_DIR must be provided")
endif()
if (NOT DEFINED XDL_DIR)
    message(FATAL_ERROR "XDL_DIR must be provided")
endif()
if (NOT DEFINED DOBBY_PREFAB_DIR)
    message(FATAL_ERROR "DOBBY_PREFAB_DIR must be provided")
endif()
if (NOT DEFINED CXX_PREFAB_DIR)
    message(FATAL_ERROR "CXX_PREFAB_DIR must be provided")
endif()

find_package(cxx REQUIRED CONFIG)

set(LSPLANT_BUILD_SHARED OFF CACHE BOOL "" FORCE)
set(LSPLANT_STANDALONE ON CACHE BOOL "" FORCE)
set(DEX_BUILDER_BUILD_SHARED OFF CACHE BOOL "" FORCE)
add_subdirectory(${LSPLANT_DIR}/lsplant/src/main/jni ${CMAKE_CURRENT_BINARY_DIR}/lsplant)

set(XDL_CPP_DIR ${XDL_DIR}/xdl/src/main/cpp)
add_library(xdl_static STATIC
        xdl_prefix.c
        ${XDL_CPP_DIR}/xdl_iterate.c
        ${XDL_CPP_DIR}/xdl_linker.c
        ${XDL_CPP_DIR}/xdl_lzma.c
        ${XDL_CPP_DIR}/xdl_util.c)
target_include_directories(xdl_static PUBLIC
        ${CMAKE_CURRENT_SOURCE_DIR}
        ${XDL_CPP_DIR}/include
        ${XDL_CPP_DIR})
target_compile_options(xdl_static PRIVATE -ffunction-sections -fdata-sections -fvisibility=hidden)

add_library(dobby STATIC IMPORTED)
set_target_properties(dobby PROPERTIES
        IMPORTED_LOCATION "${DOBBY_PREFAB_DIR}/libs/android.${ANDROID_ABI}/libdobby.a"
        INTERFACE_INCLUDE_DIRECTORIES "${DOBBY_PREFAB_DIR}/include")

add_library(televipnext SHARED televipnext.cpp)
set_target_properties(televipnext PROPERTIES CXX_SCAN_FOR_MODULES OFF)
target_compile_options(televipnext PRIVATE
        -ffunction-sections
        -fdata-sections
        -fvisibility=hidden)
target_link_options(televipnext PRIVATE
        -Wl,-z,max-page-size=16384
        -Wl,--gc-sections
        -Wl,--exclude-libs,ALL)
target_link_libraries(televipnext PRIVATE
        lsplant_static
        cxx::cxx
        dobby
        xdl_static
        log
        z
        dl)

add_custom_command(TARGET televipnext POST_BUILD
        COMMAND ${CMAKE_STRIP} --strip-unneeded $<TARGET_FILE:televipnext>)
