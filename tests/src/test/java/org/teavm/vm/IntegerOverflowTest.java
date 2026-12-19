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
package org.teavm.vm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;
import org.teavm.junit.TeaVMTest;

@TeaVMTest
public class IntegerOverflowTest {
    private static IntSupplier intOf(int value) {
        return value % 2 == 0 ? () -> value : new IntSupplier() {
            @Override
            public int getAsInt() {
                return value;
            }
        };
    }

    private static LongSupplier longOf(long value) {
        return value % 2 == 0 ? () -> value : new LongSupplier() {
            @Override
            public long getAsLong() {
                return value;
            }
        };
    }

    @Test
    public void intAdditionWraps() {
        var x = intOf(0xFFFFFFFF).getAsInt();
        var sum = ((x & 0xAAAAAAAA) >>> 1) + (x & 0x55555555);
        assertEquals(0xAAAAAAAA, sum);
        assertEquals(0x22222222, sum & 0x33333333);

        var max = intOf(Integer.MAX_VALUE).getAsInt();
        assertEquals(Integer.MIN_VALUE, max + 1);
        assertTrue(max + 1 < max);
    }

    @Test
    public void intSubtractionWraps() {
        var min = intOf(Integer.MIN_VALUE).getAsInt();
        assertEquals(Integer.MAX_VALUE, min - 1);
        assertTrue(min - 1 > min);
    }

    @Test
    public void intMultiplicationWraps() {
        var a = intOf(100000000).getAsInt();
        var b = intOf(10000).getAsInt();
        var product = a * b;
        assertEquals(-727379968, product);
        assertEquals(500000000, intOf(500000000).getAsInt() % product);
        assertFalse(product > 0);

        var h = 0;
        var n = intOf(20).getAsInt();
        for (var i = 0; i < n; ++i) {
            h = 31 * h + 'a' + i;
        }
        assertEquals(-948484790, h);
    }

    @Test
    public void intNegationWraps() {
        var min = intOf(Integer.MIN_VALUE).getAsInt();
        assertEquals(Integer.MIN_VALUE, -min);
        assertTrue(min < 0 && -min < 0);
    }

    @Test
    public void longAdditionWraps() {
        var x = longOf(-1L).getAsLong();
        var sum = ((x & 0xAAAAAAAAAAAAAAAAL) >>> 1) + (x & 0x5555555555555555L);
        assertEquals(0xAAAAAAAAAAAAAAAAL, sum);
        assertEquals(0x2222222222222222L, sum & 0x3333333333333333L);

        var max = longOf(Long.MAX_VALUE).getAsLong();
        assertEquals(Long.MIN_VALUE, max + 1);
        assertTrue(max + 1 < max);
    }

    @Test
    public void longSubtractionWraps() {
        var min = longOf(Long.MIN_VALUE).getAsLong();
        assertEquals(Long.MAX_VALUE, min - 1);
        assertTrue(min - 1 > min);
    }

    @Test
    public void longMultiplicationWraps() {
        var a = longOf(10_000_000_000L).getAsLong();
        var b = longOf(10_000_000_000L).getAsLong();
        var product = a * b;
        assertEquals(7766279631452241920L, product);
        var c = longOf(1L << 62).getAsLong();
        assertEquals(Long.MIN_VALUE, c * 2);
        assertFalse(c * 2 > 0);
    }

    @Test
    public void longNegationWraps() {
        var min = longOf(Long.MIN_VALUE).getAsLong();
        assertEquals(Long.MIN_VALUE, -min);
        assertTrue(min < 0 && -min < 0);
    }

    @Test
    public void narrowingOfNegativeValues() {
        var x = intOf(-129).getAsInt();
        assertEquals(127, (byte) x);
        assertEquals(-1, (byte) intOf(-1).getAsInt());
        assertEquals(32767, (short) intOf(-32769).getAsInt());
        assertEquals(-1, (short) intOf(-1).getAsInt());
    }
}
