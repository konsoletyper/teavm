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
import org.junit.jupiter.api.Test;
import org.teavm.junit.EachTestCompiledSeparately;
import org.teavm.junit.TeaVMTest;

@TeaVMTest
@EachTestCompiledSeparately
public class LoopTest {
    private int outer = 1;
    private int inner = 2;

    @Test
    public void loopWhoseBodyIsLoop() {
        assertEquals(2, nestedLoops());
    }

    private int nestedLoops() {
        var count = 0;
        while (hasOuter()) {
            while (hasInner()) {
                if (count < 0) {
                    return -1;
                }
                count++;
            }
        }
        return count;
    }

    private boolean hasOuter() {
        return outer-- > 0;
    }

    private boolean hasInner() {
        return inner-- > 0;
    }
}
