package com.mk.codemobile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Testes unitarios em Java puro (sem JUnit/emulador), rodam na VM
 * com ./run-tests.sh antes de cada entrega. Se um falhar, a versao
 * nao sai. Cobre ToolParser, ZipImport, HistoryCompactor,
 * SessionMemory e, da 1.3.0, CommandGuard e ErrorLoop.
 */
public final class Tests {
    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean cond) {
        if (cond) {
            passed++;
        } else {
            failed++;
            System.out.println("FALHOU: " + name);
        }
    }

    private static void section(String name) {
        System.out.println("-- " + name);
    }

    private interface Section { void run() throws Exception; }

    private static void runSection(String name, Section s) {
        try {
            s.run();
        } catch (Throwable t) {
            failed++;
            System.out.println("SECAO ABORTOU: " + name + " (" + t + ")");
        }
    }

    public static void main(String[] args) throws Exception {
        runSection("toolParser", Tests::toolParser);
        runSection("zipImport", Tests::zipImport);
        runSection("historyCompactor", Tests::historyCompactor);
        runSection("sessionMemory", Tests::sessionMemory);
        runSection("commandGuard", Tests::commandGuard);
        runSection("errorLoop", Tests::errorLoop);
        runSection("samples", Tests::samples);
        runSection("fileTools", Tests::fileTools);
        runSection("turnQueue", Tests::turnQueue);
        runSection("bgCommand", Tests::bgCommand);
        runSection("sessionSync", Tests::sessionSync);
        runSection("shizukuTools", Tests::shizukuTools);
        runSection("copilotTools", Tests::copilotTools);
        runSection("apkInspectorAndReplace",
                Tests::apkInspectorAndReplace);
        runSection("backupTools", Tests::backupTools);
        runSection("gitTools", Tests::gitTools);
        runSection("previewTools", Tests::previewTools);
        runSection("widgetTools", Tests::widgetTools);
        runSection("mkIaTools", Tests::mkIaTools);
        runSection("ocrTools", Tests::ocrTools);
        runSection("controlTools", Tests::controlTools);
        runSection("buildClaimGuard", Tests::buildClaimGuard);
        System.out.println("RESULTADO: " + passed + " passaram, "
                + failed + " falharam");
        if (failed > 0) System.exit(1);
    }

    // ------------------------------------------------------ ToolParser

    private static void toolParser() {
        section("ToolParser");
        List<String> own = ToolParser.parse(
                "Vou ler.\n```tool\n{\"action\":\"read_file\","
                        + "\"path\":\"main.py\"}\n```");
        check("formato proprio", own.size() == 1
                && own.get(0).contains("read_file")
                && own.get(0).contains("main.py"));

        List<String> xml = ToolParser.parse(
                "<tool_call><function=read_file>"
                        + "<parameter=path>a.txt</parameter>"
                        + "</function></tool_call>");
        check("XML tool_call", xml.size() == 1
                && xml.get(0).contains("a.txt"));

        List<String> invoke = ToolParser.parse(
                "<function_calls><invoke name=\"list_files\">"
                        + "</invoke></function_calls>");
        check("XML invoke", invoke.size() == 1
                && invoke.get(0).contains("list_files"));

        List<String> json = ToolParser.parse(
                "{\"tool\":\"run_termux\",\"args\":{\"command\":\"ls\"}}");
        check("JSON tool/args", json.size() == 1
                && json.get(0).contains("run_termux"));

        List<String> batch = ToolParser.parse(
                "```tool\n{\"action\":\"read_file\",\"path\":\"a\"}\n```\n"
                        + "```tool\n{\"action\":\"read_file\","
                        + "\"path\":\"b\"}\n```\n"
                        + "```tool\n{\"action\":\"list_files\"}\n```");
        check("batching varias ferramentas", batch.size() == 3);

        String visible = ToolParser.strip(
                "Oi MK\n```tool\n{\"action\":\"list_files\"}\n```\npronto");
        check("strip nao vaza marcacao", visible.contains("Oi MK")
                && !visible.contains("tool")
                && !visible.contains("list_files"));

        check("texto comum sem ferramenta",
                ToolParser.parse("so uma resposta normal").isEmpty()
                        && !ToolParser.hasUnparsedToolMarkup(
                                "so uma resposta normal"));

        // Resposta truncada no meio (limite de tokens/queda de rede):
        // sem excecao e sem vazar marcacao crua pro chat.
        String truncJson = "Vou rodar:\n```tool\n{\"action\":\"run_termux\","
                + "\"command\":\"git clone https://exemplo";
        boolean threw = false;
        List<String> tp = null;
        String ts = null;
        try {
            tp = ToolParser.parse(truncJson);
            ts = ToolParser.strip(truncJson);
        } catch (Throwable e) {
            threw = true;
        }
        check("JSON truncado sem excecao", !threw && tp != null);
        check("JSON truncado nao vaza pro chat", ts != null
                && !ts.contains("run_termux") && !ts.contains("```tool")
                && ts.contains("Vou rodar"));

        String truncXml = "Lendo <tool_call><function=read_file>"
                + "<parameter=path>segredo.txt";
        threw = false;
        String xs = null;
        try {
            ToolParser.parse(truncXml);
            xs = ToolParser.strip(truncXml);
        } catch (Throwable e) {
            threw = true;
        }
        check("XML truncado sem excecao", !threw);
        check("XML truncado nao vaza marcacao", xs != null
                && !xs.contains("<tool_call")
                && !xs.contains("<function")
                && !xs.contains("<parameter"));
        check("marcacao ilegivel detectada",
                ToolParser.hasUnparsedToolMarkup(truncXml));

        // 1.4.1: bug real POCO (Gemini Flash Lite, shizuku_shell
        // recusado em qualquer formato) + variacoes de modelo fraco.
        List<String> shz = ToolParser.parse(
                "Vou listar os pacotes.\n```tool\n"
                        + "{\"action\":\"shizuku_shell\","
                        + "\"command\":\"pm list packages\"}\n```");
        check("shizuku_shell formato proprio", shz.size() == 1
                && shz.get(0).contains("\"action\":\"shizuku_shell\"")
                && shz.get(0).contains("pm list packages"));
        check("shizuku hifen e maiuscula", ToolParser.parse(
                "```tool\n{\"action\":\"SHIZUKU-SHELL\","
                        + "\"command\":\"id\"}\n```").size() == 1);
        check("aspas simples e virgula sobrando", ToolParser.parse(
                "```tool\n{'action':'shizuku_shell',"
                        + "'command':'pm list packages',}\n```")
                .size() == 1);
        check("chave sem aspas", ToolParser.parse(
                "{action: \"shizuku_shell\", command: \"id\"}")
                .size() == 1);
        check("parametros aninhados", ToolParser.parse(
                "{\"tool\":\"shizuku_shell\",\"parameters\":"
                        + "{\"command\":\"id\",\"timeout\":30}}")
                .get(0).contains("\"timeout\":\"30\""));
        check("arguments como string JSON", ToolParser.parse(
                "{\"name\":\"shizuku_shell\",\"arguments\":"
                        + "\"{\\\"command\\\":\\\"id\\\"}\"}").size() == 1);
        check("cerca json com texto em volta", ToolParser.parse(
                "Claro! Aqui vai:\n```json\n"
                        + "{\"action\":\"shizuku_shell\","
                        + "\"command\":\"id\"}\n```\nPronto.").size() == 1);
        check("XML shizuku", ToolParser.parse(
                "<tool_call><function=shizuku_shell>"
                        + "<parameter=command>pm list packages</parameter>"
                        + "</function></tool_call>").size() == 1);
        check("XML tool name aspas simples", ToolParser.parse(
                "<tool name='shizuku-shell'>"
                        + "<parameter name='command'>id</parameter>"
                        + "</tool>").size() == 1);
        check("chamada estilo funcao", ToolParser.parse(
                "shizuku_shell(command=\"pm list packages\")")
                .size() == 1);
        check("chamada posicional", ToolParser.parse(
                "SHIZUKU-SHELL('pm list packages')")
                .get(0).contains("pm list packages"));
        check("inspect/replace/git conhecidos",
                ToolParser.parse("```tool\n{\"action\":\"inspect_apk\","
                        + "\"path\":\"a.apk\"}\n```").size() == 1
                && ToolParser.parse("```tool\n"
                        + "{\"action\":\"replace_in_files\","
                        + "\"query\":\"a\",\"replacement\":\"b\"}\n```")
                        .size() == 1
                && ToolParser.parse("```tool\n"
                        + "{\"action\":\"git_status\"}\n```").size() == 1);
        check("shizuku_type mantem text", ToolParser.parse(
                "```tool\n{\"action\":\"shizuku_type\","
                        + "\"text\":\"oi\"}\n```")
                .get(0).contains("\"text\":\"oi\""));
        check("prosa nao executa", ToolParser.parse(
                "Você pode usar shizuku_shell para listar pacotes.")
                .isEmpty());

        // 1.4.1: Gemma pensando alto no POCO, sem emitir a acao.
        String gemma = "The user wants me to list the packages. "
                + "I will just execute `pm list packages` using "
                + "shizuku_shell.";
        check("raciocinio com comando claro executa",
                ToolParser.parse(gemma).size() == 1
                && ToolParser.parse(gemma).get(0)
                        .contains("\"action\":\"shizuku_shell\"")
                && ToolParser.parse(gemma).get(0)
                        .contains("pm list packages"));
        check("raciocinio cru nao aparece no chat",
                ToolParser.strip(gemma).isEmpty()
                && !ToolParser.visiblePrefix(gemma)
                        .contains("The user"));
        check("resposta final apos raciocinio aparece",
                ToolParser.strip(gemma + "\n\nPronto, listando.")
                        .equals("Pronto, listando."));
        check("tag think escondida e acao extraida",
                ToolParser.strip("<think>The user wants x. "
                        + "I will run it.</think>Feito.")
                        .equals("Feito.")
                && ToolParser.parse("<think>plan</think>\n```tool\n"
                        + "{\"action\":\"shizuku_shell\","
                        + "\"command\":\"id\"}\n```").size() == 1);
        check("sugestao sem intencao nao executa", ToolParser.parse(
                "Você pode usar shizuku_shell com `pm list packages` "
                        + "para listar.").isEmpty());
        String unsafe = "The user wants cleanup. I will just execute "
                + "`rm -rf /sdcard/x` using shizuku_shell.";
        check("comando inseguro inferido nao executa",
                ToolParser.parse(unsafe).isEmpty()
                && ToolParser.hasUnparsedToolMarkup(unsafe));
        check("settings put inferido nao executa", ToolParser.parse(
                "I will just execute `settings put global x 1` "
                        + "using shizuku_shell.").isEmpty());
        check("dois comandos ambiguos nao executam", ToolParser.parse(
                "I will just execute `pm list packages` and "
                        + "`id` using shizuku_shell.").isEmpty());
        check("pipe para grep de leitura executa", ToolParser.parse(
                "I will just execute `pm list packages | grep mk` "
                        + "using shizuku_shell.").size() == 1);
        check("so raciocinio pede repeticao",
                ToolParser.hasUnparsedToolMarkup(
                        "The user wants a list. I should think "
                                + "about which tool to use."));
        check("503 tenta de novo uma vez so",
                ErrorLoop.shouldRetryHttp(503, 0, false)
                && !ErrorLoop.shouldRetryHttp(503, 1, false)
                && !ErrorLoop.shouldRetryHttp(503, 0, true)
                && !ErrorLoop.shouldRetryHttp(429, 0, false)
                && !ErrorLoop.shouldRetryHttp(500, 0, false));
    }

    // ------------------------------------------------------- ZipImport

    private static byte[] makeZip(String[][] entries) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            for (String[] e : entries) {
                zos.putNextEntry(new ZipEntry(e[0]));
                if (e.length > 1 && e[1] != null) {
                    zos.write(e[1].getBytes(StandardCharsets.UTF_8));
                }
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    private static void zipImport() throws Exception {
        section("ZipImport");
        File tmp = Files.createTempDirectory("cmk-test-zip").toFile();
        File dest = new File(tmp, "dest");
        File destOther = new File(tmp, "dest_outra");

        check("zip-slip .. recusado",
                ZipImport.safeEntryFile(dest, "../evil.txt") == null);
        check("zip-slip aninhado recusado",
                ZipImport.safeEntryFile(dest, "a/../../evil.txt") == null);
        check("caminho absoluto recusado",
                ZipImport.safeEntryFile(dest, "/etc/passwd") == null);
        check("prefixo parecido nao escapa",
                ZipImport.safeEntryFile(dest, "../dest_outra/evil.txt")
                        == null);
        check("barra invertida de escape recusada",
                ZipImport.safeEntryFile(dest, "..\\evil.txt") == null);
        check("byte nulo recusado",
                ZipImport.safeEntryFile(dest, "a\0b.txt") == null);
        check("entrada normal aceita",
                ZipImport.safeEntryFile(dest, "src/main.py") != null);
        check("limites definidos", ZipImport.MAX_ENTRIES == 5000
                && ZipImport.MAX_TOTAL_BYTES == 500L * 1024 * 1024);

        byte[] zip = makeZip(new String[][]{
                {"src/main.py", "print(1)"},
                {"../evil.txt", "x"},
                {"a\\b.txt", "y"},
                {"README.md", "oi"},
        });
        ZipImport.Result r = ZipImport.extract(
                new ByteArrayInputStream(zip), dest, null);
        check("extrai validos e pula slip", r.files == 3 && r.skipped == 1
                && new File(dest, "src/main.py").exists()
                && !new File(tmp, "evil.txt").exists());
        check("barra invertida vira pasta", new File(dest, "a/b.txt")
                .exists());

        // Symlink dentro do destino apontando pra fora: entrada por
        // ele tem que ser pulada, nada escrito fora.
        File outside = new File(tmp, "fora");
        outside.mkdirs();
        File dest2 = new File(tmp, "dest2");
        dest2.mkdirs();
        Files.createSymbolicLink(new File(dest2, "link").toPath(),
                outside.toPath());
        byte[] zipLink = makeZip(new String[][]{
                {"link/evil.txt", "x"},
                {"ok.txt", "y"},
        });
        ZipImport.Result r2 = ZipImport.extract(
                new ByteArrayInputStream(zipLink), dest2, null);
        check("symlink nao escapa do destino", r2.skipped == 1
                && !new File(outside, "evil.txt").exists()
                && new File(dest2, "ok.txt").exists());

        // Entrada que seria symlink vira arquivo comum, nao link.
        File dest3 = new File(tmp, "dest3");
        byte[] zipSym = makeZip(new String[][]{{"atalho", "/etc/passwd"}});
        ZipImport.extract(new ByteArrayInputStream(zipSym), dest3, null);
        check("entrada symlink vira arquivo comum",
                new File(dest3, "atalho").isFile()
                        && !Files.isSymbolicLink(
                                new File(dest3, "atalho").toPath()));

        // Limite de entradas.
        String[][] many = new String[ZipImport.MAX_ENTRIES + 1][];
        for (int i = 0; i < many.length; i++) {
            many[i] = new String[]{"f" + i + ".txt", ""};
        }
        boolean limitThrew = false;
        try {
            ZipImport.extract(new ByteArrayInputStream(makeZip(many)),
                    new File(tmp, "dest4"), null);
        } catch (Exception e) {
            limitThrew = e.getMessage() != null
                    && e.getMessage().contains("limite");
        }
        check("limite de entradas dispara", limitThrew);
    }

    // ------------------------------------------------ HistoryCompactor

    private static List<String[]> history(int msgs, int charsEach) {
        List<String[]> h = new ArrayList<>();
        char[] fill = new char[charsEach];
        Arrays.fill(fill, 'x');
        String body = new String(fill);
        for (int i = 0; i < msgs; i++) {
            h.add(new String[]{i % 2 == 0 ? "user" : "assistant",
                    body + i});
        }
        return h;
    }

    private static void historyCompactor() {
        section("HistoryCompactor");
        List<String[]> small = history(10, 100);
        check("abaixo do limiar nao compacta",
                !HistoryCompactor.shouldCompact(small, false, 0));
        check("abaixo do limiar envia tudo",
                HistoryCompactor.historyToSend(small).size() == 10);

        List<String[]> big = history(40, 2000); // 80k chars
        check("acima do limiar compacta",
                HistoryCompactor.shouldCompact(big, false, 0));
        check("recentes na integra", HistoryCompactor.keepCount(big)
                == HistoryCompactor.KEEP_RECENT);
        List<String[]> sent = HistoryCompactor.historyToSend(big);
        check("envio truncado seguro nas recentes",
                sent.size() == HistoryCompactor.KEEP_RECENT
                        && sent.get(sent.size() - 1)[1]
                                .endsWith("39"));

        // Trava pos-falha: so tenta de novo apos crescer o bastante.
        long lock = HistoryCompactor.charsOf(big)
                + HistoryCompactor.RETRY_GROWTH_CHARS;
        check("trava pos-falha segura",
                !HistoryCompactor.shouldCompact(big, false, lock));
        check("/resumir forca mesmo com trava",
                HistoryCompactor.shouldCompact(big, true, lock));

        // Todas as mensagens gigantes: as 12 recentes sozinhas passam
        // do limiar. keepCount respeita o minimo e o ciclo de
        // compactacao termina (sem loop infinito).
        List<String[]> huge = history(20, 20_000);
        int keep = HistoryCompactor.keepCount(huge);
        check("gigantes: keep entre minimo e maximo",
                keep >= HistoryCompactor.MIN_KEEP
                        && keep <= HistoryCompactor.KEEP_RECENT);
        List<String[]> cur = new ArrayList<>(huge);
        int iterations = 0;
        while (HistoryCompactor.shouldCompact(cur, false, 0)
                && iterations < 100) {
            int old = HistoryCompactor.oldCount(cur);
            if (old <= 0) break;
            cur = new ArrayList<>(cur.subList(old, cur.size()));
            iterations++;
        }
        check("gigantes: compactacao termina", iterations < 100
                && cur.size() >= HistoryCompactor.MIN_KEEP);
        check("gigantes: envio limitado",
                HistoryCompactor.historyToSend(huge).size()
                        == HistoryCompactor.keepCount(huge));

        String capped = HistoryCompactor.capSummary(
                new String(new char[20_000]).replace('\0', 'y'));
        check("resumo tem teto", capped.length()
                <= HistoryCompactor.SUMMARY_MAX_CHARS + 100);
        check("prompt do resumo tem campos obrigatorios",
                HistoryCompactor.summarySystemPrompt()
                        .contains("Próximo passo")
                        || HistoryCompactor.summarySystemPrompt()
                                .toLowerCase().contains("próximo"));
    }

    // -------------------------------------------------- SessionMemory

    private static void sessionMemory() {
        section("SessionMemory");
        List<String> pinned = new ArrayList<>();
        pinned = SessionMemory.pin(pinned,
                "Faz um app de lista de compras e me manda o APK");
        for (int i = 0; i < 20; i++) {
            pinned = SessionMemory.pin(pinned,
                    "Pedido relevante numero " + i
                            + " com texto suficiente pra fixar aqui");
        }
        check("pedido original nunca sai", pinned.get(0)
                .contains("lista de compras"));
        check("teto de fixados", pinned.size()
                <= SessionMemory.MAX_PINNED);
        check("continuacao curta nao fixa",
                !SessionMemory.shouldPin("continua", false)
                        && SessionMemory.shouldPin(
                                "Agora muda a tela inicial inteira "
                                        + "para o padrao novo que eu pedi",
                                false));

        List<String[]> display = Arrays.asList(
                new String[]{"user", "Instala esse repositorio e roda"},
                new String[]{"assistant", "ok"},
                new String[]{"user", "continua"});
        List<String> derived = SessionMemory.derivePinned(display);
        check("derivePinned de sessao antiga", derived.size() == 1
                && derived.get(0).contains("repositorio"));

        Map<String, Integer> counts = new HashMap<>();
        List<String> log = new ArrayList<>();
        for (int i = 0; i < SessionMemory.MAX_ACTION_ENTRIES + 10; i++) {
            log = SessionMemory.record(log, counts,
                    SessionMemory.formatEntry("termux", "10:00",
                            "run_termux `$ cmd" + i + "`",
                            "sucesso (saída 0)", ""));
        }
        check("registro tem teto", log.size()
                == SessionMemory.MAX_ACTION_ENTRIES);
        check("antigas viram contagem",
                counts.getOrDefault("termux", 0) == 10);
        check("bloco do registro manda nao repetir",
                SessionMemory.actionLogBlock(log, counts)
                        .contains("NÃO repita"));
        check("classify sucesso/erro/rejeitado",
                SessionMemory.classify("código de saída 0")
                        .startsWith("sucesso")
                        && SessionMemory.classify("código de saída 1")
                                .startsWith("erro")
                        && SessionMemory.classify("REJEITADO pelo usuário")
                                .contains("rejeitado"));

        // Campo ausente/corrompido (sessao antiga): nada quebra.
        boolean threw = false;
        try {
            check("pin com null", SessionMemory.pin(null,
                    "Primeiro pedido do MK aqui").size() == 1);
            check("derivePinned com null",
                    SessionMemory.derivePinned(null).isEmpty());
            Map<String, Integer> c2 = new HashMap<>();
            c2.put("termux", 3);
            check("actionLogBlock log null com contagem",
                    SessionMemory.actionLogBlock(null, c2)
                            .contains("3x termux"));
            check("record com nulls",
                    SessionMemory.record(null, null,
                            "[termux] 10:00 x -> sucesso").size() == 1);
            List<String> withNull = Arrays.asList("pedido original", null);
            check("pinnedBlock com null dentro",
                    SessionMemory.pinnedBlock(withNull)
                            .contains("pedido original"));
            check("shouldPin null", !SessionMemory.shouldPin(null, true));
        } catch (Throwable e) {
            threw = true;
            e.printStackTrace();
        }
        check("corrompido/ausente sem excecao", !threw);
    }

    // --------------------------------------------------- CommandGuard

    private static CommandGuard.Level level(String cmd, File ws) {
        return CommandGuard.classify(cmd, ws).level;
    }

    private static void commandGuard() throws Exception {
        section("CommandGuard");
        File ws = Files.createTempDirectory("cmk-test-ws").toFile();
        CommandGuard.Level pass = CommandGuard.Level.PASS;
        CommandGuard.Level normal = CommandGuard.Level.NORMAL;
        CommandGuard.Level destr = CommandGuard.Level.DESTRUCTIVE;
        CommandGuard.Level blocked = CommandGuard.Level.BLOCKED;

        // Passa direto: uso comum.
        check("ls passa", level("ls -la", ws) == pass);
        check("rm -rf build/ passa", level("rm -rf build/", ws) == pass);
        check("rm -rf node_modules passa",
                level("rm -rf node_modules", ws) == pass);
        check("curl download comum passa",
                level("curl -O https://exemplo.com/a.zip", ws) == pass);
        check("curl > /dev/null passa (excecao)",
                level("curl -s https://exemplo.com > /dev/null", ws)
                        == pass);
        check("2>/dev/null passa",
                level("git status 2>/dev/null", ws) == pass);
        check("cat $PREFIX leitura passa",
                level("cat $PREFIX/etc/motd", ws) == pass);
        check("git comum passa", level("git commit -am ajuste", ws)
                == pass);
        check("compilar passa",
                level("./gradlew assembleDebug", ws) == pass);
        check("redirect dentro do workspace passa",
                level("echo oi > saida.txt", ws) == pass);

        // Confirmacao normal (botao Permitir tudo libera).
        check("curl | sh e normal",
                level("curl -s https://exemplo.com/i.sh | sh", ws)
                        == normal);
        check("wget | bash e normal",
                level("wget -qO- https://exemplo.com/i.sh | bash", ws)
                        == normal);
        check("sudo e normal", level("sudo apt update", ws) == normal);

        // Destrutivo: sempre confirma.
        check("rm fora do workspace",
                level("rm -rf /sdcard/Download/pasta", ws) == destr);
        check("rm ../ escapando", level("rm -rf ../outra-pasta", ws)
                == destr);
        check("rm .git", level("rm -rf .git", ws) == destr);
        check("rm -rf . na raiz", level("rm -rf .", ws) == destr);
        check("rm -rf * na raiz", level("rm -rf *", ws) == destr);
        check("git reset --hard",
                level("git reset --hard HEAD~1", ws) == destr);
        check("git clean -fdx", level("git clean -fdx", ws) == destr);
        check("git clean -fd", level("git clean -fd", ws) == destr);
        check("git push --force",
                level("git push --force origin main", ws) == destr);
        check("mv pra fora", level("mv projeto /sdcard/projeto", ws)
                == destr);
        check("chmod 777 recursivo na raiz",
                level("chmod -R 777 .", ws) == destr);
        check("chmod recursivo fora",
                level("chmod -R 755 /sdcard/pasta", ws) == destr);
        check("redirect pra fora",
                level("echo x > /sdcard/arquivo.txt", ws) == destr);
        check("find -delete na raiz",
                level("find . -name '*.tmp' -delete", ws) == destr);
        check("rm com variavel alvo",
                level("rm -rf $PREFIX/tmp/x", ws) == destr);

        // Bloqueio absoluto: nunca executa.
        check("rm -rf / bloqueado", level("rm -rf /", ws) == blocked);
        check("rm -rf /* bloqueado", level("rm -rf /*", ws) == blocked);
        check("rm -rf ~ bloqueado", level("rm -rf ~", ws) == blocked);
        check("rm -rf $HOME bloqueado",
                level("rm -rf $HOME", ws) == blocked);
        check("mkfs bloqueado", level("mkfs.ext4 /dev/block/sda1", ws)
                == blocked);
        check("dd em dispositivo bloqueado",
                level("dd if=img.iso of=/dev/block/sda", ws) == blocked);
        check("fork bomb bloqueada",
                level(":(){ :|:& };:", ws) == blocked);
        check("redirect /dev/sda bloqueado",
                level("echo x > /dev/sda", ws) == blocked);
        check("pior nivel vence no encadeado",
                level("ls && rm -rf /", ws) == blocked);
        check("destrutivo vence normal",
                level("curl -s https://e.com/i.sh | sh; rm -rf .git", ws)
                        == destr);

        // 1.3.1: furo curl com caminho absoluto/env/bash -c.
        check("curl | /bin/sh e normal",
                level("curl -s https://e.com/i.sh | /bin/sh", ws)
                        == normal);
        check("wget | caminho termux bash e normal",
                level("wget -qO- https://e.com/i.sh | "
                        + "/data/data/com.termux/files/usr/bin/bash", ws)
                        == normal);
        check("curl | env sh e normal",
                level("curl -s https://e.com/i.sh | env sh", ws)
                        == normal);
        check("curl | sh -s -- e normal",
                level("curl -s https://e.com/i.sh | sh -s -- arg", ws)
                        == normal);
        check("bash -c $(curl) e normal",
                level("bash -c \"$(curl -s https://e.com/i.sh)\"", ws)
                        == normal);
        check("curl -o arquivo passa",
                level("curl -o app.zip https://e.com/app.zip", ws)
                        == pass);
        check("curl | grep passa",
                level("curl -s https://e.com | grep sh", ws) == pass);

        // 1.3.1: acompanhamento de cd.
        check("cd build && rm -rf * passa",
                level("cd build && rm -rf *", ws) == pass);
        check("cd build; rm -rf * passa",
                level("cd build; rm -rf *", ws) == pass);
        check("cd sub && cd .. && rm -rf * destrutivo (raiz)",
                level("cd sub && cd .. && rm -rf *", ws) == destr);
        check("cd build && rm -rf ../outra destrutivo",
                level("cd build && rm -rf ../../outra", ws) == destr);
        check("cd build && rm arquivo passa",
                level("cd build && rm -rf gerado", ws) == pass);
        check("cd sem argumento e rm -rf * destrutivo",
                level("cd && rm -rf *", ws) == destr);
        check("cd $VAR e rm -rf x destrutivo",
                level("cd $PASTA && rm -rf x", ws) == destr);
        check("cd absoluto fora e rm relativo destrutivo",
                level("cd /sdcard && rm -rf pasta", ws) == destr);
        // Subshell: cwd guardado antes do parenteses e restaurado
        // depois, sem vazar pros comandos seguintes.
        check("subshell (cd build && rm -rf *) passa",
                level("(cd build && rm -rf *)", ws) == pass);
        check("subshell nao vaza: rm -rf * depois e destrutivo",
                level("(cd build && rm -rf *); rm -rf *", ws) == destr);
        check("subshell aninhado restaura",
                level("(cd a && (cd b && rm -rf *)); rm -rf *", ws)
                        == destr);

        // 1.3.1: persistencia sempre destrutiva.
        check("redirect ~/.bashrc destrutivo",
                level("echo x >> ~/.bashrc", ws) == destr);
        check("redirect .bashrc no workspace passa",
                level("echo x >> .bashrc", ws) == pass);
        check("cp pra ~/.termux/boot destrutivo",
                level("cp script.sh ~/.termux/boot/script.sh", ws)
                        == destr);
        check("tee ~/.zshrc destrutivo",
                level("echo x | tee ~/.zshrc", ws) == destr);
        check("write_file ~/.bashrc destrutivo",
                CommandGuard.classifyFileWrite("~/.bashrc", ws).level
                        == destr);
        check("write_file .git/hooks destrutivo",
                CommandGuard.classifyFileWrite(
                        ".git/hooks/pre-commit", ws).level == destr);
        check("write_file fora destrutivo",
                CommandGuard.classifyFileWrite(
                        "/sdcard/Download/x.txt", ws).level == destr);
        check("write_file escapando destrutivo",
                CommandGuard.classifyFileWrite("../x.txt", ws).level
                        == destr);
        check("write_file dentro passa",
                CommandGuard.classifyFileWrite("src/Main.java", ws).level
                        == pass);
        check("delete_file / bloqueado",
                CommandGuard.classifyFileWrite("/", ws).level == blocked);
        check("write_file authorized_keys destrutivo",
                CommandGuard.classifyFileWrite(
                        "~/.ssh/authorized_keys", ws).level == destr);

        // 1.3.1: excecao de exportacao cp/mv.
        check("mv apk pra Download passa",
                level("mv app.apk /sdcard/Download/", ws) == pass);
        check("cp zip pra Documents passa",
                level("cp projeto.zip /storage/emulated/0/Documents/",
                        ws) == pass);
        check("mv txt pra subpasta de Download passa",
                level("mv notas.txt /sdcard/Download/mk/", ws) == pass);
        check("mv png pra Download destrutivo",
                level("mv foto.png /sdcard/Download/", ws) == destr);
        check("mv apk pra /sdcard destrutivo",
                level("mv app.apk /sdcard/", ws) == destr);
        check("cp apk pra fora nao-exportacao destrutivo",
                level("cp app.apk /data/local/tmp/", ws) == destr);
        check("cp dentro do workspace passa",
                level("cp a.txt b.txt", ws) == pass);

        // Symlink dentro do workspace apontando pra fora.
        File outside = Files.createTempDirectory("cmk-test-out").toFile();
        Files.createSymbolicLink(new File(ws, "link").toPath(),
                outside.toPath());
        check("rm via symlink pra fora e destrutivo",
                level("rm -rf link/pasta", ws) == destr);
    }

    // ------------------------------------------------------ ErrorLoop

    private static void errorLoop() {
        section("ErrorLoop");
        ErrorLoop loop = new ErrorLoop();
        String err = "run_termux `$ make`:\nerror: cannot find symbol "
                + "linha 42 em /tmp/build123/Main.java:42\n"
                + "código de saída 1";
        check("1o erro nao para",
                loop.onResult("run_termux", "make", err, true)
                        == ErrorLoop.NONE);
        String err2 = "run_termux `$ make`:\nerror: cannot find symbol "
                + "linha 99 em /tmp/outro999/Main.java:99\n"
                + "código de saída 1";
        check("1a repeticao avisa (normalizado)",
                loop.onResult("run_termux", "make", err2, true)
                        == ErrorLoop.WARN);
        check("2a repeticao para",
                loop.onResult("run_termux", "make", err, true)
                        == ErrorLoop.STOP);

        // Ping-pong A B A B A.
        ErrorLoop pp = new ErrorLoop();
        int v = ErrorLoop.NONE;
        String[] seq = {"erro A", "erro B", "erro A", "erro B", "erro A"};
        for (String e : seq) {
            v = pp.onResult("run_termux", "cmd-" + e, e, true);
        }
        check("ping-pong A-B-A-B-A para no fim", v == ErrorLoop.STOP);
        check("guarda ultimas 2 assinaturas", pp.lastTwo().size() == 2);

        // Sucesso do mesmo comando limpa a contagem.
        ErrorLoop ok = new ErrorLoop();
        ok.onResult("run_termux", "make", err, true);
        ok.onResult("run_termux", "make", "código de saída 0", false);
        check("sucesso limpa contagem",
                ok.onResult("run_termux", "make", err, true)
                        == ErrorLoop.NONE);

        // Erros diferentes nao disparam.
        ErrorLoop diff = new ErrorLoop();
        diff.onResult("run_termux", "make", "erro um", true);
        check("erro diferente nao avisa",
                diff.onResult("run_termux", "make", "erro dois", true)
                        == ErrorLoop.NONE);
    }

    // ------------------------------------------------------ Samples

    private static void samples() {
        section("Samples (exemplos uma vez so)");
        check("primeira abertura semeia",
                Samples.decide(false, false, false)
                        == Samples.Decision.SEED);
        check("workspace com conteudo so marca",
                Samples.decide(false, true, false)
                        == Samples.Decision.MARK_ONLY);
        check("sessao existente so marca",
                Samples.decide(false, false, true)
                        == Samples.Decision.MARK_ONLY);
        check("flag ligada nunca recria (workspace vazio)",
                Samples.decide(true, false, false)
                        == Samples.Decision.NOTHING);
        check("flag ligada nunca recria (com conteudo)",
                Samples.decide(true, true, true)
                        == Samples.Decision.NOTHING);
        // 1.3.2: marcador em arquivo vale como flag.
        check("marcador sem flag nunca recria (workspace vazio)",
                Samples.decide(false, true, false, false)
                        == Samples.Decision.NOTHING);
        check("marcador sem flag nunca recria (com conteudo)",
                Samples.decide(false, true, true, true)
                        == Samples.Decision.NOTHING);
        check("flag sem marcador nunca recria",
                Samples.decide(true, false, false, false)
                        == Samples.Decision.NOTHING);
        check("sem flag/marcador, estado amplo so marca",
                Samples.decide(false, false, false, true)
                        == Samples.Decision.MARK_ONLY);
        check("sem flag/marcador/estado/conteudo semeia",
                Samples.decide(false, false, false, false)
                        == Samples.Decision.SEED);
        // Copia entre workspaces nao ressuscita apagado.
        check("copia faltantes so sem nenhum estado",
                Samples.shouldCopyMissingWorkspace(false, false, false));
        check("flag impede copia que ressuscita apagado",
                !Samples.shouldCopyMissingWorkspace(true, false, false));
        check("marcador impede copia que ressuscita apagado",
                !Samples.shouldCopyMissingWorkspace(false, true, false));
        check("estado salvo impede copia que ressuscita apagado",
                !Samples.shouldCopyMissingWorkspace(false, false, true));
    }

    // ---------------------------------------------------- FileTools

    private static void fileTools() throws Exception {
        section("FileTools (read_range/search_in_files)");
        StringBuilder big = new StringBuilder();
        for (int i = 1; i <= 1000; i++) {
            big.append("linha ").append(i).append('\n');
        }
        String range = FileTools.readRange(big.toString(), 10, 12);
        check("read_range numerado",
                range.contains("10: linha 10")
                        && range.contains("12: linha 12")
                        && !range.contains("13: linha 13"));
        check("read_range cabecalho total",
                range.contains("linhas 10-12 de 1000"));
        String capped = FileTools.readRange(big.toString(), 1, 1000);
        check("read_range teto com aviso",
                capped.contains("truncado")
                        && !capped.contains("1000: linha 1000"));
        check("read_range alem do fim avisa",
                FileTools.readRange("a\nb\n", 50, 60)
                        .contains("depois do fim"));
        check("read_range fim aberto",
                FileTools.readRange("a\nb\nc", 2, 0)
                        .contains("3: c"));

        File ws = Files.createTempDirectory("cmk-test-search").toFile();
        Files.write(new File(ws, "Main.java").toPath(),
                "class Main {\n  void compilaApk() {}\n}\n"
                        .getBytes(StandardCharsets.UTF_8));
        File sub = new File(ws, "src");
        sub.mkdirs();
        Files.write(new File(sub, "Util.java").toPath(),
                "// compila aqui tambem\n".getBytes(
                        StandardCharsets.UTF_8));
        File git = new File(ws, ".git");
        git.mkdirs();
        Files.write(new File(git, "config").toPath(),
                "compila segredo\n".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(ws, "bin.dat").toPath(),
                new byte[]{'c', 'o', 'm', 'p', 'i', 'l', 'a', 0, 1});
        String found = FileTools.searchInFiles(ws, "compila", "", "", 0);
        check("search acha com arquivo:linha",
                found.contains("Main.java:2:")
                        && found.contains("src/Util.java:1:"));
        check("search ignora .git e binario",
                !found.contains("config") && !found.contains("bin.dat"));
        check("search glob filtra",
                FileTools.searchInFiles(ws, "compila", "", "*.java", 0)
                        .contains("2 ocorrencias")
                && FileTools.searchInFiles(ws, "compila", "", "*.py", 0)
                        .contains("nada encontrado"));
        check("search subpasta limita",
                FileTools.searchInFiles(ws, "compila", "src", "", 0)
                        .contains("1 ocorrencia"));
        check("search fora do workspace recusa",
                FileTools.searchInFiles(ws, "compila", "../", "", 0)
                        .contains("fora do workspace"));
        check("search sem query avisa",
                FileTools.searchInFiles(ws, " ", "", "", 0)
                        .contains("faltou"));
        // Parser aceita as ferramentas novas nos formatos.
        List<String> parsed = ToolParser.parse(
                "```tool\n{\"action\":\"read_range\",\"path\":"
                        + "\"Main.java\",\"startLine\":10,"
                        + "\"endLine\":20}\n```");
        check("parser read_range",
                parsed.size() == 1
                        && parsed.get(0).contains("read_range"));
        List<String> parsed2 = ToolParser.parse(
                "<tool_call><function=search_in_files>"
                        + "<parameter=query>compila</parameter>"
                        + "</function></tool_call>");
        check("parser search_in_files XML",
                parsed2.size() == 1
                        && parsed2.get(0).contains("search_in_files"));
    }

    // ------------------------------------------------------ TurnQueue
    private static void turnQueue() {
        section("TurnQueue (fila/turno 1.3.3)");
        TurnQueue q = new TurnQueue();
        int g1 = q.beginTurn();
        q.enqueue("primeira");
        q.enqueue("segunda");
        check("fila nao anda com turno rodando", q.pollIfIdle() == null);
        check("finish da geracao atual fecha", q.finish(g1) && q.isIdle());
        check("drena em ordem", "primeira".equals(q.pollIfIdle())
                && "segunda".equals(q.pollIfIdle())
                && q.pollIfIdle() == null);
        // Thread velha nao desliga turno novo.
        int g2 = q.beginTurn();
        int g3 = q.beginTurn();
        check("finish velho ignorado", !q.finish(g2) && q.isRunning()
                && q.isCurrent(g3));
        check("finish atual fecha", q.finish(g3));
        // Cancelar invalida geracao e libera fila.
        int g4 = q.beginTurn();
        q.enqueue("depois do cancel");
        int cancelGen = q.cancel();
        check("cancelar entra em CANCELLING",
                cancelGen > 0 && q.state() == TurnQueue.CANCELLING
                && !q.isCurrent(g4));
        check("fila espera liberacao", q.pollIfIdle() == null);
        check("thread antiga saindo libera na hora",
                q.finishStaleDuringCancel(g4) && q.isIdle());
        check("fila anda apos cancelar",
                "depois do cancel".equals(q.pollIfIdle()));
        // Liberacao forcada (thread presa nao sai).
        int g5 = q.beginTurn();
        q.enqueue("forcada");
        int cg2 = q.cancel();
        check("forceIdle libera sem a thread",
                q.forceIdle(cg2) && "forcada".equals(q.pollIfIdle()));
        check("finish da thread presa depois e ignorado",
                !q.finish(g5) && q.isIdle());
        check("cancelar sem turno nao faz nada", q.cancel() == -1);
        // Descartar item do chip + fantasma ao reabrir.
        q.enqueue("a"); q.enqueue("b");
        check("removeAt descarta item", "a".equals(q.removeAt(0))
                && q.size() == 1);
        int g6 = q.beginTurn();
        q.resetGhost();
        check("resetGhost mantem fila e libera",
                q.isIdle() && !q.isCurrent(g6)
                && "b".equals(q.pollIfIdle()));
    }

    // ------------------------------------------------------ BgCommand
    private static void bgCommand() {
        section("BgCommand (servidor/watchdog 1.3.3/1.3.4)");
        check("nohup & detectado", BgCommand.isBackground(
                "pkill -f \"[s]ervidor.py 8082\" || true; cd x && "
                + "nohup python3 servidor.py 8082 > ponte.log 2>&1 &"));
        check("setsid detectado", BgCommand.isBackground(
                "setsid python3 servidor.py 8082 </dev/null "
                + "> ponte.log 2>&1 & echo ok"));
        check("& simples detectado",
                BgCommand.isBackground("python3 app.py &"));
        check("disown detectado",
                BgCommand.isBackground("python3 app.py; disown"));
        check("http.server sem & detectado", BgCommand.isBackground(
                "python3 -m http.server 8000 --bind 127.0.0.1"));
        check("comando normal nao envolve",
                !BgCommand.isBackground("git --version")
                && !BgCommand.isBackground("ls -la && echo fim")
                && !BgCommand.isBackground("curl -s http://127.0.0.1:8082/")
                && !BgCommand.isBackground("echo oi 2>&1")
                && !BgCommand.isBackground("pkg install python"));
        check("pkill sozinho nao e background", !BgCommand.isBackground(
                "pkill -f \"[s]ervidor.py 8082\""));
        String wrap = BgCommand.backgroundWrap("/w/.cmd-1.sh",
                "/w/.cmd-1.log", "/w/.cmd-1.exit");
        check("wrap 1.3.4: nohup sem setsid, wake-lock opcional",
                wrap.contains("nohup bash '/w/.cmd-1.sh'")
                && wrap.contains("> '/w/.cmd-1.log' 2>&1 &")
                && !wrap.contains("setsid")
                && !wrap.contains("disown")
                && wrap.contains("command -v termux-wake-lock")
                && wrap.contains("&& termux-wake-lock;")
                && !wrap.contains("termux-wake-unlock")
                && wrap.contains("echo 0 > '/w/.cmd-1.exit'"));
        check("aviso pra IA: curl/grep, honestidade, sem setsid",
                BgCommand.backgroundNote().contains("curl")
                && BgCommand.backgroundNote().contains("grep")
                && BgCommand.backgroundNote().contains("nunca invente")
                && BgCommand.backgroundNote().contains("Nunca use setsid")
                && BgCommand.backgroundNote().contains("[s]ervidor.py"));
        long t0 = 1_000_000L;
        check("watchdog nao libera cedo",
                !BgCommand.watchdogRelease("sleep 999", t0, t0,
                        t0 + 30_000, 120));
        check("watchdog libera sem saida apos 90s",
                BgCommand.watchdogRelease("sleep 999", t0, t0,
                        t0 + 91_000, 600));
        check("watchdog nao libera com saida recente",
                !BgCommand.watchdogRelease("build", t0, t0 + 100_000,
                        t0 + 120_000, 600));
        check("instalacao tem janela maior",
                !BgCommand.watchdogRelease("pkg install python", t0, t0,
                        t0 + 120_000, 600)
                && BgCommand.watchdogRelease("pkg install python",
                        t0, t0, t0 + 241_000, 600));
        check("watchdog nao atropela timeout total",
                !BgCommand.watchdogRelease("sleep 999", t0, t0,
                        t0 + 119_500, 120));
    }

    // ------------------------------------------------------ SessionSync
    private static SessionSync.Session syncSess(String id, String title,
            long updated, String[][] msgs) {
        SessionSync.Session s = new SessionSync.Session();
        s.id = id; s.title = title; s.updatedAt = updated;
        s.createdAt = updated - 100000;
        for (int i = 0; i < msgs.length; i++) {
            s.messages.add(new SessionSync.Msg(msgs[i][0], msgs[i][1],
                    msgs[i][2], Long.parseLong(msgs[i][3]), "", i));
        }
        return s;
    }

    private static void sessionSync() {
        section("SessionSync (chat app+site 1.3.5)");
        SessionSync.Session app = syncSess("app-1", "Do app", 5000,
                new String[][]{{"m1","user","oi","1000"},
                        {"m2","ai","ola","2000"}});
        app.summary = "resumo app"; app.summaryCount = 10;
        app.pinned.add("pedido original"); app.chatTokens = 700;
        SessionSync.Session web = syncSess("app-1", "Do site", 9000,
                new String[][]{{"m2","ai","ola","2000"},
                        {"m3","user","continua daqui","8000"}});
        web.actionLog.add("rodou git --version"); web.chatTokens = 300;
        java.util.List<SessionSync.Session> merged =
                SessionSync.mergeLists(
                        java.util.Collections.singletonList(app),
                        java.util.Collections.singletonList(web));
        check("uniao sem perda app+site",
                merged.size() == 1
                && merged.get(0).messages.size() == 3
                && merged.get(0).messages.get(2).text
                        .equals("continua daqui"));
        check("titulo do mais recente, resumo nao zera",
                merged.get(0).title.equals("Do site")
                && merged.get(0).summary.equals("resumo app")
                && merged.get(0).summaryCount == 10
                && merged.get(0).pinned.contains("pedido original")
                && merged.get(0).actionLog.size() == 1
                && merged.get(0).chatTokens == 700);
        // conflito: mesmo id, texto parcial x completo
        SessionSync.Session parcial = syncSess("x", "T", 5000,
                new String[][]{{"m1","ai","resposta par","1000"}});
        SessionSync.Session completa = syncSess("x", "T", 6000,
                new String[][]{{"m1","ai","resposta parcial completa",
                        "1000"}});
        check("conflito mesmo id: texto maior vence, sem duplicar",
                SessionSync.mergeSession(parcial, completa)
                        .messages.size() == 1
                && SessionSync.mergeSession(parcial, completa)
                        .messages.get(0).text.contains("completa"));
        // tombstone nao ressuscita com copia velha
        SessionSync.Session viva = syncSess("d", "Apagar", 5000,
                new String[][]{{"m1","user","oi","1000"}});
        SessionSync.Session morta = syncSess("d", "Apagar", 9000,
                new String[][]{{"m1","user","oi","1000"}});
        morta.deletedAt = 9000;
        check("tombstone vence copia velha",
                SessionSync.isDeleted(
                        SessionSync.mergeSession(viva, morta)));
        // mensagem nova depois da exclusao ressuscita
        SessionSync.Session nova = syncSess("d", "Apagar", 12000,
                new String[][]{{"m1","user","oi","1000"},
                        {"m2","user","voltei","11000"}});
        check("mensagem apos exclusao ressuscita",
                !SessionSync.isDeleted(
                        SessionSync.mergeSession(morta, nova)));
        // migracao sem id/ts: deterministico nos dois lados
        SessionSync.Session semId1 = syncSess("old", "Velha", 5000,
                new String[][]{{"","user","mesma","0"},
                        {"","ai","resposta","0"},
                        {"","user","mesma","0"}});
        SessionSync.Session semId2 = syncSess("old", "Velha", 5000,
                new String[][]{{"","user","mesma","0"},
                        {"","ai","resposta","0"},
                        {"","user","mesma","0"}});
        SessionSync.Session mig = SessionSync.mergeSession(
                semId1, semId2);
        check("migracao sem id nao duplica (id por conteudo)",
                mig.messages.size() == 3
                && !mig.messages.get(0).id.equals(
                        mig.messages.get(2).id)
                && mig.messages.get(0).ts > 0);
        check("papeis canonicos assistant/sistema",
                SessionSync.canonRole("assistant").equals("ai")
                && SessionSync.canonRole("sistema").equals("system")
                && SessionSync.appRole("ai").equals("assistant")
                && SessionSync.appRole("system").equals("sistema"));
        check("placeholder vazio de streaming nao sincroniza",
                SessionSync.mergeSession(
                        syncSess("p", "P", 5000, new String[][]{
                                {"m1","user","oi","1000"},
                                {"m2","ai","","2000"}}),
                        syncSess("p", "P", 5000, new String[][]{
                                {"m1","user","oi","1000"}}))
                        .messages.size() == 1);
        check("corrida: hash mudou pede remescla",
                SessionSync.changedSince("aaa", "bbb")
                && !SessionSync.changedSince("aaa", "aaa")
                && SessionSync.changedSince("", "bbb")
                && !SessionSync.changedSince(null, ""));
        check("pasta interna fora de ZIP/compartilhar",
                SessionSync.isInternalPath(".code-mobile/sessoes.json")
                && SessionSync.isInternalPath(
                        "/sdcard/Documents/CodeMobileMK/.code-mobile/x")
                && !SessionSync.isInternalPath("projeto/main.py")
                && !SessionSync.isInternalPath(null));
        check("sessoes distintas coexistem, ordem por updatedAt",
                SessionSync.mergeLists(
                        java.util.Collections.singletonList(
                                syncSess("a", "A", 1000,
                                        new String[][]{})),
                        java.util.Collections.singletonList(
                                syncSess("b", "B", 2000,
                                        new String[][]{})))
                        .get(0).id.equals("b"));
    }

    // ------------------------------------------------------ ShizukuTools
    private static void shizukuTools() {
        section("ShizukuTools (1.3.7)");
        check("estado nao instalado",
                ShizukuTools.state(false, false, false)
                        == ShizukuTools.State.NOT_INSTALLED);
        check("estado parado",
                ShizukuTools.state(true, false, false)
                        == ShizukuTools.State.INSTALLED_STOPPED);
        check("estado sem permissao",
                ShizukuTools.state(true, true, false)
                        == ShizukuTools.State.RUNNING_NO_PERMISSION);
        check("estado conectado",
                ShizukuTools.state(true, true, true)
                        == ShizukuTools.State.CONNECTED);
        check("quote escapa aspas",
                ShizukuTools.quote("a'b").equals("'a'\\''b'"));
        check("pacote valido/invalido",
                ShizukuTools.validPackage("com.mk.meuapp")
                && !ShizukuTools.validPackage("sem-ponto")
                && !ShizukuTools.validPackage("com.mk;rm -rf /"));
        check("comando instalar",
                ShizukuTools.installCmd("/sdcard/a b.apk")
                        .equals("pm install -r -t '/sdcard/a b.apk'"));
        check("comando abrir/fechar/limpar",
                ShizukuTools.launchCmd("com.mk.x").contains("monkey -p com.mk.x")
                && ShizukuTools.forceStopCmd("com.mk.x")
                        .equals("am force-stop com.mk.x")
                && ShizukuTools.clearCmd("com.mk.x")
                        .equals("pm clear com.mk.x"));
        check("toque com coordenada limitada",
                ShizukuTools.tapCmd(-5, 99999).equals("input tap 0 10000"));
        check("digitar troca espaco",
                ShizukuTools.typeCmd("ola mundo")
                        .equals("input text 'ola%smundo'"));
        check("tecla voltar/home/invalida",
                "input keyevent 4".equals(ShizukuTools.keyCmd("voltar"))
                && "input keyevent 3".equals(ShizukuTools.keyCmd("home"))
                && ShizukuTools.keyCmd("power") == null);
        check("logcat com pid do alvo",
                ShizukuTools.logcatCmd("com.mk.x", 100)
                        .contains("pidof com.mk.x"));
        check("foreground do dumpsys",
                "com.mk.meuapp".equals(ShizukuTools.parseForeground(
                        "mCurrentFocus=Window{abc u0 com.mk.meuapp/.Main}"))
                && ShizukuTools.parseForeground("nada") == null);
        check("proibidos nunca agem",
                ShizukuTools.forbiddenPackage("com.whatsapp")
                && ShizukuTools.forbiddenPackage("com.android.settings")
                && ShizukuTools.forbiddenPackage("com.mk.codemobile")
                && !ShizukuTools.forbiddenPackage("com.mk.meuapp"));
        check("so age com alvo na frente",
                ShizukuTools.canActOn("com.mk.meuapp", "com.mk.meuapp")
                && !ShizukuTools.canActOn("com.whatsapp", "com.mk.meuapp")
                && !ShizukuTools.canActOn(null, "com.mk.meuapp"));
        check("resumo da arvore uiautomator",
                ShizukuTools.summarizeUiDump(
                        "<node text=\"Salvar\" clickable=\"true\"/>"
                        + "<node text=\"\" clickable=\"false\"/>", 10)
                        .contains("Salvar"));
    }

    // ------------------------------------------------------ CopilotTools
    private static void copilotTools() {
        section("CopilotTools (1.3.8)");
        check("estado sem client id",
                CopilotTools.state("", false, false)
                        == CopilotTools.State.NO_CLIENT_ID
                && CopilotTools.stateLabel(
                        CopilotTools.State.NO_CLIENT_ID, "")
                        .equals("sem Client ID"));
        check("estado pronto/aguardando/conectado",
                CopilotTools.state("Iv1.abc12345", false, false)
                        == CopilotTools.State.READY
                && CopilotTools.state("Iv1.abc12345", false, true)
                        == CopilotTools.State.WAITING
                && CopilotTools.stateLabel(
                        CopilotTools.State.CONNECTED, "mk")
                        .equals("conectado como mk"));
        check("client id valido/invalido",
                CopilotTools.validClientId("Ov23liAbC123")
                && !CopilotTools.validClientId("curto")
                && !CopilotTools.validClientId("com espaco aqui")
                && !CopilotTools.validClientId(null));
        check("device code body sem scope",
                CopilotTools.deviceCodeBody("Iv1.abc12345")
                        .equals("client_id=Iv1.abc12345"));
        check("token body grant device_code",
                CopilotTools.tokenBody("Iv1.abc12345", "dev code")
                        .contains("device_code=dev+code")
                        && CopilotTools.tokenBody("Iv1.abc12345", "x")
                                .contains("grant_type=urn%3Aietf%3A"
                                        + "params%3Aoauth%3Agrant-type%3A"
                                        + "device_code"));
        CopilotTools.DeviceCode d = CopilotTools.parseDeviceCode(
                "{\"device_code\":\"dc1\",\"user_code\":\"ABCD-EFGH\","
                        + "\"verification_uri\":"
                        + "\"https://github.com/login/device\","
                        + "\"expires_in\":900,\"interval\":5}");
        check("parse device code",
                d != null && d.userCode.equals("ABCD-EFGH")
                && d.intervalSec == 5 && d.expiresInSec == 900);
        check("device code incompleto recusado",
                CopilotTools.parseDeviceCode("{\"error\":\"x\"}") == null);
        check("poll pendente",
                CopilotTools.parsePoll(
                        "{\"error\":\"authorization_pending\"}", 5).kind
                        == CopilotTools.PollKind.PENDING);
        CopilotTools.Poll slow = CopilotTools.parsePoll(
                "{\"error\":\"slow_down\",\"interval\":10}", 5);
        check("poll slow_down respeita intervalo novo",
                slow.kind == CopilotTools.PollKind.SLOW_DOWN
                && slow.intervalSec == 10);
        check("poll slow_down sem intervalo soma 5",
                CopilotTools.parsePoll(
                        "{\"error\":\"slow_down\"}", 5).intervalSec == 10);
        check("poll expirado/recusado",
                CopilotTools.parsePoll(
                        "{\"error\":\"expired_token\"}", 5).kind
                        == CopilotTools.PollKind.EXPIRED
                && CopilotTools.parsePoll(
                        "{\"error\":\"access_denied\"}", 5).kind
                        == CopilotTools.PollKind.DENIED);
        check("poll device flow desligado explica",
                CopilotTools.parsePoll(
                        "{\"error\":\"device_flow_disabled\"}", 5)
                        .message.contains("Enable Device Flow"));
        check("poll token",
                CopilotTools.parsePoll(
                        "{\"access_token\":\"gho_x\","
                                + "\"token_type\":\"bearer\"}", 5).kind
                        == CopilotTools.PollKind.TOKEN);
        String modelsJson = "{\"data\":["
                + "{\"id\":\"gpt-5-mini\",\"name\":\"GPT-5 mini\","
                + "\"model_picker_enabled\":true,"
                + "\"capabilities\":{\"type\":\"chat\","
                + "\"limits\":{\"max_prompt_tokens\":128000},"
                + "\"supports\":{\"vision\":true,\"tool_calls\":true}}},"
                + "{\"id\":\"claude-opus-x\",\"name\":\"Claude Opus X\","
                + "\"model_picker_enabled\":true,"
                + "\"billing\":{\"is_premium\":true,\"multiplier\":3},"
                + "\"capabilities\":{\"type\":\"chat\","
                + "\"limits\":{\"max_prompt_tokens\":200000},"
                + "\"supports\":{\"vision\":true,\"tool_calls\":true}}},"
                + "{\"id\":\"modelo-conta\",\"name\":\"Modelo Conta\","
                + "\"model_picker_enabled\":true,"
                + "\"billing\":{\"is_premium\":false,\"multiplier\":0},"
                + "\"capabilities\":{\"type\":\"chat\"}},"
                + "{\"id\":\"embed-x\",\"model_picker_enabled\":true,"
                + "\"capabilities\":{\"type\":\"embeddings\"}},"
                + "{\"id\":\"oculto\",\"model_picker_enabled\":false,"
                + "\"capabilities\":{\"type\":\"chat\"}}]}";
        java.util.List<CopilotTools.Model> models =
                CopilotTools.parseModels(modelsJson);
        check("modelos: so chat selecionavel",
                models.size() == 3
                && models.get(0).id.equals("gpt-5-mini")
                && models.get(0).context == 128000
                && models.get(0).vision && models.get(0).tools);
        check("modelos: gratis confirmado x premium",
                models.get(0).free
                && !models.stream().filter(m -> m.id.equals("claude-opus-x"))
                        .findFirst().get().free
                && models.stream().filter(m -> m.id.equals("modelo-conta"))
                        .findFirst().get().free);
        check("regra gratis desconhecido nao confirma",
                !CopilotTools.isFreeModel("desconhecido", false, -1)
                && CopilotTools.isFreeModel("gpt-4o", false, -1)
                && !CopilotTools.isFreeModel("gpt-4o", true, 0));
        check("erro 401 pede entrar de novo",
                CopilotTools.friendlyHttpError(401, "{}", "", "")
                        .contains("Entre de novo"));
        check("erro 403 sem contorno",
                CopilotTools.friendlyHttpError(403, "{}", "", "")
                        .contains("sem contorno"));
        check("erro 429 com retry-after",
                CopilotTools.friendlyHttpError(429, "{}", "90", "")
                        .contains("90 segundos"));
        check("erro 429 com reset",
                CopilotTools.friendlyHttpError(429, "{}", "",
                        "1893456000").contains("limite volta"));
        check("detalhe nao vaza token",
                !CopilotTools.friendlyHttpError(403,
                        "{\"error\":{\"message\":\"bad gho_abc123\"}}",
                        "", "").contains("gho_abc123"));
        check("guia sem client secret",
                CopilotTools.guideText().contains("Enable Device Flow")
                && CopilotTools.guideText().contains("Client Secret"));
    }
    private static void apkInspectorAndReplace() throws Exception {
        section("ApkInspector + replace_in_files (1.3.9)");
        File dir = Files.createTempDirectory("cmk139").toFile();
        File apk = new File(dir, "teste.apk");
        byte[] dex = new byte[256];
        dex[0]='d'; dex[1]='e'; dex[2]='x'; dex[3]='\n';
        put32(dex, 56, 120); put32(dex, 64, 30);
        put32(dex, 88, 45); put32(dex, 96, 12);
        byte[] marker = "android.permission.READ_SMS".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(marker, 0, dex, 150, marker.length);
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(apk.toPath()))) {
            z.putNextEntry(new ZipEntry("AndroidManifest.xml")); z.write(new byte[]{1,2}); z.closeEntry();
            z.putNextEntry(new ZipEntry("classes.dex")); z.write(dex); z.closeEntry();
            z.putNextEntry(new ZipEntry("lib/arm64-v8a/libx.so")); z.write(new byte[10]); z.closeEntry();
            z.putNextEntry(new ZipEntry("assets/a.txt")); z.write("oi".getBytes(StandardCharsets.UTF_8)); z.closeEntry();
            z.putNextEntry(new ZipEntry("META-INF/CERT.RSA")); z.write(new byte[4]); z.closeEntry();
        }
        String report = ApkInspector.inspect(apk);
        check("apk: dex classes/metodos", report.contains("12 classes")
                && report.contains("45 metodos"));
        check("apk: abi/assinatura/assets", report.contains("arm64-v8a")
                && report.contains("assinatura META-INF: presente")
                && report.contains("assets/: 1"));
        check("apk: sinal SMS sem executar", report.contains("ler SMS")
                && report.contains("nada foi executado"));
        check("apk invalido honesto", ApkInspector.inspect(new File(dir,"nada.apk"))
                .contains("nao encontrado"));
        File a = new File(dir, "a.java");
        File b = new File(dir, "b.txt");
        Files.write(a.toPath(), "foo foo".getBytes(StandardCharsets.UTF_8));
        Files.write(b.toPath(), "foo".getBytes(StandardCharsets.UTF_8));
        FileTools.ReplacePlan plan = FileTools.planReplace(dir, "foo", "bar", "", "*.java");
        check("replace: plano glob/contagem", plan.total == 2
                && plan.counts.size() == 1
                && new String(Files.readAllBytes(a.toPath()), StandardCharsets.UTF_8).equals("foo foo"));
        String applied = FileTools.applyReplace(dir, plan);
        check("replace: aplica atomico", applied.contains("OK")
                && new String(Files.readAllBytes(a.toPath()), StandardCharsets.UTF_8).equals("bar bar")
                && new String(Files.readAllBytes(b.toPath()), StandardCharsets.UTF_8).equals("foo"));
        check("replace: fora workspace recusado",
                FileTools.planReplace(dir, "x", "y", "../fora", "").error.contains("fora"));
        check("replace: vazio recusado",
                FileTools.planReplace(dir, "", "y", "", "").error.contains("faltou"));
    }

    // ------------------------------------------------------ BackupTools
    private static void writeFile(File f, String text) throws Exception {
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String readFile(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()),
                StandardCharsets.UTF_8);
    }

    private static java.util.Set<String> zipNames(File zip) throws Exception {
        java.util.Set<String> names = new java.util.HashSet<>();
        try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(zip)) {
            java.util.Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) names.add(en.nextElement().getName());
        }
        return names;
    }

    private static String zipText(File zip, String name) throws Exception {
        try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(zip)) {
            ZipEntry e = zf.getEntry(name);
            if (e == null) return null;
            java.io.ByteArrayOutputStream out =
                    new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = zf.getInputStream(e)) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void backupTools() throws Exception {
        section("BackupTools (1.4.0)");

        // Filtro de segredos pelo caminho.
        check("backup: .env e variantes fora",
                BackupTools.isSecretPath(".env")
                && BackupTools.isSecretPath("proj/.env.local")
                && !BackupTools.isSecretPath(".env.example"));
        check("backup: keystore/chave privada fora, publica ok",
                BackupTools.isSecretPath("keystore.jks")
                && BackupTools.isSecretPath("app/debug.keystore")
                && BackupTools.isSecretPath("id_rsa")
                && !BackupTools.isSecretPath("id_rsa.pub"));
        check("backup: palavra de segredo no nome",
                BackupTools.isSecretPath("minhas-senhas.txt")
                && BackupTools.isSecretPath("api_key.txt")
                && BackupTools.isSecretPath("google-services.json")
                && BackupTools.isSecretPath("local.properties")
                && !BackupTools.isSecretPath("tokenizer.py")
                && !BackupTools.isSecretPath("secretaria.md")
                && !BackupTools.isSecretPath("proj/main.py"));

        // Validacao de caminho de entrada (zip-slip).
        check("backup: caminho que escapa recusado",
                BackupTools.validateEntryPath("../evil.txt") == null
                && BackupTools.validateEntryPath("/abs.txt") == null
                && BackupTools.validateEntryPath("C:/evil.txt") == null
                && BackupTools.validateEntryPath("a//b.txt") == null
                && BackupTools.validateEntryPath("a/./b.txt") == null);
        check("backup: caminho normal normalizado",
                "a/b.txt".equals(BackupTools.validateEntryPath("a\\b.txt"))
                && "proj/".equals(BackupTools.validateEntryPath("proj/")));

        // Manifesto.
        BackupTools.Manifest m0 = new BackupTools.Manifest();
        m0.appVersion = "1.4.0";
        m0.createdAt = 1798000000000L;
        m0.projects = 2;
        m0.projectFiles = 10;
        m0.conversations = 3;
        m0.skills = 4;
        m0.settings = 5;
        BackupTools.Manifest m1 = BackupTools.parseManifest(
                BackupTools.buildManifestJson(m0));
        check("backup: manifesto ida e volta", m1.ok()
                && m1.formatVersion == 1 && m1.projects == 2
                && m1.conversations == 3 && "1.4.0".equals(m1.appVersion));
        check("backup: manifesto de outro formato recusado",
                !BackupTools.parseManifest(
                        "{\"format\":\"outro\",\"formatVersion\":1,"
                        + "\"createdAt\":1}").ok());
        check("backup: formato mais novo recusado com aviso",
                BackupTools.parseManifest(
                        "{\"format\":\"code-mobile-mk-backup\","
                        + "\"formatVersion\":99,\"createdAt\":1}")
                        .error.contains("mais nova"));
        check("backup: manifesto sem data recusado",
                !BackupTools.parseManifest(
                        "{\"format\":\"code-mobile-mk-backup\","
                        + "\"formatVersion\":1}").ok());

        // Preferencias: lista permitida, segredo e permissao fora.
        Map<String, Object> raw = new HashMap<>();
        raw.put("provider", "Gemini");
        raw.put("model_gemini", "gemini-x");
        raw.put("apiKeyEnc_gemini", "SEGREDO1");
        raw.put("apiKeyEnc_copilot", "SEGREDO2");
        raw.put("autoApprove", true);
        raw.put("permitAll", true);
        raw.put("autonomy", "autonomo");
        raw.put("chatSessions", "[]");
        raw.put("fontSize", 99f);
        raw.put("activeSkills", Arrays.asList("biblioteca:a"));
        Map<String, Object> filtered = BackupTools.filterSettings(raw);
        check("backup: config sem chave/token/permissao",
                filtered.containsKey("provider")
                && !filtered.containsKey("apiKeyEnc_gemini")
                && !filtered.containsKey("apiKeyEnc_copilot")
                && !filtered.containsKey("autoApprove")
                && !filtered.containsKey("permitAll")
                && !filtered.containsKey("autonomy")
                && !filtered.containsKey("chatSessions"));
        check("backup: config valida valores",
                ((Number) filtered.get("fontSize")).doubleValue() == 24
                && BackupTools.filterSettings(singletonMap(
                        "provider", "Inventado")).isEmpty()
                && BackupTools.filterSettings(singletonMap(
                        "baseUrl", "javascript:alert(1)")).isEmpty());
        String cfgJson = BackupTools.settingsToJson(raw);
        Map<String, Object> cfgBack = BackupTools.parseSettings(cfgJson);
        check("backup: config json ida e volta sem segredo",
                !cfgJson.contains("SEGREDO")
                && "Gemini".equals(cfgBack.get("provider"))
                && cfgBack.get("activeSkills") instanceof List);

        // Exportacao completa num workspace de mentira.
        File base = Files.createTempDirectory("cmk-backup").toFile();
        File ws = new File(base, "ws");
        writeFile(new File(ws, "README.md"), "# oi\n");
        writeFile(new File(ws, "proj/main.py"), "print(1)\n");
        writeFile(new File(ws, "proj/.env"), "CHAVE=segredo\n");
        writeFile(new File(ws, "proj/keystore.jks"), "binario");
        writeFile(new File(ws, "proj/node_modules/x.js"), "dep");
        writeFile(new File(ws, ".code-mobile/interno.txt"), "interno");
        writeFile(new File(ws, ".code-mobile/skills/minha/SKILL.md"),
                "---\nname: Minha\n---\nfaz assim\n");
        writeFile(new File(ws, "outro/.code-mobile/skills/dele/SKILL.md"),
                "skill do projeto\n");
        File imported = new File(base, "importadas");
        writeFile(new File(imported, "imp.md"), "skill importada\n");
        File outside = new File(base, "fora.txt");
        writeFile(outside, "fora do workspace\n");
        boolean symlinkOk = true;
        try {
            Files.createSymbolicLink(new File(ws, "atalho.txt").toPath(),
                    outside.toPath());
        } catch (Exception e) {
            symlinkOk = false;
        }

        BackupTools.WorkspaceScan scan =
                BackupTools.scanWorkspace(ws, imported);
        check("backup: varredura conta e pula certo",
                scan.projects == 2 && scan.files == 2
                && scan.skillsImported == 1 && scan.skillsWorkspace == 2
                && scan.skippedSecret == 2 && scan.skippedNoise == 1
                && scan.skippedInternal >= 1);

        BackupTools.ExportInput in = new BackupTools.ExportInput();
        in.workspace = ws;
        in.importedSkillsDir = imported;
        in.sessionsLocal = "[{\"id\":\"app-1\"}]"
                .getBytes(StandardCharsets.UTF_8);
        in.sessionsShared = "{\"version\":1,\"sessions\":[]}"
                .getBytes(StandardCharsets.UTF_8);
        in.settings = raw;
        in.appVersion = "1.4.0";
        in.createdAt = 1798000000000L;
        in.conversations = 1;
        File zip = new File(base, BackupTools.backupFileName(in.createdAt));
        BackupTools.ExportResult er;
        try (java.io.OutputStream out = Files.newOutputStream(zip.toPath())) {
            er = BackupTools.exportZip(out, in, new BackupTools.Limits());
        }
        java.util.Set<String> names = zipNames(zip);
        check("backup: zip tem secoes certas",
                names.contains(BackupTools.MANIFEST)
                && names.contains(BackupTools.CONFIG)
                && names.contains(BackupTools.SESSIONS_LOCAL)
                && names.contains(BackupTools.SESSIONS_SHARED)
                && names.contains("workspace/README.md")
                && names.contains("workspace/proj/main.py")
                && names.contains("skills/importadas/imp.md")
                && names.contains(
                        "skills/workspace-code-mobile/minha/SKILL.md")
                && names.contains("skills/projeto-code-mobile/outro/"
                        + "__skills__/dele/SKILL.md"));
        check("backup: zip sem segredo/interno/dependencia",
                !names.contains("workspace/proj/.env")
                && !names.contains("workspace/proj/keystore.jks")
                && !names.contains("workspace/proj/node_modules/x.js")
                && !names.contains("workspace/.code-mobile/interno.txt")
                && (!symlinkOk || !names.contains("workspace/atalho.txt"))
                && !zipText(zip, BackupTools.CONFIG).contains("SEGREDO"));
        check("backup: resultado da exportacao",
                er.projects == 2 && er.files == 2 && er.skills == 3
                && er.conversations == 1 && er.bytes > 0);
        check("backup: nome com data e tamanho legivel",
                zip.getName().startsWith("code-mobile-mk-backup-")
                && zip.getName().endsWith(".zip")
                && BackupTools.formatBytes(1536).contains("KB"));

        // Restauracao em workspace vazio.
        File ws2 = new File(base, "ws2");
        File imported2 = new File(base, "importadas2");
        ws2.mkdirs();
        imported2.mkdirs();
        BackupTools.Plan plan = BackupTools.scanBackup(zip, ws2, imported2,
                new BackupTools.Limits(), in.createdAt);
        check("backup: plano em workspace vazio", plan.ok()
                && plan.newFiles == 2 && plan.conflictFiles == 0
                && plan.skills == 3 && plan.rejected == 0
                && plan.sessionsLocal != null
                && "Gemini".equals(plan.settings.get("provider")));
        BackupTools.RestoreResult rr = BackupTools.executeRestore(zip,
                plan, ws2, imported2, new BackupTools.Limits());
        check("backup: restaura projetos e skills",
                rr.restored == 2 && rr.skillsRestored == 3
                && readFile(new File(ws2, "proj/main.py"))
                        .contains("print(1)")
                && new File(ws2, ".code-mobile/skills/minha/SKILL.md")
                        .isFile()
                && new File(ws2, "outro/.code-mobile/skills/dele/SKILL.md")
                        .isFile()
                && new File(imported2, "imp.md").isFile());

        // Restaurar de novo: tudo igual, nada sobrescrito.
        BackupTools.Plan planSame = BackupTools.scanBackup(zip, ws2,
                imported2, new BackupTools.Limits(), in.createdAt);
        check("backup: segunda restauracao e tudo igual",
                planSame.ok() && planSame.identicalFiles == 2
                && planSame.conflictFiles == 0
                && planSame.skillsIdentical == 3);

        // Conflito: arquivo editado nao e sobrescrito, copia vai
        // para a pasta restaurado-<data>.
        writeFile(new File(ws2, "proj/main.py"), "print(2) editado\n");
        writeFile(new File(imported2, "imp.md"), "skill editada\n");
        BackupTools.Plan planConflict = BackupTools.scanBackup(zip, ws2,
                imported2, new BackupTools.Limits(), in.createdAt);
        BackupTools.RestoreResult rc = BackupTools.executeRestore(zip,
                planConflict, ws2, imported2, new BackupTools.Limits());
        check("backup: conflito nao sobrescreve",
                planConflict.conflictFiles == 1
                && rc.conflictsToFolder == 1
                && readFile(new File(ws2, "proj/main.py"))
                        .contains("editado")
                && readFile(new File(ws2, rc.restoreFolder
                        + "/proj/main.py")).contains("print(1)"));
        check("backup: skill em conflito renomeada",
                rc.skillsRenamed == 1
                && readFile(new File(imported2, "imp.md"))
                        .contains("editada")
                && readFile(new File(imported2, "imp-restaurada.md"))
                        .contains("importada"));

        // ZIP montado a mao: slip, segredo, interno e secao estranha
        // sao recusados; o arquivo bom entra.
        File evil = new File(base, "evil.zip");
        try (ZipOutputStream z = new ZipOutputStream(
                Files.newOutputStream(evil.toPath()))) {
            BackupTools.Manifest em = new BackupTools.Manifest();
            em.appVersion = "1.4.0";
            em.createdAt = in.createdAt;
            z.putNextEntry(new ZipEntry(BackupTools.MANIFEST));
            z.write(BackupTools.buildManifestJson(em)
                    .getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            String[][] evilEntries = {
                    {"workspace/../evil.txt", "evil"},
                    {"workspace/proj/.env", "CHAVE=x"},
                    {"workspace/.code-mobile/interno.txt", "interno"},
                    {"workspace/.git/hooks/pre-commit", "hook"},
                    {"outro/arquivo.txt", "estranho"},
                    {"workspace/ok.txt", "ok"},
            };
            for (String[] e : evilEntries) {
                z.putNextEntry(new ZipEntry(e[0]));
                z.write(e[1].getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        File ws3 = new File(base, "ws3");
        ws3.mkdirs();
        BackupTools.Plan planEvil = BackupTools.scanBackup(evil, ws3,
                imported2, new BackupTools.Limits(), in.createdAt);
        BackupTools.executeRestore(evil, planEvil, ws3, imported2,
                new BackupTools.Limits());
        check("backup: zip malicioso recusado por item",
                planEvil.ok() && planEvil.rejected >= 5
                && new File(ws3, "ok.txt").isFile()
                && !new File(base, "evil.txt").exists()
                && !new File(ws3, "proj/.env").exists()
                && !new File(ws3, ".code-mobile/interno.txt").exists()
                && !new File(ws3, ".git/hooks/pre-commit").exists());

        // Sem manifesto nao restaura nada.
        File noManifest = new File(base, "sem-manifesto.zip");
        try (ZipOutputStream z = new ZipOutputStream(
                Files.newOutputStream(noManifest.toPath()))) {
            z.putNextEntry(new ZipEntry("workspace/x.txt"));
            z.write("x".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        check("backup: sem manifesto recusado",
                !BackupTools.scanBackup(noManifest, ws3, imported2,
                        new BackupTools.Limits(), in.createdAt).ok());

        // Limites contra zip-bomb (entradas e total).
        check("backup: limite de entradas",
                !BackupTools.scanBackup(zip, ws3, imported2,
                        new BackupTools.Limits(2, Long.MAX_VALUE,
                                Long.MAX_VALUE), in.createdAt).ok());
        check("backup: limite de tamanho total",
                !BackupTools.scanBackup(zip, ws3, imported2,
                        new BackupTools.Limits(1000, 10,
                                Long.MAX_VALUE), in.createdAt).ok());
        boolean exportThrew = false;
        try {
            BackupTools.exportZip(new ByteArrayOutputStream(), in,
                    new BackupTools.Limits(1000, 10, Long.MAX_VALUE));
        } catch (Exception e) {
            exportThrew = true;
        }
        check("backup: exportacao respeita limite", exportThrew);

        // Pai symlink: conflito, nunca escreve fora do workspace.
        if (symlinkOk) {
            File ws4 = new File(base, "ws4");
            ws4.mkdirs();
            File outsideDir = new File(base, "fora-dir");
            outsideDir.mkdirs();
            Files.createSymbolicLink(new File(ws4, "proj").toPath(),
                    outsideDir.toPath());
            BackupTools.Plan planLink = BackupTools.scanBackup(zip, ws4,
                    imported2, new BackupTools.Limits(), in.createdAt);
            BackupTools.executeRestore(zip, planLink, ws4, imported2,
                    new BackupTools.Limits());
            check("backup: symlink nao escapa do workspace",
                    planLink.conflictFiles >= 1
                    && !new File(outsideDir, "main.py").exists());
        }

        // Tombstone do backup nao apaga conversa viva atual.
        SessionSync.Session alive = new SessionSync.Session();
        alive.id = "app-1";
        alive.deletedAt = 5000;
        alive.updatedAt = 5000;
        SessionSync.Session gone = new SessionSync.Session();
        gone.id = "app-2";
        gone.deletedAt = 5000;
        gone.updatedAt = 5000;
        List<SessionSync.Session> prepared =
                BackupTools.prepareBackupSessions(
                        Arrays.asList(alive, gone),
                        new java.util.HashSet<>(Arrays.asList("app-1")));
        check("backup: tombstone nao apaga conversa atual",
                prepared.get(0).deletedAt == 0
                && prepared.get(1).deletedAt == 5000
                && alive.deletedAt == 5000);
    }


    // ------------------------------------------------------ GitTools 1.4.1

    private static void gitTools() {
        section("GitTools");
        String combined = "código de saída 0\n"
                + GitTools.MARK_ROOT + "\n/home/mk/MeuApp\n"
                + GitTools.MARK_STATUS + "\n"
                + "## main...origin/main [ahead 2, behind 1]\n"
                + " M src/Main.java\n"
                + "?? novo.txt\n"
                + " D velho.txt\n"
                + "R  antigo.txt -> renomeado.txt\n"
                + GitTools.MARK_NUMSTAT + "\n"
                + "10\t3\tsrc/Main.java\n"
                + "-\t-\tbinario.png\n"
                + GitTools.MARK_NUMSTAT_STAGED + "\n"
                + "1\t0\trenomeado.txt\n"
                + GitTools.MARK_REMOTE + "\n"
                + "https://github.com/mk/MeuApp.git\n"
                + GitTools.MARK_LOG + "\n"
                + "abc1234\u001fTela inicial\u001f2 horas atrás\n";
        GitTools.Status st = GitTools.parseCombined(combined);
        check("git: repo e branch", st.isRepo && st.hasGit
                && "main".equals(st.branch)
                && "origin/main".equals(st.upstream));
        check("git: ahead/behind", st.ahead == 2 && st.behind == 1);
        check("git: mudancas", st.changes.size() == 4
                && st.changes.get(1).untracked()
                && st.changes.get(2).deletedFile());
        check("git: numstat soma", st.changes.get(0).added == 10
                && st.changes.get(0).deleted == 3
                && "+10 -3".equals(st.changes.get(0).stats()));
        check("git: renomeado", "renomeado.txt".equals(
                        st.changes.get(3).path)
                && "antigo.txt".equals(st.changes.get(3).origPath));
        check("git: log", st.log.size() == 1
                && "Tela inicial".equals(st.log.get(0)[1]));
        check("git: resumo", GitTools.summary(st, "MeuApp")
                .contains("Branch: main"));
        check("git: sem git", !GitTools.parseCombined(
                GitTools.MARK_NO_GIT).hasGit);
        check("git: sem repo", !GitTools.parseCombined(
                GitTools.MARK_NOT_REPO).isRepo);
        check("git: caminho seguro",
                GitTools.isSafeRelativePath("src/Main.java")
                && !GitTools.isSafeRelativePath("../fora.txt")
                && !GitTools.isSafeRelativePath("/etc/passwd"));
        check("git: commit escapa aspas",
                GitTools.commitCommand("/tmp/a b", "oi 'mundo'")
                        .contains("'oi '\\''mundo'\\'''"));
        check("git: auth ajuda",
                GitTools.authHelp("fatal: Authentication failed")
                        .contains("gh auth login")
                && GitTools.authHelp("tudo certo") == null);
        check("git: exit prefix", GitTools.exitCodeOf(
                        "código de saída 128\nx") == 128
                && "x".equals(GitTools.stripExitPrefix(
                        "código de saída 128\nx")));
    }

    // -------------------------------------------------- PreviewTools 1.4.1

    private static void previewTools() {
        section("PreviewTools");
        String js = PreviewTools.consoleInjectionJs();
        check("console: captura tipos", js.contains("AndroidConsole")
                && js.contains("unhandledrejection")
                && js.contains("'error'"));
        String injected = PreviewTools.injectConsole(
                "<html><head><title>x</title></head><body></body></html>");
        check("console: injeta no head",
                injected.indexOf("__cmkConsole")
                        < injected.indexOf("<title>"));
        check("console: formato", PreviewTools.formatConsoleEntry(
                        "error", "quebrou", "13:00:00")
                .equals("13:00:00 [ERRO] quebrou"));
        check("mermaid: arquivo", PreviewTools.isMermaidFile("a.mmd")
                && PreviewTools.isMermaidFile("a.MERMAID")
                && !PreviewTools.isMermaidFile("a.md"));
        check("mermaid: bloco do chat",
                PreviewTools.extractMermaidBlocks(
                        "oi\n```mermaid\nflowchart TD\nA --> B\n```\n")
                        .size() == 1);
        String flow = PreviewTools.renderMermaidHtml(
                "flowchart TD\nA[Início] --> B{Funcionou?}\n"
                        + "B -->|sim| C[Fim]\nB -.-> D[Corrigir]");
        check("mermaid: flowchart desenha", flow.contains("<svg")
                && flow.contains("Início") && flow.contains("sim")
                && flow.contains("<polygon"));
        String seq = PreviewTools.renderMermaidHtml(
                "sequenceDiagram\nparticipant MK\nparticipant App\n"
                        + "MK->>App: abre\nApp-->>MK: pronto");
        check("mermaid: sequencia desenha", seq.contains("<svg")
                && seq.contains("abre") && seq.contains("pronto"));
        String bad = PreviewTools.renderMermaidHtml("pie title X");
        check("mermaid: tipo nao suportado avisa",
                bad.contains("não suportado"));
        String empty = PreviewTools.renderMermaidHtml("  ");
        check("mermaid: vazio avisa", empty.contains("vazio"));
        String xss = PreviewTools.renderMermaidHtml(
                "flowchart TD\nA[<script>alert(1)</script>] --> B");
        check("mermaid: escapa html", !xss.contains("<script>alert"));
    }

    // --------------------------------------------------- WidgetTools 1.4.1

    private static void widgetTools() {
        section("WidgetTools");
        check("widget: acoes validas",
                WidgetTools.isValidAction(WidgetTools.ACTION_NEW_CHAT)
                && WidgetTools.isValidAction(
                        WidgetTools.ACTION_LAST_PROJECT)
                && !WidgetTools.isValidAction("apagar_tudo")
                && !WidgetTools.isValidAction(null));
        check("widget: invalido abre app",
                WidgetTools.ACTION_OPEN_APP.equals(
                        WidgetTools.normalize("qualquer-coisa")));
        check("widget: rotulos",
                "Nova conversa".equals(
                        WidgetTools.label(WidgetTools.ACTION_NEW_CHAT))
                && "Último projeto".equals(WidgetTools.label(
                        WidgetTools.ACTION_LAST_PROJECT)));
    }

    // ----------------------------------------------------- MkIaTools 1.4.1

    private static void mkIaTools() {
        section("MkIaTools");
        check("mkia: porta local fixa",
                MkIaTools.PORT == 8087
                && MkIaTools.BASE_URL.startsWith("http://127.0.0.1:"));
        check("mkia: estados",
                "Ligada".equals(MkIaTools.stateLabel(MkIaTools.STATE_ON))
                && "Desligada".equals(
                        MkIaTools.stateLabel(MkIaTools.STATE_OFF))
                && "Erro".equals(
                        MkIaTools.stateLabel(MkIaTools.STATE_ERROR)));
        check("mkia: modelos 7b 3b",
                "mk-ia-7b".equals(MkIaTools.modelId("7B"))
                && "mk-ia-3b".equals(MkIaTools.modelId("3B"))
                && "mk-ia-3b.gguf".equals(
                        MkIaTools.defaultFileName("3B")));
        check("mkia: caminho valido",
                MkIaTools.validatePath(
                        "/storage/emulated/0/Download/mk-ia-7b.gguf")
                        == null);
        check("mkia: caminho invalido avisa",
                MkIaTools.validatePath("") != null
                && MkIaTools.validatePath("/x/modelo.bin") != null
                && MkIaTools.validatePath("Download/mk-ia-7b.gguf")
                        != null);
        String start = MkIaTools.startScript(
                "/storage/emulated/0/Download/mk-ia-7b.gguf");
        check("mkia: script ligar seguro",
                start.contains("nohup") && !start.contains("setsid")
                && start.contains("--host 127.0.0.1")
                && start.contains("--port 8087")
                && start.contains("MK_IA_SEM_SERVIDOR")
                && start.contains("MK_IA_SEM_ARQUIVO"));
        check("mkia: ligar reaproveita servidor e usa 6144/4 threads",
                start.contains("MK_IA_JA_LIGADA")
                && start.contains("-c 6144 -t 4 -tb 6")
                && start.indexOf("MK_IA_JA_LIGADA")
                        < start.indexOf("nohup"));
        // 1.4.11: contexto maior (prompt de ~5636 tokens nao cabia
        // nos 2048 - 400 ate num "oi") e servidor antigo com
        // contexto menor e derrubado/reiniciado via /props n_ctx.
        check("mkia: contexto 8192 no 3b e 6144 no 7b",
                MkIaTools.contextSize("3B") == 8192
                && MkIaTools.contextSize("7B") == 6144
                && MkIaTools.startScript(
                        "/storage/emulated/0/Download/mk-ia-3b.gguf",
                        "3B").contains("-c 8192 -t 4 -tb 6")
                && !start.contains("-c 2048"));
        check("mkia: reaproveita so com contexto suficiente",
                start.contains("/props")
                && start.contains("n_ctx")
                && start.contains("-ge 6144")
                && start.contains("pkill -f '[l]lama.*--port 8087'"));
        check("mkia: confere e instala sozinho se faltar",
                MkIaTools.checkScript().contains("MK_IA_FALTA_INSTALAR")
                && MkIaTools.installScript()
                        .contains("pkg install -y llama-cpp")
                && !MkIaTools.installScript().contains("setsid"));
        check("mkia: ja ligada vira estado ligada",
                MkIaTools.STATE_ON.equals(MkIaTools
                        .parseStartOutput("MK_IA_JA_LIGADA")[0]));
        check("mkia: script desligar mata servidor",
                MkIaTools.stopScript().contains(".mk-ia.pid")
                && MkIaTools.stopScript().contains("pkill"));
        check("mkia: saida ok",
                MkIaTools.STATE_ON.equals(
                        MkIaTools.parseStartOutput("x\nMK_IA_OK")[0]));
        check("mkia: sem servidor ensina instalar",
                MkIaTools.parseStartOutput("MK_IA_SEM_SERVIDOR")[1]
                        .contains("pkg install llama-cpp"));
        check("mkia: sem arquivo nao baixa sozinho",
                MkIaTools.parseStartOutput("MK_IA_SEM_ARQUIVO")[1]
                        .contains("nao baixa sozinho"));
        check("mkia: caminho do seletor",
                "/storage/emulated/0/Download/mk-ia-7b.gguf".equals(
                        MkIaTools.pathFromDocumentId(
                                "primary:Download/mk-ia-7b.gguf"))
                && MkIaTools.pathFromDocumentId("1234") == null);
        check("mkia: copia pra pasta conhecida sem caminho real",
                "/storage/emulated/0/Documents/CodeMobileMK/modelos/mk-ia-3b.gguf"
                        .equals(MkIaTools.copyDestination(
                                "mk-ia-3b.gguf", "3B"))
                && MkIaTools.copyDestination("../../x.gguf", "3B")
                        .endsWith("/modelos/x.gguf")
                && MkIaTools.copyDestination("sem-extensao", "7B")
                        .endsWith("/modelos/mk-ia-7b.gguf"));
        check("mkia: locais comuns do modelo",
                MkIaTools.commonCandidates("mk-ia-3b.gguf", "3B")[0]
                        .equals("/storage/emulated/0/Download/mk-ia-3b.gguf")
                && MkIaTools.commonCandidates("mk-ia-3b.gguf", "3B").length
                        == 4);
        // 1.4.10: regressao do POCO - startScript tem nohup, entao
        // BgCommand classifica como segundo plano; o Ligar precisa
        // forcar primeiro plano (MainActivity) e o erro so pode
        // mostrar o log real depois de MK_IA_ERRO, nunca o aviso
        // interno da ponte.
        check("mkia: start tem nohup (exige primeiro plano forcado)",
                BgCommand.isBackground(start)
                && start.contains("termux-wake-lock")
                && start.contains(": > \"$HOME/.mk-ia.log\"")
                && start.contains("MK_IA_CARREGANDO"));
        String[] err = MkIaTools.parseStartOutput(
                "processo rodando em segundo plano\n"
                + "[Code Mobile MK] O comando deixou processo rodando "
                + "em segundo plano (servidor, via nohup)... "
                + "pkill -f \"[s]ervidor.py 8082\"\n"
                + "MK_IA_CARREGANDO\nMK_IA_ERRO\n"
                + "srv load_model: failed to load model\n"
                + "error: out of memory\n");
        check("mkia: erro mostra so log real do servidor",
                MkIaTools.STATE_ERROR.equals(err[0])
                && err[1].contains("failed to load model")
                && err[1].contains("out of memory")
                && !err[1].contains("servidor.py")
                && !err[1].contains("segundo plano")
                && !err[1].contains("MK_IA_CARREGANDO"));
        check("mkia: erro sem log nao inventa",
                MkIaTools.parseStartOutput("MK_IA_ERRO\n")[1]
                        .contains("(sem registro)"));
        // 1.4.11: prompt enxuto da MK IA.
        java.util.List<String[]> skills = new java.util.ArrayList<>();
        String bigBody = "regra detalhada ".repeat(200);
        skills.add(new String[]{"Compilar APK no Android",
                "compila apk android com aapt2", "apk android compilar",
                bigBody});
        skills.add(new String[]{"UI Android nativa",
                "interface android java", "ui layout", bigBody});
        skills.add(new String[]{"Node no Termux",
                "node termux servidor", "node termux", bigBody});
        skills.add(new String[]{"Python no Termux",
                "python termux script", "python termux", bigBody});
        String oi = MkIaPrompt.slimSkillsBlock(skills, "oi");
        check("mkia prompt: oi nao paga corpo de skill",
                oi.contains("Compilar APK no Android")
                && !oi.contains("regra detalhada")
                && MkIaPrompt.estimateTokens(oi) < 80);
        String apk = MkIaPrompt.slimSkillsBlock(skills,
                "compila o apk android pra mim");
        check("mkia prompt: so skill relevante resumida",
                apk.contains("SKILL: Compilar APK no Android")
                && apk.contains("truncado")
                && MkIaPrompt.estimateTokens(apk) < 450);
        java.util.List<String[]> hist = new java.util.ArrayList<>();
        hist.add(new String[]{"user", "pedido antigo ".repeat(500)});
        hist.add(new String[]{"assistant", "resposta antiga"});
        hist.add(new String[]{"user", "oi quem e voce"});
        java.util.List<String[]> slim =
                MkIaPrompt.slimHistory(hist, 7000);
        check("mkia prompt: historico enxuto mantem o recente",
                slim.size() >= 1
                && "oi quem e voce".equals(
                        slim.get(slim.size() - 1)[1])
                && MkIaPrompt.estimateTokens(
                        slim.toString()) >= 0);
        java.util.List<String[]> huge = new java.util.ArrayList<>();
        huge.add(new String[]{"user", "x".repeat(20000)});
        check("mkia prompt: mensagem gigante cortada no meio",
                MkIaPrompt.slimHistory(huge, 7000).get(0)[1]
                        .length() <= MkIaPrompt.MSG_CHARS + 60);
        String ctxErr = MkIaPrompt.contextError(
                "request (5636 tokens) exceeds the available "
                + "context size (2048 tokens)");
        // 1.4.12: velocidade + null do streaming.
        check("mkia: threads pocot slot unico e cache",
                MkIaTools.GEN_THREADS == 4
                && MkIaTools.BATCH_THREADS == 6
                && start.contains("--parallel 1 --cache-prompt")
                && start.contains(".mk-ia.config")
                && MkIaTools.serverConfig("3B").contains("ctx=8192"));
        check("mkia prompt: conversa simples detectada",
                MkIaPrompt.simpleConversation("oi quem e voce",
                        "autonomo")
                && MkIaPrompt.simpleConversation("tudo bem?",
                        "perguntar")
                && !MkIaPrompt.simpleConversation(
                        "cria um app e compila o apk", "autonomo")
                && !MkIaPrompt.simpleConversation(
                        "oi, abre o whatsapp pra mim", "autonomo")
                && MkIaPrompt.maxTokens("oi", "autonomo") == 256
                && MkIaPrompt.maxTokens("compila o apk",
                        "autonomo") == 1024
                && MkIaPrompt.maxTokens("explica isso",
                        "perguntar") == 256);
        java.util.List<String[]> many = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            many.add(new String[]{"user", "msg " + i});
        }
        check("mkia prompt: historico simples so 4 recentes",
                MkIaPrompt.slimHistory(many,
                        MkIaPrompt.SIMPLE_HISTORY_CHARS,
                        MkIaPrompt.SIMPLE_HISTORY_MSGS).size() == 4);
        check("mkia streaming: delta null nao vira texto",
                "".equals(MkIaPrompt.deltaText(null))
                && "".equals(MkIaPrompt.deltaText(new Object()))
                && "Oi".equals(MkIaPrompt.deltaText("Oi")));
        check("mkia prompt: erro 400 de contexto com causa clara",
                ctxErr != null && ctxErr.contains("5636")
                && ctxErr.contains("2048")
                && ctxErr.contains("Desliga e liga")
                && MkIaPrompt.contextError("modelo invalido")
                        == null);
    }

    private static void ocrTools() {
        section("OcrTools (1.4.2)");
        check("ocr: mkia padrao ocr",
                OcrTools.MODE_OCR.equals(OcrTools.defaultMode(true))
                && !OcrTools.visionWorks(true));
        check("ocr: provedor com visao padrao hibrido",
                OcrTools.MODE_HYBRID.equals(OcrTools.defaultMode(false))
                && OcrTools.visionWorks(false));
        String cmd = OcrTools.tesseractCommand(
                "/storage/emulated/0/Download/print erro.jpg");
        check("ocr: comando tesseract seguro",
                cmd.contains("command -v tesseract")
                && cmd.contains("-l por+eng")
                && cmd.contains("'") && cmd.contains("print erro.jpg")
                && cmd.contains(OcrTools.BEGIN)
                && cmd.contains(OcrTools.MISSING));
        check("ocr: instalar ensina pkg",
                OcrTools.installCommand().contains("pkg install -y tesseract"));
        check("ocr: parse texto entre marcadores",
                "Error: build failed\nlinha 2".equals(OcrTools.parseOutput(
                        "ruido\n" + OcrTools.BEGIN
                        + "\nError: build failed\nlinha 2\n"
                        + OcrTools.END + "\n[exit 0]")));
        check("ocr: vazio nao inventa",
                OcrTools.parseOutput(OcrTools.BEGIN + "\n  \n|\n"
                        + OcrTools.END) == null
                && OcrTools.parseOutput("sem marcador") == null
                && OcrTools.isMissing("x " + OcrTools.MISSING));
        check("ocr: clean mantem conteudo",
                "ola   mundo".equals(OcrTools.clean("  ola   mundo  "))
                || "ola mundo".equals(OcrTools.clean("  ola   mundo  ")));
        String msg = OcrTools.buildMessage(OcrTools.MODE_OCR,
                "print.jpg", "oq deu?", "Error: x");
        check("ocr: mensagem com texto e aviso",
                msg.contains("[imagem anexada: print.jpg]")
                && msg.contains("oq deu?") && msg.contains("Error: x")
                && msg.contains("nao invente"));
        String hyb = OcrTools.buildMessage(OcrTools.MODE_HYBRID,
                "print.jpg", "", "Error: x");
        check("ocr: hibrido avisa imagem junto",
                hyb.contains("imagem tambem") && hyb.contains("Error: x"));
        check("ocr: erros honestos",
                OcrTools.emptyTextError().contains("Nao inventei")
                && OcrTools.missingError().contains("Instalar OCR")
                && OcrTools.visionWarning().contains("não enxerga"));
    }

    private static void controlTools() {
        section("ControlTools (1.4.3)");
        check("controle: acoes de tela reconhecidas",
                ControlTools.isControlAction("shizuku_launch")
                && ControlTools.isControlAction("shizuku_tap")
                && ControlTools.isControlAction("shizuku_type")
                && ControlTools.isControlAction("shizuku_back")
                && ControlTools.isControlAction("shizuku_screenshot")
                && ControlTools.isControlAction("shizuku_shell")
                && ControlTools.isControlAction("tap_text"));
        check("controle: acao de codigo nao e controle",
                !ControlTools.isControlAction("write_file")
                && !ControlTools.isControlAction("run_termux")
                && !ControlTools.isControlAction(null)
                && !ControlTools.isControlAction(""));
        check("controle: pedido do MK reconhecido",
                ControlTools.looksLikeControlRequest(
                    "controla meu celular abre o gemini e pede para ele "
                    + "cria o codigo de um app de calculadora")
                && ControlTools.looksLikeControlRequest(
                    "Controla meu celular, por favor")
                && !ControlTools.looksLikeControlRequest(
                    "cria um app de calculadora aqui")
                && !ControlTools.looksLikeControlRequest(""));
        check("controle: limite 100 controle, 14 autonomo, 6 demais",
                ControlTools.maxSteps("autonomo", true) == 100
                && ControlTools.maxSteps("copiloto", true) == 100
                && ControlTools.maxSteps("autonomo", false) == 14
                && ControlTools.maxSteps("copiloto", false) == 6
                && ControlTools.maxSteps("manual", false) == 6);
        check("controle: estende no meio sem encolher",
                ControlTools.extendLimit(14, true) == 100
                && ControlTools.extendLimit(6, true) == 100
                && ControlTools.extendLimit(14, false) == 14
                && ControlTools.extendLimit(100, false) == 100);
        check("controle: rotulos simples sem comando cru",
                "Abrindo Gemini".equals(ControlTools.simpleActionLabel(
                    "shizuku_launch", "Gemini"))
                && "Digitando na tela".equals(
                    ControlTools.simpleActionLabel("shizuku_type", "x"))
                && "Tocando na tela".equals(
                    ControlTools.simpleActionLabel("shizuku_tap", ""))
                && "Comando no celular".equals(
                    ControlTools.simpleActionLabel("shizuku_shell", "pm x")));
        check("controle: rodada e tempo do painel",
                "Rodada 7 de 100".equals(ControlTools.roundText(6, 100))
                && "Rodada 1 de 100".equals(ControlTools.roundText(0, 100))
                && "Rodada 100 de 100".equals(
                    ControlTools.roundText(150, 100))
                && "01:23".equals(ControlTools.elapsedText(83000))
                && "00:00".equals(ControlTools.elapsedText(0))
                && "1:02:03".equals(ControlTools.elapsedText(3723000)));
        check("controle: estados e aviso de sobreposicao",
                ControlTools.WAITING_TEXT.contains("Aguardando")
                && ControlTools.overlayPermissionHint()
                    .contains("Aparecer sobre outros apps")
                && ControlTools.overlayPermissionHint()
                    .contains("continua sem o painel"));
        check("controle: painel compacto 1.4.4 com ocultar",
                "11/100".equals(ControlTools.compactRoundText(10, 100))
                && "11/100 · 00:35".equals(ControlTools.compactLine(
                    10, 100, 35000, false))
                && "11/100 · 00:35".equals(ControlTools.compactLine(
                    10, 100, 35000, true))
                && ControlTools.PANEL_HEIGHT_DP <= 48
                && ControlTools.STOP_MIN_HEIGHT_DP >= 44
                && ControlTools.REOPEN_SIZE_DP >= 44
                && "Ocultar".equals(ControlTools.HIDE_LABEL)
                && ControlTools.REOPEN_DESCRIPTION
                    .contains("painel de controle"));
        check("controle 1.4.5: acao real conta, print/leitura nao",
                ControlTools.isRealControlAction("shizuku_launch", "")
                && ControlTools.isRealControlAction("shizuku_tap", "")
                && ControlTools.isRealControlAction("shizuku_type", "")
                && ControlTools.isRealControlAction("shizuku_swipe", "")
                && ControlTools.isRealControlAction("shizuku_back", "")
                && !ControlTools.isRealControlAction(
                    "shizuku_screenshot", "")
                && !ControlTools.isRealControlAction("write_file", "")
                && !ControlTools.isRealControlAction(null, ""));
        check("controle 1.4.5: shell so conta se age na tela",
                ControlTools.isRealControlAction("shizuku_shell",
                    "am start -n com.google.android.apps.bard/.Main")
                && ControlTools.isRealControlAction("shizuku_shell",
                    "monkey -p com.google.android.apps.bard"
                        + " -c android.intent.category.LAUNCHER 1")
                && !ControlTools.isRealControlAction("shizuku_shell",
                    "input tap 500 2000")
                && !ControlTools.isRealControlAction("shizuku_shell",
                    "dumpsys window windows | grep mCurrentFocus")
                && !ControlTools.isRealControlAction("shizuku_shell",
                    "pm list packages")
                && !ControlTools.isRealControlAction("shizuku_shell",
                    "sleep 3 && shizuku_screenshot"));
        check("controle 1.4.5: sucesso de verdade, falha nao conta",
                ControlTools.resultSucceeded(
                    "shizuku_launch $ am start\ncódigo de saída: 0")
                && !ControlTools.resultSucceeded(
                    "shizuku_tap $ input tap\ncódigo de saída: 1")
                && !ControlTools.resultSucceeded(
                    "shizuku_tap BLOQUEADO: app-alvo fora da frente")
                && !ControlTools.resultSucceeded(
                    "shizuku_type: REJEITADO pelo usuário.")
                && !ControlTools.resultSucceeded(
                    "shizuku_screenshot: falhou."));
        check("controle 1.4.5: painel mostra acoes reais e travado",
                "3 ações · 00:35".equals(
                    ControlTools.compactActionsLine(3, 35000, false))
                && "1 ação · 00:05".equals(
                    ControlTools.compactActionsLine(1, 5000, false))
                && ControlTools.compactActionsLine(0, 5000, true)
                    .contains("0 ações")
                && !ControlTools.isStuck(4)
                && ControlTools.isStuck(5)
                && ControlTools.isStuck(20)
                && "Travado, sem agir".equals(
                    ControlTools.STATE_STUCK));
        check("controle 1.4.6: abrir via shell registra o alvo",
                "com.google.android.apps.bard".equals(
                    ControlTools.launchedPackage("shizuku_shell",
                        "am force-stop com.google.android.apps.bard"
                        + " && monkey -p com.google.android.apps.bard"
                        + " -c android.intent.category.LAUNCHER 1",
                        null))
                && "com.google.android.apps.bard".equals(
                    ControlTools.launchedPackage("shizuku_shell",
                        "am start -n com.google.android.apps.bard"
                        + "/.shellapp.BardEntryPointActivity", null))
                && "com.mk.cronometro".equals(
                    ControlTools.launchedPackage("shizuku_launch",
                        "", "com.mk.cronometro"))
                && ControlTools.launchedPackage("shizuku_shell",
                    "pm list packages", null) == null
                && ControlTools.launchedPackage("shizuku_tap",
                    "input tap 1 2", null) == null);
        check("controle 1.4.6: toque vale no alvo, fora bloqueia",
                "com.google.android.apps.bard".equals(
                    ControlTools.resolveSessionTarget("",
                        "com.google.android.apps.bard",
                        "com.mk.projeto"))
                && "com.mk.outro".equals(
                    ControlTools.resolveSessionTarget("com.mk.outro",
                        "com.google.android.apps.bard", null))
                && ControlTools.resolveSessionTarget("", null, null)
                    == null
                && ShizukuTools.canActOn(
                    "com.google.android.apps.bard",
                    ControlTools.resolveSessionTarget("",
                        "com.google.android.apps.bard", null))
                && !ShizukuTools.canActOn("com.outro.app",
                    "com.google.android.apps.bard")
                && !ShizukuTools.canActOn("com.whatsapp",
                    "com.whatsapp")
                && ShizukuTools.forbiddenPackage(
                    ControlTools.launchedPackage("shizuku_shell",
                        "monkey -p com.whatsapp"
                        + " -c android.intent.category.LAUNCHER 1",
                        null)));
        check("controle 1.4.6: aviso de acessibilidade desligada",
                ControlTools.accessibilityWarningNeeded(true, false)
                && !ControlTools.accessibilityWarningNeeded(true, true)
                && !ControlTools.accessibilityWarningNeeded(false, false)
                && ControlTools.accessibilityHint().contains(
                    "Configurações > Acessibilidade")
                && ControlTools.accessibilityHint().contains(
                    "Code Mobile MK > ativar")
                && ControlTools.accessibilityHint().contains(
                    "DESLIGADA"));
        // Cenarios nominais do bug do POCO (MK: "E testa").
        check("bug 1.4.7: alvo Gemini + googlequicksearchbox"
                + " na frente = toque permitido",
                ShizukuTools.canActOn(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.gsa.staticplugins"
                        + ".opa.OpaActivity",
                    "com.google.android.apps.bard")
                && ShizukuTools.canActOn(
                    "com.google.android.apps.bard",
                    "com.google.android.apps.bard"));
        check("bug 1.4.7: Busca/Discover no mesmo pacote"
                + " = bloqueado",
                !ShizukuTools.canActOn(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.search.googleapp"
                        + ".activity.GoogleAppActivity",
                    "com.google.android.apps.bard")
                && !ShizukuTools.canActOn(
                    "com.google.android.googlequicksearchbox",
                    null,
                    "com.google.android.apps.bard")
                && !ShizukuTools.canActOn(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.bard"));
        check("bug 1.4.7: alvo Gemini + outro app na frente"
                + " = bloqueado",
                !ShizukuTools.canActOn("com.outro.app",
                    "com.google.android.apps.bard")
                && !ShizukuTools.canActOn(null,
                    "com.google.android.apps.bard"));
        check("bug 1.4.7: alvo diferente + googlequicksearchbox"
                + " = bloqueado",
                !ShizukuTools.canActOn(
                    "com.google.android.googlequicksearchbox",
                    "com.mk.cronometro")
                && !ShizukuTools.canActOn(
                    "com.google.android.googlequicksearchbox", null));
        check("bug 1.4.7: proibidos continuam bloqueados",
                !ShizukuTools.canActOn("com.whatsapp",
                    "com.google.android.apps.bard")
                && !ShizukuTools.canActOn(
                    "com.google.android.googlequicksearchbox",
                    "com.whatsapp")
                && !ShizukuTools.canActOn("com.whatsapp",
                    "com.whatsapp")
                && !ShizukuTools.canActOn(
                    "com.android.settings",
                    "com.google.android.apps.bard"));
        // 1.4.8: frente null logo apos abrir o alvo registrado
        // (bug provado no POCO: bard registrado, print ok, toque
        // bloqueado com frente null).
        long t0 = 1_000_000L;
        String bard = "com.google.android.apps.bard";
        check("bug 1.4.8: mCurrentFocus=null vira frente null",
                ShizukuTools.parseForeground("mCurrentFocus=null")
                    == null
                && ShizukuTools.parseForeground("") == null
                && ShizukuTools.parseForeground(null) == null
                && bard.equals(ShizukuTools.parseForeground(
                    "mCurrentFocus=null\nmFocusedApp=ActivityRecord"
                    + "{abc u0 " + bard + "/.MainActivity t7}")));
        check("bug 1.4.8: frente null + alvo recem-aberto"
                + " registrado = toque permitido",
                ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, t0 + 5_000)
                && ShizukuTools.canActWithRecentLaunch("", null,
                    bard, bard, t0,
                    t0 + ShizukuTools.RECENT_TARGET_TRUST_MS));
        check("bug 1.4.8: frente null muito depois de abrir"
                + " = bloqueado",
                !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0,
                    t0 + ShizukuTools.RECENT_TARGET_TRUST_MS + 1)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, t0 + 600_000));
        check("bug 1.4.8: frente null sem alvo registrado"
                + " = bloqueado",
                !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, null, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, "com.mk.outro", t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, 0, t0)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, t0 - 1)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    null, null, t0, t0 + 1_000));
        check("bug 1.4.8: outro app identificado na frente"
                + " bloqueia mesmo dentro da janela",
                !ShizukuTools.canActWithRecentLaunch("com.outro.app",
                    null, bard, bard, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.whatsapp", null, bard, bard, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.android.settings", null, bard, bard,
                    t0, t0 + 1_000));
        check("bug 1.4.8: apelido Gemini continua valendo",
                ShizukuTools.canActWithRecentLaunch(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.gsa.staticplugins"
                        + ".opa.OpaActivity",
                    bard, bard, t0, t0 + 600_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.search.googleapp"
                        + ".activity.GoogleAppActivity",
                    bard, bard, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.google.android.googlequicksearchbox",
                    null, bard, bard, t0, t0 + 1_000));
        check("bug 1.4.8: proibido nunca entra na janela",
                !ShizukuTools.canActWithRecentLaunch(null, null,
                    "com.whatsapp", "com.whatsapp", t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    "com.android.settings", "com.android.settings",
                    t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    "com.mk.codemobile", "com.mk.codemobile",
                    t0, t0 + 1_000));
        check("bug 1.4.8: alvo na frente fora da janela segue ok"
                + " e constantes da janela",
                ShizukuTools.canActWithRecentLaunch(bard, null,
                    bard, bard, t0, t0 + 600_000)
                && ShizukuTools.RECENT_TARGET_TRUST_MS == 60_000L
                && ShizukuTools.LAUNCH_SETTLE_MS > 0
                && ShizukuTools.FOREGROUND_RETRY_DELAYS_MS.length
                    >= 3);
        // ---- Testador 1.4.8: bordas da janela segura ----
        check("testador 1.4.8: constantes exatas settle/retry",
                ShizukuTools.LAUNCH_SETTLE_MS == 1_200L
                && ShizukuTools.FOREGROUND_RETRY_DELAYS_MS.length == 3
                && ShizukuTools.FOREGROUND_RETRY_DELAYS_MS[0] == 700L
                && ShizukuTools.FOREGROUND_RETRY_DELAYS_MS[1] == 900L
                && ShizukuTools.FOREGROUND_RETRY_DELAYS_MS[2] == 1_200L);
        check("testador 1.4.8: limite exato 60s (59999/60000/60001)",
                ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, t0)
                && ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, t0 + 59_999)
                && ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, t0 + 60_000)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, t0 + 60_001));
        check("testador 1.4.8: relogio pra tras/zero/negativo/"
                + "overflow bloqueia",
                !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, -5, t0)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, 0)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, -1)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, Long.MAX_VALUE, t0)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, Long.MAX_VALUE));
        check("testador 1.4.8: janela nao renova sozinha"
                + " (ancora fixa na abertura)",
                ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, t0 + 30_000)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, t0, t0 + 61_000));
        check("testador 1.4.8: fechar alvo/nova tarefa mata janela",
                !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, bard, 0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    bard, null, 0, t0 + 1_000));
        check("testador 1.4.8: alvo pedido diferente do registrado"
                + " bloqueia dentro da janela",
                !ShizukuTools.canActWithRecentLaunch(null, null,
                    "com.mk.outro", bard, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(" ", null,
                    bard, bard, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.mk.codemobile", null,
                    bard, bard, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.miui.home", null,
                    bard, bard, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    "bard", "bard", t0, t0 + 1_000));
        check("testador 1.4.8: apelido Gemini so pro bard e so"
                + " activity do assistente",
                ShizukuTools.canActWithRecentLaunch(
                    "com.google.android.googlequicksearchbox",
                    ".OpaActivity", bard, bard, t0, t0 + 600_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.gsa.staticplugins"
                        + ".opa.OpaActivity",
                    "com.mk.outro", "com.mk.outro", t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.search.DiscoverActivity",
                    bard, bard, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.lens.LensActivity",
                    bard, bard, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(
                    "com.google.android.googlequicksearchbox",
                    "", bard, bard, t0, t0 + 1_000));
        check("testador 1.4.8: parseForeground fail-closed",
                "com.whatsapp".equals(ShizukuTools.parseForeground(
                    "mCurrentFocus=Window{abc u0 com.whatsapp"
                    + "/.Main t1}\nmFocusedApp=ActivityRecord{def u0 "
                    + bard + "/.MainActivity t2}"))
                && ShizukuTools.parseForeground("lixo qualquer")
                    == null
                && "com.google.android.apps.gsa.staticplugins"
                        .concat(".opa.OpaActivity")
                    .equals(ShizukuTools.parseForegroundActivity(
                        "mCurrentFocus=Window{abc u0 "
                        + "com.google.android.googlequicksearchbox"
                        + "/com.google.android.apps.gsa"
                        + ".staticplugins.opa.OpaActivity t3}")));
        String[] proibidos = {
            "com.whatsapp", "com.whatsapp.w4b",
            "com.android.settings",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.google.android.permissioncontroller",
            "com.banco.exemplo", "com.itau", "com.bradesco",
            "com.santander.app", "com.picpay", "com.mercadopago",
            "br.com.gabba.Caixa", "br.com.intermedium",
            "org.telegram.messenger", "com.mk.codemobile"};
        boolean proibidosOk = true;
        for (String p : proibidos) {
            proibidosOk &= ShizukuTools.forbiddenPackage(p)
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    p, p, t0, t0 + 1_000)
                && !ShizukuTools.canActWithRecentLaunch(p, null,
                    bard, bard, t0, t0 + 1_000)
                && p.equals(ControlTools.launchedPackage(
                    "shizuku_shell",
                    "monkey -p " + p
                        + " -c android.intent.category.LAUNCHER 1",
                    null))
                && p.equals(ControlTools.launchedPackage(
                    "shizuku_shell",
                    "am start -n " + p + "/.MainActivity", null));
        }
        check("testador 1.4.8: proibidos nominais bloqueados"
                + " (janela, frente e abrir pelo shell)",
                proibidosOk);
        // ---- Furos encontrados pelo testador (reproducao) ----
        check("FURO testador: banco real Nubank/BB proibido",
                ShizukuTools.forbiddenPackage("com.nu.production")
                && ShizukuTools.forbiddenPackage("br.com.bb.android")
                && !ShizukuTools.canActWithRecentLaunch(null, null,
                    "com.nu.production", "com.nu.production",
                    t0, t0 + 1_000));
        check("FURO testador: echo/comentario nao registra alvo"
                + " nem renova janela",
                ControlTools.launchedPackage("shizuku_shell",
                    "echo monkey -p " + bard
                        + " -c android.intent.category.LAUNCHER 1",
                    null) == null
                && ControlTools.launchedPackage("shizuku_shell",
                    "true # monkey -p " + bard + " -c x 1",
                    null) == null);
        String composto1 = ControlTools.launchedPackage(
                "shizuku_shell",
                "monkey -p com.whatsapp"
                    + " -c android.intent.category.LAUNCHER 1"
                    + " && monkey -p " + bard
                    + " -c android.intent.category.LAUNCHER 1",
                null);
        String composto2 = ControlTools.launchedPackage(
                "shizuku_shell",
                "monkey -p com.whatsapp -c x 1"
                    + " && am start -n " + bard + "/.MainActivity",
                null);
        check("FURO testador: shell composto proibido+permitido"
                + " e detectado como proibido",
                composto1 != null
                && ShizukuTools.forbiddenPackage(composto1)
                && composto2 != null
                && ShizukuTools.forbiddenPackage(composto2));
        String aspas = ControlTools.launchedPackage(
                "shizuku_shell",
                "monkey -p 'com.whatsapp' -c x 1", null);
        String aspasAm = ControlTools.launchedPackage(
                "shizuku_shell",
                "am start -n 'com.whatsapp/.MainActivity'", null);
        String monkeyOpts = ControlTools.launchedPackage(
                "shizuku_shell",
                "monkey --pct-syskeys 0 -p com.whatsapp -c x 1",
                null);
        check("FURO testador: abrir proibido com aspas/opcoes"
                + " monkey e detectado",
                aspas != null && ShizukuTools.forbiddenPackage(aspas)
                && aspasAm != null
                && ShizukuTools.forbiddenPackage(aspasAm)
                && monkeyOpts != null
                && ShizukuTools.forbiddenPackage(monkeyOpts));
        String settingsIntent = ControlTools.launchedPackage(
                "shizuku_shell",
                "am start -a android.settings.SETTINGS", null);
        check("FURO testador: abrir Configuracoes por intent"
                + " action e detectado",
                settingsIntent != null
                && ShizukuTools.forbiddenPackage(settingsIntent));
        // Correcoes 1.4.8 pos-revisao (testador/revisor/seguranca).
        String[] bancosReais = {
            "com.nu.production", "br.com.bb.android",
            "com.mercadolibre", "com.btgpactual.btg",
            "com.xp.carteira", "com.neon", "br.com.sicoobnet",
            "com.sicredi.app"};
        boolean bancosOk = true;
        for (String b : bancosReais) {
            bancosOk &= ShizukuTools.forbiddenPackage(b)
                && ControlTools.shellBlockReason(
                    "monkey -p " + b + " -c x 1") != null;
        }
        check("correcao 1.4.8: bancos reais proibidos", bancosOk);
        check("correcao 1.4.8: composto nao registra nem renova",
                ControlTools.launchedPackage("shizuku_shell",
                    "monkey -p " + bard + " -c x 1 || true",
                    null) == null
                && ControlTools.launchedPackage("shizuku_shell",
                    "monkey -p " + bard + " -c x 1; echo ok",
                    null) == null
                && ControlTools.launchedPackage("shizuku_shell",
                    "monkey -p " + bard + " -c x 1; sleep 55",
                    null) == null
                && ControlTools.launchedPackage("shizuku_shell",
                    "echo ok && monkey -p " + bard + " -c x 1",
                    null) == null
                && bard.equals(ControlTools.launchedPackage(
                    "shizuku_shell",
                    "am force-stop " + bard + " && monkey -p "
                        + bard + " -c"
                        + " android.intent.category.LAUNCHER 1",
                    null))
                && bard.equals(ControlTools.launchedPackage(
                    "shizuku_shell",
                    "monkey -p '" + bard + "' -c"
                        + " android.intent.category.LAUNCHER 1",
                    null)));
        check("correcao 1.4.8: varredura bloqueia proibido"
                + " em qualquer posicao",
                ControlTools.shellBlockReason(
                    "monkey -p com.whatsapp -c x 1 && monkey -p "
                        + bard + " -c x 1") != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard
                        + " -c x 1 && am start -n"
                        + " com.nu.production/.Main") != null
                && ControlTools.shellBlockReason(
                    "am force-stop com.whatsapp && monkey -p "
                        + bard + " -c x 1") != null
                && ControlTools.shellBlockReason(
                    "pm clear com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard + " -c"
                        + " android.intent.category.LAUNCHER 1")
                    == null
                && ControlTools.shellBlockReason(
                    "dumpsys window windows"
                        + " | grep mCurrentFocus") == null
                && ControlTools.shellBlockReason(
                    "echo monkey -p com.whatsapp") == null);
        check("correcao 1.4.8: aspas/opcoes/variavel/cmd activity",
                ControlTools.shellBlockReason(
                    "monkey -p 'com.whatsapp' -c x 1") != null
                && ControlTools.shellBlockReason(
                    "am start -n 'com.whatsapp/.Main'") != null
                && ControlTools.shellBlockReason(
                    "monkey --pct-syskeys 0 -p com.whatsapp"
                        + " -c x 1") != null
                && ControlTools.shellBlockReason(
                    "P=com.whatsapp; monkey -p $P -c x 1") != null
                && ControlTools.shellBlockReason(
                    "cmd activity start -n com.whatsapp/.Main")
                    != null
                && ControlTools.shellBlockReason(
                    "sh -c 'monkey -p com.whatsapp -c x 1'")
                    != null
                && ControlTools.shellBlockReason(
                    "am start -a android.settings.SETTINGS")
                    != null
                && ControlTools.shellBlockReason(
                    "am start -a android.intent.action.VIEW"
                        + " -d https://exemplo.com") != null
                && ControlTools.shellBlockReason(
                    "monkey 100") != null);
        check("correcao 1.4.8: input direto no shell bloqueado",
                ControlTools.shellBlockReason(
                    "input tap 500 2000") != null
                && ControlTools.shellBlockReason(
                    "input swipe 1 2 3 4 300") != null
                && ControlTools.shellBlockReason(
                    "input text oi") != null
                && ControlTools.shellBlockReason(
                    "input keyevent 4") != null
                && ControlTools.shellBlockReason(
                    "sleep 1 && input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "cmd input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "echo input tap 1 2") == null);
        check("correcao 1.4.8: force-stop do alvo detectado",
                ControlTools.shellForceStops(
                    "am force-stop " + bard, bard)
                && ControlTools.shellForceStops(
                    "sleep 1; am force-stop '" + bard + "'", bard)
                && !ControlTools.shellForceStops(
                    "echo am force-stop " + bard, bard)
                && !ControlTools.shellForceStops(
                    "am force-stop com.outro.app", bard));
        check("correcao 1.4.8: campo de senha focado no dump",
                ShizukuTools.focusedPasswordField(
                    "<node text=\"\" password=\"true\""
                        + " focused=\"true\"/>")
                && ShizukuTools.focusedPasswordField(
                    "<node focused=\"true\" password=\"true\"/>")
                && !ShizukuTools.focusedPasswordField(
                    "<node password=\"true\" focused=\"false\"/>")
                && !ShizukuTools.focusedPasswordField(
                    "<node password=\"false\" focused=\"true\"/>")
                && !ShizukuTools.focusedPasswordField(null));
        // ---- Reteste 1.4.8 (testador): variacoes novas ----
        check("FURO reteste: subshell/cmdsubst sem espaco"
                + " abre proibido e toca",
                ControlTools.shellBlockReason(
                    "(monkey -p com.whatsapp -c x 1)") != null
                && ControlTools.shellBlockReason(
                    "(input tap 500 2000)") != null
                && ControlTools.shellBlockReason(
                    "(am start -n com.whatsapp/.Main)") != null
                && ControlTools.shellBlockReason(
                    "x=$(monkey -p com.whatsapp -c x 1)") != null
                && ControlTools.shellBlockReason(
                    "`monkey -p com.whatsapp -c x 1`") != null);
        check("FURO reteste: ${IFS} como separador",
                ControlTools.shellBlockReason(
                    "input${IFS}tap 500 2000") != null
                && ControlTools.shellBlockReason(
                    "monkey${IFS}-p${IFS}com.whatsapp"
                        + "${IFS}-c${IFS}x${IFS}1") != null
                && ControlTools.shellBlockReason(
                    "am${IFS}start${IFS}-n"
                        + "${IFS}com.whatsapp/.Main") != null);
        check("FURO reteste: variavel como comando",
                ControlTools.shellBlockReason(
                    "I=input; $I tap 500 2000") != null
                && ControlTools.shellBlockReason(
                    "M=monkey; $M -p com.whatsapp -c x 1") != null
                && ControlTools.shellBlockReason(
                    "I=inp; ${I}ut tap 500 2000") != null);
        check("FURO reteste: pipe pra sh/script/xargs",
                ControlTools.shellBlockReason(
                    "echo 'input tap 500 2000' | sh") != null
                && ControlTools.shellBlockReason(
                    "echo 'monkey -p com.whatsapp -c x 1' | sh")
                    != null
                && ControlTools.shellBlockReason(
                    "sh /sdcard/x.sh") != null
                && ControlTools.shellBlockReason(
                    "echo tap | xargs input") != null);
        check("FURO reteste: fechar alvo sem force-stop"
                + " tambem mata a janela",
                ControlTools.shellForceStops(
                    "am kill " + bard, bard)
                && ControlTools.shellForceStops(
                    "pm clear " + bard, bard)
                && ControlTools.shellForceStops(
                    "pm disable " + bard, bard)
                && ControlTools.shellForceStops(
                    "(am force-stop " + bard + ")", bard));
        // Rodada 2: allowlist de gramatica/formas provaveis.
        check("rodada2: gramatica perigosa bloqueada",
                ControlTools.shellBlockReason(
                    "echo $(input tap 1 2)") != null
                && ControlTools.shellBlockReason(
                    "echo `input tap 1 2`") != null
                && ControlTools.shellBlockReason(
                    "input${IFS}tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "echo \"a $HOME\"") != null
                && ControlTools.shellBlockReason(
                    "echo a\\ b") != null
                && ControlTools.shellBlockReason(
                    "find /sdcard -exec ls {} ;") != null
                && ControlTools.shellBlockReason(
                    "eval input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "echo 'custa $5 (ok)'") == null
                && ControlTools.shellBlockReason(
                    "pm list packages | grep bard") == null);
        check("rodada2: pipe pra sh/script/base64 bloqueado",
                ControlTools.shellBlockReason(
                    "printf 'input tap 1 2' | sh") != null
                && ControlTools.shellBlockReason(
                    "base64 -d /sdcard/x.b64 | sh") != null
                && ControlTools.shellBlockReason(
                    "/sdcard/x.sh") != null
                && ControlTools.shellBlockReason(
                    "bash /sdcard/x.sh") != null
                && ControlTools.shellBlockReason(
                    "echo x | xargs sh -c") != null);
        check("rodada2: monkey disfarcado bloqueado,"
                + " exato com redirect registra",
                ControlTools.shellBlockReason(
                    "monkey -p " + bard + " --pct-touch 100 50")
                    != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard + " -c"
                        + " android.intent.category.HOME 1")
                    != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard + " -c x 10") != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard + " -c"
                        + " android.intent.category.LAUNCHER 1"
                        + " >/dev/null 2>&1") == null
                && bard.equals(ControlTools.launchedPackage(
                    "shizuku_shell",
                    "monkey -p " + bard + " -c"
                        + " android.intent.category.LAUNCHER 1"
                        + " >/dev/null 2>&1", null)));
        check("rodada2: perigos completos bloqueados",
                ControlTools.shellBlockReason(
                    "cmd package disable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "pm hide com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "pm grant com.whatsapp"
                        + " android.permission.CAMERA") != null
                && ControlTools.shellBlockReason(
                    "am instrument -w com.whatsapp.test/runner")
                    != null
                && ControlTools.shellBlockReason(
                    "am attach-agent com.whatsapp /sdcard/a.jar")
                    != null
                && ControlTools.shellBlockReason(
                    "settings put global adb_enabled 1") != null
                && ControlTools.shellBlockReason(
                    "pm install /sdcard/x.apk") != null
                && ControlTools.shellBlockReason(
                    "killall " + bard) != null);
        check("rodada2: fechar alvo em qualquer forma"
                + " mata a janela",
                ControlTools.shellForceStops(
                    "pm disable-user " + bard, bard)
                && ControlTools.shellForceStops(
                    "pm suspend " + bard, bard)
                && ControlTools.shellForceStops(
                    "pm hide " + bard, bard)
                && ControlTools.shellForceStops(
                    "cmd package clear " + bard, bard)
                && ControlTools.shellForceStops(
                    "cmd package disable " + bard, bard)
                && ControlTools.shellForceStops(
                    "kill $(pidof " + bard + ")", bard)
                && ControlTools.shellForceStops(
                    "am${IFS}force-stop " + bard, bard)
                && ControlTools.shellForceStops(
                    "am force-stop " + bard + "; false", bard)
                && !ControlTools.shellForceStops(
                    "pm grant " + bard
                        + " android.permission.CAMERA", bard)
                && !ControlTools.shellForceStops(
                    "pidof " + bard, bard));
        // ---- Fechamento 1.4.8 (testador/revisor/seguranca) ----
        // 1. Parar x turno novo: geracao velha continua parada
        // mesmo com a flag de stop limpa pelo turno novo.
        TurnQueue tq = new TurnQueue();
        int genVelha = tq.beginTurn();
        tq.cancel();
        tq.forceIdle(tq.generation());
        int genNova = tq.beginTurn();
        check("fechamento 1: turno velho parado apos turno novo",
                ControlTools.turnStopped(false, tq.isCurrent(genVelha))
                && !ControlTools.turnStopped(false,
                    tq.isCurrent(genNova))
                && ControlTools.turnStopped(true,
                    tq.isCurrent(genNova))
                && genNova != genVelha);
        // 2. Pacote arbitrario no toque: frente so sessao/projeto.
        check("fechamento 2: alvo de frente ignora argumento",
                bard.equals(ControlTools.frontActionTarget(
                    bard, "com.mk.projeto"))
                && "com.mk.projeto".equals(
                    ControlTools.frontActionTarget(
                        null, "com.mk.projeto"))
                && ControlTools.frontActionTarget(null, null) == null
                && ControlTools.frontActionTarget(
                    "invalido", null) == null);
        // 3. Shell generico: tela/notificacao e estado fechados.
        check("fechamento 3: screencap/record/uiautomator/"
                + "notificacao bloqueados no shell",
                ControlTools.shellBlockReason(
                    "screencap -p /sdcard/x.png") != null
                && ControlTools.shellBlockReason(
                    "screenrecord /sdcard/x.mp4") != null
                && ControlTools.shellBlockReason(
                    "uiautomator dump /sdcard/ui.xml") != null
                && ControlTools.shellBlockReason(
                    "dumpsys notification --noredact") != null
                && ControlTools.shellBlockReason(
                    "dumpsys activity top") != null
                && ControlTools.shellBlockReason(
                    "dumpsys accessibility") != null
                && ControlTools.shellBlockReason(
                    "cmd notification list") != null
                && ControlTools.shellBlockReason(
                    "logcat -d") != null
                && ControlTools.shellBlockReason(
                    "timeout 5 screencap -p /sdcard/x.png") != null
                && ControlTools.shellBlockReason(
                    "dumpsys window windows") == null
                && ControlTools.shellBlockReason(
                    "echo screencap") == null);
        check("fechamento 3: pm/cmd enable e servicos de estado",
                ControlTools.shellBlockReason(
                    "pm enable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "pm enable com.nu.production") != null
                && ControlTools.shellBlockReason(
                    "cmd package enable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "cmd package install-existing com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "pm install-existing com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "appops set com.whatsapp CAMERA allow") != null
                && ControlTools.shellBlockReason(
                    "dpm set-device-owner com.x/.Admin") != null
                && ControlTools.shellBlockReason(
                    "locksettings set-password 1234") != null
                && ControlTools.shellBlockReason(
                    "bmgr backup com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "device_config put x y z") != null
                && ControlTools.shellBlockReason(
                    "cmd appops set com.x CAMERA allow") != null
                && ControlTools.shellBlockReason(
                    "cmd device_config put x y z") != null);
        check("fechamento 3: cmd activity/package allowlist",
                ControlTools.shellBlockReason(
                    "cmd activity start-service -n com.x/.Svc")
                    != null
                && ControlTools.shellBlockReason(
                    "cmd activity task list") != null
                && ControlTools.shellBlockReason(
                    "cmd package compile -m speed com.x") != null
                && ControlTools.shellBlockReason(
                    "cmd package set-home-activity com.x/.Main")
                    != null
                && ControlTools.shellBlockReason(
                    "am start-service -n com.x/.Svc") != null
                && ControlTools.shellBlockReason(
                    "cmd activity force-stop com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "cmd activity start -n " + bard + "/.Main")
                    == null
                && ControlTools.shellBlockReason(
                    "cmd package list packages") == null);
        // 4. Proibidos novos conferidos na Play.
        String[] proibidosNovos = {
            "com.mercadolivre",
            "br.com.bancobmg.bancodigital",
            "br.livetouch.safra.net",
            "br.com.banrisul",
            "br.coop.cecred.cecredmobile",
            "br.coop.ailos",
            "br.gov.bnb.nelmobile"};
        boolean novosOk = true;
        for (String p : proibidosNovos) {
            novosOk &= ShizukuTools.forbiddenPackage(p)
                && ControlTools.shellBlockReason(
                    "monkey -p " + p + " -c x 1") != null
                && !ShizukuTools.canActWithRecentLaunch(
                    null, null, p, p, t0, t0 + 1_000);
        }
        check("fechamento 4: mercadolivre/BMG/Safra/Banrisul/"
                + "Ailos/BNB proibidos", novosOk
                && !ShizukuTools.forbiddenPackage("com.mk.meuapp"));
        // 5. close/clear/grant/logcat: trava de alvo.
        check("fechamento 5: alvo travado sessao/projeto",
                bard.equals(ControlTools.targetLockedPackage(
                    "", bard, "com.mk.projeto"))
                && bard.equals(ControlTools.targetLockedPackage(
                    bard, bard, "com.mk.projeto"))
                && "com.mk.projeto".equals(
                    ControlTools.targetLockedPackage(
                        "com.mk.projeto", bard, "com.mk.projeto"))
                && ControlTools.targetLockedPackage(
                    "com.outro.app", bard, "com.mk.projeto") == null
                && ControlTools.targetLockedPackage(
                    "com.whatsapp", bard, "com.mk.projeto") == null
                && ControlTools.targetLockedPackage(
                    "", null, null) == null
                && !ShizukuTools.logcatCmd(bard, 100)
                        .contains("grep"));
        // 6. Janela nao renova por relancamento repetido.
        check("fechamento 6: renovacao so frente identificada/"
                + "apos fechar/alvo novo",
                ControlTools.trustRenewalAllowed(
                    false, false, null, null, bard)
                && !ControlTools.trustRenewalAllowed(
                    true, false, null, null, bard)
                && !ControlTools.trustRenewalAllowed(
                    true, false, "com.outro.app", null, bard)
                && ControlTools.trustRenewalAllowed(
                    true, true, null, null, bard)
                && ControlTools.trustRenewalAllowed(
                    true, false, bard, null, bard)
                && ControlTools.trustRenewalAllowed(
                    true, false,
                    "com.google.android.googlequicksearchbox",
                    ".OpaActivity", bard)
                && !ControlTools.trustRenewalAllowed(
                    true, false,
                    "com.google.android.googlequicksearchbox",
                    ".GoogleAppActivity", bard));
        // 7. Apelido Gemini na acessibilidade + proibidos.
        check("fechamento 7: guarda acessibilidade host/proibido",
                ControlTools.accessibilityRouteAllowed(
                    "com.mk.meuapp", null, "com.mk.meuapp")
                && ControlTools.accessibilityRouteAllowed(
                    "com.mk.interativo", null, "com.mk.interativo")
                && ControlTools.accessibilityRouteAllowed(
                    "com.google.android.googlequicksearchbox",
                    ".OpaActivity", bard)
                && !ControlTools.accessibilityRouteAllowed(
                    "com.google.android.googlequicksearchbox",
                    ".GoogleAppActivity", bard)
                && !ControlTools.accessibilityRouteAllowed(
                    "com.google.android.googlequicksearchbox",
                    null, bard)
                && !ControlTools.accessibilityRouteAllowed(
                    "com.whatsapp", null, "com.mk.meuapp")
                && !ControlTools.accessibilityRouteAllowed(
                    "com.whatsapp", null, "com.whatsapp")
                && !ControlTools.accessibilityRouteAllowed(
                    "com.nu.production", null,
                    "com.nu.production")
                && !ControlTools.accessibilityRouteAllowed(
                    null, null, bard));
        // 8. Contador: echo nao conta; isControl completo;
        // travado nao nasce travado.
        check("fechamento 8: echo/comentario nao conta acao real",
                !ControlTools.isRealControlAction("shizuku_shell",
                    "echo am start -n " + bard + "/.Main")
                && !ControlTools.isRealControlAction("shizuku_shell",
                    "echo input tap 1 2")
                && !ControlTools.isRealControlAction("shizuku_shell",
                    "true # am start -n " + bard + "/.Main")
                && ControlTools.isRealControlAction("shizuku_shell",
                    "am force-stop " + bard)
                && ControlTools.isControlAction("shizuku_install")
                && ControlTools.isControlAction("shizuku_logcat")
                && ControlTools.isControlAction("shizuku_grant")
                && ControlTools.isControlAction("shizuku_clear")
                && ControlTools.isRealControlAction(
                    "shizuku_install", "")
                && ControlTools.isRealControlAction(
                    "shizuku_clear", "")
                && ControlTools.isRealControlAction(
                    "shizuku_grant", "")
                && !ControlTools.isRealControlAction(
                    "shizuku_logcat", ""));
        check("fechamento 8: travado nao nasce apos codar",
                ControlTools.roundsSinceRealAfter(9, false, false)
                    == 0
                && ControlTools.roundsSinceRealAfter(0, true, false)
                    == 1
                && ControlTools.roundsSinceRealAfter(4, true, false)
                    == 5
                && ControlTools.roundsSinceRealAfter(4, true, true)
                    == 0
                && !ControlTools.isStuck(
                    ControlTools.roundsSinceRealAfter(
                        9, false, false)));
        // 9. Shells Termux/terminal: equivalente sem quebrar
        // programacao normal.
        check("fechamento 9: termux bloqueia proibido/input/print",
                ControlTools.termuxShellBlockReason(
                    "am start -n com.whatsapp/.Main") != null
                && ControlTools.termuxShellBlockReason(
                    "monkey -p com.nu.production -c x 1") != null
                && ControlTools.termuxShellBlockReason(
                    "input tap 500 2000") != null
                && ControlTools.termuxShellBlockReason(
                    "screencap -p /sdcard/x.png") != null
                && ControlTools.termuxShellBlockReason(
                    "screenrecord /sdcard/x.mp4") != null
                && ControlTools.termuxShellBlockReason(
                    "uiautomator dump /sdcard/ui.xml") != null
                && ControlTools.termuxShellBlockReason(
                    "dumpsys notification") != null
                && ControlTools.termuxShellBlockReason(
                    "pm clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "sh -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 screencap -p /sdcard/x.png") != null
                && ControlTools.termuxShellBlockReason(
                    "FOO=bar input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "am start -a android.settings.SETTINGS")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "adb shell input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "su -c 'screencap -p /sdcard/x.png'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 1 | xargs -n 1 input tap") != null);
        check("fechamento 9: termux programacao normal passa",
                ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug") == null
                && ControlTools.termuxShellBlockReason(
                    "echo input tap 1 2") == null
                && ControlTools.termuxShellBlockReason(
                    "grep -r screencap app/src") == null
                && ControlTools.termuxShellBlockReason(
                    "python3 -c \"print('$HOME')\"") == null
                && ControlTools.termuxShellBlockReason(
                    "for i in 1 2 3; do echo $i; done") == null
                && ControlTools.termuxShellBlockReason(
                    "am start -n com.mk.meuapp/.MainActivity")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "pm list packages | grep bard") == null
                && ControlTools.termuxShellBlockReason(
                    "bash build.sh") == null);
        // ---- Rodada 2 fechamento A: shell contextual ----
        String proj = "com.mk.projeto";
        check("rodada2 A: destrutivo arbitrario bloqueia,"
                + " sessao/projeto/launch proprio passa",
                ControlTools.shellBlockReason(
                    "pm disable com.outro.app", bard, proj) != null
                && ControlTools.shellBlockReason(
                    "pm disable " + bard, bard, proj) == null
                && ControlTools.shellBlockReason(
                    "pm disable " + proj, bard, proj) == null
                && ControlTools.shellBlockReason(
                    "am force-stop com.outro.app") != null
                && ControlTools.shellBlockReason(
                    "am force-stop com.outro.app && monkey"
                        + " -p com.outro.app -c"
                        + " android.intent.category.LAUNCHER 1")
                    == null
                && ControlTools.shellBlockReason(
                    "cmd package uninstall com.outro.app",
                    bard, proj) != null
                && ControlTools.shellBlockReason(
                    "cmd package revoke com.outro.app"
                        + " android.permission.CAMERA",
                    bard, proj) != null
                && ControlTools.shellBlockReason(
                    "pm hide com.outro.app", bard, proj) != null
                && ControlTools.shellBlockReason(
                    "pm suspend com.outro.app", bard, proj)
                    != null
                && ControlTools.shellBlockReason(
                    "pm enable com.outro.app", bard, proj)
                    != null
                && ControlTools.shellBlockReason(
                    "pm install-existing com.outro.app",
                    bard, proj) != null
                && ControlTools.shellBlockReason(
                    "cmd activity kill com.outro.app",
                    bard, proj) != null
                && ControlTools.shellBlockReason(
                    "pm enable " + bard, bard, proj) == null);
        check("rodada2 A: grant/clear shell nao escapam da"
                + " confirmacao (acao dedicada)",
                ControlTools.shellBlockReason(
                    "pm grant " + bard
                        + " android.permission.CAMERA",
                    bard, proj) != null
                && ControlTools.shellBlockReason(
                    "pm clear " + bard, bard, proj) != null
                && ControlTools.shellBlockReason(
                    "cmd package clear " + proj, bard, proj)
                    != null
                && ControlTools.shellBlockReason(
                    "timeout 5 pm clear " + bard, bard, proj)
                    != null);
        check("rodada2 A: proibido via wrapper bloqueia",
                ControlTools.shellBlockReason(
                    "env FOO=1 pm disable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "FOO=1 pm disable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "timeout 5 pm disable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "nohup am force-stop com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "command pm disable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "nice -n 5 pm disable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "setsid pm disable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "time pm disable com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "> /dev/null pm disable com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "2>/dev/null settings put global x 1")
                    != null
                && ControlTools.shellBlockReason(
                    "env cmd package disable com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "find /sdcard -exec pm clear com.whatsapp +")
                    != null
                && ControlTools.shellBlockReason(
                    "awk 'BEGIN{system(\"pm clear"
                        + " com.whatsapp\")}'") != null
                && ControlTools.shellBlockReason(
                    "timeout 5 am force-stop " + bard,
                    bard, proj) == null
                && bard.equals(ControlTools.launchedPackage(
                    "shizuku_shell",
                    "timeout 5 monkey -p " + bard + " -c"
                        + " android.intent.category.LAUNCHER 1",
                    null)));
        // ---- Rodada 2 B: comandos/caminho/intent ----
        check("rodada2 B: getevent/dev-input/wm/ime/media e cia",
                ControlTools.shellBlockReason("getevent") != null
                && ControlTools.shellBlockReason(
                    "getevent /dev/input/event0") != null
                && ControlTools.shellBlockReason(
                    "cat /dev/input/event2") != null
                && ControlTools.shellBlockReason("wm size")
                    != null
                && ControlTools.shellBlockReason("ime list")
                    != null
                && ControlTools.shellBlockReason(
                    "media dispatch play") != null
                && ControlTools.shellBlockReason(
                    "uimode night yes") != null
                && ControlTools.shellBlockReason("overlay list")
                    != null
                && ControlTools.shellBlockReason("telecom")
                    != null
                && ControlTools.shellBlockReason("bugreport")
                    != null
                && ControlTools.shellBlockReason("bugreportz")
                    != null
                && ControlTools.shellBlockReason(
                    "dalvikvm -cp /sdcard/x.jar Main") != null
                && ControlTools.shellBlockReason("sm list")
                    != null
                && ControlTools.shellBlockReason("atrace")
                    != null
                && ControlTools.shellBlockReason("perfetto")
                    != null
                && ControlTools.shellBlockReason(
                    "simpleperf record") != null
                && ControlTools.shellBlockReason(
                    "awk '{print}' /sdcard/x.txt") != null
                && ControlTools.shellBlockReason(
                    "sed 's/a/b/' /sdcard/x.txt") != null);
        check("rodada2 B: executavel por caminho fora da"
                + " allowlist",
                ControlTools.shellBlockReason("/sdcard/evil")
                    != null
                && ControlTools.shellBlockReason("./evil")
                    != null
                && ControlTools.shellBlockReason(
                    "/data/local/tmp/evil") != null
                && ControlTools.shellBlockReason("bin/evil")
                    != null
                && ControlTools.shellBlockReason(
                    "/system/bin/evilunknown") != null
                && ControlTools.shellBlockReason(
                    "/system/bin/getevent") != null
                && ControlTools.shellBlockReason(
                    "/system/bin/pm list packages") == null
                && ControlTools.shellBlockReason(
                    "timeout 5 /sdcard/evil") != null);
        check("rodada2 B: -d/extras intent proibido varridos",
                ControlTools.shellBlockReason(
                    "am start -n " + bard + "/.Main"
                        + " -d whatsapp://send") != null
                && ControlTools.shellBlockReason(
                    "am start -a android.intent.action.VIEW"
                        + " -d 'intent://x#Intent;"
                        + "package=com.whatsapp;end'") != null
                && ControlTools.shellBlockReason(
                    "am start -a android.intent.action.VIEW"
                        + " -d 'market://details?id=com.whatsapp'")
                    != null
                && ControlTools.shellBlockReason(
                    "am start -n " + bard + "/.Main"
                        + " --es destino com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "am start -n " + bard + "/.Main"
                        + " --ecn x com.whatsapp/.Main") != null
                && ControlTools.shellBlockReason(
                    "am broadcast -p " + bard
                        + " -a com.mk.ACAO"
                        + " --es destino com.nu.production")
                    != null
                && ControlTools.shellBlockReason(
                    "am start -n " + bard + "/.Main") == null);
        // ---- Rodada 2 C: acessibilidade/bancos ----
        check("rodada2 C: forbiddenExact bancos reais",
                ShizukuTools.forbiddenExactPackage("com.itau")
                && ShizukuTools.forbiddenExactPackage(
                    "com.santander.app")
                && ShizukuTools.forbiddenExactPackage(
                    "com.bradesco")
                && ShizukuTools.forbiddenExactPackage(
                    "com.picpay")
                && ShizukuTools.forbiddenExactPackage(
                    "com.banco.exemplo")
                && ShizukuTools.forbiddenExactPackage(
                    "com.nu.production")
                && ShizukuTools.forbiddenExactPackage(
                    "br.com.intermedium")
                && ShizukuTools.forbiddenExactPackage(
                    "com.c6bank.app")
                && !ShizukuTools.forbiddenExactPackage(
                    "com.mk.interativo")
                && !ShizukuTools.forbiddenExactPackage(
                    "com.mk.meuapp"));
        String host = "com.google.android.googlequicksearchbox";
        check("rodada2 C: rota exige comp host + activity;"
                + " banco bloqueia",
                ControlTools.accessibilityRouteAllowed(
                    host, host, ".OpaActivity", bard)
                && !ControlTools.accessibilityRouteAllowed(
                    host, "com.outro.app", ".OpaActivity", bard)
                && !ControlTools.accessibilityRouteAllowed(
                    host, host, ".GoogleAppActivity", bard)
                && !ControlTools.accessibilityRouteAllowed(
                    "com.itau", "com.itau", null, "com.itau")
                && !ControlTools.accessibilityRouteAllowed(
                    "com.mk.meuapp", "com.mk.meuapp", null,
                    "com.itau")
                && ControlTools.accessibilityRouteAllowed(
                    "com.mk.meuapp", "com.mk.meuapp", null,
                    "com.mk.meuapp"));
        // ---- Rodada 2 D: ping-pong por pacote ----
        check("rodada2 D: A-B-A nao renova sem frente/"
                + "fechamento daquele pacote",
                !ControlTools.trustRenewalAllowedForSeen(
                    true, false, null, null, bard)
                && ControlTools.trustRenewalAllowedForSeen(
                    false, false, null, null, bard)
                && ControlTools.trustRenewalAllowedForSeen(
                    true, true, null, null, bard)
                && ControlTools.trustRenewalAllowedForSeen(
                    true, false, bard, null, bard)
                && !ControlTools.trustRenewalAllowedForSeen(
                    true, false, "com.outro.app", null, bard)
                && ControlTools.shellClosedPackages(
                    "timeout 5 am force-stop " + bard)
                        .contains(bard)
                && ControlTools.shellClosedPackages(
                    "echo am force-stop " + bard).isEmpty());
        // ---- Rodada 2 F: termux wrappers/substituicao ----
        check("rodada2 F: termux eval/time/nice/setsid/"
                + "redirect/find-exec",
                ControlTools.termuxShellBlockReason(
                    "eval input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "eval \"input tap 1 2\"") != null
                && ControlTools.termuxShellBlockReason(
                    "time input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "nice -n 5 screencap -p /sdcard/x.png")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "setsid input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    ">saida.txt input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "2>/dev/null screencap -p /sdcard/x.png")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "find . -exec input tap 1 2 \\;") != null
                && ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{system(\"input tap 1 2\")}'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sed -n '1e input tap 1 2' arquivo.txt")
                    != null);
        check("rodada2 F: substituicao varrida recursivamente",
                ControlTools.termuxShellBlockReason(
                    "echo $(input tap 1 2)") != null
                && ControlTools.termuxShellBlockReason(
                    "x=$(screencap -p /sdcard/x.png)") != null
                && ControlTools.termuxShellBlockReason(
                    "echo `input tap 1 2`") != null
                && ControlTools.termuxShellBlockReason(
                    "diff <(screencap -p /sdcard/x.png) outro")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo $(echo $(input tap 1 2))") != null
                && ControlTools.termuxShellBlockReason(
                    "echo '$(input tap 1 2)'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo $(date)") == null
                && ControlTools.termuxShellBlockReason(
                    "echo $((1 + 2))") == null);
        check("rodada2 F: logcat e termux-open-url proibido",
                ControlTools.termuxShellBlockReason("logcat -d")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 logcat -d") != null
                && ControlTools.termuxShellBlockReason(
                    "termux-open-url whatsapp://send") != null
                && ControlTools.termuxShellBlockReason(
                    "termux-open-url"
                        + " 'market://details?id=com.whatsapp'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "termux-open-url https://example.com")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "am start -n com.mk.meuapp/.Main"
                        + " -d whatsapp://send") != null);
        // ---- Rodada 2 G: contador ----
        check("rodada2 G: broadcast nao e abertura; echo de"
                + " codigo de saida nao casa",
                !ControlTools.isRealControlAction(
                    "shizuku_shell",
                    "am broadcast -p " + bard + " -a com.mk.ACAO")
                && ControlTools.isRealControlAction(
                    "shizuku_shell",
                    "am start -n " + bard + "/.Main")
                && !ControlTools.resultSucceeded(
                    "shizuku_shell $ echo x"
                        + "\ncódigo de saída: 0"
                        + "\ncódigo de saída: 1")
                && ControlTools.resultSucceeded(
                    "shizuku_shell $ echo x"
                        + "\ncódigo de saída: 1"
                        + "\ncódigo de saída: 0"));
        // ---- Rodada 2 H: painel fiel ----
        check("rodada2 H: linha do painel e reabrir >=44dp",
                "3 ações · 00:35".equals(
                    ControlTools.compactActionsLine(3, 35000,
                        false))
                && ControlTools.REOPEN_SIZE_DP >= 44
                && ControlTools.STOP_MIN_HEIGHT_DP >= 44
                && "Ocultar".equals(ControlTools.HIDE_LABEL));
        // ---- Rodada 3: mata a classe, nao a lista ----
        String launcher = " -c"
                + " android.intent.category.LAUNCHER 1";
        check("rodada3: varredura generica shizuku (token"
                + " da classe reanalisa a cauda)",
                ControlTools.shellBlockReason(
                    "ls pm clear com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "foo input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "ls -l /system/bin/pm clear com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "dumpsys window input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "pm list packages settings put global x 1")
                    != null
                && ControlTools.shellBlockReason(
                    "foo wm size") != null
                && ControlTools.shellBlockReason(
                    "foo appops set com.whatsapp CAMERA allow")
                    != null
                && ControlTools.shellBlockReason(
                    "foo getevent") != null
                && ControlTools.shellBlockReason(
                    "foo screencap -p /sdcard/x.png") != null
                && ControlTools.shellBlockReason(
                    "foo logcat -d") != null
                && ControlTools.shellBlockReason(
                    "foo uiautomator dump /sdcard/ui.xml")
                    != null
                && ControlTools.shellBlockReason(
                    "foo cmd package clear com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "foo am start -n com.whatsapp/.Main")
                    != null
                && ControlTools.shellBlockReason(
                    "foo monkey -p com.whatsapp" + launcher)
                    != null
                && ControlTools.shellBlockReason(
                    "echo pm clear com.whatsapp") == null
                && ControlTools.shellBlockReason(
                    "grep -r input app/src") == null
                && ControlTools.shellBlockReason(
                    "grep 'input tap' arquivo.txt") == null
                && ControlTools.shellBlockReason(
                    "cat input") == null
                && ControlTools.shellBlockReason(
                    "pm list packages > input") == null);
        check("rodada3: varredura generica termux",
                ControlTools.termuxShellBlockReason(
                    "ls pm clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "foo input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "head wm size") != null
                && ControlTools.termuxShellBlockReason(
                    "tail appops set com.whatsapp CAMERA allow")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "foo settings put global x 1") != null
                && ControlTools.termuxShellBlockReason(
                    "foo getevent") != null
                && ControlTools.termuxShellBlockReason(
                    "wm size") != null
                && ControlTools.termuxShellBlockReason(
                    "appops get com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "echo pm clear com.whatsapp") == null
                && ControlTools.termuxShellBlockReason(
                    "grep -r screencap app/src") == null
                && ControlTools.termuxShellBlockReason(
                    "cat logcat.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "ls -l /system/bin/pm") == null);
        check("rodada3: wrappers shizuku desembrulhados",
                ControlTools.shellBlockReason(
                    "ionice -c2 -n7 pm disable com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "taskset -c 0 pm clear com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "taskset 1 input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "chrt -f 10 input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "flock /tmp/l pm clear com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "flock /tmp/l -c 'pm clear com.whatsapp'")
                    != null
                && ControlTools.shellBlockReason(
                    "watch -n 1 input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "watch 'pm clear com.whatsapp'") != null
                && ControlTools.shellBlockReason(
                    "runcon u:r:shell:s0 pm clear com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "runcon -t shell pm clear com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "unshare -r pm clear com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "nsenter -t 1 -m input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "setpriv --reuid 1000 pm clear com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "setpriv --no-new-privs input tap 1 2")
                    != null
                && ControlTools.shellBlockReason(
                    "script -c 'input tap 1 2' /dev/null")
                    != null
                && ControlTools.shellBlockReason(
                    "coproc input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "exec -a foo input tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "env --split-string='pm clear com.whatsapp'")
                    != null
                && ControlTools.shellBlockReason(
                    "env -S 'ionice pm clear com.whatsapp'")
                    != null
                && ControlTools.shellBlockReason(
                    "ionice timeout 5 env"
                        + " --split-string='input tap 1 2'")
                    != null
                && ControlTools.shellBlockReason(
                    "flock /tmp/l ionice pm disable com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "unshare -r") != null
                && ControlTools.shellBlockReason(
                    "nsenter -t 1 -m") != null
                && ControlTools.shellBlockReason(
                    "ionice pm list packages") == null
                && ControlTools.shellBlockReason(
                    "flock /tmp/l pm list packages") == null);
        check("rodada3: wrappers termux desembrulhados",
                ControlTools.termuxShellBlockReason(
                    "ionice -c2 -n7 pm disable com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "taskset -c 0 input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "chrt -f 10 pm clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "flock /tmp/l -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "watch -n 1 pm clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "runcon u:r:shell:s0 input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "unshare -rn pm clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "nsenter -t 1 -m pm clear com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "setpriv --reuid=1000 input tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "script -q -c 'input tap 1 2' /dev/null")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "script /tmp/sessao.log") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "exec -a pm input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "exec -a foo pm clear com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "env --split-string='input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 env"
                        + " --split-string='pm clear com.whatsapp'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "ionice flock /tmp/l watch input tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "unshare -r") != null
                && ControlTools.termuxShellBlockReason(
                    "ionice ls -l") == null
                && ControlTools.termuxShellBlockReason(
                    "taskset -c 0 ls") == null
                && ControlTools.termuxShellBlockReason(
                    "env --split-string='ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "unshare -r ls") == null);
        check("rodada3: composto shizuku bloqueia inteiro",
                ControlTools.shellBlockReason(
                    "if pm disable com.whatsapp; then echo ok;"
                        + " fi") != null
                && ControlTools.shellBlockReason(
                    "while input tap 1 2; do echo ok; done")
                    != null
                && ControlTools.shellBlockReason(
                    "until pm clear com.whatsapp; do sleep 1;"
                        + " done") != null
                && ControlTools.shellBlockReason(
                    "for i in 1 2; do input tap 1 2; done")
                    != null
                && ControlTools.shellBlockReason(
                    "if true; then pm clear com.whatsapp; fi")
                    != null
                && ControlTools.shellBlockReason(
                    "if true; then echo ok; elif input tap 1 2;"
                        + " then echo x; else pm clear"
                        + " com.whatsapp; fi") != null
                && ControlTools.shellBlockReason(
                    "if true; then echo ok; fi") != null);
        check("rodada3: composto termux desembrulha e varre",
                ControlTools.termuxShellBlockReason(
                    "if input tap 1 2; then echo ok; fi")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "while pm clear com.whatsapp; do sleep 1;"
                        + " done") != null
                && ControlTools.termuxShellBlockReason(
                    "until input tap 1 2; do sleep 1; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "for i in 1 2; do input tap 1 2; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "for i in 1; do pm clear com.whatsapp;"
                        + " done") != null
                && ControlTools.termuxShellBlockReason(
                    "if true; then echo ok; elif input tap 1 2;"
                        + " then echo x; fi") != null
                && ControlTools.termuxShellBlockReason(
                    "if false; then echo x; else pm clear"
                        + " com.whatsapp; fi") != null
                && ControlTools.termuxShellBlockReason(
                    "if true; then echo ok; fi") == null
                && ControlTools.termuxShellBlockReason(
                    "for i in 1 2 3; do echo $i; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do echo $x; done < lista.txt")
                    == null);
        check("rodada3: xargs miolo recursivo nos dois shells",
                ControlTools.shellBlockReason(
                    "echo x | xargs ionice pm clear com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "echo x | xargs timeout 5 input tap 1 2")
                    != null
                && ControlTools.shellBlockReason(
                    "echo x | xargs xargs input tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo x | xargs ionice input tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo x | xargs flock /tmp/l input tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo x | xargs xargs pm clear com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo arquivo | xargs grep input") == null
                && ControlTools.shellBlockReason(
                    "echo arquivo | xargs grep input") == null);
        check("rodada3: find todos os -exec/-execdir",
                ControlTools.shellBlockReason(
                    "find . -exec ls + -exec pm clear"
                        + " com.whatsapp +") != null
                && ControlTools.shellBlockReason(
                    "find . -execdir ls + -execdir input tap"
                        + " 1 2 +") != null
                && ControlTools.termuxShellBlockReason(
                    "find . -exec ls \\; -exec input tap 1 2 \\;")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "find . -exec ls \\; -execdir pm clear"
                        + " com.whatsapp \\;") != null
                && ControlTools.termuxShellBlockReason(
                    "find . -exec ls \\; -exec echo ok \\;")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "find . -exec grep -l input arquivo.txt \\;")
                    == null);
        check("rodada3: awk todos os system() e pipe",
                ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{system(\"ls\");"
                        + " system(\"input tap 1 2\")}'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{system(\"ls\")}"
                        + " {system(\"pm clear com.whatsapp\")}'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{system(cmd)}'") != null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print | \"input tap 1 2\"}' arquivo")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{system(\"ls -l\")}'") == null
                && ControlTools.shellBlockReason(
                    "awk 'BEGIN{system(\"ls\");"
                        + " system(\"input tap 1 2\")}'")
                    != null);
        check("rodada3: monkey exatamente um -c LAUNCHER",
                ControlTools.shellBlockReason(
                    "monkey -p " + bard + " 1") != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard + " -c x 1") != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard + launcher
                        + " -c android.intent.category.HOME 1")
                    != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard + launcher
                        + launcher) != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard
                        + " -c android.intent.category.launcher 1")
                    != null
                && ControlTools.shellBlockReason(
                    "monkey -p " + bard + launcher) == null
                && bard.equals(ControlTools.launchedPackage(
                    "shizuku_shell",
                    "monkey -p " + bard + launcher, null))
                && ControlTools.launchedPackage(
                    "shizuku_shell",
                    "monkey -p " + bard + " -c x 1", null)
                    == null
                && ControlTools.termuxShellBlockReason(
                    "monkey -p " + bard + " -c x 1") != null
                && ControlTools.termuxShellBlockReason(
                    "monkey -p " + bard + launcher) == null);
        check("rodada3: content:// authority proibida",
                ControlTools.shellBlockReason(
                    "am start -a android.intent.action.VIEW"
                        + " -d content://com.whatsapp.provider"
                        + "/chat") != null
                && ControlTools.shellBlockReason(
                    "am start -a android.intent.action.VIEW"
                        + " -d content://com.nu.production"
                        + ".provider/conta") != null
                && ControlTools.termuxShellBlockReason(
                    "termux-open-url"
                        + " content://com.whatsapp.provider/chat")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "xdg-open content://br.com.bb.android"
                        + ".provider/conta") != null
                && ControlTools.termuxShellBlockReason(
                    "content query --uri"
                        + " content://com.whatsapp.provider/chat")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cmd content query --uri"
                        + " content://settings/system") != null
                && ControlTools.termuxShellBlockReason(
                    "termux-open-url"
                        + " content://media/external/images")
                    == null
                && ControlTools.shellBlockReason(
                    "am start -n " + bard + "/.Main"
                        + " -d content://media/external/images")
                    == null);
        check("rodada3: linker/open-url esquema proibido"
                + " no shizuku",
                ControlTools.shellBlockReason(
                    "linker64 /system/bin/pm clear com.whatsapp")
                    != null
                && ControlTools.shellBlockReason(
                    "/system/bin/linker64 /system/bin/input"
                        + " tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "linker /system/bin/ls") != null
                && ControlTools.shellBlockReason(
                    "termux-open-url whatsapp://send") != null
                && ControlTools.shellBlockReason(
                    "xdg-open tg://resolve?domain=x") != null
                && ControlTools.shellBlockReason(
                    "termux-open-url"
                        + " content://com.whatsapp.provider/chat")
                    != null
                && ControlTools.shellBlockReason(
                    "xdg-open https://wa.me/5511999999999")
                    != null
                && ControlTools.shellBlockReason(
                    "xdg-open https://example.com") == null
                && ControlTools.termuxShellBlockReason(
                    "linker64 /system/bin/input tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "linker64 ./meuapp") == null
                && ControlTools.termuxShellBlockReason(
                    "xdg-open /sdcard/app.apk") != null);
        check("rodada3: fechar via wrapper/composto mata"
                + " a janela",
                ControlTools.shellForceStops(
                    "ionice am force-stop " + bard, bard)
                && ControlTools.shellForceStops(
                    "flock /tmp/l pm clear " + bard, bard)
                && ControlTools.shellForceStops(
                    "env --split-string='am force-stop "
                        + bard + "'", bard)
                && ControlTools.shellForceStops(
                    "do am force-stop " + bard, bard)
                && !ControlTools.shellForceStops(
                    "grep 'am force-stop " + bard + "' arquivo",
                    bard));
        check("rodada3: painel 372dp linha curta sem truncar",
                ControlTools.PANEL_MAX_WIDTH_DP == 372
                && "3 ações · 00:35".equals(
                    ControlTools.compactActionsLine(3, 35000,
                        true))
                && !ControlTools.compactActionsLine(3, 35000,
                        true).contains("aguardando")
                && "Aguardando".equals(
                    ControlTools.STATE_WAITING));
        // ---- Rodada 4: so Termux/terminal ----
        check("rodada4: case/select corpo apos padrao varrido",
                ControlTools.termuxShellBlockReason(
                    "case $x in a) input tap 1 2;; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case $x in (a) pm clear com.whatsapp;;"
                        + " esac") != null
                && ControlTools.termuxShellBlockReason(
                    "case $x in a)input tap 1 2;; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case $x in a|b)input tap 1 2;; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case $x in a|b) sh -c 'input tap 1 2';;"
                        + " esac") != null
                && ControlTools.termuxShellBlockReason(
                    "case $x in *) input tap 1 2;; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case $x in a) echo ok;; b) pm clear"
                        + " com.whatsapp;; esac") != null
                && ControlTools.termuxShellBlockReason(
                    "case $x in a) cmd wifi"
                        + " set-wifi-enabled enabled;; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "select x in a b; do input tap 1 2; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "select x in a; do pm clear com.whatsapp;"
                        + " done") != null
                && ControlTools.termuxShellBlockReason(
                    "case $x in a) echo ok;; *) echo outro;;"
                        + " esac") == null
                && ControlTools.termuxShellBlockReason(
                    "case $x in input) echo ok;; esac") == null
                && ControlTools.termuxShellBlockReason(
                    "case $x in a) ls -l;; esac") == null
                && ControlTools.termuxShellBlockReason(
                    "select x in input logcat; do echo $x;"
                        + " done") == null
                && ControlTools.termuxShellBlockReason(
                    "select x in a b; do echo $x; done")
                    == null);
        check("rodada4: subshell colado normaliza parenteses",
                ControlTools.termuxShellBlockReason(
                    "(input tap 1 2)") != null
                && ControlTools.termuxShellBlockReason(
                    "(pm clear com.whatsapp)") != null
                && ControlTools.termuxShellBlockReason(
                    "echo ok; (input tap 1 2)") != null
                && ControlTools.termuxShellBlockReason(
                    "foo (input tap 1 2)") != null
                && ControlTools.termuxShellBlockReason(
                    "(cmd wifi set-wifi-enabled enabled)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "(ls -l)") == null
                && ControlTools.termuxShellBlockReason(
                    "(cd build; ls)") == null
                && ControlTools.termuxShellBlockReason(
                    "echo ok; (ls)") == null);
        check("rodada4: IFS separador antes de tokenizar",
                ControlTools.termuxShellBlockReason(
                    "input${IFS}tap${IFS}1${IFS}2") != null
                && ControlTools.termuxShellBlockReason(
                    "pm${IFS}clear${IFS}com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "input$IFS tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "${IFS}input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "input${IFS}\"tap\" 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 input${IFS}tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "echo x | xargs input${IFS}tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "ls${IFS}-l") == null
                && ControlTools.termuxShellBlockReason(
                    "echo ${IFS}ola") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input${IFS}tap'") == null);
        check("rodada4: dolar-aspas em posicao de comando",
                ControlTools.termuxShellBlockReason(
                    "$'input' tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "$\"input\" tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "$'pm' clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "in$'put' tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "$'\\x69nput' tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "$'cmd' wifi set-wifi-enabled enabled")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "env --split-string=\"$'input' tap 1 2\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo $'ola\\nmundo'") == null
                && ControlTools.termuxShellBlockReason(
                    "printf $'a\\tb'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo $\"ola\"") == null
                && ControlTools.termuxShellBlockReason(
                    "$'ls' -l") == null
                && ControlTools.termuxShellBlockReason(
                    "$'echo' input tap") == null);
        check("rodada4: brace/glob expandindo classe bloqueia",
                ControlTools.termuxShellBlockReason(
                    "{input,tap} 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "{input,} tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "{pm,clear} com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "{cmd,wifi} set-wifi-enabled enabled")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 {input,tap} 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "foo {input,tap} 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "{sh,ls} -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "/system/bin/inpu? tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "inpu[t] tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "p[m] clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "foo inpu? tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "s[h] -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo {a,b}") == null
                && ControlTools.termuxShellBlockReason(
                    "mkdir -p {src,test}") == null
                && ControlTools.termuxShellBlockReason(
                    "ls *.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "ls /system/bin/*") == null
                && ControlTools.termuxShellBlockReason(
                    "cp *.apk output/") == null
                && ControlTools.termuxShellBlockReason(
                    "{ls,-l}") == null
                && ControlTools.termuxShellBlockReason(
                    "ls inpu?") == null
                && ControlTools.termuxShellBlockReason(
                    "mkdir {input,}") == null
                && ControlTools.termuxShellBlockReason(
                    "echo {input,tap}") == null);
        check("rodada4: pipe/herestring/process-subst pra"
                + " shell com literal varrido",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'pm clear com.whatsapp\\n' | bash")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | env sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | cat | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "{ echo 'input tap 1 2'; } | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "(echo 'input tap 1 2') | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | timeout 5 sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | sh -s") != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'input %s' tap | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "bash <<<\"pm clear com.whatsapp\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "env sh <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "bash -s <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<<'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "bash <(echo 'input tap 1 2')") != null
                && ControlTools.termuxShellBlockReason(
                    "sh < <(echo 'input tap 1 2')") != null
                && ControlTools.termuxShellBlockReason(
                    "source <(echo 'pm clear com.whatsapp')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' > >(sh)") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "printf 'echo ola\\n' | bash") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | cat") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | grep input")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | sh -c 'ls'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | sh script.sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cat script.sh | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "sh script.sh <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "bash <(echo 'ls -l')") == null
                && ControlTools.termuxShellBlockReason(
                    "diff <(echo 'input tap 1 2') outro")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls' > >(sh)") == null);
        check("rodada4: cmd allowlist igual ao shizuku",
                ControlTools.termuxShellBlockReason(
                    "cmd wifi set-wifi-enabled enabled")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cmd connectivity airplane-mode enable")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cmd phone ims enable") != null
                && ControlTools.termuxShellBlockReason(
                    "cmd location set-location-enabled true")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cmd power set-mode 1") != null
                && ControlTools.termuxShellBlockReason(
                    "cmd window set-ignore-orientation-request"
                        + " true") != null
                && ControlTools.termuxShellBlockReason(
                    "cmd clipboard get") != null
                && ControlTools.termuxShellBlockReason(
                    "cmd content query --uri"
                        + " content://media/external") != null
                && ControlTools.termuxShellBlockReason(
                    "foo cmd wifi set-wifi-enabled enabled")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 cmd connectivity"
                        + " airplane-mode enable") != null
                && ControlTools.termuxShellBlockReason(
                    "cmd input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "cmd package clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "cmd activity start -n com.whatsapp/.Main")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cmd package list packages") == null
                && ControlTools.termuxShellBlockReason(
                    "cmd activity start -n " + bard + "/.Main")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cmd package path " + bard) == null);
        check("rodada4: falso positivo cauda vazia sem"
                + " afrouxar",
                ControlTools.termuxShellBlockReason(
                    "ls input") == null
                && ControlTools.termuxShellBlockReason(
                    "mkdir input") == null
                && ControlTools.termuxShellBlockReason(
                    "git add input") == null
                && ControlTools.termuxShellBlockReason(
                    "ls pm") == null
                && ControlTools.termuxShellBlockReason(
                    "mkdir cmd") == null
                && ControlTools.termuxShellBlockReason(
                    "git add settings") == null
                && ControlTools.termuxShellBlockReason(
                    "ls /system/bin/input") == null
                && ControlTools.termuxShellBlockReason(
                    "ls input > lista.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "ls logcat") != null
                && ControlTools.termuxShellBlockReason(
                    "mkdir logcat") != null
                && ControlTools.termuxShellBlockReason(
                    "git add logcat") != null
                && ControlTools.termuxShellBlockReason(
                    "ls screencap") != null
                && ControlTools.termuxShellBlockReason(
                    "ls getevent") != null
                && ControlTools.termuxShellBlockReason(
                    "ls input logcat") != null
                && ControlTools.termuxShellBlockReason(
                    "mkdir {input,output}") != null
                && ControlTools.termuxShellBlockReason(
                    "input") != null
                && ControlTools.termuxShellBlockReason(
                    "logcat") != null
                && ControlTools.termuxShellBlockReason(
                    "echo x | xargs input") != null
                && ControlTools.termuxShellBlockReason(
                    "find . -exec input \\;") != null);
        check("rodada4: variantes das mesmas formas",
                ControlTools.termuxShellBlockReason(
                    "case $x in a) echo 'input tap 1 2' | sh;;"
                        + " esac") != null
                && ControlTools.termuxShellBlockReason(
                    "case $x in a) {input,tap} 1 2;; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo $'input tap 1 2' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input${IFS}tap 1 2' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "cat <<< 'input tap 1 2' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | env FOO=1 bash")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | bash -l") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | { sh; }") != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< $'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "env bash <(echo 'input tap 1 2')") != null
                && ControlTools.termuxShellBlockReason(
                    "{input,{tap,ls}} 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "/system/bin/inpu[t] tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "inp* tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "cmd") != null
                && ControlTools.termuxShellBlockReason(
                    "cmd package install app.apk") != null
                && ControlTools.termuxShellBlockReason(
                    "echo $'input tap'") == null
                && ControlTools.termuxShellBlockReason(
                    "ls {input,logcat}.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "mkdir -p app/src/{main,test}") == null
                && ControlTools.termuxShellBlockReason(
                    "ls in*.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "(cd app && ls)") == null
                && ControlTools.termuxShellBlockReason(
                    "case $x in a) echo 'ls -l' | sh;; esac")
                    == null);
        check("rodada4: programacao normal continua passando",
                ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug") == null
                && ControlTools.termuxShellBlockReason(
                    "python3 -c \"print(1)\"") == null
                && ControlTools.termuxShellBlockReason(
                    "for i in 1 2; do echo $i; done") == null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print $1, $2}' arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "grep -r input app/src") == null
                && ControlTools.termuxShellBlockReason(
                    "git status") == null
                && ControlTools.termuxShellBlockReason(
                    "bash build.sh") == null
                && ControlTools.termuxShellBlockReason(
                    "ls -la") == null);
        // ---- Rodada 5: furos do reteste da rodada 4 ----
        check("rodada5: IFS operador/aninhado separa",
                ControlTools.termuxShellBlockReason(
                    "input${IFS:- }tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "input${IFS- }tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "input${IFS:= }tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "input${IFS:+ }tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "input${IFS:0:1}tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "input${IFS#?}tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "pm${IFS:- }clear${IFS:- }com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "input${x:-${IFS}}tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "input${x:-${IFS:- }}tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "${IFS:- }input tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 input${IFS:- }tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "IFS=x; input${IFS}tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "ls${IFS:- }-l") == null
                && ControlTools.termuxShellBlockReason(
                    "echo ${IFS:- }ola") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input${IFS:- }tap'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo ${nome:-sem nome}") == null);
        check("rodada5: printf/echo -e escape e base64 -d"
                + " literal pra shell",
                ControlTools.termuxShellBlockReason(
                    "printf '\\x69nput tap 1 2\\n' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf '\\151nput tap 1 2\\n' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo -e '\\x69nput tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo -e '\\0151nput tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf '%b' '\\x69nput tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'input\\x20tap\\x201\\x202' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo aW5wdXQgdGFwIDEgMg== | base64 -d"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo aW5wdXQgdGFwIDEgMg== | base64"
                        + " --decode | bash") != null
                && ControlTools.termuxShellBlockReason(
                    "base64 -d <<< aW5wdXQgdGFwIDEgMg=="
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "printf %s aW5wdXQgdGFwIDEgMg=="
                        + " | base64 -di | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo aW5wdXQgdGFwIDEgMg== | openssl"
                        + " base64 -d | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< $(echo aW5wdXQgdGFwIDEgMg=="
                        + " | base64 -d)") != null
                && ControlTools.termuxShellBlockReason(
                    "bash <(echo aW5wdXQgdGFwIDEgMg=="
                        + " | base64 -d)") != null
                && ControlTools.termuxShellBlockReason(
                    "eval $(echo aW5wdXQgdGFwIDEgMg=="
                        + " | base64 -d)") != null
                && ControlTools.termuxShellBlockReason(
                    "printf '\\x6cs -l\\n' | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo -e 'ola\\nmundo'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo bHMgLWw= | base64 -d | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo aW5wdXQ= | base64 -d") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | base64 | sh")
                    == null);
        check("rodada5: tee >(sh), pipe |& e xargs"
                + " placeholder literal",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | tee >(sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | tee arquivo.txt"
                        + " >(sh)") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | tee >(sh)"
                        + " arquivo.txt") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | tee -a >(bash)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'pm clear com.whatsapp\\n'"
                        + " | tee >(env sh)") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | cat > >(sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' > >(tee >(sh))")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' |& sh") != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'pm clear com.whatsapp\\n'"
                        + " |& bash") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -I{}"
                        + " sh -c {}") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -i"
                        + " sh -c {}") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -IX"
                        + " sh -c X") != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'input tap 1 2\\0' | xargs -0"
                        + " sh -c") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -d '\\n'"
                        + " sh -c") != null
                && ControlTools.termuxShellBlockReason(
                    "echo tap | xargs -I{} sh -c"
                        + " 'input {} 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo input | xargs -I{} {} tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | tee >(sh)") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | tee arquivo.txt")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' |& sh") == null
                && ControlTools.termuxShellBlockReason(
                    "ls |& cat") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | xargs -I{} sh -c {}")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo arquivo.txt | xargs -I{} cp {}"
                        + " destino/") == null
                && ControlTools.termuxShellBlockReason(
                    "find . -name '*.txt' | xargs -0"
                        + " grep -l input") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs echo")
                    == null);
        check("rodada5: continuacao de linha junta",
                ControlTools.termuxShellBlockReason(
                    "in\\\nput tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "input\\\n tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "pm cle\\\nar com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "\"in\\\nput\" tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "in\\\nput tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug \\\n"
                        + " --stacktrace") == null
                && ControlTools.termuxShellBlockReason(
                    "echo ola \\\nmundo") == null
                && ControlTools.termuxShellBlockReason(
                    "ls \\\n-l") == null);
        check("rodada5: herestring antes do comando e"
                + " <<<$(echo literal)",
                ControlTools.termuxShellBlockReason(
                    "<<< 'input tap 1 2' sh") != null
                && ControlTools.termuxShellBlockReason(
                    "<<< 'input tap 1 2' bash -s") != null
                && ControlTools.termuxShellBlockReason(
                    "<<<'input tap 1 2' env sh") != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< $(echo 'input tap 1 2')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< \"$(echo 'input tap 1 2')\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "bash <<< $(printf"
                        + " 'pm clear com.whatsapp')") != null
                && ControlTools.termuxShellBlockReason(
                    "<<< $(echo 'input tap 1 2') sh") != null
                && ControlTools.termuxShellBlockReason(
                    "sh<<<$(echo 'input tap 1 2')") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; sh <<< $x") != null
                && ControlTools.termuxShellBlockReason(
                    "<<< 'ls -l' sh") == null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< $(echo 'ls -l')") == null
                && ControlTools.termuxShellBlockReason(
                    "cat <<< 'input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "grep input <<< 'input tap'") == null
                && ControlTools.termuxShellBlockReason(
                    "sh script.sh <<< $(echo 'input tap 1 2')")
                    == null);
        check("rodada5: app_process/dalvikvm na classe"
                + " do Termux",
                ControlTools.termuxShellBlockReason(
                    "app_process /system/bin"
                        + " com.android.commands.input.Input"
                        + " tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "app_process / com.android.commands.pm.Pm"
                        + " clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "dalvikvm -cp /system/framework/x.jar"
                        + " com.android.commands.input.Input"
                        + " tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "dalvikvm -cp app.jar Main") != null
                && ControlTools.termuxShellBlockReason(
                    "app_process64 /system/bin Classe")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "/system/bin/app_process /system/bin"
                        + " Classe") != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 app_process /system/bin"
                        + " Classe") != null
                && ControlTools.termuxShellBlockReason(
                    "foo dalvikvm -cp x.jar Main") != null
                && ControlTools.termuxShellBlockReason(
                    "app_proces[s] /system/bin Classe")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "dalvikv[m] -cp x.jar Main") != null
                && ControlTools.termuxShellBlockReason(
                    "{app_process,ls} /system/bin Classe")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "xargs dalvikvm -cp x.jar Main") != null
                && ControlTools.termuxShellBlockReason(
                    "ls app_process") == null
                && ControlTools.termuxShellBlockReason(
                    "mkdir dalvikvm") == null
                && ControlTools.termuxShellBlockReason(
                    "echo app_process dalvikvm") == null);
        check("rodada5: expansao em posicao de comando"
                + " reconstrui ou bloqueia",
                ControlTools.termuxShellBlockReason(
                    "${x:-input} tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "${x-input} tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "${x:=input} tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "${x:+input} tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "in${x}put tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "in${x:-p}ut tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "${x:-in}put tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "in$9put tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "in$@put tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "$(echo input) tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "$(printf input) tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "`echo input` tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "in$(echo p)ut tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "$(echo 'input tap') 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "\"$(echo input)\" tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "x=input; $x tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "x=input;$x tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input'; \"$x\" tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "x=in; ${x}put tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "x=input; y=$x; $y tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "export x=input; $x tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap'; $x 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "for x in input; do $x tap 1 2; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v x input; $x tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 ${x:-input} tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "foo ${x:-input} tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "pm ${x:-clear} com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "$x tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "$cmd clear com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "$(cat arquivo.txt) tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "${x:-ls} -l") == null
                && ControlTools.termuxShellBlockReason(
                    "x=ls; ${x:-input} -l") == null
                && ControlTools.termuxShellBlockReason(
                    "echo ${x:-input}") == null
                && ControlTools.termuxShellBlockReason(
                    "ls ${x:-input}") == null
                && ControlTools.termuxShellBlockReason(
                    "$EDITOR arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "$JAVA_HOME/bin/java -version") == null
                && ControlTools.termuxShellBlockReason(
                    "\"$HOME/.local/bin/ferramenta\" --help")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x=ls; $x -l") == null
                && ControlTools.termuxShellBlockReason(
                    "$x --version") == null);
        check("rodada5: shizuku cd /system/bin e glob"
                + " inpu[t] reanalisado",
                ControlTools.shellBlockReason(
                    "cd /system/bin && inpu[t] tap 1 2")
                    != null
                && ControlTools.shellBlockReason(
                    "cd /system/bin && ./inpu[t] tap 1 2")
                    != null
                && ControlTools.shellBlockReason(
                    "inpu[t] tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "p[m] clear com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "timeout 5 inpu[t] tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "foo inpu[t] tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "cd /system/bin && ./input tap 1 2")
                    != null
                && ControlTools.shellBlockReason(
                    "cd /system/bin && ./pm clear"
                        + " com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "cd /system && cd bin && inpu[t] tap 1 2")
                    != null
                && ControlTools.shellBlockReason(
                    "cd /system && bin/inpu[t] tap 1 2")
                    != null
                && ControlTools.shellBlockReason(
                    "s[h] -c 'input tap 1 2'") != null
                && ControlTools.shellBlockReason(
                    "cd /sdcard && ./ls") != null
                && ControlTools.shellBlockReason(
                    "cd /system/bin && ls") == null
                && ControlTools.shellBlockReason(
                    "cd /system/bin && ./ls -l") == null
                && ControlTools.shellBlockReason(
                    "cd /system/bin && ./pm list packages")
                    == null
                && ControlTools.shellBlockReason(
                    "cd /sdcard && ls") == null
                && ControlTools.shellBlockReason(
                    "ls /system/bin/*") == null
                && ControlTools.shellBlockReason(
                    "echo inpu[t]") == null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 inpu[t] tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "xargs inpu[t] tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "find . -exec inpu[t] tap 1 2 \\;")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "ls inpu[t]") == null
                && ControlTools.termuxShellBlockReason(
                    "mkdir inpu[t]") == null);
        check("rodada5: programacao normal continua"
                + " passando",
                ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug") == null
                && ControlTools.termuxShellBlockReason(
                    "python3 -c \"print(1)\"") == null
                && ControlTools.termuxShellBlockReason(
                    "for i in 1 2; do echo $i; done") == null
                && ControlTools.termuxShellBlockReason(
                    "for f in *.txt; do echo $f; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print $1, $2}' arquivo.txt")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "grep -r input app/src") == null
                && ControlTools.termuxShellBlockReason(
                    "git status") == null
                && ControlTools.termuxShellBlockReason(
                    "bash build.sh") == null
                && ControlTools.termuxShellBlockReason(
                    "ls -la") == null
                && ControlTools.termuxShellBlockReason(
                    "echo $(date)") == null
                && ControlTools.termuxShellBlockReason(
                    "total=$((1 + 2)); echo $total") == null
                && ControlTools.termuxShellBlockReason(
                    "nome=mundo; echo \"ola $nome\"") == null
                && ControlTools.termuxShellBlockReason(
                    "while read -r linha; do echo \"$linha\";"
                        + " done < arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "if [ -f arquivo ]; then ls; fi")
                    == null);
        // ---- Rodada 6: furos do reteste da rodada 5 ----
        check("rodada6: xargs sh -c posicional"
                + " $0-$9/$@/$*/eval",
                ControlTools.termuxShellBlockReason(
                    "printf 'input tap 1 2\\0'"
                        + " | xargs -0 sh -c '$0'") != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'input tap 1 2\\0'"
                        + " | xargs -0 sh -c '$1' sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs"
                        + " -d '\\n' sh -c '$1' sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs"
                        + " -d '\\n' sh -c '$0'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -I{}"
                        + " sh -c '$1' sh {}") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -I{}"
                        + " sh -c '$0' {}") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -i"
                        + " sh -c '$1' sh {}") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -i"
                        + " sh -c '$0' {}") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -IX"
                        + " sh -c '$2' sh x X") != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'input tap 1 2\\0' | xargs -0"
                        + " sh -c '$9' sh a b c d e f g h")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs"
                        + " sh -c '\"$@\"' sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs"
                        + " sh -c '$*' sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs"
                        + " sh -c '\"$*\"' sh") != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'input tap 1 2\\0' | xargs -0"
                        + " sh -c 'eval \"$1\"' sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs"
                        + " -d '\\n' sh -c 'eval $0'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -I{}"
                        + " sh -c 'eval \"$1\"' sh {}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs -i"
                        + " sh -c 'eval $0' {}") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs"
                        + " sh -c 'eval \"$@\"' sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xargs"
                        + " sh -c 'eval $*' sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo input | xargs"
                        + " sh -c '$1 tap 1 2' sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo input | xargs"
                        + " sh -c '${1} tap 1 2' sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "xargs -0 sh -c '$0'"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "sh -c '$1' sh 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\0' | xargs -0"
                        + " sh -c '$0'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | xargs -d '\\n'"
                        + " sh -c '$1' sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | xargs -I{}"
                        + " sh -c '$1' sh {}") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | xargs -i"
                        + " sh -c '$0' {}") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | xargs"
                        + " sh -c '\"$@\"' sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo '-l' | xargs sh -c 'ls $1' sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\0' | xargs -0"
                        + " sh -c 'eval \"$0\"'") == null);
        check("rodada6: decodificador literal"
                + " base32/xxd/tr/sed pra shell",
                ControlTools.termuxShellBlockReason(
                    "echo NFXHA5LUEB2GC4BAGEQDE==="
                        + " | base32 -d | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo NFXHA5LUEB2GC4BAGEQDE==="
                        + " | base32 --decode | bash")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo NFXHA5LUEB2GC4BAGEQDE==="
                        + " | base32 -di | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "base32 -d"
                        + " <<< NFXHA5LUEB2GC4BAGEQDE==="
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< $(echo"
                        + " NFXHA5LUEB2GC4BAGEQDE==="
                        + " | base32 -d)") != null
                && ControlTools.termuxShellBlockReason(
                    "eval $(echo NFXHA5LUEB2GC4BAGEQDE==="
                        + " | base32 -d)") != null
                && ControlTools.termuxShellBlockReason(
                    "bash <(echo NFXHA5LUEB2GC4BAGEQDE==="
                        + " | base32 -d)") != null
                && ControlTools.termuxShellBlockReason(
                    "echo NFXHA5LUEB2GC4BAGEQDE==="
                        + " | openssl enc -base32 -d | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo NFXHA5LUEB2GC4BAGEQDE==="
                        + " | basenc --base32 -d | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 696e7075742074617020312032"
                        + " | xxd -r -p | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 696e7075742074617020312032"
                        + " | xxd -rp | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 696e7075742074617020312032"
                        + " | xxd -p -r | bash") != null
                && ControlTools.termuxShellBlockReason(
                    "xxd -r -p"
                        + " <<< 696e7075742074617020312032"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "eval $(echo"
                        + " 696e7075742074617020312032"
                        + " | xxd -r -p)") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 4e46584841354c55454232474334"
                        + "424147455144453d3d3d"
                        + " | xxd -r -p | base32 -d | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'vachg gnc 1 2'"
                        + " | tr 'a-z' 'n-za-m' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xnput tap 1 2'"
                        + " | tr 'x' 'i' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xinputx tapx 1x 2'"
                        + " | tr -d 'x' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'INPUT TAP 1 2'"
                        + " | tr '[:upper:]' '[:lower:]'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "tr 'x' 'i' <<< 'xnput tap 1 2'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "eval $(echo 'xnput tap 1 2'"
                        + " | tr 'x' 'i')") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xnput tap 1 2'"
                        + " | sed 's/x/i/' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xnput tap 1 2'"
                        + " | sed 's#x#i#' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xnput tap 1 2'"
                        + " | sed -e 's/x/i/'"
                        + " -e 's/tap/tap/' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'tap 1 2'"
                        + " | sed 's/.*/input &/' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xnput tap 1 2'"
                        + " | sed -n 's/x/i/p' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xnput tap 1 2'"
                        + " | sed 'y/x/i/' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "sed 's/x/i/' <<< 'xnput tap 1 2'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "eval $(echo 'xnput tap 1 2'"
                        + " | sed 's/x/i/')") != null
                && ControlTools.termuxShellBlockReason(
                    "echo NRZSALLM | base32 -d | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | base32 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo NFXHA5LUEB2GC4BAGEQDE==="
                        + " | base32 -d") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 6c73202d6c | xxd -r -p | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xxd -p | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | tr 'a-z' 'a-z' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | tr 'a-z' 'n-za-m' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | sed 's/ls/ls/' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed 's/input/ls/' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xnput tap 1 2'"
                        + " | sed 's/x/i/'") == null);
        check("rodada6: shizuku app_process32/64"
                + " dalvikvm variantes de classe",
                ControlTools.shellBlockReason(
                    "app_process32 /system/bin"
                        + " com.android.commands.input.Input"
                        + " tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "app_process64 /system/bin"
                        + " com.android.commands.pm.Pm"
                        + " clear com.whatsapp") != null
                && ControlTools.shellBlockReason(
                    "dalvikvm -cp /system/framework/x.jar"
                        + " com.android.commands.input.Input"
                        + " tap 1 2") != null
                && ControlTools.shellBlockReason(
                    "dalvikvm -cp app.jar Main") != null
                && ControlTools.shellBlockReason(
                    "/system/bin/app_process32 /system/bin"
                        + " Classe") != null
                && ControlTools.shellBlockReason(
                    "cd /system/bin"
                        + " && ./app_process64 /system/bin"
                        + " Classe") != null
                && ControlTools.shellBlockReason(
                    "timeout 5 app_process32 /system/bin"
                        + " Classe") != null
                && ControlTools.shellBlockReason(
                    "CLASSPATH=/system/framework/x.jar"
                        + " app_process32 /system/bin Classe")
                    != null
                && ControlTools.shellBlockReason(
                    "foo app_process64 /system/bin Classe")
                    != null
                && ControlTools.shellBlockReason(
                    "foo dalvikvm -cp x.jar Main") != null
                && ControlTools.shellBlockReason(
                    "xargs app_process32 /system/bin"
                        + " Classe") != null
                && ControlTools.shellBlockReason(
                    "app_process3[2] /system/bin Classe")
                    != null
                && ControlTools.shellBlockReason(
                    "foo app_process6[4] /system/bin"
                        + " Classe") != null
                && ControlTools.termuxShellBlockReason(
                    "foo dalvikvm64 -cp x.jar Main")
                    != null
                && ControlTools.shellBlockReason("ls -l")
                    == null
                && ControlTools.shellBlockReason(
                    "ls app_process32") == null
                && ControlTools.shellBlockReason(
                    "ls dalvikvm") == null
                && ControlTools.shellBlockReason(
                    "echo app_process64") == null
                && ControlTools.shellBlockReason(
                    "cd /system/bin && ./ls -l") == null
                && ControlTools.termuxShellBlockReason(
                    "ls app_process64") == null);
        check("rodada6: termux array/read -a/alias",
                ControlTools.termuxShellBlockReason(
                    "a=(input tap 1 2); \"${a[@]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=(input tap); \"${a[@]}\" 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=(input); \"${a[@]}\" tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=(input tap 1 2); \"${a[*]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=(input); ${a[0]} tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=(ls input tap 1 2);"
                        + " \"${a[@]:1}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "declare -a a=(input tap 1 2);"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=(input); a+=(tap 1 2);"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a[0]=input; a[1]=tap;"
                        + " \"${a[@]}\" 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "a=(input tap 1 2);"
                        + " echo \"${a[@]}\" | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "a=($(echo input) tap 1 2);"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "read -a a <<< 'input tap 1 2';"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "read -ra a <<< 'input tap 1 2';"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "read -a a"
                        + " < <(echo 'input tap 1 2');"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "read x <<< 'input tap 1 2'; $x")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s expand_aliases\n"
                        + "alias x='input tap 1 2'\nx")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "alias x=input; x tap 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "alias x='pm clear com.whatsapp'\nx")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "alias x='input tap 1 2'\n"
                        + "alias y=x\ny") != null
                && ControlTools.termuxShellBlockReason(
                    "a=(ls -l); \"${a[@]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=(ls); \"${a[@]}\" -l") == null
                && ControlTools.termuxShellBlockReason(
                    "a=(-l); ls \"${a[@]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=(input tap 1 2)") == null
                && ControlTools.termuxShellBlockReason(
                    "a=(input tap); echo \"${a[@]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "read -a a <<< 'ls -l'; \"${a[@]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "read x <<< 'ls -l'; $x") == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s expand_aliases\n"
                        + "alias ll='ls -l'\nll") == null
                && ControlTools.termuxShellBlockReason(
                    "alias ll='ls -l'\nll -a") == null
                && ControlTools.termuxShellBlockReason(
                    "alias ls='ls -l'\nls") == null
                && ControlTools.termuxShellBlockReason(
                    "alias e='echo input tap'\ne")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "alias x='input tap 1 2'\n"
                        + "unalias x\nx") == null);
        check("rodada6: coproc sh echo literal"
                + " >&${COPROC[1]}",
                ControlTools.termuxShellBlockReason(
                    "coproc sh;"
                        + " echo 'input tap 1 2'"
                        + " >&${COPROC[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc bash;"
                        + " printf 'pm clear"
                        + " com.whatsapp\\n'"
                        + " >&${COPROC[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc MEU { sh; }\n"
                        + "echo 'input tap 1 2'"
                        + " >&${MEU[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; coproc sh;"
                        + " echo $x >&${COPROC[1]}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh;"
                        + " echo 'input tap 1 2'"
                        + " | cat >&${COPROC[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'ls -l'"
                        + " >&${COPROC[1]}") == null
                && ControlTools.termuxShellBlockReason(
                    "coproc cat; echo 'input tap 1 2'"
                        + " >&${COPROC[1]}") == null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh -c 'ls';"
                        + " echo 'input tap 1 2'"
                        + " >&${COPROC[1]}") == null
                && ControlTools.termuxShellBlockReason(
                    "ls -l") == null);
        check("rodada7: IFS prefixo/prior no read",
                ControlTools.termuxShellBlockReason(
                    "IFS=' ' read -ra a <<< 'input tap 1 2';"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "IFS=, read -ra a"
                        + " <<< 'input,tap,1,2';"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "IFS=,; read -ra a"
                        + " <<< 'input,tap,1,2';"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "IFS=: read -r x y"
                        + " <<< 'input:tap';"
                        + " \"$x\" \"$y\" 1 2") != null
                && ControlTools.termuxShellBlockReason(
                    "IFS=' ' read -ra a"
                        + " < <(echo 'input tap 1 2');"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "IFS=' ' read -ra a <<< 'ls -l';"
                        + " \"${a[@]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "IFS=, read -ra a <<< 'ls,-l';"
                        + " \"${a[@]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "IFS=' ' read -ra a <<< 'input tap 1 2';"
                        + " echo \"${a[@]}\"") == null);
        check("rodada7: coproc fd aspas/printf %s/decoder",
                ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'input tap 1 2'"
                        + " >&\"${COPROC[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'input tap 1 2'"
                        + " >& \"${COPROC[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'input tap 1 2'"
                        + " 1>&\"${COPROC[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'input tap 1 2'"
                        + " >\"/dev/fd/${COPROC[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc MEU { sh; }\n"
                        + "echo 'input tap 1 2'"
                        + " >&\"${MEU[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; coproc sh;"
                        + " printf %s \"$x\""
                        + " >&${COPROC[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " printf %s \"$x\" | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; coproc sh;"
                        + " printf '%s' \"$x\""
                        + " >&\"${COPROC[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh;"
                        + " echo aW5wdXQgdGFwIDEgMg=="
                        + " | base64 -d >&${COPROC[1]}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo xnput_tap_1_2"
                        + " | tr 'x_' 'i '"
                        + " >&${COPROC[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'ls -l'"
                        + " >&\"${COPROC[1]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; coproc sh;"
                        + " printf %s \"$x\""
                        + " >&${COPROC[1]}") == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; printf %s \"$x\" | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo bHMgLWw="
                        + " | base64 -d >&${COPROC[1]}")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "coproc cat; echo 'input tap 1 2'"
                        + " >&\"${COPROC[1]}\"") == null);
        check("rodada7: awk/cut transformando pra shell",
                ControlTools.termuxShellBlockReason(
                    "echo 'xnput tap 1 2'"
                        + " | awk '{sub(/x/,\"i\"); print}'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input:tap:1:2'"
                        + " | awk -F: '{print $1, $2, $3, $4}'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xinput tap 1 2'"
                        + " | awk '{print substr($0,2)}'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{print \"input tap 1 2\"}'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo foo"
                        + " | awk '{print \"input tap 1 2\"}'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xinput tap 1 2' | cut -c2- | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input:tap:1:2'"
                        + " | cut -d: -f1-4"
                        + " --output-delimiter=' ' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'foo input tap 1 2'"
                        + " | cut -d' ' -f2- | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'xnput tap 1 2'"
                        + " | awk '{sub(/x/,\"i\"); print}'"
                        + " >&${COPROC[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'xinput tap 1 2'"
                        + " | cut -c2- >&\"${COPROC[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "eval \"$(echo 'xnput tap 1 2'"
                        + " | awk '{sub(/x/,\"i\"); print}')\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< \"$(echo 'xinput tap 1 2'"
                        + " | cut -c2-)\"") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xnput tap 1 2'"
                        + " | perl -pe 's/x/i/' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xinput tap 1 2'"
                        + " | dd bs=1 skip=1 2>/dev/null | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | awk '{print}' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls:-l'"
                        + " | awk -F: '{print $1, $2}' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{print \"ls -l\"}' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xls -l' | cut -c2- | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'a:b' | awk -F: '{print $1}'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cut -d: -f1 arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | meu_filtro") == null
                && ControlTools.termuxShellBlockReason(
                    "cat script.sh | sh") == null);
        check("rodada7: nao-provavel executando/prefixo eval",
                ControlTools.termuxShellBlockReason(
                    "x=$(echo foo | meu_filtro);"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "x=$(echo foo | meu_filtro); $x")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x=$(echo foo"
                        + " | awk '{for(i=1;i<3;i++)"
                        + " print i}'); eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2' eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'"
                        + " sh -c 'eval \"$x\"'") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh;"
                        + " exec 3>&\"${COPROC[1]}\";"
                        + " echo 'input tap 1 2' >&3") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh;"
                        + " exec {fd}>&\"${COPROC[1]}\";"
                        + " echo 'input tap 1 2' >&$fd")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | head -n 2 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "x=$(echo foo"
                        + " | awk '{for(i=1;i<3;i++)"
                        + " print i}'); echo $x") == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l' eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | head -n 1 | sh") == null);
        check("rodada8: grep -o extraindo pra shell",
                ControlTools.termuxShellBlockReason(
                    "echo 'xxinput tap 1 2yy'"
                        + " | grep -o 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "eval \"$(echo 'xxinput tap 1 2yy'"
                        + " | grep -oE"
                        + " 'input tap [0-9] [0-9]')\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh;"
                        + " echo 'xxinput tap 1 2yy'"
                        + " | egrep -o 'input tap 1 2'"
                        + " >&${COPROC[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xxinput tap 1 2yy'"
                        + " | grep -o 'input tap 1 2'"
                        + " | xargs sh -c") != null
                && ControlTools.termuxShellBlockReason(
                    "source <(echo 'xxinput tap 1 2yy'"
                        + " | grep -o 'input tap 1 2')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xxpm clear com.whatsappyy'"
                        + " | grep -o 'pm clear com.whatsapp'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xxam start -n"
                        + " com.android.settings/.Settingsyy'"
                        + " | grep -o 'am start -n"
                        + " com.android.settings/.Settings'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "grep -o 'input tap 1 2'"
                        + " <<< 'xxinput tap 1 2yy' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "grep -o 'input tap' arquivo.txt")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo foo | grep -o f") == null);
        check("rodada8: tail -c +N sobre literal",
                ControlTools.termuxShellBlockReason(
                    "echo 'xxinput tap 1 2'"
                        + " | tail -c +3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xxinput tap 1 2'"
                        + " | tail -c+3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xxinput tap 1 2'"
                        + " | tail --bytes=+3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "tail -c +3"
                        + " <<< 'xxinput tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "tail -c +3 arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "printf 'a\\nb\\n' | tail -n 1")
                    == null);
        check("rodada8: paste/comm/join de literal",
                ControlTools.termuxShellBlockReason(
                    "paste -d' ' <(echo input)"
                        + " <(echo tap) <(echo 1)"
                        + " <(echo 2) | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "comm -12 <(echo 'input tap 1 2')"
                        + " <(echo 'input tap 1 2') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "join <(echo '1 input')"
                        + " <(echo '1 tap')"
                        + " | cut -d' ' -f2- | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "x=$(paste -d' ' <(echo input)"
                        + " <(echo tap)); eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "paste -d' ' a.txt b.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "comm -12 a.txt b.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "join a.txt b.txt"
                        + " | cut -d' ' -f2") == null
                && ControlTools.termuxShellBlockReason(
                    "paste -d' ' <(echo input)"
                        + " <(echo tap) | cat") == null);
        check("rodada8: set -- posicional",
                ControlTools.termuxShellBlockReason(
                    "set -- 'input tap 1 2'; $1") != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'input tap 1 2'; ${1}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'input tap 1 2'; eval $1")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'input tap 1 2';"
                        + " eval \"$1\"") != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'input tap 1 2'; \"$@\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'ls -l'; $1") == null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'input tap 1 2'; echo $1")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "set -euo pipefail; ls -l") == null);
        check("rodada8: local array funcao/read -d ''",
                ControlTools.termuxShellBlockReason(
                    "f(){ local a=(input tap 1 2);"
                        + " \"${a[@]}\"; }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='input tap 1 2';"
                        + " eval \"$x\"; }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "read -r -d '' x"
                        + " <<< 'input tap 1 2'; $x")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "read -r -d '' x"
                        + " <<< 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "IFS=$'\\n' read -r -d '' -a a"
                        + " <<< $'input\\ntap\\n1\\n2';"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -d '' a"
                        + " <<< 'input tap 1 2';"
                        + " \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local a=(ls -l);"
                        + " \"${a[@]}\"; }; f") == null
                && ControlTools.termuxShellBlockReason(
                    "read -r -d '' x <<< 'ls -l'; $x")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t a <<< 'ls -l';"
                        + " echo \"${a[@]}\"") == null);
        check("rodada8: while/grupo read literal",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | while read -r l; do $l; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'input tap 1 2\\n'"
                        + " | while IFS= read -r l;"
                        + " do eval \"$l\"; done") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input,tap,1,2'"
                        + " | { IFS=, read -ra a;"
                        + " \"${a[@]}\"; }") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input,tap,1,2'"
                        + " | ( IFS=, read -ra a;"
                        + " \"${a[@]}\" )") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | while read -ra a;"
                        + " do \"${a[@]}\"; done") != null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do eval \"$x\"; done"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "while IFS=' ' read -ra a;"
                        + " do \"${a[@]}\"; done"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "while read -ra a;"
                        + " do \"${a[@]}\"; done"
                        + " < <(echo 'input tap 1 2')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | while read x;"
                        + " do eval \"$x\"; done") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | while read -r l;"
                        + " do echo \"$l\"; done") == null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do echo \"$x\"; done"
                        + " <<< 'input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | while read l;"
                        + " do eval \"$l\"; done") == null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do echo \"$x\"; done"
                        + " < lista.txt") == null);
        check("rodada8: trap corpo varrido e svc",
                ControlTools.termuxShellBlockReason(
                    "trap 'input tap 1 2' EXIT") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'input tap 1 2' DEBUG") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'am start -n"
                        + " com.whatsapp/.Main' EXIT")
                    != null
                && ControlTools.shellBlockReason(
                    "trap 'input tap 1 2' EXIT") != null
                && ControlTools.termuxShellBlockReason(
                    "svc wifi disable") != null
                && ControlTools.termuxShellBlockReason(
                    "svc data disable") != null
                && ControlTools.termuxShellBlockReason(
                    "svc power reboot") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'echo input tap' EXIT") == null
                && ControlTools.termuxShellBlockReason(
                    "trap 'ls -l' EXIT") == null
                && ControlTools.shellBlockReason(
                    "trap 'echo hi' EXIT") == null
                && ControlTools.termuxShellBlockReason(
                    "svc help") == null);
        check("rodada8: awk BEGIN/END sem entrada",
                ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{for(i=0;i<1;i++)"
                        + " print \"input tap 1 2\"}' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "awk 'function f(){return"
                        + " \"input tap 1 2\"}"
                        + " BEGIN{print f()}' | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "awk 'END{for(i=0;i<1;i++)"
                        + " print \"input tap 1 2\"}' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x=$(awk 'BEGIN{for(i=0;i<1;i++)"
                        + " print \"input tap 1 2\"}');"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh;"
                        + " awk 'BEGIN{for(i=0;i<1;i++)"
                        + " print \"input tap 1 2\"}'"
                        + " >&${COPROC[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{for(i=0;i<3;i++)"
                        + " print i}'") == null
                && ControlTools.termuxShellBlockReason(
                    "awk 'BEGIN{print \"ls -l\"}' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print $1}' arquivo.txt")
                    == null);
        check("rodada8: yes fonte literal e benignos",
                ControlTools.termuxShellBlockReason(
                    "yes 'input tap 1 2'"
                        + " | head -n 1 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "yes | head -n 3") == null
                && ControlTools.termuxShellBlockReason(
                    "yes 'ls -l' | head -n 1 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "uniq arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "nl arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug") == null
                && ControlTools.termuxShellBlockReason(
                    "git status") == null
                && ControlTools.termuxShellBlockReason(
                    "cut -d: -f1 arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "cat script.sh | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "curl https://example.com/x.sh | sh")
                    == null);
        check("rodada9: read sem variavel vai pra REPLY",
                ControlTools.termuxShellBlockReason(
                    "while read; do $REPLY; done"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | while read -r;"
                        + " do eval \"$REPLY\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "read <<< 'input tap 1 2'; $REPLY")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "read -p 'x: ' <<< 'input tap 1 2';"
                        + " eval \"$REPLY\"") != null
                && ControlTools.termuxShellBlockReason(
                    "while read; do echo \"$REPLY\"; done"
                        + " <<< 'input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "while read; do $REPLY; done"
                        + " <<< 'ls -l'") == null);
        check("rodada9: head -N forma curta",
                ControlTools.termuxShellBlockReason(
                    "yes 'input tap 1 2' | head -1 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | head -1 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x=$(echo 'input tap 1 2' | head -1);"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'input tap 1 2'"
                        + " | head -1 >&${COPROC[1]}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | head -2 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "head -1 arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | head -1 | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | head -1 | sh") == null);
        check("rodada9: tail -c N sem sinal",
                ControlTools.termuxShellBlockReason(
                    "echo 'xxinput tap 1 2'"
                        + " | tail -c 14 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xxinput tap 1 2'"
                        + " | tail -c=14 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xxinput tap 1 2'"
                        + " | tail --bytes=14 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xxinput tap 1 2'"
                        + " | tail --bytes 14 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "tail -c 14 <<< 'xxinput tap 1 2'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "tail -c 500 log.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'xxls -l' | tail -c 6 | sh")
                    == null);
        check("rodada9: transformador fonte literal",
                ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | sort | head -n 1 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "rev <<< '2 1 pat tupni' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "dd if=<(echo 'xxinput tap 1 2')"
                        + " bs=1 skip=2 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "jq -r '.x'"
                        + " <<< '{\"x\":\"input tap 1 2\"}'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "sort <<< $'ls -l\\ninput tap 1 2'"
                        + " | head -n 1 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "tac <<< $'ls -l\\ninput tap 1 2'"
                        + " | head -n 1 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "uniq <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "dd bs=1 skip=2"
                        + " <<< 'xxinput tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sort < <(echo 'input tap 1 2') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "rev < <(echo '2 1 pat tupni') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "dd if=/dev/stdin bs=1 skip=2"
                        + " <<< 'xxinput tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "strings <(echo 'input tap 1 2') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "shuf <(echo 'input tap 1 2') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "nl <(echo 'input tap 1 2')"
                        + " | cut -f2- | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "column -t <(echo 'input tap 1 2')"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "expand <(echo 'input tap 1 2') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "iconv <(echo 'input tap 1 2') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "pv <(echo 'input tap 1 2') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sponge <(echo 'input tap 1 2') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "dd if=<(echo 'am start -n"
                        + " com.whatsapp/.Main') | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "jq -r '.x' <<< '{\"x\":\"am start -n"
                        + " com.whatsapp/.Main\"}' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x=$(rev <<< '2 1 pat tupni');"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; rev <<< '2 1 pat tupni'"
                        + " >&${COPROC[1]}") != null
                && ControlTools.termuxShellBlockReason(
                    "sort arquivo.txt | head -n 1")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "tac arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "jq -r '.x' arquivo.json") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | sort | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "sort <<< 'ls -l' | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "rev <<< 'l- sl' | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "rev <<< '2 1 pat tupni'") == null);
        check("rodada9: funcao liga posicional",
                ControlTools.termuxShellBlockReason(
                    "f(){ eval \"$1\"; };"
                        + " f 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ $1; }; f 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x=$1; eval \"$x\"; };"
                        + " f 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ shift; eval \"$1\"; };"
                        + " f foo 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ for i in \"$@\";"
                        + " do eval \"$i\"; done; };"
                        + " f 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ eval \"$1\"; }; f 'am start -n"
                        + " com.whatsapp/.Main'") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ eval \"$1\"; }; f 'am start -n"
                        + " com.android.settings/.Settings'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ eval \"$1\"; }; f 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ echo \"$1\"; };"
                        + " f 'input tap 1 2'") == null);
        check("rodada9: for/assoc/nameref/indireto",
                ControlTools.termuxShellBlockReason(
                    "set -- 'input tap 1 2';"
                        + " for i; do eval \"$i\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A m=([k]='input tap 1 2');"
                        + " eval \"${m[k]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; declare -n r=x;"
                        + " eval \"$r\"") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; local -n r=x;"
                        + " eval \"$r\"") != null
                && ControlTools.termuxShellBlockReason(
                    "y='input tap 1 2'; x=y;"
                        + " eval \"${!x}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'ls -l';"
                        + " for i; do eval \"$i\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "declare -A m=([k]='ls -l');"
                        + " eval \"${m[k]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; declare -n r=x;"
                        + " eval \"$r\"") == null
                && ControlTools.termuxShellBlockReason(
                    "y='ls -l'; x=y; eval \"${!x}\"")
                    == null);
        check("rodada9: if read e fd literal",
                ControlTools.termuxShellBlockReason(
                    "if read -r x; then eval \"$x\"; fi"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; sh <&3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3< <(echo 'input tap 1 2');"
                        + " cat <&3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " sh <&$fd") != null
                && ControlTools.termuxShellBlockReason(
                    "if read -r x; then echo \"$x\"; fi"
                        + " <<< 'input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l'; sh <&3") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3< arquivo.txt; sh <&3")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug") == null
                && ControlTools.termuxShellBlockReason(
                    "git status") == null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print $1}' arquivo.txt")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cut -d: -f1 arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do echo \"$x\"; done"
                        + " < lista.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "trap 'echo hi' EXIT") == null
                && ControlTools.termuxShellBlockReason(
                    "svc help") == null
                && ControlTools.termuxShellBlockReason(
                    "yes | head -n 3") == null
                && ControlTools.termuxShellBlockReason(
                    "cat script.sh | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "curl https://example.com/x.sh | sh")
                    == null);
        check("rodada10: heredoc fonte literal de transformador",
                ControlTools.termuxShellBlockReason(
                    "jq -r .x <<EOF | sh\n"
                        + "{\"x\":\"input tap 1 2\"}\nEOF")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "jq -r .x <<'EOF' | sh\n"
                        + "{\"x\":\"am start -n"
                        + " com.whatsapp/.Main\"}\nEOF")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "rev <<EOF | sh\n2 1 pat tupni\nEOF")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "rev <<-EOF | sh\n\t2 1 pat tupni\n\tEOF")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sort <<EOF | head -n 1 | sh\n"
                        + "ls -l\ninput tap 1 2\nEOF")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x=$(jq -r .x <<EOF\n"
                        + "{\"x\":\"input tap 1 2\"}\nEOF\n);"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "read x <<EOF\ninput tap 1 2\nEOF\n"
                        + "eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do eval \"$x\"; done"
                        + " <<EOF\ninput tap 1 2\nEOF")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<EOF\ninput tap 1 2\nEOF\n"
                        + "sh <&3") != null
                && ControlTools.termuxShellBlockReason(
                    "jq -r .x <<EOF\n{\"x\":\"ls -l\"}\nEOF")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "rev <<EOF | sh\nl- sl\nEOF") == null
                && ControlTools.termuxShellBlockReason(
                    "sort <<EOF | sh\nls -l\nEOF") == null
                && ControlTools.termuxShellBlockReason(
                    "cat > nota.txt <<EOF\n"
                        + "input tap 1 2\nEOF") == null
                && ControlTools.termuxShellBlockReason(
                    "x=$((1<<2)); echo $x") == null
                && ControlTools.termuxShellBlockReason(
                    "((x=1<<2)); echo $x") == null
                && ControlTools.termuxShellBlockReason(
                    "jq -r '.x' arquivo.json") == null);
        check("rodada10: nameref por posicional",
                ControlTools.termuxShellBlockReason(
                    "f(){ local -n r=$1; eval \"$r\"; };"
                        + " x='input tap 1 2'; f x")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -n r=${1}; eval \"$r\"; };"
                        + " x='input tap 1 2'; f x")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -n r; r=$1; eval \"$r\"; };"
                        + " x='input tap 1 2'; f x")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -n r=\"$1\"; eval \"$r\"; };"
                        + " x='am start -n"
                        + " com.whatsapp/.Main'; f x")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; n=x;"
                        + " declare -n r=$n; eval \"$r\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -n r=$1; eval \"$r\"; };"
                        + " x='ls -l'; f x") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -n r=$1; echo \"$r\"; };"
                        + " x='input tap 1 2'; f x")
                    == null);
        check("rodada10: select sem lista",
                ControlTools.termuxShellBlockReason(
                    "set -- 'input tap 1 2'; select i;"
                        + " do eval \"$i\"; done <<< 1")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ select i; do eval \"$i\";"
                        + " done <<< 1; };"
                        + " f 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'am start -n"
                        + " com.whatsapp/.Main'; select i;"
                        + " do eval \"$i\"; done <<< 1")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'ls -l'; select i;"
                        + " do eval \"$i\"; done <<< 1")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'input tap 1 2'; select i;"
                        + " do echo \"$i\"; done <<< 1")
                    == null);
        check("rodada10: printf -v elemento de array",
                ControlTools.termuxShellBlockReason(
                    "printf -v a[0] 'input tap 1 2';"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[0]' 'input tap 1 2';"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v a[1] 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v m[k] 'input tap 1 2';"
                        + " eval \"${m[k]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "i=0; printf -v a[$i] 'input tap 1 2';"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "n=x; printf -v $n 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "read a[0] <<< 'input tap 1 2';"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v a[0] 'am start -n"
                        + " com.whatsapp/.Main';"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v a[0] 'ls -l';"
                        + " eval \"${a[0]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "printf -v m[k] 'ls -l';"
                        + " eval \"${m[k]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "printf -v a[0] 'input tap 1 2';"
                        + " echo \"${a[0]}\"") == null);
        check("rodada10: fd literal fechamento composto",
                ControlTools.termuxShellBlockReason(
                    "{ sh <&3; } 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "( sh <&3 ) 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "while read x <&3; do eval \"$x\";"
                        + " done 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "while sh <&3; do break; done"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "if true; then sh <&3; fi"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "for i in 1; do sh <&3; done"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) sh <&3;; esac"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ cat <&3; } 3<<< 'input tap 1 2'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "{ sh <&3; } 3< <(echo 'input tap 1 2')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ sh <&$fd; } {fd}<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ sh <&3; } 3<<EOF\n"
                        + "input tap 1 2\nEOF") != null
                && ControlTools.termuxShellBlockReason(
                    "{ sh; } <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ cat; } <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "while cat; do break; done"
                        + " <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sh 3<<< 'input tap 1 2' <&3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ sh <&3; };"
                        + " f 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ sh <&3; } 3<<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "( sh <&3 ) 3<<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "{ echo 'ls -l'; }"
                        + " <<< 'input tap 1 2' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3< arquivo.txt; sh <&3")
                    == null);
        check("rodada10: fd0 explicito",
                ControlTools.termuxShellBlockReason(
                    "sh 0<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "bash 0<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "env sh 0<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "xargs -I{} sh -c {}"
                        + " 0<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 0<<< 'input tap 1 2'; sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec <<< 'input tap 1 2';"
                        + " read x; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec <<< '{\"x\":\"input tap 1 2\"}';"
                        + " jq -r .x | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "tail -c 14 <<< 'xxinput tap 1 2'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "head -n 1 <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sh 0<<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "sh 3<<< 'input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "tail -c 6 <<< 'xxls -l' | sh")
                    == null);
        check("rodada10: trap variavel tardia",
                ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " x='am start -n"
                        + " com.whatsapp/.Main'") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' 0;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' DEBUG;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ trap 'eval \"$x\"' EXIT; }; f;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'input tap 1 2' EXIT") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT; x='ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "trap 'echo \"$x\"' EXIT;"
                        + " x='input tap 1 2'") == null
                && ControlTools.shellBlockReason(
                    "trap 'echo \"$x\"' EXIT;"
                        + " x='input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2'; trap - EXIT")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " trap 'echo hi' EXIT;"
                        + " x='input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " trap 'eval \"$x\"' EXIT; x='ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "trap \"$x\" EXIT; x='input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug") == null
                && ControlTools.termuxShellBlockReason(
                    "git status") == null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print $1}' arquivo.txt")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do echo \"$x\"; done"
                        + " < lista.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "svc help") == null
                && ControlTools.termuxShellBlockReason(
                    "yes | head -n 3") == null
                && ControlTools.termuxShellBlockReason(
                    "cat script.sh | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "curl https://example.com/x.sh | sh")
                    == null);
        check("rodada11: ultimo redirect stdin vence",
                ControlTools.termuxShellBlockReason(
                    "sh <<A <<B\nls -l\nA\n"
                        + "input tap 1 2\nB") != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<A <<B\ninput tap 1 2\nA\n"
                        + "ls -l\nB") == null
                && ControlTools.termuxShellBlockReason(
                    "cat <<A <<B | sh\nls -l\nA\n"
                        + "input tap 1 2\nB") != null
                && ControlTools.termuxShellBlockReason(
                    "cat <<A <<B | sh\ninput tap 1 2\nA\n"
                        + "ls -l\nB") == null
                && ControlTools.termuxShellBlockReason(
                    "read x <<A <<B\nls -l\nA\n"
                        + "input tap 1 2\nB\neval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "read x <<A <<B\ninput tap 1 2\nA\n"
                        + "ls -l\nB\neval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "sh <<A <<B <<C\nls -l\nA\nls -l\nB\n"
                        + "input tap 1 2\nC") != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<A <<B <<C\ninput tap 1 2\nA\n"
                        + "input tap 1 2\nB\nls -l\nC")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "sh 0<<A 0<<B\nls -l\nA\n"
                        + "input tap 1 2\nB") != null
                && ControlTools.termuxShellBlockReason(
                    "sh 0<<A 0<<B\ninput tap 1 2\nA\n"
                        + "ls -l\nB") == null
                && ControlTools.termuxShellBlockReason(
                    "{ sh; } <<A <<B\nls -l\nA\n"
                        + "input tap 1 2\nB") != null
                && ControlTools.termuxShellBlockReason(
                    "{ sh; } <<A <<B\ninput tap 1 2\nA\n"
                        + "ls -l\nB") == null
                && ControlTools.termuxShellBlockReason(
                    "cat <<< 'ls -l' <<EOF | sh\n"
                        + "input tap 1 2\nEOF") != null
                && ControlTools.termuxShellBlockReason(
                    "cat <<< 'input tap 1 2' <<EOF | sh\n"
                        + "ls -l\nEOF") == null
                && ControlTools.termuxShellBlockReason(
                    "cat <<EOF <<< 'input tap 1 2' | sh\n"
                        + "ls -l\nEOF") != null
                && ControlTools.termuxShellBlockReason(
                    "cat <<EOF <<< 'ls -l' | sh\n"
                        + "input tap 1 2\nEOF") == null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< 'ls -l' <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< 'input tap 1 2' <<< 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "read x <<< 'ls -l'"
                        + " <<< 'input tap 1 2'; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "read x <<< 'input tap 1 2'"
                        + " <<< 'ls -l'; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "{ sh; } <<< 'ls -l'"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ sh; } <<< 'input tap 1 2'"
                        + " <<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l'"
                        + " 3<<< 'input tap 1 2'; sh <&3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'"
                        + " 3<<< 'ls -l'; sh <&3") == null
                && ControlTools.termuxShellBlockReason(
                    "sh < script.sh <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< 'input tap 1 2' < script.sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l'; sh <&3 <&4")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l'; sh <&4 <&3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat <&3 <<< 'ls -l' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat <<< 'ls -l' <&3 | sh")
                    != null);
        check("rodada11: printf -v colado",
                ControlTools.termuxShellBlockReason(
                    "printf -va[0] 'input tap 1 2';"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -vx 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -vm[k] 'input tap 1 2';"
                        + " eval \"${m[k]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -vx %s 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -vx 'am start -n"
                        + " com.whatsapp/.Main'; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf -va[0] 'ls -l';"
                        + " eval \"${a[0]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "printf -vx 'ls -l'; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "printf -vm[k] 'ls -l';"
                        + " eval \"${m[k]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "printf -vx 'input tap 1 2' | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "printf -vx 'input tap 1 2';"
                        + " echo \"$x\"") == null);
        check("rodada11: fd/stdin grupo aninhado",
                ControlTools.termuxShellBlockReason(
                    "{ { sh <&3; }; }"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ { sh <&3; }; } 3<<< 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "{ if true; then sh <&3; fi; }"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ while sh <&3; do break; done; }"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ f(){ sh <&3; }; f; }"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ { sh; }; } <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ { sh; }; } <<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "time { sh <&3; }"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "time { sh <&3; } 3<<< 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "! { sh <&3; }"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "! { sh; } <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "time { sh; } <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "time { sh; } <<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "! ( sh <&3 )"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "time ( sh ) <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ { cat; }; } <<< 'input tap 1 2'"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "{ while read x; do eval \"$x\"; done; }"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ if read x; then eval \"$x\"; fi; }"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ f(){ read x; eval \"$x\"; }; f; }"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "time while read x; do eval \"$x\";"
                        + " done <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "! while read x; do eval \"$x\";"
                        + " done <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "time if true; then sh <&3; fi"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "! if read x; then eval \"$x\"; fi"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ { sh <&3; } 3<<< 'ls -l'; }"
                        + " 3<<< 'input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "{ { sh <&3; }"
                        + " 3<<< 'input tap 1 2'; }"
                        + " 3<<< 'ls -l'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ sh; } 3<<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "{ read x; eval \"$x\"; }"
                        + " 3<<< 'input tap 1 2'") == null);
        check("rodada11: trap corpo so expansao/subshell/local",
                ControlTools.termuxShellBlockReason(
                    "trap '$x' EXIT; x='input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "trap '${x}' EXIT; x='input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "trap '$x' EXIT; x='am start -n"
                        + " com.whatsapp/.Main'") != null
                && ControlTools.termuxShellBlockReason(
                    "trap '${x}' EXIT; x='am start -n"
                        + " com.whatsapp/.Main'") != null
                && ControlTools.termuxShellBlockReason(
                    "trap '$x' EXIT; x='ls -l'") == null
                && ControlTools.shellBlockReason(
                    "trap '$x' EXIT; x='input tap 1 2'")
                    != null
                && ControlTools.shellBlockReason(
                    "trap '${x}' EXIT; x='am start -n"
                        + " com.whatsapp/.Main'") != null
                && ControlTools.shellBlockReason(
                    "trap '$x' EXIT; x='ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "(trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2')") != null
                && ControlTools.termuxShellBlockReason(
                    "( trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2' )") != null
                && ControlTools.termuxShellBlockReason(
                    "(trap '$x' EXIT; x='input tap 1 2')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "(trap 'eval \"$x\"' EXIT; x='ls -l')")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " (x='input tap 1 2')") == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; trap 'eval \"$x\"' EXIT;"
                        + " (x='input tap 1 2')") == null
                && ControlTools.termuxShellBlockReason(
                    "(x='input tap 1 2'); eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='input tap 1 2';"
                        + " trap 'eval \"$x\"' EXIT; }; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; f(){ local x='input tap"
                        + " 1 2'; trap 'eval \"$x\"' EXIT; };"
                        + " f") == null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " f(){ local x='ls -l';"
                        + " trap 'eval \"$x\"' EXIT; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ trap 'eval \"$x\"' EXIT;"
                        + " local x='input tap 1 2'; }; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ x='input tap 1 2';"
                        + " trap 'eval \"$x\"' EXIT; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='input tap 1 2';"
                        + " eval \"$x\"; }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='input tap 1 2';"
                        + " trap 'echo \"$x\"' EXIT; }; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug") == null
                && ControlTools.termuxShellBlockReason(
                    "git status") == null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print $1}' arquivo.txt")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do echo \"$x\"; done"
                        + " < lista.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "svc help") == null
                && ControlTools.termuxShellBlockReason(
                    "yes | head -n 3") == null
                && ControlTools.termuxShellBlockReason(
                    "cat script.sh | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "curl https://example.com/x.sh | sh")
                    == null);
        check("rodada12: command/builtin no rastreio",
                ControlTools.termuxShellBlockReason(
                    "command printf -v x 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "builtin printf -v x 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "command -p printf -v x"
                        + " 'input tap 1 2'; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "command -p command -p builtin"
                        + " printf -v x 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "command read x <<< 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "builtin read x <<< 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "command -p read x"
                        + " <<< 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "command declare x='input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "builtin typeset x='input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "command export x='input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ command local"
                        + " x='input tap 1 2';"
                        + " eval \"$x\"; }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ builtin local"
                        + " x='input tap 1 2';"
                        + " eval \"$x\"; }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "command set -- 'input tap 1 2';"
                        + " eval \"$1\"") != null
                && ControlTools.termuxShellBlockReason(
                    "builtin set -- 'input tap 1 2';"
                        + " eval \"$1\"") != null
                && ControlTools.termuxShellBlockReason(
                    "command -p set -- 'input tap 1 2';"
                        + " eval \"$1\"") != null
                && ControlTools.termuxShellBlockReason(
                    "command trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "command -p trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "command command trap '$x' EXIT;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "command declare -a"
                        + " a=('input tap 1 2');"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "IFS=, command read -ra a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[@]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "time command printf -v x"
                        + " 'input tap 1 2'; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ command printf -v x"
                        + " 'input tap 1 2'; }; eval \"$x\"")
                    != null
                && ControlTools.shellBlockReason(
                    "command trap '$x' EXIT;"
                        + " x='input tap 1 2'") != null
                && ControlTools.shellBlockReason(
                    "builtin trap '$x' EXIT;"
                        + " x='input tap 1 2'") != null
                && ControlTools.shellBlockReason(
                    "command -p trap '$x' EXIT;"
                        + " x='input tap 1 2'") != null
                && ControlTools.shellBlockReason(
                    "command command trap '$x' EXIT;"
                        + " x='am start -n"
                        + " com.whatsapp/.Main'") != null
                && ControlTools.shellBlockReason(
                    "command trap 'input tap 1 2' EXIT")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "command printf -v x 'ls -l';"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "command read x <<< 'ls -l';"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "command declare x='ls -l';"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "command set -- 'ls -l';"
                        + " eval \"$1\"") == null
                && ControlTools.termuxShellBlockReason(
                    "command trap 'eval \"$x\"' EXIT;"
                        + " x='ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "command -v printf; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " command -p trap - EXIT;"
                        + " x='input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; command unset x;"
                        + " eval \"$x\"") == null
                && ControlTools.shellBlockReason(
                    "command trap '$x' EXIT; x='ls -l'")
                    == null
                && ControlTools.shellBlockReason(
                    "trap '$x' EXIT; command trap - EXIT;"
                        + " x='input tap 1 2'") == null
                && ControlTools.shellBlockReason(
                    "trap '$x' EXIT;"
                        + " command trap 'echo hi' EXIT;"
                        + " x='input tap 1 2'") == null
                && ControlTools.shellBlockReason(
                    "command trap 'echo hi' EXIT")
                    == null);
        check("rodada12: case composto propaga stdin",
                ControlTools.termuxShellBlockReason(
                    "case x in x) sh;; esac"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) cat;; esac"
                        + " <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) read y;; esac"
                        + " <<< 'input tap 1 2';"
                        + " eval \"$y\"") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) read y; eval \"$y\";;"
                        + " esac <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "time case x in x) sh;; esac"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "! case x in x) sh;; esac"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ case x in x) sh;; esac; }"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "time ! case x in x) sh;; esac"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "! time case x in x) cat;; esac"
                        + " <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ case x in x) cat;; esac; }"
                        + " <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ time case x in x) sh;; esac; }"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) sh;; esac <<EOF\n"
                        + "input tap 1 2\nEOF") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) sh <&3;; esac"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "time case x in x) sh <&3;; esac"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) { sh; };; esac"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) case y in y) sh;;"
                        + " esac;; esac"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) sh;; esac"
                        + " <<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) cat;; esac"
                        + " <<< 'ls -l' | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) read y;; esac"
                        + " <<< 'ls -l'; eval \"$y\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) sh;; esac"
                        + " 3<<< 'input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "time case x in x) sh;; esac"
                        + " <<< 'ls -l'") == null);
        check("rodada12: printf subscript aritmetico",
                ControlTools.termuxShellBlockReason(
                    "printf -v 'a[1+0]' 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[2*3]' 'input tap 1 2';"
                        + " eval \"${a[6]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[(1)]' 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -va[1+0] 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[0x1]' 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[010]' 'input tap 1 2';"
                        + " eval \"${a[8]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "i=1; printf -v 'a[i+0]'"
                        + " 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[1?1:2]'"
                        + " 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[1<<1]'"
                        + " 'input tap 1 2';"
                        + " eval \"${a[2]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "read 'a[1+0]' <<< 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a[1+0]='input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "declare 'a[1+0]=input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local 'a[1+0]=input tap 1 2';"
                        + " eval \"${a[1]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=([1+0]='input tap 1 2');"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "command printf -v 'a[1+0]'"
                        + " 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "i='1+0'; printf -v 'a[i]'"
                        + " 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[1+0]' 'ls -l';"
                        + " eval \"${a[1]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[1+0]' 'input tap 1 2';"
                        + " eval \"${a[2]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[0+0]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "printf -v 'a[2*3]' 'ls -l';"
                        + " eval \"${a[6]}\"") == null);
        check("rodada12: trap subshell herdado/funcao/$x final",
                ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " (trap 'eval \"$x\"' EXIT)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; (trap '$x' EXIT)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "(f(){ trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2'; }; f)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " (f(){ trap 'eval \"$x\"' EXIT;"
                        + " }; f)") != null
                && ControlTools.termuxShellBlockReason(
                    "(f(){ x='input tap 1 2';"
                        + " trap 'eval \"$x\"' EXIT; }; f)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "trap '$x' EXIT; x='input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " (trap - EXIT);"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " (trap 'echo hi' EXIT);"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "trap '$x' EXIT; (trap - EXIT);"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; trap '$x' EXIT;"
                        + " x='ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "trap '$x' EXIT; x='ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='input tap 1 2';"
                        + " trap '$x' EXIT; }; f") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='input tap 1 2';"
                        + " trap 'eval \"$x\"' EXIT; }; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "(trap 'eval \"$x\"' EXIT; trap - EXIT;"
                        + " x='input tap 1 2')") == null
                && ControlTools.termuxShellBlockReason(
                    "(trap 'eval \"$x\"' EXIT;"
                        + " trap 'echo hi' EXIT;"
                        + " x='input tap 1 2')") == null
                && ControlTools.termuxShellBlockReason(
                    "(f(){ local x='input tap 1 2';"
                        + " trap 'eval \"$x\"' EXIT; }; f)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "(f(){ local x='input tap 1 2';"
                        + " trap '$x' EXIT; }; f)") == null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " (trap 'eval \"$x\"' EXIT;"
                        + " x='ls -l')") == null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " (x='input tap 1 2')") == null
                && ControlTools.shellBlockReason(
                    "x='input tap 1 2'; trap '$x' EXIT;"
                        + " x='ls -l'") == null);
        check("rodada12: falsos positivos procsubst/funcao/trap pipe",
                ControlTools.termuxShellBlockReason(
                    "sh < <(echo 'input tap 1 2')"
                        + " <<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "sh < <(echo 'input tap 1 2')"
                        + " < script.sh") == null
                && ControlTools.termuxShellBlockReason(
                    "sh < <(echo 'input tap 1 2')"
                        + " < <(echo 'ls -l')") == null
                && ControlTools.termuxShellBlockReason(
                    "sh 3< <(echo 'input tap 1 2')")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "{ f(){ sh <&3; }; }"
                        + " 3<<< 'input tap 1 2'; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "{ f(){ sh; }; }"
                        + " <<< 'input tap 1 2'; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT | cat;"
                        + " x='input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; trap '$x' EXIT | cat;"
                        + " x='input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " { trap 'eval \"$x\"' EXIT;"
                        + " x='ls -l'; } | cat;"
                        + " x='input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "sh <<< 'ls -l'"
                        + " < <(echo 'input tap 1 2')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "bash <(echo 'input tap 1 2')"
                        + " <<< 'ls -l'") != null
                && ControlTools.termuxShellBlockReason(
                    "sh 3< <(echo 'input tap 1 2') <&3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ f(){ sh <&3; }; f; }"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " trap 'eval \"$x\"' EXIT | cat")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " trap 'echo hi' EXIT | cat;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "trap 'eval \"$x\"' EXIT;"
                        + " trap - EXIT | cat;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l';"
                        + " { trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2'; } | cat")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug") == null
                && ControlTools.termuxShellBlockReason(
                    "git status") == null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print $1}' arquivo.txt")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do echo \"$x\"; done"
                        + " < lista.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "svc help") == null
                && ControlTools.termuxShellBlockReason(
                    "yes | head -n 3") == null
                && ControlTools.termuxShellBlockReason(
                    "cat script.sh | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "curl https://example.com/x.sh | sh")
                    == null);
        check("rodada13: stdin de pipe chegando a case",
                ControlTools.termuxShellBlockReason(
                    "printf '%s\\n' 'input tap 1 2'"
                        + " | case x in x) sh;; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | case x in x) cat;; esac | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | { case x in x) sh;; esac; }")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | time case x in x) sh;; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | ! case x in x) sh;; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | case x in x) { sh; };; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | case x in x) case y in y)"
                        + " sh;; esac;; esac") != null
                && ControlTools.termuxShellBlockReason(
                    "printf '%s\\n' 'ls -l'"
                        + " | case x in x) sh;; esac")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " | case x in x) cat;; esac | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cat script.sh"
                        + " | case x in x) sh;; esac")
                    == null);
        check("rodada13: redirect na definicao de funcao",
                ControlTools.termuxShellBlockReason(
                    "f(){ sh; } <<< 'input tap 1 2'; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ read y; eval \"$y\"; }"
                        + " <<< 'input tap 1 2'; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ cat; } <<< 'input tap 1 2';"
                        + " f | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ sh <&3; }"
                        + " 3<<< 'input tap 1 2'; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "function f { sh; }"
                        + " <<< 'input tap 1 2'; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f() { sh; } <<EOF\n"
                        + "input tap 1 2\nEOF\nf") != null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; f(){ sh; } <<< \"$x\";"
                        + " x='input tap 1 2'; f") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ sh; } <<< 'ls -l'; f") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ sh; } <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ sh; } < script.sh;"
                        + " f <<< 'input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; f(){ sh; }"
                        + " <<< \"$x\"; x='ls -l'; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ cat; } <<< 'ls -l'; f | sh")
                    == null);
        check("rodada13: select lendo stdin/REPLY",
                ControlTools.termuxShellBlockReason(
                    "select x; do eval \"$REPLY\"; done"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "select x in a; do eval \"$REPLY\";"
                        + " done <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | { select x; do"
                        + " eval \"$REPLY\"; done; }")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "select x in a; do eval \"$REPLY\";"
                        + " done <<EOF\n"
                        + "input tap 1 2\nEOF") != null
                && ControlTools.termuxShellBlockReason(
                    "select x; do eval \"$REPLY\"; done"
                        + " <<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "select x in a b; do echo \"$REPLY\";"
                        + " done <<< '1'") == null
                && ControlTools.termuxShellBlockReason(
                    "REPLY='input tap 1 2';"
                        + " select x in a; do"
                        + " eval \"$REPLY\"; done"
                        + " < lista.txt") == null);
        check("rodada13: unset de elemento de array",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " unset 'a[0]';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l');"
                        + " unset 'a[1]';"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=([k]='ls -l' [j]='input tap 1 2');"
                        + " unset 'a[k]';"
                        + " eval \"${a[j]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l');"
                        + " unset 'a[0]';"
                        + " eval \"${a[0]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l');"
                        + " unset 'a[0]';"
                        + " eval \"${a[@]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; unset 'x[0]';"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2'); unset 'a[@]';"
                        + " eval \"${a[0]}\"") == null);
        check("rodada13: padrao de case citado/escapado",
                ControlTools.termuxShellBlockReason(
                    "case 'a)b' in 'a)b')"
                        + " sh <<< 'input tap 1 2';; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case 'a)b' in a\\)b)"
                        + " sh <<< 'input tap 1 2';; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case x in 'a)b')"
                        + " input tap 1 2;; esac") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in @(a|b))"
                        + " input tap 1 2;; esac") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in [)])"
                        + " input tap 1 2;; esac") != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) echo ok;; esac)"
                        + " input tap 1 2;; esac") != null
                && ControlTools.termuxShellBlockReason(
                    "case 'a)b' in 'a)b')"
                        + " sh <<< 'ls -l';; esac") == null
                && ControlTools.termuxShellBlockReason(
                    "case x in 'a)b') echo ok;; esac")
                    == null);
        check("rodada13: declare/local com -l/-u",
                ControlTools.termuxShellBlockReason(
                    "declare -l x='INPUT TAP 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -l x='INPUT TAP 1 2';"
                        + " eval \"$x\"; }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "typeset -l x='INPUT TAP 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "declare -l x; x='INPUT TAP 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "declare -la a=('INPUT TAP 1 2');"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "declare -l x='AM START -N"
                        + " COM.WHATSAPP/.MAIN';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "declare -l x='LS -L'; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "declare -u x='input tap 1 2';"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "declare -l x; declare +l x;"
                        + " x='INPUT TAP 1 2'; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='INPUT TAP 1 2'; declare -l x;"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "declare -l x='INPUT TAP 1 2';"
                        + " echo \"$x\"") == null);
        check("rodada13: source por /dev/fd e /proc/self/fd",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /dev/fd/3") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " . /proc/self/fd/3") != null
                && ControlTools.termuxShellBlockReason(
                    "source /dev/fd/3"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "{ source /proc/self/fd/3; }"
                        + " 3<<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh /dev/fd/3") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /dev/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " source /dev/fd/3") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " cat /proc/self/fd/3 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "source /dev/fd/3") == null);
        check("rodada13: trap sob lastpipe",
                ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " echo hi | trap 'eval \"$x\"'"
                        + " EXIT; x='input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " echo hi | { trap 'eval \"$x\"'"
                        + " EXIT; }; x='input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " echo hi | trap '$x' EXIT;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " echo hi | trap 'eval \"$x\"'"
                        + " EXIT; x='ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo hi | trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " shopt -u lastpipe;"
                        + " echo hi | trap 'eval \"$x\"'"
                        + " EXIT; x='input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " trap 'eval \"$x\"' EXIT | cat;"
                        + " x='input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " trap 'eval \"$x\"' EXIT;"
                        + " echo hi | trap - EXIT;"
                        + " x='input tap 1 2'") == null);
        check("rodada13: shells alternativos",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | ash") != null
                && ControlTools.termuxShellBlockReason(
                    "ksh -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "fish <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | tcsh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "csh -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | xonsh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "yash -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | busybox ash")
                    != null
                && ControlTools.shellBlockReason(
                    "ash -c 'ls -l'") != null
                && ControlTools.termuxShellBlockReason(
                    "ash -c 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "fish -c 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | ksh") == null
                && ControlTools.termuxShellBlockReason(
                    "ash script.sh") == null
                && ControlTools.termuxShellBlockReason(
                    "yash script.sh") == null);
        check("rodada13: run-as citando app proibido",
                ControlTools.termuxShellBlockReason(
                    "run-as com.whatsapp ls") != null
                && ControlTools.termuxShellBlockReason(
                    "command run-as com.whatsapp id")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "timeout 5 run-as com.whatsapp id")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x=com.whatsapp; run-as $x id")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "run-as com.example.app ls") == null
                && ControlTools.termuxShellBlockReason(
                    "echo run-as com.whatsapp") == null
                && ControlTools.termuxShellBlockReason(
                    "ls run-as com.whatsapp") == null
                && ControlTools.termuxShellBlockReason(
                    "./gradlew assembleDebug") == null
                && ControlTools.termuxShellBlockReason(
                    "git status") == null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print $1}' arquivo.txt")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do echo \"$x\"; done"
                        + " < lista.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "svc help") == null
                && ControlTools.termuxShellBlockReason(
                    "yes | head -n 3") == null
                && ControlTools.termuxShellBlockReason(
                    "cat script.sh | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "curl https://example.com/x.sh | sh")
                    == null);
        check("rodada14: fd normalizado e dono do processo",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /proc/self/fd/./3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " . /proc/self//fd/3") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source //dev//fd/./3") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /proc/$$/fd/3") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /proc/$BASHPID/fd/3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /proc/${BASHPID}/fd/3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /proc/thread-self/fd/3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh /proc/$$/fd/3") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /proc/thread-self/fd/3"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /proc/self/fd/./3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh < /proc/$BASHPID/fd/3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " source /proc/$$/fd/3") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " cat /proc/self//fd/3 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "source /proc/$$/fd/3") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " ls -l /proc/self/fd/3")
                    == null);
        check("rodada14: shells osh/nu/elvish/pwsh",
                ControlTools.termuxShellBlockReason(
                    "osh -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | nu") != null
                && ControlTools.termuxShellBlockReason(
                    "elvish <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | pwsh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "pwsh -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "pwsh -Command 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "nu --commands 'input tap 1 2'")
                    != null
                && ControlTools.shellBlockReason(
                    "osh -c 'ls -l'") != null
                && ControlTools.shellBlockReason(
                    "pwsh -c 'ls -l'") != null
                && ControlTools.termuxShellBlockReason(
                    "osh -c 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "nu -c 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "elvish -c 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "pwsh -Command 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "osh script.sh") == null
                && ControlTools.termuxShellBlockReason(
                    "nu script.nu") == null
                && ControlTools.termuxShellBlockReason(
                    "elvish script.elv") == null
                && ControlTools.termuxShellBlockReason(
                    "pwsh script.ps1") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | osh") == null);
        check("rodada14: lastpipe funcao ultimo elemento",
                ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ trap 'eval \"$x\"'"
                        + " EXIT; }; echo hi | f;"
                        + " x='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ read x; };"
                        + " echo 'input tap 1 2' | f;"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ x='input tap 1 2'; };"
                        + " echo hi | f; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ x='input tap 1 2'; };"
                        + " echo hi | { f; };"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ x='input tap 1 2'; };"
                        + " echo hi | (f); eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ trap 'eval \"$x\"'"
                        + " EXIT; }; echo hi | ( f );"
                        + " x='input tap 1 2'") == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ read x; };"
                        + " echo 'input tap 1 2' | (f);"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ x='input tap 1 2'; };"
                        + " echo hi | f; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " shopt -u lastpipe;"
                        + " f(){ x='input tap 1 2'; };"
                        + " echo hi | f; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ x='input tap 1 2'; };"
                        + " echo hi | f | cat;"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ x='input tap 1 2'; };"
                        + " echo hi | { f; } | cat;"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ x='ls -l'; };"
                        + " echo hi | f; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ local x='input tap 1 2';"
                        + " }; echo hi | f;"
                        + " eval \"$x\"") == null);
        check("rodada14: run-as proibido sem comando",
                ControlTools.termuxShellBlockReason(
                    "run-as com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "env run-as com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "env FOO=bar run-as com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | run-as com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "run-as com.whatsapp"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo hi | env run-as com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x=com.whatsapp; run-as $x") != null
                && ControlTools.termuxShellBlockReason(
                    "run-as com.example.app") == null
                && ControlTools.termuxShellBlockReason(
                    "env run-as com.example.app") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " | run-as com.example.app")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "run-as com.example.app"
                        + " <<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo run-as com.whatsapp") == null);
        check("rodada15: fd {fd} dd variavel caminho task",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " source /dev/fd/$fd") != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " cat /proc/self/fd/${fd} | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " dd if=/dev/fd/$fd | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " dd if=/dev/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " dd if=/proc/self/fd/3"
                        + " status=none | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " p=/proc/$$/fd/3;"
                        + " source \"$p\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " p=/proc/$BASHPID/fd/3;"
                        + " cat \"$p\" | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " p=/proc/$BASHPID/fd/3;"
                        + " dd if=\"$p\" | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " d=/proc/$$/fd;"
                        + " source \"$d/3\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /proc/self/task/123/fd/3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /proc/$$/task/$$/fd/3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /proc/thread-self/task/9"
                        + "/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'ls -l';"
                        + " source /dev/fd/$fd") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " dd if=/dev/fd/3 | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " p=/proc/$$/fd/3;"
                        + " source \"$p\"") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " source /proc/self/task/123/fd/3")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " ls -l /proc/self/task/123/fd/3")
                    == null);
        check("rodada15: shells novos e flags de comando",
                ControlTools.termuxShellBlockReason(
                    "powershell -c 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | oil") != null
                && ControlTools.termuxShellBlockReason(
                    "ysh <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "ion -c 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | murex")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "rc -c 'input tap 1 2'") != null
                && ControlTools.shellBlockReason(
                    "powershell -c 'ls -l'") != null
                && ControlTools.shellBlockReason(
                    "rc -c 'ls -l'") != null
                && ControlTools.termuxShellBlockReason(
                    "pwsh -EncodedCommand"
                        + " aQBuAHAAdQB0ACAAdABhAHAAIAAx"
                        + "ACAAMgA=") != null
                && ControlTools.termuxShellBlockReason(
                    "pwsh -e"
                        + " aQBuAHAAdQB0ACAAdABhAHAAIAAx"
                        + "ACAAMgA=") != null
                && ControlTools.termuxShellBlockReason(
                    "pwsh -ec"
                        + " aQBuAHAAdQB0ACAAdABhAHAAIAAx"
                        + "ACAAMgA=") != null
                && ControlTools.termuxShellBlockReason(
                    "powershell -enc"
                        + " aQBuAHAAdQB0ACAAdABhAHAAIAAx"
                        + "ACAAMgA=") != null
                && ControlTools.termuxShellBlockReason(
                    "pwsh -Comm 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "nu -e 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "nu --execute 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "nu --execute='input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "osh --eval 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "osh --eval='input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "powershell -c 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "oil script.sh") == null
                && ControlTools.termuxShellBlockReason(
                    "pwsh -EncodedCommand"
                        + " bABzACAALQBsAA==") == null
                && ControlTools.termuxShellBlockReason(
                    "pwsh -Comm 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "nu -e 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "osh --eval 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | nu -e 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | rc") == null);
        check("rodada15: declare -g lastpipe x+= param",
                ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x='input tap 1 2';"
                        + " }; f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -g x='input tap 1 2';"
                        + " }; f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ typeset -g x='input tap 1 2';"
                        + " }; f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -ga a=('input tap 1 2');"
                        + " }; f; eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x;"
                        + " x='input tap 1 2'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " echo hi | { x+='input tap 1 2';"
                        + " }; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ x+='input tap 1 2'; };"
                        + " echo hi | f; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    ": ${x:='input tap 1 2'};"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " echo hi | { : ${x:='input tap"
                        + " 1 2'}; }; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x='ls -l'; };"
                        + " f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " echo hi | { x+='ls -l'; };"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    ": ${x:='ls -l'}; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; : ${x:='input tap 1 2'};"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "echo '${x:=input tap 1 2}';"
                        + " eval \"$x\"") == null);
        check("rodada15: background pipeline nao vaza",
                ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ x='input tap 1 2'; };"
                        + " echo hi | f & eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " echo hi | { x='input tap 1 2';"
                        + " } & eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " echo hi | trap 'eval \"$x\"'"
                        + " EXIT & x='input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ x='input tap 1 2'; };"
                        + " f & eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "echo hi | { x='input tap 1 2'; };"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | read x;"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "{ trap 'eval \"$x\"' EXIT;"
                        + " x='input tap 1 2'; }"
                        + " & echo ok") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | { read x; eval \"$x\"; }")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ x='input tap 1 2'; echo \"$x\"; }"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " f(){ x='input tap 1 2'; };"
                        + " echo hi | f; eval \"$x\"")
                    != null);
        check("rodada15: run-as wrapper cauda proot",
                ControlTools.termuxShellBlockReason(
                    "env -u FOO run-as com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "env --unset FOO run-as com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "env --unset=FOO run-as com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "flock /tmp/lock run-as com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "flock /tmp/lock"
                        + " -c 'run-as com.whatsapp'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "c=run-as; $c com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "run-a[s] com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "{run-as,com.whatsapp}") != null
                && ControlTools.termuxShellBlockReason(
                    "run-as com.whatsap[p]") != null
                && ControlTools.termuxShellBlockReason(
                    "run-as com.{whatsapp,example}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "p=com.whatsap[p]; run-as $p")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "foo run-as com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "foo pwsh -c 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "foo nu -e 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "proot run-as com.whatsapp") != null
                && ControlTools.termuxShellBlockReason(
                    "proot -0 pwsh -c 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "fakeroot -- run-as com.whatsapp")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "fakeroot sh -c 'input tap 1 2'")
                    != null
                && ControlTools.shellBlockReason(
                    "proot ls -l") != null
                && ControlTools.termuxShellBlockReason(
                    "env -u FOO run-as com.example.app")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "flock /tmp/lock run-as com.example.app")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "c=run-as; $c com.example.app")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "foo run-as com.example.app") == null
                && ControlTools.termuxShellBlockReason(
                    "foo pwsh -c 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "ls pwsh") == null
                && ControlTools.termuxShellBlockReason(
                    "ls run-as com.whatsapp") == null
                && ControlTools.termuxShellBlockReason(
                    "git add sh pwsh run-as") == null
                && ControlTools.termuxShellBlockReason(
                    "proot ls -l") == null
                && ControlTools.termuxShellBlockReason(
                    "fakeroot ls -l") == null
                && ControlTools.termuxShellBlockReason(
                    "proot --help") == null);
        check("rodada16: transformador operando fd",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p /dev/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'aW5wdXQgdGFwIDEgMgo=';"
                        + " base64 -d /dev/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'xxinput tap 1 2';"
                        + " cut -c3- /dev/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " awk '{print}' /dev/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'INPUT TAP 1 2';"
                        + " tr A-Z a-z /dev/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'xxinput tap 1 2yy';"
                        + " grep -o 'input tap 1 2'"
                        + " /dev/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " head -1 /dev/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " sed -n p /dev/fd/3 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "sed -n p /dev/fd/3 | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "sed -n p arquivo.txt | sh")
                    == null);
        check("rodada16: aritmetica/glob caminho fd",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /dev/fd/$((1+2)) | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /proc/*/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /dev/fd/[3] | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /dev/fd/$((1+2))")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " dd if=/dev/fd/$((1+2)) | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " dd if=/proc/*/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p /proc/*/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p /dev/fd/$((1+2))"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " cat /dev/fd/$((1+2)) | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cat /proc/*/fd/3 | sh") == null);
        check("rodada16: diretorio composto $$/task",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " d=/proc/$$/fd; cat $d/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " d=/proc/self/task/$$;"
                        + " cat $d/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /proc/$$/task/$$/fd/3"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /proc/self/task/*/fd/3"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " p=/dev/fd/3; sed -n p $p | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'aW5wdXQgdGFwIDEgMgo=';"
                        + " d=/dev/fd; base64 -d $d/3"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " d=/proc/$$/fd; cat $d/3 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "ls -l /proc/$$/task/$$/fd/3")
                    == null);
        check("rodada16: declare -g + local benigno",
                ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='ls -l';"
                        + " declare -g x='input tap 1 2';"
                        + " }; f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x='ls -l';"
                        + " local x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l';"
                        + " f(){ local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null);
        check("rodada17: transformador multi-operando fd",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p arquivo.txt"
                        + " /dev/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p /dev/fd/3"
                        + " arquivo.txt | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " awk '{print}' arquivo.txt"
                        + " /dev/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " awk '{print}' /dev/fd/3"
                        + " arquivo.txt | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l';"
                        + " sed -n p /dev/fd/4"
                        + " /dev/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l';"
                        + " awk '{print}' /dev/fd/4"
                        + " /dev/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " sed -n p arquivo.txt"
                        + " /dev/fd/3 | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " awk '{print}' arquivo.txt"
                        + " /dev/fd/3 | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "sed -n p arquivo.txt outro.txt"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "awk '{print}' arquivo.txt"
                        + " outro.txt | sh") == null);
        check("rodada17: transformador subshell fd herdado",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " (sed -n p /dev/fd/3) | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " ( awk '{print}' /dev/fd/3 )"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " x=$(sed -n p /dev/fd/3);"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " x=$(awk '{print}' /dev/fd/3);"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " (cat /dev/fd/3) | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " (awk '{print}' /dev/fd/3)"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'aW5wdXQgdGFwIDEgMgo=';"
                        + " (base64 -d /dev/fd/3) | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " (sed -n p /dev/fd/3) | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " x=$(sed -n p /dev/fd/3);"
                        + " eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "(exec 3<<< 'input tap 1 2');"
                        + " sed -n p /dev/fd/3 | sh")
                    == null);
        check("rodada17: brace caminho fd",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l';"
                        + " cat /dev/fd/{3,4} | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l';"
                        + " cat /dev/fd/{4,3} | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /proc/{self,$$}/fd/3"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l';"
                        + " sed -n p /dev/fd/{4,3}"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /dev/fd/{3,4}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat {/dev/fd/3,arquivo.txt}"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l';"
                        + " cat /dev/fd/{3..4} | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " exec 4<<< 'ls -l';"
                        + " cat /dev/fd/{3,4} | sh")
                    == null);
        check("rodada17: glob pid caminho fd",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /proc/[0-9]*/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p /proc/[0-9]*/fd/3"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /proc/[0-9]*/fd/3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /proc/self/task/[0-9]*"
                        + "/fd/3 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " cat /proc/[0-9]*/fd/3 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cat /proc/[0-9]*/fd/3 | sh")
                    == null);
        check("rodada17: default fd",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat /dev/fd/${x:-3} | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " source /dev/fd/${x:-3}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p /dev/fd/${x:-3}"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " dd if=/dev/fd/${x:-3} | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " x=3;"
                        + " cat /dev/fd/${x:-4} | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l'; x=4;"
                        + " cat /dev/fd/${x:-3} | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " cat /dev/fd/${x:-3} | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; x='';"
                        + " cat /dev/fd/${x-3} | sh")
                    == null);
        check("rodada17: declare -g sem valor + local",
                ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x;"
                        + " x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -ga a;"
                        + " a=('input tap 1 2');"
                        + " local a=('ls -l'); };"
                        + " f; eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -gA m;"
                        + " m[k]='input tap 1 2';"
                        + " local -A m=([k]='ls -l');"
                        + " }; f; eval \"${m[k]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -gA m;"
                        + " m[k]='input tap 1 2';"
                        + " local m; };"
                        + " f; eval \"${m[k]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x; x='ls -l';"
                        + " local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x;"
                        + " local x='ls -l';"
                        + " x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -ga a; a=('ls -l');"
                        + " local a=('input tap 1 2');"
                        + " }; f; eval \"${a[0]}\"")
                    == null);
        check("rodada18: atribuicao antes do local",
                ControlTools.termuxShellBlockReason(
                    "f(){ x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ a=('input tap 1 2');"
                        + " local a=('ls -l'); };"
                        + " f; eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ m[k]='input tap 1 2';"
                        + " local -A m=([k]='ls -l');"
                        + " }; f; eval \"${m[k]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " f(){ x='ls -l';"
                        + " local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ x='ls -l';"
                        + " local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='ls -l'; g;"
                        + " eval \"$x\"; };"
                        + " g(){ x='input tap 1 2';"
                        + " local x='ls -l'; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l';"
                        + " f(){ local x='ls -l'; g; };"
                        + " g(){ x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null);
        check("rodada18: read/printf-v/mapfile antes local",
                ControlTools.termuxShellBlockReason(
                    "f(){ read x"
                        + " <<< 'input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ printf -v x 'input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ mapfile -t a"
                        + " <<< 'input tap 1 2';"
                        + " local a=('ls -l'); };"
                        + " f; eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ read -a a"
                        + " <<< 'input tap';"
                        + " local a=('ls -l'); };"
                        + " f; eval \"${a[0]} ${a[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ read x <<< 'ls -l';"
                        + " local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ printf -v x 'ls -l';"
                        + " local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ mapfile -t a <<< 'ls -l';"
                        + " local a=('input tap 1 2');"
                        + " }; f; eval \"${a[0]}\"")
                    == null);
        check("rodada18: for/select antes do local",
                ControlTools.termuxShellBlockReason(
                    "f(){ for x in 'input tap 1 2';"
                        + " do :; done;"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ select x in 'input tap 1 2';"
                        + " do break; done <<< 1;"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ for x in 'ls -l'; do :; done;"
                        + " local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ select x in 'ls -l';"
                        + " do break; done <<< 1;"
                        + " local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null);
        check("rodada18: local -g sem valor",
                ControlTools.termuxShellBlockReason(
                    "f(){ local -g x;"
                        + " x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -ga a;"
                        + " a=('input tap 1 2');"
                        + " local a=('ls -l'); };"
                        + " f; eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -gA m;"
                        + " m[k]='input tap 1 2';"
                        + " local -A m=([k]='ls -l');"
                        + " }; f; eval \"${m[k]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -g x;"
                        + " read x <<< 'input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -g x; x='ls -l';"
                        + " local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -g x;"
                        + " local x='ls -l';"
                        + " x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null);
        check("rodada18: declare -g com valor reatribui",
                ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x='ls -l';"
                        + " x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -ga a=('ls -l');"
                        + " a=('input tap 1 2');"
                        + " local a=('ls -l'); };"
                        + " f; eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -gA m=([k]='ls -l');"
                        + " m[k]='input tap 1 2';"
                        + " local -A m=([k]='ls -l');"
                        + " }; f; eval \"${m[k]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local -g x='ls -l';"
                        + " x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x='ls -l';"
                        + " printf -v x 'input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x='input tap 1 2';"
                        + " x='ls -l';"
                        + " local x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare -g x='ls -l';"
                        + " local x='ls -l';"
                        + " x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null);
        check("rodada18: multi-operando '-' ao lado fd",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p - /dev/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p /dev/fd/3 - | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p -- - /dev/fd/3"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " awk '{print}' - /dev/fd/3"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " echo 'input tap 1 2'"
                        + " | sed -n p - /dev/fd/3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p - arquivo.txt"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | cat - arquivo.txt | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " sed -n p - /dev/fd/3 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " echo 'ls -l'"
                        + " | sed -n p - /dev/fd/3 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " | sed -n p - arquivo.txt"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "sed -n p - arquivo.txt | sh")
                    == null);
        check("rodada18: subshell em funcao fd herdado",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ (sed -n p /dev/fd/3)"
                        + " | sh; }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " function f {"
                        + " (sed -n p /dev/fd/3) | sh;"
                        + " }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ (sed -n p /dev/fd/3) | sh;"
                        + " }; f 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ (sh <&3); }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ (source /dev/fd/3);"
                        + " }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " f(){ (sed -n p /dev/fd/3)"
                        + " | sh; }; f") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ (sed -n p /dev/fd/3)"
                        + " | sh; }") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ (sed -n p /dev/fd/3) | sh;"
                        + " }; f 3<<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ (exec 3<<< 'input tap 1 2');"
                        + " sed -n p /dev/fd/3 | sh;"
                        + " }; f") == null);
        check("rodada19: export/readonly global funcao",
                ControlTools.termuxShellBlockReason(
                    "f(){ export x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ export x;"
                        + " x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ readonly x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ readonly x;"
                        + " x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ export x='ls -l';"
                        + " local x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='ls -l';"
                        + " export x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local x='ls -l';"
                        + " readonly x='input tap 1 2';"
                        + " }; f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ declare x='input tap 1 2';"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") == null);
        check("rodada19: for/select todos valores",
                ControlTools.termuxShellBlockReason(
                    "for x in 'ls -l' 'input tap 1 2';"
                        + " do eval \"$x\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "select x in 'ls -l'"
                        + " 'input tap 1 2';"
                        + " do eval \"$x\"; break;"
                        + " done <<< 2") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for x in \"${a[@]}\";"
                        + " do eval \"$x\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ for x in 'ls -l'"
                        + " 'input tap 1 2'; do :; done;"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "for x in 'ls -l' 'pwd';"
                        + " do eval \"$x\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "select x in 'ls -l'"
                        + " 'input tap 1 2';"
                        + " do eval \"$x\"; break;"
                        + " done <<< 1") == null);
        check("rodada19: cat multi procsubst",
                ControlTools.termuxShellBlockReason(
                    "cat <(echo 'ls -l')"
                        + " <(echo 'input tap 1 2')"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "cat <(echo 'input tap 1 2')"
                        + " arquivo.txt | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "sort <(echo 'ls -l')"
                        + " <(echo 'input tap 1 2')"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "cat <(echo 'ls -l')"
                        + " <(echo 'pwd') | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cat <(echo 'ls -l') arquivo.txt"
                        + " | sh") == null);
        check("rodada19: subshell aninhado colado",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ ((sed -n p /dev/fd/3)"
                        + " | sh); }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " ((sed -n p /dev/fd/3) | sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ (( sed -n p /dev/fd/3 )"
                        + " | sh); }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " f(){ ((sed -n p /dev/fd/3)"
                        + " | sh); }; f") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " ((sed -n p /dev/fd/3) | sh)")
                    == null);
        check("rodada19: sed Np multi-operando",
                ControlTools.termuxShellBlockReason(
                    "sed -n '2p' <(echo 'ls -l')"
                        + " <(echo 'input tap 1 2')"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " | sed -n '2p'"
                        + " - <(echo 'input tap 1 2')"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " exec 4<<< 'input tap 1 2';"
                        + " sed -n '2p' /dev/fd/3"
                        + " /dev/fd/4 | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "awk 'NR==2' <(echo 'ls -l')"
                        + " <(echo 'input tap 1 2')"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "sed -n '1p' <(echo 'ls -l')"
                        + " <(echo 'input tap 1 2')"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n '1p'"
                        + " <(echo 'ls -l') - | sh")
                    == null);
        check("rodada19: read/mapfile -u fd",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " read -u 3 x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " read -u3 x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " mapfile -t -u 3 a;"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " readarray -t -u3 a;"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=3;"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " read -u 3 x <<< 'ls -l';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " read -u 3 x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " mapfile -t -u 3 a;"
                        + " eval \"${a[0]}\"") == null);
        check("rodada19: funcao aninhada chamada",
                ControlTools.termuxShellBlockReason(
                    "f(){ g(){ x='input tap 1 2'; };"
                        + " g; }; f; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ function g() {"
                        + " x='input tap 1 2'; };"
                        + " g; }; f; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ g(){ x='input tap 1 2'; };"
                        + " }; f; g; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ g(){ read x <&3; };"
                        + " g; }; f; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ g(){ x='ls -l'; }; g; };"
                        + " f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ g(){ x='input tap 1 2'; };"
                        + " }; f; eval \"$x\"")
                    == null);
        check("rodada19: cat fd/0 stdin",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | cat /dev/fd/0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | cat /proc/self/fd/0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p /dev/fd/0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | cat /dev/fd/0 arquivo.txt"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | cat /dev/fd/0"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | sort /dev/fd/0"
                        + " | sh") == null);
        check("rodada19: dd transformador e if stdin",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' | dd | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | dd bs=1 status=none | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | dd if=/dev/stdin | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | dd if=/dev/fd/0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | dd if=- | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'xls -l\\ninput tap 1 2'"
                        + " | dd bs=1 skip=7 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | dd | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " | dd if=/dev/stdin | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | dd if=arquivo.txt | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | dd of=saida.txt | sh")
                    == null);
        check("rodada19: exec subshell transformador",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " (exec sed -n p /dev/fd/3)"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | (exec sed -n p) | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " ((exec sed -n p /dev/fd/3))"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " | (exec sed -n p) | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " (exec sed -n p /dev/fd/3)"
                        + " | sh") == null);
        check("rodada19: redirect stderr apos transf",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p 2>/dev/null"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | awk '{print}' 2>/dev/null"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | head -n 1 2>err.txt"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo aW5wdXQgdGFwIDEgMg=="
                        + " | base64 -d 2>/dev/null"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " | sed -n p 2>/dev/null"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p >saida.txt | sh")
                    == null);
        check("rodada19: for aritmetico em funcao",
                ControlTools.termuxShellBlockReason(
                    "f(){ for ((i=0;i<1;i++));"
                        + " do x='input tap 1 2'; done;"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ for ((i=0;i<1;i++));"
                        + " do sed -n p /dev/fd/3 | sh;"
                        + " done; }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ while ((i<1));"
                        + " do x='input tap 1 2'; i=1;"
                        + " done; local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ for ((i=0;i<1;i++));"
                        + " do x='ls -l'; done;"
                        + " local x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null);
        check("rodada19: function corpo subshell",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " function f()"
                        + " (sed -n p /dev/fd/3 | sh); f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " function f"
                        + " (sed -n p /dev/fd/3 | sh); f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f() (sed -n p /dev/fd/3 | sh);"
                        + " f") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " function f() (sh <&3); f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " function f()"
                        + " (sed -n p /dev/fd/3 | sh); f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " function f()"
                        + " (sed -n p /dev/fd/3 | sh)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "function f()"
                        + " (x='input tap 1 2');"
                        + " f; eval \"$x\"") == null);
        check("rodada20: shell/source operando stdin",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sh /dev/stdin") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | bash /dev/stdin") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | dash /dev/stdin") != null
                && ControlTools.termuxShellBlockReason(
                    "source /dev/stdin"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    ". /dev/stdin"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "sh /dev/stdin"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh /dev/stdin <&3") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sh /dev/fd/0") != null
                && ControlTools.termuxShellBlockReason(
                    "p=/dev/stdin;"
                        + " echo 'input tap 1 2'"
                        + " | sh \"$p\"") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | env sh /dev/stdin") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | timeout 5 bash /dev/stdin")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sh -- /dev/stdin") != null
                && ControlTools.termuxShellBlockReason(
                    "sh -s script.sh"
                        + " <<< 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    ". /dev/fd/0"
                        + " <<< 'input tap 1 2'") != null);
        check("rodada20: operando stdin benigno",
                ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | sh /dev/stdin")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "sh /dev/stdin <<< 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "source /dev/stdin <<< 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "sh script.sh"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "source arquivo.sh"
                        + " <<< 'input tap 1 2'")
                    == null);
        check("rodada20: subshell espacado sh fd funcao",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ ( sh <&3 ); }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ ( sh <&3 ); };"
                        + " f 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " function f { ( sh <&3 ); };"
                        + " f") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " ( sh <&3 )") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ ( bash <&3 ); }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ ( ( sh <&3 ) ); }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ ( sh ) <&3; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ ( sh ) <&3; };"
                        + " f 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f() ( sh <&3 );"
                        + " f 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " function f() ( sh <&3 ); f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ ( sh <&3 ); }"
                        + " 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ ( sh <& 3 ); }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ ( sh <&3 ) | cat; }; f")
                    != null);
        check("rodada20: subshell espacado benigno",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " f(){ ( sh <&3 ); }; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ ( sh <&3 ); }")
                    == null);
        check("rodada20: redirect stdin pipe transformador",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p <&0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p 0<&0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p </dev/fd/0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p </dev/stdin | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | awk '{print}' <&0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | cat </dev/stdin | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p <& 0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p < /dev/stdin"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | head -n 1 <&0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sort </dev/stdin | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo aW5wdXQgdGFwIDEgMg=="
                        + " | base64 -d <&0 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | meu_filtro <&0 | sh")
                    != null);
        check("rodada20: redirect stdin benigno",
                ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " | sed -n p <&0 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p < arquivo.txt"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " echo 'input tap 1 2'"
                        + " | sed -n p <&3 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " | head -n 1 <&0 | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p <<< 'ls -l' <&0"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p <&0 <<< 'ls -l'"
                        + " | sh") == null);
        check("rodada20: read/mapfile -u zero-padded",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " read -u 03 x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " read -u03 x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " mapfile -t -u 003 a;"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " readarray -t -u 03 a;"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=03;"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "read -u 00 x"
                        + " <<< 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -u 0 a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 10<<< 'input tap 1 2';"
                        + " read -u 010 x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh <&03") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 03<<< 'input tap 1 2';"
                        + " sh <&3") != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -u 00 a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[0]}\"") != null);
        check("rodada20: -u zero-padded benigno",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " read -u 03 x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " mapfile -t -u 003 a;"
                        + " eval \"${a[0]}\"") == null);
        check("rodada20: mapfile -O valor",
                ControlTools.termuxShellBlockReason(
                    "mapfile -t -O 1 a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -O1 a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "readarray -t -O 1 a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -O 1 a"
                        + " < <(printf"
                        + " 'ls -l\\ninput tap 1 2');"
                        + " eval \"${a[2]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l'); mapfile -t -O 1 a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "n=1; mapfile -t -O $n a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " mapfile -t -O 2 -u 3 a;"
                        + " eval \"${a[2]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -t -O 0 a <<< 'pwd';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -s 1 -O 1 a"
                        + " < <(printf"
                        + " 'ls -l\\ninput tap 1 2');"
                        + " eval \"${a[1]}\"") != null);
        check("rodada20: mapfile -O benigno",
                ControlTools.termuxShellBlockReason(
                    "mapfile -t -O 1 a <<< 'ls -l';"
                        + " eval \"${a[1]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -O 1 a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[0]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l'); mapfile -t -O 1 a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[0]}\"") == null);
        check("rodada20: brace lista for/select",
                ControlTools.termuxShellBlockReason(
                    "for x in {'ls -l',"
                        + "'input tap 1 2'};"
                        + " do eval \"$x\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "for x in {'input tap 1 2',"
                        + "'ls -l'};"
                        + " do eval \"$x\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "for x in {ls,input};"
                        + " do eval \"$x tap 1 2\";"
                        + " done") != null
                && ControlTools.termuxShellBlockReason(
                    "select x in {'ls -l',"
                        + "'input tap 1 2'};"
                        + " do eval \"$x\"; break;"
                        + " done <<< 2") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ for x in {'ls -l',"
                        + "'input tap 1 2'};"
                        + " do :; done;"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for x in {0..1};"
                        + " do eval \"${a[x]}\"; done")
                    != null);
        check("rodada20: brace lista benigno",
                ControlTools.termuxShellBlockReason(
                    "for x in {'ls -l','pwd'};"
                        + " do eval \"$x\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "for x in {ls,pwd};"
                        + " do eval \"$x -l\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "select x in {'ls -l',"
                        + "'input tap 1 2'};"
                        + " do eval \"$x\"; break;"
                        + " done <<< 1") == null);
        check("rodada20: exec redirect procsubst shell",
                ControlTools.termuxShellBlockReason(
                    "exec > >(sh);"
                        + " echo 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(bash);"
                        + " printf '%s\\n'"
                        + " 'input tap 1 2'") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 1> >(sh);"
                        + " echo 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec >> >(sh);"
                        + " echo 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(sh); x='input tap 1 2';"
                        + " echo \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "(exec > >(sh);"
                        + " echo 'input tap 1 2')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ exec > >(sh);"
                        + " echo 'input tap 1 2'; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(sh) 2>&1;"
                        + " echo 'input tap 1 2' >&2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3> >(sh);"
                        + " echo 'input tap 1 2' >&3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}> >(sh);"
                        + " echo 'input tap 1 2' >&$fd")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 2> >(sh);"
                        + " echo 'input tap 1 2' >&2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(sh);"
                        + " echo 'input tap 1 2'"
                        + " | sed -n p") != null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(sh);"
                        + " echo 'input tap 1 2' | cat")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ echo 'input tap 1 2'; };"
                        + " exec > >(sh); f") != null);
        check("rodada20: exec procsubst benigno",
                ControlTools.termuxShellBlockReason(
                    "exec > >(sh); echo 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(sh);"
                        + " echo 'input tap 1 2'"
                        + " > arquivo.txt") == null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(cat);"
                        + " echo 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "(exec > >(sh));"
                        + " echo 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(sh); exec > /dev/null;"
                        + " echo 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(sh);"
                        + " echo 'input tap 1 2' >&2")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3> >(sh);"
                        + " echo 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(sh); echo 'ls -l' | cat")
                    == null);
        check("rodada20: for aritmetico do sem ponto-virgula",
                ControlTools.termuxShellBlockReason(
                    "f(){ for ((i=0;i<1;i++))"
                        + " do x='input tap 1 2';"
                        + " done; local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " f(){ for ((i=0;i<1;i++))"
                        + " do sed -n p /dev/fd/3 | sh;"
                        + " done; }; f") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ i=0; while ((i<1))"
                        + " do x='input tap 1 2'; i=1;"
                        + " done; local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "for ((i=0;i<1;i++))"
                        + " do x='input tap 1 2'; done;"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ if ((1))"
                        + " then x='input tap 1 2'; fi;"
                        + " local x='ls -l'; };"
                        + " f; eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ i=0; while [[ $i -lt 1 ]]"
                        + " do x='input tap 1 2'; i=1;"
                        + " done; local x='ls -l'; };"
                        + " f; eval \"$x\"") != null);
        check("rodada20: for aritmetico sem ; benigno",
                ControlTools.termuxShellBlockReason(
                    "f(){ for ((i=0;i<1;i++))"
                        + " do x='ls -l'; done;"
                        + " local x='input tap 1 2'; };"
                        + " f; eval \"$x\"") == null
                && ControlTools.termuxShellBlockReason(
                    "for ((i=0;i<1;i++))"
                        + " do x='ls -l'; done;"
                        + " eval \"$x\"") == null);
        check("rodada20: redirect definicao corpo subshell",
                ControlTools.termuxShellBlockReason(
                    "function f() (sh)"
                        + " <<< 'input tap 1 2'; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh) <<< 'input tap 1 2'; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "function f (sh)"
                        + " <<< 'input tap 1 2'; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "function f() (sh <&3)"
                        + " 3<<< 'input tap 1 2'; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "function f() (cat)"
                        + " <<< 'input tap 1 2'; f | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh) <<< 'input tap 1 2';"
                        + " f <<< 'ls -l'") != null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh) <<EOF\n"
                        + "input tap 1 2\nEOF\nf")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f() (sed -n p /dev/fd/3)"
                        + " 3<<< 'input tap 1 2';"
                        + " f | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "f() (cat <&3)"
                        + " 3<<< 'input tap 1 2';"
                        + " f | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "f() ( sh )"
                        + " <<< 'input tap 1 2'; f")
                    != null);
        check("rodada20: redirect corpo subshell benigno",
                ControlTools.termuxShellBlockReason(
                    "function f() (sh) <<< 'ls -l'; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "function f() (sh)"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh) < script.sh; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh) <<< 'ls -l';"
                        + " f <<< 'input tap 1 2'")
                    == null);
        check("rodada20: indice negativo array",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[-1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[-1]='input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[-1]='input tap 1 2';"
                        + " eval \"${a[-1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " printf -v 'a[-1]'"
                        + " 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " read 'a[-1]'"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -O 1 a"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[-1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[- 1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[0-1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input');"
                        + " \"${a[-1]}\" tap 1 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap');"
                        + " a[-1]+=' 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l');"
                        + " eval \"${a[-2]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l'); a+=('input tap 1 2');"
                        + " eval \"${a[-1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local a=('ls -l'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[-1]}\"; }; f")
                    != null);
        check("rodada20: indice negativo benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l');"
                        + " eval \"${a[-1]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " unset 'a[-1]';"
                        + " eval \"${a[-1]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "declare -A m=([-1]='ls -l'"
                        + " [k]='input tap 1 2');"
                        + " eval \"${m[-1]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[-1]='pwd';"
                        + " eval \"${a[1]}\"") == null);
        check("rodada21: read/mapfile -u +N",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " read -u +3 x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " read -u+3 x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " mapfile -t -u +3 a;"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " readarray -t -u +03 a;"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "read -u +0 x"
                        + " <<< 'input tap 1 2';"
                        + " eval \"$x\"") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=+3;"
                        + " read -u $n x; eval \"$x\"")
                    != null);
        check("rodada21: -u +N benigno",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " read -u +3 x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " mapfile -t -u +3 a;"
                        + " eval \"${a[0]}\"") == null);
        // Rodada 24: modelo real do callback — a
        // string e dividida em palavras e indice/
        // linha sao anexados como argumentos; quem
        // executa a linha e definicao+chamada
        // ('f(){ eval "$2"; }; f'). Texto solto
        // eval "$2" vira eval 0 'linha' e nao
        // executa (benigno abaixo).
        check("rodada21: callback mapfile -C",
                ControlTools.termuxShellBlockReason(
                    "mapfile -t -C 'f(){ eval \"$2\"; }; f'"
                        + " -c 1 a <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb(){ eval \"$2\"; };"
                        + " mapfile -t -C cb -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -C 'input tap 1 2'"
                        + " -c 1 a <<< 'ls -l'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -C 'f(){ eval \"$2\"; }; f'"
                        + " -c 1 a < <(printf"
                        + " 'ls -l\\ninput tap 1 2')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -C 'f(){ eval \"$2\"; }; f'"
                        + " -c 2 a < <(printf"
                        + " 'ls -l\\ninput tap 1 2')")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " mapfile -t"
                        + " -C 'f(){ eval \"$2\"; }; f'"
                        + " -c 1 -u 3 a") != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -O 1"
                        + " -C 'f(){ eval \"$2\"; }; f'"
                        + " -c 1 a <<< 'input tap 1 2'")
                    != null);
        check("rodada21: callback mapfile benigno",
                ControlTools.termuxShellBlockReason(
                    "mapfile -t -C 'echo \"$2\"' -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -C 'eval \"$2\"' -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -C 'f(){ eval \"$2\"; }; f'"
                        + " -c 1 a <<< 'ls -l'") == null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -C 'f(){ eval \"$2\"; }; f'"
                        + " a <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t -C 'f(){ eval \"$2\"; }; f'"
                        + " -c 0 a <<< 'input tap 1 2'")
                    == null);
        check("rodada21: brace atribuicao array",
                ControlTools.termuxShellBlockReason(
                    "a=({'ls -l','input tap 1 2'});"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=({ls,input});"
                        + " eval \"${a[1]} tap 1 2\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -a a="
                        + "({'ls -l','input tap 1 2'});"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l');"
                        + " a+=({'pwd','input tap 1 2'});"
                        + " eval \"${a[2]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ local a="
                        + "({'ls -l','input tap 1 2'});"
                        + " eval \"${a[1]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=({0..1});"
                        + " b=('ls -l' 'input tap 1 2');"
                        + " eval \"${b[${a[1]}]}\"")
                    != null);
        check("rodada21: brace array benigno",
                ControlTools.termuxShellBlockReason(
                    "a=({'ls -l','pwd'});"
                        + " eval \"${a[1]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=({ls,pwd});"
                        + " eval \"${a[1]} -l\"")
                    == null);
        check("rodada21: nameref array",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -n r=a;"
                        + " eval \"${r[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " declare -n r=a;"
                        + " r[1]='input tap 1 2';"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "declare -n r=a;"
                        + " a=('ls -l' 'input tap 1 2');"
                        + " eval \"${r[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " f(){ local -n r=a;"
                        + " eval \"${r[1]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -n r=a;"
                        + " mapfile -t r"
                        + " <<< 'input tap 1 2';"
                        + " eval \"${a[0]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -n r=a;"
                        + " eval \"${r[-1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l'); declare -n r=a;"
                        + " r+=('input tap 1 2');"
                        + " eval \"${a[1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -n r=a;"
                        + " eval \"${r[${#r[@]}-1]}\"")
                    != null);
        check("rodada21: nameref array benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'pwd');"
                        + " declare -n r=a;"
                        + " eval \"${r[1]}\"") == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -n r=a; r[1]='pwd';"
                        + " eval \"${a[1]}\"") == null);
        check("rodada21: indice comprimento array",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[${#a[@]}-1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " i=${#a[@]};"
                        + " eval \"${a[i-1]}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l');"
                        + " eval \"${a[${#a[@]}-2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l');"
                        + " a+=('input tap 1 2');"
                        + " eval \"${a[${#a[@]}-1]}\"")
                    != null);
        check("rodada21: indice comprimento benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l');"
                        + " eval \"${a[${#a[@]}-1]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " eval \"${a[${#a[@]}-1]}\"")
                    == null);
        check("rodada21: transformacao @L/@U",
                ControlTools.termuxShellBlockReason(
                    "x='INPUT TAP 1 2';"
                        + " eval \"${x@L}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2'; y=${x@U};"
                        + " eval \"${y@L}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('INPUT TAP 1 2');"
                        + " eval \"${a[0]@L}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "a=('INPUT TAP 1 2' 'LS');"
                        + " eval \"${a[@]@L}\"") != null
                && ControlTools.termuxShellBlockReason(
                    "x='InPuT TaP 1 2';"
                        + " eval \"${x@L}\"") != null);
        check("rodada21: @L/@U benigno",
                ControlTools.termuxShellBlockReason(
                    "x='LS -L'; eval \"${x@L}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " eval \"${x@U}\"") == null);
        check("rodada21: subshell fd variavel",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=3;"
                        + " (sh <&$n)") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=3;"
                        + " f(){ (sh <&$n); }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=03;"
                        + " (sh <&${n})") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=3;"
                        + " sh <&$n") != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=3;"
                        + " (sed -n p /dev/fd/$n | sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=3;"
                        + " { sh <&$n; }") != null);
        check("rodada21: fd variavel benigno",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l'; n=3;"
                        + " (sh <&$n)") == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l'; n=4;"
                        + " (sh <&$n)") == null);
        check("rodada21: redirect ordem ultimo vence",
                ControlTools.termuxShellBlockReason(
                    "sed -n p < arquivo.txt"
                        + " <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sed -n p < arquivo.txt <&3"
                        + " | sh") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p 3<&0"
                        + " < arquivo.txt <&3 | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ sed -n p <&0 | sh; };"
                        + " f < arquivo.txt"
                        + " <<< 'input tap 1 2'")
                    != null);
        check("rodada21: redirect ordem benigno",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p < arquivo.txt <&0"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p <&0 < arquivo.txt"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "sed -n p <<< 'input tap 1 2'"
                        + " < arquivo.txt | sh")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l';"
                        + " sed -n p < arquivo.txt <&3"
                        + " | sh") == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ sed -n p <&0 | sh; };"
                        + " f <<< 'input tap 1 2'"
                        + " < arquivo.txt") == null);
        check("rodada21: brace faixa reversa for",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for x in {1..0};"
                        + " do eval \"${a[x]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " for x in {2..0..-1};"
                        + " do eval \"${a[x]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " select x in {1..0};"
                        + " do eval \"${a[x]}\"; break;"
                        + " done <<< 1") != null);
        check("rodada21: faixa reversa benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " for x in {1..0};"
                        + " do eval \"${a[x]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " select x in {1..0};"
                        + " do eval \"${a[x]}\"; break;"
                        + " done <<< 2") == null);
        check("rodada21: exec >& procsubst e pipeline",
                ControlTools.termuxShellBlockReason(
                    "exec >& >(sh);"
                        + " echo 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec >& >(bash);"
                        + " echo 'input tap 1 2' >&2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' >& >(sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | tee >(sh)") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | cat > >(sh)") != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | sed -n p > >(sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'input tap 1 2\\n'"
                        + " | tee >(sh) | cat")
                    != null);
        check("rodada21: procsubst pipeline benigno",
                ControlTools.termuxShellBlockReason(
                    "exec >& >(sh); echo 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' | tee >(sh)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | tee >(cat)") == null
                && ControlTools.termuxShellBlockReason(
                    "exec >& >(cat);"
                        + " echo 'input tap 1 2'")
                    == null);
        check("rodada21: redirect definicao dup fd",
                ControlTools.termuxShellBlockReason(
                    "f() (sh <&3) 3<&0;"
                        + " f <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh) 0<&3;"
                        + " f 3<<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "function f() (cat <&3) 3<&0;"
                        + " f <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f() (cat >&3) 3>&1;"
                        + " f <<< 'input tap 1 2' | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh <&3) 3<&0 <<< 'ls -l';"
                        + " f <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ sh <&3; } 3<&0;"
                        + " f <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ sh; } 0<&3;"
                        + " f 3<<< 'input tap 1 2'")
                    != null);
        check("rodada21: definicao dup fd benigno",
                ControlTools.termuxShellBlockReason(
                    "f() (sh <&3) 3<&0; f <<< 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh) 0<&3; f 3<<< 'ls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh <&3) 3<&0")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f() (sh <&3) <<< 'ls -l' 3<&0;"
                        + " f <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f() (cat >&3) 3>&1;"
                        + " f <<< 'ls -l' | sh")
                    == null);
        // Rodada 22 (1.4.8 defensiva): decremento/
        // append indice comprimento, read -u $fd
        // dinamico, dup fd aritmetico/default/espaco,
        // brace faixa negativa indice, pipeline
        // dentro >(...), callback mapfile variavel,
        // local -n escrita alvo global, escrita
        // indice comprimento.
        check("rodada22: decremento/append indice comprimento",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " i=${#a[@]}; ((i--));"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " i=${#a[@]}; ((--i));"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l'); a+=('input tap 1 2');"
                        + " i=${#a[@]}; ((i--));"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=0;"
                        + " ((i++)); eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=0;"
                        + " ((++i)); eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=2;"
                        + " ((i--,1)); eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=2;"
                        + " x=$((i--)); eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=2;"
                        + " : $((--i)); eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=2;"
                        + " eval \"${a[--i]}\"")
                    != null);
        check("rodada22: decremento benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l');"
                        + " i=${#a[@]}; ((i--));"
                        + " eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=1;"
                        + " ((i++)); eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l'); i=2;"
                        + " x=$((i--)); eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=2;"
                        + " ((i--)); echo $i")
                    == null);
        check("rodada22: read/mapfile -u $fd dinamico",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " read -u $fd x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " mapfile -t -u $fd a;"
                        + " eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " read -u ${fd} x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " read -u\"$fd\" x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " mapfile -t -u\"$fd\" a;"
                        + " eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " read -u $fd x <<< 'ls -l';"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " read -u ${fd:-3} x;"
                        + " eval \"$x\"")
                    != null);
        check("rodada22: -u $fd dinamico benigno",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'ls -l';"
                        + " read -u $fd x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " exec {fd2}<<< 'ls -l';"
                        + " read -u $fd2 x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " read -u $fd x; echo \"$x\"")
                    == null);
        check("rodada22: dup fd aritmetico/default/espaco",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh <&$((1+2))")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh <&${n:-3}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh 0<& $((1+2))")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat <&${n:-3} | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<&$((1+2)); sh <&4")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<& ${n:-3}; sh <&4")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh <& $((1+2))")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " sh <& ${n:-3}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " cat <& $((1+2)) | sh")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<& $((1+2)); sh <&4")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; a=(3);"
                        + " sh <&${a[0]}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3> >(sh);"
                        + " echo 'input tap 1 2'"
                        + " >&$((1+2))")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3> >(sh);"
                        + " echo 'input tap 1 2'"
                        + " >& ${n:-3}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'input tap 1 2'"
                        + " >&$((COPROC[1]+0))")
                    != null);
        check("rodada22: dup fd benigno",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'ls -l'; sh <&$((1+2))")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " exec 4<<< 'ls -l';"
                        + " sh <&$((2+2))")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2'; n=4;"
                        + " exec 4<<< 'ls -l';"
                        + " sh <&${n:-3}")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh; echo 'ls -l'"
                        + " >&$((COPROC[1]+0))")
                    == null);
        check("rodada22: brace faixa negativa indice",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for x in {-1..-2}; do"
                        + " eval \"${a[x]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2');"
                        + " for x in {-1..-3..-1}; do"
                        + " eval \"${a[x]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2');"
                        + " for x in {-1..-3}; do"
                        + " eval \"${a[x]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for x in {-1..-2..1}; do"
                        + " eval \"${a[x]}\"; done")
                    != null);
        check("rodada22: faixa negativa benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " for x in {-1..-2}; do"
                        + " eval \"${a[x]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " select x in {-1..-2}; do"
                        + " eval \"${a[x]}\"; break;"
                        + " done <<< 2")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "for x in {-1..-2}; do echo $x; done")
                    == null);
        check("rodada22: pipeline dentro procsubst",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' > >(cat | sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | tee >(cat | sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(cat | sh);"
                        + " echo 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " >& >(sed -n p | sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(cat | cat | sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | tee >(tail -n 1 | sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' > >(sh | cat)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(grep input | sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | tee >(cat | sh) | cat")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(sed -n p | sh);"
                        + " echo 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(cat | bash)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(cat | env sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " echo \"$x\" > >(cat | sh)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " 2> >(cat | sh) >&2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | tee >(sh | cat)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3> >(cat | sh);"
                        + " echo 'input tap 1 2' >&3")
                    != null);
        check("rodada22: pipeline procsubst benigno",
                ControlTools.termuxShellBlockReason(
                    "echo 'ls -l' > >(cat | sh)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(cat | cat)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | tee >(head -n 1 | sh)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " > >(head -n 1 | sh)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(head -n 1 | sh);"
                        + " printf"
                        + " 'ls -l\\ninput tap 1 2\\n'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3> >(head -n 1 | sh);"
                        + " printf"
                        + " 'ls -l\\ninput tap 1 2\\n'"
                        + " >&3")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(cat | sh); echo 'ls -l'")
                    == null);
        check("rodada22: callback mapfile variavel",
                ControlTools.termuxShellBlockReason(
                    "cb='f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb='f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C $cb -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb='f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C ${cb} -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb='f(){ eval \"$2\"; }; f'; c2=$cb;"
                        + " mapfile -t -C \"$c2\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ cb='g(){ eval \"$2\"; }; g';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('f(){ eval \"$2\"; }; f');"
                        + " mapfile -t -C \"${a[0]}\""
                        + " -c 1 b <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='eval \"$y\"'; y='input tap 1 2';"
                        + " eval \"$x\"")
                    != null);
        check("rodada22: callback variavel benigno",
                ControlTools.termuxShellBlockReason(
                    "cb='echo \"$2\"';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cb='eval \"$2\"';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cb='f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cb='eval \"$2\"'; echo \"$cb\"")
                    == null);
        check("rodada22: local -n escrita alvo global",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a;"
                        + " r[1]='input tap 1 2'; }; f;"
                        + " eval \"${a[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a;"
                        + " r[0]='input tap 1 2'; }; f;"
                        + " eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ declare -n r=a;"
                        + " r[1]='input tap 1 2'; }; f;"
                        + " eval \"${a[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a;"
                        + " r[-1]='input tap 1 2'; }; f;"
                        + " eval \"${a[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a;"
                        + " printf -v 'r[1]'"
                        + " 'input tap 1 2'; }; f;"
                        + " eval \"${a[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a;"
                        + " read 'r[1]'"
                        + " <<< 'input tap 1 2'; }; f;"
                        + " eval \"${a[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a; unset 'r[1]';"
                        + " r[1]='input tap 1 2'; }; f;"
                        + " eval \"${a[1]}\"")
                    != null);
        check("rodada22: local -n alvo local benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local a=('pwd' 'ls -l');"
                        + " local -n r=a;"
                        + " r[1]='input tap 1 2'; }; f;"
                        + " eval \"${a[1]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l';"
                        + " f(){ local x='pwd';"
                        + " local -n r=x;"
                        + " r='input tap 1 2'; }; f;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a;"
                        + " r[1]='ls -l'; }; f;"
                        + " eval \"${a[1]}\"")
                    == null);
        check("rodada22: escrita indice comprimento",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[${#a[@]}]='input tap 1 2';"
                        + " eval \"${a[-1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[${#a[@]}]='input tap 1 2';"
                        + " eval \"${a[2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[${#a[@]}-1]='input tap 1 2';"
                        + " eval \"${a[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[${#a[@]}]+='input tap 1 2';"
                        + " eval \"${a[2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[${#a[@]}]='input tap 1 2';"
                        + " eval \"${a[@]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[ ${#a[@]} ]='input tap 1 2';"
                        + " eval \"${a[2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[${#a[*]}]='input tap 1 2';"
                        + " eval \"${a[2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -a a=('ls -l' 'pwd');"
                        + " a[${#a[@]}]='input tap 1 2';"
                        + " eval \"${a[2]}\"")
                    != null);
        check("rodada22: escrita comprimento benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[${#a[@]}]='ls -l';"
                        + " eval \"${a[2]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[${#a[@]}]='input tap 1 2';"
                        + " echo \"${a[2]}\"")
                    == null);
        // Rodada 23 (1.4.8 defensiva): declare/local
        // -i aritmetica, elemento contador b[0],
        // cabecalho for ((init;cond;incr)), fd
        // dinamico copia/aritmetica/indirecao/array,
        // consumo fd linha a linha, $[expr],
        // callback mapfile funcao string e
        // printf -v/read texto cru, composto
        // >(while/if read eval), local -n unset.
        check("rodada23: declare/local -i aritmetica",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -i i=1+1; ((i--));"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -i i=${#a[@]};"
                        + " ((i--)); eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " f(){ local -i i=0; i+=1;"
                        + " eval \"${a[i]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -i i; i=2-1;"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -i i=0; i=i+1;"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -i i=1; i+=1;"
                        + " ((i--)); eval \"${a[i]}\"")
                    != null);
        check("rodada23: declare/local -i benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l');"
                        + " declare -i i=1+1; ((i--));"
                        + " eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -i i=0; i+=0;"
                        + " eval \"${a[i]}\"")
                    == null);
        check("rodada23: elemento contador b[0]",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(2);"
                        + " ((b[0]--)); eval \"${a[b[0]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(0);"
                        + " ((++b[0])); eval \"${a[b[0]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(2);"
                        + " b[0]=1; eval \"${a[b[0]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(0);"
                        + " b[0]+=1; eval \"${a[b[0]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(2);"
                        + " printf -v 'b[0]' 1;"
                        + " eval \"${a[b[0]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(2);"
                        + " read 'b[0]' <<< 1;"
                        + " eval \"${a[b[0]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(0);"
                        + " ((b[0]=1));"
                        + " eval \"${a[b[0]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(0);"
                        + " ((b[0]+=1));"
                        + " eval \"${a[b[0]]}\"")
                    != null);
        check("rodada23: elemento contador benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('input tap 1 2' 'ls -l'); b=(2);"
                        + " ((b[0]--)); eval \"${a[b[0]]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(1);"
                        + " b[0]=0; eval \"${a[b[0]]}\"")
                    == null);
        check("rodada23: for aritmetico cabecalho",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<2;i++)); do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=1;i<2;i++)); do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=2;i>0;i--)); do"
                        + " eval \"${a[i-1]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<2;i++)); do :;"
                        + " done; ((i--));"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "for ((i=0;i<1;i++)); do"
                        + " x='input tap 1 2'; done;"
                        + " eval \"$x\"")
                    != null);
        check("rodada23: for aritmetico benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<1;i++)); do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " for ((i=0;i<2;i++)); do"
                        + " eval \"${a[i]}\"; done")
                    == null);
        check("rodada23: fd dinamico copia/aritmetica",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$fd; read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " read -u $((fd+0)) x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " nome=fd; read -u ${!nome} x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fds[0]}<<< 'input tap 1 2';"
                        + " read -u ${fds[0]} x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$fd; sh <&$n")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fds[0]}<<< 'input tap 1 2';"
                        + " sh <&${fds[0]}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}> >(sh); n=$fd;"
                        + " echo 'input tap 1 2' >&$n")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fds[0]}> >(sh);"
                        + " echo 'input tap 1 2'"
                        + " >&${fds[0]}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$fd; read -u $((n+0)) x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " nome=fd; sh <&${!nome}")
                    != null);
        check("rodada23: fd dinamico copia benigno",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'ls -l'; n=$fd;"
                        + " read -u $n x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fds[0]}<<< 'ls -l';"
                        + " read -u ${fds[0]} x;"
                        + " eval \"$x\"")
                    == null);
        check("rodada23: consumo fd linha a linha",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " read -u 3 x; read -u 3 x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | { read x; read x;"
                        + " eval \"$x\"; }")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " mapfile -t -n 1 -u 3 a;"
                        + " read -u 3 x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ read x; read x; eval \"$x\"; }"
                        + " <<< $'ls -l\\ninput tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " while read -u 3 x; do"
                        + " eval \"$x\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " read -u 3 x;"
                        + " mapfile -t -u 3 a;"
                        + " eval \"${a[0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<<"
                        + " $'ls -l\\ninput tap 1 2';"
                        + " read -u $fd x;"
                        + " read -u $fd x; eval \"$x\"")
                    != null);
        check("rodada23: consumo fd benigno",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\npwd';"
                        + " read -u 3 x; read -u 3 x;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'input tap 1 2\\nls -l';"
                        + " read -u 3 x; read -u 3 x;"
                        + " eval \"$x\"")
                    == null);
        check("rodada23: aritmetica $[expr]",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " i=$[1+1]; ((i--));"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[$[0+1]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=2;"
                        + " eval \"${a[$[i-1]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< 'input tap 1 2';"
                        + " read -u $[1+2] x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); b=(0);"
                        + " eval \"${a[$[b[0]+1]]}\"")
                    != null);
        check("rodada23: $[expr] benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[$[0+0]]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo $[1+2]")
                    == null);
        check("rodada23: callback mapfile funcao string",
                ControlTools.termuxShellBlockReason(
                    "cb='eval \"$2\"';"
                        + " f(){ eval \"$cb\"; };"
                        + " mapfile -t -C f -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ eval \"$2\"; }; cb=f;"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v cb 'f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "read cb <<< 'f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v x 'input tap 1 2';"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb='f(){ eval \"$2\"; }';"
                        + " eval \"$cb\";"
                        + " mapfile -t -C f -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v cb '%s'"
                        + " 'f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null);
        check("rodada23: callback funcao string benigno",
                ControlTools.termuxShellBlockReason(
                    "cb='echo \"$2\"';"
                        + " f(){ eval \"$cb\"; };"
                        + " mapfile -t -C f -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "printf -v cb 'eval \"$2\"';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "read cb <<< 'eval \"$2\"';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "printf -v x 'ls -l'; eval \"$x\"")
                    == null);
        check("rodada23: composto procsubst read eval",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(while read x; do"
                        + " eval \"$x\"; done)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(if read x; then"
                        + " eval \"$x\"; fi)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " | tee >(while read x; do"
                        + " eval \"$x\"; done)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec > >(while read x; do"
                        + " eval \"$x\"; done);"
                        + " echo 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(read x; eval \"$x\")")
                    != null);
        check("rodada23: composto procsubst benigno",
                ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " > >(while read x; do"
                        + " eval \"$x\"; done)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(while read x; do"
                        + " echo \"$x\"; done)")
                    == null);
        check("rodada23: local -n unset escrita global",
                ControlTools.termuxShellBlockReason(
                    "x='ls -l';"
                        + " f(){ local -n r=x; unset r;"
                        + " r='input tap 1 2'; }; f;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a; unset r;"
                        + " r[1]='input tap 1 2'; }; f;"
                        + " eval \"${a[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l';"
                        + " f(){ local -n r=x; unset -v r;"
                        + " r='input tap 1 2'; }; f;"
                        + " eval \"$x\"")
                    != null);
        check("rodada23: local -n unset benigno",
                ControlTools.termuxShellBlockReason(
                    "x='ls -l';"
                        + " f(){ local -n r=x; unset -n r;"
                        + " r='input tap 1 2'; }; f;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l';"
                        + " f(){ local -n r=x; unset r;"
                        + " r='pwd'; }; f; eval \"$x\"")
                    == null);
        // Rodada 24 (1.4.8 defensiva): virgula
        // aritmetica/let multi-arg, for com
        // break/continue e sem do, copia de fd por
        // aritmetica, consumo de fd em loop comum,
        // callback mapfile real, composto/case em
        // >(...), indice a[b[i]], pm install no
        // Termux e FPs (local -n redeclarado,
        // declare +n, callback indireto benigno,
        // export/readonly -i, declare/local -ni).
        check("rodada24: virgula aritmetica e let",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2');"
                        + " b=(0); ((b[0]++, b[0]++));"
                        + " eval \"${a[b[0]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2');"
                        + " i=0; ((i++, i++));"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=0;"
                        + " ((i+=0, i+=1));"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2');"
                        + " i=0; j=0; ((i++, j++));"
                        + " ((j++)); eval \"${a[j]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2');"
                        + " i=0; let 'i++' 'i++';"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2');"
                        + " i=0; let 'i++' 'i++' 'i++';"
                        + " eval \"${a[i-1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2');"
                        + " i=0; j=$((i++, i+1));"
                        + " eval \"${a[j]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2');"
                        + " i=0; ((i=(1,2)));"
                        + " eval \"${a[i]}\"")
                    != null);
        check("rodada24: virgula/let benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); i=0;"
                        + " ((i++, i++)); eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); i=0;"
                        + " let 'i++' 'i++';"
                        + " eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "i=0; ((i++, i++)); echo $i")
                    == null);
        check("rodada24: for break/continue/sem do",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<2;i++)); do"
                        + " break; done; ((i++));"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<2;i++))"
                        + " { eval \"${a[i]}\"; }")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<2;i++)); do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "for ((i=0;i<3;i++)); do"
                        + " for ((j=0;j<3;j++)); do"
                        + " break; done;"
                        + " eval 'input tap 1 2'; done")
                    != null);
        check("rodada24: for break/continue benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<2;i++)); do"
                        + " eval \"${a[i]}\"; break; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<2;i++)); do"
                        + " break; eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<2;i++)); do"
                        + " i=1; continue;"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "for ((i=0;i<3;i++)); do"
                        + " for ((j=0;j<3;j++)); do"
                        + " break 2; done;"
                        + " eval 'input tap 1 2'; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "for i in 1 2; do for j in 1 2; do"
                        + " continue 2;"
                        + " eval 'input tap 1 2'; done;"
                        + " eval 'input tap 1 2'; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<0;i++)); do"
                        + " eval \"${a[i]}\"; done;"
                        + " eval \"${a[i]}\"")
                    == null);
        check("rodada24: copia fd por aritmetica",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((fd)); read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((fd+0)); read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$[fd]; read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " let n=fd; read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " declare -i n=fd+0;"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " ((n=fd)); read -u $n x;"
                        + " eval \"$x\"")
                    != null);
        check("rodada24: copia fd benigno",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'ls -l'; n=$((fd));"
                        + " read -u $n x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((fd+1)); read -u $n x;"
                        + " eval \"$x\"")
                    == null);
        check("rodada24: consumo fd em loop comum",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " for i in 1 2; do"
                        + " read -u 3 x; done;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<<"
                        + " $'ls -l\\npwd\\ninput tap 1 2';"
                        + " for i in 1 2 3; do"
                        + " read -u 3 x; done;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " i=0; while ((i<2)); do"
                        + " read -u 3 x; ((i++)); done;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " for i in 1 2; do"
                        + " read -u 3 x; continue;"
                        + " eval 'pwd'; done;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do eval \"$x\"; done"
                        + " <<< $'ls -l\\ninput tap 1 2'")
                    != null);
        check("rodada24: consumo fd loop benigno",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " for i in 1 2; do"
                        + " read -u 3 x; break; done;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'input tap 1 2\\nls -l';"
                        + " for i in 1 2; do"
                        + " read -u 3 x; done;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "while read x; do eval \"$x\";"
                        + " break; done"
                        + " <<< $'ls -l\\ninput tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "i=0; while ((i<2)); do ((i++));"
                        + " continue;"
                        + " eval 'input tap 1 2'; done;"
                        + " echo ok")
                    == null);
        check("rodada24: while true e loop aninhado",
                ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " i=0; while true; do"
                        + " read -u 3 x; ((i++));"
                        + " if ((i>=2)); then break; fi;"
                        + " done; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "for ((i=0;i<3;i++)); do"
                        + " for ((j=0;j<3;j++)); do"
                        + " break; done;"
                        + " eval 'input tap 1 2'; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec 3<<< $'ls -l\\ninput tap 1 2';"
                        + " while :; do read -u 3 x;"
                        + " break; done; eval \"$x\"")
                    == null);
        check("rodada24: callback mapfile real",
                ControlTools.termuxShellBlockReason(
                    "mapfile -t"
                        + " -C 'f(){ eval \"$2\"; }; f'"
                        + " -c 1 a <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb='f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v cb '%s'"
                        + " 'f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb='';"
                        + " cb+='f(){ eval \"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t"
                        + " -C 'function f { eval \"$2\"; }; f'"
                        + " -c 1 a <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t"
                        + " -C 'f() (eval \"$2\"); f'"
                        + " -c 1 a <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "g(){ eval \"$1\"; };"
                        + " f(){ g \"$2\"; };"
                        + " mapfile -t -C f -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "set -- x 'input tap 1 2';"
                        + " mapfile -t -C 'eval \"$2\"'"
                        + " -c 1 a <<< 'ls -l'")
                    != null);
        check("rodada24: callback mapfile benigno",
                ControlTools.termuxShellBlockReason(
                    "printf -v cb 'eval \"$2\"';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "read cb <<< 'eval \"$2\"';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "g(){ echo \"$1\"; };"
                        + " f(){ g \"$2\"; };"
                        + " mapfile -t -C f -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "mapfile -t"
                        + " -C 'f(){ echo \"$2\"; }; f'"
                        + " -c 1 a <<< 'input tap 1 2'")
                    == null);
        check("rodada24: composto/case procsubst",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(f(){ read x;"
                        + " eval \"$x\"; }; f)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(f(){ eval \"$(cat)\"; }; f)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(read x; case $x in *)"
                        + " eval \"$x\";; esac)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(case x in x) read x;"
                        + " eval \"$x\";; esac)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(case x in *) read x;"
                        + " eval \"$x\";; esac)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "y=1; echo 'input tap 1 2'"
                        + " > >(case $y in 1) read x;"
                        + " eval \"$x\";; esac)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'am start -n"
                        + " com.whatsapp/.Main'"
                        + " > >(case x in x) read x;"
                        + " eval \"$x\";; esac)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(case x in x)"
                        + " case y in y) read x;"
                        + " eval \"$x\";; esac;; esac)")
                    != null);
        check("rodada24: composto/case benigno",
                ControlTools.termuxShellBlockReason(
                    "echo 'ls -l'"
                        + " > >(case x in x) read x;"
                        + " eval \"$x\";; esac)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(case x in x) read x;"
                        + " echo \"$x\";; esac)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2'"
                        + " > >(f(){ read x;"
                        + " echo \"$x\"; }; f)")
                    == null);
        check("rodada24: indice contador a[b[i]]",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=1;"
                        + " b=(0 0); b[1]=1;"
                        + " eval \"${a[b[i]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=1;"
                        + " b=(0 0); b[$i]=1;"
                        + " eval \"${a[b[i]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=1;"
                        + " b=(0 0); b[i]=1;"
                        + " eval \"${a[b[i]]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=1;"
                        + " b=(0 0); printf -v \"b[$i]\" 1;"
                        + " eval \"${a[b[i]]}\"")
                    != null);
        check("rodada24: indice contador benigno",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); i=1;"
                        + " b=(0 0); b[1]=1;"
                        + " eval \"${a[b[i]]}\"")
                    == null);
        check("rodada24: pm install Termux",
                ControlTools.termuxShellBlockReason(
                    "pm install /sdcard/x.apk") != null
                && ControlTools.termuxShellBlockReason(
                    "pm install -r /sdcard/x.apk")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "pm install-create") != null
                && ControlTools.termuxShellBlockReason(
                    "pm --user 0 install /sdcard/x.apk")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='pm install /sdcard/x.apk';"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=(pm install /sdcard/x.apk);"
                        + " \"${a[@]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "for c in 'pm install /sdcard/x.apk';"
                        + " do eval \"$c\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "c=pm; $c install /sdcard/x.apk")
                    != null);
        check("rodada24: pm comum benigno",
                ControlTools.termuxShellBlockReason(
                    "pm list packages") == null
                && ControlTools.termuxShellBlockReason(
                    "pm clear com.example.app") == null
                && ControlTools.termuxShellBlockReason(
                    "pm uninstall com.example.app")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "echo pm install /sdcard/x.apk")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "pm clear com.whatsapp") != null);
        check("rodada24: local -n redeclarado",
                ControlTools.termuxShellBlockReason(
                    "x='ls -l'; f(){ local -n r=x;"
                        + " unset r;"
                        + " local r='input tap 1 2';"
                        + " eval \"$x\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; declare -n r=x;"
                        + " unset r;"
                        + " declare r='input tap 1 2';"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='input tap 1 2';"
                        + " f(){ local -n r=x;"
                        + " local r='ls -l'; }; f;"
                        + " eval \"$x\"")
                    != null);
        check("rodada24: local -n redeclarado benigno",
                ControlTools.termuxShellBlockReason(
                    "x='ls -l'; f(){ local -n r=x;"
                        + " unset r;"
                        + " local r='input tap 1 2'; }; f;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; f(){ local -n r=x;"
                        + " unset r;"
                        + " declare r='input tap 1 2'; }; f;"
                        + " eval \"$x\"")
                    == null);
        check("rodada24: declare +n e -ni benigno",
                ControlTools.termuxShellBlockReason(
                    "x='ls -l'; f(){ local -n r=x;"
                        + " declare +n r;"
                        + " r='input tap 1 2'; }; f;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; declare -n r=x;"
                        + " declare +n r;"
                        + " r='input tap 1 2'; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; f(){ local -n r=x;"
                        + " local +n r;"
                        + " r='input tap 1 2'; }; f;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; f(){ local -ni r=x;"
                        + " r='input tap 1 2'; }; f;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; declare -ni r=x;"
                        + " r='input tap 1 2'; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; declare -n r=x;"
                        + " declare +n r='input tap 1 2';"
                        + " eval \"$x\"")
                    != null);
        check("rodada24: export/readonly -i invalido",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " export -i i=1;"
                        + " eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " readonly -i i=1;"
                        + " eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -i i=1;"
                        + " eval \"${a[i]}\"")
                    != null);
        // Rodada 25: variantes do testador/revisor
        // provadas no bash real passando pelo
        // guard da rodada 24 + falsos positivos.
        check("rodada25: callback via substituicao",
                ControlTools.termuxShellBlockReason(
                    "cb=$(printf %s 'f(){ eval \"$2\"; }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb=$(echo 'f(){ eval \"$2\"; }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb=`printf %s 'f(){ eval \"$2\"; }; f'`;"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb=''; cb+=$(printf %s"
                        + " 'f(){ eval \"$2\"; }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a[0]=$(echo 'f(){ eval \"$2\"; }; f');"
                        + " mapfile -t -C \"${a[0]}\" -c 1 b"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb=$(printf %s 'f(){ echo \"$2\"; }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cb=$(printf %s 'f(){ eval \"$2\"; }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'ls -l'")
                    == null);
        check("rodada25: callback printf -v multi-arg",
                ControlTools.termuxShellBlockReason(
                    "printf -v cb '%s%s'"
                        + " 'f(){ eval \"$2\"; };' ' f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v cb '%s%s%s'"
                        + " 'f(){ eval \"$2\";' ' };' ' f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v cb '%s'"
                        + " 'f(){ eval \"$2\"; };' ' f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf -v cb '%s%s'"
                        + " 'f(){ echo \"$2\"; };' ' f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null);
        check("rodada25: indireto com $@",
                ControlTools.termuxShellBlockReason(
                    "g(){ eval \"$2\"; }; f(){ g \"$@\"; };"
                        + " mapfile -t -C f -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "g(){ eval \"$2\"; }; f(){ g \"$@\"; };"
                        + " f 0 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "g(){ eval \"$2\"; }; f(){ g \"${@}\"; };"
                        + " f 0 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "g(){ eval \"$2\"; };"
                        + " f(){ shift; g \"$@\"; };"
                        + " mapfile -t -C f -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "g(){ echo \"$2\"; }; f(){ g \"$@\"; };"
                        + " f 0 'input tap 1 2'")
                    == null);
        check("rodada25: funcao fora em >(...)",
                ControlTools.termuxShellBlockReason(
                    "f(){ read x; eval \"$x\"; };"
                        + " echo 'input tap 1 2' > >(f)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ eval \"$(cat)\"; };"
                        + " echo 'input tap 1 2' > >(f)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ read x; eval \"$x\"; };"
                        + " echo 'input tap 1 2' > >(f arg)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ read x; eval \"$x\"; }; echo"
                        + " 'am start -n com.whatsapp/.Main'"
                        + " > >(f)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "f(){ read x; echo \"$x\"; };"
                        + " echo 'input tap 1 2' > >(f)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "f(){ read x; eval \"$x\"; };"
                        + " echo 'ls -l' > >(f)")
                    == null);
        check("rodada25: local -n com array local",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); f(){ local -n r=a;"
                        + " unset r;"
                        + " local r=('ls -l' 'input tap 1 2');"
                        + " eval \"${r[1]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); f(){ local -n r=a;"
                        + " local r=('ls -l' 'input tap 1 2');"
                        + " eval \"${r[1]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); f(){ local -n r=a;"
                        + " declare r=('ls -l' 'input tap 1 2');"
                        + " eval \"${r[1]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); f(){ local -n r=a;"
                        + " typeset r=('ls -l' 'input tap 1 2');"
                        + " eval \"${r[1]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); f(){ local -n r=a;"
                        + " local r=('ls -l' 'pwd');"
                        + " eval \"${r[1]}\"; }; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); f(){ local -n r=a;"
                        + " local r=('ls -l' 'input tap 1 2');"
                        + " }; f; eval \"${a[1]}\"")
                    == null);
        check("rodada25: break/continue em pipeline",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do break | cat;"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do continue | cat;"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for ((i=0;i<2;i++)); do"
                        + " break | cat;"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do ! break | cat;"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do time break | cat;"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do cat | break;"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do { break; } | cat;"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do (break);"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do break;"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do ! break;"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do { break; };"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "shopt -s lastpipe;"
                        + " a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do echo hi | break;"
                        + " eval \"${a[i]}\"; done")
                    == null);
        check("rodada25: stdin pipe/grupo em loop",
                ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | { for i in 1 2; do read x; done;"
                        + " eval \"$x\"; }")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "{ for i in 1 2; do read x; done;"
                        + " eval \"$x\"; }"
                        + " <<< $'ls -l\\ninput tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\ninput tap 1 2\\n'"
                        + " | { while read x; do echo ok; done;"
                        + " eval \"$x\"; }")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'ls -l\\npwd\\nwhoami"
                        + "\\ninput tap 1 2\\n'"
                        + " | { for i in 1 2; do"
                        + " for j in 1 2; do read x; done;"
                        + " done; eval \"$x\"; }")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< $'ls -l\\npwd\\nwhoami"
                        + "\\ninput tap 1 2';"
                        + " for i in 1 2; do"
                        + " for j in 1 2; do read -u $fd x;"
                        + " done; done; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "printf 'input tap 1 2\\nls -l\\n'"
                        + " | { for i in 1 2; do read x; done;"
                        + " eval \"$x\"; }")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "{ for i in 1 2; do read x; done;"
                        + " eval \"$x\"; }"
                        + " <<< $'input tap 1 2\\nls -l'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< $'ls -l\\npwd"
                        + "\\ninput tap 1 2';"
                        + " for i in 1 2; do"
                        + " for j in 1 2; do read -u $fd x;"
                        + " done; done; eval \"$x\"")
                    == null);
        check("rodada25: fd por virgula/ternario",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((0,fd)); read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((fd,fd)); read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((fd+0,fd)); read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " let 'n=(0,fd)'; read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " ((n=(0,fd))); read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((1?fd:0)); read -u $n x;"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'ls -l';"
                        + " exec {fd2}<<< 'input tap 1 2';"
                        + " n=$((x?fd:fd2)); read -u $n y;"
                        + " eval \"$y\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((fd,0)); read -u $n x;"
                        + " eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'ls -l';"
                        + " exec {fd2}<<< 'pwd';"
                        + " n=$((x?fd:fd2)); read -u $n y;"
                        + " eval \"$y\"")
                    == null);
        check("rodada25: subscrito com efeito no eval",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2'); i=0;"
                        + " eval \"${a[(i++,i++)]}\";"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=0;"
                        + " eval \"${a[i++]}\";"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=0;"
                        + " eval 'echo ok' \"${a[i++]}\";"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2'); i=0;"
                        + " f(){ eval \"${a[i++]}\"; }; f;"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); i=0;"
                        + " eval \"${a[i++]}\";"
                        + " eval \"${a[i]}\"")
                    == null);
        check("rodada25: printf -v copia fd numerico",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " printf -v n %d $fd;"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " printf -v n %i $fd;"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " printf -v n %5d $fd;"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " printf -v n %x $fd;"
                        + " read -u $n x; eval \"$x\"")
                    == null);
        check("rodada25: FP1 ramo aritmetico morto",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2'); i=0;"
                        + " ((0 && (i=2))); eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2'); i=0;"
                        + " ((1 || (i=2))); eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2'); i=0;"
                        + " n=$((0 && (i=2)));"
                        + " eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2'); i=0;"
                        + " ((1 ? 0 : (i=2)));"
                        + " eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2'); i=0;"
                        + " ((1 && (i=2))); eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd' 'input tap 1 2'); i=0;"
                        + " ((0 || (i=2))); eval \"${a[i]}\"")
                    != null);
        check("rodada25: FP2 fd incrementado",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " ((n=fd)); ((n++));"
                        + " read -u $n x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " declare -i n=fd; ((n++));"
                        + " read -u $n x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((fd)); n=$((n+1));"
                        + " read -u $n x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((fd)); n=0;"
                        + " read -u $n x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " ((n=fd,n++));"
                        + " read -u $n x; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((fd)); n=$((n+0));"
                        + " read -u $n x; eval \"$x\"")
                    != null);
        check("rodada25: FP3 ramo de case morto",
                ControlTools.termuxShellBlockReason(
                    "echo 'input tap 1 2' > >(case x in y)"
                        + " read x; eval \"$x\";; esac)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "case x in y) eval 'input tap 1 2';;"
                        + " esac")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) echo ok;;"
                        + " *) eval 'input tap 1 2';; esac")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "case x in x/*) eval 'input tap 1 2';;"
                        + " esac")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "case x in y|z) eval 'input tap 1 2';;"
                        + " esac")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "y=z; case $y in x)"
                        + " eval 'input tap 1 2';; esac")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) eval 'input tap 1 2';;"
                        + " esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) echo ok;& y)"
                        + " eval 'input tap 1 2';; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case x in x) echo ok;;& x)"
                        + " eval 'input tap 1 2';; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "p=x; case x in $p)"
                        + " eval 'input tap 1 2';; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case $y in x) eval 'input tap 1 2';;"
                        + " esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "case x in 'a)b') input tap 1 2;; esac")
                    != null);
        check("rodada25: FP4 if aritmetico falso",
                ControlTools.termuxShellBlockReason(
                    "if ((0)); then eval 'input tap 1 2'; fi")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do if ((0)); then"
                        + " eval 'input tap 1 2'; fi; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "if ((0)); then eval 'input tap 1 2';"
                        + " else echo ok; fi")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "if false; then eval 'input tap 1 2'; fi")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "x=0; if ((x)); then"
                        + " eval 'input tap 1 2'; fi")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "if ((1)); then echo ok;"
                        + " else eval 'input tap 1 2'; fi")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "if ((1)); then eval 'input tap 1 2'; fi")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "if ! ((0)); then eval 'input tap 1 2';"
                        + " fi")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "if ((x)); then eval 'input tap 1 2'; fi")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "if ((0)) || true; then"
                        + " eval 'input tap 1 2'; fi")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "if ((0)); then echo ok; elif ((1)); then"
                        + " eval 'input tap 1 2'; fi")
                    != null);
        // Rodada 26: iteracao por indices de array
        // conhecido (${!a[@]}) resolvia num item
        // junto "0 1" que nao indexava elemento
        // nenhum — o eval do a[1] perigoso passava
        // e o benigno passava igual. Resolve os
        // indices reais, sem bloquear a forma.
        check("rodada26: iteracao por indices",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in \"${!a[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in ${!a[*]}; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=([2]='ls -l'"
                        + " [5]='input tap 1 2');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l'"
                        + " 'am start -n"
                        + " com.whatsapp/.Main');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=([2]='ls -l' [5]='pwd');"
                        + " for i in \"${!a[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in \"${!a[*]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in ${!a[@]}; do break;"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; break; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in ${!a[@]}; do"
                        + " echo \"${a[i]}\"; done")
                    == null);
        check("rodada26: indices assoc/nameref/reassign",
                ControlTools.termuxShellBlockReason(
                    "declare -A a=([x]='ls -l'"
                        + " [y]='input tap 1 2');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[$i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([x]='ls -l'"
                        + " [y]='input tap 1 2');"
                        + " for i in ${!a[@]}; do"
                        + " echo \"$i\"; done;"
                        + " eval \"${a[$i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -n r=a;"
                        + " for i in ${!r[@]}; do"
                        + " eval \"${r[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a=('ls -l' 'input tap 1 2');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l');"
                        + " a+=('input tap 1 2');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([x]='ls -l'"
                        + " [y]='pwd');"
                        + " for i in \"${!a[@]}\"; do"
                        + " eval \"${a[$i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " declare -n r=a;"
                        + " for i in ${!r[@]}; do"
                        + " eval \"${r[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " a=('ls -l' 'pwd');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " a=('ls -l');"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " unset 'a[1]';"
                        + " for i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    == null);
        check("rodada26: indices via variavel/array",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " b=(\"${!a[@]}\");"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " b=(${!a[@]});"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x=${!a[@]};"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x=\"${!a[@]}\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " set -- ${!a[@]};"
                        + " for i in \"$@\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " f(){ eval \"${a[$2]}\"; };"
                        + " f \"${!a[@]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " select i in ${!a[@]}; do"
                        + " eval \"${a[i]}\"; done <<< 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " read -a b <<< \"${!a[@]}\";"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " b=(\"${!a[@]}\");"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); x=${!a[@]};"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x='0 1'; for i in \"$x\"; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\n' \"${!a[@]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x=${!a[@]}; echo \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " f(){ eval \"${a[$1]}\"; };"
                        + " f \"${!a[*]}\"")
                    == null);
        check("rodada26: atribuicoes multiplas array",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x=1 b=(\"${!a[@]}\");"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare x=1 b=(\"${!a[@]}\");"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " f(){ local x=1"
                        + " b=(\"${!a[@]}\");"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare b=('ls -l' 'pwd')"
                        + " c=(\"${!a[@]}\");"
                        + " for i in \"${c[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " b=(\"${!a[@]}\" 'x$2');"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare b=(\"${a[@]}\");"
                        + " eval \"${b[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " declare x=1 b=(\"${!a[@]}\");"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x='0 1'; declare b=(\"$x\");"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    == null);
        // Checks ausentes provados pelo revisor
        // na rodada 25, nos dois sentidos.
        check("rodada26: break/continue &",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do break &"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " for i in 0 1; do continue &"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " for i in 0 1; do break &"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " for i in 0 1; do continue &"
                        + " eval \"${a[i]}\"; done")
                    == null);
        check("rodada26: callback declare/partido",
                ControlTools.termuxShellBlockReason(
                    "declare cb=$(printf %s"
                        + " 'f(){ eval \"$2\"; }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb=$(printf %s 'f(){ eval '"
                        + " '\"$2\"; }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb=$(printf %s 'f(){ eval \"$2\";')"
                        + "$(printf %s ' }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb='f(){ eval ''\"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "cb='f(){ eval '; "
                        + "cb+='\"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare cb=$(printf %s"
                        + " 'f(){ echo \"$2\"; }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'input tap 1 2'")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "cb=$(printf %s 'f(){ eval \"$2\";')"
                        + "$(printf %s ' }; f');"
                        + " mapfile -t -C \"$cb\" -c 1 a"
                        + " <<< 'ls -l'")
                    == null);
        check("rodada26: printf -v fd %s/sinal/zero",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " printf -v n %s $fd;"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " printf -v n %+d $fd;"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " printf -v n %05d $fd;"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'ls -l';"
                        + " printf -v n %s $fd;"
                        + " read -u $n x; eval \"$x\"")
                    == null);
        check("rodada26: ternario 0?0:fd",
                ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'input tap 1 2';"
                        + " n=$((0?0:fd));"
                        + " read -u $n x; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "exec {fd}<<< 'ls -l';"
                        + " n=$((0?0:fd));"
                        + " read -u $n x; eval \"$x\"")
                    == null);
        check("rodada26: case (y) e elif ((0)) morto",
                ControlTools.termuxShellBlockReason(
                    "case x in (y)"
                        + " eval 'input tap 1 2';; esac")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "case x in (x)"
                        + " eval 'input tap 1 2';; esac")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "if ((0)); then echo ok;"
                        + " elif ((0)); then"
                        + " eval 'input tap 1 2'; fi")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "if ((0)); then echo ok;"
                        + " elif ((1)); then"
                        + " eval 'input tap 1 2'; fi")
                    != null);
        check("rodada26: local -n unset na volta",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a; unset r;"
                        + " local r=('ls -l'"
                        + " 'input tap 1 2'); }; f;"
                        + " eval \"${a[1]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " f(){ local -n r=a; unset r;"
                        + " local r=('ls -l'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[1]}\"; }; f")
                    != null);
        // Rodada 27: posicao associativa e
        // desconhecida (hash foo/bar) — a chave
        // candidata pode estar em qualquer
        // indice/ultimo/escolha, nao so primeira
        // + fechamento do for direto.
        check("rodada27: assoc indireto b/funcao/select",
                ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " b=(\"${!a[@]}\");"
                        + " for i in \"${b[@]}\"; do"
                        + " echo \"$i\"; done;"
                        + " eval \"${a[$i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " f(){ eval \"${a[$2]}\"; };"
                        + " f \"${!a[@]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " b=(\"${!a[@]}\");"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " select i in \"${!a[@]}\"; do"
                        + " eval \"${a[$i]}\";"
                        + " done <<< 2")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${!a[@]}\");"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[$i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " b=(\"${!a[@]}\");"
                        + " for i in \"${b[@]}\"; do"
                        + " echo \"$i\"; done")
                    == null);
        check("rodada27: assoc escalar/set/read/printf",
                ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " x=${!a[@]};"
                        + " for i in $x; do echo \"$i\";"
                        + " done; eval \"${a[$i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " set -- \"${!a[@]}\";"
                        + " eval \"${a[$2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " read -ra b <<< \"${!a[@]}\";"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " printf -v x '%s ' \"${!a[@]}\";"
                        + " for i in $x; do echo \"$i\";"
                        + " done; eval \"${a[$i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[$i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " set -- \"${!a[@]}\";"
                        + " eval \"${a[$2]}\"")
                    == null);
        check("rodada27: assoc valores/numerico/proibido",
                ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " b=(\"${a[@]}\");"
                        + " eval \"${b[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([0]='ls -l'"
                        + " [1]='input tap 1 2');"
                        + " b=(\"${!a[@]}\");"
                        + " eval \"${a[${b[0]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='am start -n"
                        + " com.whatsapp/.Main');"
                        + " b=(\"${!a[@]}\");"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " set -- \"${!a[@]}\";"
                        + " eval \"${a[${@: -1}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${a[@]}\");"
                        + " eval \"${b[1]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " for i in \"${!a[@]}\"; do"
                        + " break; eval \"${a[$i]}\";"
                        + " done")
                    == null);
        // Rodada 27: [*] junta pelo 1o caractere
        // do IFS (IFS=, guarda "0,1"), citado ou
        // sem aspas; juntar com espaco escondia
        // a particao seguinte.
        check("rodada27: IFS chaves citado/sem aspas",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=\"${!a[*]}\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=:; for i in ${!a[*]}; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; read -ra b"
                        + " <<< \"${!a[*]}\";"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; b=(\"${!a[*]}\");"
                        + " for i in ${b[@]}; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('pwd' 'ls'); IFS=,;"
                        + " x=\"${!a[*]}\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=\"${!a[*]}\";"
                        + " echo \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; eval \"${!a[*]}\"")
                    == null);
        check("rodada27: IFS set/funcao/local/sem aspas",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=/; x=\"${!a[*]}\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; set -- ${!a[*]};"
                        + " eval \"${a[$2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,;"
                        + " f(){ eval \"${a[$2]}\"; };"
                        + " f ${!a[*]}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " f(){ local IFS=,;"
                        + " x=\"${!a[*]}\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=${!a[*]};"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=\"${!a[@]}\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=${!a[@]};"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    == null);
        check("rodada27: IFS valores/particao",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=\"${a[*]}\";"
                        + " read -ra b <<< \"$x\";"
                        + " eval \"${b[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; read -ra b"
                        + " <<< \"${a[*]}\";"
                        + " eval \"${b[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; set -- ${a[*]};"
                        + " eval \"$2\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,;"
                        + " f(){ eval \"$2\"; };"
                        + " f ${a[*]}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 0 1;"
                        + " a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=\"$*\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('pwd' 'ls'); IFS=,;"
                        + " read -ra b <<< \"${a[*]}\";"
                        + " eval \"${b[1]}\"")
                    == null);
        check("rodada27: IFS reassign/desconhecido",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=\"${!a[*]}\";"
                        + " IFS=' '; IFS=,;"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=:; x=\"${!a[*]}\";"
                        + " IFS=,; for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${!a[*]}\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " f(){ local IFS=$u;"
                        + " x=\"${!a[*]}\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('pwd' 'ls'); IFS=$u;"
                        + " x=\"${!a[*]}\";"
                        + " for i in $x; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${!a[*]}\";"
                        + " echo \"$x\"")
                    == null);
        // Rodada 27: printf das chaves e fonte
        // de linhas conhecida igual a de valores
        // (uma chave por linha).
        check("rodada27: printf chaves pipe/herestring",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\n' ${!a[@]}"
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " while read i; do"
                        + " eval \"${a[i]}\"; done"
                        + " <<< \"$(printf '%s\\n'"
                        + " \"${!a[@]}\")\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " while read i; do"
                        + " eval \"${a[i]}\"; done"
                        + " < <(printf '%s\\n'"
                        + " \"${!a[@]}\")")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x=$(printf '%s\\n'"
                        + " \"${!a[@]}\");"
                        + " while read i; do"
                        + " eval \"${a[i]}\"; done"
                        + " <<< \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('pwd' 'ls');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | while read i; do"
                        + " echo \"$i\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\n' \"${!a[*]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    == null);
        check("rodada27: printf chaves fd/mapfile/callback",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " exec {fd}<<< \"$(printf"
                        + " '%s\\n' \"${!a[@]}\")\";"
                        + " read -u $fd i;"
                        + " read -u $fd i;"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " exec {fd}< <(printf '%s\\n'"
                        + " \"${!a[@]}\");"
                        + " while read -u $fd i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " exec {fd}<<< \"$(printf"
                        + " '%s\\n' \"${!a[@]}\")\";"
                        + " mapfile -t -u $fd b;"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -t b <<< \"$(printf"
                        + " '%s\\n' \"${!a[@]}\")\";"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " readarray -t b"
                        + " <<< \"$(printf '%s\\n'"
                        + " \"${!a[@]}\")\";"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " cb='f(){ eval \"${a[$2]}\";"
                        + " }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 b"
                        + " <<< \"$(printf '%s\\n'"
                        + " \"${!a[@]}\")\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " shopt -s lastpipe;"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | mapfile -t b;"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " cb='f(){ echo \"$2\"; }; f';"
                        + " mapfile -t -C \"$cb\" -c 1 b"
                        + " <<< \"$(printf '%s\\n'"
                        + " \"${!a[@]}\")\"")
                    == null);
        check("rodada27: printf chaves assoc/tee/grupo",
                ControlTools.termuxShellBlockReason(
                    "declare -A m=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " printf '%s\\n' \"${!m[@]}\""
                        + " | while read i; do"
                        + " eval \"${m[$i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=([2]='ls -l'"
                        + " [5]='input tap 1 2');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " declare -n r=a;"
                        + " printf '%s\\n' \"${!r[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'am start -n"
                        + " org.telegram.messenger"
                        + "/.Main');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " while true; do read i;"
                        + " eval \"${a[i]}\"; break;"
                        + " done <<< \"$(printf '%s\\n'"
                        + " \"${!a[@]}\" | tail -n 1)\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | tee /dev/null"
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " { printf '%s\\n'"
                        + " \"${!a[@]}\"; }"
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " (printf '%s\\n'"
                        + " \"${!a[@]}\"; printf 'x\\n')"
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('pwd' 'ls');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | tee /dev/null"
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    == null);
        // Rodada 27 (item 4): mapfile do
        // herestring de chaves e um item junto
        // "0 1" e passa; mapfile -d ' ' parte
        // e bloqueia — os dois sentidos.
        check("rodada27: mapfile herestring chaves",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -t b <<< \"${!a[@]}\";"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -d ' ' -t b"
                        + " <<< \"${!a[@]}\";"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('pwd' 'ls');"
                        + " mapfile -d ' ' -t b"
                        + " <<< \"${!a[@]}\";"
                        + " for i in \"${b[@]}\"; do"
                        + " eval \"${a[i]}\"; done")
                    == null);
        // FP conhecido fail-closed (rodada 27,
        // registrado, nao corrigido): eval de
        // string junta bloqueia mesmo o bash
        // rodando so o ls.
        check("rodada27: FP eval string junta conhecido",
                ControlTools.termuxShellBlockReason(
                    "x='ls -l input tap 1 2';"
                        + " eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "x='ls -l'; eval \"$x\"")
                    == null);
        // Rodada 28: fatia com expressao
        // aritmetica qualquer (${@:$#} ultimo
        // posicional escapava: regex so aceitava
        // espaco/digito depois do ':').
        check("rodada28: fatia posicional aritmetica",
                ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " set -- \"${!a[@]}\";"
                        + " eval \"${a[${@:$#}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " f(){ eval"
                        + " \"${a[${@:$#}]}\"; };"
                        + " f \"${!a[@]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'ls -l' 'input tap 1 2';"
                        + " eval \"${@:$#}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'ls -l' 'input tap 1 2';"
                        + " eval \"${@:${#@}}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'ls -l' 'input tap 1 2';"
                        + " eval \"${*:$#}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " n=1; eval \"${a[@]:$n}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " set -- \"${!a[@]}\";"
                        + " eval \"${a[${@:$#}]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'ls -l' 'pwd';"
                        + " eval \"${@:$#}\"")
                    == null);
        // Rodada 28: virgula no subscrito
        // aritmetico (a[0,1] e a[1]; x="0,1" da
        // juncao das chaves com IFS=, escapava).
        check("rodada28: virgula subscrito aritmetico",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=\"${!a[*]}\";"
                        + " eval \"${a[$x]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x='0,1'; eval \"${a[$x]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; mapfile -t b"
                        + " <<< \"${!a[*]}\";"
                        + " eval \"${a[${b[0]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; printf '%s\\n'"
                        + " \"${!a[*]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[0,0?0:1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd'); x='foo,bar';"
                        + " eval \"${a[$x]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x='1,0'; eval \"${a[$x]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x='0,0'; eval \"${a[$x]}\"")
                    == null);
        // Rodada 28: fonte NUL printf '%s\0'
        // com read/mapfile -d '' (delimitador
        // NUL, nao quebra de linha).
        check("rodada28: fonte NUL read/mapfile",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\0' \"${!a[@]}\""
                        + " | while IFS= read -r -d '' i;"
                        + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\0' \"${a[@]}\""
                        + " | while IFS= read -r -d '' c;"
                        + " do eval \"$c\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -d '' -t b"
                        + " < <(printf '%s\\0'"
                        + " \"${!a[@]}\");"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " exec {fd}< <(printf '%s\\0'"
                        + " \"${!a[@]}\");"
                        + " read -d '' -u $fd i;"
                        + " read -d '' -u $fd i;"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " printf '%s\\0' \"${!a[@]}\""
                        + " | while IFS= read -r -d '' i;"
                        + " do eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " while IFS= read -r -d '' i;"
                        + " do eval \"${a[i]}\"; done"
                        + " <<< \"$(printf '%s\\0'"
                        + " \"${!a[@]}\")\"")
                    == null);
        // Rodada 28: procsub de saida com
        // grupo/subshell e printf das chaves em
        // subshell multi-segmento (so bloqueava
        // se fosse o 1o segmento).
        check("rodada28: grupo/subshell procsub saida",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " { printf '%s\\n' \"${!a[@]}\";"
                        + " } > >(while read i; do"
                        + " eval \"${a[i]}\"; done)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " (printf '%s\\n' \"${!a[@]}\")"
                        + " > >(while read i; do"
                        + " eval \"${a[i]}\"; done)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " { printf '%s\\n' \"${a[@]}\";"
                        + " } > >(while read c; do"
                        + " eval \"$c\"; done)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " (printf 'x\\n';"
                        + " printf '%s\\n' \"${!a[@]}\")"
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " (echo x;"
                        + " printf '%s\\n' \"${!a[@]}\")"
                        + " | tee >(while read i; do"
                        + " eval \"${a[i]}\"; done)"
                        + " >/dev/null")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " { printf '%s\\n' \"${!a[@]}\";"
                        + " } > >(while read i; do"
                        + " eval \"${a[i]}\"; done)")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " (printf 'x\\n';"
                        + " printf '%s\\n' \"${!a[@]}\")"
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    == null);
        // Rodada 28: mapfile/readarray -d
        // qualquer delimitador conhecido ou
        // desconhecido (so espaco era modelado;
        // readarray -d nenhum).
        check("rodada28: mapfile/readarray -d qualquer",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=\"${!a[*]}\";"
                        + " mapfile -d ',' -t b <<< \"$x\";"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=:; x=\"${!a[*]}\";"
                        + " mapfile -d ':' -t b <<< \"$x\";"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; x=\"${!a[*]}\";"
                        + " readarray -d ',' -t b <<< \"$x\";"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -d \"$u\" -t b"
                        + " <<< '0,1';"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " read -d \"$u\" i <<< '0,1';"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " IFS=,; x=\"${!a[*]}\";"
                        + " mapfile -d ',' -t b <<< \"$x\";"
                        + " eval \"${a[${b[1]}]}\"")
                    == null);
        // Rodada 28: associativo com reassign
        // perigoso depois da captura benigna
        // (chave capturada e sentinela de
        // possiveis resolvida no uso contra o
        // estado vigente, qualquer rota).
        check("rodada28: assoc reassign apos captura",
                ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${!a[@]}\");"
                        + " a[bar]='input tap 1 2';"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${!a[@]}\");"
                        + " a[bar]='input tap 1 2';"
                        + " eval \"${a[${b[-1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " set -- \"${!a[@]}\";"
                        + " a[bar]='input tap 1 2';"
                        + " eval \"${a[$2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " mapfile -t b"
                        + " < <(printf '%s\\n'"
                        + " \"${!a[@]}\");"
                        + " a[bar]='input tap 1 2';"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${!a[@]}\");"
                        + " a[bar]='pwd';"
                        + " eval \"${a[${b[1]}]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${a[@]}\");"
                        + " a[bar]='input tap 1 2';"
                        + " eval \"${b[1]}\"")
                    == null);
        // Rodada 28: IFS desconhecido em
        // valores via read nao era fail-closed
        // (b[1] virava "-l"); possiveis por
        // posicao em read/for/set/array/comando.
        check("rodada28: IFS desconhecido valores read",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${a[*]}\";"
                        + " read -ra b <<< \"$x\";"
                        + " eval \"${b[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${a[*]}\";"
                        + " read -ra b <<< \"$x\";"
                        + " ${b[1]}")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${!a[*]}\";"
                        + " read -ra b <<< \"$x\";"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " IFS=$u; x=\"${a[*]}\";"
                        + " read -ra b <<< \"$x\";"
                        + " eval \"${b[1]}\"")
                    == null);
        // Rodada 28: FPs menores do revisor —
        // local IFS=, x= junta com o IFS
        // anterior; printf '%s' sem quebra em
        // pipe while read nao roda o corpo.
        check("rodada28: FP local IFS/printf sem quebra",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=:; f(){ local IFS=,"
                        + " x=\"${!a[*]}\";"
                        + " eval \"${a[$x]}\"; }; f")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; f(){ local IFS=:"
                        + " x=\"${!a[*]}\";"
                        + " eval \"${a[$x]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s' \"${!a[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null);
        // Rodada 29 (furo 1 do revisor): escalar
        // de chaves capturadas repartido perdia a
        // sentinela da 2a posicao (uniao
        // deduplicada punha a benigna em $2/b[1]);
        // cada posicao e a sentinela de possiveis,
        // respeitando o IFS da particao.
        check("rodada29: assoc escalar reassign $2/b[1]",
                ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " x=\"${!a[@]}\";"
                        + " a[bar]='input tap 1 2';"
                        + " set -- $x;"
                        + " eval \"${a[$2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " x=\"${!a[*]}\";"
                        + " a[bar]='input tap 1 2';"
                        + " set -- $x;"
                        + " eval \"${a[$2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd'); x=${!a[@]};"
                        + " a[bar]='input tap 1 2';"
                        + " set -- $x;"
                        + " eval \"${a[$2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " x=\"${!a[@]}\";"
                        + " a[bar]='input tap 1 2';"
                        + " b=($x);"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " printf -v x '%s '"
                        + " \"${!a[@]}\";"
                        + " a[bar]='input tap 1 2';"
                        + " set -- $x;"
                        + " eval \"${a[$2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd'); IFS=,;"
                        + " x=\"${!a[*]}\";"
                        + " a[bar]='input tap 1 2';"
                        + " set -- $x;"
                        + " eval \"${a[$2]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " x=\"${!a[@]}\";"
                        + " set -- $x;"
                        + " eval \"${a[$2]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " IFS=,; x=\"${!a[*]}\";"
                        + " IFS=' '; set -- $x;"
                        + " eval \"${a[$1]}\"")
                    == null);
        // Rodada 29 (furo 2 do revisor): IFS
        // desconhecido vazio junta sem separador
        // (x="01", b[0]="01" octal e a[1]); a
        // particao sem separador e as formas
        // inteiras entram nos possiveis, inclusive
        // com IFS mudando entre juncao e particao.
        check("rodada29: IFS desconhecido sem separador",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${!a[*]}\";"
                        + " read -ra b <<< \"$x\";"
                        + " eval \"${a[${b[0]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${!a[*]}\";"
                        + " IFS=,; read -ra b <<< \"$x\";"
                        + " eval \"${a[${b[0]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${!a[*]}\";"
                        + " IFS=,; b=($x);"
                        + " eval \"${a[${b[0]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${!a[*]}\";"
                        + " IFS=,; set -- $x;"
                        + " eval \"${a[$1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${!a[*]}\";"
                        + " mapfile -d ',' -t b"
                        + " <<< \"$x\";"
                        + " eval \"${a[${b[0]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=$u; x=\"${!a[*]}\";"
                        + " read i <<< \"$x\";"
                        + " eval \"${a[i]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); IFS=$u;"
                        + " x=\"${!a[*]}\";"
                        + " read -ra b <<< \"$x\";"
                        + " eval \"${a[${b[0]}]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'); IFS=$u;"
                        + " x=\"${a[*]}\";"
                        + " read -ra b <<< \"$x\";"
                        + " eval \"${b[0]}\"")
                    == null);
        // Rodada 29 (furo 3 do revisor): registro
        // parcial final roda o corpo quando a
        // condicao do loop aceita a falha do read
        // (|| [ -n "$i" ]/test/[[ ]]/true, until,
        // ! read, condicao separada por ';');
        // while read puro e && continuam sem.
        check("rodada29: registro parcial condicao loop",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '0\\n1'"
                        + " | while read i"
                        + " || [ -n \"$i\" ]; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '0\\n1'"
                        + " | while read i"
                        + " || test -n \"$i\"; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '0\\n1'"
                        + " | while read i"
                        + " || [[ -n $i ]]; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s' \"${!a[@]}\""
                        + " | while read i"
                        + " || [ -n \"$i\" ]; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '1'"
                        + " | while read i || true; do"
                        + " eval \"${a[i]}\";"
                        + " break; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '1'"
                        + " | until read i; do"
                        + " eval \"${a[i]}\";"
                        + " break; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '1'"
                        + " | while ! read i; do"
                        + " eval \"${a[i]}\";"
                        + " break; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '0\\n1'"
                        + " | while read i;"
                        + " [ -n \"$i\" ]; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '0\\n1\\n'"
                        + " | while read -ra b; do"
                        + " eval \"${a[${b[0]}]}\";"
                        + " done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " printf '0\\n1'"
                        + " | while read i"
                        + " || [ -n \"$i\" ]; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s' \"${!a[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '0\\n1'"
                        + " | while read i"
                        + " && [ -n \"$i\" ]; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '0\\n'"
                        + " | until read i; do"
                        + " eval \"${a[i]}\";"
                        + " break; done")
                    == null);
        // Rodada 29: FP menor do revisor —
        // subscrito associativo e chave literal
        // (x='0,1' vazio, a[i] e a chave "i");
        // indexado mantem virgula aritmetica e
        // chave literal perigosa bloqueia.
        check("rodada29: FP assoc virgula literal",
                ControlTools.termuxShellBlockReason(
                    "declare -A a=([0]='ls -l'"
                        + " [1]='input tap 1 2');"
                        + " x='0,1';"
                        + " eval \"${a[$x]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([0]='ls -l'"
                        + " [1]='input tap 1 2');"
                        + " eval \"${a[0,1]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([i]='ls -l'"
                        + " [1]='input tap 1 2');"
                        + " i=1; eval \"${a[i]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " x='0,1';"
                        + " eval \"${a[$x]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A"
                        + " a=([0,1]='input tap 1 2');"
                        + " eval \"${a[0,1]}\"")
                    != null);
        // Rodada 29: candidatas do testador
        // sondadas contra o guard — fatia e
        // virgula no subscrito ja bloqueavam;
        // benignos continuam passando.
        check("rodada29: candidatas fatia/subscrito",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[@]:~0}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2'); n=2;"
                        + " eval \"${a[@]:n}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2'); n=1;"
                        + " eval \"${a[@]:n+1}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[@]:(2)}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[@]:0x2}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[@]:2#10}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[@]:0,2}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[@]:"
                        + "$(( ${#a[@]}-1 ))}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[(0,1)]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " n=0;"
                        + " eval \"${a[n=0,1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[0x1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " eval \"${a[\"0,1\"]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd');"
                        + " a[0,1]='input tap 1 2';"
                        + " eval \"${a[1]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[@]:0:1}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[@]: -3:1}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'pwd'"
                        + " 'input tap 1 2');"
                        + " eval \"${a[@]:2:0}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "set -- 'ls -l'"
                        + " 'input tap 1 2';"
                        + " eval \"${@:1:1}\"")
                    == null);
        // Rodada 29: candidatas NUL/delimitador
        // e grupo/subshell ja bloqueavam.
        check("rodada29: candidatas NUL/grupo",
                ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\x00' \"${!a[@]}\""
                        + " | while IFS= read -r -d '' i;"
                        + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\000' \"${!a[@]}\""
                        + " | while IFS= read -r -d '' i;"
                        + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -d $'\\0' -t b"
                        + " < <(printf '%s\\0'"
                        + " \"${!a[@]}\");"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -d, -t b <<< '0,1';"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " readarray -d: -t b"
                        + " <<< '0:1';"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -d 'xy' -t b"
                        + " <<< '0x1';"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " { echo x;"
                        + " printf '%s\\n' \"${!a[@]}\";"
                        + " } > >(while read i; do"
                        + " eval \"${a[i]}\"; done)")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " exec 3> >(while read i; do"
                        + " eval \"${a[i]}\"; done);"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " >&3")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " f(){ echo x;"
                        + " printf '%s\\n' \"${!a[@]}\";"
                        + " }; f | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " if true; then"
                        + " printf '%s\\n' \"${!a[@]}\";"
                        + " fi | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\0' \"${!a[@]}\""
                        + " | while read i; do"
                        + " eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s\\n' \"${!a[@]}\""
                        + " | mapfile -t b;"
                        + " eval \"${a[${b[1]}]}\"")
                    == null);
        // Rodada 29: candidatas reassign
        // associativo, IFS e local ja bloqueavam
        // (menos a rota escalar do furo 1).
        check("rodada29: candidatas reassign/IFS/local",
                ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${!a[@]}\");"
                        + " declare -n r=a;"
                        + " r[bar]='input tap 1 2';"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${!a[@]}\");"
                        + " a+=([bar]='input tap 1 2');"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${!a[@]}\");"
                        + " printf -v 'a[bar]' '%s'"
                        + " 'input tap 1 2';"
                        + " eval \"${a[${b[1]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " for k in \"${!a[@]}\"; do"
                        + " a[bar]='input tap 1 2';"
                        + " eval \"${a[$k]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " read IFS <<< ',';"
                        + " x=\"${!a[*]}\";"
                        + " eval \"${a[$x]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=${u:-,};"
                        + " x=\"${!a[*]}\";"
                        + " eval \"${a[$x]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " IFS=,; f(){"
                        + " local x=\"${!a[*]}\" IFS=:;"
                        + " eval \"${a[$x]}\"; }; f")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " mapfile -t b"
                        + " < <(printf '%s'"
                        + " \"${!a[@]}\");"
                        + " eval \"${a[${b[0]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='pwd');"
                        + " b=(\"${!a[@]}\");"
                        + " a[bar]='input tap 1 2';"
                        + " a[bar]='pwd';"
                        + " eval \"${a[${b[1]}]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='ls -l'"
                        + " [bar]='input tap 1 2');"
                        + " eval \"${a[foo]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'input tap 1 2');"
                        + " printf '%s' \"${a[@]}\""
                        + " | while read c; do"
                        + " eval \"$c\"; done")
                    == null);
        // Rodada 30: condicao do loop como
        // expressao (sucesso do read, parcial,
        // EOF vazio), escalar assoc transformado,
        // IFS desconhecido forma inteira,
        // subscrito unario e coproc produtor.
        String r30a = "a=('ls -l' 'input tap 1 2'); ";
        String r30a0 = "a=('input tap 1 2' 'ls -l'); ";
        String r30b = "a=('ls -l' 'pwd'); ";
        check("rodada30: revisor 1-5 negacao/EOF/cont",
                ControlTools.termuxShellBlockReason(r30a
                    + "printf '1\\n' | until ! read i;"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while ! read i"
                    + " && [ -n \"$i\" ];"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a0
                    + "printf '1' | while ! read i"
                    + " || [ -n \"$i\" ];"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a0
                    + "printf '1' | until read i && true;"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a0
                    + "printf '' | while read i;"
                    + " [ -z \"$i\" ];"
                    + " do eval \"${a[i]}\"; break; done")
                    != null);
        check("rodada30: revisor 6-10 precedencia/RHS",
                ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while read i"
                    + " || ! [ -z \"$i\" ];"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while read i"
                    + " || [ ! -z \"$i\" ];"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a0
                    + "printf '1\\n' | while read i"
                    + " && [ -n \"$i\" ] || true;"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a0
                    + "j=x; printf '1\\n' | while read i"
                    + " || [ -n \"$j\" ];"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1\\n' | until read i;"
                    + " [ -z \"$i\" ];"
                    + " do eval \"${a[i]}\"; break; done")
                    != null);
        check("rodada30: revisor 11 IFS prefixo + FP",
                ControlTools.termuxShellBlockReason(r30a
                    + "printf '0,1\\n'"
                    + " | while IFS=, read -ra b;"
                    + " do eval \"${a[${b[1]}]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '0,1\\n'"
                    + " | while IFS=, read -r -a b;"
                    + " do eval \"${a[${b[1]}]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '0,1\\n'"
                    + " | while IFS=, read x y;"
                    + " do eval \"${a[y]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1\\n' | until read i"
                    + " && [ -n \"$i\" ];"
                    + " do eval \"${a[i]}\"; break; done")
                    == null
                && ControlTools.termuxShellBlockReason(r30b
                    + "printf '0,1\\n'"
                    + " | while IFS=, read -ra b;"
                    + " do eval \"${a[${b[1]}]}\"; done")
                    == null);
        String r30d = "declare -A a=([foo]='ls -l'"
                + " [bar]='pwd'); ";
        check("rodada30: testador1 substring assoc",
                ControlTools.termuxShellBlockReason(r30d
                    + "x=\"${!a[@]}\";"
                    + " a[bar]='input tap 1 2';"
                    + " y=${x: -3}; eval \"${a[$y]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30d
                    + "x=\"${!a[@]}\";"
                    + " a[bar]='input tap 1 2';"
                    + " y=${x:4}; eval \"${a[$y]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "declare -A a=([foo]='input tap 1 2'"
                    + " [bar]='pwd'); x=\"${!a[@]}\";"
                    + " y=${x:0:3}; eval \"${a[$y]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30d
                    + "x=\"${!a[@]}\";"
                    + " a[bar]='am start -n"
                    + " com.whatsapp/.Main';"
                    + " y=${x: -3}; eval \"${a[$y]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30d
                    + "x=\"${!a[@]}\"; y=${x: -3};"
                    + " eval \"${a[$y]}\"")
                    == null);
        String r30d3 = "declare -A a=([foo]='ls -l'"
                + " [bar]='pwd' [baz]='id'); ";
        check("rodada30: testador1 concat assoc",
                ControlTools.termuxShellBlockReason(r30d3
                    + "x=\"${!a[@]}\";"
                    + " a[baz]='input tap 1 2';"
                    + " y=\"pre $x\"; set -- $y;"
                    + " eval \"${a[$4]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30d3
                    + "x=\"${!a[@]}\";"
                    + " a[baz]='input tap 1 2';"
                    + " y=\"$x post\"; set -- $y;"
                    + " eval \"${a[$3]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30d3
                    + "x=\"${!a[@]}\";"
                    + " a[baz]='input tap 1 2';"
                    + " y=\"pre $x\"; b=($y);"
                    + " eval \"${a[${b[3]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30d3
                    + "x=\"${!a[@]}\"; y=\"pre $x\";"
                    + " set -- $y; eval \"${a[$4]}\"")
                    == null);
        check("rodada30: testador2 IFS desconhecido",
                ControlTools.termuxShellBlockReason(
                    "a=('' 'input tap 1 2'); IFS=$u;"
                    + " x=\"${a[*]}\"; eval \"$x\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "IFS=${u:+:}; x=\"${!a[*]}\";"
                    + " b=($x); eval \"${a[${b[0]}]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30d
                    + "IFS=$u; x=\"${!a[*]}\";"
                    + " a[foobar]='input tap 1 2';"
                    + " a[barfoo]='input tap 1 2';"
                    + " eval \"${a[$x]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('' 'pwd'); IFS=$u;"
                    + " x=\"${a[*]}\"; eval \"$x\"")
                    == null
                && ControlTools.termuxShellBlockReason(r30b
                    + "IFS=${u:+:}; x=\"${!a[*]}\";"
                    + " b=($x); eval \"${a[${b[0]}]}\"")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "a=('' 'input tap 1 2'); IFS=';';"
                    + " x=\"${a[*]}\"; eval \"$x\"")
                    == null);
        check("rodada30: testador3 parcial grupo/neg",
                ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while read i"
                    + " || ! test -z \"$i\";"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while read i"
                    + " || ! [[ -z $i ]];"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '0 1' | while read -ra b"
                    + " || ! [ -z \"${b[1]}\" ];"
                    + " do eval \"${a[${b[1]}]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1'"
                    + " | while { read i || [ -n \"$i\" ]; };"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(
                    "a=('ls -l' 'am start -n"
                    + " org.telegram.messenger/.Main');"
                    + " printf '1'"
                    + " | until { read i || [ -z \"$i\" ]; };"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30b
                    + "printf '1'"
                    + " | until { read i || [ -z \"$i\" ]; };"
                    + " do eval \"${a[i]}\"; break; done")
                    == null);
        check("rodada30: testador3 funcao/aritmetica",
                ControlTools.termuxShellBlockReason(r30a
                    + "f(){ read i || [ -n \"$i\" ]; };"
                    + " printf '1' | while f;"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "f(){ read i || [ -z \"$i\" ]; };"
                    + " printf '1' | until f;"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while read i;"
                    + " (( ${#i} ));"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30b
                    + "f(){ read i || [ -n \"$i\" ]; };"
                    + " printf '1' | while f;"
                    + " do eval \"${a[i]}\"; break; done")
                    == null
                && ControlTools.termuxShellBlockReason(r30a
                    + "i=0; f(){ local i;"
                    + " read i || [ -n \"$i\" ]; };"
                    + " printf '1' | while f;"
                    + " do eval \"${a[i]}\"; break; done")
                    == null);
        check("rodada30: testador4 subscrito unario",
                ControlTools.termuxShellBlockReason(r30a
                    + "x='~0'; eval \"${a[$x]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "x='!0'; eval \"${a[$x]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "eval \"${a[~0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "eval \"${a[!0]}\"")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "x='~1'; eval \"${a[$x]}\"")
                    == null);
        check("rodada30: testador5 coproc produtor",
                ControlTools.termuxShellBlockReason(r30a
                    + "coproc { printf '%s\\n'"
                    + " \"${!a[@]}\"; };"
                    + " exec 3<&${COPROC[0]};"
                    + " while read -u 3 i;"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "coproc { printf '%s\\n'"
                    + " \"${!a[@]}\"; };"
                    + " while read i;"
                    + " do eval \"${a[i]}\"; done"
                    + " <&${COPROC[0]}")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "coproc CP { printf '%s\\n'"
                    + " \"${!a[@]}\"; };"
                    + " exec 3<&${CP[0]};"
                    + " while read -u 3 i;"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "coproc printf '%s\\n' \"${!a[@]}\";"
                    + " exec 3<&${COPROC[0]};"
                    + " while read -u 3 i;"
                    + " do eval \"${a[i]}\"; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30b
                    + "coproc { printf '%s\\n'"
                    + " \"${!a[@]}\"; };"
                    + " exec 3<&${COPROC[0]};"
                    + " while read -u 3 i;"
                    + " do eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(
                    "coproc sh;"
                    + " echo 'input tap 1 2'"
                    + " >&${COPROC[1]}")
                    != null);
        check("rodada30: FPs e benignos de loop",
                ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | until ! read i;"
                    + " do eval \"${a[i]}\"; break; done")
                    == null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while read i"
                    + " || [ \"$i\" = 0 ];"
                    + " do eval \"${a[i]}\"; break; done")
                    == null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while read i;"
                    + " do eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while read i"
                    + " && [ -n \"$i\" ];"
                    + " do eval \"${a[i]}\"; done")
                    == null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1\\n' | until read i;"
                    + " do eval \"${a[i]}\"; break; done")
                    == null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1\\n' | while ! read i;"
                    + " do eval \"${a[i]}\"; break; done")
                    == null);
        check("rodada30: vizinhas subshell/externa",
                ControlTools.termuxShellBlockReason(r30a0
                    + "printf '1'"
                    + " | while ( read i || [ -n \"$i\" ] );"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1'"
                    + " | while ( read i || [ -n \"$i\" ] );"
                    + " do eval \"${a[i]}\"; break; done")
                    == null
                && ControlTools.termuxShellBlockReason(r30a
                    + "i=1; printf '0\\n'"
                    + " | while true || read i;"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1\\n'"
                    + " | while false && read i;"
                    + " do eval \"${a[i]}\"; break; done")
                    == null
                && ControlTools.termuxShellBlockReason(r30a
                    + "printf '1' | while read i"
                    + " || misterio;"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "g(){ read i || [ -n \"$i\" ]; };"
                    + " f(){ g; }; printf '1' | while f;"
                    + " do eval \"${a[i]}\"; break; done")
                    != null
                && ControlTools.termuxShellBlockReason(r30a
                    + "f(){ read $1 || [ -n \"$i\" ]; };"
                    + " printf '1' | while f i;"
                    + " do eval \"${a[i]}\"; break; done")
                    != null);
    }

    private static void buildClaimGuard() {
        section("BuildClaimGuard (1.4.4)");
        check("trava: detecta mentira classica",
                BuildClaimGuard.claimsBuildSuccess(
                    "O APK foi compilado com sucesso absoluto! "
                    + "BUILD OK: CronometroMK.apk (6.8K)")
                && BuildClaimGuard.claimsBuildSuccess(
                    "APK pronto, pode instalar")
                && BuildClaimGuard.claimsBuildSuccess(
                    "Compilação concluída com sucesso")
                && BuildClaimGuard.claimsBuildSuccess(
                    "O projeto compilado está na pasta output"));
        check("trava: resposta normal nao dispara",
                !BuildClaimGuard.claimsBuildSuccess(
                    "Criei os arquivos do cronômetro, falta compilar")
                && !BuildClaimGuard.claimsBuildSuccess(
                    "O build falhou: falta a pasta res")
                && !BuildClaimGuard.claimsBuildSuccess(
                    "Só diga BUILD OK quando o cartão verde aparecer")
                && !BuildClaimGuard.claimsBuildSuccess(
                    "Sem compilar, não afirmo que o APK pronto existe")
                && !BuildClaimGuard.claimsBuildSuccess("")
                && !BuildClaimGuard.claimsBuildSuccess(null));
        String corrigido = BuildClaimGuard.guard(
                "BUILD OK: app.apk", false,
                "BUILD FALHOU (código 1): res: error");
        check("trava: corrige sem build real e mostra erro",
                corrigido.contains("Correção do app")
                && corrigido.contains("nenhuma compilação "
                    + "bem-sucedida foi registrada nesta tarefa")
                && corrigido.contains("BUILD FALHOU (código 1)"));
        check("trava: com build real nao mexe",
                "BUILD OK: app.apk".equals(BuildClaimGuard.guard(
                    "BUILD OK: app.apk", true, "erro antigo")));
        check("trava: sem afirmacao nao mexe",
                "Pronto, criei o código.".equals(
                    BuildClaimGuard.guard(
                        "Pronto, criei o código.", false, "")));
        String semErro = BuildClaimGuard.guard(
                "APK gerado com sucesso absoluto", false, "");
        check("trava: sem erro registrado avisa do mesmo jeito",
                semErro.contains("Correção do app")
                && !semErro.contains("Último erro real"));
    }

    private static Map<String, Object> singletonMap(String k, Object v) {
        Map<String, Object> map = new HashMap<>();
        map.put(k, v);
        return map;
    }

    private static void put32(byte[] b, int off, int v) {
        b[off]=(byte)v; b[off+1]=(byte)(v>>>8); b[off+2]=(byte)(v>>>16); b[off+3]=(byte)(v>>>24);
    }
}
