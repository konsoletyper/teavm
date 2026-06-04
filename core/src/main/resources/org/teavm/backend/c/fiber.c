#include "fiber.h"
#include "definitions.h"
#include "stack.h"
#include "log.h"
#include <stddef.h>
#include <string.h>
#include <setjmp.h>
#if TEAVM_WINDOWS
    #include <malloc.h>
#else
    #include <alloca.h>
#endif
#include <stdlib.h>
#include <stdbool.h>

// Saving and restoring execution context of a fiber.
//
// TEAVM_FIBER_SAVE_CONTEXT must be a macro, not a function: it records state of the function it is
// expanded in, and the fiber is later resumed right after it. It evaluates to 0 when the context was just
// saved and to non-zero when execution returned to it via teavm_fiber_restoreContext. Use it only as the
// entire controlling expression of `if` or as an expression statement (same restrictions as setjmp).
//
// On Windows x64/ARM64, longjmp performs SEH unwinding (RtlUnwindEx) which walks frames between the current
// one and the target one. This walk fails after the stack was overwritten by a snapshot of another fiber,
// so we use RtlCaptureContext/RtlRestoreContext, which only save and restore registers.
// RtlCaptureContext has no "returned again" indicator, so we keep a flag outside the stack.
#if TEAVM_WINDOWS && (defined(_M_X64) || defined(_M_ARM64) || defined(__x86_64__) || defined(__aarch64__))
    #define TEAVM_FIBER_WIN_CONTEXT 1
#else
    #define TEAVM_FIBER_WIN_CONTEXT 0
#endif

#if TEAVM_FIBER_WIN_CONTEXT
    #include <Windows.h>

    typedef struct TeaVM_FiberContext {
        CONTEXT context;
        volatile int32_t resumed;
    } TeaVM_FiberContext;

    #define TEAVM_FIBER_SAVE_CONTEXT(ctx) \
        ((ctx)->resumed = 0, RtlCaptureContext(&(ctx)->context), (ctx)->resumed)

    static void teavm_fiber_restoreContext(TeaVM_FiberContext* ctx) {
        ctx->resumed = 1;
        RtlRestoreContext(&ctx->context, NULL);
    }
#else
    typedef struct TeaVM_FiberContext {
        jmp_buf buffer;
    } TeaVM_FiberContext;

    #define TEAVM_FIBER_SAVE_CONTEXT(ctx) setjmp((ctx)->buffer)

    static void teavm_fiber_restoreContext(TeaVM_FiberContext* ctx) {
        longjmp(ctx->buffer, 1);
    }
#endif

#define TEAVM_FIBER_STATUS_NEW 0
#define TEAVM_FIBER_STATUS_SCHEDULED 1

typedef struct TeaVM_FiberImpl {
    int32_t status;
    struct TeaVM_FiberImpl* previous;
    struct TeaVM_FiberImpl* next;
    union {
        void (*newAction)();
        struct {
            char* stackSnapshot;
            int32_t stackSize;
            int32_t relativeShadowStackTop;
            TeaVM_StackFrame* shadowStackTop;
            TeaVM_FiberContext context;
        } suspended;
    } data;
} TeaVM_FiberImpl;

static TeaVM_FiberImpl* teavm_fiber_first = NULL;
static TeaVM_FiberImpl* teavm_fiber_last = NULL;
static TeaVM_FiberImpl* teavm_fiber_currentImpl = NULL;
static void* teavm_fiber_stackStart = NULL;
static TeaVM_FiberContext teavm_fiber_hostContext;
static bool teavm_fiber_stackDirDetected = false;
static bool teavm_fiber_stackDirTopToBottom;
static char* teavm_fiber_resumingStackStart;

static void teavm_fiber_detectStackDir() {
    if (teavm_fiber_stackDirDetected) {
        return;
    }
    teavm_fiber_stackDirDetected = true;
    volatile void* dummy = &teavm_fiber_currentImpl;
    teavm_fiber_stackDirTopToBottom = ((char*) &dummy) - ((char*) teavm_fiber_stackStart) < 0;
}

