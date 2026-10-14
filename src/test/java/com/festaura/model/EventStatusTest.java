package com.festaura.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventStatusTest {

    @Test
    void flowFollowsFeature2Order() {
        EventStatus[] expected = {EventStatus.DRAFT, EventStatus.PUBLISHED, EventStatus.REG_OPEN,
                EventStatus.REG_CLOSED, EventStatus.ONGOING, EventStatus.RESULTS_DECLARED, EventStatus.CLOSED};
        EventStatus s = EventStatus.DRAFT;
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], s);
            s = s.next();
        }
        assertNull(s);
    }

    @Test
    void editableOnlyBeforeOngoing() {
        assertTrue(EventStatus.DRAFT.isEditable());
        assertTrue(EventStatus.REG_CLOSED.isEditable());
        assertFalse(EventStatus.ONGOING.isEditable());
        assertFalse(EventStatus.CLOSED.isEditable());
    }

    @Test
    void draftHiddenFromParticipants() {
        assertFalse(EventStatus.DRAFT.isVisibleToParticipants());
        assertTrue(EventStatus.PUBLISHED.isVisibleToParticipants());
    }

    @Test
    void seatsLeftHandlesCapAndNoCap() {
        Event e = new Event();
        e.setMaxParticipants(10);
        e.setRegisteredCount(4);
        assertEquals(6, e.getSeatsLeft());
        e.setRegisteredCount(12);
        assertEquals(0, e.getSeatsLeft());
        e.setMaxParticipants(0);
        assertEquals(-1, e.getSeatsLeft());
    }
}
