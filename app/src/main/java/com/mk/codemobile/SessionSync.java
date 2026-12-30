package com.mk.codemobile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mescla sem perda das conversas do app e do site (1.3.5).
 *
 * Formato compartilhado (arquivo unico no workspace,
 * .code-mobile/sessoes-compartilhadas.json):
 * {version:1, updatedAt, sessions:[{id, title, createdAt, updatedAt,
 *   deletedAt, messages:[{id, role, text, ts, extra}], summary,
 *   pinned:[], actionLog:[], chatTokens, app:{...}, web:{...}}]}
 *
 * Papeis canonicos: user | ai | system (+ especiais do app:
 * plano, apk, crash, testreport, caca, projeto, builderro,
 * buildtermuxerro, compilapedido, iaerro). "assistant" do app vira
 * "ai"; "sistema" vira "system".
 *
 * Regras: sessoes por id; mensagens por id (uniao ordenada por ts);
 * titulo do updatedAt mais recente; exclusao e tombstone
 * (deletedAt) e so ressuscita se houver mensagem mais nova que a
 * exclusao; summary/pinned/actionLog/chatTokens nunca zeram.
 * Chave de API e token da ponte NUNCA entram aqui.
 */
public final class SessionSync {
    private SessionSync() { }

    public static final class Msg {
        public String id = "";
        public String role = "system";
        public String text = "";
        public long ts = 0;
        public String extra = "";
        public int seq = 0;
        public Msg() { }
        public Msg(String id, String role, String text, long ts,
                   String extra, int seq) {
            this.id = id == null ? "" : id;
            this.role = role == null ? "system" : role;
            this.text = text == null ? "" : text;
            this.ts = ts;
            this.extra = extra == null ? "" : extra;
            this.seq = seq;
        }
        Msg copy() { return new Msg(id, role, text, ts, extra, seq); }
    }

    public static final class Session {
        public String id = "";
        public String title = "Conversa";
        public long createdAt = 0;
        public long updatedAt = 0;
        public long deletedAt = 0;
        public final List<Msg> messages = new ArrayList<>();
        public String summary = "";
        public long summaryCount = 0;
        public final List<String> pinned = new ArrayList<>();
        public final List<String> actionLog = new ArrayList<>();
        public long chatTokens = 0;
        /** Extras opacos por lado (JSON ja serializado, sem chave). */
        public String appExtra = "";
        public String webExtra = "";
        Session copy() {
            Session s = new Session();
            s.id = id; s.title = title; s.createdAt = createdAt;
            s.updatedAt = updatedAt; s.deletedAt = deletedAt;
            for (Msg m : messages) s.messages.add(m.copy());
            s.summary = summary; s.summaryCount = summaryCount;
            s.pinned.addAll(pinned); s.actionLog.addAll(actionLog);
            s.chatTokens = chatTokens;
            s.appExtra = appExtra; s.webExtra = webExtra;
            return s;
        }
    }

