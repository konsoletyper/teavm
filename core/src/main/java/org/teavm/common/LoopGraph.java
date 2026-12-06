/*
 *  Copyright 2011 Alexey Andreev.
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
package org.teavm.common;

import com.carrotsearch.hppc.IntArrayList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class LoopGraph implements Graph {
    private static class LoopImpl implements Loop {
        final int head;
        LoopImpl parent;

        LoopImpl(int head) {
            this.head = head;
        }

        @Override
        public int getHead() {
            return head;
        }

        @Override
        public Loop getParent() {
            return parent;
        }

        @Override
        public boolean isChildOf(Loop other) {
            if (other == null) {
                return true;
            }
            for (Loop loop = this; loop != null; loop = loop.getParent()) {
                if (loop == other) {
                    return true;
                }
            }
            return false;
        }
    }

    private final Graph graph;
    private final LoopImpl[] loops;
    private final List<LoopImpl> knownLoops = new ArrayList<>();

    // Filled by the DFS pass. Unreachable nodes have -1 in preorder and postorder
    private int[] preorder;
    private int[] postorder;
    private int[] nodesInPreorder;
    private int reachableCount;

    public LoopGraph(Graph graph) {
        this.graph = graph;
        loops = new LoopImpl[graph.size()];
        if (graph.size() > 0) {
            walkDfs();
            findLoops();
        }
    }

    private void walkDfs() {
        var size = graph.size();
        preorder = new int[size];
        postorder = new int[size];
        nodesInPreorder = new int[size];
        Arrays.fill(preorder, -1);
        Arrays.fill(postorder, -1);

        var stack = new int[size];
        var successors = new int[size][];
        var nextSuccessor = new int[size];
        var depth = 0;
        var postorderIndex = 0;

        stack[depth++] = 0;
        enter(0, successors);
        while (depth > 0) {
            var node = stack[depth - 1];
            var nodeSuccessors = successors[node];
            if (nextSuccessor[node] < nodeSuccessors.length) {
                var successor = nodeSuccessors[nextSuccessor[node]++];
                if (preorder[successor] < 0) {
                    stack[depth++] = successor;
                    enter(successor, successors);
                }
            } else {
                --depth;
                postorder[node] = postorderIndex++;
                successors[node] = null;
            }
        }
    }

    private void enter(int node, int[][] successors) {
        preorder[node] = reachableCount;
        nodesInPreorder[reachableCount++] = node;
        successors[node] = graph.outgoingEdges(node);
    }

    private void findLoops() {
        var worklist = new IntArrayList();
        for (var i = reachableCount - 1; i >= 0; --i) {
            var head = nodesInPreorder[i];
            LoopImpl loop = null;
            for (var predecessor : graph.incomingEdges(head)) {
                if (isReachable(predecessor) && isAncestor(head, predecessor)) {
                    if (loop == null) {
                        loop = new LoopImpl(head);
                        knownLoops.add(loop);
                    }
                    worklist.add(predecessor);
                }
            }
            if (loop == null) {
                continue;
            }

            // Head is never reached by walks of nested loops, so it's not assigned to any loop yet.
            // Assigning it here also stops the walk when it reaches the head.
            loops[head] = loop;
            while (!worklist.isEmpty()) {
                var node = worklist.removeLast();
                var nodeLoop = loops[node];
                int nextNode;
                if (nodeLoop == null) {
                    loops[node] = loop;
                    nextNode = node;
                } else {
                    while (nodeLoop.parent != null) {
                        nodeLoop = nodeLoop.parent;
                    }
                    if (nodeLoop == loop) {
                        // Already visited by this walk
                        continue;
                    }
                    nodeLoop.parent = loop;
                    nextNode = nodeLoop.head;
                }
                for (var predecessor : graph.incomingEdges(nextNode)) {
                    if (isReachable(predecessor)) {
                        worklist.add(predecessor);
                    }
                }
            }
        }
    }

    private boolean isReachable(int node) {
        return preorder[node] >= 0;
    }

    private boolean isAncestor(int ancestor, int node) {
        return preorder[ancestor] <= preorder[node] && postorder[node] <= postorder[ancestor];
    }

    public Loop loopAt(int index) {
        return loops[index];
    }

    public Loop[] knownLoops() {
        return knownLoops.toArray(new Loop[0]);
    }

    @Override
    public int size() {
        return graph.size();
    }

    @Override
    public int[] incomingEdges(int node) {
        return graph.incomingEdges(node);
    }

    @Override
    public int copyIncomingEdges(int node, int[] target) {
        return graph.copyIncomingEdges(node, target);
    }

    @Override
    public int[] outgoingEdges(int node) {
        return graph.outgoingEdges(node);
    }

    @Override
    public int copyOutgoingEdges(int node, int[] target) {
        return graph.copyOutgoingEdges(node, target);
    }

    @Override
    public int incomingEdgesCount(int node) {
        return graph.incomingEdgesCount(node);
    }

    @Override
    public int outgoingEdgesCount(int node) {
        return graph.outgoingEdgesCount(node);
    }
}
