# ChuvaAí 🌦️

**Vai chover aí?** O ChuvaAí responde direto: se vai chover onde você está, que horas começa e para, quanto vai chover — e se é para levar guarda-chuva ou não. Sem textão, sem enrolação.

👉 **Usar agora:** https://chuvaai.diegovansaviscabal.workers.dev
📱 **Baixar o aplicativo Android:** https://chuvaai.diegovansaviscabal.workers.dev/ChuvaAi.apk

**Versão atual: 1.33** (26/12/2026) — data de hoje no widget aparecendo após atualizar (layout novo força o launcher a redesenhar). Animação e relógio do widget sem mudança. Antes, a 1.32 colocou a data no widget e a 1.31 trouxe atualização sem botão Depois.

## Para quem é

Para qualquer pessoa que precisa saber se vai chover de verdade: quem trabalha na rua, quem vai sair de casa, quem tem roupa no varal, quem vai pedalar, entregar, passear ou viajar. Nasceu em Maringá, PR, mas funciona em qualquer cidade.

## O que ele faz

- **Veredito direto** — "Chuva chegando", "Está chovendo agora" ou "Sem chuva nas próximas horas", com horário de começo e fim, quantidade em milímetros e chance em porcentagem.
- **Levar guarda-chuva ou não** — o aplicativo decide com você: levar, deixar na bolsa por precaução, ou sair sem.
- **Radar de chuva ao vivo** — mapa com a nuvem de chuva chegando, animação dos últimos minutos e o ponto de onde você está.
- **Próximas 2 horas de 15 em 15 minutos** — para saber se dá tempo de sair agora ou se é melhor esperar.
- **Temperatura no topo** — temperatura atual grande logo ao abrir, com condição, sensação e mínima/máxima do dia.
- **Barrinha rolável da temperatura** — faixa hora a hora das próximas 24 horas com a curva da temperatura subindo e descendo, desenhinho animado, hora e chance de chuva quando houver. É só arrastar pro lado.
- **Próximos 7 dias logo embaixo** — máxima/mínima, chance de chuva e milímetros, com solzinho, nuvem, raio e gotinha animados.
- **Próximas 2 horas e previsão hora a hora (24h)** — temperatura, chance de chuva e milímetros.
- **Avisos oficiais do INMET** — tempestade, chuvas intensas e outros avisos com severidade e validade, filtrados para o lugar onde você está.
- **Alerta de chuva chegando** — no aplicativo Android, o celular avisa cerca de 10 a 15 minutos antes de a chuva começar onde você está, com som e vibração que dá para desligar.
- **Aviso de sol forte** — pelo índice UV: quando o sol está forte de verdade, o aplicativo avisa direto ("passa protetor e procura sombra"), com o horário de pico. Em dia nublado ou chuvoso, nenhum alarme à toa.
- **Widget animado na tela inicial** — temperatura grande, condição, bairro e cidade onde você está, veredito de chuva e **relógio com segundos contando**, sem precisar abrir o aplicativo. O desenho muda sozinho conforme o clima e se mexe rápido, tipo desenho animado, mesmo com o aplicativo fechado: sol girando, pingos caindo na chuva, raio piscando na tempestade e lua com estrelas à noite. Fundo transparente com borda laranja (dá para trocar pelo fundo escuro no aplicativo). Quando o aplicativo atualiza, o widget atualiza junto, sem precisar remover e adicionar de novo. Quando o UV está alto, aparece discreto no widget: "☀️ UV 8 — protetor!".
- **Localização exata** — GPS com rua, número aproximado e bairro corretos, ou busca por qualquer cidade.
- **Tutorial guiado por marca** — na primeira entrada, um passo por vez com botão grande abrindo direto a tela certa do seu celular: notificações, alerta, bateria sem restrições, desativar os avisos de tempo do Google (pra ficar só o ChuvaAí avisando) e adicionar o widget (opcional). Funciona em Samsung, Motorola, Xiaomi/POCO/Redmi e Android puro, com os nomes exatos dos botões de cada marca — e o aplicativo reconhece sozinho o que já foi ligado, marcando verdinho e avançando.
- **Atualização automática que não some** — o aplicativo confere versão nova em segundo plano a cada 15 minutos e mostra a notificação de atualização até você tocar em **Atualizar**: se dispensar deslizando, ela volta em até 1 minuto. Ninguém fica com o aplicativo desatualizado sem saber.
- **Visual claro e clean** — céu azul suave, cartões brancos bem arredondados, texto escuro legível e botão principal azul grande em pílula, fácil de ler e de tocar. Nuvenzinha fofa própria animada: balançando na chuva, cinza no nublado, raio amarelo piscando na tempestade e solzinho girando/pulsando. Modo escuro continua como opção.
- **Mandar pra família** — botão de compartilhar no WhatsApp com a mensagem e o link de download já prontos.
- **Log de erros** — discreto no rodapé, guardado só no aparelho e sem dados pessoais, com botões de copiar e compartilhar pra correção quando algo der errado.

