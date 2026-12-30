from PIL import Image, ImageDraw, ImageFont

# Previa 1.4.8: frente null logo apos abrir o alvo registrado
# nao bloqueia mais o toque (janela segura de 60 s).
W, H = 1080, 2400
BG = (245, 247, 250); CARD = (255, 255, 255); BORDER = (205, 212, 220)
TEXT = (32, 36, 42); MUTED = (105, 114, 125)
PANEL = (30, 30, 30); PTEXT = (235, 235, 235); PMUTED = (165, 165, 165)
GREEN = (78, 201, 176); RED = (196, 43, 28); PBORDER = (70, 70, 70)
OK = (22, 128, 92); OKBG = (228, 245, 238)
WARN = (154, 92, 0); WARNBG = (253, 243, 222)

def font(size, bold=False):
    name = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    return ImageFont.truetype(f"/usr/share/fonts/truetype/dejavu/{name}", size)

img = Image.new("RGB", (W, H), BG)
d = ImageDraw.Draw(img)
# fundo: Gemini aberto
d.rectangle([0, 0, W, 90], fill=(255, 255, 255))
d.text((36, 22), "02:39", font=font(44, True), fill=TEXT)
d.text((W - 260, 22), "5G  85%", font=font(44), fill=TEXT)
d.text((48, 300), "Gemini", font=font(64, True), fill=TEXT)
d.rounded_rectangle([48, 430, 800, 620], 36, fill=CARD, outline=BORDER, width=2)
d.text((96, 490), "Olá! Como posso ajudar?", font=font(46), fill=TEXT)

# painel compacto de controle (inalterado)
px0, py0, px1, py1 = 72, 110, W - 72, 110 + 132
d.rounded_rectangle([px0 + 4, py0 + 10, px1 + 4, py1 + 10], 66, fill=(0, 0, 0))
d.rounded_rectangle([px0, py0, px1, py1], 66, fill=PANEL, outline=PBORDER, width=3)
d.ellipse([px0 + 36, py0 + 52, px0 + 64, py0 + 80], fill=GREEN)
d.text((px0 + 78, py0 + 40), "Controlando", font=font(36, True), fill=GREEN)
# Layout medido (fechamento 1.4.8): Ocultar terminava atras do
# botao Parar e ficava cortado. Agora Parar fica a direita,
# Ocultar alinhado a direita com folga antes dele, e o
# contador ocupa o meio sem sobrepor nenhum dos dois.
bx0, by0, bx1, by1 = px1 - 232, py0 + 10, px1 - 12, py1 - 10
hide_font = font(30)
hide_w = d.textlength("Ocultar", font=hide_font)
hide_x = bx0 - 24 - hide_w
actions = "3 ações·00:35"
actions_font = font(30)
actions_w = d.textlength(actions, font=actions_font)
actions_x = px0 + 330
assert actions_x + actions_w + 16 <= hide_x, (
    f"contador sobrepoe Ocultar: {actions_x + actions_w} > {hide_x}")
assert hide_x + hide_w + 24 <= bx0, "Ocultar atras do Parar"
print(f"painel: contador {actions_x:.0f}-{actions_x + actions_w:.0f} "
      f"ocultar {hide_x:.0f}-{hide_x + hide_w:.0f} "
      f"parar {bx0}-{bx1}")
d.text((actions_x, py0 + 46), actions, font=actions_font, fill=PTEXT)
d.text((hide_x, py0 + 48), "Ocultar", font=hide_font, fill=PMUTED)
d.rounded_rectangle([bx0, by0, bx1, by1], 24, fill=RED)
d.text((bx0 + 42, by0 + 26), "Parar", font=font(42, True), fill=(255, 255, 255))

# cartao do fluxo 1.4.8
cx0, cy0, cx1 = 48, 700, W - 48
d.rounded_rectangle([cx0, cy0, cx1, cy0 + 980], 36, fill=CARD,
                    outline=BORDER, width=2)
d.text((cx0 + 48, cy0 + 44), "Novidade 1.4.8", font=font(40, True), fill=OK)
d.text((cx0 + 48, cy0 + 110), "Frente desconhecida não trava", font=font(52, True), fill=TEXT)
d.text((cx0 + 48, cy0 + 180), "o toque no alvo recém-aberto", font=font(52, True), fill=TEXT)

steps = [
    ("1", "Abre o alvo e registra na sessão",
     "espera a tela assentar (~1,2 s)"),
    ("2", "Detecção volta null? Reconfere",
     "0,7 s + 0,9 s + 1,2 s antes de bloquear"),
    ("3", "Ainda null: janela de 60 s",
     "vale só pro alvo que acabamos de abrir"),
]
y = cy0 + 300
for num, title, sub in steps:
    d.ellipse([cx0 + 48, y, cx0 + 128, y + 80], fill=OK)
    d.text((cx0 + 76, y + 14), num, font=font(44, True), fill=(255, 255, 255))
    d.text((cx0 + 160, y - 4), title, font=font(44, True), fill=TEXT)
    d.text((cx0 + 160, y + 56), sub, font=font(38), fill=MUTED)
    y += 170

# aviso honesto no chat
ay = y + 10
d.rounded_rectangle([cx0 + 48, ay, cx1 - 48, ay + 130], 28, fill=OKBG)
d.text((cx0 + 88, ay + 22), "Frente desconhecida na detecção; agindo", font=font(36), fill=TEXT)
d.text((cx0 + 88, ay + 70), "no app-alvo recém-aberto (janela de 60 s).", font=font(36), fill=TEXT)

# bloqueios que continuam
by = cy0 + 1060
d.rounded_rectangle([cx0, by, cx1, by + 430], 36, fill=WARNBG,
                    outline=BORDER, width=2)
d.text((cx0 + 48, by + 40), "Continua bloqueando", font=font(44, True), fill=WARN)
blocks = [
    "Outro app identificado na frente",
    "Frente null tarde demais / sem alvo",
    "WhatsApp, banco, Configurações, senha",
]
y = by + 130
for b in blocks:
    d.line([cx0 + 60, y + 12, cx0 + 92, y + 44], fill=RED, width=8)
    d.line([cx0 + 92, y + 12, cx0 + 60, y + 44], fill=RED, width=8)
    d.text((cx0 + 130, y), b, font=font(40), fill=TEXT)
    y += 92

img.save("/home/hatch/workspace/your_files/previa-1.4.8-frente-null.png")
print("ok")
