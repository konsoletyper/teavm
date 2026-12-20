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
package org.teavm.tooling.transformation;

import java.nio.charset.StandardCharsets;
import org.teavm.extension.spi.transformation.ResourceTransformer;
import org.teavm.extension.spi.transformation.ResourceTransformerEnvironment;

/**
 * Synthesizes {@code SynthesizingTestGenerated} from {@link SynthesizingTestPrototype} and makes
 * {@link SynthesizingTestApplication} use it.
 */
public class SynthesizingResourceTransformer implements ResourceTransformer {
    static final String GENERATED_MARKER = "GENERATED_MARKER";
    private static final String PACKAGE = "org/teavm/tooling/transformation/";

    @Override
    public byte[] transform(ResourceTransformerEnvironment environment, String name, byte[] resource) {
        if (!name.equals(PACKAGE + "SynthesizingTestApplication.class")) {
            return resource;
        }
        var prototype = environment.readResource(PACKAGE + "SynthesizingTestPrototype.class");
        var generated = replaceAll(replaceAll(prototype, "SynthesizingTestPrototype", "SynthesizingTestGenerated"),
                "PROTOTYPE_MARKER", GENERATED_MARKER);
        environment.submitResource(PACKAGE + "SynthesizingTestGenerated.class", generated);
        return replaceAll(resource, "SynthesizingTestPrototype", "SynthesizingTestGenerated");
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
