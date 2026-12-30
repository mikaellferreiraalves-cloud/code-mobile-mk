package com.mk.codemobile;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Rede do login GitHub (device flow oficial) e da identidade da
 * conta. O token nunca e registrado em log nem devolvido pra tela:
 * quem chama guarda cifrado no cofre do Android (Crypto).
 */
public final class CopilotAuth {
    private CopilotAuth() {}

    public static final class Response {
        public int code;
        public String body = "";
        public String retryAfter = "";
        public String rateReset = "";
    }

    /** Pede o codigo de aparelho. Erro vira mensagem em PT-BR. */
    public static CopilotTools.DeviceCode startDeviceFlow(String clientId)
            throws Exception {
        Response r = postForm(CopilotTools.DEVICE_CODE_URL,
                CopilotTools.deviceCodeBody(clientId));
        CopilotTools.DeviceCode d =
                CopilotTools.parseDeviceCode(r.body);
        if (d != null) return d;
        CopilotTools.Poll p = CopilotTools.parsePoll(r.body, 5);
        if (!p.error.isEmpty()) throw new Exception(p.message);
        throw new Exception("O GitHub não devolveu o código de login ("
                + r.code + "). Confira o Client ID e se o Device Flow "
                + "está marcado no seu OAuth App.");
    }

    /** Uma tentativa de polling. Quem chama espera o intervalo. */
    public static CopilotTools.Poll pollOnce(String clientId,
                                             String deviceCode,
                                             int intervalSec)
            throws Exception {
        Response r = postForm(CopilotTools.ACCESS_TOKEN_URL,
                CopilotTools.tokenBody(clientId, deviceCode));
        return CopilotTools.parsePoll(r.body, intervalSec);
    }

    /** Login (usuario) da conta conectada, ou "" se nao responder. */
    public static String fetchLogin(String token) {
        try {
            Response r = get(CopilotTools.USER_URL, token, true);
            if (r.code < 200 || r.code >= 300) return "";
            return CopilotTools.jsonString(r.body, "login");
        } catch (Exception e) {
            return "";
        }
    }

    public static Response postForm(String url, String form)
            throws Exception {
        HttpURLConnection conn =
                (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(30_000);
        conn.setReadTimeout(30_000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("Content-Type",
                "application/x-www-form-urlencoded; charset=utf-8");
        conn.setRequestProperty("User-Agent", CopilotTools.USER_AGENT);
        try {
            byte[] payload = form.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
            return read(conn);
        } finally {
            conn.disconnect();
        }
    }

    public static Response get(String url, String bearer,
                               boolean githubApi) throws Exception {
        HttpURLConnection conn =
                (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(30_000);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", CopilotTools.USER_AGENT);
        if (bearer != null && !bearer.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + bearer);
        }
        if (githubApi) {
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        } else {
            // API do Copilot: identificacao honesta deste app.
            conn.setRequestProperty("Copilot-Integration-Id",
                    CopilotTools.INTEGRATION_ID);
            conn.setRequestProperty("Editor-Version",
                    CopilotTools.EDITOR_VERSION);
        }
        try {
            return read(conn);
        } finally {
            conn.disconnect();
        }
    }

    private static Response read(HttpURLConnection conn) throws Exception {
        Response r = new Response();
        r.code = conn.getResponseCode();
        r.retryAfter = header(conn, "Retry-After");
        r.rateReset = header(conn, "x-ratelimit-reset");
        if (r.rateReset.isEmpty()) {
            r.rateReset = header(conn, "X-RateLimit-Reset");
        }
        InputStream in = r.code >= 200 && r.code < 300
                ? conn.getInputStream() : conn.getErrorStream();
        r.body = readAll(in);
        return r;
    }

    private static String header(HttpURLConnection conn, String name) {
        String v = conn.getHeaderField(name);
        return v == null ? "" : v.trim();
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }
}
