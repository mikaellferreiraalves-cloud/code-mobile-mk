package com.mk.codemobile;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Agent Skills do Code Mobile MK: instrucoes reutilizaveis (SKILL.md) que o
 * Copiloto segue quando a skill esta ativa.
 * Fontes: Biblioteca (assets/skills), Workspace (.kiro/skills,
 * .code-mobile/skills, skills/ dentro do workspace e de projetos) e
 * Importada (arquivos .md/.zip importados pelo usuario).
 */
public final class Skills {
    private Skills() {}

    public static final String SRC_BIBLIOTECA = "Biblioteca";
    public static final String SRC_WORKSPACE = "Workspace";
    public static final String SRC_IMPORTADA = "Importada";

    public static final String[] CATEGORY_ORDER = {
            "ANDROID E APK", "GAMES", "3D GRAPHICS", "MULTIPLAYER NETWORKING",
            "FRONT END", "UI UX", "WEB APPS", "STYLING CSS", "MD",
            "PROMPT ENGINEERING", "TECHNICAL WRITING", "WORKFLOWS", "SNIPPETS",
            "CORE SKILLS", "BOILERPLATES", "TROUBLESHOOTING",
            "TERMUX E TERMINAL", "TESTES"
    };

    /** Ativas na primeira abertura (espelha o "3 ativas" do video). */
    public static final String[] DEFAULT_ACTIVE = {
            "biblioteca:ui-ux-padrao-mk",
            "biblioteca:debugging-causa-raiz",
            "biblioteca:android-apk-build"
    };

    public static class Skill {
        public String id;          // fonte:slug-ou-caminho
        public String name;
        public String category;
        public String description;
        public String keywords = "";
        public String body = "";   // instrucoes (sem frontmatter)
        public String source;
        public File file;          // null para Biblioteca

        public int tokenEstimate() {
            return Math.max(1, (name.length() + description.length()
                    + body.length()) / 4);
        }

        public String toMarkdown() {
            return "---\nname: " + name + "\ncategory: " + category
                    + "\ndescription: " + description
                    + (keywords == null || keywords.isEmpty() ? ""
                            : "\nkeywords: " + keywords)
                    + "\n---\n\n" + body.trim() + "\n";
        }
    }

