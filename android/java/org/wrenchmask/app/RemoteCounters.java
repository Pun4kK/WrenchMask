package org.wrenchmask.app;

/** Per-button counters recover a missed notification without repeating a held key. */
final class RemoteCounters {
    private byte[] previous;
    void reset() { previous = null; }
    int accept(byte[] packet) {
        if (packet == null || packet.length != 7 || packet[0] != 1) return -1;
        int pressed = 0;
        if (previous != null) {
            for (int i = 0; i < 6; i++) {
                if (packet[i + 1] != previous[i + 1]) pressed |= 1 << i;
            }
        }
        previous = packet.clone();
        return pressed;
    }
}
