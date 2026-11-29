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
package org.teavm.classlib.java.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.StringJoiner;
import org.junit.jupiter.api.Test;
import org.teavm.junit.TeaVMTest;

@TeaVMTest
public class StringJoinerTest {
    @Test
    public void simpleJoin() {
        assertEquals("", new StringJoiner(",").toString());
        assertEquals("foo", new StringJoiner(",").add("foo").toString());
        assertEquals("foo,bar", new StringJoiner(",").add("foo").add("bar").toString());
        assertEquals("foo,bar,baz", new StringJoiner(",").add("foo").add("bar").add("baz").toString());
    }
    
    @Test
    public void prefixSuffix() {
        assertEquals("()", new StringJoiner(",", "(", ")").toString());
        assertEquals("(foo)", new StringJoiner(",", "(", ")").add("foo").toString());
        assertEquals("(foo,bar)", new StringJoiner(",", "(", ")").add("foo").add("bar").toString());
        assertEquals("(foo,bar,baz)", new StringJoiner(",", "(", ")").add("foo").add("bar").add("baz").toString());
    }
    
    @Test
    public void length() {
        assertEquals(2, new StringJoiner(",", "(", ")").length());
        assertEquals(5, new StringJoiner(",", "(", ")").add("foo").length());
        assertEquals(9, new StringJoiner(",", "(", ")").add("foo").add("bar").length());
        assertEquals(13, new StringJoiner(",", "(", ")").add("foo").add("bar").add("baz").length());
    }
    
    @Test
    public void merge() {
        assertEquals("(Q:W)", new StringJoiner(",", "(", ")").merge(new StringJoiner(":", "[", "]").add("Q").add("W"))
                .toString());
        assertEquals("(foo,Q:W,bar)", new StringJoiner(",", "(", ")").add("foo")
                .merge(new StringJoiner(":", "[", "]").add("Q").add("W"))
                .add("bar")
                .toString());
        assertEquals("(foo,bar)", new StringJoiner(",", "(", ")").add("foo")
                .merge(new StringJoiner(":", "[", "]"))
                .add("bar")
                .toString());
        assertEquals("(foo,bar)", new StringJoiner(",", "(", ")").setEmptyValue("@").add("foo")
                .merge(new StringJoiner(":", "[", "]"))
                .add("bar")
                .toString());
    }
    
    @Test
    public void setEmptyValue() {
        assertEquals("@", new StringJoiner(",", "(", ")").setEmptyValue("@").toString());
        assertEquals("(foo)", new StringJoiner(",", "(", ")").setEmptyValue("@").add("foo").toString());
        assertEquals("(foo)", new StringJoiner(",", "(", ")").add("foo").setEmptyValue("@").toString());

        assertEquals(1, new StringJoiner(",", "(", ")").setEmptyValue("@").length());
        assertEquals(5, new StringJoiner(",", "(", ")").setEmptyValue("@").add("foo").length());
        assertEquals(5, new StringJoiner(",", "(", ")").add("foo").setEmptyValue("@").length());
    }
}
