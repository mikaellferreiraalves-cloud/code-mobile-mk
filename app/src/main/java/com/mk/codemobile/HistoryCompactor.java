package com.mk.codemobile;

import java.util.ArrayList;
import java.util.List;

/**
 * Compactacao do historico enviado a IA (1.2.8).
 *
 * Problema: a cada acao do agente o app reenvia o historico; num
 * chat longo (MK passou de 230k tokens acumulados) isso cresce sem
 * parar e as mensagens antigas acabavam cortadas em silencio.
 *
 * Como funciona: quando o historico passa do limiar, a parte ANTIGA
 * vira UM resumo (pedido ao proprio modelo, 1 pedido) guardado na
 * sessao; as mensagens recentes seguem na integra. O que vai pra IA
 * passa a ser: system prompt + resumo + recentes. O historico
 * VISIVEL na tela (chatDisplay) nao e tocado.
 *
 * O limite real do OpenRouter gratis e pedidos/dia (50), entao o
 * resumo tem que valer a pena: limiar alto, parte antiga minima e,
 * se o resumo falhar, so tenta de novo depois que o historico
 * crescer outro tanto (nada de gastar pedido a cada mensagem).
 *
 * Classe pura (sem Android) pra poder testar a logica no JVM.
 */
public final class HistoryCompactor {
    private HistoryCompactor() {}

    /** Limiar: compacta quando o historico passa disso (~12k tokens). */
    public static final int TRIGGER_CHARS = 48_000;
    /** Parte antiga minima pra valer 1 pedido de resumo. */
    public static final int MIN_OLD_CHARS = 16_000;
    /** Mensagens recentes mantidas na integra (nunca resumidas). */
    public static final int KEEP_RECENT = 12;
    /** Minimo de recentes mesmo se forem gigantes (continuidade). */
    public static final int MIN_KEEP = 4;
    /** Se as recentes sozinhas passam disso, guarda menos delas. */
    public static final int RECENT_SOFT_CAP_CHARS = 36_000;
    /** Teto do resumo guardado (o prompt pede ~6k; isto e a trava). */
    public static final int SUMMARY_MAX_CHARS = 9_000;
    /** Apos uma falha, so tenta de novo apos crescer isto. */
    public static final int RETRY_GROWTH_CHARS = 24_000;
    /** Teto por mensagem no texto enviado pra resumir (inicio+fim). */
    public static final int TRANSCRIPT_MSG_CAP = 5_000;
    /** Teto total do texto enviado pra resumir. */
    public static final int TRANSCRIPT_TOTAL_CAP = 120_000;

    public static int charsOf(List<String[]> history) {
        int total = 0;
        for (String[] m : history) {
            if (m != null && m.length > 1 && m[1] != null) {
                total += m[1].length();
            }
        }
        return total;
    }

    /**
     * Quantas mensagens do fim ficam na integra: ate KEEP_RECENT,
     * mas se elas sozinhas forem gigantes (resultados de ferramenta
     * enormes), guarda menos - nunca menos que MIN_KEEP.
     */
    public static int keepCount(List<String[]> history) {
        int keep = Math.min(KEEP_RECENT, history.size());
        while (keep > MIN_KEEP
                && charsOf(history.subList(history.size() - keep,
                        history.size())) > RECENT_SOFT_CAP_CHARS) {
            keep--;
        }
        return keep;
    }

    /** Quantas mensagens antigas virariam resumo agora. */
    public static int oldCount(List<String[]> history) {
        return Math.max(0, history.size() - keepCount(history));
    }

    public static int oldChars(List<String[]> history) {
        int old = oldCount(history);
        return old == 0 ? 0 : charsOf(history.subList(0, old));
    }

    /**
     * Decide compactar. force = /resumir manual (ignora limiar e a
     * espera pos-falha, mas ainda precisa existir parte antiga).
     * nextAttemptAtChars = trava pos-falha (0 = sem trava).
     */
    public static boolean shouldCompact(List<String[]> history,
                                        boolean force,
                                        long nextAttemptAtChars) {
        int old = oldCount(history);
        if (old == 0) return false;
        if (force) return oldChars(history) > 0;
        int total = charsOf(history);
        return total >= TRIGGER_CHARS
                && oldChars(history) >= MIN_OLD_CHARS
                && total >= nextAttemptAtChars;
    }

    /**
     * O que realmente vai pra IA (sem o resumo, que vai no system):
     * historico inteiro enquanto couber no limiar; acima disso (ex.:
     * resumo falhou), so as recentes - truncado de forma segura,
     * sem travar nem perder a conversa.
     */
    public static List<String[]> historyToSend(List<String[]> history) {
        List<String[]> snap = new ArrayList<>(history);
        if (charsOf(snap) <= TRIGGER_CHARS) {
            if (snap.size() > 60) {
                return new ArrayList<>(
                        snap.subList(snap.size() - 60, snap.size()));
            }
            return snap;
        }
        int keep = keepCount(snap);
        return new ArrayList<>(
                snap.subList(snap.size() - keep, snap.size()));
    }

    /** Tokens estimados do contexto que vai pra IA (chars/4). */
    public static long estimatedContextTokens(String summary,
                                              List<String[]> history) {
        int chars = (summary == null ? 0 : summary.length())
                + charsOf(historyToSend(history));
        return Math.max(0, chars / 4);
    }

    /** Trava de tamanho do resumo guardado. */
    public static String capSummary(String summary) {
        String s = summary == null ? "" : summary.trim();
        if (s.length() <= SUMMARY_MAX_CHARS) return s;
        return s.substring(0, SUMMARY_MAX_CHARS)
                + "\n[resumo truncado pelo app no limite de tamanho]";
    }

