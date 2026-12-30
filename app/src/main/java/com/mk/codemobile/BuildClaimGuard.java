package com.mk.codemobile;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 1.4.4: trava anti-mentira de build (pedida pelo MK em
 * 2026-12-29 depois que a IA afirmou "BUILD OK / compilado com
 * sucesso absoluto" sem compilar e com build falhado).
 *
 * Logica pura e testavel: detecta afirmacao de sucesso de
 * compilacao/APK na resposta da IA e, se nesta tarefa o app nao
 * registrou compilacao real bem-sucedida (cartao verde "APK
 * pronto"), anexa correcao honesta do app com o ultimo erro real
 * de build, se existir. Compilar na mao pelo Termux nao conta:
 * sucesso que vale e o registrado pelo app.
 */
public final class BuildClaimGuard {

    private static final Pattern[] CLAIMS = {
        Pattern.compile("\\bbuild ok\\b"),
        Pattern.compile("\\bcompilad[oa] com sucesso\\b"),
        Pattern.compile("\\bcompilou com sucesso\\b"),
        Pattern.compile("\\bcompilacao (concluida|finalizada|"
                + "terminou|foi concluida)( com sucesso)?\\b"),
        Pattern.compile("\\bapk (pronto|gerado|criado|compilado|"
                + "finalizado|entregue)\\b"),
        Pattern.compile("\\b(app|aplicativo|projeto) compilad[oa]\\b"),
        Pattern.compile("\\bcompilacao bem[- ]sucedida\\b"),
    };

    // Contexto que nao e afirmacao: negacao, hipotese ou instrucao
    // ("so diga BUILD OK quando...", "sem compilar nao afirme").
    private static final String[] NOT_A_CLAIM = {
        "nao ", "nunca", "sem ", "quando", "caso ", "se o ", "se a ",
        "diga", "dizer", "afirme", "afirmar", "so termina",
        "so diga", "antes de", "ainda nao", "nao houve",
        "nao foi", "falhou", "falha"
    };

    private BuildClaimGuard() { }

    /** A resposta afirma sucesso de compilacao/APK? */
    public static boolean claimsBuildSuccess(String text) {
        String t = normalize(text);
        if (t.isEmpty()) return false;
        for (Pattern p : CLAIMS) {
            Matcher m = p.matcher(t);
            while (m.find()) {
                if (!excludedContext(t, m.start())) return true;
            }
        }
        // "sucesso absoluto" so conta junto de compilacao/APK.
        if (t.contains("sucesso absoluto")
                && (t.contains("compil") || t.contains("apk"))) {
            int at = t.indexOf("sucesso absoluto");
            if (!excludedContext(t, at)) return true;
        }
        return false;
    }

    private static boolean excludedContext(String t, int matchStart) {
        int from = Math.max(0, matchStart - 48);
        String before = t.substring(from, matchStart);
        for (String w : NOT_A_CLAIM) {
            if (before.contains(w)) return true;
        }
        return false;
    }

    /**
     * Aplica a trava: sem compilacao real registrada nesta tarefa,
     * afirmacao de sucesso ganha correcao do app. Com sucesso real
     * (ou sem afirmacao), devolve o texto intacto.
     */
    public static String guard(String text,
            boolean buildSucceededThisTask, String lastBuildError) {
        if (text == null || buildSucceededThisTask
                || !claimsBuildSuccess(text)) {
            return text;
        }
        StringBuilder sb = new StringBuilder(text.trim());
        sb.append("\n\nCorreção do app: nenhuma compilação "
                + "bem-sucedida foi registrada nesta tarefa (sem "
                + "cartão verde \"APK pronto\"), então a afirmação "
                + "de sucesso acima não está provada.");
        String err = lastBuildError == null
                ? "" : lastBuildError.trim();
        if (!err.isEmpty()) {
            if (err.length() > 600) {
                err = "..." + err.substring(err.length() - 600);
            }
            sb.append("\nÚltimo erro real de build nesta tarefa: ")
                    .append(err);
        }
        sb.append("\nPara valer, compile pelo app até aparecer o "
                + "cartão verde.");
        return sb.toString();
    }

    static String normalize(String text) {
        if (text == null) return "";
        String n = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT).trim();
    }
}
