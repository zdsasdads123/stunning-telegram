package ru.lunarix.jackpack.flight;

import java.util.UUID;

/** State of one switched-on jetpack. */
final class FlightSession {

    enum Phase { LAUNCHING, FLYING }

    final UUID playerId;
    final boolean previousAllowFlight;
    final float previousFlySpeed;
    final double launchStartY;

    String tierId;
    /** Fuel units left from the last item burned. */
    double burn;
    Phase phase = Phase.LAUNCHING;
    int launchTicks;
    double maxY;

    FlightSession(UUID playerId, String tierId, boolean previousAllowFlight, float previousFlySpeed,
                  double burn, double launchStartY) {
        this.playerId = playerId;
        this.tierId = tierId;
        this.previousAllowFlight = previousAllowFlight;
        this.previousFlySpeed = previousFlySpeed;
        this.burn = burn;
        this.launchStartY = launchStartY;
        this.maxY = launchStartY;
    }
}
