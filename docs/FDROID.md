# Spese su F-Droid: guida e checklist

Documento preparatorio aggiornato alla **1.0.0 (versionCode 13)**.
**Spese non è ancora su F-Droid**: la merge request
[!61948](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/61948)
è aperta su fdroiddata con pipeline verde, in attesa della review dei
packager. Qui c'è lo stato della submission, con i blocker veri separati
dai rischi di prodotto.

## Come funziona F-Droid, in breve

F-Droid non è uno store dove carichi un APK già pronto. Il modello è:

1. Il codice sorgente sta in un repository pubblico (il nostro GitHub va bene)
   con una licenza libera (GPL-3.0-or-later va bene) e solo dipendenze libere.
2. Tu proponi una **ricetta di build** nel repository `fdroiddata` su GitLab:
   un file YAML che dice dove prendere i sorgenti, quale commit compilare e
   come. La bozza è in `docs/fdroid/dev.spese.tracker.yml`.
3. I packager F-Droid revisionano la ricetta e l'app (permessi, dipendenze,
   licenze, metadati). La prima review può richiedere settimane e di solito
   arriva qualche domanda o richiesta di modifica.
4. **Compilano loro** l'APK dai sorgenti, sui loro server, e **firmano loro**
   con la chiave F-Droid. Poi l'app compare nel catalogo e gli aggiornamenti
   futuri vengono rilevati dai tag del repo, se la ricetta è impostata bene.

I metadati della scheda (nome, descrizioni, icona, screenshot, changelog)
vengono letti dal nostro repo, dalla cartella
`fastlane/metadata/android/<lingua>/`. Sono già preparati in inglese e
italiano, icona inclusa; screenshot reali con dati demo in inglese.

## La firma: la cosa più importante da capire

Android accetta un aggiornamento solo se il nuovo APK è firmato con la
**stessa chiave** di quello installato. Da qui discendono tre scenari:

- **APK GitHub (tua chiave)**: chi installa dalle GitHub Release si aggiorna
  solo con APK firmati da te. È la situazione attuale, incluso il tuo
  telefono.
- **APK F-Droid (chiave F-Droid)**: chi installa da F-Droid si aggiorna solo
  da F-Droid. **Non può aggiornare sopra** un'installazione firmata da te, e
  viceversa: per passare da un canale all'altro bisogna disinstallare
  (perdendo i dati locali, salvo backup cifrato ripristinato dopo) oppure
  usare il profilo/secondo utente.
- **Build riproducibile**: se l'APK compilato da F-Droid risulta bit-per-bit
  identico a quello compilato da te con la tua chiave, F-Droid può
  distribuire **il tuo APK firmato da te**. In quel caso i due canali sono
  intercambiabili e gli aggiornamenti funzionano in entrambe le direzioni.
  È l'opzione migliore, ma richiede lavoro: build deterministica (niente
  timestamp o percorsi variabili nell'APK, attenzione a `vcsInfo`, R8 e
  packaging delle librerie native SQLCipher), verifica con gli strumenti
  F-Droid e firma dell'APK di riferimento da parte tua a ogni release.
  Si può anche partire con la firma F-Droid e passare alla riproducibile in
  seguito, ma chi ha installato la versione firmata F-Droid resterebbe su
  quella firma: la scelta iniziale pesa.

**Decisione presa (2026-12-12): firma F-Droid.** Zero lavoro a ogni
release; gli utenti F-Droid e quelli GitHub restano su firme diverse e
non possono aggiornare da un canale all'altro senza reinstallare. La
build riproducibile potrà essere valutata in seguito.

## Checklist pre-submission

Stato alla 1.0.0:

- [x] Repository pubblico con codice sorgente completo
- [x] Licenza libera presente (`LICENSE`); decisione: **GPL-3.0-or-later**
- [x] Solo dipendenze libere da `google()` e `mavenCentral()`
      (AndroidX/Compose/Room/WorkManager, SQLCipher): niente Firebase,
      niente `google-services.json`, niente blob binari nel repo oltre al
      `gradle-wrapper.jar` standard (con checksum verificato)
- [x] Nessun permesso `INTERNET`, niente pubblicità/tracking/account
- [x] Metadati fastlane EN/IT: titolo, descrizione breve (<80 caratteri,
      senza punto finale), descrizione completa onesta su permessi SMS e
      limiti del parser, icona 512×512 generata dal vettore esistente
- [x] Changelog per versionCode 13 confermato al bump a 1.0.0
- [x] Bozza ricetta fdroiddata in `docs/fdroid/dev.spese.tracker.yml`
- [x] **Screenshot reali** con dati demo inventati, cinque schermate in
      inglese in `en-US/images/phoneScreenshots/` (niente mockup)
- [x] Bump a **1.0.0 / versionCode 13** fatto; changelog 13.txt confermato
- [x] **Storia Git riscritta da zero**: repository ricreata, albero
      pulito 1.0.0 senza riferimenti a versioni precedenti
- [x] **Icona binaria** `icon.png` 512×512 nelle cartelle `images/` EN/IT
- [x] **Tag `v1.0.0`** sul commit `1f74287f` (screenshot inclusi), CI verde
- [ ] GitHub Release con APK firmato con la tua chiave + checksum SHA-256
- [x] Licenza decisa: **GPL-3.0-or-later**
- [x] Email pubblica decisa e inserita nella ricetta come `AuthorEmail`
- [x] **Firma F-Droid** decisa (niente build riproducibile per ora)
- [x] Fork di `fdroiddata` su GitLab e merge request
      [!61948](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/61948)
      "New app: Spese" aperta, pipeline verde
- [ ] Rispondere alle domande dei packager (probabili: permessi SMS,
      SQLCipher, target SDK)

## Passi esatti, in ordine

