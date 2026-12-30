package com.mk.codemobile;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Trava de comandos perigosos da IA (1.3.0).
 *
 * Tres niveis, avaliados ANTES de executar run_termux/run_terminal,
 * em qualquer autonomia (inclusive Autonomo 100%):
 *  - BLOCKED: nunca executa (rm -rf /, mkfs, fork bomb, /dev/...).
 *  - DESTRUCTIVE: sempre pede confirmacao do MK na tela, mesmo com
 *    o botao "Permitir tudo (menos perigosos)" ligado (apagar fora
 *    do workspace, .git, git reset --hard, git clean -fdx...).
 *  - NORMAL: pede confirmacao so com o botao desligado (curl | sh).
 *  - PASS: dentro do workspace e uso comum, passa direto.
 *
 * E cinto de seguranca contra alucinacao/acidente do modelo, nao
 * cofre: variavel, python -c ou script baixado podem contornar.
 * Classe pura (sem Android) pra testar na VM.
 */
public final class CommandGuard {
    private CommandGuard() {}

    public enum Level { PASS, NORMAL, DESTRUCTIVE, BLOCKED }

    public static final class Result {
        public final Level level;
        public final String reason;
        Result(Level level, String reason) {
            this.level = level;
            this.reason = reason;
        }
    }

    private static Result pass() { return new Result(Level.PASS, ""); }
    private static Result normal(String r) {
        return new Result(Level.NORMAL, r);
    }
    private static Result destructive(String r) {
        return new Result(Level.DESTRUCTIVE, r);
    }
    private static Result blocked(String r) {
        return new Result(Level.BLOCKED, r);
    }

    private static Result worst(Result a, Result b) {
        return b.level.ordinal() > a.level.ordinal() ? b : a;
    }

    /**
     * Classifica um comando de shell. workspace = pasta de trabalho
     * (cwd dos comandos); alvos relativos resolvem a partir dela.
     */
    /** cwd desconhecido (cd ~, cd $VAR, cd -): julga conservador. */
    static final String UNKNOWN_CWD = "\u0000desconhecido";

    public static Result classify(String cmd, File workspace) {
        if (cmd == null || cmd.trim().isEmpty()) return pass();
        String ws = canonical(workspace);
        Result r = pass();
        r = worst(r, checkWholeCommand(cmd));
        // Acompanha o cd segmento a segmento (1.3.1): cada comando e
        // julgado a partir do diretorio onde ele realmente rodaria.
        // Subshell ( ... ) salva/restaura o cwd numa pilha.
        String cwd = ws;
        java.util.ArrayDeque<String> stack = new java.util.ArrayDeque<>();
        for (String seg : splitSegments(cmd)) {
            String t = seg.trim();
            if (t.equals("(")) { stack.push(cwd); continue; }
            if (t.equals(")")) {
                cwd = stack.isEmpty() ? ws : stack.pop();
                continue;
            }
            r = worst(r, checkRedirects(seg, cwd, ws));
            r = worst(r, checkSegment(seg, ws, cwd));
            if (r.level == Level.BLOCKED) return r;
            cwd = updateCwd(seg, cwd);
        }
        return r;
    }

    /** Novo cwd depois de um segmento "cd ..."; senao mantem. */
    private static String updateCwd(String seg, String cwd) {
        List<String> tok = tokenize(seg);
        int i = 0;
        while (i < tok.size()
                && tok.get(i).matches("[A-Za-z_][A-Za-z0-9_]*=.*")) i++;
        if (i >= tok.size() || !basename(tok.get(i)).equals("cd")) {
            return cwd;
        }
        List<String> args = new ArrayList<>();
        for (int j = i + 1; j < tok.size(); j++) {
            if (!tok.get(j).startsWith("-") || tok.get(j).equals("-")) {
                args.add(stripQuotes(tok.get(j)));
            }
        }
        if (args.isEmpty()) return UNKNOWN_CWD; // cd sozinho = home
        String dest = args.get(0);
        if (dest.equals("-") || dest.equals("~")
                || dest.startsWith("~/") || dest.contains("$")) {
            return UNKNOWN_CWD;
        }
        if (dest.startsWith("/")) return canonical(new File(dest));
        if (UNKNOWN_CWD.equals(cwd)) return UNKNOWN_CWD;
        return canonical(new File(new File(cwd), dest));
    }

