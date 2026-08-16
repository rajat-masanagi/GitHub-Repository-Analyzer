import type { AnalysisJob, ChatMessage, Citation, JobStatus } from './types'

export class ApiRequestError extends Error {
  code: string

  constructor(message: string, code = 'REQUEST_FAILED') {
    super(message)
    this.name = 'ApiRequestError'
    this.code = code
  }
}

async function parse<T>(response: Response): Promise<T> {
  const body = await response.json().catch(() => ({}))
  if (!response.ok) {
    throw new ApiRequestError(body.message ?? 'The request could not be completed.', body.code)
  }
  return body as T
}

export async function createAnalysis(repositoryUrl: string): Promise<{ analysisId: string; status: JobStatus }> {
  const response = await fetch('/api/analyses', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ repositoryUrl }),
  })
  return parse(response)
}

export async function getAnalysis(analysisId: string, signal?: AbortSignal): Promise<AnalysisJob> {
  const response = await fetch(`/api/analyses/${analysisId}`, { signal })
  return parse(response)
}

export async function askRepository(
  analysisId: string,
  question: string,
  history: ChatMessage[],
): Promise<{ answer: string; citations: Citation[] }> {
  const response = await fetch(`/api/analyses/${analysisId}/chat`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      question,
      history: history.slice(-4).map(({ role, content }) => ({ role, content })),
    }),
  })
  return parse(response)
}
