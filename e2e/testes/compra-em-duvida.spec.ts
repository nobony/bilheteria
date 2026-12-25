// Os cinco casos que a revisão da etapa 2 achou. Veja "O que ficou de fora" em docs/etapas/02-login.md.
import { expect, test, type BrowserContext, type Page } from '@playwright/test'

import {
  BASE, botaoPagar, comprarPelaApi, congelarMapa, contaNova, criarContaEEntrar, criarSessao, entrarPelaApi, enviar,
  guardarNaTela, lugar, meusIngressos, preencherLogin, voltarParaAAba, type Conta,
} from '../apoio'

/** Em outra aba do mesmo navegador, a pessoa sai e outra entra. */
async function trocarDeContaEmOutraAba(navegador: BrowserContext, conta: Conta) {
  const aba = await navegador.newPage()
  await aba.goto('/')
  await aba.getByRole('button', { name: 'Sair' }).click()
  await aba.getByRole('link', { name: 'Entrar' }).click()
  await preencherLogin(aba, conta)
  await expect(aba.getByRole('banner').getByText(conta.nome)).toBeVisible()
  await aba.close()
}

async function outraConta(page: Page) {
  const navegador = await page.context().browser()!.newContext({ baseURL: BASE })
  const conta = await criarContaEEntrar(navegador.request, 'Bruno')
  await navegador.close()
  return conta
}

test.describe('outra aba troca de conta', () => {
  test('com a lista aberta', async ({ page }) => {
    const sessao = await criarSessao()
    await criarContaEEntrar(page.request)
    await comprarPelaApi(page.request, sessao.id, ['A1'])
    const bruno = await outraConta(page)
    await page.goto('/ingressos')
    await expect(page.getByRole('link', { name: new RegExp(sessao.nome) })).toBeVisible()

    await trocarDeContaEmOutraAba(page.context(), bruno)
    await voltarParaAAba(page, 'visibilitychange')

    await expect(page.getByRole('banner').getByText(bruno.nome)).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Nenhum ingresso aqui' })).toBeVisible()
  })

  test('com um ingresso aberto', async ({ page }) => {
    const sessao = await criarSessao()
    await criarContaEEntrar(page.request)
    const codigo = await comprarPelaApi(page.request, sessao.id, ['A1'])
    const bruno = await outraConta(page)
    await page.goto(`/ingresso/${codigo}`)
    await expect(page.getByRole('article')).toContainText('Comprado pela API')

    await trocarDeContaEmOutraAba(page.context(), bruno)
    await voltarParaAAba(page)

    await expect(page.getByRole('heading', { name: 'Este ingresso não está na sua conta' })).toBeVisible()
  })

  test('com o mapa aberto', async ({ page }) => {
    const sessao = await criarSessao()
    const ana = await criarContaEEntrar(page.request)
    const bruno = await outraConta(page)
    await guardarNaTela(page, sessao.id, ['A1'])
    await page.getByLabel('Nome no ingresso').fill(`${ana.nome} e família`)

    await trocarDeContaEmOutraAba(page.context(), bruno)
    await voltarParaAAba(page)

    await expect(page.getByRole('banner').getByText(bruno.nome)).toBeVisible()
    await expect(page.getByRole('button', { name: 'Guardar lugares' })).toBeVisible()
    await expect(page.getByLabel('Nome no ingresso')).toBeHidden()
    await expect(page.getByText('Lugares guardados para você')).toBeHidden()
  })
})

/** O código da compra que foi no corpo de um envio. */
const codigoDe = (corpo: string | null) => JSON.parse(corpo!).codigo as string

test('recarregar no meio do envio, com a compra já gravada', async ({ page }) => {
  const sessao = await criarSessao()
  await criarContaEEntrar(page.request)
  await guardarNaTela(page, sessao.id, ['A1'])
  let codigo = ''
  // O pedido chega à bilheteria, mas a resposta nunca chega à tela.
  await page.route('**/reservas', async (rota) => {
    const resposta = await rota.fetch()
    expect(resposta.status()).toBe(201)
    codigo = codigoDe(rota.request().postData())
  })
  await botaoPagar(page).click()
  await expect.poll(() => codigo).not.toBe('')
  await page.reload()

  await expect(page).toHaveURL(`${BASE}/ingresso/${codigo}`)
  expect(await meusIngressos(page.request)).toHaveLength(1)
})

