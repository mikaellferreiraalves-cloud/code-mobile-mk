package com.mk.codemobile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Previa web (1.4.1): console de erros estilo Eruda injetado so na
 * previa local e renderizador Mermaid leve/offline (subconjunto:
 * flowchart/graph e sequenceDiagram, sem CDN nem internet).
 * Classe pura pra rodar nos testes da VM.
 */
public final class PreviewTools {

    private PreviewTools() { }

    // ------------------------------------------------------------ console

    /**
     * JS injetado no comeco da pagina da previa LOCAL (nunca em site
     * externo). Captura console.*, erro de JS e promessa rejeitada e
     * manda pro app pela ponte AndroidConsole.
     */
    public static String consoleInjectionJs() {
        return "(function(){if(window.__cmkConsole)return;"
                + "window.__cmkConsole=true;"
                + "function send(t,m){try{if(window.AndroidConsole)"
                + "AndroidConsole.onConsole(t,String(m));}catch(e){}}"
                + "function fmt(a){var p=[];for(var i=0;i<a.length;i++){"
                + "var v=a[i];try{p.push(typeof v==='object'"
                + "?JSON.stringify(v):String(v));}catch(e){p.push(String(v));}}"
                + "return p.join(' ');}"
                + "['log','info','warn','error','debug'].forEach(function(k){"
                + "var orig=console[k];console[k]=function(){"
                + "send(k,fmt(arguments));"
                + "if(orig)orig.apply(console,arguments);};});"
                + "window.addEventListener('error',function(e){"
                + "send('error',(e.message||'Erro de JavaScript')"
                + "+(e.filename?' ('+e.filename+':'+e.lineno+')':''));});"
                + "window.addEventListener('unhandledrejection',function(e){"
                + "send('error','Promessa rejeitada: '"
                + "+(e.reason&&e.reason.message?e.reason.message:e.reason));});"
                + "send('info','Console da prévia ligado.');})();";
    }

    /** Injeta o script do console logo apos <head> (ou no comeco). */
    public static String injectConsole(String html) {
        if (html == null) html = "";
        String script = "<script>" + consoleInjectionJs() + "</script>";
        Matcher m = Pattern.compile("(?i)<head[^>]*>").matcher(html);
        if (m.find()) {
            return html.substring(0, m.end()) + script
                    + html.substring(m.end());
        }
        Matcher h = Pattern.compile("(?i)<html[^>]*>").matcher(html);
        if (h.find()) {
            return html.substring(0, h.end()) + script
                    + html.substring(h.end());
        }
        return script + html;
    }

    public static String consoleLabel(String type) {
        if (type == null) return "LOG";
        switch (type.toLowerCase()) {
            case "error": return "ERRO";
            case "warn": return "AVISO";
            case "info": return "INFO";
            case "debug": return "DEBUG";
            default: return "LOG";
        }
    }

    /** Uma linha do console: hora, tipo e mensagem limpa/truncada. */
    public static String formatConsoleEntry(String type, String message,
                                            String time) {
        String msg = message == null ? "" : message.trim();
        if (msg.length() > 500) msg = msg.substring(0, 500) + "...";
        if (msg.isEmpty()) msg = "(vazio)";
        return time + " [" + consoleLabel(type) + "] " + msg;
    }

    public static boolean isErrorType(String type) {
        return type != null && "error".equalsIgnoreCase(type);
    }

    // ------------------------------------------------------------ mermaid

    public static boolean isMermaidFile(String name) {
        if (name == null) return false;
        String n = name.toLowerCase();
        return n.endsWith(".mmd") || n.endsWith(".mermaid");
    }

