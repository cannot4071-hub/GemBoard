/* GemBoard's core: panels, shuffled layouts, touches, drawing and clipboard history.
 * Everything is static storage (no malloc). Called from the main thread only. */
#include <ctype.h>
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <unistd.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#define FN(ret, name) JNIEXPORT ret JNICALL Java_app_mrgemstar_keys_Native_##name
#define COUNT(a) ((int) (sizeof(a) / sizeof((a)[0])))

enum { ABC, SYM, SYM2, NUM, EDIT, EMOJI, CLIP };
/* Negative codes are commands. Every value is written out, because an enum left to
 * itself counts upwards and these go down. Keep in step with Native.java. */
enum { SHIFT = -1, DEL = -2, ENTER = -3, PANEL = -10,
       LEFT = -20, RIGHT = -21, UP = -22, DOWN = -23, HOME = -24, END = -25,
       SELECT = -26, SELALL = -27, CUT = -28, COPY = -29, PASTE = -30,
       WIPE = -31, RECENT_TAB = -32, LOCKED_TAB = -33,
       CLIP0 = -100, KEPT0 = -120, LOCK0 = -200, UNLOCK0 = -220 };
enum { PLAIN, HELD, KEPT,                   /* how a key is painted */
       DARK, RED, BLUE, TAN, FACES };       /* the last four: retro theme only */
#define KEPT_AT (CLIP0 - KEPT0)             /* clip(i): locked clips start here */
enum { DIGITS, LETTERS, MARKS1, MARKS2, GROUPS, FIXED = -1 };

#define MAX_KEYS 52                  /* the letters panel (48) plus the arrow row */
#define CLIPS 8
#define CLIP_MAX 2000
#define CLIP_LIFE (60 * 60 * 1000LL)    /* one hour */

typedef struct {
    float l, t, r, b;
    int code, group, slot, len, style, note_len;
    jchar label[24], note[24];          /* note: small second line */
} Key;

static const char *const ORDER[GROUPS] = {
    "1234567890", "qwertyuiopasdfghjklzxcvbnm",
    "@#$_&-+()/*\"':;!?,.=%<>\\", "~`|^{}[]" };
static char set[GROUPS][27];
static Key keys[MAX_KEYS];
static int nkeys, panel, shift, selecting;
static int steady;                      /* normal QWERTY: nothing is shuffled */
static int arrows;                      /* extra row of arrow keys above the toolbar */
static float stretch = 1;               /* key height setting: 1 is normal, 2 is double */
static int held[10];                    /* key index + 1 under each pointer */
static float width, height, dp = 1;
static int retro;                       /* retro theme: coloured keys and rows */
static int64_t shuffled_at;
/* Slide to correct: a letter is typed where the finger lifts, not where it landed. */
/* sliding: 0 no, 1 types on lift, 2 landed before this layout appeared, so it types only
 * after moving off the key it started on (never a letter nobody has seen). */
static int slide, sliding[10], from[10];

typedef struct { jchar text[CLIP_MAX]; int len; int64_t at; } Clip;
static Clip clips[CLIPS];               /* recent: RAM only, deleted after CLIP_LIFE */
static Clip kept[CLIPS];                /* locked: also saved to kept_path */
static int nclips, nkept, locked_tab;
static char kept_path[512];

static int64_t now(clockid_t clock) {
    struct timespec t;
    clock_gettime(clock, &t);
    return t.tv_sec * 1000LL + t.tv_nsec / 1000000;
}

static void shuffle_group(int g) {
    if (steady) return;
    for (uint32_t i = (uint32_t) strlen(set[g]) - 1; i > 0; i--) {
        uint32_t j = arc4random_uniform(i + 1);
        char c = set[g][i];
        set[g][i] = set[g][j];
        set[g][j] = c;
    }
}

/* ---- clipboard: only clips the user locks are ever written to storage ---- */

static void wipe(int from) {
    for (int i = from; i < nclips; i++) memset(&clips[i], 0, sizeof clips[i]);
    nclips = from;
}

static void expire(void) {
    int64_t t = now(CLOCK_BOOTTIME);
    for (int i = 0; i < nclips; i++)
        if (t - clips[i].at > CLIP_LIFE) { wipe(i); break; }    /* newest first */
}

static int same(const Clip *c, const jchar *text, int len) {
    return c->len == len && !memcmp(c->text, text, len * sizeof *text);
}

