package com.artillexstudios.axafkzone.api.events;

import com.artillexstudios.axafkzone.api.rewards.RewardGrant;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * Fired on the player scheduler before commands, item delivery or delegation.
 * Cancellation suppresses the entire grant; use RewardInterceptor instead
 * for durable storage or discard with acknowledgement.
 */
public final class PlayerPreRewardEvent extends PlayerEvent implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final RewardGrant grant;
    private boolean cancelled;

    public PlayerPreRewardEvent(@NotNull Player player, @NotNull RewardGrant grant) {
        super(player);
        this.grant = Objects.requireNonNull(grant);
    }

    @NotNull
    public RewardGrant getGrant() {
        return grant;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    @Override
    @NotNull
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    @NotNull
    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
