# 쿠팡이츠 (쿠팡이츠 사장님 포털) 연동 분석

확인일: 2026-12-13 (HAR 분석 + 콘솔 테스트로 검증)

## 연동 방식 (확정: 콘솔 테스트로 확인)

- 앱 내장 WebView에서 `https://store.coupangeats.com` 을 로그인된 상태로 열어 두고,
  같은 출처(same-origin) XHR로 `/api/v1/...` 를 호출한다. 인증은 쿠키 세션.
  `X-Request-Meta` 없이 `Content-Type`, `X-Requested-With` 만 붙인 XHR 로도 조회·상태 변경이 성공함을 확인.
- 페이지에서 Akamai 봇 탐지 스크립트가 동작한다 (`/mHJSyd/...` 로 POST 202). 실제 브라우저(WebView)에서
  페이지를 띄워 스크립트가 돌게 해야 하며, 네이티브 HTTP 클라이언트로 직접 호출하는 방식은 피한다.
- 페이지 axios 가 붙이는 헤더
  - `X-Requested-With: XMLHttpRequest`
  - `X-Request-Meta`: 서명이 아니라 base64(JSON) 메타데이터
    `{o: origin, ua: userAgent(100자), r: referrer(200자), t: Date.now(), sr: "가로x세로", l: 언어}`
    → 필요하면 같은 형식으로 만들어 붙인다.

## 로그인

- `POST /api/v1/merchant/login` body `{"loginId": "...", "password": "..."}` (평문, HTTPS)
- 직접 호출하지 않고 로그인 페이지 폼을 채워 제출하는 방식을 쓴다 (봇 탐지 회피, 추가 인증 대응).

## API (모두 `https://store.coupangeats.com`)

| 용도 | 메서드 / 경로 | Body |
|---|---|---|
| 로그인 사용자 | `GET /api/v1/merchant/whoami` | |
| 매장 목록 | `GET /api/v1/merchant/web/stores/list-by-pagination?pageSize=2000&pageNum=0` | |
| 메뉴 목록 | `GET /api/v1/merchant/web/stores/{storeId}/all-menu-dishes` | |
| 옵션 목록 | `GET /api/v1/merchant/web/stores/{storeId}/all-options?fetchDish=true` | |
| 메뉴 상태 변경 | `POST /api/v1/merchant/web/catalog/stores/{storeId}/dishes/update-status` | `[{"dishId": n, "displayStatus": "..."}]` |
| 옵션 상태 변경 | `POST /api/v1/merchant/web/catalog/stores/{storeId}/option-items/update-status` | `[{"optionItemId": n, "displayStatus": "..."}]` |

### 상태값 (`displayStatus`)

| 값 | 의미 |
|---|---|
| `ON_SALE` | 판매중 (품절 해제, 숨김 해제 모두 이 값) |
| `SOLD_OUT_TODAY` | 오늘만 품절 |
| `NOT_EXPOSE` | 숨김 |

- 배민과 달리 품절과 숨김이 **하나의 상태값**이다. 동시에 품절+숨김일 수 없다.
  - 숨김 해제 / 품절 해제 → 모두 `ON_SALE`
  - 숨김 상태에서 품절 처리하면 숨김이 풀리고 품절이 된다 → 앱에서 확인 후 처리
- `forceNotExpose: true` 인 항목은 본사/운영 측 강제 숨김 → 변경 불가로 표시

### 응답

- 매장 목록: `data.data[]` → `id`, `name`
- 메뉴 목록: `data.menus[]`(카테고리) → `dishes[]`: `dishId`, `dishName`, `salePrice`, `displayStatus`, `forceNotExpose`
  - `data.stat`: `total`, `onSale`, `soldOutToday`, `notExpose`
- 옵션 목록: `data[]`(옵션 그룹) → `optionItems[]`: `optionItemId`, `optionItemName`, `salePrice`, `displayStatus`
  - `mappingDishes[]`: 이 옵션 그룹이 연결된 메뉴
- 상태 변경 성공: `{"data":"true","error":null,"code":"SUCCESS"}` → `code` 가 `SUCCESS` 가 아니면 실패
