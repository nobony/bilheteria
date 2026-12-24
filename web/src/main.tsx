import '@fontsource-variable/archivo/wdth.css'
import './estilos/tokens.css'
import './estilos/geral.css'
import './estilos/inicio.css'
import './estilos/evento.css'
import './estilos/sessao.css'
import './estilos/ingresso.css'
import './estilos/conta.css'
import './estilos/cabine.css'

import { StrictMode, useEffect, useRef } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Route, Routes, useLocation, useNavigationType } from 'react-router'

import { ProvedorDaConta, SoComConta } from './conta'
import { LimiteDeErro, Rodape } from './pecas'
import { TelaDoEvento } from './telas/cabine/Evento'
import { TelaProgramacao } from './telas/cabine/Programacao'
import { TelaSalas } from './telas/cabine/Salas'
import { TelaCriarConta, TelaEntrar } from './telas/Conta'
import { TelaEvento } from './telas/Evento'
import { TelaIngresso } from './telas/Ingresso'
import { TelaIngressos } from './telas/Ingressos'
import { TelaInicio } from './telas/Inicio'
import { TelaNaoEncontrada } from './telas/NaoEncontrada'
import { TelaSessao } from './telas/Sessao'
import { Topo } from './topo'

function App() {
  const { pathname } = useLocation()
  const navegacao = useNavigationType()
  const conteudo = useRef<HTMLElement>(null)

  // Ao seguir um link: volta ao topo e leva o foco ao conteúdo, para o leitor de tela perceber a troca.
  // "POP" é a primeira carga ou o botão voltar; nesses casos o navegador já cuida da posição.
  useEffect(() => {
    if (navegacao === 'POP') return
    window.scrollTo(0, 0)
    conteudo.current?.focus({ preventScroll: true })
  }, [pathname, navegacao])

  return (
    <>
      <a className="pular" href="#conteudo">Pular para o conteúdo</a>
      <Topo />
      <main id="conteudo" ref={conteudo} tabIndex={-1}>
        {/* A key muda com o endereço: ao ir de /sessao/1 para /sessao/2, a tela começa do zero. */}
        <LimiteDeErro key={pathname}>
          <Routes>
            <Route path="/" element={<TelaInicio />} />
            <Route path="/evento/:id" element={<TelaEvento />} />
            <Route path="/sessao/:id" element={<TelaSessao />} />
            <Route path="/ingresso/:codigo" element={<SoComConta><TelaIngresso /></SoComConta>} />
            <Route path="/ingressos" element={<SoComConta><TelaIngressos /></SoComConta>} />
            <Route path="/entrar" element={<TelaEntrar />} />
            <Route path="/criar-conta" element={<TelaCriarConta />} />
            <Route path="/cabine" element={<SoComConta><TelaProgramacao /></SoComConta>} />
            <Route path="/cabine/evento/:id" element={<SoComConta><TelaDoEvento /></SoComConta>} />
            <Route path="/cabine/salas" element={<SoComConta><TelaSalas /></SoComConta>} />
            <Route path="*" element={<TelaNaoEncontrada />} />
          </Routes>
        </LimiteDeErro>
      </main>
      <Rodape />
    </>
  )
}

createRoot(document.getElementById('raiz')!).render(
  <StrictMode>
    <BrowserRouter>
      {/* O de dentro cuida das telas; este, do topo e da conta. */}
      <LimiteDeErro>
        <ProvedorDaConta>
          <App />
        </ProvedorDaConta>
      </LimiteDeErro>
    </BrowserRouter>
  </StrictMode>,
)
