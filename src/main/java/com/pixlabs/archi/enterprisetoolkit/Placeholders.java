package com.pixlabs.archi.enterprisetoolkit;

import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Placeholders shared by generate rules ({name}), the patterns model ({source}, {target})
 * and the repository connector (%element.name%):
 * <ul>
 * <li>cleanName: the text between the name's first brackets, e.g. DEMO-a021 for
 * "(DEMO-a021) demo app"; the whole name when it has none;</li>
 * <li>a regex: any placeholder can end with :/regex/, e.g. {name:/^\(([A-Za-z]{4})/}: it gives
 * the regex's first group, or the whole match when it has no group; empty when it doesn't
 * match.</li>
 * </ul>
 */
public final class Placeholders {

    private static final Pattern BRACKETS = Pattern.compile("\\(([^()]*)\\)");

    private Placeholders() {
    }

    /** The text between the name's first brackets, stripped; the whole name (stripped) when there are none. */
    public static String cleanName(String name) {
        if(name == null) {
            return null;
        }
        Matcher matcher = BRACKETS.matcher(name);
        while(matcher.find()) {
            if(!matcher.group(1).isBlank()) {
                return matcher.group(1).strip();
            }
        }
        return name.strip();
    }

    /**
     * The regex applied to the value: its first group, or the whole match when it has no
     * group; "" when it doesn't match.
     *
     * @throws PatternSyntaxException when the regex is not valid
     */
    public static String regex(String value, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(value == null ? "" : value);
        if(!matcher.find()) {
            return "";
        }
        String found = matcher.groupCount() > 0 ? matcher.group(1) : matcher.group();
        return found == null ? "" : found;
    }

    /**
     * Fills each placeholder of the text written open key close (e.g. {name} or %element.name%),
     * the key optionally followed by :/regex/ before close. resolve gives the key's value, or
     * null for a key it doesn't know: that placeholder is kept as written and its key added to
     * unknown (when given). A placeholder whose regex is not valid is kept as written and
     * "key: invalid regex ..." is added to errors (when given).
     */
    public static String fill(String text, char open, char close, Function<String, String> resolve, List<String> unknown, List<String> errors) {
        return fill(text, open, close, resolve, Function.identity(), unknown, errors);
    }

    /** As the other fill, each value (after its regex) going through transform before it is written. */
    public static String fill(String text, char open, char close, Function<String, String> resolve, Function<String, String> transform,
            List<String> unknown, List<String> errors) {
        if(text == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        int i = 0;
        while(i < text.length()) {
            char c = text.charAt(i);
            if(c != open) {
                out.append(c);
                i++;
                continue;
            }
            // the key: up to close, or to ":/" (a regex, up to "/" + close)
            int j = i + 1;
            while(j < text.length() && text.charAt(j) != close && text.charAt(j) != open
                    && !(text.charAt(j) == ':' && j + 1 < text.length() && text.charAt(j + 1) == '/')) {
                j++;
            }
            String regex = null;
            int end;
            if(j < text.length() && text.charAt(j) == close) {
                end = j;
            }
            else if(j < text.length() && text.charAt(j) == ':') {
                int stop = text.indexOf("/" + close, j + 2);
                if(stop < 0) {
                    out.append(c);
                    i++;
                    continue;
                }
                regex = text.substring(j + 2, stop);
                end = stop + 1;
            }
            else {
                out.append(c);
                i++;
                continue;
            }
            String key = text.substring(i + 1, j).strip();
            String written = text.substring(i, end + 1);
            if(key.isEmpty()) {
                out.append(c);
                i++;
                continue;
            }
            String value = resolve.apply(key);
            if(value == null) {
                if(unknown != null) {
                    unknown.add(key);
                }
                out.append(written);
            }
            else if(regex != null) {
                try {
                    out.append(transform.apply(regex(value, regex)));
                }
                catch(PatternSyntaxException ex) {
                    if(errors != null) {
                        errors.add(key + ": invalid regex /" + regex + "/ (" + ex.getDescription() + ")");
                    }
                    out.append(written);
                }
            }
            else {
                out.append(transform.apply(value));
            }
            i = end + 1;
        }
        return out.toString();
    }
}
