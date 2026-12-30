#!/usr/bin/env python3
"""Previas fiéis do layout 1.1.2 (chat limpo) nas resolucoes exatas do POCO X5 Pro.
1080x2400 retrato, 2400x1080 paisagem, densidade 2.75 (393dp de largura).
Nao sao prints do aparelho: sao renders do layout com as medidas reais."""
from PIL import Image, ImageDraw, ImageFont

D = 2.75
BG = (30, 30, 30); SIDEBAR = (37, 37, 38); TOP = (45, 45, 48)
TEXT = (204, 204, 204); MUTED = (150, 150, 150); ACCENT = (0, 122, 204)
GREEN = (76, 175, 80); WHITE = (255, 255, 255); CARD = (17, 42, 67)
SANS = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
SANSB = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"

def f(size_sp, bold=False, mono=False):
    return ImageFont.truetype(MONO if mono else (SANSB if bold else SANS),
                              int(size_sp * D))

def dp(v): return int(v * D)

def text(d, x, y, s, size=13, color=TEXT, bold=False, mono=False, anchor="la"):
    d.text((dp(x), dp(y)), s, font=f(size, bold, mono), fill=color, anchor=anchor)

def rect(d, x, y, w, h, color):
    d.rectangle([dp(x), dp(y), dp(x + w), dp(y + h)], fill=color)

def rrect(d, x, y, w, h, r, color, outline=None):
    d.rounded_rectangle([dp(x), dp(y), dp(x + w), dp(y + h)],
                        radius=dp(r), fill=color, outline=outline,
                        width=max(1, dp(1)))

def chip(d, x, y, label, active=False):
    w = d.textlength(label, font=f(13, active)) / D + 24
    rrect(d, x, y, w, 32, 16, ACCENT if active else (58, 61, 65))
    text(d, x + w / 2, y + 7, label, 13, WHITE if active else TEXT, active,
         anchor="ma")
    return w

CODE = [
    ("public class MainActivity extends Activity {", (86, 156, 214)),
    ("    private int cliques = 0;", TEXT),
    ("", TEXT),
    ("    @Override protected void onCreate(Bundle s) {", (86, 156, 214)),
    ("        super.onCreate(s);", TEXT),
    ("        LinearLayout root = new LinearLayout(this);", TEXT),
    ("        root.setOrientation(LinearLayout.VERTICAL);", TEXT),
    ("        TextView titulo = new TextView(this);", TEXT),
    ("        titulo.setText(\"Meu App\");", (206, 145, 120)),
    ("        Button botao = new Button(this);", TEXT),
    ("        botao.setText(\"Clique aqui\");", (206, 145, 120)),
    ("        botao.setOnClickListener(v -> {", TEXT),
    ("            cliques++;", TEXT),
    ("            titulo.setText(\"Cliques: \" + cliques);", (206, 145, 120)),
    ("        });", TEXT),
    ("        root.addView(titulo);", TEXT),
    ("        root.addView(botao);", TEXT),
    ("        setContentView(root);", TEXT),
    ("    }", TEXT),
    ("}", TEXT),
]

def editor(d, x, y, w, h):
    rect(d, x, y, w, h, BG)
    rect(d, x, y, 40, h, SIDEBAR)
    ly = y + 8
    for i, (line, color) in enumerate(CODE, 1):
        if ly > y + h - 20: break
        text(d, x + 34, ly, str(i), 12, MUTED, mono=True, anchor="ra")
        maxc = int((w - 54) / 7.8)
        chunks = [line[j:j+maxc] for j in range(0, max(len(line),1), maxc)] or [""]
        for c in chunks:
            text(d, x + 46, ly, c, 13, color, mono=True)
            ly += 20

def topbar(d, w, land=False):
    rect(d, 0, 0, w, 48, TOP)
    x = 8
    if not land:
        text(d, x, 12, "☰", 18, TEXT); x += 44
    text(d, x, 14, "MainActivity.java", 14, WHITE, True)
    text(d, w - 128, 12, "✓", 18, TEXT)
    text(d, w - 84, 12, "▶", 16, TEXT)
    text(d, w - 40, 12, "⋮", 20, TEXT)

