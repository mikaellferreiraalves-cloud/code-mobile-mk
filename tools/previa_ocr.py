from PIL import Image, ImageDraw, ImageFont
import textwrap

W, H = 1080, 2400
BG = (30, 30, 30); CARD = (37, 37, 38); SHEET = (45, 45, 48)
BORDER = (70, 70, 70); TEXT = (235, 235, 235); MUTED = (165, 165, 165)
ACCENT = (0, 122, 204); GREEN = (78, 201, 176); CHIP = (58, 61, 65)
DIM = (18, 18, 18)

def font(size, bold=False):
    name = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    return ImageFont.truetype(f"/usr/share/fonts/truetype/dejavu/{name}", size)

def center(d, cx, y, t, f, fill):
    d.text((cx - d.textlength(t, font=f) / 2, y), t, font=f, fill=fill)

img = Image.new("RGB", (W, H), BG)
d = ImageDraw.Draw(img)
# status + header do chat (fundo esmaecido pelo modal)
d.rectangle([0, 0, W, 90], fill=(0, 0, 0))
d.text((36, 22), "15:24", font=font(44, True), fill=TEXT)
d.text((W - 260, 22), "5G  87%", font=font(44), fill=TEXT)
d.rectangle([0, 90, W, 240], fill=(60, 60, 60))
d.text((48, 132), "Copiloto", font=font(56, True), fill=TEXT)
d.rounded_rectangle([560, 126, 1032, 204], 39, fill=CHIP)
center(d, 796, 140, "MK IA 7B", font(40), TEXT)
# bolhas de conversa ao fundo
for i, (yy, txt) in enumerate([(320, "me ajuda com esse erro"),
                               (520, "Manda o print que eu leio.")]):
    x0 = 420 if i == 0 else 48
    x1 = 1032 if i == 0 else 700
    d.rounded_rectangle([x0, yy, x1, yy + 150], 24, fill=CARD, outline=BORDER)
    d.text((x0 + 36, yy + 48), txt, font=font(42), fill=MUTED)
# esmaece
overlay = Image.new("RGB", (W, H), (0, 0, 0))
img = Image.blend(img, overlay, 0.45)
d = ImageDraw.Draw(img)

# folha inferior (modal)
sy = 980
d.rounded_rectangle([24, sy, W - 24, 2050], 36, fill=SHEET, outline=BORDER, width=2)
d.rounded_rectangle([W // 2 - 60, sy + 28, W // 2 + 60, sy + 40], 6, fill=MUTED)
center(d, W // 2, sy + 84, "Enviar imagem como...", font(58, True), TEXT)
center(d, W // 2, sy + 168, "print-erro.jpg  ·  MK IA 7B", font(40), MUTED)
center(d, W // 2, sy + 232,
       "A MK IA não enxerga imagem: OCR é o recomendado.",
       font(38), GREEN)

cards = [
    ("OCR", "Offline", "Lê só o texto do print, no aparelho, sem internet.",
     ACCENT, True),
    ("Visão", "Nativa", "Manda a imagem pro modelo que enxerga.",
     CHIP, False),
    ("Híbrido", "Ambos", "Imagem + texto lido, juntos na mesma mensagem.",
     CHIP, False),
]
cy = sy + 330
cw = (W - 48 - 96 - 2 * 24) // 3
for i, (title, sub, desc, fill, sel) in enumerate(cards):
    x0 = 72 + i * (cw + 24)
    x1 = x0 + cw
    d.rounded_rectangle([x0, cy, x1, cy + 480], 28, fill=fill,
                        outline=GREEN if sel else BORDER, width=4 if sel else 2)
    cx = (x0 + x1) // 2
    col = (255, 255, 255) if sel else TEXT
    # icone vetorial simples por opcao
    if i == 0:  # documento com linhas
        d.rounded_rectangle([cx - 44, cy + 52, cx + 44, cy + 150], 8,
                            outline=col, width=6)
        for k in range(3):
            d.line([cx - 26, cy + 82 + k * 26, cx + 26, cy + 82 + k * 26],
                   fill=col, width=6)
    elif i == 1:  # imagem/montanha
        d.rounded_rectangle([cx - 52, cy + 52, cx + 52, cy + 150], 8,
                            outline=col, width=6)
        d.ellipse([cx - 34, cy + 68, cx - 12, cy + 90], outline=col, width=5)
        d.line([cx - 52, cy + 150, cx - 6, cy + 104, cx + 22, cy + 132,
                cx + 52, cy + 106], fill=col, width=6)
    else:  # camadas
        for k in range(2):
            yy = cy + 66 + k * 44
            d.polygon([(cx, yy), (cx + 56, yy + 30), (cx, yy + 60),
                       (cx - 56, yy + 30)], outline=col, width=6)
    center(d, cx, cy + 186, title, font(52, True), col)
    center(d, cx, cy + 256, sub, font(40, True),
           GREEN if not sel else (255, 255, 255))
    yy = cy + 318
    for line in textwrap.wrap(desc, 15):
        center(d, cx, yy, line, font(30), col if sel else MUTED)
        yy += 40

by = cy + 545
d.rounded_rectangle([72, by, W - 72, by + 110], 20, fill=CHIP)
center(d, W // 2, by + 28, "Cancelar", font(46), TEXT)

# composer ao fundo
d.rounded_rectangle([36, 2140, W - 36, 2300], 32, fill=CARD, outline=BORDER)
d.text((84, 2192), "Pergunte o que quiser", font=font(42), fill=MUTED)
d.ellipse([W - 196, 2166, W - 84, 2278], fill=ACCENT)
d.line([W - 140, 2246, W - 140, 2202], fill=(255, 255, 255), width=8)
d.line([W - 164, 2224, W - 140, 2198, W - 116, 2224],
       fill=(255, 255, 255), width=8)

img.save("/home/hatch/workspace/your_files/previa-1.4.2-ocr.png")
print("ok")
