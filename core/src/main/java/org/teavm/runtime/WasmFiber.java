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
package org.teavm.runtime;

import org.teavm.interop.AsyncCallback;
import org.teavm.interop.Import;
import org.teavm.interop.StaticInit;

@StaticInit
public final class WasmFiber {
    public static final String CALL_EXPORT_NAME = "teavm.fiber.call";

    private static int nonDaemonFibers = 1;
    private static FiberInfo currentlyRunningFiber;

    private WasmFiber() {
    }

    public static void increaseUserFiberCount() {
        nonDaemonFibers++;
    }

    public static Object currentObj() {
        return currentlyRunningFiber;
    }

    public static Object currentThread() {
        var fiber = currentlyRunningFiber;
        return fiber != null ? fiber.thread : null;
    }

    public static void pinThread(Object thread) {
        currentlyRunningFiber.thread = thread;
    }

    static void startFiber(Fiber.FiberRunner runner, boolean daemon) {
        var fiber = new FiberInfo();
        fiber.daemon = daemon;
        EventQueue.offer(() -> {
            currentlyRunningFiber = fiber;
            try {
                runner.run();
            } finally {
                currentlyRunningFiber = null;
                if (!daemon && --nonDaemonFibers == 0) {
                    EventQueue.stop();
                }
            }
        });
    }

    static Object suspend(Fiber.AsyncCall call) throws Throwable {
        var fiberInfo = currentlyRunningFiber;
        if (fiberInfo == null) {
            // Calling from JS code (i.e. callback). Without this check, JS would throw SuspendError,
            // which is not catchable by Java code.
            throw new IllegalStateException("Suspension point reached from non-threading context "
                    + "(perhaps, from native JS method). See https://teavm.org/docs/runtime/coroutines.html "
                    + "('Interaction with JavaScript' section)");
        }
        var wrapper = new AsyncCallWrapper(call);
        currentlyRunningFiber = null;
        jspiSuspend(wrapper);
        currentlyRunningFiber = fiberInfo;
        if (wrapper.error != null) {
            throw wrapper.error;
        }
        return wrapper.value;
    }

    /**
     * Imported function, which is supposed to synchronously call {@link #jspiCall(AsyncCallWrapper)}, then
     * suspend current stack until {@link #jspiResume(AsyncCallWrapper)} gets called with the same instance.
     */
    @Import(module = "teavm", name = "suspend")
    private static native void jspiSuspend(AsyncCallWrapper instance);

    // Exported under the CALL_EXPORT_NAME name
    @SuppressWarnings("unused")
    private static void jspiCall(AsyncCallWrapper instance) {
        instance.call.run(new AsyncCallback<>() {
            @Override
            public void complete(Object result) {
                if (instance.completed) {
                    return;
                }
                instance.completed = true;
                instance.value = result;
                jspiResume(instance);
            }

            @Override
            public void error(Throwable e) {
                if (instance.completed) {
                    return;
                }
                instance.completed = true;
                instance.error = e;
                jspiResume(instance);
            }
        });
    }

    @Import(module = "teavm", name = "resume")
    private static native void jspiResume(AsyncCallWrapper instance);

    static final class AsyncCallWrapper {
        final Fiber.AsyncCall call;
        boolean completed;
        Object value;
        Throwable error;

        AsyncCallWrapper(Fiber.AsyncCall call) {
            this.call = call;
        }
    }

    static final class FiberInfo {
        Object thread;
        boolean daemon;
    }
}
