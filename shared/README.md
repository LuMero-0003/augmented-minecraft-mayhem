# shared

모드·런처 공통 규격의 원본(Single Source of Truth). 루트 `CLAUDE.md` §5는 요약이며, 다르면 이 문서가 맞다.

| 파일 | 내용 |
|---|---|
| `manifest.schema.json` | 매니페스트 JSON Schema (draft 2020-12, schemaVersion 1) |
| `manifest.example.json` | 예시. 해시·크기는 가짜 값 |
| `tools/manifest.py` | 생성·검증 도구 (Python 3.10+ 표준 라이브러리만) |
| `tools/test_manifest.py` | 도구 테스트: `python -m unittest discover -s shared/tools` |
| `launcher.schema.json` · `launcher.example.json` | 런처 자기 업데이트 매니페스트(§5) |
| `tools/launcher_manifest.py` | 런처 매니페스트 생성·검증 (테스트 `tools/test_launcher_manifest.py`) |

## 1. 매니페스트 (`manifest.json`, schemaVersion 1)

릴리스마다 GitHub Releases에 JAR들과 함께 올린다. 런처는 고정 URL `https://github.com/LuMero-0003/augmented-minecraft-mayhem/releases/latest/download/manifest.json`으로 조회한다. Fabric API JAR도 같은 Release에 올린다(파일 이름의 `+`는 `-`로 바꿔 올림, 예: `fabric-api-0.169.3-26.4.jar`).

| 필드 | 형식 | 설명 |
|---|---|---|
| `schemaVersion` | `1` | 형식이 바뀌면 올린다. 런처는 모르는 값이면 업데이트하지 않고 안내만 한다 |
| `modId` | `"mayhem"` | |
| `version` | SemVer `MAJOR.MINOR.PATCH`(선택 `-prerelease`) | `gradle.properties`의 `version`과 같아야 한다 |
| `minecraft` | 문자열 | 예: `"26.4"` |
| `fabricLoader` | `x.y.z` | 필요한 Fabric Loader 버전 |
| `releasedAt` | `YYYY-MM-DDTHH:MM:SSZ` (UTC) | |
| `files` | 배열 1~64개 | 아래 |
| `changelog` | 문자열(선택, 최대 20000자) | 런처에 보여 줄 변경 내역 |

`files[]` 항목:

| 필드 | 형식 | 설명 |
|---|---|---|
| `type` | `mod` / `dependency` | `mod`는 이 모드 JAR(**정확히 1개**), `dependency`는 함께 설치할 다른 모드(Fabric API 등) |
| `name` | `^[A-Za-z0-9][A-Za-z0-9._+-]{0,127}\.jar$`, `..` 금지, 대소문자 무시 중복 금지 | `mods` 폴더에 저장할 파일 이름. 경로 문자 `/` `\` 불가 |
| `url` | `https://`만 | 다운로드 주소 |
| `sha256` | 소문자 hex 64자 | 파일 전체 바이트의 SHA-256 |
| `size` | 정수 1 ~ 512 MiB | 바이트 |
| `required` | boolean | 지금은 모두 `true`. `false`는 런처가 사용자 선택으로 설치 |

알 수 없는 필드는 허용하지 않는다(추가가 필요하면 `schemaVersion`을 올리거나 이 문서를 먼저 고친다).

## 2. 버전 규칙

- 서버는 접속 시 클라이언트 모드 버전을 확인해 **MAJOR.MINOR가 다르면 거부**한다(모드 `network/VersionCheck`). PATCH 차이는 허용.
- 따라서 **패킷 형식이 바뀌면 최소 MINOR**, 저장 데이터·패킷이 이전 버전과 호환되지 않으면 MAJOR를 올린다. PATCH는 버그 수정·밸런스·콘텐츠처럼 같은 MINOR끼리 그대로 접속해도 되는 변경에만 쓴다.
- 버전을 올릴 때는 `mod/gradle.properties`(`version`)와 매니페스트를 같은 커밋·릴리스에서 맞춘다.

## 3. 해시·생성 규칙

- 해시·크기는 **빌드 산출물에서 계산**한다. 손으로 적지 않는다 → `tools/manifest.py generate`.
- 생성기는 결과를 바로 검증하고, 규칙 위반이면 파일을 쓰지 않는다.

```powershell
python shared/tools/manifest.py generate --version 0.1.0 --minecraft 26.4 --fabric-loader 0.20.1 --url-base https://github.com/LuMero-0003/augmented-minecraft-mayhem/releases/download/v0.1.0 --mod mod/build/libs/mayhem-0.1.0.jar --dependency <fabric-api JAR 경로> <fabric-api 다운로드 URL> --out manifest.json
```

