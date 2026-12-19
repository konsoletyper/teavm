#pragma once
#include <stdint.h>
#include <math.h>
#include "definitions.h"
#include "chartypes.h"
#include "heapdump.h"
#include "memory.h"
#include "core_defs.h"
#include <stdlib.h>

#if TEAVM_MEMORY_TRACE
    #include "heaptrace.h"
    #include <stdlib.h>
#endif

typedef struct TeaVM_Object {
    int32_t header;
    int32_t hash;
} TeaVM_Object;

typedef struct TeaVM_Array {
    TeaVM_Object parent;
    int32_t size;
} TeaVM_Array;

struct TeaVM_Services;

typedef struct TeaVM_Class {
    TeaVM_Object* classObject;
    struct TeaVM_Class* next;
    int32_t size;
    int32_t flags;
    int32_t tag;
    int32_t modifiers;
    #if TEAVM_CLASS_NAME_USED
        TeaVM_Object** name;
    #endif
    #if TEAVM_CLASS_SIMPLE_NAME_USED
        TeaVM_Object** simpleName;
    #endif
    struct TeaVM_Class* itemType;
    struct TeaVM_Class* arrayType;
    #if TEAVM_CLASS_DECLARING_CLASS_USED
        struct TeaVM_Class* declaringClass;
    #endif
    #if TEAVM_CLASS_ENCLOSING_CLASS_USED
        struct TeaVM_Class* enclosingClass;
    #endif
    int32_t (*isSupertypeOf)(struct TeaVM_Class*,struct TeaVM_Class*);
    #if TEAVM_CLASS_INIT_USED
        void (*init)();
    #endif
    #if TEAVM_CLASS_INIT_NEW_INSTANCE_USED
        void (*initNewInstance)(void* instance);
    #endif
    struct TeaVM_Class* superclass;
    #if TEAVM_CLASS_SUPERINTERFACES_USED
        int32_t superinterfaceCount;
        struct TeaVM_Class** superinterfaces;
    #endif
    void* enumValues;
    void* layout;
    struct TeaVM_Services* services;
    #if TEAVM_CLASS_REFLECTION_USED
        void *reflection;
    #endif
    #if TEAVM_HEAP_DUMP
        TeaVM_FieldDescriptors* fieldDescriptors;
        TeaVM_StaticFieldDescriptors* staticFieldDescriptors;
    #endif
} TeaVM_Class;

inline static int32_t teavm_primitiveKind(TeaVM_Class* cls) {
    return (cls->flags >> 5) & 15;
}

inline static int32_t teavm_enumConstantCount(TeaVM_Class* cls) {
    void* values = cls->enumValues;
    if (values == NULL) {
        return 0;
    }
    return *(intptr_t*) values;
}
inline static void* teavm_enumConstant(TeaVM_Class* cls, int32_t index) {
    void* values = cls->enumValues;
    return **((void***) values + (index + 1));
}

#ifdef TEAVM_CLASS_INIT_NEW_INSTANCE_USED
    static inline int32_t teavm_initNewInstance(void* cls, void* obj) {
        TeaVM_Class* castClass = (TeaVM_Class*) cls;
        if (castClass->initNewInstance == NULL) {
            return 0;
        }
        castClass->initNewInstance(obj);
        return 1;
    }
#endif

typedef struct TeaVM_Service {
    TeaVM_Class* cls;
    void (*constructor)(void*);
} TeaVM_Service;

typedef struct TeaVM_Services {
    int32_t size;
    TeaVM_Service entries[1];
} TeaVM_Services;

typedef struct TeaVM_String {
    TeaVM_Object parent;
    TeaVM_Array* characters;
    int32_t hashCode;
} TeaVM_String;

extern char* teavm_beforeClasses;
extern TeaVM_Object* teavm_getClassObject(TeaVM_Class* cls);

extern void* teavm_throwClassCastException();
extern void teavm_throwNullPointerException();
extern void teavm_throwArrayIndexOutOfBoundsException();
extern void teavm_throwArithmeticException();

