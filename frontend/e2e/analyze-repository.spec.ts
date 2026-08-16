import { expect, test } from '@playwright/test'

const result = {
  repository: {
    owner: 'acme', name: 'demo', fullName: 'acme/demo', description: 'A demonstration repository',
    repositoryUrl: 'https://github.com/acme/demo', defaultBranch: 'main', commitSha: 'abc123456789',
    stars: 42, forks: 7, openIssues: 2, license: 'MIT', updatedAt: '2026-08-01T00:00:00Z',
  },
  overview: 'This repository demonstrates a small web service.',
  features: [{ title: 'HTTP API', description: 'Exposes a small HTTP API.', sources: ['src/App.java'] }],
  importantFolders: [{ path: 'src', explanation: 'Contains application source.' }],
  technologies: [{ name: 'Java', purpose: 'Application runtime', sources: ['src/App.java'] }],
  entryPoints: [{ path: 'src/App.java', explanation: 'Starts the application.' }],
  setupSteps: ['Install Java 21.', 'Run the application.'],
  tree: [{ name: 'src', path: 'src', type: 'folder', children: [{ name: 'App.java', path: 'src/App.java', type: 'file', children: [] }] }],
  languages: [{ name: 'Java', bytes: 1000, percentage: 100 }],
  architecture: {
    nodes: [{ id: 'api', label: 'HTTP API', type: 'web', description: 'Receives requests.', sources: ['src/App.java'] }],
    edges: [],
  },
  metrics: { filesAnalyzed: 1, filesSkipped: 0, bytesAnalyzed: 1000, skippedByReason: {} },
  limitations: [], evidencePaths: ['src/App.java'], analyzedAt: '2026-08-07T00:00:00Z',
}

test('analyzes a repository, shows visual maps, and chats with a cited source', async ({ page, context }) => {
  await page.route('**/api/analyses', async (route) => {
    await route.fulfill({ status: 202, contentType: 'application/json', body: JSON.stringify({ analysisId: 'job-1', status: 'QUEUED' }) })
  })
  await page.route('**/api/analyses/job-1', async (route) => {
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify({ analysisId: 'job-1', status: 'COMPLETED', progress: 100, message: 'Ready', result, error: null }) })
  })
  await page.route('**/api/analyses/job-1/chat', async (route) => {
    await route.fulfill({ contentType: 'application/json', body: JSON.stringify({
      answer: 'Requests enter through `src/App.java`.',
      citations: [{ path: 'src/App.java', url: 'https://github.com/acme/demo/blob/abc123456789/src/App.java' }],
    }) })
  })
  await context.route('https://github.com/acme/demo/blob/**', async (route) => {
    await route.fulfill({ contentType: 'text/html', body: '<h1>src/App.java</h1>' })
  })

  await page.goto('/')
  await page.getByLabel('GitHub repository URL').fill('https://github.com/acme/demo')
  await page.getByRole('button', { name: /map this repo/i }).click()

  await expect(page.getByRole('heading', { name: /acme \/ demo/i })).toBeVisible()
  await expect(page.getByText('Folder structure')).toBeVisible()
  await expect(page.getByLabel('AI-inferred repository architecture')).toBeVisible()

  await page.getByRole('button', { name: 'Where should a new contributor start?' }).click()
  await expect(page.getByText(/requests enter through/i)).toBeVisible()
  const popupPromise = context.waitForEvent('page')
  await page.getByRole('link', { name: /src\/App.java/i }).last().click()
  const sourcePage = await popupPromise
  await expect(sourcePage.getByRole('heading', { name: 'src/App.java' })).toBeVisible()
})
