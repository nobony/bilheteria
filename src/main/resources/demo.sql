-- Programação fictícia. Pode rodar várias vezes: só cria o que ainda não existe.

insert into sala (nome, tipo) values
    ('Sala Vermelha', 'cinema'),
    ('Sala Branca', 'cinema'),
    ('Palco Principal', 'teatro')
on conflict (nome) do nothing;

insert into assento (sala_id, nome)
select s.id, f.letra || n.numero
from (values ('Sala Vermelha', 8, 14), ('Sala Branca', 6, 10), ('Palco Principal', 8, 16)) as t (sala, fileiras, lugares)
join sala s on s.nome = t.sala
cross join lateral (select chr(64 + i) as letra from generate_series(1, t.fileiras) i) f
cross join lateral generate_series(1, t.lugares) as n (numero)
order by s.id, f.letra, n.numero
on conflict (sala_id, nome) do nothing;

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

insert into sessao (evento_id, sala_id, horario, preco_centavos)
select e.id, s.id, (dia.data + g.hora) at time zone 'America/Sao_Paulo', g.preco
from (values
    ('onibus', 'Sala Vermelha', time '18:30', 2800),
    ('onibus', 'Sala Vermelha', time '23:15', 2200),
    ('seca', 'Sala Vermelha', time '20:45', 2800),
    ('mergulho', 'Sala Branca', time '17:00', 2200),
    ('mergulho', 'Sala Branca', time '19:15', 2800),
    ('seca', 'Sala Branca', time '21:30', 2800)
) as g (cartaz, sala, hora, preco)
join evento e on e.cartaz = g.cartaz
join sala s on s.nome = g.sala
cross join lateral (
    select (now() at time zone 'America/Sao_Paulo')::date + i as data from generate_series(0, 29) i
) dia
on conflict (sala_id, horario) do nothing;

-- Teatro não abre na segunda-feira, e cada peça tem os seus dias.
insert into sessao (evento_id, sala_id, horario, preco_centavos)
select e.id, s.id, (dia.data + g.hora) at time zone 'America/Sao_Paulo', g.preco
from (values
    ('equilibrista', array[2, 3, 6, 0], time '16:00', 4000),
    ('cadeira', array[2, 3, 4], time '20:00', 5000),
    ('inacia', array[5, 6, 0], time '20:00', 6000)
) as g (cartaz, dias, hora, preco)
join evento e on e.cartaz = g.cartaz
join sala s on s.nome = 'Palco Principal'
cross join lateral (
    select (now() at time zone 'America/Sao_Paulo')::date + i as data from generate_series(0, 29) i
) dia
where extract(dow from dia.data)::int = any (g.dias)
on conflict (sala_id, horario) do nothing;

-- Alguns lugares já ocupados, sempre os mesmos, para o mapa não nascer vazio.
insert into reserva (sessao_id, assento_id, nome_cliente, preco_centavos)
select s.id, a.id, 'Público da demonstração', s.preco_centavos
from sessao s
join evento e on e.id = s.evento_id and e.cartaz is not null
join assento a on a.sala_id = s.sala_id
where s.horario > now()
  and abs(hashtext(s.id || '/' || a.id)) % 100 < 22
order by s.id, a.id
on conflict (sessao_id, assento_id) do nothing;