    /** Blocos ```mermaid de um texto (chat/markdown). */
    public static List<String> extractMermaidBlocks(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = Pattern.compile(
                "(?s)```\\s*mermaid\\s*\\n(.*?)```").matcher(text);
        while (m.find()) {
            String block = m.group(1).trim();
            if (!block.isEmpty()) out.add(block);
        }
        return out;
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;")
                .replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static final class Node {
        String id;
        String label;
        String shape = "box"; // box | round | diamond
        int layer = -1;
        int order = 0;
        double x;
        double y;
    }

    private static final class Edge {
        String from;
        String to;
        String label = "";
        boolean dashed = false;
    }

    /**
     * Renderiza o subconjunto suportado como HTML+SVG offline.
     * Erro de sintaxe vira pagina de erro clara (nunca tela branca).
     */
    public static String renderMermaidHtml(String source) {
        String src = source == null ? "" : source.trim();
        try {
            if (src.isEmpty()) {
                return errorHtml("Diagrama vazio.",
                        "Escreve um diagrama Mermaid, por exemplo "
                                + "flowchart TD com A --> B.", src);
            }
            String first = "";
            for (String line : src.split("\n")) {
                String t = line.trim();
                if (!t.isEmpty() && !t.startsWith("%%")) {
                    first = t;
                    break;
                }
            }
            String low = first.toLowerCase();
            if (low.startsWith("sequencediagram")) {
                return renderSequence(src);
            }
            if (low.startsWith("flowchart") || low.startsWith("graph")) {
                return renderFlowchart(src, first);
            }
            return errorHtml("Tipo de diagrama não suportado aqui.",
                    "A prévia leve do Code Mobile MK desenha flowchart/"
                            + "graph e sequenceDiagram. Este começa com \""
                            + first + "\".", src);
        } catch (Exception e) {
            return errorHtml("Não consegui desenhar esse diagrama.",
                    "Confere a sintaxe Mermaid. Detalhe: "
                            + e.getMessage(), src);
        }
    }

    private static String page(String title, String body, String note) {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,"
                + "initial-scale=1\"><title>" + esc(title) + "</title>"
                + "<style>body{background:#1E1E1E;color:#D4D4D4;"
                + "font-family:sans-serif;margin:12px}"
                + "h1{font-size:16px;color:#fff;margin:4px 0 10px}"
                + ".note{color:#9D9D9D;font-size:12px;margin-top:10px}"
                + "pre{background:#111;padding:10px;overflow:auto;"
                + "font-size:12px;border-radius:8px}"
                + ".wrap{overflow:auto}svg{background:#252526;"
                + "border-radius:10px}</style></head><body>"
                + "<h1>" + esc(title) + "</h1><div class=\"wrap\">"
                + body + "</div>"
                + (note == null || note.isEmpty() ? ""
                        : "<div class=\"note\">" + esc(note) + "</div>")
                + "</body></html>";
    }

    private static String errorHtml(String title, String detail,
                                    String source) {
        return page(title,
                "<p>" + esc(detail) + "</p><pre>" + esc(source) + "</pre>",
                "Prévia Mermaid leve e offline do Code Mobile MK.");
    }

    // ---- flowchart/graph ----

    private static final Pattern NODE_DEF = Pattern.compile(
            "^([A-Za-z0-9_]+)\\s*(\\[([^\\]]*)\\]|\\(([^)]*)\\)|\\{([^}]*)\\})?$");

    private static Node nodeFor(Map<String, Node> nodes, String token) {
        String t = token.trim();
        Matcher m = NODE_DEF.matcher(t);
        String id;
        String label = null;
        String shape = "box";
        if (m.matches()) {
            id = m.group(1);
            if (m.group(3) != null) { label = m.group(3); shape = "box"; }
            else if (m.group(4) != null) { label = m.group(4); shape = "round"; }
            else if (m.group(5) != null) { label = m.group(5); shape = "diamond"; }
        } else {
            id = t.replaceAll("[^A-Za-z0-9_]", "_");
            label = t;
        }
        Node n = nodes.get(id);
        if (n == null) {
            n = new Node();
            n.id = id;
            n.label = label == null || label.trim().isEmpty()
                    ? id : cleanLabel(label);
            n.shape = shape;
            n.order = nodes.size();
            nodes.put(id, n);
        } else if (label != null && !label.trim().isEmpty()) {
            n.label = cleanLabel(label);
            n.shape = shape;
        }
        return n;
    }

    private static String cleanLabel(String label) {
        String s = label.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1);
        }
        return s.replace("<br/>", " ").replace("<br>", " ");
    }

    private static String renderFlowchart(String src, String first) {
        boolean lr = first.toUpperCase().contains("LR")
                || first.toUpperCase().contains("RL");
        Map<String, Node> nodes = new LinkedHashMap<>();
        List<Edge> edges = new ArrayList<>();
        String[] lines = src.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("%%")) continue;
            if (i == 0 || line.toLowerCase().startsWith("flowchart")
                    || line.toLowerCase().startsWith("graph")) continue;
            if (line.toLowerCase().startsWith("subgraph")
                    || line.equalsIgnoreCase("end")
                    || line.toLowerCase().startsWith("style ")
                    || line.toLowerCase().startsWith("classdef")
                    || line.toLowerCase().startsWith("class ")
                    || line.toLowerCase().startsWith("click ")) {
                continue; // enfeite: nao quebra o desenho
            }
            parseFlowLine(line, nodes, edges);
            if (nodes.size() > 60 || edges.size() > 120) {
                return errorHtml("Diagrama grande demais pra prévia leve.",
                        "Limite: 60 caixas e 120 setas.", src);
            }
        }
        if (nodes.isEmpty()) {
            return errorHtml("Nenhuma caixa encontrada.",
                    "Exemplo: flowchart TD, depois A[Início] --> B[Fim].",
                    src);
        }
        layout(nodes, edges);
        return page("Diagrama", flowchartSvg(nodes, edges, lr),
                "Prévia Mermaid leve e offline (flowchart/graph). "
                        + "Subgraph e estilos são ignorados no desenho.");
    }

    private static void parseFlowLine(String line, Map<String, Node> nodes,
                                      List<Edge> edges) {
        // Separa por setas mantendo o rotulo |texto| da seta.
        String work = line;
        List<String> tokens = new ArrayList<>();
        List<String[]> arrows = new ArrayList<>(); // rotulo, tracejada
        Pattern arrow = Pattern.compile(
                "\\s*(-\\.+->|-->|---|==>|--x|--o)\\s*(\\|([^|]*)\\|)?\\s*");
        Matcher m = arrow.matcher(work);
        int last = 0;
        while (m.find()) {
            tokens.add(work.substring(last, m.start()));
            arrows.add(new String[]{
                    m.group(3) == null ? "" : cleanLabel(m.group(3)),
                    m.group(1).contains(".") ? "1" : "0"});
            last = m.end();
        }
        tokens.add(work.substring(last));
        Node prev = null;
        for (int i = 0; i < tokens.size(); i++) {
            String tok = tokens.get(i).trim();
            if (tok.isEmpty()) continue;
            // "A & B --> C": varias origens simples.
            String[] parts = tok.split("&");
            Node firstNode = null;
            for (String part : parts) {
                Node n = nodeFor(nodes, part);
                if (firstNode == null) firstNode = n;
                if (prev != null && i > 0) {
                    Edge e = new Edge();
                    e.from = prev.id;
                    e.to = n.id;
                    String[] a = arrows.get(Math.min(i - 1,
                            arrows.size() - 1));
                    e.label = a[0];
                    e.dashed = "1".equals(a[1]);
                    edges.add(e);
                }
            }
            prev = firstNode;
        }
    }

    /** Camadas por BFS a partir das origens (sem seta chegando). */
    private static void layout(Map<String, Node> nodes, List<Edge> edges) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        Map<String, Integer> indeg = new LinkedHashMap<>();
        for (Node n : nodes.values()) {
            out.put(n.id, new ArrayList<>());
            indeg.put(n.id, 0);
        }
        for (Edge e : edges) {
            if (out.containsKey(e.from) && indeg.containsKey(e.to)) {
                out.get(e.from).add(e.to);
                indeg.put(e.to, indeg.get(e.to) + 1);
            }
        }
        List<Node> queue = new ArrayList<>();
        for (Node n : nodes.values()) {
            if (indeg.get(n.id) == 0) {
                n.layer = 0;
                queue.add(n);
            }
        }
        if (queue.isEmpty() && !nodes.isEmpty()) {
            Node first = nodes.values().iterator().next();
            first.layer = 0;
            queue.add(first);
        }
        for (int i = 0; i < queue.size(); i++) {
            Node n = queue.get(i);
            for (String toId : out.get(n.id)) {
                Node to = nodes.get(toId);
                if (to.layer < n.layer + 1) {
                    to.layer = n.layer + 1;
                    queue.add(to);
                }
            }
        }
        int maxLayer = 0;
        for (Node n : nodes.values()) {
            if (n.layer < 0) n.layer = maxLayer + 1;
            maxLayer = Math.max(maxLayer, n.layer);
        }
        Map<Integer, List<Node>> byLayer = new LinkedHashMap<>();
        for (Node n : nodes.values()) {
            byLayer.computeIfAbsent(n.layer, k -> new ArrayList<>()).add(n);
        }
        for (List<Node> layerNodes : byLayer.values()) {
            for (int i = 0; i < layerNodes.size(); i++) {
                layerNodes.get(i).x = i;
                layerNodes.get(i).y = layerNodes.get(i).layer;
            }
        }
    }

    private static String flowchartSvg(Map<String, Node> nodes,
                                       List<Edge> edges, boolean lr) {
        double boxW = 150;
        double boxH = 52;
        double gapX = 36;
        double gapY = 44;
        int maxPerLayer = 1;
        int maxLayer = 0;
        Map<Integer, Integer> counts = new LinkedHashMap<>();
        for (Node n : nodes.values()) {
            counts.merge(n.layer, 1, Integer::sum);
            maxLayer = Math.max(maxLayer, n.layer);
        }
        for (int c : counts.values()) maxPerLayer = Math.max(maxPerLayer, c);
        double width = lr
                ? (maxLayer + 1) * (boxW + gapY) + 24
                : maxPerLayer * (boxW + gapX) + 24;
        double height = lr
                ? maxPerLayer * (boxH + gapX) + 24
                : (maxLayer + 1) * (boxH + gapY) + 24;
        for (Node n : nodes.values()) {
            double along = n.y;
            double across = n.x;
            double cx;
            double cy;
            if (lr) {
                cx = 12 + along * (boxW + gapY) + boxW / 2;
                cy = 12 + across * (boxH + gapX) + boxH / 2;
            } else {
                cx = 12 + across * (boxW + gapX) + boxW / 2;
                cy = 12 + along * (boxH + gapY) + boxH / 2;
            }
            n.x = cx;
            n.y = cy;
        }
        StringBuilder svg = new StringBuilder();
        svg.append("<svg width=\"").append((int) width)
                .append("\" height=\"").append((int) height)
                .append("\" viewBox=\"0 0 ").append((int) width)
                .append(' ').append((int) height)
                .append("\" xmlns=\"http://www.w3.org/2000/svg\">");
        svg.append("<defs><marker id=\"seta\" markerWidth=\"8\" "
                + "markerHeight=\"8\" refX=\"7\" refY=\"3\" orient=\"auto\">"
                + "<path d=\"M0,0 L7,3 L0,6 z\" fill=\"#9D9D9D\"/>"
                + "</marker></defs>");
        for (Edge e : edges) {
            Node a = nodes.get(e.from);
            Node b = nodes.get(e.to);
            if (a == null || b == null) continue;
            double x1 = a.x;
            double y1 = a.y;
            double x2 = b.x;
            double y2 = b.y;
            if (lr) {
                x1 += boxW / 2;
                x2 -= boxW / 2 + 4;
            } else {
                y1 += boxH / 2;
                y2 -= boxH / 2 + 4;
            }
            svg.append("<line x1=\"").append(x1).append("\" y1=\"")
                    .append(y1).append("\" x2=\"").append(x2)
                    .append("\" y2=\"").append(y2)
                    .append("\" stroke=\"#9D9D9D\" stroke-width=\"1.6\"")
                    .append(e.dashed ? " stroke-dasharray=\"5,4\"" : "")
                    .append(" marker-end=\"url(#seta)\"/>");
            if (!e.label.isEmpty()) {
                svg.append("<text x=\"").append((x1 + x2) / 2)
                        .append("\" y=\"").append((y1 + y2) / 2 - 4)
                        .append("\" fill=\"#D4D4D4\" font-size=\"11\" "
                                + "text-anchor=\"middle\">")
                        .append(esc(e.label)).append("</text>");
            }
        }
        for (Node n : nodes.values()) {
            double x = n.x - boxW / 2;
            double y = n.y - boxH / 2;
            if ("diamond".equals(n.shape)) {
                svg.append("<polygon points=\"")
                        .append(n.x).append(',').append(y).append(' ')
                        .append(x + boxW).append(',').append(n.y).append(' ')
                        .append(n.x).append(',').append(y + boxH).append(' ')
                        .append(x).append(',').append(n.y)
                        .append("\" fill=\"#0E639C\" stroke=\"#007ACC\"/>");
            } else {
                svg.append("<rect x=\"").append(x).append("\" y=\"")
                        .append(y).append("\" width=\"").append(boxW)
                        .append("\" height=\"").append(boxH)
                        .append("\" rx=\"").append(
                                "round".equals(n.shape) ? 26 : 8)
                        .append("\" fill=\"#0E639C\" stroke=\"#007ACC\"/>");
            }
            svg.append("<text x=\"").append(n.x).append("\" y=\"")
                    .append(n.y + 4)
                    .append("\" fill=\"#FFFFFF\" font-size=\"13\" "
                            + "text-anchor=\"middle\">")
                    .append(esc(shorten(n.label, 22))).append("</text>");
        }
        svg.append("</svg>");
        return svg.toString();
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "...";
    }

    // ---- sequenceDiagram ----

    private static String renderSequence(String src) {
        Map<String, String> participants = new LinkedHashMap<>();
        List<String[]> messages = new ArrayList<>(); // de, para, texto, tracejada
        Pattern msg = Pattern.compile(
                "^([A-Za-z0-9_]+)\\s*(-->>|->>|-->|->)\\s*"
                        + "([A-Za-z0-9_]+)\\s*:\\s*(.*)$");
        for (String raw : src.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("%%")) continue;
            String low = line.toLowerCase();
            if (low.startsWith("sequencediagram")) continue;
            if (low.startsWith("participant ") || low.startsWith("actor ")) {
                String rest = line.substring(line.indexOf(' ') + 1).trim();
                String[] as = rest.split("\\s+as\\s+", 2);
                participants.put(as[0].trim(),
                        as.length > 1 ? cleanLabel(as[1]) : as[0].trim());
                continue;
            }
            Matcher m = msg.matcher(line);
            if (m.matches()) {
                participants.putIfAbsent(m.group(1), m.group(1));
                participants.putIfAbsent(m.group(3), m.group(3));
                messages.add(new String[]{m.group(1), m.group(3),
                        m.group(4).trim(),
                        m.group(2).startsWith("--") ? "1" : "0"});
            }
            if (participants.size() > 12 || messages.size() > 80) {
                return errorHtml("Diagrama grande demais pra prévia leve.",
                        "Limite: 12 participantes e 80 mensagens.", src);
            }
        }
        if (participants.isEmpty()) {
            return errorHtml("Nenhum participante encontrado.",
                    "Exemplo: sequenceDiagram, depois A->>B: oi.", src);
        }
        List<String> ids = new ArrayList<>(participants.keySet());
        double colW = 150;
        double width = Math.max(320, ids.size() * colW + 24);
        double height = 84 + Math.max(1, messages.size()) * 38 + 24;
        StringBuilder svg = new StringBuilder();
        svg.append("<svg width=\"").append((int) width)
                .append("\" height=\"").append((int) height)
                .append("\" viewBox=\"0 0 ").append((int) width)
                .append(' ').append((int) height)
                .append("\" xmlns=\"http://www.w3.org/2000/svg\">");
        svg.append("<defs><marker id=\"seta\" markerWidth=\"8\" "
                + "markerHeight=\"8\" refX=\"7\" refY=\"3\" orient=\"auto\">"
                + "<path d=\"M0,0 L7,3 L0,6 z\" fill=\"#9D9D9D\"/>"
                + "</marker></defs>");
        Map<String, Double> xs = new LinkedHashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            double cx = 12 + i * colW + colW / 2;
            xs.put(ids.get(i), cx);
            svg.append("<rect x=\"").append(cx - 62).append("\" y=\"10\" "
                    + "width=\"124\" height=\"40\" rx=\"8\" fill=\"#0E639C\" "
                    + "stroke=\"#007ACC\"/>");
            svg.append("<text x=\"").append(cx).append("\" y=\"35\" "
                    + "fill=\"#FFFFFF\" font-size=\"13\" "
                    + "text-anchor=\"middle\">")
                    .append(esc(shorten(participants.get(ids.get(i)), 18)))
                    .append("</text>");
            svg.append("<line x1=\"").append(cx).append("\" y1=\"50\" x2=\"")
                    .append(cx).append("\" y2=\"").append(height - 12)
                    .append("\" stroke=\"#3E3E42\" stroke-width=\"1.4\"/>");
        }
        for (int i = 0; i < messages.size(); i++) {
            String[] mm = messages.get(i);
            double x1 = xs.get(mm[0]);
            double x2 = xs.get(mm[1]);
            double y = 84 + i * 38;
            if (mm[0].equals(mm[1])) {
                svg.append("<path d=\"M").append(x1).append(',').append(y)
                        .append(" h44 v18 h-40\" fill=\"none\" "
                                + "stroke=\"#9D9D9D\" stroke-width=\"1.6\" "
                                + "marker-end=\"url(#seta)\"/>");
                svg.append("<text x=\"").append(x1 + 50).append("\" y=\"")
                        .append(y + 4).append("\" fill=\"#D4D4D4\" "
                                + "font-size=\"12\">")
                        .append(esc(shorten(mm[2], 34))).append("</text>");
            } else {
                double dir = x2 > x1 ? 1 : -1;
                svg.append("<line x1=\"").append(x1).append("\" y1=\"")
                        .append(y).append("\" x2=\"").append(x2 - dir * 4)
                        .append("\" y2=\"").append(y)
                        .append("\" stroke=\"#9D9D9D\" stroke-width=\"1.6\"")
                        .append("1".equals(mm[3])
                                ? " stroke-dasharray=\"5,4\"" : "")
                        .append(" marker-end=\"url(#seta)\"/>");
                svg.append("<text x=\"").append((x1 + x2) / 2)
                        .append("\" y=\"").append(y - 6)
                        .append("\" fill=\"#D4D4D4\" font-size=\"12\" "
                                + "text-anchor=\"middle\">")
                        .append(esc(shorten(mm[2], 34))).append("</text>");
            }
        }
        svg.append("</svg>");
        return page("Diagrama de sequência", svg.toString(),
                "Prévia Mermaid leve e offline (sequenceDiagram).");
    }
}
