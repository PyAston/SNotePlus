package io.github.pyaston.snoteplus.extension;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class JsonLiteTest {
    private static int checks;
    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        checks++;
    }
    private static void invalid(String text, String name) {
        try { JsonLite.parse(text); throw new AssertionError(name); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    public static void main(String[] args) {
        Map<String, Object> root = JsonLite.object(JsonLite.parse(
            " {\"a\":1,\"b\":-2.5e2,\"c\":[true,false,null,\"x\\n\\u4e2d\\ud83d\\ude00\"],\"d\":{\"k\":\"v\"}} "));
        check(JsonLite.intValue(root, "a") == 1, "integer");
        check(root.get("b").equals(-250.0d), "fraction/exponent");
        List<Object> list = JsonLite.array(root.get("c"));
        check(list.size() == 4 && list.get(0).equals(Boolean.TRUE) && list.get(1).equals(Boolean.FALSE)
            && list.get(2) == null, "array booleans and null");
        check("x\n中😀".equals(list.get(3)), "string escapes and surrogate pair");
        check("v".equals(JsonLite.string(JsonLite.object(root.get("d")), "k")), "nested object");
        check(JsonLite.intValue(root, "a") == 1 && JsonLite.number(root, "b") == -250f, "typed getters");

        String text = "line\n\"quoted\"\\slash\t中😀\u0001";
        check(text.equals(JsonLite.parse(JsonLite.stringify(text))), "stringify roundtrip/control escaping");
        LinkedHashMap<String, Object> back = new LinkedHashMap<>();
        back.put("list", Arrays.<Object>asList(1L, 2.5d, true, null, "中"));
        check(JsonLite.stringify(back).equals(JsonLite.stringify(JsonLite.parse(JsonLite.stringify(back)))),
            "object/list roundtrip");
        check(JsonLite.parse("[]") instanceof List && JsonLite.parse("{}") instanceof Map, "empty containers");
        check(JsonLite.parse("9223372036854775807") instanceof Long, "large integer");
        invalid("", "empty");
        invalid("{\"a\":1,}", "trailing comma");
        invalid("[1 2]", "missing comma");
        invalid("{\"a\":01}", "leading zero");
        invalid("\"bad\\x\"", "bad escape");
        invalid("\"unterminated", "unterminated string");
        invalid("true false", "trailing data");
        invalid("'single'", "non-standard quotes");
        invalid("NaN", "non-standard number");
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < JsonLite.MAX_DEPTH + 3; i++) deep.append('[');
        for (int i = 0; i < JsonLite.MAX_DEPTH + 3; i++) deep.append(']');
        invalid(deep.toString(), "depth limit");
        try { JsonLite.stringify(new Object()); throw new AssertionError("unsupported object accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        System.out.println("JsonLite: " + checks + " checks passed");
    }
}
