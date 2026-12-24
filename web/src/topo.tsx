import { useState } from 'react'
import { Link, NavLink, useLocation } from 'react-router'

import { sair } from './api'
import { useConta, type IdaAoLogin } from './conta'
import { apagarTodosOsRascunhos } from './rascunho'

function QuemEntrou() {
  const { conta } = useConta()
  const { pathname } = useLocation()
  const [falhou, setFalhou] = useState(false)

  async function aoSair() {
    setFalhou(false)
    try {
      await sair()
      apagarTodosOsRascunhos()
      // Recarrega a página inteira, para não sobrar na memória nada de quem saiu.
      window.location.assign('/')
    } catch {
      setFalhou(true)
    }
  }

  if (conta === undefined) return null
  if (conta === null) {
    // As telas de login já têm o próprio "Entrar", que sabe para onde a pessoa quer voltar.
    if (pathname === '/entrar' || pathname === '/criar-conta') return null
    return <Link className="topo-entrar" to="/entrar" state={{ volta: pathname } satisfies IdaAoLogin}>Entrar</Link>
  }
  return (
    <div className="topo-conta">
      <span className="topo-nome" title={conta.email}>{conta.nome}</span>
      <button onClick={aoSair}>Sair</button>
      {falhou && <p role="alert">Não deu para sair. Você continua conectado; tente de novo.</p>}
    </div>
  )
}

export function Topo() {
  const noInicio = useLocation().pathname === '/'
  const { conta } = useConta()
  return (
    <header className="topo">
      {/* No início, o nome da casa já está em letras grandes na fachada. */}
      {!noInicio && <Link className="topo-marca" to="/">Bilheteria</Link>}
      <nav aria-label="Principal">
        <NavLink to="/" end>Em cartaz</NavLink>
        <NavLink to="/ingressos">Meus ingressos</NavLink>
        {conta?.administrador && <NavLink to="/cabine">Cabine</NavLink>}
      </nav>
      <QuemEntrou />
    </header>
  )
}
