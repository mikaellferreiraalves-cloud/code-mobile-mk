package com.mk.codemobile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Cliente de IA: Gemini, OpenRouter, GitHub Copilot ou qualquer API
 * compativel com OpenAI. No Copilot, apiKey e o token OAuth do login
 * (guardado cifrado; nunca registrado).
 * Usa HttpURLConnection + org.json do framework (sem dependencias).
 * A chave nunca e registrada em log.
 */
public final class AiEngine {
    private AiEngine() {}

    public static final String PROVIDER_GEMINI = "Gemini";
    public static final String PROVIDER_OPENROUTER = "OpenRouter";
    public static final String PROVIDER_OPENAI = "OpenAI-compatível";
    public static final String PROVIDER_COPILOT = "GitHub Copilot";
    public static final String PROVIDER_MKIA = "MK IA (offline)";
    public static final String PROVIDER_ARENA = "Arena";

    /** Tokens da ultima chamada, quando o provedor informa (usage). 0 = nao informado. */
    public static volatile long lastUsageTokens = 0;

    public static void resetUsage() { lastUsageTokens = 0; }

    // Conexao ativa (streaming ou post). O botao Parar chama
    // cancelActive() de outra thread: fechar o stream + disconnect
    // interrompe o readLine()/getResponseCode() bloqueados. Sem isso
    // o cancelamento so era percebido quando a proxima linha do SSE
    // chegava (readTimeout de 180s) e a tela ficava em "Parando..."
    // por minutos (MK, 2026-12-27 19:28).
    private static volatile HttpURLConnection activeConn;
    private static volatile InputStream activeStream;
    private static volatile boolean cancelRequested = false;

    public static void cancelActive() {
        cancelRequested = true;
        InputStream in = activeStream;
        if (in != null) {
            try { in.close(); } catch (Exception ignored) { }
        }
        HttpURLConnection conn = activeConn;
        if (conn != null) {
            try { conn.disconnect(); } catch (Exception ignored) { }
        }
    }

    private static void registerActive(HttpURLConnection conn) {
        cancelRequested = false;
        activeStream = null;
        activeConn = conn;
    }

    private static void clearActive(HttpURLConnection conn) {
        if (activeConn == conn) {
            activeConn = null;
            activeStream = null;
        }
    }

