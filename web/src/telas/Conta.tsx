import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, Navigate, useLocation } from 'react-router'

import { criarConta, entrar, ErroApi } from '../api'
import { useConta, type IdaAoLogin } from '../conta'
import { useTitulo } from '../formato'
import { Lambe } from '../lambe'
import { Campo } from '../pecas'

const SENHA_MINIMO = 12
const SENHA_MAXIMO_BYTES = 72

const MOTIVOS = {
  comprar: 'Entre para reservar. Os lugares escolhidos continuam marcados, mas só são seus depois de confirmar.',
  venceu: 'Seu acesso venceu. Entre de novo para continuar de onde parou.',
}

interface GuicheProps {
  titulo: string
  botao: string
  enviar: (campos: { nome: string; email: string; senha: string }) => Promise<void>
  /** Devolve o motivo se a bilheteria nem precisa ser consultada. */
  conferir: (campos: { nome: string; email: string; senha: string }) => string | undefined
  explicar: (erro: ErroApi) => string
  children: ReactNode
  canhoto: (ida: IdaAoLogin | null) => ReactNode
}

/** O formulário das duas telas, em forma de ingresso. Depois de entrar, volta para onde a pessoa estava. */
function Guiche({ titulo, botao, enviar, conferir, explicar, children, canhoto }: GuicheProps) {
  const { conta, conferirConta } = useConta()
  const ida: IdaAoLogin | null = useLocation().state
  const [mensagem, setMensagem] = useState('')
  const [enviando, setEnviando] = useState(false)

  if (conta) return <Navigate to={ida?.volta ?? '/'} replace />

  async function aoEnviar(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (enviando) return
    const dados = new FormData(e.currentTarget)
    const campo = (nome: string) => String(dados.get(nome) ?? '')
    const campos = { nome: campo('nome').trim(), email: campo('email').trim(), senha: campo('senha') }
    const problema = conferir(campos)
    setMensagem(problema ?? '')
    if (problema) return
    setEnviando(true)
    try {
      await enviar(campos)
      await entrar(campos.email, campos.senha)
      if (!(await conferirConta())) setMensagem('Você entrou, mas esta página não conseguiu se atualizar. Recarregue para continuar.')
    } catch (erro) {
      setMensagem(explicar(erro as ErroApi))
    }
    setEnviando(false)
  }

  return (
    <div className="balcao">
      <div className="guiche">
        <h1 className="guiche-letreiro"><Lambe texto={titulo} cores={['var(--papel)', 'var(--vermelho)']} /></h1>
        <form className="guiche-corpo" onSubmit={aoEnviar} noValidate>
          {ida?.motivo && <p className="guiche-motivo">{MOTIVOS[ida.motivo]}</p>}
          {children}
          <p className="mensagem" role="alert">{mensagem}</p>
          <button className="botao" type="submit" disabled={enviando}>{enviando ? 'Conferindo' : botao}</button>
        </form>
        <aside className="guiche-canhoto">{canhoto(ida)}</aside>
      </div>
    </div>
  )
}

/** Campo de senha que a pessoa pode conferir antes de enviar. */
function CampoSenha({ nova }: { nova?: boolean }) {
  const [visivel, setVisivel] = useState(false)
  return (
    <>
      <Campo
        id="senha" name="senha" rotulo="Senha" type={visivel ? 'text' : 'password'}
        autoComplete={nova ? 'new-password' : 'current-password'} required
        ajuda={nova ? `Pelo menos ${SENHA_MINIMO} caracteres. Pode ser uma frase, mas não a senha de outro site.` : undefined}
      />
      <label className="guiche-mostrar">
        <input type="checkbox" checked={visivel} onChange={(e) => setVisivel(e.target.checked)} /> Mostrar a senha
      </label>
    </>
  )
}

export function TelaEntrar() {
  useTitulo('Entrar')
  return (
    <Guiche
      titulo="Pode entrar"
      botao="Entrar"
      conferir={({ email, senha }) => (email && senha ? undefined : 'Escreva o e-mail e a senha.')}
      enviar={async () => {}}
      explicar={(erro) => (erro.status === 401 ? 'E-mail ou senha não conferem.' : `${erro.message}.`)}
      canhoto={(ida) => (
        <>
          <h2>Primeira vez?</h2>
          <p>Para reservar é preciso ter uma conta. Para olhar a programação, não.</p>
          <Link to="/criar-conta" state={ida} replace>Criar conta</Link>
        </>
      )}
    >
      <Campo id="email" name="email" rotulo="E-mail" type="email" autoComplete="username" maxLength={100} required />
      <CampoSenha />
    </Guiche>
  )
}

export function TelaCriarConta() {
  useTitulo('Criar conta')
  return (
    <Guiche
      titulo="Seu nome na porta"
      botao="Criar conta"
      conferir={({ nome, email, senha }) => {
        if (!/\p{L}/u.test(nome)) return 'Escreva o seu nome, com pelo menos uma letra.'
        if (!/^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+$/.test(email)) return 'Confira o e-mail: ele precisa ter uma arroba e só letras sem acento, números, ponto, hífen, + ou _.'
        if (senha.length < SENHA_MINIMO) return `A senha precisa ter pelo menos ${SENHA_MINIMO} caracteres.`
        if (new TextEncoder().encode(senha).length > SENHA_MAXIMO_BYTES) return 'A senha ficou comprida demais. Use até 72 letras sem acento.'
      }}
      enviar={({ nome, email, senha }) => criarConta(email, nome, senha)}
      explicar={(erro) => {
        if (erro.status === 409) return 'Já existe uma conta com este e-mail. Se ela é sua, use a opção de entrar.'
        if (erro.status === 400) return 'A bilheteria não aceitou o cadastro. Confira se o nome e o e-mail não têm símbolos estranhos.'
        return `${erro.message}.`
      }}
      canhoto={(ida) => (
        <>
          <h2>Já tem conta?</h2>
          <Link to="/entrar" state={ida} replace>Entrar</Link>
          <p>
            Isto é uma demonstração. O e-mail só serve para entrar: nenhuma mensagem é enviada,
            e por isso também não há como recuperar a senha.
          </p>
        </>
      )}
    >
      <Campo id="nome" name="nome" rotulo="Nome" autoComplete="name" maxLength={80} required />
      <Campo id="email" name="email" rotulo="E-mail" type="email" autoComplete="username" maxLength={100} required />
      <CampoSenha nova />
    </Guiche>
  )
}
