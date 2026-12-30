package com.mk.codemobile;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Logica pura do GitHub Copilot Free (1.3.8): estados, device flow,
 * parsing das respostas e regra de modelo gratis. Sem Android e sem
 * rede, pra rodar nos testes da VM. Nenhum client_id vem embutido:
 * o app usa somente o Client ID do OAuth App do proprio usuario.
 */
public final class CopilotTools {
    private CopilotTools() {}

    public static final String DEVICE_CODE_URL =
            "https://github.com/login/device/code";
    public static final String ACCESS_TOKEN_URL =
            "https://github.com/login/oauth/access_token";
    public static final String DEVICE_PAGE_URL =
            "https://github.com/login/device";
    public static final String USER_URL = "https://api.github.com/user";
    public static final String API_BASE = "https://api.githubcopilot.com";
    public static final String MODELS_URL = API_BASE + "/models";
    public static final String DEFAULT_MODEL = "gpt-5-mini";

    // Identificacao honesta deste app. Nao finge ser VS Code nem
    // outro cliente; se o GitHub recusar, o erro aparece como veio.
    public static final String INTEGRATION_ID = "code-mobile-mk";
    public static final String USER_AGENT = "CodeMobileMK/1.3.8";
    public static final String EDITOR_VERSION = "CodeMobileMK/1.3.8";

    /** Modelos conhecidos do Copilot Free. Fora daqui, so entra como
     *  gratis se a propria lista da conta disser multiplicador 0 e
     *  nao-premium; senao fica "nao confirmado" e a trava segura. */
    public static final Set<String> FREE_IDS = new HashSet<>(Arrays.asList(
            "auto", "gpt-5-mini", "claude-haiku-4.5",
            "gpt-4o", "gpt-4.1"));

    public enum State { NO_CLIENT_ID, READY, WAITING, CONNECTED }

    public static State state(String clientId, boolean hasToken,
                              boolean waiting) {
        if (waiting) return State.WAITING;
        if (hasToken) return State.CONNECTED;
        if (!validClientId(clientId)) return State.NO_CLIENT_ID;
        return State.READY;
    }

    public static String stateLabel(State state, String login) {
        switch (state) {
            case WAITING: return "aguardando código";
            case CONNECTED:
                return login != null && !login.trim().isEmpty()
                        ? "conectado como " + login.trim()
                        : "conectado";
            case READY: return "pronto pra entrar";
            default: return "sem Client ID";
        }
    }

    public static String stateHint(State state) {
        switch (state) {
            case WAITING:
                return "Digite o código mostrado na página do GitHub "
                        + "e autorize. O app fica esperando aqui.";
            case CONNECTED:
                return "Login salvo cifrado neste aparelho. "
                        + "Desconectar apaga o token daqui.";
            case READY:
                return "Toque em Entrar com GitHub: o app mostra um "
                        + "código pra digitar em github.com/login/device.";
            default:
                return "Falta o Client ID do seu OAuth App no GitHub. "
                        + "Toque em Como criar pra ver o passo a passo.";
        }
    }

    /** Client ID nao e segredo, mas precisa ter cara de Client ID:
     *  sem espacos nem caracteres de comando/URL. Formatos do GitHub
     *  mudam (Iv1..., Ov23...), entao nao trava num prefixo so. */
    public static boolean validClientId(String clientId) {
        if (clientId == null) return false;
        String s = clientId.trim();
        return s.length() >= 8 && s.length() <= 128
                && s.matches("[A-Za-z0-9._-]+");
    }

    public static String guideText() {
        return "1. Abra github.com no navegador e entre na sua conta.\n\n"
                + "2. Toque na sua foto > Settings > Developer settings "
                + "> OAuth Apps > New OAuth App.\n\n"
                + "3. Application name: Code Mobile MK\n"
                + "Homepage URL: https://github.com/"
                + "mikaellferreiraalves-cloud\n"
                + "Authorization callback URL: https://github.com/"
                + "mikaellferreiraalves-cloud\n\n"
                + "4. Toque em Register application.\n\n"
                + "5. Na tela do app criado, marque \"Enable Device "
                + "Flow\" e salve (Update application).\n\n"
                + "6. Copie o Client ID e cole aqui no Code Mobile, "
                + "em Configurações > GitHub Copilot.\n\n"
                + "NÃO gere nem copie Client Secret: ele não é "
                + "necessário pra este login e não deve ser mandado "
                + "pra ninguém.\n\n"
                + "Depois toque em Entrar com GitHub: aparece um "
                + "código, você digita ele em github.com/login/device, "
                + "autoriza, e os modelos do seu plano Copilot "
                + "aparecem no seletor.";
    }

