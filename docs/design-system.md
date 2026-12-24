# Design system da Bilheteria

A interface tenta parecer uma bilheteria de rua, não um painel de sistema. O código fica em `web/src`: os tokens em `estilos/tokens.css`, os tipos de madeira em `lambe.tsx`, os cartazes em `cartazes.tsx` e as peças repetidas em `pecas.tsx`.

## De onde veio

| Referência | O que virou na tela |
| --- | --- |
| Letreiro de cinema de rua: caixa de luz branca, trilhos e letras móveis | A primeira dobra do início. É a lista das próximas sessões, e cada linha é um link |
| Lambe-lambe de tipos de madeira: cada linha enche a largura do papel | Títulos grandes (`Lambe`), nomes nos cartazes, telas de aviso |
| Cartazistas de desenho chapado, como Rogério Duarte e Ziraldo | Os seis cartazes: poucas formas, sem gradiente nem sombra |
| Cortina, sanefa e piso de palco | Faixa de teatro, palco do mapa e telas de carregamento |
| Borderô, a folha em que a bilheteria anota as vendas, e carimbo | Listas e botões da cabine |
| Ingresso de papel picotado | Resumo da compra, ingresso, lista de ingressos, entrar e criar conta |

## Cores

| Token | Valor | Uso | Contraste |
| --- | --- | --- | --- |
| `--papel` | `#ffffff` | Papel, tela, lugares livres | |
| `--vermelho` | `#d5151b` | Fachada, cortina, botão, lugar escolhido | 5,3:1 com branco |
| `--vinho` | `#7a0a12` | Dobras do tecido, piso do palco | 11,2:1 com branco |
| `--tinta` | `#161213` | Texto, sala escura, contornos | 18,6:1 com branco |
| `--cinza` | `#e8e6e6` | Divisões finas | 14,9:1 com tinta |
| `--cinza-texto` | `#5c5556` | Texto secundário sobre branco | 7,3:1 com branco |
| `--lampada` | `#ffc52e` | Só onde há luz: lâmpadas, janelas, refletor | Não é usada em texto |

Vermelho sobre tinta dá 3,5:1. Serve para forma grande, não para texto; por isso o lugar escolhido tem contorno e número brancos. A flor do ipê, no cartaz da seca, é a única exceção à regra do amarelo.

O tema é um só, claro. As cores da classificação indicativa seguem as usadas no Brasil, com número escuro nas cores claras para passar no contraste.

## Tipografia

Uma família: **Archivo** variável, hospedada junto com o site, sob a licença OFL 1.1 (`web/public/licencas/archivo-OFL.txt`). O eixo de largura (`wdth`, de 62% a 125%) faz o papel das gavetas de tipos estreitos e largos.

- `--estreita` (62%): títulos de tela, horários e lugares.
- `--media` (85%): nomes menores e navegação.
- `--larga` (125%): marca e títulos de seção.
- Texto corrido em 100%, a partir de 17px.

O componente `Linha` recebe a largura e a altura que o texto deve ocupar, escolhe o `wdth` mais próximo e deixa o `textLength` do SVG acertar a sobra. `Lambe` quebra um título em linhas e alterna letras largas e estreitas. O texto real vai junto, escondido visualmente, para leitores de tela.

## Componentes

