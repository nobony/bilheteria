import { devices, expect, test, type Page } from '@playwright/test'

import {
  BASE, comprarPelaApi, contaNova, criarContaEEntrar, criarSessao, guardarNaTela, botaoPagar, lugar, meusIngressos,
  preencherLogin, ACESSO_DO_ADMIN, depoisDeAmanha, sorteio, mudarPreco,
} from '../apoio'

test('criar conta, sair e entrar de novo', async ({ page }) => {
  const conta = contaNova()
  await page.goto('/criar-conta')
  await page.getByRole('textbox', { name: 'Nome' }).fill(conta.nome)
  await page.getByLabel('E-mail').fill(conta.email)
  await page.getByLabel('Senha', { exact: true }).fill(conta.senha)
  await page.getByRole('button', { name: 'Criar conta' }).click()
  const topo = page.getByRole('banner')
  await expect(topo.getByText(conta.nome)).toBeVisible()

  await topo.getByRole('button', { name: 'Sair' }).click()
  await expect(topo.getByRole('link', { name: 'Entrar' })).toBeVisible()

  await topo.getByRole('link', { name: 'Entrar' }).click()
  await preencherLogin(page, { ...conta, senha: 'senha-errada-de-proposito' })
  await expect(page.getByRole('alert')).toHaveText('E-mail ou senha não conferem.')
  await preencherLogin(page, conta)
  await expect(topo.getByText(conta.nome)).toBeVisible()
})

/** Do cartaz ao ingresso, como quem chega sem conta conectada. */
async function comprar(page: Page, depoisDeMarcar: () => Promise<void>) {
  const sessao = await criarSessao()
  const conta = await criarContaEEntrar(page.request)
  await page.context().clearCookies()

  await page.goto('/')
  await page.getByRole('link').filter({ has: page.getByRole('heading', { name: sessao.nome }) }).click()
  // O nome do link de horário começa pela hora; o do letreiro da página inicial, pelo nome do evento.
  await page.getByRole('link', { name: /^20h00/ }).click()
  await lugar(page, 'A1').click()
  await lugar(page, 'A2').click()
  await depoisDeMarcar()
  await page.getByRole('button', { name: 'Entrar e guardar lugares' }).click()
  await preencherLogin(page, conta)

  // Voltou para a sessão com os lugares marcados.
  await expect(lugar(page, 'A1')).toHaveAttribute('aria-pressed', 'true')
  // O total do canhoto, para os dois lugares.
  await expect(page.getByRole('definition')).toHaveText(/^R\$.56,00$/)
  await page.getByRole('button', { name: 'Guardar lugares' }).click()
  await expect(page.getByRole('timer')).toHaveText(/^(10:00|9:\d\d)$/)
  await page.getByRole('button', { name: 'Pagar R$ 56,00' }).click()

  await expect(page).toHaveURL(/\/ingresso\/[0-9a-f-]{36}$/)
  const ingresso = page.getByRole('article')
  await expect(ingresso.getByRole('heading', { name: sessao.nome })).toBeVisible()
  await expect(ingresso).toContainText('A1 A2')
  await expect(ingresso).toContainText(conta.nome)
  await expect(ingresso.getByText(/^R\$.56,00$/)).toBeVisible()
  await expect(page.getByText(/^Pago R\$.56,00 em /)).toBeVisible()

  await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Meus ingressos' }).click()
  await expect(page.getByRole('link', { name: new RegExp(sessao.nome) })).toContainText('A1 e A2')
}

test('comprar: do cartaz ao ingresso', async ({ page }) => {
  await comprar(page, async () => {})
})

test.describe('no celular', () => {
  const { viewport, userAgent, deviceScaleFactor, isMobile, hasTouch } = devices['Pixel 7']
  test.use({ viewport, userAgent, deviceScaleFactor, isMobile, hasTouch })

  test('comprar usando a barra de baixo', async ({ page }) => {
    await comprar(page, async () => {
      await page.getByRole('link', { name: /A1 e A2.*Continuar/ }).click()
      await expect(page.getByRole('button', { name: 'Entrar e guardar lugares' })).toBeInViewport()
    })
  })
})

