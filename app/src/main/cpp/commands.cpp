#include <jni.h>
#include <string>
#include <vector>
#include <algorithm>
#include "whisper.h"

extern "C" JNIEXPORT jlong JNICALL
Java_dev_mufasaxz_freefall_CommandModel_load(JNIEnv* env, jobject, jstring path) {
    const char* file = env->GetStringUTFChars(path, nullptr);
    if (!file) return 0;
    auto cfg = whisper_context_default_params();
    cfg.use_gpu = false;
    auto* model = whisper_init_from_file_with_params(file, cfg);
    env->ReleaseStringUTFChars(path, file);
    return reinterpret_cast<jlong>(model);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_dev_mufasaxz_freefall_CommandModel_decode(JNIEnv* env, jobject, jlong address, jshortArray pcm) {
    auto* model = reinterpret_cast<whisper_context*>(address);
    const int n = env->GetArrayLength(pcm);
    if (!model || n < 4800 || n > 16000 * 16) return nullptr;
    std::vector<jshort> data(n);
    env->GetShortArrayRegion(pcm, 0, n, data.data());
    std::vector<float> samples(n);
    for (int i = 0; i < n; i++) samples[i] = data[i] / 32768.f;
    auto p = whisper_full_default_params(n >= 32000 ? WHISPER_SAMPLING_BEAM_SEARCH : WHISPER_SAMPLING_GREEDY);
    p.n_threads = 3;
    p.language = "en";
    p.initial_prompt = "Hey Freefall. Hey Blu. WhatsApp, Telegram, YouTube, PhonePe, Google Pay, FocusForge, BitChord, Termius. Cricket, Mumbai, Delhi. Camera, click a pic, selfie, picture, group chat, message. Draw a heart, smiley, cat or whale on my screen. Sketch.";
    p.no_context = true;
    p.no_timestamps = true;
    p.single_segment = true;
    p.suppress_nst = true;
    p.print_progress = p.print_realtime = p.print_timestamps = false;
    p.temperature_inc = 0;
    p.beam_search.beam_size = 3;
    p.greedy.best_of = 1;
    p.max_tokens = std::min(144, 18 + n / 2000);
    p.audio_ctx = std::min(1500, std::max(320, n / 320 + 160));
    if (whisper_full(model, p, samples.data(), n) != 0) return nullptr;
    std::string text;
    for (int i = 0; i < whisper_full_n_segments(model); i++) {
        if (whisper_full_get_segment_no_speech_prob(model, i) < .7f)
            text += whisper_full_get_segment_text(model, i);
    }
    auto result = env->NewByteArray(text.size());
    if (result) env->SetByteArrayRegion(result, 0, text.size(), reinterpret_cast<const jbyte*>(text.data()));
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_dev_mufasaxz_freefall_CommandModel_free(JNIEnv*, jobject, jlong address) {
    if (address) whisper_free(reinterpret_cast<whisper_context*>(address));
}
