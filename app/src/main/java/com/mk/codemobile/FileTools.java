package com.mk.codemobile;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ferramentas de leitura economicas da IA (1.3.1): read_range e
 * search_in_files. Evitam despejar arquivo inteiro (13 mil linhas)
 * no contexto quando a IA so precisa de um trecho ou de onde algo
 * aparece. Classe pura (java.io) pra testar na VM.
 */
public final class FileTools {
    private FileTools() {}

    public static final int MAX_RANGE_LINES = 400;
    public static final int MAX_RANGE_CHARS = 12000;
    public static final int MAX_SEARCH_HITS = 50;
    static final int MAX_SEARCH_FILES = 2000;
    static final long MAX_SEARCH_FILE_BYTES = 512 * 1024;
    static final int MAX_LINE_CHARS = 200;

    /**
     * Trecho do conteudo com numeros de linha (1-based, inclusivo).
     * Teto de linhas/chars com aviso de truncamento no fim.
     */
    public static String readRange(String content, int startLine,
                                   int endLine) {
        if (content == null) content = "";
        String[] lines = content.split("\n", -1);
        int total = lines.length;
        // Arquivo terminando em \n gera ultima "linha" vazia fantasma.
        if (total > 1 && lines[total - 1].isEmpty()
                && content.endsWith("\n")) {
            total--;
        }
        int start = Math.max(1, startLine);
        int end = endLine <= 0 ? total : Math.min(endLine, total);
        if (start > total) {
            return "(arquivo tem " + total + " linhas; inicio pedido "
                    + startLine + " esta depois do fim)";
        }
        if (end < start) end = start;
        StringBuilder sb = new StringBuilder();
        sb.append("(linhas ").append(start).append("-").append(end)
                .append(" de ").append(total).append(")\n");
        int shown = 0;
        boolean truncated = false;
        for (int i = start; i <= end; i++) {
            String line = i + ": " + lines[i - 1] + "\n";
            if (shown >= MAX_RANGE_LINES
                    || sb.length() + line.length() > MAX_RANGE_CHARS) {
                truncated = true;
                break;
            }
            sb.append(line);
            shown++;
        }
        if (truncated) {
            sb.append("... (truncado no teto de ").append(MAX_RANGE_LINES)
                    .append(" linhas/").append(MAX_RANGE_CHARS)
                    .append(" caracteres; peca um trecho menor)\n");
        }
        return sb.toString();
    }

