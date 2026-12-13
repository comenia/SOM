# 품절매니저 (SOM)

배달의민족 · 쿠팡이츠 · 요기요 · 땡겨요 · 네이버 스마트플레이스의 메뉴/옵션
품절 · 품절해제 · 숨김 · 숨김해제를 한 번에 처리하는 안드로이드 앱 (지인용, 무료).

- 안드로이드 15 이상
- 로그인 정보는 기기에만 암호화 저장
- 플랫폼 연동은 앱 내장 웹뷰에서 각 사장님 사이트를 통해 처리

## 빌드

GitHub에 push 하면 Actions가 APK를 자동으로 빌드한다.
`Actions` 탭 → 최근 실행 → `Artifacts` 의 `som-apk` 에서 받을 수 있다.

로컬 빌드: `./gradlew assembleDebug`

정식 서명 키는 GitHub Secrets (`SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`)에 있다.
GitHub 에서 Release 를 발행하면(태그 예: `v0.3.0`) Actions 가 서명된 APK를 빌드해 그 Release 에 첨부한다.

## 문서

- `docs/platforms/` : 플랫폼별 연동 분석