def tabs(d, x, y, w):
    rect(d, x, y, w, 44, SIDEBAR)
    tx = x + 8
    for name, active in [("MainActivity.java", True), ("README.md", False),
                         ("build-apk.sh", False)]:
        tw = d.textlength(name, font=f(13)) / D + 28
        if tx + tw > x + w: break
        rect(d, tx, y + 4, tw, 36, BG if active else (45, 45, 48))
        if active: rect(d, tx, y + 4, tw, 2, ACCENT)
        text(d, tx + 10, y + 13, name, 13, WHITE if active else MUTED)
        tx += tw + 4

def statusbar(d, w, y, land=False):
    rect(d, 0, y, w, 24, ACCENT)
    left = "API Pronto · 7,6k tokens" + (" · CodeMobileMK" if land else "")
    text(d, 8, y + 5, left, 11, WHITE)
    text(d, w - 8, y + 5, "Java · Ln 12, Col 9", 11, WHITE, anchor="ra")

def bottomnav(d, w, y, active="Editor"):
    rect(d, 0, y, w, 56, TOP)
    items = [("Arquivos", "▦"), ("Buscar", "◎"), ("Copiloto", "✦"),
             ("Skills", "✧"), ("Terminal", ">_"), ("Mais", "⋯")]
    iw = w / len(items)
    for i, (label, icon) in enumerate(items):
        cx = i * iw + iw / 2
        if label == active:
            rrect(d, i * iw + 6, y + 4, iw - 12, 48, 10, (18, 58, 92))
        text(d, cx, y + 6, icon, 17, WHITE if label == active else MUTED,
             anchor="ma")
        text(d, cx, y + 34, label, 10, WHITE if label == active else MUTED,
             anchor="ma")

def portrait_editor():
    W, H = 1080, 2400
    img = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(img)
    w, h = W / D, H / D
    topbar(d, w); tabs(d, 0, 48, w)
    editor(d, 0, 92, w, h - 92 - 24 - 56)
    statusbar(d, w, h - 80); bottomnav(d, w, h - 56)
    img.save("preview/previa-retrato.png")
    print("retrato", img.size, "editor dp", h - 92 - 24 - 56,
          "=", round((h - 172) / h * 100, 1), "% da altura")

def landscape():
    W, H = 2400, 1080
    img = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(img)
    w, h = W / D, H / D
    topbar(d, w, land=True)
    rect(d, 0, 48, 48, h - 72, TOP)
    for i, icon in enumerate(["▦", "◎", "✦", "✧", ">_", "⚙"]):
        text(d, 24, 62 + i * 52, icon, 18, WHITE if i == 0 else MUTED,
             anchor="ma")
    rect(d, 48, 48, 200, h - 72, SIDEBAR)
    text(d, 60, 58, "ARQUIVOS", 11, MUTED, True)
    rrect(d, 56, 82, 184, 40, 8, ACCENT)
    text(d, 148, 92, "Pedir pra IA", 14, WHITE, True, anchor="ma")
    for i, name in enumerate(["MeuAppAndroid/", "  src/", "    MainActivity.java",
                              "  AndroidManifest.xml", "  build-apk.sh",
                              "README.md", "notas.txt"]):
        text(d, 60, 140 + i * 30, name, 13, TEXT)
    ex = 248; ew = w - 248 - 320
    tabs(d, ex, 48, ew)
    editor(d, ex, 92, ew, h - 92 - 24)
    cx = w - 320
    rect(d, cx, 48, 320, h - 72, SIDEBAR)
    text(d, cx + 12, 58, "Copiloto MK", 15, WHITE, True)
    text(d, cx + 12, 82, "● Gemini 3.6 Flash  ▾", 11, MUTED)
    text(d, cx + 16, 120, "Oi, MK. O que vamos construir?", 14, TEXT)
    rrect(d, cx + 8, h - 118, 304, 86, 24, BG, outline=(58, 61, 65))
    text(d, cx + 24, h - 104, "Peça um projeto ou uma correção...", 12, MUTED)
    text(d, cx + 28, h - 66, "+", 20, TEXT, anchor="ma")
    chip(d, cx + 52, h - 76, "Gemini 3.6 Flash ▾")
    d.ellipse([dp(cx + 262), dp(h - 78), dp(cx + 306), dp(h - 34)], fill=ACCENT)
    text(d, cx + 284, h - 68, "↑", 18, WHITE, True, anchor="ma")
    statusbar(d, w, h - 24, land=True)
    img.save("preview/previa-paisagem.png")
    print("paisagem", img.size)

