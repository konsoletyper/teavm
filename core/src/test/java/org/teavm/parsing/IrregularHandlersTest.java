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
package org.teavm.parsing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;
import static org.objectweb.asm.Opcodes.ACC_PUBLIC;
import static org.objectweb.asm.Opcodes.ACC_STATIC;
import static org.objectweb.asm.Opcodes.ALOAD;
import static org.objectweb.asm.Opcodes.ARETURN;
import static org.objectweb.asm.Opcodes.ASTORE;
import static org.objectweb.asm.Opcodes.DUP;
import static org.objectweb.asm.Opcodes.GOTO;
import static org.objectweb.asm.Opcodes.ICONST_0;
import static org.objectweb.asm.Opcodes.ICONST_3;
import static org.objectweb.asm.Opcodes.IFEQ;
import static org.objectweb.asm.Opcodes.IF_ICMPGE;
import static org.objectweb.asm.Opcodes.ILOAD;
import static org.objectweb.asm.Opcodes.INVOKESPECIAL;
import static org.objectweb.asm.Opcodes.INVOKESTATIC;
import static org.objectweb.asm.Opcodes.INVOKEVIRTUAL;
import static org.objectweb.asm.Opcodes.IRETURN;
import static org.objectweb.asm.Opcodes.ISTORE;
import static org.objectweb.asm.Opcodes.NEW;
import java.util.HashSet;
import java.util.function.Consumer;
import org.junit.Test;
import org.objectweb.asm.Label;
import org.objectweb.asm.tree.MethodNode;
import org.teavm.model.BasicBlock;
import org.teavm.model.MethodHolder;
import org.teavm.model.Program;
import org.teavm.model.ReferenceCache;
import org.teavm.model.Variable;
import org.teavm.model.text.ListingBuilder;
import org.teavm.model.util.ProgramChecker;
import org.teavm.model.util.TransitionExtractor;

public class IrregularHandlersTest {
    private static final String RTE = "java/lang/RuntimeException";

    @Test
    public void jumpIntoHandlerWithValue() {
        var program = parse("(I)Ljava/lang/Object;", mv -> {
            var tryStart = new Label();
            var tryEnd = new Label();
            var handler = new Label();
            mv.visitTryCatchBlock(tryStart, tryEnd, handler, RTE);
            mv.visitVarInsn(ILOAD, 0);
            mv.visitJumpInsn(IFEQ, tryStart);
            newException(mv);
            mv.visitJumpInsn(GOTO, handler);
            mv.visitLabel(tryStart);
            thrower(mv);
            mv.visitLdcInsn("none");
            mv.visitInsn(ARETURN);
            mv.visitLabel(tryEnd);
            mv.visitLabel(handler);
            mv.visitVarInsn(ASTORE, 1);
            mv.visitVarInsn(ALOAD, 1);
            mv.visitMethodInsn(INVOKEVIRTUAL, RTE, "getMessage", "()Ljava/lang/String;", false);
            mv.visitInsn(ARETURN);
        });
        assertExceptionMergedWithNormalValue(program);
    }

    @Test
    public void handlerIsLoopHead() {
        parse("(I)I", mv -> {
            var handler = new Label();
            var tryStart = new Label();
            var tryEnd = new Label();
            var exit = new Label();
            mv.visitTryCatchBlock(tryStart, tryEnd, handler, RTE);
            mv.visitInsn(ICONST_0);
            mv.visitVarInsn(ISTORE, 1);
            newException(mv);
            mv.visitLabel(handler);
            mv.visitVarInsn(ASTORE, 2);
            mv.visitIincInsn(1, 1);
            mv.visitVarInsn(ILOAD, 1);
            mv.visitInsn(ICONST_3);
            mv.visitJumpInsn(IF_ICMPGE, exit);
            mv.visitLabel(tryStart);
            thrower(mv);
            newException(mv);
            mv.visitJumpInsn(GOTO, handler);
            mv.visitLabel(tryEnd);
            mv.visitLabel(exit);
            mv.visitVarInsn(ILOAD, 1);
            mv.visitInsn(IRETURN);
        });
    }

    @Test
    public void handlerIsExitOfEnclosingTry() {
        parse("(I)Ljava/lang/Object;", mv -> {
            var outerStart = new Label();
            var outerEnd = new Label();
            var innerStart = new Label();
            var innerEnd = new Label();
            var outerHandler = new Label();
            var innerHandler = new Label();
            mv.visitTryCatchBlock(innerStart, innerEnd, innerHandler, RTE);
            mv.visitTryCatchBlock(outerStart, outerEnd, outerHandler, null);
            mv.visitLabel(outerStart);
            mv.visitLabel(innerStart);
            thrower(mv);
            mv.visitLabel(innerEnd);
            newException(mv);
            mv.visitJumpInsn(GOTO, innerHandler);
            mv.visitLabel(outerEnd);
            mv.visitLabel(outerHandler);
            mv.visitVarInsn(ASTORE, 1);
            mv.visitLdcInsn("outer");
            mv.visitInsn(ARETURN);
            mv.visitLabel(innerHandler);
            mv.visitVarInsn(ASTORE, 1);
            mv.visitVarInsn(ALOAD, 1);
            mv.visitInsn(ARETURN);
        });
    }

