package com.artillexstudios.axafkzone.api.rewards;

import java.util.concurrent.CompletionStage;

/**
 * Registered via Bukkit ServicesManager. Only the highest-priority provider is
 * called for each roll, on the player's scheduler. The returned stage may
 * complete asynchronously, but must not block the scheduler.
 *
 * PASS certifies that no effect occurred. STORED/DISCARDED must follow durable
 * acceptance. Exceptions, null results, and unknown outcomes never authorize
 * default delivery: the operation must be reconciled, not blindly retried.
 */
public interface RewardInterceptor {
    CompletionStage<RewardDecision> intercept(RewardGrant grant);
}
