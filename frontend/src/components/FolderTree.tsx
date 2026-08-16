import { useState } from 'react'
import { ChevronRight, FileCode2, Folder, FolderOpen } from 'lucide-react'
import type { TreeNode } from '../types'

function Branch({ node, depth }: { node: TreeNode; depth: number }) {
  const isFolder = node.type === 'folder'
  const [open, setOpen] = useState(depth < 1)
  const hasChildren = isFolder && node.children.length > 0

  return (
    <li>
      <button
        type="button"
        className="tree-row"
        style={{ paddingLeft: `${depth * 18 + 8}px` }}
        onClick={() => hasChildren && setOpen((value) => !value)}
        aria-expanded={hasChildren ? open : undefined}
        title={node.path}
      >
        <ChevronRight className={`tree-chevron ${open ? 'is-open' : ''} ${hasChildren ? '' : 'is-hidden'}`} size={14} />
        {isFolder ? (
          open ? <FolderOpen size={16} className="tree-folder" /> : <Folder size={16} className="tree-folder" />
        ) : (
          <FileCode2 size={15} className="tree-file" />
        )}
        <span>{node.name}</span>
      </button>
      {hasChildren && open && (
        <ul>
          {node.children.map((child) => (
            <Branch key={child.path} node={child} depth={depth + 1} />
          ))}
        </ul>
      )}
    </li>
  )
}

export function FolderTree({ nodes }: { nodes: TreeNode[] }) {
  if (nodes.length === 0) {
    return <div className="empty-visual">No displayable tree entries were found.</div>
  }

  return (
    <div className="tree-shell" aria-label="Repository folder tree">
      <ul>
        {nodes.map((node) => (
          <Branch key={node.path} node={node} depth={0} />
        ))}
      </ul>
    </div>
  )
}