static inline int32_t teavm_isSupertypeOf(TeaVM_Class* superclass, TeaVM_Class* subclass) {
    return superclass->isSupertypeOf(superclass, subclass);
}

static inline void teavm_initializeClass(TeaVM_Class* cls, void (*initializer)()) {
    if ((cls->flags & 1) == 0) {
        initializer();
    }
}

#if TEAVM_CLASS_INIT_USED
    static inline void teavm_initializeClassDefault(TeaVM_Class* cls) {
        if (cls->init != NULL) {
            teavm_initializeClass(cls, cls->init);
        }
    }
#endif

#define TEAVM_PACK_CLASS(cls) ((int32_t) ((uintptr_t) ((char*) (cls) - teavm_beforeClasses) >> 3))
#define TEAVM_UNPACK_CLASS(cls) ((TeaVM_Class*) (teavm_beforeClasses + ((uint32_t) (cls) << 3)))
#define TEAVM_CLASS_OF(obj) (TEAVM_UNPACK_CLASS(((TeaVM_Object*) (obj))->header))
#define TEAVM_AS(ptr, type) ((type*) (ptr))

#if TEAVM_MEMORY_TRACE
    static inline void teavm_gc_assertAddress(void* address) {
        if ((unsigned int) (uintptr_t) address % sizeof(void*) != 0) {
            abort();
        }
    }

    static inline void* teavm_verify(void* address) {
        if (address >= teavm_gc_heapAddress
                && (char*) address < (char*) teavm_gc_heapAddress + teavm_gc_availableBytes) {
            teavm_gc_assertAddress(address);
            uint8_t* map = teavm_gc_heapMap + (((char*) address - (char*) teavm_gc_heapAddress) / sizeof(void*));
            if (*map != 1) {
                abort();
            }
        }

        return address;
    }

    #define TEAVM_VERIFY(ptr) teavm_verify(ptr)
#else
    #define TEAVM_VERIFY(ptr) ptr
#endif

#define TEAVM_VTABLE(obj, type) (TEAVM_AS(TEAVM_CLASS_OF(obj), type))
#define TEAVM_METHOD(obj, type, method) (TEAVM_VTABLE(obj, type)->method)
#define TEAVM_FIELD(ptr, type, name) (TEAVM_AS(ptr, type)->name)
#define TEAVM_ALIGN(addr, alignment) ((void*) (((uintptr_t) (addr) + ((alignment) - 1)) / (alignment) * (alignment)))
#define TEAVM_ARRAY_LENGTH(array) (((TeaVM_Array*) (array))->size)
#define TEAVM_ARRAY_DATA(array, type) ((type*) TEAVM_ALIGN((((TeaVM_Array*) (array)) + 1), sizeof(type)))
#define TEAVM_ARRAY_DATAN(array, type) (array != NULL ? TEAVM_ARRAY_DATA(array, type) : NULL)
#define TEAVM_ARRAY_AT(array, type, index) (((type*) TEAVM_ARRAY_DATA(array, type))[index])
#define TEAVM_ADDRESS_ADD(address, offset) ((char *) (address) + (offset))
#define TEAVM_STRUCTURE_ADD(structure, address, offset) (((structure*) (address)) + offset)

#define TEAVM_TO_BYTE(i) ((int32_t) (int8_t) (i))
#define TEAVM_TO_SHORT(i) ((int32_t) (int16_t) (i))
#define TEAVM_TO_CHAR(i) ((char16_t) (i))

