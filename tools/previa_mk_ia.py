from PIL import Image, ImageDraw, ImageFont
import textwrap

W, H = 1080, 2400
BG = (30, 30, 30); CARD = (37, 37, 38); BORDER = (70, 70, 70)
TEXT = (235, 235, 235); MUTED = (160, 160, 160); ACCENT = (0, 122, 204)
GREEN = (78, 201, 176); DARK = (20, 20, 20); CHIP = (58, 61, 65)

def font(size, bold=False):
    name = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    return ImageFont.truetype(f"/usr/share/fonts/truetype/dejavu/{name}", size)

img = Image.new("RGB", (W, H), BG)
d = ImageDraw.Draw(img)
d.rectangle([0, 0, W, 90], fill=(0, 0, 0))
d.text((36, 22), "14:03", font=font(44, True), fill=TEXT)
d.text((W - 260, 22), "5G  82%", font=font(44), fill=TEXT)
d.rectangle([0, 90, W, 240], fill=(60, 60, 60))
d.text((48, 138), "<", font=font(52, True), fill=TEXT)
d.text((120, 132), "Configurações", font=font(56, True), fill=TEXT)

x0, y0, x1 = 36, 330, W - 36
d.rounded_rectangle([x0, y0, x1, 1960], 28, fill=CARD, outline=BORDER, width=2)
y = y0 + 48
d.text((x0 + 44, y), "MK IA (offline)", font=font(54, True), fill=TEXT)
y += 110
d.text((x0 + 44, y), "Estado", font=font(44), fill=TEXT)
badge = "Desligada"
bw = d.textlength(badge, font=font(40, True)) + 56
d.rounded_rectangle([x1 - 44 - bw, y - 6, x1 - 44, y + 66], 36, fill=CHIP)
d.text((x1 - 44 - bw + 28, y + 4), badge, font=font(40, True), fill=MUTED)
y += 110
for line in textwrap.wrap(
        "Teu modelo treinado, rodando no celular pelo Termux, sem "
        "internet, sem chave e sem cota. O app nunca baixa o modelo "
        "sozinho: tu escolhe o arquivo .gguf e aperta Ligar.", 38):
    d.text((x0 + 44, y), line, font=font(40), fill=MUTED); y += 56
y += 28
d.text((x0 + 44, y), "Tamanho do modelo", font=font(40, True), fill=MUTED)
y += 76
mid = (x0 + x1) // 2
d.rounded_rectangle([x0 + 44, y, mid - 12, y + 104], 52, fill=ACCENT)
d.text((x0 + 190, y + 26), "MK IA 7B", font=font(44, True), fill=(255, 255, 255))
d.rounded_rectangle([mid + 12, y, x1 - 44, y + 104], 52, fill=CHIP)
d.text((mid + 160, y + 26), "MK IA 3B", font=font(44), fill=TEXT)
y += 140
for line in textwrap.wrap(
        "Usa uns 5 a 6 GB de RAM. Feche outros apps antes e espere "
        "esquentar um pouco.", 40):
    d.text((x0 + 44, y), line, font=font(40), fill=MUTED); y += 56
y += 24
d.text((x0 + 44, y), "Arquivo do modelo (.gguf)", font=font(40, True), fill=MUTED)
y += 76
d.rounded_rectangle([x0 + 44, y, x1 - 44, y + 104], 16, fill=DARK, outline=BORDER)
d.text((x0 + 72, y + 28), "/storage/emulated/0/Download/mk-ia-7b.gguf",
       font=font(36), fill=MUTED)
y += 140
d.rounded_rectangle([x0 + 44, y, x1 - 44, y + 104], 16, fill=CHIP)
t = "Escolher arquivo .gguf"
d.text(((W - d.textlength(t, font=font(42))) / 2, y + 26), t,
       font=font(42), fill=TEXT)
y += 152
d.rounded_rectangle([x0 + 44, y, mid - 12, y + 120], 16, fill=ACCENT)
d.text((x0 + 210, y + 32), "Ligar", font=font(48, True), fill=(255, 255, 255))
d.rounded_rectangle([mid + 12, y, x1 - 44, y + 120], 16, fill=CHIP)
d.text((mid + 150, y + 32), "Desligar", font=font(48), fill=MUTED)
y += 168
for line in textwrap.wrap(
        "Servidor local no Termux, só neste aparelho: 127.0.0.1 porta "
        "8087. Desligar mata o servidor e libera a RAM.", 40):
    d.text((x0 + 44, y), line, font=font(38), fill=MUTED); y += 54

d.rectangle([0, H - 260, W, H - 190], fill=ACCENT)
d.text((28, H - 244), "API Pronto · MK IA desligada", font=font(36), fill=(255, 255, 255))
d.rectangle([0, H - 190, W, H], fill=(45, 45, 45))
for i, label in enumerate(["Arquivos", "Buscar", "Copiloto", "Skills", "Terminal", "Mais"]):
    cx = 90 + i * 180
    d.ellipse([cx - 34, H - 168, cx + 34, H - 100], outline=MUTED, width=5)
    tw = d.textlength(label, font=font(34))
    d.text((cx - tw / 2, H - 82), label, font=font(34), fill=MUTED)

import base64, io, sys
buf = io.BytesIO()
img.save(buf, format="PNG")
sys.stdout.write(base64.b64encode(buf.getvalue()).decode())