test('cartão recusado não vende, e o outro cartão vende', async ({ page }) => {
  const sessao = await criarSessao()
  await criarContaEEntrar(page.request)
  await guardarNaTela(page, sessao.id, ['A1'])

  // Um clique duplo em "Guardar" pode terminar em cima de "Pagar". Aqui o segundo clique é simulado: o navegador o
  // entrega contado como o segundo seguido, e ele não pode pagar. Se pagasse, os passos abaixo falhariam.
  await botaoPagar(page).hover()
  await page.mouse.down({ clickCount: 2 })
  await page.mouse.up({ clickCount: 2 })

  await page.getByRole('radio', { name: 'Cartão sem limite' }).check({ force: true })
  await botaoPagar(page).click()
  await expect(page.getByRole('alert')).toContainText('O cartão foi recusado')
  expect(await meusIngressos(page.request)).toEqual([])
  await expect(page.getByText('Lugares guardados para você')).toBeVisible()

  await page.getByRole('radio', { name: 'Cartão que aprova' }).check({ force: true })
  await botaoPagar(page).click()
  await expect(page).toHaveURL(/\/ingresso\//)
})

test('o preço mudou: a compra é recusada, o valor novo aparece e a seguinte passa', async ({ page }) => {
  const sessao = await criarSessao()
  await criarContaEEntrar(page.request)
  await guardarNaTela(page, sessao.id, ['A1'])
  await mudarPreco(sessao.id, 3500)

  await botaoPagar(page).click()
  await expect(page.getByRole('alert')).toContainText('O preço desta sessão acabou de mudar')
  await page.getByRole('button', { name: 'Pagar R$ 35,00' }).click()
  await expect(page).toHaveURL(/\/ingresso\//)
})

test('cancelar a compra devolve o lugar à venda', async ({ page, browser }) => {
  const sessao = await criarSessao()
  await criarContaEEntrar(page.request)
  const codigo = await comprarPelaApi(page.request, sessao.id, ['A1'])

  const visitante = await browser.newPage({ baseURL: BASE })
  await visitante.goto(`/sessao/${sessao.id}`)
  await expect(lugar(visitante, 'A1')).toHaveAttribute('aria-disabled', 'true')

  await page.goto(`/ingresso/${codigo}`)
  await page.getByRole('button', { name: 'Cancelar compra' }).click()
  await page.getByRole('button', { name: 'Sim, cancelar a compra' }).click()
  await expect(page.getByText('Cancelado', { exact: true })).toBeVisible()
  await expect(page.getByText(/^Devolvido R\$.28,00 em /)).toBeVisible()

  // Na lista, a compra cancelada sai de "Próximos" e leva o selo.
  await page.getByRole('main').getByRole('link', { name: 'Meus ingressos' }).click()
  const cancelados = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Passados e cancelados' }) })
  await expect(cancelados.getByRole('link', { name: new RegExp(sessao.nome) })).toContainText('Cancelado')
  await expect(page.getByRole('heading', { name: 'Próximos' })).toBeHidden()

  await visitante.reload()
  await expect(lugar(visitante, 'A1')).toHaveAttribute('aria-disabled', 'false')
  await visitante.close()
})

test('cliente não vê a cabine nem o ingresso de outra pessoa', async ({ page, browser }) => {
  const sessao = await criarSessao()
  const outra = await browser.newContext({ baseURL: BASE })
  await criarContaEEntrar(outra.request, 'Bia')
  const codigo = await comprarPelaApi(outra.request, sessao.id, ['A1'])
  await outra.close()

  await criarContaEEntrar(page.request)
  await page.goto('/')
  await expect(page.getByRole('link', { name: 'Meus ingressos' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Cabine' })).toBeHidden()
  await page.goto('/cabine')
  await expect(page.getByRole('heading', { name: 'Só quem trabalha aqui' })).toBeVisible()
  await page.goto(`/ingresso/${codigo}`)
  await expect(page.getByRole('heading', { name: 'Este ingresso não está na sua conta' })).toBeVisible()
  await page.goto('/ingressos')
  await expect(page.getByRole('heading', { name: 'Nenhum ingresso aqui' })).toBeVisible()
})

test('administrador cria sala, evento e sessão, publica, e o cliente vê', async ({ page, browser }) => {
  const marca = sorteio()
  const [dia, hora] = depoisDeAmanha().split('T')
  const admin = await browser.newContext({ baseURL: BASE, storageState: ACESSO_DO_ADMIN })
  const cabine = await admin.newPage()

  await cabine.goto('/')
  await cabine.getByRole('link', { name: 'Cabine' }).click()
  await cabine.getByRole('link', { name: 'Salas' }).click()
  await cabine.getByRole('textbox', { name: 'Nome' }).fill(`Sala ${marca}`)
  await cabine.getByLabel('Fileiras').fill('3')
  await cabine.getByLabel('Lugares por fileira').fill('5')
  await cabine.getByRole('button', { name: 'Criar sala' }).click()
  await expect(cabine.getByText(`Sala ${marca} criada, com 15 lugares.`)).toBeVisible()

  await cabine.getByRole('link', { name: 'Novo evento' }).click()
  await cabine.getByRole('textbox', { name: 'Nome' }).fill(`Filme ${marca}`)
  await cabine.getByRole('button', { name: 'Criar evento' }).click()
  await expect(cabine.getByRole('heading', { name: `Filme ${marca}` })).toBeVisible()

  await cabine.getByLabel('Dia').fill(dia)
  await cabine.getByLabel('Hora de Brasília').fill(hora)
  await cabine.getByLabel('Sala', { exact: true }).selectOption({ label: `Sala ${marca}, 15 lugares` })
  await cabine.getByLabel('Preço em reais').fill('31,50')
  await cabine.getByRole('button', { name: 'Criar sessão' }).click()
  await expect(cabine.getByText(/^Sessão criada:/)).toBeVisible()

  // Antes de publicar, o cliente não vê.
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'Bilheteria' })).toBeVisible()
  await expect(page.getByRole('heading', { name: `Filme ${marca}` })).toBeHidden()

  await cabine.getByRole('button', { name: 'Publicar' }).click()
  // O selo do evento, e não o link "Em cartaz" do topo, que está na tela o tempo todo.
  await expect(cabine.getByRole('main').getByRole('status').filter({ hasText: /^Em cartaz$/ })).toBeVisible()
  await page.reload()
  await page.getByRole('link').filter({ has: page.getByRole('heading', { name: `Filme ${marca}` }) }).click()
  await page.getByRole('link', { name: /^20h00.*31,50/ }).click()
  await expect(lugar(page, 'C5')).toBeVisible()
  await admin.close()
})
