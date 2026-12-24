# 13. A demonstração não desfaz o que o administrador mudou

## Contexto

`demo.sql` roda a cada execução do playbook, para a programação fictícia não acabar. Antes, ninguém além dele mexia no catálogo.

## Decisão

Ele só acrescenta, e reconhece o que o administrador tirou:

| O administrador | Na próxima execução |
|---|---|
| mudou o nome, a sinopse ou a duração de um evento | continua mudado: o evento é reconhecido pelo cartaz, que a API não altera |
| tirou um evento de cartaz | continua fora, e não ganha sessões novas |
| arquivou uma sala | continua arquivada, e não ganha sessões novas |
| cancelou uma sessão | continua cancelada: o horário não é preenchido de novo |
| mudou o preço de uma sessão | continua mudado; os dias novos nascem com o preço padrão |
| criou uma sessão onde a demonstração criaria outra | fica a do administrador |

O "Público da demonstração" só ocupa lugares nas sessões que o próprio script acabou de criar.

## Consequências

- As sessões da demonstração nascem com lugares ocupados, então não podem ser canceladas.
- Os dias novos continuam chegando para o que está em cartaz. Quem quer parar uma sessão que se repete precisa tirar o evento de cartaz ou subir com `-e bilheteria_perfil=`.
- Ao voltar um evento ao cartaz, as sessões que faltam só chegam na próxima execução.

## Alternativas

- **Rodar só em banco vazio:** a programação acabaria em 30 dias.
- **Uma coluna "é da demonstração":** diria a mesma coisa com uma coluna a mais para proteger.
