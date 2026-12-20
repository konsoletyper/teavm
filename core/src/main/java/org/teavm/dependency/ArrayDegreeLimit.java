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

import org.teavm.model.ClassHierarchy;
import org.teavm.model.ValueType;

/**
 * Dependency analysis does not distinguish arrays by degree starting from {@link #MAX_DEGREE}:
 * array type of this degree represents all arrays of this or greater degree.
 */
public final class ArrayDegreeLimit {
    public static final int MAX_DEGREE = 4;

    private ArrayDegreeLimit() {
    }

    public static ValueType apply(ValueType type) {
        for (var excess = degree(type) - MAX_DEGREE; excess > 0; --excess) {
            type = ((ValueType.Array) type).getItemType();
        }
        return type;
    }

    public static boolean isReached(ValueType type) {
        return degree(type) >= MAX_DEGREE;
    }

    /**
     * Checks whether any of the types, represented by {@code type}, is a subtype of {@code superType}.
     * Both types must reach the limit.
     */
    public static boolean canBeSubtype(ClassHierarchy hierarchy, ValueType superType, ValueType type) {
        var superBase = baseType(superType);
        return superBase.isObject("java.lang.Object") || superBase.isObject("java.lang.Cloneable")
                || superBase.isObject("java.io.Serializable")
                || hierarchy.isSuperType(superBase, baseType(type), false);
    }

    private static int degree(ValueType type) {
        var result = 0;
        while (type instanceof ValueType.Array array) {
            type = array.getItemType();
            ++result;
        }
        return result;
    }

    private static ValueType baseType(ValueType type) {
        while (type instanceof ValueType.Array array) {
            type = array.getItemType();
        }
        return type;
    }
}
