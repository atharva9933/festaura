package com.festaura.live;

import com.festaura.service.PulseService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Every Pulse query runs against the real schema and gives sensible numbers on the demo seed. */
class LivePulseTest {

    @Test
    void snapshotRunsOnSeedData() throws Exception {
        assumeTrue(LiveDb.available(), "no database");
        assumeTrue(LiveDb.count("SELECT COUNT(*) FROM users WHERE email LIKE '%@demo.festaura.com'") > 100, "demo seed not loaded");

        PulseService.Snapshot s = new PulseService().snapshot();

        assertNotNull(s);
        assertTrue(s.counts().registrations() > 0);
        assertFalse(s.trend().isEmpty());
        assertFalse(s.leaderboard().isEmpty());
        assertFalse(s.heatmap().venues().isEmpty());
        assertFalse(s.topEvents().isEmpty());
        System.out.println("Pulse live: " + s.counts() + " top=" + s.leaderboard().get(0));
    }
}