// Java integer arithmetic wraps around, while signed overflow in C is undefined behaviour
#define TEAVM_ADD_I32(a, b) ((int32_t) ((uint32_t) (a) + (uint32_t) (b)))
#define TEAVM_SUB_I32(a, b) ((int32_t) ((uint32_t) (a) - (uint32_t) (b)))
#define TEAVM_MUL_I32(a, b) ((int32_t) ((uint32_t) (a) * (uint32_t) (b)))
#define TEAVM_NEG_I32(a) ((int32_t) (UINT32_C(0) - (uint32_t) (a)))
#define TEAVM_ADD_I64(a, b) ((int64_t) ((uint64_t) (a) + (uint64_t) (b)))
#define TEAVM_SUB_I64(a, b) ((int64_t) ((uint64_t) (a) - (uint64_t) (b)))
#define TEAVM_MUL_I64(a, b) ((int64_t) ((uint64_t) (a) * (uint64_t) (b)))
#define TEAVM_NEG_I64(a) ((int64_t) (UINT64_C(0) - (uint64_t) (a)))

#define TEAVM_PACK_MONITOR(ref) (((int32_t) ((uintptr_t) (ref) - (uintptr_t) teavm_gc_heapAddress) / sizeof(int)) \
    | 0x80000000)
#define TEAVM_UNPACK_MONITOR(ref) ((ref & 0x80000000) != 0 \
    ? (void*) (((uintptr_t) ((ref & 0x7FFFFFFF) * sizeof(int)) + (uintptr_t) teavm_gc_heapAddress)) \
    : NULL)

static inline int32_t teavm_compare_i32(int32_t a, int32_t b) {
    return a > b ? INT32_C(1) : a < b ? INT32_C(-1) : INT32_C(0);
}
static inline int32_t teavm_compare_u32(int32_t a, int32_t b) {
    return (uint32_t) a > (uint32_t) b ? INT32_C(1) : (uint32_t) a < (uint32_t) b ? INT32_C(-1) : INT32_C(0);
}
static inline int32_t teavm_compare_i64(int64_t a, int64_t b) {
    return a > b ? INT32_C(1) : a < b ? INT32_C(-1) : INT32_C(0);
}
static inline int32_t teavm_compare_u64(int64_t a, int64_t b) {
    return (uint64_t) a > (uint64_t) b ? INT32_C(1) : (uint64_t) a < (uint64_t) b ? INT32_C(-1) : INT32_C(0);
}
static inline int32_t teavm_compare_float(float a, float b) {
    return a == b ? INT32_C(0) : a < b ? INT32_C(-1) : INT32_C(1);
}
static inline int32_t teavm_compare_float_less(float a, float b) {
return a == b ? INT32_C(0) : a > b ? INT32_C(1) : INT32_C(-1);
}
static inline int32_t teavm_compare_double(double a, double b) {
    return a == b ? INT32_C(0) : a < b ? INT32_C(-1) : INT32_C(1);
}
static inline int32_t teavm_compare_double_less(double a, double b) {
    return a == b ? INT32_C(0) : a > b ? INT32_C(1) : INT32_C(-1);
}

static inline int32_t teavm_saturateToInt(double v) {
    return v != v ? INT32_C(0) : v > 0 ? INT32_MAX : INT32_MIN;
}
static inline int64_t teavm_saturateToLong(double v) {
    return v != v ? INT64_C(0) : v > 0 ? INT64_MAX : INT64_MIN;
}
static inline int32_t teavm_doubleToInt(double v) {
    return fabs(v) < 2147483648.0 ? (int32_t) v : teavm_saturateToInt(v);
}
static inline int32_t teavm_floatToInt(float v) {
    return fabsf(v) < 2147483648.0f ? (int32_t) v : teavm_saturateToInt(v);
}
static inline int64_t teavm_doubleToLong(double v) {
    return fabs(v) < 9223372036854775808.0 ? (int64_t) v : teavm_saturateToLong(v);
}
static inline int64_t teavm_floatToLong(float v) {
    return fabsf(v) < 9223372036854775808.0f ? (int64_t) v : teavm_saturateToLong(v);
}

