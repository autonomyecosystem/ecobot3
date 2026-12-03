# Componenti e attribuzioni

- **ESP8266_RTOS_SDK v3.4**, Espressif Systems, commit
  `89a3f254b63819035f65d9c5dcdae8864f1a6a8a`.
  [Sorgenti e licenza](https://github.com/espressif/ESP8266_RTOS_SDK/tree/v3.4).
  Apache-2.0 per il SDK; i componenti incorporati conservano le proprie licenze,
  tra cui FreeRTOS (MIT), lwIP (BSD), mbedTLS (Apache-2.0) e wpa_supplicant (BSD).
  Il setup mantiene sorgenti e avvisi originali in `.tools/ESP8266_RTOS_SDK`.
- **esp-flasher-stub v1.2.1**, Espressif Systems. Usato in RAM per installazione
  USB e verifica MD5. Distribuito scegliendo la licenza MIT dell’upstream
  Apache-2.0 OR MIT. Binario, hash, fonte e testo della licenza sono negli
  asset Android `usb/`.
- **usb-serial-for-android 3.10.0**, Mike Wakerly, Kai Morich e contributori,
  [MIT](https://github.com/mik3y/usb-serial-for-android/tree/v3.10.0).
  Testo incluso negli asset Android `usb/`.
- **AndroidX / Jetpack Compose**, Android Open Source Project, Apache-2.0;
  **Kotlin e kotlinx.coroutines**, JetBrains e contributori, Apache-2.0.
  Le versioni usate sono dichiarate nel progetto Gradle.
- `assets/virtualjoystick.js` proviene dal firmware originale del laboratorio e
  corrisponde nella struttura a **virtualjoystick.js** di Jerome Etienne,
  [MIT](https://github.com/jeromeetienne/virtualjoystick.js). Conservare
  questa attribuzione se il file viene ridistribuito.
- Font **Barlow Condensed**, The Barlow Project Authors, SIL Open Font License 1.1:
  `landing/assets/barlow-OFL.txt`.
- Font dell’app Android: **Barlow** e **Barlow Condensed** (The Barlow Project
  Authors) e **IBM Plex Mono** (IBM Corp.), SIL Open Font License 1.1, dalla
  [raccolta Google Fonts](https://github.com/google/fonts/tree/main/ofl).
  File in `android/app/src/main/res/font/`, testi delle licenze negli asset
  Android `licenses/Barlow-OFL.txt` e `licenses/IBMPlexMono-OFL.txt`.
- Mascotte solare dell’app: `res/drawable-nodpi/ecobot_mascot.webp`, resa
  dell’illustrazione originale `landing/assets/ecobot-solare.svg`.
- Icona robot (oro su blu notte) e banner store sono disegnati geometricamente nel progetto.
  L’esportazione del banner usa il font DejaVu Sans, con la sua licenza
  [DejaVu Fonts](https://dejavu-fonts.github.io/License.html).

Il flusso USB prende spunto dall’app locale DiylogicInstaller indicata
dall’utente. Il protocollo del nuovo flasher è specifico per ESP8266 e non
riusa il flasher ESP32/ESP32-S3 come se fosse compatibile.

Il codice originale ECOBOT-3 è distribuito con [licenza MIT](LICENSE), la
documentazione con [CC BY-SA 4.0](docs/LICENSE.md). Le licenze dei componenti
esterni restano le loro: conservare gli avvisi dei componenti effettivamente
distribuiti in ogni rilascio.
