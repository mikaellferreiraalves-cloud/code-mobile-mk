package com.mk.codemobile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Backup e restauracao completos do Code Mobile MK (1.4.0).
 *
 * Logica pura (sem Android) para testar na VM com javac: manifesto,
 * filtro de segredos, validacao de caminhos, plano de restauracao e a
 * extracao segura. A MainActivity so cuida de tela, SAF, compartilhar,
 * Downloads, mescla de conversas (SessionSync) e aplicar preferencias.
 *
 * Formato do ZIP:
 *   backup-manifest.json                  formato/versao/data/contagens
 *   workspace/<caminho>                   projetos e arquivos do workspace
 *   skills/importadas/<nome>.md           skills importadas (pasta privada)
 *   skills/workspace-code-mobile/<resto>  skills criadas no app
 *                                         (workspace/.code-mobile/skills)
 *   skills/projeto-code-mobile/<prefixo>/__skills__/<resto>
 *                                         skills de projeto em
 *                                         <prefixo>/.code-mobile/skills
 *   conversas/sessoes.json                sessoes locais do app
 *   conversas/sessoes-compartilhadas.json arquivo compartilhado app/site
 *   configuracoes.json                    preferencias NAO secretas
 *
 * Nunca entra: chave de API, token do Copilot, PIN/senha, keystore,
 * .env e afins, nem a pasta interna .code-mobile (alem das skills do
 * usuario, que vao na secao skills/, e das sessoes, em conversas/).
 * Pastas regeneraveis (.git, node_modules, build...) tambem ficam fora
 * e sao contadas para a tela avisar.
 *
 * Restauracao nunca sobrescreve: arquivo igual e pulado, arquivo
 * diferente vai para workspace/restaurado-<data>/<caminho>, skill
 * diferente e renomeada. Conversas sao mescladas pela MainActivity
 * com SessionSync (sem apagar as atuais).
 */
public final class BackupTools {
    private BackupTools() { }

    public static final String FORMAT = "code-mobile-mk-backup";
    public static final int FORMAT_VERSION = 1;

    public static final String MANIFEST = "backup-manifest.json";
    public static final String CONFIG = "configuracoes.json";
    public static final String SESSIONS_LOCAL = "conversas/sessoes.json";
    public static final String SESSIONS_SHARED =
            "conversas/sessoes-compartilhadas.json";
    public static final String PREFIX_WORKSPACE = "workspace/";
    public static final String PREFIX_SKILLS_IMPORTED = "skills/importadas/";
    public static final String PREFIX_SKILLS_WORKSPACE =
            "skills/workspace-code-mobile/";
    public static final String PREFIX_SKILLS_PROJECT =
            "skills/projeto-code-mobile/";

    public static final long MAX_MANIFEST_BYTES = 64L * 1024;
    public static final long MAX_CONFIG_BYTES = 256L * 1024;
    public static final long MAX_SESSIONS_BYTES = 64L * 1024 * 1024;
    public static final long MAX_SKILL_BYTES = 1024L * 1024;

    /** Limites contra zip-bomb (testes usam limites pequenos). */
    public static final class Limits {
        public int maxEntries = 30000;
        public long maxTotalBytes = 4L * 1024 * 1024 * 1024;
        public long maxEntryBytes = 2L * 1024 * 1024 * 1024;
        public Limits() { }
        public Limits(int entries, long total, long entry) {
            maxEntries = entries;
            maxTotalBytes = total;
            maxEntryBytes = entry;
        }
    }

    // ------------------------------------------------------------ manifesto
    public static final class Manifest {
        public int formatVersion = 0;
        public String appVersion = "";
        public long createdAt = 0;
        public int projects = 0;
        public int projectFiles = 0;
        public int conversations = 0;
        public int skills = 0;
        public int settings = 0;
        public long totalBytes = 0;
        /** Nao vazio = manifesto invalido (motivo em PT-BR). */
        public String error = "";
        public boolean ok() { return error == null || error.isEmpty(); }
    }

