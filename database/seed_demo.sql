-- ============================================================
--  FestAura demo seed data (Phase 5)
--  Run AFTER schema.sql:   mysql -u <user> -p festaura_db < database/seed_demo.sql
--  Safe to re-run: it first removes its own earlier rows, and never touches
--  rows you created yourself. Seed rows are recognised by:
--    users      email ends with @demo.festaura.com
--    colleges   logo_path = 'demo'
--    events     (in "FestAura 2026") rulebook_path = 'demo'
--    venues     location ends with '(demo)'
--    finance    transactions.description starts with 'demo:'
--  Every demo account's password is:  Admin@123
--  Result: 15 colleges, 40 events in FestAura 2026 (+40 past events in a
--  closed "FestAura 2025" fest), 200 participants, ~1000 registrations
--  each fest, attendance history (entry_logs) for no-show prediction.
-- ============================================================

USE festaura_db;

-- ---------- 0. Clean up an earlier run ----------
DELETE FROM fests WHERE fest_name = 'FestAura 2025' AND theme = 'Roots (demo)';
DELETE FROM transactions WHERE description LIKE 'demo:%';
DELETE FROM schedules WHERE version = 99;
DELETE FROM events WHERE rulebook_path = 'demo';
DELETE FROM venues WHERE location LIKE '%(demo)';
DELETE FROM payments WHERE transaction_ref LIKE 'DEMO-%';
DELETE FROM users WHERE email LIKE '%@demo.festaura.com';
DELETE FROM colleges WHERE logo_path = 'demo';

SET @pw := '$2a$10$KIsTSsSLTy1sp/7Axat4qODqJLr7Jdtr4qRJc0c2r6XwO3cxCpC72';  -- Admin@123
SET @r_coord := (SELECT role_id FROM roles WHERE role_name = 'COORDINATOR');
SET @r_mgr   := (SELECT role_id FROM roles WHERE role_name = 'EVENT_MANAGER');
SET @r_part  := (SELECT role_id FROM roles WHERE role_name = 'PARTICIPANT');
SET @r_judge := (SELECT role_id FROM roles WHERE role_name = 'JUDGE');
SET @r_vol   := (SELECT role_id FROM roles WHERE role_name = 'VOLUNTEER');
SET @r_spon  := (SELECT role_id FROM roles WHERE role_name = 'SPONSOR');
SET @admin   := (SELECT user_id FROM users WHERE email = 'admin@festaura.com');
SET @fest_cur := (SELECT MIN(fest_id) FROM fests WHERE fest_name = 'FestAura 2026');

-- helper number table 1..1000 (dropped at the end)
DROP TABLE IF EXISTS _seed_seq;
CREATE TABLE _seed_seq (n INT PRIMARY KEY);
INSERT INTO _seed_seq (n)
SELECT a.d + 10 * b.d + 100 * c.d + 1
FROM (SELECT 0 d UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
      UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) a,
     (SELECT 0 d UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
      UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) b,
     (SELECT 0 d UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
      UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) c;

-- ---------- 1. Colleges (15) ----------
INSERT INTO colleges (college_name, city, affiliation, coordinator_contact, logo_path, max_participants_per_event) VALUES
('College of Engineering Pune',            'Pune',       'SPPU',       '9800000001', 'demo', 40),
('Vishwakarma Institute of Technology',    'Pune',       'SPPU',       '9800000002', 'demo', 40),
('MIT World Peace University',             'Pune',       'Autonomous', '9800000003', 'demo', 35),
('Symbiosis Institute of Technology',      'Pune',       'Symbiosis',  '9800000004', 'demo', 35),
('Fergusson College',                      'Pune',       'SPPU',       '9800000005', 'demo', 30),
('Modern College of Arts and Science',     'Pune',       'SPPU',       '9800000006', 'demo', 30),
('Sinhgad College of Engineering',         'Pune',       'SPPU',       '9800000007', 'demo', 40),
('D Y Patil College of Engineering',       'Pimpri',     'SPPU',       '9800000008', 'demo', 40),
('VJTI Mumbai',                            'Mumbai',     'Autonomous', '9800000009', 'demo', 30),
('KJ Somaiya College of Engineering',      'Mumbai',     'Somaiya',    '9800000010', 'demo', 30),
('Walchand College of Engineering',        'Sangli',     'Shivaji Univ','9800000011', 'demo', 25),
('Government College of Engineering',      'Aurangabad', 'BAMU',       '9800000012', 'demo', 25),
('Visvesvaraya National Institute of Tech','Nagpur',     'Autonomous', '9800000013', 'demo', 30),
('Pune Institute of Computer Technology',  'Pune',       'SPPU',       '9800000014', 'demo', 40),
('Cummins College of Engineering',         'Pune',       'SPPU',       '9800000015', 'demo', 30);
SET @c0 := LAST_INSERT_ID();   -- ids @c0 .. @c0+14 are consecutive for a plain multi-row insert

