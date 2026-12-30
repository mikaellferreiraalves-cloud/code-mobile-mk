package com.mk.codemobile;

import java.util.regex.Pattern;

/**
 * Comando que deixa processo em segundo plano (servidor) nao pode
 * travar o turno (1.3.3, bug provado no POCO em 2026-12-28):
 * a IA rodou `pkill ...; cd ... && nohup python3 servidor.py 8082
 * > ponte.log 2>&1 &` e o app ficou esperando o resultado do
 * RUN_COMMAND para sempre; a fila nunca mais andou.
 *
 * Duas defesas aqui (classe pura, testavel):
 * 1. isBackground(): detecta & final, nohup/setsid/disown e subida
 *    de servidor conhecida mesmo sem &. Quem executa envolve o
 *    script com nohup (backgroundWrap) e devolve rapido, avisando
 *    a IA para conferir com curl/log. NUNCA setsid: na 1.3.3 o
 *    wrap com setsid fazia o servidor abrir e morrer segundos
 *    depois no POCO (hipotese forte: nova sessao desgrudada e
 *    morta pelo Android/Termux ao fim da sessao RUN_COMMAND);
 *    o padrao que sobrevivia na 1.3.2 era nohup ... & simples.
 * 2. watchdogRelease(): comando sem NENHUMA saida por tempo demais
 *    libera o turno (sem matar o processo no Termux). Comando com
 *    saida continua nao e interrompido; instalacao/download tem
 *    janela maior porque pode ficar quieto legitimo.
 */
public final class BgCommand {
    private BgCommand() { }

    /** Sem saida por este tempo, o turno e liberado (comando comum). */
    public static final long SILENCE_LIMIT_MS = 90_000L;
    /** Instalacao/download/clone: janela de silencio maior. */
    public static final long SILENCE_LIMIT_LONG_MS = 240_000L;

    private static final Pattern BG_WORD = Pattern.compile(
            "(^|[;&|\\s])(nohup|setsid|disown)(\\s|$)");
    private static final Pattern SERVER = Pattern.compile(
            "(http\\.server|servidor\\.py|server\\.py|"
            + "npm\\s+(run\\s+)?(dev|start)|yarn\\s+(dev|start)|"
            + "php\\s+-S|flask\\s+run|uvicorn|gunicorn|"
            + "python3?\\s+-m\\s+http\\.server|"
            + "node\\s+[^;&|]*server[^;&|]*\\.js)");
    private static final Pattern LONG_QUIET = Pattern.compile(
            "(apt|pkg\\s+(install|upgrade)|pip3?\\s+install|"
            + "npm\\s+(install|i\\s)|git\\s+clone|curl|wget|"
            + "gradle|javac|aapt2|d8\\s)");

    /**
     * O comando deixa processo rodando em segundo plano (ou e um
     * servidor que nunca termina sozinho)?
     */
    public static boolean isBackground(String cmd) {
        if (cmd == null) return false;
        String c = cmd.trim();
        if (c.isEmpty()) return false;
        // Termina com & simples (nao &&, nao redirecionamento 2>&1).
        String tail = c;
        while (tail.endsWith(";")) {
            tail = tail.substring(0, tail.length() - 1).trim();
        }
        if (tail.endsWith("&") && !tail.endsWith("&&")
                && !tail.endsWith(">&") && !tail.endsWith("2>&1")) {
            return true;
        }
        if (BG_WORD.matcher(c).find()) return true;
        // Servidor conhecido sem &: bloquearia o turno para sempre.
        // So conta se nao for uma consulta/parada (curl, pkill, kill).
        String low = c.toLowerCase();
        if (SERVER.matcher(low).find()
                && !low.contains("curl") && !low.contains("pkill")
                && !low.contains("kill ") && !low.contains("--help")) {
            return true;
        }
        return false;
    }

    /** Janela de silencio tolerada para este comando. */
    public static long silenceLimitMs(String cmd) {
        if (cmd != null
                && LONG_QUIET.matcher(cmd.toLowerCase()).find()) {
            return SILENCE_LIMIT_LONG_MS;
        }
        return SILENCE_LIMIT_MS;
    }

    /**
     * Watchdog: liberar o turno porque o comando ficou sem nenhuma
     * saida (nem retorno) alem da janela? Saida recente = continua
     * esperando ate o timeout total. Nunca libera antes da janela
     * nem depois do timeout total (esse caminho ja existe).
     */
    public static boolean watchdogRelease(String cmd, long startedAtMs,
            long lastOutputAtMs, long nowMs, int timeoutSec) {
        long limit = silenceLimitMs(cmd);
        long silentFor = nowMs - Math.max(startedAtMs, lastOutputAtMs);
        long elapsed = nowMs - startedAtMs;
        if (elapsed < limit || silentFor < limit) return false;
        // Se o timeout total esta prestes a fechar, deixa ele fechar.
        if (timeoutSec > 0 && elapsed >= timeoutSec * 1000L - 1000L) {
            return false;
        }
        return true;
    }

    /**
     * Envolve o script do comando em segundo plano do jeito que
     * sobrevivia no POCO (1.3.2): nohup ... >log 2>&1 &, SEM
     * setsid/disown forcado (1.3.4: setsid matava o servidor
     * segundos depois). Antes, tenta termux-wake-lock para segurar
     * o Termux acordado; se o comando nao existir, segue sem erro
     * e sem wake-unlock automatico. Retorna apos espera curta
     * (capturar erro de subida/URL no log) escrevendo o exit.
     * Se o comando do usuario ja tem nohup/& dentro do script, o
     * nohup externo so envolve o script inteiro: nao quebra.
     */
    public static String backgroundWrap(String scriptPath, String logPath,
            String exitPath) {
        return "{ command -v termux-wake-lock >/dev/null 2>&1"
                + " && termux-wake-lock; "
                + "nohup bash " + quote(scriptPath)
                + " > " + quote(logPath) + " 2>&1 & "
                + "sleep 2; echo 0 > " + quote(exitPath) + "; }";
    }

    /** Aviso devolvido a IA quando o comando ficou em segundo plano. */
    public static String backgroundNote() {
        return "\n[Code Mobile MK] O comando deixou processo rodando "
                + "em segundo plano (servidor, via nohup e "
                + "termux-wake-lock se existir) e o turno foi liberado "
                + "sem esperar ele terminar. Isso NAO prova que subiu: "
                + "espere 2s e confira com curl + grep no titulo/"
                + "resposta esperada e/ou lendo o log que o comando "
                + "gravou (ex.: ponte.log). So afirme sucesso se a "
                + "conferencia confirmar; codigo de saida diferente "
                + "de 0 ou grep sem achar = mostre o erro de verdade, "
                + "nunca invente confirmacao. Nunca use setsid para "
                + "subir servidor (morre segundos depois no Android); "
                + "use nohup ... >log 2>&1 &. Para parar depois, "
                + "use pkill com colchete no padrao, ex.: "
                + "pkill -f \"[s]ervidor.py 8082\" (nunca o padrao puro, "
                + "que casa com a propria linha de comando e se mata).";
    }

    private static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }
}
