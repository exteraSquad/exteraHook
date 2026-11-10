cmake_minimum_required(VERSION 3.18.1)
project("exterahook")

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(XZ_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/xz)

add_library(exterahook STATIC
        backend/inline_hooker.cpp
        common/jni_util.cpp
        jni/entry.cpp
        jni/natives.cpp
        policy/target_blacklist.cpp
        runtime/art_symbols.cpp
        runtime/elf_image.cpp
        runtime/platform.cpp
        runtime/runtime.cpp
        services/constructor_invoker.cpp
        services/runtime_services.cpp
        ${XZ_DIR}/linux/lib/xz/xz_crc32.c
        ${XZ_DIR}/linux/lib/xz/xz_crc64.c
        ${XZ_DIR}/linux/lib/xz/xz_dec_bcj.c
        ${XZ_DIR}/linux/lib/xz/xz_dec_lzma2.c
        ${XZ_DIR}/linux/lib/xz/xz_dec_stream.c
)

target_include_directories(exterahook
        PUBLIC include
        PRIVATE . ${XZ_DIR}/linux/lib/xz ${XZ_DIR}/linux/include/linux ${XZ_DIR}/userspace
)

set_target_properties(exterahook PROPERTIES
        C_VISIBILITY_PRESET hidden
        CXX_VISIBILITY_PRESET hidden
        VISIBILITY_INLINES_HIDDEN YES
)

target_compile_options(exterahook PRIVATE $<$<COMPILE_LANGUAGE:CXX>:-Wall -Wextra -Wno-unused-parameter>)

option(EXTERAHOOK_FAULT_INJECTION "Enable debug-only fault injection knobs" OFF)
if (EXTERAHOOK_FAULT_INJECTION)
    target_compile_definitions(exterahook PRIVATE EXTERAHOOK_FAULT_INJECTION=1)
endif ()

find_package(lsplant REQUIRED CONFIG)
find_package(shadowhook REQUIRED CONFIG)

target_link_libraries(exterahook PUBLIC log lsplant::lsplant shadowhook::shadowhook)
