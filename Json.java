package dev.mcagent.agent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** РњРёРЅРёРјР°Р»СЊРЅС‹Р№ JSON: С…РІР°С‚Р°РµС‚ РґР»СЏ Claude API, РІРЅРµС€РЅРёС… Р±РёР±Р»РёРѕС‚РµРє РЅРµС‚. */
final class Json {
    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    static Object parse(String text) {
        Json p = new Json(text);
        p.ws();
        Object v = p.value();
        p.ws();
        if (p.i != p.s.length()) throw p.err("Р»РёС€РЅРёРµ СЃРёРјРІРѕР»С‹ РїРѕСЃР»Рµ JSON");
        return v;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> obj(Object o) { return (Map<String, Object>) o; }

    @SuppressWarnings("unchecked")
    static List<Object> arr(Object o) { return (List<Object>) o; }

    // ---------- СЂР°Р·Р±РѕСЂ ----------

    private RuntimeException err(String m) { return new IllegalArgumentException("JSON: " + m + " (РїРѕР·РёС†РёСЏ " + i + ")"); }

    private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

    private boolean peek(char c) { return i < s.length() && s.charAt(i) == c; }

    private Object value() {
        if (i >= s.length()) throw err("РЅРµРѕР¶РёРґР°РЅРЅС‹Р№ РєРѕРЅРµС†");
        char c = s.charAt(i);
        switch (c) {
            case '{': return object();
            case '[': return array();
            case '"': return string();
            case 't': expect("true"); return Boolean.TRUE;
            case 'f': expect("false"); return Boolean.FALSE;
            case 'n': expect("null"); return null;
            default: return number();
        }
    }

    private void expect(String w) {
        if (!s.startsWith(w, i)) throw err("РѕР¶РёРґР°Р»РѕСЃСЊ " + w);
        i += w.length();
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<>();
        i++;
        ws();
        if (peek('}')) { i++; return m; }
        while (true) {
            ws();
            String k = string();
            ws();
            if (!peek(':')) throw err("РѕР¶РёРґР°Р»РѕСЃСЊ ':'");
            i++;
            ws();
            m.put(k, value());
            ws();
            if (peek(',')) { i++; continue; }
            if (peek('}')) { i++; return m; }
            throw err("РѕР¶РёРґР°Р»РѕСЃСЊ ',' РёР»Рё '}'");
        }
    }

    private List<Object> array() {
        List<Object> l = new ArrayList<>();
        i++;
        ws();
        if (peek(']')) { i++; return l; }
        while (true) {
            ws();
            l.add(value());
            ws();
            if (peek(',')) { i++; continue; }
            if (peek(']')) { i++; return l; }
            throw err("РѕР¶РёРґР°Р»РѕСЃСЊ ',' РёР»Рё ']'");
        }
    }

    private String string() {
        if (!peek('"')) throw err("РѕР¶РёРґР°Р»Р°СЃСЊ СЃС‚СЂРѕРєР°");
        i++;
        StringBuilder b = new StringBuilder();
        while (true) {
            if (i >= s.length()) throw err("СЃС‚СЂРѕРєР° РЅРµ Р·Р°РєСЂС‹С‚Р°");
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            char e = s.charAt(i++);
            switch (e) {
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                    break;
                default: b.append(e); // \" \\ \/
            }
        }
    }

    private Double number() {
        int st = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        if (st == i) throw err("РЅРµРѕР¶РёРґР°РЅРЅС‹Р№ СЃРёРјРІРѕР» '" + s.charAt(i) + "'");
        return Double.parseDouble(s.substring(st, i));
    }

    // ---------- Р·Р°РїРёСЃСЊ ----------

    static String write(Object o) { return write(o, false); }

    /** asciiOnly = true: РІСЃС‘ РЅРµ-ASCII СѓС…РѕРґРёС‚ РєР°Рє \\uXXXX (РЅСѓР¶РЅРѕ РґР»СЏ РєРѕРјР°РЅРґ РїРѕ RCON). */
    static String write(Object o, boolean asciiOnly) {
        StringBuilder b = new StringBuilder();
        write(b, o, asciiOnly);
        return b.toString();
    }

    private static void write(StringBuilder b, Object o, boolean ascii) {
        if (o == null) {
            b.append("null");
        } else if (o instanceof String str) {
            quote(b, str, ascii);
        } else if (o instanceof Boolean || o instanceof Integer || o instanceof Long) {
            b.append(o);
        } else if (o instanceof Number n) {
            double d = n.doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append((long) d); else b.append(d);
        } else if (o instanceof Map<?, ?> m) {
            b.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) b.append(',');
                first = false;
                quote(b, String.valueOf(e.getKey()), ascii);
                b.append(':');
                write(b, e.getValue(), ascii);
            }
            b.append('}');
        } else if (o instanceof List<?> l) {
            b.append('[');
            for (int k = 0; k < l.size(); k++) {
                if (k > 0) b.append(',');
                write(b, l.get(k), ascii);
            }
            b.append(']');
        } else {
            throw new IllegalArgumentException("JSON: РЅРµРїРѕРґРґРµСЂР¶РёРІР°РµРјС‹Р№ С‚РёРї " + o.getClass());
        }
    }

    private static void quote(StringBuilder b, String s, boolean ascii) {
        b.append('"');
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20 || (ascii && c > 0x7e)) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        b.append('"');
    }
  }
