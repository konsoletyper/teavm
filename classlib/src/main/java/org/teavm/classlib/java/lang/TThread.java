/*
 *  Copyright 2014 Alexey Andreev.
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
package org.teavm.classlib.java.lang;

import org.teavm.classlib.PlatformDetector;
import org.teavm.interop.Async;
import org.teavm.interop.AsyncCallback;
import org.teavm.platform.Platform;
import org.teavm.runtime.EventQueue;
import org.teavm.runtime.Fiber;

public class TThread extends TObject implements TRunnable {
    private static TThread mainThread;
    private static int nextId = 2;
    private static int activeCount = 1;
    private static UncaughtExceptionHandler defaultUncaughtExceptionHandler;
    private UncaughtExceptionHandler uncaughtExceptionHandler;
    private long id;
    private int priority;
    private boolean daemon;
    private long timeSliceStart;
    private int yieldCount;
    private final Object finishedLock = new Object();
    private boolean interruptedFlag;
    public TThreadInterruptHandler interruptHandler;
    public Object key;

    private String name;
    private boolean alive = true;
    TRunnable target;

    public TThread() {
        this(null, null);
    }

    public TThread(String name) {
        this(null, name);
    }

    public TThread(TRunnable target) {
        this(target, null);
    }

    public TThread(TRunnable target, String name) {
        this.name = name;
        this.target = target;
        id = nextId++;
    }

    public void start() {
        if (PlatformDetector.isLowLevel() || PlatformDetector.isWebAssemblyGC()) {
            boolean daemon = this.daemon;
            if (!daemon) {
                Fiber.userThreadCount++;
            }
            EventQueue.offer(() -> Fiber.start(() -> {
                Fiber.current().threadObject = this;
                runThread();
            }, daemon));
        } else {
            Platform.startThread(() -> {
                Platform.setThreadObject(this);
                runThread();
            });
        }
    }

    private void runThread() {
        try {
            activeCount++;
            key = new Object();
            timeSliceStart = System.currentTimeMillis();
            TThread.this.run();
        } catch (Throwable t) {
            var handler = getUncaughtExceptionHandler();
            if (handler != null) {
                handler.uncaughtException(this, t);
            } else if (PlatformDetector.isC()) {
                t.printStackTrace();
            } else {
                throw t;
            }
        } finally {
            synchronized (finishedLock) {
                finishedLock.notifyAll();
            }
            alive = false;
            activeCount--;
            key = null;
        }
    }

    static TThread getMainThread() {
        if (mainThread == null) {
            mainThread = new TThread("main");
            mainThread.id = 1;
            mainThread.timeSliceStart = System.currentTimeMillis();
        }
        return mainThread;
    }

    @Override
    public void run() {
        if (target != null) {
            target.run();
        }
    }

    public static TThread currentThread() {
        var thread = currentThreadImpl();
        if (thread == null) {
            thread = getMainThread();
        }
        return thread;
    }

    private static TThread currentThreadImpl() {
        Object thread;
        if (PlatformDetector.isLowLevel() || PlatformDetector.isWebAssemblyGC()) {
            var fiber = Fiber.current();
            thread = fiber != null ? fiber.threadObject : null;
        } else {
            thread = Platform.getThreadObject();
        }
        return (TThread) thread;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public final boolean isDaemon() {
        return daemon;
    }

    public final void setDaemon(boolean daemon) {
        this.daemon = daemon;
    }

    public final void join(long millis, int nanos) throws InterruptedException {
        if (currentThread() == this || !alive) {
            return;
        }
        synchronized (finishedLock) {
            finishedLock.wait(millis, nanos);
        }
    }

    public final void join(long millis) throws InterruptedException {
        join(millis, 0);
    }

    public final void join() throws InterruptedException {
        join(0);
    }

    public static void yield() {
        var currentThread = currentThread();
        if (++currentThread.yieldCount < 30) {
            return;
        }
        currentThread.yieldCount = 0;
        if (currentThread.timeSliceStart + 100 < System.currentTimeMillis()) {
            switchContext(currentThread);
        }
    }

    @Async
    static native void switchContext(TThread thread);

    private static void switchContext(TThread thread, AsyncCallback<Void> callback) {
        EventQueue.offer(() -> {
            thread.timeSliceStart = System.currentTimeMillis();
            callback.complete(null);
        });
    }

    public void interrupt() {
        interruptedFlag = true;
        var handler = interruptHandler;
        if (handler != null) {
            // The callback can resume the thread, which can install a new handler before this call returns.
            interruptHandler = null;
            handler.interrupted();
        }
    }

    public static boolean interrupted() {
        return interrupted(currentThread());
    }

    static boolean interrupted(TThread thread) {
        boolean result = thread.interruptedFlag;
        thread.interruptedFlag = false;
        return result;
    }

    public boolean isInterrupted() {
        return interruptedFlag;
    }

    public boolean isAlive() {
        return alive;
    }

    public static int activeCount() {
        return activeCount;
    }

    public long getId() {
        return id;
    }

    public static boolean holdsLock(TObject obj) {
        return TObject.holdsLock(obj);
    }

    public static void sleep(long millis) throws TInterruptedException {
        sleep(millis, currentThread());
    }

    @Async
    private static native void sleep(long millis, TThread thread) throws TInterruptedException;

    private static void sleep(long millis, TThread thread, AsyncCallback<Void> callback) {
        SleepHandler handler = new SleepHandler(thread, callback);
        if (thread.interruptedFlag) {
            handler.interrupted();
        } else {
            handler.scheduleId = EventQueue.offer(handler, System.currentTimeMillis() + millis);
            thread.interruptHandler = handler;
        }
    }

    static class SleepHandler implements EventQueue.Event, TThreadInterruptHandler {
        private TThread thread;
        private AsyncCallback<Void> callback;
        private boolean isInterrupted;
        int scheduleId;

        SleepHandler(TThread thread, AsyncCallback<Void> callback) {
            this.thread = thread;
            this.callback = callback;
        }

        @Override
        public void interrupted() {
            thread.interruptedFlag = false;
            isInterrupted = true;
            EventQueue.kill(scheduleId);
            EventQueue.offer(() -> callback.error(new TInterruptedException()));
        }

        @Override
        public void run() {
            if (!isInterrupted) {
                thread.interruptHandler = null;
                callback.complete(null);
            }
        }
    }

    public final void setPriority(int newPriority) {
        this.priority = newPriority;
    }

    public final int getPriority() {
        return this.priority;
    }

    public TStackTraceElement[] getStackTrace() {
        return new TStackTraceElement[0];
    }

    public TClassLoader getContextClassLoader() {
        return TClassLoader.getSystemClassLoader();
    }
    
    public UncaughtExceptionHandler getUncaughtExceptionHandler() {
        if (this.uncaughtExceptionHandler != null) {
            return this.uncaughtExceptionHandler;
        }
        return defaultUncaughtExceptionHandler;
    }
    
    public void setUncaughtExceptionHandler(UncaughtExceptionHandler uncaughtExceptionHandler) {
        this.uncaughtExceptionHandler = uncaughtExceptionHandler;
    }
    
    public static UncaughtExceptionHandler getDefaultUncaughtExceptionHandler() {
        return defaultUncaughtExceptionHandler;
    }
    
    public static void setDefaultUncaughtExceptionHandler(UncaughtExceptionHandler handler) {
        defaultUncaughtExceptionHandler = handler;
    }
    
    public interface UncaughtExceptionHandler {
        void uncaughtException(TThread t, Throwable e);
    }
}
