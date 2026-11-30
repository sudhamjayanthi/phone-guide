#include <jni.h>
#include <whisper.h>
#include <algorithm>
#include <atomic>
#include <string>
#include <vector>

struct Voice {
    whisper_context * context;
    std::atomic<bool> cancelled{false};
};
extern "C" JNIEXPORT jlong JNICALL Java_app_phoneguide_OfflineVoice_load(JNIEnv *env, jobject, jstring path) {
    const char *value = env->GetStringUTFChars(path, nullptr);
    auto params = whisper_context_default_params();
    params.use_gpu = false;
    auto *context = whisper_init_from_file_with_params(value, params);
    env->ReleaseStringUTFChars(path, value);
    return context ? reinterpret_cast<jlong>(new Voice{context}) : 0;
}
extern "C" JNIEXPORT void JNICALL Java_app_phoneguide_OfflineVoice_cancel(JNIEnv *, jobject, jlong ptr) {
    if (ptr) reinterpret_cast<Voice *>(ptr)->cancelled.store(true);
}
extern "C" JNIEXPORT void JNICALL Java_app_phoneguide_OfflineVoice_free(JNIEnv *, jobject, jlong ptr) {
    if (!ptr) return;
    auto *voice = reinterpret_cast<Voice *>(ptr);
    whisper_free(voice->context);
    delete voice;
}
extern "C" JNIEXPORT jstring JNICALL Java_app_phoneguide_OfflineVoice_transcribe(JNIEnv *env, jobject, jlong ptr, jfloatArray samples, jstring language) {
    auto *voice = reinterpret_cast<Voice *>(ptr);
    if (!voice || voice->cancelled.load()) return env->NewStringUTF("");
    const int count = env->GetArrayLength(samples);
    std::vector<float> pcm(count);
    env->GetFloatArrayRegion(samples, 0, count, pcm.data());
    const char *lang = env->GetStringUTFChars(language, nullptr);
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = 4;
    params.language = lang;
    params.translate = false;
    params.no_context = true;
    params.no_timestamps = true;
    params.single_segment = true;
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.temperature = 0;
    params.temperature_inc = 0;
    params.max_tokens = 96;
    params.suppress_blank = true;
    params.abort_callback = [](void *data) { return static_cast<Voice *>(data)->cancelled.load(); };
    params.abort_callback_user_data = voice;
    std::string result;
    const int status = whisper_full(voice->context, params, pcm.data(), count);
    if (status == 0 && !voice->cancelled.load()) {
        for (int i = 0; i < whisper_full_n_segments(voice->context); ++i)
            result += whisper_full_get_segment_text(voice->context, i);
    }
    env->ReleaseStringUTFChars(language, lang);
    // JNI's modified UTF-8 cannot represent every transcript character. Decode with Java UTF-8.
    jbyteArray bytes = env->NewByteArray(result.size());
    env->SetByteArrayRegion(bytes, 0, result.size(), reinterpret_cast<const jbyte *>(result.data()));
    jclass stringClass = env->FindClass("java/lang/String");
    jmethodID constructor = env->GetMethodID(stringClass, "<init>", "([BLjava/lang/String;)V");
    jstring charset = env->NewStringUTF("UTF-8");
    return static_cast<jstring>(env->NewObject(stringClass, constructor, bytes, charset));
}