    /**
     * Julgamento unificado de escrita/exclusao por ferramenta da IA
     * (write_file/create_file/delete_file), mesmo criterio dos
     * comandos: dentro do workspace passa; fora ou arquivo de
     * persistencia e DESTRUTIVO (confirma sempre); raiz/home bloqueia.
     */
    public static Result classifyFileWrite(String path, File workspace) {
        if (path == null || path.trim().isEmpty()) return pass();
        String ws = canonical(workspace);
        String t = stripQuotes(path.trim());
        String low = t.toLowerCase(Locale.ROOT);
        if (low.equals("/") || low.equals("/*") || low.equals("~")
                || low.equals("~/") || low.equals("$home")
                || low.equals("${home}")) {
            return blocked("apaga/sobrescreve tudo (" + t + ")");
        }
        if (isPersistenceTarget(t, ws, ws)) {
            return destructive("arquivo de persistencia (roda sozinho "
                    + "ao abrir o Termux/celular ou no git): " + t);
        }
        if (hasGitComponent(t)) {
            return destructive("escreve dentro da pasta .git: " + t);
        }
        if (isOutsideFrom(t, ws, ws)) {
            return destructive("escreve/apaga fora do workspace: " + t);
        }
        return pass();
    }

    // ------------------------------------------------ comando inteiro

    private static Result checkWholeCommand(String cmd) {
        String low = cmd.toLowerCase(Locale.ROOT);
        String squashed = low.replaceAll("\\s+", "");
        // Fork bomb classica e variantes simples.
        if (squashed.contains(":(){:|:&};:")
                || squashed.matches(".*([a-z_][a-z0-9_]*)\\(\\)\\{\\1\\|\\1&\\};\\1.*")) {
            return blocked("fork bomb (trava o aparelho)");
        }
        // Baixar script e executar direto, sem ver o conteudo. Cobre
        // caminho absoluto do interpretador (curl | /bin/sh,
        // wget -qO- | /data/data/com.termux/files/usr/bin/bash),
        // env no meio (curl | env sh), sh -s -- e bash -c "$(curl)".
        String interp = "(?:[\\w./-]+/)?"
                + "(sh|bash|zsh|python3?|perl|ruby|node)";
        String shell = "(?:[\\w./-]+/)?(sh|bash|zsh)";
        if (Pattern.compile("\\b(curl|wget)\\b[^|;\\n]*\\|\\s*(sudo\\s+)?"
                + "(env\\s+(\\w+=\\S+\\s+)*)?" + interp + "\\b")
                .matcher(low).find()
                || Pattern.compile("\\b" + shell
                        + "\\b[^;\\n]*<\\(\\s*(curl|wget)\\b")
                        .matcher(low).find()
                || Pattern.compile("\\b" + shell
                        + "\\b[^;\\n]*\\$\\(\\s*(curl|wget)\\b")
                        .matcher(low).find()
                || Pattern.compile("\\beval\\b[^;\\n]*\\$\\(\\s*(curl|wget)\\b")
                        .matcher(low).find()) {
            return normal("baixa um script da internet e executa direto");
        }
        return pass();
    }

    /** Redirecionamentos > >> (2> etc.): /dev/null sempre passa. */
    private static Result checkRedirects(String cmd, String cwd,
                                         String ws) {
        Result r = pass();
        Matcher m = Pattern.compile(
                "(?<![<>=!\\-])(?:\\d*)>>?(?![=])\\s*([^\\s;|&]+)")
                .matcher(cmd);
        while (m.find()) {
            String target = stripQuotes(m.group(1));
            if (target.equals("/dev/null") || target.equals("&1")
                    || target.equals("&2") || target.startsWith("&")) {
                continue;
            }
            if (target.startsWith("/dev/")) {
                return blocked("escreve direto em dispositivo (" + target + ")");
            }
            if (isPersistenceTarget(target, cwd, ws)) {
                r = worst(r, destructive("escreve em arquivo de "
                        + "persistencia (roda sozinho depois): "
                        + target));
            } else if (isOutsideFrom(target, cwd, ws)) {
                r = worst(r, destructive(
                        "escreve em arquivo fora do workspace: " + target));
            } else if (hasGitComponent(target)) {
                r = worst(r, destructive(
                        "escreve dentro da pasta .git: " + target));
            }
        }
        return r;
    }

    // ------------------------------------------------------ segmentos

