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
- `assets/virtualjoystick.js` è l’asset già presente nel repository originale;
  mantenerne la provenienza insieme agli asset originali nel rilascio firmware.
- Icona robot e banner store sono disegnati geometricamente nel progetto.
  L’esportazione del banner usa il font DejaVu Sans, con la sua licenza
  [DejaVu Fonts](https://dejavu-fonts.github.io/License.html).

Il flusso USB prende spunto dall’app locale DiylogicInstaller indicata
dall’utente. Il protocollo del nuovo flasher è specifico per ESP8266 e non
riusa il flasher ESP32/ESP32-S3 come se fosse compatibile.

Le licenze dei componenti esterni non attribuiscono automaticamente una
licenza al codice originale ECOBOT. Prima della distribuzione pubblica,
completare la scelta di licenza del progetto e conservare gli avvisi dei
componenti effettivamente distribuiti.
