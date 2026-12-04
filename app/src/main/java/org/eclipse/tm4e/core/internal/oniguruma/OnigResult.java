/*
 * 基于 Sora TextMate 0.23.6 的 OnigResult 接口。
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.tm4e.core.internal.oniguruma;

import java.util.Arrays;

public final class OnigResult {
    private final int[] captures;
    private final int indexInScanner;

    OnigResult(int[] captures, int indexInScanner) {
        this.captures = captures;
        this.indexInScanner = indexInScanner;
    }

    public int getIndex() {
        return indexInScanner;
    }

    public int locationAt(int index) {
        return Math.max(0, captures[1 + index * 2]);
    }

    public int count() {
        return (captures.length - 1) / 2;
    }

    public int lengthAt(int index) {
        return Math.max(0, captures[2 + index * 2] - captures[1 + index * 2]);
    }

    @Override
    public String toString() {
        return "OnigResult[indexInScanner=" + indexInScanner + ", captures=" + Arrays.toString(captures) + "]";
    }
}
