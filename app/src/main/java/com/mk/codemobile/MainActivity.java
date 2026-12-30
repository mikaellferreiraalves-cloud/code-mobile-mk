package com.mk.codemobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.function.Consumer;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;

/**
 * Code Mobile MK - IDE nativa inspirada no VS Code (não e o VS Code oficial).
 * Editor com abas/highlight, explorador, terminal shell interno, ponte com o
 * Termux e "Copiloto MK": completação inline, modos Perguntar/Editar/Agente e
 * ações rapidas, usando a chave de IA do próprio usuário.
 * Retrato e paisagem: a UI e reconstruida na rotacao (configChanges) sem
 * perder abas, edicoes, terminal nem histórico do chat.
 */
public class MainActivity extends Activity {

    // Paleta VS Code Dark+
    static final int BG = Color.parseColor("#1E1E1E");
    static final int SIDEBAR = Color.parseColor("#252526");
    static final int ACTIVITY = Color.parseColor("#333333");
    static final int TOPBAR = Color.parseColor("#3C3C3C");
    static final int ACCENT = Color.parseColor("#007ACC");
    static final int TEXT = Color.parseColor("#D4D4D4");
    static final int MUTED = Color.parseColor("#9D9D9D");
    static final int BORDER = Color.parseColor("#3E3E42");
    static final int TAB_ACTIVE = Color.parseColor("#1E1E1E");
    static final int TAB_IDLE = Color.parseColor("#2D2D2D");
    static final int SEL_BG = Color.parseColor("#094771");
    static final int GREEN = Color.parseColor("#89D185");
    static final int RED = Color.parseColor("#F48771");

    static final int REQ_OPEN_FILE = 41;
    static final int REQ_NOTIF = 42;
    static final int REQ_IMPORT_SKILL = 44;
    static final int REQ_SPEECH = 45;
    static final int REQ_ATTACH_IMAGE = 46;
    static final int REQ_TERMUX = 47;
    static final int REQ_IMPORT_ZIP = 48;
    static final int REQ_ATTACH_PHONE_FILE = 49;
    static final int REQ_RESTORE_BACKUP = 50;
    static final int REQ_MKIA_FILE = 51;
    static final String TERMUX_PERM = "com.termux.permission.RUN_COMMAND";

    static class Doc {
        String name;
        File file;          // arquivo no workspace (ou null se veio do SAF)
        Uri uri;            // arquivo aberto via SAF (ou null)
        String text = "";
        boolean dirty = false;
        int cursor = 0;
        Deque<String> undo = new ArrayDeque<>();
        Deque<String> redo = new ArrayDeque<>();
        String lang() { return Syntax.langOf(name); }
        String key() { return file != null ? file.getAbsolutePath() : String.valueOf(uri); }
    }

    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private File workspace;

    // Estado que sobrevive a rotacao
    private final List<Doc> docs = new CopyOnWriteArrayList<>();
    private Doc activeDoc;
    private String sidebarMode = "explorer"; // explorer | search | skills | settings
    private boolean sidebarVisible = true;
    private boolean aiRightVisible = true;   // paisagem
    private String panelTab = "terminal";    // terminal | saída | copiloto (retrato)
    private boolean panelVisible = false;
    private boolean panelExpanded = false;
    private boolean findVisible = false;
    private final Set<String> expandedDirs = new HashSet<>();
    private final StringBuilder termBuffer = new StringBuilder();
    private final StringBuilder outputBuffer = new StringBuilder();
    private final List<String> termHistory = new ArrayList<>();
    private int termHistIdx = -1;
    private String termCwd = "";
    private Process shell;
    private BufferedWriter shellIn;
    private final List<String[]> chatDisplay = new CopyOnWriteArrayList<>(); // {role, texto}
    private final List<String[]> aiHistory = new CopyOnWriteArrayList<>();
    private String aiDraft = "";
    private boolean aiBusy = false;
    private volatile boolean runAutonomous = false; // so nesta tarefa
    // /projeta: plano aguardando aprovacao do MK antes de construir
    private String planIdea = "";
    private String planText = "";
    private int planVersion = 0;
    private boolean planAwaitingAdjust = false;
    private final List<String> planStages = new CopyOnWriteArrayList<>();
    private int planStageDone = 0;
    private LinearLayout slashMenu;
    private volatile boolean aiStopRequested = false;
    // 1.2.6: comando do agente rodando (Termux/terminal com captura),
    // fila de mensagens digitadas enquanto a IA trabalha e aviso de
    // cancelamento ja postado (evita cartao duplicado).
    private volatile boolean agentCmdRunning = false;
    private volatile long lastCmdOutputAt = 0;
    private volatile boolean cancelAnnounced = false;
    // 1.3.3: turno+fila numa maquina de estados testavel (TurnQueue).
    // Mata a fila presa apos turno travado/cancelado (POCO 2026-12-28).
    private final TurnQueue turnQueue = new TurnQueue();
    private boolean drainingQueue = false;
    private TextView cancelBtn;
    private ImageButton stopBtn;
    // 1.4.3: painel flutuante enquanto a IA controla o celular.
    // Sem ele o MK nao sabia se a IA ainda controlava ou tinha
    // abandonado (abriu o Gemini, bateu no limite e pediu continua).
    private View controlPanel;
    private View controlReopen;
    private TextView cpState, cpLine;
    private volatile boolean controlPanelActive = false;
    private volatile boolean controlPanelHidden = false;
    // 1.4.4: trava anti-mentira de build. Sucesso que vale e o
    // registrado pelo app nesta tarefa (cartao verde); afirmacao
    // da IA sem isso ganha correcao na exibicao.
    private volatile boolean buildOkThisTask = false;
    private volatile String lastBuildErrorThisTask = "";
    private volatile long controlStartedAt = 0;
    private volatile String controlState = ControlTools.STATE_CONTROLLING;
    private volatile String controlLast = "";
    private volatile boolean controlWaiting = false;
    private volatile int controlStep = 0;
    private volatile int controlMax = ControlTools.MAX_CONTROL_STEPS;
    // 1.4.5: painel conta so acoes reais no celular (abrir,
    // tocar, digitar, deslizar, voltar com sucesso); rodada
    // perdida/print/comando falhado nao infla o numero. Varias
    // rodadas sem acao real = "Travado, sem agir" no painel.
    private volatile int controlRealActions = 0;
    private volatile int controlRoundsSinceReal = 0;
    // 1.4.6: app-alvo registrado da sessao de controle. Abrir um
    // app pelo controle (launch ou shell am start/monkey) registra
    // o pacote aqui; toque/digitacao seguintes valem dentro dele.
    // Sem isso o toque era bloqueado com "app-alvo null".
    private volatile String controlTargetPackage = null;
    // 1.4.8: instante em que abrimos/registramos o alvo. So
    // dentro da janela curta a partir daqui a frente null
    // (deteccao falhou na transicao) nao bloqueia o toque.
    private volatile long controlTargetLaunchedAtMs = 0;
    // Fechamento 1.4.8: alvo fechado de verdade (close/clear/
    // force-stop com exit 0). So isso ou frente identificada
    // renova a janela de 60 s no relancamento do mesmo alvo.
    private volatile boolean controlTargetClosed = false;
    // Rodada 2 D: memoria POR PACOTE (ping-pong A->B->A nao
    // renova a janela de A sem frente identificada/fechamento
    // de A). launchedAt/closed de cada pacote ja visto.
    private final Map<String, Long> controlLaunchedAtByPkg =
            new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<String> controlClosedPkgs =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    // Rodada 2 E: geracao de compilacao/caca. Parar invalida;
    // turno novo nao revive compile/hunt velho nem o buildOk.
    private volatile int compileGeneration = 0;
    private volatile int huntGeneration = 0;
    // Geracao dos loops de teste (acessibilidade/Shizuku):
    // Parar incrementa; turno novo limpando aiStopRequested
    // nao revive loop de teste parado.
    private volatile int testGeneration = 0;
    private volatile int controlPanelGen = 0;
    private boolean overlayWarned = false;
    private volatile int runGeneration = 0;
    private Button buildCancelBtn;
    private TextView queueChip;
    private File lastAiEditFile;
    private String lastAiEditOld;
    private final StringBuilder buildBuffer = new StringBuilder();
    private volatile boolean buildRunning = false;
    // Single-flight: setup+build inteiros sob esta guarda. Sem ela,
    // pedidos repetidos durante o setup (buildRunning so virava true
    // depois) rodavam 3 setups concorrentes brigando pelos mesmos
    // .setup.log/.setup.exit (MK, 2026-12-27: 3 watchdogs no chat).
    private static final AtomicBoolean COMPILE_GUARD =
            new AtomicBoolean(false);
    private File lastBuiltApk;
    private boolean buildFailed = false;
    private TextView buildView;

    // Views (reconstruidas a cada rotacao)
    private LinearLayout sidebarContainer, tabsRow, panelContent, aiChipsRow;
    private FrameLayout overlayRoot;
    private CodeEdit editor;
    private TextView lineNumbers, statusRight, statusLeft, titleFile;
    private ScrollView editorScroll, lineScroll, termScroll, chatScroll;
    private TextView termView, outputView, termCwdLabel, suggestionText, aiStatus;
    private EditText termInput, aiInput, findInput;
    private LinearLayout suggestionStrip, panelRoot, chatMessages;
    private Button aiSendBtn;

    private boolean guard = false; // evita loops do TextWatcher
    private Runnable highlightTask, autosaveTask, undoTask, completionTask;
    private String lastUndoSnapshot = "";
    private String pendingSuggestion = null;
    private int completionGen = 0;
    private long lastCompletionAt = 0;
    private boolean completionRunning = false;

    // Agent Skills + contadores da barra de status
    private final List<Skills.Skill> skills = new ArrayList<>();
    private String skillFilter = "";
    private final Set<String> expandedSkillCats = new HashSet<>();
    private Skills.Skill suggestedSkill = null;
    // Sugestoes de skill dispensadas nesta sessao do app (1.3.1):
    // nao repetir o chip da mesma skill.
    private final Set<String> dismissedSkillIds = new HashSet<>();
    // Tokens acumulados do chat atual (1.3.0: por chat, salvo na
    // sessao; chat novo comeca em zero).
    private long sessionTokens = 0;
    private boolean sessionTokensEstimated = false;
    // 1.2.8: resumo automatico do historico antigo (economiza
    // tokens sem perder onde parou). chatDisplay (visivel) nunca e
    // tocado; so aiHistory antigo vira resumo guardado na sessao.
    private volatile String historySummary = "";
    private volatile int summaryMsgTotal = 0;
    private volatile long nextCompactAtChars = 0;
    private volatile boolean forceCompactRequested = false;
    // Memoria mantida pelo app (nao depende do modelo lembrar):
    // pedidos fixados do MK + registro de acoes executadas.
    private final List<String> pinnedRequests =
            new CopyOnWriteArrayList<>();
    private final List<String> actionLog = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> actionLogOldCounts =
            new java.util.concurrent.ConcurrentHashMap<>();
    private String apiState = ""; // "" = derivar da chave | Pronto | Erro
    // 1.3.5: chat sincronizado com o site (arquivo compartilhado).
    private volatile boolean chatSynced = false;
    private volatile String lastSharedHash = "";
    private AlertDialog permissionsDialog;
    // 1.4.0: backup/restauracao em andamento (um por vez).
    private volatile boolean backupBusy = false;
    // 1.4.1: painel Git visual (estado vindo do git do Termux).
    private volatile GitTools.Status gitStatus;
    private volatile boolean gitLoading = false;
    private volatile String gitError = "";
    private File gitDir;
    // 1.4.1: console de erros da previa web local.
    private final List<String> previewConsole =
            new CopyOnWriteArrayList<>();
    private volatile int previewConsoleErrors = 0;
    // Comando aguardando a permissão RUN_COMMAND do Termux.
    private String pendingTermuxCmd;
    private Consumer<String> pendingTermuxDone;
    private Runnable permissionsRefresh;

    static class CodeEdit extends EditText {
        Runnable selCallback;
        CodeEdit(Context c) { super(c); }
        @Override protected void onSelectionChanged(int s, int e) {
            super.onSelectionChanged(s, e);
            if (selCallback != null) selCallback.run();
        }
    }

    // ------------------------------------------------------------------ ciclo
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // Edge-to-edge correto no POCO: respeita status bar, camera
        // punch-hole (cutout), barra de gestos e teclado via insets.
        if (Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams
                            .LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }
        prefs = getSharedPreferences("code_mobile_mk", MODE_PRIVATE);
        // Shizuku (1.3.7): binder/permissao atualizam a tela na hora.
        try {
            rikka.shizuku.Shizuku.addBinderReceivedListenerSticky(() ->
                    ui.post(() -> { if (sidebarContainer != null) fillSidebar(); }));
            rikka.shizuku.Shizuku.addBinderDeadListener(() ->
                    ui.post(() -> { if (sidebarContainer != null) fillSidebar(); }));
            rikka.shizuku.Shizuku.addRequestPermissionResultListener(
                    (requestCode, grantResult) -> ui.post(() -> {
                        toast(grantResult
                                == android.content.pm.PackageManager
                                        .PERMISSION_GRANTED
                                ? "Shizuku conectado."
                                : "Permissão do Shizuku recusada.");
                        if (sidebarContainer != null) fillSidebar();
                    }));
        } catch (Throwable ignored) { }
        sidebarVisible = landscape();
        workspace = resolveWorkspace();
        cleanInternalLeftovers();
        installCrashHandler();
        ensureSampleProject();
        String last = prefs.getString("lastFile", null);
        File start = last != null ? new File(last) : new File(workspace, "README.md");
        if (!start.exists()) start = new File(workspace, "README.md");
        if (start.exists()) openFile(start, false);
        if (docs.isEmpty()) {
            Doc d = new Doc();
            d.name = "sem-titulo.txt";
            d.text = "";
            docs.add(d);
            activeDoc = d;
        }
        loadSkills();
        restoreLastSession();
        restoreQueuedMessages();
        buildUi();
        handleWidgetAction(getIntent());
        showCrashCardIfAny();
        log("Code Mobile MK " + appVersionLabel() + " iniciado. Workspace: " + workspace.getAbsolutePath());
        if (!prefs.getBoolean("permShown", false)) {
            prefs.edit().putBoolean("permShown", true).apply();
            ui.postDelayed(this::showPermissions, 400);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleWidgetAction(intent);
    }

    /** Toque no widget da tela inicial: abre direto no lugar certo. */
    private void handleWidgetAction(Intent intent) {
        if (intent == null) return;
        String raw = intent.getStringExtra(WidgetTools.EXTRA_ACTION);
        if (raw == null) return;
        intent.removeExtra(WidgetTools.EXTRA_ACTION);
        String action = WidgetTools.normalize(raw);
        switch (action) {
            case WidgetTools.ACTION_NEW_CHAT:
                newSession();
                openCopiloto(null);
                break;
            case WidgetTools.ACTION_LAST_CHAT:
                openCopiloto(null);
                break;
            case WidgetTools.ACTION_LAST_PROJECT:
                if (lastProjectRoot != null && lastProjectRoot.exists()) {
                    openProjectViewer(lastProjectRoot);
                } else {
                    openArea("arquivos");
                    toast("Nenhum projeto aberto ainda. "
                            + "Escolhe um em Arquivos.");
                }
                break;
            default:
                break; // abrir o app: ja esta aberto
        }
    }

    @Override public void onConfigurationChanged(Configuration cfg) {
        super.onConfigurationChanged(cfg);
        saveCopilotClientIdIfAny();
        syncDocFromEditor();
        if (aiInput != null) aiDraft = aiInput.getText().toString();
        buildUi(); // relayout retrato/paisagem mantendo todo o estado
    }

    @Override protected void onResume() {
        super.onResume();
        // 1.3.5: relê o arquivo compartilhado e mescla (site pode
        // ter respondido enquanto o app estava em segundo plano).
        syncSessionsAsync();
        // Voltando dos Ajustes: o estado real das permissoes pode ter mudado.
        maybeMigrateWorkspace();
        if (permissionsDialog != null && permissionsDialog.isShowing()
                && permissionsRefresh != null) {
            permissionsRefresh.run();
        }
        if (panelVisible && "teste".equals(panelTab)) buildUi();
        if ("config".equals(portraitPage)
                || (landscape() && sidebarVisible
                        && "settings".equals(sidebarMode))) {
            saveTypedKeyIfAny();
            saveCopilotClientIdIfAny();
            buildUi();
        }
        refreshStatus();
    }

    @Override protected void onPause() {
        super.onPause();
        syncDocFromEditor();
        if (prefs.getBoolean("autosave", true)) {
            for (Doc d : docs) if (d.dirty && d.file != null) saveDoc(d, false);
        }
        if (activeDoc != null && activeDoc.file != null) {
            prefs.edit().putString("lastFile", activeDoc.file.getAbsolutePath()).apply();
        }
        if (aiInput != null) aiDraft = aiInput.getText().toString();
        flushSessionSave();
    }

    private boolean landscape() {
        return getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
    }

    private String screenInfo() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = Math.max(dm.widthPixels, dm.heightPixels);
        int h = Math.min(dm.widthPixels, dm.heightPixels);
        float fontScale = getResources().getConfiguration().fontScale;
        return "Tela: " + w + "×" + h + " · densidade "
                + String.format(java.util.Locale.getDefault(), "%.2f",
                        dm.density)
                + " (" + dm.densityDpi + " dpi) · fonte "
                + String.format(java.util.Locale.getDefault(), "%.2f",
                        fontScale)
                + " · largura útil " + (int) (dm.widthPixels / dm.density)
                + "dp";
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // -------------------------------------------------------------- workspace
    private File resolveWorkspace() {
        File docsDir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOCUMENTS), "CodeMobileMK");
        File appDir = new File(getExternalFilesDir(null), "workspace");
        boolean allFiles = Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager();
        File chosen = allFiles ? docsDir : appDir;
        if (!chosen.exists()) chosen.mkdirs();
        // Se trocou de lugar (permissão concedida depois), copia o que existia
        // sem apagar nada do destino (arquivo existente nao e sobrescrito).
        File other = allFiles ? appDir : docsDir;
        // 1.3.2: copiar "faltantes" a cada abertura ressuscitava o
        // que o MK apagou (copia velha no outro workspace). So copia
        // numa instalacao sem nenhum estado salvo; migracao de
        // permissao concedida depois e maybeMigrateWorkspace().
        boolean marker = new File(new File(chosen, ".code-mobile"),
                "exemplos-criados").exists()
                || new File(new File(other, ".code-mobile"),
                        "exemplos-criados").exists();
        boolean hasState = !prefs.getAll().isEmpty()
                || sessionsFile().exists() || marker;
        if (Samples.shouldCopyMissingWorkspace(
                    prefs.getBoolean("samplesSeeded", false),
                    marker, hasState)
                && other.exists() && !isEmptyDir(other)) {
            copyMissingRecursive(other, chosen);
        }
        return chosen;
    }

    /** Pasta oculta dos arquivos internos (ponte/caca/build/crash). */
    private File internalDir() {
        File d = new File(workspace, ".code-mobile");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private boolean showHidden() {
        return prefs.getBoolean("showHidden", false);
    }

    private void toggleShowHidden() {
        prefs.edit().putBoolean("showHidden", !showHidden()).apply();
        fillSidebar();
    }

    /**
     * Apaga SOMENTE restos internos conhecidos de versoes antigas na raiz
     * do workspace (e as copias de fallback em Download). Nunca toca em
     * arquivo do usuario (main.py etc. ficam).
     */
    private void cleanInternalLeftovers() {
        try {
            if (workspace == null) return;
            File[] kids = workspace.listFiles();
            if (kids != null) {
                for (File f : kids) {
                    if (f.isDirectory()) continue;
                    String n = f.getName();
                    if (n.equals(".caca-copia-ok")
                            || n.startsWith(".caca-resultado.txt")
                            || n.startsWith(".ponte-resultado.txt")
                            || n.equals("CodeMobileMK-caca.txt")
                            || n.equals("CodeMobileMK-ponte.txt")
                            || n.equals(".build.log")
                            || n.equals(".build.exit")) {
                        f.delete();
                    }
                }
            }
            // Crash antigo na raiz: move para a pasta oculta (nao perde).
            File oldCrash = new File(workspace, "crash-codemobile.log");
            if (oldCrash.exists()) {
                File dest = new File(internalDir(), "crash-codemobile.log");
                if (!dest.exists()) {
                    if (!oldCrash.renameTo(dest)) {
                        copyRecursive(oldCrash, dest);
                        oldCrash.delete();
                    }
                } else {
                    oldCrash.delete();
                }
            }
            // Restos de tentativas unicas (setup/build/sonda) com mais
            // de 1h: a tentativa atual usa nomes novos e limpa os seus.
            File[] internal = internalDir().listFiles();
            if (internal != null) {
                long cutoff = System.currentTimeMillis() - 3600_000L;
                for (File f : internal) {
                    String n = f.getName();
                    // Marcador dos exemplos: nunca apagar (1.3.2).
                    if (n.equals("exemplos-criados")) continue;
                    if ((n.startsWith(".setup-") || n.startsWith(".build-")
                            || n.startsWith(".tools-check-")
                            || n.startsWith(".ponte-")
                            || n.equals(".setup.log")
                            || n.equals(".setup.exit")
                            || n.equals(".tools-check.txt"))
                            && f.lastModified() < cutoff) {
                        f.delete();
                    }
                }
            }
            File dl = new File("/sdcard/Download");
            new File(dl, "CodeMobileMK-caca.txt").delete();
            new File(dl, "CodeMobileMK-ponte.txt").delete();
        } catch (Throwable ignored) { }
    }

    private boolean isEmptyDir(File f) {
        String[] l = f.list();
        return l == null || l.length == 0;
    }

    /** Copia apenas o que falta no destino (migracao sem sobrescrever). */
    private void copyMissingRecursive(File src, File dst) {
        try {
            if (src.isDirectory()) {
                dst.mkdirs();
                File[] kids = src.listFiles();
                if (kids != null) {
                    for (File k : kids) {
                        copyMissingRecursive(k, new File(dst, k.getName()));
                    }
                }
            } else if (!dst.exists()) {
                if (dst.getParentFile() != null) dst.getParentFile().mkdirs();
                try (InputStream in = new FileInputStream(src);
                     OutputStream out = new FileOutputStream(dst)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
        } catch (Exception ignored) { }
    }

    /**
     * Se o acesso a todos os arquivos foi concedido depois que o workspace
     * privado ja existia, migra para Documentos/CodeMobileMK e reabre a UI
     * no novo caminho (sem apagar a copia privada).
     */
    private void maybeMigrateWorkspace() {
        boolean allFiles = Build.VERSION.SDK_INT >= 30
                && Environment.isExternalStorageManager();
        if (!allFiles || workspace == null) return;
        File docsDir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOCUMENTS), "CodeMobileMK");
        if (docsDir.getAbsolutePath().equals(workspace.getAbsolutePath())) return;
        final File old = workspace;
        new Thread(() -> {
            docsDir.mkdirs();
            copyMissingRecursive(old, docsDir);
            ui.post(() -> {
                if (docsDir.getAbsolutePath().equals(workspace.getAbsolutePath())) {
                    return;
                }
                syncDocFromEditor();
                workspace = docsDir;
                // Reaponta documentos abertos para o novo caminho.
                for (Doc d : docs) {
                    if (d.file != null
                            && d.file.getAbsolutePath().startsWith(
                                    old.getAbsolutePath())) {
                        d.file = new File(docsDir, d.file.getAbsolutePath()
                                .substring(old.getAbsolutePath().length()));
                    }
                }
                if (termCwd.startsWith(old.getAbsolutePath())) {
                    termCwd = docsDir.getAbsolutePath()
                            + termCwd.substring(old.getAbsolutePath().length());
                }
                cleanInternalLeftovers();
                ensureSampleProject();
                loadSkills();
                buildUi();
                toast("Workspace migrado para Documentos/CodeMobileMK.");
                log("Workspace migrado: " + old.getAbsolutePath()
                        + " -> " + docsDir.getAbsolutePath());
            });
        }).start();
    }

    private void copyRecursive(File src, File dst) {
        try {
            if (src.isDirectory()) {
                dst.mkdirs();
                File[] kids = src.listFiles();
                if (kids != null) for (File k : kids) copyRecursive(k, new File(dst, k.getName()));
            } else {
                try (InputStream in = new FileInputStream(src);
                     OutputStream out = new FileOutputStream(dst)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
        } catch (Exception ignored) { }
    }

    /**
     * Exemplos uma unica vez na vida do app (1.3.1): flag persistida
     * samplesSeeded. Instalacao existente (workspace com conteudo ou
     * sessao/config ja salvos) so liga a flag, sem recriar nada;
     * workspace vazio e estado valido e nunca ressuscita exemplo.
     */
    /** Marcador em arquivo: segunda prova de que os exemplos ja
     *  existiram, alem da flag em prefs (1.3.2). */
    private File samplesMarker() {
        return new File(internalDir(), "exemplos-criados");
    }

    /** Grava flag (commit sincrono, nao se perde ao fechar todos os
     *  apps) E marcador em arquivo. */
    private void markSamplesSeeded() {
        prefs.edit().putBoolean("samplesSeeded", true).commit();
        File marker = samplesMarker();
        if (!marker.exists()) {
            writeText(marker, "Exemplos ja criados uma vez. "
                    + "Apagar os exemplos nao faz eles voltarem; "
                    + "para trazer de volta, Configuracoes > Sistema "
                    + "> Recriar exemplos.\n");
        }
    }

    private void ensureSampleProject() {
        boolean hasContent = false;
        String[] names = workspace.list();
        if (names != null) {
            for (String n : names) {
                if (!n.startsWith(".")) { hasContent = true; break; }
            }
        }
        boolean marker = samplesMarker().exists();
        // Estado amplo: qualquer chave salva ja e instalacao
        // existente, nunca semeia de novo.
        boolean hasState = !prefs.getAll().isEmpty()
                || sessionsFile().exists() || marker;
        Samples.Decision d = Samples.decide(
                prefs.getBoolean("samplesSeeded", false),
                marker, hasContent, hasState);
        // NOTHING tambem sincroniza flag+marcador (workspace
        // trocado/migrado regrava o marcador sem recriar exemplos).
        markSamplesSeeded();
        if (d == Samples.Decision.SEED) seedSamples(false);
    }

    /** Recria o pacote de exemplos sem sobrescrever arquivo existente. */
    private void recreateSamples() {
        int before = countSampleFiles();
        seedSamples(true);
        markSamplesSeeded();
        int created = countSampleFiles() - before;
        toast(created > 0
                ? "Exemplos recriados no workspace."
                : "Exemplos já existiam; nada foi sobrescrito.");
        if (sidebarContainer != null) fillSidebar();
    }

    private int countSampleFiles() {
        int n = 0;
        for (String name : new String[]{"README.md", "main.py",
                "index.html", "app.js", "MeuAppAndroid"}) {
            if (new File(workspace, name).exists()) n++;
        }
        return n;
    }

    private void seedSamples(boolean skipExisting) {
        writeSample("README.md", skipExisting,
                "# Meu projeto\n\nBem-vindo ao **Code Mobile MK**.\n\n"
                + "- Edite os arquivos no editor (abas, highlight, números de linha).\n"
                + "- Abra o **Terminal** embaixo e rode `ls` e `pwd`.\n"
                + "- Configure sua chave de IA em Configurações e peça ao **Copiloto MK**\n"
                + "  para criar ou editar arquivos com você (ele pede aprovação antes).\n"
                + "- Toque em **Rodar** num .html para ver a prévia, num .sh para o terminal,\n"
                + "  e num .py/.js para rodar pelo Termux (se instalado).\n");
        writeSample("main.py", skipExisting,
                "# Exemplo em Python\ndef saudacao(nome):\n"
                + "    return f\"Olá, {nome}!\"\n\n"
                + "for i in range(3):\n    print(saudacao(\"MK\"), i)\n");
        writeSample("index.html", skipExisting,
                "<!DOCTYPE html>\n<html lang=\"pt-BR\">\n<head>\n"
                + "  <meta charset=\"utf-8\">\n  <title>Meu site</title>\n"
                + "  <style>body{font-family:sans-serif;background:#1e1e1e;color:#d4d4d4;"
                + "display:grid;place-items:center;height:100vh;margin:0}"
                + "button{background:#007acc;color:#fff;border:0;padding:12px 20px;"
                + "border-radius:8px;font-size:16px}</style>\n</head>\n<body>\n"
                + "  <div>\n    <h1>Olá, MK</h1>\n"
                + "    <button onclick=\"clicar()\">Clique aqui</button>\n"
                + "    <p id=\"msg\"></p>\n  </div>\n"
                + "  <script src=\"app.js\"></script>\n</body>\n</html>\n");
        if (!skipExisting
                || !new File(workspace, "MeuAppAndroid").exists()) {
            createAndroidTemplate(new File(workspace, "MeuAppAndroid"),
                    "MeuAppAndroid");
        }
        writeSample("app.js", skipExisting,
                "// Exemplo em JavaScript\nlet cliques = 0;\n\n"
                + "function clicar() {\n  cliques++;\n"
                + "  document.getElementById(\"msg\").textContent =\n"
                + "    \"Você clicou \" + cliques + \" vez(es).\";\n}\n");
    }


    private void writeSample(String name, boolean skipExisting,
                             String content) {
        File f = new File(workspace, name);
        if (skipExisting && f.exists()) return;
        writeText(f, content);
    }

    private String relPath(File f) {
        String base = workspace.getAbsolutePath();
        String p = f.getAbsolutePath();
        return p.startsWith(base) ? p.substring(base.length()).replaceFirst("^/", "") : p;
    }

    private static String readText(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private static boolean writeText(File f, String text) {
        try {
            if (f.getParentFile() != null) f.getParentFile().mkdirs();
            try (OutputStream out = new FileOutputStream(f)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------- UI helpers
    private TextView tv(String text, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button btn(String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(13);
        b.setTextColor(TEXT);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setBackgroundColor(Color.parseColor("#3A3D41"));
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setMinHeight(dp(48));
        b.setOnClickListener(click);
        return b;
    }

    private Button accentBtn(String text, View.OnClickListener click) {
        Button b = btn(text, click);
        b.setBackgroundColor(ACCENT);
        b.setTextColor(Color.WHITE);
        return b;
    }

    private ImageButton iconBtn(int res, String desc, View.OnClickListener click) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(res);
        b.setContentDescription(desc);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        b.setOnClickListener(click);
        return b;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private View dividerV() {
        View v = new View(this);
        v.setBackgroundColor(BORDER);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(1),
                ViewGroup.LayoutParams.MATCH_PARENT));
        return v;
    }

    private View spacer() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        return v;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private DiagLog diagLog;

    /**
     * Instancia unica do log: sincronizado pra threads de
     * compilacao/comando e a limpeza nunca criarem dois DiagLog
     * pro mesmo arquivo (o lock de escrita/limpeza e por instancia).
     */
    private synchronized DiagLog diagLogInstance() {
        if (diagLog == null) {
            diagLog = new DiagLog(new File(internalDir(),
                    "diagnostico.log"));
        }
        return diagLog;
    }

    /** Log de diagnostico pro Duck (.code-mobile/diagnostico.log). */
    private void diag(String tag, String msg) {
        try {
            if (workspace == null) return;
            diagLogInstance().log(tag, msg);
        } catch (Throwable ignored) { }
    }

    /**
     * Limpar log pro Duck: apaga a tarefa antiga pra o proximo log
     * ter so a tarefa nova (nao ficar gigante nem misturar).
     * Pode limpar com compilacao rodando: os eventos seguintes
     * continuam gravando depois do marcador.
     */
    private void confirmClearDuckLog() {
        new AlertDialog.Builder(this)
                .setTitle("Limpar log")
                .setMessage("Apagar o log antigo? O próximo log "
                        + "começa do zero.")
                .setPositiveButton("Limpar", (d, w) -> {
                    new Thread(() -> {
                        String ts = null;
                        try {
                            if (workspace != null) {
                                ts = diagLogInstance().clear();
                            }
                        } catch (Throwable ignored) { }
                        // Crash antigo tambem sai do proximo relatorio.
                        try {
                            File crash = crashLogFile();
                            if (crash.exists()) crash.delete();
                            prefs.edit().remove("crashPendingAt")
                                    .remove("crashShownFor").apply();
                        } catch (Throwable ignored) { }
                        final boolean ok = ts != null;
                        ui.post(() -> {
                            if (ok) {
                                toast("Log limpo. Agora só entra o que "
                                        + "acontecer daqui pra frente.");
                                pushChat("sistema", "Log limpo. Agora só "
                                        + "entra o que acontecer daqui "
                                        + "pra frente.");
                            } else {
                                toast("Não consegui limpar o log.");
                            }
                        });
                    }).start();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void log(String msg) {
        diag("app", msg);
        outputBuffer.append(msg).append('\n');
        if (outputView != null) {
            ui.post(() -> {
                outputView.setText(outputBuffer.toString());
                scrollToBottom(outputView);
            });
        }
    }

    private void scrollToBottom(TextView t) {
        if (t.getParent() instanceof ScrollView) {
            ScrollView sv = (ScrollView) t.getParent();
            sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        }
    }

    // ---------------------------------------------------------------- buildUi
    // ---------------------------------------------------------------- layout
    // Retrato: editor em tela cheia + navegacao inferior rotulada.
    // Paisagem: trilho fino + explorador + editor + Copiloto (estilo VS Code).
    private String portraitPage = "editor";
    private EditText settingsKeyInput;
    private boolean settingsAdvancedOpen = false;
    private String settingsKeyProvider;
    // GitHub Copilot (1.3.8): Client ID do OAuth App do MK (nao e
    // segredo) + estado do device flow. Token fica cifrado como
    // apiKeyEnc_copilot e nunca aparece na tela/log/compartilhado.
    private EditText settingsClientIdInput;
    private volatile boolean copilotWaiting = false;
    private volatile boolean copilotCancelRequested = false;
    private AlertDialog copilotCodeDialog;
    private String aiHint = "";
    private final java.util.Set<String> dismissedChips = new java.util.HashSet<>();
    private String currentSessionId = "";
    private final List<File> attachedFiles = new CopyOnWriteArrayList<>(); // editor|arquivos|buscar|copiloto|skills|config
    // Pastas extraídas de ZIP anexadas pra IA (chip "ZIP: nome (N arquivos)").
    private final List<File> attachedZipDirs = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> attachedZipCounts = new LinkedHashMap<>();
    private final Map<String, String> attachedZipKinds = new LinkedHashMap<>();
    private final Map<String, String> attachedZipInfos = new LinkedHashMap<>();
    private LinearLayout bottomNav;
    // Visualizador de projeto (so abre quando o MK pede/toca).
    private File projectViewerRoot;
    private File lastProjectRoot;
    private final Set<String> projectExpandedDirs = new HashSet<>();
    private String projectFilter = "";
    private int projectScrollY = 0;
    private boolean projectReturnToTree = false;
    private String projectReturnPage = "copiloto";
    private ScrollView projectTreeScroll;
    private LinearLayout projectTreeContainer;
    private boolean openViewerAfterExtract = false;
    private volatile boolean huntRunning = false;
    private volatile boolean huntCancelRequested = false;
    private boolean sessionRestoreDone = false;
    private final Object sessionLock = new Object();
    private final ExecutorService sessionSaver =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "session-saver");
                t.setDaemon(true);
                return t;
            });
    private final AtomicBoolean sessionSaveQueued = new AtomicBoolean(false);

    private void buildUi() {
        boolean land = landscape();
        // Normaliza pedidos antigos de navegacao para o modelo novo.
        if (!land) {
            if ("projeto".equals(sidebarMode) && !projectReturnToTree
                    && projectViewerRoot != null) {
                portraitPage = "projeto";
                sidebarVisible = false;
            } else if (sidebarVisible) {
                portraitPage = pageForSidebarMode(sidebarMode);
                sidebarVisible = false;
            }
            if (panelVisible && "copiloto".equals(panelTab)) {
                portraitPage = "copiloto";
                panelVisible = false;
            }
        }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        LinearLayout main = col();
        root.addView(main, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        if (land || "editor".equals(portraitPage)) {
            main.addView(buildTopBar(land));
        }

        LinearLayout body = row();
        body.setGravity(Gravity.TOP);
        main.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        if (land) {
            if ("projeto".equals(portraitPage) && projectViewerRoot != null) {
                sidebarMode = "projeto";
                sidebarVisible = true;
                portraitPage = "editor";
            }
            body.addView(buildActivityBar());
            if (sidebarVisible) {
                sidebarContainer = col();
                sidebarContainer.setBackgroundColor(SIDEBAR);
                int w = "projeto".equals(sidebarMode) ? 300
                        : "skills".equals(sidebarMode) ? 300
                        : "git".equals(sidebarMode) ? 300
                        : "settings".equals(sidebarMode) ? 260 : 200;
                body.addView(sidebarContainer, new LinearLayout.LayoutParams(
                        dp(w), ViewGroup.LayoutParams.MATCH_PARENT));
                body.addView(dividerV());
                fillSidebar();
            } else {
                sidebarContainer = null;
            }
            body.addView(buildEditorColumn(true), new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            if (aiRightVisible) {
                body.addView(dividerV());
                LinearLayout aiCol = col();
                aiCol.setBackgroundColor(SIDEBAR);
                aiCol.addView(buildAiPanel(), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                body.addView(aiCol, new LinearLayout.LayoutParams(
                        dp(320), ViewGroup.LayoutParams.MATCH_PARENT));
            }
        } else {
            sidebarContainer = null;
            if ("editor".equals(portraitPage)) {
                body.addView(buildEditorColumn(false),
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
            } else {
                body.addView(buildPortraitPage(), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }

        main.addView(buildStatusBar(land));
        if (!land) main.addView(buildBottomNav());

        overlayRoot = new FrameLayout(this);
        overlayRoot.setVisibility(View.GONE);
        root.addView(overlayRoot, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Insets: status bar + cutout (camera) + gestos + teclado.
        // Nada fica escondido sob a camera no paisagem; com teclado aberto
        // a navegacao inferior some e o conteudo sobe acima do teclado.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int left = 0, top = 0, right = 0, bottom = 0;
            boolean ime = false;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars()
                                | android.view.WindowInsets.Type.displayCutout());
                android.graphics.Insets imeInsets = insets.getInsets(
                        android.view.WindowInsets.Type.ime());
                ime = insets.isVisible(
                        android.view.WindowInsets.Type.ime());
                left = bars.left; top = bars.top; right = bars.right;
                bottom = Math.max(bars.bottom, imeInsets.bottom);
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(left, top, right, bottom);
            if (bottomNav != null) {
                bottomNav.setVisibility(ime ? View.GONE : View.VISIBLE);
            }
            return insets;
        });

        setContentView(root);
        refreshTabs();
        loadActiveIntoEditor();
        refreshStatus();
        updateChips();
    }

    private String pageForSidebarMode(String mode) {
        switch (mode) {
            case "search": return "buscar";
            case "skills": return "skills";
            case "settings": return "config";
            case "projeto": return "projeto";
            case "git": return "git";
            default: return "arquivos";
        }
    }

    private String sidebarModeForPage(String page) {
        switch (page) {
            case "buscar": return "search";
            case "skills": return "skills";
            case "config": return "settings";
            case "projeto": return "projeto";
            case "git": return "git";
            default: return "explorer";
        }
    }

    /** Abre uma area do app respeitando retrato (pagina) e paisagem (painel). */
    private void openArea(String area) {
        if (landscape()) {
            if ("copiloto".equals(area)) {
                aiRightVisible = true;
            } else if ("terminal".equals(area)) {
                panelVisible = true;
                panelTab = "terminal";
                ensureShell();
            } else {
                sidebarVisible = true;
                sidebarMode = sidebarModeForPage(area);
                if ("skills".equals(area)) loadSkills();
                if ("git".equals(area)) refreshGitStatus();
            }
        } else {
            if ("terminal".equals(area)) {
                portraitPage = "editor";
                panelVisible = true;
                panelTab = "terminal";
                ensureShell();
            } else {
                portraitPage = area;
                if ("skills".equals(area)) loadSkills();
                if ("git".equals(area)) refreshGitStatus();
            }
        }
        buildUi();
    }

    private void openCopiloto(String prefill) {
        if (prefill != null && !prefill.isEmpty()) aiDraft = prefill;
        openArea("copiloto");
        if (aiInput != null) {
            aiInput.setText(aiDraft);
            aiInput.setSelection(aiInput.length());
        }
    }

    @Override public void onBackPressed() {
        if (!landscape() && "editor".equals(portraitPage)
                && projectReturnToTree && projectViewerRoot != null) {
            portraitPage = "projeto";
            buildUi();
            return;
        }
        if (!landscape() && "projeto".equals(portraitPage)) {
            portraitPage = projectReturnPage;
            buildUi();
            return;
        }
        if (!landscape() && !"editor".equals(portraitPage)) {
            portraitPage = "editor";
            buildUi();
            return;
        }
        if (panelVisible) {
            panelVisible = false;
            buildUi();
            return;
        }
        super.onBackPressed();
    }

    private View buildPortraitPage() {
        LinearLayout page = col();
        page.setBackgroundColor(SIDEBAR);
        // Cabecalho fino com voltar (o Copiloto ja tem cabecalho proprio).
        if (!"copiloto".equals(portraitPage)) {
            LinearLayout head = row();
            head.setBackgroundColor(TOPBAR);
            head.setPadding(dp(4), 0, dp(12), 0);
            head.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            head.addView(smallIconBtn(R.drawable.ic_back, "Voltar ao editor",
                    v -> {
                        portraitPage = "projeto".equals(portraitPage)
                                ? projectReturnPage : "editor";
                        buildUi();
                    }));
            String title;
            switch (portraitPage) {
                case "arquivos": title = "Arquivos"; break;
                case "buscar": title = "Buscar"; break;
                case "skills": title = "Agent Skills"; break;
                case "config": title = "Configurações"; break;
                case "git": title = "Git"; break;
                case "projeto": title = "Projeto: " + (projectViewerRoot != null
                        ? projectViewerRoot.getName() : ""); break;
                default: title = "Code Mobile MK"; break;
            }
            head.addView(tv(title, 16, Color.WHITE, true),
                    new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            page.addView(head);
        }
        sidebarContainer = col();
        sidebarContainer.setBackgroundColor(SIDEBAR);
        page.addView(sidebarContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        if ("copiloto".equals(portraitPage)) {
            sidebarContainer.addView(buildAiPanel(),
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            sidebarMode = sidebarModeForPage(portraitPage);
            fillSidebar();
        }
        return page;
    }

    private View buildTopBar(boolean land) {
        LinearLayout bar = row();
        bar.setBackgroundColor(TOPBAR);
        bar.setPadding(dp(4), 0, dp(4), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        if (!land) {
            bar.addView(smallIconBtn(R.drawable.ic_menu, "Arquivos",
                    v -> openArea("arquivos")));
        }
        titleFile = tv("", 14, Color.WHITE, false);
        titleFile.setSingleLine(true);
        titleFile.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        titleFile.setPadding(dp(8), 0, dp(4), 0);
        bar.addView(titleFile, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(smallIconBtn(R.drawable.ic_save, "Salvar arquivo",
                v -> { if (activeDoc != null) saveDoc(activeDoc, true); }));
        bar.addView(smallIconBtn(R.drawable.ic_hammer, "Compilar APK",
                v -> {
                    if (!landscape()) portraitPage = "editor";
                    panelVisible = true;
                    panelTab = "build";
                    buildUi();
                }));
        if (land) {
            bar.addView(smallIconBtn(R.drawable.ic_run, "Executar arquivo atual",
                    v -> runCurrent()));
        }
        bar.addView(smallIconBtn(R.drawable.ic_more, "Mais opções",
                v -> overflowMenu()));
        return bar;
    }

    /**
     * Menu "Mais" como folha inferior agrupada (IA / Projeto / Edicao /
     * Sistema), com icones vetoriais e subtitulos de estado. Sem duplicar
     * a navegacao inferior (Copiloto, Skills, Buscar). Acessibilidade
     * continua so em Configuracoes > Testar aplicativos.
     */
    private void overflowMenu() {
        android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout sheet = col();
        android.graphics.drawable.GradientDrawable sheetBg =
                new android.graphics.drawable.GradientDrawable();
        sheetBg.setColor(SIDEBAR);
        float r = dp(20);
        sheetBg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(sheetBg);
        sheet.setPadding(0, dp(8), 0, dp(12));

        View handle = new View(this);
        android.graphics.drawable.GradientDrawable handleBg =
                new android.graphics.drawable.GradientDrawable();
        handleBg.setCornerRadius(dp(2));
        handleBg.setColor(Color.parseColor("#5A5A5A"));
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp =
                new LinearLayout.LayoutParams(dp(40), dp(4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = dp(8);
        sheet.addView(handle, handleLp);

        TextView title = tv("Mais opções", 17, Color.WHITE, true);
        title.setPadding(dp(16), dp(2), dp(16), dp(4));
        sheet.addView(title);

        LinearLayout list = col();
        // IA
        list.addView(maisSection("IA"));
        list.addView(maisRow(R.drawable.ic_sparkles, "Completar agora",
                "Sugere o resto do código no cursor", null, v -> {
                    dialog.dismiss();
                    requestCompletion(true);
                }));
        list.addView(maisRow(R.drawable.ic_inline, "Instrução inline da IA",
                "Pede uma mudança no trecho selecionado", null, v -> {
                    dialog.dismiss();
                    inlineInstruction();
                }));
        // PROJETO
        list.addView(maisSection("PROJETO"));
        list.addView(maisRow(R.drawable.ic_hammer, "Compilar APK",
                "Compila o projeto Android pelo Termux", null, v -> {
                    dialog.dismiss();
                    if (!landscape()) portraitPage = "editor";
                    panelVisible = true;
                    panelTab = "build";
                    panelExpanded = true;
                    buildUi();
                }));
        list.addView(maisRow(R.drawable.ic_run, "Rodar arquivo atual",
                activeDoc != null ? activeDoc.name : "Nenhum arquivo aberto",
                null, v -> {
                    dialog.dismiss();
                    runCurrent();
                }));
        list.addView(maisRow(R.drawable.ic_test, "Testar aplicativo",
                "Prints, erros e correção do app compilado", null, v -> {
                    dialog.dismiss();
                    if (!landscape()) portraitPage = "editor";
                    panelVisible = true;
                    panelTab = "teste";
                    panelExpanded = true;
                    buildUi();
                }));
        list.addView(maisRow(R.drawable.ic_git, "Git",
                "Versões, enviar e baixar do GitHub", null, v -> {
                    dialog.dismiss();
                    openArea("git");
                }));
        // EDICAO
        list.addView(maisSection("EDIÇÃO"));
        list.addView(maisRow(R.drawable.ic_find_file, "Buscar no arquivo",
                null, null, v -> {
                    dialog.dismiss();
                    findVisible = true;
                    portraitPage = "editor";
                    buildUi();
                }));
        list.addView(maisRow(R.drawable.ic_search, "Buscar no workspace",
                null, null, v -> {
                    dialog.dismiss();
                    openArea("buscar");
                }));
        Switch wrapSwitch = styledSwitch();
        wrapSwitch.setChecked(wrapOn());
        wrapSwitch.setContentDescription("Quebrar linhas");
        wrapSwitch.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean("wrap", checked).apply();
            buildUi();
        });
        list.addView(maisRow(R.drawable.ic_wrap, "Quebrar linhas",
                "Código longo quebra em vez de rolar pro lado",
                wrapSwitch, v -> wrapSwitch.setChecked(!wrapSwitch.isChecked())));
        list.addView(maisRow(R.drawable.ic_palette, "Paleta de comandos",
                null, null, v -> {
                    dialog.dismiss();
                    commandPalette();
                }));
        // SISTEMA
        list.addView(maisSection("SISTEMA"));
        int pending = pendingPermissions();
        list.addView(maisRow(R.drawable.ic_shield, "Permissões",
                pending == 0 ? "Tudo concedido"
                        : pending + (pending == 1
                                ? " pendência" : " pendências"),
                null, v -> {
                    dialog.dismiss();
                    showPermissions();
                }));
        list.addView(maisRow(R.drawable.ic_settings, "Configurações",
                "Modelo: " + selectedModelName(), null, v -> {
                    dialog.dismiss();
                    openArea("config");
                }));
        list.addView(maisRow(R.drawable.ic_terminal, "Log pro Duck",
                "Diagnóstico pra mandar pro Duck corrigir", null, v -> {
                    dialog.dismiss();
                    showDuckLog();
                }));
        list.addView(maisRow(R.drawable.ic_eraser, "Limpar log",
                "Apaga o log antigo; o próximo começa do zero",
                null, v -> {
                    dialog.dismiss();
                    confirmClearDuckLog();
                }));
        list.addView(maisRow(R.drawable.ic_info, "Sobre e limites",
                null, null, v -> {
                    dialog.dismiss();
                    showAbout();
                }));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int maxH = (int) (screenH * (landscape() ? 0.72 : 0.68));
        sheet.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        FrameLayout root = new FrameLayout(this);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int sheetW = landscape()
                ? Math.min(dp(520), (int) (screenW * 0.85)) : screenW;
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                sheetW, ViewGroup.LayoutParams.WRAP_CONTENT);
        sheetLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        root.addView(sheet, sheetLp);
        root.setOnClickListener(v -> dialog.dismiss());
        sheet.setOnClickListener(v -> { });
        dialog.setContentView(root);
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            window.setGravity(Gravity.BOTTOM);
        }
        dialog.show();
    }

    private TextView maisSection(String label) {
        TextView t = tv(label, 11, MUTED, true);
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(16), dp(14), dp(16), dp(4));
        return t;
    }

    private View maisRow(int iconRes, String title, String subtitle,
                         View trailing, View.OnClickListener click) {
        LinearLayout rowItem = row();
        rowItem.setPadding(dp(16), dp(4), dp(12), dp(4));
        rowItem.setMinimumHeight(dp(52));
        rowItem.setClickable(true);
        rowItem.setFocusable(true);
        rowItem.setContentDescription(title
                + (subtitle != null ? ": " + subtitle : ""));
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, ripple, true)) {
            rowItem.setBackgroundResource(ripple.resourceId);
        }
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(iconRes);
        LinearLayout.LayoutParams iconLp =
                new LinearLayout.LayoutParams(dp(24), dp(24));
        iconLp.rightMargin = dp(16);
        rowItem.addView(icon, iconLp);
        LinearLayout texts = col();
        texts.addView(tv(title, 15, Color.WHITE, false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = tv(subtitle, 12, MUTED, false);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(sub);
        }
        rowItem.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (trailing != null) {
            rowItem.addView(trailing);
        } else {
            TextView chevron = tv("›", 20, MUTED, false);
            chevron.setPadding(dp(8), 0, dp(4), 0);
            rowItem.addView(chevron);
        }
        rowItem.setOnClickListener(click);
        rowItem.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        return rowItem;
    }

    /** Quantas permissoes relevantes ainda faltam conceder. */
    private int pendingPermissions() {
        int pending = 0;
        if (!notifGranted()) pending++;
        if (!allFilesGranted()) pending++;
        if (!getPackageManager().canRequestPackageInstalls()) pending++;
        if (termuxInstalled() && !termuxPermissionGranted()) pending++;
        return pending;
    }

    private View buildBottomNav() {
        bottomNav = row();
        bottomNav.setBackgroundColor(ACTIVITY);
        bottomNav.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        bottomNav.addView(bottomNavItem(R.drawable.ic_files, "Arquivos",
                "arquivos".equals(portraitPage), v -> openArea("arquivos")));
        bottomNav.addView(bottomNavItem(R.drawable.ic_search, "Buscar",
                "buscar".equals(portraitPage), v -> openArea("buscar")));
        bottomNav.addView(bottomNavItem(R.drawable.ic_ai, "Copiloto",
                "copiloto".equals(portraitPage), v -> openCopiloto(null)));
        bottomNav.addView(bottomNavItem(R.drawable.ic_sparkles, "Skills",
                "skills".equals(portraitPage), v -> openArea("skills")));
        bottomNav.addView(bottomNavItem(R.drawable.ic_terminal, "Terminal",
                panelVisible && "terminal".equals(panelTab)
                        && "editor".equals(portraitPage),
                v -> {
                    if (panelVisible && "terminal".equals(panelTab)) {
                        panelVisible = false;
                        buildUi();
                    } else {
                        openArea("terminal");
                    }
                }));
        bottomNav.addView(bottomNavItem(R.drawable.ic_more, "Mais",
                false, v -> overflowMenu()));
        return bottomNav;
    }

    private View bottomNavItem(int res, String label, boolean active,
                               View.OnClickListener click) {
        LinearLayout item = col();
        item.setGravity(Gravity.CENTER);
        item.setMinimumHeight(dp(56));
        item.setContentDescription(label);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(res);
        icon.setAlpha(active ? 1f : 0.6f);
        item.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView t = tv(label, 10, active ? Color.WHITE : MUTED, active);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        item.addView(t);
        if (active) item.setBackgroundColor(Color.parseColor("#3A3D41"));
        item.setOnClickListener(click);
        item.setLayoutParams(new LinearLayout.LayoutParams(0, dp(56), 1));
        return item;
    }

    private ImageButton smallIconBtn(int res, String desc,
                                     View.OnClickListener click) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(res);
        b.setContentDescription(desc);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        b.setOnClickListener(click);
        return b;
    }

    private View buildActivityBar() {
        LinearLayout bar = col();
        bar.setBackgroundColor(ACTIVITY);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                dp(48), ViewGroup.LayoutParams.MATCH_PARENT));
        bar.addView(activityIcon(R.drawable.ic_files, "Explorador",
                sidebarVisible && "explorer".equals(sidebarMode), v -> {
                    if (sidebarVisible && "explorer".equals(sidebarMode)) {
                        sidebarVisible = false;
                    } else {
                        sidebarVisible = true;
                        sidebarMode = "explorer";
                    }
                    buildUi();
                }));
        bar.addView(activityIcon(R.drawable.ic_search, "Buscar no workspace",
                sidebarVisible && "search".equals(sidebarMode), v -> {
                    if (sidebarVisible && "search".equals(sidebarMode)) {
                        sidebarVisible = false;
                    } else {
                        sidebarVisible = true;
                        sidebarMode = "search";
                    }
                    buildUi();
                }));
        bar.addView(activityIcon(R.drawable.ic_ai, "Copiloto MK (chat)",
                aiRightVisible, v -> {
                    aiRightVisible = !aiRightVisible;
                    buildUi();
                }));
        bar.addView(activityIcon(R.drawable.ic_sparkles, "Agent Skills",
                sidebarVisible && "skills".equals(sidebarMode), v -> {
                    if (sidebarVisible && "skills".equals(sidebarMode)) {
                        sidebarVisible = false;
                    } else {
                        sidebarVisible = true;
                        sidebarMode = "skills";
                        loadSkills();
                    }
                    buildUi();
                }));
        bar.addView(activityIcon(R.drawable.ic_git, "Git",
                sidebarVisible && "git".equals(sidebarMode), v -> {
                    if (sidebarVisible && "git".equals(sidebarMode)) {
                        sidebarVisible = false;
                        buildUi();
                    } else {
                        openArea("git");
                    }
                }));
        bar.addView(activityIcon(R.drawable.ic_terminal, "Terminal",
                panelVisible && "terminal".equals(panelTab), v -> {
                    if (panelVisible && "terminal".equals(panelTab)) {
                        panelVisible = false;
                    } else {
                        panelVisible = true;
                        panelTab = "terminal";
                        ensureShell();
                    }
                    buildUi();
                }));
        View sp = new View(this);
        bar.addView(sp, new LinearLayout.LayoutParams(1, 0, 1));
        bar.addView(activityIcon(R.drawable.ic_settings, "Configurações",
                sidebarVisible && "settings".equals(sidebarMode), v -> {
                    if (sidebarVisible && "settings".equals(sidebarMode)) {
                        sidebarVisible = false;
                    } else {
                        sidebarVisible = true;
                        sidebarMode = "settings";
                    }
                    buildUi();
                }));
        return bar;
    }

    private View activityIcon(int res, String desc, boolean active,
                              View.OnClickListener click) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        if (active) {
            View mark = new View(this);
            mark.setBackgroundColor(ACCENT);
            wrap.addView(mark, new LinearLayout.LayoutParams(dp(3),
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        ImageButton b = smallIconBtn(res, desc, click);
        b.setAlpha(active ? 1f : 0.55f);
        wrap.addView(b, new FrameLayout.LayoutParams(dp(48), dp(48)));
        return wrap;
    }

    private View buildEditorColumn(boolean land) {
        LinearLayout column = col();

        // Abas: so arquivos, rolavel na horizontal, altura compacta.
        LinearLayout tabBar = row();
        tabBar.setBackgroundColor(SIDEBAR);
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabsRow = row();
        tabScroll.addView(tabsRow);
        tabBar.addView(tabScroll, new LinearLayout.LayoutParams(0, dp(44), 1));
        column.addView(tabBar);
        if (projectViewerRoot != null && activeDoc != null
                && activeDoc.file != null
                && activeDoc.file.getAbsolutePath().startsWith(
                        projectViewerRoot.getAbsolutePath() + "/")
                && (projectReturnToTree || "projeto".equals(sidebarMode))) {
            LinearLayout crumb = row();
            crumb.setBackgroundColor(SIDEBAR);
            crumb.setPadding(dp(4), 0, dp(12), 0);
            Button backProj = btn("‹ Projeto", v -> {
                if (landscape()) {
                    sidebarMode = "projeto";
                    sidebarVisible = true;
                } else {
                    portraitPage = "projeto";
                }
                buildUi();
            });
            backProj.setTextSize(12);
            crumb.addView(backProj, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
            String rel = activeDoc.file.getAbsolutePath().substring(
                    projectViewerRoot.getAbsolutePath().length() + 1);
            TextView crumbPath = tv(projectViewerRoot.getName() + " / "
                    + rel.replace("/", " / "), 12, MUTED, false);
            crumbPath.setSingleLine(true);
            crumbPath.setEllipsize(android.text.TextUtils.TruncateAt.START);
            crumbPath.setPadding(dp(8), 0, 0, 0);
            crumb.addView(crumbPath, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            column.addView(crumb, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        }

        if (findVisible) column.addView(buildFindBar());

        // Editor + numeros de linha (calha estreita)
        LinearLayout editorRow = row();
        editorRow.setGravity(Gravity.TOP);
        editorRow.setBackgroundColor(BG);
        lineScroll = new ScrollView(this);
        lineScroll.setVerticalScrollBarEnabled(false);
        lineNumbers = tv("", fontSize(), Color.parseColor("#858585"), false);
        lineNumbers.setTypeface(Typeface.MONOSPACE);
        lineNumbers.setGravity(Gravity.END | Gravity.TOP);
        lineNumbers.setPadding(dp(2), dp(6), dp(6), dp(6));
        lineScroll.addView(lineNumbers, new ViewGroup.LayoutParams(
                dp(40), ViewGroup.LayoutParams.WRAP_CONTENT));
        editorRow.addView(lineScroll, new LinearLayout.LayoutParams(
                dp(40), ViewGroup.LayoutParams.MATCH_PARENT));

        editor = new CodeEdit(this);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(fontSize());
        editor.setTextColor(TEXT);
        editor.setBackgroundColor(BG);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(dp(6), dp(6), dp(6), dp(6));
        editor.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setHorizontallyScrolling(!wrapOn());
        editor.selCallback = () -> { refreshStatus(); updateChips(); };

        editorScroll = new ScrollView(this);
        if (wrapOn()) {
            editorScroll.addView(editor, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            HorizontalScrollView h = new HorizontalScrollView(this);
            editor.setMinWidth(getResources().getDisplayMetrics().widthPixels);
            h.addView(editor, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            editorScroll.addView(h, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        editorScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (lineScroll != null) lineScroll.scrollTo(0, y);
        });
        editorRow.addView(editorScroll, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        column.addView(editorRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        column.addView(buildSuggestionStrip());

        if (panelVisible) column.addView(buildPanel(land));
        return column;
    }

    private View buildFindBar() {
        LinearLayout bar = row();
        bar.setBackgroundColor(SIDEBAR);
        bar.setPadding(dp(8), dp(4), dp(4), dp(4));
        findInput = new EditText(this);
        findInput.setHint("Buscar no arquivo");
        findInput.setHintTextColor(MUTED);
        findInput.setTextColor(TEXT);
        findInput.setSingleLine(true);
        findInput.setBackgroundColor(BG);
        findInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        findInput.setOnEditorActionListener((v, a, e) -> { findNext(); return true; });
        bar.addView(findInput, new LinearLayout.LayoutParams(0, dp(44), 1));
        bar.addView(btn("Próximo", v -> findNext()));
        bar.addView(smallIconBtn(R.drawable.ic_x, "Fechar busca",
                v -> { findVisible = false; buildUi(); }));
        return bar;
    }

    private View buildSuggestionStrip() {
        suggestionStrip = col();
        suggestionStrip.setBackgroundColor(Color.parseColor("#2A2D2E"));
        suggestionStrip.setPadding(dp(12), dp(8), dp(8), dp(8));
        suggestionStrip.setVisibility(View.GONE);
        TextView label = tv("Copiloto MK sugere:", 11, MUTED, true);
        suggestionStrip.addView(label);
        suggestionText = tv("", 13, Color.parseColor("#A8A8A8"), false);
        suggestionText.setTypeface(Typeface.MONOSPACE);
        suggestionText.setMaxLines(4);
        suggestionText.setPadding(0, dp(4), 0, dp(8));
        suggestionStrip.addView(suggestionText);
        LinearLayout actions = row();
        actions.addView(spacer());
        actions.addView(btn("Rejeitar", v -> hideSuggestion()));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(gap);
        actions.addView(accentBtn("Aceitar", v -> acceptSuggestion()));
        suggestionStrip.addView(actions);
        return suggestionStrip;
    }

    private View buildPanel(boolean land) {
        panelRoot = col();
        panelRoot.setBackgroundColor(BG);
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int h = panelExpanded
                ? (int) (screenH * (land ? 0.5 : 0.55))
                : (int) (screenH * (land ? 0.32 : 0.35));
        panelRoot.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));

        LinearLayout header = row();
        header.setBackgroundColor(SIDEBAR);
        header.setPadding(dp(8), 0, dp(4), 0);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = row();
        tabs.addView(panelTabBtn("Terminal", "terminal"));
        tabs.addView(panelTabBtn("Build", "build"));
        tabs.addView(panelTabBtn("Teste", "teste"));
        tabs.addView(panelTabBtn("Saída", "saída"));
        hs.addView(tabs);
        header.addView(hs, new LinearLayout.LayoutParams(0, dp(44), 1));
        header.addView(smallIconBtn(R.drawable.ic_expand,
                panelExpanded ? "Reduzir painel" : "Expandir painel", v -> {
                    panelExpanded = !panelExpanded;
                    buildUi();
                }));
        header.addView(smallIconBtn(R.drawable.ic_x, "Fechar painel",
                v -> { panelVisible = false; buildUi(); }));
        panelRoot.addView(header);

        panelContent = col();
        panelRoot.addView(panelContent, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        fillPanel();
        return panelRoot;
    }

    private Button panelTabBtn(String label, String tab) {
        Button b = btn(label, v -> {
            panelTab = tab;
            if ("terminal".equals(tab)) ensureShell();
            buildUi();
        });
        b.setBackgroundColor(tab.equals(panelTab) ? BG : Color.TRANSPARENT);
        b.setTextColor(tab.equals(panelTab) ? Color.WHITE : MUTED);
        b.setTextSize(12);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setMinHeight(dp(44));
        b.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        return b;
    }

    private void fillPanel() {
        panelContent.removeAllViews();
        if ("terminal".equals(panelTab)) {
            panelContent.addView(buildTerminalView(), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else if ("teste".equals(panelTab)) {
            panelContent.addView(buildTestView(), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else if ("build".equals(panelTab)) {
            panelContent.addView(buildBuildView(), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            ScrollView sv = new ScrollView(this);
            outputView = tv(outputBuffer.toString(), 12, TEXT, false);
            outputView.setTypeface(Typeface.MONOSPACE);
            outputView.setPadding(dp(12), dp(8), dp(12), dp(8));
            outputView.setTextIsSelectable(true);
            sv.addView(outputView);
            panelContent.addView(sv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            scrollToBottom(outputView);
        }
    }

    private View buildStatusBar(boolean land) {
        LinearLayout bar = row();
        bar.setBackgroundColor(ACCENT);
        bar.setPadding(dp(8), 0, dp(8), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(24)));
        statusLeft = tv("", 11, Color.WHITE, false);
        statusLeft.setSingleLine(true);
        bar.addView(statusLeft, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        statusRight = tv("", 11, Color.WHITE, false);
        statusRight.setSingleLine(true);
        bar.addView(statusRight);
        cancelBtn = tv("Cancelar", 11, Color.WHITE, true);
        cancelBtn.setPadding(dp(10), dp(2), dp(10), dp(2));
        cancelBtn.setBackgroundColor(Color.parseColor("#C42B1C"));
        cancelBtn.setContentDescription("Cancelar o que está rodando");
        cancelBtn.setClickable(true);
        cancelBtn.setOnClickListener(v -> cancelRunning("botao-status"));
        cancelBtn.setVisibility(cancelableRunning()
                ? View.VISIBLE : View.GONE);
        bar.addView(cancelBtn);
        TextView logBtn = tv("log", 10,
                Color.parseColor("#BFE3FF"), true);
        logBtn.setPadding(dp(10), dp(2), dp(2), dp(2));
        logBtn.setContentDescription("Log pro Duck");
        logBtn.setClickable(true);
        logBtn.setOnClickListener(v -> showDuckLog());
        bar.addView(logBtn);
        bar.setOnLongClickListener(v -> {
            showDuckLog();
            return true;
        });
        return bar;
    }

    private float fontSize() { return prefs.getFloat("fontSize", 13f); }
    private boolean wrapOn() { return prefs.getBoolean("wrap", true); }

    // ---------------------------------------------------------------- sidebar
    private void fillSidebar() {
        if (sidebarContainer == null) return;
        sidebarContainer.removeAllViews();
        switch (sidebarMode) {
            case "search": sidebarContainer.addView(buildSearchSidebar()); break;
            case "skills": sidebarContainer.addView(buildSkillsSidebar()); break;
            case "settings": sidebarContainer.addView(buildSettingsSidebar()); break;
            case "projeto": sidebarContainer.addView(buildProjectSidebar()); break;
            case "git": sidebarContainer.addView(buildGitSidebar()); break;
            default: sidebarContainer.addView(buildExplorerSidebar()); break;
        }
    }

    private View sidebarHeader(String title) {
        LinearLayout h = row();
        h.setPadding(dp(12), dp(8), dp(4), dp(4));
        TextView t = tv(title, 12, MUTED, true);
        t.setSingleLine(true);
        h.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return h;
    }

    /** Linha compacta de acoes do explorador (sem cartoes de exemplo). */
    private View buildWelcomeActions() {
        LinearLayout box = col();
        box.setPadding(dp(12), dp(4), dp(12), dp(8));
        Button ask = accentBtn("Pedir pra IA", v -> openCopiloto(null));
        ask.setTextSize(13);
        ask.setContentDescription("Abrir o chat do Copiloto MK");
        Button proj = smallBtn("Novo projeto", v -> newAndroidProjectDialog());
        Button file = smallBtn("Novo arquivo", v -> newFileDialog(workspace));
        Button zip = smallBtn("Importar arquivo", v -> pickAnyFile());
        zip.setContentDescription("Importar qualquer arquivo do celular: ZIP e APK são extraídos e anexados pra IA");
        if (landscape()) {
            box.addView(ask, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            LinearLayout row2 = row();
            row2.setPadding(0, dp(8), 0, 0);
            row2.addView(proj, new LinearLayout.LayoutParams(0, dp(48), 1));
            View g = new View(this);
            g.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
            row2.addView(g);
            row2.addView(file, new LinearLayout.LayoutParams(0, dp(48), 1));
            box.addView(row2);
            LinearLayout row3 = row();
            row3.setPadding(0, dp(8), 0, 0);
            row3.addView(zip, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            box.addView(row3);
        } else {
            // Linha rolavel: rotulos inteiros, nada cortado em 1080px.
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row1 = row();
            Button[] acts = {ask, proj, file, zip};
            for (int i = 0; i < acts.length; i++) {
                if (i > 0) {
                    View g = new View(this);
                    g.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
                    row1.addView(g);
                }
                acts[i].setSingleLine(true);
                row1.addView(acts[i], new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
            }
            hs.addView(row1);
            box.addView(hs);
        }
        return box;
    }

    private View buildExplorerSidebar() {
        LinearLayout root = col();
        LinearLayout nameRow = row();
        nameRow.setPadding(dp(12), dp(8), dp(4), 0);
        android.widget.ImageView wsIcon = new android.widget.ImageView(this);
        wsIcon.setImageResource(R.drawable.ic_folder);
        wsIcon.setColorFilter(Color.parseColor("#DCB67A"));
        LinearLayout.LayoutParams wsIconLp =
                new LinearLayout.LayoutParams(dp(24), dp(24));
        wsIconLp.rightMargin = dp(8);
        nameRow.addView(wsIcon, wsIconLp);
        LinearLayout nameTexts = col();
        TextView wsName = tv(workspace.getName(), 15, Color.WHITE, true);
        wsName.setSingleLine(true);
        nameTexts.addView(wsName);
        TextView path = tv(workspace.getAbsolutePath(), 11, MUTED, false);
        path.setSingleLine(true);
        path.setEllipsize(android.text.TextUtils.TruncateAt.START);
        nameTexts.addView(path);
        nameTexts.setOnClickListener(v -> folderMenu());
        nameRow.addView(nameTexts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        nameRow.addView(iconBtn(R.drawable.ic_new_file, "Novo arquivo",
                v -> newFileDialog(workspace)));
        nameRow.addView(iconBtn(R.drawable.ic_folder_plus, "Nova pasta",
                v -> newFolderDialog(workspace)));
        nameRow.addView(iconBtn(R.drawable.ic_refresh, "Atualizar",
                v -> fillSidebar()));
        nameRow.addView(iconBtn(R.drawable.ic_more,
                "Mais opções de Arquivos", v -> folderMenu()));
        root.addView(nameRow);
        root.addView(buildWelcomeActions());

        ScrollView sv = new ScrollView(this);
        LinearLayout tree = col();
        tree.setPadding(dp(4), 0, dp(4), dp(16));
        addTreeRows(tree, workspace, 0);
        if (tree.getChildCount() == 0) {
            TextView empty = tv("Pasta vazia. Toque em + para criar um arquivo.",
                    13, MUTED, false);
            empty.setPadding(dp(12), dp(12), dp(12), dp(12));
            tree.addView(empty);
        }
        sv.addView(tree);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return root;
    }

    private void addTreeRows(LinearLayout tree, File dir, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        Arrays.sort(kids, (a, b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
        for (File f : kids) {
            if (!showHidden() && f.getName().startsWith(".")) continue;
            LinearLayout rowView = row();
            rowView.setPadding(dp(8 + depth * 16), dp(2), dp(8), dp(2));
            rowView.setMinimumHeight(dp(48));
            rowView.setClickable(true);
            rowView.setFocusable(true);
            rowView.setContentDescription(f.getName());
            boolean isActive = activeDoc != null && f.equals(activeDoc.file);
            if (isActive) {
                android.graphics.drawable.GradientDrawable bg =
                        new android.graphics.drawable.GradientDrawable();
                bg.setCornerRadius(dp(8));
                bg.setColor(SEL_BG);
                rowView.setBackground(bg);
            } else {
                android.util.TypedValue ripple = new android.util.TypedValue();
                if (getTheme().resolveAttribute(
                        android.R.attr.selectableItemBackground, ripple, true)) {
                    rowView.setBackgroundResource(ripple.resourceId);
                }
            }
            TextView chevron = tv(f.isDirectory()
                    ? (expandedDirs.contains(f.getAbsolutePath()) ? "▾" : "▸")
                    : "", 14, MUTED, false);
            chevron.setGravity(Gravity.CENTER);
            rowView.addView(chevron, new LinearLayout.LayoutParams(dp(16), dp(48)));
            rowView.addView(fileTypeIcon(f));
            LinearLayout texts = col();
            TextView label = tv(f.getName(), 14,
                    f.isDirectory() ? Color.WHITE : TEXT, f.isDirectory());
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(label);
            TextView sub = tv(fileSubtitle(f), 11, MUTED, false);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(sub);
            rowView.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            rowView.setOnClickListener(v -> {
                if (f.isDirectory()) {
                    if (!expandedDirs.remove(f.getAbsolutePath())) {
                        expandedDirs.add(f.getAbsolutePath());
                    }
                    fillSidebar();
                } else if (isContainerFile(f.getName())) {
                    containerFileDialog(f);
                } else {
                    openFile(f, true);
                    if (!landscape()) {
                        sidebarVisible = false;
                        portraitPage = "editor";
                        buildUi();
                    }
                }
            });
            rowView.setOnLongClickListener(v -> { fileMenu(f); return true; });
            rowView.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            tree.addView(rowView);
            if (f.isDirectory() && expandedDirs.contains(f.getAbsolutePath())) {
                addTreeRows(tree, f, depth + 1);
            }
        }
    }

    /** Icone por tipo: pasta vetorial ou selo colorido com a extensao. */
    private View fileTypeIcon(File f) {
        if (f.isDirectory()) {
            android.widget.ImageView icon = new android.widget.ImageView(this);
            icon.setImageResource(R.drawable.ic_folder);
            icon.setColorFilter(Color.parseColor("#DCB67A"));
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(dp(26), dp(26));
            lp.rightMargin = dp(10);
            icon.setLayoutParams(lp);
            return icon;
        }
        String name = f.getName().toLowerCase();
        String ext = name.contains(".")
                ? name.substring(name.lastIndexOf('.') + 1) : "";
        String label;
        int color;
        switch (ext) {
            case "js": case "ts": label = "JS"; color = 0xFFF7DF1E; break;
            case "html": case "htm": label = "HTML"; color = 0xFFE34C26; break;
            case "css": label = "CSS"; color = 0xFF42A5F5; break;
            case "py": label = "PY"; color = 0xFF4FC3F7; break;
            case "md": label = "MD"; color = 0xFF9D9D9D; break;
            case "java": label = "JAVA"; color = 0xFFF89820; break;
            case "kt": label = "KT"; color = 0xFFB388FF; break;
            case "xml": label = "XML"; color = 0xFFFFB74D; break;
            case "json": label = "JSON"; color = 0xFFFFCA28; break;
            case "apk": label = "APK"; color = 0xFF89D185; break;
            case "zip": label = "ZIP"; color = 0xFFFFD54F; break;
            case "sh": label = "SH"; color = 0xFF81C784; break;
            case "png": case "jpg": case "jpeg": case "gif": case "webp":
                label = "IMG"; color = 0xFFCE93D8; break;
            case "txt": label = "TXT"; color = 0xFFBDBDBD; break;
            default:
                label = ext.isEmpty() ? "•"
                        : ext.substring(0, Math.min(4, ext.length()))
                                .toUpperCase();
                color = 0xFF90A4AE;
                break;
        }
        TextView badgeIcon = tv(label, label.length() > 2 ? 8 : 10,
                color, true);
        badgeIcon.setGravity(Gravity.CENTER);
        badgeIcon.setSingleLine(true);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(6));
        bg.setColor(Color.parseColor("#1E1E1E"));
        bg.setStroke(dp(1), color);
        badgeIcon.setBackground(bg);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(dp(34), dp(26));
        lp.rightMargin = dp(10);
        badgeIcon.setLayoutParams(lp);
        return badgeIcon;
    }

    private String fileSubtitle(File f) {
        if (f.isDirectory()) {
            String[] kids = f.list();
            int n = 0;
            if (kids != null) {
                for (String k : kids) {
                    if (showHidden() || !k.startsWith(".")) n++;
                }
            }
            return "pasta · " + n + (n == 1 ? " item" : " itens");
        }
        long size = f.length();
        String sizeLabel = size < 1024 ? size + " B"
                : size < 1024 * 1024
                        ? String.format(java.util.Locale.getDefault(),
                                "%.1f KB", size / 1024.0)
                        : String.format(java.util.Locale.getDefault(),
                                "%.1f MB", size / (1024.0 * 1024));
        String when = new java.text.SimpleDateFormat("dd/MM HH:mm",
                java.util.Locale.getDefault())
                .format(new java.util.Date(f.lastModified()));
        return sizeLabel + " · " + when;
    }

    private void shareFile(File f) {
        if (f != null && SessionSync.isInternalPath(f.getAbsolutePath())) {
            toast("Pasta interna do app (.code-mobile) não é compartilhada: guarda seu histórico.");
            return;
        }
        try {
            String name = f.getName().toLowerCase();
            String mime = name.endsWith(".apk")
                    ? "application/vnd.android.package-archive"
                    : name.endsWith(".png") ? "image/png"
                    : name.endsWith(".jpg") || name.endsWith(".jpeg")
                            ? "image/jpeg"
                    : name.endsWith(".html") ? "text/html"
                    : name.endsWith(".json") ? "application/json"
                    : "text/plain";
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(mime);
            i.putExtra(Intent.EXTRA_STREAM, FileShareProvider.uriFor(f));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Compartilhar " + f.getName()));
        } catch (Exception e) {
            toast("Não consegui compartilhar: " + e.getMessage());
        }
    }

    private void folderMenu() {
        new AlertDialog.Builder(this)
                .setTitle("Pasta do workspace")
                .setItems(new String[]{"Ver projeto",
                        "Importar arquivo (qualquer tipo)",
                        "Nova pasta", "Abrir arquivo do celular (SAF)",
                        "Mostrar ocultos: "
                                + (showHidden() ? "ligado" : "desligado"),
                        "Instruções do Termux"}, (d, which) -> {
                    if (which == 0) openProjectViewer(workspace);
                    else if (which == 1) pickAnyFile();
                    else if (which == 2) newFolderDialog(workspace);
                    else if (which == 3) pickFileSaf();
                    else if (which == 4) toggleShowHidden();
                    else termuxInstructions();
                }).show();
    }

    private void fileMenu(File f) {
        List<String> items = new ArrayList<>();
        boolean isZip = !f.isDirectory() && isContainerFile(f.getName());
        if (isZip) {
            items.add("Extrair aqui");
            items.add("Extrair e anexar pra IA");
        }
        if (f.isDirectory()) items.add("Ver projeto");
        if (!f.isDirectory()) items.add("Abrir");
        if (PreviewTools.isMermaidFile(f.getName())) {
            items.add("Ver diagrama");
        }
        if (f.isDirectory() && isAndroidProject(f)) items.add("Compilar APK");
        if (!f.isDirectory()) items.add("Compartilhar");
        items.add("Novo arquivo aqui");
        items.add("Nova pasta aqui");
        items.add("Renomear");
        items.add("Excluir");
        if (f.getName().toLowerCase().endsWith(".apk")) {
            items.add("Inspecionar APK");
            items.add("Instalar APK");
        }
        new AlertDialog.Builder(this)
                .setTitle(f.getName())
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    String item = items.get(which);
                    File parent = f.isDirectory() ? f : f.getParentFile();
                    switch (item) {
                        case "Extrair aqui":
                            startExtract(f.getName(),
                                    () -> new FileInputStream(f),
                                    f.getParentFile(), false,
                                    containerKind(f.getName()),
                                    f.getName().toLowerCase().endsWith(".apk") ? f : null);
                            break;
                        case "Extrair e anexar pra IA":
                            startExtract(f.getName(),
                                    () -> new FileInputStream(f),
                                    f.getParentFile(), true,
                                    containerKind(f.getName()),
                                    f.getName().toLowerCase().endsWith(".apk") ? f : null);
                            break;
                        case "Ver projeto": openProjectViewer(f); break;
                        case "Abrir": openFile(f, true); break;
                        case "Ver diagrama":
                            try {
                                showMermaidPreview(f.getName(),
                                        readText(f));
                            } catch (Exception e) {
                                toast("Não consegui ler o arquivo: "
                                        + e.getMessage());
                            }
                            break;
                        case "Compartilhar": shareFile(f); break;
                        case "Compilar APK":
                            if (!landscape()) portraitPage = "editor";
                            panelVisible = true;
                            panelTab = "build";
                            panelExpanded = true;
                            buildUi();
                            compileApk(false);
                            break;
                        case "Novo arquivo aqui": newFileDialog(parent); break;
                        case "Nova pasta aqui": newFolderDialog(parent); break;
                        case "Renomear": renameDialog(f); break;
                        case "Excluir": deleteDialog(f); break;
                        case "Inspecionar APK": inspectApkDialog(f); break;
                        case "Instalar APK": installApk(f); break;
                    }
                }).show();
    }

    private EditText dialogInput(String hint, String initial) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(initial);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        return e;
    }

    private void newFileDialog(File dir) {
        EditText input = dialogInput("nome-do-arquivo.py", "");
        new AlertDialog.Builder(this).setTitle("Novo arquivo")
                .setView(input)
                .setPositiveButton("Criar", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) { toast("Digite um nome."); return; }
                    File f = new File(dir, name);
                    if (f.exists()) { toast("Já existe um arquivo com esse nome."); return; }
                    if (writeText(f, "")) {
                        expandedDirs.add(dir.getAbsolutePath());
                        fillSidebar();
                        openFile(f, true);
                    } else toast("Não consegui criar o arquivo.");
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void newFolderDialog(File dir) {
        EditText input = dialogInput("nome-da-pasta", "");
        new AlertDialog.Builder(this).setTitle("Nova pasta")
                .setView(input)
                .setPositiveButton("Criar", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) { toast("Digite um nome."); return; }
                    File f = new File(dir, name);
                    if (f.mkdirs()) {
                        expandedDirs.add(dir.getAbsolutePath());
                        fillSidebar();
                        toast("Pasta criada.");
                    } else toast("Não consegui criar a pasta.");
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void renameDialog(File f) {
        EditText input = dialogInput("novo nome", f.getName());
        new AlertDialog.Builder(this).setTitle("Renomear")
                .setView(input)
                .setPositiveButton("Renomear", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    File dest = new File(f.getParentFile(), name);
                    if (f.renameTo(dest)) {
                        for (Doc doc : docs) {
                            if (f.equals(doc.file)) { doc.file = dest; doc.name = name; }
                        }
                        fillSidebar();
                        refreshTabs();
                        refreshStatus();
                    } else toast("Não consegui renomear.");
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void deleteDialog(File f) {
        new AlertDialog.Builder(this).setTitle("Excluir")
                .setMessage("Excluir \"" + f.getName() + "\""
                        + (f.isDirectory() ? " e tudo dentro dela" : "") + "?")
                .setPositiveButton("Excluir", (d, w) -> {
                    if (deleteRecursive(f)) {
                        docs.removeIf(doc -> doc.file != null
                                && doc.file.getAbsolutePath()
                                        .startsWith(f.getAbsolutePath()));
                        if (activeDoc != null && !docs.contains(activeDoc)) {
                            activeDoc = docs.isEmpty() ? null : docs.get(0);
                        }
                        if (docs.isEmpty()) {
                            Doc nd = new Doc();
                            nd.name = "sem-titulo.txt";
                            docs.add(nd);
                            activeDoc = nd;
                        }
                        buildUi();
                        toast("Excluído.");
                    } else toast("Não consegui excluir.");
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private boolean deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRecursive(k);
        }
        return f.delete();
    }

    private void pickFileSaf() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_OPEN_FILE);
        } catch (Exception e) {
            toast("Nenhum seletor de arquivos disponível.");
        }
    }

    @Override protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_PROJECTION && result == RESULT_OK && data != null) {
            onProjectionResult(result, data);
            return;
        }
        if (req == REQ_SPEECH && result == RESULT_OK && data != null) {
            java.util.ArrayList<String> results = data.getStringArrayListExtra(
                    android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                aiDraft = (aiDraft.trim().isEmpty() ? ""
                        : aiDraft.trim() + " ") + results.get(0);
                buildUi();
            }
            return;
        }
        if (req == REQ_ATTACH_IMAGE && result == RESULT_OK && data != null
                && data.getData() != null) {
            showImageModeModal(data.getData());
            return;
        }
        if (req == REQ_IMPORT_SKILL && result == RESULT_OK && data != null
                && data.getData() != null) {
            importSkillFromUri(data.getData());
            return;
        }
        if (req == REQ_RESTORE_BACKUP && result == RESULT_OK
                && data != null && data.getData() != null) {
            restoreBackupFromUri(data.getData());
            return;
        }
        if (req == REQ_MKIA_FILE && result == RESULT_OK
                && data != null && data.getData() != null) {
            onMkIaFilePicked(data.getData());
            return;
        }
        if ((req == REQ_IMPORT_ZIP || req == REQ_ATTACH_PHONE_FILE)
                && result == RESULT_OK && data != null
                && data.getData() != null) {
            handleAnyFileUri(data.getData());
            return;
        }
        if (req == REQ_OPEN_FILE && result == RESULT_OK && data != null
                && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) { }
            new Thread(() -> {
                try {
                    String text;
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        text = new String(readAll(in), StandardCharsets.UTF_8);
                    }
                    String name = queryDisplayName(uri);
                    ui.post(() -> {
                        Doc d = new Doc();
                        d.name = name;
                        d.uri = uri;
                        d.text = text;
                        docs.add(d);
                        activateDoc(d);
                        toast("Arquivo aberto. Salvar grava de volta no original.");
                    });
                } catch (Exception e) {
                    ui.post(() -> toast("Não consegui abrir: " + e.getMessage()));
                }
            }).start();
        }
    }

    private String queryDisplayName(Uri uri) {
        try (android.database.Cursor c = getContentResolver()
                .query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) { }
        String seg = uri.getLastPathSegment();
        return seg == null ? "arquivo.txt" : seg;
    }

    // ------------------------------------------------------------------ busca
    private View buildSearchSidebar() {
        LinearLayout root = col();
        root.addView(sidebarHeader("BUSCAR NO WORKSPACE"));
        LinearLayout inputRow = row();
        inputRow.setPadding(dp(12), dp(4), dp(12), dp(8));
        EditText input = new EditText(this);
        input.setHint("Texto para buscar em todos os arquivos");
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setSingleLine(true);
        input.setBackgroundColor(BG);
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        inputRow.addView(input, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(inputRow);
        LinearLayout btnRow = row();
        btnRow.setPadding(dp(12), 0, dp(12), dp(8));
        Button searchBtn = accentBtn("Buscar", null);
        btnRow.addView(searchBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        root.addView(btnRow);
        ScrollView sv = new ScrollView(this);
        LinearLayout results = col();
        results.setPadding(dp(12), 0, dp(12), dp(16));
        sv.addView(results);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        Runnable runSearch = () -> {
            String q = input.getText().toString();
            if (q.isEmpty()) { toast("Digite o que buscar."); return; }
            results.removeAllViews();
            results.addView(tv("Buscando...", 13, MUTED, false));
            new Thread(() -> {
                List<String[]> hits = new ArrayList<>();
                searchInDir(workspace, q.toLowerCase(), hits);
                ui.post(() -> {
                    results.removeAllViews();
                    results.addView(tv(hits.size() + " resultado(s)", 12, MUTED, true));
                    for (String[] hit : hits) {
                        TextView rowView = tv(hit[0] + ":" + hit[1] + "  " + hit[2],
                                13, TEXT, false);
                        rowView.setPadding(0, dp(10), 0, dp(10));
                        rowView.setMinHeight(dp(48));
                        rowView.setOnClickListener(v -> {
                            openFile(new File(workspace, hit[0]), true);
                            gotoLine(Integer.parseInt(hit[1]));
                            if (!landscape()) { sidebarVisible = false; buildUi(); }
                        });
                        results.addView(rowView);
                    }
                });
            }).start();
        };
        searchBtn.setOnClickListener(v -> runSearch.run());
        input.setOnEditorActionListener((v, a, e) -> { runSearch.run(); return true; });
        return root;
    }

    private void searchInDir(File dir, String q, List<String[]> hits) {
        File[] kids = dir.listFiles();
        if (kids == null || hits.size() > 200) return;
        for (File f : kids) {
            if (f.isDirectory()) {
                if (!f.getName().startsWith(".")) searchInDir(f, q, hits);
            } else if (isTextFile(f) && f.length() < 1_000_000) {
                try {
                    String[] lines = readText(f).split("\n", -1);
                    for (int i = 0; i < lines.length; i++) {
                        if (lines[i].toLowerCase().contains(q)) {
                            hits.add(new String[]{relPath(f), String.valueOf(i + 1),
                                    lines[i].trim()});
                            if (hits.size() > 200) return;
                        }
                    }
                } catch (Exception ignored) { }
            }
        }
    }

    private boolean isTextFile(File f) {
        String n = f.getName().toLowerCase();
        String[] exts = {".txt", ".md", ".py", ".js", ".ts", ".java", ".kt", ".html",
                ".css", ".json", ".xml", ".sh", ".c", ".h", ".cpp", ".gradle",
                ".properties", ".yml", ".yaml", ".toml", ".csv", ".gitignore",
                ".mmd", ".mermaid"};
        for (String e : exts) if (n.endsWith(e)) return true;
        return !n.contains(".");
    }

    private void gotoLine(int line) {
        if (editor == null) return;
        String text = editor.getText().toString();
        int pos = 0, cur = 1;
        while (cur < line && pos < text.length()) {
            int nl = text.indexOf('\n', pos);
            if (nl < 0) break;
            pos = nl + 1;
            cur++;
        }
        editor.requestFocus();
        editor.setSelection(Math.min(pos, text.length()));
    }


    private TextView chipView(String label, boolean active) {
        TextView chip = tv(label, 13, active ? Color.WHITE : TEXT, active);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(active ? ACCENT : Color.parseColor("#3A3D41"));
        chip.setBackground(bg);
        chip.setClickable(true);
        chip.setFocusable(true);
        return chip;
    }

    private void saveTypedKeyIfAny() {
        if (settingsKeyInput == null || settingsKeyProvider == null) return;
        // Copilot nao tem chave digitada: o campo dele e o Client ID.
        if (AiEngine.PROVIDER_COPILOT.equals(settingsKeyProvider)) return;
        if (AiEngine.PROVIDER_MKIA.equals(settingsKeyProvider)) return;
        String key = settingsKeyInput.getText().toString().trim();
        if (key.isEmpty()) return;
        String enc = Crypto.encrypt(key);
        if (enc == null) { toast("Falha ao cifrar a chave."); return; }
        prefs.edit().putString(
                "apiKeyEnc_" + providerSlug(settingsKeyProvider), enc).apply();
        settingsKeyInput.setText("");
        apiState = "";
        refreshStatus();
    }

    /** Client ID nao e segredo: salva local, sem cifrar. Vazio apaga. */
    private void saveCopilotClientIdIfAny() {
        if (settingsClientIdInput == null) return;
        String id = settingsClientIdInput.getText().toString().trim();
        if (id.isEmpty()) {
            prefs.edit().remove("githubClientId").apply();
        } else {
            prefs.edit().putString("githubClientId", id).apply();
        }
    }

    private String copilotClientId() {
        return prefs.getString("githubClientId", "");
    }

    private boolean copilotConnected() {
        return prefs.getString("apiKeyEnc_copilot", null) != null;
    }

    private void testApiKey(String provider) {
        boolean copilot = AiEngine.PROVIDER_COPILOT.equals(provider);
        String key = apiKey();
        if (key == null) {
            toast(copilot
                    ? "Entre com GitHub primeiro, depois toque em Testar conexão."
                    : "Cole a chave primeiro, depois toque em Testar chave.");
            return;
        }
        toast(copilot ? "Testando a conexão..." : "Testando a chave...");
        new Thread(() -> {
            try {
                if (copilot) {
                    Models.fetchCopilot(key);
                    String login = CopilotAuth.fetchLogin(key);
                    if (!login.isEmpty()) {
                        prefs.edit().putString("githubLogin", login).apply();
                    }
                } else if (AiEngine.PROVIDER_OPENROUTER.equals(provider)) {
                    Models.validateOpenRouterKey(key);
                } else if (AiEngine.PROVIDER_GEMINI.equals(provider)) {
                    Models.fetchGemini(key);
                }
                ui.post(() -> {
                    toast(copilot
                            ? "Conexão OK. Atualizando a lista de modelos..."
                            : "Chave OK. Atualizando a lista de modelos...");
                    refreshModels(provider, key, msg -> {
                        toast(msg);
                        fillSidebar();
                    });
                });
            } catch (Exception e) {
                String m = String.valueOf(e.getMessage());
                String friendly = copilot
                        ? m
                        : m.contains("401") || m.contains("403")
                                || m.contains("400")
                                ? "Chave recusada. Confira se colou a chave certa do "
                                        + provider + "."
                                : "Não consegui validar agora (" + m
                                        + "). Confira a internet e tente de novo.";
                ui.post(() -> toast(friendly));
            }
        }).start();
    }

    private void showModelPicker() {
        String provider = currentProvider();
        if (AiEngine.PROVIDER_OPENAI.equals(provider)) {
            toast("No Personalizado, o modelo é digitado em Configurações.");
            openArea("config");
            return;
        }
        LinearLayout root = col();
        root.setPadding(dp(12), dp(8), dp(12), dp(8));
        EditText search = settingsInput("Buscar modelo...", "");
        root.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        LinearLayout toggleHost = col();
        root.addView(toggleHost);
        TextView info = tv("", 11, MUTED, false);
        info.setPadding(0, dp(4), 0, dp(4));
        root.addView(info);
        ScrollView sv = new ScrollView(this);
        LinearLayout list = col();
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(420)));
        Button refresh = btn("Atualizar lista da internet", v -> {
            toast("Buscando modelos...");
            refreshModels(provider, apiKey(), msg -> {
                toast(msg);
                showModelPicker();
            });
        });
        root.addView(refresh, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Modelos — " + provider)
                .setView(root)
                .setNegativeButton("Fechar", null)
                .create();

        Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () -> {
            toggleHost.removeAllViews();
            toggleHost.addView(toggleRow("Mostrar só grátis", "freeOnly",
                    true, renderRef[0]));
            boolean freeOnly = prefs.getBoolean("freeOnly", true);
            String q = search.getText().toString().trim().toLowerCase();
            List<Models.Info> all = modelList(provider);
            long freeCount = 0;
            for (Models.Info i : all) if (i.free) freeCount++;
            long updated = prefs.getLong(
                    "modelsUpdated_" + providerSlug(provider), 0);
            info.setText(all.size() + " modelos de chat · " + freeCount
                    + " grátis · " + (updated == 0
                            ? "lista embutida"
                            : "atualizada em " + new java.text.SimpleDateFormat(
                                    "dd/MM HH:mm",
                                    java.util.Locale.getDefault())
                                    .format(new java.util.Date(updated))));
            list.removeAllViews();
            int shown = 0;
            for (Models.Info m : all) {
                if (freeOnly && !m.free) continue;
                if (!q.isEmpty() && !(m.name + " " + m.id).toLowerCase()
                        .contains(q)) continue;
                shown++;
                boolean selected = m.id.equals(currentModel());
                LinearLayout card = col();
                card.setBackgroundColor(selected
                        ? Color.parseColor("#123A5C") : BG);
                card.setPadding(dp(12), dp(8), dp(12), dp(8));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.bottomMargin = dp(8);
                card.setLayoutParams(clp);
                LinearLayout titleRow = row();
                titleRow.addView(tv((selected ? "✓ " : "") + m.name, 14,
                        Color.WHITE, true), new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                if (m.recommended) {
                    TextView b = tv("Recomendado", 10, Color.WHITE, true);
                    b.setBackgroundColor(ACCENT);
                    b.setPadding(dp(6), dp(2), dp(6), dp(2));
                    titleRow.addView(b);
                }
                if (m.free) {
                    TextView b = tv("Grátis", 10, Color.WHITE, true);
                    b.setBackgroundColor(Color.parseColor("#2E7D32"));
                    b.setPadding(dp(6), dp(2), dp(6), dp(2));
                    LinearLayout.LayoutParams blp =
                            new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT);
                    blp.leftMargin = dp(6);
                    titleRow.addView(b, blp);
                }
                card.addView(titleRow);
                StringBuilder meta = new StringBuilder(m.id);
                if (!m.contextLabel().isEmpty()) {
                    meta.append("  ·  ").append(m.contextLabel());
                }
                meta.append("  ·  streaming");
                if (m.vision) meta.append("  ·  visão");
                if (m.tools) meta.append("  ·  ferramentas");
                card.addView(tv(meta.toString(), 11, MUTED, false));
                card.setClickable(true);
                card.setOnClickListener(v -> {
                    prefs.edit().putString(
                            "model_" + providerSlug(provider), m.id).apply();
                    toast(AiEngine.PROVIDER_COPILOT.equals(provider)
                            && !m.free
                            ? "Modelo: " + m.name + " (não confirmado "
                                    + "no plano Free)"
                            : "Modelo: " + m.name);
                    dialog.dismiss();
                    buildUi();
                });
                list.addView(card);
            }
            if (shown == 0) {
                list.addView(tv(freeOnly
                        ? "Nenhum modelo grátis bate com a busca. Atualize a "
                                + "lista ou desligue \"Mostrar só grátis\"."
                        : "Nenhum modelo bate com a busca.",
                        13, MUTED, false));
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s2, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s2, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s2) { renderRef[0].run(); }
        });
        renderRef[0].run();
        dialog.show();
    }

    // ------------------------------------------------------------ configuracao
    private View buildSettingsSidebar() {
        ScrollView sv = new ScrollView(this);
        LinearLayout root = col();
        root.setPadding(dp(12), dp(8), dp(12), dp(24));
        if (landscape()) root.addView(sidebarHeader("CONFIGURAÇÕES"));

        // ------------------------------------------------ Copiloto MK (IA)
        LinearLayout iaCard = settingsCard(R.drawable.ic_ai, "Copiloto MK (IA)");
        String provider = currentProvider();
        boolean custom = AiEngine.PROVIDER_OPENAI.equals(provider);
        boolean copilotProvider =
                AiEngine.PROVIDER_COPILOT.equals(provider);
        boolean mkIaProvider =
                AiEngine.PROVIDER_MKIA.equals(provider);
        iaCard.addView(tv(custom
                ? "Provedor personalizado (avançado): você informa modelo e URL."
                : mkIaProvider
                        ? "Modelo teu, offline, sem chave e sem cota. "
                                + "Liga e desliga no cartão MK IA logo "
                                + "abaixo."
                : copilotProvider
                        ? "Sem chave de API: o login é com sua conta "
                                + "GitHub, no cartão GitHub Copilot logo "
                                + "abaixo. Os modelos do seu plano "
                                + "aparecem na lista."
                        : "Só cole a chave. Modelo e endereço já vêm prontos: "
                        + "escolha o modelo na lista, sem digitar nome nem URL. "
                        + "A chave fica cifrada neste aparelho e nunca deve "
                        + "ser mandada no chat.", 12, MUTED, false));

        LinearLayout provRow = row();
        provRow.setPadding(0, dp(8), 0, dp(4));
        // MK IA so entra no seletor quando esta ligada.
        String[][] provDefs = mkIaOn()
                ? new String[][]{{"Gemini", AiEngine.PROVIDER_GEMINI},
                        {"OpenRouter", AiEngine.PROVIDER_OPENROUTER},
                        {"Copilot", AiEngine.PROVIDER_COPILOT},
                        {"MK IA", AiEngine.PROVIDER_MKIA},
                        {"Personalizado", AiEngine.PROVIDER_OPENAI}}
                : new String[][]{{"Gemini", AiEngine.PROVIDER_GEMINI},
                        {"OpenRouter", AiEngine.PROVIDER_OPENROUTER},
                        {"Copilot", AiEngine.PROVIDER_COPILOT},
                        {"Personalizado", AiEngine.PROVIDER_OPENAI}};
        for (String[] d : provDefs) {
            TextView chip = chipView(d[0], d[1].equals(provider));
            chip.setTextSize(12);
            chip.setMinWidth(dp(92));
            chip.setOnClickListener(v -> {
                saveTypedKeyIfAny();
                saveCopilotClientIdIfAny();
                prefs.edit().putString("provider", d[1]).apply();
                apiState = "";
                refreshStatus();
                fillSidebar();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
            lp.rightMargin = dp(8);
            provRow.addView(chip, lp);
        }
        TextView syncNote = tv(chatSynced
                ? "Chat sincronizado com o site: a mesma conversa "
                        + "aparece no app e no navegador."
                : "Chat sincronizado com o site: assim que o "
                        + "servidor-ponte subir, app e navegador "
                        + "compartilham a mesma conversa.",
                12, chatSynced ? GREEN : MUTED, false);
        syncNote.setPadding(0, dp(6), 0, dp(2));
        iaCard.addView(syncNote);
        HorizontalScrollView provScroll = new HorizontalScrollView(this);
        provScroll.setHorizontalScrollBarEnabled(false);
        provScroll.addView(provRow);
        iaCard.addView(provScroll);

        if (mkIaProvider) {
            settingsKeyInput = null;
            settingsKeyProvider = provider;
            TextView mkStatus = tv("MK IA ligada e pronta no chat. "
                    + "Pra desligar e liberar a RAM, use o cartão "
                    + "MK IA logo abaixo.",
                    12, GREEN, false);
            mkStatus.setPadding(0, dp(8), 0, dp(2));
            iaCard.addView(mkStatus);
        } else if (copilotProvider) {
            settingsKeyInput = null;
            settingsKeyProvider = provider;
            boolean connected = copilotConnected();
            String login = prefs.getString("githubLogin", "");
            TextView copStatus = tv(connected
                    ? "Conectado" + (login.isEmpty()
                            ? " ao GitHub." : " como " + login + ".")
                            + " Login cifrado neste aparelho."
                    : "Ainda não conectado. Use o cartão GitHub "
                            + "Copilot logo abaixo pra entrar.",
                    12, connected ? GREEN : MUTED, false);
            copStatus.setPadding(0, dp(8), 0, dp(2));
            iaCard.addView(copStatus);
        } else {
        boolean hasKey = hasSavedKey(provider);
        EditText apiKey = settingsInput(hasKey
                ? "Chave já salva (cole outra para trocar)"
                : "Cole sua chave de API", "");
        apiKey.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        settingsKeyInput = apiKey;
        settingsKeyProvider = provider;
        iaCard.addView(fieldLabel("Chave de API"));
        LinearLayout keyRow = row();
        keyRow.addView(apiKey, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button eye = smallBtn("Mostrar", v -> {
            boolean showing = (apiKey.getInputType()
                    & InputType.TYPE_TEXT_VARIATION_PASSWORD) == 0;
            apiKey.setInputType(InputType.TYPE_CLASS_TEXT | (showing
                    ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                    : InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
            ((Button) v).setText(showing ? "Mostrar" : "Ocultar");
        });
        LinearLayout.LayoutParams eyeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        eyeLp.leftMargin = dp(8);
        keyRow.addView(eye, eyeLp);
        Button paste = smallBtn("Colar", v -> {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager)
                            getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0)
                        .coerceToText(this);
                if (t != null) apiKey.setText(t.toString().trim());
            } else toast("Nada copiado para colar.");
        });
        LinearLayout.LayoutParams pasteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        pasteLp.leftMargin = dp(8);
        keyRow.addView(paste, pasteLp);
        iaCard.addView(keyRow);
        TextView keyStatus = tv(hasKey
                ? "Chave salva e cifrada neste aparelho."
                : "Nenhuma chave salva ainda para " + provider + ".",
                12, hasKey ? GREEN : MUTED, false);
        keyStatus.setPadding(0, dp(4), 0, dp(2));
        iaCard.addView(keyStatus);
        if (!custom) {
            String keyUrl = AiEngine.PROVIDER_OPENROUTER.equals(provider)
                    ? "https://openrouter.ai/keys"
                    : "https://aistudio.google.com/apikey";
            Button getKey = smallBtn("Pegar chave grátis", v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse(keyUrl)));
                } catch (Exception e) {
                    toast("Não consegui abrir o navegador.");
                }
            });
            LinearLayout.LayoutParams gkLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            gkLp.topMargin = dp(4);
            iaCard.addView(getKey, gkLp);
        }
        }

        EditText customModel = null;
        EditText customUrl = null;
        if (custom) {
            customModel = settingsInput("Modelo (ex.: gpt-4o-mini)",
                    prefs.getString("model_custom",
                            prefs.getString("model", "")));
            iaCard.addView(fieldLabel("Modelo"));
            iaCard.addView(customModel);
            customUrl = settingsInput("URL base (OpenAI-compatível)",
                    prefs.getString("baseUrl", "https://api.openai.com/v1"));
            iaCard.addView(fieldLabel("URL base"));
            iaCard.addView(customUrl);
        } else {
            iaCard.addView(fieldLabel("Modelo"));
            Models.Info sel = selectedModelInfo();
            LinearLayout modelRow = row();
            modelRow.setMinimumHeight(dp(52));
            modelRow.setClickable(true);
            modelRow.setFocusable(true);
            modelRow.setContentDescription("Trocar modelo de IA: "
                    + selectedModelName());
            android.util.TypedValue ripple = new android.util.TypedValue();
            if (getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackground, ripple, true)) {
                modelRow.setBackgroundResource(ripple.resourceId);
            }
            LinearLayout modelTexts = col();
            modelTexts.addView(tv(selectedModelName(), 15, Color.WHITE, false));
            TextView modelId = tv(currentModel(), 11, MUTED, false);
            modelId.setSingleLine(true);
            modelId.setEllipsize(android.text.TextUtils.TruncateAt.END);
            modelTexts.addView(modelId);
            modelRow.addView(modelTexts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (sel != null && sel.free) modelRow.addView(badge("Grátis", GREEN));
            if (sel != null && sel.recommended) {
                TextView rec = badge("Recomendado", ACCENT);
                LinearLayout.LayoutParams recLp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT);
                recLp.leftMargin = dp(6);
                modelRow.addView(rec, recLp);
            }
            TextView chevron = tv("›", 20, MUTED, false);
            chevron.setPadding(dp(8), 0, dp(2), 0);
            modelRow.addView(chevron);
            modelRow.setOnClickListener(v -> {
                saveTypedKeyIfAny();
                showModelPicker();
            });
            iaCard.addView(modelRow);
            if (sel == null || !sel.free) {
                TextView warn = tv(copilotProvider
                        ? "Atenção: este modelo não está confirmado no "
                                + "seu plano Free. Com \"Mostrar só grátis\" "
                                + "ligado, o app bloqueia o envio pra não "
                                + "gastar crédito do plano."
                        : "Atenção: este modelo não está confirmado "
                                + "como grátis na lista atual. Com \"Mostrar só grátis\" "
                                + "ligado, o app bloqueia o envio para não cobrar você.",
                        12, RED, false);
                warn.setPadding(0, dp(4), 0, dp(4));
                iaCard.addView(warn);
            }
            iaCard.addView(toggleRow("Mostrar só grátis", "freeOnly", true,
                    () -> fillSidebar()));
            long updated = prefs.getLong(
                    "modelsUpdated_" + providerSlug(provider), 0);
            String updatedLabel = updated == 0
                    ? "Lista embutida (ainda não atualizada da internet)."
                    : "Lista atualizada em " + new java.text.SimpleDateFormat(
                            "dd/MM HH:mm", java.util.Locale.getDefault())
                            .format(new java.util.Date(updated)) + ".";
            TextView updatedTv = tv(updatedLabel, 11, MUTED, false);
            updatedTv.setPadding(0, dp(2), 0, dp(6));
            iaCard.addView(updatedTv);
            LinearLayout listBtns = row();
            listBtns.addView(smallBtn("Atualizar lista", v -> {
                saveTypedKeyIfAny();
                toast("Buscando modelos...");
                refreshModels(provider, apiKey(), msg -> {
                    toast(msg);
                    fillSidebar();
                });
            }), new LinearLayout.LayoutParams(0, dp(44), 1));
            View lgap = new View(this);
            lgap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
            listBtns.addView(lgap);
            listBtns.addView(smallBtn(copilotProvider
                    ? "Testar conexão" : "Testar chave", v -> {
                saveTypedKeyIfAny();
                testApiKey(provider);
            }), new LinearLayout.LayoutParams(0, dp(44), 1));
            iaCard.addView(listBtns);
            TextView limits = tv(copilotProvider
                    ? "Limites do Copilot Free: cota de chat/agente do "
                            + "plano, que renova conforme o GitHub. "
                            + "Modelo sem selo Grátis pode gastar "
                            + "crédito: com \"Mostrar só grátis\" ligado, "
                            + "ele nem envia. Erro 429 = limite atingido."
                    : "Limites do grátis: OpenRouter grátis tem "
                            + "limite de pedidos por minuto/dia; Gemini grátis tem "
                            + "cota por modelo. Se aparecer erro 429, espere ou "
                            + "troque de modelo/provedor.", 11, MUTED, false);
            limits.setPadding(0, dp(6), 0, 0);
            iaCard.addView(limits);
        }

        // Avancado (recolhido): custo estimado por 1M tokens
        LinearLayout advHeader = row();
        advHeader.setMinimumHeight(dp(48));
        advHeader.setClickable(true);
        advHeader.setContentDescription("Avançado: custo estimado");
        advHeader.addView(tv("Avançado", 14, TEXT, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView advChevron = tv(settingsAdvancedOpen ? "▾" : "›", 18,
                MUTED, false);
        advHeader.addView(advChevron);
        iaCard.addView(advHeader);
        LinearLayout advBody = col();
        advBody.setVisibility(settingsAdvancedOpen ? View.VISIBLE : View.GONE);
        float savedPrice = prefs.getFloat("pricePer1M", 0f);
        EditText price = settingsInput(
                "Preço por 1M tokens em US$ (0 = não mostrar)",
                savedPrice > 0 ? String.valueOf(savedPrice) : "");
        price.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        advBody.addView(fieldLabel("Custo estimado (opcional)"));
        advBody.addView(price);
        TextView priceHint = tv("Se preencher, a barra de status mostra o "
                + "custo estimado da sessão. Sem preço, mostra só os tokens.",
                12, MUTED, false);
        priceHint.setPadding(0, dp(4), 0, dp(4));
        advBody.addView(priceHint);
        iaCard.addView(advBody);
        advHeader.setOnClickListener(v -> {
            settingsAdvancedOpen = !settingsAdvancedOpen;
            advBody.setVisibility(settingsAdvancedOpen
                    ? View.VISIBLE : View.GONE);
            advChevron.setText(settingsAdvancedOpen ? "▾" : "›");
        });

        final EditText fCustomModel = customModel;
        final EditText fCustomUrl = customUrl;
        LinearLayout aiBtns = row();
        aiBtns.setPadding(0, dp(8), 0, 0);
        Button saveIa = accentBtn("Salvar IA", v -> {
            SharedPreferences.Editor e = prefs.edit();
            if (fCustomModel != null) {
                e.putString("model_custom",
                        fCustomModel.getText().toString().trim());
            }
            if (fCustomUrl != null) {
                e.putString("baseUrl", fCustomUrl.getText().toString().trim());
            }
            try {
                String pr = price.getText().toString().trim().replace(",", ".");
                e.putFloat("pricePer1M", pr.isEmpty() ? 0f : Float.parseFloat(pr));
            } catch (Exception ignored) {
                e.putFloat("pricePer1M", 0f);
            }
            e.apply();
            saveTypedKeyIfAny();
            saveCopilotClientIdIfAny();
            toast("Configurações da IA salvas.");
            apiState = "";
            refreshStatus();
            fillSidebar();
        });
        saveIa.setTextSize(13);
        aiBtns.addView(saveIa, new LinearLayout.LayoutParams(0, dp(44), 1));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        aiBtns.addView(gap);
        Button removeKey = smallBtn(copilotProvider
                ? "Desconectar" : mkIaProvider
                        ? "Desligar MK IA" : "Remover chave", v -> {
            if (copilotProvider) {
                disconnectCopilot();
                return;
            }
            if (mkIaProvider) {
                mkIaTurnOff();
                return;
            }
            prefs.edit()
                    .remove("apiKeyEnc_" + providerSlug(provider))
                    .remove("apiKeyEnc").apply();
            toast("Chave removida.");
            apiState = "";
            refreshStatus();
            fillSidebar();
        });
        aiBtns.addView(removeKey, new LinearLayout.LayoutParams(0, dp(44), 1));
        iaCard.addView(aiBtns);
        root.addView(iaCard);

        // ------------------------------------------------- GitHub Copilot
        root.addView(copilotSettingsCard());

        // ------------------------------------------------------ MK IA
        root.addView(mkIaSettingsCard());

        // ---------------------------------------------------------- Editor
        LinearLayout editorCard = settingsCard(R.drawable.ic_inline, "Editor");
        editorCard.addView(toggleRow("Salvar automaticamente",
                "autosave", true, null));
        editorCard.addView(toggleRow("Quebrar linhas", "wrap", true,
                () -> buildUi()));
        LinearLayout fontRow = row();
        fontRow.setMinimumHeight(dp(48));
        fontRow.addView(tv("Tamanho da fonte", 14, TEXT, false),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button fontMinus = smallBtn("A-", v -> setFontSize(fontSize() - 1));
        fontRow.addView(fontMinus, new LinearLayout.LayoutParams(dp(48), dp(44)));
        TextView fontVal = tv(String.valueOf((int) fontSize()), 15,
                Color.WHITE, true);
        fontVal.setGravity(Gravity.CENTER);
        fontRow.addView(fontVal, new LinearLayout.LayoutParams(dp(40), dp(44)));
        Button fontPlus = smallBtn("A+", v -> setFontSize(fontSize() + 1));
        fontRow.addView(fontPlus, new LinearLayout.LayoutParams(dp(48), dp(44)));
        editorCard.addView(fontRow);
        root.addView(editorCard);

        // -------------------------------------------------------- Copiloto
        LinearLayout copCard = settingsCard(R.drawable.ic_sparkles, "Copiloto");
        copCard.addView(fieldLabel("Velocidade da IA escrevendo na tela"));
        String[][] speedDefs = {{"Lento", "lento"}, {"Normal", "normal"},
                {"Rápido", "rapido"}, {"Na hora", "instantaneo"}};
        String curSpeed = prefs.getString("writeSpeed", "normal");
        LinearLayout speedRow = row();
        for (String[] d : speedDefs) {
            TextView chip = chipView(d[0], d[1].equals(curSpeed));
            chip.setTextSize(12);
            chip.setOnClickListener(v -> {
                prefs.edit().putString("writeSpeed", d[1]).apply();
                fillSidebar();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(40), 1);
            lp.rightMargin = dp(8);
            speedRow.addView(chip, lp);
        }
        copCard.addView(speedRow);
        copCard.addView(toggleRow("Completação inline ao digitar",
                "completionOn", true, null));
        copCard.addView(toggleRow("IA pode executar sem perguntar",
                "autoApprove", false, null));
        copCard.addView(toggleRow("Permitir tudo (menos perigosos)",
                "permitAll", false, null));
        TextView permitHint = tv("Ligado: comandos comuns da IA "
                + "(incluindo curl baixando e executando script) "
                + "rodam sem perguntar, com aviso discreto no chat. "
                + "Comandos que apagam coisas fora do projeto sempre "
                + "pedem sua confirmação, e os absurdos (apagar tudo, "
                + "formatar) nunca executam.", 12, MUTED, false);
        permitHint.setPadding(0, dp(2), 0, 0);
        copCard.addView(permitHint);
        TextView autoHint = tv("Desligado (recomendado): toda escrita de "
                + "arquivo e comando da IA pede sua aprovação antes.",
                12, MUTED, false);
        autoHint.setPadding(0, dp(2), 0, 0);
        copCard.addView(autoHint);
        root.addView(copCard);

        // ------------------------------------------------- Testar aplicativos
        LinearLayout testCard = settingsCard(R.drawable.ic_test,
                "Testar aplicativos");
        boolean a11y = accessibilityActive();
        LinearLayout a11yRow = row();
        a11yRow.setMinimumHeight(dp(48));
        a11yRow.addView(tv("Acessibilidade", 14, TEXT, false),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        a11yRow.addView(badge(a11y ? "ATIVA" : "desligada",
                a11y ? GREEN : RED));
        testCard.addView(a11yRow);
        TextView a11yHint = tv("Para a IA abrir e testar só o app que você "
                + "compilou aqui (prints e toques dentro dele). No POCO: "
                + "Ajustes > Acessibilidade > Apps instalados > Code "
                + "Mobile MK > ativar. Se bloquear com \"configuração "
                + "restrita\": Ajustes > Apps > Code Mobile MK > ⋮ > "
                + "Permitir configurações restritas, e tente de novo.",
                12, MUTED, false);
        a11yHint.setPadding(0, dp(2), 0, dp(8));
        testCard.addView(a11yHint);
        Button a11yBtn = accentBtn("Ativar acessibilidade",
                v -> openAccessibilitySettings());
        a11yBtn.setTextSize(13);
        testCard.addView(a11yBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        root.addView(testCard);

        // ---------------------------------------------------------- Shizuku
        root.addView(shizukuSettingsCard());

        // ----------------------------------------------------------- Backup
        root.addView(backupSettingsCard());

        // ---------------------------------------------------------- Sistema
        LinearLayout sysCard = settingsCard(R.drawable.ic_settings, "Sistema");
        int pending = pendingPermissions();
        sysCard.addView(settingsRow(R.drawable.ic_shield, "Permissões do app",
                pending == 0 ? "Tudo concedido"
                        : pending + (pending == 1
                                ? " pendência" : " pendências"),
                v -> showPermissions()));
        sysCard.addView(settingsRow(R.drawable.ic_terminal,
                "Instruções do Termux", "Ponte para rodar e compilar",
                v -> termuxInstructions()));
        sysCard.addView(settingsRow(R.drawable.ic_folder,
                "Recriar exemplos",
                "Traz de volta README, main.py, site e MeuAppAndroid, "
                        + "sem sobrescrever o que já existe",
                v -> recreateSamples()));
        sysCard.addView(settingsRow(R.drawable.ic_info, "Sobre e limites",
                "Code Mobile MK " + appVersionLabel(), v -> showAbout()));
        TextView screen = tv("Code Mobile MK " + appVersionLabel()
                + "\n" + screenInfo() + "\nLayout em dp/sp: acompanha a "
                + "resolução de fábrica do aparelho e mudanças de tamanho "
                + "de exibição/fonte da MIUI.", 11, MUTED, false);
        screen.setPadding(0, dp(8), 0, 0);
        sysCard.addView(screen);
        root.addView(sysCard);

        sv.addView(root);
        return sv;
    }

    // ---------------------------------------------------------- MK IA
    private String mkIaState() {
        return prefs.getString("mkIaState", MkIaTools.STATE_OFF);
    }

    private boolean mkIaOn() {
        return MkIaTools.STATE_ON.equals(mkIaState());
    }

    private String mkIaSize() {
        return prefs.getString("mkIaSize", MkIaTools.SIZE_7B);
    }

    private String mkIaPath(String size) {
        return prefs.getString("mkIaPath_" + size, "");
    }

    /** Cartao MK IA (offline): Liga/Desliga, 7B/3B, arquivo .gguf. */
    private LinearLayout mkIaSettingsCard() {
        LinearLayout card = settingsCard(R.drawable.ic_ai,
                "MK IA (offline)");
        String state = mkIaState();
        String size = mkIaSize();
        LinearLayout stateRow = row();
        stateRow.setMinimumHeight(dp(48));
        stateRow.addView(tv("Estado", 14, TEXT, false),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        stateRow.addView(badge(MkIaTools.stateLabel(state),
                MkIaTools.STATE_ON.equals(state) ? GREEN
                        : MkIaTools.STATE_ERROR.equals(state)
                                ? RED : MUTED));
        card.addView(stateRow);
        String msg = prefs.getString("mkIaMsg", "");
        TextView hint = tv(msg.isEmpty()
                ? "Teu modelo treinado, rodando no celular pelo "
                        + "Termux, sem internet, sem chave e sem cota. "
                        + "O app nunca baixa o modelo sozinho: tu "
                        + "escolhe o arquivo .gguf e aperta Ligar."
                : msg, 12, MUTED, false);
        hint.setPadding(0, dp(2), 0, dp(6));
        card.addView(hint);

        card.addView(fieldLabel("Tamanho do modelo"));
        LinearLayout sizeRow = row();
        for (String s : new String[]{MkIaTools.SIZE_7B,
                MkIaTools.SIZE_3B}) {
            TextView chip = chipView("MK IA " + s, s.equals(size));
            chip.setTextSize(12);
            chip.setOnClickListener(v -> {
                if (mkIaOn()) {
                    toast("Desliga a MK IA antes de trocar o tamanho.");
                    return;
                }
                prefs.edit().putString("mkIaSize", s).apply();
                fillSidebar();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(44), 1);
            lp.rightMargin = dp(8);
            sizeRow.addView(chip, lp);
        }
        card.addView(sizeRow);
        TextView ram = tv(MkIaTools.ramHint(size), 12, MUTED, false);
        ram.setPadding(0, dp(6), 0, dp(2));
        card.addView(ram);

        card.addView(fieldLabel("Arquivo do modelo (.gguf)"));
        EditText pathInput = settingsInput(
                "/storage/emulated/0/Download/"
                        + MkIaTools.defaultFileName(size),
                mkIaPath(size));
        card.addView(pathInput);
        LinearLayout pickRow = row();
        pickRow.setPadding(0, dp(8), 0, 0);
        pickRow.addView(smallBtn("Escolher arquivo .gguf", v -> {
            prefs.edit().putString("mkIaPath_" + size,
                    pathInput.getText().toString().trim()).apply();
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            try {
                startActivityForResult(i, REQ_MKIA_FILE);
            } catch (Exception e) {
                toast("Nenhum seletor de arquivos disponível.");
            }
        }), new LinearLayout.LayoutParams(0, dp(44), 1));
        card.addView(pickRow);

        LinearLayout btns = row();
        btns.setPadding(0, dp(8), 0, 0);
        boolean busy = MkIaTools.STATE_STARTING.equals(state);
        Button ligar = accentBtn(busy ? "Ligando..." : "Ligar", v -> {
            prefs.edit().putString("mkIaPath_" + size,
                    pathInput.getText().toString().trim()).apply();
            mkIaTurnOn();
        });
        ligar.setEnabled(!busy && !mkIaOn());
        btns.addView(ligar, new LinearLayout.LayoutParams(0, dp(48), 1));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        btns.addView(gap);
        Button desligar = smallBtn("Desligar", v -> mkIaTurnOff());
        desligar.setEnabled(mkIaOn() || busy);
        btns.addView(desligar,
                new LinearLayout.LayoutParams(0, dp(48), 1));
        card.addView(btns);
        TextView foot = tv("Servidor local no Termux, só neste "
                + "aparelho: 127.0.0.1 porta " + MkIaTools.PORT
                + ". Desligar mata o servidor e libera a RAM. "
                + "Se faltar o servidor, o erro te ensina a instalar.",
                11, MUTED, false);
        foot.setPadding(0, dp(6), 0, 0);
        card.addView(foot);
        return card;
    }

    private void onMkIaFilePicked(Uri uri) {
        String name = queryDisplayName(uri);
        String docId = null;
        try {
            docId = android.provider.DocumentsContract
                    .getDocumentId(uri);
        } catch (Exception ignored) { }
        String path = MkIaTools.pathFromDocumentId(docId);
        if (path != null && new File(path).isFile()) {
            prefs.edit().putString("mkIaPath_" + mkIaSize(), path).apply();
            toast("Arquivo escolhido: " + name);
            fillSidebar();
            return;
        }
        // Sem caminho real do seletor: tenta os locais comuns e,
        // se nao achar, copia o arquivo pra pasta conhecida do app
        // (Documents/CodeMobileMK/modelos), que o Termux enxerga.
        for (String cand : MkIaTools.commonCandidates(name, mkIaSize())) {
            if (new File(cand).isFile()) {
                prefs.edit().putString("mkIaPath_" + mkIaSize(), cand)
                        .apply();
                toast("Arquivo escolhido: " + name);
                fillSidebar();
                return;
            }
        }
        copyMkIaModel(uri, name);
    }

    /** Copia o .gguf escolhido pra pasta conhecida, com progresso. */
    private void copyMkIaModel(Uri uri, String name) {
        String size = mkIaSize();
        String dest = MkIaTools.copyDestination(name, size);
        long total = -1;
        try (android.database.Cursor c = getContentResolver()
                .query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(
                        android.provider.OpenableColumns.SIZE);
                if (idx >= 0 && !c.isNull(idx)) total = c.getLong(idx);
            }
        } catch (Exception ignored) { }
        File destFile = new File(dest);
        if (total > 0 && destFile.isFile()
                && destFile.length() == total) {
            prefs.edit().putString("mkIaPath_" + size, dest).apply();
            toast("Arquivo escolhido: " + name);
            fillSidebar();
            return;
        }
        prefs.edit().putString("mkIaMsg",
                "Copiando " + name + " pra pasta do app... "
                        + "Nao fecha o app.").apply();
        toast("Copiando o modelo pra pasta do app...");
        fillSidebar();
        final long totalFinal = total;
        new Thread(() -> {
            String error = null;
            try {
                File dir = destFile.getParentFile();
                if (dir != null && !dir.exists()) dir.mkdirs();
                File tmp = new File(dest + ".part");
                long copied = 0;
                long lastPct = -1;
                try (java.io.InputStream in =
                             getContentResolver().openInputStream(uri);
                     java.io.OutputStream out =
                             new java.io.FileOutputStream(tmp)) {
                    if (in == null) throw new java.io.IOException(
                            "seletor nao entregou o arquivo");
                    byte[] buf = new byte[1024 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        copied += n;
                        if (totalFinal > 0) {
                            long pct = copied * 100 / totalFinal;
                            if (pct != lastPct && pct % 5 == 0) {
                                lastPct = pct;
                                prefs.edit().putString("mkIaMsg",
                                        "Copiando " + name + ": "
                                                + pct + "%").apply();
                                ui.post(this::fillSidebar);
                            }
                        }
                    }
                }
                if (totalFinal > 0 && copied != totalFinal) {
                    throw new java.io.IOException("copia incompleta: "
                            + copied + " de " + totalFinal + " bytes");
                }
                if (destFile.exists()) destFile.delete();
                if (!tmp.renameTo(destFile)) {
                    throw new java.io.IOException(
                            "nao consegui finalizar a copia");
                }
            } catch (Exception e) {
                error = e.getMessage();
            }
            final String err = error;
            ui.post(() -> {
                if (err == null) {
                    prefs.edit().putString("mkIaPath_" + size, dest)
                            .putString("mkIaMsg",
                                    "Modelo copiado pra " + dest
                                            + ". Agora aperta Ligar.")
                            .apply();
                    toast("Modelo pronto: " + name);
                } else {
                    prefs.edit().putString("mkIaMsg",
                            "Nao consegui copiar o modelo: " + err
                                    + ". Confere o espaco livre e "
                                    + "escolhe o arquivo de novo.")
                            .apply();
                    toast("Falha ao copiar o modelo.");
                }
                fillSidebar();
            });
        }).start();
    }

    private void mkIaTurnOn() {
        String size = mkIaSize();
        String path = mkIaPath(size);
        String problem = MkIaTools.validatePath(path);
        if (problem != null) {
            prefs.edit().putString("mkIaState", MkIaTools.STATE_ERROR)
                    .putString("mkIaMsg", problem).apply();
            fillSidebar();
            return;
        }
        if (!termuxInstalled()) {
            prefs.edit().putString("mkIaState", MkIaTools.STATE_ERROR)
                    .putString("mkIaMsg", "O Termux não está instalado. "
                            + "A MK IA roda dentro dele: instala o "
                            + "Termux, abre uma vez, e aperta Ligar "
                            + "de novo.").apply();
            fillSidebar();
            return;
        }
        prefs.edit().putString("mkIaState", MkIaTools.STATE_STARTING)
                .putString("mkIaMsg", "Ligando a MK IA " + size
                        + ". Carregar o modelo pode levar de 30 "
                        + "segundos a 3 minutos. Não fecha o Termux.")
                .apply();
        fillSidebar();
        new Thread(() -> {
            // 1.4.9: o app faz tudo sozinho - confere, instala se
            // faltar (com aviso honesto), sobe e espera o /health.
            String check = runTermuxCaptureBlocking(
                    MkIaTools.checkScript(), 60, -1, true);
            if (check != null && check.contains("MK_IA_FALTA_INSTALAR")) {
                prefs.edit().putString("mkIaMsg",
                        "Instalando o servidor da MK IA no Termux "
                        + "(llama-cpp). Pode levar alguns minutos; "
                        + "nao fecha o Termux.").apply();
                ui.post(this::fillSidebar);
                runTermuxCaptureBlocking(MkIaTools.installScript(), 600,
                        -1, true);
                prefs.edit().putString("mkIaMsg",
                        "Servidor instalado. Carregando o modelo, "
                        + "pode levar de 30 segundos a 3 minutos.")
                        .apply();
                ui.post(this::fillSidebar);
            }
            String out = runTermuxCaptureBlocking(
                    MkIaTools.startScript(path, size), 300, -1, true);
            String[] parsed = MkIaTools.parseStartOutput(out);
            // Rede de seguranca: se o script desistiu mas o
            // servidor responde /health, ela esta ligada de
            // verdade (modelo lento pra carregar, por exemplo).
            if (!MkIaTools.STATE_ON.equals(parsed[0])
                    && mkIaHealthOk(45)) {
                parsed = new String[]{MkIaTools.STATE_ON,
                        "MK IA ligada. Ela ja aparece no seletor "
                        + "de modelo do chat."};
            }
            prefs.edit().putString("mkIaState", parsed[0])
                    .putString("mkIaMsg", parsed[1]).apply();
            if (MkIaTools.STATE_ON.equals(parsed[0])) {
                prefs.edit()
                        .putString("model_mkia",
                                MkIaTools.modelId(size))
                        .apply();
            }
            final String doneMsg = parsed[1];
            ui.post(() -> {
                toast(doneMsg);
                refreshStatus();
                fillSidebar();
            });
        }).start();
    }

    /**
     * Health check pelo proprio app (HTTP local liberado so p/
     * 127.0.0.1 na 1.4.9): espera ate timeoutSec o llama-server
     * responder ok. Bloqueante: chamar fora da UI.
     */
    private boolean mkIaHealthOk(int timeoutSec) {
        long deadline = System.currentTimeMillis()
                + timeoutSec * 1000L;
        while (System.currentTimeMillis() < deadline) {
            java.net.HttpURLConnection conn = null;
            try {
                conn = (java.net.HttpURLConnection) new java.net.URL(
                        MkIaTools.HEALTH_URL).openConnection();
                conn.setConnectTimeout(2000);
                conn.setReadTimeout(2000);
                if (conn.getResponseCode() == 200) {
                    try (BufferedReader r = new BufferedReader(
                            new java.io.InputStreamReader(
                                    conn.getInputStream(),
                                    StandardCharsets.UTF_8))) {
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = r.readLine()) != null) {
                            sb.append(line);
                        }
                        if (sb.toString().toLowerCase()
                                .contains("ok")) {
                            return true;
                        }
                    }
                }
            } catch (Exception ignored) {
                // servidor ainda subindo: tenta de novo
            } finally {
                if (conn != null) conn.disconnect();
            }
            try { Thread.sleep(2000); }
            catch (InterruptedException e) { return false; }
        }
        return false;
    }

    private void mkIaTurnOff() {
        prefs.edit().putString("mkIaState", MkIaTools.STATE_OFF)
                .putString("mkIaMsg", "Desligando e liberando a RAM...")
                .apply();
        if (AiEngine.PROVIDER_MKIA.equals(currentProvider())) {
            prefs.edit().putString("provider",
                    AiEngine.PROVIDER_GEMINI).apply();
        }
        fillSidebar();
        new Thread(() -> {
            runTermuxCaptureBlocking(MkIaTools.stopScript(), 30,
                    -1, true);
            prefs.edit().putString("mkIaState", MkIaTools.STATE_OFF)
                    .putString("mkIaMsg", "MK IA desligada. RAM "
                            + "liberada. Aperta Ligar quando quiser "
                            + "usar de novo.").apply();
            ui.post(() -> {
                toast("MK IA desligada.");
                refreshStatus();
                fillSidebar();
            });
        }).start();
    }

    /** Cartao GitHub Copilot (1.3.8): Client ID do MK + device flow. */
    private LinearLayout copilotSettingsCard() {
        LinearLayout card = settingsCard(R.drawable.ic_ai,
                "GitHub Copilot");
        boolean connected = copilotConnected();
        CopilotTools.State st = CopilotTools.state(
                copilotClientId(), connected, copilotWaiting);
        LinearLayout stateRow = row();
        stateRow.setMinimumHeight(dp(48));
        stateRow.addView(tv("Estado", 14, TEXT, false),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        stateRow.addView(badge(CopilotTools.stateLabel(st,
                prefs.getString("githubLogin", "")),
                st == CopilotTools.State.CONNECTED ? GREEN : RED));
        card.addView(stateRow);
        TextView hint = tv(CopilotTools.stateHint(st)
                + " Sem Client Secret: ele não é necessário.",
                12, MUTED, false);
        hint.setPadding(0, dp(2), 0, dp(4));
        card.addView(hint);

        card.addView(fieldLabel("Client ID do seu OAuth App"));
        LinearLayout idRow = row();
        EditText clientId = settingsInput(
                "Cole o Client ID (não é segredo)", copilotClientId());
        clientId.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        settingsClientIdInput = clientId;
        idRow.addView(clientId, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button paste = smallBtn("Colar", v -> {
            ClipboardManager cm = (ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0)
                        .coerceToText(this);
                if (t != null) {
                    clientId.setText(t.toString().trim());
                    saveCopilotClientIdIfAny();
                    fillSidebar();
                }
            } else toast("Nada copiado para colar.");
        });
        LinearLayout.LayoutParams pasteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        pasteLp.leftMargin = dp(8);
        idRow.addView(paste, pasteLp);
        card.addView(idRow);

        LinearLayout btns = row();
        btns.setPadding(0, dp(8), 0, 0);
        Button enter = accentBtn(copilotWaiting
                ? "Cancelar espera" : "Entrar com GitHub",
                v -> {
                    if (copilotWaiting) cancelCopilotLogin();
                    else startCopilotLogin();
                });
        enter.setTextSize(13);
        btns.addView(enter, new LinearLayout.LayoutParams(0, dp(44), 1));
        View gap1 = new View(this);
        gap1.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        btns.addView(gap1);
        btns.addView(smallBtn("Como criar", v -> copilotGuide()),
                new LinearLayout.LayoutParams(0, dp(44), 1));
        card.addView(btns);

        LinearLayout btns2 = row();
        btns2.setPadding(0, dp(8), 0, 0);
        btns2.addView(smallBtn("Desconectar",
                v -> disconnectCopilot()),
                new LinearLayout.LayoutParams(0, dp(44), 1));
        View gap2 = new View(this);
        gap2.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        btns2.addView(gap2);
        btns2.addView(smallBtn("Abrir página do código", v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse(CopilotTools.DEVICE_PAGE_URL)));
            } catch (Exception e) {
                toast("Não consegui abrir o navegador.");
            }
        }), new LinearLayout.LayoutParams(0, dp(44), 1));
        card.addView(btns2);
        return card;
    }

    private void copilotGuide() {
        showTextDialog("Criar seu OAuth App no GitHub",
                CopilotTools.guideText());
    }

    private void cancelCopilotLogin() {
        copilotCancelRequested = true;
        copilotWaiting = false;
        if (copilotCodeDialog != null) copilotCodeDialog.dismiss();
        copilotCodeDialog = null;
        toast("Login cancelado. Nada foi conectado.");
        fillSidebar();
    }

    private void disconnectCopilot() {
        if (!copilotConnected()) {
            toast("GitHub Copilot já está desconectado.");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Desconectar GitHub Copilot?")
                .setMessage("O token salvo neste aparelho é apagado. "
                        + "O Client ID fica, pra entrar de novo depois "
                        + "sem colar outra vez.")
                .setPositiveButton("Desconectar", (d, w) -> {
                    prefs.edit()
                            .remove("apiKeyEnc_copilot")
                            .remove("githubLogin")
                            .remove("modelsCache_copilot")
                            .remove("modelsUpdated_copilot")
                            .apply();
                    apiState = "";
                    toast("GitHub Copilot desconectado.");
                    refreshStatus();
                    fillSidebar();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /** Device flow oficial: codigo na tela, polling com o intervalo
     *  do GitHub (slow_down aumenta), expiracao e cancelar de verdade. */
    private void startCopilotLogin() {
        saveCopilotClientIdIfAny();
        String clientId = copilotClientId().trim();
        if (!CopilotTools.validClientId(clientId)) {
            toast("Falta o Client ID do seu OAuth App.");
            copilotGuide();
            return;
        }
        copilotWaiting = true;
        copilotCancelRequested = false;
        fillSidebar();
        toast("Pedindo código ao GitHub...");
        new Thread(() -> {
            try {
                CopilotTools.DeviceCode device =
                        CopilotAuth.startDeviceFlow(clientId);
                if (copilotCancelRequested) return;
                ui.post(() -> showCopilotCode(device));
                long deadline = System.currentTimeMillis()
                        + device.expiresInSec * 1000L;
                int interval = device.intervalSec;
                int networkFails = 0;
                while (!copilotCancelRequested
                        && System.currentTimeMillis() < deadline) {
                    if (!sleepCancellable(interval)) return;
                    CopilotTools.Poll poll;
                    try {
                        poll = CopilotAuth.pollOnce(clientId,
                                device.deviceCode, interval);
                        networkFails = 0;
                    } catch (Exception net) {
                        if (++networkFails >= 3) throw net;
                        continue;
                    }
                    interval = poll.intervalSec;
                    if (poll.kind == CopilotTools.PollKind.TOKEN) {
                        finishCopilotLogin(poll.token);
                        return;
                    }
                    if (poll.kind == CopilotTools.PollKind.PENDING
                            || poll.kind
                                    == CopilotTools.PollKind.SLOW_DOWN) {
                        continue;
                    }
                    throw new Exception(poll.message);
                }
                if (!copilotCancelRequested) {
                    copilotWaiting = false;
                    ui.post(() -> {
                        if (copilotCodeDialog != null) {
                            copilotCodeDialog.dismiss();
                            copilotCodeDialog = null;
                        }
                        showCopilotExpired();
                        fillSidebar();
                    });
                    return;
                }
            } catch (Exception e) {
                if (copilotCancelRequested) return;
                copilotWaiting = false;
                String msg = e.getMessage() == null
                        ? "Login do GitHub falhou." : e.getMessage();
                ui.post(() -> {
                    if (copilotCodeDialog != null) {
                        copilotCodeDialog.dismiss();
                        copilotCodeDialog = null;
                    }
                    if (msg.toLowerCase().contains("expirou")) {
                        showCopilotExpired();
                    } else {
                        toast(msg);
                        showTextDialog("GitHub Copilot", msg);
                    }
                    fillSidebar();
                });
            }
        }).start();
    }

    private boolean sleepCancellable(int seconds) {
        long until = System.currentTimeMillis() + seconds * 1000L;
        while (System.currentTimeMillis() < until) {
            if (copilotCancelRequested) return false;
            try {
                Thread.sleep(Math.min(250L,
                        until - System.currentTimeMillis()));
            } catch (InterruptedException e) {
                return false;
            }
        }
        return !copilotCancelRequested;
    }

    /** Passo numerado do modal de login (circulo + texto). */
    private View copilotStep(int number, String title) {
        LinearLayout rowItem = row();
        rowItem.setPadding(0, dp(14), 0, dp(6));
        TextView circle = tv(String.valueOf(number), 15, Color.WHITE,
                true);
        circle.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(ACCENT);
        circle.setBackground(bg);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                dp(32), dp(32));
        clp.rightMargin = dp(12);
        rowItem.addView(circle, clp);
        rowItem.addView(tv(title, 16, Color.WHITE, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return rowItem;
    }

    /**
     * Modal de login em 3 passos (1.4.1): abrir a pagina certa do
     * GitHub, copiar o codigo grande, autorizar. Fecha sozinho ao
     * conectar; codigo expirado ganha botao de gerar outro aqui.
     */
    private void showCopilotCode(CopilotTools.DeviceCode device) {
        LinearLayout root = col();
        root.setPadding(dp(20), dp(4), dp(20), dp(8));

        root.addView(copilotStep(1, "Abra a página do GitHub"));
        Button open = accentBtn("Abrir github.com/login/device", v -> {
            String uri = device.verificationUri != null
                    && device.verificationUri.startsWith(
                            "https://github.com/")
                    ? device.verificationUri
                    : CopilotTools.DEVICE_PAGE_URL;
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse(uri)));
            } catch (Exception e) {
                toast("Não consegui abrir o navegador.");
            }
        });
        open.setTextSize(16);
        root.addView(open, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        root.addView(copilotStep(2, "Digite este código lá"));
        LinearLayout codeRow = row();
        codeRow.setBackgroundColor(BG);
        codeRow.setPadding(dp(12), dp(8), dp(8), dp(8));
        TextView code = tv(device.userCode, 34, Color.WHITE, true);
        code.setTypeface(Typeface.MONOSPACE);
        code.setGravity(Gravity.CENTER);
        code.setTextIsSelectable(true);
        code.setLetterSpacing(0.08f);
        codeRow.addView(code, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button copy = btn("Copiar", v -> {
            ClipboardManager cm = (ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(
                        "código GitHub", device.userCode));
                toast("Código copiado.");
            }
        });
        copy.setTextSize(15);
        codeRow.addView(copy, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)));
        root.addView(codeRow);

        root.addView(copilotStep(3, "Clique em Authorize e pronto"));
        TextView done = tv("Os modelos do Copilot Free aparecem "
                + "no chat. Não precisa voltar e apertar nada aqui.",
                14, MUTED, false);
        done.setPadding(dp(44), 0, 0, dp(4));
        root.addView(done);

        LinearLayout waitingRow = row();
        waitingRow.setPadding(dp(44), dp(10), 0, 0);
        android.widget.ProgressBar spinner =
                new android.widget.ProgressBar(this);
        spinner.setLayoutParams(new LinearLayout.LayoutParams(
                dp(28), dp(28)));
        waitingRow.addView(spinner);
        TextView waiting = tv("Aguardando autorização... o código "
                + "vale por "
                + Math.max(1, device.expiresInSec / 60) + " minutos.",
                13, MUTED, false);
        waiting.setPadding(dp(10), 0, 0, 0);
        waitingRow.addView(waiting, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(waitingRow);

        copilotCodeDialog = new AlertDialog.Builder(this)
                .setTitle("Entrar com GitHub (Copilot Free)")
                .setView(root)
                .setNegativeButton("Cancelar",
                        (d, w) -> cancelCopilotLogin())
                .setOnDismissListener(d -> {
                    if (copilotWaiting && !copilotCancelRequested) {
                        copilotCancelRequested = true;
                        copilotWaiting = false;
                        ui.post(this::fillSidebar);
                    }
                })
                .create();
        copilotCodeDialog.show();
    }

    /** Codigo expirado: mesmo modal, com gerar novo codigo. */
    private void showCopilotExpired() {
        LinearLayout root = col();
        root.setPadding(dp(20), dp(8), dp(20), dp(8));
        root.addView(tv("O código expirou", 18, Color.WHITE, true));
        TextView body = tv("Demorou demais e o GitHub cancelou "
                + "aquele código. Gera um novo e tenta de novo: "
                + "são os mesmos 3 passos.", 14, TEXT, false);
        body.setPadding(0, dp(8), 0, dp(12));
        root.addView(body);
        Button again = accentBtn("Gerar novo código", v -> {
            if (copilotCodeDialog != null) {
                copilotCodeDialog.dismiss();
                copilotCodeDialog = null;
            }
            startCopilotLogin();
        });
        again.setTextSize(16);
        root.addView(again, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        copilotCodeDialog = new AlertDialog.Builder(this)
                .setTitle("Entrar com GitHub (Copilot Free)")
                .setView(root)
                .setNegativeButton("Cancelar", (d, w) -> {
                    copilotWaiting = false;
                    fillSidebar();
                })
                .create();
        copilotCodeDialog.show();
    }

    private void finishCopilotLogin(String token) {
        String enc = Crypto.encrypt(token);
        if (enc == null) {
            copilotWaiting = false;
            ui.post(() -> {
                if (copilotCodeDialog != null) {
                    copilotCodeDialog.dismiss();
                    copilotCodeDialog = null;
                }
                toast("Falha ao guardar o login cifrado neste aparelho.");
                fillSidebar();
            });
            return;
        }
        String login = CopilotAuth.fetchLogin(token);
        prefs.edit()
                .putString("apiKeyEnc_copilot", enc)
                .putString("githubLogin", login)
                .putString("provider", AiEngine.PROVIDER_COPILOT)
                .apply();
        copilotWaiting = false;
        apiState = "";
        ui.post(() -> {
            if (copilotCodeDialog != null) {
                copilotCodeDialog.dismiss();
                copilotCodeDialog = null;
            }
            toast(login.isEmpty()
                    ? "GitHub Copilot conectado. Buscando modelos..."
                    : "GitHub Copilot conectado como " + login
                            + ". Buscando modelos...");
            refreshStatus();
            fillSidebar();
            refreshModels(AiEngine.PROVIDER_COPILOT, token, msg -> {
                toast(msg);
                fillSidebar();
            });
        });
    }

    // ------------------------------------------------- backup (1.4.0)
    /** Cartao Backup: exportar/restaurar tudo sem segredos. */
    private LinearLayout backupSettingsCard() {
        LinearLayout card = settingsCard(R.drawable.ic_save, "Backup");
        TextView hint = tv("Um ZIP com projetos do workspace, conversas, "
                + "skills suas e configurações. Nunca vão chave de API, "
                + "token do Copilot, PIN, keystore nem a pasta interna "
                + "do app. Restaurar não apaga nada: conversa mescla, "
                + "arquivo diferente vai para a pasta restaurado-data.",
                12, MUTED, false);
        hint.setPadding(0, dp(2), 0, dp(4));
        card.addView(hint);
        card.addView(settingsRow(R.drawable.ic_save, "Exportar backup",
                "Gerar ZIP com data e compartilhar ou salvar",
                v -> exportBackupFlow()));
        card.addView(settingsRow(R.drawable.ic_history,
                "Restaurar backup",
                "Escolher um ZIP de backup e conferir antes",
                v -> pickRestoreBackup()));
        return card;
    }

    private String appVersionName() {
        try {
            return getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    /** Conversas vivas (uniao local + compartilhado) para contagem. */
    private int countAliveConversations(
            List<SessionSync.Session> sessions) {
        Set<String> ids = new HashSet<>();
        if (sessions != null) {
            for (SessionSync.Session s : sessions) {
                if (s != null && !s.id.isEmpty()
                        && !SessionSync.isDeleted(s)) ids.add(s.id);
            }
        }
        return ids.size();
    }

    private List<SessionSync.Session> localSessionsAsSync(
            org.json.JSONArray local) {
        List<SessionSync.Session> out = new ArrayList<>();
        if (local == null) return out;
        for (int i = 0; i < local.length(); i++) {
            org.json.JSONObject o = local.optJSONObject(i);
            if (o != null && !o.optString("id").isEmpty()) {
                out.add(appSessionToSync(o));
            }
        }
        return out;
    }

    private void exportBackupFlow() {
        if (backupBusy) {
            toast("Já tem um backup em andamento.");
            return;
        }
        if (workspace == null) {
            toast("Workspace ainda não está pronto.");
            return;
        }
        // Backup inclui o que esta na tela: salva edicoes abertas.
        syncDocFromEditor();
        for (Doc d : docs) if (d.dirty && d.file != null) saveDoc(d, false);
        backupBusy = true;
        toast("Conferindo o que entra no backup...");
        new Thread(() -> {
            try {
                flushSessionSave();
                BackupTools.WorkspaceScan scan =
                        BackupTools.scanWorkspace(workspace,
                                importedSkillsDir());
                List<SessionSync.Session> all =
                        localSessionsAsSync(loadSessionsJson());
                all.addAll(readSharedSessions());
                int conversations = countAliveConversations(all);
                int settings = BackupTools.filterSettings(
                        prefs.getAll()).size();
                long estimate = scan.totalBytes()
                        + fileLength(sessionsFile())
                        + fileLength(sharedSessionsFile());
                ui.post(() -> showExportSummary(scan, conversations,
                        settings, estimate));
            } catch (Throwable t) {
                backupBusy = false;
                ui.post(() -> toast("Não consegui conferir o backup: "
                        + t.getMessage()));
            }
        }).start();
    }

    private long fileLength(File f) {
        return f != null && f.isFile() ? f.length() : 0;
    }

    private void showExportSummary(BackupTools.WorkspaceScan scan,
                                   int conversations, int settings,
                                   long estimate) {
        StringBuilder msg = new StringBuilder();
        msg.append("Vai entrar no backup:\n\n");
        msg.append("• ").append(scan.projects).append(" projeto(s), ")
                .append(scan.files).append(" arquivo(s) do workspace\n");
        msg.append("• ").append(conversations).append(" conversa(s)\n");
        msg.append("• ").append(scan.skillsImported
                + scan.skillsWorkspace).append(" skill(s) suas\n");
        msg.append("• ").append(settings)
                .append(" configuração(ões) sem segredo\n");
        msg.append("• Tamanho estimado: ")
                .append(BackupTools.formatBytes(estimate))
                .append(" (o ZIP fica menor)\n");
        int skipped = scan.skippedSecret + scan.skippedNoise
                + scan.skippedInternal + scan.skippedOther;
        if (skipped > 0) {
            msg.append("\nFica fora: ");
            List<String> parts = new ArrayList<>();
            if (scan.skippedSecret > 0) {
                parts.add(scan.skippedSecret
                        + " arquivo(s) de chave/segredo");
            }
            if (scan.skippedNoise > 0) {
                parts.add(scan.skippedNoise
                        + " pasta(s) regenerável(is) tipo node_modules/build");
            }
            if (scan.skippedInternal > 0) {
                parts.add("pasta interna do app");
            }
            if (scan.skippedOther > 0) {
                parts.add(scan.skippedOther
                        + " item(ns) tipo atalho/backup antigo");
            }
            msg.append(String.join(", ", parts)).append(".\n");
        }
        msg.append("\nChave de API, token do Copilot e PIN nunca vão "
                + "no backup. Num aparelho novo, você cola a chave de "
                + "novo nas Configurações.");
        new AlertDialog.Builder(this)
                .setTitle("Exportar backup")
                .setMessage(msg.toString())
                .setPositiveButton("Gerar backup",
                        (d, w) -> generateBackup())
                .setNegativeButton("Cancelar",
                        (d, w) -> backupBusy = false)
                .setOnCancelListener(d -> backupBusy = false)
                .show();
    }

    private void generateBackup() {
        AlertDialog progress = new AlertDialog.Builder(this)
                .setTitle("Gerando backup")
                .setMessage("Compactando projetos, conversas e skills...")
                .setCancelable(false)
                .show();
        new Thread(() -> {
            try {
                flushSessionSave();
                long now = System.currentTimeMillis();
                File dir = new File(getCacheDir(), "backup");
                dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) {
                    for (File f : old) {
                        if (BackupTools.isBackupZipName(f.getName())) {
                            f.delete();
                        }
                    }
                }
                File zip = new File(dir, BackupTools.backupFileName(now));
                BackupTools.ExportInput in = new BackupTools.ExportInput();
                in.workspace = workspace;
                in.importedSkillsDir = importedSkillsDir();
                in.sessionsLocal = readBytesOrNull(sessionsFile());
                if (in.sessionsLocal == null) {
                    String legacy = prefs.getString("chatSessions", "[]");
                    if (legacy != null && legacy.length() > 2) {
                        in.sessionsLocal = legacy
                                .getBytes(StandardCharsets.UTF_8);
                    }
                }
                in.sessionsShared = readBytesOrNull(sharedSessionsFile());
                in.settings = prefs.getAll();
                in.appVersion = appVersionName();
                in.createdAt = now;
                List<SessionSync.Session> all =
                        localSessionsAsSync(loadSessionsJson());
                all.addAll(readSharedSessions());
                in.conversations = countAliveConversations(all);
                BackupTools.ExportResult result;
                try (OutputStream out = new FileOutputStream(zip)) {
                    result = BackupTools.exportZip(out, in,
                            new BackupTools.Limits());
                }
                log("Backup exportado: " + zip.getName() + " ("
                        + BackupTools.formatBytes(zip.length()) + ", "
                        + result.files + " arquivos, "
                        + result.conversations + " conversas, "
                        + result.skills + " skills).");
                ui.post(() -> {
                    progress.dismiss();
                    backupBusy = false;
                    showBackupReady(zip, result);
                });
            } catch (Throwable t) {
                ui.post(() -> {
                    progress.dismiss();
                    backupBusy = false;
                    new AlertDialog.Builder(this)
                            .setTitle("Backup não gerado")
                            .setMessage(String.valueOf(t.getMessage()))
                            .setPositiveButton("Fechar", null)
                            .show();
                });
            }
        }).start();
    }

    private byte[] readBytesOrNull(File f) {
        try {
            if (f == null || !f.isFile() || f.length() == 0) return null;
            try (InputStream in = new FileInputStream(f)) {
                return readAll(in);
            }
        } catch (Exception e) {
            return null;
        }
    }

    private void showBackupReady(File zip,
                                 BackupTools.ExportResult result) {
        String msg = zip.getName() + "\n\n"
                + "• Tamanho do ZIP: "
                + BackupTools.formatBytes(zip.length()) + "\n"
                + "• " + result.projects + " projeto(s), "
                + result.files + " arquivo(s)\n"
                + "• " + result.conversations + " conversa(s), "
                + result.skills + " skill(s), "
                + result.settings + " configuração(ões)\n\n"
                + "Guarde esse ZIP fora do celular (Drive, outro "
                + "aparelho). Para voltar, use Configurações > Backup "
                + "> Restaurar backup.";
        new AlertDialog.Builder(this)
                .setTitle("Backup pronto")
                .setMessage(msg)
                .setPositiveButton("Compartilhar",
                        (d, w) -> shareBackup(zip))
                .setNeutralButton("Salvar em Downloads",
                        (d, w) -> saveFileToDownloads(zip,
                                "application/zip",
                                "Backup salvo em Downloads/CodeMobileMK/",
                                "o backup ficou guardado no app, "
                                        + "tente Compartilhar"))
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void shareBackup(File zip) {
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_STREAM, FileShareProvider.uriFor(zip));
            i.putExtra(Intent.EXTRA_SUBJECT, "Backup do Code Mobile MK");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Compartilhar backup"));
        } catch (Exception e) {
            toast("Não consegui compartilhar: " + e.getMessage());
        }
    }

    private void pickRestoreBackup() {
        if (backupBusy) {
            toast("Já tem um backup em andamento.");
            return;
        }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/zip", "application/octet-stream", "*/*"});
        try {
            startActivityForResult(i, REQ_RESTORE_BACKUP);
        } catch (Exception e) {
            toast("Nenhum seletor de arquivos disponível.");
        }
    }

    /** Copia o ZIP escolhido, analisa e mostra o resumo (nada grava). */
    private void restoreBackupFromUri(Uri uri) {
        if (backupBusy) return;
        backupBusy = true;
        AlertDialog progress = new AlertDialog.Builder(this)
                .setTitle("Analisando backup")
                .setMessage("Conferindo manifesto, arquivos e "
                        + "conflitos. Nada é restaurado ainda...")
                .setCancelable(false)
                .show();
        new Thread(() -> {
            File tmp = new File(getCacheDir(), "backup-restaurar.zip");
            try {
                long cap = new BackupTools.Limits().maxTotalBytes
                        + 16L * 1024 * 1024;
                long copied = 0;
                try (InputStream in = getContentResolver()
                        .openInputStream(uri);
                     OutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) throw new Exception(
                            "não consegui abrir o arquivo escolhido");
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        copied += n;
                        if (copied > cap) {
                            throw new Exception("arquivo grande demais "
                                    + "para ser um backup deste app ("
                                    + BackupTools.formatBytes(copied)
                                    + ")");
                        }
                        out.write(buf, 0, n);
                    }
                }
                BackupTools.Plan plan = BackupTools.scanBackup(tmp,
                        workspace, importedSkillsDir(),
                        new BackupTools.Limits(),
                        System.currentTimeMillis());
                ui.post(() -> {
                    progress.dismiss();
                    if (!plan.ok()) {
                        backupBusy = false;
                        tmp.delete();
                        new AlertDialog.Builder(this)
                                .setTitle("Backup recusado")
                                .setMessage(plan.error)
                                .setPositiveButton("Fechar", null)
                                .show();
                        return;
                    }
                    showRestoreSummary(tmp, plan);
                });
            } catch (Throwable t) {
                ui.post(() -> {
                    progress.dismiss();
                    backupBusy = false;
                    tmp.delete();
                    new AlertDialog.Builder(this)
                            .setTitle("Backup recusado")
                            .setMessage("Não consegui ler esse arquivo: "
                                    + t.getMessage()
                                    + ". Nada foi restaurado.")
                            .setPositiveButton("Fechar", null)
                            .show();
                });
            }
        }).start();
    }

    /** Conversas do backup: {vivas, ilegivel?1:0}. */
    private int[] backupConversationInfo(BackupTools.Plan plan) {
        List<SessionSync.Session> all = new ArrayList<>();
        int unreadable = 0;
        if (plan.sessionsLocal != null) {
            try {
                all.addAll(localSessionsAsSync(new org.json.JSONArray(
                        new String(plan.sessionsLocal,
                                StandardCharsets.UTF_8))));
            } catch (Exception e) {
                unreadable = 1;
            }
        }
        if (plan.sessionsShared != null) {
            List<SessionSync.Session> shared = parseShared(new String(
                    plan.sessionsShared, StandardCharsets.UTF_8));
            if (shared == null) unreadable = 1;
            else all.addAll(shared);
        }
        return new int[]{countAliveConversations(all), unreadable};
    }

    private void showRestoreSummary(File zip, BackupTools.Plan plan) {
        int[] conv = backupConversationInfo(plan);
        String when = new java.text.SimpleDateFormat(
                "dd/MM/yyyy 'às' HH:mm", java.util.Locale.getDefault())
                .format(new java.util.Date(plan.manifest.createdAt));
        StringBuilder msg = new StringBuilder();
        msg.append("Backup de ").append(when);
        if (!plan.manifest.appVersion.isEmpty()) {
            msg.append(" (app ").append(plan.manifest.appVersion)
                    .append(")");
        }
        msg.append(".\n\n");
        msg.append("• Projetos: ").append(plan.workspaceFiles)
                .append(" arquivo(s) — ").append(plan.newFiles)
                .append(" novo(s), ").append(plan.identicalFiles)
                .append(" já igual(is)");
        if (plan.conflictFiles > 0) {
            msg.append(", ").append(plan.conflictFiles)
                    .append(" diferente(s) vão para a pasta ")
                    .append(plan.restoreFolder)
                    .append(" (nada é sobrescrito)");
        }
        msg.append("\n• Conversas: ").append(conv[0])
                .append(" (mescla com as atuais, sem apagar nenhuma)");
        if (conv[1] > 0) {
            msg.append(" — atenção: parte das conversas do backup "
                    + "está ilegível e será pulada");
        }
        msg.append("\n• Skills suas: ").append(plan.skills);
        if (plan.skillsConflict > 0) {
            msg.append(" (").append(plan.skillsConflict)
                    .append(" diferente(s) entram renomeadas)");
        }
        msg.append("\n• Configurações: ").append(plan.settings.size())
                .append(" item(ns) sem segredo");
        if (plan.settingsUnreadable) {
            msg.append(" (arquivo de configurações ilegível, pulado)");
        }
        msg.append("\n• Tamanho ao extrair: ")
                .append(BackupTools.formatBytes(plan.totalBytes));
        if (plan.rejected > 0) {
            msg.append("\n• Recusados por segurança: ")
                    .append(plan.rejected)
                    .append(" item(ns) (segredo, pasta interna ou "
                            + "caminho estranho)");
        }
        long free = workspace != null ? workspace.getUsableSpace() : 0;
        boolean noSpace = free > 0 && plan.totalBytes > free;
        if (noSpace) {
            msg.append("\n\nSem espaço livre suficiente no aparelho (")
                    .append(BackupTools.formatBytes(free))
                    .append(" livres). Libere espaço e tente de novo.");
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("Restaurar backup?")
                .setMessage(msg.toString())
                .setNegativeButton("Cancelar", (d, w) -> {
                    backupBusy = false;
                    zip.delete();
                })
                .setOnCancelListener(d -> {
                    backupBusy = false;
                    zip.delete();
                });
        if (!noSpace) {
            builder.setPositiveButton("Restaurar agora",
                    (d, w) -> executeRestoreFlow(zip, plan));
        }
        builder.show();
    }

    private void executeRestoreFlow(File zip, BackupTools.Plan plan) {
        AlertDialog progress = new AlertDialog.Builder(this)
                .setTitle("Restaurando backup")
                .setMessage("Gravando arquivos, mesclando conversas "
                        + "e aplicando configurações...")
                .setCancelable(false)
                .show();
        new Thread(() -> {
            try {
                BackupTools.RestoreResult result =
                        BackupTools.executeRestore(zip, plan, workspace,
                                importedSkillsDir(),
                                new BackupTools.Limits());
                int[] convResult = mergeBackupConversations(plan);
                int settingsApplied = applyBackupSettings(plan.settings);
                log("Backup restaurado: " + result.restored
                        + " arquivos novos, " + result.conflictsToFolder
                        + " em " + result.restoreFolder + ", "
                        + result.skillsRestored + " skills, "
                        + convResult[0] + " conversas novas.");
                ui.post(() -> {
                    progress.dismiss();
                    backupBusy = false;
                    zip.delete();
                    loadSkills();
                    buildUi();
                    refreshStatus();
                    StringBuilder msg = new StringBuilder();
                    msg.append("• Arquivos novos: ").append(result.restored)
                            .append("\n• Já iguais, pulados: ")
                            .append(result.identicalSkipped);
                    if (result.conflictsToFolder > 0) {
                        msg.append("\n• Diferentes guardados em ")
                                .append(result.restoreFolder).append(": ")
                                .append(result.conflictsToFolder)
                                .append(" (compare e mova se quiser)");
                    }
                    msg.append("\n• Skills restauradas: ")
                            .append(result.skillsRestored);
                    if (result.skillsRenamed > 0) {
                        msg.append(" (").append(result.skillsRenamed)
                                .append(" renomeada(s))");
                    }
                    msg.append("\n• Conversas novas mescladas: ")
                            .append(convResult[0]);
                    if (convResult[1] > 0) {
                        msg.append(" (parte ilegível foi pulada)");
                    }
                    msg.append("\n• Configurações aplicadas: ")
                            .append(settingsApplied);
                    if (result.rejected > 0) {
                        msg.append("\n• Recusados por segurança: ")
                                .append(result.rejected);
                    }
                    msg.append("\n\nNada que já existia foi apagado ou "
                            + "sobrescrito.");
                    new AlertDialog.Builder(this)
                            .setTitle("Backup restaurado")
                            .setMessage(msg.toString())
                            .setPositiveButton("Fechar", null)
                            .show();
                });
            } catch (Throwable t) {
                ui.post(() -> {
                    progress.dismiss();
                    backupBusy = false;
                    zip.delete();
                    new AlertDialog.Builder(this)
                            .setTitle("Restauração interrompida")
                            .setMessage(String.valueOf(t.getMessage())
                                    + "\n\nO que já tinha sido gravado "
                                    + "ficou no workspace; nada existente "
                                    + "foi sobrescrito.")
                            .setPositiveButton("Fechar", null)
                            .show();
                });
            }
        }).start();
    }

    /**
     * Mescla as conversas do backup com as atuais (SessionSync, com
     * tombstone sem apagar conversa viva). Devolve {novas, ilegivel}.
     */
    private int[] mergeBackupConversations(BackupTools.Plan plan) {
        int unreadable = 0;
        List<SessionSync.Session> backup = new ArrayList<>();
        if (plan.sessionsLocal != null) {
            try {
                backup.addAll(localSessionsAsSync(new org.json.JSONArray(
                        new String(plan.sessionsLocal,
                                StandardCharsets.UTF_8))));
            } catch (Exception e) {
                unreadable = 1;
            }
        }
        if (plan.sessionsShared != null) {
            List<SessionSync.Session> shared = parseShared(new String(
                    plan.sessionsShared, StandardCharsets.UTF_8));
            if (shared == null) unreadable = 1;
            else backup.addAll(shared);
        }
        if (backup.isEmpty()) return new int[]{0, unreadable};
        synchronized (sessionLock) {
            List<SessionSync.Session> current =
                    mergeWithShared(loadSessionsJson());
            Set<String> aliveBefore = new HashSet<>();
            SessionSync.Session currentBefore = null;
            for (SessionSync.Session s : current) {
                if (!SessionSync.isDeleted(s)) aliveBefore.add(s.id);
                if (s.id.equals(currentSessionId)) currentBefore = s;
            }
            String sigBefore = sessionSignature(currentBefore);
            List<SessionSync.Session> merged = SessionSync.mergeLists(
                    current, BackupTools.prepareBackupSessions(backup,
                            aliveBefore));
            writeSharedSessions(merged);
            org.json.JSONArray localOut = new org.json.JSONArray();
            int kept = 0;
            int fresh = 0;
            SessionSync.Session currentAfter = null;
            for (SessionSync.Session s : merged) {
                if (s.id.equals(currentSessionId)) currentAfter = s;
                if (SessionSync.isDeleted(s)) continue;
                if (!aliveBefore.contains(s.id)) fresh++;
                if (kept < 30) {
                    localOut.put(syncToAppSession(s));
                    kept++;
                }
            }
            writeSessionsAtomic(localOut.toString());
            prefs.edit().putString("chatSessions", localOut.toString())
                    .commit();
            // Conversa aberta ganhou mensagem do backup: recarrega.
            if (currentAfter != null && !aiBusy
                    && !sessionSignature(currentAfter).equals(sigBefore)) {
                final SessionSync.Session cur = currentAfter;
                ui.post(() -> {
                    if (aiBusy) return;
                    String draft = aiInput != null
                            ? aiInput.getText().toString() : aiDraft;
                    loadSessionData(syncToAppSession(cur));
                    aiDraft = draft;
                });
            }
            return new int[]{fresh, unreadable};
        }
    }

    /** Aplica só configurações permitidas (já filtradas no plano). */
    private int applyBackupSettings(Map<String, Object> settings) {
        if (settings == null || settings.isEmpty()) return 0;
        SharedPreferences.Editor e = prefs.edit();
        int applied = 0;
        for (Map.Entry<String, Object> entry : settings.entrySet()) {
            String key = entry.getKey();
            Object v = entry.getValue();
            if (!BackupTools.isAllowedPrefKey(key)
                    || BackupTools.isSecretPrefKey(key)) continue;
            if (v instanceof String) {
                e.putString(key, (String) v);
                applied++;
            } else if (v instanceof Boolean) {
                e.putBoolean(key, (Boolean) v);
                applied++;
            } else if (v instanceof Number) {
                e.putFloat(key, ((Number) v).floatValue());
                applied++;
            } else if (v instanceof List
                    && "activeSkills".equals(key)) {
                // União: restaurar nunca desativa skill ativa agora.
                Set<String> union = activeSkillIds();
                for (Object o : (List<?>) v) {
                    if (o instanceof String) union.add((String) o);
                }
                e.putStringSet("activeSkills", union);
                e.putBoolean("skillsInit", true);
                applied++;
            }
        }
        e.apply();
        return applied;
    }

    /** Cartao Shizuku (1.3.7): estado, acoes e tutorial curto. */
    private LinearLayout shizukuSettingsCard() {
        LinearLayout card = settingsCard(R.drawable.ic_shield, "Shizuku");
        ShizukuTools.State st = ShizukuBridge.state(this);
        LinearLayout stateRow = row();
        stateRow.setMinimumHeight(dp(48));
        stateRow.addView(tv("Estado", 14, TEXT, false),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        stateRow.addView(badge(ShizukuTools.stateLabel(st),
                st == ShizukuTools.State.CONNECTED ? GREEN : RED));
        card.addView(stateRow);
        TextView hint = tv(ShizukuTools.stateHint(st), 12, MUTED, false);
        hint.setPadding(0, dp(2), 0, dp(8));
        card.addView(hint);
        LinearLayout btns = row();
        Button open = smallBtn("Abrir Shizuku", v -> openShizukuApp());
        btns.addView(open, new LinearLayout.LayoutParams(0, dp(44), 1));
        View gap1 = new View(this);
        gap1.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        btns.addView(gap1);
        Button perm = smallBtn("Pedir permissão", v -> {
            if (!ShizukuBridge.binderAlive()) {
                toast("Shizuku parado: abra ele e toque em Iniciar.");
                return;
            }
            ShizukuBridge.requestPermission();
        });
        btns.addView(perm, new LinearLayout.LayoutParams(0, dp(44), 1));
        card.addView(btns);
        LinearLayout btns2 = row();
        btns2.setPadding(0, dp(8), 0, 0);
        Button test = smallBtn("Testar conexão",
                v -> shizukuTestConnection());
        btns2.addView(test, new LinearLayout.LayoutParams(0, dp(44), 1));
        View gap2 = new View(this);
        gap2.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        btns2.addView(gap2);
        Button tuto = smallBtn("Como parear",
                v -> shizukuTutorial());
        btns2.addView(tuto, new LinearLayout.LayoutParams(0, dp(44), 1));
        card.addView(btns2);
        return card;
    }

    private void openShizukuApp() {
        Intent i = getPackageManager()
                .getLaunchIntentForPackage(ShizukuBridge.MANAGER_PKG);
        if (i == null) {
            toast("Shizuku não instalado. Instale pela Play Store.");
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("market://details?id="
                                + ShizukuBridge.MANAGER_PKG)));
            } catch (Exception ignored) { }
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    private void shizukuTestConnection() {
        toast("Testando Shizuku...");
        new Thread(() -> {
            ShizukuBridge.Result r = ShizukuBridge.exec(
                    "id; echo shizuku-ok", 15, () -> false);
            String msg = r.exitCode == 0
                    ? "Shizuku conectado como " + ShizukuBridge.uidLabel()
                            + ".\n\n" + r.output.trim()
                    : "Não conectou.\n\n" + r.output.trim();
            ui.post(() -> showTextDialog("Teste do Shizuku", msg));
        }).start();
    }

    private void shizukuTutorial() {
        showTextDialog("Parear o Shizuku no POCO (HyperOS)",
                "1. Instale o Shizuku pela Play Store e abra ele.\n\n"
                + "2. No Shizuku, toque em \"Iniciar via depuração "
                + "sem fio\". Ele pede pareamento.\n\n"
                + "3. Ajustes do POCO > Sobre o telefone > toque 7x em "
                + "\"Versão do MIUI/HyperOS\" pra liberar o modo "
                + "desenvolvedor (se ainda não liberou).\n\n"
                + "4. Ajustes > Ajustes adicionais > Opções do "
                + "desenvolvedor > ligue \"Depuração USB\" e "
                + "\"Depuração sem fio\".\n\n"
                + "5. Dentro de Depuração sem fio, toque em \"Parear "
                + "dispositivo com código\". Aparece um código de "
                + "6 dígitos: digite ele na notificação do Shizuku. "
                + "O código é seu, não mande pra ninguém nem aqui "
                + "no chat.\n\n"
                + "6. Volte ao Shizuku e toque em Iniciar. Depois "
                + "volte aqui: Configurações > Shizuku > Pedir "
                + "permissão e aceite.\n\n"
                + "Reiniciou o celular? Abra o Shizuku e toque em "
                + "Iniciar de novo (o pareamento fica salvo).");
    }

    /** Cartao agrupado das Configuracoes: icone + titulo + linhas. */
    private LinearLayout settingsCard(int iconRes, String title) {
        LinearLayout card = col();
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(Color.parseColor("#2D2D30"));
        bg.setStroke(dp(1), BORDER);
        card.setBackground(bg);
        card.setPadding(dp(12), dp(10), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        LinearLayout head = row();
        head.setPadding(0, 0, 0, dp(6));
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(iconRes);
        LinearLayout.LayoutParams iconLp =
                new LinearLayout.LayoutParams(dp(22), dp(22));
        iconLp.rightMargin = dp(8);
        head.addView(icon, iconLp);
        head.addView(tv(title, 15, Color.WHITE, true));
        card.addView(head);
        return card;
    }

    private View settingsRow(int iconRes, String title, String subtitle,
                             View.OnClickListener click) {
        LinearLayout rowItem = row();
        rowItem.setMinimumHeight(dp(52));
        rowItem.setClickable(true);
        rowItem.setFocusable(true);
        rowItem.setContentDescription(title
                + (subtitle != null ? ": " + subtitle : ""));
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, ripple, true)) {
            rowItem.setBackgroundResource(ripple.resourceId);
        }
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(iconRes);
        LinearLayout.LayoutParams iconLp =
                new LinearLayout.LayoutParams(dp(24), dp(24));
        iconLp.rightMargin = dp(12);
        rowItem.addView(icon, iconLp);
        LinearLayout texts = col();
        texts.addView(tv(title, 14, TEXT, false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = tv(subtitle, 12, MUTED, false);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(sub);
        }
        rowItem.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView chevron = tv("›", 20, MUTED, false);
        chevron.setPadding(dp(8), 0, dp(2), 0);
        rowItem.addView(chevron);
        rowItem.setOnClickListener(click);
        rowItem.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        return rowItem;
    }

    private TextView badge(String text, int color) {
        TextView b = tv(text, 11, color, true);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(Color.parseColor("#1E1E1E"));
        bg.setStroke(dp(1), color);
        b.setBackground(bg);
        b.setPadding(dp(8), dp(2), dp(8), dp(2));
        b.setSingleLine(true);
        return b;
    }

    private Button smallBtn(String text, View.OnClickListener click) {
        Button b = btn(text, click);
        b.setTextSize(12);
        b.setPadding(dp(10), 0, dp(10), 0);
        return b;
    }

    /** Switch sempre na cor de destaque do app. */
    private Switch styledSwitch() {
        Switch sw = new Switch(this);
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new android.content.res.ColorStateList(states,
                new int[]{Color.WHITE, Color.parseColor("#CCCCCC")}));
        sw.setTrackTintList(new android.content.res.ColorStateList(states,
                new int[]{ACCENT, Color.parseColor("#5A5A5A")}));
        return sw;
    }

    private TextView sectionLabel(String text) {
        TextView t = tv(text, 13, Color.WHITE, true);
        t.setPadding(0, dp(20), 0, dp(8));
        return t;
    }

    private TextView fieldLabel(String text) {
        TextView t = tv(text, 12, MUTED, false);
        t.setPadding(0, dp(12), 0, dp(4));
        return t;
    }

    private EditText settingsInput(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setText(value);
        e.setTextColor(TEXT);
        e.setSingleLine(true);
        e.setBackgroundColor(BG);
        e.setPadding(dp(12), dp(8), dp(12), dp(8));
        e.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        return e;
    }

    private View toggleRow(String label, String prefKey, boolean def, Runnable after) {
        LinearLayout r = row();
        r.setMinimumHeight(dp(48));
        r.addView(tv(label, 14, TEXT, false), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch sw = styledSwitch();
        sw.setChecked(prefs.getBoolean(prefKey, def));
        sw.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean(prefKey, checked).apply();
            if (after != null) after.run();
        });
        r.addView(sw);
        return r;
    }

    private View fullBtn(String text, View.OnClickListener click) {
        Button b = btn(text, click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private void setFontSize(float size) {
        float clamped = Math.max(10f, Math.min(24f, size));
        prefs.edit().putFloat("fontSize", clamped).apply();
        if (editor != null) editor.setTextSize(clamped);
        if (lineNumbers != null) lineNumbers.setTextSize(clamped);
        fillSidebar();
    }

    private String providerSlug(String provider) {
        if (AiEngine.PROVIDER_OPENROUTER.equals(provider)) return "openrouter";
        if (AiEngine.PROVIDER_COPILOT.equals(provider)) return "copilot";
        if (AiEngine.PROVIDER_MKIA.equals(provider)) return "mkia";
        if (AiEngine.PROVIDER_OPENAI.equals(provider)) return "custom";
        return "gemini";
    }

    private String currentProvider() {
        return prefs.getString("provider", AiEngine.PROVIDER_GEMINI);
    }

    private String currentModel() {
        String slug = providerSlug(currentProvider());
        String m = prefs.getString("model_" + slug, null);
        if (m != null && !m.isEmpty()) return m;
        if ("gemini".equals(slug)) {
            String legacy = prefs.getString("model", null);
            return legacy != null && !legacy.isEmpty()
                    ? legacy : Models.DEFAULT_GEMINI;
        }
        if ("openrouter".equals(slug)) return Models.DEFAULT_OPENROUTER;
        if ("copilot".equals(slug)) return Models.DEFAULT_COPILOT;
        if ("mkia".equals(slug)) return MkIaTools.modelId(mkIaSize());
        return prefs.getString("model", "");
    }

    private String currentBaseUrl() {
        return AiEngine.PROVIDER_OPENAI.equals(currentProvider())
                ? prefs.getString("baseUrl", "https://api.openai.com/v1") : "";
    }

    private String apiKey() {
        // MK IA ligada nao tem chave: servidor local sem senha.
        if (AiEngine.PROVIDER_MKIA.equals(currentProvider())) {
            return mkIaOn() ? "mk-ia-local" : null;
        }
        String slug = providerSlug(currentProvider());
        String enc = prefs.getString("apiKeyEnc_" + slug, null);
        // Chave legada (sem provedor) era do Gemini: nunca reusar
        // como token do Copilot nem chave de outro provedor.
        if (enc == null && "gemini".equals(slug)) {
            enc = prefs.getString("apiKeyEnc", null);
        }
        return enc == null ? null : Crypto.decrypt(enc);
    }

    private boolean hasSavedKey(String provider) {
        String slug = providerSlug(provider);
        return prefs.getString("apiKeyEnc_" + slug, null) != null
                || ("gemini".equals(slug)
                        && prefs.getString("apiKeyEnc", null) != null);
    }

    private List<Models.Info> modelList(String provider) {
        String slug = providerSlug(provider);
        List<Models.Info> cached = Models.fromCache(
                prefs.getString("modelsCache_" + slug, null));
        if (!cached.isEmpty()) return cached;
        if (AiEngine.PROVIDER_OPENROUTER.equals(provider)) {
            return Models.fallbackOpenRouter();
        }
        if (AiEngine.PROVIDER_COPILOT.equals(provider)) {
            return Models.fallbackCopilot();
        }
        if (AiEngine.PROVIDER_MKIA.equals(provider)) {
            return Models.fallbackMkIa(mkIaSize());
        }
        return Models.fallbackGemini();
    }

    private Models.Info selectedModelInfo() {
        return Models.find(modelList(currentProvider()), currentModel());
    }

    private String selectedModelName() {
        Models.Info info = selectedModelInfo();
        return info != null ? info.name : currentModel();
    }

    /** Modo só grátis: nunca manda para modelo pago/sem confirmação. */
    private boolean freeModelGuard() {
        if (!prefs.getBoolean("freeOnly", true)) return true;
        String provider = currentProvider();
        if (AiEngine.PROVIDER_OPENAI.equals(provider)) return true;
        Models.Info info = selectedModelInfo();
        if (info != null && info.free) return true;
        toast(AiEngine.PROVIDER_COPILOT.equals(provider)
                ? "Modelo não confirmado no plano Free. Nada foi enviado."
                : "Modelo não confirmado como grátis. Nada foi enviado.");
        return false;
    }

    private void refreshModels(String provider, String key,
                               java.util.function.Consumer<String> done) {
        new Thread(() -> {
            try {
                List<Models.Info> list;
                if (AiEngine.PROVIDER_MKIA.equals(provider)) {
                    list = Models.fallbackMkIa(mkIaSize());
                } else if (AiEngine.PROVIDER_OPENROUTER.equals(provider)) {
                    list = Models.fetchOpenRouter();
                } else if (AiEngine.PROVIDER_COPILOT.equals(provider)) {
                    if (key == null || key.isEmpty()) {
                        throw new Exception("entre com GitHub em "
                                + "Configurações > GitHub Copilot primeiro");
                    }
                    list = Models.fetchCopilot(key);
                } else {
                    if (key == null || key.isEmpty()) {
                        throw new Exception("cole a chave do Gemini primeiro");
                    }
                    list = Models.fetchGemini(key);
                }
                String slug = providerSlug(provider);
                prefs.edit()
                        .putString("modelsCache_" + slug, Models.toCache(list))
                        .putLong("modelsUpdated_" + slug,
                                System.currentTimeMillis())
                        .apply();
                long free = 0;
                for (Models.Info i : list) if (i.free) free++;
                String msg = "Lista atualizada: " + list.size()
                        + " modelos de chat, " + free + " grátis.";
                ui.post(() -> { if (done != null) done.accept(msg); });
            } catch (Exception e) {
                String msg = "Não consegui atualizar a lista (" + e.getMessage()
                        + "). Usando a lista salva/embutida.";
                ui.post(() -> { if (done != null) done.accept(msg); });
            }
        }).start();
    }

    // ------------------------------------------------------------ abas/editor
    private void openFile(File f, boolean activate) {
        if (f.getName().toLowerCase().endsWith(".apk")) {
            new AlertDialog.Builder(this).setTitle(f.getName())
                    .setMessage("Este é um APK. Quer instalar?")
                    .setPositiveButton("Instalar", (d, w) -> installApk(f))
                    .setNegativeButton("Cancelar", null).show();
            return;
        }
        if (!isTextFile(f)) {
            toast("Arquivo binário: não da para editar aqui.");
            return;
        }
        if (f.length() > 2_000_000) {
            toast("Arquivo muito grande para o editor (limite 2 MB).");
            return;
        }
        for (Doc d : docs) {
            if (f.equals(d.file)) { if (activate) activateDoc(d); return; }
        }
        try {
            Doc d = new Doc();
            d.name = f.getName();
            d.file = f;
            d.text = readText(f);
            docs.add(d);
            if (activate) activateDoc(d);
            else activeDoc = d;
        } catch (Exception e) {
            toast("Não consegui abrir: " + e.getMessage());
        }
    }

    private void activateDoc(Doc d) {
        syncDocFromEditor();
        activeDoc = d;
        refreshTabs();
        loadActiveIntoEditor();
        refreshStatus();
        updateChips();
        if (sidebarContainer != null && "explorer".equals(sidebarMode)) fillSidebar();
    }

    private void closeDoc(Doc d) {
        Runnable doClose = () -> {
            docs.remove(d);
            if (docs.isEmpty()) {
                Doc nd = new Doc();
                nd.name = "sem-titulo.txt";
                docs.add(nd);
            }
            if (activeDoc == d) activeDoc = docs.get(docs.size() - 1);
            refreshTabs();
            loadActiveIntoEditor();
            refreshStatus();
        };
        syncDocFromEditor();
        if (d.dirty) {
            new AlertDialog.Builder(this).setTitle("Fechar sem salvar?")
                    .setMessage("\"" + d.name + "\" tem alteracoes não salvas.")
                    .setPositiveButton("Salvar e fechar", (dlg, w) -> {
                        saveDoc(d, false);
                        doClose.run();
                    })
                    .setNeutralButton("Fechar sem salvar", (dlg, w) -> doClose.run())
                    .setNegativeButton("Cancelar", null).show();
        } else {
            doClose.run();
        }
    }

    private void refreshTabs() {
        if (tabsRow == null) return;
        tabsRow.removeAllViews();
        for (Doc d : docs) {
            LinearLayout tab = row();
            boolean active = d == activeDoc;
            tab.setBackgroundColor(active ? TAB_ACTIVE : TAB_IDLE);
            tab.setPadding(dp(10), 0, dp(2), 0);
            tab.setMinimumHeight(dp(44));
            TextView name = tv((d.dirty ? "● " : "") + d.name, 13,
                    active ? Color.WHITE : MUTED, false);
            name.setSingleLine(true);
            tab.addView(name);
            TextView close = tv("  ×", 16, MUTED, false);
            close.setPadding(dp(8), dp(8), dp(8), dp(8));
            close.setOnClickListener(v -> closeDoc(d));
            tab.addView(close);
            tab.setOnClickListener(v -> activateDoc(d));
            tabsRow.addView(tab);
            View sep = new View(this);
            sep.setBackgroundColor(BORDER);
            tabsRow.addView(sep, new LinearLayout.LayoutParams(dp(1), dp(44)));
        }
    }

    private void syncDocFromEditor() {
        if (editor != null && activeDoc != null) {
            activeDoc.text = editor.getText().toString();
            activeDoc.cursor = editor.getSelectionStart();
        }
    }

    private void loadActiveIntoEditor() {
        if (editor == null || activeDoc == null) return;
        guard = true;
        editor.setText(activeDoc.text);
        int pos = Math.max(0, Math.min(activeDoc.cursor, activeDoc.text.length()));
        editor.setSelection(pos);
        lastUndoSnapshot = activeDoc.text;
        guard = false;
        attachEditorWatcher();
        updateLineNumbers();
        scheduleHighlight(0);
    }

    private void attachEditorWatcher() {
        editor.addTextChangedListener(new TextWatcher() {
            private String before;
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                before = s.toString();
            }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (guard || activeDoc == null) return;
                // Fechar parenteses/chaves/aspas automaticamente.
                if (s.length() == before.length() + 1) {
                    int pos = editor.getSelectionStart();
                    if (pos > 0 && pos <= s.length()) {
                        char typed = s.charAt(pos - 1);
                        String close = null;
                        if (typed == '(') close = ")";
                        else if (typed == '[') close = "]";
                        else if (typed == '{') close = "}";
                        else if (typed == '"') close = "\"";
                        else if (typed == '\'') close = "'";
                        if (close != null && (pos == s.length()
                                || Character.isWhitespace(s.charAt(pos))
                                || ")]};,".indexOf(s.charAt(pos)) >= 0)) {
                            guard = true;
                            s.insert(pos, close);
                            editor.setSelection(pos);
                            guard = false;
                        }
                    }
                }
                if (pendingSuggestion != null) hideSuggestion();
                completionGen++; // invalida sugestao em andamento
                activeDoc.dirty = true;
                activeDoc.text = s.toString();
                refreshTabs();
                refreshStatus();
                updateLineNumbers();
                scheduleHighlight(400);
                scheduleUndoSnapshot();
                if (prefs.getBoolean("autosave", true)) scheduleAutosave();
                scheduleCompletion();
            }
        });
    }

    private void updateLineNumbers() {
        if (lineNumbers == null || editor == null) return;
        int lines = 1;
        CharSequence t = editor.getText();
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') lines++;
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= lines; i++) sb.append(i).append('\n');
        lineNumbers.setText(sb.toString());
    }

    private void scheduleHighlight(long delayMs) {
        if (highlightTask != null) ui.removeCallbacks(highlightTask);
        highlightTask = () -> {
            if (editor != null && activeDoc != null) {
                guard = true;
                int sel = editor.getSelectionStart();
                Syntax.highlight(editor.getText(), activeDoc.lang());
                if (sel >= 0 && sel <= editor.length()) editor.setSelection(sel);
                guard = false;
            }
        };
        ui.postDelayed(highlightTask, delayMs);
    }

    private void scheduleUndoSnapshot() {
        if (undoTask != null) ui.removeCallbacks(undoTask);
        undoTask = () -> {
            if (activeDoc == null || editor == null) return;
            String now = editor.getText().toString();
            if (!now.equals(lastUndoSnapshot)) {
                activeDoc.undo.push(lastUndoSnapshot);
                while (activeDoc.undo.size() > 50) activeDoc.undo.removeLast();
                activeDoc.redo.clear();
                lastUndoSnapshot = now;
            }
        };
        ui.postDelayed(undoTask, 800);
    }

    private void scheduleAutosave() {
        if (autosaveTask != null) ui.removeCallbacks(autosaveTask);
        autosaveTask = () -> {
            if (activeDoc != null && activeDoc.dirty && activeDoc.file != null) {
                saveDoc(activeDoc, false);
            }
        };
        ui.postDelayed(autosaveTask, 1500);
    }

    private void undo() {
        if (activeDoc == null || activeDoc.undo.isEmpty()) { toast("Nada para desfazer."); return; }
        syncDocFromEditor();
        activeDoc.redo.push(activeDoc.text);
        setEditorText(activeDoc.undo.pop());
    }

    private void redo() {
        if (activeDoc == null || activeDoc.redo.isEmpty()) { toast("Nada para refazer."); return; }
        syncDocFromEditor();
        activeDoc.undo.push(activeDoc.text);
        setEditorText(activeDoc.redo.pop());
    }

    private void setEditorText(String text) {
        guard = true;
        editor.setText(text);
        editor.setSelection(Math.min(editor.getSelectionStart(), text.length()));
        guard = false;
        activeDoc.text = text;
        activeDoc.dirty = true;
        lastUndoSnapshot = text;
        refreshTabs();
        updateLineNumbers();
        scheduleHighlight(0);
        refreshStatus();
    }

    private boolean saveDoc(Doc d, boolean notify) {
        syncDocFromEditor();
        boolean ok;
        if (d.file != null) {
            ok = writeText(d.file, d.text);
        } else if (d.uri != null) {
            try (OutputStream out = getContentResolver().openOutputStream(d.uri, "wt")) {
                out.write(d.text.getBytes(StandardCharsets.UTF_8));
                ok = true;
            } catch (Exception e) {
                ok = false;
            }
        } else {
            // sem-titulo: pede nome e salva no workspace
            EditText input = dialogInput("nome-do-arquivo.txt", d.name);
            new AlertDialog.Builder(this).setTitle("Salvar como")
                    .setView(input)
                    .setPositiveButton("Salvar", (dlg, w) -> {
                        String name = input.getText().toString().trim();
                        if (name.isEmpty()) return;
                        d.file = new File(workspace, name);
                        d.name = name;
                        saveDoc(d, true);
                        if (sidebarContainer != null) fillSidebar();
                    })
                    .setNegativeButton("Cancelar", null).show();
            return false;
        }
        if (ok) {
            d.dirty = false;
            refreshTabs();
            refreshStatus();
            if (notify) toast("Salvo: " + d.name);
            log("Salvo: " + (d.file != null ? relPath(d.file) : d.name));
        } else if (notify) {
            toast("Falha ao salvar " + d.name);
        }
        return ok;
    }

    private void findNext() {
        if (findInput == null || editor == null) return;
        String q = findInput.getText().toString();
        if (q.isEmpty()) return;
        String text = editor.getText().toString();
        int from = Math.max(editor.getSelectionEnd(), 0);
        int idx = text.toLowerCase().indexOf(q.toLowerCase(), from);
        if (idx < 0) idx = text.toLowerCase().indexOf(q.toLowerCase());
        if (idx < 0) { toast("Não encontrado."); return; }
        editor.requestFocus();
        editor.setSelection(idx, idx + q.length());
    }

    private void refreshStatus() {
        if (statusLeft == null) return;
        String ws = workspace.getName();
        String api = !apiState.isEmpty() ? apiState
                : apiKey() != null ? "Pronto"
                : AiEngine.PROVIDER_COPILOT.equals(currentProvider())
                        ? "Sem login" : "Sem chave";
        StringBuilder left = new StringBuilder();
        left.append("API ").append(api);
        if (sessionTokens > 0) {
            left.append("  ·  ").append(sessionTokensEstimated ? "~" : "")
                    .append(formatTokens(sessionTokens)).append(" tokens");
            float price = prefs.getFloat("pricePer1M", 0f);
            if (price > 0) {
                double cost = sessionTokens / 1_000_000.0 * price;
                left.append("  ·  $")
                        .append(String.format(java.util.Locale.US, "%.4f", cost));
            }
        }
        // Tamanho estimado do contexto que vai pra IA agora (resumo
        // + historico enviado), pra ver o efeito da compactacao.
        if (!aiHistory.isEmpty() || !historySummary.isEmpty()) {
            long ctx = HistoryCompactor.estimatedContextTokens(
                    historySummary, new ArrayList<>(aiHistory));
            int extra = 0;
            for (String pin : pinnedRequests) extra += pin.length();
            for (String entry : actionLog) extra += entry.length();
            ctx += extra / 4;
            if (ctx > 0) {
                left.append("  ·  contexto ~")
                        .append(formatTokens(ctx));
            }
        }
        if (chatSynced) left.append("  ·  sincronizado");
        if (landscape()) left.append("  ·  ").append(ws);
        if (activeDoc != null && activeDoc.dirty) left.append("  ·  não salvo");
        refreshCancelBtn();
        statusLeft.setText(left.toString());
        statusLeft.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (titleFile != null && activeDoc != null) {
            titleFile.setText(activeDoc.file != null
                    ? relPath(activeDoc.file) : activeDoc.name);
        }
        if (statusRight != null && activeDoc != null && editor != null) {
            int pos = Math.max(0, editor.getSelectionStart());
            String text = editor.getText().toString();
            int line = 1, col = 1;
            for (int i = 0; i < Math.min(pos, text.length()); i++) {
                if (text.charAt(i) == '\n') { line++; col = 1; } else col++;
            }
            statusRight.setText(Syntax.langLabel(activeDoc.lang())
                    + "  ·  Ln " + line + ", Col " + col + "  ·  UTF-8");
        }
    }

    // ---------------------------------------------------------------- terminal
    private View buildTerminalView() {
        LinearLayout root = col();
        // Linha compacta: caminho truncado + acoes em icone (nada sobreposto).
        LinearLayout header = row();
        header.setPadding(dp(12), 0, dp(4), 0);
        termCwdLabel = tv(termCwd.isEmpty() ? workspace.getAbsolutePath() : termCwd,
                11, MUTED, false);
        termCwdLabel.setSingleLine(true);
        termCwdLabel.setEllipsize(android.text.TextUtils.TruncateAt.START);
        header.addView(termCwdLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(smallIconBtn(R.drawable.ic_terminal,
                "Ponte com o Termux", v -> termuxMenu()));
        header.addView(smallIconBtn(R.drawable.ic_stop,
                "Parar processo do terminal", v -> stopShell()));
        header.addView(smallIconBtn(R.drawable.ic_eraser,
                "Limpar terminal", v -> {
                    termBuffer.setLength(0);
                    if (termView != null) termView.setText("");
                }));
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        termScroll = new ScrollView(this);
        termView = tv(termBuffer.toString(), 12, TEXT, false);
        termView.setTypeface(Typeface.MONOSPACE);
        termView.setPadding(dp(12), dp(4), dp(12), dp(4));
        termView.setTextIsSelectable(true);
        termScroll.addView(termView);
        root.addView(termScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        scrollToBottom(termView);

        // Entrada compacta: historico, Ctrl+C, campo flexivel, enviar.
        LinearLayout inputRow = row();
        inputRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        inputRow.addView(smallIconBtn(R.drawable.ic_chevron_up,
                "Comando anterior do histórico", v -> historyStep(-1)));
        inputRow.addView(smallIconBtn(R.drawable.ic_chevron_down,
                "Próximo comando do histórico", v -> historyStep(1)));
        Button ctrlC = btn("Ctrl+C", v -> {
            appendTerm("^C\n");
            stopShell();
        });
        ctrlC.setTextSize(11);
        ctrlC.setPadding(dp(8), 0, dp(8), 0);
        ctrlC.setContentDescription("Interromper comando (Ctrl+C)");
        inputRow.addView(ctrlC, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(4), 1));
        inputRow.addView(gap);
        termInput = new EditText(this);
        termInput.setHint("Comando (ls, pwd, cd ..)");
        termInput.setHintTextColor(MUTED);
        termInput.setTextColor(TEXT);
        termInput.setTypeface(Typeface.MONOSPACE);
        termInput.setSingleLine(true);
        termInput.setBackgroundColor(SIDEBAR);
        termInput.setPadding(dp(10), dp(6), dp(10), dp(6));
        termInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        termInput.setOnEditorActionListener((v, a, e) -> { sendFromInput(); return true; });
        termInput.setOnKeyListener((v, code, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && code == KeyEvent.KEYCODE_ENTER) {
                sendFromInput();
                return true;
            }
            return false;
        });
        inputRow.addView(termInput, new LinearLayout.LayoutParams(0, dp(44), 1));
        View gap2 = new View(this);
        gap2.setLayoutParams(new LinearLayout.LayoutParams(dp(4), 1));
        inputRow.addView(gap2);
        ImageButton send = smallIconBtn(R.drawable.ic_send,
                "Enviar comando", v -> sendFromInput());
        send.setBackgroundColor(ACCENT);
        inputRow.addView(send);
        root.addView(inputRow);
        return root;
    }

    private void historyStep(int delta) {
        if (termHistory.isEmpty() || termInput == null) return;
        if (termHistIdx < 0) termHistIdx = termHistory.size();
        termHistIdx = Math.max(0, Math.min(termHistory.size() - 1, termHistIdx + delta));
        termInput.setText(termHistory.get(termHistIdx));
        termInput.setSelection(termInput.length());
    }

    private void sendFromInput() {
        if (termInput == null) return;
        String cmd = termInput.getText().toString();
        termInput.setText("");
        sendTermCmd(cmd);
    }

    private void appendTerm(String text) {
        termBuffer.append(text);
        if (termBuffer.length() > 200_000) {
            termBuffer.delete(0, termBuffer.length() - 150_000);
        }
        if (termView != null) {
            ui.post(() -> {
                termView.setText(termBuffer.toString());
                scrollToBottom(termView);
            });
        }
    }

    private synchronized void ensureShell() {
        if (shell != null && shell.isAlive()) return;
        try {
            ProcessBuilder pb = new ProcessBuilder("/system/bin/sh");
            pb.directory(workspace);
            pb.redirectErrorStream(true);
            pb.environment().put("HOME", workspace.getAbsolutePath());
            pb.environment().put("TERM", "dumb");
            shell = pb.start();
            shellIn = new BufferedWriter(new OutputStreamWriter(
                    shell.getOutputStream(), StandardCharsets.UTF_8));
            final Process proc = shell;
            new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(
                        proc.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        line = line.replaceAll("\u001B\\[[0-9;]*[A-Za-z]", "");
                        if (line.startsWith("[CMK:") && line.endsWith("]")) {
                            String inner = line.substring(5, line.length() - 1);
                            int sep = inner.indexOf(':');
                            if (sep > 0) {
                                String exit = inner.substring(0, sep);
                                termCwd = inner.substring(sep + 1);
                                ui.post(() -> {
                                    if (termCwdLabel != null) {
                                        termCwdLabel.setText(termCwd);
                                    }
                                });
                                if (!"0".equals(exit)) {
                                    appendTerm("[código de saída " + exit + "]\n");
                                }
                            }
                            appendTerm("$ ");
                        } else {
                            appendTerm(line + "\n");
                        }
                    }
                } catch (Exception ignored) { }
            }).start();
            appendTerm("Terminal interno (sh do Android). Para Python/Node e pacotes, "
                    + "use a ponte com o Termux.\n");
            writeShell("cd '" + workspace.getAbsolutePath() + "'");
        } catch (Exception e) {
            appendTerm("Falha ao iniciar o terminal: " + e.getMessage() + "\n");
        }
    }

    private void writeShell(String cmd) {
        try {
            shellIn.write(cmd);
            shellIn.write("\n");
            shellIn.write("echo \"[CMK:$?:$PWD]\"\n");
            shellIn.flush();
        } catch (Exception e) {
            appendTerm("Terminal não respondeu: " + e.getMessage() + "\n");
        }
    }

    private void sendTermCmd(String cmd) {
        if (cmd == null) return;
        String trimmed = cmd.trim();
        ensureShell();
        if (trimmed.equals("clear")) {
            termBuffer.setLength(0);
            if (termView != null) termView.setText("$ ");
            termBuffer.append("$ ");
            return;
        }
        if (!trimmed.isEmpty()) {
            termHistory.add(trimmed);
            termHistIdx = -1;
        }
        appendTerm(cmd + "\n");
        if (!trimmed.isEmpty()) writeShell(cmd);
        else appendTerm("$ ");
    }

    private void stopShell() {
        if (shell != null) {
            shell.destroyForcibly();
            shell = null;
            appendTerm("\n[processo interrompido - terminal reiniciado]\n");
        }
        ensureShell();
    }

    /** Executa e captura a saída (usado pela IA). Bloqueante: chamar fora da UI. */
    private String execCapture(String cmd, int timeoutSec) {
        return execCapture(cmd, timeoutSec, -1);
    }

    /**
     * Com a geracao do turno (fechamento 1.4.8): thread de turno
     * velho percebe o Parar mesmo se turno novo limpou a flag.
     * gen < 0 = chamada fora de turno (comportamento antigo:
     * cancela se a geracao mudar durante a espera).
     */
    private String execCapture(String cmd, int timeoutSec, int gen) {
        if (gen > 0 && stopped(gen)) {
            return "Cancelado por você. Nada foi executado.";
        }
        final int startGen = turnQueue.generation();
        final boolean background = BgCommand.isBackground(cmd);
        try {
            ProcessBuilder pb = new ProcessBuilder("/system/bin/sh", "-c", cmd);
            pb.directory(workspace);
            pb.redirectErrorStream(true);
            pb.environment().put("HOME", workspace.getAbsolutePath());
            Process p = pb.start();
            StringBuilder out = new StringBuilder();
            Thread reader = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(
                        p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        lastCmdOutputAt = System.currentTimeMillis();
                        appendTerm(line + "\n"); // saída ao vivo no terminal
                        synchronized (out) {
                            out.append(line).append('\n');
                            if (out.length() > 16000) {
                                out.delete(0, out.length() - 12000);
                            }
                        }
                    }
                } catch (Exception ignored) { }
            });
            reader.start();
            long startedAt = System.currentTimeMillis();
            long deadline = startedAt + timeoutSec * 1000L;
            boolean done = false;
            while (System.currentTimeMillis() < deadline) {
                if (p.waitFor(400, TimeUnit.MILLISECONDS)) {
                    done = true;
                    break;
                }
                long now = System.currentTimeMillis();
                // Servidor/segundo plano: espera curta e libera o
                // turno sem matar o processo (1.3.3).
                if (background && now - startedAt > 2000) {
                    return "processo rodando em segundo plano\n"
                            + tailOf(out.toString(), 8000)
                            + BgCommand.backgroundNote();
                }
                if (gen > 0 ? stopped(gen)
                        : aiStopRequested
                                || startGen
                                        != turnQueue.generation()) {
                    p.destroyForcibly();
                    return "Cancelado por você. Saída parcial:\n"
                            + tailOf(out.toString(), 8000);
                }
                synchronized (out) {
                    if (BgCommand.watchdogRelease(cmd, startedAt,
                            lastCmdOutputAt, now, timeoutSec)) {
                        pushChat("sistema", "Comando sem resposta há "
                                + "muito tempo: liberei o turno (o "
                                + "processo pode continuar no terminal "
                                + "interno). A fila anda normalmente.");
                        return "comando sem resposta: turno liberado "
                                + "pelo watchdog, processo pode "
                                + "continuar. Saída parcial:\n"
                                + tailOf(out.toString(), 8000);
                    }
                }
            }
            if (!done) {
                p.destroyForcibly();
                return "Tempo esgotado (" + timeoutSec
                        + "s). Saída parcial:\n"
                        + tailOf(out.toString(), 8000);
            }
            reader.join(2000);
            return "código de saída " + p.exitValue() + "\n"
                    + tailOf(out.toString(), 8000);
        } catch (Exception e) {
            return "Erro ao executar: " + e.getMessage();
        }
    }

    // ------------------------------------------------------------------ termux
    private boolean termuxInstalled() {
        try {
            getPackageManager().getPackageInfo("com.termux", 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /**
     * Roda comando no Termux e ESPERA, capturando stdout+stderr e o
     * codigo de saida para devolver a IA (antes era fire-and-forget e
     * a IA pedia pro MK executar na mao e colar o resultado).
     * Log/exit unicos por tentativa em .code-mobile/.cmd-<id>.*;
     * comando grande/multilinha vai em arquivo de script.
     * Bloqueante: chamar fora da UI.
     */
    private String runTermuxCaptureBlocking(String cmd, int timeoutSec) {
        return runTermuxCaptureBlocking(cmd, timeoutSec, -1);
    }

    /** Com geracao do turno (fechamento 1.4.8); gen < 0 fora de turno. */
    private String runTermuxCaptureBlocking(String cmd, int timeoutSec,
            int gen) {
        return runTermuxCaptureBlocking(cmd, timeoutSec, gen, false);
    }

    /**
     * forceForeground (1.4.10, Ligar da MK IA): o script contem
     * nohup dentro, mas ele mesmo espera o /health e imprime o
     * veredito - nao pode cair no caminho "segundo plano" do
     * BgCommand, que devolve em 2s com o aviso interno e fazia o
     * Ligar mostrar esse aviso como log e marcar Erro sem esperar
     * o servidor subir (bug do POCO na 1.4.9).
     */
    private String runTermuxCaptureBlocking(String cmd, int timeoutSec,
            int gen, boolean forceForeground) {
        if (gen > 0 && stopped(gen)) {
            return "Cancelado por você. Nada foi executado no Termux.";
        }
        final int startGen = turnQueue.generation();
        final boolean background = !forceForeground
                && BgCommand.isBackground(cmd);
        String id = attemptId();
        File logFile = new File(internalDir(), ".cmd-" + id + ".log");
        File exitFile = new File(internalDir(), ".cmd-" + id + ".exit");
        File scriptFile = null;
        try {
            // 1.3.3: comando SEMPRE em arquivo de script. Inline no
            // bash -c, um `pkill -f "[s]ervidor.py 8082"` casava com
            // a propria linha de comando embrulhada (que contem o
            // texto servidor.py) e matava o shell antes do exit
            // file: turno travado e fila presa (POCO 2026-12-28).
            scriptFile = new File(internalDir(), ".cmd-" + id + ".sh");
            if (!writeText(scriptFile, cmd + "\n")) {
                return "Erro: não consegui gravar o script do "
                        + "comando em " + scriptFile.getAbsolutePath();
            }
            String wrapped;
            if (background) {
                // Servidor/segundo plano: nohup (padrao que
                // sobrevivia na 1.3.2; setsid da 1.3.3 matava o
                // servidor segundos depois) + wake-lock opcional,
                // retorna em ~2s com o log de subida.
                wrapped = BgCommand.backgroundWrap(
                        scriptFile.getAbsolutePath(),
                        logFile.getAbsolutePath(),
                        exitFile.getAbsolutePath());
            } else {
                wrapped = "{ ( bash "
                        + shellQuote(scriptFile.getAbsolutePath())
                        + " ) > " + shellQuote(logFile.getAbsolutePath())
                        + " 2>&1; echo $? > "
                        + shellQuote(exitFile.getAbsolutePath()) + "; }";
            }
            agentCmdRunning = true;
            ui.post(this::refreshCancelBtn);
            diag("termux-cmd", "inicio id=" + id + " timeout="
                    + timeoutSec + "s len=" + cmd.length());
            if (gen > 0 && stopped(gen)) {
                return "Cancelado por você. Nada foi executado "
                        + "no Termux.";
            }
            String sent = termuxSend(wrapped);
            if (sent.contains("recusou") || sent.contains("não instalado")
                    || sent.contains("negada")) {
                return "run_termux não executou: " + sent;
            }
            long startedAt = System.currentTimeMillis();
            long lastOutputAt = startedAt;
            long deadline = startedAt + timeoutSec * 1000L;
            long shown = 0;
            StringBuilder tail = new StringBuilder();
            int exit = -1;
            boolean timedOut = false;
            boolean cancelled = false;
            boolean watchdog = false;
            while (true) {
                try {
                    if (logFile.exists() && logFile.length() > shown) {
                        try (java.io.RandomAccessFile raf =
                                     new java.io.RandomAccessFile(
                                             logFile, "r")) {
                            raf.seek(shown);
                            byte[] buf = new byte[
                                    (int) (logFile.length() - shown)];
                            raf.readFully(buf);
                            shown = logFile.length();
                            lastOutputAt = System.currentTimeMillis();
                            String chunk = new String(buf,
                                    StandardCharsets.UTF_8);
                            appendTerm(chunk);
                            tail.append(chunk);
                            if (tail.length() > 16000) {
                                tail.delete(0, tail.length() - 12000);
                            }
                            String[] lines = chunk.split("\n");
                            for (int i = lines.length - 1; i >= 0; i--) {
                                String line = lines[i].trim();
                                if (!line.isEmpty()) {
                                    final String statusLine =
                                            line.length() > 90
                                                    ? line.substring(0, 90)
                                                    : line;
                                    ui.post(() -> setAiStatus(
                                            "Termux: " + statusLine));
                                    break;
                                }
                            }
                        }
                    }
                    if (exitFile.exists()) {
                        try {
                            exit = Integer.parseInt(
                                    readText(exitFile).trim());
                        } catch (Exception e2) { exit = -2; }
                        break;
                    }
                } catch (Exception ignored) { }
                // forceForeground (MK IA) nao e turno de chat: Parar
                // do chat/geracao nova nao cancela o Ligar.
                if (!forceForeground && (gen > 0 ? stopped(gen)
                        : aiStopRequested
                                || startGen
                                        != turnQueue.generation())) {
                    cancelled = true;
                    break;
                }
                if (!forceForeground && BgCommand.watchdogRelease(cmd, startedAt,
                        lastOutputAt, System.currentTimeMillis(),
                        timeoutSec)) {
                    watchdog = true;
                    break;
                }
                if (System.currentTimeMillis() >= deadline) {
                    timedOut = true;
                    break;
                }
                try { Thread.sleep(500); }
                catch (InterruptedException e) {
                    cancelled = true;
                    break;
                }
            }
            String out = tailOf(tail.toString(), 8000);
            diag("termux-cmd", "fim id=" + id + " exit=" + exit
                    + " bytes=" + shown + " timeout=" + timedOut
                    + " cancelado=" + cancelled);
            if (cancelled) {
                return "Cancelado por você enquanto o comando rodava "
                        + "no Termux (o processo lá pode terminar a "
                        + "etapa atual sozinho). Saída parcial:\n" + out;
            }
            if (watchdog) {
                diag("termux-cmd", "watchdog liberou id=" + id);
                pushChat("sistema", "Comando sem resposta no Termux "
                        + "há muito tempo: liberei o turno sem matar "
                        + "nada lá (o processo pode continuar). A "
                        + "fila anda normalmente; se era um servidor, "
                        + "confere com curl ou pelo log.");
                return "comando sem resposta: turno liberado pelo "
                        + "watchdog apos silencio longo; o processo "
                        + "pode continuar no Termux (nao foi morto). "
                        + "Confira com comandos de leitura (curl, "
                        + "cat no log, pgrep) antes de repetir. "
                        + "Saída parcial:\n" + out;
            }
            if (timedOut) {
                return "Tempo esgotado (" + timeoutSec + "s) esperando "
                        + "o comando no Termux; ele pode continuar lá. "
                        + "Saída parcial:\n" + out;
            }
            if (background) {
                return "processo rodando em segundo plano\n" + out
                        + BgCommand.backgroundNote();
            }
            return "código de saída " + exit + "\n" + out;
        } finally {
            agentCmdRunning = false;
            logFile.delete();
            exitFile.delete();
            if (scriptFile != null) scriptFile.delete();
            ui.post(this::refreshCancelBtn);
        }
    }

    /** Instalacao/download/clone demoram: timeout maior p/ esses. */
    private int termuxTimeoutFor(String cmd, int requested) {
        if (requested > 0) {
            return Math.max(10, Math.min(900, requested));
        }
        String c = cmd.toLowerCase();
        if (c.contains("apt") || c.contains("pkg install")
                || c.contains("pkg upgrade") || c.contains("pip install")
                || c.contains("npm install") || c.contains("npm i ")
                || c.contains("git clone") || c.contains("curl")
                || c.contains("wget")) {
            return 600;
        }
        return 120;
    }

    private void termuxMenu() {
        new AlertDialog.Builder(this).setTitle("Ponte com o Termux")
                .setItems(new String[]{
                        "Enviar comando atual para o Termux",
                        "Abrir o Termux",
                        "Instruções de configuração"}, (d, which) -> {
                    if (which == 0) {
                        String cmd = termInput != null
                                ? termInput.getText().toString().trim() : "";
                        if (cmd.isEmpty()) {
                            toast("Digite um comando no terminal primeiro.");
                            return;
                        }
                        toast(termuxSend(cmd));
                    } else if (which == 1) {
                        Intent i = getPackageManager()
                                .getLaunchIntentForPackage("com.termux");
                        if (i != null) startActivity(i);
                        else toast("Termux não está instalado.");
                    } else {
                        termuxInstructions();
                    }
                }).show();
    }

    /**
     * Envia comando ao Termux real via RUN_COMMAND. Se a permissão perigosa
     * ainda não foi concedida, pede ao Android (o startService sozinho NÃO
     * abre o pedido, só lança SecurityException), guarda o comando e o
     * reenvia automaticamente quando o usuário aceitar.
     */
    private String termuxSend(String cmd) {
        return termuxSend(cmd, null);
    }

    private String termuxSend(String cmd, Consumer<String> done) {
        try {
            if (!termuxInstalled()) {
                String msg = "Termux não instalado. Instale o Termux (F-Droid) e "
                        + "veja as instruções no menu Termux.";
                if (done != null) done.accept(msg);
                return msg;
            }
            if (checkSelfPermission(TERMUX_PERM)
                    != PackageManager.PERMISSION_GRANTED) {
                pendingTermuxCmd = cmd;
                pendingTermuxDone = done;
                ui.post(() -> {
                    try {
                        requestPermissions(new String[]{TERMUX_PERM}, REQ_TERMUX);
                    } catch (Exception e) {
                        String msg = "Não consegui pedir a permissão do Termux: "
                                + e.getMessage();
                        if (done != null) done.accept(msg);
                    }
                });
                return "Permissão \"Executar comandos no Termux\" ainda não "
                        + "concedida: aceite o pedido do Android e o comando "
                        + "é enviado automaticamente.";
            }
            String msg = termuxSendNow(cmd);
            if (done != null) done.accept(msg);
            return msg;
        } catch (Exception e) {
            // Nunca derrubar o app por causa da ponte com o Termux.
            String msg = "Falha ao falar com o Termux (o app continua aberto): "
                    + e.getClass().getSimpleName() + ": " + e.getMessage();
            try {
                if (done != null) done.accept(msg);
            } catch (Exception ignored) { }
            return msg;
        }
    }

    /** Abre a permissão "aparecer sobre outros apps" DO TERMUX. */
    private void openTermuxOverlaySettings() {
        try {
            startActivity(new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:com.termux")));
        } catch (Exception e) {
            try {
                startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:com.termux")));
            } catch (Exception e2) {
                toast("Abra Ajustes > Apps > Termux > Avançado > "
                        + "Aparecer sobre outros apps.");
            }
        }
    }

    /** Bateria sem restrição para o Termux (MIUI mata em segundo plano). */
    private void openTermuxBatterySettings() {
        try {
            startActivity(new Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:com.termux")));
        } catch (Exception e) {
            try {
                startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:com.termux")));
            } catch (Exception e2) {
                toast("Abra Ajustes > Apps > Termux > Bateria > "
                        + "Sem restrições.");
            }
        }
    }

    /** O Termux tem a permissão de sobreposição? (via AppOps, melhor esforço) */
    private boolean termuxOverlayGranted() {
        try {
            android.app.AppOpsManager ops = (android.app.AppOpsManager)
                    getSystemService(Context.APP_OPS_SERVICE);
            int uid = getPackageManager().getApplicationInfo("com.termux", 0).uid;
            int mode = ops.checkOpNoThrow(
                    android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    uid, "com.termux");
            return mode == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    /** Pede só a permissão (sem comando), p/ a tela de Permissões. */
    private void requestTermuxPermission(Consumer<String> done) {
        if (!termuxInstalled()) {
            if (done != null) done.accept("Termux não instalado.");
            return;
        }
        if (checkSelfPermission(TERMUX_PERM)
                == PackageManager.PERMISSION_GRANTED) {
            if (done != null) done.accept("Permissão já concedida.");
            return;
        }
        pendingTermuxCmd = null;
        pendingTermuxDone = done;
        ui.post(() -> requestPermissions(new String[]{TERMUX_PERM}, REQ_TERMUX));
    }

    private String termuxSendNow(String cmd) {
        diag("termux", "envio len=" + (cmd == null ? 0 : cmd.length())
                + " resumo=" + (cmd == null ? ""
                        : cmd.substring(0, Math.min(180, cmd.length()))));
        try {
            Intent i = new Intent("com.termux.RUN_COMMAND");
            i.setClassName("com.termux", "com.termux.app.RunCommandService");
            i.putExtra("com.termux.RUN_COMMAND_PATH",
                    "/data/data/com.termux/files/usr/bin/bash");
            // Pasta inicial do Termux como workdir (sempre acessível p/ ele);
            // tenta entrar no workspace e avisa se o Termux não tiver acesso.
            String ws = workspace.getAbsolutePath().replace("'", "'\\''");
            String wrapped = "cd '" + ws + "' 2>/dev/null || echo "
                    + "'[Code Mobile MK] Sem acesso a pasta do workspace "
                    + "no Termux; rodando na pasta inicial dele.'; " + cmd;
            i.putExtra("com.termux.RUN_COMMAND_ARGUMENTS",
                    new String[]{"-c", wrapped});
            i.putExtra("com.termux.RUN_COMMAND_WORKDIR",
                    "/data/data/com.termux/files/home");
            i.putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
            startService(i);
            diag("termux", "startService ok");
            return "Comando enviado ao Termux (rodando em segundo plano; "
                    + "você continua aqui no Code Mobile).";
        } catch (SecurityException e) {
            if (checkSelfPermission(TERMUX_PERM)
                    != PackageManager.PERMISSION_GRANTED) {
                return "Permissão \"Executar comandos no Termux\" não "
                        + "concedida. Toque em Testar ponte e aceite o "
                        + "pedido do Android, ou conceda em Ajustes > Apps "
                        + "> Code Mobile MK > Permissões. ("
                        + e.getClass().getSimpleName() + ": "
                        + e.getMessage() + ")";
            }
            return "O Termux recusou mesmo com a permissão concedida: "
                    + "provavelmente o allow-external-apps=true ainda não "
                    + "foi lido. Confira os Passos 2 e 3 do tutorial, feche "
                    + "o Termux por completo (aplicativos recentes), abra de "
                    + "novo e teste outra vez. ("
                    + e.getClass().getSimpleName() + ": "
                    + e.getMessage() + ")";
        } catch (Exception e) {
            return "Falha ao falar com o Termux: "
                    + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF) {
            if (permissionsDialog != null && permissionsDialog.isShowing()
                    && permissionsRefresh != null) {
                permissionsRefresh.run();
            }
            return;
        }
        if (requestCode != REQ_TERMUX) return;
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        String cmd = pendingTermuxCmd;
        Consumer<String> done = pendingTermuxDone;
        pendingTermuxCmd = null;
        pendingTermuxDone = null;
        if (granted) {
            String msg = cmd != null ? termuxSendNow(cmd)
                    : "Permissão \"Executar comandos no Termux\" concedida.";
            toast(msg);
            if (done != null) done.accept(msg);
        } else {
            String msg = "Permissão \"Executar comandos no Termux\" negada. "
                    + "Sem ela o app não consegue rodar comandos nem "
                    + "compilar pelo Termux. Para conceder na mão: Ajustes "
                    + "> Apps > Code Mobile MK > Permissões > Executar "
                    + "comandos no Termux (ou Permissões adicionais).";
            new AlertDialog.Builder(this)
                    .setTitle("Permissão do Termux negada")
                    .setMessage(msg)
                    .setPositiveButton("Abrir ajustes do app", (d, w) -> {
                        try {
                            startActivity(new Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            toast("Abra Ajustes > Apps > Code Mobile MK > "
                                    + "Permissões.");
                        }
                    })
                    .setNegativeButton("Agora não", null)
                    .show();
            if (done != null) done.accept(msg);
        }
        if (permissionsDialog != null && permissionsDialog.isShowing()
                && permissionsRefresh != null) {
            permissionsRefresh.run();
        }
        refreshStatus();
    }

    // ------------------------------------------------- painel Git (1.4.1)
    /** Pasta do projeto atual pro Git: ultimo projeto, visualizador,
     *  pasta do arquivo aberto ou o workspace. */
    private File gitProjectDir() {
        if (lastProjectRoot != null && lastProjectRoot.isDirectory()) {
            return lastProjectRoot;
        }
        if (projectViewerRoot != null && projectViewerRoot.isDirectory()) {
            return projectViewerRoot;
        }
        if (activeDoc != null && activeDoc.file != null
                && activeDoc.file.getParentFile() != null) {
            return activeDoc.file.getParentFile();
        }
        return workspace;
    }

    private void refreshGitStatus() {
        if (gitLoading) return;
        gitDir = gitProjectDir();
        if (!termuxInstalled()) {
            gitStatus = null;
            gitError = "sem-termux";
            if (sidebarContainer != null && "git".equals(sidebarMode)) {
                fillSidebar();
            }
            return;
        }
        gitLoading = true;
        gitError = "";
        final File dir = gitDir;
        new Thread(() -> {
            String out = runTermuxCaptureBlocking(
                    GitTools.statusCommand(dir.getAbsolutePath()), 60);
            GitTools.Status st = GitTools.parseCombined(out);
            ui.post(() -> {
                gitLoading = false;
                if (out.contains("não executou")
                        || out.contains("recusou")
                        || out.contains("negada")) {
                    gitError = out;
                    gitStatus = null;
                } else {
                    gitStatus = st;
                    gitError = "";
                }
                if (sidebarContainer != null
                        && "git".equals(sidebarMode)) {
                    fillSidebar();
                }
            });
        }).start();
    }

    /**
     * Roda um comando Git pelo Termux com a trava de comandos valendo:
     * bloqueado nunca roda, destrutivo confirma sempre (mesmo que
     * quem chamou ja tenha confirmado, confirmExtra reforca).
     */
    private void runGitCommand(String title, String cmd, int timeoutSec,
                               boolean confirmExtra) {
        CommandGuard.Result g = CommandGuard.classify(cmd, workspace);
        if (g.level == CommandGuard.Level.BLOCKED) {
            toast("Comando bloqueado por segurança: " + g.reason);
            log("Git bloqueado: " + cmd);
            return;
        }
        if (confirmExtra
                || g.level == CommandGuard.Level.DESTRUCTIVE) {
            new AlertDialog.Builder(this)
                    .setTitle(title + " — confirma?")
                    .setMessage("Isso pode não ter desfazer.\n\n$ " + cmd)
                    .setPositiveButton("Confirmar", (d, w) ->
                            runGitCommandNow(title, cmd, timeoutSec))
                    .setNegativeButton("Cancelar", null)
                    .show();
            return;
        }
        runGitCommandNow(title, cmd, timeoutSec);
    }

    private void runGitCommandNow(String title, String cmd,
                                  int timeoutSec) {
        toast(title + "...");
        new Thread(() -> {
            String out = runTermuxCaptureBlocking(cmd, timeoutSec);
            int exit = GitTools.exitCodeOf(out);
            String body = GitTools.stripExitPrefix(out).trim();
            String auth = GitTools.authHelp(body);
            ui.post(() -> {
                if (auth != null) {
                    new AlertDialog.Builder(this)
                            .setTitle("Login do GitHub")
                            .setMessage(auth + "\n\nSaída do git:\n"
                                    + tailOf(body, 1200))
                            .setPositiveButton("Entendi", null)
                            .show();
                } else if (exit == 0) {
                    toast(title + ": pronto.");
                    log("Git " + title + " OK.");
                } else {
                    new AlertDialog.Builder(this)
                            .setTitle(title + " falhou")
                            .setMessage(body.isEmpty()
                                    ? "O git não devolveu saída. Confere "
                                            + "se o Termux está aberto e "
                                            + "tenta de novo."
                                    : tailOf(body, 2000))
                            .setPositiveButton("Fechar", null)
                            .show();
                }
                refreshGitStatus();
            });
        }).start();
    }

    private View buildGitSidebar() {
        LinearLayout root = col();
        File dir = gitDir != null ? gitDir : gitProjectDir();
        LinearLayout head = row();
        head.setPadding(dp(12), dp(8), dp(4), dp(4));
        LinearLayout titles = col();
        titles.addView(tv("GIT", 12, MUTED, true));
        TextView proj = tv(dir.getName(), 15, Color.WHITE, true);
        proj.setSingleLine(true);
        proj.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(proj);
        head.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.addView(smallIconBtn(R.drawable.ic_refresh,
                "Atualizar estado do Git", v -> refreshGitStatus()));
        root.addView(head);

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = col();
        box.setPadding(dp(12), dp(4), dp(12), dp(16));
        scroll.addView(box);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        if (!termuxInstalled() || "sem-termux".equals(gitError)) {
            box.addView(gitInfo("Precisa do Termux",
                    "O painel Git usa o git de verdade do Termux. "
                            + "Instala o Termux (F-Droid), configura a "
                            + "ponte e volta aqui."));
            box.addView(gitActionBtn("Instruções do Termux", true,
                    v -> termuxInstructions()));
            return root;
        }
        if (gitLoading && gitStatus == null) {
            box.addView(gitInfo("Lendo o projeto...",
                    "Perguntando pro git do Termux como está "
                            + dir.getName() + "."));
            return root;
        }
        if (!gitError.isEmpty() && gitStatus == null) {
            box.addView(gitInfo("Não consegui falar com o Termux",
                    tailOf(gitError, 800)));
            box.addView(gitActionBtn("Tentar de novo", true,
                    v -> refreshGitStatus()));
            return root;
        }
        GitTools.Status st = gitStatus;
        if (st == null) {
            box.addView(gitInfo("Git",
                    "Toca em atualizar pra ver o estado do projeto."));
            box.addView(gitActionBtn("Atualizar", true,
                    v -> refreshGitStatus()));
            return root;
        }
        if (!st.hasGit) {
            box.addView(gitInfo("Git não instalado no Termux",
                    "Um toque instala o git e o gh (login do GitHub) "
                            + "no Termux. Leva um pouco e usa internet."));
            box.addView(gitActionBtn("Instalar git no Termux", true,
                    v -> runGitCommand("Instalar git",
                            GitTools.installGitCommand(), 600, false)));
            return root;
        }
        if (!st.isRepo) {
            box.addView(gitInfo("Ainda não é um repositório",
                    "\"" + dir.getName() + "\" não tem histórico de "
                            + "versões ainda. Inicializar cria a pasta "
                            + ".git aqui dentro e não apaga nada."));
            final File initDir = dir;
            box.addView(gitActionBtn("Inicializar git aqui", true,
                    v -> runGitCommand("Inicializar git",
                            GitTools.initCommand(
                                    initDir.getAbsolutePath()),
                            60, false)));
            return root;
        }

        String rootPath = st.root.isEmpty()
                ? dir.getAbsolutePath() : st.root;
        StringBuilder info = new StringBuilder();
        info.append("Branch: ")
                .append(st.branch.isEmpty() ? "?" : st.branch);
        if (!st.upstream.isEmpty()) {
            info.append("\nAcompanha: ").append(st.upstream);
        }
        if (st.ahead > 0) {
            info.append("\n").append(st.ahead)
                    .append(" versão(ões) esperando pra enviar");
        }
        if (st.behind > 0) {
            info.append("\n").append(st.behind)
                    .append(" versão(ões) pra baixar");
        }
        if (!st.remote.isEmpty()) {
            info.append("\nRemoto: ").append(st.remote);
        }
        box.addView(gitInfo(st.clean()
                        ? "Tudo salvo" : st.changes.size()
                                + " arquivo(s) com mudança",
                info.toString()));

        // Acoes numa linha rolavel (padrao MK).
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = row();
        actions.setPadding(0, dp(8), 0, dp(8));
        Button save = accentBtn("Salvar versão", v -> gitCommitDialog(st));
        save.setEnabled(!st.changes.isEmpty());
        actions.addView(save, gitBtnLp());
        actions.addView(btn("Enviar pro GitHub", v -> runGitCommand(
                "Enviar pro GitHub", GitTools.pushCommand(rootPath),
                180, false)), gitBtnLp());
        actions.addView(btn("Baixar", v -> runGitCommand(
                "Baixar do GitHub", GitTools.pullCommand(rootPath),
                180, false)), gitBtnLp());
        actions.addView(btn("Histórico", v -> gitHistoryDialog(st)),
                gitBtnLp());
        hs.addView(actions);
        box.addView(hs);

        for (GitTools.Change c : st.changes) {
            box.addView(gitChangeRow(st, rootPath, c));
        }
        if (!st.changes.isEmpty()) {
            Button discard = btn("Descartar todas as mudanças", v ->
                    runGitCommand("Descartar tudo",
                            GitTools.discardAllCommand(rootPath),
                            60, true));
            discard.setTextColor(RED);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            dlp.topMargin = dp(12);
            box.addView(discard, dlp);
            TextView warn = tv("Descartar apaga as mudanças não salvas "
                    + "e não tem desfazer.", 12, MUTED, false);
            warn.setPadding(0, dp(4), 0, 0);
            box.addView(warn);
        }
        return root;
    }

    private LinearLayout.LayoutParams gitBtnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        lp.rightMargin = dp(8);
        return lp;
    }

    private View gitInfo(String title, String body) {
        LinearLayout card = col();
        card.setBackgroundColor(BG);
        card.setPadding(dp(12), dp(8), dp(12), dp(8));
        card.addView(tv(title, 14, Color.WHITE, true));
        TextView b = tv(body, 13, TEXT, false);
        b.setPadding(0, dp(4), 0, 0);
        b.setTextIsSelectable(true);
        card.addView(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        card.setLayoutParams(lp);
        return card;
    }

    private View gitActionBtn(String label, boolean accent,
                              View.OnClickListener click) {
        Button b = accent ? accentBtn(label, click) : btn(label, click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.topMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
    }

    private View gitChangeRow(GitTools.Status st, String rootPath,
                              GitTools.Change c) {
        LinearLayout rowItem = row();
        rowItem.setPadding(dp(8), dp(6), dp(8), dp(6));
        rowItem.setMinimumHeight(dp(52));
        rowItem.setClickable(true);
        rowItem.setContentDescription(c.label() + ": " + c.path
                + ". Toque pra ver o que mudou; segure pra descartar.");
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, ripple, true)) {
            rowItem.setBackgroundResource(ripple.resourceId);
        }
        TextView badge = tv(c.untracked() ? "Novo"
                        : c.deletedFile() ? "Apagado" : "Mudou",
                11, c.untracked() ? GREEN
                        : c.deletedFile() ? RED : Color.WHITE, true);
        badge.setPadding(0, 0, dp(8), 0);
        rowItem.addView(badge);
        LinearLayout texts = col();
        TextView path = tv(c.path, 13, TEXT, false);
        path.setSingleLine(true);
        path.setEllipsize(android.text.TextUtils.TruncateAt.START);
        texts.addView(path);
        String sub = c.label()
                + (c.stats().isEmpty() ? "" : "  " + c.stats())
                + (c.origPath.isEmpty() ? "" : "  de " + c.origPath);
        texts.addView(tv(sub, 11, MUTED, false));
        rowItem.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        rowItem.setOnClickListener(v -> gitDiffDialog(rootPath, c));
        rowItem.setOnLongClickListener(v -> {
            if (GitTools.isSafeRelativePath(c.path)) {
                runGitCommand("Descartar " + c.path,
                        GitTools.discardFileCommand(rootPath, c.path,
                                c.untracked()),
                        60, true);
            }
            return true;
        });
        return rowItem;
    }

    private void gitDiffDialog(String rootPath, GitTools.Change c) {
        if (!GitTools.isSafeRelativePath(c.path)) {
            toast("Caminho estranho, não vou abrir o diff.");
            return;
        }
        toast("Lendo o que mudou em " + c.path + "...");
        String cmd = c.untracked()
                ? GitTools.untrackedDiffCommand(rootPath, c.path)
                : GitTools.diffCommand(rootPath, c.path, c.staged());
        new Thread(() -> {
            String out = runTermuxCaptureBlocking(cmd, 60);
            String body = GitTools.stripExitPrefix(out).trim();
            ui.post(() -> {
                ScrollView sv = new ScrollView(this);
                TextView t = tv(body.isEmpty()
                                ? "(sem diff pra mostrar; pode ser "
                                        + "arquivo binário ou já salvo)"
                                : body, 12, TEXT, false);
                t.setTypeface(Typeface.MONOSPACE);
                t.setPadding(dp(16), dp(8), dp(16), dp(8));
                t.setTextIsSelectable(true);
                sv.addView(t);
                new AlertDialog.Builder(this)
                        .setTitle(c.path)
                        .setView(sv)
                        .setPositiveButton("Fechar", null)
                        .setNeutralButton("Descartar arquivo", (d, w) ->
                                runGitCommand("Descartar " + c.path,
                                        GitTools.discardFileCommand(
                                                rootPath, c.path,
                                                c.untracked()),
                                        60, true))
                        .show();
            });
        }).start();
    }

    private void gitCommitDialog(GitTools.Status st) {
        String rootPath = st.root.isEmpty()
                ? gitProjectDir().getAbsolutePath() : st.root;
        EditText input = dialogInput("Nome desta versão (ex.: tela inicial pronta)",
                "");
        LinearLayout box = col();
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        box.addView(tv(st.changes.size()
                + " arquivo(s) entram nesta versão. Depois dá pra "
                + "enviar pro GitHub.", 13, MUTED, false));
        box.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Salvar versão")
                .setView(box)
                .setPositiveButton("Salvar", (d, w) -> {
                    String msg = input.getText().toString().trim();
                    runGitCommand("Salvar versão",
                            GitTools.commitCommand(rootPath, msg),
                            120, false);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void gitHistoryDialog(GitTools.Status st) {
        StringBuilder sb = new StringBuilder();
        if (st.log.isEmpty()) {
            sb.append("Nenhuma versão salva ainda.");
        }
        for (String[] entry : st.log) {
            sb.append(entry[0]).append("  ").append(entry[1]);
            if (!entry[2].isEmpty()) {
                sb.append("\n     ").append(entry[2]);
            }
            sb.append("\n\n");
        }
        ScrollView sv = new ScrollView(this);
        TextView t = tv(sb.toString().trim(), 13, TEXT, false);
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        t.setTextIsSelectable(true);
        sv.addView(t);
        new AlertDialog.Builder(this)
                .setTitle("Histórico de versões")
                .setView(sv)
                .setPositiveButton("Fechar", null)
                .show();
    }

    // ------------------------------------------- previa web + console (1.4.1)
    /** Ponte do console da previa: a pagina local manda log/erro pra ca. */
    private class PreviewConsoleBridge {
        @JavascriptInterface
        public void onConsole(String type, String message) {
            String time = new java.text.SimpleDateFormat("HH:mm:ss",
                    Locale.getDefault()).format(new java.util.Date());
            previewConsole.add(PreviewTools.formatConsoleEntry(
                    type, message, time));
            if (previewConsole.size() > 300) {
                previewConsole.remove(0);
            }
            if (PreviewTools.isErrorType(type)) {
                previewConsoleErrors++;
            }
            ui.post(() -> {
                if (previewConsoleView != null) {
                    previewConsoleView.setText(
                            String.join("\n", previewConsole));
                    scrollToBottom(previewConsoleView);
                }
                if (previewConsoleBtn != null) {
                    previewConsoleBtn.setText(previewConsoleErrors > 0
                            ? "Console (" + previewConsoleErrors
                                    + " erro(s))"
                            : "Console");
                }
            });
        }
    }

    private TextView previewConsoleView;
    private Button previewConsoleBtn;

    /**
     * Previa de HTML local com console de erros embutido. O script do
     * console so entra nesta pagina local; navegar pra site externo
     * e bloqueado aqui dentro.
     */
    private void showWebPreview(String title, String html, File baseDir) {
        previewConsole.clear();
        previewConsoleErrors = 0;
        LinearLayout root = col();
        WebView web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(new PreviewConsoleBridge(),
                "AndroidConsole");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view,
                    WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith("file://")
                        || url.startsWith("about:")
                        || url.startsWith("data:")) {
                    return false;
                }
                toast("Site externo não abre na prévia local: " + url);
                return true;
            }
        });
        String base = baseDir != null
                ? "file://" + baseDir.getAbsolutePath() + "/" : null;
        web.loadDataWithBaseURL(base, PreviewTools.injectConsole(html),
                "text/html", "utf-8", null);
        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout consoleBox = col();
        consoleBox.setBackgroundColor(Color.parseColor("#111111"));
        consoleBox.setVisibility(View.GONE);
        ScrollView consoleScroll = new ScrollView(this);
        previewConsoleView = tv("", 12, TEXT, false);
        previewConsoleView.setTypeface(Typeface.MONOSPACE);
        previewConsoleView.setPadding(dp(12), dp(8), dp(12), dp(8));
        previewConsoleView.setTextIsSelectable(true);
        consoleScroll.addView(previewConsoleView);
        consoleBox.addView(consoleScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(160)));
        LinearLayout consoleActions = row();
        consoleActions.setPadding(dp(8), dp(4), dp(8), dp(8));
        consoleActions.addView(btn("Limpar", v -> {
            previewConsole.clear();
            previewConsoleErrors = 0;
            if (previewConsoleView != null) {
                previewConsoleView.setText("");
            }
            if (previewConsoleBtn != null) {
                previewConsoleBtn.setText("Console");
            }
        }), gitBtnLp());
        consoleActions.addView(btn("Copiar console", v -> {
            ClipboardManager cm = (ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("console",
                        String.join("\n", previewConsole)));
                toast("Console copiado.");
            }
        }), gitBtnLp());
        consoleBox.addView(consoleActions);
        root.addView(consoleBox);

        LinearLayout bar = row();
        bar.setPadding(dp(8), dp(4), dp(8), dp(8));
        previewConsoleBtn = btn("Console", v -> consoleBox.setVisibility(
                consoleBox.getVisibility() == View.VISIBLE
                        ? View.GONE : View.VISIBLE));
        bar.addView(previewConsoleBtn, gitBtnLp());
        bar.addView(btn("Recarregar", v -> {
            previewConsole.clear();
            previewConsoleErrors = 0;
            if (previewConsoleView != null) {
                previewConsoleView.setText("");
            }
            web.loadDataWithBaseURL(base,
                    PreviewTools.injectConsole(html),
                    "text/html", "utf-8", null);
        }), gitBtnLp());
        root.addView(bar);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Prévia: " + title)
                .setView(root)
                .setPositiveButton("Fechar", null)
                .create();
        dialog.setOnDismissListener(d -> {
            previewConsoleView = null;
            previewConsoleBtn = null;
            web.destroy();
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (int) (getResources().getDisplayMetrics()
                            .heightPixels * 0.92));
        }
    }

    /** Diagrama Mermaid desenhado offline (subconjunto leve). */
    private void showMermaidPreview(String title, String source) {
        WebView web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(false);
        web.loadDataWithBaseURL(null,
                PreviewTools.renderMermaidHtml(source),
                "text/html", "utf-8", null);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Diagrama: " + title)
                .setView(web)
                .setPositiveButton("Fechar", null)
                .create();
        dialog.setOnDismissListener(d -> web.destroy());
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (int) (getResources().getDisplayMetrics()
                            .heightPixels * 0.85));
        }
    }

    // ------------------------------------------------------------------- rodar
    private void runCurrent() {
        if (activeDoc == null) return;
        syncDocFromEditor();
        if (activeDoc.dirty) saveDoc(activeDoc, false);
        String name = activeDoc.name.toLowerCase();
        if (name.endsWith(".html") || name.endsWith(".htm")) {
            showWebPreview(activeDoc.name, activeDoc.text,
                    activeDoc.file != null
                            ? activeDoc.file.getParentFile() : workspace);
        } else if (PreviewTools.isMermaidFile(name)) {
            showMermaidPreview(activeDoc.name, activeDoc.text);
        } else if (name.endsWith(".md")
                && !PreviewTools.extractMermaidBlocks(
                        activeDoc.text).isEmpty()) {
            showMermaidPreview(activeDoc.name,
                    PreviewTools.extractMermaidBlocks(
                            activeDoc.text).get(0));
        } else if (name.endsWith(".sh")) {
            panelVisible = true;
            panelTab = "terminal";
            ensureShell();
            buildUi();
            sendTermCmd("sh '" + activeDoc.name + "'");
        } else if (name.endsWith(".py") || name.endsWith(".js")) {
            String runner = name.endsWith(".py") ? "python3" : "node";
            String cmd = "cd '" + workspace.getAbsolutePath() + "' && "
                    + runner + " '" + activeDoc.name + "'";
            panelVisible = true;
            panelTab = "saída";
            buildUi();
            if (termuxInstalled()) {
                log("Rodando via Termux: " + cmd);
                log(termuxSend(cmd));
            } else {
                log("Para rodar " + activeDoc.name + " precisa do Termux com "
                        + runner + " instalado (o sh interno não tem "
                        + runner + ").");
                termuxInstructions();
            }
        } else if (name.endsWith(".apk") && activeDoc.file != null) {
            installApk(activeDoc.file);
        } else {
            panelVisible = true;
            panelTab = "saída";
            buildUi();
            log("Sem executor para " + activeDoc.name
                    + ". Suportado: .html (prévia), .sh (terminal interno), "
                    + ".py/.js (Termux).");
            toast("Sem executor para este tipo de arquivo.");
        }
    }

    private void installApk(File apk) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(FileShareProvider.uriFor(apk),
                    "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("Não consegui abrir o instalador: " + e.getMessage());
            log("Instalar APK falhou: " + e.getMessage()
                    + " (confira a permissão de instalar apps).");
        }
    }

    // ------------------------------------------------------- paleta/permissões
    private void commandPalette() {
        List<String[]> commands = new ArrayList<>();
        commands.add(new String[]{"Salvar arquivo", "save"});
        commands.add(new String[]{"Executar arquivo atual", "run"});
        commands.add(new String[]{"Novo arquivo", "newfile"});
        commands.add(new String[]{"Nova pasta", "newfolder"});
        commands.add(new String[]{"Abrir arquivo do celular", "open"});
        commands.add(new String[]{"Buscar no arquivo", "find"});
        commands.add(new String[]{"Buscar no workspace", "search"});
        commands.add(new String[]{"Desfazer", "undo"});
        commands.add(new String[]{"Refazer", "redo"});
        commands.add(new String[]{"Terminal", "terminal"});
        commands.add(new String[]{"Copiloto MK", "copiloto"});
        commands.add(new String[]{"Agent Skills", "skills"});
        commands.add(new String[]{"Importar skill (.md/.zip)", "importskill"});
        commands.add(new String[]{"Importar arquivo (qualquer tipo)", "importfile"});
        commands.add(new String[]{"Nova skill", "newskill"});
        commands.add(new String[]{"Completar agora (IA)", "complete"});
        commands.add(new String[]{"Instrução inline da IA", "inline"});
        commands.add(new String[]{"Configurações", "settings"});
        commands.add(new String[]{"Permissões", "permissions"});
        commands.add(new String[]{"Instruções do Termux", "termux"});
        commands.add(new String[]{"Compilar APK", "compile"});
        commands.add(new String[]{"Git (versões do projeto)", "git"});
        commands.add(new String[]{"Novo projeto Android", "template"});
        commands.add(new String[]{"Sobre e limites", "about"});

        LinearLayout root = col();
        root.setPadding(dp(16), dp(8), dp(16), dp(8));
        EditText filter = dialogInput("Digite um comando...", "");
        root.addView(filter);
        ListView list = new ListView(this);
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(320)));
        List<String[]> shown = new ArrayList<>(commands);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1);
        Runnable refill = () -> {
            adapter.clear();
            for (String[] c : shown) adapter.add(c[0]);
            adapter.notifyDataSetChanged();
        };
        list.setAdapter(adapter);
        refill.run();
        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                shown.clear();
                String q = s.toString().toLowerCase();
                for (String[] c : commands) {
                    if (c[0].toLowerCase().contains(q)) shown.add(c);
                }
                refill.run();
            }
        });
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Paleta de comandos").setView(root).create();
        list.setOnItemClickListener((parent, view, pos, id) -> {
            dialog.dismiss();
            runCommand(shown.get(pos)[1]);
        });
        dialog.show();
    }

    private void runCommand(String cmd) {
        switch (cmd) {
            case "save": if (activeDoc != null) saveDoc(activeDoc, true); break;
            case "run": runCurrent(); break;
            case "newfile": newFileDialog(workspace); break;
            case "newfolder": newFolderDialog(workspace); break;
            case "open": pickFileSaf(); break;
            case "find": findVisible = true; buildUi(); break;
            case "search": sidebarVisible = true; sidebarMode = "search"; buildUi(); break;
            case "undo": undo(); break;
            case "redo": redo(); break;
            case "terminal":
                panelVisible = true; panelTab = "terminal"; ensureShell(); buildUi();
                break;
            case "copiloto":
                if (landscape()) aiRightVisible = true;
                else { panelVisible = true; panelTab = "copiloto"; }
                buildUi();
                break;
            case "skills":
                sidebarVisible = true; sidebarMode = "skills"; loadSkills();
                buildUi();
                break;
            case "importskill": importSkillSaf(); break;
            case "importfile": case "importzip": pickAnyFile(); break;
            case "newskill": skillEditDialog(null); break;
            case "complete": requestCompletion(true); break;
            case "inline": inlineInstruction(); break;
            case "settings":
                sidebarVisible = true; sidebarMode = "settings"; buildUi(); break;
            case "permissions": showPermissions(); break;
            case "termux": termuxInstructions(); break;
            case "compile":
                panelVisible = true; panelTab = "build"; panelExpanded = true;
                buildUi();
                break;
            case "template": newAndroidProjectDialog(); break;
            case "git": openArea("git"); break;
            case "about": showAbout(); break;
        }
    }

    // ------------------------------------------------- permissões (estado real)
    private boolean notifGranted() {
        NotificationManager nm = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);
        boolean enabled = nm != null && nm.areNotificationsEnabled();
        boolean runtime = Build.VERSION.SDK_INT < 33
                || checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        == PackageManager.PERMISSION_GRANTED;
        return enabled && runtime;
    }

    private boolean allFilesGranted() {
        return Build.VERSION.SDK_INT >= 30
                && Environment.isExternalStorageManager();
    }

    private boolean termuxPermissionGranted() {
        return termuxInstalled()
                && checkSelfPermission("com.termux.permission.RUN_COMMAND")
                        == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Diálogo de permissões que re-checa o estado REAL toda vez que é
     * mostrado, ao voltar dos Ajustes (onResume) e no botão Atualizar.
     */
    private void showPermissions() {
        ScrollView sv = new ScrollView(this);
        LinearLayout root = col();
        root.setPadding(dp(16), dp(8), dp(16), dp(16));
        sv.addView(root);

        Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            root.removeAllViews();
            root.addView(tv("Uma IDE precisa de poucas permissões. Este app NÃO "
                    + "pede câmera, microfone, localização nem contatos (o "
                    + "VS Code no PC também não precisa). O app funciona com "
                    + "permissões negadas, só com menos recursos.", 13, TEXT, false));

            root.addView(permRow("Internet",
                    "Para o Copiloto MK falar com a IA. Já vem concedida.",
                    true, "Concedida", null));

            boolean notif = notifGranted();
            root.addView(permRow("Notificações",
                    "Avisar quando a IA terminar uma tarefa longa.",
                    notif, notif ? "Concedida" : "Pedir", notif ? null : v -> {
                        if (Build.VERSION.SDK_INT >= 33) {
                            requestPermissions(new String[]{
                                    "android.permission.POST_NOTIFICATIONS"},
                                    REQ_NOTIF);
                            // Re-checa logo depois da resposta do usuário.
                            ui.postDelayed(refresh[0], 800);
                        }
                    }));

            boolean allFiles = allFilesGranted();
            root.addView(permRow("Acesso a todos os arquivos",
                    "Guardar o workspace em Documentos/CodeMobileMK (visível "
                            + "no gerenciador e acessível pelo Termux). Sem "
                            + "isso, fica na pasta privada do app.\nWorkspace "
                            + "atual: " + workspace.getAbsolutePath(),
                    allFiles, allFiles ? "Concedida" : "Abrir ajustes",
                    allFiles ? null : v -> {
                        try {
                            Intent i = new Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        } catch (Exception e) {
                            toast("Abra Ajustes > Apps > Code Mobile MK > Permissões.");
                        }
                    }));

            boolean canInstall = getPackageManager().canRequestPackageInstalls();
            root.addView(permRow("Instalar aplicativos",
                    "Instalar APKs que você compilar aqui no app.",
                    canInstall, canInstall ? "Concedida" : "Abrir ajustes",
                    canInstall ? null : v -> {
                        try {
                            Intent i = new Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        } catch (Exception e) {
                            toast("Abra Ajustes > Apps > Acesso especial > Instalar apps.");
                        }
                    }));

            boolean termuxOk = termuxPermissionGranted();
            String termuxStatus = !termuxInstalled() ? "Termux não instalado"
                    : termuxOk ? "Concedida" : "Pedir permissão";
            root.addView(permRow("Executar comandos no Termux",
                    "Rodar Python/Node/git e compilar APK no Termux real. "
                            + "Toque em Pedir permissão e aceite o pedido do "
                            + "Android; o tutorial abaixo ativa o lado do "
                            + "Termux (allow-external-apps=true).",
                    termuxOk, termuxStatus, v -> {
                        if (termuxInstalled()) {
                            requestTermuxPermission(msg -> {
                                toast(msg);
                                refresh[0].run();
                            });
                        } else {
                            termuxInstructions();
                        }
                    }));
            if (termuxInstalled()) {
                boolean overlay = termuxOverlayGranted();
                root.addView(permRow(
                        "Termux sobre outros apps",
                        "Permissão DO TERMUX (não deste app): sem ela o "
                                + "Android bloqueia o Termux de trabalhar "
                                + "em segundo plano e a caça/compilação "
                                + "não volta. Ative \"Aparecer sobre "
                                + "outros apps\" para o Termux.",
                        overlay, overlay ? "Concedida" : "Abrir permissão",
                        overlay ? null : v -> openTermuxOverlaySettings()));
                root.addView(permRow(
                        "Bateria do Termux sem restrição",
                        "Para a MIUI não matar o Termux no meio da caça "
                                + "ou da compilação: Bateria > Sem "
                                + "restrições para o Termux.",
                        false, "Abrir ajustes",
                        v -> openTermuxBatterySettings()));
            }
            if (termuxInstalled() && !termuxOk) {
                root.addView(fullBtn("Abrir tutorial do Termux",
                        v -> termuxInstructions()));
            }

            LinearLayout actions = row();
            actions.setPadding(0, dp(16), 0, 0);
            actions.addView(accentBtn("Atualizar", v -> {
                maybeMigrateWorkspace();
                refresh[0].run();
                toast("Permissões atualizadas.");
            }), new LinearLayout.LayoutParams(0, dp(48), 1));
            root.addView(actions);
        };
        refresh[0].run();
        permissionsRefresh = refresh[0];
        permissionsDialog = new AlertDialog.Builder(this)
                .setTitle("Permissões")
                .setView(sv)
                .setPositiveButton("Fechar", null)
                .setOnDismissListener(d -> {
                    permissionsDialog = null;
                    permissionsRefresh = null;
                })
                .show();
    }

    private boolean accessibilityActive() {
        return TestAccessibilityService.instance != null;
    }

    /** Abre os Ajustes de acessibilidade (botao fica em Configuracoes). */
    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception e) {
            toast("Abra Ajustes > Acessibilidade > Apps instalados > "
                    + "Code Mobile MK.");
        }
    }

    private View permRow(String title, String desc, boolean granted,
                         String action, View.OnClickListener click) {
        LinearLayout r = col();
        r.setPadding(0, dp(12), 0, 0);
        LinearLayout head = row();
        head.addView(tv(title, 14, Color.WHITE, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (granted) {
            TextView ok = tv(action, 13, GREEN, true);
            ok.setPadding(dp(8), dp(4), dp(8), dp(4));
            head.addView(ok);
        } else if (click != null) {
            head.addView(btn(action, click),
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        } else {
            head.addView(tv(action, 12, RED, false));
        }
        r.addView(head);
        r.addView(tv(desc, 12, MUTED, false));
        return r;
    }

    /** Caixa de comando com botão Copiar próprio (um por comando). */
    private View commandCopyRow(String command) {
        LinearLayout box = row();
        box.setBackgroundColor(BG);
        box.setPadding(dp(12), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(8);
        box.setLayoutParams(lp);
        TextView cmd = tv(command, 12, Color.parseColor("#9CDCFE"), false);
        cmd.setTypeface(Typeface.MONOSPACE);
        cmd.setTextIsSelectable(true);
        box.addView(cmd, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button copy = btn("Copiar", null);
        copy.setContentDescription("Copiar comando: " + command);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("comando", command));
            }
            copy.setText("Copiado");
            toast("Comando copiado. Cole no Termux.");
            ui.postDelayed(() -> copy.setText("Copiar"), 2000);
        });
        box.addView(copy, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        return box;
    }

    private TextView stepLabel(String text) {
        TextView t = tv(text, 14, Color.WHITE, true);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    /** Tutorial do Termux passo a passo, um botão Copiar para cada comando. */
    private void termuxInstructions() {
        ScrollView sv = new ScrollView(this);
        LinearLayout root = col();
        root.setPadding(dp(16), dp(8), dp(16), dp(16));
        sv.addView(root);

        root.addView(tv("O terminal interno roda o sh do Android (bom para ls, "
                + "cd e scripts .sh). Para Python, Node, git e compilar APK, "
                + "o app usa o Termux de verdade. Ative a ponte assim:",
                13, TEXT, false));
        TextView status = tv("Status agora: " + (!termuxInstalled()
                ? "Termux não instalado."
                : termuxPermissionGranted()
                        ? "Termux instalado e permissão concedida."
                        : "Termux instalado, ponte ainda não ativada."),
                13, termuxPermissionGranted() ? GREEN : MUTED, true);
        status.setPadding(0, dp(8), 0, 0);
        root.addView(status);

        root.addView(stepLabel("Passo 1 — Abra o Termux"));
        root.addView(tv(termuxInstalled()
                ? "Toque no botão abaixo para abrir o Termux."
                : "Instale o Termux (versão do F-Droid ou do GitHub; a da "
                        + "Play Store é antiga) e depois volte aqui.",
                13, TEXT, false));
        if (termuxInstalled()) {
            root.addView(fullBtn("Abrir o Termux", v -> {
                Intent i = getPackageManager()
                        .getLaunchIntentForPackage("com.termux");
                if (i != null) startActivity(i);
                else toast("Não consegui abrir o Termux.");
            }));
        }

        root.addView(stepLabel("Passo 2 — Cole este comando no Termux"));
        root.addView(tv("Copie, cole no Termux e aperte Enter:", 13, TEXT, false));
        root.addView(commandCopyRow("mkdir -p ~/.termux"));

        root.addView(stepLabel("Passo 3 — Cole este outro comando"));
        root.addView(tv("Copie, cole no Termux e aperte Enter:", 13, TEXT, false));
        root.addView(commandCopyRow(
                "echo \"allow-external-apps=true\" >> ~/.termux/termux.properties"));

        root.addView(stepLabel("Passo 4 — Feche e reabra o Termux por completo"));
        root.addView(tv("Saia do Termux de verdade (feche nos aplicativos "
                + "recentes) e abra de novo, para ele ler a configuração nova.",
                13, TEXT, false));

        root.addView(stepLabel("Passo 5 — Deixe o Termux aparecer sobre outros apps"));
        root.addView(tv("Sem isso o Android bloqueia o Termux de trabalhar "
                + "em segundo plano: a caça e a compilação não voltam e "
                + "aparece o aviso em inglês \"Display over other apps\". "
                + "Toque no botão e ative \"Aparecer sobre outros apps\" "
                + "para o Termux.", 13, TEXT, false));
        if (termuxInstalled()) {
            root.addView(fullBtn("Permitir Termux sobre outros apps",
                    v -> openTermuxOverlaySettings()));
        }

        root.addView(stepLabel("Passo 6 — Bateria do Termux sem restrição"));
        root.addView(tv("Para a MIUI não matar o Termux no meio do "
                + "trabalho: toque no botão e deixe a bateria do Termux "
                + "em \"Sem restrições\".", 13, TEXT, false));
        if (termuxInstalled()) {
            root.addView(fullBtn("Bateria do Termux sem restrição",
                    v -> openTermuxBatterySettings()));
        }

        root.addView(stepLabel("Passo 7 — Volte aqui e teste a ponte"));
        root.addView(tv("O teste roda de verdade no Termux (em segundo "
                + "plano, sem sair deste app) e confere o resultado. Na "
                + "primeira vez o Android pede a permissão \"Executar "
                + "comandos no Termux\": aceite.", 13, TEXT, false));
        TextView result = tv("", 13, MUTED, false);
        result.setPadding(0, dp(8), 0, 0);
        root.addView(fullBtn("Testar ponte com o Termux", v -> {
            if (!termuxInstalled()) {
                result.setTextColor(RED);
                result.setText("Falhou no Passo 1: o Termux não está "
                        + "instalado.");
                return;
            }
            result.setTextColor(MUTED);
            result.setText("Testando a ponte de verdade (até 30s)...");
            File marker = new File(internalDir(), ".ponte-resultado.txt");
            File markerFb = new File("/sdcard/Download",
                    ".CodeMobileMK-ponte.txt");
            marker.delete();
            markerFb.delete();
            String cmd = "echo ponte-ok > " + shellQuote(marker.getAbsolutePath())
                    + "; cp " + shellQuote(marker.getAbsolutePath())
                    + " /sdcard/Download/.CodeMobileMK-ponte.txt 2>/dev/null; "
                    + "echo ponte-ok";
            boolean[] answered = {false};
            termuxSend(cmd, msg -> {
                if (!msg.startsWith("Comando enviado")) {
                    answered[0] = true;
                    ui.post(() -> {
                        result.setTextColor(RED);
                        result.setText("Falhou ao enviar: " + msg);
                    });
                    return;
                }
                new Thread(() -> {
                    long deadline = System.currentTimeMillis() + 30_000;
                    boolean ok = false;
                    while (System.currentTimeMillis() < deadline) {
                        for (File cand : new File[]{marker, markerFb}) {
                            try {
                                if (cand.exists()
                                        && readText(cand).contains("ponte-ok")) {
                                    ok = true;
                                    break;
                                }
                            } catch (Exception ignored) { }
                        }
                        if (ok) break;
                        try { Thread.sleep(700); }
                        catch (Exception ignored) { }
                    }
                    final boolean success = ok;
                    marker.delete();
                    markerFb.delete();
                    ui.post(() -> {
                        result.setTextColor(success ? GREEN : RED);
                        result.setText(success
                                ? "Funcionou de verdade: o Termux rodou "
                                        + "em segundo plano e devolveu "
                                        + "\"ponte-ok\". A caça e a "
                                        + "compilação vão funcionar."
                                : "O comando foi enviado, mas o Termux "
                                        + "não respondeu em 30s. Confira "
                                        + "nesta ordem: 1) Passo 5 "
                                        + "(Termux sobre outros apps), "
                                        + "2) Passo 6 (bateria sem "
                                        + "restrição), 3) Passos 2-4 "
                                        + "(allow-external-apps=true e "
                                        + "reabrir o Termux), 4) no "
                                        + "Termux rode termux-setup-storage.");
                        status.setTextColor(termuxPermissionGranted()
                                ? GREEN : MUTED);
                        status.setText("Status agora: "
                                + (termuxPermissionGranted()
                                        ? "Termux instalado e permissão concedida."
                                        : "Termux instalado, ponte ainda não ativada."));
                    });
                }).start();
            });
            ui.postDelayed(() -> {
                if (!answered[0]
                        && !termuxPermissionGranted()) {
                    result.setTextColor(MUTED);
                    result.setText("Aceite a permissão \"Executar comandos "
                            + "no Termux\" no pedido do Android; o teste "
                            + "roda sozinho em seguida.");
                }
            }, 600);
        }));
        root.addView(result);

        new AlertDialog.Builder(this).setTitle("Ponte com o Termux")
                .setView(sv)
                .setPositiveButton("Fechar", null).show();
    }

    private void showAbout() {
        String msg = "Code Mobile MK " + appVersionLabel() + "\n\n"
                + "IDE nativa para Android inspirada no VS Code. Não e o VS Code "
                + "oficial da Microsoft (ele e um programa de PC) e não tem a "
                + "loja de extensoes dele.\n\n"
                + "O Copiloto MK imita o GitHub Copilot (completação inline, "
                + "modos Perguntar/Editar/Agente, ações rápidas), mas usa a sua "
                + "própria chave de IA (Gemini/OpenRouter/OpenAI-compatível). Ele "
                + "não se conecta a uma assinatura oficial do GitHub Copilot.\n\n"
                + "Novidade da 1.1.0: Agent Skills (ícone de brilhos na "
                + "barra lateral) - biblioteca de skills, skills do "
                + "workspace, importar .md/.zip e criar as suas; as ativas "
                + "entram nas instruções do Copiloto. Barra de status com "
                + "estado da API e tokens da sessão.\n\n"
                + "Etapas:\n"
                + "1. IDE base + terminal + Copiloto + Agent Skills (esta versão)\n"
                + "2. Git + autocomplete inteligente\n"
                + "3. Temas, snippets e mais linguagens\n\n"
                + "Workspace: " + workspace.getAbsolutePath()
                + "\n" + screenInfo();
        new AlertDialog.Builder(this).setTitle("Sobre")
                .setMessage(msg)
                .setPositiveButton("Fechar", null).show();
    }

    // ---------------------------------------------------------- agent skills
    private File importedSkillsDir() {
        File d = new File(getFilesDir(), "skills-importadas");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private void loadSkills() {
        skills.clear();
        skills.addAll(Skills.loadAll(this, workspace, importedSkillsDir()));
        if (!prefs.getBoolean("skillsInit", false)) {
            Set<String> def = new HashSet<>(Arrays.asList(Skills.DEFAULT_ACTIVE));
            prefs.edit().putBoolean("skillsInit", true)
                    .putStringSet("activeSkills", def).apply();
            // Abre expandido onde estao as skills ativas de fabrica.
            for (Skills.Skill sk : skills) {
                if (def.contains(sk.id)) expandedSkillCats.add(sk.category);
            }
        }
    }

    private Set<String> activeSkillIds() {
        Set<String> set = prefs.getStringSet("activeSkills", null);
        return set == null ? new HashSet<>() : new HashSet<>(set);
    }

    private boolean isSkillActive(Skills.Skill sk) {
        return activeSkillIds().contains(sk.id);
    }

    private void setSkillActive(Skills.Skill sk, boolean on) {
        Set<String> set = activeSkillIds();
        if (on) set.add(sk.id); else set.remove(sk.id);
        prefs.edit().putStringSet("activeSkills", set).apply();
        updateChips();
        refreshStatus();
    }

    private List<Skills.Skill> activeSkills() {
        Set<String> ids = activeSkillIds();
        List<Skills.Skill> out = new ArrayList<>();
        for (Skills.Skill sk : skills) if (ids.contains(sk.id)) out.add(sk);
        return out;
    }

    private int activeSkillsTokens() {
        int total = 0;
        for (Skills.Skill sk : activeSkills()) total += sk.tokenEstimate();
        return total;
    }

    /** Provedor atual e a MK IA local (prompt enxuto, 1.4.11). */
    private boolean isMkIaProvider() {
        return AiEngine.PROVIDER_MKIA.equals(currentProvider());
    }

    /** Ultimo pedido do usuario (p/ escolher skill relevante). */
    private String lastUserRequestText() {
        for (int i = aiHistory.size() - 1; i >= 0; i--) {
            if ("user".equals(aiHistory.get(i)[0])
                    && !aiHistory.get(i)[1].startsWith("Resultados")) {
                return aiHistory.get(i)[1];
            }
        }
        return "";
    }

    /** Bloco de instrucoes das skills ativas para o prompt do Copiloto. */
    private String skillsPromptBlock() {
        return skillsPromptBlock(lastUserRequestText());
    }

    private String skillsPromptBlock(String request) {
        List<Skills.Skill> act = activeSkills();
        if (act.isEmpty()) return "";
        // 1.4.11: MK IA local tem contexto pequeno (6144/8192) e
        // le devagar: so as skills relevantes, resumidas. As
        // outras IAs seguem recebendo todas inteiras.
        if (isMkIaProvider()) {
            List<String[]> slim = new ArrayList<>();
            for (Skills.Skill sk : act) {
                slim.add(new String[]{sk.name, sk.description,
                        sk.keywords, sk.body});
            }
            return MkIaPrompt.slimSkillsBlock(slim, request);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("\n=== AGENT SKILLS ATIVAS (siga estas instrucoes) ===\n");
        for (Skills.Skill sk : act) {
            sb.append("\n--- SKILL: ").append(sk.name)
                    .append(" (").append(sk.category).append(") ---\n")
                    .append(sk.body.trim()).append("\n--- FIM DA SKILL ")
                    .append(sk.name).append(" ---\n");
        }
        sb.append("\n=== FIM DAS SKILLS ===\n");
        return sb.toString();
    }

    private View buildSkillsSidebar() {
        LinearLayout root = col();
        root.setBackgroundColor(Color.parseColor("#1B2432"));

        // Cabecalho: SKILLS + atualizar
        LinearLayout header = row();
        header.setPadding(dp(16), dp(12), dp(8), dp(4));
        header.addView(tv("SKILLS", 20, Color.WHITE, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(iconBtn(R.drawable.ic_refresh, "Atualizar skills", v -> {
            loadSkills();
            fillSidebar();
            toast("Skills atualizadas: " + skills.size() + " no total.");
        }));
        root.addView(header);

        int activeCount = activeSkills().size();
        LinearLayout sub = row();
        sub.setPadding(dp(16), 0, dp(16), dp(8));
        TextView subTitle = tv("AGENT SKILLS", 13, Color.parseColor("#8AB4F8"), true);
        sub.addView(subTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView badge = tv(activeCount + " ativas de " + skills.size(), 12,
                Color.WHITE, true);
        badge.setBackgroundColor(ACCENT);
        badge.setPadding(dp(8), dp(4), dp(8), dp(4));
        sub.addView(badge);
        root.addView(sub);

        int tokens = activeSkillsTokens();
        TextView tokenLine = tv("Skills ativas: ~" + formatTokens(tokens)
                + " tokens em cada mensagem ao Copiloto.", 12,
                tokens > 8000 ? RED : MUTED, false);
        tokenLine.setPadding(dp(16), 0, dp(16), dp(8));
        root.addView(tokenLine);
        if (tokens > 8000) {
            TextView warn = tv("Aviso: muitas skills ativas gastam sua cota "
                    + "rápido. Desative as que não estiver usando.", 12, RED, false);
            warn.setPadding(dp(16), 0, dp(16), dp(8));
            root.addView(warn);
        }

        // Busca + importar + nova
        LinearLayout searchRow = row();
        searchRow.setPadding(dp(16), dp(4), dp(16), dp(4));
        EditText filter = new EditText(this);
        filter.setHint("Filtrar skills...");
        filter.setHintTextColor(MUTED);
        filter.setTextColor(TEXT);
        filter.setSingleLine(true);
        filter.setBackgroundColor(BG);
        filter.setPadding(dp(12), dp(8), dp(12), dp(8));
        filter.setText(skillFilter);
        filter.setSelection(filter.getText().length());
        searchRow.addView(filter, new LinearLayout.LayoutParams(0, dp(48), 1));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        searchRow.addView(gap);
        searchRow.addView(accentBtn("+ Importar", v -> importSkillSaf()),
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        root.addView(searchRow);

        LinearLayout newRow = row();
        newRow.setPadding(dp(16), dp(4), dp(16), dp(8));
        newRow.addView(btn("+ Nova skill", v -> skillEditDialog(null)),
                new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(newRow);

        // Lista por categoria
        ScrollView sv = new ScrollView(this);
        LinearLayout list = col();
        list.setPadding(dp(8), 0, dp(8), dp(24));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        fillSkillList(list);

        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                skillFilter = s.toString();
                fillSkillList(list);
            }
        });
        return root;
    }

    private void fillSkillList(LinearLayout list) {
        list.removeAllViews();
        boolean filtering = !skillFilter.trim().isEmpty();
        Map<String, List<Skills.Skill>> byCat = new LinkedHashMap<>();
        for (Skills.Skill sk : skills) {
            if (!Skills.matchesFilter(sk, skillFilter)) continue;
            List<Skills.Skill> l = byCat.get(sk.category);
            if (l == null) { l = new ArrayList<>(); byCat.put(sk.category, l); }
            l.add(sk);
        }
        if (byCat.isEmpty()) {
            TextView empty = tv("Nenhuma skill encontrada para \""
                    + skillFilter + "\".", 13, MUTED, false);
            empty.setPadding(dp(8), dp(16), dp(8), dp(16));
            list.addView(empty);
            return;
        }
        Set<String> activeIds = activeSkillIds();
        for (Map.Entry<String, List<Skills.Skill>> e : byCat.entrySet()) {
            String cat = e.getKey();
            List<Skills.Skill> items = e.getValue();
            int act = 0;
            for (Skills.Skill sk : items) if (activeIds.contains(sk.id)) act++;
            boolean expanded = filtering || expandedSkillCats.contains(cat);

            LinearLayout head = row();
            head.setMinimumHeight(dp(48));
            head.setPadding(dp(8), dp(4), dp(8), dp(4));
            head.addView(tv(expanded ? "▾" : "▸", 16, MUTED, true));
            TextView catName = tv("  " + cat, 14, Color.WHITE, true);
            catName.setSingleLine(true);
            head.addView(catName, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (act > 0) {
                TextView b = tv(act + " / " + items.size() + " ativas", 11,
                        Color.WHITE, true);
                b.setBackgroundColor(Color.parseColor("#2E7D32"));
                b.setPadding(dp(8), dp(4), dp(8), dp(4));
                head.addView(b);
                View g = new View(this);
                g.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
                head.addView(g);
            }
            head.addView(tv(String.valueOf(items.size()), 13, MUTED, true));
            head.setContentDescription("Categoria " + cat + ", "
                    + items.size() + " skills, " + act + " ativas");
            head.setOnClickListener(v -> {
                if (expandedSkillCats.contains(cat)) expandedSkillCats.remove(cat);
                else expandedSkillCats.add(cat);
                fillSkillList(list);
            });
            list.addView(head);

            if (!expanded) continue;
            for (Skills.Skill sk : items) {
                list.addView(skillCard(sk, activeIds.contains(sk.id), list));
            }
        }
    }

    private View skillCard(Skills.Skill sk, boolean active, LinearLayout list) {
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#232E42"));
        card.setPadding(dp(12), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        card.setLayoutParams(lp);

        LinearLayout top = row();
        TextView name = tv(sk.name, 14, Color.WHITE, true);
        name.setMaxLines(2);
        top.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch sw = new Switch(this);
        sw.setChecked(active);
        sw.setContentDescription((active ? "Desativar " : "Ativar ") + sk.name);
        sw.setOnCheckedChangeListener((b, checked) -> {
            setSkillActive(sk, checked);
            // Atualiza cabecalho/contadores sem perder a rolagem da busca.
            fillSidebar();
        });
        top.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        card.addView(top);

        LinearLayout meta = row();
        meta.setPadding(0, dp(4), 0, dp(4));
        TextView tag = tv(sk.source, 11, Color.WHITE, true);
        tag.setBackgroundColor(Skills.SRC_BIBLIOTECA.equals(sk.source)
                ? Color.parseColor("#AD1457")
                : Skills.SRC_WORKSPACE.equals(sk.source)
                        ? Color.parseColor("#6A4FA1")
                        : Color.parseColor("#00695C"));
        tag.setPadding(dp(8), dp(2), dp(8), dp(2));
        meta.addView(tag);
        TextView tok = tv("  ~" + formatTokens(sk.tokenEstimate()) + " tokens",
                11, MUTED, false);
        meta.addView(tok);
        card.addView(meta);

        TextView desc = tv(sk.description, 12, TEXT, false);
        desc.setMaxLines(2);
        desc.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(desc);

        card.setOnClickListener(v -> skillDetailDialog(sk));
        return card;
    }

    private String formatTokens(long tokens) {
        if (tokens >= 1000) {
            return String.format(java.util.Locale.US, "%.1fk", tokens / 1000.0);
        }
        return String.valueOf(tokens);
    }

    private void skillDetailDialog(Skills.Skill sk) {
        LinearLayout root = col();
        root.setPadding(dp(16), dp(8), dp(16), dp(8));
        TextView meta = tv(sk.category + "  ·  " + sk.source + "  ·  ~"
                + formatTokens(sk.tokenEstimate()) + " tokens por mensagem",
                12, MUTED, false);
        root.addView(meta);
        TextView desc = tv(sk.description, 13, TEXT, false);
        desc.setPadding(0, dp(8), 0, dp(8));
        root.addView(desc);

        ScrollView sv = new ScrollView(this);
        LinearLayout body = col();
        for (String line : sk.body.split("\n")) {
            String l = line.trim();
            if (l.isEmpty()) continue;
            TextView t;
            if (l.startsWith("#")) {
                t = tv(l.replaceAll("^#+\\s*", ""), 15, Color.WHITE, true);
                t.setPadding(0, dp(12), 0, dp(4));
            } else if (l.startsWith("- ") || l.startsWith("* ")) {
                t = tv("•  " + l.substring(2), 13, TEXT, false);
                t.setPadding(dp(8), dp(2), 0, dp(2));
            } else {
                t = tv(l, 13, TEXT, false);
                t.setPadding(0, dp(2), 0, dp(2));
            }
            t.setTextIsSelectable(true);
            body.addView(t);
        }
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(320)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(sk.name).setView(root).create();

        LinearLayout actions = row();
        actions.setPadding(0, dp(12), 0, 0);
        boolean active = isSkillActive(sk);
        actions.addView(accentBtn(active ? "Desativar" : "Ativar", v -> {
            setSkillActive(sk, !active);
            dialog.dismiss();
            fillSidebar();
        }), new LinearLayout.LayoutParams(0, dp(48), 1));
        View g1 = new View(this);
        g1.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(g1);
        actions.addView(btn("Compartilhar", v -> shareSkill(sk)),
                new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(actions);

        if (!Skills.SRC_BIBLIOTECA.equals(sk.source)) {
            LinearLayout actions2 = row();
            actions2.setPadding(0, dp(8), 0, 0);
            actions2.addView(btn("Editar", v -> {
                dialog.dismiss();
                skillEditDialog(sk);
            }), new LinearLayout.LayoutParams(0, dp(48), 1));
            if (Skills.SRC_IMPORTADA.equals(sk.source)) {
                View g2 = new View(this);
                g2.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
                actions2.addView(g2);
                actions2.addView(btn("Excluir", v -> {
                    new AlertDialog.Builder(this)
                            .setTitle("Excluir skill importada?")
                            .setMessage(sk.name)
                            .setPositiveButton("Excluir", (d, w) -> {
                                if (sk.file != null) sk.file.delete();
                                setSkillActive(sk, false);
                                loadSkills();
                                dialog.dismiss();
                                fillSidebar();
                                toast("Skill excluída.");
                            })
                            .setNegativeButton("Cancelar", null).show();
                }), new LinearLayout.LayoutParams(0, dp(48), 1));
            }
            root.addView(actions2);
        }
        dialog.show();
    }

    private void shareSkill(Skills.Skill sk) {
        try {
            File dir = new File(getCacheDir(), "skills");
            dir.mkdirs();
            File f = new File(dir, Skills.slugify(sk.name) + ".md");
            writeText(f, sk.toMarkdown());
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/markdown");
            i.putExtra(Intent.EXTRA_STREAM, FileShareProvider.uriFor(f));
            i.putExtra(Intent.EXTRA_SUBJECT, "Skill: " + sk.name);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Compartilhar skill"));
        } catch (Exception e) {
            toast("Não consegui compartilhar: " + e.getMessage());
        }
    }

    /** Criar (sk == null) ou editar skill do workspace/importada. */
    private void skillEditDialog(Skills.Skill sk) {
        ScrollView sv = new ScrollView(this);
        LinearLayout root = col();
        root.setPadding(dp(16), dp(8), dp(16), dp(8));
        EditText name = dialogInput("Nome da skill",
                sk == null ? "" : sk.name);
        root.addView(fieldLabel("Nome"));
        root.addView(name);
        EditText category = dialogInput("Categoria (ex.: GAMES)",
                sk == null ? "WORKSPACE" : sk.category);
        root.addView(fieldLabel("Categoria"));
        root.addView(category);
        EditText desc = dialogInput("Descrição curta",
                sk == null ? "" : sk.description);
        root.addView(fieldLabel("Descrição"));
        root.addView(desc);
        EditText keywords = dialogInput("Palavras-chave (separadas por espaço)",
                sk == null ? "" : sk.keywords);
        root.addView(fieldLabel("Palavras-chave (para sugestão automática)"));
        root.addView(keywords);
        EditText body = new EditText(this);
        body.setHint("Instruções que o Copiloto deve seguir...");
        body.setHintTextColor(MUTED);
        body.setTextColor(TEXT);
        body.setText(sk == null
                ? "# Minha skill\n\n## Instruções\n\n- \n" : sk.body);
        body.setGravity(Gravity.TOP | Gravity.START);
        body.setBackgroundColor(BG);
        body.setPadding(dp(12), dp(8), dp(12), dp(8));
        body.setMinLines(8);
        root.addView(fieldLabel("Instruções (Markdown)"));
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240)));
        sv.addView(root);

        new AlertDialog.Builder(this)
                .setTitle(sk == null ? "Nova skill" : "Editar skill")
                .setView(sv)
                .setPositiveButton("Salvar", (d, w) -> {
                    String n = name.getText().toString().trim();
                    String b = body.getText().toString().trim();
                    if (n.isEmpty() || b.isEmpty()) {
                        toast("Nome e instruções são obrigatórios.");
                        return;
                    }
                    Skills.Skill out = new Skills.Skill();
                    out.name = n;
                    out.category = category.getText().toString().trim()
                            .toUpperCase();
                    if (out.category.isEmpty()) out.category = "WORKSPACE";
                    out.description = desc.getText().toString().trim();
                    out.keywords = keywords.getText().toString().trim();
                    out.body = b;
                    File target;
                    if (sk != null && sk.file != null) {
                        target = sk.file; // edita no lugar (workspace/importada)
                    } else {
                        File dir = new File(workspace,
                                ".code-mobile/skills/" + Skills.slugify(n));
                        target = new File(dir, "SKILL.md");
                    }
                    if (writeText(target, out.toMarkdown())) {
                        loadSkills();
                        sidebarVisible = true;
                        sidebarMode = "skills";
                        expandedSkillCats.add(out.category);
                        buildUi();
                        toast("Skill salva: " + n);
                    } else {
                        toast("Não consegui salvar a skill.");
                    }
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void importSkillSaf() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "text/markdown", "text/plain", "application/zip",
                "application/octet-stream", "*/*"});
        try {
            startActivityForResult(i, REQ_IMPORT_SKILL);
        } catch (Exception e) {
            toast("Nenhum seletor de arquivos disponível.");
        }
    }

    /** Importa .md/.txt (uma skill) ou .zip (várias, pastas com SKILL.md). */
    private void importSkillFromUri(Uri uri) {
        String display = queryDisplayName(uri);
        new Thread(() -> {
            int imported = 0, skipped = 0;
            String error = null;
            try {
                byte[] data;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    data = readAllLimited(in, 10 * 1024 * 1024);
                }
                if (data == null) throw new Exception("arquivo maior que 10 MB");
                boolean isZip = display.toLowerCase().endsWith(".zip")
                        || (data.length > 4 && data[0] == 'P' && data[1] == 'K');
                if (isZip) {
                    ZipInputStream zin = new ZipInputStream(
                            new java.io.ByteArrayInputStream(data));
                    ZipEntry entry;
                    int count = 0;
                    while ((entry = zin.getNextEntry()) != null) {
                        if (++count > 300) { skipped++; continue; }
                        String en = entry.getName();
                        String lower = en.toLowerCase();
                        if (entry.isDirectory()
                                || !(lower.endsWith(".md") || lower.endsWith(".txt"))) {
                            continue;
                        }
                        byte[] content = readAllLimited(zin, 256 * 1024);
                        if (content == null) { skipped++; continue; }
                        String base = en.substring(en.lastIndexOf('/') + 1);
                        // Pasta da skill vira nome quando o arquivo e SKILL.md.
                        if ("SKILL.md".equalsIgnoreCase(base)) {
                            String[] parts = en.split("/");
                            if (parts.length >= 2) base = parts[parts.length - 2] + ".md";
                        }
                        if (saveImportedSkill(base,
                                new String(content, StandardCharsets.UTF_8))) {
                            imported++;
                        } else skipped++;
                    }
                    zin.close();
                } else {
                    if (data.length > 256 * 1024) {
                        throw new Exception("skill maior que 256 KB");
                    }
                    String name = display.toLowerCase().endsWith(".md")
                            || display.toLowerCase().endsWith(".txt")
                            ? display : display + ".md";
                    if (saveImportedSkill(name,
                            new String(data, StandardCharsets.UTF_8))) {
                        imported = 1;
                    } else skipped = 1;
                }
            } catch (Exception e) {
                error = e.getMessage();
            }
            final int imp = imported, skp = skipped;
            final String err = error;
            ui.post(() -> {
                loadSkills();
                sidebarVisible = true;
                sidebarMode = "skills";
                buildUi();
                if (err != null) {
                    toast("Importação falhou: " + err);
                } else {
                    toast("Skills importadas: " + imp
                            + (skp > 0 ? " · ignoradas: " + skp : ""));
                    log("Importação de skills: " + imp + " importadas, "
                            + skp + " ignoradas (" + display + ").");
                }
            });
        }).start();
    }

    private boolean saveImportedSkill(String fileName, String content) {
        if (content == null || content.trim().isEmpty()) return false;
        String safe = Skills.slugify(fileName.replaceAll("(?i)\\.(md|txt)$", ""))
                + ".md";
        File dir = importedSkillsDir();
        File target = new File(dir, safe);
        int n = 2;
        while (target.exists()) {
            target = new File(dir, safe.replace(".md", "-" + n + ".md"));
            n++;
        }
        return writeText(target, content);
    }

    /** Le ate o limite; retorna null se passar. Nao fecha o stream. */
    private static byte[] readAllLimited(InputStream in, int limit)
            throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (out.size() + n > limit) {
                // Drena o restante da entrada para o zip continuar legivel.
                while (in.read(buf) > 0) { }
                return null;
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /**
     * Sugestao de skill (1.3.1): chip discreto de um toque no chat,
     * sem troca silenciosa em nenhuma autonomia. Heuristica simples:
     * palavras da mensagem + nome/extensao do arquivo aberto
     * (.html/.js com three, .py, build.gradle/Android etc. pontuam
     * pelo matchScore das keywords). Dispensada nao repete na sessao;
     * nao sugere se estourar o teto de ~8000 tokens de skills.
     */
    private void suggestSkillFor(String text) {
        String context = text == null ? "" : text;
        if (activeDoc != null && activeDoc.name != null) {
            context += " " + activeDoc.name.replace('.', ' ')
                    .replace('_', ' ').replace('-', ' ');
            String low = activeDoc.name.toLowerCase(Locale.ROOT);
            if (low.endsWith(".py")) context += " python termux";
            else if (low.endsWith(".html") || low.endsWith(".js")
                    || low.endsWith(".css")) {
                context += " web html javascript css";
                if (activeDoc.text != null && activeDoc.text
                        .toLowerCase(Locale.ROOT).contains("three")) {
                    context += " threejs 3d";
                }
            } else if (low.endsWith(".gradle")
                    || low.equals("androidmanifest.xml")
                    || low.endsWith(".java") || low.endsWith(".kt")) {
                context += " android apk gradle java";
            } else if (low.endsWith(".sh")) {
                context += " shell termux script";
            }
        }
        Skills.Skill best = null;
        int bestScore = 0;
        for (Skills.Skill sk : skills) {
            if (isSkillActive(sk) || dismissedSkillIds.contains(sk.id)) {
                continue;
            }
            int score = Skills.matchScore(sk, context);
            if (score > bestScore) { bestScore = score; best = sk; }
        }
        if (best == null || bestScore < 4) return;
        if (activeSkillsTokens() + best.tokenEstimate() > 8000) return;
        if (suggestedSkill != null && suggestedSkill.id.equals(best.id)) {
            return;
        }
        suggestedSkill = best;
        ui.post(this::updateChips);
    }

    private void renderSkillSuggestion() {
        if (aiChipsRow == null) return;
        updateChips();
    }

    // ------------------------------------------------------------- copiloto MK
    private String aiMode() { return prefs.getString("aiMode", "agente"); }

    private View buildAiPanel() {
        LinearLayout root = col();
        root.setBackgroundColor(SIDEBAR);

        // Cabecalho enxuto: voltar, titulo, modelo (toca = seletor), overflow
        LinearLayout header = row();
        header.setBackgroundColor(TOPBAR);
        header.setPadding(dp(4), 0, dp(4), 0);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        if (!landscape()) {
            header.addView(smallIconBtn(R.drawable.ic_back,
                    "Voltar ao editor",
                    v -> { portraitPage = "editor"; buildUi(); }));
        }
        LinearLayout titleCol = col();
        titleCol.addView(tv("Copiloto MK", 16, Color.WHITE, true));
        LinearLayout modelRow = row();
        TextView dot = tv("●", 9, apiKey() == null ? RED : GREEN, false);
        modelRow.addView(dot);
        TextView modelName = tv(" " + selectedModelName() + "  ▾", 11,
                MUTED, false);
        modelName.setSingleLine(true);
        modelName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        modelRow.addView(modelName);
        modelRow.setClickable(true);
        modelRow.setContentDescription("Trocar modelo de IA");
        modelRow.setOnClickListener(v -> showModelPicker());
        titleCol.addView(modelRow);
        header.addView(titleCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(smallIconBtn(R.drawable.ic_history,
                "Sessões anteriores", v -> showSessions()));
        header.addView(smallIconBtn(R.drawable.ic_plus,
                "Nova sessão", v -> newSession()));
        header.addView(smallIconBtn(R.drawable.ic_more, "Mais opções do chat",
                v -> {
                    PopupMenu menu = new PopupMenu(this, v);
                    menu.getMenu().add("Nova sessão");
                    menu.getMenu().add("Sessões anteriores");
                    menu.getMenu().add("Limpar conversa");
                    menu.getMenu().add("Configurar chave/modelo");
                    menu.getMenu().add("Skills ativas");
                    menu.getMenu().add("Velocidade de escrita");
                    menu.getMenu().add("Como a IA trabalha");
                    menu.getMenu().add("Comandos / (ajuda)");
                    menu.setOnMenuItemClickListener(item -> {
                        String t = String.valueOf(item.getTitle());
                        if (t.startsWith("Nova")) {
                            newSession();
                        } else if (t.startsWith("Sessões")) {
                            showSessions();
                        } else if (t.startsWith("Limpar")) {
                            chatDisplay.clear();
                            aiHistory.clear();
                            resetSessionMemory();
                            buildUi();
                        } else if (t.startsWith("Configurar")) {
                            openArea("config");
                        } else if (t.startsWith("Skills")) {
                            openArea("skills");
                        } else if (t.startsWith("Velocidade")) {
                            String[] labels = {"Instantânea", "Rápida",
                                    "Normal (ver escrevendo)"};
                            String[] values = {"instantaneo", "rapido",
                                    "normal"};
                            int cur = java.util.Arrays.asList(values).indexOf(
                                    prefs.getString("typeSpeed", "normal"));
                            new AlertDialog.Builder(this)
                                    .setTitle("Velocidade de escrita")
                                    .setSingleChoiceItems(labels,
                                            Math.max(0, cur), (d, w) -> {
                                                prefs.edit().putString(
                                                        "typeSpeed",
                                                        values[w]).apply();
                                                d.dismiss();
                                            })
                                    .setNegativeButton("Fechar", null)
                                    .show();
                        } else if (t.startsWith("Comandos")) {
                            showSlashHelp();
                        } else {
                            new AlertDialog.Builder(this)
                                    .setTitle("Como a IA trabalha")
                                    .setMessage("Os botões de cima:\n\n"
                                            + "• Manual: a IA só sugere.\n"
                                            + "• Copiloto: ela propõe e você "
                                            + "aprova cada passo.\n"
                                            + "• Autônomo 100%: ela faz tudo "
                                            + "sozinha e te manda o APK.\n"
                                            + "• Perguntar: só responde. "
                                            + "Editar: mexe no arquivo atual. "
                                            + "Agente: cria/edita vários "
                                            + "arquivos e compila.\n\n"
                                            + "Também dá pelos comandos / "
                                            + "(ex.: /autonomo, /perguntar). "
                                            + "Digite / para ver todos. O "
                                            + "botão Parar funciona sempre.")
                                    .setPositiveButton("Entendi", null)
                                    .show();
                        }
                        return true;
                    });
                    menu.show();
                }));
        root.addView(header);

        // Sem chave: cartao de setup direto, nada de chat morto.
        if (apiKey() == null) {
            LinearLayout card = col();
            card.setBackgroundColor(BG);
            card.setPadding(dp(16), dp(16), dp(16), dp(16));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMargins(dp(12), dp(12), dp(12), dp(12));
            card.setLayoutParams(clp);
            boolean copilotSetup = AiEngine.PROVIDER_COPILOT
                    .equals(currentProvider());
            card.addView(tv(copilotSetup
                    ? "Entre com GitHub pra usar o Copilot"
                    : "Configure a IA em 3 passos",
                    17, Color.WHITE, true));
            TextView steps = tv(copilotSetup
                    ? "1. Em Configurações > GitHub Copilot, cole o "
                            + "Client ID do seu OAuth App (o botão Como "
                            + "criar mostra o passo a passo; sem Client "
                            + "Secret)\n\n"
                            + "2. Toque em Entrar com GitHub e digite o "
                            + "código em github.com/login/device\n\n"
                            + "3. Volte aqui e peça: \"Faz um app de lista "
                            + "de tarefas e me manda o APK\"\n\n"
                            + "Sem login, o editor, o terminal e as skills "
                            + "funcionam normalmente."
                    : "1. Pegue uma chave grátis do Gemini em aistudio.google.com "
                    + "(ou do OpenRouter em openrouter.ai/keys)\n\n"
                    + "2. Toque em Configurar chave e cole a chave lá "
                    + "(só a chave: modelo e endereço já vêm prontos; ela "
                    + "fica cifrada neste aparelho, nunca mande no chat)\n\n"
                    + "3. Volte aqui e peça: \"Faz um app de lista de "
                    + "tarefas e me manda o APK\"\n\n"
                    + "Sem chave, o editor, o terminal e as skills "
                    + "funcionam normalmente.", 14, TEXT, false);
            steps.setPadding(0, dp(12), 0, dp(16));
            card.addView(steps);
            card.addView(accentBtn(copilotSetup
                    ? "Abrir Configurações" : "Configurar chave",
                    v -> openArea("config")),
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
            root.addView(card);
            return root;
        }

        // Modos visiveis, UMA linha compacta rolavel (36dp):
        // [Manual | Copiloto | Autonomo 100%] | [Perguntar | Editar | Agente]
        HorizontalScrollView controlsScroll = new HorizontalScrollView(this);
        controlsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout controls = row();
        controls.setPadding(dp(8), dp(1), dp(8), dp(1));
        String[][] autonomyDefs = {{"Manual", "manual"},
                {"Copiloto", "copiloto"}, {"Autônomo 100%", "autonomo"}};
        for (String[] m : autonomyDefs) {
            TextView chip = chipView(m[0], m[1].equals(autonomy()));
            chip.setTextSize(12);
            chip.setOnClickListener(v -> {
                prefs.edit().putString("autonomy", m[1]).apply();
                toast(autonomyHint(m[1]));
                buildUi();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            lp.rightMargin = dp(6);
            controls.addView(chip, lp);
        }
        TextView divider = tv("|", 13, MUTED, false);
        divider.setPadding(dp(2), 0, dp(8), 0);
        controls.addView(divider);
        String[][] modeDefs = {{"Perguntar", "perguntar"},
                {"Editar", "editar"}, {"Agente", "agente"}};
        for (String[] m : modeDefs) {
            TextView chip = chipView(m[0], m[1].equals(aiMode()));
            chip.setTextSize(12);
            chip.setOnClickListener(v -> {
                prefs.edit().putString("aiMode", m[1]).apply();
                toast(modeHint(m[1]));
                buildUi();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            lp.rightMargin = dp(6);
            controls.addView(chip, lp);
        }
        controlsScroll.addView(controls);
        root.addView(controlsScroll);
        View controlsDivider = new View(this);
        controlsDivider.setBackgroundColor(Color.parseColor("#3A3D41"));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divLp.topMargin = dp(4);
        root.addView(controlsDivider, divLp);

        // So anexos explicitos viram chip (arquivo/imagem que ele adicionou).
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        aiChipsRow = row();
        aiChipsRow.setPadding(dp(8), dp(2), dp(8), dp(2));
        chipsScroll.addView(aiChipsRow);
        chipsScroll.setVisibility(View.GONE);
        root.addView(chipsScroll);
        updateChips();

        // Mensagens: a maior parte da tela
        chatScroll = new ScrollView(this);
        chatScroll.setClipToPadding(true);
        chatMessages = col();
        chatMessages.setPadding(dp(12), dp(10), dp(12), dp(8));
        chatScroll.addView(chatMessages);
        root.addView(chatScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        renderChat();

        aiStatus = tv("", 11, MUTED, false);
        aiStatus.setSingleLine(true);
        aiStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        aiStatus.setPadding(dp(12), 0, dp(12), 0);
        aiStatus.setVisibility(View.GONE);
        root.addView(aiStatus);

        queueChip = tv("", 11, MUTED, false);
        queueChip.setSingleLine(true);
        queueChip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        queueChip.setPadding(dp(12), dp(2), dp(12), dp(2));
        queueChip.setVisibility(View.GONE);
        queueChip.setOnClickListener(v -> queueChipMenu());
        root.addView(queueChip);
        updateQueueChip();

        // Menu de comandos / (aparece ao digitar "/")
        slashMenu = col();
        slashMenu.setBackgroundColor(BG);
        slashMenu.setVisibility(View.GONE);
        root.addView(slashMenu);

        // Acoes rapidas em chips pequenos acima do composer
        HorizontalScrollView quickScroll = new HorizontalScrollView(this);
        quickScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout quick = row();
        quick.setPadding(dp(8), dp(1), dp(8), dp(1));
        String[] quickDefs = {"/", "/projeta", "/projeto", "/cacar", "/explicar", "/corrigir", "/testes",
                "/documentar", "/otimizar", "Desfazer edição da IA"};
        for (String cmd : quickDefs) {
            TextView chip = chipView(cmd, false);
            chip.setTextSize(12);
            chip.setOnClickListener(v -> {
                if (cmd.startsWith("Desfazer")) undoAiEdit();
                else if ("/".equals(cmd)) {
                    if (aiInput != null) {
                        aiInput.setText("/");
                        aiInput.setSelection(1);
                        aiInput.requestFocus();
                    }
                    updateSlashMenu("/");
                } else slashAction(cmd);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            lp.rightMargin = dp(6);
            quick.addView(chip, lp);
        }
        quickScroll.addView(quick);
        root.addView(quickScroll);

        // Composer arredondado (estilo Copilot): texto + anexar/modelo/
        // microfone/enviar dentro do cartao, fixo acima do teclado.
        LinearLayout composer = col();
        android.graphics.drawable.GradientDrawable composerBg =
                new android.graphics.drawable.GradientDrawable();
        composerBg.setCornerRadius(dp(20));
        composerBg.setColor(BG);
        composerBg.setStroke(dp(1), Color.parseColor("#3A3D41"));
        composer.setBackground(composerBg);
        composer.setPadding(dp(10), dp(4), dp(6), dp(6));
        LinearLayout.LayoutParams composerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        composerLp.setMargins(dp(8), dp(2), dp(8), dp(6));
        composer.setLayoutParams(composerLp);
        aiInput = new EditText(this);
        aiInput.setHint("Peça um projeto ou uma correção...");
        aiInput.setHintTextColor(MUTED);
        aiInput.setTextColor(TEXT);
        aiInput.setBackgroundColor(Color.TRANSPARENT);
        aiInput.setPadding(dp(4), dp(4), dp(4), dp(2));
        aiInput.setMinLines(1);
        aiInput.setMaxLines(4);
        aiInput.setText(aiDraft);
        aiInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s2, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s2, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s2) {
                aiDraft = s2.toString();
                updateSlashMenu(aiDraft);
            }
        });
        composer.addView(aiInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout composerRow = row();
        composerRow.addView(smallIconBtn(R.drawable.ic_plus,
                "Anexar arquivo, imagem ou skills", v -> showAttachMenu()));
        TextView modelPill = chipView(selectedModelName() + "  ▾", false);
        modelPill.setTextSize(12);
        modelPill.setMaxWidth(dp(150));
        modelPill.setEllipsize(android.text.TextUtils.TruncateAt.END);
        modelPill.setContentDescription("Trocar modelo de IA");
        modelPill.setOnClickListener(v -> showModelPicker());
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        pillLp.leftMargin = dp(4);
        composerRow.addView(modelPill, pillLp);
        View spacer = new View(this);
        composerRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        Intent speech = new Intent(
                android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        if (speech.resolveActivity(getPackageManager()) != null) {
            composerRow.addView(smallIconBtn(R.drawable.ic_mic,
                    "Ditar por voz", v -> startDictation()));
        }
        if (aiBusy) {
            // Enviar continua disponivel: a mensagem entra na FILA e
            // vai sozinha quando o turno terminar (antes o unico botao
            // era o quadrado de parar e enviar interrompia o agente).
            ImageButton queueSend = new ImageButton(this);
            queueSend.setImageResource(R.drawable.ic_send);
            queueSend.setColorFilter(Color.WHITE);
            android.graphics.drawable.GradientDrawable queueBg =
                    new android.graphics.drawable.GradientDrawable();
            queueBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            queueBg.setColor(ACCENT);
            queueSend.setBackground(queueBg);
            queueSend.setContentDescription(
                    "Enviar para a fila (vai quando a IA terminar)");
            queueSend.setOnClickListener(v -> {
                String text = aiInput.getText().toString().trim();
                if (text.isEmpty()) return;
                aiInput.setText("");
                aiDraft = "";
                if (isCancelPhrase(text)) {
                    cancelRunning("frase-chat");
                    return;
                }
                turnQueue.enqueue(text);
                diag("chat", "fila +1 len=" + text.length()
                        + " total=" + turnQueue.size());
                updateQueueChip();
                toast("Na fila: envio quando a IA terminar.");
            });
            composerRow.addView(queueSend,
                    new LinearLayout.LayoutParams(dp(44), dp(44)));
            ImageButton stop = new ImageButton(this);
            stop.setImageResource(R.drawable.ic_stop);
            stop.setColorFilter(Color.WHITE);
            android.graphics.drawable.GradientDrawable stopBg =
                    new android.graphics.drawable.GradientDrawable();
            stopBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            stopBg.setColor(RED);
            stop.setBackground(stopBg);
            stop.setContentDescription("Parar o agente");
            stop.setOnClickListener(v -> cancelRunning("botao-parar"));
            stopBtn = stop;
            aiSendBtn = null;
            LinearLayout.LayoutParams stopLp =
                    new LinearLayout.LayoutParams(dp(36), dp(36));
            stopLp.leftMargin = dp(6);
            composerRow.addView(stop, stopLp);
        } else {
            ImageButton send = new ImageButton(this);
            send.setImageResource(R.drawable.ic_send);
            send.setColorFilter(Color.WHITE);
            android.graphics.drawable.GradientDrawable sendBg =
                    new android.graphics.drawable.GradientDrawable();
            sendBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            sendBg.setColor(ACCENT);
            send.setBackground(sendBg);
            send.setContentDescription("Enviar");
            send.setOnClickListener(v -> {
                String text = aiInput.getText().toString().trim();
                if (text.isEmpty()) return;
                aiInput.setText("");
                aiDraft = "";
                if (isCancelPhrase(text) && cancelableRunning()) {
                    cancelRunning("frase-chat");
                    return;
                }
                sendAi(text, null);
            });
            aiSendBtn = null;
            composerRow.addView(send, new LinearLayout.LayoutParams(dp(44), dp(44)));
        }
        composer.addView(composerRow);
        root.addView(composer);
        return root;
    }

    // ------------------------------------------------------------- sessões
    private String sessionProjectKey() {
        File project = findProjectRoot();
        return project != null ? project.getName() : workspace.getName();
    }

    private File sessionsFile() {
        return new File(getFilesDir(), "sessoes.json");
    }

    private org.json.JSONArray readSessionsFile(File f) {
        try {
            if (f.exists() && f.length() > 0) {
                return new org.json.JSONArray(readText(f));
            }
        } catch (Exception ignored) { }
        return null;
    }

    private org.json.JSONArray loadSessionsJson() {
        org.json.JSONArray fromFile = readSessionsFile(sessionsFile());
        if (fromFile != null) return fromFile;
        org.json.JSONArray fromBak = readSessionsFile(
                new File(getFilesDir(), "sessoes.json.bak"));
        if (fromBak != null) return fromBak;
        try {
            return new org.json.JSONArray(
                    prefs.getString("chatSessions", "[]"));
        } catch (Exception e) {
            return new org.json.JSONArray();
        }
    }

    /** Grava atômico: tmp + fsync + rename, com .bak da versão anterior. */
    private void writeSessionsAtomic(String json) {
        try {
            File dir = getFilesDir();
            File tmp = new File(dir, "sessoes.json.tmp");
            File dst = sessionsFile();
            File bak = new File(dir, "sessoes.json.bak");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            }
            if (dst.exists()) {
                bak.delete();
                dst.renameTo(bak);
            }
            if (!tmp.renameTo(dst)) {
                // rename falhou: copia por cima (último recurso)
                writeText(dst, json);
                tmp.delete();
            }
        } catch (Exception ignored) { }
    }

    /** Agenda salvamento fora da main thread, com debounce/coalesce. */
    private void saveSession() {
        if (!sessionSaveQueued.compareAndSet(false, true)) return;
        try {
            sessionSaver.execute(() -> {
                try {
                    Thread.sleep(250);
                } catch (InterruptedException ignored) { }
                sessionSaveQueued.set(false);
                synchronized (sessionLock) {
                    try {
                        saveSessionLocked();
                    } catch (Throwable t) {
                        log("saveSession falhou: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            sessionSaveQueued.set(false);
            log("saveSession nao agendou: " + t);
        }
    }

    /** Espera o salvamento terminar (onPause). */
    private void flushSessionSave() {
        try {
            sessionSaver.submit(() -> {
                synchronized (sessionLock) {
                    try {
                        saveSessionLocked();
                    } catch (Throwable t) {
                        log("flushSessionSave falhou: " + t);
                    }
                }
            }).get(3, TimeUnit.SECONDS);
        } catch (Throwable ignored) { }
    }

    private void saveSessionLocked() {
        if (chatDisplay.isEmpty()) return;
        if (currentSessionId.isEmpty()) {
            currentSessionId = "app-" + System.currentTimeMillis();
        }
        try {
            String title = "Conversa";
            List<String[]> displaySnap = new ArrayList<>(chatDisplay);
            List<String[]> historySnap = new ArrayList<>(aiHistory);
            for (String[] m : displaySnap) {
                if ("user".equals(m[0])) {
                    title = m[1].length() > 60
                            ? m[1].substring(0, 60) + "…" : m[1];
                    break;
                }
            }
            String status = aiBusy ? "rodando" : "concluída";
            for (int i = displaySnap.size() - 1; i >= 0; i--) {
                String t = displaySnap.get(i)[1].toLowerCase();
                if (t.contains("não consegui falar") || t.contains("falhou")) {
                    status = "erro";
                    break;
                }
                if ("assistant".equals(displaySnap.get(i)[0])) break;
            }
            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("id", currentSessionId);
            obj.put("title", title);
            obj.put("ts", System.currentTimeMillis());
            obj.put("status", status);
            obj.put("project", sessionProjectKey());
            obj.put("autonomy", autonomy());
            obj.put("aiMode", aiMode());
            obj.put("provider", currentProvider());
            obj.put("model", currentModel());
            obj.put("draft", aiDraft == null ? "" : aiDraft);
            if (lastProjectRoot != null) {
                obj.put("lastProjectRoot", lastProjectRoot.getAbsolutePath());
            }
            org.json.JSONArray att = new org.json.JSONArray();
            for (File f : new ArrayList<>(attachedFiles)) att.put(f.getAbsolutePath());
            obj.put("attachedFiles", att);
            org.json.JSONArray zips = new org.json.JSONArray();
            for (File d : new ArrayList<>(attachedZipDirs)) {
                org.json.JSONObject z = new org.json.JSONObject();
                z.put("path", d.getAbsolutePath());
                Integer c = attachedZipCounts.get(d.getAbsolutePath());
                z.put("count", c == null ? 0 : c);
                z.put("kind", attachedZipKinds.getOrDefault(
                        d.getAbsolutePath(), "zip"));
                z.put("info", attachedZipInfos.getOrDefault(
                        d.getAbsolutePath(), ""));
                zips.put(z);
            }
            obj.put("attachedZips", zips);
            org.json.JSONObject plan = new org.json.JSONObject();
            plan.put("idea", planIdea);
            plan.put("text", planText);
            plan.put("version", planVersion);
            plan.put("awaitingAdjust", planAwaitingAdjust);
            plan.put("stageDone", planStageDone);
            org.json.JSONArray stages = new org.json.JSONArray();
            for (String st : new ArrayList<>(planStages)) stages.put(st);
            plan.put("stages", stages);
            obj.put("plan", plan);
            if (displaySnap.size() > 200) displaySnap = new ArrayList<>(
                    displaySnap.subList(displaySnap.size() - 200, displaySnap.size()));
            if (historySnap.size() > 60) historySnap = new ArrayList<>(
                    historySnap.subList(historySnap.size() - 60, historySnap.size()));
            org.json.JSONArray display = new org.json.JSONArray();
            for (String[] m : displaySnap) {
                org.json.JSONArray row = new org.json.JSONArray();
                if ("cacaprogresso".equals(m[0])) {
                    row.put("sistema");
                    row.put("Caça no Termux interrompida (o app foi "
                            + "fechado no meio). Peça de novo: /cacar "
                            + m[1]);
                } else {
                    for (String part : m) row.put(part);
                }
                display.put(row);
            }
            obj.put("display", display);
            org.json.JSONArray history = new org.json.JSONArray();
            for (String[] m : historySnap) {
                org.json.JSONArray row = new org.json.JSONArray();
                row.put(m[0]); row.put(m[1]);
                history.put(row);
            }
            obj.put("history", history);
            // 1.3.0: contador de tokens DESTE chat (antes era da
            // sessao do app aberto e confundia o MK).
            obj.put("chatTokens", sessionTokens);
            obj.put("chatTokensEstimated", sessionTokensEstimated);
            obj.put("historySummary", historySummary);
            obj.put("summaryMsgTotal", summaryMsgTotal);
            obj.put("nextCompactAtChars", nextCompactAtChars);
            org.json.JSONArray pins = new org.json.JSONArray();
            for (String pin : new ArrayList<>(pinnedRequests)) {
                pins.put(pin);
            }
            obj.put("pinnedRequests", pins);
            org.json.JSONArray actions = new org.json.JSONArray();
            for (String entry : new ArrayList<>(actionLog)) {
                actions.put(entry);
            }
            obj.put("actionLog", actions);
            org.json.JSONObject counts = new org.json.JSONObject();
            for (Map.Entry<String, Integer> e
                    : actionLogOldCounts.entrySet()) {
                counts.put(e.getKey(), e.getValue().intValue());
            }
            obj.put("actionLogOldCounts", counts);
            org.json.JSONArray all = loadSessionsJson();
            org.json.JSONArray out = new org.json.JSONArray();
            out.put(obj);
            int kept = 1;
            for (int i = 0; i < all.length() && kept < 30; i++) {
                org.json.JSONObject o = all.optJSONObject(i);
                if (o == null || currentSessionId.equals(o.optString("id"))) {
                    continue;
                }
                out.put(o);
                kept++;
            }
            // 1.3.5: mescla com o compartilhado (site) sem perda e
            // grava os dois lados a partir da mescla.
            List<SessionSync.Session> merged = mergeWithShared(out);
            org.json.JSONArray localOut = new org.json.JSONArray();
            int localKept = 0;
            for (SessionSync.Session ms : merged) {
                if (SessionSync.isDeleted(ms) || localKept >= 30) {
                    continue;
                }
                localOut.put(syncToAppSession(ms));
                localKept++;
            }
            String json = localOut.toString();
            writeSessionsAtomic(json);
            writeSharedSessions(merged);
            // commit() síncrono: apply() assíncrono se perde se o
            // processo for morto logo em seguida.
            prefs.edit().putString("chatSessions", json)
                    .putString("currentSessionId", currentSessionId)
                    .commit();
        } catch (Exception ignored) { }
    }

    /** Restaura a última sessão ativa ao abrir o app. */
    private void restoreLastSession() {
        try {
            org.json.JSONArray all = loadSessionsJson();
            if (all.length() == 0) return;
            String wanted = prefs.getString("currentSessionId", "");
            org.json.JSONObject chosen = null;
            for (int i = 0; i < all.length(); i++) {
                org.json.JSONObject o = all.optJSONObject(i);
                if (o != null && wanted.equals(o.optString("id"))) {
                    chosen = o;
                    break;
                }
            }
            if (chosen == null) chosen = all.optJSONObject(0);
            if (chosen != null) loadSessionData(chosen);
        } catch (Exception ignored) {
        } finally {
            sessionRestoreDone = true;
        }
    }

    private void newSession() {
        saveSession();
        currentSessionId = "app-" + System.currentTimeMillis();
        sessionTokens = 0;
        sessionTokensEstimated = false;
        chatDisplay.clear();
        aiHistory.clear();
        resetSessionMemory();
        attachedFiles.clear();
        attachedZipDirs.clear();
        attachedZipCounts.clear();
        attachedZipKinds.clear();
        attachedZipInfos.clear();
        aiDraft = "";
        lastProjectRoot = null;
        planIdea = "";
        planText = "";
        planVersion = 0;
        planAwaitingAdjust = false;
        planStages.clear();
        planStageDone = 0;
        prefs.edit().putString("currentSessionId", currentSessionId)
                .commit();
        // Separador no log pro Duck (nao apaga nada; so o
        // "Limpar log" apaga).
        try {
            if (workspace != null) {
                diagLogInstance().marker("nova sessão");
            }
        } catch (Throwable ignored) { }
        buildUi();
    }

    private void showSessions() {
        saveSession();
        org.json.JSONArray all = loadSessionsJson();
        LinearLayout list = col();
        list.setPadding(dp(12), dp(8), dp(12), dp(8));
        Button nova = accentBtn("Nova sessão", v -> newSession());
        list.addView(nova, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        String project = sessionProjectKey();
        int shown = 0;
        AlertDialog[] dialogRef = new AlertDialog[1];
        java.util.List<org.json.JSONObject> ordered = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            org.json.JSONObject o = all.optJSONObject(i);
            if (o != null && project.equals(o.optString("project"))) {
                ordered.add(o);
            }
        }
        for (int i = 0; i < all.length(); i++) {
            org.json.JSONObject o = all.optJSONObject(i);
            if (o != null && !project.equals(o.optString("project"))) {
                ordered.add(o);
            }
        }
        for (org.json.JSONObject o : ordered) {
            shown++;
            LinearLayout card = col();
            card.setBackgroundColor(BG);
            card.setPadding(dp(12), dp(8), dp(12), dp(8));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(8);
            card.setLayoutParams(clp);
            card.addView(tv(o.optString("title", "Conversa"), 14,
                    Color.WHITE, true));
            String when = new java.text.SimpleDateFormat("dd/MM HH:mm",
                    java.util.Locale.getDefault())
                    .format(new java.util.Date(o.optLong("ts")));
            boolean isCurrent = currentSessionId.equals(o.optString("id"));
            card.addView(tv(when + "  ·  " + o.optString("status")
                    + "  ·  projeto " + o.optString("project")
                    + (isCurrent ? "  ·  aberta agora" : ""),
                    11, isCurrent ? GREEN : MUTED, isCurrent));
            LinearLayout actions = row();
            actions.setPadding(0, dp(4), 0, 0);
            final org.json.JSONObject session = o;
            actions.addView(btn("Abrir", v -> {
                loadSession(session);
                if (dialogRef[0] != null) dialogRef[0].dismiss();
            }), new LinearLayout.LayoutParams(0, dp(48), 1));
            View g = new View(this);
            g.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
            actions.addView(g);
            actions.addView(btn("Excluir", v -> {
                deleteSession(session.optString("id"));
                if (dialogRef[0] != null) dialogRef[0].dismiss();
                showSessions();
            }), new LinearLayout.LayoutParams(0, dp(48), 1));
            card.addView(actions);
            list.addView(card);
        }
        if (shown == 0) {
            TextView empty = tv("Nenhuma sessão salva ainda. "
                    + "Peça algo no chat e ela aparece aqui.",
                    13, MUTED, false);
            empty.setPadding(0, dp(12), 0, 0);
            list.addView(empty);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        dialogRef[0] = new AlertDialog.Builder(this)
                .setTitle("Sessões")
                .setView(sv)
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void loadSession(org.json.JSONObject o) {
        loadSessionData(o);
        prefs.edit().putString("currentSessionId", currentSessionId)
                .commit();
        buildUi();
    }

    private void loadSessionData(org.json.JSONObject o) {
        currentSessionId = o.optString("id");
        chatDisplay.clear();
        aiHistory.clear();
        attachedFiles.clear();
        attachedZipDirs.clear();
        attachedZipCounts.clear();
        attachedZipKinds.clear();
        attachedZipInfos.clear();
        try {
            if (!o.optString("autonomy").isEmpty()) {
                prefs.edit().putString("autonomy", o.optString("autonomy"))
                        .putString("aiMode", o.optString("aiMode", "agente"))
                        .commit();
            }
            if (!o.optString("provider").isEmpty()) {
                prefs.edit().putString("provider", o.optString("provider"))
                        .commit();
                if (!o.optString("model").isEmpty()) {
                    prefs.edit().putString(
                            "model_" + providerSlug(o.optString("provider")),
                            o.optString("model")).commit();
                }
            }
            aiDraft = o.optString("draft", "");
            String lpr = o.optString("lastProjectRoot", "");
            lastProjectRoot = lpr.isEmpty() ? null : new File(lpr);
            org.json.JSONArray att = o.optJSONArray("attachedFiles");
            if (att != null) {
                for (int i = 0; i < att.length(); i++) {
                    File f = new File(att.optString(i));
                    if (f.exists()) attachedFiles.add(f);
                }
            }
            org.json.JSONArray zips = o.optJSONArray("attachedZips");
            if (zips != null) {
                for (int i = 0; i < zips.length(); i++) {
                    org.json.JSONObject z = zips.optJSONObject(i);
                    if (z == null) continue;
                    File d = new File(z.optString("path"));
                    if (!d.exists()) continue;
                    attachedZipDirs.add(d);
                    attachedZipCounts.put(d.getAbsolutePath(),
                            z.optInt("count"));
                    attachedZipKinds.put(d.getAbsolutePath(),
                            z.optString("kind", "zip"));
                    attachedZipInfos.put(d.getAbsolutePath(),
                            z.optString("info", ""));
                }
            }
            org.json.JSONObject plan = o.optJSONObject("plan");
            if (plan != null) {
                planIdea = plan.optString("idea", "");
                planText = plan.optString("text", "");
                planVersion = plan.optInt("version");
                planAwaitingAdjust = plan.optBoolean("awaitingAdjust");
                planStageDone = plan.optInt("stageDone");
                planStages.clear();
                org.json.JSONArray stages = plan.optJSONArray("stages");
                if (stages != null) {
                    for (int i = 0; i < stages.length(); i++) {
                        planStages.add(stages.optString(i));
                    }
                }
            }
            org.json.JSONArray display = o.optJSONArray("display");
            if (display != null) {
                for (int i = 0; i < display.length(); i++) {
                    org.json.JSONArray row = display.optJSONArray(i);
                    if (row == null || row.length() < 2) continue;
                    if (row.length() > 2) {
                        chatDisplay.add(new String[]{row.optString(0),
                                row.optString(1), row.optString(2)});
                    } else {
                        chatDisplay.add(new String[]{row.optString(0),
                                row.optString(1)});
                    }
                }
            }
            sessionTokens = Math.max(0, o.optLong("chatTokens", 0));
            sessionTokensEstimated =
                    o.optBoolean("chatTokensEstimated", false);
            historySummary = o.optString("historySummary", "");
            summaryMsgTotal = o.optInt("summaryMsgTotal", 0);
            nextCompactAtChars = o.optLong("nextCompactAtChars", 0);
            forceCompactRequested = false;
            pinnedRequests.clear();
            org.json.JSONArray pins = o.optJSONArray("pinnedRequests");
            if (pins != null) {
                for (int i = 0; i < pins.length(); i++) {
                    pinnedRequests.add(pins.optString(i));
                }
            }
            actionLog.clear();
            org.json.JSONArray actions = o.optJSONArray("actionLog");
            if (actions != null) {
                for (int i = 0; i < actions.length(); i++) {
                    actionLog.add(actions.optString(i));
                }
            }
            actionLogOldCounts.clear();
            org.json.JSONObject counts =
                    o.optJSONObject("actionLogOldCounts");
            if (counts != null) {
                java.util.Iterator<String> keys = counts.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    actionLogOldCounts.put(k, counts.optInt(k));
                }
            }
            org.json.JSONArray history = o.optJSONArray("history");
            if (history != null) {
                for (int i = 0; i < history.length(); i++) {
                    org.json.JSONArray row = history.optJSONArray(i);
                    if (row != null && row.length() >= 2) {
                        aiHistory.add(new String[]{row.optString(0),
                                row.optString(1)});
                    }
                }
            }
            // Sessao salva antes da 1.2.8: recupera os pedidos
            // fixados das mensagens visiveis (primeiro pedido etc.).
            if (pinnedRequests.isEmpty() && !chatDisplay.isEmpty()) {
                pinnedRequests.addAll(SessionMemory.derivePinned(
                        new ArrayList<>(chatDisplay)));
            }
        } catch (Exception ignored) { }
    }

    private void deleteSession(String id) {
        org.json.JSONArray all = loadSessionsJson();
        org.json.JSONArray out = new org.json.JSONArray();
        for (int i = 0; i < all.length(); i++) {
            org.json.JSONObject o = all.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) out.put(o);
        }
        writeSessionsAtomic(out.toString());
        prefs.edit().putString("chatSessions", out.toString()).commit();
        // 1.3.5: exclusao vira tombstone no compartilhado, pra
        // conversa nao ressuscitar vinda do site.
        sessionSaver.execute(() -> {
            synchronized (sessionLock) {
                try {
                    List<SessionSync.Session> shared =
                            readSharedSessions();
                    boolean found = false;
                    for (SessionSync.Session ms : shared) {
                        if (id.equals(ms.id)) {
                            ms.deletedAt = System.currentTimeMillis();
                            ms.updatedAt = Math.max(ms.updatedAt,
                                    ms.deletedAt);
                            found = true;
                        }
                    }
                    if (!found) {
                        SessionSync.Session stub =
                                new SessionSync.Session();
                        stub.id = id;
                        stub.deletedAt = System.currentTimeMillis();
                        stub.updatedAt = stub.deletedAt;
                        shared.add(stub);
                    }
                    writeSharedSessions(shared);
                } catch (Throwable t) {
                    log("tombstone falhou: " + t);
                }
            }
        });
        if (id.equals(currentSessionId)) {
            currentSessionId = "";
            sessionTokens = 0;
            sessionTokensEstimated = false;
            ui.post(this::refreshStatus);
        }
    }


    // ------------------------------------------- chat sincronizado (1.3.5)
    // App e site leem/escrevem o MESMO arquivo no workspace:
    // .code-mobile/sessoes-compartilhadas.json. Mescla sem perda
    // (SessionSync); chave de API nunca entra nele.

    private File sharedSessionsFile() {
        return new File(new File(workspace, ".code-mobile"),
                "sessoes-compartilhadas.json");
    }

    private SessionSync.Session appSessionToSync(
            org.json.JSONObject o) {
        SessionSync.Session s = new SessionSync.Session();
        s.id = o.optString("id");
        s.title = o.optString("title", "Conversa");
        s.updatedAt = o.optLong("ts", 0);
        s.deletedAt = o.optLong("deletedAt", 0);
        try {
            s.createdAt = Long.parseLong(
                    s.id.replaceAll("[^0-9]", ""));
        } catch (Exception ignored) { }
        if (s.createdAt <= 0 || s.createdAt > s.updatedAt) {
            s.createdAt = s.updatedAt;
        }
        org.json.JSONArray display = o.optJSONArray("display");
        org.json.JSONArray meta = o.optJSONArray("displayMeta");
        if (display != null) {
            for (int i = 0; i < display.length(); i++) {
                org.json.JSONArray row = display.optJSONArray(i);
                if (row == null || row.length() < 2) continue;
                String mid = "", extra = "";
                long mts = 0;
                if (row.length() > 2) extra = row.optString(2);
                if (meta != null && i < meta.length()) {
                    org.json.JSONArray mr = meta.optJSONArray(i);
                    if (mr != null && mr.length() >= 2) {
                        mid = mr.optString(0);
                        mts = mr.optLong(1, 0);
                    }
                }
                s.messages.add(new SessionSync.Msg(mid,
                        SessionSync.canonRole(row.optString(0)),
                        row.optString(1), mts, extra, i));
            }
        }
        s.summary = o.optString("historySummary", "");
        s.summaryCount = o.optLong("summaryMsgTotal", 0);
        org.json.JSONArray pins = o.optJSONArray("pinnedRequests");
        if (pins != null) for (int i = 0; i < pins.length(); i++) {
            s.pinned.add(pins.optString(i));
        }
        org.json.JSONArray acts = o.optJSONArray("actionLog");
        if (acts != null) for (int i = 0; i < acts.length(); i++) {
            s.actionLog.add(acts.optString(i));
        }
        s.chatTokens = o.optLong("chatTokens", 0);
        try {
            org.json.JSONObject extra = new org.json.JSONObject();
            String[] keys = {"status", "project", "autonomy",
                    "aiMode", "provider", "model", "draft",
                    "lastProjectRoot", "attachedFiles", "attachedZips",
                    "plan", "history", "chatTokensEstimated",
                    "nextCompactAtChars", "actionLogOldCounts"};
            for (String k : keys) {
                if (o.has(k)) extra.put(k, o.get(k));
            }
            s.appExtra = extra.toString();
        } catch (Exception ignored) { }
        SessionSync.normalize(s);
        return s;
    }

    private org.json.JSONObject syncToAppSession(
            SessionSync.Session s) {
        org.json.JSONObject o;
        try {
            o = s.appExtra == null || s.appExtra.isEmpty()
                    ? new org.json.JSONObject()
                    : new org.json.JSONObject(s.appExtra);
        } catch (Exception e) {
            o = new org.json.JSONObject();
        }
        try {
            o.put("id", s.id);
            o.put("title", s.title);
            o.put("ts", s.updatedAt);
            if (!o.has("status")) o.put("status", "concluída");
            org.json.JSONArray display = new org.json.JSONArray();
            org.json.JSONArray meta = new org.json.JSONArray();
            org.json.JSONArray rebuilt = new org.json.JSONArray();
            int canonUserAi = 0;
            for (SessionSync.Msg m : s.messages) {
                org.json.JSONArray row = new org.json.JSONArray();
                row.put(SessionSync.appRole(m.role));
                row.put(m.text);
                if (m.extra != null && !m.extra.isEmpty()) {
                    row.put(m.extra);
                }
                display.put(row);
                org.json.JSONArray mr = new org.json.JSONArray();
                mr.put(m.id);
                mr.put(m.ts);
                meta.put(mr);
                if ("user".equals(m.role) || "ai".equals(m.role)) {
                    canonUserAi++;
                    org.json.JSONArray hr =
                            new org.json.JSONArray();
                    hr.put("user".equals(m.role)
                            ? "user" : "assistant");
                    hr.put(m.text);
                    rebuilt.put(hr);
                }
            }
            o.put("display", display);
            o.put("displayMeta", meta);
            // Historico pra IA: se o site trouxe mensagens novas,
            // reconstrói a partir do canonico (nunca encolhe).
            org.json.JSONArray oldHist = o.optJSONArray("history");
            if (oldHist == null || canonUserAi > oldHist.length()) {
                org.json.JSONArray hist = new org.json.JSONArray();
                int from = Math.max(0, rebuilt.length() - 60);
                for (int i = from; i < rebuilt.length(); i++) {
                    hist.put(rebuilt.get(i));
                }
                o.put("history", hist);
            }
            o.put("chatTokens", s.chatTokens);
            o.put("historySummary", s.summary);
            o.put("summaryMsgTotal", (int) s.summaryCount);
            org.json.JSONArray pins = new org.json.JSONArray();
            for (String pin : s.pinned) pins.put(pin);
            o.put("pinnedRequests", pins);
            org.json.JSONArray acts = new org.json.JSONArray();
            for (String a : s.actionLog) acts.put(a);
            o.put("actionLog", acts);
        } catch (Exception ignored) { }
        return o;
    }

    private List<SessionSync.Session> parseShared(String text) {
        try {
            org.json.JSONObject root = new org.json.JSONObject(text);
            org.json.JSONArray arr = root.optJSONArray("sessions");
            if (arr == null) return null;
            List<SessionSync.Session> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null || o.optString("id").isEmpty()) continue;
                SessionSync.Session s = new SessionSync.Session();
                s.id = o.optString("id");
                s.title = o.optString("title", "Conversa");
                s.createdAt = o.optLong("createdAt", 0);
                s.updatedAt = o.optLong("updatedAt", 0);
                s.deletedAt = o.optLong("deletedAt", 0);
                org.json.JSONArray msgs = o.optJSONArray("messages");
                if (msgs != null) {
                    for (int j = 0; j < msgs.length(); j++) {
                        org.json.JSONObject m = msgs.optJSONObject(j);
                        if (m == null) continue;
                        s.messages.add(new SessionSync.Msg(
                                m.optString("id"),
                                m.optString("role", "system"),
                                m.optString("text"),
                                m.optLong("ts", 0),
                                m.optString("extra"), j));
                    }
                }
                s.summary = o.optString("summary", "");
                s.summaryCount = o.optLong("summaryCount", 0);
                org.json.JSONArray pins = o.optJSONArray("pinned");
                if (pins != null) for (int j = 0; j < pins.length();
                        j++) s.pinned.add(pins.optString(j));
                org.json.JSONArray acts = o.optJSONArray("actionLog");
                if (acts != null) for (int j = 0; j < acts.length();
                        j++) s.actionLog.add(acts.optString(j));
                s.chatTokens = o.optLong("chatTokens", 0);
                org.json.JSONObject ae = o.optJSONObject("app");
                if (ae != null) s.appExtra = ae.toString();
                org.json.JSONObject we = o.optJSONObject("web");
                if (we != null) s.webExtra = we.toString();
                SessionSync.normalize(s);
                out.add(s);
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** Le o compartilhado; corrompido cai pro .bak, nunca apaga. */
    private List<SessionSync.Session> readSharedSessions() {
        if (workspace == null) return new ArrayList<>();
        File f = sharedSessionsFile();
        try {
            if (f.exists() && f.length() > 0) {
                List<SessionSync.Session> parsed =
                        parseShared(readText(f));
                if (parsed != null) {
                    chatSynced = true;
                    lastSharedHash = sharedFileHash(f);
                    return parsed;
                }
                log("sessoes compartilhadas corrompidas, usando .bak");
            }
            File bak = new File(f.getParentFile(),
                    f.getName() + ".bak");
            if (bak.exists() && bak.length() > 0) {
                List<SessionSync.Session> parsed =
                        parseShared(readText(bak));
                if (parsed != null) {
                    chatSynced = true;
                    return parsed;
                }
            }
        } catch (Exception ignored) { }
        return new ArrayList<>();
    }

    private String sharedToJson(List<SessionSync.Session> sessions) {
        try {
            org.json.JSONObject root = new org.json.JSONObject();
            root.put("version", 1);
            root.put("updatedAt", System.currentTimeMillis());
            org.json.JSONArray arr = new org.json.JSONArray();
            int keptAlive = 0, keptDead = 0;
            for (SessionSync.Session s : sessions) {
                if (SessionSync.isDeleted(s)) {
                    if (++keptDead > 60) continue;
                } else if (++keptAlive > 60) {
                    continue;
                }
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("id", s.id);
                o.put("title", s.title);
                o.put("createdAt", s.createdAt);
                o.put("updatedAt", s.updatedAt);
                o.put("deletedAt", s.deletedAt);
                org.json.JSONArray msgs = new org.json.JSONArray();
                for (SessionSync.Msg m : s.messages) {
                    org.json.JSONObject mo =
                            new org.json.JSONObject();
                    mo.put("id", m.id);
                    mo.put("role", m.role);
                    mo.put("text", m.text);
                    mo.put("ts", m.ts);
                    if (m.extra != null && !m.extra.isEmpty()) {
                        mo.put("extra", m.extra);
                    }
                    msgs.put(mo);
                }
                o.put("messages", msgs);
                o.put("summary", s.summary);
                o.put("summaryCount", s.summaryCount);
                org.json.JSONArray pins = new org.json.JSONArray();
                for (String pin : s.pinned) pins.put(pin);
                o.put("pinned", pins);
                org.json.JSONArray acts = new org.json.JSONArray();
                for (String a : s.actionLog) acts.put(a);
                o.put("actionLog", acts);
                o.put("chatTokens", s.chatTokens);
                if (s.appExtra != null && !s.appExtra.isEmpty()) {
                    try {
                        o.put("app",
                                new org.json.JSONObject(s.appExtra));
                    } catch (Exception ignored) { }
                }
                if (s.webExtra != null && !s.webExtra.isEmpty()) {
                    try {
                        o.put("web",
                                new org.json.JSONObject(s.webExtra));
                    } catch (Exception ignored) { }
                }
                arr.put(o);
            }
            root.put("sessions", arr);
            return root.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private String sharedFileHash(File f) {
        try {
            if (f == null || !f.exists()) return "";
            java.security.MessageDigest md =
                    java.security.MessageDigest.getInstance("SHA-256");
            byte[] dados = java.nio.file.Files.readAllBytes(f.toPath());
            byte[] dig = md.digest(dados);
            StringBuilder sb = new StringBuilder();
            for (byte b : dig) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return f == null ? "" : (f.length() + ":" + f.lastModified());
        }
    }

    private void pruneCorrompidos(File dir, String baseName) {
        try {
            File[] all = dir == null ? null : dir.listFiles(
                    (d, name) -> name.startsWith(baseName + ".corrompido-"));
            if (all == null || all.length <= 3) return;
            java.util.Arrays.sort(all, (a, b) -> Long.compare(
                    b.lastModified(), a.lastModified()));
            for (int i = 3; i < all.length; i++) all[i].delete();
        } catch (Exception ignored) { }
    }

    /** Escrita atomica do compartilhado, com .bak. 1.3.6: se o
     *  servidor gravou no meio (hash mudou), relê e remescla. */
    private void writeSharedSessions(
            List<SessionSync.Session> sessions) {
        if (workspace == null) return;
        try {
            File dst = sharedSessionsFile();
            File dir = dst.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            List<SessionSync.Session> atual = sessions;
            for (int tentativa = 0; tentativa < 3; tentativa++) {
                String hashAntes = sharedFileHash(dst);
                if (SessionSync.changedSince(lastSharedHash, hashAntes)
                        && dst.exists() && dst.length() > 0) {
                    List<SessionSync.Session> disco =
                            parseShared(readText(dst));
                    if (disco != null) {
                        atual = SessionSync.mergeLists(atual, disco);
                    }
                }
                String json = sharedToJson(atual);
                if (json == null) return;
                if (dst.exists() && dst.length() > 0
                        && parseShared(readText(dst)) == null) {
                    File keep = new File(dir, dst.getName()
                            + ".corrompido-" + System.currentTimeMillis());
                    dst.renameTo(keep);
                    pruneCorrompidos(dir, dst.getName());
                }
                File tmp = new File(dir, dst.getName() + ".tmp");
                File bak = new File(dir, dst.getName() + ".bak");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    out.getFD().sync();
                }
                if (SessionSync.changedSince(hashAntes,
                        sharedFileHash(dst)) && tentativa < 2) {
                    tmp.delete();
                    continue;
                }
                if (dst.exists()) {
                    bak.delete();
                    dst.renameTo(bak);
                }
                if (!tmp.renameTo(dst)) {
                    writeText(dst, json);
                    tmp.delete();
                }
                lastSharedHash = sharedFileHash(dst);
                chatSynced = true;
                return;
            }
        } catch (Exception e) {
            log("writeSharedSessions falhou: " + e);
        }
    }

    private List<SessionSync.Session> mergeWithShared(
            org.json.JSONArray local) {
        List<SessionSync.Session> localSync = new ArrayList<>();
        for (int i = 0; i < local.length(); i++) {
            org.json.JSONObject o = local.optJSONObject(i);
            if (o != null && !o.optString("id").isEmpty()) {
                localSync.add(appSessionToSync(o));
            }
        }
        return SessionSync.mergeLists(localSync,
                readSharedSessions());
    }

    private String sessionSignature(SessionSync.Session s) {
        StringBuilder sb = new StringBuilder();
        if (s != null) {
            for (SessionSync.Msg m : s.messages) {
                sb.append(m.id).append(':')
                        .append(m.text.length()).append(';');
            }
        }
        return sb.toString();
    }

    /**
     * Ao abrir/voltar: mescla compartilhado + local, grava os dois
     * e, se a conversa aberta ganhou mensagem do site, recarrega
     * a tela (sem interromper turno rodando nem o rascunho).
     */
    private void syncSessionsAsync() {
        if (workspace == null) return;
        try {
            sessionSaver.execute(() -> {
                synchronized (sessionLock) {
                    try {
                        org.json.JSONArray local =
                                loadSessionsJson();
                        String before = "";
                        for (int i = 0; i < local.length(); i++) {
                            org.json.JSONObject o =
                                    local.optJSONObject(i);
                            if (o != null && currentSessionId.equals(
                                    o.optString("id"))) {
                                before = sessionSignature(
                                        appSessionToSync(o));
                            }
                        }
                        List<SessionSync.Session> merged =
                                mergeWithShared(local);
                        writeSharedSessions(merged);
                        org.json.JSONArray localOut =
                                new org.json.JSONArray();
                        SessionSync.Session current = null;
                        int kept = 0;
                        for (SessionSync.Session ms : merged) {
                            if (ms.id.equals(currentSessionId)) {
                                current = ms;
                            }
                            if (SessionSync.isDeleted(ms)
                                    || kept >= 30) continue;
                            localOut.put(syncToAppSession(ms));
                            kept++;
                        }
                        writeSessionsAtomic(localOut.toString());
                        prefs.edit().putString("chatSessions",
                                localOut.toString()).commit();
                        final SessionSync.Session cur = current;
                        final String sigBefore = before;
                        if (cur != null && !aiBusy
                                && !sessionSignature(cur)
                                        .equals(sigBefore)) {
                            ui.post(() -> {
                                if (aiBusy) return;
                                String draft = aiInput != null
                                        ? aiInput.getText().toString()
                                        : aiDraft;
                                loadSessionData(
                                        syncToAppSession(cur));
                                aiDraft = draft;
                                buildUi();
                                toast("Conversa atualizada pelo "
                                        + "site.");
                            });
                        } else {
                            ui.post(this::refreshStatus);
                        }
                    } catch (Throwable t) {
                        log("syncSessions falhou: " + t);
                    }
                }
            });
        } catch (Throwable ignored) { }
    }

    /** Menu de anexar igual ao app do Muse: só Foto e Arquivo. */
    private void showAttachMenu() {
        String[] items = {"Foto", "Arquivo"};
        new AlertDialog.Builder(this).setTitle("Anexar")
                .setItems(items, (d, w) -> {
                    if (w == 0) {
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("image/*");
                        try {
                            startActivityForResult(i, REQ_ATTACH_IMAGE);
                        } catch (Exception e) {
                            toast("Nenhum seletor de imagem disponível.");
                        }
                    } else {
                        pickAnyFile();
                    }
                })
                .setNegativeButton("Cancelar", null).show();
    }

    // ------------------------------------------- arquivo qualquer (unificado)
    private interface StreamSupplier {
        InputStream open() throws Exception;
    }

    /** Um único seletor para qualquer arquivo; o app decide o que fazer. */
    private void pickAnyFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_ATTACH_PHONE_FILE);
        } catch (Exception e) {
            toast("Nenhum seletor de arquivos disponível.");
        }
    }

    private boolean isContainerFile(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".zip") || n.endsWith(".apk")
                || n.endsWith(".jar") || n.endsWith(".aar");
    }

    private String containerKind(String name) {
        String n = name.toLowerCase();
        if (n.endsWith(".apk")) return "APK";
        if (n.endsWith(".jar")) return "JAR";
        if (n.endsWith(".aar")) return "AAR";
        return "ZIP";
    }

    private boolean isImageName(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")
                || n.endsWith(".webp") || n.endsWith(".gif")
                || n.endsWith(".bmp") || n.endsWith(".heic")
                || n.endsWith(".heif");
    }

    /**
     * Ponto único: qualquer arquivo enviado cai aqui e é tratado sozinho.
     * ZIP/APK/JAR/AAR extraem e anexam; foto vai pra visão; texto vira
     * contexto; o resto (vídeo incluso) anexa só nome/tamanho.
     */
    private void handleAnyFileUri(Uri uri) {
        String name = queryDisplayName(uri);
        String mime = null;
        try { mime = getContentResolver().getType(uri); }
        catch (Exception ignored) { }
        if (isImageName(name) || (mime != null && mime.startsWith("image/"))) {
            showImageModeModal(uri);
            return;
        }
        if (isContainerFile(name)) {
            String kind = containerKind(name);
            if ("APK".equals(kind)) {
                copyApkThenExtract(uri, name);
            } else {
                startExtract(name,
                        () -> getContentResolver().openInputStream(uri),
                        workspace, true, kind, null);
            }
            return;
        }
        attachPhoneFile(uri);
    }

    /** APK: copia pra anexos/ (pra inspecionar e instalar) e extrai. */
    private void copyApkThenExtract(Uri uri, String name) {
        new Thread(() -> {
            try {
                File copied = copyUriToAnexos(uri, name);
                ui.post(() -> startExtract(name,
                        () -> new FileInputStream(copied),
                        workspace, true, "APK", copied));
            } catch (Exception e) {
                ui.post(() -> toast("Não consegui ler o APK: "
                        + e.getMessage()));
            }
        }).start();
    }

    private File copyUriToAnexos(Uri uri, String name) throws Exception {
        File dir = new File(workspace, "anexos");
        dir.mkdirs();
        String safe = name.replaceAll("[\\\\/:*?\"<>|]", "-");
        File dest = new File(dir, safe);
        for (int n = 2; dest.exists(); n++) {
            int dot = safe.lastIndexOf('.');
            String stem = dot > 0 ? safe.substring(0, dot) : safe;
            String ext = dot > 0 ? safe.substring(dot) : "";
            dest = new File(dir, stem + "-" + n + ext);
        }
        long total = 0;
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(dest)) {
            if (in == null) throw new Exception("arquivo ilegível");
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 500L * 1024 * 1024) {
                    throw new Exception("arquivo maior que 500 MB");
                }
                out.write(buf, 0, n);
            }
        }
        return dest;
    }

    private void containerFileDialog(File f) {
        boolean apk = f.getName().toLowerCase().endsWith(".apk");
        String kind = containerKind(f.getName());
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(f.getName())
                .setMessage("Extrair este " + kind
                        + " e usar o que tem dentro?")
                .setPositiveButton("Extrair e anexar pra IA", (d, w) ->
                        startExtract(f.getName(),
                                () -> new FileInputStream(f),
                                f.getParentFile(), true, kind,
                                apk ? f : null))
                .setNeutralButton(apk ? "Instalar APK" : "Só extrair aqui",
                        (d, w) -> {
                            if (apk) installApk(f);
                            else startExtract(f.getName(),
                                    () -> new FileInputStream(f),
                                    f.getParentFile(), false, kind, null);
                        })
                .setNegativeButton("Cancelar", null);
        b.show();
    }

    /**
     * Extrai para <parentDir>/<nome-do-zip>/. Se a pasta já existir,
     * pergunta antes: substituir, criar pasta nova ou cancelar.
     */
    private void startExtract(String zipName, StreamSupplier supplier,
                              File parentDir, boolean attachAfter,
                              String kind, File apkFile) {
        File parent = parentDir == null ? workspace : parentDir;
        String base = ZipImport.baseName(zipName)
                + ("APK".equals(kind) ? "-apk" : "");
        File dest = new File(parent, base);
        if (!dest.exists()) {
            doExtract(zipName, supplier, dest, attachAfter, kind, apkFile);
            return;
        }
        File fresh = dest;
        for (int n = 2; fresh.exists(); n++) {
            fresh = new File(parent, base + "-" + n);
        }
        final File freshDest = fresh;
        new AlertDialog.Builder(this)
                .setTitle("Pasta já existe")
                .setMessage("Já existe \"" + base + "\" no workspace. "
                        + "O que você quer fazer?")
                .setPositiveButton("Criar " + freshDest.getName(), (d, w) ->
                        doExtract(zipName, supplier, freshDest,
                                attachAfter, kind, apkFile))
                .setNeutralButton("Substituir", (d, w) -> {
                    deleteRecursive(dest);
                    doExtract(zipName, supplier, dest, attachAfter, kind, apkFile);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void doExtract(String zipName, StreamSupplier supplier,
                           File dest, boolean attachAfter,
                           String kind, File apkFile) {
        LinearLayout box = col();
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        TextView status = tv("Extraindo " + zipName + "...", 14, TEXT, false);
        box.addView(status);
        android.widget.ProgressBar bar =
                new android.widget.ProgressBar(this, null,
                        android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        barLp.topMargin = dp(12);
        box.addView(bar, barLp);
        java.util.concurrent.atomic.AtomicBoolean cancelled =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Extraindo " + kind)
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("Cancelar",
                        (d, w) -> cancelled.set(true))
                .create();
        dialog.show();
        new Thread(() -> {
            try {
                ZipImport.Result result;
                try (InputStream in = supplier.open()) {
                    if (in == null) {
                        throw new Exception("Não consegui ler o arquivo.");
                    }
                    long[] lastUi = {0};
                    result = ZipImport.extract(in, dest,
                            new ZipImport.Progress() {
                                @Override public void onProgress(int done,
                                        String current) {
                                    long now = System.currentTimeMillis();
                                    if (now - lastUi[0] < 150) return;
                                    lastUi[0] = now;
                                    ui.post(() -> status.setText(
                                            "Extraindo... " + done
                                                    + " itens\n" + current));
                                }
                                @Override public boolean cancelled() {
                                    return cancelled.get();
                                }
                            });
                }
                ui.post(() -> {
                    dialog.dismiss();
                    expandedDirs.add(dest.getAbsolutePath());
                    if (dest.getParentFile() != null) {
                        expandedDirs.add(dest.getParentFile()
                                .getAbsolutePath());
                    }
                    fillSidebar();
                    String info = "APK".equals(kind)
                            ? apkSummary(apkFile, dest) : "";
                    if (attachAfter) {
                        attachZipDir(dest, result.files, kind, info);
                        pushChat("projeto", dest.getAbsolutePath() + "\n"
                                + "Anexado e extraído: "
                                + zipName + " → pasta " + relPath(dest)
                                + " (" + result.files + " arquivos). "
                                + "A IA já vê o conteúdo e pode editar "
                                + "os arquivos extraídos se você pedir."
                                + (info.isEmpty() ? "" : "\n" + info));
                        if (openViewerAfterExtract) {
                            openViewerAfterExtract = false;
                            openProjectViewer(dest);
                        } else {
                            openCopiloto(null);
                        }
                    }
                    // APK: diálogo com Instalar/Abrir. ZIP anexado: o
                    // cartão no chat basta, sem toque extra.
                    if ("APK".equals(kind) || !attachAfter) {
                        showExtractResult(zipName, dest, result,
                                attachAfter, kind, apkFile, info);
                    }
                });
            } catch (Exception e) {
                ui.post(() -> {
                    dialog.dismiss();
                    new AlertDialog.Builder(this)
                            .setTitle("Não consegui extrair")
                            .setMessage(e.getMessage())
                            .setPositiveButton("Entendi", null)
                            .show();
                });
            }
        }).start();
    }

    private File findInTree(File dir, String name, int depth) {
        if (dir == null || depth < 0) return null;
        File direct = new File(dir, name);
        if (direct.exists()) return direct;
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        for (File k : kids) {
            if (k.isDirectory() && !k.getName().startsWith(".")
                    && !ZipImport.isNoisePath(k.getName())) {
                File found = findInTree(k, name, depth - 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void showExtractResult(String fileName, File dest,
                                   ZipImport.Result result,
                                   boolean alreadyAttached, String kind,
                                   File apkFile, String info) {
        File manifest = findInTree(dest, "AndroidManifest.xml", 3);
        File gradle = findInTree(dest, "build.gradle", 3);
        File index = findInTree(dest, "index.html", 3);
        File pkg = findInTree(dest, "package.json", 3);
        File mainPy = findInTree(dest, "main.py", 3);
        boolean apk = "APK".equals(kind);
        boolean android = !apk && (manifest != null || gradle != null);
        StringBuilder msg = new StringBuilder();
        msg.append("Extraído: ").append(result.files)
                .append(result.files == 1 ? " arquivo" : " arquivos")
                .append(" em ").append(relPath(dest)).append(".");
        if (result.skipped > 0) {
            msg.append("\n").append(result.skipped)
                    .append(" item(ns) inseguro(s) foram pulados "
                            + "(caminho fora da pasta).");
        }
        if (apk && info != null && !info.isEmpty()) {
            msg.append("\n").append(info);
        } else if (android) msg.append("\nProjeto Android detectado.");
        else if (index != null) msg.append("\nSite detectado (index.html).");
        else if (pkg != null) msg.append("\nProjeto Node detectado (package.json).");
        else if (mainPy != null) msg.append("\nProjeto Python detectado (main.py).");
        if (alreadyAttached) {
            msg.append("\nJá anexei pra IA: ela lê a árvore e os arquivos "
                    + "principais na próxima mensagem.");
        }

        LinearLayout box = col();
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        box.addView(tv(msg.toString(), 14, TEXT, false));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(kind + " extraído")
                .setView(box)
                .create();
        if (!alreadyAttached) {
            Button attach = accentBtn("Anexar pra IA", v -> {
                attachZipDir(dest, result.files, kind, info);
                dialog.dismiss();
                openCopiloto(null);
                toast(kind + " anexado. Pergunte o que quiser sobre ele.");
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            lp.topMargin = dp(16);
            box.addView(attach, lp);
        }
        if (android) {
            Button compile = smallBtn("Compilar APK", v -> {
                dialog.dismiss();
                if (!landscape()) portraitPage = "editor";
                panelVisible = true;
                panelTab = "build";
                panelExpanded = true;
                buildUi();
                compileApk(false);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            lp.topMargin = dp(8);
            box.addView(compile, lp);
        } else if (index != null) {
            Button run = smallBtn("Rodar (prévia do site)", v -> {
                dialog.dismiss();
                openFile(index, true);
                if (!landscape()) {
                    portraitPage = "editor";
                    buildUi();
                }
                runCurrent();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            lp.topMargin = dp(8);
            box.addView(run, lp);
        }
        if (apk && apkFile != null) {
            Button install = accentBtn("Instalar APK", v -> {
                dialog.dismiss();
                installApk(apkFile);
            });
            LinearLayout.LayoutParams lpI = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            lpI.topMargin = dp(8);
            box.addView(install, lpI);
        }
        Button viewProj = accentBtn("Ver projeto", v -> {
            dialog.dismiss();
            openProjectViewer(dest);
        });
        LinearLayout.LayoutParams lpView = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lpView.topMargin = dp(8);
        box.addView(viewProj, lpView);
        Button open = smallBtn("Abrir em Arquivos", v -> {
            dialog.dismiss();
            openArea("arquivos");
        });
        LinearLayout.LayoutParams lpOpen = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lpOpen.topMargin = dp(8);
        box.addView(open, lpOpen);
        Button close = smallBtn("Fechar", v -> dialog.dismiss());
        LinearLayout.LayoutParams lpClose = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lpClose.topMargin = dp(8);
        box.addView(close, lpClose);
        dialog.show();
    }

    private void attachZipDir(File dir, int fileCount, String kind,
                              String info) {
        lastProjectRoot = dir;
        if (!attachedZipDirs.contains(dir)) attachedZipDirs.add(dir);
        attachedZipCounts.put(dir.getAbsolutePath(), fileCount);
        attachedZipKinds.put(dir.getAbsolutePath(), kind);
        if (info != null && !info.isEmpty()) {
            attachedZipInfos.put(dir.getAbsolutePath(), info);
        }
        updateChips();
    }

    /** Inspecao somente leitura de APK (1.3.9), sem extrair/executar. */
    private void inspectApkDialog(File apk) {
        new Thread(() -> {
            String report = apkPackageReport(apk) + "\n\n"
                    + ApkInspector.inspect(apk);
            ui.post(() -> {
                ScrollView sv = new ScrollView(this);
                TextView t = tv(report, 13, TEXT, false);
                t.setTypeface(Typeface.MONOSPACE);
                t.setTextIsSelectable(true);
                t.setPadding(dp(16), dp(8), dp(16), dp(8));
                sv.addView(t);
                new AlertDialog.Builder(this)
                        .setTitle("Inspecionar APK")
                        .setView(sv)
                        .setPositiveButton("Fechar", null)
                        .setNeutralButton("Copiar", (d, w) -> {
                            android.content.ClipboardManager cm =
                                    (android.content.ClipboardManager)
                                    getSystemService(CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(
                                    android.content.ClipData.newPlainText(
                                            "inspecao-apk", report));
                            toast("Relatorio copiado.");
                        }).show();
            });
        }).start();
    }

    private String apkPackageReport(File apkFile) {
        try {
            int flags = android.content.pm.PackageManager.GET_PERMISSIONS
                    | android.content.pm.PackageManager.GET_ACTIVITIES
                    | android.content.pm.PackageManager.GET_SERVICES
                    | android.content.pm.PackageManager.GET_RECEIVERS
                    | android.content.pm.PackageManager.GET_PROVIDERS;
            android.content.pm.PackageInfo pi = getPackageManager()
                    .getPackageArchiveInfo(apkFile.getAbsolutePath(), flags);
            if (pi == null) return "Pacote: manifesto nao lido pelo Android.";
            StringBuilder sb = new StringBuilder();
            String label = pi.packageName;
            if (pi.applicationInfo != null) {
                pi.applicationInfo.sourceDir = apkFile.getAbsolutePath();
                pi.applicationInfo.publicSourceDir = apkFile.getAbsolutePath();
                CharSequence l = pi.applicationInfo.loadLabel(getPackageManager());
                if (l != null && l.length() > 0) label = l.toString();
                sb.append("App: ").append(label).append(" (")
                        .append(pi.packageName).append(")\nVersao: ")
                        .append(pi.versionName == null ? "?" : pi.versionName)
                        .append(" (codigo ").append(pi.getLongVersionCode())
                        .append(")\nAndroid minimo: API ")
                        .append(pi.applicationInfo.minSdkVersion)
                        .append("; alvo: API ")
                        .append(pi.applicationInfo.targetSdkVersion).append("\n");
            }
            sb.append("Componentes: telas ")
                    .append(pi.activities == null ? 0 : pi.activities.length)
                    .append(", servicos ")
                    .append(pi.services == null ? 0 : pi.services.length)
                    .append(", receptores ")
                    .append(pi.receivers == null ? 0 : pi.receivers.length)
                    .append(", provedores ")
                    .append(pi.providers == null ? 0 : pi.providers.length)
                    .append("\n");
            if (pi.requestedPermissions != null) {
                sb.append("Permissoes (").append(pi.requestedPermissions.length)
                        .append("):\n");
                for (String perm : pi.requestedPermissions) {
                    sb.append("- ").append(perm).append("\n");
                }
            }
            return sb.toString().trim();
        } catch (Exception e) {
            return "Pacote: nao consegui ler (" + e.getMessage() + ").";
        }
    }

    /** Resumo do APK: pacote/versão/permissões + estrutura extraída. */
    private String apkSummary(File apkFile, File dest) {
        StringBuilder sb = new StringBuilder();
        if (apkFile != null) {
            try {
                android.content.pm.PackageInfo pi = getPackageManager()
                        .getPackageArchiveInfo(apkFile.getAbsolutePath(),
                                android.content.pm.PackageManager
                                        .GET_PERMISSIONS
                                | android.content.pm.PackageManager
                                        .GET_ACTIVITIES);
                if (pi != null) {
                    String label = "";
                    if (pi.applicationInfo != null) {
                        pi.applicationInfo.sourceDir =
                                apkFile.getAbsolutePath();
                        pi.applicationInfo.publicSourceDir =
                                apkFile.getAbsolutePath();
                        CharSequence l = pi.applicationInfo
                                .loadLabel(getPackageManager());
                        if (l != null) label = l.toString();
                    }
                    sb.append("APK: ").append(label.isEmpty()
                            ? pi.packageName : label)
                            .append(" (").append(pi.packageName)
                            .append(") versão ")
                            .append(pi.versionName == null ? "?"
                                    : pi.versionName)
                            .append(" (código ")
                            .append(pi.getLongVersionCode())
                            .append(").");
                    int acts = pi.activities == null
                            ? 0 : pi.activities.length;
                    sb.append("\nTelas (activities): ").append(acts).append(".");
                    if (pi.requestedPermissions != null
                            && pi.requestedPermissions.length > 0) {
                        sb.append("\nPermissões pedidas (")
                                .append(pi.requestedPermissions.length)
                                .append("): ");
                        int max = Math.min(
                                pi.requestedPermissions.length, 12);
                        for (int i = 0; i < max; i++) {
                            if (i > 0) sb.append(", ");
                            String perm = pi.requestedPermissions[i];
                            sb.append(perm.substring(
                                    perm.lastIndexOf('.') + 1));
                        }
                        if (pi.requestedPermissions.length > max) {
                            sb.append(", ...");
                        }
                        sb.append(".");
                    }
                }
            } catch (Exception ignored) { }
        }
        List<File> all = new ArrayList<>();
        collectAllFiles(dest, all);
        int dex = 0, res = 0, assets = 0, meta = 0;
        boolean manifest = false, arsc = false;
        java.util.Set<String> abis = new java.util.TreeSet<>();
        for (File f : all) {
            String rel = dest.toPath().relativize(f.toPath()).toString()
                    .replace('\\', '/');
            String base = f.getName().toLowerCase();
            if (rel.equals("AndroidManifest.xml")) manifest = true;
            else if (base.startsWith("classes") && base.endsWith(".dex")) dex++;
            else if (rel.equals("resources.arsc")) arsc = true;
            else if (rel.startsWith("res/")) res++;
            else if (rel.startsWith("assets/")) assets++;
            else if (rel.startsWith("META-INF/")) meta++;
            else if (rel.startsWith("lib/")) {
                String[] parts = rel.split("/");
                if (parts.length > 1) abis.add(parts[1]);
            }
        }
        if (sb.length() > 0) sb.append("\n");
        sb.append("Estrutura: AndroidManifest.xml ")
                .append(manifest ? "presente (binário)" : "ausente")
                .append(", ").append(dex).append(" classes*.dex, ")
                .append("resources.arsc ").append(arsc ? "presente" : "ausente")
                .append(", res/ ").append(res).append(" arquivos, assets/ ")
                .append(assets).append(", META-INF/ ").append(meta);
        if (!abis.isEmpty()) {
            sb.append(", lib/ ABIs: ").append(String.join(", ", abis));
        }
        sb.append(".");
        return sb.toString();
    }

    /** Copia um arquivo qualquer para workspace/anexos/ e anexa pra IA. */
    private void attachPhoneFile(Uri uri) {
        String name = queryDisplayName(uri);
        new Thread(() -> {
            try {
                File attached = copyUriToAnexos(uri, name);
                boolean text = ZipImport.isTextName(attached.getName());
                ui.post(() -> {
                    if (!attachedFiles.contains(attached)) {
                        attachedFiles.add(attached);
                    }
                    updateChips();
                    fillSidebar();
                    lastProjectRoot = attached.getParentFile();
                    pushChat("projeto", attached.getParentFile()
                            .getAbsolutePath() + "\n"
                            + "Anexado: " + attached.getName()
                            + " (" + attached.length() + " bytes, em anexos/). "
                            + (text
                                ? "A IA lê o conteúdo na próxima mensagem."
                                : "Arquivo binário: a IA vê nome e tamanho, "
                                    + "não o conteúdo."));
                    openCopiloto(null);
                });
            } catch (Exception e) {
                ui.post(() -> toast("Não consegui anexar: "
                        + e.getMessage()));
            }
        }).start();
    }

    private void collectAllFiles(File dir, List<File> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) {
                if (!f.getName().startsWith(".")) collectAllFiles(f, out);
            } else {
                out.add(f);
            }
        }
    }

    /**
     * Contexto do ZIP extraído para a IA: raiz, árvore com tamanhos e
     * conteúdo dos arquivos de texto principais dentro do orçamento.
     */
    private String zipContextBlock(File root) {
        List<File> all = new ArrayList<>();
        collectAllFiles(root, all);
        StringBuilder sb = new StringBuilder();
        String kind = attachedZipKinds.getOrDefault(
                root.getAbsolutePath(), "ZIP");
        boolean apk = "APK".equals(kind);
        sb.append("\n").append(kind)
                .append(" extraído anexado pelo usuário. Raiz: ")
                .append(relPath(root))
                .append(" (caminhos relativos ao workspace; você pode ler "
                        + "e editar esses arquivos de verdade se ele pedir).\n");
        String info = attachedZipInfos.get(root.getAbsolutePath());
        if (info != null && !info.isEmpty()) {
            sb.append(info).append("\n");
        }
        if (apk) {
            sb.append("Isto é um APK extraído (APK é um ZIP): "
                    + "AndroidManifest.xml, resources.arsc e classes*.dex "
                    + "são binários, não edite como texto. Dá pra ver e "
                    + "editar arquivos de texto em assets/ e res/ crus. "
                    + "Recompilar/reempacotar um APK modificado exige fluxo "
                    + "tipo apktool via Termux; não há edição de smali "
                    + "embutida aqui.\n");
        }
        sb.append("Árvore de arquivos (").append(all.size()).append("):\n");
        List<File> sorted = new ArrayList<>(all);
        sorted.sort((a, b) -> relPath(a).compareToIgnoreCase(relPath(b)));
        for (int i = 0; i < Math.min(sorted.size(), 300); i++) {
            File f = sorted.get(i);
            sb.append("- ").append(relPath(f))
                    .append(" (").append(f.length()).append(" bytes)\n");
        }
        if (sorted.size() > 300) {
            sb.append("- ... e mais ").append(sorted.size() - 300)
                    .append(" arquivos (use list_files/read_file).\n");
        }
        List<File> readable = new ArrayList<>();
        for (File f : all) {
            String rel = relPath(f);
            if (ZipImport.isTextName(f.getName())
                    && !(apk && f.getName().toLowerCase().endsWith(".xml"))
                    && !ZipImport.isNoisePath(rel)
                    && f.length() <= 200_000) {
                readable.add(f);
            }
        }
        readable.sort((a, b) -> {
            int pa = ZipImport.priority(relPath(a));
            int pb = ZipImport.priority(relPath(b));
            if (pa != pb) return Integer.compare(pa, pb);
            return Long.compare(a.length(), b.length());
        });
        int budget = 30000;
        int used = 0;
        boolean truncated = false;
        for (File f : readable) {
            if (used >= budget) { truncated = true; break; }
            try {
                String content = readText(f);
                int room = budget - used;
                sb.append("\nArquivo do ").append(kind).append(": ").append(relPath(f))
                        .append("\n```\n");
                if (content.length() > room) {
                    sb.append(content, 0, room)
                            .append("\n... (truncado pelo limite de contexto)");
                    used = budget;
                    truncated = true;
                } else {
                    sb.append(content);
                    used += content.length();
                }
                sb.append("\n```\n");
            } catch (Exception ignored) { }
        }
        if (truncated) {
            sb.append("\n(Nem tudo coube no contexto; use read_file nos "
                    + "caminhos da árvore para ler o restante.)\n");
        }
        return sb.toString();
    }

    private void attachWorkspaceFile() {
        List<String> files = new ArrayList<>();
        collectFiles(workspace, files);
        Collections.sort(files);
        if (files.isEmpty()) { toast("Workspace vazio."); return; }
        String[] names = files.subList(0, Math.min(files.size(), 100))
                .toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle("Anexar arquivo")
                .setItems(names, (d, w) -> {
                    File f = new File(workspace, names[w]);
                    if (isContainerFile(f.getName())) {
                        boolean apk = f.getName().toLowerCase()
                                .endsWith(".apk");
                        startExtract(f.getName(),
                                () -> new FileInputStream(f),
                                f.getParentFile(), true,
                                containerKind(f.getName()), apk ? f : null);
                        return;
                    }
                    if (!attachedFiles.contains(f)) attachedFiles.add(f);
                    toast("Anexado: " + names[w]);
                    updateChips();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void startDictation() {
        Intent i = new Intent(
                android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "pt-BR");
        i.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT,
                "Fale o pedido para o Copiloto");
        try {
            startActivityForResult(i, REQ_SPEECH);
        } catch (Exception e) {
            toast("Ditado por voz indisponível neste aparelho.");
        }
    }

    /**
     * 1.4.2: toda foto/imagem/print anexada abre esta escolha.
     * OCR Offline le o texto no aparelho (Tesseract via Termux);
     * Visao Nativa manda a imagem pro modelo que enxerga; Hibrido
     * manda os dois. Com a MK IA (sem visao), OCR e o recomendado.
     */
    private void showImageModeModal(Uri uri) {
        String name = queryDisplayName(uri);
        boolean mkIa = AiEngine.PROVIDER_MKIA.equals(currentProvider());
        String suggested = OcrTools.defaultMode(mkIa);
        LinearLayout root = col();
        root.setPadding(dp(20), dp(16), dp(20), dp(8));
        TextView title = tv("Enviar imagem como...", 20, TEXT, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title);
        TextView sub = tv(name + "  \u00b7  " + selectedModelName(),
                13, MUTED, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(6), 0, 0);
        root.addView(sub);
        if (mkIa) {
            TextView warn = tv("A MK IA não enxerga imagem: "
                    + "OCR é o recomendado.", 13, GREEN, true);
            warn.setGravity(Gravity.CENTER);
            warn.setPadding(0, dp(8), 0, 0);
            root.addView(warn);
        }
        LinearLayout cards = row();
        cards.setPadding(0, dp(16), 0, dp(8));
        AlertDialog[] holder = new AlertDialog[1];
        String[][] defs = {
                {OcrTools.MODE_OCR, "OCR", "Offline",
                        "Lê só o texto do print, no aparelho, sem internet."},
                {OcrTools.MODE_VISION, "Visão", "Nativa",
                        "Manda a imagem pro modelo que enxerga."},
                {OcrTools.MODE_HYBRID, "Híbrido", "Ambos",
                        "Imagem + texto lido, juntos na mesma mensagem."}};
        for (int i = 0; i < defs.length; i++) {
            String[] def = defs[i];
            boolean sel = def[0].equals(suggested);
            LinearLayout card = col();
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(10), dp(14), dp(10), dp(14));
            card.setMinimumHeight(dp(168));
            android.graphics.drawable.GradientDrawable bg =
                    new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dp(16));
            bg.setColor(sel ? ACCENT : Color.parseColor("#3A3D41"));
            bg.setStroke(dp(sel ? 2 : 1), sel ? GREEN : BORDER);
            card.setBackground(bg);
            card.setContentDescription(def[1] + " " + def[2] + ": " + def[3]
                    + (sel ? " (recomendado)" : ""));
            TextView t1 = tv(def[1], 18, Color.WHITE, true);
            t1.setGravity(Gravity.CENTER);
            card.addView(t1);
            TextView t2 = tv(def[2], 13, sel ? Color.WHITE : GREEN, true);
            t2.setGravity(Gravity.CENTER);
            card.addView(t2);
            TextView t3 = tv(def[3], 11, sel ? Color.WHITE : MUTED, false);
            t3.setGravity(Gravity.CENTER);
            t3.setPadding(0, dp(8), 0, 0);
            card.addView(t3);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(10);
            card.setLayoutParams(lp);
            card.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                sendImageMode(uri, name, def[0]);
            });
            cards.addView(card);
        }
        root.addView(cards);
        holder[0] = new AlertDialog.Builder(this)
                .setView(root)
                .setNegativeButton("Cancelar", null)
                .create();
        holder[0].show();
    }

    private void sendImageMode(Uri uri, String name, String mode) {
        boolean mkIa = AiEngine.PROVIDER_MKIA.equals(currentProvider());
        if (!OcrTools.MODE_OCR.equals(mode) && !OcrTools.visionWorks(mkIa)) {
            new AlertDialog.Builder(this)
                    .setTitle("MK IA não enxerga imagem")
                    .setMessage(OcrTools.visionWarning())
                    .setPositiveButton("Usar OCR Offline",
                            (d, w) -> sendImageMode(uri, name,
                                    OcrTools.MODE_OCR))
                    .setNegativeButton("Cancelar", null)
                    .show();
            return;
        }
        String question = aiDraft.trim();
        aiDraft = "";
        if (aiInput != null) aiInput.setText("");
        if (OcrTools.MODE_VISION.equals(mode)) {
            analyzeAttachedImageVision(uri, name, question, null);
            return;
        }
        // OCR ou Hibrido: le o texto primeiro, offline.
        pushChat("sistema", "Lendo o texto da imagem offline (OCR)...");
        new Thread(() -> {
            try {
                File img = copyUriToInternal(uri, name);
                String out = runTermuxCaptureBlocking(
                        OcrTools.tesseractCommand(img.getAbsolutePath()), 120);
                if (OcrTools.isMissing(out)) {
                    ui.post(() -> offerInstallOcr(uri, name, mode, question));
                    return;
                }
                String text = OcrTools.parseOutput(out);
                if (text == null) {
                    if (OcrTools.MODE_HYBRID.equals(mode)) {
                        pushChat("sistema", OcrTools.emptyTextError()
                                + " Vou mandar só a imagem (Visão).");
                        ui.post(() -> analyzeAttachedImageVision(
                                uri, name, question, null));
                    } else {
                        pushChat("sistema", OcrTools.emptyTextError());
                    }
                    return;
                }
                String msg = OcrTools.buildMessage(mode, name, question, text);
                if (OcrTools.MODE_HYBRID.equals(mode)) {
                    ui.post(() -> analyzeAttachedImageVision(
                            uri, name, question, msg));
                } else {
                    ui.post(() -> sendAi(msg, null));
                }
            } catch (Exception e) {
                pushChat("sistema", "Não consegui ler o texto da imagem: "
                        + e.getMessage() + ". Nada foi inventado; "
                        + "tente de novo ou use Visão Nativa.");
            }
        }).start();
    }

    private void offerInstallOcr(Uri uri, String name, String mode,
                                 String question) {
        new AlertDialog.Builder(this)
                .setTitle("Instalar leitor de texto")
                .setMessage(OcrTools.missingError())
                .setPositiveButton("Instalar OCR", (d, w) -> {
                    pushChat("sistema", "Instalando o leitor de texto "
                            + "no Termux (uma vez só)...");
                    new Thread(() -> {
                        String out = runTermuxCaptureBlocking(
                                OcrTools.installCommand(), 600);
                        if (out != null && out.contains("OCR-INSTALADO")) {
                            pushChat("sistema", "Leitor de texto instalado. "
                                    + "Lendo a imagem...");
                            ui.post(() -> {
                                aiDraft = question;
                                sendImageMode(uri, name, mode);
                            });
                        } else {
                            pushChat("sistema", "Não consegui instalar o "
                                    + "leitor de texto. Confira o Termux "
                                    + "e a internet e tente de novo. "
                                    + "Saída: " + out);
                        }
                    }).start();
                })
                .setNegativeButton("Agora não", null)
                .show();
    }

    private File copyUriToInternal(Uri uri, String name) throws Exception {
        File dir = new File(internalDir(), "ocr");
        dir.mkdirs();
        String safe = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (!isImageName(safe)) safe = safe + ".jpg";
        File dest = new File(dir, safe);
        try (InputStream in = getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(dest)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
        }
        return dest;
    }

    private void analyzeAttachedImageVision(Uri uri, String name,
                                            String question,
                                            String hybridPrompt) {
        if (apiKey() == null) {
            toast("Configure a chave primeiro para analisar imagem.");
            openArea("config");
            return;
        }
        if (!freeModelGuard()) {
            toast("Modelo não confirmado como grátis. Nada foi enviado.");
            return;
        }
        String q = question == null || question.trim().isEmpty()
                ? "Descreva esta imagem/print e aponte problemas visíveis."
                : question.trim();
        String prompt = hybridPrompt != null ? hybridPrompt : q;
        pushChat("user", "[imagem anexada] " + q
                + (hybridPrompt != null ? " (híbrido: imagem + OCR)" : ""));
        new Thread(() -> {
            try {
                byte[] bytes;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    bytes = readAll(in);
                }
                if (bytes.length > 8_000_000) {
                    throw new Exception("imagem maior que 8 MB");
                }
                AiEngine.resetUsage();
                String reply = AiEngine.chatVision(currentProvider(),
                        currentBaseUrl(), currentModel(), apiKey(),
                        "Você é o Copiloto MK. Responda em português "
                                + "brasileiro, direto e útil."
                                + skillsPromptBlock(q),
                        prompt, bytes);
                recordUsage(prompt.length() + reply.length());
                chatDisplay.add(new String[]{"assistant", reply,
                        selectedModelName()});
                aiHistory.add(new String[]{"user", prompt});
                aiHistory.add(new String[]{"assistant", reply});
                saveSession();
                ui.post(this::renderChat);
            } catch (Exception e) {
                pushChat("sistema", "Não consegui analisar a imagem: "
                        + e.getMessage()
                        + " (o modelo atual pode não ter visão; troque "
                        + "para um com selo visão no seletor, ou use "
                        + "OCR Offline).");
            }
        }).start();
    }

    private String autonomyHint(String a) {
        switch (a) {
            case "manual":
                return "Manual: a IA só sugere, quem escreve é você.";
            case "autonomo":
                return "Autônomo 100%: a IA faz tudo e te manda o APK.";
            default:
                return "Copiloto: a IA propõe e você aprova cada passo.";
        }
    }

    private String modeHint(String m) {
        switch (m) {
            case "perguntar":
                return "Perguntar: só responde, não mexe em nada.";
            case "editar":
                return "Editar: mexe no arquivo atual, com tua aprovação.";
            default:
                return "Agente: cria/edita vários arquivos e roda comandos.";
        }
    }

    private String modeDescription(String mode) {
        switch (mode) {
            case "perguntar": return "Perguntar: só responde, não edita nada.";
            case "editar": return "Editar: propõe mudanças no arquivo atual, você aprova o diff.";
            default: return "Agente: cria/edita vários arquivos e roda comandos, sempre pedindo aprovação.";
        }
    }

    private void updateChips() {
        if (sessionRestoreDone && !chatDisplay.isEmpty()) saveSession();
        if (aiChipsRow == null) return;
        aiChipsRow.removeAllViews();
        for (File zipDir : new ArrayList<>(attachedZipDirs)) {
            int count = attachedZipCounts.containsKey(zipDir.getAbsolutePath())
                    ? attachedZipCounts.get(zipDir.getAbsolutePath()) : 0;
            String kind = attachedZipKinds.getOrDefault(
                    zipDir.getAbsolutePath(), "ZIP");
            String display = zipDir.getName();
            if ("APK".equals(kind) && display.endsWith("-apk")) {
                display = display.substring(0, display.length() - 4);
            }
            LinearLayout zc = chipBox(kind + ": " + display
                    + " (" + count + " arquivos)",
                    "Ver projeto " + display,
                    v -> openProjectViewer(zipDir),
                    v -> {
                        attachedZipDirs.remove(zipDir);
                        attachedZipCounts.remove(zipDir.getAbsolutePath());
                        attachedZipKinds.remove(zipDir.getAbsolutePath());
                        attachedZipInfos.remove(zipDir.getAbsolutePath());
                        updateChips();
                    });
            aiChipsRow.addView(zc);
        }
        for (File attached : new ArrayList<>(attachedFiles)) {
            LinearLayout ac = chipBox("anexo: " + attached.getName(),
                    "Ver projeto do anexo " + attached.getName(),
                    v -> openProjectViewer(attached.getParentFile()),
                    v -> {
                        attachedFiles.remove(attached);
                        updateChips();
                    });
            aiChipsRow.addView(ac);
        }
        if (suggestedSkill != null && !isSkillActive(suggestedSkill)) {
            final Skills.Skill sk = suggestedSkill;
            LinearLayout sc = chipBox("Ativar skill " + sk.name
                    + " \u00b7 ~" + sk.tokenEstimate() + " tokens",
                    "Ativar a skill " + sk.name,
                    v -> {
                        setSkillActive(sk, true);
                        suggestedSkill = null;
                        pushChat("sistema", "Skill \"" + sk.name
                                + "\" ativada por você.");
                        updateChips();
                    },
                    v -> {
                        dismissedSkillIds.add(sk.id);
                        suggestedSkill = null;
                        updateChips();
                    });
            aiChipsRow.addView(sc);
        }
        if (aiChipsRow.getParent() instanceof View) {
            ((View) aiChipsRow.getParent()).setVisibility(
                    attachedFiles.isEmpty() && attachedZipDirs.isEmpty()
                            && suggestedSkill == null
                            ? View.GONE : View.VISIBLE);
        }
    }

    private TextView chip(String text) {
        TextView t = tv(text, 11, TEXT, false);
        t.setSingleLine(true);
        t.setBackgroundColor(Color.parseColor("#3A3D41"));
        t.setPadding(dp(8), dp(4), dp(8), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    /** Chip com corpo tocavel (abre) e x separado (remove). */
    private LinearLayout chipBox(String label, String desc,
                                 View.OnClickListener open,
                                 View.OnClickListener remove) {
        LinearLayout box = row();
        box.setBackgroundColor(Color.parseColor("#3A3D41"));
        box.setPadding(dp(8), dp(2), dp(2), dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        box.setLayoutParams(lp);
        TextView body = tv(label, 11, TEXT, false);
        body.setSingleLine(true);
        body.setPadding(dp(2), dp(6), dp(4), dp(6));
        body.setClickable(true);
        body.setContentDescription(desc);
        body.setOnClickListener(open);
        box.addView(body);
        TextView x = tv("×", 14, MUTED, true);
        x.setPadding(dp(8), dp(4), dp(8), dp(4));
        x.setClickable(true);
        x.setContentDescription("Remover anexo");
        x.setOnClickListener(remove);
        box.addView(x);
        return box;
    }

    private String selectedText() {
        if (editor == null) return "";
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        if (s < 0 || e < 0 || s == e) return "";
        return editor.getText().subSequence(Math.min(s, e), Math.max(s, e)).toString();
    }

    private void renderChat() {
        if (chatMessages == null) return;
        try {
            renderChatInner();
        } catch (Throwable t) {
            log("renderChat falhou: " + t);
        }
    }

    private void renderChatInner() {
        chatMessages.removeAllViews();
        if (chatDisplay.isEmpty() && apiKey() != null) {
            TextView greet = tv("Oi, MK. O que vamos construir?", 16,
                    TEXT, false);
            greet.setPadding(dp(4), dp(16), dp(4), dp(8));
            chatMessages.addView(greet);
        }
        for (String[] m : new ArrayList<>(chatDisplay)) {
            if ("cacapedido".equals(m[0])) addHuntApprovalBubble(m[1]);
            else if ("cacaprogresso".equals(m[0])) addHuntProgressBubble(m[1]);
            else if ("termuxerro".equals(m[0])) addTermuxErrorBubble(m[1]);
            else if ("caca".equals(m[0])) addHuntResultBubble(m[1]);
            else if ("projeto".equals(m[0])) addProjectBubble(m[1]);
            else if ("apk".equals(m[0])) addApkBubble(m[1]);
            else if ("compilapedido".equals(m[0])) addCompileRequestBubble(m[1]);
            else if ("builderro".equals(m[0])) addBuildErrorBubble(m[1]);
            else if ("buildtermuxerro".equals(m[0]))
                addBuildTermuxErrorBubble(m[1]);
            else if ("plano".equals(m[0])) addPlanBubble(m);
            else if ("iaerro".equals(m[0])) addEmptyReplyBubble(m[1]);
            else if ("crash".equals(m[0])) addCrashBubble(m[1]);
            else if (m.length > 2) addBubble(m[0], m[1], m[2]);
            else addBubble(m[0], m[1]);
        }
        if (chatScroll != null) {
            chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void addBubble(String role, String text) {
        addBubble(role, text, null);
    }

    private void addBubble(String role, String text, String modelUsed) {
        if ("testreport".equals(role)) {
            addTestReportBubble(text);
            return;
        }
        if ("sistema".equals(role)) {
            // Passo do agente: cartao compacto, expansivel se for longo
            LinearLayout card = row();
            card.setBackgroundColor(Color.parseColor("#252526"));
            card.setPadding(dp(10), dp(6), dp(10), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            lp.rightMargin = dp(24);
            card.setLayoutParams(lp);
            String lower = text.toLowerCase();
            boolean stepError = lower.contains("erro") || lower.contains("falh")
                    || lower.contains("rejeit") || lower.contains("bloquead")
                    || lower.contains("não consegui");
            boolean stepOk = lower.contains("conclu") || lower.contains("aprovado")
                    || lower.contains("aplicado")
                    || lower.contains("executado") || lower.contains("pronto")
                    || lower.contains("compilado") || lower.contains("criado");
            TextView stepIcon = tv(stepError ? "✕" : stepOk ? "✓" : "›",
                    14, stepError ? RED : stepOk ? GREEN : MUTED, true);
            stepIcon.setPadding(0, 0, dp(8), 0);
            card.addView(stepIcon);
            View bar = new View(this);
            bar.setBackgroundColor(stepError ? RED : ACCENT);
            LinearLayout.LayoutParams barLp =
                    new LinearLayout.LayoutParams(dp(3), dp(28));
            barLp.rightMargin = dp(8);
            card.addView(bar, barLp);
            boolean longText = text.length() > 160;
            TextView body = tv(longText ? text.substring(0, 160) + "…" : text,
                    12, MUTED, false);
            body.setTextIsSelectable(true);
            card.addView(body, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (longText) {
                card.setClickable(true);
                boolean[] expanded = {false};
                card.setOnClickListener(v -> {
                    expanded[0] = !expanded[0];
                    body.setText(expanded[0] ? text
                            : text.substring(0, 160) + "…");
                });
            }
            chatMessages.addView(card);
            return;
        }
        boolean user = "user".equals(role);
        LinearLayout bubble = col();
        bubble.setBackgroundColor(user
                ? Color.parseColor("#0E639C") : BG);
        bubble.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        if (user) lp.leftMargin = dp(56);
        else lp.rightMargin = dp(16);
        bubble.setLayoutParams(lp);
        if (!user) bubble.addView(tv("Copiloto MK", 11, MUTED, true));
        if (!user && text.trim().isEmpty()) {
            bubble.addView(tv("Escrevendo...", 13, MUTED, false));
        }
        // Texto com blocos de codigo ``` copiaveis
        String[] segments = text.split("```", -1);
        for (int i = 0; i < segments.length; i++) {
            String seg = segments[i];
            if (i % 2 == 1) {
                String code = seg;
                String lang = "";
                int nl = code.indexOf('\n');
                if (nl >= 0 && !code.substring(0, nl).contains(" ")) {
                    lang = code.substring(0, nl).trim();
                    code = code.substring(nl + 1);
                }
                code = code.replaceAll("\\s+$", "");
                if (code.isEmpty()) continue;
                LinearLayout codeBox = col();
                codeBox.setBackgroundColor(Color.parseColor("#111111"));
                codeBox.setPadding(dp(10), dp(8), dp(10), dp(8));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.topMargin = dp(6);
                clp.bottomMargin = dp(6);
                codeBox.setLayoutParams(clp);
                if (!lang.isEmpty()) {
                    codeBox.addView(tv(lang, 10, MUTED, true));
                }
                TextView codeTv = tv(code, 12, TEXT, false);
                codeTv.setTypeface(android.graphics.Typeface.MONOSPACE);
                codeTv.setTextIsSelectable(true);
                codeBox.addView(codeTv);
                final String codeFinal = code;
                Button copy = btn("Copiar código", v -> {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager)
                                    getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData
                                .newPlainText("codigo", codeFinal));
                        toast("Código copiado.");
                    }
                });
                copy.setTextSize(12);
                LinearLayout codeActions = row();
                codeActions.addView(copy, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(46)));
                Button apply = btn("Aplicar no arquivo", v -> {
                    if (activeDoc == null) {
                        toast("Abra um arquivo no editor primeiro.");
                        return;
                    }
                    new AlertDialog.Builder(this)
                            .setTitle("Aplicar código")
                            .setMessage("Substituir o conteúdo de "
                                    + activeDoc.name + " por este bloco?")
                            .setPositiveButton("Aplicar", (d2, w2) -> {
                                activeDoc.text = codeFinal;
                                activeDoc.dirty = true;
                                loadActiveIntoEditor();
                                toast("Código aplicado em "
                                        + activeDoc.name
                                        + " (não salvo ainda).");
                            })
                            .setNegativeButton("Cancelar", null).show();
                });
                apply.setTextSize(12);
                LinearLayout.LayoutParams applyLp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
                applyLp.leftMargin = dp(8);
                codeActions.addView(apply, applyLp);
                if ("mermaid".equalsIgnoreCase(lang)) {
                    Button diagram = accentBtn("Ver diagrama", v ->
                            showMermaidPreview("Mermaid", codeFinal));
                    diagram.setTextSize(12);
                    LinearLayout.LayoutParams diagramLp =
                            new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                    dp(48));
                    diagramLp.leftMargin = dp(8);
                    codeActions.addView(diagram, diagramLp);
                }
                codeBox.addView(codeActions);
                bubble.addView(codeBox);
            } else if (!seg.trim().isEmpty()) {
                TextView body = tv(seg.trim(), 14, TEXT, false);
                body.setTextIsSelectable(true);
                body.setPadding(0, dp(4), 0, 0);
                bubble.addView(body);
            }
        }
        if (!user && modelUsed != null && !modelUsed.isEmpty()) {
            TextView footer = tv("modelo: " + modelUsed, 10, MUTED, false);
            footer.setPadding(0, dp(6), 0, 0);
            bubble.addView(footer);
        }
        chatMessages.addView(bubble);
    }

    private void addApkBubble(String data) {
        String[] parts = data.split("\\|", -1);
        File apk = new File(parts[0]);
        String appName = parts.length > 1 ? parts[1] : apk.getName();
        long size = parts.length > 3 ? Long.parseLong(parts[3]) : apk.length();
        LinearLayout bubble = col();
        bubble.setBackgroundColor(Color.parseColor("#14351F"));
        bubble.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        bubble.setLayoutParams(lp);
        bubble.addView(tv("APK pronto", 11, GREEN, true));
        bubble.addView(tv(appName, 16, Color.WHITE, true));
        bubble.addView(tv(apk.getName() + "  ·  " + (size / 1024) + " KB",
                13, TEXT, false));
        LinearLayout actions = row();
        actions.setPadding(0, dp(8), 0, 0);
        actions.addView(accentBtn("Instalar", v -> installApk(apk)),
                new LinearLayout.LayoutParams(0, dp(48), 1));
        View g1 = new View(this);
        g1.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(g1);
        actions.addView(btn("Compartilhar", v -> shareApk(apk)),
                new LinearLayout.LayoutParams(0, dp(48), 1));
        View g2 = new View(this);
        g2.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(g2);
        actions.addView(btn("Downloads", v -> saveApkToDownloads(apk)),
                new LinearLayout.LayoutParams(0, dp(48), 1));
        bubble.addView(actions);
        chatMessages.addView(bubble);
    }

    /** Cartao: compilar pedido no chat (Perguntar/Manual/Copiloto). */
    private void addCompileRequestBubble(String data) {
        int nl = data.indexOf('\n');
        String path = nl >= 0 ? data.substring(0, nl) : data;
        String kind = nl >= 0 ? data.substring(nl + 1) : "";
        File project = new File(path);
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#252526"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(24);
        card.setLayoutParams(lp);
        String msg = "perguntar".equals(kind)
                ? "Você está no modo Perguntar, que só conversa e não "
                        + "executa nada. Quer que eu troque para Agente e "
                        + "compile o " + project.getName() + " agora?"
                : "manual".equals(kind)
                        ? "Compilar o " + project.getName() + " no Termux? "
                                + "No Manual eu só compilo se você confirmar."
                        : "Aprovar compilar o " + project.getName()
                                + " no Termux e entregar o APK aqui?";
        card.addView(tv(msg, 13, TEXT, false));
        LinearLayout actions = row();
        actions.setPadding(0, dp(8), 0, 0);
        Button go = accentBtn("Compilar agora", v -> {
            v.setEnabled(false);
            prefs.edit().putString("aiMode", "agente").apply();
            startLocalCompile(project);
            buildUi();
        });
        go.setTextSize(13);
        actions.addView(go, new LinearLayout.LayoutParams(0, dp(48), 1));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(gap);
        Button cancel = btn("Cancelar", v -> {
            v.setEnabled(false);
            go.setEnabled(false);
            pushChat("sistema", "Compilação cancelada. Nada foi rodado.");
        });
        cancel.setTextSize(13);
        actions.addView(cancel, new LinearLayout.LayoutParams(0, dp(48), 1));
        card.addView(actions);
        chatMessages.addView(card);
    }

    /** Cartao de erro de build com log e IA corrigir. */
    private void openTermuxApp() {
        Intent i = getPackageManager()
                .getLaunchIntentForPackage("com.termux");
        if (i != null) startActivity(i);
        else toast("Não consegui abrir o Termux.");
    }

    private void addBuildTermuxErrorBubble(String text) {
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#3A1F1F"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(24);
        card.setLayoutParams(lp);
        card.addView(tv("O Termux não executou", 14, Color.WHITE, true));
        TextView body = tv(text, 12, TEXT, false);
        body.setTextIsSelectable(true);
        body.setPadding(0, dp(6), 0, dp(8));
        card.addView(body);
        LinearLayout actions = row();
        Button open = accentBtn("Abrir o Termux", v -> openTermuxApp());
        open.setTextSize(13);
        actions.addView(open, new LinearLayout.LayoutParams(0, dp(48), 1));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(gap);
        Button test = btn("Testar ponte", v -> termuxInstructions());
        test.setTextSize(13);
        actions.addView(test, new LinearLayout.LayoutParams(0, dp(48), 1));
        card.addView(actions);
        Button retry = btn("Tentar de novo", v -> compileApk(false));
        retry.setTextSize(13);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        rlp.topMargin = dp(8);
        card.addView(retry, rlp);
        chatMessages.addView(card);
    }

    // ------------------------------------------------- log pro Duck
    private String sysProp(String key) {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            Object v = c.getMethod("get", String.class, String.class)
                    .invoke(null, key, "");
            return v == null ? "" : v.toString();
        } catch (Throwable e) {
            return "";
        }
    }

    private String appVersionLabel() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            return pi.versionName + " (versionCode " + pi.versionCode + ")";
        } catch (Throwable e) {
            return "1.3.3 (versionCode 24)";
        }
    }

    private String duckReport() {
        StringBuilder sb = new StringBuilder();
        java.util.TimeZone tz = java.util.TimeZone.getDefault();
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss", java.util.Locale.US);
        sb.append("=== LOG PRO DUCK — Code Mobile MK ===\n");
        sb.append("Gerado em: ").append(fmt.format(new java.util.Date()))
                .append(" (fuso ").append(tz.getID()).append(")\n");
        // Registra antes de medir, pra contagem bater com a
        // linha do tempo que vai no fim do relatorio.
        diag("duck", "relatorio gerado");
        try {
            DiagLog dl = diagLogInstance();
            String since = dl.since();
            long bytes = dl.sizeBytes();
            sb.append("Log desde: ")
                    .append(since == null ? "(log vazio)" : since)
                    .append(" | Eventos: ").append(dl.eventCount())
                    .append(" | Tamanho: ")
                    .append(bytes < 1024 ? bytes + " B"
                            : (bytes / 1024) + " KB")
                    .append("\n");
        } catch (Throwable ignored) { }
        try {
            android.content.pm.PackageInfo pi = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            sb.append("Code Mobile MK: ").append(pi.versionName)
                    .append(" (versionCode ").append(pi.versionCode)
                    .append(")\n");
        } catch (Throwable ignored) { }
        sb.append("Celular: ").append(android.os.Build.MANUFACTURER)
                .append(" ").append(android.os.Build.MODEL)
                .append(" (codinome ").append(android.os.Build.DEVICE)
                .append(", produto ").append(android.os.Build.PRODUCT)
                .append(")\n");
        sb.append("Android: ").append(android.os.Build.VERSION.RELEASE)
                .append(" (API ").append(android.os.Build.VERSION.SDK_INT)
                .append("), build ").append(android.os.Build.DISPLAY)
                .append("\n");
        String miui = sysProp("ro.miui.ui.version.name");
        String hyper = sysProp("ro.mi.os.version.name");
        sb.append("MIUI: ").append(miui.isEmpty() ? "(não detectado)" : miui);
        if (!hyper.isEmpty()) sb.append(" | HyperOS: ").append(hyper);
        sb.append("\n");
        android.util.DisplayMetrics dm =
                getResources().getDisplayMetrics();
        sb.append("Tela: ").append(dm.widthPixels).append("x")
                .append(dm.heightPixels).append(" px, densidade ")
                .append(dm.density).append(" (").append(dm.densityDpi)
                .append(" dpi), fonte ")
                .append(getResources().getConfiguration().fontScale)
                .append(", orientação ")
                .append(landscape() ? "paisagem" : "retrato").append("\n");
        try {
            android.content.Intent batt = registerReceiver(null,
                    new android.content.IntentFilter(
                            android.content.Intent.ACTION_BATTERY_CHANGED));
            if (batt != null) {
                int level = batt.getIntExtra(
                        android.os.BatteryManager.EXTRA_LEVEL, -1);
                int scale = batt.getIntExtra(
                        android.os.BatteryManager.EXTRA_SCALE, 100);
                int status = batt.getIntExtra(
                        android.os.BatteryManager.EXTRA_STATUS, -1);
                sb.append("Bateria: ")
                        .append(scale > 0 ? (level * 100 / scale) : level)
                        .append("%")
                        .append(status == android.os.BatteryManager
                                .BATTERY_STATUS_CHARGING
                                || status == android.os.BatteryManager
                                        .BATTERY_STATUS_FULL
                                ? " (carregando)" : "")
                        .append("\n");
            }
        } catch (Throwable ignored) { }
        try {
            android.os.StatFs st = new android.os.StatFs(
                    workspace.getAbsolutePath());
            sb.append("Armazenamento livre: ")
                    .append(st.getAvailableBytes() / (1024 * 1024))
                    .append(" MB de ")
                    .append(st.getTotalBytes() / (1024 * 1024))
                    .append(" MB\n");
        } catch (Throwable ignored) { }
        try {
            android.net.ConnectivityManager cm =
                    (android.net.ConnectivityManager) getSystemService(
                            CONNECTIVITY_SERVICE);
            android.net.Network net = cm == null ? null
                    : cm.getActiveNetwork();
            android.net.NetworkCapabilities caps = net == null ? null
                    : cm.getNetworkCapabilities(net);
            String rede = caps == null ? "sem rede"
                    : caps.hasTransport(android.net.NetworkCapabilities
                            .TRANSPORT_WIFI) ? "Wi-Fi"
                    : caps.hasTransport(android.net.NetworkCapabilities
                            .TRANSPORT_CELLULAR) ? "dados móveis"
                    : "outra";
            sb.append("Rede: ").append(rede).append("\n");
        } catch (Throwable e) {
            sb.append("Rede: (não consegui ler)\n");
        }
        sb.append("Workspace: ").append(workspace.getAbsolutePath())
                .append("\n");
        File proj = null;
        try { proj = findProjectRoot(); } catch (Throwable ignored) { }
        sb.append("Projeto atual: ")
                .append(proj == null ? "(nenhum)" : proj.getAbsolutePath())
                .append("\n");
        sb.append("Autonomia: ")
                .append(prefs.getString("autonomy", "copiloto"))
                .append(" | Modo: ").append(aiMode())
                .append(" | Provedor: ")
                .append(prefs.getString("provider", "?"))
                .append(" | Modelo: ").append(selectedModelName())
                .append(" | Chave configurada: ")
                .append(apiKey() != null ? "sim" : "não")
                .append(" (valor nunca entra no log)\n");
        try {
            StringBuilder sk = new StringBuilder();
            for (Skills.Skill one : activeSkills()) {
                if (sk.length() > 0) sk.append(", ");
                sk.append(one.name);
            }
            sb.append("Skills ativas (").append(activeSkills().size())
                    .append("): ").append(sk).append("\n");
        } catch (Throwable ignored) { }
        sb.append("Compilação rodando agora: ")
                .append(COMPILE_GUARD.get() ? "sim" : "não")
                .append(" | Ferramentas prontas (pref): ")
                .append(prefs.getBoolean("termuxToolsReady", false))
                .append("\n");
        // Termux
        try {
            android.content.pm.PackageInfo ti = getPackageManager()
                    .getPackageInfo("com.termux", 0);
            sb.append("Termux: instalado, versão ").append(ti.versionName)
                    .append(" (").append(ti.versionCode).append(")\n");
        } catch (Throwable e) {
            sb.append("Termux: NÃO instalado\n");
        }
        String overlay = "(não detectável)";
        try {
            android.content.Context tc = createPackageContext(
                    "com.termux", 0);
            overlay = android.provider.Settings.canDrawOverlays(tc)
                    ? "permitida" : "NÃO permitida";
        } catch (Throwable ignored) { }
        sb.append("Permissões:\n");
        sb.append("  arquivos (todos): ")
                .append(android.os.Environment
                        .isExternalStorageManager() ? "sim" : "não")
                .append("\n");
        sb.append("  RUN_COMMAND Termux: ")
                .append(termuxPermissionGranted() ? "sim" : "não")
                .append("\n");
        sb.append("  notificações: ").append(
                android.os.Build.VERSION.SDK_INT < 33
                        || checkSelfPermission(
                                "android.permission.POST_NOTIFICATIONS")
                                == PackageManager.PERMISSION_GRANTED
                        ? "sim" : "não").append("\n");
        sb.append("  instalar pacotes: ")
                .append(getPackageManager().canRequestPackageInstalls()
                        ? "sim" : "não").append("\n");
        sb.append("  sobreposição do Termux: ").append(overlay)
                .append("\n");
        // Ultimos eventos do chat: so tipo/tamanho, sem conteudo.
        sb.append("\n--- Últimos eventos do chat (tipo/tamanho) ---\n");
        java.util.List<String[]> snap = new ArrayList<>(chatDisplay);
        for (int i = Math.max(0, snap.size() - 30);
                i < snap.size(); i++) {
            String[] m = snap.get(i);
            sb.append("  ").append(m[0]).append(" len=")
                    .append(m.length > 1 && m[1] != null
                            ? m[1].length() : 0).append("\n");
        }
        File crash = crashLogFile();
        if (crash.exists() && crash.length() > 0) {
            sb.append("\n--- Último crash ---\n");
            try { sb.append(readText(crash)).append("\n"); }
            catch (Throwable ignored) { }
        }
        sb.append("\n--- Linha do tempo (cada evento com data/hora) ---\n");
        sb.append(diagLogInstance().readAll());
        sb.append("=== FIM DO LOG ===\n");
        return DiagLog.redact(sb.toString());
    }

    private void showDuckLog() {
        new Thread(() -> {
            final String report = duckReport();
            String stamp = new java.text.SimpleDateFormat(
                    "yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(new java.util.Date());
            final File out = new File(workspace,
                    "log-duck-" + stamp + ".txt");
            final boolean saved = writeText(out, report);
            ui.post(() -> {
                LinearLayout root = col();
                root.setPadding(dp(16), dp(8), dp(16), dp(16));
                root.addView(tv("Log pro Duck", 17, Color.WHITE, true));
                root.addView(tv(saved
                        ? "Salvo em " + out.getName()
                                + " no workspace. Copia tudo e cola no "
                                + "chat com o Duck, ou compartilha o "
                                + "arquivo. Sem chave/token/senha: "
                                + "removidos automaticamente."
                        : "Não consegui salvar o arquivo, mas dá pra "
                                + "copiar tudo abaixo.",
                        13, TEXT, false));
                ScrollView sv = new ScrollView(this);
                TextView body = tv(report, 11, MUTED, false);
                body.setTypeface(Typeface.MONOSPACE);
                body.setTextIsSelectable(true);
                sv.addView(body);
                int screenH = getResources().getDisplayMetrics()
                        .heightPixels;
                root.addView(sv, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (int) (screenH * 0.45)));
                final AlertDialog[] sheetRef = new AlertDialog[1];
                LinearLayout actions = row();
                actions.setPadding(0, dp(8), 0, 0);
                Button copy = accentBtn("Copiar tudo", v -> {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager)
                                    getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData
                            .newPlainText("log-duck", report));
                    toast("Log copiado. Cola no chat com o Duck.");
                });
                copy.setTextSize(13);
                actions.addView(copy, new LinearLayout.LayoutParams(
                        0, dp(48), 1));
                View gap = new View(this);
                gap.setLayoutParams(
                        new LinearLayout.LayoutParams(dp(8), 1));
                actions.addView(gap);
                Button share = btn("Compartilhar", v -> {
                    try {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_STREAM,
                                FileShareProvider.uriFor(out));
                        i.addFlags(Intent
                                .FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(i,
                                "Enviar log pro Duck"));
                    } catch (Throwable e) {
                        toast("Não consegui compartilhar: "
                                + e.getMessage());
                    }
                });
                share.setTextSize(13);
                actions.addView(share, new LinearLayout.LayoutParams(
                        0, dp(48), 1));
                View gap2 = new View(this);
                gap2.setLayoutParams(
                        new LinearLayout.LayoutParams(dp(8), 1));
                actions.addView(gap2);
                Button clearLog = btn("Limpar log", v -> {
                    // Fecha a folha (relatorio velho) e confirma.
                    if (sheetRef[0] != null) sheetRef[0].dismiss();
                    confirmClearDuckLog();
                });
                clearLog.setTextSize(13);
                actions.addView(clearLog, new LinearLayout.LayoutParams(
                        0, dp(48), 1));
                root.addView(actions);
                Button saveBtn = btn("Salvar de novo", v -> {
                    boolean ok = writeText(out, report);
                    toast(ok ? "Salvo: " + out.getAbsolutePath()
                            : "Não consegui salvar.");
                });
                saveBtn.setTextSize(13);
                LinearLayout.LayoutParams slp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                dp(48));
                slp.topMargin = dp(8);
                root.addView(saveBtn, slp);
                sheetRef[0] = new AlertDialog.Builder(this).setView(root)
                        .setNegativeButton("Fechar", null).show();
            });
        }).start();
    }

    private void addBuildErrorBubble(String logTail) {
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#3A1F1F"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(24);
        card.setLayoutParams(lp);
        card.addView(tv("A compilação falhou", 14, Color.WHITE, true));
        String shown = logTail.length() > 900
                ? "..." + logTail.substring(logTail.length() - 900)
                : logTail;
        TextView body = tv(shown, 11, MUTED, false);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextIsSelectable(true);
        body.setPadding(0, dp(6), 0, 0);
        card.addView(body);
        LinearLayout actions = row();
        actions.setPadding(0, dp(8), 0, 0);
        boolean ferramentaQuebrada = logTail.contains("CANNOT LINK")
                || logTail.contains("cannot locate symbol")
                || logTail.contains("ferramenta do Termux está quebrada");
        if (ferramentaQuebrada) {
            Button again = accentBtn("Compilar de novo",
                    v -> compileApk(false));
            again.setTextSize(13);
            actions.addView(again,
                    new LinearLayout.LayoutParams(0, dp(48), 1));
            View gap0 = new View(this);
            gap0.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
            actions.addView(gap0);
        }
        Button fix = accentBtn("IA corrigir", v -> aiFixBuild());
        fix.setTextSize(13);
        actions.addView(fix, new LinearLayout.LayoutParams(0, dp(48), 1));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(gap);
        Button log = btn("Ver log", v -> {
            panelVisible = true;
            panelTab = "build";
            panelExpanded = true;
            buildUi();
        });
        log.setTextSize(13);
        actions.addView(log, new LinearLayout.LayoutParams(0, dp(48), 1));
        card.addView(actions);
        chatMessages.addView(card);
    }

    private void addTestReportBubble(String text) {
        String[] parts = text.split("\\n@@THUMBS@@", 2);
        LinearLayout bubble = col();
        bubble.setBackgroundColor(BG);
        bubble.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        bubble.setLayoutParams(lp);
        bubble.addView(tv("Relatório de teste", 11, MUTED, true));
        TextView body = tv(parts[0], 14, TEXT, false);
        body.setTextIsSelectable(true);
        body.setPadding(0, dp(4), 0, dp(8));
        bubble.addView(body);
        if (parts.length > 1 && !parts[1].trim().isEmpty()) {
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout thumbs = row();
            for (String entry : parts[1].split(";")) {
                String[] kv = entry.split("\\|", 2);
                if (kv.length < 2) continue;
                File img = new File(kv[1]);
                if (!img.exists()) continue;
                LinearLayout cell = col();
                cell.setPadding(0, 0, dp(8), 0);
                cell.addView(tv(kv[0], 10, MUTED, true));
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setImageBitmap(android.graphics.BitmapFactory
                        .decodeFile(img.getAbsolutePath()));
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                iv.setLayoutParams(new LinearLayout.LayoutParams(dp(90), dp(160)));
                iv.setContentDescription("Print do teste " + kv[0]);
                iv.setOnClickListener(v -> {
                    android.widget.ImageView big =
                            new android.widget.ImageView(this);
                    big.setImageBitmap(android.graphics.BitmapFactory
                            .decodeFile(img.getAbsolutePath()));
                    big.setAdjustViewBounds(true);
                    new AlertDialog.Builder(this).setTitle(img.getName())
                            .setView(big)
                            .setPositiveButton("Fechar", null).show();
                });
                cell.addView(iv);
                thumbs.addView(cell);
            }
            hs.addView(thumbs);
            bubble.addView(hs);
        }
        bubble.addView(btn("Apagar prints", v -> {
            File project = findProjectRoot();
            File base = new File(project != null ? project : workspace, "testes");
            if (base.exists() && deleteRecursive(base)) {
                currentTestRunDir = null;
                toast("Prints apagados.");
                renderChat();
            } else toast("Nenhum print para apagar.");
        }));
        chatMessages.addView(bubble);
    }

    // ------------------------------------------------- visualizador de projeto
    /**
     * Abre a arvore do projeto EXATAMENTE como esta no disco. So e chamado
     * quando o MK pede/toca (botao Ver projeto, chip, /projeto, frase ou
     * toque longo em pasta) - nunca automaticamente apos extrair.
     */
    private void openProjectViewer(File root) {
        if (root == null || !root.exists()) {
            toast("Projeto não encontrado.");
            return;
        }
        File dir = root.isDirectory() ? root : root.getParentFile();
        if (dir == null) return;
        if (!dir.equals(projectViewerRoot)) {
            projectViewerRoot = dir;
            projectFilter = "";
            projectScrollY = 0;
            projectExpandedDirs.clear();
            // Projeto pequeno: ja abre expandido para ele ver tudo.
            int[] counts = projectCounts(dir);
            if (counts[0] + counts[1] <= 300) {
                collectDirs(dir, projectExpandedDirs);
            }
        }
        lastProjectRoot = dir;
        projectReturnToTree = false;
        sidebarMode = "projeto";
        if (landscape()) {
            sidebarVisible = true;
        } else {
            if (!"projeto".equals(portraitPage)
                    && !"editor".equals(portraitPage)) {
                projectReturnPage = portraitPage;
            } else if ("editor".equals(portraitPage)) {
                projectReturnPage = "copiloto";
            }
            portraitPage = "projeto";
        }
        buildUi();
    }

    private void openLastProject(String rest) {
        File root = null;
        if (rest != null && !rest.trim().isEmpty()) {
            String q = normalize(rest.trim());
            File[] kids = workspace.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    if (k.isDirectory()
                            && normalize(k.getName()).contains(q)) {
                        root = k;
                        break;
                    }
                }
            }
            if (root == null) {
                pushChat("sistema", "Não achei uma pasta chamada \""
                        + rest.trim() + "\" no workspace.");
                return;
            }
        } else if (lastProjectRoot != null && lastProjectRoot.exists()) {
            root = lastProjectRoot;
        } else if (!attachedZipDirs.isEmpty()) {
            root = attachedZipDirs.get(attachedZipDirs.size() - 1);
        } else if (projectViewerRoot != null) {
            root = projectViewerRoot;
        }
        if (root == null) {
            pushChat("sistema", "Nenhum projeto anexado ainda. Envie um "
                    + "ZIP, APK ou arquivo pelo + > Arquivo e depois "
                    + "digite /projeto para ver a árvore e o código.");
            return;
        }
        openProjectViewer(root);
    }

    private boolean isShowProjectPhrase(String text) {
        String t = normalize(text.trim())
                .replaceAll("[.!?]+$", "").trim();
        String[] phrases = {"mostra o projeto", "mostrar o projeto",
                "ver o projeto", "ve o projeto", "abre o projeto",
                "abrir o projeto", "mostra projeto", "ver projeto",
                "abre projeto", "quero ver o projeto",
                "me mostra o projeto", "mostra o codigo do projeto",
                "ver o codigo do projeto"};
        for (String ph : phrases) {
            if (t.equals(ph) || t.equals(ph + " pra mim")
                    || t.equals(ph + " para mim")
                    || t.equals(ph + " por favor")) return true;
        }
        return false;
    }

    private int[] projectCounts(File dir) {
        int[] counts = {0, 0}; // arquivos, pastas
        countRecursive(dir, counts, 20000);
        return counts;
    }

    private void countRecursive(File dir, int[] counts, int cap) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (!showHidden() && f.getName().startsWith(".")) continue;
            if (counts[0] + counts[1] > cap) return;
            if (f.isDirectory()) {
                counts[1]++;
                countRecursive(f, counts, cap);
            } else {
                counts[0]++;
            }
        }
    }

    private void collectDirs(File dir, Set<String> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (!showHidden() && f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                out.add(f.getAbsolutePath());
                collectDirs(f, out);
            }
        }
    }

    private View buildProjectSidebar() {
        LinearLayout root = col();
        root.setBackgroundColor(SIDEBAR);
        if (projectViewerRoot == null || !projectViewerRoot.exists()) {
            TextView empty = tv("Nenhum projeto aberto. Envie um ZIP, APK "
                    + "ou arquivo pelo + > Arquivo no chat e toque em "
                    + "Ver projeto.", 13, MUTED, false);
            empty.setPadding(dp(16), dp(16), dp(16), dp(16));
            root.addView(empty);
            return root;
        }
        LinearLayout head = col();
        head.setPadding(dp(12), dp(8), dp(12), dp(4));
        TextView title = tv("Projeto: " + projectViewerRoot.getName(),
                16, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(title);
        int[] counts = projectCounts(projectViewerRoot);
        TextView sub = tv(relPath(projectViewerRoot) + "  ·  "
                + counts[0] + (counts[0] == 1 ? " arquivo" : " arquivos")
                + "  ·  " + counts[1]
                + (counts[1] == 1 ? " pasta" : " pastas"), 11, MUTED, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.START);
        head.addView(sub);
        root.addView(head);

        LinearLayout tools = row();
        tools.setPadding(dp(12), dp(4), dp(12), dp(4));
        EditText search = new EditText(this);
        search.setHint("Buscar arquivo pelo nome");
        search.setHintTextColor(MUTED);
        search.setTextColor(TEXT);
        search.setTextSize(13);
        search.setSingleLine(true);
        search.setBackgroundColor(BG);
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        search.setText(projectFilter);
        search.setSelection(search.getText().length());
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a,
                    int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a,
                    int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                projectFilter = s.toString();
                projectScrollY = 0;
                refreshProjectTree();
            }
        });
        tools.addView(search, new LinearLayout.LayoutParams(0, dp(44), 1));
        root.addView(tools);

        LinearLayout expandRow = row();
        expandRow.setPadding(dp(12), 0, dp(12), dp(4));
        Button expandAll = smallBtn("Expandir tudo", v -> {
            collectDirs(projectViewerRoot, projectExpandedDirs);
            refreshProjectTree();
        });
        expandAll.setTextSize(12);
        expandRow.addView(expandAll, new LinearLayout.LayoutParams(0, dp(44), 1));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        expandRow.addView(gap);
        Button collapseAll = smallBtn("Recolher tudo", v -> {
            projectExpandedDirs.clear();
            projectScrollY = 0;
            refreshProjectTree();
        });
        collapseAll.setTextSize(12);
        expandRow.addView(collapseAll,
                new LinearLayout.LayoutParams(0, dp(44), 1));
        View gap2 = new View(this);
        gap2.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        expandRow.addView(gap2);
        Button hiddenBtn = smallBtn(showHidden()
                ? "Ocultos: mostrando" : "Mostrar ocultos",
                v -> toggleShowHidden());
        hiddenBtn.setTextSize(12);
        hiddenBtn.setContentDescription(
                "Mostrar ou esconder arquivos ocultos do projeto");
        expandRow.addView(hiddenBtn,
                new LinearLayout.LayoutParams(0, dp(44), 1));
        root.addView(expandRow);

        projectTreeScroll = new ScrollView(this);
        projectTreeScroll.setOnScrollChangeListener(
                (v, x, y, ox, oy) -> projectScrollY = y);
        projectTreeContainer = col();
        projectTreeContainer.setPadding(dp(4), 0, dp(4), dp(16));
        projectTreeScroll.addView(projectTreeContainer);
        root.addView(projectTreeScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        refreshProjectTree();
        return root;
    }

    private void refreshProjectTree() {
        if (projectTreeContainer == null || projectViewerRoot == null) return;
        projectTreeContainer.removeAllViews();
        addProjectRows(projectTreeContainer, projectViewerRoot, 0);
        if (projectTreeContainer.getChildCount() == 0) {
            TextView empty = tv(projectFilter.trim().isEmpty()
                    ? "Pasta vazia."
                    : "Nenhum arquivo com esse nome no projeto.",
                    13, MUTED, false);
            empty.setPadding(dp(12), dp(12), dp(12), dp(12));
            projectTreeContainer.addView(empty);
        }
        if (projectTreeScroll != null) {
            final int y = projectScrollY;
            projectTreeScroll.post(() -> projectTreeScroll.scrollTo(0, y));
        }
    }

    private boolean projectMatches(File f, String q) {
        if (!showHidden() && f.getName().startsWith(".")) return false;
        if (q.isEmpty()) return true;
        if (normalize(f.getName()).contains(q)) return true;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) if (projectMatches(k, q)) return true;
            }
        }
        return false;
    }

    private void addProjectRows(LinearLayout tree, File dir, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        Arrays.sort(kids, (a, b) -> {
            if (a.isDirectory() != b.isDirectory()) {
                return a.isDirectory() ? -1 : 1;
            }
            return a.getName().compareToIgnoreCase(b.getName());
        });
        String q = normalize(projectFilter.trim());
        for (File f : kids) {
            if (!showHidden() && f.getName().startsWith(".")) continue;
            if (!projectMatches(f, q)) continue;
            boolean filtering = !q.isEmpty();
            boolean expanded = f.isDirectory()
                    && (filtering
                            || projectExpandedDirs.contains(
                                    f.getAbsolutePath()));
            LinearLayout rowView = row();
            rowView.setPadding(dp(8), dp(2), dp(8), dp(2));
            rowView.setMinimumHeight(dp(48));
            rowView.setClickable(true);
            rowView.setFocusable(true);
            rowView.setContentDescription(f.getName());
            boolean isActive = activeDoc != null && f.equals(activeDoc.file);
            if (isActive) {
                android.graphics.drawable.GradientDrawable bg =
                        new android.graphics.drawable.GradientDrawable();
                bg.setCornerRadius(dp(8));
                bg.setColor(SEL_BG);
                rowView.setBackground(bg);
            } else {
                android.util.TypedValue ripple =
                        new android.util.TypedValue();
                if (getTheme().resolveAttribute(
                        android.R.attr.selectableItemBackground,
                        ripple, true)) {
                    rowView.setBackgroundResource(ripple.resourceId);
                }
            }
            // Guias de indentacao: uma linha por nivel de pasta.
            for (int i = 0; i < depth; i++) {
                View guide = new View(this);
                guide.setBackgroundColor(BORDER);
                LinearLayout.LayoutParams glp =
                        new LinearLayout.LayoutParams(dp(1), dp(44));
                glp.leftMargin = dp(7);
                glp.rightMargin = dp(8);
                rowView.addView(guide, glp);
            }
            TextView chevron = tv(f.isDirectory()
                    ? (expanded ? "▾" : "▸") : "", 14, MUTED, false);
            chevron.setGravity(Gravity.CENTER);
            rowView.addView(chevron,
                    new LinearLayout.LayoutParams(dp(16), dp(48)));
            rowView.addView(fileTypeIcon(f));
            LinearLayout texts = col();
            TextView label = tv(f.getName(), 14,
                    f.isDirectory() ? Color.WHITE : TEXT, f.isDirectory());
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(label);
            TextView sub = tv(fileSubtitle(f), 11, MUTED, false);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(sub);
            rowView.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            rowView.setOnClickListener(v -> {
                if (f.isDirectory()) {
                    if (!projectExpandedDirs.remove(f.getAbsolutePath())) {
                        projectExpandedDirs.add(f.getAbsolutePath());
                    }
                    refreshProjectTree();
                } else {
                    openProjectFile(f);
                }
            });
            rowView.setOnLongClickListener(v -> { fileMenu(f); return true; });
            rowView.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            tree.addView(rowView);
            if (expanded) addProjectRows(tree, f, depth + 1);
        }
    }

    private boolean isImageFile(File f) {
        String n = f.getName().toLowerCase();
        return n.endsWith(".png") || n.endsWith(".jpg")
                || n.endsWith(".jpeg") || n.endsWith(".gif")
                || n.endsWith(".webp") || n.endsWith(".bmp");
    }

    /** Binario de verdade: extensao conhecida ou byte zero no inicio. */
    private boolean isBinaryForViewer(File f) {
        if (isImageFile(f)) return true;
        String n = f.getName().toLowerCase();
        String[] bin = {".dex", ".arsc", ".so", ".class", ".jar", ".aar",
                ".zip", ".apk", ".pdf", ".mp3", ".mp4", ".wav", ".ogg",
                ".ttf", ".otf", ".woff", ".woff2", ".ico", ".bin", ".dat",
                ".db", ".sqlite", ".o", ".a", ".dll", ".exe", ".keystore",
                ".jks", ".p12", ".der", ".9.png"};
        for (String e : bin) if (n.endsWith(e)) return true;
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[8192];
            int read = in.read(buf);
            for (int i = 0; i < read; i++) {
                if (buf[i] == 0) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    private void openProjectFile(File f) {
        if (projectTreeScroll != null) {
            projectScrollY = projectTreeScroll.getScrollY();
        }
        if (isBinaryForViewer(f)) {
            showBinaryInfo(f);
            return;
        }
        if (f.length() > 8_000_000) {
            new AlertDialog.Builder(this).setTitle(f.getName())
                    .setMessage("Arquivo de texto muito grande ("
                            + (f.length() / 1024 / 1024) + " MB). "
                            + "Abrir inteiro pode travar o editor. "
                            + "Peça pra IA ler trechos dele no chat.")
                    .setPositiveButton("Entendi", null).show();
            return;
        }
        if (f.length() > 2_000_000) {
            new AlertDialog.Builder(this).setTitle(f.getName())
                    .setMessage("Arquivo grande ("
                            + (f.length() / 1024) + " KB). "
                            + "Ele abre com números de linha, mas pode "
                            + "ficar lento para editar. Abrir mesmo assim?")
                    .setPositiveButton("Abrir", (d, w) -> openProjectText(f))
                    .setNegativeButton("Cancelar", null).show();
            return;
        }
        openProjectText(f);
    }

    private void openProjectText(File f) {
        // Mesmo editor de sempre: abas, numeros de linha, highlight,
        // editavel. Bypassa o limite de 2 MB do openFile comum.
        boolean found = false;
        for (Doc d : docs) {
            if (f.equals(d.file)) { activateDoc(d); found = true; break; }
        }
        if (!found) {
            try {
                Doc d = new Doc();
                d.name = f.getName();
                d.file = f;
                d.text = readText(f);
                docs.add(d);
                activateDoc(d);
            } catch (Exception e) {
                toast("Não consegui abrir: " + e.getMessage());
                return;
            }
        }
        projectReturnToTree = true;
        if (!landscape()) {
            portraitPage = "editor";
            buildUi();
        } else {
            sidebarMode = "projeto";
            sidebarVisible = true;
            buildUi();
        }
    }

    private void showBinaryInfo(File f) {
        LinearLayout box = col();
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        String rel = projectViewerRoot != null
                && f.getAbsolutePath().startsWith(
                        projectViewerRoot.getAbsolutePath() + "/")
                ? f.getAbsolutePath().substring(
                        projectViewerRoot.getAbsolutePath().length() + 1)
                : relPath(f);
        box.addView(tv(rel, 13, MUTED, false));
        box.addView(tv(fileSubtitle(f), 13, TEXT, false));
        if (isImageFile(f)) {
            android.graphics.Bitmap bmp = android.graphics.BitmapFactory
                    .decodeFile(f.getAbsolutePath());
            if (bmp != null) {
                android.widget.ImageView iv =
                        new android.widget.ImageView(this);
                iv.setImageBitmap(bmp);
                iv.setAdjustViewBounds(true);
                iv.setContentDescription("Imagem " + f.getName());
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(12);
                box.addView(iv, lp);
                TextView dims = tv(bmp.getWidth() + " × " + bmp.getHeight()
                        + " pixels", 12, MUTED, false);
                dims.setPadding(0, dp(8), 0, 0);
                box.addView(dims);
            } else {
                box.addView(tv("Não consegui mostrar esta imagem.",
                        13, MUTED, false));
            }
        } else {
            TextView note = tv("Arquivo binário — não dá pra ver como "
                    + "código. Ele faz parte do projeto/aplicativo "
                    + "compilado (por exemplo classes.dex, "
                    + "resources.arsc ou biblioteca .so).", 13, TEXT, false);
            note.setPadding(0, dp(12), 0, 0);
            box.addView(note);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this).setTitle(f.getName())
                .setView(sv)
                .setPositiveButton("Fechar", null).show();
    }

    /** Cartao do chat apos anexar/extrair, com botao Ver projeto. */
    private void addProjectBubble(String data) {
        int nl = data.indexOf('\n');
        String path = nl >= 0 ? data.substring(0, nl) : data;
        String text = nl >= 0 ? data.substring(nl + 1) : "";
        File root = new File(path);
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#252526"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(24);
        card.setLayoutParams(lp);
        TextView body = tv(text, 12, MUTED, false);
        body.setTextIsSelectable(true);
        card.addView(body);
        Button view = accentBtn("Ver projeto", v -> openProjectViewer(root));
        view.setTextSize(13);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        blp.topMargin = dp(8);
        card.addView(view, blp);
        chatMessages.addView(card);
    }

    // ------------------------------------------- caça de arquivo no Termux
    /**
     * Extrai o nome procurado de frases como "caça o arquivo tal aí e
     * olha ele", "procura no Termux o main.py", "acha o arquivo x pra
     * eu ver". Retorna null se não for pedido de caça.
     */
    private String parseHuntQuery(String text) {
        String low = normalize(text.trim());
        String[] triggers = {"caca o arquivo", "caca um arquivo",
                "caca arquivo", "cacar o arquivo", "cacar um arquivo",
                "cacar arquivo", "consegue caca", "consegue cacar",
                "pode caca", "pode cacar", "procura o arquivo",
                "procura um arquivo", "procura arquivo",
                "acha o arquivo", "acha um arquivo",
                "encontra o arquivo", "encontra um arquivo",
                "busca um arquivo", "buscar um arquivo",
                "procura no termux", "caca no termux",
                "busca no termux", "buscar no termux",
                "caca ai o arquivo", "procura ai o arquivo"};
        String rest = null;
        for (String tr : triggers) {
            int idx = low.indexOf(tr);
            if (idx >= 0) {
                rest = text.substring(idx + tr.length()).trim();
                break;
            }
        }
        if (rest == null && low.contains("arquivo")
                && (low.contains("caca") || low.contains("cacar")
                        || low.contains("procura") || low.contains("acha")
                        || low.contains("encontra") || low.contains("busca"))) {
            int idx = low.indexOf("arquivo");
            rest = text.substring(idx + "arquivo".length()).trim();
        }
        if (rest == null && (low.startsWith("caca ")
                || low.startsWith("caça "))) {
            rest = text.substring(5).trim();
            if (normalize(rest).startsWith("o projeto")
                    || normalize(rest).startsWith("projeto")) {
                return null;
            }
        }
        if (rest == null) return null;
        String r = rest;
        String rl = normalize(r);
        String[] lead = {"chamado ", "de nome ", "nome ", "um arquivo ",
                "arquivo ", "o ", "a ", "um ", "uma "};
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String l : lead) {
                if (rl.startsWith(l)) {
                    r = r.substring(l.length()).trim();
                    rl = normalize(r);
                    changed = true;
                }
            }
        }
        String[] tails = {" no meu celular", " no celular",
                " no meu telefone", " no telefone", " no aparelho",
                " ai ", " aí ", " e olha", " e mostra",
                " pra eu ver", " para eu ver", " no termux",
                " pra mim", " para mim", " por favor", " e abre",
                " e bota", " bota ai", " bota aí"};
        for (String tail : tails) {
            int idx = normalize(r).indexOf(normalize(tail));
            if (idx >= 0) r = r.substring(0, idx).trim();
        }
        r = r.replaceAll("[.!?]+$", "").trim();
        String rn = normalize(r);
        if (rn.isEmpty() || rn.equals("arquivo") || rn.equals("um arquivo")
                || rn.equals("algum arquivo") || rn.equals("qualquer arquivo")
                || rn.equals("celular") || rn.equals("no celular")
                || rn.equals("no meu celular") || rn.equals("no meu telefone")
                || rn.equals("ai") || rn.equals("pra mim")
                || rn.equals("por favor") || rn.equals("um")
                || rn.equals("ele") || rn.equals("isso")) {
            return "";
        }
        if (r.length() > 80) return null;
        return r;
    }

    /** Pede a caça respeitando a autonomia. Só roda quando ele pede. */
    private void requestTermuxHunt(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            pushChat("sistema", "Qual arquivo? Me diz o nome ou parte "
                    + "dele, ex: /cacar main.py");
            if (aiInput != null) {
                aiInput.setText("/cacar ");
                aiInput.setSelection(aiInput.getText().length());
                aiInput.requestFocus();
            }
            return;
        }
        if (!termuxInstalled()) {
            pushChat("sistema", "Para caçar arquivo no celular eu uso "
                    + "o Termux, mas ele não está instalado. Instale o "
                    + "Termux (F-Droid) e siga o tutorial em "
                    + "Configurações > Instruções do Termux.");
            new AlertDialog.Builder(this)
                    .setTitle("Termux não instalado")
                    .setMessage("A caça de arquivos usa a ponte com o "
                            + "Termux (find/grep). Instale o Termux e "
                            + "configure a ponte pelo tutorial.")
                    .setPositiveButton("Ver tutorial",
                            (d, w) -> termuxInstructions())
                    .setNegativeButton("Agora não", null).show();
            return;
        }
        if ("autonomo".equals(autonomy())) {
            startTermuxHuntAsync(q);
        } else {
            // Manual pergunta antes; Copiloto mostra cartão de aprovação.
            pushChat("cacapedido", q);
            openCopiloto(null);
        }
    }

    private void addHuntApprovalBubble(String query) {
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#252526"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(24);
        card.setLayoutParams(lp);
        boolean manual = "manual".equals(autonomy());
        card.addView(tv((manual
                ? "Você quer que eu cace no Termux por: "
                : "Aprovar caça no Termux por: ") + query, 13, TEXT, true));
        TextView note = tv("Busca somente leitura (find/grep) em ~, "
                + "~/storage, Download, Documents e workspace. "
                + "Nada é apagado nem movido.", 12, MUTED, false);
        note.setPadding(0, dp(4), 0, dp(8));
        card.addView(note);
        LinearLayout actions = row();
        Button go = accentBtn("Caçar no Termux", v -> {
            v.setEnabled(false);
            startTermuxHuntAsync(query);
        });
        go.setTextSize(13);
        actions.addView(go, new LinearLayout.LayoutParams(0, dp(48), 1));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(gap);
        Button cancel = btn("Cancelar", v -> {
            v.setEnabled(false);
            actions.getChildAt(0).setEnabled(false);
            pushChat("sistema", "Caça cancelada. Nada foi rodado "
                    + "no Termux.");
        });
        cancel.setTextSize(13);
        actions.addView(cancel, new LinearLayout.LayoutParams(0, dp(48), 1));
        card.addView(actions);
        chatMessages.addView(card);
    }

    private void addHuntProgressBubble(String query) {
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#252526"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(24);
        card.setLayoutParams(lp);
        card.addView(tv("Caçando \"" + query + "\" no Termux...",
                13, Color.WHITE, true));
        TextView note = tv("Rodando em segundo plano no Termux; você "
                + "continua aqui no Code Mobile. Busca somente leitura "
                + "(find/grep).", 12, MUTED, false);
        note.setPadding(0, dp(4), 0, dp(8));
        card.addView(note);
        Button cancel = btn("Cancelar caça", v -> {
            huntCancelRequested = true;
            v.setEnabled(false);
            toast("Cancelando a caça...");
        });
        cancel.setEnabled(huntRunning);
        card.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        chatMessages.addView(card);
    }

    private void addTermuxErrorBubble(String query) {
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#252526"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(24);
        card.setLayoutParams(lp);
        card.addView(tv("O Termux não respondeu", 13, RED, true));
        TextView body = tv("A caça por \"" + query + "\" não voltou em "
                + "90 segundos. A causa mais comum é a permissão "
                + "\"Aparecer sobre outros apps\" do Termux desligada: "
                + "sem ela o Android bloqueia o Termux em segundo plano. "
                + "Confira também bateria sem restrição, "
                + "allow-external-apps=true (tutorial) e "
                + "termux-setup-storage.", 12, TEXT, false);
        body.setPadding(0, dp(4), 0, dp(8));
        card.addView(body);
        LinearLayout actions = row();
        Button overlay = accentBtn("Abrir permissão do Termux",
                v -> openTermuxOverlaySettings());
        overlay.setTextSize(13);
        actions.addView(overlay, new LinearLayout.LayoutParams(0, dp(48), 1));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(gap);
        Button retry = btn("Testar de novo", v -> {
            v.setEnabled(false);
            startTermuxHuntAsync(query);
        });
        retry.setTextSize(13);
        actions.addView(retry, new LinearLayout.LayoutParams(0, dp(48), 1));
        card.addView(actions);
        Button tutorial = btn("Ver tutorial do Termux",
                v -> termuxInstructions());
        tutorial.setTextSize(13);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        tlp.topMargin = dp(8);
        card.addView(tutorial, tlp);
        chatMessages.addView(card);
    }

    private void startTermuxHuntAsync(String query) {
        if (huntRunning) {
            toast("Já estou caçando um arquivo, espera terminar.");
            return;
        }
        openCopiloto(null);
        new Thread(() -> runTermuxHuntBlocking(query, -1))
                .start();
    }

    private static String shellQuote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /**
     * Roda find/grep no Termux real via RUN_COMMAND. O resultado volta
     * num arquivo no workspace (a ponte não devolve a saída), que o
     * app espera e transforma em cartão tocável no chat.
     */
    /** Caca parada? Geracao propria + Parar do turno. */
    private boolean huntStopped(int gen, int huntGen) {
        return huntGen != huntGeneration
                || huntCancelRequested
                || (gen > 0 && stopped(gen));
    }

    private String runTermuxHuntBlocking(String query, int gen) {
        if (huntRunning) return "já há uma caça rodando.";
        if (gen > 0 && stopped(gen)) {
            return "caça CANCELADA pelo usuário (Parar). "
                    + "Nada executou.";
        }
        huntRunning = true;
        huntCancelRequested = false;
        final int huntGen = ++huntGeneration;
        diag("caca", "inicio queryLen=" + query.length());
        File result = new File(internalDir(), ".caca-resultado.txt");
        File fallback = new File("/sdcard/Download",
                ".CodeMobileMK-caca.txt");
        try {
            pushChat("cacaprogresso", query);
            result.delete();
            fallback.delete();
            String ws = workspace.getAbsolutePath();
            String q = shellQuote(query);
            String cmd = "OUT=" + shellQuote(result.getAbsolutePath())
                    + "; TMP=\"$OUT.tmp\"; : > \"$TMP\"; "
                    + "for root in \"$HOME\" \"$HOME/storage\" "
                    + "/sdcard/Download /sdcard/Documents "
                    + shellQuote(ws) + "; do "
                    + "[ -d \"$root\" ] || continue; "
                    + "find -L \"$root\" -maxdepth 6 "
                    + "\\( -path '*/.git/*' -o -path '*/node_modules/*' "
                    + "-o -path '*/.code-mobile/*' "
                    + "-o -path \"$HOME/.termux/*\" \\) -prune -o "
                    + "-type f ! -name '.caca-resultado.txt*' "
                    + "! -name '.CodeMobileMK-caca.txt' "
                    + "! -name 'CodeMobileMK-caca.txt' "
                    + "! -name '.CodeMobileMK-ponte.txt' "
                    + "! -name '.ponte-resultado.txt*' "
                    + "! -name '.caca-copia-ok' "
                    + "-iname '*'" + q + "'*' "
                    + "-printf '%p|%s|%T@\\n' 2>/dev/null; done >> \"$TMP\"; "
                    + "timeout 25 grep -rIl --exclude-dir=.git "
                    + "--exclude='.caca-resultado.txt*' "
                    + "--exclude='.CodeMobileMK-caca.txt' "
                    + "--exclude='CodeMobileMK-caca.txt' "
                    + "--exclude='.CodeMobileMK-ponte.txt' "
                    + "--exclude='.ponte-resultado.txt*' "
                    + "--exclude='.caca-copia-ok' "
                    + "--exclude-dir=.code-mobile "
                    + "--exclude-dir=node_modules -m 1 -- " + q + " "
                    + "/sdcard/Download /sdcard/Documents "
                    + shellQuote(ws) + " \"$HOME\" 2>/dev/null "
                    + "| head -20 | while IFS= read -r f; do "
                    + "printf '%s|%s|%s\\n' \"$f\" "
                    + "\"$(stat -c %s \"$f\" 2>/dev/null)\" "
                    + "\"$(stat -c %Y \"$f\" 2>/dev/null)\"; done >> \"$TMP\"; "
                    + "sort -u \"$TMP\" | head -50 > \"$OUT.tmp2\"; "
                    + "echo END >> \"$OUT.tmp2\"; mv \"$OUT.tmp2\" \"$OUT\"; "
                    + "cp \"$OUT\" /sdcard/Download/.CodeMobileMK-caca.txt "
                    + "2>/dev/null; "
                    + "echo '[Code Mobile MK] Caca terminada: ' "
                    + "\"$(grep -c . \"$OUT\")\"' linha(s) de resultado.'";
            String msg = termuxSend(cmd);
            if (msg.contains("não instalado")) {
                pushChat("sistema", msg + " Veja o tutorial em "
                        + "Configurações > Instruções do Termux.");
                return msg;
            }
            if (msg.contains("Permissão")) {
                pushChat("sistema", msg);
            }
            long deadline = System.currentTimeMillis() + 90_000;
            String content = null;
            while (System.currentTimeMillis() < deadline
                    && !huntStopped(gen, huntGen)) {
                for (File cand : new File[]{result, fallback}) {
                    try {
                        if (cand.exists() && cand.length() > 0) {
                            String c = readText(cand);
                            if (c.contains("\nEND") || c.startsWith("END")) {
                                content = c;
                                break;
                            }
                        }
                    } catch (Exception ignored) { }
                }
                if (content != null) break;
                Thread.sleep(1000);
            }
            if (huntStopped(gen, huntGen)) {
                // Geracao velha nao posta cartao nem abre nada.
                return "Caça cancelada. O Termux pode terminar a "
                        + "busca em segundo plano, mas nada será "
                        + "aberto.";
            }
            if (content == null) {
                String fail = "A caça não voltou do Termux em 90 "
                        + "segundos. Causa mais comum: permissão "
                        + "\"Aparecer sobre outros apps\" do Termux "
                        + "desligada.";
                diag("caca", "TIMEOUT 90s");
                if (!huntStopped(gen, huntGen)) {
                    pushChat("termuxerro", query);
                    ui.post(() -> openCopiloto(null));
                }
                return fail;
            }
            List<String> lines = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (String line : content.split("\n")) {
                String t = line.trim();
                if (t.isEmpty() || "END".equals(t)) continue;
                String path = t.split("\\|", -1)[0];
                String base = new File(path).getName();
                if (base.startsWith(".caca-resultado.txt")
                        || base.equals(".CodeMobileMK-caca.txt")
                        || base.equals("CodeMobileMK-caca.txt")
                        || base.equals(".CodeMobileMK-ponte.txt")
                        || base.startsWith(".ponte-resultado.txt")
                        || base.equals(".caca-copia-ok")
                        || path.contains("/.code-mobile/")) {
                    continue;
                }
                if (seen.add(path)) lines.add(t);
            }
            StringBuilder data = new StringBuilder(query);
            for (String l : lines) data.append('\n').append(l);
            if (huntStopped(gen, huntGen)) {
                return "Caça cancelada. Nada será aberto.";
            }
            pushChat("caca", data.toString());
            ui.post(() -> openCopiloto(null));
            if (lines.isEmpty()) {
                return "nenhum arquivo encontrado com \"" + query + "\".";
            }
            StringBuilder summary = new StringBuilder();
            summary.append(lines.size()).append(" arquivo(s) encontrado(s): ");
            for (int i = 0; i < Math.min(lines.size(), 10); i++) {
                if (i > 0) summary.append("; ");
                summary.append(lines.get(i).split("\\|", -1)[0]);
            }
            return summary.toString();
        } catch (Exception e) {
            String fail = "Falha na caça no Termux: " + e.getMessage();
            pushChat("sistema", fail);
            return fail;
        } finally {
            // Nada de resto da caca visivel: apaga resultado/tmp/fallback.
            try {
                result.delete();
                fallback.delete();
                new File(result.getParentFile(),
                        ".caca-resultado.txt.tmp").delete();
                new File(result.getParentFile(),
                        ".caca-resultado.txt.tmp2").delete();
            } catch (Throwable ignored) { }
            huntRunning = false;
            ui.post(this::renderChat);
            drainQueue();
        }
    }

    private void addHuntResultBubble(String data) {
        String[] parts = data.split("\n", -1);
        String query = parts.length > 0 ? parts[0] : "";
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#252526"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(16);
        card.setLayoutParams(lp);
        int found = Math.max(0, parts.length - 1);
        card.addView(tv(found == 0
                ? "Caça no Termux: nada encontrado"
                : "Caça no Termux: " + found
                        + (found == 1 ? " arquivo" : " arquivos"),
                13, Color.WHITE, true));
        TextView sub = tv("Busca por \"" + query + "\""
                + (found == 0
                        ? ". Tenta outro nome, ou confira se o Termux "
                                + "tem acesso ao armazenamento "
                                + "(termux-setup-storage)."
                        : ". Toque num resultado para ver o arquivo."),
                12, MUTED, false);
        sub.setPadding(0, dp(2), 0, dp(4));
        card.addView(sub);
        for (int i = 1; i < parts.length; i++) {
            String[] f = parts[i].split("\\|", -1);
            if (f.length == 0 || f[0].trim().isEmpty()) continue;
            File file = new File(f[0].trim());
            long size = 0;
            long mtime = 0;
            try {
                if (f.length > 1) size = Long.parseLong(f[1].trim());
            } catch (Exception ignored) { }
            try {
                if (f.length > 2) {
                    mtime = (long) Double.parseDouble(f[2].trim());
                }
            } catch (Exception ignored) { }
            LinearLayout rowView = row();
            rowView.setPadding(dp(4), dp(4), dp(4), dp(4));
            rowView.setMinimumHeight(dp(52));
            rowView.setClickable(true);
            rowView.setFocusable(true);
            rowView.setContentDescription("Abrir " + file.getName());
            android.util.TypedValue ripple = new android.util.TypedValue();
            if (getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackground,
                    ripple, true)) {
                rowView.setBackgroundResource(ripple.resourceId);
            }
            rowView.addView(fileTypeIcon(file));
            LinearLayout texts = col();
            TextView name = tv(file.getName(), 14, TEXT, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(name);
            String when = mtime > 0
                    ? new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",
                            java.util.Locale.getDefault())
                            .format(new java.util.Date(mtime * 1000))
                    : "";
            TextView detail = tv(file.getAbsolutePath() + "  ·  "
                    + humanSize(size)
                    + (when.isEmpty() ? "" : "  ·  " + when),
                    11, MUTED, false);
            detail.setSingleLine(true);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.START);
            texts.addView(detail);
            rowView.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            rowView.setOnClickListener(v -> openFoundFile(file));
            card.addView(rowView);
        }
        chatMessages.addView(card);
    }

    private String humanSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) {
            return String.format(java.util.Locale.getDefault(),
                    "%.1f KB", size / 1024.0);
        }
        return String.format(java.util.Locale.getDefault(),
                "%.1f MB", size / (1024.0 * 1024));
    }

    /** Toque num resultado da caça: abre pra ele ver. */
    private void openFoundFile(File f) {
        if (f.exists() && f.canRead()) {
            openFoundReadable(f);
            return;
        }
        // Dentro da pasta privada do Termux o app não lê direto:
        // o próprio Termux copia para workspace/anexos.
        File anexos = new File(workspace, "anexos");
        anexos.mkdirs();
        File dest = new File(anexos, f.getName());
        File marker = new File(internalDir(), ".caca-copia-ok");
        marker.delete();
        dest.delete();
        toast("Copiando do Termux para anexos/...");
        String cmd = "mkdir -p " + shellQuote(anexos.getAbsolutePath())
                + " && cp -- " + shellQuote(f.getAbsolutePath()) + " "
                + shellQuote(dest.getAbsolutePath())
                + " && echo ok > " + shellQuote(marker.getAbsolutePath())
                + " || echo falhou > "
                + shellQuote(marker.getAbsolutePath());
        String msg = termuxSend(cmd);
        if (msg.contains("Permissão") || msg.contains("não instalado")) {
            pushChat("sistema", msg);
        }
        new Thread(() -> {
            long deadline = System.currentTimeMillis() + 60_000;
            boolean ok = false;
            while (System.currentTimeMillis() < deadline) {
                try {
                    if (marker.exists()) {
                        ok = readText(marker).contains("ok")
                                && dest.exists();
                        break;
                    }
                } catch (Exception ignored) { }
                try { Thread.sleep(700); } catch (Exception ignored) { }
            }
            final boolean success = ok;
            marker.delete();
            ui.post(() -> {
                if (success) {
                    openFoundReadable(dest);
                } else {
                    pushChat("sistema", "Não consegui copiar \""
                            + f.getName() + "\" do Termux para o "
                            + "workspace. Confira a ponte no tutorial "
                            + "(Configurações > Instruções do Termux) "
                            + "e tente de novo.");
                    openCopiloto(null);
                }
            });
        }).start();
    }

    private void openFoundReadable(File f) {
        if (isContainerFile(f.getName())) {
            // ZIP/APK achado: extrai, anexa e já abre o visualizador,
            // porque ele pediu para ver.
            openViewerAfterExtract = true;
            boolean apk = f.getName().toLowerCase().endsWith(".apk");
            startExtract(f.getName(), () -> new FileInputStream(f),
                    workspace, true, containerKind(f.getName()),
                    apk ? f : null);
            return;
        }
        if (!attachedFiles.contains(f)) attachedFiles.add(f);
        lastProjectRoot = f.getParentFile();
        updateChips();
        openProjectViewer(f.getParentFile());
        openProjectFile(f);
    }

    // ---------------------------------------------------------- /projeta
    /**
     * /projeta: a IA pensa e monta o plano ANTES de construir. Nada e
     * criado/editado aqui; o cartao do plano espera Aprovar/Ajuste/Cancelar.
     * adjustNote != null = revisao do plano anterior (prevPlan/prevVersion).
     */
    private void startPlan(String idea, String adjustNote,
                           String prevPlan, int prevVersion) {
        if (aiBusy) { toast("O Copiloto ainda está trabalhando..."); return; }
        boolean revision = adjustNote != null;
        String shown = revision ? "Ajuste no plano: " + adjustNote
                : "/projeta " + idea;
        if (apiKey() == null) {
            pushChat("user", shown);
            pushChat("sistema", AiEngine.PROVIDER_COPILOT
                    .equals(currentProvider())
                    ? "Falta entrar com GitHub. Abra Configurações > "
                            + "GitHub Copilot, cole o Client ID do seu "
                            + "OAuth App e toque em Entrar com GitHub."
                    : "Falta configurar a chave de IA. Abra "
                            + "Configurações, cole sua chave do Gemini (grátis em "
                            + "aistudio.google.com) ou do OpenRouter e tente de novo.");
            return;
        }
        if (!freeModelGuard()) {
            pushChat("user", shown);
            pushChat("sistema", "O modelo " + currentModel()
                    + " não está confirmado como grátis na lista atual, "
                    + "então não enviei nada para não gerar cobrança. Toque "
                    + "no nome do modelo aqui no chat e escolha um com o "
                    + "selo Grátis.");
            return;
        }
        if (landscape()) { if (!aiRightVisible) { aiRightVisible = true; buildUi(); } }
        else if (!"copiloto".equals(portraitPage)) {
            portraitPage = "copiloto";
            buildUi();
        }
        suggestSkillFor(idea);
        if (aiInput != null) {
            aiInput.setHint("Peça um projeto ou uma correção...");
        }
        pushChat("user", shown);
        aiHistory.add(new String[]{"user", shown});
        maybePinRequest(revision ? adjustNote : idea);
        aiBusy = true;
        aiStopRequested = false;
        cancelAnnounced = false;
        runGeneration++;
        final int gen = turnQueue.beginTurn();
        refreshSendBtn();
        setAiStatus("Projetando (sem construir nada ainda)...");
        final int newVersion = revision ? prevVersion + 1 : 1;
        new Thread(() -> {
            final int bubbleIdx = chatDisplay.size();
            chatDisplay.add(new String[]{"assistant", "", selectedModelName()});
            ui.post(this::renderChat);
            try {
                StringBuilder system = new StringBuilder();
                system.append("Você é o Copiloto MK, assistente de programação "
                        + "numa IDE Android. Agora você está no modo PROJETAR: "
                        + "pensar antes de construir. NÃO crie nem edite "
                        + "arquivos, NÃO emita blocos de ferramenta, NÃO "
                        + "compile nada. Monte só o plano, em português "
                        + "brasileiro simples, direto, sem enrolação.\n"
                        + "Responda EXATAMENTE com estas seções, nesta ordem:\n"
                        + "## Objetivo\n(o que vai ser construído, 1-2 linhas)\n"
                        + "## Telas e funcionalidades\n(lista curta com \"- \")\n"
                        + "## Arquivos que vou criar\n(lista com \"- caminho: "
                        + "para que serve\")\n"
                        + "## Tecnologia e abordagem\n(como vai ser feito; "
                        + "app Android nativo simples quando for app, site "
                        + "HTML/CSS/JS quando for site)\n"
                        + "## Etapas\n(lista numerada \"1. ...\", de 3 a 8 "
                        + "etapas, na ordem de construção)\n"
                        + "## Riscos e dúvidas\n(lista curta; se não houver, "
                        + "escreva \"- Nenhum risco grande.\")\n"
                        + "## Estimativa de esforço\n(pequeno/médio/grande e "
                        + "por quê, 1 linha)\n");
                system.append(skillsPromptBlock(idea));
                List<String> files = new ArrayList<>();
                collectFiles(workspace, files);
                Collections.sort(files);
                system.append("\nArquivos atuais do workspace:\n");
                for (int i = 0; i < Math.min(files.size(), 100); i++) {
                    system.append("- ").append(files.get(i)).append('\n');
                }
                String userMsg = revision
                        ? "Ideia original: " + idea
                                + "\n\nPlano anterior (v" + prevVersion + "):\n"
                                + prevPlan
                                + "\n\nAjuste pedido pelo usuário: " + adjustNote
                                + "\n\nReescreva o plano completo já com o "
                                + "ajuste, nas mesmas seções."
                        : "Projete isto: " + idea;
                List<String[]> history = new ArrayList<>();
                history.add(new String[]{"user", userMsg});
                long[] lastRender = {0};
                long[] lastSave = {0};
                saveSession();
                AiEngine.resetUsage();
                String reply = AiEngine.chatStream(
                        currentProvider(), currentBaseUrl(), currentModel(),
                        apiKey(), system.toString(), history,
                        isMkIaProvider()
                                ? MkIaPrompt.MAX_TOKENS_AGENT : 0,
                        new AiEngine.TokenCallback() {
                            @Override public void onToken(String cumulative) {
                              try {
                                if (bubbleIdx < chatDisplay.size()) {
                                    chatDisplay.get(bubbleIdx)[1] =
                                            cumulative.trim();
                                }
                                long now = System.currentTimeMillis();
                                if (now - lastRender[0] > 120) {
                                    lastRender[0] = now;
                                    ui.post(() -> {
                                        renderChat();
                                        setAiStatus("Projetando...");
                                    });
                                }
                                if (now - lastSave[0] > 2000) {
                                    lastSave[0] = now;
                                    saveSession();
                                }
                              } catch (Throwable ignored) { }
                            }
                            @Override public boolean cancelled() {
                                return aiStopRequested
                                        || !turnQueue.isCurrent(gen);
                            }
                        });
                recordUsage(system.length() + userMsg.length()
                        + reply.length());
                String plan = ToolParser.strip(reply).trim();
                if (bubbleIdx < chatDisplay.size()) {
                    chatDisplay.remove(bubbleIdx);
                }
                if (aiStopRequested || !turnQueue.isCurrent(gen)
                        || plan.isEmpty()) {
                    pushChat("sistema", aiStopRequested
                            || !turnQueue.isCurrent(gen)
                            ? "Plano interrompido por você. Nada foi construído."
                            : "A IA não devolveu um plano. Tenta de novo.");
                    return;
                }
                planIdea = idea;
                planText = plan;
                planVersion = newVersion;
                planStages.clear();
                planStages.addAll(parsePlanStages(plan));
                planStageDone = 0;
                aiHistory.add(new String[]{"assistant", plan});
                chatDisplay.add(new String[]{"plano",
                        newVersion + "\npendente\n"
                                + idea.replace('\n', ' ') + "\n" + plan});
                saveSession();
                ui.post(this::renderChat);
                notifyAiDone();
            } catch (Exception e) {
                apiState = "Erro";
                ui.post(this::refreshStatus);
                if (bubbleIdx < chatDisplay.size()) {
                    chatDisplay.remove(bubbleIdx);
                }
                pushChat("sistema", "Não consegui montar o plano: "
                        + e.getMessage()
                        + "\nConfira internet, chave e modelo em Configurações.");
            } finally {
                finishTurn(gen);
            }
        }).start();
    }

    /** Etapas numeradas da secao "## Etapas" do plano. */
    private List<String> parsePlanStages(String plan) {
        List<String> stages = new ArrayList<>();
        boolean inStages = false;
        for (String line : plan.split("\n")) {
            String t = line.trim();
            if (t.startsWith("##")) {
                inStages = normalize(t).contains("etapas");
                continue;
            }
            if (!inStages) continue;
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^\\d+[.)]\\s*(.+)$").matcher(t);
            if (m.matches()) stages.add(m.group(1).trim());
        }
        return stages;
    }

    /** Cartao do plano: aprovar constrói, ajuste revisa, cancelar descarta. */
    private void addPlanBubble(String[] row) {
        String[] parts = row[1].split("\n", 4);
        String version = parts.length > 0 ? parts[0] : "1";
        String state = parts.length > 1 ? parts[1] : "pendente";
        String idea = parts.length > 2 ? parts[2] : "";
        String plan = parts.length > 3 ? parts[3] : row[1];
        LinearLayout bubble = col();
        bubble.setBackgroundColor(Color.parseColor("#252526"));
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(Color.parseColor("#252526"));
        bg.setStroke(dp(1), ACCENT);
        bubble.setBackground(bg);
        bubble.setPadding(dp(12), dp(10), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        lp.rightMargin = dp(8);
        bubble.setLayoutParams(lp);
        bubble.addView(tv("Plano do projeto · v" + version, 12, ACCENT, true));
        if (!idea.isEmpty()) {
            TextView ideaTv = tv(idea, 13, MUTED, false);
            ideaTv.setPadding(0, dp(2), 0, dp(4));
            bubble.addView(ideaTv);
        }
        for (String line : plan.split("\n", -1)) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (t.startsWith("##")) {
                TextView h = tv(t.replaceFirst("^#+\\s*", ""), 15,
                        Color.WHITE, true);
                h.setPadding(0, dp(10), 0, dp(2));
                bubble.addView(h);
            } else {
                TextView body = tv(t, 14, TEXT, false);
                body.setTextIsSelectable(true);
                body.setPadding(0, dp(1), 0, dp(1));
                bubble.addView(body);
            }
        }
        if ("pendente".equals(state)) {
            TextView hint = tv("Nada foi construído ainda. Aprova, pede "
                    + "ajuste ou cancela.", 12, MUTED, false);
            hint.setPadding(0, dp(10), 0, dp(6));
            bubble.addView(hint);
            LinearLayout actions = row();
            actions.addView(accentBtn("Aprovar e construir",
                    v -> approvePlan(row)),
                    new LinearLayout.LayoutParams(0, dp(52), 3));
            View g1 = new View(this);
            g1.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
            actions.addView(g1);
            actions.addView(btn("Pedir ajuste", v -> adjustPlan(row)),
                    new LinearLayout.LayoutParams(0, dp(52), 2));
            View g2 = new View(this);
            g2.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
            actions.addView(g2);
            actions.addView(btn("Cancelar", v -> cancelPlan(row)),
                    new LinearLayout.LayoutParams(0, dp(52), 2));
            bubble.addView(actions);
        } else {
            TextView st = tv("aprovado".equals(state)
                    ? "Plano aprovado — construindo seguindo ele (PLANO.md)."
                    : "Plano cancelado. Nada foi construído.",
                    12, "aprovado".equals(state) ? GREEN : MUTED, true);
            st.setPadding(0, dp(10), 0, 0);
            bubble.addView(st);
        }
        chatMessages.addView(bubble);
    }

    private void setPlanRowState(String[] row, String state) {
        String[] parts = row[1].split("\n", 4);
        if (parts.length == 4) {
            row[1] = parts[0] + "\n" + state + "\n" + parts[2] + "\n" + parts[3];
        }
        saveSession();
        renderChat();
    }

    private void approvePlan(String[] row) {
        if (aiBusy) { toast("Espera a IA terminar o que está fazendo."); return; }
        String[] parts = row[1].split("\n", 4);
        if (parts.length < 4) return;
        planVersion = parseIntOr(parts[0], 1);
        planIdea = parts[2];
        planText = parts[3];
        planStages.clear();
        planStages.addAll(parsePlanStages(planText));
        planStageDone = 0;
        planAwaitingAdjust = false;
        prefs.edit().putString("approvedPlan", planText).apply();
        File project = findProjectRoot();
        File planoFile = new File(project != null ? project : workspace,
                "PLANO.md");
        writeText(planoFile, "# Plano do projeto\n\nIdeia: " + planIdea
                + "\n\n" + planText + "\n");
        setPlanRowState(row, "aprovado");
        StringBuilder sb = new StringBuilder("Plano aprovado (v")
                .append(planVersion).append(") e salvo em ")
                .append(relPath(planoFile)).append(".");
        if (!planStages.isEmpty()) {
            sb.append("\nEtapas:");
            for (int i = 0; i < planStages.size(); i++) {
                sb.append("\n[ ] ").append(i + 1).append(". ")
                        .append(planStages.get(i));
            }
        }
        pushChat("sistema", sb.toString());
        sendAi("Aprovado. Pode construir seguindo o plano.", "agente");
    }

    private void adjustPlan(String[] row) {
        String[] parts = row[1].split("\n", 4);
        if (parts.length < 4) return;
        planVersion = parseIntOr(parts[0], 1);
        planIdea = parts[2];
        planText = parts[3];
        planAwaitingAdjust = true;
        pushChat("sistema", "Escreve o que quer mudar no plano e envia. "
                + "Eu reviso e te mostro a v" + (planVersion + 1) + ".");
        if (aiInput != null) {
            aiInput.setHint("O que mudar no plano? Ex.: sem alarme, tema escuro");
            aiInput.requestFocus();
        }
    }

    private void cancelPlan(String[] row) {
        planAwaitingAdjust = false;
        setPlanRowState(row, "cancelado");
        pushChat("sistema", "Plano cancelado. Nada foi construído.");
    }

    private int parseIntOr(String text, int fallback) {
        try { return Integer.parseInt(text.trim()); }
        catch (Exception e) { return fallback; }
    }

    /** Marca etapas do plano aprovado conforme a construcao avanca. */
    private void advancePlanStage(boolean finishAll) {
        if (planStages.isEmpty()) return;
        if (finishAll) {
            while (planStageDone < planStages.size()) {
                planStageDone++;
                pushChat("sistema", "✓ Etapa " + planStageDone + "/"
                        + planStages.size() + " concluída: "
                        + planStages.get(planStageDone - 1));
            }
        } else if (planStageDone < planStages.size()) {
            planStageDone++;
            pushChat("sistema", "✓ Etapa " + planStageDone + "/"
                    + planStages.size() + " concluída: "
                    + planStages.get(planStageDone - 1));
        }
    }

    /** Algo cancelavel rodando agora? (agente, comando ou compilacao) */
    private boolean cancelableRunning() {
        return aiBusy || agentCmdRunning || buildRunning
                || huntRunning || COMPILE_GUARD.get();
    }

    /** Mostra/esconde o botao Cancelar (barra de status + Build). */
    private void refreshCancelBtn() {
        boolean show = cancelableRunning();
        if (cancelBtn != null) {
            cancelBtn.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        if (buildCancelBtn != null) {
            buildCancelBtn.setVisibility(show ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * Cancela o que esta rodando: para o loop do agente, a espera do
     * comando/compilacao/setup e libera a guarda ao sair dos loops.
     * NAO mata o Termux nem o dpkg: o processo em segundo plano pode
     * terminar a etapa atual la (ex.: apt), sem quebrar nada.
     */
    private void cancelRunning(String origem) {
        if (!cancelableRunning()) {
            toast("Nada rodando para cancelar.");
            return;
        }
        aiStopRequested = true;
        testGeneration++;
        // Rodada 2 E: Parar cancela caca e compilacao de
        // verdade (geracao), nao so a flag que o turno novo
        // limpa.
        huntCancelRequested = true;
        huntGeneration++;
        compileGeneration++;
        // 1.3.3: invalida a geracao do turno NA HORA. A thread antiga
        // percebe pelo numero da geracao mesmo se um turno novo limpar
        // aiStopRequested (antes ela seguia esperando o Termux e o
        // finally dela desligava o aiBusy do turno novo: fila presa).
        final int cancelGen = turnQueue.cancel();
        // Interrompe HTTP streaming bloqueado na hora (fecha stream).
        AiEngine.cancelActive();
        diag("cancel", "toque cancelar origem=" + origem
                + " aiBusy=" + aiBusy + " agentCmd=" + agentCmdRunning
                + " build=" + buildRunning + " fila=" + turnQueue.size());
        if (!cancelAnnounced) {
            cancelAnnounced = true;
            pushChat("sistema", "Cancelado por você. Parei de esperar/"
                    + "executar aqui; se o Termux estava no meio de uma "
                    + "instalação, ele pode terminar aquela etapa lá "
                    + "sozinho (não matei o Termux nem o dpkg).");
        }
        ui.post(() -> {
            if (cancelBtn != null) cancelBtn.setText("Cancelando...");
            if (buildCancelBtn != null) {
                buildCancelBtn.setText("Cancelando...");
                buildCancelBtn.setEnabled(false);
            }
            if (stopBtn != null) {
                stopBtn.setEnabled(false);
                stopBtn.setAlpha(0.45f);
                stopBtn.setContentDescription("Cancelando...");
            }
            setAiStatus("Cancelando...");
            refreshCancelBtn();
        });
        // Liberacao garantida em ate ~1s (nunca "Parando..." eterno):
        // estado limpo e fila andando mesmo se a thread antiga estiver
        // presa esperando o Termux. A thread antiga, quando sair, ve
        // a geracao velha e nao mexe no turno novo.
        ui.postDelayed(() -> {
            boolean released = cancelGen > 0
                    && turnQueue.forceIdle(cancelGen);
            if (!released && aiBusy) return;
            diag("cancel", "liberacao apos cancelar aiBusy=" + aiBusy
                    + " build=" + buildRunning
                    + " agentCmd=" + agentCmdRunning);
            aiBusy = false;
            agentCmdRunning = false;
            if (!COMPILE_GUARD.get()) buildRunning = false;
            runAutonomous = false;
            setAiStatus("");
            refreshSendBtn();
            buildUi();
            drainQueue();
        }, 900);
    }

    /**
     * Fecha o turno da geracao gen (finally das threads do agente,
     * plano e /resumir) e drena a fila. Thread velha/cancelada nao
     * fecha nada: se estavamos cancelando, libera a fila na hora.
     */
    private void finishTurn(int gen) {
        if (turnQueue.finish(gen)) {
            aiBusy = false;
            runAutonomous = false;
            refreshSendBtn();
            ui.post(() -> {
                setAiStatus("");
                renderChat();
            });
            drainQueue();
        } else if (turnQueue.finishStaleDuringCancel(gen)) {
            aiBusy = false;
            runAutonomous = false;
            refreshSendBtn();
            ui.post(() -> setAiStatus(""));
            drainQueue();
        }
        // senao: turno novo ja rodando; nao tocar em nada.
    }

    /** "cancela", "para", "parar"... digitado enquanto roda = cancelar. */
    private boolean isCancelPhrase(String text) {
        String t = normalize(text == null ? "" : text).trim()
                .replaceAll("[.!?]+$", "").trim();
        return t.equals("cancela") || t.equals("cancelar")
                || t.equals("para") || t.equals("parar")
                || t.equals("para ai") || t.equals("cancela ai")
                || t.equals("stop");
    }

    private void updateQueueChip() {
        persistQueuedMessages();
        if (queueChip == null) return;
        if (turnQueue.isEmpty()) {
            queueChip.setVisibility(View.GONE);
        } else {
            queueChip.setText("Na fila (" + turnQueue.size()
                    + "): " + turnQueue.peek() + "  (toque p/ opções)");
            queueChip.setVisibility(View.VISIBLE);
        }
    }

    /** Fila salva: reabrir o app nao perde mensagem enfileirada. */
    private void persistQueuedMessages() {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String m : turnQueue.snapshot()) arr.put(m);
            prefs.edit().putString("queuedMessages", arr.toString())
                    .apply();
        } catch (Throwable ignored) { }
    }

    private void restoreQueuedMessages() {
        // Nenhum turno sobrevive ao processo: estado "trabalhando"
        // restaurado seria fantasma. Fila salva volta como fila.
        turnQueue.resetGhost();
        aiBusy = false;
        try {
            String raw = prefs.getString("queuedMessages", "[]");
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                turnQueue.enqueue(arr.optString(i));
            }
            if (!turnQueue.isEmpty()) {
                diag("chat", "fila restaurada n=" + turnQueue.size());
                ui.postDelayed(() -> {
                    pushChat("sistema", "Você tinha "
                            + turnQueue.size() + " mensagem(ns) na "
                            + "fila quando o app fechou. Toque no aviso "
                            + "da fila (acima do campo de texto) para "
                            + "enviar agora ou descartar.");
                    updateQueueChip();
                }, 600);
            }
        } catch (Throwable ignored) { }
    }

    /** Toque no chip da fila: enviar agora ou descartar o item. */
    private void queueChipMenu() {
        if (turnQueue.isEmpty()) return;
        String first = turnQueue.peek();
        new AlertDialog.Builder(this)
                .setTitle("Mensagem na fila (" + turnQueue.size() + ")")
                .setMessage(first)
                .setPositiveButton("Enviar agora", (d, w) -> {
                    if (aiBusy) {
                        // Cancela o turno atual; a liberacao do
                        // cancelar drena a fila em seguida.
                        cancelRunning("fila-enviar-agora");
                    } else {
                        drainQueue();
                    }
                })
                .setNegativeButton("Descartar", (d, w) -> {
                    turnQueue.removeAt(0);
                    updateQueueChip();
                    toast("Mensagem descartada da fila.");
                    drainQueue();
                })
                .setNeutralButton("Fechar", null)
                .show();
    }

    /**
     * Turno livre: manda a fila INTEIRA andar. Mensagem tratada local
     * (slash, compilar, cacar, sem chave) nao comeca turno, entao
     * continua drenando a proxima (antes drenava uma so e o resto
     * ficava preso para sempre).
     */
    private void drainQueue() {
        ui.post(() -> {
            if (drainingQueue) return;
            drainingQueue = true;
            try {
                updateQueueChip();
                refreshCancelBtn();
                while (!aiBusy) {
                    String next = turnQueue.pollIfIdle();
                    if (next == null) break;
                    updateQueueChip();
                    diag("chat", "fila enviando len=" + next.length()
                            + " restantes=" + turnQueue.size());
                    boolean started = sendAi(next, null);
                    if (started || aiBusy) break;
                }
            } finally {
                drainingQueue = false;
                updateQueueChip();
                refreshCancelBtn();
            }
        });
    }

    private void setAiStatus(String text) {
        if (aiStatus == null) return;
        boolean cancelling = text != null
                && text.startsWith("Cancelando");
        aiStatus.setTextSize(cancelling ? 16 : 11);
        aiStatus.setTypeface(null, cancelling
                ? Typeface.BOLD : Typeface.NORMAL);
        aiStatus.setTextColor(cancelling
                ? Color.parseColor("#F48771") : MUTED);
        aiStatus.setText(text);
        aiStatus.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void pushChat(String role, String text) {
        diag("chat", role + " len=" + (text == null ? 0 : text.length()));
        try {
            if ("assistant".equals(role)) {
                chatDisplay.add(new String[]{role, text, selectedModelName()});
            } else {
                chatDisplay.add(new String[]{role, text});
            }
        } catch (Throwable t) {
            log("pushChat falhou: " + t);
        }
        saveSession();
        ui.post(this::renderChat);
    }

    /** Cartao de resposta vazia da IA, com tentar de novo. */
    private void addEmptyReplyBubble(String lastUserText) {
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#252526"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(24);
        card.setLayoutParams(lp);
        card.addView(tv("A IA respondeu vazio (modelo grátis pode "
                + "falhar). Tenta de novo ou troca o modelo.",
                13, TEXT, false));
        Button retry = btn("Tentar de novo", v -> retryLastAi(lastUserText));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        blp.topMargin = dp(8);
        card.addView(retry, blp);
        chatMessages.addView(card);
    }

    private void retryLastAi(String lastUserText) {
        if (aiBusy) { toast("O Copiloto ainda está trabalhando..."); return; }
        String text = lastUserText == null ? "" : lastUserText.trim();
        if (text.isEmpty()) {
            for (int i = aiHistory.size() - 1; i >= 0; i--) {
                if ("user".equals(aiHistory.get(i)[0])
                        && !aiHistory.get(i)[1].startsWith("Resultados")) {
                    text = aiHistory.get(i)[1];
                    break;
                }
            }
        }
        if (text.isEmpty()) { toast("Nada para tentar de novo."); return; }
        // Remove a resposta vazia e a pergunta, para reenviar limpo.
        while (!aiHistory.isEmpty()
                && "assistant".equals(aiHistory.get(aiHistory.size() - 1)[0])
                && aiHistory.get(aiHistory.size() - 1)[1].trim().isEmpty()) {
            aiHistory.remove(aiHistory.size() - 1);
        }
        if (!aiHistory.isEmpty()
                && "user".equals(aiHistory.get(aiHistory.size() - 1)[0])
                && text.equals(aiHistory.get(aiHistory.size() - 1)[1])) {
            aiHistory.remove(aiHistory.size() - 1);
        }
        sendAi(text, null);
    }

    private File crashLogFile() {
        return new File(internalDir(), "crash-codemobile.log");
    }

    private void installCrashHandler() {
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringBuilder sb = new StringBuilder();
                sb.append("Code Mobile MK fechou por erro\n");
                sb.append(new java.util.Date().toString()).append("\n");
                sb.append("Thread: ").append(thread.getName()).append("\n");
                sb.append(error.toString()).append("\n");
                for (StackTraceElement el : error.getStackTrace()) {
                    sb.append("  at ").append(el.toString()).append("\n");
                }
                if (error.getCause() != null) {
                    sb.append("Causa: ").append(error.getCause()).append("\n");
                }
                writeText(crashLogFile(), sb.toString());
                diag("crash", sb.toString());
                prefs.edit().putLong("crashPendingAt",
                        System.currentTimeMillis()).commit();
            } catch (Throwable ignored) { }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    private void showCrashCardIfAny() {
        try {
            File f = crashLogFile();
            if (!f.exists() || f.length() == 0) return;
            long shownFor = prefs.getLong("crashShownFor", 0);
            if (shownFor == f.lastModified()) return;
            prefs.edit().putLong("crashShownFor", f.lastModified()).apply();
            String first = "";
            try {
                String content = readText(f);
                String[] lines = content.split("\n");
                if (lines.length > 3) first = lines[3];
            } catch (Throwable ignored) { }
            chatDisplay.add(new String[]{"crash", first});
            saveSession();
            ui.post(this::renderChat);
        } catch (Throwable ignored) { }
    }

    private void addCrashBubble(String summary) {
        LinearLayout card = col();
        card.setBackgroundColor(Color.parseColor("#252526"));
        card.setPadding(dp(12), dp(8), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        lp.rightMargin = dp(24);
        card.setLayoutParams(lp);
        card.addView(tv("O app fechou da última vez por um erro."
                + (summary == null || summary.isEmpty() ? ""
                        : "\n" + summary), 13, TEXT, false));
        LinearLayout rowBtns = row();
        Button ver = btn("Ver erro", v -> {
            String content = "";
            try { content = readText(crashLogFile()); }
            catch (Throwable ignored) { }
            ScrollView sv = new ScrollView(this);
            TextView t = tv(content.isEmpty()
                    ? "Log de erro não encontrado." : content,
                    12, TEXT, false);
            t.setTypeface(Typeface.MONOSPACE);
            t.setPadding(dp(16), dp(8), dp(16), dp(8));
            t.setTextIsSelectable(true);
            sv.addView(t);
            new AlertDialog.Builder(this)
                    .setTitle("Erro do Code Mobile MK")
                    .setView(sv)
                    .setPositiveButton("Fechar", null)
                    .show();
        });
        Button copiar = btn("Copiar erro", v -> {
            try {
                String content = readText(crashLogFile());
                ClipboardManager cm = (ClipboardManager)
                        getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData
                        .newPlainText("erro Code Mobile MK", content));
                toast("Erro copiado. Cola aqui no chat com o Duck.");
            } catch (Throwable t) {
                toast("Não consegui copiar o erro.");
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        blp.topMargin = dp(8);
        blp.rightMargin = dp(8);
        rowBtns.addView(ver, blp);
        rowBtns.addView(copiar, blp);
        card.addView(rowBtns);
        chatMessages.addView(card);
    }

    // Comandos / : {comando, explicacao curta}
    private static final String[][] SLASH_DEFS = {
            {"/projeta", "Pensa e monta o plano antes de construir (você aprova)"},
            {"/projeto", "Mostra o projeto anexado: árvore e código linha por linha"},
            {"/cacar", "Caça um arquivo no celular pelo Termux (find/grep)"},
            {"/termux", "/termux buscar <nome>: caça arquivo pelo Termux"},
            {"/explicar", "Explica o arquivo aberto ou a seleção"},
            {"/corrigir", "Corrige os erros (você aprova)"},
            {"/testes", "Cria testes para o arquivo atual"},
            {"/documentar", "Comenta e documenta o código"},
            {"/otimizar", "Melhora o código sem mudar o que ele faz"},
            {"/perguntar", "Só responde, não mexe em nada"},
            {"/editar", "Edita o arquivo atual, com tua aprovação"},
            {"/agente", "Faz a tarefa mexendo em vários arquivos"},
            {"/autonomo", "Faz tudo sozinho, sem pedir aprovação"},
            {"/manual", "Só sugere; quem escreve é você"},
            {"/copiloto", "Propõe e você aprova cada passo"},
            {"/auto", "Volta ao padrão: Copiloto + Agente"},
            {"/compilar", "Compila o APK do projeto"},
            {"/testar", "Testa o app compilado com prints"},
            {"/skills", "Abre as Agent Skills"},
            {"/modelo", "Troca o modelo de IA"},
            {"/resumir", "Resume o histórico antigo pra economizar tokens (continua de onde parou)"},
            {"/limpar", "Limpa esta conversa"},
            {"/logduck", "Gera o log de diagnóstico pro Duck"},
            {"/limparlog", "Apaga o log antigo; o próximo começa do zero"},
            {"/ajuda", "Mostra todos os comandos /"},
    };

    private void updateSlashMenu(String draft) {
        if (slashMenu == null) return;
        String t = draft == null ? "" : draft.trim();
        if (!t.startsWith("/") || t.contains(" ")) {
            slashMenu.setVisibility(View.GONE);
            slashMenu.removeAllViews();
            return;
        }
        slashMenu.removeAllViews();
        int shown = 0;
        for (String[] def : SLASH_DEFS) {
            if (!def[0].startsWith(t.toLowerCase())) continue;
            if (++shown > 8) break;
            LinearLayout rowItem = row();
            rowItem.setPadding(dp(12), dp(8), dp(12), dp(8));
            rowItem.setClickable(true);
            rowItem.setContentDescription(def[0] + ": " + def[1]);
            TextView cmdTv = tv(def[0], 14, Color.WHITE, true);
            cmdTv.setMinWidth(dp(110));
            rowItem.addView(cmdTv);
            rowItem.addView(tv(def[1], 12, MUTED, false),
                    new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            final String cmd = def[0];
            rowItem.setOnClickListener(v -> {
                if (aiInput != null) { aiInput.setText(""); aiDraft = ""; }
                slashMenu.setVisibility(View.GONE);
                handleSlash(cmd, "");
            });
            slashMenu.addView(rowItem);
        }
        slashMenu.setVisibility(shown == 0 ? View.GONE : View.VISIBLE);
    }

    private void showSlashHelp() {
        StringBuilder sb = new StringBuilder();
        for (String[] def : SLASH_DEFS) {
            sb.append(def[0]).append(" — ").append(def[1]).append("\n");
        }
        sb.append("\n/projeta <ideia> monta o plano primeiro (objetivo, "
                + "telas, arquivos, etapas) e só constrói depois que você "
                + "aprovar no cartão do plano.\n");
        sb.append("Os comandos de modo (/manual, /copiloto, "
                + "/autonomo, /perguntar, /editar, /agente) mudam os "
                + "botões de cima do chat.");
        new AlertDialog.Builder(this).setTitle("Comandos /")
                .setMessage(sb.toString().trim())
                .setPositiveButton("Entendi", null).show();
    }

    private void slashAction(String cmd) {
        handleSlash(cmd, "");
    }

    /** Executa comando / (rest = texto depois do comando, pode ser vazio). */
    private void handleSlash(String cmd, String rest) {
        String target = selectedText().isEmpty()
                ? "o arquivo atual" : "o trecho selecionado";
        switch (cmd) {
            case "/projeta":
                if (rest.isEmpty()) {
                    pushChat("sistema", "Uso: /projeta <sua ideia>. Ex.: "
                            + "/projeta um app de lista de tarefas com alarme. "
                            + "Eu monto o plano primeiro e só construo depois "
                            + "que você aprovar.");
                    if (aiInput != null) {
                        aiInput.setText("/projeta ");
                        aiInput.setSelection(aiInput.getText().length());
                        aiInput.requestFocus();
                    }
                } else {
                    startPlan(rest, null, null, 0);
                }
                break;
            case "/projeto":
                openLastProject(rest);
                break;
            case "/cacar":
            case "/caçar":
                requestTermuxHunt(rest);
                break;
            case "/termux": {
                String r = rest.trim();
                String low = normalize(r);
                if (low.startsWith("buscar ")) r = r.substring(7).trim();
                else if (low.startsWith("cacar ")) r = r.substring(6).trim();
                else if (low.startsWith("procurar ")) r = r.substring(9).trim();
                else if (low.startsWith("acha ")) r = r.substring(5).trim();
                if (r.isEmpty() || normalize(r).equals("buscar")) {
                    pushChat("sistema", "Uso: /termux buscar <nome do "
                            + "arquivo>. Ex.: /termux buscar main.py");
                } else {
                    requestTermuxHunt(r);
                }
                break;
            }
            case "/explicar":
                sendAi(rest.isEmpty()
                        ? "Explique " + target + " de forma simples, parte por parte."
                        : rest, "perguntar");
                break;
            case "/corrigir":
                sendAi(rest.isEmpty()
                        ? "Encontre e corrija os erros de " + target
                                + ". Proponha o arquivo corrigido."
                        : rest, "editar");
                break;
            case "/testes":
                sendAi(rest.isEmpty()
                        ? "Crie um arquivo de testes para " + target
                                + " e explique como rodar."
                        : rest, "agente");
                break;
            case "/documentar":
                sendAi(rest.isEmpty()
                        ? "Adicione comentários e documentação em " + target
                                + ", sem mudar o comportamento."
                        : rest, "editar");
                break;
            case "/otimizar":
                sendAi(rest.isEmpty()
                        ? "Otimize " + target
                                + " mantendo o mesmo comportamento e explique o que mudou."
                        : rest, "editar");
                break;
            case "/perguntar":
            case "/editar":
            case "/agente":
            case "/autonomo":
            case "/manual":
            case "/copiloto":
            case "/auto": {
                String behavior = cmd.substring(1);
                if ("perguntar".equals(behavior) || "editar".equals(behavior)
                        || "agente".equals(behavior)) {
                    prefs.edit().putString("aiMode", behavior).apply();
                } else if ("auto".equals(behavior)) {
                    prefs.edit().putString("autonomy", "copiloto")
                            .putString("aiMode", "agente").apply();
                } else {
                    prefs.edit().putString("autonomy", behavior).apply();
                }
                if (!rest.isEmpty()) {
                    buildUi();
                    sendAi(rest, null);
                } else {
                    toast(behaviorConfirmation(behavior));
                    buildUi();
                }
                break;
            }
            case "/compilar":
                requestLocalCompile(rest, true);
                break;
            case "/testar": {
                pushChat("sistema", "Testando o app compilado...");
                aiStopRequested = false;
                final int testGen = ++testGeneration;
                new Thread(() -> aiTestLoop(testGen)).start();
                break;
            }
            case "/skills":
                openArea("skills");
                break;
            case "/modelo":
                showModelPicker();
                break;
            case "/resumir":
                requestManualCompact();
                break;
            case "/limpar":
                chatDisplay.clear();
                aiHistory.clear();
                resetSessionMemory();
                planAwaitingAdjust = false;
                planText = "";
                planStages.clear();
                planStageDone = 0;
                prefs.edit().remove("approvedPlan").apply();
                currentSessionId = "app-" + System.currentTimeMillis();
                prefs.edit().putString("currentSessionId", currentSessionId)
                        .commit();
                try {
                    if (workspace != null) {
                        diagLogInstance().marker("nova sessão");
                    }
                } catch (Throwable ignored) { }
                buildUi();
                break;
            case "/logduck":
                showDuckLog();
                break;
            case "/limparlog":
                confirmClearDuckLog();
                break;
            case "/ajuda":
                showSlashHelp();
                break;
            default:
                pushChat("sistema", "Comando " + cmd + " não existe. "
                        + "Digite / para ver os comandos.");
        }
    }

    private String behaviorConfirmation(String behavior) {
        switch (behavior) {
            case "perguntar":
                return "Perguntar: só respondo, não mexo em nada.";
            case "editar":
                return "Editar: mexo no arquivo atual com tua aprovação.";
            case "agente":
                return "Agente: faço a tarefa mexendo nos arquivos.";
            case "autonomo":
return "Autônomo 100%: faço tudo e te mando o APK.";
            case "manual":
                return "Manual: só sugiro, quem escreve é você.";
            case "copiloto":
                return "Copiloto: proponho e você aprova cada passo.";
            default:
                return "Padrão: Copiloto + Agente.";
        }
    }

    private static String normalize(String text) {
        String t = java.text.Normalizer.normalize(text.toLowerCase(),
                java.text.Normalizer.Form.NFD);
        return t.replaceAll("\\p{M}", "");
    }

    private static boolean hasAny(String t, String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    /**
     * Pedido direto de compilar ("compila o meuappAndroid", "copila",
     * "gera o apk") resolvido localmente, sem depender da IA/modelo.
     */
    private boolean parseCompileIntent(String text) {
        String low = normalize(text.trim());
        if (low.length() > 140) return false;
        if (low.startsWith("como ") || low.startsWith("por que")
                || low.startsWith("o que") || low.startsWith("qual ")
                || low.contains("nao compila") || low.contains("não compila")
                || low.contains("app novo") || low.contains("cria um app")
                || low.contains("crie um app") || low.contains("faz um app")) {
            return false;
        }
        boolean verb = low.matches(".*\\b(compila|copila|compilar|copilar"
                + "|build)\\b.*");
        boolean apkVerb = low.matches(".*\\b(gera|gerar|cria|criar|monta"
                + "|montar)\\b.*") && low.contains("apk");
        return verb || apkVerb;
    }

    /** Acha projeto Android pelo nome aproximado citado no texto. */
    private File resolveProjectFuzzy(String text) {
        if (text != null && !text.trim().isEmpty()) {
            File direct = safeWorkspaceFile(text.trim());
            if (direct != null && direct.isDirectory()
                    && isAndroidProject(direct)) return direct;
            String hay = normalize(text).replaceAll("[^a-z0-9]", "");
            List<File> candidates = new ArrayList<>();
            File[] kids = workspace.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    if (k.isDirectory() && !k.getName().startsWith(".")) {
                        File root = findAndroidRoot(k, 2);
                        if (root != null) candidates.add(root);
                        candidates.add(k);
                    }
                }
            }
            for (File zipDir : new ArrayList<>(attachedZipDirs)) {
                File root = findAndroidRoot(zipDir, 3);
                if (root != null) candidates.add(root);
            }
            if (lastProjectRoot != null) candidates.add(lastProjectRoot);
            File best = null;
            int bestLen = 0;
            for (File c : candidates) {
                String name = normalize(c.getName())
                        .replaceAll("[^a-z0-9]", "");
                if (name.length() >= 3 && hay.contains(name)
                        && name.length() > bestLen) {
                    best = c;
                    bestLen = name.length();
                }
            }
            if (best != null) {
                File root = findAndroidRoot(best, 2);
                return root != null ? root : best;
            }
        }
        return findProjectRoot();
    }

    /**
     * Compilar pedido no chat: Autonomo+Agente direto; Perguntar oferece
     * [Compilar agora] (troca p/ Agente); Manual/Copiloto aprovacao.
     */
    private void requestLocalCompile(String text, boolean fromSlash) {
        File project = resolveProjectFuzzy(text);
        if (project == null) {
            pushChat("sistema", "Não achei projeto Android no workspace "
                    + "para compilar. Crie um em Arquivos > Novo projeto "
                    + "ou envie um ZIP pelo + > Arquivo.");
            openCopiloto(null);
            return;
        }
        String mode = fromSlash ? "agente" : aiMode();
        String autonomy = prefs.getString("autonomy", "copiloto");
        if ("perguntar".equals(mode)) {
            pushChat("compilapedido",
                    project.getAbsolutePath() + "\nperguntar");
        } else if ("autonomo".equals(autonomy)) {
            startLocalCompile(project);
        } else {
            pushChat("compilapedido", project.getAbsolutePath() + "\n"
                    + ("manual".equals(autonomy) ? "manual" : "copiloto"));
        }
        openCopiloto(null);
    }

    private void startLocalCompile(File project) {
        if (buildRunning || COMPILE_GUARD.get()) {
            pushChat("sistema", "Já tem uma compilação rodando. "
                    + "Espera ela terminar.");
            return;
        }
        pushChat("sistema", "Compilando " + project.getName()
                + " no Termux...");
        new Thread(() -> {
            try {
                compileApkBlocking(project);
            } catch (Throwable e) {
                log("compile local falhou: " + e);
                pushChat("builderro", "Erro inesperado ao compilar: "
                        + e.getMessage());
            }
        }).start();
    }

    private boolean sendAi(String text, String modeOverride) {
        if (aiBusy) {
            if (isCancelPhrase(text)) {
                cancelRunning("frase-chat");
                return true;
            }
            turnQueue.enqueue(text);
            diag("chat", "fila +1 (sendAi) len=" + text.length()
                    + " total=" + turnQueue.size());
            ui.post(this::updateQueueChip);
            toast("Na fila: envio quando a IA terminar.");
            return true;
        }
        if (modeOverride == null && isCancelPhrase(text)
                && cancelableRunning()) {
            cancelRunning("frase-chat");
            return true;
        }
        String trimmed = text.trim();
        if (modeOverride == null && trimmed.startsWith("/")) {
            String[] parts = trimmed.split("\\s+", 2);
            handleSlash(parts[0].toLowerCase(),
                    parts.length > 1 ? parts[1].trim() : "");
            return aiBusy;
        }
        if (modeOverride == null && parseCompileIntent(trimmed)) {
            pushChat("user", text);
            requestLocalCompile(trimmed, false);
            return true; // compilacao drena a fila ao terminar
        }
        if (modeOverride == null) {
            String huntQuery = parseHuntQuery(trimmed);
            if (huntQuery != null) {
                pushChat("user", text);
                requestTermuxHunt(huntQuery);
                return true; // caca drena a fila ao terminar
            }
        }
        if (modeOverride == null && isShowProjectPhrase(trimmed)) {
            pushChat("user", text);
            File root = lastProjectRoot != null ? lastProjectRoot
                    : !attachedZipDirs.isEmpty()
                            ? attachedZipDirs.get(attachedZipDirs.size() - 1)
                            : projectViewerRoot;
            if (root == null || !root.exists()) {
                pushChat("sistema", "Nenhum projeto anexado ainda. "
                        + "Envie um ZIP, APK ou arquivo pelo + > Arquivo "
                        + "e depois peça para ver o projeto.");
            } else {
                pushChat("sistema", "Abrindo o projeto \"" + root.getName()
                        + "\" para você ver (sem gastar tokens da IA).");
                openProjectViewer(root);
            }
            return false;
        }
        if (planAwaitingAdjust && modeOverride == null
                && !trimmed.startsWith("/")) {
            planAwaitingAdjust = false;
            startPlan(planIdea, trimmed, planText, planVersion);
            return aiBusy;
        }
        if (apiKey() == null) {
            pushChat("user", text);
            pushChat("sistema", AiEngine.PROVIDER_COPILOT
                    .equals(currentProvider())
                    ? "Falta entrar com GitHub. Abra Configurações > "
                            + "GitHub Copilot, cole o Client ID do seu "
                            + "OAuth App e toque em Entrar com GitHub."
                    : "Falta configurar a chave de IA. Abra "
                            + "Configurações (engrenagem), cole sua chave do Gemini "
                            + "(grátis em aistudio.google.com) e tente de novo.");
            return false;
        }
        if (!freeModelGuard()) {
            pushChat("user", text);
            pushChat("sistema", "O modelo " + currentModel()
                    + " não está confirmado como grátis na lista atual, "
                    + "então não enviei nada para não gerar cobrança. Toque "
                    + "no nome do modelo aqui no chat e escolha um com o "
                    + "selo Grátis (ou desligue \"Mostrar só grátis\" em "
                    + "Configurações se você quer usar modelo pago).");
            return false;
        }
        // Garante o chat visível (tela cheia no retrato)
        if (landscape()) { if (!aiRightVisible) { aiRightVisible = true; buildUi(); } }
        else if (!"copiloto".equals(portraitPage)) {
            portraitPage = "copiloto";
            buildUi();
        }
        suggestSkillFor(text);
        pushChat("user", text);
        aiHistory.add(new String[]{"user", text});
        maybePinRequest(text);
        // Seletores visiveis mandam; inferencia so dentro do modo escolhido.
        String mode = modeOverride != null ? modeOverride : aiMode();
        runAutonomous = "autonomo".equals(autonomy());
        if ("manual".equals(autonomy())) mode = "perguntar";
        // Autonomo = sem aprovacao; NAO atropela Perguntar/Editar.
        // Perguntar + Autonomo continua so respondendo, sem ferramentas.
        final String runMode = mode;
        aiBusy = true;
        aiStopRequested = false;
        cancelAnnounced = false;
        runGeneration++;
        final int gen = turnQueue.beginTurn();
        refreshSendBtn();
        ui.post(this::refreshCancelBtn);
        setAiStatus("Copiloto pensando...");
        new Thread(() -> aiLoop(runMode, gen)).start();
        return true;
    }

    /**
     * Prompt de sistema ENXUTO da MK IA (1.4.11). O completo tem
     * ~5,6 mil tokens com as skills e nao cabia no contexto local
     * (400 ate num "oi"). Aqui ficam as regras do treino
     * (ferramenta no formato exato, honestidade, proibidos) em
     * forma curta, skills so relevantes/resumidas, arquivos e
     * anexos truncados. Alvo: ~1,5-2,2 mil tokens, cabendo com
     * folga nos 6144 (7B) / 8192 (3B) junto do historico enxuto.
     */
    private String systemPromptMkIa(String mode) {
        // 1.4.12: conversa simples/Perguntar curto nao paga
        // prompt de agente, skills, workspace nem arquivo atual.
        // Prefixo estavel tambem ajuda o cache de prompt do
        // llama-server a reusar a leitura entre mensagens.
        if (MkIaPrompt.simpleConversation(
                lastUserRequestText(), mode)) {
            return "Você é a MK IA, IA offline do MK dentro do "
                    + "Code Mobile MK. Responda em português "
                    + "brasileiro, curto e direto, entendendo "
                    + "gíria e erro de digitação pelo contexto; "
                    + "se não entender, pergunte. Nunca minta "
                    + "nem invente: sem saber, diga que não sabe. "
                    + "Você é offline e não tem notícia de hoje. "
                    + "Não emita ferramenta nesta conversa.\n";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Você é a MK IA, IA offline do MK dentro do Code "
                + "Mobile MK (IDE Android). Responda em português "
                + "brasileiro, direto e útil, entendendo gíria e "
                + "erro de digitação do MK pelo contexto; se não "
                + "entender, pergunte de novo em vez de chutar.\n"
                + "HONESTIDADE: nunca minta nem invente. Só afirme "
                + "sucesso com prova no resultado da ferramenta; "
                + "sem prova, diga que não sabe/não testou. Faltou "
                + "informação, pergunte ao MK. Ação destrutiva "
                + "(apagar, limpar dados, remover app) só com "
                + "confirmação dele. Você é offline: notícia de "
                + "hoje e fato atual você não tem; avise e ofereça "
                + "pesquisar com autorização.\n");
        if ("perguntar".equals(mode)) {
            sb.append("MODO PERGUNTAR: só responda e explique. "
                    + "Não edite arquivos nem emita ferramenta.\n");
        } else {
            sb.append("Para agir, emita blocos assim (formato "
                    + "obrigatório, nunca XML/<tool_call>):\n"
                    + "```tool\n{\"action\":\"read_file\","
                    + "\"path\":\"arquivo\"}\n```\n"
                    + "Ações: read_file {path}, read_range {path,"
                    + "startLine,endLine}, search_in_files {query,"
                    + "path,glob}, replace_in_files {query,"
                    + "replacement,path,glob}, git_status {}, "
                    + "inspect_apk {path}, write_file {path,content} "
                    + "(conteúdo COMPLETO), create_file {path,"
                    + "content}, delete_file {path}, list_files {}, "
                    + "compile_apk {project}, run_terminal {command}, "
                    + "run_termux {command,timeout}, cacar_termux "
                    + "{query} (só leitura), shizuku_shell {command,"
                    + "timeout}, shizuku_install {path}, "
                    + "shizuku_launch {package}, shizuku_close "
                    + "{package}, shizuku_screenshot {}, shizuku_tap "
                    + "{x,y}, shizuku_swipe {x1,y1,x2,y2,ms}, "
                    + "shizuku_type {text}, shizuku_back {}, "
                    + "shizuku_logcat {package,lines}, shizuku_grant "
                    + "{package,permission}, shizuku_clear {package} "
                    + "(confirma). Sem package, shizuku_* usa o "
                    + "projeto atual. Exemplo exato:\n"
                    + "```tool\n{\"action\":\"shizuku_shell\","
                    + "\"command\":\"pm list packages\"}\n```\n"
                    + "Toque/digitar só com o app-alvo na frente; "
                    + "nunca WhatsApp, banco, Ajustes, instalador ou "
                    + "campo de senha; outro app na frente = pare e "
                    + "avise. run_terminal/run_termux esperam e "
                    + "devolvem a saída: nunca peça pro MK rodar "
                    + "nada nem colar resultado. Servidor local: "
                    + "nohup ... > log 2>&1 & echo ok, NUNCA setsid; "
                    + "confira com curl+grep antes de afirmar que "
                    + "subiu; parar com pkill -f \"[s]ervidor.py "
                    + "8082\" (colchete sempre). Nada de raciocínio "
                    + "interno em inglês: responda ou emita a ação. "
                    + "Máximo 3 ações por resposta (leituras "
                    + "independentes podem agrupar). Depois das "
                    + "ações, pare e espere os resultados.\n");
            if ("editar".equals(mode)) {
                sb.append("MODO EDITAR: só write_file do arquivo "
                        + "atual.\n");
            } else {
                sb.append("MODO AGENTE: pode criar/editar arquivos "
                        + "e rodar comandos pra concluir a tarefa.\n");
            }
        }
        if ("autonomo".equals(autonomy())
                && !"perguntar".equals(mode)) {
            sb.append("AUTÔNOMO 100%: faça sozinho sem pedir "
                    + "aprovação. App/APK: crie o projeto (modelo "
                    + "MeuAppAndroid), compile com compile_apk, "
                    + "corrija o erro e recompile (máx. 5x); no "
                    + "sucesso resuma curto o que fez.\n");
        } else if (!"perguntar".equals(mode)) {
            sb.append("O MK aprova cada escrita/comando antes de "
                    + "executar.\n");
        }
        String approvedPlan = prefs.getString("approvedPlan", "");
        if (!approvedPlan.isEmpty() && !"perguntar".equals(mode)) {
            sb.append("\nPLANO APROVADO (PLANO.md), siga na ordem:\n")
                    .append(MkIaPrompt.truncate(approvedPlan, 2000))
                    .append("\n");
        }
        sb.append(skillsPromptBlock());
        for (File attached : new ArrayList<>(attachedFiles)) {
            if (!ZipImport.isTextName(attached.getName())) {
                sb.append("\nArquivo binário anexado: ")
                        .append(relPath(attached)).append(" (")
                        .append(attached.length()).append(" bytes).\n");
                continue;
            }
            try {
                sb.append("\nArquivo anexado: ")
                        .append(relPath(attached)).append("\n```\n")
                        .append(MkIaPrompt.truncate(
                                readText(attached), 4000))
                        .append("\n```\n");
            } catch (Exception ignored) { }
        }
        for (File zipDir : new ArrayList<>(attachedZipDirs)) {
            sb.append(MkIaPrompt.truncate(
                    zipContextBlock(zipDir), 4000));
        }
        if ("perguntar".equals(mode)) {
            // Perguntar: sem lista de workspace/memoria longa;
            // arquivo atual/anexo acima ja dao o contexto util.
            return sb.toString();
        }
        sb.append("\nArquivos do workspace:\n");
        List<String> files = new ArrayList<>();
        collectFiles(workspace, files);
        Collections.sort(files);
        for (int i = 0; i < Math.min(files.size(), 60); i++) {
            sb.append("- ").append(files.get(i)).append('\n');
        }
        if (files.size() > 60) {
            sb.append("- ... e mais ").append(files.size() - 60)
                    .append(" (use list_files)\n");
        }
        if (activeDoc != null) {
            syncDocFromEditor();
            sb.append("\nArquivo atual: ").append(activeDoc.name)
                    .append("\n```\n")
                    .append(MkIaPrompt.truncate(activeDoc.text, 4000))
                    .append("\n```\n");
            String sel = selectedText();
            if (!sel.isEmpty()) {
                sb.append("\nTrecho selecionado:\n```\n")
                        .append(MkIaPrompt.truncate(sel, 2000))
                        .append("\n```\n");
            }
        }
        sb.append(MkIaPrompt.truncate(SessionMemory.pinnedBlock(
                new ArrayList<>(pinnedRequests)), 1000));
        sb.append(MkIaPrompt.truncate(SessionMemory.actionLogBlock(
                new ArrayList<>(actionLog),
                new LinkedHashMap<>(actionLogOldCounts)), 1000));
        sb.append(MkIaPrompt.truncate(
                HistoryCompactor.contextBlock(historySummary), 2000));
        return sb.toString();
    }

    private String systemPrompt(String mode) {
        if (isMkIaProvider()) return systemPromptMkIa(mode);
        StringBuilder sb = new StringBuilder();
        sb.append("Você é o Copiloto MK, um assistente de programação dentro de uma "
                + "IDE Android. Responda em português brasileiro, direto e útil.\n");
        if ("perguntar".equals(mode)) {
            sb.append("MODO PERGUNTAR: apenas responda e explique. Não edite arquivos "
                    + "nem emita blocos de ferramenta.\n");
        } else {
            sb.append("Para agir no workspace, emita blocos de ferramenta assim:\n"
                    + "```tool\n{\"action\":\"write_file\",\"path\":\"main.py\","
                    + "\"content\":\"conteúdo completo\"}\n```\n"
                    + "Ações: read_file {path}, read_range {path, startLine, "
                    + "endLine} (trecho com números de linha; prefira em "
                    + "arquivo grande), search_in_files {query, path, glob} "
                    + "(busca texto no workspace, retorna arquivo:linha), "
                    + "replace_in_files {query, replacement, path, glob} "
                    + "(troca texto em varios arquivos com aprovacao e "
                    + "resumo antes; teto 500), git_status {} "
                    + "(estado Git do projeto atual via Termux, somente "
                    + "leitura: branch, mudancas com +/-, ultima versao), "
                    + "inspect_apk {path} "
                    + "(inspeciona APK somente leitura: pacote, permissoes, "
                    + "componentes, DEX, bibliotecas e sinais; nao executa), "
                    + "write_file {path, content} (conteúdo "
                    + "COMPLETO do arquivo), create_file {path, content}, "
                    + "delete_file {path}, list_files {}, compile_apk {} "
                    + "(compila o projeto Android do workspace e retorna o APK "
                    + "ou o erro do log), run_terminal {command} "
                    + "(shell interno do Android), run_termux {command} (Termux real, "
                    + "tem python3/node/git se instalados), cacar_termux {query} "
                    + "(caça arquivo no celular pelo Termux com find/grep, só "
                    + "leitura, e mostra os resultados num cartão tocável), "
                    + "shizuku_shell {command, timeout} (shell do Android "
                    + "via Shizuku, uid shell; mesma trava de comandos), "
                    + "shizuku_install {path} (instala APK do workspace "
                    + "direto, sem tela de confirmação), shizuku_launch "
                    + "{package}, shizuku_close {package}, "
                    + "shizuku_screenshot {} (print da tela salvo em "
                    + "testes/), shizuku_tap {x, y}, shizuku_swipe "
                    + "{x1, y1, x2, y2, ms}, shizuku_type {text}, "
                    + "shizuku_back {}, shizuku_logcat {package, lines}, "
                    + "shizuku_grant {package, permission}, shizuku_clear "
                    + "{package} (limpa dados, sempre confirma). Sem "
                    + "package, shizuku_* usa o pacote do projeto atual. "
                    + "Toque/digitar só funcionam com o app-alvo na "
                    + "frente; nunca em WhatsApp, banco, Ajustes, "
                    + "instalador ou campo de senha. Se o Shizuku estiver "
                    + "parado/sem permissão, a ferramenta devolve o "
                    + "motivo: avise o usuário e siga sem ele. "
                    + "EXEMPLO EXATO de shizuku_shell (copie este "
                    + "formato, trocando só o comando):\n"
                    + "```tool\n{\"action\":\"shizuku_shell\","
                    + "\"command\":\"pm list packages\"}\n```\n"
                    + "NUNCA mostre raciocínio interno (nada de "
                    + "\"The user wants...\", thinking ou plano em "
                    + "inglês): responda direto em português ou emita "
                    + "a ação no formato acima. Pensar alto sem emitir "
                    + "a ação não executa nada. "
                    + "run_terminal e run_termux ESPERAM o comando "
                    + "terminar e devolvem a saída completa (stdout, "
                    + "stderr e código de saída) para você: você recebe "
                    + "a saída dos comandos, então NUNCA peça para o "
                    + "usuário executar nada no Termux nem colar/"
                    + "informar resultado. Instalar ferramenta, baixar "
                    + "projeto e rodar é com você, sozinho, conferindo "
                    + "pela saída que volta (ex.: instale e rode "
                    + "git --version você mesmo). Timeout opcional em "
                    + "segundos: run_termux {command, timeout}.\n"
                    + "SERVIDOR/SEGUNDO PLANO: para subir servidor local "
                    + "use exatamente este formato: "
                    + "cd <pasta> && nohup python3 servidor.py 8082 "
                    + "> ponte.log 2>&1 & echo ok — NUNCA setsid "
                    + "(processo em nova sessao morre segundos depois "
                    + "no Android). Depois espere 2s (sleep 2), confira "
                    + "com curl -s http://127.0.0.1:8082/ | grep -i "
                    + "\"Code Mobile MK Web\" (ou o titulo esperado) e "
                    + "leia o log (cat ponte.log) para pegar a "
                    + "URL/token. So afirme que subiu/confirmou se o "
                    + "grep achar; codigo de saida diferente de 0 ou "
                    + "grep vazio = mostre o erro de verdade e tente "
                    + "corrigir, nunca invente sucesso. "
                    + "Nunca suba servidor em primeiro plano esperando "
                    + "ele terminar. Para parar um servidor, pkill "
                    + "SEMPRE com colchete no padrao: pkill -f "
                    + "\"[s]ervidor.py 8082\" ou pkill -f "
                    + "\"[h]ttp.server 8000\" — o padrao puro casa com "
                    + "a sua propria linha de comando e se mata antes "
                    + "de fazer o resto.\n"
                    + "Se o usuário pedir para caçar/procurar/achar um arquivo "
                    + "no celular ou no Termux e mostrar pra ele ver, use "
                    + "cacar_termux com o nome/trecho do arquivo; depois diga "
                    + "para ele tocar no resultado para abrir no visualizador "
                    + "de projeto/editor com números de linha. Nunca apague nem "
                    + "mova arquivos numa caça. Nunca crie arquivo de "
                    + "teste nem rode comandos de prova (probe/echo) para "
                    + "mostrar que o Termux funciona. cacar_termux só com "
                    + "nome/trecho do arquivo; sem nome, pergunte qual "
                    + "arquivo e pare. Nunca crie arquivo vazio, de "
                    + "teste ou probe na raiz do workspace (ex.: main.py "
                    + "de 0 bytes): create_file/write_file sempre com o "
                    + "conteúdo completo e útil, a menos que o usuário "
                    + "peça explicitamente um arquivo vazio. Arquivos "
                    + "internos do app ficam em .code-mobile/ e não são "
                    + "seus para criar nem apagar.\n"
                    + "Ao gerar um app Android, inclua um crash handler que "
                    + "grava a stack trace em Documentos/CodeMobileMK/"
                    + "crash-<pacote>.log para o teste ler o erro real. "
                    + "Caminhos são relativos ao workspace. "
                    + ("autonomo".equals(autonomy())
                            ? "Execute sem pedir aprovação. "
                            : "O usuário aprova cada escrita/comando antes "
                                    + "de executar. ")
                    + "Depois de emitir ações, "
                    + "pare e espere os resultados. Seja econômico: no máximo 3 "
                    + "ações por resposta, EXCETO leituras independentes "
                    + "(read_file/read_range/search_in_files/list_files/inspect_apk): "
                    + "agrupe todas as que precisar na MESMA resposta, sem "
                    + "esperar uma por uma, para economizar pedidos. "
                    + "FORMATO OBRIGATÓRIO, exatamente assim (nunca XML, "
                    + "nunca <tool_call>, nunca <function=...>):\n"
                    + "```tool\n{\"action\":\"read_file\",\"path\":"
                    + "\"MeuAppAndroid/AndroidManifest.xml\"}\n```\n"
                    + "Para compilar: ```tool\n{\"action\":\"compile_apk\","
                    + "\"project\":\"MeuAppAndroid\"}\n```\n");
            if ("editar".equals(mode)) {
                sb.append("MODO EDITAR: você só pode propor write_file do arquivo "
                        + "atual. Nada de terminal nem outros arquivos.\n");
            } else {
                sb.append("MODO AGENTE: pode criar/editar vários arquivos e rodar "
                        + "comandos para concluir a tarefa.\n");
            }
        }
        if ("autonomo".equals(autonomy()) && !"perguntar".equals(mode)) {
            sb.append("MODO AUTÔNOMO 100%: faça tudo sozinho, sem pedir "
                    + "aprovação. Se pedirem um app/APK: crie o projeto (use a "
                    + "estrutura do modelo MeuAppAndroid: AndroidManifest.xml "
                    + "com package, src/MainActivity.java, res/values/strings.xml "
                    + "e build-apk.sh igual ao do modelo - leia o build-apk.sh "
                    + "do modelo com read_file e copie), escreva o código, "
                    + "compile com compile_apk e, se falhar, leia o erro, "
                    + "corrija e compile de novo (máximo 5 tentativas). No "
                    + "sucesso, o APK e entregue no chat automaticamente; "
                    + "termine com um resumo curto do que fez.\n");
        }
        String approvedPlan = prefs.getString("approvedPlan", "");
        if (!approvedPlan.isEmpty() && !"perguntar".equals(mode)) {
            sb.append("\nPLANO APROVADO PELO USUÁRIO (salvo em PLANO.md). "
                    + "Construa seguindo este plano, na ordem das etapas, "
                    + "e avise cada etapa concluída:\n")
                    .append(approvedPlan).append("\n");
        }
        sb.append(skillsPromptBlock());
        for (File attached : new ArrayList<>(attachedFiles)) {
            if (!ZipImport.isTextName(attached.getName())) {
                sb.append("\nArquivo binário anexado pelo usuário: ")
                        .append(relPath(attached)).append(" (")
                        .append(attached.length()).append(" bytes; conteúdo "
                                + "não legível como texto).\n");
                continue;
            }
            try {
                String content = readText(attached);
                sb.append("\nArquivo anexado pelo usuário: ")
                        .append(relPath(attached)).append("\n```\n")
                        .append(content.length() > 12000
                                ? content.substring(0, 12000)
                                        + "\n... (truncado)" : content)
                        .append("\n```\n");
            } catch (Exception ignored) { }
        }
        for (File zipDir : new ArrayList<>(attachedZipDirs)) {
            sb.append(zipContextBlock(zipDir));
        }
        sb.append("\nArquivos do workspace:\n");
        List<String> files = new ArrayList<>();
        collectFiles(workspace, files);
        Collections.sort(files);
        for (int i = 0; i < Math.min(files.size(), 200); i++) {
            sb.append("- ").append(files.get(i)).append('\n');
        }
        if (activeDoc != null) {
            syncDocFromEditor();
            sb.append("\nArquivo atual: ").append(activeDoc.name)
                    .append(" (").append(Syntax.langLabel(activeDoc.lang())).append(")\n")
                    .append("```\n")
                    .append(activeDoc.text.length() > 12000
                            ? activeDoc.text.substring(0, 12000) + "\n... (truncado)"
                            : activeDoc.text)
                    .append("\n```\n");
            String sel = selectedText();
            if (!sel.isEmpty()) {
                sb.append("\nTrecho selecionado pelo usuário:\n```\n")
                        .append(sel.length() > 4000 ? sel.substring(0, 4000) : sel)
                        .append("\n```\n");
            }
        }
        // Memoria mantida pelo app: pedidos fixados + registro de
        // acoes + resumo do historico antigo (nesta ordem).
        sb.append(SessionMemory.pinnedBlock(
                new ArrayList<>(pinnedRequests)));
        sb.append(SessionMemory.actionLogBlock(
                new ArrayList<>(actionLog),
                new LinkedHashMap<>(actionLogOldCounts)));
        sb.append(HistoryCompactor.contextBlock(historySummary));
        return sb.toString();
    }

    private void collectFiles(File dir, List<String> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                collectFiles(f, out);
            } else {
                out.add(relPath(f));
            }
        }
    }

    private void refreshSendBtn() {
        ui.post(() -> {
            if (aiSendBtn != null) {
                aiSendBtn.setText(aiBusy ? "Parar" : "Enviar");
                aiSendBtn.setBackgroundColor(aiBusy ? RED : ACCENT);
            }
        });
    }

    /**
     * Soma tokens da sessao: usa o usage real do provedor quando ele
     * informa; senao estima caracteres/4 e marca como estimativa.
     */
    private void recordUsage(int estimatedChars) {
        if (AiEngine.lastUsageTokens > 0) {
            sessionTokens += AiEngine.lastUsageTokens;
            apiState = "Pronto";
        } else if (estimatedChars > 0) {
            sessionTokens += Math.max(1, estimatedChars / 4);
            sessionTokensEstimated = true;
            apiState = "Pronto";
        }
        AiEngine.resetUsage();
        ui.post(this::refreshStatus);
    }

    // ---------------- memoria da sessao + resumo do historico (1.2.8)

    /** Zera resumo, pedidos fixados e registro (nova conversa). */
    private void resetSessionMemory() {
        historySummary = "";
        summaryMsgTotal = 0;
        nextCompactAtChars = 0;
        forceCompactRequested = false;
        pinnedRequests.clear();
        actionLog.clear();
        actionLogOldCounts.clear();
    }

    /** Fixa o pedido do MK (primeiro sempre; novos relevantes). */
    private void maybePinRequest(String text) {
        try {
            boolean isFirst = pinnedRequests.isEmpty();
            if (!SessionMemory.shouldPin(text, isFirst)) return;
            List<String> updated = SessionMemory.pin(
                    new ArrayList<>(pinnedRequests), text);
            pinnedRequests.clear();
            pinnedRequests.addAll(updated);
        } catch (Throwable ignored) { }
    }

    /** Anota uma acao executada no registro mantido pelo app. */
    private void recordAction(String type, String detail, String result) {
        try {
            String time = new java.text.SimpleDateFormat("HH:mm",
                    java.util.Locale.getDefault())
                    .format(new java.util.Date());
            String entry = SessionMemory.formatEntry(type, time, detail,
                    SessionMemory.classify(result),
                    SessionMemory.resultSummary(type, result));
            List<String> updated = SessionMemory.record(
                    new ArrayList<>(actionLog), actionLogOldCounts, entry);
            actionLog.clear();
            actionLog.addAll(updated);
            saveSession();
        } catch (Throwable ignored) { }
    }

    /** /resumir: forca a compactacao agora (ou na proxima etapa). */
    private void requestManualCompact() {
        if (aiBusy) {
            forceCompactRequested = true;
            pushChat("sistema", "Beleza: resumo o histórico antigo na "
                    + "próxima etapa, sem interromper o trabalho. "
                    + "Pedidos fixados e registro de ações continuam "
                    + "inteiros.");
            return;
        }
        if (apiKey() == null) {
            pushChat("sistema", "Pra resumir eu preciso da chave de "
                    + "IA configurada (Configurações). Nada foi "
                    + "apagado.");
            return;
        }
        if (!freeModelGuard()) {
            pushChat("sistema", "O modelo " + currentModel()
                    + " não está confirmado como grátis, então não "
                    + "gastei um pedido resumindo. Troca pra um modelo "
                    + "com selo Grátis e manda /resumir de novo.");
            return;
        }
        if (HistoryCompactor.oldCount(new ArrayList<>(aiHistory)) == 0) {
            pushChat("sistema", "Histórico ainda curto ("
                    + aiHistory.size() + " mensagens): nada pra "
                    + "resumir por enquanto. O resumo automático entra "
                    + "sozinho quando passar de ~"
                    + (HistoryCompactor.TRIGGER_CHARS / 1000)
                    + " mil caracteres, ou manda /resumir quando o "
                    + "chat crescer.");
            return;
        }
        aiBusy = true;
        aiStopRequested = false;
        cancelAnnounced = false;
        runGeneration++;
        final int gen = turnQueue.beginTurn();
        refreshSendBtn();
        ui.post(this::refreshCancelBtn);
        setAiStatus("Resumindo histórico...");
        new Thread(() -> {
            try {
                maybeCompactHistory(true);
            } finally {
                ui.post(this::refreshStatus);
                finishTurn(gen);
            }
        }).start();
    }

    /**
     * Compacta a parte antiga do historico num resumo guardado na
     * sessao. Roda em thread de fundo (loop do agente ou /resumir).
     * Retorna true se resumiu. Falha = segue com as recentes
     * (truncado seguro), avisa num cartao e so tenta de novo quando
     * o historico crescer outro tanto - nada de gastar os 50
     * pedidos/dia do plano gratis tentando toda hora.
     * O historico VISIVEL (chatDisplay) nunca e tocado, nem os
     * pedidos fixados nem o registro de acoes.
     */
    private boolean maybeCompactHistory(boolean force) {
        // 1.4.11: na MK IA nao resume com o proprio modelo (o
        // texto a resumir nem caberia no contexto local e gastaria
        // minutos). O historico enxuto (MkIaPrompt.slimHistory)
        // ja mantem so as recentes dentro do teto.
        if (isMkIaProvider()) {
            if (force) {
                pushChat("sistema", "Na MK IA o historico ja vai "
                        + "enxuto sozinho (so as mensagens recentes "
                        + "cabem no contexto local), entao nao gasto "
                        + "tempo resumindo com ela. Nada foi apagado "
                        + "da tela.");
            }
            return false;
        }
        List<String[]> snap = new ArrayList<>(aiHistory);
        if (!HistoryCompactor.shouldCompact(snap, force,
                nextCompactAtChars)) {
            return false;
        }
        int old = HistoryCompactor.oldCount(snap);
        List<String[]> oldMsgs = new ArrayList<>(snap.subList(0, old));
        int totalChars = HistoryCompactor.charsOf(snap);
        ui.post(() -> setAiStatus(
                "Resumindo histórico pra economizar tokens..."));
        diag("compact", "inicio force=" + force + " msgs=" + snap.size()
                + " antigas=" + old + " chars=" + totalChars);
        try {
            String modeInfo = "modo " + aiMode() + ", autonomia "
                    + autonomy() + ", provedor " + currentProvider()
                    + ", modelo " + currentModel();
            String userPrompt = HistoryCompactor.summaryUserPrompt(
                    historySummary, oldMsgs, modeInfo);
            List<String[]> req = new ArrayList<>();
            req.add(new String[]{"user", userPrompt});
            AiEngine.resetUsage();
            String reply = AiEngine.chat(currentProvider(),
                    currentBaseUrl(), currentModel(), apiKey(),
                    HistoryCompactor.summarySystemPrompt(), req, 2200);
            recordUsage(userPrompt.length()
                    + (reply == null ? 0 : reply.length()));
            String summary = HistoryCompactor.capSummary(
                    ToolParser.strip(reply == null ? "" : reply));
            if (aiStopRequested) return false;
            if (summary.length() < 80) {
                throw new Exception("resumo veio vazio/curto demais");
            }
            // Remove so a parte antiga resumida, conferindo que o
            // inicio do historico continua o mesmo do snapshot.
            synchronized (aiHistory) {
                if (aiHistory.size() < old
                        || !aiHistory.get(0)[1].equals(snap.get(0)[1])
                        || !aiHistory.get(old - 1)[1]
                                .equals(snap.get(old - 1)[1])) {
                    diag("compact", "historico mudou durante o resumo; "
                            + "mantendo tudo");
                    return false;
                }
                for (int i = 0; i < old; i++) aiHistory.remove(0);
            }
            historySummary = summary;
            summaryMsgTotal += old;
            nextCompactAtChars = 0;
            saveSession();
            long ctx = HistoryCompactor.estimatedContextTokens(
                    historySummary, new ArrayList<>(aiHistory));
            diag("compact", "ok antigas=" + old + " resumoChars="
                    + summary.length() + " contextoEst=" + ctx);
            pushChat("sistema", "Histórico resumido pra economizar "
                    + "tokens (" + old + " mensagens antigas viraram "
                    + "resumo; total já resumido nesta conversa: "
                    + summaryMsgTotal + "). As mensagens continuam "
                    + "visíveis aqui, teus pedidos fixados e o registro "
                    + "de ações (arquivos, comandos do Termux, "
                    + "compilações) continuam inteiros, e as mensagens "
                    + "recentes vão na íntegra pra IA. Contexto "
                    + "estimado agora: ~" + formatTokens(ctx)
                    + " tokens.");
            ui.post(this::refreshStatus);
            return true;
        } catch (Throwable e) {
            if (aiStopRequested) return false;
            nextCompactAtChars = totalChars
                    + HistoryCompactor.RETRY_GROWTH_CHARS;
            saveSession();
            diag("compact", "falhou: " + e);
            pushChat("sistema", "Não consegui resumir o histórico "
                    + "agora (" + e.getMessage() + "). Continuei com "
                    + "as mensagens recentes pra não travar, nada foi "
                    + "apagado da tela e tento de novo quando o "
                    + "histórico crescer mais. Se repetir, manda "
                    + "/resumir ou troca o modelo.");
            return false;
        }
    }

    private void aiLoop(String mode, int gen) {
        boolean panelShown = false;
        // Nova tarefa: zera o registro de build pra trava valer
        // so pelo que acontecer nesta tarefa.
        buildOkThisTask = false;
        lastBuildErrorThisTask = "";
        controlRealActions = 0;
        controlRoundsSinceReal = 0;
        controlTargetPackage = null;
        controlTargetLaunchedAtMs = 0;
        controlTargetClosed = false;
        controlLaunchedAtByPkg.clear();
        controlClosedPkgs.clear();
        try {
            // 1.4.3: controle do celular = ate 100 rodadas; codigo
            // no Autonomo continua 14, demais modos 6. Se a IA
            // comecar a controlar no meio, o limite estende na hora.
            String lastRequest = "";
            for (int i = aiHistory.size() - 1; i >= 0; i--) {
                if ("user".equals(aiHistory.get(i)[0])
                        && !aiHistory.get(i)[1].startsWith("Resultados")) {
                    lastRequest = aiHistory.get(i)[1];
                    break;
                }
            }
            boolean controlTask =
                    ControlTools.looksLikeControlRequest(lastRequest);
            // 1.4.6: conferir acessibilidade ANTES de controlar.
            // Desligada, avisa uma vez com o caminho exato pra
            // ligar, em vez de enrolar rodadas sem agir. A
            // implementacao de acessibilidade nao muda.
            boolean a11yWarned = false;
            if (ControlTools.accessibilityWarningNeeded(
                    controlTask, accessibilityActive())) {
                a11yWarned = true;
                pushChat("sistema",
                        ControlTools.accessibilityHint());
            }
            int maxSteps = ControlTools.maxSteps(autonomy(), controlTask);
            boolean toolRetryDone = false;
            // 1.3.0: parada por erro repetido (nao queimar pedidos).
            ErrorLoop errorLoop = new ErrorLoop();
            for (int step = 0; step < maxSteps; step++) {
                if (aiStopRequested || !turnQueue.isCurrent(gen)) {
                    if (!cancelAnnounced) pushChat("sistema", "Interrompido por você.");
                    break;
                }
                // Resumo automatico do historico antigo quando
                // passa do limiar (ou /resumir pedido no meio).
                boolean forceCompact = forceCompactRequested;
                forceCompactRequested = false;
                maybeCompactHistory(forceCompact);
                if (aiStopRequested || !turnQueue.isCurrent(gen)) {
                    if (!cancelAnnounced) pushChat("sistema", "Interrompido por você.");
                    break;
                }
                List<String[]> history = HistoryCompactor
                        .historyToSend(new ArrayList<>(aiHistory));
                // 1.4.11: MK IA local - historico enxuto p/ caber
                // no contexto (6144/8192) junto do prompt enxuto
                // e ainda sobrar espaco pra resposta.
                if (isMkIaProvider()) {
                    boolean simple = MkIaPrompt
                            .simpleConversation(lastRequest, mode);
                    history = simple
                            ? MkIaPrompt.slimHistory(history,
                                    MkIaPrompt.SIMPLE_HISTORY_CHARS,
                                    MkIaPrompt.SIMPLE_HISTORY_MSGS)
                            : MkIaPrompt.slimHistory(history,
                                    MkIaTools.SIZE_3B.equals(
                                            mkIaSize())
                                            ? 10000 : 7000);
                }
                // Bolha ao vivo: o texto aparece conforme a IA escreve.
                final int bubbleIdx = chatDisplay.size();
                chatDisplay.add(new String[]{"assistant", "", selectedModelName()});
                ui.post(this::renderChat);
                long[] lastRender = {0};
                long[] lastSave = {0};
                saveSession();
                String prompt = systemPrompt(mode);
                int historyChars = prompt.length();
                for (String[] m : history) historyChars += m[1].length();
                AiEngine.resetUsage();
                if (panelShown) {
                    updateControlPanel(ControlTools.STATE_WAITING,
                            step, maxSteps, null, true);
                }
                String reply = AiEngine.chatStream(
                        currentProvider(),
                        currentBaseUrl(),
                        currentModel(),
                        apiKey(), prompt, history,
                        isMkIaProvider()
                                ? MkIaPrompt.maxTokens(
                                        lastRequest, mode) : 0,
                        new AiEngine.TokenCallback() {
                            @Override public void onToken(String cumulative) {
                              try {
                                String visible =
                                        ToolParser.visiblePrefix(cumulative);
                                if (bubbleIdx < chatDisplay.size()) {
                                    chatDisplay.get(bubbleIdx)[1] = visible.trim();
                                }
                                long now = System.currentTimeMillis();
                                if (now - lastRender[0] > 120) {
                                    lastRender[0] = now;
                                    ui.post(() -> {
                                        renderChat();
                                        setAiStatus("Copiloto escrevendo...");
                                    });
                                }
                                if (now - lastSave[0] > 2000) {
                                    lastSave[0] = now;
                                    saveSession();
                                }
                              } catch (Throwable ignored) { }
                            }
                            @Override public boolean cancelled() {
                                return aiStopRequested
                                        || !turnQueue.isCurrent(gen);
                            }
                        });
                recordUsage(historyChars + reply.length());
                // 1.4.4: se a IA afirmar sucesso de build sem
                // compilacao real registrada nesta tarefa, a
                // correcao do app entra na exibicao e no historico
                // (a IA ve a correcao na rodada seguinte).
                String guardedVisible = BuildClaimGuard.guard(
                        ToolParser.strip(reply), buildOkThisTask,
                        lastBuildErrorThisTask);
                aiHistory.add(new String[]{"assistant", reply});
                String visible = guardedVisible;
                List<String> parsedTools = ToolParser.parse(reply);
                if (bubbleIdx < chatDisplay.size()) {
                    if (visible.isEmpty()
                            || visible.trim().matches("[0-9\\W]{1,3}")) {
                        chatDisplay.remove(bubbleIdx);
                    } else {
                        chatDisplay.get(bubbleIdx)[1] = visible;
                    }
                }
                saveSession();
                ui.post(this::renderChat);
                if (aiStopRequested || !turnQueue.isCurrent(gen)) {
                    if (!cancelAnnounced) pushChat("sistema", "Interrompido por você.");
                    break;
                }
                if (parsedTools.isEmpty()
                        && ToolParser.hasUnparsedToolMarkup(reply)
                        && !"perguntar".equals(mode)) {
                    if (!toolRetryDone && step < maxSteps - 1) {
                        toolRetryDone = true;
                        pushChat("sistema", "A IA mandou a ação num "
                                + "formato que não consegui ler. Pedi "
                                + "para ela repetir no formato certo.");
                        boolean shizukuReply = reply.toLowerCase(
                                java.util.Locale.ROOT)
                                .contains("shizuku");
                        aiHistory.add(new String[]{"user",
                                "Sua última resposta não veio como ação "
                                + "legível (sem raciocínio interno, por "
                                + "favor). Repita usando EXATAMENTE "
                                + "este formato, um bloco por ação:\n"
                                + "```tool\n"
                                + (shizukuReply
                                        ? "{\"action\":\"shizuku_shell\","
                                                + "\"command\":"
                                                + "\"pm list packages\"}"
                                        : "{\"action\":\"read_file\","
                                                + "\"path\":\"arquivo\"}")
                                + "\n```"});
                        // Rodada perdida: nao e acao real; conta
                        // pro aviso de travado so se o painel ja
                        // nasceu (nao nasce travado apos codar).
                        controlRoundsSinceReal = ControlTools
                                .roundsSinceRealAfter(
                                        controlRoundsSinceReal,
                                        panelShown, false);
                        if (panelShown) {
                            updateControlPanel(
                                    ControlTools.STATE_WAITING,
                                    step, maxSteps, null, true);
                        }
                        continue;
                    }
                    pushChat("sistema", "A IA mandou a ação num formato "
                            + "que não consegui ler de novo. Tenta trocar "
                            + "o modelo ou pedir de outro jeito.");
                    break;
                }
                String visibleTrim = visible.trim();
                boolean garbageReply = parsedTools.isEmpty()
                        && visibleTrim.matches("[0-9\\W]{1,3}");
                if (reply.trim().isEmpty() || garbageReply
                        || (visible.isEmpty() && parsedTools.isEmpty())) {
                    String lastUser = "";
                    for (int i = aiHistory.size() - 1; i >= 0; i--) {
                        if ("user".equals(aiHistory.get(i)[0])
                                && !aiHistory.get(i)[1]
                                        .startsWith("Resultados")) {
                            lastUser = aiHistory.get(i)[1];
                            break;
                        }
                    }
                    pushChat("iaerro", lastUser);
                    break;
                }
                if ("perguntar".equals(mode) && !parsedTools.isEmpty()) {
                    pushChat("sistema", "Modo Perguntar: bloqueei a ação "
                            + "que a IA tentou executar. Para ela mexer "
                            + "em arquivos/terminal, troca para Editar ou "
                            + "Agente.");
                    break;
                }
                List<String> tools = "perguntar".equals(mode)
                        ? Collections.emptyList() : parsedTools;
                if (tools.isEmpty()) break;

                // 1.4.3: acao de controle nesta rodada -> limite 100
                // e painel flutuante ANTES de executar (ele precisa
                // estar na tela quando o outro app abrir).
                for (String json : tools) {
                    try {
                        String act = new JSONObject(json)
                                .optString("action");
                        if (ControlTools.isControlAction(act)) {
                            if (!controlTask) {
                                controlTask = true;
                                maxSteps = ControlTools.extendLimit(
                                        maxSteps, true);
                            }
                            if (!a11yWarned && ControlTools
                                    .accessibilityWarningNeeded(
                                            true,
                                            accessibilityActive())) {
                                a11yWarned = true;
                                pushChat("sistema", ControlTools
                                        .accessibilityHint());
                            }
                            if (!panelShown) {
                                panelShown = true;
                                // Painel nao nasce travado: rodadas
                                // de codigo anteriores nao contam.
                                controlRoundsSinceReal = 0;
                                showControlPanel(step, maxSteps,
                                        controlActionLabel(json));
                            }
                            break;
                        }
                    } catch (Throwable ignored) { }
                }
                StringBuilder results = new StringBuilder("Resultados das ferramentas:\n");
                boolean realActionThisStep = false;
                boolean errorLoopStop = false;
                String errorLoopWhat = "";
                for (String json : tools) {
                    if (aiStopRequested || !turnQueue.isCurrent(gen)) break;
                    pushChat("sistema", toolStepLabel(json));
                    if (panelShown) {
                        updateControlPanel(
                                ControlTools.STATE_CONTROLLING,
                                step, maxSteps,
                                controlActionLabel(json), false);
                    }
                    String toolResult = executeAction(json, mode, gen);
                    results.append(toolResult).append("\n---\n");
                    // 1.4.5: so acao real com sucesso conta no
                    // painel e zera o aviso de travado. Turno
                    // velho nao mexe no painel do turno novo.
                    try {
                        JSONObject rj = new JSONObject(json);
                        if (!stopped(gen)
                                && ControlTools.isRealControlAction(
                                rj.optString("action"),
                                rj.optString("command"))
                                && ControlTools.resultSucceeded(
                                        toolResult)) {
                            controlRealActions++;
                            controlRoundsSinceReal = 0;
                            realActionThisStep = true;
                            if (panelShown) {
                                updateControlPanel(
                                        ControlTools.STATE_CONTROLLING,
                                        step, maxSteps,
                                        controlActionLabel(json),
                                        false);
                            }
                        }
                    } catch (Throwable ignored) { }
                    // Erro repetido: 1a repeticao avisa a IA pra mudar
                    // de estrategia; 2a para o loop e devolve pro MK.
                    try {
                        JSONObject tj = new JSONObject(json);
                        String tAction = tj.optString("action");
                        String tCmd = tj.optString("command");
                        if (tCmd.isEmpty()) tCmd = tj.optString("path");
                        String outcome = SessionMemory.classify(toolResult);
                        boolean isError = outcome.startsWith("erro");
                        int loopVerdict = errorLoop.onResult(
                                tAction, tCmd, toolResult, isError);
                        if (loopVerdict == ErrorLoop.WARN) {
                            results.append("AVISO DO APP: esse comando "
                                    + "falhou com o mesmo erro da "
                                    + "tentativa anterior. Mude de "
                                    + "estratégia antes de tentar de "
                                    + "novo; não repita igual.\n---\n");
                            pushChat("sistema", "A IA repetiu um erro; "
                                    + "avisei pra ela mudar de estratégia.");
                        } else if (loopVerdict == ErrorLoop.STOP) {
                            errorLoopStop = true;
                            errorLoopWhat = tAction
                                    + (tCmd.isEmpty() ? "" : " " + tCmd);
                            break;
                        }
                    } catch (Throwable ignored) { }
                }
                aiHistory.add(new String[]{"user", results.toString()});
                controlRoundsSinceReal = ControlTools
                        .roundsSinceRealAfter(controlRoundsSinceReal,
                                panelShown, realActionThisStep);
                if (errorLoopStop) {
                    pushChat("sistema", "Parei a IA: ela repetiu o mesmo "
                            + "erro 3 vezes (" + errorLoopWhat + "). "
                            + "Parei pra não gastar seus pedidos à toa. "
                            + "Me diz como quer seguir, ou pede pra ela "
                            + "tentar de outro jeito.");
                    break;
                }
                if (step == maxSteps - 1) {
                    pushChat("sistema", "Parei depois de " + maxSteps
                            + " rodadas de ações. Peca para continuar se precisar.");
                }
            }
            if (!aiStopRequested && turnQueue.isCurrent(gen)) {
                notifyAiDone();
            }
        } catch (Throwable e) {
            apiState = "Erro";
            ui.post(this::refreshStatus);
            log("aiLoop falhou: " + e);
            pushChat("sistema", "Não consegui falar com a IA: " + e.getMessage()
                    + "\nConfira internet, chave e modelo em Configurações.");
        } finally {
            if (panelShown) hideControlPanel();
            finishTurn(gen);
        }
    }

    /** Rotulo simples da acao pro painel flutuante. */
    private String controlActionLabel(String json) {
        try {
            JSONObject a = new JSONObject(json);
            String detail = a.optString("package",
                    a.optString("pkg")).trim();
            return ControlTools.simpleActionLabel(
                    a.optString("action"), detail);
        } catch (Throwable e) {
            return "Executando ação";
        }
    }

    /**
     * 1.4.4: painel flutuante compacto enquanto a IA controla o
     * celular (o da 1.4.3 tampava muito a tela, MK 2026-12-29):
     * faixa pequena no topo com estado, rodada/tempo, Parar de
     * verdade (cancelRunning) e Ocultar. Oculto, sobra so um
     * botaozinho discreto na borda direita pra reabrir (o Parar
     * volta ao reabrir). Sem permissao de sobreposicao, avisa no
     * chat com o passo pra conceder e a tarefa continua.
     */
    private void showControlPanel(int step, int max, String last) {
        // Geracao do painel (rodada 2 E): show/hide velho nao
        // age sobre painel novo (remocao atrasada idem).
        final int panelGen = ++controlPanelGen;
        controlStartedAt = System.currentTimeMillis();
        controlStep = step;
        controlMax = max;
        controlLast = last == null ? "" : last;
        controlState = ControlTools.STATE_CONTROLLING;
        controlWaiting = false;
        controlPanelHidden = false;
        ui.post(() -> {
            if (panelGen != controlPanelGen) return;
            if (controlPanelActive) {
                controlPanelHidden = false;
                applyControlPanelVisibility();
                refreshControlPanel();
                startControlPanelTick(panelGen);
                return;
            }
            if (Build.VERSION.SDK_INT >= 23
                    && !Settings.canDrawOverlays(this)) {
                if (!overlayWarned) {
                    overlayWarned = true;
                    pushChat("sistema",
                            ControlTools.overlayPermissionHint());
                }
                return;
            }
            try {
                LinearLayout panel = new LinearLayout(this);
                panel.setOrientation(LinearLayout.HORIZONTAL);
                panel.setGravity(Gravity.CENTER_VERTICAL);
                // Rodada 3: painel 372dp + linha curta, com
                // respiro >= 8dp entre estado/contador/
                // Ocultar/Parar e nas bordas — o relogio
                // (00:35) nao trunca mais atras do Ocultar.
                panel.setPadding(dp(12), dp(2), dp(8), dp(2));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor("#F21E1E1E"));
                bg.setCornerRadius(dp(24));
                bg.setStroke(dp(1), BORDER);
                panel.setBackground(bg);
                panel.setElevation(dp(8));

                cpState = tv("", 12,
                        Color.parseColor("#4EC9B0"), true);
                cpState.setSingleLine(true);
                // Tela estreita: encolhe a fonte em vez de
                // truncar o texto (minSdk 26 tem autosize).
                cpState.setAutoSizeTextTypeUniformWithConfiguration(
                        10, 12, 1,
                        android.util.TypedValue
                                .COMPLEX_UNIT_SP);
                panel.addView(cpState);

                cpLine = tv("", 11, TEXT, false);
                cpLine.setSingleLine(true);
                cpLine.setAutoSizeTextTypeUniformWithConfiguration(
                        9, 11, 1,
                        android.util.TypedValue
                                .COMPLEX_UNIT_SP);
                cpLine.setPadding(dp(10), 0, dp(10), 0);
                panel.addView(cpLine, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

                Button hide = btn(ControlTools.HIDE_LABEL, v -> {
                    controlPanelHidden = true;
                    applyControlPanelVisibility();
                });
                hide.setMinHeight(0);
                hide.setMinWidth(dp(64));
                hide.setPadding(dp(10), 0, dp(10), 0);
                hide.setTextSize(11);
                // Contraste + alvo delimitado (rodada 2 H):
                // texto claro sobre fundo/borda proprios, nao
                // texto apagado solto no painel.
                hide.setTextColor(Color.WHITE);
                GradientDrawable hideBg = new GradientDrawable();
                hideBg.setColor(Color.parseColor("#3A3A3A"));
                hideBg.setCornerRadius(dp(22));
                hideBg.setStroke(dp(1),
                        Color.parseColor("#8A8A8A"));
                hide.setBackground(hideBg);
                hide.setContentDescription(
                        "Ocultar o painel de controle");
                panel.addView(hide, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dp(ControlTools.STOP_MIN_HEIGHT_DP)));

                Button stop = btn("Parar", v -> {
                    updateControlPanel(ControlTools.STATE_STOPPED,
                            controlStep, controlMax, null, false);
                    cancelRunning("painel-controle");
                    hideControlPanel();
                });
                stop.setMinHeight(0);
                stop.setMinWidth(0);
                stop.setPadding(dp(8), 0, dp(8), 0);
                stop.setBackgroundColor(Color.parseColor("#C42B1C"));
                stop.setTextColor(Color.WHITE);
                stop.setTextSize(13);
                stop.setContentDescription(
                        "Parar o controle do celular agora");
                LinearLayout.LayoutParams stopLp =
                        new LinearLayout.LayoutParams(
                                dp(72),
                                dp(ControlTools
                                        .STOP_MIN_HEIGHT_DP));
                // Respiro >= 8dp entre Ocultar e Parar.
                stopLp.leftMargin = dp(8);
                panel.addView(stop, stopLp);

                int type = Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE;
                WindowManager.LayoutParams lp =
                        new WindowManager.LayoutParams(
                                Math.min(dp(ControlTools
                                                .PANEL_MAX_WIDTH_DP),
                                        getResources().getDisplayMetrics()
                                                .widthPixels - dp(16)),
                                dp(ControlTools.PANEL_HEIGHT_DP),
                                type,
                                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                        | WindowManager.LayoutParams
                                                .FLAG_NOT_TOUCH_MODAL,
                                PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = dp(8);
                WindowManager wm = (WindowManager)
                        getSystemService(Context.WINDOW_SERVICE);
                wm.addView(panel, lp);
                controlPanel = panel;

                // Botaozinho de reabrir, colado na borda direita.
                Button reopen = btn("◂", v -> {
                    controlPanelHidden = false;
                    applyControlPanelVisibility();
                    refreshControlPanel();
                });
                reopen.setMinHeight(0);
                reopen.setMinWidth(0);
                reopen.setPadding(0, 0, 0, 0);
                reopen.setTextSize(16);
                reopen.setTextColor(Color.WHITE);
                GradientDrawable rbg = new GradientDrawable();
                rbg.setColor(Color.parseColor("#E61E1E1E"));
                rbg.setCornerRadii(new float[]{
                        dp(12), dp(12), 0, 0, 0, 0, dp(12), dp(12)});
                rbg.setStroke(dp(1), BORDER);
                reopen.setBackground(rbg);
                reopen.setContentDescription(
                        ControlTools.REOPEN_DESCRIPTION);
                reopen.setVisibility(View.GONE);
                WindowManager.LayoutParams rlp =
                        new WindowManager.LayoutParams(
                                dp(ControlTools.REOPEN_SIZE_DP),
                                dp(ControlTools.REOPEN_SIZE_DP),
                                type,
                                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                        | WindowManager.LayoutParams
                                                .FLAG_NOT_TOUCH_MODAL,
                                PixelFormat.TRANSLUCENT);
                rlp.gravity = Gravity.TOP | Gravity.END;
                rlp.y = dp(8);
                wm.addView(reopen, rlp);
                controlReopen = reopen;

                controlPanelActive = true;
                refreshControlPanel();
                startControlPanelTick(panelGen);
            } catch (Throwable e) {
                log("painel de controle falhou: " + e);
                if (!overlayWarned) {
                    overlayWarned = true;
                    pushChat("sistema",
                            ControlTools.overlayPermissionHint());
                }
            }
        });
    }

    /** Relogio do painel da geracao vigente. */
    private void startControlPanelTick(int panelGen) {
        Runnable tick = new Runnable() {
            @Override public void run() {
                if (!controlPanelActive
                        || panelGen != controlPanelGen) return;
                refreshControlPanel();
                ui.postDelayed(this, 1000);
            }
        };
        ui.postDelayed(tick, 1000);
    }

    /** Ocultar mostra so o botaozinho da borda; reabrir volta tudo. */
    private void applyControlPanelVisibility() {
        if (controlPanel != null) {
            controlPanel.setVisibility(controlPanelHidden
                    ? View.GONE : View.VISIBLE);
        }
        if (controlReopen != null) {
            controlReopen.setVisibility(controlPanelHidden
                    ? View.VISIBLE : View.GONE);
        }
    }

    private void updateControlPanel(String state, int step, int max,
            String last, boolean waiting) {
        controlState = state;
        controlStep = step;
        controlMax = max;
        if (last != null && !last.isEmpty()) controlLast = last;
        controlWaiting = waiting;
        ui.post(this::refreshControlPanel);
    }

    private void refreshControlPanel() {
        if (!controlPanelActive || cpState == null) return;
        boolean stopped = ControlTools.STATE_STOPPED.equals(controlState);
        // 1.4.5: varias rodadas sem acao real = travado, mesmo
        // aguardando o modelo; volta a Controlando na proxima
        // acao real (controlRoundsSinceReal zera).
        boolean stuck = !stopped && ControlTools.isStuck(
                controlRoundsSinceReal);
        // Rodada 3: aguardando aparece no ESTADO (curto),
        // nao na linha do contador — linha curta nao
        // trunca o relogio atras do Ocultar.
        cpState.setText("● " + (stuck
                ? ControlTools.STATE_STUCK
                : controlWaiting && !stopped
                        ? ControlTools.STATE_WAITING
                        : controlState));
        cpState.setTextColor(stopped || stuck
                ? Color.parseColor("#F48771")
                : controlWaiting
                        ? Color.parseColor("#DCDCAA")
                        : Color.parseColor("#4EC9B0"));
        long elapsed = controlStartedAt == 0 ? 0
                : System.currentTimeMillis() - controlStartedAt;
        // Numero principal = acoes reais, nao rodadas do modelo.
        // Travado: estado ja e longo, linha fica so com o contador
        // pra nao apertar Ocultar/Parar na faixa compacta.
        cpLine.setText(stuck
                ? ControlTools.actionsText(controlRealActions)
                : ControlTools.compactActionsLine(
                        controlRealActions, elapsed, controlWaiting));
        cpLine.setContentDescription("Última ação: "
                + (controlLast.isEmpty() ? "—" : controlLast));
    }

    /** Some com o painel e com o botaozinho da borda. */
    private void hideControlPanel() {
        final int gen = ++controlPanelGen;
        ui.post(() -> {
            if (gen != controlPanelGen) return;
            if (!controlPanelActive) return;
            controlPanelHidden = false;
            applyControlPanelVisibility();
            controlState = ControlTools.STATE_STOPPED;
            controlWaiting = false;
            refreshControlPanel();
            ui.postDelayed(() -> {
                if (gen != controlPanelGen || !controlPanelActive) return;
                try {
                    WindowManager wm = (WindowManager)
                            getSystemService(Context.WINDOW_SERVICE);
                    if (controlPanel != null) wm.removeView(controlPanel);
                    if (controlReopen != null) {
                        wm.removeView(controlReopen);
                    }
                } catch (Throwable ignored) { }
                controlPanel = null;
                controlReopen = null;
                controlPanelActive = false;
                controlPanelHidden = false;
            }, 900);
        });
    }

    /** Mostra o código sendo escrito linha a linha no editor. Fora da UI. */
    private void typewriterWrite(File f, String oldContent, String newContent) {
        lastAiEditFile = f;
        lastAiEditOld = oldContent;
        String speed = prefs.getString("writeSpeed", "normal");
        CountDownLatch done = new CountDownLatch(1);
        ui.post(() -> {
            // Abre o arquivo para ele ver escrevendo.
            Doc doc = null;
            for (Doc d : docs) if (f.equals(d.file)) doc = d;
            if (doc == null) {
                doc = new Doc();
                doc.name = f.getName();
                doc.file = f;
                docs.add(doc);
            }
            doc.text = newContent;
            doc.dirty = false;
            activateDoc(doc);
            if (!landscape() && sidebarVisible) {
                sidebarVisible = false;
                buildUi();
            }
            if ("instantaneo".equals(speed) || editor == null) {
                loadActiveIntoEditor();
                done.countDown();
                return;
            }
            String[] lines = newContent.split("\n", -1);
            int delayMs = "lento".equals(speed) ? 120 : "rapido".equals(speed) ? 12 : 40;
            int linesPerTick = Math.max(1,
                    (int) Math.ceil(lines.length / (15000.0 / delayMs)));
            if ("lento".equals(speed)) linesPerTick = 1;
            final int perTick = linesPerTick;
            final int[] shown = {0};
            final Doc fdoc = doc;
            Runnable tick = new Runnable() {
                @Override public void run() {
                    if (aiStopRequested || shown[0] >= lines.length) {
                        guard = true;
                        editor.setText(newContent);
                        editor.setSelection(newContent.length());
                        guard = false;
                        Syntax.highlight(editor.getText(), fdoc.lang());
                        updateLineNumbers();
                        scrollEditorToCursor();
                        done.countDown();
                        return;
                    }
                    shown[0] = Math.min(lines.length, shown[0] + perTick);
                    StringBuilder partial = new StringBuilder();
                    for (int i = 0; i < shown[0]; i++) {
                        if (i > 0) partial.append('\n');
                        partial.append(lines[i]);
                    }
                    guard = true;
                    editor.setText(partial.toString());
                    editor.setSelection(partial.length());
                    // Destaca a linha recem-escrita.
                    int lineStart = partial.lastIndexOf("\n") + 1;
                    editor.getText().setSpan(
                            new android.text.style.BackgroundColorSpan(SEL_BG),
                            lineStart, partial.length(),
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    Syntax.highlight(editor.getText(), fdoc.lang());
                    guard = false;
                    updateLineNumbers();
                    scrollEditorToCursor();
                    ui.postDelayed(this, delayMs);
                }
            };
            ui.post(tick);
        });
        try {
            done.await(60, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) { }
    }

    private void scrollEditorToCursor() {
        if (editorScroll == null || editor == null) return;
        editorScroll.post(() -> {
            if (editor.getLayout() != null) {
                int line = editor.getLayout()
                        .getLineForOffset(editor.getSelectionStart());
                int y = editor.getLayout().getLineTop(line) - dp(80);
                editorScroll.scrollTo(0, Math.max(0, y));
            }
        });
    }

    private void undoAiEdit() {
        if (lastAiEditFile == null || lastAiEditOld == null) {
            toast("Nenhuma edição da IA para desfazer.");
            return;
        }
        File f = lastAiEditFile;
        String old = lastAiEditOld;
        lastAiEditFile = null;
        lastAiEditOld = null;
        writeText(f, old);
        for (Doc d : docs) {
            if (f.equals(d.file)) {
                d.text = old;
                d.dirty = false;
                if (d == activeDoc) loadActiveIntoEditor();
            }
        }
        pushChat("sistema", "Edição da IA desfeita em " + f.getName() + ".");
        toast("Edição da IA desfeita.");
    }

    /** Usuario pediu arquivo vazio explicitamente na ultima mensagem? */
    private boolean userAskedEmptyFile() {
        try {
            for (int i = aiHistory.size() - 1; i >= 0; i--) {
                String[] m = aiHistory.get(i);
                if ("user".equals(m[0])) {
                    String t = normalize(m[1]);
                    return t.contains("arquivo vazio")
                            || t.contains("em branco")
                            || t.contains("empty file")
                            || t.contains("limpar o arquivo")
                            || t.contains("apagar o conteudo");
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /** Rotulo amigavel do passo (nunca mostra marcacao crua no chat). */
    private String toolStepLabel(String json) {
        try {
            JSONObject a = new JSONObject(json);
            String action = a.optString("action");
            String path = a.optString("path");
            switch (action) {
                case "read_file": return "Lendo " + path;
                case "read_range": return "Lendo trecho de " + path;
                case "search_in_files":
                    return "Buscando nos arquivos: "
                            + a.optString("query");
                case "write_file": return "Editando " + path;
                case "create_file": return "Criando " + path;
                case "delete_file": return "Excluindo " + path;
                case "list_files": return "Listando arquivos do workspace";
                case "git_status": return "Vendo o estado do Git";
                case "inspect_apk": return "Inspecionando APK " + path;
                case "replace_in_files":
                    return "Substituindo no projeto: "
                            + a.optString("query");
                case "compile_apk": {
                    String proj = a.optString("project");
                    return "Compilando APK"
                            + (proj.isEmpty() ? "" : " de " + proj) + "...";
                }
                case "run_terminal":
                    return "Rodando no terminal: " + a.optString("command");
                case "run_termux":
                    return "Rodando no Termux: " + a.optString("command");
                case "cacar_termux":
                    return "Caçando no Termux: " + a.optString("query");
                case "shizuku_shell":
                    return "Rodando via Shizuku: " + a.optString("command");
                case "shizuku_install": return "Instalando APK via Shizuku";
                case "shizuku_launch": return "Abrindo app via Shizuku";
                case "shizuku_close": return "Fechando app via Shizuku";
                case "shizuku_screenshot": return "Print via Shizuku";
                case "shizuku_tap": return "Tocando na tela via Shizuku";
                case "shizuku_swipe": return "Deslizando via Shizuku";
                case "shizuku_type": return "Digitando via Shizuku";
                case "shizuku_back": return "Voltar via Shizuku";
                case "shizuku_logcat": return "Lendo log via Shizuku";
                case "shizuku_grant": return "Concedendo permissão via Shizuku";
                case "shizuku_clear": return "Limpando dados via Shizuku";
                default: return "Executando " + action;
            }
        } catch (Throwable e) {
            return "Executando ação da IA";
        }
    }

    /**
     * Turno parado? (fechamento 1.4.8) Parar pedido OU geracao
     * nao vigente. E a unica forma de conferir parada dentro da
     * execucao de acoes: aiStopRequested sozinho revive quando
     * um turno novo limpa a flag.
     */
    private boolean stopped(int gen) {
        return ControlTools.turnStopped(aiStopRequested,
                turnQueue.isCurrent(gen));
    }

    /** Loop de teste parado? Geracao propria, idem. */
    private boolean testStopped(int testGen) {
        return ControlTools.turnStopped(aiStopRequested,
                testGen == testGeneration);
    }

    /** Executa uma ação da IA (com aprovacao se for mutacao). Fora da UI. */
    /**
     * Executa a acao e anota no registro mantido pelo app (arquivo,
     * comando Termux/terminal, caca). Compilacao e registrada em
     * compileApkBlocking (cobre tambem o compilar local).
     * A geracao do turno propaga pra tudo que pode agir
     * (executeShizukuAction/foregroundBlock/sleep/approveDialog/
     * ShizukuBridge.exec/shells): turno velho nao age.
     */
    private String executeAction(String json, String mode, int gen) {
        if (stopped(gen)) {
            return "Ação CANCELADA pelo usuário (Parar). "
                    + "Nada foi executado.";
        }
        String result = executeActionInner(json, mode, gen);
        try {
            JSONObject a = new JSONObject(json);
            String action = a.optString("action");
            String type = SessionMemory.actionType(action);
            if (type != null && !"compile_apk".equals(action)) {
                String detail = action;
                String path = a.optString("path");
                String cmd = a.optString("command");
                String query = a.optString("query");
                if (!path.isEmpty()) detail += " " + path;
                else if (!cmd.isEmpty()) detail += " `$ " + cmd + "`";
                else if (!query.isEmpty()) detail += " \"" + query + "\"";
                recordAction(type, detail, result);
            }
        } catch (Throwable ignored) { }
        return result;
    }

    /** Inteiro de argumento da IA (numero ou texto numerico). */
    private static int argInt(JSONObject a, String... keys) {
        for (String k : keys) {
            if (a.has(k)) {
                int v = a.optInt(k, Integer.MIN_VALUE);
                if (v != Integer.MIN_VALUE) return v;
                try {
                    return Integer.parseInt(a.optString(k).trim());
                } catch (Exception ignored) { }
            }
        }
        return 0;
    }

    private String executeActionInner(String json, String mode,
            int gen) {
        try {
            if (stopped(gen)) {
                return "Ação CANCELADA pelo usuário (Parar). "
                        + "Nada foi executado.";
            }
            JSONObject a = new JSONObject(json);
            String action = a.optString("action");
            String path = a.optString("path");
            if ("perguntar".equals(mode)) {
                pushChat("sistema", "Modo Perguntar: ação bloqueada ("
                        + action + "). Nada foi executado.");
                return action + " BLOQUEADO: modo Perguntar não executa "
                        + "ferramentas. Responda só em texto.";
            }
            if ("editar".equals(mode)
                    && !"write_file".equals(action)
                    && !"create_file".equals(action)) {
                pushChat("sistema", "Modo Editar: ação bloqueada ("
                        + action + "). Só edição do arquivo atual.");
                return action + " BLOQUEADO: modo Editar só edita o "
                        + "arquivo atual, sem terminal/Termux/compilar.";
            }
            switch (action) {
                case "list_files": {
                    List<String> files = new ArrayList<>();
                    collectFiles(workspace, files);
                    Collections.sort(files);
                    return "list_files: " + String.join(", ", files);
                }
                case "read_file": {
                    File f = safeWorkspaceFile(path);
                    if (f == null || !f.exists()) return "read_file " + path + ": não existe.";
                    String content = readText(f);
                    return "read_file " + path + ":\n"
                            + (content.length() > 8000
                                    ? content.substring(0, 8000) + "\n... (truncado)"
                                    : content);
                }
                case "read_range": {
                    File f = safeWorkspaceFile(path);
                    if (f == null || !f.exists()) {
                        return "read_range " + path + ": não existe.";
                    }
                    int start = argInt(a, "startLine", "start_line",
                            "start", "inicio");
                    int end = argInt(a, "endLine", "end_line", "end",
                            "fim");
                    return "read_range " + path + ":\n"
                            + FileTools.readRange(readText(f), start, end);
                }
                case "search_in_files": {
                    String query = a.optString("query",
                            a.optString("pattern", a.optString("term")));
                    return FileTools.searchInFiles(workspace, query,
                            path, a.optString("glob"), 0);
                }
                case "git_status": {
                    if (!termuxInstalled()) {
                        return "git_status: Termux não instalado.";
                    }
                    File dir = gitProjectDir();
                    String out = runTermuxCaptureBlocking(
                            GitTools.statusCommand(
                                    dir.getAbsolutePath()), 60, gen);
                    GitTools.Status st = GitTools.parseCombined(out);
                    gitStatus = st;
                    gitDir = dir;
                    return "git_status " + dir.getName() + ":\n"
                            + GitTools.summary(st, dir.getName());
                }
                case "inspect_apk": {
                    File f = safeWorkspaceFile(path);
                    if (f == null || !f.isFile()) {
                        return "inspect_apk " + path + ": nao existe no workspace.";
                    }
                    return "inspect_apk " + path + ":\n"
                            + apkPackageReport(f) + "\n\n"
                            + ApkInspector.inspect(f);
                }
                case "replace_in_files": {
                    String query = a.optString("query",
                            a.optString("pattern", a.optString("term")));
                    String replacement = a.optString("replacement",
                            a.optString("replace", a.optString("novo")));
                    FileTools.ReplacePlan plan = FileTools.planReplace(
                            workspace, query, replacement, path,
                            a.optString("glob"));
                    if (!plan.error.isEmpty()) return plan.error;
                    String summary = plan.summary(workspace, query, replacement);
                    if (!approve("Substituir no projeto", summary, gen)) {
                        pushChat("sistema", "Voce rejeitou a substituicao no projeto.");
                        return "replace_in_files: REJEITADO pelo usuario.\n" + summary;
                    }
                    if (stopped(gen)) {
                        return "replace_in_files CANCELADO pelo "
                                + "usuário (Parar). Nada foi alterado.";
                    }
                    String result = FileTools.applyReplace(workspace, plan);
                    pushChat("sistema", result);
                    ui.post(() -> { if (sidebarContainer != null) fillSidebar(); });
                    return result + "\n" + summary;
                }
                case "write_file":
                case "create_file": {
                    if ("editar".equals(mode) && (activeDoc == null
                            || !path.equals(activeDoc.name)
                            && !path.equals(activeDoc.file == null ? ""
                                    : relPath(activeDoc.file)))) {
                        return action + " recusado: no modo Editar só o arquivo atual.";
                    }
                    File f = safeWorkspaceFile(path);
                    boolean outsideWs = f == null;
                    if (outsideWs) f = resolveToolFile(path);
                    // Julgamento unificado (1.3.1): fora do workspace
                    // ou persistencia confirma sempre, igual comando.
                    CommandGuard.Result fg =
                            CommandGuard.classifyFileWrite(path, workspace);
                    if (fg.level == CommandGuard.Level.BLOCKED) {
                        pushChat("sistema", "Escrita bloqueada por "
                                + "segurança (" + fg.reason + "): "
                                + path);
                        return action + " " + path + " BLOQUEADO por "
                                + "segurança: " + fg.reason
                                + ". Mude de estratégia.";
                    }
                    boolean forcedOk = false;
                    if (fg.level == CommandGuard.Level.DESTRUCTIVE) {
                        if (!approveForced(
                                "Escrita fora do projeto — confirma?",
                                "A IA quer escrever em " + path + " ("
                                        + fg.reason + ").\n\nIsso pode "
                                        + "não ter desfazer.", gen)) {
                            pushChat("sistema", "Você recusou a "
                                    + "escrita fora do projeto: "
                                    + path);
                            return action + " " + path
                                    + ": REJEITADO pelo usuário ("
                                    + fg.reason + "). Não tente o "
                                    + "mesmo de outro jeito.";
                        }
                        forcedOk = true;
                    }
                    String content = a.optString("content");
                    String normPath = path.replace('\\', '/');
                    if (normPath.startsWith(".code-mobile/")
                            || normPath.contains("/.code-mobile/")) {
                        return action + " " + path + " BLOQUEADO: "
                                + ".code-mobile/ é pasta interna do app.";
                    }
                    if (content.trim().isEmpty()
                            && !userAskedEmptyFile()) {
                        pushChat("sistema", "Bloqueei a criação de "
                                + path + " vazio. A IA tem que mandar "
                                + "o conteúdo completo.");
                        return action + " " + path + " BLOQUEADO: "
                                + "conteúdo vazio. Não crie arquivo "
                                + "vazio/de teste; mande o conteúdo "
                                + "completo ou pergunte ao usuário. "
                                + "Só crie vazio se ele pedir "
                                + "explicitamente.";
                    }
                    String old = f.exists() && f.isFile()
                            ? readText(f) : "";
                    String title = (f.exists() ? "Editar " : "Criar ") + path;
                    if (!forcedOk
                            && !approve(title, diffSummary(old, content),
                                    gen)) {
                        pushChat("sistema", "Você rejeitou: " + title);
                        return action + " " + path + ": REJEITADO pelo usuário.";
                    }
                    if (stopped(gen)) {
                        return action + " " + path + " CANCELADO "
                                + "pelo usuário (Parar). Nada foi "
                                + "gravado.";
                    }
                    if (!writeText(f, content)) return action + " " + path + ": falha ao gravar.";
                    if (!outsideWs) {
                        pushChat("sistema", "Escrevendo " + path
                                + " na sua tela...");
                        typewriterWrite(f, old, content);
                    }
                    pushChat("sistema", "Aplicado: " + title
                            + " (botão \"Desfazer edição da IA\" restaura o anterior)");
                    ui.post(() -> {
                        if (sidebarContainer != null) fillSidebar();
                        refreshTabs();
                    });
                    advancePlanStage(false);
                    return action + " " + path + ": OK (" + content.length() + " caracteres).";
                }
                case "delete_file": {
                    File f = safeWorkspaceFile(path);
                    if (f == null) f = resolveToolFile(path);
                    if (f == null || !f.exists()) return "delete_file " + path + ": não existe.";
                    CommandGuard.Result dg =
                            CommandGuard.classifyFileWrite(path, workspace);
                    if (dg.level == CommandGuard.Level.BLOCKED) {
                        pushChat("sistema", "Exclusão bloqueada por "
                                + "segurança (" + dg.reason + "): "
                                + path);
                        return "delete_file " + path + " BLOQUEADO por "
                                + "segurança: " + dg.reason + ".";
                    }
                    boolean delOk = dg.level
                            == CommandGuard.Level.DESTRUCTIVE
                            ? approveForced(
                                    "Excluir fora do projeto — confirma?",
                                    "A IA quer excluir " + path + " ("
                                            + dg.reason + ").\n\nIsso "
                                            + "não tem desfazer.", gen)
                            : approve("Excluir " + path,
                                    "A IA quer excluir este arquivo. "
                                            + "Isso não tem desfazer.",
                                    gen);
                    if (!delOk) {
                        pushChat("sistema", "Você rejeitou excluir " + path);
                        return "delete_file " + path + ": REJEITADO pelo usuário.";
                    }
                    if (stopped(gen)) {
                        return "delete_file " + path + " CANCELADO "
                                + "pelo usuário (Parar). Nada foi "
                                + "excluído.";
                    }
                    boolean ok = deleteRecursive(f);
                    ui.post(() -> { if (sidebarContainer != null) fillSidebar(); });
                    return "delete_file " + path + ": " + (ok ? "OK" : "falhou");
                }
                case "compile_apk": {
                    if (stopped(gen)) {
                        return "compile_apk CANCELADO pelo usuário "
                                + "(Parar). Nada foi compilado.";
                    }
                    String projArg = a.optString("project",
                            a.optString("path"));
                    File projDir = projArg.isEmpty() ? null
                            : resolveProjectFuzzy(projArg);
                    String compileResult =
                            compileApkBlocking(projDir, gen);
                    if (!stopped(gen)
                            && compileResult.contains("BUILD OK")) {
                        advancePlanStage(true);
                    }
                    return "compile_apk: " + compileResult;
                }
                case "run_terminal": {
                    String cmd = a.optString("command");
                    String shellLock = ControlTools
                            .termuxShellBlockReason(cmd);
                    if (shellLock != null) {
                        pushChat("sistema", "Terminal bloqueou o "
                                + "comando: " + shellLock + ".");
                        return "run_terminal BLOQUEADO: "
                                + shellLock + ".";
                    }
                    boolean[] guardApproved = {false};
                    String guardStop = checkCommandGuard(
                            "run_terminal", cmd, guardApproved, gen);
                    if (guardStop != null) return guardStop;
                    if (!guardApproved[0]
                            && !approve("Rodar no terminal interno",
                                    "$ " + cmd, gen)) {
                        pushChat("sistema", "Você rejeitou o comando: " + cmd);
                        return "run_terminal: REJEITADO pelo usuário.";
                    }
                    if (stopped(gen)) {
                        return "run_terminal CANCELADO pelo "
                                + "usuário (Parar). Nada executou.";
                    }
                    pushChat("sistema", "Rodando no terminal: " + cmd);
                    appendTerm("$ " + cmd + "\n");
                    int tmo = a.optInt("timeout", 0);
                    String out = execCapture(cmd,
                            tmo > 0 ? Math.max(10, Math.min(900, tmo))
                                    : 120, gen);
                    appendTerm("$ ");
                    pushChat("sistema", "Comando executado: " + cmd);
                    return "run_terminal `$ " + cmd + "`:\n" + out;
                }
                case "cacar_termux": {
                    String query = a.optString("query").trim();
                    if (query.isEmpty()) {
                        return "cacar_termux: faltou o nome do arquivo. Pergunte ao usuário qual arquivo (nome ou parte dele) e pare; não crie arquivo de teste.";
                    }
                    if (!approve("Caçar arquivo no Termux",
                            "Busca somente leitura (find/grep) por: "
                                    + query + "\nPastas: Termux (~), "
                                    + "~/storage, Download, Documents "
                                    + "e workspace. Nada é apagado "
                                    + "nem movido.", gen)) {
                        pushChat("sistema", "Você rejeitou a caça "
                                + "no Termux.");
                        return "cacar_termux: REJEITADO pelo usuário.";
                    }
                    if (stopped(gen)) {
                        return "cacar_termux CANCELADO pelo "
                                + "usuário (Parar). Nada executou.";
                    }
                    String huntResult =
                            runTermuxHuntBlocking(query, gen);
                    return "cacar_termux \"" + query + "\": " + huntResult
                            + " Diga ao usuário para tocar num resultado "
                            + "do cartão para ver o arquivo no "
                            + "visualizador/editor.";
                }
                case "run_termux": {
                    String cmd = a.optString("command");
                    String shellLock = ControlTools
                            .termuxShellBlockReason(cmd);
                    if (shellLock != null) {
                        pushChat("sistema", "Termux bloqueou o "
                                + "comando: " + shellLock + ".");
                        return "run_termux BLOQUEADO: "
                                + shellLock + ".";
                    }
                    boolean[] guardApproved = {false};
                    String guardStop = checkCommandGuard(
                            "run_termux", cmd, guardApproved, gen);
                    if (guardStop != null) return guardStop;
                    if (!guardApproved[0]
                            && !approve("Rodar no Termux", "$ " + cmd,
                                    gen)) {
                        pushChat("sistema", "Você rejeitou o comando no Termux: " + cmd);
                        return "run_termux: REJEITADO pelo usuário.";
                    }
                    if (stopped(gen)) {
                        return "run_termux CANCELADO pelo usuário "
                                + "(Parar). Nada executou.";
                    }
                    appendTerm("$ " + cmd + "\n");
                    String out = runTermuxCaptureBlocking(cmd,
                            termuxTimeoutFor(cmd, a.optInt("timeout", 0)),
                            gen);
                    String firstLine = out.split("\n", 2)[0];
                    pushChat("sistema", "Termux terminou: " + firstLine);
                    return "run_termux `$ " + cmd + "`:\n" + out;
                }
                case "shizuku_shell":
                case "shizuku_install":
                case "shizuku_launch":
                case "shizuku_close":
                case "shizuku_screenshot":
                case "shizuku_tap":
                case "shizuku_swipe":
                case "shizuku_type":
                case "shizuku_back":
                case "shizuku_logcat":
                case "shizuku_grant":
                case "shizuku_clear":
                    return executeShizukuAction(action, a, gen);
                default:
                    return "Ação desconhecida: " + action;
            }
        } catch (Throwable e) {
            log("executeAction falhou: " + e);
            return "Erro ao executar ação: " + e.getMessage();
        }
    }

    /** Pacote pedido no argumento da acao (pode vir vazio). */
    private String shizukuArgPackage(JSONObject a) {
        return a.optString("package", a.optString("pkg")).trim();
    }

    /**
     * Alvo das acoes de frente (tap/type/swipe/back/print):
     * alvo registrado da sessao, senao pacote do projeto. O
     * pacote do argumento e IGNORADO (fechamento 1.4.8).
     */
    private String shizukuFrontTargetPackage() {
        return ControlTools.frontActionTarget(
                controlTargetPackage, targetPackage());
    }

    /**
     * Alvo de abrir app: argumento manda (e assim que um alvo
     * novo entra na sessao); sem argumento, sessao/projeto.
     * Proibido bloqueia no chamador.
     */
    private String shizukuLaunchPackage(JSONObject a) {
        return ControlTools.resolveSessionTarget(
                shizukuArgPackage(a),
                controlTargetPackage, targetPackage());
    }

    /**
     * Alvo de close/clear/grant/logcat: trava de alvo
     * (fechamento 1.4.8) — argumento so vale se for o alvo
     * registrado ou o pacote do projeto.
     */
    private String shizukuLockedPackage(JSONObject a) {
        return ControlTools.targetLockedPackage(
                shizukuArgPackage(a),
                controlTargetPackage, targetPackage());
    }

    /**
     * 1.4.6: registra o app aberto como alvo da sessao.
     * Fechamento 1.4.8: a janela de 60 s so (re)ancora em alvo
     * novo, com frente identificada do alvo, ou em abertura
     * nova apos fechar de verdade (closedBasis). Relancar o
     * mesmo alvo (sem argumento, monkey exit 0 repetido) com
     * frente null NAO renova a janela. Turno velho nao registra.
     */
    private void registerControlTarget(String pkg, int gen,
            boolean closedBasis) {
        if (pkg == null || ShizukuTools.forbiddenPackage(pkg)
                || stopped(gen)) {
            return;
        }
        // Memoria por pacote (rodada 2 D): ja visto nesta
        // sessao = ping-pong nao renova sem frente
        // identificada daquele pacote ou fechamento dele.
        boolean seenBefore = controlLaunchedAtByPkg
                .containsKey(pkg)
                || pkg.equals(controlTargetPackage);
        boolean closed = closedBasis
                || controlClosedPkgs.contains(pkg)
                || (pkg.equals(controlTargetPackage)
                    && controlTargetClosed);
        boolean renew = ControlTools
                .trustRenewalAllowedForSeen(seenBefore, closed,
                        null, null, pkg);
        if (seenBefore && !renew) {
            String[] comp = shizukuForegroundComponent(
                    () -> stopped(gen));
            renew = ControlTools.trustRenewalAllowedForSeen(
                    true, false, comp[0], comp[1], pkg);
        }
        controlTargetPackage = pkg;
        if (renew) {
            long now = System.currentTimeMillis();
            controlLaunchedAtByPkg.put(pkg, now);
            controlClosedPkgs.remove(pkg);
            controlTargetLaunchedAtMs = now;
            controlTargetClosed = false;
        } else {
            Long prev = controlLaunchedAtByPkg.get(pkg);
            controlTargetLaunchedAtMs =
                    prev == null ? 0 : prev;
            controlTargetClosed = closed;
            if (!seenBefore) {
                controlLaunchedAtByPkg.put(pkg, 0L);
            }
        }
        TestAccessibilityService.targetPackage = pkg;
        pushChat("sistema", "App-alvo da sessão registrado: " + pkg
                + ". Toque/digitar valem dentro dele enquanto ele "
                + "estiver na frente."
                + (renew ? "" : " Janela de frente desconhecida "
                        + "não renovada (relançamento sem frente "
                        + "identificada nem fechamento anterior "
                        + "deste pacote)."));
    }

    /** Marca pacote fechado de verdade (base de renovacao). */
    private void markControlClosed(String pkg) {
        if (pkg == null) return;
        controlClosedPkgs.add(pkg);
        controlLaunchedAtByPkg.put(pkg, 0L);
        if (pkg.equals(controlTargetPackage)) {
            controlTargetLaunchedAtMs = 0;
            controlTargetClosed = true;
        }
    }

    /** Mata a janela do pacote citado em fechar (sem base). */
    private void killControlWindow(String pkg) {
        if (pkg == null) return;
        controlLaunchedAtByPkg.put(pkg, 0L);
        if (pkg.equals(controlTargetPackage)) {
            controlTargetLaunchedAtMs = 0;
        }
    }

    /** {pacote, activity} em primeiro plano via Shizuku. */
    private String[] shizukuForegroundComponent(
            java.util.function.BooleanSupplier stopped) {
        ShizukuBridge.Result r = ShizukuBridge.exec(
                ShizukuTools.foregroundCmd(), 10, stopped);
        return new String[]{
                ShizukuTools.parseForeground(r.output),
                ShizukuTools.parseForegroundActivity(r.output)};
    }

    /** Dorme em fatias, acordando na hora se parar. */
    private void sleepUnlessStopped(long ms,
            java.util.function.BooleanSupplier stopped) {
        long end = System.currentTimeMillis() + ms;
        while (!stopped.getAsBoolean()) {
            long left = end - System.currentTimeMillis();
            if (left <= 0) return;
            try { Thread.sleep(Math.min(left, 100)); }
            catch (InterruptedException e) { return; }
        }
    }

    /**
     * 1.4.8: frente com a tela assentada. Foco null pode ser
     * transicao de abertura (mCurrentFocus=null no dumpsys,
     * bug provado no POCO): reconfere algumas vezes antes de
     * concluir desconhecido. App identificado na frente nao
     * ganha reconferencia — bloqueia como sempre. Sem janela
     * de confianca valida, nao reconfere (latencia a toa:
     * frente null ja bloqueia de qualquer jeito).
     */
    private String[] shizukuForegroundSettled(boolean retryOnNull,
            java.util.function.BooleanSupplier stopped) {
        String[] comp = shizukuForegroundComponent(stopped);
        if (!retryOnNull) return comp;
        for (long delay : ShizukuTools.FOREGROUND_RETRY_DELAYS_MS) {
            if (comp[0] != null || stopped.getAsBoolean()) break;
            sleepUnlessStopped(delay, stopped);
            if (stopped.getAsBoolean()) break;
            comp = shizukuForegroundComponent(stopped);
        }
        return comp;
    }

    /** A janela de 60 s pode autorizar frente null pra esse alvo? */
    private boolean trustWindowPossible(String pkg) {
        long now = System.currentTimeMillis();
        Long launchedAt = pkg == null ? null
                : controlLaunchedAtByPkg.get(pkg);
        long at = launchedAt == null ? 0 : launchedAt;
        return pkg != null && pkg.equals(controlTargetPackage)
                && !ShizukuTools.forbiddenPackage(pkg)
                && at > 0 && now >= at
                && now - at
                        <= ShizukuTools.RECENT_TARGET_TRUST_MS;
    }

    private long controlLaunchedAtFor(String pkg) {
        Long at = pkg == null ? null
                : controlLaunchedAtByPkg.get(pkg);
        return at == null ? 0 : at;
    }

    /**
     * Trava de frente completa: reconfere (com retries se a
     * janela vale), respeita o Parar e so autoriza alvo na
     * frente/apelido Gemini/janela de 60 s. Retorna null se
     * pode agir, ou o texto de bloqueio/cancelamento. Usada
     * antes da aprovacao E de novo imediatamente antes do
     * exec (aprovacao manual pode demorar minutos e a janela
     * tem que valer no momento de executar).
     */
    private String foregroundBlock(String action, String pkg,
            boolean announceTrust, int gen) {
        if (stopped(gen)) {
            pushChat("sistema", "Parado por você: " + action
                    + " não executou. Nada foi tocado.");
            return action + " CANCELADO pelo usuário (Parar). "
                    + "Nada foi tocado.";
        }
        String[] comp = shizukuForegroundSettled(
                trustWindowPossible(pkg), () -> stopped(gen));
        if (stopped(gen)) {
            pushChat("sistema", "Parado por você: " + action
                    + " não executou. Nada foi tocado.");
            return action + " CANCELADO pelo usuário (Parar). "
                    + "Nada foi tocado.";
        }
        String fg = comp[0];
        if (!ShizukuTools.canActWithRecentLaunch(fg, comp[1],
                pkg, controlTargetPackage,
                controlLaunchedAtFor(pkg),
                System.currentTimeMillis())) {
            pushChat("sistema", "Shizuku parou: app-alvo fora da "
                    + "frente (" + (fg == null ? "desconhecido" : fg)
                    + "). Nada foi tocado.");
            return action + " BLOQUEADO: app-alvo " + pkg
                    + " não está na frente (frente: " + fg
                    + "). Só ajo dentro do app testado.";
        }
        if (fg == null && announceTrust) {
            pushChat("sistema", "Frente desconhecida na "
                    + "detecção; agindo no app-alvo recém-aberto "
                    + pkg + " (janela de segurança de "
                    + (ShizukuTools.RECENT_TARGET_TRUST_MS / 1000)
                    + " s após abrir).");
        }
        return null;
    }

    private String shizukuNotReady(String action) {
        ShizukuTools.State st = ShizukuBridge.state(this);
        return action + ": Shizuku " + ShizukuTools.stateLabel(st)
                + ". " + ShizukuTools.stateHint(st)
                + " Avise o usuário e siga sem o Shizuku.";
    }

    /** Executa ferramenta shizuku_* com aprovacao e trava. Fora da UI. */
    private String executeShizukuAction(String action, JSONObject a,
            int gen) {
        if (stopped(gen)) {
            return action + " CANCELADO pelo usuário (Parar). "
                    + "Nada foi executado.";
        }
        if (!ShizukuBridge.connected(this)) {
            pushChat("sistema", "Shizuku não conectado: " + action
                    + " não executou.");
            return shizukuNotReady(action);
        }
        // Pacote resolvido por tipo de acao (fechamento 1.4.8):
        // frente ignora argumento; close/clear/grant/logcat
        // travam no alvo/projeto; launch aceita argumento novo.
        String pkg = null;
        String cmd;
        String title;
        boolean alwaysConfirm = false;
        boolean needsForeground = false;
        File screenshotFile = null;
        switch (action) {
            case "shizuku_shell": {
                cmd = a.optString("command");
                if (cmd.trim().isEmpty()) {
                    return action + ": faltou o comando.";
                }
                // Citar o alvo em fechar/limpar/desabilitar mata
                // a janela na hora, independente de bloqueio,
                // aprovacao ou exit code. Mas so fechamento que
                // executou com sucesso (exit 0) vira base pra
                // renovar a janela na reabertura (fechamento
                // 1.4.8): citacao bloqueada nao renova nada.
                java.util.Set<String> shellClosed =
                        ControlTools.shellClosedPackages(cmd);
                boolean shellClosesTarget =
                        controlTargetPackage != null
                                && shellClosed.contains(
                                        controlTargetPackage);
                for (String closedPkg : shellClosed) {
                    killControlWindow(closedPkg);
                }
                boolean[] guardApproved = {false};
                String guardStop = checkCommandGuard(action, cmd,
                        guardApproved, gen);
                if (guardStop != null) return guardStop;
                // 1.4.8 correcao: varredura completa ANTES da
                // aprovacao — todos os pacotes citados (composto,
                // aspas, opcoes, cmd activity), intent sensivel,
                // destino nao provavel (variavel/wrapper) e
                // input direto bloqueiam o comando inteiro.
                String shellBlock = ControlTools.shellBlockReason(
                        cmd, controlTargetPackage,
                        targetPackage());
                if (shellBlock != null) {
                    pushChat("sistema", "Shizuku bloqueou o "
                            + "comando: " + shellBlock + ".");
                    return action + " BLOQUEADO: " + shellBlock + ".";
                }
                String shellLaunch = ControlTools.launchedPackage(
                        action, cmd, null);
                if (!guardApproved[0]
                        && !approve("Rodar via Shizuku", "$ " + cmd,
                                gen)) {
                    pushChat("sistema", "Você rejeitou o comando "
                            + "Shizuku: " + cmd);
                    return action + ": REJEITADO pelo usuário.";
                }
                if (stopped(gen)) {
                    pushChat("sistema", "Parado por você: comando "
                            + "Shizuku não executou.");
                    return action + " CANCELADO pelo usuário "
                            + "(Parar). Nada foi executado.";
                }
                int tmo = a.optInt("timeout", 0);
                ShizukuBridge.Result r = ShizukuBridge.exec(cmd,
                        tmo > 0 ? Math.max(10, Math.min(900, tmo)) : 120,
                        () -> stopped(gen));
                pushChat("sistema", "Shizuku terminou (código "
                        + r.exitCode + "): " + cmd);
                if (r.exitCode == 0 && !stopped(gen)) {
                    if (shellLaunch != null) {
                        // Espera a tela assentar ANTES de
                        // registrar: frente identificada do alvo
                        // e uma das bases de renovacao da janela.
                        sleepUnlessStopped(
                                ShizukuTools.LAUNCH_SETTLE_MS,
                                () -> stopped(gen));
                        registerControlTarget(shellLaunch, gen,
                                shellClosed.contains(shellLaunch));
                    } else {
                        for (String closedPkg : shellClosed) {
                            markControlClosed(closedPkg);
                        }
                    }
                }
                return action + " " + r.describe(cmd);
            }
            case "shizuku_install": {
                String apkPath = a.optString("path");
                File apk = apkPath.isEmpty()
                        ? lastBuiltApk : safeWorkspaceFile(apkPath);
                if (apk == null || !apk.exists()) {
                    return action + ": APK não encontrado ("
                            + apkPath + "). Compile antes.";
                }
                // Pacote do APK conferido antes (fechamento
                // 1.4.8): proibido nao instala pelo controle,
                // manifesto ilegivel nao instala no escuro.
                try {
                    android.content.pm.PackageInfo pi =
                            getPackageManager()
                                    .getPackageArchiveInfo(
                                            apk.getAbsolutePath(), 0);
                    pkg = pi == null ? null : pi.packageName;
                } catch (Throwable ignored) {
                    pkg = null;
                }
                if (pkg == null
                        || !ShizukuTools.validPackage(pkg)) {
                    return action + " BLOQUEADO: não consegui "
                            + "ler o pacote do APK; nada instalado.";
                }
                if (ShizukuTools.forbiddenPackage(pkg)) {
                    return action + " BLOQUEADO: nunca instalar "
                            + pkg + " pelo controle (app proibido).";
                }
                cmd = ShizukuTools.installCmd(apk.getAbsolutePath());
                title = "Instalar " + pkg + " via Shizuku";
                break;
            }
            case "shizuku_launch":
                pkg = shizukuLaunchPackage(a);
                if (pkg == null) return action + ": pacote inválido.";
                if (ShizukuTools.forbiddenPackage(pkg)) {
                    return action + " BLOQUEADO: nunca abrir " + pkg
                            + " pelo testador.";
                }
                cmd = ShizukuTools.launchCmd(pkg);
                title = "Abrir " + pkg + " via Shizuku";
                break;
            case "shizuku_close":
            case "shizuku_clear":
            case "shizuku_grant":
            case "shizuku_logcat": {
                // Trava de proibido+alvo (fechamento 1.4.8):
                // so alvo registrado da sessao ou pacote do
                // projeto; pacote arbitrario bloqueia.
                pkg = shizukuLockedPackage(a);
                if (pkg == null) {
                    return action + " BLOQUEADO: pacote "
                            + shizukuArgPackage(a) + " não é o "
                            + "app-alvo da sessão nem o pacote do "
                            + "projeto. Abra o app pelo controle "
                            + "antes, ou use o pacote do projeto.";
                }
                if (ShizukuTools.forbiddenPackage(pkg)) {
                    return action + " BLOQUEADO: nunca mexer em "
                            + pkg + " pelo controle.";
                }
                if ("shizuku_close".equals(action)) {
                    cmd = ShizukuTools.forceStopCmd(pkg);
                    title = "Fechar " + pkg + " via Shizuku";
                } else if ("shizuku_clear".equals(action)) {
                    cmd = ShizukuTools.clearCmd(pkg);
                    title = "Limpar dados de " + pkg;
                    alwaysConfirm = true;
                } else if ("shizuku_grant".equals(action)) {
                    String perm = a.optString("permission").trim();
                    if (!perm.matches("[A-Za-z][\\w.]*")) {
                        return action + ": permissão inválida.";
                    }
                    cmd = ShizukuTools.grantCmd(pkg, perm);
                    title = "Conceder " + perm + " a " + pkg;
                    // Conceder permissao confirma sempre, mesmo
                    // no Autonomo (fechamento 1.4.8).
                    alwaysConfirm = true;
                } else {
                    cmd = ShizukuTools.logcatCmd(pkg,
                            a.optInt("lines", 200));
                    title = "Ler log de " + pkg + " via Shizuku";
                }
                break;
            }
            case "shizuku_screenshot":
                // Print tambem tem trava de frente: nao printa
                // app proibido/outro na frente; frente null so
                // dentro da janela do alvo recem-aberto.
                screenshotFile = shotFile("print-shizuku-"
                        + System.currentTimeMillis() + ".png");
                cmd = ShizukuTools.screenshotCmd(
                        screenshotFile.getAbsolutePath());
                title = "Print da tela via Shizuku";
                needsForeground = true;
                break;
            case "shizuku_tap":
                cmd = ShizukuTools.tapCmd(argInt(a, "x"), argInt(a, "y"));
                title = "Tocar na tela via Shizuku";
                needsForeground = true;
                break;
            case "shizuku_swipe":
                cmd = ShizukuTools.swipeCmd(argInt(a, "x1"),
                        argInt(a, "y1"), argInt(a, "x2"),
                        argInt(a, "y2"), a.optInt("ms", 300));
                title = "Deslizar na tela via Shizuku";
                needsForeground = true;
                break;
            case "shizuku_type": {
                String text = a.optString("text");
                String low = text.toLowerCase(java.util.Locale.US);
                if (low.contains("senha") || low.contains("password")) {
                    return action + " BLOQUEADO: nunca digitar senha.";
                }
                cmd = ShizukuTools.typeCmd(text);
                title = "Digitar via Shizuku";
                needsForeground = true;
                break;
            }
            case "shizuku_back":
                cmd = ShizukuTools.keyCmd("back");
                title = "Voltar via Shizuku";
                needsForeground = true;
                break;
            default:
                return "Ação desconhecida: " + action;
        }
        if (needsForeground) {
            // Pacote do argumento ignorado: alvo da sessao ou
            // projeto, e so ele (fechamento 1.4.8).
            pkg = shizukuFrontTargetPackage();
            if (pkg == null) {
                return action + " BLOQUEADO: nenhum app-alvo "
                        + "registrado nem pacote do projeto. Abra "
                        + "o app pelo controle antes de agir na "
                        + "tela.";
            }
            String block = foregroundBlock(action, pkg, false, gen);
            if (block != null) return block;
        }
        boolean ok = alwaysConfirm
                ? approveForced(title + " — confirma?",
                        "A IA quer: " + title + ".\n\n$ " + cmd
                                + ("shizuku_clear".equals(action)
                                        ? "\n\nIsso apaga os dados do "
                                                + "app testado e não "
                                                + "tem desfazer."
                                        : "\n\nIsso concede a "
                                                + "permissão sem passar "
                                                + "pela tela do Android."),
                        gen)
                : approve(title, "$ " + cmd, gen);
        if (!ok) {
            pushChat("sistema", "Você rejeitou: " + title);
            return action + ": REJEITADO pelo usuário.";
        }
        // Parar durante reconferencias/aprovacao impede o toque.
        if (stopped(gen)) {
            pushChat("sistema", "Parado por você: " + title
                    + " não executou. Nada foi tocado.");
            return action + " CANCELADO pelo usuário (Parar). "
                    + "Nada foi tocado.";
        }
        if ("shizuku_type".equals(action)) {
            // Frente ANTES do dump de senha (rodada 2 F): dump
            // le a tela de quem esta na frente — aprovacao pode
            // ter demorado e outro app pode ter vindo. Depois
            // do dump, frente+janela+Parar reconferidos abaixo.
            String preDumpBlock = foregroundBlock(action, pkg,
                    false, gen);
            if (preDumpBlock != null) return preDumpBlock;
            // Campo de senha ANTES da conferencia final: dump
            // fresco (refaz se envelhecer), depois
            // frente+janela+Parar por ultimo, exec em seguida.
            for (int attempt = 0; attempt < 2; attempt++) {
                long dumpStart = System.currentTimeMillis();
                ShizukuBridge.Result dump = ShizukuBridge.exec(
                        ShizukuTools.uiDumpCmd(
                                "/sdcard/codemobile-ui.xml"),
                        30, () -> stopped(gen));
                if (stopped(gen)) {
                    return action + " CANCELADO pelo usuário "
                            + "(Parar). Nada foi digitado.";
                }
                if (ShizukuTools.focusedPasswordField(
                        dump.output)) {
                    pushChat("sistema", "Shizuku parou: campo "
                            + "de senha focado. Nada foi digitado.");
                    return action + " BLOQUEADO: nunca digitar "
                            + "em campo de senha/PIN.";
                }
                if (System.currentTimeMillis() - dumpStart
                        <= 15_000) {
                    break;
                }
                if (attempt == 1) {
                    return action + " BLOQUEADO: leitura da "
                            + "tela demorou demais pra provar "
                            + "que nao e campo de senha.";
                }
            }
        }
        if (needsForeground) {
            // Reconferir frente + janela + Parar imediatamente
            // antes do exec: a aprovacao pode ter demorado e a
            // janela de 60 s vale no momento de executar.
            String block = foregroundBlock(action, pkg, true, gen);
            if (block != null) return block;
        }
        if (stopped(gen)) {
            return action + " CANCELADO pelo usuário (Parar). "
                    + "Nada foi executado.";
        }
        boolean closesTarget = ("shizuku_close".equals(action)
                || "shizuku_clear".equals(action))
                && pkg != null
                && pkg.equals(controlTargetPackage);
        if (closesTarget) {
            // Fechar/limpar o alvo mata a janela, independente
            // do exit code.
            killControlWindow(pkg);
        }
        ShizukuBridge.Result r = ShizukuBridge.exec(cmd, 120,
                () -> stopped(gen));
        pushChat("sistema", title + " (código " + r.exitCode + ")");
        if (closesTarget && r.exitCode == 0) {
            // Fechou de verdade: reabertura pode renovar.
            markControlClosed(pkg);
        }
        if (r.exitCode == 0 && "shizuku_launch".equals(action)
                && !stopped(gen)) {
            // Espera a tela assentar antes de registrar (frente
            // identificada renova; relancamento sem frente nao).
            sleepUnlessStopped(ShizukuTools.LAUNCH_SETTLE_MS,
                    () -> stopped(gen));
            registerControlTarget(ControlTools.launchedPackage(
                    action, cmd, pkg), gen, false);
        }
        if (screenshotFile != null) {
            boolean shotOk = r.exitCode == 0
                    && screenshotFile.exists()
                    && screenshotFile.length() > 0;
            return action + ": " + (shotOk
                    ? "print salvo em " + relPath(screenshotFile)
                    : "falhou. " + r.describe(cmd));
        }
        return action + " " + r.describe(cmd);
    }

    /** Resolve caminho de ferramenta fora do workspace (absoluto,
     *  ~/ = home do Termux, ou relativo escapando com ..). */
    private File resolveToolFile(String path) {
        try {
            String t = path == null ? "" : path.trim();
            if (t.equals("~") || t.startsWith("~/")) {
                return new File("/data/data/com.termux/files/home",
                        t.length() > 2 ? t.substring(2) : "");
            }
            if (t.startsWith("$HOME/") || t.startsWith("${HOME}/")) {
                return new File("/data/data/com.termux/files/home",
                        t.substring(t.indexOf('/') + 1));
            }
            File f = t.startsWith("/") ? new File(t)
                    : new File(workspace, t);
            return new File(f.getCanonicalPath());
        } catch (Exception e) {
            return null;
        }
    }

    private File safeWorkspaceFile(String path) {
        try {
            File f = new File(workspace, path);
            String canon = f.getCanonicalPath();
            if (!canon.startsWith(workspace.getCanonicalPath() + File.separator)
                    && !canon.equals(workspace.getCanonicalPath())) {
                return null;
            }
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    private String diffSummary(String oldText, String newText) {
        String[] oldLines = oldText.split("\n", -1);
        String[] newLines = newText.split("\n", -1);
        Set<String> oldSet = new HashSet<>(Arrays.asList(oldLines));
        Set<String> newSet = new HashSet<>(Arrays.asList(newLines));
        StringBuilder sb = new StringBuilder();
        sb.append("Linhas: ").append(oldLines.length).append(" -> ")
                .append(newLines.length).append("\n\n");
        int shown = 0;
        for (String l : oldLines) {
            if (!newSet.contains(l) && shown < 20) { sb.append("- ").append(l).append('\n'); shown++; }
        }
        shown = 0;
        for (String l : newLines) {
            if (!oldSet.contains(l) && shown < 20) { sb.append("+ ").append(l).append('\n'); shown++; }
        }
        if (sb.length() < 40) sb.append("(sem mudanças de conteúdo)");
        String preview = newText.length() > 1500
                ? newText.substring(0, 1500) + "\n... (truncado)" : newText;
        sb.append("\n--- conteúdo novo ---\n").append(preview);
        return sb.toString();
    }

    /** Cartao de aprovacao. Bloqueia a thread da IA ate o usuário decidir. */
    private boolean approve(String title, String body) {
        return approve(title, body, -1);
    }

    /**
     * Com geracao do turno (fechamento 1.4.8): turno velho nao
     * aprova nem no Autonomo/autoApprove — Parar vale mesmo se
     * turno novo limpou a flag. gen < 0 fora de turno.
     */
    private boolean approve(String title, String body, int gen) {
        if (gen > 0 && stopped(gen)) return false;
        if ("autonomo".equals(autonomy())) return true;
        if (prefs.getBoolean("autoApprove", false)) return true;
        return approveDialog(title, body, gen);
    }

    /**
     * Confirmacao da trava de comandos (1.3.0): sempre mostra o
     * dialogo, mesmo no Autonomo 100% e com autoApprove ligado.
     */
    private boolean approveForced(String title, String body) {
        return approveDialog(title, body, -1);
    }

    private boolean approveForced(String title, String body,
            int gen) {
        if (gen > 0 && stopped(gen)) return false;
        return approveDialog(title, body, gen);
    }

    private boolean approveDialog(String title, String body,
            int gen) {
        if (gen > 0 && stopped(gen)) return false;
        CountDownLatch latch = new CountDownLatch(1);
        boolean[] result = {false};
        AlertDialog[] dialogRef = {null};
        ui.post(() -> {
            ScrollView sv = new ScrollView(this);
            TextView t = tv(body, 13, TEXT, false);
            t.setTypeface(Typeface.MONOSPACE);
            t.setPadding(dp(16), dp(8), dp(16), dp(8));
            t.setTextIsSelectable(true);
            sv.addView(t);
            dialogRef[0] = new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setView(sv)
                    .setCancelable(false)
                    .setPositiveButton("Aprovar", (d, w) -> {
                        result[0] = true;
                        latch.countDown();
                    })
                    .setNegativeButton("Rejeitar", (d, w) -> latch.countDown())
                    .show();
        });
        long deadline = System.currentTimeMillis() + 10 * 60_000L;
        try {
            while (System.currentTimeMillis() < deadline) {
                if (latch.await(300, TimeUnit.MILLISECONDS)) break;
                if (gen > 0 ? stopped(gen) : aiStopRequested) {
                    ui.post(() -> {
                        if (dialogRef[0] != null) dialogRef[0].dismiss();
                    });
                    return false;
                }
            }
        } catch (InterruptedException e) {
            return false;
        }
        // Aprovou ao mesmo tempo do Parar/turno novo: nao vale.
        if (gen > 0 && stopped(gen)) return false;
        return result[0];
    }

    private void notifyAiDone() {
        try {
            NotificationManager nm = (NotificationManager)
                    getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel("ia",
                        "Copiloto MK", NotificationManager.IMPORTANCE_DEFAULT));
            }
            Notification n = new Notification.Builder(this, "ia")
                    .setSmallIcon(R.drawable.ic_ai)
                    .setContentTitle("Copiloto MK")
                    .setContentText("Terminei a tarefa.")
                    .setAutoCancel(true)
                    .build();
            nm.notify(7, n);
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------ completação inline
    private void scheduleCompletion() {
        if (!prefs.getBoolean("completionOn", true) || apiKey() == null) return;
        if (completionTask != null) ui.removeCallbacks(completionTask);
        completionTask = () -> requestCompletion(false);
        ui.postDelayed(completionTask, 900);
    }

    private void requestCompletion(boolean manual) {
        if (editor == null || activeDoc == null) return;
        if (apiKey() == null) {
            if (manual) {
                toast("Configure a chave de IA em Configurações para completar.");
            }
            return;
        }
        long now = System.currentTimeMillis();
        if (!manual && (completionRunning || now - lastCompletionAt < 5000)) return;
        syncDocFromEditor();
        int cursor = Math.max(0, editor.getSelectionStart());
        String text = activeDoc.text;
        String prefix = text.substring(Math.max(0, cursor - 2000), cursor);
        String suffix = text.substring(cursor, Math.min(text.length(), cursor + 500));
        if (!manual) {
            // So sugere depois de pausa com algo digitado na linha.
            int lineStart = prefix.lastIndexOf('\n') + 1;
            if (prefix.substring(lineStart).trim().length() < 3) return;
        }
        final int gen = ++completionGen;
        final Doc doc = activeDoc;
        completionRunning = true;
        lastCompletionAt = now;
        if (manual) toast("Copiloto completando...");
        new Thread(() -> {
            try {
                String system = "Você e um motor de completação de código estilo "
                        + "Copilot. Responda SOMENTE com o trecho de código que "
                        + "continua o cursor, sem explicações, sem cercas de código, "
                        + "no máximo 6 linhas. Se não houver completação útil, "
                        + "responda vazio.";
                String user = "Arquivo: " + doc.name + " ("
                        + Syntax.langLabel(doc.lang()) + ")\n"
                        + "Código antes do cursor:\n" + prefix
                        + "\n<CURSOR>\nCodigo depois do cursor:\n" + suffix;
                AiEngine.resetUsage();
                String reply = AiEngine.chat(
                        currentProvider(),
                        currentBaseUrl(),
                        currentModel(),
                        apiKey(), system,
                        Collections.singletonList(new String[]{"user", user}), 160);
                recordUsage(system.length() + user.length() + reply.length());
                String suggestion = reply.replaceAll("^```[a-zA-Z]*\\n?", "")
                        .replaceAll("```\\s*$", "");
                if (!suggestion.startsWith("\n")) suggestion = suggestion.stripTrailing();
                final String finalSuggestion = suggestion;
                ui.post(() -> {
                    completionRunning = false;
                    if (gen != completionGen || activeDoc != doc) return; // obsoleta
                    if (finalSuggestion.trim().isEmpty()) {
                        if (manual) toast("Sem sugestao agora.");
                        return;
                    }
                    pendingSuggestion = finalSuggestion;
                    if (suggestionText != null) {
                        suggestionText.setText(finalSuggestion);
                        suggestionStrip.setVisibility(View.VISIBLE);
                    }
                });
            } catch (Exception e) {
                ui.post(() -> {
                    completionRunning = false;
                    if (manual) toast("Completação falhou: " + e.getMessage());
                });
            }
        }).start();
    }

    private void hideSuggestion() {
        pendingSuggestion = null;
        if (suggestionStrip != null) suggestionStrip.setVisibility(View.GONE);
    }

    private void acceptSuggestion() {
        if (pendingSuggestion == null || editor == null) return;
        String suggestion = pendingSuggestion;
        hideSuggestion();
        guard = true;
        int pos = Math.max(0, editor.getSelectionStart());
        editor.getText().insert(pos, suggestion);
        editor.setSelection(pos + suggestion.length());
        android.text.style.BackgroundColorSpan flash =
                new android.text.style.BackgroundColorSpan(SEL_BG);
        editor.getText().setSpan(flash, pos, pos + suggestion.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ui.postDelayed(() -> {
            if (editor != null) editor.getText().removeSpan(flash);
        }, 900);
        guard = false;
        if (activeDoc != null) {
            activeDoc.dirty = true;
            activeDoc.text = editor.getText().toString();
        }
        refreshTabs();
        updateLineNumbers();
        scheduleHighlight(0);
        refreshStatus();
        if (prefs.getBoolean("autosave", true)) scheduleAutosave();
    }

    // ------------------------------------------------------- instrução inline
    private void inlineInstruction() {
        if (activeDoc == null) return;
        if (apiKey() == null) {
            toast("Configure a chave de IA em Configurações primeiro.");
            sidebarVisible = true;
            sidebarMode = "settings";
            buildUi();
            return;
        }
        String sel = selectedText();
        EditText input = dialogInput(sel.isEmpty()
                ? "Instrução para o arquivo inteiro..."
                : "Instrução para o trecho selecionado...", "");
        new AlertDialog.Builder(this)
                .setTitle("Instrução inline da IA")
                .setView(input)
                .setPositiveButton("Enviar", (d, w) -> {
                    String instruction = input.getText().toString().trim();
                    if (!instruction.isEmpty()) runInline(instruction, sel);
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void runInline(String instruction, String sel) {
        syncDocFromEditor();
        final Doc doc = activeDoc;
        final String original = sel.isEmpty() ? doc.text : sel;
        toast("Copiloto trabalhando...");
        new Thread(() -> {
            try {
                String system = "Você edita código. Responda SOMENTE com o código "
                        + "resultante completo do trecho/arquivo, sem explicações e "
                        + "sem cercas de código." + skillsPromptBlock(instruction);
                String user = "Arquivo: " + doc.name + " ("
                        + Syntax.langLabel(doc.lang()) + ")\nInstrucao: "
                        + instruction + "\n\nCodigo:\n" + original;
                AiEngine.resetUsage();
                String reply = AiEngine.chat(
                        currentProvider(),
                        currentBaseUrl(),
                        currentModel(),
                        apiKey(), system,
                        Collections.singletonList(new String[]{"user", user}));
                recordUsage(system.length() + user.length() + reply.length());
                String result = reply.replaceAll("^```[a-zA-Z]*\\n?", "")
                        .replaceAll("```\\s*$", "").stripTrailing() + "\n";
                if (!approve("Aplicar edição da IA em " + doc.name,
                        diffSummary(original, result))) {
                    ui.post(() -> toast("Edição rejeitada."));
                    return;
                }
                ui.post(() -> {
                    if (activeDoc != doc || editor == null) return;
                    if (sel.isEmpty()) {
                        setEditorText(result);
                    } else {
                        int s = editor.getSelectionStart();
                        int e = editor.getSelectionEnd();
                        guard = true;
                        editor.getText().replace(Math.min(s, e), Math.max(s, e),
                                result.stripTrailing());
                        guard = false;
                        doc.dirty = true;
                        doc.text = editor.getText().toString();
                        refreshTabs();
                        updateLineNumbers();
                        scheduleHighlight(0);
                    }
                    toast("Edição aplicada.");
                });
            } catch (Exception e) {
                ui.post(() -> toast("IA falhou: " + e.getMessage()));
            }
        }).start();
    }

    // ------------------------------------------------------------- autonomia
    private String autonomy() {
        if (runAutonomous) return "autonomo";
        return prefs.getString("autonomy", "copiloto");
    }

    private String autonomyDescription() {
        switch (autonomy()) {
            case "manual":
                return "Manual: você faz tudo (editor, terminal, Compilar APK). "
                        + "A IA não age.";
            case "autonomo":
                return "Autônomo 100%: você pede no chat e ele faz tudo sozinho - "
                        + "escreve o código na sua tela, compila o APK, corrige "
                        + "erros e entrega o APK aqui no chat. Sem pedir aprovação. "
                        + "Limites: só mexe no workspace, não apaga nada fora dele, "
                        + "não envia seus arquivos para lugar nenhum e não instala "
                        + "nada sozinho. Botão Parar funciona a qualquer momento.";
            default:
                return "Copiloto: a IA propõe e você aprova cada escrita de "
                        + "arquivo e comando antes de acontecer.";
        }
    }

    /**
     * Trava de comandos perigosos (1.3.0), vale em qualquer
     * autonomia. Retorna null para executar (guardApproved[0]=true
     * quando a trava ja confirmou/liberou e nao precisa do approve
     * comum) ou o texto de resultado pra IA quando bloqueia/recusa.
     */
    private String checkCommandGuard(String action, String cmd,
                                     boolean[] guardApproved, int gen) {
        if (stopped(gen)) {
            return action + " CANCELADO pelo usuário (Parar). "
                    + "Nada foi executado.";
        }
        CommandGuard.Result g = CommandGuard.classify(cmd, workspace);
        switch (g.level) {
            case BLOCKED:
                pushChat("sistema", "Comando bloqueado por segurança ("
                        + g.reason + "): " + cmd);
                return action + " BLOQUEADO por segurança: " + g.reason
                        + ". Esse comando nunca executa aqui. Mude de "
                        + "estratégia sem apagar nada fora do projeto.";
            case DESTRUCTIVE:
                if (!approveForced("Comando destrutivo — confirma?",
                        "A IA quer rodar um comando que " + g.reason
                                + ".\n\n$ " + cmd
                                + "\n\nIsso pode não ter desfazer.",
                        gen)) {
                    pushChat("sistema", "Você recusou o comando "
                            + "destrutivo: " + cmd);
                    return action + ": REJEITADO pelo usuário (comando "
                            + "destrutivo: " + g.reason + "). Não tente "
                            + "o mesmo de outro jeito; mude de plano ou "
                            + "pergunte ao usuário.";
                }
                guardApproved[0] = true;
                pushChat("sistema", "Você confirmou o comando "
                        + "destrutivo: " + cmd);
                return null;
            case NORMAL:
                if (stopped(gen)) {
                    return action + " CANCELADO pelo usuário "
                            + "(Parar). Nada foi executado.";
                }
                if (prefs.getBoolean("permitAll", false)) {
                    guardApproved[0] = true;
                    pushChat("sistema", "Executado (Permitir tudo "
                            + "ativo): " + cmd);
                    return null;
                }
                if (!approveForced("Confirmar comando?",
                        "A IA quer rodar um comando que " + g.reason
                                + ".\n\n$ " + cmd
                                + "\n\nDica: ligando \"Permitir tudo "
                                + "(menos perigosos)\" nas Configurações, "
                                + "esse tipo de comando roda sem "
                                + "perguntar.", gen)) {
                    pushChat("sistema", "Você recusou o comando: " + cmd);
                    return action + ": REJEITADO pelo usuário ("
                            + g.reason + "). Mude de plano ou pergunte "
                            + "ao usuário.";
                }
                guardApproved[0] = true;
                return null;
            default:
                return null;
        }
    }

    // ------------------------------------------------------------ compilar APK
    private View buildBuildView() {
        LinearLayout root = col();
        LinearLayout header = row();
        header.setPadding(dp(12), dp(8), dp(12), dp(4));
        File project = findProjectRoot();
        header.addView(tv("Projeto: " + (project == null ? "nenhum detectado"
                        : relPath(project).isEmpty() ? workspace.getName()
                        : relPath(project)),
                13, Color.WHITE, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        buildCancelBtn = btn("Cancelar", v -> cancelRunning("botao-build"));
        buildCancelBtn.setTextColor(Color.WHITE);
        buildCancelBtn.setBackgroundColor(Color.parseColor("#C42B1C"));
        buildCancelBtn.setVisibility(cancelableRunning()
                ? View.VISIBLE : View.GONE);
        header.addView(buildCancelBtn);
        header.addView(accentBtn(buildRunning ? "Compilando..." : "Compilar APK",
                v -> compileApk(false)));
        root.addView(header);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = row();
        actions.setPadding(dp(12), dp(4), dp(12), dp(4));
        String[][] btns = {
                {"Configurar Termux p/ compilar", "setup"},
                {"Novo projeto Android", "template"},
                {"Workflow GitHub (nuvem)", "workflow"},
                {"Instalar APK", "install"},
                {"Pedir pra IA corrigir", "fix"}};
        for (String[] b : btns) {
            Button btn = btn(b[0], v -> {
                switch (b[1]) {
                    case "setup": termuxBuildSetup(); break;
                    case "template": newAndroidProjectDialog(); break;
                    case "workflow": generateWorkflow(); break;
                    case "install":
                        if (lastBuiltApk != null && lastBuiltApk.exists()) {
                            installApk(lastBuiltApk);
                        } else toast("Nenhum APK compilado ainda.");
                        break;
                    case "fix": aiFixBuild(); break;
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
            lp.rightMargin = dp(8);
            actions.addView(btn, lp);
        }
        hs.addView(actions);
        root.addView(hs);

        ScrollView sv = new ScrollView(this);
        buildView = tv(buildBuffer.length() == 0
                ? "Log do build aparece aqui, ao vivo.\n\n"
                        + "Como funciona: o APK e compilado no seu Termux "
                        + "(Java + aapt2 + d8 + apksigner). Na primeira vez, toque "
                        + "em \"Configurar Termux p/ compilar\" - baixa algumas "
                        + "centenas de MB e leva minutos.\n\n"
                        + "O projeto modelo MeuAppAndroid compila direto no "
                        + "celular. Projetos grandes com AndroidX/Gradle podem "
                        + "ser lentos ou falhar no aparelho: para esses, use o "
                        + "Workflow GitHub (compila na nuvem)."
                : buildBuffer.toString(), 12, TEXT, false);
        buildView.setTypeface(Typeface.MONOSPACE);
        buildView.setPadding(dp(12), dp(8), dp(12), dp(8));
        buildView.setTextIsSelectable(true);
        sv.addView(buildView);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        scrollToBottom(buildView);
        return root;
    }

    private void buildLog(String text) {
        String t = text == null ? "" : text.trim();
        if (!t.isEmpty()) {
            diag("build", t.length() > 1200
                    ? t.substring(0, 600) + " ...[" + t.length()
                            + " chars]... " + t.substring(t.length() - 600)
                    : t);
        }
        buildBuffer.append(text);
        if (buildBuffer.length() > 200_000) {
            buildBuffer.delete(0, buildBuffer.length() - 150_000);
        }
        if (buildView != null) {
            ui.post(() -> {
                buildView.setText(buildBuffer.toString());
                scrollToBottom(buildView);
            });
        }
    }

    /** Raiz do projeto Android: workspace ou primeira subpasta com manifesto. */
    private File findProjectRoot() {
        // ZIP anexado tem preferência: compila o projeto que o MK importou.
        for (File zipDir : new ArrayList<>(attachedZipDirs)) {
            if ("APK".equals(attachedZipKinds.get(
                    zipDir.getAbsolutePath()))) continue;
            File root = findAndroidRoot(zipDir, 3);
            if (root != null) return root;
        }
        if (isAndroidProject(workspace)) return workspace;
        File[] kids = workspace.listFiles();
        if (kids != null) {
            Arrays.sort(kids, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File k : kids) {
                if (k.isDirectory()) {
                    File root = findAndroidRoot(k, 2);
                    if (root != null) return root;
                }
            }
        }
        return null;
    }

    private File findAndroidRoot(File dir, int depth) {
        if (dir == null || !dir.isDirectory() || depth < 0) return null;
        if (isAndroidProject(dir)) return dir;
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        Arrays.sort(kids, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File k : kids) {
            if (k.isDirectory() && !k.getName().startsWith(".")
                    && !ZipImport.isNoisePath(k.getName())) {
                File root = findAndroidRoot(k, depth - 1);
                if (root != null) return root;
            }
        }
        return null;
    }

    private boolean isAndroidProject(File dir) {
        return new File(dir, "build-apk.sh").exists()
                || new File(dir, "gradlew").exists()
                || new File(dir, "AndroidManifest.xml").exists()
                || new File(dir, "app/src/main/AndroidManifest.xml").exists();
    }

    private void compileApk(boolean fromAgent) {
        if (buildRunning || COMPILE_GUARD.get()) {
            if (!fromAgent) {
                toast("Já tem uma compilação rodando.");
                pushChat("sistema", "Já tem uma compilação rodando. "
                        + "Espera ela terminar (acompanha em Terminal > Build).");
            }
            return;
        }
        panelVisible = true;
        panelTab = "build";
        panelExpanded = true;
        buildUi();
        new Thread(() -> compileApkBlocking()).start();
    }

    /**
     * Compila via Termux e acompanha o log ao vivo. Bloqueante (thread de fundo).
     * Retorna resumo para o agente: sucesso+APK ou erro com o fim do log.
     */
    private String compileApkBlocking() {
        return compileApkBlocking(null, -1);
    }

    private String compileApkBlocking(File projectOverride) {
        return compileApkBlocking(projectOverride, -1);
    }

    /** Compilacao parada? Geracao propria + Parar do turno. */
    private boolean compileStopped(int gen, int compileGen) {
        return compileGen != compileGeneration
                || (gen > 0 ? stopped(gen) : aiStopRequested);
    }

    private String compileApkBlocking(File projectOverride,
            int gen) {
        if (gen > 0 && stopped(gen)) {
            return "compile_apk CANCELADO pelo usuário "
                    + "(Parar). Nada foi compilado.";
        }
        if (!COMPILE_GUARD.compareAndSet(false, true)) {
            diag("build", "guard bloqueou compilacao duplicada");
            String msg = "Já tem uma compilação rodando. "
                    + "Espera ela terminar (acompanha em Terminal > Build).";
            pushChat("sistema", msg);
            return msg;
        }
        buildRunning = true;
        final int compileGen = ++compileGeneration;
        runGeneration++;
        if (!aiBusy) {
            aiStopRequested = false;
            cancelAnnounced = false;
        }
        ui.post(this::refreshCancelBtn);
        diag("build", "compilacao iniciada projeto="
                + (projectOverride == null ? "(auto)"
                        : projectOverride.getAbsolutePath()));
        try {
            String result = compileApkBlockingInner(
                    projectOverride, gen, compileGen);
            // buildOk so da tarefa atual (rodada 2 E): compile
            // velho terminando depois do Parar/turno novo nao
            // marca sucesso nem erro na tarefa nova; compile
            // manual (gen<0) nao marca buildOk de tarefa.
            boolean currentTask = gen > 0
                    && !compileStopped(gen, compileGen);
            if (currentTask && result != null
                    && result.startsWith("BUILD OK")) {
                buildOkThisTask = true;
                lastBuildErrorThisTask = "";
            } else if (currentTask && result != null
                    && !result.contains("Já tem uma compilação")) {
                lastBuildErrorThisTask = result;
            }
            if (!compileStopped(gen, compileGen)) {
                recordAction("compilação",
                        "compile_apk " + (projectOverride == null
                                ? "(projeto detectado)"
                                : projectOverride.getName()),
                        result);
            }
            diag("build", "compilacao terminou: "
                    + result.substring(0, Math.min(300, result.length())));
            return result;
        } finally {
            buildRunning = false;
            COMPILE_GUARD.set(false);
            ui.post(() -> {
                refreshCancelBtn();
                buildUi();
            });
            drainQueue();
        }
    }

    private String compileApkBlockingInner(File projectOverride,
            int gen, int compileGen) {
        File project = projectOverride != null ? projectOverride
                : findProjectRoot();
        if (project == null) {
            String msg = "Nenhum projeto Android encontrado no workspace. "
                    + "Crie um com \"Novo projeto Android\" no painel BUILD.";
            buildLog(msg + "\n");
            return msg;
        }
        if (!termuxInstalled()) {
            String msg = "Termux não instalado: a compilação local roda nele. "
                    + "Instale o Termux (F-Droid) e toque em \"Configurar Termux "
                    + "p/ compilar\".";
            buildLog(msg + "\n");
            ui.post(this::termuxInstructions);
            return msg;
        }
        if (compileStopped(gen, compileGen)) {
            return "Build interrompido pelo usuário.";
        }
        buildBuffer.setLength(0);
        String toolsResult = ensureBuildToolsBlocking(gen,
                compileGen);
        if (toolsResult != null) {
            buildFailed = true;
            boolean termuxErr = toolsResult.startsWith("@@TERMUX@@");
            String clean = termuxErr
                    ? toolsResult.substring("@@TERMUX@@".length())
                    : toolsResult;
            buildLog(clean + "\n");
            if (!compileStopped(gen, compileGen)) {
                pushChat(termuxErr ? "buildtermuxerro" : "builderro",
                        clean);
            }
            ui.post(this::buildUi);
            return clean;
        }
        buildFailed = false;
        String attempt = attemptId();
        File logFile = new File(internalDir(), ".build-" + attempt + ".log");
        File exitFile = new File(internalDir(), ".build-" + attempt + ".exit");
        String buildCmd;
        if (new File(project, "gradlew").exists()) {
            buildCmd = "chmod +x gradlew && ./gradlew assembleDebug --no-daemon";
        } else if (new File(project, "build-apk.sh").exists()) {
            buildCmd = "bash build-apk.sh";
        } else {
            String msg = "Projeto sem gradlew e sem build-apk.sh: não sei compilar. "
                    + "Use o modelo \"Novo projeto Android\" ou um projeto Gradle.";
            buildLog(msg + "\n");
            pushChat("builderro", msg);
            return msg;
        }
        String script = "cd " + shellQuote(project.getAbsolutePath())
                + " && { " + buildCmd
                + " ; echo $? > " + shellQuote(exitFile.getAbsolutePath())
                + " ; } > " + shellQuote(logFile.getAbsolutePath()) + " 2>&1";
        if (compileStopped(gen, compileGen)) {
            return "Build interrompido pelo usuário.";
        }
        buildLog("Compilando " + project.getName() + " no Termux...\n$ "
                + buildCmd + "\n");
        String sent = termuxSend(script);
        buildLog(sent + "\n");
        if (sent.contains("recusou") || sent.contains("não instalado")
                || sent.contains("negada")) {
            logFile.delete();
            exitFile.delete();
            return sent;
        }
        // Acompanha o log ao vivo
        long deadline = System.currentTimeMillis() + 30 * 60 * 1000L;
        long shown = 0;
        int exit = -1;
        while (System.currentTimeMillis() < deadline) {
            if (compileStopped(gen, compileGen)) {
                buildLog("\n[Acompanhamento parado por você. O Termux pode "
                        + "continuar compilando lá.]\n");
                logFile.delete();
                exitFile.delete();
                return "Build interrompido pelo usuário.";
            }
            try {
                if (logFile.exists() && logFile.length() > shown) {
                    try (java.io.RandomAccessFile raf =
                                 new java.io.RandomAccessFile(logFile, "r")) {
                        raf.seek(shown);
                        byte[] buf = new byte[(int) (logFile.length() - shown)];
                        raf.readFully(buf);
                        shown = logFile.length();
                        buildLog(new String(buf, StandardCharsets.UTF_8));
                    }
                }
                if (exitFile.exists()) {
                    exit = Integer.parseInt(readText(exitFile).trim());
                    break;
                }
                Thread.sleep(700);
            } catch (Exception e) {
                break;
            }
        }
        logFile.delete();
        exitFile.delete();
        if (exit == -1) {
            buildFailed = true;
            String msg = "Build não terminou em 30 min ou o log não "
                    + "apareceu. Confira se o Termux tem acesso a pasta "
                    + "do workspace (permissão de arquivos) e se a "
                    + "configuração foi feita.\n"
                    + tailOf(buildBuffer.toString(), 1500);
            if (!compileStopped(gen, compileGen)) {
                pushChat("builderro", msg);
            }
            return msg;
        }
        if (compileStopped(gen, compileGen)) {
            return "Build interrompido pelo usuário.";
        }
        if (exit != 0) {
            buildFailed = true;
            String tail = tailOf(buildBuffer.toString(), 3000);
            buildLog("\nBUILD FALHOU (código " + exit + ").\n");
            boolean ferramentaQuebrada = tail.contains("CANNOT LINK")
                    || tail.contains("cannot locate symbol");
            if (ferramentaQuebrada
                    || tail.contains("command not found")
                    || tail.contains("not found")) {
                prefs.edit().putBoolean("termuxToolsReady", false)
                        .putInt("termuxToolsReadyVersion", 0).apply();
                diag("build", "ferramenta quebrada detectada no build"
                        + " (CANNOT LINK); toolsReady limpo p/ reparar");
            }
            String aviso = ferramentaQuebrada
                    ? "Uma ferramenta do Termux está quebrada "
                            + "(biblioteca incompatível, ex.: aapt2). "
                            + "Toque em Compilar de novo: ele repara a "
                            + "ferramenta sozinho e compila.\n\n"
                    : "";
            if (!compileStopped(gen, compileGen)) {
                pushChat("builderro", aviso
                        + "BUILD FALHOU (código " + exit
                        + "). Fim do log:\n" + tail);
                ui.post(this::buildUi);
            }
            return aviso + "BUILD FALHOU (código " + exit
                    + "). Fim do log:\n" + tail;
        }
        File apk = findNewestApk(project);
        if (apk == null) {
            buildFailed = true;
            String msg = "Build terminou mas não achei o APK gerado "
                    + "no projeto.\n"
                    + tailOf(buildBuffer.toString(), 1500);
            if (!compileStopped(gen, compileGen)) {
                pushChat("builderro", msg);
            }
            return msg;
        }
        if (compileStopped(gen, compileGen)) {
            return "Build interrompido pelo usuário.";
        }
        lastBuiltApk = apk;
        File delivered = deliverApk(apk, project);
        buildLog("\nBUILD OK: " + delivered.getName() + " ("
                + (delivered.length() / 1024) + " KB)\nSalvo em: "
                + delivered.getAbsolutePath() + "\n");
        pushApkCard(delivered, project.getName());
        ui.post(this::buildUi);
        return "BUILD OK. APK: " + delivered.getAbsolutePath() + " ("
                + delivered.length() + " bytes). Cartao com Instalar/"
                + "Compartilhar enviado no chat.";
    }

    private String tailOf(String s, int max) {
        return s.length() <= max ? s : s.substring(s.length() - max);
    }

    private File findNewestApk(File dir) {
        File[] found = {null};
        findNewestApkRec(dir, found);
        return found[0];
    }

    private void findNewestApkRec(File dir, File[] found) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) {
                if (!f.getName().equals(".git")) findNewestApkRec(f, found);
            } else if (f.getName().toLowerCase().endsWith(".apk")) {
                if (found[0] == null
                        || f.lastModified() > found[0].lastModified()) {
                    found[0] = f;
                }
            }
        }
    }

    /** Copia o APK para workspace/output (visível fora do chat). */
    private File deliverApk(File apk, File project) {
        try {
            File outDir = new File(workspace, "output");
            outDir.mkdirs();
            File dest = new File(outDir, project.getName() + ".apk");
            copyRecursive(apk, dest);
            return dest.exists() ? dest : apk;
        } catch (Exception e) {
            return apk;
        }
    }

    private void pushApkCard(File apk, String appName) {
        chatDisplay.add(new String[]{"apk",
                apk.getAbsolutePath() + "|" + appName + "|" + apk.getName()
                + "|" + apk.length()});
        saveSession();
        ui.post(() -> {
            if (landscape()) aiRightVisible = true;
            else { panelVisible = true; panelTab = "copiloto"; }
            buildUi();
            renderChat();
        });
    }

    private void shareApk(File apk) {
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("application/vnd.android.package-archive");
            i.putExtra(Intent.EXTRA_STREAM, FileShareProvider.uriFor(apk));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Compartilhar APK"));
        } catch (Exception e) {
            toast("Não consegui compartilhar: " + e.getMessage());
        }
    }

    private void saveApkToDownloads(File apk) {
        saveFileToDownloads(apk,
                "application/vnd.android.package-archive",
                "Salvo em Downloads/CodeMobileMK/",
                "o APK está em workspace/output");
    }

    /** Salva em Downloads/CodeMobileMK via MediaStore (APK e backup). */
    private void saveFileToDownloads(File file, String mime,
                                     String okMsg, String failHint) {
        new Thread(() -> {
            try {
                android.content.ContentValues values =
                        new android.content.ContentValues();
                values.put(android.provider.MediaStore.Downloads.DISPLAY_NAME,
                        file.getName());
                values.put(android.provider.MediaStore.Downloads.MIME_TYPE,
                        mime);
                values.put(android.provider.MediaStore.Downloads.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/CodeMobileMK");
                Uri uri = getContentResolver().insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        values);
                if (uri == null) throw new Exception("MediaStore recusou");
                try (OutputStream out = getContentResolver().openOutputStream(uri);
                     InputStream in = new FileInputStream(file)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                ui.post(() -> toast(okMsg));
            } catch (Exception e) {
                ui.post(() -> toast("Não consegui salvar em Downloads: "
                        + e.getMessage() + " (" + failHint + ")"));
            }
        }).start();
    }

    private void aiFixBuild() {
        String tail = tailOf(buildBuffer.toString(), 4000);
        if (tail.trim().isEmpty()) {
            toast("Compile primeiro para ter um log de erro.");
            return;
        }
        sendAi("O build do APK falhou. Leia o log abaixo, corrija o código do "
                + "projeto e compile de novo com compile_apk. Repita até "
                + "funcionar (máximo 5 tentativas).\n\nLog:\n" + tail, "agente");
    }

    /**
     * Script de conferencia: RODA cada ferramenta (nao so command -v).
     * Binario que existe mas nao executa (ex.: aapt2 com CANNOT LINK
     * por libc++ velha) conta como problema e entra nomeado no
     * marcador: "ok" ou "falta: aapt2 android.jar".
     */
    private String termuxToolsCheckScript() {
        return """
                MARKER="$1"
                versao_ferramenta() {
                  case "$1" in
                    java) SAIDA=$(java -version 2>&1); RC=$? ;;
                    javac) SAIDA=$(javac -version 2>&1); RC=$? ;;
                    aapt2) SAIDA=$(aapt2 version 2>&1); RC=$? ;;
                    d8) SAIDA=$(d8 --version 2>&1); RC=$? ;;
                    apksigner) SAIDA=$(apksigner --version 2>&1); RC=$? ;;
                    zipalign) SAIDA=$(zipalign 2>&1); RC=$? ;;
                    *) SAIDA=''; RC=1 ;;
                  esac
                  PRIMEIRA=$(printf '%s\n' "$SAIDA" | head -n 1)
                  case "$SAIDA" in
                    *"CANNOT LINK"*|*"cannot locate symbol"*|*"command not found"*) return 1 ;;
                  esac
                  [ -n "$PRIMEIRA" ] || return 1
                  if [ "$1" = zipalign ]; then return 0; fi
                  [ "$RC" -eq 0 ]
                }
                PROBLEMAS=''
                for b in java javac aapt2 d8 apksigner zipalign; do
                  if ! command -v "$b" >/dev/null 2>&1; then
                    PROBLEMAS="$PROBLEMAS $b"
                  elif ! versao_ferramenta "$b"; then
                    PROBLEMAS="$PROBLEMAS $b"
                  fi
                done
                [ -f "$HOME/android.jar" ] || PROBLEMAS="$PROBLEMAS android.jar"
                if [ -z "$PROBLEMAS" ]; then
                  echo ok > "$MARKER"
                else
                  echo "falta:$PROBLEMAS" > "$MARKER"
                fi
                """;
    }

    private String termuxBuildSetupScript() {
        // IMPORTANTE: nao existe pacote "zipalign" no Termux; o binario
        // zipalign vem do pacote "aapt". Instala um por vez: um pacote
        // que nao existe/falha nao aborta os outros.
        // Nao-interativo de verdade: sem isso o dpkg para no prompt de
        // conffile (ex.: openssl.cnf Y/I/N/O/D/Z) e ninguem responde
        // em segundo plano. --force-confold mantem a config atual
        // (equivale ao default N) e stdin </dev/null garante EOF.
        // Termux NAO tem /tmp: download/extracao em ~/.cache/code-mobile.
        // Se as ferramentas ja estao instaladas E RODANDO, pula o apt
        // inteiro (lock de instalacao antiga travada nao pode bloquear
        // quem ja tem tudo). Nunca apaga lock nem mata processo.
        // 1.2.5: conferir = RODAR a ferramenta. aapt2 existia mas nao
        // executava (CANNOT LINK, libc++ velha apos upgrade parcial);
        // command -v dizia "pronto" e o build quebrava. Quebrada =>
        // apt-get update + reinstall libc++/pacotes, depois upgrade
        // uma vez se continuar, sempre re-conferindo rodando.
        return """
                export DEBIAN_FRONTEND=noninteractive
                echo '=== Code Mobile MK: instalando ferramentas ==='
                CACHE="$HOME/.cache/code-mobile"
                mkdir -p "$CACHE"
                ATUALIZOU=0
                jar_valido() {
                  [ -f "$1" ] || return 1
                  TAM=$(wc -c < "$1")
                  [ "$TAM" -gt 100000 ] || return 1
                  if command -v unzip >/dev/null 2>&1; then
                    unzip -l "$1" 2>/dev/null | grep -q 'android/app/Activity.class'
                  else
                    [ "$TAM" -gt 1000000 ]
                  fi
                }
                versao_ferramenta() {
                  case "$1" in
                    java) SAIDA=$(java -version 2>&1); RC=$? ;;
                    javac) SAIDA=$(javac -version 2>&1); RC=$? ;;
                    aapt2) SAIDA=$(aapt2 version 2>&1); RC=$? ;;
                    d8) SAIDA=$(d8 --version 2>&1); RC=$? ;;
                    apksigner) SAIDA=$(apksigner --version 2>&1); RC=$? ;;
                    zipalign) SAIDA=$(zipalign 2>&1); RC=$? ;;
                    *) SAIDA=''; RC=1 ;;
                  esac
                  PRIMEIRA=$(printf '%s\n' "$SAIDA" | head -n 1)
                  case "$SAIDA" in
                    *"CANNOT LINK"*|*"cannot locate symbol"*|*"command not found"*) return 1 ;;
                  esac
                  [ -n "$PRIMEIRA" ] || return 1
                  if [ "$1" = zipalign ]; then return 0; fi
                  [ "$RC" -eq 0 ]
                }
                detectar_quebradas() {
                  QUEBRADAS=''
                  FALTANTES=''
                  for b in java javac aapt2 d8 apksigner zipalign; do
                    if ! command -v "$b" >/dev/null 2>&1; then
                      FALTANTES="$FALTANTES $b"
                    elif ! versao_ferramenta "$b"; then
                      QUEBRADAS="$QUEBRADAS $b"
                    fi
                  done
                }
                binarios_ok() {
                  detectar_quebradas
                  [ -z "$QUEBRADAS" ] && [ -z "$FALTANTES" ]
                }
                pacote_de() {
                  case "$1" in
                    java|javac) echo openjdk-17 ;;
                    zipalign) echo aapt ;;
                    *) echo "$1" ;;
                  esac
                }
                garantir_jar() {
                  if jar_valido "$HOME/android.jar"; then
                    echo '[pronto] android.jar'
                    return 0
                  fi
                  if jar_valido "$PREFIX/share/aapt/android.jar"; then
                    echo '[android.jar] usando o que veio no pacote aapt, sem baixar 60 MB...'
                    cp "$PREFIX/share/aapt/android.jar" "$HOME/android.jar" && jar_valido "$HOME/android.jar" && return 0
                  fi
                  echo '[instalar] android.jar (baixando da Google, ~60 MB)...'
                  if curl -L --fail -o "$CACHE/platform.zip" https://dl.google.com/android/repository/platform-34-ext7_r03.zip && unzip -p "$CACHE/platform.zip" '*/android.jar' > "$CACHE/android.jar" && jar_valido "$CACHE/android.jar"; then
                    mv "$CACHE/android.jar" "$HOME/android.jar"
                    rm -f "$CACHE/platform.zip"
                    echo '[ok] android.jar'
                    return 0
                  fi
                  echo '[aviso] não consegui baixar o android.jar; confira a internet.'
                  return 1
                }
                relatorio_final() {
                  FALTAM=''
                  for b in java javac aapt2 d8 apksigner zipalign; do
                    if ! command -v "$b" >/dev/null 2>&1; then
                      echo "[FALTA] $b"
                      FALTAM="$FALTAM $b"
                    elif versao_ferramenta "$b"; then
                      echo "[pronto] $b — $PRIMEIRA"
                    else
                      echo "[QUEBRADA] $b — $PRIMEIRA"
                      FALTAM="$FALTAM $b"
                    fi
                  done
                  if jar_valido "$HOME/android.jar"; then
                    echo '[pronto] android.jar'
                  else
                    echo '[FALTA] android.jar'
                    FALTAM="$FALTAM android.jar"
                  fi
                  if [ -n "$FALTAM" ]; then
                    echo "=== Faltaram/quebraram ferramentas:$FALTAM ==="
                    echo 'Confira a internet e tente compilar de novo; o que já instalou fica salvo no Termux.'
                    return 1
                  fi
                  echo '=== Code Mobile MK: Termux pronto p/ compilar ==='
                  ls -la "$HOME/android.jar"
                  return 0
                }
                apt_rodar() {
                  shift
                  T=0
                  while true; do
                    apt-get "$@" </dev/null > "$CACHE/apt.log" 2>&1
                    RC=$?
                    cat "$CACHE/apt.log"
                    if [ "$RC" -eq 0 ]; then
                      return 0
                    fi
                    if grep -qi 'lock' "$CACHE/apt.log" && [ "$T" -lt 12 ]; then
                      T=$((T + 1))
                      echo "[aguardar] outra instalação do Termux está usando o dpkg (lock); esperando 5s ($T/12)..."
                      sleep 5
                      continue
                    fi
                    return 1
                  done
                }
                instalar() {
                  echo "[instalar] $1"
                  if apt_rodar instalar install -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold "$1"; then
                    echo "[ok] $1"
                    return 0
                  fi
                  echo "[aviso] pacote $1 não instalou (não existe ou falhou); continuando..."
                  return 1
                }
                atualizar() {
                  ATUALIZOU=1
                  echo '[reparar] atualizando a lista de pacotes (apt-get update)...'
                  apt_rodar update update -y || echo '[aviso] apt-get update falhou; tentando mesmo assim...'
                }
                reparar_quebradas() {
                  detectar_quebradas
                  [ -n "$QUEBRADAS" ] || return 0
                  echo "[reparar] ferramenta(s) quebrada(s) — existe mas não roda (biblioteca incompatível):$QUEBRADAS"
                  atualizar
                  PKGS='libc++ aapt aapt2'
                  for b in $QUEBRADAS; do
                    P=$(pacote_de "$b")
                    case " $PKGS " in
                      *" $P "*) ;;
                      *) PKGS="$PKGS $P" ;;
                    esac
                  done
                  for b in $QUEBRADAS; do
                    echo "[reparar] $b quebrado (biblioteca), reinstalando libc++ e os pacotes dele..."
                  done
                  echo "[reparar] reinstalando:$PKGS"
                  apt_rodar reparar install -y --reinstall -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold $PKGS || echo '[aviso] reinstalação não completou; conferindo mesmo assim...'
                  detectar_quebradas
                  if [ -n "$QUEBRADAS" ]; then
                    echo "[reparar] ainda quebrada(s):$QUEBRADAS — atualizando todos os pacotes do Termux (apt-get upgrade) uma vez..."
                    apt_rodar upgrade upgrade -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold || echo '[aviso] apt-get upgrade não completou; conferindo mesmo assim...'
                    detectar_quebradas
                  fi
                  if [ -n "$QUEBRADAS" ]; then
                    echo "[aviso] continua quebrada:$QUEBRADAS"
                    return 1
                  fi
                  echo '[reparar] ferramenta(s) reparada(s) e rodando.'
                  return 0
                }
                if binarios_ok && jar_valido "$HOME/android.jar"; then
                  echo '[pronto] ferramentas já instaladas e rodando; pulando a instalação.'
                  relatorio_final
                elif binarios_ok && command -v curl >/dev/null 2>&1 && command -v unzip >/dev/null 2>&1; then
                  echo '[info] ferramentas já instaladas e rodando; só falta o android.jar, sem mexer no apt.'
                  garantir_jar
                  relatorio_final
                else
                  echo '[recuperar] conferindo instalacao anterior...'
                  T=0
                  while true; do
                    if dpkg --configure -a --force-confdef --force-confold </dev/null > "$CACHE/dpkg.log" 2>&1; then
                      cat "$CACHE/dpkg.log"
                      break
                    fi
                    if grep -qi 'lock' "$CACHE/dpkg.log" && [ "$T" -lt 12 ]; then
                      T=$((T + 1))
                      echo "[aguardar] outra instalação do Termux está usando o dpkg (lock); esperando 5s ($T/12)..."
                      sleep 5
                      continue
                    fi
                    cat "$CACHE/dpkg.log"
                    echo '[aviso] dpkg --configure -a nao completou; tentando instalar mesmo assim...'
                    break
                  done
                  reparar_quebradas || true
                  if [ "$ATUALIZOU" != 1 ]; then
                    apt-get update -y </dev/null || echo '[aviso] atualizacao de pacotes falhou; tentando instalar mesmo assim...'
                  fi
                  detectar_quebradas
                  case " $FALTANTES $QUEBRADAS " in
                    *" java "*|*" javac "*)
                      instalar openjdk-17 || instalar openjdk-21 || true
                      ;;
                  esac
                  for p in aapt aapt2 apksigner d8 zip unzip curl; do
                    case "$p" in
                      aapt)
                        case " $FALTANTES $QUEBRADAS " in
                          *" zipalign "*) instalar aapt || true ;;
                        esac
                        ;;
                      *) command -v "$p" >/dev/null 2>&1 || instalar "$p" || true ;;
                    esac
                  done
                  if ! command -v zipalign >/dev/null 2>&1; then
                    echo '[aviso] zipalign ainda falta; ele vem do pacote aapt (não existe pacote zipalign), tentando aapt de novo...'
                    instalar aapt || true
                  fi
                  mkdir -p "$HOME/.gradle"
                  printf 'android.aapt2FromMavenOverride=%s/bin/aapt2\norg.gradle.daemon=false\norg.gradle.jvmargs=-Xmx1536m\n' "$PREFIX" > "$HOME/.gradle/gradle.properties"
                  garantir_jar
                  relatorio_final
                fi
                """;
    }

    /**
     * Garante java/aapt2/d8/apksigner/zipalign/android.jar no Termux.
     * Retorna null se pronto; senao instala (com log) ou devolve o erro.
     * Bloqueante, thread de fundo.
     */
    private static String attemptId() {
        return System.currentTimeMillis() + "-"
                + Integer.toHexString((int) (Math.random() * 0xFFFFFF));
    }

    /**
     * Sonda curta da ponte: manda um echo com marcador unico e espera
     * ate 20s. Retorna null se o Termux executou; senao o erro
     * (@@TERMUX@@ = mostrar cartao com Abrir o Termux/Testar ponte/
     * Tentar de novo). Sem sonda, um Termux em estado parado
     * (forcar parada bloqueia acordar sozinho) fazia o app fingir
     * "Instalando..." por 25 min sem o script nem comecar.
     */
    private String termuxProbeBlocking(int gen, int compileGen) {
        if (compileStopped(gen, compileGen)) {
            return "Interrompido por você.";
        }
        String id = attemptId();
        File marker = new File(internalDir(), ".ponte-" + id + ".txt");
        String token = "ponte-ok-" + id;
        try {
            String sent = termuxSend("echo " + token + " > "
                    + shellQuote(marker.getAbsolutePath()));
            if (sent.contains("recusou") || sent.contains("não instalado")
                    || sent.contains("negada")) {
                return "@@TERMUX@@" + sent;
            }
            long deadline = System.currentTimeMillis() + 20_000;
            while (System.currentTimeMillis() < deadline) {
                try {
                    if (marker.exists()
                            && readText(marker).contains(token)) {
                        diag("ponte", "sonda ok marker=" + marker.getName());
                        return null;
                    }
                } catch (Exception ignored) { }
                if (compileStopped(gen, compileGen)) {
                    return "Interrompido por você.";
                }
                try { Thread.sleep(400); }
                catch (InterruptedException e) {
                    return "Interrompido.";
                }
            }
            diag("ponte", "sonda TIMEOUT 20s marker=" + marker.getName()
                    + " existe=" + marker.exists());
            return "@@TERMUX@@O Termux não respondeu em 20 segundos. "
                    + "Se você forçou a parada dele, o Android bloqueia "
                    + "ele de acordar sozinho: abra o Termux na mão uma "
                    + "vez, espere aparecer o ~ $, volte aqui e tente "
                    + "de novo. Confira também \"Aparecer sobre outros "
                    + "apps\" e bateria sem restrição para o Termux.";
        } finally {
            marker.delete();
        }
    }

    private String ensureBuildToolsBlocking(int gen,
            int compileGen) {
        if (compileStopped(gen, compileGen)) {
            return "Instalação das ferramentas interrompida "
                    + "por você.";
        }
        // Pref da 1.2.4 dizia "pronto" so com command -v; o aapt2
        // estava quebrado (CANNOT LINK). So confia no pref gravado
        // pela conferencia nova (rodando as ferramentas, 1.2.5+).
        if (prefs.getBoolean("termuxToolsReady", false)
                && prefs.getInt("termuxToolsReadyVersion", 0) >= 17) {
            return null;
        }
        if (prefs.getBoolean("termuxToolsReady", false)) {
            diag("setup", "toolsReady antigo (pre-1.2.5) ignorado;"
                    + " reconferindo rodando as ferramentas");
        }
        buildLog("Conferindo ferramentas de compilação no Termux...\n");
        String probe = termuxProbeBlocking(gen, compileGen);
        if (probe != null) return probe;
        String attempt = attemptId();
        File marker = new File(internalDir(),
                ".tools-check-" + attempt + ".txt");
        File setupLog = new File(internalDir(),
                ".setup-" + attempt + ".log");
        File setupExit = new File(internalDir(),
                ".setup-" + attempt + ".exit");
        try {
            File checkFile = new File(internalDir(),
                    "conferir-ferramentas.sh");
            if (!writeText(checkFile, termuxToolsCheckScript())) {
                return "Não consegui gravar o script de conferência em "
                        + checkFile.getAbsolutePath()
                        + ". Confira a permissão de arquivos.";
            }
            if (compileStopped(gen, compileGen)) {
                return "Conferência das ferramentas "
                        + "interrompida por você.";
            }
            String sent = termuxSend("bash "
                    + shellQuote(checkFile.getAbsolutePath()) + " "
                    + shellQuote(marker.getAbsolutePath()));
            if (sent.contains("recusou") || sent.contains("não instalado")
                    || sent.contains("negada")) {
                return "@@TERMUX@@" + sent;
            }
            long deadline = System.currentTimeMillis() + 20_000;
            while (System.currentTimeMillis() < deadline
                    && !marker.exists()) {
                if (compileStopped(gen, compileGen)) {
                    return "Conferência das ferramentas "
                            + "interrompida por você.";
                }
                try { Thread.sleep(400); }
                catch (InterruptedException e) {
                    return "Conferência das ferramentas interrompida.";
                }
            }
            String markerText = "";
            try {
                if (marker.exists()) markerText = readText(marker).trim();
            } catch (Exception ignored) { }
            diag("setup", "check marker=" + markerText
                    + " existe=" + marker.exists());
            if (markerText.equals("ok")) {
                prefs.edit().putBoolean("termuxToolsReady", true)
                        .putInt("termuxToolsReadyVersion", 17).apply();
                buildLog("Ferramentas prontas (conferidas rodando).\n");
                return null;
            }
            String problemas = markerText.startsWith("falta:")
                    ? markerText.substring("falta:".length()).trim() : "";
            if (!problemas.isEmpty()) {
                diag("setup", "ferramentas faltando/quebradas: "
                        + problemas);
                buildLog("Ferramenta(s) faltando ou quebrada(s) no "
                        + "Termux: " + problemas + "\n");
            }
            if (!marker.exists()) {
                return "@@TERMUX@@A ponte respondeu na sonda, mas a "
                        + "conferência das ferramentas não voltou em "
                        + "20 segundos. Abra o Termux na mão uma vez "
                        + "e tente de novo.";
            }
            pushChat("sistema", problemas.isEmpty()
                    || problemas.equals("android.jar")
                    ? "Faltam ferramentas de compilação no Termux. "
                            + "Instalando agora (primeira vez: centenas "
                            + "de MB, leva minutos)..."
                    : "Ferramenta quebrada ou faltando no Termux: "
                            + problemas + ". Reparando/instalando agora "
                            + "sozinho, sem você precisar fazer nada...");
            buildLog("Instalando ferramentas no Termux (openjdk-17, "
                    + "aapt, aapt2, d8, apksigner, zip, android.jar; "
                    + "o zipalign vem do pacote aapt)...\n");
            // Script em ARQUIVO + comando curto. Mandar o script
            // inteiro (~5 KB) como argumento do RUN_COMMAND era o
            // caminho que travava sem nem a primeira linha do log.
            File scriptFile = new File(internalDir(),
                    "setup-ferramentas.sh");
            if (!writeText(scriptFile, termuxBuildSetupScript())) {
                return "Não consegui gravar o script de instalação em "
                        + scriptFile.getAbsolutePath()
                        + ". Confira a permissão de arquivos.";
            }
            String shortCmd = "bash "
                    + shellQuote(scriptFile.getAbsolutePath())
                    + " > " + shellQuote(setupLog.getAbsolutePath())
                    + " 2>&1; echo $? > "
                    + shellQuote(setupExit.getAbsolutePath());
            if (compileStopped(gen, compileGen)) {
                return "Instalação das ferramentas interrompida "
                        + "por você.";
            }
            sent = termuxSend(shortCmd);
            if (sent.contains("recusou") || sent.contains("não instalado")
                    || sent.contains("negada")) {
                return "@@TERMUX@@" + sent;
            }
            long startAt = System.currentTimeMillis();
            deadline = startAt + 25 * 60_000L;
            long shown = 0;
            long lastLogChange = startAt;
            boolean watchdogWarned = false;
            int exit = -1;
            while (System.currentTimeMillis() < deadline) {
                if (compileStopped(gen, compileGen)) {
                    return "Instalação das ferramentas interrompida "
                            + "por você.";
                }
                try {
                    if (setupLog.exists() && setupLog.length() > shown) {
                        try (java.io.RandomAccessFile raf =
                                     new java.io.RandomAccessFile(
                                             setupLog, "r")) {
                            raf.seek(shown);
                            byte[] buf = new byte[
                                    (int) (setupLog.length() - shown)];
                            raf.readFully(buf);
                            shown = setupLog.length();
                            lastLogChange = System.currentTimeMillis();
                            buildLog(new String(buf,
                                    StandardCharsets.UTF_8));
                        }
                    }
                    if (setupExit.exists()) {
                        try {
                            exit = Integer.parseInt(
                                    readText(setupExit).trim());
                        } catch (Exception e2) { exit = -2; }
                        break;
                    }
                    // Fail-fast: log zerado depois de 90s = script
                    // nem comecou. Nao esperar 25 min em silencio.
                    if (shown == 0
                            && System.currentTimeMillis() - startAt
                                    > 90_000) {
                        diag("setup", "FAIL-FAST log vazio 90s log="
                                + setupLog.getName() + " existe="
                                + setupLog.exists() + " exitExiste="
                                + setupExit.exists());
                        return "@@TERMUX@@O Termux não executou o "
                                + "script de instalação: o log ficou "
                                + "vazio por 90 segundos. Abra o "
                                + "Termux na mão uma vez (forçar parada "
                                + "bloqueia ele de acordar sozinho), "
                                + "espere o ~ $, volte e toque em "
                                + "Tentar de novo.";
                    }
                    if (!watchdogWarned
                            && System.currentTimeMillis() - lastLogChange
                                    > 3 * 60_000L) {
                        watchdogWarned = true;
                        diag("setup", "watchdog log parado 3min shown="
                                + shown);
                        String note = "O log da instalação está parado "
                                + "há mais de 3 minutos. Pode ser "
                                + "download lento ou o Termux esperando "
                                + "algo. Deixe o celular no carregador "
                                + "e aguarde mais um pouco; se continuar "
                                + "parado, feche o Termux nos recentes, "
                                + "abra ele na mão uma vez e peça "
                                + "compilar de novo — o que já baixou "
                                + "fica salvo.";
                        buildLog("[aviso] " + note + "\n");
                        pushChat("sistema", note);
                    }
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return "Instalação das ferramentas interrompida.";
                } catch (Exception e) {
                    break;
                }
            }
            diag("setup", "setup terminou exit=" + exit
                    + " logBytes=" + shown);
            if (exit != 0) {
                return "Não consegui instalar as ferramentas no Termux "
                        + "(código " + exit + "). Fim do log:\n"
                        + tailOf(buildBuffer.toString(), 2000);
            }
            prefs.edit().putBoolean("termuxToolsReady", true)
                    .putInt("termuxToolsReadyVersion", 17).apply();
            if (!compileStopped(gen, compileGen)) {
                pushChat("sistema",
                        "Ferramentas instaladas no Termux. "
                                + "Compilando...");
            }
            return null;
        } finally {
            marker.delete();
            setupLog.delete();
            setupExit.delete();
        }
    }

    private void termuxBuildSetup() {
        String script = termuxBuildSetupScript();
        ScrollView sv = new ScrollView(this);
        LinearLayout root = col();
        root.setPadding(dp(16), dp(8), dp(16), dp(16));
        sv.addView(root);
        root.addView(tv("Vou enviar um script de instalação para o Termux: "
                + "openjdk-17, aapt, aapt2, d8, apksigner, zip e o "
                + "android.jar (o zipalign vem do pacote aapt; nao "
                + "existe pacote zipalign no Termux). Baixa algumas "
                + "centenas de MB e leva minutos "
                + "na primeira vez. Deixe o Termux aberto acompanhando.\n\n"
                + "Antes, garanta a ponte ativada no tutorial do Termux "
                + "(allow-external-apps=true). Se preferir instalar na mão, "
                + "copie cada comando abaixo e cole no Termux, um por vez:",
                13, TEXT, false));
        root.addView(commandCopyRow("export DEBIAN_FRONTEND=noninteractive; "
                + "dpkg --configure -a --force-confdef --force-confold "
                + "</dev/null; apt-get update -y </dev/null"));
        root.addView(commandCopyRow("apt-get install -y "
                + "-o Dpkg::Options::=--force-confdef "
                + "-o Dpkg::Options::=--force-confold openjdk-17 </dev/null"));
        root.addView(commandCopyRow(
                "apt-get install -y "
                + "-o Dpkg::Options::=--force-confdef "
                + "-o Dpkg::Options::=--force-confold "
                + "aapt aapt2 apksigner d8 zip unzip curl </dev/null"));
        root.addView(commandCopyRow("mkdir -p ~/.cache/code-mobile; "
                + "cp $PREFIX/share/aapt/android.jar ~/android.jar "
                + "2>/dev/null || { curl -L --fail "
                + "-o ~/.cache/code-mobile/platform.zip "
                + "https://dl.google.com/android/repository/"
                + "platform-34-ext7_r03.zip && unzip -p "
                + "~/.cache/code-mobile/platform.zip '*/android.jar' "
                + "> ~/android.jar; }"));
        root.addView(commandCopyRow("Se alguma ferramenta existir mas "
                + "não rodar (erro CANNOT LINK), repare assim: "
                + "apt-get update -y </dev/null; apt-get install -y "
                + "--reinstall -o Dpkg::Options::=--force-confdef "
                + "-o Dpkg::Options::=--force-confold "
                + "libc++ aapt aapt2 </dev/null"));
        root.addView(commandCopyRow(
                "java -version; javac -version; aapt2 version; "
                + "d8 --version; apksigner --version; zipalign; "
                + "ls -la ~/android.jar"));
        root.addView(fullBtn("Abrir tutorial do Termux",
                v -> termuxInstructions()));
        new AlertDialog.Builder(this).setTitle("Configurar Termux p/ compilar")
                .setView(sv)
                .setPositiveButton("Enviar instalação", (d, w) -> {
                    File scriptFile = new File(internalDir(),
                            "setup-ferramentas.sh");
                    writeText(scriptFile, script);
                    toast(termuxSend("bash "
                            + shellQuote(scriptFile.getAbsolutePath())));
                    buildLog("Instalação enviada ao Termux. Acompanhe lá; "
                            + "quando aparecer \"Termux pronto\", volte e compile.\n");
                })
                .setNegativeButton("Cancelar", null).show();
    }

    // ------------------------------------------------------- projeto modelo
    private void newAndroidProjectDialog() {
        EditText input = dialogInput("NomeDoApp", "MeuAppAndroid");
        new AlertDialog.Builder(this).setTitle("Novo projeto Android")
                .setMessage("Projeto Java mínimo (sem AndroidX) que compila no "
                        + "próprio celular pelo Termux.")
                .setView(input)
                .setPositiveButton("Criar", (d, w) -> {
                    String name = input.getText().toString().trim()
                            .replaceAll("[^A-Za-z0-9_-]", "");
                    if (name.isEmpty()) { toast("Digite um nome."); return; }
                    File dir = new File(workspace, name);
                    if (dir.exists()) { toast("Já existe uma pasta com esse nome."); return; }
                    createAndroidTemplate(dir, name);
                    expandedDirs.add(dir.getAbsolutePath());
                    toast("Projeto criado: " + name);
                    openFile(new File(dir, "src/MainActivity.java"), true);
                    if (sidebarContainer != null) fillSidebar();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void createAndroidTemplate(File dir, String appName) {
        String pkg = "com.mk." + appName.toLowerCase().replaceAll("[^a-z0-9]", "");
        if (pkg.endsWith(".")) pkg += "app";
        writeText(new File(dir, "AndroidManifest.xml"),
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"\n"
                + "    package=\"" + pkg + "\">\n"
                + "    <uses-sdk android:minSdkVersion=\"26\" "
                + "android:targetSdkVersion=\"34\" />\n"
                + "    <application android:label=\"" + appName + "\"\n"
                + "        android:icon=\"@android:drawable/sym_def_app_icon\"\n"
                + "        android:theme=\"@android:style/Theme.Material.NoActionBar\">\n"
                + "        <activity android:name=\".MainActivity\" android:exported=\"true\">\n"
                + "            <intent-filter>\n"
                + "                <action android:name=\"android.intent.action.MAIN\" />\n"
                + "                <category android:name=\"android.intent.category.LAUNCHER\" />\n"
                + "            </intent-filter>\n"
                + "        </activity>\n"
                + "    </application>\n"
                + "</manifest>\n");
        writeText(new File(dir, "src/MainActivity.java"),
                "package " + pkg + ";\n\n"
                + "import android.app.Activity;\n"
                + "import android.graphics.Color;\n"
                + "import android.os.Bundle;\n"
                + "import android.view.Gravity;\n"
                + "import android.widget.Button;\n"
                + "import android.widget.LinearLayout;\n"
                + "import android.widget.TextView;\n\n"
                + "public class MainActivity extends Activity {\n"
                + "    private int cliques = 0;\n\n"
                + "    @Override protected void onCreate(Bundle saved) {\n"
                + "        super.onCreate(saved);\n"
                + "        instalarCrashLog();\n"
                + "        LinearLayout root = new LinearLayout(this);\n"
                + "        root.setOrientation(LinearLayout.VERTICAL);\n"
                + "        root.setGravity(Gravity.CENTER);\n"
                + "        root.setBackgroundColor(Color.parseColor(\"#1E1E1E\"));\n"
                + "        TextView titulo = new TextView(this);\n"
                + "        titulo.setText(\"" + appName + "\");\n"
                + "        titulo.setTextSize(28);\n"
                + "        titulo.setTextColor(Color.WHITE);\n"
                + "        titulo.setGravity(Gravity.CENTER);\n"
                + "        TextView contador = new TextView(this);\n"
                + "        contador.setText(\"Cliques: 0\");\n"
                + "        contador.setTextSize(18);\n"
                + "        contador.setTextColor(Color.parseColor(\"#9CDCFE\"));\n"
                + "        contador.setGravity(Gravity.CENTER);\n"
                + "        contador.setPadding(0, 48, 0, 48);\n"
                + "        Button botao = new Button(this);\n"
                + "        botao.setText(\"Clique aqui\");\n"
                + "        botao.setOnClickListener(v -> {\n"
                + "            cliques++;\n"
                + "            contador.setText(\"Cliques: \" + cliques);\n"
                + "        });\n"
                + "        root.addView(titulo);\n"
                + "        root.addView(contador);\n"
                + "        root.addView(botao);\n"
                + "        setContentView(root);\n"
                + "    }\n\n"
                + "    // Grava o erro num log que o Code Mobile MK le depois do crash.\n"
                + "    private void instalarCrashLog() {\n"
                + "        final Thread.UncaughtExceptionHandler anterior =\n"
                + "                Thread.getDefaultUncaughtExceptionHandler();\n"
                + "        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {\n"
                + "            try {\n"
                + "                java.io.File dir = new java.io.File(\n"
                + "                        android.os.Environment\n"
                + "                                .getExternalStoragePublicDirectory(\n"
                + "                                        android.os.Environment.DIRECTORY_DOCUMENTS),\n"
                + "                        \"CodeMobileMK\");\n"
                + "                dir.mkdirs();\n"
                + "                java.io.File log = new java.io.File(dir,\n"
                + "                        \"crash-\" + getPackageName() + \".log\");\n"
                + "                try (java.io.PrintWriter pw = new java.io.PrintWriter(\n"
                + "                        new java.io.FileWriter(log))) {\n"
                + "                    e.printStackTrace(pw);\n"
                + "                }\n"
                + "            } catch (Exception ignored) { }\n"
                + "            if (anterior != null) anterior.uncaughtException(t, e);\n"
                + "        });\n"
                + "    }\n"
                + "}\n");
        writeText(new File(dir, "res/values/strings.xml"),
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n"
                + "    <string name=\"app_name\">" + appName + "</string>\n"
                + "</resources>\n");
        writeText(new File(dir, "build-apk.sh"), manualBuildScript());
        writeText(new File(dir, "README.md"),
                "# " + appName + "\n\nProjeto Android mínimo (Java, sem AndroidX) "
                + "que compila no próprio celular.\n\n"
                + "No Code Mobile MK: painel BUILD > Compilar APK "
                + "(precisa do Termux configurado uma vez).\n\n"
                + "Edite `src/MainActivity.java` e compile de novo. "
                + "O APK sai como `app.apk` nesta pasta e copia para "
                + "`output/` do workspace.\n");
    }

    private String manualBuildScript() {
        return "#!/usr/bin/env bash\n"
                + "# Pipeline manual: aapt2 -> javac -> d8 -> zipalign -> apksigner\n"
                + "set -e\n"
                + "cd \"$(dirname \"$0\")\"\n"
                + "AAPT2=${AAPT2:-aapt2}\n"
                + "D8=${D8:-d8}\n"
                + "ZIPALIGN=${ZIPALIGN:-zipalign}\n"
                + "APKSIGNER=${APKSIGNER:-apksigner}\n"
                + "JAVAC=${JAVAC:-javac}\n"
                + "KEYTOOL=${KEYTOOL:-keytool}\n"
                + "ANDROID_JAR=${ANDROID_JAR:-$HOME/android.jar}\n"
                + "if [ ! -f \"$ANDROID_JAR\" ]; then\n"
                + "  echo \"android.jar não encontrado em $ANDROID_JAR\"\n"
                + "  echo \"Rode a configuração do Termux no Code Mobile MK.\"\n"
                + "  exit 1\n"
                + "fi\n"
                + "rm -rf build\n"
                + "mkdir -p build/gen build/classes build/dex\n"
                + "echo '[1/5] aapt2 compile/link'\n"
                + "\"$AAPT2\" compile --dir res -o build/res.zip\n"
                + "\"$AAPT2\" link -o build/unsigned.apk -I \"$ANDROID_JAR\" "
                + "--manifest AndroidManifest.xml build/res.zip --java build/gen\n"
                + "echo '[2/5] javac'\n"
                + "find src build/gen -name '*.java' > build/sources.txt\n"
                + "\"$JAVAC\" -encoding UTF-8 -source 17 -target 17 "
                + "-cp \"$ANDROID_JAR\" -d build/classes @build/sources.txt\n"
                + "echo '[3/5] d8'\n"
                + "\"$D8\" --lib \"$ANDROID_JAR\" --min-api 26 --output build/dex "
                + "$(find build/classes -name '*.class')\n"
                + "echo '[4/5] empacotar + zipalign'\n"
                + "(cd build/dex && zip -q ../unsigned.apk classes.dex)\n"
                + "\"$ZIPALIGN\" -f 4 build/unsigned.apk build/aligned.apk\n"
                + "echo '[5/5] assinar'\n"
                + "if [ ! -f debug.keystore ]; then\n"
                + "  \"$KEYTOOL\" -genkeypair -keystore debug.keystore "
                + "-storepass android -keypass android -alias androiddebugkey "
                + "-keyalg RSA -keysize 2048 -validity 10000 "
                + "-dname 'CN=Android Debug,O=Android,C=US'\n"
                + "fi\n"
                + "\"$APKSIGNER\" sign --ks debug.keystore --ks-pass pass:android "
                + "--key-pass pass:android --out app.apk build/aligned.apk\n"
                + "echo \"APK pronto: $(pwd)/app.apk\"\n";
    }

    private void generateWorkflow() {
        File project = findProjectRoot();
        File root = project != null ? project : workspace;
        File wf = new File(root, ".github/workflows/build-apk.yml");
        String yml = "name: Build APK\n"
                + "on:\n  workflow_dispatch:\n  push:\n    branches: [ main ]\n"
                + "jobs:\n  build:\n    runs-on: ubuntu-latest\n"
                + "    steps:\n"
                + "      - uses: actions/checkout@v4\n"
                + "      - uses: actions/setup-java@v4\n"
                + "        with:\n          distribution: temurin\n"
                + "          java-version: '17'\n"
                + "      - name: Compilar APK\n"
                + "        run: |\n"
                + "          if [ -f gradlew ]; then\n"
                + "            chmod +x gradlew\n"
                + "            ./gradlew assembleDebug --no-daemon\n"
                + "          elif [ -f build-apk.sh ]; then\n"
                + "            export ANDROID_JAR=$ANDROID_HOME/platforms/android-34/android.jar\n"
                + "            export PATH=$ANDROID_HOME/build-tools/34.0.0:$PATH\n"
                + "            bash build-apk.sh\n"
                + "          else\n"
                + "            echo 'Sem gradlew e sem build-apk.sh'; exit 1\n"
                + "          fi\n"
                + "      - uses: actions/upload-artifact@v4\n"
                + "        with:\n          name: apk\n"
                + "          path: '**/*.apk'\n";
        if (writeText(wf, yml)) {
            new AlertDialog.Builder(this).setTitle("Workflow GitHub criado")
                    .setMessage("Arquivo: " + relPath(wf) + "\n\n"
                            + "Para compilar na nuvem (projetos grandes):\n"
                            + "1. Suba o projeto para um repositório no GitHub "
                            + "(incluindo a pasta .github).\n"
                            + "2. No GitHub, aba Actions > Build APK > Run workflow.\n"
                            + "3. Quando terminar, baixe o artefato \"apk\" da "
                            + "execução e instale.\n\n"
                            + "Automatizar isso de dentro do app (token do "
                            + "GitHub) fica para a etapa 2.")
                    .setPositiveButton("Entendi", null).show();
            if (sidebarContainer != null) fillSidebar();
        } else {
            toast("Não consegui criar o workflow.");
        }
    }


    // ------------------------------------------------------- testar aplicativo
    private String targetPackage() {
        File project = findProjectRoot();
        if (project == null) return null;
        try {
            File manifest = new File(project, "AndroidManifest.xml");
            if (!manifest.exists()) {
                manifest = new File(project, "app/src/main/AndroidManifest.xml");
            }
            if (manifest.exists()) {
                String text = readText(manifest);
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("package\\s*=\\s*\"([^\"]+)\"").matcher(text);
                if (m.find()) return m.group(1);
            }
            for (String gradle : new String[]{"app/build.gradle", "build.gradle",
                    "app/build.gradle.kts"}) {
                File g = new File(project, gradle);
                if (g.exists()) {
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("applicationId\\s*[= ]\\s*[\"']([^\"']+)[\"']")
                            .matcher(readText(g));
                    if (m.find()) return m.group(1);
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    private View buildTestView() {
        ScrollView sv = new ScrollView(this);
        LinearLayout root = col();
        root.setPadding(dp(12), dp(8), dp(12), dp(16));
        String pkg = targetPackage();
        boolean a11y = TestAccessibilityService.instance != null;
        root.addView(tv("Testar aplicativo", 15, Color.WHITE, true));
        root.addView(tv("App-alvo: " + (pkg == null
                        ? "nenhum projeto detectado" : pkg)
                + "\nAcessibilidade: " + (a11y ? "ATIVA"
                        : "desligada — ative em Configurações > "
                                + "Testar aplicativos"),
                13, a11y ? GREEN : MUTED, false));
        TextView explain = tv(
                "Como funciona: com a acessibilidade ligada, o testador abre "
                + "SOMENTE o app que você compilou aqui, tira prints, le a tela "
                + "e toca nos botões dele para a IA conferir erros e corrigir.\n\n"
                + "O que ele NÃO faz: não age em outros apps (se outro app vier "
                + "para a frente, ele para), nunca toca em WhatsApp, banco, "
                + "Ajustes, instalador ou campos de senha/PIN, e não instala "
                + "nada sozinho (o toque em Instalar e sempre seu). Prints sao "
                + "temporários e apagados depois da análise; eles só saem do "
                + "celular para o provedor de IA que você configurou.\n\n"
                + "Sem acessibilidade: \"Testar com Shizuku\" faz o mesmo "
                + "teste (print, toque, log) com o Shizuku conectado, só "
                + "dentro do app-alvo. A rota \"Print sem acessibilidade\" só "
                + "enxerga a tela (você aprova a captura), mas não clica. "
                + "Para ativar: Configurações > Testar aplicativos.",
                12, MUTED, false);
        explain.setPadding(0, dp(8), 0, dp(8));
        root.addView(explain);

        root.addView(fullBtn("Testar com Shizuku (sem acessibilidade)", v -> {
            if (apiKey() == null) {
                toast("Configure a chave de IA em Configurações primeiro.");
                return;
            }
            if (!ShizukuBridge.connected(this)) {
                toast("Shizuku "
                        + ShizukuTools.stateLabel(
                                ShizukuBridge.state(this))
                        + ": Configurações > Shizuku.");
                return;
            }
            aiStopRequested = false;
            final int testGen = ++testGeneration;
            new Thread(() -> aiTestLoopShizuku(testGen)).start();
        }));
        root.addView(fullBtn("Testar com IA (abrir, prints, corrigir)", v -> {
            if (apiKey() == null) {
                toast("Configure a chave de IA em Configurações primeiro.");
                return;
            }
            aiStopRequested = false;
            final int testGen = ++testGeneration;
            new Thread(() -> aiTestLoop(testGen)).start();
        }));
        LinearLayout row1 = row();
        row1.addView(btn("Abrir app", v -> launchTargetApp()),
                new LinearLayout.LayoutParams(0, dp(48), 1));
        View g1 = new View(this);
        g1.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        row1.addView(g1);
        row1.addView(btn("Tirar print", v -> manualScreenshot()),
                new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(row1);
        LinearLayout row2 = row();
        row2.setPadding(0, dp(8), 0, 0);
        row2.addView(btn("Árvore da tela", v -> {
            TestAccessibilityService svc = TestAccessibilityService.instance;
            if (svc == null) { toast("Acessibilidade desligada: ative em Configurações > Testar aplicativos."); return; }
            String targetPkg = targetPackage();
            TestAccessibilityService.targetPackage = targetPkg;
            // Arvore so com guarda de proibido/frente: nao le
            // tela de outro app/proibido (fechamento 1.4.8).
            if (!accessibilityRouteAllowed(svc, targetPkg)) {
                showTextDialog("Árvore da tela",
                        "Bloqueado: app-alvo fora da frente ou "
                                + "app proibido na frente ("
                                + svc.foregroundPackage()
                                + "). Nada foi lido.");
                return;
            }
            showTextDialog("Árvore da tela", svc.uiTreeText());
        }), new LinearLayout.LayoutParams(0, dp(48), 1));
        View g2 = new View(this);
        g2.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        row2.addView(g2);
        row2.addView(btn("Voltar", v -> {
            TestAccessibilityService svc = TestAccessibilityService.instance;
            if (svc == null) { toast("Acessibilidade desligada: ative em Configurações > Testar aplicativos."); return; }
            String targetPkg = targetPackage();
            TestAccessibilityService.targetPackage = targetPkg;
            if (!accessibilityRouteAllowed(svc, targetPkg)) {
                toast("Recusado (app-alvo fora da frente ou proibido).");
                return;
            }
            toast(svc.pressBack() ? "Voltou." : "Recusado (app-alvo fora da frente).");
        }), new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(row2);

        LinearLayout tapRow = row();
        tapRow.setPadding(0, dp(8), 0, 0);
        EditText tapInput = settingsInput("Texto do botão para tocar", "");
        tapRow.addView(tapInput, new LinearLayout.LayoutParams(0, dp(48), 1));
        View g3 = new View(this);
        g3.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        tapRow.addView(g3);
        tapRow.addView(btn("Tocar", v -> {
            TestAccessibilityService svc = TestAccessibilityService.instance;
            if (svc == null) { toast("Acessibilidade desligada: ative em Configurações > Testar aplicativos."); return; }
            String targetPkg = targetPackage();
            TestAccessibilityService.targetPackage = targetPkg;
            if (!accessibilityRouteAllowed(svc, targetPkg)) {
                toast("Recusado (app-alvo fora da frente ou proibido).");
                return;
            }
            toast(svc.tapByText(tapInput.getText().toString().trim()));
        }));
        root.addView(tapRow);

        root.addView(tv("Prints e relatorio.md ficam salvos em "
                + "<projeto>/testes/<data-hora>/ (ultimas 5 execucoes).",
                12, MUTED, false));
        root.addView(fullBtn("Apagar prints de testes", v -> {
            File project = findProjectRoot();
            File base = new File(project != null ? project : workspace, "testes");
            if (base.exists() && deleteRecursive(base)) {
                currentTestRunDir = null;
                toast("Prints de testes apagados.");
            } else toast("Nenhum print para apagar.");
        }));
        root.addView(fullBtn("Print sem acessibilidade (só enxerga, não clica)",
                v -> mediaProjectionShot()));
        root.addView(fullBtn("Parar teste", v -> {
            aiStopRequested = true;
            testGeneration++;
            // Parar teste cancela a IA em andamento (rodada 2 G).
            AiEngine.cancelActive();
            toast("Parando o teste...");
        }));
        sv.addView(root);
        return sv;
    }

    private void showTextDialog(String title, String text) {
        ScrollView sv = new ScrollView(this);
        TextView t = tv(text, 12, TEXT, false);
        t.setTypeface(Typeface.MONOSPACE);
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        t.setTextIsSelectable(true);
        sv.addView(t);
        new AlertDialog.Builder(this).setTitle(title).setView(sv)
                .setPositiveButton("Fechar", null).show();
    }

    /**
     * Guarda da rota de teste por acessibilidade (fechamento
     * 1.4.8), ANTES de agir/ler a arvore, sem alterar o servico:
     * frente = alvo exato sem proibido exato, ou apelido do
     * Gemini com activity da tela do Gemini/assistente (lida
     * via Shizuku; sem Shizuku, apelido nao prova e bloqueia).
     */
    private boolean accessibilityRouteAllowed(
            TestAccessibilityService svc, String pkg) {
        if (svc == null || pkg == null) return false;
        if (ShizukuTools.forbiddenExactPackage(pkg)) {
            return false;
        }
        String fg = svc.foregroundPackage();
        String compPkg = null;
        String activity = null;
        boolean alias = ShizukuTools.GEMINI_PACKAGE.equals(pkg)
                && ShizukuTools.GEMINI_HOST_PACKAGE.equals(fg);
        if (alias && ShizukuBridge.connected(this)) {
            String[] comp = shizukuForegroundComponent(
                    () -> aiStopRequested);
            compPkg = comp[0];
            activity = comp[1];
        }
        // comp[0] tem que ser o host + activity certa (C).
        return ControlTools.accessibilityRouteAllowed(
                fg, compPkg, activity, pkg);
    }

    private boolean launchTargetApp() {
        String pkg = targetPackage();
        if (pkg == null) {
            toast("Nenhum projeto Android detectado.");
            return false;
        }
        if (ShizukuTools.forbiddenExactPackage(pkg)) {
            toast("Teste bloqueado: " + pkg + " e app proibido.");
            return false;
        }
        TestAccessibilityService.targetPackage = pkg;
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) {
            toast("App " + pkg + " não instalado. Compile e toque em Instalar.");
            return false;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        return true;
    }

    private File currentTestRunDir;

    private File testRunDir() {
        if (currentTestRunDir == null) {
            File project = findProjectRoot();
            File base = project != null ? project : workspace;
            String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",
                    java.util.Locale.US).format(new java.util.Date());
            currentTestRunDir = new File(base, "testes/" + stamp);
            currentTestRunDir.mkdirs();
        }
        return currentTestRunDir;
    }

    private File shotFile(String name) {
        return new File(testRunDir(), name);
    }

    /** Mantem so as ultimas 5 execucoes de teste do projeto. */
    private void cleanOldTestRuns() {
        File project = findProjectRoot();
        File base = new File(project != null ? project : workspace, "testes");
        File[] runs = base.listFiles(File::isDirectory);
        if (runs == null || runs.length <= 5) return;
        Arrays.sort(runs, (a, b) -> a.getName().compareTo(b.getName()));
        for (int i = 0; i < runs.length - 5; i++) deleteRecursive(runs[i]);
    }

    private File previousTestRunDir() {
        File project = findProjectRoot();
        File base = new File(project != null ? project : workspace, "testes");
        File[] runs = base.listFiles(File::isDirectory);
        if (runs == null || runs.length < 2) return null;
        Arrays.sort(runs, (a, b) -> a.getName().compareTo(b.getName()));
        return runs[runs.length - 2];
    }

    private void manualScreenshot() {
        TestAccessibilityService svc = TestAccessibilityService.instance;
        if (svc == null) { toast("Acessibilidade desligada: ative em Configurações > Testar aplicativos."); return; }
        String pkg = targetPackage();
        TestAccessibilityService.targetPackage = pkg;
        if (!accessibilityRouteAllowed(svc, pkg)) {
            toast("Print recusado (app-alvo fora da frente ou proibido).");
            return;
        }
        new Thread(() -> {
            File dest = shotFile("print-" + System.currentTimeMillis() + ".jpg");
            boolean ok = svc.screenshot(dest);
            ui.post(() -> toast(ok ? "Print salvo em testes/: " + dest.getName()
                    : "Print recusado (app-alvo fora da frente ou Android < 11)."));
        }).start();
    }

    private String readCrashLog() {
        String pkg = targetPackage();
        File[] candidates = {
                new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOCUMENTS),
                        "CodeMobileMK/crash-" + pkg + ".log"),
                new File(workspace, "crash.log")};
        for (File f : candidates) {
            try {
                if (f.exists() && f.length() > 0) {
                    String text = readText(f);
                    return tailOf(text, 3000);
                }
            } catch (Exception ignored) { }
        }
        return "";
    }

    private void testNotification(boolean show) {
        try {
            NotificationManager nm = (NotificationManager)
                    getSystemService(Context.NOTIFICATION_SERVICE);
            if (!show) { nm.cancel(8); return; }
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel("teste",
                        "Testar aplicativo", NotificationManager.IMPORTANCE_LOW));
            }
            Notification n = new Notification.Builder(this, "teste")
                    .setSmallIcon(R.drawable.ic_ai)
                    .setContentTitle("Testando aplicativo...")
                    .setContentText("Toque em Parar no painel TESTE para interromper.")
                    .setOngoing(true)
                    .build();
            nm.notify(8, n);
        } catch (Exception ignored) { }
    }

    /** Loop: abrir app -> print+árvore -> IA decide próximo passo -> relatório. */
    private void aiTestLoop(int testGen) {
        TestAccessibilityService svc = TestAccessibilityService.instance;
        String pkg = targetPackage();
        if (pkg == null) {
            pushChat("sistema", "Teste: nenhum projeto Android detectado.");
            return;
        }
        if (ShizukuTools.forbiddenExactPackage(pkg)) {
            pushChat("sistema", "Teste bloqueado: " + pkg
                    + " e app proibido (banco/WhatsApp/"
                    + "Configurações/instalador). Nada foi "
                    + "aberto, impresso ou lido.");
            return;
        }
        if (svc == null) {
            pushChat("sistema", "Teste: acessibilidade desligada — ative em "
                    + "Configurações > Testar aplicativos. Sem ela, use "
                    + "\"Print sem acessibilidade\" (só enxerga, não clica).");
            ui.post(() -> { panelVisible = true; panelTab = "teste"; buildUi(); });
            return;
        }
        TestAccessibilityService.targetPackage = pkg;
        currentTestRunDir = null;
        File runDir = testRunDir();
        List<String> shotPaths = new ArrayList<>();
        String[] rootCause = {""};
        testNotification(true);
        List<String> report = new ArrayList<>();
        String problem = null;
        try {
            pushChat("sistema", "Testando " + pkg + "... (Parar no painel TESTE)");
            if (!testStopped(testGen)) {
                ui.post(() -> {
                    if (!testStopped(testGen)
                            && !launchTargetApp()) {
                        pushChat("sistema", "Teste cancelado: app não instalado. "
                                + "Compile e toque em Instalar primeiro.");
                    }
                });
            }
            sleepUnlessStopped(2000, () -> testStopped(testGen));
            for (int step = 1; step <= 6; step++) {
                if (testStopped(testGen)) {
                    report.add("Etapa " + step + ": interrompido por você.");
                    break;
                }
                // Guarda antes de print/arvore: frente exata ou
                // apelido Gemini com activity certa, sem
                // proibido (fechamento 1.4.8). Servico intacto.
                if (!accessibilityRouteAllowed(svc, pkg)) {
                    String crash = readCrashLog();
                    problem = "O app saiu da frente ou app "
                            + "proibido na frente ("
                            + svc.foregroundPackage()
                            + "). Parei sem ler/tocar em nada."
                            + (crash.isEmpty() ? ""
                                    : " Crash log:\n" + crash);
                    report.add("Etapa " + step
                            + ": FALHOU - fora da frente/proibido.");
                    break;
                }
                File shot = shotFile("print-" + step + ".jpg");
                boolean hasShot = !testStopped(testGen)
                        && svc.screenshot(shot);
                if (hasShot) shotPaths.add(shot.getAbsolutePath());
                String tree = accessibilityRouteAllowed(svc, pkg)
                        ? svc.uiTreeText()
                        : "(árvore bloqueada: alvo fora da "
                                + "frente ou proibido)";
                String analysis = analyzeScreen(shot, hasShot, tree, step, testGen);
                JSONObject decision = parseDecision(analysis);
                String observation = decision.optString("observation",
                        tailOf(analysis, 300));
                String action = decision.optString("action", "done");
                String issue = decision.optString("problem", "");
                String cause = decision.optString("root_cause", "");
                boolean hypothesis = decision.optBoolean("hypothesis", false);
                if (!cause.isEmpty() && !"null".equals(cause)) {
                    rootCause[0] = (hypothesis ? "(hipótese) " : "") + cause;
                }
                report.add("Etapa " + step + ": " + observation);
                if (!testStopped(testGen)) {
                    pushChat("sistema", "Teste etapa " + step
                            + ": " + observation);
                }
                if (!issue.isEmpty() && !"null".equals(issue)) {
                    problem = issue;
                    report.add("Problema: " + issue);
                    break;
                }
                if ("done".equals(action)) break;
                // Parar durante a analise da IA impede a acao;
                // guarda de frente/proibido reconferida aqui.
                if (testStopped(testGen)) {
                    report.add("Etapa " + step
                            + ": interrompido por você antes de "
                            + "agir. Nada foi tocado.");
                    break;
                }
                if (!accessibilityRouteAllowed(svc, pkg)) {
                    problem = "Parei antes de agir: app-alvo "
                            + "fora da frente ou proibido na "
                            + "frente (" + svc.foregroundPackage()
                            + "). Nada foi tocado.";
                    report.add("Etapa " + step
                            + ": parada de segurança.");
                    break;
                }
                String result;
                switch (action) {
                    case "tap_text":
                        result = svc.tapByText(decision.optString("text"));
                        break;
                    case "type":
                        result = svc.typeText(decision.optString("text"));
                        break;
                    case "swipe_up":
                        result = svc.swipeUp() ? "Rolou a tela." : "Rolagem recusada.";
                        break;
                    case "back":
                        result = svc.pressBack() ? "Voltou." : "Voltar recusado.";
                        break;
                    default:
                        result = "Ação desconhecida: " + action;
                }
                report.add("  -> " + action + ": " + result);
                sleepUnlessStopped(1500,
                        () -> testStopped(testGen));
            }
        } catch (Exception e) {
            problem = "Erro no teste: " + e.getMessage();
        } finally {
            testNotification(false);
            // Efeitos finais so da geracao atual (rodada 2 G):
            // loop velho nao volta pra IDE nem posta relatorio.
            if (!testStopped(testGen)) {
                Intent back = new Intent(this, MainActivity.class);
                back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(back);
            }
        }
        if (testStopped(testGen)) return;
        StringBuilder card = new StringBuilder();
        card.append(problem == null ? "TESTE PASSOU\n" : "TESTE FALHOU\n");
        for (String line : report) card.append(line).append('\n');
        if (!rootCause[0].isEmpty()) {
            card.append("\nPor que isso acontece: ").append(rootCause[0])
                    .append('\n');
        }
        File runDirFinal = currentTestRunDir;
        if (runDirFinal != null) {
            card.append("Prints e relatório salvos em ")
                    .append(relPath(runDirFinal)).append("/\n");
            writeText(new File(runDirFinal, "relatorio.md"),
                    "# Relatório de teste\n\n" + card
                            + "\n## Etapas\n" + String.join("\n", report)
                            + (rootCause[0].isEmpty() ? ""
                                    : "\n\n## Causa raiz\n" + rootCause[0])
                            + "\n");
        }
        cleanOldTestRuns();
        // Antes/depois: último print da execução anterior + prints desta.
        List<String> thumbs = new ArrayList<>();
        File prev = previousTestRunDir();
        if (prev != null) {
            File[] prevShots = prev.listFiles((d, n) -> n.endsWith(".jpg"));
            if (prevShots != null && prevShots.length > 0) {
                Arrays.sort(prevShots);
                thumbs.add("ANTES|" + prevShots[prevShots.length - 1]
                        .getAbsolutePath());
            }
        }
        for (String sp : shotPaths) thumbs.add("DEPOIS|" + sp);
        chatDisplay.add(new String[]{"testreport",
                card.toString().trim() + "\n@@THUMBS@@" + String.join(";", thumbs)});
        saveSession();
        ui.post(this::renderChat);
        if (problem != null && !testStopped(testGen)) {
            String crash = readCrashLog();
            sendAi("O teste do aplicativo encontrou um problema:\n" + problem
                    + (rootCause[0].isEmpty() ? ""
                            : "\n\nCausa raiz identificada: " + rootCause[0]
                                    + "\nConfirme a causa no código antes de "
                                    + "corrigir; se for hipótese, teste a "
                                    + "hipótese primeiro.")
                    + (crash.isEmpty() ? "" : "\n\nCrash log:\n" + crash)
                    + "\n\nRelatório do teste:\n" + String.join("\n", report)
                    + "\n\nCorrija o código do projeto e compile de novo com "
                    + "compile_apk. Depois eu toco em Instalar e em Testar "
                    + "com IA de novo.", "agente");
        }
    }

    /** Centro do botao com esse texto na arvore uiautomator, ou null. */
    private int[] shizukuTapPoint(String xml, String text) {
        if (xml == null || text == null || text.trim().isEmpty()) return null;
        String bounds = "[^>]*bounds=\"\\[(\\d+),(\\d+)\\]"
                + "\\[(\\d+),(\\d+)\\]\"";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "text=\"" + java.util.regex.Pattern.quote(text.trim())
                        + "\"" + bounds).matcher(xml);
        if (!m.find()) {
            m = java.util.regex.Pattern.compile(
                    "text=\"[^\"]*"
                            + java.util.regex.Pattern.quote(text.trim())
                            + "[^\"]*\"" + bounds).matcher(xml);
            if (!m.find()) return null;
        }
        int x = (Integer.parseInt(m.group(1))
                + Integer.parseInt(m.group(3))) / 2;
        int y = (Integer.parseInt(m.group(2))
                + Integer.parseInt(m.group(4))) / 2;
        return new int[]{x, y};
    }

    /** Print via Shizuku convertido pra jpg no historico de testes. */
    private boolean shizukuScreenshot(File destJpg, int testGen) {
        if (testStopped(testGen)) return false;
        File png = new File(destJpg.getParentFile(),
                destJpg.getName().replace(".jpg", ".png"));
        ShizukuBridge.Result r = ShizukuBridge.exec(
                ShizukuTools.screenshotCmd(png.getAbsolutePath()), 30,
                () -> testStopped(testGen));
        if (r.exitCode != 0 || !png.exists() || png.length() == 0) {
            return false;
        }
        try {
            android.graphics.Bitmap bmp =
                    android.graphics.BitmapFactory.decodeFile(
                            png.getAbsolutePath());
            if (bmp == null) return false;
            try (FileOutputStream out = new FileOutputStream(destJpg)) {
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG,
                        80, out);
            }
            bmp.recycle();
            png.delete();
            return destJpg.exists() && destJpg.length() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Testador via Shizuku (1.3.7), alternativa a acessibilidade
     * (que continua intacta): abre SO o app-alvo, print + arvore,
     * IA decide, toca/digita/volta. Saiu do alvo ou app proibido
     * na frente: para e avisa. Parar no painel TESTE.
     */
    private void aiTestLoopShizuku(int testGen) {
        String pkg = targetPackage();
        if (pkg == null) {
            pushChat("sistema", "Teste Shizuku: nenhum projeto Android "
                    + "detectado.");
            return;
        }
        if (ShizukuTools.forbiddenPackage(pkg)) {
            pushChat("sistema", "Teste Shizuku bloqueado: " + pkg
                    + " e app proibido (WhatsApp/banco/"
                    + "Configurações/instalador). Nada foi aberto.");
            return;
        }
        if (!ShizukuBridge.connected(this)) {
            pushChat("sistema", "Teste Shizuku: " + shizukuNotReady("teste"));
            return;
        }
        currentTestRunDir = null;
        File runDir = testRunDir();
        List<String> shotPaths = new ArrayList<>();
        String[] rootCause = {""};
        testNotification(true);
        List<String> report = new ArrayList<>();
        String problem = null;
        try {
            pushChat("sistema", "Testando " + pkg
                    + " via Shizuku... (Parar no painel TESTE)");
            ShizukuBridge.Result launch = ShizukuBridge.exec(
                    ShizukuTools.launchCmd(pkg), 30,
                    () -> testStopped(testGen));
            recordAction("shizuku", "shizuku_launch " + pkg,
                    launch.describe("launch"));
            // 1.4.8: mesma janela segura do controle — frente
            // null logo apos abrir o alvo nao para o teste.
            long launchedAtMs = launch.exitCode == 0
                    ? System.currentTimeMillis() : 0;
            sleepUnlessStopped(2000, () -> testStopped(testGen));
            for (int step = 1; step <= 6; step++) {
                if (testStopped(testGen)) {
                    report.add("Etapa " + step + ": interrompido por você.");
                    break;
                }
                boolean windowValid = launchedAtMs > 0
                        && System.currentTimeMillis() - launchedAtMs
                                <= ShizukuTools
                                        .RECENT_TARGET_TRUST_MS;
                String[] comp = shizukuForegroundSettled(windowValid,
                        () -> testStopped(testGen));
                String fg = comp[0];
                if (testStopped(testGen)) {
                    report.add("Etapa " + step
                            + ": interrompido por você.");
                    break;
                }
                if (!ShizukuTools.canActWithRecentLaunch(fg, comp[1],
                        pkg, pkg, launchedAtMs,
                        System.currentTimeMillis())) {
                    String crash = readCrashLog();
                    ShizukuBridge.Result log = ShizukuBridge.exec(
                            ShizukuTools.logcatCmd(pkg, 120), 30,
                            () -> testStopped(testGen));
                    problem = "O app saiu da frente (frente: "
                            + (fg == null ? "desconhecido" : fg)
                            + "). Parei sem tocar em nada."
                            + (crash.isEmpty() ? ""
                                    : "\nCrash log:\n" + crash)
                            + "\nLog do app:\n" + tailOf(log.output, 2000);
                    report.add("Etapa " + step
                            + ": FALHOU - app fora da frente.");
                    break;
                }
                File shot = shotFile("print-" + step + ".jpg");
                boolean hasShot = shizukuScreenshot(shot, testGen);
                if (hasShot) shotPaths.add(shot.getAbsolutePath());
                File dump = new File(runDir, "ui-" + step + ".xml");
                ShizukuBridge.Result dumpR = ShizukuBridge.exec(
                        ShizukuTools.uiDumpCmd(
                                "/sdcard/codemobile-ui.xml"),
                        30, () -> testStopped(testGen));
                String tree = ShizukuTools.summarizeUiDump(
                        dumpR.output, 60);
                try { writeText(dump, dumpR.output); }
                catch (Exception ignored) { }
                String analysis = analyzeScreen(shot, hasShot, tree, step, testGen);
                JSONObject decision = parseDecision(analysis);
                String observation = decision.optString("observation",
                        tailOf(analysis, 300));
                String action = decision.optString("action", "done");
                String issue = decision.optString("problem", "");
                String cause = decision.optString("root_cause", "");
                boolean hypothesis = decision.optBoolean("hypothesis", false);
                if (!cause.isEmpty() && !"null".equals(cause)) {
                    rootCause[0] = (hypothesis ? "(hipótese) " : "") + cause;
                }
                report.add("Etapa " + step + ": " + observation);
                if (!testStopped(testGen)) {
                    pushChat("sistema", "Teste Shizuku etapa "
                            + step + ": " + observation);
                }
                if (!issue.isEmpty() && !"null".equals(issue)) {
                    problem = issue;
                    report.add("Problema: " + issue);
                    break;
                }
                if ("done".equals(action)) break;
                String cmd = null;
                switch (action) {
                    case "tap_text": {
                        int[] pt = shizukuTapPoint(dumpR.output,
                                decision.optString("text"));
                        if (pt == null) {
                            report.add("  -> tap_text: botão não achado: "
                                    + decision.optString("text"));
                            continue;
                        }
                        cmd = ShizukuTools.tapCmd(pt[0], pt[1]);
                        break;
                    }
                    case "type": {
                        String text = decision.optString("text");
                        String low = text.toLowerCase(
                                java.util.Locale.US);
                        // Frente ANTES do dump de senha (F): a
                        // analise da IA demora e outro app pode
                        // ter vindo pra frente; dump le a tela
                        // de quem esta na frente. Reconferencia
                        // depois do dump ja existe abaixo.
                        boolean windowValidPre =
                                launchedAtMs > 0
                                && System.currentTimeMillis()
                                        - launchedAtMs
                                        <= ShizukuTools
                                                .RECENT_TARGET_TRUST_MS;
                        String[] compPre =
                                shizukuForegroundSettled(
                                        windowValidPre,
                                        () -> testStopped(testGen));
                        if (testStopped(testGen)
                                || !ShizukuTools
                                        .canActWithRecentLaunch(
                                                compPre[0],
                                                compPre[1], pkg,
                                                pkg, launchedAtMs,
                                                System
                                                        .currentTimeMillis())) {
                            report.add("  -> type: bloqueado "
                                    + "(alvo fora da frente "
                                    + "antes do dump).");
                            continue;
                        }
                        // Dump fresco: o da etapa pode ter
                        // envelhecido durante a analise da IA.
                        ShizukuBridge.Result fresh =
                                ShizukuBridge.exec(
                                        ShizukuTools.uiDumpCmd(
                                                "/sdcard/"
                                                + "codemobile-ui.xml"),
                                        30, () -> testStopped(testGen));
                        String freshXml = fresh.output != null
                                && fresh.output.contains("<node")
                                ? fresh.output : dumpR.output;
                        if (low.contains("senha")
                                || low.contains("password")
                                || ShizukuTools.focusedPasswordField(
                                        freshXml)) {
                            report.add("  -> type: bloqueado "
                                    + "(campo de senha).");
                            continue;
                        }
                        cmd = ShizukuTools.typeCmd(text);
                        break;
                    }
                    case "swipe_up":
                        cmd = ShizukuTools.swipeCmd(540, 1800, 540, 700,
                                300);
                        break;
                    case "back":
                        cmd = ShizukuTools.keyCmd("back");
                        break;
                    default:
                        report.add("  -> ação desconhecida: " + action);
                        continue;
                }
                // Reconferir frente (com activity) + janela +
                // Parar imediatamente antes do exec do toque.
                boolean windowValid2 = launchedAtMs > 0
                        && System.currentTimeMillis() - launchedAtMs
                                <= ShizukuTools
                                        .RECENT_TARGET_TRUST_MS;
                String[] comp2 = shizukuForegroundSettled(
                        windowValid2, () -> testStopped(testGen));
                if (testStopped(testGen)) {
                    report.add("Etapa " + step
                            + ": interrompido por você antes de "
                            + "tocar. Nada foi tocado.");
                    break;
                }
                if (!ShizukuTools.canActWithRecentLaunch(comp2[0],
                        comp2[1], pkg, pkg, launchedAtMs,
                        System.currentTimeMillis())) {
                    problem = "Parei antes de tocar: app-alvo fora da "
                            + "frente (" + comp2[0] + ").";
                    report.add("Etapa " + step
                            + ": parada de segurança.");
                    break;
                }
                if (testStopped(testGen)) {
                    report.add("Etapa " + step
                            + ": interrompido por você antes de "
                            + "tocar. Nada foi tocado.");
                    break;
                }
                ShizukuBridge.Result r = ShizukuBridge.exec(cmd, 30,
                        () -> testStopped(testGen));
                recordAction("shizuku", "teste " + action,
                        r.describe(cmd));
                report.add("  -> " + action + ": código " + r.exitCode);
                sleepUnlessStopped(1500,
                        () -> testStopped(testGen));
            }
        } catch (Exception e) {
            problem = "Erro no teste Shizuku: " + e.getMessage();
        } finally {
            testNotification(false);
            if (!testStopped(testGen)) {
                Intent back = new Intent(this, MainActivity.class);
                back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(back);
            }
        }
        if (testStopped(testGen)) return;
        StringBuilder card = new StringBuilder();
        card.append(problem == null ? "TESTE SHIZUKU PASSOU\n"
                : "TESTE SHIZUKU FALHOU\n");
        for (String line : report) card.append(line).append('\n');
        if (!rootCause[0].isEmpty()) {
            card.append("\nPor que isso acontece: ").append(rootCause[0])
                    .append('\n');
        }
        File runDirFinal = currentTestRunDir;
        if (runDirFinal != null) {
            card.append("Prints e relatório salvos em ")
                    .append(relPath(runDirFinal)).append("/\n");
            writeText(new File(runDirFinal, "relatorio.md"),
                    "# Relatório de teste (Shizuku)\n\n" + card
                            + "\n## Etapas\n" + String.join("\n", report)
                            + (rootCause[0].isEmpty() ? ""
                                    : "\n\n## Causa raiz\n" + rootCause[0])
                            + "\n");
        }
        cleanOldTestRuns();
        List<String> thumbs = new ArrayList<>();
        File prev = previousTestRunDir();
        if (prev != null) {
            File[] prevShots = prev.listFiles((d, n) -> n.endsWith(".jpg"));
            if (prevShots != null && prevShots.length > 0) {
                Arrays.sort(prevShots);
                thumbs.add("ANTES|" + prevShots[prevShots.length - 1]
                        .getAbsolutePath());
            }
        }
        for (String sp : shotPaths) thumbs.add("DEPOIS|" + sp);
        chatDisplay.add(new String[]{"testreport",
                card.toString().trim() + "\n@@THUMBS@@"
                        + String.join(";", thumbs)});
        saveSession();
        ui.post(this::renderChat);
        if (problem != null && !testStopped(testGen)) {
            sendAi("O teste do aplicativo via Shizuku encontrou um "
                    + "problema:\n" + problem
                    + (rootCause[0].isEmpty() ? ""
                            : "\n\nCausa raiz identificada: " + rootCause[0]
                                    + "\nConfirme a causa no código antes "
                                    + "de corrigir.")
                    + "\n\nRelatório do teste:\n"
                    + String.join("\n", report)
                    + "\n\nCorrija o código do projeto e compile de "
                    + "novo com compile_apk.", "agente");
        }
    }

    private String analyzeScreen(File shot, boolean hasShot,
            String tree, int step, int testGen)
            throws Exception {
        if (testGen >= 0 && testStopped(testGen)) {
            return "{\"observation\":\"interrompido\","
                    + "\"problem\":\"\",\"action\":\"done\"}";
        }
        String system = "Você testa um aplicativo Android recém-compilado e "
                + "descobre a CAUSA RAIZ dos problemas. Cruze o print, a árvore "
                + "de UI, o crash log e o código-fonte fornecidos. Procure: "
                + "crash, tela em branco, layout quebrado, texto cortado, "
                + "botão que não responde. Explique POR QUE acontece (ex.: "
                + "\"botão Salvar não responde porque o clique chama método "
                + "que lança NullPointer na linha X\"). Se não tiver certeza, "
                + "marque hypothesis=true e diga o que testaria a seguir - "
                + "nunca invente certeza. Responda SOMENTE um JSON: "
                + "{\"observation\":\"o que você vê\",\"problem\":\"\" ou o "
                + "problema\",\"root_cause\":\"por que acontece, citando "
                + "arquivo/linha se souber\",\"hypothesis\":false,"
                + "\"action\":\"tap_text|type|swipe_up|back|done\","
                + "\"text\":\"texto do botão ou texto para digitar\"}. "
                + "Teste as telas principais: toque nos botões principais um "
                + "por vez; quando já tiver visto o essencial, action=done. "
                + "Nunca toque em sair/excluir/comprar."
                        + skillsPromptBlock("testar aplicativo android erro crash tela");
        String crash = readCrashLog();
        String prompt = "Etapa " + step + " do teste. Árvore da tela:\n" + tree
                + (crash.isEmpty() ? "" : "\n\nCrash log:\n" + crash)
                + "\n\nCódigo principal do projeto:\n" + mainSourceForTest();
        if (hasShot && shot.exists()) {
            try {
                byte[] jpeg;
                try (InputStream in = new FileInputStream(shot)) {
                    jpeg = readAll(in);
                }
                AiEngine.resetUsage();
                String vision = AiEngine.chatVision(
                        currentProvider(),
                        currentBaseUrl(),
                        currentModel(),
                        apiKey(), system, prompt, jpeg);
                recordUsage(system.length() + prompt.length() + vision.length());
                return vision;
            } catch (Exception e) {
                if (testGen >= 0 && testStopped(testGen)) {
                    // Parar cancelou a IA: nao cai pra outra
                    // chamada de IA na geracao velha.
                    return "{\"observation\":\"interrompido\","
                            + "\"problem\":\"\","
                            + "\"action\":\"done\"}";
                }
                // Modelo sem visão: cai para árvore de UI em texto.
                prompt += "\n(Print indisponível para o modelo: " + e.getMessage() + ")";
            }
        }
        AiEngine.resetUsage();
        String textReply = AiEngine.chat(
                currentProvider(),
                currentBaseUrl(),
                currentModel(),
                apiKey(), system,
                Collections.singletonList(new String[]{"user", prompt}));
        recordUsage(system.length() + prompt.length() + textReply.length());
        return textReply;
    }

    private String mainSourceForTest() {
        File project = findProjectRoot();
        if (project == null) return "(sem projeto)";
        String[] candidates = {"src/MainActivity.java",
                "app/src/main/java/MainActivity.java"};
        for (String c : candidates) {
            File f = new File(project, c);
            try {
                if (f.exists()) {
                    String text = readText(f);
                    return c + ":\n" + (text.length() > 6000
                            ? text.substring(0, 6000) + "\n... (truncado)" : text);
                }
            } catch (Exception ignored) { }
        }
        List<String> files = new ArrayList<>();
        collectFiles(project, files);
        return "Arquivos: " + String.join(", ", files);
    }

    private JSONObject parseDecision(String analysis) {
        try {
            int brace = analysis.indexOf('{');
            if (brace >= 0) {
                int end = ToolParser.balancedEnd(analysis, brace);
                if (end > brace) {
                    return new JSONObject(analysis.substring(brace, end + 1));
                }
            }
        } catch (Exception ignored) { }
        JSONObject fallback = new JSONObject();
        try {
            fallback.put("observation", tailOf(analysis, 300));
            fallback.put("action", "done");
            fallback.put("problem", "");
        } catch (Exception ignored) { }
        return fallback;
    }

    // Rota sem acessibilidade: MediaProjection (só enxerga, não clica)
    private static final int REQ_PROJECTION = 43;

    private void mediaProjectionShot() {
        if (targetPackage() == null) {
            toast("Nenhum projeto Android detectado.");
            return;
        }
        if (ShizukuTools.forbiddenExactPackage(
                targetPackage())) {
            toast("Print bloqueado: alvo e app proibido.");
            return;
        }
        android.media.projection.MediaProjectionManager mpm =
                (android.media.projection.MediaProjectionManager)
                        getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        try {
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION);
            toast("Aprove a captura, o app vai abrir e tirar um print.");
        } catch (Exception e) {
            toast("Captura não disponível: " + e.getMessage());
        }
    }

    private void onProjectionResult(int resultCode, Intent data) {
        android.media.projection.MediaProjectionManager mpm =
                (android.media.projection.MediaProjectionManager)
                        getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        android.media.projection.MediaProjection projection =
                mpm.getMediaProjection(resultCode, data);
        if (projection == null) {
            toast("Captura recusada.");
            return;
        }
        if (!launchTargetApp()) {
            // Alvo proibido/nao instalado: nao captura a tela
            // de outro app no lugar.
            projection.stop();
            return;
        }
        new Thread(() -> {
            try {
                Thread.sleep(2000);
                android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
                android.media.ImageReader reader = android.media.ImageReader
                        .newInstance(dm.widthPixels, dm.heightPixels,
                                android.graphics.PixelFormat.RGBA_8888, 2);
                android.hardware.display.VirtualDisplay vd =
                        projection.createVirtualDisplay("teste",
                                dm.widthPixels, dm.heightPixels, dm.densityDpi,
                                android.hardware.display.DisplayManager
                                        .VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                                reader.getSurface(), null, null);
                Thread.sleep(800);
                android.media.Image image = reader.acquireLatestImage();
                File dest = shotFile("projecao-" + System.currentTimeMillis() + ".jpg");
                boolean ok = false;
                if (image != null) {
                    android.media.Image.Plane plane = image.getPlanes()[0];
                    java.nio.ByteBuffer buffer = plane.getBuffer();
                    int pixelStride = plane.getPixelStride();
                    int rowStride = plane.getRowStride();
                    int rowPadding = rowStride - pixelStride * dm.widthPixels;
                    android.graphics.Bitmap bmp = android.graphics.Bitmap
                            .createBitmap(dm.widthPixels + rowPadding / pixelStride,
                                    dm.heightPixels,
                                    android.graphics.Bitmap.Config.ARGB_8888);
                    bmp.copyPixelsFromBuffer(buffer);
                    android.graphics.Bitmap cropped = android.graphics.Bitmap
                            .createBitmap(bmp, 0, 0, dm.widthPixels, dm.heightPixels);
                    int w = 720;
                    int h = Math.max(1, cropped.getHeight() * w / cropped.getWidth());
                    android.graphics.Bitmap small = android.graphics.Bitmap
                            .createScaledBitmap(cropped, w, h, true);
                    try (FileOutputStream out = new FileOutputStream(dest)) {
                        small.compress(android.graphics.Bitmap.CompressFormat.JPEG,
                                80, out);
                    }
                    ok = dest.exists();
                    image.close();
                }
                vd.release();
                reader.close();
                projection.stop();
                Intent back = new Intent(this, MainActivity.class);
                back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(back);
                if (ok && apiKey() != null) {
                    String analysis = analyzeScreen(dest, true,
                            "(sem árvore de UI: rota sem acessibilidade)", 1, -1);
                    pushChat("sistema", "Print sem acessibilidade analisado "
                            + "(só enxerga, não clica):\n"
                            + parseDecision(analysis).optString("observation",
                                    tailOf(analysis, 400)));
                } else {
                    final boolean okFinal = ok;
                    ui.post(() -> toast(okFinal ? "Print salvo: " + dest.getAbsolutePath()
                            : "Não consegui capturar a tela."));
                }
            } catch (Exception e) {
                pushChat("sistema", "Print sem acessibilidade falhou: "
                        + e.getMessage());
            }
        }).start();
    }
}
