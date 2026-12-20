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
package org.teavm.extension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.teavm.junit.SkipJVM;
import org.teavm.junit.TeaVMTest;

@TeaVMTest
@SkipJVM
public class ExtensionSPITest {
    @Test
    public void substitutionPolicyApplied() {
        assertEquals("substitute", SubstitutedGreeter.greet());
    }

    @Test
    public void resourceTransformerApplied() {
        assertEquals("teavm-patched--value", TransformedGreeter.greet());
    }

    @Test
    public void resourceTransformerSynthesizesClass() {
        assertEquals("generated-value", SynthesizingGreeter.greet());
    }
}
