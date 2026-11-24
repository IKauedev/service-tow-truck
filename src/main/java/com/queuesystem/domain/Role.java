package com.queuesystem.domain;

public enum Role {
    /** Manages locations, counters, users and sees reports. Works in every location. */
    ADMIN,
    /** Operates counters in the locations assigned to them. */
    ATTENDANT
}
