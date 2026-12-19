/*
 *  Copyright 2026 TeaVM contributors.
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
package org.teavm.classlib.java.nio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.ShortBuffer;
import org.junit.jupiter.api.Test;
import org.teavm.jso.typedarrays.BigInt64Array;
import org.teavm.jso.typedarrays.Float32Array;
import org.teavm.jso.typedarrays.Float64Array;
import org.teavm.jso.typedarrays.Int16Array;
import org.teavm.jso.typedarrays.Int32Array;
import org.teavm.jso.typedarrays.Int8Array;
import org.teavm.jso.typedarrays.Uint16Array;
import org.teavm.junit.OnlyPlatform;
import org.teavm.junit.SkipJVM;
import org.teavm.junit.TeaVMTest;
import org.teavm.junit.TestPlatform;

@TeaVMTest
@SkipJVM
@OnlyPlatform(TestPlatform.JAVASCRIPT)
public class TypedArrayBufferTest {
    @Test
    public void putByteArrayView() {
        var array = Int8Array.fromJavaArray(new byte[] { 1, 2, 3, 4 });
        var view = new Int8Array(array.getBuffer(), 1, 3);
        var buffer = ByteBuffer.allocate(2);
        buffer.put(view.toJavaArray(), 1, 2);
        assertArrayEquals(new byte[] { 3, 4 }, buffer.array());
    }

    @Test
    public void putCharArrayView() {
        var array = Uint16Array.fromJavaArray(new char[] { 1, 2, 3, 4 });
        var view = new Uint16Array(array.getBuffer(), 2, 3);
        var buffer = CharBuffer.allocate(2);
        buffer.put(view.toJavaArray(), 1, 2);
        assertArrayEquals(new char[] { 3, 4 }, buffer.array());
    }

    @Test
    public void putShortArrayView() {
        var array = Int16Array.fromJavaArray(new short[] { 1, 2, 3, 4 });
        var view = new Int16Array(array.getBuffer(), 2, 3);
        var buffer = ShortBuffer.allocate(2);
        buffer.put(view.toJavaArray(), 1, 2);
        assertArrayEquals(new short[] { 3, 4 }, buffer.array());
    }

    @Test
    public void putIntArrayView() {
        var array = Int32Array.fromJavaArray(new int[] { 1, 2, 3, 4 });
        var view = new Int32Array(array.getBuffer(), 4, 3);
        var buffer = IntBuffer.allocate(2);
        buffer.put(view.toJavaArray(), 1, 2);
        assertArrayEquals(new int[] { 3, 4 }, buffer.array());
    }

    @Test
    public void putLongArrayView() {
        var array = BigInt64Array.fromJavaArray(new long[] { 1, 2, 3, 4 });
        var view = new BigInt64Array(array.getBuffer(), 8, 3);
        var buffer = LongBuffer.allocate(2);
        buffer.put(view.toJavaArray(), 1, 2);
        assertArrayEquals(new long[] { 3, 4 }, buffer.array());
    }

    @Test
    public void putFloatArrayView() {
        var array = Float32Array.fromJavaArray(new float[] { 1, 2, 3, 4 });
        var view = new Float32Array(array.getBuffer(), 4, 3);
        var buffer = FloatBuffer.allocate(2);
        buffer.put(view.toJavaArray(), 1, 2);
        assertArrayEquals(new float[] { 3, 4 }, buffer.array());
    }

    @Test
    public void putDoubleArrayView() {
        var array = Float64Array.fromJavaArray(new double[] { 1, 2, 3, 4 });
        var view = new Float64Array(array.getBuffer(), 8, 3);
        var buffer = DoubleBuffer.allocate(2);
        buffer.put(view.toJavaArray(), 1, 2);
        assertArrayEquals(new double[] { 3, 4 }, buffer.array());
    }
}
