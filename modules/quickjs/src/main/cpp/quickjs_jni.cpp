#include <jni.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <limits>
#include <malloc.h>
#include <memory>
#include <mutex>
#include <new>
#include <optional>
#include <stdexcept>
#include <string>
#include <string_view>
#include <vector>

#include "operit_quickjs.h"

extern "C" {
#include "cutils.h"
}

namespace {

struct StreamedJsonSink {
    jobject writer;
    std::string& json;
};

// 原生缓冲只由当前线程上的 JNI 调用拥有，不把地址交给 Java。
thread_local StreamedJsonSink* active_json_sink = nullptr;

std::string EscapeJson(const std::string& input) {
    std::string output;
    output.reserve(input.size() + 16);
    for (char ch : input) {
        switch (ch) {
            case '"':
                output += "\\\"";
                break;
            case '\\':
                output += "\\\\";
                break;
            case '\b':
                output += "\\b";
                break;
            case '\f':
                output += "\\f";
                break;
            case '\n':
                output += "\\n";
                break;
            case '\r':
                output += "\\r";
                break;
            case '\t':
                output += "\\t";
                break;
            default:
                if (static_cast<unsigned char>(ch) < 0x20U) {
                    char buf[7];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", ch & 0xff);
                    output += buf;
                } else {
                    output += ch;
                }
                break;
        }
    }
    return output;
}

std::string QuoteJson(const std::string& input) {
    return "\"" + EscapeJson(input) + "\"";
}

std::string PreviewText(std::string_view input, size_t max_bytes = 240) {
    const bool truncated = input.size() > max_bytes;
    const bool append_ellipsis = truncated && max_bytes > 3;
    size_t end = truncated ? max_bytes - (append_ellipsis ? 3 : 0) : input.size();
    if (truncated) {
        // 截断预算以字节计，略过末尾无法完整保留的字符。
        while (end > 0 && (static_cast<uint8_t>(input[end]) & 0xc0) == 0x80) {
            --end;
        }
    }
    std::string preview(input.substr(0, end));
    for (char& ch : preview) {
        if (ch == '\r' || ch == '\n' || ch == '\t') {
            ch = ' ';
        }
    }
    if (append_ellipsis) {
        preview += "...";
    }
    return preview;
}

std::string BuildJsonStringArray(const std::vector<std::string>& values) {
    std::string json = "[";
    for (size_t index = 0; index < values.size(); index += 1) {
        if (index > 0) {
            json += ",";
        }
        json += QuoteJson(values[index]);
    }
    json += "]";
    return json;
}

std::string BuildEvalEnvelope(
    bool success,
    const std::optional<std::string>& value_json,
    const std::optional<std::string>& error_message,
    const std::optional<std::string>& error_stack,
    const std::optional<std::string>& error_details_json = std::nullopt
) {
    std::string json = "{";
    json += "\"success\":";
    json += success ? "true" : "false";
    json += ",\"valueJson\":";
    json += value_json.has_value() ? QuoteJson(*value_json) : "null";
    json += ",\"errorMessage\":";
    json += error_message.has_value() ? QuoteJson(*error_message) : "null";
    json += ",\"errorStack\":";
    json += error_stack.has_value() ? QuoteJson(*error_stack) : "null";
    json += ",\"errorDetailsJson\":";
    json += error_details_json.has_value() ? QuoteJson(*error_details_json) : "null";
    json += "}";
    return json;
}

std::string JsValueToString(JSContext* context, JSValueConst value) {
    size_t length;
    const char* chars = JS_ToCStringLen(context, &length, value);
    if (chars == nullptr) {
        return "";
    }
    std::string result(chars, length);
    JS_FreeCString(context, chars);
    return result;
}

std::optional<std::string> GetExceptionPropertyString(
    JSContext* context,
    JSValueConst exception,
    const char* property_name
) {
    JSValue property = JS_GetPropertyStr(context, exception, property_name);
    if (JS_IsException(property)) {
        JSValue nested_exception = JS_GetException(context);
        std::string nested_message = JsValueToString(context, nested_exception);
        JS_FreeValue(context, nested_exception);
        JS_FreeValue(context, property);
        return std::string("<failed to read ") + property_name + ": " + nested_message + ">";
    }
    if (JS_IsUndefined(property) || JS_IsNull(property)) {
        JS_FreeValue(context, property);
        return std::nullopt;
    }
    std::string result = JsValueToString(context, property);
    JS_FreeValue(context, property);
    if (result.empty()) {
        return std::nullopt;
    }
    return result;
}

std::optional<std::string> Utf8FromJavaString(JNIEnv* env, jstring value) {
    const jsize length = env->GetStringLength(value);
    auto release = [env, value](const jchar* chars) { env->ReleaseStringChars(value, chars); };
    const std::unique_ptr<const jchar, decltype(release)> chars(env->GetStringChars(value, nullptr), release);
    if (!chars) {
        return std::nullopt;
    }

    std::string result;
    result.reserve(length);
    const jchar* units = chars.get();
    for (jsize index = 0; index < length; ++index) {
        uint32_t code = units[index];
        if (code < 0x80) {
            result.push_back(static_cast<char>(code));
            continue;
        }
        // 与 QuickJS 一样合并有效代理对，保留未配对的 UTF-16 码元。
        if (is_hi_surrogate(code) && index + 1 < length && is_lo_surrogate(units[index + 1])) {
            code = from_surrogate(code, units[++index]);
        }
        uint8_t encoded[UTF8_CHAR_LEN_MAX];
        const int width = unicode_to_utf8(encoded, code);
        result.append(reinterpret_cast<const char*>(encoded), width);
    }
    return result;
}

void ThrowJavaException(JNIEnv* env, const char* type, const char* message) {
    if (jclass error = env->FindClass(type)) {
        env->ThrowNew(error, message);
        env->DeleteLocalRef(error);
    }
}

jstring JavaStringFromUtf8(JNIEnv* env, std::string_view input) {
    // QuickJS 的字节串按长度解码，JNI 直接接收 UTF-16 码元。
    std::vector<jchar> units;
    units.reserve(input.size());
    const auto* cursor = reinterpret_cast<const uint8_t*>(input.data());
    const auto* end = cursor + input.size();
    while (cursor < end) {
        if (*cursor < 0x80) {
            units.push_back(*cursor++);
            continue;
        }
        const uint8_t* next;
        const int available = static_cast<int>(std::min<ptrdiff_t>(end - cursor, UTF8_CHAR_LEN_MAX));
        const int code = unicode_from_utf8(cursor, available, &next);
        if (code < 0 || code > 0x10ffff) {
            ThrowJavaException(env, "java/lang/IllegalArgumentException", "Invalid QuickJS UTF-8 string");
            return nullptr;
        }
        cursor = next;
        if (code < 0x10000) {
            units.push_back(static_cast<jchar>(code));
        } else {
            units.push_back(static_cast<jchar>(get_hi_surrogate(code)));
            units.push_back(static_cast<jchar>(get_lo_surrogate(code)));
        }
    }
    if (units.size() > static_cast<size_t>(std::numeric_limits<jsize>::max())) {
        ThrowJavaException(env, "java/lang/OutOfMemoryError", "QuickJS string exceeds Java string length limit");
        return nullptr;
    }
    const jchar empty = 0;
    return env->NewString(units.empty() ? &empty : units.data(), static_cast<jsize>(units.size()));
}

std::string DescribeJavaThrowable(JNIEnv* env, jthrowable throwable) {
    if (env == nullptr || throwable == nullptr) {
        return "Java host call failed";
    }

    jclass throwable_class = env->FindClass("java/lang/Throwable");
    if (throwable_class == nullptr) {
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
        }
        env->DeleteLocalRef(throwable);
        return "Java host call failed";
    }

