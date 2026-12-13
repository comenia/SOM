package io.github.comenia.som.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.comenia.som.data.Platform

/**
 * 플랫폼 사장님 사이트 로그인 계정.
 * 비밀번호는 [io.github.comenia.som.security.CredentialCipher] 로 암호화한 값만 저장한다.
 */
@Entity(
    tableName = "platform_account",
    indices = [Index(value = ["platform", "login_id"], unique = true)],
)
class PlatformAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val platform: Platform,
    /** 사장님이 구분하려고 붙이는 이름 (선택) */
    val alias: String,
    @ColumnInfo(name = "login_id") val loginId: String,
    @ColumnInfo(name = "encrypted_password", typeAffinity = ColumnInfo.BLOB)
    val encryptedPassword: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** 통합 매장. 플랫폼별 매장은 이후 단계에서 이 매장에 연결된다. */
@Entity(tableName = "store")
data class StoreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
