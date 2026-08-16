import { useMemo } from 'react'
import { Background, Controls, MarkerType, ReactFlow, type Edge, type Node } from '@xyflow/react'

type Architecture = {
  nodes: import('../types').ArchitectureNode[]
  edges: import('../types').ArchitectureEdge[]
}

export function ArchitectureGraph({ architecture }: { architecture: Architecture }) {
  const nodes = useMemo<Node[]>(
    () =>
      architecture.nodes.map((node, index) => ({
        id: node.id,
        position: { x: (index % 3) * 250, y: Math.floor(index / 3) * 145 },
        data: { label: <div><strong>{node.label}</strong><span>{node.type}</span></div> },
        style: {
          width: 190,
          border: '1px solid #bfd0c7',
          borderRadius: 14,
          background: '#fffdf8',
          color: '#183334',
          boxShadow: '0 8px 22px rgba(24, 51, 52, .08)',
          fontSize: 13,
          padding: 12,
        },
      })),
    [architecture.nodes],
  )

  const edges = useMemo<Edge[]>(
    () =>
      architecture.edges.map((edge, index) => ({
        id: `${edge.source}-${edge.target}-${index}`,
        source: edge.source,
        target: edge.target,
        label: edge.label,
        markerEnd: { type: MarkerType.ArrowClosed, color: '#577572' },
        style: { stroke: '#577572', strokeWidth: 1.5 },
        labelStyle: { fill: '#365653', fontSize: 10 },
      })),
    [architecture.edges],
  )

  if (nodes.length === 0) {
    return <div className="empty-visual">There was not enough evidence to create a useful architecture map.</div>
  }

  return (
    <div className="architecture-canvas" aria-label="AI-inferred repository architecture">
      <ReactFlow nodes={nodes} edges={edges} fitView fitViewOptions={{ padding: 0.25 }} minZoom={0.35} maxZoom={1.5}>
        <Background color="#dbe4de" gap={22} size={1} />
        <Controls showInteractive={false} />
      </ReactFlow>
    </div>
  )
}