    jmethodID to_string_method = env->GetMethodID(
        throwable_class,
        "toString",
        "()Ljava/lang/String;"
    );
    jmethodID get_cause_method = env->GetMethodID(
        throwable_class,
        "getCause",
        "()Ljava/lang/Throwable;"
    );
    if (to_string_method == nullptr || get_cause_method == nullptr) {
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
        }
        env->DeleteLocalRef(throwable_class);
        env->DeleteLocalRef(throwable);
        return "Java host call failed";
    }

    std::vector<std::string> parts;
    jthrowable current = throwable;
    while (current != nullptr && parts.size() < 6) {
        jstring text_value = static_cast<jstring>(env->CallObjectMethod(current, to_string_method));
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            if (text_value != nullptr) {
                env->DeleteLocalRef(text_value);
            }
            env->DeleteLocalRef(current);
            current = nullptr;
            break;
        }

        if (text_value != nullptr) {
            const auto part = Utf8FromJavaString(env, text_value);
            env->DeleteLocalRef(text_value);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
            }
            if (part.has_value() && !part->empty()) {
                parts.push_back(*part);
            }
        }

        jthrowable next = static_cast<jthrowable>(env->CallObjectMethod(current, get_cause_method));
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            if (next != nullptr) {
                env->DeleteLocalRef(next);
            }
            env->DeleteLocalRef(current);
            current = nullptr;
            break;
        }
        if (next != nullptr && env->IsSameObject(current, next)) {
            env->DeleteLocalRef(next);
            next = nullptr;
        }
        env->DeleteLocalRef(current);
        current = next;
    }
    if (current != nullptr) {
        env->DeleteLocalRef(current);
    }

    env->DeleteLocalRef(throwable_class);
    if (parts.empty()) {
        return "Java host call failed";
    }

    std::string message = parts.front();
    for (size_t index = 1; index < parts.size(); index += 1) {
        message += " | caused by: " + parts[index];
    }
    return message;
}

