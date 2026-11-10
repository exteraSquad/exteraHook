cmake_minimum_required(VERSION 3.18.1)
project("exterahook")

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(XZ_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/xz)

set(SLICER_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/slicer)
set(SLICER_SOURCES
        ${SLICER_DIR}/bytecode_encoder.cc
        ${SLICER_DIR}/code_ir.cc
        ${SLICER_DIR}/control_flow_graph.cc
        ${SLICER_DIR}/debuginfo_encoder.cc
        ${SLICER_DIR}/dex_ir_builder.cc
        ${SLICER_DIR}/instrumentation.cc
        ${SLICER_DIR}/tryblocks_encoder.cc
)
set_source_files_properties(${SLICER_SOURCES} PROPERTIES COMPILE_OPTIONS "-w")

add_library(exterahook STATIC
        backend/inline_hooker.cpp
        common/jni_util.cpp
        jni/entry.cpp
        jni/natives.cpp
        partial/art_access.cpp
        partial/dex_patcher.cpp
        partial/dex_validator.cpp
        partial/partial_jni.cpp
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
        ${SLICER_SOURCES}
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

get_target_property(DEX_BUILDER_INCLUDE lsplant::dex_builder_static INTERFACE_INCLUDE_DIRECTORIES)
target_include_directories(exterahook PRIVATE ${SLICER_DIR}/include ${DEX_BUILDER_INCLUDE}/slicer)

target_link_libraries(exterahook PUBLIC log lsplant::lsplant lsplant::dex_builder_static shadowhook::shadowhook)
