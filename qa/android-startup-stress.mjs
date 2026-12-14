import { execFileSync, spawn } from 'node:child_process';
import { mkdirSync, writeFileSync, openSync, closeSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

const serial = process.env.ANDROID_SERIAL;
if (!serial) throw new Error('Set ANDROID_SERIAL explicitly; this test never chooses a device');
const pkg = 'com.randis2288.dartscorepro';
const version = process.env.DARTSCORE_EXPECTED_VERSION || '105';
const coldCount = Number(process.env.DARTSCORE_COLD_STARTS || 50);
const warmCount = Number(process.env.DARTSCORE_WARM_STARTS || 30);
const dir = process.env.DARTSCORE_EVIDENCE_DIR || 'build/android-startup-stress';
mkdirSync(dir, { recursive: true });
const adbBin = process.env.ADB_PATH || 'adb';
const adb = (...args) => execFileSync(adbBin, ['-s', serial, ...args], {
  encoding: 'utf8', timeout: 30000, maxBuffer: 8 * 1024 * 1024
}).trim();
const wait = ms => new Promise(resolve => setTimeout(resolve, ms));
const metadata = adb('shell', 'dumpsys', 'package', pkg);
if (!new RegExp('versionCode=' + version + '\\b').test(metadata)) throw new Error('Unexpected installed version');
writeFileSync(join(dir, 'device.json'), JSON.stringify({ serial, version,
  api: adb('shell', 'getprop', 'ro.build.version.sdk'), metadata }, null, 2));
// Preserve old logs and user data; collect only this session, across changing PIDs.
const logPath = join(dir, 'logcat.txt');
const fd = openSync(logPath, 'w');
const logger = spawn(adbBin, ['-s', serial, 'logcat', '-b', 'all', '-v', 'threadtime', '-T', '1'],
  { stdio: ['ignore', fd, fd], windowsHide: true });
const results = [];
try {
  for (const [kind, count] of [['cold', coldCount], ['warm', warmCount]]) {
    for (let attempt = 1; attempt <= count; attempt++) {
      const time = new Date().toISOString();
      if (kind === 'cold') adb('shell', 'am', 'force-stop', pkg);
      else { adb('shell', 'input', 'keyevent', '3'); await wait(700); }
      const launch = adb('shell', 'am', 'start', '-W', '-n', pkg + '/.ConsentLauncherActivity');
      let foreground = '', pid = '';
      await wait(1500);
      for (let check = 0; check < 20; check++) {
        foreground = adb('shell', 'dumpsys', 'activity', 'activities').split('\n')
          .filter(line => /topResumedActivity|mResumedActivity/.test(line)).join('\n');
        try { pid = adb('shell', 'pidof', pkg); } catch { pid = ''; }
        if (foreground.includes(pkg + '/.MainWebViewActivity') && pid) break;
        await wait(1000);
      }
      const sessionLog = readFileSync(logPath, 'utf8');
      const fatal = new RegExp('Process: ' + pkg.replaceAll('.', '\\.') + ', PID:').test(sessionLog);
      const success = foreground.includes(pkg + '/.MainWebViewActivity') && !!pid && !fatal;
      results.push({ kind, attempt, time, launch, foreground, pid, fatal, success });
      writeFileSync(join(dir, 'results.json'), JSON.stringify(results, null, 2));
      console.log(JSON.stringify({ kind, attempt, success, fatal, pid }));
      if (!success) {
        writeFileSync(join(dir, 'crash.txt'), adb('logcat', '-b', 'crash', '-d'));
        throw new Error('Startup stress failed; preserve the first failing attempt');
      }
    }
  }
  writeFileSync(join(dir, 'screenshot.png'), execFileSync(adbBin,
    ['-s', serial, 'exec-out', 'screencap', '-p'], { maxBuffer: 8 * 1024 * 1024 }));
  console.log('PASS foreground/process startup stress; verify rendered UI separately');
} finally {
  logger.kill();
  closeSync(fd);
}
