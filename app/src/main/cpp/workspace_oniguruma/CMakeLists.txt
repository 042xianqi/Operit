cmake_minimum_required(VERSION 3.22.1)
project(workspace_oniguruma LANGUAGES C CXX)

include(FetchContent)
if(POLICY CMP0135)
    cmake_policy(SET CMP0135 NEW)
endif()
set(CMAKE_POLICY_DEFAULT_CMP0077 NEW)
set(BUILD_SHARED_LIBS OFF)
set(BUILD_TEST OFF)
set(INSTALL_DOCUMENTATION OFF)
set(INSTALL_EXAMPLES OFF)
FetchContent_Declare(operit_oniguruma
    URL https://codeload.github.com/kkos/oniguruma/tar.gz/refs/tags/v6.9.10
    URL_HASH SHA256=ad92309d0d13eebc27f6592e875f3efbfa3dda2bf6da5952e00f0a2120c921a8
)
FetchContent_MakeAvailable(operit_oniguruma)
set_target_properties(onig PROPERTIES POSITION_INDEPENDENT_CODE ON C_VISIBILITY_PRESET hidden)

if(CMAKE_C_COMPILER_ID MATCHES "GNU|Clang")
    # 生成表用 {-1} 标记空槽，未列出的字段按 C 规则初始化为零。
    set_property(SOURCE
        "${operit_oniguruma_SOURCE_DIR}/src/unicode.c"
        "${operit_oniguruma_SOURCE_DIR}/src/euc_jp_prop.c"
        "${operit_oniguruma_SOURCE_DIR}/src/sjis_prop.c"
        TARGET_DIRECTORY onig
        APPEND PROPERTY COMPILE_OPTIONS -Wno-missing-field-initializers
    )
endif()

add_library(workspace_oniguruma SHARED native_scanner.cpp)
target_compile_features(workspace_oniguruma PRIVATE cxx_std_17)
set_target_properties(workspace_oniguruma PROPERTIES CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN ON)
target_link_libraries(workspace_oniguruma PRIVATE onig)

if(CMAKE_CXX_COMPILER_ID MATCHES "GNU|Clang")
    # Debug APK 保持原生扫描优化，常见的大文件匹配会重复运行此路径。
    target_compile_options(onig PRIVATE $<$<CONFIG:Debug>:-O3>)
    target_compile_options(workspace_oniguruma PRIVATE $<$<CONFIG:Debug>:-O3>)
endif()

if(NOT ANDROID)
    # JVM 回归只需要 JNI 头文件，载入时由当前 JVM 提供接口。
    find_path(OPERIT_JNI_INCLUDE_DIR jni.h HINTS "${OPERIT_JAVA_HOME}/include" REQUIRED)
    find_path(OPERIT_JNI_PLATFORM_DIR jni_md.h HINTS "${OPERIT_JNI_INCLUDE_DIR}"
        PATH_SUFFIXES linux darwin win32 REQUIRED)
    target_include_directories(workspace_oniguruma PRIVATE
        "${OPERIT_JNI_INCLUDE_DIR}" "${OPERIT_JNI_PLATFORM_DIR}")
endif()
