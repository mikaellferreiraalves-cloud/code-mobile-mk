package com.mk.codemobile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Memoria da sessao mantida pelo APP, sem depender do modelo
 * lembrar (1.2.8, pedido do MK: nada de IA que esquece do nada
 * onde parou, o que ja fez e o que ele pediu).
 *
 * 1. Pedidos fixados: o primeiro pedido do MK na sessao e os
 *    pedidos novos relevantes ficam na integra no contexto, nunca
 *    resumidos nem apagados pela compactacao.
 * 2. Registro de acoes: cada acao executada (arquivo, comando no
 *    Termux/terminal, compilacao, APK) e anotada pelo app com o
 *    resultado, persistida na sessao e enviada sempre no contexto
 *    com a instrucao de nao repetir.
 *
 * Classe pura (sem Android) pra testar a logica no JVM.
 */
public final class SessionMemory {
    private SessionMemory() {}

    public static final int MAX_PINNED = 8;
    public static final int PINNED_TOTAL_CAP = 6_000;
    public static final int PINNED_EACH_CAP = 4_000;
    public static final int MAX_ACTION_ENTRIES = 120;
    public static final int ACTION_CONTEXT_CAP = 5_000;
    public static final int ACTION_ENTRY_CAP = 260;

    // ------------------------------------------------ pedidos fixados

    /** Continuacoes curtas nao sao pedido novo (nao fixar). */
    private static boolean isContinuation(String t) {
        String n = t.toLowerCase().replaceAll("[.!?]+$", "").trim();
        return n.equals("continua") || n.equals("continuar")
                || n.equals("sim") || n.equals("ok") || n.equals("pode")
                || n.equals("vai") || n.equals("faz") || n.equals("isso")
                || n.equals("beleza") || n.equals("pronto")
                || n.equals("tenta de novo") || n.equals("de novo")
                || n.startsWith("continua ") && n.length() < 30;
    }

    /**
     * Fixa o primeiro pedido sempre; depois, pedidos relevantes
     * (texto substancial, nao continuacao curta nem comando /).
     */
    public static boolean shouldPin(String text, boolean isFirst) {
        if (text == null) return false;
        String t = text.trim();
        if (t.isEmpty() || t.startsWith("/")) return false;
        if (isFirst) return true;
        if (isContinuation(t)) return false;
        return t.length() >= 40;
    }

    /**
     * Adiciona um pedido fixado respeitando os tetos. O PRIMEIRO
     * pedido nunca sai; se estourar, saem os fixados do meio mais
     * antigos (os recentes ficam).
     */
    public static List<String> pin(List<String> pinned, String text) {
        // Campo ausente/corrompido em sessao antiga: comeca do zero.
        List<String> out = new ArrayList<>();
        if (pinned != null) {
            for (String pin : pinned) if (pin != null) out.add(pin);
        }
        String t = text == null ? "" : text.trim();
        if (t.isEmpty() || out.contains(t)) return out;
        if (t.length() > PINNED_EACH_CAP) {
            t = t.substring(0, PINNED_EACH_CAP)
                    + " [... pedido longo truncado pelo app ...]";
        }
        out.add(t);
        while (out.size() > MAX_PINNED || totalChars(out) > PINNED_TOTAL_CAP) {
            if (out.size() <= 2) break;
            out.remove(1); // mantem o primeiro e os mais recentes
        }
        return out;
    }

    private static int totalChars(List<String> list) {
        int n = 0;
        if (list != null) {
            for (String s : list) if (s != null) n += s.length();
        }
        return n;
    }

    /**
     * Recupera pedidos fixados de uma sessao antiga (salva antes da
     * 1.2.8) a partir das mensagens visiveis: primeiro pedido do MK
     * + pedidos relevantes seguintes.
     */
    public static List<String> derivePinned(List<String[]> display) {
        List<String> out = new ArrayList<>();
        if (display == null) return out;
        boolean first = true;
        for (String[] m : display) {
            if (m == null || m.length < 2 || !"user".equals(m[0])) continue;
            if (shouldPin(m[1], first)) out = pin(out, m[1]);
            first = false;
        }
        return out;
    }

