import { defineConfig, devices } from '@playwright/test'

// Quem sobe o site, o banco e o navegador é o scripts/testar-telas.sh.
export default defineConfig({
  testDir: './testes',
  fullyParallel: true,
  workers: 4,
  // Sem repetição: um teste que às vezes falha precisa aparecer, e não passar na segunda tentativa.
  retries: 0,
  forbidOnly: true,
  // A primeira tela de uma API que acabou de subir demora mais que as outras.
  expect: { timeout: 10_000 },
  reporter: [['list']],
  outputDir: process.env.RESULTADOS ?? 'resultados',
  use: {
    baseURL: 'http://localhost:8080',
    locale: 'pt-BR',
    timezoneId: 'America/Sao_Paulo',
    trace: 'retain-on-failure',
  },
  projects: [
    // Entra uma vez como administrador; os outros testes reaproveitam o acesso.
    { name: 'preparo', testMatch: 'preparo.ts' },
    { name: 'telas', use: devices['Desktop Chrome'], dependencies: ['preparo'] },
  ],
})
