package com.mk.codemobile;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

/**
 * Ponte com o Shizuku (1.3.7): estado, permissao e shell com uid do
 * shell (2000) via binder oficial. Sem Shizuku instalado/rodando,
 * tudo responde estado honesto e nada quebra.
 */
public final class ShizukuBridge {

    public static final String MANAGER_PKG = "moe.shizuku.privileged.api";
    public static final int REQ_PERMISSION = 1001;

    private ShizukuBridge() { }

    public static boolean installed(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(MANAGER_PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean binderAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean permissionGranted() {
        try {
            return binderAlive()
                    && Shizuku.checkSelfPermission()
                            == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static ShizukuTools.State state(Context ctx) {
        return ShizukuTools.state(installed(ctx), binderAlive(),
                permissionGranted());
    }

    public static boolean connected(Context ctx) {
        return state(ctx) == ShizukuTools.State.CONNECTED;
    }

    public static void requestPermission() {
        try {
            Shizuku.requestPermission(REQ_PERMISSION);
        } catch (Throwable ignored) { }
    }

    public static String uidLabel() {
        try {
            int uid = Shizuku.getUid();
            return uid == 0 ? "root (0)" : "shell (" + uid + ")";
        } catch (Throwable t) {
            return "?";
        }
    }

    public static final class Result {
        public final int exitCode;
        public final String output;
        public final boolean timedOut;
        public final boolean cancelled;

        Result(int exitCode, String output, boolean timedOut,
               boolean cancelled) {
            this.exitCode = exitCode;
            this.output = output;
            this.timedOut = timedOut;
            this.cancelled = cancelled;
        }

        public String describe(String cmd) {
            StringBuilder sb = new StringBuilder();
            sb.append("$ ").append(cmd).append('\n');
            if (!output.isEmpty()) sb.append(output);
            if (!output.endsWith("\n") && !output.isEmpty()) sb.append('\n');
            if (cancelled) sb.append("[cancelado]\n");
            else if (timedOut) sb.append("[tempo esgotado]\n");
            sb.append("código de saída: ").append(exitCode);
            return sb.toString();
        }
    }

    /**
     * Roda comando shell via Shizuku, capturando stdout+stderr.
     * Bloqueia a thread chamadora ate terminar/timeout/cancelar.
     */
    public static Result exec(String cmd, int timeoutSec,
                              BooleanSupplier cancelled) {
        // Cancelado antes de comecar: nem cria o processo
        // (fecha o residuo entre a trava final e o exec).
        if (cancelled != null && cancelled.getAsBoolean()) {
            return new Result(-1, "[cancelado]\n", false, true);
        }
        if (!binderAlive()) {
            return new Result(-1,
                    "Shizuku não está rodando. Abra o Shizuku, toque "
                            + "em Iniciar e tente de novo.\n",
                    false, false);
        }
        if (!permissionGranted()) {
            return new Result(-1,
                    "Shizuku rodando, mas sem permissão para o Code "
                            + "Mobile MK. Configurações > Shizuku > "
                            + "Pedir permissão.\n",
                    false, false);
        }
        IRemoteProcess proc = null;
        try {
            if (cancelled != null && cancelled.getAsBoolean()) {
                return new Result(-1, "[cancelado]\n", false,
                        true);
            }
            IShizukuService svc = IShizukuService.Stub.asInterface(
                    Shizuku.getBinder());
            proc = svc.newProcess(new String[]{"sh", "-c", cmd},
                    null, null);
            final IRemoteProcess p = proc;
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            Thread outT = drain(p.getInputStream(), buf);
            Thread errT = drain(p.getErrorStream(), buf);
            outT.start();
            errT.start();
            try {
                p.getOutputStream().close();
            } catch (Throwable ignored) { }
            long deadline = System.currentTimeMillis()
                    + Math.max(5, timeoutSec) * 1000L;
            boolean timedOut = false;
            boolean wasCancelled = false;
            while (true) {
                if (p.waitForTimeout(300, TimeUnit.MILLISECONDS.name())) {
                    break;
                }
                if (cancelled != null && cancelled.getAsBoolean()) {
                    wasCancelled = true;
                    p.destroy();
                    break;
                }
                if (System.currentTimeMillis() > deadline) {
                    timedOut = true;
                    p.destroy();
                    break;
                }
            }
            int exit;
            try {
                exit = p.exitValue();
            } catch (Throwable t) {
                exit = timedOut || wasCancelled ? -1 : 0;
            }
            outT.join(1000);
            errT.join(1000);
            String out = new String(buf.toByteArray(),
                    StandardCharsets.UTF_8);
            if (out.length() > 200_000) {
                out = out.substring(0, 200_000) + "\n... (truncado)\n";
            }
            return new Result(exit, out, timedOut, wasCancelled);
        } catch (Throwable t) {
            try {
                if (proc != null) proc.destroy();
            } catch (Throwable ignored) { }
            return new Result(-1,
                    "Falha no Shizuku: " + t.getMessage() + "\n",
                    false, false);
        }
    }

    private static Thread drain(ParcelFileDescriptor pfd,
                                ByteArrayOutputStream buf) {
        return new Thread(() -> {
            try (InputStream in =
                         new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) > 0) {
                    synchronized (buf) {
                        if (buf.size() < 220_000) buf.write(chunk, 0, n);
                    }
                }
            } catch (Throwable ignored) { }
        });
    }
}
