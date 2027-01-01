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

import static org.teavm.dependency.AbstractInstructionAnalyzer.MONITOR_ENTER_METHOD;
import static org.teavm.dependency.AbstractInstructionAnalyzer.MONITOR_ENTER_SYNC_METHOD;
import static org.teavm.dependency.AbstractInstructionAnalyzer.MONITOR_EXIT_METHOD;
import static org.teavm.dependency.AbstractInstructionAnalyzer.MONITOR_EXIT_SYNC_METHOD;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.teavm.model.AccessLevel;
import org.teavm.model.BasicBlockReader;
import org.teavm.model.CallLocation;
import org.teavm.model.ClassHierarchy;
import org.teavm.model.ClassReader;
import org.teavm.model.ElementModifier;
import org.teavm.model.FieldReference;
import org.teavm.model.IncomingReader;
import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodHolder;
import org.teavm.model.MethodReader;
import org.teavm.model.MethodReference;
import org.teavm.model.PhiReader;
import org.teavm.model.Program;
import org.teavm.model.TryCatchBlockReader;
import org.teavm.model.ValueType;
import org.teavm.model.VariableReader;
import org.teavm.model.instructions.ArrayElementType;
import org.teavm.model.instructions.BinaryOperation;
import org.teavm.model.instructions.InvocationType;
import org.teavm.model.instructions.NumericOperandType;
import org.teavm.model.text.ListingBuilder;

class DependencyGraphBuilder {
    private static final MethodDescriptor GET_CLASS = new MethodDescriptor("getClass", Class.class);
    private DependencyAnalyzer dependencyAnalyzer;
    private DependencyNode[] nodes;
    private DependencyNode resultNode;
    private Program program;
    private DefaultCallGraphNode caller;
    private ExceptionConsumer currentExceptionConsumer;

    DependencyGraphBuilder(DependencyAnalyzer dependencyAnalyzer) {
        this.dependencyAnalyzer = dependencyAnalyzer;
    }

    public void buildGraph(MethodDependency dep) {
        caller = dependencyAnalyzer.callGraph.getNode(dep.getReference());
        MethodHolder method = dep.method;
        if (method.getProgram() == null || method.getProgram().basicBlockCount() == 0) {
            return;
        }
        program = method.getProgram();
        resultNode = dep.getResult();

        if (DependencyAnalyzer.shouldLog) {
            System.out.println("Method reached: " + method.getReference());
            System.out.print(new ListingBuilder().buildListing(program, "    "));
            System.out.println();
        }

        var parameterNodes = dep.getVariables();
        var ref = method.getReference();
        nodes = new DependencyNode[program.variableCount()];
        for (var i = 0; i < nodes.length; ++i) {
            if (i < parameterNodes.length) {
                nodes[i] = parameterNodes[i];
                continue;
            }
            nodes[i] = dependencyAnalyzer.createNode();
            nodes[i].method = ref;
            if (DependencyAnalyzer.shouldTag) {
                nodes[i].setTag(ref + ":" + i);
            }
        }
        dep.setVariables(nodes);

        reader.setCaller(caller.getMethod());
        var branchAnalyzer = new TypeBasedDependencyBranchAnalyzer();
        if (branchAnalyzer.find(program)) {
            handleBranch(dep, branchAnalyzer.root);
        } else {
            for (int i = 0; i < program.basicBlockCount(); ++i) {
                handleBlock(dep, i);
            }
        }

        if (method.hasModifier(ElementModifier.SYNCHRONIZED)) {
            List<DependencyNode> syncNodes = new ArrayList<>();

            MethodDependency methodDep;
            if (dependencyAnalyzer.asyncSupported) {
                methodDep = dependencyAnalyzer.linkMethod(MONITOR_ENTER_METHOD);
                syncNodes.add(methodDep.getVariable(1));
                methodDep.use();
            }

            methodDep = dependencyAnalyzer.linkMethod(MONITOR_ENTER_SYNC_METHOD);
            syncNodes.add(methodDep.getVariable(1));
            methodDep.use();

            if (dependencyAnalyzer.asyncSupported) {
                methodDep = dependencyAnalyzer.linkMethod(MONITOR_EXIT_METHOD);
                syncNodes.add(methodDep.getVariable(1));
                methodDep.use();
            }

            methodDep = dependencyAnalyzer.linkMethod(MONITOR_EXIT_SYNC_METHOD);
            syncNodes.add(methodDep.getVariable(1));
            methodDep.use();

            if (method.hasModifier(ElementModifier.STATIC)) {
                var classType = dependencyAnalyzer.getClassLiteralType(ValueType.object(
                        methodDep.getMethod().getOwnerName()));
                for (var node : syncNodes) {
                    node.propagate(classType);
                }
            } else {
                for (DependencyNode node : syncNodes) {
                    nodes[0].connect(node);
                }
            }
        }
    }

