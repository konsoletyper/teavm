/*
 *  Copyright 2018 Alexey Andreev.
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

import java.util.Arrays;
import org.teavm.classlib.PlatformDetector;
import org.teavm.interop.AsyncCallback;
import org.teavm.interop.StaticInit;
import org.teavm.interop.Unmanaged;

@StaticInit
public final class Fiber {
    public static final int STATE_RUNNING = 0;
    public static final int STATE_SUSPENDING = 1;
    public static final int STATE_RESUMING = 2;
    public static int userThreadCount = 1;

    private int[] intValues;
    private int intTop;
    private long[] longValues;
    private int longTop;
    private float[] floatValues;
    private int floatTop;
    private double[] doubleValues;
    private int doubleTop;
    private Object[] objectValues;
    private int objectTop;
    private int state;
    private FiberRunner runner;
    private Object result;
    private Throwable exception;
    private boolean isPendingResume;
    private boolean daemon;

    static Fiber current;
    private static PendingCall lastPendingCall;

    public Object threadObject;

    private Fiber(FiberRunner runner, boolean daemon) {
        this.runner = runner;
        this.daemon = daemon;
    }

    public void push(int value) {
        if (intValues == null) {
            intValues = new int[4];
        } else if (intTop + 1 == intValues.length) {
            var savedCurrent = current;
            current = null;
            intValues = Arrays.copyOf(intValues, intValues.length * 3 / 2);
            current = savedCurrent;
        }
        intValues[intTop++] = value;
    }

    public void push(long value) {
        if (longValues == null) {
            longValues = new long[4];
        } else if (longTop + 1 == longValues.length) {
            var savedCurrent = current;
            current = null;
            longValues = Arrays.copyOf(longValues, longValues.length * 3 / 2);
            current = savedCurrent;
        }
        longValues[longTop++] = value;
    }

    public void push(float value) {
        if (floatValues == null) {
            floatValues = new float[4];
        } else if (floatTop + 1 == floatValues.length) {
            var savedCurrent = current;
            current = null;
            floatValues = Arrays.copyOf(floatValues, floatValues.length * 3 / 2);
            current = savedCurrent;
        }
        floatValues[floatTop++] = value;
    }

    public void push(double value) {
        if (doubleValues == null) {
            doubleValues = new double[4];
        } else if (doubleTop + 1 == doubleValues.length) {
            var savedCurrent = current;
            current = null;
            doubleValues = Arrays.copyOf(doubleValues, doubleValues.length * 3 / 2);
            current = savedCurrent;
        }
        doubleValues[doubleTop++] = value;
    }

    public void push(Object value) {
        if (objectValues == null) {
            objectValues = new Object[4];
        } else if (objectTop + 1 == objectValues.length) {
            var savedCurrent = current;
            current = null;
            objectValues = Arrays.copyOf(objectValues, objectValues.length * 3 / 2);
            current = savedCurrent;
        }
        objectValues[objectTop++] = value;
    }

    public static void reversePush(int value, Fiber fiber) {
        fiber.push(value);
    }

    public static void reversePush(long value, Fiber fiber) {
        fiber.push(value);
    }

    public static void reversePush(float value, Fiber fiber) {
        fiber.push(value);
    }

    public static void reversePush(double value, Fiber fiber) {
        fiber.push(value);
    }

    public static void reversePush(Object value, Fiber fiber) {
        fiber.push(value);
    }

    public static void reversePush(PlatformObject value, Fiber fiber) {
        fiber.push(new PlatformObjectWrapper(value));
    }

    public static void reversePush(PlatformFunction value, Fiber fiber) {
        fiber.push(new PlatformFunctionWrapper(value));
    }

    public static void reversePush(PlatformException value, Fiber fiber) {
        fiber.push(new PlatformExceptionWrapper(value));
    }

    @Unmanaged
    public int popInt() {
        return intValues[--intTop];
    }

    @Unmanaged
    public long popLong() {
        return longValues[--longTop];
    }

    @Unmanaged
    public float popFloat() {
        return floatValues[--floatTop];
    }

    @Unmanaged
    public double popDouble() {
        return doubleValues[--doubleTop];
    }

    @Unmanaged
    public Object popObject() {
        Object result = objectValues[--objectTop];
        objectValues[objectTop] = null;
        return result;
    }

    public PlatformObject popPlatformObject() {
        var wrapper = (PlatformObjectWrapper) popObject();
        return wrapper.object;
    }

    public PlatformFunction popPlatformFunction() {
        var wrapper = (PlatformFunctionWrapper) popObject();
        return wrapper.object;
    }

    public PlatformException popPlatformException() {
        var wrapper = (PlatformExceptionWrapper) popObject();
        return wrapper.object;
    }

    @Unmanaged
    public static Fiber current() {
        return current;
    }

    @Unmanaged
    public static Object currentThread() {
        if (PlatformDetector.isRuntimeFiber()) {
            if (PlatformDetector.isC()) {
                return CFiber.currentThread();
            } else if (PlatformDetector.isWebAssemblyGC()) {
                return WasmFiber.currentThread();
            }
        }
        return current != null ? current.threadObject : null;
    }

    @Unmanaged
    public static Object currentObj() {
        if (PlatformDetector.isRuntimeFiber()) {
            if (PlatformDetector.isC()) {
                return CFiber.currentObj();
            } else if (PlatformDetector.isWebAssemblyGC()) {
                return WasmFiber.currentObj();
            }
        }
        return Thread.currentThread();
    }

    @Unmanaged
    public static void pinThread(Object thread) {
        if (PlatformDetector.isRuntimeFiber()) {
            if (PlatformDetector.isC()) {
                CFiber.pinThread(thread);
            } else if (PlatformDetector.isWebAssemblyGC()) {
                WasmFiber.pinThread(thread);
            }
        } else {
            current.threadObject = thread;
        }
    }

    @Unmanaged
    public static void increaseUserFiberCount() {
        if (PlatformDetector.isRuntimeFiber()) {
            if (PlatformDetector.isC()) {
                CFiber.increaseUserFiberCount();
            } else if (PlatformDetector.isWebAssemblyGC()) {
                WasmFiber.increaseUserFiberCount();
            }
        } else {
            userThreadCount++;
        }
    }

    @Unmanaged
    public boolean isSuspending() {
        return state == STATE_SUSPENDING;
    }

    @Unmanaged
    public static boolean isPresentAndSuspending(Fiber fiber) {
        return fiber != null && fiber.isSuspending();
    }

    @Unmanaged
    public boolean isResuming() {
        return state == STATE_RESUMING;
    }

    @Unmanaged
    public static boolean isPresentAndResuming(Fiber fiber) {
        return fiber != null && fiber.isResuming();
    }

    @Unmanaged
    public static boolean getBoolean(Object v) {
        return v != null ? (Boolean) v : false;
    }

    @Unmanaged
    public static byte getByte(Object v) {
        return v != null ? (Byte) v : 0;
    }

    @Unmanaged
    public static short getShort(Object v) {
        return v != null ? (Short) v : 0;
    }

    @Unmanaged
    public static int getInt(Object v) {
        return v != null ? (Integer) v : 0;
    }

    @Unmanaged
    public static char getChar(Object v) {
        return v != null ? (Character) v : 0;
    }

    @Unmanaged
    public static long getLong(Object v) {
        return v != null ? (Long) v : 0;
    }

    @Unmanaged
    public static float getFloat(Object v) {
        return v != null ? (Float) v : 0;
    }

    @Unmanaged
    public static double getDouble(Object v) {
        return v != null ? (Double) v : 0;
    }

    public static Object suspend(AsyncCall call) throws Throwable {
        if (PlatformDetector.isRuntimeFiber()) {
            if (PlatformDetector.isC()) {
                return CFiber.suspend(call);
            } else if (PlatformDetector.isWebAssemblyGC()) {
                return WasmFiber.suspend(call);
            }
        }
        Fiber fiber = current();
        if (fiber == null) {
            throw new IllegalStateException("Suspension point reached from non-threading context "
                    + "(perhaps, from native JS method). See https://teavm.org/docs/runtime/coroutines.html "
                    + "('Interaction with JavaScript' section)");
        }
        if (fiber.isResuming()) {
            fiber.state = STATE_RUNNING;
            // Take the outcome of this call and clear it, so that it does not leak into a later call. Without
            // this, the exception of one failed call was thrown again by every later call that completed normally.
            Throwable exception = fiber.exception;
            Object result = fiber.result;
            fiber.exception = null;
            fiber.result = null;
            if (exception != null) {
                throw exception;
            }
            return result;
        }
        current = null;
        try {
            var pendingCall = new PendingCall(call, lastPendingCall);
            pendingCall.callback = new AsyncCallbackImpl(pendingCall, fiber);
            call.run(pendingCall.callback);
            if (pendingCall.callback.state == AsyncCallbackImpl.RESOLVED_WITH_VALUE) {
                return pendingCall.callback.resolvedResult;
            } else if (pendingCall.callback.state == AsyncCallbackImpl.RESOLVED_WITH_EXCEPTION) {
                throw (Throwable) pendingCall.callback.resolvedResult;
            } else {
                if (lastPendingCall != null) {
                    lastPendingCall.next = pendingCall;
                }
                lastPendingCall = pendingCall;
                fiber.state = STATE_SUSPENDING;
                pendingCall.callback.state = AsyncCallbackImpl.SUSPENDED;
            }
        } finally {
            current = fiber;
        }
        return null;
    }

    static class AsyncCallbackImpl implements AsyncCallback<Object> {
        static final int SUSPENDED = 1;
        static final int RESOLVED_WITH_VALUE = 2;
        static final int RESOLVED_WITH_EXCEPTION = 3;

        PendingCall pendingCall;
        Fiber fiber;
        int state;
        Object resolvedResult;

        AsyncCallbackImpl(PendingCall pendingCall, Fiber fiber) {
            this.pendingCall = pendingCall;
            this.fiber = fiber;
        }

        @Override
        public void complete(Object result) {
            if (state == SUSPENDED) {
                Fiber fiber = this.fiber;
                this.fiber = null;
                fiber.result = result;
                removePendingCall();
                fiber.resume();
            } else {
                state = RESOLVED_WITH_VALUE;
                resolvedResult = result;
            }
        }

        @Override
        public void error(Throwable e) {
            if (state == SUSPENDED) {
                Fiber fiber = this.fiber;
                this.fiber = null;
                fiber.exception = e;
                removePendingCall();
                fiber.resume();
            } else {
                state = RESOLVED_WITH_EXCEPTION;
                resolvedResult = e;
            }
        }

        private void removePendingCall() {
            if (pendingCall.previous != null) {
                pendingCall.previous.next = pendingCall.next;
            }
            if (pendingCall.next != null) {
                pendingCall.next.previous = pendingCall.previous;
            }
            if (pendingCall == lastPendingCall) {
                lastPendingCall = pendingCall.previous;
            }
            pendingCall = null;
        }
    }

    public static void start(FiberRunner runner, boolean daemon) {
        if (PlatformDetector.isRuntimeFiber()) {
            if (PlatformDetector.isC()) {
                CFiber.startFiber(runner, daemon);
            } else if (PlatformDetector.isWebAssemblyGC()) {
                WasmFiber.startFiber(runner, daemon);
            }
        } else {
            new Fiber(runner, daemon).start();
        }
    }

    static void startMain(String[] args) {
        start(() -> runMain(args), false);
    }

    public static native void runMain(String[] args);

    private void start() {
        Fiber former = current;
        current = this;
        while (true) {
            runner.run();
            if (!isPendingResume) {
                break;
            }
            isPendingResume = false;
            state = STATE_RESUMING;
        }
        current = former;
        if (!isSuspending() && !daemon && --userThreadCount == 0) {
            EventQueue.stop();
        }
    }

    void resume() {
        state = STATE_RESUMING;
        start();
    }

    public interface FiberRunner {
        void run();
    }

    public interface AsyncCall {
        void run(AsyncCallback<?> callback);
    }

    static class PendingCall {
        AsyncCall value;
        PendingCall next;
        PendingCall previous;
        AsyncCallbackImpl callback;

        PendingCall(AsyncCall value, PendingCall previous) {
            this.value = value;
            this.next = null;
            this.previous = previous;
        }
    }

    public static class PlatformObjectWrapper {
        public final PlatformObject object;

        PlatformObjectWrapper(PlatformObject object) {
            this.object = object;
        }
    }

    public static class PlatformFunctionWrapper {
        public final PlatformFunction object;

        PlatformFunctionWrapper(PlatformFunction object) {
            this.object = object;
        }
    }

    public static class PlatformExceptionWrapper {
        public final PlatformException object;

        PlatformExceptionWrapper(PlatformException object) {
            this.object = object;
        }
    }

    public static class PlatformObject {
    }

    public static class PlatformFunction {
    }

    public static class PlatformException {
    }
}
