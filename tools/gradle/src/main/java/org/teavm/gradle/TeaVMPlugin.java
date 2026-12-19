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

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ResolvedArtifact;
import org.gradle.api.artifacts.component.ModuleComponentIdentifier;
import org.gradle.api.artifacts.component.ProjectComponentIdentifier;
import org.gradle.api.artifacts.result.ResolvedDependencyResult;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.VerificationType;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.file.SourceDirectorySet;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.WarPlugin;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.bundling.War;
import org.teavm.gradle.api.DevServerTargetType;
import org.teavm.gradle.api.TeaVMConfiguration;
import org.teavm.gradle.api.TeaVMDevServerConfiguration;
import org.teavm.gradle.api.TeaVMExtension;
import org.teavm.gradle.api.TeaVMWebConfiguration;
import org.teavm.gradle.config.ArtifactCoordinates;
import org.teavm.gradle.tasks.CopyEmscriptenStubTask;
import org.teavm.gradle.tasks.CopyWasmGCRuntimeTask;
import org.teavm.gradle.tasks.DevServerTask;
import org.teavm.gradle.tasks.DisasmWebAssemblyTask;
import org.teavm.gradle.tasks.EmscriptenTask;
import org.teavm.gradle.tasks.GenerateCTask;
import org.teavm.gradle.tasks.GenerateJavaScriptTask;
import org.teavm.gradle.tasks.GenerateWasmGCTask;
import org.teavm.gradle.tasks.StopJavaScriptDevServerTask;
import org.teavm.gradle.tasks.TeaVMTask;

public class TeaVMPlugin implements Plugin<Project> {
    public static final String EXTENSION_NAME = "teavm";
    public static final String SOURCE_SET_NAME = "teavm";
    public static final String JS_TASK_NAME = "generateJavaScript";
    public static final String JS_DEV_SERVER_TASK_NAME = "javaScriptDevServer";
    public static final String WASM_GC_DEV_SERVER_TASK_NAME = "wasmGCDevServer";
    public static final String STOP_DEV_SERVER_TASK_NAME = "stopDevServer";
    public static final String WASM_GC_TASK_NAME = "generateWasmGC";
    public static final String BUILD_WASM_GC_TASK_NAME = "buildWasmGC";
    public static final String WASM_GC_COPY_RUNTIME_TASK_NAME = "copyWasmGCRuntime";
    public static final String WASM_GC_DISASSEMBLY_TASK_NAME = "disasmWasmGC";
    public static final String WASM_GC_EMSCRIPTEN_STUB_TASK_NAME = "emscriptenStubWasmGC";
    public static final String WASM_GC_EMSCRIPTEN_TASK_NAME = "emscriptenWasmGC";
    public static final String C_TASK_NAME = "generateC";
    public static final String CONFIGURATION_NAME = "teavm";
    public static final String CLASSPATH_CONFIGURATION_NAME = "teavmClasspath";
    public static final String TASK_GROUP = "TeaVM";
    private ObjectFactory objectFactory;

    @Inject
    public TeaVMPlugin(ObjectFactory objectFactory) {
        this.objectFactory = objectFactory;
    }

    @Override
    public void apply(Project project) {
        registerExtension(project);
        registerConfiguration(project);
        registerSourceSet(project);
        registerTasks(project);
        addDependencies(project);
        setupWarTask(project);
        TeaVMTestConfigurator.configure(project, project.getExtensions().getByType(TeaVMExtension.class).getTests());
    }

    private void registerExtension(Project project) {
        var extension = new TeaVMExtensionImpl(project, objectFactory);
        project.getExtensions().add(TeaVMExtension.class, EXTENSION_NAME, extension);
    }

    private void registerConfiguration(Project project) {
        var teavm = project.getConfigurations().create(CONFIGURATION_NAME);
        var teavmClasspath = project.getConfigurations().create(CLASSPATH_CONFIGURATION_NAME);
        project.getConfigurations().configureEach(config -> {
            if (config.getName().equals(JavaPlugin.RUNTIME_CLASSPATH_CONFIGURATION_NAME)) {
                teavmClasspath.extendsFrom(config);
            }
            if (config.getName().equals(JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME)) {
                config.extendsFrom(teavm);
            }
        });
        teavmClasspath.extendsFrom(teavm);
    }

