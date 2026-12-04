/*
 *  Copyright 2024 Alexey Andreev.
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
package org.teavm.backend.wasm.disasm;

import org.teavm.backend.wasm.parser.WasmHollowBlockType;
import org.teavm.backend.wasm.parser.WasmHollowStorageType;
import org.teavm.backend.wasm.parser.WasmHollowType;

public abstract class BaseDisassemblyListener  {
    protected final DisassemblyWriter writer;
    protected final NameProvider nameProvider;

    public BaseDisassemblyListener(DisassemblyWriter writer, NameProvider nameProvider) {
        this.writer = writer;
        this.nameProvider = nameProvider;
    }

    protected void writeBlockType(WasmHollowBlockType type) {
        if (type != null) {
            writer.write(" ");
            if (type instanceof WasmHollowBlockType.Value) {
                writeType(((WasmHollowBlockType.Value) type).type);
            } else {
                writer.write("(type ");
                writeTypeRef(((WasmHollowBlockType.Function) type).ref);
                writer.write(")");
            }
        }
    }

    protected void writeType(WasmHollowStorageType type) {
        if (type instanceof WasmHollowStorageType.Packed) {
            switch (((WasmHollowStorageType.Packed) type).type) {
                case INT8:
                    writer.write("i8");
                    return;
                case INT16:
                    writer.write("i16");
                    return;
            }
        } else {
            writeType(type.asUnpackedType());
        }
    }

    protected void writeType(WasmHollowType type) {
        if (type != null) {
            if (type instanceof WasmHollowType.Number) {
                switch (((WasmHollowType.Number) type).number) {
                    case INT32:
                        writer.write("i32");
                        return;
                    case INT64:
                        writer.write("i64");
                        return;
                    case FLOAT32:
                        writer.write("f32");
                        return;
                    case FLOAT64:
                        writer.write("f64");
                        return;
                    default:
                        break;
                }
            } else if (type instanceof WasmHollowType.SpecialReference) {
                var refType = (WasmHollowType.SpecialReference) type;
                if (refType.isNullable()) {
                    switch (refType.kind) {
                        case ANY:
                            writer.write("anyref");
                            return;
                        case EQ:
                            writer.write("eqref");
                            return;
                        case FUNC:
                            writer.write("funcref");
                            return;
                        case ARRAY:
                            writer.write("arrayref");
                            return;
                        case EXTERN:
                            writer.write("externref");
                            return;
                        case STRUCT:
                            writer.write("structref");
                            return;
                        case EXN:
                            writer.write("exnref");
                            return;
                        case I31:
                            writer.write("i31ref");
                            return;
                        case NONE:
                            writer.write("nullref");
                            return;
                        case NOEXTERN:
                            writer.write("nullexternref");
                            return;
                        case NOFUNC:
                            writer.write("nullfuncref");
                            return;
                        case NOEXN:
                            writer.write("nullexnref");
                            return;
                        default:
                            throw new IllegalArgumentException();
                    }
                } else {
                    writer.write("(ref ");
                    switch (refType.kind) {
                        case ANY:
                            writer.write("any");
                            break;
                        case EQ:
                            writer.write("eq");
                            break;
                        case FUNC:
                            writer.write("func");
                            break;
                        case ARRAY:
                            writer.write("array");
                            break;
                        case EXTERN:
                            writer.write("extern");
                            break;
                        case STRUCT:
                            writer.write("struct");
                            break;
                        case EXN:
                            writer.write("exn");
                            break;
                        case I31:
                            writer.write("i31");
                            break;
                        case NONE:
                            writer.write("none");
                            break;
                        case NOEXTERN:
                            writer.write("noextern");
                            break;
                        case NOFUNC:
                            writer.write("nofunc");
                            break;
                        case NOEXN:
                            writer.write("noexn");
                            break;
                        default:
                            throw new IllegalArgumentException();
                    }
                    writer.write(")");
                    return;
                }
            } else if (type instanceof WasmHollowType.CompositeReference) {
                var refType = (WasmHollowType.CompositeReference) type;
                writer.write("(ref ");
                if (refType.isNullable()) {
                    writer.write("null ");
                }
                writeTypeRef(refType.index);
                writer.write(")");
                return;
            }
        }
        writer.write("unknown");
    }

    protected void writeGlobalRef(int index) {
        writer.startLink("g" + index);
        writeRef(nameProvider.global(index), index);
        writer.endLink();
    }

    protected void writeFunctionRef(int index) {
        writer.startLink("f" + index);
        writeRef(nameProvider.function(index), index);
        writer.endLink();
    }

    protected void writeTypeRef(int index) {
        writer.startLink("t" + index);
        writeRef(nameProvider.type(index), index);
        writer.endLink();
    }

    protected void writeFieldRef(int typeIndex, int index) {
        writer.startLink("f" + typeIndex + "." + index);
        writeRef(nameProvider.field(typeIndex, index), index);
        writer.endLink();
    }

    protected void writeLocalRef(int functionIndex, int index) {
        writer.startLink("l" + functionIndex + "." + index);
        writeRef(nameProvider.local(functionIndex, index), index);
        writer.endLink();
    }

    private void writeRef(String name, int index) {
        if (name == null) {
            writer.write(Integer.toString(index));
        } else {
            if (writer.isWithIndices()) {
                writer.write("(; ").write(Integer.toString(index)).write(" ;) ");
            }
            writer.write("$").write(name);
        }
    }

    protected void writeDeclaration(String linkTarget, String name, int index) {
        writer.startLinkTarget(linkTarget);
        if (name == null || writer.isWithIndices()) {
            writer.write("(; ").write(Integer.toString(index)).write(" ;)");
            if (name != null) {
                writer.write(" ");
            }
        }
        if (name != null) {
            writer.write("$").write(name);
        }
        writer.endLinkTarget();
    }
}
