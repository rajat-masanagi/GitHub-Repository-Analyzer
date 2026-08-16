import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, test } from 'vitest'
import { FolderTree } from './FolderTree'

test('expands and collapses repository folders', async () => {
  const user = userEvent.setup()
  render(<FolderTree nodes={[{
    name: 'src', path: 'src', type: 'folder', children: [
      { name: 'App.tsx', path: 'src/App.tsx', type: 'file', children: [] },
    ],
  }]} />)

  expect(screen.getByText('App.tsx')).toBeInTheDocument()
  await user.click(screen.getByRole('button', { name: /src/i }))
  expect(screen.queryByText('App.tsx')).not.toBeInTheDocument()
})