    private void registerSourceSet(Project project) {
        var sourceSets = project.getExtensions().findByType(SourceSetContainer.class);
        if (sourceSets != null) {
            var sourceSet = sourceSets.create(SOURCE_SET_NAME);
            var main = sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME).getOutput();
            sourceSet.setRuntimeClasspath(sourceSet.getRuntimeClasspath().plus(main)
                    .plus(project.getConfigurations().getByName(CLASSPATH_CONFIGURATION_NAME)));
            sourceSet.setCompileClasspath(sourceSet.getCompileClasspath().plus(main)
                    .plus(project.getConfigurations().getByName(JavaPlugin.COMPILE_CLASSPATH_CONFIGURATION_NAME)));
            sourceSet.java(java -> { });
            project.getDependencies().add(JavaPlugin.TEST_IMPLEMENTATION_CONFIGURATION_NAME, sourceSet.getOutput());
        }
    }

    private void registerTasks(Project project) {
        var compilerConfig = project.getConfigurations().detachedConfiguration(
                project.getDependencies().create(ArtifactCoordinates.TOOLS));
        var cliConfig = project.getConfigurations().detachedConfiguration(
                project.getDependencies().create(ArtifactCoordinates.DEV_SERVER_RUNNER));
        registerJsTask(project, compilerConfig);
        registerJsDevServerTasks(project, cliConfig);
        registerWasmGCTask(project, compilerConfig);
        registerCTask(project, compilerConfig);
    }

    private void registerJsTask(Project project, Configuration configuration) {
        var extension = project.getExtensions().getByType(TeaVMExtension.class);
        project.getTasks().register(JS_TASK_NAME, GenerateJavaScriptTask.class, task -> {
            var js = extension.getJs();
            applyToTask(js, task, configuration);
            task.getObfuscated().convention(js.getObfuscated());
            task.getModuleType().convention(js.getModuleType());
            task.getSourceMap().convention(js.getSourceMap());
            task.getTargetFileName().convention(js.getTargetFileName());
            task.getStrict().convention(js.getStrict());
            task.getEntryPointName().convention(js.getEntryPointName());
            task.getSourceFilePolicy().convention(js.getSourceFilePolicy());
            task.getMaxTopLevelNames().convention(js.getMaxTopLevelNames());

            setupSources(task.getSourceFiles(), project);
        });
    }

    private void registerJsDevServerTasks(Project project, Configuration configuration) {
        var extension = project.getExtensions().getByType(TeaVMExtension.class);
        var allProjects = new HashSet<String>();
        collectProjects(project.getRootProject(), allProjects);
        project.getTasks().register(JS_DEV_SERVER_TASK_NAME, DevServerTask.class, task -> {
            var js = extension.getJs();
            task.setGroup(TASK_GROUP);
            task.getAllProjectPaths().addAll(allProjects);
            task.getProjectPath().set(project.getPath());
            task.getTargetType().set(DevServerTargetType.JS);
            applyCommonDevServerProperties(task, js, js.getDevServer());
            task.getJsModuleType().convention(js.getModuleType());
            task.getServerClasspath().from(configuration);
            task.getStackDeobfuscated().convention(js.getDevServer().getStackDeobfuscated());
            task.getIndicator().convention(js.getDevServer().getIndicator());

            var sourceSets = project.getExtensions().findByType(SourceSetContainer.class);
            if (sourceSets != null) {
                task.getClasspath().from(sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME).getOutput());
                task.getClasspath().from(sourceSets.getByName(SOURCE_SET_NAME).getOutput());
            }

            setupSources(task.getSourceFiles(), project);
        });

        project.getTasks().register(WASM_GC_DEV_SERVER_TASK_NAME, DevServerTask.class, task -> {
            var wasmGC = extension.getWasmGC();
            task.setGroup(TASK_GROUP);
            task.getAllProjectPaths().addAll(allProjects);
            task.getProjectPath().set(project.getPath());
            task.getTargetType().set(DevServerTargetType.WASM_GC);
            applyCommonDevServerProperties(task, wasmGC, wasmGC.getDevServer());
            task.getWasmSharedBuffer().convention(wasmGC.getSharedBuffer());
            task.getWasmModularRuntime().convention(wasmGC.getModularRuntime());
            task.getServerClasspath().from(configuration);

            var sourceSets = project.getExtensions().findByType(SourceSetContainer.class);
            if (sourceSets != null) {
                task.getClasspath().from(sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME).getOutput());
                task.getClasspath().from(sourceSets.getByName(SOURCE_SET_NAME).getOutput());
            }

            setupSources(task.getSourceFiles(), project);
        });

        project.getTasks().register(STOP_DEV_SERVER_TASK_NAME, StopJavaScriptDevServerTask.class, task -> {
            task.setGroup(TASK_GROUP);
            task.getAllProjectPaths().addAll(allProjects);
            task.getProjectPath().set(project.getPath());
        });
    }

    private static void applyCommonDevServerProperties(DevServerTask task, TeaVMWebConfiguration config,
            TeaVMDevServerConfiguration devServer) {
        task.getMainClass().convention(config.getMainClass());
        task.getClasspath().from(task.getProject().getConfigurations().getByName(CLASSPATH_CONFIGURATION_NAME));
        task.getPreservedClasses().addAll(config.getPreservedClasses());
        task.getProcessMemory().convention(devServer.getProcessMemory());
        task.getProperties().putAll(config.getProperties());
        task.getAsyncEnabled().convention(config.getAsyncEnabled());
        task.getTargetFilePath().convention(config.getRelativePathInOutputDir());
        task.getTargetFileName().convention(config.getTargetFileName());
        task.getAutoReload().convention(devServer.getAutoReload());
        task.getPort().convention(devServer.getPort());
        task.getProxyUrl().convention(devServer.getProxyUrl());
        task.getProxyPath().convention(devServer.getProxyPath());
        task.getStaticDirs().from(devServer.getStaticDirs());
        task.getStaticServePath().convention(devServer.getStaticServePath());
        task.getResourceRoots().addAll(devServer.getResourceRoots());
        task.getResourceServePath().convention(devServer.getResourceServePath());
        task.getProcessMemory().convention(devServer.getProcessMemory());
    }

    private static void collectProjects(Project project, Set<String> collector) {
        if (!collector.add(project.getPath())) {
            return;
        }
        for (var child : project.getChildProjects().values()) {
            collectProjects(child, collector);
        }
    }

    private void addSourceDirs(Project project, List<File> result) {
        var sourceSets = project.getExtensions().findByType(SourceSetContainer.class);
        if (sourceSets != null) {
            for (var sourceSet : sourceSets) {
                result.addAll(sourceSet.getAllJava().getSourceDirectories().getFiles());
            }
        }
    }

    private void registerWasmGCTask(Project project, Configuration configuration) {
        var sourceSets = project.getExtensions().findByType(SourceSetContainer.class);
        var extension = project.getExtensions().getByType(TeaVMExtension.class);
        var emscriptenEnabled = extension.getWasmGC().getEmscripten().getEnabled();

        var cppSourceSet = project.getObjects().sourceDirectorySet("emcc", "Emscripten input files");
        sourceSets.all(sourceSet -> {
            sourceSet.getExtensions().add("emcc", cppSourceSet);
            cppSourceSet.srcDir("src/" + sourceSet.getName() + "/emcc");
        });

        var genTask = project.getTasks().register(WASM_GC_TASK_NAME, GenerateWasmGCTask.class, task -> {
            var wasmGC = extension.getWasmGC();
            applyToTask(wasmGC, task, configuration);
            task.getTargetFileName().convention(wasmGC.getTargetFileName());
            task.getObfuscated().convention(wasmGC.getObfuscated());
            task.getStrict().convention(wasmGC.getStrict());
            task.getSourceMap().convention(wasmGC.getSourceMap());
            task.getSourceFilePolicy().convention(wasmGC.getSourceFilePolicy());
            task.getMinDirectBuffersSize().convention(wasmGC.getMinDirectBuffersSize());
            task.getSharedBuffer().convention(wasmGC.getSharedBuffer());
            task.getDebugInfoLocation().convention(wasmGC.getDebugInfoLocation());
            task.getPreservedClasses().addAll(emscriptenEnabled
                    .map(enabled -> enabled ? List.of("org.teavm.runtime.heap.Heap") : Collections.emptyList()));
            setupSources(task.getSourceFiles(), project);
        }).get();

        var copyRuntime = extension.getWasmGC().getCopyRuntime();
        var copyRuntimeTask = project.getTasks().register(WASM_GC_COPY_RUNTIME_TASK_NAME, CopyWasmGCRuntimeTask.class,
                task -> {
                    task.setGroup(TASK_GROUP);
                    task.onlyIf(t -> copyRuntime.getOrElse(false));
                    var fileName = extension.getWasmGC().getTargetFileName().map(x -> x + "-runtime.js");
                    task.getOutputFile().convention(extension.getWasmGC().getOutputDir()
                            .flatMap(d -> d.dir(extension.getWasmGC().getRelativePathInOutputDir()))
                            .flatMap(d -> d.file(fileName)));
                    task.getDeobfuscator().convention(extension.getWasmGC().getDebugInformation());
                    var deobfuscatorFileName = extension.getWasmGC().getTargetFileName()
                            .map(x -> x + "-deobfuscator.wasm");
                    task.getDeobfuscatorOutputFile().convention(extension.getWasmGC().getOutputDir()
                            .flatMap(d -> d.dir(extension.getWasmGC().getRelativePathInOutputDir()))
                            .flatMap(d -> d.file(deobfuscatorFileName)));
                    task.getModular().convention(extension.getWasmGC().getModularRuntime());
                    task.getObfuscated().convention(extension.getWasmGC().getObfuscated());
                });

        var disassembly = extension.getWasmGC().getDisassembly();
        var disasmTask = project.getTasks().register(WASM_GC_DISASSEMBLY_TASK_NAME, DisasmWebAssemblyTask.class,
                task -> {
                    task.setGroup(TASK_GROUP);
                    task.dependsOn(genTask);
                    task.onlyIf(t -> disassembly.getOrElse(false));
                    task.getHtml().set(true);
                    task.getInputFile().convention(project.getLayout().dir(genTask.getOutputDir())
                            .flatMap(x -> x.file(genTask.getTargetFileName())));
                    var fileName = extension.getWasmGC().getTargetFileName().map(x -> {
                        if (x.endsWith(".wasm")) {
                            x = x.substring(0, x.length() - 5);
                        }
                        return x + ".wast.html";
                    });
                    task.getOutputFile().convention(project.getLayout().dir(genTask.getOutputDir())
                            .flatMap(d -> d.file(fileName)));
                });

        var emscriptenExtDir = project.getLayout().getBuildDirectory().dir("generated/emscripten/stub");
        var emscriptenStubTask = project.getTasks().register(WASM_GC_EMSCRIPTEN_STUB_TASK_NAME,
                CopyEmscriptenStubTask.class, task -> {
                    task.setGroup(TASK_GROUP);
                    task.onlyIf(t -> emscriptenEnabled.getOrElse(false));
                    task.getOutputFile().convention(emscriptenExtDir.map(x -> x.file("teavm-imports.c")));
                });

        var emscriptenTask = project.getTasks().register(WASM_GC_EMSCRIPTEN_TASK_NAME, EmscriptenTask.class, task -> {
            task.setGroup(TASK_GROUP);
            task.onlyIf(t -> emscriptenEnabled.getOrElse(false));
            task.getInputFiles().from(emscriptenStubTask);
            task.getEmscriptenDir().convention(extension.property("emscripten-location"));
            task.getCompilerArgs().convention(extension.getWasmGC().getEmscripten().getCompilerArgs());
            task.getExportedFunctions().convention(extension.getWasmGC().getEmscripten().getExportedFunctions());
            task.getOutputDir().convention(extension.getWasmGC().getOutputDir()
                    .zip(extension.getWasmGC().getRelativePathInOutputDir(),
                            (outputDir, relativePath) -> outputDir.dir(relativePath)));
            task.getOutputName().convention(extension.getWasmGC().getTargetFileName().map(x -> x + "-native.js"));
            task.getInputFiles().from(project.provider(() -> {
                var dirSet = (SourceDirectorySet) sourceSets.getByName(SOURCE_SET_NAME).getExtensions()
                        .getByName("emcc");
                return dirSet.getAsFileTree()
                        .filter(f -> f.isFile())
                        .filter(f -> f.getName().endsWith(".c") || f.getName().endsWith(".cpp")
                                || f.getName().endsWith(".C") || f.getName().endsWith(".cc")
                                || f.getName().endsWith(".cxx") || f.getName().endsWith(".c++"))
                        .getFiles();
            }));
        });

        project.getTasks().register(BUILD_WASM_GC_TASK_NAME, task -> {
            task.setGroup(TASK_GROUP);
            task.dependsOn(genTask, copyRuntimeTask, disasmTask, emscriptenTask);
        });
    }

    private void registerCTask(Project project, Configuration configuration) {
        var extension = project.getExtensions().getByType(TeaVMExtension.class);
        project.getTasks().register(C_TASK_NAME, GenerateCTask.class, task -> {
            var c = extension.getC();
            applyToTask(c, task, configuration);
            task.getMinHeapSize().convention(c.getMinHeapSize());
            task.getMaxHeapSize().convention(c.getMaxHeapSize());
            task.getHeapDump().convention(c.getHeapDump());
            task.getShortFileNames().convention(c.getShortFileNames());
            task.getObfuscated().convention(c.getObfuscated());
        });
    }

    private void addDependencies(Project project) {
        project.getDependencies().add(CONFIGURATION_NAME, ArtifactCoordinates.CLASSLIB);
        project.getDependencies().add(CONFIGURATION_NAME, ArtifactCoordinates.SPI);
        project.getDependencies().add(JavaPlugin.TEST_IMPLEMENTATION_CONFIGURATION_NAME, ArtifactCoordinates.JUNIT);
        project.getDependencies().add(JavaPlugin.TEST_RUNTIME_ONLY_CONFIGURATION_NAME, ArtifactCoordinates.CLASSLIB);
        project.getDependencies().add(JavaPlugin.ANNOTATION_PROCESSOR_CONFIGURATION_NAME,
                ArtifactCoordinates.EXTENSION_PROCESSOR);
    }

    private void setupWarTask(Project project) {
        var extension = project.getExtensions().getByType(TeaVMExtension.class);

        project.getTasks().withType(War.class).configureEach(task -> {
            if (task.getName().equals(WarPlugin.WAR_TASK_NAME)) {
                var jsAddedToWebApp = extension.getJs().getAddedToWebApp().get();
                var wasmGCAddedToWebApp = extension.getWasmGC().getAddedToWebApp().get();
                if (jsAddedToWebApp) {
                    task.dependsOn(project.getTasks().named(JS_TASK_NAME));
                    var outDir = extension.getJs().getOutputDir();
                    var relPath = extension.getJs().getRelativePathInOutputDir();
                    task.with(project.copySpec(spec -> {
                        spec.into(relPath);
                        spec.from(project.files(outDir.map(dir -> new File(dir.getAsFile(), relPath.get()))));
                        spec.setDuplicatesStrategy(DuplicatesStrategy.EXCLUDE);
                    }));
                }
                if (wasmGCAddedToWebApp) {
                    task.dependsOn(project.getTasks().named(BUILD_WASM_GC_TASK_NAME));
                    var outDir = extension.getWasmGC().getOutputDir();
                    var relPath = extension.getWasmGC().getRelativePathInOutputDir();
                    task.with(project.copySpec(spec -> {
                        spec.into(relPath);
                        spec.from(project.files(outDir.map(dir -> new File(dir.getAsFile(), relPath.get()))));
                    }));
                }
            }
        });
    }

    private void applyToTask(TeaVMConfiguration configuration, TeaVMTask task, Configuration toolsConfiguration) {
        task.getMainClass().convention(configuration.getMainClass());
        task.getClasspath().from(task.getProject().getConfigurations().getByName(CLASSPATH_CONFIGURATION_NAME));
        task.getPreservedClasses().addAll(configuration.getPreservedClasses());
        task.getDebugInformation().convention(configuration.getDebugInformation());
        task.getFastGlobalAnalysis().convention(configuration.getFastGlobalAnalysis());
        task.getAsyncEnabled().convention(configuration.getAsyncEnabled());
        task.getRuntimeAsync().convention(configuration.getRuntimeAsync());
        task.getAssertionsRemoved().convention(configuration.getAssertionsRemoved());
        task.getOptimization().convention(configuration.getOptimization());
        task.getOutOfProcess().convention(configuration.getOutOfProcess());
        task.getProcessMemory().convention(configuration.getProcessMemory());
        task.getProperties().putAll(configuration.getProperties());
        task.getDaemonClasspath().from(toolsConfiguration);
        task.getOutputDir().convention(configuration.getOutputDir().map(
                d -> new File(d.getAsFile(), configuration.getRelativePathInOutputDir().get())));

        var project = task.getProject();

        var sourceSets = project.getExtensions().findByType(SourceSetContainer.class);
        if (sourceSets != null) {
            task.getClasspath().from(sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME).getOutput());
            task.getClasspath().from(sourceSets.getByName(SOURCE_SET_NAME).getOutput());
            task.getClasspath().from(sourceSets.getByName(SOURCE_SET_NAME).getRuntimeClasspath());
        }

        task.setGroup(TASK_GROUP);
    }

    private void setupSources(ConfigurableFileCollection sources, Project project) {
        sources.from(project.provider(() -> {
            var result = new ArrayList<File>();
            addSourceDirs(project, result);
            return result;
        }));
        sources.from(project.getConfigurations().getByName(JavaPlugin.COMPILE_CLASSPATH_CONFIGURATION_NAME)
                .getIncoming().artifactView(view -> {
                    view.withVariantReselection();
                    view.componentFilter(id -> id instanceof ProjectComponentIdentifier);
                    view.attributes(attributes -> {
                        attributes.attribute(Category.CATEGORY_ATTRIBUTE,
                                project.getObjects().named(Category.class, Category.VERIFICATION));
                        attributes.attribute(VerificationType.VERIFICATION_TYPE_ATTRIBUTE,
                                project.getObjects().named(VerificationType.class, VerificationType.MAIN_SOURCES));
                    });
                }).getFiles());
        sources.from(project.provider(() -> {
            var dependencies = project.getConfigurations()
                    .getByName(JavaPlugin.COMPILE_CLASSPATH_CONFIGURATION_NAME)
                    .getIncoming()
                    .getResolutionResult()
                    .getAllDependencies();

            var result = new ArrayList<File>();
            for (var dependencyResult : dependencies) {
                if (!(dependencyResult instanceof ResolvedDependencyResult)) {
                    continue;
                }
                var id = ((ResolvedDependencyResult) dependencyResult).getSelected().getId();
                if (id instanceof ModuleComponentIdentifier moduleId) {
                    var sourcesDep = project.getDependencies().create(Map.of(
                            "group", moduleId.getGroup(),
                            "name", moduleId.getModuleIdentifier().getName(),
                            "version", moduleId.getVersion(),
                            "classifier", "sources"
                    ));
                    var tmpConfig = project.getConfigurations().detachedConfiguration(sourcesDep);
                    tmpConfig.setTransitive(false);
                    if (!tmpConfig.getResolvedConfiguration().hasError()) {
                        result.addAll(tmpConfig.getResolvedConfiguration().getLenientConfiguration().getArtifacts()
                                .stream()
                                .map(ResolvedArtifact::getFile)
                                .toList());
                    }
                }
            }
            return result;
        }));
    }
}
