# ChuvaAí — histórico

## 1.18 (25/12/2026)
Pacote final da versão que Diego considerou 100% funcional. Novo
aviso de sol forte pelo índice UV do Open-Meteo: quando o UV do dia
está alto, muito alto ou extremo (6 ou mais), o cartão do veredito
mostra "Sol forte hoje: passa protetor e procura sombra", com o
horário de pico; em dia nublado, chuvoso ou à noite, nenhum aviso.
No widget, discreto na linha de atualização ("☀️ UV 8 — protetor!"),
sem apertar o que já cabia. README do repositório público atualizado
e APK passado no VirusTotal.

## 1.17 (25/12/2026)
Compartilhar no WhatsApp abre o aplicativo de verdade pelo intent
nativo (WhatsApp → compartilhamento geral → mensagem copiável),
sem a página crua ERR_UNKNOWN_URL_SCHEME; links externos em geral
saem da WebView pelo intent certo. Novo log de erros discreto no
rodapé: script, rede e botão que falha, com data/hora e versão,
sem dados pessoais nem localização exata, só no aparelho, limite
de 100 com rotação, botões de copiar e compartilhar.

## 1.16 (25/12/2026)
Correção urgente (Diego testou a 1.15 no POCO: o botão amarelo
"Desativar avisos do Google" não fazia nada). Causa: o atalho direto
pro canal de clima usa IDs não documentados; no HyperOS a tela de
Configurações abre e fecha na hora quando o canal não existe, e a
falha era engolida em silêncio, sem cair no fallback. Agora é
cascata de verdade: canal direto (se voltar em menos de 1,5s, cai
sozinho na lista de notificações do Google), lista, detalhes do
app Google com aviso curto, e em último caso mensagem visível com
o caminho manual. Nunca botão morto, nunca falha em silêncio. A
interface web também reconhece APK anterior à 1.16 e mostra o
passo a passo manual em vez do atalho quebrado. Mesmo padrão
conferido nos outros botões do tutorial e cartões (notificações,
bateria, widget e compartilhar): todos com fallback visível.
Botões no estilo que Diego aprovou (captura da tela de aprovação
do Muse): principal azul vivo bem arredondado (pílula), texto
branco centralizado, largura cheia; secundário escuro arredondado
logo abaixo (Cancelar/Recusar/Depois/Pular). Testado primeiro no
ChuvaAí; se ficar bom, vira padrão dos próximos aplicativos.
Interface modernizada nesse mesmo espírito: fundo escuro elegante,
cartões bem arredondados, espaçamentos generosos e tipografia
limpa, mantendo veredito, radar, widget e tutorial como estavam.

