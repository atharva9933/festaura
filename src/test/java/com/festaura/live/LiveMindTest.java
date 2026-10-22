package com.festaura.live;

import com.festaura.model.User;
import com.festaura.service.MindService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The Mind layer end to end on the seeded demo data (skipped without a DB or without the Phase 5 seed). */
class LiveMindTest {

    @Test
    void retrainRecommendAndSponsorEstimateRunOnSeedData() throws Exception {
        assumeTrue(LiveDb.available(), "no database");
        assumeTrue(LiveDb.count("SELECT COUNT(*) FROM users WHERE email LIKE '%@demo.festaura.com'") > 100, "demo seed not loaded");

        MindService mind = new MindService();
        MindService.TrainingReport report = mind.retrain();

        assertTrue(report.modelUsed());
        assertTrue(report.accuracy() > 0.6, "no-show accuracy was " + report.accuracy());
        assertFalse(report.clusterSizes().isEmpty());
        assertEquals(LiveDb.count("SELECT COUNT(*) FROM ml_predictions"), report.predictions());

        int userId = LiveDb.count("SELECT MIN(user_id) FROM users WHERE email LIKE 'participant%@demo.festaura.com'");
        User user = new User();
        user.setUserId(userId);
        assertFalse(mind.recommendFor(user).isEmpty());
        assertTrue(LiveDb.count("SELECT COUNT(*) FROM ml_recommendations WHERE user_id = ?", userId) > 0);

        MindService.SponsorEstimate est = mind.sponsorEstimate();
        assertTrue(est.footfall().expected() > 0);
        assertTrue(est.footfall().low() <= est.footfall().high());
        assertTrue(est.colleges() > 0);

        System.out.println("Mind live: accuracy=" + report.accuracy() + " clusters=" + report.clusterSizes()
                + " footfall=" + est.footfall());
    }
}
