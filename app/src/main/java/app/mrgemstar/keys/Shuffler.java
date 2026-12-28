package app.mrgemstar.keys;

final class Shuffler {
    static { System.loadLibrary("shuffle"); }
    private Shuffler() {}
    static native void shuffle(char[] keys);
}