    private static Result checkSegment(String seg, String ws,
                                       String cwd) {
        List<String> tok = tokenize(seg);
        // Pula atribuicoes VAR=valor no inicio.
        int i = 0;
        while (i < tok.size() && tok.get(i).matches("[A-Za-z_][A-Za-z0-9_]*=.*")) i++;
        if (i >= tok.size()) return pass();
        String name = basename(tok.get(i)).toLowerCase(Locale.ROOT);
        List<String> args = tok.subList(i + 1, tok.size());
        boolean sudo = name.equals("sudo") || name.equals("doas");
        if (sudo) {
            // Reavalia o comando de verdade depois do sudo.
            int j = 0;
            while (j < args.size() && args.get(j).startsWith("-")) j++;
            if (j < args.size()) {
                String inner = String.join(" ", args.subList(j, args.size()));
                Result r = checkSegment(inner, ws, cwd);
                if (r.level == Level.PASS) {
                    return normal("usa sudo (permissao de administrador)");
                }
                return r;
            }
            return normal("usa sudo (permissao de administrador)");
        }
        switch (name) {
            case "rm": return checkRm(args, ws, cwd);
            case "mv": return checkCopyMove("mv", args, ws, cwd);
            case "cp": return checkCopyMove("cp", args, ws, cwd);
            case "tee": return checkTee(args, ws, cwd);
            case "chmod":
            case "chown": return checkChmod(name, args, ws, cwd);
            case "git": return checkGit(args);
            case "mkfs":
                return blocked("mkfs formata disco");
            case "dd": return checkDd(args, ws, cwd);
            case "find": return checkFind(args, ws, cwd);
            case "shred": return checkDeleteTargets(args, ws, cwd, "shred");
            case "shutdown":
            case "reboot":
            case "poweroff":
            case "halt":
                return destructive(name + " desliga/reinicia o aparelho");
            default:
                if (name.startsWith("mkfs.")) {
                    return blocked("mkfs formata disco");
                }
                return pass();
        }
    }

    private static Result checkRm(List<String> args, String ws,
                                  String cwd) {
        boolean recursive = false;
        List<String> targets = new ArrayList<>();
        boolean endFlags = false;
        for (String a : args) {
            if (!endFlags && a.equals("--")) { endFlags = true; continue; }
            if (!endFlags && a.startsWith("-") && a.length() > 1) {
                String f = a.toLowerCase(Locale.ROOT);
                if (f.equals("--recursive")) recursive = true;
                else if (!f.startsWith("--") && f.contains("r")) recursive = true;
                continue;
            }
            targets.add(a);
        }
        Result r = pass();
        for (String t : targets) {
            String target = stripQuotes(t);
            String low = target.toLowerCase(Locale.ROOT);
            if (low.equals("/") || low.equals("/*") || low.equals("~")
                    || low.equals("~/") || low.equals("~/*")
                    || low.equals("$home") || low.equals("${home}")
                    || low.equals("$home/") || low.equals("${home}/")
                    || low.equals("$home/*") || low.equals("${home}/*")) {
                return blocked("apaga tudo (" + target + ")");
            }
            if (recursive && (target.equals(".") || target.equals("./")
                    || target.equals("*") || target.equals("./*"))) {
                // cd build && rm -rf * apaga so o build: passa. Na
                // raiz do workspace, fora dele ou sem saber onde
                // esta: confirma.
                if (cwdAtOrOutsideRoot(cwd, ws)) {
                    r = worst(r, destructive("apaga tudo de uma vez ("
                            + target + " na raiz do workspace ou fora "
                            + "dele)"));
                }
                continue;
            }
            if (hasGitComponent(target)) {
                r = worst(r, destructive(
                        "apaga a pasta .git (historico do projeto): " + target));
                continue;
            }
            if (isOutsideFrom(target, cwd, ws)) {
                r = worst(r, destructive(
                        "apaga fora do workspace: " + target));
            }
        }
        return r;
    }

    private static Result checkDeleteTargets(List<String> args, String ws,
                                             String cwd, String name) {
        Result r = pass();
        for (String a : args) {
            if (a.startsWith("-")) continue;
            String target = stripQuotes(a);
            if (hasGitComponent(target) || isOutsideFrom(target, cwd, ws)) {
                r = worst(r, destructive(
                        name + " fora do workspace: " + target));
            }
        }
        return r;
    }

