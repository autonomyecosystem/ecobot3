# ECOBOT-3 — manuale d’uso

Revisione: 28 settembre 2026. Per utenti dagli 8 anni in su, con supervisione
adulta consigliata per i minori. Questo repository comprende firmware ESP8266,
app Android, pagina di controllo del robot e landing del progetto scolastico.

## 1. Prima di iniziare

Servono un robot ECOBOT-3 con cablaggio compatibile e un telefono Android 10
o successivo. Per installare il firmware dal telefono occorrono anche USB
host/OTG, un cavo dati e una scheda con almeno 4 MB di flash. La sola guida
Wi-Fi non richiede USB. Il robot e gli accessori non sono inclusi nell’app.

| Scheda e driver motori | Scelta nell’app |
| --- | --- |
| D1 mini con MX1919H | D1 mini · MX1919H |
| ESP-12E con L293D | ESP-12E · L293D |
| D1 mini con driver dual PWM | D1 mini · Dual PWM |

Controllare il driver realmente montato: il collegamento USB identifica il
chip, ma non il cablaggio dei motori. Per ESP-12E senza USB serve un adattatore
seriale con segnali a 3,3 V e collegamenti di avvio appropriati.

Le build e i test software sono riusciti; il collaudo fisico delle tre
varianti è ancora aperto. Per le prime prove tenere le ruote sollevate e
verificare arresto e direzioni prima di appoggiare il robot a terra.

## 2. Installare l’app

La versione 1.0.0 è disponibile nella traccia **test interno** Google Play
per gli utenti abilitati. La presenza del rilascio interno non significa
disponibilità pubblica nello store. La 1.0.1 è preparata localmente e aggiunge
l’informativa privacy offline; non è ancora stata caricata su Play.

Per l’installazione locale, trasferire l’APK release al telefono, aprirlo e
autorizzare l’installazione per l’app che gestisce il file quando Android lo
richiede. L’AAB è destinato a Google Play e non si installa direttamente.

Se il Play Store è bloccato sul telefono da banco, usare soltanto l’APK release
firmato consegnato dal referente: aprirlo dal file manager oppure installarlo
con ADB autorizzato (`adb install -r ECOBOT-3-1.0.1-release.apk`). Questo percorso
serve al collaudo fisico e non iscrive il telefono al test chiuso Google Play.
Se Android segnala firme diverse, non disinstallare l’app già presente senza
salvare prima i dati: una build debug, una release locale e una copia firmata
da Play possono avere certificati incompatibili.

Una build debug e quella release possono avere firme diverse: Android
rifiuta un aggiornamento con firma incompatibile. Prima di rimuovere una
vecchia app considerare che la disinstallazione cancella i suoi dati locali.
Non installare un APK proveniente da una fonte non verificata.

## 3. Scegliere il percorso iniziale

La prima domanda è **«Il robot ha già il firmware ECOBOT?»**.

| Situazione | Azione |
| --- | --- |
| Il robot ha già il firmware compatibile | «Sì, è pronto» |
| Scheda nuova o vecchio firmware incompatibile | «No, prima installazione» |
| Vuoi leggere l’informativa, senza connettere nulla | icona con lo scudo in alto a destra |

Nella 1.0.1 le stesse scelte si chiamano «Sì, vai alla guida», «No, installa
via USB» e «Informativa privacy»; la scheda «Robot» si chiama «Sistema» e
«Guida» si chiama «Torretta e guida».

Non occorre installare nuovamente il firmware a ogni avvio. L’app richiede
il protocollo 2; se il firmware precedente non è compatibile, usare USB.

## 4. Installare il firmware via USB OTG

1. Togliere alimentazione ai motori. Collegare la scheda al telefono con
   adattatore OTG e cavo dati.
2. Aprire «No, prima installazione» e scegliere la variante hardware corretta.
3. Selezionare la porta rilevata; se necessario usare «Cerca scheda USB».
4. Per una scheda senza reset automatico aprire «Problemi di collegamento?»:
   tenere FLASH/BOOT, premere e rilasciare RESET, rilasciare FLASH e
   selezionare «Ho attivato BOOT manualmente».
5. Premere «Installa firmware», verificare la scheda nella conferma e
   accettare la sostituzione di firmware e impostazioni.
6. Autorizzare il dispositivo USB nella finestra Android. Attendere scrittura
   e verifica finale senza scollegare: a 115200 baud possono servire minuti.
7. Dopo il completamento scegliere «Passa alla guida» e collegarsi al Wi-Fi.

Il firmware delle tre varianti è incluso nell’app. La prima installazione
USB sostituisce anche le impostazioni: non migra la vecchia EEPROM Arduino.
La notifica di installazione mantiene visibile il lavoro del servizio Android.
Se la scrittura viene interrotta, ripetere l’installazione USB prima di usare
il robot; un trasferimento incompleto non è un esito riuscito.

La procedura illustrata e il percorso per un telefono senza Play Store sono
disponibili anche nella [pagina flash della landing](../landing/flash.html).

## 5. Collegare il Wi-Fi

Accendere il robot e scegliere «Sì, è pronto»: si apre la schermata «Collega il
robot», raggiungibile anche dal pulsante Wi-Fi in alto nella guida. Indicare il
nome della rete del robot, premere «Collega il robot» e confermare la richiesta
di Android. Quando il robot accetta il controllo l’app passa ai comandi; la
freccia in alto torna ai comandi senza collegarsi.
La rete è aperta e non offre Internet: accettare di rimanere collegati.

Se la richiesta automatica non riesce, usare «Apri impostazioni Wi-Fi»,
selezionare la rete del robot e tornare nell’app con «Sono già collegato al
suo Wi-Fi». Acquisire o riprendere esplicitamente il controllo.

