import { Link, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { useAuth } from './auth.jsx';
import AuthPage from './pages/AuthPage.jsx';
import DashboardPage from './pages/DashboardPage.jsx';
import MonitorPage from './pages/MonitorPage.jsx';
import StatusPage from './pages/StatusPage.jsx';

function RequireAuth({ children }) {
  const { user, loading } = useAuth();
  const location = useLocation();
  if (loading) return <div className="page-loading">Loading…</div>;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  return children;
}

function NavBar() {
  const { user, logout } = useAuth();
  return (
    <header className="navbar">
      <Link to="/" className="brand"><span className="brand-mark">⌁</span> API Health Monitor</Link>
      {user && (
        <nav className="nav-right">
          <Link to={`/status/${user.statusSlug}`} target="_blank" className="small">Public status page ↗</Link>
          <span className="muted small">{user.displayName}</span>
          <button className="btn btn-ghost" onClick={logout}>Log out</button>
        </nav>
      )}
    </header>
  );
}

export default function App() {
  const { pathname } = useLocation();
  const isStatusPage = pathname.startsWith('/status/');
  return (
    <>
      {!isStatusPage && <NavBar />}
      <main className="container">
        <Routes>
          <Route path="/login" element={<AuthPage mode="login" />} />
          <Route path="/register" element={<AuthPage mode="register" />} />
          <Route path="/status/:slug" element={<StatusPage />} />
          <Route path="/" element={<RequireAuth><DashboardPage /></RequireAuth>} />
          <Route path="/monitors/:id" element={<RequireAuth><MonitorPage /></RequireAuth>} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
    </>
  );
}
