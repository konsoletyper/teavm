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
package org.teavm.backend.c.generate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.teavm.backend.c.generators.Generator;
import org.teavm.backend.c.intrinsic.Intrinsic;
import org.teavm.backend.lowlevel.generate.NameProvider;
import org.teavm.dependency.DependencyInfo;
import org.teavm.diagnostics.Diagnostics;
import org.teavm.model.ClassHierarchy;
import org.teavm.model.ClassReaderSource;
import org.teavm.model.MethodReference;
import org.teavm.model.ValueType;
import org.teavm.model.analysis.ClassInitializerInfo;
import org.teavm.model.analysis.ClassMetadataRequirements;
import org.teavm.model.classes.VirtualTableProvider;
import org.teavm.model.lowlevel.Characteristics;
import org.teavm.vm.BuildTarget;

public class GenerationContext {
    private VirtualTableProvider virtualTableProvider;
    private Characteristics characteristics;
    private DependencyInfo dependencies;
    private StringPool stringPool;
    private NameProvider names;
    private FileNameProvider fileNames;
    private Diagnostics diagnostics;
    private ClassReaderSource classSource;
    private ClassReaderSource initialClassSource;
    private ClassHierarchy hierarchy;
    private List<Intrinsic> intrinsics;
    private List<Generator> generators;
    private Map<MethodReference, Intrinsic> intrinsicCache = new HashMap<>();
    private boolean runtimeAsync;
    private Predicate<MethodReference> asyncMethods;
    private BuildTarget buildTarget;
    private ClassInitializerInfo classInitializerInfo;
    private boolean incremental;
    private boolean vmAssertions;
    private boolean heapDump;
    private boolean obfuscated;
    private Set<ValueType> types;
    private Set<ValueType> typeLiterals;
    private ClassMetadataRequirements metadataRequirements;

    public GenerationContext(VirtualTableProvider virtualTableProvider, Characteristics characteristics,
            DependencyInfo dependencies, StringPool stringPool, NameProvider names, FileNameProvider fileNames,
            Diagnostics diagnostics, ClassReaderSource classSource, ClassReaderSource initialClassSource,
            ClassHierarchy hierarchy, List<Intrinsic> intrinsics, List<Generator> generators,
            boolean runtimeAsync, Predicate<MethodReference> asyncMethods, BuildTarget buildTarget,
            ClassInitializerInfo classInitializerInfo, boolean incremental, boolean vmAssertions, boolean heapDump,
            boolean obfuscated, Set<ValueType> types, Set<ValueType> typeLiterals,
            ClassMetadataRequirements metadataRequirements) {
        this.virtualTableProvider = virtualTableProvider;
        this.characteristics = characteristics;
        this.dependencies = dependencies;
        this.stringPool = stringPool;
        this.names = names;
        this.fileNames = fileNames;
        this.diagnostics = diagnostics;
        this.classSource = classSource;
        this.initialClassSource = initialClassSource;
        this.hierarchy = hierarchy;
        this.intrinsics = new ArrayList<>(intrinsics);
        this.generators = new ArrayList<>(generators);
        this.runtimeAsync = runtimeAsync;
        this.asyncMethods = asyncMethods;
        this.buildTarget = buildTarget;
        this.classInitializerInfo = classInitializerInfo;
        this.incremental = incremental;
        this.vmAssertions = vmAssertions;
        this.heapDump = heapDump;
        this.obfuscated = obfuscated;
        this.types = types;
        this.typeLiterals = typeLiterals;
        this.metadataRequirements = metadataRequirements;
    }

    public void addIntrinsic(Intrinsic intrinsic) {
        intrinsics.add(intrinsic);
    }

    public void addGenerator(Generator generator) {
        generators.add(generator);
    }

    public VirtualTableProvider getVirtualTableProvider() {
        return virtualTableProvider;
    }

    public Characteristics getCharacteristics() {
        return characteristics;
    }

    public DependencyInfo getDependencies() {
        return dependencies;
    }

    public StringPool getStringPool() {
        return stringPool;
    }

    public NameProvider getNames() {
        return names;
    }

    public FileNameProvider getFileNames() {
        return fileNames;
    }

    public Diagnostics getDiagnostics() {
        return diagnostics;
    }

    public ClassReaderSource getClassSource() {
        return classSource;
    }

    public ClassReaderSource getInitialClassSource() {
        return initialClassSource;
    }

    public ClassHierarchy getHierarchy() {
        return hierarchy;
    }

    public Intrinsic getIntrinsic(MethodReference method) {
        return intrinsicCache.computeIfAbsent(method,
                m -> intrinsics.stream().filter(i -> i.canHandle(m)).findFirst().orElse(null));
    }

    public Generator getGenerator(MethodReference method) {
        for (Generator generator : generators) {
            if (generator.canHandle(method)) {
                return generator;
            }
        }
        return null;
    }

    public boolean isRuntimeAsync() {
        return runtimeAsync;
    }

    public boolean isAsync(MethodReference method) {
        return asyncMethods.test(method);
    }

    public BuildTarget getBuildTarget() {
        return buildTarget;
    }

    public ClassInitializerInfo getClassInitializerInfo() {
        return classInitializerInfo;
    }

    public boolean isIncremental() {
        return incremental;
    }

    public boolean isHeapDump() {
        return heapDump;
    }

    public boolean isVmAssertions() {
        return vmAssertions;
    }

    public boolean isObfuscated() {
        return obfuscated;
    }

    public void addTypeLiteral(ValueType type) {
        typeLiterals.add(type);
    }

    public void addType(ValueType type) {
        if (type instanceof ValueType.Object) {
            return;
        }
        if (type instanceof ValueType.Array) {
            var item = ((ValueType.Array) type).getItemType();
            addType(item);
            if (!(item instanceof ValueType.Primitive)) {
                return;
            }
        }
        if (!types.add(type)) {
            return;
        }
        if (type instanceof ValueType.Array) {
            addType(((ValueType.Array) type).getItemType());
        }
    }

    public ClassMetadataRequirements getMetadataRequirements() {
        return metadataRequirements;
    }
}
