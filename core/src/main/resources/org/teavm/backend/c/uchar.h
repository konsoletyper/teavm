#pragma once

#include <errno.h>
#include <stdint.h>

#if TEAVM_PSP || defined(__APPLE__)
#include <wchar.h>

typedef uint16_t char16_t;
typedef int char32_t;
#else
#include <uchar.h>
#endif

typedef struct {
    char16_t surrogate;
} TeaVM_Utf8State;

static inline size_t teavm_c16rtombFallback(char* s, char16_t c16, TeaVM_Utf8State* state) {
    uint32_t cp = c16;
    if (state->surrogate != 0) {
        uint32_t high = state->surrogate;
        state->surrogate = 0;
        if (c16 < 0xDC00 || c16 > 0xDFFF) {
            errno = EILSEQ;
            return (size_t) -1;
        }
        cp = 0x10000 + ((high - 0xD800) << 10) + (c16 - 0xDC00);
    } else if (c16 >= 0xD800 && c16 <= 0xDBFF) {
        state->surrogate = c16;
        return 0;
    } else if (c16 >= 0xDC00 && c16 <= 0xDFFF) {
        errno = EILSEQ;
        return (size_t) -1;
    }

    if (cp < 0x80) {
        s[0] = (char) cp;
        return 1;
    } else if (cp < 0x800) {
        s[0] = (char) (0xC0 | (cp >> 6));
        s[1] = (char) (0x80 | (cp & 0x3F));
        return 2;
    } else if (cp < 0x10000) {
        s[0] = (char) (0xE0 | (cp >> 12));
        s[1] = (char) (0x80 | ((cp >> 6) & 0x3F));
        s[2] = (char) (0x80 | (cp & 0x3F));
        return 3;
    } else {
        s[0] = (char) (0xF0 | (cp >> 18));
        s[1] = (char) (0x80 | ((cp >> 12) & 0x3F));
        s[2] = (char) (0x80 | ((cp >> 6) & 0x3F));
        s[3] = (char) (0x80 | (cp & 0x3F));
        return 4;
    }
}

// The runtime passes all remaining input at once and stops on incomplete input.
static inline size_t teavm_mbrtoc16Fallback(char16_t* pc16, const char* s, size_t n, TeaVM_Utf8State* state) {
    if (state->surrogate != 0) {
        *pc16 = state->surrogate;
        state->surrogate = 0;
        return (size_t) -3;
    }
    if (n == 0) {
        return (size_t) -2;
    }

    unsigned char lead = (unsigned char) s[0];
    if (lead < 0x80) {
        *pc16 = lead;
        return lead == 0 ? 0 : 1;
    }

    uint32_t cp;
    size_t len;
    unsigned char min = 0x80;
    unsigned char max = 0xBF;
    if (lead >= 0xC2 && lead <= 0xDF) {
        cp = lead & 0x1F;
        len = 2;
    } else if (lead >= 0xE0 && lead <= 0xEF) {
        cp = lead & 0x0F;
        len = 3;
        min = lead == 0xE0 ? 0xA0 : 0x80;
        max = lead == 0xED ? 0x9F : 0xBF;
    } else if (lead >= 0xF0 && lead <= 0xF4) {
        cp = lead & 0x07;
        len = 4;
        min = lead == 0xF0 ? 0x90 : 0x80;
        max = lead == 0xF4 ? 0x8F : 0xBF;
    } else {
        errno = EILSEQ;
        return (size_t) -1;
    }

    for (size_t i = 1; i < len; ++i) {
        if (i == n) {
            return (size_t) -2;
        }
        unsigned char next = (unsigned char) s[i];
        if (next < min || next > max) {
            errno = EILSEQ;
            return (size_t) -1;
        }
        cp = (cp << 6) | (next & 0x3F);
        min = 0x80;
        max = 0xBF;
    }

    if (cp < 0x10000) {
        *pc16 = (char16_t) cp;
    } else {
        cp -= 0x10000;
        *pc16 = (char16_t) (0xD800 + (cp >> 10));
        state->surrogate = (char16_t) (0xDC00 + (cp & 0x3FF));
    }
    return len;
}

#if TEAVM_PSP || defined(__APPLE__)
typedef TeaVM_Utf8State TeaVM_MbState;
#define teavm_c16rtomb teavm_c16rtombFallback
#define teavm_mbrtoc16 teavm_mbrtoc16Fallback
#else
typedef mbstate_t TeaVM_MbState;
#define teavm_c16rtomb c16rtomb
#define teavm_mbrtoc16 mbrtoc16
#endif
