/*
 * 基于 Sora TextMate 0.23.6 的 OnigRegExp 接口。
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.tm4e.core.internal.oniguruma;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.eclipse.jdt.annotation.Nullable;

public final class OnigRegExp {
    private final String pattern;
    private final NativeOniguruma scanner;

    public OnigRegExp(String pattern) {
        this(pattern, false);
    }

    public OnigRegExp(String pattern, boolean ignoreCase) {
        this.pattern = pattern;
        scanner = new NativeOniguruma(Collections.singletonList(pattern), ignoreCase);
    }

    @Nullable
    public OnigResult search(OnigString source, int startPosition) {
        int[] captures = scanner.find(source, startPosition);
        return captures == null ? null : new OnigResult(captures, -1);
    }

    /** 校验自定义语法并返回捕获组数，原生表达式在调用结束时释放。 */
    public static int validate(String expression, boolean consuming) {
        return NativeOniguruma.validate(expression.getBytes(StandardCharsets.UTF_8), consuming);
    }

    public String pattern() {
        return pattern;
    }

    @Override
    public String toString() {
        return "OnigRegExp[pattern=" + pattern + "]";
    }
}