test('recarregar no meio do envio, antes de o pedido chegar', async ({ page }) => {
  const sessao = await criarSessao()
  await criarContaEEntrar(page.request)
  await guardarNaTela(page, sessao.id, ['A1'])
  const codigos: string[] = []
  await page.route('**/reservas', (rota) => {
    codigos.push(codigoDe(rota.request().postData()))
    // O primeiro envio fica preso no caminho.
    if (codigos.length > 1) return rota.continue()
  })
  await botaoPagar(page).click()
  await expect.poll(() => codigos.length).toBe(1)
  await page.reload()

  await expect(page.getByRole('alert')).toContainText('a compra não apareceu na bilheteria')
  await botaoPagar(page).click()
  await expect(page).toHaveURL(`${BASE}/ingresso/${codigos[0]}`)
  expect(codigos[1]).toBe(codigos[0])
})

test('erro 500 ou 502 no envio: a compra fica em dúvida e o código não muda', async ({ page }) => {
  const sessao = await criarSessao()
  await criarContaEEntrar(page.request)
  await guardarNaTela(page, sessao.id, ['A1'])
  const codigos: string[] = []
  let semConsulta = false
  await page.route('**/reservas/*', (rota) => (semConsulta ? rota.abort() : rota.continue()))
  await page.route('**/reservas', async (rota) => {
    codigos.push(codigoDe(rota.request().postData()))
    // 1º envio: o erro vem sem a bilheteria ter recebido nada.
    if (codigos.length === 1) return rota.fulfill({ status: 500 })
    // 2º envio: a compra é gravada, mas o que chega à tela é um erro, e a consulta dela também falha.
    if (codigos.length === 2) {
      expect((await rota.fetch()).status()).toBe(201)
      semConsulta = true
      return rota.fulfill({ status: 502 })
    }
    semConsulta = false
    return rota.continue()
  })

  await botaoPagar(page).click()
  await expect(page.getByRole('alert')).toContainText('a compra não apareceu na bilheteria')
  await botaoPagar(page).click()
  await expect(page.getByRole('alert')).toContainText('Ainda não sabemos')
  await botaoPagar(page).click()

  await expect(page).toHaveURL(`${BASE}/ingresso/${codigos[0]}`)
  expect(codigos).toEqual([codigos[0], codigos[0], codigos[0]])
  // Uma compra só, com um pagamento só.
  expect(await meusIngressos(page.request)).toHaveLength(1)
  await expect(page.getByText(/^Pago R\$.28,00 em /)).toBeVisible()
})

/** Deixa a página com uma compra em dúvida: o envio se perde no caminho. Devolve o código dele. */
async function compraEmDuvida(page: Page, sessaoId: number) {
  await guardarNaTela(page, sessaoId, ['A1'])
  let codigo = ''
  await page.route('**/reservas', (rota) => {
    codigo = codigoDe(rota.request().postData())
    return rota.abort()
  }, { times: 1 })
  await botaoPagar(page).click()
  await expect(page.getByRole('alert')).toContainText('a compra não apareceu na bilheteria')
  return codigo
}

