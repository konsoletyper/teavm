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
package org.teavm.backend.wasm.generate.methods;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.teavm.backend.wasm.BaseWasmFunctionRepository;
import org.teavm.backend.wasm.WasmFunctionTypes;
import org.teavm.backend.wasm.generate.WasmGCInitializerContributor;
import org.teavm.backend.wasm.generate.WasmGCNameProvider;
import org.teavm.backend.wasm.generate.classes.WasmGCClassInfo;
import org.teavm.backend.wasm.generate.classes.WasmGCClassInfoProvider;
import org.teavm.backend.wasm.generate.classes.WasmGCStandardClasses;
import org.teavm.backend.wasm.generate.classes.WasmGCSupertypeFunctionProvider;
import org.teavm.backend.wasm.generate.classes.WasmGCTypeMapper;
import org.teavm.backend.wasm.generate.strings.WasmGCStringProvider;
import org.teavm.backend.wasm.intrinsics.WasmGCBodyIntrinsic;
import org.teavm.backend.wasm.intrinsics.WasmGCInlineIntrinsic;
import org.teavm.backend.wasm.model.WasmFunction;
import org.teavm.backend.wasm.model.WasmGlobal;
import org.teavm.backend.wasm.model.WasmModule;
import org.teavm.backend.wasm.model.WasmType;
import org.teavm.backend.wasm.model.instruction.WasmBreak;
import org.teavm.backend.wasm.model.instruction.WasmCatchClause;
import org.teavm.backend.wasm.model.instruction.WasmInstructionBuilder;
import org.teavm.backend.wasm.model.instruction.WasmInstructionList;
import org.teavm.backend.wasm.model.instruction.WasmInt32Constant;
import org.teavm.backend.wasm.model.instruction.WasmReturn;
import org.teavm.backend.wasm.model.instruction.WasmUnreachable;
import org.teavm.backend.wasm.optimization.WasmDeadCodeEliminator;
import org.teavm.backend.wasm.optimization.WasmDeadStoreOptimizer;
import org.teavm.backend.wasm.optimization.WasmIdentityCopyOptimizer;
import org.teavm.backend.wasm.optimization.WasmInstructionsOptimizer;
import org.teavm.backend.wasm.optimization.WasmLocalsOptimizer;
import org.teavm.backend.wasm.transformation.CoroutineTransformation;
import org.teavm.backend.wasm.vtable.WasmGCVirtualTableProvider;
import org.teavm.dependency.DependencyInfo;
import org.teavm.diagnostics.Diagnostics;
import org.teavm.interop.Async;
import org.teavm.interop.Export;
import org.teavm.interop.Import;
import org.teavm.interop.StaticInit;
import org.teavm.model.CallLocation;
import org.teavm.model.ClassHierarchy;
import org.teavm.model.ElementModifier;
import org.teavm.model.Instruction;
import org.teavm.model.ListableClassHolderSource;
import org.teavm.model.MethodHolder;
import org.teavm.model.MethodReader;
import org.teavm.model.MethodReference;
import org.teavm.model.Program;
import org.teavm.model.TextLocation;
import org.teavm.model.ValueType;
import org.teavm.model.Variable;
import org.teavm.model.analysis.ClassInitializerInfo;
import org.teavm.model.instructions.NullConstantInstruction;
import org.teavm.model.util.InstructionVariableMapper;
import org.teavm.model.util.UsageExtractor;
import org.teavm.parsing.resource.ResourceProvider;
import org.teavm.vm.intrinsic.IntrinsicProvider;

