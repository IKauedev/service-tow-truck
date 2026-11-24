package com.queuesystem.domain;

/** How a counter picks the next queue when several have people waiting. */
public enum SelectionStrategy {
    /** Always the first non-empty queue in the counter's order. Later queues may starve. */
    STRICT_PRIORITY,
    /**
     * Smooth weighted round-robin among non-empty queues. With weights P=2, N=1 the
     * counter calls P, N, P, P, N, P… (2 priority for each general), and when one queue
     * is empty the others are served without gaps.
     */
    WEIGHTED
}
