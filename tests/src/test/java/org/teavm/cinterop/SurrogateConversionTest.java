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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;
import org.teavm.junit.AttachC;
import org.teavm.junit.IncludeC;
import org.teavm.junit.OnlyPlatform;
import org.teavm.junit.SkipJVM;
import org.teavm.junit.TeaVMTest;
import org.teavm.junit.TestPlatform;

@TeaVMTest
@IncludeC("org/teavm/c/test/surrogate-conversion.h")
@AttachC("org/teavm/c/test/surrogate-conversion.c")
@SkipJVM
@OnlyPlatform(TestPlatform.C)
public class SurrogateConversionTest {
    @Test
    public void encodesSurrogatePair() {
        assertTrue(useUtf8Locale(), "A UTF-8 C locale is required");
        assertEquals(0, checkSurrogateEncoding(),
                "The UTF-16 pair must encode to exactly four UTF-8 bytes");
    }

    @Test
    public void rejectsUnpairedSurrogatesWhileEncoding() {
        assertTrue(useUtf8Locale(), "A UTF-8 C locale is required");
        assertEquals(0, checkInvalidSurrogateEncoding(),
                "The encoder must return the valid prefix before an unpaired surrogate");
    }

    @Test
    public void decodesSurrogatePair() {
        assertTrue(useUtf8Locale(), "A UTF-8 C locale is required");
        assertEquals(0, checkSurrogateDecoding(),
                "The four-byte UTF-8 sequence must decode to both UTF-16 surrogate halves");
    }

    @Test
    public void reportsTruncatedSurrogatePair() {
        assertTrue(useUtf8Locale(), "A UTF-8 C locale is required");
        assertEquals(0, checkTruncatedSurrogateDecoding(),
                "The decoder must return the valid prefix before an incomplete UTF-8 sequence");
    }

    @Test
    public void rejectsInvalidSurrogatePair() {
        assertTrue(useUtf8Locale(), "A UTF-8 C locale is required");
        assertEquals(0, checkInvalidSurrogateDecoding(),
                "The decoder must return the valid prefix before invalid UTF-8");
    }

    @Import(name = "useUtf8Locale")
    @Include("surrogate-conversion.h")
    private static native boolean useUtf8Locale();

    @Import(name = "checkSurrogateEncoding")
    @Include("surrogate-conversion.h")
    private static native int checkSurrogateEncoding();

    @Import(name = "checkInvalidSurrogateEncoding")
    @Include("surrogate-conversion.h")
    private static native int checkInvalidSurrogateEncoding();

    @Import(name = "checkSurrogateDecoding")
    @Include("surrogate-conversion.h")
    private static native int checkSurrogateDecoding();

    @Import(name = "checkTruncatedSurrogateDecoding")
    @Include("surrogate-conversion.h")
    private static native int checkTruncatedSurrogateDecoding();

    @Import(name = "checkInvalidSurrogateDecoding")
    @Include("surrogate-conversion.h")
    private static native int checkInvalidSurrogateDecoding();
}
