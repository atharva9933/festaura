# FestAura Build Phases

Tick each box when the phase builds, tests pass, and it is committed.

- [x] **Phase 1** Foundation: Maven + JavaFX + MySQL, 32-table schema, bcrypt login, Super Admin dashboard, Register College
- [x] **Phase 2** Core fest management: participant registration, event create/edit, event lifecycle status flow (`EventService`), event catalog with filter, event detail + registration, role-based dashboards for all 6 roles
- [x] **Phase 3** Communication + entry: `EmailService` (jakarta.mail) with email_logs and status-change emails, QR entry pass (ZXing, signed payload), gate scan validation, entry_logs
- [x] **Phase 4** Vision: photo validation on upload, face encoding stored in face_encodings, webcam gate screen (Sarxos + OpenCV), match / unmatched alert, ID card PDF
- [ ] **Phase 5** Seed data: `database/seed_demo.sql` with ~15 colleges, 40 events, 200 participants, registrations and past history so ML and dashboards look real
- [ ] **Phase 6** Mind: KNN event recommendations, J48 no-show prediction, K-Means interest clusters, "Recommended for You" panel, sponsor ROI estimator
- [ ] **Phase 7** Pulse: live analytics dashboard, registration trend, college leaderboard (public screen), venue x time heatmap
- [ ] **Phase 8** Results + certificates: result entry for judges, iText certificates with verifiable ID, email on result, schedule PDF
- [ ] **Phase 9** Remaining modules: team formation, schedule builder with conflict detection, volunteer duties, feedback + feedback analytics, revenue and sponsorship dashboard, settings
- [ ] **Phase 10** Hardening: unit tests, bug sweep, README update, `mvn package` runnable build, demo script for viva
- [ ] **Phase 11 (optional)** Web version: only if still wanted, wrap the service layer in a REST API for a browser frontend on GitHub Pages
