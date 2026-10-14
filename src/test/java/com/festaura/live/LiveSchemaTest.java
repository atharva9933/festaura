package com.festaura.live;

import com.festaura.dao.CategoryDAO;
import com.festaura.dao.CollegeDAO;
import com.festaura.dao.EntryLogDAO;
import com.festaura.dao.EventDAO;
import com.festaura.dao.FaceEncodingDAO;
import com.festaura.dao.FestDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.dao.StatsDAO;
import com.festaura.dao.UserDAO;
import com.festaura.dao.VenueDAO;
import com.festaura.model.Role;
import com.festaura.util.DBConnection;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Step 2: the live database matches schema.sql, and every read query the DAOs use runs without a SQL error. */
class LiveSchemaTest {

    @BeforeAll
    static void needDatabase() {
        assumeTrue(LiveDb.available(), "festaura_db is not reachable; live tests skipped");
    }

    /** table -> set of column names declared in database/schema.sql. */
    static java.util.Map<String, Set<String>> declaredSchema() throws Exception {
        java.util.Map<String, Set<String>> schema = new java.util.LinkedHashMap<>();
        Pattern create = Pattern.compile("^CREATE TABLE (\\w+) \\($", Pattern.CASE_INSENSITIVE);
        String current = null;
        for (String raw : Files.readAllLines(Paths.get("database/schema.sql"))) {
            String line = raw.strip();
            Matcher m = create.matcher(line);
            if (m.matches()) {
                current = m.group(1).toLowerCase(Locale.ROOT);
                schema.put(current, new TreeSet<>());
            } else if (current != null && line.startsWith(")")) {
                current = null;
            } else if (current != null && !line.isEmpty() && !line.startsWith("--")) {
                String first = line.split("\\s+")[0].toUpperCase(Locale.ROOT);
                if (!Set.of("FOREIGN", "UNIQUE", "PRIMARY", "KEY", "CONSTRAINT", "INDEX").contains(first)) {
                    schema.get(current).add(line.split("\\s+")[0].toLowerCase(Locale.ROOT));
                }
            }
        }
        return schema;
    }

    @Test
    void everyTableAndColumnInSchemaSqlExists() throws Exception {
        var declared = declaredSchema();
        assertEquals(32, declared.size(), "schema.sql should declare 32 tables");

        java.util.Map<String, Set<String>> actual = new java.util.HashMap<>();
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT table_name, column_name FROM information_schema.columns WHERE table_schema = DATABASE()");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                actual.computeIfAbsent(rs.getString(1).toLowerCase(Locale.ROOT), k -> new HashSet<>())
                        .add(rs.getString(2).toLowerCase(Locale.ROOT));
            }
        }

        List<String> problems = new ArrayList<>();
        declared.forEach((table, cols) -> {
            Set<String> have = actual.get(table);
            if (have == null) {
                problems.add("missing table " + table);
            } else {
                for (String col : cols) if (!have.contains(col)) problems.add("missing column " + table + "." + col);
            }
        });
        assertEquals(List.of(), problems, "run the matching CREATE/ALTER statements from database/schema.sql");
    }

    @Test
    void referenceDataIsSeeded() throws Exception {
        assertEquals(7, LiveDb.count("SELECT COUNT(*) FROM roles"));
        assertTrue(LiveDb.count("SELECT COUNT(*) FROM event_categories") >= 4);
        for (Role r : Role.values()) {
            assertEquals(1, LiveDb.count("SELECT COUNT(*) FROM roles WHERE role_name = ?", r.name()), "role " + r);
        }
    }

    @Test
    void everyDaoReadQueryRuns() {
        List<String> failures = new ArrayList<>();
        run(failures, "CollegeDAO.findAll", () -> new CollegeDAO().findAll());
        run(failures, "CollegeDAO.findById", () -> new CollegeDAO().findById(-1));
        run(failures, "CollegeDAO.countParticipants", () -> new CollegeDAO().countParticipants(-1));
        run(failures, "EventDAO.findAll", () -> new EventDAO().findAll());
        run(failures, "EventDAO.findById", () -> new EventDAO().findById(-1));
        run(failures, "EventDAO.findByCreator", () -> new EventDAO().findByCreator(-1));
        run(failures, "FestDAO.findAll", () -> new FestDAO().findAll());
        run(failures, "FestDAO.findById", () -> new FestDAO().findById(-1));
        run(failures, "CategoryDAO.findAll", () -> new CategoryDAO().findAll());
        run(failures, "VenueDAO.findByFest", () -> new VenueDAO().findByFest(-1));
        run(failures, "RegistrationDAO.findStatus", () -> new RegistrationDAO().findStatus(-1, -1));
        run(failures, "RegistrationDAO.findByUser", () -> new RegistrationDAO().findByUser(-1));
        run(failures, "RegistrationDAO.findActiveByEvent", () -> new RegistrationDAO().findActiveByEvent(-1));
        run(failures, "RegistrationDAO.findActiveByCollege", () -> new RegistrationDAO().findActiveByCollege(-1));
        run(failures, "RegistrationDAO.countActive", () -> new RegistrationDAO().countActive());
        run(failures, "StatsDAO.countColleges", () -> new StatsDAO().countColleges());
        run(failures, "StatsDAO.countPublishedEvents", () -> new StatsDAO().countPublishedEvents());
        run(failures, "StatsDAO.countActiveRegistrations", () -> new StatsDAO().countActiveRegistrations());
        run(failures, "StatsDAO.categorySplit", () -> new StatsDAO().categorySplit());
        run(failures, "UserDAO.authenticate", () -> new UserDAO().authenticate("test_nobody@test.invalid", "x"));
        run(failures, "UserDAO.emailExists", () -> new UserDAO().emailExists("test_nobody@test.invalid"));
        run(failures, "UserDAO.findById", () -> new UserDAO().findById(-1));
        run(failures, "UserDAO.findByCollegeAndRole", () -> new UserDAO().findByCollegeAndRole(-1, Role.PARTICIPANT));
        run(failures, "UserDAO.countByRole", () -> new UserDAO().countByRole(Role.PARTICIPANT));
        run(failures, "EntryLogDAO.recentByEvent", () -> new EntryLogDAO().recentByEvent(-1, 5));
        run(failures, "FaceEncodingDAO.exists", () -> new FaceEncodingDAO().exists(-1));
        run(failures, "FaceEncodingDAO.findPhotoPath", () -> new FaceEncodingDAO().findPhotoPath(-1));
        run(failures, "FaceEncodingDAO.findByEvent", () -> new FaceEncodingDAO().findByEvent(-1));
        assertEquals(List.of(), failures);
    }

    @Test
    void lookupsReturnNothingForMissingIds() throws Exception {
        assertEquals(null, new CollegeDAO().findById(-1));
        assertEquals(null, new EventDAO().findById(-1));
        assertEquals(null, new UserDAO().findById(-1));
        assertEquals(null, new FestDAO().findById(-1));
        assertEquals(null, new RegistrationDAO().findStatus(-1, -1));
        assertEquals(null, new UserDAO().authenticate("test_nobody@test.invalid", "x"));
    }

    private static void run(List<String> failures, String name, Callable<Object> query) {
        try {
            query.call();
        } catch (Throwable t) {
            Throwable root = t;
            while (root.getCause() != null) root = root.getCause();
            failures.add(name + ": " + root.getMessage());
        }
    }
}
