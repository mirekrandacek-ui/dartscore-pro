import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const read = (path) => readFileSync(new URL('../' + path, import.meta.url), 'utf8');
const gradle = read('app/build.gradle');
const banner = read('app/src/main/java/com/randis2288/dartscorepro/MainWebViewActivity.java');
const interstitial = read('app/src/main/java/com/randis2288/dartscorepro/AdMobInterstitialManager.java');

test('Liftoff adapter is matched to the existing Google Mobile Ads SDK', () => {
  assert.match(gradle, /com\.google\.android\.gms:play-services-ads:24\.9\.0/);
  assert.match(gradle, /com\.google\.ads\.mediation:vungle:7\.7\.0\.1/);
  assert.match(gradle, /com\.unity3d\.ads:unity-ads:4\.16\.6/);
  assert.match(gradle, /com\.google\.ads\.mediation:unity:4\.16\.6\.0/);
  assert.match(gradle, /com\.google\.ads\.mediation:facebook:6\.21\.0\.1/);
  assert.match(gradle, /com\.google\.android\.ump:user-messaging-platform:4\.0\.0/);
});

test('Existing AdMob banner and interstitial requests remain the integration entry points', () => {
  assert.match(banner, /new AdView\(this\)/);
  assert.match(banner, /adView\.loadAd\(new AdRequest\.Builder\(\)\.build\(\)\)/);
  assert.match(interstitial, /InterstitialAd\.load\(/);
  assert.match(interstitial, /new AdRequest\.Builder\(\)\.build\(\)/);
});
