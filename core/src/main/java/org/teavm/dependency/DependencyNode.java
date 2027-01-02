/*
 *  Copyright 2012 Alexey Andreev.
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

import com.carrotsearch.hppc.ObjectArrayList;
import com.carrotsearch.hppc.ObjectObjectHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.teavm.model.MethodReference;
import org.teavm.model.ValueType;

public class DependencyNode implements ValueDependencyInfo {
    DependencyAnalyzer analyzer;
    List<DependencyConsumer> consumers;
    int settledConsumerCount;
    TypeSet typeSet;
    TypeSet pendingTypeSet;
    ObjectObjectHashMap<DependencyNode, Transition> transitions;
    ObjectArrayList<Transition> transitionList;
    String tag;
    MethodReference method;
    ValueType typeFilter;
    private DependencyTypeFilter cachedTypeFilter;
    boolean scheduledAsStartNode;
    byte orderingState;
    int orderingIndex;
    boolean locked;

    DependencyNode(DependencyAnalyzer analyzer, ValueType typeFilter) {
        this.analyzer = analyzer;
        this.typeFilter = typeFilter;
        typeSet = analyzer.typeSets.empty();
    }

    public void propagate(DependencyType type) {
        if (typeSet != null && typeSet.hasType(type)) {
            return;
        }
        if (pendingTypeSet != null && pendingTypeSet.hasType(type)) {
            return;
        }
        if (!analyzer.filterType(type.getValueType())) {
            return;
        }
        addPendingTypes(analyzer.typeSets.ofSingle(type));
    }

    boolean addPendingTypes(TypeSet types) {
        if (types == null) {
            return false;
        }
        types = analyzer.typeSets.diff(types, typeSet);
        if (!types.hasAnyType()) {
            return false;
        }
        if (pendingTypeSet == null) {
            pendingTypeSet = types;
            pendingTypesAdded();
            return true;
        } else {
            var newTypeSet = analyzer.typeSets.union(pendingTypeSet, types);
            if (newTypeSet != pendingTypeSet) {
                pendingTypeSet = newTypeSet;
                pendingTypesAdded();
                return true;
            }
            return false;
        }
    }

    private void pendingTypesAdded() {
        if (isInCurrentGraph()) {
            if (orderingIndex <= analyzer.currentPropagationIndex) {
                analyzer.hasChangedDuringOrderedPropagation = true;
            }
        } else {
            analyzer.addStartNode(this);
        }
    }

    boolean isInCurrentGraph() {
        return orderingState == 2;
    }

    TypeSet takePendingTypes() {
        var types = pendingTypeSet;
        if (types == null) {
            return null;
        }
        pendingTypeSet = null;
        if (typeFilter == null) {
            return types;
        }

        var result = analyzer.typeSets.filter(types, getFilter());
        return result.hasAnyType() ? result : null;
    }

    void addPersistentTypes(TypeSet types) {
        if (types == null) {
            return;
        }
        typeSet = typeSet == null ? types : analyzer.typeSets.union(typeSet, types);
    }

    DependencyTypeFilter getFilter() {
        if (cachedTypeFilter == null) {
            if (typeFilter == null) {
                cachedTypeFilter = t -> true;
            } else {
                cachedTypeFilter = analyzer.getSuperClassFilter(typeFilter);
            }
        }
        return cachedTypeFilter;
    }

    void setFilter(DependencyTypeFilter filter) {
        cachedTypeFilter = filter;
    }

    public void addConsumer(DependencyConsumer consumer) {
        if (this.consumers == null) {
            this.consumers = new ArrayList<>(1);
        }
        if (this.consumers.contains(consumer)) {
            return;
        }
        this.consumers.add(consumer);
        if (typeSet == null && pendingTypeSet == null && settledConsumerCount == consumers.size() - 1) {
            settledConsumerCount = consumers.size();
        } else {
            analyzer.addStartNode(this);
        }
    }

    public void connect(DependencyNode node) {
        Objects.requireNonNull(node);
        if (this == node) {
            return;
        }
        if (transitions == null) {
            transitions = new ObjectObjectHashMap<>();
            transitionList = new ObjectArrayList<>();
        }
        if (transitions.containsKey(node)) {
            return;
        }

        var transition = new Transition(this, node);
        transitions.put(node, transition);
        transitionList.add(transition);
        if (DependencyAnalyzer.shouldLog) {
            System.out.println("Connecting " + tag + " to " + node.tag);
        }
        if (typeSet != null) {
            analyzer.addStartNode(this);
        }
    }

    public void addClassLiteralConsumer(Consumer<ValueType> consumer) {
        addConsumer(type -> {
            if (type instanceof DependencyType.ClassLiteral literal) {
                consumer.accept(literal.getClassType());
            }
        });
    }

    public void addClassNameConsumer(Consumer<String> consumer) {
        addClassLiteralConsumer(type -> {
            if (type instanceof ValueType.Object objectType) {
                consumer.accept(objectType.getClassName());
            }
        });
    }

    public void readArrayItems(DependencyNode target) {
        addConsumer(new ReadArrayItemsConsumer(target));
    }

    public void writeArrayItems(DependencyNode source) {
        addConsumer(new WriteArrayItemsConsumer(source));
    }

    public boolean hasType(DependencyType type) {
        return typeSet != null && typeSet.hasType(type);
    }

    @Override
    public boolean hasType(ValueType type) {
        return typeSet != null && typeSet.hasType(type);
    }

    @Override
    public DependencyType[] getValues() {
        if (typeSet == null) {
            return TypeSet.EMPTY_TYPES;
        }
        var result = new DependencyType[typeSet.typeCount()];
        var i = 0;
        for (var type : typeSet) {
            result[i++] = type;
        }
        return result;
    }

    @Override
    public ValueType[] getTypes() {
        return typeSet != null ? typeSet.getValueTypes() : new ValueType[0];
    }

    @Override
    public boolean hasMoreTypesThan(int limit) {
        return typeSet != null && typeSet.hasMoreValueTypesThan(limit);
    }

    @Override
    public ValueType[] getClassLiterals() {
        return typeSet != null ? typeSet.getClassLiterals() : new ValueType[0];
    }

    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag;
    }

    private static boolean isReferenceArray(DependencyType.HeapArray array) {
        return !(array.getValueType().getItemType() instanceof ValueType.Primitive);
    }

    private record ReadArrayItemsConsumer(DependencyNode target) implements DependencyConsumer {
        @Override
        public void consume(DependencyType type) {
            if (type instanceof DependencyType.HeapArray array && isReferenceArray(array)) {
                array.getItemNode().connect(target);
            }
        }
    }

    private record WriteArrayItemsConsumer(DependencyNode source) implements DependencyConsumer {
        @Override
        public void consume(DependencyType type) {
            if (type instanceof DependencyType.HeapArray array && isReferenceArray(array)) {
                source.connect(array.getItemNode());
            }
        }
    }
}
