// O que os testes usam para preparar o cenário. Preparar pela API é rápido e deixa cada teste com os próprios dados;
// o que está sendo testado é feito pela tela.
import { randomUUID } from 'node:crypto'

import { expect, request as cliente, type APIRequestContext, type Page } from '@playwright/test'

export const BASE = 'http://localhost:8080'
export const ACESSO_DO_ADMIN = '.auth/admin.json'
export const SENHA = 'senha-descartavel-dos-testes'

/** Um pedaço sorteado para nomes e e-mails: nenhum teste esbarra no que outro criou. */
export const sorteio = () => randomUUID().slice(0, 8)

/** Faz um envio como as telas fazem, com o código anti-CSRF do cookie. */
export async function enviar(
  api: APIRequestContext, metodo: 'POST' | 'PUT' | 'DELETE', url: string,
  opcoes: { data?: unknown; form?: Record<string, string> } = {},
) {
  const codigo = async () => (await api.storageState()).cookies.find((c) => c.name === 'XSRF-TOKEN')?.value
  if (!(await codigo())) await api.get('/conta')
  const resposta = await api.fetch(url, {
    method: metodo,
    headers: { 'X-XSRF-TOKEN': (await codigo()) ?? '', ...(!opcoes.form && { 'Content-Type': 'application/json' }) },
    data: opcoes.form ? undefined : (opcoes.data ?? {}),
    form: opcoes.form,
  })
  return resposta
}

async function mandar(...pedido: Parameters<typeof enviar>) {
  const resposta = await enviar(...pedido)
  expect(resposta.ok(), `${pedido[1]} ${pedido[2]} respondeu ${resposta.status()}`).toBe(true)
  return resposta
}

export interface Conta {
  email: string
  nome: string
  senha: string
}

export function contaNova(nome = 'Ana'): Conta {
  return { email: `${nome.toLowerCase()}.${sorteio()}@exemplo.com`, nome: `${nome} ${sorteio()}`, senha: SENHA }
}

export async function entrarPelaApi(api: APIRequestContext, { email, senha }: Pick<Conta, 'email' | 'senha'>) {
  await mandar(api, 'POST', '/conta/entrar', { form: { email, senha } })
}

/** Cria a conta e já entra com ela. Com `page.request`, o navegador da página fica conectado. */
export async function criarContaEEntrar(api: APIRequestContext, nome = 'Ana') {
  const conta = contaNova(nome)
  await mandar(api, 'POST', '/conta', { data: conta })
  await entrarPelaApi(api, conta)
  return conta
}

/** Preenche a tela de login que já está aberta. */
export async function preencherLogin(page: Page, { email, senha }: Conta) {
  await page.getByLabel('E-mail').fill(email)
  await page.getByLabel('Senha', { exact: true }).fill(senha)
  await page.getByRole('button', { name: 'Entrar', exact: true }).click()
}

/** Daqui a dois dias, às 20h, no formato que a cabine envia. */
export function depoisDeAmanha() {
  const dia = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(Date.now() + 2 * 86_400_000)
  return `${dia}T20:00`
}

export const PRECO = 2800

/** Uma sala, um evento publicado e uma sessão, só deste teste. Os lugares são A1 a A6 e B1 a B6. */
export async function criarSessao() {
  const admin = await cliente.newContext({ baseURL: BASE, storageState: ACESSO_DO_ADMIN })
  const marca = sorteio()
  const nome = `Peça de teste ${marca}`
  const sala = await (await mandar(admin, 'POST', '/admin/salas', {
    data: { nome: `Sala ${marca}`, tipo: 'cinema', fileiras: 2, lugaresPorFileira: 6 },
  })).json()
  const evento = await (await mandar(admin, 'POST', '/admin/eventos', {
    data: {
      nome, tipo: 'cinema', sinopse: 'Só para o teste.', credito: '', duracaoMin: 90, classificacao: 'L',
      cartazCor: 'branco', cartazComposicao: 'pilha',
    },
  })).json()
  await mandar(admin, 'PUT', `/admin/eventos/${evento.id}/publicado`, { data: { versao: 1, publicado: true } })
  const sessao = await (await mandar(admin, 'POST', '/admin/sessoes', {
    data: { eventoId: evento.id, salaId: sala.id, horarioDeBrasilia: depoisDeAmanha(), precoCentavos: PRECO },
  })).json()
  await admin.dispose()
  return { id: sessao.id as number, eventoId: evento.id as number, nome }
}

/** O administrador muda o preço de uma sessão recém-criada. */
export async function mudarPreco(sessaoId: number, precoCentavos: number) {
  const admin = await cliente.newContext({ baseURL: BASE, storageState: ACESSO_DO_ADMIN })
  await mandar(admin, 'PUT', `/admin/sessoes/${sessaoId}/preco`, { data: { versao: 1, precoCentavos } })
  await admin.dispose()
}

/** O botão de um lugar no mapa. "A1" é a fileira A, lugar 1. */
export const lugar = (page: Page, nome: string) =>
  page.getByRole('button', { name: new RegExp(`^Fileira ${nome[0]}, lugar ${nome.slice(1)},`) })

/** Compra pela API, para preparar o cenário. Devolve o código. */
export async function comprarPelaApi(api: APIRequestContext, sessaoId: number, nomes: string[]) {
  const mapa: { id: number; nome: string }[] = await (await api.get(`/sessoes/${sessaoId}/assentos`)).json()
  const codigo = randomUUID()
  await mandar(api, 'POST', '/reservas', {
    data: {
      codigo, sessaoId, assentoIds: mapa.filter((a) => nomes.includes(a.nome)).map((a) => a.id),
      nomeCliente: 'Comprado pela API', precoCentavos: PRECO, pagamento: 'aprova',
    },
  })
  return codigo
}

export const meusIngressos = async (api: APIRequestContext): Promise<{ codigo: string; assentos: string[] }[]> =>
  (await api.get('/reservas')).json()

/** Abre a sessão, marca os lugares e os guarda. Quem chama já está conectado. */
export async function guardarNaTela(page: Page, sessaoId: number, nomes: string[]) {
  await page.goto(`/sessao/${sessaoId}`)
  for (const nome of nomes) await lugar(page, nome).click()
  await page.getByRole('button', { name: 'Guardar lugares' }).click()
  await expect(page.getByText('Lugares guardados para você')).toBeVisible()
}

export const botaoPagar = (page: Page) => page.getByRole('button', { name: /^Pagar/ })

/** Segura a consulta do mapa até soltar: assim a atualização de 10 em 10 s não passa na frente do clique. */
export async function congelarMapa(page: Page) {
  let parado = true
  await page.route('**/sessoes/*/assentos', (rota) => (parado ? rota.abort() : rota.continue()))
  return () => {
    parado = false
  }
}

/**
 * Faz a página achar que a pessoa acabou de voltar para ela, por um dos dois avisos que o navegador dá:
 * a janela ganhar foco ou a aba voltar a aparecer. É simulado: o navegador sem janela não avisa sozinho.
 */
export const voltarParaAAba = (page: Page, aviso: 'focus' | 'visibilitychange' = 'focus') =>
  page.evaluate((nome) => (nome === 'focus' ? window : document).dispatchEvent(new Event(nome)), aviso)
