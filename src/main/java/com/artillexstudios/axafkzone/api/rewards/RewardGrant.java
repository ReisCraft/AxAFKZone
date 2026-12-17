package com.artillexstudios.axafkzone.api.rewards;

import org.bukkit.inventory.ItemStack;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable description of one rolled reward. The (zone, rewardId) pair identifies
 * the configured reward; operationId identifies this particular roll.
 * Items are defensively cloned, including when retrieved by a consumer.
 */
public record RewardGrant(UUID operationId, UUID playerId, String playerName, String zone,
                          String rewardId, String display, Instant issuedAt,
                          List<ItemStack> items, List<String> commands) {
    public RewardGrant {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(playerName, "playerName");
        Objects.requireNonNull(rewardId, "rewardId");
        Objects.requireNonNull(issuedAt, "issuedAt");
        items = copyItems(items);
        commands = List.copyOf(commands);
    }

    @Override
    public List<ItemStack> items() {
        return copyItems(items);
    }

    private static List<ItemStack> copyItems(List<ItemStack> items) {
        return items.stream().map(ItemStack::clone).toList();
    }
}
