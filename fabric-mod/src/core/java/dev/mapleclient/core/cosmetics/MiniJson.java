package dev.mapleclient.core.cosmetics;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight RFC-8259 JSON parser for Maple Core (Java 8 compatible, zero third-party dependencies).
 * Enforces strict size and recursion depth caps before allocating objects.
 */
public final class MiniJson {
    static final int MAX_JSON_BYTES = 4 * 1024 * 1024;
    static final int MAX_DEPTH = 48;

    private final String src;
    private final int len;
    private int pos;

    private MiniJson(String src) {
        this.src = src;
        this.len = src.length();
        this.pos = 0;
    }

    static Object parse(byte[] utf8Bytes) {
        if (utf8Bytes == null || utf8Bytes.length == 0) {
            throw new IllegalArgumentException("Empty JSON payload");
        }
        if (utf8Bytes.length > MAX_JSON_BYTES) {
            throw new IllegalArgumentException("JSON payload exceeds size limit");
        }
        return parse(new String(utf8Bytes, StandardCharsets.UTF_8));
    }

    /** Objects become maps, arrays lists, numbers doubles. Throws IllegalArgumentException when the text is not JSON. */
    public static Object parse(String text) {
        if (text == null || text.isEmpty()) {
            throw new IllegalArgumentException("Empty JSON payload");
        }
        if (text.length() > MAX_JSON_BYTES) {
            throw new IllegalArgumentException("JSON payload exceeds character limit");
        }
        MiniJson parser = new MiniJson(text);
        parser.skipWhitespace();
        Object value = parser.readValue(0);
        parser.skipWhitespace();
        if (parser.pos != parser.len) {
            throw new IllegalArgumentException("Unexpected trailing characters at offset " + parser.pos);
        }
        return value;
    }

    private Object readValue(int depth) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("JSON nesting exceeds maximum depth");
        }
        skipWhitespace();
        if (pos >= len) {
            throw new IllegalArgumentException("Unexpected end of JSON input");
        }
        char c = src.charAt(pos);
        switch (c) {
            case '{':
                return readObject(depth + 1);
            case '[':
                return readArray(depth + 1);
            case '"':
                return readString();
            case 't':
                expectLiteral("true");
                return Boolean.TRUE;
            case 'f':
                expectLiteral("false");
                return Boolean.FALSE;
            case 'n':
                expectLiteral("null");
                return null;
            default:
                if (c == '-' || (c >= '0' && c <= '9')) {
                    return readNumber();
                }
                throw new IllegalArgumentException("Unexpected token '" + c + "' at offset " + pos);
        }
    }

    private Map<String, Object> readObject(int depth) {
        pos++; // consume '{'
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        skipWhitespace();
        if (pos < len && src.charAt(pos) == '}') {
            pos++;
            return map;
        }
        while (pos < len) {
            skipWhitespace();
            if (pos >= len || src.charAt(pos) != '"') {
                throw new IllegalArgumentException("Expected object key string at offset " + pos);
            }
            String key = readString();
            skipWhitespace();
            if (pos >= len || src.charAt(pos) != ':') {
                throw new IllegalArgumentException("Expected ':' after key at offset " + pos);
            }
            pos++;
            Object val = readValue(depth);
            map.put(key, val);
            skipWhitespace();
            if (pos >= len) {
                throw new IllegalArgumentException("Unterminated JSON object");
            }
            char sep = src.charAt(pos++);
            if (sep == '}') {
                return map;
            }
            if (sep != ',') {
                throw new IllegalArgumentException("Expected ',' or '}' at offset " + (pos - 1));
            }
        }
        throw new IllegalArgumentException("Unterminated JSON object");
    }

    private List<Object> readArray(int depth) {
        pos++; // consume '['
        List<Object> list = new ArrayList<Object>();
        skipWhitespace();
        if (pos < len && src.charAt(pos) == ']') {
            pos++;
            return list;
        }
        while (pos < len) {
            list.add(readValue(depth));
            skipWhitespace();
            if (pos >= len) {
                throw new IllegalArgumentException("Unterminated JSON array");
            }
            char sep = src.charAt(pos++);
            if (sep == ']') {
                return list;
            }
            if (sep != ',') {
                throw new IllegalArgumentException("Expected ',' or ']' at offset " + (pos - 1));
            }
        }
        throw new IllegalArgumentException("Unterminated JSON array");
    }

    private String readString() {
        pos++; // consume '"'
        StringBuilder sb = new StringBuilder();
        while (pos < len) {
            char c = src.charAt(pos++);
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\') {
                if (pos >= len) {
                    throw new IllegalArgumentException("Unterminated escape sequence");
                }
                char esc = src.charAt(pos++);
                switch (esc) {
                    case '"':
                    case '\\':
                    case '/':
                        sb.append(esc);
                        break;
                    case 'b':
                        sb.append('\b');
                        break;
                    case 'f':
                        sb.append('\f');
                        break;
                    case 'n':
                        sb.append('\n');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case 'u':
                        if (pos + 4 > len) {
                            throw new IllegalArgumentException("Incomplete unicode escape");
                        }
                        int code = Integer.parseInt(src.substring(pos, pos + 4), 16);
                        sb.append((char) code);
                        pos += 4;
                        break;
                    default:
                        throw new IllegalArgumentException("Invalid escape '\\" + esc + "'");
                }
            } else {
                sb.append(c);
            }
        }
        throw new IllegalArgumentException("Unterminated JSON string");
    }

    private Double readNumber() {
        int start = pos;
        if (src.charAt(pos) == '-') {
            pos++;
        }
        int intDigits = 0;
        while (pos < len && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') {
            pos++;
            intDigits++;
        }
        if (intDigits == 0) {
            throw new IllegalArgumentException("Invalid number at offset " + start);
        }
        if (pos < len && src.charAt(pos) == '.') {
            pos++;
            int fracDigits = 0;
            while (pos < len && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') {
                pos++;
                fracDigits++;
            }
            if (fracDigits == 0) {
                throw new IllegalArgumentException("Invalid fractional number at offset " + start);
            }
        }
        if (pos < len && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
            pos++;
            if (pos < len && (src.charAt(pos) == '+' || src.charAt(pos) == '-')) {
                pos++;
            }
            int expDigits = 0;
            while (pos < len && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') {
                pos++;
                expDigits++;
            }
            if (expDigits == 0) {
                throw new IllegalArgumentException("Invalid exponent at offset " + start);
            }
        }
        double value = Double.parseDouble(src.substring(start, pos));
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Non-finite number at offset " + start);
        }
        return Double.valueOf(value);
    }

    private void expectLiteral(String expected) {
        int end = pos + expected.length();
        if (end > len || !src.regionMatches(pos, expected, 0, expected.length())) {
            throw new IllegalArgumentException("Expected '" + expected + "' at offset " + pos);
        }
        pos = end;
    }

    private void skipWhitespace() {
        while (pos < len) {
            char c = src.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                pos++;
            } else {
                break;
            }
        }
    }
}
