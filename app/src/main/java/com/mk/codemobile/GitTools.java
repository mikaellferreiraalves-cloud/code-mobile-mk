package com.mk.codemobile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Painel Git visual (1.4.1): parsing puro da saida do git do Termux
 * e montagem dos comandos. Sem Android aqui dentro pra rodar nos
 * testes da VM. Credencial nunca passa por aqui: push/pull usam o
 * que ja estiver configurado no Termux (gh auth login / chave SSH).
 */
public final class GitTools {

    private GitTools() { }

    public static final String MARK_NO_GIT = "__CMK_SEM_GIT__";
    public static final String MARK_NOT_REPO = "__CMK_SEM_REPO__";
    public static final String MARK_ROOT = "__CMK_RAIZ__";
    public static final String MARK_STATUS = "__CMK_STATUS__";
    public static final String MARK_NUMSTAT = "__CMK_NUMSTAT__";
    public static final String MARK_NUMSTAT_STAGED = "__CMK_NUMSTAT_STAGED__";
    public static final String MARK_LOG = "__CMK_LOG__";
    public static final String MARK_REMOTE = "__CMK_REMOTE__";

    public static final class Change {
        public String code = "";      // XY do porcelain (ex.: " M", "??")
        public String path = "";
        public String origPath = "";  // renomeado: caminho antigo
        public int added = -1;        // -1 = desconhecido/binario
        public int deleted = -1;

        public boolean untracked() { return "??".equals(code); }
        public boolean staged() {
            return code.length() == 2 && code.charAt(0) != ' '
                    && code.charAt(0) != '?';
        }
        public boolean deletedFile() {
            return code.contains("D");
        }
        public String label() {
            if (untracked()) return "Novo";
            if (code.contains("R")) return "Renomeado";
            if (code.contains("D")) return "Apagado";
            if (code.contains("A")) return "Adicionado";
            if (code.contains("U")) return "Conflito";
            return "Modificado";
        }
        public String stats() {
            if (added < 0 && deleted < 0) return "";
            return "+" + Math.max(0, added) + " -" + Math.max(0, deleted);
        }
    }

    public static final class Status {
        public boolean hasGit = true;
        public boolean isRepo = false;
        public String root = "";
        public String branch = "";
        public String upstream = "";
        public int ahead = 0;
        public int behind = 0;
        public String remote = "";
        public final List<Change> changes = new ArrayList<>();
        public final List<String[]> log = new ArrayList<>(); // hash, texto, quando

        public boolean clean() { return isRepo && changes.isEmpty(); }
    }

    /** Aspas simples de shell, escapando aspas internas. */
    public static String shellQuote(String s) {
        return "'" + (s == null ? "" : s.replace("'", "'\\''")) + "'";
    }

    /** Caminho relativo seguro pra diff/descartar (sem escapar do repo). */
    public static boolean isSafeRelativePath(String path) {
        if (path == null || path.isEmpty()) return false;
        if (path.startsWith("/") || path.startsWith("~")) return false;
        if (path.contains("\n") || path.contains("\0")) return false;
        for (String part : path.split("/")) {
            if ("..".equals(part)) return false;
        }
        return true;
    }

    /**
     * Um comando so que devolve tudo que o painel precisa, com
     * marcadores de secao. Somente leitura.
     */
    public static String statusCommand(String dir) {
        String d = shellQuote(dir);
        return "cd " + d + " 2>/dev/null || { echo " + MARK_NOT_REPO
                + "; exit 0; }; "
                + "command -v git >/dev/null 2>&1 || { echo " + MARK_NO_GIT
                + "; exit 0; }; "
                + "git rev-parse --is-inside-work-tree >/dev/null 2>&1"
                + " || { echo " + MARK_NOT_REPO + "; exit 0; }; "
                + "echo " + MARK_ROOT + "; git rev-parse --show-toplevel; "
                + "echo " + MARK_STATUS + "; "
                + "git status --porcelain=v1 -b --untracked-files=all; "
                + "echo " + MARK_NUMSTAT + "; git diff --numstat; "
                + "echo " + MARK_NUMSTAT_STAGED + "; git diff --cached --numstat; "
                + "echo " + MARK_REMOTE + "; git remote get-url origin 2>/dev/null; "
                + "echo " + MARK_LOG + "; "
                + "git log -8 --pretty=format:'%h%x1f%s%x1f%cr' 2>/dev/null; echo";
    }

    public static String diffCommand(String root, String path, boolean staged) {
        return "cd " + shellQuote(root) + " && git diff "
                + (staged ? "--cached " : "") + "-- " + shellQuote(path)
                + " | head -c 12000";
    }

    /** Diff de arquivo novo (sem historico): mostra o conteudo como adicao. */
    public static String untrackedDiffCommand(String root, String path) {
        return "cd " + shellQuote(root)
                + " && git diff --no-index -- /dev/null " + shellQuote(path)
                + " | head -c 12000; true";
    }