public class WasmGCMethodGenerator implements BaseWasmFunctionRepository {
    private static final MethodReference MONITOR_ENTER = new MethodReference(Object.class, "monitorEnter",
            Object.class, void.class);
    private static final MethodReference MONITOR_EXIT = new MethodReference(Object.class, "monitorExit",
            Object.class, void.class);
    private static final int CLASS_INIT_NOT_STARTED = 0;
    private static final int CLASS_INIT_IN_PROGRESS = 1;
    private static final int CLASS_INIT_DONE = 2;
    private WasmModule module;
    private ClassHierarchy hierarchy;
    private ListableClassHolderSource classes;
    private ResourceProvider resources;
    private ClassLoader classLoader;
    private WasmGCVirtualTableProvider virtualTables;
    private ClassInitializerInfo classInitInfo;
    private WasmFunctionTypes functionTypes;
    private WasmGCSupertypeFunctionProvider supertypeFunctions;
    public final WasmGCNameProvider names;
    private Diagnostics diagnostics;
    private WasmGCTypeMapper typeMapper;
    private IntrinsicProvider<WasmGCBodyIntrinsic> bodyIntrinsics;
    private IntrinsicProvider<WasmGCInlineIntrinsic> inlineIntrinsics;
    private Queue<Runnable> queue = new ArrayDeque<>();
    private Map<MethodReference, WasmFunction> staticMethods = new HashMap<>();
    private Map<MethodReference, WasmFunction> instanceMethods = new HashMap<>();
    private boolean friendlyToDebugger;
    private WasmGCGenerationContext context;
    private WasmFunction dummyInitializer;
    private WasmGCClassInfoProvider classInfoProvider;
    private WasmGCStandardClasses standardClasses;
    private WasmGCStringProvider strings;
    private boolean strict;
    private String entryPoint;
    private Consumer<WasmGCInitializerContributor> initializerContributors;
    private boolean compactMode;
    private DependencyInfo dependency;
    private Set<MethodReference> asyncMethods = Set.of();
    private Set<MethodReference> asyncSplitMethods = Set.of();
    private CoroutineTransformation coroutineTransformation;
    private boolean runtimeAsync;

    public WasmGCMethodGenerator(
            WasmModule module,
            ClassHierarchy hierarchy,
            ListableClassHolderSource classes,
            ResourceProvider resources,
            ClassLoader classLoader,
            WasmGCVirtualTableProvider virtualTables,
            ClassInitializerInfo classInitInfo,
            WasmFunctionTypes functionTypes,
            WasmGCNameProvider names,
            Diagnostics diagnostics,
            IntrinsicProvider<WasmGCBodyIntrinsic> bodyIntrinsics,
            IntrinsicProvider<WasmGCInlineIntrinsic> inlineIntrinsics,
            DependencyInfo dependency,
            boolean strict,
            String entryPoint,
            Consumer<WasmGCInitializerContributor> initializerContributors
    ) {
        this.module = module;
        this.hierarchy = hierarchy;
        this.classes = classes;
        this.resources = resources;
        this.classLoader = classLoader;
        this.virtualTables = virtualTables;
        this.classInitInfo = classInitInfo;
        this.functionTypes = functionTypes;
        this.names = names;
        this.diagnostics = diagnostics;
        this.bodyIntrinsics = bodyIntrinsics;
        this.inlineIntrinsics = inlineIntrinsics;
        this.dependency = dependency;
        this.strict = strict;
        this.entryPoint = entryPoint;
        this.initializerContributors = initializerContributors;
    }

    public void setAsyncMethods(Set<MethodReference> asyncMethods) {
        this.asyncMethods = asyncMethods;
    }

    public void setRuntimeAsync(boolean runtimeAsync) {
        this.runtimeAsync = runtimeAsync;
    }

    public void setAsyncSplitMethods(Set<MethodReference> asyncSplitMethods) {
        this.asyncSplitMethods = asyncSplitMethods;
    }

    public void setCompactMode(boolean compactMode) {
        this.compactMode = compactMode;
    }

    public void setTypeMapper(WasmGCTypeMapper typeMapper) {
        this.typeMapper = typeMapper;
    }

    public void setFriendlyToDebugger(boolean friendlyToDebugger) {
        this.friendlyToDebugger = friendlyToDebugger;
    }

    public void setClassInfoProvider(WasmGCClassInfoProvider classInfoProvider) {
        this.classInfoProvider = classInfoProvider;
    }

    public void setStandardClasses(WasmGCStandardClasses standardClasses) {
        this.standardClasses = standardClasses;
    }

    public void setSupertypeFunctions(WasmGCSupertypeFunctionProvider supertypeFunctions) {
        this.supertypeFunctions = supertypeFunctions;
    }

    public void setStrings(WasmGCStringProvider strings) {
        this.strings = strings;
    }

    public boolean process() {
        if (queue.isEmpty()) {
            return false;
        }
        while (!queue.isEmpty()) {
            queue.remove().run();
        }
        return true;
    }