// Receives the guard allocated by teavm_fiber_resume, so that the whole frame of this function
// (as well as frames of memcpy/free/context restoring functions) lies beyond the stack region being restored.
// Publishing the guard through a volatile variable prevents compiler from eliminating the allocation
// and from turning the call into a tail call.
static char* volatile teavm_fiber_guardSink;

TEAVM_NOINLINE
static void teavm_fiber_restore(char* guard) {
    teavm_fiber_guardSink = guard;
    teavm_fiber_resumingStackStart = teavm_fiber_stackStart;
    if (teavm_fiber_stackDirTopToBottom) {
        teavm_fiber_resumingStackStart -= teavm_fiber_currentImpl->data.suspended.stackSize;
    }
    teavm_stackTop = teavm_fiber_currentImpl->data.suspended.shadowStackTop;
    memcpy(teavm_fiber_resumingStackStart, teavm_fiber_currentImpl->data.suspended.stackSnapshot,
            teavm_fiber_currentImpl->data.suspended.stackSize);
    free(teavm_fiber_currentImpl->data.suspended.stackSnapshot);
    teavm_fiber_currentImpl->data.suspended.stackSnapshot = NULL;
    teavm_fiber_restoreContext(&teavm_fiber_currentImpl->data.suspended.context);
}

TEAVM_NOINLINE
static void teavm_fiber_resume() {
    volatile void* dummy = &teavm_fiber_currentImpl;
    int32_t currentDepth = (int32_t) (((char*) &dummy) - ((char*) teavm_fiber_stackStart));
    if (currentDepth < 0) {
        currentDepth = -currentDepth;
    }
    int32_t guardSize = teavm_fiber_currentImpl->data.suspended.stackSize - currentDepth;
    if (guardSize < 0) {
        guardSize = 0;
    }
    guardSize += 4096;
    teavm_fiber_detectStackDir();
    teavm_fiber_restore(alloca(guardSize));
}

TEAVM_NOINLINE
static bool teavm_fiber_suspend() {
    volatile void* dummy = &teavm_fiber_currentImpl;
    teavm_fiber_detectStackDir();
    teavm_fiber_currentImpl->data.suspended.shadowStackTop = teavm_stackTop;
    teavm_fiber_currentImpl->data.suspended.relativeShadowStackTop = teavm_stackTop == NULL
            ? -1
            : (int32_t) (((char*) teavm_stackTop) - (teavm_fiber_stackDirTopToBottom
                    ? (char*) &dummy
                    : (char*) teavm_fiber_stackStart));
    teavm_fiber_currentImpl->data.suspended.stackSize = teavm_fiber_stackDirTopToBottom
            ? (int32_t) (((char*) teavm_fiber_stackStart) - ((char*) &dummy))
            : (int32_t) (((char*) &dummy) - ((char*) teavm_fiber_stackStart));
    teavm_fiber_currentImpl->data.suspended.stackSnapshot = malloc(teavm_fiber_currentImpl->data.suspended.stackSize);
    memcpy(teavm_fiber_currentImpl->data.suspended.stackSnapshot,
            teavm_fiber_stackDirTopToBottom ? &dummy : teavm_fiber_stackStart,
            teavm_fiber_currentImpl->data.suspended.stackSize);
    if (TEAVM_FIBER_SAVE_CONTEXT(&teavm_fiber_currentImpl->data.suspended.context)) {
        return false;
    }
    return true;
}

static void teavm_fiber_host() {
    volatile void* dummy = &teavm_fiber_currentImpl;
    teavm_fiber_stackStart = &dummy;
    TeaVM_StackFrame* stackTopBackup = teavm_stackTop;
    TEAVM_FIBER_SAVE_CONTEXT(&teavm_fiber_hostContext);
    if (teavm_fiber_currentImpl != NULL) {
        if (teavm_fiber_currentImpl->status != TEAVM_FIBER_STATUS_NEW) {
            teavm_printWString(L"[TEAVM] Assertion error: host always expects NEW fibers\n");
            abort();
        }
        void (*action)() = teavm_fiber_currentImpl->data.newAction;
        teavm_fiber_currentImpl->status = TEAVM_FIBER_STATUS_SCHEDULED;
        teavm_fiber_currentImpl->data.newAction = NULL;
        teavm_stackTop = NULL;
        action();
    }
    teavm_stackTop = stackTopBackup;
}

