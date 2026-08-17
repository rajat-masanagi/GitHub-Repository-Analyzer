import { lazy, Suspense, useEffect, useState, type FormEvent } from 'react'
import {
  AlertTriangle,
  ArrowRight,
  Blocks,
  BookOpenText,
  Box,
  Check,
  CircleDot,
  Code2,
  FileCode2,
  FolderTree as FolderTreeIcon,
  GitBranch,
  Github,
  GitFork,
  Layers3,
  LoaderCircle,
  Map,
  Network,
  RotateCcw,
  Sparkles,
  Star,
  TerminalSquare,
} from 'lucide-react'
import ReactMarkdown from 'react-markdown'
import { ApiRequestError, createAnalysis, getAnalysis } from './api'
import { FolderTree } from './components/FolderTree'
import type { AnalysisJob, AnalysisResult } from './types'

const EXAMPLE_REPO = 'https://github.com/spring-projects/spring-petclinic'
const ArchitectureGraph = lazy(() => import('./components/ArchitectureGraph').then((module) => ({ default: module.ArchitectureGraph })))
const LanguageChart = lazy(() => import('./components/LanguageChart').then((module) => ({ default: module.LanguageChart })))
const ChatPanel = lazy(() => import('./components/ChatPanel').then((module) => ({ default: module.ChatPanel })))

function SourcePills({ paths, repository, commit }: { paths: string[]; repository: string; commit: string }) {
  if (!paths.length) return null
  return (
    <div className="source-pills">
      {paths.slice(0, 4).map((path) => (
        <a href={`${repository}/blob/${commit}/${path.split('/').map(encodeURIComponent).join('/')}`} target="_blank" rel="noreferrer" key={path}>
          <FileCode2 size={12} />{path}
        </a>
      ))}
    </div>
  )
}

function ProgressCard({ job }: { job: AnalysisJob }) {
  const steps = ['FETCHING', 'INDEXING', 'SUMMARIZING']
  const activeIndex = Math.max(0, steps.indexOf(job.status))
  return (
    <section className="progress-section" aria-live="polite">
      <div className="progress-orbit"><LoaderCircle className="spin" size={36} /><Sparkles size={18} /></div>
      <span className="eyebrow">BUILDING YOUR MAP</span>
      <h2>{job.message}</h2>
      <p>Large repositories may take a minute. This page will update automatically.</p>
      <div className="progress-track"><span style={{ width: `${job.progress}%` }} /></div>
      <div className="progress-steps">
        {['Read files', 'Build search index', 'Explain the system'].map((label, index) => (
          <div className={index <= activeIndex ? 'is-active' : ''} key={label}>
            <span>{index < activeIndex ? <Check size={14} /> : index + 1}</span>{label}
          </div>
        ))}
      </div>
    </section>
  )
}

