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
package org.teavm.vm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.objectweb.asm.Opcodes.ACC_PUBLIC;
import static org.objectweb.asm.Opcodes.ACC_STATIC;
import static org.objectweb.asm.Opcodes.ALOAD;
import static org.objectweb.asm.Opcodes.ARETURN;
import static org.objectweb.asm.Opcodes.ASTORE;
import static org.objectweb.asm.Opcodes.ILOAD;
import static org.objectweb.asm.Opcodes.INVOKESTATIC;
import static org.objectweb.asm.Opcodes.V1_6;
import static org.teavm.metaprogramming.Metaprogramming.caller;
import static org.teavm.metaprogramming.Metaprogramming.environment;
import static org.teavm.metaprogramming.Metaprogramming.exit;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.teavm.classlib.PlatformDetector;
import org.teavm.compiler.bootstrap.junit.platform.BootstrapWasmGCTestPlatform;
import org.teavm.junit.EachTestCompiledSeparately;
import org.teavm.junit.SkipPlatform;
import org.teavm.junit.TeaVMTest;
import org.teavm.metaprogramming.CompileTime;
import org.teavm.metaprogramming.Meta;
import org.teavm.metaprogramming.Value;

// Exception handler shapes that javac does not produce, but which are valid bytecode
@CompileTime
@TeaVMTest
@SkipPlatform(BootstrapWasmGCTestPlatform.ID)
@EachTestCompiledSeparately
public class IrregularExceptionHandlersTest {
    private static final String HELPER = IrregularExceptionHandlersTest.class.getName().replace('.', '/')
            + "$Helper";
    private static final String RTE = "java/lang/RuntimeException";
    private static final String ISE = "java/lang/IllegalStateException";
    private static final Map<String, Class<?>> jvmClasses = new HashMap<>();

    @Test
    public void handlerCoveringItself() {
        assertEquals("none", handlerCoveringItself(0));
        assertEquals("e1", handlerCoveringItself(1));
        assertEquals("e1", handlerCoveringItself(3));
    }

    private static String handlerCoveringItself(int n) {
        return PlatformDetector.isTeaVM() ? handlerCoveringItselfMeta(n) : runOnJvm(handlerCoveringItselfBytecode(), n);
    }

    @Meta
    private static native String handlerCoveringItselfMeta(int n);
    private static void handlerCoveringItselfMeta(Value<Integer> n) {
        callGenerated(handlerCoveringItselfBytecode(), n);
    }

    // Handler retries call until it succeeds, being covered by itself
    private static byte[] handlerCoveringItselfBytecode() {
        return generate("HandlerCoveringItself", mv -> {
            var tryStart = new Label();
            var tryEnd = new Label();
            var handler = new Label();
            var retryStart = new Label();
            var retryEnd = new Label();
            mv.visitTryCatchBlock(tryStart, tryEnd, handler, RTE);
            mv.visitTryCatchBlock(retryStart, retryEnd, handler, RTE);
            mv.visitLabel(tryStart);
            mv.visitVarInsn(ILOAD, 0);
            mv.visitMethodInsn(INVOKESTATIC, HELPER, "fail", "(I)V", false);
            mv.visitLdcInsn("none");
            mv.visitInsn(ARETURN);
            mv.visitLabel(tryEnd);
            mv.visitLabel(handler);
            mv.visitVarInsn(ASTORE, 1);
            mv.visitIincInsn(0, -1);
            mv.visitLabel(retryStart);
            mv.visitVarInsn(ILOAD, 0);
            mv.visitMethodInsn(INVOKESTATIC, HELPER, "fail", "(I)V", false);
            mv.visitVarInsn(ALOAD, 1);
            mv.visitMethodInsn(INVOKESTATIC, HELPER, "message", "(Ljava/lang/Throwable;)Ljava/lang/String;",
                    false);
            mv.visitInsn(ARETURN);
            mv.visitLabel(retryEnd);
        });
    }

    @Test
    public void innerHandlerOutsideOuterTry() {
        assertEquals("none", innerHandlerOutsideOuterTry(0));
        assertEquals("outer: a", innerHandlerOutsideOuterTry(1));
        assertEquals("inner: b", innerHandlerOutsideOuterTry(2));
        assertEquals("outer: b", innerHandlerOutsideOuterTry(3));
    }

