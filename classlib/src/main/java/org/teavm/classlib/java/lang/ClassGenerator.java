/*
 *  Copyright 2016 Alexey Andreev.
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
package org.teavm.classlib.java.lang;

import org.teavm.dependency.DependencyAgent;
import org.teavm.dependency.DependencyPlugin;
import org.teavm.dependency.MethodDependency;
import org.teavm.model.CallLocation;
import org.teavm.model.ElementModifier;
import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodReference;
import org.teavm.model.ValueType;
import org.teavm.runtime.reflect.ClassInfo;

public class ClassGenerator implements DependencyPlugin {
    private static final MethodDescriptor CLINIT = new MethodDescriptor("<clinit>", void.class);

    @Override
    public void methodReached(DependencyAgent agent, MethodDependency method) {
        switch (method.getReference().getName()) {
            case "getSuperclass":
                reachGetSuperclass(agent, method);
                break;
            case "getInterfaces":
                reachGetInterfaces(agent, method);
                break;
            case "getComponentType":
                reachGetComponentType(agent, method);
                break;
            case "getDeclaredClasses":
                reachGetDeclaredClasses(agent, method);
                break;
            case "getEnumConstantsFast":
                reachGetEnumConstants(agent, method);
                break;
            case "newInstance": {
                var location = new CallLocation(method.getReference());
                var initNewInstanceMethod = new MethodReference(ClassInfo.class, "initializeNewInstance",
                        Object.class, boolean.class);
                method.getVariable(0).addClassNameConsumer(className -> {
                    var cls = agent.getClassSource().get(className);
                    if (cls != null && !cls.hasModifier(ElementModifier.ABSTRACT)
                            && !cls.hasModifier(ElementModifier.INTERFACE)) {
                        var ref = new MethodReference(className, "<init>", ValueType.VOID);
                        var methodDep = agent.linkMethod(ref);
                        methodDep.addLocation(new CallLocation(initNewInstanceMethod));
                        methodDep.addLocation(location);
                        var instanceType = agent.getHeapObjectType(className);
                        methodDep.getVariable(0).propagate(instanceType);
                        methodDep.use();
                        method.getResult().propagate(instanceType);
                    }
                });
                break;
            }
        }
    }

    private void reachGetSuperclass(DependencyAgent agent, MethodDependency method) {
        method.getVariable(0).addClassLiteralConsumer(type -> agent.propagateSuperclass(type, method.getResult()));
    }

    private void reachGetInterfaces(DependencyAgent agent, MethodDependency method) {
        var interfaces = agent.createHeapArrayType(ValueType.object("java.lang.Class"));
        method.getResult().propagate(interfaces);
        method.getVariable(0).addClassNameConsumer(className -> {
            var cls = agent.getClassSource().get(className);
            if (cls != null) {
                for (String iface : cls.getInterfaces()) {
                    interfaces.getItemNode().propagate(agent.getClassLiteralType(iface));
                }
            }
        });
    }

    private void reachGetComponentType(DependencyAgent agent, MethodDependency method) {
        method.getVariable(0).addClassLiteralConsumer(type -> {
            if (type instanceof ValueType.Array arrayType) {
                agent.propagateComponentType(arrayType, method.getResult());
            }
        });
    }

    private void reachGetEnumConstants(DependencyAgent agent, MethodDependency method) {
        method.getVariable(0).addClassNameConsumer(className -> {
            var cls = agent.getClassSource().get(className);
            if (cls == null) {
                return;
            }
            if (!cls.hasModifier(ElementModifier.ENUM)) {
                return;
            }
            var constants = agent.createHeapArrayType(ValueType.object(className));
            method.getResult().propagate(constants);
            if (cls.getMethod(CLINIT) != null) {
                agent.linkMethod(new MethodReference(cls.getName(), CLINIT)).use();
            }
            for (var field : cls.getFields()) {
                if (field.hasModifier(ElementModifier.STATIC) && field.hasModifier(ElementModifier.FINAL)) {
                    agent.linkField(field.getReference()).getValue().connect(constants.getItemNode());
                }
            }
        });
    }

    private void reachGetDeclaredClasses(DependencyAgent agent, MethodDependency method) {
        var classes = agent.createHeapArrayType(ValueType.object("java.lang.Class"));
        method.getResult().propagate(classes);
        method.getVariable(0).addClassNameConsumer(className -> {
            var cls = agent.getClassSource().get(className);
            if (cls != null && cls.getParent() != null) {
                for (var innerClasses : cls.getInnerClasses()) {
                    classes.getItemNode().propagate(agent.getClassLiteralType(innerClasses));
                }
            }
        });
    }
}