    @Test
    public void handlersCoverEachOther() {
        parse("(I)Ljava/lang/Object;", mv -> {
            var first = new Label();
            var second = new Label();
            var firstStart = new Label();
            var firstEnd = new Label();
            var secondStart = new Label();
            var secondEnd = new Label();
            var toSecond = new Label();
            mv.visitTryCatchBlock(firstStart, firstEnd, second, RTE);
            mv.visitTryCatchBlock(secondStart, secondEnd, first, RTE);
            mv.visitVarInsn(ILOAD, 0);
            mv.visitJumpInsn(IFEQ, toSecond);
            newException(mv);
            mv.visitJumpInsn(GOTO, first);
            mv.visitLabel(toSecond);
            newException(mv);
            mv.visitJumpInsn(GOTO, second);
            mv.visitLabel(first);
            mv.visitVarInsn(ASTORE, 1);
            mv.visitLabel(firstStart);
            thrower(mv);
            mv.visitLabel(firstEnd);
            mv.visitVarInsn(ALOAD, 1);
            mv.visitInsn(ARETURN);
            mv.visitLabel(second);
            mv.visitVarInsn(ASTORE, 1);
            mv.visitLabel(secondStart);
            thrower(mv);
            mv.visitLabel(secondEnd);
            mv.visitVarInsn(ALOAD, 1);
            mv.visitInsn(ARETURN);
        });
    }

    private static void newException(MethodNode mv) {
        mv.visitTypeInsn(NEW, RTE);
        mv.visitInsn(DUP);
        mv.visitLdcInsn("normal");
        mv.visitMethodInsn(INVOKESPECIAL, RTE, "<init>", "(Ljava/lang/String;)V", false);
    }

    private static void thrower(MethodNode mv) {
        mv.visitMethodInsn(INVOKESTATIC, "Foo", "thrower", "()V", false);
    }

    private static Program parse(String desc, Consumer<MethodNode> body) {
        var node = new MethodNode(ACC_PUBLIC | ACC_STATIC, "test", desc, null, null);
        body.accept(node);
        node.maxLocals = 4;
        node.maxStack = 4;
        MethodHolder method = new Parser(new ReferenceCache()).parseMethod(node, "Test.java");
        var program = method.getProgram();
        ProgramChecker.verify(program, method, "after parsing");
        assertHandlersHaveNoNormalPredecessors(program);
        return program;
    }

    private static void assertExceptionMergedWithNormalValue(Program program) {
        var exceptionVariables = new HashSet<Variable>();
        for (var block : program.getBasicBlocks()) {
            if (block.getExceptionVariable() != null) {
                exceptionVariables.add(block.getExceptionVariable());
            }
        }
        for (var block : program.getBasicBlocks()) {
            for (var phi : block.getPhis()) {
                var hasException = false;
                var hasOther = false;
                for (var incoming : phi.getIncomings()) {
                    if (exceptionVariables.contains(incoming.getValue())) {
                        hasException = true;
                    } else {
                        hasOther = true;
                    }
                }
                if (hasException && hasOther) {
                    return;
                }
            }
        }
        fail("no phi merges exception with value from normal path\n" + listing(program));
    }

    private static String listing(Program program) {
        return new ListingBuilder().buildListing(program, "  ");
    }

    private static void assertHandlersHaveNoNormalPredecessors(Program program) {
        var normalPredecessors = new int[program.basicBlockCount()];
        var transitionExtractor = new TransitionExtractor();
        for (var block : program.getBasicBlocks()) {
            var last = block.getLastInstruction();
            if (last == null) {
                continue;
            }
            last.acceptVisitor(transitionExtractor);
            if (transitionExtractor.getTargets() != null) {
                for (BasicBlock target : transitionExtractor.getTargets()) {
                    normalPredecessors[target.getIndex()]++;
                }
            }
        }
        var isHandler = new boolean[program.basicBlockCount()];
        for (var block : program.getBasicBlocks()) {
            for (var tryCatch : block.getTryCatchBlocks()) {
                assertEquals("normal predecessors of handler $" + tryCatch.getHandler().getIndex() + "\n"
                        + listing(program), 0, normalPredecessors[tryCatch.getHandler().getIndex()]);
                isHandler[tryCatch.getHandler().getIndex()] = true;
            }
        }
        for (var block : program.getBasicBlocks()) {
            if (!isHandler[block.getIndex()]) {
                assertNull("exception variable on non-handler $" + block.getIndex() + "\n" + listing(program),
                        block.getExceptionVariable());
            }
        }
    }
}
