export function normalizeOcrText(text) {
  let t = (text || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n').trim()
  if (!t) return ''
  t = t.replace(/\n{3,}/g, '\n\n')
  return t
    .split('\n')
    .map((line) => line.replace(/\s+$/g, ''))
    .join('\n')
}

function padRight(str, len) {
  let s = String(str || '')
  while (s.length < len) s += ' '
  return s
}

export function formatOcrText(text) {
  const normalized = normalizeOcrText(text)
  if (!normalized) return { text: '(empty)', lines: 0, chars: 0 }

  const lines = normalized.split('\n')
  const pipeRows = lines.map((line) => (line.includes('|') ? line.split('|').map((s) => (s || '').trim()) : null))
  const maxCols = pipeRows.reduce((max, row) => (row ? Math.max(max, row.length) : max), 0)
  const colWidths = new Array(maxCols).fill(0)

  pipeRows.forEach((row) => {
    if (!row) return
    for (let c = 0; c < maxCols; c += 1) {
      colWidths[c] = Math.max(colWidths[c], (row[c] || '').length)
    }
  })

  const pretty = lines
    .map((line, idx) => {
      let cleaned = line
      if (line.includes('|') && maxCols > 0) {
        const parts = line.split('|').map((s) => (s || '').trim())
        cleaned = new Array(maxCols)
          .fill('')
          .map((_, c) => padRight(parts[c] || '', colWidths[c]))
          .join(' | ')
          .replace(/\s+$/g, '')
      }
      if (/\b(invoice|bill to|supplier|subtotal|total|tax|amount due|receive|received)\b/i.test(cleaned)) {
        cleaned = `▌ ${cleaned}`
      }
      const lineNo = String(idx + 1).padStart(3, '0')
      return `${lineNo}  ${cleaned}`
    })
    .join('\n')

  return { text: pretty, lines: lines.length, chars: normalized.length }
}