std::optional<std::string> TakeJavaExceptionMessage(JNIEnv* env) {
    if (env == nullptr || !env->ExceptionCheck()) {
        return std::nullopt;
    }
    jthrowable throwable = env->ExceptionOccurred();
    env->ExceptionClear();
    return DescribeJavaThrowable(env, throwable);
}

struct HostCallResult {
    std::optional<std::string> value;
    std::optional<std::string> error;
};

class QuickJsVm {
public:
    QuickJsVm(JavaVM* java_vm, JNIEnv* env, jobject host_bridge)
        : java_vm_(java_vm), interrupted_(false) {
        runtime_ = JS_NewRuntime2(&kMallocFunctions, this);
        if (runtime_ == nullptr) {
            throw std::runtime_error("JS_NewRuntime failed");
        }

        context_ = JS_NewContext(runtime_);
        if (context_ == nullptr) {
            JS_FreeRuntime(runtime_);
            runtime_ = nullptr;
            throw std::runtime_error("JS_NewContext failed");
        }

        host_bridge_ = env->NewGlobalRef(host_bridge);
        if (host_bridge_ == nullptr) {
            JS_FreeContext(context_);
            JS_FreeRuntime(runtime_);
            context_ = nullptr;
            runtime_ = nullptr;
            throw std::runtime_error("NewGlobalRef(host_bridge) failed");
        }

        jclass host_bridge_class = env->GetObjectClass(host_bridge);
        on_call_method_ = env->GetMethodID(
            host_bridge_class,
            "onCall",
            "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"
        );
        env->DeleteLocalRef(host_bridge_class);
        if (on_call_method_ == nullptr) {
            env->DeleteGlobalRef(host_bridge_);
            host_bridge_ = nullptr;
            JS_FreeContext(context_);
            JS_FreeRuntime(runtime_);
            context_ = nullptr;
            runtime_ = nullptr;
            throw std::runtime_error("HostBridge.onCall(String, String) not found");
        }

        JS_SetRuntimeOpaque(runtime_, this);
        JS_SetInterruptHandler(runtime_, &QuickJsVm::HandleInterrupt, this);
        InstallNativeInterface();
    }

    ~QuickJsVm() {
        if (context_ != nullptr) {
            JS_FreeContext(context_);
            context_ = nullptr;
        }
        if (runtime_ != nullptr) {
            JS_FreeRuntime(runtime_);
            runtime_ = nullptr;
        }
        JNIEnv* env = nullptr;
        if (host_bridge_ != nullptr && java_vm_->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_OK) {
            env->DeleteGlobalRef(host_bridge_);
            host_bridge_ = nullptr;
        }
    }

    std::string Eval(const std::string& script, const std::string& file_name, bool compile_only = false) {
        std::lock_guard<std::mutex> guard(lock_);
        BeginExecutionTrace(file_name, script.size(), script);

        JSValue result = JS_Eval(
            context_,
            script.c_str(),
            script.size(),
            file_name.c_str(),
            JS_EVAL_TYPE_GLOBAL | (compile_only ? JS_EVAL_FLAG_COMPILE_ONLY : 0)
        );
        if (JS_IsException(result)) {
            return TakeExceptionEnvelope();
        }

        // 编译产物只检查语法并立即释放，不能执行模块、序列化函数或启动异步作业。
        if (compile_only) {
            JS_FreeValue(context_, result);
            return BuildEvalEnvelope(true, std::nullopt, std::nullopt, std::nullopt);
        }
        std::string value_json = SerializeValue(result);
        JS_FreeValue(context_, result);
        return BuildEvalEnvelope(true, value_json, std::nullopt, std::nullopt);
    }

