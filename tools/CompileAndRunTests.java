import javax.tools.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

/** Compila as classes puras + Tests em memoria e roda na mesma
 *  JVM (gravar .class via exec e bloqueado neste ambiente). */
public class CompileAndRunTests {
    static class MemFile extends SimpleJavaFileObject {
        final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        MemFile(String name) {
            super(java.net.URI.create("mem:///" + name), Kind.CLASS);
        }
        @Override public OutputStream openOutputStream() { return buf; }
    }

    public static void main(String[] args) throws Exception {
        List<File> sources = new ArrayList<>();
        for (String a : args) sources.add(new File(a));
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        StandardJavaFileManager std = compiler.getStandardFileManager(
                null, null, java.nio.charset.StandardCharsets.UTF_8);
        Map<String, MemFile> classes = new LinkedHashMap<>();
        JavaFileManager fm = new ForwardingJavaFileManager<StandardJavaFileManager>(std) {
            @Override public JavaFileObject getJavaFileForOutput(
                    Location loc, String className, JavaFileObject.Kind kind,
                    FileObject sibling) {
                MemFile f = new MemFile(className);
                classes.put(className, f);
                return f;
            }
        };
        DiagnosticCollector<JavaFileObject> diags = new DiagnosticCollector<>();
        Boolean ok = compiler.getTask(null, fm, diags,
                Arrays.asList("-encoding", "UTF-8"), null,
                std.getJavaFileObjectsFromFiles(sources)).call();
        for (Diagnostic<? extends JavaFileObject> d : diags.getDiagnostics()) {
            System.err.println(d.getKind() + " "
                    + (d.getSource() == null ? "?"
                            : d.getSource().getName())
                    + ":" + d.getLineNumber() + " "
                    + d.getMessage(Locale.ROOT));
        }
        if (!Boolean.TRUE.equals(ok)) System.exit(1);
        System.err.println("COMPILE_OK " + classes.size() + " classes");
        ClassLoader loader = new ClassLoader(
                CompileAndRunTests.class.getClassLoader()) {
            @Override protected Class<?> findClass(String name)
                    throws ClassNotFoundException {
                MemFile f = classes.get(name);
                if (f == null) throw new ClassNotFoundException(name);
                byte[] b = f.buf.toByteArray();
                return defineClass(name, b, 0, b.length);
            }
        };
        Class<?> tests = Class.forName(
                "com.mk.codemobile.Tests", true, loader);
        Method main = tests.getDeclaredMethod("main", String[].class);
        main.setAccessible(true);
        try {
            main.invoke(null, (Object) new String[0]);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            System.err.println("TESTS_EXIT: " + cause);
            if (cause instanceof Error
                    && String.valueOf(cause.getMessage())
                            .contains("System.exit")) {
                throw (Error) cause;
            }
        }
    }
}
