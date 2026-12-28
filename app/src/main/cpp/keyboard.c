/* GemBoard's core: panels, shuffled layouts, touches, drawing and clipboard history.
 * Everything is static storage (no malloc). Called from the main thread only. */
#include <ctype.h>
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#define FN(ret, name) JNIEXPORT ret JNICALL Java_app_mrgemstar_keys_Native_##name
#define COUNT(a) ((int) (sizeof(a) / sizeof((a)[0])))

enum { ABC, SYM, SYM2, NUM, EDIT, EMOJI, CLIP };
/* Negative codes are commands. Keep in step with Native.java. */
enum { SHIFT = -1, DEL = -2, ENTER = -3, PANEL = -10, LEFT = -20, RIGHT, UP, DOWN, HOME, END,
       SELECT, SELALL, CUT, COPY, PASTE, WIPE = -31, CLIP0 = -100 };
enum { DIGITS, LETTERS, MARKS1, MARKS2, GROUPS, FIXED = -1 };

#define MAX_KEYS 48
#define CLIPS 8
#define CLIP_MAX 2000
#define CLIP_LIFE (60 * 60 * 1000LL)    /* one hour */

typedef struct {
    float l, t, r, b;
    int code, group, slot, len;
    jchar label[24];
} Key;

static const char *const ORDER[GROUPS] = {
    "1234567890", "qwertyuiopasdfghjklzxcvbnm",
    "@#$_&-+()/*\"':;!?,.=%<>\\", "~`|^{}[]" };
static char set[GROUPS][27];
static Key keys[MAX_KEYS];
static int nkeys, panel, shift, selecting;
static int held[10];                    /* key index + 1 under each pointer */
static float width, height, dp = 1;
static int64_t shuffled_at;

static struct { jchar text[CLIP_MAX]; int len; int64_t at; } clips[CLIPS];
static int nclips;

static int64_t now(clockid_t clock) {
    struct timespec t;
    clock_gettime(clock, &t);
    return t.tv_sec * 1000LL + t.tv_nsec / 1000000;
}

static void shuffle_group(int g) {
    for (uint32_t i = (uint32_t) strlen(set[g]) - 1; i > 0; i--) {
        uint32_t j = arc4random_uniform(i + 1);
        char c = set[g][i];
        set[g][i] = set[g][j];
        set[g][j] = c;
    }
}

/* ---- clipboard: RAM only, never written to storage ---- */

static void wipe(int from) {
    for (int i = from; i < nclips; i++) memset(&clips[i], 0, sizeof clips[i]);
    nclips = from;
}

static void expire(void) {
    int64_t t = now(CLOCK_BOOTTIME);
    for (int i = 0; i < nclips; i++)
        if (t - clips[i].at > CLIP_LIFE) { wipe(i); break; }    /* newest first */
}

/* ---- layout ---- */

/* Appends a key covering [x, x + w) tenths of the given row (row 0 is the toolbar). */
static Key *add(int row, float x, float w, int code) {
    Key *k = &keys[nkeys++];
    float unit = width / 10, top = row ? (36 + 44 * (row - 1)) * dp : 0;
    k->l = x * unit + 2 * dp;
    k->r = (x + w) * unit - 2 * dp;
    k->t = top + 3 * dp;
    k->b = top + (row ? 44 : 36) * dp - 3 * dp;
    k->code = code;
    k->group = FIXED;
    k->slot = -1;
    k->len = 0;
    return k;
}

static void text(Key *k, const char *ascii) {
    for (k->len = 0; ascii[k->len]; k->len++) k->label[k->len] = (jchar) ascii[k->len];
}

static void glyph(Key *k, int cp) {
    k->len = 0;
    if (cp > 0xffff) {
        k->label[k->len++] = (jchar) (0xd800 + ((cp - 0x10000) >> 10));
        cp = 0xdc00 + ((cp - 0x10000) & 0x3ff);
    }
    k->label[k->len++] = (jchar) cp;
}

static void word(int row, float x, float w, int code, const char *s) { text(add(row, x, w, code), s); }
static void sign(int row, float x, float w, int code, int cp) { glyph(add(row, x, w, code), cp); }
static void chr(int row, float x, float w, int cp) { sign(row, x, w, cp, cp); }

