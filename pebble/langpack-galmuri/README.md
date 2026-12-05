# 한글 언어팩: 갈무리 글꼴판

[PebbleOS-Korean](https://github.com/atjiki1/PebbleOS-Korean) 언어팩(v4.47.3-ko, full a2)의 번역(STRINGS)은 그대로 두고, 한글 글꼴만 [갈무리](https://github.com/quiple/galmuri)(SIL OFL 1.1) 픽셀 폰트로 바꾼 팩.

![미리보기: 팩에서 디코딩한 14 · 14 굵게 · 18 · 18 굵게 · 24 · 24 굵게 · 28](preview.png)

## 크기 배정

갈무리는 100 단위 격자의 픽셀 사각형으로 그려져 있어서, 원래 크기의 정수배로만 쓰면 번짐 없이 그대로 찍힌다.

| 페블 글꼴 자리 | 일반 | 굵게 |
|---|---|---|
| 14 | Galmuri9 10px | Galmuri11 Bold 12px |
| 18 | Galmuri11 12px | Galmuri11 Bold 12px |
| 24 | Galmuri14 15px | 일반과 같음 |
| 28 | Galmuri11 24px (2배) | 일반과 같음 |
| 36 | Galmuri11 36px (3배) | 일반과 같음 (lite는 28과 공유) |

굵은 글꼴은 12px용으로 그려진 Galmuri11 Bold만 쓴다. 1px 겹친 픽셀 굵게나 2·3배로 키운 Bold는 한글 획이 뭉개져서 읽기 힘들어 큰 자리의 굵게는 일반체로 둔다.

나머지 글꼴 자리(Bitham, Roboto, Leco 등)는 원래 팩과 같은 Gothic 자리를 공유한다.

## 글자 수

페블 글꼴 하나의 오프셋 표는 64KB를 넘을 수 없어서 글꼴마다 약 10,920자가 한계다. 현대 한글 11,172자가 다 들어가지 않기 때문에 아래 순서로 채운다. 원래 팩도 10,948자로 같은 한계가 있다.
1. KS X 1001(EUC-KR)에 있는 글자: 자주 쓰는 한글 2,350자, 기호, 가나 등. 한자는 제외
2. 한글 자모
3. 겹받침(ㄳ ㄵ ㄶ ㄺ~ㅀ ㅄ)이 없는 나머지 음절
4. 나머지 음절 (예산이 남는 만큼)

글꼴마다 드물게 쓰는 음절 약 650~1,080자가 빠지고, 빠진 글자는 워치에 네모(□)로 나온다.

## 빌드

```sh
git clone --depth 1 https://github.com/coredevices/pebbleos-translations
npm pack galmuri && tar xzf galmuri-*.tgz          # package/dist/*.ttf
pip install fonttools freetype-py
python3 build_galmuri.py <원래 full.pbl> pebbleos-translations/tools package/dist out/ko_KR-galmuri.pbl
python3 check_pack.py out/ko_KR-galmuri.pbl out/check.png   # CRC 확인 + 팩에서 직접 그려보기
```

`pebbleos-translations`의 `fontgen.py`와 `pack_format.py`(Core Devices, Apache-2.0)로 글꼴과 팩을 만든다. full은 약 3.6MB, lite는 약 2.0MB.