    public boolean hasSomethingToGenerate() {
        return !queue.isEmpty();
    }

    @Override
    public WasmFunction forStaticMethod(MethodReference methodReference) {
        return staticMethods.computeIfAbsent(methodReference, this::createStaticFunction);
    }

    private WasmFunction createStaticFunction(MethodReference methodReference) {
        var cls = classes.get(methodReference.getClassName());
        MethodHolder method = null;
        if (cls != null) {
            method = cls.getMethod(methodReference.getDescriptor());
        }

        var returnType = typeMapper.mapType(methodReference.getReturnType());
        var parameterTypes = new WasmType[methodReference.parameterCount()];
        var isImported = method != null && method.hasModifier(ElementModifier.NATIVE)
                && method.getAnnotations().get(Import.class.getName()) != null;
        for (var i = 0; i < parameterTypes.length; ++i) {
            var type = methodReference.parameterType(i);
            parameterTypes[i] = isImported && isBufferType(type)
                    ? WasmType.INT32
                    : typeMapper.mapType(type);
        }
        var function = new WasmFunction(functionTypes.of(returnType, parameterTypes));
        function.setName(names.topLevel(names.suggestForMethod(methodReference)));
        module.functions.add(function);
        function.setJavaMethod(methodReference);

        if (method != null) {
            if (method.hasModifier(ElementModifier.STATIC)) {
                var finalMethod = method;
                queue.add(() -> generateMethodBody(finalMethod, function));
            }
            var exportAnnot = method.getAnnotations().get(Export.class.getName());
            if (exportAnnot != null) {
                function.setExportName(exportAnnot.getValue("name").getString());
            }
        } else {
            function.getBody().builder().unreachable();
        }

        return function;
    }

    static boolean isBufferType(ValueType type) {
        if (!(type instanceof ValueType.Object)) {
            return false;
        }
        switch (((ValueType.Object) type).getClassName()) {
            case "java.nio.Buffer":
            case "java.nio.ByteBuffer":
            case "java.nio.ShortBuffer":
            case "java.nio.CharBuffer":
            case "java.nio.IntBuffer":
            case "java.nio.LongBuffer":
            case "java.nio.FloatBuffer":
            case "java.nio.DoubleBuffer":
                return true;
            default:
                return false;
        }
    }

    @Override
    public WasmFunction forInstanceMethod(MethodReference methodReference) {
        return instanceMethods.computeIfAbsent(methodReference, this::createInstanceFunction);
    }

    private WasmFunction createInstanceFunction(MethodReference methodReference) {
        var returnType = typeMapper.mapType(methodReference.getReturnType());
        var parameterTypes = new WasmType[methodReference.parameterCount() + 1];
        var compactMethod = compactMode
                && typeMapper.mapType(ValueType.object(methodReference.getClassName())) instanceof WasmType.Reference;
        parameterTypes[0] = compactMethod
                ? WasmType.ANY
                : typeMapper.mapType(ValueType.object(methodReference.getClassName()));
        for (var i = 0; i < methodReference.parameterCount(); ++i) {
            parameterTypes[i + 1] = typeMapper.mapType(methodReference.parameterType(i));
        }
        var function = new WasmFunction(functionTypes.of(returnType, parameterTypes));
        function.setName(names.topLevel(names.suggestForMethod(methodReference)));
        module.functions.add(function);
        function.setJavaMethod(methodReference);

        var cls = classes.get(methodReference.getClassName());
        if (cls != null) {
            var method = cls.getMethod(methodReference.getDescriptor());
            if (method != null && !method.hasModifier(ElementModifier.STATIC)) {
                queue.add(() -> generateMethodBody(method, function));
            }
            var exportAnnot = method.getAnnotations().get(Export.class.getName());
            if (exportAnnot != null) {
                function.setExportName(exportAnnot.getValue("name").getString());
            }
        }

        return function;
    }