/* A run of shuffled characters. */
static void run(int row, float x, float w, int group, int from, int n) {
    static const int BASE[GROUPS] = { 0, 10, 36, 60 };
    for (int i = 0; i < n; i++) {
        int c = set[group][from + i];
        if (group == LETTERS && shift) c -= 32;
        Key *k = add(row, x + i * w, w, c);
        glyph(k, c);
        k->group = group;
        k->slot = BASE[group] + from + i;
    }
}

static void bottom(int left, const char *label) {
    word(5, 0, 1.6f, left, label);
    chr(5, 1.6f, 1, ',');
    word(5, 2.6f, 4.2f, ' ', "Space");
    chr(5, 6.8f, 1, '.');
    word(5, 7.8f, 2.2f, ENTER, "Enter");
}

static void build(void) {
    nkeys = 0;
    word(0, 0, 2, PANEL - ABC, "ABC");
    word(0, 2, 2, PANEL - NUM, "123");
    word(0, 4, 2, PANEL - EDIT, "Edit");
    word(0, 6, 2, PANEL - CLIP, "Clip");
    sign(0, 8, 2, PANEL - EMOJI, 0x263a);

    if (panel == ABC) {
        run(1, 0, 1, DIGITS, 0, 10);
        run(2, 0, 1, LETTERS, 0, 10);
        run(3, .5f, 1, LETTERS, 10, 9);
        word(4, 0, 1.5f, SHIFT, shift == 2 ? "CAPS" : shift ? "SHIFT" : "Shift");
        run(4, 1.5f, 1, LETTERS, 19, 7);
        sign(4, 8.5f, 1.5f, DEL, 0x232b);
        bottom(PANEL - SYM, "?123");
    } else if (panel == SYM) {
        run(1, 0, 1, DIGITS, 0, 10);
        run(2, 0, 1, MARKS1, 0, 10);
        run(3, 0, 1, MARKS1, 10, 10);
        word(4, 0, 1.5f, PANEL - SYM2, "=\\<");
        run(4, 1.5f, 1.75f, MARKS1, 20, 4);
        sign(4, 8.5f, 1.5f, DEL, 0x232b);
        bottom(PANEL - ABC, "ABC");
    } else if (panel == SYM2) {
        run(2, 1, 2, MARKS2, 0, 4);
        run(3, 1, 2, MARKS2, 4, 4);
        word(4, 0, 1.5f, PANEL - SYM, "?123");
        sign(4, 8.5f, 1.5f, DEL, 0x232b);
        bottom(PANEL - ABC, "ABC");
    } else if (panel == NUM) {
        for (int i = 0; i < 9; i++) run(1 + i / 3, 2 + i % 3 * 2, 2, DIGITS, i, 1);
        run(4, 4, 2, DIGITS, 9, 1);
        chr(4, 2, 2, ',');
        chr(4, 6, 2, '.');
        chr(1, 0, 2, '+');
        chr(2, 0, 2, '-');
        chr(3, 0, 2, '*');
        chr(4, 0, 2, '/');
        sign(1, 8, 2, DEL, 0x232b);
        chr(2, 8, 2, '#');
        chr(3, 8, 2, '=');
        word(4, 8, 2, ENTER, "Enter");
        word(5, 0, 3, PANEL - ABC, "ABC");
        word(5, 3, 7, ' ', "Space");
    } else if (panel == EDIT) {
        word(1, 0, 3.3f, SELALL, "Select all");
        word(1, 3.3f, 3.4f, SELECT, selecting ? "SELECTING" : "Select");
        word(1, 6.7f, 3.3f, CUT, "Cut");
        word(2, 0, 3.3f, HOME, "Home");
        sign(2, 3.3f, 3.4f, UP, 0x2191);
        word(2, 6.7f, 3.3f, COPY, "Copy");
        sign(3, 0, 3.3f, LEFT, 0x2190);
        sign(3, 3.3f, 3.4f, DOWN, 0x2193);
        sign(3, 6.7f, 3.3f, RIGHT, 0x2192);
        word(4, 0, 3.3f, END, "End");
        word(4, 3.3f, 3.4f, PASTE, "Paste");
        sign(4, 6.7f, 3.3f, DEL, 0x232b);
        bottom(PANEL - ABC, "ABC");
    } else if (panel == EMOJI) {
        static const int E[] = {
            0x1f600, 0x1f602, 0x1f60a, 0x1f60d, 0x1f618, 0x1f60e, 0x1f609, 0x1f61c,
            0x1f622, 0x1f62d, 0x1f621, 0x1f631, 0x1f634, 0x1f612, 0x1f60f, 0x1f637,
            0x1f44d, 0x1f44e, 0x1f44c, 0x1f44f, 0x1f64f, 0x1f4aa, 0x1f44b, 0x270c,
            0x2764, 0x1f494, 0x1f525, 0x2b50, 0x1f389, 0x1f381, 0x1f480, 0x1f4af };
        for (int i = 0; i < COUNT(E); i++) chr(1 + i / 8, i % 8 * 1.25f, 1.25f, E[i]);
        word(5, 0, 2, PANEL - ABC, "ABC");
        word(5, 2, 6, ' ', "Space");
        sign(5, 8, 2, DEL, 0x232b);
    } else {
        expire();
        for (int i = 0; i < nclips; i++) {
            Key *k = add(1 + i / 2, i % 2 * 5, 5, CLIP0 - i);
            int n = clips[i].len > 18 ? 18 : clips[i].len;
            if (n < clips[i].len && (clips[i].text[n - 1] & 0xfc00) == 0xd800) n--;
            for (k->len = 0; k->len < n; k->len++) {
                jchar c = clips[i].text[k->len];
                k->label[k->len] = c < 32 ? ' ' : c;
            }
        }
        if (!nclips) word(2, 1, 8, 0, "Clipboard is empty");
        word(5, 0, 2, PANEL - ABC, "ABC");
        word(5, 2, 6, WIPE, "Wipe history");
        sign(5, 8, 2, DEL, 0x232b);
    }
}

