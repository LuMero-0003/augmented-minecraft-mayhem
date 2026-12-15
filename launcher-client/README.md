# launcher-client

유저용 접속 런처 (.NET 11, WPF). 공식 마인크래프트 런처와 연동한다. 규칙은 루트 `CLAUDE.md`, 매니페스트 규격은 `shared/README.md`.

화면: 홈(로고·증강 카드·업데이트 소식(매니페스트 `changelog`·`releasedAt`)·플레이·진행률) / 업데이트 기록(홈의 버튼, 공개 GitHub Releases 목록을 런처 안에서 표시, `Core/ReleaseHistory`) / 설정(게임 폴더·메모리·매니페스트 주소·기록). 설정은 홈으로 돌아가거나 플레이를 누르거나 창을 닫을 때 저장된다. 공용 모양은 `shared/dotnet/Mayhem.Launcher.Ui`.

"플레이" 한 번에:
1. 매니페스트 읽기(https 주소 또는 로컬 파일) → 규칙 검사(실패 시 아무것도 바꾸지 않음)
2. Mayhem 전용 게임 폴더(기본 `%APPDATA%\.mayhem`)의 `mods/`를 맞춤: 해시가 같으면 건너뛰고, 받은 파일은 크기·SHA-256 확인 뒤 한꺼번에 교체, 예전 파일은 이 런처가 설치한 것만 정리(`mods/.mayhem-launcher.json`)
3. `%APPDATA%\.minecraft\versions\fabric-loader-<loader>-<mc>\`에 Fabric 버전 JSON 설치(meta.fabricmc.net)
4. `launcher_profiles.json`에 `mayhem` 프로필 추가·갱신(다른 프로필은 그대로, 쓰기 전 `.mayhem-backup` 백업). 공식 런처가 켜져 있으면 진행하지 않음
5. 공식 런처 열기(Store판 우선) → 'Mayhem' 프로필로 플레이

로그인·Java 런타임은 공식 런처가 처리한다. 이 런처는 계정 정보를 다루지 않는다.
설정: `%APPDATA%\MayhemLauncher\client.json`. 기본 매니페스트 주소는 `https://github.com/LuMero-0003/augmented-minecraft-mayhem/releases/latest/download/manifest.json`(`ClientSettings.DefaultManifest`, 서버 런처도 같음).

```powershell
dotnet build Mayhem.Launchers.slnx
dotnet run --project launcher-client/Mayhem.Launcher.Client
```

**자기 업데이트**: 단일 EXE로 실행하면 시작할 때 Release의 `launcher.json`을 확인해 새 버전이 있으면 묻고, 수락하면 SHA-256 확인 뒤 EXE를 교체하고 다시 시작한다(`shared/README.md` §5). 버전은 창 제목에 표시된다.
