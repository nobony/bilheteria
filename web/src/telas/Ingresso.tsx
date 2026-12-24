import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'

import { buscarIngresso, ErroApi, type Ingresso } from '../api'
import { Cartaz } from '../cartazes'
import { useConta } from '../conta'
import { data, hora, preco, semana, useTitulo } from '../formato'
import { Aviso, AvisoDeFalha, Carregando, Classificacao } from '../pecas'

export function TelaIngresso() {
  const { codigo = '' } = useParams()
  const { acessoVenceu } = useConta()
  const [ingresso, setIngresso] = useState<Ingresso>()
  const [erro, setErro] = useState<ErroApi>()
  const [tentativa, setTentativa] = useState(0)
  useTitulo(ingresso ? `Ingresso para ${ingresso.evento}` : 'Ingresso')

  useEffect(() => {
    setErro(undefined)
    buscarIngresso(codigo).then(setIngresso).catch((e: ErroApi) => (e.status === 401 ? acessoVenceu() : setErro(e)))
  }, [codigo, tentativa, acessoVenceu])

  // 400 é um código que nem tem formato de código; para quem lê, dá no mesmo que não existir.
  if (erro?.status === 404 || erro?.status === 400) {
    return (
      <Aviso titulo="Este ingresso não está na sua conta">
        <p>
          Confira se o código foi copiado inteiro e se você entrou com a conta que fez a compra.
          Compras de antes das contas não abrem mais por aqui.
        </p>
        <Link className="botao" to="/ingressos">Meus ingressos</Link>
      </Aviso>
    )
  }
  if (erro) return <AvisoDeFalha tentarDeNovo={() => setTentativa(tentativa + 1)} />
  if (!ingresso) return <Carregando texto="Procurando o seu ingresso" />

  return (
    <div className="balcao">
      <article className="ingresso">
        <div className="ingresso-arte"><Cartaz chave={ingresso.cartaz} nome={ingresso.evento} /></div>
        <div className="ingresso-corpo">
          <h1>{ingresso.evento}</h1>
          <p className="ingresso-quando">
            <strong>{hora(ingresso.horario)}</strong>
            <span>{semana(ingresso.horario)}<br />{data(ingresso.horario)}</span>
          </p>
          <p className="ingresso-sala">{ingresso.sala} <Classificacao valor={ingresso.classificacao} /></p>
          <p className="ingresso-nome">{ingresso.nomeCliente}</p>
        </div>
        <div className="ingresso-canhoto">
          <h2>{ingresso.assentos.length === 1 ? 'Lugar' : 'Lugares'}</h2>
          <p className={`ingresso-assentos ${ingresso.assentos.length > 2 ? 'muitos' : ''}`}>
            {ingresso.assentos.map((a) => <strong key={a}>{a} </strong>)}
          </p>
          <p>{preco(ingresso.totalCentavos)}</p>
          <p className="ingresso-codigo">Código<br />{ingresso.codigo}</p>
        </div>
      </article>
      <div className="balcao-acoes">
        <button className="botao" onClick={() => window.print()}>Imprimir ingresso</button>
        <Link to="/ingressos">Meus ingressos</Link>
        <Link to="/">Em cartaz</Link>
      </div>
    </div>
  )
}
