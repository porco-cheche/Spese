# Spese su F-Droid: guida e checklist

Documento preparatorio aggiornato alla **1.0.0 (versionCode 13)**.
**Spese non è ancora su F-Droid**: la submission è in preparazione.
Qui c'è tutto il necessario per completarla, con i blocker veri separati
dai rischi di prodotto.

## Come funziona F-Droid, in breve

F-Droid non è uno store dove carichi un APK già pronto. Il modello è:

1. Il codice sorgente sta in un repository pubblico (il nostro GitHub va bene)
   con una licenza libera (GPL-3.0 va bene) e solo dipendenze libere.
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
italiano; mancano gli screenshot reali e l'icona binaria da aggiungere
in repo (generata localmente, non caricabile con l'integrazione GitHub
usata finora).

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

Per Spese oggi l'unico utente sei tu, quindi il costo pratico è basso in
entrambi i casi. La decisione è soprattutto di principio e di manutenzione:
firma F-Droid = zero lavoro a ogni release; riproducibile = stessa firma
ovunque, ma devi produrre e verificare l'APK firmato a ogni tag.

## Checklist pre-submission

Stato alla 1.0.0:

- [x] Repository pubblico con codice sorgente completo
- [x] Licenza libera presente (`LICENSE`, GPL-3.0) — vedi ambiguità sotto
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
- [ ] **Screenshot reali** con dati finti (istruzioni nelle cartelle
      `phoneScreenshots/`; niente mockup)
- [x] Bump a **1.0.0 / versionCode 13** fatto; changelog 13.txt confermato
- [ ] **Storia Git riscritta da zero** in preparazione: albero sorgente pulito 1.0.0 come primo commit, senza riferimenti a versioni precedenti; da pubblicare con force-push o repo nuova prima del tag
- [ ] **Icona binaria** `icon.png` 512×512 nelle cartelle `images/` EN/IT
      (generata localmente dal vettore; da aggiungere in repo da
      Android Studio/Git perché l'integrazione GitHub non carica binari)
- [ ] **Tag `v1.0.0`** sul commit della release e GitHub Release con APK
      firmato con la tua chiave + checksum SHA-256
- [ ] Chiarire la licenza: **GPL-3.0-only o GPL-3.0-or-later** (sotto)
- [ ] Decidere se pubblicare un'**email di contatto** nella ricetta
- [ ] Decidere **firma F-Droid o build riproducibile** (sopra)
- [ ] Fork di `fdroiddata` su GitLab e merge request
      "New App: dev.spese.tracker" con la ricetta completata
      (commit hash del tag al posto del placeholder)
- [ ] Rispondere alle domande dei packager (probabili: permessi SMS,
      SQLCipher, target SDK)

## Passi esatti, in ordine

1. **Decisioni**: licenza only/or-later, email pubblica sì/no, firma
   F-Droid o riproducibile. Sicurezza e backup completo sono stati
   testati sul telefono prima della release.
2. **Screenshot** reali con dati finti, EN e IT, nelle cartelle
   `fastlane/metadata/android/*/images/phoneScreenshots/` come `1.png`,
   `2.png`, ... (istruzioni già presenti in quelle cartelle).
3. **Bump versione**: fatto — `versionName 1.0.0`, `versionCode 13`,
   README/CHANGELOG aggiornati, `changelogs/13.txt` confermato.
4. **Test finale sul telefono**: fatto (conferma del maintainer); resta
   il controllo dell'APK 1.0.0 firmato prima di pubblicare la GitHub
   Release.
5. **Pubblica la storia riscritta, tag `v1.0.0`**, GitHub Release con APK firmato da te
   e checksum. Da ora in poi: **un tag per ogni release**, sempre.
6. **Ricetta**: copia `docs/fdroid/dev.spese.tracker.yml` in
   `metadata/dev.spese.tracker.yml` nel tuo fork di `fdroiddata`,
   sostituisci il placeholder con l'hash completo del commit taggato,
   completa licenza/email secondo le decisioni.
7. **Merge request** su GitLab intitolata "New App: dev.spese.tracker".
   Se possibile, prima prova la build in locale con `fdroid build` (richiede
   gli strumenti fdroidserver) o almeno verifica che `./gradlew assembleRelease`
   funzioni da un clone pulito.
8. **Review**: rispondi ai packager, applica le modifiche richieste nel repo
   dell'app o nella ricetta. Quando la MR è mergiata, F-Droid compila e
   pubblica; l'app compare nel catalogo dopo il ciclo di build successivo.
9. **Aggiornamenti futuri**: bump versionCode/versionName, nuovo
   `changelogs/<versionCode>.txt`, merge, tag `vX.Y.Z`, GitHub Release.
   Con `AutoUpdateMode: Version v%v` e `UpdateCheckMode: Tags` nella
   ricetta, F-Droid rileva il nuovo tag e propone/aggiorna la build da sola,
   salvo cambi di permessi o di ricetta che richiedono una MR manuale.

## Ambiguità licenza da risolvere

`LICENSE` contiene il testo GPL-3.0 e il README dice "GNU General Public
License v3.0", ma nessuno dei due dice **"only"** (solo la 3.0) o
**"or later"** (3.0 o versioni successive). Nella ricetta ho messo
`GPL-3.0-only`, l'interpretazione conservativa. Se vuoi "or later", dillo
esplicitamente nel README e, idealmente, con un header SPDX nei sorgenti.
È una decisione tua: cambia cosa possono fare gli altri con il codice.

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
- **Screenshot mancanti**: blocker pratico per una scheda presentabile,
  anche se tecnicamente la ricetta può partire senza.
- **Storia e manutenzione**: i packager possono chiedere da quanto l'app è
  sviluppata e se sarà mantenuta; un repo con storia breve e un solo autore
  non è un rifiuto automatico, ma preparati a rispondere.

I **blocker F-Droid veri**, oggi, sono solo procedurali: manca il tag
`v1.0.0` da compilare (con hash da inserire nella ricetta), mancano
screenshot e icona binaria in repo, e vanno prese le decisioni su
licenza, email e firma. Tutto il resto è già in regola.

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
