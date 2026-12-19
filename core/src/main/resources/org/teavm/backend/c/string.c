#include "string.h"
#include "stack.h"
#include <stdlib.h>
#include <string.h>
#include <stddef.h>
#include <limits.h>

#if TEAVM_INCREMENTAL
#define TEAVM_ALLOC_STACK(sz) TEAVM_ALLOC_STACK_DEF(sz, NULL)
#endif

int32_t teavm_hashCode(TeaVM_String* string) {
    uint32_t hashCode = INT32_C(0);
    int32_t length = string->characters->size;
    char16_t* chars = TEAVM_ARRAY_DATA(string->characters, char16_t);
    for (int32_t i = INT32_C(0); i < length; ++i) {
        hashCode = 31 * hashCode + (uint32_t) chars[i];
    }
    return (int32_t) hashCode;
}

int32_t teavm_equals(TeaVM_String* first, TeaVM_String* second) {
    if (first == second) {
        return 1;
    }

    if (first->characters->size != second->characters->size) {
        return 0;
    }

    char16_t* firstChars = TEAVM_ARRAY_DATA(first->characters, char16_t);
    char16_t* secondChars = TEAVM_ARRAY_DATA(second->characters, char16_t);
    int32_t length = first->characters->size;
    for (int32_t i = INT32_C(0); i < length; ++i) {
        if (firstChars[i] != secondChars[i]) {
            return 0;
        }
    }
    return 1;
}

#define TEAVM_REPLACEMENT_CHAR 0xFFFD

#if TEAVM_USE_UCHAR

static inline int32_t teavm_encodeChar(const char16_t* chars, int32_t count, int32_t* index, char* out) {
    char16_t c = chars[(*index)++];
    if ((c & TEAVM_SURROGATE_BIT_MASK) == TEAVM_LOW_SURROGATE_BITS) {
        *out = '?';
        return 1;
    }
    mbstate_t state = {0};
    size_t result;
    if ((c & TEAVM_SURROGATE_BIT_MASK) == TEAVM_HIGH_SURROGATE_BITS) {
        if (*index >= count || (chars[*index] & TEAVM_SURROGATE_BIT_MASK) != TEAVM_LOW_SURROGATE_BITS) {
            *out = '?';
            return 1;
        }
        result = c16rtomb(out, c, &state);
        if (result == 0) {
            result = c16rtomb(out, chars[(*index)++], &state);
        }
    } else {
        result = c16rtomb(out, c, &state);
    }
    if (result == (size_t) -1) {
        *out = '?';
        return 1;
    }
    return (int32_t) result;
}

static inline int32_t teavm_decodeChar(const char* bytes, size_t count, size_t* index, char16_t* out) {
    mbstate_t state = {0};
    const char* s = bytes + *index;
    size_t n = count - *index;
    size_t result = mbrtoc16(out, s, n, &state);
    if (result == (size_t) -2) {
        *index = count;
        *out = TEAVM_REPLACEMENT_CHAR;
        return 1;
    }
    if (result == (size_t) -1 || result == (size_t) -3) {
        (*index)++;
        *out = TEAVM_REPLACEMENT_CHAR;
        return 1;
    }
    if (result == 0) {
        result = 1;
    }
    *index += result;
    if ((*out & TEAVM_SURROGATE_BIT_MASK) == TEAVM_HIGH_SURROGATE_BITS
            && mbrtoc16(out + 1, s + result, n - result, &state) == (size_t) -3) {
        return 2;
    }
    return 1;
}

#else

