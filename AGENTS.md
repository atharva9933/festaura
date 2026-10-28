# FestAura: Smart Campus Event Experience Platform

Multi-college fest management desktop app with three intelligence layers:
- **Vision** (OpenCV + webcam): face-recognition entry, photo validation
- **Mind** (Weka): KNN recommendations, J48 no-show prediction, K-Means clustering
- **Pulse** (JFreeChart + SQL): live analytics, leaderboard, heatmap

## Current state
Phases 1 to 10 are done (see `PHASES.md`): fest management, entry (QR + face), Mind (KNN/J48/K-Means), Pulse,
results + certificates, team/schedule/volunteer/feedback/finance/settings modules, demo seed data.
All dependencies are already in `pom.xml`; do not add new ones unless a phase truly needs it.
Maven is not on PATH on the dev machine; any Maven 3.9 install works (`mvn -q clean package -DskipTests`).

## Stack (as actually installed in pom.xml)
Java 21, JavaFX 21 (FXML + CSS), Maven, MySQL 8.4 via plain JDBC (mysql-connector-j),
jBCrypt, ZXing 3.5, OpenCV 4.9 (org.openpnp, bundles natives), Sarxos webcam-capture,
Weka 3.8, JFreeChart 1.5, iText 8 (kernel/layout/io), jakarta.mail, JUnit 5.
No Spring Boot. Phase 11 added a small REST API (`api/`, JDK HttpServer, no new dependency) and a static site in `web/`; keep it that way.

## Real layout (src/main/java/com/festaura/)
- `App.java`        JavaFX entry point
- `model/`          College, User, Event, Role, EventStatus, TeamType, ... (add new models here)
- `dao/`            one `XxxDAO` per area (all SQL lives here)
- `service/`        business rules and validation; controllers call these (EventService, MindService, PulseService, ResultService, ...)
- `controller/`     one FXML controller per screen
- `vision/`         OpenCV face analysis and matching
- `ml/`             Weka models (EventRecommender, NoShowPredictor, InterestClusterer, FootfallEstimator)
- `report/`         JFreeChart charts (PDFs are produced by the services that own them, with iText)
- `util/`           DBConnection, PasswordUtil, SceneManager, Session, FxAsync, Navigation, AppConfig, ChartImages
Resources: `src/main/resources/{fxml/*.fxml, css/app.css, db.properties.example, email.properties.example}`
Database scripts: `database/schema.sql` (creates `festaura_db`, 32 tables incl. `fests`), `seed_demo.sql`, `seed_feedback.sql`
Docs: `docs/MANUAL_TEST_CHECKLIST.md` (screen/webcam/mailbox checks), `docs/DEMO_SCRIPT.md` (viva walkthrough)
Packaged run: `mvn package` fills `target/lib`; start with `run-jar.bat` / `run-jar.sh` (JavaFX on the module path).
Screens with timers must stop them using `SceneManager.isShowing(node)` (old scenes keep their nodes, so `getScene()==null` never happens).

## Commands
- Build: `mvn -q clean package -DskipTests`
- Test: `mvn -q test`
- Run: `mvn clean javafx:run` (never plain `java -jar`, JavaFX modules would be missing)

## Rules
- Layering: controller -> service (once it exists) -> DAO. Controllers never write SQL or call Weka/OpenCV directly.
- Get connections only via `DBConnection.getConnection()`. Use PreparedStatement and try-with-resources. No string-built SQL.
- Passwords: `PasswordUtil` only. Hashes must start with `$2a$` (jBCrypt rejects `$2b$`).
- `src/main/resources/db.properties` is git-ignored. Never commit or print credentials; edit only `db.properties.example`.
- Load OpenCV once at startup with `nu.pattern.OpenCV.loadLocally()` (no manual DLL needed).
- Run long work (DB, webcam, ML, email, PDF) off the JavaFX thread (Task / Platform.runLater for UI updates).
- New screens: add `fxml/<name>.fxml` + a controller, navigate with `SceneManager.switchScene(...)`.
- New tables or columns: change `database/schema.sql` and tell me what to re-run in MySQL.
- Every change must compile (`mvn -q clean package -DskipTests`) before moving on.
- Add a JUnit 5 test for each service/DAO method that has logic.
- Keep replies short. Do not re-read large files unless needed. Do not explain code unless asked.

## Reference docs (only if present in `docs/`, read when needed)
- `docs/FestAura_Feature_Blueprint.md`: 21 features, 6 roles, screens list (requirements source of truth)
- `docs/FestAura_Build_Guide.html`: starter snippets for Vision/Mind/Pulse/certificates. Adapt them to the
  existing classes above; they assume JDK 17 and some different names.

## Workflow
Work through `PHASES.md` in order. After each phase: build, run tests, commit with
`phase N: <summary>`, tick the checklist, then stop and report in 5 lines or fewer.
When fixing bugs: reproduce first (failing test or stack trace), fix the root cause, re-run the build.
