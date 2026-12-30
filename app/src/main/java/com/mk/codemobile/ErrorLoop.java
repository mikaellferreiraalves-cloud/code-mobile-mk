package com.mk.codemobile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Parada por erro repetido (1.3.0): impede a IA de queimar o limite
 * de pedidos repetindo o mesmo comando com o mesmo erro.
 *
 * Assinatura = ferramenta + comando normalizado + inicio do erro
 * normalizado (sem numeros de linha, timestamps, PIDs e caminhos
 * temporarios). Codigo de saida sozinho nao conta.
 *
 * 1a repeticao (mesmo erro pela 2a vez): WARN - o app injeta aviso
 * no contexto mandando mudar de estrategia, sem parar o loop.
 * 2a repeticao (3a vez): STOP - para e devolve o controle pro MK.
 * Guarda as ultimas 2 assinaturas + contagem por assinatura, entao
 * ping-pong Erro A -> B -> A -> B tambem e pego. Sucesso do mesmo
 * comando limpa a contagem dele.
 *
 * Classe pura (sem Android) pra testar na VM.
 */
public final class ErrorLoop {
    public static final int NONE = 0;
    public static final int WARN = 1;
    public static final int STOP = 2;

    /** Teto do trecho de erro usado na assinatura. */
    static final int ERROR_CAP_CHARS = 400;

    /** Espera curta antes da unica nova tentativa em erro 503. */
    public static final long RETRY_503_DELAY_MS = 2_500L;

    /**
     * 503 (servidor lotado, "high demand" do Gemini/Gemma no POCO):
     * tenta de novo 1x so, e nunca depois que parte da resposta ja
     * chegou (streaming parcial duplicaria o texto).
     */
    public static boolean shouldRetryHttp(int code, int attempt,
                                          boolean receivedAny) {
        return code == 503 && attempt == 0 && !receivedAny;
    }

    private final List<String> lastTwo = new ArrayList<>();
    private final Map<String, Integer> counts = new HashMap<>();

    /**
     * Registra o resultado de uma ferramenta.
     * Retorna NONE, WARN (1a repeticao) ou STOP (2a repeticao).
     */
    public int onResult(String tool, String command, String result,
                        boolean isError) {
        String sig = signature(tool, command, isError ? result : "");
        if (!isError) {
            // Mesmo comando deu certo: zera a contagem dele.
            counts.remove(signature(tool, command, null));
            counts.keySet().removeIf(k -> k.startsWith(
                    signature(tool, command, null) + "|"));
            return NONE;
        }
        int seen = counts.getOrDefault(sig, 0);
        counts.put(sig, seen + 1);
        lastTwo.add(sig);
        while (lastTwo.size() > 2) lastTwo.remove(0);
        if (seen >= 2) return STOP;
        if (seen == 1) return WARN;
        return NONE;
    }

    /** Ultimas 2 assinaturas de erro (diagnostico/teste). */
    public List<String> lastTwo() {
        return new ArrayList<>(lastTwo);
    }

    /**
     * Assinatura estavel do erro. result null = assinatura so do
     * comando (prefixo usado pra limpar no sucesso).
     */
    public static String signature(String tool, String command,
                                   String result) {
        String base = (tool == null ? "" : tool.trim().toLowerCase(Locale.ROOT))
                + "|" + normalize(command == null ? "" : command);
        if (result == null) return base;
        String err = result.length() > ERROR_CAP_CHARS
                ? result.substring(0, ERROR_CAP_CHARS) : result;
        return base + "|" + normalize(err);
    }

    /**
     * Normaliza pra comparar: minusculas, sem timestamps/datas, sem
     * PIDs, sem numeros de linha, sem caminhos temporarios, espacos
     * colapsados. Numeros soltos viram # (exit code sozinho nao
     * diferencia assinatura).
     */
    static String normalize(String s) {
        String t = s.toLowerCase(Locale.ROOT);
        // Caminhos temporarios e de cache (mudam a cada execucao).
        t = t.replaceAll("(/tmp|/data/data/[^\\s]*/cache|/var/folders)"
                + "[^\\s:'\"]*", "<tmp>");
        // Datas e horas.
        t = t.replaceAll("\\d{4}-\\d{2}-\\d{2}([ t]\\d{2}:\\d{2}(:\\d{2})?)?",
                "<data>");
        t = t.replaceAll("\\b\\d{2}:\\d{2}(:\\d{2})?\\b", "<hora>");
        // PID / processo.
        t = t.replaceAll("\\b(pid|processo|process)\\s*[:=#]?\\s*\\d+",
                "$1 #");
        // Numeros de linha: "linha 42", "line 42", "arquivo.java:42".
        t = t.replaceAll("\\b(linha|line)\\s+\\d+", "$1 #");
        t = t.replaceAll("(:\\d+)+\\b", ":#");
        // Hex longo (enderecos, hashes curtos de execucao).
        t = t.replaceAll("\\b0x[0-9a-f]+\\b", "<hex>");
        // Numeros restantes nao diferenciam o erro.
        t = t.replaceAll("\\d+", "#");
        return t.replaceAll("\\s+", " ").trim();
    }
}
