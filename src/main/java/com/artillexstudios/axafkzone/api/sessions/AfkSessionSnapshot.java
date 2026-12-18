package com.artillexstudios.axafkzone.api.sessions;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * One continuous eligible player session, including overlapping zones without double counting.
 * The elapsed value is observed producer-clock time, not an extrapolated wall-clock duration.
 * Zone countdowns are in milliseconds and originate from each zone's reward timer.
 */
public record AfkSessionSnapshot(UUID sessionId, UUID playerId, String playerName, Instant startedAt,
                                 long eligibleMillis, Map<String, Long> nextRewardMillisByZone) {
    public AfkSessionSnapshot {
        Objects.requireNonNull(sessionId);
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(playerName);
        Objects.requireNonNull(startedAt);
        if (eligibleMillis < 0) throw new IllegalArgumentException("negative eligibility duration");
        nextRewardMillisByZone = Map.copyOf(nextRewardMillisByZone);
    }

    /** Earliest scheduled cycle among eligible zones, or -1 when the session has ended. */
    public long nextRewardMillis() {
        return nextRewardMillisByZone.values().stream().mapToLong(Long::longValue).min().orElse(-1);
    }
}
