package com.mk.codemobile;

import android.graphics.Color;
import android.text.Editable;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Highlight de sintaxe basico (palavras-chave, strings, comentarios, numeros). */
public final class Syntax {
    private Syntax() {}

    // Paleta aproximada do tema Dark+ do VS Code.
    static final int C_KEYWORD = Color.parseColor("#569CD6");
    static final int C_CONTROL = Color.parseColor("#C586C0");
    static final int C_STRING  = Color.parseColor("#CE9178");
    static final int C_COMMENT = Color.parseColor("#6A9955");
    static final int C_NUMBER  = Color.parseColor("#B5CEA8");
    static final int C_TYPE    = Color.parseColor("#4EC9B0");
    static final int C_TAG     = Color.parseColor("#569CD6");
    static final int C_ATTR    = Color.parseColor("#9CDCFE");

    private static final Map<String, String> KEYWORDS = new HashMap<>();
    static {
        KEYWORDS.put("py", "def|class|import|from|return|if|elif|else|for|while|try|except|finally|with|as|pass|break|continue|and|or|not|in|is|None|True|False|lambda|yield|global|raise|assert|del|print");
        KEYWORDS.put("js", "const|let|var|function|return|if|else|for|while|do|switch|case|break|continue|new|class|extends|import|from|export|default|async|await|try|catch|finally|throw|typeof|instanceof|in|of|null|undefined|true|false|this");
        KEYWORDS.put("java", "public|private|protected|class|interface|extends|implements|static|final|void|int|long|double|float|boolean|char|byte|short|new|return|if|else|for|while|do|switch|case|break|continue|try|catch|finally|throw|throws|import|package|this|super|null|true|false|enum|abstract|synchronized|volatile|instanceof");
        KEYWORDS.put("kt", "fun|val|var|class|object|interface|if|else|for|while|when|return|import|package|private|public|protected|internal|override|companion|init|try|catch|finally|throw|in|is|as|null|true|false|this|super|data|sealed|suspend|lateinit");
        KEYWORDS.put("c", "int|long|double|float|char|void|struct|union|enum|typedef|static|const|return|if|else|for|while|do|switch|case|break|continue|sizeof|include|define|unsigned|signed|short|extern|volatile|NULL|true|false");
        KEYWORDS.put("sh", "if|then|else|elif|fi|for|while|do|done|case|esac|function|return|echo|cd|export|local|in|exit|source|set|read");
        KEYWORDS.put("css", "color|background|margin|padding|display|flex|grid|width|height|font-size|font-family|border|position|top|left|right|bottom|content|align-items|justify-content|text-align|overflow|opacity|transition|transform|animation|cursor|gap|max-width|min-height|border-radius|box-shadow|line-height|font-weight");
        KEYWORDS.put("json", "true|false|null");
        KEYWORDS.put("md", "");
        KEYWORDS.put("html", "");
        KEYWORDS.put("xml", "");
    }

    public static String langOf(String name) {
        String n = name.toLowerCase();
        if (n.endsWith(".py")) return "py";
        if (n.endsWith(".js") || n.endsWith(".ts") || n.endsWith(".jsx") || n.endsWith(".tsx")) return "js";
        if (n.endsWith(".java")) return "java";
        if (n.endsWith(".kt") || n.endsWith(".kts")) return "kt";
        if (n.endsWith(".c") || n.endsWith(".h") || n.endsWith(".cpp") || n.endsWith(".hpp")) return "c";
        if (n.endsWith(".sh") || n.endsWith(".bash")) return "sh";
        if (n.endsWith(".css")) return "css";
        if (n.endsWith(".json")) return "json";
        if (n.endsWith(".md")) return "md";
        if (n.endsWith(".html") || n.endsWith(".htm")) return "html";
        if (n.endsWith(".xml")) return "xml";
        if (n.endsWith(".gradle")) return "java";
        return "txt";
    }

    public static String langLabel(String lang) {
        switch (lang) {
            case "py": return "Python";
            case "js": return "JavaScript";
            case "java": return "Java";
            case "kt": return "Kotlin";
            case "c": return "C/C++";
            case "sh": return "Shell";
            case "css": return "CSS";
            case "json": return "JSON";
            case "md": return "Markdown";
            case "html": return "HTML";
            case "xml": return "XML";
            default: return "Texto";
        }
    }

    private static final Map<String, Pattern> CACHE = new HashMap<>();

    private static Pattern patternFor(String lang) {
        Pattern p = CACHE.get(lang);
        if (p != null) return p;
        String comment;
        switch (lang) {
            case "py": case "sh": comment = "#[^\\n]*"; break;
            case "html": case "xml": case "md": comment = "<!--[\\s\\S]*?-->"; break;
            case "css": comment = "/\\*[\\s\\S]*?\\*/"; break;
            default: comment = "//[^\\n]*|/\\*[\\s\\S]*?\\*/"; break;
        }
        String kw = KEYWORDS.getOrDefault(lang, "");
        StringBuilder sb = new StringBuilder();
        sb.append("(?<comment>").append(comment).append(")");
        sb.append("|(?<string>\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'|`(?:\\\\.|[^`\\\\])*`)");
        sb.append("|(?<number>\\b\\d[\\d_]*(?:\\.\\d+)?(?:[eE][+-]?\\d+)?\\b|\\b0x[0-9a-fA-F]+\\b)");
        if (!kw.isEmpty()) sb.append("|(?<keyword>\\b(?:").append(kw).append(")\\b)");
        if (lang.equals("html") || lang.equals("xml")) {
            sb.append("|(?<tag></?[A-Za-z][\\w-]*|/?>)");
            sb.append("|(?<attr>\\b[A-Za-z-]+(?=\\s*=))");
        }
        if (lang.equals("md")) {
            sb.append("|(?<tag>^#{1,6}\\s[^\\n]*)");
            sb.append("|(?<attr>\\*\\*[^*]+\\*\\*)");
        }
        if (lang.equals("java") || lang.equals("kt") || lang.equals("c")) {
            sb.append("|(?<type>\\b[A-Z][A-Za-z0-9_]*\\b)");
        }
        p = Pattern.compile(sb.toString(), Pattern.MULTILINE);
        CACHE.put(lang, p);
        return p;
    }

    /** Aplica as cores. Arquivos muito grandes sao pulados para nao travar. */
    public static void highlight(Editable text, String lang) {
        if (text.length() > 200_000) return;
        ForegroundColorSpan[] old = text.getSpans(0, text.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan s : old) text.removeSpan(s);
        Matcher m = patternFor(lang).matcher(text);
        while (m.find()) {
            int color;
            if (m.group("comment") != null) color = C_COMMENT;
            else if (m.group("string") != null) color = C_STRING;
            else if (m.group("number") != null) color = C_NUMBER;
            else if (hasGroup(m, "keyword")) color = C_KEYWORD;
            else if (hasGroup(m, "tag")) color = C_TAG;
            else if (hasGroup(m, "attr")) color = C_ATTR;
            else if (hasGroup(m, "type")) color = C_TYPE;
            else continue;
            text.setSpan(new ForegroundColorSpan(color), m.start(), m.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static boolean hasGroup(Matcher m, String name) {
        try { return m.group(name) != null; }
        catch (IllegalArgumentException e) { return false; }
    }
}
