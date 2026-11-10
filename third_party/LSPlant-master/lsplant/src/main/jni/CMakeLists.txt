cmake_minimum_required(VERSION 3.28)
project(lsplant)

find_program(CCACHE ccache)

set(CMAKE_CXX_STANDARD 23)

if (CCACHE)
    set(CMAKE_CXX_COMPILER_LAUNCHER ${CCACHE})
    set(CMAKE_C_COMPILER_LAUNCHER ${CCACHE})
endif ()

if (LSPLANT_STANDALONE)
    find_package(cxx REQUIRED CONFIG)
    link_libraries(cxx::cxx)
endif()

set(SOURCES lsplant.cc)
file(GLOB_RECURSE MODULE_SOURCES CONFIGURE_DEPENDS "*.cxx")
file(GLOB_RECURSE MODULE_INTERFACES CONFIGURE_DEPENDS "*.ixx")
list(FILTER MODULE_SOURCES EXCLUDE REGEX "${PROJECT_SOURCE_DIR}.external.+")
list(FILTER MODULE_INTERFACES EXCLUDE REGEX "${PROJECT_SOURCE_DIR}.external.+")

set(DEX_BUILDER_BUILD_SHARED OFF CACHE INTERNAL "" FORCE)
add_subdirectory(external/dex_builder)

option(LSPLANT_BUILD_SHARED "If ON, lsplant will also build shared library" ON)

set(LSPLANT_SHARED_TARGET "${PROJECT_NAME}_shared")

if (LSPLANT_BUILD_SHARED)
    message(STATUS "Building lsplant as a shared library")
    add_library(${LSPLANT_SHARED_TARGET} SHARED ${SOURCES})
    set_target_properties(${LSPLANT_SHARED_TARGET} PROPERTIES
            OUTPUT_NAME ${PROJECT_NAME}
            CXX_SCAN_FOR_MODULES ON)
    target_sources(${LSPLANT_SHARED_TARGET} PRIVATE FILE_SET ms TYPE CXX_MODULES FILES ${MODULE_SOURCES})
    target_sources(${LSPLANT_SHARED_TARGET} PUBLIC FILE_SET CXX_MODULES FILES ${MODULE_INTERFACES})
    target_include_directories(${LSPLANT_SHARED_TARGET} PUBLIC include)
    target_include_directories(${LSPLANT_SHARED_TARGET} PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
    target_compile_options(${LSPLANT_SHARED_TARGET} PRIVATE -flto)
    target_link_options(${LSPLANT_SHARED_TARGET} PRIVATE -flto)
    add_custom_command(TARGET ${LSPLANT_SHARED_TARGET} POST_BUILD
            COMMAND ${CMAKE_COMMAND} -E make_directory ${DEBUG_SYMBOLS_PATH}/${ANDROID_ABI}
            COMMAND ${CMAKE_OBJCOPY} --only-keep-debug $<TARGET_FILE:${LSPLANT_SHARED_TARGET}>
            ${DEBUG_SYMBOLS_PATH}/${ANDROID_ABI}/${PROJECT_NAME}
            COMMAND ${CMAKE_STRIP} --strip-all $<TARGET_FILE:${LSPLANT_SHARED_TARGET}>)

    target_link_libraries(${LSPLANT_SHARED_TARGET} PRIVATE dex_builder_static)
    target_link_libraries(${LSPLANT_SHARED_TARGET} PUBLIC log)
endif()

add_library(${PROJECT_NAME} STATIC ${SOURCES})
set_target_properties(${PROJECT_NAME} PROPERTIES CXX_SCAN_FOR_MODULES ON)
target_sources(${PROJECT_NAME} PRIVATE FILE_SET ms TYPE CXX_MODULES FILES ${MODULE_SOURCES})
target_sources(${PROJECT_NAME} PUBLIC FILE_SET CXX_MODULES FILES ${MODULE_INTERFACES})
target_include_directories(${PROJECT_NAME} PUBLIC include)
target_include_directories(${PROJECT_NAME} PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

if (NOT DEFINED DEBUG_SYMBOLS_PATH)
    set(DEBUG_SYMBOLS_PATH ${CMAKE_BINARY_DIR}/symbols)
endif()

target_link_libraries(${PROJECT_NAME} PUBLIC dex_builder_static log)
