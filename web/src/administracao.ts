import { useCallback, useEffect, useState } from 'react'

import { chamar, envio, ErroApi, motivoDoLimite, type Evento, type Tipo } from './api'
import { useConta } from './conta'

/** Um evento como a cabine o vê: mesmo fora de cartaz, e com a versão que protege a edição. */
export interface EventoDaCabine extends Evento {
  publicado: boolean
  versao: number
}

/** O que o formulário do evento preenche. */
export type DadosDoEvento = Omit<Evento, 'id' | 'cartaz'>

export interface Sala {
  id: number
  nome: string
  tipo: Tipo
  arquivada: boolean
  fileiras: number
  lugares: number
  /** Só as que ainda vão acontecer. */
  sessoes: number
}

export interface SessaoDaCabine {
  id: number
  eventoId: number
  evento: string
  salaId: number
  sala: string
  horario: string
  fim: string
  precoCentavos: number
  versao: number
  vendidos: number
  lugares: number
}

export const criarEvento = (dados: DadosDoEvento) => chamar<{ id: number }>('/admin/eventos', envio(dados))

/** "versao" é a que está na tela. Se outra pessoa mudou o evento depois, a resposta é 412 e nada é gravado. */
export const mudarEvento = (id: number, versao: number, dados: DadosDoEvento) =>
  chamar<void>(`/admin/eventos/${id}`, envio({ versao, dados }, 'PUT'))

export const publicar = (id: number, versao: number, publicado: boolean) =>
  chamar<void>(`/admin/eventos/${id}/publicado`, envio({ versao, publicado }, 'PUT'))

export const criarSala = (sala: { nome: string; tipo: Tipo; fileiras: number; lugaresPorFileira: number }) =>
  chamar<{ id: number }>('/admin/salas', envio(sala))

export const arquivarSala = (id: number, arquivada: boolean) =>
  chamar<void>(`/admin/salas/${id}/arquivada`, envio({ arquivada }, 'PUT'))

/** O horário vai como a pessoa digitou, em hora de Brasília. Quem converte é a API, e não o relógio deste computador. */
export const criarSessao = (sessao: { eventoId: number; salaId: number; horarioDeBrasilia: string; precoCentavos: number }) =>
  chamar<{ id: number }>('/admin/sessoes', envio(sessao))

export const mudarPreco = (id: number, versao: number, precoCentavos: number) =>
  chamar<void>(`/admin/sessoes/${id}/preco`, envio({ versao, precoCentavos }, 'PUT'))

/** Com "devolver", os ingressos vendidos são cancelados e estornados junto. */
export const cancelarSessao = (id: number, devolver: boolean) =>
  chamar<void>(`/admin/sessoes/${id}/cancelar?devolver=${devolver}`, envio({}))

/** O motivo de uma recusa, em uma frase para a tela. */
export function explicar({ status, message }: ErroApi) {
  if (status === 0 || status >= 500) {
    return 'A resposta não chegou, então não sabemos se foi gravado. Recarregue a página e confira antes de tentar de novo.'
  }
  if (status === 400) return 'A bilheteria não aceitou. Confira se não há símbolos estranhos.'
  return `${message}.`
}

interface Cadastro {
  eventos: EventoDaCabine[]
  salas: Sala[]
  sessoes: SessaoDaCabine[]
}

/** Tudo o que a cabine mostra. As telas chamam `carregar` de novo depois de cada mudança. */
export function useCadastro() {
  const { acessoVenceu } = useConta()
  const [cadastro, setCadastro] = useState<Cadastro>()
  const [erro, setErro] = useState<number>()
  const [motivo, setMotivo] = useState('')

  const carregar = useCallback(async () => {
    try {
      const [eventos, salas, sessoes] = await Promise.all([
        chamar<EventoDaCabine[]>('/admin/eventos'),
        chamar<Sala[]>('/admin/salas'),
        chamar<SessaoDaCabine[]>('/admin/sessoes'),
      ])
      setCadastro({ eventos, salas, sessoes })
      setErro(undefined)
      setMotivo('')
    } catch (falha) {
      const { status } = falha as ErroApi
      if (status === 401) acessoVenceu()
      setErro(status)
      setMotivo(motivoDoLimite(falha))
    }
  }, [acessoVenceu])

  useEffect(() => {
    carregar()
  }, [carregar])

  return { cadastro, erro, motivo, carregar }
}
