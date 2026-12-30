---
name: Three.js do zero
category: 3D GRAPHICS
description: Cena, camera, luz e objetos Three.js que rodam no celular sem travar.
keywords: threejs 3d webgl cena camera luz objeto
---

# Three.js do zero

Cena, camera, luz e objetos Three.js que rodam no celular sem travar.

## Instruções

- Estrutura mínima: renderer, cena, camera perspectiva, luz ambiente + direcional, loop com delta.
- Limite pixelRatio a 2 no celular; resolucao cheia em tela densa derruba o FPS.
- Reutilize geometrias e materiais; objetos iguais viram InstancedMesh.
- Sombras: mapa pequeno (1024) e só nos objetos que precisam; sombra em tudo e caro.
- Controles de camera com toque (orbit) e limite de distancia/angulo para não se perder.
- Carregue modelos de forma assincrona com tela de carregando e tratamento de erro.
- Meça FPS no aparelho real, não só no PC; ajuste qualidade por um seletor simples.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
