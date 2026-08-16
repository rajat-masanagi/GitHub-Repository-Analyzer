import { useState, type FormEvent } from 'react'
import { ArrowUp, Bot, ExternalLink, LoaderCircle, MessageSquareText, UserRound } from 'lucide-react'
import ReactMarkdown from 'react-markdown'
import { ApiRequestError, askRepository } from '../api'
import type { ChatMessage } from '../types'

const SUGGESTIONS = [
  'How does data flow through this project?',
  'Where should a new contributor start?',
  'How do I run this repository locally?',
]

export function ChatPanel({ analysisId, repositoryName }: { analysisId: string; repositoryName: string }) {
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [question, setQuestion] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  const submit = async (event?: FormEvent, suggested?: string) => {
    event?.preventDefault()
    const nextQuestion = (suggested ?? question).trim()
    if (!nextQuestion || loading) return

    const history = messages.slice(-4)
    setMessages((current) => [...current, { role: 'user', content: nextQuestion }])
    setQuestion('')
    setError('')
    setLoading(true)
    try {
      const response = await askRepository(analysisId, nextQuestion, history)
      setMessages((current) => [
        ...current,
        { role: 'assistant', content: response.answer, citations: response.citations },
      ])
    } catch (requestError) {
      const message = requestError instanceof ApiRequestError ? requestError.message : 'Chat is temporarily unavailable.'
      setError(message)
    } finally {
      setLoading(false)
    }
  }

  return (
    <section className="chat-section" id="repository-chat">
      <div className="chat-intro">
        <span className="eyebrow light"><MessageSquareText size={14} /> GROUNDED CHAT</span>
        <h2>Keep exploring<br />with a guide.</h2>
        <p>Ask about <strong>{repositoryName}</strong>. Answers are grounded in the indexed files and include the paths used.</p>
        <div className="suggestion-list">
          {SUGGESTIONS.map((suggestion) => (
            <button type="button" key={suggestion} onClick={() => submit(undefined, suggestion)}>
              {suggestion}
            </button>
          ))}
        </div>
      </div>

      <div className="chat-window">
        <div className="chat-messages" aria-live="polite">
          {messages.length === 0 && (
            <div className="chat-empty">
              <Bot size={28} />
              <p>I’ve read the important files. Ask me how this repository works.</p>
            </div>
          )}
          {messages.map((message, index) => (
            <article className={`chat-message ${message.role}`} key={`${message.role}-${index}`}>
              <div className="chat-avatar">{message.role === 'assistant' ? <Bot size={17} /> : <UserRound size={17} />}</div>
              <div className="chat-bubble">
                <ReactMarkdown>{message.content}</ReactMarkdown>
                {message.citations && message.citations.length > 0 && (
                  <div className="citation-list">
                    {message.citations.map((citation) => (
                      <a href={citation.url} key={citation.path} target="_blank" rel="noreferrer">
                        {citation.path}<ExternalLink size={11} />
                      </a>
                    ))}
                  </div>
                )}
              </div>
            </article>
          ))}
          {loading && (
            <div className="chat-thinking"><LoaderCircle className="spin" size={17} /> Searching repository evidence…</div>
          )}
          {error && <div className="chat-error" role="alert">{error}</div>}
        </div>
        <form className="chat-form" onSubmit={(event) => submit(event)}>
          <label htmlFor="chat-question" className="sr-only">Ask about the repository</label>
          <textarea
            id="chat-question"
            value={question}
            onChange={(event) => setQuestion(event.target.value)}
            placeholder="Ask about a feature, file, or flow…"
            maxLength={2000}
            rows={2}
            onKeyDown={(event) => {
              if (event.key === 'Enter' && !event.shiftKey) {
                event.preventDefault()
                void submit()
              }
            }}
          />
          <button type="submit" disabled={!question.trim() || loading} aria-label="Send question"><ArrowUp size={18} /></button>
        </form>
      </div>
    </section>
  )
}
