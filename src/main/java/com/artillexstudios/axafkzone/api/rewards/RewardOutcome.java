package com.artillexstudios.axafkzone.api.rewards;

public enum RewardOutcome {
    /** Items were delivered/dropped and commands, if any, were dispatched successfully; external effects are not verified. */
    DELIVERED,
    STORED,
    DISCARDED,
    CANCELLED,
    /** No delivery attempted, e.g. player session retired before dispatch. */
    NOT_DELIVERED,
    /** Partial or unknown external effect; never automatically replay. */
    UNCERTAIN
}
