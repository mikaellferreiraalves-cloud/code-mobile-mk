package com.mk.codemobile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Catalogo de modelos de IA: listas vivas (OpenRouter publico, Gemini com a
 * chave do usuario) + snapshot embutido para funcionar offline.
 * Somente modelos de chat/codigo; musica/imagem ficam de fora da lista.
 */
public final class Models {
    private Models() {}

    public static final class Info {
        public String id;
        public String name;
        public long context;      // tokens, 0 = desconhecido
        public boolean free;
        public boolean vision;
        public boolean tools;
        public boolean recommended;

        Info(String id, String name, long context, boolean free,
             boolean vision, boolean tools, boolean recommended) {
            this.id = id; this.name = name; this.context = context;
            this.free = free; this.vision = vision; this.tools = tools;
            this.recommended = recommended;
        }

        public String contextLabel() {
            if (context <= 0) return "";
            if (context >= 1000000) {
                double m = context / 1000000.0;
                return (m == Math.floor(m) ? String.valueOf((int) m)
                        : String.format("%.1f", m).replace('.', ',')) + "M ctx";
            }
            return (context / 1000) + "k ctx";
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id); o.put("name", name); o.put("ctx", context);
                o.put("free", free); o.put("vision", vision);
                o.put("tools", tools); o.put("rec", recommended);
            } catch (Exception ignored) { }
            return o;
        }

        static Info fromJson(JSONObject o) {
            return new Info(o.optString("id"), o.optString("name"),
                    o.optLong("ctx"), o.optBoolean("free"),
                    o.optBoolean("vision"), o.optBoolean("tools"),
                    o.optBoolean("rec"));
        }
    }

    /** IDs Gemini com nivel gratuito conhecidos (dez/2026). */
    public static final Set<String> GEMINI_FREE = new HashSet<>(Arrays.asList(
            "gemini-helium", "gemini-4-hydrogen", "gemini-3.8-flash",
            "gemini-3.6-flash", "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite", "gemini-3-flash-preview",
            "gemini-2.5-flash", "gemini-2.5-flash-lite",
            "gemma-4-31b-it", "gemma-4-26b-a4b-it"));

    public static final String DEFAULT_GEMINI = "gemini-3.6-flash";
    public static final String DEFAULT_OPENROUTER = "openrouter/free";
    public static final String DEFAULT_COPILOT = CopilotTools.DEFAULT_MODEL;
    public static final String DEFAULT_ARENA = ArenaTools.DEFAULT_MODEL;

    public static List<Info> fallbackGemini() {
        List<Info> l = new ArrayList<>();
        l.add(new Info("gemini-3.6-flash", "Gemini 3.6 Flash", 1048576, true, true, true, true));
        l.add(new Info("gemini-3.8-flash", "Gemini 3.8 Flash", 1048576, true, true, true, false));
        l.add(new Info("gemini-helium", "Gemini Helium", 1048576, true, true, true, false));
        l.add(new Info("gemini-4-hydrogen", "Gemini 4 Hydrogen", 1048576, true, true, true, false));
        l.add(new Info("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", 1048576, true, true, true, false));
        l.add(new Info("gemini-3.1-flash-lite", "Gemini 3.1 Flash-Lite", 1048576, true, true, true, false));
        l.add(new Info("gemini-3-flash-preview", "Gemini 3 Flash Preview", 1048576, true, true, true, false));
        l.add(new Info("gemini-2.5-flash", "Gemini 2.5 Flash", 1048576, true, true, true, false));
        l.add(new Info("gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite", 1048576, true, true, true, false));
        l.add(new Info("gemma-4-31b-it", "Gemma 4 31B", 262144, true, false, false, false));
        l.add(new Info("gemma-4-26b-a4b-it", "Gemma 4 26B A4B", 262144, true, false, false, false));
        return l;
    }

    public static List<Info> fallbackOpenRouter() {
        List<Info> l = new ArrayList<>();
        l.add(new Info("openrouter/free", "Roteador Grátis (automático)", 200000, true, true, true, true));
        l.add(new Info("deepseek/deepseek-chat-v3-0324:free", "DeepSeek V3 (grátis)", 131072, true, false, true, false));
        l.add(new Info("deepseek/deepseek-r1:free", "DeepSeek R1 (grátis)", 163840, true, false, false, false));
        l.add(new Info("meta-llama/llama-3.3-70b-instruct:free", "Llama 3.3 70B (grátis)", 131072, true, false, true, false));
        l.add(new Info("google/gemini-2.0-flash-exp:free", "Gemini 2.0 Flash Exp (grátis)", 1048576, true, true, true, false));
        l.add(new Info("qwen/qwen-2.5-coder-32b-instruct:free", "Qwen 2.5 Coder 32B (grátis)", 131072, true, false, true, false));
        l.add(new Info("qwen/qwen3-235b-a22b:free", "Qwen3 235B (grátis)", 131072, true, false, true, false));
        l.add(new Info("mistralai/mistral-small-3.1-24b-instruct:free", "Mistral Small 3.1 (grátis)", 131072, true, true, true, false));
        l.add(new Info("google/gemma-3-27b-it:free", "Gemma 3 27B (grátis)", 131072, true, true, false, false));
        l.add(new Info("microsoft/phi-4:free", "Phi-4 (grátis)", 16384, true, false, false, false));
        l.add(new Info("openai/gpt-oss-120b:free", "GPT-OSS 120B (grátis)", 131072, true, false, true, false));
        l.add(new Info("openai/gpt-oss-20b:free", "GPT-OSS 20B (grátis)", 131072, true, false, true, false));
        l.add(new Info("z-ai/glm-4.5-air:free", "GLM 4.5 Air (grátis)", 131072, true, false, true, false));
        l.add(new Info("moonshotai/kimi-k2:free", "Kimi K2 (grátis)", 131072, true, false, true, false));
        return l;
    }

    /** Snapshot offline: so os conhecidos do Copilot Free. */
    public static List<Info> fallbackCopilot() {
        List<Info> l = new ArrayList<>();
        l.add(new Info("gpt-5-mini", "GPT-5 mini", 128000, true, true, true, true));
        l.add(new Info("claude-haiku-4.5", "Claude Haiku 4.5", 128000, true, true, true, false));
        l.add(new Info("gpt-4o", "GPT-4o", 128000, true, true, true, false));
        l.add(new Info("gpt-4.1", "GPT-4.1", 128000, true, true, true, false));
        l.add(new Info("auto", "Auto (Copilot escolhe)", 0, true, false, true, false));
        return l;
    }

    /** MK IA offline: um modelo, o tamanho escolhido nas Configuracoes. */
    public static List<Info> fallbackMkIa(String size) {
        List<Info> l = new ArrayList<>();
        l.add(new Info(MkIaTools.modelId(size), MkIaTools.modelName(size),
                4096, true, false, true, true));
        return l;
    }

    /** Fallback offline da Arena: o roteador automatico. */
    public static List<Info> fallbackArena() {
        List<Info> l = new ArrayList<>();
        l.add(new Info(ArenaTools.DEFAULT_MODEL,
                ArenaTools.displayName(ArenaTools.DEFAULT_MODEL),
                0, true, false, true, true));
        return l;
    }

    /** Lista viva da Arena: GET /v1/models com a chave do MK. */
    public static List<Info> fetchArena(String apiKey) throws Exception {
        String body;
        try {
            body = get(ArenaTools.BASE_URL + "/models", apiKey);
        } catch (Exception e) {
            String m = String.valueOf(e.getMessage());
            int code = m.startsWith("HTTP ")
                    ? Integer.parseInt(m.substring(5).trim()) : 0;
            throw new Exception(ArenaTools.friendlyHttpError(code, ""));
        }
        List<Info> out = new ArrayList<>();
        for (ArenaTools.Model m : ArenaTools.parseModels(body)) {
            // free=true aqui = pode enviar sem bloqueio do "so
            // gratis": o custo e da conta Arena do MK, nao ha
            // catalogo gratis confirmado como no OpenRouter.
            out.add(new Info(m.id, m.name, 0, true, false, true,
                    m.recommended));
        }
        if (out.isEmpty()) return fallbackArena();
        return out;
    }

    /** Lista viva da conta em api.githubcopilot.com/models. */
    public static List<Info> fetchCopilot(String token) throws Exception {
        CopilotAuth.Response r = CopilotAuth.get(
                CopilotTools.MODELS_URL, token, false);
        if (r.code < 200 || r.code >= 300) {
            throw new Exception(CopilotTools.friendlyHttpError(
                    r.code, r.body, r.retryAfter, r.rateReset));
        }
        List<CopilotTools.Model> parsed =
                CopilotTools.parseModels(r.body);
        if (parsed.isEmpty()) {
            throw new Exception("A lista de modelos do Copilot veio "
                    + "vazia pra esta conta. Confira se o Copilot Free "
                    + "está ativado nela.");
        }
        List<Info> out = new ArrayList<>();
        for (CopilotTools.Model m : parsed) {
            out.add(new Info(m.id, m.name, m.context, m.free,
                    m.vision, m.tools, m.recommended));
        }
        return out;
    }

    private static String get(String url, String bearer) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Accept", "application/json");
        if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? c.getInputStream()
                : c.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (in != null) {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
        }
        if (code < 200 || code >= 300) {
            throw new Exception("HTTP " + code);
        }
        return sb.toString();
    }

    /** Lista viva do OpenRouter (publica, nao precisa de chave). */
    public static List<Info> fetchOpenRouter() throws Exception {
        JSONObject root = new JSONObject(
                get("https://openrouter.ai/api/v1/models", null));
        JSONArray data = root.optJSONArray("data");
        List<Info> out = new ArrayList<>();
        boolean hasRouter = false;
        if (data != null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject m = data.optJSONObject(i);
                if (m == null) continue;
                String id = m.optString("id");
                if (id.isEmpty()) continue;
                JSONObject arch = m.optJSONObject("architecture");
                String modality = arch != null ? arch.optString("modality") : "";
                // Fora da lista de codigo: modelos que nao geram texto
                // (musica, imagem, audio de saida).
                if (!modality.isEmpty() && !modality.contains("->text")
                        && !modality.endsWith("text")) {
                    continue;
                }
                JSONObject pricing = m.optJSONObject("pricing");
                double prompt = parsePrice(pricing, "prompt");
                double completion = parsePrice(pricing, "completion");
                boolean free = prompt == 0 && completion == 0;
                boolean vision = modality.contains("image");
                JSONArray params = m.optJSONArray("supported_parameters");
                boolean tools = false;
                if (params != null) {
                    for (int j = 0; j < params.length(); j++) {
                        if ("tools".equals(params.optString(j))) tools = true;
                    }
                }
                if ("openrouter/free".equals(id)) hasRouter = true;
                out.add(new Info(id, m.optString("name", id),
                        m.optLong("context_length"), free, vision, tools,
                        "openrouter/free".equals(id)));
            }
        }
        if (!hasRouter) {
            out.add(0, new Info("openrouter/free",
                    "Roteador Grátis (automático)", 200000,
                    true, true, true, true));
        }
        sort(out);
        return out;
    }

    /** Lista viva do Gemini usando a chave do usuario. */
    public static List<Info> fetchGemini(String apiKey) throws Exception {
        JSONObject root = new JSONObject(get(
                "https://generativelanguage.googleapis.com/v1beta/models"
                        + "?pageSize=200&key=" + apiKey, null));
        JSONArray models = root.optJSONArray("models");
        List<Info> out = new ArrayList<>();
        if (models != null) {
            for (int i = 0; i < models.length(); i++) {
                JSONObject m = models.optJSONObject(i);
                if (m == null) continue;
                String name = m.optString("name");
                String id = name.startsWith("models/")
                        ? name.substring("models/".length()) : name;
                if (id.isEmpty()) continue;
                JSONArray methods = m.optJSONArray("supportedGenerationMethods");
                boolean chat = false;
                if (methods != null) {
                    for (int j = 0; j < methods.length(); j++) {
                        if ("generateContent".equals(methods.optString(j))) {
                            chat = true;
                        }
                    }
                }
                if (!chat) continue; // embeddings, imagem, audio etc.
                String display = m.optString("displayName", id);
                boolean free = GEMINI_FREE.contains(id);
                out.add(new Info(id, display, m.optLong("inputTokenLimit"),
                        free, true, true, DEFAULT_GEMINI.equals(id)));
            }
        }
        sort(out);
        return out;
    }

    private static double parsePrice(JSONObject pricing, String key) {
        if (pricing == null) return -1;
        try {
            return Double.parseDouble(pricing.optString(key, "-1"));
        } catch (Exception e) {
            return -1;
        }
    }

    private static void sort(List<Info> l) {
        l.sort(Comparator
                .comparing((Info i) -> !i.recommended)
                .thenComparing(i -> !i.free)
                .thenComparing(i -> i.name.toLowerCase()));
    }

    public static String toCache(List<Info> list) {
        JSONArray a = new JSONArray();
        for (Info i : list) a.put(i.toJson());
        return a.toString();
    }

    public static List<Info> fromCache(String json) {
        List<Info> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(Info.fromJson(o));
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Valida a chave do OpenRouter (GET /auth/key). */
    public static void validateOpenRouterKey(String apiKey) throws Exception {
        get("https://openrouter.ai/api/v1/auth/key", apiKey);
    }

    public static Info find(List<Info> list, String id) {
        for (Info i : list) if (i.id.equals(id)) return i;
        return null;
    }
}
