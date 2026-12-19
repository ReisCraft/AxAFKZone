package com.artillexstudios.axafkzone.reward;

import com.artillexstudios.axafkzone.api.events.PlayerPreRewardEvent;
import com.artillexstudios.axafkzone.api.events.PlayerRewardEvent;
import com.artillexstudios.axafkzone.api.rewards.RewardDecision;
import com.artillexstudios.axafkzone.api.rewards.RewardGrant;
import com.artillexstudios.axafkzone.api.rewards.RewardInterceptor;
import com.artillexstudios.axafkzone.api.rewards.RewardOutcome;
import com.artillexstudios.axapi.scheduler.Scheduler;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

/** Owns delivery sequencing; the public interceptor is the only optional delegate. */
final class RewardDelivery {
    private final Player player;
    private final RewardGrant grant;
    private final CompletableFuture<RewardOutcome> result = new CompletableFuture<>();
    private final AtomicBoolean finished = new AtomicBoolean();

    RewardDelivery(Player player, RewardGrant grant) {
        this.player = player;
        this.grant = grant;
    }

    CompletableFuture<RewardOutcome> start() {
        onPlayer(this::preDelivery, () -> finishWithoutPlayer(RewardOutcome.NOT_DELIVERED, null));
        return result;
    }

    private void preDelivery() {
        if (!player.isOnline()) {
            finishWithoutPlayer(RewardOutcome.NOT_DELIVERED, null);
            return;
        }

        PlayerPreRewardEvent event = new PlayerPreRewardEvent(player, grant);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            finish(RewardOutcome.CANCELLED, null);
            return;
        }

        RewardInterceptor interceptor = Bukkit.getServicesManager().load(RewardInterceptor.class);
        if (interceptor == null) {
            deliver();
            return;
        }

        try {
            // A dependent stage prevents the timeout from mutating the provider's future.
            interceptor.intercept(grant).toCompletableFuture()
                    .thenApply(decision -> decision)
                    .orTimeout(30, TimeUnit.SECONDS)
                    .whenComplete((decision, error) -> {
                        RewardOutcome acknowledged = error != null || decision == null
                                ? RewardOutcome.UNCERTAIN
                                : switch (decision) {
                                    case STORED -> RewardOutcome.STORED;
                                    case DISCARDED -> RewardOutcome.DISCARDED;
                                    case REJECTED -> RewardOutcome.REJECTED;
                                    case PASS -> RewardOutcome.NOT_DELIVERED;
                                };
                        onPlayer(() -> {
                            if (error != null || decision == null) {
                                finish(RewardOutcome.UNCERTAIN, error);
                            } else if (decision == RewardDecision.PASS && player.isOnline()) {
                                deliver();
                            } else {
                                finish(acknowledged, null);
                            }
                        }, () -> finishWithoutPlayer(acknowledged, error));
                    });
        } catch (RuntimeException failure) {
            finish(RewardOutcome.UNCERTAIN, failure);
        }
    }

    private void deliver() {
        if (grant.commands().isEmpty()) {
            deliverItems(true);
            return;
        }

        try {
            Scheduler.get().run(task -> {
                boolean dispatched = true;
                try {
                    for (String command : grant.commands()) {
                        if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", grant.playerName()))) {
                            dispatched = false;
                        }
                    }
                } catch (RuntimeException failure) {
                    log(RewardOutcome.UNCERTAIN, failure);
                    dispatched = false;
                }
                boolean commandResult = dispatched;
                onPlayer(() -> deliverItems(commandResult),
                        () -> finishWithoutPlayer(RewardOutcome.UNCERTAIN, null));
            });
        } catch (RuntimeException failure) {
            finish(RewardOutcome.UNCERTAIN, failure);
        }
    }

    private void deliverItems(boolean commandsDispatched) {
        if (!player.isOnline()) {
            finishWithoutPlayer(grant.commands().isEmpty() ? RewardOutcome.NOT_DELIVERED : RewardOutcome.UNCERTAIN, null);
            return;
        }
        try {
            Location location = player.getLocation();
            for (ItemStack item : grant.items()) {
                for (ItemStack leftover : player.getInventory().addItem(item).values()) {
                    location.getWorld().dropItem(location, leftover);
                }
            }
            finish(commandsDispatched ? RewardOutcome.DELIVERED : RewardOutcome.UNCERTAIN, null);
        } catch (RuntimeException failure) {
            finish(RewardOutcome.UNCERTAIN, failure);
        }
    }

    private void onPlayer(Runnable action, Runnable retired) {
        try {
            Scheduler.get().run(player, task -> {
                if (finished.get()) return;
                try {
                    action.run();
                } catch (RuntimeException failure) {
                    finish(RewardOutcome.UNCERTAIN, failure);
                }
            }, retired);
        } catch (RuntimeException failure) {
            finishWithoutPlayer(RewardOutcome.UNCERTAIN, failure);
        }
    }

    private void finish(RewardOutcome outcome, Throwable failure) {
        if (!finished.compareAndSet(false, true)) return;
        log(outcome, failure);
        try {
            Bukkit.getPluginManager().callEvent(new PlayerRewardEvent(player, grant, outcome));
        } finally {
            result.complete(outcome);
        }
    }

    private void finishWithoutPlayer(RewardOutcome outcome, Throwable failure) {
        if (!finished.compareAndSet(false, true)) return;
        log(outcome, failure);
        result.complete(outcome);
    }

    private void log(RewardOutcome outcome, Throwable failure) {
        if (outcome != RewardOutcome.UNCERTAIN && outcome != RewardOutcome.NOT_DELIVERED) return;
        String message = "AFK reward " + grant.operationId() + " for " + grant.playerId()
                + " (" + grant.zone() + "/" + grant.rewardId() + "): " + outcome
                + "; default delivery will not be retried automatically.";
        if (failure == null) Bukkit.getLogger().warning(message);
        else Bukkit.getLogger().log(Level.WARNING, message, failure);
    }
}

