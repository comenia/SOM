package io.github.comenia.som.data

/** 연동 대상 플랫폼. name 값이 DB에 저장되므로 이름을 바꾸지 않는다. */
enum class Platform(
    val displayName: String,
    val shortName: String,
    val supported: Boolean,
    /** 옵션 품절·숨김을 지원하는지 (네이버는 메뉴마다 옵션이 따로라 지원하지 않음) */
    val hasOptions: Boolean = true,
) {
    BAEMIN("배달의민족", "배민", true),
    COUPANG_EATS("쿠팡이츠", "쿠팡", true),
    YOGIYO("요기요", "요기요", true),
    DDANGYO("땡겨요", "땡겨요", true),
    NAVER("네이버 스마트플레이스", "네이버", true, hasOptions = false),
}

/** 플랫폼 항목 종류. name 값이 DB에 저장된다. */
enum class ItemKind { MENU, OPTION }