static void remove_at(Clip *list, int *n, int i) {
    memmove(&list[i], &list[i + 1], (--*n - i) * sizeof *list);
    memset(&list[*n], 0, sizeof *list);
}

/* Puts a clip at the front, dropping a duplicate or, when full, the oldest one. */
static void push_recent(const jchar *text, int len) {
    int at = 0;
    while (at < nclips && !same(&clips[at], text, len)) at++;
    if (at == nclips) {
        if (nclips < CLIPS) nclips++;
        at = nclips - 1;
    }
    memmove(&clips[1], &clips[0], at * sizeof clips[0]);
    memset(&clips[0], 0, sizeof clips[0]);
    memcpy(clips[0].text, text, len * sizeof *text);
    clips[0].len = len;
    clips[0].at = now(CLOCK_BOOTTIME);
}

/* Writes a temporary file first, so a crash cannot damage the old one. Returns 1 on success. */
static int save_kept(void) {
    if (!kept_path[0]) return 0;
    char tmp[sizeof kept_path + 4];
    snprintf(tmp, sizeof tmp, "%s.tmp", kept_path);
    FILE *f = fopen(tmp, "wb");
    if (!f) return 0;
    int ok = fwrite("GBL1", 1, 4, f) == 4 && fwrite(&nkept, sizeof nkept, 1, f) == 1;
    for (int i = 0; ok && i < nkept; i++)
        ok = fwrite(&kept[i].len, sizeof kept[i].len, 1, f) == 1
                && fwrite(kept[i].text, sizeof(jchar), kept[i].len, f) == (size_t) kept[i].len;
    ok = ok && !fflush(f) && !fsync(fileno(f));
    ok = !fclose(f) && ok;
    if (ok) ok = !rename(tmp, kept_path);
    if (!ok) remove(tmp);
    return ok;
}

static void load_kept(void) {
    FILE *f = fopen(kept_path, "rb");
    if (!f) return;
    char magic[4];
    int n = 0;
    nkept = 0;
    if (fread(magic, 1, 4, f) == 4 && !memcmp(magic, "GBL1", 4)
            && fread(&n, sizeof n, 1, f) == 1 && n >= 0 && n <= CLIPS) {
        while (nkept < n) {
            Clip *c = &kept[nkept];
            if (fread(&c->len, sizeof c->len, 1, f) != 1 || c->len < 1 || c->len > CLIP_MAX
                    || fread(c->text, sizeof(jchar), c->len, f) != (size_t) c->len) break;
            nkept++;
        }
    }
    fclose(f);
}

/* Moves a recent clip to the locked list, only if it could really be saved. */
static void lock_clip(int i) {
    expire();
    if (i >= nclips || nkept >= CLIPS) return;
    kept[nkept++] = clips[i];
    if (save_kept()) remove_at(clips, &nclips, i);
    else memset(&kept[--nkept], 0, sizeof kept[0]);
}

/* Back to the recent list, with a fresh hour so it does not vanish at once. */
static void unlock_clip(int i) {
    if (i >= nkept) return;
    Clip c = kept[i];
    remove_at(kept, &nkept, i);
    if (save_kept()) {
        expire();
        push_recent(c.text, c.len);
    } else {
        memmove(&kept[i + 1], &kept[i], (nkept++ - i) * sizeof kept[0]);
        kept[i] = c;
    }
    memset(&c, 0, sizeof c);
}

/* ---- layout ---- */

/* Appends a key covering [x, x + w) tenths of the given row (row 0 is the toolbar,
 * row -1 the arrow row, which pushes everything else down when it is on). */