- **Letreiro**: seis próximas sessões. As lâmpadas piscam por três segundos e param; com `prefers-reduced-motion`, nem começam.
- **Mapa** (`mapa.tsx`): serve para qualquer sala de até 20 por 20. O corredor corta a fileira ao meio, a partir de 6 lugares, e a curva do teatro sobe no máximo 42px. Cada lugar é um botão com nome completo, como "Fileira C, lugar 7, ocupado". O Tab entra uma vez e as setas andam. No celular os lugares têm 44px e o mapa rola dentro da própria caixa.
- **Estados do lugar**: livre é cheio e com número; escolhido é vermelho, com contorno e número sublinhado; ocupado é vazado, riscado e sem número. Dá para distinguir sem ver cor.
- **Canhoto**: o resumo da compra já tem a forma do ingresso.
- **Relógio da reserva**: no canhoto, entre duas linhas pretas, o tempo que resta em números vermelhos e estreitos. O leitor de tela não anuncia cada segundo: só quando falta um minuto e quando o tempo acaba.
- **Ingresso**: na impressão, fundo e navegação somem e o picote vira linha de corte. Não há código de barras, porque nenhum leitor o usaria.
- **Guichê** (`telas/Conta.tsx`): entrar e criar conta são um ingresso em três partes. O letreiro em fundo escuro diz "Pode entrar" ou "Seu nome na porta", o meio é o formulário e o canhoto leva à outra tela.
- **Campo**: rótulo em cima e uma linha de preencher, como em formulário de papel. Em foco, a linha fica vermelha e dobra de espessura. O erro aparece em uma faixa escura acima do botão, em texto.
- **Quem entrou**: no topo, depois de um picote, ficam o nome e o botão Sair, ou o link Entrar. No celular, a navegação desce para a segunda linha.
- **Compras antigas**: o mesmo formato do ingresso, em cinza, porque não abre mais.
- **Aviso e Carregando**: erro, vazio e espera usam os mesmos tipos e a mesma cortina. `LimiteDeErro` mostra o mesmo aviso se uma tela quebrar ao desenhar.
- **Compra incerta**: a tela só diz "Nada foi reservado" quando tem certeza. Se a resposta não chegou, ela procura a compra pelo código antes de qualquer aviso.
- **Mapa parado**: quando o mapa não consegue se atualizar, uma frase abaixo da legenda avisa, sem tirar a pessoa da tela.

## Cabine

As telas do administrador usam a mesma paleta e as mesmas letras, mais densas: linhas finas, números estreitos e nenhum cartão, gráfico ou ícone.

- **Abas**: canhotos sobre a faixa preta. A aberta emenda na folha branca.
- **Borderô**: uma linha por evento ou sala. No celular, os números descem para baixo do nome.
- **Carimbo**: o botão das linhas. Cheio para pôr em cartaz, só o contorno para tirar.
- **Opções**: poucas escolhas ficam todas à vista. São botões de rádio, e as setas do teclado andam entre eles.
- **Erro**: fica embaixo do campo, em vermelho, e o foco vai para lá. A faixa preta é só para o que não é de um campo.
- **Oficina**: o cartaz na parede vermelha muda enquanto a ficha é preenchida.
- **Planta**: a sala nova aparece desenhada antes de ser criada, com o mesmo mapa da compra.
- **Confirmação**: só para cancelar uma sessão, que não tem volta. Ela abre na própria linha.

## Cartaz tipográfico

Evento sem desenho ganha um cartaz feito com o nome, como os lambe-lambes de rua. O administrador escolhe a composição e a cor do papel (branco, vermelho ou preto):

- **Pilha**: o título enche o papel entre duas tarjas.
- **Disco**: o título dentro de um sol que se põe. Cada linha tem a largura do disco naquela altura.
- **Queda**: o título desce em faixas, cada uma mais baixa que a anterior.

`encaixar`, em `lambe.tsx`, testa as quebras de linha possíveis e fica com a que menos deforma as letras. Um título curto é repetido até encher o papel. Um cartaz ilustrado tem o nome dentro do desenho: se o evento mudar de nome, vale o tipográfico.

## Regras dos cartazes ilustrados

1. Área de 600 x 800, só com as cores da paleta.
2. Uma ideia por cartaz, com uma forma dominante.
3. O título faz parte do desenho e muda de lugar: dentro da lua, no chão rachado, caindo na vertical, na cortina.
4. Um cartaz não repete a composição de outro.
5. A figura precisa ser reconhecida em 250px de largura.

Para criar um cartaz: escreva a função em `cartazes.tsx`, inclua a chave e o título em `desenhos` e grave a mesma chave no campo `cartaz` do evento. A chave é gravada por uma migração ou pelo `demo.sql`, porque a API não a altera.

## O que evitar

- Gradiente decorativo, vidro fosco, sombra difusa e cantos arredondados em caixas.
- Grade de cards iguais. Lista é lista, cartaz é cartaz.
- Rótulo minúsculo em caixa alta acima de título, numeração decorativa e slogan.
- Ícones genéricos e emojis.
- Animação ao rolar a página.
- Números, depoimentos ou selos inventados.
