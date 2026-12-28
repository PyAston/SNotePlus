package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small strict JSON codec used by the on-device navigation store.
 *
 * The extension can run inside a host app with an old org.json implementation, so the
 * navigation data layer keeps its own bounded parser/writer. Supported values are
 * Map&lt;String,Object&gt;, List&lt;Object&gt;, String, Boolean, Long/Double and null.
 */
final class JsonLite {
    static final int MAX_CHARS = 2 * 1024 * 1024;
    static final int MAX_DEPTH = 24;
    private JsonLite() {}

    static Object parse(String text) {
        if (text == null) throw new IllegalArgumentException("Missing JSON");
        if (text.length() > MAX_CHARS) throw new IllegalArgumentException("JSON too large");
        Parser parser = new Parser(text);
        Object value = parser.value(0);
        parser.space();
        if (parser.pos != text.length()) throw new IllegalArgumentException("Trailing JSON data");
        return value;
    }

    static String stringify(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value, 0);
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> object(Object value) {
        if (!(value instanceof Map)) throw new IllegalArgumentException("Expected JSON object");
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    static List<Object> array(Object value) {
        if (!(value instanceof List)) throw new IllegalArgumentException("Expected JSON array");
        return (List<Object>) value;
    }

    static String string(Map<String, Object> object, String key) {
        Object value = object.get(key);
        if (!(value instanceof String)) throw new IllegalArgumentException("Invalid string: " + key);
        return (String) value;
    }

    static long integer(Map<String, Object> object, String key) {
        Object value = object.get(key);
        if (!(value instanceof Long) || (Long) value < Integer.MIN_VALUE || (Long) value > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid integer: " + key);
        return (Long) value;
    }

    static int intValue(Map<String, Object> object, String key) {
        return (int) integer(object, key);
    }

    static float number(Map<String, Object> object, String key) {
        Object value = object.get(key);
        if (!(value instanceof Number)) throw new IllegalArgumentException("Invalid number: " + key);
        double number = ((Number) value).doubleValue();
        if (Double.isNaN(number) || Double.isInfinite(number))
            throw new IllegalArgumentException("Invalid number: " + key);
        return (float) number;
    }

    private static final class Parser {
        final String text;
        int pos;

        Parser(String text) { this.text = text; }

        void space() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++;
                else break;
            }
        }

        Object value(int depth) {
            space();
            if (pos >= text.length()) throw new IllegalArgumentException("Unexpected end of JSON");
            char c = text.charAt(pos);
            switch (c) {
                case '{': return object(depth + 1);
                case '[': return array(depth + 1);
                case '"': return string();
                case 't': literal("true"); return Boolean.TRUE;
                case 'f': literal("false"); return Boolean.FALSE;
                case 'n': literal("null"); return null;
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) return number();
                    throw new IllegalArgumentException("Unexpected JSON token");
            }
        }

        Map<String, Object> object(int depth) {
            if (depth > MAX_DEPTH) throw new IllegalArgumentException("JSON too deep");
            pos++;
            LinkedHashMap<String, Object> result = new LinkedHashMap<>();
            space();
            if (peek('}')) { pos++; return result; }
            while (true) {
                space();
                if (!peek('"')) throw new IllegalArgumentException("Object key must be a string");
                String key = string();
                space();
                expect(':');
                result.put(key, value(depth));
                space();
                if (peek('}')) { pos++; return result; }
                expect(',');
            }
        }

        List<Object> array(int depth) {
            if (depth > MAX_DEPTH) throw new IllegalArgumentException("JSON too deep");
            pos++;
            ArrayList<Object> result = new ArrayList<>();
            space();
            if (peek(']')) { pos++; return result; }
            while (true) {
                result.add(value(depth));
                space();
                if (peek(']')) { pos++; return result; }
                expect(',');
            }
        }

