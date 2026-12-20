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
package org.teavm.backend.c;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.stream.Collectors;
import org.teavm.ast.InvocationExpr;
import org.teavm.ast.decompilation.Decompiler;
import org.teavm.backend.c.analyze.CDependencyListener;
import org.teavm.backend.c.analyze.InteropDependencyListener;
import org.teavm.backend.c.generate.BufferedCodeWriter;
import org.teavm.backend.c.generate.CNameProvider;
import org.teavm.backend.c.generate.CallSiteGenerator;
import org.teavm.backend.c.generate.ClassGenerationContext;
import org.teavm.backend.c.generate.ClassGenerator;
import org.teavm.backend.c.generate.CodeGenerationVisitor;
import org.teavm.backend.c.generate.CodeGeneratorUtil;
import org.teavm.backend.c.generate.CodeWriter;
import org.teavm.backend.c.generate.FileNameProvider;
import org.teavm.backend.c.generate.GenerationContext;
import org.teavm.backend.c.generate.IncludeManager;
import org.teavm.backend.c.generate.MethodConvertersGenerator;
import org.teavm.backend.c.generate.OutputFileUtil;
import org.teavm.backend.c.generate.SimpleFileNameProvider;
import org.teavm.backend.c.generate.SimpleIncludeManager;
import org.teavm.backend.c.generate.SimpleStringPool;
import org.teavm.backend.c.generate.StringPoolGenerator;
import org.teavm.backend.c.generators.ArrayGenerator;
import org.teavm.backend.c.generators.CResourcesGenerator;
import org.teavm.backend.c.generators.ClassMethodsGenerator;
import org.teavm.backend.c.generators.Generator;
import org.teavm.backend.c.generators.GeneratorFactory;
import org.teavm.backend.c.generators.ReferenceQueueGenerator;
import org.teavm.backend.c.generators.ReflectionGenerator;
import org.teavm.backend.c.generators.WeakReferenceGenerator;
import org.teavm.backend.c.intrinsic.AddressIntrinsic;
import org.teavm.backend.c.intrinsic.CResourcesIntrinsic;
import org.teavm.backend.c.intrinsic.ConsoleIntrinsic;
import org.teavm.backend.c.intrinsic.ExceptionHandlingIntrinsic;
import org.teavm.backend.c.intrinsic.FunctionClassIntrinsic;
import org.teavm.backend.c.intrinsic.FunctionIntrinsic;
import org.teavm.backend.c.intrinsic.GCIntrinsic;
import org.teavm.backend.c.intrinsic.IntegerIntrinsic;
import org.teavm.backend.c.intrinsic.Intrinsic;
import org.teavm.backend.c.intrinsic.IntrinsicContext;
import org.teavm.backend.c.intrinsic.IntrinsicFactory;
import org.teavm.backend.c.intrinsic.LongIntrinsic;
import org.teavm.backend.c.intrinsic.MemoryTraceIntrinsic;
import org.teavm.backend.c.intrinsic.MutatorIntrinsic;
import org.teavm.backend.c.intrinsic.ObjectIntrinsic;
import org.teavm.backend.c.intrinsic.RuntimeClassIntrinsic;
import org.teavm.backend.c.intrinsic.ShadowStackIntrinsic;
import org.teavm.backend.c.intrinsic.StringIntrinsic;
import org.teavm.backend.c.intrinsic.StringsIntrinsic;
import org.teavm.backend.c.intrinsic.StructureIntrinsic;
import org.teavm.backend.c.intrinsic.SystemIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.AnnotationConstructorIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.AnnotationDataIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.AnnotationInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.AnnotationValueArrayIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.ClassInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.ClassReflectionInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.DerivedClassInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.FieldInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.FieldReflectionInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.GenericArrayInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.GenericTypeInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.MethodInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.MethodReflectionInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.ParameterInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.ParameterizedTypeInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.ProxyIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.ProxyIntrinsicContext;
import org.teavm.backend.c.intrinsic.reflection.ProxyMethodIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.RawTypeInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.StringInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.TypeVariableInfoIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.TypeVariableReferenceIntrinsic;
import org.teavm.backend.c.intrinsic.reflection.WildcardTypeInfoIntrinsic;
import org.teavm.backend.c.runtime.CResources;
import org.teavm.backend.c.transform.CFileSystemTransformer;
import org.teavm.backend.c.transform.ClassLoaderCResourceTransformation;
import org.teavm.backend.c.transform.MainMethodTransformation;
import org.teavm.backend.c.transform.SynchronizedMethodTransformer;
import org.teavm.backend.lowlevel.analyze.LowLevelInliningFilterFactory;
import org.teavm.backend.lowlevel.dependency.BufferDependencyListener;
import org.teavm.backend.lowlevel.dependency.ExceptionHandlingDependencyListener;
import org.teavm.backend.lowlevel.dependency.StringsDependencyListener;
import org.teavm.backend.lowlevel.dependency.WeakReferenceDependencyListener;
import org.teavm.backend.lowlevel.generate.NameProvider;
import org.teavm.backend.lowlevel.generate.NameProviderWithSpecialNames;
import org.teavm.backend.lowlevel.transform.CoroutineTransformation;
import org.teavm.backend.lowlevel.transform.WeakReferenceTransformation;
import org.teavm.cache.EmptyMethodNodeCache;
import org.teavm.cache.MethodNodeCache;
import org.teavm.classlib.ReflectionSupplier;
import org.teavm.common.JsonUtil;
import org.teavm.dependency.ClassDependency;
import org.teavm.dependency.DependencyAnalyzer;
import org.teavm.dependency.DependencyListener;
import org.teavm.interop.Address;
import org.teavm.interop.Platforms;
import org.teavm.model.ClassHierarchy;
import org.teavm.model.ClassHolderTransformer;
import org.teavm.model.ClassReader;
import org.teavm.model.FieldReader;
import org.teavm.model.FieldReference;
import org.teavm.model.ListableClassHolderSource;
import org.teavm.model.ListableClassReaderSource;
import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodReader;
import org.teavm.model.MethodReference;
import org.teavm.model.Program;
import org.teavm.model.ValueType;
import org.teavm.model.analysis.ClassMetadataRequirements;
import org.teavm.model.classes.TagRegistry;
import org.teavm.model.classes.VirtualTableBuilder;
import org.teavm.model.classes.VirtualTableProvider;
import org.teavm.model.lowlevel.CallSiteDescriptor;
import org.teavm.model.lowlevel.Characteristics;
import org.teavm.model.lowlevel.ClassInitializerEliminator;
import org.teavm.model.lowlevel.ClassInitializerTransformer;
import org.teavm.model.lowlevel.ExportDependencyListener;
import org.teavm.model.lowlevel.LowLevelNullCheckFilter;
import org.teavm.model.lowlevel.ShadowStackTransformer;
import org.teavm.model.lowlevel.WriteBarrierInsertion;
import org.teavm.model.optimization.InliningFilterFactory;
import org.teavm.model.transformation.BoundCheckInsertion;
import org.teavm.model.transformation.ClassPatch;
import org.teavm.model.transformation.DivisionCheckInsertion;
import org.teavm.model.transformation.NullCheckInsertion;
import org.teavm.model.util.AsyncMethodFinder;
import org.teavm.model.util.DefaultVariableCategoryProvider;
import org.teavm.model.util.VariableCategoryProvider;
import org.teavm.reflection.AnnotationGenerationHelper;
import org.teavm.reflection.ReflectionDependencyListener;
import org.teavm.runtime.Allocator;
import org.teavm.runtime.CFiber;
import org.teavm.runtime.CallSite;
import org.teavm.runtime.CallSiteLocation;
import org.teavm.runtime.EventQueue;
import org.teavm.runtime.ExceptionHandling;
import org.teavm.runtime.Fiber;
import org.teavm.runtime.GC;
import org.teavm.runtime.InitFunction;
import org.teavm.runtime.RuntimeArray;
import org.teavm.runtime.RuntimeClass;
import org.teavm.runtime.RuntimeObject;
import org.teavm.runtime.reflect.AnnotationData;
import org.teavm.runtime.reflect.ClassInfo;
import org.teavm.runtime.reflect.ClassReflectionInfo;
import org.teavm.runtime.reflect.FieldReflectionInfo;
import org.teavm.runtime.reflect.GenericTypeInfo;
import org.teavm.runtime.reflect.MethodInfo;
import org.teavm.runtime.reflect.MethodReflectionInfo;
import org.teavm.runtime.reflect.ParameterInfo;
import org.teavm.runtime.reflect.TypeVariableInfo;
import org.teavm.vm.BuildTarget;
import org.teavm.vm.TeaVMTarget;
import org.teavm.vm.TeaVMTargetController;
import org.teavm.vm.spi.TeaVMHostExtension;

