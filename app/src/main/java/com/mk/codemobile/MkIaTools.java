package com.mk.codemobile;

/**
 * MK IA (offline): modelo .gguf treinado pro MK, servido pelo
 * llama.cpp dentro do Termux, so no proprio aparelho.
 * Porta fixa 8087 em 127.0.0.1 (nunca rede externa). O app nunca
 * baixa o modelo sozinho: o MK escolhe o arquivo .gguf e aperta
 * Ligar. Desligar mata o servidor e libera a RAM.
 * Logica pura (testavel sem Android).
 */
public final class MkIaTools {
    private MkIaTools() {}

    public static final int PORT = 8087;
    public static final String BASE_URL = "http://127.0.0.1:" + PORT + "/v1";
    public static final String HEALTH_URL = "http://127.0.0.1:" + PORT + "/health";

    public static final String STATE_OFF = "desligada";
    public static final String STATE_STARTING = "ligando";
    public static final String STATE_ON = "ligada";
    public static final String STATE_ERROR = "erro";

    public static final String SIZE_7B = "7B";
    public static final String SIZE_3B = "3B";

    public static String stateLabel(String state) {
        if (STATE_ON.equals(state)) return "Ligada";
        if (STATE_STARTING.equals(state)) return "Ligando...";
        if (STATE_ERROR.equals(state)) return "Erro";
        return "Desligada";
    }

    public static String modelId(String size) {
        return SIZE_3B.equals(size) ? "mk-ia-3b" : "mk-ia-7b";
    }

    public static String modelName(String size) {
        return SIZE_3B.equals(size) ? "MK IA 3B (offline)" : "MK IA 7B (offline)";
    }

    public static String defaultFileName(String size) {
        return SIZE_3B.equals(size) ? "mk-ia-3b.gguf" : "mk-ia-7b.gguf";
    }

    /**
     * Contexto do servidor (-c). 1.4.11: era 2048 e o prompt do
     * app (~5636 tokens) nem cabia - 400 ate num "oi". O cache KV
     * cresce com o contexto: 3B ~36 KB/token (8192 = ~290 MB,
     * folgado nos 8 GB do POCO); 7B ~56 KB/token (6144 = ~340 MB;
     * 8192 somaria ~450 MB em cima dos ~4,7 GB do modelo e
     * apertaria a RAM). Com o prompt enxuto (MkIaPrompt) os dois
     * cabem com folga pra historico e resposta.
     */
    public static int contextSize(String size) {
        return SIZE_3B.equals(size) ? 8192 : 6144;
    }

    /**
     * Threads no POCO X5 Pro (Snapdragon 7s Gen 2: 4 nucleos de
     * performance + 4 de eficiencia). Geracao e limitada pela
     * banda de memoria: -t 6 punha nucleo de eficiencia e
     * contencao no caminho e digitava mais devagar; -t 4 usa so
     * os de performance. Leitura do prompt (batch) e paralela de
     * verdade, entao -tb 6. Documentacao llama.cpp: --threads e
     * geracao, --threads-batch e prompt; thread demais piora a
     * geracao. So o POCO prova o numero final (1.4.12).
     */
    public static final int GEN_THREADS = 4;
    public static final int BATCH_THREADS = 6;
    /** Assinatura da config do servidor; mudou, Ligar reinicia. */
    public static String serverConfig(String size) {
        return "ctx=" + contextSize(size) + " t=" + GEN_THREADS
                + " tb=" + BATCH_THREADS + " np=1 cache=1 v=1412";
    }

    /** RAM aproximada em uso, pra avisar antes de ligar. */
    public static String ramHint(String size) {
        return SIZE_3B.equals(size)
                ? "Usa uns 2,5 a 3 GB de RAM. Roda folgado. "
                        + "Contexto de 8192 tokens."
                : "Usa uns 5 a 6 GB de RAM. Feche outros apps antes "
                        + "e espere esquentar um pouco. "
                        + "Contexto de 6144 tokens.";
    }

    /** Erro honesto se o caminho nao serve; null se serve. */
    public static String validatePath(String path) {
        if (path == null || path.trim().isEmpty()) {
            return "Nenhum arquivo escolhido ainda. Toque em "
                    + "\"Escolher arquivo .gguf\" e aponte o modelo "
                    + "que voce baixou. O app nao baixa modelo sozinho.";
        }
        String p = path.trim();
        if (!p.toLowerCase().endsWith(".gguf")) {
            return "Esse arquivo nao termina em .gguf. Escolha o "
                    + "arquivo do modelo, por exemplo mk-ia-7b.gguf "
                    + "ou mk-ia-3b.gguf.";
        }
        if (!p.startsWith("/")) {
            return "Preciso do caminho completo do arquivo, "
                    + "comecando com /. Exemplo: "
                    + "/storage/emulated/0/Download/mk-ia-7b.gguf";
        }
        return null;
    }

