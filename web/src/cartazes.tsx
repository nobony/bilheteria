import type { ReactElement } from 'react'

import type { EstiloDoCartaz } from './api'
import { encaixar, Linha } from './lambe'

/*
 * Cartazes desenhados em SVG, todos com 600 x 800 (proporção 3:4).
 * As tintas são poucas, como numa impressão barata; o amarelo só aparece onde há luz ou flor.
 */
const PAPEL = '#ffffff'
const VERMELHO = '#d5151b'
const VINHO = '#7a0a12'
const TINTA = '#161213'
const LAMPADA = '#ffc52e'

function Onibus() {
  return (
    <>
      <path fill={TINTA} d="M0 0h600v800H0z" />
      <circle cx="300" cy="306" r="282" fill={PAPEL} />
      <Linha x={146} y={176} largura={308} altura={76} cor={TINTA}>ÚLTIMO</Linha>
      <Linha x={62} y={312} largura={476} altura={116} cor={VERMELHO}>ÔNIBUS</Linha>
      <Linha x={214} y={370} largura={172} altura={36} cor={TINTA}>PARA</Linha>
      <path fill={TINTA} d="M62 346h132v12H62zM406 346h132v12H406z" />
      <Linha x={62} y={462} largura={476} altura={72} cor={TINTA}>SOBRADINHO</Linha>
      {/* O Congresso, pequeno, na linha do horizonte */}
      <path fill={TINTA} d="M0 548h600v252H0z" />
      <path fill={TINTA} d="M286 486h12v64h-12zM304 486h12v64h-12zM298 512h6v8h-6zM200 550a36 30 0 0 1 72 0zM328 520h76q-6 22-26 30h-24q-20-8-26-30z" />
      {/* Ônibus */}
      <path fill={VERMELHO} d="M52 596q0-14 14-14h448q22 0 27 20l13 58v56H52z" />
      <path fill={PAPEL} d="M52 672h502v10H52z" />
      <path fill={LAMPADA} d="M74 602h58v46H74zM142 602h58v46h-58zM210 602h58v46h-58zM278 602h58v46h-58zM346 602h58v46h-58zM490 602h30l11 46h-41z" />
      <path fill={TINTA} d="M418 600h56v116h-56z" />
      <path fill={LAMPADA} d="M424 606h20v104h-20zM449 606h20v104h-20z" />
      {/* O único passageiro */}
      <path fill={TINTA} d="M154 648q0-16 12-18a10 10 0 1 1 10 0q12 2 12 18z" />
      <path fill={LAMPADA} d="M544 688h10v14h-10z" />
      <g fill={TINTA} stroke={PAPEL} strokeWidth="8">
        <circle cx="138" cy="716" r="27" />
        <circle cx="386" cy="716" r="27" />
      </g>
      <path fill={PAPEL} d="M0 752h90v6H0zM150 752h130v6H150zM340 752h130v6H340zM530 752h70v6h-70z" />
    </>
  )
}

function Seca() {
  return (
    <>
      <path fill={PAPEL} d="M0 0h600v800H0z" />
      <circle cx="372" cy="262" r="322" fill={VERMELHO} />
      {/* Ipê */}
      <path
        fill="none" stroke={TINTA} strokeLinecap="round" strokeWidth="13"
        d="M186 334L112 250M190 380L254 270M194 330L176 200M236 302L320 262M136 278L72 276M250 276L262 196"
      />
      <circle cx="193" cy="326" r="11" fill={TINTA} />
      <path fill={TINTA} d="M168 560q14-70 8-140-2-60 10-96l18 2q-6 50 2 104 6 70 26 130z" />
      <g fill={LAMPADA}>
        <circle cx="70" cy="272" r="40" /><circle cx="108" cy="222" r="46" /><circle cx="176" cy="172" r="54" />
        <circle cx="258" cy="180" r="50" /><circle cx="322" cy="250" r="44" /><circle cx="246" cy="248" r="34" />
        <circle cx="150" cy="246" r="30" />
        <circle cx="216" cy="136" r="42" /><circle cx="300" cy="206" r="34" /><circle cx="206" cy="226" r="26" />
        <circle cx="286" cy="430" r="9" /><circle cx="92" cy="456" r="8" /><circle cx="252" cy="506" r="8" />
        <circle cx="126" cy="520" r="10" /><circle cx="336" cy="516" r="9" />
      </g>
      {/* Chão rachado: as fendas separam as linhas e partem as letras */}
      <path fill={TINTA} d="M0 540h600v260H0z" />
      <Linha x={24} y={606} largura={552} altura={46} cor={PAPEL}>CENTO E VINTE</Linha>
      <Linha x={24} y={692} largura={552} altura={56} cor={PAPEL}>DIAS SEM</Linha>
      <Linha x={24} y={784} largura={552} altura={64} cor={PAPEL}>CHUVA</Linha>
      <path
        fill="none" stroke={PAPEL} strokeWidth="4" strokeLinejoin="bevel"
        d="M0 622l74 5 62-8 88 7 70-6 96 8 84-8 62 6 64-5M0 706l58-5 92 7 74-7 104 8 78-7 90 6 104-6"
      />
      <path
        fill="none" stroke={TINTA} strokeWidth="5" strokeLinejoin="bevel"
        d="M88 708l14 26-9 20 13 32M300 624l-13 22 9 18-12 42M470 706l-15 28 11 18-12 34M508 622l10 24-8 18 12 40"
      />
    </>
  )
}