public class CTarget implements TeaVMTarget, TeaVMCHost {
    private static final Set<MethodReference> VIRTUAL_METHODS = new HashSet<>(Arrays.asList(
            new MethodReference(Object.class, "clone", Object.class)
    ));
    private static final String[] RUNTIME_FILES = { "core.c", "core.h", "date.c", "date.h", "definitions.h",
            "exceptions.h", "fiber.c", "fiber.h", "file.c", "file.h", "heapdump.c", "heapdump.h", "heaptrace.c",
            "heaptrace.h", "log.c", "log.h", "memory.c", "memory.h", "references.c", "references.h",
            "resource.c", "resource.h", "runtime.h", "stack.c", "stack.h", "string.c", "string.h",
            "stringhash.c", "stringhash.h", "time.c", "time.h", "virtcall.c", "virtcall.h",
            "arrayclass.c", "arrayclass.h", "chartypes.h", "reflection.c", "reflection.h", "proxy.h",
            "edt.h", "edt.c"
    };

    private TeaVMTargetController controller;
    private CNameProvider rawNameProvider;
    private FileNameProvider fileNames = new SimpleFileNameProvider();
    private ClassInitializerEliminator classInitializerEliminator;
    private ClassInitializerTransformer classInitializerTransformer;
    private ShadowStackTransformer shadowStackTransformer;
    private WriteBarrierInsertion writeBarrierInsertion;
    private NullCheckInsertion nullCheckInsertion;
    private BoundCheckInsertion boundCheckInsertion = new BoundCheckInsertion();
    private DivisionCheckInsertion divisionCheckInsertion = new DivisionCheckInsertion();
    private boolean strict;
    private ExportDependencyListener exportDependencyListener = new ExportDependencyListener();
    private int minHeapSize = 4 * 1024 * 1024;
    private int maxHeapSize = 128 * 1024 * 1024;
    private List<IntrinsicFactory> intrinsicFactories = new ArrayList<>();
    private List<GeneratorFactory> generatorFactories = new ArrayList<>();
    private Characteristics characteristics;
    private Set<MethodReference> asyncMethods = Set.of();
    private boolean hasThreads;
    private MethodNodeCache astCache = EmptyMethodNodeCache.INSTANCE;
    private boolean incremental;
    private boolean lineNumbersGenerated;
    private SimpleStringPool stringPool;
    private boolean heapDump;
    private boolean obfuscated;
    private boolean runtimeAsync = true;
    private List<CallSiteDescriptor> callSites = new ArrayList<>();
    private ReflectionDependencyListener reflection;
    private ProxyIntrinsicContext proxyContext;
    private final MainMethodTransformation mainMethodTransformation = new MainMethodTransformation();

    public CTarget(CNameProvider nameProvider) {
        rawNameProvider = nameProvider;
    }

    public void setMinHeapSize(int minHeapSize) {
        this.minHeapSize = minHeapSize;
    }

    public void setMaxHeapSize(int maxHeapSize) {
        this.maxHeapSize = maxHeapSize;
    }

    public void setIncremental(boolean incremental) {
        this.incremental = incremental;
    }

    public void setLineNumbersGenerated(boolean lineNumbersGenerated) {
        this.lineNumbersGenerated = lineNumbersGenerated;
    }

    public void setHeapDump(boolean heapDump) {
        this.heapDump = heapDump;
    }

    public void setAstCache(MethodNodeCache astCache) {
        this.astCache = astCache;
    }

    public void setObfuscated(boolean obfuscated) {
        this.obfuscated = obfuscated;
    }

    /**
     * Enables checks that are not necessary for keeping heap consistent, like division by zero checks.
     * Null and array bound checks are always performed, since without them generated code can damage heap.
     */
    public void setStrict(boolean strict) {
        this.strict = strict;
    }

    public void setFileNames(FileNameProvider fileNames) {
        this.fileNames = fileNames;
    }

    public void setRuntimeAsync(boolean runtimeAsync) {
        this.runtimeAsync = runtimeAsync;
    }

    @Override
    public List<ClassHolderTransformer> getTransformers() {
        List<ClassHolderTransformer> transformers = new ArrayList<>();
        transformers.add(new ClassPatch());
        transformers.add(new CDependencyListener());
        transformers.add(new WeakReferenceTransformation());
        transformers.add(new CFileSystemTransformer());
        transformers.add(new SynchronizedMethodTransformer());
        transformers.add(new ClassLoaderCResourceTransformation());
        transformers.add(mainMethodTransformation);
        return transformers;
    }

    @Override
    public void setEntryPoint(String entryPoint, String name) {
        mainMethodTransformation.setEntryPoint(entryPoint);
    }

    @Override
    public List<DependencyListener> getDependencyListeners() {
        return Arrays.asList(new CDependencyListener(), exportDependencyListener, new InteropDependencyListener(),
                new WeakReferenceDependencyListener());
    }

    @Override
    public void setController(TeaVMTargetController controller) {
        this.controller = controller;
        characteristics = new Characteristics(controller.getUnprocessedClassSource());
        classInitializerEliminator = new ClassInitializerEliminator(controller.getUnprocessedClassSource());
        classInitializerTransformer = new ClassInitializerTransformer();
        shadowStackTransformer = new ShadowStackTransformer(characteristics);
        nullCheckInsertion = new NullCheckInsertion(new LowLevelNullCheckFilter(characteristics));
        writeBarrierInsertion = new WriteBarrierInsertion(characteristics);

        controller.addVirtualMethods(m -> VIRTUAL_METHODS.contains(m) || reflection.isVirtual(m));
    }

    @Override
    public List<TeaVMHostExtension> getHostExtensions() {
        return Collections.singletonList(this);
    }

    @Override
    public void addIntrinsic(IntrinsicFactory intrinsicFactory) {
        intrinsicFactories.add(intrinsicFactory);
    }

    @Override
    public void addGenerator(GeneratorFactory generatorFactory) {
        generatorFactories.add(generatorFactory);
    }

    @Override
    public VariableCategoryProvider variableCategoryProvider() {
        return new DefaultVariableCategoryProvider();
    }

