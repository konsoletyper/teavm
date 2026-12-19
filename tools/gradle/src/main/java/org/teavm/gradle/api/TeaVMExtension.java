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
package org.teavm.gradle.api;

import groovy.lang.Closure;
import groovy.lang.DelegatesTo;
import org.gradle.api.Action;
import org.gradle.api.NamedDomainObjectContainer;

public interface TeaVMExtension extends TeaVMBaseExtension {
    TeaVMJSConfiguration getJs();

    void js(Action<TeaVMJSConfiguration> action);

    void js(@DelegatesTo(TeaVMJSConfiguration.class) Closure<?> action);

    NamedDomainObjectContainer<TeaVMJSConfiguration> getJsBuilds();

    void js(String name, Action<TeaVMJSConfiguration> action);

    void js(String name, @DelegatesTo(TeaVMJSConfiguration.class) Closure<?> action);

    TeaVMWasmGCConfiguration getWasmGC();

    void wasmGC(Action<TeaVMWasmGCConfiguration> action);

    void wasmGC(@DelegatesTo(TeaVMWasmGCConfiguration.class) Closure<?> action);

    NamedDomainObjectContainer<TeaVMWasmGCConfiguration> getWasmGCBuilds();

    void wasmGC(String name, Action<TeaVMWasmGCConfiguration> action);

    void wasmGC(String name, @DelegatesTo(TeaVMWasmGCConfiguration.class) Closure<?> action);

    TeaVMCConfiguration getC();

    void c(Action<TeaVMCConfiguration> action);

    void c(@DelegatesTo(TeaVMCConfiguration.class) Closure<?> action);

    NamedDomainObjectContainer<TeaVMCConfiguration> getCBuilds();

    void c(String name, Action<TeaVMCConfiguration> action);

    void c(String name, @DelegatesTo(TeaVMCConfiguration.class) Closure<?> action);

    TeaVMCommonConfiguration getAll();

    void all(Action<TeaVMCommonConfiguration> action);

    void all(@DelegatesTo(TeaVMCommonConfiguration.class) Closure<?> action);
}
