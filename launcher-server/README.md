# launcher-server

호스트용 서버 런처 (.NET 11, WPF). 규칙은 루트 `CLAUDE.md`, 매니페스트 규격은 `shared/README.md`.

- **설치·업데이트**: 매니페스트 → Fabric 서버 실행 JAR(`fabric-server-launch.jar`, 최신 안정 설치기) + `mods/` 동기화(클라이언트 런처와 같은 `ModSync`).
- **Java**: JAVA_HOME·PATH·`Program Files\{Java,Eclipse Adoptium,Microsoft,Zulu}`·`~/.jdks`에서 25 이상을 찾는다. 없으면 설치 안내만 한다(자동 다운로드 없음).
- **EULA**: 사용자가 화면의 체크박스를 직접 켰을 때만 시작 시 `eula.txt`에 기록한다. 체크 전에는 시작 버튼이 꺼져 있다.
- **실행**: 시작·중지(`stop` 명령, 60초 안에 안 끝나면 강제 종료)·콘솔 출력·명령 입력. 실행 중 창을 닫으면 저장 후 종료할지 묻는다.
- 설정: `%APPDATA%\MayhemLauncher\server.json`, 서버 폴더 기본 `%USERPROFILE%\MayhemServer`(OneDrive 동기화 폴더 피함).
- 예정: 새 모드 버전 배포(`shared/tools/manifest.py generate` + GitHub Release 업로드, 토큰은 환경 변수·자격 증명 저장소만).

```powershell
dotnet run --project launcher-server/Mayhem.Launcher.Server
```
