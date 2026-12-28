export interface TelemetryData {
  cpu: { usage: number; temp_c: number | null; history: number[] }
  gpu: {
    name: string
    usage: number
    temp_c: number | null
    power_w: number | null
    fan_pct: number | null
    clock_mhz: number | null
    history: number[]
  }
  ram: { used_gb: number; total_gb: number; percent: number; history: number[] }
  network: { down_mbs: number; up_kbs: number; ping_ms: number | null; history: number[] }
  media: { source: string; title: string; artist: string; playing: boolean; volume: number; muted: boolean }
  weather: {
    city: string
    temp_c: number | null
    condition: string
    high_c: number | null
    low_c: number | null
    feels_c: number | null
    aqi: number | null
    pm25: number | null
    pm10: number | null
    o3: number | null
    no2: number | null
    sunrise: string
    sunset: string
    forecast: Array<{ day: string; high: number | null; low: number | null; code: number }>
  }
  batteries: Array<{ name: string; percent: number; plugged: boolean; kind: string }>
}

export interface CodingData {
  tools: Array<{
    id: string
    name: string
    tier: string
    running: boolean
    session_5h_pct: number
    weekly_pct: number
    reset_in: string
    pace: string
    updated_label: string
  }>
  sessions: Array<{ tool: string; project: string; status: string; age_label: string }>
  counts: { working: number; waiting: number; idle: number }
}

export interface TodoItem {
  id: number
  title: string
  badge: string
  done: boolean
  due_date?: string
  icon?: string
  color_theme?: string
  carried_from?: string
}
export interface NotificationItem { id: number; title: string; body: string; level: string; ts: string }
export interface RuleItem { id: string; label: string; enabled: boolean }
export interface PairingPayload {
  pc_id: string
  pc_name: string
  mode?: string
  host: string
  port: number
  tls: boolean
  cert_sha256: string
  http_url?: string
  tailscale_ip?: string
  tailscale_dns?: string
  tailscale_status?: string
  tunnel_url?: string
  tunnel_status?: string
  lan_http_url?: string
  pin: string
  exp?: number
}
export interface DeviceItem {
  device_id: string
  device_name: string
  platform: string
  last_seen: string
  revoked: number
  online: boolean
}

export interface UserProfile {
  name: string
  avatar_b64: string
  age: string
  height: string
  weight: string
  bio: string
  instagram: string
  twitter: string
  facebook: string
  youtube: string
}

export interface AgentSettings {
  pc_id: string
  pc_name: string
  port: number
  use_tls: boolean
  auto_start_server: boolean
  weather_city: string
  theme_id: string
  ai_provider: string
  ai_model: string
  ollama_url: string
  openai_api_key: string
  gemini_api_key: string
  claude_api_key: string
}

export interface AiChatMsg {
  id: number
  provider: string
  role: 'user' | 'assistant'
  content: string
  ts: string
}
