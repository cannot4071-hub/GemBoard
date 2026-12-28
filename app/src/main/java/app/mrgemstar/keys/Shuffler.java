package app.mrgemstar.keys;

final class Shuffler {
    static { System.loadLibrary("gemboard"); }
    private Shuffler() {}
    static native void shuffle(char[] keys);
}
