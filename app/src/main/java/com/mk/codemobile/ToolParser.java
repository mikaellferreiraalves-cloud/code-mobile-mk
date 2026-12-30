package com.mk.codemobile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extrai ferramentas emitidas pela IA em varios formatos, porque modelos
 * gratuitos variam muito:
 *   1. formato proprio:  ```tool {"action":"read_file","path":"x"} ```
 *   2. XML: <tool_call><function=read_file><parameter=path>x</parameter>
 *           </function></tool_call>
 *   3. XML: <function_calls><invoke name="read_file">
 *           <parameter name="path">x</parameter></invoke></function_calls>
 *   4. JSON solto/cercado: {"tool":"read_file","args":{"path":"x"}}
 *                          {"name":"read_file","arguments":{"path":"x"}}
 * Tudo e normalizado para JSON {"action":...,"path":...} que o
 * executeAction ja entende. Classe pura (sem Android) p/ testar na JVM.
 */
public final class ToolParser {
    private ToolParser() {}

    private static final Pattern XML_TOOL = Pattern.compile(
            "<tool_call>\\s*<function\\s*=\\s*\"?([A-Za-z0-9_.-]+)\"?\\s*>"
                    + "(.*?)</function>\\s*</tool_call>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern XML_PARAM_EQ = Pattern.compile(
            "<parameter\\s*=\\s*\"?([A-Za-z0-9_.-]+)\"?\\s*>(.*?)</parameter>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern XML_INVOKE = Pattern.compile(
            "<invoke\\s+name\\s*=\\s*\"([^\"]+)\"\\s*>(.*?)</invoke>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern XML_PARAM_NAME = Pattern.compile(
            "<parameter\\s+name\\s*=\\s*\"([^\"]+)\"\\s*>(.*?)</parameter>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    /** Uma ferramenta encontrada: span no texto + JSON normalizado. */
    private static final class Found {
        int start, end;
        String json;
        Found(int s, int e, String j) { start = s; end = e; json = j; }
    }

    /** JSONs normalizados de todas as ferramentas, na ordem do texto. */
    public static List<String> parse(String text) {
        List<String> out = new ArrayList<>();
        for (Found f : findAll(text)) out.add(f.json);
        return out;
    }

    /** Texto sem nenhuma marcacao de ferramenta (para exibir no chat). */
    public static String strip(String text) {
        if (text == null) return "";
        // Raciocinio interno detectavel nunca vai pro chat; a acao
        // continua extraivel do texto original em parse().
        String clean = stripReasoning(text);
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (Found f : findAll(clean)) {
            if (f.start < i) continue;
            sb.append(clean, i, f.start);
            i = f.end;
        }
        sb.append(clean.substring(i));
        String s = sb.toString();
        // Remove marcacao de ferramenta nao reconhecida/quebrada: nunca
        // mostrar XML cru de tool_call no chat.
        s = s.replaceAll("(?is)<tool_call>.*?</tool_call>", "");
        s = s.replaceAll("(?is)<function_calls>.*?</function_calls>", "");
        s = s.replaceAll("(?is)<function\\s*=.*?</function>", "");
        s = s.replaceAll("(?is)<invoke\\b.*?</invoke>", "");
        s = s.replaceAll("(?is)</?(tool_call|function_calls|function|invoke|parameter)\\b[^>]*>", "");
        s = s.replaceAll("(?s)```tool\\b.*?(```|$)", "");
        return s.replaceAll("\\n{3,}", "\n\n").trim();
    }

    /** Tem marcacao que parece ferramenta mas nao deu pra ler? */
    public static boolean hasUnparsedToolMarkup(String text) {
        if (text == null) return false;
        if (!parse(text).isEmpty()) return false;
        String low = text.toLowerCase(Locale.ROOT);
        // So raciocinio (sem resposta nem acao): pede repeticao em
        // vez de mostrar o pensamento cru ou bolha vazia.
        boolean reasoningOnly = !text.trim().isEmpty()
                && stripReasoning(text).trim().isEmpty();
        // Intencao clara + ferramenta citada, mas comando ambiguo ou
        // fora do subconjunto seguro: nao executa por inferencia,
        // pede repeticao no formato exato.
        boolean missedIntent = mentionedShellAction(text) != null
                && hasExecutionIntent(low)
                && (!backtickCommands(text).isEmpty()
                        || reasoningOnly
                        || isReasoningParagraph(text.trim()));
        return reasoningOnly || missedIntent
                || low.contains("<tool_call") || low.contains("<function_calls")
                || low.contains("<invoke") || low.contains("<function=")
                || low.contains("<tool name") || low.contains("```tool")
                || low.contains("shizuku_") || low.contains("shizuku-")
                || Pattern.compile("(?m)^\\s*[A-Za-z][A-Za-z0-9_.-]*\\s*\\(")
                        .matcher(text).find()
                        && (low.contains("command") || low.contains("path"));
    }

    /**
     * Remove raciocinio interno detectavel: tags think/thinking/
     * reasoning e paragrafos de "pensando alto" em ingles (ex.:
     * "The user wants... I will just execute"). Conservador: "the
     * user wants" so some com plano em primeira pessoa/ferramenta,
     * para nao esconder resposta legitima. Resposta final em outro
     * paragrafo continua visivel.
     */
    static String stripReasoning(String text) {
        if (text == null) return "";
        String s = text.replaceAll(
                "(?is)<(think|thinking|reasoning|thought)\\b[^>]*>"
                        + ".*?</\\1\\s*>", "");
        // Tag de raciocinio aberta e nao fechada (streaming/truncado):
        // corta dali pra frente.
        s = s.replaceAll(
                "(?is)<(think|thinking|reasoning|thought)\\b[^>]*>.*$",
                "");
        String[] paras = s.split("\\n\\s*\\n", -1);
        StringBuilder out = new StringBuilder();
        for (String p : paras) {
            if (isReasoningParagraph(p)) continue;
            if (out.length() > 0) out.append("\n\n");
            out.append(p);
        }
        return out.toString();
    }

    private static boolean isReasoningParagraph(String para) {
        String t = para.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return false;
        // Streaming: prefixo parcial do marcador ja esconde.
        if ("the user wants".startsWith(t)
                || "the user is asking".startsWith(t)
                || t.equals("the user")) return true;
        if (Pattern.compile("^(thinking|reasoning|internal reasoning"
                + "|chain of thought|thought process)\\s*[:\\-]")
                .matcher(t).find()) return true;
        if (t.startsWith("let me think")
                || t.startsWith("i need to think")) return true;
        boolean userMarker = Pattern.compile(
                "^(okay|ok|so|alright|well)?[, ]*the user "
                        + "(wants|asked|is asking|has asked|requested|needs)\\b")
                .matcher(t).find()
                || t.contains("the user wants");
        boolean planning = Pattern.compile(
                "\\b(i will|i'll|i should|i need to|let me|we need to|"
                        + "going to|execute|executing|run the|use the tool|"
                        + "shizuku|run_termux|run_terminal)\\b")
                .matcher(t).find();
        if (userMarker && planning) return true;
        // "I will just execute ..." sem marcador do usuario tambem
        // e pensando alto, nao resposta pro MK.
        return Pattern.compile(
                "^i (will|should) (just )?(execute|run|call|invoke)\\b")
                .matcher(t).find();
    }

    /**
     * Prefixo seguro p/ streaming: corta antes de qualquer marcacao de
     * ferramenta (mesmo incompleta) para nao piscar XML cru na tela.
     */
    public static String visiblePrefix(String cumulative) {
        if (cumulative == null) return "";
        cumulative = stripReasoning(cumulative);
        if (cumulative.trim().isEmpty()) {
            return "(preparando ação...)";
        }
        String low = cumulative.toLowerCase(Locale.ROOT);
        int cut = cumulative.length();
        String[] markers = {"```tool", "<tool_call", "<function_calls",
                "<invoke", "<function=", "<tool name", "shizuku_shell(",
                "shizuku-shell("};
        for (String m : markers) {
            int idx = low.indexOf(m);
            if (idx >= 0 && idx < cut) cut = idx;
        }
        // JSON de ferramenta solto no inicio de linha
        Matcher jm = Pattern.compile("(?m)^\\s*\\{\\s*\"(tool|name|action)\"\\s*:")
                .matcher(cumulative);
        if (jm.find() && jm.start() < cut) cut = jm.start();
        if (cut >= cumulative.length()) return cumulative.trim();
        String head = cumulative.substring(0, cut).trim();
        return (head.isEmpty() ? "" : head + "\n") + "(preparando ação...)";
    }

    private static List<Found> findAll(String text) {
        List<Found> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        // 1) blocos ```tool {json} ```
        int i = 0;
        Matcher fenceM = Pattern.compile(
                "(?i)```\\s*(tool|tool_call|function|function_call)\\b")
                .matcher(text);
        while (true) {
            if (!fenceM.find(i)) break;
            int start = fenceM.start();
            int brace = text.indexOf('{', start);
            if (brace < 0) break;
            int end = balancedEnd(text, brace);
            if (end < 0) break;
            String norm = normalizeJsonObject(text.substring(brace, end + 1));
            int fence = text.indexOf("```", end);
            int spanEnd = fence >= 0 ? fence + 3 : end + 1;
            if (norm != null) out.add(new Found(start, spanEnd, norm));
            i = spanEnd;
        }
        // 2) XML <tool_call><function=...>
        Matcher m = XML_TOOL.matcher(text);
        while (m.find()) {
            Map<String, String> args = new LinkedHashMap<>();
            Matcher p = XML_PARAM_EQ.matcher(m.group(2));
            while (p.find()) args.put(p.group(1), xmlUnescape(p.group(2).trim()));
            String norm = buildJson(m.group(1), args);
            if (norm != null) out.add(new Found(m.start(), m.end(), norm));
        }
        // 3) XML <function_calls><invoke name="...">
        m = XML_INVOKE.matcher(text);
        while (m.find()) {
            Map<String, String> args = new LinkedHashMap<>();
            Matcher p = XML_PARAM_NAME.matcher(m.group(2));
            while (p.find()) args.put(p.group(1), xmlUnescape(p.group(2).trim()));
            if (args.isEmpty()) {
                p = XML_PARAM_EQ.matcher(m.group(2));
                while (p.find()) args.put(p.group(1), xmlUnescape(p.group(2).trim()));
            }
            String norm = buildJson(m.group(1), args);
            if (norm != null) out.add(new Found(m.start(), m.end(), norm));
        }
        // 4) JSON solto/cercado com tool/name/action conhecido.
        // So aceita objeto no inicio de linha ou logo apos cerca ```,
        // para nao executar JSON citado em explicacao/codigo.
        i = 0;
        while (i < text.length()) {
            int brace = text.indexOf('{', i);
            if (brace < 0) break;
            int end = balancedEnd(text, brace);
            if (end < 0) break;
            i = end + 1;
            if (overlaps(out, brace, end + 1)) continue;
            if (!atLineStartOrFence(text, brace)) continue;
            String norm = normalizeJsonObject(text.substring(brace, end + 1));
            if (norm != null) {
                int spanStart = brace, spanEnd = end + 1;
                // Inclui a cerca ```json ... ``` no span, se houver.
                int fenceBefore = text.lastIndexOf("```", brace);
                if (fenceBefore >= 0
                        && text.substring(fenceBefore, brace).trim()
                                .matches("```(json|tool)?")) {
                    spanStart = fenceBefore;
                    int fenceAfter = text.indexOf("```", end);
                    if (fenceAfter >= 0) spanEnd = fenceAfter + 3;
                }
                out.add(new Found(spanStart, spanEnd, norm));
            }
        }
        // 5) XML <tool name="x">...</tool> / <function name="x"> com
        // <parameter> ou JSON dentro (variacao comum de modelo fraco).
        m = Pattern.compile(
                "<(?:tool|function)\\s+name\\s*=\\s*[\"']([^\"']+)[\"']"
                        + "\\s*>(.*?)</(?:tool|function)>",
                Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(text);
        while (m.find()) {
            if (overlaps(out, m.start(), m.end())) continue;
            Map<String, String> args = new LinkedHashMap<>();
            Matcher p = XML_PARAM_NAME.matcher(m.group(2));
            while (p.find()) {
                args.put(p.group(1), xmlUnescape(p.group(2).trim()));
            }
            if (args.isEmpty()) {
                p = XML_PARAM_EQ.matcher(m.group(2));
                while (p.find()) {
                    args.put(p.group(1), xmlUnescape(p.group(2).trim()));
                }
            }
            if (args.isEmpty() && m.group(2).contains("{")) {
                int brace = m.group(2).indexOf('{');
                int end = balancedEnd(m.group(2), brace);
                if (end > brace) {
                    flattenJson(m.group(2).substring(brace, end + 1),
                            args, 0);
                }
            }
            String norm = buildJson(m.group(1), args);
            if (norm != null) out.add(new Found(m.start(), m.end(), norm));
        }
        // 6) Chamada estilo funcao no inicio da linha:
        // shizuku_shell(command="pm list packages")
        // SHIZUKU-SHELL('pm list packages')
        // read_file(path='x') / run_termux("ls")
        m = Pattern.compile(
                "(?m)^[ \\t]*(?:[-*]\\s*)?`?([A-Za-z][A-Za-z0-9_.-]*)"
                        + "\\s*\\(").matcher(text);
        while (m.find()) {
            String action = canonicalAction(m.group(1));
            if (action == null) continue;
            int open = text.indexOf('(', m.start());
            int close = balancedParenEnd(text, open);
            if (close < 0) continue;
            if (overlaps(out, m.start(), close + 1)) continue;
            String inside = text.substring(open + 1, close).trim();
            Map<String, String> args = new LinkedHashMap<>();
            if (inside.startsWith("{")) {
                flattenJson(inside, args, 0);
            } else if (!inside.isEmpty()) {
                // key=value / key: value separados por virgula, ou
                // um valor posicional so.
                flattenJson("{" + inside + "}", args, 0);
                if (args.isEmpty()) {
                    String value = unquoteValue(inside);
                    args.put(positionalKey(action), value);
                }
            }
            args.remove("action");
            String norm = buildJson(action, args);
            if (norm != null) {
                out.add(new Found(m.start(), close + 1, norm));
            }
        }
        // 7) Pensando alto sem emitir a acao (Gemma no POCO):
        // "The user wants... I will just execute `pm list packages`
        // using shizuku_shell". So extrai com TODAS as travas:
        // nenhuma acao formal encontrada, uma unica ferramenta de
        // shell citada, intencao de executar em primeira pessoa,
        // um unico comando entre crases, subconjunto de leitura e
        // CommandGuard PASS. Fora disso, hasUnparsedToolMarkup faz
        // o app pedir repeticao com exemplo em vez de adivinhar.
        if (out.isEmpty()) {
            Found inferred = inferShellFromProse(text);
            if (inferred != null) out.add(inferred);
        }
        out.sort((a, b) -> Integer.compare(a.start, b.start));
        // Remove sobrepostos mantendo o primeiro.
        List<Found> clean = new ArrayList<>();
        int lastEnd = -1;
        for (Found f : out) {
            if (f.start >= lastEnd) {
                clean.add(f);
                lastEnd = f.end;
            }
        }
        return clean;
    }

    /** Ferramenta de shell citada na prosa; null se nenhuma/ambiguas. */
    private static String mentionedShellAction(String text) {
        Matcher m = Pattern.compile(
                "(?i)\\b(shizuku[-_ ]shell|run[-_ ]termux|run[-_ ]terminal)\\b")
                .matcher(text);
        String found = null;
        while (m.find()) {
            String a = m.group(1).toLowerCase(Locale.ROOT)
                    .replace('-', '_').replace(' ', '_');
            if (found == null) found = a;
            else if (!found.equals(a)) return null;
        }
        return found;
    }

    private static boolean hasExecutionIntent(String low) {
        return Pattern.compile(
                "\\b(i will|i'll|let me|i need to|i should|going to)\\b"
                        + "[^.\\n]{0,48}\\b(execute|run|use|call|invoke)\\b")
                .matcher(low).find()
                || Pattern.compile("\\b(executing|running)\\b")
                        .matcher(low).find()
                || Pattern.compile(
                        "\\b(vou|vamos)\\b[^.\\n]{0,32}"
                                + "\\b(executar|rodar|usar|chamar)\\b")
                        .matcher(low).find()
                || low.contains("executando")
                || low.contains("rodando");
    }

    /** Comandos entre crases simples (nao cercas ```), distintos. */
    private static List<String> backtickCommands(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("(?<!`)`([^`\\n]{2,300})`(?!`)")
                .matcher(text);
        while (m.find()) {
            String cmd = m.group(1).trim();
            if (cmd.startsWith("$ ")) cmd = cmd.substring(2).trim();
            if (looksLikeShellCommand(cmd) && !out.contains(cmd)) {
                out.add(cmd);
            }
        }
        return out;
    }

    private static boolean looksLikeShellCommand(String cmd) {
        if (cmd.isEmpty() || cmd.length() > 300) return false;
        String first = cmd.split("\\s+")[0];
        int slash = first.lastIndexOf('/');
        if (slash >= 0) first = first.substring(slash + 1);
        switch (first.toLowerCase(Locale.ROOT)) {
            case "pm": case "dumpsys": case "getprop": case "id":
            case "whoami": case "pwd": case "ls": case "cat":
            case "echo": case "date": case "uname": case "df":
            case "ps": case "cmd": case "settings": case "logcat":
            case "ping": case "git": case "grep": case "head":
            case "tail": case "wc": case "find": case "which":
            case "stat": case "file": case "du": case "free":
            case "rm": case "mv": case "cp": case "curl":
            case "wget": case "chmod": case "chown": case "dd":
            case "shred": case "tee": case "sudo": case "su":
            case "input": case "monkey": case "svc": case "wm":
            case "am": case "setprop": case "reboot":
            case "shutdown": case "kill": case "python3":
            case "python": case "node": case "sh": case "bash":
                return true;
            default:
                return false;
        }
    }

    /**
     * Comando seguro o bastante para executar por inferencia da
     * prosa: leitura conhecida, sem encadeamento/redirecionamento/
     * substituicao (pipe so para filtro de leitura), sem verbos
     * que mudam o aparelho e CommandGuard PASS. A execucao ainda
     * passa pela trava e aprovacao normais do app.
     */
    private static boolean safeInferredCommand(String cmd) {
        String low = " " + cmd.toLowerCase(Locale.ROOT) + " ";
        if (cmd.contains(";") || cmd.contains("&&") || cmd.contains("||")
                || cmd.contains(">") || cmd.contains("<")
                || cmd.contains("$(") || cmd.contains("`")
                || cmd.contains("\n")) return false;
        String[] banned = {" uninstall ", " clear ", " force-stop ",
                " kill ", " reboot", " shutdown", " install ",
                " grant ", " revoke ", " setprop ", " delete",
                " remove ", " --delete", " -delete", " -exec",
                " sudo ", " su ", " chmod ", " chown ", " rm ",
                " mv ", " cp ", " dd ", " shred ", " tee ",
                " mkfs", " input ", " monkey ", " svc ", " wm ",
                " am ", " reset", " put ", " push ", " commit ",
                " .ssh", " .env", "keystore", "credential",
                "password", "shared_prefs", "token"};
        for (String b : banned) if (low.contains(b)) return false;
        String[] segments = cmd.split("\\|", -1);
        for (int i = 1; i < segments.length; i++) {
            String f = segments[i].trim().split("\\s+")[0]
                    .toLowerCase(Locale.ROOT);
            if (!f.equals("grep") && !f.equals("head")
                    && !f.equals("tail") && !f.equals("wc")
                    && !f.equals("sort") && !f.equals("uniq")) {
                return false;
            }
        }
        String[] tok = segments[0].trim().split("\\s+");
        String name = tok[0].toLowerCase(Locale.ROOT);
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        String second = tok.length > 1
                ? tok[1].toLowerCase(Locale.ROOT) : "";
        switch (name) {
            case "pm":
                if (!second.equals("list") && !second.equals("path")
                        && !second.equals("dump")) return false;
                break;
            case "settings":
                if (!second.equals("get") && !second.equals("list")) {
                    return false;
                }
                break;
            case "cmd":
                if (!low.contains(" list")) return false;
                break;
            case "git":
                if (!second.equals("status") && !second.equals("log")
                        && !second.equals("diff")
                        && !second.equals("branch")
                        && !second.equals("show")) return false;
                break;
            case "logcat":
                if (!low.contains(" -d")) return false;
                break;
            case "ping":
                if (!low.contains(" -c")) return false;
                break;
            case "dumpsys": case "getprop": case "id":
            case "whoami": case "pwd": case "ls": case "cat":
            case "echo": case "date": case "uname": case "df":
            case "ps": case "grep": case "head": case "tail":
            case "wc": case "find": case "which": case "stat":
            case "file": case "du": case "free":
                break;
            default:
                return false;
        }
        return CommandGuard.classify(cmd, null).level
                == CommandGuard.Level.PASS;
    }

    private static Found inferShellFromProse(String text) {
        String action = mentionedShellAction(text);
        if (action == null) return null;
        if (!hasExecutionIntent(text.toLowerCase(Locale.ROOT))) {
            return null;
        }
        List<String> cmds = backtickCommands(text);
        if (cmds.size() != 1) return null;
        String cmd = cmds.get(0);
        if (!safeInferredCommand(cmd)) return null;
        Map<String, String> args = new LinkedHashMap<>();
        args.put("command", cmd);
        String norm = buildJson(action, args);
        if (norm == null) return null;
        int start = text.indexOf('`');
        Matcher m = Pattern.compile("(?<!`)`([^`\\n]{2,300})`(?!`)")
                .matcher(text);
        while (m.find()) {
            String c = m.group(1).trim();
            if (c.startsWith("$ ")) c = c.substring(2).trim();
            if (c.equals(cmd)) { start = m.start(); break; }
        }
        int end = start < 0 ? 0 : text.indexOf('`', start + 1) + 1;
        return new Found(Math.max(0, start), Math.max(0, end), norm);
    }

    private static boolean overlaps(List<Found> list, int s, int e) {
        for (Found f : list) if (s < f.end && e > f.start) return true;
        return false;
    }

    private static boolean atLineStartOrFence(String text, int brace) {
        int j = brace - 1;
        while (j >= 0 && (text.charAt(j) == ' ' || text.charAt(j) == '\t')) j--;
        if (j < 0 || text.charAt(j) == '\n') return true;
        // logo depois de ``` ou ```json na mesma linha anterior
        String before = text.substring(Math.max(0, brace - 12), brace);
        return before.contains("```");
    }

    /**
     * Le um objeto JSON (parser leve, so campos string/objeto aninhado)
     * e normaliza para {"action":...}. Retorna null se nao for ferramenta
     * conhecida.
     */
    static String normalizeJsonObject(String obj) {
        Map<String, String> flat = new LinkedHashMap<>();
        flattenJson(obj, flat, 0);
        String name = firstNonEmpty(flat.get("action"), flat.get("tool"),
                flat.get("name"), flat.get("function"));
        if (name == null) return null;
        flat.remove("action");
        flat.remove("tool");
        flat.remove("name");
        flat.remove("function");
        return buildJson(name, flat);
    }

    /**
     * Achata {"args":{...}} / {"arguments":{...}} / {"parameters":{...}}
     * e qualquer objeto aninhado. Tolerante a modelo fraco: aspas
     * simples, chave sem aspas, virgula sobrando, "=" no lugar de ":",
     * valor sem aspas e argumentos como string JSON escapada.
     */
    private static void flattenJson(String obj, Map<String, String> out,
                                    int depth) {
        if (depth > 4 || obj == null) return;
        int i = 0;
        while (i < obj.length()) {
            // Procura a proxima chave: "chave", 'chave' ou chave solta
            // seguida de : ou =.
            String key = null;
            int afterKey = -1;
            for (int j = i; j < obj.length(); j++) {
                char c = obj.charAt(j);
                if (c == '"' || c == '\'') {
                    StringBuilder kb = new StringBuilder();
                    int after = readQuoted(obj, j, kb);
                    if (after < 0) return;
                    int k = skipWs(obj, after);
                    if (k < obj.length()
                            && (obj.charAt(k) == ':'
                                    || obj.charAt(k) == '=')) {
                        key = kb.toString();
                        afterKey = k + 1;
                    }
                    i = after;
                    break;
                }
                if (Character.isLetter(c) || c == '_') {
                    int e = j;
                    while (e < obj.length()
                            && (Character.isLetterOrDigit(obj.charAt(e))
                                    || obj.charAt(e) == '_'
                                    || obj.charAt(e) == '-')) e++;
                    int k = skipWs(obj, e);
                    if (k < obj.length()
                            && (obj.charAt(k) == ':'
                                    || obj.charAt(k) == '=')) {
                        key = obj.substring(j, e);
                        afterKey = k + 1;
                    }
                    i = e;
                    break;
                }
            }
            if (key == null) {
                // Sem chave restante (ex.: so o '}' final): encerra.
                // Continuar aqui travava o parse em loop infinito.
                return;
            }
            int v = skipWs(obj, afterKey);
            if (v >= obj.length()) return;
            char c = obj.charAt(v);
            if (c == '"' || c == '\'') {
                StringBuilder val = new StringBuilder();
                int after = readQuoted(obj, v, val);
                if (after < 0) return;
                String value = val.toString();
                String k = key.toLowerCase(Locale.ROOT);
                // arguments como string JSON: {"arguments":"{\"command\":...}"}
                if ((k.equals("args") || k.equals("arguments")
                        || k.equals("parameters") || k.equals("params")
                        || k.equals("input"))
                        && value.trim().startsWith("{")) {
                    flattenJson(value, out, depth + 1);
                } else {
                    out.putIfAbsent(key, value);
                }
                i = after;
            } else if (c == '{') {
                int end = balancedEnd(obj, v);
                if (end < 0) return;
                // Qualquer objeto aninhado achata (args/parameters/
                // input/tool_input e variacoes de modelo fraco).
                flattenJson(obj.substring(v, end + 1), out, depth + 1);
                i = end + 1;
            } else if (c == '[') {
                int end = balancedEnd(obj, v);
                i = end < 0 ? obj.length() : end + 1;
            } else {
                int end = v;
                while (end < obj.length()
                        && ",}] \t\r\n".indexOf(obj.charAt(end)) < 0) end++;
                String value = obj.substring(v, end).trim();
                if (!value.isEmpty()
                        && !"null".equalsIgnoreCase(value)) {
                    out.putIfAbsent(key, value);
                }
                i = end;
            }
        }
    }

    private static int skipWs(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    /** Le string com aspas duplas ou simples a partir de start. */
    private static int readQuoted(String s, int start, StringBuilder out) {
        char quote = s.charAt(start);
        for (int i = start + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == quote) return i + 1;
            if (c == '\\' && i + 1 < s.length()) {
                char e = s.charAt(++i);
                switch (e) {
                    case 'n': out.append('\n'); break;
                    case 't': out.append('\t'); break;
                    case 'r': out.append('\r'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'u':
                        if (i + 4 < s.length()) {
                            try {
                                out.append((char) Integer.parseInt(
                                        s.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException ex) {
                                out.append('u');
                            }
                        }
                        break;
                    default: out.append(e);
                }
            } else {
                out.append(c);
            }
        }
        return -1;
    }

    /** Nome canonico da acao, ou null se desconhecida. */
    static String canonicalAction(String raw) {
        if (raw == null) return null;
        String n = raw.trim().toLowerCase(Locale.ROOT)
                .replace('-', '_').replace(' ', '_');
        int dot = n.lastIndexOf('.');
        if (dot >= 0) n = n.substring(dot + 1);
        int colon = n.lastIndexOf(':');
        if (colon >= 0) n = n.substring(colon + 1);
        n = n.replaceAll("[^a-z0-9_]", "");
        switch (n) {
            case "read_file": case "readfile": case "ler_arquivo":
            case "open_file": case "cat_file": case "view_file":
                return "read_file";
            case "write_file": case "writefile": case "edit_file":
            case "update_file": case "save_file": case "escrever_arquivo":
                return "write_file";
            case "create_file": case "createfile": case "new_file":
            case "criar_arquivo":
                return "create_file";
            case "delete_file": case "remove_file": case "excluir_arquivo":
                return "delete_file";
            case "list_files": case "listfiles": case "list_dir":
            case "list_directory": case "ls": case "listar_arquivos":
                return "list_files";
            case "compile_apk": case "build_apk": case "compile":
            case "build": case "compilar_apk": case "compilar":
            case "generate_apk": case "gerar_apk":
                return "compile_apk";
            case "run_terminal": case "run_command": case "terminal":
            case "shell": case "exec": case "execute_command":
            case "bash": case "rodar_terminal":
                return "run_terminal";
            case "run_termux": case "termux": case "termux_command":
                return "run_termux";
            case "read_range": case "read_lines": case "ler_trecho":
            case "readrange":
                return "read_range";
            case "search_in_files": case "grep_files":
            case "buscar_nos_arquivos": case "search_files":
            case "grep":
                return "search_in_files";
            case "cacar_termux": case "hunt_file": case "find_file":
            case "search_file": case "cacar_arquivo": case "procurar_arquivo":
                return "cacar_termux";
            case "inspect_apk": case "inspectapk": case "inspecionar_apk":
            case "apk_info": case "analisar_apk":
                return "inspect_apk";
            case "replace_in_files": case "replaceinfiles":
            case "substituir_nos_arquivos": case "find_and_replace":
                return "replace_in_files";
            case "git_status": case "gitstatus": case "status_git":
                return "git_status";
            case "shizuku_shell": case "shizukushell": case "shizuku":
            case "shizuku_command": case "shizuku_exec":
                return "shizuku_shell";
            case "shizuku_install": case "shizukuinstall":
                return "shizuku_install";
            case "shizuku_launch": case "shizukulaunch":
            case "shizuku_open": case "shizuku_start":
                return "shizuku_launch";
            case "shizuku_close": case "shizukuclose":
            case "shizuku_stop": case "shizuku_kill":
                return "shizuku_close";
            case "shizuku_screenshot": case "shizukuscreenshot":
            case "shizuku_print": case "screenshot":
                return "shizuku_screenshot";
            case "shizuku_tap": case "shizukutap": case "tap":
                return "shizuku_tap";
            case "shizuku_swipe": case "shizukuswipe": case "swipe":
                return "shizuku_swipe";
            case "shizuku_type": case "shizukutype": case "type_text":
                return "shizuku_type";
            case "shizuku_back": case "shizukuback":
                return "shizuku_back";
            case "shizuku_logcat": case "shizukulogcat": case "logcat":
                return "shizuku_logcat";
            case "shizuku_grant": case "shizukugrant":
                return "shizuku_grant";
            case "shizuku_clear": case "shizukuclear":
                return "shizuku_clear";
            default:
                return null;
        }
    }

    /** Monta JSON normalizado com aliases de argumentos resolvidos. */
    static String buildJson(String rawName, Map<String, String> args) {
        String action = canonicalAction(rawName);
        if (action == null) return null;
        Map<String, String> out = new LinkedHashMap<>();
        out.put("action", action);
        for (Map.Entry<String, String> e : args.entrySet()) {
            String k = e.getKey().trim().toLowerCase(Locale.ROOT);
            String v = e.getValue() == null ? "" : e.getValue();
            switch (k) {
                case "path": case "file": case "filepath": case "file_path":
                case "filename": case "arquivo": case "caminho":
                    out.putIfAbsent("path", v); break;
                case "content": case "code": case "conteudo":
                case "contents": case "body":
                    out.putIfAbsent("content", v); break;
                case "text": case "texto":
                    out.putIfAbsent("shizuku_type".equals(action)
                            ? "text" : "content", v); break;
                case "package": case "pacote": case "pkg":
                case "package_name": case "app_package":
                    out.putIfAbsent("package", v); break;
                case "permission": case "permissao":
                    out.putIfAbsent("permission", v); break;
                case "replacement": case "replace": case "novo":
                case "new_text": case "substituicao":
                    out.putIfAbsent("replacement", v); break;
                case "timeout": case "tempo_limite":
                    out.putIfAbsent("timeout", v); break;
                case "lines": case "linhas":
                    out.putIfAbsent("lines", v); break;
                case "command": case "cmd": case "comando": case "script":
                    out.putIfAbsent("command", v); break;
                case "query": case "pattern": case "term": case "busca":
                case "nome":
                    // "name" vira query so na caca; nos outros e projeto
                    out.putIfAbsent("query", v); break;
                case "name":
                    out.putIfAbsent("cacar_termux".equals(action)
                            ? "query" : "project", v); break;
                case "startline": case "start_line": case "start":
                case "inicio": case "linha_inicial": case "from_line":
                    out.putIfAbsent("startLine", v); break;
                case "endline": case "end_line": case "end":
                case "fim": case "linha_final": case "to_line":
                    out.putIfAbsent("endLine", v); break;
                case "glob": case "extensao": case "extension":
                    out.putIfAbsent("glob", v); break;
                case "project": case "projeto": case "project_name":
                case "folder": case "pasta": case "dir": case "directory":
                    out.putIfAbsent("project", v); break;
                default:
                    out.putIfAbsent(k, v);
            }
        }
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> e : out.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(jsonEscape(e.getKey())).append("\":\"")
                    .append(jsonEscape(e.getValue())).append('"');
        }
        return sb.append('}').toString();
    }

    static String jsonEscape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    static String xmlUnescape(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.startsWith("<![CDATA[") && t.endsWith("]]>")) {
            return t.substring(9, t.length() - 3);
        }
        return t.replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'")
                .replace("&#39;", "'").replace("&amp;", "&");
    }

    private static String firstNonEmpty(String... vals) {
        for (String v : vals) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return null;
    }

    /**
     * Indice do fecho que casa com o '{' ou '[' em start, ou -1.
     * Aspas simples tambem contam como string (modelo fraco), mas
     * apostrofo dentro de palavra nao abre string.
     */
    static int balancedEnd(String s, int start) {
        int depth = 0;
        char quote = 0;
        boolean esc = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == quote) quote = 0;
            } else {
                if (c == '"') quote = '"';
                else if (c == '\''
                        && (i == 0 || ":,=([{ \t\r\n".indexOf(
                                s.charAt(i - 1)) >= 0)) quote = '\'';
                else if (c == '{' || c == '[') depth++;
                else if (c == '}' || c == ']') {
                    depth--;
                    if (depth == 0) return i;
                }
            }
        }
        return -1;
    }

