#include "runtime.h"
#include "time.h"
#include "fiber.h"
#include "edt.h"
#include "string.h"
#include "definitions.h"
#include "core_gen.h"
#include <string.h>
#include <stdint.h>
#include <stdlib.h>
#include <time.h>
#include <math.h>
#include <stdarg.h>

#if TEAVM_INCREMENTAL
    #include "virtcall.h"
    #define TEAVM_ALLOC_STACK(sz) TEAVM_ALLOC_STACK_DEF(sz, NULL)
#endif

#if TEAVM_UNIX
    #include <locale.h>
#endif

#if TEAVM_WINDOWS
    #include <Windows.h>
#endif

char *teavm_beforeClasses;
int32_t teavm_initClassBootstrapped;

double teavm_rand() {
    return rand() / ((double) RAND_MAX + 1);
}

void teavm_beforeInit() {
    srand((unsigned int) time(NULL));

    #if TEAVM_UNIX
        setlocale (LC_ALL, "");
    #endif

    teavm_edt_init();
    teavm_initTime();
}

TeaVM_Array* teavm_parseArguments(int argc, char** argv) {
    // Converting an argument may collect garbage, so the array is a GC root while it is filled
    TEAVM_ALLOC_STACK(1);
    TEAVM_CALL_SITE(-1);
    TeaVM_Array* array = teavm_allocateStringArray(argc > 0 ? argc - 1 : 0);
    TEAVM_GC_ROOT(0, array);
    for (int i = 1; i < argc; ++i) {
        TeaVM_String* arg = teavm_cToString(argv[i]);
        teavm_gc_writeBarrier(array);
        TEAVM_ARRAY_DATA(array, TeaVM_String*)[i - 1] = arg;
    }
    TEAVM_RELEASE_STACK;
    return array;
}

void teavm_afterInitClasses() {
    teavm_initStaticGcRoots();
    #if TEAVM_INCREMENTAL
        teavm_vc_done();
    #endif
}

TeaVM_Class* teavm_firstClass = NULL;
static TeaVM_Class* teavm_firstObjectClass = NULL;
static TeaVM_Class* teavm_selectedClass = NULL;
TeaVM_Class* teavm_classClass;
TeaVM_Class* teavm_objectClass;
TeaVM_Class* teavm_stringClass;
TeaVM_Class* teavm_charArrayClass;

void teavm_initClasses() {
    teavm_beforeClasses = (char*) teavm_classReferences[0];
    for (int i = 1; i < teavm_classReferencesCount; ++i) {
        char* c = (char*) teavm_classReferences[i];
        if (c < teavm_beforeClasses) teavm_beforeClasses = c;
    }
    teavm_beforeClasses -= 4096;
    for (int i = 0; i < teavm_classReferencesCount; ++i) {
        TeaVM_Class* cls = teavm_classReferences[i];
        cls->next = teavm_firstClass;
        teavm_firstClass = cls;
    }
    teavm_firstObjectClass = teavm_firstClass;
}

TeaVM_Object* teavm_getClassObject(TeaVM_Class* cls) {
    TeaVM_Object* result = cls->classObject;
    if (result == NULL) {
        result = TEAVM_CREATE_CLASS_OBJECT(cls);
        cls->classObject = result;
    }
    return result;
}

void teavm_rewindCurrentClass() {
    teavm_selectedClass = teavm_firstObjectClass;
}
int32_t teavm_hasNextClass() {
    return teavm_selectedClass != NULL;
}
void* teavm_nextClass() {
    void* result = teavm_selectedClass;
    teavm_selectedClass = teavm_selectedClass->next;
    return result;
}

#define TEAVM_FILL_ARRAY_F(name, type, arrayType) \
    void* name(void* array, ...) { \
        type* data = TEAVM_ARRAY_DATA(array, type); \
        int32_t size = TEAVM_ARRAY_LENGTH(array); \
        va_list args; \
        va_start(args, array); \
        for (int32_t i = 0; i < size; ++i) { \
            *data++ = (type) va_arg(args, arrayType); \
        } \
        va_end(args); \
        return array; \
    }

TEAVM_FILL_ARRAY_F(teavm_fillArray, void*, void*)
TEAVM_FILL_ARRAY_F(teavm_fillBooleanArray, int8_t, int)
TEAVM_FILL_ARRAY_F(teavm_fillByteArray, int8_t, int)
TEAVM_FILL_ARRAY_F(teavm_fillShortArray, int16_t, int)
TEAVM_FILL_ARRAY_F(teavm_fillCharArray, char16_t, int)
TEAVM_FILL_ARRAY_F(teavm_fillIntArray, int32_t, int)
TEAVM_FILL_ARRAY_F(teavm_fillLongArray, int64_t, int64_t)
TEAVM_FILL_ARRAY_F(teavm_fillFloatArray, float, double)
TEAVM_FILL_ARRAY_F(teavm_fillDoubleArray, double, double)

