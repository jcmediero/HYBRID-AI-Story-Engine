#include <jni.h>
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstdlib>
#include <chrono>
#include <memory>
#include <limits>
#include <mutex>
#include <string>
#include <stdexcept>
#include <unordered_map>
#include <vector>
#include "cancellation_epoch.h"

#ifdef HYBRID_WITH_LLAMA_CPP
#include "llama.h"
#include "ggml-backend.h"
#endif

namespace {
std::mutex g_mutex;
hybrid::CancellationEpoch g_cancellation;
#ifdef HYBRID_WITH_LLAMA_CPP
std::string g_kleidiai_runtime_info = "sin comprobar";

bool has_positive_cpu_repack_buffer(const std::string & log) {
    constexpr const char * marker = "CPU_REPACK model buffer size";
    size_t position = 0;
    while ((position = log.find(marker, position)) != std::string::npos) {
        const size_t equals = log.find('=', position + std::char_traits<char>::length(marker));
        if (equals == std::string::npos) return false;
        const char * value_start = log.c_str() + equals + 1;
        char * value_end = nullptr;
        const double size_mib = std::strtod(value_start, &value_end);
        if (value_end != value_start && size_mib > 0.0) return true;
        position = equals + 1;
    }
    return false;
}
std::string summarize_kleidiai_compatibility() {
    const std::string & log = g_kleidiai_runtime_info;
    if (log.empty() || log == "sin comprobar" ||
        log.find("sin mensajes de asignación/KleidiAI") != std::string::npos) {
        return "compatibilidad ARM: sin diagnóstico KleidiAI disponible";
    }

    std::vector<std::string> details;
    if (log.find("no compatible q4_k kernels") != std::string::npos) {
        details.emplace_back("Q4_K sin kernel KleidiAI compatible");
    } else if (log.find("primary q4_k kernel feature") != std::string::npos) {
        const size_t start = log.find("primary q4_k kernel feature");
        const size_t end = log.find('\n', start);
        details.emplace_back(log.substr(start, end == std::string::npos ? std::string::npos : end - start));
    }
    if (has_positive_cpu_repack_buffer(log)) {
        details.emplace_back("CPU_REPACK activo en los pesos del modelo");
    } else if (log.find("CPU_REPACK") != std::string::npos) {
        details.emplace_back("CPU_REPACK anunciado por el backend");
    }
    if (log.find("primary q4 kernel feature I8MM") != std::string::npos) {
        details.emplace_back("Q4_0 dispone de kernel I8MM");
    }
    const size_t selected_backend = log.find("loaded CPU backend from");
    if (selected_backend != std::string::npos) {
        const size_t line_end = log.find('\n', selected_backend);
        details.emplace_back(log.substr(selected_backend, line_end == std::string::npos ? std::string::npos : line_end - selected_backend));
    }
    if (log.find("SME disabled") != std::string::npos) {
        details.emplace_back("SME desactivado");
    } else if (log.find("SME enabled") != std::string::npos) {
        details.emplace_back("SME habilitado");
    }
    if (details.empty()) {
        return "compatibilidad ARM: diagnóstico disponible, sin coincidencias Q4 conocidas";
    }
    std::string summary = "compatibilidad ARM: ";
    for (size_t i = 0; i < details.size(); ++i) {
        if (i > 0) summary += " · ";
        summary += details[i];
    }
    return summary;
}


struct BackendLogCapture {
    ggml_log_callback previous_callback = nullptr;
    void * previous_user_data = nullptr;
    std::string * captured_text = nullptr;
    std::mutex capture_mutex;
};

void hybrid_capture_backend_log(ggml_log_level level, const char * text, void * user_data) {
    auto * capture = static_cast<BackendLogCapture *>(user_data);
    if (capture && capture->captured_text && text) {
        std::lock_guard<std::mutex> capture_lock(capture->capture_mutex);
        if (capture->captured_text->size() < 8192) {
        const std::string line(text);
        // Keep the full loader/placement diagnostics, not just the first
        // CPU_KLEIDIAI fallback. The buffer sizes show how much of the model
        // was packed for KleidiAI versus kept in the ordinary CPU buffer.
        const bool relevant =
            line.find("CPU_KLEIDIAI") != std::string::npos ||
            line.find("kleidiai:") != std::string::npos ||
            line.find("model buffer size") != std::string::npos ||
            line.find("preferred buffer type") != std::string::npos ||
            line.find("loaded CPU backend from") != std::string::npos;
        if (relevant && capture->captured_text->find(line) == std::string::npos) {
            capture->captured_text->append(line);
            if (capture->captured_text->back() != '\n') {
                capture->captured_text->push_back('\n');
            }
        }
        }
    }
    if (capture && capture->previous_callback) {
        capture->previous_callback(level, text, capture->previous_user_data);
    }
}

BackendLogCapture g_backend_log_capture;
std::string g_backend_log_history;

std::string snapshot_backend_log() {
    std::lock_guard<std::mutex> lock(g_backend_log_capture.capture_mutex);
    return g_backend_log_history;
}

bool hybrid_abort_callback(void * user_data) {
    (void) user_data;
    return hybrid::cancellation_abort_callback(&g_cancellation);
}
#endif
std::string g_last_metrics;
std::string g_last_error = "llama.cpp no está incluido. Añade el código upstream revisado en app/src/main/cpp/llama.cpp.";
#ifdef HYBRID_WITH_LLAMA_CPP
struct ModelSession {
    std::string model_path;
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_sampler * sampler = nullptr;
    uint32_t context_tokens = 0;
    int generation_threads = 1;
    int batch_threads = 1;
    long long warmup_ms = -1;
    bool warmup_completed = false;
    // Prompt tokens from the last completed turn. The KV cache may also contain
    // generated tokens; those are discarded from the first changed position.
    std::vector<llama_token> cached_prompt_tokens;
    bool cache_valid = false;
    ~ModelSession() {
        if (sampler) llama_sampler_free(sampler);
        if (context) llama_free(context);
        if (model) llama_model_free(model);
    }
};
std::unordered_map<jlong, std::unique_ptr<ModelSession>> g_sessions;
jlong g_next_handle = 1;
bool g_backend_initialized = false;
#endif

jstring to_java(JNIEnv * env, const std::string & value) {
    return env->NewStringUTF(value.c_str());
}
#ifdef HYBRID_WITH_LLAMA_CPP
std::string make_metrics(size_t prompt_tokens, size_t reused_tokens, int generated_tokens,
                         long long tokenization_ms, long long prefill_ms,
                         long long request_to_first_token_ms, long long request_to_first_visible_ms,
                         long long generation_ms, long long total_ms,
                         const std::string & finish_reason) {
    const double tokens_per_second = generation_ms > 0
        ? static_cast<double>(generated_tokens) * 1000.0 / static_cast<double>(generation_ms)
        : 0.0;
    return "Prompt " + std::to_string(prompt_tokens) + " tokens · reutilizados " +
        std::to_string(reused_tokens) + " · tokenización " + std::to_string(tokenization_ms) +
        " ms · prefill " + std::to_string(prefill_ms) +
        " ms · enviar→primer token " + std::to_string(request_to_first_token_ms) +
        " ms · enviar→primer texto " + std::to_string(request_to_first_visible_ms) +
        " ms · salida " + std::to_string(generated_tokens) + " tokens · " +
        std::to_string(tokens_per_second) + " tok/s · total " + std::to_string(total_ms) +
        " ms · fin " + finish_reason;
}
#endif

bool decode_base64(const std::string & encoded, std::string & decoded) {
    decoded.clear();
    uint32_t accumulator = 0;
    int bits = 0;
    for (unsigned char ch : encoded) {
        if (ch == '=') break;
        int value = -1;
        if (ch >= 'A' && ch <= 'Z') value = ch - 'A';
        else if (ch >= 'a' && ch <= 'z') value = ch - 'a' + 26;
        else if (ch >= '0' && ch <= '9') value = ch - '0' + 52;
        else if (ch == '+') value = 62;
        else if (ch == '/') value = 63;
        else return false;
        accumulator = (accumulator << 6) | static_cast<uint32_t>(value);
        bits += 6;
        if (bits >= 8) {
            bits -= 8;
            decoded.push_back(static_cast<char>((accumulator >> bits) & 0xFFu));
            accumulator = bits == 0 ? 0u : accumulator & ((1u << bits) - 1u);
        }
    }
    return bits < 6;
}

bool parse_structured_chat(const std::string & input, std::string & system_prompt,
                           std::vector<std::string> & roles,
                           std::vector<std::string> & contents) {
    const std::string prefix = "HYBRID_CHAT_V1\n";
    if (input.compare(0, prefix.size(), prefix) != 0) return false;
    size_t cursor = prefix.size();
    auto read_line = [&](std::string & line) -> bool {
        if (cursor > input.size()) return false;
        const size_t end = input.find('\n', cursor);
        if (end == std::string::npos) return false;
        line.assign(input, cursor, end - cursor);
        cursor = end + 1;
        return true;
    };
    std::string encoded_system;
    std::string count_line;
    if (!read_line(encoded_system) || !read_line(count_line)) return false;
    if (!decode_base64(encoded_system, system_prompt)) return false;
    size_t count = 0;
    try {
        count = static_cast<size_t>(std::stoul(count_line));
    } catch (...) {
        return false;
    }
    if (count == 0 || count > 32) return false;
    roles.clear();
    contents.clear();
    roles.reserve(count);
    contents.reserve(count);
    for (size_t i = 0; i < count; ++i) {
        std::string role;
        std::string encoded_content;
        std::string content;
        if (!read_line(role) || !read_line(encoded_content) ||
            (role != "user" && role != "assistant") ||
            !decode_base64(encoded_content, content)) {
            return false;
        }
        roles.push_back(std::move(role));
        contents.push_back(std::move(content));
    }
    return !system_prompt.empty() && !contents.empty();
}

std::string from_java(JNIEnv * env, jstring value) {
    if (!value) return {};
    const char * chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

#ifdef HYBRID_WITH_LLAMA_CPP
std::string format_prompt_for_model(ModelSession & s, const std::string & input) {
    std::string system_prompt;
    std::vector<std::string> message_roles;
    std::vector<std::string> message_contents;
    const bool structured_chat = parse_structured_chat(
        input, system_prompt, message_roles, message_contents);
    if (input.rfind("HYBRID_CHAT_V1\n", 0) == 0 && !structured_chat) {
        throw std::runtime_error("El paquete de conversación estructurada está incompleto o corrupto.");
    }
    
    std::string formatted_input = input;
    const char * chat_template = llama_model_chat_template(s.model, nullptr);
    if (chat_template && chat_template[0] != '\0') {
        std::vector<std::string> template_roles;
        std::vector<std::string> template_contents;
        if (structured_chat) {
            template_roles.reserve(message_roles.size() + 1);
            template_contents.reserve(message_contents.size() + 1);
            template_roles.emplace_back("system");
            template_contents.emplace_back(system_prompt);
            for (size_t i = 0; i < message_roles.size(); ++i) {
                template_roles.push_back(message_roles[i]);
                template_contents.push_back(message_contents[i]);
            }
            // Qwen3 defaults to an internal-thinking phase. Request direct
            // narrative output on the final user turn without changing sampling.
            if (template_roles.back() == "user") {
                template_contents.back().append("\n/no_think");
            } else {
                template_roles.emplace_back("user");
                template_contents.emplace_back("/no_think");
            }
        } else {
            template_roles.emplace_back("user");
            template_contents.emplace_back(input + "\n/no_think");
        }
        std::vector<llama_chat_message> chat_messages;
        chat_messages.reserve(template_roles.size());
        for (size_t i = 0; i < template_roles.size(); ++i) {
            chat_messages.push_back({template_roles[i].c_str(), template_contents[i].c_str()});
        }
        size_t buffer_size = std::max<size_t>(input.size() * 2 + 512, 2048);
        std::vector<char> chat_buffer(buffer_size);
        int32_t formatted_size = llama_chat_apply_template(
            chat_template, chat_messages.data(), static_cast<int32_t>(chat_messages.size()),
            true, chat_buffer.data(), static_cast<int32_t>(chat_buffer.size()));
        if (formatted_size > 0) {
            if (static_cast<size_t>(formatted_size) >= chat_buffer.size()) {
                chat_buffer.resize(static_cast<size_t>(formatted_size) + 1);
                formatted_size = llama_chat_apply_template(
                    chat_template, chat_messages.data(), static_cast<int32_t>(chat_messages.size()),
                    true, chat_buffer.data(), static_cast<int32_t>(chat_buffer.size()));
            }
            if (formatted_size > 0) {
                formatted_input.assign(chat_buffer.data(), static_cast<size_t>(formatted_size));
            }
        }
    } else if (structured_chat) {
        formatted_input = "SYSTEM: " + system_prompt + "\n";
        for (size_t i = 0; i < message_roles.size(); ++i) {
            formatted_input += message_roles[i] + ": " + message_contents[i] + "\n";
        }
    }
    if (structured_chat && chat_template && formatted_input == input) {
        throw std::runtime_error("La plantilla de chat GGUF no pudo procesar los mensajes estructurados.");
    }
    return formatted_input;
}

std::vector<llama_token> tokenize_prompt(const llama_vocab * vocab, const std::string & formatted_input) {
    const int cap = std::max(512, static_cast<int>(formatted_input.size()) * 4 + 16);
    std::vector<llama_token> tokens(static_cast<size_t>(cap));
    const int n_prompt = llama_tokenize(vocab, formatted_input.c_str(),
        static_cast<int32_t>(formatted_input.size()), tokens.data(),
        static_cast<int32_t>(tokens.size()), true, true);
    if (n_prompt < 0) throw std::runtime_error("El prompt supera el límite de tokenización.");
    tokens.resize(static_cast<size_t>(n_prompt));
    return tokens;
}
#endif

}

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM * vm, void *) {
    (void) vm;
#ifdef HYBRID_WITH_LLAMA_CPP
    // Install the process-wide callback as soon as Android loads this library.
    // This captures GGML/KleidiAI diagnostics even if backend initialization
    // occurs before NativeBridge.nativeLoadModel is entered.
    llama_log_get(&g_backend_log_capture.previous_callback,
                  &g_backend_log_capture.previous_user_data);
    g_backend_log_capture.captured_text = &g_backend_log_history;
    llama_log_set(hybrid_capture_backend_log, &g_backend_log_capture);
#endif
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeLoadModel(
    JNIEnv * env, jobject, jstring model_path, jint context_size, jint thread_count, jint gpu_layers, jstring backend_directory) {
#ifndef HYBRID_WITH_LLAMA_CPP
    (void)env; (void)model_path; (void)context_size; (void)thread_count; (void)gpu_layers; (void)backend_directory;
    std::lock_guard<std::mutex> lock(g_mutex);
    g_last_error = "llama.cpp no está integrado en este paquete. No se ha cargado ningún modelo.";
    return 0;
#else
    std::lock_guard<std::mutex> lock(g_mutex);
    try {
        const std::string path = from_java(env, model_path);
        if (path.empty()) throw std::runtime_error("Ruta de modelo vacía.");
        auto session = std::make_unique<ModelSession>();
        session->model_path = path;
        auto model_params = llama_model_default_params();
        model_params.n_gpu_layers = std::max(0, static_cast<int>(gpu_layers));
        // Alpha 38: the process-wide logger is installed from JNI_OnLoad,
        // before any model/backend initialization can emit diagnostics.
        if (!g_backend_initialized) {
            const std::string backend_dir = from_java(env, backend_directory);
            if (backend_dir.empty()) {
                throw std::runtime_error("No se pudo obtener la carpeta de bibliotecas nativas para cargar el backend CPU.");
            }
            // Load the best CPU backend from the app sandbox before llama_backend_init.
            // The baseline ARMv8 CPU variant remains the fallback when the device lacks I8MM.
            ggml_backend_load_all_from_path(backend_dir.c_str());
            llama_backend_init();
            if (ggml_backend_reg_by_name("CPU") == nullptr) {
                throw std::runtime_error("No se pudo cargar un backend CPU compatible desde las bibliotecas de la aplicación.");
            }
            g_backend_initialized = true;
        }
        session->model = llama_model_load_from_file(path.c_str(), model_params);
        const std::string kleidiai_load_log = snapshot_backend_log();
        g_kleidiai_runtime_info = kleidiai_load_log.empty()
            ? "sin mensajes de asignación/KleidiAI desde la carga de la biblioteca nativa"
            : "registro backend desde JNI_OnLoad:\n" + kleidiai_load_log;
        if (!session->model) throw std::runtime_error("llama.cpp no pudo abrir el modelo GGUF.");
        auto context_params = llama_context_default_params();
        context_params.n_ctx = static_cast<uint32_t>(std::clamp(static_cast<int>(context_size), 512, 32768));
        // Match the Narrator's larger context so a full initial prompt can be
        // evaluated in one logical batch instead of hitting the old 2048-token cap.
        context_params.n_batch = std::min<uint32_t>(context_params.n_ctx, 4096);
        // Use the app's steady_clock measurements around llama_decode for profiling.
        // Keep llama.cpp's optional internal counters disabled to avoid their overhead.
        context_params.no_perf = true;
        context_params.n_threads = std::clamp(static_cast<int>(thread_count), 1, 16);
        context_params.n_threads_batch = context_params.n_threads;
        session->generation_threads = context_params.n_threads;
        session->batch_threads = context_params.n_threads_batch;
        // llama.cpp v1.1.1 supports aborting CPU graph execution through this callback.
        // This lets the Stop button interrupt long prompt-prefill/decode operations.
        context_params.abort_callback = hybrid_abort_callback;
        context_params.abort_callback_data = nullptr;
        session->context = llama_init_from_model(session->model, context_params);
        if (!session->context) throw std::runtime_error("No se pudo crear el contexto de inferencia.");
        session->context_tokens = llama_n_ctx(session->context);
        session->vocab = llama_model_get_vocab(session->model);
        // The sampler is created per generation so each role can use its own temperature.
        const jlong handle = g_next_handle++;
        g_sessions.emplace(handle, std::move(session));
        g_last_error.clear();
        return handle;
    } catch (const std::exception & e) {
        g_last_error = e.what(); return 0;
    }
#endif
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeWarmup(
    JNIEnv * env, jobject, jlong handle) {
#ifndef HYBRID_WITH_LLAMA_CPP
    (void)handle;
    return to_java(env, "precalentamiento no disponible: motor nativo ausente");
#else
    std::lock_guard<std::mutex> lock(g_mutex);
    auto found = g_sessions.find(handle);
    if (found == g_sessions.end() || !found->second->context || !found->second->vocab) {
        return to_java(env, "precalentamiento omitido: modelo no disponible");
    }
    ModelSession & session = *found->second;
    const llama_token bos = llama_vocab_bos(session.vocab);
    if (bos < 0) {
        return to_java(env, "precalentamiento omitido: el vocabulario no declara BOS");
    }
    llama_batch batch = llama_batch_init(1, 0, 1);
    if (!batch.token) {
        return to_java(env, "precalentamiento omitido: no se pudo reservar el lote");
    }
    batch.n_tokens = 1;
    batch.token[0] = bos;
    batch.pos[0] = 0;
    batch.n_seq_id[0] = 1;
    batch.seq_id[0][0] = 0;
    batch.logits[0] = true;
    const auto started = std::chrono::steady_clock::now();
    const int status = llama_decode(session.context, batch);
    const auto finished = std::chrono::steady_clock::now();
    session.warmup_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
        finished - started).count();
    session.warmup_completed = status == 0;
    llama_batch_free(batch);
    // Warm-up must never become part of the user's conversation or KV prefix.
    llama_memory_clear(llama_get_memory(session.context), true);
    session.cached_prompt_tokens.clear();
    session.cache_valid = false;
    if (status != 0) {
        return to_java(env, "precalentamiento no completado (código " +
            std::to_string(status) + ", " + std::to_string(session.warmup_ms) + " ms)");
    }
    return to_java(env, "precalentamiento completado: " +
        std::to_string(session.warmup_ms) + " ms");
#endif
}

extern "C" JNIEXPORT jint JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeCountPromptTokens(
    JNIEnv * env, jobject, jlong handle, jstring prompt) {
#ifndef HYBRID_WITH_LLAMA_CPP
    (void)env; (void)handle; (void)prompt;
    std::lock_guard<std::mutex> lock(g_mutex);
    g_last_error = "llama.cpp no está integrado; no se pueden contar los tokens del prompt.";
    return -1;
#else
    std::lock_guard<std::mutex> lock(g_mutex);
    try {
        auto found = g_sessions.find(handle);
        if (found == g_sessions.end() || !found->second->context || !found->second->vocab) {
            throw std::runtime_error("Handle de modelo no válido para contar tokens.");
        }
        ModelSession & s = *found->second;
        const std::string input = from_java(env, prompt);
        if (input.empty()) throw std::runtime_error("El prompt está vacío.");
        const std::string formatted_input = format_prompt_for_model(s, input);
        const std::vector<llama_token> tokens = tokenize_prompt(s.vocab, formatted_input);
        if (tokens.empty()) throw std::runtime_error("No se pudo tokenizar el prompt.");
        g_last_error.clear();
        return static_cast<jint>(tokens.size());
    } catch (const std::exception & e) {
        g_last_error = e.what();
        return -1;
    }
#endif
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeGenerate(
    JNIEnv * env, jobject, jlong handle, jlong request_epoch, jstring prompt, jint max_tokens, jfloat temperature,
    jfloat repetition_penalty, jint repetition_window, jobject callback) {
#ifndef HYBRID_WITH_LLAMA_CPP
    (void)handle; (void)request_epoch; (void)prompt; (void)max_tokens; (void)temperature; (void)repetition_penalty; (void)repetition_window; (void)callback;
    return to_java(env, "HYBRID_NATIVE_ERROR: llama.cpp no está integrado; no se puede generar texto.");
#else
    const auto request_started = std::chrono::steady_clock::now();
    std::lock_guard<std::mutex> lock(g_mutex);
    ModelSession * active_session = nullptr;
    try {
        if (!g_cancellation.activate(static_cast<hybrid::CancellationEpoch::Epoch>(request_epoch))) {
            return to_java(env, "HYBRID_CANCELLED:");
        }
        auto found = g_sessions.find(handle);
        if (found == g_sessions.end()) throw std::runtime_error("Handle de modelo no válido.");
        ModelSession & s = *found->second;
        active_session = &s;
        g_last_metrics.clear();
        jclass callback_class = callback ? env->GetObjectClass(callback) : nullptr;
        jmethodID progress_method = callback_class
            ? env->GetMethodID(callback_class, "onProgress", "(Ljava/lang/String;Ljava/lang/String;)V")
            : nullptr;
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            progress_method = nullptr;
        }
        auto report = [&](const std::string & stage, const std::string & text) {
            if (!callback || !progress_method) return;
            jstring java_stage = to_java(env, stage);
            jstring java_text = to_java(env, text);
            if (java_stage && java_text) env->CallVoidMethod(callback, progress_method, java_stage, java_text);
            if (java_stage) env->DeleteLocalRef(java_stage);
            if (java_text) env->DeleteLocalRef(java_text);
            if (env->ExceptionCheck()) env->ExceptionClear();
        };

        report("Preparando prompt…", "");
        const std::string input = from_java(env, prompt);
        if (input.empty()) throw std::runtime_error("El prompt está vacío.");

        // Alpha 50: narrator conversations are passed as real system/user/assistant
        // messages. Legacy Orchestrator prompts remain a single user message.
        const std::string formatted_input = format_prompt_for_model(s, input);
        const auto tokenization_started = std::chrono::steady_clock::now();
        std::vector<llama_token> tokens = tokenize_prompt(s.vocab, formatted_input);
        const auto tokenization_finished = std::chrono::steady_clock::now();
        const auto tokenization_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
            tokenization_finished - tokenization_started).count();
        report("Prompt tokenizado: " + std::to_string(tokens.size()) + " tokens en " +
               std::to_string(tokenization_ms) + " ms. Preparando el motor…", "");
        if (tokens.empty()) throw std::runtime_error("No se pudo tokenizar el prompt.");
        const size_t available_context_tokens = s.context_tokens > tokens.size() + 1
            ? static_cast<size_t>(s.context_tokens) - tokens.size() - 1 : 0;
        if (available_context_tokens < 64) {
            throw std::runtime_error(
                "El prompt ocupa " + std::to_string(tokens.size()) +
                " tokens y el contexto del modelo es de " + std::to_string(s.context_tokens) +
                ". Quedan " + std::to_string(available_context_tokens) +
                " tokens, insuficientes para iniciar una respuesta. Reduce la longitud de la premisa o ficha del protagonista."
            );
        }
        const int limit = std::min(
            std::clamp(static_cast<int>(max_tokens), 1, 4096),
            static_cast<int>(std::min<size_t>(available_context_tokens, 4096)));
        constexpr int segment_token_limit = 384;
        const std::string segment_marker = "\x1eHYBRID_SEGMENT\x1e";
        if (s.sampler) {
            llama_sampler_free(s.sampler);
            s.sampler = nullptr;
        }
        auto sampler_params = llama_sampler_chain_default_params();
        s.sampler = llama_sampler_chain_init(sampler_params);
        if (!s.sampler) throw std::runtime_error("No se pudo crear el sampler.");
        const float safe_temperature = std::clamp(static_cast<float>(temperature), 0.05f, 1.5f);
        llama_sampler_chain_add(s.sampler, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(s.sampler, llama_sampler_init_top_p(0.90f, 1));
        const float safe_repetition_penalty = std::clamp(static_cast<float>(repetition_penalty), 1.0f, 1.25f);
        const int safe_repetition_window = std::clamp(static_cast<int>(repetition_window), 0, 512);
        if (safe_repetition_window > 0 && safe_repetition_penalty > 1.0f) {
            // Top-k/top-p narrow the candidate set before the history-aware penalty.
            llama_sampler_chain_add(s.sampler, llama_sampler_init_penalties(
                llama_vocab_n_tokens(s.vocab), safe_repetition_window,
                safe_repetition_penalty, 0.0f, 0.0f));
        }
        llama_sampler_chain_add(s.sampler, llama_sampler_init_temp(safe_temperature));
        llama_sampler_chain_add(s.sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        // Reuse only an exact token prefix. Keep one token less than the common
        // prefix so llama_decode recomputes logits at the new prompt boundary.
        size_t common_prefix = 0;
        if (s.cache_valid) {
            const size_t compare_limit = std::min(tokens.size(), s.cached_prompt_tokens.size());
            while (common_prefix < compare_limit &&
                   tokens[common_prefix] == s.cached_prompt_tokens[common_prefix]) {
                ++common_prefix;
            }
        }
        size_t reuse_tokens = common_prefix > 0 ? common_prefix - 1 : 0;
        llama_memory_t memory = llama_get_memory(s.context);
        const llama_pos cached_max = llama_memory_seq_pos_max(memory, 0);
        std::string cache_diagnostic;
        if (!s.cache_valid) {
            cache_diagnostic = "sin prompt previo en caché";
            reuse_tokens = 0;
        } else if (cached_max < 0) {
            cache_diagnostic = "KV vacía";
            reuse_tokens = 0;
        } else if (cached_max < static_cast<llama_pos>(
                       s.cached_prompt_tokens.size() - (s.cached_prompt_tokens.empty() ? 0 : 1))) {
            cache_diagnostic = "KV incompleta";
            reuse_tokens = 0;
        } else if (reuse_tokens == 0) {
            cache_diagnostic = "prefijo común insuficiente (" +
                std::to_string(common_prefix) + " tokens)";
        } else {
            cache_diagnostic = "prefijo común " + std::to_string(common_prefix) +
                ", KV hasta posición " + std::to_string(cached_max);
        }
        if (reuse_tokens > 0) {
            if (!llama_memory_seq_rm(memory, 0, static_cast<llama_pos>(reuse_tokens), -1)) {
                cache_diagnostic = "falló el recorte KV; caché descartada";
                reuse_tokens = 0;
                llama_memory_clear(memory, true);
            }
        } else {
            llama_memory_clear(memory, true);
        }
        cache_diagnostic += " · reutilizados " + std::to_string(reuse_tokens);
        const size_t new_token_count = tokens.size() - reuse_tokens;
        const size_t configured_batch = static_cast<size_t>(llama_n_batch(s.context));
        if (configured_batch == 0)
            throw std::runtime_error("El motor informó de un lote máximo igual a cero.");

        // Process long prompts in bounded chunks. This limits peak working memory
        // and gives the UI regular progress updates during the prefill phase.
        // Submit the complete pending prompt as one logical llama_decode call.
        // llama.cpp still splits the work internally according to n_ubatch (512
        // on the current profile), avoiding a second outer decode call for the
        // tail of short prompts without increasing the internal micro-batch.
        const size_t prefill_chunk_size = configured_batch;
        s.cache_valid = false;
        llama_batch batch = llama_batch_init(static_cast<int32_t>(prefill_chunk_size), 0, 1);
        if (!batch.token) throw std::runtime_error("No se pudo reservar el lote de tokens.");
        if (g_cancellation.is_cancelled()) {
            llama_batch_free(batch);
            llama_memory_clear(memory, true);
            s.cache_valid = false;
            return to_java(env, "HYBRID_CANCELLED:");
        }

        report("Preparando procesamiento por bloques: " + std::to_string(new_token_count) +
               " tokens nuevos, " + std::to_string(reuse_tokens) + " reutilizados…", "");
        const auto prefill_started = std::chrono::steady_clock::now();
        // Capture diagnostics emitted while llama.cpp plans and executes the
        // prefill graph. This can reveal unsupported quant types that fall back
        // to the ordinary CPU path even when KleidiAI is compiled in.
        int decode_status = 0;
        size_t processed_tokens = 0;
        // Measure each outer llama_decode call at microsecond resolution.
        // This includes llama.cpp's internal ubatches.
        long long decode_min_us = std::numeric_limits<long long>::max();
        long long decode_max_us = 0;
        long long decode_total_us = 0;
        size_t chunk_count_total = 0;
        while (processed_tokens < new_token_count) {
            if (g_cancellation.is_cancelled()) {
                const auto prefill_finished = std::chrono::steady_clock::now();
                const auto prefill_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                    prefill_finished - prefill_started).count();
                const auto total_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                    prefill_finished - request_started).count();
                g_last_metrics = make_metrics(tokens.size(), reuse_tokens, 0, tokenization_ms, prefill_ms,
                                              -1, -1, 0, total_ms, "CANCEL") +
                    " · lote " + std::to_string(llama_n_batch(s.context)) +
                    " · micro-lote " + std::to_string(llama_n_ubatch(s.context)) +
                    " · hilos " + std::to_string(s.generation_threads) + "/" + std::to_string(s.batch_threads) +
                    " · bloques " + std::to_string(chunk_count_total);
                llama_batch_free(batch);
                llama_memory_clear(memory, true);
                s.cache_valid = false;
                g_last_error.clear();
                return to_java(env, "HYBRID_CANCELLED:");
            }

            const size_t chunk_count = std::min(prefill_chunk_size, new_token_count - processed_tokens);
            batch.n_tokens = static_cast<int32_t>(chunk_count);
            for (size_t j = 0; j < chunk_count; ++j) {
                const size_t token_index = reuse_tokens + processed_tokens + j;
                batch.token[j] = tokens[token_index];
                batch.pos[j] = static_cast<llama_pos>(token_index);
                batch.n_seq_id[j] = 1;
                batch.seq_id[j][0] = 0;
                batch.logits[j] = (token_index == tokens.size() - 1);
            }

            const auto chunk_started = std::chrono::steady_clock::now();
            decode_status = llama_decode(s.context, batch);
            const auto chunk_finished = std::chrono::steady_clock::now();
            const auto decode_us = std::chrono::duration_cast<std::chrono::microseconds>(
                chunk_finished - chunk_started).count();
            decode_min_us = std::min(decode_min_us, decode_us);
            decode_max_us = std::max(decode_max_us, decode_us);
            decode_total_us += decode_us;
            ++chunk_count_total;
            processed_tokens += chunk_count;
            if (decode_status == 2 || g_cancellation.is_cancelled()) {
                const auto prefill_finished = std::chrono::steady_clock::now();
                const auto prefill_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                    prefill_finished - prefill_started).count();
                const auto total_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                    prefill_finished - request_started).count();
                g_last_metrics = make_metrics(tokens.size(), reuse_tokens, 0, tokenization_ms, prefill_ms,
                                              -1, -1, 0, total_ms, "CANCEL");
                llama_batch_free(batch);
                llama_memory_clear(memory, true);
                s.cache_valid = false;
                g_last_error.clear();
                return to_java(env, "HYBRID_CANCELLED:");
            }
            if (decode_status != 0) {
                llama_batch_free(batch);
                throw std::runtime_error("Error al procesar el prompt en llama_decode (código " +
                                         std::to_string(decode_status) + ") tras " +
                                         std::to_string(processed_tokens) + " de " +
                                         std::to_string(new_token_count) + " tokens.");
            }

            report("Procesando prompt (" + std::to_string(processed_tokens) + "/" +
                   std::to_string(new_token_count) + " tokens nuevos, " +
                   std::to_string(reuse_tokens) + " reutilizados)…", "");
        }
        const std::string backend_log_snapshot = snapshot_backend_log();
        if (!backend_log_snapshot.empty()) {
            g_kleidiai_runtime_info = "registro backend desde JNI_OnLoad:\n" + backend_log_snapshot;
        }
        const auto prefill_finished = std::chrono::steady_clock::now();
        const auto prefill_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
            prefill_finished - prefill_started).count();
        const long long decode_avg_us = chunk_count_total > 0
            ? decode_total_us / static_cast<long long>(chunk_count_total) : 0;
        const long long prefill_overhead_us = std::max<long long>(
            0, prefill_ms * 1000 - decode_total_us);
        const double decode_tokens_per_second = decode_total_us > 0
            ? static_cast<double>(new_token_count) * 1000000.0 /
                static_cast<double>(decode_total_us)
            : 0.0;
        const std::string prefill_profile =
            " · lote " + std::to_string(llama_n_batch(s.context)) +
            " · micro-lote " + std::to_string(llama_n_ubatch(s.context)) +
            " · hilos gen/batch " + std::to_string(s.generation_threads) + "/" + std::to_string(s.batch_threads) +
            " · llamadas llama_decode " + std::to_string(chunk_count_total) +
            " · tokens nuevos prefill " + std::to_string(new_token_count) +
            " · llama_decode total/min/media/max " + std::to_string(decode_total_us) + "/" +
            std::to_string(decode_min_us) + "/" + std::to_string(decode_avg_us) + "/" +
            std::to_string(decode_max_us) + " us" +
            " · rendimiento prefill " + std::to_string(decode_tokens_per_second) + " tokens/s" +
            " · preparación fuera de decode " + std::to_string(prefill_overhead_us) + " us" +
            " · diagnóstico KV: " + cache_diagnostic +
            " · penalización de repetición: " + std::to_string(safe_repetition_penalty) +
            "/" + std::to_string(safe_repetition_window) + " tokens" +
            " · backend ARM: " + g_kleidiai_runtime_info;
        s.cached_prompt_tokens = tokens;
        s.cache_valid = true;
        report("Prompt procesado en " + std::to_string(prefill_ms) + " ms (" +
               std::to_string(reuse_tokens) + " tokens reutilizados). Generando respuesta…", "");
        std::string output;
        std::vector<char> piece(8192);
        int generated_tokens = 0;
        long long request_to_first_token_ms = -1;
        long long request_to_first_visible_ms = -1;
        bool reached_limit = true;
        const auto generation_started = std::chrono::steady_clock::now();
        bool cancelled = g_cancellation.is_cancelled();
        for (int i = 0; i < limit && !cancelled; ++i) {
            if (g_cancellation.is_cancelled()) { cancelled = true; break; }
            const llama_token token = llama_sampler_sample(s.sampler, s.context, -1);
            if (llama_vocab_is_eog(s.vocab, token)) {
                reached_limit = false;
                break;
            }
            // History-aware samplers must be told which sampled token was accepted.
            llama_sampler_accept(s.sampler, token);
            ++generated_tokens;
            if (request_to_first_token_ms < 0) {
                request_to_first_token_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                    std::chrono::steady_clock::now() - request_started).count();
            }
            const int n_piece = llama_token_to_piece(s.vocab, token, piece.data(), static_cast<int32_t>(piece.size()), 0, true);
            if (n_piece < 0) throw std::runtime_error("No se pudo convertir un token a texto.");
            output.append(piece.data(), static_cast<size_t>(n_piece));
            if (request_to_first_visible_ms < 0 && n_piece > 0) {
                request_to_first_visible_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                    std::chrono::steady_clock::now() - request_started).count();
            }
            if (generated_tokens % segment_token_limit == 0 && generated_tokens < limit) {
                output.append(segment_marker);
            }
            if (generated_tokens == 1 || generated_tokens % 4 == 0) {
                const auto progress_now = std::chrono::steady_clock::now();
                const auto elapsed_ms = std::chrono::duration_cast<std::chrono::milliseconds>(progress_now - generation_started).count();
                const double tps = elapsed_ms > 0 ? static_cast<double>(generated_tokens) * 1000.0 / static_cast<double>(elapsed_ms) : 0.0;
                const size_t marker_pos = output.rfind(segment_marker);
                const std::string live_chunk = marker_pos == std::string::npos
                    ? output : output.substr(marker_pos + segment_marker.size());
                const int segment_number = (generated_tokens - 1) / segment_token_limit + 1;
                report("Generando parte " + std::to_string(segment_number) + " · " +
                       std::to_string(generated_tokens) + " tokens · " + std::to_string(tps) + " tokens/s",
                       live_chunk);
            }
            batch.token[0] = token; batch.pos[0] = static_cast<llama_pos>(tokens.size() + i);
            batch.n_seq_id[0] = 1; batch.seq_id[0][0] = 0; batch.logits[0] = true; batch.n_tokens = 1;
            decode_status = llama_decode(s.context, batch);
            if (decode_status == 2 || g_cancellation.is_cancelled()) {
                const auto generation_finished = std::chrono::steady_clock::now();
                const auto generation_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                    generation_finished - generation_started).count();
                const auto total_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                    generation_finished - request_started).count();
                g_last_metrics = make_metrics(tokens.size(), reuse_tokens, generated_tokens, tokenization_ms,
                                              prefill_ms, request_to_first_token_ms,
                                              request_to_first_visible_ms, generation_ms, total_ms, "CANCEL");
                llama_batch_free(batch);
                g_last_error.clear();
                return to_java(env, std::string("HYBRID_CANCELLED:") + output);
            }
            if (decode_status != 0) {
                llama_batch_free(batch);
                throw std::runtime_error("llama_decode falló durante la generación (código " + std::to_string(decode_status) + ").");
            }
        }
        const auto generation_finished = std::chrono::steady_clock::now();
        const auto generation_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
            generation_finished - generation_started).count();
        const std::string finish_reason = reached_limit ? "LIMITE" : "EOS";
        const auto total_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
            generation_finished - request_started).count();
        g_last_metrics = make_metrics(tokens.size(), reuse_tokens, generated_tokens, tokenization_ms,
                                      prefill_ms, request_to_first_token_ms, request_to_first_visible_ms,
                                      generation_ms, total_ms, finish_reason) + prefill_profile;
        const size_t final_marker_pos = output.rfind(segment_marker);
        const std::string final_chunk = final_marker_pos == std::string::npos
            ? output : output.substr(final_marker_pos + segment_marker.size());
        report(reached_limit
            ? "Límite de salida alcanzado: " + std::to_string(generated_tokens) + " tokens."
            : "Generación finalizada por EOS: " + std::to_string(generated_tokens) + " tokens.", final_chunk);
        llama_batch_free(batch);
        cancelled = cancelled || g_cancellation.is_cancelled();
        if (cancelled) {
            g_last_error.clear();
            return to_java(env, std::string("HYBRID_CANCELLED:") + output);
        }
        if (output.empty()) throw std::runtime_error("El modelo terminó sin generar texto. Revisa la plantilla GGUF y el formato de conversación.");
        g_last_error.clear();
        if (reached_limit) return to_java(env, std::string("HYBRID_LIMIT_REACHED:") + output);
        return to_java(env, output);
    } catch (const std::exception & e) {
        if (active_session) {
            active_session->cache_valid = false;
            if (active_session->context) llama_memory_clear(llama_get_memory(active_session->context), true);
        }
        g_last_error = e.what(); return to_java(env, std::string("HYBRID_NATIVE_ERROR:") + e.what());
    }
