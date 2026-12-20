/*
 *  Copyright 2026 Jelle De Loecker.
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
import static org.junit.Assert.assertTrue;
import java.util.Properties;
import org.junit.Test;
import org.teavm.common.ServiceRepository;
import org.teavm.diagnostics.AccumulationDiagnostics;
import org.teavm.model.ReferenceCache;
import org.teavm.model.ValueType;

public class SuperArrayFilterTest {
    private static PreciseDependencyAnalyzer createAnalyzer() {
        return new PreciseDependencyAnalyzer(name -> null, null, SuperArrayFilterTest.class.getClassLoader(),
                new ServiceRepository() {
                    @Override
                    public <T> T getService(Class<T> type) {
                        return null;
                    }
                }, new AccumulationDiagnostics(), new ReferenceCache(), new String[0], Properties::new);
    }

    @Test
    public void arrayOfPrimitiveArraysPassesFromLargeTypeSet() {
        var analyzer = createAnalyzer();
        var intArray = ValueType.arrayOf(ValueType.INTEGER);
        var intArrayArray = ValueType.arrayOf(intArray);

        var source = analyzer.createNode();
        for (int i = 0; i < 20; ++i) {
            source.propagate(analyzer.getHeapObjectType("T" + i));
        }
        source.propagate(analyzer.createHeapArrayType(ValueType.INTEGER));
        source.propagate(analyzer.createHeapArrayType(intArray));

        var target = analyzer.createNode(intArrayArray);
        source.connect(target);
        analyzer.processDependencies();

        assertArrayEquals(new ValueType[] { intArrayArray }, target.getTypes());
    }

    @Test
    public void deepArraysAreNotDistinguishedByDegree() {
        var analyzer = createAnalyzer();
        var array = analyzer.createHeapArrayType(arrayOf(ValueType.INTEGER, 6));
        assertEquals(arrayOf(ValueType.INTEGER, 4), array.getValueType());

        assertTrue(matches(analyzer, arrayOf(ValueType.INTEGER, 4), array));
        assertTrue(matches(analyzer, arrayOf(ValueType.INTEGER, 9), array));
        assertTrue(matches(analyzer, arrayOf(ValueType.object("java.lang.Object"), 3), array));
        assertTrue(matches(analyzer, arrayOf(ValueType.object("java.lang.Object"), 4), array));
        assertFalse(matches(analyzer, arrayOf(ValueType.INTEGER, 3), array));
        assertFalse(matches(analyzer, arrayOf(ValueType.LONG, 4), array));

        var shallowArray = analyzer.createHeapArrayType(arrayOf(ValueType.INTEGER, 2));
        assertFalse(matches(analyzer, arrayOf(ValueType.INTEGER, 4), shallowArray));

        array.getItemNode().propagate(array);
        array.getItemNode().propagate(shallowArray);
        array.getItemNode().propagate(analyzer.createHeapArrayType(ValueType.INTEGER));
        analyzer.processDependencies();
        assertArrayEquals(new DependencyType[] { array, shallowArray }, array.getItemNode().getValues());
    }

    private static boolean matches(DependencyAnalyzer analyzer, ValueType filter, DependencyType type) {
        return analyzer.getSuperClassFilter(filter).match(type);
    }

    private static ValueType arrayOf(ValueType type, int degree) {
        for (var i = 0; i < degree; ++i) {
            type = ValueType.arrayOf(type);
        }
        return type;
    }
}
