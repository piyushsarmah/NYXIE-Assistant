import React, { useEffect, useRef, useState } from 'react'
import {
  Activity,
  Calendar,
  CheckSquare,
  Clock,
  Cloud,
  Code2,
  FolderOpen,
  Globe,
  Headphones,
  Home,
  Lock,
  MessageSquare,
  Moon,
  Music,
  Palette,
  Pause,
  Play,
  QrCode,
  RefreshCw,
  RotateCcw,
  Scissors,
  Search,
  Send,
  Settings,
  Shield,
  SkipBack,
  SkipForward,
  Sparkles,
  Sun,
  Terminal,
  User,
  Volume2,
  VolumeX,
} from 'lucide-react'
import { AnalogClockSvg, CinemaCard, RingGaugeSvg, SparklineSvg } from './components/Widgets'
import { THEMES, ThemeSpec } from './themes'
import { CodingData, DeviceItem, NotificationItem, PairingPayload, RuleItem, TelemetryData, TodoItem, UserProfile, AgentSettings, AiChatMsg } from './types'

const PAGES = [
  'Overview',
  'Gauges & Deck',
  'Control Deck',
  'AI Quotas',
  'Focus & Sessions',
  'Studio & On Air',
  'Tasks & Alerts',
  'Environment',
  'Phone Pairing & Security',
  'Profile & Social',
  'Settings',
  'AI Assistant',
]

function getTimeGreeting(name: string, now: Date): string {
  const h = now.getHours()
  const part = h >= 5 && h < 12 ? 'Good Morning' : h < 17 ? 'Good Afternoon' : h < 21 ? 'Good Evening' : 'Good Night'
  return `${part}, ${name?.trim() || 'Owner'}`
}

