import { useEffect, useState } from 'react'
import { getJson, postJson } from '../lib/api'

export default function InvoiceOnlyReviewPage() {
  const [folders, setFolders] = useState([])
  const [folder, setFolder] = useState('invoice_only')
  const [samples, setSamples] = useState([])
  const [sample, setSample] = useState('')
  const [status, setStatus] = useState('')
  const [result, setResult] = useState(null)
  const [zoom, setZoom] = useState(100)
  const [comment, setComment] = useState('')
  const [fbStatus, setFbStatus] = useState('')

  useEffect(() => {
    getJson('/api/invoice-only/folders').then((d) => {
      const list = d?.folders || []
      setFolders(list)
      const next = d?.defaultFolder || list[0] || 'invoice_only'
      setFolder(next)
    }).catch((err) => setStatus(String(err.message || err)))
  }, [])

  useEffect(() => {
    if (!folder) return
    getJson(`/api/invoice-only/samples?folder=${encodeURIComponent(folder)}`).then((d) => {
      const list = d?.samples || []
      setSamples(list)
      setSample(list[0]?.filename || '')
    }).catch((err) => setStatus(String(err.message || err)))
  }, [folder])

  const runQwen = async () => {
    if (!sample) return
    setStatus('Running OCR...')
    try {
      const d = await postJson(`/api/invoice-only/run-qwen/${encodeURIComponent(sample)}?folder=${encodeURIComponent(folder)}`, {})
      setResult(d)
      setStatus(`Done ${d?.totalMs || 0}ms, tokens=${d?.totalTokens || 0}`)
      setFbStatus('')
    } catch (err) {
      setStatus(String(err.message || err))
    }
  }

  const feedback = async (rating) => {
    if (!sample || !result) return
    setFbStatus('Saving feedback...')
    try {
      const d = await postJson(`/api/invoice-only/feedback/${encodeURIComponent(sample)}?folder=${encodeURIComponent(folder)}`, {
        rating,
        comment,
        totalMs: result?.totalMs || 0,
        totalTokens: result?.totalTokens || 0,
      })
      setFbStatus(`Saved: ${d?.rating || rating}`)
    } catch (err) {
      setFbStatus(String(err.message || err))
    }
  }

  const ex = result?.extracted || {}
  const hd = ex?.header || {}

  return (
    <div className="dark-wrap">
      <h2>Invoice Extraction</h2>
      <div className="card top">
        <span>Folder:</span><select value={folder} onChange={(e) => setFolder(e.target.value)}>{folders.map((f) => <option key={f} value={f}>{f}</option>)}</select>
        <span>Sample:</span><select value={sample} onChange={(e) => setSample(e.target.value)}>{samples.map((s) => <option key={s.filename} value={s.filename}>{s.filename}</option>)}</select>
        <button className="btn" onClick={runQwen}>Run Qwen OCR</button>
        <span>Zoom:</span>
        <button onClick={() => setZoom((z) => Math.max(30, z - 10))}>-</button>
        <input type="range" min="30" max="220" value={zoom} onChange={(e) => setZoom(Number(e.target.value))} style={{ width: 140 }} />
        <button onClick={() => setZoom((z) => Math.min(220, z + 10))}>+</button>
        <span className="hint">{zoom}%</span>
        <span className="hint">{status}</span>
      </div>

      <div className="layout">
        <div className="card">
          <h3>Source Image</h3>
          <div className="img-box"><img src={sample ? `/api/invoice-only/image/${encodeURIComponent(sample)}?folder=${encodeURIComponent(folder)}` : ''} style={{ width: `${zoom}%` }} /></div>
          <div className="hint">{sample ? `${folder}/${sample}` : 'No sample selected'}</div>
        </div>

        <div className="card">
          <h3>Structured Output</h3>
          <div className="head-grid">
            {Object.entries({ soldTo: 'Sold To', deliverTo: 'Deliver To', phone: 'Phone', orderNumber: 'Order Number', invoiceNumber: 'Invoice Number', paymentTerms: 'Payment Terms', deliveryDate: 'Delivery Date', deliveryDocketNumber: 'Delivery Docket Number', buyerAbn: 'Buyer ABN', vendorName: 'Supplier Name', abn: 'Supplier ABN', invoiceNo: 'Invoice No', invoiceDate: 'Invoice Date', dueDate: 'Due Date', poNumber: 'PO Number', vendorPhone: 'Supplier Phone', vendorEmail: 'Supplier Email', deliveryAddress: 'Delivery Address', billingAddress: 'Billing Address', discount: 'Credit Applied', subtotalExGst: 'Subtotal Ex GST', gstAmount: 'Total GST', totalInclGst: 'Total Amount Inc GST' }).map(([k, v]) => (<><div className="k" key={`${k}_k`}>{v}</div><div className="v" key={`${k}_v`}>{hd[k]?.toString().trim() || '-'}</div></>))}
            <div className="k">Line Count</div><div className="v">{ex.lineCount ?? '-'}</div>
          </div>

          <h4>Line Items</h4>
          {ex?.lines?.length ? <table><thead><tr><th>#</th><th>SKU</th><th>Description</th><th>Quantity</th><th>UOM</th><th>Unit Price</th><th>Line Subtotal</th></tr></thead><tbody>{ex.lines.map((r, idx) => <tr key={idx}><td>{r.lineNo || ''}</td><td>{r.skuCode || ''}</td><td>{r.itemDescription || ''}</td><td>{r.quantity || ''}</td><td>{r.uom || ''}</td><td>{r.unitPrice || ''}</td><td>{r.lineAmount || ''}</td></tr>)}</tbody></table> : <div className="hint">No line items detected</div>}

          <h4>Qwen Extracted JSON</h4><pre>{result ? JSON.stringify(result.extracted || {}, null, 2) : 'Not run yet'}</pre>
          <h4>AU Standard Fields</h4><pre>{result ? JSON.stringify((result.extracted || {}).auStandard || {}, null, 2) : 'Not run yet'}</pre>
        </div>

        <div className="card">
          <h3>Human Feedback</h3>
          <div className="top" style={{ padding: 0, gap: 8 }}>
            <button onClick={() => feedback('good')}>Good</button>
            <button onClick={() => feedback('fair')}>Fair</button>
            <button onClick={() => feedback('poor')}>Poor</button>
          </div>
          <div className="hint" style={{ margin: '8px 0' }}>Optional comment:</div>
          <textarea value={comment} onChange={(e) => setComment(e.target.value)} placeholder="Example: ABN missed one digit" />
          <div className="hint" style={{ marginTop: 6 }}>{fbStatus}</div>
          <h4>OCR Raw Text</h4><pre>{result?.rawText || 'Not run yet'}</pre>
        </div>
      </div>
    </div>
  )
}
