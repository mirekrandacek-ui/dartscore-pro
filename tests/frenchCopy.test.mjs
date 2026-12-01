import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { frenchCopy } from '../src/frenchCopy.js';
import { resolveAppLanguage, saveAppLanguage } from '../src/appLanguage.js';
import { statisticsCopy, teamStatisticsCopy, teamManagementCopy } from '../src/statisticsCopy.js';

test('French includes every key from the English UI dictionary', () => {
  const source = readFileSync(new URL('../src/App.jsx', import.meta.url), 'utf8');
  const english = runInNewContext(`(${source.match(/\n  en: (\{[\s\S]*?\n    \}),\r?\n  de:/)[1]})`);
  assert.deepEqual(Object.keys(frenchCopy).sort(), Object.keys(english).sort());
  assert.ok(Object.values(frenchCopy).every(value => value.trim()));
});

test('French statistics packs preserve keys and confirmation placeholders', () => {
  for (const getCopy of [statisticsCopy, teamStatisticsCopy, teamManagementCopy]) {
    assert.deepEqual(Object.keys(getCopy('fr')).sort(), Object.keys(getCopy('en')).sort());
    assert.notDeepEqual(getCopy('fr'), getCopy('en'));
  }
  assert.match(statisticsCopy('fr').warning, /\{count\}.*\{period\}/);
});

test('French device locales select French; the manual selection persists and wins over detection', () => {
  const labels = { en:'English', fr:'Français', cs:'Čeština' };
  const saved = new Map();
  const storage = { getItem: key => saved.get(key), setItem: (key, value) => saved.set(key, value) };
  assert.equal(resolveAppLanguage(labels, 'fr-FR', storage), 'fr');
  assert.equal(resolveAppLanguage(labels, 'fr-CA', storage), 'fr');
  saveAppLanguage('fr', storage);
  assert.equal(resolveAppLanguage(labels, 'cs-CZ', storage), 'fr');
  saveAppLanguage('invalid', storage);
  assert.equal(resolveAppLanguage(labels, 'xx-YY', storage), 'en');
  const blocked = { getItem() { throw new Error('blocked'); }, setItem() { throw new Error('blocked'); } };
  assert.equal(resolveAppLanguage(labels, 'fr-FR', blocked), 'fr');
  assert.doesNotThrow(() => saveAppLanguage('fr', blocked));
});
