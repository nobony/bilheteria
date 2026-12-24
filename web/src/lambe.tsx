/*
 * Tipos de madeira. Nos cartazes lambe-lambe cada linha ocupa a largura inteira do papel:
 * o tipógrafo escolhe letras estreitas para as frases compridas e largas para as curtas.
 * Aqui quem faz isso é o eixo de largura (wdth) da fonte Archivo, de 62% a 125%.
 */

// Medidas da Archivo no peso 900, em relação ao corpo da letra (1em).
const ALTURA_MAIUSCULA = 0.686
const AVANCO_ESTREITO = 0.48 // largura média de uma maiúscula com wdth 62
const AVANCO_LARGO = 0.87 // a mesma média com wdth 125

interface LinhaProps {
  children: string
  x: number
  /** Linha de base, onde as letras se apoiam. */
  y: number
  largura: number
  altura: number
  cor: string
}

/** Uma linha de texto que ocupa exatamente `largura` por `altura`. */
export function Linha({ children, x, y, largura, altura, cor }: LinhaProps) {
  const corpo = altura / ALTURA_MAIUSCULA
  const avanco = largura / children.length / corpo
  const wdth = 62 + ((avanco - AVANCO_ESTREITO) / (AVANCO_LARGO - AVANCO_ESTREITO)) * 63
  return (
    <text
      x={x}
      y={y}
      fill={cor}
      fontSize={corpo}
      fontWeight={900}
      // textLength acerta a sobra de poucos pixels que o eixo da fonte não cobre.
      textLength={largura}
      lengthAdjust="spacingAndGlyphs"
      style={{ fontStretch: `${Math.min(125, Math.max(62, wdth))}%` }}
    >
      {children}
    </text>
  )
}

/** Junta palavras curtas ("o", "de", "para") à palavra seguinte. */
function quebrar(texto: string) {
  const linhas: string[] = []
  let curta = ''
  for (const palavra of texto.toUpperCase().split(/\s+/)) {
    if (palavra.length <= 3) {
      curta += palavra + ' '
    } else {
      linhas.push(curta + palavra)
      curta = ''
    }
  }
  if (curta) linhas.push(curta.trim())
  return linhas
}

const LARGURA = 600
const ENTRE_LINHAS = 14

/** Calcula altura e posição de cada linha, alternando letra larga (baixa) e estreita (alta). */
export function comporLinhas(texto: string) {
  const linhas = quebrar(texto).map((linha, i) => {
    const avanco = i % 2 === 0 ? 0.8 : 0.52
    return { linha, altura: Math.min(170, (LARGURA / linha.length / avanco) * ALTURA_MAIUSCULA) }
  })

  let y = 0
  const posicionadas = linhas.map(({ linha, altura }, i) => {
    const acento = i > 0 && /[À-Ý]/.test(linha) ? altura * 0.2 : 0
    y += (i > 0 ? ENTRE_LINHAS : 0) + acento + altura
    return { linha, altura, y }
  })
  return { linhas: posicionadas, total: y }
}

/** Título em tipos de madeira. O texto de verdade fica disponível para leitores de tela. */
export function Lambe({ texto, cores = ['currentColor'] }: { texto: string; cores?: string[] }) {
  const { linhas, total } = comporLinhas(texto)
  const folga = 32 // espaço para o acento da primeira linha
  return (
    <span className="lambe">
      <span className="so-leitor">{texto}</span>
      <svg viewBox={`0 ${-folga} ${LARGURA} ${total + folga + 2}`} aria-hidden="true">
        {linhas.map((l, i) => (
          <Linha key={i} x={0} y={l.y} largura={LARGURA} altura={l.altura} cor={cores[i % cores.length]}>
            {l.linha}
          </Linha>
        ))}
      </svg>
    </span>
  )
}