    /** Erro HTTP com codigo, pra decidir o retry unico do 503. */
    private static final class HttpErrorException extends Exception {
        final int code;
        HttpErrorException(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    /** Espera curta do retry 503, desistindo na hora se cancelar. */
    private static boolean sleepBefore503Retry(TokenCallback callback) {
        long end = System.currentTimeMillis()
                + ErrorLoop.RETRY_503_DELAY_MS;
        while (System.currentTimeMillis() < end) {
            if (cancelRequested
                    || (callback != null && callback.cancelled())) {
                return false;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return !cancelRequested
                && (callback == null || !callback.cancelled());
    }


    private static void captureUsage(JSONObject resp) {
        try {
            JSONObject meta = resp.optJSONObject("usageMetadata");
            if (meta != null && meta.optLong("totalTokenCount") > 0) {
                lastUsageTokens = meta.optLong("totalTokenCount");
                return;
            }
            JSONObject usage = resp.optJSONObject("usage");
            if (usage != null && usage.optLong("total_tokens") > 0) {
                lastUsageTokens = usage.optLong("total_tokens");
            }
        } catch (Exception ignored) { }
    }

    /** history: lista de {role ("user"/"assistant"), texto}. Retorna a resposta. */
    public static String chat(String provider, String baseUrl, String model, String apiKey,
                              String system, List<String[]> history) throws Exception {
        return chat(provider, baseUrl, model, apiKey, system, history, 0);
    }

    /** maxTokens > 0 limita a resposta (usado na completacao inline). */
    public static String chat(String provider, String baseUrl, String model, String apiKey,
                              String system, List<String[]> history, int maxTokens) throws Exception {
        if (PROVIDER_GEMINI.equals(provider)) {
            return chatGemini(model, apiKey, system, history, maxTokens);
        }
        return chatOpenAi(baseFor(provider, baseUrl), model, apiKey,
                system, history, maxTokens);
    }

    /** Recebe o texto acumulado a cada pedaco do streaming. */
    public interface TokenCallback {
        void onToken(String cumulative);
        boolean cancelled();
    }

    /** Chat com streaming (SSE): Gemini streamGenerateContent / OpenAI stream. */
    public static String chatStream(String provider, String baseUrl, String model,
                                    String apiKey, String system,
                                    List<String[]> history,
                                    TokenCallback callback) throws Exception {
        return chatStream(provider, baseUrl, model, apiKey, system,
                history, 0, callback);
    }

    /**
     * Streaming com teto de resposta. Na MK IA local o teto evita
     * ela tagarelar por minutos no POCO (1.4.12); 0 = sem teto.
     */
    public static String chatStream(String provider, String baseUrl, String model,
                                    String apiKey, String system,
                                    List<String[]> history, int maxTokens,
                                    TokenCallback callback) throws Exception {
        if (PROVIDER_GEMINI.equals(provider)) {
            return streamGemini(model, apiKey, system, history, callback);
        }
        return streamOpenAi(baseFor(provider, baseUrl), model, apiKey,
                system, history, maxTokens,
                PROVIDER_MKIA.equals(provider), callback);
    }

    /**
     * Texto JSON sem transformar null em "null". O llama-server
     * manda delta.content=null no primeiro chunk (role), e
     * JSONObject.optString devolve a string "null": era o
     * "nullOi, eu sou..." visto no POCO (1.4.11).
     */
    static String jsonText(JSONObject obj, String key) {
        if (obj == null || obj.isNull(key)) return "";
        return MkIaPrompt.deltaText(obj.opt(key));
    }

    private static String baseFor(String provider, String baseUrl) {
        if (PROVIDER_OPENROUTER.equals(provider)) {
            return "https://openrouter.ai/api/v1";
        }
        if (PROVIDER_COPILOT.equals(provider)) {
            return CopilotTools.API_BASE;
        }
        if (PROVIDER_MKIA.equals(provider)) {
            return MkIaTools.BASE_URL;
        }
        if (PROVIDER_ARENA.equals(provider)) {
            return ArenaTools.BASE_URL;
        }
        return trimSlash(baseUrl == null || baseUrl.trim().isEmpty()
                ? "https://api.openai.com/v1" : baseUrl.trim());
    }

    private static String streamGemini(String model, String apiKey, String system,
                                       List<String[]> history,
                                       TokenCallback callback) throws Exception {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                + model + ":streamGenerateContent?alt=sse&key=" + apiKey;
        JSONObject body = new JSONObject();
        body.put("systemInstruction", new JSONObject()
                .put("parts", new JSONArray().put(new JSONObject().put("text", system))));
        JSONArray contents = new JSONArray();
        for (String[] msg : history) {
            contents.put(new JSONObject()
                    .put("role", "assistant".equals(msg[0]) ? "model" : "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", msg[1]))));
        }
        body.put("contents", contents);
        StringBuilder full = new StringBuilder();
        readSse(url, null, body, data -> {
            JSONObject chunk = new JSONObject(data);
            captureUsage(chunk);
            JSONArray candidates = chunk.optJSONArray("candidates");
            if (candidates != null && candidates.length() > 0) {
                JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
                JSONArray parts = content != null ? content.optJSONArray("parts") : null;
                if (parts != null) {
                    for (int i = 0; i < parts.length(); i++) {
                        full.append(jsonText(parts.getJSONObject(i), "text"));
                    }
                }
            }
            callback.onToken(full.toString());
        }, callback);
        return full.toString();
    }

    private static String streamOpenAi(String base, String model, String apiKey,
                                       String system, List<String[]> history,
                                       int maxTokens, boolean mkIa,
                                       TokenCallback callback) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", model);
        body.put("stream", true);
        if (maxTokens > 0) body.put("max_tokens", maxTokens);
        if (mkIa) {
            // llama-server: reusa o prefixo ja processado (prompt
            // de sistema estavel) e fixa o slot unico, pra nao
            // reler tudo a cada mensagem (1.4.12).
            body.put("cache_prompt", true);
            body.put("id_slot", 0);
        }
        // include_usage: OpenRouter/OpenAI aceitam; servidor compativel
        // generico pode recusar campo desconhecido, entao so onde e seguro.
        if (base.contains("openrouter.ai") || base.contains("api.openai.com")
                || base.contains("api.arena.ai")) {
            try {
                body.put("stream_options",
                        new JSONObject().put("include_usage", true));
            } catch (Exception ignored) { }
        }
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", system));
        for (String[] msg : history) {
            messages.put(new JSONObject().put("role", msg[0]).put("content", msg[1]));
        }
        body.put("messages", messages);
        StringBuilder full = new StringBuilder();
        readSse(base + "/chat/completions", apiKey, body, data -> {
            if ("[DONE]".equals(data.trim())) return;
            JSONObject chunk = new JSONObject(data);
            captureUsage(chunk);
            JSONArray choices = chunk.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                if (delta != null) full.append(jsonText(delta, "content"));
            }
            callback.onToken(full.toString());
        }, callback);
        return full.toString();
    }

