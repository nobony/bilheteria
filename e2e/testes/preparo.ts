import { test } from '@playwright/test'

import { ACESSO_DO_ADMIN, entrarPelaApi } from '../apoio'

// Uma vez só: entrar a cada teste esbarraria no limite de dez tentativas por e-mail.
test('entrar como administrador', async ({ request }) => {
  await entrarPelaApi(request, { email: process.env.ADMIN_EMAIL!, senha: process.env.ADMIN_SENHA! })
  await request.storageState({ path: ACESSO_DO_ADMIN })
})