static Key *add(int row, float x, float w, int code) {
    Key *k = &keys[nkeys++];
    float unit = width / 10, high = row > 0 ? 44 : 36;
    float top = ((row > 0 ? 36 + 44 * (row - 1) : 0) + (arrows && row >= 0 ? 36 : 0)) * dp * stretch;
    k->l = x * unit + 2 * dp;
    k->r = (x + w) * unit - 2 * dp;
    k->t = top + 3 * dp;
    k->b = top + high * dp * stretch - 3 * dp;
    k->code = code;
    k->group = FIXED;
    k->slot = -1;
    k->len = 0;
    k->style = PLAIN;
    k->note_len = 0;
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

/* A toolbar or tab key, shown held down while you are on it. */
static void tab(int row, float x, float w, int code, const char *s, int here) {
    Key *k = add(row, x, w, code);
    text(k, s);
    if (here) k->style = HELD;
}

static void note(Key *k, const char *ascii) {
    for (k->note_len = 0; ascii[k->note_len] && k->note_len < COUNT(k->note); k->note_len++)
        k->note[k->note_len] = (jchar) ascii[k->note_len];
}

/* One clipboard entry: tap the text to paste it, the button beside it to lock or unlock. */
static void clip_cell(int i, const Clip *c, int locked) {
    int row = 1 + i / 2;
    float x = i % 2 * 5;
    Key *k = add(row, x, 3.5f, (locked ? KEPT0 : CLIP0) - i);
    int n = c->len > 14 ? 14 : c->len;
    if (n < c->len && (c->text[n - 1] & 0xfc00) == 0xd800) n--;
    for (k->len = 0; k->len < n; k->len++) {
        jchar ch = c->text[k->len];
        k->label[k->len] = ch < 32 ? ' ' : ch;
    }
    if (locked) {
        k->style = KEPT;
        note(k, "LOCKED - stays");
        word(row, x + 3.5f, 1.5f, UNLOCK0 - i, "Unlock");
    } else {
        char left[32];
        int64_t ms = CLIP_LIFE - (now(CLOCK_BOOTTIME) - c->at);
        snprintf(left, sizeof left, "deletes in %d min", (int) ((ms + 59999) / 60000));
        note(k, left);
        word(row, x + 3.5f, 1.5f, LOCK0 - i, nkept < CLIPS ? "Lock" : "Full");
    }
}

static void build(void) {
    nkeys = 0;
    if (arrows) {
        sign(-1, 0, 2.5f, LEFT, 0x2190);
        sign(-1, 2.5f, 2.5f, UP, 0x2191);
        sign(-1, 5, 2.5f, DOWN, 0x2193);
        sign(-1, 7.5f, 2.5f, RIGHT, 0x2192);
    }
    tab(0, 0, 2, PANEL - ABC, "ABC", panel == ABC);
    tab(0, 2, 2, PANEL - NUM, "123", panel == NUM || panel == SYM || panel == SYM2);
    tab(0, 4, 2, PANEL - EDIT, "Edit", panel == EDIT);
    tab(0, 6, 2, PANEL - CLIP, "Clip", panel == CLIP);
    sign(0, 8, 2, PANEL - EMOJI, 0x263a);
    if (panel == EMOJI) keys[nkeys - 1].style = HELD;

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
        int n = locked_tab ? nkept : nclips;
        for (int i = 0; i < n; i++) clip_cell(i, locked_tab ? &kept[i] : &clips[i], locked_tab);
        if (!n) word(2, 1, 8, 0, locked_tab ? "Nothing is locked" : "No recent clips");
        word(5, 0, 1.5f, PANEL - ABC, "ABC");
        tab(5, 1.5f, 2.2f, RECENT_TAB, "Recent", !locked_tab);
        tab(5, 3.7f, 2.2f, LOCKED_TAB, "Locked", locked_tab);
        if (!locked_tab) word(5, 5.9f, 2.6f, WIPE, "Wipe recent");
        sign(5, 8.5f, 1.5f, DEL, 0x232b);
    }
}

/* Forgets every finger without typing anything. */
static void drop_touches(void) {
    memset(held, 0, sizeof held);
    memset(sliding, 0, sizeof sliding);
}

