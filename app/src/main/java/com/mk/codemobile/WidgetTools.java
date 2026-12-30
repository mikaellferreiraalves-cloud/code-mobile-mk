package com.mk.codemobile;

/**
 * Widget de acoes rapidas (1.4.1): acoes internas do widget da tela
 * inicial. Deep link interno seguro: so o nome da acao viaja no
 * intent, nunca token, chave ou caminho de arquivo.
 */
public final class WidgetTools {

    private WidgetTools() { }

    public static final String EXTRA_ACTION = "cmk_action";
    public static final String ACTION_NEW_CHAT = "nova_conversa";
    public static final String ACTION_LAST_CHAT = "ultima_conversa";
    public static final String ACTION_LAST_PROJECT = "ultimo_projeto";
    public static final String ACTION_OPEN_APP = "abrir_app";

    public static boolean isValidAction(String action) {
        return ACTION_NEW_CHAT.equals(action)
                || ACTION_LAST_CHAT.equals(action)
                || ACTION_LAST_PROJECT.equals(action)
                || ACTION_OPEN_APP.equals(action);
    }

    /** Normaliza o que veio do intent; invalido vira abrir o app. */
    public static String normalize(String action) {
        return isValidAction(action) ? action : ACTION_OPEN_APP;
    }

    public static String label(String action) {
        switch (normalize(action)) {
            case ACTION_NEW_CHAT: return "Nova conversa";
            case ACTION_LAST_CHAT: return "Última conversa";
            case ACTION_LAST_PROJECT: return "Último projeto";
            default: return "Abrir app";
        }
    }
}
