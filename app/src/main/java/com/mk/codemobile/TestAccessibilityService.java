package com.mk.codemobile;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Servico de acessibilidade EXCLUSIVO para testar o aplicativo que o MK
 * compilou neste projeto. Escopo fechado:
 * - so age dentro do pacote-alvo (targetPackage); outro app na frente = recusa;
 * - nunca toca em campos de senha/PIN;
 * - nao e controle geral do celular: sem comandos para outros apps.
 * O MK ativa manualmente em Ajustes > Acessibilidade.
 */
public class TestAccessibilityService extends AccessibilityService {
    public static volatile TestAccessibilityService instance;
    public static volatile String targetPackage;

    @Override protected void onServiceConnected() {
        instance = this;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { }

    @Override public boolean onUnbind(android.content.Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    public String foregroundPackage() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;
        CharSequence pkg = root.getPackageName();
        return pkg == null ? null : pkg.toString();
    }

    /**
     * Verdadeiro somente se o app testado esta na frente
     * (1.4.7: igualdade + apelido estreito do Gemini). NAO usa
     * a lista de proibidos do Shizuku: ela casa por substring
     * ("inter", "banco"...) e bloquearia app legitimo do MK
     * como com.mk.interativo no teste por acessibilidade.
     */
    public boolean targetInForeground() {
        return ShizukuTools.foregroundMatchesTarget(
                foregroundPackage(), targetPackage);
    }

    /** Arvore da tela em texto (textos, ids, limites, clicavel). */
    public String uiTreeText() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "(sem janela ativa)";
        StringBuilder sb = new StringBuilder();
        sb.append("pacote: ").append(foregroundPackage()).append('\n');
        walk(root, 0, sb);
        return sb.length() > 6000 ? sb.substring(0, 6000) + "\n... (truncado)"
                : sb.toString();
    }

    private void walk(AccessibilityNodeInfo node, int depth, StringBuilder sb) {
        if (node == null || sb.length() > 6000) return;
        Rect b = new Rect();
        node.getBoundsInScreen(b);
        StringBuilder indent = new StringBuilder();
        for (int i = 0; i < depth; i++) indent.append("  ");
        sb.append(indent)
                .append(node.getClassName() != null
                        ? node.getClassName().toString()
                                .replace("android.widget.", "")
                                .replace("android.view.", "")
                        : "?");
        if (node.getText() != null && node.getText().length() > 0) {
            sb.append(" texto=\"").append(node.getText()).append('"');
        }
        if (node.getContentDescription() != null
                && node.getContentDescription().length() > 0) {
            sb.append(" desc=\"").append(node.getContentDescription()).append('"');
        }
        if (node.getViewIdResourceName() != null) {
            sb.append(" id=").append(node.getViewIdResourceName());
        }
        if (node.isClickable()) sb.append(" [clicável]");
        if (node.isEditable()) sb.append(" [editável]");
        if (node.isPassword()) sb.append(" [senha]");
        sb.append(" bounds=").append(b.toShortString()).append('\n');
        for (int i = 0; i < node.getChildCount(); i++) {
            walk(node.getChild(i), depth + 1, sb);
        }
    }

    private AccessibilityNodeInfo findByText(AccessibilityNodeInfo node, String text) {
        if (node == null) return null;
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        if ((t != null && t.toString().equalsIgnoreCase(text))
                || (d != null && d.toString().equalsIgnoreCase(text))) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findByText(node.getChild(i), text);
            if (found != null) return found;
        }
        return null;
    }

    /** Toca num elemento pelo texto. Recusa fora do app-alvo e campo de senha. */
    public String tapByText(String text) {
        if (!targetInForeground()) {
            return "Recusado: o app testado não está na frente (frente: "
                    + foregroundPackage() + ").";
        }
        AccessibilityNodeInfo node = findByText(getRootInActiveWindow(), text);
        if (node == null) return "Não achei \"" + text + "\" na tela.";
        if (node.isPassword()) return "Recusado: campo de senha.";
        AccessibilityNodeInfo clickable = node;
        while (clickable != null && !clickable.isClickable()) {
            clickable = clickable.getParent();
        }
        if (clickable != null
                && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return "Toquei em \"" + text + "\".";
        }
        Rect b = new Rect();
        node.getBoundsInScreen(b);
        return tapAt(b.centerX(), b.centerY())
                ? "Toquei em \"" + text + "\" (coordenada)."
                : "Falha ao tocar em \"" + text + "\".";
    }

    public boolean tapAt(int x, int y) {
        if (!targetInForeground()) return false;
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 80))
                .build();
        return dispatchGesture(gesture, null, null);
    }

    public boolean swipeUp() {
        if (!targetInForeground()) return false;
        Rect screen = new Rect();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) root.getBoundsInScreen(screen);
        int cx = screen.centerX();
        Path path = new Path();
        path.moveTo(cx, screen.bottom - 300);
        path.lineTo(cx, screen.top + 300);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 350))
                .build();
        return dispatchGesture(gesture, null, null);
    }

    public boolean pressBack() {
        if (!targetInForeground()) return false;
        return performGlobalAction(GLOBAL_ACTION_BACK);
    }

    /** Digita no campo focado do app-alvo. Nunca em senha/PIN. */
    public String typeText(String text) {
        if (!targetInForeground()) return "Recusado: app testado não está na frente.";
        AccessibilityNodeInfo focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focused == null || !focused.isEditable()) {
            return "Nenhum campo de texto focado. Toque num campo primeiro.";
        }
        if (focused.isPassword()) return "Recusado: campo de senha/PIN.";
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text);
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                ? "Digitei no campo." : "Falha ao digitar.";
    }

    /** Print da tela (API 30+). Salva JPEG no arquivo dado. Bloqueante. */
    public boolean screenshot(File dest) {
        if (Build.VERSION.SDK_INT < 30) return false;
        if (!targetInForeground()) return false;
        CountDownLatch latch = new CountDownLatch(1);
        boolean[] ok = {false};
        takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(),
                new TakeScreenshotCallback() {
                    @Override public void onSuccess(ScreenshotResult result) {
                        try {
                            Bitmap bmp = Bitmap.wrapHardwareBuffer(
                                    result.getHardwareBuffer(), result.getColorSpace());
                            if (bmp != null) {
                                Bitmap copy = bmp.copy(Bitmap.Config.ARGB_8888, false);
                                // Reduz para a IA analisar sem gastar muito.
                                int w = 720;
                                int h = Math.max(1, copy.getHeight() * w / copy.getWidth());
                                Bitmap small = Bitmap.createScaledBitmap(copy, w, h, true);
                                try (FileOutputStream out = new FileOutputStream(dest)) {
                                    small.compress(Bitmap.CompressFormat.JPEG, 80, out);
                                }
                                ok[0] = dest.exists() && dest.length() > 0;
                            }
                        } catch (Exception ignored) { }
                        latch.countDown();
                    }
                    @Override public void onFailure(int errorCode) {
                        latch.countDown();
                    }
                });
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            return false;
        }
        return ok[0];
    }
}