**Versão atual: 1.27** (25/12/2026) — visual claro e clean, temperatura no topo com barrinha rolável da curva, próximos 7 dias logo embaixo, desenhinho animados e widget no ritmo mais rápido que a tela inicial sustenta. Histórico completo em [`web/CHANGELOG.md`](web/CHANGELOG.md).

## Como instalar o aplicativo Android

1. Toque no link de download acima e baixe o `ChuvaAi.apk`.
2. Abra o arquivo baixado e toque em **Instalar**. Como ele vem de fora da Play Store, o Android pode pedir para permitir a instalação por aquela fonte — é uma vez só.
3. Se o Play Protect bloquear, abra **Play Store → foto de perfil → Play Protect → engrenagem**, desligue "Verificar apps com o Play Protect" só durante a instalação, instale e ligue de novo depois.
4. Ao abrir, siga o **tutorial guiado**: ele leva você, um passo por vez, a permitir **notificações** e **localização**, ligar o alerta, deixar a **bateria sem restrições**, desativar os avisos de tempo do Google e adicionar o **widget** (opcional) — com o caminho certo da marca do seu celular.

Não quer instalar? O site funciona no navegador, com a mesma previsão e radar. Só o alerta com a tela bloqueada e o widget são exclusivos do aplicativo.

## Fontes de dados (tudo grátis, sem chave)

- **Open-Meteo** — previsão atual, próximos 15 minutos, hora a hora, 7 dias e índice UV.
- **RainViewer** — imagens do radar de chuva.
- **INMET** — avisos meteorológicos oficiais do Brasil.
- **OpenStreetMap / Nominatim** — mapa do radar e rua/bairro da localização.

## Limites honestos

- Previsão é estimativa: pancada de verão pode nascer e morrer rápido, e o horário pode adiantar ou atrasar. O radar ao vivo é a melhor foto do momento.
- O alerta em segundo plano depende do Android: com a bateria restrita, o sistema pode atrasar a vigia. Por isso o aplicativo pede bateria sem restrições.
- A localização exata fica só no seu aparelho — nenhum endereço é gravado em servidor.
- Se uma fonte cair, o aplicativo mostra a última previsão baixada com o horário, em vez de inventar dado.

## Segurança

O APK da versão 1.18 foi analisado no VirusTotal (0/66 na época): https://www.virustotal.com/gui/file/a00783f694ccff2cf1254e1a7891e01d72123b31dc6af88df0cde8806c3d679a — o resultado vale para aquela versão do arquivo, não para a 1.27.

## Créditos

O ChuvaAí foi criado pelo **Diego Vansavis** junto com a **IA Muse** (Meta AI), a partir de uma necessidade real: saber de verdade se vai chover antes de sair para a rua. 🌦️
