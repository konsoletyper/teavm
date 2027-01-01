/*
 *  Copyright 2018 Alexey Andreev.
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.Supplier;
import org.objectweb.asm.tree.ClassNode;
import org.teavm.cache.IncrementalDependencyProvider;
import org.teavm.cache.IncrementalDependencyRegistration;
import org.teavm.callgraph.CallGraph;
import org.teavm.common.CachedFunction;
import org.teavm.common.ServiceRepository;
import org.teavm.diagnostics.Diagnostics;
import org.teavm.extension.ExtensionEnvironmentImpl;
import org.teavm.interop.PlatformMarker;
import org.teavm.model.AnnotationReader;
import org.teavm.model.CallLocation;
import org.teavm.model.ClassHierarchy;
import org.teavm.model.ClassHolder;
import org.teavm.model.ClassHolderTransformer;
import org.teavm.model.ClassReader;
import org.teavm.model.ClassReaderSource;
import org.teavm.model.ElementModifier;
import org.teavm.model.FieldReader;
import org.teavm.model.FieldReference;
import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodHolder;
import org.teavm.model.MethodReader;
import org.teavm.model.MethodReference;
import org.teavm.model.Program;
import org.teavm.model.ReferenceCache;
import org.teavm.model.ValueType;
import org.teavm.model.optimization.UnreachableBasicBlockEliminator;
import org.teavm.model.util.ModelUtils;
import org.teavm.model.util.ProgramUtils;
import org.teavm.parsing.Parser;
import org.teavm.parsing.resource.ResourceProvider;
import org.teavm.vm.spi.ClassFilter;
import org.teavm.vm.spi.ClassFilterContext;

public abstract class DependencyAnalyzer implements DependencyInfo {
    private static final MethodDescriptor CLINIT_METHOD = new MethodDescriptor("<clinit>", void.class);
    static final boolean shouldLog = System.getProperty("org.teavm.logDependencies", "false").equals("true");
    static final boolean shouldTag = System.getProperty("org.teavm.tagDependencies", "false").equals("true")
            || shouldLog;
    static final boolean dependencyReport = System.getProperty("org.teavm.dependencyReport", "false").equals("true");
    private int classNameSuffix;
    private ClassReaderSource unprocessedClassSource;
    private ResourceProvider resourceProvider;
    private DependencyClassSource classSource;
    ClassReaderSource agentClassSource;
    private ClassLoader classLoader;
    private Map<String, Map<MethodDescriptor, Optional<MethodHolder>>> methodReaderCache = new HashMap<>(1000, 0.5f);
    private Map<MethodReference, MethodDependency> implementationCache = new HashMap<>();
    private Map<String, Map<MethodDescriptor, MethodDependency>> methodCache = new HashMap<>();
    private Set<MethodReference> reachedMethods = new LinkedHashSet<>();
    private Set<MethodReference> readonlyReachedMethods = Collections.unmodifiableSet(reachedMethods);
    private CachedFunction<FieldReference, FieldDependency> fieldCache;
    private CachedFunction<String, ClassDependency> classCache;
    private List<DependencyListener> listeners = new ArrayList<>();
    private ServiceRepository services;
    List<DependencyType> types = new ArrayList<>();
    private Map<ValueType, DependencyType.HeapObject> objectTypeMap = new HashMap<>();
    private Map<ValueType, DependencyType.ClassLiteral> classLiteralTypeMap = new HashMap<>();
    private Diagnostics diagnostics;
    DefaultCallGraph callGraph = new DefaultCallGraph();
    private DependencyAgent agent;
    Map<MethodReference, DependencyPlugin> dependencyPlugins = new HashMap<>();
    private boolean completing;
    private Map<ValueType, DependencyTypeFilter> superClassFilters = new HashMap<>();
    private List<DependencyNode> allNodes = new ArrayList<>();
    private ClassHierarchy classHierarchy;
    private ArrayDeque<Runnable> deferredTasks = new ArrayDeque<>();
    IncrementalCache incrementalCache = new IncrementalCache();
    boolean asyncSupported;
    boolean arrayBoundsChecked;
    boolean nullChecked;
    boolean divisionChecked;
    private ReferenceCache referenceCache;
    private Set<String> generatedClassNames = new HashSet<>();
    private List<ClassFilter> classFilters = new ArrayList<>();
    private boolean fixedPointReached;
    private List<DependencyNode> orderedNodes = new ArrayList<>();
    private List<DependencyNode> startNodesInCurrentTurn = new ArrayList<>();
    private List<DependencyNode> nextStartNodes = new ArrayList<>();
    private DependencyAnalyzerInterruptor interruptor;
    private boolean interrupted;
    private ExtensionEnvironmentImpl extensionEnv;

    DependencyAnalyzer(ClassReaderSource classSource, ResourceProvider resourceProvider, ClassLoader classLoader,
            ServiceRepository services, Diagnostics diagnostics, ReferenceCache referenceCache,
            String[] platformTags, Supplier<Properties> properties) {
        this.unprocessedClassSource = classSource;
        this.resourceProvider = resourceProvider;
        this.diagnostics = diagnostics;
        this.referenceCache = referenceCache;
        agent = new DependencyAgent(this);
        this.classSource = new DependencyClassSource(agent, classSource, diagnostics, incrementalCache, platformTags);
        agentClassSource = this.classSource;
        classHierarchy = new ClassHierarchy(this.classSource);
        this.classLoader = classLoader;
        this.services = services;
        fieldCache = new CachedFunction<>(preimage -> {
            var field = this.classSource.getReferenceResolver().resolve(preimage);
            if (field != null && !field.getReference().equals(preimage)) {
                return fieldCache.apply(field.getReference());
            }
            FieldDependency node = createFieldNode(preimage, field);
            if (field != null && field.getInitialValue() instanceof String) {
                node.getValue().propagate(getHeapObjectType("java.lang.String"));
            }
            return node;
        });

        classCache = new CachedFunction<>(this::createClassDependency);

        extensionEnv = new ExtensionEnvironmentImpl(resourceProvider, classHierarchy, classLoader, diagnostics,
                properties);
    }

    public void addClassFilter(ClassFilter filter) {
        classFilters.add(filter);
    }

    public void setEntryPoint(String entryPoint) {
        classSource.setEntryPoint(entryPoint);
        agent.setEntryPoint(entryPoint);
    }

    public void setObfuscated(boolean obfuscated) {
        classSource.obfuscated = obfuscated;
    }

    public void setStrict(boolean strict) {
        classSource.strict = strict;
    }

    public void setAsyncSupported(boolean asyncSupported) {
        this.asyncSupported = asyncSupported;
    }

    public void setArrayBoundsChecked(boolean arrayBoundsChecked) {
        this.arrayBoundsChecked = arrayBoundsChecked;
    }

    /**
     * Specifies that null checks will be inserted after the analysis, so instructions that dereference
     * a value can throw {@link NullPointerException}.
     */
    public void setNullChecked(boolean nullChecked) {
        this.nullChecked = nullChecked;
    }

    public void setDivisionChecked(boolean divisionChecked) {
        this.divisionChecked = divisionChecked;
    }

    public DependencyAgent getAgent() {
        return agent;
    }

    public DependencyAnalyzerInterruptor getInterruptor() {
        return interruptor;
    }

    public void setInterruptor(DependencyAnalyzerInterruptor interruptor) {
        this.interruptor = interruptor;
    }

    public boolean wasInterrupted() {
        return interrupted;
    }

    public ResourceProvider getResourceProvider() {
        return resourceProvider;
    }

    public DependencyType.HeapObject getHeapObjectType(String valueType) {
        return getHeapObjectType(ValueType.object(valueType));
    }

    public DependencyType.HeapObject getHeapObjectType(ValueType valueType) {
        if (valueType.isObject("java.lang.Class")) {
            throw new IllegalArgumentException("Class values must be represented by class literals");
        }
        var type = objectTypeMap.get(valueType);
        if (type == null) {
            type = new DependencyType.HeapObject(types.size(), valueType);
            types.add(type);
            objectTypeMap.put(valueType, type);
        }
        return type;
    }

    DependencyType.HeapObject findHeapObjectType(ValueType valueType) {
        return objectTypeMap.get(valueType);
    }

    public DependencyType.HeapArray createHeapArrayType(ValueType itemType) {
        var arrayType = (ValueType.Array) ArrayDegreeLimit.apply(ValueType.arrayOf(itemType));
        var type = new DependencyType.HeapArray(types.size(), arrayType, this);
        types.add(type);
        return type;
    }

    public DependencyType.HeapArray createHeapArrayType(ValueType itemType, DependencyType... items) {
        var type = createHeapArrayType(itemType);
        for (var item : items) {
            type.getItemNode().propagate(item);
        }
        return type;
    }

    public DependencyType.ClassLiteral getClassLiteralType(String literalType) {
        return getClassLiteralType(ValueType.object(literalType));
    }

    public DependencyType.ClassLiteral getClassLiteralType(ValueType literalType) {
        literalType = ArrayDegreeLimit.apply(literalType);
        var type = classLiteralTypeMap.get(literalType);
        if (type == null) {
            type = new DependencyType.ClassLiteral(types.size(), literalType);
            types.add(type);
            classLiteralTypeMap.put(literalType, type);
        }
        return type;
    }

    public void propagateComponentType(ValueType.Array arrayType, DependencyNode target) {
        target.propagate(getClassLiteralType(arrayType.getItemType()));
        if (ArrayDegreeLimit.isReached(arrayType)) {
            target.propagate(getClassLiteralType(arrayType));
        }
    }

    public void propagateSuperclass(ValueType type, DependencyNode target) {
        if (type instanceof ValueType.Array) {
            target.propagate(getClassLiteralType("java.lang.Object"));
        } else if (type instanceof ValueType.Object objectType) {
            var cls = agentClassSource.get(objectType.getClassName());
            if (cls != null && cls.getParent() != null) {
                target.propagate(getClassLiteralType(cls.getParent()));
            }
        }
    }

    public DependencyNode createNode() {
        return createNode(null);
    }

    DependencyNode createNode(ValueType typeFilter) {
        if (typeFilter != null && typeFilter.isObject("java.lang.Object")) {
            typeFilter = null;
        }
        DependencyNode node = new DependencyNode(this, typeFilter);
        allNodes.add(node);
        return node;
    }

    @Override
    public ClassReaderSource getClassSource() {
        return classSource != null ? classSource : agentClassSource;
    }

    public ClassReaderSource getUnprocessedClassSource() {
        return unprocessedClassSource;
    }

    public boolean isSynthesizedClass(String className) {
        return classSource != null ? classSource.isGeneratedClass(className) : generatedClassNames.contains(className);
    }

    public ClassHierarchy getClassHierarchy() {
        return classHierarchy;
    }

    @Override
    public ClassLoader getClassLoader() {
        return classLoader;
    }

    public String generateClassName() {
        return "$$teavm_generated_class$$" + classNameSuffix++;
    }

    public String submitClassFile(byte[] data) {
        ClassNode node = new ClassNode();
        org.objectweb.asm.ClassReader reader = new org.objectweb.asm.ClassReader(data);
        reader.accept(node, 0);
        submitClass(new Parser(referenceCache).parseClass(node));
        return node.name;
    }

    public void submitClass(ClassHolder cls) {
        if (completing) {
            throw new IllegalStateException("Can't submit class during completion phase");
        }
        classSource.submit(ModelUtils.copyClass(cls));
    }

    public void submitMethod(MethodReference methodRef, Program program) {
        if (!completing) {
            ClassHolder cls = classSource.get(methodRef.getClassName());

            if (cls == null) {
                throw new IllegalArgumentException("Class not found: " + methodRef.getClassName());
            }
            if (cls.getMethod(methodRef.getDescriptor()) != null) {
                throw new IllegalArgumentException("Method already exists: " + methodRef.getClassName());
            }
            MethodHolder method = new MethodHolder(methodRef.getDescriptor());
            method.getModifiers().add(ElementModifier.STATIC);
            method.setProgram(ProgramUtils.copy(program));
            new UnreachableBasicBlockEliminator().optimize(program, methodRef.parameterCount());
            cls.addMethod(method);
        } else {
            MethodDependency dep = getMethod(methodRef);
            if (dep == null) {
                throw new IllegalArgumentException("Method was not reached: " + methodRef);
            }
            MethodHolder method = dep.method;

            if (!method.hasModifier(ElementModifier.NATIVE)) {
                throw new IllegalArgumentException("Method is not native: " + methodRef);
            }
            if (!dep.used) {
                return;
            }
            method.getModifiers().remove(ElementModifier.NATIVE);
            method.setProgram(ProgramUtils.copy(program));
            new UnreachableBasicBlockEliminator().optimize(method.getProgram(), method.parameterCount());

            dep.used = false;
            lock(dep, false);
            defer(() -> {
                classSource.use(dep.method.getReference());
                processMethod(dep);
                dep.used = true;
            });
        }
    }

    protected abstract void processMethod(MethodDependency methodDep);

    public void addDependencyListener(DependencyListener listener) {
        listeners.add(Objects.requireNonNull(listener));
    }

    public void addClassTransformer(ClassHolderTransformer transformer) {
        classSource.addTransformer(transformer);
    }

    boolean filterType(ValueType type) {
        return classFilters.stream().allMatch(filter -> filter.accept(filterContext, type));
    }

    private ClassFilterContext filterContext = new ClassFilterContext() {
        @Override
        public ClassReaderSource classes() {
            return unprocessedClassSource;
        }
    };

    public void defer(Runnable task) {
        deferredTasks.addLast(task);
        fixedPointReached = false;
    }

    public ClassDependency linkClass(String className) {
        if (completing && getClass(className) == null) {
            throw new IllegalStateException("Can't link class during completion phase");
        }
        ClassDependency dep = classCache.apply(className);
        if (!dep.activated) {
            dep.activated = true;
            if (!dep.isMissing()) {
                defer(() -> {
                    for (DependencyListener listener : listeners) {
                        listener.classReached(agent, className);
                    }
                });

                ClassReader cls = dep.getClassReader();
                if (cls.getParent() != null && !classCache.caches(cls.getParent())) {
                    var parentDep = linkClass(cls.getParent());
                    if (parentDep.isMissing()) {
                        diagnostics.error(null, "Class {{c0}} extends {{c1}}, which is missing in the classpath",
                                cls.getName(), cls.getParent());
                    }
                }
                for (String iface : cls.getInterfaces()) {
                    if (!classCache.caches(iface)) {
                        var itfDep = linkClass(iface);
                        if (itfDep.isMissing()) {
                            diagnostics.error(null, "Class {{c0}} implements {{c1}}, "
                                    + "which is missing in the classpath", cls.getName(), iface);
                        }
                    }
                }
            }
        }

        return dep;
    }

    private ClassDependency createClassDependency(String className) {
        ClassReader cls = classSource.get(className);
        return new ClassDependency(this, className, cls);
    }

    public MethodDependency linkMethod(String className, MethodDescriptor descriptor) {
        MethodDependency dep = getMethodDependency(className, descriptor);

        if (!dep.activated) {
            reachedMethods.add(dep.getReference());
            dep.activated = true;
            if (!dep.isMissing()) {
                defer(() -> {
                    for (var listener : listeners) {
                        listener.methodReached(agent, dep);
                    }
                    activateDependencyPlugin(dep);
                });
            }
        }
        return dep;
    }

    public MethodDependency linkMethod(MethodReference method) {
        return linkMethod(method.getClassName(), method.getDescriptor());
    }

    void initClass(ClassDependency cls, CallLocation location) {
        ClassReader reader = cls.getClassReader();
        MethodReader method = reader.getMethod(CLINIT_METHOD);
        if (method != null) {
            defer(() -> {
                MethodDependency initMethod = linkMethod(method.getReference());
                if (location != null) {
                    initMethod.addLocation(location);
                }
                initMethod.use();
            });
        }
    }

    private MethodDependency createMethodDep(MethodReference methodRef, MethodHolder method) {
        ValueType[] arguments = methodRef.getParameterTypes();
        int paramCount = arguments.length + 1;
        DependencyNode[] parameterNodes = new DependencyNode[arguments.length + 1];

        parameterNodes[0] = createParameterNode(methodRef, ValueType.object(methodRef.getClassName()), 0);
        for (int i = 0; i < arguments.length; ++i) {
            parameterNodes[i + 1] = createParameterNode(methodRef, arguments[i], i + 1);
        }

        DependencyNode resultNode;
        if (methodRef.getDescriptor().getResultType() == ValueType.VOID) {
            resultNode = null;
        } else {
            resultNode = createResultNode(methodRef);
        }
        DependencyNode thrown = createThrownNode(methodRef);
        MethodDependency dep = new MethodDependency(this, parameterNodes, paramCount, resultNode, thrown,
                method, methodRef);
        if (method != null) {
            defer(() -> linkClass(dep.getMethod().getOwnerName())
                    .initClass(new CallLocation(dep.getMethod().getReference())));
        }
        return dep;
    }

    abstract DependencyNode createParameterNode(MethodReference method, ValueType type, int index);

    abstract DependencyNode createResultNode(MethodReference method);

    abstract DependencyNode createThrownNode(MethodReference method);

    abstract DependencyNode createFieldNode(FieldReference field, ValueType type);

    void scheduleMethodAnalysis(MethodDependency dep) {
        classSource.use(dep.getReference());
        defer(() -> processMethod(dep));
    }

    @Override
    public Collection<MethodReference> getReachableMethods() {
        return readonlyReachedMethods;
    }

    @Override
    public Collection<FieldReference> getReachableFields() {
        return fieldCache.getCachedPreimages();
    }

    @Override
    public Collection<String> getReachableClasses() {
        return classCache.getCachedPreimages();
    }

    @Override
    public boolean isClassReachable(String className) {
        return classCache.getCachedPreimages().contains(className);
    }

    public FieldDependency linkField(FieldReference fieldRef) {
        FieldDependency dep = fieldCache.apply(fieldRef);
        if (!dep.activated) {
            dep.activated = true;
            if (!dep.isMissing()) {
                for (DependencyListener listener : listeners) {
                    listener.fieldReached(agent, dep);
                }
            }
        }
        return dep;
    }

    @Override
    public FieldDependency getField(FieldReference fieldRef) {
        return fieldCache.getKnown(fieldRef);
    }

    @Override
    public ClassDependency getClass(String className) {
        return classCache.getKnown(className);
    }

    private FieldDependency createFieldNode(FieldReference fieldRef, FieldReader field) {
        DependencyNode node = createFieldNode(fieldRef, field != null ? field.getType() : null);
        return new FieldDependency(node, field, fieldRef);
    }

    private void activateDependencyPlugin(MethodDependency methodDep) {
        attachDependencyPlugin(methodDep);
        if (methodDep.dependencyPlugin != null) {
            methodDep.dependencyPlugin.methodReached(agent, methodDep);
        }
    }

    private void attachDependencyPlugin(MethodDependency methodDep) {
        if (methodDep.dependencyPluginAttached) {
            return;
        }
        methodDep.dependencyPluginAttached = true;

        methodDep.dependencyPlugin = dependencyPlugins.get(methodDep.getReference());
        if (methodDep.dependencyPlugin != null || isBootstrap()) {
            return;
        }

        AnnotationReader depAnnot = methodDep.getMethod().getAnnotations().get(PluggableDependency.class.getName());
        if (depAnnot == null) {
            return;
        }
        ValueType depType = depAnnot.getValue("value").getJavaClass();
        String depClassName = ((ValueType.Object) depType).getClassName();
        Class<?> depClass;
        try {
            depClass = Class.forName(depClassName, true, classLoader);
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("Dependency plugin not found: " + depClassName, e);
        }
        try {
            methodDep.dependencyPlugin = (DependencyPlugin) depClass.newInstance();
        } catch (IllegalAccessException | InstantiationException e) {
            throw new RuntimeException("Can't instantiate dependency plugin " + depClassName, e);
        }
    }

    @PlatformMarker
    private static boolean isBootstrap() {
        return false;
    }

    @Override
    public MethodDependency getMethod(MethodReference methodRef) {
        return getMethod(methodRef.getClassName(), methodRef.getDescriptor());
    }

    public MethodDependency getMethod(String className, MethodDescriptor descriptor) {
        Map<MethodDescriptor, MethodDependency> map = methodCache.get(className);
        if (map == null) {
            return null;
        }
        return map.get(descriptor);
    }

    @Override
    public MethodDependency getMethodImplementation(MethodReference methodRef) {
        return implementationCache.computeIfAbsent(methodRef, m -> {
            MethodReader resolved = agentClassSource.resolveImplementation(m);
            return resolved != null ? getMethod(resolved.getReference()) : null;
        });
    }

    private MethodHolder getMethodHolder(String className, MethodDescriptor descriptor) {
        return methodReaderCache
                .computeIfAbsent(className, k -> new HashMap<>(100, 0.5f))
                .computeIfAbsent(descriptor, k -> Optional.ofNullable(
                        classSource.resolveMutableImplementation(className, k)))
                .orElse(null);
    }

    private MethodDependency getMethodDependency(String className, MethodDescriptor descriptor) {
        Map<MethodDescriptor, MethodDependency> map = methodCache.computeIfAbsent(className, k -> new HashMap<>());
        MethodDependency result = map.get(descriptor);
        if (result == null) {
            MethodHolder method = getMethodHolder(className, descriptor);
            if (method != null && !(method.getDescriptor().equals(descriptor)
                    && method.getOwnerName().equals(className))) {
                result = getMethodDependency(method.getOwnerName(), method.getDescriptor());
            } else {
                MethodReference reference = method != null
                        ? method.getReference()
                        : new MethodReference(className, descriptor);
                result = createMethodDep(reference, method);
            }
            map.put(descriptor, result);
        }
        return result;
    }

    private void processUntilFixedPointReached() {
        do {
            fixedPointReached = true;
            while (!deferredTasks.isEmpty()) {
                var task = deferredTasks.removeFirst();
                task.run();
            }
            orderNodes();
            settleTransitions();
            propagateInOrder();
            resetOrdering();
            if (interruptor != null && !interruptor.shouldContinue()) {
                interrupted = true;
                return;
            }
        } while (!fixedPointReached);
    }

    void addStartNode(DependencyNode node) {
        if (!node.scheduledAsStartNode) {
            node.scheduledAsStartNode = true;
            nextStartNodes.add(node);
            fixedPointReached = false;
        }
    }

    private void orderNodes() {
        startNodesInCurrentTurn = nextStartNodes;
        nextStartNodes = new ArrayList<>();
        var stack = new ArrayDeque<DependencyNode>();
        for (var node : startNodesInCurrentTurn) {
            node.scheduledAsStartNode = false;
            node.orderingState = 0;
            stack.push(node);
        }
        while (!stack.isEmpty()) {
            var node = stack.pop();
            switch (node.orderingState) {
                case 0:
                    node.orderingState = 1;
                    stack.push(node);
                    if (node.transitionList != null) {
                        for (var cursor : node.transitionList) {
                            var successor = cursor.value.destination;
                            if (successor.orderingState == 0) {
                                stack.push(successor);
                            }
                        }
                    }
                    break;
                case 1:
                    node.orderingState = 2;
                    orderedNodes.add(node);
                    break;
                case 2:
                    break;
            }
        }
        Collections.reverse(orderedNodes);
        for (var i = 0; i < orderedNodes.size(); ++i) {
            orderedNodes.get(i).orderingIndex = i;
        }
    }

    private void settleTransitions() {
        currentPropagationIndex = -1;
        for (var node : startNodesInCurrentTurn) {
            if (node.transitionList != null) {
                for (var i = 0; i < node.transitionList.size(); ++i) {
                    var transition = node.transitionList.get(i);
                    if (transition.settled || transition.source.typeSet == null) {
                        continue;
                    }
                    transition.settled = true;
                    transition.destination.addPendingTypes(transition.source.typeSet);
                }
            }
            settleConsumers(node);
        }
    }

    private void settleConsumers(DependencyNode node) {
        if (node.consumers == null) {
            return;
        }
        var end = node.consumers.size();
        if (node.settledConsumerCount == end) {
            return;
        }
        if (node.typeSet != null) {
            var types = node.typeSet.getTypes();
            for (var i = node.settledConsumerCount; i < end; ++i) {
                var consumer = node.consumers.get(i);
                for (var type : types) {
                    consumer.consume(type);
                }
            }
        }
        node.settledConsumerCount = end;
    }

    int currentPropagationIndex = -1;
    boolean hasChangedDuringOrderedPropagation;

    private void propagateInOrder() {
        do {
            hasChangedDuringOrderedPropagation = false;
            for (var node : orderedNodes) {
                currentPropagationIndex = node.orderingIndex;
                var types = node.takePendingTypes();
                if (types == null) {
                    continue;
                }
                if (node.transitionList != null) {
                    for (var i = 0; i < node.transitionList.size(); ++i) {
                        node.transitionList.get(i).destination.addPendingTypes(types);
                    }
                }
                node.addPersistentTypes(types);
                if (node.consumers != null) {
                    var consumerCount = node.settledConsumerCount;
                    var typeArray = types.getTypes();
                    for (var i = 0; i < consumerCount; ++i) {
                        var consumer = node.consumers.get(i);
                        for (var type : typeArray) {
                            consumer.consume(type);
                        }
                    }
                }
            }
        } while (hasChangedDuringOrderedPropagation);
        currentPropagationIndex = -1;
    }

    private void resetOrdering() {
        for (var node : orderedNodes) {
            node.orderingState = 0;
        }
        orderedNodes.clear();
        startNodesInCurrentTurn.clear();
    }

    public void initDependencies() {
        for (var listener : listeners) {
            listener.started(agent);
        }
    }

    public void processDependencies() {
        interrupted = false;
        processUntilFixedPointReached();
        if (!interrupted) {
            completing = true;
            lock();
            for (var listener : listeners) {
                listener.completing(agent);
            }
            processUntilFixedPointReached();
        }

        for (var listener : listeners) {
            listener.complete();
        }

        if (dependencyReport) {
            reportDependencies();
        }
    }

    private void reportDependencies() {
        List<ReportEntry> report = new ArrayList<>();
        int domainCount = 0;
        for (DependencyNode node : allNodes) {
            String tag = String.valueOf(node.tag);
            if (node.typeSet != null) {
                ++domainCount;
                tag += "{*}";
            }
            report.add(new ReportEntry(tag, node.getTypes().length));
        }

        report.sort(Comparator.comparingInt(n -> -n.count));
        for (ReportEntry entry : report) {
            System.out.println(entry.title + ": " + entry.count);
        }

        System.out.println("Total nodes: " + allNodes.size());
        System.out.println("Total domains: " + domainCount);
    }

    public void cleanup(ClassSourcePacker classSourcePacker) {
        for (DependencyNode node : allNodes) {
            node.consumers = null;
            node.transitions = null;
            node.transitionList = null;
            node.method = null;
        }

        for (var map : methodCache.values()) {
            for (MethodDependency methodDependency : map.values()) {
                methodDependency.locationListeners = null;
                methodDependency.locations = null;
                methodDependency.cleanup();
            }
        }

        for (FieldReference fieldRef : fieldCache.getCachedPreimages()) {
            FieldDependency field = fieldCache.getKnown(fieldRef);
            if (field != null) {
                field.locationListeners = null;
                field.locations = null;
                field.cleanup();
            }
        }

        for (String className : classCache.getCachedPreimages()) {
            ClassDependency cls = classCache.getKnown(className);
            cls.cleanup();
        }

        allNodes.clear();
        agent.cleanup();
        listeners.clear();

        classSource.dispose();
        agentClassSource = classSourcePacker.pack(classSource,
                ClassClosureAnalyzer.build(classSource, new ArrayList<>(classSource.cache.keySet())));
        if (classSource != agentClassSource) {
            classHierarchy = new ClassHierarchy(agentClassSource);
            generatedClassNames.addAll(classSource.getGeneratedClassNames());
        }
        classSource.innerHierarchy = null;

        classSource = null;
        methodReaderCache = null;
    }

    public void cleanupTypes() {
        for (MethodReference reachableMethod : getReachableMethods()) {
            MethodDependency dependency = getMethod(reachableMethod);
            for (int i = dependency.getParameterCount() + 1; i < dependency.getVariableCount(); ++i) {
                dependency.variableNodes[i] = null;
            }
        }
    }

    static class ReportEntry {
        String title;
        int count;

        ReportEntry(String title, int count) {
            this.title = title;
            this.count = count;
        }
    }

    private void lock() {
        for (MethodReference method : getReachableMethods()) {
            lock(getMethod(method), true);
        }
        for (FieldReference field : getReachableFields()) {
            lock(getField(field));
        }
    }

    private void lock(MethodDependency dep, boolean lock) {
        for (DependencyNode node : dep.variableNodes) {
            if (node != null) {
                node.locked = lock;
            }
        }
        if (dep.resultNode != null) {
            dep.resultNode.locked = lock;
        }
        if (dep.thrown != null) {
            dep.thrown.locked = lock;
        }
    }

    private void lock(FieldDependency dep) {
        dep.value.locked = true;
    }

    public <T> T getService(Class<T> type) {
        return services.getService(type);
    }

    public Diagnostics getDiagnostics() {
        return diagnostics;
    }

    @Override
    public CallGraph getCallGraph() {
        return callGraph;
    }

    public ExtensionEnvironmentImpl extensionEnvironment() {
        return extensionEnv;
    }

    public void addBootstrapMethodSubstitutor(MethodReference method, BootstrapMethodSubstitutor substitutor) {
        classSource.bootstrapMethodSubstitutors.put(method, substitutor);
    }

    public void addDependencyPlugin(MethodReference method, DependencyPlugin dependencyPlugin) {
        dependencyPlugins.put(method, dependencyPlugin);
    }

    public IncrementalDependencyProvider getIncrementalDependencies() {
        return incrementalCache;
    }

    DependencyNode createArrayItemNode(ValueType.Array arrayType) {
        var node = createNode(arrayType.getItemType());
        if (ArrayDegreeLimit.isReached(arrayType)) {
            var itemFilter = getSuperClassFilter(arrayType.getItemType());
            var deepItemFilter = getSuperClassFilter(arrayType);
            node.setFilter(type -> itemFilter.match(type) || deepItemFilter.match(type));
        }
        return node;
    }

    DependencyTypeFilter getSuperClassFilter(ValueType superType) {
        superType = ArrayDegreeLimit.apply(superType);
        DependencyTypeFilter result = superClassFilters.get(superType);
        if (result == null) {
            if (superType instanceof ValueType.Array superArray) {
                if (ArrayDegreeLimit.isReached(superType)) {
                    result = new DeepArrayFilter(this, superType);
                } else if (superArray.getItemType() instanceof ValueType.Primitive) {
                    result = new ExactTypeFilter(getHeapObjectType(superType));
                } else {
                    result = new SuperArrayFilter(this, getSuperClassFilter(superArray.getItemType()));
                }
            } else if (superType instanceof ValueType.Object superClass) {
                if (superClass.getClassName().equals("java.lang.Object")) {
                    result = t -> true;
                } else {
                    result = new SuperClassFilter(this, superClass.getClassName());
                }
            } else {
                result = t -> false;
            }
            superClassFilters.put(superType, result);
        }
        return result;
    }

    static class IncrementalCache implements IncrementalDependencyProvider, IncrementalDependencyRegistration {
        private final String[] emptyArray = new String[0];
        private Map<String, IncrementalItem> classes = new HashMap<>();
        private Map<MethodReference, IncrementalItem> methods = new HashMap<>();

        @Override
        public boolean isNoCache(String className) {
            IncrementalItem item = classes.get(className);
            return item != null && item.noCache;
        }

        @Override
        public boolean isNoCache(MethodReference method) {
            IncrementalItem item = methods.get(method);
            return item != null && item.noCache;
        }

        @Override
        public String[] getDependencies(String className) {
            IncrementalItem item = classes.get(className);
            return item != null && item.dependencies != null ? item.dependencies.toArray(new String[0]) : emptyArray;
        }

        @Override
        public String[] getDependencies(MethodReference method) {
            IncrementalItem item = methods.get(method);
            return item != null && item.dependencies != null ? item.dependencies.toArray(new String[0]) : emptyArray;
        }

        @Override
        public void setNoCache(String className) {
            classes.computeIfAbsent(className, k -> new IncrementalItem()).noCache = true;
        }

        @Override
        public void setNoCache(MethodReference method) {
            methods.computeIfAbsent(method, k -> new IncrementalItem()).noCache = true;
        }

        @Override
        public void addDependencies(String className, String... dependencies) {
            IncrementalItem item = classes.computeIfAbsent(className, k -> new IncrementalItem());
            if (item.dependencies == null) {
                item.dependencies = new LinkedHashSet<>();
            }
            item.dependencies.addAll(Arrays.asList(dependencies));
        }

        @Override
        public void addDependencies(MethodReference method, String... dependencies) {
            IncrementalItem item = this.methods.computeIfAbsent(method, k -> new IncrementalItem());
            if (item.dependencies == null) {
                item.dependencies = new LinkedHashSet<>();
            }
            item.dependencies.addAll(Arrays.asList(dependencies));
        }
    }

    static class IncrementalItem {
        boolean noCache;
        Set<String> dependencies;
    }
}