# L802 Gemini 번역 (L802-03DC 스마트안경 실시간 음성 번역)

L802-03DC 스마트안경(Genimiro 앱 버전, JL7018F 칩셋)을 **블루투스 오디오(HFP/SCO) 헤드셋**으로 활용해,
안경 마이크로 말하면 **Gemini API**가 번역하고 번역문을 화면에 표시하면서 안경 스피커로 읽어 주는 안드로이드 앱입니다.

- 대상 기기: 안드로이드 8.0(API 26) 이상 — 개발·테스트 기준 **Galaxy S24**
- 번역 엔진: **Gemini API 무료 등급** (`gemini-3.5-flash-lite` 기본, 모델명은 설정에서 변경 가능)
- 비용: 사용자가 [Google AI Studio](https://aistudio.google.com/apikey)에서 발급한 **무료 API 키**를 앱 설정 화면에 직접 입력
- API 키는 휴대폰의 앱 전용 저장소(`SharedPreferences`)에만 저장됩니다. **코드·저장소에는 어떤 키도 포함되어 있지 않습니다.**

## 동작 흐름

```
[L802-03DC 안경] 마이크(블루투스 SCO/HFP)
        ↓
SpeechRecognizer (한국어/English/日本語/中文, 실시간 부분 인식 표시)
        ↓
Gemini API (generateContent, systemInstruction으로 "번역문만 출력" 지정)
        ↓
화면에 원문·번역문 대화 기록 표시
        ↓
Android TextToSpeech (번역 언어 음성) → [L802-03DC 안경] 스피커
        ↓ (연속 대화 모드: 읽기가 끝나면 자동으로 다시 듣기)
```

Genimiro 순정 앱이나 안경의 카메라 BLE/Wi-Fi 프로토콜은 건드리지 않습니다.
휴대폰에서 블루투스 오디오 기기로 연결된 안경의 마이크·스피커만 사용합니다.

## 주요 기능

- **언어 방향 선택**: 원문/번역 언어 각각 드롭다운(한국어, English, 日本語, 中文(简体))과 원문↔번역 바꾸기 버튼
- **빠른 프리셋**: 한↔영, 한↔일, 한↔중, 영↔일
- **연속 대화 모드**: 번역 음성을 읽고 나면 자동으로 다시 듣기 (스위치로 끄면 한 번 듣고 정지)
- **수동 시작/중지**: 하단의 큰 듣기/중지 버튼
- **대화 기록**: 원문 + 번역문을 카드로 쌓아 표시, 번역문 복사 버튼, 기록 지우기
- **설정(⚙)**: Gemini API 키(마스킹 표시/보기 전환)와 모델명 저장, API 키 발급 페이지 바로 열기
- **블루투스 상태 표시**: 연결된 블루투스 오디오 기기 이름 표시, 미연결 시 휴대폰 마이크/스피커로 동작

## 무료 Gemini API 키 발급 및 입력

1. 휴대폰 브라우저에서 <https://aistudio.google.com/apikey> 접속 (Google 계정 로그인)
2. **Create API key** → 프로젝트 선택 → 생성된 키 복사
3. 앱 오른쪽 위 **⚙ 설정** → **Gemini API 키** 칸에 붙여넣기 → **저장**
4. 모델명은 기본값 `gemini-3.5-flash-lite`(무료 등급 Flash Lite) 그대로 두면 됩니다.

> 무료 등급은 분당 요청 수·하루 요청 수 한도가 있습니다. 한 번 발화당 요청 1회를 사용하고, 한도 초과(HTTP 429) 시 화면에 안내가 표시됩니다.
> API 키는 기기 밖으로 나가지 않으며, GitHub 저장소에는 절대 커밋하지 마세요(`.gitignore`에 `local.properties`, `*.keystore` 등이 제외되어 있습니다).

## L802-03DC 블루투스 연결 방법

1. 안경 전원 켜기 — Key 1(오른쪽 다리 앞) 3초 길게 누름
2. 휴대폰 **설정 → 연결된 기기 → Bluetooth**에서 L802-03DC(또는 Genimiro로 표시되는 기기) 페어링·연결
   - Genimiro 앱의 `Add Device → Pair Bluetooth`로 이미 페어링되어 있어도 휴대폰 Bluetooth에 연결되어 있으면 됩니다.
3. 앱 상단에 **"블루투스 오디오 연결됨"**과 기기 이름이 표시되는지 확인
4. 앱에서 **듣기** 버튼을 누르면 앱이 블루투스 SCO 오디오를 열어 안경 마이크·스피커로 입출력을 전환합니다.

> 안경에 연결된 블루투스 오디오가 없으면 휴대폰 자체 마이크/스피커로 그대로 동작합니다.
> Genimiro 앱의 Button 2(AI 호출 버튼)는 Genimiro 앱 전용 신호이므로, 번역 시작은 휴대폰 화면의 듣기 버튼으로 합니다.

## 빌드 및 설치 방법

### 1) GitHub Actions로 APK 받기 (Android Studio 없이)

1. 저장소의 **Actions** 탭 → **Build Debug APK** 워크플로 선택
2. **Run workflow** 실행(또는 `main` 브랜치에 푸시되면 자동 실행)
3. 빌드가 끝나면 실행 결과 페이지 아래 **Artifacts**에서 `l802-gemini-translator-debug-apk` ZIP 다운로드
4. ZIP을 풀어 나온 `app-debug.apk`를 Galaxy S24로 옮겨 설치
   - 휴대폰 **설정 → 보안 및 개인정보 보호 → 출처를 알 수 없는 앱 설치**에서 파일 관리자/브라우저 허용
   - 또는 PC에서 `adb install -r app-debug.apk`

### 2) Android Studio에서 열기

1. Android Studio(최신) → **Open** → 이 저장소 폴더 선택
2. Gradle 동기화가 끝나면 Galaxy S24를 USB 디버깅으로 연결하고 **Run ▶**
3. APK만 뽑으려면 **Build → Build App Bundle(s) / APK(s) → Build APK(s)**

### 3) 명령줄 빌드

```bash
./gradlew assembleDebug
# 결과: app/build/outputs/apk/debug/app-debug.apk
```

필요 환경: JDK 17, Android SDK Platform 34 / Build-Tools 34.0.0 (`local.properties`의 `sdk.dir` 또는 `ANDROID_HOME`)

## 권한

| 권한 | 용도 |
| --- | --- |
| `RECORD_AUDIO` | 안경/휴대폰 마이크로 음성 듣기 (SpeechRecognizer) |
| `BLUETOOTH_CONNECT` (Android 12+) | 블루투스 오디오 연결 상태 확인, 블루투스 SCO 사용 |
| `BLUETOOTH` / `BLUETOOTH_ADMIN` (Android 11 이하) | 구 버전 블루투스 접근 |
| `MODIFY_AUDIO_SETTINGS` | 블루투스 SCO 오디오 라우팅 |
| `INTERNET` | Gemini API 호출 |

처음 듣기 버튼을 누를 때 마이크·블루투스 권한을 요청합니다. 모두 허용해 주세요.

## 프로젝트 구조

```
.
├── .github/workflows/build.yml          # push/manual 시 debug APK 빌드 + artifact 업로드
├── app/
│   ├── build.gradle.kts                 # AGP 8.5.2, Kotlin 2.0.20, Compose BOM 2024.09.00
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/icejung/l802translator/
│       │   ├── MainActivity.kt          # Compose(Material 3) 단일 화면, 권한 요청, 설정 다이얼로그
│       │   ├── TranslatorViewModel.kt   # 음성 인식 → Gemini → TTS 파이프라인, 연속 대화 상태
│       │   ├── GeminiClient.kt          # Gemini REST(generateContent) 클라이언트 (OkHttp, 키는 헤더)
│       │   ├── BluetoothAudioRouter.kt  # 블루투스 SCO 시작/중지, 연결된 오디오 기기 확인
│       │   ├── AppSettings.kt           # SharedPreferences(API 키·모델명)
│       │   ├── Languages.kt             # 지원 언어(한/영/일/중)와 프리셋
│       │   └── Theme.kt                 # Material 3 라이트/다크 색상
│       └── res/                         # 아이콘, 문자열, 테마
├── build.gradle.kts, settings.gradle.kts, gradle.properties
├── gradlew, gradlew.bat, gradle/wrapper/
└── README.md
```

## 사용 시 참고

- 말을 마치고 약 1.2초 조용해지면 발화로 인식해 번역을 시작합니다.
- 첫 발화는 음성 인식·Gemini 응답·TTS 준비 때문에 몇 초 지연될 수 있습니다. 이후 연속 대화에서는 대기 시간이 줄어듭니다.
- 음성 인식은 Google 음성 인식 서비스를 사용하므로 한국어·영어·일본어·중국어 중 선택한 언어의 인식 데이터가 기기에 준비되어 있어야 합니다.
- 번역 음성은 기기의 Google TTS 음성 데이터를 사용합니다. 해당 언어 데이터가 없으면 안내 문구를 표시하고 화면 표시만 합니다.
- 무음/소음 환경에서는 음성 인식 정확도가 떨어질 수 있습니다.

## 추후 확장 영역

- **카메라 연동**: Genimiro 앱의 카메라 촬영·BLE/Wi-Fi 전송 프로토콜은 공개되지 않아 이번 MVP에서는 다루지 않았습니다. 프로토콜이 확인되면 안경 카메라로 찍은 사진을 Gemini 비전으로 번역하는 메뉴(간판·메뉴판 사진 번역)를 같은 `GeminiClient`에 추가할 수 있습니다.
- 안경 버튼(Button 2) 트리거 연동, 웨이크 워드, 대화 기록 저장 등.

## 면책

이 저장소는 개인용 비공식 프로젝트로 Genimiro/VisualFuture 또는 Google과 제휴·보증 관계가 없습니다. Gemini API 사용에는 Google의 약관이 적용됩니다.
