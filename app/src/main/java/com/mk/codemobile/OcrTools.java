package com.mk.codemobile;

/**
 * OCR offline da 1.4.2: logica pura (testavel sem Android).
 *
 * Escolha documentada: ML Kit unbundled foi avaliado e descartado
 * neste build manual — ele exige mesclar manifests de varios AARs
 * (play-services-base/basement/tasks, mlkit common/vision-common,
 * firebase-components, datatransport, AndroidX) e inicializacao via
 * ComponentDiscovery; sem Gradle, o risco de quebrar em runtime no
 * POCO e alto e o APK ganharia varios MB de classes. O Tesseract via
 * Termux (ponte que o app ja usa) roda 100% offline no aparelho,
 * nao pesa no APK e le portugues+ingles. Se nao estiver instalado,
 * o app avisa e oferece instalar — nunca inventa texto.
 */
public final class OcrTools {
    private OcrTools() { }

    public static final String MODE_OCR = "ocr";
    public static final String MODE_VISION = "visao";
    public static final String MODE_HYBRID = "hibrido";

    public static final String BEGIN = "===OCR-INICIO===";
    public static final String END = "===OCR-FIM===";
    public static final String MISSING = "===OCR-AUSENTE===";

    /** MK IA nao enxerga imagem: OCR e o padrao sugerido pra ela. */
    public static String defaultMode(boolean providerIsMkIa) {
        return providerIsMkIa ? MODE_OCR : MODE_HYBRID;
    }

    public static boolean visionWorks(boolean providerIsMkIa) {
        return !providerIsMkIa;
    }

    public static String visionWarning() {
        return "A MK IA não enxerga imagem. Pra print, use OCR "
                + "Offline (ela lê o texto) ou troque pra Gemini/"
                + "Copilot no seletor de modelo.";
    }

    static String shellQuote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /**
     * Comando Termux: confere o tesseract, tenta por+eng e cai pra
     * eng se o pacote de portugues nao estiver la. Saida entre
     * marcadores pra separar do resto do log da ponte.
     */
    public static String tesseractCommand(String imagePath) {
        String img = shellQuote(imagePath);
        return "if ! command -v tesseract >/dev/null 2>&1; then "
                + "echo " + MISSING + "; exit 3; fi; "
                + "echo " + BEGIN + "; "
                + "tesseract " + img + " stdout -l por+eng 2>/dev/null "
                + "|| tesseract " + img + " stdout -l eng 2>/dev/null "
                + "|| tesseract " + img + " stdout 2>/dev/null; "
                + "echo " + END;
    }

    public static String installCommand() {
        return "pkg install -y tesseract && "
                + "(pkg install -y tesseract-data-por 2>/dev/null || true); "
                + "command -v tesseract && echo OCR-INSTALADO";
    }

    public static boolean isMissing(String bridgeOutput) {
        return bridgeOutput != null && bridgeOutput.contains(MISSING);
    }

    /** Extrai o texto entre marcadores; null se nao veio nada util. */
    public static String parseOutput(String bridgeOutput) {
        if (bridgeOutput == null) return null;
        int a = bridgeOutput.indexOf(BEGIN);
        int b = bridgeOutput.indexOf(END);
        if (a < 0 || b <= a) return null;
        String text = clean(bridgeOutput.substring(a + BEGIN.length(), b));
        return text.isEmpty() ? null : text;
    }

    /** Limpa ruido comum do OCR sem inventar nem corrigir conteudo. */
    public static String clean(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String line : raw.replace("\r", "").split("\n")) {
            String t = line.replaceAll("[ \\t]+", " ").trim();
            if (t.isEmpty()) {
                if (sb.length() > 0
                        && !sb.toString().endsWith("\n\n")) sb.append("\n");
                continue;
            }
            // Linhas so de simbolo solto sao ruido de leitura.
            if (t.length() == 1 && !Character.isLetterOrDigit(t.charAt(0))) {
                continue;
            }
            sb.append(t).append("\n");
        }
        return sb.toString().trim();
    }

    /** Mensagem que entra no chat com o texto lido da imagem. */
    public static String buildMessage(String mode, String imageName,
                                      String question, String ocrText) {
        String q = question == null || question.trim().isEmpty()
                ? "Analise este print e aponte o problema e a solucao."
                : question.trim();
        StringBuilder sb = new StringBuilder();
        sb.append("[imagem anexada: ").append(imageName).append("]\n");
        sb.append(q).append("\n\n");
        if (MODE_HYBRID.equals(mode)) {
            sb.append("Texto lido da imagem por OCR offline "
                    + "(pode ter erro de leitura; a imagem tambem "
                    + "foi enviada):\n");
        } else {
            sb.append("Texto lido da imagem por OCR offline "
                    + "(pode ter erro de leitura; nao invente o que "
                    + "nao estiver aqui):\n");
        }
        sb.append("---\n").append(ocrText).append("\n---");
        return sb.toString();
    }

    public static String emptyTextError() {
        return "O OCR nao achou texto legivel nesta imagem. "
                + "Nao inventei nada: tente um print mais nitido, "
                + "com o texto maior, ou use Visao Nativa com um "
                + "modelo que enxerga.";
    }

    public static String missingError() {
        return "O leitor de texto (Tesseract) ainda nao esta "
                + "instalado no Termux. Toque em Instalar OCR que "
                + "eu instalo uma vez; depois ele le print offline, "
                + "sem internet.";
    }
}
