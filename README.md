# RepoAtlas — GitHub Repository Analyzer

> Turn an unfamiliar public GitHub repository into a visual, evidence-backed roadmap.

RepoAtlas analyzes a repository without cloning it, then explains the codebase in plain language: what it does, where the important pieces live, how the components fit together, and which source files support each conclusion. A grounded chat panel lets you ask follow-up questions with links back to the repository.

![RepoAtlas landing page](docs/screenshots/landing.png)

## Demo

[Watch the RepoAtlas demo on YouTube](https://youtu.be/y2BUwvhL0tA)

## Why RepoAtlas

- **Structure:** browse a focused, interactive folder tree.
- **Features:** see capabilities inferred from source and documentation, with file evidence.
- **Architecture:** explore an AI-inferred component map with relationships and notes.
- **Technology:** identify the stack and the purpose of each technology.
- **Grounded chat:** ask questions against indexed repository chunks and receive source links.
- **Safe ingestion:** repository URLs are validated and fetched through GitHub's API; arbitrary URLs are never fetched.

## Screenshots

| Landing experience | Architecture and evidence |
| --- | --- |
| ![RepoAtlas landing experience](docs/screenshots/landing.png) | ![RepoAtlas architecture view](docs/screenshots/architecture.svg) |

The architecture screenshot is a documented system-design view of the application. The live dashboard also renders a repository-specific architecture graph after analysis.

## System design

```mermaid
flowchart LR
    User[Developer] --> UI[React + TypeScript\nVite frontend]
    UI -->|POST /api/analyses| API[Spring Boot API]
    API --> Job[Analysis orchestrator\nasync job + cache]
    Job --> GH[GitHub API\nmetadata, tree, files]
    Job --> AI[Ollama\nparallel local summaries]
    Job --> Embed[Ollama local embeddings]
    Embed --> Vec[Pinecone\nrepository-scoped vectors]
    UI -->|POST /chat| API
    API --> Retrieve[Top-k retrieval\ncommit + repository filter]
    Retrieve --> Vec
    Retrieve --> Chat[Ollama grounded answer\nwith source links]
    Chat --> UI
```

### Request lifecycle

1. The browser submits a public GitHub URL.
2. Spring Boot validates the URL and creates a short-lived analysis job.
3. The GitHub adapter reads repository metadata, the recursive tree, and a focused set of text files.
4. Ollama analyzes bounded file groups in parallel; local embeddings are written to Pinecone under the repository and commit key.
5. The UI polls job status and renders the overview, folder tree, language chart, architecture graph, and evidence links.
6. Chat retrieves only matching chunks for that repository and commit before asking the local Ollama model to answer.

### Backend boundaries

```text
dev.repoatlas.analyzer
├── api/       HTTP endpoints, contracts, errors, rate limiting
├── analysis/  job lifecycle, caching, deduplication, result assembly
├── github/    URL validation, GitHub API access, focused ingestion
├── ai/        Ollama prompts, parallel local inference, Pinecone retrieval, citations
└── config/    HTTP clients, CORS, executors, provider configuration
```

## Technology stack

- **Frontend:** React 19, TypeScript, Vite, React Flow, Recharts, React Markdown, Lucide
- **Backend:** Java 21, Spring Boot 4.1, Spring AI 2.0, Caffeine
- **AI and retrieval:** Ollama, Qwen 2.5 3B Instruct, Nomic Embed Text v1.5, Pinecone (768 dimensions, cosine)
- **Testing:** Vitest and Testing Library, Playwright, JUnit

## Run locally

### Prerequisites

- Java 21 and Maven 3.9+
- Node.js 20+
- Ollama 0.2.8+ with `qwen2.5:3b-instruct` and `nomic-embed-text:v1.5`
- A Pinecone index with 768 dimensions and cosine distance
- A GitHub token with read access to public repositories (recommended for rate limits)

Install the local models once:

```powershell
ollama pull qwen2.5:3b-instruct
ollama pull nomic-embed-text:v1.5
```

### Configure secrets

Copy `.env.example` to `.env` and replace the placeholders:

```powershell
Copy-Item .env.example .env
```

```properties
GITHUB_TOKEN=your-github-token
PINECONE_API_KEY=your-pinecone-key
PINECONE_INDEX_NAME=repo-atlas
OLLAMA_BASE_URL=http://localhost:11434
OLLAMA_CHAT_MODEL=qwen2.5:3b-instruct
OLLAMA_EMBEDDING_MODEL=nomic-embed-text:v1.5
```

`.env` is ignored by Git and must never be committed. Provider keys stay server-side; do not put them in the React app or screenshots.

For the balanced local profile, set `OLLAMA_NUM_PARALLEL=2`, `OLLAMA_MAX_LOADED_MODELS=2`, and
`OLLAMA_FLASH_ATTENTION=1` in the Ollama service environment, then restart Ollama. The application uses six bounded
GitHub download threads and two bounded local-AI/indexing threads by default; both values can be overridden in `.env`.

### Start the app

Backend:

```powershell
cd backend
mvn spring-boot:run
```

Frontend, in a second terminal:

```powershell
cd frontend
npm ci
npm run dev
```

Open <http://localhost:5173>. Vite proxies `/api` to `http://localhost:8173`.

## API quick reference

Start an analysis:

```http
POST /api/analyses
Content-Type: application/json

{"repositoryUrl":"https://github.com/spring-projects/spring-petclinic"}
```

Poll `GET /api/analyses/{analysisId}` until the job is `COMPLETED` or `FAILED`, then ask a question:

```http
POST /api/analyses/{analysisId}/chat
Content-Type: application/json

{"question":"Where does an incoming HTTP request enter the application?","history":[]}
```

## Focused analysis limits

The MVP intentionally analyzes a bounded slice: 50 text files, 64 KiB per file, 512 KiB total source, 1,000 tree nodes, 120,000 summary characters, 8 architecture nodes, and 12 architecture edges. Generated output, dependencies, binaries, lock files, and vendored folders are skipped. Sessions and vectors expire or are replaced as commits change.

## Tests

```powershell
cd backend; mvn clean test
cd ..\frontend; npm test; npm run build
```

Playwright E2E tests require a browser installation:

```powershell
npx playwright install chromium
npm run test:e2e
```

## Repository safety

- `.env`, local overrides, build output, coverage, and test reports are ignored in `.gitignore`.
- Before publishing, inspect `git diff --cached` and `git ls-files` for credentials.
- If a credential is ever committed, revoke it immediately and rotate it; deleting the file is not sufficient.

## License

No license has been declared yet. Add one before distributing RepoAtlas as an open-source package.
