import React from 'react'
import { ThemeSpec } from '../themes'

export const CinemaCard: React.FC<{
  theme: ThemeSpec
  children: React.ReactNode
  style?: React.CSSProperties
}> = ({ theme, children, style }) => (
  <div
    style={{
      borderRadius: 18,
      padding: 16,
      background: theme.surface,
      border: `1px solid ${theme.border}`,
      backdropFilter: 'blur(18px)',
      boxShadow: theme.isLight ? '0 10px 30px rgba(20, 17, 29, 0.08)' : 'none',
      ...style,
    }}
  >
    {children}
  </div>
)

export const SparklineSvg: React.FC<{
  points: number[]
  color: string
  maxScale?: number
}> = ({ points, color, maxScale = 100 }) => {
  const data = points.length >= 2 ? points : [0, 0]
  const scale = Math.max(maxScale, ...data, 1)
  const w = 240
  const h = 44
  const step = w / Math.max(1, data.length - 1)
  const coords = data.map((v, i) => {
    const x = i * step
    const y = h - (Math.max(0, v) / scale) * (h - 6) - 3
    return `${x.toFixed(1)},${y.toFixed(1)}`
  })
  const line = `M ${coords.join(' L ')}`
  const fill = `${line} L ${w},${h} L 0,${h} Z`
  const gradId = `g-${color.replace('#', '')}`

  return (
    <svg viewBox={`0 0 ${w} ${h}`} style={{ width: '100%', height: 40, display: 'block' }} preserveAspectRatio="none">
      <defs>
        <linearGradient id={gradId} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor={color} stopOpacity="0.32" />
          <stop offset="100%" stopColor={color} stopOpacity="0" />
        </linearGradient>
      </defs>
      <path d={fill} fill={`url(#${gradId})`} />
      <path d={line} fill="none" stroke={color} strokeWidth="2" strokeLinecap="round" />
    </svg>
  )
}

export const RingGaugeSvg: React.FC<{
  percent: number
  centerText: string
  centerUnit?: string
  label: string
  subtitle?: string
  color: string
  theme: ThemeSpec
  size?: number
  showPaceTick?: boolean
}> = ({ percent, centerText, centerUnit = '', label, subtitle = '', color, theme, size = 106, showPaceTick = false }) => {
  const stroke = 8
  const r = (size - stroke) / 2
  const c = 2 * Math.PI * r
  const clamped = Math.max(0, Math.min(100, percent))
  const offset = c * (1 - clamped / 100)

  return (
    <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6 }}>
      <div style={{ position: 'relative', width: size, height: size, display: 'grid', placeItems: 'center' }}>
        <svg width={size} height={size} style={{ transform: 'rotate(-90deg)' }}>
          <circle
            cx={size / 2}
            cy={size / 2}
            r={r}
            fill="none"
            stroke={theme.isLight ? 'rgba(20,17,29,0.12)' : 'rgba(255,255,255,0.1)'}
            strokeWidth={stroke}
          />
          <circle
            cx={size / 2}
            cy={size / 2}
            r={r}
            fill="none"
            stroke={color}
            strokeWidth={stroke}
            strokeDasharray={c}
            strokeDashoffset={offset}
            strokeLinecap="round"
          />
          {showPaceTick && (
            <line
              x1={size / 2}
              y1={2}
              x2={size / 2}
              y2={14}
              stroke={theme.text}
              strokeWidth={2}
              transform={`rotate(165 ${size / 2} ${size / 2})`}
            />
          )}
        </svg>
        <div style={{ position: 'absolute', display: 'flex', alignItems: 'baseline', gap: 2 }}>
          <span style={{ fontSize: 22, fontWeight: 400, color: theme.text }}>{centerText}</span>
          {centerUnit && <span style={{ fontSize: 12, color: theme.muted }}>{centerUnit}</span>}
        </div>
      </div>
      <div style={{ fontSize: 12, fontWeight: 700, color }}>{label}</div>
      {subtitle && <div style={{ fontSize: 11, color: theme.muted }}>{subtitle}</div>}
    </div>
  )
}

export const AnalogClockSvg: React.FC<{ theme: ThemeSpec; now: Date }> = ({ theme, now }) => {
  const sec = now.getSeconds()
  const min = now.getMinutes() + sec / 60
  const hr = (now.getHours() % 12) + min / 60
  const size = 230
  const c = size / 2

  return (
    <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`}>
      <circle cx={c} cy={c} r={104} fill={theme.surface} stroke={theme.border} strokeWidth="2" />
      {Array.from({ length: 60 }).map((_, i) => {
        const major = i % 5 === 0
        const ang = (i * 6 - 90) * (Math.PI / 180)
        const r1 = major ? 84 : 92
        const r2 = 98
        return (
          <line
            key={i}
            x1={c + Math.cos(ang) * r1}
            y1={c + Math.sin(ang) * r1}
            x2={c + Math.cos(ang) * r2}
            y2={c + Math.sin(ang) * r2}
            stroke={major ? theme.text : theme.muted}
            strokeOpacity={major ? 0.85 : 0.35}
            strokeWidth={major ? 2.4 : 1}
            strokeLinecap="round"
          />
        )
      })}
      <line
        x1={c}
        y1={c}
        x2={c + Math.cos((hr * 30 - 90) * (Math.PI / 180)) * 52}
        y2={c + Math.sin((hr * 30 - 90) * (Math.PI / 180)) * 52}
        stroke={theme.text}
        strokeWidth="5"
        strokeLinecap="round"
      />
      <line
        x1={c}
        y1={c}
        x2={c + Math.cos((min * 6 - 90) * (Math.PI / 180)) * 78}
        y2={c + Math.sin((min * 6 - 90) * (Math.PI / 180)) * 78}
        stroke={theme.text}
        strokeWidth="3.2"
        strokeLinecap="round"
      />
      <line
        x1={c}
        y1={c}
        x2={c + Math.cos((sec * 6 - 90) * (Math.PI / 180)) * 88}
        y2={c + Math.sin((sec * 6 - 90) * (Math.PI / 180)) * 88}
        stroke="#D946EF"
        strokeWidth="1.8"
        strokeLinecap="round"
      />
      <circle cx={c} cy={c} r="5" fill="#D946EF" />
    </svg>
  )
}
