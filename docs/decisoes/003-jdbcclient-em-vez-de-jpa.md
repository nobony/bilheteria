# 3. JdbcClient em vez de JPA

## Contexto

O projeto tem poucas consultas, e a parte importante é o SQL da compra.

## Decisão

Usar o `JdbcClient` do Spring, com SQL escrito à mão e `record` para receber os resultados. As tabelas são criadas pelo Flyway.

## Consequências

- O SQL que roda é o que está no código.
- Não há entidades, cache nem carregamento automático para entender.
- Mudar o nome de uma coluna exige corrigir o SQL à mão, e o erro só aparece ao executar.
- O SQL usa recursos do PostgreSQL. Trocar de banco daria trabalho.

## Alternativas

- **Spring Data JPA:** reduz código em cadastros simples, mas esconde o momento em que o `INSERT` acontece, que é o centro deste projeto.
- **jOOQ:** confere o SQL na compilação, mas acrescenta uma etapa de geração de código.
