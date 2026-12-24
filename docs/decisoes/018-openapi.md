# 18. Documentação OpenAPI gerada pelo springdoc, com os textos em um lugar só

## Contexto

`docs/api.md` é escrito à mão e pode ficar para trás. Faltava um contrato que ferramentas leiam e uma página para experimentar a API.

## Decisão

- `springdoc-openapi-starter-webmvc-ui` 3.3.1 gera `/v3/api-docs` a partir dos controllers e serve a página em `/swagger-ui.html`.
- **As duas são públicas:** o código já é público no GitHub, e a documentação não abre rota nenhuma. O que exige login continua exigindo.
- **Textos, exigências e erros ficam em `DocumentacaoDaApi`,** em uma tabela por rota, e não em anotações nos controllers. `DocumentacaoDaApiTest` falha se uma rota ficar sem linha. Entrar e sair, que são do Spring Security, são descritos ali.
- **Servidor fixo em `/`,** para o endereço não sair do cabeçalho `Host`.
- **"Try it out"** envia o código anti-CSRF (`springdoc.swagger-ui.csrf.enabled`).
- **CSP:** só `/swagger-ui/**` ganha `img-src 'self' data:`, pelas imagens embutidas na folha de estilo. Scripts continuam só do próprio site, sem `unsafe-inline`.

## Consequências

- Duas dependências a mais na imagem, com os arquivos do Swagger UI.
- A tabela repete o caminho de cada rota e precisa ser atualizada junto; o teste confere que a rota está lá, não que os erros listados estão certos.
- Quem publica o site publica também o mapa da API.

## Alternativas

- **`@Operation` e `@ApiResponse` nos controllers:** ficam ao lado do código, mas seriam mais linhas de anotação do que de controller.
- **Escrever o `openapi.yaml` à mão:** nada o obrigaria a seguir o código.
- **Só o JSON, sem página:** uma dependência menor, mas sem como experimentar.
- **Exigir login para ver:** esconderia o que já está no GitHub.