    std::string CallFunction(
        const std::string& function_name,
        std::string_view args_json,
        const std::string& call_site,
        bool preview_arguments
    ) {
        std::lock_guard<std::mutex> guard(lock_);
        const std::string_view normalized_args_json = args_json.empty() ? "[]" : args_json;
        // 只拼接诊断所需的前缀，不能为几 MiB 的回调参数再复制整段文本。
        std::string call_preview = std::string("call ") + function_name + "(";
        if (preview_arguments) {
            call_preview.append(normalized_args_json.substr(0, 240));
        } else {
            call_preview += "<JSON arguments>";
        }
        call_preview += ')';
        BeginExecutionTrace(call_site, normalized_args_json.size(), call_preview);

        // 使用字节长度查找完整的函数名，避免把内嵌空字符当作结尾。
        const JSAtom function_atom = JS_NewAtomLen(context_, function_name.data(), function_name.size());
        if (function_atom == JS_ATOM_NULL) {
            return TakeExceptionEnvelope();
        }
        JSValue global = JS_GetGlobalObject(context_);
        JSValue function = JS_GetProperty(context_, global, function_atom);
        JS_FreeAtom(context_, function_atom);
        if (JS_IsException(function)) {
            JS_FreeValue(context_, global);
            return TakeExceptionEnvelope();
        }

        if (!JS_IsFunction(context_, function)) {
            JS_FreeValue(context_, function);
            JS_FreeValue(context_, global);
            return BuildEvalEnvelope(
                false,
                std::nullopt,
                std::string("Global function not found or not callable: ") + function_name,
                std::nullopt
            );
        }

        JSValue parsed_args = JS_ParseJSON(
            context_,
            normalized_args_json.data(),
            normalized_args_json.size(),
            call_site.c_str()
        );
        if (JS_IsException(parsed_args)) {
            JS_FreeValue(context_, function);
            JS_FreeValue(context_, global);
            return TakeExceptionEnvelope();
        }

        const int is_array = JS_IsArray(context_, parsed_args);
        if (is_array <= 0) {
            JS_FreeValue(context_, parsed_args);
            JS_FreeValue(context_, function);
            JS_FreeValue(context_, global);
            return BuildEvalEnvelope(
                false,
                std::nullopt,
                "QuickJS function args must be a JSON array",
                std::nullopt
            );
        }

        JSValue length_value = JS_GetPropertyStr(context_, parsed_args, "length");
        if (JS_IsException(length_value)) {
            JS_FreeValue(context_, parsed_args);
            JS_FreeValue(context_, function);
            JS_FreeValue(context_, global);
            return TakeExceptionEnvelope();
        }

        uint32_t argc = 0;
        if (JS_ToUint32(context_, &argc, length_value) != 0) {
            JS_FreeValue(context_, length_value);
            JS_FreeValue(context_, parsed_args);
            JS_FreeValue(context_, function);
            JS_FreeValue(context_, global);
            return TakeExceptionEnvelope();
        }
        JS_FreeValue(context_, length_value);

        std::vector<JSValue> argv;
        argv.reserve(argc);
        for (uint32_t index = 0; index < argc; index += 1) {
            JSValue arg = JS_GetPropertyUint32(context_, parsed_args, index);
            if (JS_IsException(arg)) {
                for (JSValue& value : argv) {
                    JS_FreeValue(context_, value);
                }
                JS_FreeValue(context_, parsed_args);
                JS_FreeValue(context_, function);
                JS_FreeValue(context_, global);
                return TakeExceptionEnvelope();
            }
            argv.push_back(arg);
        }

        JSValue result = JS_Call(
            context_,
            function,
            global,
            argc,
            argc > 0 ? argv.data() : nullptr
        );

        for (JSValue& value : argv) {
            JS_FreeValue(context_, value);
        }
        JS_FreeValue(context_, parsed_args);
        JS_FreeValue(context_, function);
        JS_FreeValue(context_, global);

        if (JS_IsException(result)) {
            return TakeExceptionEnvelope();
        }

        std::string value_json = SerializeValue(result);
        JS_FreeValue(context_, result);
        return BuildEvalEnvelope(true, value_json, std::nullopt, std::nullopt);
    }

    int ExecutePendingJobs(int max_jobs) {
        std::lock_guard<std::mutex> guard(lock_);
        int executed = 0;
        while (executed < max_jobs) {
            JSContext* current_context = nullptr;
            int status = JS_ExecutePendingJob(runtime_, &current_context);
            if (status <= 0) {
                break;
            }
            executed += 1;
        }
        return executed;
    }

    // 资源约束按实例设置，未设置的现有执行器保持原有行为。
    void SetLimits(int64_t memory_bytes, int64_t timeout_ms) {
        std::lock_guard<std::mutex> guard(lock_);
        memory_limit_bytes_.store(memory_bytes);
        execution_timeout_ms_.store(timeout_ms);
        JS_SetMemoryLimit(runtime_, static_cast<size_t>(memory_bytes));
        JS_SetMaxStackSize(runtime_, 256 * 1024);
    }

    void Interrupt() {
        interrupted_.store(true);
    }

    std::string GetMemoryUsageJson() {
        std::lock_guard<std::mutex> guard(lock_);
        JSMemoryUsage usage{};
        JS_ComputeMemoryUsage(runtime_, &usage);
        std::string result = "{";
        result += "\"mallocSizeBytes\":" + std::to_string(usage.malloc_size);
        result += ",\"memoryUsedBytes\":" + std::to_string(usage.memory_used_size);
        result += ",\"peakMallocSizeBytes\":" +
            std::to_string(peak_native_allocation_bytes_.load());
        result += "}";
        return result;
    }

    void ResetMemoryPeak() {
        std::lock_guard<std::mutex> guard(lock_);
        peak_native_allocation_bytes_.store(current_native_allocation_bytes_.load());
    }

private:
    static void* JsMalloc(JSMallocState* state, size_t size) {
        auto* owner = static_cast<QuickJsVm*>(state->opaque);
        if (!owner->CanAllocate(size, 0)) return nullptr;
        void* pointer = std::malloc(size);
        if (pointer != nullptr) {
            auto* vm = static_cast<QuickJsVm*>(state->opaque);
            vm->RecordAllocation(MallocUsableSize(pointer));
        }
        return pointer;
    }

