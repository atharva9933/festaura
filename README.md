# FestAura: Smart Campus Event Experience Platform

A JavaFX desktop app for running a multi-college fest, with three intelligence layers on top of normal event management:

- **Vision** (OpenCV + webcam): face-recognition entry, photo validation, ID cards, signed QR passes
- **Mind** (Weka): KNN event recommendations, J48 no-show prediction, K-Means interest clusters, sponsor ROI estimate
- **Pulse** (JFreeChart + SQL): live analytics, public college leaderboard, venue x time heatmap

Stack: Java 21, JavaFX 21 (FXML + CSS), Maven, MySQL 8.4 over plain JDBC, jBCrypt, ZXing, OpenCV 4.9 (org.openpnp),
Sarxos webcam-capture, Weka 3.8, JFreeChart 1.5, iText 8, jakarta.mail, JUnit 5.

## What is built

| Area | Features |
|---|---|
| Fest management | Multi-college registration, six role dashboards, event create/edit, lifecycle with emails, catalog with filters, registration with seat and per-college limits |
| Entry | Signed QR pass, gate scan with entry log, webcam face gate, photo validation, ID card PDF |
| Mind | "Recommended for You", no-show forecast per event, interest clusters, sponsor ROI card |
| Pulse | Live analytics dashboard (auto refresh), registration trend, public leaderboard, heatmap |
| Results | Judge scoring, atomic result declaration, certificates with a verifiable ID, result emails, schedule PDFs |
| Other modules | Cross-college team formation, schedule builder with clash detection, volunteer shifts with check-in/out, feedback analytics + PDF report, revenue and sponsorship dashboard, settings |

Not built: fest creation wizard, drag-and-drop scheduling, in-app payments, the optional web version (Phase 11).
`PHASES.md` tracks the build order.

## Prerequisites

JDK 21, MySQL Community Server 8.4, Maven 3.9+, and (optional) a webcam and an SMTP account.

## Setup

1. **Database.** Run `database/schema.sql` in MySQL (creates `festaura_db` with 32 tables and the admin login).
2. **Demo data (recommended).** Run `database/seed_demo.sql`, then `database/seed_feedback.sql`.
   That gives 15 colleges, 40 events, 200 participants, registrations, attendance history and payments, so the ML and analytics screens have something to show.
   Every demo account uses the password `Admin@123`.
3. **Connection.** Copy `src/main/resources/db.properties.example` to `src/main/resources/db.properties` and fill in your MySQL user and password.
   This file is git-ignored; never commit it.
4. **Email (optional).** Copy `src/main/resources/email.properties.example` to `src/main/resources/email.properties` and set your SMTP details.
   Without it the app still works and emails are logged as "not configured".
5. **Run.**
   - Development: `mvn clean javafx:run`
   - Packaged: `mvn -q clean package -DskipTests`, then `run-jar.bat` (Windows) or `./run-jar.sh`.
     `mvn package` copies every dependency into `target/lib`; the scripts put JavaFX on the module path.
     Plain `java -jar` will not work because JavaFX modules would be missing.

   Note: the packaged jar contains `db.properties` (and `email.properties` if present), so do not share the jar if it holds real credentials.

Log in with `admin@festaura.com` / `Admin@123`. With the demo data also try `participant001@demo.festaura.com`,
`eventmanager1@`, `judge1@`, `volunteer1@`, `sponsor1@` and `coordinator01@` (all `@demo.festaura.com`).

## Commands

| Task | Command |
|---|---|
| Build | `mvn -q clean package -DskipTests` |
| Test | `mvn -q test` |
| Run | `mvn clean javafx:run` |

The tests include live-database tests (they skip themselves if MySQL is not reachable). They only create rows named `TEST_...` and delete them afterwards.

## Project layout

```
src/main/java/com/festaura/
  App.java            JavaFX entry point
  model/              College, User, Event, Role, EventStatus, TeamType, ...
  dao/                all SQL (one XxxDAO per area, prepared statements only)
  service/            business rules and validation (controllers call these)
  controller/         one FXML controller per screen
  vision/             OpenCV face detection, quality checks, matching
  ml/                 Weka models: recommender, no-show predictor, clusterer, footfall estimator
  report/             JFreeChart charts
  util/               DBConnection, PasswordUtil, SceneManager, Session, FxAsync, Navigation
src/main/resources/   fxml/, css/app.css, db.properties.example, email.properties.example, vision/ models
database/             schema.sql, seed_demo.sql, seed_feedback.sql
docs/                 feature blueprint, MANUAL_TEST_CHECKLIST.md, DEMO_SCRIPT.md
```

Layering rule: controller -> service -> DAO. Controllers never write SQL or call Weka or OpenCV directly, and long work (database, ML, PDF, email, webcam) runs off the JavaFX thread through `FxAsync`.

Files the app writes on your machine live in `%USERPROFILE%\.festaura\` (QR secret, ID cards, certificates, schedules, reports).

## Testing

- `mvn -q test` runs about 185 tests: services with fake DAOs, the ML models on synthetic data, PDF rendering, FXML id/handler wiring, and the live-database flows.
- `docs/MANUAL_TEST_CHECKLIST.md` lists what needs a screen, a webcam or a real mailbox.
- `docs/DEMO_SCRIPT.md` is a 12-minute walkthrough for the viva.

## Troubleshooting

- **"JavaFX runtime components are missing"**: do not use `java -jar`; use `mvn javafx:run` or `run-jar.bat`.
- **"Communications link failure"**: MySQL is not running, or the host/port in `db.properties` is wrong.
- **Login fails / "Invalid salt revision"**: stored hashes must start with `$2a$` (jBCrypt rejects `$2b$`).
  Fix with `UPDATE festaura_db.users SET password_hash = REPLACE(password_hash, '$2b$', '$2a$');`
- **Mind or Pulse screens are empty**: load `seed_demo.sql` first; for the Mind screens press **Retrain models** once.
- **Emails are not sent**: check `email.properties`; Settings > "Send a test email" shows the status without revealing credentials.