function Mergulho() {
  return (
    <>
      <path fill={VERMELHO} d="M0 0h600v800H0z" />
      {/* A água vista de cima, embora o salto seja visto de lado */}
      <circle cx="404" cy="800" r="240" fill={PAPEL} />
      <circle cx="404" cy="800" r="192" fill={VERMELHO} />
      <circle cx="404" cy="800" r="144" fill={PAPEL} />
      <circle cx="404" cy="800" r="96" fill={VERMELHO} />
      <circle cx="404" cy="800" r="50" fill={PAPEL} />
      {/* Trampolim */}
      <path fill={TINTA} d="M420 92h180v20H420zM540 112h22v330h-22z" />
      {/* Mergulhadora de braços abertos, de cabeça para baixo */}
      <g transform="translate(330 330) rotate(20) scale(1.1)">
        <path fill={PAPEL} d="M-25-34L-13-168-9-204Q-3-212-1-202L0-60 1-202Q3-212 9-204L13-168 25-34z" />
        <path fill="none" stroke={PAPEL} strokeWidth="16" strokeLinecap="round" d="M-20 52Q-70 66-124 28M20 52Q70 66 124 28" />
        <path fill={PAPEL} d="M-9 50h18v32H-9z" />
        <circle cx="0" cy="94" r="22" fill={PAPEL} />
        <path fill={TINTA} d="M-23 92h46a23 25 0 0 1-46 0z" />
        <path fill={TINTA} d="M-26-44Q0-24 26-44 28-20 19 4 17 26 25 58L12 60Q0 36-12 60L-25 58Q-17 26-19 4-28-20-26-44z" />
      </g>
      {/* O título cai junto com ela */}
      <g transform="translate(34 22) rotate(90)">
        <Linha x={0} y={0} largura={756} altura={90} cor={PAPEL}>A MERGULHADORA</Linha>
      </g>
    </>
  )
}

function Inacia() {
  const dobras = [0, 1, 2, 3, 4, 5]
  return (
    <>
      <path fill={PAPEL} d="M0 0h600v800H0z" />
      <path fill={TINTA} d="M0 744h600v56H0z" />
      {/* Pernas e sapatos: um pé no chão, o outro já levantando a ponta */}
      <g transform="translate(196 744)">
        <path fill={PAPEL} stroke={TINTA} strokeWidth="6" d="M2-140h34v84H2z" />
        <path fill={TINTA} d="M-8-74Q14-52 40-70 56-34 104-26q20 4 20 26H44Q24-4 14-28L6 0H-8q2-34-4-50-2-14 4-24z" />
        <path fill={VERMELHO} d="M40-50l22-14 2 14 18-2-14 22-14-8-8 6z" />
      </g>
      <g transform="translate(336 744) rotate(-24)">
        <path fill={PAPEL} stroke={TINTA} strokeWidth="6" d="M2-160h34v104H2z" />
        <path fill={TINTA} d="M-8-74Q14-52 40-70 56-34 104-26q20 4 20 26H44Q24-4 14-28L6 0H-8q2-34-4-50-2-14 4-24z" />
        <path fill={VERMELHO} d="M40-50l22-14 2 14 18-2-14 22-14-8-8 6z" />
      </g>
      {/* Cortina fechada */}
      {dobras.map((i) => (
        <g key={i} transform={`translate(${i * 100} 0)`}>
          <path fill={VERMELHO} d="M0 0h100v640q-50 34-100 0z" />
          <path fill={VINHO} d="M72 0h28v640q-14 10-28 13zM22 520q12 60 4 131l-12-4q10-60 8-127z" />
        </g>
      ))}
      <Linha x={30} y={142} largura={540} altura={104} cor={PAPEL}>DONA</Linha>
      <Linha x={30} y={310} largura={540} altura={128} cor={PAPEL}>INÁCIA</Linha>
      <Linha x={192} y={410} largura={216} altura={54} cor={PAPEL}>NÃO</Linha>
      <path fill={PAPEL} d="M30 376h138v14H30zM432 376h138v14H432z" />
      <Linha x={30} y={540} largura={540} altura={104} cor={PAPEL}>MORREU</Linha>
    </>
  )
}

