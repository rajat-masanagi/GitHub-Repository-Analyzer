import { render, screen } from '@testing-library/react'
import { expect, test } from 'vitest'
import App from './App'

test('renders the repository URL entry point', () => {
  render(<App />)
  expect(screen.getByRole('heading', { name: /from repository/i })).toBeInTheDocument()
  expect(screen.getByLabelText('GitHub repository URL')).toBeRequired()
  expect(screen.getByRole('button', { name: /map this repo/i })).toBeInTheDocument()
})
