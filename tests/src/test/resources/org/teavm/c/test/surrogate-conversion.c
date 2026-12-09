#include "surrogate-conversion.h"
#include "../string.h"
#include <locale.h>
#include <string.h>

int32_t useUtf8Locale(void) {
    return setlocale(LC_CTYPE, "C.UTF-8") != NULL
            || setlocale(LC_CTYPE, ".UTF-8") != NULL
            || setlocale(LC_CTYPE, "en_US.UTF-8") != NULL;
}

int32_t checkSurrogateEncoding(void) {
    char16_t input[] = { 0xD83D, 0xDE00 };
    char* output = teavm_char16ToMb(input, 2);
    int32_t matches = strcmp(output, "\xF0\x9F\x98\x80") == 0;
    free(output);
    return !matches;
}

int32_t checkInvalidSurrogateEncoding(void) {
    char16_t inputs[][4] = {
        { 'A', 0xD83D }, // Trailing high surrogate.
        { 'A', 0xD83D, 'B' }, // High surrogate followed by a BMP character.
        { 'A', 0xDE00, 'B' }, // Low surrogate without a high surrogate.
    };
    int32_t lengths[] = { 2, 3, 3 };
    for (size_t i = 0; i < sizeof(inputs) / sizeof(inputs[0]); ++i) {
        char* output = teavm_char16ToMb(inputs[i], lengths[i]);
        int32_t matches = strcmp(output, "A") == 0;
        free(output);
        if (!matches) {
            return (int32_t) i + 1;
        }
    }
    return 0;
}

int32_t checkSurrogateDecoding(void) {
    char input[] = "\xF0\x9F\x98\x80";
    int32_t length;
    char16_t* output = teavm_mbToChar16(input, &length);
    int32_t matches = length == 2 && output[0] == 0xD83D && output[1] == 0xDE00;
    free(output);
    return !matches;
}

static int32_t decodesOnlyPrefix(char* input) {
    int32_t length;
    char16_t* output = teavm_mbToChar16(input, &length);
    int32_t matches = length == 1 && output[0] == 'A';
    free(output);
    return matches;
}

int32_t checkTruncatedSurrogateDecoding(void) {
    char input[] = "A\xF0\x9F\x98";
    for (int32_t length = 3; length > 0; --length) {
        input[length + 1] = '\0';
        if (!decodesOnlyPrefix(input)) {
            return length;
        }
    }
    return 0;
}

int32_t checkInvalidSurrogateDecoding(void) {
    char inputs[][7] = {
        "A\xED\xA0\xBD" "B", // Direct encoding of a high surrogate.
        "A\xED\xB8\x80" "B", // Direct encoding of a low surrogate.
        "A\xF0\x9F\x98" "B", // Invalid final continuation byte.
        "A\xF0\x8F\xBF\xBF" "B", // Overlong encoding.
    };
    for (size_t i = 0; i < sizeof(inputs) / sizeof(inputs[0]); ++i) {
        if (!decodesOnlyPrefix(inputs[i])) {
            return (int32_t) i + 1;
        }
    }
    return 0;
}
