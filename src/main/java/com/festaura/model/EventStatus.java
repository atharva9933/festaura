package com.festaura.model;

/**
 * Mirrors the status flow from Feature 2 exactly:
 * Draft -> Published -> Registration Open -> Registration Closed
 *       -> Ongoing -> Results Declared -> Closed
 */
public enum EventStatus {
    DRAFT("Draft"),
    PUBLISHED("Published"),
    REG_OPEN("Registration Open"),
    REG_CLOSED("Registration Closed"),
    ONGOING("Ongoing"),
    RESULTS_DECLARED("Results Declared"),
    CLOSED("Closed");

    private final String label;

    EventStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** The only status this one may move to, or null when the flow is finished. */
    public EventStatus next() {
        EventStatus[] all = values();
        return ordinal() + 1 < all.length ? all[ordinal() + 1] : null;
    }

    /** Event details can be edited until the event starts. */
    public boolean isEditable() {
        return ordinal() < ONGOING.ordinal();
    }

    /** Participants only see events once they are published. */
    public boolean isVisibleToParticipants() {
        return this != DRAFT;
    }

    @Override
    public String toString() {
        return label;
    }
}
