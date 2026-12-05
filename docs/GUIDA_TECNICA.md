# ECOBOT-3 — guida tecnica e manutenzione

Revisione: 28 settembre 2026. Per uso del robot vedere il
[manuale d’uso](MANUALE_USO.md). Prima di modificare firmware o app leggere
lo [stato del progetto](STATO.md), il [protocollo](PROTOCOLLO.md) e il
[collaudo](COLLAUDO.md).

## 1. Struttura e responsabilità

| Percorso | Contenuto |
| --- | --- |
| `main/` | Unica sorgente firmware ESP8266 nativa e driver |
| `assets/` | WebUI servita dal robot; JavaScript di guida e OTA |
| `config/` | Varianti scheda, scelte nella build |
| `android/` | App Kotlin/Compose, rete, controlli e installatore USB |
| `tools/` | Setup, build, confezionamento, verifiche e publisher Play |
| `tests/` | Prove C, WebUI e publisher Python |
| `store/` | Scheda, grafiche, informativa, note release e profili pubblici |
| `landing/` | Sito statico del progetto, separato dalla WebUI del robot |
| `docs/` | Decisioni, procedure e risultati effettivi |
| `.tools/`, `build/`, `android/**/build/` | Dipendenze e risultati locali ignorati da Git |

La catena firmware usa **ESP8266_RTOS_SDK v3.4**, non ESP-IDF per ESP32.
Il firmware espone HTTP su `192.168.4.1`; l’app associa le richieste alla
rete locale del robot. Non è presente un backend. Il publisher SchoolAssistant
è un processo separato e non viene distribuito nell’app Android.

## 2. Preparare e compilare il firmware

Su Linux x86-64 occorrono Git, curl, tar, make, compilatore C, Python con venv
e Node.js per i test della WebUI. Dalla radice:

```bash
tools/setup-firmware.sh
tools/build-firmware.sh d1mini_mx1919
tools/build-firmware.sh esp12e_l293d
tools/build-firmware.sh d1mini_dual_pwm
tools/test-firmware.sh
```

Il setup fissa SDK, compilatore e dipendenze Python in `.tools/`. Le vecchie
cartelle PlatformIO non sono una dipendenza della build corrente. Ogni variante
ha directory e configurazione proprie in `build/<variante>/`.

Gli asset compressi vengono rigenerati da `assets/` con timestamp riproducibile;
non modificarne manualmente gli header generati. Per cambiare opzioni usare
`tools/build-firmware.sh <variante> menuconfig`. Dopo un aggiornamento dei
default, rimuovere soltanto `build/<variante>/sdkconfig` se si vuole ricrearlo.

Flash seriale iniziale, con porta e variante verificate e motori non alimentati:

```bash
tools/build-firmware.sh d1mini_mx1919 -p /dev/ttyUSB0 erase_flash
tools/build-firmware.sh d1mini_mx1919 -p /dev/ttyUSB0 flash
```