static void teavm_fiber_bootstrap(TeaVM_FiberImpl* fiber) {
    if (fiber->status != TEAVM_FIBER_STATUS_NEW) {
        teavm_printWString(L"[TEAVM] Assertion error: first running fiber must be in NEW state\n");
        abort();
    }
    teavm_fiber_currentImpl = fiber;
    teavm_fiber_host();
}

TeaVM_Fiber teavm_fiber_current() {
    return teavm_fiber_currentImpl;
}

TeaVM_Fiber teavm_fiber_create(void (*action)()) {
    TeaVM_FiberImpl* fiber = malloc(sizeof(TeaVM_FiberImpl));
    fiber->status = TEAVM_FIBER_STATUS_NEW;
    fiber->data.newAction = action;
    fiber->next = NULL;
    if (teavm_fiber_last != NULL) {
        teavm_fiber_last->next = fiber;
        fiber->previous = teavm_fiber_last;
    } else {
        teavm_fiber_first = fiber;
        fiber->previous = NULL;
    }
    teavm_fiber_last = fiber;
    return fiber;
}

void teavm_fiber_destroy(TeaVM_Fiber fiber) {
    TeaVM_FiberImpl* fiberImpl = (TeaVM_FiberImpl*) fiber;
    if (fiberImpl == teavm_fiber_currentImpl) {
        teavm_printWString(L"[TEAVM] Assertion error: can't destroy currently running fiber\n");
        abort();
    }
    if (fiberImpl->previous != NULL) {
        fiberImpl->previous->next = fiberImpl->next;
    } else {
        teavm_fiber_first = fiberImpl->next;
    }
    if (fiberImpl->next != NULL) {
        fiberImpl->next->previous = fiberImpl->previous;
    } else {
        teavm_fiber_last = fiberImpl->previous;
    }
    if (fiberImpl->status == TEAVM_FIBER_STATUS_SCHEDULED && fiberImpl->data.suspended.stackSnapshot != NULL) {
        free(fiberImpl->data.suspended.stackSnapshot);
    }
    free(fiberImpl);
}

void teavm_fiber_switch(TeaVM_Fiber fiber) {
    TeaVM_FiberImpl* fiberImpl = (TeaVM_FiberImpl*) fiber;
    if (teavm_fiber_currentImpl == NULL) {
        teavm_fiber_bootstrap(fiberImpl);
    } else if (fiberImpl != teavm_fiber_currentImpl) {
        if (teavm_fiber_suspend()) {
            teavm_fiber_currentImpl = fiberImpl;
            if (teavm_fiber_currentImpl->status == TEAVM_FIBER_STATUS_NEW) {
                teavm_fiber_restoreContext(&teavm_fiber_hostContext);
            } else {
                teavm_fiber_resume();
            }
        }
    } else {
        teavm_printWString(L"[TEAVM] Assertion error: can't switch to already running fiber\n");
        abort();
    }
}

static TeaVM_FiberImpl* teavm_fiber_currentIterImpl = NULL;

void teavm_fiber_rewindIter() {
    teavm_fiber_currentIterImpl = teavm_fiber_first;
}

TeaVM_Fiber teavm_fiber_currentIter() {
    return teavm_fiber_currentIterImpl;
}

void teavm_fiber_nextIter() {
    teavm_fiber_currentIterImpl = teavm_fiber_currentIterImpl->next;
}

void* teavm_fiber_suspendedStack(TeaVM_Fiber fiber) {
    TeaVM_FiberImpl* fiberImpl = (TeaVM_FiberImpl*) fiber;
    if (fiberImpl->status != TEAVM_FIBER_STATUS_SCHEDULED) {
        return NULL;
    }
    teavm_fiber_detectStackDir();
    char* result = fiberImpl->data.suspended.stackSnapshot;
    if (result == NULL || fiberImpl->data.suspended.relativeShadowStackTop < 0) {
        return NULL;
    }
    result +=fiberImpl->data.suspended.relativeShadowStackTop;
    return result;
}