package com.artillexstudios.axafkzone.api.rewards;

/** Decision acknowledged by the single selected reward interceptor. */
public enum RewardDecision {
    /** No side effect occurred; allow the original delivery. */
    PASS,
    /** The interceptor durably accepted responsibility for the grant. */
    STORED,
    /** The interceptor durably recorded an intentional discard. */
    DISCARDED,
    /** The interceptor definitively refused admission before any effect; do not fall back or retry. */
    REJECTED
}