static inline int32_t teavm_instanceof(void* obj, void* cls, int32_t (*fn)(TeaVM_Class*,TeaVM_Class*)) {
    return obj != NULL && fn((TeaVM_Class*) cls, TEAVM_CLASS_OF(obj));
}
static inline void* teavm_checkcast(void* obj, void* cls, int32_t (*fn)(TeaVM_Class*,TeaVM_Class*)) {
    return obj == NULL || fn((TeaVM_Class*) cls, TEAVM_CLASS_OF(obj)) ? obj : teavm_throwClassCastException();
}

extern double teavm_rand();

extern void teavm_beforeInit();
extern void teavm_afterInitClasses();

extern void teavm_rewindCurrentClass();
extern int32_t teavm_hasNextClass();
extern void* teavm_nextClass();


static inline int64_t teavm_reinterpretDoubleToLong(double v) {
    union { int64_t longValue; double doubleValue; } conv;
    conv.doubleValue = v;
    return conv.longValue;
}
static inline double teavm_reinterpretLongToDouble(int64_t v) {
    union { int64_t longValue; double doubleValue; } conv;
    conv.longValue = v;
    return conv.doubleValue;
}
static inline int32_t teavm_reinterpretFloatToInt(float v) {
    union { int32_t intValue; float floatValue; } conv;
    conv.floatValue = v;
    return conv.intValue;
}
static inline float teavm_reinterpretIntToFloat(int32_t v) {
    union { int32_t intValue; float floatValue; } conv;
    conv.intValue = v;
    return conv.floatValue;
}

extern void teavm_outOfMemory();

extern TeaVM_Array* teavm_parseArguments(int, char**);

static inline TeaVM_Object* teavm_dereferenceNullable(TeaVM_Object** o) {
    return o != NULL ? *o : NULL;
}


extern TeaVM_Class* teavm_classReferences[];
extern TeaVM_Class* teavm_firstClass;
extern TeaVM_Class* teavm_classClass;
extern TeaVM_Class* teavm_objectClass;
extern TeaVM_Class* teavm_stringClass;
extern TeaVM_Class* teavm_charArrayClass;
extern int32_t teavm_classReferencesCount;
extern void teavm_initClasses();


inline static void teavm_gc_writeBarrier(void* object) {
    intptr_t offset = (intptr_t) ((char*) object - (char*) teavm_gc_heapAddress) / teavm_gc_regionSize;
    ((char*) teavm_gc_cardTable)[offset] = 0;
}

// For objects that may reside outside of the heap (e.g. string literals). Such objects don't need a barrier,
// since GC traverses them explicitly.
inline static void teavm_gc_writeBarrierChecked(void* object) {
    if ((char*) object >= (char*) teavm_gc_heapAddress
            && (char*) object < (char*) teavm_gc_heapAddress + teavm_gc_availableBytes) {
        teavm_gc_writeBarrier(object);
    }
}

extern void* teavm_fillArray(void* array, ...);
extern void* teavm_fillBooleanArray(void* array, ...);
extern void* teavm_fillByteArray(void* array, ...);
extern void* teavm_fillShortArray(void* array, ...);
extern void* teavm_fillCharArray(void* array, ...);
extern void* teavm_fillIntArray(void* array, ...);
extern void* teavm_fillLongArray(void* array, ...);
extern void* teavm_fillFloatArray(void* array, ...);
extern void* teavm_fillDoubleArray(void* array, ...);


#define TEAVM_PRIMITIVE_NONE    0
#define TEAVM_PRIMITIVE_BOOLEAN 1
#define TEAVM_PRIMITIVE_BYTE    2
#define TEAVM_PRIMITIVE_SHORT   3
#define TEAVM_PRIMITIVE_CHAR    4
#define TEAVM_PRIMITIVE_INT     5
#define TEAVM_PRIMITIVE_LONG    6
#define TEAVM_PRIMITIVE_FLOAT   7
#define TEAVM_PRIMITIVE_DOUBLE  8

#define TEAVM_MODIFIER_PRIVATE (1 << 1)
#define TEAVM_MODIFIER_STATIC  (1 << 3)