    static String shellQuote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /**
     * Script do Termux que liga o servidor e espera ele responder.
     * Imprime MK_IA_OK, MK_IA_SEM_SERVIDOR, MK_IA_SEM_ARQUIVO ou
     * MK_IA_ERRO + fim do log. nohup, nunca setsid (licao do POCO).
     */
    /** Confere o que falta no Termux sem instalar nada. */
    public static String checkScript() {
        return "if curl -s -m 2 " + HEALTH_URL
                + " | grep -qi ok; then echo MK_IA_JA_LIGADA; exit 0; fi\n"
                + "BIN=$(command -v llama-server || command -v llama-cpp-server)\n"
                + "if [ -z \"$BIN\" ] || ! command -v curl >/dev/null; then"
                + " echo MK_IA_FALTA_INSTALAR; else echo MK_IA_PRONTO; fi\n";
    }

    /** Instala servidor + curl no Termux (so quando falta). */
    public static String installScript() {
        return "pkg install -y llama-cpp curl 2>&1 | tail -n 5\n"
                + "BIN=$(command -v llama-server || command -v llama-cpp-server)\n"
                + "if [ -n \"$BIN\" ]; then echo MK_IA_INSTALADO;"
                + " else echo MK_IA_SEM_SERVIDOR; fi\n";
    }

    /** Log proprio e limpo da MK IA no Termux (so o servidor). */
    public static final String LOG_FILE = "$HOME/.mk-ia.log";

    public static String startScript(String modelPath) {
        return startScript(modelPath, SIZE_7B);
    }

    public static String startScript(String modelPath, String size) {
        String q = shellQuote(modelPath.trim());
        int ctx = contextSize(size);
        // 1.4.10: este script TEM nohup dentro, mas quem chama
        // (Ligar) roda em primeiro plano esperando o health -
        // ver runTermuxCaptureBlocking(..., forceForeground).
        // Progresso a cada ~10s mantem a ponte viva (watchdog de
        // silencio) e o log e truncado a cada subida: erro mostra
        // so as ultimas linhas reais do servidor.
        // 1.4.11: servidor ja rodando so e reaproveitado se o
        // contexto dele (/props n_ctx) for >= o pedido. Servidor
        // antigo/manual com -c 2048 e derrubado e sobe de novo
        // com o contexto certo, senao o 400 de contexto volta.
        return "CFG=" + shellQuote(serverConfig(size)) + "\n"
                + "if curl -s -m 2 " + HEALTH_URL
                + " | grep -qi ok; then\n"
                + "  N=$(curl -s -m 2 http://127.0.0.1:" + PORT
                + "/props | grep -o '\"n_ctx\":[0-9]*' | head -n 1"
                + " | cut -d: -f2)\n"
                + "  if [ -n \"$N\" ] && [ \"$N\" -ge " + ctx
                + " ] && [ \"$(cat \"$HOME/.mk-ia.config\" 2>/dev/null)\" = \"$CFG\" ]"
                + "; then echo MK_IA_JA_LIGADA; exit 0; fi\n"
                + "  pkill -f '[l]lama.*--port " + PORT
                + "' 2>/dev/null; sleep 2\n"
                + "fi\n"
                + "BIN=$(command -v llama-server || command -v llama-cpp-server)\n"
                + "if [ -z \"$BIN\" ]; then echo MK_IA_SEM_SERVIDOR; exit 0; fi\n"
                + "if [ ! -f " + q + " ]; then echo MK_IA_SEM_ARQUIVO; exit 0; fi\n"
                + "command -v termux-wake-lock >/dev/null 2>&1"
                + " && termux-wake-lock\n"
                + "if [ -f \"$HOME/.mk-ia.pid\" ]; then kill $(cat \"$HOME/.mk-ia.pid\") 2>/dev/null; sleep 1; fi\n"
                + ": > \"" + LOG_FILE + "\"\n"
                + "printf %s \"$CFG\" > \"$HOME/.mk-ia.config\"\n"
                + "nohup \"$BIN\" -m " + q + " --host 127.0.0.1 --port " + PORT
                + " -c " + ctx + " -t " + GEN_THREADS
                + " -tb " + BATCH_THREADS
                + " --parallel 1 --cache-prompt >> \"" + LOG_FILE
                + "\" 2>&1 &\n"
                + "echo $! > \"$HOME/.mk-ia.pid\"\n"
                + "for i in $(seq 1 90); do\n"
                + "  if curl -s -m 2 " + HEALTH_URL + " | grep -qi ok; then echo MK_IA_OK; exit 0; fi\n"
                + "  if ! kill -0 $(cat \"$HOME/.mk-ia.pid\") 2>/dev/null; then break; fi\n"
                + "  if [ $((i % 5)) -eq 0 ]; then echo MK_IA_CARREGANDO; fi\n"
                + "  sleep 2\n"
                + "done\n"
                + "echo MK_IA_ERRO\n"
                + "tail -n 15 \"" + LOG_FILE + "\" 2>/dev/null\n";
    }

