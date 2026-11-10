cmake_minimum_required(VERSION 3.18.1)
project("lsplant_test")

set(CMAKE_CXX_STANDARD 23)

set(EXTERAHOOK_NATIVE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../../../hook-core/src/main/cpp)
add_library(elf_img STATIC
        ${EXTERAHOOK_NATIVE_DIR}/elf_img.cpp
        ${EXTERAHOOK_NATIVE_DIR}/xz/linux/lib/xz/xz_crc32.c
        ${EXTERAHOOK_NATIVE_DIR}/xz/linux/lib/xz/xz_crc64.c
        ${EXTERAHOOK_NATIVE_DIR}/xz/linux/lib/xz/xz_dec_bcj.c
        ${EXTERAHOOK_NATIVE_DIR}/xz/linux/lib/xz/xz_dec_lzma2.c
        ${EXTERAHOOK_NATIVE_DIR}/xz/linux/lib/xz/xz_dec_stream.c)
set_target_properties(elf_img PROPERTIES CXX_STANDARD 20 CXX_SCAN_FOR_MODULES OFF)
target_include_directories(elf_img
        PUBLIC ${EXTERAHOOK_NATIVE_DIR}
        PRIVATE ${EXTERAHOOK_NATIVE_DIR}/xz/linux/lib/xz
        ${EXTERAHOOK_NATIVE_DIR}/xz/linux/include/linux
        ${EXTERAHOOK_NATIVE_DIR}/xz/userspace)
target_link_libraries(elf_img PRIVATE log)

add_library(test SHARED test.cpp)
set_target_properties(test PROPERTIES CXX_SCAN_FOR_MODULES ON)
find_package(dobby REQUIRED CONFIG)
find_package(lsplant REQUIRED CONFIG)

get_property(lsplant_INCLUDE TARGET lsplant::lsplant PROPERTY INTERFACE_INCLUDE_DIRECTORIES)
file(GLOB_RECURSE lsplant_MODULES "${lsplant_INCLUDE}/*.ixx")
target_sources(lsplant::lsplant INTERFACE FILE_SET CXX_MODULES BASE_DIRS ${lsplant_INCLUDE} FILES ${lsplant_MODULES})
set_target_properties(lsplant::lsplant PROPERTIES IMPORTED_CXX_MODULES_COMPILE_FEATURES "cxx_std_23")
set_target_properties(lsplant::lsplant PROPERTIES IMPORTED_CXX_MODULES_INCLUDE_DIRECTORIES "${lsplant_INCLUDE}")

target_link_libraries(test log z dobby::dobby lsplant::lsplant lsplant::dex_builder_static elf_img)
