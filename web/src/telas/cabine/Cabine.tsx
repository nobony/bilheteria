import { useState, type ReactNode } from 'react'
import { Link, NavLink } from 'react-router'

import { explicar, useCadastro } from '../../administracao'
import type { ErroApi } from '../../api'
import { useConta } from '../../conta'
import { Aviso, AvisoDeFalha, Carregando } from '../../pecas'

type Cadastro = ReturnType<typeof useCadastro>
export type Pronto = NonNullable<Cadastro['cadastro']> & { carregar: Cadastro['carregar'] }

/** A moldura das telas da cabine: carrega o cadastro e diz o que fazer quando ele não vem. */
export function Cabine({ children }: { children: (cadastro: Pronto) => ReactNode }) {
  const { cadastro, erro, carregar } = useCadastro()

  if (erro === 403) {
    return (
      <Aviso titulo="Só quem trabalha aqui">
        <p>A cabine é dos administradores, e esta conta é de cliente.</p>
        <Link className="botao" to="/">Ver o que está em cartaz</Link>
      </Aviso>
    )
  }
  // Com o cadastro já na tela, uma falha ao atualizar não apaga o que a pessoa está escrevendo.
  if (erro !== undefined && !cadastro) return <AvisoDeFalha tentarDeNovo={carregar} />
  if (!cadastro) return <Carregando texto="Abrindo a cabine" />

  return (
    <div className="cabine">
      <nav className="cabine-abas" aria-label="Cabine">
        <NavLink to="/cabine" end>Programação</NavLink>
        <NavLink to="/cabine/salas">Salas</NavLink>
        <NavLink to="/cabine/evento/novo">Novo evento</NavLink>
      </nav>
      {erro !== undefined && (
        <p className="mensagem cabine-aviso" role="alert">
          Esta página pode estar desatualizada: a bilheteria não respondeu.{' '}
          <button className="botao-texto" onClick={carregar}>Atualizar</button>
        </p>
      )}
      {children({ ...cadastro, carregar })}
    </div>
  )
}

/**
 * Para um botão que manda uma mudança: impede o segundo clique, conta o que deu errado e, no fim, atualiza a tela.
 * `mandar` devolve true se a mudança foi feita.
 */
export function useEnvio(carregar: () => Promise<void>) {
  const { acessoVenceu } = useConta()
  const [enviando, setEnviando] = useState(false)
  const [falha, setFalha] = useState('')

  async function mandar(mudanca: () => Promise<unknown>, aoFalhar?: (erro: ErroApi) => string | undefined) {
    if (enviando) return false
    setEnviando(true)
    setFalha('')
    try {
      await mudanca()
      await carregar()
      return true
    } catch (e) {
      const erro = e as ErroApi
      if (erro.status === 401) acessoVenceu()
      // Uma função que já mostrou o erro junto do campo devolve um texto vazio.
      setFalha(aoFalhar?.(erro) ?? explicar(erro))
      return false
    } finally {
      setEnviando(false)
    }
  }

  return { enviando, falha, setFalha, mandar }
}

interface OpcoesProps<T extends string> {
  nome: string
  legenda: string
  opcoes: [T, ReactNode][]
  valor: T
  mudar: (valor: T) => void
}

/** Escolha entre poucas opções, todas à vista. São botões de rádio: as setas do teclado andam entre eles. */
export function Opcoes<T extends string>({ nome, legenda, opcoes, valor, mudar }: OpcoesProps<T>) {
  return (
    <fieldset className="opcoes">
      <legend>{legenda}</legend>
      {opcoes.map(([opcao, rotulo]) => (
        <label key={opcao}>
          <input type="radio" name={nome} checked={valor === opcao} onChange={() => mudar(opcao)} />
          <span>{rotulo}</span>
        </label>
      ))}
    </fieldset>
  )
}

export const TIPOS: ['cinema' | 'teatro', string][] = [['cinema', 'Cinema'], ['teatro', 'Teatro']]