1. **Decisioni**: prese il 2026-12-12 — GPL-3.0-or-later, email
   pubblica in ricetta, firma F-Droid. Sicurezza e backup completo sono
   stati testati sul telefono prima della release.
2. **Screenshot**: fatti, cinque schermate inglesi con dati demo in
   `fastlane/metadata/android/en-US/images/phoneScreenshots/`.
   Screenshot italiani da aggiungere in seguito, se si vuole.
3. **Bump versione**: fatto — `versionName 1.0.0`, `versionCode 13`,
   README/CHANGELOG aggiornati, `changelogs/13.txt` confermato.
4. **Test finale sul telefono**: fatto (conferma del maintainer); resta
   il controllo dell'APK 1.0.0 firmato prima di pubblicare la GitHub
   Release.
5. **Storia riscritta e tag `v1.0.0`**: fatti, CI verde. Resta la
   GitHub Release con APK firmato da te e checksum. Da ora in poi:
   **un tag per ogni release**, sempre.
6. **Ricetta**: `docs/fdroid/dev.spese.tracker.yml` è la copia della
   ricetta inviata come `metadata/dev.spese.tracker.yml` nel fork di
   `fdroiddata` (categoria `Finance Manager`, `AutoName: Spese`,
   `AutoUpdateMode: Version` con `UpdateCheckMode: Tags`,
   `CurrentVersion`/`CurrentVersionCode` presenti).
7. **Merge request**: aperta, [!61948](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/61948)
   "New app: Spese", pipeline fdroiddata verde.
8. **Review**: rispondi ai packager, applica le modifiche richieste nel repo
   dell'app o nella ricetta. Quando la MR è mergiata, F-Droid compila e
   pubblica; l'app compare nel catalogo dopo il ciclo di build successivo.
9. **Aggiornamenti futuri**: bump versionCode/versionName, nuovo
   `changelogs/<versionCode>.txt`, merge, tag `vX.Y.Z`, GitHub Release.
   Con `AutoUpdateMode: Version` e `UpdateCheckMode: Tags` nella
   ricetta, F-Droid rileva il nuovo tag e propone/aggiorna la build da sola,
   salvo cambi di permessi o di ricetta che richiedono una MR manuale.

## Licenza

Decisione del maintainer (2026-12-12): **GPL-3.0-or-later**. Il README
lo dichiara esplicitamente e la ricetta usa lo stesso valore SPDX.

## Permessi SMS e AntiFeatures

Nessuna AntiFeature si applica: niente rete, pubblicità, tracking,
dipendenze o servizi non liberi. I permessi `READ_SMS`/`RECEIVE_SMS` sono
la funzione centrale dell'app, limitati ai mittenti autorizzati dall'utente,
e sono spiegati nella descrizione dello store. Non sono un'anti-feature,
ma aspettati domande dai packager: la risposta è già nella descrizione e in
`PRIVACY.md`. Nota: a differenza di Google Play, F-Droid non vieta i permessi
SMS; resta il fatto che Android può limitarli per app installate fuori dagli
store, cosa già nota e documentata nel README.

## Rischi di saltare alla 1.0 adesso

Questi **non** sono blocker F-Droid (l'app verrebbe accettata lo stesso),
sono rischi di prodotto: dichiarare 1.0 significa promettere stabilità a
chi la installa.

- ~~Biometria senza `CryptoObject`~~ e ~~backup incompleto~~: risolti nel
  giro sicurezza pre-1.0. Lo sblocco biometrico è vincolato a una chiave
  Keystore auth-per-use invalidata da nuova registrazione biometrica
  (riattivazione dopo PIN per chi aggiorna), e il backup v3 include
  mittenti SMS, valuta selezionata e preferenze ripristinabili, con restore
  che sostituisce le preferenze residue. Provati sul telefono prima
  del bump a 1.0.0.
- **Nessuna recovery mode**: se database, envelope o chiave Keystore si
  corrompono, non c'è un percorso in-app per verificare un backup, azzerare
  e ripristinare.
- **targetSdk 34 e dipendenze 2024**: F-Droid accetta, ma Android e le
  librerie vanno avanti; prima o poi servono aggiornamento target,
  edge-to-edge, verifica R8/shrink e page size 16 KB per SQLCipher.
- **Test solo sul tuo telefono**: un solo dispositivo, un solo formato SMS
  bancario reale. I primi utenti F-Droid saranno i primi tester veri, con
  banche e formati diversi.
- **Storia e manutenzione**: i packager possono chiedere da quanto l'app è
  sviluppata e se sarà mantenuta; un repo con storia breve e un solo autore
  non è un rifiuto automatico, ma preparati a rispondere.

I **blocker F-Droid veri**, oggi, sono solo la review dei packager sulla
merge request !61948 e la GitHub Release con APK firmato. Tag, icona,
screenshot, licenza, email e firma sono a posto.

## Note build per la riproducibilità (da valutare, non applicate)

Senza JDK in questo ambiente non è stato possibile compilare né verificare
la riproducibilità. Cose da controllare quando si farà quel lavoro:

- `vcsInfo` nell'APK (AGP lo include di default nelle build release):
  può incorporare informazioni sul checkout che differiscono tra la tua
  build e quella F-Droid; spesso va disattivato per la riproducibile.
- R8/shrink: oggi la build release non dichiara minify/shrink espliciti;
  attivarli cambia comportamento e va testato, non è un requisito F-Droid.
- `packaging { jniLibs { useLegacyPackaging = true } }` e le librerie
  native SQLCipher: verificare allineamento e determinismo dell'APK.
- Dipendenze: tutte da `google()`/`mavenCentral()`, nessuna repository
  esotica; il wrapper Gradle 8.7 è presente con checksum di distribuzione.
