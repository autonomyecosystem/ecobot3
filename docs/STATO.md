# Stato del progetto e prossimi passi

Aggiornato al 3 dicembre 2026. Il registro delle prove reali è in
[`COLLAUDO.md`](COLLAUDO.md); il protocollo condiviso è in
[`PROTOCOLLO.md`](PROTOCOLLO.md).

## Scelte di fondo

- **Hardware ESP8266 invariato.** Si conservano schede e cablaggi del
  laboratorio. Il framework è ESP8266_RTOS_SDK v3.4, perché ESP-IDF recente
  non supporta ESP8266. Tre varianti: D1 mini MX1919H, ESP-12E L293D,
  D1 mini dual PWM.
- **Rete locale, senza Internet né cloud.** Il robot crea un access point
  aperto. La rete resta senza password per semplicità didattica; il lock
  coordina i client ma non autentica.
- **App Android nativa** in Kotlin e Jetpack Compose, con tutte le funzioni
  della WebUI, compresi OTA e installazione del firmware via USB OTG. La prima
  schermata chiede se il robot ha già il firmware ECOBOT: chi lo ha va
  direttamente alla guida.
- **WebUI sempre disponibile** su `192.168.4.1` per iPhone, iPad e come
  soluzione di riserva. Non si filtrano gli user agent.
- **Comandi senza scorrimento.** Torretta, guida e azioni stanno in una
  schermata fissa, così un gesto sui comandi non fa scorrere la pagina.

## Realizzato

- Firmware nativo unico in `main/`, build Linux riproducibile, WebUI
  incorporata dalla sorgente a ogni build.
- Protocollo 2 condiviso da WebUI e app: sessione `cid`/`sid`, sequenze,
  ACK, STOP globale, watchdog indipendente e OTA con verifica dell'immagine
  e della scheda.
- Firmware **1.1.0**, revisione 1 del protocollo, pensata per client nativi:
  versione reale e identità stabile in `/getinfo`, nuovo `/status`, errori
  con codici stabili, socket HTTP dimensionati sulle risorse reali, OTA più
  tollerante.
- App 1.0.1: connessione Wi-Fi locale, guida, torretta, quattro azioni,
  parametri, rinomina, riavvio, OTA, flash USB ESP8266 con verifica, informativa
  privacy offline. Test JUnit, lint e prove strumentali su Android 10.
- App 1.1.1 (versionCode 4) sulla traccia di test interno Google Play e come
  bozza sulla traccia di test chiuso (`alpha`) dal 5 dicembre 2026, al posto
  della 1.1.0 del 3 dicembre: installazione USB con l'app aperta, senza servizio
  in primo piano, quindi senza dichiarazione FGS con video. Nuova grafica
  con l'identità del sito, connessione a schermo intero, azioni con stato
  visibile, parametri con cursori e profili rapidi, guida orizzontale come un
  gamepad, firmware 1.1.0 nelle immagini USB.
  APK 1.0.1 firmato nelle release GitHub.
- Sito del progetto su [ecobot3.scuoleaperte.eu](https://ecobot3.scuoleaperte.eu/).

## Prossimi passi

1. **Collaudo su robot reali** delle tre varianti: direzione motori, servo,
   azioni, STOP al rilascio, watchdog, perdita del Wi-Fi, controllo
   concorrente tra app e WebUI, OTA riuscito e interrotto, Safari e Android
   recenti. Registrare ogni prova in `COLLAUDO.md`.
2. **iPhone:** verificare come si comporta il foglio di accesso alla rete di
   iOS con il portale captive del robot, prima di un eventuale client iOS.
3. **App 1.1.1:** installarla dalla traccia interna e provare un flash USB
   completo prima di inviare il test chiuso alla revisione; completare il collaudo
   dettagliato in `COLLAUDO.md` e i valori dei profili rapidi; aggiornare
   landing, screenshot e icona dello store e l'APK nelle release GitHub. Può
   adottare `/status` e `features` per mostrare lo stato del robot con una
   sola richiesta e segnalare gli errori con testi propri.
4. **Google Play:** registrare in Console l'URL dell'informativa già online
   (`https://ecobot3.scuoleaperte.eu/privacy`), completare pubblico 8+ e
   Families, Sicurezza dei dati, video del servizio USB, paesi e gruppo tester
   sul test chiuso (`alpha`), poi inviare in revisione la bozza 1.1.0 già
   creata. La produzione richiede almeno 12 tester attivi per 14 giorni.
