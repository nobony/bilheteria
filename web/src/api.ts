import { useCallback, useEffect, useState } from 'react'

export type Tipo = 'cinema' | 'teatro'

export interface Evento {
  id: number
  nome: string
  tipo: Tipo
  cartaz: string | null
  sinopse: string
  credito: string
  duracaoMin: number
  classificacao: string
}

export interface Sessao {
  id: number
  eventoId: number
  sala: string
  salaTipo: Tipo
  horario: string
  precoCentavos: number
  livres: number
}

export interface Assento {
  id: number
  nome: string
  ocupado: boolean
}

export interface Ingresso {
  codigo: string
  nomeCliente: string
  evento: string
  tipo: Tipo
  cartaz: string | null
  classificacao: string
  sala: string
  horario: string
  totalCentavos: number
  assentos: string[]
}

/** status 0 quer dizer que não chegou uma resposta que dê para ler: sem rede, demora demais ou conteúdo inválido. */
export class ErroApi extends Error {
  readonly status: number

  constructor(status: number, mensagem: string) {
    super(mensagem)
    this.status = status
  }
}

// Maior que a espera da API pelo banco (até 15 s), para receber a resposta dela em vez de desistir antes.
const ESPERA_MS = 20_000

async function chamar<T>(url: string, opcoes?: RequestInit): Promise<T> {
  const semResposta = () => {
    throw new ErroApi(0, 'Não foi possível falar com a bilheteria')
  }
  const resposta = await fetch(url, { ...opcoes, signal: AbortSignal.timeout(ESPERA_MS) }).catch(semResposta)
  if (!resposta.ok) {
    // Os erros da API vêm em ProblemDetail, com a explicação no campo "detail".
    const problema = await resposta.json().catch(() => null)
    throw new ErroApi(resposta.status, problema?.detail ?? 'A bilheteria não conseguiu responder')
  }
  return resposta.json().catch(semResposta)
}

export const buscarAssentos = (sessaoId: string) => chamar<Assento[]>(`/sessoes/${encodeURIComponent(sessaoId)}/assentos`)

export const buscarIngresso = (codigo: string) =>
  chamar<Ingresso>(`/reservas/${encodeURIComponent(codigo)}`)

/** Falha se a bilheteria não responder: sem resposta, não dá para dizer que a compra não existe. */
export const compraExiste = (codigo: string) =>
  buscarIngresso(codigo).then(
    () => true,
    (erro: ErroApi) => {
      if (erro.status === 404) return false
      throw erro
    },
  )

/** Sorteia um UUID. O crypto.randomUUID() faria o mesmo, mas só existe em https ou em localhost. */
export function novoCodigo() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 0x0f) | 0x40 // marca de UUID versão 4
  bytes[8] = (bytes[8] & 0x3f) | 0x80
  const hex = [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('')
  return hex.replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/, '$1-$2-$3-$4-$5')
}

/** O código vem de quem compra: repetir o pedido com o mesmo código não compra de novo. */
export async function reservar(codigo: string, sessaoId: number, assentoIds: number[], nomeCliente: string) {
  const resposta = await chamar<{ codigo: string } | null>('/reservas', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ codigo, sessaoId, assentoIds, nomeCliente }),
  })
  if (resposta?.codigo !== codigo) throw new ErroApi(0, 'A resposta não confirma a compra')
}

/** Eventos e sessões à venda. Várias telas usam os dois juntos. */
export function useCatalogo() {
  const [catalogo, setCatalogo] = useState<{ eventos: Evento[]; sessoes: Sessao[] }>()
  const [falhou, setFalhou] = useState(false)

  const carregar = useCallback(() => {
    setFalhou(false)
    Promise.all([chamar<Evento[]>('/eventos'), chamar<Sessao[]>('/sessoes')])
      .then(([eventos, sessoes]) => setCatalogo({ eventos, sessoes }))
      .catch(() => setFalhou(true))
  }, [])

  useEffect(carregar, [carregar])

  return { catalogo, falhou, carregar }
}
