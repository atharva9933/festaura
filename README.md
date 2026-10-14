# FestAura — Phase 1 (Core Foundation)

A real Maven + JavaFX + MySQL project that builds and runs today, with the
full 32-table schema and the complete dependency stack for every later
phase (Vision, Mind, Pulse, Communication) already wired into `pom.xml`.

## What's actually working right now

- MySQL schema — all 32 tables, seeded with roles, categories, and a login
- Login screen, backed by real bcrypt authentication against MySQL
- Super Admin Dashboard — live college list + counts pulled from the DB
- Register College screen — writes a real row to MySQL, returns to the dashboard
- Clean layered architecture (`model` / `dao` / `controller` / `util`) that
  the rest of the app extends without restructuring anything

## A note on the schema

Your blueprint's table list actually names **31** tables even though it
says "Total: 28 tables" — I kept all 31 and added one more, `fests`,
because the "Fest Creation Wizard" screen and multi-fest support need
somewhere to store a fest's name/theme/dates, and nothing in the original
list covered that. So this schema has **32 tables**.

## Prerequisites (all free)

| Tool | Why | Get it |
|---|---|---|
| JDK 21 (LTS) | Language runtime | https://adoptium.net |
| MySQL Community Server 8.4 LTS | Database (8.0 is now EOL as of Apr 2026) | https://dev.mysql.com/downloads/mysql/ |
| MySQL Workbench | Browse/design the DB visually | bundled with the installer above |
| Maven | Build tool | bundled with most IDEs, or https://maven.apache.org |
| IntelliJ IDEA **Community** | Free IDE | https://www.jetbrains.com/idea/download |
| Scene Builder | Drag-and-drop FXML screen designer | https://gluonhq.com/products/scene-builder |
| Git | Version control for your 3-person team | https://git-scm.com |

## Setup

1. **Create the database.** Open MySQL Workbench (or the `mysql` CLI) and
   run `database/schema.sql`. It creates `festaura_db`, all 32 tables, and
   seeds roles, categories, and one login.

2. **Configure the connection.** Edit `src/main/resources/db.properties`
   and set your MySQL password.

3. **Open the project.** In IntelliJ: `File → Open` → select the
   `festaura-phase1` folder → let it import as a Maven project (the first
   import downloads every dependency — needs internet).

4. **Run it.**
   - IntelliJ: Maven panel → `festaura → Plugins → javafx → javafx:run`
   - Terminal: `mvn clean javafx:run`

5. **Log in** with:
   - Email: `admin@festaura.com`
   - Password: `Admin@123`

## Project layout

```
festaura-phase1/
├── pom.xml
├── database/schema.sql
├── src/main/java/com/festaura/
│   ├── App.java
│   ├── model/        College, User, Event, Role, EventStatus, TeamType
│   ├── dao/           CollegeDAO, UserDAO, EventDAO
│   ├── controller/    Login, CollegeRegistration, SuperAdminDashboard
│   └── util/          DBConnection, PasswordUtil, SceneManager, Session
└── src/main/resources/
    ├── db.properties
    ├── fxml/
    └── css/app.css
```

## Roadmap — what comes next

| Phase | Block | Adds |
|---|---|---|
| 2 | FestAura Vision | OpenCV face capture + matching, photo validation, ID card PDF |
| 3 | FestAura Mind | Weka KNN recommender, no-show decision tree, K-Means clustering |
| 4 | FestAura Pulse | JFreeChart live dashboard, leaderboard, heatmap |
| 5 | Communication | JavaMail notifications, certificate generation, QR entry |
| — | Rest of Block 1 | Event catalog, team formation, schedule builder, remaining screens |

Every dependency for all five phases is already in `pom.xml`, so later
phases are additive — no rebuild-from-scratch, no new pom changes for
most of them.

## Troubleshooting

- **"Error: JavaFX runtime components are missing"** — don't run the jar
  with plain `java -jar`; use `mvn javafx:run`, which sets up the JavaFX
  modules for you.
- **"Communications link failure"** — MySQL isn't running, or the
  host/port in `db.properties` doesn't match your install.
- **Login fails / "Invalid salt revision"** — the stored hash must start
  with `$2a$` (jBCrypt 0.4 rejects `$2b$`). Fix an existing database with:
  `UPDATE festaura_db.users SET password_hash = REPLACE(password_hash, '$2b$', '$2a$');`
- **A Maven dependency version 404s** — library patch versions move
  faster than any guide can track exactly; your IDE will suggest the
  closest available version when you open `pom.xml` — bump to that.
