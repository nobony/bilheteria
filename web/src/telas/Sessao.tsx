import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'

import { buscarAssentos, compraExiste, ErroApi, novoCodigo, reservar, useCatalogo, type Assento } from '../api'
import { data, dia, hora, lista, preco, useTitulo } from '../formato'
import { guardar } from '../guardados'
import { Mapa } from '../mapa'
import { Aviso, AvisoDeFalha, Carregando } from '../pecas'

const MAXIMO = 6
const INTERVALO_MS = 10_000

const NAO_SABEMOS =
  'A conexão falhou e ainda não sabemos se a compra foi concluída. Vamos conferir de novo em instantes. Se preferir, tente de novo: a mesma compra não é feita duas vezes.'
const NAO_ENCONTRADA =
  'A conexão falhou e a compra não apareceu na bilheteria até agora. Pode tentar de novo: a mesma compra não é feita duas vezes.'

export function TelaSessao() {
  const { id = '' } = useParams()
  const navegar = useNavigate()
  const { catalogo, falhou, carregar } = useCatalogo()

  const [assentos, setAssentos] = useState<Assento[]>()
  const [mapaFalhou, setMapaFalhou] = useState(false)
  const [escolhidos, setEscolhidos] = useState<Assento[]>([])
  const [nome, setNome] = useState('')
  const [mensagem, setMensagem] = useState('')
  const [enviando, setEnviando] = useState(false)

  // Um código por visita a esta tela, sorteado antes do envio. É com ele que se descobre se a compra foi gravada.
  const [codigo] = useState(novoCodigo)

  // Os refs guardam o valor atual para quem roda fora da renderização: o relógio e o envio.
  const enviandoRef = useRef(false)
  const incertoRef = useRef(false) // vira true quando um envio fica sem resposta clara
  const escolhidosRef = useRef(escolhidos)
  escolhidosRef.current = escolhidos

  /** Mostra o mapa novo e tira da seleção só o que outra pessoa comprou. Devolve o que saiu. */
  const aplicarMapa = useCallback((mapa: Assento[]) => {
    const ocupados = new Set(mapa.filter((a) => a.ocupado).map((a) => a.id))
    const perdidos = escolhidosRef.current.filter((a) => ocupados.has(a.id))
    setAssentos(mapa)
    setMapaFalhou(false)
    if (perdidos.length > 0) {
      setEscolhidos((atuais) => atuais.filter((a) => !ocupados.has(a.id)))
      const nomes = lista(perdidos.map((a) => a.nome))
      setMensagem(
        perdidos.length === 1
          ? `Alguém reservou o lugar ${nomes} antes de você. Ele saiu da sua seleção; escolha outro no mapa.`
          : `Alguém reservou os lugares ${nomes} antes de você. Eles saíram da sua seleção; escolha outros no mapa.`,
      )
    }
    return perdidos
  }, [])

  const irAoIngresso = useCallback(() => {
    guardar(codigo)
    navegar(`/ingresso/${codigo}`, { replace: true })
  }, [codigo, navegar])

  const atualizar = useCallback(async () => {
    try {
      const mapa = await buscarAssentos(id)
      // Os lugares podem aparecer ocupados pela própria compra. Por isso o mapa não muda durante o envio e,
      // depois de um envio incerto, a compra é procurada antes de dizer que outra pessoa os levou.
      const comprado = incertoRef.current && (await compraExiste(codigo))
      if (enviandoRef.current) return
      if (comprado) return irAoIngresso()
      setMensagem((atual) => (atual === NAO_SABEMOS ? NAO_ENCONTRADA : atual))
      aplicarMapa(mapa)
    } catch {
      setMapaFalhou(true)
    }
  }, [id, codigo, aplicarMapa, irAoIngresso])

  useEffect(() => {
    atualizar()
    const relogio = setInterval(() => {
      if (!document.hidden) atualizar()
    }, INTERVALO_MS)
    return () => clearInterval(relogio)
  }, [atualizar])

  const sessao = catalogo?.sessoes.find((s) => String(s.id) === id)
  const evento = catalogo?.eventos.find((e) => e.id === sessao?.eventoId)
  useTitulo(evento && sessao ? `${evento.nome}, ${dia(sessao.horario)} às ${hora(sessao.horario)}` : 'Sessão')

  if (catalogo && (!sessao || !evento || assentos?.length === 0)) {
    return (
      <Aviso titulo="Esta sessão já começou">
        <p>Ela não está mais à venda, ou o endereço está errado.</p>
        <Link className="botao" to="/">Ver o que está em cartaz</Link>
      </Aviso>
    )
  }
  if (falhou || (mapaFalhou && !assentos)) {
    return <AvisoDeFalha tentarDeNovo={() => { carregar(); setMapaFalhou(false); atualizar() }} />
  }
  if (!sessao || !evento || !assentos) return <Carregando texto="Abrindo a sala" />

  function alternar(assento: Assento) {
    if (enviando) return
    setMensagem('')
    if (escolhidos.some((a) => a.id === assento.id)) {
      setEscolhidos((atuais) => atuais.filter((a) => a.id !== assento.id))
    } else if (escolhidos.length === MAXIMO) {
      setMensagem(`Cada compra leva até ${MAXIMO} lugares. Para trocar, tire um dos escolhidos.`)
    } else {
      setEscolhidos((atuais) => [...atuais, assento].sort((a, b) => a.id - b.id))
    }
  }

  async function comprar(e: FormEvent) {
    e.preventDefault()
    // O ref muda na hora; o estado só na próxima renderização, tarde demais para um clique duplo.
    if (enviandoRef.current) return
    if (escolhidos.length === 0) {
      setMensagem('Escolha pelo menos um lugar no mapa.')
      return
    }
    if (!/\p{L}/u.test(nome)) {
      setMensagem('Escreva o nome que vai no ingresso, com pelo menos uma letra.')
      return
    }
    enviandoRef.current = true
    setEnviando(true)
    setMensagem('')
    try {
      await reservar(codigo, Number(id), escolhidos.map((a) => a.id), nome.trim())
      irAoIngresso()
    } catch (erro) {
      await explicar(erro as ErroApi)
      enviandoRef.current = false
      setEnviando(false)
    }
  }

  /** Diz por que o envio não deu certo. Se a compra foi gravada mesmo assim, leva ao ingresso. */
  async function explicar(erro: ErroApi) {
    const recusado = erro.status >= 400 && erro.status < 500
    if (!recusado) incertoRef.current = true

    let motivo = `${erro.message}.`
    if (!recusado) motivo = NAO_ENCONTRADA
    if (erro.status === 400) motivo = 'A bilheteria não aceitou o pedido. Confira se o nome não tem símbolos estranhos.'
    if (erro.status === 409) motivo = 'Alguém reservou um desses lugares antes de você. Confira o mapa e tente de novo.'

    if (erro.status !== 409 && !incertoRef.current) {
      setMensagem(`${motivo} Nada foi reservado.`)
      return
    }
    try {
      // O mapa vem antes: se foi a própria compra que ocupou os lugares, a consulta seguinte já a encontra.
      const mapa = await buscarAssentos(id)
      if (await compraExiste(codigo)) return irAoIngresso()
      if (aplicarMapa(mapa).length === 0) setMensagem(motivo)
    } catch {
      setMensagem(incertoRef.current ? NAO_SABEMOS : motivo)
    }
  }

  return (
    <div className="sessao">
      <section className="sala" aria-labelledby="titulo-sessao">
        <h1 id="titulo-sessao">{evento.nome}</h1>
        <p className="sala-dados">
          {sessao.sala}, {dia(sessao.horario)} ({data(sessao.horario)}) às {hora(sessao.horario)}.{' '}
          <Link to={`/evento/${evento.id}`}>Trocar de sessão</Link>
        </p>
        <Mapa assentos={assentos} salaTipo={sessao.salaTipo} escolhidos={escolhidos.map((a) => a.id)} alternar={alternar} />
        <ul className="legenda">
          <li><span className="lugar lugar-livre" aria-hidden="true">7</span> Livre</li>
          <li><span className="lugar lugar-escolhido" aria-hidden="true">7</span> Escolhido</li>
          <li><span className="lugar lugar-ocupado" aria-hidden="true" /> Ocupado</li>
        </ul>
        <p className="mapa-parado" role="status">
          {mapaFalhou && 'O mapa pode estar desatualizado: não conseguimos falar com a bilheteria.'}
        </p>
      </section>

      <form className="canhoto" id="canhoto" onSubmit={comprar} noValidate>
        <h2>Seu ingresso</h2>
        <p className="canhoto-lugares" aria-live="polite">
          {escolhidos.length > 0
            ? escolhidos.map((a) => <strong key={a.id}>{a.nome} </strong>)
            : <span>Escolha até {MAXIMO} lugares no mapa</span>}
        </p>
        <dl>
          <div><dt>{escolhidos.length} × {preco(sessao.precoCentavos)}</dt><dd>{preco(escolhidos.length * sessao.precoCentavos)}</dd></div>
        </dl>
        <label htmlFor="nome">Nome no ingresso</label>
        <input id="nome" value={nome} onChange={(e) => setNome(e.target.value)} maxLength={80} autoComplete="name" required />
        <p className="canhoto-mensagem" role="alert">{mensagem}</p>
        <button className="botao" type="submit" disabled={enviando}>
          {enviando ? 'Reservando' : 'Reservar lugares'}
        </button>
        <p className="canhoto-nota">É uma demonstração: nada é cobrado.</p>
      </form>

      {escolhidos.length > 0 && (
        <a className="barra-celular" href="#canhoto">
          <span>{lista(escolhidos.map((a) => a.nome))}</span>
          <span>Continuar</span>
        </a>
      )}
    </div>
  )
}
