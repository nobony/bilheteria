import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'

import {
  buscarAssentos, buscarReservaTemporaria, compraExiste, ErroApi, guardarLugares, motivoDoLimite, novoCodigo, reservar,
  soltarLugares, useCatalogo, type Assento, type Cartao, type ReservaTemporaria,
} from '../api'
import { useConta, type IdaAoLogin } from '../conta'
import { data, dia, hora, lista, preco, useTitulo } from '../formato'
import { Mapa } from '../mapa'
import { Aviso, AvisoDeFalha, Campo, Carregando, Opcoes } from '../pecas'
import { apagarRascunho, guardarRascunho, lerRascunho } from '../rascunho'

const MAXIMO = 6
const INTERVALO_MS = 10_000
const CARTOES: [Cartao, string][] = [['aprova', 'Cartão que aprova'], ['recusa', 'Cartão sem limite']]

const NAO_SABEMOS =
  'Ainda não sabemos se a compra foi concluída. Vamos conferir de novo em instantes. Se preferir, tente de novo: a mesma compra não é feita duas vezes.'
const NAO_ENCONTRADA =
  'A resposta não chegou, e a compra não apareceu na bilheteria até agora. Pode tentar de novo: a mesma compra não é feita duas vezes.'
const VENCEU_NA_DUVIDA =
  'Seu acesso venceu antes de sabermos se a compra foi concluída. Use o botão abaixo para entrar de novo: a mesma compra não é feita duas vezes.'

const TEMPO_ACABOU =
  'O tempo acabou e os lugares voltaram a ficar livres. Confira o mapa e guarde de novo.'
const NAO_ESTAO_GUARDADOS = 'Seus lugares não estão mais guardados. Confira o mapa e guarde de novo.'

const RECUSADO: Record<number, string> = {
  400: 'A bilheteria não aceitou o pedido. Confira se o nome não tem símbolos estranhos.',
  409: 'Alguém reservou um desses lugares antes de você. Confira o mapa e tente de novo.',
  412: 'O preço desta sessão acabou de mudar, e nada foi reservado. Confira o valor novo antes de confirmar.',
}

/** Quando outra pessoa entra, a key muda e a tela começa de novo, com o que o rascunho permite a ela. */
export function TelaSessao() {
  const { id = '' } = useParams()
  const { conta, falhou } = useConta()
  // Se o acesso vence, a tela continua sendo da última pessoa: ela ainda vai entrar de novo.
  const ultimoEmail = useRef<string>(undefined)
  if (conta) ultimoEmail.current = conta.email

  if (conta === undefined && !falhou) return <Carregando texto="Abrindo a sala" />
  return <Compra key={ultimoEmail.current ?? ''} id={id} email={ultimoEmail.current} />
}

