import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'

import { cancelarSessao, criarSessao, mudarPreco, type EventoDaCabine, type SessaoDaCabine } from '../../administracao'
import { chaveDoDia, data, dia, hora, lerCentavos, preco, reais } from '../../formato'
import { Campo, ligar, Rotulado } from '../../pecas'
import { useEnvio, type Pronto } from './Cabine'

const PRECO_MAXIMO = 100_000
const PRECO_ERRADO = 'Escreva em reais, como 28,00. O máximo é 1.000,00.'

function lerPreco(texto: string) {
  const centavos = lerCentavos(texto)
  return centavos !== undefined && centavos <= PRECO_MAXIMO ? centavos : undefined
}

function LinhaDaSessao({ sessao, carregar }: { sessao: SessaoDaCabine; carregar: Pronto['carregar'] }) {
  const [aberto, setAberto] = useState<'preco' | 'cancelar'>()
  const [valor, setValor] = useState('')
  const { enviando, falha, setFalha, mandar } = useEnvio(carregar)
  const nome = `${data(sessao.horario)} às ${hora(sessao.horario)}`

  function abrir(qual?: 'preco' | 'cancelar') {
    setValor(reais(sessao.precoCentavos))
    setFalha('')
    setAberto(qual)
  }

  async function salvarPreco(e: FormEvent) {
    e.preventDefault()
    const centavos = lerPreco(valor)
    if (centavos === undefined) return setFalha(PRECO_ERRADO)
    const deuCerto = await mandar(() => mudarPreco(sessao.id, sessao.versao, centavos), (erro) => {
      if (erro.status !== 412) return undefined
      carregar()
      return 'Outra pessoa mudou esta sessão agora há pouco. Volte, confira o preço atual e tente de novo.'
    })
    if (deuCerto) setAberto(undefined)
  }

  function cancelar() {
    mandar(() => cancelarSessao(sessao.id, sessao.vendidos > 0), (erro) => {
      // 404: a sessão já não existe como a tela a mostra. 409: venderam enquanto a tela mostrava zero.
      if (erro.status === 404 || erro.status === 409) carregar()
      return undefined
    })
  }

  return (
    <li className="agenda-linha">
      <strong>{hora(sessao.horario)}</strong>
      <span className="agenda-fim">até {hora(sessao.fim)}</span>
      <span className="agenda-sala">{sessao.sala}</span>
      <span className="agenda-vendidos">{sessao.vendidos} de {sessao.lugares} vendidos</span>
      {aberto === undefined && (
        <span className="agenda-botoes">
          <button className="botao-texto" onClick={() => abrir('preco')} aria-label={`${preco(sessao.precoCentavos)}, mudar o preço de ${nome}`}>
            {preco(sessao.precoCentavos)}
          </button>
          <button className="botao-texto" onClick={() => abrir('cancelar')} aria-label={`Cancelar a sessão de ${nome}`}>Cancelar</button>
        </span>
      )}
      {aberto === 'preco' && (
        <form className="agenda-acao" onSubmit={salvarPreco} noValidate>
          <label htmlFor={`preco-${sessao.id}`}>Preço novo, em reais</label>
          <input
            id={`preco-${sessao.id}`} inputMode="decimal" autoFocus value={valor} onChange={(e) => setValor(e.target.value)}
            aria-invalid={!!falha} aria-describedby={falha ? `falha-${sessao.id}` : undefined}
          />
          <button className="carimbo" disabled={enviando}>Salvar</button>
          <button type="button" className="botao-texto" onClick={() => abrir()}>Voltar</button>
          {sessao.vendidos > 0 && <p>Quem já comprou continua com o preço que pagou.</p>}
        </form>
      )}
      {aberto === 'cancelar' && (
        <div className="agenda-acao">
          <p>
            Cancelar {nome}? Não dá para desfazer.
            {sessao.vendidos === 1 && ' 1 lugar vendido será cancelado, e o que foi pago por ele, devolvido.'}
            {sessao.vendidos > 1 && ` ${sessao.vendidos} lugares vendidos serão cancelados, e o que foi pago, devolvido.`}
          </p>
          <button className="carimbo" autoFocus disabled={enviando} onClick={cancelar}>
            {sessao.vendidos > 0 ? 'Cancelar e devolver' : 'Cancelar a sessão'}
          </button>
          <button className="botao-texto" onClick={() => abrir()}>Voltar</button>
        </div>
      )}
      {falha && <p className="campo-erro" role="alert" id={`falha-${sessao.id}`}>{falha}</p>}
    </li>
  )
}

/** O que já ocupa a sala no dia escolhido, para a pessoa achar um horário livre antes de tentar. */
function Ocupacao({ sessoes, sala, quando }: { sessoes: SessaoDaCabine[]; sala: string; quando: string }) {
  if (!sala || !quando) return null
  const doDia = sessoes.filter((s) => String(s.salaId) === sala && [s.horario, s.fim].some((h) => chaveDoDia(h) === quando))
  return (
    <div className="ocupacao">
      <h4>Já marcado na sala nesse dia</h4>
      {doDia.length === 0 ? <p>Nada.</p> : (
        <ul>
          {doDia.map((s) => <li key={s.id}><strong>{hora(s.horario)} às {hora(s.fim)}</strong> {s.evento}</li>)}
        </ul>
      )}
    </div>
  )
}

