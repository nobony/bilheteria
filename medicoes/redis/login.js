// Conecta as 500 contas e grava os cookies em /trabalho/acessos.json.
import http from 'k6/http';

export const options = { setupTimeout: '5m', vus: 1, iterations: 1 };

export function setup() {
  const acessos = [];
  for (let i = 1; i <= 500; i += 20) {
    const lote = [];
    for (let j = i; j < i + 20; j++) {
      const csrf = `carga-${j}`;
      lote.push({
        method: 'POST', url: 'http://localhost:8080/conta/entrar',
        body: { email: `carga${j}@exemplo.invalid`, senha: __ENV.SENHA_CONTAS },
        params: { headers: { 'X-XSRF-TOKEN': csrf, Cookie: `XSRF-TOKEN=${csrf}` }, jar: new http.CookieJar() },
      });
    }
    for (const r of http.batch(lote)) {
      if (r.status !== 204) throw new Error(`login: ${r.status}`);
      acessos.push(r.cookies.SESSION[0].value);
    }
  }
  return acessos;
}

export default function () {}

export function handleSummary(dados) {
  return { '/trabalho/acessos.json': JSON.stringify(dados.setup_data) };
}
