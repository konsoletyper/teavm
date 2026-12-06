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
package org.teavm.common;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import org.junit.Test;

public class LoopGraphTest {
    @Test
    public void noLoops() {
        var loops = build(3, 0, 1, 0, 2, 1, 2);
        assertLoops(loops, "", "", "");
        assertEquals(0, loops.knownLoops().length);
    }

    @Test
    public void simpleLoop() {
        var loops = build(4, 0, 1, 1, 2, 2, 1, 2, 3);
        assertLoops(loops, "", "1", "1", "");
    }

    @Test
    public void selfLoop() {
        var loops = build(3, 0, 1, 1, 1, 1, 2);
        assertLoops(loops, "", "1", "");
    }

    @Test
    public void severalBackEdgesFormSingleLoop() {
        var loops = build(5, 0, 1, 1, 2, 1, 3, 2, 1, 3, 1, 3, 4);
        assertLoops(loops, "", "1", "1", "1", "");
        assertEquals(1, loops.knownLoops().length);
    }

    @Test
    public void siblingLoopsInsideLoop() {
        var loops = build(7,
                0, 1,
                1, 2,
                2, 3, 3, 2,
                3, 4,
                4, 5, 5, 4,
                5, 1,
                5, 6);
        assertLoops(loops, "", "1", "2 1", "2 1", "4 1", "4 1", "");
    }

    @Test
    public void outerLoopFoundBeforeInner() {
        var loops = build(4, 0, 1, 1, 2, 1, 3, 2, 0, 3, 1);
        assertLoops(loops, "0", "1 0", "0", "1 0");
    }

    @Test
    public void nestedLoopFoundBelowAnotherOne() {
        // Back edges of loops 1 and 3 come from the same node, while back edge of loop 0 comes from
        // the head of loop 3
        var loops = build(5, 0, 1, 0, 2, 1, 3, 3, 0, 3, 4, 4, 1, 4, 3);
        assertLoops(loops, "0", "1 0", "", "3 1 0", "3 1 0");
    }

    @Test
    public void crossEdgeIntoLoop() {
        var loops = build(3, 0, 1, 0, 2, 2, 1, 1, 0);
        assertLoops(loops, "0", "0", "0");
    }

    @Test
    public void unreachableNodesIgnored() {
        var loops = build(4, 0, 1, 1, 2, 2, 1, 3, 2, 3, 3);
        assertLoops(loops, "", "1", "1", "");
    }

    private static LoopGraph build(int size, int... edges) {
        var builder = new GraphBuilder(size);
        for (var i = 0; i < edges.length; i += 2) {
            builder.addEdge(edges[i], edges[i + 1]);
        }
        return new LoopGraph(builder.build());
    }

    private static void assertLoops(LoopGraph graph, String... expected) {
        var actual = new String[graph.size()];
        for (var node = 0; node < graph.size(); ++node) {
            var sb = new StringBuilder();
            for (var loop = graph.loopAt(node); loop != null; loop = loop.getParent()) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(loop.getHead());
            }
            actual[node] = sb.toString();
        }
        assertEquals(Arrays.asList(expected), Arrays.asList(actual));
    }
}
