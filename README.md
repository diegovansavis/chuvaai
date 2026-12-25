# ChuvaAí 🌦️

**Vai chover aí?** O ChuvaAí responde direto: se vai chover onde você está, que horas começa e para, quanto vai chover — e se é para levar guarda-chuva ou não. Sem textão, sem enrolação.

👉 **Usar agora:** https://chuvaai.diegovansaviscabal.workers.dev
📱 **Baixar o aplicativo Android:** https://chuvaai.diegovansaviscabal.workers.dev/ChuvaAi.apk

## Para quem é

Para qualquer pessoa que precisa saber se vai chover de verdade: quem trabalha na rua, quem vai sair de casa, quem tem roupa no varal, quem vai pedalar, entregar, passear ou viajar. Nasceu em Maringá, PR, mas funciona em qualquer cidade.

## O que ele faz

- **Veredito direto** — "Chuva chegando", "Está chovendo agora" ou "Sem chuva nas próximas horas", com horário de começo e fim, quantidade em milímetros e chance em porcentagem.
- **Levar guarda-chuva ou não** — o aplicativo decide com você: levar, deixar na bolsa por precaução, ou sair sem.
- **Radar de chuva ao vivo** — mapa com a nuvem de chuva chegando, animação dos últimos minutos e o ponto de onde você está.
- **Próximas 2 horas de 15 em 15 minutos** — para saber se dá tempo de sair agora ou se é melhor esperar.
- **Previsão hora a hora (24h) e de 7 dias** — temperatura, chance de chuva e milímetros.
- **Avisos oficiais do INMET** — tempestade, chuvas intensas e outros avisos com severidade e validade, filtrados para o lugar onde você está.
- **Alerta de chuva chegando** — no aplicativo Android, o celular avisa cerca de 10 a 15 minutos antes de a chuva começar onde você está, com som e vibração que dá para desligar.
- **Widget animado na tela inicial** — temperatura grande, condição, rua/bairro onde você está e o veredito de chuva, sem precisar abrir o aplicativo. O desenho muda sozinho conforme o clima: sol se mexendo, pingos caindo na chuva e raio piscando na tempestade. Fundo transparente com borda laranja (dá para trocar pelo fundo escuro no aplicativo).
- **Localização exata** — GPS com rua, número aproximado e bairro corretos, ou busca por qualquer cidade.
- **Atualização automática** — o aplicativo confere versão nova em segundo plano e mostra uma notificação fixa até você tocar em **Atualizar**, sem precisar abrir o aplicativo para descobrir.

**Versão atual: 1.5** (25/12/2026) — widget animado conforme o clima. Histórico completo em [`web/CHANGELOG.md`](web/CHANGELOG.md).

## Como instalar o aplicativo Android

1. Toque no link de download acima e baixe o `ChuvaAi.apk`.
2. Abra o arquivo baixado e toque em **Instalar**. Como ele vem de fora da Play Store, o Android pode pedir para permitir a instalação por aquela fonte — é uma vez só.
3. Se o Play Protect bloquear, abra **Play Store → foto de perfil → Play Protect → engrenagem**, desligue "Verificar apps com o Play Protect" só durante a instalação, instale e ligue de novo depois.
4. Ao abrir, permita **notificações** e **localização** para o alerta e o bairro exato funcionarem.
5. Para o alerta não atrasar, deixe a **bateria do ChuvaAí sem restrições** (o aplicativo mostra o caminho com um toque).
6. Para o widget: segure o dedo na tela inicial → **Widgets** → **ChuvaAí** → arraste para a tela.

Não quer instalar? O site funciona no navegador, com a mesma previsão e radar. Só o alerta com a tela bloqueada e o widget são exclusivos do aplicativo.

## Fontes de dados (tudo grátis, sem chave)

- **Open-Meteo** — previsão atual, próximos 15 minutos, hora a hora e 7 dias.
- **RainViewer** — imagens do radar de chuva.
- **INMET** — avisos meteorológicos oficiais do Brasil.
- **OpenStreetMap / Nominatim** — mapa do radar e rua/bairro da localização.

## Limites honestos

- Previsão é estimativa: pancada de verão pode nascer e morrer rápido, e o horário pode adiantar ou atrasar. O radar ao vivo é a melhor foto do momento.
- O alerta em segundo plano depende do Android: com a bateria restrita, o sistema pode atrasar a vigia. Por isso o aplicativo pede bateria sem restrições.
- A localização exata fica só no seu aparelho — nenhum endereço é gravado em servidor.
- Se uma fonte cair, o aplicativo mostra a última previsão baixada com o horário, em vez de inventar dado.

## Créditos

O ChuvaAí foi criado pelo **Diego Vansavis** junto com a **IA Muse** (Meta AI), a partir de uma necessidade real: saber de verdade se vai chover antes de sair para a rua. 🌦️
