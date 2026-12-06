#include <jni.h>
#include <oniguruma.h>

#include <cstdint>
#include <memory>
#include <new>
#include <string_view>
#include <vector>

namespace {

void throw_java(JNIEnv* env, const char* type, const char* message) {
    if (jclass exception = env->FindClass(type)) {
        env->ThrowNew(exception, message);
    }
}

void throw_onig(JNIEnv* env, int status, OnigErrorInfo* info = nullptr) {
    OnigUChar message[ONIG_MAX_ERROR_MESSAGE_LEN];
    if (info != nullptr) {
        onig_error_code_to_str(message, status, info);
    } else {
        onig_error_code_to_str(message, status);
    }
    // JNI 错误文本只传 ASCII，避免把表达式中的 UTF-8 当成 JNI 的变体编码。
    for (auto* byte = message; *byte != 0; ++byte) {
        if (*byte > 0x7f) *byte = '?';
    }
    throw_java(env, "org/eclipse/tm4e/core/TMException", reinterpret_cast<const char*>(message));
}

int initialize_onig() {
    static const int status = [] {
        OnigEncoding encoding = ONIG_ENCODING_UTF8;
        return onig_initialize(&encoding, 1);
    }();
    return status;
}

struct Pattern {
    explicit Pattern(bool has_anchor) : has_position_anchor(has_anchor) {
        onig_region_init(&region);
    }

    ~Pattern() {
        onig_region_free(&region, 0);
        if (regex != nullptr) onig_free(regex);
    }

    Pattern(const Pattern&) = delete;
    Pattern& operator=(const Pattern&) = delete;

    int search(const OnigUChar* begin, const OnigUChar* end, jlong line_id, jint start) {
        // 同一条输入中，起点未越过上次匹配时可以复用捕获。\G 依赖每次传入的起点。
        if (!has_position_anchor && last_line == line_id && last_start <= start &&
            (last_status == ONIG_MISMATCH || (last_status >= 0 && region.beg[0] >= start))) {
            return last_status;
        }
        last_line = line_id;
        last_start = start;
        last_status = onig_search(regex, begin, end, begin + start, end, &region, ONIG_OPTION_NONE);
        return last_status;
    }

    OnigRegex regex = nullptr;
    OnigRegion region{};
    const bool has_position_anchor;
    jlong last_line = 0;
    jint last_start = 0;
    int last_status = ONIG_MISMATCH;
};

std::unique_ptr<Pattern> compile_pattern(JNIEnv* env, jbyteArray expression,
                                         std::vector<OnigUChar>& bytes, bool ignore_case) {
    const jsize length = env->GetArrayLength(expression);
    bytes.resize(static_cast<size_t>(length) + 1);
    env->GetByteArrayRegion(expression, 0, length, reinterpret_cast<jbyte*>(bytes.data()));
    if (env->ExceptionCheck()) return nullptr;
    const std::string_view text(reinterpret_cast<const char*>(bytes.data()), length);
    auto pattern = std::make_unique<Pattern>(text.find("\\G") != std::string_view::npos);
    const OnigOptionType options = ONIG_OPTION_CAPTURE_GROUP |
                                   (ignore_case ? ONIG_OPTION_IGNORECASE : ONIG_OPTION_NONE);
    OnigErrorInfo error{};
    const int status = onig_new(&pattern->regex, bytes.data(), bytes.data() + length,
                                options, ONIG_ENCODING_UTF8, ONIG_SYNTAX_DEFAULT, &error);
    if (status != ONIG_NORMAL) {
        throw_onig(env, status, &error);
        return nullptr;
    }
    return pattern;
}

struct Scanner {
    std::vector<std::unique_ptr<Pattern>> patterns;
    std::vector<jint> captures;
};

struct Subject {
    bool load(JNIEnv* env, jbyteArray input, jlong line_id) {
        if (id == line_id) return true;
        id = 0;
        const jsize length = env->GetArrayLength(input);
        // 保留结尾空间，空输入同样有可传给引擎的首地址。
        bytes.resize(static_cast<size_t>(length) + 1);
        env->GetByteArrayRegion(input, 0, length, reinterpret_cast<jbyte*>(bytes.data()));
        if (env->ExceptionCheck()) return false;
        id = line_id;
        return true;
    }

    jlong id = 0;
    std::vector<OnigUChar> bytes;
};

Scanner* from_handle(jlong address) {
    return reinterpret_cast<Scanner*>(static_cast<intptr_t>(address));
}

} // 命名空间