    /** Desliga: mata pelo pid guardado e pelo padrao da porta. */
    public static String stopScript() {
        return "if [ -f \"$HOME/.mk-ia.pid\" ]; then kill $(cat \"$HOME/.mk-ia.pid\") 2>/dev/null; rm -f \"$HOME/.mk-ia.pid\"; fi\n"
                + "pkill -f '[l]lama.*--port " + PORT + "' 2>/dev/null\n"
                + "sleep 1\n"
                + "echo MK_IA_DESLIGADA\n";
    }

    /** Traduz a saida do script de ligar em estado + mensagem. */
    public static String[] parseStartOutput(String out) {
        String o = out == null ? "" : out;
        if (o.contains("MK_IA_JA_LIGADA")) {
            return new String[]{STATE_ON,
                    "MK IA ja estava ligada na porta " + PORT
                    + ". Reaproveitei o servidor que ja estava rodando."};
        }
        if (o.contains("MK_IA_OK")) {
            return new String[]{STATE_ON,
                    "MK IA ligada. Ela ja aparece no seletor de modelo do chat."};
        }
        if (o.contains("MK_IA_SEM_SERVIDOR")) {
            return new String[]{STATE_ERROR,
                    "Tentei instalar o servidor llama.cpp no Termux "
                    + "(pkg install llama-cpp) e nao consegui. Confira "
                    + "a internet, abre o Termux uma vez e aperta Ligar "
                    + "de novo. Manual: pkg install llama-cpp -y"};
        }
        if (o.contains("MK_IA_SEM_ARQUIVO")) {
            return new String[]{STATE_ERROR,
                    "Nao achei o arquivo .gguf nesse caminho. Confira "
                    + "se o modelo esta baixado no celular e escolha "
                    + "o arquivo de novo. O app nao baixa sozinho."};
        }
        // 1.4.10: erro mostra SO o log real do servidor (depois do
        // marcador MK_IA_ERRO). Antes, a saida da ponte podia vir
        // com aviso interno/prompt ("processo rodando em segundo
        // plano", backgroundNote) e isso aparecia como se fosse
        // log do servidor no POCO.
        String tail = o;
        int marker = tail.lastIndexOf("MK_IA_ERRO");
        if (marker >= 0) {
            tail = tail.substring(marker + "MK_IA_ERRO".length());
        }
        StringBuilder clean = new StringBuilder();
        for (String line : tail.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.equals("MK_IA_CARREGANDO")
                    || t.startsWith("processo rodando em segundo plano")
                    || t.startsWith("[Code Mobile MK]")
                    || t.startsWith("código de saída")
                    || t.startsWith("codigo de saida")) {
                continue;
            }
            if (clean.length() > 0) clean.append("\n");
            clean.append(t);
        }
        tail = clean.toString().trim();
        if (tail.length() > 600) tail = tail.substring(tail.length() - 600);
        return new String[]{STATE_ERROR,
                "A MK IA nao subiu. Ultimas linhas do servidor: "
                + (tail.isEmpty() ? "(sem registro)" : tail)};
    }

    /**
     * Caminho real a partir do id de documento do seletor Android
     * (primary:Download/mk-ia-7b.gguf). Null se nao der pra saber:
     * ai o MK digita o caminho ou move o arquivo pra Download.
     */
    public static String pathFromDocumentId(String docId) {
        if (docId == null) return null;
        if (docId.startsWith("primary:")) {
            return "/storage/emulated/0/" + docId.substring("primary:".length());
        }
        if (docId.startsWith("raw:")) {
            return docId.substring("raw:".length());
        }
        return null;
    }

    /** Pasta conhecida (acessivel ao Termux) p/ copiar o modelo. */
    public static final String MODEL_DIR =
            "/storage/emulated/0/Documents/CodeMobileMK/modelos";

    /** Nome seguro de arquivo (sem pasta, sem ../). */
    public static String safeFileName(String name, String size) {
        String n = name == null ? "" : name.trim();
        int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (slash >= 0) n = n.substring(slash + 1);
        if (n.isEmpty() || !n.toLowerCase().endsWith(".gguf")) {
            return defaultFileName(size);
        }
        return n;
    }

    /** Destino da copia quando o seletor nao da caminho real. */
    public static String copyDestination(String name, String size) {
        return MODEL_DIR + "/" + safeFileName(name, size);
    }

    /** Locais comuns onde o modelo costuma estar baixado. */
    public static String[] commonCandidates(String name, String size) {
        String n = safeFileName(name, size);
        return new String[]{
                "/storage/emulated/0/Download/" + n,
                "/storage/emulated/0/Downloads/" + n,
                "/storage/emulated/0/Documents/" + n,
                MODEL_DIR + "/" + n,
        };
    }
}
