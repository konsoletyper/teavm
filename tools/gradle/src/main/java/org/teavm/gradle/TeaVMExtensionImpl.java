/*
 *  Copyright 2023 Alexey Andreev.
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
package org.teavm.gradle;

import groovy.lang.Closure;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import javax.inject.Inject;
import org.gradle.api.Action;
import org.gradle.api.InvalidUserDataException;
import org.gradle.api.Named;
import org.gradle.api.NamedDomainObjectContainer;
import org.gradle.api.Project;
import org.gradle.api.model.ObjectFactory;
import org.teavm.gradle.api.JSModuleType;
import org.teavm.gradle.api.OptimizationLevel;
import org.teavm.gradle.api.SourceFilePolicy;
import org.teavm.gradle.api.TeaVMCConfiguration;
import org.teavm.gradle.api.TeaVMCommonConfiguration;
import org.teavm.gradle.api.TeaVMConfiguration;
import org.teavm.gradle.api.TeaVMDevServerConfiguration;
import org.teavm.gradle.api.TeaVMExtension;
import org.teavm.gradle.api.TeaVMJSConfiguration;
import org.teavm.gradle.api.TeaVMWasmGCConfiguration;
import org.teavm.gradle.api.TeaVMWebConfiguration;
import org.teavm.gradle.api.WasmDebugInfoLevel;
import org.teavm.gradle.api.WasmDebugInfoLocation;

class TeaVMExtensionImpl extends TeaVMBaseExtensionImpl implements TeaVMExtension {
    private TeaVMJSConfiguration js;
    private TeaVMWasmGCConfiguration wasmGC;
    private TeaVMCConfiguration c;
    private TeaVMCommonConfiguration all;
    private NamedDomainObjectContainer<TeaVMJSConfiguration> jsBuilds;
    private NamedDomainObjectContainer<TeaVMWasmGCConfiguration> wasmGCBuilds;
    private NamedDomainObjectContainer<TeaVMCConfiguration> cBuilds;
    private static final Pattern BUILD_NAME_PATTERN = Pattern.compile("[a-zA-Z][a-zA-Z0-9]*");

    TeaVMExtensionImpl(Project project, ObjectFactory objectFactory) {
        super(project, objectFactory);
        js = objectFactory.newInstance(TeaVMJSConfiguration.class);
        wasmGC = objectFactory.newInstance(TeaVMWasmGCConfiguration.class);
        c = objectFactory.newInstance(TeaVMCConfiguration.class);
        all = objectFactory.newInstance(TeaVMCommonConfiguration.class);
        inherit(js, all);
        inherit(wasmGC, all);
        inherit(c, all);
        setupDefaults();

        jsBuilds = objectFactory.domainObjectContainer(TeaVMJSConfiguration.class, name -> {
            validateBuildName(name);
            var build = objectFactory.newInstance(NamedJSConfiguration.class, name);
            inheritJs(build, js, name);
            return build;
        });
        wasmGCBuilds = objectFactory.domainObjectContainer(TeaVMWasmGCConfiguration.class, name -> {
            validateBuildName(name);
            var build = objectFactory.newInstance(NamedWasmGCConfiguration.class, name);
            inheritWasmGC(build, wasmGC, name);
            return build;
        });
        cBuilds = objectFactory.domainObjectContainer(TeaVMCConfiguration.class, name -> {
            validateBuildName(name);
            var build = objectFactory.newInstance(NamedCConfiguration.class, name);
            inheritC(build, c, name);
            return build;
        });
    }

    private static void validateBuildName(String name) {
        if (!BUILD_NAME_PATTERN.matcher(name).matches()) {
            throw new InvalidUserDataException("Invalid TeaVM build name '" + name + "'. Build name must start "
                    + "with a letter and contain only letters and digits");
        }
    }

    private void setupDefaults() {
        setupJsDefaults();
        setupWasmGCDefaults();
        setupCDefaults();
        setupAllDefaults();
    }

    private void setupJsDefaults() {
        var isDebug = property("debug").map(Boolean::parseBoolean).orElse(false);
        var isNotDebug = isDebug.map(x -> !x);
        js.getRelativePathInOutputDir().convention("js");
        js.getObfuscated().convention(property("js.obfuscated").map(Boolean::parseBoolean).orElse(isNotDebug));
        js.getSourceMap().convention(property("js.sourceMap").map(Boolean::parseBoolean).orElse(isDebug));
        js.getStrict().convention(property("js.strict").map(Boolean::parseBoolean).orElse(false));
        js.getModuleType().convention(property("js.moduleType").map(JSModuleType::valueOf).orElse(JSModuleType.UMD));
        js.getEntryPointName().convention("main");
        js.getTargetFileName().convention(project.provider(() -> project.getName() + ".js"));
        js.getAddedToWebApp().convention(property("js.addedToWebApp").map(Boolean::parseBoolean).orElse(false));
        js.getOptimization().convention(property("js.optimization").map(OptimizationLevel::valueOf)
                .orElse(isDebug.map(x -> x ? OptimizationLevel.NONE : OptimizationLevel.BALANCED)));
        js.getSourceFilePolicy().convention(property("js.sourceFilePolicy")
                .map(SourceFilePolicy::valueOf)
                .orElse(SourceFilePolicy.LINK_LOCAL_FILES));
        js.getDevServer().getStackDeobfuscated().convention(property("js.devServer.stackDeobfuscated")
                .map(Boolean::parseBoolean).orElse(isDebug));
        js.getDevServer().getIndicator().convention(property("js.devServer.indicator").map(Boolean::parseBoolean));
        js.getDevServer().getAutoReload().convention(property("js.devServer.autoReload").map(Boolean::parseBoolean));
        js.getDevServer().getPort().convention(property("js.devServer.port").map(Integer::parseInt));
        js.getDevServer().getProxyUrl().convention(property("js.devServer.proxy.url"));
        js.getDevServer().getProxyPath().convention(property("js.devServer.proxy.path"));
        js.getDevServer().getProcessMemory().convention(property("js.devServer.memory").map(Integer::parseInt));
    }

    private void setupWasmGCDefaults() {
        var isDebug = property("debug").map(Boolean::parseBoolean).orElse(false);
        var isNotDebug = isDebug.map(x -> !x);
        wasmGC.getRelativePathInOutputDir().convention("wasm-gc");
        wasmGC.getOptimization().convention(property("wasm-gc.optimization").map(OptimizationLevel::valueOf)
                .orElse(isDebug.map(x -> x ? OptimizationLevel.NONE : OptimizationLevel.AGGRESSIVE)));
        wasmGC.getTargetFileName().convention(project.provider(() -> project.getName() + ".wasm"));
        wasmGC.getAddedToWebApp().convention(property("wasm-gc.addedToWebApp")
                .map(Boolean::parseBoolean).orElse(false));
        wasmGC.getStrict().convention(property("wasm-gc.strict").map(Boolean::parseBoolean).orElse(true));
        wasmGC.getCopyRuntime().convention(property("wasm-gc.copyRuntime").map(Boolean::parseBoolean).orElse(true));
        wasmGC.getObfuscated().convention(property("wasm-gc.obfuscated").map(Boolean::parseBoolean)
                .orElse(isNotDebug));
        wasmGC.getDisassembly().convention(property("wasm-gc.disassembly").map(Boolean::parseBoolean).orElse(false));
        wasmGC.getDebugInfoLocation().convention(property("wasm-gc.debugInformation.location")
                .map(v -> WasmDebugInfoLocation.valueOf(v.toUpperCase())).orElse(WasmDebugInfoLocation.EXTERNAL));
        wasmGC.getDebugInfoLevel().convention(property("wasm-gc.debugInformation.level")
                .map(v -> WasmDebugInfoLevel.valueOf(v.toUpperCase())).orElse(WasmDebugInfoLevel.DEOBFUSCATION));
        wasmGC.getSourceMap().convention(property("wasm-gc.sourceMap").map(Boolean::parseBoolean).orElse(isDebug));
        wasmGC.getSourceFilePolicy().convention(property("wasm-gc.sourceFilePolicy")
                .map(SourceFilePolicy::valueOf)
                .orElse(SourceFilePolicy.LINK_LOCAL_FILES));
        wasmGC.getModularRuntime().convention(property("wasm-gc.modularRuntime")
                .map(Boolean::parseBoolean).orElse(false));
        wasmGC.getMinDirectBuffersSize().convention(property("wasm-gc.minDirectBuffersSize")
                .map(Integer::parseInt)
                .orElse(2));
        wasmGC.getMaxDirectBuffersSize().convention(property("wasm-gc.maxDirectBuffersSize")
                .map(Integer::parseInt)
                .orElse(32));
        wasmGC.getImportedWasmMemory().convention(property("wasm-gc.importedMemory")
                .map(Boolean::parseBoolean)
                .orElse(false));
        wasmGC.getSharedBuffer().convention(property("wasm-gc.sharedBuffer")
                .map(Boolean::parseBoolean)
                .orElse(false));
        wasmGC.getRuntimeAsync().convention(property("wasm-gc.runtimeAsync")
                .map(Boolean::parseBoolean)
                .orElse(false));

        wasmGC.getEmscripten().getEnabled().convention(false);
        wasmGC.getEmscripten().getCompilerArgs().convention(property("wasm-gc.emscripten.compilerArgs")
                .map(c -> List.of(c.split(" ")))
                .orElse(Collections.emptyList()));
        wasmGC.getEmscripten().getExportedFunctions().convention(Collections.emptyList());

        wasmGC.getDevServer().getAutoReload().convention(property("wasm-gc.devServer.autoReload")
                .map(Boolean::parseBoolean));
        wasmGC.getDevServer().getPort().convention(property("wasm-gc.devServer.port").map(Integer::parseInt));
        wasmGC.getDevServer().getProxyUrl().convention(property("wasm-gc.devServer.proxy.url"));
        wasmGC.getDevServer().getProxyPath().convention(property("wasm-gc.devServer.proxy.path"));
        wasmGC.getDevServer().getProcessMemory().convention(property("wasm-gc.devServer.memory")
                .map(Integer::parseInt));
    }

    private void setupCDefaults() {
        var isDebug = property("debug").map(Boolean::parseBoolean).orElse(false);
        c.getRelativePathInOutputDir().convention("c");
        c.getMinHeapSize().convention(1);
        c.getMaxHeapSize().convention(16);
        c.getHeapDump().convention(property("c.heapDump").map(Boolean::parseBoolean).orElse(false));
        c.getShortFileNames().convention(property("c.shortFileName").map(Boolean::parseBoolean).orElse(true));
        c.getOptimization().convention(property("c.optimization").map(OptimizationLevel::valueOf)
                .orElse(isDebug.map(x -> x ? OptimizationLevel.NONE : OptimizationLevel.AGGRESSIVE)));
        c.getObfuscated().convention(true);
    }

    private void setupAllDefaults() {
        var isDebug = property("debug").map(Boolean::parseBoolean).orElse(false);
        all.getOutputDir().convention(project.getLayout().getBuildDirectory().dir("generated/teavm"));
        all.getDebugInformation().convention(property("debugInformation").map(Boolean::parseBoolean)
                .orElse(isDebug));
        all.getOptimization().convention(OptimizationLevel.BALANCED);
        all.getFastGlobalAnalysis().convention(property("fastGlobalAnalysis").map(Boolean::parseBoolean).orElse(false));
        all.getAsyncEnabled().convention(property("asyncEnabled").map(Boolean::parseBoolean).orElse(false));
        all.getRuntimeAsync().convention(property("runtimeAsync").map(Boolean::parseBoolean).orElse(true));
        all.getAssertionsRemoved().convention(property("assertionsRemoved").map(Boolean::parseBoolean)
                .orElse(false));
        all.getOutOfProcess().convention(property("outOfProcess").map(Boolean::parseBoolean).orElse(false));
        all.getProcessMemory().convention(property("processMemory").map(Integer::parseInt).orElse(512));
    }

    @Override
    public TeaVMJSConfiguration getJs() {
        return js;
    }

    @Override
    public void js(Action<TeaVMJSConfiguration> action) {
        action.execute(getJs());
    }

    @Override
    public void js(Closure<?> action) {
        action.rehydrate(getJs(), action.getOwner(), action.getThisObject()).call();
    }

    @Override
    public NamedDomainObjectContainer<TeaVMJSConfiguration> getJsBuilds() {
        return jsBuilds;
    }

    @Override
    public void js(String name, Action<TeaVMJSConfiguration> action) {
        action.execute(jsBuilds.maybeCreate(name));
    }

    @Override
    public void js(String name, Closure<?> action) {
        action.rehydrate(jsBuilds.maybeCreate(name), action.getOwner(), action.getThisObject()).call();
    }

    @Override
    public TeaVMWasmGCConfiguration getWasmGC() {
        return wasmGC;
    }

    @Override
    public void wasmGC(Action<TeaVMWasmGCConfiguration> action) {
        action.execute(getWasmGC());
    }

    @Override
    public void wasmGC(Closure<?> action) {
        action.rehydrate(getWasmGC(), action.getOwner(), action.getThisObject()).call();
    }

    @Override
    public NamedDomainObjectContainer<TeaVMWasmGCConfiguration> getWasmGCBuilds() {
        return wasmGCBuilds;
    }

    @Override
    public void wasmGC(String name, Action<TeaVMWasmGCConfiguration> action) {
        action.execute(wasmGCBuilds.maybeCreate(name));
    }

    @Override
    public void wasmGC(String name, Closure<?> action) {
        action.rehydrate(wasmGCBuilds.maybeCreate(name), action.getOwner(), action.getThisObject()).call();
    }

    @Override
    public TeaVMCConfiguration getC() {
        return c;
    }

    @Override
    public void c(Action<TeaVMCConfiguration> action) {
        action.execute(c);
    }

    @Override
    public void c(Closure<?> action) {
        action.rehydrate(getC(), action.getOwner(), action.getThisObject()).call();
    }

    @Override
    public NamedDomainObjectContainer<TeaVMCConfiguration> getCBuilds() {
        return cBuilds;
    }

    @Override
    public void c(String name, Action<TeaVMCConfiguration> action) {
        action.execute(cBuilds.maybeCreate(name));
    }

    @Override
    public void c(String name, Closure<?> action) {
        action.rehydrate(cBuilds.maybeCreate(name), action.getOwner(), action.getThisObject()).call();
    }

    @Override
    public TeaVMCommonConfiguration getAll() {
        return all;
    }

    @Override
    public void all(Action<TeaVMCommonConfiguration> action) {
        action.execute(getAll());
    }

    @Override
    public void all(Closure<?> action) {
        action.rehydrate(getAll(), action.getOwner(), action.getThisObject()).call();
    }

    private static void inherit(TeaVMCommonConfiguration target, TeaVMCommonConfiguration source) {
        target.getMainClass().convention(source.getMainClass());
        target.getOutputDir().convention(source.getOutputDir());
        target.getDebugInformation().convention(source.getDebugInformation());
        target.getFastGlobalAnalysis().convention(source.getFastGlobalAnalysis());
        target.getAsyncEnabled().convention(source.getAsyncEnabled());
        target.getRuntimeAsync().convention(source.getRuntimeAsync());
        target.getAssertionsRemoved().convention(source.getAssertionsRemoved());
        target.getProperties().putAll(source.getProperties());

        target.getOutOfProcess().convention(source.getOutOfProcess());
        target.getProcessMemory().convention(source.getProcessMemory());
    }

    private static void inheritJs(TeaVMJSConfiguration target, TeaVMJSConfiguration source, String name) {
        inheritWeb(target, source, name);
        target.getObfuscated().convention(source.getObfuscated());
        target.getStrict().convention(source.getStrict());
        target.getModuleType().convention(source.getModuleType());
        target.getSourceMap().convention(source.getSourceMap());
        target.getEntryPointName().convention(source.getEntryPointName());
        target.getSourceFilePolicy().convention(source.getSourceFilePolicy());
        target.getMaxTopLevelNames().convention(source.getMaxTopLevelNames());
        inheritDevServer(target.getDevServer(), source.getDevServer());
        target.getDevServer().getStackDeobfuscated().convention(source.getDevServer().getStackDeobfuscated());
        target.getDevServer().getIndicator().convention(source.getDevServer().getIndicator());
    }

    @SuppressWarnings("deprecation")
    private static void inheritWasmGC(TeaVMWasmGCConfiguration target, TeaVMWasmGCConfiguration source,
            String name) {
        inheritWeb(target, source, name);
        target.getObfuscated().convention(source.getObfuscated());
        target.getStrict().convention(source.getStrict());
        target.getCopyRuntime().convention(source.getCopyRuntime());
        target.getDisassembly().convention(source.getDisassembly());
        target.getDebugInfoLocation().convention(source.getDebugInfoLocation());
        target.getDebugInfoLevel().convention(source.getDebugInfoLevel());
        target.getSourceMap().convention(source.getSourceMap());
        target.getSourceFilePolicy().convention(source.getSourceFilePolicy());
        target.getModularRuntime().convention(source.getModularRuntime());
        target.getMinDirectBuffersSize().convention(source.getMinDirectBuffersSize());
        target.getMaxDirectBuffersSize().convention(source.getMaxDirectBuffersSize());
        target.getImportedWasmMemory().convention(source.getImportedWasmMemory());
        target.getSharedBuffer().convention(source.getSharedBuffer());
        target.getEmscripten().getEnabled().convention(source.getEmscripten().getEnabled());
        target.getEmscripten().getCompilerArgs().convention(source.getEmscripten().getCompilerArgs());
        target.getEmscripten().getExportedFunctions().convention(source.getEmscripten().getExportedFunctions());
        inheritDevServer(target.getDevServer(), source.getDevServer());
    }

    private static void inheritC(TeaVMCConfiguration target, TeaVMCConfiguration source, String name) {
        inheritConfiguration(target, source);
        target.getRelativePathInOutputDir().convention(source.getRelativePathInOutputDir().map(p -> p + "-" + name));
        target.getMinHeapSize().convention(source.getMinHeapSize());
        target.getMaxHeapSize().convention(source.getMaxHeapSize());
        target.getHeapDump().convention(source.getHeapDump());
        target.getShortFileNames().convention(source.getShortFileNames());
        target.getObfuscated().convention(source.getObfuscated());
    }

    private static void inheritWeb(TeaVMWebConfiguration target, TeaVMWebConfiguration source, String name) {
        inheritConfiguration(target, source);
        target.getRelativePathInOutputDir().convention(source.getRelativePathInOutputDir());
        target.getAddedToWebApp().convention(source.getAddedToWebApp());
        target.getTargetFileName().convention(source.getTargetFileName().map(fileName -> {
            var dot = fileName.lastIndexOf('.');
            return dot > 0
                    ? fileName.substring(0, dot) + "-" + name + fileName.substring(dot)
                    : fileName + "-" + name;
        }));
    }

    private static void inheritConfiguration(TeaVMConfiguration target, TeaVMConfiguration source) {
        inherit(target, source);
        target.getOptimization().convention(source.getOptimization());
        target.getPreservedClasses().addAll(source.getPreservedClasses());
        target.getSkip().convention(source.getSkip());
    }

    private static void inheritDevServer(TeaVMDevServerConfiguration target, TeaVMDevServerConfiguration source) {
        target.getAutoReload().convention(source.getAutoReload());
        target.getPort().convention(source.getPort());
        target.getProxyUrl().convention(source.getProxyUrl());
        target.getProxyPath().convention(source.getProxyPath());
        target.getStaticDirs().from(source.getStaticDirs());
        target.getStaticServePath().convention(source.getStaticServePath());
        target.getResourceRoots().addAll(source.getResourceRoots());
        target.getResourceServePath().convention(source.getResourceServePath());
        target.getProcessMemory().convention(source.getProcessMemory());
    }

    abstract static class NamedJSConfiguration implements TeaVMJSConfiguration, Named {
        private final String name;

        @Inject
        public NamedJSConfiguration(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }
    }

    abstract static class NamedWasmGCConfiguration implements TeaVMWasmGCConfiguration, Named {
        private final String name;

        @Inject
        public NamedWasmGCConfiguration(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }
    }

    abstract static class NamedCConfiguration implements TeaVMCConfiguration, Named {
        private final String name;

        @Inject
        public NamedCConfiguration(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }
    }
}
