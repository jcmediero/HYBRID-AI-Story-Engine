#include <jni.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <stdexcept>
#include <unordered_map>
#include <vector>

#ifdef HYBRID_WITH_LLAMA_CPP
#include "llama.h"
#endif

namespace {
std::mutex g_mutex;
std::mutex g_model_load_mutex;
std::mutex g_backend_mutex;
thread_local std::string g_last_error = "llama.cpp no está incluido. Añade el código upstream revisado en app/src/main/cpp/llama.cpp.";
thread_local std::string g_last_metrics;
#ifdef HYBRID_WITH_LLAMA_CPP
struct ModelSession {
    std::mutex inference_mutex;
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_sampler * sampler = nullptr;
    uint32_t context_tokens = 0;
    std::vector<llama_token> cached_prompt_tokens;
    bool cache_valid = false;
    std::atomic<bool> cancel_requested{false};
    // Distinguishes requests queued before a cancellation from genuinely new turns.
    std::atomic<uint64_t> cancel_epoch{0};
    ~ModelSession() {
        if (sampler) llama_sampler_free(sampler);
        if (context) llama_free(context);
        if (model) llama_model_free(model);
    }
};
bool hybrid_abort_callback(void * user_data) {
    auto * session = static_cast<ModelSession *>(user_data);
    return session && session->cancel_requested.load(std::memory_order_relaxed);
}
std::string make_metrics(size_t prompt_tokens, size_t reused_tokens, int generated_tokens,
                         long long prefill_ms, long long generation_ms) {
    const double tokens_per_second = generation_ms > 0
        ? static_cast<double>(generated_tokens) * 1000.0 / static_cast<double>(generation_ms)
        : 0.0;
    return "Prompt " + std::to_string(prompt_tokens) + " tokens · reutilizados " +
        std::to_string(reused_tokens) + " · prefill " + std::to_string(prefill_ms) +
        " ms · " + std::to_string(generated_tokens) + " tokens · " +
        std::to_string(tokens_per_second) + " tok/s";
}
std::unordered_map<jlong, std::shared_ptr<ModelSession>> g_sessions;
jlong g_next_handle = 1;
bool g_backend_initialized = false;
#endif

jstring to_java(JNIEnv * env, const std::string & value) {
    return env->NewStringUTF(value.c_str());
}
std::string from_java(JNIEnv * env, jstring value) {
    if (!value) return {};
    const char * chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeLoadModel(
    JNIEnv * env, jobject, jstring model_path, jint context_size, jint thread_count, jint gpu_layers) {
#ifndef HYBRID_WITH_LLAMA_CPP
    (void)env; (void)model_path; (void)context_size; (void)thread_count; (void)gpu_layers;
    g_last_error = "llama.cpp no está integrado en este paquete. No se ha cargado ningún modelo.";
    return 0;
#else
    std::lock_guard<std::mutex> load_lock(g_model_load_mutex);
    try {
        const std::string path = from_java(env, model_path);
        if (path.empty()) throw std::runtime_error("Ruta de modelo vacía.");
        {
            std::lock_guard<std::mutex> backend_lock(g_backend_mutex);
            if (!g_backend_initialized) { llama_backend_init(); g_backend_initialized = true; }
        }
        auto session = std::make_shared<ModelSession>();
        auto model_params = llama_model_default_params();
        model_params.n_gpu_layers = std::max(0, static_cast<int>(gpu_layers));
        session->model = llama_model_load_from_file(path.c_str(), model_params);
        if (!session->model) throw std::runtime_error("llama.cpp no pudo abrir el modelo GGUF.");
        auto context_params = llama_context_default_params();
        context_params.n_ctx = static_cast<uint32_t>(std::clamp(static_cast<int>(context_size), 512, 32768));
        context_params.n_batch = std::min<uint32_t>(context_params.n_ctx, 2048);
        context_params.n_threads = std::clamp(static_cast<int>(thread_count), 1, 16);
        context_params.n_threads_batch = context_params.n_threads;
        context_params.abort_callback = hybrid_abort_callback;
        context_params.abort_callback_data = session.get();
        session->context = llama_init_from_model(session->model, context_params);
        if (!session->context) throw std::runtime_error("No se pudo crear el contexto de inferencia.");
        session->context_tokens = llama_n_ctx(session->context);
        session->vocab = llama_model_get_vocab(session->model);
        // The sampler is created per generation so each role can use its own temperature.
        jlong handle;
        {
            std::lock_guard<std::mutex> sessions_lock(g_mutex);
            handle = g_next_handle++;
            g_sessions.emplace(handle, std::move(session));
        }
        g_last_error.clear();
        return handle;
    } catch (const std::exception & e) {
        g_last_error = e.what(); return 0;
    }
#endif
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeGenerate(
    JNIEnv * env, jobject, jlong handle, jstring prompt, jint max_tokens, jfloat temperature) {
#ifndef HYBRID_WITH_LLAMA_CPP
    (void)handle; (void)prompt; (void)max_tokens; (void)temperature;
    return to_java(env, "HYBRID_NATIVE_ERROR: llama.cpp no está integrado; no se puede generar texto.");
#else
    std::shared_ptr<ModelSession> session;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        auto found = g_sessions.find(handle);
        if (found == g_sessions.end()) {
            g_last_error = "Handle de modelo no válido.";
            return to_java(env, "HYBRID_NATIVE_ERROR:Handle de modelo no válido.");
        }
        session = found->second;
    }
    // Capture before waiting: if stop is pressed while this request is queued
    // behind another turn, it must not start after that turn is cancelled.
    const uint64_t request_cancel_epoch = session->cancel_epoch.load(std::memory_order_acquire);
    std::lock_guard<std::mutex> inference_lock(session->inference_mutex);
    if (session->cancel_epoch.load(std::memory_order_acquire) != request_cancel_epoch) {
        return to_java(env, "HYBRID_CANCELLED:");
    }
    // Reset only after owning this session's inference slot and confirming that
    // no cancellation arrived while this request was waiting for it.
    session->cancel_requested.store(false, std::memory_order_release);
    g_last_metrics.clear();
    ModelSession * active_session = session.get();
    try {
        ModelSession & s = *session;
        const std::string input = from_java(env, prompt);
        if (input.empty()) throw std::runtime_error("El prompt está vacío.");

        // Use the chat template embedded in the GGUF when available. This is
        // essential for instruct/chat models (Llama, Qwen, Gemma, Mistral, etc.).
        // Fall back to the original prompt for base models without a template.
        std::string formatted_input = input;
        const char * chat_template = llama_model_chat_template(s.model, nullptr);
        if (chat_template && chat_template[0] != '\0') {
            // Qwen3 defaults to a long internal-thinking phase. The app does not
            // stream tokens yet, so request a direct answer for responsive chat.
            const std::string user_content = input + "\n/no_think";
            llama_chat_message message = {"user", user_content.c_str()};
            size_t buffer_size = std::max<size_t>(input.size() * 2 + 256, 1024);
            std::vector<char> chat_buffer(buffer_size);
            int32_t formatted_size = llama_chat_apply_template(
                chat_template, &message, 1, true, chat_buffer.data(),
                static_cast<int32_t>(chat_buffer.size()));
            if (formatted_size > 0) {
                if (static_cast<size_t>(formatted_size) >= chat_buffer.size()) {
                    chat_buffer.resize(static_cast<size_t>(formatted_size) + 1);
                    formatted_size = llama_chat_apply_template(
                        chat_template, &message, 1, true, chat_buffer.data(),
                        static_cast<int32_t>(chat_buffer.size()));
                }
                if (formatted_size > 0) {
                    formatted_input.assign(chat_buffer.data(), static_cast<size_t>(formatted_size));
                }
            }
        }

        const int cap = std::max(512, static_cast<int>(formatted_input.size()) * 4 + 16);
        std::vector<llama_token> tokens(static_cast<size_t>(cap));
        const int n_prompt = llama_tokenize(s.vocab, formatted_input.c_str(), static_cast<int32_t>(formatted_input.size()),
                                             tokens.data(), static_cast<int32_t>(tokens.size()), true, true);
        if (n_prompt < 0) throw std::runtime_error("El prompt supera el límite de tokenización.");
        tokens.resize(static_cast<size_t>(n_prompt));
        if (tokens.empty()) throw std::runtime_error("No se pudo tokenizar el prompt.");
        const int limit = std::clamp(static_cast<int>(max_tokens), 1, 4096);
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
        llama_sampler_chain_add(s.sampler, llama_sampler_init_temp(safe_temperature));
        llama_sampler_chain_add(s.sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        if (tokens.size() + static_cast<size_t>(limit) > s.context_tokens)
            throw std::runtime_error("El prompt y la salida superan la ventana de contexto configurada.");

        // Reuse only an exact token prefix from the previous successful turn.
        // Recompute the final shared token so logits correspond to this prompt boundary.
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
        const size_t previous_prompt_size = s.cached_prompt_tokens.size();
        if (!s.cache_valid || previous_prompt_size == 0 || cached_max < 0 ||
            cached_max < static_cast<llama_pos>(previous_prompt_size - 1)) {
            reuse_tokens = 0;
        }
        if (reuse_tokens > 0) {
            if (!llama_memory_seq_rm(memory, 0, static_cast<llama_pos>(reuse_tokens), -1)) {
                reuse_tokens = 0;
                llama_memory_clear(memory, true);
            }
        } else {
            llama_memory_clear(memory, true);
        }
        const size_t new_prompt_tokens = tokens.size() - reuse_tokens;
        if (new_prompt_tokens > static_cast<size_t>(llama_n_batch(s.context)))
            throw std::runtime_error("La parte nueva del prompt supera el lote máximo configurado para este modelo.");

        s.cache_valid = false;
        llama_batch batch = llama_batch_init(static_cast<int32_t>(new_prompt_tokens + 1), 0, 1);
        if (!batch.token) throw std::runtime_error("No se pudo reservar el lote de tokens.");
        for (size_t i = reuse_tokens; i < tokens.size(); ++i) {
            const size_t batch_index = i - reuse_tokens;
            batch.token[batch_index] = tokens[i];
            batch.pos[batch_index] = static_cast<llama_pos>(i);
            batch.n_seq_id[batch_index] = 1; batch.seq_id[batch_index][0] = 0;
            batch.logits[batch_index] = (i == tokens.size() - 1);
        }
        batch.n_tokens = static_cast<int32_t>(new_prompt_tokens);
        const auto prefill_started = std::chrono::steady_clock::now();
        int decode_status = llama_decode(s.context, batch);
        const auto prefill_finished = std::chrono::steady_clock::now();
        const auto prefill_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
            prefill_finished - prefill_started).count();
        if (decode_status == 2 || s.cancel_requested.load(std::memory_order_relaxed)) {
            llama_batch_free(batch);
            llama_memory_clear(memory, true);
            s.cache_valid = false;
            s.cached_prompt_tokens.clear();
            g_last_metrics = make_metrics(tokens.size(), reuse_tokens, 0, prefill_ms, 0);
            g_last_error.clear();
            return to_java(env, "HYBRID_CANCELLED:");
        }
        if (decode_status != 0) { llama_batch_free(batch); throw std::runtime_error("Error al procesar el prompt en llama_decode."); }
        s.cached_prompt_tokens = tokens;
        s.cache_valid = true;
        std::string output;
        std::vector<char> piece(8192);
        int generated_tokens = 0;
        const auto generation_started = std::chrono::steady_clock::now();
        bool cancelled = false;
        for (int i = 0; i < limit; ++i) {
            if (s.cancel_requested.load(std::memory_order_relaxed)) { cancelled = true; break; }
            const llama_token token = llama_sampler_sample(s.sampler, s.context, -1);
            if (llama_vocab_is_eog(s.vocab, token)) break;
            ++generated_tokens;
            const int n_piece = llama_token_to_piece(s.vocab, token, piece.data(), static_cast<int32_t>(piece.size()), 0, true);
            if (n_piece < 0) throw std::runtime_error("No se pudo convertir un token a texto.");
            output.append(piece.data(), static_cast<size_t>(n_piece));
            batch.token[0] = token; batch.pos[0] = static_cast<llama_pos>(tokens.size() + i);
            batch.n_seq_id[0] = 1; batch.seq_id[0][0] = 0; batch.logits[0] = true; batch.n_tokens = 1;
            decode_status = llama_decode(s.context, batch);
            if (decode_status == 2 || s.cancel_requested.load(std::memory_order_relaxed)) {
                cancelled = true;
                break;
            }
            if (decode_status != 0) {
                llama_batch_free(batch);
                throw std::runtime_error("llama_decode falló durante la generación (código " + std::to_string(decode_status) + ").");
            }
        }
        llama_batch_free(batch);
        cancelled = cancelled || s.cancel_requested.load(std::memory_order_relaxed);
        const auto generation_finished = std::chrono::steady_clock::now();
        const auto generation_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
            generation_finished - generation_started).count();
        g_last_metrics = make_metrics(tokens.size(), reuse_tokens, generated_tokens, prefill_ms, generation_ms);
        if (cancelled) {
            llama_memory_clear(memory, true);
            s.cache_valid = false;
            s.cached_prompt_tokens.clear();
            g_last_error.clear();
            return to_java(env, std::string("HYBRID_CANCELLED:") + output);
        }
        if (output.empty()) throw std::runtime_error("El modelo terminó sin generar texto. Revisa la plantilla GGUF y el formato de conversación.");
        g_last_error.clear();
        return to_java(env, output);
    } catch (const std::exception & e) {
        if (active_session && active_session->context) {
            active_session->cache_valid = false;
            active_session->cached_prompt_tokens.clear();
            llama_memory_clear(llama_get_memory(active_session->context), true);
        }
        g_last_error = e.what();
        return to_java(env, std::string("HYBRID_NATIVE_ERROR:") + e.what());
    }
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeCancelGeneration(JNIEnv *, jobject, jlong handle) {
#ifdef HYBRID_WITH_LLAMA_CPP
    std::shared_ptr<ModelSession> session;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        const auto found = g_sessions.find(handle);
        if (found != g_sessions.end()) session = found->second;
    }
    if (session) {
        session->cancel_requested.store(true, std::memory_order_release);
        session->cancel_epoch.fetch_add(1, std::memory_order_acq_rel);
    }
#else
    (void)handle;
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeUnloadModel(JNIEnv *, jobject, jlong handle) {
#ifdef HYBRID_WITH_LLAMA_CPP
    std::shared_ptr<ModelSession> retired_session;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        const auto found = g_sessions.find(handle);
        if (found != g_sessions.end()) {
            retired_session = std::move(found->second);
            g_sessions.erase(found);
        }
    }
    // Potentially expensive llama.cpp destruction must not hold the global registry lock.
    retired_session.reset();
#else
    (void)handle;
#endif
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeLastMetrics(JNIEnv * env, jobject) {
    return to_java(env, g_last_metrics);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hybridai_storyengine_engine_NativeBridge_nativeLastError(JNIEnv * env, jobject) {
    return to_java(env, g_last_error);
}
