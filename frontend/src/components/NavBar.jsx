import { Link, useLocation } from 'react-router-dom'

const links = [
  { to: '/', label: 'Compare' },
  { to: '/benchmark', label: '3-Model Benchmark' },
  { to: '/invoice-only-review', label: 'Invoice Only Review (Qwen)' },
]

export default function NavBar() {
  const { pathname } = useLocation()
  return (
    <p className="top-nav">
      {links.map((link, idx) => (
        <span key={link.to}>
          <Link className={pathname === link.to ? 'active-link' : ''} to={link.to}>{link.label}</Link>
          {idx < links.length - 1 ? ' | ' : ''}
        </span>
      ))}
    </p>
  )
}
