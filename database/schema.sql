-- ============================================================
--  FestAura Database Schema — Phase 1
--  MySQL 8.4 LTS (also works on 8.0.x)
--
--  NOTE: your blueprint's table list actually names 31 tables even
--  though it says "Total: 28 tables". All 31 are here, plus one more
--  I added — `fests` — because the "Fest Creation Wizard" screen and
--  multi-fest support need somewhere to store a fest's name, theme
--  and dates, and nothing in the original list covered that.
--  => 32 tables total.
-- ============================================================

CREATE DATABASE IF NOT EXISTS festaura_db
    CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE festaura_db;

-- ---------- Identity & Access ----------

CREATE TABLE roles (
    role_id     INT AUTO_INCREMENT PRIMARY KEY,
    role_name   VARCHAR(30) NOT NULL UNIQUE
);

CREATE TABLE colleges (
    college_id                  INT AUTO_INCREMENT PRIMARY KEY,
    college_name                VARCHAR(150) NOT NULL,
    city                        VARCHAR(100),
    affiliation                 VARCHAR(150),
    coordinator_contact         VARCHAR(100),
    logo_path                   VARCHAR(255),
    max_participants_per_event  INT DEFAULT 0,
    created_at                  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE users (
    user_id        INT AUTO_INCREMENT PRIMARY KEY,
    full_name      VARCHAR(150) NOT NULL,
    email          VARCHAR(150) NOT NULL UNIQUE,
    password_hash  VARCHAR(255) NOT NULL,
    phone          VARCHAR(20),
    role_id        INT NOT NULL,
    college_id     INT NULL,
    photo_path     VARCHAR(255),
    created_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (role_id) REFERENCES roles(role_id),
    FOREIGN KEY (college_id) REFERENCES colleges(college_id) ON DELETE SET NULL
);

CREATE TABLE coordinators (
    coordinator_id  INT AUTO_INCREMENT PRIMARY KEY,
    user_id         INT NOT NULL UNIQUE,
    college_id      INT NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    FOREIGN KEY (college_id) REFERENCES colleges(college_id) ON DELETE CASCADE
);

-- ---------- Fest & Catalog ----------

CREATE TABLE fests (
    fest_id      INT AUTO_INCREMENT PRIMARY KEY,
    fest_name    VARCHAR(150) NOT NULL,
    theme        VARCHAR(150),
    start_date   DATE,
    end_date     DATE,
    status       ENUM('DRAFT','LIVE','CLOSED') DEFAULT 'DRAFT',
    created_by   INT,
    created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (created_by) REFERENCES users(user_id)
);

CREATE TABLE event_categories (
    category_id    INT AUTO_INCREMENT PRIMARY KEY,
    category_name  VARCHAR(50) NOT NULL UNIQUE
);

CREATE TABLE venues (
    venue_id    INT AUTO_INCREMENT PRIMARY KEY,
    fest_id     INT NOT NULL,
    venue_name  VARCHAR(150) NOT NULL,
    location    VARCHAR(255),
    capacity    INT,
    FOREIGN KEY (fest_id) REFERENCES fests(fest_id) ON DELETE CASCADE
);

CREATE TABLE events (
    event_id          INT AUTO_INCREMENT PRIMARY KEY,
    fest_id           INT NOT NULL,
    category_id       INT,
    name              VARCHAR(150) NOT NULL,
    description       TEXT,
    max_participants  INT,
    team_type         ENUM('SOLO','DUO','TEAM') DEFAULT 'SOLO',
    min_team_size     INT DEFAULT 1,
    max_team_size     INT DEFAULT 1,
    entry_fee         DECIMAL(10,2) DEFAULT 0,
    rulebook_path     VARCHAR(255),
    status            ENUM('DRAFT','PUBLISHED','REG_OPEN','REG_CLOSED','ONGOING','RESULTS_DECLARED','CLOSED') DEFAULT 'DRAFT',
    created_by        INT,
    created_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (fest_id) REFERENCES fests(fest_id) ON DELETE CASCADE,
    FOREIGN KEY (category_id) REFERENCES event_categories(category_id),
    FOREIGN KEY (created_by) REFERENCES users(user_id)
);

-- ---------- Teams (Feature 3 — Smart Team Formation) ----------

CREATE TABLE teams (
    team_id     INT AUTO_INCREMENT PRIMARY KEY,
    event_id    INT NOT NULL,
    team_name   VARCHAR(150) NOT NULL,
    created_by  INT NOT NULL,
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE CASCADE,
    FOREIGN KEY (created_by) REFERENCES users(user_id)
);

CREATE TABLE team_members (
    team_member_id  INT AUTO_INCREMENT PRIMARY KEY,
    team_id         INT NOT NULL,
    user_id         INT NOT NULL,
    joined_at       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uniq_team_user (team_id, user_id),
    FOREIGN KEY (team_id) REFERENCES teams(team_id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE team_requests (
    request_id          INT AUTO_INCREMENT PRIMARY KEY,
    team_id             INT NOT NULL,
    requesting_user_id  INT NOT NULL,
    status              ENUM('PENDING','ACCEPTED','REJECTED') DEFAULT 'PENDING',
    created_at          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (team_id) REFERENCES teams(team_id) ON DELETE CASCADE,
    FOREIGN KEY (requesting_user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

-- ---------- Registration ----------

CREATE TABLE event_registrations (
    registration_id  INT AUTO_INCREMENT PRIMARY KEY,
    event_id         INT NOT NULL,
    user_id          INT NOT NULL,
    team_id          INT NULL,
    registered_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    status           ENUM('REGISTERED','CANCELLED') DEFAULT 'REGISTERED',
    UNIQUE KEY uniq_event_user (event_id, user_id),
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    FOREIGN KEY (team_id) REFERENCES teams(team_id) ON DELETE SET NULL
);

-- ---------- Scheduling (Feature 4 — Dynamic Schedule Builder) ----------

CREATE TABLE schedules (
    schedule_id   INT AUTO_INCREMENT PRIMARY KEY,
    fest_id       INT NOT NULL,
    version       INT DEFAULT 1,
    status        ENUM('DRAFT','PUBLISHED') DEFAULT 'DRAFT',
    published_at  TIMESTAMP NULL,
    FOREIGN KEY (fest_id) REFERENCES fests(fest_id) ON DELETE CASCADE
);

CREATE TABLE schedule_slots (
    slot_id      INT AUTO_INCREMENT PRIMARY KEY,
    schedule_id  INT NOT NULL,
    event_id     INT NOT NULL UNIQUE,
    venue_id     INT NOT NULL,
    slot_date    DATE NOT NULL,
    start_time   TIME NOT NULL,
    end_time     TIME NOT NULL,
    FOREIGN KEY (schedule_id) REFERENCES schedules(schedule_id) ON DELETE CASCADE,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE CASCADE,
    FOREIGN KEY (venue_id) REFERENCES venues(venue_id)
);

-- ---------- Entry & Vision (Block 2) ----------

CREATE TABLE entry_logs (
    entry_log_id   INT AUTO_INCREMENT PRIMARY KEY,
    user_id        INT NOT NULL,
    event_id       INT NOT NULL,
    entry_method   ENUM('QR','FACE') NOT NULL,
    entry_time     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    volunteer_id   INT NULL,
    result         ENUM('GRANTED','DENIED') NOT NULL,
    reason         VARCHAR(120) NULL,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE CASCADE,
    FOREIGN KEY (volunteer_id) REFERENCES users(user_id)
);

CREATE TABLE face_encodings (
    encoding_id    INT AUTO_INCREMENT PRIMARY KEY,
    user_id        INT NOT NULL UNIQUE,
    encoding_data  LONGTEXT NOT NULL,
    photo_path     VARCHAR(255),
    created_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

-- ---------- Results & Certificates ----------

CREATE TABLE results (
    result_id     INT AUTO_INCREMENT PRIMARY KEY,
    event_id      INT NOT NULL,
    position      INT NOT NULL,
    team_id       INT NULL,
    user_id       INT NULL,
    declared_by   INT,
    declared_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE CASCADE,
    FOREIGN KEY (team_id) REFERENCES teams(team_id),
    FOREIGN KEY (user_id) REFERENCES users(user_id),
    FOREIGN KEY (declared_by) REFERENCES users(user_id)
);

CREATE TABLE scores (
    score_id      INT AUTO_INCREMENT PRIMARY KEY,
    event_id      INT NOT NULL,
    judge_id      INT NOT NULL,
    team_id       INT NULL,
    user_id       INT NULL,
    score_value   DECIMAL(6,2) NOT NULL,
    remarks       VARCHAR(255),
    submitted_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE CASCADE,
    FOREIGN KEY (judge_id) REFERENCES users(user_id),
    FOREIGN KEY (team_id) REFERENCES teams(team_id),
    FOREIGN KEY (user_id) REFERENCES users(user_id)
);

CREATE TABLE certificates (
    certificate_id    INT AUTO_INCREMENT PRIMARY KEY,
    result_id         INT NOT NULL,
    user_id           INT NOT NULL,
    certificate_code  VARCHAR(50) NOT NULL UNIQUE,
    pdf_path          VARCHAR(255),
    issued_at         TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (result_id) REFERENCES results(result_id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(user_id)
);

-- ---------- Feedback ----------

CREATE TABLE feedback (
    feedback_id   INT AUTO_INCREMENT PRIMARY KEY,
    event_id      INT NOT NULL,
    user_id       INT NOT NULL,
    rating        INT NOT NULL,
    comment       TEXT,
    submitted_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE feedback_responses (
    response_id     INT AUTO_INCREMENT PRIMARY KEY,
    feedback_id     INT NOT NULL,
    question_label  VARCHAR(150) NOT NULL,
    response_text   TEXT,
    FOREIGN KEY (feedback_id) REFERENCES feedback(feedback_id) ON DELETE CASCADE
);

-- ---------- Sponsors ----------

CREATE TABLE sponsors (
    sponsor_id      INT AUTO_INCREMENT PRIMARY KEY,
    company_name    VARCHAR(150) NOT NULL,
    contact_person  VARCHAR(150),
    email           VARCHAR(150),
    phone           VARCHAR(20),
    logo_path       VARCHAR(255),
    tier            VARCHAR(50),
    user_id         INT NULL,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE SET NULL
);

CREATE TABLE sponsorship_amounts (
    sponsorship_id  INT AUTO_INCREMENT PRIMARY KEY,
    sponsor_id      INT NOT NULL,
    fest_id         INT NOT NULL,
    amount          DECIMAL(12,2) NOT NULL,
    payment_date    DATE,
    notes           VARCHAR(255),
    FOREIGN KEY (sponsor_id) REFERENCES sponsors(sponsor_id) ON DELETE CASCADE,
    FOREIGN KEY (fest_id) REFERENCES fests(fest_id) ON DELETE CASCADE
);

-- ---------- Volunteers ----------

CREATE TABLE volunteers (
    volunteer_id  INT AUTO_INCREMENT PRIMARY KEY,
    user_id       INT NOT NULL UNIQUE,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE volunteer_duties (
    duty_id         INT AUTO_INCREMENT PRIMARY KEY,
    volunteer_id    INT NOT NULL,
    event_id        INT NULL,
    venue_id        INT NULL,
    shift_start     DATETIME,
    shift_end       DATETIME,
    check_in_time   DATETIME NULL,
    check_out_time  DATETIME NULL,
    FOREIGN KEY (volunteer_id) REFERENCES volunteers(volunteer_id) ON DELETE CASCADE,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE SET NULL,
    FOREIGN KEY (venue_id) REFERENCES venues(venue_id) ON DELETE SET NULL
);

-- ---------- Communication (Block 5) ----------

CREATE TABLE notifications (
    notification_id  INT AUTO_INCREMENT PRIMARY KEY,
    user_id          INT NOT NULL,
    title            VARCHAR(150),
    message          TEXT,
    is_read          BOOLEAN DEFAULT FALSE,
    created_at       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE email_logs (
    email_log_id     INT AUTO_INCREMENT PRIMARY KEY,
    recipient_email  VARCHAR(150) NOT NULL,
    subject          VARCHAR(255),
    trigger_type     VARCHAR(50),
    sent_at          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    status           ENUM('SENT','FAILED') DEFAULT 'SENT',
    error_message    VARCHAR(255) NULL
);

-- ---------- Finance ----------

CREATE TABLE payments (
    payment_id       INT AUTO_INCREMENT PRIMARY KEY,
    user_id          INT NOT NULL,
    event_id         INT NULL,
    amount           DECIMAL(10,2) NOT NULL,
    payment_method   VARCHAR(50),
    payment_status   ENUM('PENDING','PAID','FAILED','REFUNDED') DEFAULT 'PENDING',
    transaction_ref  VARCHAR(100),
    paid_at          TIMESTAMP NULL,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE SET NULL
);

CREATE TABLE transactions (
    transaction_id    INT AUTO_INCREMENT PRIMARY KEY,
    payment_id        INT NULL,
    fest_id           INT NOT NULL,
    type              ENUM('INCOME','EXPENSE') NOT NULL,
    category          VARCHAR(100),
    amount            DECIMAL(12,2) NOT NULL,
    description       VARCHAR(255),
    transaction_date  DATE DEFAULT (CURRENT_DATE),
    FOREIGN KEY (payment_id) REFERENCES payments(payment_id) ON DELETE SET NULL,
    FOREIGN KEY (fest_id) REFERENCES fests(fest_id) ON DELETE CASCADE
);

-- ---------- FestAura Mind — ML (Block 3) ----------

CREATE TABLE ml_recommendations (
    recommendation_id  INT AUTO_INCREMENT PRIMARY KEY,
    user_id             INT NOT NULL,
    event_id            INT NOT NULL,
    score               DECIMAL(5,4),
    algorithm           VARCHAR(50),
    generated_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE CASCADE
);

CREATE TABLE ml_clusters (
    cluster_id     INT AUTO_INCREMENT PRIMARY KEY,
    user_id        INT NOT NULL,
    cluster_label  VARCHAR(50),
    generated_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE ml_predictions (
    prediction_id          INT AUTO_INCREMENT PRIMARY KEY,
    event_id               INT NOT NULL,
    user_id                INT NOT NULL,
    predicted_attendance   ENUM('LIKELY','UNLIKELY') NOT NULL,
    probability            DECIMAL(5,4),
    generated_at           TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (event_id) REFERENCES events(event_id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

-- ============================================================
--  Seed data — lets you log in and see data immediately
-- ============================================================

INSERT INTO roles (role_name) VALUES
('SUPER_ADMIN'),('COORDINATOR'),('EVENT_MANAGER'),('PARTICIPANT'),('JUDGE'),('VOLUNTEER'),('SPONSOR');

INSERT INTO event_categories (category_name) VALUES
('Technical'),('Cultural'),('Sports'),('Literary');

-- Password is: Admin@123
-- (real bcrypt hash, cost factor 10, with the "$2a$" prefix — the only
--  prefix org.mindrot:jbcrypt 0.4, used by this app, accepts)
INSERT INTO users (full_name, email, password_hash, role_id, college_id)
VALUES ('System Admin', 'admin@festaura.com',
        '$2a$10$KIsTSsSLTy1sp/7Axat4qODqJLr7Jdtr4qRJc0c2r6XwO3cxCpC72',
        1, NULL);

INSERT INTO fests (fest_name, theme, start_date, end_date, status, created_by)
VALUES ('FestAura 2026', 'Beyond Boundaries', '2026-09-10', '2026-09-12', 'DRAFT', 1);
