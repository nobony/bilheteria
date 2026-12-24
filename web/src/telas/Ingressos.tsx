import { useEffect, useState } from 'react'
import { Link } from 'react-router'

import { buscarIngresso, ErroApi, type Ingresso } from '../api'
import { data, hora, lista, semana, useTitulo } from '../formato'
import { esquecer, lerGuardados } from '../guardados'
import { Aviso } from '../pecas'

function Guardado({ codigo, aoEsquecer }: { codigo: string; aoEsquecer: () => void }) {
  const [ingresso, setIngresso] = useState<Ingresso>()
  const [erro, setErro] = useState<ErroApi>()

  useEffect(() => {
    buscarIngresso(codigo).then(setIngresso).catch(setErro)
  }, [codigo])

  if (erro) {
    const sumiu = erro.status === 404 || erro.status === 400
    return (
      <div className="guardado guardado-erro">
        <p>{sumiu ? 'Este ingresso não existe mais na bilheteria.' : 'Não deu para consultar este ingresso agora.'}</p>
        <p className="guardado-codigo">{codigo}</p>
        {sumiu && <button className="botao-texto" onClick={aoEsquecer}>Tirar da lista</button>}
      </div>
    )
  }
  if (!ingresso) return <div className="guardado" role="status">Procurando ingresso</div>

  return (
    <Link className="guardado" to={`/ingresso/${codigo}`}>
      <span className="guardado-quando"><strong>{hora(ingresso.horario)}</strong> {semana(ingresso.horario)}, {data(ingresso.horario)}</span>
      <span className="guardado-evento">{ingresso.evento}</span>
      <span className="guardado-lugares">{lista(ingresso.assentos)}</span>
    </Link>
  )
}

export function TelaIngressos() {
  useTitulo('Meus ingressos')
  const [codigos, setCodigos] = useState(lerGuardados)

  function tirar(codigo: string) {
    esquecer(codigo)
    setCodigos(lerGuardados())
  }

  if (codigos.length === 0) {
    return (
      <Aviso titulo="Nenhum ingresso aqui">
        <p>O que você reservar neste navegador aparece nesta página.</p>
        <Link className="botao" to="/">Ver o que está em cartaz</Link>
      </Aviso>
    )
  }

  return (
    <div className="gaveta">
      <h1>Meus ingressos</h1>
      <p>
        A lista fica guardada só neste navegador. Se você limpar os dados dele ou trocar de aparelho, ela some;
        para não perder um ingresso, imprima ou guarde o endereço da página dele.
      </p>
      <ul>
        {codigos.map((c) => <li key={c}><Guardado codigo={c} aoEsquecer={() => tirar(c)} /></li>)}
      </ul>
    </div>
  )
}
