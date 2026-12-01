export function resolveAppLanguage(labels, deviceLanguage, storage) {
  try {
    const saved = storage?.getItem('dspLanguage');
    if (Object.hasOwn(labels, saved)) return saved;
  } catch { /* Storage can be disabled. */ }
  const detected = String(deviceLanguage || 'en').split(/[-_]/, 1)[0].toLowerCase();
  return Object.hasOwn(labels, detected) ? detected : 'en';
}

export function saveAppLanguage(language, storage) {
  try { storage?.setItem('dspLanguage', language); }
  catch { /* The in-memory selection still works. */ }
}
