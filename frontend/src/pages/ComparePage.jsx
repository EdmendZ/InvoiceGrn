import { useMemo, useState } from 'react'
import { postForm, postJson } from '../lib/api'
import { formatOcrText } from '../lib/ocr'

const emptyLine = { lineNo: '', skuCode: '', itemDescription: '', quantity: '', uom: '', unitPrice: '', lineAmount: '' }

function newId() {
  return `${Date.now()}_${Math.random().toString(16).slice(2)}`
}

function normalizeRow(row) {
  return {
    lineNo: (row.lineNo || '').trim(),
    skuCode: (row.skuCode || '').trim(),
    itemDescription: (row.itemDescription || '').trim(),
    quantity: Number.parseFloat(String(row.quantity || '0').trim()) || 0,
    uom: (row.uom || '').trim(),
    unitPrice: Number.parseFloat(String(row.unitPrice || '0').trim()) || 0,
    lineAmount: Number.parseFloat(String(row.lineAmount || '0').trim()) || 0,
  }
}

const demoInvoice = [
  { lineNo: '1', skuCode: 'APL-001', itemDescription: 'Apple Gala 10kg', quantity: '3', uom: 'ctn', unitPrice: '42.0', lineAmount: '126.0' },
  { lineNo: '2', skuCode: 'POT-010', itemDescription: 'Potato 20kg', quantity: '2', uom: 'bag', unitPrice: '36.5', lineAmount: '73.0' },
]

const demoGrn = [
  { lineNo: 'A', skuCode: 'APL-001', itemDescription: 'Apples Gala 10 kg', quantity: '3', uom: 'ctn', unitPrice: '42.0', lineAmount: '126.0' },
  { lineNo: 'B', skuCode: 'POT-010', itemDescription: 'Potato 20kg', quantity: '1.8', uom: 'bag', unitPrice: '36.5', lineAmount: '65.7' },
]

function LineTable({ title, rows, onChange, onAdd }) {
  return (
    <>
      <h4>{title}</h4>
      <table>
        <thead><tr><th>lineNo</th><th>skuCode</th><th>itemDescription</th><th>quantity</th><th>uom</th><th>unitPrice</th><th>lineAmount</th><th>Action</th></tr></thead>
        <tbody>
          {rows.map((row, idx) => (
            <tr key={row.id}>
              {['lineNo', 'skuCode', 'itemDescription', 'quantity', 'uom', 'unitPrice', 'lineAmount'].map((key) => (
                <td key={key}><input value={row[key]} onChange={(e) => onChange(row.id, key, e.target.value)} /></td>
              ))}
              <td><button type="button" onClick={() => onChange(row.id, '__delete__', '')}>Delete</button></td>
            </tr>
          ))}
        </tbody>
      </table>
      <button type="button" onClick={onAdd}>+ Add Line</button>
    </>
  )
}

