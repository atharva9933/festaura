package com.festaura.api;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Minimal JSON writer and parser (no extra dependency). Records, maps, lists, enums and java.time values are written. */
public final class Json {

    /** Thrown for malformed input; the message is safe to show to API clients. */
    public static class ParseException extends RuntimeException {
        public ParseException(String message) {
            super(message);
        }
    }

    private static final int MAX_DEPTH = 32;

    private Json() {
    }

    // ---------- writing ----------

    public static String write(Object value) {
        StringBuilder sb = new StringBuilder();
        write(sb, value, 0);
        return sb.toString();
    }

    private static void write(StringBuilder sb, Object v, int depth) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("Too deeply nested");
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String s) {
            quote(sb, s);
        } else if (v instanceof Boolean || v instanceof Integer || v instanceof Long || v instanceof Short) {
            sb.append(v);
        } else if (v instanceof BigDecimal d) {
            sb.append(d.toPlainString());
        } else if (v instanceof Double d) {
            sb.append(d.isNaN() || d.isInfinite() ? "null" : BigDecimal.valueOf(d).toPlainString());
        } else if (v instanceof Float f) {
            sb.append(f.isNaN() || f.isInfinite() ? "null" : BigDecimal.valueOf(f).toPlainString());
        } else if (v instanceof Number n) {
            sb.append(n);
        } else if (v instanceof Enum<?> e) {
            quote(sb, e.name());
        } else if (v instanceof TemporalAccessor t) {
            quote(sb, t.toString());
        } else if (v instanceof Map<?, ?> m) {
            sb.append('{');
            boolean first = true;
            for (var e : m.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                quote(sb, String.valueOf(e.getKey()));
                sb.append(':');
                write(sb, e.getValue(), depth + 1);
            }
            sb.append('}');
        } else if (v instanceof Collection<?> c) {
            sb.append('[');
            boolean first = true;
            for (Object o : c) {
                if (!first) sb.append(',');
                first = false;
                write(sb, o, depth + 1);
            }
            sb.append(']');
        } else if (v.getClass().isRecord()) {
            sb.append('{');
            boolean first = true;
            try {
                for (RecordComponent rc : v.getClass().getRecordComponents()) {
                    if (!first) sb.append(',');
                    first = false;
                    quote(sb, rc.getName());
                    sb.append(':');
                    var accessor = rc.getAccessor();
                    accessor.setAccessible(true);
                    write(sb, accessor.invoke(v), depth + 1);
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot write " + v.getClass().getSimpleName(), e);
            }
            sb.append('}');
        } else {
            quote(sb, v.toString());
        }
    }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c);
                }
            }
        }
        sb.append('"');
    }

    // ---------- parsing ----------

    /** Parses JSON into Map / List / String / BigDecimal / Boolean / null. */
    public static Object parse(String text) {
        if (text == null) throw new ParseException("Empty body");
        Parser p = new Parser(text);
        p.skipWs();
        Object value = p.value(0);
        p.skipWs();
        if (!p.atEnd()) throw new ParseException("Unexpected text after the JSON value");
        return value;
    }

    /** Parses a JSON object; anything else is an error. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object v = parse(text);
        if (!(v instanceof Map)) throw new ParseException("Expected a JSON object");
        return (Map<String, Object>) v;
    }

    private static final class Parser {
        private final String s;
        private int i;

        Parser(String s) {
            this.s = s;
        }

        boolean atEnd() {
            return i >= s.length();
        }

        void skipWs() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        Object value(int depth) {
            if (depth > MAX_DEPTH) throw new ParseException("Too deeply nested");
            if (atEnd()) throw new ParseException("Unexpected end of JSON");
            char c = s.charAt(i);
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            return number();
        }

        Map<String, Object> object(int depth) {
            Map<String, Object> out = new LinkedHashMap<>();
            i++;
            skipWs();
            if (peek('}')) { i++; return out; }
            while (true) {
                skipWs();
                if (atEnd() || s.charAt(i) != '"') throw new ParseException("Expected a property name");
                String key = string();
                skipWs();
                if (!peek(':')) throw new ParseException("Expected ':' after property name");
                i++;
                skipWs();
                out.put(key, value(depth + 1));
                skipWs();
                if (peek(',')) { i++; continue; }
                if (peek('}')) { i++; return out; }
                throw new ParseException("Expected ',' or '}'");
            }
        }

        List<Object> array(int depth) {
            List<Object> out = new ArrayList<>();
            i++;
            skipWs();
            if (peek(']')) { i++; return out; }
            while (true) {
                skipWs();
                out.add(value(depth + 1));
                skipWs();
                if (peek(',')) { i++; continue; }
                if (peek(']')) { i++; return out; }
                throw new ParseException("Expected ',' or ']'");
            }
        }

        String string() {
            StringBuilder sb = new StringBuilder();
            i++;
            while (true) {
                if (atEnd()) throw new ParseException("Unterminated string");
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c < 0x20) throw new ParseException("Control character in string");
                if (c != '\\') { sb.append(c); continue; }
                if (atEnd()) throw new ParseException("Unterminated escape");
                char e = s.charAt(i++);
                switch (e) {
                    case '"', '\\', '/' -> sb.append(e);
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'u' -> {
                        if (i + 4 > s.length()) throw new ParseException("Bad unicode escape");
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        } catch (NumberFormatException ex) {
                            throw new ParseException("Bad unicode escape");
                        }
                        i += 4;
                    }
                    default -> throw new ParseException("Bad escape \\" + e);
                }
            }
        }

        BigDecimal number() {
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (start == i) throw new ParseException("Unexpected character '" + s.charAt(i) + "'");
            try {
                return new BigDecimal(s.substring(start, i));
            } catch (NumberFormatException e) {
                throw new ParseException("Bad number");
            }
        }

        boolean peek(char c) {
            return i < s.length() && s.charAt(i) == c;
        }
    }
}
