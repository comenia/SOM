package io.github.comenia.som.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.comenia.som.data.ItemKind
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
    /** 숨긴 매장: 목록·앱 실행 시 불러오기에서 빠진다 */
    @ColumnInfo(defaultValue = "0") val hidden: Boolean = false,
)

/** 플랫폼에서 불러온 매장. [storeId] 로 통합 매장에 연결된다 (연결 전에는 null). */
@Entity(
    tableName = "platform_store",
    indices = [
        Index(value = ["account_id", "external_id"], unique = true),
        Index(value = ["store_id"]),
    ],
)
data class PlatformStoreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "account_id") val accountId: Long,
    val platform: Platform,
    /** 플랫폼의 매장 ID */
    @ColumnInfo(name = "external_id") val externalId: String,
    val name: String,
    /** 플랫폼별 추가 정보 (배민: 메뉴판 ID) */
    val extra: String,
    @ColumnInfo(name = "store_id") val storeId: Long?,
    @ColumnInfo(name = "items_loaded_at") val itemsLoadedAt: Long?,
)

/** 플랫폼에서 불러온 메뉴/옵션 하나. 불러올 때마다 통째로 교체된다. */
@Entity(
    tableName = "platform_item",
    indices = [Index(value = ["platform_store_id", "kind", "external_id"], unique = true)],
)
data class PlatformItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "platform_store_id") val platformStoreId: Long,
    val kind: ItemKind,
    @ColumnInfo(name = "external_id") val externalId: String,
    val name: String,
    /** 메뉴: 카테고리 이름, 옵션: 옵션 그룹 이름 */
    @ColumnInfo(name = "group_name") val groupName: String,
    val price: Int,
    @ColumnInfo(name = "sold_out") val soldOut: Boolean,
    val hidden: Boolean,
    /** 본사 강제 숨김 등으로 사장님이 바꿀 수 없는 항목 */
    val locked: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
)

/**
 * 손으로 정한 품목 묶음. 같은 [groupKey] 를 가진 항목끼리 한 품목이 된다.
 * 혼자만 [groupKey] 를 가진 항목은 "묶음에서 뺀 것"이라 자동으로도 묶지 않는다.
 * 항목은 플랫폼 고유번호로 기억하므로 새로고침·이름 변경 후에도 유지된다.
 */
@Entity(
    tableName = "item_link",
    primaryKeys = ["platform_store_id", "kind", "external_id"],
)
data class ItemLinkEntity(
    @ColumnInfo(name = "platform_store_id") val platformStoreId: Long,
    val kind: ItemKind,
    @ColumnInfo(name = "external_id") val externalId: String,
    @ColumnInfo(name = "group_key") val groupKey: String,
)
