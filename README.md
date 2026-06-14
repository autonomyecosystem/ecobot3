# ECOBOT-3 ESP8266 RTOS SDK Port

Firmware port of the original PlatformIO/Arduino ESP8266 project to Espressif **ESP8266_RTOS_SDK IDF-style** APIs.

## PlatformIO Build

This project now includes a PlatformIO layout:

- `platformio.ini`
- `src/main.c`
- `src/drive.h`
- `src/web_assets.h`
- `tools/pio_prebuild.py`

Build the default MX1919H D1 mini style target:

```powershell
pio run -e d1mini_mx1919
```

Other environments:

```powershell
pio run -e esp12e_l293d
pio run -e d1mini_dual_pwm
```

Flash and monitor:

```powershell
pio run -e d1mini_mx1919 -t upload
pio device monitor -b 115200
```

The configured PlatformIO platform is:

```ini
platform = https://github.com/WallaceWilliam/framework-esp8266-rtos-sdk-idf-platformio.git
framework = esp8266-rtos-sdk
```

This is intentional. The official PlatformIO `platformio/framework-esp8266-rtos-sdk`
package is SDK 1.5 beta and is not compatible with this `app_main`/IDF-style port.

## Make Build

Install ESP8266_RTOS_SDK v3.4 and set `IDF_PATH` to that SDK, then build from this folder:

```powershell
make defconfig
make menuconfig   # optional: ECOBOT-3 -> Motor board
make -j4
```

Flash with the SDK tools after selecting the correct serial port:

```powershell
make flash monitor ESPPORT=COMx
```

## Notes

- This is for ESP8266/D1 mini hardware. It is not an ESP32 port.
- Web endpoints and WebUI protocol are kept compatible with the Arduino firmware.
- Persistence moved from Arduino EEPROM emulation to NVS. Existing EEPROM settings are not migrated automatically.
- `/update` implements native HTTP OTA upload. Arduino IDE OTA discovery/protocol is intentionally not carried over.
- Captive DNS resolves all names to `192.168.4.1`; this also makes names like `robot.local` usable while connected to the robot AP.

## Regenerate Web Assets

```powershell
python tools\generate_web_assets.py --src assets --out src\web_assets.h
```

PlatformIO runs the same generator automatically before each build.
