import test from 'node:test';
import assert from 'node:assert/strict';
import {DEFAULT_SEASON,validateSeason,activeTheme,loadSeason,seasonalGreetings,SEASONAL_CONFIG_URL} from '../src/seasonalConfig.js';
test('Christmas is active only through Jan 6 local time',()=>{
 assert.deepEqual(validateSeason(DEFAULT_SEASON),DEFAULT_SEASON);
 assert.equal(activeTheme(DEFAULT_SEASON,Date.parse('2026-12-04T14:00:00Z')),'christmas');
 assert.equal(activeTheme(DEFAULT_SEASON,Date.parse('2027-01-06T22:59:59Z')),'christmas');
 assert.equal(activeTheme(DEFAULT_SEASON,Date.parse('2027-01-06T23:00:00Z')),null);
 assert.equal(activeTheme(DEFAULT_SEASON,Date.parse('2026-11-30T23:59:59Z')),null);
});
test('remote off survives offline and does not restore default',()=>{
 const off=validateSeason({version:1,enabled:false});
 assert.equal(activeTheme(off,Date.parse('2026-12-24T12:00:00Z')),null);
 assert.deepEqual(loadSeason({getItem:()=>JSON.stringify(off)}),off);
 assert.deepEqual(loadSeason({getItem:()=>'{broken'}),DEFAULT_SEASON);
});
test('only allowlisted themes and strict bounded dates; no executable data',()=>{
 const bad=[{...DEFAULT_SEASON,theme:'remote-js'},{...DEFAULT_SEASON,script:'x'},{...DEFAULT_SEASON,endsAt:'2030-01-01T00:00:00Z'},{...DEFAULT_SEASON,startsAt:'2026-02-30T00:00:00Z'},{...DEFAULT_SEASON,enabled:'true'},null];
 for(const v of bad)assert.equal(validateSeason(v),null);
 const easter=validateSeason({version:1,enabled:true,theme:'easter',startsAt:'2027-03-22T00:00:00Z',endsAt:'2027-04-06T00:00:00Z'});
 assert.equal(activeTheme(easter,Date.parse('2027-03-28T00:00:00Z')),'easter');
 assert.equal(activeTheme(easter,Date.parse('2027-04-06T00:00:00Z')),null);
 for(const theme of ['christmas','easter'])assert.deepEqual(Object.keys(seasonalGreetings[theme]).sort(),['cs','de','en','es','fr','nl','ru','zh']);
 assert.match(SEASONAL_CONFIG_URL,/^https:\/\/dartscore-pro\.vercel\.app\/seasonal-decoration-v1\.json$/);
});
