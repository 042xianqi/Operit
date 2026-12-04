package org.eclipse.tm4e.core.internal.oniguruma;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.util.List;
import org.eclipse.tm4e.core.TMException;
import org.junit.Test;

public class NativeOnigurumaTest {
    @Test
    public void picksEarliestThenFirstRuleAndMapsUtf16Captures() {
        OnigScanner scanner = new OnigScanner(List.of("(tail)", "(中文👋)(x)?", "中文"));
        OnigString source = OnigString.of("👋 中文👋 tail");
        OnigScannerMatch first = scanner.findNextMatch(source, 0);
        assertNotNull(first);
        assertEquals(1, first.index);
        assertEquals(new OnigCaptureIndex(3, 7), first.getCaptureIndices()[1]);
        assertEquals(OnigCaptureIndex.EMPTY, first.getCaptureIndices()[2]);
        assertEquals(0, scanner.findNextMatch(source, 7).index);
        assertNull(scanner.findNextMatch(OnigString.of("other"), 0));
    }

    @Test
    public void rechecksPositionAnchorAfterEarlierMissOnSameInput() {
        OnigScanner scanner = new OnigScanner(List.of("\\Gx"));
        OnigString source = OnigString.of("ax");
        assertNull(scanner.findNextMatch(source, 0));
        assertEquals(new OnigCaptureIndex(1, 2), scanner.findNextMatch(source, 1).getCaptureIndices()[0]);
    }

    @Test
    public void validationAndSingleExpressionSearchUseTheSameEngine() {
        assertEquals(2, OnigRegExp.validate("(a)(b)?", true));
        assertThrows(IllegalArgumentException.class, () -> OnigRegExp.validate("a*", true));
        assertThrows(TMException.class, () -> OnigRegExp.validate("(", false));
        OnigResult result = new OnigRegExp("(abc)", true).search(OnigString.of("ABC"), 0);
        assertNotNull(result);
        assertEquals(2, result.count());
        assertEquals(3, result.lengthAt(1));
    }
}