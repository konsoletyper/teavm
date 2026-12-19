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
package org.teavm.model.util;

import org.teavm.model.BasicBlock;
import org.teavm.model.Program;
import org.teavm.model.instructions.JumpInstruction;

/**
 * Ensures that exception handlers have no normal predecessors, by moving the handler's entry to a new block
 * that jumps to the original handler. Works on programs not in SSA form only.
 */
public class ExceptionHandlerNormalizer {
    public void normalize(Program program) {
        var blockCount = program.basicBlockCount();
        var hasNormalPredecessor = new boolean[blockCount];
        var transitionExtractor = new TransitionExtractor();
        for (var i = 0; i < blockCount; ++i) {
            var last = program.basicBlockAt(i).getLastInstruction();
            if (last == null) {
                continue;
            }
            last.acceptVisitor(transitionExtractor);
            var targets = transitionExtractor.getTargets();
            if (targets != null) {
                for (var target : targets) {
                    hasNormalPredecessor[target.getIndex()] = true;
                }
            }
        }

        var entries = new BasicBlock[blockCount];
        for (var i = 0; i < blockCount; ++i) {
            for (var tryCatch : program.basicBlockAt(i).getTryCatchBlocks()) {
                var handler = tryCatch.getHandler();
                if (!hasNormalPredecessor[handler.getIndex()]) {
                    continue;
                }
                var entry = entries[handler.getIndex()];
                if (entry == null) {
                    entry = createEntry(program, handler);
                    entries[handler.getIndex()] = entry;
                }
                tryCatch.setHandler(entry);
            }
        }
    }

    private BasicBlock createEntry(Program program, BasicBlock handler) {
        var entry = program.createBasicBlock();
        entry.setExceptionVariable(handler.getExceptionVariable());
        handler.setExceptionVariable(null);
        var jump = new JumpInstruction();
        jump.setTarget(handler);
        var first = handler.getFirstInstruction();
        if (first != null) {
            jump.setLocation(first.getLocation());
        }
        entry.add(jump);
        return entry;
    }
}