    static void JsFree(JSMallocState* state, void* pointer) {
        if (pointer != nullptr) {
            auto* vm = static_cast<QuickJsVm*>(state->opaque);
            vm->RecordFree(MallocUsableSize(pointer));
        }
        std::free(pointer);
    }

    static void* JsRealloc(JSMallocState* state, void* pointer, size_t size) {
        const size_t old_size = pointer == nullptr ? 0U : MallocUsableSize(pointer);
        if (size == 0U) {
            if (pointer != nullptr) {
                auto* vm = static_cast<QuickJsVm*>(state->opaque);
                vm->RecordFree(old_size);
            }
            std::free(pointer);
            return nullptr;
        }

        auto* owner = static_cast<QuickJsVm*>(state->opaque);
        if (!owner->CanAllocate(size, old_size)) return nullptr;
        void* new_pointer = std::realloc(pointer, size);
        if (new_pointer != nullptr) {
            auto* vm = static_cast<QuickJsVm*>(state->opaque);
            const size_t new_size = MallocUsableSize(new_pointer);
            vm->RecordReallocation(old_size, new_size);
        }
        return new_pointer;
    }

    static size_t MallocUsableSize(const void* pointer) {
        return pointer == nullptr ? 0U : malloc_usable_size(pointer);
    }

    bool CanAllocate(size_t requested, size_t released) const {
        const int64_t limit = memory_limit_bytes_.load();
        if (limit <= 0) return true;
        const int64_t current = current_native_allocation_bytes_.load();
        // 预留分配器对齐开销；自定义分配器必须自行执行实例内存上限。
        const int64_t available = limit - current + static_cast<int64_t>(released) - 64;
        return available >= 0 && requested <= static_cast<size_t>(available);
    }

    void RecordAllocation(size_t size) {
        const int64_t current = current_native_allocation_bytes_.fetch_add(
            static_cast<int64_t>(size)
        ) + static_cast<int64_t>(size);
        UpdatePeak(current);
    }

    void RecordFree(size_t size) {
        current_native_allocation_bytes_.fetch_sub(static_cast<int64_t>(size));
    }

    void RecordReallocation(size_t old_size, size_t new_size) {
        const int64_t delta = static_cast<int64_t>(new_size) - static_cast<int64_t>(old_size);
        const int64_t current = current_native_allocation_bytes_.fetch_add(delta) + delta;
        UpdatePeak(current);
    }

    void UpdatePeak(int64_t current) {
        int64_t peak = peak_native_allocation_bytes_.load();
        while (current > peak &&
               !peak_native_allocation_bytes_.compare_exchange_weak(peak, current)) {
        }
    }

    static const JSMallocFunctions kMallocFunctions;

    void BeginExecutionTrace(
        const std::string& file_name,
        size_t script_length,
        const std::string& script_preview
    ) {
        interrupted_.store(false);
        const int64_t timeout = execution_timeout_ms_.load();
        execution_deadline_ = timeout > 0
            ? std::chrono::steady_clock::now() + std::chrono::milliseconds(timeout)
            : std::chrono::steady_clock::time_point::max();
        current_file_name_ = file_name;
        current_script_length_ = script_length;
        current_script_preview_ = PreviewText(script_preview);
        recent_host_calls_.clear();
        host_call_counter_ = 0;
        active_host_call_depth_ = 0;
    }

    static int HandleInterrupt(JSRuntime* runtime, void* opaque) {
        auto* vm = static_cast<QuickJsVm*>(opaque);
        if (vm == nullptr) {
            return 0;
        }
        return vm->interrupted_.load() ||
            (vm->execution_timeout_ms_.load() > 0 &&
             std::chrono::steady_clock::now() >= vm->execution_deadline_) ? 1 : 0;
    }

    static JSValue HostCallEntry(
        JSContext* context,
        JSValueConst this_value,
        int argc,
        JSValueConst* argv
    ) {
        auto* vm = static_cast<QuickJsVm*>(JS_GetRuntimeOpaque(JS_GetRuntime(context)));
        if (vm == nullptr) {
            return JS_ThrowInternalError(context, "QuickJsVm missing");
        }
        return vm->HostCall(context, argc, argv);
    }

    JSValue HostCall(JSContext* context, int argc, JSValueConst* argv) {
        std::string method = argc > 0 ? JsValueToString(context, argv[0]) : "";
        std::optional<std::string> args_json;
        if (argc > 1 && !JS_IsNull(argv[1]) && !JS_IsUndefined(argv[1])) {
            args_json = JsValueToString(context, argv[1]);
        }

        RecordHostCall(method, args_json);
        active_host_call_depth_ += 1;
        HostCallResult result = CallHost(method, args_json);
        if (active_host_call_depth_ > 0) {
            active_host_call_depth_ -= 1;
        }
        if (result.error.has_value()) {
            return JS_ThrowInternalError(
                context,
                "Host call failed for %s: %s",
                method.c_str(),
                result.error->c_str()
            );
        }
        if (!result.value.has_value()) {
            return JS_NULL;
        }
        return JS_NewStringLen(context, result.value->c_str(), result.value->size());
    }

