// Os códigos dos ingressos ficam só neste navegador: a API não tem cadastro de usuário.
const chave = 'bilheteria.ingressos'

export function lerGuardados(): string[] {
  try {
    const lidos = JSON.parse(localStorage.getItem(chave) ?? '[]')
    return Array.isArray(lidos) ? lidos.filter((c) => typeof c === 'string') : []
  } catch {
    return []
  }
}

function gravar(codigos: string[]) {
  try {
    localStorage.setItem(chave, JSON.stringify(codigos))
  } catch {
    // Navegador sem armazenamento (modo privado, por exemplo): a compra vale do mesmo jeito.
  }
}

export const guardar = (codigo: string) =>
  gravar([codigo, ...lerGuardados().filter((c) => c !== codigo)])

export const esquecer = (codigo: string) => gravar(lerGuardados().filter((c) => c !== codigo))
