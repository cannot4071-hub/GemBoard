/* The app's setup screen, built from C to look like App Drawer's Dock Settings: centred
 * text, the old grey buttons, and ON/OFF sliders with a red or green lock light. */
#include <jni.h>
#include <stdarg.h>
#include <stdio.h>

/* As in SetupActivity. A lock light's id is LOCK plus its switch's id. */
enum { ENABLE = 1, CHOOSE, SUJETA, GLOW, CLIPBOARD, WIPE, DOCK, INFO, SECURE, ARROWS, SIZE, RETRO, SLIDE, SLIDE_INFO, MEMORY, LOCK = 100 };
enum { LEFT = 3, CENTER_VERTICAL = 16, CENTER_HORIZONTAL = 1, CENTER = 17 };    /* Gravity */

static JNIEnv *env;                     /* main thread, valid during setupScreen only */
static jobject activity, page;
static float dp;
static jint switched, held_still;       /* bit n: switch n is on, is locked */

static jobject create(const char *name, const char *signature, ...) {
    jclass c = (*env)->FindClass(env, name);
    va_list args;
    va_start(args, signature);
    jobject o = (*env)->NewObjectV(env, c, (*env)->GetMethodID(env, c, "<init>", signature), args);
    va_end(args);
    (*env)->DeleteLocalRef(env, c);
    return o;
}

static void call(jobject o, const char *name, const char *signature, ...) {
    jclass c = (*env)->GetObjectClass(env, o);
    va_list args;
    va_start(args, signature);
    (*env)->CallVoidMethodV(env, o, (*env)->GetMethodID(env, c, name, signature), args);
    va_end(args);
    (*env)->DeleteLocalRef(env, c);
}

static jobject widget(const char *name) {
    return create(name, "(Landroid/content/Context;)V", activity);
}

static void label(jobject view, const char *method, const char *utf) {
    jstring s = (*env)->NewStringUTF(env, utf);
    call(view, method, "(Ljava/lang/CharSequence;)V", s);
    (*env)->DeleteLocalRef(env, s);
}

static int px(int v) { return (int) (v * dp); }

/* Adds a view to a row or column; weight > 0 shares out the leftover width. */
static void put(jobject parent, jobject view, int width, int height, float weight) {
    jobject size = create("android/widget/LinearLayout$LayoutParams", "(IIF)V",
                          width, height, weight);
    call(parent, "addView", "(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V",
         view, size);
    (*env)->DeleteLocalRef(env, size);
}

static void clickable(jobject view, int id) {
    call(view, "setId", "(I)V", id);
    call(view, "setOnClickListener", "(Landroid/view/View$OnClickListener;)V", activity);
}

/* White centred text with App Drawer's spacing. */
static jobject text(const char *s, double size) {
    jobject t = widget("android/widget/TextView");
    label(t, "setText", s);
    call(t, "setTextSize", "(F)V", size);
    call(t, "setTextColor", "(I)V", (int) 0xffffffff);
    call(t, "setGravity", "(I)V", CENTER);
    call(t, "setPadding", "(IIII)V", px(12), px(8), px(12), px(8));
    return t;
}

/* The theme's own button, only as wide as its words. */
static void button(int id, const char *s) {
    jobject b = widget("android/widget/Button");
    label(b, "setText", s);
    call(b, "setAllCaps", "(Z)V", JNI_FALSE);
    clickable(b, id);
    put(page, b, -2, -2, 0);
}

/* The red or green light that locks a slider. */
static void lock_light(int id, jobject bar, int locked, jobject line) {
    jobject led = widget("app/mrgemstar/keys/LockLed");
    call(led, "show", "(Z)V", locked);
    call(led, "setTag", "(Ljava/lang/Object;)V", bar);
    clickable(led, LOCK + id);
    put(line, led, px(48), -2, 0);
    (*env)->DeleteLocalRef(env, led);
}

/* A slider with its ON/OFF or percentage beside it. */
static jobject slider(int id, const char *title, int max, int at, jobject state) {
    int locked = (held_still >> id) & 1;
    jobject bar = widget("android/widget/SeekBar");
    call(bar, "setMax", "(I)V", max);
    call(bar, "setProgress", "(I)V", at);
    call(bar, "setPadding", "(IIII)V", px(16), px(12), px(16), px(12));
    call(bar, "setId", "(I)V", id);
    call(bar, "setTag", "(Ljava/lang/Object;)V", state);
    call(bar, "setEnabled", "(Z)V", !locked);
    label(bar, "setContentDescription", title);
    call(bar, "setOnSeekBarChangeListener",
         "(Landroid/widget/SeekBar$OnSeekBarChangeListener;)V", activity);
    return bar;
}

