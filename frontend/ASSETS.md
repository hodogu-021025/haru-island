# 외부 에셋 출처

`public/` 아래에 넣은 외부 에셋의 출처와 라이선스입니다. 다른 게임의 캐릭터·모델·텍스처는 쓰지 않고, 라이선스를 확인한 것만 넣습니다. 새 에셋을 넣으면 이 표에 한 줄을 추가합니다.

| 폴더                                    | 출처                                                               | 버전 | 라이선스                                               |
| --------------------------------------- | ------------------------------------------------------------------ | ---- | ------------------------------------------------------ |
| `public/models/kenney-platformer/`      | [Kenney Platformer Kit](https://kenney.nl/assets/platformer-kit)   | 4.1  | CC0 (출처 표기 의무 없음, 원문은 폴더의 `License.txt`) |
| `public/models/kenney-mini-characters/` | [Kenney Mini Characters](https://kenney.nl/assets/mini-characters) | 2.0  | CC0 (출처 표기 의무 없음, 원문은 폴더의 `License.txt`) |
| `public/models/kenney-cube-pets/`       | [Kenney Cube Pets](https://kenney.nl/assets/cube-pets)             | 2.0  | CC0 (출처 표기 의무 없음, 원문은 폴더의 `License.txt`) |
| `public/images/kenney-cube-pets/`       | Kenney Cube Pets의 `Previews` (펫 고르기 화면의 미리보기 그림)     | 2.0  | CC0                                                    |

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

## Kenney Cube Pets (펫)

- 펫 24종(`animal-*.glb`)을 모두 넣었습니다. 아바타를 따라다니고, 시안 화면 왼쪽 아래에서 고릅니다. 고를 수 있는 이름은 서버의 목록과 같아야 합니다 (`src/features/world/assets.ts`의 `PETS`).
- GLB 형식만 넣습니다. 모든 GLB가 `Textures/colormap.png` 한 장을 바깥 파일로 참조합니다. 키트의 `Models/Textures/animal-*.png`(동물마다 따로 있는 그림)는 GLB가 쓰지 않아서 넣지 않았습니다.
- 뼈대 없이 부위(몸통, 다리)를 움직이는 애니메이션이고, 24종 모두 같은 이름(`idle`, `walk`, `run`, `eat`, `dance` 등)을 가져서 같은 코드로 움직입니다.
- 원래 키가 1.4~2.0(가운데 약 1.6)이라서 0.4배(`PET_SCALE`)로 줄여 약 0.65m로 씁니다.
- 장면을 열 때는 기본 펫만 미리 받고, 다른 펫은 고를 때 받습니다 (24종 합계 약 3.3MB).
- 미리보기 그림(`public/images/kenney-cube-pets/`, 장당 약 2KB)은 키트의 `Previews` 폴더를 그대로 복사했습니다.
