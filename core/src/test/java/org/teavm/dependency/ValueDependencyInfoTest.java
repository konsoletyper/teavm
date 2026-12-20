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
package org.teavm.dependency;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import org.junit.Test;
import org.teavm.common.ServiceRepository;
import org.teavm.diagnostics.AccumulationDiagnostics;
import org.teavm.model.ReferenceCache;
import org.teavm.model.ValueType;

public class ValueDependencyInfoTest {
    private static final ValueType CLASS = ValueType.object("java.lang.Class");
    private static final ValueType A = ValueType.object("A");
    private static final ValueType B = ValueType.object("B");

    private static PreciseDependencyAnalyzer createAnalyzer() {
        return new PreciseDependencyAnalyzer(name -> null, null, ValueDependencyInfoTest.class.getClassLoader(),
                new ServiceRepository() {
                    @Override
                    public <T> T getService(Class<T> type) {
                        return null;
                    }
                }, new AccumulationDiagnostics(), new ReferenceCache(), new String[0], Properties::new);
    }

    @Test
    public void emptyNode() {
        var node = createAnalyzer().createNode();
        assertEquals(0, node.getValues().length);
        assertEquals(0, node.getTypes().length);
        assertEquals(0, node.getClassLiterals().length);
        assertFalse(node.hasType(A));
        assertFalse(node.hasMoreTypesThan(0));
    }

    @Test
    public void countsEachRuntimeTypeOnce() {
        var analyzer = createAnalyzer();
        var values = List.of(
                analyzer.getHeapObjectType(A),
                analyzer.createHeapArrayType(A),
                analyzer.createHeapArrayType(A),
                analyzer.getClassLiteralType(A),
                analyzer.getClassLiteralType(B));
        var node = analyzer.createNode();
        values.forEach(node::propagate);
        analyzer.processDependencies();

        assertEquals(Set.copyOf(values), Set.of(node.getValues()));
        assertEquals(Set.of(A, ValueType.arrayOf(A), CLASS), Set.of(node.getTypes()));
        assertEquals(Set.of(A, B), Set.of(node.getClassLiterals()));
        assertTrue(node.hasMoreTypesThan(2));
        assertFalse(node.hasMoreTypesThan(3));
    }

    @Test
    public void classIsAlwaysLiteral() {
        var analyzer = createAnalyzer();
        assertThrows(IllegalArgumentException.class, () -> analyzer.getHeapObjectType(CLASS));
    }

    @Test
    public void hasType() {
        var analyzer = createAnalyzer();
        var node = analyzer.createNode();
        analyzer.getHeapObjectType(B);
        node.propagate(analyzer.getHeapObjectType(A));
        node.propagate(analyzer.createHeapArrayType(ValueType.INTEGER));
        analyzer.processDependencies();

        assertTrue(node.hasType(A));
        assertTrue(node.hasType(ValueType.arrayOf(ValueType.INTEGER)));
        assertFalse(node.hasType(B));
        assertFalse(node.hasType(ValueType.object("Unknown")));
        assertFalse(node.hasType(ValueType.arrayOf(A)));
        assertFalse(node.hasType(CLASS));

        var literalNode = analyzer.createNode();
        literalNode.propagate(analyzer.getClassLiteralType(B));
        analyzer.processDependencies();
        assertTrue(literalNode.hasType(CLASS));
        assertFalse(literalNode.hasType(B));
        assertArrayEquals(new ValueType[] { B }, literalNode.getClassLiterals());
    }
}
