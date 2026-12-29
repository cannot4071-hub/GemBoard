package app.mrgemstar.keys;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

/**
 * The door for App Drawer's Smart Dock switch. It offers "get", "set" (with "on" or "off")
 * and "memory" for the DRAM counter, and holds no data. Only App Drawer is answered.
 */
public class LayoutProvider extends ContentProvider {
    static final String APP_DRAWER = "app.mrgemstar.appdrawer";

    @Override public Bundle call(String method, String arg, Bundle extras) {
        requireAppDrawer();
        if ("memory".equals(method)) {
            Bundle answer = new Bundle();
            boolean on = Prefs.get(getContext(), Prefs.MEMORY, false);
            answer.putInt("kb", on ? DramCounter.kb() : -1);
            return answer;
        }
        boolean enabled = Prefs.get(getContext(), Prefs.DOCK, false);
        if (enabled && "set".equals(method)) {
            Prefs.set(getContext(), Prefs.QWERTY, "on".equals(arg));
            KeyboardService.layoutChanged(getContext());
        }
        Bundle answer = new Bundle();
        answer.putBoolean("enabled", enabled);
        answer.putBoolean("on", Prefs.get(getContext(), Prefs.QWERTY, false));
        return answer;
    }

    private void requireAppDrawer() {
        int uid = Binder.getCallingUid();
        if (uid == Process.myUid()) return;
        String[] names = getContext().getPackageManager().getPackagesForUid(uid);
        if (names != null) {
            for (String name : names) if (APP_DRAWER.equals(name)) return;
        }
        throw new SecurityException("Only App Drawer may do this");
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
