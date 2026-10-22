package com.festaura.api;

import com.festaura.dao.ResultDAO;
import com.festaura.model.Event;
import com.festaura.model.Registration;
import com.festaura.model.Role;
import com.festaura.model.User;
import com.festaura.service.CertificateService;
import com.festaura.service.EventService;
import com.festaura.service.MindService;
import com.festaura.service.PulseService;
import com.festaura.service.RegistrationService;
import com.festaura.service.UserService;
import com.festaura.service.ValidationException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * REST API over the existing service layer (Phase 11), built on the JDK's HttpServer so it needs no new dependency.
 * Controllers' rule still holds: this class holds no SQL and no business rules, it only maps HTTP to services.
 */
public class ApiServer {

    /** An error with an HTTP status; the message is shown to the client. */
    static final class ApiException extends RuntimeException {
        final int status;

        ApiException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final Pattern EVENT_ID = Pattern.compile("^/api/events/(\\d{1,9})$");
    private static final Pattern EVENT_REGISTER = Pattern.compile("^/api/events/(\\d{1,9})/register$");
    private static final Pattern CERTIFICATE = Pattern.compile("^/api/certificates/([A-Za-z0-9-]{1,60})$");

    private final UserService users;
    private final EventService events;
    private final RegistrationService registrations;
    private final MindService mind;
    private final PulseService pulse;
    private final CertificateService certificates;
    private final AuthTokens tokens;
    private final String allowedOrigin;
    private HttpServer server;
    private ExecutorService pool;

    public ApiServer(UserService users, EventService events, RegistrationService registrations, MindService mind,
                     PulseService pulse, CertificateService certificates, AuthTokens tokens, String allowedOrigin) {
        this.users = users;
        this.events = events;
        this.registrations = registrations;
        this.mind = mind;
        this.pulse = pulse;
        this.certificates = certificates;
        this.tokens = tokens;
        this.allowedOrigin = allowedOrigin == null || allowedOrigin.isBlank() ? "*" : allowedOrigin.trim();
    }

    /** Production wiring with the real services. */
    public static ApiServer create(String allowedOrigin) {
        return new ApiServer(new UserService(), new EventService(), new RegistrationService(), new MindService(),
                new PulseService(), new CertificateService(), new AuthTokens(), allowedOrigin);
    }