-- ---------- 2. Staff users ----------
-- 15 coordinators (one per college)
INSERT INTO users (full_name, email, password_hash, phone, role_id, college_id)
SELECT CONCAT('Coordinator ', s.n), CONCAT('coordinator', LPAD(s.n, 2, '0'), '@demo.festaura.com'),
       @pw, CONCAT('98000000', LPAD(s.n, 2, '0')), @r_coord, @c0 + s.n - 1
FROM _seed_seq s WHERE s.n <= 15;
INSERT INTO coordinators (user_id, college_id)
SELECT user_id, college_id FROM users WHERE email LIKE 'coordinator%@demo.festaura.com';

-- 3 event managers, 3 judges, 5 volunteers, 3 sponsors
INSERT INTO users (full_name, email, password_hash, phone, role_id, college_id)
SELECT CONCAT('Event Manager ', s.n), CONCAT('eventmanager', s.n, '@demo.festaura.com'), @pw,
       CONCAT('97000000', LPAD(s.n, 2, '0')), @r_mgr, @c0 + s.n - 1 FROM _seed_seq s WHERE s.n <= 3;
INSERT INTO users (full_name, email, password_hash, phone, role_id, college_id)
SELECT CONCAT('Judge ', s.n), CONCAT('judge', s.n, '@demo.festaura.com'), @pw,
       CONCAT('96000000', LPAD(s.n, 2, '0')), @r_judge, NULL FROM _seed_seq s WHERE s.n <= 3;
INSERT INTO users (full_name, email, password_hash, phone, role_id, college_id)
SELECT CONCAT('Volunteer ', s.n), CONCAT('volunteer', s.n, '@demo.festaura.com'), @pw,
       CONCAT('95000000', LPAD(s.n, 2, '0')), @r_vol, @c0 + s.n - 1 FROM _seed_seq s WHERE s.n <= 5;
INSERT INTO users (full_name, email, password_hash, phone, role_id, college_id)
SELECT CONCAT('Sponsor ', s.n), CONCAT('sponsor', s.n, '@demo.festaura.com'), @pw,
       CONCAT('94000000', LPAD(s.n, 2, '0')), @r_spon, NULL FROM _seed_seq s WHERE s.n <= 3;

-- ---------- 3. 200 participants ----------
INSERT INTO users (full_name, email, password_hash, phone, role_id, college_id, created_at)
SELECT CONCAT(ELT(1 + s.n % 20, 'Aarav','Vivaan','Aditya','Arjun','Sai','Reyansh','Krishna','Ishaan','Shaurya','Atharva',
                                'Ananya','Diya','Saanvi','Aadhya','Myra','Anika','Pari','Riya','Kavya','Meera'),
              ' ',
              ELT(1 + (s.n * 7) % 20, 'Sharma','Patil','Deshmukh','Joshi','Kulkarni','Mehta','Shah','Iyer','Nair','Reddy',
                                      'Gupta','Singh','Khan','Pawar','Jadhav','More','Kale','Bhosale','Chavan','Gaikwad')),
       CONCAT('participant', LPAD(s.n, 3, '0'), '@demo.festaura.com'), @pw,
       CONCAT('90000', LPAD(s.n, 5, '0')), @r_part, @c0 + (s.n % 15),
       '2025-07-15 10:00:00' + INTERVAL (s.n * 37) % 20000 MINUTE
FROM _seed_seq s WHERE s.n <= 200;

