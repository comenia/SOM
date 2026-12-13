package io.github.comenia.som.data

import android.content.Context
import io.github.comenia.som.data.db.AppDatabase
import io.github.comenia.som.data.db.ItemLinkEntity
import io.github.comenia.som.data.db.StoreEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** 가져오기 결과 */
data class ImportResult(val stores: Int, val applied: Int, val pending: Int)

class BackupFormatException(message: String) : Exception(message)

/**
 * 백업 파일 내보내기/가져오기. 로그인 정보(아이디·비밀번호)는 넣지 않는다.
 *
 * 담는 것: 통합 매장 이름, 플랫폼 매장이 어느 통합 매장에 연결되는지, 손으로 정한 품목 묶음.
 * 플랫폼 매장은 (플랫폼, 플랫폼 매장 번호)로 기억한다. 가져온 뒤 아직 연결하지 않은 플랫폼은
 * "대기" 파일에 두었다가, 나중에 그 계정을 '연결'하면 자동으로 적용한다.
 */
class BackupManager(context: Context, private val db: AppDatabase) {
    private val pendingFile = File(context.filesDir, "restore_pending.json")
    private val mutex = Mutex()

    suspend fun export(out: OutputStream, appVersion: String) = withContext(Dispatchers.IO) {
        val stores = db.storeDao().getAll()
        val storeNames = stores.associate { it.id to it.name }
        val platformStores = db.platformStoreDao().getAll()
        val psById = platformStores.associateBy { it.id }
        val links = db.itemLinkDao().getAll()

        val json = JSONObject()
            .put("app", APP_ID)
            .put("format", FORMAT)
            .put("appVersion", appVersion)
            .put("exportedAt", System.currentTimeMillis())
            .put("stores", JSONArray(stores.map { it.name }))
            .put(
                "platformStores",
                JSONArray(
                    platformStores.map { ps ->
                        JSONObject()
                            .put("platform", ps.platform.name)
                            .put("externalId", ps.externalId)
                            .put("name", ps.name)
                            .put("store", ps.storeId?.let { storeNames[it] } ?: JSONObject.NULL)
                    },
                ),
            )
            .put(
                "itemLinks",
                JSONArray(
                    links.mapNotNull { link ->
                        val ps = psById[link.platformStoreId] ?: return@mapNotNull null
                        JSONObject()
                            .put("platform", ps.platform.name)
                            .put("storeExternalId", ps.externalId)
                            .put("kind", link.kind.name)
                            .put("externalId", link.externalId)
                            .put("groupKey", link.groupKey)
                    },
                ),
            )
        out.bufferedWriter(Charsets.UTF_8).use { it.write(json.toString(2)) }
    }

    suspend fun import(input: InputStream): ImportResult = withContext(Dispatchers.IO) {
        val json = try {
            JSONObject(input.bufferedReader(Charsets.UTF_8).use { it.readText() })
        } catch (e: Exception) {
            throw BackupFormatException("품절매니저 백업 파일이 아니에요.")
        }
        if (json.optString("app") != APP_ID) throw BackupFormatException("품절매니저 백업 파일이 아니에요.")
        if (json.optInt("format") > FORMAT) throw BackupFormatException("더 새 버전 앱에서 만든 백업이에요. 앱을 업데이트해 주세요.")

        val storeNames = json.optJSONArray("stores") ?: JSONArray()
        var createdStores = 0
        mutex.withLock {
            val existing = db.storeDao().getAll().map { it.name }.toMutableSet()
            for (i in 0 until storeNames.length()) {
                val name = storeNames.optString(i).trim()
                if (name.isNotEmpty() && existing.add(name)) {
                    db.storeDao().insert(StoreEntity(name = name, createdAt = System.currentTimeMillis()))
                    createdStores++
                }
            }
            val pending = JSONObject()
                .put("platformStores", json.optJSONArray("platformStores") ?: JSONArray())
                .put("itemLinks", json.optJSONArray("itemLinks") ?: JSONArray())
            pendingFile.writeText(pending.toString())
        }
        val (applied, left) = applyPending()
        ImportResult(createdStores, applied, left)
    }

    /** 백업에서 이 플랫폼 매장을 연결하라고 한 통합 매장 이름 (연결할 때 자동 연결 대신 사용) */
    suspend fun pendingStoreFor(platform: Platform, externalId: String): String? = mutex.withLock {
        val pending = readPending() ?: return null
        val list = pending.optJSONArray("platformStores") ?: return null
        for (i in 0 until list.length()) {
            val o = list.getJSONObject(i)
            if (o.optString("platform") == platform.name && o.optString("externalId") == externalId) {
                return if (o.isNull("store")) null else o.optString("store").ifEmpty { null }
            }
        }
        null
    }

    /**
     * 대기 중인 백업 내용 중 지금 앱에 있는 플랫폼 매장에 해당하는 것을 적용한다.
     * @return (적용한 플랫폼 매장 수, 아직 남은 수)
     */
    suspend fun applyPending(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val pending = readPending() ?: return@withLock 0 to 0
            val psList = pending.optJSONArray("platformStores") ?: JSONArray()
            val linkList = pending.optJSONArray("itemLinks") ?: JSONArray()
            val current = db.platformStoreDao().getAll()
                .associateBy { it.platform.name + "|" + it.externalId }
            val storeIds = db.storeDao().getAll().associate { it.name to it.id }.toMutableMap()

            val leftStores = JSONArray()
            val appliedKeys = HashSet<String>()
            for (i in 0 until psList.length()) {
                val o = psList.getJSONObject(i)
                val key = o.optString("platform") + "|" + o.optString("externalId")
                val ps = current[key]
                if (ps == null) {
                    leftStores.put(o)
                    continue
                }
                val storeName = if (o.isNull("store")) "" else o.optString("store")
                if (storeName.isNotEmpty()) {
                    val storeId = storeIds[storeName] ?: db.storeDao()
                        .insert(StoreEntity(name = storeName, createdAt = System.currentTimeMillis()))
                        .also { storeIds[storeName] = it }
                    db.platformStoreDao().link(ps.id, storeId)
                }
                appliedKeys += key
            }

            val leftLinks = JSONArray()
            val newLinks = ArrayList<ItemLinkEntity>()
            for (i in 0 until linkList.length()) {
                val o = linkList.getJSONObject(i)
                val key = o.optString("platform") + "|" + o.optString("storeExternalId")
                val ps = current[key]
                val kind = runCatching { ItemKind.valueOf(o.optString("kind")) }.getOrNull() ?: continue
                if (ps == null) {
                    leftLinks.put(o)
                    continue
                }
                newLinks += ItemLinkEntity(ps.id, kind, o.optString("externalId"), o.optString("groupKey"))
            }
            if (newLinks.isNotEmpty()) db.itemLinkDao().upsertAll(newLinks)

            if (leftStores.length() == 0 && leftLinks.length() == 0) {
                pendingFile.delete()
            } else {
                pendingFile.writeText(
                    JSONObject().put("platformStores", leftStores).put("itemLinks", leftLinks).toString(),
                )
            }
            appliedKeys.size to leftStores.length()
        }
    }

    private fun readPending(): JSONObject? =
        if (pendingFile.exists()) runCatching { JSONObject(pendingFile.readText()) }.getOrNull() else null

    companion object {
        private const val APP_ID = "som"
        private const val FORMAT = 1
    }
}
