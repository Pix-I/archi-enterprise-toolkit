package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Reads YAML (e.g. a Swagger written in YAML) with SnakeYAML, bundled in lib/, and gives
 * back the same kinds of values as {@link Json#parse}: maps with text keys, lists, text,
 * BigDecimal numbers, booleans and null. Only plain data is read: YAML tags that would
 * create Java objects are refused.
 */
final class Yaml {

    private Yaml() {
    }

    /** @throws IllegalArgumentException if the text is not valid YAML, with the line and column */
    static Object parse(String text) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(50);
        org.yaml.snakeyaml.Yaml yaml = new org.yaml.snakeyaml.Yaml(new SafeConstructor(options));
        try {
            return plain(yaml.load(text));
        }
        catch(MarkedYAMLException ex) {
            Mark mark = ex.getProblemMark();
            String where = mark == null ? "" : " at line " + (mark.getLine() + 1) + ", column " + (mark.getColumn() + 1);
            throw new IllegalArgumentException("Not valid YAML" + where + ": " + ex.getProblem(), ex);
        }
        catch(YAMLException ex) {
            throw new IllegalArgumentException("Not valid YAML: " + ex.getMessage(), ex);
        }
    }

    /** SnakeYAML's values turned into Json's: text keys, BigDecimal numbers, dates as text. */
    private static Object plain(Object value) {
        if(value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for(Map.Entry<?, ?> entry : map.entrySet()) {
                result.put(String.valueOf(entry.getKey()), plain(entry.getValue())); // e.g. response code 200 -> "200"
            }
            return result;
        }
        if(value instanceof List<?> list) {
            List<Object> result = new ArrayList<>(list.size());
            for(Object item : list) {
                result.add(plain(item));
            }
            return result;
        }
        if(value instanceof Number number) {
            try {
                return new BigDecimal(number.toString());
            }
            catch(NumberFormatException ex) {
                return number.toString(); // .inf, .nan
            }
        }
        if(value instanceof Date date) {
            return date.toInstant().toString();
        }
        if(value == null || value instanceof String || value instanceof Boolean) {
            return value;
        }
        return String.valueOf(value);
    }
}