    /** Starts listening; port 0 picks a free port. Returns the port in use. */
    public int start(String host, int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName(host), port), 0);
        pool = Executors.newFixedThreadPool(8, r -> {
            Thread t = new Thread(r, "festaura-api");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(pool);
        server.createContext("/", this::handle);
        server.start();
        return server.getAddress().getPort();
    }

    public void stop() {
        if (server != null) server.stop(0);
        if (pool != null) pool.shutdownNow();
    }

    // ---------- dispatch ----------

    private void handle(HttpExchange ex) throws IOException {
        try {
            addCommonHeaders(ex);
            String method = ex.getRequestMethod();
            if (method.equals("OPTIONS")) {
                ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
                ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Authorization, Content-Type");
                ex.getResponseHeaders().set("Access-Control-Max-Age", "600");
                ex.sendResponseHeaders(204, -1);
                return;
            }
            Object body = route(method, ex.getRequestURI().getPath(), ex);
            send(ex, 200, body);
        } catch (ApiException e) {
            send(ex, e.status, Map.of("error", e.getMessage()));
        } catch (ValidationException e) {
            send(ex, 400, Map.of("error", e.getMessage()));
        } catch (Json.ParseException e) {
            send(ex, 400, Map.of("error", "Invalid JSON: " + e.getMessage()));
        } catch (RuntimeException e) {
            // details stay in the server log; clients get a generic message
            System.err.println("API error on " + ex.getRequestMethod() + " " + ex.getRequestURI().getPath() + ": " + e);
            send(ex, 500, Map.of("error", "Something went wrong on the server."));
        } finally {
            ex.close();
        }
    }

    private Object route(String method, String path, HttpExchange ex) throws IOException {
        if (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);

        if (path.equals("/api/health") && method.equals("GET")) return Map.of("status", "ok");
        if (path.equals("/api/login") && method.equals("POST")) return login(ex);
        if (path.equals("/api/logout") && method.equals("POST")) {
            tokens.revoke(bearer(ex));
            return Map.of("ok", true);
        }
        if (path.equals("/api/events") && method.equals("GET")) {
            return events.catalog().stream().map(ApiServer::eventJson).toList();
        }
        Matcher m = EVENT_ID.matcher(path);
        if (m.matches() && method.equals("GET")) return eventJson(visibleEvent(Integer.parseInt(m.group(1))));
        m = EVENT_REGISTER.matcher(path);
        if (m.matches()) {
            int id = Integer.parseInt(m.group(1));
            if (method.equals("POST")) return changeRegistration(ex, id, true);
            if (method.equals("DELETE")) return changeRegistration(ex, id, false);
        }
        if (path.equals("/api/me") && method.equals("GET")) return userJson(requireUser(ex));
        if (path.equals("/api/me/registrations") && method.equals("GET")) {
            return registrations.forParticipant(requireUser(ex)).stream().map(ApiServer::registrationJson).toList();
        }
        if (path.equals("/api/me/recommendations") && method.equals("GET")) {
            return mind.recommendFor(requireRole(ex, Role.PARTICIPANT));
        }
        if (path.equals("/api/leaderboard") && method.equals("GET")) return pulse.leaderboard();
        if (path.equals("/api/analytics") && method.equals("GET")) {
            requireRole(ex, Role.SUPER_ADMIN, Role.EVENT_MANAGER);
            PulseService.Snapshot s = pulse.snapshot();
            if (s == null) throw new ApiException(404, "No fest found yet.");
            return s;
        }
        m = CERTIFICATE.matcher(path);
        if (m.matches() && method.equals("GET")) {
            ResultDAO.CertificateInfo info = certificates.verify(m.group(1));
            if (info == null) throw new ApiException(404, "No certificate with that ID was issued by FestAura.");
            return info;
        }
        throw new ApiException(404, "Not found.");
    }

    // ---------- endpoints ----------

    private Object login(HttpExchange ex) throws IOException {
        Map<String, Object> body = Json.parseObject(readBody(ex));
        String email = text(body.get("email"));
        String password = text(body.get("password"));
        if (tokens.isLocked(email)) {
            throw new ApiException(429, "Too many failed sign-ins. Try again in a few minutes.");
        }
        User user = users.login(email, password);   // ValidationException if a field is empty
        if (user == null) {
            tokens.recordFailure(email);
            throw new ApiException(401, "Invalid email or password.");
        }
        tokens.clearFailures(email);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("token", tokens.issue(user));
        out.put("user", userJson(user));
        return out;
    }

    private Object changeRegistration(HttpExchange ex, int eventId, boolean register) {
        User me = requireRole(ex, Role.PARTICIPANT);
        Event event = visibleEvent(eventId);
        if (register) registrations.register(me, event); else registrations.cancel(me, event);
        return Map.of("ok", true, "registered", register);
    }

    private Event visibleEvent(int id) {
        Event e = events.findById(id);
        if (e == null || !e.getStatus().isVisibleToParticipants()) throw new ApiException(404, "Event not found.");
        return e;
    }

    // ---------- auth helpers ----------

    private User requireUser(HttpExchange ex) {
        User u = tokens.lookup(bearer(ex));
        if (u == null) throw new ApiException(401, "Sign in first.");
        return u;
    }

    private User requireRole(HttpExchange ex, Role... roles) {
        User u = requireUser(ex);
        for (Role r : roles) if (u.getRole() == r) return u;
        throw new ApiException(403, "Your role cannot do that.");
    }

    private static String bearer(HttpExchange ex) {
        String h = ex.getRequestHeaders().getFirst("Authorization");
        return h != null && h.regionMatches(true, 0, "Bearer ", 0, 7) ? h.substring(7).trim() : null;
    }

    // ---------- JSON views (only fields a browser needs; never password hashes) ----------

    static Map<String, Object> userJson(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userId", u.getUserId());
        m.put("name", u.getFullName());
        m.put("email", u.getEmail());
        m.put("role", u.getRole());
        m.put("collegeId", u.getCollegeId());
        return m;
    }

    static Map<String, Object> eventJson(Event e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("eventId", e.getEventId());
        m.put("name", e.getName());
        m.put("category", e.getCategoryName());
        m.put("description", e.getDescription());
        m.put("teamType", e.getTeamType());
        m.put("minTeamSize", e.getMinTeamSize());
        m.put("maxTeamSize", e.getMaxTeamSize());
        m.put("entryFee", e.getEntryFee());
        m.put("status", e.getStatus());
        m.put("statusLabel", e.getStatus().getLabel());
        m.put("venue", e.getVenueName());
        m.put("date", e.getSlotDate());
        m.put("start", e.getStartTime());
        m.put("end", e.getEndTime());
        m.put("maxParticipants", e.getMaxParticipants());
        m.put("registered", e.getRegisteredCount());
        m.put("seatsLeft", e.getSeatsLeft());
        return m;
    }

    static Map<String, Object> registrationJson(Registration r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("eventId", r.getEventId());
        m.put("event", r.getEventName());
        m.put("category", r.getCategoryName());
        m.put("eventStatus", r.getEventStatus());
        m.put("venue", r.getVenueName());
        m.put("date", r.getSlotDate());
        m.put("active", r.isActive());
        return m;
    }

    // ---------- plumbing ----------

    private void addCommonHeaders(HttpExchange ex) {
        var h = ex.getResponseHeaders();
        h.set("Access-Control-Allow-Origin", allowedOrigin);
        h.set("Vary", "Origin");
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Cache-Control", "no-store");
    }

    private static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            byte[] data = in.readNBytes(MAX_BODY_BYTES + 1);
            if (data.length > MAX_BODY_BYTES) throw new ApiException(413, "Request body is too large.");
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    private static String text(Object o) {
        return o instanceof String s ? s : "";
    }

    private static void send(HttpExchange ex, int status, Object body) throws IOException {
        byte[] bytes = Json.write(body).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }
}
