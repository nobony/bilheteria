import { Link } from 'react-router'

import { useCatalogo, type Evento, type Sessao } from '../api'
import { Cartaz } from '../cartazes'
import { dia, hora, useTitulo } from '../formato'
import { Lambe } from '../lambe'
import { AvisoDeFalha, Carregando, Pano, Sanefa } from '../pecas'

/** Letras soltas, para o CSS entortar algumas de leve, como as que se encaixam à mão no trilho. */
function LetrasMoveis({ texto }: { texto: string }) {
  return (
    <span className="letras" aria-hidden="true">
      {texto.split(' ').map((palavra, i) => (
        <span className="palavra" key={i}>
          {[...palavra].map((letra, j) => <span key={j}>{letra}</span>)}
        </span>
      ))}
    </span>
  )
}

function Letreiro({ eventos, sessoes }: { eventos: Evento[]; sessoes: Sessao[] }) {
  return (
    <section className="fachada" aria-label="Próximas sessões">
      <h1><Lambe texto="Bilheteria" /></h1>
      <div className="letreiro">
        <ul>
          {sessoes.slice(0, 6).map((sessao) => {
            const evento = eventos.find((e) => e.id === sessao.eventoId)
            if (!evento) return null
            const quando = `${dia(sessao.horario)} ${hora(sessao.horario)}`
            return (
              <li key={sessao.id}>
                <Link to={`/sessao/${sessao.id}`} aria-label={`${evento.nome}, ${quando}`}>
                  <LetrasMoveis texto={evento.nome} />
                  <LetrasMoveis texto={quando} />
                </Link>
              </li>
            )
          })}
          {sessoes.length === 0 && (
            <li className="letreiro-vazio">
              <span className="so-leitor">Sem sessões por enquanto</span>
              <LetrasMoveis texto="Sem sessões por enquanto" />
            </li>
          )}
        </ul>
      </div>
      <div className="marquise" aria-hidden="true" />
    </section>
  )
}

function CartazNaParede({ evento, sessoes }: { evento: Evento; sessoes: Sessao[] }) {
  const proxima = sessoes.find((s) => s.eventoId === evento.id)
  return (
    <li>
      <Link to={`/evento/${evento.id}`}>
        <Cartaz chave={evento.cartaz} nome={evento.nome} />
        <h3>{evento.nome}</h3>
        {proxima && <p>Próxima sessão: {dia(proxima.horario)}, {hora(proxima.horario)}</p>}
      </Link>
    </li>
  )
}

export function TelaInicio() {
  useTitulo()
  const { catalogo, falhou, carregar } = useCatalogo()

  if (falhou) return <AvisoDeFalha tentarDeNovo={carregar} />
  if (!catalogo) return <Carregando texto="Acendendo o letreiro" />

  const { eventos, sessoes } = catalogo
  const filmes = eventos.filter((e) => e.tipo === 'cinema')
  const pecas = eventos.filter((e) => e.tipo === 'teatro')

  return (
    <>
      <Letreiro eventos={eventos} sessoes={sessoes} />
      {filmes.length > 0 && (
        <section className="faixa-cinema">
          <h2><Lambe texto="Cinema" /></h2>
          <ul className="parede">
            {filmes.map((e) => <CartazNaParede key={e.id} evento={e} sessoes={sessoes} />)}
          </ul>
        </section>
      )}
      {pecas.length > 0 && (
        <section className="faixa-teatro">
          <Pano lado="esquerdo" />
          <Pano lado="direito" />
          <Sanefa />
          <h2><Lambe texto="Teatro" /></h2>
          <ul className="palco">
            {pecas.map((e) => <CartazNaParede key={e.id} evento={e} sessoes={sessoes} />)}
          </ul>
        </section>
      )}
    </>
  )
}
