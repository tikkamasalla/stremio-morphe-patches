package android.os;

/** Stand-in: thread priorities exist on Android only. The matcher catches this and goes on without them. */
public final class Process {
    private Process() {}

    public static int myTid() { throw new UnsupportedOperationException(); }

    public static int getThreadPriority(int tid) { throw new UnsupportedOperationException(); }

    public static void setThreadPriority(int priority) { throw new UnsupportedOperationException(); }
}
