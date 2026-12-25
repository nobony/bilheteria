import { expect, test } from '@playwright/test'

import { contaNova, enviar, preencherLogin } from '../apoio'

// O limite de tentativas por e-mail é o de verdade (10 em 15 minutos): o script dos testes não o aumenta.
test('passar do limite de tentativas de login vira um aviso legível', async ({ page }) => {
  const conta = contaNova()
  await page.goto('/entrar')
  for (let i = 0; i < 10; i++) {
    const resposta = await enviar(page.request, 'POST', '/conta/entrar', { form: { email: conta.email, senha: conta.senha } })
    expect(resposta.status()).toBe(401)
  }
  await preencherLogin(page, conta)
  await expect(page.getByRole('alert')).toHaveText(/^Muitos pedidos em pouco tempo\. Espere .+ e tente de novo\.$/)
})