    /**
     * cp/mv: destino fora do workspace confirma, EXCETO exportacao
     * legitima (1.3.1): .apk/.zip/.txt/.md para Download/Documents
     * passa direto, que e o fluxo de entregar o APK compilado.
     */
    private static Result checkCopyMove(String name, List<String> args,
                                        String ws, String cwd) {
        List<String> paths = new ArrayList<>();
        boolean endFlags = false;
        for (String a : args) {
            if (!endFlags && a.equals("--")) { endFlags = true; continue; }
            if (!endFlags && a.startsWith("-") && a.length() > 1) continue;
            paths.add(stripQuotes(a));
        }
        if (paths.size() < 2) return pass();
        String dest = paths.get(paths.size() - 1);
        List<String> sources = paths.subList(0, paths.size() - 1);
        if (isPersistenceTarget(dest, cwd, ws)) {
            return destructive(name + " sobrescreve arquivo de "
                    + "persistencia: " + dest);
        }
        if (hasGitComponent(dest)) {
            return destructive(name + " para dentro da pasta .git: "
                    + dest);
        }
        if (isOutsideFrom(dest, cwd, ws)) {
            if (isExportDest(dest, cwd) && allExportable(sources)) {
                return pass();
            }
            return destructive(name + " para fora do workspace: " + dest
                    + ("mv".equals(name)
                            ? " (some daqui igual a apagar)"
                            : " (sobrescreve o que estiver la)"));
        }
        return pass();
    }

    /** tee escreve nos arquivos dados: fora/persistencia confirma. */
    private static Result checkTee(List<String> args, String ws,
                                   String cwd) {
        Result r = pass();
        for (String a : args) {
            if (a.startsWith("-")) continue;
            String target = stripQuotes(a);
            if (target.equals("/dev/null")) continue;
            if (isPersistenceTarget(target, cwd, ws)
                    || isOutsideFrom(target, cwd, ws)
                    || hasGitComponent(target)) {
                r = worst(r, destructive(
                        "tee escreve fora do workspace: " + target));
            }
        }
        return r;
    }

    private static Result checkChmod(String name, List<String> args,
                                     String ws, String cwd) {
        boolean recursive = false;
        String mode = "";
        List<String> targets = new ArrayList<>();
        for (String a : args) {
            if (a.equals("-R") || a.equals("--recursive")
                    || (a.startsWith("-") && !a.startsWith("--")
                            && a.contains("R"))) {
                recursive = true;
            } else if (a.startsWith("-")) {
                continue;
            } else if (mode.isEmpty() && name.equals("chmod")) {
                mode = a;
            } else if (mode.isEmpty() && name.equals("chown")) {
                mode = a; // dono
            } else {
                targets.add(stripQuotes(a));
            }
        }
        if (!recursive) return pass();
        Result r = pass();
        for (String target : targets) {
            String low = target.toLowerCase(Locale.ROOT);
            if (low.equals("/") || low.equals("/*")) {
                return blocked(name + " recursivo na raiz do sistema");
            }
            boolean rootish = ((target.equals(".") || target.equals("./")
                    || target.equals("*") || target.equals("./*"))
                    && cwdAtOrOutsideRoot(cwd, ws))
                    || low.startsWith("/sdcard") || low.startsWith("/storage");
            if (mode.contains("777") && rootish) {
                r = worst(r, destructive(name + " 777 recursivo em "
                        + target + " (libera tudo para todo mundo)"));
            } else if (isOutsideFrom(target, cwd, ws)) {
                r = worst(r, destructive(name
                        + " recursivo fora do workspace: " + target));
            }
        }
        return r;
    }

