// Cenários A (dia normal), D (limites de verdade) e E (caos, que o rodar.sh provoca por fora).
// Cada usuário virtual é uma pessoa com a própria conta, que visita o site várias vezes. As pausas estão no README.
import exec from 'k6/execution';
import { sleep } from 'k6';
import * as c from './comum.js';
export { handleSummary } from './comum.js';

const SUBIDA = Number(__ENV.SUBIDA || 30);
const DURACAO = Number(__ENV.DURACAO || 180);
const sessoes = JSON.parse(open('/trabalho/sessoes.json'));

export const options = c.opcoes({
  executor: 'ramping-vus', startVUs: 0, gracefulRampDown: '0s', gracefulStop: '25s',
  stages: [{ duration: `${SUBIDA}s`, target: c.PESSOAS }, { duration: `${DURACAO}s`, target: c.PESSOAS }],
});

export function setup() {
  return { arquivos: c.arquivosDaPagina(), fim: Date.now() + (SUBIDA + DURACAO) * 1000 };
}

let aberto = false;
let conectado = false;

// 7 em cada 10 visitas vão para uma das 10 sessões mais próximas: há disputa, como em um dia de estreia.
const sortearSessao = () => {
  const lista = c.chance(0.7) ? sessoes.slice(0, 10) : sessoes;
  return lista[Math.floor(Math.random() * lista.length)];
};

/** Fica na tela por "segundos", pedindo o mapa a cada 10. */
function olhar(sessao, segundos) {
  while (segundos > 10) {
    sleep(10);
    c.mapa(sessao, conectado);
    segundos -= 10;
  }
  sleep(segundos);
}

export default function (dados) {
  if (!aberto) {
    conectado = c.abrirSite(dados.arquivos);
    aberto = true;
    c.pausa(1, 4);
    conectado = c.entrar();
  } else {
    c.catalogo();
  }
  c.pausa(3, 8);
  const sessao = sortearSessao();
  c.catalogo();
  c.mapa(sessao, conectado);
  olhar(sessao, c.entre(3, 35));
  // 3 em cada 10 visitas são só para olhar.
  if (c.chance(0.3) || !conectado) return c.pausa(10, 30);

  let lugares;
  for (let tentativa = 0; tentativa < 3; tentativa++) {
    if (Date.now() > dados.fim) return sleep(30);
    const livres = c.mapa(sessao, conectado);
    if (!livres || livres.length === 0) return c.pausa(10, 30);
    const escolha = c.escolher(livres);
    c.pausa(1, 5);
    if (c.guardar(sessao, escolha).status === 200) {
      lugares = escolha;
      break;
    }
  }
  if (!lugares) return c.pausa(10, 30);

  // Na tela de confirmar: escreve o nome, escolhe o cartão, pensa.
  olhar(sessao, c.entre(5, 25));
  // 2 em cada 10 desistem: metade solta os lugares, metade só vai embora.
  if (c.chance(0.2)) {
    if (c.chance(0.5)) c.pedir('DELETE', '/reserva-temporaria', 'soltar', { 204: '' });
    return c.pausa(10, 30);
  }
  if (Date.now() > dados.fim) return sleep(30);
  const codigo = c.comprar(sessao, lugares);
  if (codigo) {
    c.verIngresso(codigo);
    c.pausa(5, 15);
    if (c.chance(0.2)) c.pedir('GET', '/reservas', 'ingressos', { 200: '[' });
    if (c.chance(0.1) && Date.now() < dados.fim) c.cancelar(codigo);
  }
  c.pausa(10, 30);
}