def portrait_chat():
    # 1.1.2 limpo: sem exemplos, sem chips de modo/contexto, sem topbar
    # do editor. So cabecalho, mensagens, chips /, composer, status, nav.
    W, H = 1080, 2400
    img = Image.new("RGB", (W, H), SIDEBAR); d = ImageDraw.Draw(img)
    w, h = W / D, H / D
    rect(d, 0, 0, w, 48, TOP)
    text(d, 14, 12, "←", 20, TEXT)
    text(d, 52, 4, "Copiloto MK", 16, WHITE, True)
    text(d, 52, 27, "● DeepSeek V3 (grátis)  ▾", 11, GREEN)
    text(d, w - 118, 12, "◷", 19, TEXT)
    text(d, w - 76, 12, "+", 20, TEXT)
    text(d, w - 36, 12, "⋮", 20, TEXT)
    # modos: uma linha compacta rolavel (36dp)
    x = 8
    for label, act in [("Manual", False), ("Copiloto", True),
                       ("Autônomo 100%", False), ("|", False),
                       ("Perguntar", False), ("Editar", False),
                       ("Agente", True)]:
        if label == "|":
            text(d, x + 2, 60, "|", 13, MUTED); x += 16; continue
        cw = d.textlength(label, font=f(12, act)) / D + 24
        if x + cw > w - 8: break
        rrect(d, x, 50, cw, 36, 18, ACCENT if act else (58, 61, 65))
        text(d, x + cw / 2, 60, label, 12, WHITE if act else TEXT, act,
             anchor="ma")
        x += cw + 6
    # estado vazio: uma saudacao so
    text(d, 16, 112, "Oi, MK. O que vamos construir?", 16, TEXT)
    # chips / compactos (40dp) acima do composer
    slash_y = h - 56 - 24 - 100 - 44
    x = 8
    for label in ["/", "/explicar", "/corrigir", "/testes", "/documentar"]:
        cw = d.textlength(label, font=f(12)) / D + 24
        if x + cw > w - 8: break
        rrect(d, x, slash_y + 2, cw, 40, 20, (58, 61, 65))
        text(d, x + cw / 2, slash_y + 12, label, 12, TEXT, anchor="ma")
        x += cw + 6
    # composer compacto
    cy = h - 56 - 24 - 92
    rrect(d, 8, cy, w - 16, 84, 20, BG, outline=(58, 61, 65))
    text(d, 24, cy + 10, "Peça um projeto ou uma correção...", 13, MUTED)
    text(d, 32, cy + 50, "+", 22, TEXT, anchor="ma")
    cw = d.textlength("DeepSeek V3 (grátis) ▾", font=f(12)) / D + 24
    rrect(d, 56, cy + 38, cw, 40, 20, (58, 61, 65))
    text(d, 56 + cw / 2, cy + 48, "DeepSeek V3 (grátis) ▾", 12, TEXT,
         anchor="ma")
    text(d, w - 92, cy + 48, "🎙", 15, MUTED, anchor="ma")
    d.ellipse([dp(w - 60), dp(cy + 38), dp(w - 16), dp(cy + 82)], fill=ACCENT)
    text(d, w - 38, cy + 48, "↑", 18, WHITE, True, anchor="ma")
    statusbar(d, w, h - 80)
    bottomnav(d, w, h - 56, active="Copiloto")
    img.save("preview/previa-chat-retrato.png")
    msgs = slash_y - 88
    print("chat", img.size, "mensagens dp", round(msgs),
          "=", round(msgs / h * 100, 1), "% da altura")

