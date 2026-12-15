# launcher-server

호스트용 서버 런처 (.NET 11, WPF). 규칙은 루트 `CLAUDE.md`, 매니페스트 규격은 `shared/README.md`.

- **설치·업데이트**: 매니페스트 → Fabric 서버 실행 JAR(`fabric-server-launch.jar`, 최신 안정 설치기) + `mods/` 동기화(클라이언트 런처와 같은 `ModSync`).
- **Java**: JAVA_HOME·PATH·`Program Files\{Java,Eclipse Adoptium,Microsoft,Zulu}`·`~/.jdks`에서 25 이상을 찾는다. 없으면 설치 안내만 한다(자동 다운로드 없음).
- **EULA**: 사용자가 화면의 체크박스를 직접 켰을 때만 시작 시 `eula.txt`에 기록한다. 체크 전에는 시작 버튼이 꺼져 있다.
- **실행**: 시작·중지(`stop` 명령, 60초 안에 안 끝나면 강제 종료)·콘솔 출력·명령 입력. 실행 중 창을 닫으면 저장 후 종료할지 묻는다.
- **포트**: 서버 폴더 `server.properties`의 `server-port`를 읽어 보이고, 시작·설치할 때 그 줄만 바꾼다(`Core/ServerPort`, 1~65535, 기본 25565). 이 PC에서 이미 쓰는 포트면 시작하지 않고 알린다. "랜덤"은 쓰고 있지 않은 포트를 운영체제가 고르게 한다(바닐라 LAN 서버 열기와 같은 방식). 실행 중에는 바꿀 수 없다.
- 화면: 왼쪽 탭 서버(로그·명령어·EULA·폴더·포트·메모리·월드) / 설정(Java·매니페스트 주소). 공용 모양은 `shared/dotnet/Mayhem.Launcher.Ui`.
- 설정: `%APPDATA%\MayhemLauncher\server.json`, 서버 폴더 기본 `%USERPROFILE%\MayhemServer`(OneDrive 동기화 폴더 피함).
- 예정: 새 모드 버전 배포(`shared/tools/manifest.py generate` + GitHub Release 업로드, 토큰은 환경 변수·자격 증명 저장소만).

```powershell
dotnet run --project launcher-server/Mayhem.Launcher.Server
```

**자기 업데이트**: 단일 EXE로 실행하면 시작할 때 Release의 `launcher.json`을 확인해 새 버전이 있으면 묻고, 수락하면 SHA-256 확인 뒤 EXE를 교체하고 다시 시작한다(`shared/README.md` §5). 버전은 창 제목에 표시된다.

**월드 초기화**: 서버가 멈춰 있을 때 "월드 초기화"를 누르면 지금 월드(`server.properties`의 `level-name`)를 지우지 않고 `<이름>-backup-날짜` 폴더로 옮기고, `level-seed`를 "새 월드 시드" 칸 값(비우면 무작위)으로 바꾼다. 다음 시작 때 새 월드가 만들어진다(`Core/ServerWorld`). 백업 폴더는 자동으로 지우지 않는다.