    public static String pinnedBlock(List<String> pinned) {
        if (pinned == null || pinned.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("\nPEDIDOS FIXADOS DO MK (na íntegra, guardados pelo "
                + "app; nunca foram resumidos nem apagados - é isto "
                + "que ele pediu, não perca de vista):\n");
        for (int i = 0; i < pinned.size(); i++) {
            if (pinned.get(i) == null) continue;
            sb.append(i + 1).append(i == 0 ? ". [pedido original] " : ". ")
                    .append(pinned.get(i)).append("\n");
        }
        sb.append("Se um pedido fixado mais recente mudar o rumo, "
                + "vale o mais recente; o original continua sendo a "
                + "referência do objetivo.\n");
        return sb.toString();
    }

    // ------------------------------------------------ registro de acoes

    /** Tipo curto da acao pro registro/contagem. null = nao registrar. */
    public static String actionType(String action) {
        if (action == null) return null;
        switch (action) {
            case "write_file":
            case "create_file":
            case "delete_file":
                return "arquivo";
            case "run_termux":
                return "termux";
            case "run_terminal":
                return "terminal";
            case "compile_apk":
                return "compilação";
            case "cacar_termux":
                return "caça";
            case "shizuku_shell":
            case "shizuku_install":
            case "shizuku_launch":
            case "shizuku_close":
            case "shizuku_screenshot":
            case "shizuku_tap":
            case "shizuku_swipe":
            case "shizuku_type":
            case "shizuku_back":
            case "shizuku_logcat":
            case "shizuku_grant":
            case "shizuku_clear":
                return "shizuku";
            default:
                return null; // read_file/list_files: ruido, nao registra
        }
    }

    /** Classifica o resultado devolvido pela execucao. */
    public static String classify(String result) {
        String r = result == null ? "" : result;
        String low = r.toLowerCase();
        if (r.contains("REJEITADO")) return "rejeitado pelo MK";
        if (r.contains("BLOQUEADO") || low.contains("bloqueado")) {
            return "bloqueado";
        }
        if (low.contains("cancelado")) return "cancelado";
        if (low.contains("tempo esgotado")) return "tempo esgotado";
        if (r.contains("BUILD OK")) return "sucesso";
        if (r.contains("BUILD FALHOU")) return "erro";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("código de saída (-?\\d+)").matcher(r);
        if (m.find()) {
            return "0".equals(m.group(1))
                    ? "sucesso (saída 0)"
                    : "erro (saída " + m.group(1) + ")";
        }
        if (low.contains(": ok") || low.contains("ok (")) return "sucesso";
        if (low.contains("falha") || low.contains("falhou")
                || low.contains("não existe") || low.contains("recusado")
                || low.contains("erro")) {
            return "erro";
        }
        return "executado";
    }

    /**
     * Resumo de uma linha do resultado: caminho do APK no sucesso,
     * ultima linha util (versao instalada, erro) nos comandos.
     */
    public static String resultSummary(String action, String result) {
        String r = result == null ? "" : result.trim();
        if (r.contains("BUILD OK")) {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("APK: (\\S+)").matcher(r);
            return m.find() ? "APK gerado: " + m.group(1) : "BUILD OK";
        }
        String[] lines = r.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("código de saída")) {
                continue;
            }
            // Pula a primeira linha eco da acao (ex.: run_termux `$ ...`:)
            if (i == 0 && line.contains("`$")) continue;
            return cap(line, 140);
        }
        return cap(lines.length > 0 ? lines[0].trim() : "", 140);
    }

    /** Linha do registro: [tipo] HH:mm acao detalhe -> resultado. */
    public static String formatEntry(String type, String time,
                                     String detail, String outcome,
                                     String summary) {
        StringBuilder sb = new StringBuilder();
        sb.append("[").append(type).append("] ").append(time)
                .append(" ").append(cap(oneLine(detail), 120))
                .append(" -> ").append(outcome);
        if (summary != null && !summary.isEmpty()
                && !"sucesso".equals(outcome)) {
            sb.append(" (").append(cap(oneLine(summary), 140)).append(")");
        } else if (summary != null && summary.startsWith("APK gerado")) {
            sb.append(" (").append(cap(oneLine(summary), 140)).append(")");
        }
        return cap(sb.toString(), ACTION_ENTRY_CAP);
    }

    public static String entryType(String entry) {
        if (entry != null && entry.startsWith("[")) {
            int end = entry.indexOf(']');
            if (end > 1) return entry.substring(1, end);
        }
        return "outro";
    }

    /**
     * Anota uma acao. Acima do teto, as antigas saem da lista e
     * viram contagem por tipo (o contexto mostra recentes +
     * contagem, nunca cresce sem parar).
     */
    public static List<String> record(List<String> log,
                                      Map<String, Integer> oldCounts,
                                      String entry) {
        List<String> out = new ArrayList<>();
        if (log != null) {
            for (String e : log) if (e != null) out.add(e);
        }
        if (entry != null) out.add(entry);
        if (oldCounts == null) oldCounts = new LinkedHashMap<>();
        while (out.size() > MAX_ACTION_ENTRIES) {
            String removed = out.remove(0);
            String type = entryType(removed);
            oldCounts.put(type, oldCounts.getOrDefault(type, 0) + 1);
        }
        return out;
    }

    /**
     * Bloco do registro pro contexto: instrucao explicita + acoes
     * recentes (ate o teto) + contagem das antigas por tipo.
     */
    public static String actionLogBlock(List<String> log,
                                        Map<String, Integer> oldCounts) {
        boolean hasOld = oldCounts != null && !oldCounts.isEmpty();
        if ((log == null || log.isEmpty()) && !hasOld) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("\nREGISTRO DE AÇÕES JÁ EXECUTADAS (anotado pelo "
                + "app, não pela IA; isto já foi feito - NÃO repita, "
                + "continue daqui):\n");
        if (hasOld) {
            sb.append("Ações mais antigas (resumidas em contagem): ");
            boolean first = true;
            for (Map.Entry<String, Integer> e
                    : new LinkedHashMap<>(oldCounts).entrySet()) {
                if (!first) sb.append(", ");
                sb.append(e.getValue()).append("x ").append(e.getKey());
                first = false;
            }
            sb.append(".\n");
        }
        if (log == null) log = new ArrayList<>();
        // Recentes que cabem no teto, em ordem cronologica.
        List<String> recent = new ArrayList<>();
        int chars = 0;
        for (int i = log.size() - 1; i >= 0; i--) {
            if (log.get(i) == null) continue;
            int len = log.get(i).length() + 1;
            if (chars + len > ACTION_CONTEXT_CAP && !recent.isEmpty()) {
                sb.append("(").append(i + 1)
                        .append(" ações anteriores omitidas aqui por "
                                + "tamanho; as recentes seguem abaixo)\n");
                break;
            }
            chars += len;
            recent.add(0, log.get(i));
        }
        for (String entry : recent) sb.append("- ").append(entry).append("\n");
        sb.append("Antes de rodar um comando ou instalar algo, "
                + "confira neste registro se já foi feito; se já foi "
                + "e deu sucesso, não repita - avance para o próximo "
                + "passo. Se deu erro, corrija a causa em vez de "
                + "repetir igual.\n");
        return sb.toString();
    }

    private static String oneLine(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    private static String cap(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