export function App() {
  const [theme, setTheme] = useState<ThemeSpec>(() => {
    const saved = localStorage.getItem('nyxie_win_theme')
    return THEMES.find((t) => t.id === saved) || THEMES[0]
  })
  const [page, setPage] = useState(0)
  const [now, setNow] = useState(() => new Date())
  const [connected, setConnected] = useState(false)
  const [pcName, setPcName] = useState('LAPTOP')
  const [telemetry, setTelemetry] = useState<TelemetryData | null>(null)
  const [coding, setCoding] = useState<CodingData | null>(null)
  const [todos, setTodos] = useState<TodoItem[]>([])
  const [notifications, setNotifications] = useState<NotificationItem[]>([])
  const [rules, setRules] = useState<RuleItem[]>([])
  const [pairing, setPairing] = useState<PairingPayload | null>(null)
  const [devices, setDevices] = useState<DeviceItem[]>([])
  const [token, setToken] = useState('')
  const [volSlider, setVolSlider] = useState(50)
  const [focusSec, setFocusSec] = useState(25 * 60)
  const [focusRunning, setFocusRunning] = useState(false)
  const [onAir, setOnAir] = useState(false)
  const [newTodo, setNewTodo] = useState('')
  const [toast, setToast] = useState<string | null>(null)
  const [profile, setProfile] = useState<UserProfile>({
    name: 'Owner',
    avatar_b64: '',
    age: '',
    height: '',
    weight: '',
    bio: '',
    instagram: '',
    twitter: '',
    facebook: '',
    youtube: '',
  })
  const [agentSettings, setAgentSettings] = useState<AgentSettings | null>(null)
  const [googleQuery, setGoogleQuery] = useState('')
  const [aiMessages, setAiMessages] = useState<AiChatMsg[]>([])
  const [aiPrompt, setAiPrompt] = useState('')
  const [aiProvider, setAiProvider] = useState('offline')
  const [aiModel, setAiModel] = useState('nyxie-offline')
  const [ollamaModels, setOllamaModels] = useState<string[]>([])
  const [bottomTab, setBottomTab] = useState<'home' | 'search' | 'todo' | 'profile'>('home')
  const [searchEngine, setSearchEngine] = useState('google')
  const [todoDate, setTodoDate] = useState(() => new Date().toISOString().slice(0, 10))
  const [todoIcon, setTodoIcon] = useState('task')
  const [todoColor, setTodoColor] = useState('violet')
  const wsRef = useRef<WebSocket | null>(null)

  useEffect(() => {
    const t = setInterval(() => setNow(new Date()), 1000)
    return () => clearInterval(t)
  }, [])

  useEffect(() => {
    if (!focusRunning) return
    const t = setInterval(() => {
      setFocusSec((s) => (s > 0 ? s - 1 : 0))
    }, 1000)
    return () => clearInterval(t)
  }, [focusRunning])

  const loadDevices = async (tok: string) => {
    try {
      const r = await fetch(`/api/devices?token=${encodeURIComponent(tok)}`)
      if (r.ok) {
        const d = await r.json()
        setDevices(d.devices || [])
      }
    } catch {
      // ignore
    }
  }

  useEffect(() => {
    let closed = false
    async function init() {
      try {
        const bootRes = await fetch('/api/local-bootstrap')
        if (!bootRes.ok) return
        const boot = await bootRes.json()
        if (closed) return
        setToken(boot.token)
        setPcName(boot.pc_name || 'LAPTOP')
        setPairing(boot.pairing)
        if (boot.profile) setProfile(boot.profile)
        if (boot.settings) {
          setAgentSettings(boot.settings)
          if (boot.settings.ai_provider) setAiProvider(boot.settings.ai_provider)
          if (boot.settings.ai_model) setAiModel(boot.settings.ai_model)
        }
        if (boot.ai_messages) setAiMessages(boot.ai_messages)
        loadDevices(boot.token)

        const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
        const ws = new WebSocket(
          `${proto}//${window.location.host}/ws/control?token=${encodeURIComponent(boot.token)}&device_id=${encodeURIComponent(boot.device_id)}`
        )
        wsRef.current = ws
        ws.onopen = () => setConnected(true)
        ws.onclose = () => setConnected(false)
        ws.onmessage = (ev) => {
          const msg = JSON.parse(ev.data)
          if (msg.type === 'hello' || msg.type === 'dashboard.state') {
            if (msg.telemetry) {
              setTelemetry(msg.telemetry)
              if (typeof msg.telemetry.media?.volume === 'number') setVolSlider(msg.telemetry.media.volume)
            }
            if (msg.coding) setCoding(msg.coding)
            if (msg.todos) setTodos(msg.todos)
            if (msg.notifications) setNotifications(msg.notifications)
            if (msg.rules) setRules(msg.rules)
            if (msg.profile) setProfile(msg.profile)
            if (msg.settings) setAgentSettings(msg.settings)
          } else if (msg.type === 'profile.update') {
            if (msg.profile) setProfile(msg.profile)
          } else if (msg.type === 'settings.update') {
            if (msg.settings) setAgentSettings(msg.settings)
          } else if (msg.type === 'ai.reply') {
            if (msg.messages) setAiMessages(msg.messages)
          } else if (msg.type === 'ai.models') {
            setOllamaModels(msg.ollama?.models || [])
          } else if (msg.type === 'todos.update') {
            setTodos(msg.todos || [])
          } else if (msg.type === 'notifications.update') {
            setNotifications(msg.notifications || [])
          } else if (msg.type === 'rules.update') {
            setRules(msg.rules || [])
          } else if (msg.type === 'ack') {
            setToast(msg.ok ? `Executed ${msg.action || 'command'}` : msg.error)
          }
        }
      } catch {
        setConnected(false)
      }
    }
    init()
    return () => {
      closed = true
      wsRef.current?.close()
    }
  }, [])

  useEffect(() => {
    if (!toast) return
    const t = setTimeout(() => setToast(null), 2600)
    return () => clearTimeout(t)
  }, [toast])

  const sendMsg = (obj: Record<string, unknown>) => {
    wsRef.current?.send(JSON.stringify(obj))
  }

  const sendDeck = (action: string, params: Record<string, unknown> = {}) => {
    sendMsg({ type: 'deck.action', id: `w-${Date.now()}`, action, params })
  }

  const pickTheme = (t: ThemeSpec) => {
    setTheme(t)
    localStorage.setItem('nyxie_win_theme', t.id)
  }

  const hhmm = now.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false })
  const secs = String(now.getSeconds()).padStart(2, '0')
  const dateStr = now.toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' })

  const deckButtons = [
    { label: 'Terminal', action: 'app.terminal', tint: theme.muted, icon: <Terminal size={22} /> },
    { label: 'VS Code', action: 'app.vscode', tint: '#3B82F6', icon: <Code2 size={22} /> },
    { label: 'Browser', action: 'app.browser', tint: '#38BDF8', icon: <Globe size={22} /> },
    { label: 'Files', action: 'app.files', tint: theme.amber, icon: <FolderOpen size={22} /> },
    { label: 'Spotify', action: 'app.spotify', tint: '#22C55E', icon: <Headphones size={22} /> },
    { label: 'Discord', action: 'app.discord', tint: '#6366F1', icon: <MessageSquare size={22} /> },
    { label: 'Snip', action: 'app.snip', tint: theme.teal, icon: <Scissors size={22} /> },
    { label: 'Task Manager', action: 'app.taskmgr', tint: '#10B981', icon: <Activity size={22} /> },
    { label: 'Mute', action: 'system.mute', tint: '#D97706', icon: <VolumeX size={22} /> },
    { label: 'Screen Off', action: 'system.screen_off', tint: '#8B5CF6', icon: <Moon size={22} /> },
    { label: 'Lock', action: 'system.lock', tint: '#EF4444', icon: <Lock size={22} /> },
    { label: 'Settings', action: 'app.settings', tint: '#64748B', icon: <Settings size={22} /> },
  ]

  const claude = coding?.tools.find((t) => t.id === 'claude')
  const codex = coding?.tools.find((t) => t.id === 'codex')

  return (
    <div
      style={{
        height: '100vh',
        width: '100vw',
        background: `radial-gradient(circle at 60% 25%, ${theme.bgGlow}, ${theme.bg} 72%)`,
        color: theme.text,
        display: 'flex',
        flexDirection: 'column',
        padding: '14px 22px 10px',
      }}
    >
      {/* Top Bar */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 12, color: theme.muted }}>
          <img src="/nyxie-icon.png" alt="NYXIE" style={{ width: 24, height: 24, borderRadius: 6 }} />
          <span
            style={{
              width: 9,
              height: 9,
              borderRadius: '50%',
              background: connected ? '#22C55E' : '#EF4444',
              display: 'inline-block',
            }}
          />
          <strong style={{ color: theme.text }}>{getTimeGreeting(profile.name, now)}</strong>
          <span>· {pcName} · {PAGES[page]}</span>
          {claude && <span>· Claude {claude.session_5h_pct}%</span>}
          {codex && <span>· Codex {codex.session_5h_pct}%</span>}
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <button
            onClick={() => setBottomTab('profile')}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 6,
              padding: '4px 10px',
              borderRadius: 999,
              border: `1px solid ${theme.border}`,
              background: theme.surface,
              color: theme.text,
              fontSize: 12,
              cursor: 'pointer',
            }}
          >
            {profile.avatar_b64 ? (
              <img src={`data:image/jpeg;base64,${profile.avatar_b64}`} alt="Avatar" style={{ width: 18, height: 18, borderRadius: '50%', objectFit: 'cover' }} />
            ) : (
              <span style={{ width: 18, height: 18, borderRadius: '50%', background: theme.secondary, color: theme.bg, display: 'grid', placeItems: 'center', fontSize: 10, fontWeight: 700 }}>
                {(profile.name || 'O')[0].toUpperCase()}
              </span>
            )}
            Profile
          </button>
          <button
            onClick={() => {
              setBottomTab('home')
              setPage(10)
            }}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 5,
              padding: '6px 10px',
              borderRadius: 10,
              border: `1px solid ${theme.border}`,
              background: theme.surface,
              color: theme.text,
              fontSize: 12,
              cursor: 'pointer',
            }}
          >
            <Settings size={14} />
          </button>
          <button
            onClick={() => {
              sendMsg({ type: 'ai.models' })
              setBottomTab('search')
            }}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 5,
              padding: '6px 10px',
              borderRadius: 10,
              border: `1px solid ${theme.border}`,
              background: theme.surface,
              color: theme.secondary,
              fontSize: 12,
              fontWeight: 600,
              cursor: 'pointer',
            }}
          >
            <Sparkles size={14} /> AI Chat
          </button>
          <button
            onClick={() =>
              pickTheme(theme.id === 'cinematic_light' ? THEMES[0] : THEMES[1])
            }
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 6,
              padding: '6px 11px',
              borderRadius: 999,
              border: `1px solid ${theme.border}`,
              background: theme.surface,
              color: theme.text,
              fontSize: 12,
              cursor: 'pointer',
            }}
          >
            {theme.isLight ? <Moon size={14} /> : <Sun size={14} />}
            {theme.isLight ? 'Cinema Dark' : 'Cinematic Light'}
          </button>

          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
            <Palette size={14} color={theme.secondary} />
            <select
              value={theme.id}
              onChange={(e) => {
                const found = THEMES.find((t) => t.id === e.target.value)
                if (found) pickTheme(found)
              }}
              style={{
                padding: '6px 10px',
                borderRadius: 10,
                border: `1px solid ${theme.border}`,
                background: theme.surfaceElevated,
                color: theme.text,
                fontSize: 12,
                outline: 'none',
              }}
            >
              {THEMES.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
            </select>
          </div>

          <button
            onClick={() => setPage(8)}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 6,
              padding: '6px 11px',
              borderRadius: 10,
              border: `1px solid ${theme.border}`,
              background: theme.surface,
              color: theme.text,
              fontSize: 12,
              cursor: 'pointer',
            }}
          >
            <QrCode size={14} /> Pair Phone
          </button>
        </div>
      </div>

      {/* Main Content */}
      <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', paddingRight: 4 }}>
        {bottomTab === 'search' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14, height: '100%' }}>
            <CinemaCard theme={theme}>
              <div style={{ fontSize: 12, fontWeight: 700, color: theme.secondary, marginBottom: 8 }}>SEARCH ENGINES & AI PORTALS</div>
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginBottom: 10 }}>
                {[
                  ['google', 'Google'],
                  ['chatgpt', 'ChatGPT'],
                  ['claude', 'Claude'],
                  ['gemini', 'Gemini'],
                  ['perplexity', 'Perplexity'],
                  ['youtube', 'YouTube'],
                  ['github', 'GitHub'],
                  ['duckduckgo', 'DuckDuckGo'],
                ].map(([id, label]) => (
                  <button
                    key={id}
                    onClick={() => setSearchEngine(id)}
                    style={{
                      padding: '6px 12px',
                      borderRadius: 999,
                      border: `1px solid ${searchEngine === id ? theme.secondary : theme.border}`,
                      background: searchEngine === id ? `${theme.secondary}28` : theme.surfaceElevated,
                      color: theme.text,
                      fontSize: 12,
                      cursor: 'pointer',
                    }}
                  >
                    {label}
                  </button>
                ))}
              </div>
              <form
                onSubmit={(e) => {
                  e.preventDefault()
                  if (googleQuery.trim()) {
                    sendDeck('browser.search', { query: googleQuery.trim(), engine: searchEngine })
                    setGoogleQuery('')
                  }
                }}
                style={{ display: 'flex', gap: 8 }}
              >
                <input
                  value={googleQuery}
                  onChange={(e) => setGoogleQuery(e.target.value)}
                  placeholder={`Search ${searchEngine}...`}
                  style={{ flex: 1, padding: '10px 12px', borderRadius: 12, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                />
                <button type="submit" style={{ padding: '0 18px', borderRadius: 12, border: 'none', background: theme.primary, color: theme.bg, fontWeight: 700, cursor: 'pointer' }}>
                  Search
                </button>
              </form>
            </CinemaCard>

            <CinemaCard theme={theme} style={{ flex: 1, display: 'flex', flexDirection: 'column', minHeight: 280 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
                <strong style={{ fontSize: 13 }}>AI Chat & Offline Extensions</strong>
                <div style={{ display: 'flex', gap: 8 }}>
                  <select
                    value={aiProvider}
                    onChange={(e) => {
                      const p = e.target.value
                      setAiProvider(p)
                      if (p === 'offline') setAiModel('nyxie-offline')
                      else if (p === 'ollama') setAiModel(ollamaModels[0] || 'llama3.2')
                      else if (p === 'openai') setAiModel('gpt-4o-mini')
                      else if (p === 'gemini') setAiModel('gemini-2.5-flash')
                      else if (p === 'claude') setAiModel('claude-3-7-sonnet-latest')
                    }}
                    style={{ padding: '6px 10px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text, fontSize: 12 }}
                  >
                    <option value="offline">NYXIE Offline</option>
                    <option value="ollama">Ollama (Offline LLM)</option>
                    <option value="openai">ChatGPT</option>
                    <option value="gemini">Gemini</option>
                    <option value="claude">Claude</option>
                  </select>
                  <button onClick={() => sendMsg({ type: 'ai.clear' })} style={{ padding: '6px 10px', borderRadius: 10, border: `1px solid ${theme.border}`, background: 'transparent', color: theme.muted, fontSize: 12, cursor: 'pointer' }}>
                    Clear
                  </button>
                </div>
              </div>
              <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 8 }}>
                {aiMessages.map((m) => (
                  <div key={m.id} style={{ alignSelf: m.role === 'user' ? 'flex-end' : 'flex-start', maxWidth: '78%', padding: '9px 13px', borderRadius: 12, background: m.role === 'user' ? `${theme.secondary}33` : theme.surfaceElevated, border: `1px solid ${theme.border}`, fontSize: 13, whiteSpace: 'pre-wrap' }}>
                    <div style={{ fontSize: 10, color: theme.muted }}>{m.role === 'user' ? profile.name : m.provider.toUpperCase()}</div>
                    {m.content}
                  </div>
                ))}
              </div>
              <form
                onSubmit={(e) => {
                  e.preventDefault()
                  if (!aiPrompt.trim()) return
                  sendMsg({ type: 'ai.chat', text: aiPrompt.trim(), provider: aiProvider, model: aiModel })
                  setAiPrompt('')
                }}
                style={{ display: 'flex', gap: 8, marginTop: 10 }}
              >
                <input value={aiPrompt} onChange={(e) => setAiPrompt(e.target.value)} placeholder={`Message ${aiProvider}...`} style={{ flex: 1, padding: '9px 12px', borderRadius: 12, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }} />
                <button type="submit" style={{ padding: '0 16px', borderRadius: 12, border: 'none', background: theme.primary, color: theme.bg, fontWeight: 700, cursor: 'pointer' }}>Send</button>
              </form>
            </CinemaCard>
          </div>
        )}

        {bottomTab === 'todo' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <CinemaCard theme={theme}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  <Calendar size={18} color={theme.secondary} />
                  <strong>To-Do Calendar</strong>
                  <input
                    type="date"
                    value={todoDate}
                    onChange={(e) => setTodoDate(e.target.value)}
                    style={{ padding: '6px 10px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                  />
                  <span style={{ fontSize: 12, color: theme.muted }}>Undone tasks automatically pile up to today</span>
                </div>
                <div style={{ display: 'flex', gap: 8 }}>
                  <button onClick={() => sendMsg({ type: 'todo.reset', mode: 'completed', due_date: todoDate })} style={{ padding: '6px 10px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text, fontSize: 12, cursor: 'pointer' }}>
                    Clear Done
                  </button>
                  <button onClick={() => sendMsg({ type: 'todo.reset', mode: 'day', due_date: todoDate })} style={{ padding: '6px 10px', borderRadius: 10, border: '1px solid #EF444466', background: '#EF444422', color: '#FCA5A5', fontSize: 12, cursor: 'pointer', display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                    <RotateCcw size={13} /> Reset Day
                  </button>
                </div>
              </div>

              <div style={{ display: 'flex', gap: 8, marginTop: 12, flexWrap: 'wrap' }}>
                <select value={todoIcon} onChange={(e) => setTodoIcon(e.target.value)} style={{ padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}>
                  {['task', 'code', 'work', 'fitness', 'study', 'shopping', 'call', 'star', 'rocket', 'bolt'].map((ic) => (
                    <option key={ic} value={ic}>{ic}</option>
                  ))}
                </select>
                <select value={todoColor} onChange={(e) => setTodoColor(e.target.value)} style={{ padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}>
                  {['violet', 'teal', 'amber', 'coral', 'emerald', 'rose'].map((c) => (
                    <option key={c} value={c}>{c}</option>
                  ))}
                </select>
                <input
                  value={newTodo}
                  onChange={(e) => setNewTodo(e.target.value)}
                  placeholder={`Add task for ${todoDate}...`}
                  style={{ flex: 1, minWidth: 200, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                />
                <button
                  onClick={() => {
                    if (newTodo.trim()) {
                      sendMsg({ type: 'todo.add', title: newTodo.trim(), due_date: todoDate, icon: todoIcon, color_theme: todoColor })
                      setNewTodo('')
                    }
                  }}
                  style={{ padding: '8px 16px', borderRadius: 10, border: 'none', background: theme.primary, color: theme.bg, fontWeight: 700, cursor: 'pointer' }}
                >
                  Add Task
                </button>
              </div>
            </CinemaCard>

            <CinemaCard theme={theme}>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                {todos
                  .filter((t) => (t.due_date || todoDate) === todoDate)
                  .map((t) => (
                    <div
                      key={t.id}
                      style={{
                        padding: '10px 14px',
                        borderRadius: 12,
                        border: `1px solid ${t.done ? theme.border : `${theme.secondary}66`}`,
                        background: theme.surfaceElevated,
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                      }}
                    >
                      <label style={{ display: 'flex', alignItems: 'center', gap: 10, cursor: 'pointer', flex: 1 }}>
                        <input type="checkbox" checked={t.done} onChange={() => sendMsg({ type: 'todo.toggle', todo_id: t.id })} />
                        <span style={{ fontSize: 11, color: theme.secondary, textTransform: 'uppercase' }}>[{t.icon || 'task'}]</span>
                        <span style={{ textDecoration: t.done ? 'line-through' : 'none', opacity: t.done ? 0.55 : 1 }}>
                          {t.title}
                        </span>
                        {t.carried_from && !t.done && (
                          <span style={{ fontSize: 10, color: theme.amber }}>piled from {t.carried_from}</span>
                        )}
                      </label>
                      <button onClick={() => sendMsg({ type: 'todo.delete', todo_id: t.id })} style={{ background: 'none', border: 'none', color: theme.muted, cursor: 'pointer' }}>
                        ✕
                      </button>
                    </div>
                  ))}
              </div>
            </CinemaCard>
          </div>
        )}

        {bottomTab === 'profile' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14 }}>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 13, fontWeight: 700, color: theme.secondary, marginBottom: 10 }}>PROFILE & SOCIAL HANDLES</div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginBottom: 12 }}>
                  {profile.avatar_b64 ? (
                    <img src={`data:image/jpeg;base64,${profile.avatar_b64}`} alt="Profile" style={{ width: 64, height: 64, borderRadius: '50%', objectFit: 'cover' }} />
                  ) : (
                    <div style={{ width: 64, height: 64, borderRadius: '50%', background: `${theme.secondary}33`, display: 'grid', placeItems: 'center', fontSize: 22, fontWeight: 700 }}>
                      {(profile.name || 'O')[0].toUpperCase()}
                    </div>
                  )}
                  <label style={{ padding: '6px 12px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, fontSize: 12, cursor: 'pointer' }}>
                    Change Photo
                    <input
                      type="file"
                      accept="image/*"
                      style={{ display: 'none' }}
                      onChange={(e) => {
                        const file = e.target.files?.[0]
                        if (!file) return
                        const reader = new FileReader()
                        reader.onload = () => {
                          const img = new Image()
                          img.onload = () => {
                            const canvas = document.createElement('canvas')
                            canvas.width = 256
                            canvas.height = 256
                            canvas.getContext('2d')?.drawImage(img, 0, 0, 256, 256)
                            const b64 = canvas.toDataURL('image/jpeg', 0.82).split(',')[1] || ''
                            setProfile((p) => ({ ...p, avatar_b64: b64 }))
                          }
                          img.src = String(reader.result)
                        }
                        reader.readAsDataURL(file)
                      }}
                    />
                  </label>
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                  {(['name', 'age', 'height', 'weight', 'instagram', 'twitter', 'facebook', 'youtube'] as Array<keyof UserProfile>).map((f) => (
                    <input
                      key={f}
                      value={profile[f]}
                      placeholder={f}
                      onChange={(e) => setProfile((p) => ({ ...p, [f]: e.target.value }))}
                      style={{ padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text, fontSize: 12 }}
                    />
                  ))}
                </div>
                <textarea
                  rows={2}
                  value={profile.bio}
                  placeholder="Bio"
                  onChange={(e) => setProfile((p) => ({ ...p, bio: e.target.value }))}
                  style={{ width: '100%', marginTop: 8, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text, fontSize: 12 }}
                />
                <button
                  onClick={() => {
                    sendMsg({ type: 'profile.save', profile })
                    setToast('Profile saved & synced!')
                  }}
                  style={{ marginTop: 8, padding: '8px 16px', borderRadius: 10, border: 'none', background: theme.primary, color: theme.bg, fontWeight: 700, cursor: 'pointer' }}
                >
                  Save Profile
                </button>
              </CinemaCard>

              <CinemaCard theme={theme} style={{ textAlign: 'center' }}>
                <div style={{ fontSize: 13, fontWeight: 700, color: theme.secondary, marginBottom: 8 }}>SERVER DETAILS & QR PAIRING</div>
                <img src={`/api/pairing/qr.png?t=${encodeURIComponent(pairing?.host || '')}-${pairing?.pin || ''}`} alt="NYXIE Pairing QR" style={{ width: 170, height: 170, borderRadius: 12, border: `1px solid ${theme.border}` }} />
                <div style={{ marginTop: 8, fontSize: 14 }}>
                  PIN: <strong style={{ fontSize: 20, letterSpacing: 4, color: theme.secondary }}>{pairing?.pin || '------'}</strong>
                </div>
                <div style={{ fontSize: 12, color: pairing?.tailscale_ip || pairing?.tailscale_dns ? theme.teal : pairing?.tunnel_url ? theme.teal : theme.muted, fontWeight: 600, marginTop: 4 }}>
                  {pairing?.tailscale_dns || pairing?.tailscale_ip
                    ? `Tailscale: ${pairing.tailscale_dns || pairing.tailscale_ip}`
                    : pairing?.tunnel_url
                      ? `Cloudflare Fallback: ${pairing.tunnel_url}`
                      : `LAN Ready · Tailscale: ${pairing?.tailscale_status || 'Not Installed'}`}
                </div>
                <div style={{ fontSize: 11, color: theme.muted, marginTop: 3 }}>
                  {pcName} · {pairing?.host}:{pairing?.port} · {pairing?.tls ? 'TLS Enabled' : 'HTTP'}
                </div>
                <div style={{ display: 'flex', gap: 8, justifyContent: 'center', marginTop: 8, flexWrap: 'wrap' }}>
                  <button
                    onClick={async () => {
                      const r = await fetch('/api/pairing/rotate', { method: 'POST' })
                      if (r.ok) setPairing(await r.json())
                    }}
                    style={{ padding: '6px 12px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text, cursor: 'pointer', fontSize: 12 }}
                  >
                    Rotate PIN
                  </button>
                  <button
                    onClick={async () => {
                      await fetch('/api/tunnel/restart', { method: 'POST' })
                      setTimeout(async () => {
                        const r = await fetch('/api/pairing')
                        if (r.ok) setPairing(await r.json())
                      }, 3000)
                    }}
                    style={{ padding: '6px 12px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.teal, cursor: 'pointer', fontSize: 12 }}
                  >
                    Refresh Cloudflare QR
                  </button>
                </div>
              </CinemaCard>
            </div>
          </div>
        )}

        {bottomTab === 'home' && page === 0 && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14, height: '100%', justifyContent: 'space-between' }}>
            {/* Search Google Widget Bar */}
            <form
              onSubmit={(e) => {
                e.preventDefault()
                if (googleQuery.trim()) {
                  sendDeck('browser.search', { query: googleQuery.trim(), engine: 'google' })
                  setGoogleQuery('')
                }
              }}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 10,
                padding: '7px 12px',
                borderRadius: 14,
                background: theme.surface,
                border: `1px solid ${theme.border}`,
              }}
            >
              <Search size={16} color={theme.secondary} />
              <input
                value={googleQuery}
                onChange={(e) => setGoogleQuery(e.target.value)}
                placeholder="Search Google directly on PC..."
                style={{
                  flex: 1,
                  background: 'transparent',
                  border: 'none',
                  outline: 'none',
                  color: theme.text,
                  fontSize: 13,
                }}
              />
              <button
                type="submit"
                style={{
                  padding: '5px 12px',
                  borderRadius: 10,
                  border: 'none',
                  background: theme.primary,
                  color: theme.bg,
                  fontSize: 12,
                  fontWeight: 700,
                  cursor: 'pointer',
                }}
              >
                Search Google
              </button>
            </form>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1.15fr', gap: 18, alignItems: 'center' }}>
              <div>
                <div style={{ display: 'flex', alignItems: 'flex-start', gap: 6 }}>
                  <span style={{ fontSize: 92, fontWeight: 200, lineHeight: 0.95, letterSpacing: -3 }}>{hhmm}</span>
                  <span style={{ fontSize: 22, fontWeight: 300, color: theme.muted, marginTop: 8 }}>{secs}</span>
                </div>
                <div style={{ fontSize: 18, marginTop: 8, opacity: 0.9 }}>{dateStr}</div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginTop: 12 }}>
                  <Cloud size={24} color={theme.amber} />
                  <span style={{ fontSize: 30, fontWeight: 300 }}>
                    {telemetry?.weather.temp_c !== null && telemetry?.weather.temp_c !== undefined ? `${telemetry.weather.temp_c}°` : '--°'}
                  </span>
                  <div style={{ fontSize: 12, color: theme.muted }}>
                    <div style={{ color: theme.text }}>{telemetry?.weather.condition} · {telemetry?.weather.city}</div>
                    <div>
                      ↑{telemetry?.weather.high_c ?? '--'}° ↓{telemetry?.weather.low_c ?? '--'}° · Feels like {telemetry?.weather.feels_c ?? '--'}°
                    </div>
                  </div>
                </div>
              </div>

              <CinemaCard theme={theme}>
                <div style={{ display: 'flex', gap: 14, alignItems: 'center' }}>
                  <div
                    style={{
                      width: 88,
                      height: 88,
                      borderRadius: 14,
                      background: 'linear-gradient(180deg, #9333EA, #EC4899, #F59E0B)',
                      display: 'grid',
                      placeItems: 'center',
                      flexShrink: 0,
                    }}
                  >
                    <Music size={34} color="#fff" />
                  </div>
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontSize: 11, fontWeight: 700, color: theme.violet, letterSpacing: 1 }}>
                      {telemetry?.media.source || 'WINDOWS MEDIA'}
                    </div>
                    <div style={{ fontSize: 22, fontWeight: 600, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                      {telemetry?.media.title || 'Nothing Playing'}
                    </div>
                    <div style={{ fontSize: 13, color: theme.muted }}>{telemetry?.media.artist || 'System Audio'}</div>
                  </div>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 14, marginTop: 18 }}>
                  <button onClick={() => sendDeck('media.prev')} style={{ background: 'none', border: 'none', color: theme.text, cursor: 'pointer' }}>
                    <SkipBack size={20} />
                  </button>
                  <button
                    onClick={() => sendDeck('media.play_pause')}
                    style={{
                      width: 48,
                      height: 48,
                      borderRadius: '50%',
                      border: 'none',
                      background: theme.primary,
                      color: theme.bg,
                      display: 'grid',
                      placeItems: 'center',
                      cursor: 'pointer',
                    }}
                  >
                    {telemetry?.media.playing ? <Pause size={22} /> : <Play size={22} />}
                  </button>
                  <button onClick={() => sendDeck('media.next')} style={{ background: 'none', border: 'none', color: theme.text, cursor: 'pointer' }}>
                    <SkipForward size={20} />
                  </button>
                  <Volume2 size={18} color={theme.muted} />
                  <input
                    type="range"
                    min={0}
                    max={100}
                    value={volSlider}
                    onChange={(e) => {
                      const v = Number(e.target.value)
                      setVolSlider(v)
                      sendDeck('media.volume', { level: v })
                    }}
                    style={{ flex: 1, accentColor: theme.primary, cursor: 'pointer' }}
                  />
                  <span style={{ fontSize: 12, color: theme.muted, width: 26 }}>{volSlider}</span>
                </div>
              </CinemaCard>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 12 }}>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 11, fontWeight: 700, color: theme.teal }}>CPU</div>
                <div style={{ fontSize: 32, marginTop: 4 }}>{Math.round(telemetry?.cpu.usage ?? 0)}<span style={{ fontSize: 14, color: theme.muted }}>%</span></div>
                <div style={{ fontSize: 11, color: theme.muted, marginBottom: 8 }}>{telemetry?.cpu.temp_c ? `${telemetry.cpu.temp_c}°C` : 'System Load'}</div>
                <SparklineSvg points={telemetry?.cpu.history || []} color={theme.teal} />
              </CinemaCard>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 11, fontWeight: 700, color: theme.lime }}>GPU</div>
                <div style={{ fontSize: 32, marginTop: 4 }}>{Math.round(telemetry?.gpu.usage ?? 0)}<span style={{ fontSize: 14, color: theme.muted }}>%</span></div>
                <div style={{ fontSize: 11, color: theme.muted, marginBottom: 8 }}>
                  {telemetry?.gpu.temp_c ? `${telemetry.gpu.temp_c}°C` : 'GPU'} {telemetry?.gpu.power_w ? `· ${telemetry.gpu.power_w}W` : ''}
                </div>
                <SparklineSvg points={telemetry?.gpu.history || []} color={theme.lime} />
              </CinemaCard>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 11, fontWeight: 700, color: theme.violet }}>RAM</div>
                <div style={{ fontSize: 32, marginTop: 4 }}>{telemetry?.ram.used_gb ?? 0}<span style={{ fontSize: 14, color: theme.muted }}> GB</span></div>
                <div style={{ fontSize: 11, color: theme.muted, marginBottom: 8 }}>/ {telemetry?.ram.total_gb ?? 0} GB</div>
                <SparklineSvg points={telemetry?.ram.history || []} color={theme.violet} />
              </CinemaCard>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 11, fontWeight: 700, color: theme.amber }}>NETWORK</div>
                <div style={{ fontSize: 32, marginTop: 4 }}>{telemetry?.network.down_mbs ?? 0}<span style={{ fontSize: 14, color: theme.muted }}> MB/s</span></div>
                <div style={{ fontSize: 11, color: theme.muted, marginBottom: 8 }}>
                  ↑ {telemetry?.network.up_kbs ?? 0} KB/s · {telemetry?.network.ping_ms ?? '--'} ms
                </div>
                <SparklineSvg points={telemetry?.network.history || []} color={theme.amber} maxScale={10} />
              </CinemaCard>
            </div>
          </div>
        )}

        {bottomTab === 'home' && page === 1 && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 2fr', gap: 14, alignItems: 'center' }}>
              <div>
                <div style={{ fontSize: 56, fontWeight: 200 }}>{hhmm}</div>
                <div style={{ fontSize: 14, color: theme.muted }}>{dateStr}</div>
              </div>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 10 }}>
                <CinemaCard theme={theme}><RingGaugeSvg percent={telemetry?.cpu.usage ?? 0} centerText={`${Math.round(telemetry?.cpu.usage ?? 0)}`} centerUnit="%" label="CPU" color={theme.teal} theme={theme} size={90} /></CinemaCard>
                <CinemaCard theme={theme}><RingGaugeSvg percent={telemetry?.gpu.usage ?? 0} centerText={`${Math.round(telemetry?.gpu.usage ?? 0)}`} centerUnit="%" label="GPU" color={theme.lime} theme={theme} size={90} /></CinemaCard>
                <CinemaCard theme={theme}><RingGaugeSvg percent={telemetry?.ram.percent ?? 0} centerText={`${telemetry?.ram.used_gb ?? 0}`} centerUnit="GB" label="RAM" color={theme.violet} theme={theme} size={90} /></CinemaCard>
                <CinemaCard theme={theme}><RingGaugeSvg percent={telemetry?.gpu.temp_c ?? 0} centerText={`${telemetry?.gpu.temp_c ?? '--'}`} centerUnit="°C" label="GPU TEMP" color={theme.coral} theme={theme} size={90} /></CinemaCard>
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1.2fr', gap: 14 }}>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 11, color: theme.violet, fontWeight: 700 }}>{telemetry?.media.source}</div>
                <div style={{ fontSize: 18, fontWeight: 600, marginTop: 4 }}>{telemetry?.media.title}</div>
                <div style={{ fontSize: 12, color: theme.muted }}>{telemetry?.media.artist}</div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginTop: 14 }}>
                  <button onClick={() => sendDeck('media.play_pause')} style={{ padding: '10px 18px', borderRadius: 999, border: 'none', background: theme.primary, color: theme.bg, cursor: 'pointer', fontWeight: 700 }}>
                    {telemetry?.media.playing ? 'Pause' : 'Play'}
                  </button>
                  <input type="range" min={0} max={100} value={volSlider} onChange={(e) => { const v = Number(e.target.value); setVolSlider(v); sendDeck('media.volume', { level: v }) }} style={{ flex: 1, accentColor: theme.primary }} />
                </div>
              </CinemaCard>

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 8 }}>
                {deckButtons.map((b) => (
                  <button
                    key={b.action}
                    onClick={() => sendDeck(b.action)}
                    style={{
                      borderRadius: 16,
                      padding: '10px 8px',
                      border: `1px solid ${b.tint}66`,
                      background: `${b.tint}22`,
                      color: theme.text,
                      display: 'flex',
                      flexDirection: 'column',
                      alignItems: 'center',
                      gap: 5,
                      cursor: 'pointer',
                      fontSize: 11,
                    }}
                  >
                    <span style={{ color: b.tint }}>{b.icon}</span>
                    {b.label}
                  </button>
                ))}
              </div>
            </div>
          </div>
        )}

        {bottomTab === 'home' && page === 2 && (
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 14, height: '100%' }}>
            {deckButtons.map((b) => (
              <button
                key={b.action}
                onClick={() => sendDeck(b.action)}
                style={{
                  borderRadius: 20,
                  border: `1px solid ${b.tint}66`,
                  background: `${b.tint}1F`,
                  color: theme.text,
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  justifyContent: 'center',
                  gap: 10,
                  cursor: 'pointer',
                  fontSize: 14,
                  fontWeight: 600,
                }}
              >
                <span style={{ color: b.tint }}>{b.icon}</span>
                {b.label}
              </button>
            ))}
          </div>
        )}

        {bottomTab === 'home' && page === 3 && (
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(280px, 1fr))', gap: 16 }}>
            {(coding?.tools || []).map((t) => {
              const color = t.id === 'claude' ? '#EA7C52' : t.id === 'codex' ? theme.primary : theme.violet
              return (
                <CinemaCard key={t.id} theme={theme}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 18 }}>
                    <strong style={{ fontSize: 18 }}>{t.name} <span style={{ fontSize: 11, color, marginLeft: 6 }}>{t.tier}</span></strong>
                    <span style={{ fontSize: 12, color: theme.muted }}>{t.updated_label}</span>
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'space-around' }}>
                    <RingGaugeSvg percent={t.session_5h_pct} centerText={`${t.session_5h_pct}`} centerUnit="%" label="5-hour session" subtitle={t.reset_in} color={color} theme={theme} showPaceTick />
                    <RingGaugeSvg percent={t.weekly_pct} centerText={`${t.weekly_pct}`} centerUnit="%" label="Weekly" subtitle={t.pace} color={color} theme={theme} showPaceTick />
                  </div>
                </CinemaCard>
              )
            })}
          </div>
        )}

        {bottomTab === 'home' && page === 4 && (
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1.3fr 1fr', gap: 14 }}>
            <CinemaCard theme={theme}>
              <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 14 }}>
                <RingGaugeSvg
                  percent={((25 * 60 - focusSec) / (25 * 60)) * 100}
                  centerText={`${String(Math.floor(focusSec / 60)).padStart(2, '0')}:${String(focusSec % 60).padStart(2, '0')}`}
                  label="Focus"
                  color="#EF4444"
                  theme={theme}
                  size={130}
                />
                <div style={{ display: 'flex', gap: 10 }}>
                  <button onClick={() => { setFocusSec(25 * 60); setFocusRunning(false) }} style={{ padding: '8px 14px', borderRadius: 999, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text, cursor: 'pointer' }}>Reset</button>
                  <button onClick={() => setFocusRunning((v) => !v)} style={{ padding: '8px 18px', borderRadius: 999, border: 'none', background: '#EF4444', color: '#fff', cursor: 'pointer', fontWeight: 700 }}>{focusRunning ? 'Pause' : 'Start'}</button>
                </div>
              </div>
            </CinemaCard>

            <CinemaCard theme={theme}>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 10, fontSize: 12 }}>
                <strong style={{ color: '#EA7C52' }}>SESSIONS</strong>
                <span style={{ color: theme.muted }}>{coding?.counts.working ?? 0} working · {coding?.counts.waiting ?? 0} waiting · {coding?.counts.idle ?? 0} idle</span>
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                {(coding?.sessions || []).map((s, i) => (
                  <div key={i} style={{ padding: '9px 12px', borderRadius: 10, background: theme.surfaceElevated, border: `1px solid ${theme.border}`, display: 'flex', justifyContent: 'space-between', fontSize: 12 }}>
                    <span>● {s.project}</span>
                    <span style={{ color: s.status === 'waiting' ? '#EF4444' : theme.muted }}>{s.status} · {s.age_label}</span>
                  </div>
                ))}
              </div>
            </CinemaCard>

            <CinemaCard theme={theme}>
              <strong style={{ fontSize: 12, color: theme.muted }}>RULES</strong>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 10 }}>
                {rules.map((r) => (
                  <button
                    key={r.id}
                    onClick={() => sendMsg({ type: 'rule.toggle', rule_id: r.id })}
                    style={{
                      padding: '10px 12px',
                      borderRadius: 10,
                      border: `1px solid ${theme.border}`,
                      background: r.enabled ? `${theme.violet}28` : theme.surfaceElevated,
                      color: theme.text,
                      display: 'flex',
                      justifyContent: 'space-between',
                      cursor: 'pointer',
                    }}
                  >
                    <span>{r.label}</span>
                    <span style={{ color: r.enabled ? '#D946EF' : theme.muted }}>●</span>
                  </button>
                ))}
              </div>
            </CinemaCard>
          </div>
        )}

        {bottomTab === 'home' && page === 5 && (
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1.1fr 1fr', gap: 14 }}>
            <CinemaCard theme={theme}>
              <strong style={{ fontSize: 12, color: theme.muted }}>RULES</strong>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 10 }}>
                {rules.map((r) => (
                  <button key={r.id} onClick={() => sendMsg({ type: 'rule.toggle', rule_id: r.id })} style={{ padding: '10px 12px', borderRadius: 10, border: `1px solid ${theme.border}`, background: r.enabled ? `${theme.violet}28` : theme.surfaceElevated, color: theme.text, display: 'flex', justifyContent: 'space-between', cursor: 'pointer' }}>
                    <span>{r.label}</span>
                    <span style={{ color: r.enabled ? '#D946EF' : theme.muted }}>●</span>
                  </button>
                ))}
              </div>
            </CinemaCard>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
              <CinemaCard theme={theme} style={{ textAlign: 'center' }}>
                <button
                  onClick={() => setOnAir((v) => !v)}
                  style={{
                    padding: '12px 30px',
                    borderRadius: 14,
                    border: '2px solid #FCA5A5',
                    background: onAir ? '#DC2626' : '#7F1D1D',
                    color: '#fff',
                    fontSize: 24,
                    fontWeight: 800,
                    letterSpacing: 3,
                    cursor: 'pointer',
                  }}
                >
                  ON AIR
                </button>
                <div style={{ fontSize: 12, color: theme.muted, marginTop: 8 }}>{onAir ? 'OBS Live' : 'Studio Standby'}</div>
              </CinemaCard>
              <CinemaCard theme={theme}>
                <strong style={{ fontSize: 11, color: '#22C55E' }}>BATTERIES</strong>
                <div style={{ marginTop: 8, fontSize: 13 }}>
                  {telemetry?.batteries.length ? telemetry.batteries.map((b, i) => (
                    <div key={i} style={{ display: 'flex', justifyContent: 'space-between' }}>
                      <span>{b.name}</span><strong>{b.percent}%</strong>
                    </div>
                  )) : <span style={{ color: theme.muted }}>AC Power</span>}
                </div>
              </CinemaCard>
            </div>

            <CinemaCard theme={theme}>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <strong style={{ fontSize: 12, color: theme.muted }}>NOTIFICATIONS</strong>
                <button onClick={() => sendMsg({ type: 'notifications.clear' })} style={{ background: 'none', border: 'none', color: theme.muted, cursor: 'pointer' }}>Clear</button>
              </div>
              <div style={{ marginTop: 10, display: 'flex', flexDirection: 'column', gap: 8 }}>
                {notifications.length === 0 ? <div style={{ color: theme.muted, fontSize: 12 }}>POST /api/notify to push alerts</div> : notifications.map((n) => (
                  <div key={n.id} style={{ padding: 10, borderRadius: 10, background: theme.surfaceElevated, border: `1px solid ${theme.border}` }}>
                    <strong>{n.title}</strong>
                    <div style={{ fontSize: 11, color: theme.muted }}>{n.body}</div>
                  </div>
                ))}
              </div>
            </CinemaCard>
          </div>
        )}

        {bottomTab === 'home' && page === 6 && (
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14 }}>
            <CinemaCard theme={theme}>
              <strong style={{ fontSize: 12, color: theme.muted }}>TO DO</strong>
              <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
                <input
                  value={newTodo}
                  onChange={(e) => setNewTodo(e.target.value)}
                  placeholder="Add task..."
                  style={{ flex: 1, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                />
                <button
                  onClick={() => {
                    if (newTodo.trim()) {
                      sendMsg({ type: 'todo.add', title: newTodo.trim() })
                      setNewTodo('')
                    }
                  }}
                  style={{ padding: '8px 14px', borderRadius: 10, border: 'none', background: theme.primary, color: theme.bg, fontWeight: 700, cursor: 'pointer' }}
                >
                  Add
                </button>
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 10 }}>
                {todos.map((t) => (
                  <button
                    key={t.id}
                    onClick={() => sendMsg({ type: 'todo.toggle', todo_id: t.id })}
                    style={{
                      padding: '10px 12px',
                      borderRadius: 10,
                      border: `1px solid ${t.done ? '#22C55E66' : '#F59E0B66'}`,
                      background: theme.surfaceElevated,
                      color: theme.text,
                      display: 'flex',
                      justifyContent: 'space-between',
                      cursor: 'pointer',
                    }}
                  >
                    <span>{t.title}</span>
                    <span style={{ color: t.done ? '#22C55E' : theme.amber }}>{t.done ? 'done' : t.badge}</span>
                  </button>
                ))}
              </div>
            </CinemaCard>

            <CinemaCard theme={theme}>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <strong style={{ fontSize: 12, color: theme.muted }}>NOTIFICATIONS</strong>
                <button onClick={() => sendMsg({ type: 'notifications.clear' })} style={{ background: 'none', border: 'none', color: theme.muted, cursor: 'pointer' }}>Clear</button>
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 10 }}>
                {notifications.map((n) => (
                  <div key={n.id} style={{ padding: 10, borderRadius: 10, background: theme.surfaceElevated, border: `1px solid ${theme.border}` }}>
                    <strong>{n.title}</strong>
                    <div style={{ fontSize: 12, color: theme.muted }}>{n.body}</div>
                  </div>
                ))}
              </div>
            </CinemaCard>
          </div>
        )}

        {bottomTab === 'home' && page === 7 && (
          <div style={{ display: 'grid', gridTemplateColumns: '0.8fr 1.4fr', gap: 16, alignItems: 'center' }}>
            <div style={{ display: 'grid', placeItems: 'center' }}>
              <AnalogClockSvg theme={theme} now={now} />
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 11, fontWeight: 700, color: theme.amber }}>SUN & MOON</div>
                <div style={{ fontSize: 13, marginTop: 16 }}>Sunrise: {telemetry?.weather.sunrise} · Sunset: {telemetry?.weather.sunset}</div>
              </CinemaCard>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 11, fontWeight: 700, color: theme.muted }}>QUOTE</div>
                <div style={{ fontSize: 14, fontStyle: 'italic', marginTop: 10 }}>"A journey of a thousand miles begins with a single step." — Laozi</div>
              </CinemaCard>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 11, fontWeight: 700, color: theme.lime }}>AIR QUALITY</div>
                <div style={{ fontSize: 34, fontWeight: 300, color: theme.lime }}>{telemetry?.weather.aqi ?? '--'}</div>
                <div style={{ fontSize: 11, color: theme.muted }}>PM2.5 {telemetry?.weather.pm25 ?? '-'} · PM10 {telemetry?.weather.pm10 ?? '-'} · O3 {telemetry?.weather.o3 ?? '-'}</div>
              </CinemaCard>
              <CinemaCard theme={theme}>
                <div style={{ fontSize: 11, fontWeight: 700, color: theme.muted }}>FORECAST</div>
                <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: 12 }}>
                  {(telemetry?.weather.forecast || []).map((f, i) => (
                    <div key={i} style={{ textAlign: 'center', fontSize: 12 }}>
                      <div style={{ color: theme.muted }}>{f.day.slice(-5)}</div>
                      <strong>{f.high ?? '--'}°</strong> <span style={{ color: theme.muted }}>{f.low ?? '--'}°</span>
                    </div>
                  ))}
                </div>
              </CinemaCard>
            </div>
          </div>
        )}

        {bottomTab === 'home' && page === 8 && (
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1.2fr', gap: 16 }}>
            <CinemaCard theme={theme} style={{ textAlign: 'center' }}>
              <div style={{ fontSize: 14, fontWeight: 700, marginBottom: 12 }}>Pair Your Android Phone (Works on 4G/5G Mobile Data)</div>
              <img src={`/api/pairing/qr.png?t=${encodeURIComponent(pairing?.host || '')}-${pairing?.pin || ''}`} alt="NYXIE Pairing QR" style={{ width: 200, height: 200, borderRadius: 14, border: `1px solid ${theme.border}` }} />
              <div style={{ marginTop: 12, fontSize: 15 }}>
                6-Digit PIN: <strong style={{ fontSize: 22, letterSpacing: 4, color: theme.secondary }}>{pairing?.pin || '------'}</strong>
              </div>
              <div style={{ fontSize: 12, color: pairing?.tailscale_ip || pairing?.tailscale_dns ? theme.teal : pairing?.tunnel_url ? theme.teal : theme.muted, fontWeight: 600, marginTop: 5 }}>
                {pairing?.tailscale_dns || pairing?.tailscale_ip
                  ? `Tailscale Endpoint: ${pairing.tailscale_dns || pairing.tailscale_ip}:${pairing?.port}`
                  : pairing?.tunnel_url
                    ? `Cloudflare Fallback: ${pairing.tunnel_url}`
                    : `LAN: ${pairing?.lan_http_url || pairing?.http_url} · Tailscale: ${pairing?.tailscale_status || 'Not Installed'}`}
              </div>
              <div style={{ fontSize: 11, color: theme.muted, marginTop: 4 }}>{pairing?.host}:{pairing?.port} ({pairing?.tls ? 'HTTPS/WSS' : 'HTTP'})</div>
              <div style={{ display: 'flex', gap: 8, justifyContent: 'center', marginTop: 10, flexWrap: 'wrap' }}>
                <button
                  onClick={async () => {
                    const r = await fetch('/api/pairing/rotate', { method: 'POST' })
                    if (r.ok) setPairing(await r.json())
                  }}
                  style={{ padding: '7px 14px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text, cursor: 'pointer', display: 'inline-flex', alignItems: 'center', gap: 6 }}
                >
                  <RefreshCw size={13} /> Rotate PIN
                </button>
                <button
                  onClick={async () => {
                    const r = await fetch('/api/pairing')
                    if (r.ok) setPairing(await r.json())
                  }}
                  style={{ padding: '7px 14px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.teal, cursor: 'pointer', display: 'inline-flex', alignItems: 'center', gap: 6 }}
                >
                  <RefreshCw size={13} /> Reload Cloudflare QR
                </button>
              </div>
            </CinemaCard>

            <CinemaCard theme={theme}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 12 }}>
                <Shield size={16} color={theme.secondary} />
                <strong style={{ fontSize: 14 }}>Authorized Devices ({devices.length})</strong>
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                {devices.map((d) => (
                  <div key={d.device_id} style={{ padding: 12, borderRadius: 12, background: theme.surfaceElevated, border: `1px solid ${theme.border}`, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <div>
                      <div style={{ fontWeight: 600 }}>{d.device_name}</div>
                      <div style={{ fontSize: 11, color: theme.muted }}>{d.platform} · {d.revoked ? 'REVOKED' : d.online ? 'ONLINE' : 'OFFLINE'}</div>
                    </div>
                    {!d.revoked && d.device_id !== 'windows-local-dashboard' && (
                      <button
                        onClick={async () => {
                          await fetch(`/api/devices/${encodeURIComponent(d.device_id)}/revoke?token=${encodeURIComponent(token)}`, { method: 'POST' })
                          loadDevices(token)
                        }}
                        style={{ padding: '6px 10px', borderRadius: 8, border: 'none', background: '#EF4444', color: '#fff', fontSize: 11, cursor: 'pointer' }}
                      >
                        Revoke
                      </button>
                    )}
                  </div>
                ))}
              </div>
            </CinemaCard>
          </div>
        )}

        {bottomTab === 'home' && page === 9 && (
          <div style={{ display: 'grid', gridTemplateColumns: '0.9fr 1.4fr', gap: 16 }}>
            <CinemaCard theme={theme}>
              <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
                {profile.avatar_b64 ? (
                  <img
                    src={`data:image/jpeg;base64,${profile.avatar_b64}`}
                    alt="Profile"
                    style={{ width: 108, height: 108, borderRadius: '50%', objectFit: 'cover', border: `2px solid ${theme.secondary}` }}
                  />
                ) : (
                  <div style={{ width: 108, height: 108, borderRadius: '50%', background: `${theme.secondary}33`, border: `2px solid ${theme.secondary}`, display: 'grid', placeItems: 'center', fontSize: 36, fontWeight: 700 }}>
                    {(profile.name || 'O')[0].toUpperCase()}
                  </div>
                )}
                <label style={{ padding: '6px 12px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, fontSize: 12, cursor: 'pointer' }}>
                  Upload Profile Picture
                  <input
                    type="file"
                    accept="image/*"
                    style={{ display: 'none' }}
                    onChange={(e) => {
                      const file = e.target.files?.[0]
                      if (!file) return
                      const reader = new FileReader()
                      reader.onload = () => {
                        const img = new Image()
                        img.onload = () => {
                          const canvas = document.createElement('canvas')
                          canvas.width = 256
                          canvas.height = 256
                          const ctx = canvas.getContext('2d')
                          ctx?.drawImage(img, 0, 0, 256, 256)
                          const b64 = canvas.toDataURL('image/jpeg', 0.82).split(',')[1] || ''
                          setProfile((p) => ({ ...p, avatar_b64: b64 }))
                        }
                        img.src = String(reader.result)
                      }
                      reader.readAsDataURL(file)
                    }}
                  />
                </label>
                <div style={{ fontSize: 18, fontWeight: 700 }}>{profile.name}</div>
                <div style={{ fontSize: 12, color: theme.muted, textAlign: 'center' }}>{profile.bio || 'No bio set'}</div>
              </div>
            </CinemaCard>

            <CinemaCard theme={theme}>
              <strong style={{ fontSize: 13, color: theme.secondary }}>PROFILE, METRICS & SOCIAL HANDLES</strong>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10, marginTop: 12 }}>
                {(
                  [
                    ['name', 'Full Name'],
                    ['age', 'Age'],
                    ['height', 'Height (e.g. 175 cm)'],
                    ['weight', 'Weight (e.g. 70 kg)'],
                    ['instagram', 'Instagram (@handle)'],
                    ['twitter', 'Twitter / X (@handle)'],
                    ['facebook', 'Facebook handle / URL'],
                    ['youtube', 'YouTube (@channel)'],
                  ] as Array<[keyof UserProfile, string]>
                ).map(([field, label]) => (
                  <label key={field} style={{ fontSize: 11, color: theme.muted }}>
                    {label}
                    <input
                      value={profile[field]}
                      onChange={(e) => setProfile((p) => ({ ...p, [field]: e.target.value }))}
                      style={{ width: '100%', marginTop: 4, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                    />
                  </label>
                ))}
              </div>
              <label style={{ display: 'block', fontSize: 11, color: theme.muted, marginTop: 10 }}>
                About / Bio
                <textarea
                  rows={2}
                  value={profile.bio}
                  onChange={(e) => setProfile((p) => ({ ...p, bio: e.target.value }))}
                  style={{ width: '100%', marginTop: 4, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                />
              </label>
              <button
                onClick={() => {
                  sendMsg({ type: 'profile.save', profile })
                  setToast('Profile saved & synced!')
                }}
                style={{ marginTop: 12, padding: '10px 18px', borderRadius: 10, border: 'none', background: theme.primary, color: theme.bg, fontWeight: 700, cursor: 'pointer' }}
              >
                Save & Sync Profile
              </button>
            </CinemaCard>
          </div>
        )}

        {bottomTab === 'home' && page === 10 && (
          <CinemaCard theme={theme}>
            <strong style={{ fontSize: 14, color: theme.secondary }}>APPLICATION SETTINGS</strong>
            {agentSettings ? (
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12, marginTop: 14 }}>
                <label style={{ fontSize: 12, color: theme.muted }}>
                  PC Display Name
                  <input
                    value={agentSettings.pc_name}
                    onChange={(e) => setAgentSettings({ ...agentSettings, pc_name: e.target.value })}
                    style={{ width: '100%', marginTop: 4, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                  />
                </label>
                <label style={{ fontSize: 12, color: theme.muted }}>
                  Weather City (blank = auto)
                  <input
                    value={agentSettings.weather_city}
                    onChange={(e) => setAgentSettings({ ...agentSettings, weather_city: e.target.value })}
                    style={{ width: '100%', marginTop: 4, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                  />
                </label>
                <label style={{ fontSize: 12, color: theme.muted }}>
                  Server Port
                  <input
                    type="number"
                    value={agentSettings.port}
                    onChange={(e) => setAgentSettings({ ...agentSettings, port: Number(e.target.value) })}
                    style={{ width: '100%', marginTop: 4, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                  />
                </label>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8, justifyContent: 'center' }}>
                  <label style={{ fontSize: 12, display: 'flex', alignItems: 'center', gap: 8 }}>
                    <input
                      type="checkbox"
                      checked={agentSettings.use_tls}
                      onChange={(e) => setAgentSettings({ ...agentSettings, use_tls: e.target.checked })}
                    />
                    TLS Encryption (HTTPS / WSS)
                  </label>
                  <label style={{ fontSize: 12, display: 'flex', alignItems: 'center', gap: 8 }}>
                    <input
                      type="checkbox"
                      checked={agentSettings.auto_start_server}
                      onChange={(e) => setAgentSettings({ ...agentSettings, auto_start_server: e.target.checked })}
                    />
                    Auto-start server in Windows Launcher
                  </label>
                </div>
                <div style={{ gridColumn: '1 / -1', display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 10, paddingTop: 6, borderTop: `1px solid ${theme.border}` }}>
                  <label style={{ fontSize: 11, color: theme.muted }}>
                    OpenAI API Key (ChatGPT)
                    <input
                      type="password"
                      value={agentSettings.openai_api_key || ''}
                      onChange={(e) => setAgentSettings({ ...agentSettings, openai_api_key: e.target.value })}
                      placeholder="sk-..."
                      style={{ width: '100%', marginTop: 4, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                    />
                  </label>
                  <label style={{ fontSize: 11, color: theme.muted }}>
                    Gemini API Key
                    <input
                      type="password"
                      value={agentSettings.gemini_api_key || ''}
                      onChange={(e) => setAgentSettings({ ...agentSettings, gemini_api_key: e.target.value })}
                      placeholder="AIza..."
                      style={{ width: '100%', marginTop: 4, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                    />
                  </label>
                  <label style={{ fontSize: 11, color: theme.muted }}>
                    Claude API Key
                    <input
                      type="password"
                      value={agentSettings.claude_api_key || ''}
                      onChange={(e) => setAgentSettings({ ...agentSettings, claude_api_key: e.target.value })}
                      placeholder="sk-ant-..."
                      style={{ width: '100%', marginTop: 4, padding: 8, borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
                    />
                  </label>
                </div>
                <div style={{ gridColumn: '1 / -1' }}>
                  <button
                    onClick={async () => {
                      const r = await fetch(`/api/settings?token=${encodeURIComponent(token)}`, {
                        method: 'PUT',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify(agentSettings),
                      })
                      if (r.ok) setToast('Application settings saved!')
                    }}
                    style={{ padding: '10px 18px', borderRadius: 10, border: 'none', background: theme.primary, color: theme.bg, fontWeight: 700, cursor: 'pointer' }}
                  >
                    Save Application Settings
                  </button>
                </div>
              </div>
            ) : (
              <div style={{ marginTop: 12, color: theme.muted }}>Connecting to NYXIE Agent...</div>
            )}
          </CinemaCard>
        )}

        {bottomTab === 'home' && page === 11 && (
          <CinemaCard theme={theme} style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10, marginBottom: 12, flexWrap: 'wrap' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <Sparkles size={16} color={theme.secondary} />
                <strong style={{ fontSize: 14 }}>AI Assistant & Offline Extensions</strong>
              </div>
              <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                <select
                  value={aiProvider}
                  onChange={(e) => {
                    const p = e.target.value
                    setAiProvider(p)
                    if (p === 'offline') setAiModel('nyxie-offline')
                    else if (p === 'ollama') setAiModel(ollamaModels[0] || 'llama3.2')
                    else if (p === 'openai') setAiModel('gpt-4o-mini')
                    else if (p === 'gemini') setAiModel('gemini-2.5-flash')
                    else if (p === 'claude') setAiModel('claude-3-7-sonnet-latest')
                  }}
                  style={{ padding: '6px 10px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text, fontSize: 12 }}
                >
                  <option value="offline">NYXIE Offline (Built-in)</option>
                  <option value="ollama">Ollama (Offline Local LLM)</option>
                  <option value="openai">ChatGPT (OpenAI)</option>
                  <option value="gemini">Gemini (Google)</option>
                  <option value="claude">Claude (Anthropic)</option>
                </select>
                <input
                  value={aiModel}
                  onChange={(e) => setAiModel(e.target.value)}
                  placeholder="Model name"
                  style={{ width: 150, padding: '6px 10px', borderRadius: 10, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text, fontSize: 12 }}
                />
                <button
                  onClick={() => sendMsg({ type: 'ai.clear' })}
                  style={{ padding: '6px 10px', borderRadius: 10, border: `1px solid ${theme.border}`, background: 'transparent', color: theme.muted, fontSize: 12, cursor: 'pointer' }}
                >
                  Clear
                </button>
              </div>
            </div>

            <div style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 8, padding: '6px 0' }}>
              {aiMessages.length === 0 ? (
                <div style={{ color: theme.muted, fontSize: 13 }}>
                  Ask NYXIE Offline anything about your PC ("what's my CPU and RAM?", "open VS Code", "search Google for Python"), or select Ollama for offline local LLMs / ChatGPT / Gemini / Claude.
                </div>
              ) : (
                aiMessages.map((m) => (
                  <div
                    key={m.id}
                    style={{
                      alignSelf: m.role === 'user' ? 'flex-end' : 'flex-start',
                      maxWidth: '78%',
                      padding: '10px 14px',
                      borderRadius: 14,
                      background: m.role === 'user' ? `${theme.secondary}33` : theme.surfaceElevated,
                      border: `1px solid ${theme.border}`,
                      fontSize: 13,
                      whiteSpace: 'pre-wrap',
                    }}
                  >
                    <div style={{ fontSize: 10, color: theme.muted, marginBottom: 3 }}>
                      {m.role === 'user' ? profile.name : `${m.provider.toUpperCase()}`}
                    </div>
                    {m.content}
                  </div>
                ))
              )}
            </div>

            <form
              onSubmit={(e) => {
                e.preventDefault()
                if (!aiPrompt.trim()) return
                sendMsg({ type: 'ai.chat', text: aiPrompt.trim(), provider: aiProvider, model: aiModel })
                setAiPrompt('')
              }}
              style={{ display: 'flex', gap: 8, marginTop: 10 }}
            >
              <input
                value={aiPrompt}
                onChange={(e) => setAiPrompt(e.target.value)}
                placeholder={`Message ${aiProvider === 'offline' ? 'NYXIE Offline' : aiProvider}...`}
                style={{ flex: 1, padding: '10px 12px', borderRadius: 12, border: `1px solid ${theme.border}`, background: theme.surfaceElevated, color: theme.text }}
              />
              <button
                type="submit"
                style={{ padding: '0 16px', borderRadius: 12, border: 'none', background: theme.primary, color: theme.bg, fontWeight: 700, cursor: 'pointer', display: 'inline-flex', alignItems: 'center', gap: 6 }}
              >
                <Send size={14} /> Send
              </button>
            </form>
          </CinemaCard>
        )}
      </div>

      {/* Home Sub-Page Dots + 4-Tab Bottom Navigation Bar */}
      {bottomTab === 'home' && (
        <div style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', gap: 8, paddingTop: 6 }}>
          {PAGES.slice(0, 8).map((label, idx) => (
            <button
              key={label}
              title={label}
              onClick={() => setPage(idx)}
              style={{
                height: 6,
                width: page === idx ? 20 : 6,
                borderRadius: 999,
                border: 'none',
                background: page === idx ? theme.primary : theme.muted,
                opacity: page === idx ? 1 : 0.38,
                cursor: 'pointer',
                transition: 'all 0.2s ease',
              }}
            />
          ))}
        </div>
      )}

      <div
        style={{
          display: 'flex',
          justifyContent: 'space-around',
          alignItems: 'center',
          marginTop: 8,
          padding: '6px 12px',
          borderRadius: 16,
          background: theme.surface,
          border: `1px solid ${theme.border}`,
        }}
      >
        {(
          [
            ['home', 'Home', <Home size={16} />],
            ['search', 'Search', <Search size={16} />],
            ['todo', 'To-Do', <CheckSquare size={16} />],
            ['profile', 'Profile', <User size={16} />],
          ] as Array<['home' | 'search' | 'todo' | 'profile', string, React.ReactNode]>
        ).map(([id, label, icon]) => {
          const active = bottomTab === id
          return (
            <button
              key={id}
              onClick={() => setBottomTab(id)}
              style={{
                display: 'inline-flex',
                alignItems: 'center',
                gap: 7,
                padding: '6px 18px',
                borderRadius: 12,
                border: 'none',
                background: active ? `${theme.secondary}26` : 'transparent',
                color: active ? theme.primary : theme.muted,
                fontWeight: active ? 700 : 500,
                fontSize: 13,
                cursor: 'pointer',
              }}
            >
              <span style={{ color: active ? theme.secondary : theme.muted, display: 'inline-flex' }}>{icon}</span>
              {label}
            </button>
          )
        })}
      </div>

      {toast && (
        <div
          style={{
            position: 'fixed',
            bottom: 34,
            left: '50%',
            transform: 'translateX(-50%)',
            padding: '8px 16px',
            borderRadius: 12,
            background: theme.surfaceElevated,
            border: '1px solid #22C55E88',
            fontSize: 12,
          }}
        >
          {toast}
        </div>
      )}
    </div>
  )
}
export default App