static void open_panel(int p) {
    panel = p;
    selecting = 0;
    locked_tab = 0;
    drop_touches();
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

/* Switches between the normal QWERTY layout and shuffling, at once. */
FN(void, steady)(JNIEnv *env, jclass cls, jboolean on) {
    if (steady == !!on) return;
    steady = !!on;
    if (!set[0][0]) return;
    for (int g = 0; g < GROUPS; g++) {
        strcpy(set[g], ORDER[g]);
        shuffle_group(g);
    }
    drop_touches();
    build();
    shuffled_at = now(CLOCK_MONOTONIC);
}

/* Shows or hides the arrow row. */
FN(void, arrows)(JNIEnv *env, jclass cls, jboolean on) {
    if (arrows == !!on) return;
    arrows = !!on;
    drop_touches();
    if (set[0][0]) build();
}

/* Makes every row taller. Letters keep their size. */
FN(void, stretch)(JNIEnv *env, jclass cls, jfloat by) {
    if (stretch == by) return;
    stretch = by;
    drop_touches();
    if (set[0][0]) build();
}

FN(void, retro)(JNIEnv *env, jclass cls, jboolean on) { retro = !!on; }

/* The retro colour of key i, chosen by what the key does. */
static int retro_face(int i) {
    const Key *k = &keys[i];
    int c = k->code, toolbar = arrows ? 4 : 0;          /* index of its first key */
    if (k->style != PLAIN) return k->style;             /* current tab, locked clip */
    if (i >= toolbar && i < toolbar + 5) return PLAIN;
    if (c == RECENT_TAB || c == LOCKED_TAB) return PLAIN;
    if (c <= LEFT && c >= END) return DARK;             /* arrows, Home, End */
    if (c <= SELECT && c >= PASTE) return BLUE;         /* editing commands */
    if (c <= CLIP0 && c > LOCK0) return BLUE;           /* clips */
    if (c <= ' ') return TAN;                           /* other commands, Space */
    if (panel == EMOJI) return BLUE;
    if (c >= '0' && c <= '9') return RED;
    if ((c == ',' || c == '.') && k->group == FIXED && panel != NUM) return TAN;
    return BLUE;
}

/* The key at a point, or nkeys. The gaps belong to the nearest key, so no tap is lost there. */
static int key_at(float x, float y) {
    int i = 0;
    while (i < nkeys && !(x >= keys[i].l - 2 * dp && x < keys[i].r + 2 * dp
            && y >= keys[i].t - 3 * dp && y < keys[i].b + 3 * dp)) i++;
    return i;
}

/* Every typed character reshuffles at once, whatever other fingers are doing. */
static int typed(const Key *k) {
    int code = k->code, group = k->group;           /* k goes stale at build() */
    shuffle_group(group);
    if (group == LETTERS && shift == 1) shift = 0;
    build();
    /* Keys that did not move must not reject a fast second finger. */
    if (!steady) shuffled_at = now(CLOCK_MONOTONIC);
    return code;
}

/* The character under a sliding finger, or 0 if it may not type. */
static int lift(int p) {
    int i = held[p] - 1, mode = sliding[p];
    sliding[p] = held[p] = 0;
    return mode == 1 && i >= 0 && i < nkeys && keys[i].group != FIXED ? typed(&keys[i]) : 0;
}

FN(jint, down)(JNIEnv *env, jclass cls, jint pointer, jfloat x, jfloat y, jlong time) {
    int i = key_at(x, y);
    if (i == nkeys || pointer < 0 || pointer >= COUNT(held)) return 0;
    Key k = keys[i];
    /* A touch made before the current layout appeared types nothing, unless it can slide. */
    int stale = k.group != FIXED && time < shuffled_at;
    if (stale && !slide) return 0;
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
    } else if (k.code == RECENT_TAB || k.code == LOCKED_TAB) {
        locked_tab = k.code == LOCKED_TAB;
        build();
    } else if (k.code <= UNLOCK0) {
        unlock_clip(UNLOCK0 - k.code);
        build();
    } else if (k.code <= LOCK0) {
        lock_clip(LOCK0 - k.code);
        build();
    } else {
        if (k.group == FIXED) return k.code;
        if (slide) {
            sliding[pointer] = stale ? 2 : 1;       /* typed when the finger lifts */
            from[pointer] = i;
            return 0;
        }
        return typed(&k);
    }
    return 0;
}

FN(void, slide)(JNIEnv *env, jclass cls, jboolean on) {
    slide = !!on;
    drop_touches();
}

/* Moves the highlight with a sliding finger. */
FN(void, move)(JNIEnv *env, jclass cls, jint pointer, jfloat x, jfloat y) {
    if (pointer < 0 || pointer >= COUNT(sliding) || !sliding[pointer]) return;
    int i = key_at(x, y);
    if (i != from[pointer]) sliding[pointer] = 1;   /* it has looked and chosen */
    held[pointer] = i < nkeys && keys[i].group != FIXED ? i + 1 : 0;
}

/* A new finger has landed: type what an earlier one is on, so fast typing keeps its order. */
FN(jint, flush)(JNIEnv *env, jclass cls) {
    for (int p = 0; p < COUNT(sliding); p++) if (sliding[p]) return lift(p);
    return 0;
}

