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

Il 29 settembre 2026 il docente ha scelto `https://ecobot3.scuoleaperte.eu/`
e autorizzato il rilascio con passaggio su GitHub. La cartella `landing/` è
la sorgente editoriale; `../../Ecobot3-site/public/` è la copia pubblicabile
del repository privato `autonomyecosystem/ecobot3-site`, branch `main`.
Progetto Cloudflare Pages: `scuoleaperte-ecobot3`. Il dossier ACC registra
candidato ed esito; l'executor DIYLOGIC non è abilitato per questo sito.
Non servire la radice del repository firmware, che contiene file di lavoro
e configurazioni private. Il resoconto della pubblicazione verificata è nel documento operativo locale
`docs/PUBBLICAZIONE_WEB.md`, escluso dal repository pubblico.
Il sito non installa cookie, non usa storage, analytics, CDN o font remoti.
Il collegamento YouTube apre il video solo su azione dell’utente.

La landing presenta il download pubblico dell’APK release nel repository
`https://github.com/autonomyecosystem/ecobot3-app/releases/latest`. Dal 30
novembre 2026 il repository si chiama `ecobot3`: GitHub reindirizza il vecchio
indirizzo. Alla prossima pubblicazione del sito aggiornare i link a
`https://github.com/autonomyecosystem/ecobot3/releases/latest`. Il link
Google Play punta al package `it.ecobot.controller` e resta accompagnato da una
nota di disponibilità finché la scheda non è verificata pubblicamente. Il flash
iniziale resta un flusso Android via USB OTG: la landing documenta e collega la
procedura, ma non scrive direttamente il firmware dal browser. URL canonici,
`og:url`, `og:image`, sitemap e metadati social assoluti puntano a
`ecobot3.scuoleaperte.eu`.

`flash.html` spiega al pubblico come scaricare l’APK dalla release ufficiale,
verificare il checksum e installarlo dal file manager Android. I dettagli di
build e collaudo riservati allo sviluppo restano nella documentazione tecnica
del repository firmware.

## Fonti e risorse

La revisione grafica del 29 settembre 2026 usa un'identità solare ispirata a
Daitarn 3, su richiesta del docente che ha indicato l'origine del numero del
progetto. La mascotte `assets/ecobot-solare.svg` e il nuovo simbolo sono SVG
originali; l'illustrazione del robot di laboratorio resta esplorabile a parte.
Barlow Condensed ExtraBold è incluso localmente con licenza SIL OFL
(`assets/barlow-OFL.txt`), senza CDN o richieste esterne. La scheda completa è
in [`DESIGN_LANDING.md`](../docs/DESIGN_LANDING.md).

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
