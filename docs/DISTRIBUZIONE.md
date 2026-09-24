# Preparazione della distribuzione

Sono pronti **APK e AAB release firmati** con chiave ECOBOT dedicata.
Il 25 settembre 2026 è stata verificata la pubblicazione manuale della
versione **1 (1.0.0)** sul **test interno**: stato API `completed`, AAB con
SHA-256 identico al candidato locale. La traccia produzione è vuota.
Il 403 è risolto: i due publisher hanno ora i permessi corretti sull'app ECOBOT.
Il docente ha autorizzato
il flusso come Diylogic e indicato l’account `<ID-account-sviluppatore>`,
`bytefullness@gmail.com`. Il publisher SchoolAssistant e le verifiche sono
in [SCHOOLASSISTANT_PLAY.md](SCHOOLASSISTANT_PLAY.md); il primo collegamento
Console è descritto in [PRIMO_ACCESSO_PLAY.md](PRIMO_ACCESSO_PLAY.md).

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
   URL pubblico; registrarlo nella scheda Play. La bozza con segnaposto non
   deve essere pubblicata come informativa definitiva.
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

Il servizio `connectedDevice` è usato solo per la scrittura USB avviata
dall’utente. Preparare una dimostrazione video: scelta «No, installa via USB»,
selezione scheda, consenso, notifica/progresso e completamento. Interrompere
quel trasferimento può lasciare il firmware incompleto, recuperabile
ripetendo il flash. La [dichiarazione FGS di Google Play](https://support.google.com/googleplay/android-developer/answer/13392821?hl=it)
richiede la descrizione dell’uso e una dimostrazione. Non sono usati intent a
schermo intero né servizi di posizione.

Il pubblico destinatario e il questionario IARC restano da definire dal
titolare; non assumere automaticamente che un’app per robot sia destinata ai
bambini. Verificare gli eventuali requisiti di accesso alla produzione
mostrati nell’account Play prima di programmare la pubblicazione.
