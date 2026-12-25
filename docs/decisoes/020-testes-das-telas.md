# 20. Testes das telas sobre a imagem real

## Contexto

As telas só eram conferidas à mão. Os erros mais graves que as revisões acharam nelas, na etapa 2, moravam entre a tela e a API: compra em dúvida, acesso vencido, troca de conta.

## Decisão

Usar o [Playwright](https://playwright.dev) contra a imagem pronta, a mesma que vai para o ar, com PostgreSQL de verdade. O código fica em `e2e/`, com o próprio `package.json`: a construção da imagem não o copia, então ela não muda. O navegador vem do container oficial, na versão do pacote, porque o Playwright não tem suporte oficial ao Fedora.

## Consequências

- O que é testado é o conjunto que será publicado, inclusive os cabeçalhos de segurança e o CSRF.
- É preciso construir a imagem antes de testar as telas, e baixar um container de cerca de 2,6 GB.
- Uma falha pode vir da tela, da API ou do banco; o *trace* ajuda a separar.
- Trocar de ferramenta ou de abordagem é reescrever os testes.

## Alternativas

- **Simular a API no navegador:** mais rápido, mas não pegaria o que dá errado entre a tela e a API, e as respostas inventadas envelhecem.
- **Testar os componentes React isolados:** bom para detalhes de tela; não cobre um caminho inteiro.
- **Cypress:** faz o mesmo trabalho. O Playwright foi escolhido por ter vários navegadores e contextos isolados no mesmo teste, que os casos de duas pessoas e duas abas pedem.
