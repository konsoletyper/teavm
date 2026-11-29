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
package org.teavm.classlib.java.util;

import java.util.ArrayList;
import java.util.List;

public final class TStringJoiner {
    private final String delimiter;
    private final String prefix;
    private final String suffix;
    private List<String> elements = new ArrayList<>();
    private int length;
    private String value;

    public TStringJoiner(CharSequence delimiter) {
        this(delimiter, "", "");
    }

    public TStringJoiner(CharSequence delimiter, CharSequence prefix, CharSequence suffix) {
        this.delimiter = delimiter.toString();
        this.prefix = prefix.toString();
        this.suffix = suffix.toString();
        length = prefix.length() + suffix.length();
    }

    public TStringJoiner setEmptyValue(CharSequence emptyValue) {
        if (elements.isEmpty()) {
            value = emptyValue.toString();
            length = value.length();
        }
        return this;
    }

    public TStringJoiner add(CharSequence newElement) {
        var elem = newElement.toString();
        value = null;
        if (elements.isEmpty()) {
            length = prefix.length() + suffix.length() + elem.length();
        } else {
            length += delimiter.length() + elem.length();
        }
        elements.add(elem);
        return this;
    }

    public TStringJoiner merge(TStringJoiner other) {
        if (other.elements.isEmpty()) {
            return this;
        }
        var size = 0;
        for (var elem : other.elements) {
            size += elem.length();
        }
        size += other.delimiter.length() * (other.elements.size() - 1);
        var chars = new char[size];
        other.toCharArray(chars, 0);
        return add(new String(chars));
    }

    @Override
    public String toString() {
        if (value == null) {
            var chars = new char[length];
            prefix.getChars(0, prefix.length(), chars, 0);
            var pos = prefix.length();
            if (!elements.isEmpty()) {
               pos = toCharArray(chars, pos);
            }
            suffix.getChars(0, suffix.length(), chars, pos);
            value = new String(chars);
        }
        return value;
    }

    private int toCharArray(char[] chars, int pos) {
        var first = elements.get(0);
        first.getChars(0, first.length(), chars, pos);
        pos += first.length();
        for (var i = 1; i < elements.size(); ++i) {
            var elem = elements.get(i);
            delimiter.getChars(0, delimiter.length(), chars, pos);
            pos += delimiter.length();
            elem.getChars(0, elem.length(), chars, pos);
            pos += elem.length();
        }
        return pos;
    }

    public int length() {
        return length;
    }
}