if __name__ == "__main__":
    portrait_editor(); landscape(); portrait_chat()

def page_header(d, w, title):
    rect(d, 0, 0, w, 48, TOP)
    text(d, 16, 12, "‹", 22, WHITE)
    text(d, 44, 14, title, 16, WHITE, True)

def switch(d, x, y, on=True):
    rrect(d, x, y, 44, 24, 12, ACCENT if on else (90, 90, 90))
    cx = x + (32 if on else 12)
    d.ellipse([dp(cx - 9), dp(y + 3), dp(cx + 9), dp(y + 21)], fill=WHITE)

def portrait_mais():
    W, H = 1080, 2400
    img = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(img)
    w, h = W / D, H / D
    topbar(d, w); tabs(d, 0, 48, w)
    editor(d, 0, 92, w, h - 92)
    # escurece atras da folha
    overlay = Image.new("RGBA", (W, H), (0, 0, 0, 140))
    img.paste(Image.alpha_composite(img.convert("RGBA"), overlay).convert("RGB"), (0, 0))
    d = ImageDraw.Draw(img)
    sheet_h = 8 + 4 + 8 + 34 + int(h * 0.68) + 12
    y = h - sheet_h
    d.rounded_rectangle([0, dp(y), dp(w), dp(h + 20)], radius=dp(20), fill=SIDEBAR)
    rrect(d, w / 2 - 20, y + 8, 40, 4, 2, (90, 90, 90))
    text(d, 16, y + 20, "Mais opções", 17, WHITE, True)
    ly = y + 54
    groups = [
        ("IA", [("Completar agora", "Sugere o resto do código no cursor"),
                ("Instrução inline da IA", "Pede uma mudança no trecho selecionado")]),
        ("PROJETO", [("Compilar APK", "Compila o projeto Android pelo Termux"),
                     ("Rodar arquivo atual", "MainActivity.java"),
                     ("Testar aplicativo", "Prints, erros e correção do app compilado")]),
        ("EDIÇÃO", [("Buscar no arquivo", None), ("Buscar no workspace", None),
                    ("Quebrar linhas", "Código longo quebra em vez de rolar pro lado"),
                    ("Paleta de comandos", None)]),
        ("SISTEMA", [("Permissões", "Tudo concedido"),
                     ("Configurações", "Modelo: DeepSeek V3 (grátis)"),
                     ("Sobre e limites", None)]),
    ]
    for gname, rows in groups:
        if ly > h - 40: break
        text(d, 16, ly + 14, gname, 11, MUTED, True); ly += 32
        for title, sub in rows:
            if ly > h - 52: break
            d.ellipse([dp(16), dp(ly + 14), dp(40), dp(ly + 38)], outline=MUTED, width=dp(1))
            text(d, 56, ly + (6 if sub else 15), title, 15, WHITE)
            if sub: text(d, 56, ly + 28, sub, 12, MUTED)
            if title == "Quebrar linhas": switch(d, w - 64, ly + 14, True)
            else: text(d, w - 24, ly + 12, "›", 20, MUTED, anchor="ma")
            ly += 52
    img.save("preview/previa-mais-retrato.png")
    print("mais", img.size, "folha dp", round(sheet_h), "=", round(sheet_h / h * 100, 1), "% da altura")

def card(d, x, y, w, h, title):
    rrect(d, x, y, w, h, 12, (45, 45, 48), outline=(62, 62, 66))
    d.ellipse([dp(x + 12), dp(y + 10), dp(x + 34), dp(y + 32)], outline=MUTED, width=dp(1))
    text(d, x + 42, y + 12, title, 15, WHITE, True)
    return y + 44