test('outra pessoa na aba em que havia uma compra em dúvida', async ({ page }) => {
  const sessao = await criarSessao()
  const ana = await criarContaEEntrar(page.request)
  await page.goto(`/sessao/${sessao.id}`)
  const daAna = await compraEmDuvida(page, sessao.id)
  await page.getByLabel('Nome no ingresso').fill(`${ana.nome} e família`)

  // A reserva temporária da Ana acaba e o acesso dela também, sem ela usar o botão "Sair". O Bruno entra na mesma aba.
  await enviar(page.request, 'DELETE', '/reserva-temporaria')
  await page.context().clearCookies()
  const bruno = contaNova('Bruno')
  await page.goto('/criar-conta')
  await enviar(page.request, 'POST', '/conta', { data: bruno })
  await entrarPelaApi(page.request, bruno)
  await page.goto(`/sessao/${sessao.id}`)

  await expect(page.getByRole('banner').getByText(bruno.nome)).toBeVisible()
  await expect(lugar(page, 'A1')).toHaveAttribute('aria-pressed', 'true')
  await expect(page.getByRole('alert')).toBeEmpty()
  await page.getByRole('button', { name: 'Guardar lugares' }).click()
  await expect(page.getByLabel('Nome no ingresso')).toHaveValue(bruno.nome)
  const envio = page.waitForRequest((p) => p.method() === 'POST' && p.url().endsWith('/reservas'))
  await botaoPagar(page).click()
  expect(codigoDe((await envio).postData())).not.toBe(daAna)
  await expect(page).toHaveURL(/\/ingresso\//)
})

test('o acesso vence com uma compra em dúvida', async ({ page }) => {
  const sessao = await criarSessao()
  const ana = await criarContaEEntrar(page.request)
  const codigo = await compraEmDuvida(page, sessao.id)

  await page.context().clearCookies()
  // A consulta de 10 em 10 segundos descobre que o acesso venceu.
  await expect(page.getByRole('alert')).toContainText('Seu acesso venceu antes de sabermos', { timeout: 20_000 })
  await page.getByRole('button', { name: 'Entrar e pagar' }).click()
  await expect(page.getByText('Seu acesso venceu. Entre de novo')).toBeVisible()
  await preencherLogin(page, ana)
  await botaoPagar(page).click()

  await expect(page).toHaveURL(`${BASE}/ingresso/${codigo}`)
})

test('um envio atrasado chega depois de um 409 e de outra compra', async ({ page, browser }) => {
  const sessao = await criarSessao()
  await criarContaEEntrar(page.request)
  await guardarNaTela(page, sessao.id, ['A1'])
  let atrasado = ''
  await page.route('**/reservas', (rota) => {
    atrasado = rota.request().postData()!
  }, { times: 1 })
  await botaoPagar(page).click()
  await expect.poll(() => atrasado).not.toBe('')
  await page.reload()
  await expect(page.getByRole('alert')).toContainText('a compra não apareceu na bilheteria')

  // A guarda da Ana acaba e a Bia compra o lugar. A tela da Ana ainda não sabe.
  const soltarMapa = await congelarMapa(page)
  await enviar(page.request, 'DELETE', '/reserva-temporaria')
  const bia = await browser.newContext({ baseURL: BASE })
  await criarContaEEntrar(bia.request, 'Bia')
  const daBia = await comprarPelaApi(bia.request, sessao.id, ['A1'])
  page.on('request', (pedido) => pedido.method() === 'POST' && soltarMapa())
  await botaoPagar(page).click()
  await expect(page.getByRole('alert')).toContainText('Alguém reservou')

  // A Ana escolhe outro lugar e compra. A Bia cancela, e o A1 volta a ficar livre.
  // Enquanto o envio anterior não termina, o mapa não aceita cliques; o botão liberado mostra que terminou.
  await expect(botaoPagar(page)).toBeEnabled()
  await lugar(page, 'A2').click()
  await expect(lugar(page, 'A2')).toHaveAttribute('aria-pressed', 'true')
  await enviar(bia.request, 'POST', `/reservas/${daBia}/cancelamento`)
  await bia.close()
  await botaoPagar(page).click()
  await expect(page).toHaveURL(`${BASE}/ingresso/${codigoDe(atrasado)}`)

  // Só agora o primeiro envio chega. Ele tem o mesmo código, então não compra de novo.
  const resposta = await enviar(page.request, 'POST', '/reservas', { data: JSON.parse(atrasado) })
  expect(resposta.ok()).toBe(true)
  const ingressos = await meusIngressos(page.request)
  expect(ingressos.map((i) => i.assentos)).toEqual([['A2']])
})
