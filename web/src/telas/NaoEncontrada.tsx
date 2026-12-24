import { Link } from 'react-router'

import { useTitulo } from '../formato'
import { Aviso } from '../pecas'

export function TelaNaoEncontrada() {
  useTitulo('Página não encontrada')
  return (
    <Aviso titulo="Esta porta não abre">
      <p>O endereço não existe ou saiu de cartaz.</p>
      <Link className="botao" to="/">Ver o que está em cartaz</Link>
    </Aviso>
  )
}