-- ---------- 4. Fests, venues ----------
UPDATE fests SET status = 'LIVE' WHERE fest_id = @fest_cur AND status = 'DRAFT';
INSERT INTO fests (fest_name, theme, start_date, end_date, status, created_by)
VALUES ('FestAura 2025', 'Roots (demo)', '2025-09-10', '2025-09-12', 'CLOSED', @admin);
SET @fest_past := LAST_INSERT_ID();

INSERT INTO venues (fest_id, venue_name, location, capacity)
SELECT f.fest_id, v.name, CONCAT(v.loc, ' (demo)'), v.cap
FROM (SELECT @fest_cur AS fest_id UNION ALL SELECT @fest_past) f,
     (SELECT 'Main Auditorium' name, 'Admin Block' loc, 800 cap UNION ALL
      SELECT 'Open Air Theatre', 'Central Lawn', 1500 UNION ALL
      SELECT 'Seminar Hall A', 'Block A, 2nd floor', 200 UNION ALL
      SELECT 'Computer Lab 1', 'Block B, ground floor', 80 UNION ALL
      SELECT 'Sports Ground', 'South Campus', 600 UNION ALL
      SELECT 'Library Hall', 'Library, 1st floor', 150) v;

-- ---------- 5. Events ----------
DROP TABLE IF EXISTS _seed_events;
CREATE TABLE _seed_events (n INT PRIMARY KEY, name VARCHAR(100), category_id INT);
INSERT INTO _seed_events (n, name, category_id) VALUES
(1,'Hackathon 24',1),(2,'Code Clash',1),(3,'Web Wizards',1),(4,'AI Quiz',1),(5,'Robo Race',1),
(6,'Circuit Debug',1),(7,'Capture the Flag',1),(8,'App Showdown',1),(9,'Data Dash',1),(10,'Tech Treasure Hunt',1),
(11,'Solo Singing',2),(12,'Group Dance',2),(13,'Battle of Bands',2),(14,'Fashion Walk',2),(15,'Street Play',2),
(16,'Mono Act',2),(17,'Rangoli',2),(18,'Mehendi',2),(19,'Duet Dance',2),(20,'Instrumental Solo',2),
(21,'Football',3),(22,'Box Cricket',3),(23,'Basketball 3x3',3),(24,'Chess Open',3),(25,'Table Tennis',3),
(26,'Badminton Singles',3),(27,'Kabaddi',3),(28,'Volleyball',3),(29,'Tug of War',3),(30,'Esports Arena',3),
(31,'Debate',4),(32,'Extempore',4),(33,'Poetry Slam',4),(34,'Quiz Mania',4),(35,'Creative Writing',4),
(36,'Storytelling',4),(37,'Book Review',4),(38,'Just A Minute',4),(39,'Shayari Night',4),(40,'Model UN',4);

SET @mgr := (SELECT MIN(user_id) FROM users WHERE email = 'eventmanager1@demo.festaura.com');

INSERT INTO events (fest_id, category_id, name, description, max_participants, team_type, min_team_size, max_team_size,
                    entry_fee, rulebook_path, status, created_by, created_at)
SELECT @fest_cur, e.category_id, e.name,
       CONCAT(e.name, ' - inter-college competition at FestAura 2026.'),
       40 + (e.n % 5) * 20,
       CASE e.n % 8 WHEN 0 THEN 'DUO' WHEN 4 THEN 'TEAM' ELSE 'SOLO' END,
       CASE e.n % 8 WHEN 0 THEN 2 WHEN 4 THEN 3 ELSE 1 END,
       CASE e.n % 8 WHEN 0 THEN 2 WHEN 4 THEN 5 ELSE 1 END,
       CASE WHEN e.n % 3 = 0 THEN 0 ELSE 50 * (1 + e.n % 4) END,
       'demo',
       CASE e.n % 10 WHEN 0 THEN 'PUBLISHED' WHEN 1 THEN 'REG_CLOSED' WHEN 2 THEN 'ONGOING' ELSE 'REG_OPEN' END,
       @mgr, '2026-07-20 10:00:00'
FROM _seed_events e;

INSERT INTO events (fest_id, category_id, name, description, max_participants, team_type, min_team_size, max_team_size,
                    entry_fee, rulebook_path, status, created_by, created_at)