    // ---------------------------------------------------------- device flow

    public static String formBody(String... pairs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (sb.length() > 0) sb.append('&');
            sb.append(encode(pairs[i])).append('=')
                    .append(encode(pairs[i + 1] == null ? "" : pairs[i + 1]));
        }
        return sb.toString();
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }

    /** Sem scope: o minimo possivel. O Copilot usa a conta/plano;
     *  nenhum acesso a repositorio e pedido. */
    public static String deviceCodeBody(String clientId) {
        return formBody("client_id", clientId.trim());
    }

    public static String tokenBody(String clientId, String deviceCode) {
        return formBody(
                "client_id", clientId.trim(),
                "device_code", deviceCode,
                "grant_type", "urn:ietf:params:oauth:grant-type:device_code");
    }

    public static final class DeviceCode {
        public String deviceCode = "";
        public String userCode = "";
        public String verificationUri = DEVICE_PAGE_URL;
        public long expiresInSec = 900;
        public int intervalSec = 5;
    }

    public static DeviceCode parseDeviceCode(String json) {
        if (json == null) return null;
        DeviceCode d = new DeviceCode();
        d.deviceCode = jsonString(json, "device_code");
        d.userCode = jsonString(json, "user_code");
        String uri = jsonString(json, "verification_uri");
        if (!uri.isEmpty()) d.verificationUri = uri;
        long expires = jsonLong(json, "expires_in", 900);
        d.expiresInSec = expires > 0 ? expires : 900;
        long interval = jsonLong(json, "interval", 5);
        d.intervalSec = (int) Math.max(1, Math.min(60, interval));
        if (d.deviceCode.isEmpty() || d.userCode.isEmpty()) return null;
        return d;
    }

    public enum PollKind {
        TOKEN, PENDING, SLOW_DOWN, EXPIRED, DENIED, ERROR
    }

    public static final class Poll {
        public PollKind kind = PollKind.ERROR;
        public String token = "";
        public int intervalSec;
        public String error = "";
        public String message = "";
    }

    public static Poll parsePoll(String json, int currentIntervalSec) {
        Poll p = new Poll();
        p.intervalSec = Math.max(1, currentIntervalSec);
        if (json == null || json.trim().isEmpty()) {
            p.message = "O GitHub não respondeu ao login. "
                    + "Confira a internet e tente de novo.";
            return p;
        }
        String token = jsonString(json, "access_token");
        if (!token.isEmpty()) {
            p.kind = PollKind.TOKEN;
            p.token = token;
            return p;
        }
        p.error = jsonString(json, "error");
        String desc = jsonString(json, "error_description");
        switch (p.error) {
            case "authorization_pending":
                p.kind = PollKind.PENDING;
                p.message = "Aguardando você autorizar no GitHub...";
                break;
            case "slow_down": {
                p.kind = PollKind.SLOW_DOWN;
                long next = jsonLong(json, "interval", 0);
                p.intervalSec = next > 0
                        ? (int) Math.max(p.intervalSec + 1,
                                Math.min(120, next))
                        : p.intervalSec + 5;
                p.message = "O GitHub pediu pra esperar mais entre "
                        + "as tentativas (" + p.intervalSec + "s).";
                break;
            }
            case "expired_token":
                p.kind = PollKind.EXPIRED;
                p.message = "O código expirou. Toque em Entrar com "
                        + "GitHub pra gerar outro.";
                break;
            case "access_denied":
                p.kind = PollKind.DENIED;
                p.message = "Autorização recusada no GitHub. "
                        + "Nada foi conectado.";
                break;
            case "incorrect_client_credentials":
            case "invalid_client":
                p.kind = PollKind.ERROR;
                p.message = "Client ID recusado pelo GitHub. Confira "
                        + "se copiou o Client ID do seu OAuth App e se "
                        + "marcou Enable Device Flow nele.";
                break;
            case "device_flow_disabled":
                p.kind = PollKind.ERROR;
                p.message = "Device Flow desligado no seu OAuth App. "
                        + "Abra ele no GitHub, marque Enable Device "
                        + "Flow, salve e tente de novo.";
                break;
            default:
                p.kind = PollKind.ERROR;
                p.message = "Login do GitHub falhou"
                        + (p.error.isEmpty() ? "" : " (" + p.error + ")")
                        + (desc.isEmpty() ? "." : ": " + desc);
        }
        return p;
    }

    // --------------------------------------------------------------- modelos

    public static final class Model {
        public String id = "";
        public String name = "";
        public long context = 0;
        public boolean free = false;
        public boolean vision = false;
        public boolean tools = false;
        public boolean recommended = false;
        public boolean premium = false;
        public String policyState = "";
    }

    public static boolean isFreeModel(String id, boolean premium,
                                      double multiplier) {
        if (premium) return false;
        if (id != null && FREE_IDS.contains(id)) return true;
        return multiplier == 0.0;
    }

    /** Lista viva de api.githubcopilot.com/models. So modelos de chat
     *  selecionaveis; gratis so o confirmado (conhecido do Free ou
     *  multiplicador 0 nao-premium na lista da propria conta). */
    public static List<Model> parseModels(String json) {
        Map<String, Model> byId = new LinkedHashMap<>();
        if (json == null) return new ArrayList<>();
        for (String obj : dataObjects(json)) {
            String id = jsonString(obj, "id");
            if (id.isEmpty()) continue;
            if (jsonBool(obj, "model_picker_enabled", true) == false) {
                continue;
            }
            String caps = jsonObject(obj, "capabilities");
            String type = caps.isEmpty() ? "" : jsonString(caps, "type");
            if (!type.isEmpty() && !"chat".equals(type)) continue;
            Model m = new Model();
            m.id = id;
            m.name = jsonString(obj, "name");
            if (m.name.isEmpty()) m.name = prettify(id);
            String limits = caps.isEmpty() ? "" : jsonObject(caps, "limits");
            m.context = jsonLong(limits, "max_prompt_tokens", 0);
            if (m.context <= 0) {
                m.context = jsonLong(limits,
                        "max_context_window_tokens", 0);
            }
            String supports = caps.isEmpty()
                    ? "" : jsonObject(caps, "supports");
            m.vision = jsonBool(supports, "vision", false);
            m.tools = jsonBool(supports, "tool_calls", false)
                    || jsonBool(supports, "tools", false);
            String billing = jsonObject(obj, "billing");
            m.premium = jsonBool(billing, "is_premium", false);
            double multiplier = jsonDouble(billing, "multiplier", -1);
            m.free = isFreeModel(id, m.premium, multiplier);
            String policy = jsonObject(obj, "policy");
            m.policyState = policy.isEmpty()
                    ? "" : jsonString(policy, "state");
            m.recommended = DEFAULT_MODEL.equals(id)
                    || jsonBool(obj, "is_chat_default", false);
            byId.put(id, m);
        }
        List<Model> out = new ArrayList<>(byId.values());
        out.sort(Comparator
                .comparing((Model m) -> !m.recommended)
                .thenComparing(m -> !m.free)
                .thenComparing(m -> m.name.toLowerCase(Locale.ROOT)));
        return out;
    }

    private static String prettify(String id) {
        String s = id.replace('-', ' ').replace('_', ' ').trim();
        if (s.isEmpty()) return id;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ---------------------------------------------------------------- erros

    /** Erro honesto em PT-BR. Nunca devolve token: detalhe do servidor
     *  e limpo de qualquer coisa com cara de credencial. */
    public static String friendlyHttpError(int code, String body,
                                           String retryAfter,
                                           String resetEpochSec) {
        String detail = errorDetail(body);
        String base;
        switch (code) {
            case 400:
                base = "Pedido recusado pelo Copilot (400). Pode ser "
                        + "modelo que não aceita este tipo de conversa: "
                        + "troque de modelo no seletor e tente de novo.";
                break;
            case 401:
                base = "Login do GitHub expirou ou foi revogado (401). "
                        + "Entre de novo em Configurações > GitHub "
                        + "Copilot.";
                break;
            case 403:
                base = "Copilot recusou o acesso (403). Confira se a "
                        + "conta tem Copilot ativo (o Free precisa estar "
                        + "ativado na conta) e se o login foi autorizado. "
                        + "Se o GitHub não aceita este app como "
                        + "integração, ele mostra isso aqui sem contorno.";
                break;
            case 404:
                base = "Modelo não encontrado no Copilot (404). "
                        + "Atualize a lista de modelos e escolha outro.";
                break;
            case 429: {
                StringBuilder sb = new StringBuilder(
                        "Limite do plano Copilot atingido (429).");
                String when = resetLabel(retryAfter, resetEpochSec);
                if (!when.isEmpty()) sb.append(' ').append(when);
                sb.append(" Troque de modelo ou de provedor enquanto isso.");
                base = sb.toString();
                break;
            }
            case 503:
                base = "O servidor do Copilot está lotado agora "
                        + "(503, muita demanda). Já tentei de novo uma "
                        + "vez e continuou lotado: espera um pouco e "
                        + "manda de novo, ou troca de modelo.";
                break;
            default:
                base = code >= 500
                        ? "O servidor do Copilot falhou (" + code
                                + "). Tente de novo em instantes."
                        : "Erro HTTP " + code + " ao falar com o Copilot.";
        }
        return detail.isEmpty() ? base : base + "\nDetalhe: " + detail;
    }

    static String resetLabel(String retryAfter, String resetEpochSec) {
        if (retryAfter != null && !retryAfter.trim().isEmpty()) {
            try {
                long sec = Long.parseLong(retryAfter.trim());
                if (sec > 0) {
                    return sec < 120
                            ? "Tente de novo em " + sec + " segundos."
                            : "Tente de novo em " + (sec / 60) + " minutos.";
                }
            } catch (Exception ignored) { }
        }
        if (resetEpochSec != null && !resetEpochSec.trim().isEmpty()) {
            try {
                long epoch = Long.parseLong(resetEpochSec.trim());
                if (epoch > 0) {
                    // Alguns servidores mandam milissegundos.
                    if (epoch > 10_000_000_000L) epoch /= 1000;
                    String when = new SimpleDateFormat("dd/MM HH:mm",
                            new Locale("pt", "BR"))
                            .format(new Date(epoch * 1000));
                    return "O limite volta em " + when + ".";
                }
            } catch (Exception ignored) { }
        }
        return "";
    }

    static String errorDetail(String body) {
        if (body == null) return "";
        String detail = "";
        String errObj = jsonObject(body, "error");
        if (!errObj.isEmpty()) detail = jsonString(errObj, "message");
        if (detail.isEmpty()) detail = jsonString(body, "message");
        if (detail.isEmpty()) detail = jsonString(body, "error_description");
        detail = detail.replaceAll(
                "(gho|ghu|ghs|ghr|github_pat)_[A-Za-z0-9_]+", "[oculto]");
        detail = detail.replaceAll("(?i)bearer\\s+\\S+", "Bearer [oculto]");
        detail = detail.trim();
        return detail.length() > 300
                ? detail.substring(0, 300) + "..." : detail;
    }

    // --------------------------------------------------------- JSON minimo
    // Leitura tolerante dos campos que usamos, sem biblioteca: os
    // testes puros rodam sem org.json. Nao e um parser geral.

    public static String jsonString(String json, String key) {
        if (json == null) return "";
        Matcher m = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
                .matcher(json);
        return m.find() ? unescape(m.group(1)) : "";
    }

    public static long jsonLong(String json, String key, long fallback) {
        if (json == null) return fallback;
        Matcher m = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*(-?\\d+)")
                .matcher(json);
        if (!m.find()) return fallback;
        try {
            return Long.parseLong(m.group(1));
        } catch (Exception e) {
            return fallback;
        }
    }

    public static double jsonDouble(String json, String key,
                                    double fallback) {
        if (json == null) return fallback;
        Matcher m = Pattern.compile(
                "\"" + Pattern.quote(key)
                        + "\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
                .matcher(json);
        if (!m.find()) return fallback;
        try {
            return Double.parseDouble(m.group(1));
        } catch (Exception e) {
            return fallback;
        }
    }

    public static boolean jsonBool(String json, String key,
                                   boolean fallback) {
        if (json == null) return fallback;
        Matcher m = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*(true|false)")
                .matcher(json);
        return m.find() ? "true".equals(m.group(1)) : fallback;
    }

    /** Objeto JSON aninhado de uma chave, com chaves balanceadas. */
    public static String jsonObject(String json, String key) {
        if (json == null) return "";
        Matcher m = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*\\{")
                .matcher(json);
        if (!m.find()) return "";
        int start = m.end() - 1;
        int end = matchingBrace(json, start);
        return end > start ? json.substring(start, end + 1) : "";
    }

    /** Objetos de primeiro nivel do array "data" (ou do primeiro
     *  array do documento). */
    static List<String> dataObjects(String json) {
        List<String> out = new ArrayList<>();
        int arr = -1;
        Matcher m = Pattern.compile("\"data\"\\s*:\\s*\\[").matcher(json);
        if (m.find()) arr = m.end() - 1;
        else arr = json.indexOf('[');
        if (arr < 0) return out;
        int i = arr + 1;
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == ']') break;
            if (c == '{') {
                int end = matchingBrace(json, i);
                if (end < 0) break;
                out.add(json.substring(i, end + 1));
                i = end + 1;
            } else {
                i++;
            }
        }
        return out;
    }

    private static int matchingBrace(String s, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') inString = true;
            else if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static String unescape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case 'u':
                        if (i + 4 < s.length()) {
                            try {
                                sb.append((char) Integer.parseInt(
                                        s.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (Exception e) {
                                sb.append('u');
                            }
                        } else sb.append('u');
                        break;
                    default: sb.append(n);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
