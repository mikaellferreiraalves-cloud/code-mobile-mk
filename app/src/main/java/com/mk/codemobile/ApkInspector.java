package com.mk.codemobile;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Inspecao somente leitura de APK (1.3.9): estrutura, DEX e sinais.
 *  Nunca executa nem extrai o APK; limites contra arquivo abusivo. */
public final class ApkInspector {
    private ApkInspector() {}
    static final int MAX_ENTRIES = 20000;
    static final long MAX_DEX_SCAN = 24L * 1024 * 1024;

    static long u32(byte[] b, int off) {
        if (b == null || off + 4 > b.length) return -1;
        return (b[off] & 0xffL) | ((b[off + 1] & 0xffL) << 8)
                | ((b[off + 2] & 0xffL) << 16) | ((b[off + 3] & 0xffL) << 24);
    }

    static boolean isDex(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.matches("classes\\d*\\.dex");
    }

    static String dexLine(String name, byte[] h) {
        if (h == null || h.length < 112 || h[0] != 'd' || h[1] != 'e'
                || h[2] != 'x' || h[3] != '\n') {
            return name + ": cabecalho DEX invalido";
        }
        return name + ": " + u32(h, 96) + " classes, " + u32(h, 88)
                + " metodos, " + u32(h, 56) + " textos, " + u32(h, 64)
                + " tipos";
    }

    public static String inspect(File apk) {
        if (apk == null || !apk.isFile()) return "APK nao encontrado.";
        StringBuilder sb = new StringBuilder();
        sb.append("Inspecao somente leitura (nada foi executado)\n");
        sb.append("Arquivo: ").append(apk.getName()).append(" (")
                .append(apk.length()).append(" bytes)\n");
        int entries = 0, res = 0, assets = 0, meta = 0;
        boolean manifest = false, arsc = false, signing = false;
        Map<String, Integer> abis = new TreeMap<>();
        List<String[]> largest = new ArrayList<>();
        List<String> dex = new ArrayList<>();
        List<String> signals = new ArrayList<>();
        try (ZipFile z = new ZipFile(apk)) {
            java.util.Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                entries++;
                if (entries > MAX_ENTRIES) {
                    sb.append("Aviso: muitas entradas; parei em ")
                            .append(MAX_ENTRIES).append(".\n");
                    break;
                }
                String name = e.getName().replace('\\', '/');
                long size = Math.max(0, e.getSize());
                if (name.equals("AndroidManifest.xml")) manifest = true;
                else if (name.equals("resources.arsc")) arsc = true;
                else if (name.startsWith("res/")) res++;
                else if (name.startsWith("assets/")) assets++;
                else if (name.startsWith("META-INF/")) {
                    meta++;
                    String u = name.toUpperCase(Locale.ROOT);
                    if (u.endsWith(".RSA") || u.endsWith(".DSA")
                            || u.endsWith(".EC") || u.endsWith(".SF")) signing = true;
                } else if (name.startsWith("lib/")) {
                    String[] p = name.split("/");
                    if (p.length > 2) abis.merge(p[1], 1, Integer::sum);
                }
                if (!e.isDirectory()) {
                    largest.add(new String[]{name, String.valueOf(size)});
                    if (isDex(name)) {
                        byte[] head = new byte[112];
                        int got = 0;
                        try (InputStream in = z.getInputStream(e)) {
                            while (got < head.length) {
                                int r = in.read(head, got, head.length - got);
                                if (r < 0) break;
                                got += r;
                            }
                            dex.add(dexLine(name, got == 112 ? head : null)
                                    + " (" + size + " bytes)");
                            // Sinais por palavra conhecida, sem despejar textos.
                            byte[] buf = new byte[65536];
                            long scanned = got;
                            String carry = "";
                            int r;
                            while (scanned < MAX_DEX_SCAN
                                    && (r = in.read(buf)) > 0) {
                                scanned += r;
                                String s = carry + new String(buf, 0, r,
                                        java.nio.charset.StandardCharsets.ISO_8859_1)
                                        .toLowerCase(Locale.ROOT);
                                addSignal(signals, s, "acessibilidade",
                                        "accessibilityservice");
                                addSignal(signals, s, "administrador do aparelho",
                                        "deviceadminreceiver");
                                addSignal(signals, s, "sobrepor outras telas",
                                        "system_alert_window");
                                addSignal(signals, s, "instalar pacotes",
                                        "request_install_packages");
                                addSignal(signals, s, "ler SMS", "read_sms");
                                addSignal(signals, s, "acessar contatos",
                                        "read_contacts");
                                addSignal(signals, s, "localizacao precisa",
                                        "access_fine_location");
                                carry = s.length() > 64
                                        ? s.substring(s.length() - 64) : s;
                            }
                        }
                    }
                }
            }
        } catch (Exception ex) {
            return sb + "Nao consegui ler como APK/ZIP: " + ex.getMessage();
        }
        sb.append("Entradas: ").append(entries)
                .append("; manifesto: ").append(manifest ? "presente" : "ausente")
                .append("; resources.arsc: ").append(arsc ? "presente" : "ausente")
                .append("; assinatura META-INF: ")
                .append(signing ? "presente" : "nao vista")
                .append("\nres/: ").append(res).append(" arquivos; assets/: ")
                .append(assets).append("; META-INF/: ").append(meta).append("\n");
        if (!abis.isEmpty()) {
            sb.append("Bibliotecas nativas: ");
            boolean first = true;
            for (Map.Entry<String, Integer> e : abis.entrySet()) {
                if (!first) sb.append(", ");
                sb.append(e.getKey()).append(" (").append(e.getValue()).append(")");
                first = false;
            }
            sb.append("\n");
        }
        for (String d : dex) sb.append(d).append("\n");
        if (dex.isEmpty()) sb.append("Nenhum classes*.dex encontrado.\n");
        if (!signals.isEmpty()) {
            sb.append("Sinais para conferir nas permissoes: ")
                    .append(String.join(", ", signals)).append(".\n");
        }
        largest.sort(Comparator.comparingLong(
                (String[] a) -> Long.parseLong(a[1])).reversed());
        sb.append("Maiores arquivos:\n");
        for (int i = 0; i < Math.min(8, largest.size()); i++) {
            sb.append("- ").append(largest.get(i)[0]).append(" (")
                    .append(largest.get(i)[1]).append(" bytes)\n");
        }
        return sb.toString().trim();
    }

    private static void addSignal(List<String> out, String hay,
                                  String label, String needle) {
        if (hay.contains(needle) && !out.contains(label)) out.add(label);
    }
}
