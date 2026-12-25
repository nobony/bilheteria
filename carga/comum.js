// O que os dois roteiros dividem: como a pessoa fala com o site e o que é anotado.
import http from 'k6/http';
import exec from 'k6/execution';
import { sleep } from 'k6';
import { Counter } from 'k6/metrics';

export const BASE = 'http://localhost:8080';
export const PESSOAS = Number(__ENV.PESSOAS || 500);
// Só o cenário D (limites de verdade) aceita 429 como resposta esperada.
const COM_LIMITE = __ENV.CENARIO === 'D';
export const ROTAS = ['tela', 'conta', 'eventos', 'sessoes', 'mapa', 'guardados', 'ingresso', 'ingressos',
  'entrar', 'guardar', 'comprar', 'soltar', 'cancelar'];

const inesperado = new Counter('inesperado');
const erro500 = new Counter('erro500');
const erro503 = new Counter('erro503');
const semResposta = new Counter('sem_resposta');
const ocupado = new Counter('ocupado');
const limitado = new Counter('limitado');

export function opcoes(scenario) {
  const thresholds = {};
  // Um limite que sempre passa: é o jeito do k6 de mostrar os números separados por rota.
  for (const rota of ROTAS) {
    thresholds[`http_req_duration{rota:${rota}}`] = ['max>=0'];
    for (const m of ['http_reqs', 'inesperado', 'erro500', 'erro503', 'sem_resposta', 'ocupado', 'limitado']) {
      thresholds[`${m}{rota:${rota}}`] = ['count>=0'];
    }
  }
  return {
    scenarios: { [__ENV.CENARIO || 'A']: scenario }, thresholds,
    summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max'],
    // Sem isto, o k6 esqueceria os cookies a cada visita, e a pessoa teria de entrar de novo.
    noCookiesReset: true,
  };
}

// Cada linha do registro é um JSON. É com ele que o banco é conferido depois.
export const anotar = (dado) => console.log(JSON.stringify(dado));
export const entre = (a, b) => a + Math.random() * (b - a);
export const pausa = (a, b) => sleep(entre(a, b));
export const chance = (p) => Math.random() < p;

let errosAnotados = 0;

/**
 * Um pedido. "aceitos" diz, para cada código esperado, um trecho que o corpo precisa ter.
 * Um 409 só é certo se for o de lugar tomado. Tudo o que não é esperado é contado e anotado.
 */
export function pedir(metodo, caminho, rota, aceitos, corpo, cabecalhos, prazo) {
  const headers = Object.assign({}, cabecalhos);
  if (metodo !== 'GET') {
    const csrf = http.cookieJar().cookiesForURL(BASE)['XSRF-TOKEN'];
    headers['X-XSRF-TOKEN'] = csrf ? csrf[0] : '';
  }
  // O mesmo prazo da tela: 20 s (web/src/api.ts). O "name" junta os endereços com número em um só.
  const r = http.request(metodo, BASE + caminho, corpo, { headers, tags: { rota, name: rota }, timeout: prazo || '20s' });
  const tags = { rota };
  const esperado = aceitos[r.status] !== undefined && String(r.body || '').includes(aceitos[r.status]);
  if (r.status === 409 && esperado) ocupado.add(1, tags);
  if (r.status === 429) limitado.add(1, tags);
  if (r.status === 500) erro500.add(1, tags);
  if (r.status === 503) erro503.add(1, tags);
  if (r.status === 0) semResposta.add(1, tags);
  if (!esperado && !(COM_LIMITE && r.status === 429)) {
    inesperado.add(1, tags);
    if (errosAnotados++ < 40) {
      anotar({ k: 'err', t: Date.now(), rota, st: r.status, corpo: String(r.body || r.error || '').slice(0, 150),
        curto: !!prazo });
    }
  }
  if (r.timings.duration > 2000) anotar({ k: 'lento', t: Date.now(), rota, ms: Math.round(r.timings.duration) });
  return r;
}

const JSON_ = { 'Content-Type': 'application/json' };

/** Abre o site como um navegador novo: a página, os arquivos dela, quem está conectado e o catálogo. */
export function abrirSite(arquivos) {
  pedir('GET', '/', 'tela', { 200: '<div id="raiz"' });
  for (const a of arquivos) pedir('GET', a, 'tela', { 200: '' });
  const conta = pedir('GET', '/conta', 'conta', { 204: '', 200: '@exemplo.invalid' });
  catalogo();
  return conta.status === 200;
}

export function catalogo() {
  pedir('GET', '/eventos', 'eventos', { 200: '"cartaz"' });
  pedir('GET', '/sessoes', 'sessoes', { 200: '"livres"' });
}

