import { useState, type FormEvent } from 'react'

import { arquivarSala, criarSala, type Sala } from '../../administracao'
import type { Assento, Tipo } from '../../api'
import { useTitulo } from '../../formato'
import { Mapa } from '../../mapa'
import { Opcoes, Campo } from '../../pecas'
import { Cabine, TIPOS, useEnvio, type Pronto } from './Cabine'

const MAXIMO = 20
const vale = (numero: number) => Number.isInteger(numero) && numero >= 1 && numero <= MAXIMO

/** Os mesmos nomes que a API vai criar: A1, A2, B1... */
function amostra(fileiras: number, lugares: number): Assento[] {
  return Array.from({ length: fileiras * lugares }, (_, i) => ({
    id: i,
    nome: String.fromCharCode(65 + Math.floor(i / lugares)) + ((i % lugares) + 1),
    ocupado: false,
  }))
}

function LinhaDaSala({ sala, carregar }: { sala: Sala; carregar: Pronto['carregar'] }) {
  const { enviando, falha, mandar } = useEnvio(carregar)
  return (
    <li className="bordero-linha bordero-sala">
      <p className="bordero-nome">
        <strong>{sala.nome}</strong>
        <span>{sala.tipo === 'cinema' ? 'Cinema' : 'Teatro'}</span>
      </p>
      <p className="bordero-numeros">
        <strong>{sala.lugares} {sala.lugares === 1 ? 'lugar' : 'lugares'}</strong>
        <span>
          {sala.fileiras} {sala.fileiras === 1 ? 'fileira' : 'fileiras'}, {sala.sessoes}{' '}
          {sala.sessoes === 1 ? 'sessão marcada' : 'sessões marcadas'}
        </span>
      </p>
      <button
        className={`carimbo ${sala.arquivada ? '' : 'carimbo-tirar'}`} disabled={enviando}
        aria-label={`${sala.arquivada ? 'Reabrir' : 'Arquivar'}: ${sala.nome}`}
        onClick={() => mandar(() => arquivarSala(sala.id, !sala.arquivada))}
      >
        {sala.arquivada ? 'Reabrir' : 'Arquivar'}
      </button>
      {falha && <p className="campo-erro bordero-falha" role="alert">{falha}</p>}
    </li>
  )
}

function NovaSala({ carregar }: { carregar: Pronto['carregar'] }) {
  const [nome, setNome] = useState('')
  const [tipo, setTipo] = useState<Tipo>('cinema')
  const [fileiras, setFileiras] = useState(8)
  const [lugares, setLugares] = useState(12)
  const [erros, setErros] = useState<{ nome?: string; fileiras?: string; lugares?: string }>({})
  const [aviso, setAviso] = useState('')
  const { enviando, falha, setFalha, mandar } = useEnvio(carregar)

  async function criar(e: FormEvent) {
    e.preventDefault()
    setAviso('')
    setFalha('')
    const encontrados = {
      ...(!/[\p{L}\p{N}]/u.test(nome) && { nome: 'Escreva o nome da sala.' }),
      ...(!vale(fileiras) && { fileiras: `De 1 a ${MAXIMO}.` }),
      ...(!vale(lugares) && { lugares: `De 1 a ${MAXIMO}.` }),
    }
    setErros(encontrados)
    const primeiro = Object.keys(encontrados)[0]
    if (primeiro) return document.getElementById(`sala-${primeiro}`)?.focus()
    const deuCerto = await mandar(() => criarSala({ nome, tipo, fileiras, lugaresPorFileira: lugares }), ({ status, message }) => {
      if (status !== 409) return undefined
      setErros({ nome: `${message}.` })
      document.getElementById('sala-nome')?.focus()
      return ''
    })
    if (deuCerto) {
      setAviso(`${nome.trim()} criada, com ${fileiras * lugares} lugares.`)
      setNome('')
    }
  }

  return (
    <div className="planta">
      <form className="planta-ficha" onSubmit={criar} noValidate>
        <h2>Nova sala</h2>
        <Campo id="sala-nome" rotulo="Nome" value={nome} onChange={(e) => setNome(e.target.value)} maxLength={40} erro={erros.nome} required />
        <Opcoes nome="sala-tipo" legenda="Tipo" opcoes={TIPOS} valor={tipo} mudar={setTipo} />
        <div className="ficha-dupla">
          <Campo
            id="sala-fileiras" rotulo="Fileiras" type="number" inputMode="numeric" min={1} max={MAXIMO} erro={erros.fileiras} required
            value={Number.isNaN(fileiras) ? '' : fileiras} onChange={(e) => setFileiras(e.target.valueAsNumber)}
          />
          <Campo
            id="sala-lugares" rotulo="Lugares por fileira" type="number" inputMode="numeric" min={1} max={MAXIMO} erro={erros.lugares} required
            value={Number.isNaN(lugares) ? '' : lugares} onChange={(e) => setLugares(e.target.valueAsNumber)}
          />
        </div>
        <p className="mensagem" role="alert">{falha}</p>
        <div className="ficha-fim">
          <button className="botao" type="submit" disabled={enviando}>{enviando ? 'Criando' : 'Criar sala'}</button>
          <p role="status">{aviso}</p>
        </div>
        <p className="cabine-nota">Confira o mapa antes: o nome e os lugares não mudam depois. Se errar, arquive e crie outra com outro nome.</p>
      </form>
      {/* "inert": o mapa aqui é só para olhar, sem clique, teclado ou leitor de tela. */}
      <div className="planta-mapa" inert>
        {vale(fileiras) && vale(lugares) && (
          <Mapa key={lugares} assentos={amostra(fileiras, lugares)} salaTipo={tipo} escolhidos={[]} alternar={() => {}} />
        )}
      </div>
    </div>
  )
}

export function TelaSalas() {
  useTitulo('Salas, cabine')
  return (
    <Cabine>
      {({ salas, carregar }) => (
        <>
          <div className="cabine-folha">
            <h1>Salas</h1>
            <p className="cabine-nota">Uma sala arquivada não recebe sessões novas. As que já estão marcadas continuam.</p>
            <ul className="bordero">
              {salas.map((s) => <LinhaDaSala key={s.id} sala={s} carregar={carregar} />)}
            </ul>
          </div>
          <NovaSala carregar={carregar} />
        </>
      )}
    </Cabine>
  )
}