    public static String buildManifestJson(Manifest m) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("format", FORMAT);
        map.put("formatVersion", (long) FORMAT_VERSION);
        map.put("appVersion", m.appVersion == null ? "" : m.appVersion);
        map.put("createdAt", m.createdAt);
        map.put("projects", (long) m.projects);
        map.put("projectFiles", (long) m.projectFiles);
        map.put("conversations", (long) m.conversations);
        map.put("skills", (long) m.skills);
        map.put("settings", (long) m.settings);
        map.put("totalBytes", m.totalBytes);
        return writeJsonObject(map);
    }

    /** Valida formato/versao/data; contagens sao so informativas. */
    public static Manifest parseManifest(String json) {
        Manifest m = new Manifest();
        Map<String, Object> map;
        try {
            map = parseJsonObject(json);
        } catch (Exception e) {
            m.error = "O manifesto do backup está ilegível.";
            return m;
        }
        if (!FORMAT.equals(asString(map.get("format")))) {
            m.error = "Esse ZIP não é um backup do Code Mobile MK.";
            return m;
        }
        m.formatVersion = (int) asLong(map.get("formatVersion"), 0);
        if (m.formatVersion < 1) {
            m.error = "Backup sem versão de formato válida.";
            return m;
        }
        if (m.formatVersion > FORMAT_VERSION) {
            m.error = "Esse backup é de uma versão mais nova do app "
                    + "(formato " + m.formatVersion + "). Atualize o "
                    + "Code Mobile MK para restaurar.";
            return m;
        }
        m.appVersion = asString(map.get("appVersion"));
        m.createdAt = asLong(map.get("createdAt"), 0);
        if (m.createdAt <= 0) {
            m.error = "Backup sem data válida no manifesto.";
            return m;
        }
        m.projects = (int) Math.max(0, asLong(map.get("projects"), 0));
        m.projectFiles = (int) Math.max(0,
                asLong(map.get("projectFiles"), 0));
        m.conversations = (int) Math.max(0,
                asLong(map.get("conversations"), 0));
        m.skills = (int) Math.max(0, asLong(map.get("skills"), 0));
        m.settings = (int) Math.max(0, asLong(map.get("settings"), 0));
        m.totalBytes = Math.max(0, asLong(map.get("totalBytes"), 0));
        return m;
    }

    // ------------------------------------------------------- filtro segredos
    /**
     * Arquivo de chave/segredo pelo caminho (relativo, com /). Vale na
     * exportacao (fica fora) e na restauracao (recusado mesmo se vier
     * dentro de um ZIP montado a mao).
     */
    public static boolean isSecretPath(String relPath) {
        if (relPath == null) return true;
        String p = relPath.replace('\\', '/').toLowerCase(Locale.ROOT);
        String[] segs = p.split("/");
        for (String s : segs) {
            if (s.equals(".ssh") || s.equals(".gnupg") || s.equals(".aws")) {
                return true;
            }
        }
        String base = segs.length == 0 ? p : segs[segs.length - 1];
        // Chave publica SSH nao e segredo; outro ".pub" segue a regra.
        if (base.endsWith(".pub") && (base.startsWith("id_rsa")
                || base.startsWith("id_ed25519")
                || base.startsWith("id_ecdsa")
                || base.startsWith("id_dsa"))) return false;
        if (base.equals(".env") || (base.startsWith(".env.")
                && !base.equals(".env.example")
                && !base.equals(".env.sample")
                && !base.equals(".env.template"))) return true;
        String[] exts = {".jks", ".keystore", ".p12", ".pfx", ".pem",
                ".key", ".ppk", ".kdbx"};
        for (String e : exts) if (base.endsWith(e)) return true;
        String[] exact = {".netrc", ".npmrc", ".pypirc", "credentials",
                "credentials.json", "google-services.json",
                "local.properties", "keystore.properties",
                ".git-credentials", "id_rsa", "id_ed25519", "id_ecdsa",
                "id_dsa"};
        for (String e : exact) if (base.equals(e)) return true;
        if (base.startsWith("id_rsa.") || base.startsWith("id_ed25519.")
                || base.startsWith("id_ecdsa.")
                || base.startsWith("id_dsa.")) return true;
        if (base.startsWith("service-account") && base.endsWith(".json")) {
            return true;
        }
        // Palavra de segredo como trecho do nome (separado por - _ .):
        // "minhas-senhas.txt", "api_key.txt", "token.txt" ficam fora;
        // "tokenizer.py" e "secretaria.md" nao.
        String stem = base;
        int dot = stem.lastIndexOf('.');
        if (dot > 0) stem = stem.substring(0, dot);
        String[] words = {"secret", "secrets", "segredo", "segredos",
                "password", "passwords", "senha", "senhas", "passwd",
                "apikey", "api-key", "api_key", "token", "tokens",
                "keystore", "private-key", "private_key", "privatekey",
                "credential", "credentials", "credencial", "credenciais"};
        for (String w : words) {
            if (stem.equals(w) || stem.startsWith(w + "-")
                    || stem.startsWith(w + "_")
                    || stem.endsWith("-" + w) || stem.endsWith("_" + w)
                    || stem.contains("-" + w + "-")
                    || stem.contains("_" + w + "_")
                    || stem.contains("-" + w + "_")
                    || stem.contains("_" + w + "-")) {
                return true;
            }
        }
        return false;
    }

    /** Pasta regeneravel que nao vale backup (contada e avisada). */
    public static boolean isNoiseDir(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return n.equals(".git") || n.equals("node_modules")
                || n.equals(".gradle") || n.equals("__pycache__")
                || n.equals(".venv") || n.equals("venv")
                || n.equals("build") || n.equals("target")
                || n.equals(".next") || n.equals(".turbo");
    }

    /** Backup gerado pelo app (nao entra dentro de outro backup). */
    public static boolean isBackupZipName(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return n.startsWith("code-mobile-mk-backup-") && n.endsWith(".zip");
    }

    public static String backupFileName(long whenMillis) {
        return "code-mobile-mk-backup-" + stamp(whenMillis) + ".zip";
    }

    public static String restoreFolderName(long whenMillis) {
        return "restaurado-" + stamp(whenMillis);
    }

    private static String stamp(long whenMillis) {
        return new SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US)
                .format(new Date(whenMillis));
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format(Locale.US, "%.1f MB",
                    bytes / (1024.0 * 1024));
        }
        return String.format(Locale.US, "%.2f GB",
                bytes / (1024.0 * 1024 * 1024));
    }

    // ---------------------------------------------------------- preferencias
    // Somente estas chaves podem ir/voltar. Fora de proposito: chaves de
    // API cifradas (apiKeyEnc*), token do Copilot, conversas (vao na
    // secao propria), caches de modelos e as permissoes da IA
    // (autoApprove/permitAll/autonomy): restaurar um backup nunca liga
    // "permitir tudo" sozinho.
    private static final Set<String> PREF_STRINGS = new HashSet<>(
            Arrays.asList("provider", "model", "model_gemini",
                    "model_openrouter", "model_copilot", "model_custom",
                    "baseUrl", "writeSpeed", "typeSpeed", "aiMode",
                    "githubClientId", "githubLogin"));
    private static final Set<String> PREF_BOOLEANS = new HashSet<>(
            Arrays.asList("freeOnly", "autosave", "wrap", "showHidden",
                    "completionOn"));
    private static final Set<String> PREF_NUMBERS = new HashSet<>(
            Arrays.asList("fontSize", "pricePer1M"));
    private static final String PREF_SET = "activeSkills";

    public static boolean isAllowedPrefKey(String key) {
        return key != null && (PREF_STRINGS.contains(key)
                || PREF_BOOLEANS.contains(key)
                || PREF_NUMBERS.contains(key) || PREF_SET.equals(key));
    }

    /** Chave com cara de segredo (defesa extra alem da lista permitida). */
    public static boolean isSecretPrefKey(String key) {
        if (key == null) return true;
        String k = key.toLowerCase(Locale.ROOT);
        return k.contains("apikey") || k.contains("api_key")
                || k.contains("token") || k.contains("secret")
                || k.contains("password") || k.contains("senha")
                || k.contains("credential") || k.endsWith("pin")
                || k.contains("_pin") || k.contains("auth");
    }

    /**
     * Filtra e valida preferencias (exportacao e restauracao usam a
     * mesma regra). Valor fora do esperado e descartado, nao quebra.
     */
    public static Map<String, Object> filterSettings(
            Map<String, ?> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw == null) return out;
        List<String> keys = new ArrayList<>(raw.keySet());
        Collections.sort(keys);
        for (String key : keys) {
            if (!isAllowedPrefKey(key) || isSecretPrefKey(key)) continue;
            Object v = raw.get(key);
            if (v == null) continue;
            if (PREF_STRINGS.contains(key)) {
                if (!(v instanceof String)) continue;
                String s = ((String) v).trim();
                if (s.isEmpty() || s.length() > 512) continue;
                if (!validPrefString(key, s)) continue;
                out.put(key, s);
            } else if (PREF_BOOLEANS.contains(key)) {
                if (v instanceof Boolean) out.put(key, v);
            } else if (PREF_NUMBERS.contains(key)) {
                if (!(v instanceof Number)) continue;
                double d = ((Number) v).doubleValue();
                if (Double.isNaN(d) || Double.isInfinite(d)) continue;
                if ("fontSize".equals(key)) {
                    d = Math.max(10, Math.min(24, d));
                } else if (d < 0 || d > 100000) continue;
                out.put(key, d);
            } else if (PREF_SET.equals(key)) {
                if (!(v instanceof Collection)) continue;
                List<String> list = new ArrayList<>();
                for (Object o : (Collection<?>) v) {
                    if (o instanceof String) {
                        String s = ((String) o).trim();
                        if (!s.isEmpty() && s.length() <= 256
                                && !list.contains(s)) list.add(s);
                    }
                    if (list.size() >= 200) break;
                }
                Collections.sort(list);
                out.put(key, list);
            }
        }
        return out;
    }

    private static boolean validPrefString(String key, String s) {
        switch (key) {
            case "provider":
                return s.equals("Gemini") || s.equals("OpenRouter")
                        || s.equals("OpenAI-compatível")
                        || s.equals("GitHub Copilot");
            case "aiMode":
                return s.equals("perguntar") || s.equals("editar")
                        || s.equals("agente");
            case "writeSpeed":
            case "typeSpeed":
                return s.equals("lento") || s.equals("normal")
                        || s.equals("rapido") || s.equals("instantaneo");
            case "baseUrl":
                return s.startsWith("https://") || s.startsWith("http://");
            default:
                return true;
        }
    }

    public static String settingsToJson(Map<String, Object> settings) {
        return writeJsonObject(filterSettings(settings));
    }

    /** Le configuracoes.json ja filtrando/validando de novo. */
    public static Map<String, Object> parseSettings(String json)
            throws Exception {
        return filterSettings(parseJsonObject(json));
    }

    // ------------------------------------------------------------ exportacao
    public static final class EntrySource {
        public File file;
        public String zipPath;
        public long size;
        EntrySource(File f, String z) {
            file = f;
            zipPath = z;
            size = f == null ? 0 : f.length();
        }
    }

    public static final class WorkspaceScan {
        public int projects = 0;       // pastas de topo do workspace
        public int looseFiles = 0;     // arquivos soltos na raiz
        public int files = 0;          // arquivos de projeto incluidos
        public long bytes = 0;
        public int skillsImported = 0;
        public int skillsWorkspace = 0;
        public long skillsBytes = 0;
        public int skippedSecret = 0;
        public int skippedNoise = 0;   // pastas regeneraveis (conta a pasta)
        public int skippedInternal = 0;
        public int skippedOther = 0;   // symlink, backup antigo, ilegivel
        public final List<EntrySource> entries = new ArrayList<>();
        public final List<String> dirs = new ArrayList<>();
        public int totalFiles() {
            return files + skillsImported + skillsWorkspace;
        }
        public long totalBytes() { return bytes + skillsBytes; }
    }

    /** Varre workspace + skills importadas sem gravar nada. */
    public static WorkspaceScan scanWorkspace(File workspace,
                                              File importedSkillsDir) {
        WorkspaceScan scan = new WorkspaceScan();
        if (workspace != null && workspace.isDirectory()) {
            File[] kids = workspace.listFiles();
            if (kids != null) {
                Arrays.sort(kids, (a, b) -> a.getName()
                        .compareToIgnoreCase(b.getName()));
                for (File k : kids) {
                    if (k.isDirectory() && !Files.isSymbolicLink(k.toPath())
                            && !isNoiseDir(k.getName())
                            && !k.getName().equals(".code-mobile")) {
                        scan.projects++;
                    } else if (k.isFile()
                            && !Files.isSymbolicLink(k.toPath())) {
                        scan.looseFiles++;
                    }
                }
            }
            collectWorkspace(workspace, "", scan);
        }
        if (importedSkillsDir != null && importedSkillsDir.isDirectory()) {
            File[] kids = importedSkillsDir.listFiles();
            if (kids != null) {
                Arrays.sort(kids, (a, b) -> a.getName()
                        .compareToIgnoreCase(b.getName()));
                for (File k : kids) {
                    if (!k.isFile() || Files.isSymbolicLink(k.toPath())) {
                        continue;
                    }
                    String n = k.getName().toLowerCase(Locale.ROOT);
                    if (!n.endsWith(".md") && !n.endsWith(".txt")) continue;
                    if (isSecretPath(k.getName())) {
                        scan.skippedSecret++;
                        continue;
                    }
                    scan.entries.add(new EntrySource(k,
                            PREFIX_SKILLS_IMPORTED + k.getName()));
                    scan.skillsImported++;
                    scan.skillsBytes += k.length();
                }
            }
        }
        return scan;
    }

    private static void collectWorkspace(File dir, String rel,
                                         WorkspaceScan scan) {
        File[] kids = dir.listFiles();
        if (kids == null) {
            scan.skippedOther++;
            return;
        }
        Arrays.sort(kids, (a, b) -> a.getName()
                .compareToIgnoreCase(b.getName()));
        for (File k : kids) {
            String name = k.getName();
            String childRel = rel.isEmpty() ? name : rel + "/" + name;
            if (Files.isSymbolicLink(k.toPath())) {
                scan.skippedOther++;
                continue;
            }
            if (k.isDirectory()) {
                if (isNoiseDir(name)) {
                    scan.skippedNoise++;
                    continue;
                }
                if (name.equals(".code-mobile")) {
                    // Interno fica fora; so as skills do usuario entram,
                    // na secao skills/ (nunca o caminho interno).
                    File skillsDir = new File(k, "skills");
                    if (skillsDir.isDirectory()
                            && !Files.isSymbolicLink(skillsDir.toPath())) {
                        String prefix = rel.isEmpty()
                                ? PREFIX_SKILLS_WORKSPACE
                                : PREFIX_SKILLS_PROJECT + rel + "/__skills__/";
                        collectSkills(skillsDir, "", prefix, scan);
                    }
                    scan.skippedInternal++;
                    continue;
                }
                scan.dirs.add(PREFIX_WORKSPACE + childRel + "/");
                collectWorkspace(k, childRel, scan);
            } else if (k.isFile()) {
                if (isBackupZipName(name)) {
                    scan.skippedOther++;
                    continue;
                }
                if (isSecretPath(childRel)) {
                    scan.skippedSecret++;
                    continue;
                }
                if (!k.canRead()) {
                    scan.skippedOther++;
                    continue;
                }
                scan.entries.add(new EntrySource(k,
                        PREFIX_WORKSPACE + childRel));
                scan.files++;
                scan.bytes += k.length();
            } else {
                scan.skippedOther++;
            }
        }
    }

    private static void collectSkills(File dir, String rel, String prefix,
                                      WorkspaceScan scan) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        Arrays.sort(kids, (a, b) -> a.getName()
                .compareToIgnoreCase(b.getName()));
        for (File k : kids) {
            if (Files.isSymbolicLink(k.toPath())) {
                scan.skippedOther++;
                continue;
            }
            String childRel = rel.isEmpty() ? k.getName()
                    : rel + "/" + k.getName();
            if (k.isDirectory()) {
                collectSkills(k, childRel, prefix, scan);
            } else if (k.isFile()) {
                String n = k.getName().toLowerCase(Locale.ROOT);
                if (!n.endsWith(".md") && !n.endsWith(".txt")) {
                    scan.skippedOther++;
                    continue;
                }
                if (isSecretPath(childRel)) {
                    scan.skippedSecret++;
                    continue;
                }
                scan.entries.add(new EntrySource(k, prefix + childRel));
                scan.skillsWorkspace++;
                scan.skillsBytes += k.length();
            }
        }
    }

    public static final class ExportInput {
        public File workspace;
        public File importedSkillsDir;
        public byte[] sessionsLocal;
        public byte[] sessionsShared;
        public Map<String, ?> settings;
        public String appVersion = "";
        public long createdAt;
        public int conversations;
    }

    public static final class ExportResult {
        public int projects;
        public int files;
        public int skills;
        public int conversations;
        public int settings;
        public long bytes;          // soma sem compactar
        public int skippedSecret;
        public int skippedNoise;
        public int skippedInternal;
        public int skippedOther;
    }

    /**
     * Gera o ZIP do backup. Recusa (excecao em PT-BR) se passar dos
     * limites, para nunca gerar um backup que a restauracao recusaria.
     */
    public static ExportResult exportZip(OutputStream out,
                                         ExportInput in, Limits limits)
            throws Exception {
        if (limits == null) limits = new Limits();
        WorkspaceScan scan = scanWorkspace(in.workspace,
                in.importedSkillsDir);
        Map<String, Object> settings = filterSettings(in.settings);
        byte[] config = settingsToJson(settings)
                .getBytes(StandardCharsets.UTF_8);
        long total = scan.totalBytes() + config.length
                + len(in.sessionsLocal) + len(in.sessionsShared);
        int entries = scan.entries.size() + scan.dirs.size() + 2
                + (in.sessionsLocal != null ? 1 : 0)
                + (in.sessionsShared != null ? 1 : 0);
        if (entries > limits.maxEntries) {
            throw new Exception("Arquivos demais para um backup ("
                    + entries + ", limite de " + limits.maxEntries
                    + "). Apague pastas grandes do workspace e tente "
                    + "de novo.");
        }
        if (total > limits.maxTotalBytes) {
            throw new Exception("Workspace grande demais para um backup ("
                    + formatBytes(total) + ", limite de "
                    + formatBytes(limits.maxTotalBytes) + "). Apague "
                    + "arquivos grandes e tente de novo.");
        }
        for (EntrySource e : scan.entries) {
            if (e.size > limits.maxEntryBytes) {
                throw new Exception("Arquivo grande demais para o backup: "
                        + e.zipPath + " (" + formatBytes(e.size)
                        + ", limite de " + formatBytes(limits.maxEntryBytes)
                        + " por arquivo).");
            }
        }

        ExportResult r = new ExportResult();
        r.projects = scan.projects;
        r.files = scan.files;
        r.skills = scan.skillsImported + scan.skillsWorkspace;
        r.conversations = Math.max(0, in.conversations);
        r.settings = settings.size();
        r.bytes = total;
        r.skippedSecret = scan.skippedSecret;
        r.skippedNoise = scan.skippedNoise;
        r.skippedInternal = scan.skippedInternal;
        r.skippedOther = scan.skippedOther;

        Manifest m = new Manifest();
        m.appVersion = in.appVersion;
        m.createdAt = in.createdAt;
        m.projects = r.projects;
        m.projectFiles = r.files;
        m.conversations = r.conversations;
        m.skills = r.skills;
        m.settings = r.settings;
        m.totalBytes = total;

        ZipOutputStream zos = new ZipOutputStream(out);
        writeEntry(zos, MANIFEST,
                buildManifestJson(m).getBytes(StandardCharsets.UTF_8));
        writeEntry(zos, CONFIG, config);
        if (in.sessionsLocal != null) {
            writeEntry(zos, SESSIONS_LOCAL, in.sessionsLocal);
        }
        if (in.sessionsShared != null) {
            writeEntry(zos, SESSIONS_SHARED, in.sessionsShared);
        }
        for (String d : scan.dirs) {
            zos.putNextEntry(new ZipEntry(d));
            zos.closeEntry();
        }
        byte[] buf = new byte[16384];
        for (EntrySource e : scan.entries) {
            // O arquivo pode ter mudado desde a varredura: reler o
            // tamanho e nunca gravar segredo que apareceu no meio.
            String rel = e.zipPath.startsWith(PREFIX_WORKSPACE)
                    ? e.zipPath.substring(PREFIX_WORKSPACE.length())
                    : e.zipPath;
            if (isSecretPath(rel)) continue;
            zos.putNextEntry(new ZipEntry(e.zipPath));
            try (InputStream fis = new FileInputStream(e.file)) {
                int n;
                while ((n = fis.read(buf)) > 0) zos.write(buf, 0, n);
            }
            zos.closeEntry();
        }
        zos.finish();
        zos.flush();
        return r;
    }

    private static long len(byte[] b) { return b == null ? 0 : b.length; }

    private static void writeEntry(ZipOutputStream zos, String name,
                                   byte[] data) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(data);
        zos.closeEntry();
    }

    // ----------------------------------------------------------- restauracao
    public static final class PlannedFile {
        public String zipPath;
        /** workspace | skill-importada | skill-workspace */
        public String kind;
        /** Caminho relativo ao destino (workspace ou pasta de skills). */
        public String relPath;
        public long size;
        /** novo | igual | conflito */
        public String action;
    }

    public static final class Plan {
        public Manifest manifest;
        public String error = "";
        public int entries = 0;
        public long totalBytes = 0;
        public int workspaceFiles = 0;
        public int newFiles = 0;
        public int identicalFiles = 0;
        public int conflictFiles = 0;
        public int skills = 0;
        public int skillsNew = 0;
        public int skillsIdentical = 0;
        public int skillsConflict = 0;
        public int rejected = 0;
        public final List<String> rejectedNames = new ArrayList<>();
        public final List<PlannedFile> files = new ArrayList<>();
        public final List<String> dirs = new ArrayList<>();
        public byte[] sessionsLocal;
        public byte[] sessionsShared;
        public Map<String, Object> settings = new LinkedHashMap<>();
        public boolean settingsUnreadable = false;
        public String restoreFolder = "";
        public boolean ok() { return error == null || error.isEmpty(); }
    }

    /**
     * Normaliza um caminho de entrada do ZIP ou devolve null se tentar
     * escapar (absoluto, .., drive, NUL, segmento vazio ou ".").
     */
    public static String validateEntryPath(String name) {
        if (name == null || name.indexOf('\0') >= 0) return null;
        String n = name.replace('\\', '/').trim();
        if (n.isEmpty() || n.startsWith("/")
                || n.matches("^[A-Za-z]:/.*")) return null;
        boolean dir = n.endsWith("/");
        if (dir) n = n.substring(0, n.length() - 1);
        if (n.isEmpty()) return null;
        String[] segs = n.split("/", -1);
        for (String s : segs) {
            if (s.isEmpty() || s.equals(".") || s.equals("..")) return null;
        }
        return dir ? n + "/" : n;
    }

    /**
     * Analisa o ZIP sem gravar nada: valida manifesto, limites,
     * caminhos e segredos, e monta o plano (novo/igual/conflito)
     * comparando tamanho e, quando o tamanho bate, o conteudo.
     */
    public static Plan scanBackup(File zip, File workspace,
                                  File importedSkillsDir, Limits limits,
                                  long nowMillis) {
        Plan plan = new Plan();
        plan.restoreFolder = restoreFolderName(nowMillis);
        if (limits == null) limits = new Limits();
        if (zip == null || !zip.isFile()) {
            plan.error = "Arquivo de backup não encontrado.";
            return plan;
        }
        try (ZipFile zf = new ZipFile(zip)) {
            List<ZipEntry> entries = new ArrayList<>();
            Enumeration<? extends ZipEntry> en = zf.entries();
            Set<String> seen = new HashSet<>();
            long total = 0;
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                plan.entries++;
                if (plan.entries > limits.maxEntries) {
                    plan.error = "Backup com arquivos demais (limite de "
                            + limits.maxEntries + "). Nada foi restaurado.";
                    return plan;
                }
                String name = validateEntryPath(e.getName());
                if (name == null) {
                    reject(plan, e.getName());
                    continue;
                }
                if (!seen.add(name)) {
                    plan.error = "Backup com arquivo duplicado (\"" + name
                            + "\"). Nada foi restaurado.";
                    return plan;
                }
                long size = Math.max(0, e.getSize());
                if (!e.isDirectory()) {
                    if (size > limits.maxEntryBytes) {
                        plan.error = "Arquivo grande demais no backup: "
                                + name + " (" + formatBytes(size)
                                + "). Nada foi restaurado.";
                        return plan;
                    }
                    total += size;
                    if (total > limits.maxTotalBytes) {
                        plan.error = "Backup grande demais ao extrair ("
                                + "limite de "
                                + formatBytes(limits.maxTotalBytes)
                                + "). Nada foi restaurado.";
                        return plan;
                    }
                }
                entries.add(e);
            }
            plan.totalBytes = total;

            ZipEntry manifestEntry = findEntry(entries, MANIFEST);
            if (manifestEntry == null) {
                plan.error = "Esse ZIP não é um backup do Code Mobile MK "
                        + "(falta o manifesto). Nada foi restaurado.";
                return plan;
            }
            byte[] manifestBytes = readEntryCapped(zf, manifestEntry,
                    MAX_MANIFEST_BYTES);
            if (manifestBytes == null) {
                plan.error = "Manifesto do backup grande demais ou "
                        + "ilegível. Nada foi restaurado.";
                return plan;
            }
            plan.manifest = parseManifest(new String(manifestBytes,
                    StandardCharsets.UTF_8));
            if (!plan.manifest.ok()) {
                plan.error = plan.manifest.error + " Nada foi restaurado.";
                return plan;
            }

            for (ZipEntry e : entries) {
                String name = validateEntryPath(e.getName());
                if (name == null || name.equals(MANIFEST)) continue;
                if (e.isDirectory() || name.endsWith("/")) {
                    String dir = name.endsWith("/")
                            ? name.substring(0, name.length() - 1) : name;
                    if (dir.startsWith(PREFIX_WORKSPACE)) {
                        String rel = dir.substring(
                                PREFIX_WORKSPACE.length());
                        if (validWorkspaceRel(rel)) {
                            plan.dirs.add(rel);
                        } else {
                            reject(plan, name);
                        }
                    }
                    continue;
                }
                if (name.equals(CONFIG)) {
                    byte[] data = readEntryCapped(zf, e, MAX_CONFIG_BYTES);
                    if (data == null) {
                        plan.settingsUnreadable = true;
                    } else {
                        try {
                            plan.settings = parseSettings(new String(data,
                                    StandardCharsets.UTF_8));
                        } catch (Exception ex) {
                            plan.settingsUnreadable = true;
                        }
                    }
                    continue;
                }
                if (name.equals(SESSIONS_LOCAL)
                        || name.equals(SESSIONS_SHARED)) {
                    byte[] data = readEntryCapped(zf, e,
                            MAX_SESSIONS_BYTES);
                    if (data == null) {
                        reject(plan, name);
                    } else if (name.equals(SESSIONS_LOCAL)) {
                        plan.sessionsLocal = data;
                    } else {
                        plan.sessionsShared = data;
                    }
                    continue;
                }
                PlannedFile pf = classify(name, e.getSize(), workspace,
                        importedSkillsDir, zf, e);
                if (pf == null) {
                    reject(plan, name);
                    continue;
                }
                plan.files.add(pf);
                if ("workspace".equals(pf.kind)) {
                    plan.workspaceFiles++;
                    if ("novo".equals(pf.action)) plan.newFiles++;
                    else if ("igual".equals(pf.action)) {
                        plan.identicalFiles++;
                    } else plan.conflictFiles++;
                } else {
                    plan.skills++;
                    if ("novo".equals(pf.action)) plan.skillsNew++;
                    else if ("igual".equals(pf.action)) {
                        plan.skillsIdentical++;
                    } else plan.skillsConflict++;
                }
            }
        } catch (Exception e) {
            plan.error = "Não consegui ler esse ZIP como backup ("
                    + e.getMessage() + "). Nada foi restaurado.";
        }
        return plan;
    }

    private static ZipEntry findEntry(List<ZipEntry> entries, String name) {
        for (ZipEntry e : entries) {
            if (name.equals(validateEntryPath(e.getName()))) return e;
        }
        return null;
    }

    private static void reject(Plan plan, String name) {
        plan.rejected++;
        if (plan.rejectedNames.size() < 20) {
            plan.rejectedNames.add(name == null ? "(sem nome)" : name);
        }
    }

    /** Caminho de projeto aceitavel: sem interno, sem .git, sem segredo. */
    public static boolean validWorkspaceRel(String rel) {
        if (rel == null || rel.isEmpty()) return false;
        if (validateEntryPath(rel) == null) return false;
        for (String s : rel.split("/")) {
            if (s.equals(".code-mobile") || s.equals(".git")) return false;
        }
        return !isSecretPath(rel);
    }

    private static PlannedFile classify(String name, long size,
                                        File workspace,
                                        File importedSkillsDir,
                                        ZipFile zf, ZipEntry entry)
            throws Exception {
        PlannedFile pf = new PlannedFile();
        pf.zipPath = name;
        pf.size = Math.max(0, size);
        File dest;
        if (name.startsWith(PREFIX_WORKSPACE)) {
            pf.kind = "workspace";
            pf.relPath = name.substring(PREFIX_WORKSPACE.length());
            if (!validWorkspaceRel(pf.relPath)) return null;
            dest = new File(workspace, pf.relPath);
        } else if (name.startsWith(PREFIX_SKILLS_IMPORTED)) {
            pf.kind = "skill-importada";
            pf.relPath = name.substring(PREFIX_SKILLS_IMPORTED.length());
            // Skills importadas sao arquivos soltos .md/.txt.
            if (pf.relPath.contains("/") || !isSkillName(pf.relPath)
                    || isSecretPath(pf.relPath)
                    || pf.size > MAX_SKILL_BYTES) return null;
            dest = new File(importedSkillsDir, pf.relPath);
        } else if (name.startsWith(PREFIX_SKILLS_WORKSPACE)) {
            pf.kind = "skill-workspace";
            String rest = name.substring(PREFIX_SKILLS_WORKSPACE.length());
            if (!validSkillRel(rest) || pf.size > MAX_SKILL_BYTES) {
                return null;
            }
            pf.relPath = ".code-mobile/skills/" + rest;
            dest = new File(workspace, pf.relPath);
        } else if (name.startsWith(PREFIX_SKILLS_PROJECT)) {
            pf.kind = "skill-workspace";
            String rest = name.substring(PREFIX_SKILLS_PROJECT.length());
            int marker = rest.indexOf("/__skills__/");
            if (marker <= 0) return null;
            String prefix = rest.substring(0, marker);
            String skillRel = rest.substring(marker + "/__skills__/".length());
            if (validateEntryPath(prefix) == null
                    || !validSkillRel(skillRel)
                    || pf.size > MAX_SKILL_BYTES) return null;
            for (String s : prefix.split("/")) {
                if (s.equals(".code-mobile") || s.equals(".git")) {
                    return null;
                }
            }
            pf.relPath = prefix + "/.code-mobile/skills/" + skillRel;
            dest = new File(workspace, pf.relPath);
        } else {
            return null;
        }
        pf.action = actionFor(dest, workspace, importedSkillsDir, pf,
                zf, entry);
        return pf;
    }

    private static boolean isSkillName(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".md") || n.endsWith(".txt");
    }

    private static boolean validSkillRel(String rel) {
        return rel != null && !rel.isEmpty()
                && validateEntryPath(rel) != null && isSkillName(rel)
                && !isSecretPath(rel);
    }

    /**
     * novo = destino livre; igual = mesmo conteudo; conflito = existe
     * diferente (ou pasta/symlink no caminho). Nunca sobrescreve.
     */
    private static String actionFor(File dest, File workspace,
                                    File importedSkillsDir,
                                    PlannedFile pf, ZipFile zf,
                                    ZipEntry entry) throws Exception {
        File root = "skill-importada".equals(pf.kind)
                ? importedSkillsDir : workspace;
        if (root == null || dest == null) return "conflito";
        // Pai symlink ou arquivo no caminho: nao escrever atraves dele.
        File parent = dest.getParentFile();
        while (parent != null
                && !parent.getAbsolutePath().equals(root.getAbsolutePath())) {
            if (Files.isSymbolicLink(parent.toPath())) return "conflito";
            if (parent.exists() && !parent.isDirectory()) return "conflito";
            parent = parent.getParentFile();
        }
        if (Files.isSymbolicLink(dest.toPath())) return "conflito";
        if (!dest.exists()) return "novo";
        if (!dest.isFile()) return "conflito";
        if (dest.length() != pf.size) return "conflito";
        String a = sha256File(dest);
        String b = sha256Entry(zf, entry);
        return a != null && a.equals(b) ? "igual" : "conflito";
    }

    public static final class RestoreResult {
        public int restored = 0;
        public int identicalSkipped = 0;
        public int conflictsToFolder = 0;
        public int skillsRestored = 0;
        public int skillsRenamed = 0;
        public int rejected = 0;
        public long bytesWritten = 0;
        public String restoreFolder = "";
    }

    /**
     * Executa o plano revalidando cada entrada. Arquivo de projeto em
     * conflito vai para workspace/<restaurado-data>/<caminho>; skill em
     * conflito e renomeada com -restaurada. Nada existente e apagado
     * nem sobrescrito.
     */
    public static RestoreResult executeRestore(File zip, Plan plan,
                                               File workspace,
                                               File importedSkillsDir,
                                               Limits limits)
            throws Exception {
        if (limits == null) limits = new Limits();
        RestoreResult r = new RestoreResult();
        r.rejected = plan.rejected;
        Map<String, PlannedFile> byPath = new HashMap<>();
        for (PlannedFile pf : plan.files) byPath.put(pf.zipPath, pf);

        // Pasta de conflitos: nome do plano, com sufixo se ja existir
        // como arquivo/symlink (nunca escrever atraves de symlink).
        File conflictRoot = null;
        if (plan.conflictFiles > 0) {
            String base = plan.restoreFolder;
            for (int i = 1; i < 100; i++) {
                String candidate = i == 1 ? base : base + "-" + i;
                File f = new File(workspace, candidate);
                if (Files.isSymbolicLink(f.toPath())) continue;
                if (f.exists() && !f.isDirectory()) continue;
                conflictRoot = f;
                r.restoreFolder = candidate;
                break;
            }
            if (conflictRoot == null) {
                throw new Exception("Não consegui criar a pasta de "
                        + "conflitos no workspace.");
            }
        }

        try (ZipFile zf = new ZipFile(zip)) {
            for (String rel : plan.dirs) {
                if (!validWorkspaceRel(rel)) continue;
                File d = new File(workspace, rel);
                if (!Files.isSymbolicLink(d.toPath())
                        && insideRoot(workspace, d)) {
                    d.mkdirs();
                }
            }
            Enumeration<? extends ZipEntry> en = zf.entries();
            long writtenTotal = 0;
            int seen = 0;
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (++seen > limits.maxEntries) {
                    throw new Exception("Backup com arquivos demais. "
                            + "Restauração interrompida.");
                }
                String name = validateEntryPath(e.getName());
                if (name == null || e.isDirectory()) continue;
                PlannedFile pf = byPath.get(name);
                if (pf == null) continue;
                // Revalidar na hora de gravar (plano nao e confiavel
                // se o ZIP trocou entre a analise e a confirmacao).
                if ("workspace".equals(pf.kind)
                        && !validWorkspaceRel(pf.relPath)) {
                    r.rejected++;
                    continue;
                }
                if ("igual".equals(pf.action)) {
                    r.identicalSkipped++;
                    continue;
                }
                File root = "skill-importada".equals(pf.kind)
                        ? importedSkillsDir : workspace;
                File dest;
                boolean renamed = false;
                boolean toFolder = false;
                if ("workspace".equals(pf.kind)
                        && "conflito".equals(pf.action)) {
                    if (conflictRoot == null) {
                        conflictRoot = new File(workspace,
                                plan.restoreFolder);
                        r.restoreFolder = plan.restoreFolder;
                    }
                    dest = freeDest(new File(conflictRoot, pf.relPath));
                    toFolder = true;
                } else if (!"workspace".equals(pf.kind)
                        && "conflito".equals(pf.action)) {
                    dest = freeSkillDest(new File(root, pf.relPath));
                    renamed = true;
                } else {
                    dest = new File(root, pf.relPath);
                    if (dest.exists()
                            || Files.isSymbolicLink(dest.toPath())) {
                        // Apareceu depois da analise: nao sobrescrever.
                        if ("workspace".equals(pf.kind)) {
                            if (conflictRoot == null) {
                                conflictRoot = new File(workspace,
                                        plan.restoreFolder);
                                r.restoreFolder = plan.restoreFolder;
                            }
                            dest = freeDest(new File(conflictRoot,
                                    pf.relPath));
                            toFolder = true;
                        } else {
                            dest = freeSkillDest(dest);
                            renamed = true;
                        }
                    }
                }
                if (dest == null || !insideRoot(
                        toFolder ? workspace : root, dest)) {
                    r.rejected++;
                    continue;
                }
                long written = writeEntryToFile(zf, e, dest,
                        limits.maxEntryBytes);
                writtenTotal += written;
                if (writtenTotal > limits.maxTotalBytes) {
                    throw new Exception("Backup grande demais ao "
                            + "extrair. Restauração interrompida.");
                }
                r.bytesWritten += written;
                if ("workspace".equals(pf.kind)) {
                    if (toFolder) r.conflictsToFolder++;
                    else r.restored++;
                } else {
                    r.skillsRestored++;
                    if (renamed) r.skillsRenamed++;
                }
            }
        }
        return r;
    }

    /** Destino livre dentro da pasta de conflitos (sufixo -2, -3...). */
    private static File freeDest(File dest) {
        if (!dest.exists() && !Files.isSymbolicLink(dest.toPath())) {
            return dest;
        }
        String name = dest.getName();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            File f = new File(dest.getParentFile(), stem + "-" + i + ext);
            if (!f.exists() && !Files.isSymbolicLink(f.toPath())) return f;
        }
        return null;
    }

    private static File freeSkillDest(File dest) {
        String name = dest.getName();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : ".md";
        File first = new File(dest.getParentFile(),
                stem + "-restaurada" + ext);
        if (!first.exists()
                && !Files.isSymbolicLink(first.toPath())) return first;
        for (int i = 2; i < 1000; i++) {
            File f = new File(dest.getParentFile(),
                    stem + "-restaurada-" + i + ext);
            if (!f.exists() && !Files.isSymbolicLink(f.toPath())) return f;
        }
        return null;
    }

    /** Destino canonico dentro da raiz (zip-slip/symlink nao escapa). */
    private static boolean insideRoot(File root, File dest) {
        try {
            if (root == null || dest == null) return false;
            String rootCanon = root.getCanonicalPath();
            File parent = dest.getParentFile();
            if (parent != null) parent.mkdirs();
            String destCanon = dest.getCanonicalPath();
            return destCanon.startsWith(rootCanon + File.separator);
        } catch (Exception e) {
            return false;
        }
    }

    private static long writeEntryToFile(ZipFile zf, ZipEntry entry,
                                         File dest, long maxBytes)
            throws Exception {
        File parent = dest.getParentFile();
        if (parent != null) parent.mkdirs();
        File tmp = new File(parent, dest.getName() + ".tmp-backup");
        long total = 0;
        try (InputStream in = zf.getInputStream(entry);
             OutputStream out = Files.newOutputStream(tmp.toPath())) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > maxBytes) {
                    tmp.delete();
                    throw new Exception("Arquivo grande demais no "
                            + "backup: " + entry.getName());
                }
                out.write(buf, 0, n);
            }
        }
        if (dest.exists() || Files.isSymbolicLink(dest.toPath())) {
            tmp.delete();
            throw new Exception("Destino já existe, não sobrescrevi: "
                    + dest.getName());
        }
        if (!tmp.renameTo(dest)) {
            Files.move(tmp.toPath(), dest.toPath());
        }
        return total;
    }

    /**
     * Prepara as conversas do backup para a mescla: tombstone do backup
     * nao apaga conversa que esta viva agora (mesclar sem apagar as
     * atuais); tombstone de conversa que nao existe aqui e mantido,
     * para ela nao ressuscitar vinda do site.
     */
    public static List<SessionSync.Session> prepareBackupSessions(
            List<SessionSync.Session> backup,
            Set<String> currentAliveIds) {
        List<SessionSync.Session> out = new ArrayList<>();
        if (backup == null) return out;
        for (SessionSync.Session s : backup) {
            if (s == null || s.id == null || s.id.isEmpty()) continue;
            SessionSync.Session copy = s.copy();
            if (currentAliveIds != null
                    && currentAliveIds.contains(copy.id)
                    && copy.deletedAt > 0) {
                copy.deletedAt = 0;
            }
            out.add(copy);
        }
        return out;
    }

    // ------------------------------------------------------------- utilidades
    private static byte[] readEntryCapped(ZipFile zf, ZipEntry entry,
                                          long cap) {
        try (InputStream in = zf.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (out.size() + n > cap) return null;
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static String sha256File(File f) {
        try (InputStream in = new FileInputStream(f)) {
            return sha256(in);
        } catch (Exception e) {
            return null;
        }
    }

    private static String sha256Entry(ZipFile zf, ZipEntry entry) {
        try (InputStream in = zf.getInputStream(entry)) {
            return sha256(in);
        } catch (Exception e) {
            return null;
        }
    }

    private static String sha256(InputStream in) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static String asString(Object o) {
        return o instanceof String ? (String) o : "";
    }

    private static long asLong(Object o, long def) {
        return o instanceof Number ? ((Number) o).longValue() : def;
    }

    // ------------------------------------------- JSON minimo (objeto plano)
    // Manifesto e configuracoes sao objetos planos (texto, numero,
    // booleano, lista de textos). Sem org.json aqui para a classe ser
    // testavel com javac puro, igual as outras classes puras do app.
    static String writeJsonObject(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(escapeJson(e.getKey())).append("\":");
            Object v = e.getValue();
            if (v instanceof String) {
                sb.append('"').append(escapeJson((String) v)).append('"');
            } else if (v instanceof Boolean || v instanceof Number) {
                sb.append(v);
            } else if (v instanceof Collection) {
                sb.append('[');
                boolean f2 = true;
                for (Object o : (Collection<?>) v) {
                    if (!f2) sb.append(',');
                    f2 = false;
                    sb.append('"').append(escapeJson(String.valueOf(o)))
                            .append('"');
                }
                sb.append(']');
            } else {
                sb.append("null");
            }
        }
        return sb.append('}').toString();
    }

    private static String escapeJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    static Map<String, Object> parseJsonObject(String json)
            throws Exception {
        if (json == null) throw new Exception("json vazio");
        int[] pos = {0};
        skipWs(json, pos);
        Map<String, Object> map = readObject(json, pos);
        skipWs(json, pos);
        if (pos[0] != json.length()) throw new Exception("json com sobra");
        return map;
    }

    private static void skipWs(String s, int[] pos) {
        while (pos[0] < s.length()
                && Character.isWhitespace(s.charAt(pos[0]))) pos[0]++;
    }

    private static char next(String s, int[] pos) throws Exception {
        skipWs(s, pos);
        if (pos[0] >= s.length()) throw new Exception("json curto");
        return s.charAt(pos[0]++);
    }

    private static void expect(String s, int[] pos, char c)
            throws Exception {
        if (next(s, pos) != c) throw new Exception("json: esperava " + c);
    }

    private static Map<String, Object> readObject(String s, int[] pos)
            throws Exception {
        expect(s, pos, '{');
        Map<String, Object> map = new LinkedHashMap<>();
        skipWs(s, pos);
        if (pos[0] < s.length() && s.charAt(pos[0]) == '}') {
            pos[0]++;
            return map;
        }
        while (true) {
            skipWs(s, pos);
            String key = readString(s, pos);
            expect(s, pos, ':');
            map.put(key, readValue(s, pos));
            char c = next(s, pos);
            if (c == '}') return map;
            if (c != ',') throw new Exception("json: esperava , ou }");
        }
    }

    private static Object readValue(String s, int[] pos) throws Exception {
        skipWs(s, pos);
        if (pos[0] >= s.length()) throw new Exception("json curto");
        char c = s.charAt(pos[0]);
        if (c == '"') return readString(s, pos);
        if (c == '[') {
            pos[0]++;
            List<String> list = new ArrayList<>();
            skipWs(s, pos);
            if (pos[0] < s.length() && s.charAt(pos[0]) == ']') {
                pos[0]++;
                return list;
            }
            while (true) {
                skipWs(s, pos);
                list.add(readString(s, pos));
                char d = next(s, pos);
                if (d == ']') return list;
                if (d != ',') throw new Exception("json: lista quebrada");
            }
        }
        if (s.startsWith("true", pos[0])) {
            pos[0] += 4;
            return Boolean.TRUE;
        }
        if (s.startsWith("false", pos[0])) {
            pos[0] += 5;
            return Boolean.FALSE;
        }
        if (s.startsWith("null", pos[0])) {
            pos[0] += 4;
            return null;
        }
        int start = pos[0];
        while (pos[0] < s.length()
                && "-+0123456789.eE".indexOf(s.charAt(pos[0])) >= 0) {
            pos[0]++;
        }
        if (start == pos[0]) throw new Exception("json: valor invalido");
        String num = s.substring(start, pos[0]);
        try {
            if (num.contains(".") || num.contains("e")
                    || num.contains("E")) {
                return Double.parseDouble(num);
            }
            return Long.parseLong(num);
        } catch (NumberFormatException e) {
            throw new Exception("json: numero invalido");
        }
    }

    private static String readString(String s, int[] pos) throws Exception {
        expect(s, pos, '"');
        StringBuilder sb = new StringBuilder();
        while (pos[0] < s.length()) {
            char c = s.charAt(pos[0]++);
            if (c == '"') return sb.toString();
            if (c == '\\') {
                if (pos[0] >= s.length()) break;
                char e = s.charAt(pos[0]++);
                switch (e) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (pos[0] + 4 > s.length()) {
                            throw new Exception("json: \\u curto");
                        }
                        sb.append((char) Integer.parseInt(
                                s.substring(pos[0], pos[0] + 4), 16));
                        pos[0] += 4;
                        break;
                    default:
                        throw new Exception("json: escape invalido");
                }
            } else {
                sb.append(c);
            }
        }
        throw new Exception("json: texto sem fechar");
    }
}
