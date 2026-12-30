package com.mk.codemobile;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Prompt enxuto da MK IA (offline) - 1.4.11.
 *
 * Problema provado no POCO: o app mandava o prompt completo
 * (sistema + todas as skills ativas inteiras + arquivos +
 * historico), ~5636 tokens, e o llama-server subia com -c 2048:
 * HTTP 400 "request exceeds the available context size" ate num
 * simples "oi". Modelo local pequeno precisa de prompt pequeno:
 * alem de caber, responde bem mais rapido (menos token pra ler).
 *
 * Aqui fica a logica pura (testavel sem Android):
 * - skills: so as relevantes pro pedido, resumidas;
 * - historico: so as mensagens recentes dentro de um teto,
 *   com resultado de ferramenta gigante cortado no meio;
 * - erro 400 de contexto traduzido com causa clara.
 * As regras de ferramenta/honestidade do treino continuam no
 * prompt de sistema enxuto (MainActivity.systemPromptMkIa).
 */
public final class MkIaPrompt {
    private MkIaPrompt() {}

    /** Skills resumidas no maximo por pedido. */
    public static final int MAX_SKILLS = 2;
    /** Teto do corpo de cada skill resumida (caracteres). */
    public static final int SKILL_BODY_CHARS = 600;
    /** Teto de uma mensagem do historico (corte no meio). */
    public static final int MSG_CHARS = 3000;
    /** Resposta curta de conversa simples/Perguntar (1.4.12). */
    public static final int MAX_TOKENS_SIMPLE = 256;
    /** Teto de agente/ferramenta: nao tagarela sem fim. */
    public static final int MAX_TOKENS_AGENT = 1024;
    /** Historico de conversa simples: so o fio recente. */
    public static final int SIMPLE_HISTORY_CHARS = 2000;
    public static final int SIMPLE_HISTORY_MSGS = 4;

    /** Estimativa conservadora de tokens (PT/codigo ~3,5 chars). */
    public static int estimateTokens(String s) {
        if (s == null || s.isEmpty()) return 0;
        return Math.max(1, (int) Math.ceil(s.length() / 3.5));
    }

    /**
     * Conversa simples (saudacao/pergunta curta, sem pedido de
     * acao/codigo/arquivo): prompt minimo, sem skills/workspace/
     * historico velho e resposta curta. Era o "oi quem e voce"
     * demorando no POCO com prompt de agente inteiro (1.4.12).
     * Na duvida (qualquer sinal de tarefa), NAO e simples: as
     * ferramentas e regras completas continuam valendo.
     */
    public static boolean simpleConversation(String request,
                                             String mode) {
        String r = norm(request).trim();
        if (r.isEmpty() || r.length() > 160) return false;
        String[] task = {
            "codigo", "code", "arquivo", "pasta", "projeto", "app",
            "apk", "compila", "cria", "crie", "faz", "faca", "edita",
            "corrige", "apaga", "deleta", "instala", "abre", "fecha",
            "controla", "celular", "termux", "shizuku", "comando",
            "terminal", "organiza", "baixa", "download", "erro",
            "bug", "java", "python", "script", "site", "jogo",
            "le ", "ler ", "mostra", "lista", "busca", "procura",
            "github", "git ", "foto", "print", "tela", "whatsapp",
            "organizar", "testa", "roda", "executa", "mexe"
        };
        for (String w : task) {
            if (r.contains(w)) return false;
        }
        return true;
    }

    /** Teto de tokens da resposta conforme o tipo de pedido. */
    public static int maxTokens(String request, String mode) {
        if ("perguntar".equals(mode)
                || simpleConversation(request, mode)) {
            return MAX_TOKENS_SIMPLE;
        }
        return MAX_TOKENS_AGENT;
    }

    /**
     * Valor de delta de streaming: so String vira texto. JSON
     * null (JSONObject.NULL) e qualquer outro tipo viram "" -
     * era o "nullOi..." do POCO (1.4.12).
     */
    public static String deltaText(Object v) {
        return v instanceof String ? (String) v : "";
    }

    public static String truncate(String s, int maxChars) {
        if (s == null) return "";
        if (maxChars <= 0 || s.length() <= maxChars) return s;
        return s.substring(0, maxChars) + "\n... (truncado)";
    }

    /** Corta o meio mantendo inicio e fim (erro costuma estar no fim). */
    public static String truncateMiddle(String s, int maxChars) {
        if (s == null) return "";
        if (maxChars <= 40 || s.length() <= maxChars) return s;
        int head = maxChars * 2 / 5;
        int tail = maxChars - head - 24;
        return s.substring(0, head)
                + "\n... (meio cortado p/ caber no contexto) ...\n"
                + s.substring(s.length() - tail);
    }

