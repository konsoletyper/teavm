/*
 *  Copyright 2023 Alexey Andreev.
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
package org.teavm.vm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.IntSupplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.teavm.classlib.PlatformDetector;
import org.teavm.compiler.bootstrap.junit.platform.BootstrapWasmGCTestPlatform;
import org.teavm.interop.Async;
import org.teavm.interop.AsyncCallback;
import org.teavm.jso.browser.Window;
import org.teavm.jso.core.JSPromise;
import org.teavm.jso.core.JSString;
import org.teavm.junit.AsyncEnabled;
import org.teavm.junit.EachTestCompiledSeparately;
import org.teavm.junit.OnlyPlatform;
import org.teavm.junit.SkipJVM;
import org.teavm.junit.SkipPlatform;
import org.teavm.junit.TeaVMTest;
import org.teavm.junit.TestPlatform;
import org.teavm.runtime.EventQueue;

@TeaVMTest
@EachTestCompiledSeparately
@SkipJVM
public class AsyncTest {
    private int sum;
    private String concatenated;

    @Test
    @AsyncEnabled
    public void primitives() {
        assertEquals(23, getPrimitive());
    }

    @Test
    @AsyncEnabled
    public void suspensionInNestedConditionalAfterSuspendingOperand() {
        assertEquals(24, addNestedConditional(true, true));
        assertEquals(25, addNestedConditional(false, true));
        assertEquals(46, addNestedConditional(false, false));
    }

    private int addNestedConditional(boolean first, boolean second) {
        return getPrimitive() + (first ? 1 : (second ? 2 : getPrimitive()));
    }

    @Test
    @AsyncEnabled
    public void suspensionInShortCircuitConditionAfterSuspendingOperand() {
        assertEquals(24, addShortCircuitCondition(true, true));
        assertEquals(25, addShortCircuitCondition(false, true));
        assertEquals(26, addShortCircuitCondition(false, false));
    }

    private int addShortCircuitCondition(boolean first, boolean second) {
        return getPrimitive() + (first ? 1 : (second && getPrimitive() > 1 ? 2 : 3));
    }

    @Async
    private native int getPrimitive();

    private void getPrimitive(AsyncCallback<Integer> callback) {
        setTimeout(() -> callback.complete(23));
    }

    @Test
    @AsyncEnabled
    @SkipPlatform(TestPlatform.C)
    public void jsObjects() {
        var str = getJsString();
        assertEquals(3, str.getLength());
        assertEquals("foo", str.stringValue());
    }

    @Test
    @AsyncEnabled
    public void switchAsyncArgument() {
        var sb = new StringBuilder();
        for (var i = 0; i < 4; ++i) {
            switch (returnSamePrimitive(i)) {
                case 0:
                    sb.append("zero;");
                    break;
                case 1:
                    sb.append("one;");
                    break;
                default:
                    sb.append("other;");
                    break;
            }
        }
        assertEquals("zero;one;other;other;", sb.toString());
    }

    @Test
    @AsyncEnabled
    public void doublePrimitive() {
        assertEquals(2.5, returnSamePrimitive(2.5), 0.01);
    }

    @Test
    @AsyncEnabled
    public void conditionalBranch() {
        var list = List.of(1, 2);
        var sb = new StringBuilder();
        for (var o : list) {
            sb.append(o.equals(1) ? getPrimitive() : 42).append(";");
        }
        assertEquals("23;42;", sb.toString());
    }

    @Test
    @AsyncEnabled
    public void conditionalBranchOfDistinctTypesBeforeSuspension() {
        var sb = new StringBuilder();
        for (var i = 0; i < 2; ++i) {
            sb.append(describe(i == 0 ? "foo" : returnSameObject(this), getPrimitive())).append(";");
        }
        for (var i = 0; i < 2; ++i) {
            sb.append(describe(i == 0 ? returnSameObject(this) : "foo", getPrimitive())).append(";");
        }
        assertEquals("string:23;other:23;other:23;string:23;", sb.toString());
    }

    private static String describe(Object o, int n) {
        return (o instanceof String ? "string" : "other") + ":" + n;
    }

    @Test
    @AsyncEnabled
    public void constantBeneathSuspendingConditional() {
        var sb = new StringBuilder();
        for (var i = 0; i < 2; ++i) {
            sb.append(describeValue("foo", i == 0 ? getPrimitive() : 5)).append(";");
        }
        assertEquals("foo:23;foo:5;", sb.toString());
    }

    private static String describeValue(Object o, int n) {
        return o + ":" + n;
    }

    @Test
    @AsyncEnabled
    public void arraysAndObjectsLiveAcrossSuspension() {
        var floats = new float[] { 1.5f, 2.5f };
        var matrix = new int[][] { { 3 }, { 4, 5 } };
        var flags = new boolean[] { true };
        var strings = new String[] { "a", "b" };
        var sb = new StringBuilder("foo");
        Object nothing = null;
        assertEquals(23, getPrimitive());
        assertEquals(4f, floats[0] + floats[1], 0.01f);
        assertEquals(5, matrix[1][1]);
        assertEquals(true, flags[0]);
        assertEquals("ab", strings[0] + strings[1]);
        assertEquals("foo", sb.append(nothing == null ? "" : "!").toString());
    }

    @Test
    @AsyncEnabled
    public void passStringConstant() {
        assertEquals("foo", returnSamePrimitive("foo"));
    }

    @Test
    @AsyncEnabled
    public void collectionAddAll() {
        var list = new ArrayList<>() {
            @Override
            public boolean add(Object o) {
                returnSamePrimitive("ignore");
                return super.add(o);
            }
        };
        var toAdd = new ArrayList<String>() {
            @NotNull
            @Override
            public Iterator<String> iterator() {
                var underlying = super.iterator();
                return new Iterator<>() {
                    @Override
                    public boolean hasNext() {
                        returnSamePrimitive("ignore");
                        return underlying.hasNext();
                    }

                    @Override
                    public String next() {
                        returnSamePrimitive("ignore");
                        return underlying.next();
                    }
                };
            }
        };
        toAdd.add("q");
        toAdd.add("w");
        list.addAll(toAdd);
        assertEquals(List.of("q", "w"), list);
    }

    @Test
    @AsyncEnabled
    @SkipPlatform(TestPlatform.C)
    public void awaitPromise() {
        var promise = new JSPromise<String>((resolve, _) -> {
            setTimeout(() -> resolve.accept("ok"));
        });
        assertEquals("ok", promise.await());
    }

    @Test
    @AsyncEnabled
    @OnlyPlatform({ TestPlatform.JAVASCRIPT, TestPlatform.WEBASSEMBLY_GC, BootstrapWasmGCTestPlatform.ID })
    public void suspendFunctionFromJs() {
        assertEquals(23, wrapWithJsCall(() -> perhapsSuspend(false, 23)));
        assertThrows(RuntimeException.class, () -> wrapWithJsCall(() -> perhapsSuspend(true, 42)));
    }

    @Test
    public void monitorTest() {
        dummySyncStaticMethod();
    }

    @Test
    // On C, the suspendable Arrays.toString methods that this test creates fail to compile.
    @SkipPlatform(TestPlatform.C)
    @AsyncEnabled
    public void suspendWithSuspendableArrayCopy() throws InterruptedException {
        // This override makes every Throwable constructor suspendable. Arrays.copyOf can throw,
        // so it becomes suspendable too.
        new SuspendableStackTraceException();
        var thread = new Thread(() -> concatenated = concatAcrossSuspension(4, "x"));
        thread.setDaemon(true);
        thread.start();
        thread.join(5000);
        assertEquals("x4,x43,x432,x4321,x43210,x43210", concatenated);
    }

    @Test
    @SkipPlatform(TestPlatform.C)
    @AsyncEnabled
    public void suspendWithSuspendableArrayCopyGrowsStackRepeatedly() throws InterruptedException {
        // Enough frames that the fiber's object stack grows several times while it unwinds and rewinds
        new SuspendableStackTraceException();
        var depth = 40;
        var thread = new Thread(() -> concatenated = concatAcrossSuspension(depth, "x"));
        thread.setDaemon(true);
        thread.start();
        thread.join(5000);
        var expected = new StringBuilder();
        var local = "x";
        for (var i = depth; i >= 0; --i) {
            local += i;
            expected.append(local).append(',');
        }
        expected.append(local);
        assertEquals(expected.toString(), concatenated);
    }

    private String concatAcrossSuspension(int depth, String prefix) {
        var local = prefix + depth;
        var rest = depth == 0 ? returnSamePrimitive(local) : concatAcrossSuspension(depth - 1, local);
        return local + "," + rest;
    }

    private class SuspendableStackTraceException extends RuntimeException {
        @Override
        public Throwable fillInStackTrace() {
            perhapsSuspend(false, 0);
            return this;
        }
    }

    private static synchronized void dummySyncStaticMethod() {
    }

    @Test
    @AsyncEnabled
    public void asyncBodyCallsSuspendableCode() throws InterruptedException {
        var thread = new Thread(() -> sum = sumInAsyncBody());
        thread.setDaemon(true);
        thread.start();
        thread.join(5000);
        assertEquals(3, sum);
    }

    @Async
    private native int sumInAsyncBody();

    private void sumInAsyncBody(AsyncCallback<Integer> callback) {
        // perhapsSuspend can suspend, so this method is compiled as suspendable too. Here it does not suspend.
        var result = perhapsSuspend(false, 1) + perhapsSuspend(false, 2);
        // Not setTimeout(Runnable): the thread above makes Runnable.run suspendable, and on C a suspendable
        // Runnable can not run from the event queue.
        if (PlatformDetector.isC()) {
            EventQueue.offer(() -> callback.complete(result));
        } else {
            Window.setTimeout(() -> callback.complete(result), 0);
        }
    }

    @Test
    @AsyncEnabled
    public void interfaceCallToInheritedSuspendingMethod() throws InterruptedException {
        SuspendingCall[] calls = { new InheritsSuspending(), new PlainCall(), new InheritsSuspending() };
        var sb = new StringBuilder();
        for (var i = 0; i < calls.length; ++i) {
            sb.append(callThroughInterface(calls[i], i + 2, sb)).append(' ');
        }
        assertEquals("[614 [421 [1228 ", sb.toString());
    }

    private static int callThroughInterface(SuspendingCall call, int x, StringBuilder sb)
            throws InterruptedException {
        var before = x * 7;
        sb.append('[');
        var result = call.m(x);
        return before + result * 100;
    }

    @Test
    @AsyncEnabled
    public void earlyExitFromSuspendingThenArm() {
        assertEquals(1, choose(true, true));
        assertEquals(2, choose(true, false));
        assertEquals(3, choose(false, true));
        assertEquals(3, choose(false, false));
    }

    private int choose(boolean first, boolean early) {
        int result;
        done: {
            if (first) {
                returnSamePrimitive(-1);
                result = 1;
                if (early) {
                    break done;
                }
                result = 2;
            } else {
                result = 3;
            }
        }
        return result;
    }

    @Test
    @AsyncEnabled
    public void earlyExitFromNestedSuspendingThenArm() {
        assertEquals(1, chooseNested(true, true, true));
        assertEquals(2, chooseNested(true, true, false));
        assertEquals(3, chooseNested(true, false, true));
        assertEquals(3, chooseNested(true, false, false));
        assertEquals(4, chooseNested(false, true, true));
        assertEquals(4, chooseNested(false, true, false));
        assertEquals(4, chooseNested(false, false, true));
        assertEquals(4, chooseNested(false, false, false));
    }

    private int chooseNested(boolean outer, boolean inner, boolean early) {
        int result;
        done: {
            if (outer) {
                if (inner) {
                    returnSamePrimitive(-1);
                    result = 1;
                    if (early) {
                        break done;
                    }
                    result = 2;
                } else {
                    result = returnSamePrimitive(3);
                }
            } else {
                result = returnSamePrimitive(4);
            }
        }
        return result;
    }

    @Test
    @AsyncEnabled
    public void valueProducingNestedSuspendingConditional() {
        assertEquals(11, chooseValue(true, true));
        assertEquals(12, chooseValue(true, false));
        assertEquals(13, chooseValue(false, true));
        assertEquals(13, chooseValue(false, false));
    }

    private int chooseValue(boolean outer, boolean inner) {
        // The left operand remains on the stack while the nested conditional suspends.
        return returnSamePrimitive(10) 
                + (outer ? (inner ? returnSamePrimitive(1) : returnSamePrimitive(2)) : returnSamePrimitive(3));
    }

    interface SuspendingCall {
        int m(int x) throws InterruptedException;
    }

    static class SuspendingBase {
        public int m(int x) throws InterruptedException {
            Thread.sleep(5);
            return x * 3;
        }
    }

    static final class InheritsSuspending extends SuspendingBase implements SuspendingCall {
    }

    static final class PlainCall implements SuspendingCall {
        @Override
        public int m(int x) {
            return x + 1;
        }
    }

    @Async
    private native JSString getJsString();

    private void getJsString(AsyncCallback<JSString> callback) {
        setTimeout(() -> callback.complete(JSString.valueOf("foo")));
    }

    @Async
    private native int returnSamePrimitive(int value);

    private void returnSamePrimitive(int value, AsyncCallback<Integer> callback) {
        setTimeout(() -> callback.complete(value));
    }

    @Async
    private native double returnSamePrimitive(double value);

    private void returnSamePrimitive(double value, AsyncCallback<Double> callback) {
        setTimeout(() -> callback.complete(value));
    }

    @Async
    private native Object returnSameObject(Object value);

    private void returnSameObject(Object value, AsyncCallback<Object> callback) {
        setTimeout(() -> callback.complete(value));
    }

    @Async
    private native String returnSamePrimitive(String value);

    private void returnSamePrimitive(String value, AsyncCallback<String> callback) {
        setTimeout(() -> callback.complete(value));
    }

    private void setTimeout(Runnable callback) {
        if (PlatformDetector.isC()) {
            EventQueue.offer(callback::run);
        } else {
            Window.setTimeout(callback::run, 0);
        }
    }

    private int perhapsSuspend(boolean shouldSuspend, int value) {
        if (shouldSuspend) {
            try {
                Thread.sleep(0);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }
        return value;
    }
    
    @Async
    private static native int wrapWithJsCall(IntSupplier fn);
    
    private static void wrapWithJsCall(IntSupplier fn, AsyncCallback<Integer> callback) {
        Window.setTimeout(() -> {
            try {
                callback.complete(fn.getAsInt());
            } catch (Throwable e) {
                callback.error(e);
            }
        }, 0);
    }
}
