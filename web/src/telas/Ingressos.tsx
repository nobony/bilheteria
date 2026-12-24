import { useEffect, useState } from 'react'
import { Link } from 'react-router'

import { buscarIngressos, ErroApi, type Ingresso } from '../api'
import { useConta } from '../conta'
import { data, hora, lista, semana, useTitulo } from '../formato'
import { esquecer, lerGuardados } from '../guardados'
import { Aviso, AvisoDeFalha, Carregando } from '../pecas'

function LinkDoIngresso({ ingresso }: { ingresso: Ingresso }) {
  return (
    <Link className={`guardado ${ingresso.canceladoEm ? 'guardado-cancelado' : ''}`} to={`/ingresso/${ingresso.codigo}`}>
      <span className="guardado-quando"><strong>{hora(ingresso.horario)}</strong> {semana(ingresso.horario)}, {data(ingresso.horario)}</span>
      <span className="guardado-evento">
        {ingresso.evento}
        {ingresso.canceladoEm && <strong className="guardado-selo">Cancelado</strong>}
      </span>
      <span className="guardado-lugares">{lista(ingresso.assentos)}</span>
    </Link>
  )
}

function Lista({ titulo, ingressos }: { titulo: string; ingressos: Ingresso[] }) {
  if (ingressos.length === 0) return null
  return (
    <section className="grupo">
      <h2>{titulo}</h2>
      <ul>
        {ingressos.map((i) => <li key={i.codigo}><LinkDoIngresso ingresso={i} /></li>)}
      </ul>
    </section>
  )
}

/** Compras feitas neste navegador antes de existir conta. A bilheteria não sabe de quem elas são. */
function Antigas({ codigos, tirar }: { codigos: string[]; tirar: (codigo: string) => void }) {
  return (
    <section className="antigas">
      <h2>Compras de antes das contas</h2>
      <p>
        Foram feitas neste navegador quando ainda não havia login. Os lugares continuam reservados, mas o ingresso
        não abre mais por aqui. Com o código, quem cuida do site pode passar a compra para a sua conta.
      </p>
      <ul>
        {codigos.map((codigo) => (
          <li key={codigo} className="guardado guardado-antigo">
            <p className="guardado-codigo">{codigo}</p>
            <button className="botao-texto" onClick={() => tirar(codigo)} aria-label={`Tirar da lista o código ${codigo}`}>
              Tirar da lista
            </button>
          </li>
        ))}
      </ul>
    </section>
  )
}

export function TelaIngressos() {
  useTitulo('Meus ingressos')
  const { acessoVenceu } = useConta()
  const [ingressos, setIngressos] = useState<Ingresso[]>()
  const [falhou, setFalhou] = useState(false)
  const [tentativa, setTentativa] = useState(0)
  const [guardados, setGuardados] = useState(lerGuardados)

  useEffect(() => {
    setFalhou(false)
    buscarIngressos().then(setIngressos).catch((erro: ErroApi) => (erro.status === 401 ? acessoVenceu() : setFalhou(true)))
  }, [tentativa, acessoVenceu])

  if (falhou) return <AvisoDeFalha tentarDeNovo={() => setTentativa(tentativa + 1)} />
  if (!ingressos) return <Carregando texto="Procurando os seus ingressos" />

  // Uma compra antiga que já foi passada para esta conta aparece na lista de cima.
  const antigas = guardados.filter((codigo) => !ingressos.some((i) => i.codigo === codigo))

  if (ingressos.length === 0 && antigas.length === 0) {
    return (
      <Aviso titulo="Nenhum ingresso aqui">
        <p>O que você reservar com esta conta aparece nesta página, em qualquer aparelho.</p>
        <Link className="botao" to="/">Ver o que está em cartaz</Link>
      </Aviso>
    )
  }

  const agora = Date.now()
  const vale = (i: Ingresso) => !i.canceladoEm && Date.parse(i.horario) > agora
  // Os próximos, do que acontece primeiro ao último. Os outros, do mais recente ao mais antigo.
  const porHorario = [...ingressos].sort((a, b) => Date.parse(a.horario) - Date.parse(b.horario))
  const proximos = porHorario.filter(vale)
  const outros = porHorario.filter((i) => !vale(i)).reverse()

  function tirar(codigo: string) {
    esquecer(codigo)
    setGuardados(lerGuardados())
  }

  return (
    <div className="gaveta">
      <h1>Meus ingressos</h1>
      {ingressos.length === 0 && <p>Nenhum ingresso nesta conta ainda.</p>}
      <Lista titulo="Próximos" ingressos={proximos} />
      <Lista titulo="Passados e cancelados" ingressos={outros} />
      {antigas.length > 0 && <Antigas codigos={antigas} tirar={tirar} />}
    </div>
  )
}
