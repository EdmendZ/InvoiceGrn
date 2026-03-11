import { Navigate, Route, Routes } from 'react-router-dom'
import NavBar from './components/NavBar'
import ComparePage from './pages/ComparePage'
import BenchmarkPage from './pages/BenchmarkPage'
import InvoiceOnlyReviewPage from './pages/InvoiceOnlyReviewPage'

export default function App() {
  return (
    <div className="app-shell">
      <NavBar />
      <Routes>
        <Route path="/" element={<ComparePage />} />
        <Route path="/benchmark" element={<BenchmarkPage />} />
        <Route path="/invoice-only-review" element={<InvoiceOnlyReviewPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </div>
  )
}
