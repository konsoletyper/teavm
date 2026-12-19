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
package org.teavm.cinterop;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.Strings;
import org.teavm.interop.c.Include;
import org.teavm.junit.OnlyPlatform;
import org.teavm.junit.SkipJVM;
import org.teavm.junit.TeaVMTest;
import org.teavm.junit.TestPlatform;

@TeaVMTest
@SkipJVM
@OnlyPlatform(TestPlatform.C)
public class StringConversionTest {
    @Test
    public void encodesBmp() {
        assertArrayEquals(bytes(0x61, 0xC3, 0xA9, 0xE2, 0x82, 0xAC), toC("a\u00E9\u20AC"));
        assertArrayEquals(bytes(), toC(""));
    }

    @Test
    public void encodesSupplementary() {
        assertArrayEquals(bytes(0xF0, 0x9F, 0x98, 0x80), toC("\uD83D\uDE00"));
        assertArrayEquals(bytes(0x61, 0xF0, 0x9F, 0x98, 0x80, 0x62), toC("a\uD83D\uDE00b"));
        assertArrayEquals(bytes(0x61, 0xF0, 0x9F, 0x98, 0x80), toC("a\uD83D\uDE00"));
        assertArrayEquals(bytes(0xF0, 0x9F, 0x98, 0x80, 0xF4, 0x8F, 0xBF, 0xBF),
                toC("\uD83D\uDE00\uDBFF\uDFFF"));
    }

    @Test
    public void encodesLoneSurrogates() {
        assertArrayEquals(bytes(0x3F), toC("\uD83D"));
        assertArrayEquals(bytes(0x3F), toC("\uDE00"));
        assertArrayEquals(bytes(0x61, 0x3F, 0x62), toC("a\uD83Db"));
        assertArrayEquals(bytes(0x61, 0x3F, 0x62), toC("a\uDE00b"));
        assertArrayEquals(bytes(0x3F, 0x3F), toC("\uDE00\uD83D"));
        assertArrayEquals(bytes(0x3F, 0xF0, 0x9F, 0x98, 0x80), toC("\uD83D\uD83D\uDE00"));
    }

    @Test
    public void decodesBmp() {
        assertEquals("a\u00E9\u20AC", fromC(0x61, 0xC3, 0xA9, 0xE2, 0x82, 0xAC));
        assertEquals("", fromC());
    }

    @Test
    public void decodesSupplementary() {
        assertEquals("\uD83D\uDE00", fromC(0xF0, 0x9F, 0x98, 0x80));
        assertEquals("a\uD83D\uDE00b", fromC(0x61, 0xF0, 0x9F, 0x98, 0x80, 0x62));
        assertEquals("a\uD83D\uDE00", fromC(0x61, 0xF0, 0x9F, 0x98, 0x80));
        assertEquals("\uD83D\uDE00\uDBFF\uDFFF", fromC(0xF0, 0x9F, 0x98, 0x80, 0xF4, 0x8F, 0xBF, 0xBF));
    }

    @Test
    public void decodesMalformed() {
        assertEquals("a\uFFFDb", fromC(0x61, 0xFF, 0x62));
        assertEquals("a\uFFFDb", fromC(0x61, 0x80, 0x62));
        assertEquals("a\uFFFD", fromC(0x61, 0xF0, 0x9F, 0x98));
        assertEquals("a\uFFFD", fromC(0x61, 0xE2, 0x82));
        assertEquals("\uFFFD", fromC(0xC3));
    }

    @Test
    public void roundTrip() {
        var s = "x\u0416\uD83D\uDE00\u4E2D\uD800\uDC00y";
        var bytes = toC(s);
        assertEquals(s, fromC(bytes));
    }

    private static byte[] toC(String s) {
        var address = Strings.toC(s);
        var length = 0;
        while (address.add(length).getByte() != 0) {
            length++;
        }
        var result = new byte[length];
        for (var i = 0; i < length; ++i) {
            result[i] = address.add(i).getByte();
        }
        free(address);
        return result;
    }

    private static String fromC(int... bytes) {
        return fromC(bytes(bytes));
    }

    private static String fromC(byte[] bytes) {
        return Strings.fromC(Address.ofData(Arrays.copyOf(bytes, bytes.length + 1)));
    }

    private static byte[] bytes(int... values) {
        var result = new byte[values.length];
        for (var i = 0; i < values.length; ++i) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    @Import(name = "free")
    @Include("stdlib.h")
    private static native void free(Address address);
}
