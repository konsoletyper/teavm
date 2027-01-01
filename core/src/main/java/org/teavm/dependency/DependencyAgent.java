/*
 *  Copyright 2014 Alexey Andreev.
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

import java.util.Collection;
import org.teavm.cache.IncrementalDependencyRegistration;
import org.teavm.callgraph.CallGraph;
import org.teavm.common.ServiceRepository;
import org.teavm.diagnostics.Diagnostics;
import org.teavm.extension.ExtensionEnvironmentImpl;
import org.teavm.extension.ExtensionPolicySource;
import org.teavm.model.ClassHierarchy;
import org.teavm.model.ClassHolder;
import org.teavm.model.ClassReaderSource;
import org.teavm.model.FieldReference;
import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodReference;
import org.teavm.model.Program;
import org.teavm.model.ValueType;
import org.teavm.parsing.resource.ResourceProvider;

public class DependencyAgent implements DependencyInfo, ServiceRepository {
    private DependencyAnalyzer analyzer;
    private String entryPoint;

    DependencyAgent(DependencyAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    public String getEntryPoint() {
        return entryPoint;
    }

    void setEntryPoint(String entryPoint) {
        this.entryPoint = entryPoint;
    }

    public DependencyNode createNode() {
        return analyzer.createNode();
    }

    public DependencyType.HeapObject getHeapObjectType(String className) {
        return analyzer.getHeapObjectType(className);
    }

    public DependencyType.HeapObject getHeapObjectType(ValueType valueType) {
        return analyzer.getHeapObjectType(valueType);
    }

    public DependencyType.HeapArray createHeapArrayType(ValueType itemType) {
        return analyzer.createHeapArrayType(itemType);
    }

    public DependencyType.HeapArray createHeapArrayType(ValueType itemType, DependencyType... items) {
        return analyzer.createHeapArrayType(itemType, items);
    }

    public DependencyType.ClassLiteral getClassLiteralType(String className) {
        return analyzer.getClassLiteralType(className);
    }

    public DependencyType.ClassLiteral getClassLiteralType(ValueType classType) {
        return analyzer.getClassLiteralType(classType);
    }

    public void propagateComponentType(ValueType.Array arrayType, DependencyNode target) {
        analyzer.propagateComponentType(arrayType, target);
    }

    public void propagateSuperclass(ValueType type, DependencyNode target) {
        analyzer.propagateSuperclass(type, target);
    }

    public String generateClassName() {
        return analyzer.generateClassName();
    }

    public String submitClassFile(byte[] data) {
        return analyzer.submitClassFile(data);
    }

    public void submitClass(ClassHolder cls) {
        analyzer.submitClass(cls);
    }

    public void submitMethod(MethodReference method, Program program) {
        analyzer.submitMethod(method, program);
    }

    public MethodDependency linkMethod(MethodReference methodRef) {
        return analyzer.linkMethod(methodRef);
    }

    public MethodDependency linkMethod(String className, MethodDescriptor descriptor) {
        return analyzer.linkMethod(className, descriptor);
    }

    public ClassDependency linkClass(String className) {
        return analyzer.linkClass(className);
    }

    public FieldDependency linkField(FieldReference fieldRef) {
        return analyzer.linkField(fieldRef);
    }

    public Diagnostics getDiagnostics() {
        return analyzer.getDiagnostics();
    }

    @Override
    public <T> T getService(Class<T> type) {
        return analyzer.getService(type);
    }

    @Override
    public ClassReaderSource getClassSource() {
        return analyzer.agentClassSource;
    }

    public ResourceProvider getResourceProvider() {
        return analyzer.getResourceProvider();
    }

    public ClassReaderSource getUnprocessedClassSource() {
        return analyzer.getUnprocessedClassSource();
    }

    @Override
    public ClassLoader getClassLoader() {
        return analyzer.getClassLoader();
    }

    public ClassHierarchy getClassHierarchy() {
        return analyzer.getClassHierarchy();
    }

    @Override
    public Collection<MethodReference> getReachableMethods() {
        return analyzer.getReachableMethods();
    }

    @Override
    public Collection<FieldReference> getReachableFields() {
        return analyzer.getReachableFields();
    }

    @Override
    public Collection<String> getReachableClasses() {
        return analyzer.getReachableClasses();
    }

    @Override
    public boolean isClassReachable(String className) {
        return analyzer.isClassReachable(className);
    }

    @Override
    public FieldDependencyInfo getField(FieldReference fieldRef) {
        return analyzer.getField(fieldRef);
    }

    @Override
    public MethodDependencyInfo getMethod(MethodReference methodRef) {
        return analyzer.getMethod(methodRef);
    }

    @Override
    public MethodDependencyInfo getMethodImplementation(MethodReference methodRef) {
        return analyzer.getMethodImplementation(methodRef);
    }

    @Override
    public ClassDependencyInfo getClass(String className) {
        return analyzer.getClass(className);
    }

    @Override
    public CallGraph getCallGraph() {
        return analyzer.getCallGraph();
    }

    public IncrementalDependencyRegistration getIncrementalCache() {
        return analyzer.incrementalCache;
    }

    @Override
    public boolean isPrecise() {
        return analyzer.isPrecise();
    }

    public ExtensionEnvironmentImpl extensionEnvironment() {
        return analyzer.extensionEnvironment();
    }

    public ExtensionPolicySource extensionPolicies() {
        return analyzer.extensionEnvironment();
    }

    void cleanup() {
        analyzer = null;
    }
}
