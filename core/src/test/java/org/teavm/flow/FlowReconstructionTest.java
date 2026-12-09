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
package org.teavm.flow;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import org.teavm.model.BasicBlock;
import org.teavm.model.Program;
import org.teavm.model.TryCatchBlock;
import org.teavm.model.instructions.BranchingCondition;
import org.teavm.model.instructions.BranchingInstruction;
import org.teavm.model.instructions.ExitInstruction;
import org.teavm.model.instructions.JumpInstruction;
import org.teavm.model.instructions.SwitchInstruction;
import org.teavm.model.instructions.SwitchTableEntry;
import org.teavm.model.util.TransitionExtractor;

public class FlowReconstructionTest {
    @Test
    public void simple() {
        var program = buildProgram(new int[][] {
                { 1 },
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                1: terminate
                """.stripIndent()
        );
    }

    @Test
    public void nestedLoopsDiscoveredInInnerFirstOrder() {
        // Loops are nested three deep: loop 0 contains loop 1, which contains loop 3. Loop 3 is reached
        // from loop 1's body, while block 4 branches back to both 1 and 3, so the loop that block 4
        // belongs to is found below another one. Every loop that contains block 4 must be reported
        // for it, otherwise the branches to 1 and 3 have no enclosing loop to break to.
        var program = buildProgram(new int[][] {
                { 1, 2 },
                { 3 },
                null,
                { 0, 4 },
                { 1, 3 },
        });
        assertFlow(
                program,
                """
                block_2: block
                  loop_0: loop
                    0: br 1 block_2
                    loop_1: loop
                      1: br 3
                      loop_3: loop
                        3: br loop_0 4
                        4: br loop_1 loop_3
                      end
                    end
                  end
                end
                2: terminate
                """.stripIndent()
        );
    }

    @Test
    public void simpleIfThenElse() {
        var program = buildProgram(new int[][] {
                { 1, 2 },
                { 3 },
                { 3 },
                null
        });
        assertFlow(
                program,
                """
                block_3: block
                  block_2: block
                    0: br 1 block_2
                    1: br block_3
                  end
                  2: br block_3
                end
                3: terminate
                """.stripIndent()
        );
    }

    @Test
    public void simpleIfThen() {
        var program = buildProgram(new int[][] {
                { 1, 2 },
                { 2 },
                null
        });
        assertFlow(
                program,
                """
                block_2: block
                  0: br 1 block_2
                  1: br block_2
                end
                2: terminate
                """.stripIndent()
        );
    }

    @Test
    public void ifThenWithMultipleBreaks() {
        var program = buildProgram(new int[][] {
                { 1, 4 },
                { 2, 4 },
                { 3, 4 },
                { 4 },
                null
        });
        assertFlow(
                program,
                """
                block_4: block
                  0: br 1 block_4
                  1: br 2 block_4
                  2: br 3 block_4
                  3: br block_4
                end
                4: terminate
                """.stripIndent()
        );
    }

    @Test
    public void whileLoop() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                { 1 },
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                block_3: block
                  loop_1: loop
                    1: br 2 block_3
                    2: br loop_1
                  end
                end
                3: terminate
                """.stripIndent()
        );
    }

    @Test
    public void doWhileLoop() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2 },
                { 1, 3 },
                null,
        });
        assertFlow(
                program,
                """
                0: br 1
                loop_1: loop
                  1: br 2
                  2: br loop_1 3
                end
                3: terminate
                """.stripIndent()
        );
    }

    @Test
    public void doWhileLoopSingleNode() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 1, 2 },
                null,
        });
        assertFlow(
                program,
                """
                0: br 1
                loop_1: loop
                  1: br loop_1 2
                end
                2: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopWithSeveralExits() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                { 5 },
                { 4, 6 },
                { 5 },
                null,
                { 1 },
        });
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  loop_1: loop
                    block_3: block
                      1: br 2 block_3
                      2: br block_5
                    end
                    block_6: block
                      3: br 4 block_6
                      4: br block_5
                    end
                    6: br loop_1
                  end
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopWithContinue() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2 },
                { 3, 1 },
                { 4 },
                { 5, 1 },
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                loop_1: loop
                  1: br 2
                  2: br 3 loop_1
                  3: br 4
                  4: br 5 loop_1
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopWithNonTrivialContinue() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2 },
                { 3, 4 },
                { 1 },
                { 5 },
                { 6, 1 },
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                loop_1: loop
                  1: br 2
                  block_4: block
                    2: br 3 block_4
                    3: br loop_1
                  end
                  4: br 5
                  5: br 6 loop_1
                end
                6: terminate
                """.stripIndent()
        );
    }

    @Test
    public void simpleTryCatch() {
        var program = buildProgram(new int[][] {
                null,
                null
        });
        addExceptionHandler(program, 0, 1, "java.lang.RuntimeException", 1);
        assertFlow(
                program,
                """
                try
                  0: terminate
                catch java.lang.RuntimeException 1
                1: terminate
                """.stripIndent()
        );
    }

    @Test
    public void longerTryCatch() {
        var program = buildProgram(new int[][] {
                { 1 },
                null,
                null
        });
        addExceptionHandler(program, 0, 2, "java.lang.RuntimeException", 2);
        assertFlow(
                program,
                """
                block_2: block
                  try
                    0: br 1
                    1: terminate
                  catch java.lang.RuntimeException block_2
                end
                2: terminate
                """.stripIndent()
        );
    }

    @Test
    public void tryCatchWithHandlers() {
        var program = buildProgram(new int[][] {
                { 1 },
                null,
                null,
                null
        });
        addExceptionHandler(program, 0, 2, "A", 2);
        addExceptionHandler(program, 0, 2, "B", 3);
        assertFlow(
                program,
                """
                block_3: block
                  block_2: block
                    try
                      try
                        0: br 1
                        1: terminate
                      catch A block_2
                    catch B block_3
                  end
                  2: terminate
                end
                3: terminate
                """.stripIndent()
        );
    }

    @Test
    public void mutiCatch() {
        var program = buildProgram(new int[][] {
                { 1 },
                null,
                null
        });
        addExceptionHandler(program, 0, 2, "A", 2);
        addExceptionHandler(program, 0, 2, "B", 2);
        assertFlow(
                program,
                """
                block_2: block
                  try
                    try
                      0: br 1
                      1: terminate
                    catch A block_2
                  catch B block_2
                end
                2: terminate
                """.stripIndent()
        );
    }

    @Test
    public void catchWithRecovery() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 3 },
                { 3 },
                null
        });
        addExceptionHandler(program, 0, 2, "A", 2);
        assertFlow(
                program,
                """
                block_3: block
                  block_2: block
                    try
                      0: br 1
                      1: br block_3
                    catch A block_2
                  end
                  2: br block_3
                end
                3: terminate
                """.stripIndent()
        );
    }

    @Test
    public void ifThenElseInTryCatch() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                { 4 },
                { 4 },
                null,
                null
        });
        addExceptionHandler(program, 1, 5, "java.lang.RuntimeException", 5);
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  try
                    block_4: block
                      block_3: block
                        1: br 2 block_3
                        2: br block_4
                      end
                      3: br block_4
                    end
                    4: terminate
                  catch java.lang.RuntimeException block_5
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void tryCatchInThenBranch() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 4 },
                { 5 },
                null,
                { 5 },
                null
        });
        addExceptionHandler(program, 2, 3, "java.lang.RuntimeException", 3);
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  block_4: block
                    1: br 2 block_4
                    try
                      2: br block_5
                    catch java.lang.RuntimeException 3
                    3: terminate
                  end
                  4: br block_5
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopInTryCatch() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                { 1 },
                null,
                null
        });
        addExceptionHandler(program, 1, 3, "A", 4);
        assertFlow(
                program,
                """
                0: br 1
                block_4: block
                  block_3: block
                    try
                      loop_1: loop
                        1: br 2 block_3
                        2: br loop_1
                      end
                    catch A block_4
                  end
                  3: terminate
                end
                4: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopExitPartiallyInTryCatch() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                { 1 },
                { 4 },
                null,
                null
        });
        addExceptionHandler(program, 1, 4, "A", 5);
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  try
                    block_3: block
                      loop_1: loop
                        1: br 2 block_3
                        2: br loop_1
                      end
                    end
                    3: br 4
                  catch A block_5
                  4: terminate
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopExitsWithAndWithoutTry() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 6 },
                { 3, 4 },
                { 1 },
                { 5 },
                null,
                { 7 },
                null,
                null
        });
        addExceptionHandler(program, 1, 6, "A", 8);
        assertFlow(
                program,
                """
                0: br 1
                block_8: block
                  block_6: block
                    try
                      loop_1: loop
                        1: br 2 block_6
                        block_3: block
                          2: br block_3 4
                          4: br 5
                          5: terminate
                        end
                        3: br loop_1
                      end
                    catch A block_8
                  end
                  6: br 7
                  7: terminate
                end
                8: terminate
                """.stripIndent()
        );
    }

    @Test
    public void tryBeforeLoopAndLoopStart() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2 },
                { 3, 6 },
                { 4 },
                { 5 },
                { 2 },
                null,
                null
        });
        addExceptionHandler(program, 1, 4, "A", 7);
        assertFlow(
                program,
                """
                0: br 1
                block_7: block
                  block_6: block
                    try
                      1: br 2
                    catch A block_7
                    loop_2: loop
                      try
                        2: br 3 block_6
                        3: br 4
                      catch A block_7
                      4: br 5
                      5: br loop_2
                    end
                  end
                  6: terminate
                end
                7: terminate
                """.stripIndent()
        );
    }

    @Test
    public void tryLoopEndAndAfterLoop() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2 },
                { 3, 6 },
                { 4 },
                { 5 },
                { 2 },
                { 7 },
                { 8 },
                null,
                null
        });
        addExceptionHandler(program, 4, 8, "A", 9);
        assertFlow(
                program,
                """
                0: br 1
                1: br 2
                block_9: block
                  block_6: block
                    loop_2: loop
                      2: br 3 block_6
                      3: br 4
                      try
                        4: br 5
                        5: br loop_2
                      catch A block_9
                    end
                  end
                  try
                    6: br 7
                    7: br 8
                  catch A block_9
                  8: terminate
                end
                9: terminate
                """.stripIndent()
        );
    }

    @Test
    public void tryPartiallyThenElse() {
        var program = buildProgram(new int[][] {
                { 1, 4 },
                { 2 },
                { 3 },
                { 7 },
                { 5 },
                { 6 },
                { 7 },
                null,
                null
        });
        addExceptionHandler(program, 2, 5, "A", 8);
        assertFlow(
                program,
                """
                block_8: block
                  block_7: block
                    block_4: block
                      0: br 1 block_4
                      1: br 2
                      try
                        2: br 3
                        3: br block_7
                      catch A block_8
                    end
                    try
                      4: br 5
                    catch A block_8
                    5: br 6
                    6: br block_7
                  end
                  7: terminate
                end
                8: terminate
                """.stripIndent()
        );
    }

    @Test
    public void consecutiveTryCatch() {
        // Two sequential blocks each inside DIFFERENT try-catch regions.
        // Block 0 in try-catch A, block 1 in try-catch B (same depth, different handler).
        // The handler for B (block 4) must be wrapped in block_4 so that the catch label resolves.
        var program = buildProgram(new int[][] {
                { 1 },
                { 2 },
                null,
                null,
                null
        });
        addExceptionHandler(program, 0, 1, "A", 3);
        addExceptionHandler(program, 1, 2, "B", 4);
        assertFlow(
                program,
                """
                block_3: block
                  try
                    0: br 1
                  catch A block_3
                  block_4: block
                    try
                      1: br 2
                    catch B block_4
                    2: terminate
                  end
                  4: terminate
                end
                3: terminate
                """.stripIndent()
        );
    }

    @Test
    public void switchInLoop() {
        // A switch inside a loop: default target continues the loop, two case targets exit.
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3, 4 },
                { 1 },
                { 5 },
                { 5 },
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  loop_1: loop
                    block_2: block
                      block_4: block
                        1: br 3 block_4 block_2
                        3: br block_5
                      end
                      4: br block_5
                    end
                    2: br loop_1
                  end
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void switchWithTryCatchThreeWay() {
        // Switch in a try-catch loop: 3 successors with 3 distinct priorities
        // (loop-continue-in-TC > loop-exit-in-TC > loop-exit-no-TC).
        // block 4 is outside the try-catch region and must not be placed inside the try.
        var program = buildProgram(new int[][] {
                { 1 },        // 0 → 1
                { 3, 4, 2 },  // 1: switch default=3, case1=4, case2=2
                { 1 },        // 2 → 1 (loop back)
                { 6 },        // 3 → 6
                { 6 },        // 4 → 6
                null,         // 5 (exception handler A)
                null          // 6
        });
        addExceptionHandler(program, 1, 4, "A", 5);
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  block_6: block
                    block_4: block
                      try
                        loop_1: loop
                          block_2: block
                            1: br block_4 block_2 3
                            3: br block_6
                          end
                          2: br loop_1
                        end
                      catch A block_5
                    end
                    4: br block_6
                  end
                  6: terminate
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void largeSwitchInLoop() {
        // Same as switchInLoop, but with more than 4 successors, so that a different sorting path is taken.
        // Continuing the loop must still be preferred over exiting it.
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3, 4, 5, 6 },
                { 1 },
                { 7 },
                { 7 },
                { 7 },
                { 7 },
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                block_7: block
                  loop_1: loop
                    block_2: block
                      block_6: block
                        block_5: block
                          block_4: block
                            1: br 3 block_4 block_5 block_6 block_2
                            3: br block_7
                          end
                          4: br block_7
                        end
                        5: br block_7
                      end
                      6: br block_7
                    end
                    2: br loop_1
                  end
                end
                7: terminate
                """.stripIndent()
        );
    }

    @Test
    public void nestedLoops() {
        var program = buildProgram(new int[][] {
                { 1 },     // 0 → outer loop head
                { 2 },     // 1: outer loop head → inner loop head
                { 3, 4 },  // 2: inner loop body
                { 2 },     // 3: inner loop back
                { 1, 5 },  // 4: after inner loop, continue outer or exit
                null       // 5
        });
        assertFlow(
                program,
                """
                0: br 1
                loop_1: loop
                  1: br 2
                  block_4: block
                    loop_2: loop
                      2: br 3 block_4
                      3: br loop_2
                    end
                  end
                  4: br loop_1 5
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void tryCatchAroundNestedLoops() {
        var program = buildProgram(new int[][] {
                { 1 },        // 0 → outer loop head
                { 2 },        // 1: outer loop head
                { 3, 4 },     // 2: inner loop head, branch
                { 2 },        // 3: inner loop back
                { 1, 5 },     // 4: after inner loop, continue outer or exit
                null,         // 5
                null          // 6 (exception handler)
        });
        addExceptionHandler(program, 1, 5, "A", 6);
        assertFlow(
                program,
                """
                0: br 1
                block_6: block
                  try
                    loop_1: loop
                      1: br 2
                      block_4: block
                        loop_2: loop
                          2: br 3 block_4
                          3: br loop_2
                        end
                      end
                      4: br loop_1 5
                    end
                  catch A block_6
                  5: terminate
                end
                6: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopBreakToOuter() {
        // Inner loop (loop_2) can break out to block_5 via the outer loop (loop_1).
        var program = buildProgram(new int[][] {
                { 1 },        // 0 → outer loop head
                { 2, 5 },     // 1: outer loop body or exit
                { 3, 4 },     // 2: inner loop head, continue or exit inner
                { 2 },        // 3: inner loop back
                { 1 },        // 4: after inner loop, continue outer
                null          // 5
        });
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  loop_1: loop
                    1: br 2 block_5
                    block_4: block
                      loop_2: loop
                        2: br 3 block_4
                        3: br loop_2
                      end
                    end
                    4: br loop_1
                  end
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopExitVisitedBeforeOtherLoopNodes() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                { 4, 5 },
                { 5 },
                { 6 },
                { 1 },
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                block_4: block
                  loop_1: loop
                    block_5: block
                      block_3: block
                        1: br 2 block_3
                        2: br block_4 block_5
                      end
                      3: br block_5
                    end
                    5: br loop_1
                  end
                end
                4: br 6
                6: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopExitWithMultiplePredecessors() {
        // while (true) { if (p) { if (c1 || c2) { B; break; } } else { E } F } D
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 5 },
                { 3, 4 },
                { 7 },
                { 3, 6 },
                { 6 },
                { 1 },
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                block_3: block
                  loop_1: loop
                    block_6: block
                      block_5: block
                        1: br 2 block_5
                        2: br block_3 4
                        4: br block_3 block_6
                      end
                      5: br block_6
                    end
                    6: br loop_1
                  end
                end
                3: br 7
                7: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopWithTerminatingExits() {
        // for (i = 0; i < n; ++i) { if (a[i] != b[i]) return false; } return true;
        var program = buildProgram(new int[][] {
                { 1 },
                { 3, 2 },
                { 5, 4 },
                null,
                null,
                { 1 }
        });
        assertFlow(
                program,
                """
                0: br 1
                block_3: block
                  loop_1: loop
                    1: br block_3 2
                    block_5: block
                      2: br block_5 4
                      4: terminate
                    end
                    5: br loop_1
                  end
                end
                3: terminate
                """.stripIndent()
        );
    }

    @Test
    public void invertedLoopWithTerminatingExit() {
        // if (n > 0) { do { if (a[i] != b[i]) return false; } while (++i < n); } return true;
        var program = buildProgram(new int[][] {
                { 1, 4 },
                { 2, 3 },
                { 1, 4 },
                null,
                null
        });
        assertFlow(
                program,
                """
                block_4: block
                  0: br 1 block_4
                  loop_1: loop
                    block_2: block
                      1: br block_2 3
                      3: terminate
                    end
                    2: br loop_1 block_4
                  end
                end
                4: terminate
                """.stripIndent()
        );
    }

    @Test
    public void infiniteLoopWithTerminatingExits() {
        // while (true) { if (a) return 1; if (b) return 2; }
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                { 4, 1 },
                null,
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                block_3: block
                  loop_1: loop
                    1: br 2 block_3
                    2: br 4 loop_1
                  end
                  4: terminate
                end
                3: terminate
                """.stripIndent()
        );
    }

    @Test
    public void returnFromNestedLoop() {
        // while (a) { while (b) { if (c) return; } } D
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 5 },
                { 3, 1 },
                { 4, 2 },
                null,
                null
        });
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  loop_1: loop
                    1: br 2 block_5
                    loop_2: loop
                      2: br 3 loop_1
                      3: br 4 loop_2
                    end
                  end
                  4: terminate
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void tryCatchFollowedByBlockInLoop() {
        // Reduced from BufferedReaderLinesStream.next
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                null,
                { 4, 5 },
                { 6, 7 },
                { 2 },
                { 3 },
                { 9 },
                null,
                null
        });
        addExceptionHandler(program, 3, 5, "A", 8);
        addExceptionHandler(program, 7, 8, "A", 8);
        assertFlow(
                program,
                """
                0: br 1
                block_2: block
                  1: br block_2 3
                  block_8: block
                    block_5: block
                      loop_3: loop
                        block_6: block
                          try
                            3: br 4 block_5
                            4: br block_6 7
                            7: br 9
                          catch A block_8
                          9: terminate
                        end
                        6: br loop_3
                      end
                    end
                    5: br block_2
                  end
                  8: terminate
                end
                2: terminate
                """.stripIndent()
        );
    }

    @Test
    public void openNestedTryCatchesAtOnce() {
        // Blocks for handlers start before block 3, so both try/catches are opened at block 3
        var program = buildProgram(new int[][] {
                { 1 },
                { 2 },
                { 3 },
                { 4 },
                null,
                null,
                null
        });
        addExceptionHandler(program, 0, 1, "B", 6);
        addExceptionHandler(program, 1, 2, "A", 5);
        addExceptionHandler(program, 3, 4, "A", 5);
        addExceptionHandler(program, 3, 4, "B", 6);
        assertFlow(
                program,
                """
                block_6: block
                  try
                    0: br 1
                  catch B block_6
                  block_5: block
                    try
                      1: br 2
                    catch A block_5
                    2: br 3
                    try
                      try
                        3: br 4
                      catch A block_5
                    catch B block_6
                    4: terminate
                  end
                  5: terminate
                end
                6: terminate
                """.stripIndent()
        );
    }

    @Test
    public void tryCatchEndsAtBlockTarget() {
        // Reduced from JupiterAssertionsSupport.nullSafeToString
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                { 4 },
                { 4 },
                null,
                null
        });
        addExceptionHandler(program, 1, 4, "A", 5);
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  block_4: block
                    try
                      block_3: block
                        1: br 2 block_3
                        2: br block_4
                      end
                      3: br block_4
                    catch A block_5
                  end
                  4: terminate
                end
                5: terminate
                """.stripIndent()
        );
    }

    @Test
    public void tryCatchWithExitsInTheMiddle() {
        // Taken from PushbackReader.read: synchronized block with several returns, each return exits
        // the monitor outside of try/catch
        var program = buildProgram(new int[][] {
                { 1 },
                { 19 },
                { 4, 5 },
                null,
                null,
                { 4, 6 },
                { 7, 4 },
                { 8, 9 },
                { 13, 14 },
                { 10, 11 },
                { 12 },
                { 12 },
                { 8 },
                { 15, 16 },
                { 20 },
                { 17, 18 },
                { 22 },
                { 24 },
                { 23 },
                { 2, 3 },
                null,
                null,
                null,
                null,
                null
        });
        addExceptionHandler(program, 2, 20, null, 21);
        assertFlow(
                program,
                """
                0: br 1
                1: br 19
                block_21: block
                  block_23: block
                    block_24: block
                      block_22: block
                        block_20: block
                          try
                            block_3: block
                              19: br 2 block_3
                              block_7: block
                                block_4: block
                                  2: br block_4 5
                                  5: br block_4 6
                                  6: br block_7 block_4
                                end
                                4: terminate
                              end
                              block_8: block
                                7: br block_8 9
                                block_12: block
                                  block_11: block
                                    9: br 10 block_11
                                    10: br block_12
                                  end
                                  11: br block_12
                                end
                                12: br block_8
                              end
                              block_14: block
                                8: br 13 block_14
                                block_16: block
                                  13: br 15 block_16
                                  block_18: block
                                    15: br 17 block_18
                                    17: br block_24
                                  end
                                  18: br block_23
                                end
                                16: br block_22
                              end
                              14: br block_20
                            end
                            3: terminate
                          catch null block_21
                        end
                        20: terminate
                      end
                      22: terminate
                    end
                    24: terminate
                  end
                  23: terminate
                end
                21: terminate
                """.stripIndent()
        );
    }

    @Test
    public void loopWithExitReachableFromTwoBodyBlocks() {
        var program = buildProgram(new int[][] {
                { 1 },
                { 2, 3 },
                null,
                { 4, 5 },
                { 8 },
                null,
                { 2 },
                { 9, 10 },
                { 6, 7 },
                null,
                { 11, 9 },
                { 8 }
        });
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  block_2: block
                    1: br block_2 3
                    3: br 4 block_5
                    4: br 8
                    block_9: block
                      loop_8: loop
                        block_7: block
                          8: br 6 block_7
                          6: br block_2
                        end
                        7: br block_9 10
                        10: br 11 block_9
                        11: br loop_8
                      end
                    end
                    9: terminate
                  end
                  2: terminate
                end
                5: terminate
                """.stripIndent()
        );
    }

    // Loop preheader 3 (as inserted by LICM) is not covered by try/catch which covers both code before loop
    // and the loop itself. Entering nested try/catch at 8 must not be treated as leaving the outer try/catch.
    // The preheader stays outside of the try/catch: block_5 is not wrapped in it as a whole.
    @Test
    public void loopWithNestedTryCatchAndPreheaderOutsideTry() {
        var program = buildProgram(new int[][] {
                { 1 }, { 2, 5 }, { 3 }, { 4 }, { 6, 7 }, null, { 8 }, { 5 }, { 4 }, null
        });
        addExceptionHandler(program, 8, 9, "java.lang.Exception", 9);
        addExceptionHandler(program, 1, 3, null, 9);
        addExceptionHandler(program, 4, 9, null, 9);
        assertFlow(
                program,
                """
                0: br 1
                block_9: block
                  block_5: block
                    try
                      1: br 2 block_5
                      2: br 3
                    catch null block_9
                    3: br 4
                    try
                      block_7: block
                        loop_4: loop
                          4: br 6 block_7
                          6: br 8
                          try
                            8: br loop_4
                          catch java.lang.Exception block_9
                        end
                      end
                      7: br block_5
                    catch null block_9
                  end
                  try
                    5: terminate
                  catch null block_9
                end
                9: terminate
                """.stripIndent()
        );
    }

    // Loop 3-4 never exits normally, and its preheader 2 is outside of try/catch (loop invariant motion creates
    // preheaders without try/catches). Nothing but the loop opens try/catch of loop head, so the loop must be
    // wrapped in it. Otherwise exceptions thrown by the loop are not caught.
    @Test
    public void loopWithoutExitsInTryCatchAfterPreheaderOutsideTry() {
        var program = buildProgram(new int[][] {
                { 1 }, { 2 }, { 3 }, { 4 }, { 3 }, null
        });
        addExceptionHandler(program, 1, 2, "java.lang.Exception", 5);
        addExceptionHandler(program, 3, 5, "java.lang.Exception", 5);
        assertFlow(
                program,
                """
                0: br 1
                block_5: block
                  try
                    1: br 2
                  catch java.lang.Exception block_5
                  2: br 3
                  try
                    loop_3: loop
                      3: br 4
                      4: br loop_3
                    end
                  catch java.lang.Exception block_5
                end
                5: terminate
                """.stripIndent()
        );
    }

    // Node 0 is outside of try/catch, the self-loop 2 after it is inside, and both are in block_3, whose target
    // 3 is inside too. The try/catch opened around loop 2 ends with block_3 and must not be opened again around
    // the whole block, otherwise node 0 would be covered by it.
    @Test
    public void loopInTryCatchInsideBlockStartingOutsideTry() {
        var program = buildProgram(new int[][] {
                { 2, 3, 2 }, null, { 3, 2 }, { 0, 1, 1 }, { 5 }, null
        });
        addExceptionHandler(program, 1, 4, null, 4);
        assertFlow(
                program,
                """
                block_4: block
                  loop_0: loop
                    block_3: block
                      0: br block_3 2 2
                      try
                        loop_2: loop
                          2: br block_3 loop_2
                        end
                      catch null block_4
                    end
                    try
                      3: br 1 1 loop_0
                    catch null block_4
                  end
                  try
                    1: terminate
                  catch null block_4
                end
                4: br 5
                5: terminate
                """.stripIndent()
        );
    }

    // Nodes 1 and 2 have the same innermost try/catch, but different outer ones. Node 1 must not be placed
    // in the try/catches of node 2 just because the innermost ones match.
    @Test
    public void tryCatchChainsDifferingOnlyInOuterLevels() {
        var program = buildProgram(new int[][] {
                { 2 }, { 0 }, { 1, 2, 2 }, { 0 }
        });
        addExceptionHandler(program, 0, 3, "java.lang.Exception", 3);
        addExceptionHandler(program, 0, 1, null, 3);
        addExceptionHandler(program, 2, 3, null, 3);
        addExceptionHandler(program, 0, 1, "java.lang.Exception", 3);
        addExceptionHandler(program, 1, 2, "java.lang.Exception", 3);
        assertFlow(
                program,
                """
                loop_0: loop
                  block_3: block
                    try
                      try
                        try
                          0: br 2
                        catch java.lang.Exception block_3
                      catch null block_3
                    catch java.lang.Exception block_3
                    try
                      try
                        loop_2: loop
                          2: br loop_2 loop_2 1
                        end
                      catch java.lang.Exception block_3
                    catch null block_3
                    try
                      try
                        1: br loop_0
                      catch java.lang.Exception block_3
                    catch java.lang.Exception block_3
                  end
                  3: br loop_0
                end
                """.stripIndent()
        );
    }

    // Handler 7 is shared by node 1 before the loop and node 4 inside the loop. DFS reaches it through the loop
    // first, so unless it's treated as loop's outer target, it's placed inside loop's range, and block_7 would
    // cross the loop.
    @Test
    public void handlerSharedByLoopAndCodeBeforeLoop() {
        var program = buildProgram(new int[][] {
                { 1, 2 }, { 3 }, { 3 }, { 4, 5 }, { 3 }, { 3, 6 }, null, null
        });
        addExceptionHandler(program, 1, 2, null, 7);
        addExceptionHandler(program, 4, 5, null, 7);
        assertFlow(
                program,
                """
                block_7: block
                  block_3: block
                    block_2: block
                      0: br 1 block_2
                      try
                        1: br block_3
                      catch null block_7
                    end
                    2: br block_3
                  end
                  loop_3: loop
                    block_5: block
                      3: br 4 block_5
                      try
                        4: br loop_3
                      catch null block_7
                    end
                    5: br loop_3 6
                  end
                  6: terminate
                end
                7: terminate
                """.stripIndent()
        );
    }

    @Test
    public void switchInLoopSharesTargetWithNestedLoopExit() {
        var program = buildProgram(new int[][] {
                { 6 }, { 6 }, { 3 }, null, { 5, 3 }, { 2, 4 }, { 2, 1, 5 }
        });
        assertFlow(
                program,
                """
                0: br 6
                block_3: block
                  loop_6: loop
                    block_1: block
                      block_2: block
                        6: br block_1 5 block_2
                        loop_5: loop
                          5: br block_2 4
                          4: br loop_5 block_3
                        end
                      end
                      2: br block_3
                    end
                    1: br loop_6
                  end
                end
                3: terminate
                """);
    }

    @Test
    public void retryInCatchHandlerOfLoopWithExitJoiningCodeBeforeLoop() {
        var program = buildProgram(new int[][] {
                { 1 }, { 2, 3 }, null, { 6 }, { 3 }, null, { 2 }, { 4, 5 }
        });
        addExceptionHandler(program, 3, 4, "java.lang.IllegalStateException", 7);
        assertFlow(
                program,
                """
                0: br 1
                block_2: block
                  1: br block_2 3
                  block_6: block
                    loop_3: loop
                      try
                        3: br block_6
                      catch java.lang.IllegalStateException 7
                      block_4: block
                        7: br block_4 5
                        5: terminate
                      end
                      4: br loop_3
                    end
                  end
                  6: br block_2
                end
                2: terminate
                """);
    }

    @Test
    public void loopOuterTargetInTryCatchOfLoopHead() {
        var program = buildProgram(new int[][] {
                { 3 }, null, { 1, 5 }, { 1, 2 }, null, { 2 }
        });
        addExceptionHandler(program, 1, 3, null, 4);
        assertFlow(
                program,
                """
                0: br 3
                block_4: block
                  block_1: block
                    3: br block_1 2
                    loop_2: loop
                      try
                        2: br block_1 5
                      catch null block_4
                      5: br loop_2
                    end
                  end
                  try
                    1: terminate
                  catch null block_4
                end
                4: terminate
                """);
    }

    private void assertFlow(Program program, String expected) {
        var flow = new FlowReconstruction().reconstruct(program);
        assertEquals(expected, formatFlow(flow));
        checkFlow(flow);
    }

    private void checkFlow(List<FlowTreeNode> flow) {
        checkBlockAfter(flow, null);
        checkJumps(flow, null, new HashSet<>());
    }

    // Ensures that each block is followed by its jump target, and that each jump either refers to enclosing
    // block or loop, or falls through to the next block
    private void checkJumps(List<FlowTreeNode> nodes, BasicBlock continuation, Set<BasicBlock> labels) {
        for (var i = 0; i < nodes.size(); ++i) {
            var next = i + 1 < nodes.size() ? firstBlock(nodes.get(i + 1)) : continuation;
            checkJumps(nodes.get(i), next, labels);
        }
    }

    private void checkJumps(FlowTreeNode node, BasicBlock continuation, Set<BasicBlock> labels) {
        node.acceptVisitor(new FlowTreeNodeVisitor() {
            @Override
            public void visit(FlowTreeNode.Region node) {
                var transitionExtractor = new TransitionExtractor();
                for (var i = 0; i < node.blocks.size(); ++i) {
                    var block = node.blocks.get(i);
                    var next = i + 1 < node.blocks.size() ? node.blocks.get(i + 1) : continuation;
                    block.getLastInstruction().acceptVisitor(transitionExtractor);
                    var targets = transitionExtractor.getTargets();
                    if (targets == null) {
                        continue;
                    }
                    for (var target : targets) {
                        assertTrue("jump from " + block.getIndex() + " to " + target.getIndex()
                                + " is neither break nor fall through", labels.contains(target) || target == next);
                    }
                }
            }

            @Override
            public void visit(FlowTreeNode.TryCatch node) {
                assertTrue("handler " + node.catchBlock.getIndex() + " is not reachable from try/catch",
                        labels.contains(node.catchBlock) || node.catchBlock == continuation);
                checkJumps(node.tryBody, continuation, labels);
            }

            @Override
            public void visit(FlowTreeNode.Loop node) {
                var added = labels.add(node.head);
                checkJumps(node.body, continuation, labels);
                if (added) {
                    labels.remove(node.head);
                }
            }

            @Override
            public void visit(FlowTreeNode.Block node) {
                assertEquals("block is not followed by its jump target", node.jumpTarget.getIndex(),
                        continuation != null ? continuation.getIndex() : -1);
                var added = labels.add(node.jumpTarget);
                checkJumps(node.body, node.jumpTarget, labels);
                if (added) {
                    labels.remove(node.jumpTarget);
                }
            }
        });
    }

    // Ensures that blockAfter of each try/catch is the block which receives control
    // when try/catch completes normally
    private void checkBlockAfter(List<FlowTreeNode> nodes, BasicBlock continuation) {
        for (var i = 0; i < nodes.size(); ++i) {
            var next = i + 1 < nodes.size() ? firstBlock(nodes.get(i + 1)) : continuation;
            checkBlockAfter(nodes.get(i), next);
        }
    }

    private void checkBlockAfter(FlowTreeNode node, BasicBlock continuation) {
        node.acceptVisitor(new FlowTreeNodeVisitor() {
            @Override
            public void visit(FlowTreeNode.Region node) {
            }

            @Override
            public void visit(FlowTreeNode.TryCatch node) {
                assertEquals("blockAfter of try/catch starting at " + firstBlock(node).getIndex(),
                        continuation != null ? continuation.getIndex() : null,
                        node.blockAfter != null ? node.blockAfter.getIndex() : null);
                // Breaking out of such block would fall off the end of try body, instead of jumping to blockAfter
                assertFalse("try/catch starting at " + firstBlock(node).getIndex() + " ends with block",
                        node.tryBody.get(node.tryBody.size() - 1) instanceof FlowTreeNode.Block);
                checkBlockAfter(node.tryBody, continuation);
            }

            @Override
            public void visit(FlowTreeNode.Loop node) {
                checkBlockAfter(node.body, continuation);
            }

            @Override
            public void visit(FlowTreeNode.Block node) {
                checkBlockAfter(node.body, node.jumpTarget);
            }
        });
    }

    private BasicBlock firstBlock(FlowTreeNode node) {
        var result = new BasicBlock[1];
        node.acceptVisitor(new FlowTreeNodeVisitor() {
            @Override
            public void visit(FlowTreeNode.Region node) {
                result[0] = node.blocks.get(0);
            }

            @Override
            public void visit(FlowTreeNode.TryCatch node) {
                result[0] = firstBlock(node.tryBody.get(0));
            }

            @Override
            public void visit(FlowTreeNode.Loop node) {
                result[0] = node.head;
            }

            @Override
            public void visit(FlowTreeNode.Block node) {
                result[0] = firstBlock(node.body.get(0));
            }
        });
        return result[0];
    }

    private Program buildProgram(int[][] transitions) {
        var program = new Program();
        var variable = program.createVariable();
        for (var i = 0; i < transitions.length; ++i) {
            program.createBasicBlock();
        }
        for (var i = 0; i < transitions.length; ++i) {
            var block = program.basicBlockAt(i);
            var blockTransitions = transitions[i];
            if (blockTransitions == null) {
                block.add(new ExitInstruction());
            } else if (blockTransitions.length == 1) {
                var jump = new JumpInstruction();
                jump.setTarget(program.basicBlockAt(blockTransitions[0]));
                block.add(jump);
            } else if (blockTransitions.length == 2) {
                var branch = new BranchingInstruction(BranchingCondition.EQUAL);
                branch.setOperand(variable);
                branch.setConsequent(program.basicBlockAt(blockTransitions[0]));
                branch.setAlternative(program.basicBlockAt(blockTransitions[1]));
                block.add(branch);
            } else {
                var switchInstruction = new SwitchInstruction();
                switchInstruction.setCondition(variable);
                for (var j = 1; j < blockTransitions.length; ++j) {
                    var entry = new SwitchTableEntry();
                    entry.setCondition(j);
                    entry.setTarget(program.basicBlockAt(blockTransitions[j]));
                    switchInstruction.getEntries().add(entry);
                }
                switchInstruction.setDefaultTarget(program.basicBlockAt(blockTransitions[0]));
                block.add(switchInstruction);
            }
        }
        return program;
    }

    private void addExceptionHandler(Program program, int start, int end, String exceptionType, int handler) {
        for (var i = start; i < end; ++i) {
            var tryCatchBlock = new TryCatchBlock();
            tryCatchBlock.setExceptionType(exceptionType);
            tryCatchBlock.setHandler(program.basicBlockAt(handler));
            program.basicBlockAt(i).getTryCatchBlocks().add(tryCatchBlock);
        }
    }

    private String formatFlow(List<FlowTreeNode> nodes) {
        var sb = new StringBuilder();
        var labels = new HashMap<Integer, String>();
        for (var part : nodes) {
            formatFlow(part, sb, 0, labels);
        }
        return sb.toString();
    }

    private void formatFlow(FlowTreeNode node, StringBuilder sb, int depth, Map<Integer, String> labels) {
        node.acceptVisitor(new FlowTreeNodeVisitor() {
            @Override
            public void visit(FlowTreeNode.Region node) {
                var transitionExtractor = new TransitionExtractor();
                for (var block : node.blocks) {
                    sb.append("  ".repeat(depth)).append(block.getIndex()).append(": ");
                    block.getLastInstruction().acceptVisitor(transitionExtractor);
                    var transitions = transitionExtractor.getTargets();
                    if (transitions == null || transitions.length == 0) {
                        sb.append("terminate");
                    } else {
                        sb.append("br");
                        for (var target : transitions) {
                            sb.append(" ");
                            var label = labels.get(target.getIndex());
                            sb.append(label != null ? label : target.getIndex());
                        }
                    }
                    sb.append("\n");
                }
            }

            @Override
            public void visit(FlowTreeNode.TryCatch node) {
                sb.append("  ".repeat(depth)).append("try").append("\n");
                for (var part : node.tryBody) {
                    formatFlow(part, sb, depth + 1, labels);
                }
                var label = labels.get(node.catchBlock.getIndex());
                sb.append("  ".repeat(depth)).append("catch ").append(node.exceptionType).append(" ")
                        .append(label != null ? label : node.catchBlock.getIndex()).append("\n");
            }

            @Override
            public void visit(FlowTreeNode.Loop node) {
                var label = "loop_" + node.head.getIndex();
                labels.put(node.head.getIndex(), label);
                sb.append("  ".repeat(depth)).append(label).append(": loop\n");
                for (var part : node.body) {
                    formatFlow(part, sb, depth + 1, labels);
                }
                labels.remove(node.head.getIndex());
                sb.append("  ".repeat(depth)).append("end\n");
            }

            @Override
            public void visit(FlowTreeNode.Block node) {
                var label = "block_" + node.jumpTarget.getIndex();
                labels.put(node.jumpTarget.getIndex(), label);
                sb.append("  ".repeat(depth)).append(label).append(": block\n");
                for (var part : node.body) {
                    formatFlow(part, sb, depth + 1, labels);
                }
                labels.remove(node.jumpTarget.getIndex());
                sb.append("  ".repeat(depth)).append("end\n");
            }
        });
    }
}
