package com.artillexstudios.axafkzone.api.events;

import com.artillexstudios.axafkzone.api.rewards.RewardGrant;
import com.artillexstudios.axafkzone.api.rewards.RewardOutcome;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/** Non-cancellable notification of the terminal processing outcome on the player's scheduler. */
public final class PlayerRewardEvent extends PlayerEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final RewardGrant grant;
    private final RewardOutcome outcome;

    public PlayerRewardEvent(@NotNull Player player, @NotNull RewardGrant grant, @NotNull RewardOutcome outcome) {
        super(player);
        this.grant = Objects.requireNonNull(grant);
        this.outcome = Objects.requireNonNull(outcome);
    }

    @NotNull
    public RewardGrant getGrant() {
        return grant;
    }

    @NotNull
    public RewardOutcome getOutcome() {
        return outcome;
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