    public static String commitCommand(String root, String message) {
        String msg = message == null || message.trim().isEmpty()
                ? "Atualização pelo Code Mobile MK" : message.trim();
        return "cd " + shellQuote(root) + " && git add -A && git commit -m "
                + shellQuote(msg);
    }

    public static String pushCommand(String root) {
        return "cd " + shellQuote(root) + " && git push";
    }

    public static String pullCommand(String root) {
        return "cd " + shellQuote(root) + " && git pull --ff-only";
    }

    public static String initCommand(String dir) {
        return "cd " + shellQuote(dir) + " && git init"
                + " && git config user.name >/dev/null 2>&1"
                + " || git config user.name 'MK';"
                + " git config user.email >/dev/null 2>&1"
                + " || git config user.email 'mk@local';"
                + " echo repositorio-inicializado";
    }

    /** Descartar UM arquivo: destrutivo, sempre confirma antes. */
    public static String discardFileCommand(String root, String path,
                                            boolean untracked) {
        if (untracked) {
            return "cd " + shellQuote(root) + " && rm -f -- "
                    + shellQuote(path) + " && echo descartado";
        }
        return "cd " + shellQuote(root) + " && git checkout HEAD -- "
                + shellQuote(path) + " && echo descartado";
    }

    /** Descartar TUDO: destrutivo, sempre confirma antes. */
    public static String discardAllCommand(String root) {
        return "cd " + shellQuote(root)
                + " && git checkout -- . && git clean -fd && echo descartado";
    }

    public static String installGitCommand() {
        return "pkg install -y git gh && git --version";
    }

    /** Tira o prefixo "codigo de saida N" que a ponte do Termux poe. */
    public static String stripExitPrefix(String out) {
        if (out == null) return "";
        int nl = out.indexOf('\n');
        String first = nl >= 0 ? out.substring(0, nl) : out;
        if (first.startsWith("código de saída")
                || first.startsWith("codigo de saida")) {
            return nl >= 0 ? out.substring(nl + 1) : "";
        }
        return out;
    }

    public static int exitCodeOf(String out) {
        if (out == null) return -1;
        int nl = out.indexOf('\n');
        String first = (nl >= 0 ? out.substring(0, nl) : out).trim();
        String[] parts = first.split("\\s+");
        try {
            return Integer.parseInt(parts[parts.length - 1]);
        } catch (Exception e) {
            return -1;
        }
    }

    /** Parse da saida completa do statusCommand. */
    public static Status parseCombined(String raw) {
        Status st = new Status();
        String out = stripExitPrefix(raw == null ? "" : raw);
        if (out.contains(MARK_NO_GIT)) {
            st.hasGit = false;
            return st;
        }
        if (out.contains(MARK_NOT_REPO) && !out.contains(MARK_STATUS)) {
            st.isRepo = false;
            return st;
        }
        Map<String, String> sections = new LinkedHashMap<>();
        String current = "";
        StringBuilder buf = new StringBuilder();
        for (String line : out.split("\n", -1)) {
            String t = line.trim();
            if (t.startsWith("__CMK_") && t.endsWith("__")) {
                sections.put(current, buf.toString());
                current = t;
                buf = new StringBuilder();
            } else {
                buf.append(line).append('\n');
            }
        }
        sections.put(current, buf.toString());
        st.isRepo = sections.containsKey(MARK_STATUS);
        st.root = firstLine(sections.get(MARK_ROOT));
        st.remote = firstLine(sections.get(MARK_REMOTE));
        parsePorcelain(st, sections.get(MARK_STATUS));
        applyNumstat(st, sections.get(MARK_NUMSTAT));
        applyNumstat(st, sections.get(MARK_NUMSTAT_STAGED));
        parseLog(st, sections.get(MARK_LOG));
        return st;
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        for (String line : s.split("\n")) {
            if (!line.trim().isEmpty()) return line.trim();
        }
        return "";
    }

    /** Parse de `git status --porcelain=v1 -b`. */
    public static void parsePorcelain(Status st, String text) {
        if (text == null) return;
        for (String line : text.split("\n", -1)) {
            if (line.isEmpty()) continue;
            if (line.startsWith("## ")) {
                parseBranchHeader(st, line.substring(3).trim());
                continue;
            }
            if (line.length() < 4) continue;
            Change c = new Change();
            c.code = line.substring(0, 2);
            String path = line.substring(3);
            int arrow = path.indexOf(" -> ");
            if (arrow >= 0) {
                c.origPath = unquote(path.substring(0, arrow));
                path = path.substring(arrow + 4);
            }
            c.path = unquote(path);
            st.changes.add(c);
        }
    }

