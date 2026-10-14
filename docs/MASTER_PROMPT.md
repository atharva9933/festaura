# Master Prompt for Claude Code (paste once at the start of a session)

```
Read CLAUDE.md and PHASES.md. If docs/ exists, use docs/FestAura_Feature_Blueprint.md
as the requirements source.

Step 1. Inspect the repo and run `mvn -q clean package -DskipTests`. Report compile
errors or bugs you find in 10 lines or fewer (check DAOs for unclosed resources and
string-built SQL, controllers for blocking the JavaFX thread, missing null checks).

Step 2. Fix every bug found, root cause first. Re-run the build until it passes.

Step 3. Take the first unchecked phase in PHASES.md and build it completely: code, FXML
screens, DAO/service classes, schema changes in database/schema.sql, and tests.
Tell me exactly which SQL to re-run in MySQL if the schema changed.

Step 4. Run `mvn -q test`. Fix failures. Commit as "phase N: <summary>". Tick the box
in PHASES.md.

Step 5. Continue to the next unchecked phase automatically. Stop only if a decision
needs me (credentials, a choice between two designs) or after 2 phases, then report in
5 lines: done, broken, next.

Constraints: follow the Rules in CLAUDE.md, keep replies short, do not reread files you
already have in context, never invent features outside the blueprint, never touch
src/main/resources/db.properties.
```

## Follow-up prompts

- Bug sweep: `Review src/main/java for bugs: SQL injection, unclosed connections, null handling, UI work on the wrong thread. Fix each one and add a test.`
- One phase only: `Build Phase 4 only, then stop.`
- Broken build: `mvn clean package fails. Read the first error, fix the root cause, rebuild until green.`
- Login fails: `Login fails with Invalid salt revision. Check hashes in users start with $2a$ and fix schema.sql seed.`

## IntelliJ checklist

1. Open the `festaura-phase1` folder as a Maven project (JDK 21).
2. Copy `db.properties.example` to `db.properties` and set your MySQL password.
3. Run `database/schema.sql` in MySQL Workbench once.
4. Open the Claude Code terminal in IntelliJ and paste the prompt above.
