package dev.powerkeys;

/** Set every client tick; read by the ride mixins only when the mount is simulated on this client. */
public final class RideClientState {
    public static volatile boolean sprint;

    private RideClientState() {}
}