    private static void parseBranchHeader(Status st, String header) {
        // Formas: "main...origin/main [ahead 1, behind 2]",
        // "main", "No commits yet on main", "HEAD (no branch)".
        String h = header;
        int bracket = h.indexOf('[');
        if (bracket >= 0) {
            String inside = h.substring(bracket + 1).replace("]", "");
            for (String part : inside.split(",")) {
                String p = part.trim();
                if (p.startsWith("ahead ")) {
                    st.ahead = parseIntSafe(p.substring(6));
                } else if (p.startsWith("behind ")) {
                    st.behind = parseIntSafe(p.substring(7));
                }
            }
            h = h.substring(0, bracket).trim();
        }
        if (h.startsWith("No commits yet on ")) {
            st.branch = h.substring("No commits yet on ".length()).trim();
            return;
        }
        int dots = h.indexOf("...");
        if (dots >= 0) {
            st.branch = h.substring(0, dots).trim();
            st.upstream = h.substring(dots + 3).trim();
        } else {
            st.branch = h.trim();
        }
    }

    /** Soma +/- do `git diff --numstat` nas mudancas ja listadas. */
    public static void applyNumstat(Status st, String text) {
        if (text == null) return;
        Map<String, Change> byPath = new LinkedHashMap<>();
        for (Change c : st.changes) byPath.put(c.path, c);
        for (String line : text.split("\n", -1)) {
            String[] parts = line.split("\t", -1);
            if (parts.length < 3) continue;
            String path = parts[2];
            int arrow = path.indexOf(" => ");
            if (arrow >= 0) {
                // Renomeado no numstat: "pasta/{velho => novo}/arquivo"
                path = path.replaceAll("\\{[^}]* => ([^}]*)\\}", "$1")
                        .replace("//", "/");
                if (path.startsWith("/")) path = path.substring(1);
            }
            Change c = byPath.get(unquote(path));
            if (c == null) continue;
            int add = parseIntSafe(parts[0]);
            int del = parseIntSafe(parts[1]);
            if (add >= 0) c.added = (c.added < 0 ? 0 : c.added) + add;
            if (del >= 0) c.deleted = (c.deleted < 0 ? 0 : c.deleted) + del;
        }
    }

    public static void parseLog(Status st, String text) {
        if (text == null) return;
        for (String line : text.split("\n", -1)) {
            if (line.trim().isEmpty()) continue;
            String[] parts = line.split("\u001f", -1);
            if (parts.length >= 2) {
                st.log.add(new String[]{parts[0].trim(), parts[1].trim(),
                        parts.length > 2 ? parts[2].trim() : ""});
            }
        }
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return -1;
        }
    }

    /** Desfaz aspas do git em caminho com espaco/caractere especial. */
    static String unquote(String path) {
        String p = path.trim();
        if (p.length() >= 2 && p.startsWith("\"") && p.endsWith("\"")) {
            p = p.substring(1, p.length() - 1)
                    .replace("\\\"", "\"").replace("\\\\", "\\");
        }
        return p;
    }

    /** Erro de login no push/pull? Devolve explicacao simples ou null. */
    public static String authHelp(String output) {
        if (output == null) return null;
        String o = output.toLowerCase();
        boolean auth = o.contains("authentication failed")
                || o.contains("permission denied (publickey")
                || o.contains("could not read username")
                || o.contains("invalid username or password")
                || o.contains("remote: invalid")
                || (o.contains("403") && o.contains("github"))
                || o.contains("terminal prompts disabled");
        if (!auth) return null;
        return "O GitHub recusou o login. O Code Mobile MK não guarda "
                + "senha nem token: quem entra é o Termux. Abre o "
                + "Termux e roda: gh auth login (escolhe GitHub.com, "
                + "HTTPS e entra pelo navegador). Depois volta aqui e "
                + "toca em Enviar de novo.";
    }

    /** Resumo curto pro painel e pra ferramenta git_status da IA. */
    public static String summary(Status st, String dirName) {
        if (!st.hasGit) {
            return "Git não instalado no Termux ainda.";
        }
        if (!st.isRepo) {
            return "\"" + dirName + "\" ainda não é um repositório Git.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Branch: ").append(st.branch.isEmpty() ? "?" : st.branch);
        if (!st.upstream.isEmpty()) {
            sb.append(" (acompanha ").append(st.upstream).append(")");
        }
        if (st.ahead > 0) sb.append(" · ").append(st.ahead)
                .append(" versão(ões) pra enviar");
        if (st.behind > 0) sb.append(" · ").append(st.behind)
                .append(" pra baixar");
        sb.append('\n');
        if (st.changes.isEmpty()) {
            sb.append("Tudo salvo: nenhuma mudança pendente.");
        } else {
            sb.append(st.changes.size()).append(" arquivo(s) com mudança:");
            for (Change c : st.changes) {
                sb.append('\n').append("- ").append(c.label())
                        .append(": ").append(c.path);
                if (!c.stats().isEmpty()) {
                    sb.append(" (").append(c.stats()).append(")");
                }
            }
        }
        if (!st.log.isEmpty()) {
            sb.append("\nÚltima versão salva: ")
                    .append(st.log.get(0)[0]).append(" ")
                    .append(st.log.get(0)[1]);
        }
        return sb.toString();
    }
}
