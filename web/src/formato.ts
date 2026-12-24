import { useEffect } from 'react'

// O horário é sempre o de Brasília, mesmo que o computador esteja em outro fuso.
const timeZone = 'America/Sao_Paulo'

const formatoDia = new Intl.DateTimeFormat('en-CA', { timeZone, dateStyle: 'short' })
const formatoHora = new Intl.DateTimeFormat('pt-BR', { timeZone, hour: '2-digit', minute: '2-digit' })
const formatoSemana = new Intl.DateTimeFormat('pt-BR', { timeZone, weekday: 'long' })
const formatoData = new Intl.DateTimeFormat('pt-BR', { timeZone, day: '2-digit', month: '2-digit' })
const formatoPreco = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })

/** "2026-12-24": serve para comparar e agrupar por dia. */
export const chaveDoDia = (data: string | Date) => formatoDia.format(new Date(data))

/** "20h45" */
export const hora = (data: string) => formatoHora.format(new Date(data)).replace(':', 'h')

/** "24/12" */
export const data = (iso: string) => formatoData.format(new Date(iso))

/** "sexta", "sábado" */
export const semana = (iso: string) => formatoSemana.format(new Date(iso)).replace('-feira', '')

/** "hoje", "amanhã" ou o dia da semana */
export function dia(iso: string) {
  const agora = Date.now()
  if (chaveDoDia(iso) === chaveDoDia(new Date(agora))) return 'hoje'
  if (chaveDoDia(iso) === chaveDoDia(new Date(agora + 24 * 60 * 60 * 1000))) return 'amanhã'
  return semana(iso)
}

export const preco = (centavos: number) => formatoPreco.format(centavos / 100)

/** 2800 vira "28,00", para preencher um campo. */
export const reais = (centavos: number) =>
  `${Math.trunc(centavos / 100)},${String(centavos % 100).padStart(2, '0')}`

/** "1.234,5" vira 123450. Junta os algarismos, sem conta com vírgula. Devolve undefined se não entender. */
export function lerCentavos(texto: string) {
  const partes = texto.trim().match(/^(\d{1,3}(?:\.\d{3})+|\d+)(?:,(\d{1,2}))?$/)
  if (!partes) return undefined
  return Number(partes[1].replaceAll('.', '') + (partes[2] ?? '').padEnd(2, '0'))
}

/** ["C7", "C8", "C9"] vira "C7, C8 e C9" */
export const lista = (nomes: string[]) => new Intl.ListFormat('pt-BR').format(nomes)

export function useTitulo(titulo?: string) {
  useEffect(() => {
    document.title = titulo ? `${titulo} | Bilheteria` : 'Bilheteria: cinema e teatro'
  }, [titulo])
}
