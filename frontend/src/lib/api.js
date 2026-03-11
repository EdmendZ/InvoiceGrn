export function unwrapEnvelope(resp) {
  if (resp && typeof resp === 'object' && Object.prototype.hasOwnProperty.call(resp, 'ok') && Object.prototype.hasOwnProperty.call(resp, 'data')) {
    return resp.data
  }
  return resp
}

function normalizeError(err, fallback = 'Request failed') {
  if (!err) return fallback
  if (typeof err === 'string') return err
  if (err.message) return err.message
  return String(err)
}

async function request(path, options = {}) {
  const response = await fetch(path, options)
  let data = null
  try {
    data = await response.json()
  } catch {
    if (!response.ok) throw new Error(`HTTP ${response.status}`)
    return null
  }
  if (!response.ok) {
    const msg = data?.message || data?.error || `HTTP ${response.status}`
    throw new Error(msg)
  }
  return unwrapEnvelope(data)
}

export async function postJson(path, payload) {
  try {
    return await request(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    })
  } catch (err) {
    throw new Error(normalizeError(err))
  }
}

export async function postForm(path, formData) {
  try {
    return await request(path, { method: 'POST', body: formData })
  } catch (err) {
    throw new Error(normalizeError(err))
  }
}

export async function getJson(path) {
  try {
    return await request(path)
  } catch (err) {
    throw new Error(normalizeError(err))
  }
}
