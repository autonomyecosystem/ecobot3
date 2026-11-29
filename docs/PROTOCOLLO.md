# Protocollo locale ECOBOT-3, versione 2

Revisione 1, dal firmware 1.1.0. La revisione aggiunge campi, endpoint e codici
di errore senza cambiare il formato dei messaggi della versione 2: WebUI e app
Android 1.0.x continuano a funzionare. I client controllano `protocol == 2` e
leggono `features` per le funzioni aggiunte. Un campo sconosciuto va ignorato.

HTTP su `192.168.4.1:80`, rete AP aperta, fino a due stazioni. L’app Android usa
`Network.openConnection` sulla rete Wi-Fi selezionata. Lock e token coordinano
i client: **non sono autenticazione**. Chi è nella rete può usare lo STOP
globale. Nessuna password WPA2 introdotta.

## Sessione e movimento

1. `GET /getinfo`: capacità statiche, da leggere una volta per collegamento.
   Campi della versione 2: `protocol`, `board`, `version`, `otaMaxBytes`,
   `watchdogMs`, `ssid`, `debugSerial`. Dalla revisione 1 anche
   `protocolRevision`, `id`, `name`, `rampMs`, `lockTimeoutMs`, `maxClients`,
   `emergencyStop`, `actions` e `features`. `version` è la versione reale del
   firmware, letta da `version.txt` in compilazione; fino al firmware 1.0.0
   valeva sempre `"1.0.0"`. `id` contiene i 12 caratteri esadecimali del MAC
   dell'access point: identifica il robot anche dopo una rinomina. Firmware
   precedenti senza protocollo 2 richiedono l’aggiornamento iniziale USB.
2. Il client genera `cid` casuale non zero, 1–8 cifre esadecimali, diverso per
   ogni app/tab. `GET /lock?cid=…` risponde
   `OK;sid=1234abcd;seq=0;protocol=2` oppure HTTP 423 `LOCKED`.
3. Tutti i comandi protetti includono `cid` e `sid`. Il lock scade dopo 8 s
   senza richieste valide. L’identità non è dedotta dall’indirizzo IP o dal
   numero di telefoni connessi.
4. `GET /jsData.html?x=…&y=…&seq=…&cid=…&sid=…`: assi interi da -100 a 100,
   sequenza da 1 a 65535, poi riparte da 1. Confronto con aritmetica a 16 bit.
   Risposta `ACK;seq=N;x=X;y=Y;ms=M;estop=0`, oppure `STOP;…` per `(0,0)`.
   Duplicati o comandi vecchi di movimento: 409 `OLD;…`.
5. Uno STOP sequenziato arresta anche se duplicato e non arretra il contatore.
   `/S` arresta senza lock e invalida la sessione: i pacchetti della vecchia
   sessione non possono rimettere in moto il robot. L’app lo usa al rilascio,
   poi riacquisisce a STOP confermato; il pulsante STOP e il background
   richiedono ripresa esplicita.

I client mantengono al massimo un movimento ordinario in volo, sostituiscono
i movimenti pendenti con l’ultimo e danno priorità allo STOP. Un ACK valido
deve avere stato e sequenza attesi e arrivare entro 900 ms. Nessun riavvio del
movimento da ACK tardivi dopo invalidazione locale. Cadenza di movimento
300 ms, heartbeat da fermo 1000 ms Android / 1200 ms WebUI.

Il firmware attenua il comando dopo 700 ms senza aggiornamento e arresta
entro il watchdog 1800 ms più un ciclo di controllo. HTTP e flash non tengono
il mutex durante attese di rete. Il pulsante di emergenza fisico, se
configurato, impedisce il movimento e richiede una nuova sessione al rilascio.

## Altri endpoint

