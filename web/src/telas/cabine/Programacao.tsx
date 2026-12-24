import { Link } from 'react-router'

import { publicar, type EventoDaCabine } from '../../administracao'
import { Cartaz } from '../../cartazes'
import { dia, hora, useTitulo } from '../../formato'
import { Cabine, useEnvio, type Pronto } from './Cabine'

function Linha({ evento, sessoes, carregar }: { evento: EventoDaCabine } & Pick<Pronto, 'sessoes' | 'carregar'>) {
  const { enviando, falha, mandar } = useEnvio(carregar)
  const minhas = sessoes.filter((s) => s.eventoId === evento.id)
  const vendidos = minhas.reduce((soma, s) => soma + s.vendidos, 0)
  const proxima = minhas[0]

  function trocar() {
    mandar(() => publicar(evento.id, evento.versao, !evento.publicado), (erro) => {
      if (erro.status !== 412) return undefined
      carregar()
      return 'Outra pessoa mudou este evento agora há pouco. Confira e tente de novo.'
    })
  }

  return (
    <li className="bordero-linha">
      <Cartaz estilo={evento} nome={evento.nome} />
      <p className="bordero-nome">
        <Link to={`/cabine/evento/${evento.id}`}>{evento.nome}</Link>
        <span>{evento.tipo === 'cinema' ? 'Cinema' : 'Teatro'}, {evento.duracaoMin} min</span>
      </p>
      <p className="bordero-numeros">
        {proxima ? (
          <>
            <strong>{dia(proxima.horario)} {hora(proxima.horario)}</strong>
            <span>
              {minhas.length} {minhas.length === 1 ? 'sessão' : 'sessões'}, {vendidos}{' '}
              {vendidos === 1 ? 'lugar vendido' : 'lugares vendidos'}
            </span>
          </>
        ) : (
          <>
            <strong>Sem sessões</strong>
            <span>Só aparece no site quando tiver uma</span>
          </>
        )}
      </p>
      <button
        className={`carimbo ${evento.publicado ? 'carimbo-tirar' : ''}`} onClick={trocar} disabled={enviando}
        aria-label={`${evento.publicado ? 'Tirar de cartaz' : 'Publicar'}: ${evento.nome}`}
      >
        {evento.publicado ? 'Tirar de cartaz' : 'Publicar'}
      </button>
      {falha && <p className="campo-erro bordero-falha" role="alert">{falha}</p>}
    </li>
  )
}

export function TelaProgramacao() {
  useTitulo('Cabine')
  return (
    <Cabine>
      {({ eventos, sessoes, carregar }) => {
        const linhas = (publicado: boolean) => eventos.filter((e) => e.publicado === publicado).map((e) => (
          <Linha key={e.id} evento={e} sessoes={sessoes} carregar={carregar} />
        ))
        const dentro = linhas(true)
        const fora = linhas(false)
        return (
          <div className="cabine-folha">
            <h1>Programação</h1>
            <h2>Em cartaz</h2>
            {dentro.length > 0 ? <ul className="bordero">{dentro}</ul> : <p>Nenhum evento publicado.</p>}
            <h2>Fora de cartaz</h2>
            <p className="cabine-nota">Ninguém vê nem compra. Quem já tem ingresso continua com ele.</p>
            {fora.length > 0 ? <ul className="bordero">{fora}</ul> : <p>Nenhum evento guardado.</p>}
          </div>
        )
      }}
    </Cabine>
  )
}
