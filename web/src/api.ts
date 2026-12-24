import { useCallback, useEffect, useState } from 'react'

export type Tipo = 'cinema' | 'teatro'

/** O que o cartaz precisa saber. "cartaz" é o nome de um desenho pronto; sem ele, vale o tipográfico. */
export interface EstiloDoCartaz {
  cartaz: string | null
  cartazCor: 'branco' | 'vermelho' | 'preto'
  cartazComposicao: 'pilha' | 'disco' | 'queda'
}

export interface Evento extends EstiloDoCartaz {
  id: number
  nome: string
  tipo: Tipo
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

export interface Ingresso extends EstiloDoCartaz {
  codigo: string
  nomeCliente: string
  evento: string
  tipo: Tipo
  classificacao: string
  sala: string
  horario: string
  totalCentavos: number
  assentos: string[]
  compradoEm: string
  /** Nulo em uma compra sem pagamento registrado. */
  pago: { valorCentavos: number; quando: string } | null
  canceladoEm: string | null
  estornadoEm: string | null
  sessaoCancelada: boolean
}

export interface Conta {
  email: string
  nome: string
  /** Só decide se o link da cabine aparece. Quem protege a administração é a API. */
  administrador: boolean
}

/** status 0 quer dizer que não chegou uma resposta que dê para ler: sem rede, demora demais ou conteúdo inválido. */
export class ErroApi extends Error {
  readonly status: number

  constructor(status: number, mensagem: string) {
    super(mensagem)
    this.status = status
  }
}

// Quase sempre maior que a espera da API com o banco parado (nas medições da etapa 2, até 18 s; com uma tabela
// travada, 24 s). Se a tela desistir antes, a compra fica em dúvida e é procurada pelo código.
const ESPERA_MS = 20_000

/** O código anti-CSRF. Só uma página deste site consegue ler o cookie e repetir o valor no cabeçalho. */
const codigoCsrf = () => document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1] ?? ''

/** Todo envio leva o código anti-CSRF. O login vai como formulário; o resto, como JSON. */
export const envio = (corpo: unknown, method: 'POST' | 'PUT' | 'DELETE' = 'POST'): RequestInit => ({
  method,
  headers: {
    'Content-Type': corpo instanceof URLSearchParams ? 'application/x-www-form-urlencoded' : 'application/json',
    'X-XSRF-TOKEN': codigoCsrf(),
  },
  body: corpo instanceof URLSearchParams ? corpo.toString() : JSON.stringify(corpo),
})

/** A recusa por excesso de pedidos já vem explicada. Para as outras falhas, a tela tem o próprio texto. */
export const motivoDoLimite = (erro: unknown) =>
  erro instanceof ErroApi && erro.status === 429 ? `${erro.message}.` : ''

export async function chamar<T>(url: string, opcoes?: RequestInit): Promise<T> {
  const semResposta = () => {
    throw new ErroApi(0, 'Não foi possível falar com a bilheteria')
  }
  const resposta = await fetch(url, { ...opcoes, signal: AbortSignal.timeout(ESPERA_MS) }).catch(semResposta)
  if (!resposta.ok) {
    // Os erros da API vêm em ProblemDetail, com a explicação no campo "detail".
    const problema = await resposta.json().catch(() => null)
    throw new ErroApi(resposta.status, problema?.detail ?? 'A bilheteria não conseguiu responder')
  }
  if (resposta.status === 204) return null as T
  return resposta.json().catch(semResposta)
}

/** Devolve null se ninguém está conectado. */
export const buscarConta = () => chamar<Conta | null>('/conta')

export const criarConta = (email: string, nome: string, senha: string) =>
  chamar<void>('/conta', envio({ email, nome, senha }))

export const entrar = (email: string, senha: string) =>
  chamar<void>('/conta/entrar', envio(new URLSearchParams({ email, senha })))

export const sair = () => chamar<void>('/conta/sair', envio({}))

export const buscarAssentos = (sessaoId: string) => chamar<Assento[]>(`/sessoes/${encodeURIComponent(sessaoId)}/assentos`)

export const buscarIngresso = (codigo: string) =>
  chamar<Ingresso>(`/reservas/${encodeURIComponent(codigo)}`)

/** Todos os ingressos da conta conectada. */
export const buscarIngressos = () => chamar<Ingresso[]>('/reservas')

/** Cancela a compra inteira. Repetir não faz nada de novo. */
export const cancelarCompra = (codigo: string) =>
  chamar<null>(`/reservas/${encodeURIComponent(codigo)}/cancelamento`, envio({}))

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

/** O pagamento é simulado: não há número de cartão, só a escolha do que vai acontecer. */
export type Cartao = 'aprova' | 'recusa'

/**
 * O código vem de quem compra: repetir o pedido com o mesmo código não compra de novo.
 * O preço é o que a pessoa viu: se ele mudou, a bilheteria recusa em vez de vender por outro valor.
 */
export async function reservar(
  codigo: string, sessaoId: number, assentoIds: number[], nomeCliente: string, precoCentavos: number,
  pagamento: Cartao,
) {
  const pedido = envio({ codigo, sessaoId, assentoIds, nomeCliente, precoCentavos, pagamento })
  const resposta = await chamar<{ codigo: string } | null>('/reservas', pedido)
  if (resposta?.codigo !== codigo) throw new ErroApi(0, 'A resposta não confirma a compra')
}

/** Os lugares guardados para quem está conectado. "segundos" é o que resta, contado pelo relógio da bilheteria. */
export interface ReservaTemporaria {
  sessaoId: number
  assentoIds: number[]
  segundos: number
}

/** Devolve null se não há nada guardado. */
export const buscarReservaTemporaria = () => chamar<ReservaTemporaria | null>('/reserva-temporaria')

/** Substitui o que a pessoa tinha guardado antes. */
export const guardarLugares = (sessaoId: number, assentoIds: number[]) =>
  chamar<ReservaTemporaria>('/reserva-temporaria', envio({ sessaoId, assentoIds }, 'PUT'))

export const soltarLugares = () => chamar<null>('/reserva-temporaria', envio({}, 'DELETE'))

/** Eventos e sessões à venda. Várias telas usam os dois juntos. */
export function useCatalogo() {
  const [catalogo, setCatalogo] = useState<{ eventos: Evento[]; sessoes: Sessao[] }>()
  const [falhou, setFalhou] = useState(false)
  const [motivo, setMotivo] = useState('')

  const carregar = useCallback(() => {
    setFalhou(false)
    setMotivo('')
    Promise.all([chamar<Evento[]>('/eventos'), chamar<Sessao[]>('/sessoes')])
      .then(([eventos, sessoes]) => setCatalogo({ eventos, sessoes }))
      .catch((erro) => {
        setFalhou(true)
        setMotivo(motivoDoLimite(erro))
      })
  }, [])

  useEffect(carregar, [carregar])

  return { catalogo, falhou, motivo, carregar }
}
