package com.artillexstudios.axafkzone.reward;

import com.artillexstudios.axafkzone.api.rewards.RewardGrant;
import com.artillexstudios.axafkzone.api.rewards.RewardOutcome;
import com.artillexstudios.axapi.utils.ItemBuilder;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class Reward {
    private final String id;
    private final List<String> commands;
    private final List<ItemStack> items;
    private final String permission;
    private final int minimumTime;
    private final int maximumTime;
    private final double chance;
    private final String display;

    public Reward(Map<Object, Object> str) {
        this.id = RewardIdentity.from(str);
        this.items = new ArrayList<>();
        List<Map<Object, Object>> items = (List<Map<Object, Object>>) str.get("items");
        if (items != null) {
            LinkedList<Map<Object, Object>> map2 = new LinkedList<>(items);
            for (Map<Object, Object> it : map2) {
                this.items.add(ItemBuilder.create(it).get());
            }
        }
        this.display = (String) str.getOrDefault("display", null);
        this.permission = (String) str.getOrDefault("permission", null);
        this.minimumTime = ((Number) str.getOrDefault("minimum-time", 0)).intValue();
        this.maximumTime = ((Number) str.getOrDefault("maximum-time", Integer.MAX_VALUE)).intValue();
        this.chance = ((Number) str.getOrDefault("chance", 10D)).doubleValue();
        this.commands = (List<String>) str.getOrDefault("commands", new ArrayList<>());
    }

    /** Build a complete candidate list before publishing it to a live zone. */
    public static List<Reward> loadAll(List<Map<Object, Object>> configurations) {
        List<Reward> result = new ArrayList<>();
        Set<String> explicitIds = new HashSet<>();
        for (Map<Object, Object> configuration : configurations) {
            Reward reward = new Reward(configuration);
            if (configuration.get("id") != null && !explicitIds.add(reward.id)) {
                throw new IllegalArgumentException("Duplicate reward id: " + reward.id);
            }
            result.add(reward);
        }
        return List.copyOf(result);
    }

    public String getId() {
        return id;
    }

    public List<String> getCommands() {
        return commands;
    }

    public List<ItemStack> getItems() {
        return items;
    }

    public String getPermission() {
        return permission;
    }

    public int getMinimumTime() {
        return minimumTime;
    }

    public int getMaximumTime() {
        return maximumTime;
    }

    public double getChance() {
        return chance;
    }

    public String getDisplay() {
        return display;
    }

    public void run(Player player) {
        deliver(player, null);
    }

    /** One independently identified grant per call, including repeated rolls. */
    public CompletableFuture<RewardOutcome> deliver(Player player, String zone) {
        return issue(player, zone, null, null).outcome();
    }

    /** Correlates the actual grant and its terminal result without changing operation identity. */
    public record Issued(RewardGrant grant, CompletableFuture<RewardOutcome> outcome) {}

    public Issued issue(Player player, String zone, UUID sessionId, UUID cycleId) {
        RewardGrant grant = new RewardGrant(UUID.randomUUID(), player.getUniqueId(), player.getName(),
                zone, id, display, Instant.now(), items, commands, sessionId, cycleId);
        return new Issued(grant, new RewardDelivery(player, grant).start());
    }

    @Override
    public String toString() {
        return "Reward{" + "commands=" + commands + ", items=" + items + ", chance=" + chance + '}';
    }
}
