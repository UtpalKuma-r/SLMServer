#include <jni.h>
#include <string>
#include <vector>
#include <thread>
#include <android/log.h>
#include "llama.h"
#include "common.h"
#include "sampling.h"

#define LOG_TAG "LlamaJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

struct LlamaSession {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    common_sampler* sampler = nullptr;
    llama_batch batch;
    bool is_active = false;
};

static std::string g_active_backend_info = "CPU Only (Idle)";

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_lotech_slmserver_jni_LlamaBridge_getBackendInfo(
        JNIEnv *env,
        jobject thiz) {
    return env->NewStringUTF(g_active_backend_info.c_str());
}

JNIEXPORT jlong JNICALL
Java_com_lotech_slmserver_jni_LlamaBridge_initContext(
        JNIEnv *env,
        jobject thiz,
        jstring model_path) {
    if (!model_path) {
        LOGE("Model path is null");
        return 0;
    }

    const char *path_chars = env->GetStringUTFChars(model_path, nullptr);
    std::string path(path_chars);
    env->ReleaseStringUTFChars(model_path, path_chars);

    LOGI("Initializing native llama context for model: %s", path.c_str());

    static bool g_backend_initialized = false;
    if (!g_backend_initialized) {
        llama_backend_init();
        g_backend_initialized = true;
        LOGI("Llama backend initialized successfully");
    }

    // Enumerate backend devices to check if Vulkan GPU is active and available
    size_t dev_count = ggml_backend_dev_count();
    std::string gpu_dev_name = "";
    LOGI("Backend devices count: %zu", dev_count);
    for (size_t i = 0; i < dev_count; i++) {
        ggml_backend_dev_t dev = ggml_backend_dev_get(i);
        const char* name = ggml_backend_dev_name(dev);
        const char* desc = ggml_backend_dev_description(dev);
        auto type = ggml_backend_dev_type(dev);
        LOGI("Device [%zu]: %s (%s) | type %d", i, name ? name : "null", desc ? desc : "null", (int)type);
        if (type == GGML_BACKEND_DEVICE_TYPE_GPU || type == GGML_BACKEND_DEVICE_TYPE_IGPU || (name && std::string(name).find("vulkan") != std::string::npos)) {
            if (gpu_dev_name.empty()) {
                gpu_dev_name = desc ? desc : (name ? name : "Vulkan GPU");
            }
        }
    }

    if (!gpu_dev_name.empty()) {
        g_active_backend_info = "Vulkan GPU (" + gpu_dev_name + ")";
        LOGI("Selected GPU Backend: %s", g_active_backend_info.c_str());
    } else {
        g_active_backend_info = "CPU (4 threads)";
        LOGI("No GPU device found, using CPU Backend");
    }

    // Model parameters
    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 99; // Offload all layers to Vulkan GPU
    
    llama_model* model = llama_model_load_from_file(path.c_str(), model_params);
    if (!model) {
        LOGE("Failed to load llama model from: %s", path.c_str());
        return 0;
    }

    // Context parameters
    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = 2048; // Standard context size
    ctx_params.n_batch = 512;
    ctx_params.n_ubatch = 512;
    ctx_params.n_threads = 4; // CPU threads
    ctx_params.n_threads_batch = 4;

    llama_context* ctx = llama_init_from_model(model, ctx_params);
    if (!ctx) {
        LOGE("Failed to initialize llama context");
        llama_model_free(model);
        return 0;
    }

    // Sampler setup
    common_params_sampling sparams;
    sparams.temp = 0.3f; // low temp for deterministic responses
    common_sampler* sampler = common_sampler_init(model, sparams);
    if (!sampler) {
        LOGE("Failed to initialize common sampler");
        llama_free(ctx);
        llama_model_free(model);
        return 0;
    }

    LlamaSession* session = new LlamaSession();
    session->model = model;
    session->ctx = ctx;
    session->sampler = sampler;
    session->batch = llama_batch_init(512, 0, 1);
    session->is_active = true;

    LOGI("Llama session successfully initialized at: %p", session);
    return reinterpret_cast<jlong>(session);
}

