import { expect, test } from '@playwright/test'

import { BASE, congelarMapa, criarContaEEntrar, criarSessao, guardarNaTela, lugar } from '../apoio'

test('duas pessoas no mesmo lugar: uma guarda, a outra é avisada', async ({ page, browser }) => {
  const sessao = await criarSessao()
  await criarContaEEntrar(page.request)
  const outroNavegador = await browser.newContext({ baseURL: BASE })
  const outra = await outroNavegador.newPage()
  await criarContaEEntrar(outra.request, 'Bia')

  await outra.goto(`/sessao/${sessao.id}`)
  await lugar(outra, 'A1').click()
  const soltarMapa = await congelarMapa(outra)
  await guardarNaTela(page, sessao.id, ['A1'])

  // A tela da Bia ainda mostra o lugar livre. Quem recusa é a bilheteria.
  outra.on('request', (pedido) => pedido.method() === 'PUT' && soltarMapa())
  await outra.getByRole('button', { name: 'Guardar lugares' }).click()
  await expect(outra.getByRole('alert')).toContainText('Alguém reservou')
  await expect(lugar(outra, 'A1')).toHaveAttribute('aria-disabled', 'true')
  await expect(outra.getByText('Lugares guardados para você')).toBeHidden()
  await outroNavegador.close()
})

// Esta usa a segunda API, na porta 8081, em que a reserva temporária dura 5 segundos em vez de 10 minutos.
test('o prazo da reserva temporária vence na tela', async ({ page }) => {
  const sessao = await criarSessao()
  await page.goto('http://localhost:8081/')
  await criarContaEEntrar(page.request)

  await page.goto(`http://localhost:8081/sessao/${sessao.id}`)
  await lugar(page, 'A1').click()
  await page.getByRole('button', { name: 'Guardar lugares' }).click()
  await expect(page.getByRole('timer')).toHaveText(/^0:0[1-5]$/)

  await expect(page.getByRole('alert')).toContainText('O tempo acabou')
  await expect(page.getByRole('button', { name: 'Guardar lugares' })).toBeVisible()
  await expect(page.getByRole('timer')).toBeHidden()
  await expect(lugar(page, 'A1')).toHaveAttribute('aria-disabled', 'false')
})