function Cadeira() {
  return (
    <>
      <path fill={VINHO} d="M0 0h600v800H0z" />
      {/* Refletor, cone de luz e chão formam uma silhueta só */}
      <path fill={PAPEL} d="M262 74h76l150 460h112v266H0V534h112z" />
      <path fill={TINTA} d="M292 0h16v22h-16zM256 22h88l10 54H246z" />
      <path fill={LAMPADA} d="M246 76h108v10H246z" />
      {/* Sombra e cadeira */}
      <path fill={TINTA} d="M196 560h214l80 26H250z" />
      <path fill={VERMELHO} d="M212 236h22v324h-22zM364 236h22v190h-22zM212 236h174v34H212zM234 290h130v20H234zM234 330h130v20H234z" />
      <path fill={VERMELHO} d="M212 398h174l44 44H256z" />
      <path fill={VERMELHO} d="M256 442h174v18H256zM256 460h20v126h-20zM408 460h22v126h-22zM364 460h16v84h-16zM276 512h132v12H276z" />
      <Linha x={28} y={666} largura={544} altura={56} cor={TINTA}>A CADEIRA</Linha>
      <Linha x={28} y={776} largura={544} altura={92} cor={TINTA}>DO MEIO</Linha>
    </>
  )
}

function Equilibrista() {
  return (
    <>
      <path fill={PAPEL} d="M0 0h600v800H0z" />
      <path fill={VERMELHO} d="M0 0h600L300 250z" />
      {/* Figura */}
      <g transform="translate(300 0)">
        <path fill="none" stroke={TINTA} strokeWidth="9" strokeLinecap="round" d="M-250 166Q0 118 250 214" />
        <path fill={TINTA} d="M-22 128h44l6 78h-56z" />
        <path fill={PAPEL} d="M-7 128H7L0 150z" />
        <path fill="none" stroke={TINTA} strokeWidth="17" strokeLinecap="round" strokeLinejoin="round" d="M-18 138L-62 118-82 148M18 138L62 134 78 166" />
        <path fill="none" stroke={TINTA} strokeWidth="21" strokeLinecap="round" strokeLinejoin="round" d="M-14 206L-34 256-24 318M14 206L34 254 24 318" />
        <path fill={TINTA} d="M-42 314h30v14h-40zM12 314h30l8 14H12z" />
        <circle cx="0" cy="98" r="26" fill={PAPEL} stroke={TINTA} strokeWidth="7" />
        <path fill={TINTA} d="M-38 76h76v9h-76zM-23 34h46v44h-46z" />
      </g>
      <path fill="none" stroke={TINTA} strokeWidth="7" d="M0 312Q300 350 600 312" />
      <Linha x={28} y={432} largura={544} altura={64} cor={TINTA}>O EQUILIBRISTA</Linha>
      {/* Os óculos */}
      <g transform="translate(300 538) rotate(-16) scale(0.92)" fill="none" stroke={TINTA} strokeWidth="16">
        <path strokeLinecap="round" d="M-24-6q24-20 48 0M-154-14l-34-22M154-14l26-26" />
        <circle cx="-88" cy="0" r="62" fill={VERMELHO} />
        <circle cx="88" cy="0" r="62" fill={VERMELHO} />
        <path stroke={PAPEL} strokeWidth="9" strokeLinecap="round" d="M-122-8q6-24 28-30M54-8q6-24 28-30" />
      </g>
      {/* Visão dobrada */}
      <Linha x={36} y={764} largura={536} altura={104} cor={VERMELHO}>MÍOPE</Linha>
      <Linha x={22} y={776} largura={536} altura={104} cor={TINTA}>MÍOPE</Linha>
    </>
  )
}

/** Tintas de cada cor de papel: fundo, forma, letras sobre o fundo e letras sobre o disco. */
const TINTAS = {
  branco: { fundo: PAPEL, forma: VERMELHO, letras: [TINTA, VERMELHO], noDisco: [PAPEL, TINTA] },
  vermelho: { fundo: VERMELHO, forma: PAPEL, letras: [PAPEL, TINTA], noDisco: [VERMELHO, TINTA] },
  preto: { fundo: TINTA, forma: VERMELHO, letras: [PAPEL, VERMELHO], noDisco: [PAPEL, TINTA] },
}

