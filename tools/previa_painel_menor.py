#!/usr/bin/env python3
"""Previa 1.4.8 rodada 3: painel compacto fiel ao app.

Painel 372x48dp (era 340), linha curta "3 acoes - 00:35"
(aguardando virou estado), respiro >= 8dp entre estado,
contador, Ocultar e Parar, relogio inteiro sem truncar.
Escala POCO: 1080px / 2.75 = 393dp; 1dp = 2.75px,
8dp = 22px. Todas as larguras sao medidas com a fonte
real e conferidas por assert antes de desenhar.

Uso:
  previa_painel_menor.py          grava PNG+SVG (preview/ e
                                  your_files/); se o ambiente
                                  nao deixar gravar, imprime
                                  o PNG em base64 no stdout
  previa_painel_menor.py png      imprime o PNG em base64
  previa_painel_menor.py svg      imprime o SVG

Neste ambiente processo filho (python) nao grava arquivo:
o PNG entregue saiu do SVG gerado aqui convertido com
ffmpeg (sem python no caminho da escrita):
  ffmpeg -y -i preview/previa-painel-controle-1.4.8.svg \\
      -vf scale=1080:2400 preview/previa-painel-controle-1.4.8.png
  cp preview/previa-painel-controle-1.4.8.png \\
      ~/workspace/your_files/
"""
import base64
import io
import sys

from PIL import Image, ImageDraw, ImageFont

W, H = 1080, 2400
SCALE = 2.75  # px por dp no POCO
GAP = int(8 * SCALE)  # respiro minimo: 8dp = 22px
BG = (245, 247, 250)
CARD = (255, 255, 255)
BORDER = (205, 212, 220)
TEXT = (32, 36, 42)
MUTED = (105, 114, 125)
PANEL = (30, 30, 30)
PTEXT = (235, 235, 235)
GREEN = (78, 201, 176)
RED = (196, 43, 28)
PBORDER = (62, 62, 66)
HIDE_BG = (58, 58, 58)
HIDE_BORDER = (138, 138, 138)


def font(size, bold=False):
    name = "DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"
    return ImageFont.truetype(
        f"/usr/share/fonts/truetype/dejavu/{name}", size)


# --- layout do painel (mesmas medidas do app, em px) ---
# app: largura 372dp, altura 48dp, padding esq 12dp dir 8dp,
# estado 12sp, contador 11sp com padding 10dp de cada lado,
# Ocultar min 64x44dp, respiro 8dp, Parar 72x44dp.
PANEL_W = int(372 * SCALE)          # 1023
PANEL_H = int(48 * SCALE)           # 132
PX0 = (W - PANEL_W) // 2            # 28
PY0 = 110
PX1 = PX0 + PANEL_W
PY1 = PY0 + PANEL_H
PAD_L = int(12 * SCALE)             # 33
PAD_R = int(8 * SCALE)              # 22
STOP_W = int(72 * SCALE)            # 198
HIDE_W = int(64 * SCALE)            # 176
BTN_H = int(44 * SCALE)             # 121
BTN_Y0 = PY0 + (PANEL_H - BTN_H) // 2
BTN_Y1 = BTN_Y0 + BTN_H
STOP_X1 = PX1 - PAD_R
STOP_X0 = STOP_X1 - STOP_W
HIDE_X1 = STOP_X0 - GAP
HIDE_X0 = HIDE_X1 - HIDE_W

STATE = "Controlando"
LINE = "3 ações · 00:35"
STATE_FONT = font(33, True)         # 12sp
LINE_FONT = font(30)                # 11sp
HIDE_FONT = font(30)                # 11sp
STOP_FONT = font(36, True)          # 13sp

_measure = ImageDraw.Draw(Image.new("RGB", (8, 8)))
DOT = 28
STATE_X = PX0 + PAD_L + DOT + 11
STATE_W = _measure.textlength(STATE, font=STATE_FONT)
STATE_END = STATE_X + STATE_W
LINE_X = STATE_END + int(10 * SCALE)
LINE_W = _measure.textlength(LINE, font=LINE_FONT)
LINE_END = LINE_X + LINE_W
HIDE_TW = _measure.textlength("Ocultar", font=HIDE_FONT)
STOP_TW = _measure.textlength("Parar", font=STOP_FONT)

# Respiro >= 8dp em tudo e 00:35 inteiro (nada sobrepoe).
assert LINE_X - STATE_END >= GAP, "estado-contador sem respiro"
assert HIDE_X0 - LINE_END >= GAP, (
    f"contador encosta no Ocultar: fim {LINE_END:.0f}, "
    f"Ocultar comeca {HIDE_X0}, respiro "
    f"{(HIDE_X0 - LINE_END) / SCALE:.1f}dp < 8dp")
