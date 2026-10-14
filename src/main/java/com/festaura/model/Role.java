package com.festaura.model;

/**
 * The 6 roles from the blueprint, with Judge and Volunteer split into two
 * distinct values since they do different things (Judge submits scores,
 * Volunteer scans entry) even though the blueprint's role table lists them
 * as one combined row.
 */
public enum Role {
    SUPER_ADMIN,
    COORDINATOR,
    EVENT_MANAGER,
    PARTICIPANT,
    JUDGE,
    VOLUNTEER,
    SPONSOR
}
