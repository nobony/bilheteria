# Etapa 4: reserva temporária

Situação: **concluída** em 24/12/2026. Quem conferiu as correções não as escreveu: leu a diferença e repetiu os testes, a instalação e a atualização.

## Problema

Marcar um lugar no mapa não o segurava. Quem demorava para entrar na conta ou escrever o nome podia perder o lugar só ao confirmar.

## O que mudou

- "Guardar lugares" segura a escolha por 10 minutos, com contagem regressiva. Depois vêm "Confirmar" ou "Trocar lugares". Recarregar a página recupera o que estava guardado.
- Os outros veem o lugar como ocupado. Quando o prazo acaba, ele volta a ficar livre sozinho.
- A compra pela API não mudou de formato.
- Com uma compra sem resposta, o botão continua tentando a mesma compra, com o mesmo código. A consulta periódica não troca a seleção pelos lugares guardados; como antes, só tira dela o que outra pessoa ocupou.

## Decisões

- [Reserva temporária do assento](../decisoes/014-reserva-temporaria.md)

## O que as verificações acharam

| Achado | Quem achou | Gravidade | Situação |
|---|---|---|---|
| Tirar o evento de cartaz no meio de uma compra dava `500`: a API relia a guarda depois de gravar e não a encontrava | teste que já existia (`AdministracaoConcorrenteTest`), durante a escrita | alta | resolvido: a resposta sai do que foi gravado |
| Com a compra em dúvida, a consulta periódica trocava os lugares escolhidos pelos guardados, sem avisar | revisão | BLOCKING | resolvido na tela |
| Uma API invadida podia gravar prazo infinito: o lugar ficava preso para sempre e o `GET` quebrava | segurança | baixa | resolvido: o banco limita o prazo a 1 hora (V6) |
| Nenhum teste falhava se os lugares antigos fossem soltos antes de guardar os novos | revisão | teste que faltava | resolvido: duas pessoas trocando de lugar entre si |
| Soltar e guardar de novo, ou passar por outra sessão, recomeça os 10 minutos | segurança | baixa | aceito, nos [limites atuais](../../README.md#limites-atuais) |
| Uma API invadida pode pôr na tabela um lugar de outra sala, e a sessão parece esgotada | segurança | baixa | aceito: ela já poderia fazer o mesmo inserindo vendas |
| 50 pedidos simultâneos da mesma conta atrasam os outros (mediana de 27 ms para 336 ms), sem parar o site | segurança | baixa | aceito: o limite de pedidos é a etapa 6 |

## Provas

| Afirmação | Como repetir |
|---|---|
| As regras e as disputas passam | `./mvnw test`: 225 testes sem falha em 24/12/2026 |
| As telas compilam | `cd web && npm ci && npm run build` |
| Guardar vários lugares em um comando só pode dar *deadlock* | reproduzido uma vez em 24/12/2026 com duas conexões `psql` em uma tabela de ensaio; o script não foi guardado |
| Soltar os antigos antes de guardar os novos dá *deadlock* | mover `soltarOsOutros` para antes do laço e rodar `ReservaTemporariaTest`: falhou em 3 de 3 rodadas em 24/12/2026 |
| Com a compra em dúvida, a seleção fica; depois do F5 também, e sai uma compra só | medido uma vez em 24/12/2026, no Edge com Playwright, com roteiros que não estão no repositório |

Medido uma vez em 24/12/2026, com roteiros que não estão no repositório:

- Disputa de 40 s com 20 pessoas: cerca de 32 mil respostas, nenhum erro `5xx`, 21 compras inteiras.
- Caos de 40 s, derrubando conexões e reiniciando o banco uma vez: 33 respostas `503`, nenhum `500`, 58 compras inteiras.
- Nas duas: nenhuma venda dupla, nenhuma compra pela metade, ninguém com mais de uma guarda.
- Sabotagem: os testes perceberam 7 de 8 proteções retiradas. A oitava era a ordem de soltar os antigos, que agora tem teste.
- Atualização da versão `a9345ed` direto para esta: 0 de 1.044 reservas e 0 de 55 sessões alteradas, e a segunda execução do playbook deu `changed=0`. Do zero, `changed=8` e depois `changed=0`. O `testar-imagem.sh` passou.

## O que não deu certo

- O plano era guardar os lugares em um comando só e contar as linhas. Isso permitia *deadlock*, e virou um comando por lugar.

## O que ficou de fora

- A tela não tem teste automático. Ela foi aberta no Edge, com Playwright, na revisão e na correção. A imagem `docs/imagens/lugares.png` é da versão anterior.
- Não foram verificados: leitor de tela real, outros navegadores, os 10 minutos reais, a mudança de preço (`412`) pela tela e a API antiga e a nova juntas.
- Os [limites atuais](../../README.md#limites-atuais).