    private interface SseHandler { void onData(String data) throws Exception; }

    /** Headers por destino. Copilot: identificacao honesta deste
     *  app (nao finge ser VS Code). */
    private static void applyHeaders(HttpURLConnection conn, String url) {
        conn.setRequestProperty("User-Agent", CopilotTools.USER_AGENT);
        if (url.contains("api.githubcopilot.com")) {
            conn.setRequestProperty("Copilot-Integration-Id",
                    CopilotTools.INTEGRATION_ID);
            conn.setRequestProperty("Editor-Version",
                    CopilotTools.EDITOR_VERSION);
        }
    }

    private static String httpError(HttpURLConnection conn, int code,
                                    String url, String text) {
        if (url.contains("api.arena.ai")) {
            String detail = "";
            try {
                JSONObject err = new JSONObject(text).optJSONObject("error");
                if (err != null) detail = err.optString("message");
            } catch (Exception ignored) { }
            return ArenaTools.friendlyHttpError(code, detail);
        }
        if (url.contains("api.githubcopilot.com")) {
            String retry = conn.getHeaderField("Retry-After");
            String reset = conn.getHeaderField("x-ratelimit-reset");
            if (reset == null) {
                reset = conn.getHeaderField("X-RateLimit-Reset");
            }
            return CopilotTools.friendlyHttpError(code, text,
                    retry == null ? "" : retry,
                    reset == null ? "" : reset);
        }
        return friendlyError(code, text);
    }

    /**
     * Streaming com retry unico em 503 (servidor lotado) antes de
     * qualquer pedaco chegar. Depois de texto parcial, nao repete:
     * duplicaria a resposta na tela.
     */
    private static void readSse(String url, String bearer, JSONObject body,
                                SseHandler handler, TokenCallback callback) throws Exception {
        for (int attempt = 0; ; attempt++) {
            boolean[] receivedAny = {false};
            try {
                readSseOnce(url, bearer, body, handler, callback,
                        receivedAny);
                return;
            } catch (HttpErrorException e) {
                if (!ErrorLoop.shouldRetryHttp(e.code, attempt,
                        receivedAny[0])) {
                    throw e;
                }
                if (!sleepBefore503Retry(callback)) return;
            }
        }
    }