    private void handleBranch(MethodDependency dep, TypeBasedBranch branch) {
        for (var cursor : branch.basicBlocks) {
            handleBlock(dep, cursor.value);
        }
        for (var nested : branch.nestedBranches) {
            var filter = dependencyAnalyzer.getSuperClassFilter(nested.filterType);
            nodes[nested.variable].addConsumer(new DependencyConsumer() {
                boolean activated;

                @Override
                public void consume(DependencyType type) {
                    if (!activated && filter.match(type)) {
                        activated = true;
                        handleBranch(dep, nested);
                    }
                }
            });
        }
    }

    private void handleBlock(MethodDependency dep, int index) {
        BasicBlockReader block = program.basicBlockAt(index);
        currentExceptionConsumer = createExceptionConsumer(dep, block);
        block.readAllInstructions(reader);

        for (PhiReader phi : block.readPhis()) {
            DependencyNode receiverNode = nodes[phi.getReceiver().getIndex()];
            for (IncomingReader incoming : phi.readIncomings()) {
                DependencyNode incomingNode = nodes[incoming.getValue().getIndex()];
                if (incomingNode != null && receiverNode != null) {
                    incomingNode.connect(receiverNode);
                }
            }
        }

        for (TryCatchBlockReader tryCatch : block.readTryCatchBlocks()) {
            if (tryCatch.getExceptionType() != null) {
                dependencyAnalyzer.linkClass(tryCatch.getExceptionType());
            }
        }
    }

    private ExceptionConsumer createExceptionConsumer(MethodDependency methodDep, BasicBlockReader block) {
        List<? extends TryCatchBlockReader> tryCatchBlocks = block.readTryCatchBlocks();
        ClassReader[] exceptions = new ClassReader[tryCatchBlocks.size()];
        DependencyNode[] vars = new DependencyNode[tryCatchBlocks.size()];
        for (int i = 0; i < tryCatchBlocks.size(); ++i) {
            TryCatchBlockReader tryCatch = tryCatchBlocks.get(i);
            if (tryCatch.getExceptionType() != null) {
                exceptions[i] = dependencyAnalyzer.getClassSource().get(tryCatch.getExceptionType());
            }
            if (tryCatch.getHandler().getExceptionVariable() != null) {
                vars[i] = methodDep.getVariable(tryCatch.getHandler().getExceptionVariable().getIndex());
            }
        }
        return new ExceptionConsumer(dependencyAnalyzer, exceptions, vars, methodDep);
    }

    static class ExceptionConsumer implements DependencyConsumer {
        private DependencyAnalyzer analyzer;
        private ClassReader[] exceptions;
        private DependencyNode[] vars;
        private MethodDependency method;

        ExceptionConsumer(DependencyAnalyzer analyzer, ClassReader[] exceptions, DependencyNode[] vars,
                MethodDependency method) {
            this.analyzer = analyzer;
            this.exceptions = exceptions;
            this.vars = vars;
            this.method = method;
        }

        @Override
        public void consume(DependencyType type) {
            ClassHierarchy hierarchy = analyzer.getClassHierarchy();
            for (int i = 0; i < exceptions.length; ++i) {
                if (exceptions[i] == null || hierarchy.isSuperType(ValueType.object(exceptions[i].getName()),
                        type.getValueType(), false)) {
                    if (vars[i] != null) {
                        vars[i].propagate(type);
                    }
                    return;
                }
            }
            method.getThrown().propagate(type);
        }
    }

