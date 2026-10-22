package com.festaura.api;

/**
 * Starts the REST API (no JavaFX needed). Settings come from environment variables or arguments:
 * FESTAURA_API_HOST (default 127.0.0.1, so only this machine can reach it), FESTAURA_API_PORT (default 8080),
 * FESTAURA_ALLOWED_ORIGIN (default *, set it to your GitHub Pages origin, e.g. https://you.github.io).
 */
public final class ApiMain {

    private ApiMain() {
    }

    public static void main(String[] args) throws Exception {
        String host = setting("FESTAURA_API_HOST", args.length > 0 ? args[0] : null, "127.0.0.1");
        int port = Integer.parseInt(setting("FESTAURA_API_PORT", args.length > 1 ? args[1] : null, "8080"));
        String origin = setting("FESTAURA_ALLOWED_ORIGIN", args.length > 2 ? args[2] : null, "*");

        ApiServer server = ApiServer.create(origin);
        int bound = server.start(host, port);
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        System.out.println("FestAura API listening on http://" + host + ":" + bound + "/api (allowed origin: " + origin + ")");
        System.out.println("Press Ctrl+C to stop.");
        Thread.currentThread().join();
    }

    private static String setting(String env, String arg, String fallback) {
        if (arg != null && !arg.isBlank()) return arg;
        String v = System.getenv(env);
        return v == null || v.isBlank() ? fallback : v;
    }
}
