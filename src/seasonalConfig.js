// Only declarative, bundled decorative themes are supported. No remote code.
export const SEASONAL_CONFIG_URL = 'https://dartscore-pro.vercel.app/seasonal-decoration-v1.json';
export const SEASONAL_CACHE_KEY = 'dsp-seasonal-config-v1';
export const DEFAULT_SEASON = Object.freeze({
  version: 1, enabled: true, theme: 'christmas',
  startsAt: '2026-12-01T00:00:00Z', endsAt: '2027-01-06T23:00:00Z'
});
const themes = new Set(['christmas','easter']);
export function validateSeason(value) {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
  if (Object.keys(value).some(k => !['version','enabled','theme','startsAt','endsAt'].includes(k))) return null;
  if (value.version !== 1 || typeof value.enabled !== 'boolean') return null;
  if (!value.enabled) return {version:1,enabled:false};
  if (!themes.has(value.theme)) return null;
  const iso = s => typeof s === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/.test(s) && Number.isFinite(Date.parse(s)) && new Date(s).toISOString() === s.replace('Z','.000Z');
  if (!iso(value.startsAt) || !iso(value.endsAt)) return null;
  const start = Date.parse(value.startsAt), end = Date.parse(value.endsAt);
  if (end <= start || end-start > 90*86400000) return null;
  return {version:1,enabled:true,theme:value.theme,startsAt:value.startsAt,endsAt:value.endsAt};
}
export function activeTheme(config, now=Date.now()) {
  return config?.enabled && now >= Date.parse(config.startsAt) && now < Date.parse(config.endsAt) ? config.theme : null;
}
export function loadSeason(storage) {
  try { const cached = validateSeason(JSON.parse(storage?.getItem(SEASONAL_CACHE_KEY) || 'null')); if(cached) return cached; } catch {}
  return DEFAULT_SEASON;
}
export const seasonalGreetings = {
 christmas: {cs:'Krásné Vánoce!',en:'Merry Christmas!',de:'Frohe Weihnachten!',fr:'Joyeux Noël !',es:'¡Feliz Navidad!',nl:'Fijne kerstdagen!',ru:'С Рождеством!',zh:'圣诞快乐！'},
 easter: {cs:'Veselé Velikonoce!',en:'Happy Easter!',de:'Frohe Ostern!',fr:'Joyeuses Pâques !',es:'¡Felices Pascuas!',nl:'Vrolijk Pasen!',ru:'С Пасхой!',zh:'复活节快乐！'}
};
