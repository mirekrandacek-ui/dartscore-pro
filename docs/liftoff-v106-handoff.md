# DartScore Pro Android v106 — Liftoff Monetize handoff

Datum: 23. 10. 2026. Lokální předání pro ChatGPT, Work a další coding agenty. Není souhlasem k merge ani k vydání.

## Umístění a verze
- Izolovaná pracovní kopie: C:\Users\Mirek\Documents\ChatGPT\Monetizace aplikací\liftoff-android
- Git: https://github.com/mirekrandacek-ui/dartscore-pro.git, lokální branch feat/liftoff-bidding-android. Zdrojový commit před poslední aktualizací handoffu 6ef1b5a (po úpravě tohoto dokumentu znovu ověř HEAD); pouze lokálně, bez push/merge.
- Originální projekt C:\Users\Mirek\Projects\dartscore-pro zůstal nedotčený.
- app/build.gradle: versionCode 106, versionName 1.1.72, adaptér com.google.ads.mediation:vungle:7.7.0.1, runtime SDK com.vungle:vungle-ads:7.7.0.
- Stávající Google Ads SDK 24.9.0, Unity 4.16.6/4.16.6.0, Meta 6.21.0.1, UMP 4.0.0.
- Součástí Work rozpracovaných změn je oprava ConsentLauncherActivity ze v105 (včasné setContentView) a test androidConsentStartup.test.mjs. Nestratit při merge.

## Doložené kontroly
- Google oficiálně potvrzuje Liftoff adaptér 7.7.0.1 s Google Mobile Ads 24.9.0 a Vungle SDK 7.7.0; formáty Banner a Interstitial podporuje. Zdroj: https://developers.google.com/admob/android/mediation/liftoff-monetize
- Liftoff Gradle build: assembleDebug a bundleRelease BUILD SUCCESSFUL, log liftoff-build.log.
- Podepsané AAB je v app/build/outputs/bundle/release/DartScore-Pro-v106-1.1.72-Liftoff-signed.aab.
- jarsigner verify: jar verified. Fingerprint signer certifikátu souhlasí s původní DartScore Pro v105 na emulátoru, nový klíč nevznikl.
- SHA256 podepsaného AAB: 40AF8F1E68AA3AF33F90132C93532C178C923652BB14E3688046C4B7B14CFE29.
- V release DEX byly ověřeny Liftoff SDK i Google Vungle mediation adapter třídy.
- node --test tests/*.test.mjs: 34 PASS / 0 FAIL. Log liftoff-node-tests.log.
- Veřejný app-ads.txt: https://dartscore-pro.vercel.app/app-ads.txt a https://randaczech.com/app-ads.txt vracejí HTTP 200 a obsahují vungle.com DIRECT.


## Otevřené kroky / NEPOTVRZENO
- Není potvrzena živá Liftoff bidding impresní reklama. Je nutné ověřit Liftoff aplikaci a samostatné Banner a Interstitial placementy s aktivním In-App Bidding a správným ID pro danou aplikaci.
- V AdMob jsou nutné aktivní bidding mediation group/mappingy pro obě Android AdMob reklamní jednotky; z lokálních zdrojáků nelze jejich existenci potvrdit.
- V AdMob Privacy & Messaging ověřit Liftoff jako reklamního partnera EHP/UK/CH a případně USA; Vungle SDK od 7.4.1 umí číst kompatibilní UMP Additional Consent, ale jeho end-to-end test nebyl proveden.
- Na testovacím zařízení provést Ad Inspector single ad source testing -> Liftoff Monetize (Bidding), zvlášť banner a interstitial. Ověřit no-fill, zavření fullscreen reklamy, start/return, 5min cooldown a cadenci podle schválených pravidel.
- Emulátor API36 obsahuje DartScore Pro v105 (1.1.71) s původním signing certifikátem. Debug APK používá jiný certifikát, proto ho NEINSTALOVAT přes v105. Až s bezpečně podepsaným release APK nebo přes Play internal test.
- Samostatné assembleRelease APK při pokusu selhalo nejdřív na PowerShell stderr handling; další pokus o práci s podpisovými údaji byl bezpečnostně zablokován. Podepsané AAB nicméně existuje a je validní. Není doložen v106 runtime APK na emulátoru.
- Je nutné ověřit paritu se skutečnou publikovanou v105, protože výchozí Git main před WIP měl Gradle versionCode 104 a Work přidával úpravy ze v105. Neodvozovat úplnost verzí pouze z čísla 106.

## Další bezpečný krok
1. Ověřit diff oproti v105 a ponechat testy všech reklamních pravidel zelené.
2. Zkontrolovat Liftoff a AdMob dashboard (zvlášť partnerství, app, banner a interstitial placement, mapování, UMP) na účet Mirka s jeho souhlasem.
3. Podle výsledku interní Play test / Ad Inspector test na skutečném testovacím zařízení.
4. Teprve po souhlasu uživatele push/PR/merge a nahrání AAB do Google Play.

Žádný Google Play release, zásah do produkční AdMob konfigurace ani zásah do originálního projektu nebyl proveden. Nepřepisovat v105 na emulátoru, nepoužívat nový podpisový klíč, nikdy nevypisovat hesla. Při pokračování číst nejprve tento soubor a aktuální Git status.