JNIEXPORT jstring JNICALL
Java_com_lotech_slmserver_jni_LlamaBridge_generate(
        JNIEnv *env,
        jobject thiz,
        jlong context_ptr,
        jstring prompt,
        jobject callback) {

    LlamaSession* session = reinterpret_cast<LlamaSession*>(context_ptr);
    if (!session || !session->is_active) {
        LOGE("Invalid llama session");
        return env->NewStringUTF("Error: Invalid llama session");
    }

    const char *prompt_chars = env->GetStringUTFChars(prompt, nullptr);
    std::string prompt_str(prompt_chars);
    env->ReleaseStringUTFChars(prompt, prompt_chars);

    LOGI("Generating for prompt: %s", prompt_str.c_str());

    // Get the callback callback
    jmethodID on_token_method = nullptr;
    if (callback) {
        jclass callback_class = env->GetObjectClass(callback);
        on_token_method = env->GetMethodID(callback_class, "onToken", "(Ljava/lang/String;)V");
        if (!on_token_method) {
            LOGE("Failed to find onToken(String) method in callback");
        }
    }

    // 1. Clear KV cache contents
    llama_memory_clear(llama_get_memory(session->ctx), false);

    // 2. Automatically format prompt using embedded GGUF chat template if present
    std::string formatted_prompt = prompt_str;
    const char* tmpl = llama_model_chat_template(session->model, nullptr);
    if (tmpl && strlen(tmpl) > 0) {
        LOGI("Found embedded chat template: %s", tmpl);
        std::vector<llama_chat_message> chat_messages;
        chat_messages.push_back({"user", prompt_str.c_str()});

        std::vector<char> buf(prompt_str.size() * 3 + 1024, 0);
        int32_t formatted_len = llama_chat_apply_template(tmpl, chat_messages.data(), chat_messages.size(), true, buf.data(), buf.size());
        if (formatted_len > (int32_t)buf.size()) {
            buf.resize(formatted_len + 1, 0);
            formatted_len = llama_chat_apply_template(tmpl, chat_messages.data(), chat_messages.size(), true, buf.data(), buf.size());
        }
        if (formatted_len > 0) {
            formatted_prompt = std::string(buf.data(), formatted_len);
            LOGI("Formatted prompt via chat template:\n%s", formatted_prompt.c_str());
        }
    } else {
        LOGI("No embedded chat template found, using raw prompt");
    }

    // 3. Tokenize formatted prompt
    std::vector<llama_token> tokens = common_tokenize(session->ctx, formatted_prompt, true, true);
    if (tokens.empty()) {
        return env->NewStringUTF("");
    }

    // 4. Decode prompt tokens in batches
    int n_eval = tokens.size();
    for (int i = 0; i < n_eval; i += 512) {
        int limit = std::min(n_eval - i, 512);
        common_batch_clear(session->batch);
        for (int j = 0; j < limit; ++j) {
            llama_token id = tokens[i + j];
            llama_pos pos = i + j;
            bool want_logits = (i + j == n_eval - 1);
            common_batch_add(session->batch, id, pos, {0}, want_logits);
        }
        if (llama_decode(session->ctx, session->batch) != 0) {
            LOGE("llama_decode failed during prompt processing");
            return env->NewStringUTF("Error: Failed to evaluate prompt context");
        }
    }

    // 5. Sample and generate new tokens
    std::string full_response = "";
    llama_pos current_pos = tokens.size();
    const llama_vocab* vocab = llama_model_get_vocab(session->model);

    // Loop up to max tokens limit (512 tokens)
    for (int i = 0; i < 512; ++i) {
        // Sample the next token
        llama_token new_token_id = common_sampler_sample(session->sampler, session->ctx, -1);
        common_sampler_accept(session->sampler, new_token_id, true);

        // Check against universal vocabulary stop tokens: EOG, EOS, or EOT
        if (llama_vocab_is_eog(vocab, new_token_id) ||
            new_token_id == llama_vocab_eos(vocab) ||
            new_token_id == llama_vocab_eot(vocab)) {
            LOGI("Stop/EOG/EOT token reached (%d), ending generation cleanly", (int)new_token_id);
            break;
        }

        // Convert token to piece
        std::string piece = common_token_to_piece(session->ctx, new_token_id);
        full_response += piece;

        // Check against common string-based turn stop sequences (for Gemma / Qwen / Llama)
        if (full_response.find("<end_of_turn>") != std::string::npos ||
            full_response.find("<|im_end|>") != std::string::npos ||
            full_response.find("<|eot_id|>") != std::string::npos) {
            LOGI("String stop sequence reached, ending generation cleanly");
            size_t pos = full_response.find("<end_of_turn>");
            if (pos == std::string::npos) pos = full_response.find("<|im_end|>");
            if (pos == std::string::npos) pos = full_response.find("<|eot_id|>");
            if (pos != std::string::npos && pos < full_response.size()) {
                full_response = full_response.substr(0, pos);
            }
            break;
        }

        // Stream the token back to Java/Kotlin callback
        if (callback && on_token_method) {
            jstring token_jstr = env->NewStringUTF(piece.c_str());
            env->CallVoidMethod(callback, on_token_method, token_jstr);
            env->DeleteLocalRef(token_jstr);
        }

        // Decode the generated token to continue sequence evaluation
        common_batch_clear(session->batch);
        common_batch_add(session->batch, new_token_id, current_pos, {0}, true);
        if (llama_decode(session->ctx, session->batch) != 0) {
            LOGE("llama_decode failed for generated token");
            break;
        }
        current_pos++;
    }

    return env->NewStringUTF(full_response.c_str());
}

JNIEXPORT void JNICALL
Java_com_lotech_slmserver_jni_LlamaBridge_freeContext(
        JNIEnv *env,
        jobject thiz,
        jlong context_ptr) {
    LlamaSession* session = reinterpret_cast<LlamaSession*>(context_ptr);
    if (session) {
        LOGI("Freeing llama session: %p", session);
        session->is_active = false;
        
        if (session->sampler) {
            common_sampler_free(session->sampler);
        }
        llama_batch_free(session->batch);
        if (session->ctx) {
            llama_free(session->ctx);
        }
        if (session->model) {
            llama_model_free(session->model);
        }
        
        delete session;
        g_active_backend_info = "CPU Only (Idle)";
        LOGI("Llama session successfully freed");
    }
}

}