SELECT @fest_past, e.category_id, e.name,
       CONCAT(e.name, ' - inter-college competition at FestAura 2025.'),
       40 + (e.n % 5) * 20,
       CASE e.n % 8 WHEN 0 THEN 'DUO' WHEN 4 THEN 'TEAM' ELSE 'SOLO' END,
       CASE e.n % 8 WHEN 0 THEN 2 WHEN 4 THEN 3 ELSE 1 END,
       CASE e.n % 8 WHEN 0 THEN 2 WHEN 4 THEN 5 ELSE 1 END,
       CASE WHEN e.n % 3 = 0 THEN 0 ELSE 50 * (1 + e.n % 4) END,
       'demo', 'CLOSED', @mgr, '2025-07-20 10:00:00'
FROM _seed_events e;

-- ---------- 6. Schedules (conflict-free: each event gets its own venue/day/time slot) ----------
INSERT INTO schedules (fest_id, version, status, published_at) VALUES (@fest_cur, 99, 'PUBLISHED', '2026-08-01 09:00:00');
SET @sch_cur := LAST_INSERT_ID();
INSERT INTO schedules (fest_id, version, status, published_at) VALUES (@fest_past, 99, 'PUBLISHED', '2025-08-01 09:00:00');
SET @sch_past := LAST_INSERT_ID();

INSERT INTO schedule_slots (schedule_id, event_id, venue_id, slot_date, start_time, end_time)
SELECT IF(e.fest_id = @fest_cur, @sch_cur, @sch_past), e.event_id,
       v.venue_id,
       (SELECT f.start_date FROM fests f WHERE f.fest_id = e.fest_id) + INTERVAL (((se.n - 1) DIV 6) % 3) DAY,
       ELT(1 + ((se.n - 1) DIV 18) % 3, '09:00:00', '11:30:00', '14:00:00'),
       ELT(1 + ((se.n - 1) DIV 18) % 3, '11:00:00', '13:30:00', '16:00:00')
FROM events e
JOIN _seed_events se ON se.name = e.name
JOIN (SELECT venue_id, fest_id, ROW_NUMBER() OVER (PARTITION BY fest_id ORDER BY venue_id) AS rn
      FROM venues WHERE location LIKE '%(demo)') v
  ON v.fest_id = e.fest_id AND v.rn = (se.n - 1) % 6 + 1
WHERE e.rulebook_path = 'demo';

-- ---------- 7. Registrations ----------
-- Each participant "likes" one category (user_id % 4 + 1) and registers for ~35% of its events
-- but only ~6% of the others. Deterministic (CRC32), so the data is the same on every run.
INSERT INTO event_registrations (event_id, user_id, registered_at, status)
SELECT e.event_id, u.user_id,
       '2026-08-01 09:00:00' + INTERVAL CRC32(CONCAT('t', u.user_id, '-', e.event_id)) % 40000 MINUTE,
       IF(CRC32(CONCAT('c', u.user_id, '-', e.event_id)) % 100 < 4, 'CANCELLED', 'REGISTERED')
FROM users u JOIN events e ON e.fest_id = @fest_cur AND e.rulebook_path = 'demo' AND e.status <> 'PUBLISHED'
WHERE u.email LIKE 'participant%@demo.festaura.com'
  AND CRC32(CONCAT(u.user_id, '-', e.event_id)) % 100 < IF(e.category_id = u.user_id % 4 + 1, 35, 6);

INSERT INTO event_registrations (event_id, user_id, registered_at, status)
SELECT e.event_id, u.user_id,
       '2025-08-01 09:00:00' + INTERVAL CRC32(CONCAT('t', u.user_id, '-', e.event_id)) % 40000 MINUTE,
       IF(CRC32(CONCAT('c', u.user_id, '-', e.event_id)) % 100 < 4, 'CANCELLED', 'REGISTERED')
FROM users u JOIN events e ON e.fest_id = @fest_past
WHERE u.email LIKE 'participant%@demo.festaura.com'
  AND CRC32(CONCAT(u.user_id, '-', e.event_id)) % 100 < IF(e.category_id = u.user_id % 4 + 1, 40, 8);

