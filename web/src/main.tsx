import '@fontsource-variable/archivo/wdth.css'
import './estilos/tokens.css'
import './estilos/geral.css'
import './estilos/inicio.css'
import './estilos/evento.css'
import './estilos/sessao.css'
import './estilos/ingresso.css'

import { StrictMode, useEffect, useRef } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Route, Routes, useLocation, useNavigationType } from 'react-router'

import { LimiteDeErro, Rodape, Topo } from './pecas'
import { TelaEvento } from './telas/Evento'
import { TelaIngresso } from './telas/Ingresso'
import { TelaIngressos } from './telas/Ingressos'
import { TelaInicio } from './telas/Inicio'
import { TelaNaoEncontrada } from './telas/NaoEncontrada'
import { TelaSessao } from './telas/Sessao'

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
            <Route path="/ingresso/:codigo" element={<TelaIngresso />} />
            <Route path="/ingressos" element={<TelaIngressos />} />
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
      <App />
    </BrowserRouter>
  </StrictMode>,
)