def portrait_config():
    W, H = 1080, 2400
    img = Image.new("RGB", (W, H), SIDEBAR); d = ImageDraw.Draw(img)
    w, h = W / D, H / D
    page_header(d, w, "Configurações")
    y = 56
    cy = card(d, 12, y, w - 24, 428, "Copiloto MK (IA)")
    text(d, 24, cy, "Só cole a chave. Modelo e endereço já vêm prontos.", 12, MUTED)
    cy += 24
    x = 24
    for label, active in [("Gemini", False), ("OpenRouter", True), ("Personalizado", False)]:
        cw = (w - 48 - 16) / 3
        rrect(d, x, cy, cw, 40, 20, ACCENT if active else (58, 61, 65))
        text(d, x + cw / 2, cy + 11, label, 12, WHITE if active else TEXT, active, anchor="ma")
        x += cw + 8
    cy += 52
    text(d, 24, cy, "Chave de API", 12, MUTED); cy += 20
    rrect(d, 24, cy, w - 48 - 150, 48, 6, BG, outline=(62, 62, 66))
    text(d, 36, cy + 15, "••••••••••••••••", 13, MUTED)
    for i, label in enumerate(["Mostrar", "Colar"]):
        bx = w - 24 - 142 + i * 74
        rrect(d, bx, cy, 66, 48, 6, (58, 61, 65))
        text(d, bx + 33, cy + 15, label, 12, TEXT, anchor="ma")
    cy += 56
    text(d, 24, cy, "Chave salva e cifrada neste aparelho.", 12, GREEN); cy += 22
    rrect(d, 24, cy, 132, 40, 6, (58, 61, 65))
    text(d, 90, cy + 11, "Pegar chave grátis", 12, TEXT, anchor="ma"); cy += 48
    text(d, 24, cy, "Modelo", 12, MUTED); cy += 20
    text(d, 24, cy, "DeepSeek V3 (grátis)", 15, WHITE)
    rrect(d, w - 110, cy - 2, 62, 22, 11, BG, outline=GREEN)
    text(d, w - 79, cy + 2, "Grátis", 11, GREEN, True, anchor="ma")
    text(d, w - 30, cy, "›", 20, MUTED, anchor="ma"); cy += 24
    text(d, 24, cy, "deepseek/deepseek-chat-v3-0324:free", 11, MUTED); cy += 30
    text(d, 24, cy + 12, "Mostrar só grátis", 14, TEXT); switch(d, w - 68, cy + 12, True); cy += 52
    for i, label in enumerate(["Atualizar lista", "Testar chave"]):
        bx = 24 + i * ((w - 48) / 2 + 4)
        rrect(d, bx, cy, (w - 56) / 2, 44, 6, (58, 61, 65))
        text(d, bx + (w - 56) / 4, cy + 13, label, 12, TEXT, anchor="ma")
    cy += 52
    text(d, 24, cy + 12, "Avançado", 14, TEXT, True)
    text(d, w - 30, cy + 8, "›", 18, MUTED, anchor="ma"); cy += 52
    for i, label in enumerate(["Salvar IA", "Remover chave"]):
        bx = 24 + i * ((w - 48) / 2 + 4)
        rrect(d, bx, cy, (w - 56) / 2, 44, 6, ACCENT if i == 0 else (58, 61, 65))
        text(d, bx + (w - 56) / 4, cy + 13, label, 13, WHITE if i == 0 else TEXT, anchor="ma")
    y += 428 + 12
    cy = card(d, 12, y, w - 24, 172, "Editor")
    for label in ["Salvar automaticamente", "Quebrar linhas"]:
        text(d, 24, cy + 12, label, 14, TEXT); switch(d, w - 68, cy + 12, True); cy += 48
    text(d, 24, cy + 12, "Tamanho da fonte", 14, TEXT)
    rrect(d, w - 152, cy, 48, 44, 6, (58, 61, 65)); text(d, w - 128, cy + 13, "A-", 12, TEXT, anchor="ma")
    text(d, w - 84, cy + 12, "13", 15, WHITE, True, anchor="ma")
    rrect(d, w - 64, cy, 48, 44, 6, (58, 61, 65)); text(d, w - 40, cy + 13, "A+", 12, TEXT, anchor="ma")
    y += 172 + 12
    cy = card(d, 12, y, w - 24, 150, "Copiloto")
    text(d, 24, cy, "Velocidade da IA escrevendo na tela", 12, MUTED); cy += 22
    x = 24
    for label, active in [("Lento", False), ("Normal", True), ("Rápido", False), ("Na hora", False)]:
        cw = (w - 48 - 24) / 4
        rrect(d, x, cy, cw, 40, 20, ACCENT if active else (58, 61, 65))
        text(d, x + cw / 2, cy + 11, label, 12, WHITE if active else TEXT, active, anchor="ma")
        x += cw + 8
    statusbar(d, w, h - 80); bottomnav(d, w, h - 56, active="Mais")
    img.save("preview/previa-configuracoes-retrato.png")
    print("config", img.size)