    /** FNV-1a 32 bits (mesmo algoritmo no JS e no Python). */
    public static String fnv(String s) {
        long h = 0x811c9dc5L;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i) & 0xffff;
            h = (h * 0x01000193L) & 0xffffffffL;
        }
        return Long.toHexString(h);
    }

    /**
     * Id deterministico de mensagem antiga (sem id): conteudo +
     * ocorrencia entre identicas. Estavel mesmo se a ordem mudar.
     */
    public static String contentId(String sessionId, String role,
                                   String text, int occurrence) {
        return "m-" + fnv(sessionId + "|" + role + "|" + text)
                + "-" + occurrence;
    }

    public static String canonRole(String role) {
        if (role == null) return "system";
        if ("assistant".equals(role)) return "ai";
        if ("sistema".equals(role)) return "system";
        return role;
    }

    public static String appRole(String role) {
        if ("ai".equals(role)) return "assistant";
        if ("system".equals(role)) return "sistema";
        return role == null ? "sistema" : role;
    }

    /** Garante id/ts em todas as mensagens (migracao sem perda). */
    public static void normalize(Session s) {
        Map<String, Integer> seen = new HashMap<>();
        long base = s.updatedAt > 0 ? s.updatedAt
                : (s.createdAt > 0 ? s.createdAt : 0);
        int n = s.messages.size();
        for (int i = 0; i < n; i++) {
            Msg m = s.messages.get(i);
            m.role = canonRole(m.role);
            if (m.text == null) m.text = "";
            String key = m.role + "|" + m.text;
            int occ = seen.containsKey(key) ? seen.get(key) : 0;
            seen.put(key, occ + 1);
            if (m.id == null || m.id.isEmpty()) {
                m.id = contentId(s.id, m.role, m.text, occ);
            }
            if (m.ts <= 0) {
                m.ts = base > 0 ? Math.max(1, base - (n - i) * 1000L)
                        : i + 1L;
            }
            m.seq = i;
        }
        // Placeholder vazio de streaming nao e conversa.
        s.messages.removeIf(m -> m.text.trim().isEmpty()
                && ("ai".equals(m.role) || "user".equals(m.role)));
    }

    private static List<String> unionStrings(List<String> a,
                                             List<String> b, int cap) {
        List<String> out = new ArrayList<>();
        for (String x : a) if (x != null && !x.isEmpty()
                && !out.contains(x)) out.add(x);
        for (String x : b) if (x != null && !x.isEmpty()
                && !out.contains(x)) out.add(x);
        if (out.size() > cap) out = new ArrayList<>(
                out.subList(out.size() - cap, out.size()));
        return out;
    }

    public static Session mergeSession(Session a, Session b) {
        if (a == null) { Session c = b.copy(); normalize(c); return c; }
        if (b == null) { Session c = a.copy(); normalize(c); return c; }
        Session x = a.copy(), y = b.copy();
        normalize(x); normalize(y);
        Session out = new Session();
        out.id = x.id;
        Session newer = y.updatedAt > x.updatedAt ? y : x;
        Session older = newer == y ? x : y;
        out.title = newer.title != null && !newer.title.isEmpty()
                ? newer.title : older.title;
        out.createdAt = x.createdAt > 0 && y.createdAt > 0
                ? Math.min(x.createdAt, y.createdAt)
                : Math.max(x.createdAt, y.createdAt);
        out.updatedAt = Math.max(x.updatedAt, y.updatedAt);
        out.deletedAt = Math.max(x.deletedAt, y.deletedAt);
        Map<String, Msg> byId = new LinkedHashMap<>();
        for (Msg m : x.messages) byId.put(m.id, m);
        for (Msg m : y.messages) {
            Msg cur = byId.get(m.id);
            if (cur == null) { byId.put(m.id, m); continue; }
            // Mesmo id: texto mais longo vence (streaming parcial),
            // ts mais antigo vence (nascimento da mensagem).
            if (m.text.length() > cur.text.length()) cur.text = m.text;
            if (cur.extra.isEmpty()) cur.extra = m.extra;
            cur.ts = Math.min(cur.ts, m.ts);
        }
        out.messages.addAll(byId.values());
        Collections.sort(out.messages, new Comparator<Msg>() {
            @Override public int compare(Msg p, Msg q) {
                if (p.ts != q.ts) return p.ts < q.ts ? -1 : 1;
                if (p.seq != q.seq) return p.seq - q.seq;
                return p.id.compareTo(q.id);
            }
        });
        long lastMsg = 0;
        for (Msg m : out.messages) lastMsg = Math.max(lastMsg, m.ts);
        if (lastMsg > out.updatedAt) out.updatedAt = lastMsg;
        // Tombstone so vale se nada novo chegou depois da exclusao.
        if (out.deletedAt > 0 && lastMsg > out.deletedAt) {
            out.deletedAt = 0;
        }
        // Resumo: o que cobriu mais mensagens (nunca zera).
        Session sumWin = y.summaryCount > x.summaryCount ? y
                : (x.summaryCount > y.summaryCount ? x
                : (y.summary.length() > x.summary.length() ? y : x));
        out.summary = sumWin.summary;
        out.summaryCount = Math.max(x.summaryCount, y.summaryCount);
        out.pinned.addAll(unionStrings(x.pinned, y.pinned, 8));
        out.actionLog.addAll(unionStrings(x.actionLog, y.actionLog, 80));
        out.chatTokens = Math.max(x.chatTokens, y.chatTokens);
        out.appExtra = !newer.appExtra.isEmpty()
                ? newer.appExtra : older.appExtra;
        out.webExtra = !newer.webExtra.isEmpty()
                ? newer.webExtra : older.webExtra;
        return out;
    }

    /** Mescla duas listas de sessoes (uniao por id, sem perda). */
    public static List<Session> mergeLists(List<Session> a,
                                           List<Session> b) {
        Map<String, Session> byId = new LinkedHashMap<>();
        if (a != null) for (Session s : a) {
            if (s == null || s.id == null || s.id.isEmpty()) continue;
            Session cur = byId.get(s.id);
            byId.put(s.id, cur == null ? copyNorm(s)
                    : mergeSession(cur, s));
        }
        if (b != null) for (Session s : b) {
            if (s == null || s.id == null || s.id.isEmpty()) continue;
            Session cur = byId.get(s.id);
            byId.put(s.id, cur == null ? copyNorm(s)
                    : mergeSession(cur, s));
        }
        List<Session> out = new ArrayList<>(byId.values());
        Collections.sort(out, new Comparator<Session>() {
            @Override public int compare(Session p, Session q) {
                if (p.updatedAt != q.updatedAt) {
                    return p.updatedAt > q.updatedAt ? -1 : 1;
                }
                return p.id.compareTo(q.id);
            }
        });
        return out;
    }

    private static Session copyNorm(Session s) {
        Session c = s.copy();
        normalize(c);
        long lastMsg = 0;
        for (Msg m : c.messages) lastMsg = Math.max(lastMsg, m.ts);
        if (lastMsg > c.updatedAt) c.updatedAt = lastMsg;
        if (c.deletedAt > 0 && lastMsg > c.deletedAt) c.deletedAt = 0;
        return c;
    }

    /** 1.3.6 corrida app x servidor: arquivo mudou entre ler e
     *  gravar -> reler e remesclar em vez de engolir a outra escrita. */
    public static boolean changedSince(String hashBefore,
                                       String hashNow) {
        String a = hashBefore == null ? "" : hashBefore;
        String b = hashNow == null ? "" : hashNow;
        return !a.equals(b);
    }

    /** Pasta interna (.code-mobile) nunca vai em ZIP/compartilhar. */
    public static boolean isInternalPath(String path) {
        if (path == null) return false;
        String p = path.replace('\\', '/');
        return p.equals(".code-mobile") || p.startsWith(".code-mobile/")
                || p.contains("/.code-mobile/")
                || p.endsWith("/.code-mobile");
    }

    public static boolean isDeleted(Session s) {
        return s != null && s.deletedAt > 0;
    }
}
