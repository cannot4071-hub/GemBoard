package app.mrgemstar.keys;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.os.UserManager;
import android.text.InputType;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import java.io.File;
import java.lang.ref.WeakReference;

/** The parts Android only offers to Java: the input method, its text field and the clipboard. */
public class KeyboardService extends InputMethodService implements KeyboardView.Keys {
    /** Lets the instrumented test find the keyboard on screen. */
    static WeakReference<View> currentView = new WeakReference<>(null);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ClipboardManager.OnPrimaryClipChangedListener copied = this::remember;
    private KeyboardView view;
    private int deleting = -1;

    private final Runnable repeatDelete = new Runnable() {
        @Override public void run() {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            handler.postDelayed(this, 60);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).addPrimaryClipChangedListener(copied);
    }

    @Override public void onDestroy() {
        DramCounter.remove();
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                .removePrimaryClipChangedListener(copied);
        super.onDestroy();
    }

    @Override public View onCreateInputView() {
        blockScreenshots();
        loadLocked();
        Native.steady(normalLayout(this));
        Native.start(Native.ABC);
        view = new KeyboardView(this, this);
        currentView = new WeakReference<>(view);
        return view;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        blockScreenshots();
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        boolean numbers = type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE
                || type == InputType.TYPE_CLASS_DATETIME;
        loadLocked();
        Native.steady(normalLayout(this));
        view.arrowRow = Prefs.get(this, Prefs.ARROWS, false);
        Native.arrows(view.arrowRow);
        Native.slide(Prefs.get(this, Prefs.SLIDE));
        DramCounter.apply(this, false);
        Native.retro(Prefs.get(this, Prefs.RETRO, false));
        view.stretch = Prefs.keyHeight(this) / 100f;
        view.requestLayout();
        view.invalidate();
        Native.start(restarting ? Native.KEEP : numbers ? Native.NUM : Native.ABC);
        view.useSujeta(Prefs.get(this, Prefs.SUJETA));
        // No glow over passwords: it would show a watcher where you pressed.
        view.glow = Prefs.get(this, Prefs.GLOW) && !isPassword(info);
        if (!Prefs.get(this, Prefs.CLIPBOARD)) Native.clipClear();
    }

