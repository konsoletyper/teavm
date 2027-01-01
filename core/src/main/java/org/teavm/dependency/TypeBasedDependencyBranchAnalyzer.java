/*
 *  Copyright 2027 Alexey Andreev.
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

import com.carrotsearch.hppc.IntArrayList;
import org.teavm.common.GraphUtils;
import org.teavm.model.Program;
import org.teavm.model.instructions.BranchingCondition;
import org.teavm.model.instructions.BranchingInstruction;
import org.teavm.model.instructions.IsInstanceInstruction;
import org.teavm.model.util.ProgramUtils;

class TypeBasedDependencyBranchAnalyzer {
    TypeBasedBranch root = new TypeBasedBranch(-1, null);

    boolean find(Program program) {
        var hasInstanceOfVars = false;
        var hasBranches = false;
        for (var i = 0; i < program.basicBlockCount(); i++) {
            var block = program.basicBlockAt(i);
            for (var insn : block) {
                hasInstanceOfVars |= insn instanceof IsInstanceInstruction;
            }
            if (block.getLastInstruction() instanceof BranchingInstruction branch) {
                hasBranches |= branch.getCondition() == BranchingCondition.EQUAL
                        || branch.getCondition() == BranchingCondition.NOT_EQUAL;
            }
        }
        if (!hasInstanceOfVars || !hasBranches) {
            return false;
        }

        var cfg = ProgramUtils.buildControlFlowGraph(program);
        var dom = GraphUtils.buildDominatorTree(cfg);
        var domGraph = GraphUtils.buildDominatorGraph(dom, program.basicBlockCount());
        var instanceOfVars = new IsInstanceInstruction[program.variableCount()];
        var branches = new TypeBasedBranch[program.basicBlockCount()];
        var stack = new IntArrayList();
        for (var i = program.basicBlockCount() - 1; i >= 0; --i) {
            if (dom.immediateDominatorOf(i) < 0) {
                branches[i] = root;
                stack.add(i);
            }
        }
        while (!stack.isEmpty()) {
            var index = stack.removeLast();
            var block = program.basicBlockAt(index);
            var current = branches[index];
            current.basicBlocks.add(index);
            for (var succ : domGraph.outgoingEdges(index)) {
                branches[succ] = current;
                stack.add(succ);
            }

            for (var insn : block) {
                if (insn instanceof IsInstanceInstruction isInstance) {
                    instanceOfVars[isInstance.getReceiver().getIndex()] = isInstance;
                }
            }
            if (!(block.getLastInstruction() instanceof BranchingInstruction branch)
                    || branch.getCondition() != BranchingCondition.EQUAL
                    && branch.getCondition() != BranchingCondition.NOT_EQUAL) {
                continue;
            }
            var isInstance = instanceOfVars[branch.getOperand().getIndex()];
            if (isInstance == null) {
                continue;
            }
            var jumpTarget = branch.getCondition() == BranchingCondition.NOT_EQUAL
                    ? branch.getConsequent()
                    : branch.getAlternative();
            if (branch.getConsequent() != branch.getAlternative()
                    && cfg.incomingEdgesCount(jumpTarget.getIndex()) == 1
                    && dom.immediateDominatorOf(jumpTarget.getIndex()) == index) {
                var nested = new TypeBasedBranch(isInstance.getValue().getIndex(), isInstance.getType());
                current.nestedBranches.add(nested);
                branches[jumpTarget.getIndex()] = nested;
            }
        }
        return !root.nestedBranches.isEmpty();
    }
}
