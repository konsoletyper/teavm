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
@IncludeC("org/teavm/c/test/uchar-test.h")
@AttachC("org/teavm/c/test/uchar-test.c")
@SkipJVM
@OnlyPlatform(TestPlatform.C)
public class UcharTest {
    @Test
    public void validSequences() {
        checkUcharValidSequences();
    }

    @Test
    public void pendingSurrogate() {
        checkUcharPendingSurrogate();
    }

    @Test
    public void invalidUtf8() {
        checkUcharInvalidUtf8();
    }

    @Test
    public void invalidUtf16() {
        checkUcharInvalidUtf16();
    }

    @Import(name = "checkUcharValidSequences")
    @Include("uchar-test.h")
    private static native void checkUcharValidSequences();

    @Import(name = "checkUcharPendingSurrogate")
    @Include("uchar-test.h")
    private static native void checkUcharPendingSurrogate();

    @Import(name = "checkUcharInvalidUtf8")
    @Include("uchar-test.h")
    private static native void checkUcharInvalidUtf8();

    @Import(name = "checkUcharInvalidUtf16")
    @Include("uchar-test.h")
    private static native void checkUcharInvalidUtf16();
}