#endif
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeModelInfo(
    JNIEnv * env, jobject, jlong handle) {
#ifndef HYBRID_WITH_LLAMA_CPP
    (void)handle;
    return to_java(env, "Motor nativo no disponible.");
#else
    std::lock_guard<std::mutex> lock(g_mutex);
    auto found = g_sessions.find(handle);
    if (found == g_sessions.end() || !found->second->context) {
        return to_java(env, "Modelo no encontrado o contexto no inicializado.");
    }
    const ModelSession & session = *found->second;
    const int32_t trained_context = llama_model_n_ctx_train(session.model);
    char model_description[256] = {};
    llama_model_desc(session.model, model_description, sizeof(model_description));
    const char * file_type_name = llama_ftype_name(llama_model_ftype(session.model));
    const size_t file_name_start = session.model_path.find_last_of("/\\");
    const std::string file_name = file_name_start == std::string::npos
        ? session.model_path : session.model_path.substr(file_name_start + 1);
    return to_java(env, "Modelo: " + file_name +
        " · descripción: " + std::string(model_description) +
        " · cuantización GGUF: " + (file_type_name ? file_type_name : "desconocida") +
        " · Contexto activo: " + std::to_string(session.context_tokens) +
        " tokens · contexto de entrenamiento GGUF: " + std::to_string(trained_context) +
        " tokens · lote: " + std::to_string(llama_n_batch(session.context)) +
        " · micro-lote: " + std::to_string(llama_n_ubatch(session.context)) +
        " · " + summarize_kleidiai_compatibility());
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeSetThreads(
    JNIEnv *, jobject, jlong handle, jint generation_threads, jint batch_threads) {
#ifdef HYBRID_WITH_LLAMA_CPP
    std::lock_guard<std::mutex> lock(g_mutex);
    auto found = g_sessions.find(handle);
    if (found != g_sessions.end() && found->second->context) {
        const int generation = std::clamp(static_cast<int>(generation_threads), 1, 16);
        const int batch = std::clamp(static_cast<int>(batch_threads), 1, 16);
        llama_set_n_threads(found->second->context, generation, batch);
        found->second->generation_threads = generation;
        found->second->batch_threads = batch;
    }
#else
    (void)handle; (void)generation_threads; (void)batch_threads;
#endif
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeCaptureCancellationEpoch(JNIEnv *, jobject) {
    return static_cast<jlong>(g_cancellation.capture());
}

extern "C" JNIEXPORT void JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeCancelGeneration(JNIEnv *, jobject) {
    g_cancellation.cancel();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeCancelGenerationForRequest(
    JNIEnv *, jobject, jlong request_epoch) {
    return g_cancellation.cancel_if_current(
        static_cast<hybrid::CancellationEpoch::Epoch>(request_epoch)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeUnloadModel(JNIEnv *, jobject, jlong handle) {
#ifdef HYBRID_WITH_LLAMA_CPP
    std::lock_guard<std::mutex> lock(g_mutex);
    g_sessions.erase(handle);
#else
    (void)handle;
#endif
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeLastMetrics(JNIEnv * env, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return to_java(env, g_last_metrics);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeLastError(JNIEnv * env, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return to_java(env, g_last_error);
}
