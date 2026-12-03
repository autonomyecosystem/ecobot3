# ECOBOT-3 · Robotica Creativa

**Piccoli robot, grandi idee.** ECOBOT-3 è il robot didattico del progetto
**Robotica Creativa** del [Team Scuole Aperte](https://scuoleaperte.eu/il-team.html),
un gruppo di docenti di Catania. Il progetto nasce all'I.C. "Federico De Roberto".
Questo repository raccoglie tutto ciò che serve per far muovere il robot:
firmware per ESP8266, pagina di guida integrata, app Android e documentazione.

[Sito del progetto](https://ecobot3.scuoleaperte.eu/) ·
[Scarica l'app Android](https://github.com/autonomyecosystem/ecobot3/releases/latest) ·
[Installazione via USB](https://ecobot3.scuoleaperte.eu/flash) ·
[Manuale d'uso](docs/MANUALE_USO.md) ·
[Protocollo](docs/PROTOCOLLO.md)

## Il progetto didattico

[Robotica Creativa](https://scuoleaperte.eu/progetti/progetto-robotica-creativa.html)
è un laboratorio di tecnologia, scienze e creatività per la scuola secondaria di
primo grado e, in continuità, per le classi quinte della primaria. Gli studenti
progettano e costruiscono robot capaci di muoversi nello spazio. Il telaio nasce
da materiali di recupero, come vecchi PC e periferiche; i ruoli ruotano e ogni
contributo conta.

Il percorso segue quattro tappe:

1. **Immagina**: si sceglie una piccola sfida, si disegna il progetto e si
   riconoscono i componenti.
2. **Costruisci**: si montano telaio, ruote e supporti. L'adulto verifica
   cablaggi, alimentazione e batterie.
3. **Sperimenta**: si prevede il movimento, si prova un percorso, si confrontano
   distanze e tempi.
4. **Racconta**: si prepara la carta d'identità del robot e si descrive una
   modifica, il suo effetto e il tentativo successivo.

Il "3" del nome è un omaggio a Daitarn 3 e ai robot animati degli anni Ottanta.
Il progetto fa parte di [Scuole Aperte](https://scuoleaperte.eu/), la piattaforma
del team per una scuola inclusiva, laboratoriale e aperta al territorio.
[Guarda la sintesi del laboratorio su YouTube](https://www.youtube.com/watch?v=uEFPKoT3FII).

## Come funziona

```text
 Telefono o tablet                   ECOBOT-3 (ESP8266)
┌──────────────────┐   Wi-Fi aperto  ┌───────────────────────────┐
│ App Android      │ ──────────────▶ │ Access point 192.168.4.1  │
│ oppure browser   │  HTTP locale,   │ Firmware ECOBOT-3         │──▶ motori
│ (anche iPhone)   │  senza Internet │ WebUI integrata           │──▶ torretta pan/tilt
└──────────────────┘ ◀────────────── │ STOP prioritario, watchdog│──▶ luci, sirena, IR, cannone
                       ACK e stato   └───────────────────────────┘
```

Il robot crea una propria rete Wi-Fi e ospita la pagina di guida: per comandarlo
non serve Internet. Il telefono si collega direttamente al robot. Il firmware
ferma i motori se i comandi smettono di arrivare.

## Contenuto del repository

| Percorso | Contenuto |
| --- | --- |
| [`main/`](main) | Firmware in C per ESP8266_RTOS_SDK v3.4: guida, torretta, azioni, OTA, Wi-Fi |
| [`assets/`](assets) | WebUI servita dal robot, compresa la pagina di aggiornamento `/update` |
| [`android/`](android) | App Android nativa in Kotlin e Jetpack Compose: guida e installazione USB OTG |
| [`config/`](config) | Le tre configurazioni hardware supportate |
| [`docs/`](docs) | Manuale d'uso, guida tecnica, protocollo, collaudo, distribuzione |
| [`landing/`](landing) | Sito statico del progetto, pubblicato su ecobot3.scuoleaperte.eu |
| [`store/`](store) | Scheda Google Play, grafica e informativa privacy |
| [`tests/`](tests), [`tools/`](tools) | Test e script di build, confezionamento e verifica |

## Per iniziare

**Il robot ha già il firmware?** Collega il telefono alla rete Wi-Fi del robot.
Con Android usa l'app ECOBOT-3. Con qualsiasi browser, compreso Safari, apri
`http://192.168.4.1/`.

**Robot nuovo?** Installa l'app su un telefono Android 10 o successivo e scegli
«No, prima installazione» («No, installa via USB» nella 1.0.1). Servono un adattatore USB OTG e un cavo dati. Le immagini
firmware per le tre schede sono incluse nell'app. La procedura completa è sul
[sito](https://ecobot3.scuoleaperte.eu/flash).

L'APK firmato è nelle [release](https://github.com/autonomyecosystem/ecobot3/releases/latest),
con checksum in `SHA256SUMS`. La pubblicazione su Google Play è in preparazione.

### Hardware supportato

| Variante | Scheda | Driver motori |
| --- | --- | --- |
| `d1mini_mx1919` (consigliata) | Wemos D1 mini | MX1919H |
| `esp12e_l293d` | ESP-12E con motor shield | L293D |
| `d1mini_dual_pwm` | Wemos D1 mini | doppio PWM/DIR |

Torretta pan/tilt su GPIO14/GPIO12, buzzer GPIO15, cannone GPIO13, luci GPIO1,
infrarossi GPIO3. Flash minima 4 MB. I dettagli dei pin sono nella
[guida tecnica](docs/GUIDA_TECNICA.md).

## Sviluppo

### Firmware (Linux x86-64)

Servono Git, curl, tar, make, un compilatore C e Python con venv. Per i test
della WebUI serve anche Node.js. Il setup scarica SDK, toolchain e dipendenze
in versioni fissate e li isola in `.tools/`.

```bash
tools/setup-firmware.sh                 # una volta
tools/build-firmware.sh d1mini_mx1919   # oppure esp12e_l293d, d1mini_dual_pwm
tools/test-firmware.sh                  # test C (ASan/UBSan), WebUI e asset
tools/build-firmware.sh d1mini_mx1919 -p /dev/ttyUSB0 flash
```

La WebUI in `assets/` viene compressa e incorporata nel firmware a ogni build.
La versione del firmware si trova in [`version.txt`](version.txt).

### App Android

JDK 17 e Android SDK con piattaforma 36. Compila prima le tre varianti firmware:
l'app le include per l'installazione USB.

```bash
android/gradlew -p android :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Pacchetto `it.ecobot.controller`, Android 10 o successivo, target API 36. Per una
build release firmata usa una **tua** chiave in `android/signing.properties`,
partendo dal modello `.example`. Chiavi e password non vanno mai nel repository.

### Scrivere un client

App e WebUI parlano lo stesso protocollo HTTP locale, documentato in
[`docs/PROTOCOLLO.md`](docs/PROTOCOLLO.md). Il documento descrive sessione e
lock, sequenze e ACK, STOP, watchdog, `/getinfo` e `/status`, codici di errore
e OTA. Contiene anche indicazioni per app native Android e iOS.

## Stato del progetto

- Firmware **1.1.0** e app **1.0.1**: build e test software superati sulle tre
  varianti.
- App 1.0.0 disponibile sulla traccia di test interno di Google Play.
- Collaudo fisico su robot reali, test chiuso Play e pubblicazione in
  produzione **ancora da completare**. Il registro delle prove è in
  [`docs/COLLAUDO.md`](docs/COLLAUDO.md); attività e prossimi passi sono in
  [`docs/STATO.md`](docs/STATO.md).

## Sicurezza

ECOBOT-3 è pensato per l'uso in classe sotto la supervisione di un adulto.
La rete Wi-Fi del robot è aperta per semplicità didattica. Il lock di sessione
coordina i client ma **non è autenticazione**: chiunque sia collegato alla rete
può premere STOP. Prima di alimentare i motori, controlla batterie, cablaggi e
spazio libero intorno al robot. Le
[condizioni d'uso](https://ecobot3.scuoleaperte.eu/condizioni) contengono le
indicazioni complete.

## Contribuire

Il progetto è sviluppato dal Team Scuole Aperte insieme ai collaboratori del
repository. Segnalazioni, idee per il laboratorio e proposte di modifica sono
benvenute tramite [issue](https://github.com/autonomyecosystem/ecobot3/issues)
e pull request. Prima di proporre modifiche al firmware esegui
`tools/test-firmware.sh`; per l'app esegui test e lint Gradle. Le prove su robot
reale vanno annotate in `docs/COLLAUDO.md`.

Assistenza: [bytefullness@gmail.com](mailto:bytefullness@gmail.com).

## Licenza

- Codice (firmware, WebUI, app, script e test): [MIT](LICENSE).
- Documentazione, manuali, testi del sito e grafica originale:
  [CC BY-SA 4.0](docs/LICENSE.md).
- I componenti di terze parti mantengono le proprie licenze, elencate in
  [`THIRD_PARTY.md`](THIRD_PARTY.md). Il font Barlow usa la licenza OFL.

© 2026 Giuseppe David e Team Scuole Aperte, [scuoleaperte.eu](https://scuoleaperte.eu/).