    /** Chave do argumento posicional por acao (chamada estilo funcao). */
    private static String positionalKey(String action) {
        switch (action) {
            case "shizuku_shell": case "run_terminal":
            case "run_termux":
                return "command";
            case "shizuku_type": return "text";
            case "cacar_termux": case "search_in_files":
                return "query";
            case "shizuku_launch": case "shizuku_close":
            case "shizuku_clear": case "shizuku_logcat":
            case "shizuku_grant":
                return "package";
            default: return "path";
        }
    }

    private static String unquoteValue(String v) {
        String t = v.trim();
        if (t.length() >= 2
                && ((t.startsWith("\"") && t.endsWith("\""))
                        || (t.startsWith("'") && t.endsWith("'")))) {
            StringBuilder sb = new StringBuilder();
            readQuoted(t, 0, sb);
            return sb.toString();
        }
        return t;
    }

    /** Indice do ')' que fecha o '(' em start, respeitando aspas. */
    private static int balancedParenEnd(String s, int start) {
        int depth = 0;
        char quote = 0;
        boolean esc = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == quote) quote = 0;
            } else {
                if (c == '"' || c == '\'') quote = c;
                else if (c == '(') depth++;
                else if (c == ')') {
                    depth--;
                    if (depth == 0) return i;
                }
            }
        }
        return -1;
    }
}
