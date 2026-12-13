#include <jni.h>
#include <algorithm>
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
std::string g_last_error = "llama.cpp no está incluido. Añade el código upstream revisado en app/src/main/cpp/llama.cpp.";
#ifdef HYBRID_WITH_LLAMA_CPP
struct ModelSession {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_sampler * sampler = nullptr;
    uint32_t context_tokens = 0;
    // Tokens currently represented in the context KV memory. This lets the next
    // turn retain an unchanged prefix and decode only the changed suffix.
    std::vector<llama_token> cached_tokens;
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
    std::lock_guard<std::mutex> lock(g_mutex);
    g_last_error = "llama.cpp no está integrado en este paquete. No se ha cargado ningún modelo.";
    return 0;
#else
    std::lock_guard<std::mutex> lock(g_mutex);
    try {
        const std::string path = from_java(env, model_path);
        if (path.empty()) throw std::runtime_error("Ruta de modelo vacía.");
        if (!g_backend_initialized) { llama_backend_init(); g_backend_initialized = true; }
        auto session = std::make_unique<ModelSession>();
        auto model_params = llama_model_default_params();
        model_params.n_gpu_layers = std::max(0, static_cast<int>(gpu_layers));
        session->model = llama_model_load_from_file(path.c_str(), model_params);
        if (!session->model) throw std::runtime_error("llama.cpp no pudo abrir el modelo GGUF.");
        auto context_params = llama_context_default_params();
        context_params.n_ctx = static_cast<uint32_t>(std::clamp(static_cast<int>(context_size), 512, 32768));
        context_params.n_batch = std::min<uint32_t>(context_params.n_ctx, 2048);
        context_params.n_threads = std::clamp(static_cast<int>(thread_count), 1, 16);
        context_params.n_threads_batch = context_params.n_threads;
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
Java_com_hybridai_storyengine_engine_NativeBridge_nativeGenerate(
    JNIEnv * env, jobject, jlong handle, jstring prompt, jint max_tokens, jfloat temperature, jobject callback) {
#ifndef HYBRID_WITH_LLAMA_CPP
    (void)handle; (void)prompt; (void)max_tokens; (void)temperature; (void)callback;
    return to_java(env, "HYBRID_NATIVE_ERROR: llama.cpp no está integrado; no se puede generar texto.");
#else
    std::lock_guard<std::mutex> lock(g_mutex);
    try {
        auto found = g_sessions.find(handle);
        if (found == g_sessions.end()) throw std::runtime_error("Handle de modelo no válido.");
        ModelSession & s = *found->second;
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

        // Reuse the longest unchanged prefix from the previous turn. Keep the
        // final prompt token out of the reused range so llama_decode always
        // refreshes logits for the current prompt before sampling.
        llama_memory_t memory = llama_get_memory(s.context);
        size_t reused_tokens = 0;
        while (reused_tokens < tokens.size() &&
               reused_tokens < s.cached_tokens.size() &&
               tokens[reused_tokens] == s.cached_tokens[reused_tokens]) {
            ++reused_tokens;
        }
        reused_tokens = std::min(reused_tokens, tokens.size() - 1);
        if (reused_tokens > 0) {
            if (!llama_memory_seq_rm(memory, 0, static_cast<llama_pos>(reused_tokens), -1)) {
                llama_memory_clear(memory, true);
                s.cached_tokens.clear();
                reused_tokens = 0;
            } else {
                s.cached_tokens.resize(reused_tokens);
            }
        } else {
            llama_memory_clear(memory, true);
            s.cached_tokens.clear();
        }

        const size_t suffix_tokens = tokens.size() - reused_tokens;
        if (suffix_tokens > static_cast<size_t>(llama_n_batch(s.context)))
            throw std::runtime_error("El prompt supera el lote máximo configurado para este modelo.");
        llama_batch batch = llama_batch_init(static_cast<int32_t>(suffix_tokens + 1), 0, 1);
        if (!batch.token) throw std::runtime_error("No se pudo reservar el lote de tokens.");
        for (size_t i = 0; i < suffix_tokens; ++i) {
            const size_t position = reused_tokens + i;
            batch.token[i] = tokens[position]; batch.pos[i] = static_cast<llama_pos>(position);
            batch.n_seq_id[i] = 1; batch.seq_id[i][0] = 0; batch.logits[i] = (position == tokens.size() - 1);
        }
        batch.n_tokens = static_cast<int32_t>(suffix_tokens);
        jmethodID on_progress = nullptr;
        if (callback) {
            jclass callback_class = env->GetObjectClass(callback);
            if (!callback_class) { llama_batch_free(batch); throw std::runtime_error("No se pudo acceder al callback de generación."); }
            on_progress = env->GetMethodID(callback_class, "onProgress", "(Ljava/lang/String;Ljava/lang/String;)V");
            env->DeleteLocalRef(callback_class);
            if (!on_progress) { llama_batch_free(batch); throw std::runtime_error("El callback no expone onProgress(String,String)."); }
        }
        auto report = [&](const std::string & stage, const std::string & text) {
            if (!callback || !on_progress) return;
            jstring jstage = to_java(env, stage);
            jstring jtext = to_java(env, text);
            if (!jstage || !jtext) {
                if (jstage) env->DeleteLocalRef(jstage);
                if (jtext) env->DeleteLocalRef(jtext);
                throw std::runtime_error("No se pudo crear el estado de generación.");
            }
            env->CallVoidMethod(callback, on_progress, jstage, jtext);
            env->DeleteLocalRef(jstage);
            env->DeleteLocalRef(jtext);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                throw std::runtime_error("La interfaz rechazó una actualización de generación.");
            }
        };
        report("Procesando prompt (" + std::to_string(tokens.size()) + " tokens; reutilizados " +
            std::to_string(reused_tokens) + ")…", "");
        const auto prompt_start = std::chrono::steady_clock::now();
        int decode_status = llama_decode(s.context, batch);
        if (decode_status != 0) {
            llama_batch_free(batch);
            llama_memory_clear(memory, true);
            s.cached_tokens.clear();
            throw std::runtime_error("Error al procesar el prompt en llama_decode (código " + std::to_string(decode_status) + ").");
        }
        s.cached_tokens.assign(tokens.begin(), tokens.end());
        const auto prompt_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - prompt_start).count();
        report("Prompt procesado en " + std::to_string(prompt_ms) + " ms (" +
            std::to_string(suffix_tokens) + " nuevos; " + std::to_string(reused_tokens) +
            " reutilizados). Generando respuesta…", "");
        std::string output;
        std::vector<char> piece(8192);
        for (int i = 0; i < limit; ++i) {
            const llama_token token = llama_sampler_sample(s.sampler, s.context, -1);
            if (llama_vocab_is_eog(s.vocab, token)) break;
            const int n_piece = llama_token_to_piece(s.vocab, token, piece.data(), static_cast<int32_t>(piece.size()), 0, true);
            if (n_piece < 0) throw std::runtime_error("No se pudo convertir un token a texto.");
            output.append(piece.data(), static_cast<size_t>(n_piece));
            if ((i % 4) == 0 || i + 1 == limit) {
                const auto elapsed_ms = std::max<int64_t>(1,
                    std::chrono::duration_cast<std::chrono::milliseconds>(
                        std::chrono::steady_clock::now() - prompt_start).count() - prompt_ms);
                const double tps = static_cast<double>(i + 1) * 1000.0 / static_cast<double>(elapsed_ms);
                report("Generando: " + std::to_string(i + 1) + " tokens · " +
                    std::to_string(tps).substr(0, 4) + " tokens/s", output);
            }
            batch.token[0] = token; batch.pos[0] = static_cast<llama_pos>(tokens.size() + i);
            batch.n_seq_id[0] = 1; batch.seq_id[0][0] = 0; batch.logits[0] = true; batch.n_tokens = 1;
            decode_status = llama_decode(s.context, batch);
            if (decode_status != 0) {
                llama_batch_free(batch);
                llama_memory_clear(memory, true);
                s.cached_tokens.clear();
                throw std::runtime_error("llama_decode falló durante la generación (código " + std::to_string(decode_status) + ").");
            }
            s.cached_tokens.push_back(token);
        }
        llama_batch_free(batch);
        if (output.empty()) throw std::runtime_error("El modelo terminó sin generar texto. Revisa la plantilla GGUF y el formato de conversación.");
        g_last_error.clear();
        return to_java(env, output);
    } catch (const std::exception & e) {
        g_last_error = e.what(); return to_java(env, std::string("HYBRID_NATIVE_ERROR:") + e.what());
    }
#endif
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
Java_com_hybridai_storyengine_engine_NativeBridge_nativeLastError(JNIEnv * env, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return to_java(env, g_last_error);
}
