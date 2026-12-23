# 외부 에셋 출처

`public/` 아래에 넣은 외부 에셋의 출처와 라이선스입니다. 다른 게임의 캐릭터·모델·텍스처는 쓰지 않고, 라이선스를 확인한 것만 넣습니다. 새 에셋을 넣으면 이 표에 한 줄을 추가합니다.

| 폴더                                    | 출처                                                                                 | 버전  | 라이선스                                               |
| --------------------------------------- | ------------------------------------------------------------------------------------ | ----- | ------------------------------------------------------ |
| `public/models/kenney-platformer/`      | [Kenney Platformer Kit](https://kenney.nl/assets/platformer-kit)                     | 4.1   | CC0 (출처 표기 의무 없음, 원문은 폴더의 `License.txt`) |
| `public/models/kenney-mini-characters/` | [Kenney Mini Characters](https://kenney.nl/assets/mini-characters)                   | 2.0   | CC0 (출처 표기 의무 없음, 원문은 폴더의 `License.txt`) |
| `public/models/kenney-cube-pets/`       | [Kenney Cube Pets](https://kenney.nl/assets/cube-pets)                               | 2.0   | CC0 (출처 표기 의무 없음, 원문은 폴더의 `License.txt`) |
| `public/images/kenney-cube-pets/`       | Kenney Cube Pets의 `Previews` (펫 고르기 화면의 미리보기 그림)과 직접 그린 토끼 얼굴 | 2.0   | CC0                                                    |
| `public/images/kenney-mini-characters/` | Kenney Mini Characters의 모델을 정면에서 찍은 얼굴 그림 (회의 대기 화면의 얼굴 칸)   | 2.0   | CC0                                                    |
| `public/fonts/`                         | [Pretendard](https://github.com/orioncactus/pretendard) Medium에서 글자를 나눈 판    | 1.3.9 | SIL OFL 1.1 (원문은 폴더의 `Pretendard-LICENSE.txt`)   |

세 키트 모두 텍스처 파일 이름이 `Textures/colormap.png`이지만 그림이 다릅니다. 그래서 키트마다 폴더를 따로 두고, 코드도 텍스처를 키트별로 합칩니다 (`src/features/world/assets.ts`의 `shareTextures`). 한 폴더에 섞으면 한쪽 모델이 다른 키트의 색으로 칠해집니다.

## Kenney Platformer Kit (지형)

- 지형·소품에만 씁니다. 키트의 캐릭터(`character-oobi`)는 Mini Characters로 바꾸면서 지웠습니다.
- GLB 형식만 넣습니다. 모든 GLB가 `Textures/colormap.png` 한 장을 바깥 파일로 참조하므로, 이 PNG를 지우거나 옮기면 모델이 하얗게 나옵니다.
- 키트에는 모델이 150개 넘게 있습니다. 쓰는 것만 골라 넣고, 필요해지면 키트에서 같은 이름의 `.glb`를 복사해 추가합니다.
- 블록 하나가 1×1이라 장면에서는 2배(`MODEL_SCALE`)로 키워 2×2m로 씁니다.

## Kenney Mini Characters (아바타)

- 캐릭터 20종(`character-*.glb`)을 모두 넣었습니다. 다른 사람 아바타와 아바타 꾸미기에서 고를 수 있게 하려는 것입니다. 기본 캐릭터는 `DEFAULT_CHARACTER`(`character-male-a`)입니다.
- 장면을 열 때는 기본 캐릭터만 미리 받고, 다른 캐릭터는 화면에 나올 때 받습니다 (20종 합계 약 5MB).
- 휠체어·안경·무기 같은 소품은 넣지 않았습니다. 필요해지면 키트의 `Models/GLB format`에서 복사합니다.
- 20종 모두 같은 뼈대와 애니메이션(`idle`, `walk`, `sprint`, `sit`, `emote-yes` 등)을 가져서 같은 코드로 움직입니다.
- 원래 키가 0.66~0.84(가운데 약 0.72)라서 2.5배(`CHARACTER_SCALE`)로 키워 약 1.8m로 씁니다.

## npm 패키지로 넣은 글꼴

- **[Dongle](https://fontsource.org/fonts/dongle)** (`@fontsource/dongle`, SIL OFL 1.1): 섬 이름 명패의 글자 (`src/features/world/sign`). 글자를 95조각으로 나눈 판이라 화면에 나온 글자가 든 조각만 받습니다 (조각 하나 약 4~14KB).
- **[Fredoka](https://fontsource.org/fonts/fredoka)** (`@fontsource/fredoka`, SIL OFL 1.1): 로그인·가입 카드의 HARU 글자 (`src/features/auth/AuthHeader.tsx`).

## Pretendard에서 나눈 장면 글꼴 (이름표, 게시판)

- 3D 섬 안의 글자(아바타 머리 위 이름표, 캘린더 게시판)에만 씁니다. 주소는 `src/features/world/assets.ts`의 `FONT_URL`입니다. 화면의 다른 글자는 시스템 글꼴입니다 (`src/index.css`).
- drei `<Text>`(troika)의 기본 글꼴에는 한글이 없어서 넣었습니다. troika 0.52는 woff2를 읽지 못해서 woff를 씁니다.
- 닉네임에 완성형 한글 11,172자가 모두 올 수 있지만 전부 담은 원본(`Pretendard-Medium.woff`)은 약 1.1MB라서 둘로 나눴습니다.
  - `nameplate-common.woff` (약 207KB): 영문·숫자·기호(U+0020~007E)와 자주 쓰는 한글 2,350자(KS X 1001). 장면 글자가 나오면 받습니다.
  - `nameplate-rest.woff` (약 706KB): 나머지 한글 8,822자. 앞 파일에 없는 글자가 든 닉네임이 나올 때만 받습니다 (troika의 `defaultFontURL`).
- 원본은 공식 저장소 `v1.3.9` 태그의 `packages/pretendard/dist/web/static/woff/Pretendard-Medium.woff`입니다.
- **글꼴 이름**: Pretendard는 OFL의 예약 글꼴 이름(Reserved Font Name)이라 바꾼 판에는 쓸 수 없습니다. 그래서 파일 이름과 글꼴 안의 이름을 `Haru Nameplate`, `Haru Nameplate Rest`로 바꿨습니다. 원작자 표기와 상표 문구는 글꼴 안에 그대로 두었고, 라이선스 원문(`Pretendard-LICENSE.txt`)도 같은 폴더에 둡니다.
- **다시 만들 때**: fonttools(`pip install fonttools`)의 `fontTools.subset`으로 원본에서 위 글자만 남기고(`flavor=woff`, 힌팅 제거, 레이아웃 기능은 글자 사이 간격 `kern`만), 이름 표(name)의 1·3·4·6·16·17·21·22번을 위 이름으로 바꿉니다. KS X 1001 한글 2,350자는 EUC-KR의 0xB0A1~0xC8FE를 풀면 나옵니다.
- **troika는 한 벌이어야 합니다**: 나머지 한글 파일은 `assets.ts`의 `configureTextBuilder`로 정하는데, 이 설정은 그 troika 사본에만 닿습니다. drei가 다른 버전의 troika를 쓰게 되어 `npm ls troika-three-text`에 두 벌이 보이면, drei 쪽은 설정을 모르고 드문 글자를 외부 CDN의 다른 글꼴로 그립니다. drei를 올릴 때 확인하고, `package.json`의 troika 버전을 drei가 쓰는 것과 맞춥니다.
- 글꼴을 받는 동안은 글자만 늦게 뜹니다 (아바타와 게시판은 기다리지 않음).

## Kenney Cube Pets (펫)

- 펫 24종(`animal-*.glb`)을 모두 넣었습니다. 아바타를 따라다니고, 섬 화면 [메뉴]의 [캐릭터]에서 고릅니다. 고를 수 있는 이름은 서버의 목록과 같아야 합니다 (`src/features/world/assets.ts`의 `PETS`).
- GLB 형식만 넣습니다. 모든 GLB가 `Textures/colormap.png` 한 장을 바깥 파일로 참조합니다. 키트의 `Models/Textures/animal-*.png`(동물마다 따로 있는 그림)는 GLB가 쓰지 않아서 넣지 않았습니다.
- 뼈대 없이 부위(몸통, 다리)를 움직이는 애니메이션이고, 24종 모두 같은 이름(`idle`, `walk`, `run`, `eat`, `dance` 등)을 가져서 같은 코드로 움직입니다.
- 원래 키가 1.4~2.0(가운데 약 1.6)이라서 0.4배(`PET_SCALE`)로 줄여 약 0.65m로 씁니다.
- 장면을 열 때는 지금 고른 펫만 미리 받고, 다른 펫은 고를 때 받습니다 (24종 합계 약 3.3MB).
- 미리보기 그림(`public/images/kenney-cube-pets/`, 장당 약 2KB)은 키트의 `Previews` 폴더를 그대로 복사했습니다. `animal-bunny-face.png`(192px, AI 섬지기 버튼의 토끼 얼굴)만 키트에 없어서 `animal-bunny.glb`를 정면으로 그려 만들었습니다.
- 캐릭터 얼굴 그림(`public/images/kenney-mini-characters/`, 192px, 장당 약 20KB, 20종)은 키트에 없어서 `public/models/kenney-mini-characters/`의 모델을 브라우저에서 정면으로 그려(three.js, 배경 투명) 만들었습니다. 캐릭터를 더하면 같은 방법으로 그림도 더합니다.