    void RecordHostCall(
        const std::string& method,
        const std::optional<std::string>& args_json
    ) {
        host_call_counter_ += 1;
        std::string entry =
            "#" + std::to_string(host_call_counter_) +
            " depth=" + std::to_string(active_host_call_depth_ + 1) +
            " method=" + PreviewText(method, 80);
        if (args_json.has_value() && !args_json->empty()) {
            entry += " args=" + PreviewText(*args_json, 180);
        }
        recent_host_calls_.push_back(entry);
        static constexpr size_t kMaxHostCalls = 24;
        if (recent_host_calls_.size() > kMaxHostCalls) {
            recent_host_calls_.erase(recent_host_calls_.begin());
        }
    }

    void InstallNativeInterface() {
        JSValue global = JS_GetGlobalObject(context_);
        JSValue native_interface = JS_NewObject(context_);
        JSValue host_call = JS_NewCFunction(context_, &QuickJsVm::HostCallEntry, "__call", 2);
        JS_SetPropertyStr(context_, native_interface, "__call", host_call);
        JS_SetPropertyStr(context_, global, "NativeInterface", native_interface);
        JS_FreeValue(context_, global);
    }

    HostCallResult CallHost(
        const std::string& method,
        const std::optional<std::string>& args_json
    ) {
        HostCallResult result;
        JNIEnv* env = nullptr;
        bool attached = false;
        if (java_vm_->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
            if (java_vm_->AttachCurrentThread(&env, nullptr) != JNI_OK) {
                result.error = "Failed to attach current thread to JVM";
                return result;
            }
            attached = true;
        }

        jstring j_method = JavaStringFromUtf8(env, method);
        jstring j_args = nullptr;
        jobject raw_result = nullptr;

        result.error = TakeJavaExceptionMessage(env);
        if (!result.error.has_value() && j_method == nullptr) {
            result.error = "Failed to create JNI string for host method";
        }

        if (!result.error.has_value() && args_json.has_value()) {
            j_args = JavaStringFromUtf8(env, *args_json);
            result.error = TakeJavaExceptionMessage(env);
            if (!result.error.has_value() && j_args == nullptr) {
                result.error = "Failed to create JNI string for host args";
            }
        }

        if (!result.error.has_value()) {
            raw_result = env->CallObjectMethod(host_bridge_, on_call_method_, j_method, j_args);
            result.error = TakeJavaExceptionMessage(env);
        }

        if (!result.error.has_value() && raw_result != nullptr) {
            result.value = Utf8FromJavaString(env, static_cast<jstring>(raw_result));
            if (!result.value.has_value()) {
                result.error = TakeJavaExceptionMessage(env).value_or("Failed to read JNI host result");
            }
        }

        if (raw_result != nullptr) {
            env->DeleteLocalRef(raw_result);
        }

        if (j_args != nullptr) {
            env->DeleteLocalRef(j_args);
        }
        if (j_method != nullptr) {
            env->DeleteLocalRef(j_method);
        }

        if (attached) {
            java_vm_->DetachCurrentThread();
        }
        return result;
    }

    std::string SerializeValue(JSValueConst value) {
        if (JS_IsUndefined(value)) {
            return "null";
        }

        JSValue json = JS_JSONStringify(context_, value, JS_UNDEFINED, JS_UNDEFINED);
        if (!JS_IsException(json) && !JS_IsUndefined(json)) {
            std::string result = JsValueToString(context_, json);
            JS_FreeValue(context_, json);
            return result;
        }
        if (!JS_IsException(json)) {
            JS_FreeValue(context_, json);
        }

        std::string result = JsValueToString(context_, value);
        return QuoteJson(result);
    }

