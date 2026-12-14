# 요기요 (요기요 사장님 사이트) 연동 분석

확인일: 2026-12-14 (로그인 후 녹화한 HAR + 화면 녹화로 분석)

## 연동 방식

- 앱 내장 WebView에서 `https://ceo.yogiyo.co.kr` 을 로그인된 상태로 열어 두고,
  그 페이지 안에서 `https://ceo-api.yogiyo.co.kr` 로 XHR(`withCredentials`)을 보낸다.
  인증은 `Authorization: Bearer {accessToken}` 헤더. (HAR 를 sanitized 로 내보내면 이 헤더가 지워져 보이지 않는다.)
  사이트는 로그인 후 토큰을 쿠키 `EXT_ACCESS_TOKEN`(도메인 `.yogiyo.co.kr`) 또는 localStorage 같은 이름에 두고,
  만료되면 `/auth/token/refresh/` 로 새로 받는다. 앱은 요청마다 페이지에서 토큰을 읽어 붙인다.
  쿠키만으로 호출하면 401.
- 모든 메뉴/옵션 요청에 매장의 사업자번호(`company_number`)를 같이 보내야 한다.
  매장 목록 응답에 있으므로 앱 DB 의 플랫폼 매장 `extra` 에 저장해 쓴다 (기기 밖으로 나가지 않음).
- 로그인 직후 공지 팝업이 1개 뜨지만, API 호출에는 영향이 없다.

## 상태값

화면의 메뉴/옵션 품절 관리에서 상태는 하나만 고른다: **판매중 / 하루품절 / 숨김**.

- 하루품절: 다음날 오전 5시에 자동 해제됨 (사이트 안내 문구) → 앱의 "오늘만 품절"과 같음.
- 숨김: 장기 품절 (`invisible_until` = `9999-12-31`).
- 품절과 숨김이 하나의 상태라 숨김 항목에 품절을 걸면 숨김이 풀린다 → 앱은 숨김 항목의 품절 처리를 건너뛴다.

## API (모두 `https://ceo-api.yogiyo.co.kr`)

| 용도 | 메서드 / 경로 | Body |
|---|---|---|
| 매장 목록 | `GET /vendor/?is_contracted=1` | |
| 메뉴 목록 | `GET /proxy/catalogyo/legacy/menu/{vendorId}/invisible-list/?company_number={cn}&size=50[&cursor=…]` | |
| 메뉴 상태 변경 | `POST /proxy/catalogyo/legacy/menu/{vendorId}/{productId}/` | 아래 |
| 옵션 목록 | `GET /proxy/catalogyo/legacy/options/{vendorId}/?company_number={cn}&size=50[&cursor=…]` | |
| 옵션 상태 변경 | `PUT /proxy/catalogyo/legacy/ajax/flavors/ingredient/{vendorId}/{optionId}/invisible/` | 아래 |

### 목록

- 매장 목록: 배열. `id`, `name`, `company_number` 를 쓴다.
- 페이지: 응답 `page.cursor` 를 다음 요청의 `cursor` 로 넘긴다. `data` 가 빈 배열이면 끝 (사이트 스크립트와 같은 방식).
  같은 분류가 여러 페이지에 걸쳐 올 수 있어 품목 id 로 중복을 거른다.
- 메뉴: `data[]` = `{product_category_id, product_category_name, products[]}`,
  product = `{product_id, name, price, invisible, invisible_until, oneday_invisible, longterm_invisible}`.
- 옵션: `data[]` = `{option_section_id, name, options[]}`,
  option = `{option_id, name, price, invisible, invisible_until}`. 숨김이면 `invisible_until` 이 `9999-12-31`.

### 메뉴 상태 변경 body

| 동작 | body |
|---|---|
| 하루품절 | `{"company_number": cn, "invisible": true}` |
| 숨김 | `{"company_number": cn, "longterm_invisible": true}` |
| 판매중 (품절해제·숨김해제) | `{"company_number": cn}` |

응답: `{"product_id": …, "success": "true", …}`.
하루품절 후 화면 안내: "내일 오전 5시까지 메뉴를 품절처리 하였습니다."

### 옵션 상태 변경 body

| 동작 | body |
|---|---|
| 하루품절 | `{"oneday_invisible": "on", "longterm_invisible": "", "company_number": cn}` |
| 숨김 | `{"oneday_invisible": "", "longterm_invisible": "on", "company_number": cn}` |
| 판매중 | `{"oneday_invisible": "", "longterm_invisible": "", "company_number": cn}` |

응답: `{"id": …, "invisible": true/false, "invisible_until": "" 또는 "9999-12-31"}`.

## 아직 확인 못 한 것

- 로그인 화면 주소와 구조 (녹화가 로그인 후부터라서). 앱은 보이는 비밀번호 칸으로 로그인 화면을 판단하고
  일반 자동 입력을 쓴다.
- 품목이 50개 넘는 매장에서 `cursor` 로 두 번째 페이지를 받는 동작 (사이트 스크립트로 방식만 확인).
- 하루품절 옵션이 목록에서 `invisible_until` 에 어떤 값으로 오는지 (앱은 `9999…` 가 아니면 품절로 본다).
