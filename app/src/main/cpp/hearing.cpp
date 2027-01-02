#include <jni.h>
#include <sched.h>
#include <algorithm>
#include <cstdio>
#include <fstream>
#include <iterator>
#include <string>
#include <thread>
#include <vector>
#include "tinyasr.h"
#include "tinylid.h"

namespace {
std::string text(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

std::vector<uint8_t> file(const std::string& path) {
    std::ifstream in(path, std::ios::binary);
    return {std::istreambuf_iterator<char>(in), {}};
}

std::vector<float> samples(JNIEnv* env, jshortArray pcm) {
    const int n = std::min<int>(env->GetArrayLength(pcm), 16000 * 30);
    std::vector<jshort> data(n);
    env->GetShortArrayRegion(pcm, 0, n, data.data());
    std::vector<float> out(n);
    for (int i = 0; i < n; i++) out[i] = data[i] / 32768.f;
    std::fill(data.begin(), data.end(), 0);
    return out;
}

jbyteArray bytes(JNIEnv* env, const std::string& s) {
    auto out = env->NewByteArray(s.size());
    if (out) env->SetByteArrayRegion(out, 0, s.size(), reinterpret_cast<const jbyte*>(s.data()));
    return out;
}

/** Keeps this thread, and the helpers it starts, on the fast cores. The answer is how many there are. */
int fast_cores() {
    std::vector<int> speed;
    int best = 0;
    for (int n = 0; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE* f = fopen(path, "r");
        if (!f) break;
        int value = 0;
        if (fscanf(f, "%d", &value) != 1) value = 0;
        fclose(f);
        speed.push_back(value);
        best = std::max(best, value);
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    int fast = 0;
    for (size_t i = 0; i < speed.size(); i++)
        if (best > 0 && speed[i] * 10 >= best * 9) {
            CPU_SET(i, &set);
            fast++;
        }
    // A single prime core still leaves the work on one thread, as recommended.
    if (fast > 0) sched_setaffinity(0, sizeof set, &set);
    else fast = std::min(2u, std::max(1u, std::thread::hardware_concurrency() / 2));
    return std::min(fast, 4);
}
}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_dev_mufasaxz_freefall_PhoneEars_load(JNIEnv* env, jobject, jstring model, jstring voice) {
    char why[256] = "";
    auto* m = tinyasr_load_file(text(env, model).c_str(), text(env, voice).c_str(), why, sizeof why);
    if (m) tinyasr_set_threads(m, fast_cores());
    return reinterpret_cast<jlong>(m);
}

/** One JSON list of words per line. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_dev_mufasaxz_freefall_PhoneEars_decode(JNIEnv* env, jobject, jlong model, jstring language, jshortArray pcm, jstring hints) {
    char why[256] = "";
    auto* f = tinyasr_file_new(reinterpret_cast<tinyasr_models*>(model), text(env, language).c_str(), 0, why, sizeof why);
    if (!f) return nullptr;
    // The default of 1.5 writes an app into the silence after “Hey Blu”. This still helps a name that was said.
    tinyasr_file_set_context(f, text(env, hints).c_str(), nullptr, nullptr, .7f);
    auto audio = samples(env, pcm);
    tinyasr_file_push(f, audio.data(), audio.size());
    tinyasr_file_finish(f);
    std::string out;
    while (const char* piece = tinyasr_file_next(f)) out.append(piece).append("\n");
    tinyasr_file_free(f);
    std::fill(audio.begin(), audio.end(), 0.f);
    return bytes(env, out);
}

extern "C" JNIEXPORT void JNICALL
Java_dev_mufasaxz_freefall_PhoneEars_free(JNIEnv*, jobject, jlong model) {
    tinyasr_free(reinterpret_cast<tinyasr_models*>(model));
}

extern "C" JNIEXPORT jlong JNICALL
Java_dev_mufasaxz_freefall_PhoneEars_loadLanguages(JNIEnv* env, jobject, jstring model, jstring voice) {
    const auto data = file(text(env, model)), vad = file(text(env, voice));
    auto* m = tinylid_load(data.data(), data.size());
    if (m && tinylid_set_vad(m, vad.data(), vad.size()) != 0) {
        tinylid_free(m);
        return 0;
    }
    if (m) tinylid_set_threads(m, fast_cores());
    return reinterpret_cast<jlong>(m);
}

/** “hi 0.93”, or empty without speech. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_dev_mufasaxz_freefall_PhoneEars_language(JNIEnv* env, jobject, jlong model, jshortArray pcm, jstring among) {
    auto audio = samples(env, pcm);
    char code[32] = "";
    float sure = 0;
    const int found = tinylid_detect(reinterpret_cast<TinylidModel*>(model), audio.data(), audio.size(),
                                     text(env, among).c_str(), code, sizeof code, &sure);
    std::fill(audio.begin(), audio.end(), 0.f);
    char out[64] = "";
    if (found == 1) snprintf(out, sizeof out, "%s %.3f", code, sure);
    return bytes(env, out);
}

extern "C" JNIEXPORT void JNICALL
Java_dev_mufasaxz_freefall_PhoneEars_freeLanguages(JNIEnv*, jobject, jlong model) {
    tinylid_free(reinterpret_cast<TinylidModel*>(model));
}
