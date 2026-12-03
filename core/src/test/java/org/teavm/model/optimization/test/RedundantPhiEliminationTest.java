/*
 *  Copyright 2026 konsoletyper.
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
package org.teavm.model.optimization.test;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestName;
import org.teavm.model.ListingParseUtils;
import org.teavm.model.optimization.RedundantPhiElimination;
import org.teavm.model.text.ListingBuilder;

public class RedundantPhiEliminationTest {
    private static final String PREFIX = "model/optimization/redundant-phi-elimination/";
    @Rule
    public TestName name = new TestName();

    @Test
    public void nullPhi() {
        doTest();
    }

    @Test
    public void nullPhiChain() {
        doTest();
    }

    @Test
    public void nullPhiLoop() {
        doTest();
    }

    @Test
    public void nonNullPhi() {
        doTest();
    }

    @Test
    public void nonNullPhiLoop() {
        doTest();
    }

    private void doTest() {
        var originalPath = PREFIX + name.getMethodName() + ".original.txt";
        var expectedPath = PREFIX + name.getMethodName() + ".expected.txt";
        var original = ListingParseUtils.parseFromResource(originalPath);
        var expected = ListingParseUtils.parseFromResource(expectedPath);

        new RedundantPhiElimination().optimize(null, original);

        var originalText = new ListingBuilder().buildListing(original, "");
        var expectedText = new ListingBuilder().buildListing(expected, "");
        Assert.assertEquals(expectedText, originalText);

        Assert.assertFalse("Second pass", new RedundantPhiElimination().optimize(null, original));
        Assert.assertEquals("Second pass", originalText, new ListingBuilder().buildListing(original, ""));
    }
}