function Dashboard({ result, analysisId }: { result: AnalysisResult; analysisId: string }) {
  const repo = result.repository
  return (
    <main className="dashboard">
      <section className="repo-heading">
        <div>
          <span className="eyebrow"><Github size={14} /> REPOSITORY MAP</span>
          <h1><span>{repo.owner} /</span> {repo.name}</h1>
          <p>{repo.description || 'No repository description was provided.'}</p>
        </div>
        <a className="github-button" href={repo.repositoryUrl} target="_blank" rel="noreferrer"><Github size={18} /> View on GitHub <ArrowRight size={16} /></a>
      </section>

      <div className="repo-meta">
        <span><GitBranch size={15} /> {repo.defaultBranch}</span>
        <span><Star size={15} /> {repo.stars.toLocaleString()} stars</span>
        <span><GitFork size={15} /> {repo.forks.toLocaleString()} forks</span>
        <span><CircleDot size={15} /> {repo.openIssues.toLocaleString()} issues</span>
        <span>{repo.license || 'License unspecified'}</span>
        <code>{repo.commitSha.slice(0, 7)}</code>
      </div>

      <section className="overview-grid section-block">
        <div className="section-title">
          <span className="section-number">01</span>
          <span className="eyebrow">THE SHORT VERSION</span>
          <h2>What is this<br />repository?</h2>
        </div>
        <div className="overview-copy markdown-copy"><ReactMarkdown>{result.overview}</ReactMarkdown></div>
        <div className="metric-stack">
          <div><strong>{result.metrics.filesAnalyzed}</strong><span>files studied</span></div>
          <div><strong>{formatBytes(result.metrics.bytesAnalyzed)}</strong><span>source context</span></div>
          <div><strong>{result.technologies.length}</strong><span>technologies found</span></div>
        </div>
      </section>

      <section className="section-block">
        <div className="horizontal-heading">
          <div><span className="section-number">02</span><span className="eyebrow">CAPABILITIES</span></div>
          <h2>What it does.</h2>
          <p>Features inferred from the code and documentation, with the evidence kept close.</p>
        </div>
        <div className="feature-grid">
          {result.features.map((feature, index) => (
            <article className="feature-card" key={feature.title}>
              <span className="feature-index">{String(index + 1).padStart(2, '0')}</span>
              <Blocks size={24} />
              <h3>{feature.title}</h3>
              <p>{feature.description}</p>
              <SourcePills paths={feature.sources} repository={repo.repositoryUrl} commit={repo.commitSha} />
            </article>
          ))}
        </div>
      </section>

      <section className="section-block">
        <div className="horizontal-heading compact">
          <div><span className="section-number">03</span><span className="eyebrow">CODEBASE AT A GLANCE</span></div>
          <h2>See the shape.</h2>
        </div>
        <div className="visual-grid">
          <article className="visual-card tree-card">
            <header><div><FolderTreeIcon size={19} /><strong>Folder structure</strong></div><span>click folders to explore</span></header>
            <FolderTree nodes={result.tree} />
          </article>
          <article className="visual-card language-card">
            <header><div><Code2 size={19} /><strong>Languages</strong></div><span>whole repository</span></header>
            <Suspense fallback={<VisualLoading label="Loading language chart" />}>
              <LanguageChart languages={result.languages} />
            </Suspense>
          </article>
        </div>
      </section>

      {result.importantFolders.length > 0 && (
        <section className="folder-section section-block">
          <div className="section-title small">
            <span className="eyebrow">IMPORTANT PLACES</span>
            <h2>Where things live.</h2>
          </div>
          <div className="folder-insights">
            {result.importantFolders.map((folder) => (
              <article key={folder.path}><code>{folder.path}</code><p>{folder.explanation}</p></article>
            ))}
          </div>
        </section>
      )}

      <section className="architecture-section section-block">
        <div className="architecture-heading">
          <div><span className="section-number">04</span><span className="eyebrow"><Network size={14} /> AI-INFERRED ARCHITECTURE</span><h2>How the pieces<br />fit together.</h2></div>
          <p>This is an evidence-based conceptual map, not an exact import or symbol graph.</p>
        </div>
        <Suspense fallback={<VisualLoading label="Loading architecture map" />}>
          <ArchitectureGraph architecture={result.architecture} />
        </Suspense>
        {result.architecture.nodes.length > 0 && (
          <div className="architecture-notes">
            {result.architecture.nodes.slice(0, 6).map((node) => (
              <article key={node.id}><strong>{node.label}</strong><p>{node.description}</p><SourcePills paths={node.sources} repository={repo.repositoryUrl} commit={repo.commitSha} /></article>
            ))}
          </div>
        )}
      </section>

      <section className="details-grid section-block">
        <article className="detail-panel tech-panel">
          <span className="eyebrow"><Layers3 size={14} /> TECHNOLOGY STACK</span>
          <h2>Built with.</h2>
          <div className="tech-list">
            {result.technologies.map((technology) => (
              <div key={technology.name}><Box size={17} /><span><strong>{technology.name}</strong><small>{technology.purpose}</small></span></div>
            ))}
          </div>
        </article>
        <article className="detail-panel">
          <span className="eyebrow"><TerminalSquare size={14} /> START HERE</span>
          <h2>Entry points.</h2>
          <div className="entry-list">
            {result.entryPoints.map((entry) => (
              <div key={entry.path}><code>{entry.path}</code><p>{entry.explanation}</p></div>
            ))}
          </div>
        </article>
        <article className="detail-panel setup-panel">
          <span className="eyebrow"><BookOpenText size={14} /> LOCAL SETUP</span>
          <h2>Run it yourself.</h2>
          <ol>{result.setupSteps.map((step) => <li key={step}>{step}</li>)}</ol>
        </article>
      </section>

      {(result.limitations.length > 0 || result.metrics.filesSkipped > 0) && (
        <section className="limitations section-block">
          <AlertTriangle size={20} />
          <div><span className="eyebrow">READING NOTES</span><h3>What this analysis could not confirm</h3>
            <ul>{result.limitations.map((limitation) => <li key={limitation}>{limitation}</li>)}</ul>
            <p>{result.metrics.filesSkipped} files or entries were skipped by the focused MVP limits.</p>
          </div>
        </section>
      )}

      <Suspense fallback={<VisualLoading label="Loading repository chat" />}>
        <ChatPanel analysisId={analysisId} repositoryName={repo.fullName} />
      </Suspense>
    </main>
  )
}

