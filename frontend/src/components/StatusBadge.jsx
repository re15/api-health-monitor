// Status colour is never the only signal: every badge has an icon and a text label.
const META = {
  UP: { icon: '●', label: 'Up', cls: 'up' },
  DOWN: { icon: '▲', label: 'Down', cls: 'down' },
  PENDING: { icon: '◌', label: 'Pending', cls: 'pending' },
  PAUSED: { icon: '❚❚', label: 'Paused', cls: 'paused' },
};

export default function StatusBadge({ status, large = false }) {
  const meta = META[status] || META.PENDING;
  return (
    <span className={`status status-${meta.cls}${large ? ' status-large' : ''}`}>
      <span aria-hidden>{meta.icon}</span> {meta.label}
    </span>
  );
}