export default function ComparePage() {
  const [invoiceRows, setInvoiceRows] = useState(demoInvoice.map((r) => ({ id: newId(), ...r })))
  const [grnRows, setGrnRows] = useState(demoGrn.map((r) => ({ id: newId(), ...r })))
  const [form, setForm] = useState({ supplierName: 'E Fresh Pty Ltd', outletName: 'Miso Hungry - Adelaide St', invoiceNo: 'F48564048', invoiceDate: '2026-01-05', dueDate: '2026-01-05', totalAmount: '211.45' })
  const [out, setOut] = useState('Waiting for submission...')
  const [diff, setDiff] = useState('Waiting for submission...')
  const [summary, setSummary] = useState({})
  const [ocrInvoice, setOcrInvoice] = useState({ meta: 'Waiting for submission...', text: 'Waiting for submission...' })
  const [ocrGrn, setOcrGrn] = useState({ meta: 'Waiting for submission...', text: 'Waiting for submission...' })
  const [extractOut, setExtractOut] = useState('Waiting for submission...')
  const [extractRaw, setExtractRaw] = useState({ meta: 'Waiting for submission...', text: 'Waiting for submission...' })
  const [extractLines, setExtractLines] = useState([])

  const updateRows = (setter) => (id, key, value) => {
    setter((prev) => {
      if (key === '__delete__') return prev.filter((r) => r.id !== id)
      return prev.map((r) => (r.id === id ? { ...r, [key]: value } : r))
    })
  }

  const tableRows = (rows) => rows.map(normalizeRow).filter((r) => r.skuCode || r.itemDescription || r.quantity || r.lineAmount)

  const kpi = useMemo(() => {
    const decision = summary.decision || (summary.pass ? 'AUTO_PASS' : 'REVIEW')
    return [
      ['decision', decision, decision === 'AUTO_PASS' ? 'ok' : 'bad'],
      ['mode', summary.mode || 'two-way'],
      ['matched', summary.matched_lines ?? '-'],
      ['invoice_lines', summary.invoice_lines ?? '-'],
      ['grn_lines', summary.grn_lines ?? '-'],
      ['discrepancy', summary.discrepancy_count ?? '-', (summary.discrepancy_count || 0) > 0 ? 'bad' : 'ok'],
      ['invoice_ocr_ms', summary.invoiceOcrMs ?? '-'],
      ['grn_ocr_ms', summary.grnOcrMs ?? '-'],
      ['compare_ms', summary.compareMs ?? '-'],
      ['total_ms', summary.totalMs ?? '-'],
    ]
  }, [summary])

  const renderOcr = (payload) => {
    if (payload?.invoiceRawText || payload?.grnRawText) {
      const inv = formatOcrText(payload.invoiceRawText || '')
      const grn = formatOcrText(payload.grnRawText || '')
      setOcrInvoice({ meta: `Invoice OCR · Lines: ${inv.lines} · Chars: ${inv.chars}`, text: inv.text })
      setOcrGrn({ meta: `GRN OCR · Lines: ${grn.lines} · Chars: ${grn.chars}`, text: grn.text })
    } else {
      setOcrInvoice({ meta: 'No OCR text in current mode', text: '(N/A for current mode)' })
      setOcrGrn({ meta: 'No OCR text in current mode', text: '(N/A for current mode)' })
    }
  }

  const renderResult = (result, rawPayload) => {
    setOut(JSON.stringify(rawPayload || result, null, 2))
    const discrepancies = result?.discrepancies || []
    setDiff(discrepancies.length ? JSON.stringify(discrepancies, null, 2) : 'No discrepancies')
    setSummary({ ...(result?.summary || {}), mode: result?.mode || result?.summary?.mode, invoiceOcrMs: rawPayload?.invoiceOcrMs, grnOcrMs: rawPayload?.grnOcrMs, compareMs: rawPayload?.compareMs, totalMs: rawPayload?.totalMs })
  }

  const submitOcrForm = async (e, apiPath) => {
    e.preventDefault()
    const fd = new FormData(e.currentTarget)
    if (!fd.get('invoice') || !fd.get('grn')) return
    try {
      setOut('Processing...')
      const payload = await postForm(apiPath, fd)
      renderOcr(payload)
      renderResult(payload?.result ? payload.result : payload, payload)
    } catch (err) {
      setOut(String(err.message || err))
    }
  }

  const submitZeemartCompare = async () => {
    const payload = {
      supplierName: form.supplierName,
      outletName: form.outletName,
      invoiceNo: form.invoiceNo,
      invoiceDate: form.invoiceDate,
      dueDate: form.dueDate,
      currency: 'AUD',
      totalAmount: Number.parseFloat(form.totalAmount || '0') || 0,
      invoiceLines: tableRows(invoiceRows),
      grnLines: tableRows(grnRows),
    }
    try {
      setOut('Processing...')
      const data = await postJson('/api/compare-zeemart', payload)
      renderOcr(null)
      renderResult(data, data)
    } catch (err) {
      setOut(String(err.message || err))
    }
  }

  const submitExtractForm = async (e) => {
    e.preventDefault()
    const fd = new FormData(e.currentTarget)
    if (!fd.get('file')) return
    try {
      setExtractOut('Processing...')
      const payload = await postForm('/api/extract-fields', fd)
      const extracted = payload?.extracted || {}
      setExtractOut(JSON.stringify(extracted, null, 2))
      setExtractLines(extracted?.lines || [])
      const fmt = formatOcrText(payload?.rawText || '')
      setExtractRaw({ meta: `Lines: ${fmt.lines} · Chars: ${fmt.chars}`, text: fmt.text })
    } catch (err) {
      setExtractOut(String(err.message || err))
    }
  }

  return (
    <>
      <div className="card">
        <h3>Mode A1: Tesseract OCR (Standalone)</h3>
        <form onSubmit={(e) => submitOcrForm(e, '/api/compare-tesseract')}>
          <label>Invoice File</label><input type="file" name="invoice" required />
          <label>GRN File</label><input type="file" name="grn" required />
          <button type="submit">Upload & Compare (/api/compare-tesseract)</button>
        </form>
      </div>

      <div className="card">
        <h3>Mode A2: Model OCR (Standalone)</h3>
        <form onSubmit={(e) => submitOcrForm(e, '/api/compare-model')}>
          <label>Invoice File</label><input type="file" name="invoice" required />
          <label>GRN File</label><input type="file" name="grn" required />
          <label>Model Engine</label>
          <select name="model_engine"><option value="openai-vision">openai-vision</option><option value="qwen-vision">qwen-vision</option><option value="gemini-vision">gemini-vision</option></select>
          <button type="submit">Upload & Compare (/api/compare-model)</button>
        </form>
      </div>

      <div className="card">
        <h3>Mode A3: Textract OCR (Standalone)</h3>
        <form onSubmit={(e) => submitOcrForm(e, '/api/compare-textract')}>
          <label>Invoice File</label><input type="file" name="invoice" required />
          <label>GRN File</label><input type="file" name="grn" required />
          <button type="submit">Upload & Compare (/api/compare-textract)</button>
        </form>
      </div>

      <div className="card">
        <h3>Mode C: Single File Field Extraction (Invoice / GRN)</h3>
        <form onSubmit={submitExtractForm}>
          <label>Document File</label><input type="file" name="file" required />
          <label>Document Type</label><select name="doc_type"><option value="invoice">invoice</option><option value="grn">grn</option></select>
          <label>OCR Engine</label><select name="ocr_engine"><option value="tesseract">tesseract</option><option value="textract">textract</option><option value="openai-vision">openai-vision</option><option value="qwen-vision">qwen-vision</option><option value="gemini-vision">gemini-vision</option></select>
          <button type="submit">Extract Fields (/api/extract-fields)</button>
        </form>
        <h4>Extracted Fields (Table)</h4>
        {extractLines.length ? <table><thead><tr><th>lineNo</th><th>skuCode</th><th>itemDescription</th><th>quantity</th><th>unitPrice</th><th>lineAmount</th><th>gstRate%</th><th>gstAmount</th><th>gstRateValid</th></tr></thead><tbody>{extractLines.map((r, idx) => <tr key={idx}><td>{r.lineNo ?? ''}</td><td>{r.skuCode ?? ''}</td><td>{r.itemDescription ?? ''}</td><td>{r.quantity ?? ''}</td><td>{r.unitPrice ?? ''}</td><td>{r.lineAmount ?? ''}</td><td>{r.gstRate ?? ''}</td><td>{r.gstAmount ?? ''}</td><td>{String(r.gstRateValid ?? '')}</td></tr>)}</tbody></table> : <div id="extractTable">No extracted line items</div>}
        <h4>Extracted Fields (JSON)</h4><pre>{extractOut}</pre>
        <h4>Extract Raw OCR Text (Formatted)</h4>
        <div className="ocr-meta">{extractRaw.meta}</div>
        <pre>{extractRaw.text}</pre>
      </div>

      <div className="card">
        <h3>Mode B: Zeemart Field Table Compare (Recommended)</h3>
        <div className="grid">
          {Object.entries({ supplierName: 'Supplier', outletName: 'Outlet', invoiceNo: 'Invoice No.', invoiceDate: 'Invoice Date', dueDate: 'Due Date', totalAmount: 'Total' }).map(([key, label]) => (
            <div key={key}><label>{label}</label><input value={form[key]} onChange={(e) => setForm((p) => ({ ...p, [key]: e.target.value }))} /></div>
          ))}
        </div>
        <LineTable title="Invoice Lines" rows={invoiceRows} onChange={updateRows(setInvoiceRows)} onAdd={() => setInvoiceRows((p) => [...p, { id: newId(), ...emptyLine }])} />
        <LineTable title="GRN Lines" rows={grnRows} onChange={updateRows(setGrnRows)} onAdd={() => setGrnRows((p) => [...p, { id: newId(), ...emptyLine }])} />
        <button type="button" onClick={submitZeemartCompare}>Submit /api/compare-zeemart (Two-way)</button>
      </div>

      <h3>Summary</h3>
      <div className="summary">{kpi.map(([k, v, c]) => <div className="kpi" key={k}><div>{k}</div><strong className={c || ''}>{String(v)}</strong></div>)}</div>
      <h3>Discrepancy Details</h3><pre>{diff}</pre>
      <h3>OCR Results (Per Image)</h3>
      <div className="ocr-grid">
        <div className="ocr-box"><h4>Invoice OCR</h4><div className="ocr-meta">{ocrInvoice.meta}</div><pre className="ocr-pre">{ocrInvoice.text}</pre></div>
        <div className="ocr-box"><h4>GRN OCR</h4><div className="ocr-meta">{ocrGrn.meta}</div><pre className="ocr-pre">{ocrGrn.text}</pre></div>
      </div>
      <h3>Raw Response</h3><pre>{out}</pre>
    </>
  )
}