/* Key height, 100% to 200% in steps of 10. The title has its own line: room to drag. */
static void key_height(int percent) {
    const char *title = "Keyboard key height";
    jobject name = text(title, 16);
    call(name, "setGravity", "(I)V", LEFT);
    call(name, "setPadding", "(IIII)V", px(12), px(24), px(12), 0);
    put(page, name, -1, -2, 0);

    char now[8];
    snprintf(now, sizeof now, "%d%%", percent);
    jobject line = widget("android/widget/LinearLayout");
    call(line, "setGravity", "(I)V", CENTER_VERTICAL);
    jobject state = text(now, 16);
    jobject bar = slider(SIZE, title, 10, (percent - 100) / 10, state);
    put(line, bar, 0, -2, 1);
    put(line, state, px(72), -2, 0);
    lock_light(SIZE, bar, (held_still >> SIZE) & 1, line);
    put(page, line, -1, -2, 0);

    (*env)->DeleteLocalRef(env, line);
    (*env)->DeleteLocalRef(env, name);
    (*env)->DeleteLocalRef(env, state);
    (*env)->DeleteLocalRef(env, bar);
}

/* Title, optional info sign (info is its id, or 0), two-position slider, ON or OFF, lock light. */
static void on_off(int id, const char *title, int info) {
    int on = (switched >> id) & 1, locked = (held_still >> id) & 1;
    jobject line = widget("android/widget/LinearLayout");
    call(line, "setGravity", "(I)V", CENTER_VERTICAL);
    call(line, "setPadding", "(IIII)V", 0, px(16), 0, 0);

    jobject name = text(title, 16);
    call(name, "setGravity", "(I)V", LEFT);
    put(line, name, 0, -2, 1);
    if (info) {
        jobject i = text("\xe2\x93\x98" /* circled i */, 22);
        call(i, "setPadding", "(IIII)V", 0, 0, 0, 0);
        label(i, "setContentDescription",
              info == SLIDE_INFO ? "About slide to correct" : "About Smart Dock layout");
        clickable(i, info);
        put(line, i, px(36), px(48), 0);
    }

    jobject state = text(on ? "ON" : "OFF", 16);
    jobject bar = slider(id, title, 1, on, state);
    put(line, bar, px(96), -2, 0);
    put(line, state, px(56), -2, 0);
    lock_light(id, bar, locked, line);
    put(page, line, -1, -2, 0);

    (*env)->DeleteLocalRef(env, line);
    (*env)->DeleteLocalRef(env, name);
    (*env)->DeleteLocalRef(env, state);
    (*env)->DeleteLocalRef(env, bar);
}

static float density(void) {
    jclass c = (*env)->GetObjectClass(env, activity);
    jobject res = (*env)->CallObjectMethod(env, activity, (*env)->GetMethodID(env, c,
            "getResources", "()Landroid/content/res/Resources;"));
    jclass r = (*env)->GetObjectClass(env, res);
    jobject metrics = (*env)->CallObjectMethod(env, res, (*env)->GetMethodID(env, r,
            "getDisplayMetrics", "()Landroid/util/DisplayMetrics;"));
    jclass m = (*env)->GetObjectClass(env, metrics);
    return (*env)->GetFloatField(env, metrics, (*env)->GetFieldID(env, m, "density", "F"));
}

JNIEXPORT jobject JNICALL Java_app_mrgemstar_keys_Native_setupScreen(JNIEnv *e, jclass cls,
        jobject owner, jint on, jint locked, jint size) {
    env = e;
    activity = owner;
    switched = on;
    held_still = locked;
    dp = density();
    page = widget("android/widget/LinearLayout");
    call(page, "setOrientation", "(I)V", 1 /* vertical */);
    call(page, "setGravity", "(I)V", CENTER_HORIZONTAL);

    put(page, text("GemBoard", 18), -2, -2, 0);
    button(ENABLE, "1. Turn on GemBoard");
    button(CHOOSE, "2. Make it your keyboard");
    jobject field = widget("android/widget/EditText");
    label(field, "setHint", "Type here to try it");
    put(page, field, -1, -2, 0);
    on_off(SUJETA, "Use Sujeta font", 0);
    on_off(GLOW, "Keys glow when pressed", 0);
    on_off(RETRO, "Retro theme", 0);
    key_height(size);
    on_off(SLIDE, "Slide to correct", SLIDE_INFO);
    on_off(ARROWS, "Arrow keys row", 0);
    on_off(DOCK, "Use normal layout thru Smart Dock", INFO);
    on_off(MEMORY, "DRAM usage counter", 0);
    on_off(SECURE, "Block screenshots while the keyboard is open", 0);
    on_off(CLIPBOARD, "Clipboard history", 0);
    put(page, text("Recent clips stay in memory and are deleted after 1 hour. "
                   "Clips you lock are saved on this phone until you unlock them.", 12), -1, -2, 0);
    button(WIPE, "Wipe recent clips (locked ones stay)");
    put(page, text("No internet permission. No dictionary, no learning, no analytics. "
                   "Only clips you lock are saved.", 12), -1, -2, 0);

    jobject scroll = widget("android/widget/ScrollView");
    call(scroll, "setFitsSystemWindows", "(Z)V", JNI_TRUE);
    call(scroll, "setFillViewport", "(Z)V", JNI_TRUE);
    call(scroll, "addView", "(Landroid/view/View;)V", page);
    return scroll;
}