static inline int32_t teavm_encodeChar(const char16_t* chars, int32_t count, int32_t* index, char* out) {
    uint32_t c = chars[(*index)++];
    if (c < 0x80) {
        out[0] = (char) c;
        return 1;
    }
    if (c < 0x800) {
        out[0] = (char) (0xC0 | (c >> 6));
        out[1] = (char) (0x80 | (c & 0x3F));
        return 2;
    }
    if ((c & TEAVM_SURROGATE_BIT_MASK) == TEAVM_HIGH_SURROGATE_BITS) {
        if (*index >= count || (chars[*index] & TEAVM_SURROGATE_BIT_MASK) != TEAVM_LOW_SURROGATE_BITS) {
            out[0] = '?';
            return 1;
        }
        c = (((c & TEAVM_SURROGATE_INV_BIT_MASK) << 10) | (chars[(*index)++] & TEAVM_SURROGATE_INV_BIT_MASK))
                + TEAVM_MIN_SUPPLEMENTARY_CODE_POINT;
        out[0] = (char) (0xF0 | (c >> 18));
        out[1] = (char) (0x80 | ((c >> 12) & 0x3F));
        out[2] = (char) (0x80 | ((c >> 6) & 0x3F));
        out[3] = (char) (0x80 | (c & 0x3F));
        return 4;
    }
    if ((c & TEAVM_SURROGATE_BIT_MASK) == TEAVM_LOW_SURROGATE_BITS) {
        out[0] = '?';
        return 1;
    }
    out[0] = (char) (0xE0 | (c >> 12));
    out[1] = (char) (0x80 | ((c >> 6) & 0x3F));
    out[2] = (char) (0x80 | (c & 0x3F));
    return 3;
}

static inline int32_t teavm_decodeChar(const char* bytes, size_t count, size_t* index, char16_t* out) {
    const unsigned char* s = (const unsigned char*) bytes + *index;
    size_t n = count - *index;
    uint32_t c = s[0];
    if (c < 0x80) {
        (*index)++;
        *out = (char16_t) c;
        return 1;
    }

    size_t length;
    uint32_t lower = 0x80;
    uint32_t upper = 0xBF;
    if (c >= 0xC2 && c <= 0xDF) {
        length = 2;
        c &= 0x1F;
    } else if (c >= 0xE0 && c <= 0xEF) {
        length = 3;
        if (c == 0xE0) {
            lower = 0xA0;
        } else if (c == 0xED) {
            upper = 0x9F;
        }
        c &= 0x0F;
    } else if (c >= 0xF0 && c <= 0xF4) {
        length = 4;
        if (c == 0xF0) {
            lower = 0x90;
        } else if (c == 0xF4) {
            upper = 0x8F;
        }
        c &= 0x07;
    } else {
        (*index)++;
        *out = TEAVM_REPLACEMENT_CHAR;
        return 1;
    }

    for (size_t i = 1; i < length; ++i) {
        if (i >= n || s[i] < lower || s[i] > upper) {
            *index += i;
            *out = TEAVM_REPLACEMENT_CHAR;
            return 1;
        }
        c = (c << 6) | (s[i] & 0x3F);
        lower = 0x80;
        upper = 0xBF;
    }
    *index += length;

    if (c >= TEAVM_MIN_SUPPLEMENTARY_CODE_POINT) {
        c -= TEAVM_MIN_SUPPLEMENTARY_CODE_POINT;
        out[0] = (char16_t) (TEAVM_HIGH_SURROGATE_BITS | (c >> 10));
        out[1] = (char16_t) (TEAVM_LOW_SURROGATE_BITS | (c & TEAVM_SURROGATE_INV_BIT_MASK));
        return 2;
    }
    *out = (char16_t) c;
    return 1;
}

#endif

static size_t teavm_mbSize(const char16_t* chars, int32_t count) {
    char buffer[MB_LEN_MAX];
    size_t size = 0;
    int32_t index = 0;
    while (index < count) {
        size += teavm_encodeChar(chars, count, &index, buffer);
    }
    return size;
}

static void teavm_encodeChars(const char16_t* chars, int32_t count, char* out) {
    int32_t index = 0;
    while (index < count) {
        out += teavm_encodeChar(chars, count, &index, out);
    }
    *out = '\0';
}

static int32_t teavm_c16Size(const char* bytes, size_t count) {
    char16_t buffer[2];
    int32_t size = 0;
    size_t index = 0;
    while (index < count) {
        size += teavm_decodeChar(bytes, count, &index, buffer);
    }
    return size;
}

