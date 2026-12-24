import { useState, type FormEvent, type ReactNode } from 'react'
import { useNavigate, useParams } from 'react-router'

import { criarEvento, mudarEvento, publicar, type DadosDoEvento, type EventoDaCabine } from '../../administracao'
import type { ErroApi, EstiloDoCartaz } from '../../api'
import { Cartaz, temDesenho } from '../../cartazes'
import { useTitulo } from '../../formato'
import { Opcoes, Campo, Classificacao, ligar, Rotulado } from '../../pecas'
import { TelaNaoEncontrada } from '../NaoEncontrada'
import { Cabine, TIPOS, useEnvio, type Pronto } from './Cabine'
import { SessoesDoEvento } from './Sessoes'

const SINOPSE_MAXIMO = 500
const DURACAO_MAXIMO = 600

const VAZIO: DadosDoEvento = {
  nome: '', tipo: 'cinema', sinopse: '', credito: '', duracaoMin: 90, classificacao: 'L',
  cartazCor: 'branco', cartazComposicao: 'pilha',
}

const CORES: [EstiloDoCartaz['cartazCor'], string][] = [['branco', 'Branco'], ['vermelho', 'Vermelho'], ['preto', 'Preto']]
const COMPOSICOES: [EstiloDoCartaz['cartazComposicao'], string][] = [['pilha', 'Pilha'], ['disco', 'Disco'], ['queda', 'Queda']]
const CLASSIFICACOES = ['L', '10', '12', '14', '16', '18'].map(
  (valor): [string, ReactNode] => [valor, <Classificacao valor={valor} />],
)

function conferir(dados: DadosDoEvento) {
  const erros: { nome?: string; duracaoMin?: string } = {}
  if (!/[\p{L}\p{N}]/u.test(dados.nome)) erros.nome = 'Escreva o nome, com pelo menos uma letra ou número.'
  if (!Number.isInteger(dados.duracaoMin) || dados.duracaoMin < 1 || dados.duracaoMin > DURACAO_MAXIMO) {
    erros.duracaoMin = `Use minutos inteiros, de 1 a ${DURACAO_MAXIMO}.`
  }
  return erros
}

