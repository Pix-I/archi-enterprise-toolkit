package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.archimatetool.model.IArchimateElement;
import com.pixlabs.archi.enterprisetoolkit.model.FindMyApplication.Application;
import com.pixlabs.archi.enterprisetoolkit.model.FindMyApplication.Found;
import com.pixlabs.archi.enterprisetoolkit.model.PatternMatcher.TermScore;

/**
 * An application of the referential as a page, for the right of the Application referential
 * window: its names and id, its category, status and whether it is in the model as chips, its
 * descriptions, its other columns, and why it was found (with bars). In the look of
 * {@link PatternOverview}. inModel: the name of its application component, or "".
 */
record ApplicationCard(Application application, double score, List<TermScore> terms, String named, String inModel) {

    /** How far an application is in its life, from the words of its status: the chip's colour. */
    enum Tone {
        LIVE, CHANGING, RETIRED, NEUTRAL
    }

    private static final Pattern RETIRED = Pattern.compile("\\b(retired|decommissioned|inactive|obsolete|archived|stopped|closed|end of life)\\b");
    private static final Pattern CHANGING = Pattern.compile(
            "\\b(planned|planning|decommissioning|deprecated|sunset|phas(e|ed|ing)[ -]?out|retiring|pilot|project|(in|under) (development|construction|test|build))\\b");
    private static final Pattern NEGATED = Pattern.compile("\\b(not|non|no|never|out of|pre)\\b");
    private static final Pattern LIVE = Pattern.compile("\\b(live|active|production|operational|in use|in service|running)\\b");
    private static final Pattern URL = Pattern.compile("(?i)https?://[^\\s<>\"']*[^\\s<>\"'.,;:!?)\\]]");

    static ApplicationCard of(Found found, IArchimateElement element) {
        return new ApplicationCard(found.application(), found.score(), found.terms(), found.named(),
                element == null || element.getName() == null ? "" : element.getName());
    }

    static Tone tone(String status) {
        String text = status.toLowerCase(Locale.ROOT);
        return NEGATED.matcher(text).find() ? Tone.NEUTRAL
                : RETIRED.matcher(text).find() ? Tone.RETIRED
                : CHANGING.matcher(text).find() ? Tone.CHANGING
                : LIVE.matcher(text).find() ? Tone.LIVE : Tone.NEUTRAL;
    }

    /** The page. dark: on a dark background. */
    String html(boolean dark) {
        String muted = dark ? "#a8a8a8" : "#59636e";
        String line = dark ? "#4a4a4a" : "#d8dee4";
        StringBuilder html = new StringBuilder("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>")
                .append("body{font-family:-apple-system,\"Segoe UI\",Helvetica,Arial,sans-serif;font-size:13px;line-height:1.5;margin:0;word-wrap:break-word;")
                .append(dark ? "color:#e6e6e6;background:#2b2b2b}" : "color:#24292f;background:#fff}")
                .append(".top{padding:16px 18px 11px;border-bottom:1px solid ").append(line).append(";border-top:4px solid ").append(dark ? "#8f87ea" : "#534ab7")
                .append(dark ? ";background:#322f4d}" : ";background:#f6f5ff}")
                .append(".n{font-size:20px;font-weight:600;line-height:1.25}.id{font-size:12px;margin:3px 0 10px}.id,.l,.m{color:").append(muted).append("}")
                .append(".s{display:inline-block;font-size:12px;font-weight:600;line-height:1.5;padding:1px 8px;border-radius:6px;margin-left:8px;vertical-align:3px;")
                .append(dark ? "background:#afa9ec;color:#26215c}" : "background:#534ab7;color:#fff}")
                .append(".c{display:inline-block;padding:2px 10px;border-radius:12px;border:1px solid transparent;font-size:12px;margin:0 6px 5px 0}")
                .append(".dot:before{content:\"\";display:inline-block;width:7px;height:7px;border-radius:50%;background:currentColor;margin-right:6px;vertical-align:1px}")
                .append(dark ? ".TYPE{background:#3c3489;color:#e3e1fd}.LIVE{background:#085041;color:#c9f2e4}.CHANGING{background:#633806;color:#fde3b8}.RETIRED,.NEUTRAL{background:#474747;color:#dedede}"
                        : ".TYPE{background:#e6e4fc;color:#3c3489}.LIVE{background:#d8f2e8;color:#085041}.CHANGING{background:#faeeda;color:#633806}.RETIRED,.NEUTRAL{background:#e8eaed;color:#444c56}")
                .append(".NONE{border:1px dashed ").append(dark ? "#8a8a8a;color:#b8b8b8}" : "#9a9a9a;color:#59636e}")
                .append(".in{padding:14px 18px}.lead{font-size:15px;margin-bottom:8px}.x{white-space:pre-line}")
                .append("h2{font-size:12px;font-weight:600;margin:18px 0 6px;padding-top:12px;border-top:1px solid ").append(line).append("}")
                .append(".f{display:flex;align-items:baseline;padding:3px 0}.f .l{flex:0 0 120px;padding-right:10px;box-sizing:border-box}.f .v{flex:1;min-width:0}")
                .append(".w{display:flex;justify-content:space-between;margin-top:7px}.w span:last-child{padding-left:10px}")
                .append(".bar{height:5px;border-radius:3px;overflow:hidden;background:").append(dark ? "#474747" : "#e8eaed").append("}.bar div{height:100%;border-radius:3px;background:")
                .append(dark ? "#5dcaa5" : "#1d9e75").append("}.big .bar{height:9px;border-radius:5px}.big .bar div{border-radius:5px;background:").append(dark ? "#8f87ea" : "#534ab7").append("}.big .w{font-weight:600;margin:0 0 3px}")
                .append("a{color:").append(dark ? "#b3adf5" : "#534ab7").append("}</style></head><body><div class=\"top\"><div class=\"n\">")
                .append(Markdown.escape(application.name()));
        if(!application.shortName().isBlank()) {
            html.append("<span class=\"s\">").append(Markdown.escape(application.shortName())).append("</span>");
        }
        html.append("</div><div class=\"id\">").append(Markdown.escape(application.id())).append("</div>");
        if(!application.category().isBlank()) {
            chip(html, "TYPE", application.category(), "Category");
        }
        if(!application.status().isBlank()) {
            chip(html, tone(application.status()) + " dot", application.status(), "Status");
        }
        chip(html, inModel.isEmpty() ? "NONE" : "LIVE", inModel.isEmpty() ? "Not in the model" : "In the model",
                inModel.isEmpty() ? "" : "Application component: " + inModel);
        html.append("</div><div class=\"in\">");
        if(!application.shortDescription().isBlank()) {
            html.append("<div class=\"lead x\">").append(linked(application.shortDescription())).append("</div>");
        }
        if(!application.fullDescription().isBlank()) {
            html.append("<div class=\"x\">").append(linked(application.fullDescription())).append("</div>");
        }
        if(application.shortDescription().isBlank() && application.fullDescription().isBlank()) {
            html.append("<div class=\"m\">No description.</div>");
        }
        Map<String, String> details = details();
        if(!details.isEmpty()) {
            html.append("<h2>Details</h2>");
            details.forEach((label, value) -> html.append("<div class=\"f\"><div class=\"l\">").append(Markdown.escape(label))
                    .append("</div><div class=\"v x\">").append(linked(value)).append("</div></div>"));
        }
        if(!named.isEmpty() || !terms.isEmpty()) {
            html.append("<h2>Why it matches</h2>");
            if(!named.isEmpty()) {
                html.append("<div style=\"margin-bottom:8px\">Found by its ").append(named).append(".</div>");
            }
            if(!terms.isEmpty()) {
                html.append("<div class=\"big\">");
                bar(html, "Score by meaning", score, score);
                html.append("</div>");
                // each term's share of the score
                terms.forEach(t -> bar(html, t.explain(), t.contribution(), score == 0 ? 0 : t.contribution() / score));
            }
        }
        return html.append("</div></body></html>").toString();
    }

