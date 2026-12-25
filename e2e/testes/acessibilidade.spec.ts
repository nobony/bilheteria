import { AxeBuilder } from '@axe-core/playwright'
import { expect, test, type Locator, type Page } from '@playwright/test'

import { comprarPelaApi, criarContaEEntrar, criarSessao, lugar } from '../apoio'

/** Aperta Tab até o foco chegar ao elemento, como faz quem não usa mouse. */
async function tabAte(page: Page, alvo: Locator) {
  await expect(alvo).toBeVisible()
  for (let i = 0; i < 40; i++) {
    if (await alvo.evaluate((el) => el === document.activeElement)) return
    await page.keyboard.press('Tab')
  }
  throw new Error(`O Tab não chega a ${alvo}`)
}

test('comprar só com o teclado', async ({ page }) => {
  const sessao = await criarSessao()
  const conta = await criarContaEEntrar(page.request)
  await page.context().clearCookies()
  await page.goto(`/sessao/${sessao.id}`)

  await tabAte(page, lugar(page, 'A1'))
  await page.keyboard.press('Space')
  await page.keyboard.press('ArrowDown')
  await expect(lugar(page, 'B1')).toBeFocused()
  await page.keyboard.press('ArrowRight')
  await page.keyboard.press('Space')
  await tabAte(page, page.getByRole('button', { name: 'Entrar e guardar lugares' }))
  await page.keyboard.press('Enter')

  await tabAte(page, page.getByLabel('E-mail'))
  await page.keyboard.type(conta.email)
  await tabAte(page, page.getByLabel('Senha', { exact: true }))
  await page.keyboard.type(conta.senha)
  await page.keyboard.press('Enter')

  await tabAte(page, page.getByRole('button', { name: 'Guardar lugares' }))
  await page.keyboard.press('Enter')
  await expect(page.getByText('Lugares guardados para você')).toBeFocused()
  await tabAte(page, page.getByRole('button', { name: /^Pagar/ }))
  await page.keyboard.press('Enter')
  await expect(page.getByRole('article')).toContainText('A1 B2')
})

// Só o que uma ferramenta consegue conferir sozinha (rótulos, contraste, papéis). Não substitui testar com leitor de tela.
test('o verificador automático não acha erro nas telas principais', async ({ page }) => {
  const sessao = await criarSessao()
  const conferir = async (endereco: string, pronto: Locator) => {
    await page.goto(endereco)
    await expect(pronto).toBeVisible()
    const { violations } = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
      // Alarme falso no letreiro da página inicial: cada letra é um elemento separado, e a ferramenta lê as
      // palavras grudadas. O nome do link tem o mesmo texto que se vê.
      .disableRules(['label-content-name-mismatch'])
      .analyze()
    expect(violations.map((v) => `${endereco}: ${v.id} em ${v.nodes.map((n) => n.target).join(', ')}`)).toEqual([])
  }

  await conferir('/', page.getByRole('heading', { name: sessao.nome }))
  await conferir(`/evento/${sessao.eventoId}`, page.getByRole('link', { name: /20h00/ }))
  await conferir(`/sessao/${sessao.id}`, lugar(page, 'A1'))
  await conferir('/entrar', page.getByRole('button', { name: 'Entrar', exact: true }))
  await conferir('/criar-conta', page.getByRole('button', { name: 'Criar conta' }))
  await criarContaEEntrar(page.request)
  const codigo = await comprarPelaApi(page.request, sessao.id, ['A1'])
  await conferir(`/ingresso/${codigo}`, page.getByRole('article'))
  await conferir('/ingressos', page.getByRole('link', { name: new RegExp(sessao.nome) }))
})