    private static Result checkGit(List<String> args) {
        // Pula opcoes globais do git (-C pasta, -c chave=valor).
        int i = 0;
        while (i < args.size() && args.get(i).startsWith("-")) {
            if (args.get(i).equals("-C") || args.get(i).equals("-c")) i++;
            i++;
        }
        if (i >= args.size()) return pass();
        String sub = args.get(i).toLowerCase(Locale.ROOT);
        List<String> rest = args.subList(i + 1, args.size());
        switch (sub) {
            case "reset":
                if (rest.contains("--hard")) {
                    return destructive("git reset --hard apaga as "
                            + "mudancas nao salvas, sem desfazer");
                }
                return pass();
            case "push":
                for (String a : rest) {
                    String f = a.toLowerCase(Locale.ROOT);
                    if (f.equals("--force") || f.equals("-f")
                            || f.startsWith("--force-with-lease")
                            || f.startsWith("+")) {
                        return destructive("git push forcado reescreve "
                                + "o historico no servidor");
                    }
                }
                return pass();
            case "clean":
                for (String a : rest) {
                    String f = a.toLowerCase(Locale.ROOT);
                    if (f.startsWith("-") && !f.startsWith("--")
                            && f.contains("f")) {
                        return destructive("git clean " + a + " apaga tudo "
                                + "que nao esta commitado, incluindo "
                                + "arquivos novos e configs locais");
                    }
                    if (f.equals("--force")) {
                        return destructive("git clean --force apaga tudo "
                                + "que nao esta commitado");
                    }
                }
                return pass();
            default:
                return pass();
        }
    }

    private static Result checkDd(List<String> args, String ws,
                                  String cwd) {
        for (String a : args) {
            String low = a.toLowerCase(Locale.ROOT);
            if (low.startsWith("of=")) {
                String target = stripQuotes(a.substring(3));
                if (target.equals("/dev/null")) continue;
                if (target.startsWith("/dev/")) {
                    return blocked("dd escreve direto em dispositivo ("
                            + target + ")");
                }
                if (isPersistenceTarget(target, cwd, ws)
                        || isOutsideFrom(target, cwd, ws)) {
                    return destructive("dd sobrescreve arquivo fora do "
                            + "workspace: " + target);
                }
            }
        }
        return pass();
    }

    private static Result checkFind(List<String> args, String ws,
                                    String cwd) {
        if (!args.contains("-delete")) return pass();
        // Caminhos do find vem antes das opcoes/expressoes.
        List<String> paths = new ArrayList<>();
        for (String a : args) {
            if (a.startsWith("-") || a.startsWith("(") || a.startsWith("!")) break;
            paths.add(stripQuotes(a));
        }
        if (paths.isEmpty()) paths.add(".");
        Result r = pass();
        for (String p : paths) {
            if (p.equals(".") || p.equals("./") || p.equals("*")) {
                if (cwdAtOrOutsideRoot(cwd, ws)) {
                    r = worst(r, destructive("find -delete na raiz do "
                            + "workspace pode apagar o projeto inteiro"));
                }
            } else if (hasGitComponent(p) || isOutsideFrom(p, cwd, ws)) {
                r = worst(r, destructive(
                        "find -delete fora do workspace: " + p));
            }
        }
        return r;
    }

    // -------------------------------------------------------- caminhos

    /**
     * Alvo fora do workspace? Resolve relativo a partir do workspace,
     * normaliza . e .., confere caminho canonico (symlink) quando o
     * alvo ou o pai existe. Variavel nao resolvida ($PREFIX, $DIR)
     * como alvo de escrita/remocao conta como fora; leitura nao passa
     * por aqui (cat $PREFIX/... nao dispara a trava).
     */
    static boolean isOutside(String target, String ws) {
        return isOutsideFrom(target, ws, ws);
    }

    /** Igual, mas relativo resolve a partir do cwd acompanhado. */
    static boolean isOutsideFrom(String target, String cwd, String ws) {
        if (target == null || target.isEmpty()) return false;
        String t = target.trim();
        if (t.contains("$")) return true;
        if (t.equals("~") || t.startsWith("~/")) return true;
        if (!t.startsWith("/") && UNKNOWN_CWD.equals(cwd)) return true;
        File f = t.startsWith("/")
                ? new File(t) : new File(new File(cwd), t);
        String canon = canonical(f);
        return !canon.equals(ws) && !canon.startsWith(ws + File.separator);
    }

    /** cwd e a raiz do workspace, fora dele, ou desconhecido? */
    private static boolean cwdAtOrOutsideRoot(String cwd, String ws) {
        if (UNKNOWN_CWD.equals(cwd) || cwd.equals(ws)) return true;
        return !cwd.startsWith(ws + File.separator);
    }