    private static void readSseOnce(String url, String bearer, JSONObject body,
                                SseHandler handler, TokenCallback callback,
                                boolean[] receivedAny) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        registerActive(conn);
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(30_000);
        conn.setReadTimeout(180_000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("Accept", "text/event-stream");
        applyHeaders(conn, url);
        if (bearer != null && !bearer.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + bearer);
        }
        // Leitura numa thread separada + fila: readLine() bloqueado
        // (rede parada, sem linha nova do SSE) NAO destrava de forma
        // confiavel fechando o stream de outra thread, e o
        // cancelamento so era percebido na proxima linha (ate 180s
        // de "Parando...", MK 2026-12-27 19:28). Aqui a thread do
        // agente faz poll de 300ms na fila e retorna na hora ao
        // cancelar; a leitora (daemon) morre no disconnect/timeout.
        java.util.concurrent.LinkedBlockingQueue<Object> queue =
                new java.util.concurrent.LinkedBlockingQueue<>();
        final Object EOF = new Object();
        Thread reader = new Thread(() -> {
            try {
                byte[] payload = body.toString()
                        .getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload);
                }
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    String text = readAll(conn.getErrorStream());
                    queue.offer(new HttpErrorException(code,
                            httpError(conn, code, url, text)));
                    return;
                }
                InputStream in = conn.getInputStream();
                activeStream = in;
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        queue.offer(line);
                    }
                }
                queue.offer(EOF);
            } catch (Exception e) {
                queue.offer(e);
            }
        });
        reader.setDaemon(true);
        reader.start();
        try {
            while (true) {
                if (cancelRequested || callback.cancelled()) {
                    cancelActive();
                    return;
                }
                Object item = queue.poll(300,
                        java.util.concurrent.TimeUnit.MILLISECONDS);
                if (item == null) continue;
                if (item == EOF) return;
                if (item instanceof Exception) {
                    if (cancelRequested || callback.cancelled()) return;
                    throw (Exception) item;
                }
                String line = (String) item;
                if (line.startsWith("data:")) {
                    receivedAny[0] = true;
                    handler.onData(line.substring(5).trim());
                }
            }
        } finally {
            clearActive(conn);
            try { conn.disconnect(); } catch (Exception ignored) { }
        }
    }

    /** Analise de imagem (print de tela) com modelo multimodal. */
    public static String chatVision(String provider, String baseUrl, String model,
                                    String apiKey, String system, String prompt,
                                    byte[] jpeg) throws Exception {
        if (PROVIDER_MKIA.equals(provider)) {
            throw new Exception("A MK IA nao enxerga imagem. "
                    + "Pra analisar print, troque pra Gemini ou Copilot "
                    + "no seletor de modelo.");
        }
        String b64 = android.util.Base64.encodeToString(jpeg,
                android.util.Base64.NO_WRAP);
        if (PROVIDER_GEMINI.equals(provider)) {
            String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                    + model + ":generateContent?key=" + apiKey;
            JSONObject body = new JSONObject();
            body.put("systemInstruction", new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put("text", system))));
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("text", prompt));
            parts.put(new JSONObject().put("inlineData", new JSONObject()
                    .put("mimeType", "image/jpeg").put("data", b64)));
            body.put("contents", new JSONArray().put(new JSONObject()
                    .put("role", "user").put("parts", parts)));
            JSONObject resp = post(url, null, body);
            captureUsage(resp);
            JSONArray candidates = resp.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) {
                throw new Exception("Sem resposta da análise de imagem.");
            }
            JSONArray outParts = candidates.getJSONObject(0)
                    .getJSONObject("content").optJSONArray("parts");
            StringBuilder sb = new StringBuilder();
            if (outParts != null) {
                for (int i = 0; i < outParts.length(); i++) {
                    sb.append(jsonText(outParts.getJSONObject(i), "text"));
                }
            }
            return sb.toString();
        }
        String base = baseFor(provider, baseUrl);
        JSONObject body = new JSONObject();
        body.put("model", model);
        JSONArray content = new JSONArray();
        content.put(new JSONObject().put("type", "text").put("text", prompt));
        content.put(new JSONObject().put("type", "image_url")
                .put("image_url", new JSONObject()
                        .put("url", "data:image/jpeg;base64," + b64)));
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", system));
        messages.put(new JSONObject().put("role", "user").put("content", content));
        body.put("messages", messages);
        JSONObject resp = post(base + "/chat/completions", apiKey, body);
        captureUsage(resp);
        JSONArray choices = resp.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new Exception("Sem resposta da análise de imagem.");
        }
        return jsonText(choices.getJSONObject(0).getJSONObject("message"), "content");
    }

    private static String trimSlash(String s) {
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String chatGemini(String model, String apiKey, String system,
                                     List<String[]> history, int maxTokens) throws Exception {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                + model + ":generateContent?key=" + apiKey;
        JSONObject body = new JSONObject();
        body.put("systemInstruction", new JSONObject()
                .put("parts", new JSONArray().put(new JSONObject().put("text", system))));
        JSONArray contents = new JSONArray();
        for (String[] msg : history) {
            contents.put(new JSONObject()
                    .put("role", "assistant".equals(msg[0]) ? "model" : "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", msg[1]))));
        }
        body.put("contents", contents);
        if (maxTokens > 0) {
            body.put("generationConfig", new JSONObject().put("maxOutputTokens", maxTokens));
        }
        JSONObject resp = post(url, null, body);
        JSONArray candidates = resp.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            throw new Exception("A IA não retornou resposta (pode ter sido bloqueada pelo filtro do provedor).");
        }
        JSONArray parts = candidates.getJSONObject(0)
                .optJSONObject("content") != null
                ? candidates.getJSONObject(0).getJSONObject("content").optJSONArray("parts")
                : null;
        if (parts == null) throw new Exception("Resposta da IA veio vazia.");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            sb.append(jsonText(parts.getJSONObject(i), "text"));
        }
        return sb.toString();
    }

    private static String chatOpenAi(String base, String model, String apiKey, String system,
                                     List<String[]> history, int maxTokens) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", model);
        if (maxTokens > 0) body.put("max_tokens", maxTokens);
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", system));
        for (String[] msg : history) {
            messages.put(new JSONObject().put("role", msg[0]).put("content", msg[1]));
        }
        body.put("messages", messages);
        JSONObject resp = post(base + "/chat/completions", apiKey, body);
        captureUsage(resp);
        JSONArray choices = resp.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new Exception("A IA não retornou resposta.");
        }
        return jsonText(choices.getJSONObject(0).getJSONObject("message"), "content");
    }

    /** POST com retry unico em 503 apos espera curta. */
    private static JSONObject post(String url, String bearer, JSONObject body) throws Exception {
        for (int attempt = 0; ; attempt++) {
            try {
                return postOnce(url, bearer, body);
            } catch (HttpErrorException e) {
                if (!ErrorLoop.shouldRetryHttp(e.code, attempt, false)) {
                    throw e;
                }
                if (!sleepBefore503Retry(null)) {
                    throw new Exception("Cancelado.");
                }
            }
        }
    }

    private static JSONObject postOnce(String url, String bearer, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        registerActive(conn);
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(30_000);
        conn.setReadTimeout(120_000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        applyHeaders(conn, url);
        if (bearer != null && !bearer.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + bearer);
        }
        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        try {
            try (OutputStream os = conn.getOutputStream()) { os.write(payload); }
            int code = conn.getResponseCode();
            InputStream in = code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream();
            activeStream = in;
            String text = readAll(in);
            if (cancelRequested) throw new Exception("Cancelado.");
            if (code < 200 || code >= 300) {
                throw new HttpErrorException(code,
                        httpError(conn, code, url, text));
            }
            return new JSONObject(text);
        } finally {
            clearActive(conn);
            try { conn.disconnect(); } catch (Exception ignored) { }
        }
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static String friendlyError(int code, String body) {
        String detail = "";
        try {
            JSONObject j = new JSONObject(body);
            JSONObject err = j.optJSONObject("error");
            if (err != null) detail = err.optString("message");
        } catch (Exception ignored) { }
        // 1.4.11: 400 de contexto da MK IA tem causa propria e
        // clara (prompt maior que o -c do servidor local), nao e
        // "troque de modelo".
        if (code == 400) {
            String ctx = MkIaPrompt.contextError(detail);
            if (ctx != null) return ctx;
        }
        String base;
        switch (code) {
            case 400: base = "Pedido inválido (400). Troque de modelo no seletor e tente de novo."; break;
            case 401: case 403: base = "Chave de API recusada (" + code + "). Confira se colou a chave certa."; break;
            case 404: base = "Modelo não encontrado (404). Ele pode ter saído do catálogo: abra o seletor de modelos e escolha outro."; break;
            case 429: base = "Limite do plano grátis atingido (429). Espere um pouco, troque de modelo no seletor (toque no nome do modelo no chat) ou troque de provedor em Configurações."; break;
            case 503: base = "O servidor da IA está lotado agora (503, muita demanda). Já tentei de novo uma vez e continuou lotado: espera um pouco e manda de novo, ou troca de modelo no seletor."; break;
            default:
                base = code >= 500
                        ? "O servidor da IA falhou (" + code + "). Tente de novo em instantes."
                        : "Erro HTTP " + code + " ao falar com a IA.";
        }
        return detail.isEmpty() ? base : base + "\nDetalhe: " + detail;
    }
}
