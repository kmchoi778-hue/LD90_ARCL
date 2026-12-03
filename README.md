# PLC STUDY LD90 ARCL (안드로이드 앱)

갤럭시 등 안드로이드 폰에서 **옴론 AMR LD90**에 ARCL(텔넷, 기본 포트 7171)로 접속해
로봇 상태를 모니터링하고 이동·도킹 등을 제어하는 앱입니다. 외부 라이브러리 없이 만들었습니다.

© PLC STUDY · https://www.youtube.com/@plcstudy

---

## 1. APK 만들기 (GitHub Actions, PC에 개발 환경 필요 없음)

1. GitHub에서 **새 저장소(New repository)**를 만듭니다. 이름: `ArclLd90PlcStudy`
2. 저장소 화면에서 **Add file → Upload files**를 누르고, 압축을 푼 폴더 **안의 내용 전체**를 끌어다 놓습니다.
   - `.github` 폴더처럼 점(.)으로 시작하는 폴더도 꼭 함께 올라가야 합니다.
   - 탐색기에서 안 보이면 **보기 → 숨긴 항목**을 켜세요.
3. **Commit changes**를 누르면 빌드가 자동으로 시작됩니다.
4. **Actions** 탭 → `Build APK` → 초록색 체크가 뜨면 아래쪽 **Artifacts**에서 `PlcStudy-ArclLd90-APK`를 내려받습니다.
5. 압축을 풀어서 나온 APK를 폰에 옮겨 설치합니다. ("출처를 알 수 없는 앱" 설치 허용 필요)

> 빌드가 빨간색 X로 실패하면, 실패한 단계를 눌러 나오는 오류 내용을 복사해 Claude에게 보여주세요.

---

## 2. 로봇 쪽 준비 (MobilePlanner)

1. **Config → Robot Interface → ARCL server setup**
2. `Password` 설정 (비어 있으면 ARCL 서버가 켜지지 않음), `Port Number` 확인 (기본 7171)
3. 폰을 로봇과 **같은 Wi-Fi(AP)**에 연결

---

## 3. 화면 구성

| 탭 | 내용 |
|---|---|
| **상태** | 접속 설정(IP·포트·비밀번호, 자동 재접속, 조회 주기) / 상태, 상세, 배터리, 위치(x,y,θ), 위치추정 점수, 온도, 도킹, 최근 이벤트 |
| **맵** | 위치 궤적. 두 손가락 확대·축소, 드래그 이동, 두 번 탭 전체 보기, 로봇 따라가기 |
| **제어** | **수동 조작 조이스틱**(위아래 전진/후진, 좌우 회전, 미는 만큼 속도, 놓으면 정지), Goal 버튼 눌러 이동(확인 창), Route 반복/1회 순회, 좌표 이동(gotoPoint), 도킹/언도킹, 주행거리, 고장 조회, say |
| **터미널** | 통신 로그, ARCL 명령 직접 입력, 로그 공유(카톡·메일) |

- 화면 아래 **정지(stop)** 버튼은 어느 탭에서나 항상 보입니다.
- 접속 중에는 화면이 꺼지지 않습니다. 연결이 끊기면 3초 후 자동 재접속합니다(설정에서 끌 수 있음).
- IP·포트·비밀번호는 저장되어 다음 실행 때 그대로 나옵니다.

> ⚠ 앱의 정지 버튼은 ARCL `stop` 명령일 뿐, 안전 정지 장치가 아닙니다. 비상 시에는 로봇의 **E-STOP**을 사용하세요.

---

## 4. 로봇 없이 연습하기

PC에서 가상 서버(`LD90_ARCL_SimServer.exe` 또는 `python arcl_sim.py`)를 실행하고,
폰 앱에서 서버 창에 표시된 **PC의 IP**, 포트 `7171`, 비밀번호 `adept`로 접속합니다.
(PC 방화벽에서 허용 필요, 폰과 PC가 같은 Wi-Fi)

---

## 5. 소스 구성

```
app/src/main/java/com/plcstudy/arclld90/
  ArclClient.kt     ARCL 텔넷 접속·로그인·송수신
  TrackMapView.kt   위치 궤적 맵 (확대/축소/이동)
  JoystickView.kt   수동 조작 조이스틱
  MainActivity.kt   화면 구성과 동작 (상태/맵/제어/터미널 탭)
.github/workflows/build-apk.yml   GitHub Actions 자동 빌드
```
