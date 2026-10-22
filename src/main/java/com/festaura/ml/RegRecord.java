package com.festaura.ml;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * One active registration as the no-show model sees it. {@code attended} is only meaningful for
 * registrations of finished events (the training set).
 */
public record RegRecord(int userId, int eventId, int categoryId, double fee,
                        LocalDateTime registeredAt, LocalDate eventDate, boolean attended) {

    /** Days between registering and the event; never negative. */
    public double leadDays() {
        if (registeredAt == null || eventDate == null) return 0;
        return Math.max(0, ChronoUnit.DAYS.between(registeredAt.toLocalDate(), eventDate));
    }
}
