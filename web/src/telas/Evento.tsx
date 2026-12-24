import { Link, useParams } from 'react-router'

import { useCatalogo, type Sessao } from '../api'
import { Cartaz } from '../cartazes'
import { chaveDoDia, data, dia, hora, preco, useTitulo } from '../formato'
import { AvisoDeFalha, Carregando, Classificacao } from '../pecas'
import { TelaNaoEncontrada } from './NaoEncontrada'

const POUCOS_LUGARES = 20

function avisoDeLugares(livres: number) {
  if (livres <= 0) return 'Esgotado'
  if (livres === 1) return 'Último lugar'
  if (livres <= POUCOS_LUGARES) return `Últimos ${livres} lugares`
  return null
}

function LinkDaSessao({ sessao }: { sessao: Sessao }) {
  const aviso = avisoDeLugares(sessao.livres)
  return (
    <Link className="horario" to={`/sessao/${sessao.id}`}>
      <strong>{hora(sessao.horario)}</strong>
      <span>{sessao.sala}</span>
      <span>{preco(sessao.precoCentavos)}</span>
      {aviso && <em>{aviso}</em>}
    </Link>
  )
}

export function TelaEvento() {
  const { id } = useParams()
  const { catalogo, falhou, carregar } = useCatalogo()
  const evento = catalogo?.eventos.find((e) => String(e.id) === id)
  useTitulo(evento?.nome)

  if (falhou) return <AvisoDeFalha tentarDeNovo={carregar} />
  if (!catalogo) return <Carregando texto="Colando o cartaz" />
  if (!evento) return <TelaNaoEncontrada />

  const sessoes = catalogo.sessoes.filter((s) => s.eventoId === evento.id)
  const porDia = Map.groupBy(sessoes, (s) => chaveDoDia(s.horario))

  return (
    <article className="evento">
      <div className="evento-parede">
        <Cartaz chave={evento.cartaz} nome={evento.nome} />
      </div>
      <div className="evento-texto">
        <h1>{evento.nome}</h1>
        <p className="evento-sinopse">{evento.sinopse}</p>
        <p className="evento-ficha">
          <Classificacao valor={evento.classificacao} />
          <span>{evento.duracaoMin} minutos</span>
          <span>{evento.credito}</span>
        </p>
        <h2>Sessões</h2>
        <ol className="dias">
          {[...porDia].map(([chave, doDia]) => (
            <li key={chave}>
              <h3>{dia(doDia[0].horario)} <small>{data(doDia[0].horario)}</small></h3>
              <ul>
                {doDia.map((s) => <li key={s.id}><LinkDaSessao sessao={s} /></li>)}
              </ul>
            </li>
          ))}
        </ol>
      </div>
    </article>
  )
}