static void teavm_decodeChars(const char* bytes, size_t count, char16_t* out) {
    size_t index = 0;
    while (index < count) {
        out += teavm_decodeChar(bytes, count, &index, out);
    }
}

char* teavm_stringToC(void* obj) {
    if (obj == NULL) {
        return NULL;
    }

    TeaVM_String* javaString = (TeaVM_String*) obj;
    TeaVM_Array* charArray = javaString->characters;
    char16_t* javaChars = TEAVM_ARRAY_DATA(charArray, char16_t);

    size_t sz = teavm_mbSize(javaChars, charArray->size);
    char* result = malloc(sz + 1);
    teavm_encodeChars(javaChars, charArray->size, result);
    return result;
}

char16_t* teavm_stringToC16(void* obj) {
    if (obj == NULL) {
        return NULL;
    }

    TeaVM_String* javaString = (TeaVM_String*) obj;
    TeaVM_Array* charArray = javaString->characters;
    char16_t* javaChars = TEAVM_ARRAY_DATA(charArray, char16_t);
    size_t sz = charArray->size;
    char16_t* result = malloc((sz + 1) * sizeof(char16_t));
    if (sz > 0) {
        memcpy(result, javaChars, sz * sizeof(char16_t));
    }
    result[sz] = 0;
    return result;
}

TeaVM_String* teavm_cToString(char* cstring) {
    if (cstring == NULL) {
        return NULL;
    }

    TEAVM_ALLOC_STACK(1);
    TEAVM_CALL_SITE(-1);
    TEAVM_GC_ROOT_RELEASE(0);

    size_t clen = strlen(cstring);
    int32_t size = teavm_c16Size(cstring, clen);
    TeaVM_Array* charArray = teavm_allocateCharArray(size);
    TEAVM_GC_ROOT(0, charArray);

    teavm_decodeChars(cstring, clen, TEAVM_ARRAY_DATA(charArray, char16_t));

    TeaVM_String* result = teavm_createString(charArray);
    TEAVM_RELEASE_STACK;
    return result;
}

TeaVM_String* teavm_c16ToString(char16_t* cstring) {
    if (cstring == NULL) {
        return NULL;
    }


    TEAVM_ALLOC_STACK(1);
    TEAVM_CALL_SITE(-1);
    TEAVM_GC_ROOT_RELEASE(0);

    int32_t size = 0;
    while (cstring[size] != 0) {
        ++size;
    }
    TeaVM_Array* charArray = teavm_allocateCharArray(size);
    TEAVM_GC_ROOT(0, charArray);
    char16_t* javaChars = TEAVM_ARRAY_DATA(charArray, char16_t);
    memcpy(javaChars, cstring, size * sizeof(char16_t));

    TeaVM_String* result = teavm_createString(charArray);
    TEAVM_RELEASE_STACK;
    return result;
}

char16_t* teavm_mbToChar16(char* cstring, int32_t* length) {
    size_t clen = strlen(cstring);
    int32_t size = teavm_c16Size(cstring, clen);
    char16_t* javaChars = malloc(sizeof(char16_t) * (size + 2));
    teavm_decodeChars(cstring, clen, javaChars);
    *length = size;
    return javaChars;
}

char* teavm_char16ToMb(char16_t* javaChars, int32_t length) {
    size_t sz = teavm_mbSize(javaChars, length);
    char* cchars = malloc(sz + 1);
    teavm_encodeChars(javaChars, length, cchars);
    return cchars;
}

void teavm_disposeStringList(TeaVM_StringList* list) {
    while (list != NULL) {
        TeaVM_StringList* next = list->next;
        if (list->data != NULL) {
            free(list->data);
        }
        free(list);
        list = next;
    }
}
TeaVM_StringList* teavm_appendString(TeaVM_StringList* list, char16_t* data, int32_t length) {
    TeaVM_StringList* entry = malloc(sizeof(TeaVM_StringList));
    if (entry == NULL) {
        teavm_disposeStringList(list);
        return NULL;
    }
    entry->data = data;
    entry->length = length;
    entry->next = list;
    return entry;
}
