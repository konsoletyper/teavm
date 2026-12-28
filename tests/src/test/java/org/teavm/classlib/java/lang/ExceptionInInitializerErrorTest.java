/*
 *  Copyright 2026 Mridang Agarwalla.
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import org.junit.jupiter.api.Test;
import org.teavm.junit.TeaVMTest;

@TeaVMTest
public class ExceptionInInitializerErrorTest {
    @Test
    public void keepsMessage() {
        var error = new ExceptionInInitializerError("boom");
        assertEquals("boom", error.getMessage());
        assertNull(error.getException());
        assertNull(error.getCause());
    }

    @Test
    public void keepsThrownException() {
        var cause = new RuntimeException();
        var error = new ExceptionInInitializerError(cause);
        assertSame(cause, error.getException());
        assertSame(cause, error.getCause());
        assertNull(error.getMessage());
    }
}