/** Sem `evento`, é o cadastro de um novo. */
function Formulario({ evento, carregar }: { evento?: EventoDaCabine; carregar: Pronto['carregar'] }) {
  const navegar = useNavigate()
  const [dados, setDados] = useState<DadosDoEvento>(() => {
    if (!evento) return VAZIO
    const { nome, tipo, sinopse, credito, duracaoMin, classificacao, cartazCor, cartazComposicao } = evento
    return { nome, tipo, sinopse, credito, duracaoMin, classificacao, cartazCor, cartazComposicao }
  })
  // A versão que a pessoa viu ao abrir o formulário. Só sobe com as mudanças feitas aqui, e não quando a página
  // se atualiza: assim, se outro administrador mexeu no meio, a API percebe e recusa.
  const [versao, setVersao] = useState(evento?.versao ?? 0)
  const [erros, setErros] = useState<ReturnType<typeof conferir>>({})
  const [aviso, setAviso] = useState('')
  const [ultrapassado, setUltrapassado] = useState(false)
  const { enviando, falha, setFalha, mandar } = useEnvio(carregar)

  function mudar(parte: Partial<DadosDoEvento>) {
    setDados({ ...dados, ...parte })
    setAviso('')
  }

  function aoFalhar({ status, message }: ErroApi) {
    if (status === 412) {
      setUltrapassado(true)
      return 'Este evento mudou depois que você abriu a página. Este envio não foi gravado.'
    }
    if (status === 409) {
      setErros({ duracaoMin: `${message}.` })
      document.getElementById('duracaoMin')?.focus()
      return ''
    }
    return undefined
  }

  async function salvar(e: FormEvent) {
    e.preventDefault()
    const encontrados = conferir(dados)
    setErros(encontrados)
    setAviso('')
    setFalha('')
    const primeiro = Object.keys(encontrados)[0]
    if (primeiro) return document.getElementById(primeiro)?.focus()

    if (!evento) {
      let id = 0
      if (await mandar(async () => { id = (await criarEvento(dados)).id }, aoFalhar)) navegar(`/cabine/evento/${id}`)
    } else if (await mandar(() => mudarEvento(evento.id, versao, dados), aoFalhar)) {
      setVersao(versao + 1)
      setAviso('Mudanças salvas.')
    }
  }

  async function trocarPublicacao() {
    if (!evento) return
    setAviso('')
    if (await mandar(() => publicar(evento.id, versao, !evento.publicado), aoFalhar)) setVersao(versao + 1)
  }

  return (
    <div className="oficina">
      <div className="oficina-parede">
        <Cartaz estilo={{ ...dados, cartaz: evento?.cartaz ?? null }} nome={dados.nome.trim() || 'Sem nome'} />
      </div>
      <form className="oficina-ficha" onSubmit={salvar} noValidate>
        <h1>{evento ? evento.nome : 'Novo evento'}</h1>
        {evento && (
          <p className="situacao">
            <strong role="status">{evento.publicado ? 'Em cartaz' : 'Fora de cartaz'}</strong>
            <button
              type="button" className={`carimbo ${evento.publicado ? 'carimbo-tirar' : ''}`}
              onClick={trocarPublicacao} disabled={enviando}
            >
              {evento.publicado ? 'Tirar de cartaz' : 'Publicar'}
            </button>
          </p>
        )}
        <Campo id="nome" rotulo="Nome" value={dados.nome} onChange={(e) => mudar({ nome: e.target.value })} maxLength={80} erro={erros.nome} required />
        <div className="ficha-dupla">
          <Opcoes nome="tipo" legenda="Tipo" opcoes={TIPOS} valor={dados.tipo} mudar={(tipo) => mudar({ tipo })} />
          <Campo
            id="duracaoMin" rotulo="Duração em minutos" type="number" inputMode="numeric" min={1} max={DURACAO_MAXIMO}
            value={Number.isNaN(dados.duracaoMin) ? '' : dados.duracaoMin} onChange={(e) => mudar({ duracaoMin: e.target.valueAsNumber })}
            erro={erros.duracaoMin} required
          />
        </div>
        <Campo
          id="credito" rotulo="Crédito" value={dados.credito} onChange={(e) => mudar({ credito: e.target.value })} maxLength={80}
          ajuda="Quem dirigiu ou escreveu, como “Direção de Marta Queiroga”."
        />
        <Rotulado id="sinopse" rotulo="Sinopse" ajuda={`${dados.sinopse.length} de ${SINOPSE_MAXIMO} letras`}>
          <textarea
            {...ligar({ id: 'sinopse', ajuda: 'contagem' })} rows={3} maxLength={SINOPSE_MAXIMO} value={dados.sinopse}
            // A sinopse é um parágrafo só. Quebra de linha colada de outro lugar vira espaço.
            onChange={(e) => mudar({ sinopse: e.target.value.replace(/\s*\n\s*/g, ' ') })}
          />
        </Rotulado>
        <Opcoes
          nome="classificacao" legenda="Classificação indicativa" opcoes={CLASSIFICACOES} valor={dados.classificacao}
          mudar={(classificacao) => mudar({ classificacao })}
        />
        <div className="ficha-dupla">
          <Opcoes
            nome="composicao" legenda="Desenho do cartaz" opcoes={COMPOSICOES} valor={dados.cartazComposicao}
            mudar={(cartazComposicao) => mudar({ cartazComposicao })}
          />
          <Opcoes nome="cor" legenda="Cor do papel" opcoes={CORES} valor={dados.cartazCor} mudar={(cartazCor) => mudar({ cartazCor })} />
        </div>
        {temDesenho(evento?.cartaz ?? null, dados.nome) && (
          <p className="cabine-nota">
            Este evento tem um cartaz ilustrado, com o nome dentro do desenho. As opções acima só valem se o nome mudar.
          </p>
        )}
        <p className="mensagem" role="alert">{falha}</p>
        {ultrapassado && (
          <button type="button" className="botao-texto" onClick={() => window.location.reload()}>
            Descartar o que escrevi e ver a versão atual
          </button>
        )}
        <div className="ficha-fim">
          <button className="botao" type="submit" disabled={enviando}>
            {enviando ? 'Salvando' : evento ? 'Salvar mudanças' : 'Criar evento'}
          </button>
          <p role="status">{aviso}</p>
        </div>
      </form>
    </div>
  )
}

function Edicao({ id, eventos, salas, sessoes, carregar }: { id: string } & Pronto) {
  const evento = eventos.find((e) => String(e.id) === id)
  useTitulo(evento ? `${evento.nome}, cabine` : 'Novo evento')
  if (!evento && id !== 'novo') return <TelaNaoEncontrada />
  return (
    <>
      <Formulario evento={evento} carregar={carregar} />
      {evento && <SessoesDoEvento evento={evento} salas={salas} sessoes={sessoes} carregar={carregar} />}
    </>
  )
}

export function TelaDoEvento() {
  const { id = '' } = useParams()
  return <Cabine>{(cadastro) => <Edicao id={id} {...cadastro} />}</Cabine>
}