    private static String innerHandlerOutsideOuterTry(int n) {
        return PlatformDetector.isTeaVM()
                ? innerHandlerOutsideOuterTryMeta(n)
                : runOnJvm(innerHandlerOutsideOuterTryBytecode(), n);
    }

    @Meta
    private static native String innerHandlerOutsideOuterTryMeta(int n);
    private static void innerHandlerOutsideOuterTryMeta(Value<Integer> n) {
        callGenerated(innerHandlerOutsideOuterTryBytecode(), n);
    }

    // Inner try's handler is not covered by outer try, so it can follow outer try
    private static byte[] innerHandlerOutsideOuterTryBytecode() {
        return generate("InnerHandlerOutsideOuterTry", mv -> {
            var outerStart = new Label();
            var innerStart = new Label();
            var end = new Label();
            var innerHandler = new Label();
            var outerHandler = new Label();
            mv.visitTryCatchBlock(innerStart, end, innerHandler, ISE);
            mv.visitTryCatchBlock(outerStart, end, outerHandler, RTE);
            mv.visitLabel(outerStart);
            mv.visitVarInsn(ILOAD, 0);
            mv.visitMethodInsn(INVOKESTATIC, HELPER, "a", "(I)V", false);
            mv.visitLabel(innerStart);
            mv.visitVarInsn(ILOAD, 0);
            mv.visitMethodInsn(INVOKESTATIC, HELPER, "b", "(I)V", false);
            mv.visitLdcInsn("none");
            mv.visitInsn(ARETURN);
            mv.visitLabel(end);
            mv.visitLabel(innerHandler);
            mv.visitVarInsn(ASTORE, 1);
            mv.visitLdcInsn("inner: ");
            mv.visitVarInsn(ALOAD, 1);
            mv.visitMethodInsn(INVOKESTATIC, HELPER, "tag", "(Ljava/lang/String;Ljava/lang/Throwable;)"
                    + "Ljava/lang/String;", false);
            mv.visitInsn(ARETURN);
            mv.visitLabel(outerHandler);
            mv.visitVarInsn(ASTORE, 1);
            mv.visitLdcInsn("outer: ");
            mv.visitVarInsn(ALOAD, 1);
            mv.visitMethodInsn(INVOKESTATIC, HELPER, "tag", "(Ljava/lang/String;Ljava/lang/Throwable;)"
                    + "Ljava/lang/String;", false);
            mv.visitInsn(ARETURN);
        });
    }

    private static void callGenerated(byte[] bytecode, Value<Integer> n) {
        var cls = environment().createClass(bytecode);
        var method = cls.method("run", environment().findClass(int.class));
        var caller = caller(method);
        exit(() -> (String) caller.call(null, n.get()));
    }

    private static String runOnJvm(byte[] bytecode, int n) {
        try {
            var name = new ClassReader(bytecode).getClassName().replace('/', '.');
            var cls = jvmClasses.get(name);
            if (cls == null) {
                cls = MethodHandles.lookup().defineClass(bytecode);
                jvmClasses.put(name, cls);
            }
            return (String) cls.getMethod("run", int.class).invoke(null, n);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static byte[] generate(String name, Consumer<MethodVisitor> body) {
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        var className = IrregularExceptionHandlersTest.class.getName().replace('.', '/') + "$" + name;
        writer.visit(V1_6, ACC_PUBLIC, className, null, "java/lang/Object", null);
        var mv = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, "run", "(I)Ljava/lang/String;", null, null);
        mv.visitCode();
        body.accept(mv);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    public static class Helper {
        public static void fail(int n) {
            if (n > 0) {
                throw new RuntimeException("e" + n);
            }
        }

        public static void a(int n) {
            if (n == 1) {
                throw new RuntimeException("a");
            }
        }

        public static void b(int n) {
            if (n == 2) {
                throw new IllegalStateException("b");
            } else if (n == 3) {
                throw new RuntimeException("b");
            }
        }

        public static String message(Throwable e) {
            return e.getMessage();
        }

        public static String tag(String tag, Throwable e) {
            return tag + e.getMessage();
        }
    }
}
