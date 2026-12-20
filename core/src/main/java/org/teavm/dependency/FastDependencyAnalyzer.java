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

import java.util.Properties;
import java.util.function.Supplier;
import org.teavm.common.ServiceRepository;
import org.teavm.diagnostics.Diagnostics;
import org.teavm.model.ClassReaderSource;
import org.teavm.model.FieldReference;
import org.teavm.model.MethodReference;
import org.teavm.model.ReferenceCache;
import org.teavm.model.ValueType;
import org.teavm.parsing.resource.ResourceProvider;

public class FastDependencyAnalyzer extends DependencyAnalyzer {
    public FastDependencyAnalyzer(ClassReaderSource classSource, ResourceProvider resourceProvider,
            ClassLoader classLoader, ServiceRepository services, Diagnostics diagnostics,
            ReferenceCache referenceCache, String[] platformTags, Supplier<Properties> properties) {
        super(classSource, resourceProvider, classLoader, services, diagnostics, referenceCache, platformTags,
                properties);
        throw unsupported();
    }

    @Override
    protected void processMethod(MethodDependency methodDep) {
        throw unsupported();
    }

    @Override
    DependencyNode createParameterNode(MethodReference method, ValueType type, int index) {
        throw unsupported();
    }

    @Override
    DependencyNode createResultNode(MethodReference method) {
        throw unsupported();
    }

    @Override
    DependencyNode createThrownNode(MethodReference method) {
        throw unsupported();
    }

    @Override
    DependencyNode createFieldNode(FieldReference field, ValueType type) {
        throw unsupported();
    }

    @Override
    public boolean isPrecise() {
        throw unsupported();
    }

    private static UnsupportedOperationException unsupported() {
        return new UnsupportedOperationException("Fast dependency analysis is not supported yet");
    }
}