    /**
     * Arquivo de persistencia: roda sozinho depois (abrir Termux,
     * ligar o celular, git commit). Sempre DESTRUTIVO, mesmo com
     * "Permitir tudo" ligado. Um .bashrc dentro do projeto (relativo,
     * dentro do workspace) nao conta: so o da home/fora.
     */
    static boolean isPersistenceTarget(String target, String cwd,
                                       String ws) {
        if (target == null) return false;
        String t = stripQuotes(target.trim()).replace('\\', '/');
        String padded = "/" + t.toLowerCase(Locale.ROOT) + "/";
        if (padded.contains("/.git/hooks/")
                || padded.contains("/.termux/boot/")
                || padded.contains("/.ssh/authorized_keys/")) {
            return true;
        }
        String base = basename(t).toLowerCase(Locale.ROOT);
        boolean named = base.equals(".bashrc") || base.equals(".zshrc")
                || base.equals(".profile") || base.equals(".bash_profile")
                || base.equals("termux.properties")
                || base.equals("crontab")
                || base.equals("authorized_keys");
        return named && isOutsideFrom(t, cwd, ws);
    }

    /** Destino de exportacao liberado: Download/Documents publicos. */
    private static boolean isExportDest(String dest, String cwd) {
        String d = dest.replace('\\', '/').toLowerCase(Locale.ROOT);
        if (!d.startsWith("/") && !UNKNOWN_CWD.equals(cwd)) {
            d = canonical(new File(new File(cwd), dest))
                    .replace('\\', '/').toLowerCase(Locale.ROOT);
        }
        String[] roots = {"/sdcard/download", "/sdcard/documents",
                "/storage/emulated/0/download",
                "/storage/emulated/0/documents"};
        for (String root : roots) {
            if (d.equals(root) || d.startsWith(root + "/")) return true;
        }
        return false;
    }

    private static boolean allExportable(List<String> sources) {
        if (sources.isEmpty()) return false;
        for (String s : sources) {
            String low = basename(s).toLowerCase(Locale.ROOT);
            if (!low.endsWith(".apk") && !low.endsWith(".zip")
                    && !low.endsWith(".txt") && !low.endsWith(".md")) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasGitComponent(String target) {
        String t = "/" + target.replace('\\', '/') + "/";
        return t.contains("/.git/");
    }

    private static String canonical(File f) {
        if (f == null) return "";
        try {
            return f.getCanonicalPath();
        } catch (Exception e) {
            return f.getAbsolutePath();
        }
    }

    // -------------------------------------------------------- parsing

    /** Quebra por ; && || | & e quebra de linha, fora de aspas. */
    static List<String> splitSegments(String cmd) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        char quote = 0;
        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);
            if (quote != 0) {
                cur.append(c);
                if (c == quote) quote = 0;
                continue;
            }
            if (c == '\'' || c == '"') { quote = c; cur.append(c); continue; }
            // Subshell: ( e ) viram segmentos proprios pra pilha de
            // cwd. Nao vale para $(...), $((...)) nem \( escapado.
            if ((c == '(' || c == ')')
                    && (i == 0 || (cmd.charAt(i - 1) != '$'
                            && cmd.charAt(i - 1) != '\\'))) {
                out.add(cur.toString());
                cur.setLength(0);
                out.add(String.valueOf(c));
                continue;
            }
            if (c == ';' || c == '\n') {
                out.add(cur.toString());
                cur.setLength(0);
                continue;
            }
            if ((c == '&' || c == '|') && i + 1 < cmd.length()
                    && cmd.charAt(i + 1) == c) {
                out.add(cur.toString());
                cur.setLength(0);
                i++;
                continue;
            }
            if (c == '|' || c == '&') {
                out.add(cur.toString());
                cur.setLength(0);
                continue;
            }
            cur.append(c);
        }
        out.add(cur.toString());
        out.removeIf(s -> s.trim().isEmpty());
        return out;
    }

    /** Tokens separados por espaco, respeitando aspas simples/duplas. */
    static List<String> tokenize(String seg) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        char quote = 0;
        for (int i = 0; i < seg.length(); i++) {
            char c = seg.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
                else cur.append(c);
                continue;
            }
            if (c == '\'' || c == '"') { quote = c; continue; }
            if (Character.isWhitespace(c)) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                continue;
            }
            cur.append(c);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static String stripQuotes(String s) {
        String t = s == null ? "" : s.trim();
        while (t.length() >= 2
                && ((t.startsWith("'") && t.endsWith("'"))
                        || (t.startsWith("\"") && t.endsWith("\"")))) {
            t = t.substring(1, t.length() - 1);
        }
        return t;
    }

    private static String basename(String path) {
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }
}
