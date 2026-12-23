# L802 Gemini 번역 (L802-03DC 스마트안경 실시간 음성 번역 + 이미지 번역)

L802-03DC 스마트안경(Genimiro 앱 버전, JL7018F 칩셋)을 **블루투스 오디오(HFP/SCO) 헤드셋**으로 활용해,
안경 마이크로 말하면 **Gemini API**가 번역하고 번역문을 화면에 표시하면서 안경 스피커로 읽어 주는 안드로이드 앱입니다.
**이미지 번역** 탭에서는 폰 카메라로 찍거나 갤러리에서 고른 사진을 Gemini(`gemini-3.5-flash-lite`)에게 보내
사진 속 글자를 번역하거나(질문을 비운 경우), 짧은 질문에 답하게 해 화면 표시 + 안경 스피커로 읽어 줍니다.

- 대상 기기: 안드로이드 8.0(API 26) 이상 — 개발·테스트 기준 **Galaxy S24**
- 번역 엔진: **Gemini API 무료 등급** (`gemini-3.5-flash-lite` 기본, 모델명은 설정에서 변경 가능)
- 비용: 사용자가 [Google AI Studio](https://aistudio.google.com/apikey)에서 발급한 **무료 API 키**를 앱 설정 화면에 직접 입력
- API 키는 휴대폰의 앱 전용 저장소(`SharedPreferences`)에만 저장됩니다. **코드·저장소에는 어떤 키도 포함되어 있지 않습니다.**

## 동작 흐름

### 음성 번역 탭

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

### 이미지 번역 탭

```
[폰 카메라 TakePicture(FileProvider) 또는 갤러리 PickVisualMedia]
        ↓
BitmapFactory 디코딩 + EXIF 회전 보정 + 긴 변 1280px 축소 + JPEG 82% 압축
        ↓
Gemini API (generateContent, inline_data 이미지 + 질문/번역 지시문)
        ↓
화면에 사진 미리보기 + 결과 텍스트 표시 (복사 버튼)
        ↓ (결과 자동 읽기 켜진 경우)
Android TextToSpeech → 블루투스 SCO → [L802-03DC 안경] 스피커
        ↓ ‘다시 듣기’ / ‘읽기 정지’ 버튼으로 반복·중지
```

Genimiro 순정 앱이나 안경의 카메라 BLE/Wi-Fi 프로토콜은 건드리지 않습니다.
휴대폰에서 블루투스 오디오 기기로 연결된 안경의 마이크·스피커만 사용합니다.
이미지 촬영은 휴대폰 카메라(또는 갤러리 사진)로 합니다.

## 주요 기능

- **언어 방향 선택**: 원문/번역 언어 각각 드롭다운(한국어, English, 日本語, 中文(简体))과 원문↔번역 바꾸기 버튼
- **빠른 프리셋**: 한↔영, 한↔일, 한↔중, 영↔일
- **연속 대화 모드**: 번역 음성을 읽고 나면 자동으로 다시 듣기 (스위치로 끄면 한 번 듣고 정지)
- **수동 시작/중지**: 하단의 큰 듣기/중지 버튼
- **대화 기록**: 원문 + 번역문을 카드로 쌓아 표시, 번역문 복사 버튼, 기록 지우기
- **설정(⚙)**: Gemini API 키(마스킹 표시/보기 전환)와 모델명 저장, API 키 발급 페이지 바로 열기
- **블루투스 상태 표시**: 연결된 블루투스 오디오 기기 이름 표시, 미연결 시 휴대폰 마이크/스피커로 동작
- **탭 전환**: 상단 `음성 번역` / `이미지 번역` 탭 (음성 세션이 켜진 채 이미지 탭으로 넘어가면 음성 세션은 자동 중지)
- **이미지 입력(이미지 번역 탭)**: `카메라 촬영`(FileProvider + `TakePicture`, 원본 해상도로 찍어 앱에서 축소·보정) / `갤러리 선택`(Android 시스템 포토 피커, 미지원 기기는 문서 선택기로 자동 폴백)
- **번역 모드(기본)**: 질문칸을 비우고 번역·설명하기 → 사진 속 글자를 설정된 도착 언어로 번역, 글자가 없으면 장면을 간단히 설명
- **질문 모드**: 질문칸에 짧은 질문 입력(예: “이 메뉴 뭐야?”, “가격만 알려줘”) → 사진을 근거로 도착 언어로 간결하게 답변(마크다운 기호 없는 TTS용 문장)
- **결과 화면**: 사진 미리보기, 결과 카드(복사), `다시 듣기` / `읽기 정지`, `사진 지우기`
- **결과 자동 읽기**: 스위치(기본 켜짐, 설정은 기기에 저장). 켜져 있으면 결과가 나오는 즉시 블루투스 안경 스피커로 읽어 줌. TTS 전 마크다운(`**`, `#`, 백틱, 목록 기호 등)을 정리해 자연스럽게 읽힘
- **도착 언어**: 이미지 탭의 `번역·답변 언어 (읽기)`에서 음성 탭과 같은 번역 언어(한/영/일/중)를 공유

## 이미지 번역 사용 방법

1. 상단 **이미지 번역** 탭 선택
2. **카메라 촬영**(첫 사용 시 카메라 권한 허용) 또는 **갤러리 선택**
3. 질문칸을 비워 두면 **번역·설명하기**, 질문을 적으면 **질문하기** 버튼이 된다
4. 결과가 나오면 화면에 표시되고, **결과 자동 읽기**가 켜져 있으면 `L802-03DC` 스피커로 바로 읽어 준다
5. `다시 듣기` / `읽기 정지`, `사진 지우기` 버튼으로 반복·중지·초기화

> 사진은 보낼 때만 자동으로 정리된다 — 긴 변 1280px·JPEG 품질 82%로 축소·압축하고 EXIF 회전을 바로잡아 Gemini에 `inline_data`로 전송합니다.
> 안경(Genimiro) 카메라로 찍은 사진은 Genimiro 앱의 Wi-Fi 전송으로 **Genimiro 앱 내부 앨범**에 들어갑니다.
> 그 사진을 우리 앱에서 쓰려면 Genimiro 앨범에서 사진을 저장/공유로 휴대폰 갤러리에 내보낸 뒤 **갤러리 선택**에서 고르면 됩니다(앱 내부에만 있으면 시스템 포토 피커에 보이지 않습니다).
> 급하면 폰을 꺼내 **카메라 촬영**으로 바로 찍는 쪽이 가장 빠르고 해상도도 좋습니다.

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
   - 참고: Actions 실행마다 디버그 서명 키가 새로 만들어지므로, 이전에 설치한 디버그 APK 위에 덮어 설치가 거부(`INSTALL_FAILED_UPDATE_INCOMPATIBLE`)될 수 있습니다. 그때는 기존 앱을 삭제한 뒤 설치하고, 앱 설정의 API 키·모델명을 다시 입력하세요.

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
| `CAMERA` | 이미지 번역 탭의 폰 카메라 촬영(`TakePicture`). 갤러리 선택에는 필요 없음 |
| `BLUETOOTH_CONNECT` (Android 12+) | 블루투스 오디오 연결 상태 확인, 블루투스 SCO 사용 |
| `BLUETOOTH` / `BLUETOOTH_ADMIN` (Android 11 이하) | 구 버전 블루투스 접근 |
| `MODIFY_AUDIO_SETTINGS` | 블루투스 SCO 오디오 라우팅 |
| `INTERNET` | Gemini API 호출 |

처음 듣기 버튼을 누를 때 마이크·블루투스 권한을 요청하고, 이미지 탭에서 카메라 촬영을 처음 누를 때 카메라 권한을 요청합니다. 모두 허용해 주세요.
갤러리 선택은 Android 시스템 포토 피커(`PickVisualMedia`)를 사용하므로 별도 저장소 권한이 필요 없습니다.

## 프로젝트 구조

```
.
├── .github/workflows/build.yml          # push/manual 시 debug APK 빌드 + artifact 업로드
├── app/
│   ├── build.gradle.kts                 # AGP 8.5.2, Kotlin 2.0.20, Compose BOM 2024.09.00
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/icejung/l802translator/
│       │   ├── MainActivity.kt          # Compose(Material 3) 단일 화면 + 음성/이미지 탭, 권한 요청, 설정 다이얼로그
│       │   ├── TranslatorViewModel.kt   # 음성 인식 → Gemini → TTS 파이프라인 + 이미지 분석·이미지 TTS 상태
│       │   ├── GeminiClient.kt          # Gemini REST(generateContent) 클라이언트: 텍스트 번역 + inline_data 이미지 분석
│       │   ├── ImageProcessor.kt        # 사진 디코딩·EXIF 회전 보정·1280px 축소·JPEG 압축
│       │   ├── SpeechText.kt            # TTS 전 마크다운 기호 정리
│       │   ├── BluetoothAudioRouter.kt  # 블루투스 SCO 시작/중지, 연결된 오디오 기기 확인
│       │   ├── AppSettings.kt           # SharedPreferences(API 키·모델명·이미지 자동 읽기)
│       │   ├── Languages.kt             # 지원 언어(한/영/일/중)와 프리셋
│       │   └── Theme.kt                 # Material 3 라이트/다크 색상
│       └── res/                         # 아이콘, 문자열, 테마, xml/file_paths.xml(FileProvider 경로)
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

- **안경 카메라 직접 연동**: 지금은 폰 카메라·갤러리 사진을 쓰지만, Genimiro 앱의 카메라 촬영·BLE/Wi-Fi 전송 프로토콜이 공개되면 안경 카메라로 찍은 사진을 바로 받아 같은 `GeminiClient.analyzeImage`로 보낼 수 있습니다.
- 안경 버튼(Button 2) 트리거 연동, 웨이크 워드, 대화 기록 저장, 다른 앱에서 공유받기(`ACTION_SEND`), 오디오 직접 전송 기반 자동 언어 감지 등.

## 면책

이 저장소는 개인용 비공식 프로젝트로 Genimiro/VisualFuture 또는 Google과 제휴·보증 관계가 없습니다. Gemini API 사용에는 Google의 약관이 적용됩니다.