    /** Blocks screenshots and screen recording of the keyboard window, unless switched off. */
    private void blockScreenshots() {
        Window window = getWindow().getWindow();
        if (window == null) return;
        if (Prefs.get(this, Prefs.SECURE)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    /** QWERTY only if allowed here, switched on in Smart Dock, and App Drawer is still there. */
    private static boolean normalLayout(Context context) {
        if (!Prefs.get(context, Prefs.DOCK, false) || !Prefs.get(context, Prefs.QWERTY, false)) {
            return false;
        }
        try {
            context.getPackageManager().getPackageInfo(LayoutProvider.APP_DRAWER, 0);
            return true;
        } catch (PackageManager.NameNotFoundException gone) {
            return false;
        }
    }

    /** Applies the choice to a keyboard that is already open. Safe from any thread. */
    static void layoutChanged(Context context) {
        new Handler(Looper.getMainLooper()).post(() -> {
            Native.steady(normalLayout(context));
            View open = currentView.get();
            if (open != null) open.invalidate();
        });
    }

    /** Locked clips are in encrypted storage, so they load only after the first unlock. */
    private void loadLocked() {
        if (Build.VERSION.SDK_INT >= 24
                && !((UserManager) getSystemService(USER_SERVICE)).isUserUnlocked()) return;
        Native.clipFile(new File(getFilesDir(), "locked.bin").getPath());
    }

    @Override public void onFinishInputView(boolean finishing) {
        release(-1);
        Native.up(-1);
        super.onFinishInputView(finishing);
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    private static boolean isPassword(EditorInfo info) {
        if (info == null) return false;
        int type = info.inputType & (InputType.TYPE_MASK_CLASS | InputType.TYPE_MASK_VARIATION);
        return type == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                || type == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                || type == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || type == (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }

    /** Keeps a copied text in RAM, unless it looks private. */
    private void remember() {
        if (!Prefs.get(this, Prefs.CLIPBOARD)) return;
        if (isInputViewShown() && isPassword(getCurrentInputEditorInfo())) return;
        ClipData clip = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return;
        ClipDescription about = clip.getDescription();
        PersistableBundle extras = Build.VERSION.SDK_INT >= 24 ? about.getExtras() : null;
        // Password managers mark secrets with this (ClipDescription.EXTRA_IS_SENSITIVE).
        if (extras != null && extras.getBoolean("android.content.extra.IS_SENSITIVE")) return;
        CharSequence text = clip.getItemAt(0).getText();
        if (text == null) return;
        Native.clipAdd(text.toString());
        if (view != null) view.invalidate();
    }

    @Override public void press(int code, int pointer) {
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;
        if (code > 0) {
            input.commitText(new String(Character.toChars(code)), 1);
        } else if (code <= Native.CLIP0) {
            String text = Native.clip(Native.CLIP0 - code);
            if (text != null) input.commitText(text, 1);
        } else if (code == Native.DEL) {
            release(-1);
            deleting = pointer;
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            handler.postDelayed(repeatDelete, 400);
        } else if (code == Native.ENTER) {
            enter();
        } else if (code == Native.LEFT) {
            move(input, KeyEvent.KEYCODE_DPAD_LEFT);
        } else if (code == Native.RIGHT) {
            move(input, KeyEvent.KEYCODE_DPAD_RIGHT);
        } else if (code == Native.UP) {
            move(input, KeyEvent.KEYCODE_DPAD_UP);
        } else if (code == Native.DOWN) {
            move(input, KeyEvent.KEYCODE_DPAD_DOWN);
        } else if (code == Native.HOME) {
            move(input, KeyEvent.KEYCODE_MOVE_HOME);
        } else if (code == Native.END) {
            move(input, KeyEvent.KEYCODE_MOVE_END);
        } else if (code == Native.SELALL) {
            input.performContextMenuAction(android.R.id.selectAll);
        } else if (code == Native.CUT) {
            input.performContextMenuAction(android.R.id.cut);
        } else if (code == Native.COPY) {
            input.performContextMenuAction(android.R.id.copy);
        } else if (code == Native.PASTE) {
            input.performContextMenuAction(android.R.id.paste);
        }
    }

    @Override public void release(int pointer) {
        if (pointer < 0 || pointer == deleting) {
            handler.removeCallbacks(repeatDelete);
            deleting = -1;
        }
    }

    /** Cursor movement; holds Shift while "Select" is on. */
    private void move(InputConnection input, int key) {
        if (wouldLeaveField(input, key)) return;
        long now = SystemClock.uptimeMillis();
        int meta = Native.selecting() ? KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON : 0;
        input.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0, meta));
        input.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, key, 0, meta));
    }

    /**
     * An arrow that cannot move the cursor is passed on by Android to the screen, which
     * jumps to another control. So at the start or end of the text, send nothing.
     */
    private static boolean wouldLeaveField(InputConnection input, int key) {
        boolean back = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_UP;
        boolean on = key == KeyEvent.KEYCODE_DPAD_RIGHT || key == KeyEvent.KEYCODE_DPAD_DOWN;
        if (!back && !on || Native.selecting()) return false;
        if (!TextUtils.isEmpty(input.getSelectedText(0))) return false;
        CharSequence next = back ? input.getTextBeforeCursor(1, 0) : input.getTextAfterCursor(1, 0);
        return next != null && next.length() == 0;
    }

    /** Search, Go, Send and so on where the app asks for it, otherwise a new line. */
    private void enter() {
        EditorInfo info = getCurrentInputEditorInfo();
        int action = info == null ? 0 : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        if (info != null && action != EditorInfo.IME_ACTION_NONE
                && action != EditorInfo.IME_ACTION_UNSPECIFIED
                && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            getCurrentInputConnection().performEditorAction(action);
        } else {
            sendKeyChar('\n');
        }
    }
}
