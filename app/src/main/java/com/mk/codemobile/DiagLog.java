package com.mk.codemobile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Log de diagnostico pro Duck: arquivo com timestamp, limite de
 * ~512 KB (rotacao mantendo a metade mais nova) e redacao de
 * segredos antes de gravar. Java puro, testavel fora do Android.
 * Nunca gravar chave de API/token/senha: redact() roda em tudo.
 */
public final class DiagLog {
    public static final long MAX_BYTES = 512 * 1024;
    private static final Pattern[] SECRET_PATTERNS = {
        // Bearer <token>
        Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9._\\-]{8,}"),
        // chave=valor / "apiKey": "valor" / token: valor / senha=valor
        Pattern.compile("(?i)((?:api[_\\- ]?key|apikey|token|secret|senha|password|passwd|authorization)\\s*[:=]\\s*\"?)[^\\s\"',}]{4,}"),
        // Formatos conhecidos de chave
        Pattern.compile("\\bsk-[A-Za-z0-9_\\-]{10,}"),
        Pattern.compile("\\bsk-or-v1-[A-Za-z0-9_\\-]{10,}"),
        Pattern.compile("\\bAIza[A-Za-z0-9_\\-]{10,}"),
        Pattern.compile("\\bghp_[A-Za-z0-9]{10,}"),
        Pattern.compile("\\bgithub_pat_[A-Za-z0-9_]{10,}"),
        Pattern.compile("\\bxox[baprs]-[A-Za-z0-9\\-]{10,}"),
        // JWT
        Pattern.compile("\\beyJ[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{4,}"),
    };

    private final File file;

    public DiagLog(File file) {
        this.file = file;
    }

    public static String redact(String text) {
        if (text == null) return "";
        String out = text;
        for (Pattern p : SECRET_PATTERNS) {
            java.util.regex.Matcher m = p.matcher(out);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                String prefix = m.groupCount() >= 1 && m.group(1) != null
                        ? m.group(1) : "";
                m.appendReplacement(sb, java.util.regex.Matcher
                        .quoteReplacement(prefix + "[REMOVIDO]"));
            }
            m.appendTail(sb);
            out = sb.toString();
        }
        return out;
    }

    public synchronized void log(String tag, String msg) {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS",
                    Locale.US).format(new Date());
            String clean = redact(msg == null ? "" : msg);
            if (clean.length() > 4000) {
                clean = clean.substring(0, 4000) + "…[cortado]";
            }
            String line = ts + " [" + tag + "] "
                    + clean.replace("\n", "\n    ") + "\n";
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
            rotateIfNeeded();
        } catch (Throwable ignored) {
            // Diagnostico nunca pode derrubar o app.
        }
    }

    private void rotateIfNeeded() {
        try {
            if (!file.exists() || file.length() <= MAX_BYTES) return;
            long keep = MAX_BYTES / 2;
            byte[] buf = new byte[(int) keep];
            try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
                raf.seek(file.length() - keep);
                raf.readFully(buf);
            }
            String tail = new String(buf, StandardCharsets.UTF_8);
            int nl = tail.indexOf('\n');
            if (nl >= 0 && nl + 1 < tail.length()) {
                tail = tail.substring(nl + 1);
            }
            try (FileOutputStream out = new FileOutputStream(file, false)) {
                out.write(("[rotacao: log antigo cortado]\n" + tail)
                        .getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) { }
    }

    /**
     * Limpa o log inteiro (tarefa antiga fora) e deixa so a linha
     * marcadora com data/hora. Sincronizado com log(): evento que
     * chegar durante a limpeza ou entra antes (e some) ou depois
     * do marcador (tarefa nova) — nunca metade/metade. Retorna a
     * data/hora da limpeza ("yyyy-MM-dd HH:mm:ss") ou null se falhar.
     */
    public synchronized String clear() {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            // Trunca primeiro; o marcador entra logo depois, ainda
            // dentro do mesmo lock, entao nenhum evento antigo
            // consegue se enfiar entre truncar e marcar.
            try (FileOutputStream out = new FileOutputStream(file, false)) {
                out.flush();
            }
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",
                    Locale.US).format(new Date());
            log("duck", "log limpo por você; daqui pra frente "
                    + "é a tarefa nova");
            return ts;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Linha separadora crua (ex.: nova sessao), sem apagar nada. */
    public synchronized void marker(String text) {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",
                    Locale.US).format(new Date());
            String line = "--- " + redact(text == null ? "" : text)
                    + " " + ts + " ---\n";
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
            rotateIfNeeded();
        } catch (Throwable ignored) { }
    }

    public synchronized long sizeBytes() {
        try {
            return file.exists() ? file.length() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** Quantidade de eventos (linhas com timestamp) no log. */
    public synchronized int eventCount() {
        int n = 0;
        for (String line : readAll().split("\n")) {
            if (isTimestamped(line)) n++;
        }
        return n;
    }

    /**
     * Data/hora do primeiro evento do log (limpeza ou inicio),
     * "yyyy-MM-dd HH:mm:ss", ou null se o log estiver vazio.
     */
    public synchronized String since() {
        for (String line : readAll().split("\n")) {
            if (isTimestamped(line)) return line.substring(0, 19);
        }
        return null;
    }

    private static boolean isTimestamped(String line) {
        if (line == null || line.length() < 19) return false;
        // "yyyy-MM-dd HH:mm:ss" nas posicoes fixas.
        return Character.isDigit(line.charAt(0))
                && Character.isDigit(line.charAt(3))
                && line.charAt(4) == '-'
                && line.charAt(7) == '-'
                && line.charAt(10) == ' '
                && line.charAt(13) == ':'
                && line.charAt(16) == ':';
    }

    public synchronized String readAll() {
        try {
            if (!file.exists()) return "(sem eventos ainda)\n";
            byte[] data = java.nio.file.Files.readAllBytes(file.toPath());
            return new String(data, StandardCharsets.UTF_8);
        } catch (Throwable e) {
            return "(não consegui ler o log: " + e.getMessage() + ")\n";
        }
    }
}