La cancellazione elimina le impostazioni. Pin, offset e dimensioni sono nel
[README](../README.md#pin-mantenuti) e in `partitions.csv`. Non usare l’immagine
di un driver motori diverso anche se la scheda contiene lo stesso ESP8266.

## 3. Compilare l’app Android

Occorrono JDK 17, Android SDK 36 e build-tools 35.0.0. Impostare `JAVA_HOME`
e `ANDROID_HOME` oppure il percorso SDK nel file locale non tracciato
`android/local.properties`. Usare il wrapper incluso; il primo avvio può
scaricare Gradle e dipendenze. La build offline richiede una cache completa.

```bash
android/gradlew -p android :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
android/gradlew -p android :app:connectedDebugAndroidTest
android/gradlew -p android :app:assembleRelease :app:bundleRelease :app:testReleaseUnitTest :app:lintRelease
```

Prima compilare tutte le varianti firmware. `packageFirmware` genera immagini
e catalogo con hash; `packagePrivacy` include `store/privacy-it.html` senza
duplicarne il testo nei sorgenti Kotlin. `PrivacyScreen` lo presenta con
componenti nativi anche senza Internet, dalla schermata iniziale.

Package `it.ecobot.controller`, min API 29, target 36, versione corrente
**1.0.1 / code 2**. Incrementare il versionCode per ogni nuovo caricamento Play.
La firma si configura in `android/signing.properties` seguendo il modello:
questo file e la chiave privata non vanno committati. L’installazione corrente
ha già una chiave upload; riutilizzarla invece di generarne una diversa.

Risultati ordinari: APK in `android/app/build/outputs/apk/`, AAB in
`android/app/build/outputs/bundle/`. Gli APK release destinati alla consegna
sono copiati con nome versione in `build/distribution/`. Conservare gli hash
degli artefatti realmente verificati, non quelli di una build precedente.

## 4. Protocollo, controllo e installazione USB

Il [contratto di protocollo](PROTOCOLLO.md) descrive sessioni `cid/sid`, lock,
sequenze, ACK, STOP globale e watchdog. Qualunque modifica va verificata sia
nell’app sia nella WebUI. Il lock coordina i client e non autentica utenti
sulla rete aperta; HTTP locale non è cifrato.

La guida non deve acquisire contenitori scorrevoli. I test Android coprono
layout verticale/orizzontale e due dita su joystick e torretta. Le schermate
di impostazioni e l’informativa possono scorrere. Verificare sempre arresto
al rilascio, STOP, background, perdita rete e risposte ritardate.

Il flasher USB implementa il protocollo ESP8266 con SLIP e stub Espressif,
reset automatico DTR/RTS o BOOT manuale, verifica chip/memoria e digest della
flash. La scrittura avviene nell’app aperta (`usb/UsbInstaller.kt`), senza
servizio in primo piano; preservare il consenso USB
e la conferma della variante. OTA usa invece il solo binario applicativo
della variante e aggiorna una partizione senza sostituire l’intera flash.

Per un telefono da banco senza Play Store installare l’APK release firmato dal
referente con file manager o ADB (`adb install -r`). Il sideload è valido per il
collaudo di flash, Wi-Fi, comandi e STOP, ma non conta come iscrizione al test
chiuso. Se Android rifiuta l’aggiornamento per certificato diverso, conservare
l’app già presente e i suoi dati: non disinstallarla come prima soluzione.

## 5. Verifiche prima di consegnare

```bash
tools/test-firmware.sh
python3 -m unittest discover -s tests -p 'test_play_release.py'
git diff --check
```

Aggiungere build/lint/test Android per modifiche all’app e i controlli della
landing per modifiche al sito. Per i test sul telefono: autorizzare ADB,
tenere il display acceso, chiudere eventuali dialoghi USB e controllare che
ECOBOT sia in primo piano. «No compose hierarchies» richiede prima una verifica
di display, dialoghi e avvio dell’attività, non la soppressione dell’asserzione.

Registrare in `COLLAUDO.md` comando, versione, dispositivo, risultato e limiti.
Le prove USB simulate non sostituiscono flash fisico, motori, servo e STOP.
Il publisher richiede evidenze distinte per software, hardware e setup Play.

## 6. Preparare e pubblicare su Google Play

Account sviluppatore, app Console e delega del titolare sono registrati nei
profili `store/play-account.json` e `store/release-policy.json`. Sono file
locali esclusi da Git; le credenziali private rimangono nei percorsi ACC, mai
nel repository. Usare il publisher
dedicato ECOBOT e non modificare il runner ACC vincolato a Diylogic.

```bash
python3 tools/play_release.py prepare --bundle build/distribution/ECOBOT-3-1.0.1-release.aab
python3 tools/play_release.py status --candidate 2-8ae14f13f6b0d0b5
```

`prepare` verifica firma, manifest, package e certificato e congela AAB,
sorgenti e note release. I dati operativi risiedono in
`../schoolassistant/data/ecobot-play/`. L’ID dipende dall’hash: se si ricompila
usare quello effettivamente restituito. Non modificare un candidato congelato.

Da SchoolAssistant i comandi equivalenti sono:

```bash
node scripts/ecobot-play-release.mjs status --candidate ID
node scripts/ecobot-play-release.mjs publish --candidate ID --track internal
node scripts/ecobot-play-release.mjs reconcile --candidate ID --track internal
```

`publish` è una scrittura remota: eseguirlo solo con tutte le evidenze richieste
passate. Dopo un esito incerto usare `reconcile` prima di riprovare. Non
ricaricare la versione 1, già disponibile nel test interno. La versione 2 è
solo preparata; hardware e setup Play rimangono aperti.

Per completare la scheda: pubblicare l’HTML privacy scelto dal titolare,
verificare il suo URL, completare pubblico 8+/Families e bozza Data safety,
documentare il servizio USB con video reale e impostare i paesi. La Console
richiede inoltre un test chiuso con almeno 12 iscritti per 14 giorni per
l’accesso alla produzione. Dettagli in [distribuzione](DISTRIBUZIONE.md) e nel
dossier SchoolAssistant `docs/SCHOOLASSISTANT_PLAY.md`, locale e non pubblicato.

Per organizzare il coinvolgimento usare una lista email o un Google Group nella
traccia chiusa, condividere il link di opt-in e mantenere un calendario di
promemoria e attività brevi. Registrare feedback, problemi e risoluzioni in un
registro; non simulare installazioni, aperture o clic e non considerare il
telefono da banco come sostituto dei tester Play. La procedura Google è descritta
nel [requisito ufficiale per i test degli account personali](https://support.google.com/googleplay/android-developer/answer/14151465?hl=it).

## 7. Landing, documenti e continuità

```bash
python3 -m http.server 8080 --bind 127.0.0.1 --directory landing
```

Aprire `http://127.0.0.1:8080`. La [guida della landing](../landing/README.md)
e la [procedura di flash](../landing/flash.html) descrivono verifiche e
pubblicazione. Per l’informativa il file autonomo
`store/privacy-it.html` è consegnabile senza asset esterni. Aggiornare anche
`landing/privacy.html` quando cambia il testo privacy.

Prima del commit controllare file e diff: escludere build, cache Kotlin,
keystore, firme private, sessioni, database e dati SchoolAssistant. Aggiornare
piano e collaudo, archiviare i documenti sul Drive autorizzato attraverso lo
script SchoolAssistant e committare sorgenti/documentazione. Il clone Git
non è un backup della chiave upload: completare e verificare il backup privato
separato. Per il recupero del robot usare USB; non trattare un vecchio APK
come un rollback Play automatico, che richiede un nuovo codice versione.
