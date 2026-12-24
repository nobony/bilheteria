import { createContext, Fragment, useCallback, useContext, useEffect, useState, type ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'

import { buscarConta, type Conta } from './api'
import { AvisoDeFalha, Carregando } from './pecas'

interface ValorDaConta {
  /** null: ninguém conectado. undefined: ainda não sabemos. */
  conta: Conta | null | undefined
  falhou: boolean
  /** Pergunta à bilheteria quem está conectado. Devolve false se ela não respondeu. */
  conferirConta: () => Promise<boolean>
  /** Para quando a bilheteria responde 401: o acesso venceu. */
  acessoVenceu: () => void
}

const Contexto = createContext<ValorDaConta | null>(null)

export const useConta = () => useContext(Contexto)!

export function ProvedorDaConta({ children }: { children: ReactNode }) {
  const [conta, setConta] = useState<Conta | null>()
  const [falhou, setFalhou] = useState(false)

  const conferirConta = useCallback(async () => {
    try {
      setConta(await buscarConta())
      setFalhou(false)
      return true
    } catch {
      setFalhou(true)
      return false
    }
  }, [])
  const acessoVenceu = useCallback(() => setConta(null), [])

  // Confere de novo quando a pessoa volta a esta aba ou janela: ela pode ter saído ou trocado de conta em outra.
  useEffect(() => {
    conferirConta()
    const aoVoltar = () => {
      if (!document.hidden) conferirConta()
    }
    document.addEventListener('visibilitychange', aoVoltar)
    window.addEventListener('focus', aoVoltar)
    return () => {
      document.removeEventListener('visibilitychange', aoVoltar)
      window.removeEventListener('focus', aoVoltar)
    }
  }, [conferirConta])

  return <Contexto value={{ conta, falhou, conferirConta, acessoVenceu }}>{children}</Contexto>
}

/**
 * O que a tela de login precisa saber. Vai no estado da navegação, e não no endereço:
 * assim ninguém monta um link que, depois do login, leve a pessoa para outro site.
 */
export interface IdaAoLogin {
  volta: string
  motivo?: 'comprar' | 'venceu'
}

/** Mostra o conteúdo só para quem está conectado. Os outros vão entrar e voltam para o mesmo endereço. */
export function SoComConta({ children }: { children: ReactNode }) {
  const { pathname } = useLocation()
  const { conta, falhou, conferirConta } = useConta()

  // Quando a conta muda, a key muda junto e a tela é refeita: nada de quem estava antes continua nela.
  if (conta) return <Fragment key={conta.email}>{children}</Fragment>
  if (conta === null) return <Navigate to="/entrar" replace state={{ volta: pathname } satisfies IdaAoLogin} />
  if (falhou) return <AvisoDeFalha tentarDeNovo={conferirConta} />
  return <Carregando texto="Conferindo a sua entrada" />
}
