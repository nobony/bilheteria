# 24. No OpenShift: imagem construída no cluster e publicação em ordem

## Contexto

O alvo é o [Developer Sandbox](https://developers.redhat.com/developer-sandbox) da Red Hat: um projeto de um usuário comum, sem instalar operadores. A imagem não está em nenhum registro público, e a migração precisa terminar antes de a API nova entrar ([decisão 8](008-papel-da-api-e-migracao-separada.md)).

## Decisão

- **YAML simples em `openshift/`,** aplicado com `oc apply -k`. Sem Helm nem operador.
- **O próprio OpenShift constrói a imagem** (`BuildConfig` com o `Containerfile` do ramo `main` no GitHub) e a guarda em um `ImageStream`. Nada é publicado fora.
- **`publicar.sh` cuida da ordem:** segredos, banco, imagem, migração (um `Job`) e, só se ela deu certo, a API. A API e o `Job` não estão no `kustomization.yaml`, e recebem a imagem pelo conteúdo (`sha256`).
- **O `Deployment` troca a versão sem sair do ar** (`maxUnavailable: 0`): a nova só recebe visitantes quando o banco responde a ela, e a antiga só sai 30 segundos depois (`minReadySeconds`). Se a nova não fica pronta, o script desfaz a mudança. Faz o papel da volta automática da [decisão 21](021-voltar-a-versao-anterior.md).

## Consequências

- Publicar é um comando, mas é um script, e não um `oc apply` só.
- A versão publicada é a que está no GitHub, e não a da sua pasta. Os arquivos de `openshift/` são os da pasta.
- `oc rollout undo` volta a API. A regra da migração mínima da [decisão 21](021-voltar-a-versao-anterior.md) continua valendo, e **aqui ninguém a confere sozinho**, nem na volta automática do script.
- A API antiga continua atendendo durante a migração e depois dela, até a nova ficar pronta (ou para sempre, se a nova não ficar).
- A volta automática só acontece se a versão anterior estava pronta antes da publicação.
- Não rode duas publicações ao mesmo tempo: nada impede, e uma apaga o `Job` da outra.
- As imagens são pedidas por etiqueta, que pode mudar de conteúdo (`ubi10`, `postgres:18`, o ramo `main`): duas publicações iguais podem não dar o mesmo resultado.
- A construção baixa dependências a cada vez e conta na cota do projeto.
- O `BuildConfig` e o `ImageStream` só existem no OpenShift. Eles não foram executados neste projeto: veja o [registro da etapa](../etapas/11-openshift.md#o-que-não-foi-provado).

## Alternativas

- **Publicar a imagem em um registro (quay.io, ghcr.io):** pede conta, permissão e um passo a mais na CI. Vale quando houver mais de um ambiente.
- **Gatilho de imagem no `Deployment`** (`image.openshift.io/triggers`): a API seria trocada assim que a imagem nascesse, antes da migração.
- **Migração em um *init container* da API:** rodaria em cada cópia, e a API teria a senha do dono.
- **Helm ou Argo CD:** mais uma ferramenta para explicar, para um ambiente só.
