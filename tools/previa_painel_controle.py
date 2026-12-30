from PIL import Image, ImageDraw, ImageFont

W, H = 1080, 2400
BG = (245, 247, 250); CARD = (255, 255, 255); BORDER = (205, 212, 220)
TEXT = (32, 36, 42); MUTED = (105, 114, 125); ACCENT = (0, 122, 204)
PANEL = (30, 30, 30); PTEXT = (235, 235, 235); PMUTED = (165, 165, 165)
GREEN = (78, 201, 176); RED = (196, 43, 28); PBORDER = (70, 70, 70)

def font(size, bold=False):
    name = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    return ImageFont.truetype(f"/usr/share/fonts/truetype/dejavu/{name}", size)

img = Image.new("RGB", (W, H), BG)
d = ImageDraw.Draw(img)
# fundo: outro app aberto (ex.: Gemini), como o MK ve
d.rectangle([0, 0, W, 90], fill=(255, 255, 255))
d.text((36, 22), "01:12", font=font(44, True), fill=TEXT)
d.text((W - 260, 22), "5G  87%", font=font(44), fill=TEXT)
d.text((48, 150), "Gemini", font=font(64, True), fill=TEXT)
d.rounded_rectangle([48, 320, 760, 560], 36, fill=CARD, outline=BORDER, width=2)
d.text((96, 370), "Olá! Como posso ajudar?", font=font(46), fill=TEXT)
d.rounded_rectangle([300, 720, 1032, 1080], 36, fill=(232, 240, 254))
for i, line in enumerate(["Cria o código de um app de",
                          "calculadora com interface",
                          "bonita"]):
    d.text((348, 780 + i * 72), line, font=font(46), fill=TEXT)
d.rounded_rectangle([48, 2140, 1032, 2290], 75, fill=CARD, outline=BORDER, width=2)
d.text((110, 2184), "Peça ao Gemini", font=font(46), fill=MUTED)

# painel flutuante (overlay) no topo, sobre o outro app
px0, py0, px1, py1 = 48, 120, W - 48, 120 + 560
d.rounded_rectangle([px0 + 6, py0 + 14, px1 + 6, py1 + 14], 40, fill=(0, 0, 0))
d.rounded_rectangle([px0, py0, px1, py1], 40, fill=PANEL, outline=PBORDER, width=3)
# icone vetorial: cursor/toque
cx, cy = px0 + 84, py0 + 84
d.ellipse([cx - 30, cy - 30, cx + 30, cy + 30], outline=GREEN, width=7)
d.ellipse([cx - 9, cy - 9, cx + 9, cy + 9], fill=GREEN)
d.text((px0 + 150, py0 + 44), "IA controlando o celular",
       font=font(52, True), fill=PTEXT)
# estado + rodada + tempo
d.ellipse([px0 + 56, py0 + 160, px0 + 84, py0 + 188], fill=GREEN)
d.text((px0 + 108, py0 + 140), "Controlando", font=font(48, True), fill=GREEN)
d.text((px0 + 520, py0 + 140), "Rodada 7 de 100", font=font(48), fill=PTEXT)
d.text((px0 + 56, py0 + 232), "Última ação: Digitando no Gemini",
       font=font(44), fill=PTEXT)
d.text((px0 + 56, py0 + 304), "Tempo: 01:23 · Aguardando a IA...",
       font=font(40), fill=PMUTED)
# botao Parar (>=48dp)
bx0, by0, bx1, by1 = px0 + 56, py1 - 176, px1 - 56, py1 - 44
d.rounded_rectangle([bx0, by0, bx1, by1], 28, fill=RED)
# icone parar (quadrado)
d.rectangle([W // 2 - 150, by0 + 42, W // 2 - 102, by0 + 90], fill=(255, 255, 255))
t = "Parar"
d.text((W // 2 - 70, by0 + 32), t, font=font(56, True), fill=(255, 255, 255))

img.save("/home/hatch/workspace/your_files/previa-1.4.3-painel-controle.png")
print("ok")
