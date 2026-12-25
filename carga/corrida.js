// Cenário C, a corrida: 500 pessoas pedem os MESMOS 4 lugares no mesmo instante, primeiro comprando direto, sem
// guardar antes, e depois guardando outros 4. Em cada vez, só uma pode conseguir.
import http from 'k6/http';
import { sleep } from 'k6';
import * as c from './comum.js';
export { handleSummary } from './comum.js';

const sessao = Number(__ENV.SESSAO);
const ENTRADA = Number(__ENV.ENTRADA || 25);

export const options = c.opcoes({
  executor: 'per-vu-iterations', vus: c.PESSOAS, iterations: 1, maxDuration: '3m',
});

export function setup() {
  const livres = http.get(`${c.BASE}/sessoes/${sessao}/assentos`).json().filter((a) => !a.ocupado).map((a) => a.id);
  return { compra: livres.slice(0, 4), guarda: livres.slice(4, 8), hora: Date.now() + (ENTRADA + 10) * 1000 };
}

const esperarAte = (hora) => sleep(Math.max(0, (hora - Date.now()) / 1000));

export default function (dados) {
  c.pausa(0, ENTRADA);
  c.pedir('GET', '/conta', 'conta', { 204: '' });
  if (!c.entrar()) return;
  esperarAte(dados.hora);
  c.enviarCompra(c.novoCodigo(), sessao, dados.compra, 'aprova');
  esperarAte(dados.hora + 15000);
  c.guardar(sessao, dados.guarda);
}