extern "C" JNIEXPORT jlong JNICALL
Java_org_eclipse_tm4e_core_internal_oniguruma_NativeOniguruma_create(
        JNIEnv* env, jclass, jobjectArray expressions, jboolean ignore_case) {
    try {
        const int status = initialize_onig();
        if (status != ONIG_NORMAL) {
            throw_onig(env, status);
            return 0;
        }
        auto scanner = std::make_unique<Scanner>();
        const jsize count = env->GetArrayLength(expressions);
        scanner->patterns.reserve(count);
        std::vector<OnigUChar> bytes;
        for (jsize index = 0; index < count; ++index) {
            auto expression = static_cast<jbyteArray>(env->GetObjectArrayElement(expressions, index));
            if (expression == nullptr) return 0;
            auto pattern = compile_pattern(env, expression, bytes, ignore_case);
            env->DeleteLocalRef(expression);
            if (!pattern) return 0;
            scanner->patterns.push_back(std::move(pattern));
        }
        return static_cast<jlong>(reinterpret_cast<intptr_t>(scanner.release()));
    } catch (const std::bad_alloc&) {
        throw_java(env, "java/lang/OutOfMemoryError", "Cannot compile TextMate expressions");
        return 0;
    }
}

extern "C" JNIEXPORT jint JNICALL
Java_org_eclipse_tm4e_core_internal_oniguruma_NativeOniguruma_validate(
        JNIEnv* env, jclass, jbyteArray expression, jboolean consuming) {
    try {
        const int status = initialize_onig();
        if (status != ONIG_NORMAL) {
            throw_onig(env, status);
            return 0;
        }
        std::vector<OnigUChar> bytes;
        auto pattern = compile_pattern(env, expression, bytes, false);
        if (!pattern) return 0;
        if (consuming) {
            const OnigUChar empty[] = {0};
            const int match = onig_match(pattern->regex, empty, empty, empty, nullptr, ONIG_OPTION_NONE);
            if (match >= 0) {
                throw_java(env, "java/lang/IllegalArgumentException", "matcher must not accept empty text");
                return 0;
            }
            if (match != ONIG_MISMATCH) {
                throw_onig(env, match);
                return 0;
            }
        }
        return onig_number_of_captures(pattern->regex);
    } catch (const std::bad_alloc&) {
        throw_java(env, "java/lang/OutOfMemoryError", "Cannot validate TextMate expression");
        return 0;
    }
}

extern "C" JNIEXPORT jintArray JNICALL
Java_org_eclipse_tm4e_core_internal_oniguruma_NativeOniguruma_search(
        JNIEnv* env, jobject, jlong address, jbyteArray input, jlong line_id, jint start) {
    try {
        auto* scanner = from_handle(address);
        // 同一分词线程上的不同扫描器共享本行的字节副本。
        thread_local Subject subject;
        if (!subject.load(env, input, line_id)) return nullptr;
        const auto* begin = subject.bytes.data();
        const auto* end = begin + subject.bytes.size() - 1;
        if (start < 0 || start > end - begin) {
            throw_java(env, "java/lang/IndexOutOfBoundsException", "TextMate search offset");
            return nullptr;
        }
        const OnigRegion* best = nullptr;
        int best_index = 0;
        for (size_t index = 0; index < scanner->patterns.size(); ++index) {
            auto& pattern = *scanner->patterns[index];
            const int status = pattern.search(begin, end, line_id, start);
            if (status == ONIG_MISMATCH) continue;
            if (status < 0) {
                throw_onig(env, status);
                return nullptr;
            }
            const auto& region = pattern.region;
            if (best == nullptr || region.beg[0] < best->beg[0]) {
                best = &region;
                best_index = static_cast<int>(index);
            }
            if (region.beg[0] == start) break;
        }
        if (best == nullptr) return nullptr;
        // 首项是规则序号，其后按捕获组顺序写入 UTF-8 起止字节。
        auto& captures = scanner->captures;
        captures.resize(1 + static_cast<size_t>(best->num_regs) * 2);
        captures[0] = best_index;
        for (int index = 0; index < best->num_regs; ++index) {
            captures[1 + index * 2] = best->beg[index];
            captures[2 + index * 2] = best->end[index];
        }
        auto result = env->NewIntArray(static_cast<jsize>(captures.size()));
        if (result != nullptr) env->SetIntArrayRegion(result, 0, static_cast<jsize>(captures.size()), captures.data());
        return result;
    } catch (const std::bad_alloc&) {
        throw_java(env, "java/lang/OutOfMemoryError", "Cannot search TextMate expressions");
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_org_eclipse_tm4e_core_internal_oniguruma_NativeOniguruma_destroy(JNIEnv*, jclass, jlong address) {
    delete from_handle(address);
}
