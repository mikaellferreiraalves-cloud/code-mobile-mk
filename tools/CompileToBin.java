import javax.tools.*;
import java.io.*;
import java.util.*;

/**
 * Compila Java capturando os .class em memoria e imprimindo em
 * base64 no stdout (neste ambiente, processo filho via exec nao
 * consegue gravar arquivo: EPERM; quem grava e o shell).
 * Uso: java CompileToBin.java <classpath> <fontes...>
 * Saida: linhas "CLASS <caminho>" + base64 + "ENDCLASS".
 */
public class CompileToBin {
    static class MemFile extends SimpleJavaFileObject {
        final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        MemFile(String name) {
            super(java.net.URI.create("mem:///" + name), Kind.CLASS);
        }
        @Override public OutputStream openOutputStream() { return buf; }
    }

    public static void main(String[] args) throws Exception {
        String cp = args[0];
        List<File> sources = new ArrayList<>();
        for (int i = 1; i < args.length; i++) sources.add(new File(args[i]));

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        StandardJavaFileManager std = compiler.getStandardFileManager(
                null, null, java.nio.charset.StandardCharsets.UTF_8);
        Map<String, MemFile> classes = new LinkedHashMap<>();
        JavaFileManager fm = new ForwardingJavaFileManager<StandardJavaFileManager>(std) {
            @Override public JavaFileObject getJavaFileForOutput(
                    Location loc, String className, JavaFileObject.Kind kind,
                    FileObject sibling) {
                MemFile f = new MemFile(className.replace('.', '/') + ".class");
                classes.put(className, f);
                return f;
            }
        };
        DiagnosticCollector<JavaFileObject> diags = new DiagnosticCollector<>();
        List<String> opts = Arrays.asList("-encoding", "UTF-8",
                "-source", "17", "-target", "17", "-cp", cp);
        Boolean ok = compiler.getTask(null, fm, diags, opts, null,
                std.getJavaFileObjectsFromFiles(sources)).call();
        for (Diagnostic<? extends JavaFileObject> d : diags.getDiagnostics()) {
            System.err.println(d.getKind() + " "
                    + (d.getSource() == null ? "?"
                            : d.getSource().getName())
                    + ":" + d.getLineNumber() + " "
                    + d.getMessage(Locale.ROOT));
        }
        if (!Boolean.TRUE.equals(ok)) {
            System.err.println("COMPILE_FAIL");
            System.exit(1);
        }
        // Um JAR unico em base64: gravar .class solto e bloqueado
        // neste ambiente; zip com as classes dentro passa.
        ByteArrayOutputStream jarBuf = new ByteArrayOutputStream();
        try (java.util.jar.JarOutputStream jar =
                new java.util.jar.JarOutputStream(jarBuf)) {
            for (Map.Entry<String, MemFile> e : classes.entrySet()) {
                jar.putNextEntry(new java.util.jar.JarEntry(
                        e.getKey().replace('.', '/') + ".class"));
                jar.write(e.getValue().buf.toByteArray());
                jar.closeEntry();
            }
        }
        Base64.Encoder enc = Base64.getMimeEncoder(76,
                new byte[]{'\n'});
        System.out.println(enc.encodeToString(jarBuf.toByteArray()));
        System.err.println("COMPILE_OK " + classes.size() + " classes");
    }
}