        String string() {
            expect('"');
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return out.toString();
                if (c < 0x20) throw new IllegalArgumentException("Control character in JSON string");
                if (c != '\\') { out.append(c); continue; }
                if (pos >= text.length()) throw new IllegalArgumentException("Incomplete escape");
                char e = text.charAt(pos++);
                switch (e) {
                    case '"': out.append('"'); break;
                    case '\\': out.append('\\'); break;
                    case '/': out.append('/'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'n': out.append('\n'); break;
                    case 'r': out.append('\r'); break;
                    case 't': out.append('\t'); break;
                    case 'u':
                        if (pos + 4 > text.length()) throw new IllegalArgumentException("Incomplete unicode escape");
                        int value = 0;
                        for (int i = 0; i < 4; i++) {
                            int digit = Character.digit(text.charAt(pos++), 16);
                            if (digit < 0) throw new IllegalArgumentException("Invalid unicode escape");
                            value = (value << 4) | digit;
                        }
                        out.append((char) value);
                        break;
                    default: throw new IllegalArgumentException("Invalid JSON escape");
                }
            }
            throw new IllegalArgumentException("Unterminated JSON string");
        }

        Object number() {
            int start = pos;
            if (peek('-')) pos++;
            if (peek('0')) pos++;
            else {
                if (pos >= text.length() || !digit(text.charAt(pos)))
                    throw new IllegalArgumentException("Invalid JSON number");
                while (pos < text.length() && digit(text.charAt(pos))) pos++;
            }
            boolean floating = false;
            if (peek('.')) {
                floating = true;
                pos++;
                if (pos >= text.length() || !digit(text.charAt(pos)))
                    throw new IllegalArgumentException("Invalid JSON fraction");
                while (pos < text.length() && digit(text.charAt(pos))) pos++;
            }
            char e = pos < text.length() ? text.charAt(pos) : 0;
            if (e == 'e' || e == 'E') {
                floating = true;
                pos++;
                if (peek('+') || peek('-')) pos++;
                if (pos >= text.length() || !digit(text.charAt(pos)))
                    throw new IllegalArgumentException("Invalid JSON exponent");
                while (pos < text.length() && digit(text.charAt(pos))) pos++;
            }
            String source = text.substring(start, pos);
            try {
                if (!floating) return Long.parseLong(source);
                double value = Double.parseDouble(source);
                if (Double.isNaN(value) || Double.isInfinite(value))
                    throw new IllegalArgumentException("JSON number out of range");
                return value;
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("JSON number out of range");
            }
        }

        void literal(String value) {
            if (!text.startsWith(value, pos)) throw new IllegalArgumentException("Invalid JSON literal");
            pos += value.length();
        }

        boolean peek(char value) { return pos < text.length() && text.charAt(pos) == value; }

        void expect(char value) {
            if (!peek(value)) throw new IllegalArgumentException("Expected JSON token: " + value);
            pos++;
        }

        static boolean digit(char value) { return value >= '0' && value <= '9'; }
    }

    private static void write(StringBuilder out, Object value, int depth) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("JSON too deep");
        if (value == null) { out.append("null"); return; }
        if (value instanceof String) { writeString(out, (String) value); return; }
        if (value instanceof Boolean || value instanceof Long || value instanceof Integer) {
            out.append(value);
            return;
        }
        if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            if (Double.isNaN(number) || Double.isInfinite(number))
                throw new IllegalArgumentException("Non-finite JSON number");
            out.append(value);
            return;
        }
        if (value instanceof Map) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!(entry.getKey() instanceof String))
                    throw new IllegalArgumentException("JSON object keys must be strings");
                if (!first) out.append(',');
                first = false;
                writeString(out, (String) entry.getKey());
                out.append(':');
                write(out, entry.getValue(), depth + 1);
            }
            out.append('}');
            return;
        }
        if (value instanceof Iterable) {
            out.append('[');
            boolean first = true;
            for (Object item : (Iterable<?>) value) {
                if (!first) out.append(',');
                first = false;
                write(out, item, depth + 1);
            }
            out.append(']');
            return;
        }
        throw new IllegalArgumentException("Unsupported JSON value: " + value.getClass().getName());
    }

    private static void writeString(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) appendEscape(out, c);
                    else if (Character.isHighSurrogate(c)) {
                        if (i + 1 < value.length() && Character.isLowSurrogate(value.charAt(i + 1))) {
                            out.append(c).append(value.charAt(++i));
                        } else {
                            appendEscape(out, c);
                        }
                    } else if (Character.isLowSurrogate(c)) {
                        appendEscape(out, c);
                    } else {
                        out.append(c);
                    }
            }
        }
        out.append('"');
    }

    private static void appendEscape(StringBuilder out, char c) {
        out.append("\\u");
        String hex = Integer.toHexString(c);
        for (int i = hex.length(); i < 4; i++) out.append('0');
        out.append(hex);
    }
}