    private AbstractInstructionAnalyzer reader = new AbstractInstructionAnalyzer() {
        @Override
        public void assign(VariableReader receiver, VariableReader assignee) {
            DependencyNode valueNode = nodes[assignee.getIndex()];
            DependencyNode receiverNode = nodes[receiver.getIndex()];
            if (valueNode != null && receiverNode != null) {
                valueNode.connect(receiverNode);
            }
        }

        @Override
        public void cast(VariableReader receiver, VariableReader value, ValueType targetType, boolean weak) {
            super.cast(receiver, value, targetType, weak);
            if (!weak) {
                currentExceptionConsumer.consume(dependencyAnalyzer.getHeapObjectType("java.lang.ClassCastException"));
            }
            DependencyNode valueNode = nodes[value.getIndex()];
            DependencyNode receiverNode = nodes[receiver.getIndex()];
            if (receiverNode != null) {
                receiverNode.typeFilter = targetType;
            }
            if (valueNode != null && receiverNode != null) {
                valueNode.connect(receiverNode);
            }
        }

        @Override
        public void exit(VariableReader valueToReturn) {
            if (valueToReturn != null) {
                DependencyNode node = nodes[valueToReturn.getIndex()];
                if (node != null) {
                    node.connect(resultNode);
                }
            }
        }

        @Override
        public void raise(VariableReader exception) {
            nodes[exception.getIndex()].addConsumer(currentExceptionConsumer);
            consumeNullPointer(exception);
        }

        @Override
        public void getField(VariableReader receiver, VariableReader instance, FieldReference field,
                ValueType fieldType) {
            super.getField(receiver, instance, field, fieldType);
            consumeNullPointer(instance);
        }

        @Override
        public void putField(VariableReader instance, FieldReference field, VariableReader value,
                ValueType fieldType) {
            super.putField(instance, field, value, fieldType);
            consumeNullPointer(instance);
        }

        @Override
        public void invoke(VariableReader receiver, VariableReader instance, MethodReference method,
                List<? extends VariableReader> arguments, InvocationType type) {
            super.invoke(receiver, instance, method, arguments, type);
            consumeNullPointer(instance);
        }

        @Override
        public void monitorEnter(VariableReader objectRef) {
            super.monitorEnter(objectRef);
            consumeNullPointer(objectRef);
        }

        @Override
        public void monitorExit(VariableReader objectRef) {
            super.monitorExit(objectRef);
            consumeNullPointer(objectRef);
        }

        // Covers the instructions NullCheckInsertion guards, so their exceptions reach handlers and callers.
        // NullCheckInsertion treats variable 0, the receiver, as non-null.
        private void consumeNullPointer(VariableReader value) {
            if (dependencyAnalyzer.nullChecked && value != null && value.getIndex() != 0) {
                currentExceptionConsumer.consume(dependencyAnalyzer.getHeapObjectType(
                        NullPointerException.class.getName()));
            }
        }

        @Override
        public void unwrapArray(VariableReader receiver, VariableReader array, ArrayElementType elementType) {
            consumeNullPointer(array);
            DependencyNode arrayNode = nodes[array.getIndex()];
            DependencyNode receiverNode = nodes[receiver.getIndex()];
            if (arrayNode != null && receiverNode != null) {
                arrayNode.connect(receiverNode);
            }
        }

        @Override
        public void cloneArray(VariableReader receiver, VariableReader array) {
            consumeNullPointer(array);
            DependencyNode arrayNode = getNode(array);
            DependencyNode receiverNode = getNode(receiver);
            if (arrayNode != null && receiverNode != null) {
                var clonedArrays = new HashMap<ValueType.Array, DependencyType.HeapArray>();
                arrayNode.addConsumer(type -> {
                    if (type instanceof DependencyType.HeapArray srcArray) {
                        var destArray = clonedArrays.computeIfAbsent(srcArray.getValueType(),
                                t -> dependencyAnalyzer.createHeapArrayType(t.getItemType()));
                        srcArray.getItemNode().connect(destArray.getItemNode());
                        receiverNode.propagate(destArray);
                    }
                });
            }
            MethodDependency cloneDep = getAnalyzer().linkMethod(CLONE_METHOD);
            cloneDep.addLocation(getCallLocation());
            if (arrayNode != null) {
                arrayNode.connect(cloneDep.getVariable(0));
            }
            cloneDep.use();
        }

        @Override
        public void getElement(VariableReader receiver, VariableReader array, VariableReader index,
                ArrayElementType type) {
            super.getElement(receiver, array, index, type);
            if (dependencyAnalyzer.arrayBoundsChecked) {
                consumeArrayIndexOutOfBounds();
            }
            if (isPrimitive(type)) {
                return;
            }
            DependencyNode arrayNode = nodes[array.getIndex()];
            DependencyNode receiverNode = nodes[receiver.getIndex()];
            if (arrayNode != null && receiverNode != null && type == ArrayElementType.OBJECT) {
                arrayNode.readArrayItems(receiverNode);
            }
        }

        @Override
        public void putElement(VariableReader array, VariableReader index, VariableReader value,
                ArrayElementType type) {
            super.putElement(array, index, value, type);
            if (dependencyAnalyzer.arrayBoundsChecked) {
                consumeArrayIndexOutOfBounds();
            }
            if (isPrimitive(type)) {
                return;
            }
            DependencyNode valueNode = nodes[value.getIndex()];
            DependencyNode arrayNode = nodes[array.getIndex()];
            if (valueNode != null && arrayNode != null && type == ArrayElementType.OBJECT) {
                arrayNode.writeArrayItems(valueNode);
            }
        }

        @Override
        public void boundCheck(VariableReader receiver, VariableReader index, VariableReader array,
                boolean lower) {
            super.boundCheck(receiver, index, array, lower);
            consumeArrayIndexOutOfBounds();
        }

        private void consumeArrayIndexOutOfBounds() {
            currentExceptionConsumer.consume(dependencyAnalyzer.getHeapObjectType(
                    ArrayIndexOutOfBoundsException.class.getName()));
        }

        @Override
        public void binary(BinaryOperation op, VariableReader receiver, VariableReader first,
                VariableReader second, NumericOperandType type) {
            super.binary(op, receiver, first, second, type);
            if (isCheckedDivision(op, type)) {
                currentExceptionConsumer.consume(dependencyAnalyzer.getHeapObjectType(
                        ArithmeticException.class.getName()));
            }
        }

        private boolean isCheckedDivision(BinaryOperation op, NumericOperandType type) {
            switch (op) {
                case DIVIDE_CHECKED:
                case MODULO_CHECKED:
                    return true;
                case DIVIDE:
                case MODULO:
                    return dependencyAnalyzer.divisionChecked
                            && (type == NumericOperandType.INT || type == NumericOperandType.LONG);
                default:
                    return false;
            }
        }

        private boolean isPrimitive(ArrayElementType type) {
            return type != ArrayElementType.OBJECT;
        }

        @Override
        protected void invokeSpecial(VariableReader receiver, VariableReader instance, MethodReference method,
                List<? extends VariableReader> arguments) {
            if (handleSpecialMethod(receiver, instance, method)) {
                return;
            }

            CallLocation callLocation = getCallLocation();
            if (instance == null) {
                dependencyAnalyzer.linkClass(method.getClassName()).initClass(callLocation);
            } else {
                dependencyAnalyzer.linkClass(method.getClassName());
            }
            MethodDependency methodDep = dependencyAnalyzer.linkMethod(method);
            methodDep.addLocation(callLocation);
            methodDep.use(false);
            if (methodDep.isMissing()) {
                return;
            }
            DependencyNode[] targetParams = methodDep.getVariables();
            for (int i = 0; i < arguments.size(); ++i) {
                DependencyNode value = nodes[arguments.get(i).getIndex()];
                DependencyNode param = targetParams[i + 1];
                if (value != null && param != null) {
                    value.connect(param);
                }
            }
            if (instance != null) {
                nodes[instance.getIndex()].connect(targetParams[0]);
            }
            if (methodDep.getResult() != null && receiver != null) {
                DependencyNode receiverNode = nodes[receiver.getIndex()];
                if (methodDep.getResult() != null && receiverNode != null) {
                    methodDep.getResult().connect(receiverNode);
                }
            }
            methodDep.getThrown().addConsumer(currentExceptionConsumer);
            initClass(method.getClassName());
        }

        @Override
        protected void invokeVirtual(VariableReader receiver, VariableReader instance, MethodReference method,
                List<? extends VariableReader> arguments) {
            ClassReader cls = dependencyAnalyzer.getClassSource().get(method.getClassName());
            if (cls != null) {
                MethodReader methodHolder = cls.getMethod(method.getDescriptor());
                if (methodHolder != null && methodHolder.getLevel() == AccessLevel.PRIVATE) {
                    invokeSpecial(receiver, instance, method, arguments);
                    return;
                }
            }

            if (handleSpecialMethod(receiver, instance, method)) {
                return;
            }

            DependencyNode[] actualArgs = new DependencyNode[arguments.size() + 1];
            for (int i = 0; i < arguments.size(); ++i) {
                actualArgs[i + 1] = nodes[arguments.get(i).getIndex()];
            }
            actualArgs[0] = getNode(instance);
            DependencyConsumer listener = new VirtualCallConsumer(
                    method.getClassName(), method.getDescriptor(), dependencyAnalyzer, actualArgs,
                    receiver != null ? getNode(receiver) : null, getCallLocation(),
                    currentExceptionConsumer);
            getNode(instance).addConsumer(listener);

            dependencyAnalyzer.getClassSource().overriddenMethods(method).forEach(methodImpl -> {
                dependencyAnalyzer.linkMethod(methodImpl.getReference()).addLocation(getCallLocation());
            });
        }

        private boolean handleSpecialMethod(VariableReader receiver, VariableReader instance, MethodReference method) {
            if (method.getDescriptor().equals(GET_CLASS)) {
                invokeGetClass(receiver, instance);
                return true;
            } else if (method.getClassName().equals("java.lang.Class")) {
                switch (method.getName()) {
                    case "getComponentType":
                        invokeGetComponentType(receiver, instance, method);
                        return true;
                    case "getSuperclass":
                        invokeGetSuperclass(receiver, instance, method);
                        return true;
                    case "getInterfaces":
                        invokeGetInterfaces(receiver, instance, method);
                        return true;
                }
            }
            return false;
        }

        private void invokeGetClass(VariableReader receiver, VariableReader instance) {
            MethodDependency getClassDep = dependencyAnalyzer.linkMethod("java.lang.Object", GET_CLASS);
            getClassDep.addLocation(getCallLocation());
            getNode(instance).addConsumer(t -> {
                getClassDep.getVariable(0).propagate(t);
                if (receiver != null) {
                    getNode(receiver).propagate(dependencyAnalyzer.getClassLiteralType(t.getValueType()));
                }
            });
            getClassDep.use();
        }

        private void invokeGetComponentType(VariableReader receiver, VariableReader instance,
                MethodReference methodReference) {
            MethodDependency methodDep = dependencyAnalyzer.linkMethod(methodReference);
            methodDep.use();

            DependencyNode instanceNode = getNode(instance);
            var receiverNode = receiver != null ? getNode(receiver) : null;
            instanceNode.addClassLiteralConsumer(type -> {
                if (!(type instanceof ValueType.Array arrayType)) {
                    return;
                }
                if (receiverNode != null) {
                    dependencyAnalyzer.propagateComponentType(arrayType, receiverNode);
                }

                methodDep.getVariable(0).propagate(dependencyAnalyzer.getClassLiteralType(type));
            });
        }

        private void invokeGetSuperclass(VariableReader receiver, VariableReader instance,
                MethodReference methodReference) {
            MethodDependency methodDep = dependencyAnalyzer.linkMethod(methodReference);
            methodDep.use();

            DependencyNode instanceNode = getNode(instance);
            var receiverNode = receiver != null ? getNode(receiver) : null;
            instanceNode.addClassLiteralConsumer(type -> {
                if (receiverNode != null) {
                    dependencyAnalyzer.propagateSuperclass(type, receiverNode);
                }
                methodDep.getVariable(0).propagate(dependencyAnalyzer.getClassLiteralType(type));
            });
        }

        private void invokeGetInterfaces(VariableReader receiver, VariableReader instance,
                MethodReference methodReference) {
            MethodDependency methodDep = dependencyAnalyzer.linkMethod(methodReference);
            methodDep.use();

            DependencyNode instanceNode = getNode(instance);
            var receiverNode = receiver != null ? getNode(receiver) : null;
            DependencyNode itemNode;
            if (receiverNode != null) {
                var array = dependencyAnalyzer.createHeapArrayType(ValueType.object("java.lang.Class"));
                receiverNode.propagate(array);
                itemNode = array.getItemNode();
            } else {
                itemNode = null;
            }
            instanceNode.addClassNameConsumer(className -> {
                if (itemNode != null) {
                    ClassReader cls = dependencyAnalyzer.getClassSource().get(className);
                    if (cls != null) {
                        for (String iface : cls.getInterfaces()) {
                            itemNode.propagate(dependencyAnalyzer.getClassLiteralType(iface));
                        }
                    }
                }

                methodDep.getVariable(0).propagate(dependencyAnalyzer.getClassLiteralType(className));
            });
        }

        @Override
        public void nullCheck(VariableReader receiver, VariableReader value) {
            super.nullCheck(receiver, value);
            currentExceptionConsumer.consume(dependencyAnalyzer.getHeapObjectType("java.lang.NullPointerException"));
        }

        @Override
        protected DependencyNode getNode(VariableReader variable) {
            return nodes[variable.getIndex()];
        }

        @Override
        protected DependencyAnalyzer getAnalyzer() {
            return dependencyAnalyzer;
        }
    };
}