assert STOP_X0 - HIDE_X1 >= GAP, "Ocultar-Parar sem respiro"
assert PX1 - STOP_X1 >= GAP, "Parar-borda sem respiro"
assert HIDE_TW + 2 * GAP <= HIDE_W, "Ocultar nao cabe no botao"
assert STOP_TW + 2 * GAP <= STOP_W, "Parar nao cabe no botao"
print(f"painel {PANEL_W}x{PANEL_H}px ({PANEL_W / SCALE:.0f}dp) "
      f"estado {STATE_X}-{STATE_END:.0f} "
      f"contador {LINE_X:.0f}-{LINE_END:.0f} "
      f"respiro contador-Ocultar "
      f"{(HIDE_X0 - LINE_END) / SCALE:.1f}dp "
      f"ocultar {HIDE_X0}-{HIDE_X1} parar {STOP_X0}-{STOP_X1}",
      file=sys.stderr)


def draw_png():
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, W, 90], fill=(255, 255, 255))
    d.text((36, 22), "01:50", font=font(44, True), fill=TEXT)
    d.text((W - 260, 22), "5G  85%", font=font(44), fill=TEXT)
    d.text((72, 420), "Gemini", font=font(64, True), fill=TEXT)
    d.rounded_rectangle([72, 580, 820, 820], 36, fill=CARD,
                        outline=BORDER, width=2)
    d.text((120, 650), "Olá! Como posso ajudar?",
           font=font(46), fill=TEXT)
    d.rounded_rectangle([72, 2140, 1008, 2290], 75, fill=CARD,
                        outline=BORDER, width=2)
    d.text((134, 2184), "Peça ao Gemini", font=font(46),
           fill=MUTED)

    # estado 1: painel compacto 372x48dp
    d.rounded_rectangle([PX0 + 4, PY0 + 10, PX1 + 4, PY1 + 10],
                        66, fill=(0, 0, 0))
    d.rounded_rectangle([PX0, PY0, PX1, PY1], 66, fill=PANEL,
                        outline=PBORDER, width=3)
    cy = (PY0 + PY1) // 2
    d.ellipse([PX0 + PAD_L, cy - DOT // 2,
               PX0 + PAD_L + DOT, cy + DOT // 2], fill=GREEN)
    d.text((STATE_X, cy - 24), STATE, font=STATE_FONT,
           fill=GREEN)
    d.text((LINE_X, cy - 21), LINE, font=LINE_FONT, fill=PTEXT)
    d.rounded_rectangle([HIDE_X0, BTN_Y0, HIDE_X1, BTN_Y1], 60,
                        fill=HIDE_BG, outline=HIDE_BORDER,
                        width=3)
    d.text(((HIDE_X0 + HIDE_X1 - HIDE_TW) / 2, cy - 21),
           "Ocultar", font=HIDE_FONT, fill=(255, 255, 255))
    d.rounded_rectangle([STOP_X0, BTN_Y0, STOP_X1, BTN_Y1], 24,
                        fill=RED)
    d.text(((STOP_X0 + STOP_X1 - STOP_TW) / 2, cy - 26),
           "Parar", font=STOP_FONT, fill=(255, 255, 255))
    d.text((72, PY1 + 36), "Painel compacto (1.4.8)",
           font=font(40, True), fill=MUTED)

    # estado 2: oculto, reabrir 44dp (121px) na borda
    oy = 1080
    d.text((72, oy - 80), "Oculto: só o botão de reabrir (44dp)",
           font=font(40, True), fill=MUTED)
    rx0, ry0, rx1, ry1 = W - 121, oy, W, oy + 121
    d.rounded_rectangle([rx0, ry0, rx1 + 40, ry1], 34,
                        fill=PANEL, outline=PBORDER, width=3)
    d.polygon([(rx0 + 78, ry0 + 34), (rx0 + 78, ry0 + 87),
               (rx0 + 40, ry0 + 60)], fill=(255, 255, 255))
    d.text((72, oy + 170), "Toca nele e o painel volta,",
           font=font(42), fill=TEXT)
    d.text((72, oy + 232), "com o Parar acessível.",
           font=font(42), fill=TEXT)
    return img


def svg_text():
    cy = (PY0 + PY1) // 2
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="540" height="1200" viewBox="0 0 1080 2400" font-family="DejaVu Sans, sans-serif">
  <rect width="1080" height="2400" fill="#F5F7FA"/>
  <rect width="1080" height="90" fill="#FFFFFF"/>
  <text x="36" y="66" font-size="44" font-weight="bold" fill="#20242A">01:50</text>
  <text x="820" y="66" font-size="44" fill="#20242A">5G  85%</text>
  <text x="72" y="484" font-size="64" font-weight="bold" fill="#20242A">Gemini</text>
  <rect x="72" y="580" width="748" height="240" rx="36" fill="#FFFFFF" stroke="#CDD4DC" stroke-width="2"/>
  <text x="120" y="696" font-size="46" fill="#20242A">Olá! Como posso ajudar?</text>
  <!-- Painel compacto 372x48dp ({PANEL_W}x{PANEL_H}px @2.75), respiro &gt;= 8dp, 00:35 inteiro -->
  <rect x="{PX0 + 4}" y="{PY0 + 10}" width="{PANEL_W}" height="{PANEL_H}" rx="66" fill="#000000"/>
  <rect x="{PX0}" y="{PY0}" width="{PANEL_W}" height="{PANEL_H}" rx="66" fill="#1E1E1E" stroke="#3E3E42" stroke-width="3"/>
  <circle cx="{PX0 + PAD_L + DOT // 2}" cy="{cy}" r="{DOT // 2}" fill="#4EC9B0"/>
  <text x="{STATE_X}" y="{cy + 12}" font-size="33" font-weight="bold" fill="#4EC9B0">{STATE}</text>
  <text x="{LINE_X:.0f}" y="{cy + 11}" font-size="30" fill="#EBEBEB">{LINE}</text>
  <!-- Ocultar 64x44dp, respiro de 8dp ate o Parar -->
  <rect x="{HIDE_X0}" y="{BTN_Y0}" width="{HIDE_W}" height="{BTN_H}" rx="60" fill="#3A3A3A" stroke="#8A8A8A" stroke-width="3"/>
  <text x="{(HIDE_X0 + HIDE_X1) // 2}" y="{cy + 11}" font-size="30" fill="#FFFFFF" text-anchor="middle">Ocultar</text>
  <!-- Parar 72x44dp -->
  <rect x="{STOP_X0}" y="{BTN_Y0}" width="{STOP_W}" height="{BTN_H}" rx="24" fill="#C42B1C"/>
  <text x="{(STOP_X0 + STOP_X1) // 2}" y="{cy + 13}" font-size="36" font-weight="bold" fill="#FFFFFF" text-anchor="middle">Parar</text>
  <text x="72" y="{PY1 + 72}" font-size="40" font-weight="bold" fill="#69727D">Painel compacto (1.4.8)</text>
  <!-- Oculto: reabrir 44x44dp (121x121px) -->
  <text x="72" y="1000" font-size="40" font-weight="bold" fill="#69727D">Oculto: só o botão de reabrir (44dp)</text>
  <path d="M959 1080 h121 v121 h-121 a34 34 0 0 1 0 -121" fill="#1E1E1E" stroke="#3E3E42" stroke-width="3"/>
  <polygon points="1037,1114 1037,1167 999,1140" fill="#FFFFFF"/>
  <text x="72" y="1292" font-size="42" fill="#20242A">Toca nele e o painel volta,</text>
  <text x="72" y="1354" font-size="42" fill="#20242A">com o Parar acessível.</text>
  <rect x="72" y="2140" width="936" height="150" rx="75" fill="#FFFFFF" stroke="#CDD4DC" stroke-width="2"/>
  <text x="134" y="2230" font-size="46" fill="#69727D">Peça ao Gemini</text>
</svg>
"""


def main():
    mode = sys.argv[1] if len(sys.argv) > 1 else ""
    if mode == "svg":
        sys.stdout.write(svg_text())
        return
    img = draw_png()
    if mode == "png":
        buf = io.BytesIO()
        img.save(buf, format="PNG")
        sys.stdout.write(
            base64.b64encode(buf.getvalue()).decode())
        return
    try:
        img.save("/home/hatch/workspace/code-mobile-mk/preview/"
                 "previa-painel-controle-1.4.8.png")
        img.save("/home/hatch/workspace/your_files/"
                 "previa-painel-controle-1.4.8.png")
        with open("/home/hatch/workspace/code-mobile-mk/"
                  "preview/previa-painel-controle-1.4.8.svg",
                  "w", encoding="utf-8") as fh:
            fh.write(svg_text())
        print("ok")
    except PermissionError:
        # Neste ambiente o processo filho nao grava arquivo:
        # base64 no stdout, o shell grava (padrao do build).
        buf = io.BytesIO()
        img.save(buf, format="PNG")
        sys.stdout.write(
            base64.b64encode(buf.getvalue()).decode())


if __name__ == "__main__":
    main()
