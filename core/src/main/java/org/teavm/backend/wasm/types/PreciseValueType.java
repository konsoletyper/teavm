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
package org.teavm.backend.wasm.types;

import java.util.Objects;
import org.teavm.model.ValueType;

public class PreciseValueType {
    public static final PreciseValueType NULL = new PreciseValueType(null, PreciseTypeKind.NULL);
    public static final PreciseValueType NULL_EXTERN = new PreciseValueType(null, PreciseTypeKind.NULL_EXTERN);
    public static final PreciseValueType NULL_ADDRESS = new PreciseValueType(null, PreciseTypeKind.NULL_ADDRESS);

    /**
     * Type of the value. Always {@code null} for kinds that represent null-only values,
     * see {@link PreciseTypeKind#isNull()}.
     */
    public final ValueType valueType;
    public final PreciseTypeKind kind;

    public PreciseValueType(ValueType valueType) {
        this(valueType, PreciseTypeKind.VALUE);
    }

    public PreciseValueType(ValueType valueType, PreciseTypeKind kind) {
        this.valueType = valueType;
        this.kind = kind;
    }

    public boolean isArrayUnwrap() {
        return kind == PreciseTypeKind.ARRAY_UNWRAP;
    }

    public boolean isNull() {
        return kind.isNull();
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PreciseValueType that)) {
            return false;
        }
        return kind == that.kind && Objects.equals(valueType, that.valueType);
    }

    @Override
    public int hashCode() {
        return Objects.hash(valueType, kind);
    }
}