def portrait_arquivos():
    W, H = 1080, 2400
    img = Image.new("RGB", (W, H), SIDEBAR); d = ImageDraw.Draw(img)
    w, h = W / D, H / D
    page_header(d, w, "Arquivos")
    y = 56
    text(d, 16, y + 10, "▣", 20, (220, 182, 122))
    text(d, 48, y + 4, "CodeMobileMK", 15, WHITE, True)
    text(d, 48, y + 26, "/storage/emulated/0/Documents/CodeMobileMK", 11, MUTED)
    for i, icon in enumerate(["＋", "▣＋", "↻"]):
        text(d, w - 130 + i * 48, y + 12, icon, 16, TEXT, anchor="ma")
    y += 56
    labels = [("Pedir pra IA", 3, True), ("Novo projeto", 2, False), ("Novo arquivo", 2, False)]
    total = sum(p for _, p, _ in labels)
    x = 12
    for label, part, accent in labels:
        cw = (w - 24 - 16) * part / total
        rrect(d, x, y, cw, 44, 6, ACCENT if accent else (58, 61, 65))
        text(d, x + cw / 2, y + 13, label, 13, WHITE if accent else TEXT, accent, anchor="ma")
        x += cw + 8
    y += 56
    files = [
        ("▸", None, "MeuAppAndroid", "pasta · 6 itens", True, False),
        ("", ("MD", (157, 157, 157)), "README.md", "1,2 KB · 27/12 17:20", False, False),
        ("", ("PY", (79, 195, 247)), "main.py", "214 B · 27/12 17:20", False, False),
        ("", ("HTML", (227, 76, 38)), "index.html", "612 B · 27/12 17:20", False, False),
        ("", ("JS", (247, 223, 30)), "app.js", "188 B · 27/12 17:20", False, True),
        ("▸", None, "output", "pasta · 1 item", True, False),
        ("", ("APK", (137, 209, 133)), "MeuAppAndroid-debug.apk", "48,0 KB · 27/12 17:44", False, False),
        ("", ("MD", (157, 157, 157)), "PLANO.md", "2,4 KB · 27/12 17:55", False, False),
    ]
    for chev, badge, name, sub, is_dir, active in files:
        if active: rrect(d, 4, y, w - 8, 48, 8, (9, 71, 113))
        if chev: text(d, 16, y + 14, chev, 14, MUTED, anchor="ma")
        if badge:
            label, color = badge
            rrect(d, 28, y + 11, 34, 26, 6, BG, outline=color)
            text(d, 45, y + 17, label, 8 if len(label) > 2 else 10, color, True, anchor="ma")
        else:
            text(d, 45, y + 10, "▣", 22, (220, 182, 122), anchor="ma")
        text(d, 72, y + 5, name, 14, WHITE if is_dir else TEXT, is_dir)
        text(d, 72, y + 27, sub, 11, MUTED)
        y += 48
    statusbar(d, w, h - 80); bottomnav(d, w, h - 56, active="Arquivos")
    img.save("preview/previa-arquivos-retrato.png")
    print("arquivos", img.size, "lista comeca dp", 168, "de", round(h))
