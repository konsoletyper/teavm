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
package org.teavm.extension;

import java.nio.charset.StandardCharsets;
import org.teavm.extension.spi.transformation.ResourceTransformer;
import org.teavm.extension.spi.transformation.ResourceTransformerEnvironment;

/**
 * Synthesizes {@code GreeterGenerated} class from {@link GreeterPrototype} and makes {@link SynthesizingGreeter}
 * use it. Names and constants are replaced with values of the same length to patch constant pool in place.
 */
@Autoregistered
public class SynthesizingResourceTransformer implements ResourceTransformer {
    private static final String PACKAGE = "org/teavm/extension/";
    private static final String TARGET = PACKAGE + "SynthesizingGreeter.class";

    @Override
    public byte[] transform(ResourceTransformerEnvironment environment, String name, byte[] resource) {
        if (!name.equals(TARGET)) {
            return resource;
        }
        var prototype = environment.readResource(PACKAGE + "GreeterPrototype.class");
        var generated = replaceAll(replaceAll(prototype, "GreeterPrototype", "GreeterGenerated"),
                "prototype-value", "generated-value");
        environment.submitResource(PACKAGE + "GreeterGenerated.class", generated);
        return replaceAll(resource, "GreeterPrototype", "GreeterGenerated");
    }

    private static byte[] replaceAll(byte[] data, String original, String replacement) {
        var pattern = original.getBytes(StandardCharsets.UTF_8);
        var replacementBytes = replacement.getBytes(StandardCharsets.UTF_8);
        var result = data.clone();
        outer:
        for (var i = 0; i <= result.length - pattern.length; ++i) {
            for (var j = 0; j < pattern.length; ++j) {
                if (result[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            System.arraycopy(replacementBytes, 0, result, i, replacementBytes.length);
        }
        return result;
    }
}