interface TipograficoProps {
  nome: string
  tintas: (typeof TINTAS)[keyof typeof TINTAS]
}

/** Pilha: o título enche o papel de ponta a ponta, entre duas tarjas. */
function Pilha({ nome, tintas }: TipograficoProps) {
  return (
    <>
      <path fill={tintas.forma} d="M0 0h600v34H0zM0 766h600v34H0z" />
      {encaixar(nome, 536, 676).map((l, i) => (
        <Linha key={i} x={32} y={l.y + 54} largura={536} altura={l.altura} cor={tintas.letras[i % 2]}>{l.linha}</Linha>
      ))}
    </>
  )
}

/** Disco: o título dentro de um sol que se põe. Cada linha tem a largura do disco naquela altura. */
function Disco({ nome, tintas }: TipograficoProps) {
  const raio = 278
  return (
    <>
      <circle cx="300" cy="318" r={raio} fill={tintas.forma} />
      {/* O reflexo na água */}
      <path fill={tintas.forma} d="M22 628h556v52H22zM86 700h428v32H86zM168 752h264v14H168z" />
      {encaixar(nome, 430, 400).map((l, i) => {
        const base = 122 + l.y
        const maisLonge = Math.max(Math.abs(base - 318), Math.abs(base - l.altura - 318))
        const largura = 2 * Math.sqrt(raio ** 2 - maisLonge ** 2) - 44
        return (
          <Linha key={i} x={300 - largura / 2} y={base} largura={largura} altura={l.altura} cor={tintas.noDisco[i % 2]}>
            {l.linha}
          </Linha>
        )
      })}
    </>
  )
}

/** Queda: o título desce em faixas, e cada faixa começa mais embaixo que a anterior. */
function Queda({ nome, tintas }: TipograficoProps) {
  const comprimento = 600
  const linhas = encaixar(nome, comprimento, 560)
  const degrau = linhas.length > 1 ? (740 - comprimento) / (linhas.length - 1) : 76
  return (
    <>
      {linhas.map((l, i) => {
        const inicio = linhas.length > 1 ? 40 + degrau * i : 100
        // A primeira linha fica à direita: quem lê com a cabeça inclinada lê na ordem certa.
        const esquerda = 580 - l.y
        const cor = tintas.letras[i % 2]
        return (
          <g key={i}>
            <path fill={cor} d={`M${esquerda} 0h${l.altura}v${inicio - 30}H${esquerda}z`} />
            <g transform={`translate(${esquerda} ${inicio}) rotate(90)`}>
              <Linha x={0} y={0} largura={comprimento} altura={l.altura} cor={cor}>{l.linha}</Linha>
            </g>
          </g>
        )
      })}
    </>
  )
}

const composicoes = { pilha: Pilha, disco: Disco, queda: Queda }

// O título faz parte de cada desenho. Se o evento mudar de nome, o desenho deixa de servir.
const desenhos: Record<string, { titulo: string; Desenho: () => ReactElement }> = {
  onibus: { titulo: 'Último Ônibus para Sobradinho', Desenho: Onibus },
  seca: { titulo: 'Cento e Vinte Dias sem Chuva', Desenho: Seca },
  mergulho: { titulo: 'A Mergulhadora', Desenho: Mergulho },
  inacia: { titulo: 'Dona Inácia Não Morreu', Desenho: Inacia },
  cadeira: { titulo: 'A Cadeira do Meio', Desenho: Cadeira },
  equilibrista: { titulo: 'O Equilibrista Míope', Desenho: Equilibrista },
}

export const temDesenho = (chave: string | null, nome: string) => !!chave && desenhos[chave]?.titulo === nome

export function Cartaz({ estilo, nome }: { estilo: EstiloDoCartaz; nome: string }) {
  const tintas = TINTAS[estilo.cartazCor]
  const Composicao = composicoes[estilo.cartazComposicao]
  const Desenho = temDesenho(estilo.cartaz, nome) ? desenhos[estilo.cartaz!].Desenho : undefined
  return (
    <svg className="cartaz" viewBox="0 0 600 800" role="img" aria-label={`Cartaz de ${nome}`}>
      {Desenho ? <Desenho /> : (
        <>
          <path fill={tintas.fundo} d="M0 0h600v800H0z" />
          <Composicao nome={nome} tintas={tintas} />
        </>
      )}
    </svg>
  )
}
