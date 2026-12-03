/*
 *  Copyright 2024 konsoletyper.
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
package org.teavm.model.optimization;

import com.carrotsearch.hppc.IntStack;
import org.teavm.common.GraphBuilder;
import org.teavm.model.Program;
import org.teavm.model.Variable;
import org.teavm.model.instructions.NullConstantInstruction;
import org.teavm.model.util.InstructionVariableMapper;

public class RedundantPhiElimination implements MethodOptimization {
    @Override
    public boolean optimize(MethodOptimizationContext context, Program program) {
        var changed = foldNullPhis(program);
        var map = new int[program.variableCount()];
        for (var i = 0; i < map.length; ++i) {
            map[i] = i;
        }
        for (var block : program.getBasicBlocks()) {
            changed |= block.getPhis().removeIf(phi -> {
                if (phi.getIncomings().isEmpty()) {
                    return true;
                }
                Variable singleInput = null;
                for (var incoming : phi.getIncomings()) {
                    if (incoming.getValue() != phi.getReceiver()) {
                        if (singleInput == null) {
                            singleInput = incoming.getValue();
                        } else if (singleInput != incoming.getValue()) {
                            return false;
                        }
                    }
                }
                if (singleInput != null) {
                    map[phi.getReceiver().getIndex()] = map[singleInput.getIndex()];
                }
                return true;
            });
        }
        if (changed) {
            var mapper = new InstructionVariableMapper(v -> program.variableAt(map(map, v.getIndex())));
            for (var block : program.getBasicBlocks()) {
                mapper.apply(block);
            }
        }
        return changed;
    }

    private boolean foldNullPhis(Program program) {
        var count = program.variableCount();
        var nullConstants = new boolean[count];
        var nullPhis = new boolean[count];
        var phiUsages = new GraphBuilder(count);
        var hasPhis = false;
        for (var block : program.getBasicBlocks()) {
            for (var phi : block.getPhis()) {
                hasPhis = true;
                nullPhis[phi.getReceiver().getIndex()] = true;
                for (var incoming : phi.getIncomings()) {
                    phiUsages.addEdge(incoming.getValue().getIndex(), phi.getReceiver().getIndex());
                }
            }
            for (var insn : block) {
                if (insn instanceof NullConstantInstruction nullConst) {
                    nullConstants[nullConst.getReceiver().getIndex()] = true;
                }
            }
        }
        if (!hasPhis) {
            return false;
        }
        var usages = phiUsages.build();

        var stack = new IntStack();
        for (var block : program.getBasicBlocks()) {
            for (var phi : block.getPhis()) {
                var receiver = phi.getReceiver().getIndex();
                for (var incoming : phi.getIncomings()) {
                    var input = incoming.getValue().getIndex();
                    if (input != receiver && !nullConstants[input] && !nullPhis[input]) {
                        nullPhis[receiver] = false;
                        stack.push(receiver);
                        break;
                    }
                }
            }
        }
        while (!stack.isEmpty()) {
            for (var usage : usages.outgoingEdges(stack.pop())) {
                if (nullPhis[usage]) {
                    nullPhis[usage] = false;
                    stack.push(usage);
                }
            }
        }

        // Only take phis that actually receive null from some null constant. Remaining ones form cycles
        // without any input from outside, which only happens in unreachable code, so leave them as is.
        var reached = new boolean[count];
        for (var i = 0; i < count; ++i) {
            if (nullConstants[i]) {
                stack.push(i);
            }
        }
        while (!stack.isEmpty()) {
            for (var usage : usages.outgoingEdges(stack.pop())) {
                if (nullPhis[usage] && !reached[usage]) {
                    reached[usage] = true;
                    stack.push(usage);
                }
            }
        }

        var changed = false;
        for (var block : program.getBasicBlocks()) {
            var phis = block.getPhis();
            for (var i = phis.size() - 1; i >= 0; --i) {
                var receiver = phis.get(i).getReceiver();
                if (reached[receiver.getIndex()]) {
                    phis.remove(i);
                    var nullConstant = new NullConstantInstruction();
                    nullConstant.setReceiver(receiver);
                    block.addFirst(nullConstant);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static int map(int[] array, int index) {
        var result = array[index];
        if (result != index) {
            var newResult = map(array, result);
            if (newResult != result) {
                array[index] = newResult;
            }
            result = newResult;
        }
        return result;
    }
}