| Metodo e percorso | Parametri / risultato |
| --- | --- |
| `GET /status` | rev. 1; stato dinamico JSON, sola lettura, non rinnova né acquisisce il lock |
| `GET /lock` | `cid`, opzionali `sid&release=1`; rilascio verificato e arresto |
| `GET /servo` | protetto; `pan` e/o `tilt` interi da 0 a 180, risposta `OK;pan=P;tilt=T` |
| `GET /getservo` | JSON `pan`, `tilt` |
| `GET /action` | protetto; `type=1` cannone, 2 sirena, 3 luci toggle, 4 infrarossi; tipi in `getinfo.actions` |
| `GET /getstates` | JSON booleani `f1`…`f4` |
| `GET /getname` | JSON `name`; SSID completo in `/getinfo` |
| `GET /rename` | protetto; `name` 1–32 caratteri ASCII alfanumerici, spazio, `-_.`; arresto e riavvio AP |
| `GET /reboot` | protetto; arresto prima del riavvio |
| `GET /getdrive` | JSON configurazione |
| `GET /savedrive` | protetto; tutti i campi sotto, arresto prima del salvataggio |
| `GET /otaon` | protetto; arresta le uscite e abilita OTA per quella sessione, 120 s |
| `POST /update` | protetto; binario grezzo, `Content-Type: application/octet-stream` |
| `GET /update` | pagina di aggiornamento locale, anche Safari |
| `GET /`, `/joystick.html` | WebUI gzip |
| `GET /move`, `/movedir` | legacy: solo `S=1`; per muoversi usare `/jsData.html` sequenziato |

Campi obbligatori `/savedrive`: `pwmMin` 0–200, `deadZone` 0–50, `expo`
0.5–3, `turnMix` 0.1–1, `spinBand` 0–0.5, `slewRate` 600–3000, `brakeZero`
0–50, `wifiChannel` 1–13, `invertLeft`, `invertRight`, `invertSteering` 0/1.
Parametri non validi: 400; errore NVS: 500 `STORAGE_FAILED`; cambio canale:
`OK:CH_CHANGED`, richiede riconnessione.

Durante OTA i comandi di movimento e azione sono bloccati. Dimensione
massima 0x180000; magic E9, validazione immagine SDK e `project_name` della
stessa variante hardware. La partizione attiva cambia solo dopo verifica.
Un upload incompleto lascia selezionata l’app precedente. Non si attesta
un rollback automatico dopo un’immagine formalmente valida ma non avviabile:
in quel caso è disponibile il ripristino USB.

Il firmware risponde 400 a parametri errati, 403 se OTA non armato, 409 se
occupato o sequenza vecchia, 411 a upload senza `Content-Length`, 413 a
dimensione errata, 415 a formato HTTP errato, 423 a controllo occupato/scaduto o
emergenza, 503 a funzione non disponibile. Un 404 indica soltanto un percorso
inesistente, per esempio `/status` su un firmware 1.0.0.

## Stato dinamico (`/status`, revisione 1)

```json
{"protocol":2,"control":"self","seq":42,"estop":false,"moving":true,"x":0,"y":80,
 "ota":"idle","busy":false,"pan":90,"tilt":90,"f1":false,"f2":false,"f3":true,
 "f4":false,"uptimeMs":123456,"freeHeap":31000}
```

`control` vale `free`, `self` o `other`. Il valore `self` richiede `cid` e
`sid` validi; soltanto in quel caso è presente `seq`, l'ultima sequenza
accettata. `ota` vale `idle`, `armed` o `busy`. `busy` indica un riavvio o un
riavvio dell'AP in corso. Le chiavi `f3` e `f4` mancano se `debugSerial` è vero.
Il polling non mantiene la sessione: il keepalive resta `/jsData.html`.

## Codici di risposta testuali

Il corpo è un token ASCII stabile, eventualmente seguito da campi `;chiave=valore`.
I client confrontano il token e mostrano all'utente un proprio testo localizzato.

| HTTP | Corpo | Significato |
| --- | --- | --- |
| 400 | `INVALID` | `x`, `y` o `seq` di `/jsData.html` assenti o fuori intervallo |
| 400 | `INVALID_SERVO` | nessun angolo o angolo non intero fuori da 0–180 |
| 400 | `TYPE_REQUIRED`, `ACTION_UNKNOWN` | `type` assente o non previsto |
| 400 | `NAME_REQUIRED`, `NAME_INVALID` | nome vuoto, oltre 32 caratteri o con caratteri non ammessi |
| 400 | `INVALID_DRIVE_CONFIG`, `CID_REQUIRED` | parametri di guida o `cid` non validi |
| 400 | `OTA_FAILED;reason=…` | `NOT_ESP8266_IMAGE`, `WRONG_BOARD`, `IMAGE_INVALID`, `INCOMPLETE`, `TIMEOUT`, `RECEIVE`, `FLASH_BEGIN`, `FLASH_WRITE`, `BOOT_PARTITION` |
| 403 | `OTA_DISABLED` | OTA non armato, scaduto o armato da un'altra sessione |
| 409 | `BUSY`, `OTA_ARMED`, `OLD;…` | riavvio/OTA in corso, OTA armato, sequenza superata |
| 411 | `LENGTH_REQUIRED` | upload `chunked`: serve `Content-Length` |
| 413 | `INVALID_SIZE` | immagine sotto 32 byte o oltre la partizione |
| 415 | `OCTET_STREAM_REQUIRED` | `Content-Type` diverso da `application/octet-stream` (parametri ammessi) |
| 423 | `LOCKED`, `ESTOP;…` | controllo di un altro client o sessione scaduta; emergenza fisica |
| 500 | `STORAGE_FAILED` | scrittura NVS non riuscita |
| 503 | `ACTION_UNAVAILABLE`, `WEB_CONTENT_CRC` | luci e infrarossi disattivati da `debugSerial`; WebUI danneggiata |

