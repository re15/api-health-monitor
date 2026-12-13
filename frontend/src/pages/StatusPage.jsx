import { useEffect, useState } from 'react';
import { useParams } from 'react-router-dom';
import { api } from '../api.js';
import { formatDateTime, formatDuration, formatPercent } from '../format.js';
import Alert from '../components/Alert.jsx';
import StatusBadge from '../components/StatusBadge.jsx';
import UptimeBars from '../components/UptimeBars.jsx';

const OVERALL = {
  OPERATIONAL: { icon: '✓', text: 'All systems operational', cls: 'good' },
  PARTIAL_OUTAGE: { icon: '▲', text: 'Partial outage', cls: 'warning' },
  MAJOR_OUTAGE: { icon: '▲', text: 'Major outage', cls: 'critical' },
};

export default function StatusPage() {
  const { slug } = useParams();
  const [page, setPage] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    const load = () => api(`/api/public/status/${encodeURIComponent(slug)}`).then(setPage).catch(setError);
    load();
    const timer = setInterval(load, 60000);
    return () => clearInterval(timer);
  }, [slug]);

  if (error) return <div className="status-page"><Alert error={error} /></div>;
  if (!page) return <div className="status-page muted">Loading status…</div>;
  const overall = OVERALL[page.overall];

  return (
    <div className="status-page stack-lg">
      <h1>{page.title}</h1>
      <div className={`overall overall-${overall.cls}`}><span aria-hidden>{overall.icon}</span> {overall.text}</div>
      <section className="card">
        {page.monitors.length === 0 && <p className="muted">No public monitors.</p>}
        {page.monitors.map((m) => (
          <div key={m.name} className="status-row">
            <div className="row-between">
              <strong>{m.name}</strong>
              <StatusBadge status={m.status} />
            </div>
            <UptimeBars days={m.days} />
            <div className="row-between small muted">
              <span>30 days ago</span><span>{formatPercent(m.uptime30d)} uptime</span><span>Today</span>
            </div>
          </div>
        ))}
      </section>
      <section className="card">
        <h3>Recent incidents</h3>
        {page.recentIncidents.length === 0 && <p className="muted">No incidents in the last 30 days.</p>}
        <ul className="list">
          {page.recentIncidents.map((i) => (
            <li key={i.id} className="list-row">
              <div><strong>{i.monitorName}</strong>
                <div className="muted small">{i.open ? 'Investigating: service is not responding correctly' : 'Resolved'}</div></div>
              <div className="right small muted">{formatDateTime(i.startedAt)} · {formatDuration(i.durationSeconds)}</div>
            </li>
          ))}
        </ul>
      </section>
      <p className="muted small center">Updated {formatDateTime(page.generatedAt)} · Powered by API Health Monitor</p>
    </div>
  );
}
