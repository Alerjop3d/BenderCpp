#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <thread>
#include "llama.h"
#include "ggml.h"

#define LOG_TAG "LlamaBridge"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static llama_model*   g_model   = nullptr;
static llama_context* g_ctx     = nullptr;
static llama_sampler* g_sampler = nullptr;


extern "C"
JNIEXPORT jboolean JNICALL
Java_com_example_nanobendercpp_MainActivity_loadModel(
        JNIEnv* env, jobject /* this */,
        jstring modelPath,
        jint    nThreads)
{
    const char* path = env->GetStringUTFChars(modelPath, nullptr);
    LOGI("Cargando modelo: %s", path);

    llama_backend_init();

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;

    g_model = llama_model_load_from_file(path, mparams);
    env->ReleaseStringUTFChars(modelPath, path);

    if (!g_model) {
        LOGE("Error al cargar el modelo");
        return JNI_FALSE;
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx      = 2048;
    cparams.n_batch    = 512;
    cparams.n_threads  = static_cast<int32_t>(nThreads);
    cparams.n_threads_batch = static_cast<int32_t>(nThreads);

    g_ctx = llama_init_from_model(g_model, cparams);
    if (!g_ctx) {
        LOGE("Error al crear contexto");
        llama_model_free(g_model);
        g_model = nullptr;
        return JNI_FALSE;
    }

    g_sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(g_sampler, llama_sampler_init_temp(0.8f));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    LOGI("Modelo cargado correctamente");
    return JNI_TRUE;
}


extern "C"
JNIEXPORT jstring JNICALL
Java_com_example_nanobendercpp_MainActivity_generate(
        JNIEnv* env, jobject /* this */,
        jstring prompt,
        jint    maxTokens)
{
    if (!g_model || !g_ctx) {
        return env->NewStringUTF("[Error: modelo no cargado]");
    }

    const char* promptCStr = env->GetStringUTFChars(prompt, nullptr);
    const struct llama_vocab * vocab = llama_model_get_vocab(g_model);

    const int nPromptTokens = -llama_tokenize(
            vocab, promptCStr, (int)strlen(promptCStr),
            nullptr, 0, true, true);

    std::vector<llama_token> promptTokens(nPromptTokens);
    llama_tokenize(vocab, promptCStr, (int)strlen(promptCStr),
                   promptTokens.data(), nPromptTokens, true, true);
    env->ReleaseStringUTFChars(prompt, promptCStr);

    llama_batch batch = llama_batch_get_one(promptTokens.data(),
                                            (int32_t)promptTokens.size());
    std::string result;
    int nDecoded = 0;

    while (nDecoded < maxTokens) {
        if (llama_decode(g_ctx, batch) != 0) {
            LOGE("Error en llama_decode");
            break;
        }

        llama_token newToken = llama_sampler_sample(g_sampler, g_ctx, -1);

        if (llama_vocab_is_eog(vocab, newToken)) break;

        char buf[256];
        int n = llama_token_to_piece(vocab, newToken, buf, sizeof(buf), 0, true);
        if (n > 0) result.append(buf, n);

        batch = llama_batch_get_one(&newToken, 1);
        ++nDecoded;
    }

    LOGI("Generados %d tokens", nDecoded);
    llama_memory_clear(llama_get_memory(g_ctx), true);   // limpiar KV-cache para la próxima llamada

    return env->NewStringUTF(result.c_str());
}


extern "C"
JNIEXPORT void JNICALL
Java_com_example_nanobendercpp_MainActivity_freeModel(
        JNIEnv* /* env */, jobject /* this */)
{
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_ctx)     { llama_free(g_ctx);              g_ctx     = nullptr; }
    if (g_model)   { llama_model_free(g_model);      g_model   = nullptr; }
    LOGI("Modelo liberado");
}
