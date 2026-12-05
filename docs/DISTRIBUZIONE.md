# Preparazione della distribuzione

Sono pronti **APK e AAB release firmati** con chiave ECOBOT dedicata.
Il 25 settembre 2026 è stata verificata la pubblicazione manuale della
versione **1 (1.0.0)** sul **test interno**: stato API `completed`, AAB con
SHA-256 identico al candidato locale. La traccia produzione è vuota.
Il 5 dicembre 2026 la versione **4 (1.1.1)**, senza servizio in primo piano, ha
sostituito la 3 sul test interno e come bozza sul test chiuso: nessuna traccia
contiene più la versione che dichiarava `connectedDevice`.
Il 3 dicembre 2026 la versione **3 (1.1.0)**, con la nuova grafica e il firmware
1.1.0 nelle immagini USB, è stata pubblicata sul **test interno** con lo stesso
certificato upload e creata come **bozza sul test chiuso (`alpha`)**
(`tools/play_release.py publish --track alpha --draft`); Google ha accettato e
riconciliato entrambi i commit. Finché l'app resta in stato bozza (dichiarazioni
e paesi non completati in Console), le API Play accettano su `alpha` solo
release in stato `draft` e non consentono al publisher test di modificare
l'elenco tester (HTTP 403). L'evidenza hardware registra la dichiarazione di
collaudo del titolare; per la produzione restano necessari il collaudo
dettagliato in `docs/COLLAUDO.md` e il test chiuso completato.
Il 403 è risolto: i due publisher hanno ora i permessi corretti sull'app ECOBOT.
Il docente ha autorizzato
il flusso come Diylogic, sullo stesso account sviluppatore. Profilo account,
publisher SchoolAssistant, verifiche e primo collegamento Console sono
registrati nei documenti operativi locali, esclusi dal repository pubblico.

Pacchetto in `build/distribution/`: `ECOBOT-3-1.0.0-release.apk` installabile,
`ECOBOT-3-1.0.0-release.aab` per Play, tre immagini OTA, tre immagini USB,
catalogo e checksum. I vecchi artefatti debug/non firmati restano riconoscibili
per nome e non vanno caricati come release. Il package è `it.ecobot.controller`.
Firma APK v2, allineamento 16 KB e firma di tutte le voci AAB verificati.

## Materiale preparato

- `store/listing-it.md`: nome, descrizioni, categoria e campi ancora da completare.
- `store/privacy-it.html`: informativa locale/offline, contatto `bytefullness@gmail.com`.
- `store/graphics/icon-512.png`: icona geometrica, 512 × 512 RGB.
- `store/graphics/feature-1024x500.png`: grafica 1024 × 500 RGB.
- Icona adattiva Android già inclusa nel progetto.
- `store/graphics/screenshots/`: due screenshot effettivi su Huawei Android 10
  (scelta iniziale e comandi unificati, robot scollegato), ritagliati solo per
  escludere le barre di sistema. Per aggiornarli usare `tools/capture-android-screen.sh`.