type Campos = 'data' | 'hora' | 'sala' | 'preco'

function NovaSessao({ evento, salas, sessoes, carregar }: { evento: EventoDaCabine } & Pick<Pronto, 'salas' | 'sessoes' | 'carregar'>) {
  const abertas = salas.filter((s) => !s.arquivada)
  const [campos, setCampos] = useState<Record<Campos, string>>({ data: '', hora: '', sala: '', preco: '' })
  const [erros, setErros] = useState<Partial<Record<Campos, string>>>({})
  const [aviso, setAviso] = useState('')
  const { enviando, falha, setFalha, mandar } = useEnvio(carregar)

  const campo = (nome: Campos) => ({
    value: campos[nome],
    onChange: (e: { target: { value: string } }) => {
      setCampos({ ...campos, [nome]: e.target.value })
      setAviso('')
    },
  })

  /** Mostra os erros junto dos campos e leva o foco ao primeiro. */
  function mostrar(encontrados: Partial<Record<Campos, string>>) {
    setErros(encontrados)
    const primeiro = Object.keys(encontrados)[0]
    if (primeiro) document.getElementById(`sessao-${primeiro}`)?.focus()
  }

  async function criar(e: FormEvent) {
    e.preventDefault()
    setAviso('')
    setFalha('')
    const precoCentavos = lerPreco(campos.preco)
    mostrar({
      ...(!campos.data && { data: 'Escolha o dia.' }),
      ...(!campos.hora && { hora: 'Escolha a hora.' }),
      ...(!campos.sala && { sala: 'Escolha a sala.' }),
      ...(precoCentavos === undefined && { preco: PRECO_ERRADO }),
    })
    if (!campos.data || !campos.hora || !campos.sala || precoCentavos === undefined) return
    const pedido = {
      eventoId: evento.id,
      salaId: Number(campos.sala),
      horarioDeBrasilia: `${campos.data}T${campos.hora}`,
      precoCentavos,
    }
    const deuCerto = await mandar(() => criarSessao(pedido), ({ status, message }) => {
      if (status !== 409 && status !== 400) return undefined
      mostrar(status === 409 ? { hora: `${message}.` } : { data: 'A sessão precisa começar no futuro e em até um ano.' })
      return ''
    })
    // Os campos ficam: para repetir a sessão em outro dia, basta mudar a data.
    if (deuCerto) setAviso(`Sessão criada: ${campos.data.split('-').reverse().join('/')} às ${campos.hora.replace(':', 'h')}.`)
  }

  if (abertas.length === 0) return <p>Para criar sessões, <Link to="/cabine/salas">cadastre uma sala</Link>.</p>

  return (
    <form className="nova-sessao" onSubmit={criar} noValidate>
      <h3>Nova sessão</h3>
      <div className="nova-sessao-campos">
        <Campo id="sessao-data" rotulo="Dia" type="date" min={chaveDoDia(new Date())} erro={erros.data} required {...campo('data')} />
        <Campo id="sessao-hora" rotulo="Hora de Brasília" type="time" erro={erros.hora} required {...campo('hora')} />
        <Rotulado id="sessao-sala" rotulo="Sala" erro={erros.sala}>
          <select {...ligar({ id: 'sessao-sala', erro: erros.sala })} required {...campo('sala')}>
            <option value="">Escolha</option>
            {abertas.map((s) => <option key={s.id} value={s.id}>{s.nome}, {s.lugares} lugares</option>)}
          </select>
        </Rotulado>
        <Campo id="sessao-preco" rotulo="Preço em reais" inputMode="decimal" placeholder="28,00" erro={erros.preco} required {...campo('preco')} />
      </div>
      <Ocupacao sessoes={sessoes} sala={campos.sala} quando={campos.data} />
      <p className="mensagem" role="alert">{falha}</p>
      <div className="ficha-fim">
        <button className="botao" type="submit" disabled={enviando}>{enviando ? 'Criando' : 'Criar sessão'}</button>
        <p role="status">{aviso}</p>
      </div>
      <p className="cabine-nota">
        Ocupa a sala por {evento.duracaoMin} minutos e mais 15 de intervalo. Depois de criada, só o preço muda.
        Para trocar dia, hora ou sala, cancele e crie outra; o que foi vendido é devolvido.
      </p>
    </form>
  )
}

export function SessoesDoEvento({ evento, salas, sessoes, carregar }: { evento: EventoDaCabine } & Pick<Pronto, 'salas' | 'sessoes' | 'carregar'>) {
  const minhas = sessoes.filter((s) => s.eventoId === evento.id)
  return (
    <section className="cabine-folha">
      <h2>Sessões</h2>
      <div className="sessoes-do-evento">
        <NovaSessao evento={evento} salas={salas} sessoes={sessoes} carregar={carregar} />
        {minhas.length === 0 ? <p>Nenhuma sessão marcada.</p> : (
          <ol className="agenda">
            {[...Map.groupBy(minhas, (s) => chaveDoDia(s.horario))].map(([chave, doDia]) => (
              <li key={chave}>
                <h3>{dia(doDia[0].horario)} <small>{data(doDia[0].horario)}</small></h3>
                <ul>{doDia.map((s) => <LinhaDaSessao key={s.id} sessao={s} carregar={carregar} />)}</ul>
              </li>
            ))}
          </ol>
        )}
      </div>
    </section>
  )
}
