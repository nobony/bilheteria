import { Component, type ComponentProps, type ReactNode } from 'react'

import { Lambe } from './lambe'

export function Rodape() {
  return (
    <footer className="rodape">
      <p>
        A Bilheteria é um projeto de portfólio. Os filmes, as peças e as salas são inventados, e nada é cobrado.
      </p>
    </footer>
  )
}

interface Anotacoes {
  id: string
  ajuda?: string
  /** O que está errado neste campo. */
  erro?: string
}

/** Liga o campo à ajuda e ao erro, para o leitor de tela ler os dois junto com ele. */
export const ligar = ({ id, ajuda, erro }: Anotacoes) => ({
  id,
  'aria-invalid': !!erro,
  'aria-describedby': [ajuda && `${id}-ajuda`, erro && `${id}-erro`].filter(Boolean).join(' ') || undefined,
})

/** Rótulo em cima, campo no meio, erro e ajuda embaixo. */
export function Rotulado({ id, rotulo, ajuda, erro, children }: Anotacoes & { rotulo: string; children: ReactNode }) {
  return (
    <div className="campo">
      <label htmlFor={id}>{rotulo}</label>
      {children}
      {erro && <p className="campo-erro" id={`${id}-erro`}>{erro}</p>}
      {ajuda && <p id={`${id}-ajuda`}>{ajuda}</p>}
    </div>
  )
}

/** Uma linha de preencher, como em um formulário de papel. */
export function Campo({ id, rotulo, ajuda, erro, ...resto }: Anotacoes & { rotulo: string } & ComponentProps<'input'>) {
  return (
    <Rotulado {...{ id, rotulo, ajuda, erro }}>
      <input {...ligar({ id, ajuda, erro })} {...resto} />
    </Rotulado>
  )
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

/** Quadradinho da classificação indicativa, com as cores usadas no Brasil. */
export function Classificacao({ valor }: { valor: string }) {
  const texto = valor === 'L' ? 'Livre para todos os públicos' : `Não recomendado para menores de ${valor} anos`
  return (
    <span className={`classificacao classificacao-${valor}`} role="img" aria-label={texto} title={texto}>
      {valor}
    </span>
  )
}

/** Sanefa: a faixa de tecido em gomos no alto do palco. */
export function Sanefa() {
  return (
    <svg className="sanefa" aria-hidden="true">
      <defs>
        <pattern id="gomo" width="150" height="110" patternUnits="userSpaceOnUse">
          <path fill="var(--vermelho)" d="M0 0h150v50Q75 140 0 50z" />
          <path fill="var(--vinho)" d="M0 0h20q4 34-8 63L0 50zM150 0h-20q-4 34 8 63l12-13zM52 0h10q4 50-6 90l-12-5q10-40 8-85zM98 0H88q-4 50 6 90l12-5q-10-40-8-85z" />
          <path fill="none" stroke="var(--papel)" strokeWidth="5" d="M0 48Q75 138 150 48" />
        </pattern>
      </defs>
      <rect width="100%" height="110" fill="url(#gomo)" />
    </svg>
  )
}

/** Um lado da cortina, preso por uma faixa. O outro lado é o mesmo desenho espelhado. */
export function Pano({ lado }: { lado: 'esquerdo' | 'direito' }) {
  return (
    <svg className={`pano pano-${lado}`} viewBox="0 0 200 800" preserveAspectRatio="none" aria-hidden="true">
      <path fill="var(--vermelho)" d="M0 0h200Q196 330 62 520q40 130 58 280H0z" />
      <path
        fill="var(--vinho)"
        d="M36 0h22Q60 340 22 520h-8Q40 330 36 0zM92 0h24Q112 330 38 520h-8Q92 330 92 0zM150 0h22Q164 330 54 520h-8Q146 330 150 0zM10 532h10q6 130 4 268H4q8-140 6-268zM32 532h10q26 130 34 268H52Q46 660 32 532z"
      />
      <path fill="var(--papel)" d="M0 512h66v18H0z" />
    </svg>
  )
}

interface AvisoProps {
  titulo: string
  children: ReactNode
}

/** Tela inteira de aviso: vazio, erro e página não encontrada. */
export function Aviso({ titulo, children }: AvisoProps) {
  return (
    <section className="aviso">
      <h1><Lambe texto={titulo} cores={['var(--tinta)', 'var(--vermelho)']} /></h1>
      <div className="aviso-texto">{children}</div>
    </section>
  )
}

export function AvisoDeFalha({ tentarDeNovo, motivo }: { tentarDeNovo: () => void; motivo?: string }) {
  return (
    <Aviso titulo="O filme arrebentou">
      <p role="alert">{motivo || 'Não conseguimos falar com a bilheteria. Pode ser a sua conexão ou o nosso servidor.'}</p>
      <button className="botao" onClick={tentarDeNovo}>Tentar de novo</button>
    </Aviso>
  )
}

/** Se uma tela quebrar ao desenhar (dados fora do formato, por exemplo), mostra o aviso em vez de página em branco. */
export class LimiteDeErro extends Component<{ children: ReactNode }, { quebrou: boolean }> {
  state = { quebrou: false }

  static getDerivedStateFromError() {
    return { quebrou: true }
  }

  render() {
    if (this.state.quebrou) return <AvisoDeFalha tentarDeNovo={() => this.setState({ quebrou: false })} />
    return this.props.children
  }
}

/** Cortina fechada enquanto os dados chegam. */
export function Carregando({ texto }: { texto: string }) {
  return (
    <div className="carregando" role="status">
      <Sanefa />
      <p>{texto}</p>
    </div>
  )
}
