import { useEffect, useRef, useState, type KeyboardEvent } from 'react'

import type { Assento, Tipo } from './api'
import { Sanefa } from './pecas'

/** "C7" vira { fileira: "C", numero: 7 } */
function separar(nome: string) {
  const [, fileira, numero] = nome.match(/^(\D*)(\d*)$/) ?? ['', nome, '']
  return { fileira, numero: Number(numero) }
}

/**
 * No teatro, as pontas de cada fileira avançam na direção do palco e viram de frente para ele.
 * A ponta sobe no máximo 42px, qualquer que seja o tamanho da fileira, para não entrar no palco.
 */
function curva(coluna: number, total: number) {
  const ponta = (total - 1) / 2
  const abertura = Math.min(0.75, 42 / ponta ** 2)
  const doCentro = coluna - ponta
  return {
    transform: `translateY(${-abertura * doCentro ** 2}px) rotate(${(-1.6 / 0.75) * abertura * doCentro}deg)`,
  }
}

/** A letra da fileira acompanha a ponta: fica onde estaria o lugar seguinte, até 46px acima. */
const alturaDaLetra = (total: number) => ({ transform: `translateY(${-Math.min(46, 0.75 * ((total + 1) / 2) ** 2)}px)` })

/** O corredor corta a fileira ao meio. Com número ímpar, sobra um lugar a mais à direita. Sala estreita não tem. */
const inicioDoCorredor = (total: number) => (total < 6 ? undefined : Math.floor(total / 2))

interface MapaProps {
  assentos: Assento[]
  salaTipo: Tipo
  escolhidos: number[]
  alternar: (assento: Assento) => void
}

export function Mapa({ assentos, salaTipo, escolhidos, alternar }: MapaProps) {
  const fileiras = [...Map.groupBy(assentos, (a) => separar(a.nome).fileira)]
  const teatro = salaTipo === 'teatro'

  // Só um lugar recebe o Tab; dentro do mapa, quem anda são as setas.
  const [focado, setFocado] = useState<number>()
  const parada = focado ?? assentos.find((a) => !a.ocupado)?.id ?? assentos[0].id

  // Na tela pequena o mapa não cabe inteiro: começa mostrando o meio da sala.
  const caixa = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const el = caixa.current!
    el.scrollLeft = (el.scrollWidth - el.clientWidth) / 2
  }, [])

  function andar(evento: KeyboardEvent, linha: number, coluna: number) {
    const passos: Record<string, [number, number]> = {
      ArrowUp: [-1, 0],
      ArrowDown: [1, 0],
      ArrowLeft: [0, -1],
      ArrowRight: [0, 1],
    }
    const passo = passos[evento.key]
    if (!passo) return
    evento.preventDefault()
    const destino = fileiras[linha + passo[0]]?.[1][coluna + passo[1]]
    if (destino) document.getElementById(`lugar-${destino.id}`)?.focus()
  }

  return (
    <div className="mapa-rolagem" ref={caixa}>
      <div className={`mapa mapa-${salaTipo}`} role="group" aria-label="Mapa de lugares. Use as setas para andar e espaço para escolher.">
        {teatro ? (
          <div className="mapa-palco"><Sanefa /><p>Palco</p></div>
        ) : (
          <div className="mapa-tela"><p>Tela</p></div>
        )}
        {fileiras.map(([fileira, lugares], linha) => (
          <div className="fileira" key={fileira}>
            <span className="fileira-letra" style={teatro ? alturaDaLetra(lugares.length) : undefined} aria-hidden="true">{fileira}</span>
            {lugares.map((assento, coluna) => {
              const escolhido = escolhidos.includes(assento.id)
              const situacao = assento.ocupado ? 'ocupado' : escolhido ? 'escolhido' : 'livre'
              const { numero } = separar(assento.nome)
              return (
                <button
                  key={assento.id}
                  id={`lugar-${assento.id}`}
                  type="button"
                  className={`lugar lugar-${situacao} ${coluna === inicioDoCorredor(lugares.length) ? 'depois-do-corredor' : ''}`}
                  style={teatro ? curva(coluna, lugares.length) : undefined}
                  aria-label={`Fileira ${fileira}, lugar ${numero}, ${situacao}`}
                  aria-pressed={escolhido}
                  // aria-disabled em vez de disabled: o lugar ocupado ainda pode ser lido pelo teclado.
                  aria-disabled={assento.ocupado}
                  tabIndex={assento.id === parada ? 0 : -1}
                  onFocus={() => setFocado(assento.id)}
                  onKeyDown={(e) => andar(e, linha, coluna)}
                  onClick={() => !assento.ocupado && alternar(assento)}
                >
                  {numero}
                </button>
              )
            })}
            <span className="fileira-letra" style={teatro ? alturaDaLetra(lugares.length) : undefined} aria-hidden="true">{fileira}</span>
          </div>
        ))}
      </div>
    </div>
  )
}
