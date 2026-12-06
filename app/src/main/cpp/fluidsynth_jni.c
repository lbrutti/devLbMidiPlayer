// JNI bridge between dev.lb.midiplayer.audio.synth.FluidSynth and libfluidsynth.
//
// FluidSynth is used as a pure renderer: the app keeps its own AudioTrack thread and pulls
// audio with fluid_synth_write_float, so no FluidSynth audio driver is created.

#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <fluidsynth.h>

#define TAG "FluidSynthJNI"
#define ASSET_PREFIX "asset://"

typedef struct {
    fluid_settings_t *settings;
    fluid_synth_t *synth;
} Handle;

// The sfloader callbacks carry no user data, so the asset manager is process-global.
static AAssetManager *g_assets = NULL;
static jobject g_assets_ref = NULL;

// ---- SoundFont file callbacks: "asset://name" is read from the APK, anything else from disk ----

typedef struct {
    AAsset *asset;
    FILE *file;
} SfFile;

static void *sf_open(const char *filename) {
    SfFile *f = calloc(1, sizeof(SfFile));
    if (!f) return NULL;
    if (strncmp(filename, ASSET_PREFIX, strlen(ASSET_PREFIX)) == 0) {
        if (g_assets) f->asset = AAssetManager_open(g_assets, filename + strlen(ASSET_PREFIX), AASSET_MODE_RANDOM);
    } else {
        f->file = fopen(filename, "rb");
    }
    if (!f->asset && !f->file) {
        free(f);
        return NULL;
    }
    return f;
}

static int sf_read(void *buf, fluid_long_long_t count, void *handle) {
    SfFile *f = handle;
    char *dst = buf;
    while (count > 0) {
        size_t chunk = count > 0x7fffffff ? 0x7fffffff : (size_t) count;
        long n = f->asset ? AAsset_read(f->asset, dst, chunk) : (long) fread(dst, 1, chunk, f->file);
        if (n <= 0) return FLUID_FAILED;
        dst += n;
        count -= n;
    }
    return FLUID_OK;
}

static int sf_seek(void *handle, fluid_long_long_t offset, int origin) {
    SfFile *f = handle;
    if (f->asset) return AAsset_seek64(f->asset, offset, origin) < 0 ? FLUID_FAILED : FLUID_OK;
    return fseeko(f->file, (off_t) offset, origin) == 0 ? FLUID_OK : FLUID_FAILED;
}

static fluid_long_long_t sf_tell(void *handle) {
    SfFile *f = handle;
    if (f->asset) return AAsset_getLength64(f->asset) - AAsset_getRemainingLength64(f->asset);
    return ftello(f->file);
}

static int sf_close(void *handle) {
    SfFile *f = handle;
    if (f->asset) AAsset_close(f->asset);
    if (f->file) fclose(f->file);
    free(f);
    return FLUID_OK;
}

#define H(ptr) ((Handle *) (intptr_t) (ptr))

JNIEXPORT jlong JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeCreate(JNIEnv *env, jclass clazz,
                                                           jint sample_rate, jint channels,
                                                           jfloat gain, jint polyphony) {
    Handle *h = calloc(1, sizeof(Handle));
    if (!h) return 0;
    h->settings = new_fluid_settings();
    fluid_settings_setnum(h->settings, "synth.sample-rate", (double) sample_rate);
    fluid_settings_setint(h->settings, "synth.midi-channels", channels);
    fluid_settings_setnum(h->settings, "synth.gain", gain);
    fluid_settings_setint(h->settings, "synth.polyphony", polyphony);
    fluid_settings_setint(h->settings, "synth.reverb.active", 1);
    fluid_settings_setint(h->settings, "synth.chorus.active", 1);
    h->synth = new_fluid_synth(h->settings);
    if (!h->synth) {
        delete_fluid_settings(h->settings);
        free(h);
        return 0;
    }
    fluid_sfloader_t *loader = new_fluid_defsfloader(h->settings);
    if (loader) {
        fluid_sfloader_set_callbacks(loader, sf_open, sf_read, sf_seek, sf_tell, sf_close);
        fluid_synth_add_sfloader(h->synth, loader);
    }
    return (jlong) (intptr_t) h;
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeSetAssetManager(JNIEnv *env, jclass clazz, jobject asset_manager) {
    if (g_assets_ref) (*env)->DeleteGlobalRef(env, g_assets_ref);
    g_assets_ref = (*env)->NewGlobalRef(env, asset_manager);
    g_assets = AAssetManager_fromJava(env, g_assets_ref);
}

JNIEXPORT jint JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeLoadSoundFont(JNIEnv *env, jclass clazz, jlong ptr, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, NULL);
    int id = fluid_synth_sfload(H(ptr)->synth, p, 1);
    if (id == FLUID_FAILED) __android_log_print(ANDROID_LOG_ERROR, TAG, "Could not load SoundFont %s", p);
    (*env)->ReleaseStringUTFChars(env, path, p);
    return id;
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeNoteOn(JNIEnv *env, jclass clazz, jlong ptr, jint ch, jint key, jint vel) {
    fluid_synth_noteon(H(ptr)->synth, ch, key, vel);
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeNoteOff(JNIEnv *env, jclass clazz, jlong ptr, jint ch, jint key) {
    fluid_synth_noteoff(H(ptr)->synth, ch, key);
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeControlChange(JNIEnv *env, jclass clazz, jlong ptr, jint ch, jint cc, jint value) {
    fluid_synth_cc(H(ptr)->synth, ch, cc, value);
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativePitchBend(JNIEnv *env, jclass clazz, jlong ptr, jint ch, jint value) {
    fluid_synth_pitch_bend(H(ptr)->synth, ch, value);
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeProgramChange(JNIEnv *env, jclass clazz, jlong ptr, jint ch, jint program) {
    fluid_synth_program_change(H(ptr)->synth, ch, program);
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeSetDrumChannel(JNIEnv *env, jclass clazz, jlong ptr, jint ch, jboolean drum) {
    fluid_synth_set_channel_type(H(ptr)->synth, ch, drum ? CHANNEL_TYPE_DRUM : CHANNEL_TYPE_MELODIC);
    fluid_synth_bank_select(H(ptr)->synth, ch, drum ? 128 : 0);
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeAllNotesOff(JNIEnv *env, jclass clazz, jlong ptr) {
    fluid_synth_t *s = H(ptr)->synth;
    int n = fluid_synth_count_midi_channels(s);
    for (int ch = 0; ch < n; ch++) fluid_synth_cc(s, ch, 64, 0); // release the sustain pedal
    fluid_synth_all_notes_off(s, -1);                            // notes fade with their release envelope
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeRender(JNIEnv *env, jclass clazz, jlong ptr, jfloatArray buffer, jint frames) {
    float *buf = (*env)->GetPrimitiveArrayCritical(env, buffer, NULL);
    if (!buf) return;
    fluid_synth_write_float(H(ptr)->synth, frames, buf, 0, 2, buf, 1, 2);
    (*env)->ReleasePrimitiveArrayCritical(env, buffer, buf, 0);
}

JNIEXPORT void JNICALL
Java_dev_lb_midiplayer_audio_synth_FluidSynth_nativeDestroy(JNIEnv *env, jclass clazz, jlong ptr) {
    Handle *h = H(ptr);
    if (!h) return;
    delete_fluid_synth(h->synth);
    delete_fluid_settings(h->settings);
    free(h);
}
