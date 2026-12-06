/*
 * 基于 Sora TextMate 0.23.6 的 OnigScanner 接口。
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.tm4e.core.internal.oniguruma;

import java.util.List;
import org.eclipse.jdt.annotation.Nullable;

public final class OnigScanner {
    private final NativeOniguruma scanner;

    public OnigScanner(List<String> expressions) {
        scanner = new NativeOniguruma(expressions, false);
    }

    @Nullable
    public OnigScannerMatch findNextMatch(OnigString source, int startPosition) {
        int[] captures = scanner.find(source, source.getByteIndexOfChar(startPosition));
        return captures == null ? null : new OnigScannerMatch(new OnigResult(captures, captures[0]), source);
    }
}
