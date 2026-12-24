# Arquitetura

## Visão geral

Dois containers rodam no mesmo pod: a API e o banco. As telas não têm container próprio, porque são arquivos prontos dentro da imagem da API.

```mermaid
flowchart LR
    navegador["Navegador"]

    subgraph maquina["Máquina (Fedora, Podman sem root)"]
        subgraph pod["pod bilheteria"]
            api["bilheteria-api<br/>Spring Boot + telas<br/>porta 8080"]
            db["bilheteria-db<br/>PostgreSQL 18<br/>porta 5432"]
            api -- "localhost:5432" --> db
        end
        segredo["segredo<br/>bilheteria_db_senha"]
        volume[("volume<br/>bilheteria-dados")]
        segredo -.-> api
        segredo -.-> db
        db --> volume
    end

    navegador -- "127.0.0.1:8080" --> api
```

- **Pod:** os containers dividem a mesma rede, por isso a API acha o banco em `localhost`.
- **Portas:** só aceitam conexões da própria máquina. A 5432 também é publicada, para rodar os testes e a API fora do container.
- **Volume:** guarda os dados. Apagar o container do banco não apaga as reservas.
- **Segredo:** o banco lê a senha de um arquivo em `/run/secrets`; a API a recebe na variável `DB_SENHA`.

## Tabelas

```mermaid
erDiagram
    evento ||--o{ sessao : tem
    sala ||--o{ sessao : recebe
    sala ||--o{ assento : tem
    sessao ||--o{ reserva : vende
    assento ||--o{ reserva : ocupa
```

O Flyway cria as tabelas quando a API inicia, pelos arquivos de `src/main/resources/db/migration`. Um arquivo que já foi aplicado não pode ser editado: mudança no banco é sempre um arquivo novo.

Uma compra de três lugares grava três linhas em `reserva`, com o mesmo `codigo`.

## O caminho de uma compra

1. O navegador sorteia o código da compra e envia `POST /reservas` com ele, a sessão, os lugares e o nome.
2. `LimiteDoCorpo` recusa corpos acima de 16 KB, e `ReservaController` valida o pedido: de 1 a 6 lugares e nome com até 80 caracteres, com ao menos uma letra e sem caracteres invisíveis.
3. `ReservaService` abre a transação e procura uma compra com o mesmo código. Se já existe, devolve o código e para aqui.
4. `ReservaRepository` grava todos os lugares com um único `INSERT`. O comando só encontra lugares da sala daquela sessão, só se ela ainda não começou e se o evento está publicado.
5. O serviço compara quantos lugares foram gravados com quantos foram pedidos. Se faltou algum, desfaz tudo e responde `404`.
6. Se deu certo, a API responde `201` com o código.

## Quando a resposta não chega

A rede pode cair depois da gravação. Nesse caso, ou se vier um erro `5xx`, a tela consulta `GET /reservas/{codigo}`:

- a compra existe: a tela abre o ingresso;
- não existe: a tela avisa e mantém nome e lugares. Tentar de novo usa o mesmo código, então não há compra em dobro;
- a consulta também falhou: a tela diz que ainda não sabe e pergunta de novo a cada 10 segundos.

O motivo dessa escolha está na [decisão 7](decisoes/007-codigo-gerado-pelo-cliente.md).

## Quando o banco falha

A API espera até 5 segundos por uma conexão livre e até 10 por uma resposta do banco (`socketTimeout`). Sem o segundo limite, uma conexão congelada prenderia o pedido para sempre. Ao estourar o tempo, `FalhasDoBanco` responde `503` e pede para tentar de novo, sem afirmar que nada foi gravado.

O limite de 10 segundos vale também para as migrações do Flyway: uma que demore mais do que isso será interrompida.

## Dois pedidos ao mesmo tempo

Ana e Bruno pedem o lugar A10 da mesma sessão no mesmo instante.

```mermaid
sequenceDiagram
    actor Ana
    actor Bruno
    participant API
    participant DB as PostgreSQL

    Ana->>API: POST /reservas (A10)
    Bruno->>API: POST /reservas (A10)
    API->>DB: INSERT A10 (Ana)
    API->>DB: INSERT A10 (Bruno)
    Note over DB: O pedido de Bruno espera:<br/>já existe um A10 sendo gravado
    API->>DB: COMMIT (Ana)
    DB-->>API: gravado
    API-->>Ana: 201 e o código
    DB-->>API: erro: viola reserva_assento_unico
    API-->>Bruno: 409 Assento já reservado
```

Se a compra de Ana falhasse antes do `COMMIT`, a de Bruno seguiria e seria gravada.

Os lugares são gravados sempre em ordem de `id`. Assim, duas compras com lugares em comum disputam esses lugares na mesma ordem, o que evita que uma fique esperando a outra em círculo (*deadlock*). O `demo.sql` segue a mesma ordem.

## Construção da imagem

O `Containerfile` tem três etapas:

1. **Node 24** instala as dependências e constrói as telas.
2. **OpenJDK 25** baixa as dependências, recebe as telas em `src/main/resources/static` e gera o `.jar`.
3. **OpenJDK 25 runtime** recebe só o `.jar`. É a única etapa que vira a imagem final, e roda com o usuário 185, sem root.

As dependências são copiadas antes do código. Se só o código mudou, o Podman reaproveita as etapas anteriores e não baixa tudo de novo.

## O playbook

`ansible/site.yml` chama duas roles:

| Role | Usa `sudo` | O que faz |
|---|---|---|
| `servidor` | sim | Instala o Podman e a coleção do Ansible para ele |
| `bilheteria` | não | Cria volume, segredo, pod, banco, imagem e API, e espera a API responder |

A imagem é reconstruída a cada execução, mas o cache produz a mesma imagem quando nada mudou. A API só é recriada quando a imagem muda (`recreate: "{{ bilheteria_imagem.changed }}"`).

Para rodar só a segunda parte, sem `sudo`:

```bash
ansible-playbook -i ansible/inventory.ini ansible/site.yml --tags bilheteria --ask-vault-pass
```
