package com.mk.codemobile;

/**
 * Decisao de semear os arquivos de exemplo (1.3.1, bug P0).
 *
 * Antes, ensureSampleProject() recriava README/main.py/index.html/
 * app.js/MeuAppAndroid sempre que o workspace abria sem arquivo
 * visivel: o MK apagou mais de 10 vezes e voltava tudo. Agora os
 * exemplos sao criados uma unica vez na vida do app (flag
 * persistida); workspace vazio e estado valido.
 *
 * Classe pura pra testar na VM.
 */
public final class Samples {
    private Samples() {}

    public enum Decision {
        /** Primeira abertura de verdade: criar exemplos e ligar a flag. */
        SEED,
        /** Instalacao existente: so ligar a flag, nao criar nada. */
        MARK_ONLY,
        /** Flag ja ligada: nunca mais recriar. */
        NOTHING
    }

    /**
     * @param flagSet        flag samplesSeeded ja persistida
     * @param workspaceHasContent workspace tem qualquer conteudo
     * @param hasExistingState ja existe sessao/config salva (app ja
     *                         foi usado, mesmo com workspace vazio)
     */
    public static Decision decide(boolean flagSet,
                                  boolean workspaceHasContent,
                                  boolean hasExistingState) {
        return decide(flagSet, false, workspaceHasContent, hasExistingState);
    }

    /**
     * Decisao completa (1.3.2): flag OU marcador em arquivo
     * (.code-mobile/exemplos-criados) significam "exemplos ja
     * existiram" e nunca recriam, mesmo se um dos dois se perder
     * (apply assincrono morto ao fechar todos os apps, workspace
     * trocado/migrado). Qualquer estado salvo (qualquer chave em
     * prefs, sessao, marcador) e instalacao existente: nunca SEED.
     */
    public static Decision decide(boolean flagSet,
                                  boolean markerSet,
                                  boolean workspaceHasContent,
                                  boolean hasExistingState) {
        if (flagSet || markerSet) return Decision.NOTHING;
        if (workspaceHasContent || hasExistingState) {
            return Decision.MARK_ONLY;
        }
        return Decision.SEED;
    }

    /**
     * Copia de "faltantes" do outro workspace (privado x Documentos)
     * so numa instalacao sem nenhum estado. Com flag, marcador ou
     * qualquer estado salvo, copiar ressuscitaria arquivo que o MK
     * apagou de proposito no workspace atual (copia velha no outro).
     */
    public static boolean shouldCopyMissingWorkspace(boolean flagSet,
                                                     boolean markerSet,
                                                     boolean hasExistingState) {
        return !flagSet && !markerSet && !hasExistingState;
    }
}
