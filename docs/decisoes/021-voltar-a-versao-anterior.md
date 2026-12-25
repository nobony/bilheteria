# 21. Voltar à versão anterior da API

## Contexto

O playbook trocava o container da API sem guardar o anterior. Uma versão que não subisse deixava o site fora do ar. E o banco só anda para frente: migração aplicada não se desfaz.

## Decisão

- **Duas etiquetas de imagem** guardam o que já funcionou: `:boa` é a última imagem que respondeu, `:anterior` é a de antes dela. Uma imagem só ganha etiqueta **depois de responder e se manter de pé**: quando é uma imagem nova, o playbook espera 30 segundos, pergunta de novo e confere que o container não reiniciou. Por isso duas falhas seguidas, ou um playbook morto no meio, não trocam a boa por uma ruim.
- **"Responder"** é `/actuator/health` e `/sessoes` com `200`. O segundo lê o banco.
- **Se a API nova não responde, ou não se mantém de pé,** o playbook roda a `:boa`, confere que ela responde e **termina em erro**. O site fica no ar, mas a atualização não é dada como feita.
- **Volta manual,** para um defeito descoberto depois: `ansible-playbook ansible/voltar.yml`. Não pede senha. A versão que fica no ar vira a `:boa`, então repetir o comando não muda nada.
- **Toda migração mantém a versão anterior funcionando:** primeiro se acrescenta, e só em uma etapa seguinte se remove.
- **Quando a regra foi quebrada, a volta é recusada.** A `V7` (cancelamento) quebrou: uma API mais antiga mostra um ingresso cancelado como válido. O playbook lê, dentro do `.jar` da imagem anterior, até que migração ela conhece, e só volta se for pelo menos `bilheteria_migracao_minima` (hoje 7).
- **Cada migração nova pede essa decisão.** `bilheteria_migracao_conferida` guarda o número da última migração já decidida, e a CI falha enquanto ele for diferente da maior.

## Consequências

- Uma atualização com versão nova demora 30 segundos a mais. Sem versão nova não há espera.
- Uma versão que caia depois desses 30 segundos ainda vira a `:boa`; a anterior fica em `:anterior`.
- Voltar a versão pode reabrir uma falha, inclusive de segurança, que a nova corrigia.
- A volta, automática ou manual, foi testada à mão; a CI não a repete.
- O site fica fora do ar enquanto a versão nova tenta subir: o tempo de desistir (até uns 90 segundos quando ela não responde) mais o de ligar a anterior.
- Quando a volta é recusada, o site fica fora do ar até alguém corrigir o código. É o caso de quem atualiza de antes da etapa 5 e a versão nova falha. Escolhemos parar em vez de mostrar dados errados em uma portaria.
- Um defeito que não impede a API de responder (um preço errado, um botão quebrado) passa: para isso é a volta manual.
- `voltar.yml` troca só o que está no ar. O código da pasta continua o novo, e rodar o `site.yml` põe a versão nova outra vez. Antes, volte o código.
- Voltam a API e as telas, que estão na mesma imagem. O banco, o playbook e os programas de backup não voltam.
- `bilheteria_migracao_minima` é um número mantido à mão. A CI obriga a pensar nele, mas não sabe se a resposta está certa.

## Alternativas

- **Voltar e só avisar:** o site fica no ar, mas um ingresso cancelado passa na porta.
- **Testar a versão nova ao lado, antes de trocar:** a anterior nem sairia do ar. Pede uma segunda porta dentro do pod e mais passos para explicar. É o próximo passo natural, e o OpenShift faz isso sozinho.
- **Guardar uma imagem por commit:** permite voltar várias versões, mas o banco só tem garantia de compatibilidade com a anterior.
- **Anotar a migração em uma etiqueta da imagem (`LABEL`):** as imagens já construídas não teriam a anotação.
