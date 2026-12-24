import type { Assento, Cartao } from './api'

// A compra em andamento fica guardada nesta aba, para não se perder quando a pessoa vai entrar na conta
// ou recarrega a página. Há um rascunho por sessão. O sessionStorage é apagado quando a aba fecha.
const chave = (sessaoId: string) => `bilheteria.compra.${sessaoId}`

export interface Rascunho {
  escolhidos: Assento[]
  /** O nome digitado para o ingresso. */
  nome?: string
  /** O código de um envio que ainda não teve resposta clara. */
  emDuvida?: string
  /** A opção de pagamento simulado escolhida. */
  cartao?: Cartao
  /** A conta de quem escreveu o nome e fez o envio. */
  email?: string
}

/** Se o rascunho é de outra conta, devolve só os lugares: o nome, o cartão e a compra não são de quem está aqui agora. */
export function lerRascunho(sessaoId: string, email?: string): Rascunho {
  try {
    const lido: Rascunho = JSON.parse(sessionStorage.getItem(chave(sessaoId))!)
    if (!Array.isArray(lido.escolhidos)) return { escolhidos: [] }
    const deOutraConta = email && lido.email && lido.email !== email
    return deOutraConta ? { escolhidos: lido.escolhidos } : lido
  } catch {
    // Nada guardado, ou guardado com defeito.
    return { escolhidos: [] }
  }
}

/** Troca só as partes informadas. */
export function guardarRascunho(sessaoId: string, partes: Partial<Rascunho>) {
  try {
    sessionStorage.setItem(chave(sessaoId), JSON.stringify({ ...lerRascunho(sessaoId), ...partes }))
  } catch {
    // Navegador sem armazenamento: só se perde a seleção ao sair da tela.
  }
}

export function apagarRascunho(sessaoId: string) {
  try {
    sessionStorage.removeItem(chave(sessaoId))
  } catch {
    // Se não deu para guardar, não há o que apagar.
  }
}

export function apagarTodosOsRascunhos() {
  try {
    sessionStorage.clear()
  } catch {
    // Idem.
  }
}
