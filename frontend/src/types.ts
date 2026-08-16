export type JobStatus = 'QUEUED' | 'FETCHING' | 'INDEXING' | 'SUMMARIZING' | 'COMPLETED' | 'FAILED'

export interface ApiError {
  code: string
  message: string
  timestamp?: string
}

export interface RepositorySummary {
  owner: string
  name: string
  fullName: string
  description: string
  repositoryUrl: string
  defaultBranch: string
  commitSha: string
  stars: number
  forks: number
  openIssues: number
  license: string
  updatedAt: string
}

export interface SourcedItem {
  sources: string[]
}

export interface Feature extends SourcedItem {
  title: string
  description: string
}

export interface FolderInsight {
  path: string
  explanation: string
}

export interface Technology extends SourcedItem {
  name: string
  purpose: string
}

export interface EntryPoint {
  path: string
  explanation: string
}

export interface TreeNode {
  name: string
  path: string
  type: 'folder' | 'file'
  children: TreeNode[]
}

export interface LanguageStat {
  name: string
  bytes: number
  percentage: number
}

export interface ArchitectureNode extends SourcedItem {
  id: string
  label: string
  type: string
  description: string
}

export interface ArchitectureEdge {
  source: string
  target: string
  label: string
}

export interface AnalysisResult {
  repository: RepositorySummary
  overview: string
  features: Feature[]
  importantFolders: FolderInsight[]
  technologies: Technology[]
  entryPoints: EntryPoint[]
  setupSteps: string[]
  tree: TreeNode[]
  languages: LanguageStat[]
  architecture: { nodes: ArchitectureNode[]; edges: ArchitectureEdge[] }
  metrics: {
    filesAnalyzed: number
    filesSkipped: number
    bytesAnalyzed: number
    skippedByReason: Record<string, number>
  }
  limitations: string[]
  evidencePaths: string[]
  analyzedAt: string
}

export interface AnalysisJob {
  analysisId: string
  status: JobStatus
  progress: number
  message: string
  result: AnalysisResult | null
  error: ApiError | null
}

export interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  citations?: Citation[]
}

export interface Citation {
  path: string
  url: string
}