```powershell
python shared/tools/manifest.py validate manifest.json --files <JAR 폴더>
```

## 4. 런처가 지켜야 할 것

**클라이언트 런처**
1. 매니페스트를 받아 `validate`와 같은 규칙으로 검사한다. 하나라도 어기면 아무것도 바꾸지 않는다.
2. `files`마다 `mods/<name>`이 있고 SHA-256이 같으면 건너뛴다.
3. 다르거나 없으면 내려받아 `mods/<name>.part` 같은 임시 파일에 쓰고, **크기·SHA-256이 맞을 때만** 원자적으로 교체(rename)한다. 실패하면 임시 파일을 지우고 기존 파일을 유지한다.
4. 파일은 `mods` 폴더 안의 `name`에만 쓴다. `name`을 경로로 해석하지 않는다.
5. 예전 버전 정리는 **런처가 설치한 파일만** 한다. 런처 상태 파일에 설치한 이름을 기록해 두고, 새 매니페스트에 없는 것만 지운다. 사용자가 직접 넣은 모드는 건드리지 않는다.
6. 리다이렉트(GitHub Releases → 저장소 서버)는 따라가되 최종 주소도 `https://`여야 한다.

**서버 런처(배포)**
- 빌드 산출물로 `generate`를 실행해 매니페스트를 만들고, JAR들과 함께 Release에 올린다.
- 토큰(GitHub PAT 등)은 환경 변수나 OS 자격 증명 저장소에만 둔다. 저장소·매니페스트·로그에 남기지 않는다.

## 5. 런처 자기 업데이트 (`launcher.json`, schemaVersion 1)

런처는 시작할 때 `https://github.com/LuMero-0003/augmented-minecraft-mayhem/releases/latest/download/launcher.json`을 읽어, 자기 종류(`client`/`server`)의 `version`이 지금 런처보다 높으면 업데이트할지 묻는다. 모드 매니페스트와 따로 둔 이유: 이미 배포된 런처는 `manifest.json`의 모르는 필드를 거부한다(§1).

| 필드 | 형식 | 설명 |
|---|---|---|
| `schemaVersion` | `1` | |
| `version` | `MAJOR.MINOR.PATCH` | 런처 버전. 원본은 저장소 루트 `Directory.Build.props`의 `Version`(두 런처 공통) |
| `releasedAt` | `YYYY-MM-DDTHH:MM:SSZ` (UTC) | |
| `files` | 배열 1~2개 | `type`(`client`/`server`, 각 1개) · `name`(`^[A-Za-z0-9][A-Za-z0-9._-]{0,127}\.exe$`) · `url`(https) · `sha256`(소문자 hex 64) · `size`(1 ~ 512 MiB) |

알 수 없는 필드는 허용하지 않는다.

**런처 동작** (`Core/LauncherUpdate`)
1. 단일 EXE로 실행했을 때만 확인한다(`dotnet run`·개발 빌드는 건너뜀).
2. 사용자가 수락하면 새 EXE를 같은 폴더의 `<exe>.new`로 받아 **크기·SHA-256이 맞을 때만** 실행 중인 EXE를 `<exe>.old`로 비키고 `.new`를 원래 이름으로 옮긴다(사용자가 바꾼 파일 이름 유지). 교체 실패 시 원래 EXE를 되돌린다.
3. 새 런처를 실행하고 종료한다. 새 런처가 시작할 때 `.old`·`.new`를 지운다.
4. 서버 런처는 서버가 실행 중이면 업데이트하지 않는다. 확인·다운로드가 실패해도 런처는 그대로 쓸 수 있고, 로그에 릴리스 페이지 주소를 알린다.

**릴리스 규칙**
- `latest` 주소로 조회하므로 **모든 Release에 `launcher.json`을 올린다**. 런처가 바뀌지 않았으면 직전 Release의 `launcher.json`을 그대로 다시 올린다(EXE `url`이 원래 Release를 가리키므로 EXE는 다시 올리지 않아도 된다).
- 런처를 바꾸면 `Directory.Build.props`의 `Version`을 올리고, EXE를 게시해 Release에 올린 뒤 생성기로 `launcher.json`을 만든다.

```powershell
python shared/tools/launcher_manifest.py generate --version 1.1.0 --url-base https://github.com/LuMero-0003/augmented-minecraft-mayhem/releases/download/v0.5.0 --client Mayhem-Launcher.exe --server Mayhem-Server-Launcher.exe --out launcher.json
```