static void open_panel(int p) {
    panel = p;
    selecting = 0;
    memset(held, 0, sizeof held);
    for (int g = 0; g < GROUPS; g++) shuffle_group(g);
    build();
    shuffled_at = now(CLOCK_MONOTONIC);
}

/* ---- JNI ---- */

FN(void, layout)(JNIEnv *env, jclass cls, jint w, jint h, jfloat density) {
    width = (float) w;
    height = (float) h;
    dp = density;
    if (set[0][0]) build();
}

FN(void, start)(JNIEnv *env, jclass cls, jint p) {
    for (int g = 0; g < GROUPS; g++) strcpy(set[g], ORDER[g]);
    shift = 0;
    open_panel(p < 0 ? panel : p);
}

FN(jint, down)(JNIEnv *env, jclass cls, jint pointer, jfloat x, jfloat y, jlong time) {
    int i = 0;
    /* The gaps between keys belong to the nearest key, so no tap is lost there. */
    while (i < nkeys && !(x >= keys[i].l - 2 * dp && x < keys[i].r + 2 * dp
            && y >= keys[i].t - 3 * dp && y < keys[i].b + 3 * dp)) i++;
    if (i == nkeys || pointer < 0 || pointer >= COUNT(held)) return 0;
    Key k = keys[i];
    /* Drop touches made before the current layout appeared. */
    if (k.group != FIXED && time < shuffled_at) return 0;
    held[pointer] = i + 1;

    if (k.code == SHIFT) {
        shift = (shift + 1) % 3;                    /* off, one letter, caps lock */
        build();
    } else if (k.code <= PANEL && k.code > LEFT) {
        open_panel(PANEL - k.code);
    } else if (k.code == SELECT) {
        selecting = !selecting;
        build();
    } else if (k.code == WIPE) {
        wipe(0);
        build();
    } else {
        if (k.group != FIXED) {
            shuffle_group(k.group);
            if (k.group == LETTERS && shift == 1) shift = 0;
            build();
            shuffled_at = now(CLOCK_MONOTONIC);
        }
        return k.code;
    }
    return 0;
}

FN(void, up)(JNIEnv *env, jclass cls, jint pointer) {
    if (pointer < 0) memset(held, 0, sizeof held);
    else if (pointer < COUNT(held)) held[pointer] = 0;
}

FN(jboolean, selecting)(JNIEnv *env, jclass cls) { return (jboolean) selecting; }

