// A carga de X vezes "500 pessoas". Taxa de chegada: os pedidos saem na hora certa mesmo se a API demorar.
// Variáveis: X (múltiplo), DURACAO, SO (se "catalogo", só /eventos e /sessoes, a 100 cada por unidade de X).
import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';
import { SharedArray } from 'k6/data';

const X = Number(__ENV.X || 1);
const DURACAO = __ENV.DURACAO || '40s';
const acessos = new SharedArray('acessos', () => JSON.parse(open('/trabalho/acessos.json')));
const lugares = new SharedArray('lugares', () => JSON.parse(open('/trabalho/lugares.json')));
const sessoes = new SharedArray('sessoes', () => JSON.parse(open('/trabalho/sessoes.json')));
const BASE = 'http://localhost:8080';

// Pedidos por segundo com X = 1. A conta está no README desta pasta.
const taxas = __ENV.SO === 'catalogo' ? { eventos: 100, sessoes: 100 }
  : { mapa: 50, guardados: 50, eventos: 10, sessoes: 10, conta: 5, compra: 1 };

const scenarios = {};
const thresholds = {};
for (const [rota, taxa] of Object.entries(taxas)) {
  scenarios[rota] = {
    executor: 'constant-arrival-rate', exec: rota, rate: Math.round(taxa * X), timeUnit: '1s', duration: DURACAO,
    preAllocatedVUs: Math.max(2, Math.ceil(taxa * X / 8)), maxVUs: Math.max(20, Math.ceil(taxa * X / 2)),
    gracefulStop: '10s',
  };
}
for (const rota of ['mapa', 'guardados', 'eventos', 'sessoes', 'conta', 'guardar', 'comprar']) {
  thresholds[`http_req_duration{rota:${rota}}`] = ['max>=0'];
  thresholds[`http_reqs{rota:${rota}}`] = ['count>=0'];
  thresholds[`checks{rota:${rota}}`] = ['rate>=0'];
}
export const options = { scenarios, thresholds, summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max'] };

const sorteio = (lista) => lista[Math.floor(Math.random() * lista.length)];

function params(rota, acesso, extra) {
  const headers = Object.assign({}, extra);
  if (acesso) {
    headers.Cookie = `SESSION=${acesso}; XSRF-TOKEN=carga`;
    headers['X-XSRF-TOKEN'] = 'carga';
  }
  return { headers, tags: { rota }, jar: new http.CookieJar(), timeout: '10s' };
}

// Confere o código e um pedaço do corpo: um erro rápido não pode contar como velocidade.
function conferir(r, rota, status, trecho) {
  check(r, { certo: () => r.status === status && String(r.body).includes(trecho) }, { rota });
}

export function mapa() {
  const r = http.get(`${BASE}/sessoes/${sorteio(sessoes)}/assentos`,
    Object.assign(params('mapa', sorteio(acessos)), { tags: { rota: 'mapa', name: 'mapa' } }));
  conferir(r, 'mapa', 200, '"ocupado"');
}

export function guardados() {
  const r = http.get(`${BASE}/reserva-temporaria`, params('guardados', sorteio(acessos)));
  check(r, { certo: () => r.status === 204 || (r.status === 200 && String(r.body).includes('"segundos"')) },
    { rota: 'guardados' });
}

// Metade do catálogo vem de visitantes (sem cookie) e metade de quem está conectado.
const talvez = () => (Math.random() < 0.5 ? sorteio(acessos) : null);

export function eventos() {
  conferir(http.get(`${BASE}/eventos`, params('eventos', talvez())), 'eventos', 200, '"cartaz"');
}

export function sessoes_() {
  conferir(http.get(`${BASE}/sessoes`, params('sessoes', talvez())), 'sessoes', 200, '"livres"');
}
export { sessoes_ as sessoes };

export function conta() {
  conferir(http.get(`${BASE}/conta`, params('conta', sorteio(acessos))), 'conta', 200, '@exemplo.invalid');
}

// Cada compra usa um lugar livre diferente e uma conta diferente: guarda e depois compra.
export function compra() {
  const n = exec.scenario.iterationInTest;
  const [sessaoId, assentoId] = lugares[n % lugares.length];
  const acesso = acessos[n % acessos.length];
  const json = { 'Content-Type': 'application/json' };
  const guarda = http.put(`${BASE}/reserva-temporaria`, JSON.stringify({ sessaoId, assentoIds: [assentoId] }),
    params('guardar', acesso, json));
  conferir(guarda, 'guardar', 200, '"segundos"');
  const venda = http.post(`${BASE}/reservas`,
    JSON.stringify({ sessaoId, assentoIds: [assentoId], nomeCliente: 'Carga', pagamento: 'aprova' }),
    params('comprar', acesso, json));
  conferir(venda, 'comprar', 201, '"codigo"');
}

export function handleSummary(dados) {
  return { '/trabalho/resumo.json': JSON.stringify(dados) };
}
