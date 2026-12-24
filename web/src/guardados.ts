// Antes de existir conta, os códigos dos ingressos ficavam guardados neste navegador.
// Hoje a lista vem da bilheteria. Isto só lê o que sobrou daquela época.
const chave = 'bilheteria.ingressos'

export function lerGuardados(): string[] {
  try {
    const lidos = JSON.parse(localStorage.getItem(chave) ?? '[]')
    return Array.isArray(lidos) ? lidos.filter((c) => typeof c === 'string') : []
  } catch {
    return []
  }
}

export function esquecer(codigo: string) {
  try {
    localStorage.setItem(chave, JSON.stringify(lerGuardados().filter((c) => c !== codigo)))
  } catch {
    // Navegador sem armazenamento: não havia nada guardado.
  }
}
