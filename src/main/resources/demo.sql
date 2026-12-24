-- Programação fictícia. Roda a cada execução do playbook e só acrescenta: não desfaz nada que um administrador mudou.
-- O que ele tirou também não volta: veja a decisão 13.

-- Os lugares só entram junto com a sala. Uma sala que já existia não é tocada.
with nova as (
    insert into sala (nome, tipo) values
        ('Sala Vermelha', 'cinema'),
        ('Sala Branca', 'cinema'),
        ('Palco Principal', 'teatro')
    on conflict (nome) do nothing
    returning id, nome
)
insert into assento (sala_id, nome)
select nova.id, chr(64 + fileira) || lugar
from (values ('Sala Vermelha', 8, 14), ('Sala Branca', 6, 10), ('Palco Principal', 8, 16)) as t (sala, fileiras, lugares)
join nova on nova.nome = t.sala
cross join lateral generate_series(1, t.fileiras) as fileira
cross join lateral generate_series(1, t.lugares) as lugar
order by nova.id, fileira, lugar;

-- O nome do cartaz identifica o evento, mesmo que o administrador mude o título.
insert into evento (nome, tipo, cartaz, duracao_min, classificacao, publicado, credito, sinopse) values
    ('Último Ônibus para Sobradinho', 'cinema', 'onibus', 97, '12', true, 'Direção de Marta Queiroga',
     'Passa da meia-noite na Rodoviária. O motorista jura que é a última viagem, mas ninguém dentro do ônibus parece querer chegar.'),
    ('Cento e Vinte Dias sem Chuva', 'cinema', 'seca', 118, '10', true, 'Direção de Abel Nogueira',
     'No auge da seca, uma meteorologista prevê a primeira chuva do ano e a cidade inteira decide marcar festa para o dia.'),
    ('A Mergulhadora', 'cinema', 'mergulho', 104, 'L', true, 'Direção de Inês Valadão',
     'Aos 61 anos, Lúcia volta ao trampolim de dez metros de onde desistiu de saltar aos dezessete.'),
    ('Dona Inácia Não Morreu', 'teatro', 'inacia', 80, '12', true, 'Texto de Célio Barros',
     'O velório está pronto, a família brigou pela herança e os sapatos dela acabaram de se mexer atrás da cortina.'),
    ('A Cadeira do Meio', 'teatro', 'cadeira', 70, '14', true, 'Texto de Rita Sampaio',
     'Três atores disputam a única cadeira em cena. Quem senta conta a verdade.'),
    ('O Equilibrista Míope', 'teatro', 'equilibrista', 60, 'L', true, 'Companhia Corda Bamba',
     'Ele perdeu os óculos cinco minutos antes do número mais alto da carreira. O circo não sabe. O público, sim.')
on conflict (cartaz) do nothing;

-- Sessões dos próximos 30 dias. Domingo é 0. Teatro não abre na segunda-feira, e cada peça tem os seus dias.
-- Evento fora de cartaz e sala arquivada não ganham sessões.
with nova as (
    insert into sessao (evento_id, sala_id, horario, preco_centavos)
    select e.id, s.id, quando.horario, g.preco
    from (values
        ('onibus', 'Sala Vermelha', array[0, 1, 2, 3, 4, 5, 6], time '18:30', 2800),
        ('onibus', 'Sala Vermelha', array[0, 1, 2, 3, 4, 5, 6], time '23:15', 2200),
        ('seca', 'Sala Vermelha', array[0, 1, 2, 3, 4, 5, 6], time '20:45', 2800),
        ('mergulho', 'Sala Branca', array[0, 1, 2, 3, 4, 5, 6], time '17:00', 2200),
        ('mergulho', 'Sala Branca', array[0, 1, 2, 3, 4, 5, 6], time '19:15', 2800),
        ('seca', 'Sala Branca', array[0, 1, 2, 3, 4, 5, 6], time '21:30', 2800),
        ('equilibrista', 'Palco Principal', array[2, 3, 6, 0], time '16:00', 4000),
        ('cadeira', 'Palco Principal', array[2, 3, 4], time '20:00', 5000),
        ('inacia', 'Palco Principal', array[5, 6, 0], time '20:00', 6000)
    ) as g (cartaz, sala, dias, hora, preco)
    join evento e on e.cartaz = g.cartaz and e.publicado
    join sala s on s.nome = g.sala and not s.arquivada
    cross join lateral (
        select (now() at time zone 'America/Sao_Paulo')::date + i as data from generate_series(0, 29) i
    ) dia
    cross join lateral (select (dia.data + g.hora) at time zone 'America/Sao_Paulo' as horario) quando
    where quando.horario > now()
      and extract(dow from dia.data)::int = any (g.dias)
      -- Conta também as canceladas: uma sessão que o administrador cancelou não renasce.
      and not exists (select 1 from sessao outra where outra.sala_id = s.id and outra.horario = quando.horario)
    order by quando.horario
    -- Pula a sessão que se sobreporia a uma criada pelo administrador.
    on conflict do nothing
    returning id, sala_id, preco_centavos
)
-- Alguns lugares já ocupados, para o mapa não nascer vazio. Só nas sessões criadas agora, nunca nas do administrador.
insert into reserva (sessao_id, assento_id, nome_cliente, preco_centavos)
select nova.id, a.id, 'Público da demonstração', nova.preco_centavos
from nova
join assento a on a.sala_id = nova.sala_id
where abs(hashtext(nova.id || '/' || a.id)) % 100 < 22
order by nova.id, a.id;