    private void generateMethodBody(MethodHolder method, WasmFunction function) {
        try {
            var bodyIntrinsic = bodyIntrinsics.getIntrinsic(method.getReference());
            if (bodyIntrinsic != null) {
                generateCustomMethodBody(bodyIntrinsic, method.getReference(), function);
            } else if (!method.hasModifier(ElementModifier.NATIVE)) {
                if (method.getProgram() != null) {
                    generateRegularMethodBody(method, function);
                } else {
                    function.getBody().builder().unreachable();
                }
            } else {
                generateNativeMethodBody(method, function);
            }
        } catch (Throwable e) {
            var buffer = new StringWriter();
            var printWriter = new PrintWriter(buffer);
            e.printStackTrace(printWriter);
            diagnostics.error(new CallLocation(method.getReference()),
                    "Failed generating method body due to internal exception: " + buffer);
            function.getBody().clear();
            function.getBody().add(new WasmUnreachable());
        }
    }

    private void generateCustomMethodBody(WasmGCBodyIntrinsic intrinsic, MethodReference method,
            WasmFunction function) {
        intrinsic.apply(method, function);
        var isSuspend = asyncMethods.contains(method);
        if (isSuspend) {
            if (coroutineTransformation == null) {
                coroutineTransformation = new CoroutineTransformation(functionTypes, this, classInfoProvider);
            }
            coroutineTransformation.transform(function);
        }
    }


    private void generateRegularMethodBody(MethodHolder method, WasmFunction function) {
        Objects.requireNonNull(method.getProgram());
        eliminateMultipleNullConstantUsages(method.getProgram());

        var firstVar = method.hasModifier(ElementModifier.STATIC) ? 1 : 0;
        var isSuspend = asyncMethods.contains(method.getReference())
                && method.getAnnotations().get(Async.class.getName()) == null;

        addInitializerErase(method, function);
        
        var codeGen = new WasmCodeGenerator(context, asyncSplitMethods);
        codeGen.setRuntimeAsync(runtimeAsync);
        wrapSynchronizedMethod(method, codeGen, function, firstVar, isSuspend);
        new WasmDeadCodeEliminator().optimize(function);
        if (function.getBody().getLast() instanceof WasmReturn) {
            function.getBody().getLast().delete();
        }
        new WasmInstructionsOptimizer().optimize(function);
        new WasmDeadStoreOptimizer().optimize(function);
        var localsOptimizer = new WasmLocalsOptimizer();
        localsOptimizer.setFriendlyToDebugger(friendlyToDebugger);
        localsOptimizer.optimize(function);
        new WasmIdentityCopyOptimizer().visitMany(function.getBody());
        new WasmInstructionsOptimizer().optimize(function);
        if (isSuspend) {
            if (coroutineTransformation == null) {
                coroutineTransformation = new CoroutineTransformation(functionTypes, this, classInfoProvider);
            }
            coroutineTransformation.transform(function);
        }
    }

    private void wrapSynchronizedMethod(MethodHolder method, WasmCodeGenerator codeGen,
            WasmFunction function, int firstVar, boolean isSuspend) {
        if (!method.hasModifier(ElementModifier.SYNCHRONIZED)) {
            codeGen.generate(method.getProgram(), method.getReference(), function, function.getBody(),
                    firstVar, isSuspend);
            return;
        }

        var builder = function.getBody().builder();

        var catchBlock = builder.block(function.getType().getSingleReturnType());
        var tryWrapper = catchBlock.block(WasmType.EXN);

        var tryCatch = tryWrapper.try_();
        tryCatch.getCatches().add(new WasmCatchClause(null, true, tryWrapper.list));
        codeGen.setReturnBlock(catchBlock.list);
        codeGen.generate(method.getProgram(), method.getReference(), function, tryCatch.getBody(),
                firstVar, isSuspend);
        tryCatch.getBody().add(new WasmBreak(catchBlock.list));
        tryWrapper.unreachable();

        var prologueBuilder = new WasmInstructionList().builder();
        generateMonitor(method, function, prologueBuilder);
        codeGen.monitorEnter(prologueBuilder);
        function.getBody().addFirst(prologueBuilder.list);

        generateMonitor(method, function, catchBlock);
        codeGen.monitorExit(catchBlock);
        catchBlock.throw_(null);

        generateMonitor(method, function, builder);
        codeGen.monitorExit(builder);
    }

    private void generateMonitor(MethodHolder method, WasmFunction function, WasmInstructionBuilder builder) {
        if (method.hasModifier(ElementModifier.STATIC)) {
            generateClassLiteral(builder, method.getOwnerName());
        } else {
            builder.getLocal(function.getLocalVariables().get(0));
        }
    }

