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
package org.teavm.runtime.reflect;

import org.teavm.interop.Intrinsified;
import org.teavm.interop.Unmanaged;
import org.teavm.runtime.StringInfo;

public final class MethodInfo extends ReflectionInfo {
    @Unmanaged
    @Intrinsified
    public native StringInfo name();

    @Unmanaged
    @Intrinsified
    public native int modifiers();

    @Unmanaged
    @Intrinsified
    public native DerivedClassInfo returnType();

    @Unmanaged
    @Intrinsified
    public native int parameterCount();

    @Unmanaged
    @Intrinsified
    public native DerivedClassInfo parameterType(int index);

    @Unmanaged
    @Intrinsified
    public native int checkedExceptionCount();

    @Unmanaged
    @Intrinsified
    public native ClassInfo checkedExceptionType(int index);

    // Not @Unmanaged: the called method can allocate, so the call must be a call site with GC roots
    @Intrinsified
    public native Object call(Object instance, Object[] args);

    @Unmanaged
    @Intrinsified
    public native MethodReflectionInfo reflection();
}
