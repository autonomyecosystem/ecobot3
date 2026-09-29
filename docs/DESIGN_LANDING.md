# ECOBOT-3 — identità solare

Revisione del 29 settembre 2026, richiesta dal prof. Giuseppe David.
Il numero del progetto è un omaggio a Daitarn 3: questo riferimento personale
guida la nuova grafica della landing su https://ecobot3.scuoleaperte.eu/.

## Scelte visive

- Blu notte `#101e37`, blu armatura `#245daa`, rosso `#e4554e`, oro `#f6c65b`.
- Fondo carta `#f7f3e9` per i contenuti e caratteri grandi per i titoli.
- Mascotte originale in SVG: armatura a campiture, emblema solare, numero 3.
- Reticolo, raggi, cornici e piccoli dettagli da tavola di progetto.
- Il robot didattico è nella sezione «Il nostro superpotere? Costruire insieme»,
  con selezione accessibile di telaio, circuiti e codice.
- Una nota attribuisce a Daitarn 3 l'ispirazione del nome. Nessuna cronologia
  o collegamento storico ulteriore è stato aggiunto.

La mascotte rappresenta l'immaginazione del progetto. Il sole è un elemento
grafico: non descrive un sistema di alimentazione del robot reale.

## Risorse e provenienza

- `assets/ecobot-solare.svg` e `assets/favicon.svg`: disegni vettoriali originali
  realizzati per questa landing; nessun fotogramma o logo della serie incorporato.
- Riferimenti visivi consultati: [sito ufficiale Daitarn 3](https://www.daitarn3.net/)
  e [archivio robot Sunrise](https://roboken.sunrise-world.net/reference/detail/?id=1655).
- Barlow Condensed ExtraBold: [progetto Barlow](https://github.com/jpt/barlow),
  distribuzione [Google Fonts](https://github.com/google/fonts/tree/main/ofl/barlowcondensed).
  File locale `assets/barlow-condensed-800.ttf`, licenza SIL OFL 1.1 in
  `assets/barlow-OFL.txt`. Nessun font caricato da server terzi durante la visita.
- Le immagini del laboratorio e dell'app e i testi operativi sono quelli già
  presenti nel progetto. La figura del veicolo è un'illustrazione concettuale.

## Accessibilità e manutenzione

Testo alternativo della mascotte, salto al contenuto, un solo titolo principale,
menu da tastiera, schede del robot con frecce/Home, FAQ native, navigazione senza
JavaScript e rispetto di `prefers-reduced-motion`. Le verifiche browser coprono
1440, 768, 390 e 320 pixel, immagini, ancore, download e assenza di richieste esterne.

Il sito rimane statico, con CSP limitata alla stessa origine. La distribuzione
segue GitHub privato, registrazione ACC e Cloudflare Pages. La fonte editoriale
è `Ecobot-3-fw/landing/`, la copia pubblicabile `Ecobot3-site/public/`.

## Anteprima dei collegamenti

`assets/ecobot3-social.png` (1200 × 630) applica la stessa identità alle anteprime
Open Graph di landing, guida, procedura USB e privacy. Include mascotte, titolo
e dominio, con contenuti centrali leggibili anche in formato ridotto.
Il generatore `Ecobot3-site/scripts/render-social-card.mjs` usa solo SVG e font
locali e rende la composizione con Playwright; non richiede chiamate esterne.

Per rigenerarla dalla radice del repository sito:

```sh
ECOBOT_PLAYWRIGHT_MODULE=/percorso/playwright/index.mjs \
ECOBOT_BROWSER=/percorso/chrome \
node scripts/render-social-card.mjs
```

L'immagine PNG è un file pubblicato sul dominio: i servizi di condivisione
possono conservare in cache una precedente anteprima finché non la aggiornano.
