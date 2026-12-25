# ChuvaAí — histórico

## 1.6 (25/12/2026)
Reforço da notificação fixa de atualização, que não chegou no POCO:
alarme encadeado que acorda mesmo em repouso (o repetido inexato era
atrasado pelo Doze/HyperOS), goAsync nos receivers pra o processo não
ser morto antes de conferir, trava de 5 min marcada só após conferir
com sucesso (falha de rede libera em 2 min), conferência junto do
tick da animação do widget com a tela acesa, canal novo de importância
alta visível na tela de bloqueio e aviso no app se as notificações
estiverem desligadas.

## 1.5 (25/12/2026)
Widget animado em quadros desenhados pelo app: sol com raios girando,
nuvem se mexendo, pingos caindo na chuva, nuvem escura com raio
piscando na tempestade e lua à noite. Quadro a cada ~1s só com a tela
acesa (alarme RTC não acorda o celular), atualização parcial só do
desenho. Mesma animação no cartão "Agora" do app.

## 1.4 (25/12/2026)
Correção da notificação de atualização que não chegava: a trava de 6h
segurava todas as conferências em segundo plano e o widget nem conferia.
Agora confere a cada 15 min (alarme econômico), em todo ciclo do widget
(30 min) e da vigia de chuva, e logo após atualizar o app; trava curta
de 15 min só contra repetição de rede.

## 1.3 (25/12/2026)
Widget com fundo transparente e borda laranja arredondada em volta das
informações (pedido de Diego comparando as capturas); opção de fundo
escuro com borda continua no app.

## 1.2 (25/12/2026)
Notificação fixa de atualização: o app confere versão nova em segundo
plano (6 em 6 horas, junto do vigia/widget e ao ligar o celular) e mostra
notificação que fica até tocar em Atualizar; som só na primeira vez por
versão. Tocar baixa o APK e abre o instalador do Android.

## 1.1 (25/12/2026)
Widget com fundo transparente (opção de fundo escuro no app), cartão no
aplicativo ensinando a adicionar o widget na tela inicial com botão de
fixar e passo a passo, e passo do widget no tutorial.

## 1.0 (25/12/2026)
Primeira versão: veredito de chuva e guarda-chuva, agora, próximas 2h de
15 em 15 min, radar ao vivo animado, 24h hora a hora, 7 dias, avisos do
INMET filtrados pelo local, localização exata (rua/bairro via Nominatim),
alerta de chuva chegando em segundo plano, widget de tela inicial,
tutorial guiado, APK com update automático na Cloudflare do Diego.
