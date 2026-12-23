if(NOT DEFINED CXX_PREFAB_DIR)
    message(FATAL_ERROR "CXX_PREFAB_DIR must be provided")
endif()

if(NOT TARGET cxx::cxx)
    add_library(cxx::cxx STATIC IMPORTED GLOBAL)
    set_target_properties(cxx::cxx PROPERTIES
        IMPORTED_LOCATION "${CXX_PREFAB_DIR}/libs/android.${ANDROID_ABI}/libcxx.a"
        INTERFACE_INCLUDE_DIRECTORIES "${CXX_PREFAB_DIR}/include"
        INTERFACE_COMPILE_OPTIONS "$<$<COMPILE_LANGUAGE:CXX>:-nostdinc++>")
    include("${CXX_PREFAB_DIR}/include/prefab/cmake-config.cmake")
endif()