/** Cada pessoa tem a própria conta: a de número igual ao dela. */
export function entrar() {
  const email = `carga${exec.vu.idInTest}@exemplo.invalid`;
  const r = pedir('POST', '/conta/entrar', 'entrar', { 204: '' }, { email, senha: __ENV.SENHA_CONTAS });
  if (r.status !== 204) return false;
  // O código anti-CSRF muda no login: a tela pergunta quem é, e o código novo chega junto.
  pedir('GET', '/conta', 'conta', { 200: email });
  return true;
}

/** O que a tela da sessão pede a cada 10 segundos. Devolve os lugares livres, ou null se não deu. */
export function mapa(sessao, conectado) {
  const r = pedir('GET', `/sessoes/${sessao}/assentos`, 'mapa', { 200: '"ocupado"' });
  if (conectado) pedir('GET', '/reserva-temporaria', 'guardados', { 204: '', 200: '"segundos"' });
  if (r.status !== 200) return null;
  return r.json().filter((a) => !a.ocupado).map((a) => a.id);
}

/** De 1 a 4 lugares livres, sorteados. */
export function escolher(livres) {
  const n = Math.min(livres.length, 1 + Math.floor(Math.random() * 4));
  const resto = livres.slice();
  return Array.from({ length: n }, () => resto.splice(Math.floor(Math.random() * resto.length), 1)[0]);
}

export function guardar(sessao, lugares) {
  return pedir('PUT', '/reserva-temporaria', 'guardar', { 200: '"segundos"', 409: 'Assento já reservado' },
    JSON.stringify({ sessaoId: sessao, assentoIds: lugares }), JSON_);
}

/** Como a tela: o código é sorteado por quem compra. */
export function novoCodigo() {
  return 'xxxxxxxx-xxxx-4xxx-8xxx-xxxxxxxxxxxx'.replace(/x/g, () => Math.floor(Math.random() * 16).toString(16));
}

export function enviarCompra(codigo, sessao, lugares, cartao, prazo) {
  anotar({ k: 'e', c: codigo, u: exec.vu.idInTest, s: sessao, l: lugares });
  const aceitos = { 201: codigo, 409: 'Assento já reservado' };
  if (cartao === 'recusa') aceitos[402] = 'cartão foi recusado';
  const r = pedir('POST', '/reservas', 'comprar', aceitos,
    JSON.stringify({ codigo, sessaoId: sessao, assentoIds: lugares, nomeCliente: 'Carga', pagamento: cartao }), JSON_, prazo);
  anotar({ k: 'r', c: codigo, st: r.status });
  return r.status;
}

/**
 * Compra o que está guardado. Sem resposta (ou com 5xx), a pessoa não sabe se comprou: procura o ingresso
 * pelo código e, se não achar, tenta de novo com o mesmo código, como a tela faz.
 * Devolve o código, ou null se não comprou.
 */
export function comprar(sessao, lugares) {
  const codigo = novoCodigo();
  let cartao = chance(0.1) ? 'recusa' : 'aprova';
  for (let tentativa = 0; tentativa < 8; tentativa++) {
    // No cenário F, o primeiro envio desiste quase na hora: a resposta se perde, com a compra gravada ou não.
    const curto = __ENV.CENARIO === 'F' && tentativa === 0 ? __ENV.PRAZO_CURTO || '11ms' : null;
    const st = enviarCompra(codigo, sessao, lugares, cartao, curto);
    if (st === 201) {
      // 1 em 20 manda de novo, como em um clique duplo ou uma resposta que demorou. Não pode comprar outra vez.
      if (chance(0.05)) enviarCompra(codigo, sessao, lugares, cartao);
      return codigo;
    }
    if (st === 402) {
      cartao = 'aprova';
      pausa(3, 8);
    } else if (st === 0 || st >= 500) {
      pausa(2, 5);
      const r = pedir('GET', `/reservas/${codigo}`, 'ingresso', { 200: codigo, 404: '' });
      if (r.status === 200) {
        // A compra tinha sido gravada: repetir com o mesmo código devolve o 201 que se perdeu.
        anotar({ k: 'achou', c: codigo });
        enviarCompra(codigo, sessao, lugares, cartao);
        return codigo;
      }
    } else {
      return null;
    }
  }
  return null;
}

export function verIngresso(codigo) {
  pedir('GET', `/reservas/${codigo}`, 'ingresso', { 200: codigo });
}

export function cancelar(codigo) {
  anotar({ k: 'x', c: codigo });
  const r = pedir('POST', `/reservas/${codigo}/cancelamento`, 'cancelar', { 204: '' }, '{}', JSON_);
  anotar({ k: 'y', c: codigo, st: r.status });
}

/** Os endereços do CSS e do JavaScript, lidos da própria página. */
export function arquivosDaPagina() {
  return http.get(`${BASE}/`).body.match(/\/assets\/[^"]+/g) || [];
}

export function handleSummary(dados) {
  return { '/trabalho/resumo.json': JSON.stringify(dados) };
}
