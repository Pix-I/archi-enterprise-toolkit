package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A small JSON reader (Archi does not ship a JSON library).
 * Objects become LinkedHashMap (keys in file order), arrays ArrayList, numbers
 * BigDecimal, and true/false/null Boolean/null.
 */
public final class Json {

    private final String text;
    private int pos;

    private Json(String text) {
        this.text = text;
    }

    /** Parses a JSON document; throws IllegalArgumentException with the position on bad JSON. */
    public static Object parse(String text) {
        Json json = new Json(text);
        json.skipSpace();
        Object value = json.value();
        json.skipSpace();
        if(json.pos != text.length()) {
            throw json.error("unexpected text after the end");
        }
        return value;
    }

    private Object value() {
        if(pos >= text.length()) {
            throw error("unexpected end");
        }
        char c = text.charAt(pos);
        return switch(c) {
            case '{' -> object();
            case '[' -> array();
            case '"' -> string();
            case 't' -> literal("true", Boolean.TRUE);
            case 'f' -> literal("false", Boolean.FALSE);
            case 'n' -> literal("null", null);
            default -> {
                if(c == '-' || (c >= '0' && c <= '9')) {
                    yield number();
                }
                throw error("unexpected '" + c + "'");
            }
        };
    }

    private Map<String, Object> object() {
        Map<String, Object> result = new LinkedHashMap<>();
        pos++; // {
        skipSpace();
        if(peek() == '}') {
            pos++;
            return result;
        }
        while(true) {
            skipSpace();
            if(peek() != '"') {
                throw error("expected a quoted key");
            }
            String key = string();
            skipSpace();
            expect(':');
            skipSpace();
            result.put(key, value());
            skipSpace();
            char c = next();
            if(c == '}') {
                return result;
            }
            if(c != ',') {
                pos--;
                throw error("expected ',' or '}'");
            }
        }
    }

    private List<Object> array() {
        List<Object> result = new ArrayList<>();
        pos++; // [
        skipSpace();
        if(peek() == ']') {
            pos++;
            return result;
        }
        while(true) {
            skipSpace();
            result.add(value());
            skipSpace();
            char c = next();
            if(c == ']') {
                return result;
            }
            if(c != ',') {
                pos--;
                throw error("expected ',' or ']'");
            }
        }
    }

    private String string() {
        pos++; // opening quote
        StringBuilder out = new StringBuilder();
        while(true) {
            char c = next();
            if(c == '"') {
                return out.toString();
            }
            if(c == '\\') {
                char e = next();
                switch(e) {
                    case '"', '\\', '/' -> out.append(e);
                    case 'b' -> out.append('\b');
                    case 'f' -> out.append('\f');
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case 'u' -> {
                        if(pos + 4 > text.length()) {
                            throw error("bad \\u escape");
                        }
                        try {
                            out.append((char)Integer.parseInt(text.substring(pos, pos + 4), 16));
                        }
                        catch(NumberFormatException ex) {
                            throw error("bad \\u escape");
                        }
                        pos += 4;
                    }
                    default -> throw error("bad escape \\" + e);
                }
            }
            else if(c < 0x20) {
                throw error("control character in a string");
            }
            else {
                out.append(c);
            }
        }
    }

    private BigDecimal number() {
        int start = pos;
        if(peek() == '-') {
            pos++;
        }
        while(pos < text.length() && "0123456789.eE+-".indexOf(text.charAt(pos)) >= 0) {
            pos++;
        }
        try {
            return new BigDecimal(text.substring(start, pos));
        }
        catch(NumberFormatException ex) {
            pos = start;
            throw error("bad number");
        }
    }

    private Object literal(String word, Object value) {
        if(!text.startsWith(word, pos)) {
            throw error("unexpected text");
        }
        pos += word.length();
        return value;
    }

    private void skipSpace() {
        while(pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }

    private char peek() {
        return pos < text.length() ? text.charAt(pos) : '\0';
    }

    private char next() {
        if(pos >= text.length()) {
            throw error("unexpected end");
        }
        return text.charAt(pos++);
    }

    private void expect(char c) {
        if(next() != c) {
            pos--;
            throw error("expected '" + c + "'");
        }
    }

    private IllegalArgumentException error(String message) {
        int line = 1;
        int column = 1;
        for(int i = 0; i < Math.min(pos, text.length()); i++) {
            if(text.charAt(i) == '\n') {
                line++;
                column = 1;
            }
            else {
                column++;
            }
        }
        return new IllegalArgumentException("Not valid JSON (line " + line + ", column " + column + "): " + message);
    }
}