    private static void chip(StringBuilder html, String look, String text, String tip) {
        html.append("<span class=\"c ").append(look).append("\" title=\"").append(Markdown.escape(tip)).append("\">").append(Markdown.escape(text)).append("</span>");
    }

    private static void bar(StringBuilder html, String label, double value, double share) {
        html.append("<div class=\"w\"><span>").append(Markdown.escape(label)).append("</span><span>").append(String.format(Locale.ROOT, "%.2f", value))
                .append("</span></div><div class=\"bar\"><div style=\"width:").append(Math.round(100 * Math.max(0, Math.min(1, share)))).append("%\"></div></div>");
    }

    /** The Backstage reference and the other columns that have a value. */
    private Map<String, String> details() {
        Map<String, String> details = new java.util.LinkedHashMap<>();
        if(application.backstage() != null && !application.backstage().isBlank()) {
            details.put("Backstage", application.backstage());
        }
        application.fields().forEach((name, value) -> {
            if(!value.isBlank()) {
                details.put(PatternOverview.label(name), value);
            }
        });
        return details;
    }

    /** The text, its web addresses as links. */
    private static String linked(String text) {
        StringBuilder html = new StringBuilder();
        Matcher url = URL.matcher(text);
        int end = 0;
        while(url.find()) {
            String address = Markdown.escape(url.group());
            html.append(Markdown.escape(text.substring(end, url.start()))).append("<a href=\"").append(address).append("\">").append(address).append("</a>");
            end = url.end();
        }
        return html.append(Markdown.escape(text.substring(end))).toString();
    }

    /** As text, on a computer without an embedded browser. */
    String text() {
        StringBuilder text = new StringBuilder(application.name());
        text.append(application.shortName().isBlank() ? "" : " (" + application.shortName() + ")").append('\n');
        line(text, "Id", application.id());
        line(text, "Category", application.category());
        line(text, "Status", application.status());
        text.append('\n').append(inModel.isEmpty() ? "Not in the model." : "In the model: " + inModel + " (application component)").append('\n');
        for(String description : List.of(application.shortDescription(), application.fullDescription())) {
            text.append(description.isBlank() ? "" : "\n\n" + description);
        }
        text.append('\n');
        details().forEach((label, value) -> line(text, label, value));
        if(!named.isEmpty()) {
            text.append("\n\nFound by its ").append(named).append(".");
        }
        if(!terms.isEmpty()) {
            text.append(String.format(Locale.ROOT, "\n\nScore by meaning %.2f, from:", score));
            terms.forEach(t -> text.append(String.format(Locale.ROOT, "\n  %s  %.2f", t.explain(), t.contribution())));
        }
        return text.toString();
    }

    private static void line(StringBuilder text, String label, String value) {
        if(value != null && !value.isBlank()) {
            text.append('\n').append(label).append(": ").append(value);
        }
    }
}