    /**
     * Instrucoes do pedido de resumo. Campos obrigatorios pedidos
     * pelo MK: a IA nao pode perder onde parou, principalmente o
     * trabalho no Termux.
     */
    public static String summarySystemPrompt() {
        return "Você resume o histórico de uma conversa de programação "
                + "para outra IA continuar EXATAMENTE de onde parou, "
                + "sem repetir trabalho. Responda em português "
                + "brasileiro, direto, com no máximo ~6000 caracteres. "
                + "Use EXATAMENTE estes títulos, nesta ordem, todos "
                + "obrigatórios (se um campo não tiver nada, escreva "
                + "\"nada registrado\" nele, nunca apague o título):\n"
                + "1. Objetivo atual\n"
                + "2. Etapa exata onde parou\n"
                + "3. Próximo passo pendente\n"
                + "4. Arquivos criados/alterados (caminhos)\n"
                + "5. Comandos já rodados no Termux/terminal e o "
                + "resultado de cada um (sucesso/erro, pacotes "
                + "instalados e versões)\n"
                + "6. Erros encontrados e como foram resolvidos "
                + "(ou não resolvidos)\n"
                + "7. Decisões do MK (modo, autonomia e escolhas)\n"
                + "8. O que NÃO fazer de novo\n"
                + "Regras: só fatos que estão no texto recebido; "
                + "NUNCA invente caminho, versão, comando ou resultado. "
                + "Preserve caminhos, comandos, nomes de pacotes, "
                + "versões e mensagens de erro exatamente como estão. "
                + "Seja específico na etapa onde parou e no próximo "
                + "passo: quem ler tem que continuar sem perguntar. "
                + "As mensagens mais recentes da conversa NÃO estão "
                + "neste texto (elas continuam na íntegra depois do "
                + "resumo), então não afirme estado final além do que "
                + "o texto mostra. Não use blocos de ferramenta, não "
                + "faça perguntas, entregue só o resumo.";
    }

    /**
     * Texto enviado ao modelo pra resumir: resumo anterior (se
     * houver, pra incorporar e atualizar) + parte antiga do
     * historico. Mensagem gigante entra cortada (inicio+fim) pra o
     * proprio pedido de resumo nao estourar o contexto.
     */
    public static String summaryUserPrompt(String previousSummary,
                                           List<String[]> oldMessages,
                                           String modeInfo) {
        StringBuilder sb = new StringBuilder();
        if (modeInfo != null && !modeInfo.isEmpty()) {
            sb.append("Contexto atual do app: ").append(modeInfo)
                    .append("\n\n");
        }
        if (previousSummary != null && !previousSummary.trim().isEmpty()) {
            sb.append("RESUMO ANTERIOR (incorpore, corrija e atualize "
                    + "com o que veio depois; nao duplique):\n")
                    .append(previousSummary.trim()).append("\n\n");
        }
        sb.append("HISTÓRICO ANTIGO PARA RESUMIR (")
                .append(oldMessages.size()).append(" mensagens):\n");
        for (String[] m : oldMessages) {
            if (sb.length() >= TRANSCRIPT_TOTAL_CAP) {
                sb.append("\n[restante do histórico antigo omitido "
                        + "pelo app por tamanho]\n");
                break;
            }
            String role = "assistant".equals(m[0]) ? "IA" : "MK/sistema";
            sb.append("\n[").append(role).append("] ")
                    .append(capMessage(m.length > 1 ? m[1] : ""))
                    .append("\n");
        }
        sb.append("\nAgora entregue o resumo nos 8 campos obrigatórios.");
        return sb.toString();
    }

    private static String capMessage(String text) {
        if (text == null) return "";
        if (text.length() <= TRANSCRIPT_MSG_CAP) return text;
        int head = TRANSCRIPT_MSG_CAP * 7 / 10;
        int tail = TRANSCRIPT_MSG_CAP - head;
        return text.substring(0, head)
                + "\n[... meio omitido pelo app por tamanho ...]\n"
                + text.substring(text.length() - tail);
    }

    /**
     * Bloco que entra no system prompt depois que existe resumo:
     * o resumo + regra de continuidade (conferir em vez de inventar
     * ou repetir comando ja feito).
     */
    public static String contextBlock(String summary) {
        if (summary == null || summary.trim().isEmpty()) return "";
        return "\nRESUMO DO HISTÓRICO ANTERIOR (as mensagens antigas "
                + "foram resumidas para economizar tokens; as "
                + "mensagens recentes seguem na íntegra na conversa, "
                + "depois deste resumo):\n"
                + summary.trim()
                + "\nREGRAS DE CONTINUIDADE: continue exatamente de "
                + "onde o resumo e as mensagens recentes indicam. "
                + "NÃO repita comandos já rodados nem reinstale "
                + "pacotes já instalados listados no resumo. Se "
                + "faltar um detalhe (conteúdo de arquivo, versão "
                + "instalada, estado do Termux), confira de verdade "
                + "antes de agir: releia o arquivo com read_file ou "
                + "rode um comando só de leitura no Termux (ex.: "
                + "--version, ls, cat, pkg list-installed) em vez "
                + "de inventar ou repetir um comando que muda o "
                + "estado. Se o resumo e uma mensagem recente "
                + "conflitarem, vale a mensagem recente. No modo "
                + "Perguntar (sem ferramentas), diga o que precisaria "
                + "conferir em vez de chutar.\n";
    }
}
