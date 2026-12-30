package com.mk.codemobile;

import java.util.ArrayList;
import java.util.List;

/**
 * Provedor Arena (platform.arena.ai): API compativel com OpenAI.
 * Base https://api.arena.ai/v1, POST /chat/completions,
 * GET /models, Authorization Bearer. A chave e colada pelo MK
 * no app e fica cifrada no aparelho; nunca vai pro chat/log.
 */
public final class ArenaTools {
    private ArenaTools() {}

    public static final String BASE_URL = "https://api.arena.ai/v1";
    public static final String DEFAULT_MODEL = "arena-auto";

    /** Modelo da lista viva /v1/models (parse sem org.json, testavel). */
    public static final class Model {
        public final String id;
        public final String name;
        public final boolean recommended;
        Model(String id, String name, boolean recommended) {
            this.id = id; this.name = name; this.recommended = recommended;
        }
    }

    /**
     * Extrai os ids de modelo da resposta OpenAI-compatível
     * {"data":[{"id":"arena-auto",...},...]}. Tolerante: sem
     * data, devolve lista vazia (o chamador usa o fallback).
     */
    public static List<Model> parseModels(String json) {
        List<Model> out = new ArrayList<>();
        if (json == null) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        java.util.Set<String> seen = new java.util.HashSet<>();
        while (m.find()) {
            String id = m.group(1).trim();
            if (id.isEmpty() || !seen.add(id)) continue;
            out.add(new Model(id, displayName(id),
                    DEFAULT_MODEL.equals(id)));
        }
        out.sort((a, b) -> a.recommended == b.recommended
                ? a.id.compareToIgnoreCase(b.id)
                : a.recommended ? -1 : 1);
        return out;
    }

    public static String displayName(String id) {
        if (DEFAULT_MODEL.equals(id)) return "Arena Auto (automático)";
        return id;
    }

    /** Erro HTTP da Arena em português simples, sem vazar chave. */
    public static String friendlyHttpError(int code, String detail) {
        String base;
        switch (code) {
            case 401:
                base = "Chave da Arena recusada (401). Confira se "
                        + "colou a chave certa em Configurações > Arena.";
                break;
            case 402:
                base = "Sem saldo na Arena (402). Confira créditos "
                        + "na sua conta em platform.arena.ai.";
                break;
            case 403:
                base = "A Arena recusou este modelo ou pedido (403). "
                        + "Troque de modelo no seletor ou confira as "
                        + "restrições da sua conta.";
                break;
            case 404:
                base = "Modelo não encontrado na Arena (404). Abra o "
                        + "seletor de modelos e escolha outro.";
                break;
            case 429:
                base = "Limite da Arena atingido (429). Espere um "
                        + "pouco ou troque de modelo/provedor.";
                break;
            default:
                base = code >= 500
                        ? "O servidor da Arena falhou (" + code
                                + "). Tente de novo em instantes."
                        : "Erro HTTP " + code + " ao falar com a Arena.";
        }
        return detail == null || detail.trim().isEmpty()
                ? base : base + "\nDetalhe: " + detail.trim();
    }
}