Su Android 10–12 il sistema può chiedere il permesso di posizione per il
collegamento Wi-Fi; l’app non legge coordinate geografiche. Nelle versioni
successive viene usato il permesso per i dispositivi nelle vicinanze.

## 6. Guida

La schermata **«Guida»** contiene joystick, torretta, azioni e STOP
insieme. Non scorre, sia in verticale sia in orizzontale. Le due aree touch
sono indipendenti e consentono di guidare e muovere la torretta con due dita.

- Trascinare il joystick per muoversi; rilasciarlo per richiedere l’arresto.
- Usare il controllo torretta per rotazione e inclinazione, oppure «Centra torretta».
- Cannone, sirena, luci e infrarossi comandano le uscite previste dal robot.
  Ogni pulsante mostra il proprio stato: luci ACCESE o SPENTE, le altre azioni
  IN CORSO finché il robot non le conclude.
- In orizzontale i due controlli stanno ai lati, azioni e STOP al centro;
  Parametri e Robot sono le icone in alto.
- **STOP** arresta e invalida la sessione: riprendere il controllo prima di
  inviare nuovi comandi. Senza connessione i controlli restano disabilitati.

Dopo cambio app, perdita del collegamento o errore, verificare che il robot
sia fermo e riprendere esplicitamente il controllo. Il firmware contiene un
watchdog, ma i tempi effettivi e il comportamento elettrico devono essere
misurati sul robot secondo il [registro collaudo](COLLAUDO.md).

## 7. Parametri, nome del robot e manutenzione

Le schermate «Parametri» e «Robot» possono scorrere. I parametri si regolano
con cursori che mostrano valore e intervallo ammesso. I profili rapidi
Prudente, Standard e Sportivo compilano soltanto i cursori: nulla cambia nel
robot finché non si preme «Salva nel robot». Standard corrisponde ai valori
predefiniti; Prudente e Sportivo vanno verificati nel collaudo su robot reale.
Annotare i valori iniziali prima di modificarli, cambiare pochi parametri alla
volta e provare a bassa velocità. La rinomina cambia l’SSID: dopo il riavvio riconnettersi al nuovo
nome. Evitare nomi di persone o altri dati personali nell’SSID.

Per l’aggiornamento OTA scegliere il file applicativo della **stessa variante**,
denominato `ecobot3_<scheda>.bin`. Dopo il selettore Android riprendere il
controllo, se richiesto, poi confermare. Il firmware ferma le uscite e verifica
il file prima di cambiare la partizione di avvio. Le immagini USB complete
non sono file OTA. Se il robot non si avvia, usare il percorso USB.

## 8. Uso da browser e dispositivi Apple

Collegarsi alla rete del robot e aprire **http://192.168.4.1/**. La pagina
offre guida, azioni, impostazioni e OTA. Non serve Internet. La compatibilità
fisica con Safari rimane fra le prove da completare.

La landing del progetto (`landing/`) presenta attività e documentazione:
è distinta dalla pagina di controllo ospitata sul robot (`assets/`).

## 9. Privacy e assistenza

L’app funziona localmente, senza account, pubblicità, analytics o backend.
Conserva l’ultimo SSID sul telefono e può tenere firmware scelti nella cache.
Comandi e impostazioni sono inviati al robot. Wi-Fi aperto e HTTP non offrono
cifratura o autenticazione degli altri utenti della rete.

Dalla 1.0.1, l’informativa completa è consultabile offline dalla prima schermata;
un riassunto è anche nella scheda «Robot», alla voce «Privacy».
Per eliminare dati e cache del telefono usare le impostazioni Android; ciò
non elimina le impostazioni salvate nel robot. Assistenza:
**bytefullness@gmail.com**. Comunicare versione app, Android, scheda, procedura
seguita e messaggio d’errore, senza inviare credenziali o dati personali.

## 10. Risolvere i problemi più comuni

| Problema | Controllo utile |
| --- | --- |
| Nessuna scheda USB | Cavo dati, OTG abilitato, porta corretta e adattatore compatibile |
| Reset automatico fallisce | Seguire BOOT manuale e verificare il cablaggio |
| Errore di chip, memoria o verifica | Fermarsi, controllare ESP8266/4 MB/variante, ripetere con collegamento stabile |
| Rete senza Internet | È previsto: restare connessi al robot |
| Comandi disabilitati | Collegamento, protocollo compatibile e acquisizione del controllo |
| Altro client ha il controllo | Chiudere l’altra sessione o arrestare e riacquisire in modo esplicito |
| Nome Wi-Fi non trovato dopo rinomina | Cercare il nuovo SSID e aggiornare il campo nell’app |
| APK non si aggiorna | Verificare firma e versione; non confondere debug, release e AAB |
| Play Store bloccato | Usare l’APK release firmato via file manager o ADB; non usare mirror |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | L’app esistente ha un certificato diverso; non cancellare dati senza copia |
| OTA rifiutato | Usare il binario applicativo corretto, non l’immagine USB completa |

Per compilazione, pin e rilascio vedere la [guida tecnica](GUIDA_TECNICA.md).

## 11. Partecipare al test chiuso

La pubblicazione su Google Play può richiedere almeno 12 tester iscritti
continuativamente per 14 giorni. Il referente invia il link di opt-in della
traccia chiusa e raccoglie feedback tramite un canale dedicato. È utile invitare
16 persone per avere un margine se qualcuno abbandona.

Testers Community può aiutare a trovare partecipanti, ma richiede a sua volta
un dispositivo con Google Play. Un APK installato via ADB sul telefono da banco
serve al collaudo del robot e non sostituisce l’iscrizione Play. Non automatizzare
clic, aperture dell’app o installazioni: i tester devono aderire e provare
realmente l’app con i propri account e dispositivi.
