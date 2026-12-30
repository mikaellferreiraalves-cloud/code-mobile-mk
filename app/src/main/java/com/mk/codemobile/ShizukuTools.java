package com.mk.codemobile;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Logica pura do Shizuku (1.3.7): estados, comandos shell montados,
 * trava de pacote-alvo e leitura do app em primeiro plano.
 * Sem Android aqui dentro: testavel na VM (run-tests.sh).
 */
public final class ShizukuTools {

    private ShizukuTools() { }

    public enum State {
        NOT_INSTALLED, INSTALLED_STOPPED, RUNNING_NO_PERMISSION, CONNECTED
    }

    public static State state(boolean installed, boolean binderAlive,
                              boolean permissionGranted) {
        if (!installed) return State.NOT_INSTALLED;
        if (!binderAlive) return State.INSTALLED_STOPPED;
        if (!permissionGranted) return State.RUNNING_NO_PERMISSION;
        return State.CONNECTED;
    }

    public static String stateLabel(State s) {
        switch (s) {
            case NOT_INSTALLED: return "não instalado";
            case INSTALLED_STOPPED: return "instalado, parado";
            case RUNNING_NO_PERMISSION: return "rodando, sem permissão";
            default: return "conectado";
        }
    }

    public static String stateHint(State s) {
        switch (s) {
            case NOT_INSTALLED:
                return "Instale o Shizuku (Play Store) e volte aqui. "
                        + "Sem ele, o app funciona igual; ele só adiciona "
                        + "testar app sem acessibilidade e instalar APK "
                        + "direto.";
            case INSTALLED_STOPPED:
                return "Abra o Shizuku e toque em Iniciar (pareamento "
                        + "por depuração sem fio, tutorial abaixo). "
                        + "Reiniciou o celular, precisa iniciar de novo.";
            case RUNNING_NO_PERMISSION:
                return "O Shizuku está rodando. Toque em Pedir "
                        + "permissão e aceite para o Code Mobile MK usar.";
            default:
                return "Pronto: a IA pode testar o app compilado, "
                        + "instalar APK direto e rodar comandos shell "
                        + "com a trava de segurança de sempre.";
        }
    }

    /** Aspas simples seguras para sh -c. */
    public static String quote(String s) {
        if (s == null) return "''";
        return "'" + s.replace("'", "'\\''") + "'";
    }

