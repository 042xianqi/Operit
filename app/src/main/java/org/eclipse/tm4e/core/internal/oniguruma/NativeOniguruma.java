package org.eclipse.tm4e.core.internal.oniguruma;

import java.lang.ref.PhantomReference;
import java.lang.ref.ReferenceQueue;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.eclipse.tm4e.core.TMException;

/** 管理一组编译好的原生表达式，生命周期与 TextMate 的规则缓存一致。 */
final class NativeOniguruma {
    private static final ReferenceQueue<NativeOniguruma> RELEASED = new ReferenceQueue<>();
    private static final Set<Allocation> ALLOCATIONS = ConcurrentHashMap.newKeySet();

    static {
        System.loadLibrary("workspace_oniguruma");
        Thread reaper = new Thread(NativeOniguruma::releaseUnreachable, "TextMate native cleanup");
        reaper.setDaemon(true);
        reaper.start();
    }

    private final long address;

    NativeOniguruma(List<String> expressions, boolean ignoreCase) {
        byte[][] utf8 = new byte[expressions.size()][];
        for (int index = 0; index < utf8.length; index++) {
            utf8[index] = expressions.get(index).getBytes(StandardCharsets.UTF_8);
        }
        address = create(utf8, ignoreCase);
        if (address == 0) throw new TMException("Cannot create TextMate regex scanner");
        try {
            ALLOCATIONS.add(new Allocation(this, address));
        } catch (RuntimeException | Error failure) {
            destroy(address);
            throw failure;
        }
    }

    int[] find(OnigString source, int byteOffset) {
        return search(address, source.bytesUTF8, source.matchSourceId, byteOffset);
    }

    private static void releaseUnreachable() {
        while (true) {
            try {
                Allocation allocation = (Allocation) RELEASED.remove();
                ALLOCATIONS.remove(allocation);
                destroy(allocation.address);
                allocation.clear();
            } catch (InterruptedException ignored) {
                // 清理线程在进程存续期间服务所有编辑器实例。
            }
        }
    }

    private static final class Allocation extends PhantomReference<NativeOniguruma> {
        final long address;

        Allocation(NativeOniguruma owner, long address) {
            super(owner, RELEASED);
            this.address = address;
        }
    }

    static native int validate(byte[] expression, boolean consuming);

    private static native long create(byte[][] expressions, boolean ignoreCase);

    // JNI 调用期间接收者仍可达，监视器串行化同一扫描器的捕获缓存。
    private synchronized native int[] search(long address, byte[] text, long sourceId, int byteOffset);

    private static native void destroy(long address);
}