/* Returns the character to type, if this finger was sliding. -1 cancels every finger. */
FN(jint, up)(JNIEnv *env, jclass cls, jint pointer) {
    int code = 0;
    if (pointer < 0) drop_touches();
    else if (pointer < COUNT(held)) {
        if (sliding[pointer]) code = lift(pointer);
        else held[pointer] = 0;
    }
    return code;
}

FN(jboolean, selecting)(JNIEnv *env, jclass cls) { return (jboolean) selecting; }

/* The 26 letters in their current order, slot 10 first. For the tests. */
FN(jstring, letters)(JNIEnv *env, jclass cls) {
    return (*env)->NewStringUTF(env, set[LETTERS]);
}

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
    int locked = 0;                                 /* already kept: no second copy */
    for (int i = 0; i < nkept; i++) locked |= same(&kept[i], buf, n);
    if (!locked) push_recent(buf, n);
    memset(buf, 0, sizeof buf);
    if (panel == CLIP && set[0][0]) build();
}

/* 0.. are recent clips, KEPT_AT.. are locked ones. */
FN(jstring, clip)(JNIEnv *env, jclass cls, jint i) {
    expire();
    const Clip *c = i >= 0 && i < nclips ? &clips[i]
            : i >= KEPT_AT && i - KEPT_AT < nkept ? &kept[i - KEPT_AT] : NULL;
    return c ? (*env)->NewString(env, c->text, c->len) : NULL;
}

/* Where locked clips live. Loads them the first time. */
FN(void, clipFile)(JNIEnv *env, jclass cls, jstring path) {
    if (kept_path[0]) return;
    const char *p = (*env)->GetStringUTFChars(env, path, NULL);
    if (!p) return;
    if (strlen(p) < sizeof kept_path) {
        strcpy(kept_path, p);
        load_kept();
    }
    (*env)->ReleaseStringUTFChars(env, path, p);
    if (set[0][0]) build();
}

FN(void, clipClear)(JNIEnv *env, jclass cls) {
    wipe(0);
    if (set[0][0]) build();
}

/* A smooth one-unit-high gradient, stretched over each key when drawn. */
static jobject gradient(JNIEnv *env, int top, int low) {
    jclass g = (*env)->FindClass(env, "android/graphics/LinearGradient");
    jclass m = (*env)->FindClass(env, "android/graphics/Shader$TileMode");
    jobject clamp = (*env)->GetStaticObjectField(env, m,
            (*env)->GetStaticFieldID(env, m, "CLAMP", "Landroid/graphics/Shader$TileMode;"));
    jmethodID make = (*env)->GetMethodID(env, g, "<init>",
                                         "(FFFFIILandroid/graphics/Shader$TileMode;)V");
    jobject shader = (*env)->NewObject(env, g, make, 0.0, 0.0, 0.0, 1.0,
                                       (jint) top, (jint) low, clamp);
    jobject global = (*env)->NewGlobalRef(env, shader);
    (*env)->DeleteLocalRef(env, shader);
    (*env)->DeleteLocalRef(env, clamp);
    (*env)->DeleteLocalRef(env, m);
    (*env)->DeleteLocalRef(env, g);
    return global;
}

