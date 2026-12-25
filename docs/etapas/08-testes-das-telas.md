# Etapa 8: testes automáticos das telas

Situação: concluída em 24/12/2026.

## Problema

As telas só eram conferidas à mão. Uma mudança podia quebrar a compra, ou trazer de volta um erro já corrigido, sem a CI perceber.

## O que mudou

Um navegador de verdade usa o site da imagem pronta, com PostgreSQL, por um comando (`bash scripts/testar-telas.sh IMAGEM`) e na CI, no job que já constrói a imagem. São 22 testes e mais um de preparo: caminhos principais, duas pessoas no mesmo lugar, prazo vencendo, os cinco casos da [etapa 2](02-login.md#o-que-ficou-de-fora), limite de tentativas e acessibilidade básica. A lista está em [testes.md](../testes.md#as-telas).

O navegador vem de uma imagem fixada pelo digest, e o script para com uma mensagem se ela e o pacote pedirem versões diferentes. O código do site não mudou. A imagem também não: o Playwright fica em `e2e/`, que a construção não copia.

## Decisões

[Decisão 20](../decisoes/020-testes-das-telas.md).

## O que as verificações acharam

A revisão e o ataque não acharam nada de gravidade média ou maior na segurança.

| Achado | Quem achou | Gravidade | Situação |
|---|---|---|---|
| Um teste procurava o texto "Em cartaz", que o link do topo já tem: não provava a publicação e falhava às vezes | revisão | bloqueava | passou a olhar o selo do evento |
| Sem teste: erro `5xx` no envio, clique duplo, total de dois lugares, cancelado na lista, mudança de preço, `visibilitychange` | revisão | lacuna | testados; a tabela de defeitos está em [Provas](#provas) |
| A imagem do navegador era escolhida só pela etiqueta, que pode mudar | segurança | baixa | fixada pelo digest; `npm ci --ignore-scripts` |
| O container do navegador rodava com o SELinux desligado (`label=disable`) | segurança | baixa | trocado por `:ro,z` e `:z` nos volumes. A máquina usada não tem SELinux ligado, então isso não foi provado |
| O cabeçalho do script mandava usar `npx`, que a máquina não tem | revisão | baixa | indica [trace.playwright.dev](https://trace.playwright.dev) |
| Nenhum defeito do site apareceu | autor, revisão e segurança | não se aplica | |
| O axe acusa o letreiro da página inicial, porque cada letra é um elemento separado | autor | alarme falso | a regra `label-content-name-mismatch` foi desligada, com o motivo no teste |

## Provas

Medidas em 24/12/2026, na máquina do dono (WSL com 16 processadores).

| Afirmação | Como repetir |
|---|---|
| 23 testes verdes (22 e o preparo) em três rodadas seguidas, de 56 a 59 s cada, com a imagem do navegador já baixada | `bash scripts/testar-telas.sh IMAGEM` |
| Cada teste repetido cinco vezes: 111 verdes, nenhuma falha, 125 s | `bash scripts/testar-telas.sh IMAGEM --repeat-each=5` |
| Com o pod limitado a 2 processadores: uma rodada verde, 99 s | medido uma vez, com `--cpus 2` posto à mão no `podman pod create` do script |
| O teste da publicação continua verde com o envio atrasado em 1 s, e fica vermelho com o selo preso | medido uma vez, com um `route` que atrasa o pedido, posto à mão no teste |
| 14 defeitos postos em cópias das telas, antes da revisão: 13 deixaram algum teste vermelho | medido uma vez; pôr o defeito da tabela, construir a imagem e rodar o script |

| Defeito posto na tela | Teste que ficou vermelho |
|---|---|
| Não conferir a conta ao voltar para a aba | os três de "outra aba troca de conta" |
| Não guardar o código antes do envio | os dois de recarregar, acesso vencido e envio atrasado |
| Rascunho entregue a outra conta | outra pessoa na aba |
| Um `409` apagar a dúvida anterior | envio atrasado |
| Código novo a cada envio | recarregar antes de o pedido chegar, acesso vencido e envio atrasado |
| O prazo não vencer na tela | prazo da reserva temporária |
| `429` no login virar "senha errada" | limite de tentativas |
| Setas não andarem no mapa | comprar só com o teclado |
| Ingresso não atualizar depois de cancelar | cancelar devolve o lugar |
| "Publicar" não publicar | caminho do administrador |
| Opção de cartão ignorada | cartão recusado |
| Link da cabine para qualquer conta | cliente não vê a cabine |
| Campo sem rótulo ligado | 12 testes, entre eles o axe e o do teclado |
| Sem o texto do `409` ao guardar | **nenhum**: o mapa atualizado mostra outro aviso ("Alguém reservou o lugar..."), então a pessoa continua avisada |

Depois das correções, mais oito defeitos, medidos uma vez do mesmo modo:

| Defeito posto na tela | Teste que ficou vermelho |
|---|---|
| Selo preso em "Fora de cartaz" | caminho do administrador |
| Um `5xx` apagar a dúvida | erro 500 ou 502, os dois de recarregar, acesso vencido e envio atrasado |
| "Pagar" aceitar o segundo clique de um clique duplo | cartão recusado |
| Total do canhoto com um lugar só | os dois de comprar |
| Total do ingresso dividido pelos lugares | os dois de comprar |
| Cancelado em "Próximos", sem selo | cancelar devolve o lugar |
| Não buscar o preço novo depois do `412` | mudança de preço |
| Não ouvir `visibilitychange` | outra aba com a lista aberta |

Na conferência final, quem não escreveu nem corrigiu os testes rodou a suíte em uma cópia nova (23 verdes, 53 s) e pôs três desses defeitos juntos: selo preso, `5xx` apagando a dúvida e segundo clique aceito. Falharam só os três testes esperados.

## O que não deu certo

- As primeiras medições de estabilidade ("três rodadas seguidas" e "`--repeat-each=5`: 101 verdes") não provavam o que diziam. O teste da publicação passava quase sempre por achar o link do topo, e a revisão viu uma falha em 61 execuções com `--repeat-each=3`. Repetir e dar verde não mostra que o teste olha para a coisa certa; pôr o defeito de volta mostra.
- A primeira rodada teve 4 falhas de 21, e a segunda, 1, todas por erro dos testes: localizador que servia a dois elementos, esperar que um lugar ainda guardado por outra pessoa aparecesse livre, o alarme do axe e um clique no mapa enquanto o envio anterior não tinha terminado.
- O Node não está instalado no Fedora do WSL, e o Playwright não tem suporte oficial ao Fedora. Por isso tudo roda no container oficial.

## O que ficou de fora

Outros navegadores, comparação de imagens, leitor de tela e parte da cabine. A lista está em [testes.md](../testes.md#as-telas). Também não foi conferido: a execução no GitHub Actions, inclusive o tempo total e o envio do artefato em caso de falha.
