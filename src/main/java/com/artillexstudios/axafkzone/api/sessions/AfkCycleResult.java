package com.artillexstudios.axafkzone.api.sessions;

import com.artillexstudios.axafkzone.api.rewards.RewardOutcome;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Terminal outcomes of a single timed zone cycle, even if the player disconnected or no grant was selected. */
public record AfkCycleResult(UUID cycleId, UUID sessionId, UUID playerId, String zone,
                             long elapsedMillis, List<Operation> operations) {
    public AfkCycleResult {
        Objects.requireNonNull(cycleId);
        Objects.requireNonNull(sessionId);
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(zone);
        if (elapsedMillis < 0) throw new IllegalArgumentException("negative cycle duration");
        operations = List.copyOf(operations);
    }

    /** Operation IDs are the same IDs exposed to RewardInterceptor. */
    public record Operation(UUID operationId, String rewardId, String display, RewardOutcome outcome) {
        public Operation {
            Objects.requireNonNull(operationId);
            Objects.requireNonNull(rewardId);
            Objects.requireNonNull(outcome);
        }
    }
}
