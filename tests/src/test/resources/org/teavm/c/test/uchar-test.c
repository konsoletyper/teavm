/*
 *  Copyright 2026 Alexey Andreev.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *       http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
#include "uchar-test.h"
#include "../uchar.h"

#undef NDEBUG
#include <assert.h>
#include <string.h>

void checkUcharValidSequences(void) {
    const struct {
        char16_t first;
        char16_t second;
        size_t length;
        const char* utf8;
    } cases[] = {
        { 0x0000, 0, 1, "\x00" },
        { 0x007F, 0, 1, "\x7F" },
        { 0x0080, 0, 2, "\xC2\x80" },
        { 0x07FF, 0, 2, "\xDF\xBF" },
        { 0x0800, 0, 3, "\xE0\xA0\x80" },
        { 0xD7FF, 0, 3, "\xED\x9F\xBF" },
        { 0xE000, 0, 3, "\xEE\x80\x80" },
        { 0xFFFF, 0, 3, "\xEF\xBF\xBF" },
        { 0xD800, 0xDC00, 4, "\xF0\x90\x80\x80" },
        { 0xD83D, 0xDE00, 4, "\xF0\x9F\x98\x80" },
        { 0xDBFF, 0xDFFF, 4, "\xF4\x8F\xBF\xBF" },
    };

    TeaVM_Utf8State encoder = {0};
    TeaVM_Utf8State decoder = {0};
    for (size_t i = 0; i < sizeof(cases) / sizeof(cases[0]); ++i) {
        char encoded[4] = { 'X', 'X', 'X', 'X' };
        char16_t first = cases[i].first;
        char16_t second = cases[i].second;
        size_t length = cases[i].length;
        if (second != 0) {
            assert(teavm_c16rtombFallback(encoded, first, &encoder) == 0);
            assert(memcmp(encoded, "XXXX", sizeof(encoded)) == 0);
        }
        assert(teavm_c16rtombFallback(encoded, second != 0 ? second : first, &encoder) == length);
        assert(memcmp(encoded, cases[i].utf8, length) == 0);

        for (size_t n = 0; n < length; ++n) {
            char16_t unit = 'X';
            assert(teavm_mbrtoc16Fallback(&unit, cases[i].utf8, n, &decoder) == (size_t) -2);
            assert(unit == 'X');
        }
        char16_t unit = 'X';
        assert(teavm_mbrtoc16Fallback(&unit, cases[i].utf8, length, &decoder) == (first == 0 ? 0 : length));
        assert(unit == first);
        if (second != 0) {
            assert(teavm_mbrtoc16Fallback(&unit, cases[i].utf8 + length, 0, &decoder) == (size_t) -3);
            assert(unit == second);
        }
    }
}

void checkUcharPendingSurrogate(void) {
    const char input[] = "\xF0\x9F\x98\x80" "A";
    TeaVM_Utf8State state = {0};
    char16_t unit;
    assert(teavm_mbrtoc16Fallback(&unit, input, 5, &state) == 4);
    assert(unit == 0xD83D);
    assert(teavm_mbrtoc16Fallback(&unit, input + 4, 1, &state) == (size_t) -3);
    assert(unit == 0xDE00);
    assert(teavm_mbrtoc16Fallback(&unit, input + 4, 1, &state) == 1);
    assert(unit == 'A');
}

void checkUcharInvalidUtf8(void) {
    const char* cases[] = {
        "\x80", "\xC0\x80", "\xC1\xBF", "\xF5\x80\x80\x80", "\xFF",
        "\xC2" "A", "\xDF\xC0", "\xE0\x9F", "\xED\xA0",
        "\xF0\x8F", "\xF4\x90", "\xE2\x82" "A", "\xF0\x90\x80" "A",
    };
    for (size_t i = 0; i < sizeof(cases) / sizeof(cases[0]); ++i) {
        TeaVM_Utf8State state = {0};
        char16_t unit = 'X';
        errno = 0;
        assert(teavm_mbrtoc16Fallback(&unit, cases[i], strlen(cases[i]), &state) == (size_t) -1);
        assert(errno == EILSEQ);
        assert(unit == 'X');
    }
}

void checkUcharInvalidUtf16(void) {
    const char16_t cases[][2] = {
        { 0, 0xDC00 },
        { 0xD800, 'A' },
        { 0xD800, 0xDBFF },
        { 0xD800, 0xE000 },
    };
    for (size_t i = 0; i < sizeof(cases) / sizeof(cases[0]); ++i) {
        TeaVM_Utf8State state = {0};
        char output[4] = { 'X', 'X', 'X', 'X' };
        if (cases[i][0] != 0) {
            assert(teavm_c16rtombFallback(output, cases[i][0], &state) == 0);
        }
        errno = 0;
        assert(teavm_c16rtombFallback(output, cases[i][1], &state) == (size_t) -1);
        assert(errno == EILSEQ);
        assert(memcmp(output, "XXXX", sizeof(output)) == 0);
        assert(teavm_c16rtombFallback(output, 'A', &state) == 1);
        assert(output[0] == 'A');
    }
}
