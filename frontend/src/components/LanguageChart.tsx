import { Cell, Pie, PieChart, ResponsiveContainer, Tooltip } from 'recharts'
import type { LanguageStat } from '../types'

const COLORS = ['#ff7657', '#92d7b5', '#f2c14e', '#6689d5', '#b185db', '#e891b2', '#84c7d0', '#9eaa73']

export function LanguageChart({ languages }: { languages: LanguageStat[] }) {
  const visible = languages.slice(0, 8)
  const lead = visible[0]

  if (visible.length === 0) {
    return <div className="empty-visual">GitHub did not report language statistics.</div>
  }

  return (
    <div className="language-layout">
      <div className="chart-wrap">
        <ResponsiveContainer width="100%" height={245}>
          <PieChart>
            <Pie data={visible} dataKey="bytes" nameKey="name" innerRadius={65} outerRadius={94} paddingAngle={2} stroke="none">
              {visible.map((language, index) => (
                <Cell key={language.name} fill={COLORS[index % COLORS.length]} />
              ))}
            </Pie>
            <Tooltip
              formatter={(_value, _name, item) => [`${item.payload.percentage.toFixed(1)}%`, item.payload.name]}
              contentStyle={{ borderRadius: 12, border: '1px solid #d6ded8', boxShadow: '0 10px 30px rgba(23, 45, 43, .12)' }}
            />
          </PieChart>
        </ResponsiveContainer>
        {lead && (
          <div className="chart-center">
            <strong>{lead.percentage.toFixed(0)}%</strong>
            <span>{lead.name}</span>
          </div>
        )}
      </div>
      <div className="language-legend">
        {visible.map((language, index) => (
          <div className="legend-row" key={language.name}>
            <span className="legend-dot" style={{ backgroundColor: COLORS[index % COLORS.length] }} />
            <span>{language.name}</span>
            <strong>{language.percentage.toFixed(1)}%</strong>
          </div>
        ))}
      </div>
    </div>
  )
}
