import { useEffect, useMemo, useState } from 'react'
import { postForm } from '../lib/api'

const PRICING = {
  openai: { inPer1MUsd: 0.15, outPer1MUsd: 0.6 },
  gemini: { inPer1MUsd: 0.1, outPer1MUsd: 0.4 },
  qwen: {
    cnyPerUsd: 6.915,
    tiers: [
      { maxPrompt: 32000, inCny: 1.0, outCny: 10.0 },
      { maxPrompt: 128000, inCny: 1.5, outCny: 15.0 },
      { maxPrompt: 256000, inCny: 3.0, outCny: 30.0 },
    ],
  },
  textract: { perPageUsd: 0.01 },
}

const keys = ['textract', 'openai-vision', 'qwen-vision', 'gemini-vision']

const getQwenTier = (promptTokens) => PRICING.qwen.tiers.find((x) => (promptTokens || 0) <= x.maxPrompt) || PRICING.qwen.tiers.at(-1)
const getDiscrepancy = (item) => item?.result?.summary?.discrepancy_count || 0

function calcCost(name, row) {
  if (!row.ok) return null
  if (name === 'textract') return (row.totalPages || 0) * PRICING.textract.perPageUsd
  if (name === 'openai-vision') return (row.promptTokens / 1e6) * PRICING.openai.inPer1MUsd + (row.completionTokens / 1e6) * PRICING.openai.outPer1MUsd
  if (name === 'gemini-vision') return (row.promptTokens / 1e6) * PRICING.gemini.inPer1MUsd + (row.completionTokens / 1e6) * PRICING.gemini.outPer1MUsd
  if (name === 'qwen-vision') {
    const t = getQwenTier(row.promptTokens)
    return (row.promptTokens / 1e6) * (t.inCny / PRICING.qwen.cnyPerUsd) + (row.completionTokens / 1e6) * (t.outCny / PRICING.qwen.cnyPerUsd)
  }
  return null
}

function unitPrice(name, row) {
  if (name === 'openai-vision') return '$0.15/$0.60 per 1M tok'
  if (name === 'gemini-vision') return '$0.10/$0.40 per 1M tok'
  if (name === 'qwen-vision') {
    const t = getQwenTier(row.promptTokens)
    return `$${(t.inCny / PRICING.qwen.cnyPerUsd).toFixed(3)}/$${(t.outCny / PRICING.qwen.cnyPerUsd).toFixed(3)} per 1M tok (tier)`
  }
  return '$0.01/page'
}

export default function BenchmarkPage() {
  const [raw, setRaw] = useState('Waiting for submission...')
  const [data, setData] = useState(null)
  const [pricingNote, setPricingNote] = useState('OpenAI (gpt-4o-mini): $0.15/$0.60 per 1M input/output tokens; Gemini (2.0-flash): $0.10/$0.40; Qwen3-VL-Plus (Intl): tiered CNY pricing converted to USD; Textract estimated at $0.01/page.')

  useEffect(() => {
    fetch('https://open.er-api.com/v6/latest/CNY').then((r) => r.json()).then((fx) => {
      const usdPerCny = Number(fx?.rates?.USD)
      if (!usdPerCny || usdPerCny <= 0) return
      PRICING.qwen.cnyPerUsd = 1 / usdPerCny
      setPricingNote(`OpenAI (gpt-4o-mini): $0.15/$0.60; Gemini (2.0-flash): $0.10/$0.40; Qwen3-VL-Plus uses live FX (1 USD=${PRICING.qwen.cnyPerUsd.toFixed(3)} CNY); Textract: $0.01/page. FX updated: ${fx.time_last_update_utc || ''}`)
    }).catch(() => {})
  }, [])

  const rows = useMemo(() => {
    if (!data) return []
    return keys.map((k) => {
      const item = data[k] || {}
      if (item.ok === false) return { name: k, ok: false, err: item.error || 'unknown' }
      const row = {
        name: k,
        ok: true,
        totalMs: item.totalMs || 0,
        promptTokens: k === 'textract' ? null : item.promptTokens || 0,
        completionTokens: k === 'textract' ? null : item.completionTokens || 0,
        totalTokens: k === 'textract' ? null : item.totalTokens || 0,
        totalPages: item.totalPages || 0,
        discrepancy: getDiscrepancy(item),
      }
      row.unitPriceText = unitPrice(k, row)
      row.totalCost = calcCost(k, { ...row, promptTokens: row.promptTokens || 0, completionTokens: row.completionTokens || 0 })
      return row
    })
  }, [data])

  const submit = async (e) => {
    e.preventDefault()
    setRaw('Processing...')
    try {
      const payload = await postForm('/api/benchmark-models', new FormData(e.currentTarget))
      setData(payload)
      setRaw(JSON.stringify(payload, null, 2))
    } catch (err) {
      setRaw(String(err.message || err))
    }
  }

  return (
    <>
      <h2>3-Model KPI Benchmark (OpenAI / Qwen / Gemini)</h2>
      <div className="card">
        <form onSubmit={submit}>
          <label>Invoice File</label><input type="file" name="invoice" required />
          <label>GRN File</label><input type="file" name="grn" required />
          <button type="submit">Start Benchmark</button>
        </form>
        <hr />
        <h4>Pricing Rules (auto-calculated from official defaults)</h4>
        <div className="hint">{pricingNote}</div>
      </div>

      <div className="card"><h3>KPI Table</h3><table><thead><tr><th>Model</th><th>Status</th><th>Total Time (ms)</th><th>Prompt Tokens</th><th>Completion Tokens</th><th>Total Tokens</th><th>Pages</th><th>Unit Price</th><th>Total Cost ($)</th><th>Discrepancies</th></tr></thead><tbody>
        {!rows.length ? <tr><td colSpan="10">Waiting for submission...</td></tr> : rows.map((r) => r.ok ? <tr key={r.name}><td>{r.name}</td><td className="ok">OK</td><td>{r.totalMs}</td><td>{r.promptTokens ?? '-'}</td><td>{r.completionTokens ?? '-'}</td><td>{r.totalTokens ?? '-'}</td><td>{r.totalPages || '-'}</td><td>{r.unitPriceText}</td><td>${r.totalCost?.toFixed(6)}</td><td>{r.discrepancy}</td></tr> : <tr key={r.name}><td>{r.name}</td><td className="bad">ERROR</td><td colSpan="8">{r.err}</td></tr>)}
      </tbody></table></div>

      <div className="card"><h3>Estimated Cost for 10k Runs (linear extrapolation)</h3><table><thead><tr><th>Model</th><th>Cost This Run ($)</th><th>Estimated Total for 10k ($)</th></tr></thead><tbody>
        {!rows.length ? <tr><td colSpan="3">Waiting for submission...</td></tr> : rows.filter((r) => r.ok && r.totalCost != null).map((r) => <tr key={r.name}><td>{r.name}</td><td>${r.totalCost.toFixed(6)}</td><td>${(r.totalCost * 10000).toFixed(2)}</td></tr>)}
      </tbody></table></div>

      <div className="card"><h3>Raw Response</h3><pre>{raw}</pre></div>
    </>
  )
}
