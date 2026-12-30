package com.mk.codemobile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Extração segura de ZIP para o workspace.
 * Lógica pura (sem Android) para poder testar na VM com javac.
 * Proteções: zip-slip (canonical path), entradas absolutas/../ puladas,
 * limite de entradas e de tamanho total extraído, cancelamento.
 */
public final class ZipImport {

    public static final int MAX_ENTRIES = 5000;
    public static final long MAX_TOTAL_BYTES = 500L * 1024 * 1024;

    public interface Progress {
        void onProgress(int entriesDone, String currentName);
        boolean cancelled();
    }

    public static final class Result {
        public int files = 0;
        public int dirs = 0;
        public int skipped = 0;
        public long bytes = 0;
        public final List<String> paths = new ArrayList<>();
    }

    private ZipImport() { }

    /** Nome de pasta seguro a partir do nome do ZIP (sem extensão). */
    public static String baseName(String zipName) {
        String name = zipName == null ? "projeto" : zipName.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        String lower = name.toLowerCase();
        for (String ext : new String[]{".zip", ".apk", ".jar", ".aar"}) {
            if (lower.endsWith(ext)) {
                name = name.substring(0, name.length() - ext.length());
                break;
            }
        }
        name = name.replaceAll("[\\\\/:*?\"<>|]", "-").trim();
        while (name.startsWith(".")) name = name.substring(1).trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            name = "projeto";
        }
        return name;
    }

    /**
     * Resolve o arquivo de destino de uma entrada, ou null se a entrada
     * tentar escapar da pasta destino (zip-slip, caminho absoluto, ..).
     */
    public static File safeEntryFile(File destDir, String entryName)
            throws Exception {
        if (entryName == null || entryName.indexOf('\0') >= 0) return null;
        String name = entryName.replace('\\', '/').trim();
        if (name.isEmpty()) return null;
        if (name.startsWith("/") || name.matches("^[A-Za-z]:/.*")) return null;
        String destCanon = destDir.getCanonicalPath();
        File out = new File(destDir, name);
        String outCanon = out.getCanonicalPath();
        if (!outCanon.equals(destCanon)
                && !outCanon.startsWith(destCanon + File.separator)) {
            return null;
        }
        return out;
    }

    public static Result extract(InputStream in, File destDir,
                                 Progress progress) throws Exception {
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw new Exception("Não consegui criar a pasta "
                    + destDir.getName() + ".");
        }
        Result result = new Result();
        byte[] buf = new byte[16384];
        int entries = 0;
        try (ZipInputStream zin = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                entries++;
                if (entries > MAX_ENTRIES) {
                    throw new Exception("ZIP com arquivos demais (limite de "
                            + MAX_ENTRIES + "). Nada foi concluído; "
                            + "a pasta parcial ficou em " + destDir.getName()
                            + " e pode ser excluída em Arquivos.");
                }
                if (progress != null && progress.cancelled()) {
                    throw new Exception("Extração cancelada. A pasta parcial "
                            + "ficou em " + destDir.getName()
                            + " e pode ser excluída em Arquivos.");
                }
                String name = entry.getName();
                File out = safeEntryFile(destDir, name);
                if (out == null) {
                    result.skipped++;
                    zin.closeEntry();
                    continue;
                }
                if (entry.isDirectory() || name.endsWith("/")) {
                    if (out.mkdirs() || out.isDirectory()) result.dirs++;
                    zin.closeEntry();
                    if (progress != null) progress.onProgress(entries, name);
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        result.bytes += n;
                        if (result.bytes > MAX_TOTAL_BYTES) {
                            throw new Exception("ZIP grande demais ao extrair "
                                    + "(limite de 500 MB). A pasta parcial "
                                    + "ficou em " + destDir.getName()
                                    + " e pode ser excluída em Arquivos.");
                        }
                        os.write(buf, 0, n);
                    }
                }
                result.files++;
                result.paths.add(name.replace('\\', '/'));
                zin.closeEntry();
                if (progress != null) progress.onProgress(entries, name);
            }
        }
        if (entries == 0) {
            throw new Exception("Esse arquivo não parece ser um ZIP válido "
                    + "(nenhum arquivo dentro).");
        }
        return result;
    }

    /** Extensões de texto que a IA consegue ler como contexto. */
    public static boolean isTextName(String name) {
        String n = name.toLowerCase();
        String[] exts = {".txt", ".md", ".py", ".js", ".ts", ".jsx", ".tsx",
                ".java", ".kt", ".kts", ".html", ".htm", ".css", ".json",
                ".xml", ".sh", ".c", ".h", ".cpp", ".hpp", ".gradle",
                ".properties", ".yml", ".yaml", ".toml", ".csv", ".gitignore",
                ".php", ".rb", ".go", ".rs", ".swift", ".dart", ".sql",
                ".ini", ".cfg", ".env.example"};
        for (String e : exts) if (n.endsWith(e)) return true;
        String base = n.substring(n.lastIndexOf('/') + 1);
        return base.equals("readme") || base.equals("license")
                || base.equals("makefile") || base.equals("dockerfile")
                || base.equals("gradlew");
    }

    /**
     * Prioridade de leitura para o contexto da IA (menor = lê primeiro):
     * README/manifestos/config, depois código principal, depois o resto.
     */
    public static int priority(String relPath) {
        String p = relPath.toLowerCase().replace('\\', '/');
        String base = p.substring(p.lastIndexOf('/') + 1);
        int depth = p.split("/").length;
        if (base.startsWith("readme")) return 0;
        if (base.equals("androidmanifest.xml") || base.equals("build.gradle")
                || base.equals("settings.gradle") || base.equals("package.json")
                || base.equals("requirements.txt") || base.equals("pubspec.yaml")
                || base.equals("cargo.toml") || base.equals("go.mod")) return 1;
        if (base.startsWith("main.") || base.equals("index.html")
                || base.equals("mainactivity.java")
                || base.equals("mainactivity.kt") || base.equals("app.js")
                || base.equals("app.py") || base.equals("index.js")) return 2;
        if (p.contains("/src/") || p.startsWith("src/")) return 3 + depth;
        if (base.endsWith(".md")) return 4 + depth;
        return 10 + depth;
    }

    /** Pastas que não valem contexto (dependências, build, VCS). */
    public static boolean isNoisePath(String relPath) {
        String p = "/" + relPath.toLowerCase().replace('\\', '/') + "/";
        return p.contains("/node_modules/") || p.contains("/.git/")
                || p.contains("/build/") || p.contains("/.gradle/")
                || p.contains("/__pycache__/") || p.contains("/.idea/")
                || p.contains("/dist/") || p.contains("/target/");
    }
}