    private void generateClassLiteral(WasmInstructionBuilder builder, String className) {
        var arg = context.classInfoProvider().getClassInfo(className).getPointer();
        var classInfoType = context.classInfoProvider().reflectionTypes().classInfo();
        builder
                .getGlobal(arg)
                .call(classInfoType.classObjectFunction());
    }

    /*
     * Null constant shared between several instructions may get contradictory types (since in Wasm GC
     * even null has a type), so we give each instruction its own null constant, inserted right before it.
     * Phi inputs are left intact: WasmCodeGenerator takes type of null from the phi receiver.
     * We don't insert anything for phi inputs, since otherwise we'd have to care about position of
     * definition of exception handler phi inputs within protected block.
     */
    private void eliminateMultipleNullConstantUsages(Program program) {
        var nulls = new boolean[program.variableCount()];
        var insnUsageCount = new int[program.variableCount()];
        var phiUsageCount = new int[program.variableCount()];
        var locations = new TextLocation[program.variableCount()];
        var usageExtractor = new UsageExtractor();
        for (var block : program.getBasicBlocks()) {
            for (var insn : block) {
                insn.acceptVisitor(usageExtractor);
                var usedVars = usageExtractor.getUsedVariables();
                if (usedVars != null) {
                    for (var usedVar : usedVars) {
                        insnUsageCount[usedVar.getIndex()]++;
                    }
                }
                if (insn instanceof NullConstantInstruction) {
                    var index  = ((NullConstantInstruction) insn).getReceiver().getIndex();
                    nulls[index] = true;
                    locations[index] = insn.getLocation();
                }
            }
            for (var phi : block.getPhis()) {
                for (var input : phi.getIncomings()) {
                    phiUsageCount[input.getValue().getIndex()]++;
                }
            }
        }

        var hasSomethingToUpdate = false;
        for (var i = 0; i < program.variableCount(); ++i) {
            if (nulls[i]) {
                if (insnUsageCount[i] == 0 || insnUsageCount[i] + phiUsageCount[i] <= 1) {
                    nulls[i] = false;
                } else {
                    hasSomethingToUpdate = true;
                }
            }
        }
        if (!hasSomethingToUpdate) {
            return;
        }

        var mapFunction = new Function<Variable, Variable>() {
            Instruction instruction;

            @Override
            public Variable apply(Variable variable) {
                if (variable.getIndex() >= nulls.length || !nulls[variable.getIndex()]) {
                    return variable;
                }
                var nullConstant = new NullConstantInstruction();
                nullConstant.setReceiver(program.createVariable());
                nullConstant.setLocation(locations[variable.getIndex()]);
                instruction.insertPrevious(nullConstant);
                return nullConstant.getReceiver();
            }
        };
        var mapper = new InstructionVariableMapper(mapFunction);

        for (var block : program.getBasicBlocks()) {
            for (var insn : block) {
                if (insn instanceof NullConstantInstruction nullConst) {
                    var index = nullConst.getReceiver().getIndex();
                    if (index < nulls.length && nulls[index] && phiUsageCount[index] == 0) {
                        insn.delete();
                    }
                } else {
                    mapFunction.instruction = insn;
                    insn.acceptVisitor(mapper);
                }
            }
        }
    }

    private void generateNativeMethodBody(MethodHolder method, WasmFunction function) {
        var importAnnot = method.getAnnotations().get(Import.class.getName());
        if (importAnnot == null) {
            diagnostics.error(new CallLocation(method.getReference()), "Method is not annotated with {{c0}}",
                    Import.class.getName());
            return;
        }

        function.setImportName(importAnnot.getValue("name").getString());
        var moduleName = importAnnot.getValue("module");
        function.setImportModule(moduleName != null ? moduleName.getString() : "teavm");
    }

    private void addInitializerErase(MethodReader method, WasmFunction function) {
        if (needsClassInitEntry(method.getOwnerName())) {
            return;
        }
        if (method.hasModifier(ElementModifier.STATIC) && method.getName().equals("<clinit>")
                && method.parameterCount() == 0 && classInitInfo.isDynamicInitializer(method.getOwnerName())) {
            var classInfoStruct = classInfoProvider.reflectionTypes().classInfo();
            var classInfo = classInfoProvider.getClassInfo(method.getOwnerName());
            var body = function.getBody().builder();
            body
                    .funcRef(getDummyInitializer())
                    .setGlobal(classInfo.getInitializerPointer());
            if (classInfoStruct.initializerIndex() >= 0) {
                body
                        .getGlobal(classInfo.getPointer())
                        .funcRef(getDummyInitializer())
                        .structSet(classInfoStruct.structure(), classInfoStruct.initializerIndex());
            }
        }
    }

