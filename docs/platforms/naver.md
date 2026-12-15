# 네이버 스마트플레이스 (주문 메뉴 관리) 연동 분석

확인일: 2026-12-14 (로그인 후 녹화한 HAR + 화면 녹화로 분석)

## 연동 방식

- 로그인: `nid.naver.com` (네이버 로그인). 자동입력 방지 문자·새 기기 확인이 나올 수 있어 화면에서 직접 마무리할 수 있게 둔다. 자동 입력·키보드 입력·휴대폰용 로그인 화면 모두 2차 확인 뒤 거절되어, 아이디만 넣고(로그인 상태 유지 켬) 비밀번호는 PC 화면에서 직접 입력한다.
- 매장 목록: `https://new.smartplace.naver.com` 페이지에서 같은 출처 `GET /api/refined-businesses`.
  응답 배열의 `bookingBusinesses[]` 중 `businessTypeId == 6`(음식점 주문)인 것이 매장. id = `bookingBusinessId`, 이름 = `serviceName`.
- 메뉴 관리: `https://partner.booking.naver.com/bizes/{businessId}/options/groups` 페이지를 열고,
  그 페이지 안에서 `https://api-partner.booking.naver.com` 을 쿠키(withCredentials)와 함께 호출한다.
  - 헤더 `X-Booking-Naver-Role: OWNER`
  - 변경 요청에는 `X-Csrf-Token` 필요. 값은 페이지의 `window.__QUERY_CACHE__` (queryKey `["account"]`) 의 `csrfToken`.
    페이지 HTML 에도 그대로 들어 있다.

## 용어

네이버 주문에서는 메뉴를 "옵션(option)", 메뉴에 붙는 추가 선택을 "하위 옵션(sub-option)" 이라고 부른다.

## API

| 용도 | 메서드 / 경로 | Body |
|---|---|---|
| 메뉴 전체 (분류별) | `GET /v3.1/businesses/{bid}/option-categories?projections=option,language-resource&lang=ko` | |
| 메뉴 상태 변경 (프랜차이즈) | `PATCH /v3.1/brands/{brandId}/businesses/{bid}/options/{optionId}` | 아래 |
| 메뉴의 하위 옵션 그룹 | `GET /v3.1/brands/{brandId}/businesses/{bid}/options/{optionId}/sub-option-categories` | |
| 하위 옵션 그룹 변경 | `PATCH …/options/{optionId}/sub-option-categories/{subOptionCategoryId}` | `{"isImp":true,"items":[{"price":null,"isSoldOut":false,"agencyKey":"…"}]}` |

- 메뉴 필드: `optionId, name, price, brandPrice, isImp(노출), isTodaySoldOut(오늘품절), isSoldOut(품절), isDeleted,
  brandId, isBrandImp, isBrandSoldOut, isBrandTodaySoldOut` (Brand 값은 본사 설정 → 앱은 잠김으로 본다).
- 메뉴 변경 body (응답 204):

| 동작 | body |
|---|---|
| 오늘품절 | `{"isTodaySoldOut": true}` |
| 오늘품절 해제 | `{"isTodaySoldOut": false}` |
| 숨김 | `{"isImp": false}` |
| 노출 | `{"isImp": true}` |

앱의 품절해제는 `isSoldOut` 도 함께 false 로 보낸다 (기간 없는 품절이 걸린 경우 대비, 검증 필요).

## 옵션을 지원하지 않는 이유

- 하위 옵션이 메뉴마다 따로 있다 (아메리카노의 샷 추가와 라떼의 샷 추가가 별개). 같은 옵션은 `agencyKey` 가 같다.
- 하위 옵션 하나씩은 품절(`isSoldOut`)만 가능하고, 숨김은 그룹 전체의 노출(`isImp`)만 있다. 오늘만 품절도 없다.
- 불러오려면 메뉴마다 요청해야 한다.
→ 앱은 네이버 옵션을 불러오지 않고, 옵션 품절·숨김은 "지원 안 함"으로 건너뛴다.

## 아직 확인 못 한 것

- 로그인 화면 자동 입력 동작
- 프랜차이즈가 아닌 매장의 메뉴 변경 주소 (`brands/{brandId}` 없이 호출하도록 해 둠)
- 오늘품절이 자동으로 풀리는 시각
