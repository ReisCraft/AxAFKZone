package com.artillexstudios.axafkzone.api.sessions;

import java.util.Objects;

/**
 * A zone membership transition with its authoritative aggregate session. ENTERED and LEFT delimit
 * the aggregate session; ZONE_ENTERED and ZONE_LEFT describe overlapping membership changes.
 */
public record AfkSessionEvent(Kind kind, AfkSessionSnapshot session, String zone, EndReason reason) {
    public AfkSessionEvent {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(session);
        Objects.requireNonNull(zone);
    }

    public enum Kind { ENTERED, ZONE_ENTERED, ZONE_LEFT, LEFT }
    public enum EndReason { INELIGIBLE, DISCONNECTED, ZONE_REMOVED, SHUTDOWN }
}
