---
name: Performance 3D no celular
category: 3D GRAPHICS
description: FPS estavel em aparelho fraco: draw calls, textura e geometria sob controle.
keywords: performance fps 3d celular otimizacao draw call textura
---

# Performance 3D no celular

FPS estavel em aparelho fraco: draw calls, textura e geometria sob controle.

## Instruções

- Draw calls são o gargalo comum: junte objetos estaticos e reutilize materiais.
- Texturas em potencia de 2, tamanho conforme o usó (512/1024); textura 4K em objeto pequeno e desperdicio.
- LOD simples: troque por versão levê longe da camera ou esconda objetos distantes.
- Evite alocacao por frame (vetores temporarios reutilizados).
- Qualidade adaptativa: se FPS cair, reduza pixelRatio e sombras automaticamente.
- Teste no aparelho mais fraco disponivel, com o aparelho quente (throttling muda tudo).
- Perfil antes de otimizar: conte draw calls, triangulos e tempo de frame.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
