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
import java.util.ArrayList;
import java.util.List;
import org.teavm.model.ValueType;

class TypeBasedBranch {
    int variable;
    ValueType filterType;
    IntArrayList basicBlocks = new IntArrayList();
    List<TypeBasedBranch> nestedBranches = new ArrayList<>();

    TypeBasedBranch(int variable, ValueType filterType) {
        this.variable = variable;
        this.filterType = filterType;
    }
}
