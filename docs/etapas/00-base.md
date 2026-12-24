# Etapa 0: a base

Tudo o que existia até o commit `a9345ed`.

## Problema

Vender ingressos sem vender o mesmo lugar duas vezes, mesmo com muita gente clicando junto, e colocar tudo no ar com um comando que possa ser repetido.

## O que mudou

- **Primeiro, o núcleo:** banco com restrição única, API para listar e reservar um lugar, teste com 50 pedidos simultâneos, imagem e playbook.
- **Depois, o produto:** catálogo, compra de até seis lugares, ingresso, telas, programação fictícia, playbook em roles e CI para API, telas, Ansible e imagem.

## Decisões

1. [Unicidade garantida pelo banco](../decisoes/001-unicidade-no-banco.md)
2. [Vários lugares em um só INSERT](../decisoes/002-compra-em-um-insert.md)
3. [JdbcClient em vez de JPA](../decisoes/003-jdbcclient-em-vez-de-jpa.md)
4. [Pod em vez de rede própria](../decisoes/004-pod-em-vez-de-rede.md)
5. [Senha no Ansible Vault e no podman secret](../decisoes/005-segredos.md)
6. [Telas na mesma imagem da API](../decisoes/006-telas-na-mesma-imagem.md)
7. [Código da compra gerado pelo cliente](../decisoes/007-codigo-gerado-pelo-cliente.md)

## O que as verificações acharam

Os papéis estão explicados em [como foi feito](../como-foi-feito.md#os-papéis).

### Na aplicação

| Achado | Quem achou | Situação |
|---|---|---|
| Resposta perdida fazia a tela culpar outra pessoa pela própria compra | revisão e caos | resolvido: código gerado antes do envio |
| Evento não publicado podia ser visto e comprado | revisão e segurança | resolvido: compra e mapa exigem evento publicado |
| `Accept` errado respondia `406`, mas gravava a compra | fuzzing | resolvido: a recusa vem antes da gravação |
| Conexão congelada com o banco não se recuperava | caos | resolvido: limite de 10 s por resposta |
| Preço mudava em ingresso já comprado | autor da infraestrutura | resolvido: preço copiado na compra |
| Caractere nulo no nome, formulário malformado e *deadlock* davam `500` | fuzzing e segurança | resolvido: `400`, `415` e `503` |
| Corpo do pedido sem limite de tamanho | segurança | resolvido: `413` acima de 16 KB |
| Lugares escolhidos passavam de uma sessão para outra pelo histórico | revisão | resolvido: a tela recomeça quando o endereço muda |
| Resposta malformada deixava a tela branca | fuzzing | resolvido: aviso no lugar da tela |
| Navegador podia guardar o site antigo | revisão | resolvido. O próprio revisor [corrigiu a gravidade](../como-foi-feito.md#o-que-deu-errado-no-próprio-processo) |
| Ingresso, que tem nome, podia ficar em cache | segurança | resolvido: `no-store` |
| README e documentação da API contradiziam o código | revisão | resolvido |

### Na infraestrutura e no GitHub

| Achado | Quem achou | Situação |
|---|---|---|
| Banco não voltava se o processo morresse | caos | resolvido: `restart_policy` |
| Banco aceitava conexão de `localhost` sem senha | caos | resolvido em volumes novos; volume antigo exige um passo a mais |
| Actions por tag, credencial no checkout e Maven sem verificação | GitHub | resolvido |
| `.gitignore` não cobria arquivos de senha e chaves | GitHub | resolvido |
| Segredo ou e-mail pessoal no histórico | GitHub | nada encontrado |

### O que ficou aberto

| Achado | Por que ficou |
|---|---|
| A API usa o superusuário do banco | pede uma mudança própria: é a etapa 1 |
| Um cliente pode esgotar a sala, e não há limite de pedidos | o site só abre na própria máquina; é a etapa 6 |
| Versão nova que não sobe derruba o site | é a etapa 10 |
| Imagens base sem versão exata | risco baixo, aceito por enquanto |
| Alguns caracteres invisíveis raros ainda passam no nome | efeito só visual; a regra ficaria difícil de explicar |

## Provas

| Afirmação | Como repetir |
|---|---|
| 50 pedidos para o mesmo lugar geram uma reserva | `./mvnw test`, teste `ReservaConcorrenteTest` |
| Repetir o pedido não compra de novo | `./mvnw test`, testes `CompraTest` e `ReservaConcorrenteTest` |
| Rodar o playbook duas vezes seguidas não muda nada | repita o comando de [Subir tudo](../../README.md#subir-tudo) e veja `changed=0` |
| Atualizar a partir do commit `3606d8f` preserva as reservas | medido em 24/12/2026, em ambiente temporário |

A lista dos testes e os números dos experimentos anteriores às correções estão em [Testes](../testes.md).

**Depois das correções, medido uma vez em 24/12/2026 e não repetível, porque os scripts não foram guardados:**

| Experimento | Resultado |
|---|---|
| Carga concorrente sem falhas provocadas | 2.081 compras corretas, nenhum erro |
| Banco morto por 5 s, com clientes repetindo o mesmo código | 27 respostas `503` e 812 compras corretas |
| Três reinícios do banco durante as compras | 30 respostas `503` e 856 compras corretas |
| 6.000 pedidos aleatórios à API | nenhum erro `5xx` |

Em nenhuma rodada de carga houve lugar repetido ou compra pela metade.

## O que não deu certo

- **Rede própria do Podman:** falhou neste WSL e virou o pod da decisão 4.
- **`./mvnw` dentro da imagem de construção:** falhou, e a imagem passou a usar o Maven que já traz.
- **Reconstruir a imagem sem recriar o container:** a API antiga continuava no ar. O playbook agora recria quando a imagem muda.
- **Proteção da ordem dos lugares:** não há teste que falhe se a ordenação for retirada.

## O que não foi testado

Celular físico, leitor de tela, Firefox, Safari e impressão em papel. As telas também não têm teste automático: é a etapa 8.
