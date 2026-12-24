import { useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router'

import { buscarIngresso, cancelarCompra, ErroApi, type Ingresso } from '../api'
import { Cartaz } from '../cartazes'
import { useConta } from '../conta'
import { data, hora, preco, semana, useTitulo } from '../formato'
import { Aviso, AvisoDeFalha, Carregando, Classificacao } from '../pecas'

const quando = (iso: string) => `${data(iso)} às ${hora(iso)}`

/** O que aconteceu com a compra: quando foi feita, quanto foi pago e o que foi devolvido. */
function Historico({ ingresso: { compradoEm, pago, canceladoEm, estornadoEm, sessaoCancelada } }: { ingresso: Ingresso }) {
  return (
    <ul className="historico">
      <li>Comprado em {quando(compradoEm)}</li>
      <li>{pago ? `Pago ${preco(pago.valorCentavos)} em ${quando(pago.quando)} (simulação)` : 'Sem pagamento registrado'}</li>
      {sessaoCancelada && <li>A bilheteria cancelou esta sessão</li>}
      {canceladoEm && <li>Cancelado em {quando(canceladoEm)}</li>}
      {canceladoEm && (
        <li>{pago && estornadoEm ? `Devolvido ${preco(pago.valorCentavos)} em ${quando(estornadoEm)}` : 'Nada a devolver'}</li>
      )}
    </ul>
  )
}

/** Cancelar pede confirmação na própria página. O resultado mostrado é sempre o que a bilheteria responder depois. */
function Cancelamento({ codigo, aberto, atualizar }: {
  codigo: string
  /** Falso depois que a sessão começa. O componente continua na tela para a recusa não sumir. */
  aberto: boolean
  atualizar: (ingresso: Ingresso) => void
}) {
  const { acessoVenceu } = useConta()
  const [confirmando, setConfirmando] = useState(false)
  const [enviando, setEnviando] = useState(false)
  const [mensagem, setMensagem] = useState('')
  const pergunta = useRef<HTMLParagraphElement>(null)
  const abrir = useRef<HTMLButtonElement>(null)
  const voltou = useRef(false)

  // Ao abrir, o foco vai para a pergunta, e não para o botão que cancela. "Voltar" o devolve a quem abriu.
  useEffect(() => {
    if (confirmando) pergunta.current?.focus()
    else if (voltou.current) abrir.current?.focus()
    voltou.current = false
  }, [confirmando])

  async function cancelar() {
    setEnviando(true)
    setMensagem('')
    let falha: ErroApi | undefined
    await cancelarCompra(codigo).catch((e: ErroApi) => (falha = e))
    try {
      // Mesmo que a resposta se tenha perdido, a consulta mostra a situação real.
      const atual = await buscarIngresso(codigo)
      if (!atual.canceladoEm) {
        setMensagem(falha && falha.status >= 400 && falha.status < 500
          ? `${falha.message}.`
          : 'O cancelamento não foi feito. Tente de novo.')
      }
      atualizar(atual)
    } catch (e) {
      if ((e as ErroApi).status === 401) acessoVenceu()
      else setMensagem('Não sabemos se o cancelamento foi feito. Recarregue a página para conferir.')
    }
    setEnviando(false)
  }

  return (
    <div className="cancelamento">
      {aberto && (confirmando ? (
        <>
          <p ref={pergunta} tabIndex={-1}>Cancelar esta compra inteira? Os lugares voltam à venda e não dá para desfazer.</p>
          <button className="botao" disabled={enviando} onClick={cancelar}>
            {enviando ? 'Cancelando' : 'Sim, cancelar a compra'}
          </button>
          <button className="botao-texto" disabled={enviando} onClick={() => { voltou.current = true; setConfirmando(false) }}>
            Voltar
          </button>
        </>
      ) : (
        <button className="botao-texto" ref={abrir} onClick={() => setConfirmando(true)}>Cancelar compra</button>
      ))}
      <p role="alert">{mensagem}</p>
    </div>
  )
}

export function TelaIngresso() {
  const { codigo = '' } = useParams()
  const { acessoVenceu } = useConta()
  const [ingresso, setIngresso] = useState<Ingresso>()
  const [erro, setErro] = useState<ErroApi>()
  const [tentativa, setTentativa] = useState(0)
  const historico = useRef<HTMLDivElement>(null)
  useTitulo(ingresso ? `Ingresso para ${ingresso.evento}` : 'Ingresso')

  useEffect(() => {
    setErro(undefined)
    buscarIngresso(codigo).then(setIngresso).catch((e: ErroApi) => (e.status === 401 ? acessoVenceu() : setErro(e)))
  }, [codigo, tentativa, acessoVenceu])

  // 400 é um código que nem tem formato de código; para quem lê, dá no mesmo que não existir.
  if (erro?.status === 404 || erro?.status === 400) {
    return (
      <Aviso titulo="Este ingresso não está na sua conta">
        <p>
          Confira se o código foi copiado inteiro e se você entrou com a conta que fez a compra.
          Compras de antes das contas não abrem mais por aqui.
        </p>
        <Link className="botao" to="/ingressos">Meus ingressos</Link>
      </Aviso>
    )
  }
  if (erro) return <AvisoDeFalha tentarDeNovo={() => setTentativa(tentativa + 1)} />
  if (!ingresso) return <Carregando texto="Procurando o seu ingresso" />

  const cancelado = Boolean(ingresso.canceladoEm)

  /** Depois de cancelar, o botão some: o foco vai para o que aconteceu, e o leitor de tela lê. */
  function atualizar(atual: Ingresso) {
    setIngresso(atual)
    if (atual.canceladoEm) setTimeout(() => historico.current?.focus())
  }

  return (
    <div className="balcao">
      <article className={`ingresso ${cancelado ? 'cancelado' : ''}`}>
        <div className="ingresso-arte"><Cartaz estilo={ingresso} nome={ingresso.evento} /></div>
        <div className="ingresso-corpo">
          {cancelado && <p className="ingresso-carimbo">Cancelado</p>}
          <h1>{ingresso.evento}</h1>
          <p className="ingresso-quando">
            <strong>{hora(ingresso.horario)}</strong>
            <span>{semana(ingresso.horario)}<br />{data(ingresso.horario)}</span>
          </p>
          <p className="ingresso-sala">{ingresso.sala} <Classificacao valor={ingresso.classificacao} /></p>
          <p className="ingresso-nome">{ingresso.nomeCliente}</p>
        </div>
        <div className="ingresso-canhoto">
          <h2>{ingresso.assentos.length === 1 ? 'Lugar' : 'Lugares'}</h2>
          <p className={`ingresso-assentos ${ingresso.assentos.length > 2 ? 'muitos' : ''}`}>
            {ingresso.assentos.map((a) => <strong key={a}>{a} </strong>)}
          </p>
          <p>{preco(ingresso.totalCentavos)}</p>
          <p className="ingresso-codigo">Código<br />{ingresso.codigo}</p>
        </div>
      </article>
      <div className="balcao-historico" ref={historico} tabIndex={-1}>
        <Historico ingresso={ingresso} />
      </div>
      <div className="balcao-acoes">
        {!cancelado && <button className="botao" onClick={() => window.print()}>Imprimir ingresso</button>}
        <Link to="/ingressos">Meus ingressos</Link>
        <Link to="/">Em cartaz</Link>
      </div>
      {!cancelado && (
        <Cancelamento codigo={ingresso.codigo} aberto={new Date(ingresso.horario) > new Date()} atualizar={atualizar} />
      )}
    </div>
  )
}