Fino al firmware 1.0.0 alcuni errori erano frasi italiane e un'azione sconosciuta
rispondeva 404. I client non devono dipendere da quei testi.

## Indicazioni per client nativi

- **Rete.** Vincolare ogni richiesta alla rete Wi-Fi del robot, che non ha
  Internet. Android usa `Network.openConnection`; iOS si collega con
  `NEHotspotConfiguration` e trova il robot sull'interfaccia Wi-Fi. Indirizzo
  fisso `http://192.168.4.1`, solo HTTP in chiaro: va consentito nella
  configurazione di sicurezza di rete dell'app (ATS su iOS).
- **Connessioni.** Le risposte API, escluse pagine e script della WebUI,
  contengono `Connection: close`. Il server
  gestisce `CONFIG_LWIP_MAX_SOCKETS - 4` connessioni contemporanee, quattro
  nella configurazione attuale, e chiude la meno recente quando ne arriva una
  nuova. Un client non deve tenere connessioni inattive aperte e deve
  usare timeout brevi: connessione 800 ms, risposta 1–1,2 s, con ACK
  considerato valido entro 900 ms.
- **Una richiesta di movimento alla volta.** Le richieste sono servite in
  ordine da un solo task. Accodare servo e azioni dietro al movimento, senza
  parallelismo, e dare sempre la precedenza a `/S`.
- **Ciclo di vita.** All'avvio leggere `/getinfo`, chiamare `/lock`, poi
  inviare movimento ogni 300 ms o heartbeat ogni 1000 ms. In background o alla
  perdita della rete: `/S` e nessuna ripresa automatica. Con lo stesso `cid` un
  nuovo `/lock` restituisce la sessione ancora attiva e la sua sequenza.
- **Identità.** Usare `id` per riconoscere un robot già visto; `ssid` e `name`
  cambiano con la rinomina. Dopo `/rename` l'SSID è esattamente il nome scelto,
  anche quando coincide con `ECOBOT-3`.
- **Portale captive.** Senza una sessione attiva il firmware reindirizza i
  controlli di connettività di Android e Apple verso `/launch`, per aprire la
  WebUI dal browser. iOS può quindi mostrare il foglio di accesso alla rete
  mentre l'app si collega: il comportamento va verificato su iPhone reale
  prima di decidere se cambiare questa regola. Con una sessione attiva i
  controlli ricevono `204` o `Success`.
- **CORS.** Non è abilitato. Un'app nativa non ne ha bisogno; una pagina web
  servita da un'altra origine non può pilotare il robot.

## Installazione USB Android

Driver `usb-serial-for-android` 3.10.0, porta 115200 8N1, reset DTR/RTS oppure
BOOT manuale. Sincronizzazione ROM e identificazione ESP8266 prima di caricare
lo stub Espressif 1.2.1 in RAM. Lettura JEDEC: flash almeno 4 MB. Scrittura
sequenziata SLIP con checksum XOR, verifica MD5 dell’intera immagine scritta,
riavvio solo dopo digest corrispondente. Il catalogo delle immagini incluse
ha SHA-256; anche lo stub incluso viene verificato per SHA-256.

Il servizio Android `connectedDevice` mantiene connessione e wake lock durante
il flash iniziato dall’utente. Nessuna installazione automatica al collegamento
USB e nessun download runtime. Un processo terminato o un cavo scollegato
richiedono di ripetere la scrittura: non viene mostrato un successo presunto.

Riferimenti: [protocollo Espressif](https://docs.espressif.com/projects/esptool/en/latest/esp8266/advanced-topics/serial-protocol.html),
[USB host Android](https://developer.android.com/develop/connectivity/usb/host),
[servizio connectedDevice](https://developer.android.com/develop/background-work/services/fgs/service-types#connected-device).