function Compra({ id, email }: { id: string; email?: string }) {
  const navegar = useNavigate()
  const { catalogo, falhou, motivo, carregar } = useCatalogo()
  const { conta, acessoVenceu } = useConta()

  const [rascunho] = useState(() => lerRascunho(id, email))
  const [assentos, setAssentos] = useState<Assento[]>()
  /** Vazio se a última consulta do mapa deu certo. */
  const [mapaFalhou, setMapaFalhou] = useState('')
  const [escolhidos, setEscolhidos] = useState(rascunho.escolhidos)
  const [nomeEscrito, setNome] = useState(rascunho.nome)
  const nome = nomeEscrito ?? conta?.nome ?? ''
  const [mensagem, setMensagem] = useState(rascunho.emDuvida ? NAO_SABEMOS : '')
  const [enviando, setEnviando] = useState(false)
  const [cartao, setCartao] = useState<Cartao>(rascunho.cartao ?? 'aprova')

  // Os lugares guardados. "fim" usa performance.now(), que não muda se o relógio do computador for acertado.
  const [guardada, setGuardada] = useState<{ assentoIds: number[]; fim: number }>()
  const [agora, setAgora] = useState(() => performance.now())
  const guardadaRef = useRef(guardada)
  guardadaRef.current = guardada
  /** Cresce a cada envio: uma consulta feita antes dele não pode desfazer o que ele mudou. */
  const versaoRef = useRef(0)
  const avisoGuardado = useRef<HTMLParagraphElement>(null)
  const focarAviso = useRef(false)
  const conectado = Boolean(conta)

  // Os refs guardam o valor atual para quem roda fora da renderização: o relógio e o envio.
  const enviandoRef = useRef(false)
  const emDuvidaRef = useRef(rascunho.emDuvida)
  const escolhidosRef = useRef(escolhidos)
  escolhidosRef.current = escolhidos

  useEffect(() => {
    guardarRascunho(id, { escolhidos, nome: nomeEscrito, cartao, email: email ?? rascunho.email, emDuvida: emDuvidaRef.current })
  }, [id, escolhidos, nomeEscrito, cartao, email, rascunho])

  /** Lembra o código de um envio sem resposta, até na página recarregada. Sem código, a dúvida acabou. */
  function marcarDuvida(codigo?: string) {
    emDuvidaRef.current = codigo
    guardarRascunho(id, { emDuvida: codigo })
  }

  /** Mostra o mapa novo e tira da seleção só o que outra pessoa comprou. */
  const aplicarMapa = useCallback((mapa: Assento[]) => {
    const ocupados = new Set(mapa.filter((a) => a.ocupado).map((a) => a.id))
    const perdidos = escolhidosRef.current.filter((a) => ocupados.has(a.id))
    setAssentos(mapa)
    setMapaFalhou('')
    if (perdidos.length === 0) return
    setEscolhidos((atuais) => atuais.filter((a) => !ocupados.has(a.id)))
    const nomes = lista(perdidos.map((a) => a.nome))
    setMensagem(
      perdidos.length === 1
        ? `Alguém reservou o lugar ${nomes} antes de você. Ele saiu da sua seleção; escolha outro no mapa.`
        : `Alguém reservou os lugares ${nomes} antes de você. Eles saíram da sua seleção; escolha outros no mapa.`,
    )
  }, [])

  /** Passa a mostrar os lugares que a bilheteria diz estarem guardados. */
  const mostrarGuarda = useCallback((resposta: ReservaTemporaria, mapa: Assento[]) => {
    const instante = performance.now()
    setAgora(instante)
    setGuardada({ assentoIds: resposta.assentoIds, fim: instante + resposta.segundos * 1000 })
    setEscolhidos(mapa.filter((a) => resposta.assentoIds.includes(a.id)))
  }, [])

  const irAoIngresso = useCallback((codigo: string) => {
    apagarRascunho(id)
    navegar(`/ingresso/${codigo}`, { replace: true })
  }, [id, navegar])

  const atualizar = useCallback(async () => {
    let mapa: Assento[] | undefined
    const versao = versaoRef.current
    try {
      // O mapa vem antes: se foi a própria compra que ocupou os lugares, a consulta seguinte já a encontra.
      // 404 quer dizer que a sessão saiu de cartaz. O mapa vazio mostra isso, mas só depois de procurar a compra.
      mapa = await buscarAssentos(id).catch((erro: ErroApi) => {
        if (erro.status === 404) return []
        throw erro
      })
      const codigo = emDuvidaRef.current
      const comprado = codigo && (await compraExiste(codigo))
      // undefined: não deu para saber. null: não há nada guardado.
      const resposta = conectado
        ? await buscarReservaTemporaria().catch((erro: ErroApi) => {
            if (erro.status === 401) acessoVenceu()
            return undefined
          })
        : undefined
      // Durante um envio o mapa não muda: os lugares podem aparecer ocupados pela própria compra.
      if (enviandoRef.current) return
      if (comprado) return irAoIngresso(codigo)
      setMensagem((atual) => (atual === NAO_SABEMOS ? NAO_ENCONTRADA : atual))
      aplicarMapa(mapa)
      // Com a compra em dúvida, a seleção é da pessoa: o que está guardado não a substitui nem aparece na tela.
      if (emDuvidaRef.current) return setGuardada(undefined)
      if (resposta === undefined || versao !== versaoRef.current) return
      if (resposta && String(resposta.sessaoId) === id) {
        mostrarGuarda(resposta, mapa)
      } else if (guardadaRef.current) {
        setGuardada(undefined)
        setMensagem((atual) => atual || NAO_ESTAO_GUARDADOS)
      }
    } catch (erro) {
      if ((erro as ErroApi).status === 401) {
        // Mostra o mapa sem mexer na seleção: os lugares ocupados podem ser desta compra.
        setAssentos(mapa)
        acessoVenceu()
        setMensagem(VENCEU_NA_DUVIDA)
      } else {
        setMapaFalhou(motivoDoLimite(erro) || 'Não conseguimos falar com a bilheteria.')
      }
    }
  }, [id, conectado, aplicarMapa, mostrarGuarda, irAoIngresso, acessoVenceu])

  useEffect(() => {
    atualizar()
    const relogio = setInterval(() => {
      if (!document.hidden) atualizar()
    }, INTERVALO_MS)
    return () => clearInterval(relogio)
  }, [atualizar])

  const restante = guardada ? Math.max(0, Math.ceil((guardada.fim - agora) / 1000)) : 0

  useEffect(() => {
    if (!guardada) return
    const relogio = setInterval(() => setAgora(performance.now()), 250)
    return () => clearInterval(relogio)
  }, [guardada])

  // Depois de "Guardar", leva o foco para o aviso: o leitor de tela fica sabendo o que aconteceu.
  useEffect(() => {
    if (!guardada || !focarAviso.current) return
    focarAviso.current = false
    avisoGuardado.current?.focus()
  }, [guardada])

  // Acabou o tempo: volta à escolha. O mapa novo tira da seleção só o que já não estiver livre.
  useEffect(() => {
    if (!guardada || restante > 0 || enviandoRef.current) return
    versaoRef.current++
    setGuardada(undefined)
    // Com uma compra em dúvida, a mensagem sobre ela é mais importante e fica.
    setMensagem((atual) => (emDuvidaRef.current ? atual : TEMPO_ACABOU))
    atualizar()
  }, [guardada, restante, enviando, atualizar])

  const sessao = catalogo?.sessoes.find((s) => String(s.id) === id)
  const evento = catalogo?.eventos.find((e) => e.id === sessao?.eventoId)
  useTitulo(evento && sessao ? `${evento.nome}, ${dia(sessao.horario)} às ${hora(sessao.horario)}` : 'Sessão')

  if (catalogo && (!sessao || !evento || assentos?.length === 0)) {
    return (
      <Aviso titulo="Esta sessão não está à venda">
        <p>Ela já começou, saiu de cartaz ou o endereço está errado. Quem já tem ingresso continua com ele.</p>
        {emDuvidaRef.current && (
          <p role="alert">
            Você tentou reservar lugares aqui e a resposta não chegou. Veja em <Link to="/ingressos">Meus ingressos</Link> se
            a compra foi concluída.
          </p>
        )}
        <Link className="botao" to="/">Ver o que está em cartaz</Link>
      </Aviso>
    )
  }
  if (falhou || (mapaFalhou && !assentos)) {
    return <AvisoDeFalha motivo={motivo || mapaFalhou} tentarDeNovo={() => { carregar(); setMapaFalhou(''); atualizar() }} />
  }
  if (!sessao || !evento || !assentos) return <Carregando texto="Abrindo a sala" />

  // Com uma compra em dúvida, a tela fica como sempre foi: o botão tenta comprar de novo, com o mesmo código.
  const emDuvida = Boolean(emDuvidaRef.current) && !(enviando && guardada)
  // Sem acesso (conta nula) não há o que confirmar: a pessoa entra de novo e a consulta recupera os lugares.
  const modo = emDuvida ? 'duvida' : guardada && conta !== null ? 'confirmar' : 'escolher'

  function alternar(assento: Assento) {
    if (enviando) return
    if (modo === 'confirmar') return setMensagem('Seus lugares estão guardados. Para mudar, use "Trocar lugares".')
    setMensagem('')
    if (escolhidos.some((a) => a.id === assento.id)) {
      setEscolhidos((atuais) => atuais.filter((a) => a.id !== assento.id))
    } else if (escolhidos.length === MAXIMO) {
      setMensagem(`Cada compra leva até ${MAXIMO} lugares. Para trocar, tire um dos escolhidos.`)
    } else {
      setEscolhidos((atuais) => [...atuais, assento].sort((a, b) => a.id - b.id))
    }
  }

  /** Vai entrar na conta e volta para cá. O rascunho espera nesta aba. */
  function irEntrar(motivo: IdaAoLogin['motivo']) {
    navegar('/entrar', { state: { volta: `/sessao/${id}`, motivo } satisfies IdaAoLogin })
  }

  async function guardar() {
    if (enviandoRef.current) return
    if (escolhidos.length === 0) return setMensagem('Escolha pelo menos um lugar no mapa.')
    if (!conta) return irEntrar('comprar')

    enviandoRef.current = true
    versaoRef.current++
    setEnviando(true)
    setMensagem('')
    try {
      const resposta = await guardarLugares(Number(id), escolhidos.map((a) => a.id))
      focarAviso.current = true
      mostrarGuarda(resposta, assentos!)
      versaoRef.current++ // descarta também a consulta que começou durante o envio
      enviandoRef.current = false
    } catch (erro) {
      enviandoRef.current = false
      const { status, message } = erro as ErroApi
      if (status === 401) {
        acessoVenceu()
        irEntrar('venceu')
      } else {
        const recusado = status >= 400 && status < 500
        setMensagem(status === 409 ? RECUSADO[409] : recusado ? `${message}.` : 'Não foi possível guardar os lugares. Tente de novo.')
        // Se a resposta se perdeu, a consulta descobre se os lugares chegaram a ser guardados.
        await atualizar()
      }
    }
    setEnviando(false)
  }

  async function trocar() {
    if (enviandoRef.current) return
    enviandoRef.current = true
    versaoRef.current++
    setEnviando(true)
    setMensagem('')
    try {
      await soltarLugares()
      setGuardada(undefined)
    } catch (erro) {
      if ((erro as ErroApi).status === 401) acessoVenceu()
      else setMensagem(motivoDoLimite(erro) || 'Não foi possível soltar os lugares. Tente de novo.')
    }
    versaoRef.current++
    enviandoRef.current = false
    setEnviando(false)
  }

  async function comprar(precoCentavos: number) {
    // O ref muda na hora; o estado só na próxima renderização, tarde demais para um clique duplo.
    if (enviandoRef.current) return
    if (escolhidos.length === 0) return setMensagem('Escolha pelo menos um lugar no mapa.')
    if (!conta) return irEntrar(emDuvidaRef.current ? 'venceu' : 'comprar')
    if (!/\p{L}/u.test(nome)) return setMensagem('Escreva o nome que vai no ingresso, com pelo menos uma letra.')

    // Enquanto há dúvida, as novas tentativas usam o mesmo código. Assim a compra não é feita duas vezes.
    const duvidaAnterior = emDuvidaRef.current
    const codigo = duvidaAnterior ?? novoCodigo()
    marcarDuvida(codigo)
    versaoRef.current++
    enviandoRef.current = true
    setEnviando(true)
    setMensagem('')
    try {
      await reservar(codigo, Number(id), escolhidos.map((a) => a.id), nome.trim(), precoCentavos, cartao)
      return irAoIngresso(codigo)
    } catch (erro) {
      enviandoRef.current = false
      await explicar(erro as ErroApi, duvidaAnterior)
    }
    setEnviando(false)
  }

  /** Diz por que o envio não deu certo e confere o mapa. */
  async function explicar({ status, message }: ErroApi, duvidaAnterior?: string) {
    if (status >= 400 && status < 500) {
      // Este envio foi recusado e não gravou nada. Mas um anterior, sem resposta, ainda pode estar a caminho.
      marcarDuvida(duvidaAnterior)
      if (status === 401) {
        acessoVenceu()
        return irEntrar('venceu')
      }
      setMensagem(RECUSADO[status] ?? `${message}.`)
      if (status === 412) carregar() // busca o preço novo
    } else {
      setMensagem(NAO_SABEMOS)
    }
    await atualizar()
  }

  function enviar(e: FormEvent, precoCentavos: number) {
    e.preventDefault()
    if (modo === 'escolher') guardar()
    else comprar(precoCentavos)
  }

  const pagar = `Pagar ${preco(escolhidos.length * sessao.precoCentavos)}`
  const rotulo = enviando
    ? (modo === 'escolher' ? 'Guardando' : 'Pagando')
    : modo === 'confirmar'
      ? pagar
      : modo === 'duvida'
        ? (conta === null ? 'Entrar e pagar' : pagar)
        : (conta === null ? 'Entrar e guardar lugares' : 'Guardar lugares')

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
          {mapaFalhou && `O mapa pode estar desatualizado. ${mapaFalhou}`}
        </p>
      </section>

      <form className="canhoto" id="canhoto" onSubmit={(e) => enviar(e, sessao.precoCentavos)} noValidate>
        <h2>Seu ingresso</h2>
        <p className="canhoto-lugares" aria-live="polite">
          {escolhidos.length > 0
            ? escolhidos.map((a) => <strong key={a.id}>{a.nome} </strong>)
            : <span>Escolha até {MAXIMO} lugares no mapa</span>}
        </p>
        <dl>
          <div><dt>{escolhidos.length} × {preco(sessao.precoCentavos)}</dt><dd>{preco(escolhidos.length * sessao.precoCentavos)}</dd></div>
        </dl>
        {modo === 'confirmar' && (
          <div className="relogio">
            <p ref={avisoGuardado} tabIndex={-1}>Lugares guardados para você</p>
            {/* role="timer" não é anunciado a cada segundo pelo leitor de tela. */}
            <strong role="timer">{Math.floor(restante / 60)}:{String(restante % 60).padStart(2, '0')}</strong>
          </div>
        )}
        {/* O texto só muda uma vez, então o leitor de tela o anuncia uma vez só. O fim do tempo sai na mensagem. */}
        <p className="so-leitor" role="status">
          {modo === 'confirmar' && restante <= 60 && restante > 0 && 'Falta menos de um minuto para confirmar.'}
        </p>
        {modo !== 'escolher' && (
          <Campo
            id="nome" rotulo="Nome no ingresso" value={nome} onChange={(e) => setNome(e.target.value)}
            maxLength={80} autoComplete="name" required
          />
        )}
        {modo !== 'escolher' && (
          <>
            <Opcoes nome="cartao" legenda="Pagamento simulado" opcoes={CARTOES} valor={cartao} mudar={setCartao} />
            <p className="canhoto-nota">Não há onde digitar cartão: escolha o que ele vai responder.</p>
          </>
        )}
        <p className="mensagem" role="alert">{mensagem}</p>
        {/* "detail" conta os cliques seguidos: um clique duplo em "Guardar" não pode cair em "Pagar". */}
        <button className="botao" type="submit" disabled={enviando} onClick={(e) => e.detail > 1 && e.preventDefault()}>
          {rotulo}
        </button>
        {modo === 'confirmar' && (
          <button className="botao-texto canhoto-trocar" type="button" disabled={enviando} onClick={trocar}>
            Trocar lugares
          </button>
        )}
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
