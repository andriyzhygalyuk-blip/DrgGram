#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>
#include "llama.h"

#define TAG "DrgAiLlama"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

namespace {
struct DrgLlamaHandle {
  llama_model *model = nullptr;
  llama_context *ctx = nullptr;
  int32_t n_batch = 128;
};

std::mutex g_err_mtx;
std::string g_last_error;
std::atomic<bool> g_abort(false);
std::atomic<bool> g_backend_inited(false);

void set_error(const std::string &e) {
  std::lock_guard<std::mutex> lk(g_err_mtx);
  g_last_error = e;
  LOGE("%s", e.c_str());
}

// Compute length of valid UTF-8 prefix (avoids splitting multi-byte Cyrillic across JNI NewStringUTF).
size_t valid_utf8_prefix_len(const std::string &s) {
  size_t i = 0, n = s.size();
  while (i < n) {
    unsigned char c = static_cast<unsigned char>(s[i]);
    size_t len = 1;
    if ((c & 0x80) == 0x00) len = 1;
    else if ((c & 0xE0) == 0xC0) len = 2;
    else if ((c & 0xF0) == 0xE0) len = 3;
    else if ((c & 0xF8) == 0xF0) len = 4;
    else { i++; continue; }
    if (i + len > n) break;
    i += len;
  }
  return i;
}

static bool abort_cb(void *) {
  return g_abort.load(std::memory_order_relaxed);
}

static jstring make_jstring_safe(JNIEnv *env, const std::string &utf8) {
  if (utf8.empty()) return env->NewStringUTF("");
  // Build UTF-16 string directly to be 100% immune to Android Modified UTF-8 issues with emojis/Cyrillic.
  std::vector<jchar> u16;
  u16.reserve(utf8.size());
  size_t i = 0, n = utf8.size();
  while (i < n) {
    unsigned char c = static_cast<unsigned char>(utf8[i]);
    uint32_t cp = 0;
    if (c < 0x80) { cp = c; i += 1; }
    else if ((c & 0xE0) == 0xC0 && i + 1 < n) {
      cp = ((c & 0x1F) << 6) | (static_cast<unsigned char>(utf8[i + 1]) & 0x3F);
      i += 2;
    } else if ((c & 0xF0) == 0xE0 && i + 2 < n) {
      cp = ((c & 0x0F) << 12) | ((static_cast<unsigned char>(utf8[i + 1]) & 0x3F) << 6) |
           (static_cast<unsigned char>(utf8[i + 2]) & 0x3F);
      i += 3;
    } else if ((c & 0xF8) == 0xF0 && i + 3 < n) {
      cp = ((c & 0x07) << 18) | ((static_cast<unsigned char>(utf8[i + 1]) & 0x3F) << 12) |
           ((static_cast<unsigned char>(utf8[i + 2]) & 0x3F) << 6) |
           (static_cast<unsigned char>(utf8[i + 3]) & 0x3F);
      i += 4;
    } else {
      i += 1;
      continue;
    }
    if (cp <= 0xFFFF) {
      u16.push_back(static_cast<jchar>(cp));
    } else if (cp <= 0x10FFFF) {
      cp -= 0x10000;
      u16.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
      u16.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
    }
  }
  return env->NewString(u16.data(), static_cast<jsize>(u16.size()));
}

static std::string jstring_to_utf8(JNIEnv *env, jstring js) {
  if (!js) return "";
  jsize len = env->GetStringLength(js);
  const jchar *chars = env->GetStringChars(js, nullptr);
  if (!chars) return "";
  std::string out;
  out.reserve(static_cast<size_t>(len) * 2);
  for (jsize i = 0; i < len; i++) {
    uint32_t cp = chars[i];
    if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < len) {
      uint32_t low = chars[i + 1];
      if (low >= 0xDC00 && low <= 0xDFFF) {
        cp = 0x10000 + (((cp - 0xD800) << 10) | (low - 0xDC00));
        i++;
      }
    }
    if (cp < 0x80) {
      out.push_back(static_cast<char>(cp));
    } else if (cp < 0x800) {
      out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
      out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else if (cp < 0x10000) {
      out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
      out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
      out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else {
      out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
      out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
      out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
      out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    }
  }
  env->ReleaseStringChars(js, chars);
  return out;
}
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_org_telegram_messenger_DrgAiEngine_nativeLoad(
    JNIEnv *env, jclass, jstring jpath, jint nCtx, jint nBatch, jint nThreads, jint kvType) {
  if (!g_backend_inited.exchange(true)) {
    llama_backend_init();
  }
  std::string path = jstring_to_utf8(env, jpath);
  if (path.empty()) {
    set_error("Empty model path");
    return 0;
  }

  llama_model_params mparams = llama_model_default_params();
  mparams.n_gpu_layers = 0;
  mparams.load_mode = LLAMA_LOAD_MODE_MMAP;
  mparams.lazy_mode = LLAMA_LAZY_MODE_OFF;

  LOGI("Loading model via mmap: %s (ctx=%d batch=%d threads=%d kv=%d)", path.c_str(), nCtx, nBatch, nThreads, kvType);
  llama_model *model = llama_model_load_from_file(path.c_str(), mparams);
  if (!model) {
    set_error("Failed to load GGUF model (mmap)");
    return 0;
  }

  llama_context_params cparams = llama_context_default_params();
  cparams.n_ctx = static_cast<uint32_t>(nCtx > 256 ? nCtx : 1024);
  cparams.n_batch = static_cast<uint32_t>(nBatch > 32 ? nBatch : 128);
  cparams.n_ubatch = cparams.n_batch;
  cparams.n_threads = nThreads > 0 ? nThreads : 2;
  cparams.n_threads_batch = cparams.n_threads;
  if (kvType == GGML_TYPE_Q8_0 || kvType == GGML_TYPE_Q4_0 || kvType == GGML_TYPE_F16) {
    cparams.type_k = static_cast<enum ggml_type>(kvType);
    cparams.type_v = static_cast<enum ggml_type>(kvType);
  }
  cparams.abort_callback = abort_cb;
  cparams.abort_callback_data = nullptr;
  cparams.no_perf = true;

  llama_context *ctx = llama_init_from_model(model, cparams);
  if (!ctx) {
    llama_model_free(model);
    set_error("Failed to create llama_context (not enough free RAM?)");
    return 0;
  }

  auto *h = new DrgLlamaHandle();
  h->model = model;
  h->ctx = ctx;
  h->n_batch = static_cast<int32_t>(cparams.n_batch);
  return reinterpret_cast<jlong>(h);
}

extern "C" JNIEXPORT void JNICALL
Java_org_telegram_messenger_DrgAiEngine_nativeAbort(JNIEnv *, jclass) {
  g_abort.store(true, std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_org_telegram_messenger_DrgAiEngine_nativeFree(JNIEnv *, jclass, jlong handle) {
  auto *h = reinterpret_cast<DrgLlamaHandle *>(handle);
  if (!h) return;
  if (h->ctx) llama_free(h->ctx);
  if (h->model) llama_model_free(h->model);
  delete h;
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_telegram_messenger_DrgAiEngine_nativeLastError(JNIEnv *env, jclass) {
  std::lock_guard<std::mutex> lk(g_err_mtx);
  return make_jstring_safe(env, g_last_error);
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_telegram_messenger_DrgAiEngine_nativeGenerate(
    JNIEnv *env, jclass, jlong handle, jstring jprompt, jstring jgrammar, jint maxTokens, jfloat temp, jobject callback) {
  g_abort.store(false, std::memory_order_relaxed);
  auto *h = reinterpret_cast<DrgLlamaHandle *>(handle);
  if (!h || !h->model || !h->ctx) {
    set_error("Model handle is null");
    return make_jstring_safe(env, "");
  }

  std::string prompt = jstring_to_utf8(env, jprompt);
  std::string grammar = jstring_to_utf8(env, jgrammar);
  const llama_vocab *vocab = llama_model_get_vocab(h->model);

  llama_memory_clear(llama_get_memory(h->ctx), false);

  int32_t max_prompt_toks = static_cast<int32_t>(prompt.size()) + 16;
  std::vector<llama_token> tokens(static_cast<size_t>(max_prompt_toks));
  int32_t n_prompt = llama_tokenize(
      vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
      tokens.data(), max_prompt_toks, true, true);
  if (n_prompt < 0) {
    tokens.resize(static_cast<size_t>(-n_prompt + 8));
    n_prompt = llama_tokenize(
        vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
        tokens.data(), static_cast<int32_t>(tokens.size()), true, true);
  }
  if (n_prompt <= 0) {
    set_error("Tokenization failed");
    return make_jstring_safe(env, "");
  }
  tokens.resize(static_cast<size_t>(n_prompt));

  jmethodID onTokenMid = nullptr;
  if (callback) {
    jclass cls = env->GetObjectClass(callback);
    if (cls) {
      onTokenMid = env->GetMethodID(cls, "onToken", "(Ljava/lang/String;)V");
      env->DeleteLocalRef(cls);
    }
  }

  // Decode prompt in batches and emit live progress back to Java.
  for (int32_t off = 0; off < n_prompt; off += h->n_batch) {
    if (g_abort.load(std::memory_order_relaxed)) {
      return make_jstring_safe(env, "");
    }
    int32_t chunk = std::min(h->n_batch, n_prompt - off);
    if (onTokenMid && callback) {
      std::string prog = "__PREFILL__:" + std::to_string(off + chunk) + "/" + std::to_string(n_prompt);
      jstring jp = make_jstring_safe(env, prog);
      env->CallVoidMethod(callback, onTokenMid, jp);
      env->DeleteLocalRef(jp);
      if (env->ExceptionCheck()) { env->ExceptionClear(); return make_jstring_safe(env, ""); }
    }
    llama_batch batch = llama_batch_get_one(tokens.data() + off, chunk);
    int32_t rc = llama_decode(h->ctx, batch);
    if (rc != 0) {
      set_error(rc == 2 ? "Aborted" : ("Prompt decode rc=" + std::to_string(rc)));
      return make_jstring_safe(env, "");
    }
  }

  llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
  if (!grammar.empty()) {
    // Only use grammar when explicitly requested; apply after top_k if stochastic to keep vocab scan fast.
    if (temp > 0.01f) {
      llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    }
    llama_sampler *gs = llama_sampler_init_grammar(vocab, grammar.c_str(), "root");
    if (gs) {
      llama_sampler_chain_add(smpl, gs);
    }
  }
  if (temp <= 0.01f) {
    llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
  } else {
    if (grammar.empty()) {
      llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    }
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.90f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(1337));
  }

  std::string fullOut;
  std::string pendingUtf8;
  char piece[256];
  int32_t limit = maxTokens > 0 ? maxTokens : 120;
  int braceDepth = 0;
  bool sawOpenBrace = false;
  bool inString = false;
  bool escaped = false;

  for (int32_t step = 0; step < limit; step++) {
    if (g_abort.load(std::memory_order_relaxed)) break;
    llama_token tok = llama_sampler_sample(smpl, h->ctx, -1);
    if (llama_vocab_is_eog(vocab, tok)) break;

    int32_t pn = llama_token_to_piece(vocab, tok, piece, sizeof(piece), 0, false);
    if (pn > 0) {
      fullOut.append(piece, static_cast<size_t>(pn));
      pendingUtf8.append(piece, static_cast<size_t>(pn));
      for (int32_t k = 0; k < pn; k++) {
        char ch = piece[k];
        if (inString) {
          if (escaped) escaped = false;
          else if (ch == '\\') escaped = true;
          else if (ch == '"') inString = false;
        } else {
          if (ch == '"') inString = true;
          else if (ch == '{') { braceDepth++; sawOpenBrace = true; }
          else if (ch == '}' && braceDepth > 0) braceDepth--;
        }
      }
      size_t okLen = valid_utf8_prefix_len(pendingUtf8);
      if (okLen > 0 && onTokenMid && callback) {
        std::string emit = pendingUtf8.substr(0, okLen);
        pendingUtf8.erase(0, okLen);
        jstring jt = make_jstring_safe(env, emit);
        env->CallVoidMethod(callback, onTokenMid, jt);
        env->DeleteLocalRef(jt);
        if (env->ExceptionCheck()) {
          env->ExceptionClear();
          break;
        }
      }
      if (sawOpenBrace && braceDepth == 0) break;
    }

    llama_batch nb = llama_batch_get_one(&tok, 1);
    int32_t rc = llama_decode(h->ctx, nb);
    if (rc != 0) break;
  }

  llama_sampler_free(smpl);
  return make_jstring_safe(env, fullOut);
}
