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
package org.teavm.backend.wasm.generate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.teavm.backend.wasm.BaseWasmFunctionRepository;
import org.teavm.backend.wasm.WasmFunctionTypes;
import org.teavm.backend.wasm.generate.classes.WasmGCClassGenerator;
import org.teavm.backend.wasm.generate.classes.WasmGCClassInfoProvider;
import org.teavm.backend.wasm.generate.classes.WasmGCCustomTypeMapperFactory;
import org.teavm.backend.wasm.generate.classes.WasmGCSupertypeFunctionProvider;
import org.teavm.backend.wasm.generate.classes.WasmGCTypeMapper;
import org.teavm.backend.wasm.generate.methods.WasmGCMethodGenerator;
import org.teavm.backend.wasm.generate.strings.WasmGCStringProvider;
import org.teavm.backend.wasm.intrinsics.WasmGCBodyIntrinsic;
import org.teavm.backend.wasm.intrinsics.WasmGCInlineIntrinsic;
import org.teavm.backend.wasm.model.WasmArray;
import org.teavm.backend.wasm.model.WasmFunction;
import org.teavm.backend.wasm.model.WasmModule;
import org.teavm.backend.wasm.model.WasmStructure;
import org.teavm.backend.wasm.model.WasmTag;
import org.teavm.backend.wasm.vtable.WasmGCVirtualTableProvider;
import org.teavm.dependency.DependencyInfo;
import org.teavm.diagnostics.Diagnostics;
import org.teavm.model.ClassHierarchy;
import org.teavm.model.ClassReaderSource;
import org.teavm.model.ListableClassHolderSource;
import org.teavm.model.MethodReference;
import org.teavm.model.analysis.ClassInitializerInfo;
import org.teavm.model.analysis.ClassMetadataRequirements;
import org.teavm.model.classes.TagRegistry;
import org.teavm.model.classes.VirtualTableBuilder;
import org.teavm.model.util.AsyncMethodFinder;
import org.teavm.parsing.resource.ResourceProvider;
import org.teavm.vm.intrinsic.IntrinsicProvider;

public class WasmGCDeclarationsGenerator {
    public final ClassHierarchy hierarchy;
    public final WasmModule module;
    public final WasmFunctionTypes functionTypes;
    private final WasmGCClassGenerator classGenerator;
    private final WasmGCMethodGenerator methodGenerator;
    public final WasmGCVirtualTableProvider virtualTables;
    private List<WasmGCInitializerContributor> initializerContributors = new ArrayList<>();
    private Collection<MethodReference> additionalMethodsOnCallSites;

    public WasmGCDeclarationsGenerator(
            WasmModule module,
            ListableClassHolderSource classes,
            ClassReaderSource originalClasses,
            ResourceProvider resources,
            ClassLoader classLoader,
            ClassInitializerInfo classInitializerInfo,
            DependencyInfo dependencyInfo,
            Diagnostics diagnostics,
            List<WasmGCCustomTypeMapperFactory> customTypeMapperFactories,
            Predicate<MethodReference> isVirtual,
            boolean strict,
            String entryPoint,
            Collection<MethodReference> additionalMethodsOnCallSites,
            IntrinsicProvider<WasmGCInlineIntrinsic> callSiteIntrinsics,
            IntrinsicProvider<WasmGCBodyIntrinsic> bodyIntrinsics
    ) {
        this.module = module;
        hierarchy = new ClassHierarchy(classes);
        this.additionalMethodsOnCallSites = additionalMethodsOnCallSites;
        virtualTables = createVirtualTableProvider(classes, isVirtual);
        functionTypes = new WasmFunctionTypes(module);
        var names = new WasmGCNameProvider();
        methodGenerator = new WasmGCMethodGenerator(
                module,
                hierarchy,
                classes,
                resources,
                classLoader,
                virtualTables,
                classInitializerInfo,
                functionTypes,
                names,
                diagnostics,
                bodyIntrinsics,
                callSiteIntrinsics,
                dependencyInfo,
                strict,
                entryPoint,
                initializerContributors::add
        );
        var tags = new TagRegistry(classes, hierarchy);
        var metadataRequirements = new ClassMetadataRequirements(dependencyInfo);
        classGenerator = new WasmGCClassGenerator(
                module,
                classes,
                originalClasses,
                hierarchy,
                dependencyInfo,
                functionTypes,
                tags,
                metadataRequirements,
                virtualTables,
                methodGenerator,
                names,
                classInitializerInfo,
                customTypeMapperFactories
        );
        methodGenerator.setClassInfoProvider(classGenerator);
        methodGenerator.setStrings(classGenerator.strings);
        methodGenerator.setSupertypeFunctions(classGenerator.getSupertypeProvider());
        methodGenerator.setStandardClasses(classGenerator.standardClasses);
        methodGenerator.setTypeMapper(classGenerator.typeMapper);
    }

