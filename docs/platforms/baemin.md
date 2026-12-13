# 배달의민족 (배민셀프서비스) 연동 분석

확인일: 2026-12-13 (HAR 분석 + 콘솔 테스트로 검증)

## 연동 방식 (확정)

- 앱 내장 WebView에서 `https://self.baemin.com` 을 로그인된 상태로 열어 둔다.
- 그 페이지 컨텍스트에서 XHR로 `https://self-api.baemin.com` API를 호출한다.
  - 페이지 스크립트가 `XMLHttpRequest`/`fetch`를 monkey-patch 하여 서명 헤더 `x-e-request`를 자동으로 붙인다
    (`/v1/enigma` 응답 기반, 직접 생성 불필요).
  - 반드시 `withCredentials = true` (쿠키 세션 인증).
  - 반드시 헤더 `service-channel` — 없으면 403. PC 화면은 `SELF_SERVICE_PC`, 모바일 화면은 `SELF_SERVICE_MOBILE`
    (페이지 코드: 사장님앱 `CEO_APP`, BM_GO `BM_GO`, 그 외 `SELF_SERVICE_${isMobile ? 'MOBILE' : 'PC'}`).
    앱은 PC → MOBILE 순으로 시도하고 통한 값을 기억한다.
- 페이지 밖(네이티브 HTTP 클라이언트)에서 직접 호출하면 서명이 없어 403.

## 로그인

- `POST https://biz-member.baemin.com/v1/login` — body: `id`, `pw`(암호화), `value1`, `value2`(암호화), `token`, `autoLogin`.
  비밀번호를 페이지 JS가 암호화하므로 직접 호출하지 않고, 로그인 페이지 폼을 채워 제출하는 방식을 쓴다.
- 응답에 `needCheckIdentity`, `needPasswordChange` 가 올 수 있음 → 이 경우 사용자에게 WebView 화면을 보여 직접 처리.
- 로그인 후 `self.baemin.com` 으로 리다이렉트.

## API

| 용도 | 메서드 / 경로 | Body |
|---|---|---|
| 세션 프로필 | `GET /v1/session/profile` | |
| 매장 목록 | `GET /v1/menu-sys/core/v1/shop-owners/{shopOwnerNumber}/shops` | |
| 메뉴 목록 | `GET /v1/menu-sys/smartmenu/v3/shops/{shopId}/menupans/{useMenupanId}/new` | |
| 옵션 목록 | `GET /v1/menu-sys/smartmenu/v2/shops/{shopId}/option-groups` | |
| 메뉴 품절 (오늘만) | `PUT /v1/menu-sys/smartmenu/v3/shops/{shopId}/menus/soldout-on` | `[menuId, ...]` |
| 메뉴 품절 해제 | `PUT .../menus/soldout-off` | `[menuId, ...]` |
| 메뉴 숨김 | `PUT .../menus/display-off` | `[menuId, ...]` |
| 메뉴 숨김 해제 | `PUT .../menus/display-on` | `[menuId, ...]` |
| 옵션 품절 (오늘만) | `PUT .../options/soldout-on?restockedAt=YYYY-MM-DD(다음날)` | `[optionId, ...]` |
| 옵션 품절 해제 | `PUT .../options/soldout-off` | `[optionId, ...]` |
| 옵션 숨김 | `PUT .../options/display-off` | `[optionId, ...]` |
| 옵션 숨김 해제 | `PUT .../options/display-on` | `[optionId, ...]` |

- `shopOwnerNumber`: `/v1/session/profile` 또는 `/v4/store/shop-owners/...` 계열 응답에서 획득.
- 매장 목록 응답 `data.shops[]`: `shopId`, `shopName`, `useMenupanId` 사용.

### 메뉴 목록 응답

- `data.menuGroups[].menus[].menu` : `menuId`, `menuName`, `displayYn`(false = 숨김)
- `data.menuSoldOuts[]` : `menuId`, `isSoldOut`, `restockedAt`
- 가격: `menus[].menuPriceInfo.menuPriceInfos[].menuPrice`

### 옵션 목록 응답

- `data.optionGroups[]` : `id`, `name`, `displayYn`, `hidable`, `menuMappings[]`(연결 메뉴)
- `optionGroups[].options[]` : `id`, `name`, `price`, `displayYn`, `restockedAt`(null 아니면 품절)

### 처리 응답

```json
{"code":200,"data":{"success":[...],"ignore":[...],"fail":[...]}}
```

- `success`: 처리됨
- `ignore`: 이미 그 상태 (`ALREADY_DISPLAY_ON`, `NOT_SOLD_OUT` 등) → 앱에서는 "이미 처리됨"으로 표시
- `fail`: 실패, `reasonMessage` 를 사용자에게 표시
  - 예: 옵션 숨김 시 "1개 이상 옵션이 메뉴판에 보여야 해요." (그룹 내 마지막 옵션은 숨길 수 없음)

## 참고

- 메뉴 품절(soldout-on)은 별도 파라미터 없이 다음날 10:00 자동 해제(오늘만 품절)로 처리됨.
- API가 ID 배열을 받지만, 요구사항에 따라 1건씩 1~2초 간격으로 순차 호출한다.
