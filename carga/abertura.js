// Cenários B e C: as vendas de uma sessão abrem. As 500 pessoas entram em 25 s, esperam a hora e disputam
// a mesma sessão, que tem menos lugares do que gente.
import { sleep } from 'k6';
import * as c from './comum.js';
export { handleSummary } from './comum.js';

const sessao = Number(__ENV.SESSAO);
const ENTRADA = Number(__ENV.ENTRADA || 25);

export const options = c.opcoes({
  executor: 'per-vu-iterations', vus: c.PESSOAS, iterations: 1, maxDuration: '4m',
});

export function setup() {
  return { arquivos: c.arquivosDaPagina(), abertura: Date.now() + (ENTRADA + 10) * 1000 };
}

export default function (dados) {
  c.pausa(0, ENTRADA);
  c.abrirSite(dados.arquivos);
  const conectado = c.entrar();
  if (!conectado) return;
  c.catalogo();
  // Todos clicam na sessão dentro do mesmo segundo.
  sleep(Math.max(0, (dados.abertura - Date.now()) / 1000) + Math.random());

  let vezesEsgotado = 0;
  for (let tentativa = 0; tentativa < 40; tentativa++) {
    const livres = c.mapa(sessao, true);
    if (livres === null) {
      sleep(2);
    } else if (livres.length === 0) {
      // Sala cheia: a pessoa fica mais um pouco, vendo se alguém desiste.
      if (++vezesEsgotado === 3) return;
      sleep(10);
    } else {
      const lugares = c.escolher(livres);
      c.pausa(0.5, 3);
      if (c.guardar(sessao, lugares).status !== 200) continue;
      c.pausa(2, 8);
      const codigo = c.comprar(sessao, lugares);
      if (codigo) return c.verIngresso(codigo);
    }
  }
}
