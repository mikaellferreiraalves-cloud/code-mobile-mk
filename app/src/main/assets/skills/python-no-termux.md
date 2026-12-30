---
name: Python no Termux
category: TERMUX E TERMINAL
description: Instalar e rodar Python no celular, com pip e limites do Android.
keywords: python termux pip script rodar celular
---

# Python no Termux

Instalar e rodar Python no celular, com pip e limites do Android.

## Instruções

- pkg install python; confira com python --version.
- pip install --user pacote; pacote com compilacao nativa pode falhar no Android.
- Prefira biblioteca padrão; dependência pesada pede alternativa leve.
- Script longo precisa de wake-lock e saida salva em log.
- Caminho de arquivo do celular via ~/storage após termux-setup-storage.
- Ambiente virtual (venv) quando projetos pedem versões diferentes.
- Erro de modulo faltando: confira se instalou no mesmo Python que executa.

## Ao terminar

- Diga o que foi feito, o que foi testado de verdade e o que ficou pendente.
- Se algo não deu para provar, marque como hipótese em vez de afirmar certeza.
