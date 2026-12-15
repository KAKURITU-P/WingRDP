cmake_minimum_required(VERSION 3.22)
project(wingrdp LANGUAGES C)

# 事前ビルドした FreeRDP（install prefix）へのパスは Gradle から渡す
set(FREERDP_INSTALL_ROOT "" CACHE PATH "FreeRDP install root")

add_library(wingrdp SHARED wingrdp.c)

# OpenSSL headers matching the copy FreeRDP was built against. FreeRDP
# exports the OpenSSL symbols on Android, so no extra link library is needed.
set(OPENSSL_INCLUDE_DIR "" CACHE PATH "OpenSSL include directory used by FreeRDP")

target_include_directories(wingrdp PRIVATE
    ${FREERDP_INSTALL_ROOT}/include
    ${FREERDP_INSTALL_ROOT}/include/freerdp3
    ${FREERDP_INSTALL_ROOT}/include/winpr3
)
if (OPENSSL_INCLUDE_DIR)
    target_include_directories(wingrdp PRIVATE ${OPENSSL_INCLUDE_DIR})
endif()

# 事前ビルドされた FreeRDP / WinPR をインポート
add_library(freerdp3 SHARED IMPORTED)
set_target_properties(freerdp3 PROPERTIES
    IMPORTED_LOCATION ${FREERDP_INSTALL_ROOT}/lib/libfreerdp3.so)

add_library(winpr3 SHARED IMPORTED)
set_target_properties(winpr3 PROPERTIES
    IMPORTED_LOCATION ${FREERDP_INSTALL_ROOT}/lib/libwinpr3.so)

add_library(freerdp-client3 SHARED IMPORTED)
set_target_properties(freerdp-client3 PROPERTIES
    IMPORTED_LOCATION ${FREERDP_INSTALL_ROOT}/lib/libfreerdp-client3.so)

target_link_libraries(wingrdp
    freerdp3
    freerdp-client3
    winpr3
    android
    log
)