## 1.15 (25/12/2026)
Pacote por marca no tutorial inteiro (complemento de Diego minutos
depois da 1.14, por isso versão nova em vez de republicar a mesma):
o aplicativo detecta fabricante e versão do Android e usa o caminho
certo de cada um — Samsung (One UI, incluindo ligar "Gerenciar
categorias de notificação de cada app" e tirar de "Aplicativos em
suspensão"), Motorola, Xiaomi/POCO/Redmi (HyperOS/MIUI, "Nenhuma
restrição" e "Início automático") e Android puro/genérico — com os
atalhos oficiais do Android como base e dicas com os nomes exatos
de cada marca em notificações, bateria, avisos do Google e widget.
Bateria: o reconhecimento de "sem restrições" é o oficial do
Android e vale igual marcando na tela da marca; a suspensão do
Samsung é separada e não dá pra detectar, então a dica ensina onde
tirar. Fallback gracioso sempre, sem travar.

## 1.14 (25/12/2026)
Passo do Google no tutorial e no cartão "Só o ChuvaAí avisando"
(pedido de Diego com captura da tela "Previsão do tempo" do Google):
o botão tenta levar direto ao canal de clima do aplicativo Google
(ACTION_CHANNEL_NOTIFICATION_SETTINGS com os IDs de clima mais
prováveis — o ID real não é público nem documentado, e o Android não
deixa listar os canais de outro aplicativo); se o aparelho não
reconhecer, cai na lista de notificações do Google com os nomes
exatos na tela ("Previsão do tempo" ou "Condições climáticas
atuais" → desligar "Mostrar notificações"). Ao voltar, confirmação
honesta com botão grande verde "✅ Já desativei" — o Android não
deixa ler o estado do canal de outro aplicativo, então nada de
fingir detecção automática: tocou, marca verdinho e o tutorial
avança sozinho, como nos outros passos.

## 1.13 (25/12/2026)
Tutorial reconhece sozinho ao voltar (pedido de Diego): clicou em
"Nenhuma restrição" na tela de bateria e voltou pro app, o passo ganha
✅ verdinho e o tutorial avança sozinho pro passo seguinte. Vale pros
outros passos detectáveis (notificações, alerta, widget). Se ainda
estiver restrito, o passo fica aberto com o botão pra tentar de novo.
Limite honesto: o Android não deixa o app fechar a tela de
Configurações; o retorno é o toque em voltar da pessoa.
Pacote de melhorias junto: cartão "Mandar pra família" com botão
Compartilhar no WhatsApp (mensagem pronta com link de download),
abertura instantânea mostrando a última previsão enquanto a nova
baixa, aviso sem internet/erro com botão grande "Tentar de novo" e
foco visível nos botões (acessibilidade).

## 1.12 (25/12/2026)
Correção do tutorial guiado: Diego abriu a 1.11 e o botão grande
amarelo aparecia como retângulo vazio, sem texto. Causa: no passo de
boas-vindas o botão de ação ficava escondido (hidden), mas o
display:block do .btn-grande vencia o [hidden] do navegador. Agora
[hidden] esconde de verdade em todo o aplicativo, o passo inicial tem
botão "Vamos começar" com texto, e o botão amarelo nunca aparece sem
texto em nenhum passo (conferidos também os cartões de widget,
Google, alerta, bateria e download).

## 1.11 (25/12/2026)
Tutorial guiado na primeira entrada (pedido de Diego): um passo por
vez com botão grande abrindo direto a tela certa do Android —
permitir notificações, ligar o alerta, bateria sem restrições,
desativar avisos do Google e adicionar o widget (opcional, com
"Pular o widget" claro, sem precisar rolar a tela principal até
embaixo). Marca ✅ no que já está feito quando dá pra detectar, não
repete depois de concluído/pulado e fica acessível no rodapé
("Ver o tutorial de novo"). O diálogo solto de bateria na abertura
saiu, porque o tutorial já cobre esse passo.

## 1.10 (25/12/2026)
Dois pedidos de Diego juntos numa versão só. (1) O aviso de versão
nova é redisparado a cada 1 minuto enquanto não atualizar: se
dispensar deslizando, em até 1 minuto ele volta — o deleteIntent
traz na hora quando o sistema avisa e o ciclo de 1 minuto (vigia em
primeiro plano + alarme sem wakeup, que não acorda o celular com a
tela apagada) cobre quando o HyperOS não avisa. Já na tela, não
empilha nem repete o som (som só na primeira aparição da versão).
Tocar em Atualizar pausa enquanto baixa/instala (folga curta de
2 min); cancelar ou falhar o download traz o aviso de volta pelo
ciclo; instalado, para de vez. (2) Relógio HH:MM:SS contando os
segundos dentro do widget, cabendo com desenhinho animado,
temperatura, condição, rua/bairro e veredito (tamanhos compactados,
veredito em 1 linha): segundos pelo mesmo redesenho parcial do
vigia, só com a tela acesa.

## 1.9 (25/12/2026)
Animação do widget rápida de verdade no aparelho: Diego gravou a tela
e os quadros continuavam lentos. O alarme de 250 ms era estrangulado
pelo Android/HyperOS (cota do setAndAllowWhileIdle). Agora quem anima
é o vigia de chuva, serviço em primeiro plano já existente, com
Handler de 250 ms (4 quadros por segundo) só com a tela acesa e
redesenho parcial; o alarme virou só reserva pra quando o vigia está
desligado. Junto vai a correção da 1.8 (aviso de update republicado
se dispensado), publicada minutos antes deste ajuste chegar.

## 1.8 (25/12/2026)
O aviso fixo de versão nova não some mais deslizando: Diego testou no
POCO e conseguiu fechar a notificação ongoing (Android/HyperOS novos
permitem dispensar). Agora a atualização pendente fica guardada e o
aviso é republicado na hora se for dispensado (deleteIntent) e em toda
conferência periódica (alarme, widget, vigia, tick da animação), quieto,
sem repetir o som. Ao tocar em Atualizar ele some enquanto baixa/instala
e, se a instalação for cancelada, volta depois de uma folga; instalado,
some de vez e não volta.

## 1.7 (25/12/2026)
Passo no tutorial e cartão permanente "Só o ChuvaAí avisando" pedindo
para desativar os avisos de tempo do Google: botão grande abre direto
as configurações de notificação do app Google, com passo a passo curto
("Condições climáticas atuais" → desligar "Mostrar notificações") e
caminho manual se o atalho falhar. "Já desativei"/"Depois" não repetem
o pedido toda abertura. Animação do widget bem mais rápida (4 quadros
por segundo, ciclo de 8 quadros) e animação do app acelerada, a pedido
de Diego — quadros estavam lentos demais.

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
