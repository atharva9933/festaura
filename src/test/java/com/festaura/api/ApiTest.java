package com.festaura.api;

import com.festaura.dao.CategoryDAO;
import com.festaura.dao.CollegeDAO;
import com.festaura.dao.EventDAO;
import com.festaura.dao.MlDAO;
import com.festaura.dao.PulseDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.dao.ResultDAO;
import com.festaura.dao.UserDAO;
import com.festaura.dao.VenueDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Registration;
import com.festaura.model.Role;
import com.festaura.model.TeamType;
import com.festaura.model.User;
import com.festaura.service.CertificateService;
import com.festaura.service.EventService;
import com.festaura.service.MindService;
import com.festaura.service.PulseService;
import com.festaura.service.QrPassService;
import com.festaura.service.RegistrationService;
import com.festaura.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiTest {

    // ---------- Json ----------

    @Test
    void jsonRoundTripAndEscaping() {
        record Point(int x, String label, LocalDate day, Role role) { }
        String out = Json.write(Map.of("p", new Point(3, "a\"b\n", LocalDate.of(2026, 9, 10), Role.JUDGE)));
        assertEquals("{\"p\":{\"x\":3,\"label\":\"a\\\"b\\n\",\"day\":\"2026-09-10\",\"role\":\"JUDGE\"}}", out);

        Map<String, Object> parsed = Json.parseObject("{\"a\": [1, 2.5, true, null, \"x\\u0041\"], \"b\": {\"c\": \"d\"}}");
        List<?> a = (List<?>) parsed.get("a");
        assertEquals(5, a.size());
        assertEquals("xA", a.get(4));
        assertNull(a.get(3));
        assertEquals("d", ((Map<?, ?>) parsed.get("b")).get("c"));
    }

    @Test
    void jsonRejectsMalformedInput() {
        for (String bad : new String[]{"", "{", "{\"a\":}", "[1,]", "{\"a\" 1}", "nope", "{\"a\":1} extra", "\"unterminated", "[\"bad\\q\"]"}) {
            assertThrows(Json.ParseException.class, () -> Json.parse(bad), "input: " + bad);
        }
        assertThrows(Json.ParseException.class, () -> Json.parseObject("[1]"));
        assertThrows(Json.ParseException.class, () -> Json.parse("[".repeat(100)));
    }

    @Test
    void nanAndNullWriteAsNull() {
        assertEquals("[null,null]", Json.write(java.util.Arrays.asList(Double.NaN, null)));
    }

    // ---------- tokens ----------

    private static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-09-10T09:00:00Z");
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void tokensExpireAndCanBeRevoked() {
        MutableClock clock = new MutableClock();
        AuthTokens tokens = new AuthTokens(clock);
        User u = user(1, Role.PARTICIPANT);

        String t = tokens.issue(u);
        assertTrue(t.length() >= 40);
        assertNotNull(tokens.lookup(t));
        assertNull(tokens.lookup("made-up"));
        assertNull(tokens.lookup(null));

        clock.now = clock.now.plus(AuthTokens.LIFETIME).minusSeconds(1);
        assertNotNull(tokens.lookup(t));
        clock.now = clock.now.plusSeconds(2);
        assertNull(tokens.lookup(t), "expired");

        String t2 = tokens.issue(u);
        tokens.revoke(t2);
        assertNull(tokens.lookup(t2));
    }

    @Test
    void loginThrottleLocksAfterRepeatedFailuresThenRecovers() {
        MutableClock clock = new MutableClock();
        AuthTokens tokens = new AuthTokens(clock);
        for (int i = 0; i < AuthTokens.MAX_FAILURES; i++) {
            assertFalse(tokens.isLocked("A@x.com"));
            tokens.recordFailure("A@x.com");
        }
        assertTrue(tokens.isLocked("a@X.com "), "email matching ignores case and spaces");
        assertFalse(tokens.isLocked("other@x.com"));
        clock.now = clock.now.plus(AuthTokens.FAILURE_WINDOW).plusSeconds(1);
        assertFalse(tokens.isLocked("a@x.com"));
        tokens.recordFailure("a@x.com");
        tokens.clearFailures("a@x.com");
        assertFalse(tokens.isLocked("a@x.com"));
    }

    // ---------- HTTP server ----------

    private static User user(int id, Role role) {
        User u = new User();
        u.setUserId(id);
        u.setRole(role);
        u.setFullName("User" + id);
        u.setEmail("u" + id + "@x.com");
        u.setPasswordHash("$2a$10$secrethashsecrethashsecrethashsecrethashsecrethashsecr");
        return u;
    }

    private static Event event(int id, String name, EventStatus status) {
        Event e = new Event();
        e.setEventId(id);
        e.setName(name);
        e.setStatus(status);
        e.setTeamType(TeamType.SOLO);
        e.setMaxParticipants(50);
        e.setEntryFee(java.math.BigDecimal.TEN);
        return e;
    }

    private ApiServer server;
    private String base;
    private final HttpClient http = HttpClient.newHttpClient();
    private final List<String> registered = new ArrayList<>();

    @BeforeEach
    void start() throws IOException {
        List<Event> all = List.of(event(1, "Code Clash", EventStatus.REG_OPEN), event(2, "Hidden Draft", EventStatus.DRAFT));
        UserService users = new UserService(new UserDAO() {
            @Override public User authenticate(String email, String pw) {
                if (!pw.equals("Password1")) return null;
                return switch (email) {
                    case "p@x.com" -> user(7, Role.PARTICIPANT);
                    case "admin@x.com" -> user(1, Role.SUPER_ADMIN);
                    default -> null;
                };
            }
        });
        EventService events = new EventService(new EventDAO() {
            @Override public List<Event> findAll() { return all; }
            @Override public Event findById(int id) { return all.stream().filter(e -> e.getEventId() == id).findFirst().orElse(null); }
        }, new VenueDAO(), null, null);
        RegistrationService regs = new RegistrationService(new RegistrationDAO() {
            @Override public Outcome register(int eventId, int userId, Integer collegeId, int max) {
                registered.add(userId + ":" + eventId);
                return Outcome.REGISTERED;
            }
            @Override public boolean cancel(int eventId, int userId) { return registered.remove(userId + ":" + eventId); }
            @Override public List<Registration> findByUser(int userId) { return List.of(); }
        }, new CollegeDAO());
        MindService mind = new MindService(new MlDAO() {
            @Override public List<OpenEvent> openEvents() { return List.of(); }
        }, new CategoryDAO());
        PulseService pulse = new PulseService(new PulseDAO() {
            @Override public Integer currentFestId() { return 1; }
            @Override public List<CollegeRow> collegeStats(int festId) { return List.of(new CollegeRow("Alpha", 5, 6, 4, 1, 0, 0)); }
            @Override public LiveCounts liveCounts(int festId) { return new LiveCounts(10, 4, 1, 2); }
            @Override public List<DayCount> registrationsPerDay(int festId) { return List.of(new DayCount(LocalDate.of(2026, 8, 1), 10)); }
            @Override public List<EventFill> eventFill(int festId, int limit) { return List.of(new EventFill("Code Clash", 10, 50)); }
            @Override public List<SlotLoad> slotLoads(int festId) { return List.of(); }
        });
        CertificateService certs = new CertificateService(new ResultDAO() {
            @Override public CertificateInfo findCertificate(String code) {
                return code.equals("FA-CERT-2026-ABCD2345")
                        ? new CertificateInfo(code, "Asha", "Code Clash", 1, LocalDateTime.of(2026, 9, 12, 10, 0)) : null;
            }
        }, new QrPassService("0123456789abcdef".getBytes(StandardCharsets.UTF_8)), Path.of("unused"));
        server = new ApiServer(users, events, regs, mind, pulse, certs, new AuthTokens(), "https://me.github.io");
        base = "http://127.0.0.1:" + server.start("127.0.0.1", 0);
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private record Reply(int status, String body, HttpResponse<String> raw) {
    }

    private Reply call(String method, String path, String body, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .timeout(Duration.ofSeconds(10));
        if (body != null) b.header("Content-Type", "application/json");
        if (token != null) b.header("Authorization", "Bearer " + token);
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(r.statusCode(), r.body(), r);
    }

    private String login(String email) throws Exception {
        Reply r = call("POST", "/api/login", "{\"email\":\"" + email + "\",\"password\":\"Password1\"}", null);
        assertEquals(200, r.status(), r.body());
        String token = (String) Json.parseObject(r.body()).get("token");
        assertNotNull(token);
        return token;
    }

    @Test
    void publicEndpointsNeedNoToken() throws Exception {
        assertEquals("{\"status\":\"ok\"}", call("GET", "/api/health", null, null).body());

        Reply events = call("GET", "/api/events", null, null);
        assertEquals(200, events.status());
        assertTrue(events.body().contains("Code Clash"));
        assertFalse(events.body().contains("Hidden Draft"), "drafts are not public");

        assertEquals(200, call("GET", "/api/events/1", null, null).status());
        assertEquals(404, call("GET", "/api/events/2", null, null).status());
        assertEquals(404, call("GET", "/api/events/999", null, null).status());

        Reply board = call("GET", "/api/leaderboard", null, null);
        assertTrue(board.body().contains("Alpha"));

        assertTrue(call("GET", "/api/certificates/fa-cert-2026-abcd2345", null, null).body().contains("Asha"),
                "lookup ignores letter case");
        assertEquals(404, call("GET", "/api/certificates/FA-CERT-2026-NOPE", null, null).status());
    }

    @Test
    void protectedEndpointsRefuseMissingAndWrongTokens() throws Exception {
        assertEquals(401, call("GET", "/api/me", null, null).status());
        assertEquals(401, call("GET", "/api/me", null, "bogus").status());
        assertEquals(401, call("GET", "/api/me/registrations", null, null).status());
        assertEquals(401, call("POST", "/api/events/1/register", null, null).status());
        assertEquals(401, call("GET", "/api/analytics", null, null).status());
    }

    @Test
    void loginValidatesAndNeverLeaksTheHash() throws Exception {
        assertEquals(400, call("POST", "/api/login", "{\"email\":\"\",\"password\":\"\"}", null).status());
        assertEquals(400, call("POST", "/api/login", "not json", null).status());
        assertEquals(401, call("POST", "/api/login", "{\"email\":\"p@x.com\",\"password\":\"wrong\"}", null).status());

        Reply ok = call("POST", "/api/login", "{\"email\":\"p@x.com\",\"password\":\"Password1\"}", null);
        assertEquals(200, ok.status());
        assertFalse(ok.body().toLowerCase().contains("hash"));
        assertFalse(ok.body().contains("$2a$"));
        assertTrue(ok.body().contains("\"role\":\"PARTICIPANT\""));
    }

    @Test
    void repeatedBadPasswordsAreThrottled() throws Exception {
        for (int i = 0; i < AuthTokens.MAX_FAILURES; i++) {
            assertEquals(401, call("POST", "/api/login", "{\"email\":\"p@x.com\",\"password\":\"bad\"}", null).status());
        }
        assertEquals(429, call("POST", "/api/login", "{\"email\":\"p@x.com\",\"password\":\"Password1\"}", null).status(),
                "even the right password is refused while locked");
    }

    @Test
    void participantRegistersAndCancelsThroughTheService() throws Exception {
        String token = login("p@x.com");
        assertEquals("u7@x.com", ((Map<?, ?>) Json.parseObject(call("GET", "/api/me", null, token).body())).get("email"));

        assertEquals(200, call("POST", "/api/events/1/register", null, token).status());
        assertEquals(List.of("7:1"), registered);
        assertEquals(200, call("DELETE", "/api/events/1/register", null, token).status());
        assertTrue(registered.isEmpty());

        assertEquals(404, call("POST", "/api/events/2/register", null, token).status(), "draft event is invisible");
        assertEquals(200, call("GET", "/api/me/registrations", null, token).status());
        assertEquals("[]", call("GET", "/api/me/recommendations", null, token).body());
    }

    @Test
    void rolesAreEnforced() throws Exception {
        String participant = login("p@x.com");
        String admin = login("admin@x.com");

        assertEquals(403, call("GET", "/api/analytics", null, participant).status());
        assertEquals(403, call("POST", "/api/events/1/register", null, admin).status(), "only participants register");
        assertEquals(403, call("GET", "/api/me/recommendations", null, admin).status());

        Reply analytics = call("GET", "/api/analytics", null, admin);
        assertEquals(200, analytics.status());
        assertTrue(analytics.body().contains("\"registrations\":10"));
    }

    @Test
    void logoutRevokesTheToken() throws Exception {
        String token = login("p@x.com");
        assertEquals(200, call("POST", "/api/logout", null, token).status());
        assertEquals(401, call("GET", "/api/me", null, token).status());
    }

    @Test
    void corsPreflightAndHeaders() throws Exception {
        Reply pre = call("OPTIONS", "/api/events", null, null);
        assertEquals(204, pre.status());
        assertEquals("https://me.github.io", pre.raw().headers().firstValue("Access-Control-Allow-Origin").orElse(""));
        assertTrue(pre.raw().headers().firstValue("Access-Control-Allow-Headers").orElse("").contains("Authorization"));

        Reply get = call("GET", "/api/health", null, null);
        assertEquals("nosniff", get.raw().headers().firstValue("X-Content-Type-Options").orElse(""));
        assertEquals("no-store", get.raw().headers().firstValue("Cache-Control").orElse(""));
    }

    @Test
    void unknownRoutesAndOversizedBodies() throws Exception {
        assertEquals(404, call("GET", "/api/nothing", null, null).status());
        assertEquals(404, call("GET", "/", null, null).status());
        assertEquals(404, call("DELETE", "/api/events", null, null).status());
        String huge = "{\"email\":\"" + "a".repeat(70_000) + "\"}";
        assertEquals(413, call("POST", "/api/login", huge, null).status());
    }
}