/* Centre of a key: a shuffled slot (>= 0) or a command code (< 0). For the tests. */
FN(jintArray, centre)(JNIEnv *env, jclass cls, jint what) {
    for (int i = 0; i < nkeys; i++) {
        if (what >= 0 ? keys[i].slot != what : keys[i].code != what) continue;
        jint at[2] = { (jint) ((keys[i].l + keys[i].r) / 2), (jint) ((keys[i].t + keys[i].b) / 2) };
        jintArray out = (*env)->NewIntArray(env, 2);
        (*env)->SetIntArrayRegion(env, out, 0, 2, at);
        return out;
    }
    return NULL;
}

FN(void, clipAdd)(JNIEnv *env, jclass cls, jstring s) {
    jsize n = (*env)->GetStringLength(env, s);
    if (n < 1 || n > CLIP_MAX) return;              /* never keep a cut-off copy */
    jchar buf[CLIP_MAX];
    (*env)->GetStringRegion(env, s, 0, n, buf);
    expire();
    int at = 0;
    while (at < nclips && !(clips[at].len == n && !memcmp(clips[at].text, buf, n * sizeof *buf))) at++;
    if (at == nclips) {
        if (nclips < CLIPS) nclips++;
        at = nclips - 1;
    }
    memmove(&clips[1], &clips[0], at * sizeof clips[0]);
    memset(&clips[0], 0, sizeof clips[0]);
    memcpy(clips[0].text, buf, n * sizeof *buf);
    clips[0].len = n;
    clips[0].at = now(CLOCK_BOOTTIME);
    memset(buf, 0, sizeof buf);
    if (panel == CLIP && set[0][0]) build();
}

FN(jstring, clip)(JNIEnv *env, jclass cls, jint i) {
    expire();
    return i >= 0 && i < nclips ? (*env)->NewString(env, clips[i].text, clips[i].len) : NULL;
}

FN(void, clipClear)(JNIEnv *env, jclass cls) {
    wipe(0);
    if (set[0][0]) build();
}

static int blend(int a, int b, int i, int n) {
    int out = 0;
    for (int s = 0; s < 32; s += 8) {
        int x = (a >> s) & 255, y = (b >> s) & 255;
        out |= (int) ((uint32_t) (x + (y - x) * i / n) << s);
    }
    return out;
}

FN(void, draw)(JNIEnv *env, jclass cls, jobject canvas, jobject font, jobject plain, jboolean glow) {
    static jmethodID rect, str, color, size;
    if (!rect) {
        jclass c = (*env)->GetObjectClass(env, canvas), p = (*env)->GetObjectClass(env, font);
        rect = (*env)->GetMethodID(env, c, "drawRect", "(FFFFLandroid/graphics/Paint;)V");
        str = (*env)->GetMethodID(env, c, "drawText",
                                  "(Ljava/lang/String;FFLandroid/graphics/Paint;)V");
        color = (*env)->GetMethodID(env, p, "setColor", "(I)V");
        size = (*env)->GetMethodID(env, p, "setTextSize", "(F)V");
        (*env)->DeleteLocalRef(env, c);
        (*env)->DeleteLocalRef(env, p);
    }
    for (int i = 0; i < nkeys; i++) {
        const Key *k = &keys[i];
        int down = 0;
        for (int p = 0; p < COUNT(held); p++) down |= held[p] == i + 1;
        int top = (int) 0xfff0f0f0, low = (int) 0xffb4b4b4;           /* App Drawer's classic greys */
        if (down && glow) { top = (int) 0xfffff27a; low = (int) 0xffffa800; }   /* and yellow */
        float step = (k->b - k->t) / 8;
        for (int s = 0; s < 8; s++) {
            (*env)->CallVoidMethod(env, font, color, blend(top, low, s, 7));
            (*env)->CallVoidMethod(env, canvas, rect, k->l, k->t + s * step, k->r,
                                   k->t + (s + 1) * step, font);
        }
        /* Symbols stay in the system font: Sujeta's braces look like brackets. */
        jchar first = k->len ? k->label[0] : 0;
        jobject paint = first < 128 && (k->len > 1 || isalnum(first)) ? font : plain;
        float px = (k->len > 2 ? 14 : 20) * dp;
        (*env)->CallVoidMethod(env, paint, color, (int) 0xff000000);
        (*env)->CallVoidMethod(env, paint, size, px);
        jstring s = (*env)->NewString(env, k->label, k->len);
        (*env)->CallVoidMethod(env, canvas, str, s, (k->l + k->r) / 2,
                               (k->t + k->b) / 2 + px * .35f, paint);
        (*env)->DeleteLocalRef(env, s);
    }
}
