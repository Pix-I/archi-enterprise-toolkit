package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds one self-contained HTML page from rendered views.
 * <p>
 * Each view shows its name and documentation above its SVG. With more than one
 * view, a folder tree on the left (the model's folders) switches between them.
 * Everything is inline: the page works offline and can be emailed or put on a share.
 */
final class HtmlPage {

    /** A view to put on the page: its folder path (model name first), name, documentation, SVG and elements. */
    record View(List<String> folders, String name, String documentation, String svg, List<Hotspot> hotspots) {
    }

    /** An element on a view: its box in SVG coordinates, and what to show when hovering it. */
    record Hotspot(int x, int y, int width, int height, String name, String type, String documentation, List<String[]> properties) {
    }

    private HtmlPage() {
    }

    static String build(String title, List<View> views) {
        boolean tree = views.size() > 1;
        StringBuilder html = new StringBuilder(64 * 1024);
        html.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"UTF-8\">\n")
            .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
            .append("<meta name=\"generator\" content=\"Archi Enterprise Toolkit\">\n")
            .append("<title>").append(escape(title)).append("</title>\n<style>\n").append(CSS).append("</style>\n</head>\n")
            .append("<body class=\"").append(tree ? "with-tree" : "single").append("\" data-title=\"").append(escape(title)).append("\">\n");

        if(tree) {
            html.append("<nav class=\"tree\" aria-label=\"Views\">\n<div class=\"tree-title\">").append(escape(title)).append("</div>\n");
            appendTree(html, Folder.of(views), views);
            html.append("</nav>\n");
        }

        html.append("<main>\n");
        for(int i = 0; i < views.size(); i++) {
            View view = views.get(i);
            String id = "view-" + (i + 1);
            html.append("<section class=\"view\" id=\"").append(id).append("\"").append(i == 0 ? "" : " hidden").append(">\n")
                .append("<header>\n");
            if(view.folders().size() > 1) {
                html.append("<div class=\"path\">").append(escape(String.join(" / ", view.folders().subList(1, view.folders().size())))).append("</div>\n");
            }
            html.append("<h1>").append(escape(view.name())).append("</h1>\n");
            String documentation = view.documentation() == null ? "" : view.documentation().strip();
            if(!documentation.isEmpty()) {
                html.append("<div class=\"documentation\">").append(escape(documentation)).append("</div>\n");
            }
            html.append("</header>\n")
                .append("<div class=\"toolbar\"><button type=\"button\" class=\"zoom\" aria-pressed=\"false\">Actual size</button></div>\n")
                .append("<div class=\"diagram fit\">\n").append(withHotspots(inlineSvg(view.svg(), id), view.hotspots())).append("\n</div>\n")
                .append("<script type=\"application/json\" class=\"elements\">").append(json(view.hotspots())).append("</script>\n")
                .append("</section>\n");
        }
        html.append("</main>\n<div id=\"tip\" class=\"tip\" role=\"tooltip\" hidden></div>\n<script>\n").append(SCRIPT).append("</script>\n</body>\n</html>\n");
        return html.toString();
    }

    /** Folders as a tree, keeping the order the views came in. */
    private record Folder(String name, Map<String, Folder> folders, List<Integer> views) {

        static Folder of(List<View> views) {
            // With one model, its name is already the page title: start the tree at its folders
            boolean oneModel = views.stream().map(view -> view.folders().isEmpty() ? "" : view.folders().get(0)).distinct().count() == 1;
            Folder root = new Folder("", new LinkedHashMap<>(), new ArrayList<>());
            for(int i = 0; i < views.size(); i++) {
                Folder folder = root;
                List<String> path = views.get(i).folders();
                for(String name : oneModel && !path.isEmpty() ? path.subList(1, path.size()) : path) {
                    folder = folder.folders().computeIfAbsent(name, n -> new Folder(n, new LinkedHashMap<>(), new ArrayList<>()));
                }
                folder.views().add(i);
            }
            return root;
        }
    }

    private static void appendTree(StringBuilder html, Folder folder, List<View> views) {
        html.append("<ul>\n");
        for(Folder child : folder.folders().values()) {
            html.append("<li><details open><summary>").append(escape(child.name())).append("</summary>\n");
            appendTree(html, child, views);
            html.append("</details></li>\n");
        }
        for(int index : folder.views()) {
            html.append("<li><a class=\"view-link\" href=\"#view-").append(index + 1).append("\">")
                .append(escape(views.get(index).name())).append("</a></li>\n");
        }
        html.append("</ul>\n");
    }

    private static final Pattern XML_PROLOG = Pattern.compile("(?s)\\A\\s*(<\\?xml.*?\\?>\\s*)?(<!DOCTYPE[^>]*>\\s*)?");
    private static final Pattern ID = Pattern.compile("\\bid=\"([^\"]+)\"");

    /**
     * Prepares an SVG document for inlining: drops the XML prolog, and prefixes
     * every id (and the references to it) with the view's id. Several SVGs on one
     * page would otherwise share ids such as "clipPath1" and clip each other.
     */
    static String inlineSvg(String svg, String prefix) {
        String body = XML_PROLOG.matcher(svg).replaceFirst("");
        Matcher ids = ID.matcher(body);
        List<String> names = new ArrayList<>();
        while(ids.find()) {
            names.add(ids.group(1));
        }
        if(names.isEmpty()) {
            return body;
        }
        String alternatives = String.join("|", names.stream().map(Pattern::quote).toList());
        body = Pattern.compile("\\bid=\"(" + alternatives + ")\"").matcher(body).replaceAll(m -> Matcher.quoteReplacement("id=\"" + prefix + "-" + m.group(1) + "\""));
        body = Pattern.compile("url\\(\\s*#(" + alternatives + ")\\s*\\)").matcher(body).replaceAll(m -> Matcher.quoteReplacement("url(#" + prefix + "-" + m.group(1) + ")"));
        body = Pattern.compile("href=\"#(" + alternatives + ")\"").matcher(body).replaceAll(m -> Matcher.quoteReplacement("href=\"#" + prefix + "-" + m.group(1) + "\""));
        return body;
    }

    /**
     * Adds an invisible box over each element, last in the SVG so it sits on top.
     * Hovering, focusing or tapping a box highlights the element and shows its details.
     */
    static String withHotspots(String svg, List<Hotspot> hotspots) {
        int end = svg.lastIndexOf("</svg>");
        if(end < 0 || hotspots == null || hotspots.isEmpty()) {
            return svg;
        }
        StringBuilder layer = new StringBuilder("<g class=\"hotspots\">\n");
        for(int i = 0; i < hotspots.size(); i++) {
            Hotspot h = hotspots.get(i);
            layer.append("<rect class=\"hotspot\" data-i=\"").append(i).append("\" tabindex=\"0\" role=\"button\" aria-label=\"")
                 .append(escape(h.name() + " (" + h.type() + ")")).append("\" x=\"").append(h.x()).append("\" y=\"").append(h.y())
                 .append("\" width=\"").append(h.width()).append("\" height=\"").append(h.height()).append("\" rx=\"4\"/>\n");
        }
        layer.append("</g>\n");
        return svg.substring(0, end) + layer + svg.substring(end);
    }

    /** The elements' details as JSON, safe to put inside a script element. */
    static String json(List<Hotspot> hotspots) {
        StringBuilder out = new StringBuilder("[");
        if(hotspots != null) {
            for(int i = 0; i < hotspots.size(); i++) {
                Hotspot h = hotspots.get(i);
                out.append(i == 0 ? "" : ",").append("{\"name\":").append(jsonString(h.name()))
                   .append(",\"type\":").append(jsonString(h.type()))
                   .append(",\"documentation\":").append(jsonString(h.documentation()))
                   .append(",\"properties\":[");
                for(int j = 0; j < h.properties().size(); j++) {
                    String[] p = h.properties().get(j);
                    out.append(j == 0 ? "" : ",").append("[").append(jsonString(p[0])).append(",").append(jsonString(p[1])).append("]");
                }
                out.append("]}");
            }
        }
        return out.append("]").toString();
    }

    private static String jsonString(String text) {
        if(text == null) {
            return "\"\"";
        }
        StringBuilder out = new StringBuilder("\"");
        for(char c : text.toCharArray()) {
            switch(c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                // < and > escaped so "</script>" in a property can't end the script element
                case '<' -> out.append("\\u003c");
                case '>' -> out.append("\\u003e");
                case '&' -> out.append("\\u0026");
                case '\u2028' -> out.append("\\u2028");
                case '\u2029' -> out.append("\\u2029");
                default -> {
                    if(c < 0x20) {
                        out.append(String.format("\\u%04x", (int)c));
                    }
                    else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for(char c : text.toCharArray()) {
            switch(c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    private static final String CSS = """
            :root {
              --bg: #f6f7f9; --panel: #ffffff; --text: #1d2330; --muted: #5d6676;
              --line: #e2e5ea; --accent: #1f6fd1; --accent-bg: #e8f0fc;
              font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
            }
            * { box-sizing: border-box; }
            html, body { margin: 0; height: 100%; }
            body { background: var(--bg); color: var(--text); display: flex; font-size: 14px; }
            .tree { width: 280px; flex: none; height: 100vh; position: sticky; top: 0; overflow: auto;
                    background: var(--panel); border-right: 1px solid var(--line); padding: 16px 10px; }
            .tree-title { font-weight: 600; font-size: 15px; padding: 0 8px 12px; border-bottom: 1px solid var(--line); margin-bottom: 8px; }
            .tree ul { list-style: none; margin: 0; padding-left: 14px; }
            .tree > ul { padding-left: 0; }
            .tree summary { cursor: pointer; padding: 4px 8px; border-radius: 6px; color: var(--muted); font-weight: 500; }
            .tree summary:hover { background: var(--bg); }
            .tree summary::marker { color: #9aa3b2; }
            .view-link { display: block; padding: 4px 8px; margin: 1px 0; border-radius: 6px; color: var(--text); text-decoration: none; }
            .view-link:hover { background: var(--bg); }
            .view-link[aria-current="page"] { background: var(--accent-bg); color: var(--accent); font-weight: 600; }
            main { flex: 1; min-width: 0; padding: 28px 32px 40px; }
            .view header { background: var(--panel); border: 1px solid var(--line); border-radius: 10px; padding: 18px 22px; margin-bottom: 16px; }
            .path { color: var(--muted); font-size: 12px; margin-bottom: 4px; }
            h1 { margin: 0; font-size: 22px; font-weight: 650; }
            .documentation { margin-top: 10px; color: var(--text); line-height: 1.55; white-space: pre-wrap; max-width: 90ch; }
            .toolbar { display: flex; justify-content: flex-end; margin-bottom: 8px; }
            .zoom { font: inherit; font-size: 12px; padding: 5px 12px; border: 1px solid var(--line); border-radius: 6px;
                    background: var(--panel); color: var(--text); cursor: pointer; }
            .zoom:hover { border-color: #c5cbd5; }
            .diagram { background: var(--panel); border: 1px solid var(--line); border-radius: 10px; padding: 16px; overflow: auto; }
            .diagram.fit svg { max-width: 100%; height: auto; display: block; margin: 0 auto; }
            .diagram:not(.fit) svg { max-width: none; display: block; }
            .hotspot { fill: transparent; stroke: transparent; stroke-width: 2.5; vector-effect: non-scaling-stroke;
                       pointer-events: all; cursor: pointer; outline: none; transition: fill .12s, stroke .12s; }
            .hotspot:hover, .hotspot:focus-visible, .hotspot.active { fill: rgba(31, 111, 209, .10); stroke: var(--accent); }
            .hotspot.pinned { fill: rgba(31, 111, 209, .16); stroke: var(--accent); stroke-width: 3; }
            .tip { position: fixed; z-index: 10; width: 320px; max-width: calc(100vw - 24px); max-height: 70vh; overflow: auto;
                   background: var(--panel); border: 1px solid var(--line); border-radius: 10px; padding: 12px 14px;
                   box-shadow: 0 10px 30px rgba(20, 30, 50, .16), 0 2px 6px rgba(20, 30, 50, .08); pointer-events: none; }
            .tip.pinned { pointer-events: auto; }
            .tip-name { font-weight: 650; font-size: 15px; word-break: break-word; }
            .tip-type { color: var(--muted); font-size: 12px; margin-top: 1px; }
            .tip-doc { margin-top: 8px; line-height: 1.45; white-space: pre-wrap; word-break: break-word; }
            .tip table { width: 100%; border-collapse: collapse; margin-top: 10px; font-size: 13px; }
            .tip th, .tip td { text-align: left; vertical-align: top; padding: 5px 0; border-top: 1px solid var(--line); word-break: break-word; }
            .tip th { color: var(--muted); font-weight: 500; width: 40%; padding-right: 10px; }
            .tip-empty { margin-top: 10px; color: var(--muted); font-size: 12px; }
            .tip-hint { margin-top: 10px; color: var(--muted); font-size: 11px; }
            @media (max-width: 760px) {
              body.with-tree { flex-direction: column; }
              .tree { width: auto; height: auto; max-height: 40vh; position: static; border-right: 0; border-bottom: 1px solid var(--line); }
              main { padding: 16px; }
            }
            @media print {
              .tree, .toolbar, .tip { display: none; }
              .view[hidden] { display: block; }
              .view { break-after: page; }
              main { padding: 0; }
            }
            """;

    private static final String SCRIPT = """
            (function () {
              var sections = Array.prototype.slice.call(document.querySelectorAll('section.view'));
              var links = Array.prototype.slice.call(document.querySelectorAll('.view-link'));
              function show() {
                var id = location.hash.slice(1);
                var current = document.getElementById(id) && id.indexOf('view-') === 0 ? id : sections[0].id;
                sections.forEach(function (s) { s.hidden = s.id !== current; });
                links.forEach(function (l) {
                  if (l.getAttribute('href') === '#' + current) { l.setAttribute('aria-current', 'page'); }
                  else { l.removeAttribute('aria-current'); }
                });
                var name = document.getElementById(current).querySelector('h1').textContent;
                document.title = sections.length > 1 ? name + ' \\u2013 ' + document.body.dataset.title : name;
              }
              document.querySelectorAll('.zoom').forEach(function (button) {
                button.addEventListener('click', function () {
                  var diagram = button.parentElement.nextElementSibling;
                  var fit = diagram.classList.toggle('fit');
                  button.textContent = fit ? 'Actual size' : 'Fit to width';
                  button.setAttribute('aria-pressed', String(!fit));
                });
              });
              // Element details: hover or focus shows them, click pins them, Escape or a click elsewhere unpins
              var tip = document.getElementById('tip');
              var pinned = null, current = null;
              function details(rect) {
                var data = JSON.parse(rect.closest('section').querySelector('script.elements').textContent);
                return data[Number(rect.getAttribute('data-i'))];
              }
              function render(el) {
                tip.textContent = '';
                function add(tag, cls, text) { var n = document.createElement(tag); if (cls) n.className = cls; if (text != null) n.textContent = text; tip.appendChild(n); return n; }
                add('div', 'tip-name', el.name || '(unnamed)');
                add('div', 'tip-type', el.type);
                if (el.documentation && el.documentation.trim()) add('div', 'tip-doc', el.documentation.trim());
                if (el.properties.length) {
                  var table = add('table');
                  el.properties.forEach(function (p) {
                    var tr = table.insertRow(); var th = document.createElement('th'); th.textContent = p[0]; tr.appendChild(th); tr.insertCell().textContent = p[1];
                  });
                } else {
                  add('div', 'tip-empty', 'No properties');
                }
                if (!pinned) add('div', 'tip-hint', 'Click to keep this open');
              }
              function place(x, y) {
                var w = tip.offsetWidth, h = tip.offsetHeight, gap = 14;
                var left = x + gap + w > innerWidth - 8 ? x - gap - w : x + gap;
                var top = Math.min(y + gap, innerHeight - h - 8);
                tip.style.left = Math.max(8, left) + 'px';
                tip.style.top = Math.max(8, top) + 'px';
              }
              function placeAt(rect) { var b = rect.getBoundingClientRect(); place(b.right - 10, b.top + 4); }
              function open(rect, x, y) {
                if (current && current !== rect) current.classList.remove('active');
                current = rect; rect.classList.add('active');
                render(details(rect)); tip.hidden = false;
                if (x == null) placeAt(rect); else place(x, y);
              }
              function close() {
                if (pinned) { pinned.classList.remove('pinned'); pinned = null; }
                if (current) current.classList.remove('active');
                current = null; tip.hidden = true; tip.classList.remove('pinned');
              }
              document.addEventListener('mouseover', function (e) {
                var rect = e.target.closest && e.target.closest('.hotspot');
                if (rect && !pinned) open(rect, e.clientX, e.clientY);
              });
              document.addEventListener('mousemove', function (e) {
                if (!pinned && current && e.target === current) place(e.clientX, e.clientY);
              });
              document.addEventListener('mouseout', function (e) {
                var rect = e.target.closest && e.target.closest('.hotspot');
                if (rect && !pinned && rect === current && !(e.relatedTarget && e.relatedTarget === rect)) close();
              });
              document.addEventListener('focusin', function (e) {
                if (e.target.classList && e.target.classList.contains('hotspot') && !pinned) open(e.target);
              });
              document.addEventListener('focusout', function (e) {
                if (e.target === current && !pinned) close();
              });
              document.addEventListener('click', function (e) {
                var rect = e.target.closest && e.target.closest('.hotspot');
                if (rect) {
                  if (pinned === rect) { close(); return; }
                  if (pinned) pinned.classList.remove('pinned');
                  pinned = null; open(rect, e.clientX, e.clientY);
                  pinned = rect; rect.classList.add('pinned'); tip.classList.add('pinned');
                  render(details(rect));
                } else if (pinned && !tip.contains(e.target)) {
                  close();
                }
              });
              document.addEventListener('keydown', function (e) {
                if (e.key === 'Escape') close();
                if ((e.key === 'Enter' || e.key === ' ') && e.target.classList && e.target.classList.contains('hotspot')) { e.preventDefault(); e.target.dispatchEvent(new MouseEvent('click', { bubbles: true })); }
              });
              window.addEventListener('hashchange', function () { close(); });
              window.addEventListener('hashchange', show);
              show();
            })();
            """;
}
