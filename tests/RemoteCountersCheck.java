package org.wrenchmask.app;
public final class RemoteCountersCheck {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        RemoteCounters c = new RemoteCounters();
        byte[] p = {1, 0, 0, 0, 0, 0, 0};
        check(c.accept(p) == 0);
        for (int i = 0; i < 6; i++) {
            p[i + 1]++;
            check(c.accept(p) == (1 << i));
            check(c.accept(p) == 0); // Repeated heartbeats do not repeat actions.
        }
        p[1] += 2; // Lost intermediate notifications recover once, not as a toggle burst.
        check(c.accept(p) == 1);
        p[2] = (byte)255; c.accept(p);
        p[2] = 0; check(c.accept(p) == 2); // Counter wrap.
        check(c.accept(new byte[]{1, 2}) == -1);
        byte[] invalid = p.clone(); invalid[0] = 2;
        check(c.accept(invalid) == -1);
        check(c.accept(p) == 0);
        c.reset();
        p[6]++;
        check(c.accept(p) == 0); // Reconnect never replays old presses.
        p[6]++;
        check(c.accept(p) == 32);
        System.out.println("Remote counters: all checks passed");
    }
}
