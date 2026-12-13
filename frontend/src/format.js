export function timeAgo(iso) {
  if (!iso) return 'never';
  const seconds = Math.round((Date.now() - new Date(iso).getTime()) / 1000);
  if (seconds < 0) return `in ${formatDuration(-seconds)}`;
  if (seconds < 5) return 'just now';
  return `${formatDuration(seconds)} ago`;
}

export function formatDuration(totalSeconds) {
  const s = Math.max(0, Math.round(totalSeconds));
  if (s < 60) return `${s}s`;
  const m = Math.floor(s / 60);
  if (m < 60) return `${m}m`;
  const h = Math.floor(m / 60);
  if (h < 48) return `${h}h ${m % 60}m`;
  return `${Math.floor(h / 24)}d ${h % 24}h`;
}

export const formatInterval = (seconds) =>
  seconds % 3600 === 0 ? `${seconds / 3600}h` : seconds % 60 === 0 ? `${seconds / 60}m` : `${seconds}s`;

export const formatPercent = (v) => (v === null || v === undefined ? '—' : `${v.toFixed(2)}%`);
export const formatMs = (v) => (v === null || v === undefined ? '—' : `${Math.round(v)} ms`);

const dateTime = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
const timeOnly = new Intl.DateTimeFormat(undefined, { hour: '2-digit', minute: '2-digit' });
const dayOnly = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short' });
const dayHour = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', hour: '2-digit' });
export const formatDateTime = (iso) => dateTime.format(new Date(iso));
export const formatTick = (iso, range) =>
  (range === '24h' ? timeOnly : range === '7d' ? dayHour : dayOnly).format(new Date(iso));
export const formatDay = (isoDate) => dayOnly.format(new Date(`${isoDate}T00:00:00Z`));

export const hostOf = (url) => {
  try {
    return new URL(url).host;
  } catch {
    return url;
  }
};