    std::string TakeExceptionEnvelope() {
        JSValue exception = JS_GetException(context_);
        std::optional<std::string> message_property =
            GetExceptionPropertyString(context_, exception, "message");
        std::string message = message_property.value_or(JsValueToString(context_, exception));
        std::optional<std::string> stack = GetExceptionPropertyString(context_, exception, "stack");
        std::optional<std::string> name = GetExceptionPropertyString(context_, exception, "name");
        std::optional<std::string> file_name =
            GetExceptionPropertyString(context_, exception, "fileName");
        std::optional<std::string> line_number =
            GetExceptionPropertyString(context_, exception, "lineNumber");
        std::optional<std::string> cause =
            GetExceptionPropertyString(context_, exception, "cause");
        std::string exception_dump = JsValueToString(context_, exception);
        JS_FreeValue(context_, exception);

        if (name.has_value() && !name->empty()) {
            if (message.empty()) {
                message = *name;
            } else if (message.rfind(*name + ":", 0) != 0) {
                message = *name + ": " + message;
            }
        }
        std::string details_json = "{";
        details_json += "\"evalFileName\":";
        details_json += QuoteJson(current_file_name_);
        details_json += ",\"scriptLength\":";
        details_json += std::to_string(current_script_length_);
        details_json += ",\"scriptPreview\":";
        details_json += QuoteJson(current_script_preview_);
        details_json += ",\"exceptionName\":";
        details_json += name.has_value() ? QuoteJson(*name) : "null";
        details_json += ",\"exceptionMessage\":";
        details_json += QuoteJson(message);
        details_json += ",\"exceptionStack\":";
        details_json += stack.has_value() ? QuoteJson(*stack) : "null";
        details_json += ",\"exceptionFileName\":";
        details_json += file_name.has_value() ? QuoteJson(*file_name) : "null";
        details_json += ",\"exceptionLineNumber\":";
        details_json += line_number.has_value() ? QuoteJson(*line_number) : "null";
        details_json += ",\"exceptionCause\":";
        details_json += cause.has_value() ? QuoteJson(*cause) : "null";
        details_json += ",\"exceptionDump\":";
        details_json += QuoteJson(exception_dump);
        details_json += ",\"recentHostCalls\":";
        details_json += BuildJsonStringArray(recent_host_calls_);
        details_json += ",\"activeHostCallDepth\":";
        details_json += std::to_string(active_host_call_depth_);
        details_json += "}";
        return BuildEvalEnvelope(false, std::nullopt, message, stack, details_json);
    }

    JavaVM* java_vm_ = nullptr;
    JSRuntime* runtime_ = nullptr;
    JSContext* context_ = nullptr;
    jobject host_bridge_ = nullptr;
    jmethodID on_call_method_ = nullptr;
    std::mutex lock_;
    std::atomic_bool interrupted_;
    std::atomic<int64_t> memory_limit_bytes_{0};
    std::atomic<int64_t> execution_timeout_ms_{0};
    std::chrono::steady_clock::time_point execution_deadline_{};
    std::atomic<int64_t> current_native_allocation_bytes_{0};
    std::atomic<int64_t> peak_native_allocation_bytes_{0};
    std::string current_file_name_;
    size_t current_script_length_ = 0;
    std::string current_script_preview_;
    std::vector<std::string> recent_host_calls_;
    size_t host_call_counter_ = 0;
    size_t active_host_call_depth_ = 0;
};

const JSMallocFunctions QuickJsVm::kMallocFunctions = {
    &QuickJsVm::JsMalloc,
    &QuickJsVm::JsFree,
    &QuickJsVm::JsRealloc,
    &QuickJsVm::MallocUsableSize,
};

QuickJsVm* FromHandle(jlong handle) {
    return reinterpret_cast<QuickJsVm*>(handle);
}

