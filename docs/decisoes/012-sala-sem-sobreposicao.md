# 12. Sessões que não se sobrepõem na mesma sala

## Contexto

Duas sessões não cabem na mesma sala ao mesmo tempo. Até aqui, o banco só impedia o mesmo horário exato. Perguntar "a sala está livre?" antes de gravar tem o mesmo defeito da [decisão 1](001-unicidade-no-banco.md): dois administradores ouviriam "sim" juntos.

## Decisão

- Uma restrição `EXCLUDE` recusa duas sessões cujos períodos se sobrepõem na mesma sala. O período vai do começo até a duração do evento mais 15 minutos, para esvaziar e limpar. Sessões canceladas não contam.
- Ela precisa da duração, que está em `evento`. Por isso `sessao.duracao_min` é uma cópia, preenchida por um gatilho. A API não escreve nela.
- **Se a duração do evento muda**, outro gatilho atualiza as sessões futuras dele. Se alguma passasse a invadir a seguinte, a mudança inteira é recusada com `409`.
- **O horário é digitado e enviado como hora de Brasília, sem fuso**, no campo `horarioDeBrasilia`. A API converte com as regras de `America/Sao_Paulo`. O navegador nunca converte, porque pode estar em outro fuso.
- Sessão nova começa no futuro e em até um ano.

**Dados antigos.** Um banco existente pode já ter sessões sobrepostas, e a restrição não poderia ser criada. A `V5` deixa a duração vazia na sessão que se sobrepõe a uma anterior, e a restrição ignora essas. As outras entram na regra.

## Consequências

- Vale para qualquer cópia da API, para o `demo.sql` e para comandos à mão.
- Uma sessão nova pode se sobrepor a uma das antigas que ficaram fora da regra.
- A restrição usa a extensão `btree_gist`, que acompanha o PostgreSQL.
- As sessões novas de uma sala são gravadas uma por vez (`for no key update` na sala). Sem isso, duas que se sobrepõem esperariam uma pela outra, e o banco cancelaria uma depois de um segundo, com `503`.
- O intervalo de 15 minutos está escrito na migração. Mudar pede outra migração.

## Alternativas

- **Conferir no Java:** não resolve, pelo motivo do contexto.
- **Travar a sala e consultar:** funciona, mas depende de todo código lembrar de travar.
- **Guardar a hora do fim, digitada pelo administrador:** dispensa os gatilhos, mas pode contradizer a duração do evento.
- **Chave estrangeira com `on update cascade` para copiar a duração:** dispensa os gatilhos, mas mudaria também as sessões passadas, e uma delas poderia impedir a mudança para sempre.
- **Recusar mudança de duração em evento com sessão:** obrigaria a cancelar tudo para corrigir cinco minutos.