    private static String norm(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT);
    }

    private static Set<String> words(String s) {
        Set<String> out = new HashSet<>();
        for (String w : norm(s).split("[^a-z0-9]+")) {
            if (w.length() >= 3) out.add(w);
        }
        return out;
    }

    /**
     * Bloco de skills enxuto. skills: lista de
     * {nome, descricao, keywords, corpo}. So entram as ate
     * MAX_SKILLS com palavra em comum com o pedido (nome/keywords
     * valem mais), cada uma resumida. Sem nenhuma relevante
     * (ex.: "oi"), vai so a lista de nomes numa linha: a MK IA
     * sabe que as skills existem sem pagar o corpo inteiro.
     */
    public static String slimSkillsBlock(List<String[]> skills,
                                         String request) {
        if (skills == null || skills.isEmpty()) return "";
        Set<String> req = words(request);
        List<int[]> scored = new ArrayList<>(); // {indice, pontos}
        for (int i = 0; i < skills.size(); i++) {
            String[] sk = skills.get(i);
            int score = 0;
            for (String w : words(sk[0] + " " + sk[2])) {
                if (req.contains(w)) score += 3;
            }
            for (String w : words(sk[1])) {
                if (req.contains(w)) score += 1;
            }
            if (score > 0) scored.add(new int[]{i, score});
        }
        StringBuilder sb = new StringBuilder();
        if (scored.isEmpty()) {
            sb.append("\nSkills ativas (resumo omitido p/ caber no "
                    + "contexto local; peca o detalhe se precisar): ");
            for (int i = 0; i < skills.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(skills.get(i)[0]);
            }
            sb.append(".\n");
            return sb.toString();
        }
        Collections.sort(scored, new Comparator<int[]>() {
            @Override public int compare(int[] a, int[] b) {
                return b[1] - a[1];
            }
        });
        sb.append("\n=== SKILLS RELEVANTES (resumo; siga) ===\n");
        int n = Math.min(MAX_SKILLS, scored.size());
        for (int k = 0; k < n; k++) {
            String[] sk = skills.get(scored.get(k)[0]);
            sb.append("\n--- SKILL: ").append(sk[0]).append(" ---\n");
            if (sk[1] != null && !sk[1].trim().isEmpty()) {
                sb.append(sk[1].trim()).append("\n");
            }
            sb.append(truncate(sk[3] == null ? "" : sk[3].trim(),
                    SKILL_BODY_CHARS)).append("\n");
        }
        sb.append("\n=== FIM DAS SKILLS ===\n");
        return sb.toString();
    }

    /**
     * Historico enxuto: mensagens recentes dentro do teto de
     * caracteres, da mais nova pra mais velha. A ultima mensagem
     * sempre entra (cortada no meio se for gigante). Nao mexe no
     * historico guardado/exibido, so no que vai pro modelo.
     */
    public static List<String[]> slimHistory(List<String[]> history,
                                             int maxChars) {
        return slimHistory(history, maxChars, Integer.MAX_VALUE);
    }

    public static List<String[]> slimHistory(List<String[]> history,
                                             int maxChars,
                                             int maxMsgs) {
        List<String[]> out = new ArrayList<>();
        if (history == null || history.isEmpty()) return out;
        int used = 0;
        for (int i = history.size() - 1; i >= 0; i--) {
            if (out.size() >= maxMsgs) break;
            String[] m = history.get(i);
            if (m == null || m.length < 2 || m[1] == null) continue;
            String text = truncateMiddle(m[1], MSG_CHARS);
            if (!out.isEmpty() && used + text.length() > maxChars) {
                break;
            }
            out.add(0, new String[]{m[0], text});
            used += text.length();
        }
        return out;
    }

    /**
     * Erro 400 de contexto do llama-server com causa clara, ou
     * null se o detalhe nao for de contexto. Ex. real do POCO:
     * "request (5636 tokens) exceeds the available context size
     * (2048 tokens)".
     */
    public static String contextError(String detail) {
        if (detail == null) return null;
        String d = detail.toLowerCase(Locale.ROOT);
        if (!d.contains("exceeds the available context")
                && !d.contains("context size")
                && !d.contains("context length")) {
            return null;
        }
        String req = numberAfter(detail, "request (");
        String ctx = numberAfter(detail, "context size (");
        StringBuilder sb = new StringBuilder(
                "A conversa nao coube no contexto da MK IA "
                + "(modelo local): ");
        if (req != null) {
            sb.append("o pedido tinha ~").append(req).append(" tokens");
            if (ctx != null) {
                sb.append(" e o servidor estava com contexto de ")
                        .append(ctx).append(" tokens");
            }
            sb.append(". ");
        }
        sb.append("Desliga e liga a MK IA de novo em Configuracoes "
                + "(ela sobe com contexto maior) e, se repetir, "
                + "comeca uma conversa nova ou pede algo mais curto.");
        return sb.toString();
    }

    private static String numberAfter(String s, String marker) {
        int i = s.indexOf(marker);
        if (i < 0) return null;
        int j = i + marker.length();
        StringBuilder n = new StringBuilder();
        while (j < s.length() && Character.isDigit(s.charAt(j))) {
            n.append(s.charAt(j));
            j++;
        }
        return n.length() == 0 ? null : n.toString();
    }
}
