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
package org.teavm.dependency;

import org.teavm.model.ValueType;

// Type is legacy name, will be renamed to DependencyValue (P2Value) later
public sealed abstract class DependencyType permits
        DependencyType.HeapObject,
        DependencyType.HeapArray,
        DependencyType.ClassLiteral {
    int index;

    DependencyType(int index) {
        this.index = index;
    }

    public abstract ValueType getValueType();

    public static final class HeapObject extends DependencyType {
        private ValueType valueType;

        HeapObject(int index, ValueType valueType) {
            super(index);
            this.valueType = valueType;
        }

        @Override
        public ValueType getValueType() {
            return valueType;
        }
    }

    public static final class HeapArray extends DependencyType {
        private ValueType.Array valueType;
        private DependencyAnalyzer analyzer;
        private DependencyNode itemNode;

        HeapArray(int index, ValueType.Array valueType, DependencyAnalyzer analyzer) {
            super(index);
            this.valueType = valueType;
            this.analyzer = analyzer;
        }

        @Override
        public ValueType.Array getValueType() {
            return valueType;
        }

        public DependencyNode getItemNode() {
            if (itemNode == null) {
                itemNode = analyzer.createArrayItemNode(valueType);
            }
            return itemNode;
        }
    }

    public static final class ClassLiteral extends DependencyType {
        private ValueType classType;

        ClassLiteral(int index, ValueType classType) {
            super(index);
            this.classType = classType;
        }

        @Override
        public ValueType getValueType() {
            return VALUE_TYPE;
        }

        public ValueType getClassType() {
            return classType;
        }

        private static final ValueType VALUE_TYPE = ValueType.object("java.lang.Class");
    }
}
