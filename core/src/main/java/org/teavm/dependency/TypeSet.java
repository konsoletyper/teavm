/*
 *  Copyright 2018 Alexey Andreev.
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.NoSuchElementException;
import org.teavm.model.ValueType;

public class TypeSet implements Iterable<DependencyType> {
    static final int BITS_IN_CHUNK = 2048;
    static final int WORDS_IN_CHUNK = BITS_IN_CHUNK / Long.SIZE;
    static final DependencyType[] EMPTY_TYPES = new DependencyType[0];
    private final DependencyAnalyzer dependencyAnalyzer;
    final Chunk[] chunks;
    private int size = -1;

    TypeSet(DependencyAnalyzer dependencyAnalyzer, Chunk[] chunks) {
        this.dependencyAnalyzer = dependencyAnalyzer;
        this.chunks = chunks;
    }

    public boolean contains(DependencyType type) {
        var id = type.index;
        var chunkIndex = id / BITS_IN_CHUNK;
        if (chunkIndex >= chunks.length) {
            return false;
        }
        var chunk = chunks[chunkIndex];
        if (chunk == null) {
            return false;
        }
        var indexInChunk = id % BITS_IN_CHUNK;
        var wordIndex = indexInChunk / Long.SIZE;
        var bitIndex = indexInChunk % Long.SIZE;
        return ((chunk.data[wordIndex] >> bitIndex) & 1) == 1;
    }

    @Override
    public Iterator<DependencyType> iterator() {
        return new Iterator<>() {
            int chunkIndex = -1;
            Chunk chunk;
            int wordInChunk = -1;
            int bitInChunk;
            boolean valid;
            boolean done;

            @Override
            public boolean hasNext() {
                fill();
                return !done;
            }

            @Override
            public DependencyType next() {
                fill();
                if (done) {
                    throw new NoSuchElementException();
                }
                var result = dependencyAnalyzer.types.get(chunkIndex * BITS_IN_CHUNK
                        + wordInChunk * Long.SIZE + bitInChunk);
                valid = false;
                return result;
            }

            private void fill() {
                if (valid) {
                    return;
                }
                valid = true;
                if (chunk == null) {
                    nextChunk();
                    if (!done) {
                        nextWord();
                        firstBit();
                    }
                } else {
                    nextBit();
                    if (bitInChunk >= Long.SIZE) {
                        nextWord();
                        if (wordInChunk >= WORDS_IN_CHUNK) {
                            nextChunk();
                            if (done) {
                                return;
                            }
                            wordInChunk = -1;
                            nextWord();
                        }
                        firstBit();
                    }
                }
            }

            private void firstBit() {
                var word = chunk.data[wordInChunk];
                bitInChunk = Long.numberOfTrailingZeros(word);
            }

            private void nextBit() {
                var word = chunk.data[wordInChunk];
                bitInChunk += 1 + Long.numberOfTrailingZeros(word >>> (bitInChunk + 1));
            }

            private void nextWord() {
                while (++wordInChunk < WORDS_IN_CHUNK) {
                    if (chunk.data[wordInChunk] != 0) {
                        return;
                    }
                }
            }

            private void nextChunk() {
                while (++chunkIndex < chunks.length) {
                    chunk = chunks[chunkIndex];
                    if (chunk != null) {
                        return;
                    }
                }
                done = true;
            }
        };
    }

    ValueType[] getValueTypes() {
        var result = new LinkedHashSet<ValueType>();
        for (var type : this) {
            result.add(type.getValueType());
        }
        return result.toArray(new ValueType[0]);
    }

    boolean hasMoreValueTypesThan(int limit) {
        if (typeCount() <= limit) {
            return false;
        }
        var valueTypes = new HashSet<ValueType>();
        for (var type : this) {
            if (valueTypes.add(type.getValueType()) && valueTypes.size() > limit) {
                return true;
            }
        }
        return false;
    }

    ValueType[] getClassLiterals() {
        var result = new ArrayList<ValueType>();
        for (var type : this) {
            if (type instanceof DependencyType.ClassLiteral literal) {
                result.add(literal.getClassType());
            }
        }
        return result.toArray(new ValueType[0]);
    }

    boolean hasType(DependencyType type) {
        var id = type.index;
        var chunkIndex = id / BITS_IN_CHUNK;
        if (chunkIndex >= chunks.length) {
            return false;
        }
        var chunk = chunks[chunkIndex];
        if (chunk == null) {
            return false;
        }
        var indexInChunk = id % BITS_IN_CHUNK;
        var wordIndex = indexInChunk / Long.SIZE;
        var bitIndex = indexInChunk % Long.SIZE;
        return ((chunk.data[wordIndex] >> bitIndex) & 1) == 1;
    }

    boolean hasType(ValueType type) {
        if (type instanceof ValueType.Object && !type.isObject("java.lang.Class")) {
            var heapObject = dependencyAnalyzer.findHeapObjectType(type);
            return heapObject != null && hasType(heapObject);
        }
        type = ArrayDegreeLimit.apply(type);
        for (var candidate : this) {
            if (candidate.getValueType().equals(type)) {
                return true;
            }
        }
        return false;
    }

    boolean hasAnyType() {
        return typeCount() > 0;
    }

    int typeCount() {
        if (size < 0) {
            var result = 0;
            for (var chunk : chunks) {
                if (chunk != null) {
                    result += chunk.size();
                }
            }
            size = result;
        }
        return size;
    }

    static class Chunk {
        private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;
        long[] data;
        int hash;
        int size = -1;

        Chunk(long[] data) {
            this.data = data;
            var hash = 0L;
            for (var e : data) {
                hash = (hash ^ e) * HASH_MULTIPLIER;
                hash ^= hash >>> 32;
            }
            this.hash = (int) hash;
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (obj == this) {
                return true;
            }
            if (!(obj instanceof Chunk that)) {
                return false;
            }
            for (var i = 0; i < data.length; ++i) {
                if (that.data[i] != data[i]) {
                    return false;
                }
            }
            return true;
        }

        int size() {
            if (size < 0) {
                var result = 0;
                for (var word : data) {
                    result += Long.bitCount(word);
                }
                this.size = result;
            }
            return size;
        }
    }
}