Le grafiche sono generate da `tools/export-store-assets.py` (Pillow e font
DejaVu Sans), coerenti con l’icona vettoriale. La guida ufficiale alle
[risorse Play](https://support.google.com/googleplay/android-developer/answer/9866151?hl=it)
descrive formati e dimensioni. Preparare almeno due schermate reali per telefono.

## Firma e traccia di test

1. Completare `docs/COLLAUDO.md` per le tre schede e almeno Android 10 e 16.
2. Pubblicare l’informativa completa con il contatto indicato su un
   URL pubblico; registrarlo nella scheda Play. Il file `store/privacy-it.html`
   è pronto, senza segnaposto, e il titolare ha scelto di pubblicarlo personalmente.
   Deve essere leggibile senza login, restrizioni geografiche o download obbligatori.
3. Riutilizzare la chiave ECOBOT già predisposta tramite
   `android/signing.properties`. Il certificato è in `store/`; chiave privata
   e recupero cifrato sono nei dati SchoolAssistant. Aggiornare il backup
   privato prima del rilascio. Chiavi e password restano escluse da Git.
4. Compilare i firmware e poi eseguire `:app:bundleRelease`; verificare firma,
   codice versione crescente e immagini incluse. Archiviare i checksum.
5. Usare la versione 1 già disponibile su traccia interna Play, senza
   ricaricarla; installare attraverso Play e ripetere
   USB OTG, rete senza Internet, perdita rete, STOP e OTA. Solo dopo completare
   la pubblicazione prevista dal titolare.

Target API 36 già configurato, coerente con i
[requisiti Play consultati il 24 settembre 2026](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en).
Riconfermare il requisito alla data effettiva del rilascio.

## Dichiarazioni da preparare in Console

Il codice attuale non include account, pubblicità, analytics o invio dati a
server. L’SSID resta sul telefono e i comandi/impostazioni vanno al robot
dell’utente. Compilare Data safety coerentemente con questi flussi e la
[definizione ufficiale dei dati raccolti/condivisi](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en),
senza dichiarare cifrato il traffico HTTP locale. Qualunque futura aggiunta
di SDK o servizi richiede un nuovo esame della dichiarazione.

Dalla 1.1.1 (versionCode 4) l’app non dichiara servizi in primo piano: la
scrittura USB avviene con l’app aperta e lo schermo acceso, come in DiyLogic
Installer. Non serve quindi la [dichiarazione FGS di Google Play](https://support.google.com/googleplay/android-developer/answer/13392821?hl=it)
né il relativo video, purché nessuna traccia attiva contenga ancora la
versione 3, che dichiarava `connectedDevice`. Interrompere il trasferimento
può lasciare il firmware incompleto, recuperabile ripetendo il flash. Non sono
usati intent a schermo intero né servizi di posizione.

## Scheda compilata il 25 settembre 2026

Salvati nella Console autenticata:

- Nome ECOBOT-3, descrizioni italiane, icona, banner e due screenshot reali.
  Icona e banner etichettati come creati/modificati con AI; screenshot non etichettati.
- Categoria corretta da Gioco ad **App / Strumenti**, assistenza
  `bytefullness@gmail.com` salvata e pubblicata.
- Accesso: nessun account; istruzioni inglesi per il collegamento Wi-Fi o USB
  al robot fisico, necessario per provare comandi e installazione. Nessuna demo.
- Annunci assenti, app non governativa, nessuna funzionalità finanziaria o salute.
- Questionario IARC completato: **PEGI 3** in Europa.
- Sicurezza dei dati: bozza senza raccolta/condivisione di dati utente da parte
  dello sviluppatore o di terzi; nessuna attestazione di cifratura HTTP o audit.
  Google ne blocca l’invio definitivo finché il pubblico non è configurato.

Il titolare ha indicato **dagli 8 anni in su**. Le fasce Play da selezionare sono
6–8 (per includere 8 anni), 9–12, 13–15, 16–17 e 18+. La dichiarazione Families
è rimasta non confermata: manca l’URL privacy e la versione 1 sul test interno
non contiene l’informativa. La nuova 1.0.1/code 2 aggiunge l’informativa offline
alla schermata iniziale, usando lo stesso HTML consegnato per il sito.
Verificare i requisiti [Families](https://support.google.com/googleplay/android-developer/answer/9893335?hl=en)
e [User Data](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en)
prima della dichiarazione finale, compresi i flussi Wi-Fi e la rinomina del robot.

Il titolare pubblicherà personalmente l’HTML; acquisire e verificare il suo
URL, poi completare privacy, pubblico e Sicurezza dei dati. La scheda è salvata,
ma non inviata alla revisione complessiva. Le prove hardware restano
da eseguire; una simulazione non sostituisce la dimostrazione del flash USB.

La Console richiede per l’accesso alla produzione un **test chiuso con almeno
12 tester iscritti per almeno 14 giorni**; al controllo risultano 0 partecipanti.
Il test interno esistente non assolve questo requisito. Completare prima la
configurazione, predisporre il test chiuso e raccogliere prove reali; non
registrare `productionAccess: passed` in anticipo.

### Se il Play Store è bloccato sul telefono da banco

Il telefono collegato via USB può essere usato per la prova fisica installando
l’APK release firmato con ADB (`adb install -r`) oppure dal file manager dopo
aver autorizzato quella sorgente. Questa installazione serve a verificare flash
USB, rete Wi-Fi, comandi, STOP e OTA; non produce un’iscrizione al test chiuso
Google Play.
Se Android rifiuta l’aggiornamento per certificato diverso, non cancellare
l’app già presente senza una copia dei dati: il telefono può continuare il
collaudo con quella versione o essere sostituito seguendo la procedura del
referente.

Testers Community (`com.testerscommunity`) è un canale facoltativo di
reclutamento e richiede un dispositivo Android fisico con Google Play (gli
emulatori non soddisfano i segnali di integrità e coinvolgimento richiesti da
Google). Per usarlo sulla traccia chiusa `alpha`: impostare **Tutti i paesi**
in Console (i tester sono internazionali), aggiungere il gruppo Google della
community (`testers-community@googlegroups.com`, o l'eventuale gruppo indicato
nella dashboard del servizio), inviare in revisione la bozza `1.1.0` e, dopo
l'approvazione, condividere il link di opt-in del test chiuso. Se il Play Store
è bloccato sul telefono da banco, usare quel telefono solo per il collaudo
fisico e usare uno smartphone Android personale con Play Store per Testers
Community o per raccogliere i 12 account tester. Non distribuire APK ECOBOT da
mirror non verificati e non considerare un sideload come prova di adesione Play.
