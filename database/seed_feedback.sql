-- ============================================================
--  FestAura demo feedback (Phase 9)
--  Run AFTER seed_demo.sql:   mysql -u <user> -p festaura_db < database/seed_feedback.sql
--  Safe to re-run: it removes only feedback written by @demo.festaura.com accounts first.
--  Adds a 1-5 star rating (and usually a short comment) from a share of the demo participants
--  who attended finished or ongoing events, so Feedback Analytics has something to show.
-- ============================================================

USE festaura_db;

DELETE FROM feedback WHERE user_id IN (SELECT user_id FROM users WHERE email LIKE '%@demo.festaura.com');

-- Interested participants (category = user_id % 4 + 1) rate higher than the rest.
INSERT INTO feedback (event_id, user_id, rating, comment, submitted_at)
SELECT el.event_id, el.user_id,
       LEAST(5, GREATEST(1, 3 + IF(e.category_id = el.user_id % 4 + 1, 1, 0) + (CRC32(CONCAT('r', el.user_id, el.event_id)) % 3) - 1
                            - IF(e.entry_fee >= 150, 1, 0))) AS rating,
       ELT(1 + CRC32(CONCAT('c', el.user_id, el.event_id)) % 8,
           'Well organised and great energy',
           'Great judges and a lovely venue',
           'Long waiting time at the gate',
           'Loved the competition, would join again',
           'Sound system was poor and the schedule ran late',
           'Friendly volunteers and smooth entry',
           'Registration fee felt too high',
           NULL),
       el.entry_time + INTERVAL 1 DAY
FROM entry_logs el
JOIN events e ON e.event_id = el.event_id AND e.rulebook_path = 'demo'
JOIN users u ON u.user_id = el.user_id AND u.email LIKE 'participant%@demo.festaura.com'
WHERE el.result = 'GRANTED'
  AND CRC32(CONCAT('f', el.user_id, '-', el.event_id)) % 100 < 35
GROUP BY el.user_id, el.event_id;

SELECT COUNT(*) AS feedback_rows, ROUND(AVG(rating), 2) AS average_rating FROM feedback;
