const url = process.env.BACKEND_HEALTH_URL || 'http://localhost:8080/api/invoice-only/folders';

try {
  const res = await fetch(url);
  const text = await res.text();
  if (!res.ok) {
    console.error(`[backend-check] FAIL ${res.status} ${res.statusText}`);
    console.error(text.slice(0, 500));
    process.exit(1);
  }
  console.log(`[backend-check] OK ${url}`);
  process.exit(0);
} catch (e) {
  console.error('[backend-check] ERROR cannot reach backend:', e.message);
  process.exit(1);
}
