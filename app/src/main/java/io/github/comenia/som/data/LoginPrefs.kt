package io.github.comenia.som.data

import android.content.Context
import android.content.SharedPreferences

/** 로그인 방식 설정 (휴대폰에만 저장, 로그인 정보 아님). */
object LoginPrefs {
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.getSharedPreferences("login_prefs", Context.MODE_PRIVATE)
    }

    /** 네이버 로그인 화면을 휴대폰용으로 열지 (false = PC용). 로그인 후 작업은 항상 PC 화면. */
    var naverMobileLogin: Boolean
        get() = prefs?.getBoolean("naver_mobile_login", false) ?: false
        set(value) { prefs?.edit()?.putBoolean("naver_mobile_login", value)?.apply() }
}