    // ------------------------------------------------------------------ carga
    public static List<Skill> loadAll(Context ctx, File workspace, File importedDir) {
        List<Skill> out = new ArrayList<>();
        loadLibrary(ctx, out);
        loadWorkspace(workspace, out);
        loadImported(importedDir, out);
        Collections.sort(out, new Comparator<Skill>() {
            @Override public int compare(Skill a, Skill b) {
                int ca = categoryIndex(a.category), cb = categoryIndex(b.category);
                if (ca != cb) return ca - cb;
                int c = a.category.compareToIgnoreCase(b.category);
                if (c != 0) return c;
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return out;
    }

    public static int categoryIndex(String cat) {
        for (int i = 0; i < CATEGORY_ORDER.length; i++) {
            if (CATEGORY_ORDER[i].equalsIgnoreCase(cat)) return i;
        }
        return CATEGORY_ORDER.length;
    }

    private static void loadLibrary(Context ctx, List<Skill> out) {
        try {
            String[] names = ctx.getAssets().list("skills");
            if (names == null) return;
            Arrays.sort(names);
            for (String n : names) {
                if (!n.endsWith(".md")) continue;
                try (InputStream in = ctx.getAssets().open("skills/" + n)) {
                    String text = new String(readAll(in), StandardCharsets.UTF_8);
                    String slug = n.substring(0, n.length() - 3);
                    out.add(parse(text, SRC_BIBLIOTECA,
                            "biblioteca:" + slug, null, slug));
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
    }

    private static void loadWorkspace(File workspace, List<Skill> out) {
        if (workspace == null || !workspace.isDirectory()) return;
        List<File> roots = new ArrayList<>();
        collectSkillRoots(workspace, 0, roots);
        for (File root : roots) {
            List<File> files = new ArrayList<>();
            collectMarkdown(root, 0, files);
            for (File f : files) {
                try {
                    String text = new String(readAll(new FileInputStream(f)),
                            StandardCharsets.UTF_8);
                    String rel = workspace.getAbsolutePath();
                    String path = f.getAbsolutePath();
                    String id = "workspace:" + (path.startsWith(rel)
                            ? path.substring(rel.length()) : path);
                    out.add(parse(text, SRC_WORKSPACE, id, f,
                            baseName(f.getName())));
                } catch (Exception ignored) { }
            }
        }
    }

    /** Pastas de skills no workspace e em projetos (ate 2 niveis). */
    private static void collectSkillRoots(File dir, int depth, List<File> out) {
        if (depth > 2) return;
        String[] subs = {".kiro/skills", ".code-mobile/skills", "skills"};
        for (String s : subs) {
            File f = new File(dir, s);
            if (f.isDirectory() && !out.contains(f)) out.add(f);
        }
        if (depth == 2) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isDirectory() && !k.getName().startsWith(".")
                    && !"testes".equals(k.getName())
                    && !"output".equals(k.getName())) {
                collectSkillRoots(k, depth + 1, out);
            }
        }
    }

    private static void collectMarkdown(File dir, int depth, List<File> out) {
        if (depth > 3 || out.size() > 300) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        Arrays.sort(kids, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File k : kids) {
            if (k.isDirectory()) {
                collectMarkdown(k, depth + 1, out);
            } else {
                String n = k.getName().toLowerCase();
                if ((n.endsWith(".md") || n.endsWith(".txt"))
                        && k.length() <= 256 * 1024) {
                    out.add(k);
                }
            }
        }
    }

    private static void loadImported(File dir, List<Skill> out) {
        if (dir == null || !dir.isDirectory()) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        Arrays.sort(kids, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File f : kids) {
            if (!f.isFile()) continue;
            String n = f.getName().toLowerCase();
            if (!n.endsWith(".md") && !n.endsWith(".txt")) continue;
            try {
                String text = new String(readAll(new FileInputStream(f)),
                        StandardCharsets.UTF_8);
                out.add(parse(text, SRC_IMPORTADA,
                        "importada:" + f.getName(), f, baseName(f.getName())));
            } catch (Exception ignored) { }
        }
    }

    // ------------------------------------------------------------------ parse
    /**
     * Le frontmatter simples (name/category/description/keywords entre ---).
     * Sem frontmatter: nome do primeiro titulo #, descricao do primeiro
     * paragrafo, categoria WORKSPACE/IMPORTADAS conforme a fonte.
     */
    public static Skill parse(String text, String source, String id,
                              File file, String fallbackName) {
        Skill s = new Skill();
        s.id = id;
        s.source = source;
        s.file = file;
        s.name = prettify(fallbackName);
        s.category = SRC_WORKSPACE.equals(source) ? "WORKSPACE"
                : SRC_IMPORTADA.equals(source) ? "IMPORTADAS" : "CORE SKILLS";
        s.description = "";
        String body = text == null ? "" : text;
        String trimmed = body.trim();
        if (trimmed.startsWith("---")) {
            int end = trimmed.indexOf("\n---", 3);
            if (end > 0) {
                String fm = trimmed.substring(3, end);
                for (String line : fm.split("\n")) {
                    int colon = line.indexOf(':');
                    if (colon < 0) continue;
                    String key = line.substring(0, colon).trim().toLowerCase();
                    String val = line.substring(colon + 1).trim()
                            .replaceAll("^\"|\"$", "");
                    if (val.isEmpty()) continue;
                    switch (key) {
                        case "name": s.name = val; break;
                        case "category": s.category = val.toUpperCase(); break;
                        case "description": s.description = val; break;
                        case "keywords": s.keywords = val; break;
                        default: break;
                    }
                }
                body = trimmed.substring(end + 4).trim();
            }
        }
        s.body = body;
        if (s.description.isEmpty() || s.name.isEmpty()) {
            for (String line : body.split("\n")) {
                String l = line.trim();
                if (l.isEmpty()) continue;
                if (l.startsWith("#")) {
                    if (s.name.isEmpty() || s.name.equals(prettify(fallbackName))) {
                        String t = l.replaceAll("^#+\\s*", "").trim();
                        if (!t.isEmpty()) s.name = t;
                    }
                    continue;
                }
                if (s.description.isEmpty()) {
                    s.description = l.length() > 160
                            ? l.substring(0, 160) + "..." : l;
                    break;
                }
            }
        }
        if (s.description.isEmpty()) s.description = "Skill " + source.toLowerCase() + ".";
        if (s.keywords == null) s.keywords = "";
        return s;
    }

    private static String baseName(String fileName) {
        String n = fileName;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        if ("SKILL".equalsIgnoreCase(n)) return "skill";
        return n;
    }

    private static String prettify(String slug) {
        if (slug == null || slug.isEmpty()) return "Skill";
        String t = slug.replace('-', ' ').replace('_', ' ').trim();
        if (t.isEmpty()) return "Skill";
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    public static String slugify(String name) {
        String n = normalize(name).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return n.isEmpty() ? "skill" : n;
    }

    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return n.toLowerCase();
    }

    /**
     * Pontuacao de relevancia da skill para um pedido do usuario.
     * Palavra-chave inteira vale mais que nome/categoria/descricao.
     */
    public static int matchScore(Skill s, String query) {
        String q = " " + normalize(query).replaceAll("[^a-z0-9]+", " ") + " ";
        int score = 0;
        for (String kw : normalize(s.keywords).split("[^a-z0-9]+")) {
            if (kw.length() >= 3 && q.contains(" " + kw + " ")) score += 3;
        }
        for (String w : normalize(s.name).split("[^a-z0-9]+")) {
            if (w.length() >= 4 && q.contains(" " + w + " ")) score += 2;
        }
        for (String w : normalize(s.category).split("[^a-z0-9]+")) {
            if (w.length() >= 4 && q.contains(" " + w + " ")) score += 1;
        }
        return score;
    }

    public static boolean matchesFilter(Skill s, String filter) {
        if (filter == null || filter.trim().isEmpty()) return true;
        String f = normalize(filter.trim());
        return normalize(s.name).contains(f)
                || normalize(s.description).contains(f)
                || normalize(s.category).contains(f)
                || normalize(s.keywords).contains(f)
                || normalize(s.source).contains(f);
    }

    private static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }
}
