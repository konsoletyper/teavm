/*
 *  Copyright 2014 Alexey Andreev.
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
package org.teavm.classlib.java.lang.reflect;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.teavm.junit.EachTestCompiledSeparately;
import org.teavm.junit.TeaVMTest;

@TeaVMTest
@EachTestCompiledSeparately
public class ArrayTest {
    @Test
    public void createsNewInstance() {
        Object instance = Array.newInstance(Object.class, 10);
        assertEquals(Object[].class, instance.getClass());
        assertEquals(10, Array.getLength(instance));
    }

    @Test
    public void createsNewPrimitiveInstance() {
        Object instance = Array.newInstance(int.class, 15);
        assertEquals(int[].class, instance.getClass());
        assertEquals(15, Array.getLength(instance));
    }

    @Test
    public void getWorks() {
        var intArray = new int[] { 23, 42 };
        var stringArray = new String[] { "asd", "qwe" };
        var list = new ArrayList<>();
        copyToList(list, intArray);
        copyToList(list, stringArray);
        assertEquals(List.of(23, 42, "asd", "qwe"), list);
    }

    private void copyToList(List<Object> target, Object array) {
        var length = Array.getLength(array);
        for (var i = 0; i < length; ++i) {
            target.add(Array.get(array, i));
        }
    }

    @Test
    public void setWorks() {
        Object array = Array.newInstance(String.class, 2);
        Array.set(array, 0, "foo");
        Array.set(array, 1, "bar");
        assertArrayEquals(new String[] { "foo", "bar" }, (String[]) array);
    }

    @Test
    public void setPrimitiveWorks() {
        Object array = Array.newInstance(int.class, 2);
        Array.set(array, 0, 23);
        Array.set(array, 1, 42);
        assertArrayEquals(new int[] { 23, 42 }, (int[]) array);
    }

    @Test
    public void getArrayTypeDependency() {
        var cls = float[].class.getComponentType();
        var array = Array.newInstance(cls, 3);
        Array.set(array, 0, 1f);
        assertArrayEquals(new float[] { 1, 0, 0 }, (float[]) array, 0.1f);
    }

    @Test
    public void dynamicallyCreatedArrayClassesSurviveCollection() {
        // None of these array classes are referenced statically. On 32-bit C
        // targets, consecutive dynamic class entries must retain all pointer bits.
        Class<?>[] components = { String.class, Integer.class, Long.class, ArrayList.class };
        Object[] arrays = new Object[components.length];
        for (int i = 0; i < components.length; ++i) {
            arrays[i] = Array.newInstance(components[i], 37 + i);
        }
        System.gc();
        for (int i = 0; i < components.length; ++i) {
            assertEquals(37 + i, Array.getLength(arrays[i]));
            assertEquals(components[i], arrays[i].getClass().getComponentType());
        }
    }

    @Test
    public void createsDeepArray() {
        var array = (Shape[][][][]) Array.newInstance(Shape[][][].class, 1);
        array[0] = new Shape[][][] { { { new Square() } } };
        assertEquals("square", array[0][0][0][0].name());
        assertEquals(Shape[][][][].class, array.getClass());
    }

    @Test
    public void growsArrayDegreeInLoop() {
        Object array = new Shape[] { new Circle() };
        for (var i = 0; i < 6; ++i) {
            var next = Array.newInstance(array.getClass(), 1);
            Array.set(next, 0, array);
            array = next;
        }
        assertEquals(Shape[][][][][][][].class, array.getClass());
        assertEquals("circle", ((Shape[][][][][][][]) array)[0][0][0][0][0][0][0].name());
        while (array instanceof Object[]) {
            array = ((Object[]) array)[0];
        }
        assertEquals("circle", ((Shape) array).name());
    }

    @Test
    public void readsItemsOfDeepArrayCreatedByInstruction() {
        var array = new Shape[1][1][1][1][1][1];
        array[0][0][0][0][0][0] = new Triangle();
        assertEquals("triangle", array[0][0][0][0][0][0].name());
        var copy = array.clone();
        assertEquals("triangle", copy[0][0][0][0][0][0].name());
    }

    @Test
    public void castsDeepArrays() {
        Object array = Array.newInstance(String[][][][].class, 1);
        assertTrue(castFails(() -> {
            var result = (String[][][][]) array;
            return result.length;
        }));
        assertFalse(castFails(() -> ((String[][][][][]) array).length));
        assertFalse(castFails(() -> ((Object[][][][]) array).length));

        Object intArray = new int[1][1][1][1][1];
        assertFalse(castFails(() -> ((Object[][][][]) intArray).length));
        assertTrue(castFails(() -> ((Object[][][][][]) intArray).length));

        Object deeperArray = Array.newInstance(array.getClass(), 1);
        assertFalse(castFails(() -> ((String[][][][][][]) deeperArray).length));
    }

    @Test
    public void getsComponentTypeOfDeepArray() {
        Class<?> cls = new Shape[0][][][][][].getClass();
        for (var i = 0; i < 2; ++i) {
            cls = cls.getComponentType();
        }
        assertEquals(Shape[][][][].class, cls);
        var array = (Object[]) Array.newInstance(cls, 1);
        array[0] = new Shape[][][][] { { { { new Hexagon() } } } };
        assertEquals("hexagon", ((Shape[][][][][]) array)[0][0][0][0][0].name());
        assertEquals(Shape[][][][][].class, array.getClass());
    }

    private static boolean castFails(Supplier<Integer> cast) {
        try {
            assertEquals(1, cast.get());
            return false;
        } catch (ClassCastException e) {
            return true;
        }
    }

    interface Shape {
        String name();
    }

    static class Square implements Shape {
        @Override
        public String name() {
            return "square";
        }
    }

    static class Circle implements Shape {
        @Override
        public String name() {
            return "circle";
        }
    }

    static class Triangle implements Shape {
        @Override
        public String name() {
            return "triangle";
        }
    }

    static class Hexagon implements Shape {
        @Override
        public String name() {
            return "hexagon";
        }
    }
}