    public void setCompactMode(boolean compactMode) {
        methodGenerator.setCompactMode(compactMode);
        classGenerator.setCompactMode(compactMode);
    }

    public void setFriendlyToDebugger(boolean friendlyToDebugger) {
        methodGenerator.setFriendlyToDebugger(friendlyToDebugger);
    }

    public WasmGCClassInfoProvider classInfoProvider() {
        return classGenerator;
    }

    public WasmGCTypeMapper typeMapper() {
        return classGenerator.typeMapper;
    }

    public BaseWasmFunctionRepository functions() {
        return methodGenerator;
    }

    public WasmGCSupertypeFunctionProvider supertypeFunctions() {
        return classGenerator.getSupertypeProvider();
    }

    public void setRuntimeFiber(boolean runtimeFiber) {
        methodGenerator.setRuntimeFiber(runtimeFiber);
        classGenerator.setClassInitEntryProvider(className -> methodGenerator.needsClassInitEntry(className)
                ? methodGenerator.createClassInitEntry(className)
                : null);
    }

    public void setAsyncMethodFinder(AsyncMethodFinder asyncMethodFinder) {
        var asyncSplitMethods = asyncMethodFinder.getAsyncFamilyMethods();
        classGenerator.setAsyncSplitMethods(asyncSplitMethods);
        methodGenerator.setAsyncMethods(asyncMethodFinder.getAsyncMethods());
        methodGenerator.setAsyncSplitMethods(asyncSplitMethods);
    }

    public void generate() {
        var lastTypeIndex = 0;
        do {
            generateRound();
            for (var i = lastTypeIndex; i < module.types.size(); ++i) {
                var type = module.types.get(i);
                if (type instanceof WasmStructure) {
                    ((WasmStructure) type).init();
                } else if (type instanceof WasmArray) {
                    ((WasmArray) type).init();
                }
            }
            lastTypeIndex = module.types.size();
        } while (methodGenerator.hasSomethingToGenerate() || classGenerator.hasSomethingToGenerate());
    }

    private void generateRound() {
        boolean somethingGenerated;
        do {
            somethingGenerated = false;
            somethingGenerated |= methodGenerator.process();
            somethingGenerated |= classGenerator.process();
        } while (somethingGenerated);
    }

    public void contributeToInitializer(WasmFunction function) {
        var contributors = new ArrayList<>(List.of(classGenerator, classGenerator.strings));
        contributors.addAll(initializerContributors);
        for (var contributor : contributors) {
            contributor.contributeToInitializerDefinitions(function);
        }
        for (var contributor : contributors) {
            contributor.contributeToInitializer(function);
        }
    }

    private WasmGCVirtualTableProvider createVirtualTableProvider(ListableClassHolderSource classes,
            Predicate<MethodReference> isVirtual) {
        var methodsOnCallSites = new LinkedHashSet<>(VirtualTableBuilder.getMethodsUsedOnCallSites(classes, true));
        methodsOnCallSites.addAll(additionalMethodsOnCallSites);
        return new WasmGCVirtualTableProvider(classes, methodsOnCallSites, isVirtual);
    }

    public WasmFunction dummyInitializer() {
        return methodGenerator.getDummyInitializer();
    }

    public WasmGCNameProvider names() {
        return methodGenerator.names;
    }

    public WasmGCStringProvider strings() {
        return classGenerator.strings;
    }

    public WasmTag exceptionTag() {
        return methodGenerator.getGenerationContext().getExceptionTag();
    }

    public void addToInitializer(Consumer<WasmFunction> contributor) {
        methodGenerator.getGenerationContext().addToInitializer(contributor);
    }
}