    public WasmGCGenerationContext getGenerationContext() {
        if (context == null) {
            context = new WasmGCGenerationContext(
                    module,
                    virtualTables,
                    typeMapper,
                    functionTypes,
                    classes,
                    resources,
                    classLoader,
                    hierarchy,
                    this,
                    supertypeFunctions,
                    classInfoProvider,
                    standardClasses,
                    strings,
                    inlineIntrinsics,
                    names,
                    strict,
                    entryPoint,
                    initializerContributors,
                    diagnostics,
                    classInitInfo,
                    dependency
            );
        }
        return context;
    }

    public boolean needsClassInitEntry(String className) {
        if (!runtimeAsync) {
            return false;
        }
        var cls = classes.get(className);
        return cls == null || cls.getAnnotations().get(StaticInit.class.getName()) == null;
    }

    public WasmFunction createClassInitEntry(String className) {
        var classInfo = classInfoProvider.getClassInfo(className);
        var baseName = names.suggestForClass(className);

        var state = new WasmGlobal(names.topLevel(baseName + "@initState"), WasmType.INT32);
        state.getInitialValue().add(new WasmInt32Constant(CLASS_INIT_NOT_STARTED));
        module.globals.add(state);

        var function = new WasmFunction(functionTypes.of(null));
        function.setName(names.topLevel(baseName + "@init"));
        function.setReferenced(true);
        module.functions.add(function);

        var clinit = forStaticMethod(new MethodReference(className, "<clinit>", ValueType.VOID));
        var monitorEnter = forStaticMethod(MONITOR_ENTER);
        var monitorExit = forStaticMethod(MONITOR_EXIT);
        var classInfoStruct = classInfoProvider.reflectionTypes().classInfo();

        var builder = function.getBody().builder();
        emitClassObject(builder, classInfo);
        builder.call(monitorEnter);

        var exitBlock = builder.block();
        exitBlock
                .getGlobal(state)
                .branch(exitBlock)
                .i32Const(CLASS_INIT_IN_PROGRESS)
                .setGlobal(state);

        var doneBlock = exitBlock.block();
        var caughtBlock = doneBlock.block(WasmType.EXN);
        var tryCatch = caughtBlock.try_();
        tryCatch.getCatches().add(new WasmCatchClause(null, true, caughtBlock.list));
        tryCatch.getBody().builder()
                .call(clinit)
                .breakTo(doneBlock);
        caughtBlock.unreachable();
        doneBlock
                .i32Const(CLASS_INIT_NOT_STARTED)
                .setGlobal(state);
        emitClassObject(doneBlock, classInfo);
        doneBlock
                .call(monitorExit)
                .throw_(null);

        exitBlock
                .i32Const(CLASS_INIT_DONE)
                .setGlobal(state)
                .funcRef(getDummyInitializer())
                .setGlobal(classInfo.getInitializerPointer());
        if (classInfoStruct.initializerIndex() >= 0) {
            exitBlock
                    .getGlobal(classInfo.getPointer())
                    .funcRef(getDummyInitializer())
                    .structSet(classInfoStruct.structure(), classInfoStruct.initializerIndex());
        }

        emitClassObject(builder, classInfo);
        builder.call(monitorExit);
        return function;
    }

    private void emitClassObject(WasmInstructionBuilder builder, WasmGCClassInfo classInfo) {
        builder
                .getGlobal(classInfo.getPointer())
                .call(classInfoProvider.reflectionTypes().classInfo().classObjectFunction());
    }

    public WasmFunction getDummyInitializer() {
        if (dummyInitializer == null) {
            dummyInitializer = new WasmFunction(functionTypes.of(null));
            dummyInitializer.setName(names.topLevel("teavm@dummyInitializer"));
            dummyInitializer.setReferenced(true);
            module.functions.add(dummyInitializer);
        }
        return dummyInitializer;
    }
}