-- ---------- 8. Attendance history (past fest + ongoing events) ----------
-- Interested participants attend ~88% of the time, others ~48%; paid events lose a few more no-shows.
-- This gives the J48 no-show model a real pattern to learn.
INSERT INTO entry_logs (user_id, event_id, entry_method, entry_time, result, reason)
SELECT r.user_id, r.event_id, IF(CRC32(CONCAT('m', r.user_id, r.event_id)) % 4 = 0, 'FACE', 'QR'),
       (SELECT f.start_date FROM fests f WHERE f.fest_id = e.fest_id) + INTERVAL 10 HOUR
         + INTERVAL CRC32(CONCAT('e', r.user_id, r.event_id)) % 1500 MINUTE,
       'GRANTED', NULL
FROM event_registrations r
JOIN events e ON e.event_id = r.event_id AND e.rulebook_path = 'demo'
JOIN users u ON u.user_id = r.user_id
WHERE r.status = 'REGISTERED'
  AND (e.status = 'CLOSED' OR e.status = 'ONGOING')
  AND CRC32(CONCAT('a', r.user_id, '-', r.event_id)) % 100 < IF(e.category_id = u.user_id % 4 + 1, 88, 48);

-- ---------- 9. Payments + finance ----------
INSERT INTO payments (user_id, event_id, amount, payment_method, payment_status, transaction_ref, paid_at)
SELECT r.user_id, r.event_id, e.entry_fee,
       ELT(1 + CRC32(CONCAT('p', r.user_id, r.event_id)) % 3, 'UPI', 'CARD', 'CASH'), 'PAID',
       CONCAT('DEMO-', r.user_id, '-', r.event_id), r.registered_at
FROM event_registrations r JOIN events e ON e.event_id = r.event_id AND e.rulebook_path = 'demo'
WHERE r.status = 'REGISTERED' AND e.entry_fee > 0;

INSERT INTO transactions (payment_id, fest_id, type, category, amount, description, transaction_date)
SELECT p.payment_id, e.fest_id, 'INCOME', 'Registration Fee', p.amount,
       CONCAT('demo: fee for ', e.name), DATE(p.paid_at)
FROM payments p JOIN events e ON e.event_id = p.event_id
WHERE p.transaction_ref LIKE 'DEMO-%';

INSERT INTO transactions (fest_id, type, category, amount, description, transaction_date)
SELECT f.fest_id, t.type, t.category, t.amount, CONCAT('demo: ', t.descr), f.start_date
FROM (SELECT @fest_cur AS fest_id, start_date FROM fests WHERE fest_id = @fest_cur
      UNION ALL SELECT fest_id, start_date FROM fests WHERE fest_id = @fest_past) f,
     (SELECT 'INCOME' type, 'Sponsorship' category, 150000 amount, 'Title sponsor' descr UNION ALL
      SELECT 'INCOME', 'Sponsorship', 60000, 'Gold sponsors' UNION ALL
      SELECT 'EXPENSE', 'Venue', 45000, 'Venue and stage hire' UNION ALL
      SELECT 'EXPENSE', 'Prizes', 70000, 'Prize money and trophies' UNION ALL
      SELECT 'EXPENSE', 'Marketing', 20000, 'Posters, social media and banners' UNION ALL
      SELECT 'EXPENSE', 'Logistics', 18000, 'Food, water and volunteer kits') t;

DROP TABLE _seed_events;
DROP TABLE _seed_seq;

-- ---------- Summary ----------
SELECT 'colleges' AS item, COUNT(*) AS total FROM colleges WHERE logo_path = 'demo'
UNION ALL SELECT 'participants', COUNT(*) FROM users WHERE email LIKE 'participant%@demo.festaura.com'
UNION ALL SELECT 'events (current fest)', COUNT(*) FROM events WHERE fest_id = @fest_cur AND rulebook_path = 'demo'
UNION ALL SELECT 'events (past fest)', COUNT(*) FROM events WHERE fest_id = @fest_past
UNION ALL SELECT 'registrations', COUNT(*) FROM event_registrations
UNION ALL SELECT 'entry_logs', COUNT(*) FROM entry_logs
UNION ALL SELECT 'payments', COUNT(*) FROM payments;