    @Override
    public void contributeDependencies(DependencyAnalyzer dependencyAnalyzer) {
        BoundCheckInsertion.contributeDependencies(dependencyAnalyzer);
        NullCheckInsertion.contributeDependencies(dependencyAnalyzer);
        if (strict) {
            DivisionCheckInsertion.contributeDependencies(dependencyAnalyzer);
        }
        dependencyAnalyzer.linkMethod(new MethodReference(Class.class, "createClass", ClassInfo.class, Class.class))
                .use();

        dependencyAnalyzer.linkMethod(new MethodReference(Allocator.class, "allocate",
                RuntimeClass.class, Address.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(Allocator.class, "allocateArray",
                RuntimeClass.class, int.class, Address.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(Allocator.class, "allocateMultiArray",
                RuntimeClass.class, Address.class, int.class, RuntimeArray.class)).use();

        dependencyAnalyzer.linkMethod(new MethodReference(Allocator.class, "<clinit>", void.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(GC.class, "fixHeap", void.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(GC.class, "tryShrink", void.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(GC.class, "collectGarbage", void.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(GC.class, "collectGarbageFull", void.class)).use();

        dependencyAnalyzer.linkMethod(new MethodReference(ExceptionHandling.class, "throwException",
                Throwable.class, void.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(ExceptionHandling.class, "throwClassCastException",
                void.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(ExceptionHandling.class, "throwNullPointerException",
                void.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(ExceptionHandling.class,
                "throwArrayIndexOutOfBoundsException", void.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(ExceptionHandling.class,
                "throwArithmeticException", void.class)).use();

        dependencyAnalyzer.linkMethod(new MethodReference(ExceptionHandling.class, "catchException",
                Throwable.class)).use();

        dependencyAnalyzer.linkClass("java.lang.String");
        dependencyAnalyzer.linkClass("java.lang.Class");
        dependencyAnalyzer.linkField(new FieldReference("java.lang.String", "hashCode"));

        ClassDependency runtimeClassDep = dependencyAnalyzer.linkClass(RuntimeClass.class.getName());
        ClassDependency runtimeObjectDep = dependencyAnalyzer.linkClass(RuntimeObject.class.getName());
        ClassDependency runtimeArrayDep = dependencyAnalyzer.linkClass(RuntimeArray.class.getName());
        for (ClassDependency classDep : Arrays.asList(runtimeClassDep, runtimeObjectDep, runtimeArrayDep)) {
            for (FieldReader field : classDep.getClassReader().getFields()) {
                dependencyAnalyzer.linkField(field.getReference());
            }
        }

        if (runtimeAsync) {
            contributeRuntimeAsyncDependencies(dependencyAnalyzer);
        } else {
            contributeCoroutineDependencies(dependencyAnalyzer);
        }

        dependencyAnalyzer.linkClass(CallSite.class.getName());
        dependencyAnalyzer.linkClass(CallSiteLocation.class.getName());

        dependencyAnalyzer.linkMethod(new MethodReference(CResources.class, "create",
                String.class, int.class, int.class, CResources.Resource.class)).use();

        dependencyAnalyzer.addDependencyListener(new ExceptionHandlingDependencyListener());
        dependencyAnalyzer.addDependencyListener(new StringsDependencyListener());
        dependencyAnalyzer.addDependencyListener(new BufferDependencyListener());

        var reflectionSuppliers = new ArrayList<ReflectionSupplier>();
        for (var supplier : ServiceLoader.load(ReflectionSupplier.class, dependencyAnalyzer.getClassLoader())) {
            reflectionSuppliers.add(supplier);
        }
        reflection = new ReflectionDependencyListener(reflectionSuppliers, new AnnotationGenerationHelper());
        dependencyAnalyzer.addDependencyListener(reflection);
    }

    private void contributeRuntimeAsyncDependencies(DependencyAnalyzer dependencyAnalyzer) {
        dependencyAnalyzer.linkMethod(new MethodReference(RuntimeClass.class, "initializeClass", RuntimeClass.class,
                InitFunction.class, void.class)).use();

        var startMain = dependencyAnalyzer.linkMethod(new MethodReference(CFiber.class, "startMain", String[].class,
                void.class));
        startMain.propagate(1, dependencyAnalyzer.createHeapArrayType(ValueType.object("java.lang.String"),
                dependencyAnalyzer.getHeapObjectType("java.lang.String")));
        startMain.use();

        dependencyAnalyzer.linkMethod(new MethodReference(Object.class, "monitorEnter", Object.class, void.class))
                .use();
        dependencyAnalyzer.linkMethod(new MethodReference(Object.class, "monitorExit", Object.class, void.class))
                .use();
    }

    private void contributeCoroutineDependencies(DependencyAnalyzer dependencyAnalyzer) {
        dependencyAnalyzer.linkMethod(new MethodReference(Fiber.class, "isPresentAndResuming", Fiber.class,
                boolean.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(Fiber.class, "isPresentAndSuspending", Fiber.class,
                boolean.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(Fiber.class, "current", Fiber.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(Fiber.class, "startMain", String[].class, void.class)).use();
        dependencyAnalyzer.linkMethod(new MethodReference(EventQueue.class, "process", void.class)).use();

        var fiberClass = dependencyAnalyzer.getClassSource().get(Fiber.class.getName());
        for (var method : fiberClass.getMethods()) {
            if (method.getName().startsWith("pop") || method.getName().equals("push")) {
                dependencyAnalyzer.linkMethod(method.getReference()).use();
            }
        }
    }

    @Override
    public void analyzeBeforeOptimizations(ListableClassReaderSource classSource) {
        if (runtimeAsync) {
            return;
        }
        var asyncFinder = new AsyncMethodFinder(controller.getDependencyInfo().getCallGraph(),
                controller.getDependencyInfo());
        asyncFinder.find(classSource);
        asyncMethods = new HashSet<>(asyncFinder.getAsyncMethods());
        asyncMethods.addAll(asyncFinder.getAsyncFamilyMethods());
        hasThreads = asyncFinder.hasAsyncMethods();
    }

    @Override
    public void beforeInlining(Program program, MethodReader method) {
        nullCheckInsertion.transformProgram(program, method.getReference());
    }

    @Override
    public void beforeOptimizations(Program program, MethodReader method) {
        boundCheckInsertion.transformProgram(program, method.getReference());
        if (strict) {
            divisionCheckInsertion.transformProgram(program, method.getReference());
        }
    }

    @Override
    public void afterOptimizations(Program program, MethodReader method) {
        classInitializerEliminator.apply(program);
        if (!runtimeAsync) {
            new CoroutineTransformation(controller.getUnprocessedClassSource(), asyncMethods, hasThreads)
                    .apply(program, method.getReference());
        }
        var shadowStackTransformer = !incremental
                ? this.shadowStackTransformer
                : new ShadowStackTransformer(characteristics);
        shadowStackTransformer.apply(program, method);
        writeBarrierInsertion.apply(program);
    }

    @Override
    public void emit(ListableClassHolderSource classes, BuildTarget buildTarget, String outputName) throws IOException {
        VirtualTableProvider vtableProvider = !incremental ? createVirtualTableProvider(classes) : null;
        ClassHierarchy hierarchy = new ClassHierarchy(classes);
        TagRegistry tagRegistry = !incremental ? new TagRegistry(classes, hierarchy) : null;

        Decompiler decompiler = new Decompiler(classes, new HashSet<>(), controller.isFriendlyToDebugger());

        var nameProvider = new NameProviderWithSpecialNames(rawNameProvider,
                controller.getUnprocessedClassSource());

        List<Intrinsic> intrinsics = new ArrayList<>();
        intrinsics.add(new ShadowStackIntrinsic());
        intrinsics.add(new AddressIntrinsic());
        intrinsics.add(new StructureIntrinsic(characteristics));
        intrinsics.add(new GCIntrinsic());
        intrinsics.add(new MemoryTraceIntrinsic());
        intrinsics.add(new MutatorIntrinsic());
        intrinsics.add(new ExceptionHandlingIntrinsic());
        intrinsics.add(new FunctionIntrinsic(characteristics, exportDependencyListener.getResolvedMethods()));
        intrinsics.add(new FunctionClassIntrinsic());
        intrinsics.add(new RuntimeClassIntrinsic());
        intrinsics.add(new ObjectIntrinsic());
        intrinsics.add(new StringIntrinsic());
        intrinsics.add(new FiberIntrinsic());
        intrinsics.add(new LongIntrinsic());
        intrinsics.add(new IntegerIntrinsic());
        intrinsics.add(new SystemIntrinsic());
        intrinsics.add(new StringsIntrinsic());
        intrinsics.add(new ConsoleIntrinsic());
        intrinsics.add(new CResourcesIntrinsic());

        proxyContext = new ProxyIntrinsicContext();
        intrinsics.add(new ProxyIntrinsic());
        intrinsics.add(new ProxyMethodIntrinsic(reflection, proxyContext));

        intrinsics.add(new StringInfoIntrinsic());
        intrinsics.add(new ClassInfoIntrinsic());
        intrinsics.add(new ClassReflectionInfoIntrinsic());
        intrinsics.add(new AnnotationInfoIntrinsic());
        intrinsics.add(new AnnotationConstructorIntrinsic());
        intrinsics.add(new AnnotationDataIntrinsic(classes));
        intrinsics.add(new AnnotationValueArrayIntrinsic());
        intrinsics.add(new DerivedClassInfoIntrinsic());
        intrinsics.add(new FieldInfoIntrinsic());
        intrinsics.add(new FieldReflectionInfoIntrinsic());
        intrinsics.add(new MethodInfoIntrinsic());
        intrinsics.add(new MethodReflectionInfoIntrinsic());
        intrinsics.add(new ParameterInfoIntrinsic());
        intrinsics.add(new TypeVariableInfoIntrinsic());
        intrinsics.add(new GenericTypeInfoIntrinsic());
        intrinsics.add(new ParameterizedTypeInfoIntrinsic());
        intrinsics.add(new TypeVariableReferenceIntrinsic());
        intrinsics.add(new GenericArrayInfoIntrinsic());
        intrinsics.add(new WildcardTypeInfoIntrinsic());
        intrinsics.add(new RawTypeInfoIntrinsic());

        List<Generator> generators = new ArrayList<>();
        generators.add(new ArrayGenerator());
        generators.add(new ClassMethodsGenerator());
        generators.add(new WeakReferenceGenerator());
        generators.add(new ReferenceQueueGenerator());
        generators.add(new CResourcesGenerator(controller.getProperties(), controller.getResourceProvider(),
                controller.getClassLoader(), controller.extensionEnvironment(),
                controller.extensionPolicies()));

        var reflectionGenerators = new ArrayList<ReflectionGenerator>();

        stringPool = new SimpleStringPool();
        boolean vmAssertions = Boolean.parseBoolean(System.getProperty("teavm.c.vmAssertions", "false"));
        boolean gcStats = Boolean.parseBoolean(System.getProperty("teavm.c.gcStats", "false"));
        var metadataRequirements = new ClassMetadataRequirements(controller.getDependencyInfo());
        var types = new LinkedHashSet<ValueType>();
        var typeLiterals = new LinkedHashSet<ValueType>();
        var context = new GenerationContext(vtableProvider, characteristics,
                controller.getDependencyInfo(), stringPool, nameProvider, fileNames,
                controller.getDiagnostics(), classes, controller.getUnprocessedClassSource(), hierarchy, intrinsics,
                generators, runtimeAsync, asyncMethods::contains, buildTarget,
                controller.getClassInitializerInfo(), incremental,
                vmAssertions, vmAssertions || heapDump, obfuscated, types, typeLiterals, metadataRequirements);
        for (var clsName : classes.getClassNames()) {
            types.add(ValueType.object(clsName));
        }

        BufferedCodeWriter specialWriter = new BufferedCodeWriter(false);
        BufferedCodeWriter configHeaderWriter = new BufferedCodeWriter(false);

        configHeaderWriter.println("#pragma once");
        if (incremental) {
            configHeaderWriter.println("#define TEAVM_INCREMENTAL 1");
        }
        if (vmAssertions) {
            configHeaderWriter.println("#define TEAVM_MEMORY_TRACE 1");
        }
        if (heapDump) {
            configHeaderWriter.println("#define TEAVM_HEAP_DUMP 1");
        }
        if (obfuscated) {
            configHeaderWriter.println("#define TEAVM_OBFUSCATED 1");
        }
        if (gcStats) {
            configHeaderWriter.println("#define TEAVM_GC_STATS 1");
        }

        var methodConvertersGenerator = new MethodConvertersGenerator(context.isIncremental(), fileNames);
        ClassGenerator classGenerator = new ClassGenerator(context, tagRegistry, decompiler,
                controller.getCacheStatus(), types, reflection, methodConvertersGenerator);
        classGenerator.setAstCache(astCache);
        if (!context.isIncremental()) {
            classGenerator.setCallSites(callSites);
        }
        var intrinsicFactoryContext = new IntrinsicFactoryContextImpl(
                controller.getUnprocessedClassSource(), controller.getResourceProvider(), controller.getClassLoader(),
                controller.getServices(), controller.getProperties());
        for (IntrinsicFactory intrinsicFactory : intrinsicFactories) {
            context.addIntrinsic(intrinsicFactory.createIntrinsic(intrinsicFactoryContext));
        }
        for (GeneratorFactory generatorFactory : generatorFactories) {
            context.addGenerator(generatorFactory.createGenerator(intrinsicFactoryContext));
        }

        generateClasses(context, classes, classGenerator, buildTarget, types);

        generateSpecialFunctions(context, specialWriter);
        OutputFileUtil.write(configHeaderWriter, "config.h", buildTarget);
        OutputFileUtil.write(specialWriter, "special.c", buildTarget);
        for (String runtimeFile : RUNTIME_FILES) {
            copyResource(runtimeFile, buildTarget);
        }
        generateCoreGen(buildTarget, context);
        generateCoreDefs(buildTarget, context);
        generateArrayClassGen(buildTarget, context, classes.getClassNames().size());
        generateReflectionGen(buildTarget, context);
        generateProxyGen(buildTarget, context);
        generateCallSites(buildTarget, context, classes.getClassNames());
        generateStrings(buildTarget, context);
        methodConvertersGenerator.endForBuild(buildTarget);

        List<ValueType> filteredTypes = types.stream()
                .filter(c -> ClassGenerator.needsVirtualTable(characteristics, c))
                .collect(Collectors.toList());
        generateMainFile(context, classes, filteredTypes, typeLiterals, buildTarget);
        generateAllFile(context, classes, filteredTypes, buildTarget);
    }

    private void copyResource(String name, BuildTarget buildTarget) throws IOException {
        BufferedCodeWriter writer = new BufferedCodeWriter(false);
        emitResource(writer, name);
        OutputFileUtil.write(writer, name, buildTarget);
    }

    private void emitResource(CodeWriter writer, String resourceName) {
        ClassLoader classLoader = CTarget.class.getClassLoader();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                classLoader.getResourceAsStream("org/teavm/backend/c/" + resourceName)))) {
            while (true) {
                String line = reader.readLine();
                if (line == null) {
                    break;
                }
                writer.println(line);
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private void generateClasses(GenerationContext context, ListableClassHolderSource classes,
            ClassGenerator classGenerator, BuildTarget buildTarget, Collection<ValueType> types)
            throws IOException {
        for (String className : classes.getClassNames()) {
            var cls = classes.get(className);
            if (cls == null) {
                continue;
            }
            if (isSpecialClass(context, className)) {
                if (cls.getParent().equals(AnnotationData.class.getName())) {
                    var headerWriter = new BufferedCodeWriter(false);
                    var name = fileNames.fileName(className);
                    classGenerator.generateAnnotationDataClass(headerWriter, cls.getName(), name);
                    OutputFileUtil.write(headerWriter, name + ".h", buildTarget);
                }
                continue;
            }
            BufferedCodeWriter writer = new BufferedCodeWriter(lineNumbersGenerated);
            BufferedCodeWriter headerWriter = new BufferedCodeWriter(false);
            if (cls != null) {
                classGenerator.generateClass(writer, headerWriter, cls);
            }
            String name = fileNames.fileName(className);
            OutputFileUtil.write(writer, name + ".c", buildTarget);
            OutputFileUtil.write(headerWriter, name + ".h", buildTarget);
            if (incremental) {
                stringPool.reset();
            }
        }

        for (var type : types) {
            if (type instanceof ValueType.Object) {
                continue;
            }
            BufferedCodeWriter writer = new BufferedCodeWriter(false);
            BufferedCodeWriter headerWriter = new BufferedCodeWriter(false);
            classGenerator.generateType(writer, headerWriter, type);
            String name = fileNames.fileName(type);
            OutputFileUtil.write(writer, name + ".c", buildTarget);
            OutputFileUtil.write(headerWriter, name + ".h", buildTarget);
            if (incremental) {
                stringPool.reset();
            }
        }
    }

    private boolean isSpecialClass(GenerationContext context, String name) {
        return context.getCharacteristics().isReflectionSpecial(name);
    }

    private void generateCoreGen(BuildTarget buildTarget, GenerationContext context) throws IOException {
        var writer = new BufferedCodeWriter(false);

        var includes = new SimpleIncludeManager(context.getFileNames(), writer);
        includes.init("core_gen.h");
        includes.includeClass("java.lang.Object");
        includes.includeClass("java.lang.Class");

        writer.print("#define TEAVM_CREATE_CLASS_OBJECT ").println(context.getNames()
                .forMethod(new MethodReference(Class.class, "createClass", ClassInfo.class, Class.class)));

        OutputFileUtil.write(writer, "core_gen.h", buildTarget);
    }

    private void generateCoreDefs(BuildTarget buildTarget, GenerationContext context) throws IOException {
        var writer = new BufferedCodeWriter(false);

        var includes = new SimpleIncludeManager(context.getFileNames(), writer);
        includes.init("core_defs.h");

        if (context.getMetadataRequirements().hasName()) {
            writer.println("#define TEAVM_CLASS_NAME_USED 1");
        }
        if (context.getMetadataRequirements().hasSimpleName()) {
            writer.println("#define TEAVM_CLASS_SIMPLE_NAME_USED 1");
        }
        if (context.getMetadataRequirements().hasDeclaringClass()) {
            writer.println("#define TEAVM_CLASS_DECLARING_CLASS_USED 1");
        }
        if (context.getMetadataRequirements().hasEnclosingClass()) {
            writer.println("#define TEAVM_CLASS_ENCLOSING_CLASS_USED 1");
        }
        if (context.getMetadataRequirements().hasClassInit()) {
            writer.println("#define TEAVM_CLASS_INIT_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(ClassInfo.class, "initializeNewInstance",
                Object.class, boolean.class)) != null) {
            writer.println("#define TEAVM_CLASS_INIT_NEW_INSTANCE_USED 1");
        }
        if (context.getMetadataRequirements().hasGetInterfaces()) {
            writer.println("#define TEAVM_CLASS_SUPERINTERFACES_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(ClassInfo.class, "reflection",
                ClassReflectionInfo.class)) != null) {
            writer.println("#define TEAVM_CLASS_REFLECTION_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(ClassReflectionInfo.class, "fieldCount",
                int.class)) != null) {
            writer.println("#define TEAVM_CLASS_REFLECTION_FIELDS_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(ClassReflectionInfo.class, "methodCount",
                int.class)) != null) {
            writer.println("#define TEAVM_CLASS_REFLECTION_METHODS_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(ClassReflectionInfo.class, "annotationCount",
                int.class)) != null) {
            writer.println("#define TEAVM_CLASS_REFLECTION_ANNOTATIONS_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(MethodInfo.class, "checkedExceptionCount",
                int.class)) != null) {
            writer.println("#define TEAVM_METHOD_EXCEPTION_TYPES_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(MethodReflectionInfo.class, "annotationCount",
                int.class)) != null) {
            writer.println("#define TEAVM_METHOD_ANNOTATIONS_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(MethodReflectionInfo.class, "parameterInfoCount",
                int.class)) != null) {
            writer.println("#define TEAVM_METHOD_PARAMETER_ANNOTATIONS_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(FieldReflectionInfo.class, "annotationCount",
                int.class)) != null) {
            writer.println("#define TEAVM_FIELD_ANNOTATIONS_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(FieldReflectionInfo.class, "genericType",
                GenericTypeInfo.class)) != null) {
            writer.println("#define TEAVM_FIELD_GENERIC_TYPE_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(MethodReflectionInfo.class, "genericReturnType",
                GenericTypeInfo.class)) != null
                || context.getDependencies().getMethod(new MethodReference(ParameterInfo.class, "genericType",
                GenericTypeInfo.class)) != null) {
            writer.println("#define TEAVM_METHOD_GENERIC_TYPES_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(MethodReflectionInfo.class, "typeParameterCount",
                int.class)) != null) {
            writer.println("#define TEAVM_METHOD_TYPE_PARAMS_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(ClassReflectionInfo.class, "typeParameterCount",
                int.class)) != null) {
            writer.println("#define TEAVM_CLASS_REFLECTION_TYPE_PARAMS_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(TypeVariableInfo.class, "boundCount",
                int.class)) != null) {
            writer.println("#define TEAVM_TYPE_VARIABLE_BOUNDS_USED 1");
        }
        if (context.getDependencies().getMethod(new MethodReference(ClassReflectionInfo.class, "innerClassCount",
                int.class)) != null) {
            writer.println("#define TEAVM_CLASS_REFLECTION_INNER_CLASSES_USED 1");
        }
        OutputFileUtil.write(writer, "core_defs.h", buildTarget);
    }

    private void generateArrayClassGen(BuildTarget buildTarget, GenerationContext context,
            int classCount) throws IOException {
        var writer = new BufferedCodeWriter(false);

        var includes = new SimpleIncludeManager(context.getFileNames(), writer);
        includes.init("arrayclass_gen.h");
        includes.includeClass("java.lang.Object");

        writer.print("#define TEAVM_OBJECT_CLASS ").println(context.getNames().forClassClass("java.lang.Object"));
        writer.print("#define TEAVM_OBJECT_CLASS_PTR ").println(context.getNames().forClassInstance(
                ValueType.object("java.lang.Object")));
        writer.println("#define TEAVM_DYNAMIC_CLASS_POOL_CAPACITY " + (classCount * 8) + "");

        OutputFileUtil.write(writer, "arrayclass_gen.h", buildTarget);
    }

    private void generateReflectionGen(BuildTarget buildTarget, GenerationContext context) throws IOException {
        var writer = new BufferedCodeWriter(false);

        var includes = new SimpleIncludeManager(context.getFileNames(), writer);
        includes.init("reflection_gen.h");

        for (var boxedType : List.of(
                new BoxedType(ValueType.BOOLEAN, "boolean", "Boolean"),
                new BoxedType(ValueType.BYTE, "byte", "Byte"),
                new BoxedType(ValueType.SHORT, "short", "Short"),
                new BoxedType(ValueType.CHARACTER, "char", "Character"),
                new BoxedType(ValueType.INTEGER, "int", "Integer"),
                new BoxedType(ValueType.LONG, "long", "Long"),
                new BoxedType(ValueType.FLOAT, "float", "Float"),
                new BoxedType(ValueType.DOUBLE, "double", "Double")
        )) {
            var className = "java.lang." + boxedType.className;
            var cls = context.getClassSource().get(className);
            if (cls != null) {
                var boxMethodRef = new MethodReference(className, "valueOf", boxedType.type,
                        ValueType.object(className));
                var boxMethod = cls.getMethod(boxMethodRef.getDescriptor());
                if (boxMethod != null && boxMethod.getProgram() != null) {
                    includes.includeClass(className);
                    writer.print("#define TEAVM_REFLECTION_BOX_").print(boxedType.primitiveName.toUpperCase())
                            .print(" ").println(context.getNames().forMethod(boxMethodRef));
                }
                var unboxMethodRef = new MethodReference(className, boxedType.primitiveName + "Value", boxedType.type);
                var unboxMethod = cls.getMethod(unboxMethodRef.getDescriptor());
                if (unboxMethod != null && unboxMethod.getProgram() != null) {
                    includes.includeClass(className);
                    writer.print("#define TEAVM_REFLECTION_UNBOX_").print(boxedType.primitiveName.toUpperCase())
                            .print(" ").println(context.getNames().forMethod(unboxMethodRef));
                }
            }
        }

        OutputFileUtil.write(writer, "reflection_gen.h", buildTarget);
    }

    private static class BoxedType {
        ValueType type;
        String primitiveName;
        String className;

        BoxedType(ValueType type, String primitiveName, String className) {
            this.type = type;
            this.primitiveName = primitiveName;
            this.className = className;
        }
    }

    private void generateCallSites(BuildTarget buildTarget, GenerationContext context,
            Collection<? extends String> classNames) throws IOException {
        BufferedCodeWriter writer = new BufferedCodeWriter(false);

        IncludeManager includes = new SimpleIncludeManager(context.getFileNames(), writer);
        includes.init("callsites.c");

        if (!incremental) {
            generateFastCallSites(context, writer, includes, classNames);
        }

        OutputFileUtil.write(writer, "callsites.c", buildTarget);
    }

    private void generateFastCallSites(GenerationContext context, CodeWriter writer, IncludeManager includes,
            Collection<? extends String> classNames) {
        var callSites = this.callSites;
        new CallSiteGenerator(context, writer, includes, "teavm_callSites").generate(callSites);
        if (obfuscated) {
            generateCallSitesJson(context.getBuildTarget(), callSites);
        }
    }

    private void generateCallSitesJson(BuildTarget buildTarget, List<? extends CallSiteDescriptor> callSites) {
        try (OutputStream output = buildTarget.createResource("callsites.json");
                Writer writer = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
            writer.append("[\n");
            boolean first = true;
            for (CallSiteDescriptor descriptor : callSites) {
                if (!first) {
                    writer.append(",\n");
                }
                first = false;
                writer.append("{\"id\":").append(Integer.toString(descriptor.getId()));
                writer.append(",\"locations\":[");
                org.teavm.model.lowlevel.CallSiteLocation[] locations = descriptor.getLocations();
                if (locations != null) {
                    boolean firstLocation = true;
                    for (org.teavm.model.lowlevel.CallSiteLocation location : locations) {
                        if (!firstLocation) {
                            writer.append(",");
                        }
                        firstLocation = false;
                        writer.append("{\"class\":");
                        appendJsonString(writer, location.getClassName());
                        writer.append(",\"method\":");
                        appendJsonString(writer, location.getMethodName());
                        writer.append(",\"file\":");
                        appendJsonString(writer, location.getFileName());
                        writer.append(",\"line\":").append(Integer.toString(location.getLineNumber()));
                        writer.append("}");
                    }
                }
                writer.append("]}");
            }
            if (!first) {
                writer.append("\n");
            }
            writer.append("]");
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static void appendJsonString(Writer writer, String string) throws IOException {
        if (string == null) {
            writer.append("null");
            return;
        }

        writer.append("\"");
        JsonUtil.writeEscapedString(writer, string);
        writer.append("\"");
    }

    private void generateStrings(BuildTarget buildTarget, GenerationContext context) throws IOException {
        BufferedCodeWriter writer = new BufferedCodeWriter(false);
        IncludeManager includes = new SimpleIncludeManager(context.getFileNames(), writer);
        includes.init("strings.c");
        BufferedCodeWriter headerWriter = new BufferedCodeWriter(false);

        headerWriter.println("#pragma once");
        headerWriter.println("#include \"runtime.h\"");
        headerWriter.println("extern void teavm_initStringPool();");
        if (!incremental) {
            headerWriter.println("extern TeaVM_String* teavm_stringPool[];");
            headerWriter.println("#define TEAVM_GET_STRING(i) teavm_stringPool[i]");
            headerWriter.println("#define TEAVM_GET_STRING_ADDRESS(i) (teavm_stringPool + i)");

            includes.includePath("strings.h");
            includes.includePath("stringhash.h");
            StringPoolGenerator poolGenerator = new StringPoolGenerator(context, "teavm_stringPool");
            poolGenerator.generate(writer);
            writer.println("void teavm_initStringPool() {").indent();
            poolGenerator.generateStringPoolHeaders(writer, includes);
            writer.outdent().println("}");
        } else {
            writer.println("void teavm_initStringPool() {}");
        }

        OutputFileUtil.write(writer, "strings.c", buildTarget);
        OutputFileUtil.write(headerWriter, "strings.h", buildTarget);
    }

    private VirtualTableProvider createVirtualTableProvider(ListableClassHolderSource classes) {
        VirtualTableBuilder builder = new VirtualTableBuilder(classes);
        var methodsOnCallSites = new LinkedHashSet<MethodReference>();
        methodsOnCallSites.addAll(VirtualTableBuilder.getMethodsUsedOnCallSites(classes, true));
        methodsOnCallSites.addAll(reflection.getVirtualCallSites());
        builder.setMethodsUsedAtCallSites(methodsOnCallSites);
        builder.setMethodCalledVirtually(controller::isVirtual);
        return builder.build();
    }

    private void generateSpecialFunctions(GenerationContext context, CodeWriter writer) {
        IncludeManager includes = new SimpleIncludeManager(context.getFileNames(), writer);
        includes.init("special.c");
        includes.includePath("core.h");
        includes.includePath("string.h");
        ClassGenerationContext classContext = new ClassGenerationContext(context, includes,
                writer.fragment(), null, null);
        generateThrowCCE(classContext, writer);
        generateAllocateStringArray(classContext, writer, includes);
        generateAllocateCharArray(classContext, writer, includes);
        generateCreateString(classContext, writer, includes);
    }

    private void generateThrowCCE(ClassGenerationContext classContext, CodeWriter writer) {
        MethodReference methodRef = new MethodReference(ExceptionHandling.class,
                "throwClassCastException", void.class);
        classContext.importMethod(methodRef, true);
        writer.println("void* teavm_throwClassCastException() {").indent();
        String methodName = classContext.getContext().getNames().forMethod(methodRef);
        writer.println(methodName + "();");
        writer.println("return NULL;");
        writer.outdent().println("}");
    }

    private void generateAllocateStringArray(ClassGenerationContext context, CodeWriter writer,
            IncludeManager includes) {
        NameProvider names = context.getContext().getNames();
        MethodReference allocMethod = new MethodReference(Allocator.class,
                "allocateArray", RuntimeClass.class, int.class, Address.class);
        context.importMethod(allocMethod, true);
        var arrayType = ValueType.parse(String[].class);
        writer.println("TeaVM_Array* teavm_allocateStringArray(int32_t size) {").indent();
        String allocateArrayName = names.forMethod(allocMethod);
        String stringClassName = names.forClassInstance(arrayType);
        writer.print("return (TeaVM_Array*) " + allocateArrayName + "(");
        CodeGeneratorUtil.writeTypeReference(writer, context.getContext(), includes, arrayType);
        writer.println(", size);");
        writer.outdent().println("}");
    }

    private void generateAllocateCharArray(ClassGenerationContext context, CodeWriter writer,
            IncludeManager includes) {
        NameProvider names = context.getContext().getNames();
        MethodReference allocMethod = new MethodReference(Allocator.class,
                "allocateArray", RuntimeClass.class, int.class, Address.class);
        context.importMethod(allocMethod, true);
        includes.includeType(ValueType.parse(char[].class));
        writer.println("TeaVM_Array* teavm_allocateCharArray(int32_t size) {").indent();
        String allocateArrayName = names.forMethod(allocMethod);
        String charClassName = names.forClassInstance(ValueType.arrayOf(ValueType.CHARACTER));
        writer.println("return (TeaVM_Array*) " + allocateArrayName + "(&" + charClassName + ", size);");
        writer.outdent().println("}");
    }

    private void generateCreateString(ClassGenerationContext context, CodeWriter writer, IncludeManager includes) {
        NameProvider names = context.getContext().getNames();
        context.importMethod(CodeGenerationVisitor.ALLOC_METHOD, true);
        includes.includeClass(String.class.getName());
        writer.println("TeaVM_String* teavm_createString(TeaVM_Array* array) {").indent();
        writer.print("TeaVM_String* str = (TeaVM_String*) ").print(names.forMethod(CodeGenerationVisitor.ALLOC_METHOD))
                .print("(&").print(names.forClassInstance(ValueType.object("java.lang.String"))).println(");");
        writer.print("str->characters = array;");
        writer.println("return str;");
        writer.outdent().println("}");
    }

    private void generateProxyGen(BuildTarget buildTarget, GenerationContext context) throws IOException {
        var writer = new BufferedCodeWriter(false);
        var includes = new SimpleIncludeManager(context.getFileNames(), writer);
        includes.init("proxy.c");
        includes.includePath("proxy.h");
        includes.includePath("core.h");
        includes.includePath("reflection.h");
        includes.includePath("strings.h");

        var names = context.getNames();
        var allocArrayRef = new MethodReference(Allocator.class, "allocateArray", RuntimeClass.class, int.class,
                Address.class);
        var getDeclaredMethodRef = new MethodReference(Class.class, "getDeclaredMethod",
                String.class, Class[].class, Method.class);
        var appendInterfaceRef = new MethodReference(Proxy.class, "appendInterface", ClassInfo.class, void.class);
        var registerClassRef = new MethodReference(Proxy.class, "registerClass", ClassInfo.class, void.class);

        var classContext = new ClassGenerationContext(context, includes, writer.fragment(), null, null);

        var classType = ValueType.object(Class.class.getName());
        int methodCount = proxyContext.getMethodCount();

        writer.println("static void* teavm_proxyMethods[" + Math.max(1, methodCount) + "];");
        writer.println();

        writer.println("void* teavm_getProxyMethod(int32_t index) {").indent();
        writer.println("return teavm_proxyMethods[index];");
        writer.outdent().println("}");
        writer.println();

        if (reflection.isProxyReached() && methodCount > 0) {
            includes.includeClass(Class.class.getName());
            includes.includeClass(Allocator.class.getName());

            writer.println("static void* teavm_proxy_getDeclaredMethod("
                    + "TeaVM_Class* cls, void* name, int32_t count, TeaVM_ClassPtr* paramTypes) {").indent();
            writer.print("TeaVM_Array* params = (TeaVM_Array*) ").print(names.forMethod(allocArrayRef))
                    .print("(teavm_getArrayClass((TeaVM_Class*) &")
                    .print(names.forClassInstance(classType))
                    .println("), count);");
            writer.println("for (int32_t i = 0; i < count; i++) {").indent();
            writer.println("TEAVM_ARRAY_AT(params, void*, i) = "
                    + "teavm_getClassObject(teavm_reflection_extractType(&paramTypes[i]));");
            writer.outdent().println("}");
            writer.print("return ").print(names.forMethod(getDeclaredMethodRef))
                    .println("(teavm_getClassObject(cls), name, params);");
            writer.outdent().println("}");
            writer.println();
        }

        writer.println("void teavm_proxy_registerClasses(void) {").indent();

        if (reflection.isProxyReached()) {
            includes.includeClass(Class.class.getName());
            includes.includeClass(Proxy.class.getName());

            for (var entry : proxyContext.getMethodIndices().entrySet()) {
                var methodToAcquire = entry.getKey();
                int index = entry.getValue();
                int paramCount = methodToAcquire.parameterCount();

                var declaringType = ValueType.object(methodToAcquire.getClassName());
                includes.includeType(declaringType);
                context.addType(declaringType);
                int nameIndex = context.getStringPool().getStringIndex(methodToAcquire.getName());

                writer.print("teavm_proxyMethods[" + index + "] = teavm_proxy_getDeclaredMethod(")
                        .print("(TeaVM_Class*) &").print(names.forClassInstance(declaringType))
                        .print(", TEAVM_GET_STRING(" + nameIndex + "), ")
                        .print(paramCount + ", ");
                if (paramCount == 0) {
                    writer.println("NULL);");
                } else {
                    writer.print("(TeaVM_ClassPtr[]) {");
                    for (int i = 0; i < paramCount; i++) {
                        if (i > 0) {
                            writer.print(", ");
                        }
                        writeClassPtr(writer, context, includes, methodToAcquire.parameterType(i));
                    }
                    writer.println("});");
                }
            }

            for (var entry : reflection.getProxyClasses().entrySet()) {
                var itfList = entry.getKey();
                var cls = entry.getValue();
                for (var itf : itfList) {
                    var itfType = ValueType.object(itf);
                    includes.includeType(itfType);
                    context.addType(itfType);
                    writer.print(names.forMethod(appendInterfaceRef))
                            .print("((TeaVM_Class*) &")
                            .print(names.forClassInstance(itfType))
                            .println(");");
                }
                var clsType = ValueType.object(cls);
                includes.includeType(clsType);
                context.addType(clsType);
                writer.print(names.forMethod(registerClassRef))
                        .print("((TeaVM_Class*) &")
                        .print(names.forClassInstance(clsType))
                        .println(");");
            }
        }

        writer.outdent().println("}");

        OutputFileUtil.write(writer, "proxy.c", buildTarget);
    }

    private void writeClassPtr(CodeWriter writer, GenerationContext context, IncludeManager includes,
            ValueType type) {
        int arrayDegree = 0;
        while (type instanceof ValueType.Array) {
            arrayDegree++;
            type = ((ValueType.Array) type).getItemType();
        }
        includes.includeType(type);
        context.addType(type);
        writer.print("{(TeaVM_Class*) &").print(context.getNames().forClassInstance(type))
                .print(", " + arrayDegree + "}");
    }

    private void generateMainFile(GenerationContext context, ListableClassHolderSource classes,
            List<? extends ValueType> types, Collection<? extends ValueType> typeLiterals,
            BuildTarget buildTarget) throws IOException {
        BufferedCodeWriter writer = new BufferedCodeWriter(false);
        IncludeManager includes = new SimpleIncludeManager(fileNames, writer);
        includes.init("main.c");
        includes.includePath("runtime.h");
        includes.includePath("strings.h");

        generateArrayOfClassReferences(context, writer, includes, types);
        generateMain(context, writer, includes, classes, types, typeLiterals);
        OutputFileUtil.write(writer, "main.c", buildTarget);
    }

    private void generateAllFile(GenerationContext context, ListableClassHolderSource classes,
            List<? extends ValueType> types, BuildTarget buildTarget) throws IOException {
        List<String> allFiles = getGeneratedFiles(context, classes, types);

        BufferedCodeWriter writer = new BufferedCodeWriter(false);
        writer.println("#define _XOPEN_SOURCE");
        writer.println("#define __USE_XOPEN");
        writer.println("#define _GNU_SOURCE");

        IncludeManager includes = new SimpleIncludeManager(fileNames, writer);
        includes.init("all.c");
        for (String file : allFiles) {
            includes.includePath(file);
        }

        OutputFileUtil.write(writer, "all.c", buildTarget);

        writer = new BufferedCodeWriter(false);
        for (String file : allFiles) {
            writer.println(file);
        }
        OutputFileUtil.write(writer, "all.txt", buildTarget);
    }

    private List<String> getGeneratedFiles(GenerationContext context, ListableClassHolderSource classes,
            List<? extends ValueType> types) {
        List<String> files = new ArrayList<>();
        files.add("callsites.c");
        files.add("core.c");
        files.add("date.c");
        files.add("edt.c");
        files.add("fiber.c");
        files.add("file.c");
        files.add("heapdump.c");
        files.add("heaptrace.c");
        files.add("log.c");
        files.add("memory.c");
        files.add("references.c");
        files.add("resource.c");
        files.add("proxy.c");
        files.add("special.c");
        files.add("stack.c");
        files.add("string.c");
        files.add("stringhash.c");
        files.add("strings.c");
        files.add("time.c");
        files.add("virtcall.c");
        files.add("arrayclass.c");
        files.add("reflection.c");
        files.add("reflection_signatures.c");

        for (String className : classes.getClassNames()) {
            if (!isSpecialClass(context, className)) {
                files.add(fileNames.fileName(className) + ".c");
            }
        }
        for (ValueType type : types) {
            if (!(type instanceof ValueType.Object)) {
                files.add(fileNames.fileName(type) + ".c");
            }
        }

        files.add("main.c");

        files.sort(String::compareTo);
        return files;
    }

    private void generateArrayOfClassReferences(GenerationContext context, CodeWriter writer, IncludeManager includes,
            List<? extends ValueType> types) {
        var filteredTypes = types.stream()
                .filter(type -> {
                    if (type instanceof ValueType.Object) {
                        if (isSpecialClass(context, ((ValueType.Object) type).getClassName())) {
                            return false;
                        }
                    }
                    return true;
                })
                .collect(Collectors.toList());
        writer.print("TeaVM_Class* teavm_classReferences[" + filteredTypes.size() + "] = {").indent();
        boolean first = true;
        for (ValueType type : filteredTypes) {
            if (!first) {
                writer.print(", ");
            }
            writer.println();
            first = false;
            String typeName = context.getNames().forClassInstance(type);
            includes.includeType(type);
            writer.print("(TeaVM_Class*) &" + typeName);
        }
        if (!first) {
            writer.println();
        }
        writer.outdent().println("};");

        writer.println("int32_t teavm_classReferencesCount = " + filteredTypes.size() + ";");
    }

    private void generateMain(GenerationContext context, CodeWriter writer, IncludeManager includes,
            ListableClassHolderSource classes, List<? extends ValueType> types,
            Collection<? extends ValueType> typeLiterals) {
        var mainFunctionName = controller.getEntryPointName();
        if (mainFunctionName == null) {
            mainFunctionName = "main";
        }

        ClassGenerationContext classContext = new ClassGenerationContext(context, includes, writer.fragment(),
                null, null);

        writer.println("int " + mainFunctionName + "(int argc, char** argv) {").indent();

        writer.println("teavm_beforeInit();");
        writer.println("teavm_initHeap(" + minHeapSize + ", " + maxHeapSize + ");");
        generateVirtualTableHeaders(context, writer);
        writer.println("teavm_initStringPool();");
        for (ValueType type : types) {
            if (type instanceof ValueType.Object) {
                if (isSpecialClass(context, ((ValueType.Object) type).getClassName())) {
                    continue;
                }
            }
            includes.includeType(type);
            writer.println(context.getNames().forClassSystemInitializer(type) + "();");
        }
        writer.println("teavm_afterInitClasses();");
        generateStaticInitializerCalls(classContext, writer, classes);
        for (var type : typeLiterals) {
            if (type instanceof ValueType.Object) {
                if (isSpecialClass(context, ((ValueType.Object) type).getClassName())) {
                    continue;
                }
            }
            writer.print("teavm_getClassObject((TeaVM_Class*) ");
            CodeGeneratorUtil.writeTypeReference(writer, context, includes, type);
            writer.println(");");
        }
        if (!runtimeAsync && context.getClassInitializerInfo().isDynamicInitializer("java.lang.String")) {
            writer.println(context.getNames().forClassInitializer("java.lang.String") + "();");
        }
        generateFiberStart(classContext, writer);

        writer.println("return 0;");

        writer.outdent().println("}");
    }

    private void generateStaticInitializerCalls(ClassGenerationContext context, CodeWriter writer,
            ListableClassReaderSource classes) {
        NameProvider names = context.getContext().getNames();
        Characteristics characteristics = context.getContext().getCharacteristics();
        MethodDescriptor clinitDescriptor = new MethodDescriptor("<clinit>", ValueType.VOID);
        if (classes.getClassNames().contains(GC.class.getName())) {
            MethodReference methodRef = new MethodReference(GC.class.getName(), clinitDescriptor);
            context.importMethod(methodRef, true);
            writer.println(names.forMethod(methodRef) + "();");
        }

        for (String className : classes.getClassNames()) {
            if (className.equals(GC.class.getName())) {
                continue;
            }
            ClassReader cls = classes.get(className);
            if (!characteristics.isStaticInit(cls.getName()) && !characteristics.isStructure(cls.getName())
                    && !characteristics.isReflectionSpecial(cls.getName())) {
                continue;
            }

            if (cls.getMethod(clinitDescriptor) == null) {
                continue;
            }

            MethodReference methodRef = new MethodReference(className, clinitDescriptor);
            context.importMethod(methodRef, true);
            writer.println(names.forMethod(methodRef) + "();");
        }
    }

    private void generateVirtualTableHeaders(GenerationContext context, CodeWriter writer) {
        writer.println("teavm_classClass = (TeaVM_Class*) &" + context.getNames().forClassInstance(
                ValueType.object("java.lang.Class")) + ";");
        writer.println("teavm_objectClass = (TeaVM_Class*) &" + context.getNames().forClassInstance(
                ValueType.object("java.lang.Object")) + ";");
        writer.println("teavm_stringClass = (TeaVM_Class*) &" + context.getNames().forClassInstance(
                ValueType.object("java.lang.String")) + ";");
        writer.println("teavm_charArrayClass = (TeaVM_Class*) &" + context.getNames().forClassInstance(
                ValueType.arrayOf(ValueType.CHARACTER)) + ";");
        writer.println("teavm_initClasses();");
    }

    private void generateFiberStart(ClassGenerationContext context, CodeWriter writer) {
        NameProvider names = context.getContext().getNames();
        var startRef = new MethodReference(runtimeAsync ? CFiber.class : Fiber.class, "startMain",
                String[].class, void.class);
        context.importMethod(startRef, true);
        writer.println(names.forMethod(startRef) + "(teavm_parseArguments(argc, argv));");
        if (!runtimeAsync) {
            // CFiber.startMain processes queue itself, in a dedicated fiber
            var processRef = new MethodReference(EventQueue.class, "process", void.class);
            context.importMethod(processRef, true);
            writer.println(names.forMethod(processRef) + "();");
        }
    }

    class FiberIntrinsic implements Intrinsic {
        @Override
        public boolean canHandle(MethodReference method) {
            if (!method.getClassName().equals(Fiber.class.getName())) {
                return false;
            }
            switch (method.getName()) {
                case "setCurrentThread":
                    return true;
                default:
                    return false;
            }
        }

        @Override
        public void apply(IntrinsicContext context, InvocationExpr invocation) {
            switch (invocation.getMethod().getName()) {
                case "setCurrentThread":
                    MethodReference methodRef = new MethodReference(Thread.class,
                            "setCurrentThread", Thread.class, void.class);
                    context.importMethod(methodRef, true);
                    context.writer().print(context.names().forMethod(methodRef)).print("(");
                    context.emit(invocation.getArguments().get(0));
                    context.writer().print(")");
                    break;
            }
        }
    }

    @Override
    public String[] getPlatformTags() {
        var result = new ArrayList<>(List.of(Platforms.C, Platforms.LOW_LEVEL, Platforms.OWN_GC));
        if (runtimeAsync) {
            result.add(Platforms.RUNTIME_ASYNC);
        }
        return result.toArray(new String[0]);
    }

    @Override
    public boolean isAsyncSupported() {
        return true;
    }

    @Override
    public boolean isAlwaysAsync() {
        return runtimeAsync;
    }

    @Override
    public InliningFilterFactory getInliningFilter() {
        return new LowLevelInliningFilterFactory(characteristics);
    }
}
