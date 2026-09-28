# Landing ECOBOT-3

Sito statico italiano, autonomo e senza dipendenze runtime. `index.html` racconta
le origini scolastiche, il robot, il firmware e l’app; `guida.html` raccoglie
percorso didattico, primo avvio, varianti e risorse; `flash.html` contiene la
procedura operativa per il flash USB, il BOOT manuale, la verifica e l’OTA.
Non sostituisce la WebUI in `assets/` e non viene incorporato nel firmware.

## Anteprima

Dalla radice del repository:

```sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory landing
```

Aprire `http://127.0.0.1:8080`. È possibile anche aprire direttamente
`landing/index.html`: navigazione, illustrazione, FAQ e guida funzionano
senza server. Tutti gli URL interni sono relativi, anche per hosting in
una sottocartella.

## Pubblicazione

La cartella `landing/` è la radice pubblicabile; non servire la radice del
repository, che contiene file di lavoro e configurazioni private.
Nessun deployment pubblico viene eseguito come parte della creazione.
Il sito non installa cookie, non usa storage, analytics, CDN o font remoti.
Il collegamento YouTube apre il video solo su azione dell’utente.

Prima di una pubblicazione successiva aggiornare la disponibilità dell’app
(attualmente test interno, senza pulsante pubblico Play), stato del collaudo
e copie della documentazione in `risorse/`. Il flash iniziale resta un flusso
Android via USB OTG: la landing documenta e collega la procedura, ma non scrive
direttamente il firmware dal browser. Impostare URL canonico, `og:url`,
`og:image`, sitemap e metadati social assoluti quando si conosce l’indirizzo
pubblico definitivo.

`flash.html` include anche il percorso per un telefono da banco senza Play
Store: APK release firmato e installazione ADB/file manager. Questo percorso è
solo per il collaudo fisico; il sideload non iscrive un account al test chiuso
Google Play e non sostituisce i tester necessari alla pubblicazione.

## Fonti e risorse

- Scheda originale `Restyle_2026-27/Modelli_originali/Scheda progetto Robotica Educativa.docx`.
- Scheda corrente `Restyle_2026-27/Schede/04_Robotica_educativa_e_creativa.docx`.
- `README.md`, `docs/PROTOCOLLO.md`, `docs/COLLAUDO.md` e piano corrente del repository.
- Screenshot Android reale da `store/graphics/screenshots/02-controls.png`, ridimensionato in WebP.
- Miniatura del video `uEFPKoT3FII` già presente nel portale locale dei laboratori;
  ritaglio delle sole bande nere, senza aggiunte alla scena.
- Illustrazione vettoriale originale nella pagina: rappresentazione concettuale,
  non fotografia o schema di montaggio del robot. Nessun sensore non supportato
  è presentato come funzione del firmware.
- Informativa app derivata da `store/privacy-it.html`, con una sezione separata
  per la landing. Nessun dettaglio privato dell’organizzazione scolastica incluso.

Nessun costo del vecchio progetto è presentato come preventivo attuale;
L298N non è dichiarato compatibile con le tre build presenti; non si attribuiscono
editor a blocchi, autonomia o misure di collaudo hardware non documentati.

## Verifica della pagina

La verifica browser usa Playwright già disponibile nell’ambiente, senza
aggiungere dipendenze al firmware:

```sh
ECOBOT_PLAYWRIGHT_MODULE=/percorso/playwright/index.mjs \
ECOBOT_BROWSER=/percorso/chrome \
node tools/check-landing.mjs
```

Avvia prima il server sopra. `ECOBOT_LANDING_URL` permette di cambiare URL;
`ECOBOT_LANDING_RESULTS` cambia la destinazione delle schermate (predefinita:
`build/landing-checks`). Verifica layout desktop/mobile, tastiera, menu, FAQ,
illustrazione, procedura flash, download, link interni, assenza di richieste
esterne e fallback senza JavaScript. Non esegue comandi sul robot e non tenta
di flashare la scheda dal browser.
