/* The app's setup screen: one scrolling column of real Android widgets, built from C.
 * Each row takes its own height and long text wraps, so nothing can overlap. */
#include <jni.h>
#include <stdarg.h>

enum { ENABLE = 1, CHOOSE, SUJETA, GLOW, CLIPBOARD, WIPE };    /* as in SetupActivity */

static JNIEnv *env;                     /* main thread, valid during setupScreen only */
static jobject activity, page;
static float dp;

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

static void label(jobject view, const char *method, const char *ascii) {
    jstring s = (*env)->NewStringUTF(env, ascii);
    call(view, method, "(Ljava/lang/CharSequence;)V", s);
    (*env)->DeleteLocalRef(env, s);
}

/* Full width, natural height, with a margin in dp. */
static void add(jobject view) {
    jobject size = create("android/widget/LinearLayout$LayoutParams", "(II)V", -1, -2);
    int m = (int) (6 * dp);
    call(size, "setMargins", "(IIII)V", m, m, m, m);
    call(page, "addView", "(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V",
         view, size);
    (*env)->DeleteLocalRef(env, size);
}

static void clickable(jobject view, int id) {
    call(view, "setId", "(I)V", id);
    call(view, "setOnClickListener", "(Landroid/view/View$OnClickListener;)V", activity);
}

static jobject shade(int top, int bottom) {
    jclass c = (*env)->FindClass(env, "android/graphics/drawable/GradientDrawable$Orientation");
    jobject down = (*env)->GetStaticObjectField(env, c, (*env)->GetStaticFieldID(env, c,
            "TOP_BOTTOM", "Landroid/graphics/drawable/GradientDrawable$Orientation;"));
    jintArray colors = (*env)->NewIntArray(env, 2);
    const jint both[2] = { top, bottom };
    (*env)->SetIntArrayRegion(env, colors, 0, 2, both);
    return create("android/graphics/drawable/GradientDrawable",
                  "(Landroid/graphics/drawable/GradientDrawable$Orientation;[I)V", down, colors);
}

static void state(jobject list, int attribute, jobject drawable) {
    jintArray when = (*env)->NewIntArray(env, attribute ? 1 : 0);
    if (attribute) (*env)->SetIntArrayRegion(env, when, 0, 1, (const jint *) &attribute);
    call(list, "addState", "([ILandroid/graphics/drawable/Drawable;)V", when, drawable);
}

/* The same square grey button, glowing yellow, as on the keyboard. */
static void button(int id, const char *s) {
    jobject b = widget("android/widget/Button");
    jobject face = create("android/graphics/drawable/StateListDrawable", "()V");
    state(face, 0x010100a7 /* android.R.attr.state_pressed */,
          shade((int) 0xffffec5a, (int) 0xffffb000));
    state(face, 0, shade((int) 0xfffafafa, (int) 0xffaaaaaa));
    call(b, "setBackground", "(Landroid/graphics/drawable/Drawable;)V", face);
    call(b, "setTextColor", "(I)V", (int) 0xff000000);
    call(b, "setAllCaps", "(Z)V", JNI_FALSE);
    call(b, "setMinHeight", "(I)V", (int) (48 * dp));
    label(b, "setText", s);
    clickable(b, id);
    add(b);
}

/* The classic check box of the app's Theme.Black. */
static void checkbox(int id, const char *s, jboolean on) {
    jobject b = widget("android/widget/CheckBox");
    label(b, "setText", s);
    call(b, "setTextColor", "(I)V", (int) 0xffffffff);
    call(b, "setTextSize", "(F)V", 18.0);
    call(b, "setMinHeight", "(I)V", (int) (48 * dp));
    call(b, "setChecked", "(Z)V", on);
    clickable(b, id);
    add(b);
}

static void caption(const char *s) {
    jobject t = widget("android/widget/TextView");
    label(t, "setText", s);
    call(t, "setTextColor", "(I)V", (int) 0xffcccccc);
    add(t);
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
        jobject owner, jboolean sujeta, jboolean glow, jboolean clipboard) {
    env = e;
    activity = owner;
    dp = density();
    page = widget("android/widget/LinearLayout");
    call(page, "setOrientation", "(I)V", 1 /* vertical */);

    button(ENABLE, "1. Turn on GemBoard");
    button(CHOOSE, "2. Make it your keyboard");
    jobject field = widget("android/widget/EditText");
    label(field, "setHint", "Type here to try it");
    add(field);
    checkbox(SUJETA, "Use Sujeta font", sujeta);
    checkbox(GLOW, "Keys glow when pressed", glow);
    checkbox(CLIPBOARD, "Clipboard history", clipboard);
    caption("Recent clips stay in memory and are deleted after 1 hour. "
            "Clips you lock are saved on this phone until you unlock them.");
    button(WIPE, "Wipe recent clips (locked ones stay)");
    caption("No internet permission. No dictionary, no learning, no analytics. "
            "Only clips you lock are saved.");

    jobject scroll = widget("android/widget/ScrollView");
    call(scroll, "setFitsSystemWindows", "(Z)V", JNI_TRUE);
    call(scroll, "setBackground", "(Landroid/graphics/drawable/Drawable;)V",
         create("app/mrgemstar/keys/GlossDrawable", "()V"));
    call(scroll, "addView", "(Landroid/view/View;)V", page);
    return scroll;
}
