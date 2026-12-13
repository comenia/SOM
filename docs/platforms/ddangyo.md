# 땡겨요 (땡겨요 사장님 사이트) 연동 분석

확인일: 2026-12-13 (HAR 분석 + 콘솔 테스트로 검증)

## 사이트 구조

- `https://boss.ddangyo.com/` 하나의 주소에서 로그인·관리 화면이 모두 열리는 WebSquare 기반 SPA.
  → 주소만으로 로그인 화면인지 알 수 없다. 화면에 비밀번호 입력칸이 보이는지, 또는 `requestBossInfo` 응답으로 판단.
- 모든 API 는 `POST https://boss.ddangyo.com/o2o/shop/...`, `Content-Type: application/json; charset="UTF-8"`, 쿠키 세션.
- 페이지가 붙이는 `submissionid` 헤더는 필요 없다: `Content-Type` 만 붙인 같은 출처 XHR 로
  조회·품절 해제가 성공함을 확인했다.
- 이 사이트는 `console.log` 가 꺼져 있다. 콘솔 테스트는 결과를 변수에 담아 확인해야 한다.

## 로그인

- 로그인 화면에 **보안문자(캡차, 숫자 6자리)** 입력이 있다.
  → 아이디·비밀번호는 자동 입력하되, 보안문자는 사장님이 직접 입력하고 로그인 버튼을 누른다.
- `POST /o2o/shop/co/requestWebLogin` body `{"dma_webLogin":{"login_id_hash","login_pwd_hash","login_captcha_hash"}}`
  (이름과 달리 비밀번호가 평문으로 전송됨) → 이어서 `POST /login/auth`.

## API

| 용도 | 경로 (`/o2o/shop/...`) | Body |
|---|---|---|
| 로그인 확인 / 사장님 정보 | `cm/requestBossInfo` | (빈 body) |
| 매장 정보 | `sh/requestQryShopInfo` | `{"dma_para":{"patsto_no","biz_reg_no","sotid":"0000","bizr_no":"","mbr_id":""}}` |
| 메뉴 목록 (품절/숨김 상태 포함) | `me/requestChgMenuSoldOut` | `{"dma_para":{"patsto_no","menu_grp_id":"","menu_search":"","group_div_cd":0,"pos_div_cd":""}}` |
| 메뉴 품절 / 해제 | `me/requestChgMenuSoldOutUpdateWeb` | `{"dma_req":{"patsto_no","menu_grp_nm","menu_nm","menu_id","sldot_yn":"1"/"0","hide_yn":"","pckg_hide_yn":"","sto_hide_yn":"","fin_chg_id":로그인ID}}` |
| 메뉴 숨김 / 해제 | `me/requestChgMenuSoldOutUpdateWeb` | `{"dma_req":{"patsto_no","menu_id","menu_nm","sldot_yn":"","hide_yn":"1"/"0","pckg_hide_yn":같은값,"sto_hide_yn":같은값,"fin_chg_id"}}` |
| 옵션 목록 | `me/requestChgSoldOutOpt` | `{"dma_para":{"patsto_no","optn_grp_id":"","optn_search":"","group_div_cd":0,"optn_grp_nm":"","ncsr_yn":"","min_optn_choice_cnt":"","max_optn_choice_cnt":"","all_optn_choice_cnt":""}}` |
| 옵션 품절 / 해제 | `me/requestChgSoldOutOptUpdate` | `{"dma_req":{"patsto_no","optn_grp_id","optn_grp_nm","optn_nm","optn_id","sldot_yn":"1"/"0","hide_yn":"","optn_sell_stat_cd":"","fin_chg_id"}}` |
| 옵션 숨김 / 해제 | `me/requestChgSoldOutOptUpdate` | 위와 같고 `"sldot_yn":"","hide_yn":"1"/"0"` |

- `patsto_no`: 매장 번호. `requestBossInfo` 의 `dma_result.rpsnt_patsto_no` (대표 매장),
  매장 이름은 `requestQryShopInfo` 의 `dlt_shopInfo[].patsto_nm`.
- 메뉴 숨김은 배달(`hide_yn`)·포장(`pckg_hide_yn`)·매장(`sto_hide_yn`) 세 값을 같이 바꾼다.
- 메뉴 품절은 다음날 오전 10시에 자동 해제 (오늘만 품절).

### 응답

- 공통: `dma_error.resultCode == "000"` 이고 `dma_error.result == "SUCCESS"` 면 처리 성공.
- 메뉴 목록 `dlt_menuSoldOut[]`: `menu_id`, `menu_nm`, `menu_grp_id`, `menu_grp_nm`, `sldot_yn`, `hide_yn`, `menu_unitprc`("5,200" 문자열)
- 옵션 목록 `dlt_menuOption[]`(옵션 하나당 1행): `optn_id`, `optn_nm`, `optn_grp_id`, `optn_grp_nm`, `sldot_yn`, `hide_yn`, `optn_unitprc`,
  `menu_nm`(연결 메뉴 이름들을 쉼표로 이은 문자열), `optn_sell_stat_cd`(의미 확인 필요, 예: "03")