jstring EvalJavaScript(JNIEnv* env, jlong handle, jstring script, jstring file_name, bool compile_only) {
    auto* vm = FromHandle(handle);
    if (vm == nullptr || script == nullptr || file_name == nullptr) {
        const char* message = compile_only ? "Invalid nativeCompile arguments" : "Invalid nativeEvaluate arguments";
        return JavaStringFromUtf8(env, BuildEvalEnvelope(false, std::nullopt, std::string(message), std::nullopt));
    }
    const auto source = Utf8FromJavaString(env, script);
    if (!source.has_value()) {
        return nullptr;
    }
    const auto filename = Utf8FromJavaString(env, file_name);
    if (!filename.has_value()) {
        return nullptr;
    }
    return JavaStringFromUtf8(env, vm->Eval(*source, *filename, compile_only));
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeCreate(
    JNIEnv* env,
    jclass,
    jobject host_bridge
) {
    if (host_bridge == nullptr) {
        return 0;
    }

    JavaVM* java_vm = nullptr;
    if (env->GetJavaVM(&java_vm) != JNI_OK) {
        return 0;
    }

    try {
        auto* vm = new QuickJsVm(java_vm, env, host_bridge);
        return reinterpret_cast<jlong>(vm);
    } catch (...) {
        return 0;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeDestroy(
    JNIEnv*,
    jclass,
    jlong handle
) {
    delete FromHandle(handle);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeEvaluate(
    JNIEnv* env,
    jclass,
    jlong handle,
    jstring script,
    jstring file_name
) {
    return EvalJavaScript(env, handle, script, file_name, false);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeCompile(
    JNIEnv* env,
    jclass,
    jlong handle,
    jstring script,
    jstring file_name
) {
    return EvalJavaScript(env, handle, script, file_name, true);
}

extern "C" JNIEXPORT void JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeAppendJsonArguments(
    JNIEnv* env,
    jclass,
    jobject writer,
    jbyteArray chunk,
    jint count
) {
    auto* sink = active_json_sink;
    if (sink == nullptr || !env->IsSameObject(sink->writer, writer)) {
        jclass inactive = env->FindClass("java/lang/IllegalStateException");
        if (inactive != nullptr) env->ThrowNew(inactive, "QuickJS JSON sink is not active");
        return;
    }
    if (chunk == nullptr || count < 0 || count > env->GetArrayLength(chunk)) {
        jclass invalid = env->FindClass("java/lang/IllegalArgumentException");
        if (invalid != nullptr) env->ThrowNew(invalid, "Invalid QuickJS JSON chunk");
        return;
    }
    if (count == 0) return;
    auto& json = sink->json;
    const size_t start = json.size();
    const size_t length = static_cast<size_t>(count);
    try {
        if (length > json.max_size() - start) throw std::bad_alloc();
        json.resize(start + length);
    } catch (const std::bad_alloc&) {
        jclass oom = env->FindClass("java/lang/OutOfMemoryError");
        if (oom != nullptr) env->ThrowNew(oom, "Cannot grow native QuickJS JSON arguments");
        return;
    }
    env->GetByteArrayRegion(chunk, 0, count, reinterpret_cast<jbyte*>(json.data() + start));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeCallFunction(
    JNIEnv* env,
    jclass,
    jlong handle,
    jstring function_name,
    jstring args_json,
    jobject streamed_args,
    jstring call_site
) {
    auto* vm = FromHandle(handle);
    if (vm == nullptr || function_name == nullptr || call_site == nullptr ||
        (args_json == nullptr) == (streamed_args == nullptr)) {
        const auto error = BuildEvalEnvelope(false, std::nullopt, std::string("Invalid nativeCallFunction arguments"), std::nullopt);
        return JavaStringFromUtf8(env, error);
    }
    const auto name = Utf8FromJavaString(env, function_name);
    if (!name.has_value()) return nullptr;
    const auto site = Utf8FromJavaString(env, call_site);
    if (!site.has_value()) return nullptr;

    std::string json;
    if (streamed_args != nullptr) {
        jclass writer_class = env->GetObjectClass(streamed_args);
        if (writer_class == nullptr) return nullptr;
        jmethodID write_to = env->GetMethodID(writer_class, "writeToNative", "()V");
        env->DeleteLocalRef(writer_class);
        if (write_to == nullptr) return nullptr;
        // 写入器同步填充本次调用拥有的缓冲；Java 抛错时直接结束，不解析部分结果。
        StreamedJsonSink sink{streamed_args, json};
        auto* previous = active_json_sink;
        active_json_sink = &sink;
        env->CallVoidMethod(streamed_args, write_to);
        active_json_sink = previous;
        if (env->ExceptionCheck()) return nullptr;
    } else {
        auto args = Utf8FromJavaString(env, args_json);
        if (!args.has_value()) return nullptr;
        json = std::move(*args);
    }
    // 保留普通调用的 Unicode 诊断，不为分块回传再复制整份参数。
    return JavaStringFromUtf8(env, vm->CallFunction(*name, json, *site, streamed_args == nullptr));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeExecutePendingJobs(
    JNIEnv*,
    jclass,
    jlong handle,
    jint max_jobs
) {
    auto* vm = FromHandle(handle);
    if (vm == nullptr || max_jobs <= 0) {
        return 0;
    }
    return vm->ExecutePendingJobs(max_jobs);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeGetMemoryUsage(
    JNIEnv* env,
    jclass,
    jlong handle
) {
    auto* vm = FromHandle(handle);
    const std::string result = vm == nullptr ? "{}" : vm->GetMemoryUsageJson();
    return JavaStringFromUtf8(env, result);
}

extern "C" JNIEXPORT void JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeResetMemoryPeak(
    JNIEnv*,
    jclass,
    jlong handle
) {
    auto* vm = FromHandle(handle);
    if (vm != nullptr) {
        vm->ResetMemoryPeak();
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeInterrupt(
    JNIEnv*,
    jclass,
    jlong handle
) {
    auto* vm = FromHandle(handle);
    if (vm != nullptr) {
        vm->Interrupt();
    }
}


extern "C" JNIEXPORT void JNICALL
Java_com_ai_assistance_operit_core_tools_javascript_QuickJsNativeBridge_nativeSetLimits(
    JNIEnv* env,
    jclass,
    jlong handle,
    jlong memory_bytes,
    jlong timeout_ms
) {
    auto* vm = FromHandle(handle);
    if (vm == nullptr || memory_bytes <= 0 || timeout_ms <= 0 || timeout_ms > 60000) {
        jclass error = env->FindClass("java/lang/IllegalArgumentException");
        env->ThrowNew(error, "Invalid QuickJS execution limits");
        env->DeleteLocalRef(error);
        return;
    }
    vm->SetLimits(memory_bytes, timeout_ms);
}