export default function App() {
  const [repositoryUrl, setRepositoryUrl] = useState('')
  const [analysisId, setAnalysisId] = useState<string | null>(null)
  const [job, setJob] = useState<AnalysisJob | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    if (!analysisId || job?.status === 'COMPLETED' || job?.status === 'FAILED') return
    const controller = new AbortController()
    let timer: number | undefined
    const poll = async () => {
      try {
        const next = await getAnalysis(analysisId, controller.signal)
        setJob(next)
        if (next.status !== 'COMPLETED' && next.status !== 'FAILED') timer = window.setTimeout(poll, 1000)
      } catch (pollError) {
        if (!controller.signal.aborted) {
          setError(pollError instanceof ApiRequestError ? pollError.message : 'The analysis status could not be loaded.')
        }
      }
    }
    void poll()
    return () => { controller.abort(); if (timer) window.clearTimeout(timer) }
  }, [analysisId, job?.status])

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setError('')
    setJob(null)
    setSubmitting(true)
    try {
      const created = await createAnalysis(repositoryUrl.trim())
      setAnalysisId(created.analysisId)
      setJob({ analysisId: created.analysisId, status: created.status, progress: 2, message: 'Analysis queued', result: null, error: null })
    } catch (requestError) {
      setError(requestError instanceof ApiRequestError ? requestError.message : 'The repository could not be submitted.')
    } finally {
      setSubmitting(false)
    }
  }

  const reset = () => {
    setAnalysisId(null)
    setJob(null)
    setError('')
    setRepositoryUrl('')
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  const completed = job?.status === 'COMPLETED' && job.result && analysisId

  return (
    <div className="app-shell">
      <header className="topbar">
        <button className="brand" type="button" onClick={reset}><Map size={22} /><span>Repo<strong>Atlas</strong></span></button>
        <div className="topbar-note"><span className="status-dot" /> Powered locally by Ollama + Spring AI</div>
        {completed && <button type="button" className="analyze-another" onClick={reset}><RotateCcw size={14} /> Analyze another</button>}
      </header>

      {!analysisId && (
        <main className="landing">
          <section className="hero">
            <div className="hero-grid" aria-hidden="true" />
            <div className="hero-copy">
              <span className="hero-kicker"><Sparkles size={14} /> YOUR CODEBASE, EXPLAINED</span>
              <h1>From repository<br />to <em>roadmap.</em></h1>
              <p>Paste any public GitHub repository. Get a visual guide to its structure, features, architecture, and the files that matter.</p>
              <form className="repo-form" onSubmit={submit}>
                <Github size={21} />
                <label className="sr-only" htmlFor="repository-url">GitHub repository URL</label>
                <input id="repository-url" type="url" required value={repositoryUrl} onChange={(event) => setRepositoryUrl(event.target.value)} placeholder="https://github.com/owner/repository" />
                <button type="submit" disabled={submitting}>{submitting ? <LoaderCircle className="spin" size={18} /> : <>Map this repo <ArrowRight size={17} /></>}</button>
              </form>
              <button className="example-link" type="button" onClick={() => setRepositoryUrl(EXAMPLE_REPO)}>Try an example: <code>spring-projects/spring-petclinic</code></button>
              {error && <div className="landing-error" role="alert"><AlertTriangle size={16} />{error}</div>}
            </div>
            <div className="hero-card" aria-hidden="true">
              <div className="mock-window-bar"><span /><span /><span /><code>spring-petclinic</code></div>
              <div className="mock-map">
                <div className="mock-node primary"><span>Web layer</span><small>Controllers</small></div>
                <div className="mock-line one" />
                <div className="mock-node second"><span>Domain</span><small>Core models</small></div>
                <div className="mock-line two" />
                <div className="mock-node third"><span>Data</span><small>Repositories</small></div>
                <div className="mock-file"><FileCode2 size={15} /><span>PetController.java</span></div>
                <div className="mock-badge"><Sparkles size={13} /> 8 features found</div>
              </div>
            </div>
          </section>
          <section className="promise-strip">
            <div><FolderTreeIcon /><strong>Structure</strong><span>Know where everything lives</span></div>
            <div><Blocks /><strong>Features</strong><span>See what the project actually does</span></div>
            <div><Network /><strong>Architecture</strong><span>Follow how components connect</span></div>
            <div><Sparkles /><strong>Ask anything</strong><span>Chat with grounded file evidence</span></div>
          </section>
        </main>
      )}

      {analysisId && job && job.status !== 'COMPLETED' && job.status !== 'FAILED' && <ProgressCard job={job} />}

      {analysisId && job?.status === 'FAILED' && (
        <section className="failure-state">
          <AlertTriangle size={34} />
          <span className="eyebrow">ANALYSIS STOPPED</span>
          <h1>We couldn’t map that repository.</h1>
          <p>{job.error?.message ?? job.message}</p>
          <button type="button" onClick={reset}><RotateCcw size={16} /> Try another repository</button>
        </section>
      )}

      {completed && <Dashboard result={job.result!} analysisId={analysisId!} />}
      {analysisId && error && <div className="floating-error" role="alert"><AlertTriangle size={16} />{error}<button onClick={reset}>Start over</button></div>}

      <footer><span>RepoAtlas</span><p>Public repositories only · Results expire after 24 hours · AI explanations may be incomplete</p></footer>
    </div>
  )
}

function formatBytes(bytes: number) {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

function VisualLoading({ label }: { label: string }) {
  return <div className="empty-visual"><LoaderCircle className="spin" size={20} /><span>{label}…</span></div>
}