    public static boolean validPackage(String pkg) {
        return pkg != null && pkg.matches(
                "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    }

    public static String installCmd(String apkPath) {
        return "pm install -r -t " + quote(apkPath);
    }

    public static String launchCmd(String pkg) {
        return "monkey -p " + pkg
                + " -c android.intent.category.LAUNCHER 1";
    }

    public static String forceStopCmd(String pkg) {
        return "am force-stop " + pkg;
    }

    public static String clearCmd(String pkg) {
        return "pm clear " + pkg;
    }

    public static String grantCmd(String pkg, String permission) {
        return "pm grant " + pkg + " " + permission;
    }

    public static String screenshotCmd(String path) {
        return "screencap -p " + quote(path);
    }

    public static String tapCmd(int x, int y) {
        return "input tap " + clampCoord(x) + " " + clampCoord(y);
    }

    public static String swipeCmd(int x1, int y1, int x2, int y2, int ms) {
        int dur = Math.max(50, Math.min(2000, ms));
        return "input swipe " + clampCoord(x1) + " " + clampCoord(y1)
                + " " + clampCoord(x2) + " " + clampCoord(y2) + " " + dur;
    }

    public static String typeCmd(String text) {
        // input text nao aceita espacos nem acentos crus: troca por %s
        // e remove o que o shell/input nao entende.
        String t = text == null ? "" : text;
        StringBuilder sb = new StringBuilder();
        for (char c : t.toCharArray()) {
            if (c == ' ') sb.append("%s");
            else if (c < 128 && !Character.isISOControl(c)) sb.append(c);
        }
        return "input text " + quote(sb.toString());
    }

    public static String keyCmd(String key) {
        String k = key == null ? "" : key.trim().toLowerCase(Locale.US);
        switch (k) {
            case "back": case "voltar": return "input keyevent 4";
            case "home": case "inicio": return "input keyevent 3";
            case "enter": return "input keyevent 66";
            case "delete": case "apagar": return "input keyevent 67";
            default: return null;
        }
    }

    public static String logcatCmd(String pkg, int lines) {
        int n = Math.max(20, Math.min(500, lines));
        // So o pid do app-alvo (fechamento 1.4.8): sem pid, nada
        // de logcat geral filtrado por grep — isso vazava linha
        // de outro app que citasse o pacote.
        return "PID=$(pidof " + pkg + "); if [ -n \"$PID\" ]; then "
                + "logcat -d --pid=$PID -t " + n + "; else "
                + "echo 'app-alvo nao esta rodando (sem pid); "
                + "log nao lido'; fi";
    }

    public static String foregroundCmd() {
        return "dumpsys window windows | grep -E "
                + "'mCurrentFocus|mFocusedApp' | head -4";
    }

    public static String uiDumpCmd(String path) {
        return "uiautomator dump " + quote(path)
                + " >/dev/null 2>&1; cat " + quote(path);
    }

    private static int clampCoord(int v) {
        return Math.max(0, Math.min(10000, v));
    }

    private static final Pattern FOCUS_PKG = Pattern.compile(
            "(?:mCurrentFocus|mFocusedApp)=.*?\\s([A-Za-z][\\w.]*)/"
                    + "([\\w.$]+)");

    /** Pacote em primeiro plano a partir da saida do dumpsys, ou null. */
    public static String parseForeground(String dumpsysOut) {
        if (dumpsysOut == null) return null;
        Matcher m = FOCUS_PKG.matcher(dumpsysOut);
        return m.find() ? m.group(1) : null;
    }

    /**
     * Activity em primeiro plano (nome completo ou relativo
     * ".MainActivity"), ou null. 1.4.7: distingue a tela do
     * Gemini/assistente das outras telas do app do Google
     * (Busca/Discover) dentro do googlequicksearchbox.
     */
    public static String parseForegroundActivity(String dumpsysOut) {
        if (dumpsysOut == null) return null;
        Matcher m = FOCUS_PKG.matcher(dumpsysOut);
        return m.find() ? m.group(2) : null;
    }

    /**
     * Pacotes REAIS proibidos (1.4.8, revisao): bancos/fintechs
     * brasileiros cujo pacote nao contem "bank/banco" — substring
     * sozinha deixava Nubank (com.nu.production) e Banco do
     * Brasil (br.com.bb.android) de fora.
     */
    private static final java.util.Set<String> FORBIDDEN_EXACT =
            new java.util.HashSet<>(java.util.Arrays.asList(
                    "com.nu.production",          // Nubank
                    "br.com.bb.android",          // Banco do Brasil
                    "com.mercadolibre",           // Mercado Livre
                    "com.mercadolivre",           // alias BR citado
                    "com.mercadopago.wallet",     // Mercado Pago
                    // Fechamento 1.4.8: pacotes conferidos na
                    // Play Store (id da pagina oficial).
                    "br.com.bancobmg.bancodigital", // BMG
                    "br.livetouch.safra.net",     // Safra
                    "br.com.banrisul",            // Banrisul
                    "br.coop.cecred.cecredmobile", // Ailos
                    "br.coop.ailos",              // Ailos+
                    "br.coop.cecred.cecredcartoes", // Ailos Cartoes
                    "br.gov.bnb.nelmobile",       // Banco do Nordeste
                    "com.btgpactual.btg",         // BTG
                    "com.xp.carteira",            // XP
                    "com.neon",                   // Neon
                    "br.com.neon",
                    "br.com.sicoobnet",           // Sicoob
                    "com.sicredi.app",            // Sicredi
                    "com.c6bank.app",             // C6
                    "br.com.uol.ps.myaccount",    // PagBank
                    "br.com.intermedium",         // Inter
                    "br.com.gabba.caixa",         // Caixa
                    // Rodada 2 fechamento: bancos reais que so
                    // apareciam por substring (Itaú/Santander/
                    // Bradesco/PicPay) entram exatos tambem.
                    "com.itau",                   // Itaú
                    "com.itau.personnalite",
                    "com.santander.app",          // Santander
                    "br.com.santander",
                    "com.bradesco",               // Bradesco
                    "br.com.bradesco",
                    "com.picpay",                 // PicPay
                    "com.android.systemui",       // tela de bloqueio
                    "com.mk.codemobile"));

    /** Apps onde o testador NUNCA age. */
    public static boolean forbiddenPackage(String pkg) {
        if (pkg == null) return true;
        String p = pkg.toLowerCase(Locale.US);
        return FORBIDDEN_EXACT.contains(p)
                || p.contains("whatsapp")
                || p.contains("telegram")
                || p.contains(".android.settings")
                || p.endsWith(".settings")
                || p.startsWith("com.android.settings")
                || p.contains("packageinstaller")
                || p.contains("permissioncontroller")
                || p.contains("bank")
                || p.contains("banco")
                || p.contains("nubank")
                || p.contains("picpay")
                || p.contains("mercadopago")
                || p.contains("mercadolibre")
                || p.contains("mercadolivre")
                || p.contains("bancobmg")
                || p.contains("safra")
                || p.contains("banrisul")
                || p.contains("ailos")
                || p.contains("cecred")
                || p.startsWith("br.gov.bnb")
                || p.contains("santander")
                || p.contains("itau")
                || p.contains("bradesco")
                || p.contains("caixa")
                || p.contains("inter")
                || p.contains("btgpactual")
                || p.contains("sicoob")
                || p.contains("sicredi")
                || p.contains("pagbank")
                || p.contains("c6bank");
    }

    /**
     * Proibido exato/conhecido (rodada 2 fechamento): lista
     * exata MAIS as substrings de banco/servico real
     * (itau/santander/bradesco/picpay/nubank/bank/banco/
     * caixa/sicoob/sicredi/pagbank/c6bank/btgpactual/safra/
     * ailos/cecred/mercado*). Antes Itaú/Santander/Bradesco/
     * PicPay so existiam por substring no forbiddenPackage e
     * escapavam da rota de acessibilidade/testador. Fica de
     * fora so "inter" solto, que bloquearia app legitimo do
     * MK (com.mk.interativo); o Inter real esta exato
     * (br.com.intermedium). Usado na guarda da rota de teste
     * por acessibilidade, onde o alvo e o projeto do MK.
     */
    public static boolean forbiddenExactPackage(String pkg) {
        if (pkg == null) return true;
        String p = pkg.toLowerCase(Locale.US);
        return FORBIDDEN_EXACT.contains(p)
                || p.contains("whatsapp")
                || p.contains("telegram")
                || p.contains(".android.settings")
                || p.endsWith(".settings")
                || p.startsWith("com.android.settings")
                || p.contains("packageinstaller")
                || p.contains("permissioncontroller")
                || p.contains("mercadolivre")
                || p.contains("mercadolibre")
                || p.contains("mercadopago")
                || p.contains("bancobmg")
                || p.contains("banrisul")
                || p.contains("safra")
                || p.contains("ailos")
                || p.contains("cecred")
                || p.startsWith("br.gov.bnb")
                || p.contains("itau")
                || p.contains("santander")
                || p.contains("bradesco")
                || p.contains("picpay")
                || p.contains("nubank")
                || p.contains("bank")
                || p.contains("banco")
                || p.contains("caixa")
                || p.contains("sicoob")
                || p.contains("sicredi")
                || p.contains("pagbank")
                || p.contains("c6bank")
                || p.contains("btgpactual");
    }

    /**
     * 1.4.8: o campo focado na arvore uiautomator e campo de
     * senha? O dump marca password="true" e focused="true" no
     * mesmo <node>. Serve pro shizuku_type nao digitar em campo
     * de senha (antes so bloqueava texto contendo "senha").
     * Limitacao honesta: se o dump falhar ou nao marcar foco,
     * retorna false e a trava de texto continua sendo a unica.
     */
    public static boolean focusedPasswordField(String uiDumpXml) {
        if (uiDumpXml == null) return false;
        Matcher m = Pattern.compile("<node\\b[^>]*>")
                .matcher(uiDumpXml);
        while (m.find()) {
            String node = m.group();
            if (node.contains("focused=\"true\"")
                    && node.contains("password=\"true\"")) {
                return true;
            }
        }
        return false;
    }

    // 1.4.7: o Gemini abre por dentro do assistente do Google;
    // o foco na frente e o googlequicksearchbox, nao o bard.
    public static final String GEMINI_PACKAGE =
            "com.google.android.apps.bard";
    public static final String GEMINI_HOST_PACKAGE =
            "com.google.android.googlequicksearchbox";

    /**
     * O pacote na frente e a tela do alvo? Igualdade normal, mais
     * UM apelido estreito (1.4.7, bug provado no POCO): alvo
     * Gemini aceita o assistente do Google na frente como a
     * mesma tela. O apelido vale so pra esse alvo; qualquer
     * outro app na frente continua bloqueando, e foco
     * desconhecido (null) nao autoriza por si so — a unica
     * excecao e a janela curta do alvo recem-aberto
     * (canActWithRecentLaunch, 1.4.8).
     */
    public static boolean foregroundMatchesTarget(
            String foregroundPkg, String targetPkg) {
        if (foregroundPkg == null || targetPkg == null
                || foregroundPkg.isEmpty() || targetPkg.isEmpty()) {
            return false;
        }
        if (targetPkg.equals(foregroundPkg)) return true;
        return GEMINI_PACKAGE.equals(targetPkg)
                && GEMINI_HOST_PACKAGE.equals(foregroundPkg);
    }

    /**
     * A activity na frente e a tela do Gemini/assistente dentro
     * do googlequicksearchbox? Allowlist estreita (revisao de
     * seguranca 1.4.7): o mesmo pacote hospeda Busca/Discover/
     * Lens, e o apelido NAO pode autorizar essas telas. Aceita
     * as activities do assistente (opa/OpaActivity) e nomes com
     * bard/gemini/assistant; Busca (GoogleAppActivity/Search)
     * e activity desconhecida ficam de fora.
     */
    public static boolean isGeminiHostActivity(String activity) {
        if (activity == null || activity.isEmpty()) return false;
        String a = activity.toLowerCase(Locale.US);
        if (a.contains("googleappactivity")
                || a.contains("searchactivity")
                || a.contains("discover")
                || a.contains("lens")) {
            return false;
        }
        return a.contains(".opa.")
                || a.endsWith("opaactivity")
                || a.contains("bard")
                || a.contains("gemini")
                || a.contains("assistant");
    }

    /**
     * Pode agir na tela agora? So com o pacote-alvo na frente
     * e nunca em app proibido. No apelido do Gemini, exige
     * tambem activity da tela do Gemini/assistente — pacote
     * sozinho nao distingue Gemini de Busca.
     */
    public static boolean canActOn(String foregroundPkg,
            String foregroundActivity, String targetPkg) {
        if (!foregroundMatchesTarget(foregroundPkg, targetPkg)
                || forbiddenPackage(foregroundPkg)
                || forbiddenPackage(targetPkg)) {
            return false;
        }
        boolean alias = GEMINI_PACKAGE.equals(targetPkg)
                && GEMINI_HOST_PACKAGE.equals(foregroundPkg);
        return !alias || isGeminiHostActivity(foregroundActivity);
    }

    /**
     * Sem activity conhecida: igualdade normal vale; o apelido
     * do Gemini NAO autoriza (fail-closed).
     */
    public static boolean canActOn(String foregroundPkg, String targetPkg) {
        return canActOn(foregroundPkg, null, targetPkg);
    }

    // 1.4.8 (bug provado no POCO): alvo Gemini registrado e
    // print ok, mas o toque bloqueou com frente null. Causa: a
    // deteccao le so mCurrentFocus/mFocusedApp do dumpsys; na
    // transicao de abertura (e na janela do assistente) o
    // Android devolve mCurrentFocus=null e nenhum mFocusedApp
    // parseavel, entao parseForeground retorna null mesmo com o
    // alvo na tela. Correcao em duas partes, sem liberar geral:
    // (1) reconferir o foco algumas vezes esperando a tela
    // assentar; (2) continuando null, confiar SO no alvo que
    // nos mesmos abrimos e registramos nesta sessao, dentro de
    // uma janela curta ancorada no instante da abertura.
    /** Espera apos abrir o alvo, pra tela assentar. */
    public static final long LAUNCH_SETTLE_MS = 1200L;
    /** Pausas entre reconferencias de foco null (total ~2,8 s). */
    public static final long[] FOREGROUND_RETRY_DELAYS_MS =
            {700L, 900L, 1200L};
    /**
     * Janela de confianca no alvo recem-aberto: 60 s contados da
     * abertura bem-sucedida registrada na sessao (tempo de print
     * + rodada da IA ate o toque). Nao renova com toque/print:
     * passado isso, frente null volta a bloquear.
     */
    public static final long RECENT_TARGET_TRUST_MS = 60_000L;

    /**
     * Pode agir agora, com a janela segura da 1.4.8?
     * - Frente identificada: vale so o canActOn de sempre
     *   (igualdade ou apelido do Gemini com activity certa);
     *   outro app identificado, Busca/Discover e proibidos
     *   bloqueiam, janela nenhuma salva.
     * - Frente null/desconhecida (apos as reconferencias):
     *   autoriza somente se o alvo pedido e exatamente o alvo
     *   registrado da sessao, nao e proibido, e foi aberto por
     *   nos ha no maximo RECENT_TARGET_TRUST_MS. Sem alvo
     *   registrado, alvo diferente, abertura antiga ou relogio
     *   andando pra tras: bloqueia.
     */
    public static boolean canActWithRecentLaunch(
            String foregroundPkg, String foregroundActivity,
            String targetPkg, String sessionTargetPkg,
            long launchedAtMs, long nowMs) {
        if (canActOn(foregroundPkg, foregroundActivity, targetPkg)) {
            return true;
        }
        if (foregroundPkg != null && !foregroundPkg.isEmpty()) {
            return false; // app identificado na frente: bloqueia
        }
        if (targetPkg == null || !targetPkg.equals(sessionTargetPkg)
                || !validPackage(targetPkg)
                || forbiddenPackage(targetPkg)) {
            return false;
        }
        if (launchedAtMs <= 0 || nowMs < launchedAtMs) return false;
        return nowMs - launchedAtMs <= RECENT_TARGET_TRUST_MS;
    }

    /** Resumo curto da arvore uiautomator: textos clicaveis. */
    public static String summarizeUiDump(String xml, int maxItems) {
        if (xml == null || xml.isEmpty()) return "(sem árvore de UI)";
        StringBuilder sb = new StringBuilder();
        Matcher m = Pattern.compile(
                "text=\"([^\"]*)\"[^>]*clickable=\"(true|false)\"")
                .matcher(xml);
        int shown = 0;
        while (m.find() && shown < maxItems) {
            String text = m.group(1).trim();
            if (text.isEmpty()) continue;
            sb.append("- \"").append(text).append("\"");
            if ("true".equals(m.group(2))) sb.append(" (tocável)");
            sb.append('\n');
            shown++;
        }
        if (shown == 0) return "(nenhum texto visível na árvore)";
        return sb.toString().trim();
    }
}