    /**
     * Busca texto (sem diferenciar maiusculas) nos arquivos de texto
     * do workspace. subPath limita a uma pasta/arquivo relativo;
     * glob simples filtra pelo nome (ex.: *.java). Ignora binarios
     * e pastas .git/build/node_modules/.code-mobile. Retorna
     * "arquivo:linha: trecho" com teto de ocorrencias.
     */
    public static String searchInFiles(File workspace, String query,
                                       String subPath, String glob,
                                       int maxHits) {
        if (query == null || query.trim().isEmpty()) {
            return "search_in_files: faltou o texto da busca (query).";
        }
        int cap = maxHits <= 0 ? MAX_SEARCH_HITS
                : Math.min(maxHits, MAX_SEARCH_HITS);
        File root = workspace;
        if (subPath != null && !subPath.trim().isEmpty()) {
            File sub = new File(workspace, subPath.trim());
            try {
                String canon = sub.getCanonicalPath();
                String wsCanon = workspace.getCanonicalPath();
                if (!canon.equals(wsCanon)
                        && !canon.startsWith(wsCanon + File.separator)) {
                    return "search_in_files: caminho fora do workspace.";
                }
            } catch (Exception e) {
                return "search_in_files: caminho invalido.";
            }
            root = sub;
        }
        if (!root.exists()) {
            return "search_in_files: caminho nao existe: " + subPath;
        }
        List<File> files = new ArrayList<>();
        collect(root, files);
        Collections.sort(files);
        String needle = query.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        int hits = 0;
        int scanned = 0;
        boolean capped = false;
        for (File f : files) {
            if (hits >= cap) { capped = true; break; }
            if (scanned >= MAX_SEARCH_FILES) { capped = true; break; }
            if (glob != null && !glob.trim().isEmpty()
                    && !globMatches(glob.trim(), f.getName())) {
                continue;
            }
            if (f.length() > MAX_SEARCH_FILE_BYTES) continue;
            scanned++;
            String content;
            try {
                content = new String(Files.readAllBytes(f.toPath()),
                        StandardCharsets.UTF_8);
            } catch (Exception e) {
                continue;
            }
            if (content.indexOf('\u0000') >= 0) continue; // binario
            String rel = relPath(workspace, f);
            String[] lines = content.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].toLowerCase(Locale.ROOT).contains(needle)) {
                    String text = lines[i].trim();
                    if (text.length() > MAX_LINE_CHARS) {
                        text = text.substring(0, MAX_LINE_CHARS) + "...";
                    }
                    sb.append(rel).append(':').append(i + 1)
                            .append(": ").append(text).append('\n');
                    hits++;
                    if (hits >= cap) { capped = true; break; }
                }
            }
        }
        if (hits == 0) {
            return "search_in_files \"" + query + "\": nada encontrado em "
                    + scanned + " arquivos de texto do workspace.";
        }
        sb.insert(0, "search_in_files \"" + query + "\": " + hits
                + (hits == 1 ? " ocorrencia" : " ocorrencias")
                + (capped ? " (teto atingido, refine a busca)" : "")
                + "\n");
        return sb.toString();
    }

    /** Plano de substituicao no projeto (1.3.9), sem gravar nada. */
    public static final class ReplacePlan {
        public final Map<File,String> newContents = new LinkedHashMap<>();
        public final Map<File,Integer> counts = new LinkedHashMap<>();
        public int total;
        public String error = "";
        public String summary(File workspace, String query, String replacement) {
            if (!error.isEmpty()) return error;
            StringBuilder sb = new StringBuilder();
            sb.append(total).append(total == 1 ? " ocorrencia" : " ocorrencias")
              .append(" em ").append(counts.size())
              .append(counts.size() == 1 ? " arquivo" : " arquivos")
              .append("\nTrocar \"").append(query).append("\" por \"")
              .append(replacement).append("\":\n");
            for (Map.Entry<File,Integer> e : counts.entrySet()) {
                sb.append("- ").append(relPath(workspace, e.getKey()))
                  .append(": ").append(e.getValue()).append("\n");
            }
            return sb.toString().trim();
        }
    }

    public static ReplacePlan planReplace(File workspace, String query,
            String replacement, String subPath, String glob) {
        ReplacePlan plan = new ReplacePlan();
        if (query == null || query.isEmpty()) {
            plan.error = "replace_in_files: faltou o texto (query)."; return plan;
        }
        if (replacement == null) replacement = "";
        File root = workspace;
        if (subPath != null && !subPath.trim().isEmpty()) {
            File sub = new File(workspace, subPath.trim());
            try {
                String canon = sub.getCanonicalPath();
                String ws = workspace.getCanonicalPath();
                if (!canon.equals(ws) && !canon.startsWith(ws + File.separator)) {
                    plan.error = "replace_in_files: caminho fora do workspace.";
                    return plan;
                }
            } catch (Exception e) {
                plan.error = "replace_in_files: caminho invalido."; return plan;
            }
            root = sub;
        }
        if (!root.exists()) {
            plan.error = "replace_in_files: caminho nao existe: " + subPath;
            return plan;
        }
        List<File> files = new ArrayList<>(); collect(root, files);
        Collections.sort(files);
        int scanned = 0;
        for (File f : files) {
            if (scanned >= MAX_SEARCH_FILES) break;
            if (glob != null && !glob.trim().isEmpty()
                    && !globMatches(glob.trim(), f.getName())) continue;
            if (f.length() > MAX_SEARCH_FILE_BYTES) continue;
            scanned++;
            String content;
            try { content = new String(Files.readAllBytes(f.toPath()),
                    StandardCharsets.UTF_8); }
            catch (Exception e) { continue; }
            if (content.indexOf('\u0000') >= 0) continue;
            int count = 0, at = 0;
            while ((at = content.indexOf(query, at)) >= 0) {
                count++; at += query.length();
                if (plan.total + count > 500) break;
            }
            if (count == 0) continue;
            if (plan.total + count > 500) {
                plan.error = "replace_in_files: mais de 500 ocorrencias; "
                        + "refine com path/glob antes de trocar.";
                plan.newContents.clear(); plan.counts.clear(); plan.total = 0;
                return plan;
            }
            plan.counts.put(f, count);
            plan.newContents.put(f, content.replace(query, replacement));
            plan.total += count;
        }
        if (plan.total == 0) plan.error = "replace_in_files: nada encontrado.";
        return plan;
    }

    /** Aplica plano ja aprovado; escrita atomica por arquivo. */
    public static String applyReplace(File workspace, ReplacePlan plan) {
        int done = 0;
        for (Map.Entry<File,String> e : plan.newContents.entrySet()) {
            File f = e.getKey();
            File tmp = new File(f.getParentFile(), f.getName() + ".cmk-tmp");
            try {
                Files.write(tmp.toPath(), e.getValue()
                        .getBytes(StandardCharsets.UTF_8));
                try {
                    Files.move(tmp.toPath(), f.toPath(),
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception atomicFail) {
                    Files.move(tmp.toPath(), f.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                done++;
            } catch (Exception ex) {
                try { Files.deleteIfExists(tmp.toPath()); } catch (Exception ignored) {}
                return "replace_in_files: gravei " + done + " arquivo(s) e falhei em "
                        + relPath(workspace, f) + ": " + ex.getMessage();
            }
        }
        return "replace_in_files: OK, " + plan.total + " ocorrencias em "
                + done + " arquivo(s).";
    }

    private static void collect(File f, List<File> out) {
        if (f.isFile()) { out.add(f); return; }
        if (!f.isDirectory()) return;
        String name = f.getName();
        if (name.equals(".git") || name.equals("build")
                || name.equals("node_modules")
                || name.equals(".code-mobile")) {
            return;
        }
        File[] kids = f.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (out.size() >= MAX_SEARCH_FILES * 2) return;
            collect(k, out);
        }
    }

    /** Glob simples sobre o nome: * e ? apenas. */
    static boolean globMatches(String glob, String name) {
        String g = glob.toLowerCase(Locale.ROOT);
        String n = name.toLowerCase(Locale.ROOT);
        StringBuilder rx = new StringBuilder();
        for (int i = 0; i < g.length(); i++) {
            char c = g.charAt(i);
            if (c == '*') rx.append(".*");
            else if (c == '?') rx.append('.');
            else rx.append(java.util.regex.Pattern.quote(
                    String.valueOf(c)));
        }
        return n.matches(rx.toString());
    }

    private static String relPath(File workspace, File f) {
        String base = workspace.getAbsolutePath();
        String p = f.getAbsolutePath();
        return p.startsWith(base)
                ? p.substring(base.length()).replaceFirst("^/", "")
                : p;
    }
}
