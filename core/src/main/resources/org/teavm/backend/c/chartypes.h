#pragma once
#include "definitions.h"

#ifndef TEAVM_USE_UCHAR
    #if TEAVM_PSP || TEAVM_APPLE
        #define TEAVM_USE_UCHAR 0
    #else
        #define TEAVM_USE_UCHAR 1
    #endif
#endif

#if TEAVM_USE_UCHAR
    #include <uchar.h>
#else
    #include <stdint.h>
    #include <wchar.h>
    typedef uint16_t char16_t;
    typedef uint32_t char32_t;
#endif
