package io.github.comenia.som.data

/** 연동 대상 플랫폼. name 값이 DB에 저장되므로 이름을 바꾸지 않는다. */
enum class Platform(val displayName: String) {
    BAEMIN("배달의민족"),
    COUPANG_EATS("쿠팡이츠"),
    YOGIYO("요기요"),
    DDANGYO("땡겨요"),
    NAVER("네이버 스마트플레이스"),
}