FN(void, draw)(JNIEnv *env, jclass cls, jobject canvas, jobject font, jobject plain, jboolean glow) {
    static jmethodID rect, str, save, move, scale, restore, color, size, shade, ascent, descent;
    static jobject face[FACES], lit;
    if (!rect) {
        /* Look these up on the base classes. The first canvas may be a subclass with its own
         * versions, and calling those on another kind of canvas aborts the process. */
        jclass c = (*env)->FindClass(env, "android/graphics/Canvas");
        jclass p = (*env)->FindClass(env, "android/graphics/Paint");
        str = (*env)->GetMethodID(env, c, "drawText",
                                  "(Ljava/lang/String;FFLandroid/graphics/Paint;)V");
        save = (*env)->GetMethodID(env, c, "save", "()I");
        move = (*env)->GetMethodID(env, c, "translate", "(FF)V");
        scale = (*env)->GetMethodID(env, c, "scale", "(FF)V");
        restore = (*env)->GetMethodID(env, c, "restore", "()V");
        color = (*env)->GetMethodID(env, p, "setColor", "(I)V");
        size = (*env)->GetMethodID(env, p, "setTextSize", "(F)V");
        shade = (*env)->GetMethodID(env, p, "setShader",
                                    "(Landroid/graphics/Shader;)Landroid/graphics/Shader;");
        ascent = (*env)->GetMethodID(env, p, "ascent", "()F");
        descent = (*env)->GetMethodID(env, p, "descent", "()F");
        /* The first keyboard's colours: light grey, yellow while held. Green marks locked. */
        face[PLAIN] = gradient(env, (int) 0xfffafafa, (int) 0xffaaaaaa);
        face[HELD] = gradient(env, (int) 0xffffec5a, (int) 0xffffb000);
        face[KEPT] = gradient(env, (int) 0xffd9ffcc, (int) 0xff74bd5c);
        face[DARK] = gradient(env, (int) 0xff050505, (int) 0xff545454);
        face[RED] = gradient(env, (int) 0xfffcf5f5, (int) 0xffd68080);
        face[BLUE] = gradient(env, (int) 0xffaedaf7, (int) 0xff5b8dab);
        face[TAN] = gradient(env, (int) 0xfffbf8f5, (int) 0xffc0a28b);
        rect = (*env)->GetMethodID(env, c, "drawRect", "(FFFFLandroid/graphics/Paint;)V");
        (*env)->DeleteLocalRef(env, c);
        (*env)->DeleteLocalRef(env, p);
    }
    if (retro) {
        /* A coloured strip behind each row: arrows, toolbar, five rows, then the rest. */
        int typing = panel == ABC || panel == SYM;
        float top = 0;
        for (int row = arrows ? -1 : 0; row <= 6; row++) {
            int colour = (int) (row == -1 ? 0xffafafaf : row == 0 ? 0xff454547
                    : row == 1 && typing ? 0xff551b1b : row == 2 && typing ? 0xff000b28
                    : row == 6 ? 0xff250b08 : 0xff000000);
            float low = row == 6 ? top + 500 * dp : top + (row > 0 ? 44 : 36) * dp * stretch;
            (*env)->CallVoidMethod(env, font, color, colour);
            (*env)->CallVoidMethod(env, canvas, rect, 0.0, top, width, low, font);
            top = low;
        }
    }
    for (int i = 0; i < nkeys; i++) {
        const Key *k = &keys[i];
        int down = 0;
        for (int p = 0; p < COUNT(held); p++) down |= held[p] == i + 1;
        int look = down && glow ? HELD : retro ? retro_face(i) : k->style;
        int ink = (int) (look == DARK ? 0xffffffff : 0xff000000);
        lit = face[look];

        (*env)->CallVoidMethod(env, font, color, (int) 0xff000000);
        jobject old = (*env)->CallObjectMethod(env, font, shade, lit);
        if (old) (*env)->DeleteLocalRef(env, old);
        (*env)->CallIntMethod(env, canvas, save);
        (*env)->CallVoidMethod(env, canvas, move, k->l, k->t);
        (*env)->CallVoidMethod(env, canvas, scale, 1.0, k->b - k->t);
        (*env)->CallVoidMethod(env, canvas, rect, 0.0, 0.0, k->r - k->l, 1.0, font);
        (*env)->CallVoidMethod(env, canvas, restore);
        old = (*env)->CallObjectMethod(env, font, shade, NULL);
        if (old) (*env)->DeleteLocalRef(env, old);

        /* Symbols stay in the system font: Sujeta's braces look like brackets. */
        jchar first = k->len ? k->label[0] : 0;
        jobject paint = first < 128 && (k->len > 1 || isalnum(first)) ? font : plain;
        float cx = (k->l + k->r) / 2, cy = (k->t + k->b) / 2;
        for (int line = 0; line < (k->note_len ? 2 : 1); line++) {
            float px = (line ? 10 : k->len > 2 ? 14 : 20) * dp;
            jobject pen = line ? plain : paint;
            (*env)->CallVoidMethod(env, pen, color, ink);
            (*env)->CallVoidMethod(env, pen, size, px);
            float middle = k->note_len ? cy + (line ? 9 : -6) * dp : cy;
            float y = middle - ((*env)->CallFloatMethod(env, pen, ascent)
                                + (*env)->CallFloatMethod(env, pen, descent)) / 2;
            jstring s = (*env)->NewString(env, line ? k->note : k->label,
                                          line ? k->note_len : k->len);
            (*env)->CallVoidMethod(env, canvas, str, s, cx, y, pen);
            (*env)->DeleteLocalRef(env, s);
        }
    }
}
