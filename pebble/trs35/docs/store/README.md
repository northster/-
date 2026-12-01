# 스토어 등록용 자료

`pebble publish`가 그대로 쓸 수 있는 파일과 문구. 파일 이름은 `<플랫폼>_...png` 형식이어야 한다.

- `basalt_screenshot.png`: Pebble Time / Time Steel (컬러, 기본 GREEN · BLACK · WHITE)
- `diorite_screenshot.png`: Pebble 2 SE / HR (흑백, 기본 A PAPER)
- `flint_screenshot.png`: Pebble 2 Duo (흑백, 기본 A PAPER)

데모 빌드(`TRS_DEMO=1`)라 시각은 10:08로 고정되고 날씨·걸음 수는 예시 값이다.

## 이름

TR-S 35

## 짧은 설명 (Short description)

Geometric collage watchface with pixel-cut digits: time, date, weather, steps and a scannable date-time barcode. Color and black & white presets.

## 긴 설명

TR-S 35 is a graphic, industrial-label style watchface drawn entirely with pixel-exact shapes and custom pixel fonts (no antialiasing).

- Big time with corner marks and a minute ruler
- Date (WED 07.10 or Korean-style 10.07 WED)
- Weather from Open-Meteo using your phone's location (no API key), °C / °F
- Steps, goal percentage and distance from Pebble Health
- Battery, phone-disconnect tag and vibration
- Code 128 barcode of the current day and time (DDHHMM) that real scanners read
- Pebble Time: 6 green / white / black color arrangements with a red checker
- Pebble 2 / 2 Duo: 4 black & white presets
- 3 layouts, 12h / 24h; everything set from the phone app's settings page

Source: Apache-2.0 base (peerdavid/pebble-mesh), Silkscreen font (OFL).
